package com.blvalidator.mailbox;

import java.util.HexFormat;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.encrypt.Encryptors;
import org.springframework.security.crypto.encrypt.TextEncryptor;
import org.springframework.stereotype.Component;

/**
 * Cifra y descifra las contraseñas de las casillas. A diferencia de las contraseñas de usuario (hash de una
 * sola vía), estas tienen que poder recuperarse para conectarse al servidor IMAP.
 *
 * <p>{@code Encryptors.delux} usa AES-256-GCM: deriva la clave con PBKDF2 a partir de una contraseña y una sal
 * externas, genera un IV aleatorio en cada cifrado (el mismo texto da resultados distintos) y GCM detecta si
 * alguien alteró el dato guardado.
 */
@Component
public class MailboxPasswordCipher {
    private static final int MIN_PASSWORD_LENGTH = 32;
    private static final int MIN_SALT_HEX_LENGTH = 16;

    private final TextEncryptor encryptor;

    public MailboxPasswordCipher(@Value("${blvalidator.mailbox.encryption.password}") String password,
                                 @Value("${blvalidator.mailbox.encryption.salt}") String salt) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException("MAILBOX_ENCRYPTION_PASSWORD debe tener al menos 32 caracteres");
        }
        if (salt == null || salt.length() < MIN_SALT_HEX_LENGTH || salt.length() % 2 != 0 || !isHex(salt)) {
            throw new IllegalStateException(
                    "MAILBOX_ENCRYPTION_SALT debe ser hexadecimal de al menos 16 caracteres (openssl rand -hex 16)");
        }
        this.encryptor = Encryptors.delux(password, salt);
    }

    public String encrypt(String plainPassword) {
        if (plainPassword == null || plainPassword.isEmpty()) {
            throw new IllegalArgumentException("La contraseña de la casilla es obligatoria");
        }
        return encryptor.encrypt(plainPassword);
    }

    /**
     * @throws IllegalStateException si el dato fue alterado o se cifró con otra clave (por ejemplo, porque
     *                               cambiaron las variables MAILBOX_ENCRYPTION_*).
     */
    public String decrypt(String encryptedPassword) {
        try {
            return encryptor.decrypt(encryptedPassword);
        } catch (RuntimeException exception) {
            // No se propaga el detalle criptográfico: no le sirve a quien usa la API.
            throw new IllegalStateException("No se pudo descifrar la contraseña de la casilla");
        }
    }

    private static boolean isHex(String value) {
        try {
            HexFormat.of().parseHex(value);
            return true;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }
}
