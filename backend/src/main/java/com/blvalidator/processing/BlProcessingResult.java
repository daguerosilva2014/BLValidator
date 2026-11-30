package com.blvalidator.processing;

import java.util.UUID;

import com.blvalidator.validation.ValidationResult;

public record BlProcessingResult(UUID blId, UUID attemptId, ValidationResult validation) {
}
