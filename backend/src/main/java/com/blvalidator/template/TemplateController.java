package com.blvalidator.template;

import java.util.List;
import java.util.UUID;

import com.blvalidator.client.CurrentClient;
import com.blvalidator.validation.DocumentSection;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/templates")
public class TemplateController {
    private final TemplateService templates;
    private final CurrentClient currentClient;

    public TemplateController(TemplateService templates, CurrentClient currentClient) {
        this.templates = templates;
        this.currentClient = currentClient;
    }

    @GetMapping
    public List<TemplateResponse> list() {
        return templates.list(currentClient.id()).stream()
                .map(details -> TemplateResponse.from(details.template(), details.fields()))
                .toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TemplateResponse create(@RequestBody CreateTemplateRequest request) {
        return TemplateResponse.from(templates.create(currentClient.id(), request.name()), List.of());
    }

    @PostMapping("/{templateId}/fields")
    @ResponseStatus(HttpStatus.CREATED)
    public FieldResponse addField(@PathVariable UUID templateId, @RequestBody FieldRequest request) {
        return FieldResponse.from(templates.addField(currentClient.id(), templateId,
                request.section(), request.name(), request.expectedValue()));
    }

    @PutMapping("/{templateId}/fields/{fieldId}")
    public FieldResponse updateField(@PathVariable UUID templateId, @PathVariable UUID fieldId,
                                     @RequestBody FieldRequest request) {
        return FieldResponse.from(templates.updateField(currentClient.id(), templateId, fieldId,
                request.section(), request.name(), request.expectedValue()));
    }

    @DeleteMapping("/{templateId}/fields/{fieldId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteField(@PathVariable UUID templateId, @PathVariable UUID fieldId) {
        templates.deleteField(currentClient.id(), templateId, fieldId);
    }

    public record CreateTemplateRequest(String name) {
    }

    public record FieldRequest(DocumentSection section, String name, String expectedValue) {
    }

    public record FieldResponse(UUID id, DocumentSection section, String name, String expectedValue) {
        static FieldResponse from(TemplateField field) {
            return new FieldResponse(field.getId(), field.getSection(), field.getName(), field.getExpectedValue());
        }
    }

    public record TemplateResponse(UUID id, String name, List<FieldResponse> fields) {
        static TemplateResponse from(Template template, List<TemplateField> fields) {
            return new TemplateResponse(template.getId(), template.getName(),
                    fields.stream().map(FieldResponse::from).toList());
        }
    }
}
