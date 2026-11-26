# OpenAutomate — Conditional Execution Capability: Corrected Clean-Slate Roadmap (Phases 1–9)

> **Status:** Revised Architecture & Roadmap Only (No Source Code Modified, No DB Container Reset Executed)  
> **Scope Boundary:** Excludes native JavaScript dialog capture (`window.alert()`, `window.confirm()`, `window.prompt()`) and Web Recorder extension dialog capture.  
> **Companion Documents:**  
> - [Conditional-Execution-Architecture-Assessment.md](./Conditional-Execution-Architecture-Assessment.md)  
> - [Conditional-Execution-Greenfield-Design-Decisions.md](./Conditional-Execution-Greenfield-Design-Decisions.md)  
> - [Legacy-Flyway-V1-V18-History.md](./Legacy-Flyway-V1-V18-History.md)

---

## 1. Fresh Database Initialization Sequence

All existing AlmaLinux PostgreSQL data is disposable and will be recreated manually prior to / alongside Phase 1 deployment:
1. Manually stop & delete old PostgreSQL container and persistent volume data.
2. Create fresh PostgreSQL container, empty database, and user.
3. At the start of Phase 1 implementation, ensure `backend/src/main/resources/db/migration/` contains **exclusively** one consolidated `V1__init_openautomate_platform.sql` (replacing old `V1` and removing `V2`–`V18` from the active Flyway classpath; legacy history remains in Git and [Legacy-Flyway-V1-V18-History.md](./Legacy-Flyway-V1-V18-History.md)).
4. Start Spring Boot Control Plane (`ddl-auto=validate`, Flyway enabled loading `V1__init_openautomate_platform.sql`).
5. Flyway initializes schema from `V1`; Hibernate validates entity mappings; application boots cleanly.

*(No dual migrations, historical data backfills, duplicate active SQL chains, multi-env coordination scripts, or startup drop logic exist in application code.)*

---

## 2. Roadmap Dependency Graph

```mermaid
flowchart TD
    P1["Phase 1: Consolidated V1 DB, Canonical TestNode Model, FlowExecutionEngine & Usable Sequential UI"]
    P2["Phase 2: ConditionEvaluator, Tri-State Error Semantics & IF / ELSE IF / ELSE Parity"]
    P3["Phase 3: Visual Hierarchical Block Editor, Drag/Nesting & Tree Results Explorer"]
    P4["Phase 4: Runtime Variables, Value Capture, Compound Conditions & Data-Driven Isolation"]
    P5["Phase 5: WAIT_UNTIL Conditions, Bounded Retries & TRY / CATCH / FINALLY Recovery"]
    P6["Phase 6: Bounded Loops (WHILE / REPEAT_UNTIL / FOR_EACH) & BREAK / CONTINUE"]
    P7["Phase 7: Parameterized Reusable Components (CALL_COMPONENT)"]
    P8["Phase 8: Trace, Video, Screenshot & Hierarchical Execution Report Correlation"]
    P9["Phase 9: Telemetry Observability & Grafana Dashboard Reconciliation"]

    P1 --> P2
    P2 --> P3
    P2 --> P4
    P2 --> P5
    P4 --> P5
    P4 --> P6
    P5 --> P6
    P3 --> P7
    P4 --> P7
    P5 --> P7
    P2 --> P8
    P3 --> P8
    P6 --> P8
    P7 --> P8
    P1 --> P9
    P6 --> P9
    P8 --> P9
```

**Dependency Ordering Notes:**
- **Phase 1 -> Phase 9 (via Phase 6 & Phase 8):** Prometheus/Grafana reconciliation is placed at **Phase 9** once the invocation-centric schema, conditional skips (`BRANCH_NOT_TAKEN`), loop iterations, retries, and correlation fields have stabilized so dashboards and `PlaywrightStepMetricsService` metrics match the final telemetry model cleanly without intermediate metric churn.
- **Phase 3 & Phase 4 Can Proceed Incrementally After Phase 2:** Visual tree authoring (Phase 3) and variable/expression runtime (Phase 4) share Phase 2 as their hard prerequisite; Phase 4's compound condition UI extends Phase 3's editor cleanly.

---

## 3. Detailed Phased Plan (Phases 1–9)

---

### Phase 1: Consolidated V1 Baseline, Canonical `TestNode` Model, Shared `FlowExecutionEngine` & Sequential ActionNode UI

