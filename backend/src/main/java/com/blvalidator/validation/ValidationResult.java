package com.blvalidator.validation;

import java.util.List;

public record ValidationResult(Status status, List<FieldEvaluation> fields) {

    public ValidationResult {
        fields = List.copyOf(fields);
    }

    public enum Status {
        VALIDATED,
        REJECTED,
        ERROR
    }
}
