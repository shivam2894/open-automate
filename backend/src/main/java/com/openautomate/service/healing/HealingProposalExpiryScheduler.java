package com.openautomate.service.healing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Bounded, multi-instance safe (FOR UPDATE SKIP LOCKED) expiry sweep for pending healing proposals.
 */
@Component
@ConditionalOnProperty(
        name = "openautomate.scheduling.background-tasks-enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class HealingProposalExpiryScheduler {

    private static final Logger log = LoggerFactory.getLogger(HealingProposalExpiryScheduler.class);

    private final HealingProposalService proposalService;
    private final int batchSize;

    public HealingProposalExpiryScheduler(
            HealingProposalService proposalService,
            @Value("${openautomate.healing.expiry-batch-size:100}") int batchSize
    ) {
        this.proposalService = proposalService;
        this.batchSize = Math.max(1, batchSize);
    }

    @Scheduled(fixedDelayString = "${openautomate.healing.expiry-sweep-interval-ms:3600000}")
    public void sweepExpiredProposals() {
        try {
            int expired = proposalService.expirePendingProposalsBatch(batchSize);
            if (expired > 0) {
                log.info("Expired {} pending locator healing proposal(s)", expired);
            }
        } catch (Exception ex) {
            log.warn("Healing proposal expiry sweep failed: {}", ex.getMessage());
        }
    }
}
