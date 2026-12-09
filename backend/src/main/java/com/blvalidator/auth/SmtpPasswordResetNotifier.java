package com.blvalidator.auth;

import java.time.Duration;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/** Envía el enlace por correo con el SMTP del sistema. Sin servidor ni remitente configurados, no arranca. */
@Component
@Profile("!dev & !demo")
public class SmtpPasswordResetNotifier implements PasswordResetNotifier {
    private final JavaMailSender mailSender;
    private final String from;

    public SmtpPasswordResetNotifier(JavaMailSender mailSender,
                                     @Value("${spring.mail.host:}") String host,
                                     @Value("${blvalidator.mail.from:}") String from) {
        if (host.isBlank()) {
            throw new IllegalStateException("Falta configurar el servidor SMTP (SMTP_HOST)");
        }
        try {
            new InternetAddress(from, true);
        } catch (AddressException exception) {
            throw new IllegalStateException("El remitente de los correos (MAIL_FROM) no es una dirección válida");
        }
        this.mailSender = mailSender;
        this.from = from;
    }

    @Override
    public void sendPasswordLink(String email, PasswordTokenPurpose purpose, String link) {
        String validity = describe(purpose.validity());
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        if (purpose == PasswordTokenPurpose.INVITATION) {
            message.setSubject("Te invitaron a BL Validator");
            message.setText("""
                    Te crearon una cuenta en BL Validator. Para activarla, elegí tu contraseña en este enlace:

                    %s

                    El enlace sirve una sola vez y vence en %s. Si no esperabas esta invitación, ignorá este correo.
                    """.formatted(link, validity));
        } else {
            message.setSubject("Recuperá tu contraseña de BL Validator");
            message.setText("""
                    Pediste cambiar tu contraseña de BL Validator. Elegí una nueva en este enlace:

                    %s

                    El enlace sirve una sola vez y vence en %s. Si no lo pediste, ignorá este correo: tu contraseña sigue igual.
                    """.formatted(link, validity));
        }
        mailSender.send(message);
    }

    private static String describe(Duration validity) {
        return validity.toMinutes() % 60 == 0 ? validity.toHours() + " horas" : validity.toMinutes() + " minutos";
    }
}
