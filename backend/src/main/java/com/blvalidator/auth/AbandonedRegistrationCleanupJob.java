package com.blvalidator.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Borra las altas que nadie activó: empresas cuyo ADMIN no eligió la contraseña dentro del plazo. Así el email
 * queda libre para registrarse de nuevo y la base no acumula empresas vacías (ADR 0015).
 */
@Component
public class AbandonedRegistrationCleanupJob {
    private static final Logger log = LoggerFactory.getLogger(AbandonedRegistrationCleanupJob.class);

    // Una empresa está abandonada si tiene usuarios, ninguno con contraseña ni creado dentro del plazo, y ningún
    // enlace vigente (alguien pudo pedir "Olvidé mi contraseña" el último día). Sin enlace vigente nadie puede
    // activarla mientras se borra. Las que tienen auditoría no se tocan: el registro es de solo agregado.
    private static final String ABANDONED_CLIENTS = """
            SELECT c.id FROM clients c
            WHERE EXISTS (SELECT 1 FROM users u WHERE u.client_id = c.id)
              AND NOT EXISTS (SELECT 1 FROM users u WHERE u.client_id = c.id
                              AND (u.password_hash IS NOT NULL OR u.created_at > :createdBefore))
              AND NOT EXISTS (SELECT 1 FROM password_tokens t JOIN users u ON u.id = t.user_id
                              WHERE u.client_id = c.id AND t.used_at IS NULL AND t.expires_at > :now)
              AND NOT EXISTS (SELECT 1 FROM audit_events a WHERE a.client_id = c.id)
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;
    private final Duration abandonedAfter;

    public AbandonedRegistrationCleanupJob(NamedParameterJdbcTemplate jdbc, Clock clock,
                                           @Value("${blvalidator.registration.abandoned-after:7d}")
                                           Duration abandonedAfter) {
        if (abandonedAfter.isNegative() || abandonedAfter.isZero()) {
            throw new IllegalArgumentException("El plazo para borrar altas abandonadas debe ser positivo");
        }
        this.jdbc = jdbc;
        this.clock = clock;
        this.abandonedAfter = abandonedAfter;
    }

    // Todos los días a las 3:30 de la mañana, hora del servidor.
    @Scheduled(cron = "0 30 3 * * *")
    @Transactional
    public void deleteAbandonedRegistrations() {
        Instant now = clock.instant();
        Instant createdBefore = now.minus(abandonedAfter);
        List<UUID> clientIds = jdbc.queryForList(ABANDONED_CLIENTS,
                Map.of("createdBefore", utc(createdBefore), "now", utc(now)), UUID.class);
        if (!clientIds.isEmpty()) {
            Map<String, Object> ids = Map.of("ids", clientIds);
            // De las hojas a la raíz, por las claves foráneas.
            jdbc.update("DELETE FROM password_tokens WHERE user_id IN "
                    + "(SELECT id FROM users WHERE client_id IN (:ids))", ids);
            jdbc.update("DELETE FROM users WHERE client_id IN (:ids)", ids);
            jdbc.update("DELETE FROM clients WHERE id IN (:ids)", ids);
        }
        log.info("Altas abandonadas: se borraron {} empresas sin activar creadas antes de {}",
                clientIds.size(), createdBefore);
    }

    // El driver de PostgreSQL no acepta Instant como parámetro; OffsetDateTime sí.
    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
