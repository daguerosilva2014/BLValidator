package com.blvalidator.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Entrega el enlace después del commit y en otro hilo. Así no se envía el enlace de una operación que se
 * revirtió, la base no queda esperando al servidor de correo y la recuperación responde en el mismo tiempo
 * exista o no la cuenta (si esperara al SMTP, el tiempo de respuesta revelaría qué emails están registrados).
 */
@Component
class PasswordLinkSender {
    private static final Logger log = LoggerFactory.getLogger(PasswordLinkSender.class);

    private final PasswordResetNotifier notifier;

    PasswordLinkSender(PasswordResetNotifier notifier) {
        this.notifier = notifier;
    }

    @Async
    @TransactionalEventListener
    void send(PasswordLinkIssued event) {
        try {
            notifier.sendPasswordLink(event.email(), event.purpose(), event.link());
        } catch (RuntimeException exception) {
            // No se reintenta: la persona puede pedir otro enlace. Nunca se registra el enlace.
            log.warn("No se pudo enviar el enlace de {} a {}: {}", event.purpose(), event.email(),
                    exception.getClass().getSimpleName());
        }
    }

    // Igual que el enlace: después del commit y en otro hilo, así el registro tarda lo mismo exista o no la cuenta.
    @Async
    @TransactionalEventListener
    void send(RegistrationWithExistingEmail event) {
        try {
            notifier.sendExistingAccountNotice(event.email());
        } catch (RuntimeException exception) {
            log.warn("No se pudo enviar el aviso de cuenta existente a {}: {}", event.email(),
                    exception.getClass().getSimpleName());
        }
    }
}
