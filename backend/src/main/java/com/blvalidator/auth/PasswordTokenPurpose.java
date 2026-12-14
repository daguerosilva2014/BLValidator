package com.blvalidator.auth;

import java.time.Duration;

public enum PasswordTokenPurpose {
    /** Recuperación de una contraseña olvidada. */
    RESET(Duration.ofMinutes(30)),
    /** Primera contraseña de un usuario invitado por un ADMIN. */
    INVITATION(Duration.ofHours(72)),
    /** Primera contraseña del ADMIN que registró la empresa: usar el enlace demuestra que el email es suyo. */
    REGISTRATION(Duration.ofHours(24));

    private final Duration validity;

    PasswordTokenPurpose(Duration validity) {
        this.validity = validity;
    }

    /** Cuánto dura el enlace desde que se emite. */
    public Duration validity() {
        return validity;
    }
}
