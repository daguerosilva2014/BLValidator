package com.blvalidator;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
// Activa las tareas @Scheduled, como el borrado diario de PDF vencidos.
@EnableScheduling
// Activa los métodos @Async, como el envío de enlaces de contraseña.
@EnableAsync
public class BlValidatorApplication {

    public static void main(String[] args) {
        SpringApplication.run(BlValidatorApplication.class, args);
    }
}
