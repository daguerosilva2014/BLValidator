package com.blvalidator.client;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Único punto que decide a qué empresa pertenece la solicitud actual.
 * Mientras no haya autenticación devuelve la empresa demo configurada;
 * al implementar el login se reemplaza por la empresa del usuario autenticado.
 */
@Component
public class CurrentClient {
    private final UUID clientId;

    public CurrentClient(@Value("${blvalidator.demo-client-id}") UUID clientId) {
        this.clientId = clientId;
    }

    public UUID id() {
        return clientId;
    }
}
