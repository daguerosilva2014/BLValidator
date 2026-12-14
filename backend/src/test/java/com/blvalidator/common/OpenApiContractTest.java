package com.blvalidator.common;

import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.blvalidator.auth.Role;
import com.blvalidator.auth.TestAccounts;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * El frontend genera sus tipos desde frontend/openapi.json. Este test falla si la API cambió y el archivo no se
 * regeneró. Para regenerarlo: {@code mvn test -Dtest=OpenApiContractTest -Dopenapi.update=true}.
 */
@SpringBootTest
@AutoConfigureMockMvc
class OpenApiContractTest {
    private static final Path CONTRACT = Path.of("../frontend/openapi.json");

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private TestAccounts accounts;

    @Test
    void contractFileMatchesTheApi() throws Exception {
        String bearer = accounts.newCompany(Role.ADMIN).bearer();
        String body = mvc.perform(get("/v3/api-docs").header(AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String spec = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(mapper.readTree(body)) + "\n";
        if (Boolean.getBoolean("openapi.update")) {
            Files.writeString(CONTRACT, spec);
            return;
        }
        Assertions.assertEquals(Files.readString(CONTRACT), spec,
                "frontend/openapi.json no coincide con la API. Regeneralo con "
                        + "mvn test -Dtest=OpenApiContractTest -Dopenapi.update=true y después npm run generate:api");
    }
}
