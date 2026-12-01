package com.blvalidator.auth;

/** Mismo mensaje para email inexistente, contraseña incorrecta o usuario deshabilitado. */
public class InvalidCredentialsException extends RuntimeException {
    public InvalidCredentialsException() {
        super("El email o la contraseña son incorrectos");
    }
}
