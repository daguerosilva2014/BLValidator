package com.blvalidator.carrier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.common.AuditAction;
import com.blvalidator.common.AuditTrail;
import com.blvalidator.common.NotFoundException;
import com.blvalidator.template.Template;
import com.blvalidator.template.TemplateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CarrierService {

    private final ClientRepository clients;
    private final TemplateRepository templates;
    private final CarrierRepository carriers;
    private final AuditTrail audit;

    public CarrierService(ClientRepository clients, TemplateRepository templates, CarrierRepository carriers,
                          AuditTrail audit) {
        this.clients = clients;
        this.templates = templates;
        this.carriers = carriers;
        this.audit = audit;
    }

    @Transactional
    public Carrier create(UUID clientId, UUID templateId, String name, String prefix) {
        if (clientId == null || templateId == null) {
            throw new IllegalArgumentException("La empresa y la plantilla son obligatorias");
        }
        Client client = clients.findByIdForUpdate(clientId)
                .orElseThrow(() -> new NotFoundException("La empresa no está disponible"));
        Template template = templates.findByIdAndClientId(templateId, clientId)
                .orElseThrow(() -> new NotFoundException("La plantilla no está disponible"));
        Carrier carrier = new Carrier(UUID.randomUUID(), client, template, name, prefix);
        checkPrefixDoesNotOverlap(clientId, carrier.getId(), carrier.getPrefix());
        Carrier saved = carriers.save(carrier);
        audit.record(clientId, AuditAction.CARRIER_CREATED, saved.getId(), describe(saved));
        return saved;
    }

    @Transactional
    public Carrier update(UUID clientId, UUID carrierId, UUID templateId, String name, String prefix) {
        if (clientId == null || carrierId == null || templateId == null) {
            throw new IllegalArgumentException("La empresa, la naviera y la plantilla son obligatorias");
        }
        // Mismo bloqueo que al crear: evita que dos cambios simultáneos dejen prefijos superpuestos.
        clients.findByIdForUpdate(clientId)
                .orElseThrow(() -> new NotFoundException("La empresa no está disponible"));
        Carrier carrier = carriers.findByIdAndClientId(carrierId, clientId)
                .orElseThrow(() -> new NotFoundException("La naviera no está disponible"));
        Template template = templates.findByIdAndClientId(templateId, clientId)
                .orElseThrow(() -> new NotFoundException("La plantilla no está disponible"));
        // Se valida antes de modificar la entidad: Hibernate sincroniza los cambios pendientes antes de cada
        // consulta, y un prefijo repetido fallaría por la restricción de la base en lugar de dar un mensaje claro.
        checkPrefixDoesNotOverlap(clientId, carrierId, Carrier.normalizePrefix(prefix));
        String before = describe(carrier);
        carrier.update(template, name, prefix);
        audit.record(clientId, AuditAction.CARRIER_UPDATED, carrier.getId(),
                AuditTrail.change(before, describe(carrier)));
        return carrier;
    }

    private static String describe(Carrier carrier) {
        return "Naviera \"" + carrier.getName() + "\", prefijo " + carrier.getPrefix() + ", plantilla \""
                + carrier.getTemplate().getName() + "\"";
    }

    @Transactional(readOnly = true)
    public List<Carrier> list(UUID clientId) {
        if (clientId == null) {
            throw new IllegalArgumentException("La empresa es obligatoria");
        }
        List<Carrier> result = new ArrayList<>(carriers.findAllByClientId(clientId));
        result.sort(Comparator.comparing(Carrier::getName, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    private void checkPrefixDoesNotOverlap(UUID clientId, UUID carrierId, String prefix) {
        for (Carrier existing : carriers.findAllByClientId(clientId)) {
            if (existing.getId().equals(carrierId)) {
                continue;
            }
            if (existing.getPrefix().startsWith(prefix) || prefix.startsWith(existing.getPrefix())) {
                throw new IllegalArgumentException("El prefijo ya existe o se superpone con otro");
            }
        }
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
