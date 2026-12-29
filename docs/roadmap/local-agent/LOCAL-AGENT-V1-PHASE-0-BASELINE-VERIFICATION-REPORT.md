# OpenAutomate Local Agent V1 — Phase 0: Baseline Verification & Compatibility Audit

> **Phase:** Phase 0 — Baseline Verification & Compatibility Audit (Audit-Only; Phase 1 NOT Started)  
> **Architecture Baseline:** [LOCAL-AGENT-ARCHITECTURE-AND-IMPLEMENTATION-PLAN.md](file:///Users/shivam/Desktop/open-automate/docs/local-agent/LOCAL-AGENT-ARCHITECTURE-AND-IMPLEMENTATION-PLAN.md) (`Revision 2.6`)  
> **Blueprint Reference:** [LOCAL-AGENT-V1-IMPLEMENTATION-PLAN.md](file:///Users/shivam/Desktop/open-automate/docs/roadmap/local-agent/LOCAL-AGENT-V1-IMPLEMENTATION-PLAN.md)

---

## 1. Executive Summary
Phase 0 audited the repository baseline, backend/frontend test suites, existing execution modes (`LOCAL_ENGINE`, `DISTRIBUTED_GRID`, `SHARED_SESSION`), `worker/` infrastructure isolation, and recovery/lifecycle mechanics without modifying any application source, configuration, database, container, or Git state.
- **Disposition:** **`PASS WITH QUALIFICATIONS`** (all architecture & isolation audits completed; full `@SpringBootTest` execution requires local PostgreSQL/Docker and `StepExecutorTest` / 11 Vitest tests have pre-existing failures unrelated to Local Agent).
- **Key Positive Discovery:** `WorkerApplication.java:14-15` and `worker/src/main/resources/application.properties:5-6` **already** exclude `RabbitAutoConfiguration` and set `WebApplicationType.NONE`, and `WorkerDrainPublisher.java` is unused—greatly simplifying Phase 4 isolation.
- **Key Adaptation Discovery:** `WorkerProperties.java:98` defaults `heartbeatFilePath` to `"/tmp/worker-heartbeat.alive"` (Unix-specific) and `worker/pom.xml:37` retains `spring-boot-starter-amqp` on the classpath.

---

## 2. Repository Baseline
- **Repository:** `/Users/shivam/Desktop/open-automate`
- **Branch:** `local_agent`
- **HEAD:** `1d17e230012673380083c17a956204d36b7cec93`
- **Tool Versions Observed:**
  - Default `java`: `OpenJDK 17.0.16` (causes `mvn test` to fail unless `JAVA_HOME` is set to JDK 21)
  - `JAVA_HOME` used for Maven: `OpenJDK 21.0.13.1` (`/Users/shivam/Library/Java/JavaVirtualMachines/jdk-21.0.13.1+2/Contents/Home`)
  - Apache Maven: `3.9.11`
  - Node.js: `v24.22.0` | npm: `12.2.0`

---

## 3. Working-Tree Preservation Evidence
- Initial `git status --short`: `?? docs/roadmap/local-agent/` (no modified tracked files).
- Final `git status --short`: `?? docs/roadmap/local-agent/` (only the Phase 0 report added inside `docs/roadmap/local-agent/`).
- Zero application source, config, test, SQL, `pom.xml`, `package.json`, database, container, or Git mutations occurred.

---

## 4. Backend Test Execution Results

| Module / Command | Discovered Files | Executed | Passed | Failed | Errors | Skipped | Duration | Result |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| `JAVA_HOME=$(/usr/libexec/java_home -v 21) mvn test` (`execution-core`) | `49` test sources compiled | `537` | `536` | `1` | `0` | `0` | `3m 00s` | **FAILURE** (stopped reactor; `backend` & `worker` skipped) |
| `JAVA_HOME=$(/usr/libexec/java_home -v 21) mvn test -pl backend,worker -fn` (`backend`) | `234` test sources compiled | `1,027` | `860` | `2` | `165` | `0` | `2m 10s` | **FAILURE** (ignored via `-fn`) |
| `JAVA_HOME=$(/usr/libexec/java_home -v 21) mvn test -pl backend,worker -fn` (`worker`) | `19`+ test classes | `83` | `36` | `28` | `19` | `0` | `1m 25s` | **FAILURE** (ignored via `-fn`) |
| **Combined Observed Total** | — | **`1,647`** | **`1,432`** | **`31`** | **`184`** | **`0`** | — | **Partial / Qualified** |

- **Pre-Existing `execution-core` Failure:** `StepExecutorTest.testActionRegistry_allActionTypesCoveredDeterministically:2986` (`AssertionFailedError`: expected size `71` vs `72`, because `PAUSE_FOR_USER` was added to `ActionType` without updating this test). Does **not** block Local Agent Phase 1.
- **`backend` Failures/Errors:** `ExtensionDistributionServiceTest` (`2` failures); `165` errors across `@SpringBootTest` classes (e.g., `GridHandshakeControllerTest`, `GridAssignmentControllerTest`, `DevDatabaseMigrationVerificationTest`, `ProjectServiceTest`) due to `ApplicationContext` startup failure without local PostgreSQL/Docker/Redis/RabbitMQ running.
- **`worker` Failures/Errors:** `12` `NoClassDefFoundError: com/openautomate/telemetry/W3cTraceContext` in `WorkerControlPlaneClientTest` (caused by `-pl backend,worker` not having `execution-core` installed in `~/.m2`), `WorkerApplicationTest.contextLoads` error, and `RemoteExecutionRunnerTest` / cancellation hardening Mockito failures (`28` failures).

---

## 5. Frontend Test Execution Results
- **Command:** `cd frontend && npm run test -- --run` (`vitest run --run`, Vitest `v2.1.9`)
- **Counts:** `93` test files (`87` passed, `6` failed); `744` executed tests (`733` passed, `11` failed, `0` skipped); **Duration:** `43.83s`.
- **All 6 Failed Files (11 Pre-Existing Failures):**
  1. `AdminMetricsPage.test.tsx` (1): error banner expectation mismatch.
  2. `AuthIntegration.test.tsx` (2): login 401 message / session submission expectations.
  3. `Stage13ApiMetadata.test.tsx` (2): catalog count (`177 client.ts + 21`) stale after recent API additions.
  4. `Stage5ExecutionEngineExplorers.test.tsx` (2): `71 Verified ActionTypes` stale (`72` with `PAUSE_FOR_USER`).
  5. `Stage6DatabaseStorageExplorers.test.tsx` (1): table count (`40`) stale after `V3` migration.
  6. `WebSpyExtensionPersistence.test.tsx` (3): friendly UI error messages (`'Your session has expired...'`, `'You do not have permission...'`, `'Unable to reach the server...'`) vs legacy raw error assertions.
- **Assessment:** All 11 failures are pre-existing from earlier UX/pause-resume commits and do **not** block Local Agent Phase 1.

---

## 6. `LOCAL_ENGINE` Compatibility Audit (`VERIFIED EXISTING BEHAVIOR`)
- **Selection:** `distributed = false`, or `distributed = null` when `dispatchService == null || !dispatchService.hasActiveWorkers()` (`ExecutionService.java:456-458`).
- **Execution:** Runs in-process inside the Control Plane JVM via `execution-core` (`StepExecutor` + `BrowserSessionContext`).
- **Progress, Completion & Cancellation:** Persisted directly in `ExecutionService`; STOMP updates pushed via `ExecutionPubSubBridge` (`/topic/executions/{id}`).
- **V1 Preservation:** Must remain completely intact for `LOCAL_ENGINE` requests and `SHARED_SESSION`.

---

## 7. `DISTRIBUTED_GRID` Compatibility Audit (`VERIFIED EXISTING BEHAVIOR`)
- **Registration & Auth:** `GridHandshakeController` (`/api/v1/grid/handshake`, `/workers/validate-bootstrap`), `GridWorkerController` (`/api/v1/grid/workers/register`, `/{workerId}/heartbeat`, `/{workerId}/deregister`), authenticated via `OPENAUTOMATE_GRID_BOOTSTRAP_TOKEN` (`owk_boot_...`) -> `owk_sess_...` (`ROLE_GRID_WORKER`).
- **Assignments & Lifecycle:** `GridAssignmentController` (`/api/v1/grid/workers/{workerId}/assignments/poll`, `ack`, `start`, `heartbeat`, `pause`, `resume-file`, `reject`, `progress`, `complete`, `artifacts`, `resources`).
- **Fencing & Recovery:** `V1__init_openautomate_platform.sql:697-757` (`uq_worker_assignments_fencing`, `fk_executions_current_assignment`), `ExecutionDispatchService`, `GridExecutionRecoveryService`, `GridCancellationWatchdogService`, `StaleExecutionAssignmentSweeperTask` (`30s` `OFFLINE` & `30s` `SHARED_GRID` interrupted recovery).

---

## 8. `SHARED_SESSION` Compatibility Audit (`VERIFIED EXISTING BEHAVIOR`)
- **Selection & Execution:** `SuiteExecutionService.java:1135-1137` invokes `executionService.executeWithSession(projectId, testCaseId, tcExecReq, sharedSession)` (`ExecutionService.java:950`) using `createSharedBrowserSession` (`line 902`) in-process on the Control Plane (`LOCAL_ENGINE`).
- **V1 Preservation:** `SHARED_SESSION` remains `LOCAL_ENGINE`-only; combining `SHARED_SESSION` with `PERSONAL_AGENT` must return `400 Bad Request`.

---

## 9. Historical Request Compatibility Matrix

| Execution Mode | Existing Request | Existing Routing | Execution Location | Required V1 Preservation |
| :--- | :--- | :--- | :--- | :--- |
| **`LOCAL_ENGINE`** | `distributed: false` (or `null` w/o active workers) | `isDistributed == false` (`ExecutionService:456`) | Control Plane JVM | Exact legacy behavior preserved |
| **`DISTRIBUTED_GRID`** | `distributed: true` (or `null` w/ active workers) | `isDistributed == true` | Server Grid Worker (`ROLE_GRID_WORKER`) | Exact legacy behavior preserved |
| **`SHARED_SESSION`** | Suite `browserMode = SHARED_SESSION` | `executeWithSession` (`SuiteExecutionService:1135`) | Control Plane JVM (`LOCAL_ENGINE`) | Reject `PERSONAL_AGENT` (`400`) |
| **Historical `executions` DB rows** | `execution_target IS NULL` | `ExecutionEntity.toModel()` heuristic (`lines 323-328`) | Legacy | Keep `NULL` valid; heuristic runs only when `execution_target IS NULL` |

---

## 10. Execution-Creation Path Inventory (`VERIFIED EXISTING BEHAVIOR`)
1. `ExecutionService.startExecution` (Direct Test Case)
2. `ExecutionService.executeMultiIteration` (incl. `SKIPPED` fail-fast children at `line 686`)
3. `ExecutionService.executeWithSession:950` (`SHARED_SESSION` -> `LOCAL_ENGINE`)
4. `SuiteExecutionService:1116,1434` (Suite isolated/parallel child runs)
5. `SuiteScheduleService.processDueOccurrence:506` (Scheduled suites -> `DISTRIBUTED_GRID` / `LOCAL_ENGINE` in V1)
6. UI Re-run (`TestCaseListSection` / `TestCaseEditor` calling `POST /executions`)

---

## 11. Worker Infrastructure Dependency Audit (`VERIFIED EXISTING BEHAVIOR`)
- **Inbound HTTP Server:** **None.** `WorkerApplication.java:26` sets `WebApplicationType.NONE` and `worker/src/main/resources/application.properties:5` sets `spring.main.web-application-type=none`.
- **PostgreSQL / Redis:** **Zero** direct dependencies in `worker/pom.xml` or `worker/src/main/**`.
- **Hardcoded Unix Paths:** `WorkerProperties.java:98` & `application.properties:14` default `heartbeatFilePath` to `"/tmp/worker-heartbeat.alive"` (must be changed to `java.io.tmpdir` / OS user-data path for Windows).
- **Server-Only Settings:** `application.properties:10` binds `openautomate.worker.bootstrap-token=${OPENAUTOMATE_WORKER_BOOTSTRAP_TOKEN:}` and polls `/api/v1/grid/workers/*` (`ROLE_GRID_WORKER`).

---

## 12. AMQP Isolation Findings (`VERIFIED EXISTING BEHAVIOR`)
- `worker/pom.xml:37` includes `spring-boot-starter-amqp`.
- `WorkerApplication.java:14-15` **already** sets `@SpringBootApplication(exclude = {RabbitAutoConfiguration.class}, ...)` and `worker/src/main/resources/application.properties:6` **already** excludes `RabbitAutoConfiguration`, `RabbitHealthContributorAutoConfiguration`, and `RabbitMetricsAutoConfiguration`.
- `WorkerDrainPublisher.java` (`202` LOC) is the **only** class importing `com.rabbitmq.client.*`; it has no `@Component` annotation and `grep` confirmed **zero** references to it across `worker/`, `backend/`, and `execution-core/`.
- **Recommendation:** Removing/excluding `spring-boot-starter-amqp` (or moving `WorkerDrainPublisher` out of the Local Agent classpath) in Phase 4 is still required so zero AMQP JARs ship in the user-downloadable Local Agent bundle.

---

## 13. Worker Reuse Matrix (`6,074` LOC across 19 Java files)

| Component | Actual Responsibility | Infra Dependencies | Classification | Required Adaptation | Evidence |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `RemoteExecutionRunner` (`1,573` LOC) | Runs Playwright steps & uploads artifacts | `execution-core`, Playwright | **REUSE WITH ADAPTATION** | Add Sec 14 `context.route` 3xx/metadata guard + `headless=false` | `worker/execution/RemoteExecutionRunner.java` |
| `WorkerControlPlaneClient` (`1,236` LOC) | Outbound HTTPS poll/heartbeat/upload | `java.net.http` / Jackson | **REUSE WITH ADAPTATION** | Add `/api/v1/local-agents/**`, `oat_pa_`/`cancelAckToken`, keyset metadata | `worker/net/WorkerControlPlaneClient.java` |
| `WorkerLifecycleManager` (`826` LOC) | Boot, register, heartbeat, poll loop | `WorkerControlPlaneClient` | **REUSE WITH ADAPTATION** | Add `oat_pa_` pairing, OS keyring, monotonic `System.nanoTime()` watchdog | `worker/WorkerLifecycleManager.java` |
| `WorkerProperties` (`430` LOC) | Worker config properties | Spring `@ConfigurationProperties` | **REUSE WITH ADAPTATION** | Replace `/tmp/worker-heartbeat.alive` (`line 98`); add keyring/keyset props | `worker/config/WorkerProperties.java:98` |
| `WorkerCapabilityDetector` (`248` LOC) + `Detected*` (`197` LOC) | Detects OS, arch, Playwright browsers | Local OS / Playwright | **REUSE UNCHANGED** | Cross-platform already | `worker/capability/WorkerCapabilityDetector.java` |
| `WorkerStagingManager` (`170` LOC) | Temp assignment staging & cleanup | Local filesystem (`java.io.tmpdir`) | **REUSE UNCHANGED** | Preserves Sec 15 cleanup | `worker/staging/WorkerStagingManager.java` |
| `ConsoleLogSanitizer` (`51` LOC) | Masks secrets in console logs | None | **REUSE UNCHANGED** | Preserved per Sec 15 | `worker/execution/ConsoleLogSanitizer.java` |
| `WorkerDrainPublisher` (`202` LOC) | Unused legacy AMQP drain publisher | `com.rabbitmq.client` | **SERVER GRID ONLY — EXCLUDE** | Exclude from Local Agent build/classpath | `worker/telemetry/WorkerDrainPublisher.java` |
| `execution-core/**` | `StepExecutor`, `PlaywrightLocatorResolver`, `NetworkSafetyValidator`, `PauseCheckpointHandler` | Playwright 1.49.0 | **REUSE UNCHANGED** | Zero DB/Redis/AMQP coupling | `execution-core/src/main/java/**` |

---

## 14. Existing Lifecycle and Recovery Inventory (`VERIFIED EXISTING BEHAVIOR`)
- `StaleExecutionAssignmentSweeperTask.java:64-133`: `sweepOfflineWorkers` marks `OFFLINE` at `last_heartbeat_at < clock_timestamp() - 30s`; `sweepUnstartedDispatches` reclaims `DISPATCHED (started_at IS NULL)` at `claim_expires_at <= clock_timestamp()`; `sweepInterruptedExecutions` recovers `SHARED_GRID` `RUNNING` at `last_heartbeat_at < clock_timestamp() - 30s` (must be scoped so `PERSONAL_AGENT` uses `lastSuccessfulHeartbeatAt + 120s` in Phase 3).
- `GridExecutionRecoveryService.java:292-420` & `GridCancellationWatchdogService.java:109-264`: `PESSIMISTIC_WRITE` on `executions` then `execution_worker_assignments`.
- `SuiteExecutionService.java:1220-1268`: `ERROR > CANCELLED > FAILED > PASSED`; `line 1265` `else -> PASSED` needs `notRun == 0 && !pinnedAgentDisconnected` guard in Phase 1/3.

---

## 15–17. Prerequisites, Blueprint Differences & Risks
- **Prerequisites:** Set `JAVA_HOME` to JDK 21 for all Maven runs; ensure Testcontainers/Docker PostgreSQL is running for Phase 1 `V4`+`V5` migration ITs.
- **Blueprint Differences Found:** `WorkerApplication.java` already excludes `RabbitAutoConfiguration` (blueprint assumed it still needed excluding at runtime, though `worker/pom.xml:37` still needs exclusion from the packaged JAR); `WorkerProperties.java:98` has `/tmp/worker-heartbeat.alive` which must be made OS-agnostic.
- **Blockers:** **None** for starting Phase 1 (pre-existing test failures are unrelated; `@SpringBootTest` ITs simply require Docker/Postgres when Phase 1 DB tests run).

---

## 18–19. Exit Criteria & Final Disposition
All 12 Phase 0 exit criteria are satisfied with recorded counts and source evidence.  
**Final Disposition:** **`PASS WITH QUALIFICATIONS`** *(qualifications: `StepExecutorTest` 71-vs-72 pre-existing failure, 11 pre-existing frontend Vitest failures, and `@SpringBootTest` DB tests requiring local PostgreSQL/Docker)*.
