# OpenAutomate — Conditional Execution: Clean-Slate Greenfield Design Decisions

> **Status:** Clean-Slate Greenfield Specification Only (No Code Implemented, No Database Reset Executed)  
> **Scope Boundary:** Excludes native JS dialog capture (`window.alert()`, `window.confirm()`, `window.prompt()`).  
> **Companion Documents:**  
> - [Conditional-Execution-Architecture-Assessment.md](./Conditional-Execution-Architecture-Assessment.md)  
> - [Conditional-Execution-Roadmap.md](./Conditional-Execution-Roadmap.md)  
> - [Legacy-Flyway-V1-V18-History.md](./Legacy-Flyway-V1-V18-History.md)

---

## 1. Purpose & Clean-Slate Principles

OpenAutomate runs in a single active AlmaLinux VM development deployment where existing database data and development test cases are completely disposable. Rather than wrapping conditional execution around the legacy flat `TestCase.steps` list and `step_index` telemetry schema, this specification defines a cohesive, native greenfield architecture:

1. **One Canonical Hierarchical Test Model** (`TestNode` AST) — no Schema `"1.0"` dual runtime support.
2. **One Consolidated Flyway `V1` Baseline** — reconciling all still-valid `V1`–`V18` structures with the new invocation-centric telemetry schema; old migrations `V1`–`V18` are retired after archiving their history in [Legacy-Flyway-V1-V18-History.md](./Legacy-Flyway-V1-V18-History.md).
3. **One Shared Flow Interpreter (`FlowExecutionEngine`)** in `execution-core` used identically by Control Plane and Grid Workers.
4. **Invocation-Centric Telemetry & Safe Parent/Child Semantics** supporting multiple invocations of the same authored node cleanly.
5. **Deterministic Condition Evaluation Error Semantics** that never fall through into `ELSE`.
6. **End-to-End Frontend Usability From Phase 1** rather than deferring UI usability to Phase 3.

---

## 2. Database Strategy — Complete Clean Slate

### 2.1 Manual Initialization & Single-V1 Flyway Rule (AlmaLinux VM)
No multi-environment reset orchestration, historical SQL backfills, duplicate legacy SQL folders in the active Flyway classpath, or application startup table drops are needed or permitted. When Phase 1 implementation begins:

- `backend/src/main/resources/db/migration/` MUST contain **exactly one** active migration file:
  `backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql`
- The old active `V1` is replaced by the consolidated baseline and `V2`–`V18` are removed completely from `backend/src/main/resources/db/migration/` (legacy SQL files remain preserved via Git history, and [Legacy-Flyway-V1-V18-History.md](./Legacy-Flyway-V1-V18-History.md) serves as the project historical record).
- No secondary active migration chain or duplicate SQL files remain in the active Flyway classpath.

Manual database initialization workflow:
1. Manually stop and remove the existing PostgreSQL container and its persistent volume data.
2. Provision the new PostgreSQL container with fresh persistent storage.
3. Create the fresh database and credentials configured for the application.
4. Start the Spring Boot Control Plane configured with:
   - `spring.flyway.enabled=true`
   - `spring.flyway.locations=classpath:db/migration` (loading solely `V1__init_openautomate_platform.sql`)
   - `spring.jpa.hibernate.ddl-auto=validate`
5. Flyway executes `V1__init_openautomate_platform.sql` on the empty schema; Hibernate validates all JPA entities against PostgreSQL cleanly; application startup completes.

