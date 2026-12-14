package com.blvalidator.history;

import static com.blvalidator.template.DocumentSection.CONSIGNEE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.common.PageResponse;
import com.blvalidator.validation.ErrorReason;
import com.blvalidator.validation.FieldEvaluation;
import com.blvalidator.validation.FieldResult;
import com.blvalidator.validation.ValidationResult;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class BlHistoryServiceTest {
    @Autowired private ClientRepository clients;
    @Autowired private BlHistoryService history;
    @Autowired private ValidationAttemptRepository attempts;
    @Autowired private StoredFieldResultRepository fields;
    @Autowired private ProcessedBlRepository bls;
    @Autowired private EntityManager entityManager;

    @Test
    void keepsEachAttemptAndItsFieldValues() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        ProcessedBl bl = history.createBl(client.getId(), "ABC123");
        ValidationResult firstResult = new ValidationResult(ValidationResult.Status.REJECTED, List.of(
                new FieldEvaluation(CONSIGNEE, "Nombre", "Empresa", "Emprsa", FieldResult.MISMATCH)), null);
        ValidationResult secondResult = new ValidationResult(ValidationResult.Status.VALIDATED, List.of(
                new FieldEvaluation(CONSIGNEE, "Nombre", "Empresa", "Empresa", FieldResult.MATCH)), null);
        ValidationAttempt first = history.saveAttempt(client.getId(), bl.getId(), firstResult);
        ValidationAttempt second = history.saveAttempt(client.getId(), bl.getId(), secondResult);
        entityManager.flush();
        entityManager.clear();

        BlHistory savedHistory = history.getHistory(client.getId(), bl.getId());
        assertThat(savedHistory.blNumber()).isEqualTo("ABC123");
        assertThat(savedHistory.attempts()).extracting(AttemptDetails::status)
                .containsExactlyInAnyOrder(ValidationResult.Status.REJECTED, ValidationResult.Status.VALIDATED);
        assertThat(savedHistory.attempts()).flatExtracting(AttemptDetails::fields)
                .extracting(FieldEvaluation::foundValue).containsExactlyInAnyOrder("Emprsa", "Empresa");

        assertThat(bls.findByIdAndClientId(bl.getId(), client.getId())).get()
                .extracting(ProcessedBl::getBlNumber).isEqualTo("ABC123");
        assertThat(attempts.findAllByBlIdAndBlClientIdOrderByCreatedAtAsc(bl.getId(), client.getId()))
                .extracting(ValidationAttempt::getId).containsExactlyInAnyOrder(first.getId(), second.getId());
        assertThat(fields.findAllByAttemptIdAndAttemptBlClientId(first.getId(), client.getId()))
                .extracting(StoredFieldResult::getFoundValue).containsExactly("Emprsa");
        assertThat(fields.findAllByAttemptIdAndAttemptBlClientId(second.getId(), client.getId()))
                .extracting(StoredFieldResult::getResult).containsExactly(FieldResult.MATCH);
    }

    @Test
    void anotherClientCannotSaveOrReadHistory() {
        Client clientA = clients.save(new Client(UUID.randomUUID(), "Empresa A"));
        Client clientB = clients.save(new Client(UUID.randomUUID(), "Empresa B"));
        ProcessedBl bl = history.createBl(clientA.getId(), "ABC123");
        ValidationResult result = new ValidationResult(ValidationResult.Status.ERROR, List.of(), ErrorReason.CARRIER_NOT_FOUND);
        ValidationAttempt attempt = history.saveAttempt(clientA.getId(), bl.getId(), result);
        entityManager.flush();
        entityManager.clear();

        assertThat(history.getHistory(clientA.getId(), bl.getId()).attempts())
                .extracting(AttemptDetails::errorReason)
                .containsExactly(ErrorReason.CARRIER_NOT_FOUND);
        assertThat(bls.findByIdAndClientId(bl.getId(), clientB.getId())).isEmpty();
        assertThat(attempts.findAllByBlIdAndBlClientIdOrderByCreatedAtAsc(bl.getId(), clientB.getId())).isEmpty();
        assertThat(fields.findAllByAttemptIdAndAttemptBlClientId(attempt.getId(), clientB.getId())).isEmpty();
        assertThatThrownBy(() -> history.getHistory(clientB.getId(), bl.getId()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("El BL no está disponible");
        assertThatThrownBy(() -> history.saveAttempt(clientB.getId(), bl.getId(), result))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("El BL no está disponible");
    }

    @Test
    void summarizesTheLatestAttemptOfEachClientBlNewestFirst() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Client other = clients.save(new Client(UUID.randomUUID(), "Otra"));
        Instant base = Instant.parse("2026-12-01T10:00:00Z");
        ValidationResult rejected = new ValidationResult(ValidationResult.Status.REJECTED, List.of(), null);
        ValidationResult validated = new ValidationResult(ValidationResult.Status.VALIDATED, List.of(), null);
        ValidationResult failed = new ValidationResult(ValidationResult.Status.ERROR, List.of(),
                ErrorReason.READING_SERVICE_FAILED);
        ProcessedBl older = history.createBl(client.getId(), "ABC1");
        attempts.save(new ValidationAttempt(UUID.randomUUID(), older, base, rejected));
        attempts.save(new ValidationAttempt(UUID.randomUUID(), older, base.plusSeconds(60), validated));
        ProcessedBl newer = history.createBl(client.getId(), null);
        attempts.save(new ValidationAttempt(UUID.randomUUID(), newer, base.plusSeconds(120), failed));
        ProcessedBl foreign = history.createBl(other.getId(), "XYZ1");
        attempts.save(new ValidationAttempt(UUID.randomUUID(), foreign, base.plusSeconds(180), validated));
        entityManager.flush();
        entityManager.clear();

        assertThat(history.listSummaries(client.getId(), BlSummaryFilter.none(), 0, 20).items()).containsExactly(
                new BlSummary(newer.getId(), null, base.plusSeconds(120), ValidationResult.Status.ERROR,
                        ErrorReason.READING_SERVICE_FAILED, BlSource.UPLOAD),
                new BlSummary(older.getId(), "ABC1", base.plusSeconds(60), ValidationResult.Status.VALIDATED, null,
                        BlSource.UPLOAD));
    }

    @Test
    void paginatesTheSummariesWithTheirTotals() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Client other = clients.save(new Client(UUID.randomUUID(), "Otra"));
        Instant base = Instant.parse("2026-12-01T10:00:00Z");
        ValidationResult rejected = new ValidationResult(ValidationResult.Status.REJECTED, List.of(), null);
        ValidationResult validated = new ValidationResult(ValidationResult.Status.VALIDATED, List.of(), null);
        for (int i = 0; i < 25; i++) {
            ProcessedBl bl = history.createBl(client.getId(), "BL" + i);
            // Cada BL tiene dos intentos: solo el último debe aparecer, y una sola vez.
            attempts.save(new ValidationAttempt(UUID.randomUUID(), bl, base.plusSeconds(i * 10L), rejected));
            attempts.save(new ValidationAttempt(UUID.randomUUID(), bl, base.plusSeconds(i * 10L + 5), validated));
        }
        ProcessedBl foreign = history.createBl(other.getId(), "XYZ1");
        attempts.save(new ValidationAttempt(UUID.randomUUID(), foreign, base.plusSeconds(1000), validated));
        entityManager.flush();
        entityManager.clear();

        PageResponse<BlSummary> first = history.listSummaries(client.getId(), BlSummaryFilter.none(), 0, 10);
        PageResponse<BlSummary> last = history.listSummaries(client.getId(), BlSummaryFilter.none(), 2, 10);

        assertThat(first.totalItems()).isEqualTo(25);
        assertThat(first.totalPages()).isEqualTo(3);
        assertThat(first.items()).hasSize(10).extracting(BlSummary::blNumber).startsWith("BL24", "BL23");
        assertThat(first.items()).extracting(BlSummary::status).containsOnly(ValidationResult.Status.VALIDATED);
        assertThat(last.items()).extracting(BlSummary::blNumber).containsExactly("BL4", "BL3", "BL2", "BL1", "BL0");
        assertThat(history.listSummaries(client.getId(), BlSummaryFilter.none(), 3, 10).items()).isEmpty();
    }

    @Test
    void filtersByTheLatestAttemptStatusSourceNumberAndDate() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Client other = clients.save(new Client(UUID.randomUUID(), "Otra"));
        Instant base = Instant.parse("2026-12-01T10:00:00Z");
        ValidationResult rejected = new ValidationResult(ValidationResult.Status.REJECTED, List.of(), null);
        ValidationResult validated = new ValidationResult(ValidationResult.Status.VALIDATED, List.of(), null);
        // Rechazado primero y validado después: solo cuenta el último intento.
        ProcessedBl fixed = history.createBl(client.getId(), "MAEU111");
        attempts.save(new ValidationAttempt(UUID.randomUUID(), fixed, base, rejected));
        attempts.save(new ValidationAttempt(UUID.randomUUID(), fixed, base.plusSeconds(60), validated));
        ProcessedBl byEmail = history.createBl(client.getId(), "MSCU222");
        byEmail.markReceivedByEmail("agencia@ejemplo.com");
        attempts.save(new ValidationAttempt(UUID.randomUUID(), byEmail, base.plus(Duration.ofDays(1)), rejected));
        ProcessedBl foreign = history.createBl(other.getId(), "MSCU999");
        attempts.save(new ValidationAttempt(UUID.randomUUID(), foreign, base, rejected));
        entityManager.flush();
        entityManager.clear();

        assertThat(numbers(client, new BlSummaryFilter(ValidationResult.Status.REJECTED, null, null, null, null)))
                .containsExactly("MSCU222");
        assertThat(numbers(client, new BlSummaryFilter(ValidationResult.Status.VALIDATED, null, null, null, null)))
                .containsExactly("MAEU111");
        assertThat(numbers(client, new BlSummaryFilter(null, BlSource.EMAIL, null, null, null)))
                .containsExactly("MSCU222");
        assertThat(numbers(client, new BlSummaryFilter(null, null, " mscu ", null, null)))
                .containsExactly("MSCU222");
        // from es inclusivo y to exclusivo.
        assertThat(numbers(client, new BlSummaryFilter(null, null, null, base.plusSeconds(60), base.plus(Duration.ofDays(1)))))
                .containsExactly("MAEU111");
        assertThat(numbers(client, new BlSummaryFilter(ValidationResult.Status.REJECTED, BlSource.UPLOAD, null, null, null)))
                .isEmpty();
        PageResponse<BlSummary> filtered = history.listSummaries(client.getId(),
                new BlSummaryFilter(null, null, "mscu", null, null), 0, 10);
        assertThat(filtered.totalItems()).isEqualTo(1);
        assertThat(filtered.totalPages()).isEqualTo(1);
    }

    @Test
    void searchesTheNumberLiterallyEvenWithWildcards() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        ValidationResult validated = new ValidationResult(ValidationResult.Status.VALIDATED, List.of(), null);
        ProcessedBl withUnderscore = history.createBl(client.getId(), "AB_1");
        attempts.save(new ValidationAttempt(UUID.randomUUID(), withUnderscore, Instant.parse("2026-12-01T10:00:00Z"), validated));
        ProcessedBl withoutUnderscore = history.createBl(client.getId(), "ABX1");
        attempts.save(new ValidationAttempt(UUID.randomUUID(), withoutUnderscore, Instant.parse("2026-12-01T11:00:00Z"), validated));
        entityManager.flush();
        entityManager.clear();

        assertThat(numbers(client, new BlSummaryFilter(null, null, "b_", null, null))).containsExactly("AB_1");
        assertThat(numbers(client, new BlSummaryFilter(null, null, "%", null, null))).isEmpty();
    }

    @Test
    void rejectsInvalidFilters() {
        Instant now = Instant.parse("2026-12-01T10:00:00Z");

        assertThatThrownBy(() -> new BlSummaryFilter(null, null, null, now, now))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BlSummaryFilter(null, null, "A".repeat(256), null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new BlSummaryFilter(null, null, "   ", null, null).blNumber()).isNull();
    }

    private List<String> numbers(Client client, BlSummaryFilter filter) {
        return history.listSummaries(client.getId(), filter, 0, 20).items().stream().map(BlSummary::blNumber).toList();
    }

    @Test
    void rejectsInvalidPageParameters() {
        UUID clientId = clients.save(new Client(UUID.randomUUID(), "Empresa")).getId();

        assertThatThrownBy(() -> history.listSummaries(clientId, BlSummaryFilter.none(), -1, 10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> history.listSummaries(clientId, BlSummaryFilter.none(), 0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> history.listSummaries(clientId, BlSummaryFilter.none(), 0, 101)).isInstanceOf(IllegalArgumentException.class);
    }
}
