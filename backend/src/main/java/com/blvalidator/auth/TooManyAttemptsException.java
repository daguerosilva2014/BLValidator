package com.blvalidator.auth;

public class TooManyAttemptsException extends RuntimeException {
    public TooManyAttemptsException() {
        super("Demasiados intentos. Esperá unos minutos y volvé a intentar.");
    }
}
