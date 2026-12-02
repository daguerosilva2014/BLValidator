package com.blvalidator.processing;

import static com.blvalidator.reading.ReadingStatus.FOUND;
import static com.blvalidator.reading.ReadingStatus.NOT_FOUND;
import static com.blvalidator.reading.ReadingStatus.UNREADABLE;
import static com.blvalidator.validation.DocumentSection.CONSIGNEE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.blvalidator.auth.Role;
import com.blvalidator.auth.TestAccounts;
import com.blvalidator.carrier.CarrierService;
import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.history.BlHistory;
import com.blvalidator.history.BlHistoryService;
import com.blvalidator.reading.BlDocumentReader;
import com.blvalidator.reading.DocumentReadingException;
import com.blvalidator.reading.FieldReading;
import com.blvalidator.reading.ReadValue;
import com.blvalidator.reading.ReadingStatus;
import com.blvalidator.reading.RequestedField;
import com.blvalidator.template.Template;
import com.blvalidator.template.TemplateField;
import com.blvalidator.template.TemplateFieldRepository;
import com.blvalidator.template.TemplateRepository;
import com.blvalidator.validation.ErrorReason;
import com.blvalidator.validation.FieldResult;
import com.blvalidator.validation.ValidationResult;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@SpringBootTest
@Transactional
class PdfProcessingServiceTest {
    @Autowired private ClientRepository clients;
    @Autowired private TemplateRepository templates;
    @Autowired private TemplateFieldRepository fields;
    @Autowired private CarrierService carriers;
    @Autowired private PdfProcessingService processing;
    @Autowired private BlHistoryService history;
    @Autowired private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TestAccounts accounts;

    @Test
    void readsNumberAndFieldsThenSavesValidation() {
        Client client = createClientWithTemplate();
        FakeReader reader = new FakeReader(new ReadValue(FOUND, "ABC123"), FOUND);

        BlProcessingResult result = processing.process(client.getId(), userOf(client), new byte[]{1}, reader);
        entityManager.flush();
        entityManager.clear();

        assertThat(reader.fieldsRequested).isTrue();
        assertThat(result.validation().status()).isEqualTo(ValidationResult.Status.VALIDATED);
        BlHistory saved = history.getHistory(client.getId(), result.blId());
        assertThat(saved.blNumber()).isEqualTo("ABC123");
        assertThat(saved.attempts().getFirst().fields()).extracting(field -> field.result())
                .containsExactly(FieldResult.MATCH);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void readerRunsWithoutAnOpenDatabaseTransaction() {
        Client client = createClientWithTemplate();
        FakeReader reader = new FakeReader(new ReadValue(FOUND, "ABC123"), FOUND);
        reader.checkNoTransaction = true;

        BlProcessingResult result = processing.process(client.getId(), userOf(client), new byte[]{1}, reader);

        assertThat(result.validation().status()).isEqualTo(ValidationResult.Status.VALIDATED);
    }

    @Test
    void absentFieldIsMissingAndRejectsTheBl() {
        Client client = createClientWithTemplate();
        FakeReader reader = new FakeReader(new ReadValue(FOUND, "ABC123"), NOT_FOUND);

        BlProcessingResult result = processing.process(client.getId(), userOf(client), new byte[]{1}, reader);

        assertThat(result.validation().status()).isEqualTo(ValidationResult.Status.REJECTED);
        assertThat(result.validation().fields()).extracting(field -> field.result())
                .containsExactly(FieldResult.MISSING);
    }

    @Test
    void unreadableFieldIsAnErrorNotAMissingValue() {
        Client client = createClientWithTemplate();
        FakeReader reader = new FakeReader(new ReadValue(FOUND, "ABC123"), UNREADABLE);

        BlProcessingResult result = processing.process(client.getId(), userOf(client), new byte[]{1}, reader);
        entityManager.flush();
        entityManager.clear();

        assertThat(result.validation().errorReason()).isEqualTo(ErrorReason.DOCUMENT_UNREADABLE);
        assertThat(result.validation().fields()).isEmpty();
        assertThat(history.getHistory(client.getId(), result.blId()).attempts().getFirst().errorReason())
                .isEqualTo(ErrorReason.DOCUMENT_UNREADABLE);
    }

    @Test
    void unreadableOrMissingNumberStopsBeforeReadingFields() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        FakeReader unreadable = new FakeReader(new ReadValue(UNREADABLE, null), FOUND);
        FakeReader missing = new FakeReader(new ReadValue(NOT_FOUND, null), FOUND);

        BlProcessingResult unreadableResult = processing.process(client.getId(), userOf(client), new byte[]{1}, unreadable);
        BlProcessingResult missingResult = processing.process(client.getId(), userOf(client), new byte[]{1}, missing);

        assertThat(unreadableResult.validation().errorReason()).isEqualTo(ErrorReason.DOCUMENT_UNREADABLE);
        assertThat(missingResult.validation().errorReason()).isEqualTo(ErrorReason.BL_NUMBER_NOT_FOUND);
        assertThat(unreadable.fieldsRequested).isFalse();
        assertThat(missing.fieldsRequested).isFalse();
        assertThat(history.getHistory(client.getId(), unreadableResult.blId()).blNumber()).isNull();
    }

    @Test
    void unknownCarrierStopsBeforeReadingFields() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        FakeReader reader = new FakeReader(new ReadValue(FOUND, "XYZ123"), FOUND);

