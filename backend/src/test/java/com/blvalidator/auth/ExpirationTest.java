package com.blvalidator.auth;

import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import com.blvalidator.common.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ExpirationTest {
    @TestConfiguration
    static class ClockConfiguration {
        // Reemplaza al reloj real en todo el contexto: JWT, enlaces y límites de intentos.
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(Instant.now());
        }
    }

    @Autowired private MockMvc mvc;
    @Autowired private MutableClock clock;
    @Autowired private TestAccounts accounts;
    @Autowired private RecordingPasswordResetNotifier notifier;

    @BeforeEach
    void resetClock() {
        clock.set(Instant.now());
    }

    @Test
    void aTokenStopsWorkingWhenItExpires() throws Exception {
        TestAccounts.Account account = accounts.newCompany(Role.ADMIN);
        mvc.perform(get("/api/v1/auth/me").header(AUTHORIZATION, account.bearer())).andExpect(status().isOk());

        clock.advance(Duration.ofHours(9));

        mvc.perform(get("/api/v1/auth/me").header(AUTHORIZATION, account.bearer()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aRecoveryLinkStopsWorkingAfterThirtyMinutes() throws Exception {
        TestAccounts.Account account = accounts.newCompany(Role.ADMIN);
        String email = account.user().getEmail();
        mvc.perform(post("/api/v1/auth/password-recovery").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}")).andExpect(status().isNoContent());

        clock.advance(Duration.ofMinutes(31));

        mvc.perform(post("/api/v1/auth/password-reset").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + notifier.sentTo(email).getLast().token()
                                + "\",\"password\":\"contraseña-nueva\"}"))
                .andExpect(status().isBadRequest());
    }
}