- **Objective:** Establish the complete clean-slate foundation across database, `execution-core`, backend, worker, and frontend while activating sequential `ActionNode` execution end-to-end (including Distributed Grid execution and live streaming UI).
- **Dependencies:** None (Entry Phase; requires manual fresh PostgreSQL DB before boot).
- **Backend Deliverables:**
  - Replace `TestCase` (`steps`) / `TestStep` / `TestStepDto` with canonical hierarchical `TestCase` (`nodes: List<TestNode>`), polymorphic `TestNode` subtypes, and recursive `TestNodeTreeWalker`.
  - Replace old active `V1` and delete `V2`–`V18` from `backend/src/main/resources/db/migration/` so no duplicate legacy SQL files or secondary chains remain in the active Flyway classpath (retaining `Legacy-Flyway-V1-V18-History.md` as historical documentation only); replace `TestCaseValidationService` with recursive node validator; update `TestCaseService`, `TestCaseFilesystemService`, and `RecordedTestCaseImportService` (keeping native JS dialog exclusion).
  - Replace linear `ExecutionService.runExecutionOnPage` loop with call to `FlowExecutionEngine`; update `mapTestCaseToPayload` & `mapObjectsToPayload` recursively via `TestNodeTreeWalker`.
  - Replace `StepExecutionResultEntity`, `StepExecutionResultJpaRepository`, and `ExecutionDispatchService` `(execution_id, step_index)` lookup with `invocation_id` + `invocation_revision` + `last_event_id` lifecycle ingestion: claim-generation fencing check, valid lifecycle progressions (`QUEUED`/`PENDING` -> `RUNNING`/`STARTED` -> terminal `PASSED`/`FAILED`/`SKIPPED`/`CANCELLED`/`ERROR`), exact duplicate no-op (`200 OK`), stale out-of-order rejection/ignore without state regression, and `409 CONFLICT` on conflicting terminal updates.
  - Update `ExecutionEntity`, `ExecutionArtifactEntity`, `ExecutionResponse`, `StepExecutionResponse`, `ExecutionStepSyncResponseDto`, and `ExecutionReportExporter` for invocation-centric fields.
- **Execution Core Deliverables:**
  - Implement `FlowExecutionEngine`, `FlowExecutionContext`, `ExecutionVariableStack` (wrapping env + immutable row variables with runtime push/pop interfaces), `ExecutionGuard` (cancel/fence/deadline), `NodeExecutor` registry, `ActionNodeExecutor` (wrapping `StepExecutor`), `FlowControlSignal`, and `FlowTelemetrySink` (emitting monotonic `invocation_revision` + `event_id` per telemetry update).
  - Reserve typed AST contracts & interfaces for `ConditionalNode`, `LoopNode`, `LoopControlNode`, `TryCatchNode`, `RetryNode`, `VariableNode`, `WaitNode`, `CallComponentNode`, `ConditionGroup`, `ConditionClause`, `ConditionEvaluator`, and `ComponentResolver` (failing with `UNSUPPORTED_NODE_TYPE` if invoked prior to their activation phases).
  - Replace flat `TestCasePayloadDto` / `TestStepPayloadDto` in `ExecutionAssignmentPackage` with hierarchical `FlowNodePayloadDto` trees + recursive `testObjects`.
- **Worker/Grid Parity:** Replace `RemoteExecutionRunner.executeAssignmentInternal` linear `for` loop with `FlowExecutionEngine` wired to Worker heartbeat, fencing, cancellation, and `invocation_id` + `invocation_revision` + `event_id` progress streaming.
- **Database / Schema Deliverables:**
  - Single consolidated `backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql` (**only** migration file in active Flyway classpath; `V2`–`V18` removed) incorporating valid `V1`–`V18` structures + invocation-centric `step_execution_results` (`invocation_id` PK, `invocation_revision`, `last_event_id`, `authored_node_id`, `parent_invocation_id ON DELETE SET NULL`, `execution_path`, `execution_seq`, `node_type`, `action VARCHAR(64)`, `uq_invocation_exec_seq`) + `step_locator_attempts` FK + `execution_artifacts.invocation_id ON DELETE SET NULL` + `executions` summary updates (`total_authored_nodes`, `total_invocations`, `failed_invocation_id`).
