package com.blvalidator.validation;

import java.util.Objects;

import com.blvalidator.template.DocumentSection;

public record FieldInput(DocumentSection section, String name, String templateValue, String foundValue) {
    public FieldInput {
        Objects.requireNonNull(section, "La sección del documento es obligatoria");
    }
}
