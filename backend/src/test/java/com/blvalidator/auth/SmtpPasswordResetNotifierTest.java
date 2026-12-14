package com.blvalidator.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/** Envía de verdad por SMTP a GreenMail. La exigencia de STARTTLS se configura en application.yml. */
class SmtpPasswordResetNotifierTest {
    private static final String FROM = "BL Validator <no-reply@ejemplo.com>";
    private static final String FRONTEND_URL = "https://blvalidator.ejemplo.com";
    private static final String LINK = "https://blvalidator.ejemplo.com/?token=abc123";

    @RegisterExtension
    static final GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.SMTP);

    @Test
    void sendsTheInvitationLinkWithItsValidity() throws Exception {
        notifier().sendPasswordLink("persona@ejemplo.com", PasswordTokenPurpose.INVITATION, LINK);

        MimeMessage message = greenMail.getReceivedMessages()[0];
        assertThat(message.getAllRecipients()[0].toString()).isEqualTo("persona@ejemplo.com");
        assertThat(message.getFrom()[0].toString()).isEqualTo(FROM);
        assertThat(message.getSubject()).isEqualTo("Te invitaron a BL Validator");
        assertThat((String) message.getContent()).contains(LINK).contains("vence en 72 horas");
    }

    @Test
    void sendsTheRecoveryLinkWithItsValidity() throws Exception {
        notifier().sendPasswordLink("persona@ejemplo.com", PasswordTokenPurpose.RESET, LINK);

        MimeMessage message = greenMail.getReceivedMessages()[0];
        assertThat(message.getSubject()).isEqualTo("Recuperá tu contraseña de BL Validator");
        assertThat((String) message.getContent()).contains(LINK).contains("vence en 30 minutos");
    }

    @Test
    void sendsTheRegistrationLinkWithItsValidity() throws Exception {
        notifier().sendPasswordLink("persona@ejemplo.com", PasswordTokenPurpose.REGISTRATION, LINK);

        MimeMessage message = greenMail.getReceivedMessages()[0];
        assertThat(message.getSubject()).isEqualTo("Confirmá el alta de tu empresa en BL Validator");
        assertThat((String) message.getContent()).contains(LINK).contains("vence en 24 horas");
    }

    @Test
    void sendsTheExistingAccountNoticeWithoutAnyToken() throws Exception {
        notifier().sendExistingAccountNotice("persona@ejemplo.com");

        MimeMessage message = greenMail.getReceivedMessages()[0];
        assertThat(message.getSubject()).isEqualTo("Ya tenés una cuenta en BL Validator");
        assertThat((String) message.getContent()).contains(FRONTEND_URL).doesNotContain("token=");
    }

    @Test
    void doesNotStartWithoutServerOrValidSender() {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();

        assertThatThrownBy(() -> new SmtpPasswordResetNotifier(sender, " ", FROM, FRONTEND_URL))
                .hasMessageContaining("SMTP_HOST");
        assertThatThrownBy(() -> new SmtpPasswordResetNotifier(sender, "smtp.ejemplo.com", "", FRONTEND_URL))
                .hasMessageContaining("MAIL_FROM");
        assertThatThrownBy(() -> new SmtpPasswordResetNotifier(sender, "smtp.ejemplo.com", "no es un email", FRONTEND_URL))
                .hasMessageContaining("MAIL_FROM");
    }

    private static SmtpPasswordResetNotifier notifier() {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("localhost");
        sender.setPort(greenMail.getSmtp().getPort());
        return new SmtpPasswordResetNotifier(sender, "localhost", FROM, FRONTEND_URL);
    }
}
