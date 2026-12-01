package com.blvalidator.template;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

public interface TemplateFieldRepository extends Repository<TemplateField, UUID> {
    TemplateField save(TemplateField field);

    List<TemplateField> findAllByTemplateIdAndTemplateClientId(UUID templateId, UUID clientId);

    List<TemplateField> findAllByTemplateClientId(UUID clientId);

    Optional<TemplateField> findByIdAndTemplateIdAndTemplateClientId(UUID id, UUID templateId, UUID clientId);

    void delete(TemplateField field);
}
