package com.blvalidator.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static com.blvalidator.validation.DocumentSection.CONSIGNEE;
import static com.blvalidator.validation.DocumentSection.DESCRIPTION_OF_GOODS;

import java.util.List;

import org.junit.jupiter.api.Test;

class ValidationEngineTest {
    private final ValidationEngine engine = new ValidationEngine();

    @Test
    void comparesValuesFromTemplateAndPreservesEvidence() {
        ValidationResult result = engine.validate(List.of(
                new FieldInput(CONSIGNEE, "Nombre del consignee", "Empresa ejemplo", "EMPRESA EJEMPLO"),
                new FieldInput(DESCRIPTION_OF_GOODS, "Descripción", "Carga consolidada", "CARGA CONSOLIDADA")));

        assertThat(result.status()).isEqualTo(ValidationResult.Status.VALIDATED);
        assertThat(result.fields()).containsExactly(
                new FieldEvaluation(CONSIGNEE, "Nombre del consignee", "Empresa ejemplo", "EMPRESA EJEMPLO", FieldResult.MATCH),
                new FieldEvaluation(DESCRIPTION_OF_GOODS, "Descripción", "Carga consolidada", "CARGA CONSOLIDADA", FieldResult.MATCH));
    }

    @Test
    void missingAndMismatchedFieldsRejectWithoutDiscardingResults() {
        ValidationResult result = engine.validate(List.of(
                new FieldInput(CONSIGNEE, "Nombre", "Empresa", "Empresa"),
                new FieldInput(CONSIGNEE, "Identificación fiscal", "123", null),
                new FieldInput(CONSIGNEE, "Ciudad", "Buenos Aires", "Buenos Airez")));

        assertThat(result.status()).isEqualTo(ValidationResult.Status.REJECTED);
        assertThat(result.fields()).extracting(FieldEvaluation::result)
                .containsExactly(FieldResult.MATCH, FieldResult.MISSING, FieldResult.MISMATCH);
    }

    @Test
    void fieldsWithoutExpectedValuesAreNotEvaluated() {
        ValidationResult result = engine.validate(List.of(
                new FieldInput(CONSIGNEE, "Sin configurar", null, "Encontrado"),
                new FieldInput(CONSIGNEE, "Nombre", "Empresa", "Empresa")));

        assertThat(result.status()).isEqualTo(ValidationResult.Status.VALIDATED);
        assertThat(result.fields()).extracting(FieldEvaluation::name).containsExactly("Nombre");
        assertThat(engine.validate(List.of(new FieldInput(CONSIGNEE, "Sin configurar", null, null))).status())
                .isEqualTo(ValidationResult.Status.ERROR);
        ValidationResult emptyResult = engine.validate(List.of());
        assertThat(emptyResult.status()).isEqualTo(ValidationResult.Status.ERROR);
        assertThat(emptyResult.errorReason()).isEqualTo(ValidationResult.ErrorReason.NO_EVALUABLE_FIELDS);
    }

    @Test
    void aFieldMustHaveADocumentSection() {
        assertThatThrownBy(() -> new FieldInput(null, "Nombre", "Empresa", "Empresa"))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void errorReasonMustAgreeWithTheStatus() {
        assertThatThrownBy(() -> new ValidationResult(ValidationResult.Status.ERROR, List.of(), null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ValidationResult(ValidationResult.Status.VALIDATED, List.of(),
                ValidationResult.ErrorReason.CARRIER_NOT_FOUND))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void blankTemplateValueIsNotTreatedAsAValidExpectedValue() {
        assertThatThrownBy(() -> engine.validate(List.of(new FieldInput(CONSIGNEE, "Nombre", " ", "Empresa"))))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
