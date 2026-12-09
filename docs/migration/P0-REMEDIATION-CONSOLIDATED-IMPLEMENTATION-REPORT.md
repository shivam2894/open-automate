# OpenAutomate — Consolidated P0 Remediation & Pre-Deployment Qualification Report

> **Document Status**: Post-Remediation Implementation & Verification Report (`Phase 11 Revision 11B`)  
> **Scope**: Consolidated resolution of Revision 11A blockers (`BLK-01`–`BLK-09`), live 18-container Docker Compose E2E & failure-recovery integration fixes, and the **Spring Data JPA Class Initialization Stall / OpenJDK 21 Virtual Thread Scheduler Investigation**.  
> **Target Environment Compliance**: All changes verified locally against isolated PostgreSQL `18.3-alpine`, RabbitMQ `3.13-management-alpine`, Redis Cache (`6379`) & State (`6380`), `mcr.microsoft.com/playwright/java:v1.49.0-noble`, and an 18-container Docker Compose stack (`docker/docker-compose.yml` + `docker/docker-compose.mac-dev.yml`). AlmaLinux 10 (`egov-oam.pune.cdac.in`) and running `jenkins` container remained untouched.

---

## 1. Docker Compose Topology & Runtime Manifests (`BLK-01`, `BLK-09`)

- **`docker/docker-compose.yml`**: Canonical 18-container stack (`openautomate-nginx`, `openautomate-control-plane`, `openautomate-worker-1..3`, `openautomate-postgres`, `openautomate-rabbitmq`, `openautomate-redis-cache`, `openautomate-redis-state`, `openautomate-prometheus`, `openautomate-grafana`, `openautomate-loki`, `openautomate-tempo`, `openautomate-alloy`, `openautomate-alertmanager`, `openautomate-postgres-exporter`, `openautomate-redis-cache-exporter`, `openautomate-redis-state-exporter`) across 8 isolated bridge networks.
- **`docker/docker-compose.mac-dev.yml`**: Isolated Mac/Docker Desktop override (non-destructive; never weakens `docker/docker-compose.yml`).
- **Linux Interface & Container Runtime Corrections Applied During Live Qualification**:
  - Shortened `worker-egress-net` bridge name from `br-worker-egress` (`16` chars > Linux `IFNAMSIZ=15`) to **`br-wrk-egress`** (`13` chars).
  - Updated PostgreSQL 18 volume mount target to `/var/lib/postgresql` (`postgres:18.3-alpine` image volume root, fixing `mkdir: Permission denied` under UID `70:70`).
  - Upgraded `openautomate-postgres-exporter` from `v0.15.0` to **`v0.17.1`** for PG `18.3` compatibility (`pg_stat_bgwriter` column alignment).
  - Added `uid=101,gid=101,mode=0755` to `openautomate-nginx` tmpfs mounts (`/var/cache/nginx`, `/run`, `/tmp`).
  - Configured `openautomate-alloy` WAL tmpfs at `/tmp/alloy` (`uid=10001,gid=10001,mode=0755`, `--storage.path=/tmp/alloy`).
  - Tuned `openautomate-rabbitmq` healthcheck (`timeout: 15s`, `start_period: 35s`).
  - Reconciled Prometheus (`docker/observability/prometheus/prometheus.yml`), Alloy (`docker/observability/alloy/config.alloy`), Loki, Tempo, and Alertmanager webhook configurations.

---

## 2. Java 21 Non-Root Dockerfiles & Playwright Alignment (`BLK-02`, `BLK-03`)

- **`docker/Dockerfile.control-plane`**: Upgraded builder/runtime to `maven:3.9-eclipse-temurin-21` -> `eclipse-temurin:21-jre-jammy`, removed Playwright and Node.js SPA build stages, packages `ROOT.war` -> `/app/openautomate-control-plane.war`, runs strictly as `USER 10001:10001` with `dumb-init`.
- **`docker/Dockerfile.worker`**: Upgraded builder to JDK 21 (`maven:3.9-eclipse-temurin-21`), aligned runtime base image with `pom.xml` on `mcr.microsoft.com/playwright/java:v1.49.0-noble`, runs as `USER 10001:10001` with `dumb-init`, enforces `/tmp/worker-heartbeat.alive` healthcheck, and pre-extracts the Playwright Node driver bundle to `/opt/openautomate/worker/playwright-driver` (`-Dplaywright.cli.dir=/opt/openautomate/worker/playwright-driver`) so workers run under `read_only: true` and `noexec` `/tmp` tmpfs mounts.
- **Worker Capabilities & Communication (`WorkerApplication.java`, `WorkerCapabilityDetector.java`)**:
  - Excluded `RabbitAutoConfiguration` in `WorkerApplication` so workers communicate strictly via outbound HTTPS polling (`/api/v1/grid/...`).
  - Bounded browser probe launches via `.setTimeout(10_000)` in `WorkerCapabilityDetector.isBrowserExecutable`, preventing hardened-container Firefox SWGL failures from blocking startup for `180s` while keeping Chromium (`130.0.6723.58` rev `1148`) and WebKit (`18.0` rev `2104`) `ONLINE`.

