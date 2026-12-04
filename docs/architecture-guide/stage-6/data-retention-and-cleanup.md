# Data Retention, Cleanup & Reconciliation

## PostgreSQL
- **Expiration metadata (no scheduled row-purge job verified):** `refresh_tokens`, `execution_heartbeats`, and `cluster_lock_leases` store expiration/heartbeat timestamps checked at read/claim time, without a dedicated `@Scheduled` deletion cron.
- **Scheduled DB purges:** `ClusterNodeRegistryService` purges stale `cluster_nodes` (`0 0 2 * * ?` cron), and `GridExecutionRecoveryService` prunes terminated `execution_workers` older than `workerPruneRetentionDays` (default `7` days).
- **Tamper-protected records:** `audit_logs` and `dlq_archive_records` are protected from silent modification/deletion by database triggers (`trg_prevent_audit_tampering`, `trg_protect_dlq_original_evidence`, `trg_prevent_dlq_deletion`).

## Redis
- **Cache (`6379`):** `allkeys-lru` eviction with explicit TTLs per key pattern.
- **State/PubSub (`6380`):** `noeviction` with AOF `everysec`; ephemeral state keys use explicit TTLs.

## Artifact Filesystem
- Orphaned `.tmp` staging files older than `60m` are cleaned up automatically.
- `ArtifactStorageReconciliationTask` runs every `6h` under `artifact_storage_authority_leadership` / `artifact_reconciliation_claims` to reconcile filesystem objects with `execution_artifacts` rows.
