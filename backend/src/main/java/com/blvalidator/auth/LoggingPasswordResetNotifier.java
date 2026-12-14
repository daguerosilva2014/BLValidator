package com.blvalidator.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Solo para desarrollo y para la demo: escribe el enlace en el log. El enlace permite elegir una contraseña,
 * por eso fuera de los perfiles "dev" y "demo" no existe y se usa {@link SmtpPasswordResetNotifier}.
 */
@Component
@Profile({"dev", "demo"})
public class LoggingPasswordResetNotifier implements PasswordResetNotifier {
    private static final Logger log = LoggerFactory.getLogger(LoggingPasswordResetNotifier.class);

    @Override
    public void sendPasswordLink(String email, PasswordTokenPurpose purpose, String link) {
        String action = switch (purpose) {
            case INVITATION -> "Invitación";
            case REGISTRATION -> "Alta de empresa";
            case RESET -> "Recuperación de contraseña";
        };
        log.info("[SOLO DESARROLLO/DEMO] {} para {}: {}", action, email, link);
    }

    @Override
    public void sendExistingAccountNotice(String email) {
        log.info("[SOLO DESARROLLO/DEMO] Intento de registro con un email que ya tiene cuenta: {}", email);
    }
}
