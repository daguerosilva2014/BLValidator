package com.blvalidator.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import com.blvalidator.auth.Role;
import com.blvalidator.auth.TestAccounts;
import com.blvalidator.common.MutableClock;
import com.blvalidator.history.BlHistory;
import com.blvalidator.history.BlHistoryService;
import com.blvalidator.history.ProcessedBl;
import com.blvalidator.history.ProcessedBlRepository;
import com.blvalidator.mailbox.Mailbox;
import com.blvalidator.mailbox.MailboxRepository;
import com.blvalidator.mailbox.MailboxService;
import com.blvalidator.reading.BlDocumentReader;
import com.blvalidator.reading.DocumentReadingException;
import com.blvalidator.reading.ReadValue;
import com.blvalidator.reading.ReadingStatus;
import com.blvalidator.validation.ErrorReason;
import com.blvalidator.validation.ValidationResult;
import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.user.GreenMailUser;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.activation.DataHandler;
import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.ByteArrayDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class MailboxIngestionTest {
    private static final String ADDRESS = "bl@empresa.com";
    private static final String PASSWORD = "clave-imap";

    @RegisterExtension
    static final GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.IMAPS)
            .withConfiguration(GreenMailConfiguration.aConfig().withUser(ADDRESS, PASSWORD));

    @TestConfiguration
    static class ClockConfiguration {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(Instant.now());
        }
    }

    @Autowired private MailboxIngestionService ingestion;
    @Autowired private MailboxService mailboxService;
    @Autowired private MailboxRepository mailboxes;
    @Autowired private ProcessedBlRepository bls;
    @Autowired private BlHistoryService history;
    @Autowired private IngestedAttachmentRepository attachments;
    @Autowired private TestAccounts accounts;
    @Autowired private MutableClock clock;
    @MockBean private BlDocumentReader reader;

    private UUID clientId;

    @BeforeEach
    void setUp() {
        clock.set(Instant.now());
        clientId = accounts.newCompany(Role.ADMIN).client().getId();
        when(reader.readBlNumber(any())).thenReturn(new ReadValue(ReadingStatus.FOUND, "SINNAV1"));
    }

    @Test
    void createsOneBlPerPdfForTheMailboxCompanyAndMarksTheMailAsRead() throws Exception {
        Mailbox mailbox = createMailbox(PASSWORD);
        when(reader.readBlNumber(any())).thenReturn(new ReadValue(ReadingStatus.FOUND, "SINNAV1"),
                new ReadValue(ReadingStatus.FOUND, "SINNAV2"));
        deliver("Dos BL", pdf("bl-1.pdf", 1), pdf("bl-2.pdf", 2));

        ingestion.pollAll();

        List<ProcessedBl> created = bls.findAllByClientId(clientId);
        assertThat(created).extracting(ProcessedBl::getBlNumber).containsExactlyInAnyOrder("SINNAV1", "SINNAV2");
        BlHistory first = history.getHistory(clientId, created.get(0).getId());
        // Sin naviera configurada: ERROR, pero el BL queda guardado, sin autor (llegó por correo) y con su PDF.
        assertThat(first.attempts().get(0).errorReason()).isEqualTo(ErrorReason.CARRIER_NOT_FOUND);
        assertThat(first.attempts().get(0).createdByEmail()).isNull();
        assertThat(first.documentAvailable()).isTrue();
        assertThat(first.source()).isEqualTo(com.blvalidator.history.BlSource.EMAIL);
        assertThat(first.receivedFrom()).isEqualTo("agencia@ejemplo.com");
        assertThat(attachments.findAllByClientId(clientId)).extracting(IngestedAttachment::getSender)
                .containsOnly("agencia@ejemplo.com");
        assertThat(isSeen("Dos BL")).isTrue();
        assertThat(mailboxes.findById(mailbox.getId()).orElseThrow().getLastCheckedAt()).isNotNull();
        assertThat(mailboxes.findById(mailbox.getId()).orElseThrow().getLastError()).isNull();
    }

    @Test
    void leavesMailsWithoutPdfUnread() throws Exception {
        createMailbox(PASSWORD);
        deliverText("Consulta sin adjuntos");

        ingestion.pollAll();

        assertThat(bls.findAllByClientId(clientId)).isEmpty();
        assertThat(isSeen("Consulta sin adjuntos")).isFalse();
    }

    @Test
    void ignoresMailsReceivedBeforeTheMailboxWasConnected() throws Exception {
        deliver("Viejo", pdf("viejo.pdf", 9));
        // La casilla se conecta una hora después de que llegó ese correo.
        clock.advance(Duration.ofHours(1));
        createMailbox(PASSWORD);

        ingestion.pollAll();

        assertThat(bls.findAllByClientId(clientId)).isEmpty();
        assertThat(isSeen("Viejo")).isFalse();
        verify(reader, never()).readBlNumber(any());
    }

    @Test
    void doesNotDuplicateNorCallTheReaderAgainWhenAMailIsMarkedUnreadOrWasNotMarkedAfterACrash() throws Exception {
        createMailbox(PASSWORD);
        deliver("Un BL", pdf("bl.pdf", 3));
        ingestion.pollAll();
        // Simula que alguien lo marca como no leído o que el sistema se cayó antes de marcarlo.
        setSeen("Un BL", false);

        ingestion.pollAll();

        assertThat(bls.findAllByClientId(clientId)).hasSize(1);
        verify(reader, org.mockito.Mockito.times(1)).readBlNumber(any());
        assertThat(isSeen("Un BL")).isTrue();
    }

    @Test
    void keepsTheBlInErrorWhenTheReadingServiceFails() throws Exception {
        createMailbox(PASSWORD);
        when(reader.readBlNumber(any())).thenThrow(new DocumentReadingException("Proveedor caído"));
        deliver("Falla IA", pdf("bl.pdf", 4));

        ingestion.pollAll();

        List<ProcessedBl> created = bls.findAllByClientId(clientId);
        assertThat(created).hasSize(1);
        BlHistory bl = history.getHistory(clientId, created.get(0).getId());
        assertThat(bl.attempts().get(0).status()).isEqualTo(ValidationResult.Status.ERROR);
        assertThat(bl.attempts().get(0).errorReason()).isEqualTo(ErrorReason.READING_SERVICE_FAILED);
        // Se marca leído: el BL ya existe y se reprocesa desde la revisión (E5).
        assertThat(isSeen("Falla IA")).isTrue();
    }

    @Test
    void recordsTheErrorOfAFailingMailboxAndKeepsPollingTheOthers() throws Exception {
        Mailbox broken = createMailbox("contraseña-vencida", "Rota", "INBOX");
        Mailbox working = createMailbox(PASSWORD, "Buena", "Otra");
        greenMail.getManagers().getImapHostManager()
                .createMailbox(greenMail.getManagers().getUserManager().getUser(ADDRESS), "Otra");

        ingestion.pollAll();

        assertThat(mailboxes.findById(broken.getId()).orElseThrow().getLastError())
                .isEqualTo("El servidor rechazó el usuario o la contraseña");
        assertThat(mailboxes.findById(working.getId()).orElseThrow().getLastError()).isNull();
        assertThat(mailboxes.findById(working.getId()).orElseThrow().getLastCheckedAt()).isNotNull();
    }

    @Test
    void skipsPdfsLargerThanTheLimit() throws Exception {
        createMailbox(PASSWORD);
        // Un byte más que el límite: el tamaño informado no alcanza para descartarlo, así que se descarga y se mide.
        byte[] huge = new byte[com.blvalidator.mailbox.ImapConnector.MAX_PDF_BYTES + 1];
        deliver("Enorme", attachment("enorme.pdf", huge));

        ingestion.pollAll();

        assertThat(bls.findAllByClientId(clientId)).isEmpty();
        assertThat(isSeen("Enorme")).isFalse();
    }

    private Mailbox createMailbox(String password) {
        return createMailbox(password, "Casilla BL", "INBOX");
    }

    private Mailbox createMailbox(String password, String name, String folder) {
        return mailboxService.create(clientId, new Mailbox.Settings(name, "localhost",
                greenMail.getImaps().getPort(), ADDRESS, folder), password);
    }

    private static MimeBodyPart pdf(String name, int marker) throws Exception {
        // Contenido distinto en cada PDF, para que su SHA-256 también lo sea.
        return attachment(name, ("%PDF-1.4 prueba " + marker).getBytes());
    }

    private static MimeBodyPart attachment(String name, byte[] content) throws Exception {
        MimeBodyPart part = new MimeBodyPart();
        part.setDataHandler(new DataHandler(new ByteArrayDataSource(content, "application/pdf")));
        part.setFileName(name);
        return part;
    }

    private static void deliver(String subject, MimeBodyPart... attachments) throws Exception {
        MimeMultipart multipart = new MimeMultipart();
        MimeBodyPart text = new MimeBodyPart();
        text.setText("Adjunto los BL.");
        multipart.addBodyPart(text);
        for (MimeBodyPart attachment : attachments) {
            multipart.addBodyPart(attachment);
        }
        send(subject, multipart);
    }

    private static void deliverText(String subject) throws Exception {
        MimeMessage message = newMessage(subject);
        message.setText("¿Cuándo llega el contenedor?");
        message.saveChanges();
        user().deliver(message);
    }

    private static void send(String subject, MimeMultipart content) throws Exception {
        MimeMessage message = newMessage(subject);
        message.setContent(content);
        message.saveChanges();
        user().deliver(message);
    }

    private static MimeMessage newMessage(String subject) throws Exception {
        MimeMessage message = new MimeMessage(Session.getInstance(new Properties()));
        message.setFrom(new InternetAddress("agencia@ejemplo.com"));
        message.setRecipient(Message.RecipientType.TO, new InternetAddress(ADDRESS));
        message.setSubject(subject);
        return message;
    }

    private static GreenMailUser user() {
        return greenMail.getManagers().getUserManager().getUser(ADDRESS);
    }

    private static boolean isSeen(String subject) throws Exception {
        return withMessage(subject, message -> message.isSet(Flags.Flag.SEEN));
    }

    private static void setSeen(String subject, boolean seen) throws Exception {
        withMessage(subject, message -> {
            message.setFlag(Flags.Flag.SEEN, seen);
            return null;
        });
    }

    private interface MessageAction<T> {
        T apply(Message message) throws Exception;
    }

    private static <T> T withMessage(String subject, MessageAction<T> action) throws Exception {
        Properties properties = new Properties();
        properties.put("mail.imaps.ssl.trust", "*");
        properties.put("mail.imaps.ssl.checkserveridentity", "false");
        properties.put("mail.imaps.peek", "true");
        try (Store store = Session.getInstance(properties).getStore("imaps")) {
            store.connect("localhost", greenMail.getImaps().getPort(), ADDRESS, PASSWORD);
            Folder inbox = store.getFolder("INBOX");
            inbox.open(Folder.READ_WRITE);
            try {
                for (Message message : inbox.getMessages()) {
                    if (subject.equals(message.getSubject())) {
                        return action.apply(message);
                    }
                }
                throw new AssertionError("No llegó el correo " + subject);
            } finally {
                inbox.close(false);
            }
        }
    }
}
