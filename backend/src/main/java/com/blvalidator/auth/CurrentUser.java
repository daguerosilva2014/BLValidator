package com.blvalidator.auth;

import java.util.Optional;
import java.util.UUID;

import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Único punto que decide a qué empresa y usuario pertenece la solicitud actual.
 * La empresa sale siempre de la sesión autenticada, nunca de un dato enviado por el navegador.
 */
@Component
public class CurrentUser {

    public AuthenticatedUser get() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthenticatedUser user)) {
            throw new AuthenticationCredentialsNotFoundException("No hay una sesión autenticada");
        }
        return user;
    }

    /** Vacío si no hay sesión: una tarea programada o un endpoint público. */
    public Optional<AuthenticatedUser> find() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser user
                ? Optional.of(user) : Optional.empty();
    }

    public UUID clientId() {
        return get().clientId();
    }

    public UUID userId() {
        return get().userId();
    }
}
