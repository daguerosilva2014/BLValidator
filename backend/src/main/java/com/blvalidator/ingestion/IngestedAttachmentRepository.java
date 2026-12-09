package com.blvalidator.ingestion;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

public interface IngestedAttachmentRepository extends Repository<IngestedAttachment, UUID> {
    // Flush inmediato: si otro proceso ya registró el mismo adjunto, la clave única falla dentro de la transacción.
    IngestedAttachment saveAndFlush(IngestedAttachment attachment);

    boolean existsByMailboxIdAndMessageKeyAndSha256(UUID mailboxId, String messageKey, String sha256);

    List<IngestedAttachment> findAllByClientId(UUID clientId);

    /** El correo del que vino un BL: casilla, Message-ID, asunto y archivo. */
    Optional<IngestedAttachment> findFirstByBlIdAndClientId(UUID blId, UUID clientId);
}
