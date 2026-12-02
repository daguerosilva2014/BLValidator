package com.blvalidator.history;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface ProcessedBlRepository extends Repository<ProcessedBl, UUID> {
    ProcessedBl save(ProcessedBl bl);

    Optional<ProcessedBl> findByIdAndClientId(UUID id, UUID clientId);

    List<ProcessedBl> findAllByClientId(UUID clientId);

    /**
     * SELECT ... FOR UPDATE: bloquea la fila hasta que termine la transacción. Otra transacción que pida
     * el mismo BL espera, y cuando avanza ya ve los cambios de la primera.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from ProcessedBl b where b.id = :id and b.client.id = :clientId")
    Optional<ProcessedBl> findByIdAndClientIdForUpdate(@Param("id") UUID id, @Param("clientId") UUID clientId);
}
