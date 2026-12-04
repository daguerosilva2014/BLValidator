package com.blvalidator.mailbox;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

public interface MailboxRepository extends Repository<Mailbox, UUID> {
    // Con flush, el INSERT/UPDATE se ejecuta ya: si viola el índice único, el error ocurre dentro del servicio
    // (DataIntegrityViolationException → 409) y no al hacer commit, cuando ya no se puede traducir bien.
    Mailbox saveAndFlush(Mailbox mailbox);

    void flush();

    void delete(Mailbox mailbox);

    List<Mailbox> findAllByClientIdOrderByNameAsc(UUID clientId);

    /** Todas las casillas de todas las empresas: solo para el sondeo. */
    List<Mailbox> findAll();

    Optional<Mailbox> findById(UUID id);

    Optional<Mailbox> findByIdAndClientId(UUID id, UUID clientId);
}
