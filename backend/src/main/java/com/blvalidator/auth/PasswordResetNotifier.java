package com.blvalidator.auth;

/**
 * Entrega a la persona el enlace para elegir su contraseña.
 * Hoy solo existe la implementación de desarrollo; el envío por correo llegará con SMTP (E6).
 */
public interface PasswordResetNotifier {
    void sendPasswordLink(String email, PasswordTokenPurpose purpose, String link);
}
