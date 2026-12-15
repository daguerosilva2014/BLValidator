package com.blvalidator.auth;

import java.time.Clock;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.blvalidator.common.AuditAction;
import com.blvalidator.common.AuditTrail;
import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.common.NotFoundException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    private final ClientRepository clients;
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwt;
    private final PasswordTokenService passwordTokens;
    private final AttemptLimiter limiter;
    private final Clock clock;
    private final AuditTrail audit;
    private final ApplicationEventPublisher events;
    // Se compara contra este hash cuando el email no existe, para que la respuesta tarde lo mismo
    // y no permita averiguar qué emails tienen cuenta.
    private final String dummyPasswordHash;

    public AuthService(ClientRepository clients, UserRepository users, PasswordEncoder passwordEncoder,
                       JwtService jwt, PasswordTokenService passwordTokens, AttemptLimiter limiter, Clock clock,
                       AuditTrail audit, ApplicationEventPublisher events) {
        this.clients = clients;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwt = jwt;
        this.passwordTokens = passwordTokens;
        this.limiter = limiter;
        this.clock = clock;
        this.audit = audit;
        this.events = events;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /**
     * Crea la empresa y su primer ADMIN sin contraseña, y le envía un enlace para elegirla: así se verifica que el
     * email es suyo. Si el email ya tiene cuenta, no crea nada y le avisa por correo a su dueño. La respuesta es la
     * misma en los dos casos, para no revelar qué emails están registrados.
     */
    @Transactional
    public void register(String companyName, String email, String clientIp) {
        limiter.consume(LimitedAction.REGISTRATION, clientIp);
        // Todo se valida antes de mirar si el email existe: un 400 solo para emails nuevos también los revelaría.
        String normalizedEmail = User.normalizeEmail(email);
        Client client = new Client(UUID.randomUUID(), companyName);

        if (users.existsByEmail(normalizedEmail)) {
            events.publishEvent(new RegistrationWithExistingEmail(normalizedEmail));
            return;
        }
        clients.save(client);
        User admin = users.save(new User(UUID.randomUUID(), client, normalizedEmail, Role.ADMIN, null,
                clock.instant()));
        // La auditoría del alta se escribe al activarla (resetPassword): una alta abandonada no deja registros
        // de solo agregado y la puede borrar AbandonedRegistrationCleanupJob.
        passwordTokens.issueAndSend(admin, PasswordTokenPurpose.REGISTRATION);
    }

    @Transactional(readOnly = true)
    public AuthSession login(String email, String password, String clientIp) {
        String normalizedEmail = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
        // Cada intento gasta una ficha; un login correcto las devuelve todas.
        String subject = normalizedEmail + "|" + clientIp;
        limiter.consume(LimitedAction.LOGIN, subject);

        Optional<User> user = users.findByEmail(normalizedEmail);
        String hash = user.filter(User::hasPassword).map(User::getPasswordHash).orElse(dummyPasswordHash);
        boolean passwordMatches = password != null && passwordEncoder.matches(password, hash);
        if (user.isEmpty() || !user.get().hasPassword() || !user.get().isEnabled() || !passwordMatches) {
            throw new InvalidCredentialsException();
        }
        limiter.reset(LimitedAction.LOGIN, subject);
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
        limiter.consume(LimitedAction.PASSWORD_RECOVERY, normalizedEmail + "|" + clientIp);
        users.findByEmail(normalizedEmail)
                .filter(User::isEnabled)
                .ifPresent(user -> passwordTokens.issueAndSend(user, PasswordTokenPurpose.RESET));
    }

    /** Sirve para recuperar la contraseña, para aceptar una invitación y para activar una empresa nueva. */
    @Transactional
    public void resetPassword(String token, String newPassword) {
        PasswordPolicy.validate(newPassword);
        User user = passwordTokens.consume(token);
        Client client = user.getClient();
        // Si nadie de la empresa tenía contraseña, esta es la activación del alta: recién ahora se audita.
        boolean activatesCompany = !users.existsByClientIdAndPasswordHashIsNotNull(client.getId());
        user.changePassword(passwordEncoder.encode(newPassword));
        // Sin sesión: el actor es quien usó el enlace. Nunca se registra la contraseña ni el token.
        if (activatesCompany) {
            audit.recordAs(user.getId(), client.getId(), AuditAction.COMPANY_REGISTERED, client.getId(),
                    "Empresa \"" + client.getName() + "\" registrada y activada por el ADMIN " + user.getEmail());
        }
        audit.recordAs(user.getId(), user.getClient().getId(), AuditAction.PASSWORD_CHANGED, user.getId(),
                user.getEmail() + " eligió una contraseña nueva con un enlace");
    }

    private User findUser(UUID userId) {
        return users.findById(userId).orElseThrow(() -> new NotFoundException("El usuario no está disponible"));
    }
}
