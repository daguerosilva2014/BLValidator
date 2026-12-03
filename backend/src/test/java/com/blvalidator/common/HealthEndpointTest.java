package com.blvalidator.common;

import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.blvalidator.auth.Role;
import com.blvalidator.auth.TestAccounts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class HealthEndpointTest {
    @Autowired private MockMvc mvc;
    @Autowired private TestAccounts accounts;

    @Test
    void reportsHealthWithoutTokenAndWithoutDetails() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    void doesNotExposeOtherActuatorEndpointsEvenWithASession() throws Exception {
        String bearer = accounts.newCompany(Role.ADMIN).bearer();

        mvc.perform(get("/actuator/env").header(AUTHORIZATION, bearer))
                .andExpect(status().isNotFound());
    }
}
