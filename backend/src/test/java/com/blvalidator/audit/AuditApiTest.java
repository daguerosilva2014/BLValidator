package com.blvalidator.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.blvalidator.auth.Role;
import com.blvalidator.auth.RecordingPasswordResetNotifier;
import com.blvalidator.auth.TestAccounts;
import com.blvalidator.common.AuditAction;
import com.blvalidator.common.AuditTrail;
import com.blvalidator.ingestion.IngestionRecorder;
import com.blvalidator.mailbox.ImapConnector.IncomingMail;
import com.blvalidator.mailbox.ImapConnector.IncomingPdf;
import com.blvalidator.mailbox.Mailbox;
import com.blvalidator.mailbox.MailboxService;
import com.blvalidator.processing.ProcessingOutcome;
import com.blvalidator.template.TemplateService;
import com.blvalidator.validation.ErrorReason;
import com.blvalidator.validation.ValidationResult;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

/** Sin @Transactional: así se prueba que el registro se confirma (o se revierte) junto con la acción. */
@SpringBootTest
@AutoConfigureMockMvc
class AuditApiTest {
    @Autowired private MockMvc mvc;
    @Autowired private RecordingPasswordResetNotifier notifier;
    @Autowired private TestAccounts accounts;
    @Autowired private TemplateService templates;
    @Autowired private MailboxService mailboxes;
    @Autowired private IngestionRecorder ingestion;
    @Autowired private AuditTrail auditTrail;
    @Autowired private TransactionTemplate transaction;
    @Autowired private JdbcTemplate jdbc;

    private TestAccounts.Account admin;

    @BeforeEach
    void setUp() {
        admin = accounts.newCompany(Role.ADMIN);
    }

