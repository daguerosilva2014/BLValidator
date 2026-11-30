package com.blvalidator.reading;

import java.util.UUID;

import com.blvalidator.validation.DocumentSection;

public record RequestedField(UUID id, DocumentSection section, String name) {
    public RequestedField {
        if (id == null || section == null || name == null || name.isBlank()) {
            throw new IllegalArgumentException("El campo necesita identificador, sección y nombre");
        }
    }
}
