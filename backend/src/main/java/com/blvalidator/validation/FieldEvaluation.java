package com.blvalidator.validation;

import com.blvalidator.template.DocumentSection;

public record FieldEvaluation(DocumentSection section, String name, String expectedValue, String foundValue,
                              FieldResult result) {
}