### 2.2 Consolidated `V1` Reconciliation Summary (`V1`–`V18` → Clean `V1`)
- **Retained Directly in Consolidated `V1`:**
  - Roles (`openautomate_admin`, `openautomate_app`, `openautomate_recovery`), `openautomate_system` schema.
  - IAM & Single-`ROLE_DEV_ADMIN` protections + V2 `ip_lockout_records`/`users.last_failed_login_at` + V8 internal actor audit IP expansion + V9 bootstrap procedures + V10 audit non-cascading FK fix + V11 `SECURITY DEFINER` fix.
  - Projects, Memberships (`uq_project_single_owner`, `fk_projects_owner_membership DEFERRABLE INITIALLY DEFERRED`, V10 owner triggers), Git credentials, Service Accounts (`ACTIVE`/`SUSPENDED`/`REVOKED`), API Tokens.
  - Project concurrency quotas & PL/pgSQL `allocate_concurrency_reservation` / `release_concurrency_reservation`.
  - Worker Grid, Fencing, Leases & V3 Artifact Storage Authority tables (`execution_workers` incl. `is_fenced`, `drain_started_at`, `execution_worker_capabilities`, `execution_worker_assignments`, `execution_dispatch_queue` + V10 indexes, `concurrency_reservations`, `worker_session_leases`, S0–S3 artifact coordination/upload leases/claims).
  - V4/V18 `system_deployment_configuration` initialized directly in `'ACTIVE'` state (`desired_workers = 3`).
  - V5–V7 `infrastructure_incidents` with partial unique active fingerprint & supersession columns.
  - V15/V17 Datasets (`datasets`, `dataset_variable_mappings` with `ON DELETE CASCADE`, `dataset_execution_snapshots` with `ck_dataset_snapshot_owner` XOR constraint and `dataset_id ON DELETE SET NULL`).
  - HA/Outbox/DLQ (`cluster_nodes`, `scheduler_leases`, `dlq_archive_records`, `transactional_outbox` incl. `SEALED_SUPERSEDED`, `inbox_consumed_events`).
- **Redesigned in Consolidated `V1`:**
  - `executions` & `suite_executions` (incorporating V3 `DISPATCHED`, V10 `trace_mode` default `'ON_FAILURE'`, V15 `parent_execution_id` + `SKIPPED` status + `project_id ON DELETE CASCADE`, V16 `record_video` + `capture_console_logs`, and replacing scalar `total_steps`/`failed_step_index` cleanly with `total_authored_nodes`, `total_invocations`, `failed_invocation_id`).
  - **`step_execution_results`** & **`step_locator_attempts`** & **`execution_artifacts`** rebuilt cleanly for hierarchical invocation telemetry (Sections 5 & 6 below).

---

## 3. Canonical Hierarchical Test-Case Model (`TestNode`)

Instead of flat `List<TestStep>`, a `TestCase` owns an ordered recursive list `nodes: List<TestNode>` serialized deterministically via Jackson `@JsonTypeInfo(use = Id.NAME, property = "nodeType")`:

```text
TestCase
├── id: String
├── name: String
├── description?: String
├── tags: List<String>
├── schemaVersion: String = "2.0"         // Single canonical schema (no legacy "1.0" runtime branch)
├── dataProvider?: DataProviderConfig
├── recordVideo?: boolean
├── captureConsoleLogs?: boolean
├── parameters?: List<ComponentParamDef>  // Reserved for Phase 7 component parity
└── nodes: List<TestNode>
      │
      ├── ActionNode          (nodeType = "ACTION")
      │     ├── id: String, name: String, action: ActionType, objectId?: String
      │     ├── parameters: Map<String, Object>, sensitiveParameterKeys: Set<String>
      │     └── continueOnFailure?: boolean, retryPolicy?: RetryPolicy   // Activated Phase 5
      │
      ├── ConditionalNode     (nodeType = "CONDITIONAL")                // Activated Phase 2
      │     ├── id: String, name: String
      │     ├── ifBranch: ConditionalBranch (branchId, condition: ConditionGroup, nodes: List<TestNode>)
      │     ├── elseIfBranches: List<ConditionalBranch>
      │     └── elseNodes?: List<TestNode>
      │
      ├── VariableNode        (nodeType = "VARIABLE")                   // Activated Phase 4
      ├── WaitNode            (nodeType = "WAIT")                       // Activated Phase 5
      ├── RetryNode           (nodeType = "RETRY")                      // Activated Phase 5
      ├── TryCatchNode        (nodeType = "TRY_CATCH")                  // Activated Phase 5
      ├── LoopNode            (nodeType = "LOOP")                       // Activated Phase 6
      ├── LoopControlNode     (nodeType = "LOOP_CONTROL")               // Activated Phase 6
      └── CallComponentNode   (nodeType = "CALL_COMPONENT")             // Activated Phase 7
```

