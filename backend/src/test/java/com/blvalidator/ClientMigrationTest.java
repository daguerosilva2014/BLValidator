package com.blvalidator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class ClientMigrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void migrationCreatesClientsAndRejectsBlankNames() {
        UUID clientId = UUID.randomUUID();
        jdbc.update("INSERT INTO clients (id, name) VALUES (?, ?)", clientId, "Empresa ejemplo");

        assertThat(jdbc.queryForObject("SELECT name FROM clients WHERE id = ?", String.class, clientId))
                .isEqualTo("Empresa ejemplo");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO clients (id, name) VALUES (?, ?)", UUID.randomUUID(), "   "))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
