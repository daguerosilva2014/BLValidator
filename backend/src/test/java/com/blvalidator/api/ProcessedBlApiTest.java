package com.blvalidator.api;

import static com.blvalidator.template.DocumentSection.CONSIGNEE;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import com.blvalidator.auth.Role;
import com.blvalidator.auth.TestAccounts;
import com.blvalidator.carrier.CarrierService;
import com.blvalidator.reading.BlDocumentReader;
import com.blvalidator.reading.DocumentReadingException;
import com.blvalidator.reading.FieldReading;
import com.blvalidator.reading.ReadValue;
import com.blvalidator.reading.ReadingStatus;
import com.blvalidator.template.Template;
import com.blvalidator.template.TemplateField;
import com.blvalidator.template.TemplateService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProcessedBlApiTest {
    private static final byte[] PDF = "%PDF-1.7 contenido de prueba".getBytes(StandardCharsets.US_ASCII);

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private TestAccounts accounts;
    @Autowired private TemplateService templates;
    @Autowired private CarrierService carriers;
    // Reemplaza al lector de Gemini: el test no llama a ningún servicio externo.
    @MockBean private BlDocumentReader reader;

    private TemplateField field;
    private String user;
    private String userEmail;

    @BeforeEach
    void configureCompany() {
        TestAccounts.Account account = accounts.newCompany(Role.USER);
        user = account.bearer();
        userEmail = account.user().getEmail();
        UUID clientId = account.client().getId();
        Template template = templates.create(clientId, "Plantilla");
        field = templates.addField(clientId, template.getId(), CONSIGNEE, "Nombre", "Empresa ejemplo");
        carriers.create(clientId, template.getId(), "Naviera", "TSTQ");
    }

    @Test
    void processesAnUploadedPdfAndShowsItInTheHistory() throws Exception {
        when(reader.readBlNumber(any())).thenReturn(new ReadValue(ReadingStatus.FOUND, "TSTQ123"));
        when(reader.readFields(any(), any())).thenReturn(List.of(
                new FieldReading(field.getId(), new ReadValue(ReadingStatus.FOUND, "Empresa Ejemplo"))));

        String response = mvc.perform(multipart("/api/v1/processed-bls").file(pdf(PDF)).header(AUTHORIZATION, user))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.blNumber").value("TSTQ123"))
                .andExpect(jsonPath("$.attempts[0].status").value("VALIDATED"))
                .andExpect(jsonPath("$.attempts[0].fields[0].expectedValue").value("Empresa ejemplo"))
                .andExpect(jsonPath("$.attempts[0].fields[0].foundValue").value("Empresa Ejemplo"))
                .andExpect(jsonPath("$.attempts[0].fields[0].result").value("MATCH"))
                .andExpect(jsonPath("$.attempts[0].createdByEmail").value(userEmail))
                .andExpect(jsonPath("$.attempts[0].approvedManually").value(false))
                .andExpect(jsonPath("$.documentAvailable").value(true))
                .andExpect(jsonPath("$.documentRetentionDays").value(7))
                .andExpect(jsonPath("$.source").value("UPLOAD"))
                .andExpect(jsonPath("$.receivedFrom").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String blId = mapper.readTree(response).path("blId").asText();

        mvc.perform(get("/api/v1/processed-bls").header(AUTHORIZATION, user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].blId").value(blId))
                .andExpect(jsonPath("$.items[0].status").value("VALIDATED"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.totalPages").value(1));
        mvc.perform(get("/api/v1/processed-bls/" + blId).header(AUTHORIZATION, user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.blNumber").value("TSTQ123"));
    }

    @Test
    void aProviderFailureIsReturnedAsARecordedError() throws Exception {
        when(reader.readBlNumber(any())).thenThrow(new DocumentReadingException("No se pudo completar la solicitud"));

        mvc.perform(multipart("/api/v1/processed-bls").file(pdf(PDF)).header(AUTHORIZATION, user))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.attempts[0].status").value("ERROR"))
                .andExpect(jsonPath("$.attempts[0].errorReason").value("READING_SERVICE_FAILED"));
    }

    @Test
    void rejectsFilesThatAreNotPdfOrAreMissing() throws Exception {
        mvc.perform(multipart("/api/v1/processed-bls")
                        .file(pdf("no soy un pdf".getBytes(StandardCharsets.UTF_8))).header(AUTHORIZATION, user))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("El archivo no es un PDF"));
        mvc.perform(multipart("/api/v1/processed-bls").header(AUTHORIZATION, user))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(reader);
    }

    @Test
    void anUnknownBlIsNotFoundAsAProblemDetail() throws Exception {
        String path = "/api/v1/processed-bls/" + UUID.randomUUID();
        mvc.perform(get(path).header(AUTHORIZATION, user))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Not Found"))
                .andExpect(jsonPath("$.detail").value("El BL no está disponible"))
                .andExpect(jsonPath("$.instance").value(path));
    }

    @Test
    void aRequestWithoutSessionIsAProblemDetail() throws Exception {
        mvc.perform(get("/api/v1/processed-bls"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").value("La sesión no es válida o venció. Iniciá sesión nuevamente."));
    }

    @Test
    void filtersTheHistoryWithQueryParameters() throws Exception {
        when(reader.readBlNumber(any())).thenReturn(new ReadValue(ReadingStatus.FOUND, "TSTQ123"));
        when(reader.readFields(any(), any())).thenReturn(List.of(
                new FieldReading(field.getId(), new ReadValue(ReadingStatus.FOUND, "Empresa Ejemplo"))));
        mvc.perform(multipart("/api/v1/processed-bls").file(pdf(PDF)).header(AUTHORIZATION, user))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/v1/processed-bls").header(AUTHORIZATION, user)
                        .param("status", "VALIDATED").param("source", "UPLOAD").param("blNumber", "tstq")
                        .param("from", "2000-01-01T00:00:00Z").param("to", "2100-01-01T00:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].blNumber").value("TSTQ123"));
        mvc.perform(get("/api/v1/processed-bls").header(AUTHORIZATION, user).param("status", "REJECTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void invalidFiltersAreABadRequest() throws Exception {
        mvc.perform(get("/api/v1/processed-bls").header(AUTHORIZATION, user).param("status", "PERDIDO"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/processed-bls").header(AUTHORIZATION, user).param("from", "ayer"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/processed-bls").header(AUTHORIZATION, user)
                        .param("from", "2026-12-02T00:00:00Z").param("to", "2026-12-01T00:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("La fecha desde debe ser anterior a la fecha hasta"));
    }

    @Test
    void anInvalidPageSizeIsABadRequest() throws Exception {
        mvc.perform(get("/api/v1/processed-bls").param("size", "0").header(AUTHORIZATION, user))
                .andExpect(status().isBadRequest());
    }

    @Test
    void returnsTheUploadedPdfWithSafeHeaders() throws Exception {
        String blId = uploadUnreadable();

        mvc.perform(get("/api/v1/processed-bls/" + blId + "/document").header(AUTHORIZATION, user))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("inline")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(content().bytes(PDF));
    }

    @Test
    void approvesAnUnreadableBlAndRecordsWhoDidIt() throws Exception {
        String blId = uploadUnreadable();

        mvc.perform(post("/api/v1/processed-bls/" + blId + "/approve").header(AUTHORIZATION, user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attempts[1].status").value("VALIDATED"))
                .andExpect(jsonPath("$.attempts[1].approvedManually").value(true))
                .andExpect(jsonPath("$.attempts[1].createdByEmail").value(userEmail));
        mvc.perform(get("/api/v1/processed-bls").header(AUTHORIZATION, user))
                .andExpect(jsonPath("$.items[0].status").value("VALIDATED"));
    }

    @Test
    void reprocessingABlThatIsNotInErrorIsAConflict() throws Exception {
        when(reader.readBlNumber(any())).thenReturn(new ReadValue(ReadingStatus.FOUND, "TSTQ123"));
        when(reader.readFields(any(), any())).thenReturn(List.of(
                new FieldReading(field.getId(), new ReadValue(ReadingStatus.FOUND, "Empresa Ejemplo"))));
        String response = mvc.perform(multipart("/api/v1/processed-bls").file(pdf(PDF)).header(AUTHORIZATION, user))
                .andReturn().getResponse().getContentAsString();
        String blId = mapper.readTree(response).path("blId").asText();

        mvc.perform(post("/api/v1/processed-bls/" + blId + "/reprocess").header(AUTHORIZATION, user))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Solo se puede reprocesar un BL en ERROR"));
    }

    @Test
    void anotherCompanyCannotSeeReprocessOrApproveTheBl() throws Exception {
        String blId = uploadUnreadable();
        String outsider = accounts.newCompany(Role.ADMIN).bearer();

        mvc.perform(get("/api/v1/processed-bls/" + blId + "/document").header(AUTHORIZATION, outsider))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/processed-bls/" + blId + "/reprocess").header(AUTHORIZATION, outsider))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/processed-bls/" + blId + "/approve").header(AUTHORIZATION, outsider))
                .andExpect(status().isNotFound());
    }

    private String uploadUnreadable() throws Exception {
        when(reader.readBlNumber(any())).thenReturn(new ReadValue(ReadingStatus.UNREADABLE, null));
        String response = mvc.perform(multipart("/api/v1/processed-bls").file(pdf(PDF)).header(AUTHORIZATION, user))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.attempts[0].errorReason").value("DOCUMENT_UNREADABLE"))
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(response).path("blId").asText();
    }

    private MockMultipartFile pdf(byte[] content) {
        return new MockMultipartFile("file", "bl.pdf", "application/pdf", content);
    }
}
