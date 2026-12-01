package com.blvalidator.auth;

public enum PasswordTokenPurpose {
    /** Recuperación de una contraseña olvidada. */
    RESET,
    /** Primera contraseña de un usuario invitado por un ADMIN. */
    INVITATION
}
