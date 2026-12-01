package com.blvalidator.processing;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.blvalidator.history.BlHistoryService;
import com.blvalidator.history.ProcessedBl;
import com.blvalidator.history.ValidationAttempt;
import com.blvalidator.validation.BlValidationService;
import com.blvalidator.validation.ErrorReason;
import com.blvalidator.validation.ValidationResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BlProcessingService {

    private final BlValidationService validation;
    private final BlHistoryService history;

    public BlProcessingService(BlValidationService validation, BlHistoryService history) {
        this.validation = validation;
        this.history = history;
    }

    @Transactional
    public BlProcessingResult recordReadingError(UUID clientId, String blNumber, ErrorReason reason) {
        if (reason != ErrorReason.BL_NUMBER_NOT_FOUND
                && reason != ErrorReason.DOCUMENT_UNREADABLE
                && reason != ErrorReason.READING_SERVICE_FAILED) {
            throw new IllegalArgumentException("La causa no corresponde a un error de lectura");
        }
        ValidationResult result = new ValidationResult(ValidationResult.Status.ERROR, List.of(), reason);
        ProcessedBl bl = history.createBl(clientId, blNumber);
        ValidationAttempt attempt = history.saveAttempt(clientId, bl.getId(), result);
        return new BlProcessingResult(bl.getId(), attempt.getId(), result);
    }

    @Transactional
    public BlProcessingResult process(UUID clientId, String blNumber, Map<UUID, String> foundValues) {
        ValidationResult result = validation.validate(clientId, blNumber, foundValues);
        ProcessedBl bl = history.createBl(clientId, blNumber);
        ValidationAttempt attempt = history.saveAttempt(clientId, bl.getId(), result);
        return new BlProcessingResult(bl.getId(), attempt.getId(), result);
    }
}
