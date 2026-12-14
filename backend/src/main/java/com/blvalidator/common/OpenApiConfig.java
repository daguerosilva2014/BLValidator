package com.blvalidator.common;

import java.util.ArrayList;
import java.util.Arrays;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.PropertyCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.lang.Nullable;

/**
 * Ajusta la especificación OpenAPI de la que se generan los tipos del frontend (frontend/openapi.json).
 *
 * <p>springdoc considera opcional cualquier campo de un record. La regla de esta API es la contraria: Jackson
 * siempre escribe todos los campos, y solo los marcados con {@link Nullable} pueden venir en null.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI openApi() {
        return new OpenAPI().info(new Info().title("BL Validator API").version("v1"));
    }

    /** Marca como nullable cada propiedad cuyo campo del record tiene @Nullable. */
    @Bean
    public PropertyCustomizer nullableProperties() {
        return (property, type) -> {
            boolean nullable = type.getCtxAnnotations() != null && Arrays.stream(type.getCtxAnnotations())
                    .anyMatch(annotation -> annotation instanceof Nullable);
            if (nullable) {
                property.setNullable(true);
            }
            return property;
        };
    }

    /** Marca como obligatorias todas las propiedades de todos los esquemas. */
    @Bean
    public OpenApiCustomizer allPropertiesRequired() {
        return openApi -> openApi.getComponents().getSchemas().values().forEach(schema -> {
            if (schema.getProperties() != null) {
                schema.setRequired(new ArrayList<>(schema.getProperties().keySet()));
            }
        });
    }
}
