package com.blvalidator.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * Cuenta intentos por clave (por ejemplo, "login:email|ip") dentro de una ventana fija de tiempo.
 * Vive en memoria: se reinicia con la aplicación y no se comparte entre varias instancias.
 */
@Component
public class AttemptLimiter {
    private static final int CLEANUP_THRESHOLD = 1_000;

    private record Window(Instant start, Duration length, int count) {
        boolean isExpired(Instant now) {
            return !now.isBefore(start.plus(length));
        }
    }

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;

    public AttemptLimiter(Clock clock) {
        this.clock = clock;
    }

    public void checkAllowed(String key, int maxAttempts) {
        Window window = windows.get(key);
        if (window != null && !window.isExpired(clock.instant()) && window.count() >= maxAttempts) {
            throw new TooManyAttemptsException();
        }
    }

    public void recordAttempt(String key, Duration windowLength) {
        Instant now = clock.instant();
        windows.compute(key, (ignored, window) -> window == null || window.isExpired(now)
                ? new Window(now, windowLength, 1)
                : new Window(window.start(), window.length(), window.count() + 1));
        if (windows.size() > CLEANUP_THRESHOLD) {
            windows.values().removeIf(window -> window.isExpired(now));
        }
    }

    public void reset(String key) {
        windows.remove(key);
    }
}
