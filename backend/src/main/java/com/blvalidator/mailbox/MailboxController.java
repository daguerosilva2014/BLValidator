package com.blvalidator.mailbox;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.blvalidator.auth.CurrentUser;
import com.blvalidator.mailbox.ImapConnector.ConnectionTestResult;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Configuración de casillas: solo para ADMIN, porque incluye credenciales de la empresa. */
@RestController
@RequestMapping("/api/v1/mailboxes")
@PreAuthorize("hasRole('ADMIN')")
public class MailboxController {
    private final MailboxService mailboxes;
    private final CurrentUser currentUser;

    public MailboxController(MailboxService mailboxes, CurrentUser currentUser) {
        this.mailboxes = mailboxes;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<MailboxResponse> list() {
        return mailboxes.list(currentUser.clientId()).stream().map(MailboxResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MailboxResponse create(@RequestBody MailboxRequest request) {
        return MailboxResponse.from(mailboxes.create(currentUser.clientId(), request.settings(), request.password()));
    }

    @PutMapping("/{mailboxId}")
    public MailboxResponse update(@PathVariable UUID mailboxId, @RequestBody MailboxRequest request) {
        return MailboxResponse.from(mailboxes.update(currentUser.clientId(), mailboxId, request.settings(),
                request.password()));
    }

    @DeleteMapping("/{mailboxId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID mailboxId) {
        mailboxes.delete(currentUser.clientId(), mailboxId);
    }

    @PostMapping("/{mailboxId}/connection-test")
    public ConnectionTestResult testConnection(@PathVariable UUID mailboxId) {
        return mailboxes.testConnection(currentUser.clientId(), mailboxId);
    }

    /** {@code password} es obligatoria al crear; al editar, si viene nula o vacía se conserva la actual. */
    public record MailboxRequest(String name, String host, Integer port, String username,
                                 @Nullable String password, String folder, @Nullable String smtpHost,
                                 @Nullable Integer smtpPort) {
        Mailbox.Settings settings() {
            return new Mailbox.Settings(name, host, port, username, folder, smtpHost, smtpPort);
        }
    }

    /** No incluye la contraseña, ni siquiera cifrada. {@code lastError} es nulo si el último sondeo salió bien. */
    public record MailboxResponse(UUID id, String name, String host, int port, String username, String folder,
                                  Instant connectedAt, @Nullable Instant lastCheckedAt, @Nullable String lastError,
                                  @Nullable String smtpHost, @Nullable Integer smtpPort) {
        static MailboxResponse from(Mailbox mailbox) {
            return new MailboxResponse(mailbox.getId(), mailbox.getName(), mailbox.getHost(), mailbox.getPort(),
                    mailbox.getUsername(), mailbox.getFolder(), mailbox.getConnectedAt(), mailbox.getLastCheckedAt(),
                    mailbox.getLastError(), mailbox.getSmtpHost(), mailbox.getSmtpPort());
        }
    }
}
