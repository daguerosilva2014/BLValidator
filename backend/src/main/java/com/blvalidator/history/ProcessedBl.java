package com.blvalidator.history;

import java.util.UUID;

import com.blvalidator.client.Client;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

    protected ProcessedBl() {
    }

    public ProcessedBl(UUID id, Client client, String blNumber) {
        if (id == null || client == null) {
            throw new IllegalArgumentException("El BL necesita un identificador y una empresa");
        }
        if (blNumber != null && (blNumber.isBlank() || blNumber.length() > 255)) {
            throw new IllegalArgumentException("El número de BL es inválido");
        }
        this.id = id;
        this.client = client;
        this.blNumber = blNumber == null ? null : blNumber.strip();
    }

    public UUID getId() {
        return id;
    }

    public String getBlNumber() {
        return blNumber;
    }
}
