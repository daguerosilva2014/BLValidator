package com.blvalidator.validation;

public record FieldEvaluation(DocumentSection section, String name, String expectedValue, String foundValue,
                              FieldResult result) {
}
