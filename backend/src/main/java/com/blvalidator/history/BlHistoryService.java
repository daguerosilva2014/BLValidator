package com.blvalidator.history;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.validation.FieldEvaluation;
import com.blvalidator.validation.ValidationResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BlHistoryService {
    private final ClientRepository clients;
    private final ProcessedBlRepository bls;
    private final ValidationAttemptRepository attempts;
    private final StoredFieldResultRepository fieldResults;

    public BlHistoryService(ClientRepository clients, ProcessedBlRepository bls,
                            ValidationAttemptRepository attempts, StoredFieldResultRepository fieldResults) {
        this.clients = clients;
        this.bls = bls;
        this.attempts = attempts;
        this.fieldResults = fieldResults;
    }

    @Transactional
    public ProcessedBl createBl(UUID clientId, String blNumber) {
        if (clientId == null) {
            throw new IllegalArgumentException("La empresa es obligatoria");
        }
        Client client = clients.findById(clientId)
                .orElseThrow(() -> new IllegalArgumentException("La empresa no está disponible"));
        return bls.save(new ProcessedBl(UUID.randomUUID(), client, blNumber));
    }

    @Transactional(readOnly = true)
    public BlHistory getHistory(UUID clientId, UUID blId) {
        if (clientId == null || blId == null) {
            throw new IllegalArgumentException("La empresa y el BL son obligatorios");
        }
        ProcessedBl bl = bls.findByIdAndClientId(blId, clientId)
                .orElseThrow(() -> new IllegalArgumentException("El BL no está disponible"));

        List<AttemptDetails> history = new ArrayList<>();
        for (ValidationAttempt attempt : attempts.findAllByBlIdAndBlClientIdOrderByCreatedAtAsc(blId, clientId)) {
            history.add(getAttemptDetails(clientId, attempt));
        }
        return new BlHistory(bl.getId(), bl.getBlNumber(), history);
    }

    private AttemptDetails getAttemptDetails(UUID clientId, ValidationAttempt attempt) {
        List<FieldEvaluation> fields = new ArrayList<>();
        for (StoredFieldResult result : fieldResults.findAllByAttemptIdAndAttemptBlClientId(attempt.getId(), clientId)) {
            fields.add(new FieldEvaluation(result.getSection(), result.getName(), result.getExpectedValue(),
                    result.getFoundValue(), result.getResult()));
        }
        return new AttemptDetails(attempt.getId(), attempt.getCreatedAt(), attempt.getStatus(),
                attempt.getErrorReason(), fields);
    }

    @Transactional
    public ValidationAttempt saveAttempt(UUID clientId, UUID blId, ValidationResult validation) {
        if (clientId == null || blId == null || validation == null) {
            throw new IllegalArgumentException("La empresa, el BL y el resultado son obligatorios");
        }
        ProcessedBl bl = bls.findByIdAndClientId(blId, clientId)
                .orElseThrow(() -> new IllegalArgumentException("El BL no está disponible"));
        ValidationAttempt attempt = attempts.save(
                new ValidationAttempt(UUID.randomUUID(), bl, Instant.now(), validation));
        for (FieldEvaluation field : validation.fields()) {
            fieldResults.save(new StoredFieldResult(UUID.randomUUID(), attempt, field));
        }
        return attempt;
    }
}
