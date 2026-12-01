package com.blvalidator.auth;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

/** Reemplaza al notificador real en los tests y guarda los enlaces para poder usarlos. */
@Component
public class RecordingPasswordResetNotifier implements PasswordResetNotifier {
    public record SentLink(String email, PasswordTokenPurpose purpose, String link) {
        public String token() {
            return link.substring(link.indexOf("token=") + "token=".length());
        }
    }

    private final List<SentLink> sent = new ArrayList<>();

    @Override
    public synchronized void sendPasswordLink(String email, PasswordTokenPurpose purpose, String link) {
        sent.add(new SentLink(email, purpose, link));
    }

    public synchronized List<SentLink> sentTo(String email) {
        return sent.stream().filter(link -> link.email().equals(email)).toList();
    }
}
