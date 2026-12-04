# Entity, Repository & Query Mapping

## JPA Coverage
- **40 / 40** Flyway tables map 1-to-1 to `@Entity` classes under `backend/src/main/java/com/openautomate/repository/entity/`.
- **40 / 40** entities have corresponding `JpaRepository` interfaces under `backend/src/main/java/com/openautomate/repository/`.
- Hibernate runs with `spring.jpa.hibernate.ddl-auto: validate` and `spring.jpa.open-in-view: false`.

## Direct JdbcTemplate / NamedParameterJdbcTemplate Services
9 backend services issue explicit SQL via `JdbcTemplate` / `NamedParameterJdbcTemplate` for lock-ordered claims, advisory locks, and high-throughput batch writes:
- `ExecutionDispatchService` / `WorkerAssignmentService` (`FOR UPDATE SKIP LOCKED`)
- `ActiveExecutionHeartbeatSweeper` (`clock_timestamp()` stale-heartbeat sweep)
- `ClusterLockService` (`cluster_lock_leases` / `pg_advisory_lock`)
- `OutboxRelayService` & `ControlPlaneInboxConsumer` (transactional outbox & idempotent inbox)
- `ArtifactUploadLeaseService` & `ArtifactStorageReconciliationTask`
- `ConcurrencyReservationService`

## Deterministic 7-Tier Lock Ordering
1. `concurrency_reservations`
2. `suite_executions`
3. `suite_test_case_executions`
4. `executions`
5. `execution_worker_assignments`
6. `execution_workers`
7. `worker_session_leases`
