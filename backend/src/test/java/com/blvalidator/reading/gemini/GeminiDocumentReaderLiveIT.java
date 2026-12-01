package com.blvalidator.reading.gemini;

import static com.blvalidator.validation.DocumentSection.CONSIGNEE;
import static com.blvalidator.validation.DocumentSection.DESCRIPTION_OF_GOODS;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import com.blvalidator.reading.FieldReading;
import com.blvalidator.reading.ReadValue;
import com.blvalidator.reading.RequestedField;
import com.blvalidator.validation.FieldComparator;
import com.blvalidator.validation.FieldResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

// Se ejecuta solo al solicitar explícitamente esta clase con -Dtest.
class GeminiDocumentReaderLiveIT {

    @Test
    void readsAnExplicitlyProvidedPdfThroughTheRealApi() throws Exception {
        String apiKey = System.getenv("GEMINI_API_KEY");
        String pdfPath = System.getenv("BL_TEST_PDF");
        assertThat(apiKey).as("Configura GEMINI_API_KEY").isNotBlank();
        assertThat(pdfPath).as("Configura BL_TEST_PDF con la ruta del PDF").isNotBlank();

        byte[] pdf = Files.readAllBytes(Path.of(pdfPath));
        String model = System.getenv().getOrDefault("GEMINI_MODEL", "gemini-3.8-flash");
        ObjectMapper mapper = new ObjectMapper();
        GeminiClient client = new GeminiClient(RestClient.builder(), mapper, apiKey, model);
        GeminiDocumentReader reader = new GeminiDocumentReader(client, mapper);

        UUID nameId = UUID.randomUUID();
        UUID descriptionId = UUID.randomUUID();
        ReadValue number = reader.readBlNumber(pdf);
        List<FieldReading> fields = reader.readFields(pdf, List.of(
                new RequestedField(nameId, CONSIGNEE, "Nombre del consignee"),
                new RequestedField(descriptionId, DESCRIPTION_OF_GOODS, "Descripción de la carga")));

        assertThat(number.status()).isNotNull();
        assertThat(fields).hasSize(2);
        checkExpectedValue("BL_TEST_EXPECTED_NUMBER", "número de BL", number);
        for (FieldReading field : fields) {
            if (field.fieldId().equals(nameId)) {
                checkExpectedValue("BL_TEST_EXPECTED_NAME", "nombre del consignee", field.reading());
            }
            if (field.fieldId().equals(descriptionId)) {
                checkExpectedValue("BL_TEST_EXPECTED_DESCRIPTION", "descripción", field.reading());
            }
        }
    }

    private void checkExpectedValue(String variable, String field, ReadValue reading) {
        String expected = System.getenv(variable);
        if (expected == null || expected.isBlank()) {
            return;
        }
        FieldResult result = new FieldComparator().compare(expected, reading.value());
        assertThat(result).as("Comparación de %s", field).isEqualTo(FieldResult.MATCH);
    }
}
