package com.blvalidator.auth;

/**
 * Entrega a la persona el enlace para elegir su contraseña.
 * En producción es {@link SmtpPasswordResetNotifier}; en "dev" y "demo", {@link LoggingPasswordResetNotifier}.
 * Se llama después del commit y en otro hilo ({@link PasswordLinkSender}).
 */
public interface PasswordResetNotifier {
    void sendPasswordLink(String email, PasswordTokenPurpose purpose, String link);

    /** Avisa que alguien intentó registrar una empresa con este email, que ya tiene cuenta. No incluye enlaces. */
    void sendExistingAccountNotice(String email);
}
