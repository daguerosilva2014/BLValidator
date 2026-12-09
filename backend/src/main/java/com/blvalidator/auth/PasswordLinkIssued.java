package com.blvalidator.auth;

/** Se emitió un enlace de contraseña. Se envía recién cuando la transacción que lo creó hace commit. */
record PasswordLinkIssued(String email, PasswordTokenPurpose purpose, String link) {
}
