package com.blvalidator.ingestion;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

import com.blvalidator.mailbox.ImapConnector;
import com.blvalidator.mailbox.ImapConnector.IncomingMail;
import com.blvalidator.mailbox.ImapConnector.IncomingPdf;
import com.blvalidator.mailbox.ImapConnector.MailboxAccessException;
import com.blvalidator.mailbox.Mailbox;
import com.blvalidator.mailbox.MailboxPasswordCipher;
import com.blvalidator.mailbox.MailboxRepository;
import com.blvalidator.mailbox.MailboxService;
import com.blvalidator.processing.PdfProcessingService;
import com.blvalidator.processing.ProcessingOutcome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Revisa las casillas y procesa cada PDF nuevo con el mismo flujo que una subida manual. La falla de una casilla
 * no frena a las demás: queda registrada en la casilla ({@code lastError}).
 */
@Service
public class MailboxIngestionService {
    private static final Logger log = LoggerFactory.getLogger(MailboxIngestionService.class);
    /** Tope por casilla y por ciclo, para que un aluvión de correos no deje la tarea corriendo horas. */
    static final int MAX_MESSAGES_PER_POLL = 20;

    private final MailboxRepository mailboxes;
    private final MailboxService mailboxService;
    private final MailboxPasswordCipher cipher;
    private final ImapConnector connector;
    private final PdfProcessingService pdfProcessing;
    private final IngestedAttachmentRepository attachments;
    private final IngestionRecorder recorder;

    public MailboxIngestionService(MailboxRepository mailboxes, MailboxService mailboxService,
                                   MailboxPasswordCipher cipher, ImapConnector connector,
                                   PdfProcessingService pdfProcessing, IngestedAttachmentRepository attachments,
                                   IngestionRecorder recorder) {
        this.mailboxes = mailboxes;
        this.mailboxService = mailboxService;
        this.cipher = cipher;
        this.connector = connector;
        this.pdfProcessing = pdfProcessing;
        this.attachments = attachments;
        this.recorder = recorder;
    }

    public void pollAll() {
        for (Mailbox mailbox : mailboxes.findAll()) {
            mailboxService.recordCheck(mailbox.getId(), poll(mailbox));
        }
    }

    /** Devuelve el error para mostrar en la casilla, o nulo si el sondeo salió bien. */
    private String poll(Mailbox mailbox) {
        String password;
        try {
            password = cipher.decrypt(mailbox.getPasswordEncrypted());
        } catch (IllegalStateException exception) {
            return "No se pudo descifrar la contraseña guardada: volvé a cargarla";
        }
        try {
            connector.poll(mailbox, password, MAX_MESSAGES_PER_POLL, mail -> handle(mailbox, mail));
            return null;
        } catch (MailboxAccessException exception) {
            return exception.getMessage();
        } catch (RuntimeException exception) {
            log.error("Error inesperado al revisar la casilla {}", mailbox.getId(), exception);
            return "Error inesperado al revisar la casilla";
        }
    }

    /**
     * Procesa los PDF de un correo. Devuelve {@code true} (marcar como leído) solo si tenía al menos un PDF y
     * todos quedaron registrados; si alguno falló, el correo sigue sin leer y se reintenta en el próximo ciclo.
     */
    private boolean handle(Mailbox mailbox, IncomingMail mail) {
        if (mail.skippedPdfs() > 0) {
            log.warn("Casilla {}: se saltearon {} PDF de más de 20 MB", mailbox.getId(), mail.skippedPdfs());
        }
        if (mail.pdfs().isEmpty()) {
            return false;
        }
        boolean allRecorded = true;
        for (IncomingPdf pdf : mail.pdfs()) {
            try {
                ingest(mailbox, mail, pdf);
            } catch (RuntimeException exception) {
                log.error("No se pudo ingresar un PDF de la casilla {}", mailbox.getId(), exception);
                allRecorded = false;
            }
        }
        return allRecorded;
    }

    private void ingest(Mailbox mailbox, IncomingMail mail, IncomingPdf pdf) {
        String sha256 = sha256(pdf.content());
        // Antes de llamar a la IA (que cuesta): si ya se ingresó, alcanza con marcar el correo como leído.
        if (attachments.existsByMailboxIdAndMessageKeyAndSha256(mailbox.getId(), mail.messageKey(), sha256)) {
            return;
        }
        UUID clientId = mailbox.getClient().getId();
        // Sin transacción: la lectura puede tardar y no debe retener una conexión a la base.
        ProcessingOutcome outcome = pdfProcessing.evaluate(clientId, pdf.content());
        try {
            recorder.record(mailbox.getId(), clientId, mail, pdf, sha256, outcome);
        } catch (DataIntegrityViolationException exception) {
            // Otro proceso lo registró entre la verificación y el guardado: la clave única evitó el duplicado.
            log.info("El adjunto ya había sido ingresado en la casilla {}", mailbox.getId());
        }
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 no está disponible", exception);
        }
    }
}
