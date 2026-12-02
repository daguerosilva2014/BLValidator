package com.blvalidator.history;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.blvalidator.auth.Role;
import com.blvalidator.auth.TestAccounts;
import com.blvalidator.common.MutableClock;
import com.blvalidator.processing.BlProcessingService;
import com.blvalidator.processing.ProcessingOutcome;
import com.blvalidator.validation.ErrorReason;
import com.blvalidator.validation.ValidationResult;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class DocumentRetentionJobTest {
    @TestConfiguration
    static class ClockConfiguration {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(Instant.parse("2026-12-01T12:00:00Z"));
        }
    }

    private static final ProcessingOutcome FAILED = new ProcessingOutcome(null,
            new ValidationResult(ValidationResult.Status.ERROR, List.of(), ErrorReason.DOCUMENT_UNREADABLE));

    @Autowired private MutableClock clock;
    @Autowired private TestAccounts accounts;
    @Autowired private BlProcessingService processing;
    @Autowired private BlHistoryService history;
    @Autowired private DocumentRetentionJob job;
    @Autowired private EntityManager entityManager;

    @Test
    void deletesOnlyDocumentsOlderThanSevenDaysAndKeepsTheHistory() {
        clock.set(Instant.parse("2026-12-01T12:00:00Z"));
        TestAccounts.Account account = accounts.newCompany(Role.USER);
        UUID clientId = account.client().getId();
        UUID userId = account.user().getId();
        UUID old = processing.saveNew(clientId, userId, new byte[]{1}, FAILED).blId();
        clock.advance(Duration.ofDays(2));
        UUID recent = processing.saveNew(clientId, userId, new byte[]{1}, FAILED).blId();
        entityManager.flush();

        // El primero tiene 7 días y 1 minuto; el segundo, 5 días.
        clock.advance(Duration.ofDays(5).plusMinutes(1));
        job.deleteExpiredDocuments();
        entityManager.clear();

        assertThat(history.getHistory(clientId, old).documentAvailable()).isFalse();
        assertThat(history.getHistory(clientId, old).attempts()).hasSize(1);
        assertThat(history.getHistory(clientId, recent).documentAvailable()).isTrue();
    }
}
