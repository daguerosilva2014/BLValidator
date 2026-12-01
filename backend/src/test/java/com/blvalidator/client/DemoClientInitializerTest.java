package com.blvalidator.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class DemoClientInitializerTest {
    @Autowired private ClientRepository clients;

    @Test
    void createsTheDemoClientWhenItDoesNotExist() {
        UUID demoId = UUID.randomUUID();

        new DemoClientInitializer(clients, new CurrentClient(demoId)).run(null);

        assertThat(clients.findById(demoId)).get()
                .extracting(Client::getName).isEqualTo(DemoClientInitializer.DEMO_CLIENT_NAME);
    }

    @Test
    void leavesAnExistingDemoClientUntouched() {
        UUID demoId = UUID.randomUUID();
        clients.save(new Client(demoId, "Nombre elegido"));

        new DemoClientInitializer(clients, new CurrentClient(demoId)).run(null);

        assertThat(clients.findById(demoId)).get()
                .extracting(Client::getName).isEqualTo("Nombre elegido");
    }
}
