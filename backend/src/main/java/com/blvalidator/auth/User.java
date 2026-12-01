package com.blvalidator.auth;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

import com.blvalidator.client.Client;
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
@Table(name = "users")
public class User {
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "client_id", nullable = false)
    private Client client;

    @Column(nullable = false, length = 320)
    private String email;

    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Role role;

    @Column(name = "session_version", nullable = false)
    private int sessionVersion;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected User() {
    }

    /** Crea un usuario habilitado; {@code passwordHash} es nulo hasta que acepta su invitación. */
    public User(UUID id, Client client, String email, Role role, String passwordHash, Instant createdAt) {
        if (id == null || client == null || role == null || createdAt == null) {
            throw new IllegalArgumentException("El usuario necesita identificador, empresa, rol y fecha");
        }
        this.id = id;
        this.client = client;
        this.email = normalizeEmail(email);
        this.role = role;
        this.passwordHash = passwordHash;
        this.enabled = true;
        this.createdAt = createdAt;
    }

    public static String normalizeEmail(String email) {
        if (email == null) {
            throw new IllegalArgumentException("El email no es válido");
        }
        String normalized = email.strip().toLowerCase(Locale.ROOT);
        if (normalized.length() > 320 || !EMAIL.matcher(normalized).matches()) {
            throw new IllegalArgumentException("El email no es válido");
        }
        return normalized;
    }

    /** Cambia la contraseña e invalida las sesiones abiertas con la anterior. */
    public void changePassword(String newPasswordHash) {
        if (newPasswordHash == null || newPasswordHash.isBlank()) {
            throw new IllegalArgumentException("La contraseña es obligatoria");
        }
        this.passwordHash = newPasswordHash;
        invalidateSessions();
    }

    public void invalidateSessions() {
        sessionVersion++;
    }

    public void setEnabled(boolean enabled) {
        if (this.enabled && !enabled) {
            invalidateSessions();
        }
        this.enabled = enabled;
    }

    public boolean hasPassword() {
        return passwordHash != null;
    }

    public UUID getId() {
        return id;
    }

    public Client getClient() {
        return client;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public Role getRole() {
        return role;
    }

    public int getSessionVersion() {
        return sessionVersion;
    }

    public boolean isEnabled() {
        return enabled;
    }
}