**Core Model Invariants:**
1. **Canonical Node Identity (`id`):** Every `TestNode` has a unique immutable `id` within the test/component tree, preserved cleanly across saves, edits, and Git diffs (`authored_node_id` in telemetry).
2. **Deterministic Serialization:** Fixed property ordering (`@JsonInclude(NON_NULL)`, explicit `nodeType` discriminator, ordered `elseIfBranches` and child `nodes`) yields stable Git diffs in `<project>/tests/<testCaseId>.yaml`.
3. **Recursive Validation (`TestCaseValidationService`):** Uses `TestNodeTreeWalker` to validate unique `id`s across the entire tree, Object Repository references inside both `ActionNode` and `ConditionClause`, `${var}` syntax, and structural rules (e.g. `MAX_NESTING_DEPTH = 5`, `BREAK`/`CONTINUE` must be enclosed in `LoopNode`).
4. **No Dual Flat Runtime Support:** `RecordedTestCaseImportService`, `TestCaseService`, `TestCaseEditor.tsx`, and `ExecutionAssignmentPackage` emit and consume `TestNode` trees natively. Repository inspection identified zero external immutable consumers requiring legacy `List<TestStep>` retention.

---

## 4. Shared Execution Engine (`FlowExecutionEngine` in `execution-core`)

Both `ExecutionService.runExecutionOnPage` (Control Plane) and `RemoteExecutionRunner.executeAssignmentInternal` (Grid Worker) delegate all test execution to `FlowExecutionEngine`:

```text
ExecutionService (Local) ───────┐
                                ├──▶ FlowExecutionEngine (execution-core)
RemoteExecutionRunner (Grid) ───┘      │
                                       ├── FlowExecutionContext
                                       │     ├── BrowserSessionContext (Playwright page/frames/downloads/video/console)
                                       │     ├── ExecutionVariableStack (Env -> Immutable Row -> Runtime/Block/Component)
                                       │     ├── ExecutionGuard (cancellationRequested | workerFenced | deadlineNano)
                                       │     ├── ConditionEvaluator (tri-state TRUE | FALSE | EVALUATION_ERROR)
                                       │     ├── TestObjectResolver & ComponentResolver (self-contained in Grid bundle)
                                       │     └── FlowTelemetrySink (invocation lifecycle + artifact correlation)
                                       │
                                       └── NodeExecutor Registry
                                             ├── ActionNodeExecutor   (Phase 1 -> wraps StepExecutor)
                                             ├── ConditionalNodeExecutor (Phase 2 -> wraps ConditionEvaluator)
                                             └── Contracted Executors (Phases 4–7: Variable, Wait, Retry, TryCatch, Loop, Component)
```

**Key Engine Guarantees:**
- **Zero Duplicated Loops:** All node sequencing, branch traversal, variable stack scoping, loop bounds, cancellation checks, and failure propagation happen once in `execution-core`.
- **Dynamic Per-Node Variable Resolution:** `FlowExecutionEngine` resolves `${var}` against live `ExecutionVariableStack` immediately before each node executes, ensuring identical local and Grid behavior for runtime variables and loop counters.
- **Heartbeat & Fencing Hooks:** `ExecutionGuard` polls cancellation/fencing probes and invokes worker heartbeat callbacks at node/branch/iteration boundaries.
- **Phase 1 Operational Boundary:** Phase 1 activates only `ActionNodeExecutor` over sequential top-level `ActionNode`s; encountering unactivated node types fails cleanly with `UNSUPPORTED_NODE_TYPE` until their respective activation phase.

---

## 5. Telemetry Model, Identity, Idempotency & Parent/Child Relationships