- **Frontend Deliverables (Phase 1 Minimum Usable UI):**
  - Update `frontend/src/types/index.ts` (`TestNode`, `ActionNode`, canonical `TestCase.nodes`, `StepExecutionResult` with `invocationId`/`invocationRevision`/`authoredNodeId`/`executionSeq`, `ValidationIssue` with `authoredNodeId`/`nodePath`).
  - Update `TestCaseEditor.tsx`, `TestCaseListSection.tsx`, `ValidationResultsPanel.tsx`, and `WebRecorderSection.tsx` so users can create tests, add/edit/reorder/delete/save/reload sequential `ActionNode`s, validate cleanly, and trigger local or Grid runs.
  - Update `hooks/useExecutionStream.ts` (key by `invocationId`, guard monotonically with `invocationRevision`/lifecycle rank, and sort by `executionSeq` instead of `stepIndex`), `ExecutionResultsModal.tsx`, and frontend unit test fixtures (`Execution.test.tsx`, `ExecutionStreamRecovery.test.tsx`, `TestCaseEditor.test.tsx`, etc.) to display invocation-centric sequential results and failure diagnostics clearly.
- **Automated Tests:**
  - Backend unit/integration tests: single-`V1` clean Flyway initialization + `hibernate.ddl-auto=validate`, canonical YAML round-trip, recursive validator, updated fencing & lifecycle telemetry ingestion tests (valid `QUEUED -> RUNNING -> PASSED` transitions accepted, exact duplicate retry `200 OK`, stale out-of-order `RUNNING` after `PASSED` ignored cleanly without regression, conflicting terminal status rejected with `409 CONFLICT`, distinct `invocation_id` accepted for repeated invocations).
  - `execution-core`: re-pointed `ExecutionCoreParityTest` covering sequential `ActionNode`s + rejecting unactivated future node types.
  - Worker/Grid parity test (`Phase10DistributedParityIntegrationTest`) + updated Vitest/React Testing Library frontend test suite.
- **Documentation:** Schema & consolidated `V1` alignment verification notes.
- **Acceptance Criteria:**
  1. `backend/src/main/resources/db/migration/` contains exclusively `V1__init_openautomate_platform.sql` (`V2`–`V18` removed), initializes cleanly on an empty PostgreSQL DB, and passes `ddl-auto=validate`.
  2. Telemetry ingestion deterministically handles valid lifecycle progressions (`QUEUED -> RUNNING -> PASSED`), exact duplicates (`200 OK`), stale out-of-order updates (ignored without state regression), conflicting terminal updates (`409 CONFLICT`), distinct retries/iterations (new `invocation_id`), and stale claim generations (rejected by fencing).
  3. User creates a sequential `ActionNode` test in UI, saves & reloads cleanly, validates it, runs it both locally and on a Distributed Grid Worker, and inspects invocation-centric results & failure diagnostics with passing backend, `execution-core`, worker, and frontend tests.

---

### Phase 2: Condition Evaluation & `IF` / `ELSE IF` / `ELSE` Branch Execution

- **Objective:** Deliver deterministic Playwright condition evaluation and single-branch `IF` / `ELSE IF` / `ELSE` execution parity locally and on Grid Workers using bounded branch-level telemetry for skipped branches.
- **Dependencies:** **Phase 1**
- **Backend Deliverables:** Semantic condition validation in `TestCaseValidationService` (`MAX_NESTING_DEPTH = 5`, Object Repository requirements, expected value validation); persist conditional invocation outcome (`condition_outcome`, `condition_summary`, selected `branch_key`) and bounded branch-level `BRANCH_NOT_TAKEN` skip markers.
- **Database / Schema Deliverables:** None (already provisioned in Phase 1 consolidated `V1`).
- **Worker / Grid Parity:** Exact parity via shared `FlowExecutionEngine` (`ConditionalNodeExecutor` + `ConditionEvaluator`):
  - Persist the `CONDITIONAL` invocation with its evaluation outcome and selected `branch_key`.
  - Execute only the selected branch's evaluated/executed child nodes under its parent invocation.
  - Persist **one bounded branch-level `BRANCH` skip marker** (`status = SKIPPED`, `skip_reason = BRANCH_NOT_TAKEN`) per non-selected branch — **never** creating invocation rows for unexecuted descendant `ActionNode`s or nested blocks inside skipped branches.
  - Post-block sibling nodes continue cleanly; `EVALUATION_ERROR` records `status = ERROR` + `condition_outcome = EVALUATION_ERROR` and halts sibling continuation without ever entering `ELSE`.
