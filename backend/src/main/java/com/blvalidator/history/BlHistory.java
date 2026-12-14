package com.blvalidator.history;

import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * {@code documentAvailable} es falso cuando el PDF ya se borró por retención o nunca se guardó.
 * {@code documentRetentionDays} es cuántos días se guarda el PDF, para que la interfaz no repita la configuración.
 * {@code receivedFrom} es el remitente si el BL llegó por correo.
 */
public record BlHistory(UUID blId, @Nullable String blNumber, List<AttemptDetails> attempts, boolean documentAvailable,
                        long documentRetentionDays, BlSource source, @Nullable String receivedFrom) {
    public BlHistory {
        attempts = List.copyOf(attempts);
    }
}
