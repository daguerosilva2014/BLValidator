package com.blvalidator.history;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/** PDF original de un BL. Comparte el identificador con el BL: hay como máximo uno por BL. */
@Entity
@Table(name = "bl_documents")
public class BlDocument {
    @Id
    @Column(name = "bl_id")
    private UUID blId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bl_id")
    private ProcessedBl bl;

    // Sin @Lob: en PostgreSQL, @Lob usaría large objects (oid) en lugar de bytea.
    @Column(nullable = false)
    private byte[] content;

    @Column(name = "size_bytes", nullable = false)
    private int sizeBytes;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt;

    protected BlDocument() {
    }

    public BlDocument(ProcessedBl bl, byte[] content, Instant uploadedAt) {
        if (bl == null || content == null || content.length == 0 || uploadedAt == null) {
            throw new IllegalArgumentException("El documento necesita BL, contenido y fecha");
        }
        this.bl = bl;
        this.content = content;
        this.sizeBytes = content.length;
        this.uploadedAt = uploadedAt;
    }

    public byte[] getContent() {
        return content;
    }
}
