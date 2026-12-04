package com.blvalidator.history;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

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
@Table(name = "processed_bls")
public class ProcessedBl {
    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "client_id", nullable = false)
    private Client client;

    @Column(name = "bl_number", length = 255)
    private String blNumber;

    @Column(name = "processing_started_at")
    private Instant processingStartedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private BlSource source = BlSource.UPLOAD;

    @Column(name = "received_from", length = 320)
    private String receivedFrom;

    protected ProcessedBl() {
    }

    public ProcessedBl(UUID id, Client client, String blNumber) {
        if (id == null || client == null) {
            throw new IllegalArgumentException("El BL necesita un identificador y una empresa");
        }
        this.id = id;
        this.client = client;
        this.blNumber = normalizeNumber(blNumber);
    }

    private static String normalizeNumber(String blNumber) {
        if (blNumber != null && (blNumber.isBlank() || blNumber.length() > 255)) {
            throw new IllegalArgumentException("El número de BL es inválido");
        }
        return blNumber == null ? null : blNumber.strip();
    }

    /**
     * Hay un reproceso en curso si se marcó el inicio y todavía no venció. El vencimiento cubre el caso
     * de un proceso que murió sin liberar el candado (por ejemplo, si se reinició el servidor).
     */
    public boolean isProcessing(Instant now, Duration timeout) {
        return processingStartedAt != null && processingStartedAt.plus(timeout).isAfter(now);
    }

    public void startProcessing(Instant now) {
        this.processingStartedAt = now;
    }

    public void finishProcessing() {
        this.processingStartedAt = null;
    }

    /** {@code sender} es la dirección del remitente; puede ser nula si el correo no la tenía. */
    public void markReceivedByEmail(String sender) {
        this.source = BlSource.EMAIL;
        this.receivedFrom = sender == null || sender.isBlank() ? null
                : sender.strip().substring(0, Math.min(sender.strip().length(), 320));
    }

    /** Completa el número si la lectura anterior no lo encontró. Un número ya guardado no se cambia. */
    public void assignNumberIfMissing(String readNumber) {
        if (blNumber == null && readNumber != null) {
            this.blNumber = normalizeNumber(readNumber);
        }
    }

    public UUID getId() {
        return id;
    }

    public String getBlNumber() {
        return blNumber;
    }

    public BlSource getSource() {
        return source;
    }

    public String getReceivedFrom() {
        return receivedFrom;
    }
}
