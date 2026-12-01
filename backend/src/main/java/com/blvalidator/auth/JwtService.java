package com.blvalidator.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class JwtService {
    static final String SESSION_VERSION_CLAIM = "ver";

    private final JwtEncoder encoder;
    private final Clock clock;
    private final Duration expiration;

    public JwtService(JwtEncoder encoder, Clock clock,
                      @Value("${blvalidator.jwt.expiration:8h}") Duration expiration) {
        this.encoder = encoder;
        this.clock = clock;
        this.expiration = expiration;
    }

    /**
     * El token solo lleva el usuario y su versión de sesión. La empresa y el rol se leen de la base
     * en cada solicitud, así un cambio de rol o una baja se aplican sin esperar a que el token venza.
     */
    public String issue(User user) {
        Instant now = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(user.getId().toString())
                .issuedAt(now)
                .expiresAt(now.plus(expiration))
                .claim(SESSION_VERSION_CLAIM, user.getSessionVersion())
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
