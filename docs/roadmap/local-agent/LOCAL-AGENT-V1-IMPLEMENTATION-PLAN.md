# OpenAutomate — Local Agent V1: Master Implementation Plan

> **Document Status:** V1 Implementation Blueprint (Documentation-Only; Implementation NOT Authorized)  
> **Repository Baseline:** Branch `local_agent` @ `1d17e230012673380083c17a956204d36b7cec93`  
> **Frozen Architecture Baseline:** [LOCAL-AGENT-ARCHITECTURE-AND-IMPLEMENTATION-PLAN.md](file:///Users/shivam/Desktop/open-automate/docs/local-agent/LOCAL-AGENT-ARCHITECTURE-AND-IMPLEMENTATION-PLAN.md) (`Revision 2.6`)  
> **Supporting Documents:**
> - [LOCAL-AGENT-V1-REPOSITORY-READINESS-AUDIT.md](file:///Users/shivam/Desktop/open-automate/docs/roadmap/local-agent/LOCAL-AGENT-V1-REPOSITORY-READINESS-AUDIT.md)
> - [LOCAL-AGENT-V1-API-CONTRACTS.md](file:///Users/shivam/Desktop/open-automate/docs/roadmap/local-agent/LOCAL-AGENT-V1-API-CONTRACTS.md)
> - [LOCAL-AGENT-V1-TEST-AND-VERIFICATION-PLAN.md](file:///Users/shivam/Desktop/open-automate/docs/roadmap/local-agent/LOCAL-AGENT-V1-TEST-AND-VERIFICATION-PLAN.md)
> - [LOCAL-AGENT-V1-PHASE-DEPENDENCY-MATRIX.md](file:///Users/shivam/Desktop/open-automate/docs/roadmap/local-agent/LOCAL-AGENT-V1-PHASE-DEPENDENCY-MATRIX.md)

---

## 1. Executive Summary
This plan translates **Revision 2.6** into an executable, dependency-ordered **9-phase (Phases 0–8)** implementation blueprint for **OpenAutomate Personal Local Agent V1**. V1 enables users to pair a standalone CLI/background Java 21 agent on Windows, macOS, or Linux and run Test Cases and single-agent pinned Test Suites on their own PC (`PERSONAL_AGENT`) while preserving `LOCAL_ENGINE` and `DISTRIBUTED_GRID` without regressions.

---

## 2. Accepted Architecture Baseline (Frozen Revision 2.6)
All architectural decisions in Revision 2.6 are **frozen**:
- **3 Distinct Targets:** `LOCAL_ENGINE`, `DISTRIBUTED_GRID`, `PERSONAL_AGENT` (historical `executions.execution_target` stays `NULL`).
- **Additive V1 Scope:** Single-Test & Single-Agent-Pinned Suites supported; `SHARED_SESSION` stays `LOCAL_ENGINE`-only; scheduled `PERSONAL_AGENT`, offline wait-queues, multi-agent suite sharding, and desktop tray UI are `DEFERRED OUT OF V1`.
- **Coordinated Replacement Deployment:** No rolling upgrades or mixed-version backend coexistence.
- **Excluded Policies (Preserved Verbatim):** Revision 2.6 **Section 14** (Browser & Local-Network Policy: `allowLoopback=true`, `allowPrivateNetworks=true`) and **Section 15** (Artifact Upload, Privacy & Cleanup: `ConsoleLogSanitizer`, `BoundedDiagnosticSerializer`, ephemeral `BrowserContext`) remain unchanged.

---

## 3. Current Repository Architecture (`VERIFIED EXISTING BEHAVIOR`)
- **Modules (`pom.xml`):** Multi-module Maven aggregator (`Java 21`, `spring-boot.version = 4.1.2`, `playwright.version = 1.49.0`, `testcontainers.version = 1.20.4`) with `execution-core/`, `backend/`, `worker/`, and React/Vite `frontend/`.
- **Database & Flyway:** PostgreSQL + Flyway `12.4.0` (`backend/pom.xml:162-171`, `application.properties:24-26`) with migrations `V1`..`V3`. `V1:697-757` already provides `execution_worker_assignments.uq_worker_assignments_fencing` (5-tuple unique constraint) and `fk_executions_current_assignment`.
- **Test Baseline:** `232` backend `*Test.java` files and `93` frontend `*.test.*` files.

---

## 4. Existing Execution Lifecycle (`VERIFIED EXISTING BEHAVIOR`)
- **Routing (`ExecutionService.java:456-458`):** `boolean isDistributed = Boolean.TRUE.equals(execRequest.isDistributed()) || (!Boolean.FALSE.equals(execRequest.getDistributed()) && dispatchService != null && dispatchService.hasActiveWorkers());`
- **6 Creation Paths:** `ExecutionService.startExecution`, `ExecutionService.executeMultiIteration` (incl. `SKIPPED` children at `line 686`), `ExecutionService.executeWithSession:950`, `SuiteExecutionService:1116,1434`, `SuiteScheduleService.processDueOccurrence:506`, and UI re-runs (`TestCaseListSection`/`TestCaseEditor`).
- **Live Progress:** Control Plane pushes execution updates via `ExecutionPubSubBridge` (`/topic/executions/{executionId}` + Redis PubSub) and `ActiveExecutionHeartbeatSweeper`.
- **Sweeper Timing (`StaleExecutionAssignmentSweeperTask.java:64-133`):** `sweepOfflineWorkers` marks `OFFLINE` at `< clock_timestamp() - 30s`; `sweepInterruptedExecutions` recovers `SHARED_GRID` `RUNNING` runs at `< clock_timestamp() - 30s`.

---

## 5. Existing Worker Reuse Analysis (Measured)
Measured across `worker/src/main/java` (`6,074` LOC across 19 files — see [Repository Readiness Audit](file:///Users/shivam/Desktop/open-automate/docs/roadmap/local-agent/LOCAL-AGENT-V1-REPOSITORY-READINESS-AUDIT.md)):
- **Reusable / Adaptable (`~5,180 LOC`, ~85%):** `RemoteExecutionRunner.java` (1,573 LOC; add Sec 14 `context.route` 3xx/metadata guard + `headless=false`), `WorkerControlPlaneClient.java` (1,236 LOC; adapt to `/api/v1/local-agents/**`), `WorkerLifecycleManager.java` (826 LOC; adapt to `oat_pa_` + monotonic `System.nanoTime()` watchdog + OS keyrings), `WorkerProperties.java` (430 LOC), `WorkerCapabilityDetector` (248 LOC), `WorkerStagingManager` (170 LOC), `ConsoleLogSanitizer` (51 LOC), `RetryPolicy`/`Handshake*` (294 LOC), `Detected*` (197 LOC), `ExecutionSpanBuffer` (155 LOC).
- **Excluded (`202 LOC`):** `WorkerDrainPublisher.java` (uses `spring-boot-starter-amqp` at `worker/pom.xml:37`). Local Agent builds **must** disable/exclude AMQP auto-configuration and never connect to RabbitMQ, Redis, or PostgreSQL.

---

## 6. Required Architectural Additions
1. `ExecutionTargetResolver` (single shared target resolver across all 6 creation paths).
2. `local_agent_pairing_tokens` & `local_agent_credentials` + `ROLE_PERSONAL_AGENT` filter/endpoints.
3. Assignment-scoped `cancelAckToken` (`cancel_ack_token_hash`, `CANCEL_PENDING`-only guard, fixed `recoveryDeadline` expiry).
4. `PERSONAL_AGENT` `120s` recovery deadline (`lastSuccessfulHeartbeatAt + 90s + 30s`) separated from `SHARED_GRID` `30s` recovery.
5. `SuiteExecutionService:1265` `NOT_RUN` / `pinnedAgentDisconnected` finalization guard.
6. 10-case RFC 8785 JCS keyset trust validator + authenticated Control Plane bootstrap metadata.

---

## 7. Database Changes
- **`V4__personal_agent_support.sql` (Transactional):**
  - New tables: `local_agent_pairing_tokens` (`id`, `user_id`, `token_hash`, `expires_at`, `consumed_at`, `consumed_by_worker_id`), `local_agent_credentials` (`worker_id` `UNIQUE`, `owner_user_id` FK `users(id) ON DELETE CASCADE`, `credential_hash`, `display_name`, `revoked_at`).
  - Altered tables: `executions` (`execution_target VARCHAR(32) NULL` + `ck_executions_target`, `agent_display_name`, `agent_os`, `agent_version`, `browser_version`); `execution_workers` (`owner_user_id UUID`, `worker_scope DEFAULT 'SHARED_GRID'`); `execution_worker_assignments` (`cancel_ack_token_hash`, `cancel_ack_expires_at`, `cancel_ack_consumed_at`); `execution_dispatch_queue` (`target_scope DEFAULT 'SHARED_GRID'`, `target_owner_user_id UUID`, `target_worker_id VARCHAR(64)`).
- **`V5__personal_agent_concurrent_indexes.sql` + `V5__personal_agent_concurrent_indexes.sql.conf` (`executeInTransaction=false`):**
  - Partial `CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_dispatch_queue_personal_poll` and `idx_executions_target_owner`.
  - Recovery: `pg_index WHERE NOT indisvalid` -> `DROP INDEX CONCURRENTLY` -> `flyway repair` -> re-run `V5` -> verify `indisvalid && indisready`.

---

## 8. Backend Changes
- **`ExecutionTargetResolver` + `ExecutionEntity.fromModel`/`@PrePersist`:** Resolves `LOCAL_ENGINE` / `DISTRIBUTED_GRID` / `PERSONAL_AGENT` across all 6 paths, rejecting conflicts (`400`) and offline `PERSONAL_AGENT` (`409`).
- **Security & Auth:** `LocalAgentAuthenticationFilter` (`Bearer oat_pa_...` / `owk_sess_...` -> `ROLE_PERSONAL_AGENT`; `X-Cancel-Ack-Token` strictly scoped to `/cancel-ack` when `status == CANCEL_PENDING`). Isolated from `/api/v1/grid/**`.
- **Dispatch & Recovery:** `ExecutionDispatchService` poll query filters by `target_scope = 'PERSONAL_AGENT'` and `target_owner_user_id`; `StaleExecutionAssignmentSweeperTask` & `GridExecutionRecoveryService` enforce `lastSuccessfulHeartbeatAt + 120s` for `PERSONAL_AGENT` while keeping `30s` for `SHARED_GRID`.
- **Suite Pinning & Guard:** `SuiteExecutionService` pins one `ONLINE` `targetWorkerId` across all isolated children, stops on pinned-agent disconnect under both `STOP_ON_FAILURE` and `CONTINUE_ON_FAILURE`, and guards `line 1265` (`notRun == 0 && !pinnedAgentDisconnected`).

---

## 9. Agent Module Changes (`worker/` + `execution-core/`)
- Disable/exclude `spring-boot-starter-amqp` (`WorkerDrainPublisher`) when running in `personal-agent` mode.
- Add CLI flags (`--pair <oap_...>`, `--agent-mode=personal`, `--credential-store=auto|encrypted-file`, `--allow-plaintext-credentials`).
- Implement OS credential providers (macOS Keychain, Windows Credential Manager, Linux Secret Service `org.freedesktop.secrets`, Linux headless ephemeral in-memory default).
- Implement monotonic `System.nanoTime()` sleep/lease watchdog, `cancelAckToken` handler, `RemoteExecutionRunner` `context.route` 3xx/metadata guard (Sec 14), and 10-case JCS keyset trust validator.

---

## 10. API Contract Work
Complete DTOs, auth, fencing, idempotency, error codes, and audit events are specified in [LOCAL-AGENT-V1-API-CONTRACTS.md](file:///Users/shivam/Desktop/open-automate/docs/roadmap/local-agent/LOCAL-AGENT-V1-API-CONTRACTS.md).

---

## 11. Frontend Changes (UI Skills Applied)
- **Installed UI Skills Verified:** `emil-design-eng` (`150–200ms` `--ease-out` modal/popover transitions, `:active` `scale(0.97)`), `ui-ux-pro-max` (4.5:1 contrast, visible focus rings, `aria-label`s, non-color-only badges), `reactbits` (optional subtle Tailwind status indicators). `ui-constructor` is not installed.
- **Files:**
  - `frontend/src/utils/executionSettings.ts`: Add `executionTarget?: 'LOCAL_ENGINE' | 'DISTRIBUTED_GRID' | 'PERSONAL_AGENT'`, `targetWorkerId?: string`, `headless?: boolean`; migrate legacy `openautomate_execution_settings_v1` cleanly.
  - `frontend/src/components/execution/ExecutionSettingsModal.tsx`: 3-way target selector (`Server Grid` / `Local Engine` / `My Local PC`), paired agent dropdown + live status, `Show Browser (Headless Off)` toggle (shown only for `PERSONAL_AGENT`).
  - New `LocalAgentsModal.tsx` (accessible from top bar / settings): Download links per OS, generate 5-min pairing code with CLI copy command, list paired PCs (OS, version, browsers, last heartbeat), rename, revoke.
  - `frontend/src/components/execution/ExecutionResultsModal.tsx`: Render `Local PC` environment badge + "Outcome Unknown" guidance for `WORKER_CRASH_OR_TIMEOUT`.

---

## 12. Packaging & Distribution
- Per-platform `jlink` + `jpackage` bundles (`windows-x64`, `macos-arm64`, `macos-x64`, `linux-x64`) without bundled Playwright browsers (Playwright CLI downloads browsers on first launch; pre-release legal sign-off required).
- Apple Developer ID + Notarization and Windows Authenticode required before public production release.
- Root-signed `keyset.json` + release-signed `manifest.json` + `SHA-256` checksums served via `/api/v1/downloads/local-agent/**`.

---

## 13. Observability
- Reuse `security_audit_events` (`LOCAL_AGENT_PAIRED`, `LOCAL_AGENT_REVOKED`, `LOCAL_AGENT_SESSION_STARTED`, `LATE_AGENT_TERMINATION_ACKNOWLEDGED`, `KEYSET_EQUIVOCATION_DETECTED`, `EXECUTION_INTERRUPTED_OUTCOME_UNKNOWN`), Micrometer counters/timers (`WorkerGridMetricsService` pattern), and `ExecutionPubSubBridge` STOMP telemetry.
- Operator/UI diagnostics cleanly distinguish: Agent Offline (`OFFLINE`/`409`), Agent Revoked (`401`), Agent Outdated (`426`), Browser Unavailable, Execution Failed (`FAILED`), Outcome Unknown (`ERROR/WORKER_CRASH_OR_TIMEOUT`), and Artifact Upload Failure.

---

## 14. Security & Credential Lifecycle
- Single-use 5-min `oap_...` pairing tokens (SHA-256 hashed, atomic SQL `UPDATE ... RETURNING`).
- Long-lived `oat_pa_...` stored in OS keyring (or ephemeral memory on headless Linux), exchanged for short-lived `owk_sess_...`.
- Administrative revocation immediately invalidates `oat_pa_...` and `owk_sess_...`; only `cancelAckToken` (bound to 5-tuple + `CANCEL_PENDING` + fixed `recoveryDeadline`) can confirm `/cancel-ack`.
- **Fresh-Install Trust Limitation (Explicitly Acknowledged):** Fresh installs without cached keysets rely on the authenticated Control Plane's `(serverKeysetSequence, serverKeysetPayloadDigest, serverMinKeysetSequence)` for same-sequence equivocation detection; a compromised Control Plane cannot forge `root_pub_v1` signatures or downgrade cached agents, but can withhold updates or affect uncached fresh-install freshness.

---

## 15. Cancellation & Recovery
7 scenarios (`user cancel`, `admin revoke`, `deregister`, `new incarnation fencing`, `heartbeat > 30s OFFLINE`, `lease 90s`, `recoveryDeadline 120s`) follow one rule: unstarted `QUEUED`/`DISPATCHED` -> `CANCELLED`; started (`RUNNING`/`WAITING_FOR_USER`/`CANCEL_PENDING`) -> `CANCELLED` **only** upon valid `/cancel-ack` before `recoveryDeadline`, else `ERROR (WORKER_CRASH_OR_TIMEOUT)`. Exact `30s`/`120s` boundaries (`29.999s`..`120.001s`) are enforced as specified in R2.6 Sec 7.4.

---

## 16. Test Suite Behavior
- Single-agent V1 pinning (`Option A`).
- Pinned disconnect/revocation stops the suite under **both** `STOP_ON_FAILURE` and `CONTINUE_ON_FAILURE`.
- Deterministic child outcomes: `QUEUED`/`DISPATCHED` -> `CANCELLED`; `RUNNING`/`WAITING_FOR_USER`/`CANCEL_PENDING` -> `ERROR (WORKER_CRASH_OR_TIMEOUT)` (or `CANCELLED` on valid `/cancel-ack` on revocation); terminal/`SKIPPED` unchanged; unsubmitted -> `NOT_RUN` (guarded from `PASSED` at `SuiteExecutionService:1265`).

---

## 17. Detailed Phased Implementation Plan (Phases 0–8)

| Phase | Objective & Scope | Exact Paths (New / Modified) | Dependencies | DB / API / UI Impact | Exit Criteria & Rollback | Complexity |
| :--- | :--- | :--- | :--- | :--- | :--- | :---: |
| **Phase 0** | Baseline test run, `worker/` AMQP isolation check | Inspect `worker/pom.xml`, `ExecutionService`, `SuiteExecutionService` | None | None | Baseline `232`+`93` tests pass | `S` |
| **Phase 1** | `V4`+`V5` migrations, `ExecutionTargetResolver`, 6 creation paths, `NOT_RUN` guard | **New:** `V4__*.sql`, `V5__*.sql`+`.conf`, `ExecutionTargetResolver.java`, `LocalAgentCredentialEntity.java`, `LocalAgentPairingTokenEntity.java`. **Mod:** `ExecutionEntity.java`, `ExecutionService.java`, `SuiteExecutionService.java`, `ExecutionRequest.java`, `StartSuiteExecutionRequest.java` | Phase 0 | `V4`+`V5` schema; optional `executionTarget` DTO fields | `PersonalAgentFlywayMigrationIT` + `ExecutionTargetResolverTest` pass; rollback via coordinated DB-safe stop/repair | `M` |
| **Phase 2** | Pairing, `ROLE_PERSONAL_AGENT`, revocation, `cancelAckToken`, OS keyrings | **New:** `LocalAgentController.java`, `LocalAgentAuthService.java`, `LocalAgentAuthFilter.java`, `CredentialStoreProvider` (`worker/`). **Mod:** `SecurityConfig.java` | Phase 1 | `/api/v1/local-agents/pairing-tokens`, `/register`, `/auth/session`, `DELETE /{workerId}` | `LocalAgentPairingConcurrencyIT` + `CredentialStoreProviderTest` pass | `M` |
| **Phase 3** | Dispatch isolation, `120s` recovery, `cancelAckToken` lifecycle, suite pinning | **New:** `LocalAgentRuntimeController.java`. **Mod:** `ExecutionDispatchService.java`, `GridExecutionRecoveryService.java`, `GridCancellationWatchdogService.java`, `StaleExecutionAssignmentSweeperTask.java`, `SuiteExecutionService.java` | Phase 1 | `/api/v1/local-agents/runtime/**` | `30s`/`120s` boundary tests, `LocalAgentRevocationAndCancelAckIT`, `PersonalAgentQueueIsolationIT`, `SuiteExecutionPersonalAgentTest` pass | `L` |
| **Phase 4** | Local Agent CLI executable, AMQP exclusion, watchdog, `context.route` guard, 10-case keyset validator | **New:** `PersonalAgentCliRunner.java`, `LeaseWatchdog.java`, `KeysetTrustValidator.java`. **Mod:** `WorkerApplication.java`, `WorkerLifecycleManager.java`, `WorkerControlPlaneClient.java`, `RemoteExecutionRunner.java`, `WorkerProperties.java` | Phase 2, 3 | Outbound HTTPS client only | M1 Vertical Slice E2E + `KeysetTrustValidatorTest` (all 10 cases) pass | `L` |
| **Phase 5** | 3-target selector, `LocalAgentsModal`, `Local PC` badge, `headless` toggle | **New:** `LocalAgentsModal.tsx`. **Mod:** `executionSettings.ts`, `ExecutionSettingsModal.tsx`, `ExecutionResultsModal.tsx`, `client.ts`, `types/index.ts` | Phase 3 | Uses Phase 2/3 APIs | `ExecutionSettings.test.tsx` + `LocalAgentsModal.test.tsx` pass | `M` |
| **Phase 6** | `jpackage`/`jlink` bundles, signing/notarization, download endpoints | **New:** `LocalAgentDownloadController.java`, `jpackage` build scripts. **Mod:** `pom.xml`/CI scripts | Phase 4 | `/api/v1/downloads/local-agent/**` | Win/macOS/Linux smoke tests + Playwright license sign-off | `L` |
| **Phase 7** | Metrics, audit events, operator troubleshooting diagnostics | **Mod:** `WorkerGridMetricsService.java`, `SecurityAuditService` calls | Phase 3, 4 | None | Metrics & audit events verified | `S` |
| **Phase 8** | Full integration, security, multi-agent isolation & regression verification | Full test suite (`mvn verify`, `vitest run`, E2E) | Phase 4–7 | None | All unit, Testcontainers, E2E, and `LOCAL_ENGINE`/`DISTRIBUTED_GRID` regression pass | `L` |

---

## 18. File-by-File Change Matrix

| File | Current Responsibility | Planned Change | Reason | Phase | Tests |
| :--- | :--- | :--- | :--- | :---: | :--- |
| `backend/.../db/migration/V4__personal_agent_support.sql` | *(New file)* | Create pairing/credential tables & nullable/defaulted target/cancel-ack columns | V1 schema foundation | 1 | `PersonalAgentFlywayMigrationIT` |
| `backend/.../db/migration/V5__personal_agent_concurrent_indexes.sql` (+ `.conf`) | *(New files)* | Non-transactional `CREATE INDEX CONCURRENTLY` (`executeInTransaction=false`) | Safe PostgreSQL indexing | 1 | `PersonalAgentFlywayMigrationIT` |
| `backend/.../service/execution/ExecutionTargetResolver.java` | *(New file)* | Unified 3-target resolution + conflict/offline validation | Single source of truth across 6 paths | 1 | `ExecutionTargetResolverTest` |
| `backend/.../repository/entity/ExecutionEntity.java` | Persists `executions` | Add `executionTarget`, agent metadata, `@PrePersist` guard, keep `toModel()` heuristic for `NULL` | Historical compatibility | 1 | `ExecutionTargetResolverTest` |
| `backend/.../service/execution/ExecutionService.java` | Single & multi-iteration execution | Route via `ExecutionTargetResolver`; copy target to `SKIPPED` children | Consistent target persistence | 1 | `ExecutionTargetResolverTest` |
| `backend/.../service/suite/SuiteExecutionService.java` | Suite execution & finalization | Pin 1 `ONLINE` agent; stop on disconnect; guard `notRun == 0` at `line 1265` | Deterministic suite finalization | 1, 3 | `SuiteExecutionPersonalAgentTest` |
| `backend/.../service/grid/ExecutionDispatchService.java` | Claims & tracks assignments | Filter `PERSONAL_AGENT` polls by `owner_user_id`; mint `cancelAckToken` | Tenant isolation & cancel auth | 3 | `PersonalAgentQueueIsolationIT` |
| `backend/.../service/grid/StaleExecutionAssignmentSweeperTask.java` | `30s` sweeper (`SHARED_GRID`) | Keep `30s` for `SHARED_GRID`; apply `120s` (`lastSuccessfulHeartbeatAt + 120s`) for `PERSONAL_AGENT` | Prevent false user-PC aborts | 3 | `PersonalAgentRecoveryDeadlineTest` |
| `backend/.../service/grid/GridCancellationWatchdogService.java` | Cancellation & timeout escalation | Validate `CANCEL_PENDING` + `cancelAckToken` + `cancel_ack_consumed_at` | Secure revocation `/cancel-ack` | 3 | `LocalAgentRevocationAndCancelAckIT` |
| `backend/.../controller/LocalAgentController.java` & `LocalAgentRuntimeController.java` | *(New files)* | Expose user pairing/management & `ROLE_PERSONAL_AGENT` runtime endpoints | Separate auth boundaries | 2, 3 | API & security ITs |
| `worker/.../WorkerLifecycleManager.java` & `WorkerControlPlaneClient.java` | Grid worker lifecycle & HTTP client | Add `oat_pa_` auth, keyrings, watchdog, `cancelAckToken`, keyset validator; disable AMQP | Standalone Local Agent | 4 | `KeysetTrustValidatorTest`, `CredentialStoreProviderTest` |
| `worker/.../execution/RemoteExecutionRunner.java` | Playwright step runner | Add `context.route` 3xx/metadata guard (Sec 14) & `headless=false` | Local-network safety & headed UI | 4 | Runner unit + E2E tests |
| `worker/.../execution/ConsoleLogSanitizer.java`, `execution-core/**` | Log masking & core step engine | **Reuse unchanged** | Preserve Sec 15 & core engine | 4 | Existing core tests |
| `frontend/src/utils/executionSettings.ts` & `ExecutionSettingsModal.tsx` | Execution settings persistence & modal | Add 3-target selector, agent picker, `headless` toggle | User-facing target selection | 5 | `ExecutionSettings.test.tsx` |
| `frontend/src/components/execution/LocalAgentsModal.tsx` & `ExecutionResultsModal.tsx` | *(New modal)* + results modal | Pairing/revocation UI + `Local PC` & `Outcome Unknown` badges | Full UX lifecycle | 5 | `LocalAgentsModal.test.tsx` |

---

## 19. Dependency Graph
See [LOCAL-AGENT-V1-PHASE-DEPENDENCY-MATRIX.md](file:///Users/shivam/Desktop/open-automate/docs/roadmap/local-agent/LOCAL-AGENT-V1-PHASE-DEPENDENCY-MATRIX.md) for the Mermaid dependency graph and **Milestone M1** vertical slice.

---

## 20. Test & Verification Matrix
See [LOCAL-AGENT-V1-TEST-AND-VERIFICATION-PLAN.md](file:///Users/shivam/Desktop/open-automate/docs/roadmap/local-agent/LOCAL-AGENT-V1-TEST-AND-VERIFICATION-PLAN.md) for unit, Testcontainers PostgreSQL, E2E, and regression suites.

---

## 21. Risks & Mitigations
- **Flyway `V5` `.sql.conf` discovery unverified at runtime:** Mitigated by mandatory Phase 1 Testcontainers `PersonalAgentFlywayMigrationIT`.
- **`worker/` AMQP transitive auto-configuration:** Mitigated in Phase 0/4 by excluding `RabbitAutoConfiguration` / disabling `WorkerDrainPublisher` in personal-agent mode.
- **Playwright browser binary redistribution licensing:** Mitigated by first-run Playwright CLI download and pre-Phase 6 legal sign-off.
- **Fresh-install keyset replay if Control Plane is compromised:** Documented explicitly as an accepted V1 trust boundary (Sec 14 above).

---

## 22. Release & Deployment Plan
Coordinated application replacement (Revision 2.6 Sec 10.3):
`1. Stop old backend & Grid workers → 2. Preserve running PostgreSQL → 3. Deploy new artifacts → 4. Run V4 + V5 migrations → 5. Start new instances → 6. Verify health, flyway_schema_history, and pg_index.indisvalid = true`.

---

## 23. Acceptance Criteria
V1 is complete when: (1) M1–M4 milestones and Phases 0–8 exit gates pass, (2) all `232`+ backend and `93`+ frontend tests pass with zero `LOCAL_ENGINE` or `DISTRIBUTED_GRID` regressions, (3) Testcontainers `V4`+`V5` `.sql.conf` & invalid-index recovery pass, and (4) `jpackage` installers pass smoke tests on Windows, macOS, and Linux.

---

## 24. Deferred V2 Features (`DEFERRED OUT OF V1`)
- Scheduled `PERSONAL_AGENT` executions.
- Offline wait-queue (`queue-and-wait`) when paired agents are offline.
- Multi-agent Test Suite sharding.
- Desktop system tray GUI (Tauri/Electron).

---

## 25. Architecture Consistency Audit & Implementation Readiness Verdict
**Consistency Check vs. Revision 2.6:** All 22 Revision 2.6 invariants verified aligned (3 targets distinct, `NULL` historical rows preserved, `SHARED_SESSION` `LOCAL_ENGINE`-only, atomic pairing, `CANCEL_PENDING`-guarded `cancelAckToken`, exact `30s`/`120s` boundaries, 10-case keyset validator, deterministic suite disconnect + `NOT_RUN` guard, coordinated replacement deployment, and verbatim Sections 14 & 15).  
**Verdict:** **READY FOR V1 IMPLEMENTATION** (pending separate explicit implementation authorization).
