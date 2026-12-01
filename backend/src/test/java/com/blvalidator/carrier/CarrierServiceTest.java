package com.blvalidator.carrier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.common.NotFoundException;
import com.blvalidator.template.Template;
import com.blvalidator.template.TemplateRepository;
import org.junit.jupiter.api.Test;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class CarrierServiceTest {

    @Autowired private ClientRepository clients;
    @Autowired private TemplateRepository templates;
    @Autowired private CarrierService service;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    @Test
    void findsTheCarrierAndSharedTemplateByNumber() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Template template = templates.save(new Template(UUID.randomUUID(), client, "Plantilla"));
        Carrier first = service.create(client.getId(), template.getId(), "Naviera A", "abc");
        service.create(client.getId(), template.getId(), "Naviera B", "XYZ");

        assertThat(service.findByBlNumber(client.getId(), " ABC123 "))
                .get().extracting(Carrier::getId).isEqualTo(first.getId());
        assertThat(service.findByBlNumber(client.getId(), "XYZ123")).get()
                .extracting(carrier -> carrier.getTemplate().getId()).isEqualTo(template.getId());
        assertThat(service.findByBlNumber(client.getId(), "ABC")).isEmpty();
        assertThat(service.findByBlNumber(client.getId(), "OTRO123")).isEmpty();
    }

    @Test
    void rejectsAnEqualOrLongerOverlappingPrefix() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Template template = templates.save(new Template(UUID.randomUUID(), client, "Plantilla"));
        service.create(client.getId(), template.getId(), "Naviera", "ABC");

        assertThatThrownBy(() -> service.create(client.getId(), template.getId(), "Otra", "abc"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(client.getId(), template.getId(), "Otra", "ABCD"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsAShorterOverlappingPrefix() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Template template = templates.save(new Template(UUID.randomUUID(), client, "Plantilla"));
        service.create(client.getId(), template.getId(), "Naviera", "ABCD");

        assertThatThrownBy(() -> service.create(client.getId(), template.getId(), "Otra", "ABC"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void keepsCarrierLookupAndTemplateSelectionWithinTheClient() {
        Client clientA = clients.save(new Client(UUID.randomUUID(), "Empresa A"));
        Client clientB = clients.save(new Client(UUID.randomUUID(), "Empresa B"));
        Template templateB = templates.save(new Template(UUID.randomUUID(), clientB, "Plantilla B"));
        service.create(clientB.getId(), templateB.getId(), "Naviera B", "ABC");

        assertThat(service.findByBlNumber(clientA.getId(), "ABC123")).isEmpty();
        assertThatThrownBy(() -> service.create(clientA.getId(), templateB.getId(), "Naviera A", "XYZ"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("La plantilla no está disponible");
    }

    @Test
    void databaseRejectsACrossClientTemplate() {
        Client clientA = clients.save(new Client(UUID.randomUUID(), "Empresa A"));
        Client clientB = clients.save(new Client(UUID.randomUUID(), "Empresa B"));
        Template templateB = templates.save(new Template(UUID.randomUUID(), clientB, "Plantilla B"));
        entityManager.flush();

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO carriers (id, client_id, template_id, name, prefix) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), clientA.getId(), templateB.getId(), "Naviera", "ABC"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void updatesACarrierKeepingOrChangingItsOwnPrefix() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Template first = templates.save(new Template(UUID.randomUUID(), client, "Primera"));
        Template second = templates.save(new Template(UUID.randomUUID(), client, "Segunda"));
        Carrier carrier = service.create(client.getId(), first.getId(), "Naviera", "ABC");

        service.update(client.getId(), carrier.getId(), second.getId(), "Naviera renombrada", "abc");
        service.update(client.getId(), carrier.getId(), second.getId(), "Naviera renombrada", "ABCD");
        entityManager.flush();
        entityManager.clear();

        assertThat(service.list(client.getId())).singleElement().satisfies(saved -> {
            assertThat(saved.getName()).isEqualTo("Naviera renombrada");
            assertThat(saved.getPrefix()).isEqualTo("ABCD");
            assertThat(saved.getTemplate().getId()).isEqualTo(second.getId());
        });
    }

    @Test
    void rejectsAnUpdateThatOverlapsAnotherCarrierWithAClearMessage() {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa"));
        Template template = templates.save(new Template(UUID.randomUUID(), client, "Plantilla"));
        service.create(client.getId(), template.getId(), "Primera", "ABC");
        Carrier second = service.create(client.getId(), template.getId(), "Segunda", "XYZ");

        assertThatThrownBy(() -> service.update(client.getId(), second.getId(), template.getId(), "Segunda", "ABC"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("El prefijo ya existe o se superpone con otro");
    }

    @Test
    void doesNotUpdateAnotherClientCarrier() {
        Client owner = clients.save(new Client(UUID.randomUUID(), "Dueña"));
        Client other = clients.save(new Client(UUID.randomUUID(), "Otra"));
        Template ownerTemplate = templates.save(new Template(UUID.randomUUID(), owner, "Plantilla"));
        Template otherTemplate = templates.save(new Template(UUID.randomUUID(), other, "Plantilla"));
        Carrier carrier = service.create(owner.getId(), ownerTemplate.getId(), "Naviera", "ABC");

        assertThatThrownBy(() -> service.update(other.getId(), carrier.getId(), otherTemplate.getId(), "X", "XYZ"))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.update(owner.getId(), carrier.getId(), otherTemplate.getId(), "X", "XYZ"))
                .isInstanceOf(NotFoundException.class);
    }
}