---

## 3. PostgreSQL Least-Privilege Roles & Controlled `ROLE_DEV_ADMIN` Bootstrap (`BLK-04`, `BLK-05`)

- **`docker/postgres/init/01-init-identities.sh`**: Idempotent pre-Flyway initialization script creating `openautomate_admin` (`NOLOGIN`), `openautomate_recovery` (`NOLOGIN`), `openautomate_migrator` (`LOGIN INHERIT`, `GRANT openautomate_admin ... WITH SET TRUE`), `openautomate_app` (`LOGIN NOINHERIT`), and `openautomate_exporter` (`LOGIN`, `pg_monitor`).
- **Active Flyway Chain (`V1`–`V11`)**:
  - `V9__controlled_dev_admin_bootstrap_proc.sql` & `V10__audit_fk_and_recovery_indexes.sql`: Controlled bootstrap state procedures, audit foreign keys, and recovery indexes.
  - `V11__fix_serialize_dev_admin_mutations_security_definer.sql`: `ALTER FUNCTION openautomate_system.serialize_dev_admin_mutations() SECURITY DEFINER SET search_path = pg_catalog, pg_temp;`, resolving `SQLSTATE 42501 permission denied for table platform_bootstrap_state` when runtime `openautomate_app` inserts into `user_platform_roles`.
- **`DevAdminBootstrapService.java`**: Supports env-driven initial `ROLE_DEV_ADMIN` provisioning on `ApplicationReadyEvent` (`@Order(20)`) and one-time secret-gated REST bootstrap (`POST /api/v1/auth/bootstrap-dev-admin`), removing `@Transactional` from the startup listener method itself so internal transactional boundaries execute cleanly inside `PlatformBootstrapStateService`.

---

## 4. Nginx Edge Gateway, Actuator Isolation & Security Config (`BLK-08`, `BLK-09`)

- **`docker/nginx/conf.d/default.conf`**:
  - Aligned Grafana `auth_request` header mapping to `$upstream_http_x_auth_user` (matching `AuthController`).
  - Changed `proxy_pass http://grafana_backend/;` to `proxy_pass http://grafana_backend;` (`GF_SERVER_SERVE_FROM_SUB_PATH=true` compatibility).
  - Kept `/api/v1/incidents/webhook` and `/actuator/prometheus` blocked externally (`403 Forbidden`).
- **`backend/src/main/java/com/openautomate/config/SecurityConfig.java`**:
  - Restricted unauthenticated `GET /actuator/prometheus` access strictly to internal `management.server.port` (`managementServerPort > 0 && request.getLocalPort() == managementServerPort`, port `8081` on `management-net`). External `8080`/`443` ingress returns `403`.

---

## 5. Control Plane Grid & Worker Integration Fixes (`BLK-07`)

- **`WorkerRegistryService.java` (lines 140–145)**: Switched `workerRepository.save(workerEntity)` to `saveAndFlush(workerEntity)` and added `capabilityRepository.flush()` immediately after `deleteByWorkerIdAndWorkerIncarnationId(workerId, incarnationId)`, eliminating `uq_worker_capability` `SQLSTATE 23505` duplicate-key failures when running workers re-register after Control Plane restarts. Updated `WorkerRegistryServiceTest.testRegisterWorker` (lines 106–116) to verify `saveAndFlush`, capability deletion, and `flush()`.
- **`ExecutionDispatchService.java` (lines 264–285)**: Generated `assignmentId` before persisting `ExecutionEntity` and called `execution.setCurrentAssignmentId(assignmentId)`, resolving HTTP `409` mismatches in `CanonicalExecutionCoordinationService.confirmExecutionStart`.
- **`AssignmentRejectRequestDto.java`**: Changed primitive `retryable` to `Boolean = Boolean.TRUE` with `@JsonAlias("requeue")` and null-safe accessors/setters for Jackson 3 `FAIL_ON_NULL_FOR_PRIMITIVES` compatibility.
- **Test Isolation Fixes**: Updated `ProjectOwnershipConstraintIntegrationTest.java` (line 74) to `.isIn("openautomate_test", "openautomate_p03_test")` matching `DevDatabaseMigrationVerificationTest.java`.

---

## 6. Frontend TypeScript & Build Remediation (`BLK-06`)

- Resolved pre-existing `TS6133` unused symbol errors in `frontend/src/pages/admin/DlqRecordsPage.tsx` and `IncidentsPage.tsx`.
- Post-edit verification (`frontend/`): `npx tsc --noEmit` exits `0`, `npm test -- --run` passes **`49` files / `400` tests**, and `npm run build` (`tsc && vite build`) builds cleanly in `7.44s`.

