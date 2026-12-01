package com.blvalidator.history;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.blvalidator.validation.ErrorReason;
import com.blvalidator.validation.FieldEvaluation;
import com.blvalidator.validation.ValidationResult;

public record AttemptDetails(UUID id, Instant createdAt, ValidationResult.Status status,
                             ErrorReason errorReason, List<FieldEvaluation> fields) {
    public AttemptDetails {
        fields = List.copyOf(fields);
    }
}
