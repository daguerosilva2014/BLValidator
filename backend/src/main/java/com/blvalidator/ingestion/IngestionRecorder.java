package com.blvalidator.ingestion;

import java.time.Clock;
import java.util.UUID;

import com.blvalidator.mailbox.ImapConnector.IncomingMail;
import com.blvalidator.mailbox.ImapConnector.IncomingPdf;
import com.blvalidator.processing.BlProcessingService;
import com.blvalidator.processing.ProcessingOutcome;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Guarda el BL y el registro del adjunto en una sola transacción: o quedan los dos, o ninguno. Así un corte
 * entre ambos no puede dejar un adjunto marcado como ingresado sin su BL, ni un BL que se vuelva a crear.
 */
@Service
public class IngestionRecorder {
    private final BlProcessingService processing;
    private final IngestedAttachmentRepository attachments;
    private final Clock clock;

    public IngestionRecorder(BlProcessingService processing, IngestedAttachmentRepository attachments, Clock clock) {
        this.processing = processing;
        this.attachments = attachments;
        this.clock = clock;
    }

    @Transactional
    public UUID record(UUID mailboxId, UUID clientId, IncomingMail mail, IncomingPdf pdf, String sha256,
                       ProcessingOutcome outcome) {
        UUID blId = processing.saveReceivedByEmail(clientId, pdf.content(), outcome, mail.sender()).blId();
        attachments.saveAndFlush(new IngestedAttachment(mailboxId, clientId, blId, mail.messageKey(), sha256,
                mail.sender(), mail.subject(), pdf.fileName(), mail.receivedAt(), clock.instant()));
        return blId;
    }
}
