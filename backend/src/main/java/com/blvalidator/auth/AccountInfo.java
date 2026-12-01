package com.blvalidator.auth;

import java.util.UUID;


/** Datos de la cuenta que el frontend necesita para mostrar la sesión. Nunca incluye el hash. */
public record AccountInfo(UUID userId, String email, Role role, UUID clientId, String clientName) {
    static AccountInfo from(User user) {
        return new AccountInfo(user.getId(), user.getEmail(), user.getRole(),
                user.getClient().getId(), user.getClient().getName());
    }
}
