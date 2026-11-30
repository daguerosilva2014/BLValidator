package com.blvalidator.reading;

public record ReadValue(ReadingStatus status, String value) {
    public ReadValue {
        if (status == null) {
            throw new IllegalArgumentException("El estado de lectura es obligatorio");
        }
        if (status == ReadingStatus.FOUND && (value == null || value.isBlank())) {
            throw new IllegalArgumentException("Un dato encontrado debe tener un valor");
        }
        if (status != ReadingStatus.FOUND && value != null) {
            throw new IllegalArgumentException("Un dato ausente o ilegible no debe incluir un valor");
        }
    }
}
