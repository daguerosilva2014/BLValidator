package com.blvalidator.history;

import java.time.Instant;
import java.util.UUID;

import com.blvalidator.validation.ErrorReason;
import com.blvalidator.validation.ValidationResult;

/** Estado del último intento de un BL, para listados. */
public record BlSummary(UUID blId, String blNumber, Instant processedAt, ValidationResult.Status status,
                        ErrorReason errorReason, BlSource source) {
}
