package com.blvalidator.ingestion;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Revisa las casillas periódicamente. {@code fixedDelay} cuenta desde que termina un ciclo, así dos ciclos nunca
 * se superponen. Pensado para una sola instancia del backend: con varias, la clave única evita BL duplicados,
 * pero cada instancia llamaría a la IA por su cuenta.
 */
@Component
@ConditionalOnProperty(name = "blvalidator.mailbox.polling-enabled", havingValue = "true", matchIfMissing = true)
public class MailboxPollingJob {
    private final MailboxIngestionService ingestion;

    public MailboxPollingJob(MailboxIngestionService ingestion) {
        this.ingestion = ingestion;
    }

    @Scheduled(fixedDelayString = "${blvalidator.mailbox.poll-interval:PT2M}",
            initialDelayString = "${blvalidator.mailbox.poll-initial-delay:PT30S}")
    public void poll() {
        ingestion.pollAll();
    }
}
