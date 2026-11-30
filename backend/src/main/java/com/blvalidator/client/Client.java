package com.blvalidator.client;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "clients")
public class Client {

    @Id
    private UUID id;

    @Column(nullable = false, length = 255)
    private String name;

    protected Client() {
    }

    public Client(UUID id, String name) {
        if (id == null) {
            throw new IllegalArgumentException("El identificador de la empresa es obligatorio");
        }
        if (name == null || name.isBlank() || name.length() > 255) {
            throw new IllegalArgumentException("El nombre de la empresa debe tener entre 1 y 255 caracteres");
        }
        this.id = id;
        this.name = name.strip();
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }
}
