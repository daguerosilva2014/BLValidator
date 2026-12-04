package com.blvalidator.processing;

import java.time.Clock;
import java.util.Objects;
import java.util.UUID;

import com.blvalidator.common.NotFoundException;
import com.blvalidator.history.BlDocument;
import com.blvalidator.history.BlDocumentRepository;
import com.blvalidator.history.BlHistoryService;
import com.blvalidator.history.ProcessedBl;
import com.blvalidator.history.ProcessedBlRepository;
import com.blvalidator.history.ValidationAttempt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Guarda el resultado de un procesamiento ya evaluado. Cada método es una transacción corta:
 * la lectura con IA ocurre antes, fuera de toda transacción.
 */
@Service
public class BlProcessingService {
    private static final Logger log = LoggerFactory.getLogger(BlProcessingService.class);

    private final BlHistoryService history;
    private final ProcessedBlRepository bls;
    private final BlDocumentRepository documents;
    private final Clock clock;

    public BlProcessingService(BlHistoryService history, ProcessedBlRepository bls,
                               BlDocumentRepository documents, Clock clock) {
        this.history = history;
        this.bls = bls;
        this.documents = documents;
        this.clock = clock;
    }

    /** Crea un BL subido por una persona, con su PDF y su primer intento. {@code userId} es quien lo subió. */
    @Transactional
    public BlProcessingResult saveNew(UUID clientId, UUID userId, byte[] pdf, ProcessingOutcome outcome) {
        return save(clientId, userId, pdf, outcome, null, false);
    }

    /** Crea un BL recibido por correo: sin autor y con el remitente como origen. */
    @Transactional
    public BlProcessingResult saveReceivedByEmail(UUID clientId, byte[] pdf, ProcessingOutcome outcome,
                                                  String sender) {
        return save(clientId, null, pdf, outcome, sender, true);
    }

    private BlProcessingResult save(UUID clientId, UUID userId, byte[] pdf, ProcessingOutcome outcome,
                                    String sender, boolean receivedByEmail) {
        if (pdf == null || pdf.length == 0 || outcome == null) {
            throw new IllegalArgumentException("El PDF y el resultado son obligatorios");
        }
        ProcessedBl bl = history.createBl(clientId, outcome.blNumber());
        if (receivedByEmail) {
            bl.markReceivedByEmail(sender);
        }
        documents.save(new BlDocument(bl, pdf, clock.instant()));
        ValidationAttempt attempt = history.saveAttempt(clientId, bl.getId(), userId, outcome.validation());
        return new BlProcessingResult(bl.getId(), attempt.getId(), outcome.validation());
    }

    /** Agrega el intento de un reproceso y libera el candado del BL. */
    @Transactional
    public BlProcessingResult saveRetry(UUID clientId, UUID userId, UUID blId, ProcessingOutcome outcome) {
        if (clientId == null || userId == null || blId == null || outcome == null) {
            throw new IllegalArgumentException("La empresa, el usuario, el BL y el resultado son obligatorios");
        }
        ProcessedBl bl = bls.findByIdAndClientIdForUpdate(blId, clientId)
                .orElseThrow(() -> new NotFoundException("El BL no está disponible"));
        String readNumber = outcome.blNumber() == null ? null : outcome.blNumber().strip();
        if (bl.getBlNumber() != null && readNumber != null && !Objects.equals(bl.getBlNumber(), readNumber)) {
            // Se conserva el número original: cambiarlo haría que el historial mezcle documentos distintos.
            log.warn("El reproceso del BL {} leyó un número distinto del guardado; se conserva el original", blId);
        }
        bl.assignNumberIfMissing(readNumber);
        bl.finishProcessing();
        ValidationAttempt attempt = history.saveAttempt(clientId, blId, userId, outcome.validation());
        return new BlProcessingResult(blId, attempt.getId(), outcome.validation());
    }
}
