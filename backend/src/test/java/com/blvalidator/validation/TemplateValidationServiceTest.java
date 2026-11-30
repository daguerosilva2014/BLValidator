package com.blvalidator.validation;

import static com.blvalidator.validation.DocumentSection.CONSIGNEE;
import static com.blvalidator.validation.DocumentSection.DESCRIPTION_OF_GOODS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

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
class TemplateValidationServiceTest {

    @Autowired private ClientRepository clients;
    @Autowired private TemplateRepository templates;
    @Autowired private TemplateFieldRepository fields;
    @Autowired private TemplateValidationService service;

    @Test
    void comparesStoredTemplateValuesWithReadValues() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Template template = templates.save(new Template(UUID.randomUUID(), client, "Plantilla"));
        TemplateField name = fields.save(new TemplateField(UUID.randomUUID(), template, CONSIGNEE, "Nombre", "Empresa ejemplo"));
        TemplateField goods = fields.save(new TemplateField(UUID.randomUUID(), template, DESCRIPTION_OF_GOODS, "Descripción", "Carga consolidada"));

        ValidationResult result = service.validate(client.getId(), template.getId(),
                Map.of(name.getId(), "EMPRESA EJEMPLO", goods.getId(), "Carga consolidada"));

        assertThat(result.status()).isEqualTo(ValidationResult.Status.VALIDATED);
        assertThat(result.fields()).extracting(FieldEvaluation::section)
                .containsExactlyInAnyOrder(CONSIGNEE, DESCRIPTION_OF_GOODS);
    }

    @Test
    void distinguishesAnExplicitlyMissingValueFromAnIncompleteReading() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Template template = templates.save(new Template(UUID.randomUUID(), client, "Plantilla"));
        TemplateField name = fields.save(new TemplateField(UUID.randomUUID(), template, CONSIGNEE, "Nombre", "Empresa"));
        Map<UUID, String> missing = new HashMap<>();
        missing.put(name.getId(), null);

        ValidationResult result = service.validate(client.getId(), template.getId(), missing);
        assertThat(result.status()).isEqualTo(ValidationResult.Status.REJECTED);
        assertThat(result.fields()).extracting(FieldEvaluation::result).containsExactly(FieldResult.MISSING);
        assertThatThrownBy(() -> service.validate(client.getId(), template.getId(), Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsAnotherClientsTemplateAndUnknownFieldIds() {
        Client clientA = clients.save(new Client(UUID.randomUUID(), "Empresa A"));
        Client clientB = clients.save(new Client(UUID.randomUUID(), "Empresa B"));
        Template template = templates.save(new Template(UUID.randomUUID(), clientB, "Plantilla"));
        TemplateField field = fields.save(new TemplateField(UUID.randomUUID(), template, CONSIGNEE, "Nombre", "Empresa"));

        assertThatThrownBy(() -> service.validate(clientA.getId(), template.getId(), Map.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("La plantilla no está disponible");
        assertThatThrownBy(() -> service.validate(clientB.getId(), template.getId(), Map.of(field.getId(), "Empresa", UUID.randomUUID(), "Otro")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
