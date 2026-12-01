package com.blvalidator.common;

// Extiende IllegalArgumentException porque sigue siendo un argumento inválido para el servicio;
// la API la distingue para responder 404 sin revelar si el recurso pertenece a otra empresa.
public class NotFoundException extends IllegalArgumentException {
    public NotFoundException(String message) {
        super(message);
    }
}
