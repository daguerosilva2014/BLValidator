package com.blvalidator.auth;

import java.time.Duration;

public enum PasswordTokenPurpose {
    /** Recuperación de una contraseña olvidada. */
    RESET(Duration.ofMinutes(30)),
    /** Primera contraseña de un usuario invitado por un ADMIN. */
    INVITATION(Duration.ofHours(72));

    private final Duration validity;

    PasswordTokenPurpose(Duration validity) {
        this.validity = validity;
    }

    /** Cuánto dura el enlace desde que se emite. */
    public Duration validity() {
        return validity;
    }
}
