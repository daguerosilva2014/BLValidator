package com.blvalidator.audit;

import java.util.UUID;

import com.blvalidator.common.AuditAction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

/** Sin métodos para modificar ni borrar: el registro solo crece. */
public interface AuditEventRepository extends Repository<AuditEvent, UUID> {
    AuditEvent save(AuditEvent event);

    Page<AuditEvent> findByClientIdOrderByOccurredAtDesc(UUID clientId, Pageable pageable);

    Page<AuditEvent> findByClientIdAndAreaOrderByOccurredAtDesc(UUID clientId, AuditAction.Area area,
                                                                Pageable pageable);
}
