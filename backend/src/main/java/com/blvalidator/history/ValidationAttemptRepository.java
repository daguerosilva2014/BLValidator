package com.blvalidator.history;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

public interface ValidationAttemptRepository extends Repository<ValidationAttempt, UUID> {
    ValidationAttempt save(ValidationAttempt attempt);

    List<ValidationAttempt> findAllByBlIdAndBlClientIdOrderByCreatedAtAsc(UUID blId, UUID clientId);

    Optional<ValidationAttempt> findFirstByBlIdAndBlClientIdOrderByCreatedAtDesc(UUID blId, UUID clientId);

    List<ValidationAttempt> findAllByBlClientId(UUID clientId);
}
