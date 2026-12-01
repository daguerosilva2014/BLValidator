package com.blvalidator.client;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("dev")
public class DemoClientInitializer implements ApplicationRunner {
    static final String DEMO_CLIENT_NAME = "Empresa demo";

    private final ClientRepository clients;
    private final CurrentClient currentClient;

    public DemoClientInitializer(ClientRepository clients, CurrentClient currentClient) {
        this.clients = clients;
        this.currentClient = currentClient;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!clients.existsById(currentClient.id())) {
            clients.save(new Client(currentClient.id(), DEMO_CLIENT_NAME));
        }
    }
}
