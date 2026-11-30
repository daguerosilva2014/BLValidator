package com.blvalidator.template;

import static com.blvalidator.validation.DocumentSection.CONSIGNEE;
import static com.blvalidator.validation.DocumentSection.DESCRIPTION_OF_GOODS;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class TemplateRepositoryTest {

    @Autowired
    private ClientRepository clients;
    @Autowired
    private TemplateRepository templates;
    @Autowired
    private TemplateFieldRepository fields;
    @Autowired
    private EntityManager entityManager;

    @Test
    void readsTemplatesAndFieldsOnlyForTheirClient() {
        Client clientA = clients.save(new Client(UUID.randomUUID(), "Empresa A"));
        Client clientB = clients.save(new Client(UUID.randomUUID(), "Empresa B"));
        Template templateA = templates.save(new Template(UUID.randomUUID(), clientA, "Plantilla A"));
        Template templateB = templates.save(new Template(UUID.randomUUID(), clientB, "Plantilla B"));
        fields.save(new TemplateField(UUID.randomUUID(), templateA, CONSIGNEE, "Nombre", "Empresa ejemplo"));
        fields.save(new TemplateField(UUID.randomUUID(), templateA, DESCRIPTION_OF_GOODS, "Descripción", "Carga consolidada"));
        fields.save(new TemplateField(UUID.randomUUID(), templateB, CONSIGNEE, "Nombre", "Otra empresa"));
        entityManager.flush();
        entityManager.clear();

        assertThat(templates.findAllByClientId(clientA.getId())).extracting(Template::getName)
                .containsExactly("Plantilla A");
        assertThat(templates.findByIdAndClientId(templateB.getId(), clientA.getId())).isEmpty();
        assertThat(fields.findAllByTemplateIdAndTemplateClientId(templateA.getId(), clientA.getId()))
                .extracting(TemplateField::getSection).containsExactlyInAnyOrder(CONSIGNEE, DESCRIPTION_OF_GOODS);
        assertThat(fields.findAllByTemplateIdAndTemplateClientId(templateB.getId(), clientA.getId())).isEmpty();
    }
}
