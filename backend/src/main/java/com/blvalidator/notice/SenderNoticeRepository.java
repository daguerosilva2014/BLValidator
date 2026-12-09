package com.blvalidator.notice;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

public interface SenderNoticeRepository extends Repository<SenderNotice, UUID> {
    // Con flush, dos pedidos simultáneos del mismo aviso chocan con la clave única dentro del request (409).
    SenderNotice saveAndFlush(SenderNotice notice);

    Optional<SenderNotice> findById(UUID id);

    Optional<SenderNotice> findByAttemptId(UUID attemptId);

    List<SenderNotice> findAllByBlIdAndClientIdOrderByRequestedAtDesc(UUID blId, UUID clientId);

    /** Pendientes cuyo próximo intento ya venció, los más atrasados primero. */
    List<SenderNotice> findTop20ByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAsc(
            SenderNotice.Status status, Instant now);
}
