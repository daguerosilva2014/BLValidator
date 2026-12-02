package com.blvalidator.history;

import java.time.Instant;
import java.util.UUID;

import com.blvalidator.auth.User;
import com.blvalidator.validation.ErrorReason;
import com.blvalidator.validation.ValidationResult;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "validation_attempts")
public class ValidationAttempt {
    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bl_id", nullable = false)
    private ProcessedBl bl;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ValidationResult.Status status;

    @Enumerated(EnumType.STRING)
    @Column(name = "error_reason", length = 32)
    private ErrorReason errorReason;

    // Nulo en los intentos anteriores al registro de autores.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by")
    private User createdBy;

    @Column(name = "approved_manually", nullable = false)
    private boolean approvedManually;

    protected ValidationAttempt() {
    }

    public ValidationAttempt(UUID id, ProcessedBl bl, Instant createdAt, ValidationResult validation) {
        this(id, bl, createdAt, validation, null, false);
    }

    public ValidationAttempt(UUID id, ProcessedBl bl, Instant createdAt, ValidationResult validation,
                             User createdBy, boolean approvedManually) {
        if (id == null || bl == null || createdAt == null || validation == null) {
            throw new IllegalArgumentException("El intento necesita identificador, BL, fecha y estado");
        }
        if (approvedManually && (validation.status() != ValidationResult.Status.VALIDATED || createdBy == null)) {
            throw new IllegalArgumentException("Una aprobación manual debe ser VALIDATED y tener autor");
        }
        this.id = id;
        this.bl = bl;
        this.createdAt = createdAt;
        this.status = validation.status();
        this.errorReason = validation.errorReason();
        this.createdBy = createdBy;
        this.approvedManually = approvedManually;
    }

    public UUID getId() {
        return id;
    }

    public ProcessedBl getBl() {
        return bl;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public ErrorReason getErrorReason() {
        return errorReason;
    }

    public ValidationResult.Status getStatus() {
        return status;
    }

    public User getCreatedBy() {
        return createdBy;
    }

    public boolean isApprovedManually() {
        return approvedManually;
    }
}
