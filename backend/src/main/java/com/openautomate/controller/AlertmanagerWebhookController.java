package com.openautomate.controller;

import com.openautomate.dto.alertmanager.AlertmanagerWebhookPayload;
import com.openautomate.service.admin.AlertmanagerIncidentWebhookService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.InetAddress;
import java.util.*;

/**
 * Controller receiving Alertmanager v4 JSON webhooks over the isolated telemetry network.
 * Enforces dual-layer defense-in-depth:
 * 1. Perimeter ingress validation: validates request.getRemoteAddr() against strictly configured trusted proxy IPs/CIDRs.
 *    Forwarded client-address headers (X-Forwarded-For) are never trusted from unverified immediate peers.
 * 2. Constant-time machine authentication: verifies X-OpenAutomate-Webhook-Token or Bearer shared secret.
 */
@RestController
@RequestMapping("/api/v1/incidents/webhook")
public class AlertmanagerWebhookController {

    private static final Logger log = LoggerFactory.getLogger(AlertmanagerWebhookController.class);

    private final AlertmanagerIncidentWebhookService webhookService;
    private final List<String> trustedProxyRules;

    @Autowired
    public AlertmanagerWebhookController(
            AlertmanagerIncidentWebhookService webhookService,
            @Value("${openautomate.security.trusted-proxies:#{null}}") String trustedProxiesConfig,
            @Value("${openautomate.security.trusted-proxy-ip:#{null}}") String trustedProxyIp) {
        this.webhookService = webhookService;

        List<String> rules = new ArrayList<>();
        if (trustedProxiesConfig != null && !trustedProxiesConfig.isBlank()) {
            for (String part : trustedProxiesConfig.split(",")) {
                String trimmed = part.trim();
                if (!trimmed.isEmpty()) {
                    rules.add(trimmed);
                }
            }
        }
        if (trustedProxyIp != null && !trustedProxyIp.isBlank()) {
            rules.add(trustedProxyIp.trim());
        }
        this.trustedProxyRules = Collections.unmodifiableList(rules);
    }

    public AlertmanagerWebhookController(AlertmanagerIncidentWebhookService webhookService) {
        this(webhookService, "127.0.0.1,::1,0:0:0:0:0:0:0:1", null);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> handleAlertmanagerWebhook(
            @RequestHeader(value = "X-OpenAutomate-Webhook-Token", required = false) String xWebhookToken,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader,
            @RequestBody AlertmanagerWebhookPayload payload,
            HttpServletRequest request) {

        String remoteIp = (request != null) ? request.getRemoteAddr() : null;

        // Layer 1: Ingress Perimeter Validation (Strict Trusted Proxy verification)
        if (remoteIp == null || !isTrustedProxy(remoteIp)) {
            log.warn("Forbidden Alertmanager webhook invocation from untrusted remote IP: {}", remoteIp);
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Forbidden: Untrusted webhook origin", "status", 403));
        }

        // Layer 2: Machine-to-Machine Secret Token Authentication
        if (!webhookService.authenticate(xWebhookToken, authHeader)) {
            log.warn("Unauthorized attempt to invoke Alertmanager incident webhook from IP: {}", remoteIp);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Unauthorized webhook invocation", "status", 401));
        }

        int processed = webhookService.processWebhook(payload);
        return ResponseEntity.ok(Map.of(
                "status", "SUCCESS",
                "processedAlerts", processed
        ));
    }

    /**
     * Verifies that the immediate peer remote IP matches an explicitly configured trusted proxy or CIDR subnet.
     */
    public boolean isTrustedProxy(String candidateIp) {
        if (candidateIp == null || candidateIp.isBlank() || trustedProxyRules.isEmpty()) {
            return false;
        }
        for (String rule : trustedProxyRules) {
            if (matchesIpOrCidr(candidateIp.trim(), rule)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesIpOrCidr(String candidateIp, String rule) {
        if (candidateIp == null || rule == null) return false;
        String cleanRule = rule.trim();
        if (cleanRule.isEmpty()) return false;
        try {
            if (cleanRule.contains("/")) {
                String[] parts = cleanRule.split("/");
                InetAddress baseAddr = InetAddress.getByName(parts[0]);
                int prefixLength = Integer.parseInt(parts[1]);
                InetAddress candidateAddr = InetAddress.getByName(candidateIp);
                return isInSubnet(candidateAddr, baseAddr, prefixLength);
            } else {
                InetAddress ruleAddr = InetAddress.getByName(cleanRule);
                InetAddress candidateAddr = InetAddress.getByName(candidateIp);
                return Arrays.equals(ruleAddr.getAddress(), candidateAddr.getAddress());
            }
        } catch (Exception ex) {
            log.debug("Failed to evaluate IP {} against rule {}: {}", candidateIp, rule, ex.getMessage());
            return false;
        }
    }

    private static boolean isInSubnet(InetAddress candidate, InetAddress base, int prefixLength) {
        byte[] candBytes = candidate.getAddress();
        byte[] baseBytes = base.getAddress();
        if (candBytes.length != baseBytes.length) {
            return false;
        }
        int fullBytes = prefixLength / 8;
        int remainingBits = prefixLength % 8;
        for (int i = 0; i < fullBytes; i++) {
            if (candBytes[i] != baseBytes[i]) return false;
        }
        if (remainingBits > 0 && fullBytes < candBytes.length) {
            int mask = (0xFF << (8 - remainingBits)) & 0xFF;
            return (candBytes[fullBytes] & mask) == (baseBytes[fullBytes] & mask);
        }
        return true;
    }
}

