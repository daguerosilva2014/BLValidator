package com.blvalidator.validation;

import static com.blvalidator.validation.DocumentSection.CONSIGNEE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.blvalidator.carrier.CarrierService;
import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.template.Template;
import com.blvalidator.template.TemplateField;
import com.blvalidator.template.TemplateFieldRepository;
import com.blvalidator.template.TemplateRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class BlValidationServiceTest {

    @Autowired private ClientRepository clients;
    @Autowired private TemplateRepository templates;
    @Autowired private TemplateFieldRepository fields;
    @Autowired private CarrierService carriers;
    @Autowired private BlValidationService service;

    @Test
    void selectsCarrierTemplateAndValidatesItsExpectedValues() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Template template = templates.save(new Template(UUID.randomUUID(), client, "Plantilla"));
        TemplateField field = fields.save(new TemplateField(UUID.randomUUID(), template, CONSIGNEE, "Nombre", "Empresa ejemplo"));
        carriers.create(client.getId(), template.getId(), "Naviera", "ABC");

        ValidationResult result = service.validate(client.getId(), "ABC123", Map.of(field.getId(), "EMPRESA EJEMPLO"));

        assertThat(result.status()).isEqualTo(ValidationResult.Status.VALIDATED);
        assertThat(result.fields()).containsExactly(
                new FieldEvaluation(CONSIGNEE, "Nombre", "Empresa ejemplo", "EMPRESA EJEMPLO", FieldResult.MATCH));
    }

    @Test
    void returnsErrorWhenPrefixDoesNotBelongToTheClient() {
        Client clientA = clients.save(new Client(UUID.randomUUID(), "Empresa A"));
        Client clientB = clients.save(new Client(UUID.randomUUID(), "Empresa B"));
        Template templateB = templates.save(new Template(UUID.randomUUID(), clientB, "Plantilla B"));
        carriers.create(clientB.getId(), templateB.getId(), "Naviera", "ABC");

        ValidationResult result = service.validate(clientA.getId(), "ABC123", Map.of());

        assertThat(result.status()).isEqualTo(ValidationResult.Status.ERROR);
        assertThat(result.fields()).isEmpty();
    }

    @Test
    void distinguishesMissingValuesFromAnIncompleteReading() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Template template = templates.save(new Template(UUID.randomUUID(), client, "Plantilla"));
        TemplateField field = fields.save(new TemplateField(UUID.randomUUID(), template, CONSIGNEE, "Nombre", "Empresa"));
        carriers.create(client.getId(), template.getId(), "Naviera", "ABC");
        Map<UUID, String> missing = new HashMap<>();
        missing.put(field.getId(), null);

        assertThat(service.validate(client.getId(), "ABC123", missing).status()).isEqualTo(ValidationResult.Status.REJECTED);
        assertThatThrownBy(() -> service.validate(client.getId(), "ABC123", Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
