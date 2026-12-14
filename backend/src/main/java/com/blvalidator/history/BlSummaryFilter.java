package com.blvalidator.history;

import java.time.Instant;
import java.util.Locale;

import com.blvalidator.validation.ValidationResult;

/**
 * Filtros opcionales del historial; un valor nulo no filtra. {@code status} se compara con el último intento.
 * {@code from} es inclusivo y {@code to} exclusivo: el cliente decide qué instantes son "el día" en su zona.
 */
public record BlSummaryFilter(ValidationResult.Status status, BlSource source, String blNumber,
                              Instant from, Instant to) {
    static final int MAX_NUMBER_LENGTH = 255;

    public BlSummaryFilter {
        blNumber = blNumber == null || blNumber.isBlank() ? null : blNumber.strip();
        if (blNumber != null && blNumber.length() > MAX_NUMBER_LENGTH) {
            throw new IllegalArgumentException("El número de BL a buscar admite hasta " + MAX_NUMBER_LENGTH + " caracteres");
        }
        if (from != null && to != null && !from.isBefore(to)) {
            throw new IllegalArgumentException("La fecha desde debe ser anterior a la fecha hasta");
        }
    }

    public static BlSummaryFilter none() {
        return new BlSummaryFilter(null, null, null, null, null);
    }

    /** Patrón para {@code like}: en minúsculas, con los comodines del texto escapados para buscarlos literalmente. */
    String blNumberPattern() {
        if (blNumber == null) {
            return null;
        }
        String escaped = blNumber.toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
