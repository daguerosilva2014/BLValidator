package com.blvalidator.notice;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.common.AuditAction;
import com.blvalidator.common.AuditTrail;
import com.blvalidator.common.NotFoundException;
import com.blvalidator.history.AttemptDetails;
import com.blvalidator.history.BlHistory;
import com.blvalidator.history.BlHistoryService;
import com.blvalidator.history.BlSource;
import com.blvalidator.ingestion.IngestedAttachment;
import com.blvalidator.ingestion.IngestedAttachmentRepository;
import com.blvalidator.mailbox.ImapConnector.MailboxAccessException;
import com.blvalidator.mailbox.Mailbox;
import com.blvalidator.mailbox.MailboxRepository;
import com.blvalidator.mailbox.MailboxService;
import com.blvalidator.mailbox.SmtpMailSender.OutgoingMail;
import com.blvalidator.validation.ErrorReason;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Avisos al remitente de un BL recibido por correo. Pedir el aviso solo lo guarda (outbox); {@link #sendDue()}
 * lo envía desde la misma casilla que recibió el BL, como respuesta al correo original.
 */
@Service
public class SenderNoticeService {
    private static final Logger log = LoggerFactory.getLogger(SenderNoticeService.class);
    private static final String MAILBOX_DELETED = "La casilla que recibió el BL se eliminó: no hay desde dónde avisar";

    private final BlHistoryService history;
    private final IngestedAttachmentRepository attachments;
    private final MailboxRepository mailboxes;
    private final MailboxService mailboxService;
    private final ClientRepository clients;
    private final SenderNoticeRepository notices;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final AuditTrail audit;

    public SenderNoticeService(BlHistoryService history, IngestedAttachmentRepository attachments,
                               MailboxRepository mailboxes, MailboxService mailboxService, ClientRepository clients,
                               SenderNoticeRepository notices, TransactionTemplate transactions, Clock clock,
                               AuditTrail audit) {
        this.history = history;
        this.attachments = attachments;
        this.mailboxes = mailboxes;
        this.mailboxService = mailboxService;
        this.clients = clients;
        this.notices = notices;
        this.transactions = transactions;
        this.clock = clock;
        this.audit = audit;
    }

    /** El aviso que se enviaría para el último resultado del BL, sin guardarlo. */
    @Transactional(readOnly = true)
    public NoticeDraft preview(UUID clientId, UUID blId) {
        return draft(clientId, blId);
    }

    /** Guarda el aviso como pendiente, o vuelve a encolar uno que falló. */
    @Transactional
    public SenderNotice request(UUID clientId, UUID userId, UUID blId) {
        if (userId == null) {
            throw new IllegalArgumentException("El usuario es obligatorio");
        }
        NoticeDraft draft = draft(clientId, blId);
        Instant now = clock.instant();
        Optional<SenderNotice> existing = notices.findByAttemptId(draft.attemptId());
        SenderNotice notice;
        if (existing.isPresent()) {
            notice = existing.get();
            notice.requestAgain(userId, now);
        } else {
            notice = notices.saveAndFlush(new SenderNotice(clientId, userId, now, draft));
        }
        String kind = draft.kind() == SenderNotice.Kind.CORRECTION ? "Aviso de corrección" : "Aviso de ilegibilidad";
        audit.record(clientId, AuditAction.SENDER_NOTICE_REQUESTED, notice.getId(), kind + " a " + draft.recipient()
                + " (\"" + draft.subject() + "\")" + (existing.isPresent() ? ", pedido de nuevo después de fallar" : ""));
        return notice;
    }

    @Transactional(readOnly = true)
    public List<SenderNotice> list(UUID clientId, UUID blId) {
        return notices.findAllByBlIdAndClientIdOrderByRequestedAtDesc(blId, clientId);
    }

    /**
     * Envía los avisos pendientes vencidos. Cada envío ocurre fuera de transacción (el SMTP puede tardar hasta el
     * timeout) y el resultado se guarda después. Si el proceso se corta entre enviar y guardar, el aviso se reenvía:
     * es entrega "al menos una vez", con el mismo Message-ID para que el cliente de correo pueda reconocerlo.
     */
    public void sendDue() {
        List<UUID> due = transactions.execute(status -> notices
                .findTop20ByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAsc(SenderNotice.Status.PENDING,
                        clock.instant())
                .stream().map(SenderNotice::getId).toList());
        for (UUID id : due) {
            send(id);
        }
    }

    private void send(UUID noticeId) {
        SenderNotice notice = transactions.execute(status -> notices.findById(noticeId)
                .filter(candidate -> candidate.isDue(clock.instant())).orElse(null));
        if (notice == null) {
            return;
        }
        String error = null;
        boolean permanent = false;
        if (notice.getMailboxId() == null) {
            error = MAILBOX_DELETED;
            permanent = true;
        } else {
            try {
                mailboxService.send(notice.getClientId(), notice.getMailboxId(), new OutgoingMail(
                        notice.getRecipient(), notice.getSubject(), notice.getBody(), notice.getInReplyTo(),
                        "<notice-" + notice.getId() + "@blvalidator>"));
            } catch (NotFoundException exception) {
                error = MAILBOX_DELETED;
                permanent = true;
            } catch (MailboxAccessException exception) {
                error = exception.getMessage();
            } catch (RuntimeException exception) {
                log.warn("Falló el envío del aviso {}: {}", noticeId, exception.getClass().getSimpleName());
                error = "No se pudo enviar el correo";
            }
        }
        String failure = error;
        boolean definitive = permanent;
        transactions.executeWithoutResult(status -> notices.findById(noticeId).ifPresent(saved -> {
            if (failure == null) {
                saved.markSent(clock.instant());
            } else {
                saved.recordFailure(clock.instant(), failure, definitive);
                if (saved.getStatus() == SenderNotice.Status.FAILED) {
                    audit.record(saved.getClientId(), AuditAction.SENDER_NOTICE_FAILED, saved.getId(),
                            "No se pudo enviar el aviso a " + saved.getRecipient() + ": " + failure);
                }
            }
        }));
    }

    private NoticeDraft draft(UUID clientId, UUID blId) {
        BlHistory bl = history.getHistory(clientId, blId);
        if (bl.source() != BlSource.EMAIL || bl.receivedFrom() == null) {
            throw new IllegalStateException("El BL no llegó por correo: no hay a quién avisar");
        }
        AttemptDetails latest = bl.attempts().getLast();
        SenderNotice.Kind kind = kindFor(latest);
        IngestedAttachment mail = attachments.findFirstByBlIdAndClientId(blId, clientId)
                .orElseThrow(() -> new IllegalStateException("No se encontró el correo con el que llegó el BL"));
        if (mail.getMailboxId() == null) {
            throw new IllegalStateException(MAILBOX_DELETED);
        }
        Mailbox mailbox = mailboxes.findByIdAndClientId(mail.getMailboxId(), clientId)
                .orElseThrow(() -> new IllegalStateException(MAILBOX_DELETED));
        if (!mailbox.hasSmtp()) {
            throw new IllegalStateException("Configurá el SMTP de la casilla \"" + mailbox.getName()
                    + "\" para poder avisar al remitente");
        }
        try {
            new InternetAddress(mailbox.getUsername(), true);
        } catch (AddressException exception) {
            throw new IllegalStateException("El usuario de la casilla \"" + mailbox.getName()
                    + "\" no es una dirección de correo: no se puede usar como remitente");
        }
        String company = clients.findById(clientId).map(Client::getName)
                .orElseThrow(() -> new NotFoundException("La empresa no está disponible"));
        NoticeComposer.Content content = NoticeComposer.compose(kind, bl.blNumber(), mail.getFileName(),
                mail.getSubject(), latest.fields(), company);
        // Si el correo no tenía Message-ID, la clave es "uid:...": no sirve para responder en el mismo hilo.
        String inReplyTo = mail.getMessageKey().startsWith("<") ? mail.getMessageKey() : null;
        return new NoticeDraft(blId, latest.id(), mailbox.getId(), kind, bl.receivedFrom(), content.subject(),
                content.body(), inReplyTo);
    }

    private static SenderNotice.Kind kindFor(AttemptDetails latest) {
        return switch (latest.status()) {
            case REJECTED -> SenderNotice.Kind.CORRECTION;
            case VALIDATED -> throw new IllegalStateException("El BL es correcto: no hace falta avisar al remitente");
            case ERROR -> {
                if (latest.errorReason() == ErrorReason.DOCUMENT_UNREADABLE
                        || latest.errorReason() == ErrorReason.BL_NUMBER_NOT_FOUND) {
                    yield SenderNotice.Kind.UNREADABLE;
                }
                // Naviera no encontrada, plantilla sin campos o falla de la IA: no es un problema del documento.
                throw new IllegalStateException("El error no está en el documento sino en la configuración o en el "
                        + "servicio de lectura: no corresponde avisar al remitente");
            }
        };
    }
}
