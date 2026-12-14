package com.blvalidator.history;

import java.time.Instant;
import java.util.UUID;

import com.blvalidator.validation.ErrorReason;
import com.blvalidator.validation.ValidationResult;
import org.springframework.lang.Nullable;

/** Estado del último intento de un BL, para listados. */
public record BlSummary(UUID blId, @Nullable String blNumber, Instant processedAt, ValidationResult.Status status,
                        @Nullable ErrorReason errorReason, BlSource source) {
}
