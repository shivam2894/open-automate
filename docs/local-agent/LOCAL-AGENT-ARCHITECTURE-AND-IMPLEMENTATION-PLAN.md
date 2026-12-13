# OpenAutomate — Local Agent Architecture & Implementation Plan (Revision 2.6)

> **Document Status:** Revision 2.6 — Final End-to-End Architecture Audit, Reconciliation & Documentation Closure (Documentation-Only)  
> **Baseline:** Branch `conditional_execution`  
> **Supersedes (for implementation):** `docs/local-agent/LOCAL-AGENT-IMPLEMENTATION-PLAN.md` (retained unmodified for reference)  
> **Scope Guard:** Sections 14 (Browser & Local-Network Policy) and 15 (Artifact Upload, Privacy & Cleanup) are **preserved verbatim unchanged** per explicit product scope decision.

### Evidence Classification Legend
Every technical assertion in this document is classified as:
- `VERIFIED EXISTING BEHAVIOR` — Directly observed in live repository source code, `pom.xml`, Flyway JAR metadata, SQL migrations, or configuration.
- `PROPOSED REVISION 2.6 ARCHITECTURE` — New schema, API, state-machine, signing, or runtime behavior proposed for implementation.
- `UNVERIFIED ASSUMPTION` — Implementation-time or performance assumption not yet proven by benchmarks or live tests.
- `IMPLEMENTATION-TIME VERIFICATION REQUIRED` — Behavior inferred from dependency metadata or design that requires an automated integration test during implementation.
- `DEFERRED OUT OF V1` — Explicitly out of V1 scope with preserved V2 extension points.

---

## 1. Executive Summary & Architectural Verdict

OpenAutomate can support **My Local PC (`PERSONAL_AGENT`)** execution alongside **Server Grid (`DISTRIBUTED_GRID`)** and **Local Engine (`LOCAL_ENGINE`)** by building on `worker/` (`WorkerApplication`, `WorkerLifecycleManager`, `WorkerControlPlaneClient`, `RemoteExecutionRunner`) and `execution-core/` (`StepExecutor`, `PlaywrightLocatorResolver`, `NetworkSafetyValidator`).

### Revision 2.6 Final Audit Closure
1. **Finding A — Complete Keyset Refresh, Freshness & Control Plane Trust Boundary (Sections 12.3–12.4):** Specifies all 10 sequence/digest comparison cases (`candidate < cached`, `candidate == cached`, `candidate > cached`, `server < cached`, `server == cached`, `candidate != server`, same-sequence equivocation, fresh install, lost-cache reinstall, stale/inconsistent Control Plane metadata) and explicitly defines the compromised-Control-Plane threat boundary.
2. **Finding B — `cancelAckToken` Lifecycle & Committed `CANCEL_PENDING` Guard (Sections 5.2, 7.2, 7.5, 11):** Requires `executions.status == CANCEL_PENDING` before `/cancel-ack` is accepted (a `cancelAckToken` cannot independently cancel a running execution), fixes token expiration at `recoveryDeadline` once heartbeats stop/revoked, and enforces atomic single-use `cancel_ack_consumed_at` under `PESSIMISTIC_WRITE`.
3. **Finding C — Exact `30s` and `120s` Timeout Boundaries (Section 7.4):** Reconciles strict `<` (`last_heartbeat_at < clock_timestamp() - INTERVAL '30 seconds'`) in `StaleExecutionAssignmentSweeperTask.java:68` and contrasts `SHARED_GRID` `30s` recovery (`line 130`) with `PERSONAL_AGENT` `120s` (`lastSuccessfulHeartbeatAt + 90s + 30s`) across all 6 boundary points (`<30s`, `=30s`, `>30s`, `<120s`, `=120s`, `>120s`).
4. **Finding D — Whole-Module Reconciliation (Sections 3–19):** Verified `worker/pom.xml` (`spring-boot-starter-amqp` must be disabled/excluded for Local Agent), `V1` `uq_worker_assignments_fencing` & `fk_executions_current_assignment`, observability/diagnostics, and Phase 1–4 acceptance criteria.

*(Note: The `75–80%` worker-runtime reuse estimate remains an `UNVERIFIED ASSUMPTION` until measured in Phase 1.)*

---

## 2. Explicit Scope Exclusions (Preserved Verbatim)

By explicit product decision, **Section 14 (Browser & Local-Network Policy)** and **Section 15 (Artifact Upload, Privacy & Cleanup)** remain **verbatim unchanged** and are not reopened as blockers.

---

## 3. Execution-Target Compatibility, Suite/Schedule Contracts & Creation Paths

### 3.1 Verified Existing `Execution Runner Dispatch` Behavior (`VERIFIED EXISTING BEHAVIOR`)

| Layer | Repository-Relative Source Path & Symbols | Verified Existing Behavior |
| :--- | :--- | :--- |
| **Frontend Settings** | `frontend/src/utils/executionSettings.ts` (`ExecutionSettings`, `toExecutionRequestPayload`, `toSuiteExecutionPayload`) | `distributed?: boolean` defaults to `true` in `localStorage` (`openautomate_execution_settings_v1`). `toExecutionRequestPayload` sends `distributed`; `toSuiteExecutionPayload` **omits** `distributed`. |
| **Frontend Dispatch UI** | `frontend/src/components/execution/ExecutionSettingsModal.tsx` | Renders `'DISTRIBUTED GRID'` (`distributed !== false`) vs `'LOCAL ENGINE'` (`distributed === false`). |
| **Single Test Routing** | `backend/src/main/java/com/openautomate/service/execution/ExecutionService.java:456-458` | Exact live expression: `boolean isDistributed = Boolean.TRUE.equals(execRequest.isDistributed()) \|\| (!Boolean.FALSE.equals(execRequest.getDistributed()) && dispatchService != null && dispatchService.hasActiveWorkers());` |
| **Suite & Schedule Routing** | `backend/src/main/java/com/openautomate/service/suite/SuiteExecutionService.java:1116,1135-1137,1434`, `SuiteScheduleService.java:506-524` | `StartSuiteExecutionRequest` has no `distributed` field. `SuiteExecutionService` injects `openautomate.grid.enabled:true` and forces `tcExecReq.setDistributed(gridEnabled)` for isolated/parallel runs; `SHARED_SESSION` calls `executionService.executeWithSession(...)` in-process on the Control Plane. |
| **Suite Failure Policies & Finalization** | `SuiteExecutionService.java:1083-1087,1165-1172,1220-1268,1362-1369,1470-1479` | `FailurePolicy` supports `STOP_ON_FAILURE` and `CONTINUE_ON_FAILURE`. Under `STOP_ON_FAILURE`, remaining unsubmitted suite items are marked `TestCaseExecutionSummaryStatus.NOT_RUN` (`notRun++`). Finalization follows `ERROR > CANCELLED > FAILED > PASSED`, **but** the `else` branch at `line 1265` currently sets `PASSED` if no `ERROR`/`FAILED`/`CANCELLED` child exists—requiring a guard for `notRun > 0` / pinned-agent disconnect (Section 7.5). |
| **Legacy Mode Inference** | `backend/src/main/java/com/openautomate/repository/entity/ExecutionEntity.java:323-328` | `executions` has no `execution_target` or `distributed` column. `toModel()` heuristically infers `distributed = true` if `claimedByWorker` is non-blank and does not start with `"pool-"`, `"main"`, or `"http-nio-"`. |

#### Verified Legacy `distributed` Routing Table (`ExecutionService.startExecution`)
| Existing `distributed` Value | Existing Behavior |
| :--- | :--- |
| `true` | `DISTRIBUTED_GRID` (throws `IllegalStateException` if `dispatchService == null`) |
| `false` | `LOCAL_ENGINE` (in-process Playwright on Control Plane JVM) |
| `null` | `DISTRIBUTED_GRID` if `dispatchService != null && dispatchService.hasActiveWorkers()`; otherwise `LOCAL_ENGINE` |

### 3.2 Three-Target Model & Request Compatibility (`PROPOSED REVISION 2.6 ARCHITECTURE`)

