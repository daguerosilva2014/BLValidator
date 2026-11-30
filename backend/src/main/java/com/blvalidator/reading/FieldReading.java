package com.blvalidator.reading;

import java.util.UUID;

public record FieldReading(UUID fieldId, ReadValue reading) {
    public FieldReading {
        if (fieldId == null || reading == null) {
            throw new IllegalArgumentException("La lectura necesita un campo y un resultado");
        }
    }
}
