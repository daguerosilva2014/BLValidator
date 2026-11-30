package com.blvalidator.template;

import java.util.UUID;

import com.blvalidator.client.Client;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "templates")
public class Template {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "client_id", nullable = false)
    private Client client;

    @Column(nullable = false, length = 255)
    private String name;

    protected Template() {
    }

    public Template(UUID id, Client client, String name) {
        if (id == null || client == null) {
            throw new IllegalArgumentException("La plantilla necesita un identificador y una empresa");
        }
        if (name == null || name.isBlank() || name.length() > 255) {
            throw new IllegalArgumentException("El nombre de la plantilla debe tener entre 1 y 255 caracteres");
        }
        this.id = id;
        this.client = client;
        this.name = name.strip();
    }

    public UUID getId() {
        return id;
    }

    public Client getClient() {
        return client;
    }

    public String getName() {
        return name;
    }
}
