package com.blvalidator.common;

import java.util.List;

/**
 * Una página de resultados, tal como la expone la API. Se usa en lugar del {@code Page} de Spring
 * para que el contrato JSON no dependa de los detalles internos del framework.
 */
public record PageResponse<T>(List<T> items, int page, int size, long totalItems, int totalPages) {
    public PageResponse {
        items = List.copyOf(items);
    }
}
