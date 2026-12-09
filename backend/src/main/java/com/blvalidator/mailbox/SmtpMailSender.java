package com.blvalidator.mailbox;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Date;
import java.util.Properties;
import java.util.regex.Pattern;

import javax.net.ssl.SSLException;

import com.blvalidator.mailbox.ImapConnector.ConnectionTestResult;
import com.blvalidator.mailbox.ImapConnector.MailboxAccessException;
import com.blvalidator.mailbox.ImapConnector.PrivateHostException;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Envía correo desde una casilla por SMTPS (TLS desde el inicio), con las mismas credenciales que IMAP. Igual que
 * {@link ImapConnector}: protección contra SSRF, timeouts y mensajes de error sin datos del servidor.
 */
@Component
public class SmtpMailSender {
    private static final Logger log = LoggerFactory.getLogger(SmtpMailSender.class);
    private static final String TIMEOUT_MILLIS = "10000";
    // Un Message-ID válido entre <>: el valor viene de un correo de un tercero y no debe inyectar encabezados.
    private static final Pattern MESSAGE_ID = Pattern.compile("<[^<>\\s]+>");

    private final boolean allowPrivateHosts;
    private final boolean trustAllCertificates;

    public SmtpMailSender(@Value("${blvalidator.mailbox.allow-private-hosts:false}") boolean allowPrivateHosts,
                          @Value("${blvalidator.mailbox.trust-all-certificates:false}") boolean trustAllCertificates) {
        this.allowPrivateHosts = allowPrivateHosts;
        this.trustAllCertificates = trustAllCertificates;
    }

    public ConnectionTestResult testConnection(Mailbox mailbox, String plainPassword) {
        try (Transport transport = connect(mailbox, plainPassword)) {
            return ConnectionTestResult.ok();
        } catch (MailboxAccessException exception) {
            return ConnectionTestResult.failed(exception.getMessage());
        } catch (MessagingException exception) {
            return ConnectionTestResult.failed("No se pudo cerrar la conexión con el servidor SMTP");
        }
    }

    /**
     * @throws MailboxAccessException si no se pudo enviar; el mensaje es apto para la persona.
     */
    public void send(Mailbox mailbox, String plainPassword, OutgoingMail mail) {
        try (Transport transport = connect(mailbox, plainPassword)) {
            MimeMessage message = build(mailbox, mail);
            transport.sendMessage(message, message.getAllRecipients());
        } catch (MessagingException exception) {
            log.warn("Falló el envío desde la casilla {}: {}", mailbox.getId(), exception.getClass().getSimpleName());
            throw new MailboxAccessException(describe(exception));
        }
    }

    private Transport connect(Mailbox mailbox, String plainPassword) {
        if (!mailbox.hasSmtp()) {
            throw new MailboxAccessException("La casilla no tiene SMTP configurado");
        }
        try {
            ImapConnector.checkHostIsPublic(mailbox.getSmtpHost(), allowPrivateHosts);
        } catch (UnknownHostException exception) {
            throw new MailboxAccessException("No se encontró el servidor SMTP: revisá el nombre del host");
        } catch (PrivateHostException exception) {
            throw new MailboxAccessException("El servidor SMTP apunta a una dirección interna y no está permitido");
        }
        try {
            Transport transport = Session.getInstance(sessionProperties()).getTransport("smtps");
            transport.connect(mailbox.getSmtpHost(), mailbox.getSmtpPort(), mailbox.getUsername(), plainPassword);
            return transport;
        } catch (MessagingException exception) {
            log.warn("Falló la conexión SMTP de la casilla {}: {}", mailbox.getId(),
                    exception.getClass().getSimpleName());
            throw new MailboxAccessException(describe(exception));
        }
    }

    private static MimeMessage build(Mailbox mailbox, OutgoingMail mail)
            throws MessagingException {
        Session session = Session.getInstance(new Properties());
        MimeMessage message = new MimeMessage(session) {
            // Un Message-ID fijo por aviso: si un reintento lo reenvía, el cliente de correo puede reconocerlo.
            @Override
            protected void updateMessageID() throws MessagingException {
                setHeader("Message-ID", mail.messageId());
            }
        };
        message.setFrom(new InternetAddress(mailbox.getUsername(), true));
        message.setRecipients(MimeMessage.RecipientType.TO, InternetAddress.parse(mail.to(), true));
        message.setSubject(mail.subject(), "UTF-8");
        message.setText(mail.body(), "UTF-8");
        message.setSentDate(new Date());
        if (mail.inReplyTo() != null && MESSAGE_ID.matcher(mail.inReplyTo()).matches()) {
            // Así el remitente ve el aviso en el mismo hilo que el correo con el BL.
            message.setHeader("In-Reply-To", mail.inReplyTo());
            message.setHeader("References", mail.inReplyTo());
        }
        message.saveChanges();
        return message;
    }

    private Properties sessionProperties() {
        Properties properties = new Properties();
        properties.put("mail.smtps.auth", "true");
        properties.put("mail.smtps.connectiontimeout", TIMEOUT_MILLIS);
        properties.put("mail.smtps.timeout", TIMEOUT_MILLIS);
        properties.put("mail.smtps.writetimeout", TIMEOUT_MILLIS);
        if (trustAllCertificates) {
            // Solo para tests: GreenMail usa un certificado autofirmado.
            properties.put("mail.smtps.ssl.trust", "*");
            properties.put("mail.smtps.ssl.checkserveridentity", "false");
        } else {
            properties.put("mail.smtps.ssl.checkserveridentity", "true");
        }
        return properties;
    }

    private static String describe(MessagingException exception) {
        if (exception instanceof AuthenticationFailedException) {
            return "El servidor SMTP rechazó el usuario o la contraseña";
        }
        if (exception instanceof SendFailedException) {
            return "El servidor SMTP rechazó la dirección del destinatario";
        }
        Throwable cause = ImapConnector.rootCause(exception);
        if (cause instanceof SSLException) {
            return "No se pudo establecer una conexión segura: el servidor debe aceptar SMTPS (TLS), "
                    + "normalmente en el puerto 465";
        }
        if (cause instanceof UnknownHostException || cause instanceof ConnectException
                || cause instanceof SocketTimeoutException) {
            return "No se pudo conectar al servidor SMTP: revisá el host y el puerto";
        }
        return "No se pudo enviar el correo";
    }

    /** {@code inReplyTo} es el Message-ID del correo original, o nulo si no tenía. */
    public record OutgoingMail(String to, String subject, String body, String inReplyTo, String messageId) {
    }
}
