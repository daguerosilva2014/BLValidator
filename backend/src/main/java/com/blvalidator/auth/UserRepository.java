package com.blvalidator.auth;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

public interface UserRepository extends Repository<User, UUID> {
    User save(User user);

    Optional<User> findById(UUID id);

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByClientIdAndPasswordHashIsNotNull(UUID clientId);

    Optional<User> findByIdAndClientId(UUID id, UUID clientId);

    List<User> findAllByClientId(UUID clientId);
}