- **Frontend Deliverables:** Render `CONDITIONAL` decision badges (`TRUE`/`FALSE`/`EVALUATION_ERROR`), `Condition Evaluation Error` diagnostic banners (distinct from `FALSE`), and combine authored `TestCase.nodes` definition with branch-level `BRANCH_NOT_TAKEN` markers inside `ExecutionResultsModal.tsx` to display skipped branches cleanly.
- **Automated Tests:** Live Playwright condition suite (`ELEMENT_EXISTS`, `ELEMENT_NOT_EXISTS`, `ELEMENT_VISIBLE`, `ELEMENT_NOT_VISIBLE`, `ELEMENT_ENABLED`, `ELEMENT_DISABLED`, `TEXT_EQUALS/CONTAINS`, `VALUE_EQUALS`, `ATTRIBUTE_EQUALS`, `URL_EQUALS/CONTAINS`) across Chromium/Firefox/WebKit; verify zero descendant invocation rows are persisted for skipped `BRANCH_NOT_TAKEN` subtrees while branch-level skip markers are emitted; verify tri-state `EVALUATION_ERROR` never enters `ELSE`; verify local vs. Grid parity.
- **Documentation:** Condition Predicate Reference & Tri-State Evaluation Error Semantics guide.
- **Acceptance Criteria:**
  1. Nested `IF`/`ELSE IF`/`ELSE` flows execute identically locally and on Grid Workers across all 3 browser engines.
  2. Non-selected branches emit only branch-level `BRANCH_NOT_TAKEN` skip markers (zero unexecuted descendant `ActionNode` rows), frontend renders skipped branches cleanly from `TestCase.nodes` + branch markers, and evaluation errors fail deterministically with `EVALUATION_ERROR` without entering `ELSE`.

---

### Phase 3: Hierarchical Visual Editor & Execution Tree Viewer

- **Objective:** Upgrade authoring and reporting UI into full visual nested block editors and collapsible decision-tree viewers.
- **Dependencies:** **Phase 2**
- **Backend Deliverables:** Verify `TestCaseValidationResult` returns recursive structural node paths (`nodes[1].elseIfBranches[0].nodes[0]`) for nested UI focus.
- **Database / Schema Deliverables:** None.
- **Worker / Grid Parity:** Unchanged (executes AST authored by UI identically).
- **Frontend Deliverables:**
  - Modular recursive components in `TestCaseEditor.tsx` (`TestNodeTreeEditor`, `ConditionalBlockCard`, `ConditionClauseBuilder`): add/collapse/nest/reorder/delete conditional blocks atomically, add `ELSE IF` / toggle `ELSE`, enforce `depth <= 5` in UI, map nested validation issues to exact cards.
  - Hierarchical tree view in `ExecutionResultsModal.tsx` combining authored `TestCase.nodes` structure with invocation records and branch-level `BRANCH_NOT_TAKEN` markers so skipped branches display their authored subtree cleanly in a collapsed/dimmed state.
- **Automated Tests:** Frontend component tests (nested block CRUD, atomic block move/delete, validation focus); E2E browser test creating, saving, running, and inspecting a nested `IF`/`ELSE IF`/`ELSE` test.
- **Documentation:** Conditional Test Authoring UI Guide.
- **Acceptance Criteria:** Non-technical test authors construct, edit, validate, execute, and review nested conditional workflows completely inside the UI without manual JSON/YAML edits.

---

### Phase 4: Runtime Variables, Value Capture, Compound Conditions & Data-Driven Execution

