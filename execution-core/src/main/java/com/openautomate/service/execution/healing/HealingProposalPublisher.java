package com.openautomate.service.execution.healing;

import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.healing.ElementFingerprint;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/**
 * Publisher contract for submitting Self-Healing proposals compatible with Phase 5B
 * (`CreateHealingProposalRequest`) without coupling execution-core to Spring Web/JPA.
 */
public interface HealingProposalPublisher {

    record ProposedHealingRecord(
            String objectId,
            String testCaseId,
            String stepId,
            String executionId,
            LocatorStrategy originalStrategy,
            String originalValue,
            LocatorStrategy proposedStrategy,
            String proposedValue,
            UUID referenceFingerprintId,
            ElementFingerprint candidateFingerprint,
            BigDecimal confidenceScore,
            Map<String, Object> confidenceEvidence,
            String actionRisk,
            String idempotencyKey,
            String objectRevision
    ) {}

    record PublishResult(
            boolean published,
            UUID proposalId,
            String status,
            String errorMessage
    ) {
        public static PublishResult skipped(String reason) {
            return new PublishResult(false, null, "SKIPPED", reason);
        }
    }

    PublishResult publishProposal(ProposedHealingRecord record);

    static HealingProposalPublisher noOp() {
        return record -> PublishResult.skipped("NO_PUBLISHER_CONFIGURED");
    }
}
