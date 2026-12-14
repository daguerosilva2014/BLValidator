package com.blvalidator.processing;

import static com.blvalidator.template.DocumentSection.CONSIGNEE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.blvalidator.auth.Role;
import com.blvalidator.auth.TestAccounts;
import com.blvalidator.carrier.CarrierService;
import com.blvalidator.common.NotFoundException;
import com.blvalidator.history.AttemptDetails;
import com.blvalidator.history.BlHistory;
import com.blvalidator.history.BlHistoryService;
import com.blvalidator.history.ValidationAttemptRepository;
import com.blvalidator.reading.BlDocumentReader;
import com.blvalidator.reading.DocumentReadingException;
import com.blvalidator.reading.FieldReading;
import com.blvalidator.reading.ReadValue;
import com.blvalidator.reading.ReadingStatus;
import com.blvalidator.template.Template;
import com.blvalidator.template.TemplateField;
import com.blvalidator.template.TemplateService;
import com.blvalidator.validation.ErrorReason;
import com.blvalidator.validation.ValidationResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Sin @Transactional, como BlReviewServiceTest: el reproceso confirma sus propias transacciones. La tarea se
 * construye a mano porque en los tests está desactivada ({@code blvalidator.reading.retry-enabled: false}).
 * La antigüedad de los intentos se simula moviendo {@code created_at} hacia atrás.
 */
@SpringBootTest
class ReadingRetryJobTest {
    private static final ValidationResult SERVICE_FAILED = new ValidationResult(
            ValidationResult.Status.ERROR, List.of(), ErrorReason.READING_SERVICE_FAILED);

    @Autowired private PdfProcessingService pdfProcessing;
    @Autowired private BlReviewService review;
    @Autowired private BlHistoryService history;
    @Autowired private ValidationAttemptRepository attempts;
    @Autowired private TestAccounts accounts;
    @Autowired private TemplateService templates;
    @Autowired private CarrierService carriers;
    @Autowired private JdbcTemplate jdbc;
    @MockBean private BlDocumentReader reader;

    private ReadingRetryJob job;
    private UUID clientId;
    private UUID userId;
    private TemplateField field;

    @BeforeEach
    void setUp() {
        job = new ReadingRetryJob(attempts, review, Clock.systemUTC());
        TestAccounts.Account account = accounts.newCompany(Role.USER);
        clientId = account.client().getId();
        userId = account.user().getId();
        Template template = templates.create(clientId, "Plantilla");
        field = templates.addField(clientId, template.getId(), CONSIGNEE, "Nombre", "Empresa ejemplo");
        carriers.create(clientId, template.getId(), "Naviera", "TSTR");
        readerWorks();
    }

    @Test
    void aDueFailureIsReprocessedBySystemAndAudited() {
        UUID blId = uploadWhileGeminiFails();
        olderBy(blId, 6);

        job.retryFailedReadings();

        BlHistory result = history.getHistory(clientId, blId);
        assertThat(result.attempts()).extracting(AttemptDetails::status)
                .containsExactly(ValidationResult.Status.ERROR, ValidationResult.Status.VALIDATED);
        assertThat(result.attempts().getLast().createdByEmail()).isNull();
        Map<String, Object> event = jdbc.queryForMap("SELECT actor_user_id, summary FROM audit_events "
                + "WHERE target_id = ? AND action = 'BL_REPROCESSED'", blId);
        assertThat(event.get("actor_user_id")).isNull();
        assertThat((String) event.get("summary")).contains("reprocesado automáticamente");
        assertThat(lockOf(blId)).isNull();
    }

    @Test
    void aRecentFailureWaitsFiveMinutes() {
        UUID blId = uploadWhileGeminiFails();
        olderBy(blId, 2);

        job.retryFailedReadings();

        assertThat(attemptCount(blId)).isEqualTo(1);
    }

    @Test
    void theWaitGrowsWithEachFailure() {
        UUID blId = uploadWhileGeminiFails();
        olderBy(blId, 1);
        history.saveAttempt(clientId, blId, SERVICE_FAILED);
        // Dos fallas, la última hace 10 minutos: la segunda espera es de 15.
        olderBy(blId, 10);

        job.retryFailedReadings();
        assertThat(attemptCount(blId)).isEqualTo(2);

        olderBy(blId, 6);
        job.retryFailedReadings();
        assertThat(attemptCount(blId)).isEqualTo(3);
    }

    @Test
    void stopsAfterFourFailures() {
        UUID blId = uploadWhileGeminiFails();
        for (int i = 0; i < 3; i++) {
            olderBy(blId, 1);
            history.saveAttempt(clientId, blId, SERVICE_FAILED);
        }
        olderBy(blId, 120);

        job.retryFailedReadings();

        assertThat(attemptCount(blId)).isEqualTo(4);
    }

