package com.blvalidator.template;

import java.util.UUID;

import com.blvalidator.validation.DocumentSection;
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
@Table(name = "template_fields")
public class TemplateField {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "template_id", nullable = false)
    private Template template;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private DocumentSection section;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(name = "expected_value", columnDefinition = "TEXT")
    private String expectedValue;

    protected TemplateField() {
    }

    public TemplateField(UUID id, Template template, DocumentSection section, String name, String expectedValue) {
        if (id == null || template == null) {
            throw new IllegalArgumentException("El campo necesita identificador y plantilla");
        }
        this.id = id;
        this.template = template;
        update(section, name, expectedValue);
    }

    public void update(DocumentSection section, String name, String expectedValue) {
        if (section == null) {
            throw new IllegalArgumentException("La sección del campo es obligatoria");
        }
        if (name == null || name.isBlank() || name.strip().length() > 255) {
            throw new IllegalArgumentException("El nombre del campo debe tener entre 1 y 255 caracteres");
        }
        this.section = section;
        this.name = name.strip();
        // Un valor en blanco equivale a no tener valor esperado: el campo no se evalúa.
        this.expectedValue = expectedValue == null || expectedValue.isBlank() ? null : expectedValue.strip();
    }

    public UUID getId() {
        return id;
    }

    public Template getTemplate() {
        return template;
    }

    public DocumentSection getSection() {
        return section;
    }

    public String getName() {
        return name;
    }

    public String getExpectedValue() {
        return expectedValue;
    }
}
