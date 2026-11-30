package com.blvalidator.processing;

import static com.blvalidator.validation.DocumentSection.CONSIGNEE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;

import com.blvalidator.carrier.CarrierService;
import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.history.ProcessedBlRepository;
import com.blvalidator.history.StoredFieldResult;
import com.blvalidator.history.StoredFieldResultRepository;
import com.blvalidator.history.ValidationAttempt;
import com.blvalidator.history.ValidationAttemptRepository;
import com.blvalidator.template.Template;
import com.blvalidator.template.TemplateField;
import com.blvalidator.template.TemplateFieldRepository;
import com.blvalidator.template.TemplateRepository;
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

    @Autowired private ClientRepository clients;
    @Autowired private TemplateRepository templates;
    @Autowired private TemplateFieldRepository fields;
    @Autowired private CarrierService carriers;
    @Autowired private BlProcessingService processing;
    @Autowired private ProcessedBlRepository bls;
    @Autowired private ValidationAttemptRepository attempts;
    @Autowired private StoredFieldResultRepository storedFields;
    @Autowired private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void validatesAndSavesTheBlAndItsResults() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Template template = templates.save(new Template(UUID.randomUUID(), client, "Plantilla"));
        TemplateField field = fields.save(new TemplateField(UUID.randomUUID(), template, CONSIGNEE, "Nombre", "Empresa ejemplo"));
        carriers.create(client.getId(), template.getId(), "Naviera", "ABC");

        BlProcessingResult result = processing.process(client.getId(), "ABC123", Map.of(field.getId(), "Empresa ejemplo"));
        entityManager.flush();
        entityManager.clear();

        assertThat(result.validation().status()).isEqualTo(ValidationResult.Status.VALIDATED);
        assertThat(bls.findByIdAndClientId(result.blId(), client.getId())).isPresent();
        assertThat(attempts.findAllByBlIdAndBlClientIdOrderByCreatedAtAsc(result.blId(), client.getId()))
                .extracting(ValidationAttempt::getStatus).containsExactly(ValidationResult.Status.VALIDATED);
        assertThat(storedFields.findAllByAttemptIdAndAttemptBlClientId(result.attemptId(), client.getId()))
                .extracting(StoredFieldResult::getResult).containsExactly(FieldResult.MATCH);
    }

    @Test
    void savesErrorWhenNoCarrierMatches() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));

        BlProcessingResult result = processing.process(client.getId(), "ABC123", Map.of());
        entityManager.flush();
        entityManager.clear();

        assertThat(result.validation().status()).isEqualTo(ValidationResult.Status.ERROR);
        assertThat(result.validation().errorReason()).isEqualTo(ValidationResult.ErrorReason.CARRIER_NOT_FOUND);
        assertThat(bls.findByIdAndClientId(result.blId(), client.getId())).isPresent();
        assertThat(attempts.findAllByBlIdAndBlClientIdOrderByCreatedAtAsc(result.blId(), client.getId()))
                .extracting(ValidationAttempt::getErrorReason).containsExactly(ValidationResult.ErrorReason.CARRIER_NOT_FOUND);
        assertThat(storedFields.findAllByAttemptIdAndAttemptBlClientId(result.attemptId(), client.getId())).isEmpty();
    }

    @Test
    void savesErrorWhenTemplateHasNoFieldsToEvaluate() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Template template = templates.save(new Template(UUID.randomUUID(), client, "Plantilla vacía"));
        carriers.create(client.getId(), template.getId(), "Naviera", "ABC");

        BlProcessingResult result = processing.process(client.getId(), "ABC123", Map.of());
        entityManager.flush();
        entityManager.clear();

        assertThat(result.validation().errorReason()).isEqualTo(ValidationResult.ErrorReason.NO_EVALUABLE_FIELDS);
        assertThat(attempts.findAllByBlIdAndBlClientIdOrderByCreatedAtAsc(result.blId(), client.getId()))
                .extracting(ValidationAttempt::getErrorReason)
                .containsExactly(ValidationResult.ErrorReason.NO_EVALUABLE_FIELDS);
    }

    @Test
    void incompleteReadingDoesNotCreateABl() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Template template = templates.save(new Template(UUID.randomUUID(), client, "Plantilla"));
        fields.save(new TemplateField(UUID.randomUUID(), template, CONSIGNEE, "Nombre", "Empresa"));
        carriers.create(client.getId(), template.getId(), "Naviera", "ABC");
        entityManager.flush();

        assertThatThrownBy(() -> processing.process(client.getId(), "ABC123", Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM processed_bls WHERE client_id = ?", Integer.class, client.getId()))
                .isZero();
    }
}
