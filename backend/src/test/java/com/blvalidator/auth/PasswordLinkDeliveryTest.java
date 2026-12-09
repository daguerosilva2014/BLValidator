package com.blvalidator.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.support.TransactionTemplate;

/** El enlace sale después del commit, y un fallo del correo no deshace la operación ni filtra el enlace. */
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class PasswordLinkDeliveryTest {
    @Autowired private TestAccounts accounts;
    @Autowired private PasswordTokenService passwordTokens;
    @Autowired private UserService users;
    @Autowired private UserRepository userRepository;
    @Autowired private RecordingPasswordResetNotifier notifier;
    @Autowired private TransactionTemplate transaction;

    @Test
    void noLinkIsSentWhenTheTransactionRollsBack() {
        User user = accounts.newCompany(Role.USER).user();

        transaction.executeWithoutResult(status -> {
            passwordTokens.issueAndSend(user, PasswordTokenPurpose.RESET);
            status.setRollbackOnly();
        });

        assertThat(notifier.sentTo(user.getEmail())).isEmpty();
    }

    @Test
    void aMailFailureKeepsTheInvitationAndNeverLogsTheLink(CapturedOutput output) {
        TestAccounts.Account admin = accounts.newCompany(Role.ADMIN);
        String email = TestAccounts.randomEmail();
        notifier.failNextSend();

        users.invite(admin.client().getId(), email, Role.USER);

        assertThat(userRepository.findByEmail(email)).isPresent();
        String token = notifier.sentTo(email).getLast().token();
        assertThat(output).contains("No se pudo enviar el enlace de INVITATION").doesNotContain(token);
    }
}
