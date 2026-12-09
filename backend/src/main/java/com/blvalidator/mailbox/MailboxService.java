package com.blvalidator.mailbox;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.common.AuditAction;
import com.blvalidator.common.AuditTrail;
import com.blvalidator.common.NotFoundException;
import com.blvalidator.mailbox.ImapConnector.ConnectionTestResult;
import com.blvalidator.mailbox.ImapConnector.MailboxAccessException;
import com.blvalidator.mailbox.SmtpMailSender.OutgoingMail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MailboxService {
    private final ClientRepository clients;
    private final MailboxRepository mailboxes;
    private final MailboxPasswordCipher cipher;
    private final ImapConnector connector;
    private final SmtpMailSender smtp;
    private final Clock clock;
    private final AuditTrail audit;

    public MailboxService(ClientRepository clients, MailboxRepository mailboxes, MailboxPasswordCipher cipher,
                          ImapConnector connector, SmtpMailSender smtp, Clock clock, AuditTrail audit) {
        this.clients = clients;
        this.mailboxes = mailboxes;
        this.cipher = cipher;
        this.connector = connector;
        this.smtp = smtp;
        this.clock = clock;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Mailbox> list(UUID clientId) {
        return mailboxes.findAllByClientIdOrderByNameAsc(requireClient(clientId));
    }

    @Transactional
    public Mailbox create(UUID clientId, Mailbox.Settings settings, String plainPassword) {
        Client client = clients.findById(requireClient(clientId))
                .orElseThrow(() -> new NotFoundException("La empresa no está disponible"));
        Mailbox mailbox = new Mailbox(UUID.randomUUID(), client, settings, cipher.encrypt(plainPassword),
                clock.instant());
        // Un duplicado lo rechaza el índice único: ApiExceptionHandler lo traduce a 409.
        Mailbox saved = mailboxes.saveAndFlush(mailbox);
        audit.record(clientId, AuditAction.MAILBOX_CREATED, saved.getId(), describe(saved));
        return saved;
    }

    /** Si {@code plainPassword} es nulo o vacío, se conserva la contraseña actual. */
    @Transactional
    public Mailbox update(UUID clientId, UUID mailboxId, Mailbox.Settings settings, String plainPassword) {
        Mailbox mailbox = find(clientId, mailboxId);
        String before = describe(mailbox);
        mailbox.update(settings);
        boolean passwordChanged = plainPassword != null && !plainPassword.isEmpty();
        if (passwordChanged) {
            mailbox.changePassword(cipher.encrypt(plainPassword));
        }
        // Cambiar servidor o usuario puede chocar con otra casilla: que el índice único falle acá.
        mailboxes.flush();
        // Se registra que la contraseña cambió, nunca su valor (ni cifrado).
        String after = describe(mailbox);
        String summary = before.equals(after) && passwordChanged
                ? after + ": se cambió la contraseña"
                : AuditTrail.change(before, after) + (passwordChanged ? "; se cambió la contraseña" : "");
        audit.record(clientId, AuditAction.MAILBOX_UPDATED, mailbox.getId(), summary);
        return mailbox;
    }

    @Transactional
    public void delete(UUID clientId, UUID mailboxId) {
        Mailbox mailbox = find(clientId, mailboxId);
        mailboxes.delete(mailbox);
        audit.record(clientId, AuditAction.MAILBOX_DELETED, mailbox.getId(), describe(mailbox));
    }

    private static String describe(Mailbox mailbox) {
        String smtpPart = mailbox.hasSmtp() ? "SMTP " + mailbox.getSmtpHost() + ":" + mailbox.getSmtpPort() : "sin SMTP";
        return "Casilla \"" + mailbox.getName() + "\" (" + mailbox.getUsername() + " en " + mailbox.getHost() + ":"
                + mailbox.getPort() + ", carpeta " + mailbox.getFolder() + ", " + smtpPart + ")";
    }

    /**
     * Sin transacción: la conexión puede tardar hasta el timeout y no debe retener una conexión a la base.
     */
    public ConnectionTestResult testConnection(UUID clientId, UUID mailboxId) {
        Mailbox mailbox = mailboxes.findByIdAndClientId(mailboxId, requireClient(clientId))
                .orElseThrow(() -> new NotFoundException("La casilla no está disponible"));
        String password;
        try {
            password = cipher.decrypt(mailbox.getPasswordEncrypted());
        } catch (IllegalStateException exception) {
            return new ConnectionTestResult(false,
                    "No se pudo descifrar la contraseña guardada: volvé a cargarla");
        }
        ConnectionTestResult imap = connector.testConnection(mailbox, password);
        if (!imap.success() || !mailbox.hasSmtp()) {
            return imap;
        }
        ConnectionTestResult sending = smtp.testConnection(mailbox, password);
        return sending.success() ? sending
                : new ConnectionTestResult(false, "La lectura funciona, pero el envío no: " + sending.message());
    }

    /**
     * Envía un correo desde la casilla. Sin transacción, como la prueba de conexión: la contraseña descifrada no
     * sale de este paquete.
     *
     * @throws NotFoundException si la casilla ya no existe.
     * @throws MailboxAccessException si no se pudo enviar; el mensaje es apto para la persona.
     */
    public void send(UUID clientId, UUID mailboxId, OutgoingMail mail) {
        Mailbox mailbox = mailboxes.findByIdAndClientId(mailboxId, requireClient(clientId))
                .orElseThrow(() -> new NotFoundException("La casilla no está disponible"));
        String password;
        try {
            password = cipher.decrypt(mailbox.getPasswordEncrypted());
        } catch (IllegalStateException exception) {
            throw new MailboxAccessException("No se pudo descifrar la contraseña guardada: volvé a cargarla");
        }
        smtp.send(mailbox, password, mail);
    }

    @Transactional
    public void recordCheck(UUID mailboxId, String error) {
        mailboxes.findById(mailboxId).ifPresent(mailbox -> mailbox.recordCheck(clock.instant(), error));
    }

    private Mailbox find(UUID clientId, UUID mailboxId) {
        if (mailboxId == null) {
            throw new IllegalArgumentException("La casilla es obligatoria");
        }
        return mailboxes.findByIdAndClientId(mailboxId, requireClient(clientId))
                .orElseThrow(() -> new NotFoundException("La casilla no está disponible"));
    }

    private static UUID requireClient(UUID clientId) {
        if (clientId == null) {
            throw new IllegalArgumentException("La empresa es obligatoria");
        }
        return clientId;
    }
}
