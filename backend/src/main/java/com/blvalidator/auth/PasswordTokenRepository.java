package com.blvalidator.auth;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

public interface PasswordTokenRepository extends Repository<PasswordToken, UUID> {
    PasswordToken save(PasswordToken token);

    Optional<PasswordToken> findByTokenHash(String tokenHash);

    List<PasswordToken> findAllByUserIdAndPurposeAndUsedAtIsNull(UUID userId, PasswordTokenPurpose purpose);
}
