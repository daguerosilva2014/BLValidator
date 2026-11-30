package com.blvalidator.history;

import java.util.UUID;

import com.blvalidator.validation.DocumentSection;
import com.blvalidator.validation.FieldEvaluation;
import com.blvalidator.validation.FieldResult;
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
@Table(name = "field_results")
public class StoredFieldResult {
    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "attempt_id", nullable = false)
    private ValidationAttempt attempt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private DocumentSection section;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(name = "expected_value", nullable = false, columnDefinition = "TEXT")
    private String expectedValue;

    @Column(name = "found_value", columnDefinition = "TEXT")
    private String foundValue;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private FieldResult result;

    protected StoredFieldResult() {
    }

    public StoredFieldResult(UUID id, ValidationAttempt attempt, FieldEvaluation field) {
        if (id == null || attempt == null || field == null) {
            throw new IllegalArgumentException("El resultado necesita identificador, intento y campo");
        }
        this.id = id;
        this.attempt = attempt;
        this.section = field.section();
        this.name = field.name();
        this.expectedValue = field.expectedValue();
        this.foundValue = field.foundValue();
        this.result = field.result();
    }

    public String getName() {
        return name;
    }

    public String getExpectedValue() {
        return expectedValue;
    }

    public String getFoundValue() {
        return foundValue;
    }

    public FieldResult getResult() {
        return result;
    }

    public DocumentSection getSection() {
        return section;
    }
}