---

## 7. Investigation: Spring Data JPA Class Initialization Stall, OpenJDK 21 Virtual Threads & Background Scheduler Activation

### 7.1 Root Cause Established from Thread Dumps & JVM Inspection
During integration testing with `spring.threads.virtual.enabled=true` and Mockito/ByteBuddy (`@MockitoSpyBean`) instrumentation:
1. **`JpaQueryExecution.<clinit>` / `BuiltinClassLoader` Contention**:
   - Observed directly in pre-fix thread dump: `"main"` (elapsed `1523.34s`) held the `BuiltinClassLoader` / class initialization path at `org.springframework.data.jpa.repository.query.JpaQueryExecution.<clinit>(JpaQueryExecution.java:81)` while calling `userPlatformRoleRepository.existsByRole(...)` from `DevAdminBootstrapService.tryStartupBootstrapFromEnvironment`.
   - Concurrently, platform scheduler threads **`"recovery-sched-1"`** and **`"recovery-sched-2"`** (`elapsed=1494.17s`) fired prematurely during startup and blocked in `AbstractJpaQuery.lambda$1` waiting on the class initialization monitors for **`JpaQueryExecution`** and **`JpaQueryExecution$CollectionExecution`**.
2. **OpenJDK 21 Virtual Thread Carrier / JVMTI & `-Djdk.tracePinnedThreads=full` Stalls**:
   - Carrier threads **`"ForkJoinPool-1-worker-1"`..`"-3"`** (`elapsed=1494.24s`, `~7.8s–8.0s` CPU) were trapped inside `java.lang.VirtualThread.notifyJvmtiMount` during class-loading/ByteBuddy agent safepoints.
   - Pre-existing Maven JVM flag `-Djdk.tracePinnedThreads=full` combined with `synchronized` monitors on DB-touching scheduled paths amplified carrier pinning and caused Maven Surefire `ForkedBooter` shutdown timeouts (`Exit Code 131`).

### 7.2 Source-Level Fixes Implemented
- **`pom.xml` / `backend/pom.xml`**: Removed `-Djdk.tracePinnedThreads=full` from Maven test JVM arguments.
- **`StartupReadinessCoordinator.java` (lines 1–56)**: Added `@Component` gating background schedulers (`isBackgroundSchedulingAllowed()` checks `backgroundTasksEnabled && applicationReady.get()`), flipping `applicationReady` to `true` only inside `@EventListener(ApplicationReadyEvent.class)` at **`@Order(Ordered.LOWEST_PRECEDENCE)`** — strictly after all startup bootstrap listeners (e.g., `DevAdminBootstrapService` at `@Order(20)`) finish initializing JPA proxies and bootstrapping data.
- **Universal `@Scheduled` Gating (`19` scheduled methods across `15` services)**: Guarded every `@Scheduled` entry point via `if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) return;`, including splitting `ActiveExecutionHeartbeatSweeper.scheduledSweepActiveSubscriptions()` (`@Scheduled`, gated) from direct test method `sweepActiveSubscriptions()`.
- **`OpenAutomateSchedulerConfiguration.java`**: Explicitly separated virtual-thread default scheduling (`SimpleAsyncTaskScheduler`, `default-sched-virt-`, 30s termination timeout) from bounded platform pools (`recoveryTaskScheduler` `recovery-sched-` pool 4, `maintenanceTaskScheduler` `maint-sched-` pool 2).
- **`ReentrantLock` Conversion**: Replaced `synchronized` monitors on virtual-thread/DB pollers (such as `WorkerGridMetricsService.telemetryLock` and `ClusterNodeRegistryService.lifecycleLock`) with `java.util.concurrent.locks.ReentrantLock`.

### 7.3 Post-Fix Verification Evidence
- **`ProductionStartupSchedulerActivationIntegrationTest.java`**: Enables production-mode `openautomate.scheduling.background-tasks-enabled=true` and `openautomate.dev-admin.bootstrap.startup-enabled=true` with `@MockitoSpyBean` on both `GridExecutionRecoveryService` (platform `recovery-sched-`) and `WorkerGridMetricsService` (virtual-thread scheduled), asserts both execute post-`ApplicationReadyEvent`, asserts `ThreadMXBean.findDeadlockedThreads() == null`, and asserts `0` threads waiting/blocked in `VirtualThread.notifyJvmti...` or `JpaQueryExecution`.
- **Live `jcmd Thread.print -l` Post-Fix Dump**: Showed `0` stalled `recovery-sched`, `ForkJoinPool`, or `JpaQueryExecution` frames, `0` non-idle PostgreSQL transactions, and `0` Surefire dump files across the full `1581`-test Maven reactor run.

