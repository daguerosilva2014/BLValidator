package com.blvalidator.carrier;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

public interface CarrierRepository extends Repository<Carrier, UUID> {
    Carrier save(Carrier carrier);

    List<Carrier> findAllByClientId(UUID clientId);

    Optional<Carrier> findByIdAndClientId(UUID id, UUID clientId);
}
