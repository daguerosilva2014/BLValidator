package com.blvalidator.auth;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.common.AuditAction;
import com.blvalidator.common.AuditTrail;
import com.blvalidator.common.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {
    private final ClientRepository clients;
    private final UserRepository users;
    private final PasswordTokenService passwordTokens;
    private final Clock clock;
    private final AuditTrail audit;

    public UserService(ClientRepository clients, UserRepository users, PasswordTokenService passwordTokens,
                       Clock clock, AuditTrail audit) {
        this.clients = clients;
        this.users = users;
        this.passwordTokens = passwordTokens;
        this.clock = clock;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<User> list(UUID clientId) {
        List<User> result = new ArrayList<>(users.findAllByClientId(clientId));
        result.sort(Comparator.comparing(User::getEmail));
        return result;
    }

    /** Crea el usuario sin contraseña y le envía un enlace para elegirla: el ADMIN nunca la conoce. */
    @Transactional
    public User invite(UUID clientId, String email, Role role) {
        if (role == null) {
            throw new IllegalArgumentException("El rol es obligatorio");
        }
        String normalizedEmail = User.normalizeEmail(email);
        if (users.existsByEmail(normalizedEmail)) {
            throw new IllegalStateException("Ya existe una cuenta con ese email");
        }
        Client client = clients.findById(clientId)
                .orElseThrow(() -> new NotFoundException("La empresa no está disponible"));
        User user = users.save(new User(UUID.randomUUID(), client, normalizedEmail, role, null, clock.instant()));
        passwordTokens.issueAndSend(user, PasswordTokenPurpose.INVITATION);
        audit.record(clientId, AuditAction.USER_INVITED, user.getId(),
                "Invitó a " + user.getEmail() + " como " + user.getRole());
        return user;
    }

    /** Deshabilitar invalida de inmediato todas las sesiones del usuario. */
    @Transactional
    public User setEnabled(UUID clientId, UUID actingUserId, UUID userId, boolean enabled) {
        User user = users.findByIdAndClientId(userId, clientId)
                .orElseThrow(() -> new NotFoundException("El usuario no está disponible"));
        if (!enabled && user.getId().equals(actingUserId)) {
            throw new IllegalArgumentException("No podés deshabilitar tu propio usuario");
        }
        user.setEnabled(enabled);
        audit.record(clientId, enabled ? AuditAction.USER_ENABLED : AuditAction.USER_DISABLED, user.getId(),
                (enabled ? "Habilitó a " : "Deshabilitó a ") + user.getEmail());
        return user;
    }
}