### 5.1 Core Telemetry Concepts & Bounded Branch Skip Model
| Concept | Field | Semantics |
|---|---|---|
| **Authored Node Identity** | `authored_node_id` (+ `component_id`) | Immutable node ID from `TestNode.id` (e.g. `node-if-1`, `node-click-submit`). Enables cross-run stability & flakiness analytics. |
| **Execution Invocation Identity** | `invocation_id` (PK) | Unique runtime UUID identifying **one runtime invocation** of a node across its full lifecycle (e.g. `QUEUED -> RUNNING -> PASSED`), a conditional evaluation, a retry attempt, a loop iteration, or one branch-level `BRANCH_NOT_TAKEN` skip marker. Even if `node-click-next` executes 10 times in a loop and retries once, each runtime invocation receives its own `invocation_id`. |
| **Telemetry Event & Lifecycle Progression Identity** | `last_event_id` + `invocation_revision` | Separates **which runtime invocation** an update describes (`invocation_id`) from **which delivery/lifecycle state update** is arriving (`event_id` + strictly monotonic per-invocation `invocation_revision`), preventing legitimate `QUEUED -> RUNNING -> PASSED` transitions from colliding with network retries or stale out-of-order packets. |
| **Hierarchical Execution Path** | `parent_invocation_id` + `execution_path` + `depth` | Self-link to enclosing conditional/loop/try/retry/component invocation + deterministic structural path (`root/cond-1[IF]/loop-2[iter=3]/act-5`), plus `node_type`, `branch_key`, `loop_iteration`, `attempt_number`. |
| **Chronological Sequence** | `execution_seq` | Strictly monotonic `1, 2, 3...` counter per `(execution_id, claim_generation, data_iteration_index)` establishing exact execution order. |

**Bounded `BRANCH_NOT_TAKEN` Telemetry Rule (Final Decision):**
- Actual invocation records represent nodes that the execution engine evaluates or executes (plus one **branch-level** skip marker per non-selected conditional branch).
- When an `IF` / `ELSE IF` / `ELSE` evaluates at runtime:
  1. Persist the `CONDITIONAL` node invocation and its `condition_outcome` (`TRUE` / `FALSE`, diagnostic summary, and selected `branch_key`).
  2. Execute only the selected branch's child nodes under its `BRANCH` (or conditional) parent invocation.
  3. Persist **one** branch-level `BRANCH` skip marker per non-selected branch (`node_type = 'BRANCH'`, `authored_node_id = branchId`, `branch_key` = `'IF'`/`'ELSE_IF_0'`/`'ELSE'`, `status = 'SKIPPED'`, `skip_reason = 'BRANCH_NOT_TAKEN'`).
  4. **Never** create `step_execution_results` rows for unexecuted descendant `ActionNode`s or nested child blocks inside a non-selected branch.
  5. The frontend combines the authored hierarchical `TestCase.nodes` definition with the branch-level telemetry marker to display the skipped branch and its authored contents clearly.

### 5.2 Clean PostgreSQL Telemetry DDL (For Consolidated `V1`)

