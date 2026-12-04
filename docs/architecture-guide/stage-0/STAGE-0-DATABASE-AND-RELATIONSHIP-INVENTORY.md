# Stage 0 — Database, Redis & Storage Inventory

**Flyway Migration Sequence (`backend/src/main/resources/db/migration/`):**
- **1 migration file:** `V1__init_openautomate_platform.sql`
- **40 SQL tables** created in `V1__init_openautomate_platform.sql`
- **40 JPA `@Entity` classes** in `backend/src/main/java/com/openautomate/repository/entity/` (1:1 mapping verified; 0 orphan tables, 0 orphan entities).

---

## 1. Complete Table & Entity Inventory (SQL-Verified PKs & FKs)

| Table Name (V1) | JPA Entity | Primary Key | SQL Foreign Keys (`REFERENCES`) | Domain |
|---|---|---|---|---|
| `users` | `UserEntity` | `id` | None | Identity & Auth |
| `user_platform_roles` | `UserPlatformRoleEntity` | `(user_id, role)` | `users(id)` | Identity & Auth |
| `platform_bootstrap_state` | `PlatformBootstrapStateEntity` | `id` | `users(id)` | Identity & Auth |
| `dev_admin_transfer_history` | `DevAdminTransferHistoryEntity` | `id` | `users(id)` (×3) | Identity & Auth |
| `ip_lockout_records` | `IpLockoutRecordEntity` | `ip_address` | None | Security |
| `security_audit_events` | `SecurityAuditEventEntity` | `id` | `users(id)` | Security |
| `projects` | `ProjectEntity` | `id` | `users(id)` | Projects |
| `project_memberships` | `ProjectMembershipEntity` | `id` | `projects(id)`, `users(id)` | Projects |
| `project_git_credentials` | `ProjectGitCredentialEntity` | `project_id` | `projects(id)` | Projects / Git |
| `service_accounts` | `ServiceAccountEntity` | `id` | `projects(id)`, `users(id)` | Auth / Projects |
| `api_tokens` | `ApiTokenEntity` | `id` | `users(id)` (×3), `service_accounts(id)`, `api_tokens(id)` | Auth / Tokens |
| `project_concurrency_quotas` | `ProjectConcurrencyQuotaEntity` | `project_id` | `projects(id)` | Quotas |
| `suite_executions` | `SuiteExecutionEntity` | `id` | `projects(id)`, `users(id)` (×2) | Suites |
| `suite_schedules` | `SuiteScheduleEntity` | `id` | `projects(id)`, `users(id)`, `service_accounts(id)` | Scheduling |
| `executions` | `ExecutionEntity` | `id` | `projects(id)`, `executions(id)`, `users(id)` (×2), `suite_executions(id, project_id)` | Execution |
| `suite_test_case_executions` | `SuiteTestCaseExecutionEntity` | `id` | `projects(id)`, `suite_executions(id, project_id)`, `executions(id, project_id)` | Suites |
| `execution_workers` | `ExecutionWorkerEntity` | `(worker_id, worker_incarnation_id)` | None | Grid Workers |
| `execution_worker_capabilities` | `WorkerCapabilityEntity` | `id` | `execution_workers(worker_id, worker_incarnation_id)` | Grid Workers |
| `execution_worker_assignments` | `ExecutionWorkerAssignmentEntity` | `assignment_id` | `executions(id)`, `execution_workers(worker_id, worker_incarnation_id)` | Grid Dispatch |
| `execution_dispatch_queue` | `ExecutionDispatchQueueEntity` | `queue_id` | `executions(id)`, `projects(id)` | Grid Dispatch |
| `concurrency_reservations` | `ConcurrencyReservationEntity` | `id` | `projects(id)`, `suite_executions(id, project_id)`, `executions(id, project_id)`, `execution_worker_assignments(assignment_id, execution_id, worker_incarnation_id, claim_generation)` | Quotas / Fencing |
| `worker_session_leases` | `WorkerSessionLeaseEntity` | `session_id` | `projects(id)`, `execution_workers(worker_id, worker_incarnation_id)`, `suite_executions(id, project_id)` | Grid Affinity |
| `step_execution_results` | `StepExecutionResultEntity` | `invocation_id` | `executions(id)`, `step_execution_results(invocation_id)` | Execution Results |
| `step_locator_attempts` | `StepLocatorAttemptEntity` | `id` | `step_execution_results(invocation_id)` | Execution Results |
| `execution_artifacts` | `ExecutionArtifactEntity` | `id` | `executions(id)`, `step_execution_results(invocation_id)`, `execution_worker_assignments(assignment_id)` | Artifacts |
| `imported_traces` | `ImportedTraceEntity` | `id` | `projects(id)`, `users(id)` (×2) | Trace Viewer |
| `datasets` | `DatasetEntity` | `id` | `projects(id)`, `users(id)` (×2) | Data Manager |
| `dataset_variable_mappings` | `DatasetVariableMappingEntity` | `id` | `projects(id)`, `users(id)`, `datasets(id, project_id)` | Data Manager |
| `dataset_execution_snapshots` | `DatasetExecutionSnapshotEntity` | `id` | `executions(id)`, `datasets(id)` | Data Manager |
| `cluster_nodes` | `ClusterNodeEntity` | `node_id` | None | Clustering |
| `scheduler_leases` | `SchedulerLeaseEntity` | `name` | `cluster_nodes(node_id)` | Clustering |
| `dlq_archive_records` | `DlqArchiveRecordEntity` | `id` | `users(id)` (×2) | Messaging / DLQ |
| `transactional_outbox` | `TransactionalOutboxEntity` | `id` | `dlq_archive_records(id)` | Messaging / Outbox |
| `inbox_consumed_events` | `InboxConsumedEventEntity` | `(message_id, consumer_name)` | None | Messaging / Inbox |
| `infrastructure_incidents` | `InfrastructureIncidentEntity` | `id` | `users(id)` (×2) | Incidents |
| `artifact_storage_authority_leadership` | `ArtifactStorageAuthorityLeadershipEntity` | `singleton_id` | None | Storage Coord |
| `artifact_storage_coordination` | `ArtifactStorageCoordinationEntity` | `storage_key` | None | Storage Coord |
| `artifact_upload_leases` | `ArtifactUploadLeaseEntity` | `lease_id` | `executions(id)` | Storage Coord |
| `artifact_reconciliation_claims` | `ArtifactReconciliationClaimEntity` | `storage_key` | None | Storage Coord |
| `system_deployment_configuration` | `SystemDeploymentConfigurationEntity` | `id` | None | Platform Config |

