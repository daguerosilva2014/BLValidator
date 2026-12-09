package com.blvalidator.notice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** Estados y reintentos del aviso, sin base de datos. */
class SenderNoticeTest {
    private static final Instant NOW = Instant.parse("2026-12-04T12:00:00Z");

    @Test
    void retriesWithGrowingDelaysAndFailsAfterTheThirdAttempt() {
        SenderNotice notice = notice();
        assertThat(notice.isDue(NOW)).isTrue();

        notice.recordFailure(NOW, "SMTP caído", false);
        assertThat(notice.getStatus()).isEqualTo(SenderNotice.Status.PENDING);
        assertThat(notice.getNextAttemptAt()).isEqualTo(NOW.plus(Duration.ofMinutes(1)));
        assertThat(notice.isDue(NOW)).isFalse();

        notice.recordFailure(NOW, "SMTP caído", false);
        assertThat(notice.getNextAttemptAt()).isEqualTo(NOW.plus(Duration.ofMinutes(5)));

        notice.recordFailure(NOW, "SMTP caído", false);
        assertThat(notice.getStatus()).isEqualTo(SenderNotice.Status.FAILED);
        assertThat(notice.getSendAttempts()).isEqualTo(3);
        assertThat(notice.getNextAttemptAt()).isNull();
        assertThat(notice.getLastError()).isEqualTo("SMTP caído");
    }

    @Test
    void aPermanentFailureDoesNotRetry() {
        SenderNotice notice = notice();

        notice.recordFailure(NOW, "La casilla se eliminó", true);

        assertThat(notice.getStatus()).isEqualTo(SenderNotice.Status.FAILED);
        assertThat(notice.getSendAttempts()).isEqualTo(1);
    }

    @Test
    void onlyAFailedNoticeCanBeRequestedAgain() {
        SenderNotice notice = notice();
        assertThatThrownBy(() -> notice.requestAgain(UUID.randomUUID(), NOW))
                .hasMessage("Ya se pidió un aviso para este resultado");

        notice.recordFailure(NOW, "La casilla se eliminó", true);
        notice.requestAgain(UUID.randomUUID(), NOW.plusSeconds(60));

        assertThat(notice.getStatus()).isEqualTo(SenderNotice.Status.PENDING);
        assertThat(notice.getSendAttempts()).isZero();
        assertThat(notice.getLastError()).isNull();

        notice.markSent(NOW.plusSeconds(120));
        assertThatThrownBy(() -> notice.requestAgain(UUID.randomUUID(), NOW))
                .hasMessage("Ya se pidió un aviso para este resultado");
    }

    private static SenderNotice notice() {
        return new SenderNotice(UUID.randomUUID(), UUID.randomUUID(), NOW,
                new NoticeDraft(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                        SenderNotice.Kind.CORRECTION, "agencia@ejemplo.com", "Asunto", "Texto", null));
    }
}
