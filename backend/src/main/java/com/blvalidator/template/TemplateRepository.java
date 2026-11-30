package com.blvalidator.template;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

public interface TemplateRepository extends Repository<Template, UUID> {
    Template save(Template template);

    List<Template> findAllByClientId(UUID clientId);

    Optional<Template> findByIdAndClientId(UUID id, UUID clientId);
}
