package com.blvalidator.history;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface BlDocumentRepository extends Repository<BlDocument, UUID> {
    BlDocument save(BlDocument document);

    Optional<BlDocument> findByBlIdAndBlClientId(UUID blId, UUID clientId);

    boolean existsByBlIdAndBlClientId(UUID blId, UUID clientId);

    // Un DELETE masivo evita cargar los PDF en memoria solo para borrarlos.
    @Modifying
    @Query("delete from BlDocument d where d.uploadedAt < :limit")
    int deleteUploadedBefore(@Param("limit") Instant limit);
}
