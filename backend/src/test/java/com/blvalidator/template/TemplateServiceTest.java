package com.blvalidator.template;

import static com.blvalidator.validation.DocumentSection.CONSIGNEE;
import static com.blvalidator.validation.DocumentSection.DESCRIPTION_OF_GOODS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.common.NotFoundException;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class TemplateServiceTest {
    @Autowired private ClientRepository clients;
    @Autowired private TemplateService service;
    @Autowired private EntityManager entityManager;

    @Test
    void listsOnlyTheClientTemplatesWithTheirFieldsInOrder() {
        Client clientA = clients.save(new Client(UUID.randomUUID(), "Empresa A"));
        Client clientB = clients.save(new Client(UUID.randomUUID(), "Empresa B"));
        Template template = service.create(clientA.getId(), "Plantilla A");
        service.addField(clientA.getId(), template.getId(), DESCRIPTION_OF_GOODS, "Carga", "Café");
        service.addField(clientA.getId(), template.getId(), CONSIGNEE, "Nombre", "Empresa");
        service.create(clientB.getId(), "Plantilla B");
        entityManager.flush();
        entityManager.clear();

        assertThat(service.list(clientA.getId())).singleElement().satisfies(details -> {
            assertThat(details.template().getName()).isEqualTo("Plantilla A");
            assertThat(details.fields()).extracting(TemplateField::getName).containsExactly("Nombre", "Carga");
        });
    }

    @Test
    void updatesAndDeletesFieldsAndTreatsABlankValueAsNoExpectedValue() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Template template = service.create(client.getId(), "Plantilla");
        TemplateField field = service.addField(client.getId(), template.getId(), CONSIGNEE, "Nombre", "Empresa");

        service.updateField(client.getId(), template.getId(), field.getId(), DESCRIPTION_OF_GOODS, " Carga ", "   ");
        entityManager.flush();
        entityManager.clear();
        TemplateField updated = service.list(client.getId()).getFirst().fields().getFirst();
        assertThat(updated.getSection()).isEqualTo(DESCRIPTION_OF_GOODS);
        assertThat(updated.getName()).isEqualTo("Carga");
        assertThat(updated.getExpectedValue()).isNull();

        service.deleteField(client.getId(), template.getId(), field.getId());
        entityManager.flush();
        assertThat(service.list(client.getId()).getFirst().fields()).isEmpty();
    }

    @Test
    void doesNotAllowChangingAnotherClientTemplates() {
        Client owner = clients.save(new Client(UUID.randomUUID(), "Dueña"));
        Client other = clients.save(new Client(UUID.randomUUID(), "Otra"));
        Template template = service.create(owner.getId(), "Plantilla");
        TemplateField field = service.addField(owner.getId(), template.getId(), CONSIGNEE, "Nombre", "Empresa");

        assertThatThrownBy(() -> service.addField(other.getId(), template.getId(), CONSIGNEE, "Nombre", "X"))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.updateField(other.getId(), template.getId(), field.getId(), CONSIGNEE, "N", "X"))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.deleteField(other.getId(), template.getId(), field.getId()))
                .isInstanceOf(NotFoundException.class);
    }
}
