package com.blvalidator.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class ClientRepositoryTest {

    @Autowired
    private ClientRepository clients;

    @Autowired
    private EntityManager entityManager;

    @Test
    void savesAndFindsAClient() {
        UUID id = UUID.randomUUID();
        clients.saveAndFlush(new Client(id, "  Empresa ejemplo  "));
        entityManager.clear();

        assertThat(clients.findById(id))
                .get()
                .extracting(Client::getName)
                .isEqualTo("Empresa ejemplo");
    }

    @Test
    void rejectsInvalidClientData() {
        assertThatThrownBy(() -> new Client(null, "Empresa"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Client(UUID.randomUUID(), "  "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Client(UUID.randomUUID(), "a".repeat(256)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
