package com.openautomate.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityConfigurationIntegrationTest {

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void securityBeansAreConfigured() {
        assertThat(applicationContext.containsBean("securityFilterChain")).isTrue();
        assertThat(applicationContext.getBean(SecurityFilterChain.class)).isNotNull();
        assertThat(passwordEncoder).isNotNull();
    }

    @Test
    void passwordEncoder_hashesAndMatchesCorrectly() {
        String rawPassword = "StrongTestPassword123!";
        String hash = passwordEncoder.encode(rawPassword);

        assertThat(hash).isNotNull().startsWith("$2a$12$");
        assertThat(passwordEncoder.matches(rawPassword, hash)).isTrue();
        assertThat(passwordEncoder.matches("WrongPassword", hash)).isFalse();
    }

    @Test
    void unauthenticatedAccess_toActuatorHealth_returns200Ok() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
    }

    @Test
    void unauthenticatedAccess_toRoot_returns200OkOrForward() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk());
    }

    @Test
    void unauthenticatedAccess_toSpaLoginRoute_returns200OkOrForward() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk());
    }

    @Test
    void unauthenticatedAccess_toActuatorBeans_returns401Unauthorized() throws Exception {
        mockMvc.perform(get("/actuator/beans"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unauthenticatedAccess_toProtectedEndpoint_returns401Unauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/workspace/default-location"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @org.springframework.security.test.context.support.WithMockUser(username = "admin@openautomate.local", roles = {"ADMIN"})
    void authenticatedAccess_toProtectedEndpoint_returns200Ok() throws Exception {
        mockMvc.perform(get("/api/v1/workspace/default-location"))
                .andExpect(status().isOk());
    }
}
