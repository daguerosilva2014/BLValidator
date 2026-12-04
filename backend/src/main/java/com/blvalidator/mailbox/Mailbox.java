package com.blvalidator.mailbox;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import com.blvalidator.client.Client;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Casilla IMAP de una empresa. Solo admite IMAPS (TLS desde el inicio): sin cifrado, la contraseña
 * viajaría en texto plano. La contraseña se guarda ya cifrada; esta clase nunca ve el texto plano.
 */
@Entity
@Table(name = "mailboxes")
public class Mailbox {
    public static final int DEFAULT_PORT = 993;
    public static final String DEFAULT_FOLDER = "INBOX";
    private static final int MAX_LENGTH = 255;

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "client_id", nullable = false)
    private Client client;

    @Column(nullable = false, length = MAX_LENGTH)
    private String name;

    @Column(nullable = false, length = MAX_LENGTH)
    private String host;

    @Column(nullable = false)
    private int port;

    @Column(nullable = false, length = MAX_LENGTH)
    private String username;

    @Column(name = "password_encrypted", nullable = false)
    private String passwordEncrypted;

    @Column(nullable = false, length = MAX_LENGTH)
    private String folder;

    @Column(name = "connected_at", nullable = false)
    private Instant connectedAt;

    @Column(name = "last_checked_at")
    private Instant lastCheckedAt;

    @Column(name = "last_error", length = 500)
    private String lastError;

    protected Mailbox() {
    }

    public Mailbox(UUID id, Client client, Settings settings, String passwordEncrypted, Instant connectedAt) {
        if (id == null || client == null || connectedAt == null) {
            throw new IllegalArgumentException("La casilla necesita identificador, empresa y fecha de conexión");
        }
        this.id = id;
        this.client = client;
        this.connectedAt = connectedAt;
        update(settings);
        changePassword(passwordEncrypted);
    }

    public void update(Settings settings) {
        if (settings == null) {
            throw new IllegalArgumentException("Los datos de la casilla son obligatorios");
        }
        this.name = required(settings.name(), "El nombre de la casilla");
        // Los nombres de servidor no distinguen mayúsculas.
        this.host = required(settings.host(), "El servidor").toLowerCase(Locale.ROOT);
        if (this.host.contains(" ") || this.host.contains("/") || this.host.contains(":")) {
            throw new IllegalArgumentException("El servidor debe ser un nombre de host, sin protocolo ni puerto");
        }
        int port = settings.port() == null ? DEFAULT_PORT : settings.port();
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("El puerto debe estar entre 1 y 65535");
        }
        this.port = port;
        this.username = required(settings.username(), "El usuario");
        this.folder = settings.folder() == null || settings.folder().isBlank()
                ? DEFAULT_FOLDER : required(settings.folder(), "La carpeta");
    }

    public void changePassword(String passwordEncrypted) {
        if (passwordEncrypted == null || passwordEncrypted.isBlank()) {
            throw new IllegalArgumentException("La contraseña cifrada es obligatoria");
        }
        this.passwordEncrypted = passwordEncrypted;
    }

    /** Registra el resultado del último sondeo. {@code error} nulo significa que salió bien. */
    public void recordCheck(Instant checkedAt, String error) {
        if (checkedAt == null) {
            throw new IllegalArgumentException("La fecha del sondeo es obligatoria");
        }
        this.lastCheckedAt = checkedAt;
        this.lastError = error == null ? null : error.substring(0, Math.min(error.length(), 500));
    }

    private static String required(String value, String label) {
        if (value == null || value.isBlank() || value.strip().length() > MAX_LENGTH) {
            throw new IllegalArgumentException(label + " debe tener entre 1 y " + MAX_LENGTH + " caracteres");
        }
        return value.strip();
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public String getUsername() {
        return username;
    }

    public String getPasswordEncrypted() {
        return passwordEncrypted;
    }

    public String getFolder() {
        return folder;
    }

    public Instant getConnectedAt() {
        return connectedAt;
    }

    public Instant getLastCheckedAt() {
        return lastCheckedAt;
    }

    public String getLastError() {
        return lastError;
    }

    public Client getClient() {
        return client;
    }

    /** Datos editables de la casilla. Puerto y carpeta son opcionales: se usan 993 e INBOX. */
    public record Settings(String name, String host, Integer port, String username, String folder) {
    }
}
