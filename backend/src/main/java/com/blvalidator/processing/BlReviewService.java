package com.blvalidator.processing;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import com.blvalidator.common.AuditAction;
import com.blvalidator.common.AuditTrail;
import com.blvalidator.common.NotFoundException;
import com.blvalidator.history.BlDocument;
import com.blvalidator.history.BlDocumentRepository;
import com.blvalidator.history.BlHistory;
import com.blvalidator.history.BlHistoryService;
import com.blvalidator.history.ProcessedBl;
import com.blvalidator.history.ProcessedBlRepository;
import com.blvalidator.history.ValidationAttempt;
import com.blvalidator.history.ValidationAttemptRepository;
import com.blvalidator.validation.ErrorReason;
import com.blvalidator.validation.ValidationResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Acciones de revisión sobre un BL en ERROR: reprocesarlo, aprobarlo manualmente y ver su PDF. */
@Service
public class BlReviewService {
    /**
     * Un candado más viejo se considera abandonado (por ejemplo, si el servidor se reinició a mitad). Debe superar
     * lo que puede tardar un reproceso: dos lecturas de hasta 90 s, cada una con un reintento (unos 6 minutos).
     */
    static final Duration LOCK_TIMEOUT = Duration.ofMinutes(10);

    private final ProcessedBlRepository bls;
    private final ValidationAttemptRepository attempts;
    private final BlDocumentRepository documents;
    private final PdfProcessingService pdfProcessing;
    private final BlProcessingService processing;
    private final BlHistoryService history;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final AuditTrail audit;

    public BlReviewService(ProcessedBlRepository bls, ValidationAttemptRepository attempts,
                           BlDocumentRepository documents, PdfProcessingService pdfProcessing,
                           BlProcessingService processing, BlHistoryService history,
                           TransactionTemplate transactions, Clock clock, AuditTrail audit) {
        this.bls = bls;
        this.attempts = attempts;
        this.documents = documents;
        this.pdfProcessing = pdfProcessing;
        this.processing = processing;
        this.history = history;
        this.transactions = transactions;
        this.clock = clock;
        this.audit = audit;
    }

    /**
     * Se hace en tres pasos para no tener una transacción abierta durante la lectura con IA:
     * (1) tomar el candado en una transacción corta, (2) evaluar sin transacción y
     * (3) guardar el intento y liberar el candado en otra transacción corta.
     */
    public BlHistory reprocess(UUID clientId, UUID userId, UUID blId) {
        requireIds(clientId, userId, blId);
        reprocessAs(clientId, userId, blId, false);
        return history.getHistory(clientId, blId);
    }

    /**
     * Reproceso automático de {@link ReadingRetryJob}: sin autor, y solo si el último intento sigue siendo una
     * falla del servicio de lectura (si una persona lo reprocesó entre medio, no hace nada).
     */
    public void retryAfterServiceFailure(UUID clientId, UUID blId) {
        if (clientId == null || blId == null) {
            throw new IllegalArgumentException("La empresa y el BL son obligatorios");
        }
        reprocessAs(clientId, null, blId, true);
    }

    private void reprocessAs(UUID clientId, UUID userId, UUID blId, boolean onlyAfterServiceFailure) {
        byte[] pdf = transactions.execute(status -> lockForReprocessing(clientId, blId, onlyAfterServiceFailure));
        try {
            ProcessingOutcome outcome = pdfProcessing.evaluate(clientId, pdf);
            processing.saveRetry(clientId, userId, blId, outcome);
        } catch (RuntimeException exception) {
            // Sin esto, el BL quedaría bloqueado hasta que venza el candado.
            transactions.executeWithoutResult(status -> releaseLock(clientId, blId));
            throw exception;
        }
    }

    public BlHistory approve(UUID clientId, UUID userId, UUID blId) {
        requireIds(clientId, userId, blId);
        transactions.executeWithoutResult(status -> {
            ProcessedBl bl = findForUpdate(clientId, blId);
            ValidationAttempt latest = latestAttempt(clientId, blId);
            if (latest.getStatus() != ValidationResult.Status.ERROR
                    || latest.getErrorReason() != ErrorReason.DOCUMENT_UNREADABLE) {
                throw new IllegalStateException("Solo se puede aprobar manualmente un BL con documento ilegible");
            }
            if (bl.isProcessing(clock.instant(), LOCK_TIMEOUT)) {
                throw new IllegalStateException("El BL se está reprocesando");
            }
            history.saveManualApproval(clientId, blId, userId);
            audit.record(clientId, AuditAction.BL_APPROVED_MANUALLY, blId, "BL "
                    + (bl.getBlNumber() == null ? "sin número" : bl.getBlNumber())
                    + " aprobado manualmente, sin comparación automática");
        });
        return history.getHistory(clientId, blId);
    }

    @Transactional(readOnly = true)
    public byte[] document(UUID clientId, UUID blId) {
        if (clientId == null || blId == null) {
            throw new IllegalArgumentException("La empresa y el BL son obligatorios");
        }
        return documents.findByBlIdAndBlClientId(blId, clientId)
                .map(BlDocument::getContent)
                .orElseThrow(() -> new NotFoundException("El documento no está disponible"));
    }

    private byte[] lockForReprocessing(UUID clientId, UUID blId, boolean onlyAfterServiceFailure) {
        ProcessedBl bl = findForUpdate(clientId, blId);
        ValidationAttempt latest = latestAttempt(clientId, blId);
        if (latest.getStatus() != ValidationResult.Status.ERROR) {
            throw new IllegalStateException("Solo se puede reprocesar un BL en ERROR");
        }
        if (onlyAfterServiceFailure && latest.getErrorReason() != ErrorReason.READING_SERVICE_FAILED) {
            throw new IllegalStateException("El último intento ya no es una falla del servicio de lectura");
        }
        if (bl.isProcessing(clock.instant(), LOCK_TIMEOUT)) {
            throw new IllegalStateException("El BL ya se está reprocesando");
        }
        byte[] pdf = documents.findByBlIdAndBlClientId(blId, clientId)
                .map(BlDocument::getContent)
                .orElseThrow(() -> new IllegalStateException("El documento ya no está disponible"));
        bl.startProcessing(clock.instant());
        return pdf;
    }

    private void releaseLock(UUID clientId, UUID blId) {
        bls.findByIdAndClientIdForUpdate(blId, clientId).ifPresent(ProcessedBl::finishProcessing);
    }

    private ProcessedBl findForUpdate(UUID clientId, UUID blId) {
        return bls.findByIdAndClientIdForUpdate(blId, clientId)
                .orElseThrow(() -> new NotFoundException("El BL no está disponible"));
    }

    private ValidationAttempt latestAttempt(UUID clientId, UUID blId) {
        return attempts.findFirstByBlIdAndBlClientIdOrderByCreatedAtDesc(blId, clientId)
                .orElseThrow(() -> new IllegalStateException("El BL no tiene intentos"));
    }

    private static void requireIds(UUID clientId, UUID userId, UUID blId) {
        if (clientId == null || userId == null || blId == null) {
            throw new IllegalArgumentException("La empresa, el usuario y el BL son obligatorios");
        }
    }
}