```sql
CREATE TABLE step_execution_results (
    invocation_id            VARCHAR(64) PRIMARY KEY,
    execution_id             VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    claim_generation         BIGINT NOT NULL DEFAULT 1,
    data_iteration_index     INT NOT NULL DEFAULT 1,
    execution_seq            INT NOT NULL,

    -- Telemetry lifecycle update tracking (distinct from invocation_id)
    invocation_revision      BIGINT NOT NULL DEFAULT 1,
    last_event_id            VARCHAR(64),

    authored_node_id         VARCHAR(64) NOT NULL,
    parent_invocation_id     VARCHAR(64) REFERENCES step_execution_results(invocation_id) ON DELETE SET NULL,
    component_id             VARCHAR(64),
    execution_path           VARCHAR(1024) NOT NULL,
    depth                    INT NOT NULL DEFAULT 0,

    node_type                VARCHAR(32) NOT NULL,
    action                   VARCHAR(64),
    step_name                VARCHAR(255) NOT NULL,
    branch_key               VARCHAR(64),
    loop_iteration           INT,
    attempt_number           INT,

    status                   VARCHAR(32) NOT NULL, -- QUEUED, PENDING, STARTED, RUNNING, PASSED, FAILED, SKIPPED, CANCELLED, ERROR
    skip_reason              VARCHAR(64),          -- BRANCH_NOT_TAKEN, PRIOR_FAILURE, CANCELLED, BREAK_LOOP
    condition_outcome        VARCHAR(32),          -- TRUE, FALSE, EVALUATION_ERROR, NOT_APPLICABLE
    condition_summary        TEXT,                 -- Redacted via sensitive key masking

    resolved_object_id       VARCHAR(64),
    resolved_object_name     VARCHAR(255),
    matched_locator_strategy VARCHAR(32),
    matched_locator_value    TEXT,
    frame_level              INT NOT NULL DEFAULT 0,
    frame_path               VARCHAR(512) NOT NULL DEFAULT 'root',
    duration_ms              BIGINT NOT NULL DEFAULT 0,
    started_at               TIMESTAMPTZ,
    completed_at             TIMESTAMPTZ,

    error_message            TEXT,
    diagnostic               TEXT,
    error_category           VARCHAR(64),
    diagnostic_code          VARCHAR(64),
    expected_value           VARCHAR(4000),
    actual_value             VARCHAR(4000),
    comparison_mode          VARCHAR(32),

    created_at               TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),

    CONSTRAINT ck_parent_not_self CHECK (parent_invocation_id IS NULL OR parent_invocation_id <> invocation_id),
    CONSTRAINT ck_invocation_revision_positive CHECK (invocation_revision >= 1),
    CONSTRAINT ck_step_results_node_type CHECK (
        node_type IN ('ACTION','CONDITIONAL','BRANCH','LOOP','LOOP_CONTROL','RETRY','TRY_CATCH','VARIABLE','WAIT','COMPONENT')
    ),
    CONSTRAINT ck_step_results_status CHECK (
        status IN ('QUEUED','PENDING','STARTED','RUNNING','PASSED','FAILED','SKIPPED','CANCELLED','ERROR')
    ),
    CONSTRAINT uq_invocation_exec_seq UNIQUE (execution_id, claim_generation, data_iteration_index, execution_seq)
);

CREATE INDEX idx_step_results_exec_seq
    ON step_execution_results (execution_id, claim_generation, data_iteration_index, execution_seq ASC);
CREATE INDEX idx_step_results_parent
    ON step_execution_results (parent_invocation_id) WHERE parent_invocation_id IS NOT NULL;
CREATE INDEX idx_step_results_authored_node
    ON step_execution_results (authored_node_id);
CREATE INDEX idx_step_results_diagnostic_code
    ON step_execution_results (diagnostic_code) WHERE diagnostic_code IS NOT NULL;
```

### 5.3 Invocation Lifecycle Ordering, Idempotency & Worker Fencing Rules

Because a single runtime invocation (`invocation_id`) legitimately emits multiple progressive telemetry updates (e.g., `QUEUED → RUNNING → PASSED`), workers tag every emitted update with both its durable **`invocation_id`** and a strictly monotonic per-invocation **`invocation_revision`** (plus unique **`event_id`** for each transmission attempt).

Define lifecycle rank `rank(status)`:
- Rank `1` (Non-terminal Initial): `QUEUED`, `PENDING`
- Rank `2` (Non-terminal Active): `STARTED`, `RUNNING`
- Rank `3` (Terminal): `PASSED`, `FAILED`, `SKIPPED`, `CANCELLED`, `ERROR`

`ExecutionDispatchService` (and local `ExecutionService` persistence) enforces the following deterministic ingestion rules inside a row-locked transaction on `invocation_id`:

