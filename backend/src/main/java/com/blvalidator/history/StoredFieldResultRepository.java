package com.blvalidator.history;

import java.util.List;
import java.util.UUID;

import org.springframework.data.repository.Repository;

public interface StoredFieldResultRepository extends Repository<StoredFieldResult, UUID> {
    StoredFieldResult save(StoredFieldResult result);

    List<StoredFieldResult> findAllByAttemptIdAndAttemptBlClientId(UUID attemptId, UUID clientId);
}
