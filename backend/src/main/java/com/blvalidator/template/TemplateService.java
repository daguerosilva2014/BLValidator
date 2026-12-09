package com.blvalidator.template;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.common.AuditAction;
import com.blvalidator.common.AuditTrail;
import com.blvalidator.common.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TemplateService {
    private static final Comparator<TemplateField> FIELD_ORDER = Comparator
            .comparing(TemplateField::getSection)
            .thenComparing(TemplateField::getName, String.CASE_INSENSITIVE_ORDER);

    private final ClientRepository clients;
    private final TemplateRepository templates;
    private final TemplateFieldRepository fields;
    private final AuditTrail audit;

    public TemplateService(ClientRepository clients, TemplateRepository templates, TemplateFieldRepository fields,
                           AuditTrail audit) {
        this.clients = clients;
        this.templates = templates;
        this.fields = fields;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<TemplateDetails> list(UUID clientId) {
        requireClientId(clientId);
        Map<UUID, List<TemplateField>> fieldsByTemplate = new HashMap<>();
        // Una sola consulta para todos los campos de la empresa, en lugar de una por plantilla.
        for (TemplateField field : fields.findAllByTemplateClientId(clientId)) {
            fieldsByTemplate.computeIfAbsent(field.getTemplate().getId(), id -> new ArrayList<>()).add(field);
        }
        List<TemplateDetails> result = new ArrayList<>();
        for (Template template : templates.findAllByClientId(clientId)) {
            List<TemplateField> templateFields = fieldsByTemplate.getOrDefault(template.getId(), new ArrayList<>());
            templateFields.sort(FIELD_ORDER);
            result.add(new TemplateDetails(template, templateFields));
        }
        result.sort(Comparator.comparing(details -> details.template().getName(), String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    @Transactional
    public Template create(UUID clientId, String name) {
        requireClientId(clientId);
        Client client = clients.findById(clientId)
                .orElseThrow(() -> new NotFoundException("La empresa no está disponible"));
        Template template = templates.save(new Template(UUID.randomUUID(), client, name));
        audit.record(clientId, AuditAction.TEMPLATE_CREATED, template.getId(),
                "Plantilla \"" + template.getName() + "\"");
        return template;
    }

    @Transactional
    public TemplateField addField(UUID clientId, UUID templateId, DocumentSection section, String name,
                                  String expectedValue) {
        Template template = findTemplate(clientId, templateId);
        TemplateField field = fields.save(new TemplateField(UUID.randomUUID(), template, section, name, expectedValue));
        audit.record(clientId, AuditAction.TEMPLATE_FIELD_ADDED, field.getId(),
                "Plantilla \"" + template.getName() + "\": " + describe(field));
        return field;
    }

    @Transactional
    public TemplateField updateField(UUID clientId, UUID templateId, UUID fieldId, DocumentSection section,
                                     String name, String expectedValue) {
        TemplateField field = findField(clientId, templateId, fieldId);
        String before = describe(field);
        field.update(section, name, expectedValue);
        audit.record(clientId, AuditAction.TEMPLATE_FIELD_UPDATED, field.getId(),
                "Plantilla \"" + field.getTemplate().getName() + "\": " + AuditTrail.change(before, describe(field)));
        return field;
    }

    // Borrar un campo no altera el historial: cada resultado guarda una copia de sus valores.
    @Transactional
    public void deleteField(UUID clientId, UUID templateId, UUID fieldId) {
        TemplateField field = findField(clientId, templateId, fieldId);
        fields.delete(field);
        audit.record(clientId, AuditAction.TEMPLATE_FIELD_DELETED, field.getId(),
                "Plantilla \"" + field.getTemplate().getName() + "\": " + describe(field));
    }

    private static String describe(TemplateField field) {
        String value = field.getExpectedValue() == null ? "sin valor esperado" : "\"" + field.getExpectedValue() + "\"";
        return field.getSection() + " › \"" + field.getName() + "\" = " + value;
    }

    private Template findTemplate(UUID clientId, UUID templateId) {
        requireClientId(clientId);
        if (templateId == null) {
            throw new IllegalArgumentException("La plantilla es obligatoria");
        }
        return templates.findByIdAndClientId(templateId, clientId)
                .orElseThrow(() -> new NotFoundException("La plantilla no está disponible"));
    }

    private TemplateField findField(UUID clientId, UUID templateId, UUID fieldId) {
        requireClientId(clientId);
        if (templateId == null || fieldId == null) {
            throw new IllegalArgumentException("La plantilla y el campo son obligatorios");
        }
        return fields.findByIdAndTemplateIdAndTemplateClientId(fieldId, templateId, clientId)
                .orElseThrow(() -> new NotFoundException("El campo no está disponible"));
    }

    private void requireClientId(UUID clientId) {
        if (clientId == null) {
            throw new IllegalArgumentException("La empresa es obligatoria");
        }
    }
}
