package com.blvalidator.history;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Borra los PDF vencidos. Los BL y sus intentos se conservan: solo se borra el documento. */
@Component
public class DocumentRetentionJob {
    private static final Logger log = LoggerFactory.getLogger(DocumentRetentionJob.class);

    private final BlDocumentRepository documents;
    private final Clock clock;
    private final Duration retention;

    public DocumentRetentionJob(BlDocumentRepository documents, Clock clock,
                                @Value("${blvalidator.documents.retention:7d}") Duration retention) {
        if (retention.isNegative() || retention.isZero()) {
            throw new IllegalArgumentException("El plazo de retención de documentos debe ser positivo");
        }
        this.documents = documents;
        this.clock = clock;
        this.retention = retention;
    }

    // Todos los días a las 3 de la mañana, hora del servidor.
    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void deleteExpiredDocuments() {
        Instant limit = clock.instant().minus(retention);
        int deleted = documents.deleteUploadedBefore(limit);
        log.info("Retención de documentos: se borraron {} PDF subidos antes de {}", deleted, limit);
    }
}