The three destinations are strictly distinct:
- **`LOCAL_ENGINE`** — In-process Playwright execution inside the Control Plane JVM.
- **`DISTRIBUTED_GRID`** — Shared server-side Grid worker pool (`ROLE_GRID_WORKER`).
- **`PERSONAL_AGENT`** — Execution on the authenticated user's paired Local PC (`ROLE_PERSONAL_AGENT`).

#### Request Precedence Table (`ExecutionRequest`: `executionTarget` + `distributed`)
| `executionTarget` | `distributed` | Resolved Target / Response |
| :--- | :--- | :--- |
| `null` | `true` / `false` / `null` | Preserves **exact legacy behavior** for external REST/CI callers (`DISTRIBUTED_GRID` / `LOCAL_ENGINE` / `hasActiveWorkers()` fallback). |
| `LOCAL_ENGINE` | `null` or `false` | `LOCAL_ENGINE`. |
| `LOCAL_ENGINE` | `true` | **`400 Bad Request`** (explicit conflict). |
| `DISTRIBUTED_GRID` | `null` or `true` | `DISTRIBUTED_GRID`. |
| `DISTRIBUTED_GRID` | `false` | **`400 Bad Request`** (explicit conflict). |
| `PERSONAL_AGENT` | `null` or `true` | `PERSONAL_AGENT` (queued via `ExecutionDispatchService` with `target_scope='PERSONAL_AGENT'`). |
| `PERSONAL_AGENT` | `false` | **`400 Bad Request`** (explicit conflict). |

- **Non-Rolling-Upgrade Client Compatibility (Retained):** Coordinated application replacement upgrades backend and frontend together (Section 10.3), so **no mixed-version backend capability negotiation or frontend backend-version gating is needed**. External REST callers sending `distributed` without `executionTarget` and existing browser `localStorage` (`openautomate_execution_settings_v1`) entries lacking `executionTarget` hydrate cleanly as above.

### 3.3 Historical Migration & All Execution Creation Paths
Historical `executions` rows remain `execution_target = NULL` (`LEGACY_UNKNOWN` semantically; `ExecutionEntity.toModel()` preserves its `claimedByWorker` heuristic **only when `execution_target IS NULL`**).

Every **new** execution row resolves a non-null `execution_target` via a single shared **`ExecutionTargetResolver.resolve(...)`** component before persistence:

| # | Creation Path (`VERIFIED EXISTING` Entry Point) | Target Resolution (`PROPOSED REVISION 2.6`) |
| :--- | :--- | :--- |
| 1 | **Direct Test Case** (`ExecutionService.startExecution`) | `ExecutionTargetResolver.resolve(execRequest, dispatchService)` using Section 3.2 precedence. |
| 2 | **Data-Driven Multi-Iteration** (`ExecutionService.executeMultiIteration`, including `SKIPPED` children at line 686) | Parent resolves via `ExecutionTargetResolver`; `cloneRequestForIteration` copies `executionTarget` + `targetWorkerId` to **all** child iterations, including `SKIPPED` fail-fast records. |
| 3 | **`SHARED_SESSION` Execution** (`ExecutionService.executeWithSession:950`) | Always resolves to `LOCAL_ENGINE` (rejects `PERSONAL_AGENT` with `400`). |
| 4 | **Test Suite Child Runs** (`SuiteExecutionService:1116,1434`) | Copies suite-level `executionTarget` + resolved `targetWorkerId` onto every child `ExecutionRequest` (rejecting invalid targets at suite start). |
| 5 | **Scheduled Suite Runs** (`SuiteScheduleService.processDueOccurrence:506`) | Resolves via `gridEnabled ? DISTRIBUTED_GRID : LOCAL_ENGINE` (`PERSONAL_AGENT` `DEFERRED OUT OF V1`). |
| 6 | **UI Re-run / Retry** (`TestCaseListSection`, `TestCaseEditor` `onReRun`) | Calls `POST /executions` with preserved `executionTarget` / `distributed`, routed through path 1. |

- **Enforcement:** `ExecutionEntity` copies `executionTarget` in `fromModel(...)` and validates `@PrePersist` non-null for new entities, while PostgreSQL enforces `CHECK (execution_target IS NULL OR execution_target IN ('LOCAL_ENGINE', 'DISTRIBUTED_GRID', 'PERSONAL_AGENT'))` so historical `NULL` rows remain valid.

### 3.4 V1 Fail-Fast, Single-Agent Suite & Schedule Decisions

