package com.blvalidator.history;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.blvalidator.validation.ErrorReason;
import com.blvalidator.validation.FieldEvaluation;
import com.blvalidator.validation.ValidationResult;
import org.springframework.lang.Nullable;

/** {@code createdByEmail} es nulo en los intentos anteriores al registro de autores. */
public record AttemptDetails(UUID id, Instant createdAt, ValidationResult.Status status,
                             @Nullable ErrorReason errorReason, List<FieldEvaluation> fields,
                             @Nullable String createdByEmail, boolean approvedManually) {
    public AttemptDetails {
        fields = List.copyOf(fields);
    }
}
