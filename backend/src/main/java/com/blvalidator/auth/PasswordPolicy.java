package com.blvalidator.auth;

import java.nio.charset.StandardCharsets;

final class PasswordPolicy {
    private static final int MIN_LENGTH = 8;
    // BCrypt ignora lo que supera los 72 bytes: se rechaza para que no haya contraseñas "truncadas" en silencio.
    private static final int MAX_BYTES = 72;

    private PasswordPolicy() {
    }

    static void validate(String password) {
        if (password == null || password.length() < MIN_LENGTH) {
            throw new IllegalArgumentException("La contraseña debe tener al menos 8 caracteres");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new IllegalArgumentException("La contraseña es demasiado larga");
        }
    }
}
