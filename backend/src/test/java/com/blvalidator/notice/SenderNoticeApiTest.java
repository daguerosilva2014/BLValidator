package com.blvalidator.notice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.blvalidator.auth.Role;
import com.blvalidator.auth.TestAccounts;
import com.blvalidator.common.MutableClock;
import com.blvalidator.ingestion.IngestionRecorder;
import com.blvalidator.mailbox.ImapConnector.IncomingMail;
import com.blvalidator.mailbox.ImapConnector.IncomingPdf;
import com.blvalidator.mailbox.Mailbox;
import com.blvalidator.mailbox.MailboxService;
import com.blvalidator.processing.BlProcessingService;
import com.blvalidator.processing.ProcessingOutcome;
import com.blvalidator.template.DocumentSection;
import com.blvalidator.validation.ErrorReason;
import com.blvalidator.validation.FieldEvaluation;
import com.blvalidator.validation.FieldResult;
import com.blvalidator.validation.ValidationResult;
import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * De punta a punta: pedir el aviso por la API, enviarlo por SMTPS a GreenMail desde la casilla que recibió el BL
 * y reintentar si falla. Sin @Transactional: el envío usa sus propias transacciones y necesita datos confirmados.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SenderNoticeApiTest {
    private static final String ADDRESS = "bl@empresa.com";
    private static final String PASSWORD = "clave-de-la-casilla";
    private static final String SENDER = "agencia@ejemplo.com";

    @RegisterExtension
    static final GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.SMTPS)
            .withConfiguration(GreenMailConfiguration.aConfig().withUser(ADDRESS, PASSWORD));

    @TestConfiguration
    static class ClockConfiguration {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(Instant.now());
        }
    }

    @Autowired private MockMvc mvc;
    @Autowired private TestAccounts accounts;
    @Autowired private MailboxService mailboxes;
    @Autowired private IngestionRecorder ingestion;
    @Autowired private BlProcessingService processing;
    @Autowired private SenderNoticeService notices;
    @Autowired private MutableClock clock;

    private TestAccounts.Account admin;
    private TestAccounts.Account user;

    @BeforeEach
    void setUp() {
        clock.set(Instant.now());
        admin = accounts.newCompany(Role.ADMIN);
        user = accounts.addUser(admin.client(), Role.USER);
    }

    @Test
    void aUserPreviewsAndSendsACorrectionAsAReplyFromTheMailbox() throws Exception {
        Mailbox mailbox = mailbox(PASSWORD);
        String originalId = "<original-" + UUID.randomUUID() + "@agencia.com>";
        UUID blId = receiveByEmail(mailbox, originalId, rejected());

        perform(get(previewUrl(blId)), user).andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("CORRECTION"))
                .andExpect(jsonPath("$.recipient").value(SENDER))
                .andExpect(jsonPath("$.subject").value("Re: BL para revisar"));
        perform(post(noticesUrl(blId)), user).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"));
        // Un doble clic no genera un segundo aviso.
        perform(post(noticesUrl(blId)), admin).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Ya se pidió un aviso para este resultado"));

        notices.sendDue();

        MimeMessage received = greenMail.getReceivedMessages()[0];
        assertThat(received.getFrom()[0].toString()).isEqualTo(ADDRESS);
        assertThat(received.getAllRecipients()[0].toString()).isEqualTo(SENDER);
        assertThat(received.getHeader("In-Reply-To")[0]).isEqualTo(originalId);
        assertThat((String) received.getContent()).contains("Consignee › CUIT: dice \"30-1\"; debería decir \"30-2\"");
        perform(get(noticesUrl(blId)), user).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("SENT"))
                .andExpect(jsonPath("$[0].sendAttempts").value(1));
        // Ya enviado, el próximo ciclo no lo reenvía.
        notices.sendDue();
        assertThat(greenMail.getReceivedMessages()).hasSize(1);
    }

    @Test
    void onlyProblemsInTheDocumentOfAnEmailedBlAreNotified() throws Exception {
        Mailbox mailbox = mailbox(PASSWORD);
        UUID uploaded = processing.saveNew(admin.client().getId(), admin.user().getId(), pdf(), outcome(rejected()))
                .blId();
        UUID validated = receiveByEmail(mailbox, "<v@a>", new ValidationResult(ValidationResult.Status.VALIDATED,
                List.of(field(FieldResult.MATCH)), null));
        UUID technical = receiveByEmail(mailbox, "<t@a>", error(ErrorReason.CARRIER_NOT_FOUND));
        UUID unreadable = receiveByEmail(mailbox, "<u@a>", error(ErrorReason.DOCUMENT_UNREADABLE));

        perform(get(previewUrl(uploaded)), user).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("El BL no llegó por correo: no hay a quién avisar"));
        perform(get(previewUrl(validated)), user).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("El BL es correcto: no hace falta avisar al remitente"));
        perform(post(noticesUrl(technical)), user).andExpect(status().isConflict());
        perform(get(previewUrl(unreadable)), user).andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("UNREADABLE"));
    }

    @Test
    void anotherCompanyCannotSeeOrNotifyTheBl() throws Exception {
        UUID blId = receiveByEmail(mailbox(PASSWORD), "<o@a>", rejected());
        TestAccounts.Account outsider = accounts.newCompany(Role.ADMIN);

        perform(get(previewUrl(blId)), outsider).andExpect(status().isNotFound());
        perform(post(noticesUrl(blId)), outsider).andExpect(status().isNotFound());
        perform(get(noticesUrl(blId)), outsider).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void aFailingSmtpIsRetriedThenShownAsFailedAndCanBeRequestedAgain() throws Exception {
        Mailbox mailbox = mailbox("contraseña-equivocada");
        UUID blId = receiveByEmail(mailbox, "<r@a>", rejected());
        perform(post(noticesUrl(blId)), user).andExpect(status().isAccepted());

        notices.sendDue();
        perform(get(noticesUrl(blId)), user)
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[0].sendAttempts").value(1))
                .andExpect(jsonPath("$[0].lastError").value("El servidor SMTP rechazó el usuario o la contraseña"));
        // Antes de que venza la espera no se reintenta.
        notices.sendDue();
        clock.advance(Duration.ofMinutes(1));
        notices.sendDue();
        clock.advance(Duration.ofMinutes(5));
        notices.sendDue();
        perform(get(noticesUrl(blId)), user)
                .andExpect(jsonPath("$[0].status").value("FAILED"))
                .andExpect(jsonPath("$[0].sendAttempts").value(3))
                .andExpect(jsonPath("$[0].nextAttemptAt").doesNotExist());

        // El ADMIN corrige la contraseña y alguien vuelve a pedir el aviso.
        mailboxes.update(admin.client().getId(), mailbox.getId(), settings(), PASSWORD);
        perform(post(noticesUrl(blId)), user).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"));
        notices.sendDue();
        assertThat(greenMail.getReceivedMessages()).hasSize(1);
    }

    @Test
    void explainsWhyANoticeCannotBeSentFromTheMailbox() throws Exception {
        Mailbox readOnly = mailboxes.create(admin.client().getId(),
                new Mailbox.Settings("Solo lectura", "localhost", 993, "lectura@empresa.com", null), PASSWORD);
        UUID withoutSmtp = receiveByEmail(readOnly, "<s@a>", rejected());
        perform(get(previewUrl(withoutSmtp)), user).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail")
                        .value("Configurá el SMTP de la casilla \"Solo lectura\" para poder avisar al remitente"));

        Mailbox mailbox = mailbox(PASSWORD);
        UUID blId = receiveByEmail(mailbox, "<d@a>", rejected());
        perform(post(noticesUrl(blId)), user).andExpect(status().isAccepted());
        mailboxes.delete(admin.client().getId(), mailbox.getId());

        notices.sendDue();

        // Sin casilla no tiene sentido reintentar: falla al primer intento y queda registrado.
        perform(get(noticesUrl(blId)), user)
                .andExpect(jsonPath("$[0].status").value("FAILED"))
                .andExpect(jsonPath("$[0].sendAttempts").value(1))
                .andExpect(jsonPath("$[0].lastError")
                        .value("La casilla que recibió el BL se eliminó: no hay desde dónde avisar"));
    }

    private Mailbox mailbox(String password) {
        return mailboxes.create(admin.client().getId(), settings(), password);
    }

    private static Mailbox.Settings settings() {
        return new Mailbox.Settings("Recepción de BL", "localhost", 993, ADDRESS, null, "localhost",
                greenMail.getSmtps().getPort());
    }

    private UUID receiveByEmail(Mailbox mailbox, String messageId, ValidationResult result) {
        IncomingMail mail = new IncomingMail(messageId, SENDER, "BL para revisar", Instant.now(), List.of(), 0);
        String sha256 = (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "");
        return ingestion.record(mailbox.getId(), admin.client().getId(), mail, new IncomingPdf("bl.pdf", pdf()),
                sha256, outcome(result));
    }

    private static ProcessingOutcome outcome(ValidationResult result) {
        return new ProcessingOutcome(result.status() == ValidationResult.Status.ERROR ? null : "ABC123", result);
    }

    private static ValidationResult rejected() {
        return new ValidationResult(ValidationResult.Status.REJECTED, List.of(field(FieldResult.MISMATCH)), null);
    }

    private static ValidationResult error(ErrorReason reason) {
        return new ValidationResult(ValidationResult.Status.ERROR, List.of(), reason);
    }

    private static FieldEvaluation field(FieldResult result) {
        return new FieldEvaluation(DocumentSection.CONSIGNEE, "CUIT", "30-2",
                result == FieldResult.MATCH ? "30-2" : "30-1", result);
    }

    private static byte[] pdf() {
        return "%PDF-1.4 BL".getBytes(StandardCharsets.US_ASCII);
    }

    private static String previewUrl(UUID blId) {
        return "/api/v1/processed-bls/" + blId + "/sender-notice-preview";
    }

    private static String noticesUrl(UUID blId) {
        return "/api/v1/processed-bls/" + blId + "/sender-notices";
    }

    private ResultActions perform(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
            TestAccounts.Account account) throws Exception {
        return mvc.perform(request.header(AUTHORIZATION, account.bearer()));
    }
}
