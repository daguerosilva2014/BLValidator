package com.blvalidator.history;

import java.util.List;
import java.util.UUID;

public record BlHistory(UUID blId, String blNumber, List<AttemptDetails> attempts) {
    public BlHistory {
        attempts = List.copyOf(attempts);
    }
}
