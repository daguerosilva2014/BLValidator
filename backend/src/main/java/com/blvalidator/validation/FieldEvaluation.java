package com.blvalidator.validation;

import com.blvalidator.template.DocumentSection;
import org.springframework.lang.Nullable;

public record FieldEvaluation(DocumentSection section, String name, String expectedValue, @Nullable String foundValue,
                              FieldResult result) {
}
