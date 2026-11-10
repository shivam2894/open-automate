package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.alertmanager.AlertmanagerAlert;
import com.openautomate.dto.alertmanager.AlertmanagerWebhookPayload;
import com.openautomate.service.admin.AlertmanagerIncidentWebhookService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AlertmanagerWebhookControllerTest {

    private MockMvc mockMvc;
    private AlertmanagerIncidentWebhookService webhookService;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        webhookService = mock(AlertmanagerIncidentWebhookService.class);
        AlertmanagerWebhookController controller = new AlertmanagerWebhookController(webhookService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        objectMapper = new ObjectMapper();
    }

    @Test
    @DisplayName("Webhook call with valid X-OpenAutomate-Webhook-Token returns 200 OK")
    void testWebhookValidTokenReturns200() throws Exception {
        when(webhookService.authenticate(eq("valid_token"), any())).thenReturn(true);
        when(webhookService.processWebhook(any(AlertmanagerWebhookPayload.class))).thenReturn(2);

        AlertmanagerAlert alert = new AlertmanagerAlert(
                "firing",
                Map.of("alertname", "WorkerHeartbeatLost", "severity", "CRITICAL"),
                Map.of("summary", "Worker offline"),
                Instant.now(),
                null,
                "http://prometheus",
                "fp_1"
        );
        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload();
        payload.setAlerts(List.of(alert, alert));

        mockMvc.perform(post("/api/v1/incidents/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-OpenAutomate-Webhook-Token", "valid_token")
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.processedAlerts").value(2));

        verify(webhookService).processWebhook(any(AlertmanagerWebhookPayload.class));
    }

    @Test
    @DisplayName("Webhook call with missing or invalid token returns 401 Unauthorized")
    void testWebhookInvalidTokenReturns401() throws Exception {
        when(webhookService.authenticate(any(), any())).thenReturn(false);

        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload();

        mockMvc.perform(post("/api/v1/incidents/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized webhook invocation"));

        verify(webhookService, never()).processWebhook(any());
    }
}
