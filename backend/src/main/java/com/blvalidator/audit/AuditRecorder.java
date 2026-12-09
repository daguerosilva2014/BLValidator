package com.blvalidator.audit;

import java.time.Clock;
import java.util.UUID;

import com.blvalidator.auth.AuthenticatedUser;
import com.blvalidator.auth.CurrentUser;
import com.blvalidator.auth.User;
import com.blvalidator.auth.UserRepository;
import com.blvalidator.common.AuditTrail.AuditableAction;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Guarda cada {@link AuditableAction} en la misma transacción que la acción. Es un {@code @EventListener} común
 * (sincrónico), no {@code AFTER_COMMIT}: si la acción se revierte, el registro también, y si el registro falla,
 * la acción falla. Así no puede quedar un cambio sin auditar.
 */
@Component
class AuditRecorder {
    private final AuditEventRepository events;
    private final UserRepository users;
    private final CurrentUser currentUser;
    private final Clock clock;

    AuditRecorder(AuditEventRepository events, UserRepository users, CurrentUser currentUser, Clock clock) {
        this.events = events;
        this.users = users;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    // MANDATORY: si alguien publica fuera de una transacción, falla en vez de guardar el registro por separado.
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    void record(AuditableAction action) {
        UUID actorId = action.actorUserId() != null
                ? action.actorUserId()
                : currentUser.find().map(AuthenticatedUser::userId).orElse(null);
        String actorEmail = actorId == null ? null : users.findById(actorId).map(User::getEmail)
                .orElseThrow(() -> new IllegalStateException("El autor de la acción no existe"));
        events.save(new AuditEvent(action.clientId(), clock.instant(), action.action(), action.targetId(), actorId,
                actorEmail, action.summary()));
    }
}