| Incoming Condition | Ingestion Rule & HTTP / Engine Outcome |
|---|---|
| **Stale claim generation** (`request.claimGeneration != current` or fenced worker) | **Rejected immediately** by existing worker fencing check before reading or writing `step_execution_results`. |
| **Genuine retry / loop iteration / data-provider iteration / new claim generation** | Emits a **brand-new `invocation_id`** (with its own monotonic `(claim_generation, data_iteration_index, execution_seq)`) -> **Inserted (`200 OK`)** without touching prior invocations. |
| **Valid lifecycle progression for same `invocation_id`** (`rank(incoming) > rank(existing)` AND `invocation_revision > existing.invocation_revision`, e.g. `QUEUED (rev 1) -> RUNNING (rev 2) -> PASSED (rev 3)`) | **Accepted (`200 OK`)**: updates `status`, `invocation_revision`, `last_event_id`, timing/diagnostic fields cleanly. |
| **Exact duplicate telemetry event** (`last_event_id == incoming.event_id`, OR `invocation_revision == existing.invocation_revision` with identical `status`, `authored_node_id`, `execution_seq`, and terminal/payload metadata) | **Idempotent no-op (`200 OK`)**: no DB mutation. |
| **Stale lifecycle update** (out-of-order delayed earlier update: `invocation_revision < existing.invocation_revision`, OR `rank(incoming) < rank(existing)`, e.g., delayed `RUNNING` arriving after `PASSED`) | **Deterministically ignored (`200 OK` stale-ignored ack with warning log)**: state never regresses backward; persisted row remains untouched. |
| **Conflicting terminal update** (`rank(existing) == 3 && rank(incoming) == 3` with different terminal `status` OR mismatched `authored_node_id`/`execution_seq`, OR same `invocation_revision` with conflicting non-equivalent `status`) | **Rejected (`409 CONFLICT`)**: never silently overwrites an existing terminal result. |

### 5.4 Parent/Child Invocation & Artifact Deletion Policy
1. **Deleting an entire execution (`DELETE FROM executions WHERE id = ...`):** Cascades via `execution_id ... ON DELETE CASCADE` to delete **all** `step_execution_results`, `step_locator_attempts`, and `execution_artifacts` rows belonging to that execution.
2. **Deleting an individual invocation record (`DELETE FROM step_execution_results WHERE invocation_id = ...`):** `parent_invocation_id` uses **`ON DELETE SET NULL`** (NOT `ON DELETE CASCADE`) alongside `ck_parent_not_self`. Removing or pruning a single invocation never unexpectedly destroys an entire child invocation subtree (`execution_path` still retains structural traceability). `step_locator_attempts` cascades per invocation (`invocation_id ON DELETE CASCADE`) because locator attempts are owned sub-details of that single invocation.
3. **Associated Execution Artifacts (`execution_artifacts`):**
   - `execution_id REFERENCES executions(id) ON DELETE CASCADE` ensures full execution cleanup deletes its artifacts.
   - `invocation_id VARCHAR(64) REFERENCES step_execution_results(invocation_id) ON DELETE SET NULL` (+ `execution_seq INT`) correlates screenshots cleanly to exact retry attempts and loop iterations without losing execution artifact records if an individual invocation row is detached/deleted.

---

## 6. Condition Evaluation Error Semantics

Condition evaluation returns a strict tri-state model: `TRUE` | `FALSE` | `EVALUATION_ERROR`.

| Scenario | Outcome | Branch Behavior | Execution Result |
|---|---|---|---|
| Optional button not present (`count == 0`) on `ELEMENT_EXISTS` / `ELEMENT_VISIBLE` / `ELEMENT_ENABLED` | `FALSE` | Proceed to next `ELSE IF` or `ELSE` | Normal continuation |
| `ELEMENT_NOT_EXISTS` when `count == 0` | `TRUE` | Enter matching `THEN` branch | Normal continuation |
| Missing Object Repository ID, invalid selector/regex syntax, closed/crashed page, `count > 1` on `STRICT_SINGLE` policy | `EVALUATION_ERROR` | **Abort condition evaluation — NEVER run `ELSE`!** | Conditional node fails deterministically |

