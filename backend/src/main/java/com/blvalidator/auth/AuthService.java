package com.blvalidator.auth;

import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.blvalidator.common.AuditAction;
import com.blvalidator.common.AuditTrail;
import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.common.NotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    private static final int MAX_LOGIN_FAILURES = 5;
    private static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);
    private static final int MAX_REGISTRATIONS = 5;
    private static final Duration REGISTRATION_WINDOW = Duration.ofHours(1);
    private static final int MAX_RECOVERY_REQUESTS = 3;
    private static final Duration RECOVERY_WINDOW = Duration.ofMinutes(15);

    private final ClientRepository clients;
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwt;
    private final PasswordTokenService passwordTokens;
    private final AttemptLimiter limiter;
    private final Clock clock;
    private final AuditTrail audit;
    // Se compara contra este hash cuando el email no existe, para que la respuesta tarde lo mismo
    // y no permita averiguar qué emails tienen cuenta.
    private final String dummyPasswordHash;

    public AuthService(ClientRepository clients, UserRepository users, PasswordEncoder passwordEncoder,
                       JwtService jwt, PasswordTokenService passwordTokens, AttemptLimiter limiter, Clock clock,
                       AuditTrail audit) {
        this.clients = clients;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwt = jwt;
        this.passwordTokens = passwordTokens;
        this.limiter = limiter;
        this.clock = clock;
        this.audit = audit;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /** Crea la empresa y su primer ADMIN, y deja la sesión iniciada. */
    @Transactional
    public AuthSession register(String companyName, String email, String password, String clientIp) {
        String key = "register:" + clientIp;
        limiter.checkAllowed(key, MAX_REGISTRATIONS);
        limiter.recordAttempt(key, REGISTRATION_WINDOW);

        String normalizedEmail = User.normalizeEmail(email);
        PasswordPolicy.validate(password);
        if (users.existsByEmail(normalizedEmail)) {
            throw new IllegalStateException("Ya existe una cuenta con ese email");
        }
        Client client = clients.save(new Client(UUID.randomUUID(), companyName));
        User admin = users.save(new User(UUID.randomUUID(), client, normalizedEmail, Role.ADMIN,
                passwordEncoder.encode(password), clock.instant()));
        // Sin sesión todavía: el actor es el ADMIN recién creado.
        audit.recordAs(admin.getId(), client.getId(), AuditAction.COMPANY_REGISTERED, client.getId(),
                "Empresa \"" + client.getName() + "\" registrada con el ADMIN " + admin.getEmail());
        return new AuthSession(jwt.issue(admin), AccountInfo.from(admin));
    }

    @Transactional(readOnly = true)
    public AuthSession login(String email, String password, String clientIp) {
        String normalizedEmail = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
        String key = "login:" + normalizedEmail + "|" + clientIp;
        limiter.checkAllowed(key, MAX_LOGIN_FAILURES);

        Optional<User> user = users.findByEmail(normalizedEmail);
        String hash = user.filter(User::hasPassword).map(User::getPasswordHash).orElse(dummyPasswordHash);
        boolean passwordMatches = password != null && passwordEncoder.matches(password, hash);
        if (user.isEmpty() || !user.get().hasPassword() || !user.get().isEnabled() || !passwordMatches) {
            limiter.recordAttempt(key, LOGIN_WINDOW);
            throw new InvalidCredentialsException();
        }
        limiter.reset(key);
        return new AuthSession(jwt.issue(user.get()), AccountInfo.from(user.get()));
    }

    @Transactional(readOnly = true)
    public AccountInfo me(UUID userId) {
        return AccountInfo.from(findUser(userId));
    }

    /** Invalida todos los tokens del usuario, incluido el que hizo la solicitud. */
    @Transactional
    public void logoutEverywhere(UUID userId) {
        User user = findUser(userId);
        user.invalidateSessions();
        audit.record(user.getClient().getId(), AuditAction.SESSIONS_REVOKED, user.getId(),
                "Cerró las sesiones de " + user.getEmail() + " en todos los dispositivos");
    }

    /** Responde igual exista o no la cuenta; solo envía el enlace si existe y está habilitada. */
    @Transactional
    public void requestPasswordReset(String email, String clientIp) {
        String normalizedEmail = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
        String key = "recovery:" + normalizedEmail + "|" + clientIp;
        limiter.checkAllowed(key, MAX_RECOVERY_REQUESTS);
        limiter.recordAttempt(key, RECOVERY_WINDOW);
        users.findByEmail(normalizedEmail)
                .filter(User::isEnabled)
                .ifPresent(user -> passwordTokens.issueAndSend(user, PasswordTokenPurpose.RESET));
    }

    /** Sirve para recuperar la contraseña y para aceptar una invitación. */
    @Transactional
    public void resetPassword(String token, String newPassword) {
        PasswordPolicy.validate(newPassword);
        User user = passwordTokens.consume(token);
        user.changePassword(passwordEncoder.encode(newPassword));
        // Sin sesión: el actor es quien usó el enlace. Nunca se registra la contraseña ni el token.
        audit.recordAs(user.getId(), user.getClient().getId(), AuditAction.PASSWORD_CHANGED, user.getId(),
                user.getEmail() + " eligió una contraseña nueva con un enlace");
    }

    private User findUser(UUID userId) {
        return users.findById(userId).orElseThrow(() -> new NotFoundException("El usuario no está disponible"));
    }
}
