package com.blvalidator.notice;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Aviso al remitente de un BL, guardado como pendiente (outbox) con el texto exacto que se va a enviar. Una tarea
 * lo envía después; si falla, reintenta con esperas crecientes y, al agotar los intentos, queda en FAILED.
 */
@Entity
@Table(name = "sender_notices")
public class SenderNotice {
    /** Espera antes de cada reintento: tras el 1.er fallo, 1 minuto; tras el 2.º, 5. El 3.er fallo es definitivo. */
    static final List<Duration> RETRY_DELAYS = List.of(Duration.ofMinutes(1), Duration.ofMinutes(5));
    static final int MAX_SEND_ATTEMPTS = RETRY_DELAYS.size() + 1;

    public enum Kind {
        /** El BL tiene campos que no coinciden o faltan. */
        CORRECTION,
        /** No se pudo leer el BL con seguridad. */
        UNREADABLE
    }

    public enum Status {
        PENDING,
        SENT,
        FAILED
    }

    @Id
    private UUID id;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "bl_id", nullable = false)
    private UUID blId;

    @Column(name = "attempt_id", nullable = false)
    private UUID attemptId;

    @Column(name = "mailbox_id")
    private UUID mailboxId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Kind kind;

    @Column(nullable = false, length = 320)
    private String recipient;

    @Column(nullable = false, length = 998)
    private String subject;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String body;

    @Column(name = "in_reply_to", length = 998)
    private String inReplyTo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;

    @Column(name = "requested_by", nullable = false)
    private UUID requestedBy;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "send_attempts", nullable = false)
    private int sendAttempts;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "last_error", length = 500)
    private String lastError;

    protected SenderNotice() {
    }

    SenderNotice(UUID clientId, UUID requestedBy, Instant now, NoticeDraft draft) {
        this.id = UUID.randomUUID();
        this.clientId = clientId;
        this.blId = draft.blId();
        this.attemptId = draft.attemptId();
        this.mailboxId = draft.mailboxId();
        this.kind = draft.kind();
        this.recipient = draft.recipient();
        this.subject = draft.subject();
        this.body = draft.body();
        this.inReplyTo = draft.inReplyTo();
        requestAgain(requestedBy, now);
    }

    /** Vuelve a encolar un aviso que falló. Uno pendiente o enviado no se repite. */
    void requestAgain(UUID requestedBy, Instant now) {
        if (status == Status.PENDING || status == Status.SENT) {
            throw new IllegalStateException("Ya se pidió un aviso para este resultado");
        }
        this.status = Status.PENDING;
        this.requestedBy = requestedBy;
        this.requestedAt = stored(now);
        this.sendAttempts = 0;
        this.nextAttemptAt = stored(now);
        this.lastError = null;
    }

    boolean isDue(Instant now) {
        return status == Status.PENDING && !nextAttemptAt.isAfter(now);
    }

    void markSent(Instant now) {
        sendAttempts++;
        status = Status.SENT;
        sentAt = stored(now);
        nextAttemptAt = null;
        lastError = null;
    }

    /** {@code permanent}: no tiene sentido reintentar (por ejemplo, la casilla se borró). */
    void recordFailure(Instant now, String error, boolean permanent) {
        sendAttempts++;
        lastError = error.substring(0, Math.min(error.length(), 500));
        if (permanent || sendAttempts >= MAX_SEND_ATTEMPTS) {
            status = Status.FAILED;
            nextAttemptAt = null;
        } else {
            nextAttemptAt = stored(now.plus(RETRY_DELAYS.get(sendAttempts - 1)));
        }
    }

    /**
     * PostgreSQL guarda microsegundos y redondea el resto: sin truncar, un aviso pedido a las 12:00:00.3456789
     * quedaría programado para las 12:00:00.345679 y no "vencería" a la hora en que se pidió.
     */
    private static Instant stored(Instant instant) {
        return instant.truncatedTo(ChronoUnit.MICROS);
    }

    public UUID getId() {
        return id;
    }

    public UUID getClientId() {
        return clientId;
    }

    public UUID getAttemptId() {
        return attemptId;
    }

    public UUID getMailboxId() {
        return mailboxId;
    }

    public Kind getKind() {
        return kind;
    }

    public String getRecipient() {
        return recipient;
    }

    public String getSubject() {
        return subject;
    }

    public String getBody() {
        return body;
    }

    public String getInReplyTo() {
        return inReplyTo;
    }

    public Status getStatus() {
        return status;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public int getSendAttempts() {
        return sendAttempts;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public Instant getSentAt() {
        return sentAt;
    }

    public String getLastError() {
        return lastError;
    }
}
