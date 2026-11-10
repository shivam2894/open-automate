package com.openautomate.controller;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import com.openautomate.repository.DlqArchiveRecordJpaRepository;
import com.openautomate.repository.entity.DlqArchiveRecordEntity;
import com.openautomate.security.SecurityUser;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.persistence.DlqEvidenceService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Authoritative Administrative REST Controller for Dead-Letter Queue (DLQ) Management (§8.1 Endpoints 6-10).
 * Strictly requires ROLE_DEV_ADMIN.
 */
@RestController
@RequestMapping("/api/v1/admin/dlq/records")
@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")
public class AdminDlqController {

    private static final Logger log = LoggerFactory.getLogger(AdminDlqController.class);
    private static final Pattern SENSITIVE_KEY_PATTERN = Pattern.compile("(?i).*(password|token|secret|authorization|apikey|cookie|credential|private_key).*");

    private final DlqArchiveRecordJpaRepository dlqRepository;
    private final DlqEvidenceService dlqEvidenceService;
    private final SecurityAuditService auditService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AdminDlqController(
            DlqArchiveRecordJpaRepository dlqRepository,
            DlqEvidenceService dlqEvidenceService,
            @Autowired(required = false) SecurityAuditService auditService) {
        this.dlqRepository = dlqRepository;
        this.dlqEvidenceService = dlqEvidenceService;
        this.auditService = auditService;
    }

    /**
     * Endpoint 6: List archived dead-letter records with status filter.
     */
    @GetMapping
    public ResponseEntity<List<DlqArchiveRecordEntity>> listRecords(
            @RequestParam(required = false) String status) {
        List<DlqArchiveRecordEntity> records;
        if (status != null && !status.isBlank()) {
            records = dlqRepository.findByStatusOrderByCreatedAtDesc(status.toUpperCase());
        } else {
            records = dlqRepository.findAllByOrderByCreatedAtDesc();
        }
        return ResponseEntity.ok(records);
    }

    /**
     * Endpoint 7: Retrieve DLQ record metadata and lifecycle timestamps.
     */
    @GetMapping("/{id}")
    public ResponseEntity<DlqArchiveRecordEntity> getRecord(@PathVariable UUID id) {
        DlqArchiveRecordEntity record = dlqRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "DLQ record not found: " + id));
        return ResponseEntity.ok(record);
    }

    /**
     * Endpoint 8: Decrypt (AES-256-GCM), verify SHA-256, and return redacted payload. Emits DLQ_MESSAGE_INSPECTED.
     */
    @PostMapping("/{id}/inspect")
    public ResponseEntity<Map<String, Object>> inspectRecord(
            @PathVariable UUID id,
            @AuthenticationPrincipal SecurityUser user,
            HttpServletRequest request) {
        DlqArchiveRecordEntity record = dlqRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "DLQ record not found: " + id));

        String decryptedRaw;
        try {
            decryptedRaw = dlqEvidenceService.readAndDecryptPayload(id);
        } catch (SecurityException se) {
            log.error("Integrity check failed for DLQ record {}: {}", id, se.getMessage());
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Cryptographic integrity check failed for DLQ record: " + se.getMessage());
        } catch (Exception ex) {
            log.error("Decryption failed for DLQ record {}: {}", id, ex.getMessage());
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to decrypt DLQ payload: " + ex.getMessage());
        }

        JsonNode redactedPayload;
        try {
            JsonNode rootNode = objectMapper.readTree(decryptedRaw);
            redactSensitiveKeys(rootNode);
            redactedPayload = rootNode;
        } catch (Exception ex) {
            redactedPayload = objectMapper.valueToTree("[UNPARSEABLE JSON PAYLOAD - OMITTED FOR PRIVACY]");
        }

        if (auditService != null) {
            auditService.recordAuditEvent(
                    "DLQ_MESSAGE_INSPECTED",
                    user != null ? user.getId() : null,
                    "dlq_archive_records",
                    id.toString(),
                    request.getRemoteAddr(),
                    Map.of(
                            "original_message_id", record.getOriginalMessageId() != null ? record.getOriginalMessageId() : "",
                            "payload_sha256", record.getPayloadSha256() != null ? record.getPayloadSha256() : ""
                    )
            );
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("id", record.getId());
        response.put("originalMessageId", record.getOriginalMessageId());
        response.put("payloadSha256", record.getPayloadSha256());
        response.put("redactedPayload", redactedPayload);
        response.put("status", record.getStatus());
        response.put("failureReason", record.getFailureReason());

        return ResponseEntity.ok(response);
    }

    /**
     * Endpoint 9: Replay dead-letter record into transactional outbox. Emits DLQ_MESSAGE_REPLAY_QUEUED.
     */
    @PostMapping("/{id}/replay")
    public ResponseEntity<Map<String, Object>> replayRecord(
            @PathVariable UUID id,
            @RequestBody Map<String, String> body,
            @AuthenticationPrincipal SecurityUser user,
            HttpServletRequest request) {
        String reason = (body != null) ? body.get("reason") : null;
        if (reason == null || reason.trim().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Replay reason is mandatory.");
        }

        UUID userId = user != null ? user.getId() : UUID.randomUUID();
        String username = user != null ? user.getUsername() : "dev_admin";
        String clientIp = request.getRemoteAddr();

        UUID newOutboxId;
        try {
            newOutboxId = dlqEvidenceService.queueReplay(id, userId, username, reason.trim(), clientIp);
        } catch (IllegalStateException ise) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, ise.getMessage());
        } catch (IllegalArgumentException iae) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, iae.getMessage());
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("id", id);
        response.put("status", "REPLAY_QUEUED");
        response.put("newOutboxId", newOutboxId);
        response.put("reason", reason.trim());

        return ResponseEntity.ok(response);
    }

    /**
     * Endpoint 10: Discard dead-letter record with mandatory reason. Emits DLQ_MESSAGE_DISCARDED.
     */
    @PostMapping("/{id}/discard")
    public ResponseEntity<Map<String, Object>> discardRecord(
            @PathVariable UUID id,
            @RequestBody Map<String, String> body,
            @AuthenticationPrincipal SecurityUser user,
            HttpServletRequest request) {
        String reason = (body != null) ? body.get("reason") : null;
        if (reason == null || reason.trim().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Discard reason is mandatory.");
        }

        UUID userId = user != null ? user.getId() : UUID.randomUUID();
        String username = user != null ? user.getUsername() : "dev_admin";
        String clientIp = request.getRemoteAddr();

        try {
            dlqEvidenceService.discardRecord(id, userId, username, reason.trim(), clientIp);
        } catch (IllegalStateException ise) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, ise.getMessage());
        } catch (IllegalArgumentException iae) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, iae.getMessage());
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("id", id);
        response.put("status", "DISCARDED");
        response.put("reason", reason.trim());

        return ResponseEntity.ok(response);
    }

    private void redactSensitiveKeys(JsonNode node) {
        if (node.isObject()) {
            ObjectNode objNode = (ObjectNode) node;
            List<String> fieldNames = new ArrayList<>(objNode.propertyNames());
            for (String field : fieldNames) {
                if (SENSITIVE_KEY_PATTERN.matcher(field).matches()) {
                    objNode.put(field, "[REDACTED]");
                } else {
                    redactSensitiveKeys(objNode.get(field));
                }
            }
        } else if (node.isArray()) {
            ArrayNode arrNode = (ArrayNode) node;
            for (int i = 0; i < arrNode.size(); i++) {
                redactSensitiveKeys(arrNode.get(i));
            }
        }
    }
}