    @Test
    void ignoresBlsWithoutDocumentOrWithOtherErrors() {
        UUID withoutDocument = uploadWhileGeminiFails();
        jdbc.update("DELETE FROM bl_documents WHERE bl_id = ?", withoutDocument);
        when(reader.readBlNumber(any())).thenReturn(new ReadValue(ReadingStatus.FOUND, "OTRA123"));
        UUID unknownCarrier = pdfProcessing.process(clientId, userId, pdf("otra")).blId();
        olderBy(withoutDocument, 6);
        olderBy(unknownCarrier, 6);

        job.retryFailedReadings();

        assertThat(attemptCount(withoutDocument)).isEqualTo(1);
        assertThat(attemptCount(unknownCarrier)).isEqualTo(1);
        assertThatThrownBy(() -> review.retryAfterServiceFailure(clientId, unknownCarrier))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("El último intento ya no es una falla del servicio de lectura");
    }

    @Test
    void skipsABlThatIsBeingReprocessed() {
        UUID blId = uploadWhileGeminiFails();
        olderBy(blId, 6);
        jdbc.update("UPDATE processed_bls SET processing_started_at = ? WHERE id = ?", OffsetDateTime.now(), blId);

        job.retryFailedReadings();

        assertThat(attemptCount(blId)).isEqualTo(1);
        assertThat(lockOf(blId)).isNotNull();
    }

    @Test
    void aFailingBlDoesNotStopTheOthers() {
        byte[] broken = pdf("rompe-el-lector");
        when(reader.readBlNumber(any())).thenThrow(new DocumentReadingException("Gemini respondió 503"));
        UUID first = pdfProcessing.process(clientId, userId, broken).blId();
        UUID second = pdfProcessing.process(clientId, userId, pdf("sano")).blId();
        readerWorks();
        when(reader.readBlNumber(argThat(content -> Arrays.equals(content, broken))))
                .thenThrow(new IllegalArgumentException("Respuesta inesperada"));
        olderBy(first, 7);
        olderBy(second, 6);

        job.retryFailedReadings();

        assertThat(attemptCount(first)).isEqualTo(1);
        assertThat(lockOf(first)).isNull();
        assertThat(attemptCount(second)).isEqualTo(2);
    }

    @Test
    void eachRetryStaysInItsCompany() {
        UUID ours = uploadWhileGeminiFails();
        TestAccounts.Account other = accounts.newCompany(Role.USER);
        UUID otherClientId = other.client().getId();
        when(reader.readBlNumber(any())).thenThrow(new DocumentReadingException("Gemini respondió 503"));
        UUID theirs = pdfProcessing.process(otherClientId, other.user().getId(), pdf("otra-empresa")).blId();
        readerWorks();
        olderBy(ours, 6);
        olderBy(theirs, 6);

        job.retryFailedReadings();

        assertThat(history.getHistory(clientId, ours).attempts()).hasSize(2);
        // La otra empresa no tiene la naviera TSTR: su reintento no usa la configuración de esta.
        assertThat(history.getHistory(otherClientId, theirs).attempts().getLast().errorReason())
                .isEqualTo(ErrorReason.CARRIER_NOT_FOUND);
        assertThatThrownBy(() -> history.getHistory(clientId, theirs)).isInstanceOf(NotFoundException.class);
    }

    private UUID uploadWhileGeminiFails() {
        when(reader.readBlNumber(any())).thenThrow(new DocumentReadingException("Gemini respondió 503"));
        BlProcessingResult result = pdfProcessing.process(clientId, userId, pdf(UUID.randomUUID().toString()));
        assertThat(result.validation().errorReason()).isEqualTo(ErrorReason.READING_SERVICE_FAILED);
        readerWorks();
        return result.blId();
    }

    private void readerWorks() {
        reset(reader);
        when(reader.readBlNumber(any())).thenReturn(new ReadValue(ReadingStatus.FOUND, "TSTR123"));
        when(reader.readFields(any(), any())).thenReturn(List.of(
                new FieldReading(field.getId(), new ReadValue(ReadingStatus.FOUND, "Empresa ejemplo"))));
    }

    private static byte[] pdf(String marker) {
        return ("%PDF-1.7 " + marker).getBytes(StandardCharsets.US_ASCII);
    }

    /** Mueve todos los intentos del BL hacia atrás, conservando su orden. */
    private void olderBy(UUID blId, int minutes) {
        jdbc.update("UPDATE validation_attempts SET created_at = created_at - make_interval(mins => ?) "
                + "WHERE bl_id = ?", minutes, blId);
    }

    private OffsetDateTime lockOf(UUID blId) {
        return jdbc.queryForObject("SELECT processing_started_at FROM processed_bls WHERE id = ?",
                OffsetDateTime.class, blId);
    }

    private int attemptCount(UUID blId) {
        return jdbc.queryForObject("SELECT count(*) FROM validation_attempts WHERE bl_id = ?", Integer.class, blId);
    }
}
