package com.blvalidator.processing;

import com.blvalidator.validation.ValidationResult;

/** Resultado de leer y validar un PDF, todavía sin guardar. {@code blNumber} es nulo si no se pudo leer. */
public record ProcessingOutcome(String blNumber, ValidationResult validation) {
    public ProcessingOutcome {
        if (validation == null) {
            throw new IllegalArgumentException("El resultado de la validación es obligatorio");
        }
    }
}
