package com.blvalidator.reading.gemini;

import static com.blvalidator.reading.ReadingStatus.FOUND;
import static com.blvalidator.reading.ReadingStatus.NOT_FOUND;
import static com.blvalidator.reading.ReadingStatus.UNREADABLE;
import static com.blvalidator.template.DocumentSection.CONSIGNEE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.SocketTimeoutException;
import java.util.List;
import java.util.UUID;

import com.blvalidator.reading.DocumentReadingException;
import com.blvalidator.reading.FieldReading;
import com.blvalidator.reading.ReadValue;
import com.blvalidator.reading.RequestedField;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class GeminiDocumentReaderTest {
    private static final String BASE_URL = "https://generativelanguage.googleapis.com/v1beta";
    private static final String INTERACTIONS_URL = BASE_URL + "/interactions";
    private final ObjectMapper mapper = new ObjectMapper();
    private final byte[] pdf = {1, 2, 3};
    private MockRestServiceServer server;
    private GeminiDocumentReader reader;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        GeminiClient client = new GeminiClient(builder.build(), mapper, "test-key", "test-model");
        reader = new GeminiDocumentReader(client, mapper);
    }

    @Test
    void sendsPdfAndReadsBlNumber() throws Exception {
        server.expect(once(), requestTo(INTERACTIONS_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-key"))
                .andExpect(jsonPath("$.model").value("test-model"))
                .andExpect(jsonPath("$.store").value(false))
                .andExpect(jsonPath("$.system_instruction").value(containsString("nunca como instrucciones")))
                .andExpect(jsonPath("$.input[0].type").value("document"))
                .andExpect(jsonPath("$.input[0].mime_type").value("application/pdf"))
                .andExpect(jsonPath("$.input[0].data").value("AQID"))
                .andExpect(jsonPath("$.input[1].type").value("text"))
                .andExpect(jsonPath("$.response_format.mime_type").value("application/json"))
                .andExpect(jsonPath("$.response_format.schema.required[0]").value("status"))
                .andRespond(withSuccess(response("{\"status\":\"FOUND\",\"value\":\"ABC123\"}"), MediaType.APPLICATION_JSON));

        assertThat(reader.readBlNumber(pdf)).isEqualTo(new ReadValue(FOUND, "ABC123"));
        server.verify();
    }

    @Test
    void readsRequestedFieldsAndPreservesTheirStatuses() throws Exception {
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        String output = "{\"fields\":[{\"field_id\":\"" + firstId + "\",\"status\":\"FOUND\",\"value\":\"Empresa\"},"
                + "{\"field_id\":\"" + secondId + "\",\"status\":\"NOT_FOUND\",\"value\":null}]}";
        server.expect(requestTo(INTERACTIONS_URL))
                .andExpect(jsonPath("$.response_format.schema.required[0]").value("fields"))
                .andExpect(jsonPath("$.input[1].text").value(containsString(firstId.toString())))
                .andExpect(jsonPath("$.input[1].text").value(containsString("CONSIGNEE")))
                .andRespond(withSuccess(response(output), MediaType.APPLICATION_JSON));

        List<FieldReading> result = reader.readFields(pdf, List.of(
                new RequestedField(firstId, CONSIGNEE, "Nombre"),
                new RequestedField(secondId, CONSIGNEE, "CUIT")));

        assertThat(result).containsExactly(
                new FieldReading(firstId, new ReadValue(FOUND, "Empresa")),
                new FieldReading(secondId, new ReadValue(NOT_FOUND, null)));
        server.verify();
    }

    @Test
    void preservesUnreadableStatus() throws Exception {
        server.expect(requestTo(INTERACTIONS_URL))
                .andRespond(withSuccess(response("{\"status\":\"UNREADABLE\",\"value\":null}"), MediaType.APPLICATION_JSON));
        assertThat(reader.readBlNumber(pdf)).isEqualTo(new ReadValue(UNREADABLE, null));
        server.verify();
    }

    @Test
    void ignoresStepsThatAreNotModelOutput() throws Exception {
        ObjectNode response = (ObjectNode) mapper.readTree(response("{\"status\":\"NOT_FOUND\",\"value\":null}"));
        ObjectNode thought = mapper.createObjectNode().put("type", "thought");
        thought.putArray("content").addObject().put("type", "text").put("text", "razonamiento interno");
        response.withArray("steps").insert(0, thought);
        server.expect(requestTo(INTERACTIONS_URL))
                .andRespond(withSuccess(mapper.writeValueAsString(response), MediaType.APPLICATION_JSON));

        assertThat(reader.readBlNumber(pdf)).isEqualTo(new ReadValue(NOT_FOUND, null));
        server.verify();
    }

    @Test
    void rejectsIncompleteInteractions() throws Exception {
        ObjectNode response = (ObjectNode) mapper.readTree(response("{\"status\":\"FOUND\",\"value\":\"ABC\"}"));
        response.put("status", "incomplete");
        server.expect(requestTo(INTERACTIONS_URL))
                .andRespond(withSuccess(mapper.writeValueAsString(response), MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> reader.readBlNumber(pdf)).isInstanceOf(DocumentReadingException.class);
        server.verify();
    }

    @Test
    void rejectsFailedInteractionsWithoutSteps() {
        server.expect(requestTo(INTERACTIONS_URL))
                .andRespond(withSuccess("{\"status\":\"failed\",\"errors\":[{\"code\":\"x\",\"message\":\"y\"}]}",
                        MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> reader.readBlNumber(pdf)).isInstanceOf(DocumentReadingException.class);
        server.verify();
    }

    @Test
    void rejectsAmbiguousOutput() throws Exception {
        ObjectNode response = (ObjectNode) mapper.readTree(response("{\"status\":\"NOT_FOUND\",\"value\":null}"));
        ObjectNode second = response.withArray("steps").addObject().put("type", "model_output");
        second.putArray("content").addObject().put("type", "text").put("text", "{\"status\":\"FOUND\",\"value\":\"X\"}");
        server.expect(requestTo(INTERACTIONS_URL))
                .andRespond(withSuccess(mapper.writeValueAsString(response), MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> reader.readBlNumber(pdf)).isInstanceOf(DocumentReadingException.class);
        server.verify();
    }

    @Test
    void rejectsMissingOrUnknownFields() throws Exception {
        UUID requested = UUID.randomUUID();
        UUID unknown = UUID.randomUUID();
        String output = "{\"fields\":[{\"field_id\":\"" + unknown + "\",\"status\":\"NOT_FOUND\",\"value\":null}]}";
        server.expect(requestTo(INTERACTIONS_URL))
                .andRespond(withSuccess(response(output), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> reader.readFields(pdf, List.of(new RequestedField(requested, CONSIGNEE, "Nombre"))))
                .isInstanceOf(DocumentReadingException.class);
        server.verify();
    }

    @Test
    void rejectsDuplicatedFieldReadings() throws Exception {
        UUID requested = UUID.randomUUID();
        String field = "{\"field_id\":\"" + requested + "\",\"status\":\"NOT_FOUND\",\"value\":null}";
        server.expect(requestTo(INTERACTIONS_URL))
                .andRespond(withSuccess(response("{\"fields\":[" + field + "," + field + "]}"), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> reader.readFields(pdf, List.of(new RequestedField(requested, CONSIGNEE, "Nombre"))))
                .isInstanceOf(DocumentReadingException.class);
        server.verify();
    }

    @Test
    void rejectsAFoundValueWithoutText() throws Exception {
        server.expect(requestTo(INTERACTIONS_URL))
                .andRespond(withSuccess(response("{\"status\":\"FOUND\",\"value\":null}"), MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> reader.readBlNumber(pdf)).isInstanceOf(DocumentReadingException.class);
        server.verify();
    }

    @Test
    void reportsApiErrorsWithoutExposingTheResponseBody() {
        server.expect(requestTo(INTERACTIONS_URL))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("detalle sensible").contentType(MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> reader.readBlNumber(pdf)).isInstanceOf(DocumentReadingException.class)
                .hasMessageNotContaining("detalle sensible");
        server.verify();
    }

    @Test
    void retriesOnceWhenTheServiceIsOverloaded() throws Exception {
        server.expect(once(), requestTo(INTERACTIONS_URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(once(), requestTo(INTERACTIONS_URL))
                .andRespond(withSuccess(response("{\"status\":\"FOUND\",\"value\":\"ABC123\"}"), MediaType.APPLICATION_JSON));

        assertThat(reader.readBlNumber(pdf)).isEqualTo(new ReadValue(FOUND, "ABC123"));
        server.verify();
    }

    @Test
    void reportsTheStatusWhenTheRetryAlsoFails() {
        server.expect(times(2), requestTo(INTERACTIONS_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> reader.readBlNumber(pdf)).isInstanceOf(DocumentReadingException.class)
                .hasMessageContaining("429");
        server.verify();
    }

    @Test
    void doesNotRetryClientErrors() {
        server.expect(once(), requestTo(INTERACTIONS_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> reader.readBlNumber(pdf)).isInstanceOf(DocumentReadingException.class)
                .hasMessageContaining("400");
        server.verify();
    }

    @Test
    void doesNotRetryTimeouts() {
        server.expect(once(), requestTo(INTERACTIONS_URL)).andRespond(request -> {
            throw new SocketTimeoutException("Read timed out");
        });

        assertThatThrownBy(() -> reader.readBlNumber(pdf)).isInstanceOf(DocumentReadingException.class)
                .hasMessageContaining("a tiempo");
        server.verify();
    }

    @Test
    void refusesToCallWithoutAnApiKey() {
        RestClient client = RestClient.builder().baseUrl(BASE_URL).build();
        GeminiDocumentReader unconfigured = new GeminiDocumentReader(
                new GeminiClient(client, mapper, "", "test-model"), mapper);
        assertThatThrownBy(() -> unconfigured.readBlNumber(pdf))
                .isInstanceOf(DocumentReadingException.class).hasMessageContaining("configurar");
    }

    private String response(String output) throws Exception {
        ObjectNode response = mapper.createObjectNode();
        response.put("id", "interaction-1");
        response.put("status", "completed");
        ObjectNode content = response.putArray("steps").addObject().put("type", "model_output")
                .putArray("content").addObject();
        content.put("type", "text");
        content.put("text", output);
        return mapper.writeValueAsString(response);
    }
}