    @Test
    void recordsConfigurationChangesWithTheActorAndTheValueBeforeAndAfter() throws Exception {
        String templateId = id(send(post("/api/v1/templates"), admin, "{\"name\":\"General\"}"));
        String fieldId = id(send(post("/api/v1/templates/" + templateId + "/fields"), admin,
                "{\"section\":\"CONSIGNEE\",\"name\":\"CUIT\",\"expectedValue\":\"30-1\"}"));
        send(put("/api/v1/templates/" + templateId + "/fields/" + fieldId), admin,
                "{\"section\":\"CONSIGNEE\",\"name\":\"CUIT\",\"expectedValue\":\"30-2\"}");

        audit(admin, "?area=CONFIGURATION").andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3))
                // Del más reciente al más viejo.
                .andExpect(jsonPath("$.items[0].action").value("TEMPLATE_FIELD_UPDATED"))
                .andExpect(jsonPath("$.items[0].summary")
                        .value("Plantilla \"General\": CONSIGNEE › \"CUIT\" = \"30-1\" → CONSIGNEE › \"CUIT\" = \"30-2\""))
                .andExpect(jsonPath("$.items[0].actorEmail").value(admin.user().getEmail()))
                .andExpect(jsonPath("$.items[0].targetId").value(fieldId))
                .andExpect(jsonPath("$.items[1].action").value("TEMPLATE_FIELD_ADDED"))
                .andExpect(jsonPath("$.items[2].action").value("TEMPLATE_CREATED"));
    }

    @Test
    void neverRecordsPasswords() throws Exception {
        String mailbox = "{\"name\":\"BL\",\"host\":\"imap.ejemplo.com\",\"username\":\"bl@ejemplo.com\","
                + "\"password\":\"clave-secreta-1\"}";
        String mailboxId = id(send(post("/api/v1/mailboxes"), admin, mailbox));
        send(put("/api/v1/mailboxes/" + mailboxId), admin, mailbox.replace("clave-secreta-1", "clave-secreta-2"));
        String email = TestAccounts.randomEmail();
        send(post("/api/v1/users"), admin, "{\"email\":\"" + email + "\",\"role\":\"USER\"}");

        audit(admin, "")
                .andExpect(jsonPath("$.items[0].summary").value("Invitó a " + email + " como USER"))
                .andExpect(jsonPath("$.items[1].action").value("MAILBOX_UPDATED"))
                .andExpect(jsonPath("$.items[1].summary", containsString("se cambió la contraseña")))
                .andExpect(content -> assertThat(content.getResponse().getContentAsString())
                        .doesNotContain("clave-secreta"));
    }

    @Test
    void anAutomaticActionHasNoPersonAsActor() throws Exception {
        Mailbox mailbox = mailboxes.create(admin.client().getId(),
                new Mailbox.Settings("BL", "imap.ejemplo.com", null, "bl@ejemplo.com", null), "clave");
        IncomingMail mail = new IncomingMail("<a@b>", "agencia@ejemplo.com", "BL", Instant.now(), List.of(), 0);
        ingestion.record(mailbox.getId(), admin.client().getId(), mail,
                new IncomingPdf("bl.pdf", "%PDF-1.4".getBytes(StandardCharsets.US_ASCII)),
                UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", ""),
                new ProcessingOutcome(null, new ValidationResult(ValidationResult.Status.ERROR, List.of(),
                        ErrorReason.BL_NUMBER_NOT_FOUND)));

        audit(admin, "?area=BL")
                .andExpect(jsonPath("$.items[0].action").value("BL_RECEIVED_BY_EMAIL"))
                .andExpect(jsonPath("$.items[0].actorEmail").doesNotExist())
                .andExpect(jsonPath("$.items[0].summary").value(
                        "BL sin número recibido por correo de agencia@ejemplo.com: ERROR (BL_NUMBER_NOT_FOUND)"));
    }

    @Test
    void aRolledBackActionLeavesNoRecordAndRecordingOutsideATransactionFails() throws Exception {
        transaction.executeWithoutResult(status -> {
            templates.create(admin.client().getId(), "Se revierte");
            status.setRollbackOnly();
        });
        audit(admin, "").andExpect(jsonPath("$.totalItems").value(0));

        // Sin transacción, el registro quedaría separado de la acción: se rechaza.
        assertThatThrownBy(() -> auditTrail.record(admin.client().getId(), AuditAction.TEMPLATE_CREATED, null,
                "Fuera de una transacción"))
                .isInstanceOf(IllegalTransactionStateException.class);
        audit(admin, "").andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void onlyAdminsSeeTheirOwnCompany() throws Exception {
        send(post("/api/v1/templates"), admin, "{\"name\":\"Solo de esta empresa\"}");
        TestAccounts.Account otherAdmin = accounts.newCompany(Role.ADMIN);
        TestAccounts.Account user = accounts.addUser(admin.client(), Role.USER);

        audit(otherAdmin, "").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].summary", not(containsString("Solo de esta empresa"))))
                .andExpect(jsonPath("$.totalItems").value(0));
        audit(user, "").andExpect(status().isForbidden());
        audit(admin, "?size=101").andExpect(status().isBadRequest());
        audit(admin, "?area=OTRA").andExpect(status().isBadRequest());
    }

    @Test
    void theDatabaseRejectsChangingOrDeletingEvents() throws Exception {
        send(post("/api/v1/templates"), admin, "{\"name\":\"Inmutable\"}");

        assertThatThrownBy(() -> jdbc.update("UPDATE audit_events SET summary = 'otra cosa' WHERE client_id = ?",
                admin.client().getId()))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("solo agregado");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM audit_events WHERE client_id = ?", admin.client().getId()))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("solo agregado");
        audit(admin, "").andExpect(jsonPath("$.items[0].summary").value("Plantilla \"Inmutable\""));
    }

    @Test
    void theRegistrationIsRecordedWhenTheCompanyIsActivatedAndOnlyThen() throws Exception {
        String email = TestAccounts.randomEmail();
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"companyName\":\"Nueva SA\",\"email\":\"" + email + "\"}"))
                .andExpect(status().isNoContent());
        // Mientras no se active, el alta no deja auditoría: así, si se abandona, se puede borrar.
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events a JOIN users u ON u.client_id = a.client_id "
                + "WHERE u.email = ?", Integer.class, email)).isZero();
        String token = notifier.sentTo(email).getLast().token();
        mvc.perform(post("/api/v1/auth/password-reset").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\",\"password\":\"contraseña-larga-1\"}"))
                .andExpect(status().isNoContent());
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"contraseña-larga-1\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String bearer = "Bearer " + JsonPath.read(body, "$.token");

        mvc.perform(get("/api/v1/audit-events").header(AUTHORIZATION, bearer))
                .andExpect(jsonPath("$.items[0].action").value("PASSWORD_CHANGED"))
                .andExpect(jsonPath("$.items[0].actorEmail").value(email))
                .andExpect(jsonPath("$.items[1].action").value("COMPANY_REGISTERED"))
                .andExpect(jsonPath("$.items[1].actorEmail").value(email))
                .andExpect(jsonPath("$.items[1].summary")
                        .value("Empresa \"Nueva SA\" registrada y activada por el ADMIN " + email));

        // Un cambio de contraseña posterior no vuelve a registrar el alta.
        mvc.perform(post("/api/v1/auth/password-recovery").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isNoContent());
        String recovery = notifier.sentTo(email).getLast().token();
        mvc.perform(post("/api/v1/auth/password-reset").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + recovery + "\",\"password\":\"contraseña-larga-2\"}"))
                .andExpect(status().isNoContent());
        // Cambiar la contraseña cierra las sesiones: se vuelve a ingresar.
        String again = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"contraseña-larga-2\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        mvc.perform(get("/api/v1/audit-events").header(AUTHORIZATION, "Bearer " + JsonPath.read(again, "$.token")))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].action").value("PASSWORD_CHANGED"))
                .andExpect(jsonPath("$.items[2].action").value("COMPANY_REGISTERED"));
    }

    private ResultActions send(MockHttpServletRequestBuilder request, TestAccounts.Account account, String json)
            throws Exception {
        return mvc.perform(request.header(AUTHORIZATION, account.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions audit(TestAccounts.Account account, String query) throws Exception {
        return mvc.perform(get("/api/v1/audit-events" + query).header(AUTHORIZATION, account.bearer()));
    }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }
}
