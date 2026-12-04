package com.blvalidator.mailbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.blvalidator.auth.Role;
import com.blvalidator.auth.TestAccounts;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MailboxApiTest {
    private static final String IMAP_PASSWORD = "clave-imap-secreta";

    @RegisterExtension
    static final GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.IMAPS)
            .withConfiguration(GreenMailConfiguration.aConfig().withUser("bl@empresa.com", IMAP_PASSWORD));

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private TestAccounts accounts;
    @Autowired private JdbcTemplate jdbc;

    private TestAccounts.Account admin;

    @BeforeEach
    void createAdmin() {
        admin = accounts.newCompany(Role.ADMIN);
    }

    @Test
    void managesMailboxesWithoutEverExposingThePassword() throws Exception {
        String id = id(send(post("/api/v1/mailboxes"), admin.bearer(), body("Casilla BL", IMAP_PASSWORD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.host").value("localhost"))
                .andExpect(jsonPath("$.port").value(imapsPort()))
                .andExpect(jsonPath("$.folder").value("INBOX"))
                .andExpect(jsonPath("$.connectedAt").exists())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordEncrypted").doesNotExist()));

        String listed = mvc.perform(get("/api/v1/mailboxes").header(AUTHORIZATION, admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Casilla BL"))
                .andReturn().getResponse().getContentAsString();
        String stored = jdbc.queryForObject("SELECT password_encrypted FROM mailboxes WHERE id = ?::uuid",
                String.class, id);

        assertThat(listed).doesNotContain(IMAP_PASSWORD).doesNotContain(stored);
        assertThat(stored).doesNotContain(IMAP_PASSWORD);

        // Editar sin contraseña conserva la guardada: la prueba de conexión sigue funcionando.
        send(put("/api/v1/mailboxes/" + id), admin.bearer(), body("Casilla renombrada", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Casilla renombrada"));
        assertThat(jdbc.queryForObject("SELECT password_encrypted FROM mailboxes WHERE id = ?::uuid",
                String.class, id)).isEqualTo(stored);
        mvc.perform(post("/api/v1/mailboxes/" + id + "/connection-test").header(AUTHORIZATION, admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        // Con otra contraseña, la prueba falla con un mensaje genérico.
        send(put("/api/v1/mailboxes/" + id), admin.bearer(), body("Casilla renombrada", "otra-clave"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/mailboxes/" + id + "/connection-test").header(AUTHORIZATION, admin.bearer()))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("El servidor rechazó el usuario o la contraseña"));

        mvc.perform(delete("/api/v1/mailboxes/" + id).header(AUTHORIZATION, admin.bearer()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/mailboxes").header(AUTHORIZATION, admin.bearer()))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void onlyAdminsOfTheSameCompanyCanAccessAMailbox() throws Exception {
        String id = id(send(post("/api/v1/mailboxes"), admin.bearer(), body("Casilla BL", IMAP_PASSWORD)));
        String sameCompanyUser = accounts.addUser(admin.client(), Role.USER).bearer();
        String otherAdmin = accounts.newCompany(Role.ADMIN).bearer();

        mvc.perform(get("/api/v1/mailboxes").header(AUTHORIZATION, sameCompanyUser))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/mailboxes/" + id + "/connection-test").header(AUTHORIZATION, sameCompanyUser))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/mailboxes").header(AUTHORIZATION, otherAdmin))
                .andExpect(jsonPath("$.length()").value(0));
        send(put("/api/v1/mailboxes/" + id), otherAdmin, body("Robada", null)).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/mailboxes/" + id + "/connection-test").header(AUTHORIZATION, otherAdmin))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/mailboxes/" + UUID.randomUUID()).header(AUTHORIZATION, admin.bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void validatesInputAndRejectsDuplicates() throws Exception {
        send(post("/api/v1/mailboxes"), admin.bearer(), body("Casilla BL", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("La contraseña de la casilla es obligatoria"));
        send(post("/api/v1/mailboxes"), admin.bearer(), body("Casilla BL", IMAP_PASSWORD))
                .andExpect(status().isCreated());
        // Otra carpeta de la misma cuenta sí es otra casilla.
        send(post("/api/v1/mailboxes"), admin.bearer(), mapper.writeValueAsString(new Request("Facturas",
                "localhost", imapsPort(), "bl@empresa.com", IMAP_PASSWORD, "Facturas")))
                .andExpect(status().isCreated());
        // Mismo servidor, usuario y carpeta, aunque cambien las mayúsculas: es la misma casilla.
        // Va al final: el test comparte una transacción y, tras violar el índice, PostgreSQL la aborta.
        send(post("/api/v1/mailboxes"), admin.bearer(), mapper.writeValueAsString(new Request("Repetida",
                "LOCALHOST", imapsPort(), "BL@empresa.com", IMAP_PASSWORD, null)))
                .andExpect(status().isConflict());
    }

    private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                               String bearer, String json) throws Exception {
        return mvc.perform(request.header(AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String body(String name, String password) throws Exception {
        return mapper.writeValueAsString(new Request(name, "localhost", imapsPort(), "bl@empresa.com", password, null));
    }

    private String id(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString()).path("id").asText();
    }

    private static int imapsPort() {
        return greenMail.getImaps().getPort();
    }

    private record Request(String name, String host, Integer port, String username, String password, String folder) {
    }
}
