package com.blvalidator.history;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.blvalidator.auth.User;
import com.blvalidator.auth.UserRepository;
import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.common.NotFoundException;
import com.blvalidator.common.PageResponse;
import com.blvalidator.validation.FieldEvaluation;
import com.blvalidator.validation.ValidationResult;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BlHistoryService {
    private final ClientRepository clients;
    private final ProcessedBlRepository bls;
    private final ValidationAttemptRepository attempts;
    private final StoredFieldResultRepository fieldResults;
    private final BlDocumentRepository documents;
    private final UserRepository users;
    private final Duration documentRetention;

    public BlHistoryService(ClientRepository clients, ProcessedBlRepository bls,
                            ValidationAttemptRepository attempts, StoredFieldResultRepository fieldResults,
                            BlDocumentRepository documents, UserRepository users,
                            @Value("${blvalidator.documents.retention:7d}") Duration documentRetention) {
        this.clients = clients;
        this.bls = bls;
        this.attempts = attempts;
        this.fieldResults = fieldResults;
        this.documents = documents;
        this.users = users;
        this.documentRetention = documentRetention;
    }

    @Transactional
    public ProcessedBl createBl(UUID clientId, String blNumber) {
        if (clientId == null) {
            throw new IllegalArgumentException("La empresa es obligatoria");
        }
        Client client = clients.findById(clientId)
                .orElseThrow(() -> new NotFoundException("La empresa no está disponible"));
        return bls.save(new ProcessedBl(UUID.randomUUID(), client, blNumber));
    }

    @Transactional(readOnly = true)
    public BlHistory getHistory(UUID clientId, UUID blId) {
        if (clientId == null || blId == null) {
            throw new IllegalArgumentException("La empresa y el BL son obligatorios");
        }
        ProcessedBl bl = bls.findByIdAndClientId(blId, clientId)
                .orElseThrow(() -> new NotFoundException("El BL no está disponible"));

        List<AttemptDetails> history = new ArrayList<>();
        for (ValidationAttempt attempt : attempts.findAllByBlIdAndBlClientIdOrderByCreatedAtAsc(blId, clientId)) {
            history.add(getAttemptDetails(clientId, attempt));
        }
        return new BlHistory(bl.getId(), bl.getBlNumber(), history,
                documents.existsByBlIdAndBlClientId(blId, clientId), documentRetention.toDays(), bl.getSource(),
                bl.getReceivedFrom());
    }

    static final int MAX_PAGE_SIZE = 100;

    @Transactional(readOnly = true)
    public PageResponse<BlSummary> listSummaries(UUID clientId, BlSummaryFilter filter, int page, int size) {
        if (clientId == null || filter == null) {
            throw new IllegalArgumentException("La empresa y los filtros son obligatorios");
        }
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("La página debe ser 0 o mayor y el tamaño, de 1 a " + MAX_PAGE_SIZE);
        }
        Page<ValidationAttempt> latest = attempts.findLatestPerBl(clientId, filter.status(), filter.source(),
                filter.blNumberPattern(), filter.from(), filter.to(), PageRequest.of(page, size));
        List<BlSummary> summaries = latest.map(attempt -> new BlSummary(attempt.getBl().getId(),
                attempt.getBl().getBlNumber(), attempt.getCreatedAt(), attempt.getStatus(),
                attempt.getErrorReason(), attempt.getBl().getSource())).getContent();
        return new PageResponse<>(summaries, page, size, latest.getTotalElements(), latest.getTotalPages());
    }

    private AttemptDetails getAttemptDetails(UUID clientId, ValidationAttempt attempt) {
        List<FieldEvaluation> fields = new ArrayList<>();
        for (StoredFieldResult result : fieldResults.findAllByAttemptIdAndAttemptBlClientId(attempt.getId(), clientId)) {
            fields.add(new FieldEvaluation(result.getSection(), result.getName(), result.getExpectedValue(),
                    result.getFoundValue(), result.getResult()));
        }
        String author = attempt.getCreatedBy() == null ? null : attempt.getCreatedBy().getEmail();
        return new AttemptDetails(attempt.getId(), attempt.getCreatedAt(), attempt.getStatus(),
                attempt.getErrorReason(), fields, author, attempt.isApprovedManually());
    }

    @Transactional
    public ValidationAttempt saveAttempt(UUID clientId, UUID blId, ValidationResult validation) {
        return saveAttempt(clientId, blId, null, validation);
    }

    /** {@code userId} es quien subió o reprocesó el documento; es nulo si el BL llegó por correo. */
    @Transactional
    public ValidationAttempt saveAttempt(UUID clientId, UUID blId, UUID userId, ValidationResult validation) {
        if (clientId == null || blId == null || validation == null) {
            throw new IllegalArgumentException("La empresa, el BL y el resultado son obligatorios");
        }
        ProcessedBl bl = findBl(clientId, blId);
        User author = userId == null ? null : findUser(clientId, userId);
        ValidationAttempt attempt = attempts.save(
                new ValidationAttempt(UUID.randomUUID(), bl, Instant.now(), validation, author, false));
        for (FieldEvaluation field : validation.fields()) {
            fieldResults.save(new StoredFieldResult(UUID.randomUUID(), attempt, field));
        }
        return attempt;
    }

    /** Agrega un intento VALIDATED sin campos que registra quién aprobó el BL y cuándo. */
    @Transactional
    public ValidationAttempt saveManualApproval(UUID clientId, UUID blId, UUID userId) {
        if (clientId == null || blId == null || userId == null) {
            throw new IllegalArgumentException("La empresa, el BL y el usuario son obligatorios");
        }
        ValidationResult approved = new ValidationResult(ValidationResult.Status.VALIDATED, List.of(), null);
        return attempts.save(new ValidationAttempt(UUID.randomUUID(), findBl(clientId, blId), Instant.now(),
                approved, findUser(clientId, userId), true));
    }

    private ProcessedBl findBl(UUID clientId, UUID blId) {
        return bls.findByIdAndClientId(blId, clientId)
                .orElseThrow(() -> new NotFoundException("El BL no está disponible"));
    }

    private User findUser(UUID clientId, UUID userId) {
        return users.findByIdAndClientId(userId, clientId)
                .orElseThrow(() -> new NotFoundException("El usuario no está disponible"));
    }
}
