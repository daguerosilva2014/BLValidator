package com.blvalidator.processing;

import static com.blvalidator.validation.DocumentSection.CONSIGNEE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.blvalidator.auth.Role;
import com.blvalidator.auth.TestAccounts;
import com.blvalidator.history.AttemptDetails;
import com.blvalidator.history.BlHistory;
import com.blvalidator.history.BlHistoryService;
import com.blvalidator.validation.ErrorReason;
import com.blvalidator.validation.FieldEvaluation;
import com.blvalidator.validation.FieldResult;
import com.blvalidator.validation.ValidationResult;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class BlProcessingServiceTest {
    private static final byte[] PDF = {1, 2, 3};
    private static final ValidationResult VALIDATED = new ValidationResult(ValidationResult.Status.VALIDATED,
            List.of(new FieldEvaluation(CONSIGNEE, "Nombre", "Empresa", "Empresa", FieldResult.MATCH)), null);
    private static final ValidationResult NUMBER_NOT_FOUND = new ValidationResult(ValidationResult.Status.ERROR,
            List.of(), ErrorReason.BL_NUMBER_NOT_FOUND);

    @Autowired private TestAccounts accounts;
    @Autowired private BlProcessingService processing;
    @Autowired private BlHistoryService history;
    @Autowired private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void savesTheBlItsDocumentAndTheAttemptWithItsAuthor() {
        TestAccounts.Account account = accounts.newCompany(Role.USER);
        UUID clientId = account.client().getId();

        BlProcessingResult result = processing.saveNew(clientId, account.user().getId(), PDF,
                new ProcessingOutcome("ABC123", VALIDATED));
        entityManager.flush();
        entityManager.clear();

        BlHistory saved = history.getHistory(clientId, result.blId());
        assertThat(saved.blNumber()).isEqualTo("ABC123");
        assertThat(saved.documentAvailable()).isTrue();
        assertThat(saved.attempts()).singleElement().satisfies(attempt -> {
            assertThat(attempt.status()).isEqualTo(ValidationResult.Status.VALIDATED);
            assertThat(attempt.createdByEmail()).isEqualTo(account.user().getEmail());
            assertThat(attempt.approvedManually()).isFalse();
            assertThat(attempt.fields()).extracting(FieldEvaluation::result).containsExactly(FieldResult.MATCH);
        });
        assertThat(jdbc.queryForObject("SELECT size_bytes FROM bl_documents WHERE bl_id = ?", Integer.class,
                result.blId())).isEqualTo(PDF.length);
    }

    @Test
    void aRetryAddsAnAttemptReleasesTheLockAndCompletesAMissingNumber() {
        TestAccounts.Account account = accounts.newCompany(Role.USER);
        UUID clientId = account.client().getId();
        UUID userId = account.user().getId();
        UUID blId = processing.saveNew(clientId, userId, PDF, new ProcessingOutcome(null, NUMBER_NOT_FOUND)).blId();
        entityManager.flush();
        jdbc.update("UPDATE processed_bls SET processing_started_at = ? WHERE id = ?", OffsetDateTime.now(), blId);
        entityManager.clear();

        processing.saveRetry(clientId, userId, blId, new ProcessingOutcome("ABC123", VALIDATED));
        entityManager.flush();
        entityManager.clear();

        BlHistory saved = history.getHistory(clientId, blId);
        assertThat(saved.blNumber()).isEqualTo("ABC123");
        assertThat(saved.attempts()).extracting(AttemptDetails::status)
                .containsExactly(ValidationResult.Status.ERROR, ValidationResult.Status.VALIDATED);
        assertThat(jdbc.queryForObject("SELECT processing_started_at FROM processed_bls WHERE id = ?",
                OffsetDateTime.class, blId)).isNull();
    }

    @Test
    void aRetryKeepsTheOriginalNumberIfTheReadingDiffers() {
        TestAccounts.Account account = accounts.newCompany(Role.USER);
        UUID clientId = account.client().getId();
        UUID userId = account.user().getId();
        UUID blId = processing.saveNew(clientId, userId, PDF, new ProcessingOutcome("ABC123", VALIDATED)).blId();

        processing.saveRetry(clientId, userId, blId, new ProcessingOutcome("XYZ999", VALIDATED));
        entityManager.flush();
        entityManager.clear();

        assertThat(history.getHistory(clientId, blId).blNumber()).isEqualTo("ABC123");
    }

    @Test
    void anotherCompanyCannotSaveARetry() {
        TestAccounts.Account owner = accounts.newCompany(Role.USER);
        TestAccounts.Account other = accounts.newCompany(Role.USER);
        UUID blId = processing.saveNew(owner.client().getId(), owner.user().getId(), PDF,
                new ProcessingOutcome("ABC123", VALIDATED)).blId();

        assertThatThrownBy(() -> processing.saveRetry(other.client().getId(), other.user().getId(), blId,
                new ProcessingOutcome("ABC123", VALIDATED)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("El BL no está disponible");
    }
}
