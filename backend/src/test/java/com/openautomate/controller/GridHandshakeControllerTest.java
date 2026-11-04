package com.openautomate.controller;

import com.openautomate.config.OpenAutomateProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GridHandshakeControllerTest {

    private static final String VALID_BOOTSTRAP_TOKEN = "owk_boot_test_key12345_secret9876543210abcdefghijklmnop";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OpenAutomateProperties properties;

    @BeforeEach
    void setUp() {
        properties.getGrid().setEnabled(true);
        properties.getGrid().setBootstrapToken(VALID_BOOTSTRAP_TOKEN);
    }

    @AfterEach
    void tearDown() {
        properties.getGrid().setEnabled(true);
    }

    @Test
    @DisplayName("GET /api/v1/grid/handshake - 200 OK with valid bootstrap token and X-Worker-Id")
    void testHandshakeSuccess() throws Exception {
        mockMvc.perform(get("/api/v1/grid/handshake")
                        .header("Authorization", "Bearer " + VALID_BOOTSTRAP_TOKEN)
                        .header("X-Worker-Id", "worker-linux-01")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("VALID")))
                .andExpect(jsonPath("$.workerId", is("worker-linux-01")))
                .andExpect(jsonPath("$.role", is("ROLE_GRID_WORKER")))
                .andExpect(jsonPath("$.controlPlaneVersion", is("0.1.0-SNAPSHOT")))
                .andExpect(jsonPath("$.timestamp", notNullValue()));
    }

    @Test
    @DisplayName("POST /api/v1/grid/workers/validate-bootstrap - 200 OK with valid bootstrap token")
    void testValidateBootstrapSuccess() throws Exception {
        mockMvc.perform(post("/api/v1/grid/workers/validate-bootstrap")
                        .header("Authorization", "Bearer " + VALID_BOOTSTRAP_TOKEN)
                        .header("X-Worker-Id", "worker-win-02")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("VALID")))
                .andExpect(jsonPath("$.workerId", is("worker-win-02")))
                .andExpect(jsonPath("$.role", is("ROLE_GRID_WORKER")));
    }

    @Test
    @DisplayName("GET /api/v1/grid/handshake - 401 Unauthorized with invalid bootstrap token")
    void testHandshakeInvalidToken() throws Exception {
        mockMvc.perform(get("/api/v1/grid/handshake")
                        .header("Authorization", "Bearer owk_boot_wrong_secret_1234567890abcdef")
                        .header("X-Worker-Id", "worker-linux-01")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("WWW-Authenticate"))
                .andExpect(jsonPath("$.status", is(401)))
                .andExpect(jsonPath("$.error", is("Unauthorized")))
                .andExpect(jsonPath("$.message", is("Worker bootstrap token verification failed.")));
    }

    @Test
    @DisplayName("GET /api/v1/grid/handshake - 401 Unauthorized with missing Authorization header")
    void testHandshakeMissingAuthHeader() throws Exception {
        mockMvc.perform(get("/api/v1/grid/handshake")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status", is(401)))
                .andExpect(jsonPath("$.error", is("Unauthorized")))
                .andExpect(jsonPath("$.message", is("Missing Authorization header for Grid API.")));
    }

    @Test
    @DisplayName("GET /api/v1/grid/handshake - 403 Forbidden when Grid subsystem is disabled")
    void testHandshakeGridDisabled() throws Exception {
        properties.getGrid().setEnabled(false);

        mockMvc.perform(get("/api/v1/grid/handshake")
                        .header("Authorization", "Bearer " + VALID_BOOTSTRAP_TOKEN)
                        .header("X-Worker-Id", "worker-linux-01")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status", is(403)))
                .andExpect(jsonPath("$.error", is("Forbidden")))
                .andExpect(jsonPath("$.message", is("Distributed Grid subsystem is disabled on this Control Plane.")));
    }
}

