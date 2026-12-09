package com.blvalidator.audit;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.blvalidator.common.AuditAction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Un hecho auditado. Sin setters: una vez guardado no cambia (y un trigger lo impide también en la base). */
@Entity
@Table(name = "audit_events")
public class AuditEvent {
    static final int MAX_SUMMARY = 1000;

    @Id
    private UUID id;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AuditAction.Area area;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private AuditAction action;

    @Column(name = "target_type", nullable = false, length = 20)
    private String targetType;

    @Column(name = "target_id")
    private UUID targetId;

    @Column(name = "actor_user_id")
    private UUID actorUserId;

    @Column(name = "actor_email", length = 320)
    private String actorEmail;

    @Column(nullable = false, length = MAX_SUMMARY)
    private String summary;

    protected AuditEvent() {
    }

    AuditEvent(UUID clientId, Instant occurredAt, AuditAction action, UUID targetId, UUID actorUserId,
               String actorEmail, String summary) {
        if (clientId == null || occurredAt == null || action == null || summary == null || summary.isBlank()) {
            throw new IllegalArgumentException("El evento necesita empresa, momento, acción y resumen");
        }
        this.id = UUID.randomUUID();
        this.clientId = clientId;
        // PostgreSQL guarda microsegundos (ver SenderNotice).
        this.occurredAt = occurredAt.truncatedTo(ChronoUnit.MICROS);
        this.area = action.area();
        this.action = action;
        this.targetType = action.targetType();
        this.targetId = targetId;
        this.actorUserId = actorUserId;
        this.actorEmail = actorEmail;
        String clean = summary.replaceAll("[\\r\\n]+", " ").strip();
        this.summary = clean.length() <= MAX_SUMMARY ? clean : clean.substring(0, MAX_SUMMARY - 1) + "…";
    }

    public UUID getId() {
        return id;
    }

    public UUID getClientId() {
        return clientId;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public AuditAction.Area getArea() {
        return area;
    }

    public AuditAction getAction() {
        return action;
    }

    public String getTargetType() {
        return targetType;
    }

    public UUID getTargetId() {
        return targetId;
    }

    public UUID getActorUserId() {
        return actorUserId;
    }

    /** Nulo si lo hizo el sistema. */
    public String getActorEmail() {
        return actorEmail;
    }

    public String getSummary() {
        return summary;
    }
}
