package com.blvalidator.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;

import javax.sql.DataSource;

import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.TimeMeter;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.jdbc.PrimaryKeyMapper;
import io.github.bucket4j.postgresql.Bucket4jPostgreSQL;
import io.github.bucket4j.postgresql.PostgreSQLSelectForUpdateBasedProxyManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Límite de intentos con Bucket4j. El estado vive en la tabla {@code rate_limit_buckets}, así sobrevive a un
 * reinicio y lo comparten todas las instancias del backend.
 *
 * <p>Bucket4j usa su propia conexión y confirma cada intento enseguida, fuera de la transacción de quien lo llama:
 * un login fallido lanza una excepción que revierte su transacción, pero el intento ya quedó contado.
 */
@Component
public class AttemptLimiter {
    private static final Logger log = LoggerFactory.getLogger(AttemptLimiter.class);
    private static final int CLEANUP_BATCH = 1_000;

    private final PostgreSQLSelectForUpdateBasedProxyManager<String> buckets;

    public AttemptLimiter(DataSource dataSource, Clock clock) {
        this.buckets = Bucket4jPostgreSQL.selectForUpdateBasedBuilder(dataSource)
                .primaryKeyMapper(PrimaryKeyMapper.STRING)
                .table("rate_limit_buckets")
                // El reloj de la aplicación: los tests pueden adelantarlo sin esperar.
                .clientClock(timeMeter(clock))
                // Un balde que se recargó por completo equivale a uno nuevo: se puede borrar.
                .expirationAfterWrite(ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(Duration.ZERO))
                .build();
    }

    /** Gasta un intento de {@code subject} (por ejemplo, "email|ip"); si no quedan, rechaza con 429. */
    public void consume(LimitedAction action, String subject) {
        boolean allowed = buckets.builder()
                .build(key(action, subject), () -> configuration(action))
                .tryConsume(1);
        if (!allowed) {
            throw new TooManyAttemptsException();
        }
    }

    /** Devuelve todos los intentos, por ejemplo después de un login correcto. */
    public void reset(LimitedAction action, String subject) {
        buckets.removeProxy(key(action, subject));
    }

    /** Borra los baldes ya recargados por completo, para que la tabla no crezca con cada IP que pasó una vez. */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT5M")
    void removeExpired() {
        int removed;
        int total = 0;
        do {
            removed = buckets.removeExpired(CLEANUP_BATCH);
            total += removed;
        } while (removed == CLEANUP_BATCH);
        if (total > 0) {
            log.info("Límite de intentos: se borraron {} registros vencidos", total);
        }
    }

    private static BucketConfiguration configuration(LimitedAction action) {
        return BucketConfiguration.builder()
                .addLimit(limit -> limit.capacity(action.maxAttempts())
                        .refillGreedy(action.maxAttempts(), action.refillPeriod()))
                .build();
    }

    // La clave no guarda el email ni la IP: guarda su hash. Visible en el paquete para los tests.
    static String key(LimitedAction action, String subject) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(subject.getBytes(StandardCharsets.UTF_8));
            return action.prefix() + ":" + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 no está disponible", exception);
        }
    }

    private static TimeMeter timeMeter(Clock clock) {
        return new TimeMeter() {
            @Override
            public long currentTimeNanos() {
                Instant now = clock.instant();
                return now.getEpochSecond() * 1_000_000_000L + now.getNano();
            }

            @Override
            public boolean isWallClockBased() {
                return true;
            }
        };
    }
}
