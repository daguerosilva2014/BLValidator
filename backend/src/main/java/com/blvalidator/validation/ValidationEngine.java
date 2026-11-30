package com.blvalidator.validation;

import java.util.ArrayList;
import java.util.List;

public class ValidationEngine {

    private final FieldComparator comparator = new FieldComparator();

    public ValidationResult validate(List<FieldInput> fields) {
        List<FieldEvaluation> evaluatedFields = new ArrayList<>();
        boolean hasFailedField = false;

        for (FieldInput field : fields) {
            String expected = field.templateValue();
            if (expected == null) {
                continue;
            }

            FieldResult result = comparator.compare(expected, field.foundValue());
            evaluatedFields.add(new FieldEvaluation(field.section(), field.name(), expected, field.foundValue(), result));

            if (result != FieldResult.MATCH) {
                hasFailedField = true;
            }
        }

        ValidationResult.Status status;
        if (evaluatedFields.isEmpty()) {
            return new ValidationResult(ValidationResult.Status.ERROR, evaluatedFields, ValidationResult.ErrorReason.NO_EVALUABLE_FIELDS);
        } else if (hasFailedField) {
            return new ValidationResult(ValidationResult.Status.REJECTED, evaluatedFields, null);
        } else {
            return new ValidationResult(ValidationResult.Status.VALIDATED, evaluatedFields, null);
        }
    }
}
