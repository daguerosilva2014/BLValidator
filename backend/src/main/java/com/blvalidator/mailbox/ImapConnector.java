package com.blvalidator.mailbox;

import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.function.Predicate;

import javax.net.ssl.SSLException;

import jakarta.mail.Address;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.FolderNotFoundException;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.UIDFolder;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.search.AndTerm;
import jakarta.mail.search.ComparisonTerm;
import jakarta.mail.search.FlagTerm;
import jakarta.mail.search.ReceivedDateTerm;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Se conecta a una casilla por IMAPS. Los errores se traducen a mensajes para la persona: nunca incluyen la
 * contraseña ni el texto crudo del servidor.
 */
@Component
public class ImapConnector {
    private static final Logger log = LoggerFactory.getLogger(ImapConnector.class);
    private static final String TIMEOUT_MILLIS = "10000";
    /** El mismo límite que la subida manual. */
    public static final int MAX_PDF_BYTES = 20 * 1024 * 1024;

    private final boolean allowPrivateHosts;
    private final boolean trustAllCertificates;

    public ImapConnector(@Value("${blvalidator.mailbox.allow-private-hosts:false}") boolean allowPrivateHosts,
                         @Value("${blvalidator.mailbox.trust-all-certificates:false}") boolean trustAllCertificates) {
        this.allowPrivateHosts = allowPrivateHosts;
        this.trustAllCertificates = trustAllCertificates;
    }

    public ConnectionTestResult testConnection(Mailbox mailbox, String plainPassword) {
        try {
            checkHostIsPublic(mailbox.getHost(), allowPrivateHosts);
        } catch (UnknownHostException exception) {
            return ConnectionTestResult.failed("No se encontró el servidor: revisá el nombre del host");
        } catch (PrivateHostException exception) {
            return ConnectionTestResult.failed("El servidor apunta a una dirección interna y no está permitido");
        }

        Session session = Session.getInstance(sessionProperties());
        try (Store store = session.getStore("imaps")) {
            store.connect(mailbox.getHost(), mailbox.getPort(), mailbox.getUsername(), plainPassword);
            Folder folder = store.getFolder(mailbox.getFolder());
            folder.open(Folder.READ_ONLY);
            folder.close(false);
            return ConnectionTestResult.ok();
        } catch (MessagingException exception) {
            // Solo el tipo de error: el mensaje del servidor podría incluir datos de la cuenta.
            log.warn("Falló la prueba de conexión de la casilla {}: {}", mailbox.getId(),
                    exception.getClass().getSimpleName());
            return ConnectionTestResult.failed(describe(exception, mailbox.getFolder()));
        }
    }

    /**
     * Busca los correos no leídos recibidos desde {@code connectedAt} (según INTERNALDATE, la fecha en que los
     * recibió el servidor), los más viejos primero y como máximo {@code maxMessages}. Entrega cada uno a
     * {@code handler}, que devuelve si el correo quedó procesado: solo entonces se marca como leído.
     *
     * @throws MailboxAccessException si no se pudo conectar o abrir la carpeta; el mensaje es apto para la persona.
     */
    public void poll(Mailbox mailbox, String plainPassword, int maxMessages, Predicate<IncomingMail> handler) {
        try {
            checkHostIsPublic(mailbox.getHost(), allowPrivateHosts);
        } catch (UnknownHostException exception) {
            throw new MailboxAccessException("No se encontró el servidor: revisá el nombre del host");
        } catch (PrivateHostException exception) {
            throw new MailboxAccessException("El servidor apunta a una dirección interna y no está permitido");
        }
        // INTERNALDATE tiene precisión de segundos.
        Instant since = mailbox.getConnectedAt().truncatedTo(ChronoUnit.SECONDS);
        Session session = Session.getInstance(sessionProperties());
        try (Store store = session.getStore("imaps")) {
            store.connect(mailbox.getHost(), mailbox.getPort(), mailbox.getUsername(), plainPassword);
            Folder folder = store.getFolder(mailbox.getFolder());
            folder.open(Folder.READ_WRITE);
            try {
                for (Message message : selectMessages(folder, since, maxMessages)) {
                    IncomingMail mail = read(folder, message);
                    if (handler.test(mail)) {
                        message.setFlag(Flags.Flag.SEEN, true);
                    }
                }
            } finally {
                folder.close(false);
            }
        } catch (MessagingException exception) {
            log.warn("Falló el sondeo de la casilla {}: {}", mailbox.getId(), exception.getClass().getSimpleName());
            throw new MailboxAccessException(describe(exception, mailbox.getFolder()));
        }
    }

