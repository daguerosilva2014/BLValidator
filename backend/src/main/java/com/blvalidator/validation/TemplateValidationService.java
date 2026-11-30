package com.blvalidator.validation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.blvalidator.template.TemplateField;
import com.blvalidator.template.TemplateFieldRepository;
import com.blvalidator.template.TemplateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TemplateValidationService {

    private final TemplateRepository templates;
    private final TemplateFieldRepository templateFields;

    public TemplateValidationService(TemplateRepository templates, TemplateFieldRepository templateFields) {
        this.templates = templates;
        this.templateFields = templateFields;
    }

    // Cada campo evaluable debe estar presente; un valor null indica que no se encontró en el BL.
    @Transactional(readOnly = true)
    public ValidationResult validate(UUID clientId, UUID templateId, Map<UUID, String> foundValues) {
        if (clientId == null || templateId == null || foundValues == null) {
            throw new IllegalArgumentException("La empresa, la plantilla y los valores leídos son obligatorios");
        }
        if (templates.findByIdAndClientId(templateId, clientId).isEmpty()) {
            throw new IllegalArgumentException("La plantilla no está disponible");
        }

        List<TemplateField> fields = templateFields.findAllByTemplateIdAndTemplateClientId(templateId, clientId);
        for (UUID fieldId : foundValues.keySet()) {
            boolean belongsToTemplate = false;
            for (TemplateField field : fields) {
                if (field.getId().equals(fieldId)) {
                    belongsToTemplate = true;
                    break;
                }
            }
            if (!belongsToTemplate) {
                throw new IllegalArgumentException("Los valores leídos no corresponden a la plantilla");
            }
        }

        List<FieldInput> inputs = new ArrayList<>();
        for (TemplateField field : fields) {
            if (field.getExpectedValue() != null && !foundValues.containsKey(field.getId())) {
                throw new IllegalArgumentException("Falta el resultado de lectura de un campo");
            }
            inputs.add(new FieldInput(field.getSection(), field.getName(), field.getExpectedValue(),
                    foundValues.get(field.getId())));
        }
        return new ValidationEngine().validate(inputs);
    }
}
