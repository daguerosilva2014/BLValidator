package com.blvalidator.processing;

import java.util.Map;
import java.util.UUID;

import com.blvalidator.history.BlHistoryService;
import com.blvalidator.history.ProcessedBl;
import com.blvalidator.history.ValidationAttempt;
import com.blvalidator.validation.BlValidationService;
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
    public BlProcessingResult process(UUID clientId, String blNumber, Map<UUID, String> foundValues) {
        ValidationResult result = validation.validate(clientId, blNumber, foundValues);
        ProcessedBl bl = history.createBl(clientId, blNumber);
        ValidationAttempt attempt = history.saveAttempt(clientId, bl.getId(), result);
        return new BlProcessingResult(bl.getId(), attempt.getId(), result);
    }
}
