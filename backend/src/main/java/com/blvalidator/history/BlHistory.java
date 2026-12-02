package com.blvalidator.history;

import java.util.List;
import java.util.UUID;

/** {@code documentAvailable} es falso cuando el PDF ya se borró por retención o nunca se guardó. */
public record BlHistory(UUID blId, String blNumber, List<AttemptDetails> attempts, boolean documentAvailable) {
    public BlHistory {
        attempts = List.copyOf(attempts);
    }
}
