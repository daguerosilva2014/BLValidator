package com.blvalidator.validation;

import java.util.List;

public record ValidationResult(Status status, List<FieldEvaluation> fields, ErrorReason errorReason) {

    public ValidationResult {
        if (status == null || fields == null) {
            throw new IllegalArgumentException("El estado y la lista de campos son obligatorios");
        }
        if ((status == Status.ERROR) != (errorReason != null)) {
            throw new IllegalArgumentException("Solo un resultado ERROR debe indicar su causa");
        }
        fields = List.copyOf(fields);
    }

    public enum Status {
        VALIDATED,
        REJECTED,
        ERROR
    }

    public enum ErrorReason {
        CARRIER_NOT_FOUND,
        NO_EVALUABLE_FIELDS
    }
}
