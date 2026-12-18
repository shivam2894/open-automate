package com.openautomate.service.healing;

import com.openautomate.dto.healing.CreateHealingProposalRequest;
import com.openautomate.dto.healing.HealingProposalResponse;
import com.openautomate.service.execution.healing.HealingProposalPublisher;

import java.util.Objects;

/**
 * Runtime Phase 5C adapter bridging execution-core's {@link HealingProposalPublisher}
 * to Phase 5B's {@link HealingProposalService#createProposal(String, CreateHealingProposalRequest)}.
 * Preserves project authorization, idempotency, objectRevision, and non-mutation of TestObjects.
 */
public class BackendHealingProposalPublisher implements HealingProposalPublisher {

    private final String projectId;
    private final HealingProposalService healingProposalService;

    public BackendHealingProposalPublisher(String projectId, HealingProposalService healingProposalService) {
        if (projectId == null || projectId.isBlank()) {
            throw new IllegalArgumentException("projectId is required");
        }
        this.projectId = projectId;
        this.healingProposalService = Objects.requireNonNull(healingProposalService, "healingProposalService is required");
    }

    @Override
    public PublishResult publishProposal(ProposedHealingRecord record) {
        if (record == null) {
            return PublishResult.skipped("NULL_PROPOSED_RECORD");
        }
        CreateHealingProposalRequest request = new CreateHealingProposalRequest();
        request.setObjectId(record.objectId());
        request.setTestCaseId(record.testCaseId());
        request.setStepId(record.stepId());
        request.setExecutionId(record.executionId());
        request.setOriginalStrategy(record.originalStrategy());
        request.setOriginalValue(record.originalValue());
        request.setProposedStrategy(record.proposedStrategy());
        request.setProposedValue(record.proposedValue());
        request.setReferenceFingerprintId(record.referenceFingerprintId());
        request.setCandidateFingerprint(record.candidateFingerprint());
        request.setConfidenceScore(record.confidenceScore());
        request.setConfidenceEvidence(record.confidenceEvidence());
        request.setActionRisk(record.actionRisk());
        request.setIdempotencyKey(record.idempotencyKey());
        request.setObjectRevision(record.objectRevision());

        HealingProposalResponse response = healingProposalService.createProposal(projectId, request);
        return new PublishResult(true, response.id(), response.status(), null);
    }
}
