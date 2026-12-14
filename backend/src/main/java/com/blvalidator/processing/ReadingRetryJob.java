package com.blvalidator.processing;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.blvalidator.history.LatestAttempt;
import com.blvalidator.history.ValidationAttemptRepository;
import com.blvalidator.validation.ErrorReason;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Reprocesa solos los BL cuyo último intento falló por el servicio de lectura (Gemini caído o saturado), con
 * esperas crecientes. Después del último reintento, el BL queda en ERROR para que una persona lo reprocese.
 * Pensado para una sola instancia del backend, como las demás tareas.
 */
@Component
@ConditionalOnProperty(name = "blvalidator.reading.retry-enabled", havingValue = "true", matchIfMissing = true)
public class ReadingRetryJob {
    /** Espera desde el último intento según cuántas fallas del servicio lleva el BL: 1 → 5 min, 2 → 15, 3 → 60. */
    static final List<Duration> RETRY_DELAYS = List.of(
            Duration.ofMinutes(5), Duration.ofMinutes(15), Duration.ofMinutes(60));

    private static final Logger log = LoggerFactory.getLogger(ReadingRetryJob.class);

    private final ValidationAttemptRepository attempts;
    private final BlReviewService review;
    private final Clock clock;

    public ReadingRetryJob(ValidationAttemptRepository attempts, BlReviewService review, Clock clock) {
        this.attempts = attempts;
        this.review = review;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${blvalidator.reading.retry-check-interval:PT1M}",
            initialDelayString = "${blvalidator.reading.retry-initial-delay:PT1M}")
    public void retryFailedReadings() {
        Instant now = clock.instant();
        for (LatestAttempt latest : attempts.findLatestWithReason(ErrorReason.READING_SERVICE_FAILED)) {
            UUID blId = latest.blId();
            if (!isDue(blId, latest.createdAt(), now)) {
                continue;
            }
            // Un BL que falla no debe frenar a los demás.
            try {
                review.retryAfterServiceFailure(latest.clientId(), blId);
            } catch (IllegalStateException exception) {
                // Lo está reprocesando una persona o ya cambió de estado: no hay nada que hacer.
                log.debug("Se omite el reintento automático del BL {}: {}", blId, exception.getMessage());
            } catch (RuntimeException exception) {
                log.warn("Falló el reintento automático del BL {}: {}", blId, exception.getClass().getSimpleName());
            }
        }
    }

    private boolean isDue(UUID blId, Instant lastAttemptAt, Instant now) {
        long failures = attempts.countByBlIdAndErrorReason(blId, ErrorReason.READING_SERVICE_FAILED);
        if (failures < 1 || failures > RETRY_DELAYS.size()) {
            return false;
        }
        return !lastAttemptAt.plus(RETRY_DELAYS.get((int) failures - 1)).isAfter(now);
    }
}
