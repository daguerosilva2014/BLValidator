package com.blvalidator.api;

import static com.blvalidator.validation.DocumentSection.CONSIGNEE;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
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

    @BeforeEach
    void configureCompany() {
        TestAccounts.Account account = accounts.newCompany(Role.USER);
        user = account.bearer();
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
                .andReturn().getResponse().getContentAsString();
        String blId = mapper.readTree(response).path("blId").asText();

        mvc.perform(get("/api/v1/processed-bls").header(AUTHORIZATION, user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].blId").value(blId))
                .andExpect(jsonPath("$[0].status").value("VALIDATED"));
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
                .andExpect(jsonPath("$.message").value("El archivo no es un PDF"));
        mvc.perform(multipart("/api/v1/processed-bls").header(AUTHORIZATION, user))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(reader);
    }

    @Test
    void anUnknownBlIsNotFound() throws Exception {
        mvc.perform(get("/api/v1/processed-bls/" + UUID.randomUUID()).header(AUTHORIZATION, user))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("El BL no está disponible"));
    }

    private MockMultipartFile pdf(byte[] content) {
        return new MockMultipartFile("file", "bl.pdf", "application/pdf", content);
    }
}
