# OpenAutomate Local Agent V1 — Repository Readiness Audit

> **Baseline:** Branch `local_agent` @ `1d17e230012673380083c17a956204d36b7cec93`  
> **Architecture Reference:** [LOCAL-AGENT-ARCHITECTURE-AND-IMPLEMENTATION-PLAN.md](file:///Users/shivam/Desktop/open-automate/docs/local-agent/LOCAL-AGENT-ARCHITECTURE-AND-IMPLEMENTATION-PLAN.md) (`Revision 2.6`, frozen)  
> **Scope:** Read-only repository verification for V1 implementation planning.

---

## 1. Module & Build Baseline (`VERIFIED EXISTING BEHAVIOR`)

| Module / Area | Verified Path & Version | Readiness Assessment |
| :--- | :--- | :--- |
| **Root Aggregator** | `pom.xml` (`Java 21`, `spring-boot.version = 4.1.2`, `playwright.version = 1.49.0`, `testcontainers.version = 1.20.4`) | **Ready** — Java 21 + Playwright 1.49.0 already standardized across all Java modules. |
| **Database & Flyway** | `backend/pom.xml:162-171` (`spring-boot-starter-flyway`, `flyway-core:12.4.0`, `flyway-database-postgresql`), `application.properties:24-26` | **Ready (`IMPLEMENTATION-TIME VERIFICATION REQUIRED`)** — `SqlScriptMetadata` in `flyway-core-12.4.0.jar` supports `.conf` + `executeInTransaction=false`; requires Testcontainers integration test for `V5`. |
| **Existing Migrations** | `backend/src/main/resources/db/migration/V1..V3` | **Ready** — Next versions are cleanly `V4__personal_agent_support.sql` (transactional) and `V5__personal_agent_concurrent_indexes.sql` + `.sql.conf`. |
| **Backend Tests** | `backend/src/test/java` (`232` `*Test.java` files) | **Ready** — JUnit 5 + Spring Boot Test + Testcontainers BOM already present. |
| **Frontend Tests** | `frontend/src/test` (`93` `*.test.*` files, including `ExecutionSettings.test.tsx`, `Phase11E2EWorkflow.test.tsx`) | **Ready** — Vitest suite covers `ExecutionSettingsModal` and execution workflows. |

---

## 2. Measured `worker/` Reuse Assessment (`6,074` Total LOC)

| File | LOC | Reuse Classification | Planned V1 Adaptation |
| :--- | ---: | :--- | :--- |
| `worker/execution/RemoteExecutionRunner.java` | 1,573 | **Reuse + Guard** | Add `context.route("**/*", ...)` 3xx/metadata guard (Sec 14) & headed browser (`headless=false`) support. |
| `worker/net/WorkerControlPlaneClient.java` | 1,236 | **Adapt** | Add `/api/v1/local-agents/**` endpoints, `oat_pa_` / `cancelAckToken` headers, and keyset bootstrap parsing. |
| `worker/WorkerLifecycleManager.java` | 826 | **Adapt** | Replace `owk_boot_` with `oat_pa_` session auth, add monotonic `System.nanoTime()` sleep/lease watchdog, and OS keyring lookup. |
| `worker/config/WorkerProperties.java` | 430 | **Adapt** | Add `agentScope`, keyring mode, headless Linux credential flags, and keyset cache/trust properties. |
| `worker/telemetry/WorkerOtlpTelemetryConfiguration.java` | 393 | **Reuse (Optional)** | Keep disabled by default for Local Agent unless user/org enables OTLP export. |
| `worker/capability/WorkerCapabilityDetector.java` | 248 | **Reuse** | Reports OS, arch, Playwright browsers/versions (already cross-platform). |
| `worker/telemetry/WorkerTelemetryExportService.java` | 239 | **Reuse (Optional)** | Existing span export; no DB/Redis dependency. |
| `worker/telemetry/WorkerDrainPublisher.java` | 202 | **Exclude (Server Grid Only)** | Depends on `spring-boot-starter-amqp` (`worker/pom.xml:37`). Must be disabled (`@ConditionalOnProperty` / excluded) in Local Agent builds. |
| `worker/staging/WorkerStagingManager.java` | 170 | **Reuse** | Manages `<tmpdir>/openautomate-worker/<workerId>/assignments/<id>` cleanup (Sec 15). |
| `worker/net/HandshakeResult.java`, `HandshakeStatus.java`, `RetryPolicy.java` | 294 | **Reuse** | Reused directly for HTTP retry/handshake handling. |
| `worker/capability/DetectedCapability.java`, `DetectedSystemInfo.java` | 197 | **Reuse** | Reused directly for capability reporting. |
| `worker/telemetry/ExecutionSpanBuffer.java`, `InstrumentedDiscardOldestPolicy.java` | 155 | **Reuse** | Bounded telemetry buffering. |
| `worker/execution/ConsoleLogSanitizer.java` | 51 | **Reuse Unchanged** | Preserved per Section 15. |
| `worker/WorkerApplication.java`, `WorkerConfig.java` | 60 | **Adapt** | Support `--pair` / `--agent-mode=personal` CLI entrypoint without AMQP. |

**Measured Summary:** **~5,180 / 6,074 LOC (~85%)** of `worker/` is reusable directly or with targeted HTTP/lifecycle adaptations; **202 LOC (`WorkerDrainPublisher.java` / AMQP)** is excluded for Local Agent. `execution-core/` (`StepExecutor`, `PlaywrightLocatorResolver`, `NetworkSafetyValidator`, `PauseCheckpointHandler`) is reused without DB/Redis/AMQP coupling.

---

## 3. Existing Execution, Dispatch, Cancellation & WebSocket Inventory

| Area | Verified Source Path & Symbols | Key Finding for V1 |
| :--- | :--- | :--- |
| **Execution Routing** | `ExecutionService.java:456-458,686,950` | `isDistributed` uses `Boolean.TRUE.equals(execRequest.isDistributed()) \|\| (!Boolean.FALSE.equals(...) && hasActiveWorkers())`; `executeMultiIteration` creates `SKIPPED` children; `executeWithSession` runs `SHARED_SESSION`. All 6 creation paths must pass through `ExecutionTargetResolver`. |
| **Suite & Schedule** | `SuiteExecutionService.java:1083-1290,1434`, `SuiteScheduleService.java:506-524` | `SuiteExecutionService:1265` currently falls into `else -> PASSED` when `notRun > 0` and no child errored/failed/cancelled; Phase 1/3 must guard `notRun == 0 && !pinnedAgentDisconnected`. |
| **Dispatch & Fencing** | `V1__init_openautomate_platform.sql:697-757`, `ExecutionDispatchService.java`, `GridExecutionRecoveryService.java:292-420` | `uq_worker_assignments_fencing` & `fk_executions_current_assignment` already enforce the 5-tuple! `ExecutionDispatchService` + `GridCancellationWatchdogService` lock `executions` then `execution_worker_assignments`. |
| **Sweeper Timing** | `StaleExecutionAssignmentSweeperTask.java:64-133` | Existing `SHARED_GRID` `sweepInterruptedExecutions` (`line 130`) recovers `RUNNING` at `> 30s` heartbeat age. `PERSONAL_AGENT` must NOT inherit this 30s kill; it uses `recoveryDeadline = lastSuccessfulHeartbeatAt + 120s` (`90s` lease + `30s` grace). |
| **Live Progress (STOMP)** | `ExecutionPubSubBridge.java:33,137,144`, `ActiveExecutionHeartbeatSweeper.java:40`, `StompSecurityChannelInterceptor.java:34` | Local Agent reports `/progress` over HTTPS to Control Plane, which publishes to Redis/STOMP `/topic/executions/{executionId}` — **zero new WebSocket infrastructure needed**. |

---

## 4. Frontend UI Skills Audit

| Skill | Status | Path | V1 Application (Phase 5) |
| :--- | :--- | :--- | :--- |
| **ReactBits** | **Installed** | `/Users/shivam/.gemini/config/skills/reactbits/SKILL.md` | Optional subtle Tailwind/TS status micro-components if consistent with existing dark/light theme. |
| **emil-design-eng** | **Installed** | `/Users/shivam/.agents/skills/emil-design-eng/SKILL.md` | Apply `150–200ms` `--ease-out` transitions on modals/popovers, `:active` `scale(0.97)` button feedback, no animation on high-frequency toggles. |
| **UI/UX Pro Max** | **Installed** | `/Users/shivam/Desktop/open-automate/.agents/skills/ui-ux-pro-max/SKILL.md` | Enforce 4.5:1 contrast, visible focus rings, `aria-label` on icon buttons, clear inline validation, non-color-only status badges. |
| **ui-constructor** | **Not Installed** | `N/A` | Do not reference or depend on `ui-constructor`. |
