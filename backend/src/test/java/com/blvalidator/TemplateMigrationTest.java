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
class TemplateMigrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void storesTemplateAndFieldsForBothSections() {
        UUID clientId = UUID.randomUUID();
        UUID templateId = UUID.randomUUID();
        jdbc.update("INSERT INTO clients (id, name) VALUES (?, ?)", clientId, "Empresa de prueba");
        jdbc.update("INSERT INTO templates (id, client_id, name) VALUES (?, ?, ?)",
                templateId, clientId, "Plantilla de prueba");
        jdbc.update("INSERT INTO template_fields (id, template_id, section, name, expected_value) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), templateId, "CONSIGNEE", "Nombre", "Empresa ejemplo");
        jdbc.update("INSERT INTO template_fields (id, template_id, section, name, expected_value) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), templateId, "DESCRIPTION_OF_GOODS", "Descripción", "Carga consolidada");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM template_fields WHERE template_id = ?", Integer.class, templateId))
                .isEqualTo(2);
    }

    @Test
    void rejectsTemplateWithoutAnExistingClient() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO templates (id, client_id, name) VALUES (?, ?, ?)",
                UUID.randomUUID(), UUID.randomUUID(), "Plantilla de prueba"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsAFieldInAnUnsupportedSection() {
        UUID clientId = UUID.randomUUID();
        UUID templateId = UUID.randomUUID();
        jdbc.update("INSERT INTO clients (id, name) VALUES (?, ?)", clientId, "Empresa de prueba");
        jdbc.update("INSERT INTO templates (id, client_id, name) VALUES (?, ?, ?)",
                templateId, clientId, "Plantilla de prueba");

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO template_fields (id, template_id, section, name) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), templateId, "NOTIFY", "Nombre"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
