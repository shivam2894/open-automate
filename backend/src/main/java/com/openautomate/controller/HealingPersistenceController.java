package com.openautomate.controller;

import com.openautomate.dto.healing.CreateHealingProposalRequest;
import com.openautomate.dto.healing.ElementFingerprintResponse;
import com.openautomate.dto.healing.HealingProposalResponse;
import com.openautomate.dto.healing.ResolveHealingProposalRequest;
import com.openautomate.dto.healing.UpsertFingerprintRequest;
import com.openautomate.service.healing.ElementFingerprintService;
import com.openautomate.service.healing.HealingProposalService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/healing")
public class HealingPersistenceController {

    private final ElementFingerprintService fingerprintService;
    private final HealingProposalService proposalService;

    public HealingPersistenceController(
            ElementFingerprintService fingerprintService,
            HealingProposalService proposalService
    ) {
        this.fingerprintService = fingerprintService;
        this.proposalService = proposalService;
    }

    @PutMapping("/fingerprints")
    public ResponseEntity<ElementFingerprintResponse> upsertFingerprint(
            @PathVariable String projectId,
            @Valid @RequestBody UpsertFingerprintRequest request
    ) {
        return ResponseEntity.ok(fingerprintService.upsertFingerprint(projectId, request));
    }

    @GetMapping("/fingerprints/object/{objectId}")
    public ResponseEntity<ElementFingerprintResponse> getActiveFingerprint(
            @PathVariable String projectId,
            @PathVariable String objectId
    ) {
        return ResponseEntity.ok(fingerprintService.getActiveFingerprint(projectId, objectId));
    }

    @GetMapping("/fingerprints/object/{objectId}/history")
    public ResponseEntity<Page<ElementFingerprintResponse>> listFingerprintHistory(
            @PathVariable String projectId,
            @PathVariable String objectId,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(fingerprintService.listFingerprintsForObject(projectId, objectId, pageable));
    }

    @GetMapping("/fingerprints/{fingerprintId}")
    public ResponseEntity<ElementFingerprintResponse> getFingerprintById(
            @PathVariable String projectId,
            @PathVariable UUID fingerprintId
    ) {
        return ResponseEntity.ok(fingerprintService.getFingerprintById(projectId, fingerprintId));
    }

    @PostMapping("/fingerprints/object/{objectId}/supersede")
    public ResponseEntity<Void> supersedeActiveFingerprint(
            @PathVariable String projectId,
            @PathVariable String objectId
    ) {
        fingerprintService.supersedeActiveFingerprint(projectId, objectId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/proposals")
    public ResponseEntity<HealingProposalResponse> createProposal(
            @PathVariable String projectId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateHealingProposalRequest request
    ) {
        if ((request.getIdempotencyKey() == null || request.getIdempotencyKey().isBlank())
                && idempotencyKey != null && !idempotencyKey.isBlank()) {
            request.setIdempotencyKey(idempotencyKey.trim());
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(proposalService.createProposal(projectId, request));
    }

    @GetMapping("/proposals/summary")
    public ResponseEntity<com.openautomate.dto.healing.HealingProposalSummaryResponse> getProposalSummary(
            @PathVariable String projectId
    ) {
        return ResponseEntity.ok(proposalService.getProposalSummary(projectId));
    }

    @GetMapping("/proposals")
    public ResponseEntity<Page<HealingProposalResponse>> listProposals(
            @PathVariable String projectId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String objectId,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(proposalService.listProposals(projectId, status, objectId, pageable));
    }

    @GetMapping("/proposals/{proposalId}")
    public ResponseEntity<HealingProposalResponse> getProposal(
            @PathVariable String projectId,
            @PathVariable UUID proposalId
    ) {
        return ResponseEntity.ok(proposalService.getProposal(projectId, proposalId));
    }

    @PostMapping("/proposals/{proposalId}/approve")
    public ResponseEntity<HealingProposalResponse> approveProposal(
            @PathVariable String projectId,
            @PathVariable UUID proposalId,
            @RequestBody(required = false) @Valid ResolveHealingProposalRequest request
    ) {
        return ResponseEntity.ok(proposalService.approveProposal(projectId, proposalId, request));
    }

    @PostMapping("/proposals/{proposalId}/reject")
    public ResponseEntity<HealingProposalResponse> rejectProposal(
            @PathVariable String projectId,
            @PathVariable UUID proposalId,
            @RequestBody(required = false) @Valid ResolveHealingProposalRequest request
    ) {
        return ResponseEntity.ok(proposalService.rejectProposal(projectId, proposalId, request));
    }

    @PostMapping("/proposals/object/{objectId}/supersede")
    public ResponseEntity<Map<String, Integer>> supersedeForObject(
            @PathVariable String projectId,
            @PathVariable String objectId,
            @RequestParam(required = false) String reason
    ) {
        int count = proposalService.supersedeProposalsForObject(projectId, objectId, reason);
        return ResponseEntity.ok(Map.of("supersededCount", count));
    }
}
