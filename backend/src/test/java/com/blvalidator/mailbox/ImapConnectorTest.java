package com.blvalidator.mailbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import java.time.Instant;
import java.util.UUID;

import com.blvalidator.client.Client;
import com.blvalidator.mailbox.ImapConnector.ConnectionTestResult;
import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

class ImapConnectorTest {
    static final String USER = "bl@empresa.com";
    static final String PASSWORD = "clave-imap";

    @RegisterExtension
    static final GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.IMAPS)
            .withConfiguration(GreenMailConfiguration.aConfig().withUser(USER, PASSWORD));

    private final ImapConnector connector = new ImapConnector(true, true);
    private final Client client = new Client(UUID.randomUUID(), "Empresa");

    @Test
    void connectsAndOpensTheFolder() {
        ConnectionTestResult result = connector.testConnection(mailbox("localhost", imapsPort(), "INBOX"), PASSWORD);

        assertThat(result.success()).isTrue();
    }

    @Test
    void reportsWrongCredentialsWithoutEchoingThePassword() {
        ConnectionTestResult result = connector.testConnection(mailbox("localhost", imapsPort(), "INBOX"),
                "contraseña-equivocada");

        assertThat(result.success()).isFalse();
        assertThat(result.message()).isEqualTo("El servidor rechazó el usuario o la contraseña")
                .doesNotContain("contraseña-equivocada");
    }

    @Test
    void reportsAMissingFolder() {
        ConnectionTestResult result = connector.testConnection(mailbox("localhost", imapsPort(), "NoExiste"),
                PASSWORD);

        assertThat(result.message()).isEqualTo("La carpeta \"NoExiste\" no existe en la casilla");
    }

    @Test
    void reportsAnUnreachableServer() {
        // Nada escucha en el puerto 1: la conexión se rechaza enseguida.
        ConnectionTestResult result = connector.testConnection(mailbox("localhost", 1, "INBOX"), PASSWORD);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).isEqualTo("No se pudo conectar al servidor: revisá el host y el puerto");
    }

    @Test
    void refusesInternalAddressesUnlessExplicitlyAllowed() {
        ImapConnector strict = new ImapConnector(false, true);

        for (String host : new String[] {"localhost", "127.0.0.1", "10.0.0.1", "192.168.1.10", "169.254.169.254"}) {
            assertThat(strict.testConnection(mailbox(host, 993, "INBOX"), PASSWORD).message())
                    .as(host).isEqualTo("El servidor apunta a una dirección interna y no está permitido");
        }
    }

    @Test
    void classifiesAddresses() throws Exception {
        assertThat(ImapConnector.isInternal(InetAddress.getByName("172.16.0.5"))).isTrue();
        assertThat(ImapConnector.isInternal(InetAddress.getByName("fd00::1"))).isTrue();
        assertThat(ImapConnector.isInternal(InetAddress.getByName("::1"))).isTrue();
        assertThat(ImapConnector.isInternal(InetAddress.getByName("8.8.8.8"))).isFalse();
        assertThat(ImapConnector.isInternal(InetAddress.getByName("2001:4860:4860::8888"))).isFalse();
    }

    private Mailbox mailbox(String host, int port, String folder) {
        return new Mailbox(UUID.randomUUID(), client, new Mailbox.Settings("BL", host, port, USER, folder),
                "cifrada", Instant.now());
    }

    private static int imapsPort() {
        return greenMail.getImaps().getPort();
    }
}
