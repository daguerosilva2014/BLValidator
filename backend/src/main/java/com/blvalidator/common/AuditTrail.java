package com.blvalidator.common;

import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Punto por el que cualquier servicio deja constancia de una acción. Publica un {@link AuditableAction} que el
 * paquete {@code audit} guarda en la misma transacción. Vive en {@code common} para que nadie dependa de
 * {@code audit}: así no se forman ciclos entre paquetes.
 */
@Component
public class AuditTrail {
    private final ApplicationEventPublisher events;

    public AuditTrail(ApplicationEventPublisher events) {
        this.events = events;
    }

    /** El actor es quien inició sesión; sin sesión (tareas automáticas), el sistema. */
    public void record(UUID clientId, AuditAction action, UUID targetId, String summary) {
        events.publishEvent(new AuditableAction(clientId, action, targetId, summary, null));
    }

    /** Para acciones sin sesión pero con una persona identificada: el alta de la empresa o elegir contraseña. */
    public void recordAs(UUID actorUserId, UUID clientId, AuditAction action, UUID targetId, String summary) {
        events.publishEvent(new AuditableAction(clientId, action, targetId, summary, actorUserId));
    }

    /** "antes → después", o una sola vez con "(sin cambios)" si no cambió nada: evita resúmenes que repiten todo. */
    public static String change(String before, String after) {
        return before.equals(after) ? after + " (sin cambios)" : before + " → " + after;
    }

    /** {@code actorUserId} nulo: se toma de la sesión, o es el sistema. Nunca debe incluir secretos. */
    public record AuditableAction(UUID clientId, AuditAction action, UUID targetId, String summary,
                                  UUID actorUserId) {
    }
}
