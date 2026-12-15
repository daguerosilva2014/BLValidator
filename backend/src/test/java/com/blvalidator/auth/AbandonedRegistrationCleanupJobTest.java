package com.blvalidator.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.blvalidator.client.ClientRepository;
import com.blvalidator.common.AuditAction;
import com.blvalidator.common.AuditTrail;
import com.blvalidator.common.MutableClock;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class AbandonedRegistrationCleanupJobTest {
    @TestConfiguration
    static class ClockConfiguration {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(Instant.parse("2026-12-01T12:00:00Z"));
        }
    }

    @Autowired private MutableClock clock;
    @Autowired private AuthService auth;
    @Autowired private AbandonedRegistrationCleanupJob job;
    @Autowired private UserRepository users;
    @Autowired private ClientRepository clients;
    @Autowired private TestAccounts accounts;
    @Autowired private AuditTrail audit;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    @Test
    void deletesAnOldAbandonedRegistrationAndFreesItsEmail() {
        String email = register();
        UUID clientId = clientOf(email);

        runJobAfter(Duration.ofDays(7).plusMinutes(1));

        assertThat(users.findByEmail(email)).isEmpty();
        assertThat(clients.findById(clientId)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM password_tokens t JOIN users u ON u.id = t.user_id "
                + "WHERE u.email = ?", Integer.class, email)).isZero();
        // El email quedó libre: registrarse de nuevo crea otra empresa en lugar de mandar el aviso.
        auth.register("Otra vez SA", email, randomIp());
        assertThat(clientOf(email)).isNotEqualTo(clientId);
    }

    @Test
    void keepsARegistrationYoungerThanTheLimit() {
        String email = register();

        runJobAfter(Duration.ofDays(6));

        assertThat(users.findByEmail(email)).isPresent();
    }

    @Test
    void keepsAnAbandonedRegistrationWithAValidRecoveryLink() {
        String email = register();
        // Pidió "Olvidé mi contraseña" el último día y todavía no usó el enlace (vale 30 minutos).
        clock.advance(Duration.ofDays(7).minusMinutes(10));
        auth.requestPasswordReset(email, randomIp());

        runJobAfter(Duration.ofMinutes(20));

        assertThat(users.findByEmail(email)).isPresent();
    }

    @Test
    void keepsAnActiveCompanyEvenWithAnOldPendingInvitation() {
        TestAccounts.Account admin = accounts.newCompany(Role.ADMIN);
        User invited = users.save(new User(UUID.randomUUID(), admin.client(), TestAccounts.randomEmail(), Role.USER,
                null, clock.instant()));

        runJobAfter(Duration.ofDays(30));

        assertThat(users.findById(invited.getId())).isPresent();
        assertThat(clients.findById(admin.client().getId())).isPresent();
    }

    @Test
    void neverTouchesACompanyWithAuditEvents() {
        // Las altas anteriores a este cambio se auditaban al registrarse; esas filas no se pueden borrar.
        String email = register();
        User admin = users.findByEmail(email).orElseThrow();
        audit.recordAs(admin.getId(), admin.getClient().getId(), AuditAction.COMPANY_REGISTERED,
                admin.getClient().getId(), "Alta anterior a la activación");

        runJobAfter(Duration.ofDays(30));

        assertThat(users.findByEmail(email)).isPresent();
    }

    private String register() {
        String email = TestAccounts.randomEmail();
        auth.register("Abandonada SA", email, randomIp());
        return email;
    }

    private void runJobAfter(Duration elapsed) {
        entityManager.flush();
        clock.advance(elapsed);
        job.deleteAbandonedRegistrations();
        entityManager.clear();
    }

    private UUID clientOf(String email) {
        return users.findByEmail(email).orElseThrow().getClient().getId();
    }

    // El límite de intentos de registro es por IP y su estado persiste entre tests.
    private static String randomIp() {
        return "10.0." + (int) (Math.random() * 255) + "." + (int) (Math.random() * 255);
    }
}
