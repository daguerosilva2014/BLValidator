package com.blvalidator.auth;

import java.util.UUID;


/** Identidad de quien hace la solicitud, obtenida del JWT y confirmada contra la base. */
public record AuthenticatedUser(UUID userId, UUID clientId, Role role) {
}
