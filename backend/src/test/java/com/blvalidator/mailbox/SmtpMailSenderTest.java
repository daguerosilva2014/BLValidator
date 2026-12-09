package com.blvalidator.mailbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import com.blvalidator.client.Client;
import com.blvalidator.mailbox.ImapConnector.MailboxAccessException;
import com.blvalidator.mailbox.SmtpMailSender.OutgoingMail;
import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/** Envío real por SMTPS (TLS) a GreenMail. */
class SmtpMailSenderTest {
    private static final String ADDRESS = "bl@empresa.com";
    private static final String PASSWORD = "clave-de-la-casilla";

    @RegisterExtension
    static final GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.SMTPS)
            .withConfiguration(GreenMailConfiguration.aConfig().withUser(ADDRESS, PASSWORD));

    private final SmtpMailSender sender = new SmtpMailSender(true, true);

    @Test
    void sendsFromTheMailboxAddressAsAReplyToTheOriginalMail() throws Exception {
        sender.send(mailbox("localhost"), PASSWORD, new OutgoingMail("agencia@ejemplo.com", "Re: BL ABC123",
                "Encontramos diferencias en el consignee.", "<original-123@agencia.com>", "<notice-1@blvalidator>"));

        MimeMessage received = greenMail.getReceivedMessages()[0];
        assertThat(received.getFrom()[0].toString()).isEqualTo(ADDRESS);
        assertThat(received.getAllRecipients()[0].toString()).isEqualTo("agencia@ejemplo.com");
        assertThat(received.getSubject()).isEqualTo("Re: BL ABC123");
        assertThat(received.getHeader("In-Reply-To")[0]).isEqualTo("<original-123@agencia.com>");
        assertThat(received.getHeader("References")[0]).isEqualTo("<original-123@agencia.com>");
        assertThat(received.getMessageID()).isEqualTo("<notice-1@blvalidator>");
        assertThat((String) received.getContent()).contains("diferencias en el consignee");
    }

    @Test
    void ignoresAnInReplyToThatCouldInjectHeaders() throws Exception {
        sender.send(mailbox("localhost"), PASSWORD, new OutgoingMail("agencia@ejemplo.com", "Aviso", "Texto",
                "<a@b>\r\nBcc: espia@ejemplo.com", "<notice-2@blvalidator>"));

        MimeMessage received = greenMail.getReceivedMessages()[0];
        assertThat(received.getHeader("In-Reply-To")).isNull();
        assertThat(received.getAllRecipients()).hasSize(1);
    }

    @Test
    void explainsFailuresWithoutServerDetails() {
        OutgoingMail mail = new OutgoingMail("agencia@ejemplo.com", "Aviso", "Texto", null, "<notice-3@blvalidator>");

        assertThatThrownBy(() -> sender.send(mailbox("localhost"), "contraseña-equivocada", mail))
                .isInstanceOf(MailboxAccessException.class)
                .hasMessage("El servidor SMTP rechazó el usuario o la contraseña");
        assertThatThrownBy(() -> new SmtpMailSender(false, true).send(mailbox("localhost"), PASSWORD, mail))
                .hasMessage("El servidor SMTP apunta a una dirección interna y no está permitido");
        assertThat(new SmtpMailSender(true, true).testConnection(mailbox("localhost"), PASSWORD).success()).isTrue();
    }

    private static Mailbox mailbox(String smtpHost) {
        return new Mailbox(UUID.randomUUID(), new Client(UUID.randomUUID(), "Empresa"),
                new Mailbox.Settings("BL", "imap.empresa.com", null, ADDRESS, null, smtpHost,
                        greenMail.getSmtps().getPort()),
                "cifrada", Instant.now());
    }
}
