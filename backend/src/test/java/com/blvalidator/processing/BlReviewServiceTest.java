package com.blvalidator.processing;

import static com.blvalidator.validation.DocumentSection.CONSIGNEE;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.blvalidator.auth.Role;
import com.blvalidator.auth.TestAccounts;
import com.blvalidator.carrier.CarrierService;
import com.blvalidator.common.NotFoundException;
import com.blvalidator.history.AttemptDetails;
import com.blvalidator.history.BlHistory;
import com.blvalidator.reading.BlDocumentReader;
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
 * Sin @Transactional a propósito: cada paso del reproceso debe confirmar su propia transacción,
 * como en producción, para que el candado sea visible desde otro hilo.
 */
@SpringBootTest
class BlReviewServiceTest {
    private static final byte[] PDF = "%PDF-1.7 prueba".getBytes(StandardCharsets.US_ASCII);

    @Autowired private BlReviewService review;
    @Autowired private PdfProcessingService pdfProcessing;
    @Autowired private TestAccounts accounts;
    @Autowired private TemplateService templates;
    @Autowired private CarrierService carriers;
    @Autowired private JdbcTemplate jdbc;
    @MockBean private BlDocumentReader reader;

    private UUID clientId;
    private UUID userId;
    private Template template;
    private TemplateField field;

    @BeforeEach
    void createCompany() {
        TestAccounts.Account account = accounts.newCompany(Role.USER);
        clientId = account.client().getId();
        userId = account.user().getId();
        template = templates.create(clientId, "Plantilla");
        field = templates.addField(clientId, template.getId(), CONSIGNEE, "Nombre", "Empresa ejemplo");
        when(reader.readBlNumber(any())).thenReturn(new ReadValue(ReadingStatus.FOUND, "TSTQ123"));
        when(reader.readFields(any(), any())).thenReturn(List.of(
                new FieldReading(field.getId(), new ReadValue(ReadingStatus.FOUND, "Empresa ejemplo"))));
    }

    @Test
    void reprocessingAfterCreatingTheCarrierValidatesAndKeepsThePreviousAttempt() {
        UUID blId = uploadWithoutCarrier();
        carriers.create(clientId, template.getId(), "Naviera", "TSTQ");

        BlHistory history = review.reprocess(clientId, userId, blId);

        assertThat(history.attempts()).extracting(AttemptDetails::status)
                .containsExactly(ValidationResult.Status.ERROR, ValidationResult.Status.VALIDATED);
        assertThat(history.attempts().getFirst().errorReason()).isEqualTo(ErrorReason.CARRIER_NOT_FOUND);
        assertThat(lockOf(blId)).isNull();
    }

