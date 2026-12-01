package com.blvalidator.reading.gemini;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.blvalidator.reading.BlDocumentReader;
import com.blvalidator.reading.DocumentReadingException;
import com.blvalidator.reading.FieldReading;
import com.blvalidator.reading.ReadValue;
import com.blvalidator.reading.ReadingStatus;
import com.blvalidator.reading.RequestedField;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

@Component
public class GeminiDocumentReader implements BlDocumentReader {
    private static final String NUMBER_SCHEMA = """
            {"type":"object","additionalProperties":false,
             "properties":{"status":{"type":"string","enum":["FOUND","NOT_FOUND","UNREADABLE"]},
                           "value":{"type":["string","null"]}},
             "required":["status","value"]}
            """;
    private static final String FIELDS_SCHEMA = """
            {"type":"object","additionalProperties":false,
             "properties":{"fields":{"type":"array","items":{
               "type":"object","additionalProperties":false,
               "properties":{"field_id":{"type":"string"},
                             "status":{"type":"string","enum":["FOUND","NOT_FOUND","UNREADABLE"]},
                             "value":{"type":["string","null"]}},
               "required":["field_id","status","value"]}}},
             "required":["fields"]}
            """;

    private final GeminiClient client;
    private final ObjectMapper mapper;

    public GeminiDocumentReader(GeminiClient client, ObjectMapper mapper) {
        this.client = client;
        this.mapper = mapper;
    }

    @Override
    public ReadValue readBlNumber(byte[] pdf) {
        JsonNode result = client.read(pdf,
                "Lee el número completo del Bill of Lading. No lo confundas con el número de booking.",
                NUMBER_SCHEMA);
        return parseReading(result);
    }

    @Override
    public List<FieldReading> readFields(byte[] pdf, List<RequestedField> fields) {
        if (fields == null || fields.isEmpty()) {
            throw new IllegalArgumentException("Debe indicarse al menos un campo");
        }
        Set<UUID> requestedIds = new HashSet<>();
        for (RequestedField field : fields) {
            if (field == null || !requestedIds.add(field.id())) {
                throw new IllegalArgumentException("Los campos solicitados son inválidos o están repetidos");
            }
        }

        String task;
        try {
            task = "Lee cada campo solicitado y devuelve exactamente una lectura por field_id. Campos: "
                    + mapper.writeValueAsString(fields);
        } catch (JsonProcessingException exception) {
            throw new DocumentReadingException("No se pudieron preparar los campos solicitados");
        }
        JsonNode result = client.read(pdf, task, FIELDS_SCHEMA);
        if (!result.path("fields").isArray()) {
            throw new DocumentReadingException("La respuesta no contiene una lista válida de campos");
        }

        List<FieldReading> readings = new ArrayList<>();
        Set<UUID> receivedIds = new HashSet<>();
        for (JsonNode field : result.path("fields")) {
            UUID fieldId = parseFieldId(field);
            if (!requestedIds.contains(fieldId) || !receivedIds.add(fieldId)) {
                throw new DocumentReadingException("La respuesta contiene campos desconocidos o repetidos");
            }
            readings.add(new FieldReading(fieldId, parseReading(field)));
        }
        if (!receivedIds.equals(requestedIds)) {
            throw new DocumentReadingException("La respuesta no incluye todos los campos solicitados");
        }
        return readings;
    }

    private UUID parseFieldId(JsonNode field) {
        if (!field.path("field_id").isTextual()) {
            throw new DocumentReadingException("La respuesta contiene un identificador inválido");
        }
        try {
            return UUID.fromString(field.path("field_id").asText());
        } catch (IllegalArgumentException exception) {
            throw new DocumentReadingException("La respuesta contiene un identificador inválido");
        }
    }

    private ReadValue parseReading(JsonNode item) {
        JsonNode status = item.path("status");
        JsonNode value = item.get("value");
        if (!status.isTextual() || value == null || (!value.isNull() && !value.isTextual())) {
            throw new DocumentReadingException("La respuesta contiene una lectura inválida");
        }
        try {
            return new ReadValue(ReadingStatus.valueOf(status.asText()), value.isNull() ? null : value.asText());
        } catch (IllegalArgumentException exception) {
            throw new DocumentReadingException("La respuesta contiene una lectura inválida");
        }
    }
}
