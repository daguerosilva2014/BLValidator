package com.blvalidator.history;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

public interface ProcessedBlRepository extends Repository<ProcessedBl, UUID> {
    ProcessedBl save(ProcessedBl bl);

    Optional<ProcessedBl> findByIdAndClientId(UUID id, UUID clientId);

    List<ProcessedBl> findAllByClientId(UUID clientId);
}
