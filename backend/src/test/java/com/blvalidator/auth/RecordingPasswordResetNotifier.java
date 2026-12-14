package com.blvalidator.auth;

import java.util.ArrayList;
import java.util.List;

import org.springframework.context.annotation.Primary;
import org.springframework.mail.MailSendException;
import org.springframework.stereotype.Component;

/** Reemplaza al notificador real en los tests y guarda los enlaces para poder usarlos. */
@Component
@Primary
public class RecordingPasswordResetNotifier implements PasswordResetNotifier {
    public record SentLink(String email, PasswordTokenPurpose purpose, String link) {
        public String token() {
            return link.substring(link.indexOf("token=") + "token=".length());
        }
    }

    private final List<SentLink> sent = new ArrayList<>();
    private final List<String> existingAccountNotices = new ArrayList<>();
    private boolean failNext;

    @Override
    public synchronized void sendPasswordLink(String email, PasswordTokenPurpose purpose, String link) {
        sent.add(new SentLink(email, purpose, link));
        if (failNext) {
            failNext = false;
            throw new MailSendException("Servidor SMTP caído");
        }
    }

    @Override
    public synchronized void sendExistingAccountNotice(String email) {
        existingAccountNotices.add(email);
    }

    public synchronized boolean noticedExistingAccount(String email) {
        return existingAccountNotices.contains(email);
    }

    public synchronized List<SentLink> sentTo(String email) {
        return sent.stream().filter(link -> link.email().equals(email)).toList();
    }

    /** Simula que el servidor de correo rechaza el próximo envío. */
    public synchronized void failNextSend() {
        failNext = true;
    }
}
