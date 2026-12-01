package com.blvalidator.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Emite y consume los enlaces de un solo uso para invitación y recuperación de contraseña. */
@Service
public class PasswordTokenService {
    private static final Duration RESET_VALIDITY = Duration.ofMinutes(30);
    private static final Duration INVITATION_VALIDITY = Duration.ofHours(72);

    private final PasswordTokenRepository tokens;
    private final PasswordResetNotifier notifier;
    private final Clock clock;
    private final String frontendUrl;
    private final SecureRandom random = new SecureRandom();

    public PasswordTokenService(PasswordTokenRepository tokens, PasswordResetNotifier notifier, Clock clock,
                                @Value("${blvalidator.frontend-url}") String frontendUrl) {
        this.tokens = tokens;
        this.notifier = notifier;
        this.clock = clock;
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
    }

    /** Genera un enlace nuevo, invalida los anteriores del mismo tipo y se lo envía a la persona. */
    @Transactional
    public void issueAndSend(User user, PasswordTokenPurpose purpose) {
        Instant now = clock.instant();
        for (PasswordToken previous : tokens.findAllByUserIdAndPurposeAndUsedAtIsNull(user.getId(), purpose)) {
            previous.markUsed(now);
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Duration validity = purpose == PasswordTokenPurpose.INVITATION ? INVITATION_VALIDITY : RESET_VALIDITY;
        tokens.save(new PasswordToken(UUID.randomUUID(), user, purpose, hash(rawToken), now, now.plus(validity)));
        notifier.sendPasswordLink(user.getEmail(), purpose, frontendUrl + "/?token=" + rawToken);
    }

    /** Marca el enlace como usado y devuelve su usuario; falla si no existe, venció o ya se usó. */
    @Transactional
    public User consume(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalArgumentException("El enlace no es válido o venció");
        }
        Instant now = clock.instant();
        PasswordToken token = tokens.findByTokenHash(hash(rawToken.strip()))
                .filter(candidate -> candidate.isUsable(now))
                .orElseThrow(() -> new IllegalArgumentException("El enlace no es válido o venció"));
        token.markUsed(now);
        return token.getUser();
    }

    private static String hash(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 no está disponible", exception);
        }
    }
}
