package com.blvalidator.history;

import java.time.Instant;
import java.util.UUID;

/** Datos mínimos del último intento de un BL, para tareas que recorren todas las empresas. */
public record LatestAttempt(UUID blId, UUID clientId, Instant createdAt) {
}