    private static List<Message> selectMessages(Folder folder, Instant since, int maxMessages)
            throws MessagingException {
        // SINCE de IMAP compara solo el día: se filtra la hora exacta después.
        Message[] found = folder.search(new AndTerm(new FlagTerm(new Flags(Flags.Flag.SEEN), false),
                new ReceivedDateTerm(ComparisonTerm.GE, Date.from(since))));
        List<Message> selected = new ArrayList<>();
        for (Message message : found) {
            Date received = message.getReceivedDate();
            if (received != null && !received.toInstant().isBefore(since)) {
                selected.add(message);
            }
        }
        selected.sort(Comparator.comparing(ImapConnector::receivedDate));
        return selected.subList(0, Math.min(maxMessages, selected.size()));
    }

    private static Date receivedDate(Message message) {
        try {
            return message.getReceivedDate();
        } catch (MessagingException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static IncomingMail read(Folder folder, Message message) throws MessagingException {
        List<IncomingPdf> pdfs = new ArrayList<>();
        int skipped;
        try {
            skipped = collectPdfs(message, pdfs);
        } catch (IOException exception) {
            throw new MessagingException("No se pudo leer el correo", exception);
        }
        String sender = null;
        Address[] from = message.getFrom();
        if (from != null && from.length > 0 && from[0] instanceof InternetAddress address) {
            sender = address.getAddress();
        }
        return new IncomingMail(messageKey(folder, message), sender, message.getSubject(),
                message.getReceivedDate().toInstant(), pdfs, skipped);
    }

    /** El Message-ID identifica el correo aunque se mueva de carpeta; si falta, se usa el UID de IMAP. */
    private static String messageKey(Folder folder, Message message) throws MessagingException {
        if (message instanceof MimeMessage mime && mime.getMessageID() != null && !mime.getMessageID().isBlank()) {
            return mime.getMessageID().strip();
        }
        UIDFolder uids = (UIDFolder) folder;
        return "uid:" + uids.getUIDValidity() + ":" + uids.getUID(message);
    }

    /** Recorre las partes del correo y junta los PDF. Devuelve cuántos se salteó por superar el límite. */
    private static int collectPdfs(Part part, List<IncomingPdf> pdfs) throws MessagingException, IOException {
        if (part.isMimeType("multipart/*")) {
            int skipped = 0;
            Multipart multipart = (Multipart) part.getContent();
            for (int i = 0; i < multipart.getCount(); i++) {
                skipped += collectPdfs(multipart.getBodyPart(i), pdfs);
            }
            return skipped;
        }
        if (!isPdf(part)) {
            return 0;
        }
        // El servidor informa el tamaño codificado (base64 ocupa unos 4/3 del original): si ya supera
        // claramente el límite, se saltea sin descargarlo.
        if (part.getSize() > MAX_PDF_BYTES / 3L * 4 + 1024 * 1024) {
            return 1;
        }
        try (InputStream input = part.getInputStream()) {
            // Se lee como máximo un byte más que el límite: alcanza para saber si lo supera sin cargarlo entero.
            byte[] content = input.readNBytes(MAX_PDF_BYTES + 1);
            if (content.length > MAX_PDF_BYTES) {
                return 1;
            }
            if (content.length > 0) {
                pdfs.add(new IncomingPdf(part.getFileName(), content));
            }
            return 0;
        }
    }

    private static boolean isPdf(Part part) throws MessagingException {
        if (part.isMimeType("application/pdf")) {
            return true;
        }
        String name = part.getFileName();
        return name != null && name.toLowerCase(Locale.ROOT).endsWith(".pdf");
    }

    private Properties sessionProperties() {
        Properties properties = new Properties();
        // Sin timeouts, un servidor que no responde dejaría colgado el hilo del request indefinidamente.
        properties.put("mail.imaps.connectiontimeout", TIMEOUT_MILLIS);
        properties.put("mail.imaps.timeout", TIMEOUT_MILLIS);
        properties.put("mail.imaps.writetimeout", TIMEOUT_MILLIS);
        // Leer el contenido con BODY.PEEK: sin esto, descargar un adjunto marcaría el correo como leído
        // aunque después no se procese.
        properties.put("mail.imaps.peek", "true");
        // Descarga los adjuntos en bloques de 1 MB (por defecto son 16 KB: miles de idas y vueltas por PDF).
        properties.put("mail.imaps.fetchsize", String.valueOf(1024 * 1024));
        if (trustAllCertificates) {
            // Solo para tests: GreenMail usa un certificado autofirmado.
            properties.put("mail.imaps.ssl.trust", "*");
            properties.put("mail.imaps.ssl.checkserveridentity", "false");
        } else {
            // Verifica que el certificado corresponda al host: sin esto, TLS no evita un intermediario.
            properties.put("mail.imaps.ssl.checkserveridentity", "true");
        }
        return properties;
    }

    /**
     * Protección contra SSRF: el host lo escribe un usuario y el servidor se conecta a él. Sin este control,
     * la prueba de conexión serviría para explorar la red interna (la base, el propio backend).
     */
    static void checkHostIsPublic(String host, boolean allowPrivateHosts)
            throws UnknownHostException, PrivateHostException {
        if (allowPrivateHosts) {
            return;
        }
        for (InetAddress address : InetAddress.getAllByName(host)) {
            if (isInternal(address)) {
                throw new PrivateHostException();
            }
        }
    }

    static boolean isInternal(InetAddress address) {
        if (address.isLoopbackAddress() || address.isAnyLocalAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        // IPv6 de uso local (fc00::/7): isSiteLocalAddress no las cubre.
        return address instanceof Inet6Address && (address.getAddress()[0] & 0xFE) == 0xFC;
    }

    private static String describe(MessagingException exception, String folder) {
        if (exception instanceof AuthenticationFailedException) {
            return "El servidor rechazó el usuario o la contraseña";
        }
        if (exception instanceof FolderNotFoundException) {
            return "La carpeta \"" + folder + "\" no existe en la casilla";
        }
        Throwable cause = rootCause(exception);
        if (cause instanceof SSLException) {
            return "No se pudo establecer una conexión segura: el servidor debe aceptar IMAPS (TLS), "
                    + "normalmente en el puerto 993";
        }
        if (cause instanceof UnknownHostException || cause instanceof ConnectException
                || cause instanceof SocketTimeoutException) {
            return "No se pudo conectar al servidor: revisá el host y el puerto";
        }
        return "No se pudo conectar a la casilla";
    }

    static Throwable rootCause(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }

    static class PrivateHostException extends Exception {
    }

    /** Falla de conexión o de carpeta, con un mensaje apto para mostrar. */
    public static class MailboxAccessException extends RuntimeException {
        public MailboxAccessException(String message) {
            super(message);
        }
    }

    /** {@code skippedPdfs} cuenta los PDF que superaban el tamaño máximo. */
    public record IncomingMail(String messageKey, String sender, String subject, Instant receivedAt,
                               List<IncomingPdf> pdfs, int skippedPdfs) {
        public IncomingMail {
            pdfs = List.copyOf(pdfs);
        }
    }

    public record IncomingPdf(String fileName, byte[] content) {
    }

    public record ConnectionTestResult(boolean success, String message) {
        static ConnectionTestResult ok() {
            return new ConnectionTestResult(true, "Conexión exitosa");
        }

        static ConnectionTestResult failed(String message) {
            return new ConnectionTestResult(false, message);
        }
    }
}
