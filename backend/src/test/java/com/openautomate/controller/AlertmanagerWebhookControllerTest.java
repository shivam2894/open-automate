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
        // Explicitly configure 127.0.0.1 and 10.0.0.1 as trusted proxies
        AlertmanagerWebhookController controller = new AlertmanagerWebhookController(
                webhookService, "127.0.0.1,::1,10.0.0.1", null
        );
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        objectMapper = new ObjectMapper();
    }

    @Test
    @DisplayName("F-08-10: Webhook call with valid token from trusted IP returns 200 OK")
    void testWebhookValidTokenTrustedIpReturns200() throws Exception {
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
                        .with(request -> {
                            request.setRemoteAddr("10.0.0.1");
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-OpenAutomate-Webhook-Token", "valid_token")
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.processedAlerts").value(2));

        verify(webhookService).processWebhook(any(AlertmanagerWebhookPayload.class));
    }

    @Test
    @DisplayName("F-08-10: Webhook call with missing token from trusted IP returns 401 Unauthorized")
    void testWebhookMissingTokenReturns401() throws Exception {
        when(webhookService.authenticate(any(), any())).thenReturn(false);

        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload();

        mockMvc.perform(post("/api/v1/incidents/webhook")
                        .with(request -> {
                            request.setRemoteAddr("127.0.0.1");
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized webhook invocation"));

        verify(webhookService, never()).processWebhook(any());
    }

    @Test
    @DisplayName("F-08-10: Webhook call with invalid token returns 401 Unauthorized")
    void testWebhookInvalidTokenReturns401() throws Exception {
        when(webhookService.authenticate(eq("bad_token"), any())).thenReturn(false);

        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload();

        mockMvc.perform(post("/api/v1/incidents/webhook")
                        .with(request -> {
                            request.setRemoteAddr("127.0.0.1");
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-OpenAutomate-Webhook-Token", "bad_token")
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        verify(webhookService, never()).processWebhook(any());
    }

    @Test
    @DisplayName("F-08-10: Webhook call from untrusted remote IP returns 403 Forbidden even with valid token")
    void testWebhookUntrustedIpReturns403() throws Exception {
        when(webhookService.authenticate(eq("valid_token"), any())).thenReturn(true);

        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload();

        mockMvc.perform(post("/api/v1/incidents/webhook")
                        .with(request -> {
                            request.setRemoteAddr("198.51.100.42"); // untrusted external IP
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-OpenAutomate-Webhook-Token", "valid_token")
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden: Untrusted webhook origin"));

        verify(webhookService, never()).processWebhook(any());
    }

    @Test
    @DisplayName("F-08-10: Forged X-Forwarded-For from untrusted remote IP is rejected with 403 Forbidden")
    void testForgedForwardingHeaderRejected() throws Exception {
        when(webhookService.authenticate(eq("valid_token"), any())).thenReturn(true);

        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload();

        mockMvc.perform(post("/api/v1/incidents/webhook")
                        .with(request -> {
                            request.setRemoteAddr("203.0.113.99"); // untrusted IP spoofing loopback in header
                            return request;
                        })
                        .header("X-Forwarded-For", "127.0.0.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-OpenAutomate-Webhook-Token", "valid_token")
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verify(webhookService, never()).processWebhook(any());
    }

    @Test
    @DisplayName("Correction C: Unconfigured private IP (RFC1918) is rejected with 403 Forbidden (no implicit trust)")
    void testUnconfiguredPrivateIpRejectedWith403() throws Exception {
        when(webhookService.authenticate(eq("valid_token"), any())).thenReturn(true);

        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload();

        // 192.168.1.50 is a private IP, but is NOT in the explicitly configured trusted list
        mockMvc.perform(post("/api/v1/incidents/webhook")
                        .with(request -> {
                            request.setRemoteAddr("192.168.1.50");
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-OpenAutomate-Webhook-Token", "valid_token")
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden: Untrusted webhook origin"));

        verify(webhookService, never()).processWebhook(any());
    }

    @Test
    @DisplayName("Correction C: Empty or malformed proxy configuration fails closed (403 Forbidden for all)")
    void testEmptyProxyConfigurationFailsClosed() throws Exception {
        AlertmanagerWebhookController failClosedController = new AlertmanagerWebhookController(
                webhookService, "", null
        );
        MockMvc failClosedMvc = MockMvcBuilders.standaloneSetup(failClosedController).build();

        when(webhookService.authenticate(eq("valid_token"), any())).thenReturn(true);

        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload();

        // Even loopback 127.0.0.1 is rejected when trusted list is empty
        failClosedMvc.perform(post("/api/v1/incidents/webhook")
                        .with(request -> {
                            request.setRemoteAddr("127.0.0.1");
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-OpenAutomate-Webhook-Token", "valid_token")
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden: Untrusted webhook origin"));

        verify(webhookService, never()).processWebhook(any());
    }
}