**Exact Propagation & Telemetry Rules (Control Plane & Grid Parity):**
1. **`ConditionEvaluator` Exception Barrier:** Infrastructure/definition bugs (`MISSING_OBJECT_DEFINITION`, `LOCATOR_AMBIGUOUS`, `INVALID_CONDITION_PARAMETER`, `PAGE_CLOSED`) return `ConditionEvaluationResult.error(errorCategory, diagnosticCode, errorMessage, details)` rather than throwing unhandled exceptions into branch logic.
2. **`ConditionalNodeExecutor` Handling:** When `outcome == EVALUATION_ERROR`, the `ConditionalNode` invocation is recorded with `status = ERROR`, `condition_outcome = EVALUATION_ERROR`, `error_category`, `diagnostic_code`, `error_message`, and diagnostic banner summary; **none** of `ifBranch`, `elseIfBranches`, or `elseNodes` execute as taken.
3. **Flow Unwinding:** `ConditionalNodeExecutor` returns `FlowControlSignal.ERROR`:
   - Outside `TRY/CATCH`: stops sibling execution (remaining sibling steps marked `SKIPPED (PRIOR_FAILURE)`), captures failure screenshot if enabled, and marks `ExecutionStatus.ERROR` + `failed_invocation_id` identically locally and on Grid Workers.
   - Inside `TRY/CATCH` (Phase 5): catchable only if it is a recoverable condition/page evaluation failure; fatal `USER_CANCELLED` / `WORKER_FENCED` / `DEADLINE_EXCEEDED` signals always bypass `TRY/CATCH` cleanly.
4. **UI Rendering (`ExecutionResultsModal.tsx`):** Displays a clear red/amber `"Condition Evaluation Error"` badge with `diagnostic_code` and `error_message` on the `CONDITIONAL` node row so users never misinterpret an evaluation crash as a `"false condition taking ELSE"`.

---

## 7. V1 Schema & Entity Reconciliation Addendum (Phase 1 Closure)

During the Phase 1 closure audit, the draft DDL snippets in Sections 2 and 5.2 were reconciled against the shipped `V1__init_openautomate_platform.sql` migration and JPA entities (`StepExecutionResultEntity`, `ExecutionEntity`). All five differences below are intentional and authoritative in `V1`:

| Field / Constraint | Draft Snippet | Authoritative `V1` Schema & Entity | Rationale |
|---|---|---|---|
| `step_execution_results.authored_node_id` | `VARCHAR(64) NOT NULL` | `VARCHAR(64)` (nullable) | Real `TestNode` invocations populate `authored_node_id`, while synthetic or branch-level `BRANCH_NOT_TAKEN` markers without a single authored node ID remain persistable without constraint failure. |
| `step_execution_results.execution_path` | `VARCHAR(1024) NOT NULL` | `VARCHAR(512)` (nullable) | `512` chars accommodates `MAX_NESTING_DEPTH = 5` structural paths (`StepExecutionResultEntity.executionPath`, length 512); nullable permits synthetic/pre-path records without breaking `V1`. |
| `ck_step_execution_results_node_type` | Included `'BRANCH'`, `'COMPONENT'` | Includes `'ACTION'`, `'CONDITIONAL'`, `'VARIABLE'`, `'WAIT'`, `'RETRY'`, `'TRY_CATCH'`, `'LOOP'`, `'LOOP_CONTROL'`, `'CALL_COMPONENT'` | Matches the canonical `TestNode` hierarchy in Section 3 (`CallComponentNode` uses `nodeType = "CALL_COMPONENT"`). |
| `ck_step_execution_results_status` | Omitted `'COMPLETED'`, `'OUTCOME_UNKNOWN'` | Includes `'QUEUED'`, `'PENDING'`, `'STARTED'`, `'RUNNING'`, `'COMPLETED'`, `'PASSED'`, `'FAILED'`, `'SKIPPED'`, `'CANCELLED'`, `'ERROR'`, `'OUTCOME_UNKNOWN'` | Aligns with the full `StepExecutionStatus` Java enum so all valid runtime states persist cleanly. |
| `executions.total_steps`, `failed_step_index`, `failed_invocation_id` | Replace `total_steps`/`failed_step_index` | Retains `total_steps INT NOT NULL DEFAULT 0` and `failed_step_index INT` alongside `failed_invocation_id VARCHAR(64)` | Preserves compatibility with `ExecutionEntity`, `ExecutionReportExporter`, and existing UI/report summaries while adding `failed_invocation_id`. |
