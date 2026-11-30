package com.blvalidator.reading;

import static com.blvalidator.reading.ReadingStatus.FOUND;
import static com.blvalidator.reading.ReadingStatus.NOT_FOUND;
import static com.blvalidator.reading.ReadingStatus.UNREADABLE;
import static com.blvalidator.validation.DocumentSection.CONSIGNEE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class BlDocumentReaderTest {

    @Test
    void readingClearlySeparatesFoundMissingAndUnreadableValues() {
        assertThat(new ReadValue(FOUND, "Empresa ejemplo").value()).isEqualTo("Empresa ejemplo");
        assertThat(new ReadValue(NOT_FOUND, null).status()).isEqualTo(NOT_FOUND);
        assertThat(new ReadValue(UNREADABLE, null).status()).isEqualTo(UNREADABLE);
    }

    @Test
    void inconsistentReadingsAreRejected() {
        assertThatThrownBy(() -> new ReadValue(FOUND, " ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReadValue(NOT_FOUND, "Empresa")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReadValue(UNREADABLE, "Empresa")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReadValue(null, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aReaderCanReturnTheBlNumberAndThenTheRequestedField() {
        UUID fieldId = UUID.randomUUID();
        RequestedField field = new RequestedField(fieldId, CONSIGNEE, "Nombre");
        BlDocumentReader reader = new BlDocumentReader() {
            @Override
            public ReadValue readBlNumber(byte[] pdf) {
                return new ReadValue(FOUND, "ABC123");
            }

            @Override
            public List<FieldReading> readFields(byte[] pdf, List<RequestedField> fields) {
                return List.of(new FieldReading(fields.getFirst().id(), new ReadValue(UNREADABLE, null)));
            }
        };

        byte[] examplePdf = {1, 2, 3};
        assertThat(reader.readBlNumber(examplePdf)).isEqualTo(new ReadValue(FOUND, "ABC123"));
        assertThat(reader.readFields(examplePdf, List.of(field)))
                .containsExactly(new FieldReading(fieldId, new ReadValue(UNREADABLE, null)));
    }
}