- **Objective:** Enable mutable runtime variables, DOM value extraction, short-circuit `AND`/`OR`/`NOT` conditions, and row-isolated Data-Driven conditional execution.
- **Dependencies:** **Phase 2** (engine & evaluator) and **Phase 3** (authoring UI extended for compound groups & variables).
- **Backend Deliverables:** Update `TestCaseValidationService` for `VariableNode`, compound `ConditionGroup` (`ALL`/`ANY`/`negated`), and regex validation/ReDoS length bounds; update `DataProviderExecutionOrchestrator` & `VariableInterpolator` to inspect nested reads/writes cleanly via `TestNodeTreeWalker`.
- **Database / Schema Deliverables:** None (already supported by consolidated `V1`).
- **Worker / Grid Parity:** Activate `ExecutionVariableStack` mutable runtime layer (`Env -> Immutable Row -> Runtime/Block`) evaluated per node in `FlowExecutionEngine`, guaranteeing dynamic runtime variables work on remote Grid Workers without upfront static interpolation; mask sensitive variables in `condition_summary` & `actual_value`/`expected_value`.
- **Frontend Deliverables:** Visual `AND`/`OR`/`NOT` group builder inside `ConditionClauseBuilder` + `VariableNode` (`SET_VARIABLE`, `CAPTURE_TEXT`, `CAPTURE_ATTRIBUTE`, `CAPTURE_VALUE`, `COUNT_ELEMENTS`) forms.
- **Automated Tests:** Multi-row CSV/JSON Data Provider parallel Grid runs routing rows dynamically across `IF`/`ELSE` with zero cross-row variable contamination; short-circuit `AND`/`OR`/`NOT` unit tests; sensitive masking telemetry tests.
- **Documentation:** Variable Scoping & Compound Condition Expressions guide.
- **Acceptance Criteria:** Captured runtime variables and dataset columns drive compound conditional branches identically locally and across parallel Grid Workers with sensitive values redacted.

---

### Phase 5: `WAIT_UNTIL`, Bounded Retries & `TRY` / `CATCH` / `FINALLY` Recovery

- **Objective:** Integrate bounded wait polling, deterministic step/block retries, and failure recovery without ever swallowing fatal cancellations or timeouts.
- **Dependencies:** **Phase 2** and **Phase 4** (for error context variables like `${_error}`).
- **Backend Deliverables:** Validate `maxAttempts`, `backoffMs`, and wait ceilings in `TestCaseValidationService`; persist `attempt_number`, soft failure warnings, and `TRY`/`CATCH`/`FINALLY` branch invocations via `invocation_id`.
- **Database / Schema Deliverables:** None beyond consolidated `V1` (already includes `attempt_number`, `TRY_CATCH`/`RETRY`/`WAIT` `node_type`s, and `execution_artifacts.invocation_id`).
- **Worker / Grid Parity:** Activate `WaitNodeExecutor` / bounded `ConditionClause.waitTimeoutMs` via `WaitConditionEvaluator`, `RetryNodeExecutor` (per-node `retryPolicy` & block retries capped by `testCaseDeadlineNano`), and `TryCatchNodeExecutor`; ensure `USER_CANCELLED`, `WORKER_FENCED`, `DEADLINE_EXCEEDED`, and `BROWSER_CRASHED` bypass retries and `CATCH` immediately.
- **Frontend Deliverables:** `WaitNode`, `RetryNode`, and `TryCatchNode` editor blocks + retry attempt expansion & diagnostic badges in `ExecutionResultsModal.tsx`.
- **Automated Tests:** Flaky DOM recovery tests (`attempt 1 FAILED`, `attempt 2 PASSED` persisted without constraint collisions); `WAIT_UNTIL` timeout fallback tests; cancellation & deadline interruption tests proving `TRY/CATCH` never swallows user cancel or fencing.
- **Documentation:** Recovery, Retry & Timeout Guardrails guide.
- **Acceptance Criteria:** Async wait-before-branch and transient retry scenarios pass deterministically with full per-attempt telemetry & screenshot correlation and fail-fast cancellation behavior.

---

### Phase 6: Bounded Loops (`WHILE`, `REPEAT_UNTIL`, `FOR_EACH`) & `BREAK` / `CONTINUE`

- **Objective:** Execute bounded iterative workflows safely with mandatory infinite-loop circuit breakers and per-iteration telemetry isolation.
- **Dependencies:** **Phase 4** (variables/lists) and **Phase 5** (retry/deadline/cancellation patterns).
- **Backend Deliverables:** Validate `maxIterations` limits and static invariant that `BREAK`/`CONTINUE` appear only inside enclosing `LoopNode`; aggregate loop invocation summaries cleanly.
- **Database / Schema Deliverables:** None beyond consolidated `V1` (`loop_iteration`, `LOOP`/`LOOP_CONTROL`, unique `(execution_id, claim_generation, data_iteration_index, execution_seq)`).
- **Worker / Grid Parity:** Activate `LoopNodeExecutor` & `LoopControlNodeExecutor` (`WHILE`, `REPEAT_UNTIL`, `FOR_EACH` over lists or Playwright element collections) in `FlowExecutionEngine`; trigger Grid Worker heartbeat and cancellation checks on every iteration boundary; enforce `maxIterations` circuit breaker.
- **Frontend Deliverables:** Loop block & `Break`/`Continue` controls in `TestCaseEditor.tsx`; grouped loop iteration accordion view in `ExecutionResultsModal.tsx`.
- **Automated Tests:** Pagination (`WHILE Next enabled`), table-row scan (`FOR_EACH` + `BREAK` on match), infinite-loop circuit breaker test (`WHILE true` aborts at `maxIterations`), Grid cancellation mid-loop, multi-iteration artifact correlation test.
- **Documentation:** Loop Construct & Infinite-Loop Circuit Breaker specification.
- **Acceptance Criteria:** Multi-iteration loops execute identically locally and on Grid Workers, emit conflict-free per-iteration invocations/artifacts, and abort deterministically on `maxIterations` or cancellation.

