package com.blvalidator.auth;

/** Alguien intentó registrar una empresa con un email que ya tiene cuenta. Se avisa al dueño después del commit. */
record RegistrationWithExistingEmail(String email) {
}
