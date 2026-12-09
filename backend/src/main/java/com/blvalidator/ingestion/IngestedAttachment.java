package com.blvalidator.ingestion;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Un adjunto PDF ya ingresado desde una casilla, con el BL que generó y de qué correo vino. */
@Entity
@Table(name = "ingested_attachments")
public class IngestedAttachment {
    @Id
    private UUID id;

    @Column(name = "mailbox_id")
    private UUID mailboxId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "bl_id", nullable = false)
    private UUID blId;

    @Column(name = "message_key", nullable = false, length = 998)
    private String messageKey;

    @Column(nullable = false, length = 64)
    private String sha256;

    @Column(length = 320)
    private String sender;

    @Column(length = 998)
    private String subject;

    @Column(name = "file_name", length = 255)
    private String fileName;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @Column(name = "ingested_at", nullable = false)
    private Instant ingestedAt;

    protected IngestedAttachment() {
    }

    public IngestedAttachment(UUID mailboxId, UUID clientId, UUID blId, String messageKey, String sha256,
                              String sender, String subject, String fileName, Instant receivedAt,
                              Instant ingestedAt) {
        if (mailboxId == null || clientId == null || blId == null || messageKey == null || sha256 == null
                || receivedAt == null || ingestedAt == null) {
            throw new IllegalArgumentException("Faltan datos del adjunto ingresado");
        }
        this.id = UUID.randomUUID();
        this.mailboxId = mailboxId;
        this.clientId = clientId;
        this.blId = blId;
        this.messageKey = truncate(messageKey, 998);
        this.sha256 = sha256;
        this.sender = truncate(sender, 320);
        this.subject = truncate(subject, 998);
        this.fileName = truncate(fileName, 255);
        this.receivedAt = receivedAt;
        this.ingestedAt = ingestedAt;
    }

    // Los encabezados del correo los escribe un tercero: se recortan para que no rompan la inserción.
    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    public String getSender() {
        return sender;
    }

    /** Nulo si la casilla se borró. */
    public UUID getMailboxId() {
        return mailboxId;
    }

    /** Message-ID del correo, o "uid:&lt;uidvalidity&gt;:&lt;uid&gt;" si no lo tenía. */
    public String getMessageKey() {
        return messageKey;
    }

    public String getSubject() {
        return subject;
    }

    public String getFileName() {
        return fileName;
    }
}
