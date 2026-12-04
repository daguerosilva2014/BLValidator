package com.blvalidator.mailbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class MailboxPasswordCipherTest {
    private static final String PASSWORD = "clave-de-pruebas-para-casillas-0123456789";
    private static final String SALT = "0123456789abcdef0123456789abcdef";

    private final MailboxPasswordCipher cipher = new MailboxPasswordCipher(PASSWORD, SALT);

    @Test
    void encryptsReversiblyWithoutLeavingThePlainText() {
        String encrypted = cipher.encrypt("contraseña-de-la-casilla");

        assertThat(encrypted).doesNotContain("contraseña-de-la-casilla");
        assertThat(cipher.decrypt(encrypted)).isEqualTo("contraseña-de-la-casilla");
    }

    @Test
    void producesADifferentCipherTextEachTimeBecauseOfTheRandomIv() {
        assertThat(cipher.encrypt("misma")).isNotEqualTo(cipher.encrypt("misma"));
    }

    @Test
    void rejectsTamperedDataAndDataEncryptedWithAnotherKey() {
        String encrypted = cipher.encrypt("secreta");
        // Cambia el último dígito hexadecimal: GCM detecta la alteración.
        char last = encrypted.charAt(encrypted.length() - 1);
        String tampered = encrypted.substring(0, encrypted.length() - 1) + (last == '0' ? '1' : '0');
        MailboxPasswordCipher otherKey = new MailboxPasswordCipher(PASSWORD.replace('0', 'x'), SALT);

        assertThatThrownBy(() -> cipher.decrypt(tampered)).isInstanceOf(IllegalStateException.class)
                .hasMessage("No se pudo descifrar la contraseña de la casilla");
        assertThatThrownBy(() -> otherKey.decrypt(encrypted)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void refusesToStartWithAWeakOrMalformedConfiguration() {
        assertThatThrownBy(() -> new MailboxPasswordCipher("corta", SALT))
                .hasMessageContaining("MAILBOX_ENCRYPTION_PASSWORD");
        assertThatThrownBy(() -> new MailboxPasswordCipher(PASSWORD, "no-es-hex-no-es-hex"))
                .hasMessageContaining("MAILBOX_ENCRYPTION_SALT");
        assertThatThrownBy(() -> new MailboxPasswordCipher(PASSWORD, "abc"))
                .hasMessageContaining("MAILBOX_ENCRYPTION_SALT");
    }
}
