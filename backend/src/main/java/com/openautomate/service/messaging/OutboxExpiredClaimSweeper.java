package com.openautomate.service.messaging;

import com.openautomate.config.StartupReadinessCoordinator;
import com.openautomate.repository.entity.TransactionalOutboxEntity;
import com.openautomate.service.persistence.ArchivalResult;
import com.openautomate.service.persistence.DlqEvidenceService;
import com.openautomate.service.persistence.OutboxInboxPersistenceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Background Expired Claim Sweeper for Transactional Outbox.
 * Implements the 10th-claim-exhaustion Shared Durable Archival Contract
 * conforming strictly to Phase 04 Revision 04D (§4.1, DEP-03-P04-01).
 * <p>
 * Sweeps crashed/stalled in-flight events whose lease expired (attempt_count &gt;= 10),
 * executes non-blocking AES-256-GCM stream encryption to unique claim-token destination paths,
 * and completes fenced multi-CTE database archival.
 */
@Service
public class OutboxExpiredClaimSweeper {

    private static final Logger log = LoggerFactory.getLogger(OutboxExpiredClaimSweeper.class);
    private static final int DEFAULT_BATCH_SIZE = 25;
    private static final int DEFAULT_LEASE_SECONDS = 60;

    private final OutboxInboxPersistenceService persistenceService;
    private final DlqEvidenceService dlqEvidenceService;
    private final String sweeperNodeId;

    @Value("${openautomate.messaging.sweeper-enabled:true}")
    private boolean sweeperEnabled;

    @Autowired(required = false)
    private StartupReadinessCoordinator startupReadinessCoordinator;

    public OutboxExpiredClaimSweeper(OutboxInboxPersistenceService persistenceService,
                                     DlqEvidenceService dlqEvidenceService,
                                     @Value("${openautomate.messaging.sweeper-node-id:${openautomate.messaging.relay-node-id:control-plane-node-1}}") String sweeperNodeId) {
        this.persistenceService = persistenceService;
        this.dlqEvidenceService = dlqEvidenceService;
        this.sweeperNodeId = sweeperNodeId;
    }

    /**
     * Periodic scheduled sweep of expired, exhausted outbox claims.
     * Controlled by configuration property openautomate.messaging.sweeper-enabled.
     */
    @Scheduled(fixedDelayString = "${openautomate.messaging.sweeper-interval-ms:60000}")
    public void scheduledSweep() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return;
        }
        if (!sweeperEnabled) {
            return;
        }
        sweepExpiredClaims(DEFAULT_BATCH_SIZE, DEFAULT_LEASE_SECONDS);
    }

    /**
     * Executes one sweeper pass claiming and archiving exhausted in-flight records.
     * Non-transactional orchestrator: follows the strict 3-phase batch protocol.
     *
     * @param batchSize    maximum number of expired records to claim
     * @param leaseSeconds duration of the sweeper lease
     * @return number of records successfully transitioned to DEAD_LETTER
     */
    public int sweepExpiredClaims(int batchSize, int leaseSeconds) {
        // Phase 1 (Durable Claim & Commit): FOR UPDATE SKIP LOCKED claim committed immediately
        List<TransactionalOutboxEntity> expiredBatch = persistenceService.claimExpiredBatchForSweeper(
                sweeperNodeId, batchSize, leaseSeconds
        );

        if (expiredBatch.isEmpty()) {
            return 0;
        }

        log.info("Outbox expired claim sweeper claimed {} exhausted records on node {}", expiredBatch.size(), sweeperNodeId);
        int archivedCount = 0;

        for (TransactionalOutboxEntity entity : expiredBatch) {
            boolean archived = archiveSingleExpiredRecord(entity);
            if (archived) {
                archivedCount++;
            }
        }

        return archivedCount;
    }

    private boolean archiveSingleExpiredRecord(TransactionalOutboxEntity entity) {
        try {
            // Phase 2 (Non-Blocking Storage I/O): AES-256-GCM stream encryption to unique destination path
            DlqEvidenceService.EncryptedPayloadResult encResult = dlqEvidenceService.encryptAndStorePayload(
                    entity.getId().toString(), entity.getClaimToken(), entity.getPayload()
            );

            // Phase 3 (Conditional Fenced Transition & Pre-Commit Assertion): Programmatic TransactionTemplate
            ArchivalResult result = persistenceService.executeFencedArchivalTransition(
                    entity.getId(), entity.getClaimToken(), sweeperNodeId,
                    "OUTBOX_CLAIM_ATTEMPTS_EXHAUSTED: attempt_count=" + entity.getAttemptCount(),
                    encResult.storagePath(), encResult.payloadSha256(),
                    entity.getReplayedFromDlqRecordId(), "OutboxExpiredClaimSweeper"
            );

            if (result == ArchivalResult.SUCCESS) {
                log.info("Successfully dead-lettered exhausted outbox record {} to DLQ", entity.getId());
                return true;
            } else {
                log.warn("Sweeper archival for record {} was fenced out (lease expired or superseded)", entity.getId());
                return false;
            }

        } catch (Exception ex) {
            log.error("Failed executing sweeper archival for record {}: {}", entity.getId(), ex.getMessage(), ex);
            return false;
        }
    }

    public String getSweeperNodeId() {
        return sweeperNodeId;
    }
}
