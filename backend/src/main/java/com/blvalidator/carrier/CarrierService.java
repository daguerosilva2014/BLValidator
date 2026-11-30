package com.blvalidator.carrier;

import java.util.Optional;
import java.util.UUID;

import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.template.Template;
import com.blvalidator.template.TemplateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CarrierService {

    private final ClientRepository clients;
    private final TemplateRepository templates;
    private final CarrierRepository carriers;

    public CarrierService(ClientRepository clients, TemplateRepository templates, CarrierRepository carriers) {
        this.clients = clients;
        this.templates = templates;
        this.carriers = carriers;
    }

    @Transactional
    public Carrier create(UUID clientId, UUID templateId, String name, String prefix) {
        if (clientId == null || templateId == null) {
            throw new IllegalArgumentException("La empresa y la plantilla son obligatorias");
        }
        Client client = clients.findByIdForUpdate(clientId)
                .orElseThrow(() -> new IllegalArgumentException("La empresa no está disponible"));
        Template template = templates.findByIdAndClientId(templateId, clientId)
                .orElseThrow(() -> new IllegalArgumentException("La plantilla no está disponible"));
        Carrier carrier = new Carrier(UUID.randomUUID(), client, template, name, prefix);

        for (Carrier existing : carriers.findAllByClientId(clientId)) {
            if (existing.getPrefix().startsWith(carrier.getPrefix()) || carrier.getPrefix().startsWith(existing.getPrefix())) {
                throw new IllegalArgumentException("El prefijo ya existe o se superpone con otro");
            }
        }
        return carriers.save(carrier);
    }

    @Transactional(readOnly = true)
    public Optional<Carrier> findByBlNumber(UUID clientId, String blNumber) {
        if (clientId == null) {
            throw new IllegalArgumentException("La empresa es obligatoria");
        }
        String number = Carrier.normalizePrefix(blNumber);
        Carrier match = null;
        for (Carrier carrier : carriers.findAllByClientId(clientId)) {
            if (number.startsWith(carrier.getPrefix()) && number.length() > carrier.getPrefix().length()) {
                if (match != null) {
                    throw new IllegalStateException("El número coincide con más de una naviera");
                }
                match = carrier;
            }
        }
        return Optional.ofNullable(match);
    }
}