    @Test
    void onlyABlInErrorCanBeReprocessed() {
        carriers.create(clientId, template.getId(), "Naviera", "TSTQ");
        UUID blId = pdfProcessing.process(clientId, userId, PDF).blId();

        assertThatThrownBy(() -> review.reprocess(clientId, userId, blId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Solo se puede reprocesar un BL en ERROR");
    }

    @Test
    void anActiveLockRejectsTheReprocessAndAnExpiredOneIsIgnored() {
        UUID blId = uploadWithoutCarrier();
        setLock(blId, OffsetDateTime.now());

        assertThatThrownBy(() -> review.reprocess(clientId, userId, blId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("El BL ya se está reprocesando");

        setLock(blId, OffsetDateTime.now().minus(BlReviewService.LOCK_TIMEOUT).minusMinutes(1));
        assertThat(review.reprocess(clientId, userId, blId).attempts()).hasSize(2);
    }

    @Test
    void aFailedReprocessReleasesTheLock() {
        UUID blId = uploadWithoutCarrier();
        when(reader.readBlNumber(any())).thenThrow(new IllegalArgumentException("Respuesta inesperada"));

        assertThatThrownBy(() -> review.reprocess(clientId, userId, blId))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(lockOf(blId)).isNull();
        assertThat(attemptCount(blId)).isEqualTo(1);
    }

    @Test
    void aBlWhoseDocumentWasDeletedCannotBeReprocessed() {
        UUID blId = uploadWithoutCarrier();
        jdbc.update("DELETE FROM bl_documents WHERE bl_id = ?", blId);

        assertThatThrownBy(() -> review.reprocess(clientId, userId, blId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("El documento ya no está disponible");
        assertThatThrownBy(() -> review.document(clientId, blId)).isInstanceOf(NotFoundException.class);
        assertThat(lockOf(blId)).isNull();
    }

    @Test
    void onlyAnUnreadableDocumentCanBeApprovedManually() {
        UUID notUnreadable = uploadWithoutCarrier();
        when(reader.readBlNumber(any())).thenReturn(new ReadValue(ReadingStatus.UNREADABLE, null));
        UUID unreadable = pdfProcessing.process(clientId, userId, PDF).blId();

        assertThatThrownBy(() -> review.approve(clientId, userId, notUnreadable))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Solo se puede aprobar manualmente un BL con documento ilegible");

        BlHistory history = review.approve(clientId, userId, unreadable);
        AttemptDetails approval = history.attempts().getLast();
        assertThat(approval.status()).isEqualTo(ValidationResult.Status.VALIDATED);
        assertThat(approval.approvedManually()).isTrue();
        assertThat(approval.createdByEmail()).isNotNull();
        assertThat(approval.fields()).isEmpty();
        assertThatThrownBy(() -> review.approve(clientId, userId, unreadable))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aBlBeingReprocessedCannotBeApproved() {
        when(reader.readBlNumber(any())).thenReturn(new ReadValue(ReadingStatus.UNREADABLE, null));
        UUID blId = pdfProcessing.process(clientId, userId, PDF).blId();
        setLock(blId, OffsetDateTime.now());

        assertThatThrownBy(() -> review.approve(clientId, userId, blId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("El BL se está reprocesando");
    }

    @Test
    void returnsTheOriginalDocument() {
        UUID blId = uploadWithoutCarrier();

        assertThat(review.document(clientId, blId)).isEqualTo(PDF);
    }

    @Test
    void twoSimultaneousReprocessesReadTheDocumentOnlyOnce() throws Exception {
        UUID blId = uploadWithoutCarrier();
        carriers.create(clientId, template.getId(), "Naviera", "TSTQ");
        clearInvocations(reader);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch releaseReader = new CountDownLatch(1);
        // El lector falso se queda esperando hasta que el otro pedido haya terminado:
        // así los dos reprocesos se superponen de verdad.
        when(reader.readBlNumber(any())).thenAnswer(invocation -> {
            releaseReader.await(5, SECONDS);
            return new ReadValue(ReadingStatus.FOUND, "TSTQ123");
        });
        Callable<String> reprocess = () -> {
            start.await();
            try {
                review.reprocess(clientId, userId, blId);
                return "ok";
            } catch (IllegalStateException exception) {
                releaseReader.countDown();
                return exception.getMessage();
            }
        };

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<String> first = pool.submit(reprocess);
            Future<String> second = pool.submit(reprocess);
            start.countDown();

            assertThat(List.of(first.get(10, SECONDS), second.get(10, SECONDS)))
                    .containsExactlyInAnyOrder("ok", "El BL ya se está reprocesando");
        } finally {
            pool.shutdownNow();
        }
        verify(reader, times(1)).readBlNumber(any());
        assertThat(attemptCount(blId)).isEqualTo(2);
        assertThat(lockOf(blId)).isNull();
    }

    private UUID uploadWithoutCarrier() {
        BlProcessingResult result = pdfProcessing.process(clientId, userId, PDF);
        assertThat(result.validation().errorReason()).isEqualTo(ErrorReason.CARRIER_NOT_FOUND);
        return result.blId();
    }

    private void setLock(UUID blId, OffsetDateTime startedAt) {
        jdbc.update("UPDATE processed_bls SET processing_started_at = ? WHERE id = ?", startedAt, blId);
    }

    private OffsetDateTime lockOf(UUID blId) {
        return jdbc.queryForObject("SELECT processing_started_at FROM processed_bls WHERE id = ?",
                OffsetDateTime.class, blId);
    }

    private int attemptCount(UUID blId) {
        return jdbc.queryForObject("SELECT count(*) FROM validation_attempts WHERE bl_id = ?", Integer.class, blId);
    }
}
