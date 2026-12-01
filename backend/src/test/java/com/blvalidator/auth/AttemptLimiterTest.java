package com.blvalidator.auth;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;

import com.blvalidator.common.MutableClock;
import org.junit.jupiter.api.Test;

class AttemptLimiterTest {
    private static final Duration WINDOW = Duration.ofMinutes(15);
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T10:00:00Z"));
    private final AttemptLimiter limiter = new AttemptLimiter(clock);

    @Test
    void blocksAfterTheMaximumAndReleasesWhenTheWindowEnds() {
        for (int attempt = 0; attempt < 5; attempt++) {
            limiter.checkAllowed("login:a", 5);
            limiter.recordAttempt("login:a", WINDOW);
        }
        assertThatThrownBy(() -> limiter.checkAllowed("login:a", 5)).isInstanceOf(TooManyAttemptsException.class);
        assertThatCode(() -> limiter.checkAllowed("login:b", 5)).doesNotThrowAnyException();

        clock.advance(WINDOW);
        assertThatCode(() -> limiter.checkAllowed("login:a", 5)).doesNotThrowAnyException();
    }

    @Test
    void resetClearsTheCounter() {
        for (int attempt = 0; attempt < 5; attempt++) {
            limiter.recordAttempt("login:a", WINDOW);
        }
        limiter.reset("login:a");
        assertThatCode(() -> limiter.checkAllowed("login:a", 5)).doesNotThrowAnyException();
    }
}