---

### Phase 7: Parameterized Reusable Components (`CALL_COMPONENT`)

- **Objective:** Enable project-level reusable conditional sub-flows callable across multiple test cases with isolated parameter frames.
- **Dependencies:** **Phase 3** (authoring), **Phase 4** (variable stack isolation), and **Phase 5** (recovery boundaries).
- **Backend Deliverables:** Project component YAML CRUD under `<project>/components/<componentId>.yaml`, cycle detection (`A -> B -> A`), Object Repository deletion guard across components, and transitive bundling of `components` + `testObjects` inside `ExecutionAssignmentPackage`.
- **Database / Schema Deliverables:** None beyond consolidated `V1` (`component_id` column on `step_execution_results`).
- **Worker / Grid Parity:** Activate `CallComponentNodeExecutor` in `FlowExecutionEngine` pushing/popping isolated parameter scopes on `ExecutionVariableStack`; Grid Workers execute bundled components with zero extra Control Plane DB calls.
- **Frontend Deliverables:** Component Library section/editor + `CALL_COMPONENT` step card with input/output parameter mapping & tree drill-down in `ExecutionResultsModal.tsx`.
- **Automated Tests:** Component reuse across 2 test cases locally & on Grid Workers, circular dependency validation tests, parameter scope isolation tests.
- **Documentation:** Reusable Components & Parameter Binding guide.
- **Acceptance Criteria:** Parameterized conditional components run offline inside Grid Workers identically to Control Plane runs and prevent circular dependencies.

---

### Phase 8: Trace, Video & Execution Reporting Correlation

- **Objective:** Achieve rich end-to-end observability linking hierarchical invocations (`invocation_id`, `execution_seq`, `execution_path`) to screenshots, Playwright traces, console logs, video timestamps, and exported reports.
- **Dependencies:** **Phase 2**, **Phase 3**, **Phase 6**, and **Phase 7**.
- **Backend Deliverables:** Correlate console logs, screenshots (`execution_artifacts.invocation_id`), and `ExecutionReportExporter` (HTML/JSON hierarchical tree reports, retry/loop expansion, filterable `BRANCH_NOT_TAKEN` views).
- **Database / Schema Deliverables:** None beyond consolidated `V1` (`started_at`, `completed_at`, `execution_artifacts.invocation_id`).
- **Worker / Grid Parity:** Stream enriched artifact-to-invocation links cleanly over existing Grid artifact upload APIs.
- **Frontend Deliverables:** Synchronized `invocation_id` screenshot lightbox, console error filter by `invocationId` (replacing old `l.stepIndex === step.stepIndex`), loop iteration pagination for high-count loops, and `"Hide Branch-Not-Taken"` / `"Show Failure Path"` filters in `ExecutionResultsModal.tsx`.
- **Automated Tests:** Report export schema/HTML snapshot tests + large multi-iteration nested report rendering & console/screenshot correlation tests.
- **Documentation:** Execution Trace, Evidence & Reporting Guide.
- **Acceptance Criteria:** Operators trace any failed branch evaluation, retry attempt, or loop iteration directly to its exact screenshot, console error, and Playwright trace window in both UI and downloadable reports.

---

### Phase 9: Telemetry Observability & Grafana Dashboard Reconciliation

