package com.blvalidator.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.blvalidator.common.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

// Contra PostgreSQL real: el estado de los baldes vive en la tabla rate_limit_buckets.
@SpringBootTest
class AttemptLimiterTest {
    @TestConfiguration
    static class ClockConfiguration {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(Instant.now());
        }
    }

    @Autowired private AttemptLimiter limiter;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;

    private String subject;

    @BeforeEach
    void newSubject() {
        // La tabla se comparte entre tests: cada uno usa su propio email.
        subject = UUID.randomUUID() + "@ejemplo.com|10.0.0.1";
        clock.set(Instant.now());
    }

    @Test
    void blocksAfterTheMaximumAndRefillsOneAttemptAtATime() {
        for (int attempt = 0; attempt < 5; attempt++) {
            limiter.consume(LimitedAction.LOGIN, subject);
        }
        assertThatThrownBy(() -> limiter.consume(LimitedAction.LOGIN, subject))
                .isInstanceOf(TooManyAttemptsException.class);

        // 5 intentos cada 15 minutos: se recupera uno cada 3 minutos, no los 5 de golpe.
        clock.advance(Duration.ofMinutes(3));
        assertThatCode(() -> limiter.consume(LimitedAction.LOGIN, subject)).doesNotThrowAnyException();
        assertThatThrownBy(() -> limiter.consume(LimitedAction.LOGIN, subject))
                .isInstanceOf(TooManyAttemptsException.class);
    }

    @Test
    void eachSubjectAndActionHasItsOwnLimit() {
        for (int attempt = 0; attempt < 5; attempt++) {
            limiter.consume(LimitedAction.LOGIN, subject);
        }

        assertThatCode(() -> limiter.consume(LimitedAction.LOGIN, "otra@ejemplo.com|10.0.0.1"))
                .doesNotThrowAnyException();
        assertThatCode(() -> limiter.consume(LimitedAction.PASSWORD_RECOVERY, subject))
                .doesNotThrowAnyException();
    }

    @Test
    void resetGivesBackAllAttempts() {
        for (int attempt = 0; attempt < 5; attempt++) {
            limiter.consume(LimitedAction.LOGIN, subject);
        }
        limiter.reset(LimitedAction.LOGIN, subject);

        for (int attempt = 0; attempt < 5; attempt++) {
            limiter.consume(LimitedAction.LOGIN, subject);
        }
    }

    @Test
    void anAttemptStaysCountedWhenTheCallerTransactionRollsBack() {
        // Es lo que pasa en un login fallido: se gasta la ficha y después una excepción revierte la transacción.
        for (int attempt = 0; attempt < 3; attempt++) {
            transactions.executeWithoutResult(status -> {
                limiter.consume(LimitedAction.PASSWORD_RECOVERY, subject);
                status.setRollbackOnly();
            });
        }

        assertThatThrownBy(() -> limiter.consume(LimitedAction.PASSWORD_RECOVERY, subject))
                .isInstanceOf(TooManyAttemptsException.class);
    }

    @Test
    void storesAHashInsteadOfTheEmailAndIp() {
        limiter.consume(LimitedAction.LOGIN, subject);

        List<String> ids = jdbc.queryForList("select id from rate_limit_buckets where id like 'login:%'", String.class);
        assertThat(ids).isNotEmpty().allSatisfy(id -> {
            assertThat(id).matches("login:[0-9a-f]{64}");
            assertThat(id).doesNotContain("@");
        });
    }

    @Test
    void cleanupRemovesOnlyExpiredBuckets() {
        String otherSubject = UUID.randomUUID() + "@ejemplo.com|10.0.0.1";
        limiter.consume(LimitedAction.LOGIN, subject);
        limiter.consume(LimitedAction.LOGIN, otherSubject);
        // Bucket4j calcula el vencimiento con la hora real (no con el reloj de la aplicación):
        // en lugar de esperar 3 minutos, se simula que el primero ya se recargó.
        jdbc.update("update rate_limit_buckets set expires_at = 0 where id = ?",
                AttemptLimiter.key(LimitedAction.LOGIN, subject));

        limiter.removeExpired();

        assertThat(exists(subject)).isFalse();
        assertThat(exists(otherSubject)).isTrue();
    }

    private boolean exists(String someSubject) {
        return jdbc.queryForObject("select count(*) from rate_limit_buckets where id = ?", Integer.class,
                AttemptLimiter.key(LimitedAction.LOGIN, someSubject)) == 1;
    }
}
