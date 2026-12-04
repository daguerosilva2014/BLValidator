package com.blvalidator.mailbox;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.common.NotFoundException;
import com.blvalidator.mailbox.ImapConnector.ConnectionTestResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MailboxService {
    private final ClientRepository clients;
    private final MailboxRepository mailboxes;
    private final MailboxPasswordCipher cipher;
    private final ImapConnector connector;
    private final Clock clock;

    public MailboxService(ClientRepository clients, MailboxRepository mailboxes, MailboxPasswordCipher cipher,
                          ImapConnector connector, Clock clock) {
        this.clients = clients;
        this.mailboxes = mailboxes;
        this.cipher = cipher;
        this.connector = connector;
        this.clock = clock;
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
        return mailboxes.saveAndFlush(mailbox);
    }

    /** Si {@code plainPassword} es nulo o vacío, se conserva la contraseña actual. */
    @Transactional
    public Mailbox update(UUID clientId, UUID mailboxId, Mailbox.Settings settings, String plainPassword) {
        Mailbox mailbox = find(clientId, mailboxId);
        mailbox.update(settings);
        if (plainPassword != null && !plainPassword.isEmpty()) {
            mailbox.changePassword(cipher.encrypt(plainPassword));
        }
        // Cambiar servidor o usuario puede chocar con otra casilla: que el índice único falle acá.
        mailboxes.flush();
        return mailbox;
    }

    @Transactional
    public void delete(UUID clientId, UUID mailboxId) {
        mailboxes.delete(find(clientId, mailboxId));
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
        return connector.testConnection(mailbox, password);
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
