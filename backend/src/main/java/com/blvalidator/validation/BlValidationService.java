package com.blvalidator.validation;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.blvalidator.carrier.Carrier;
import com.blvalidator.carrier.CarrierService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BlValidationService {

    private final CarrierService carriers;
    private final TemplateValidationService templateValidation;

    public BlValidationService(CarrierService carriers, TemplateValidationService templateValidation) {
        this.carriers = carriers;
        this.templateValidation = templateValidation;
    }

    @Transactional(readOnly = true)
    public ValidationResult validate(UUID clientId, String blNumber, Map<UUID, String> foundValues) {
        if (clientId == null || blNumber == null || blNumber.isBlank() || foundValues == null) {
            throw new IllegalArgumentException("La empresa, el número de BL y los valores leídos son obligatorios");
        }

        Optional<Carrier> carrier = carriers.findByBlNumber(clientId, blNumber);
        if (carrier.isEmpty()) {
            return new ValidationResult(ValidationResult.Status.ERROR, List.of(), ValidationResult.ErrorReason.CARRIER_NOT_FOUND);
        }

        UUID templateId = carrier.get().getTemplate().getId();
        return templateValidation.validate(clientId, templateId, foundValues);
    }
}
