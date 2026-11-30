package com.blvalidator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class BlHistoryMigrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void keepsSeparateAttemptsAndTheirResults() {
        UUID clientId = UUID.randomUUID();
        UUID blId = UUID.randomUUID();
        UUID firstAttempt = UUID.randomUUID();
        UUID secondAttempt = UUID.randomUUID();
        jdbc.update("INSERT INTO clients (id, name) VALUES (?, ?)", clientId, "Empresa de prueba");
        jdbc.update("INSERT INTO processed_bls (id, client_id, bl_number) VALUES (?, ?, ?)", blId, clientId, "ABC123");
        jdbc.update("INSERT INTO validation_attempts (id, bl_id, created_at, status) VALUES (?, ?, ?, ?)",
                firstAttempt, blId, OffsetDateTime.now(), "REJECTED");
        jdbc.update("INSERT INTO validation_attempts (id, bl_id, created_at, status) VALUES (?, ?, ?, ?)",
                secondAttempt, blId, OffsetDateTime.now(), "VALIDATED");
        jdbc.update("INSERT INTO field_results (id, attempt_id, section, name, expected_value, found_value, result) VALUES (?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), firstAttempt, "CONSIGNEE", "Nombre", "Empresa", "Emprsa", "MISMATCH");
        jdbc.update("INSERT INTO field_results (id, attempt_id, section, name, expected_value, found_value, result) VALUES (?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), secondAttempt, "CONSIGNEE", "Nombre", "Empresa", "Empresa", "MATCH");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM validation_attempts WHERE bl_id = ?", Integer.class, blId))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT result FROM field_results WHERE attempt_id = ?", String.class, firstAttempt))
                .isEqualTo("MISMATCH");
        assertThat(jdbc.queryForObject("SELECT result FROM field_results WHERE attempt_id = ?", String.class, secondAttempt))
                .isEqualTo("MATCH");
    }

    @Test
    void rejectsAnAttemptWithoutAnExistingBl() {
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO validation_attempts (id, bl_id, created_at, status) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), UUID.randomUUID(), OffsetDateTime.now(), "VALIDATED"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsAnInvalidAttemptStatus() {
        UUID clientId = UUID.randomUUID();
        UUID blId = UUID.randomUUID();
        jdbc.update("INSERT INTO clients (id, name) VALUES (?, ?)", clientId, "Empresa de prueba");
        jdbc.update("INSERT INTO processed_bls (id, client_id) VALUES (?, ?)", blId, clientId);

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO validation_attempts (id, bl_id, created_at, status) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), blId, OffsetDateTime.now(), "UNKNOWN"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
