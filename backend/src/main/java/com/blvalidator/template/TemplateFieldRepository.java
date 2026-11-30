package com.blvalidator.template;

import java.util.List;
import java.util.UUID;

import org.springframework.data.repository.Repository;

public interface TemplateFieldRepository extends Repository<TemplateField, UUID> {
    TemplateField save(TemplateField field);

    List<TemplateField> findAllByTemplateIdAndTemplateClientId(UUID templateId, UUID clientId);
}
