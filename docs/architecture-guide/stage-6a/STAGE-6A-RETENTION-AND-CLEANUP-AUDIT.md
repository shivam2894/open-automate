# STAGE-6A-RETENTION-AND-CLEANUP-AUDIT

**Finding ID:** `F6-03`  
**Severity:** Medium (Overstated Retention Inference)  
**Classification:** `VERIFIED WITH QUALIFICATION`

## Retention & Cleanup Classification

| Target | Classification | Source Evidence | Actual Behavior |
|---|---|---|---|
| `refresh_tokens` | **Expiration metadata** (no scheduled purge verified) | `V1__init_openautomate_platform.sql` | Stores `expires_at` / `revoked_at` checked at auth validation time; no `@Scheduled` row-deletion job found in `backend/src/main/java`. |
| `execution_heartbeats` | **Expiration metadata** | `V1__init_openautomate_platform.sql` | Stores heartbeat timestamps for sweeper liveness checks (`ActiveExecutionHeartbeatSweeper` `@Scheduled(fixedRate = 3000)`). |
| `cluster_lock_leases` | **Expiration metadata** | `V1__init_openautomate_platform.sql` | Lease `expires_at` is checked/reclaimed on lock acquisition; no separate purge cron. |
| `cluster_nodes` | **Scheduled cleanup (actual deletion)** | `ClusterNodeRegistryService.java` L220, `ClusterNodeJpaRepository.java` L29–30 | `@Scheduled(cron = "${openautomate.cluster.retention-purge-cron:0 0 2 * * ?}")` deletes stale nodes by `lastHeartbeatAt`. |
| `execution_workers` | **Scheduled cleanup (actual deletion)** | `GridExecutionRecoveryService.java` L563, L628 | Prunes terminated workers older than `workerPruneRetentionDays` (default `7` days). |
| `audit_logs` & `dlq_archive_records` | **Protected records** | `V1__init_openautomate_platform.sql` (`trg_prevent_audit_tampering`, `trg_protect_dlq_original_evidence`, `trg_prevent_dlq_deletion`) | Database triggers block silent tampering or deletion. |
| Redis Key Patterns (`6379` vs `6380`) | **TTL / Eviction** | `RedisStateMaintenanceSweeper.java` L44 (`fixedRate = 600000`) | Cache (`6379`) uses `allkeys-lru`; State (`6380`) uses `noeviction` + AOF `everysec` + key TTLs. |
| Artifact `.tmp-*` files | **Scheduled cleanup (actual deletion)** | `GridExecutionRecoveryService.java` L645, L670–674; `OpenAutomateProperties.java` L564 (`tempArtifactRetentionMinutes = 60`) | `maintenanceTaskScheduler` runs every `60s` (`60000ms`) and invokes `storageService.cleanupOrphanedTempFiles(Duration.ofMinutes(60))`. |
| `artifact_reconciliation_claims` | **Scheduled cleanup (6h grace)** | `ArtifactStorageReconciliationTask.java` L33, L58 | `@Scheduled(fixedDelay = 6 * 3600 * 1000, initialDelay = 60 * 1000)` scans `executionsDir` for unreferenced files older than `6h` grace period. |

## Remediation Applied
- Updated `docs/architecture-guide/stage-6/data-retention-and-cleanup.md` to explicitly distinguish expiration metadata (`refresh_tokens`, `execution_heartbeats`, `cluster_lock_leases`) from scheduled deletion jobs (`cluster_nodes`, `execution_workers`, `.tmp-*`, orphan artifacts) and trigger-protected tables (`audit_logs`, `dlq_archive_records`).