- **Objective:** Reconcile Prometheus metrics, Micrometer instrumentation, alerting/recording rules, and all Grafana dashboards (`docker/observability/` and `deployment/observability/`) with the finalized invocation-centric telemetry model.
- **Dependencies:** **Phase 1** (new schema/entities), **Phase 6** (stable loop/retry invocation semantics), and **Phase 8** (stabilized reporting/correlation).
- **Scope Inspected in Repository:**
  - `backend/src/main/java/com/openautomate/service/telemetry/PlaywrightStepMetricsService.java`
  - `docker/observability/grafana/datasources/datasources.yml` (Prometheus, Loki, Tempo, Alertmanager) & `provisioning/`
  - `docker/observability/grafana/dashboards/07-playwright-automation-steps.json`, `13-suite-reliability-analytics.json`, `01-platform-executive-slo.json`, `04-postgres-engine.json` (and mirrored files in `deployment/observability/`)
  - `docker/observability/prometheus/rules/alert_rules.yml` & `recording_rules.yml` (and mirrored files in `deployment/observability/prometheus/`)
- **Backend Deliverables:**
  - Fix `PlaywrightStepMetricsService` `@PostConstruct` startup scan to handle nullable `action` on container nodes (`CONDITIONAL`, `LOOP`, `TRY_CATCH`, `RETRY`, `COMPONENT`) safely and record invocation metrics with bounded tags (`node_type`, `action_or_node`, `status`, `skip_reason` — e.g. distinguishing `BRANCH_NOT_TAKEN` from failure skips — plus condition error / retry / loop outcome counters without high-cardinality label leaks).
- **Database / Schema Deliverables:** Validate no dashboard, SQL exporter, or script references dropped legacy columns (`step_index` identity, obsolete status literals).
- **Worker / Grid Parity:** Ensure Control Plane and Grid worker step telemetry both feed updated `PlaywrightStepMetricsService` invocation metrics consistently.
- **Frontend / Observability Deliverables:**
  - Update dashboards `07-playwright-automation-steps.json` and `13-suite-reliability-analytics.json` and `01-platform-executive-slo.json` across **both** `docker/observability/` and `deployment/observability/` (preserving existing valid panels, removing misleading hardcoded fallbacks where inappropriate or updating PromQL selectors to exclude `BRANCH_NOT_TAKEN` skips from failure/pass-rate distortion, and adding visualizations for conditional branch evaluations, condition evaluation errors, retry attempts, and loop invocations).
  - Verify Prometheus `recording_rules.yml` / `alert_rules.yml` compatibility and Grafana provisioning sync (`diff` clean between `docker/observability` and `deployment/observability` dashboard sets).
- **Automated Tests & Validation:**
  - Backend unit/integration tests for `PlaywrightStepMetricsService` with mixed `ActionNode`, `ConditionalNode` (`TRUE`/`FALSE`/`EVALUATION_ERROR`), `BRANCH_NOT_TAKEN`, `RetryNode`, and `LoopNode` invocation records + startup null-`action` safety.
  - PromQL JSON schema / rule validation checks (`promtool check rules` if available in environment or automated metric-name consistency test checking dashboard PromQL queries against emitted Micrometer meter names) + live provisioned Grafana inspection on AlmaLinux VM.
- **Documentation:** Updated Observability Metrics & Dashboard Catalog (explicitly documenting which metrics are emitted at Phase 9 vs. deferred if future extensions are added).
- **Acceptance Criteria:**
  1. Application startup pre-population on mixed hierarchical invocation rows succeeds without errors.
  2. Dashboards `01`, `07`, and `13` load cleanly in Grafana with valid PromQL queries, accurate pass rates unaffected by `BRANCH_NOT_TAKEN` skips, and working panels for condition evaluations, condition errors, retries, and loops.
  3. `docker/observability` and `deployment/observability` dashboard definitions are synchronized cleanly.

---

## 4. Recommended First Implementation Phase

**Start with Phase 1 (Consolidated V1 Baseline, Canonical `TestNode` Model, Shared `FlowExecutionEngine` & Sequential `ActionNode` UI).**

Why:
1. Putting the clean `V1` PostgreSQL schema, `TestNode` AST, `FlowExecutionEngine`, and `invocation_id`-keyed frontend/streaming pipeline in place immediately eliminates every legacy flat-step assumption in one coordinated slice.
2. Limiting Phase 1 runtime activation strictly to sequential `ActionNode`s lets engineering validate end-to-end UI creation -> YAML Git persistence -> Control Plane & Grid Worker execution -> live WebSocket streaming -> database & artifact correlation cleanly before turning on branching predicates in Phase 2.
