package com.blvalidator.processing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.blvalidator.carrier.Carrier;
import com.blvalidator.carrier.CarrierService;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.common.NotFoundException;
import com.blvalidator.reading.BlDocumentReader;
import com.blvalidator.reading.DocumentReadingException;
import com.blvalidator.reading.FieldReading;
import com.blvalidator.reading.ReadValue;
import com.blvalidator.reading.ReadingStatus;
import com.blvalidator.reading.RequestedField;
import com.blvalidator.template.TemplateField;
import com.blvalidator.template.TemplateFieldRepository;
import com.blvalidator.validation.ErrorReason;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PdfProcessingService {
    private static final Logger log = LoggerFactory.getLogger(PdfProcessingService.class);

    private final ClientRepository clients;
    private final CarrierService carriers;
    private final TemplateFieldRepository fields;
    private final BlProcessingService processing;
    private final BlDocumentReader documentReader;

    public PdfProcessingService(ClientRepository clients, CarrierService carriers,
                                TemplateFieldRepository fields, BlProcessingService processing,
                                BlDocumentReader documentReader) {
        this.clients = clients;
        this.carriers = carriers;
        this.fields = fields;
        this.processing = processing;
        this.documentReader = documentReader;
    }

    public BlProcessingResult process(UUID clientId, byte[] pdf) {
        return process(clientId, pdf, documentReader);
    }

    public BlProcessingResult process(UUID clientId, byte[] pdf, BlDocumentReader reader) {
        if (clientId == null || pdf == null || pdf.length == 0 || reader == null) {
            throw new IllegalArgumentException("La empresa, el PDF y el lector son obligatorios");
        }
        if (!clients.existsById(clientId)) {
            throw new NotFoundException("La empresa no está disponible");
        }

        ReadValue number;
        try {
            number = reader.readBlNumber(pdf);
        } catch (DocumentReadingException exception) {
            return recordServiceFailure(clientId, null, exception);
        }
        if (number == null) {
            throw new IllegalArgumentException("El lector no devolvió el número de BL");
        }
        if (number.status() == ReadingStatus.UNREADABLE) {
            return processing.recordReadingError(clientId, null, ErrorReason.DOCUMENT_UNREADABLE);
        }
        if (number.status() == ReadingStatus.NOT_FOUND) {
            return processing.recordReadingError(clientId, null, ErrorReason.BL_NUMBER_NOT_FOUND);
        }

        Optional<Carrier> carrier = carriers.findByBlNumber(clientId, number.value());
        if (carrier.isEmpty()) {
            return processing.process(clientId, number.value(), Map.of());
        }

        UUID templateId = carrier.get().getTemplate().getId();
        List<RequestedField> requested = getRequestedFields(clientId, templateId);
        if (requested.isEmpty()) {
            return processing.process(clientId, number.value(), Map.of());
        }
        List<FieldReading> readings;
        try {
            readings = reader.readFields(pdf, requested);
        } catch (DocumentReadingException exception) {
            return recordServiceFailure(clientId, number.value(), exception);
        }
        Map<UUID, ReadValue> readingsByField = checkReadings(requested, readings);
        Map<UUID, String> values = new HashMap<>();
        for (RequestedField field : requested) {
            ReadValue reading = readingsByField.get(field.id());
            if (reading.status() == ReadingStatus.UNREADABLE) {
                return processing.recordReadingError(clientId, number.value(), ErrorReason.DOCUMENT_UNREADABLE);
            }
            // Un valor null indica que el campo se buscó, pero no se encontró.
            values.put(field.id(), reading.value());
        }
        return processing.process(clientId, number.value(), values);
    }

    private BlProcessingResult recordServiceFailure(UUID clientId, String blNumber, DocumentReadingException exception) {
        // El mensaje de la excepción no incluye el contenido del documento ni la respuesta del proveedor.
        log.warn("Falló el servicio de lectura para la empresa {}: {}", clientId, exception.getMessage());
        return processing.recordReadingError(clientId, blNumber, ErrorReason.READING_SERVICE_FAILED);
    }

    private List<RequestedField> getRequestedFields(UUID clientId, UUID templateId) {
        List<RequestedField> requested = new ArrayList<>();
        for (TemplateField field : fields.findAllByTemplateIdAndTemplateClientId(templateId, clientId)) {
            if (field.getExpectedValue() != null) {
                requested.add(new RequestedField(field.getId(), field.getSection(), field.getName()));
            }
        }
        return requested;
    }

    private Map<UUID, ReadValue> checkReadings(List<RequestedField> requested, List<FieldReading> readings) {
        if (readings == null) {
            throw new IllegalArgumentException("El lector no devolvió los resultados de los campos");
        }
        Set<UUID> requestedIds = new HashSet<>();
        for (RequestedField field : requested) {
            requestedIds.add(field.id());
        }
        Set<UUID> receivedIds = new HashSet<>();
        Map<UUID, ReadValue> values = new HashMap<>();
        for (FieldReading reading : readings) {
            if (reading == null || !requestedIds.contains(reading.fieldId()) || !receivedIds.add(reading.fieldId())) {
                throw new IllegalArgumentException("Los resultados de lectura no corresponden a la plantilla");
            }
            values.put(reading.fieldId(), reading.reading());
        }
        if (!receivedIds.equals(requestedIds)) {
            throw new IllegalArgumentException("Faltan resultados de lectura de la plantilla");
        }
        return values;
    }
}
