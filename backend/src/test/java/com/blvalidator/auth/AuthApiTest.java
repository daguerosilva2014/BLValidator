package com.blvalidator.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthApiTest {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private TestAccounts accounts;
    @Autowired private RecordingPasswordResetNotifier notifier;

    @Test
    void registersACompanyAndUsesTheReturnedToken() throws Exception {
        String email = TestAccounts.randomEmail();
        JsonNode session = json(postJson("/api/v1/auth/register",
                "{\"companyName\":\"Importadora Demo\",\"email\":\"" + email.toUpperCase() + "\","
                        + "\"password\":\"contraseña-segura\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.account.role").value("ADMIN"))
                .andExpect(jsonPath("$.account.email").value(email)));

        mvc.perform(get("/api/v1/auth/me").header(AUTHORIZATION, "Bearer " + session.path("token").asText()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clientName").value("Importadora Demo"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void rejectsDuplicatedEmailsAndWeakPasswords() throws Exception {
        TestAccounts.Account existing = accounts.newCompany(Role.ADMIN);

        postJson("/api/v1/auth/register", "{\"companyName\":\"Otra\",\"email\":\"" + existing.user().getEmail()
                + "\",\"password\":\"contraseña-segura\"}")
                .andExpect(status().isConflict());
        postJson("/api/v1/auth/register", "{\"companyName\":\"Otra\",\"email\":\"" + TestAccounts.randomEmail()
                + "\",\"password\":\"corta\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("La contraseña debe tener al menos 8 caracteres"));
    }

    @Test
    void protectedEndpointsRequireAValidToken() throws Exception {
        TestAccounts.Account account = accounts.newCompany(Role.ADMIN);
        String tampered = account.bearer().substring(0, account.bearer().length() - 2) + "xx";

        mvc.perform(get("/api/v1/templates"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").exists());
        mvc.perform(get("/api/v1/templates").header(AUTHORIZATION, "Bearer no-es-un-token"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/templates").header(AUTHORIZATION, tampered))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/templates").header(AUTHORIZATION, account.bearer()))
                .andExpect(status().isOk());
    }

    @Test
    void logsInOnlyWithCorrectCredentialsAndTheSameMessageForEveryFailure() throws Exception {
        TestAccounts.Account account = accounts.newCompany(Role.USER);
        String email = account.user().getEmail();

        login(email, TestAccounts.PASSWORD).andExpect(status().isOk())
                .andExpect(jsonPath("$.account.role").value("USER"));
        login(email, "otra-contraseña").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("El email o la contraseña son incorrectos"));
        login(TestAccounts.randomEmail(), TestAccounts.PASSWORD).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("El email o la contraseña son incorrectos"));
    }

    @Test
    void logoutEverywhereInvalidatesTokensIssuedBefore() throws Exception {
        TestAccounts.Account account = accounts.newCompany(Role.ADMIN);

        mvc.perform(post("/api/v1/auth/logout-all").header(AUTHORIZATION, account.bearer()))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/auth/me").header(AUTHORIZATION, account.bearer()))
                .andExpect(status().isUnauthorized());
        String newToken = json(login(account.user().getEmail(), TestAccounts.PASSWORD).andExpect(status().isOk()))
                .path("token").asText();
        mvc.perform(get("/api/v1/auth/me").header(AUTHORIZATION, "Bearer " + newToken))
                .andExpect(status().isOk());
    }

    @Test
    void recoversThePasswordWithASingleUseLink() throws Exception {
        TestAccounts.Account account = accounts.newCompany(Role.ADMIN);
        String email = account.user().getEmail();

        postJson("/api/v1/auth/password-recovery", "{\"email\":\"" + email + "\"}")
                .andExpect(status().isNoContent());
        RecordingPasswordResetNotifier.SentLink link = notifier.sentTo(email).getLast();
        assertThat(link.purpose()).isEqualTo(PasswordTokenPurpose.RESET);
        assertThat(link.link()).startsWith("http://localhost:5173/?token=");

        resetPassword(link.token(), "contraseña-nueva").andExpect(status().isNoContent());

        login(email, "contraseña-nueva").andExpect(status().isOk());
        login(email, TestAccounts.PASSWORD).andExpect(status().isUnauthorized());
        // Cambiar la contraseña cierra las sesiones abiertas con la anterior.
        mvc.perform(get("/api/v1/auth/me").header(AUTHORIZATION, account.bearer()))
                .andExpect(status().isUnauthorized());
        resetPassword(link.token(), "otra-contraseña").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("El enlace no es válido o venció"));
    }

    @Test
    void recoveryAnswersTheSameForUnknownEmailsWithoutSendingAnything() throws Exception {
        String unknown = TestAccounts.randomEmail();

        postJson("/api/v1/auth/password-recovery", "{\"email\":\"" + unknown + "\"}")
                .andExpect(status().isNoContent());

        assertThat(notifier.sentTo(unknown)).isEmpty();
    }

    @Test
    void blocksLoginAfterTooManyFailedAttempts() throws Exception {
        TestAccounts.Account account = accounts.newCompany(Role.ADMIN);
        String email = account.user().getEmail();
        String ip = randomIpAddress();
        for (int attempt = 0; attempt < 5; attempt++) {
            login(email, "incorrecta", ip).andExpect(status().isUnauthorized());
        }

        // Ni siquiera la contraseña correcta pasa mientras dura el bloqueo.
        login(email, TestAccounts.PASSWORD, ip)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("Demasiados intentos. Esperá unos minutos y volvé a intentar."));
    }

    private ResultActions login(String email, String password) throws Exception {
        return login(email, password, randomIpAddress());
    }

    private ResultActions login(String email, String password, String ip) throws Exception {
        return postJson("/api/v1/auth/login", "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}", ip);
    }

    private ResultActions resetPassword(String token, String password) throws Exception {
        return postJson("/api/v1/auth/password-reset",
                "{\"token\":\"" + token + "\",\"password\":\"" + password + "\"}");
    }

    // Por defecto cada solicitud usa una IP distinta, para que los límites de intentos de un test no afecten a otro.
    private ResultActions postJson(String url, String body) throws Exception {
        return postJson(url, body, randomIpAddress());
    }

    private ResultActions postJson(String url, String body, String ip) throws Exception {
        RequestPostProcessor fromIp = request -> {
            request.setRemoteAddr(ip);
            return request;
        };
        return mvc.perform(post(url).with(fromIp).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String randomIpAddress() {
        return "test-" + UUID.randomUUID();
    }

    private JsonNode json(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
