package com.blvalidator.api;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.blvalidator.client.Client;
import com.blvalidator.client.ClientRepository;
import com.blvalidator.client.CurrentClient;
import com.blvalidator.template.TemplateService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ConfigurationApiTest {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private ClientRepository clients;
    @Autowired private CurrentClient currentClient;
    @Autowired private TemplateService templates;

    @BeforeEach
    void createDemoClient() {
        if (!clients.existsById(currentClient.id())) {
            clients.save(new Client(currentClient.id(), "Empresa demo"));
        }
    }

    @Test
    void configuresATemplateWithFieldsAndACarrier() throws Exception {
        String templateId = postJson("/api/v1/templates", "{\"name\":\"Plantilla API\"}").path("id").asText();
        String fieldId = postJson("/api/v1/templates/" + templateId + "/fields",
                "{\"section\":\"CONSIGNEE\",\"name\":\"Nombre\",\"expectedValue\":\"Empresa\"}").path("id").asText();
        mvc.perform(put("/api/v1/templates/" + templateId + "/fields/" + fieldId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"section\":\"CONSIGNEE\",\"name\":\"Razón social\",\"expectedValue\":\"Empresa SA\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expectedValue").value("Empresa SA"));
        postJson("/api/v1/carriers", "{\"name\":\"Naviera\",\"prefix\":\"apix\",\"templateId\":\"" + templateId + "\"}");

        mvc.perform(get("/api/v1/templates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == 'Plantilla API')].fields[0].name").value("Razón social"));
        mvc.perform(get("/api/v1/carriers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.prefix == 'APIX')].templateId").value(templateId));

        mvc.perform(delete("/api/v1/templates/" + templateId + "/fields/" + fieldId))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/templates"))
                .andExpect(jsonPath("$[?(@.name == 'Plantilla API')].fields[*]", hasSize(0)));
    }

    @Test
    void reportsErrorsWithAConsistentBody() throws Exception {
        mvc.perform(post("/api/v1/templates").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("El nombre de la plantilla debe tener entre 1 y 255 caracteres"));

        mvc.perform(post("/api/v1/templates/" + UUID.randomUUID() + "/fields")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"section\":\"CONSIGNEE\",\"name\":\"Nombre\",\"expectedValue\":\"X\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("La plantilla no está disponible"));

        mvc.perform(post("/api/v1/templates").contentType(MediaType.APPLICATION_JSON).content("no es json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("La solicitud no tiene un formato válido"));

        mvc.perform(delete("/api/v1/templates/no-es-un-uuid/fields/" + UUID.randomUUID()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void doesNotExposeAnotherClientTemplate() throws Exception {
        Client other = clients.save(new Client(UUID.randomUUID(), "Otra empresa"));
        UUID otherTemplateId = templates.create(other.getId(), "Plantilla ajena").getId();
        mvc.perform(post("/api/v1/templates/" + otherTemplateId + "/fields").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"section\":\"CONSIGNEE\",\"name\":\"Nombre\",\"expectedValue\":\"X\"}"))
                .andExpect(status().isNotFound());
    }

    private JsonNode postJson(String url, String body) throws Exception {
        String response = mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(response);
    }
}