*(Note: Individual `CREATE INDEX` statements in `V1__init_openautomate_platform.sql` are verified to exist in the 112 KB migration file; exact index-by-index enumeration will be parsed programmatically in Stage 0/Stage 4 metadata generation.)*

---

## 2. Redis Architecture & Keyspaces

- **`openautomate-redis-cache`** (`redis:7.2-alpine`, port `6379`, ephemeral cache):
  - `openautomate:cache:object:{projectId}:{gitCommitSha}:{objectId}` (`RedisCacheFencingService`)
  - `openautomate:cache:git:tree:{projectId}:{gitCommitSha}` (`RedisCacheFencingService`)
  - `openautomate:cache:project:{projectId}` (`RedisCacheFencingService`)
- **`openautomate-redis-state`** (`redis:7.2-alpine`, port `6380`, persistent bind volume `redis-state-data`, `noeviction` semantics):
  - `openautomate:state:ratelimit:ip:*`, `:account:*`, `:project:*` (`DistributedRateLimiterService`)
  - `openautomate:state:auth:epoch:*` (`SessionRevocationCacheService`)
  - `openautomate:state:execution:snapshot:{executionId}` (`ExecutionSnapshotService`, `SNAPSHOT_TTL = 24h`, monotonic `sequenceWatermark`, unlinked on terminal finalization)
  - `openautomate:pubsub:execution:{executionId}` (`ExecutionPubSubBridge` & `StompSubscriptionBarrierManager`)

---

## 3. Filesystem Storage (`/data/open-automate/`)

- **Projects & Git Workspaces**: `/data/open-automate/projects` (`projects-data` volume), managed by `ProjectFilesystemService` & `ProjectGitController`.
- **Execution Artifacts**: `/data/open-automate/artifacts` (`artifacts-data` volume), written by `GridArtifactService` / `ExecutionService`, cleaned of `.tmp-*` orphans by `GridExecutionRecoveryService`.