        BlProcessingResult result = processing.process(client.getId(), userOf(client), new byte[]{1}, reader);

        assertThat(result.validation().errorReason()).isEqualTo(ErrorReason.CARRIER_NOT_FOUND);
        assertThat(reader.fieldsRequested).isFalse();
    }

    @Test
    void emptyTemplateStopsBeforeReadingFields() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Template template = templates.save(new Template(UUID.randomUUID(), client, "Plantilla vacía"));
        carriers.create(client.getId(), template.getId(), "Naviera", "ABC");
        FakeReader reader = new FakeReader(new ReadValue(FOUND, "ABC123"), FOUND);

        BlProcessingResult result = processing.process(client.getId(), userOf(client), new byte[]{1}, reader);

        assertThat(result.validation().errorReason()).isEqualTo(ErrorReason.NO_EVALUABLE_FIELDS);
        assertThat(reader.fieldsRequested).isFalse();
    }

    @Test
    void incompleteAndDuplicatedResponsesAreNotAccepted() {
        Client client = createClientWithTemplate();
        FakeReader incomplete = new FakeReader(new ReadValue(FOUND, "ABC123"), FOUND);
        incomplete.incomplete = true;
        FakeReader duplicate = new FakeReader(new ReadValue(FOUND, "ABC123"), FOUND);
        duplicate.duplicate = true;
        FakeReader unexpected = new FakeReader(new ReadValue(FOUND, "ABC123"), FOUND);
        unexpected.unexpected = true;

        assertThatThrownBy(() -> processing.process(client.getId(), userOf(client), new byte[]{1}, incomplete))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> processing.process(client.getId(), userOf(client), new byte[]{1}, duplicate))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> processing.process(client.getId(), userOf(client), new byte[]{1}, unexpected))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM processed_bls WHERE client_id = ?", Integer.class, client.getId()))
                .isZero();
    }

    @Test
    void providerFailureIsRecordedAsAnErrorWithoutInventingResults() {
        Client client = createClientWithTemplate();
        FakeReader failsOnNumber = new FakeReader(new ReadValue(FOUND, "ABC123"), FOUND);
        failsOnNumber.failOnNumber = true;
        FakeReader failsOnFields = new FakeReader(new ReadValue(FOUND, "ABC123"), FOUND);
        failsOnFields.failOnFields = true;

        BlProcessingResult numberFailure = processing.process(client.getId(), userOf(client), new byte[]{1}, failsOnNumber);
        BlProcessingResult fieldsFailure = processing.process(client.getId(), userOf(client), new byte[]{1}, failsOnFields);
        entityManager.flush();
        entityManager.clear();

        for (BlProcessingResult result : List.of(numberFailure, fieldsFailure)) {
            assertThat(result.validation().status()).isEqualTo(ValidationResult.Status.ERROR);
            assertThat(result.validation().errorReason()).isEqualTo(ErrorReason.READING_SERVICE_FAILED);
            assertThat(result.validation().fields()).isEmpty();
        }
        assertThat(history.getHistory(client.getId(), numberFailure.blId()).blNumber()).isNull();
        BlHistory fieldsHistory = history.getHistory(client.getId(), fieldsFailure.blId());
        assertThat(fieldsHistory.blNumber()).isEqualTo("ABC123");
        assertThat(fieldsHistory.attempts().getFirst().errorReason())
                .isEqualTo(ErrorReason.READING_SERVICE_FAILED);
    }

    private UUID userOf(Client client) {
        return accounts.addUser(client, Role.USER).user().getId();
    }

    private Client createClientWithTemplate() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Template template = templates.save(new Template(UUID.randomUUID(), client, "Plantilla"));
        fields.save(new TemplateField(UUID.randomUUID(), template, CONSIGNEE, "Nombre", "Empresa ejemplo"));
        carriers.create(client.getId(), template.getId(), "Naviera", "ABC");
        return client;
    }

    private static class FakeReader implements BlDocumentReader {
        private final ReadValue number;
        private final ReadingStatus fieldStatus;
        private boolean fieldsRequested;
        private boolean incomplete;
        private boolean duplicate;
        private boolean unexpected;
        private boolean checkNoTransaction;
        private boolean failOnNumber;
        private boolean failOnFields;

        FakeReader(ReadValue number, ReadingStatus fieldStatus) {
            this.number = number;
            this.fieldStatus = fieldStatus;
        }

        @Override
        public ReadValue readBlNumber(byte[] pdf) {
            if (checkNoTransaction) {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            }
            if (failOnNumber) {
                throw new DocumentReadingException("Servicio no disponible");
            }
            return number;
        }

        @Override
        public List<FieldReading> readFields(byte[] pdf, List<RequestedField> requested) {
            if (checkNoTransaction) {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            }
            fieldsRequested = true;
            if (failOnFields) {
                throw new DocumentReadingException("Servicio no disponible");
            }
            if (incomplete) {
                return List.of();
            }
            List<FieldReading> result = new ArrayList<>();
            for (RequestedField field : requested) {
                String value = fieldStatus == FOUND ? "EMPRESA EJEMPLO" : null;
                result.add(new FieldReading(field.id(), new ReadValue(fieldStatus, value)));
            }
            if (duplicate) {
                result.add(result.getFirst());
            }
            if (unexpected) {
                result.add(new FieldReading(UUID.randomUUID(), new ReadValue(NOT_FOUND, null)));
            }
            return result;
        }
    }
}
