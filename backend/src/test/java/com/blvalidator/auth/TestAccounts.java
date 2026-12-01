package com.blvalidator.auth;

import java.time.Instant;
import java.util.UUID;

import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Crea empresas y usuarios para los tests y devuelve el header Authorization listo para usar. */
@Component
public class TestAccounts {
    public static final String PASSWORD = "contraseña-de-prueba";

    public record Account(Client client, User user, String bearer) {
    }

    private final ClientRepository clients;
    private final UserRepository users;
    private final JwtService jwt;
    private final String passwordHash;

    public TestAccounts(ClientRepository clients, UserRepository users, JwtService jwt, PasswordEncoder encoder) {
        this.clients = clients;
        this.users = users;
        this.jwt = jwt;
        this.passwordHash = encoder.encode(PASSWORD);
    }

    public Account newCompany(Role role) {
        Client client = clients.save(new Client(UUID.randomUUID(), "Empresa " + UUID.randomUUID()));
        return addUser(client, role);
    }

    public Account addUser(Client client, Role role) {
        User user = users.save(new User(UUID.randomUUID(), client, randomEmail(), role, passwordHash, Instant.now()));
        return new Account(client, user, bearer(user));
    }

    public String bearer(User user) {
        return "Bearer " + jwt.issue(user);
    }

    public static String randomEmail() {
        return "persona-" + UUID.randomUUID() + "@ejemplo.com";
    }
}
