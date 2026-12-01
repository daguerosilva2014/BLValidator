package com.blvalidator.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.blvalidator.template.TemplateService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class UserApiTest {
    @Autowired private MockMvc mvc;
    @Autowired private TestAccounts accounts;
    @Autowired private RecordingPasswordResetNotifier notifier;
    @Autowired private TemplateService templates;

    @Test
    void anInvitedUserChoosesTheirOwnPassword() throws Exception {
        TestAccounts.Account admin = accounts.newCompany(Role.ADMIN);
        String email = TestAccounts.randomEmail();

        send(post("/api/v1/users"), admin, "{\"email\":\"" + email + "\",\"role\":\"USER\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pending").value(true));
        RecordingPasswordResetNotifier.SentLink invitation = notifier.sentTo(email).getLast();
        assertThat(invitation.purpose()).isEqualTo(PasswordTokenPurpose.INVITATION);
        // Sin contraseña elegida todavía no puede ingresar.
        login(email, "cualquier-cosa").andExpect(status().isUnauthorized());

        mvc.perform(post("/api/v1/auth/password-reset").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + invitation.token() + "\",\"password\":\"mi-contraseña\"}"))
                .andExpect(status().isNoContent());

        login(email, "mi-contraseña").andExpect(status().isOk()).andExpect(jsonPath("$.account.role").value("USER"));
        mvc.perform(get("/api/v1/users").header(AUTHORIZATION, admin.bearer()))
                .andExpect(jsonPath("$[?(@.email == '" + email + "')].pending").value(false));
    }

    @Test
    void aUserCanWorkWithTemplatesButNotManageCarriersOrUsers() throws Exception {
        TestAccounts.Account user = accounts.newCompany(Role.USER);
        String carrier = "{\"name\":\"Naviera\",\"prefix\":\"ABC\",\"templateId\":\"" + UUID.randomUUID() + "\"}";

        send(post("/api/v1/templates"), user, "{\"name\":\"Plantilla de USER\"}").andExpect(status().isCreated());
        mvc.perform(get("/api/v1/carriers").header(AUTHORIZATION, user.bearer())).andExpect(status().isOk());

        send(post("/api/v1/carriers"), user, carrier)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("No tenés permiso para realizar esta acción"));
        send(put("/api/v1/carriers/" + UUID.randomUUID()), user, carrier).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/users").header(AUTHORIZATION, user.bearer())).andExpect(status().isForbidden());
        send(post("/api/v1/users"), user, "{\"email\":\"" + TestAccounts.randomEmail() + "\",\"role\":\"ADMIN\"}")
                .andExpect(status().isForbidden());
    }

    @Test
    void disablingAUserEndsTheirSessionsImmediately() throws Exception {
        TestAccounts.Account admin = accounts.newCompany(Role.ADMIN);
        TestAccounts.Account user = accounts.addUser(admin.client(), Role.USER);

        send(put("/api/v1/users/" + user.user().getId() + "/status"), admin, "{\"enabled\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));

        mvc.perform(get("/api/v1/auth/me").header(AUTHORIZATION, user.bearer())).andExpect(status().isUnauthorized());
        login(user.user().getEmail(), TestAccounts.PASSWORD).andExpect(status().isUnauthorized());
        send(put("/api/v1/users/" + admin.user().getId() + "/status"), admin, "{\"enabled\":false}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("No podés deshabilitar tu propio usuario"));
    }

    @Test
    void oneCompanyCannotSeeOrChangeAnotherCompanyData() throws Exception {
        TestAccounts.Account companyA = accounts.newCompany(Role.ADMIN);
        TestAccounts.Account companyB = accounts.newCompany(Role.ADMIN);
        UUID templateOfB = templates.create(companyB.client().getId(), "Plantilla de B").getId();

        mvc.perform(get("/api/v1/templates").header(AUTHORIZATION, companyA.bearer()))
                .andExpect(jsonPath("$[?(@.name == 'Plantilla de B')]").isEmpty());
        send(post("/api/v1/templates/" + templateOfB + "/fields"), companyA,
                "{\"section\":\"CONSIGNEE\",\"name\":\"Nombre\",\"expectedValue\":\"X\"}")
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/users").header(AUTHORIZATION, companyA.bearer()))
                .andExpect(jsonPath("$[?(@.email == '" + companyB.user().getEmail() + "')]").isEmpty());
        send(put("/api/v1/users/" + companyB.user().getId() + "/status"), companyA, "{\"enabled\":false}")
                .andExpect(status().isNotFound());
    }

    private ResultActions send(MockHttpServletRequestBuilder request,
                               TestAccounts.Account account, String body) throws Exception {
        return mvc.perform(request.header(AUTHORIZATION, account.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").with(request -> {
            request.setRemoteAddr("test-" + UUID.randomUUID());
            return request;
        }).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }
}
