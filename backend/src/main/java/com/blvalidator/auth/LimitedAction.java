package com.blvalidator.auth;

import java.time.Duration;

/**
 * Acciones públicas con límite de intentos. Cada una es un balde de fichas (token bucket): cada intento gasta una
 * ficha y las fichas se recargan de a poco, por ejemplo una cada 3 minutos para el login (5 en 15 minutos).
 */
public enum LimitedAction {
    LOGIN("login", 5, Duration.ofMinutes(15)),
    REGISTRATION("register", 5, Duration.ofHours(1)),
    PASSWORD_RECOVERY("recovery", 3, Duration.ofMinutes(15));

    private final String prefix;
    private final int maxAttempts;
    private final Duration refillPeriod;

    LimitedAction(String prefix, int maxAttempts, Duration refillPeriod) {
        this.prefix = prefix;
        this.maxAttempts = maxAttempts;
        this.refillPeriod = refillPeriod;
    }

    String prefix() {
        return prefix;
    }

    int maxAttempts() {
        return maxAttempts;
    }

    Duration refillPeriod() {
        return refillPeriod;
    }
}