| Workflow | V1 Decision | Exact Contract & Behavior |
| :--- | :--- | :--- |
| **Offline Agent Policy** | **Option A — V1 Fail-Fast (`409 Conflict`)** | If `executionTarget == PERSONAL_AGENT` and either the pinned `targetWorkerId` is `OFFLINE`/`TERMINATED`/`revoked` or (when unpinned) the user has zero `ONLINE` agents, `startExecution` / `startSuiteExecution` **immediately returns `409 Conflict`**. Queue-and-wait is `DEFERRED OUT OF V1`. |
| **Test Suite Agent Selection** | **Option A — Single-Agent Suite** | Resolves **one** eligible `ONLINE` agent at suite start (explicit `targetWorkerId` or user's most recently heartbeating `ONLINE` agent) and **pins all child executions** in `suite_executions` to that `targetWorkerId`. Multi-agent suite sharding is `DEFERRED OUT OF V1`. |
| **`SHARED_SESSION` Suites** | **`LOCAL_ENGINE` Only** | `SuiteExecutionService` (`lines 1135-1137`) runs `SHARED_SESSION` in-process on Control Plane. Combining `SHARED_SESSION` with `PERSONAL_AGENT` returns `400 Bad Request`. |
| **Scheduled Suites** | **`DEFERRED OUT OF V1`** | V1 schedules remain `DISTRIBUTED_GRID` / `LOCAL_ENGINE` only. |

---

## 4. Target Architecture, Worker Reuse & System Topology

```mermaid
flowchart LR
    subgraph UserDevice["User's PC (Windows / macOS / Linux)"]
        BrowserUI["OpenAutomate Web App\n(Browser Tab)"]
        Agent["OpenAutomate Local Agent\n(Java 21 CLI / User Space — No AMQP/DB/Redis)"]
        Keyring["OS Credential Store\n(Keychain / WinCred / Secret Service)"]
        Playwright["Playwright Java +\nLocal Browsers (Headed/Headless)"]
        LocalTarget["localhost / VPN / Internal App"]
        Agent <--> Keyring
        Agent --> Playwright
        Playwright --> LocalTarget
    end

    subgraph ControlPlane["OpenAutomate Control Plane (Server)"]
        API["REST API & Auth\n(User Session + ROLE_PERSONAL_AGENT)"]
        Dispatch["ExecutionDispatchService\n(PostgreSQL SKIP LOCKED)"]
        Recovery["Lease & Recovery Sweeper\n(GridExecutionRecoveryService)"]
        Storage["Artifact Storage\n(Screenshots / Video / Trace)"]
        LocalEngine["LOCAL_ENGINE\n(In-Process Playwright)"]
    end

    subgraph SharedGrid["Server Grid Workers"]
        GridWorker["Grid Worker Daemon\n(ROLE_GRID_WORKER)"]
    end

    BrowserUI <-->|"HTTPS (Session/CSRF)"| API
    Agent -->|"Outbound HTTPS Only\n(Poll / Lease / Heartbeat / Artifacts)"| API
    API --> Dispatch
    Dispatch --> Recovery
    API --> Storage
    API --> LocalEngine
    GridWorker -->|"Outbound HTTPS Only\n(owk_boot_ / owk_sess_)"| API
```

- **`worker/` & `execution-core/` Isolation Audit (`VERIFIED EXISTING BEHAVIOR` + `PROPOSED`):** `worker/pom.xml:37` currently declares `spring-boot-starter-amqp` (used by `WorkerDrainPublisher`), whereas `execution-core/` provides `StepExecutor`, `PlaywrightLocatorResolver`, and `NetworkSafetyValidator`. The Local Agent **must never** connect to RabbitMQ, Redis, or PostgreSQL; therefore, Phase 1 disables/excludes AMQP auto-configuration (`WorkerDrainPublisher` / `spring.rabbitmq`) in Local Agent builds so only outbound HTTPS (`WorkerControlPlaneClient`) is active.

---

## 5. Authentication, Pairing, Revocation & `cancelAckToken`

### 5.1 Current Worker Auth (`VERIFIED EXISTING BEHAVIOR`)
- `GridBootstrapAuthenticationFilter` + `GridBootstrapTokenValidator` validate shared `OPENAUTOMATE_GRID_BOOTSTRAP_TOKEN` (`owk_boot_...`).
- `GridSessionTokenService` issues `owk_sess_<keyId>_<secret>` (SHA-256 hashed in `execution_workers.session_token_hash`, 30s TTL extended on heartbeat) with authority `ROLE_GRID_WORKER`.
- `execution_workers` PK is composite `(worker_id, worker_incarnation_id)` (`V1__init_openautomate_platform.sql:669`).

### 5.2 Credential Lifecycle, Administrative Revocation & `cancelAckToken` (`PROPOSED REVISION 2.6 ARCHITECTURE`)
- `local_agent_credentials.worker_id` (`VARCHAR(64)`, `UNIQUE`) is the **logical persistent identity** of a paired PC across restarts and reinstalls (NOT a FK to `execution_workers`, whose PK is composite `(worker_id, worker_incarnation_id)` per process boot).
- `local_agent_credentials.owner_user_id` references `users(id)` (`ON DELETE CASCADE`); `execution_workers` adds nullable `owner_user_id UUID REFERENCES users(id) ON DELETE SET NULL` and `worker_scope VARCHAR(32) NOT NULL DEFAULT 'SHARED_GRID'`.
- **Immediate Credential Invalidation on Revocation (`DELETE /api/v1/local-agents/{workerId}`):**
  1. Sets `local_agent_credentials.revoked_at = clock_timestamp()`.
  2. Clears `execution_workers.session_token_hash` and transitions active incarnations to `TERMINATED` (blocking all `/poll`, `/auth/session`, `/heartbeat`, `/start`, `/complete`, `/artifacts`, `/security-events` calls immediately with `401 Unauthorized`).
  3. Transitions `QUEUED` assignments to `CANCELLED`, unstarted `DISPATCHED` (`started_at IS NULL`) assignments to `CANCELLED` (fenced), and started assignments (`RUNNING` / `WAITING_FOR_USER` / `CANCEL_PENDING`) to **`CANCEL_PENDING`** (`cancellation_reason = 'AGENT_REVOKED'`).
- **Scoped `cancelAckToken` Lifecycle (`Finding B`):**
  - Minted at assignment claim (`pollAndClaimAssignment`) as a 256-bit random token; `SHA-256` stored in `execution_worker_assignments.cancel_ack_token_hash` with `cancel_ack_consumed_at IS NULL`.
  - **Usable ONLY When `executions.status == CANCEL_PENDING`:** `POST .../cancel-ack` rejects (`409 INVALID_STATE_FOR_CANCEL_ACK`) if `executions.status` is `RUNNING`, `WAITING_FOR_USER`, or terminal—so a `cancelAckToken` can **never** independently cancel an active execution without a committed cancellation/revocation request.
  - **Expiration Semantics:** While `RUNNING` / `WAITING_FOR_USER`, `recoveryDeadline` advances on heartbeats, but `cancelAckToken` is unusable because status is not `CANCEL_PENDING`. The moment cancellation/revocation occurs, **no further heartbeats can advance `lastSuccessfulHeartbeatAt`**, so `recoveryDeadline = lastSuccessfulHeartbeatAt + 120s` becomes **fixed** (and `cancel_ack_expires_at` is pinned to `recoveryDeadline` upon entering `CANCEL_PENDING`).
  - **Strict Binding & Single-Use:** Validated against `(worker_id, worker_incarnation_id, assignment_id, execution_id, claim_generation, operation == "CANCEL_ACK_ONLY", now < recoveryDeadline, cancel_ack_consumed_at IS NULL)`. Under `PESSIMISTIC_WRITE` (`executions` then `execution_worker_assignments`), first-commit wins: valid `/cancel-ack` before `recoveryDeadline` sets `cancel_ack_consumed_at = clock_timestamp()` and `executions.status = CANCELLED`; if recovery timeout commits first, `executions.status = ERROR (WORKER_CRASH_OR_TIMEOUT)` and late `/cancel-ack` returns `409 ASSIGNMENT_FENCED`.

### 5.3 Atomic Pairing Transaction (`PROPOSED REVISION 2.6 ARCHITECTURE`)
`POST /api/v1/local-agents/register` executes inside a **single `@Transactional` Spring method**:
1. Atomically consumes the 5-min single-use pairing code (`UPDATE local_agent_pairing_tokens SET consumed_at = clock_timestamp(), consumed_by_worker_id = :workerId WHERE token_hash = :hash AND consumed_at IS NULL AND expires_at > clock_timestamp() RETURNING id, user_id`; 0 rows -> `401/409`).
2. Inserts `local_agent_credentials` (`oat_pa_...` SHA-256 hash) and `execution_workers` (`PERSONAL_AGENT`) + mints `owk_sess_...` in the **same PostgreSQL transaction**.
3. Audits `LOCAL_AGENT_PAIRED` in `security_audit_events`.

---

## 6. Cross-Platform Credential Storage & Packaging

| OS / Environment | Primary Mechanism | Detection | Unavailable / Headless Behavior |
| :--- | :--- | :--- | :--- |
| **macOS** | **macOS Keychain** | Probe Keychain access on startup | Fail persistence with actionable error; offer ephemeral in-memory mode. |
| **Windows** | **Windows Credential Manager** | Probe user credential vault | Fail with actionable error if user vault unavailable. |
| **Linux (Desktop)** | **Secret Service D-Bus** (`org.freedesktop.secrets`) | Check `DBUS_SESSION_BUS_ADDRESS` + probe `org.freedesktop.secrets` | Fall through to explicit Headless Linux policy below. |
| **Linux (Headless / No Keyring)** | **Ephemeral In-Memory (Default)** — never silent plaintext; **never** encrypted file beside its decryption key | `DBUS_SESSION_BUS_ADDRESS` unset or `org.freedesktop.secrets` absent | Hold `oat_pa_...` in memory only (re-pair on restart). Explicit opt-ins: `--credential-store=encrypted-file` (`OPENAUTOMATE_KEYSTORE_PASSPHRASE_FD`, `PBKDF2`/`Argon2id` + `AES-256-GCM`) or `--allow-plaintext-credentials` (`0600` file with warning). |

- **Packaging & Browsers:** CLI/background agent packaged via per-platform `jlink` + `jpackage` (Windows x64, macOS Intel/Apple Silicon, Linux x64); Playwright CLI downloads browsers on first launch (no Tauri/Electron tray in V1; tray UI `DEFERRED OUT OF V1`).

---

## 7. Complete Execution State Machine, Recovery Timing, Revocation & Suite Disconnect

### 7.1 Canonical `OUTCOME_UNKNOWN` & Terminal-State Definitions
- **All 10 `ExecutionStatus` values (`VERIFIED EXISTING`):**
  - **Non-Terminal:** `QUEUED`, `DISPATCHED`, `RUNNING`, `WAITING_FOR_USER`, `CANCEL_PENDING`.
  - **Terminal:** `PASSED`, `FAILED`, `ERROR` (confirmed execution error OR unknown outcome), `CANCELLED` (confirmed stopped before start or confirmed `/cancel-ack`), `SKIPPED` (not executed, e.g., fail-fast skipped data-driven iteration at `ExecutionService.java:686`).
- **Confirmed Error vs Unknown Outcome:** Confirmed errors use `failure_category IN ('EXECUTION_ERROR', 'STEP_ERROR', 'INFRASTRUCTURE_ERROR', 'SHARED_SESSION_CONTEXT_LOST', 'DEAD_LETTER')`; unknown outcomes use **`failure_category = 'WORKER_CRASH_OR_TIMEOUT'`** (`OUTCOME_UNKNOWN`, never auto-retried once `started_at IS NOT NULL`).

### 7.2 Complete State-Transition Table (100% Parity with Section 7.6 Diagram)

| From | Event / Trigger | To | Terminal? | Authority | DB Transaction / Guard |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `[*]` | Enqueue `PERSONAL_AGENT` / `DISTRIBUTED_GRID` | `QUEUED` | No | `ExecutionService` | Insert `executions` + `execution_dispatch_queue` |
| `[*]` | Fail-fast skips data-driven child (`ExecutionService:686`) | `SKIPPED` | Yes | `ExecutionService` | Record child `SKIPPED` before dispatch |
| `QUEUED` | Agent polls & claims (`SKIP LOCKED`) | `DISPATCHED` | No | `ExecutionDispatchService` | `pollAndClaimAssignment`: `claim_generation=1`, `leaseDuration=90s`, mints `cancelAckToken` |
| `QUEUED` | User cancels, agent revoked, OR pinned suite disconnect confirmed before claim | `CANCELLED` | Yes | `ExecutionService` / `GridExecutionRecoveryService` | `cancelQueuedExecution` / `cancelUnstartedPinnedChild` + `executions` lock |
| `DISPATCHED` | Recoverable rejection (`started_at IS NULL && attempts < maxAttempts`) | `QUEUED` | No | `ExecutionDispatchService` | `rejectAssignment`: backoff requeue (only when target agent not `TERMINATED`/revoked) |
| `DISPATCHED` | Lease expires before `/start` (`started_at IS NULL`, Shared Grid or online Personal Agent) | `QUEUED` | No | `GridExecutionRecoveryService` | `reclaimStaleUnstartedDispatch`: `claim_generation++`, assignment `FENCED` |
| `DISPATCHED` | Non-recoverable rejection or `attempts >= maxAttempts` | `ERROR` | Yes | `ExecutionDispatchService` | `rejectAssignment`: `DEAD_LETTER`, `failure_category='DEAD_LETTER'` |
| `DISPATCHED` | User cancels, agent revoked, OR pinned suite disconnect before `/start` (`started_at IS NULL`) | `CANCELLED` | Yes | `ExecutionService` / `GridExecutionRecoveryService` | Lock `executions` + `assignments`; fence assignment |
| `DISPATCHED` | Agent sends `/start` (`started_at` set) | `RUNNING` | No | `ExecutionDispatchService` | Validates 5-tuple `(assignment_id, execution_id, worker_id, incarnation_id, claim_generation)`; updates `lastSuccessfulHeartbeatAt` |
| `RUNNING` | Agent hits `PAUSE_FOR_USER` | `WAITING_FOR_USER` | No | `ExecutionDispatchService` | `pauseAssignment` sets `pause_expires_at` |
| `WAITING_FOR_USER` | User resumes (`POST /resume`) | `RUNNING` | No | `ExecutionService` | `findByIdForUpdate`; sets `resumed_at` & optional `resume_artifact_id` |
| `WAITING_FOR_USER` | User requests cancel OR agent is administratively revoked | `CANCEL_PENDING` | No | `ExecutionService` / `GridCancellationWatchdogService` | `findByIdForUpdate`; sets `cancellation_requested_at` & pins `cancel_ack_expires_at = recoveryDeadline` |
| `WAITING_FOR_USER` | `pause_expires_at` expires OR `recoveryDeadline` (`120s`) expires | `ERROR` | Yes | `GridExecutionRecoveryService` | `failure_category='WORKER_CRASH_OR_TIMEOUT'` (`OUTCOME_UNKNOWN`) |
| `RUNNING` | User requests cancel OR agent is administratively revoked | `CANCEL_PENDING` | No | `ExecutionService` / `GridCancellationWatchdogService` | `findByIdForUpdate`; sets `cancellation_requested_at` & pins `cancel_ack_expires_at = recoveryDeadline` |
| `RUNNING` | Agent reports `PASSED` | `PASSED` | Yes | `ExecutionDispatchService` | `completeExecutionAtomic` + `claim_generation` |
| `RUNNING` | Agent reports `FAILED` | `FAILED` | Yes | `ExecutionDispatchService` | `completeExecutionAtomic` + `claim_generation` |
| `RUNNING` | Agent reports confirmed error (`EXECUTION_ERROR`) | `ERROR` | Yes | `ExecutionDispatchService` | `completeExecutionAtomic` (`failure_category='EXECUTION_ERROR'`) |
| `RUNNING` | `recoveryDeadline` (`lastSuccessfulHeartbeatAt + 120s`) expires / crash | `ERROR` | Yes | `GridExecutionRecoveryService` / Sweeper | `recoverInterruptedExecution`: `failure_category='WORKER_CRASH_OR_TIMEOUT'` (`OUTCOME_UNKNOWN`) |
| `CANCEL_PENDING` | Valid `/cancel-ack` (`owk_sess_...` or `cancelAckToken`) before `recoveryDeadline` | `CANCELLED` | Yes | `GridCancellationWatchdogService` | Consumes `cancel_ack_token_hash` + `finalizeCancellationFenced` + assignment `CANCELLED` |
| `CANCEL_PENDING` | Agent reports `PASSED` before `/cancel-ack` (non-revoked only) | `PASSED` | Yes | `ExecutionDispatchService` | `completeExecutionAtomic` (first-committed terminal state wins) |
| `CANCEL_PENDING` | Agent reports `FAILED` before `/cancel-ack` (non-revoked only) | `FAILED` | Yes | `ExecutionDispatchService` | `completeExecutionAtomic` (first-committed terminal state wins) |
| `CANCEL_PENDING` | Agent reports confirmed error before `/cancel-ack` (non-revoked only) | `ERROR` | Yes | `ExecutionDispatchService` | `completeExecutionAtomic` (`failure_category='EXECUTION_ERROR'`) |
| `CANCEL_PENDING` | `recoveryDeadline` (`lastSuccessfulHeartbeatAt + 120s`) expires without `/cancel-ack` | `ERROR` | Yes | `GridExecutionRecoveryService` | `failure_category='WORKER_CRASH_OR_TIMEOUT'` (`OUTCOME_UNKNOWN`) |

### 7.3 Cancellation vs Completion Race Strategy (`VERIFIED EXISTING` + `PROPOSED`)
Both `ExecutionDispatchService` and `GridCancellationWatchdogService` acquire `PESSIMISTIC_WRITE` (`findByIdForUpdate`) on **`executions` first, then `execution_worker_assignments`** (`GridCancellationWatchdogService.java:130-131`), enforcing the 5-tuple + `!isTerminal()`:
- First-committed terminal transition wins; subsequent late messages see `isTerminal() == true` or mismatched `claim_generation` and receive `409 ASSIGNMENT_FENCED`.

### 7.4 Exact `30s` and `120s` Recovery Boundaries (`Finding C`)

#### A. Verified Existing `SHARED_GRID` Timing vs. Proposed `PERSONAL_AGENT` Timing
- **Verified Existing `SHARED_GRID` (`StaleExecutionAssignmentSweeperTask.java:64-133`):**
  - `sweepOfflineWorkers()` (`lines 64–69`) uses strict `<`: `last_heartbeat_at < clock_timestamp() - INTERVAL '30 seconds'` (marks `execution_workers.status = 'OFFLINE'`).
  - `sweepInterruptedExecutions()` (`lines 124–133`) recovers `SHARED_GRID` `RUNNING` (`started_at IS NOT NULL`) runs at `e.last_heartbeat_at < clock_timestamp() - INTERVAL '30 seconds'`.
- **Proposed `PERSONAL_AGENT` 120-Second Recovery Deadline:**
  - `PERSONAL_AGENT` uses `recoveryDeadline = lastSuccessfulHeartbeatAt + leaseDuration (90s) + gracePeriod (30s) = lastSuccessfulHeartbeatAt + 120 seconds`, anchored strictly to `executions.last_heartbeat_at` (`clock_timestamp()` updated on `/start` and every `15s` `/heartbeat`).
  - **Deadline Movement:** Advances on every valid `/heartbeat` while active and non-revoked; becomes **fixed** immediately when heartbeats stop, the worker is revoked, or `TERMINATED`.

#### B. Exact Boundary Behavior (`elapsed = now - lastSuccessfulHeartbeatAt`)

| Boundary Point | `execution_workers` (`OFFLINE` Signal) | `PERSONAL_AGENT` Assignment / Execution |
| :--- | :--- | :--- |
| **1. Immediately before `30s`** (`elapsed = 29.999s`) | Remains `ONLINE` / `BUSY` (eligible for dispatch) | Normal execution |
| **2. Exactly at `30s`** (`elapsed = 30.000s`) | **Not yet `OFFLINE`** under strict `<` (`last_heartbeat_at < now - 30s`) | Normal execution |
| **3. Immediately after `30s`** (`elapsed = 30.001s`) | Marked **`OFFLINE`** by `sweepOfflineWorkers` (early liveness signal; stops new dispatch; adds `0s` to `recoveryDeadline`) | **Still active** — `PERSONAL_AGENT` does **not** recover at `30s` (unlike `SHARED_GRID`) |
| **4. Immediately before `120s`** (`elapsed = 119.999s`) | `OFFLINE` (unless reconnected) | Same incarnation may still heartbeat (advancing `recoveryDeadline`) or send `/cancel-ack` if `CANCEL_PENDING` |
| **5. Exactly at `120s`** (`now == recoveryDeadline`) | `OFFLINE` | **Deadline reached** (`now >= recoveryDeadline`); eligible for authoritative recovery (`GridExecutionRecoveryService`) |
| **6. Immediately after `120s`** (`elapsed = 120.001s`) | `OFFLINE` | Authoritative recovery under `PESSIMISTIC_WRITE` (`executions` then `assignments`): started -> `ERROR (WORKER_CRASH_OR_TIMEOUT)`; unstarted pinned-suite -> `CANCELLED`. Late messages -> `409 ASSIGNMENT_FENCED`. |

### 7.5 Suite Disconnect Triggers, Revocation & Child Terminal States

- **Ordinary Test Failure vs. Infrastructure Failure:** `STOP_ON_FAILURE` and `CONTINUE_ON_FAILURE` keep their existing meanings for ordinary test failures; pinned `PERSONAL_AGENT` disconnect/revocation is a **fatal suite infrastructure failure** that stops the suite under **both** policies (no silent migration).
- **6 Disconnect/Revocation Triggers:** (1) graceful `/deregister` (`TERMINATED`, immediate stop), (2) administrative revocation (`DELETE /local-agents/{workerId}`, `owk_sess_` cleared immediately, started -> `CANCEL_PENDING` up to `recoveryDeadline` for `cancelAckToken`), (3) new-incarnation boot (`TERMINATED` on old incarnation; started old children never migrate), (4) `> 30s` stale heartbeat (`OFFLINE`, waits until `recoveryDeadline`), (5) `90s` lease expiry before `/start` while `OFFLINE`/`TERMINATED`, and (6) `120s` `recoveryDeadline` expiry (authoritative abort).
- **7 Child Outcomes & `NOT_RUN` Guard:** `QUEUED` -> `CANCELLED`; `DISPATCHED (started_at IS NULL)` -> `CANCELLED` + fenced; `RUNNING` / `WAITING_FOR_USER` / `CANCEL_PENDING` -> `ERROR (WORKER_CRASH_OR_TIMEOUT)` on disconnect (or `CANCEL_PENDING` -> `CANCELLED` on valid `/cancel-ack` before `recoveryDeadline`, else `ERROR / WORKER_CRASH_OR_TIMEOUT` on revocation); Already Terminal & `SKIPPED` -> unchanged; unsubmitted items -> `NOT_RUN`. In `SuiteExecutionService.java:1265`, `else -> PASSED` **must** guard `notRun == 0 && !pinnedAgentDisconnected` so `NOT_RUN` never yields `PASSED`.

### 7.6 Updated State Machine Diagram (Exact 1:1 Match with Table 7.2)

```mermaid
stateDiagram-v2
    [*] --> QUEUED: Enqueue PERSONAL_AGENT / GRID
    [*] --> SKIPPED: Fail-fast skips child iteration
    QUEUED --> DISPATCHED: Agent polls & claims (lease 90s)
    QUEUED --> CANCELLED: User cancels / revoked / pinned disconnect
    DISPATCHED --> QUEUED: Recoverable reject / lease expires before /start
    DISPATCHED --> ERROR: Non-recoverable reject / maxAttempts (DEAD_LETTER)
    DISPATCHED --> CANCELLED: User cancels / revoked / pinned disconnect before /start
    DISPATCHED --> RUNNING: Agent sends /start (started_at set)
    RUNNING --> WAITING_FOR_USER: PAUSE_FOR_USER step
    WAITING_FOR_USER --> RUNNING: User resumes (POST /resume)
    WAITING_FOR_USER --> CANCEL_PENDING: User cancels OR agent revoked
    WAITING_FOR_USER --> ERROR: Pause timeout / recoveryDeadline 120s (WORKER_CRASH_OR_TIMEOUT)
    RUNNING --> PASSED: Agent reports PASSED
    RUNNING --> FAILED: Agent reports FAILED
    RUNNING --> ERROR: Confirmed error OR recoveryDeadline 120s (WORKER_CRASH_OR_TIMEOUT)
    RUNNING --> CANCEL_PENDING: User cancels OR agent revoked
    CANCEL_PENDING --> CANCELLED: Valid /cancel-ack before recoveryDeadline
    CANCEL_PENDING --> PASSED: Agent completes PASSED before /cancel-ack
    CANCEL_PENDING --> FAILED: Agent completes FAILED before /cancel-ack
    CANCEL_PENDING --> ERROR: Confirmed error OR recoveryDeadline 120s (WORKER_CRASH_OR_TIMEOUT)
    PASSED --> [*]
    FAILED --> [*]
    ERROR --> [*]
    CANCELLED --> [*]
    SKIPPED --> [*]
```

---

## 8. Revalidation of Prior Architecture Decisions (1–14)

All 14 settled architectural decisions remain closed: 3-target routing (`LOCAL_ENGINE`, `DISTRIBUTED_GRID`, `PERSONAL_AGENT`), `SHARED_SESSION` on `LOCAL_ENGINE`, Server Grid preserved, single-agent V1 suites, scheduled `PERSONAL_AGENT` & offline wait-queue `DEFERRED OUT OF V1`, `ERROR (WORKER_CRASH_OR_TIMEOUT)` without auto-retry, ephemeral Linux headless credentials, CLI-first (no tray UI in V1), coordinated application replacement (no rolling upgrades), `worker/` & `execution-core/` reuse (with AMQP disabled; `75–80%` unverified), and verbatim Section 14 & Section 15 policies.

---

## 9. Multi-User & Project Isolation Model

1. **Enqueue-Time:** `ExecutionService` / `SuiteExecutionService` verifies `ProjectSecurityService` (`TEST_EXECUTE`) and verifies `targetWorkerId` belongs to `currentUser.id` and is `ONLINE`.
2. **Poll-Time (`SKIP LOCKED`):** `PERSONAL_AGENT` workers (`ROLE_PERSONAL_AGENT`) only claim `target_scope = 'PERSONAL_AGENT' AND target_owner_user_id = :principalOwnerUserId AND (target_worker_id IS NULL OR target_worker_id = :principalWorkerId)`.
3. **Mid-Execution Revocation:** `owk_sess_...` is invalidated immediately; only the single-use `cancelAckToken` may submit `/cancel-ack` while `status == CANCEL_PENDING` before `recoveryDeadline`.

---

## 10. Database Schema, Flyway `12.4.0` Verification & Coordinated Deployment

### 10.1 Verified Schema & Flyway Boundary (`VERIFIED EXISTING` + `PROPOSED`)
- **Existing V1 Fencing (`V1__init_openautomate_platform.sql:697-757`):** `execution_worker_assignments` already enforces `uq_worker_assignments_fencing UNIQUE (assignment_id, execution_id, worker_id, worker_incarnation_id, claim_generation)` referenced by `fk_executions_current_assignment`.
- **Flyway Version (`pom.xml:28`, `backend/pom.xml:162-171`):** `spring-boot.version = 4.1.2` → **`flyway.version = 12.4.0`**. `SqlScriptMetadata` in `flyway-core-12.4.0.jar` confirms `.conf` + `executeInTransaction`, while runtime discovery of `V5__personal_agent_concurrent_indexes.sql.conf` and non-transactional PostgreSQL execution remain **`IMPLEMENTATION-TIME VERIFICATION REQUIRED`**.

### 10.2 Two-Migration Split, Integration Test & Invalid-Index Recovery
1. **`V4__personal_agent_support.sql` (Transactional):** `local_agent_pairing_tokens`, `local_agent_credentials`, nullable/defaulted columns on `executions`, `execution_workers`, `execution_worker_assignments` (`cancel_ack_token_hash`, `cancel_ack_expires_at`, `cancel_ack_consumed_at`), `execution_dispatch_queue`, and `ck_executions_target`.
2. **`V5__personal_agent_concurrent_indexes.sql` + `.sql.conf` (`executeInTransaction=false`):** `CREATE INDEX CONCURRENTLY IF NOT EXISTS` for `PERSONAL_AGENT` poll & execution history queries.
   - **7-Step Invalid-Index Recovery:** Query `pg_index WHERE NOT indisvalid` → confirm name/table → `DROP INDEX CONCURRENTLY IF EXISTS <schema>.<index_name>` → confirm removal → run **`flyway repair`** (manual `flyway_schema_history` edit strictly last-resort fallback) → re-run `V5` → verify `indisvalid && indisready`.

### 10.3 Coordinated Application Replacement Deployment Sequence (No Rolling Upgrades)
1. Stop all existing application instances (backend, Grid workers, related services).
2. Keep PostgreSQL running and preserve its data.
3. Deploy fresh application artifacts.
4. Apply `V4__personal_agent_support.sql` and `V5__personal_agent_concurrent_indexes.sql` (+ `.sql.conf`).
5. Start new application instances.
6. Verify actuator health, `flyway_schema_history` (`success = true`), and `pg_index` (`indisvalid = true AND indisready = true`).

---

## 11. API Endpoint Specification & Observability (`PROPOSED REVISION 2.6 ARCHITECTURE`)

### User-Authenticated Endpoints (`Session / CSRF`, `isAuthenticated()`)
| Method | Endpoint | Purpose |
| :--- | :--- | :--- |
| `POST` | `/api/v1/local-agents/pairing-tokens` | Generate 5-min single-use pairing code (`oap_...`) |
| `GET` | `/api/v1/local-agents` | List current user's paired local agents (status, OS, version, browser versions, last heartbeat) |
| `PATCH` | `/api/v1/local-agents/{workerId}` | Rename `displayName` of user's own paired agent |
| `DELETE` | `/api/v1/local-agents/{workerId}` | Revoke `oat_pa_...`, clear `owk_sess_...`, set `TERMINATED`, transition started runs to `CANCEL_PENDING` |
| `GET` | `/api/v1/downloads/local-agent/{platform}` | Download installer/archive + `X-Checksum-Sha256` |
| `GET` | `/api/v1/downloads/local-agent/keyset.json` | Root-signed keyset & revocation statement (`keyset.json.sig`) |
| `GET` | `/api/v1/downloads/local-agent/manifest.json` | Release-key-signed manifest (`manifest.json.sig`) |

### Agent-Authenticated Endpoints (`ROLE_PERSONAL_AGENT`, isolated from `/api/v1/grid/**`)
| Method | Endpoint | Auth | Purpose |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/local-agents/register` | Pairing Code | Atomic code consumption + returns `serverKeysetSequence`, `serverKeysetPayloadDigest`, `serverMinKeysetSequence` |
| `POST` | `/api/v1/local-agents/auth/session` | `Bearer oat_pa_...` | Mint `owk_sess_...` + returns `serverKeysetSequence`, `serverKeysetPayloadDigest`, `serverMinKeysetSequence` |
| `POST` | `/api/v1/local-agents/runtime/{workerId}/heartbeat` | `Bearer owk_sess_...` | Agent liveness + capability refresh + returns `serverKeysetSequence`, `serverKeysetPayloadDigest`, `serverMinKeysetSequence` |
| `POST` | `/api/v1/local-agents/runtime/{workerId}/security-events` | `Bearer owk_sess_...` | Report local trust failures (e.g., `KEYSET_EQUIVOCATION_DETECTED`) |
| `POST` | `/api/v1/local-agents/runtime/{workerId}/deregister` | `Bearer owk_sess_...` | Graceful shutdown (`TERMINATED`) |
| `POST` | `/api/v1/local-agents/runtime/{workerId}/assignments/poll` | `Bearer owk_sess_...` | Claim next `PERSONAL_AGENT` task (`AssignmentPackage` includes `cancelAckToken`) |
| `POST` | `/api/v1/local-agents/runtime/{workerId}/assignments/{id}/cancel-ack` | `Bearer owk_sess_...` **OR** `X-Cancel-Ack-Token` | Confirm Playwright termination when `status == CANCEL_PENDING` before `recoveryDeadline` (`409` if not `CANCEL_PENDING` or fenced) |
| `POST` | `/api/v1/local-agents/runtime/{workerId}/assignments/{id}/ack\|start\|heartbeat\|progress\|complete\|reject\|pause\|artifacts\|resources\|resume-file` | `Bearer owk_sess_...` / `X-Artifact-Upload-Token` | Assignment lifecycle with 5-tuple fencing (`409` if fenced; `401` if revoked) |

- **Observability & Diagnostics:** Operators and users distinguish **Agent Offline** (`execution_workers.status = OFFLINE` / `409`), **Agent Revoked** (`revoked_at IS NOT NULL` / `401`), **Agent Outdated** (`426 Upgrade Required`), **Browser Unavailable** (capability check), **Execution Failed** (`FAILED`), **Outcome Unknown** (`ERROR / WORKER_CRASH_OR_TIMEOUT`), **Artifact Upload Failure**, and **Auth Failure** via existing `ExecutionResultsModal`, `LocalAgentsModal`, and `security_audit_events`.

---

## 12. Installer & Offline-Root Signed Manifest Trust Hierarchy (`Finding A`)

### 12.1 Four-Tier Trust Hierarchy & Control Plane Threat Boundary
1. **Embedded Offline Root Trust Anchor (`root_pub_v1` + `embeddedMinKeysetSequence`):** Compiled into the agent binary; private key kept offline.
2. **Root-Signed Keyset (`keyset.json` + `keyset.json.sig`):** Signed only by `root_pub_v1` over `"openautomate-keyset-v1:" || UTF8(JCS(keyset_json))` (`RFC 8785`). Digest: `keysetPayloadDigest = SHA-256(canonicalBytes)`.
3. **Authorized Release-Signing Key (`rel_key_vN`):** Signs `manifest.json` + `.sig` (cannot sign `keyset.json` or undo its own revocation).
4. **Package `SHA-256` Checksum:** Verifies download integrity against a verified manifest.
- **Threat Boundary (Control Plane as Authoritative Freshness Source):** The authenticated Control Plane supplies `(serverKeysetSequence, serverKeysetPayloadDigest, serverMinKeysetSequence)`. A compromised Control Plane **cannot** forge `keyset.json.sig` or `manifest.json.sig` (offline root key required) and **cannot** downgrade an agent below `cachedKeysetSequence` or `embeddedMinKeysetSequence`; it *can* withhold updates (DoS). Root compromise requires out-of-band OS-signed binary redistribution (`root_pub_v2`).

### 12.2 Keyset Expiration vs. Bounded Offline Execution Grace
- **Normal Validation:** Valid `root_pub_v1` sig, `now < keyset.expiresAt` (max 30 days), `issuedAt <= now + 300s`, sequence & digest consistent (Section 12.3).
- **Offline Execution Grace (`[keyset.expiresAt, keyset.expiresAt + 7 days)`):** Measured from `keyset.expiresAt`; allowed **only** for already-installed binary when previously cached valid, authenticated to Control Plane, `serverMinKeysetSequence <= cachedKeysetSequence`, and no revocation (`426`). After `expiresAt + 7d`, new polling stops immediately.
- **Update Installation (Zero Grace):** Strictly requires `now < keyset.expiresAt` + `manifest.json.sig` + `SHA-256`.

### 12.3 Complete 10-Case Keyset Sequence & Digest Rules (`Finding A`)

| # | Condition | Required Agent Behavior |
| :--- | :--- | :--- |
| 1 | `candidate.sequence < cachedKeysetSequence` | **Reject** (`KEYSET_ROLLBACK_DETECTED`); preserve cache; block updates. |
| 2 | `candidate.sequence == cachedKeysetSequence` (matching digest) | Idempotent no-op; updates still require `now < expiresAt`. |
| 3 | `candidate.sequence > cachedKeysetSequence` | Verify `root_pub_v1` sig, `now < expiresAt`, and enforce cases 4–6 against Control Plane metadata before updating cache. |
| 4 | `serverKeysetSequence < cachedKeysetSequence` (or `serverMin < cached`) | Keep higher `cachedKeysetSequence` (anti-downgrade); log `KEYSET_STALE_SERVER_METADATA`; block new updates until consistent. |
| 5 | `serverKeysetSequence == cachedKeysetSequence` | Normal steady state; require `serverKeysetPayloadDigest == cachedKeysetPayloadDigest` (else `KEYSET_EQUIVOCATION_DETECTED`). |
| 6 | `candidate.sequence != serverKeysetSequence` | **Reject for update** (stale mirror or uncommitted CDN rollout) until `candidate.sequence == serverKeysetSequence` and digests match. |
| 7 | Same `sequence`, **different** digest | **Reject immediately** as `KEYSET_EQUIVOCATION_DETECTED`; preserve cache; block updates; report to `/security-events`. |
| 8 | Fresh install (no cache) | Require `serverKeysetSequence >= embeddedMinKeysetSequence`, `candidate.sequence == serverKeysetSequence`, `SHA-256(canonicalBytes) == serverKeysetPayloadDigest`, valid `root_pub_v1` sig, `now < expiresAt`. |
| 9 | Reinstall with lost cache | Identical to case 8 (re-bootstrap against `embeddedMinKeysetSequence` + authenticated Control Plane metadata). |
| 10 | Stale or inconsistent Control Plane metadata | Refuse fresh-install trust & block updates; already-installed execution follows Section 12.2 decision table (blocked if `serverMin > cached`). |

---

## 13. Lifecycle Sequence Diagrams

#### A. Normal Execution (`PERSONAL_AGENT`)
```mermaid
sequenceDiagram
    participant U as Web App
    participant CP as Control Plane
    participant A as Local Agent
    U->>CP: POST /executions (executionTarget=PERSONAL_AGENT, targetWorkerId)
    CP-->>U: 202 QUEUED
    A->>CP: POST /local-agents/runtime/{workerId}/assignments/poll
    CP-->>A: 200 AssignmentPackage (assignmentId, claimGeneration=1, lease=90s, cancelAckToken)
    A->>CP: POST .../ack & .../start (started_at set, lastSuccessfulHeartbeatAt=now)
    loop Every 15s
        A->>CP: POST .../heartbeat (renews lastSuccessfulHeartbeatAt & claim_expires_at +90s)
        CP-->>A: 200 OK (cancelled=false, serverKeysetSequence, serverKeysetPayloadDigest, serverMinKeysetSequence)
    end
    A->>CP: POST .../artifacts (screenshots, trace, video)
    A->>CP: POST .../complete (PASSED, step results)
    CP-->>U: Execution PASSED
```

#### B. Revocation / Cancellation While Connected vs Disconnected
```mermaid
sequenceDiagram
    participant U as Web App
    participant CP as Control Plane
    participant A as Local Agent
    U->>CP: DELETE /local-agents/{workerId} (or POST /executions/{id}/cancel)
    CP->>CP: status = CANCEL_PENDING (if revoked: owk_sess cleared, TERMINATED, cancel_ack_expires_at = recoveryDeadline)
    alt Agent Sends Valid /cancel-ack Before recoveryDeadline (lastSuccessfulHeartbeatAt + 120s)
        A->>A: Watchdog kills Playwright tree
        A->>CP: POST .../cancel-ack (X-Cancel-Ack-Token or owk_sess)
        CP->>CP: Verify status==CANCEL_PENDING, token, & generation; consume token; status = CANCELLED
    else recoveryDeadline Expires Without /cancel-ack
        A->>A: Local lease/watchdog kills Playwright tree
        CP->>CP: Sweeper detects now >= lastSuccessfulHeartbeatAt + 120s
        CP->>CP: status = ERROR (failure_category=WORKER_CRASH_OR_TIMEOUT)
    end
```

#### C. Reconnection & Late-Message Reconciliation
```mermaid
sequenceDiagram
    participant A as Local Agent (Restarted)
    participant CP as Control Plane
    A->>A: Boot with new worker_incarnation_id; clean tmp staging
    A->>CP: POST /local-agents/auth/session (Bearer oat_pa_...)
    CP-->>A: 200 owk_sess_... (serverKeysetSequence, serverKeysetPayloadDigest, serverMinKeysetSequence)
    A->>CP: POST .../assignments/{oldId}/complete (stale gen/incarnation)
    CP-->>A: 409 ASSIGNMENT_FENCED (terminal ERROR preserved)
    A->>CP: POST .../assignments/poll
    CP-->>A: 204 No Content
```

---

## 14. Browser & Local-Network Policy (Unchanged from Revision 1)

Distinguish **OS network/shell access** (OpenAutomate has **zero** shell execution steps—only browser actions) from **Browser navigation policy**:
1. **Unconditional Denials (Server Grid & Personal Agent):**
   - Non-`http`/`https` schemes (`file://`, `ftp://`, `javascript:`, `chrome://`)
   - Cloud metadata IPs/hostnames (`169.254.169.254`, `metadata.google.internal`, `100.100.100.200`, IPv6/octal/hex/decimal equivalents)
2. **HTTP 3xx Redirect & Subresource Guard (`PROPOSED`):**
   - Add a Playwright `context.route("**/*", ...)` filter in `RemoteExecutionRunner` that validates navigation/redirect targets and blocks any request to cloud metadata hosts or disallowed schemes (closing the current 3xx redirect bypass).
3. **Configurable Local-Network Policy for `PERSONAL_AGENT`:**
   - Default for `SHARED_GRID`: `allowLoopback=false`, `allowPrivateNetworks=false` (unless explicit server config).
   - Default for `PERSONAL_AGENT`: `allowLoopback=true`, `allowPrivateNetworks=true` (so `localhost` and corporate VPN sites work out-of-the-box), with optional project/admin override (`allowLocalAgentPrivateNetworks=false` or CIDR/domain allowlist) for high-security deployments.

---

## 15. Artifact Upload, Privacy & Cleanup (Unchanged from Revision 1)

- **What is transmitted to OpenAutomate:** Step status/timings, sanitized console logs (`ConsoleLogSanitizer`), failure/step screenshots, optional WebM video, Playwright `trace.zip` (when tracing is enabled), and downloaded test-step files.
- **Privacy Guarantees:**
  - Local Agent **always** launches an **isolated ephemeral Playwright `BrowserContext`**—never reading the user's personal Chrome/Edge/Firefox profile, bookmarks, or saved browser cookies.
  - Temp files in `<tmpdir>/openautomate-worker/<workerId>/assignments/<id>` are deleted in `RemoteExecutionRunner`'s `finally` block immediately after artifact upload completes.
  - Sensitive step parameters (`password`, `token`, etc.) remain masked by `ConsoleLogSanitizer` and `BoundedDiagnosticSerializer`.
  - Web App UI should display a clear privacy notice in the Pairing Modal when `Tracing` or `Video` is enabled.

---

## 16. Security Threat Model & Acceptance Test Matrix

| Threat / Test Area | Mitigation & Acceptance Criteria (`PROPOSED REVISION 2.6`) |
| :--- | :--- |
| **Pairing & Credential Theft** | Single-use 5-min pairing code hashed at rest; atomic single-tx consumption; OS keyrings + headless Linux ephemeral default; immediate `owk_sess_` invalidation on revocation. |
| **Cancellation Token Abuse** | `cancelAckToken` rejected (`409`) unless `executions.status == CANCEL_PENDING`; bound to 5-tuple + `operation="CANCEL_ACK_ONLY"` + fixed `recoveryDeadline`; single-use `cancel_ack_consumed_at`. |
| **Recovery Timing Boundaries** | Tests for `29.999s`, `30.000s`, `30.001s` (`OFFLINE`), `119.999s`, `120.000s`, `120.001s`, reconnect before/after `120s`, new-incarnation fencing, `/cancel-ack` before/after `120s`, and concurrent lock contention. |
| **Keyset Freshness & Equivocation** | Tests for all 10 cases in Section 12.3 (rollback, equivocation, fresh install, lost-cache reinstall, stale Control Plane, 7-day `expiresAt` grace vs. strict update block). |
| **Flyway `12.4.0` & PostgreSQL** | Testcontainers integration test proving `V5` `.sql.conf` discovery, `executeInTransaction=false`, `CREATE INDEX CONCURRENTLY`, `indisvalid && indisready`, and `flyway repair` recovery. |
| **Suite & Isolation** | `ExecutionTargetResolver` across all 6 creation paths; `409` fail-fast offline; single-agent suite pinning & `NOT_RUN` guard on `SuiteExecutionService:1265`; `SKIP LOCKED` `owner_user_id` isolation. |

---

## 17. Phased Implementation Roadmap & Acceptance Criteria

1. **Phase 1 — Schema, Auth & 3-Target Routing (`V4` + `V5`):** `local_agent_pairing_tokens`, `local_agent_credentials`, `execution_worker_assignments.cancel_ack_*`, `V5` `.sql.conf` + Testcontainers test, `ROLE_PERSONAL_AGENT`, `ExecutionTargetResolver` (6 paths), V1 fail-fast + single-agent suite + `NOT_RUN` guard, `worker/` AMQP exclusion + LOC audit. *Acceptance:* All unit + Testcontainers Flyway + isolation tests pass.
2. **Phase 2 — Lease (`120s`), Watchdog, `cancelAckToken` & Pause/Resume:** `worker/` cross-platform fixes, OS keyrings + headless Linux ephemeral default, `recoveryDeadline = lastSuccessfulHeartbeatAt + 120s`, `CANCEL_PENDING`-guarded `cancelAckToken`, monotonic sleep/lease watchdog, `WAITING_FOR_USER` pause/resume. *Acceptance:* All `30s`/`120s` boundary & revocation tests pass.
3. **Phase 3 — Frontend UX & Results:** `ExecutionSettingsModal` 3-way target, `LocalAgentsModal` pairing/revocation/diagnostics, `ExecutionResultsModal` `Local PC` badge & **Upload & Resume** UI, `headless` toggle wiring. *Acceptance:* Vitest + manual E2E verification.
4. **Phase 4 — Packaging, Signing & Release:** `jpackage` + `jlink` bundles, authenticated Control Plane `(serverKeysetSequence, serverKeysetPayloadDigest, serverMinKeysetSequence)`, offline-root JCS `keyset.json.sig` + 10-case validator + `manifest.json.sig`, Apple Notarization + Windows Authenticode (before public release), `426` version gate. *Acceptance:* All 10 keyset test cases + OS installer smoke tests pass.

---

## 18. Interactive Pause & Resume (`WAITING_FOR_USER` — Dynamic Download, Edit & Re-Upload)

*(Server Grid + Frontend `PAUSE_FOR_USER` / `WAITING_FOR_USER` + `V3__execution_pause_resume.sql` is implemented; Local Agent Phase 2/3 wires `PauseCheckpointHandler` for `PERSONAL_AGENT`.)*

---

## 19. Resolved Architectural Decisions & Revision 2.6 Closure History

| # | Decision | Rationale | Consequences | Phase | Blocks Impl? |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | **`OUTCOME_UNKNOWN`:** `ExecutionStatus.ERROR` + `failure_category='WORKER_CRASH_OR_TIMEOUT'` | Matches `V1` `recover_interrupted_execution` & `GridCancellationWatchdogService`. | UI renders "Outcome Unknown" badge; no auto-retry once started. | Phase 1–2 | **No** |
| 2 | **Headless Linux Credentials:** Ephemeral in-memory default | Prevents silent plaintext or encrypted-beside-key anti-pattern. | Explicit opt-in flags for persistent headless CI storage. | Phase 2 | **No** |
| 3 | **Keyset Freshness & Equivocation:** 10-case validator + authenticated Control Plane `(serverKeysetSequence, serverKeysetPayloadDigest)` | Closes fresh-install equivocation while preserving offline root trust. | Compromised Control Plane cannot forge signatures or downgrade cached agents. | Phase 4 | **No** |
| 4 | **`cancelAckToken` & Revocation:** `CANCEL_PENDING`-only single-use token, fixed at `recoveryDeadline` | Prevents revoked agents from polling/completing or self-cancelling active runs. | Started runs never become `CANCELLED` without positive `/cancel-ack` before `120s`. | Phase 1–2 | **No** |
| 5 | **`PERSONAL_AGENT` Recovery Deadline:** `lastSuccessfulHeartbeatAt + 90s + 30s = +120s` | Distinct from `SHARED_GRID` `30s` sweeper (`StaleExecutionAssignmentSweeperTask:130`). | `30s` `OFFLINE` is early liveness signal only (`0s` added to deadline). | Phase 2 | **No** |
| 6 | **Worker AMQP Isolation & V1 Scope:** Disable `spring-boot-starter-amqp` for Local Agent; Fail-Fast `409` + Single-Agent Suite + No Scheduled `PERSONAL_AGENT` | Local Agent uses outbound HTTPS only; deterministic V1 scope. | V2 extension points preserved. | Phase 1 | **No** |
| 7 | **Deployment Strategy:** Coordinated application replacement (no rolling upgrades) | Eliminates mixed-version backend complexity while preserving running PostgreSQL. | Brief app downtime during upgrade; external REST/browser `localStorage` compat retained. | All | **No** |

### Revision 2.6 Changelog
- **Finding A (`Sections 12.1–12.3`):** Completed all 10 keyset sequence/digest comparison cases and explicitly documented the Control Plane freshness trust boundary and compromised-Control-Plane threat model.
- **Finding B (`Sections 5.2, 7.2, 11, 13B`):** Required `executions.status == CANCEL_PENDING` before `/cancel-ack`, fixed `cancelAckToken` expiration at `recoveryDeadline` once heartbeats stop/revoked, and enforced atomic single-use `cancel_ack_consumed_at`.
- **Finding C (`Section 7.4`):** Defined all 6 exact `30s` and `120s` boundary points (`29.999s`, `30.000s`, `30.001s`, `119.999s`, `120.000s`, `120.001s`) and contrasted `SHARED_GRID` `30s` recovery with `PERSONAL_AGENT` `120s`.
- **Finding D (`Sections 4, 10, 11, 16, 17`):** Audited `worker/pom.xml` (`spring-boot-starter-amqp` exclusion), `V1` `uq_worker_assignments_fencing`, observability/diagnostics, and Phase 1–4 acceptance criteria, closing Revision 2.6 for implementation review.
