package com.blvalidator.carrier;

import java.util.Locale;
import java.util.UUID;

import com.blvalidator.client.Client;
import com.blvalidator.template.Template;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "carriers")
public class Carrier {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "client_id", nullable = false)
    private Client client;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "template_id", nullable = false)
    private Template template;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(nullable = false, length = 255)
    private String prefix;

    protected Carrier() {
    }

    public Carrier(UUID id, Client client, Template template, String name, String prefix) {
        if (id == null || client == null) {
            throw new IllegalArgumentException("La naviera necesita identificador y empresa");
        }
        this.id = id;
        this.client = client;
        update(template, name, prefix);
    }

    public void update(Template template, String name, String prefix) {
        if (template == null) {
            throw new IllegalArgumentException("La naviera necesita una plantilla");
        }
        if (name == null || name.isBlank() || name.strip().length() > 255) {
            throw new IllegalArgumentException("El nombre de la naviera es inválido");
        }
        if (!client.getId().equals(template.getClient().getId())) {
            throw new IllegalArgumentException("La plantilla no está disponible");
        }
        this.template = template;
        this.name = name.strip();
        this.prefix = normalizePrefix(prefix);
    }

    static String normalizePrefix(String prefix) {
        if (prefix == null || prefix.isBlank()) {
            throw new IllegalArgumentException("El prefijo es obligatorio");
        }
        String normalized = prefix.strip().toUpperCase(Locale.ROOT);
        if (normalized.length() > 255) {
            throw new IllegalArgumentException("El prefijo es demasiado largo");
        }
        return normalized;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getPrefix() {
        return prefix;
    }

    public Template getTemplate() {
        return template;
    }
}
