package com.openautomate.service.storage;

import com.openautomate.config.StartupReadinessCoordinator;
import com.openautomate.repository.ArtifactReconciliationClaimJpaRepository;
import com.openautomate.repository.ArtifactUploadLeaseJpaRepository;
import com.openautomate.repository.ExecutionArtifactJpaRepository;
import com.openautomate.repository.entity.ArtifactReconciliationClaimEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Scheduled background orphan reconciliation task.
 * Runs every 6 hours to discover and safely clean unreferenced artifacts older than the 6-hour grace period.
 * Conforms strictly to Phase 06 Revision 06M (§9.4, §9.4.1, DEP-02-P06-01).
 */
@Component
public class ArtifactStorageReconciliationTask {

    private static final Logger log = LoggerFactory.getLogger(ArtifactStorageReconciliationTask.class);
    private static final Duration GRACE_PERIOD = Duration.ofHours(6);

    private final ArtifactStorageAuthorityService storageAuthority;
    private final ExecutionArtifactJpaRepository artifactRepository;
    private final ArtifactUploadLeaseJpaRepository leaseRepository;
    private final ArtifactReconciliationClaimJpaRepository claimRepository;
    private final String nodeId;

    @Autowired(required = false)
    private StartupReadinessCoordinator startupReadinessCoordinator;

    @Autowired
    public ArtifactStorageReconciliationTask(
            ArtifactStorageAuthorityService storageAuthority,
            ExecutionArtifactJpaRepository artifactRepository,
            @Autowired(required = false) ArtifactUploadLeaseJpaRepository leaseRepository,
            @Autowired(required = false) ArtifactReconciliationClaimJpaRepository claimRepository,
            @Value("${openautomate.logging.node-id:control-plane-node-1}") String nodeId) {
        this.storageAuthority = storageAuthority;
        this.artifactRepository = artifactRepository;
        this.leaseRepository = leaseRepository;
        this.claimRepository = claimRepository;
        this.nodeId = nodeId;
    }

    @Scheduled(fixedDelay = 6 * 3600 * 1000, initialDelay = 60 * 1000)
    public void reconcileOrphans() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return;
        }
        log.info("Starting background orphan artifact reconciliation scan...");
        Path executionsDir = storageAuthority.getExecutionsDir();
        if (!Files.exists(executionsDir)) {
            return;
        }

        Instant cutoff = Instant.now().minus(GRACE_PERIOD);

        try (Stream<Path> stream = Files.walk(executionsDir)) {
            stream.filter(Files::isRegularFile)
                  .forEach(path -> {
                      try {
                          Instant lastModified = Files.getLastModifiedTime(path).toInstant();
                          if (lastModified.isBefore(cutoff)) {
                              reconcileSingleArtifact(path);
                          }
                      } catch (Exception ex) {
                          log.warn("Failed checking candidate artifact [{}]: {}", path, ex.getMessage());
                      }
                  });
        } catch (IOException e) {
            log.error("Failed walking executions directory for reconciliation: {}", e.getMessage(), e);
        }
        log.info("Completed background orphan artifact reconciliation scan.");
    }

    @Transactional
    public boolean reconcileSingleArtifact(Path file) {
        Path relative = storageAuthority.getExecutionsDir().relativize(file);
        String storageKey = relative.toString().replace('\\', '/');
        UUID claimId = UUID.randomUUID();

        ArtifactStorageAuthorityService.StorageExclusionLease lease = null;
        try {
            // Step 2: Acquire storage-side exclusion
            lease = storageAuthority.acquireExclusion(
                    storageKey, "RECONCILER", claimId, Duration.ofSeconds(30)
            );
            long fencingToken = lease.fencingToken();

            // Step 3: Register durable reconciliation claim in DB
            if (claimRepository != null) {
                claimRepository.upsertReconciliationClaim(storageKey, claimId, nodeId);
            }

            // Step 4: Revalidate committed artifact metadata
            boolean isCommitted = artifactRepository.existsByStorageKey(storageKey);
            if (isCommitted) {
                log.debug("Artifact [{}] is referenced in execution_artifacts; aborting reconciliation", storageKey);
                abortClaim(storageKey, claimId);
                return false;
            }

            // Step 5: Revalidate active upload leases
            if (leaseRepository != null) {
                boolean hasActiveLease = leaseRepository.findActiveLeaseForStorageKey(storageKey, Instant.now()).isPresent();
                if (hasActiveLease) {
                    log.debug("Artifact [{}] has active upload lease; aborting reconciliation", storageKey);
                    abortClaim(storageKey, claimId);
                    return false;
                }
            }

            // Step 6: Fenced physical unlink via Storage Authority
            boolean unlinked = storageAuthority.executeUnlink(storageKey, fencingToken);

            // Step 7: Record durable completion
            if (claimRepository != null && unlinked) {
                claimRepository.findById(storageKey).ifPresent(c -> {
                    c.setStatus("COMPLETED");
                    c.setCompletedAt(Instant.now());
                    claimRepository.save(c);
                });
            }

            return unlinked;
        } catch (Exception ex) {
            log.error("Reconciliation failed for storageKey [{}]: {}", storageKey, ex.getMessage(), ex);
            abortClaim(storageKey, claimId);
            return false;
        } finally {
            if (lease != null) {
                storageAuthority.releaseExclusion(storageKey, lease.fencingToken());
            }
        }
    }

    private void abortClaim(String storageKey, UUID claimId) {
        if (claimRepository != null) {
            try {
                claimRepository.findById(storageKey).ifPresent(c -> {
                    if (claimId.equals(c.getClaimId()) && "CLAIMED".equals(c.getStatus())) {
                        c.setStatus("ABORTED");
                        claimRepository.save(c);
                    }
                });
            } catch (Exception ex) {
                log.warn("Failed to mark claim ABORTED for [{}]: {}", storageKey, ex.getMessage());
            }
        }
    }
}

