package com.blvalidator.mailbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import com.blvalidator.client.Client;
import org.junit.jupiter.api.Test;

class MailboxTest {
    private final Client client = new Client(UUID.randomUUID(), "Empresa");

    @Test
    void usesTheImapsPortAndInboxByDefaultAndNormalizesTheHost() {
        Mailbox mailbox = mailbox(new Mailbox.Settings(" BL ", " IMAP.Empresa.com ", null, " bl@empresa.com ", " "));

        assertThat(mailbox.getName()).isEqualTo("BL");
        assertThat(mailbox.getHost()).isEqualTo("imap.empresa.com");
        assertThat(mailbox.getPort()).isEqualTo(993);
        assertThat(mailbox.getUsername()).isEqualTo("bl@empresa.com");
        assertThat(mailbox.getFolder()).isEqualTo("INBOX");
    }

    @Test
    void rejectsInvalidSettings() {
        assertThatThrownBy(() -> mailbox(new Mailbox.Settings("BL", "imap.x.com", 0, "u", null)))
                .hasMessage("El puerto debe estar entre 1 y 65535");
        assertThatThrownBy(() -> mailbox(new Mailbox.Settings("BL", "imaps://imap.x.com", null, "u", null)))
                .hasMessageContaining("sin protocolo ni puerto");
        assertThatThrownBy(() -> mailbox(new Mailbox.Settings("BL", "imap.x.com", null, " ", null)))
                .hasMessageContaining("El usuario");
        assertThatThrownBy(() -> new Mailbox(UUID.randomUUID(), client,
                new Mailbox.Settings("BL", "imap.x.com", null, "u", null), " ", Instant.now()))
                .hasMessage("La contraseña cifrada es obligatoria");
    }

    private Mailbox mailbox(Mailbox.Settings settings) {
        return new Mailbox(UUID.randomUUID(), client, settings, "cifrada", Instant.parse("2026-12-03T12:00:00Z"));
    }
}
