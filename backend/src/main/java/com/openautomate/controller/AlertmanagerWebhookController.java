package com.openautomate.controller;

import com.openautomate.dto.alertmanager.AlertmanagerWebhookPayload;
import com.openautomate.service.admin.AlertmanagerIncidentWebhookService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Controller receiving Alertmanager v4 JSON webhooks over the isolated telemetry network.
 * Enforces X-OpenAutomate-Webhook-Token / Bearer shared secret authentication.
 */
@RestController
@RequestMapping("/api/v1/incidents/webhook")
public class AlertmanagerWebhookController {

    private static final Logger log = LoggerFactory.getLogger(AlertmanagerWebhookController.class);

    private final AlertmanagerIncidentWebhookService webhookService;

    public AlertmanagerWebhookController(AlertmanagerIncidentWebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> handleAlertmanagerWebhook(
            @RequestHeader(value = "X-OpenAutomate-Webhook-Token", required = false) String xWebhookToken,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader,
            @RequestBody AlertmanagerWebhookPayload payload) {

        if (!webhookService.authenticate(xWebhookToken, authHeader)) {
            log.warn("Unauthorized attempt to invoke Alertmanager incident webhook.");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Unauthorized webhook invocation", "status", 401));
        }

        int processed = webhookService.processWebhook(payload);
        return ResponseEntity.ok(Map.of(
                "status", "SUCCESS",
                "processedAlerts", processed
        ));
    }
}

