package com.blvalidator;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
// Activa las tareas @Scheduled, como el borrado diario de PDF vencidos.
@EnableScheduling
public class BlValidatorApplication {

    public static void main(String[] args) {
        SpringApplication.run(BlValidatorApplication.class, args);
    }
}
