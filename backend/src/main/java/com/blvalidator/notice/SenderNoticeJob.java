package com.blvalidator.notice;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Envía los avisos pendientes. {@code fixedDelay}: un ciclo lento nunca se superpone con el siguiente. */
@Component
@ConditionalOnProperty(name = "blvalidator.notice.sending-enabled", havingValue = "true", matchIfMissing = true)
public class SenderNoticeJob {
    private final SenderNoticeService notices;

    public SenderNoticeJob(SenderNoticeService notices) {
        this.notices = notices;
    }

    @Scheduled(fixedDelayString = "${blvalidator.notice.send-interval:PT1M}",
            initialDelayString = "${blvalidator.notice.send-initial-delay:PT20S}")
    public void send() {
        notices.sendDue();
    }
}
