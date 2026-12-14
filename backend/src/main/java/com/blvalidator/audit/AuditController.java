package com.blvalidator.audit;

import java.time.Instant;
import java.util.UUID;

import com.blvalidator.auth.CurrentUser;
import com.blvalidator.common.AuditAction;
import com.blvalidator.common.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Consulta del registro: solo ADMIN y solo su empresa. */
@RestController
@RequestMapping("/api/v1/audit-events")
@PreAuthorize("hasRole('ADMIN')")
public class AuditController {
    static final int MAX_PAGE_SIZE = 100;

    private final AuditEventRepository events;
    private final CurrentUser currentUser;

    public AuditController(AuditEventRepository events, CurrentUser currentUser) {
        this.events = events;
        this.currentUser = currentUser;
    }

    /** Del más reciente al más viejo. {@code area} es opcional. */
    @GetMapping
    @Transactional(readOnly = true)
    public PageResponse<AuditEventResponse> list(@RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "50") int size,
                                                 @RequestParam(required = false) AuditAction.Area area) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("La página debe ser 0 o mayor y el tamaño, entre 1 y " + MAX_PAGE_SIZE);
        }
        UUID clientId = currentUser.clientId();
        PageRequest request = PageRequest.of(page, size);
        Page<AuditEvent> result = area == null
                ? events.findByClientIdOrderByOccurredAtDesc(clientId, request)
                : events.findByClientIdAndAreaOrderByOccurredAtDesc(clientId, area, request);
        return new PageResponse<>(result.map(AuditEventResponse::from).getContent(), page, size,
                result.getTotalElements(), result.getTotalPages());
    }

    /** {@code actorEmail} es nulo si lo hizo el sistema. */
    public record AuditEventResponse(UUID id, Instant occurredAt, AuditAction.Area area, AuditAction action,
                                     String targetType, @Nullable UUID targetId, @Nullable String actorEmail,
                                     String summary) {
        static AuditEventResponse from(AuditEvent event) {
            return new AuditEventResponse(event.getId(), event.getOccurredAt(), event.getArea(), event.getAction(),
                    event.getTargetType(), event.getTargetId(), event.getActorEmail(), event.getSummary());
        }
    }
}
