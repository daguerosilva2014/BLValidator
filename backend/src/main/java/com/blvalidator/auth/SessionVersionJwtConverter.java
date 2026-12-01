package com.blvalidator.auth;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;

/**
 * Se ejecuta después de que Spring validó la firma y la expiración del JWT.
 * Comprueba contra la base que el usuario siga habilitado y que su versión de sesión coincida.
 */
@Component
public class SessionVersionJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {
    private final UserRepository users;

    public SessionVersionJwtConverter(UserRepository users) {
        this.users = users;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        User user = findUser(jwt.getSubject())
                .filter(User::isEnabled)
                .filter(candidate -> sessionVersion(jwt) == candidate.getSessionVersion())
                .orElseThrow(() -> new InvalidBearerTokenException("La sesión ya no es válida"));
        AuthenticatedUser principal = new AuthenticatedUser(user.getId(), user.getClient().getId(), user.getRole());
        return UsernamePasswordAuthenticationToken.authenticated(principal, jwt,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name())));
    }

    private Optional<User> findUser(String subject) {
        try {
            return users.findById(UUID.fromString(subject));
        } catch (IllegalArgumentException | NullPointerException exception) {
            return Optional.empty();
        }
    }

    private static int sessionVersion(Jwt jwt) {
        Object claim = jwt.getClaim(JwtService.SESSION_VERSION_CLAIM);
        return claim instanceof Number number ? number.intValue() : -1;
    }
}
