# OpenAutomate — Conditional Execution Capability: Scope Definition & Phased Implementation Roadmap

> **Status:** Scope Definition & Phased Roadmap Only (No Code Implemented)  
> **Scope Boundary:** Excludes native JavaScript dialog capture (`window.alert()`, `window.confirm()`, `window.prompt()`) and Chrome extension Web Recorder dialog capture changes.  
> **Target Location:** `docs/conditional_execution/Conditional-Execution-Roadmap.md`  
> **Companion Document:** [Conditional-Execution-Architecture-Assessment.md](./Conditional-Execution-Architecture-Assessment.md)

---

## 1. Complete Initiative Scope Mapping

| Domain | Included Capabilities Across Full Initiative | Target Phase |
|---|---|---|
| **A. Basic Conditional Branching** | `IF` / `ELSE IF` / `ELSE` / `END IF` semantics via structured block containers, nested blocks (up to depth 5), exclusive single-branch execution, continuation after block, structural validation | Phases 1, 2, 3 |
| **B. Runtime Condition Evaluation** | Element exists/not exists, visible/hidden, enabled/disabled, text equals/contains/regex, attribute equals/contains, input value equals, URL/title/page-state, runtime variable comparison | Phases 1, 2, 4 |
| **C. Dynamic & Optional UI Handling** | Optional cookie banners, onboarding modals, role-dependent flows, optional `ELSE` omission, `ELEMENT_EXISTS` / `ELEMENT_VISIBLE` tri-safe checks (`count == 0` -> `false`), optional `waitTimeoutMs` | Phases 2, 5 |
| **D. Wait & Timeout Integration** | `WAIT_UNTIL` predicate checks integrated into conditions, configurable short wait grace windows on `IF`, deadline enforcement (`testCaseDeadlineNano`) | Phase 5 |
| **E. Loops & Iteration** | Bounded `WHILE`, `REPEAT_UNTIL`, `FOR_EACH` (over lists/table rows/elements), `BREAK`, `CONTINUE`, strict `maxIterations` circuit breakers, DB telemetry identity evolution | Phase 6 |
| **F. Variables & Expressions** | Scoped runtime variables (`SET_VARIABLE`), DOM capture (`GET_TEXT`, `GET_ATTRIBUTE`, `GET_VALUE`, `COUNT_ELEMENTS`), compound boolean logic (`AND`/`OR`/`NOT`/grouping), typed string/number/boolean comparisons | Phase 4 |
| **G. Data-Driven Integration** | Conditional branches driven by `${data.var}` / `${var}` dataset columns, strict per-row variable scope isolation in parallel Grid Workers | Phase 4 |
| **H. Failure Handling & Recovery** | `TRY` / `CATCH` / `FINALLY` recovery blocks, bounded retry-step/retry-block policies, soft/optional assertions (`continueOnFailure`), diagnostic capture without masking fatal infrastructure errors | Phase 5 |
| **I. Authoring, Reusability & Visualization** | Visual nested block editor in `TestCaseEditor.tsx`, YAML/JSON import-export round-trip, hierarchical execution & branch visualization in `ExecutionResultsModal.tsx`, parameterized reusable components/keywords | Phases 3, 7, 8 |
| **Explicit Exclusion** | **Native JS Dialog Recording (`alert`/`confirm`/`prompt`)** — Chrome extension & Web Recorder dialog interception are explicitly out of scope for this initiative | Excluded |

---

## 2. Phase Dependency Graph

```mermaid
flowchart TD
    P1["Phase 1: Core Flow Engine, AST Schema 2.0 & Condition Contracts"]
    P2["Phase 2: Runtime Condition Evaluator & Basic IF / ELSE Execution Parity"]
    P3["Phase 3: Visual Nested Block Authoring UI & YAML Round-Trip"]
    P4["Phase 4: Runtime Variables, Compound Expressions & Data-Driven Isolation"]
    P5["Phase 5: Wait-Integrated Conditions, Retries & Try/Catch Recovery"]
    P6["Phase 6: Bounded Loops (WHILE / FOR_EACH), Break/Continue & Telemetry Migration"]
    P7["Phase 7: Reusable Parameterized Components with Conditional Flows"]
    P8["Phase 8: Hierarchical Branch Visualization, Trace Correlation & Reporting"]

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
```

---

## 3. Detailed Phased Roadmap

---

### Phase 1: Shared Flow Engine, Structured AST Schema `2.0`, & Validation Foundation

- **Phase ID & Title:** Phase 1 — Core Flow Engine, AST Schema `2.0`, & Condition Contracts
- **Objective:** Replace duplicated flat step loops with a shared `execution-core` flow orchestrator and establish the backward-compatible structured AST and condition schema before adding runtime predicates or UI builders.
- **Exact Scope:**
  - Extract linear step-loop orchestration from `ExecutionService` and `RemoteExecutionRunner` into a shared `FlowExecutionEngine` in `execution-core` (zero behavioral change for existing `1.0` tests).
  - Extend `TestStep`, `TestStepDto`, `TestCasePayloadDto`, and `TestStepPayloadDto` with backward-compatible branch fields (`branches` / `thenSteps` / `elseSteps` / `conditionGroup`) and `IF_BLOCK` `ActionType` metadata ($\le 32$ chars).
  - Introduce `TestStepTreeWalker` to recursively traverse steps for validation, variable extraction, and object repository packaging.
  - Upgrade `TestCaseValidationService` to accept `schemaVersion` `"1.0"` and `"2.0"` with recursive validation and nesting depth limit enforcement (`MAX_NESTING_DEPTH = 5`).
- **Included Capabilities:** Architectural parity refactor, Schema `2.0` AST & Condition DTO contracts, recursive tree walker, recursive validation, Grid Worker payload serialization of tree steps.
- **Excluded Capabilities:** Live Playwright DOM condition evaluation, `TestCaseEditor` nested UI controls, loops, retries, `SET_VARIABLE`, `TRY`/`CATCH`.
- **Dependencies:** None (Entry Phase).
- **Backend Changes Required:**
  - Update `TestCase.java`, `TestStepDto.java`, `TestCaseService.java` mapping.
  - Update `TestCaseValidationService.java` (`"1.0"` & `"2.0"` support, recursive branch & depth validation, unique step ID check across entire tree).
  - Update `ExecutionService.runExecutionOnPage` to delegate loop iteration to `FlowExecutionEngine`; update `mapTestCaseToPayload` and `mapObjectsToPayload` to use `TestStepTreeWalker`.
- **Execution Core Changes Required:**
  - Add `FlowExecutionEngine`, `FlowStepCallbacks`, `TestStepTreeWalker`, `ConditionGroup`, `ConditionClause`, `ConditionType`, `ConditionOperator`, and `ConditionEvaluationResult` (`TRUE`/`FALSE`/`EVALUATION_ERROR`).
  - Update `TestStep`, `ActionType` (`IF_BLOCK`), `TestStepPayloadDto`, `VariableInterpolator.extractVariableNames` (recursive walk), and `StepExecutionResult` optional branch/path metadata.
- **Worker Changes Required:**
  - Refactor `RemoteExecutionRunner.executeAssignmentInternal` loop to invoke `FlowExecutionEngine` with Grid streaming/heartbeat callbacks.
- **Frontend / Test Case Editor Changes Required:** None in Phase 1 (backend/core parity and contract lock-in first; schema `"1.0"` tests unaffected).
- **Data Model / Persistence Changes:** YAML AST fields in `<project>/tests/<id>.yaml` (`@JsonInclude(NON_NULL)` keeps `"1.0"` files clean). No SQL migration required yet.
- **Validation & Backward Compatibility Considerations:** All existing `"1.0"` YAML test cases must deserialize, validate, execute locally, and execute on Grid Workers identically with zero schema migration needed.
- **Testing & Verification Strategy:**
  - `ExecutionCoreParityTest` parity suite verifying identical step results between `ExecutionService` and `RemoteExecutionRunner` on `"1.0"` tests.
  - Unit tests for `TestCaseValidationService` (`"1.0"`, `"2.0"`, duplicate nested step IDs, nesting depth > 5 rejected), `TestStepTreeWalker`, `VariableInterpolator`, and Jackson YAML round-trip serialization.
- **Acceptance Criteria:**
  1. Control Plane and Grid Worker both run existing tests exclusively through `FlowExecutionEngine`.
  2. Valid `"2.0"` YAML containing an `IF_BLOCK` validates, serializes into `ExecutionAssignmentPackage`, and gathers nested `testObjects` and `${vars}`.
  3. All existing `"1.0"` unit and integration tests pass unmodified.
- **Documentation Deliverables:** Schema `2.0` YAML contract specification & validation rule matrix.
- **Risks & Open Decisions:** Confirm whether `ConditionOperator` enums should separate string vs. numeric operators upfront (recommended: typed operator enum from Phase 1).
- **Estimated Complexity:** **Medium**

---

### Phase 2: Runtime Condition Evaluator & Basic `IF` / `ELSE IF` / `ELSE` Execution Parity

- **Phase ID & Title:** Phase 2 — Runtime Condition Evaluator & Core `IF` / `ELSE IF` / `ELSE` Execution
- **Objective:** Deliver end-to-end executable `IF` / `ELSE IF` / `ELSE` branching across Chromium, Firefox, and WebKit for both Control Plane and Grid Worker executions using essential browser-state conditions.
- **Exact Scope:**
  - Implement `ConditionEvaluator` in `execution-core` using Playwright `PlaywrightLocatorResolver` + `BrowserFrameManager` + `Page` checks.
  - Essential Phase 2 Condition Types: `ELEMENT_EXISTS`, `ELEMENT_NOT_EXISTS`, `ELEMENT_VISIBLE`, `ELEMENT_NOT_VISIBLE`, `ELEMENT_ENABLED`, `ELEMENT_DISABLED`, `ELEMENT_TEXT_EQUALS`, `ELEMENT_TEXT_CONTAINS`, `ELEMENT_VALUE_EQUALS`, `ELEMENT_ATTRIBUTE_EQUALS`, `URL_CONTAINS`, `URL_EQUALS`.
  - Implement `FlowExecutionEngine` branch selection: evaluate `IF` and ordered `ELSE IF` clauses sequentially, execute **only** the winning branch (or `ELSE` if present), mark unexecuted branch steps cleanly (`SKIPPED` with non-failure branch-skip diagnostic) or record winning branch path without falsely triggering `hadFailure`, then resume normal execution after the block.
  - Support nested `IF_BLOCK` execution inside winning branches.
- **Included Capabilities:** Runtime DOM/URL condition evaluation, tri-state (`TRUE`/`FALSE`/`EVALUATION_ERROR`) handling, optional element tolerance (`count == 0` -> `false` for visibility/state checks), strict vs. any-match multi-element policy, optional short `timeoutMs` grace window, nested `IF` execution, local & Grid parity, flat telemetry compatibility.
- **Excluded Capabilities:** Compound `AND`/`OR` UI grouping, `SET_VARIABLE`, `WHILE`/`FOR_EACH` loops, `TRY`/`CATCH`, rich visual nested editor (Phase 3 handles full visual UI; Phase 2 includes minimal JSON/API + basic execution report support).
- **Dependencies:** **Phase 1**
- **Backend Changes Required:**
  - Extend `TestCaseValidationService` with semantic validation for Phase 2 `ConditionType`s (object required for element conditions, expected value required for text/attribute/URL checks).
  - Ensure `StepExecutionResultEntity` persistence cleanly handles conditional header step (`IF_BLOCK`) + executed/skipped child steps with unique `step_index` values inside `uq_step_results_event_identity`.
- **Execution Core Changes Required:**
  - Implement `ConditionEvaluator` + modular predicate handlers reusing locator/frame resolution from `StepExecutor` / `WaitCondition`.
  - Extend `FlowExecutionEngine` to evaluate `IF_BLOCK` branches, emit condition evaluation diagnostics (`matchedBranchIndex`, `actualValue`), propagate inner `FAILED`/`ERROR` statuses cleanly to abort remaining steps identically to linear execution.
- **Worker Changes Required:** Forward `IF_BLOCK` & branch `StepExecutionResult` telemetry events via existing `streamStepProgress`. (No custom loop code needed thanks to Phase 1 `FlowExecutionEngine`.)
- **Frontend / Test Case Editor Changes Required:** Display `IF_BLOCK` / branch metadata clearly in `ExecutionResultsModal.tsx` status badges without breaking flat step sorting (full interactive block authoring lands in Phase 3).
- **Data Model / Persistence Changes:** Additive diagnostic metadata inside `StepExecutionResult.diagnostic` / `StepExecutionResponse` (no PostgreSQL DDL migration required).
- **Validation & Backward Compatibility Considerations:** Missing object reference in Object Repository (`EVALUATION_ERROR`) fails fast instead of falling through to `ELSE`.
- **Testing & Verification Strategy:**
  - Integration tests against live HTML fixture pages (optional cookie banner present vs. absent, login vs. already logged in, `ELSE IF` chain, 3-level nested `IF`, `count == 0` on `ELEMENT_ENABLED` evaluating cleanly to `false`).
  - Cross-engine Playwright verification (Chromium, Firefox, WebKit) and `ExecutionCoreParityTest` local-vs-Grid parity verification.
- **Acceptance Criteria:**
  1. `IF` / `ELSE IF` / `ELSE` workflows (login branch, cookie banner, nested `IF`) execute identically locally and on distributed Grid Workers across Chromium, Firefox, and WebKit.
  2. Absent optional element produces `FALSE` and enters `ELSE` cleanly; invalid locator/missing Object ID produces `ERROR`.
  3. Post-`IF` steps always execute when the active branch succeeds.
- **Documentation Deliverables:** Supported Condition Predicates Reference & Tri-State Evaluation Semantics guide.
- **Risks & Open Decisions:** Decide whether skipped non-taken branch steps emit `SKIPPED` rows or are excluded by config flag (Recommended: emit `SKIPPED` with `BRANCH_NOT_TAKEN` diagnostic so `step_index` stays predictable and auditable).
- **Estimated Complexity:** **High**

---

### Phase 3: Test Case Editor Visual Conditional Block Authoring & YAML/JSON Tooling

- **Phase ID & Title:** Phase 3 — Visual Nested Conditional Block Authoring & Round-Trip Compatibility
- **Objective:** Empower test authors to create, reorder, nest, inspect, and validate `IF` / `ELSE IF` / `ELSE` blocks safely in `TestCaseEditor.tsx` without manually editing YAML.
- **Exact Scope:**
  - Replace/augment flat `steps.map(...)` in `TestCaseEditor.tsx` with a recursive `StepNodeList` component supporting indentation, collapsible `IF` / `ELSE IF` / `ELSE` containers, `"Add Step Inside Branch"`, `"Add Else If Branch"`, `"Toggle Else Branch"`, and atomic block move/delete/duplicate.
  - Condition builder UI inside `IF` / `ELSE IF` headers (Condition Type picker, Object Repository dropdown auto-filtering, operator & expected value inputs, optional short wait `timeoutMs`).
  - Inline validation highlighting mapped directly to `TestCaseValidationService` recursive paths (e.g., `steps[2].elseIfBranches[0].condition`).
  - JSON/YAML Import & Export support in existing test case import/export flows preserving Schema `2.0` trees.
- **Included Capabilities:** Visual nested tree editor, safe atomic reorder within/across compatible scopes, nesting depth guardrails in UI (disabling nested `IF` creation at depth 5), inline validation errors, import/export round-trip.
- **Excluded Capabilities:** Compound `AND`/`OR` visual pills (added in Phase 4), loop/try-catch block widgets (added in Phases 5–6), Web Recorder automatic conditional generation.
- **Dependencies:** **Phase 2** (executable backend/worker behavior must exist so saved blocks run immediately).
- **Backend Changes Required:** Verify `TestCaseImportExportService` / DTOs preserve nested step structures and `schemaVersion = "2.0"`.
- **Execution Core Changes Required:** None (reuses Phase 1–2 AST).
- **Worker Changes Required:** None.
- **Frontend / Test Case Editor Changes Required:**
  - Update `frontend/src/types/index.ts` (`TestStep` tree types, `ConditionGroup`, `ConditionClause`, `ActionType` extensions).
  - Refactor `TestCaseEditor.tsx` into modular recursive components (`StepCard`, `ConditionalBlockCard`, `ConditionBuilder`).
  - Prevent accidental orphan deletion or illegal depth > 5 nesting in UI move/add handlers.
- **Data Model / Persistence Changes:** None beyond Schema `2.0` AST.
- **Validation & Backward Compatibility Considerations:** Opening any `"1.0"` test case works unchanged; adding a conditional block automatically sets/saves `schemaVersion: "2.0"` with clear editor confirmation.
- **Testing & Verification Strategy:** Frontend React component unit/UI tests (adding/reordering/deleting nested blocks, validation error placement) + Playwright end-to-end UI authoring -> save -> execute -> inspect results test.
- **Acceptance Criteria:** Authors can build a nested `IF` / `ELSE IF` / `ELSE` test entirely in UI, save to Git YAML, reload cleanly, and run it end-to-end.
- **Documentation Deliverables:** User Authoring Guide for Conditional Test Cases.
- **Risks & Open Decisions:** Ensure large nested trees remain responsive and keyboard-accessible inside `TestCaseEditor.tsx`.
- **Estimated Complexity:** **Medium**

---

### Phase 4: Runtime Variables, Compound Expressions & Data-Driven Execution Isolation

- **Phase ID & Title:** Phase 4 — Runtime Variables, Compound Boolean Expressions & Data-Provider Isolation
- **Objective:** Enable tests to capture runtime values from the browser, combine conditions with `AND` / `OR` / `NOT`, evaluate numeric/string/regex expressions, and execute conditional branches reliably across parallel Data Provider rows.
- **Exact Scope:**
  - Promote `BrowserSessionContext.iterationVariables` into a structured `ExecutionVariableScope` (Layer 1: Project/Env -> Layer 2: Immutable Data Provider Row -> Layer 3: Per-Execution Mutable Runtime Variables).
  - Add runtime variable & capture actions (`SET_VARIABLE`, `CAPTURE_TEXT`, `CAPTURE_ATTRIBUTE`, `CAPTURE_VALUE`, `COUNT_ELEMENTS`).
  - Enable `ConditionGroup` logical combinators (`ALL` = `AND`, `ANY` = `OR`, `negated` = `NOT`, nested sub-groups) with short-circuit evaluation (`AND` stops on first `FALSE`; `OR` stops on first `TRUE`).
  - Add variable & expression conditions (`VAR_EQUALS`, `VAR_CONTAINS`, `VAR_MATCHES_REGEX`, `NUMERIC_GT`/`LT`/`EQ`, `URL_MATCHES_REGEX`, `TITLE_CONTAINS`, `ELEMENT_COUNT_COMPARE`, `JS_EXPRESSION_TRUTHY` sandboxed/guarded).
  - Integrate with `DataProviderExecutionOrchestrator` so `${data.userType}` or row parameters drive `IF` branches with strict per-row isolation across Grid Workers.
- **Included Capabilities:** Scoped mutable runtime variables, DOM value extraction, compound `AND`/`OR`/`NOT` conditions, numeric/regex predicates, variable-driven branching with Data Providers, sensitive variable masking in condition diagnostics (`VariableInterpolator.isSensitiveKey`).
- **Excluded Capabilities:** Cross-test global variable sharing (prohibited to protect parallel isolation), unbounded loops.
- **Dependencies:** **Phase 2** (core evaluator) + benefits from **Phase 3** (for compound condition UI builder).
- **Backend Changes Required:** Update `TestCaseValidationService` for variable actions, compound condition groups, and regex syntax pre-validation; verify `DataProviderExecutionOrchestrator` collects variables inside condition clauses & nested blocks via `TestStepTreeWalker`.
- **Execution Core Changes Required:**
  - Implement `ExecutionVariableScope` + short-circuit compound `ConditionGroup` evaluation in `ConditionEvaluator`.
  - Support dynamic late interpolation inside `FlowExecutionEngine` right before each step/condition runs (so a variable set in Step 2 is visible to an `IF` in Step 3!).
- **Worker Changes Required:** Verify `RemoteExecutionRunner` uses dynamic per-step variable context rather than pre-interpolating the entire test case up front before runtime variables exist. *(Critical parity fix!)*
- **Frontend / Test Case Editor Changes Required:** Multi-clause `AND` / `OR` group editor inside `ConditionBuilder` + new variable/capture step forms.
- **Data Model / Persistence Changes:** New `ActionType` constants (all $\le 32$ chars) and `ConditionGroup` multi-clause YAML serialization.
- **Validation & Backward Compatibility Considerations:** Preserve sensitive parameter masking so passwords/tokens never appear in condition `actualSummary` logs.
- **Testing & Verification Strategy:** Multi-row CSV/JSON DataProvider Grid tests proving zero variable leakage between concurrent row iterations; unit tests for `AND`/`OR`/`NOT` short-circuiting and sensitive masking.
- **Acceptance Criteria:**
  1. Runtime variable captured from DOM drives downstream `IF` / `ELSE` branch both locally and on Grid Workers.
  2. Parallel DataProvider execution cleanly routes row 1 through `IF` and row 2 through `ELSE` with zero cross-row variable contamination.
  3. Sensitive keys referenced in conditions remain masked (`***`) in telemetry/logs.
- **Documentation Deliverables:** Variable Scoping & Expression Reference.
- **Risks & Open Decisions:** ReDoS safety for user regexes (enforce length limits / safe timeout matching).
- **Estimated Complexity:** **High**

---

### Phase 5: Wait-Integrated Conditions, Bounded Retries & Failure/Recovery Handling

- **Phase ID & Title:** Phase 5 — Wait-Until Conditions, Bounded Retries & `TRY` / `CATCH` Recovery
- **Objective:** Unify Playwright wait primitives with conditional execution so tests handle asynchronous UI transitions cleanly, retry flaky blocks safely, and execute deterministic diagnostic/cleanup recovery flows without masking genuine failures.
- **Exact Scope:**
  - Integrate `WaitCondition` polling into conditional flows (`WAIT_UNTIL` condition or `ConditionClause.waitTimeoutMs` backed by `WaitActionHandler` polling architecture).
  - Add bounded recovery blocks (`TRY` / `CATCH` / `FINALLY` or `ON_FAILURE` recovery handler) and bounded `RETRY_BLOCK` (`maxRetries`, `backoffMs`, capped by platform ceiling and `testCaseDeadlineNano`).
  - Add soft/optional failure mode (`continueOnFailure` / optional assertion vs. hard test failure) and explicit diagnostic actions (e.g., capture screenshot/log inside `ELSE` or `CATCH`).
  - Distinguish recoverable step/assertion errors from unrecoverable session aborts (e.g., `USER_CANCELLED`, `TEST_TIMEOUT_EXCEEDED`, `BROWSER_CRASHED` bypass `CATCH` and abort immediately).
- **Included Capabilities:** Dynamic `WAIT UNTIL ...` + `IF` workflows, bounded step/block retries, `TRY` / `CATCH` / `FINALLY`, failure metadata preservation (so `CATCH` recovery can still report root-cause warnings or explicit `FAIL_TEST` / `MARK_FAILURE`).
- **Excluded Capabilities:** Unlimited retries, swallowing user cancellations or deadline timeouts.
- **Dependencies:** **Phase 2**, **Phase 4** (optional runtime error metadata variables like `${_lastError}`).
- **Backend Changes Required:** Validation rules capping `maxRetries` (e.g., $\le 5$) and wait ceilings; telemetry updates if retry attempts emit multiple step rows (requires either Phase 6's `execution_seq` migration pulled forward or summary-attempt attachment on the first release — **recommend executing the Flyway `execution_seq` migration cleanly at the start of Phase 5** if per-attempt rows are persisted).
- **Execution Core Changes Required:**
  - Bridge `WaitConditionEvaluator` polling into `ConditionEvaluator` when `waitTimeoutMs > 0`.
  - Add `TRY_CATCH` / `RETRY_BLOCK` handlers in `FlowExecutionEngine` with strict deadline checks (`testCaseDeadlineNano`) and non-catchable fatal error classification.
- **Worker Changes Required:** Ensure retry/recovery steps respect worker heartbeat and cancellation checks identically to Control Plane runs.
- **Frontend / Test Case Editor Changes Required:** `TRY` / `CATCH` / `FINALLY` visual container, retry count/backoff inputs, `ExecutionResultsModal.tsx` display of recovered vs. retried steps.
- **Data Model / Persistence Changes:** Recommended Flyway migration adding `execution_seq` (and `attempt_number` / `loop_iteration` nullable metadata) to `step_execution_results`, updating `uq_step_results_event_identity` to `(execution_id, claim_generation, data_iteration_index, execution_seq)` so retries and upcoming loops share one unified telemetry model.
- **Validation & Backward Compatibility Considerations:** Legacy `execution_seq` backfilled cleanly for existing historical rows (`execution_seq = step_index`).
- **Testing & Verification Strategy:** Simulated flaky DOM element test (appears on attempt 2), `WAIT_UNTIL` timeout fallback to `ELSE` diagnostic capture, cancellation test proving `TRY/CATCH` never swallows user cancel or test timeout.
- **Acceptance Criteria:**
  1. Async UI example (`WAIT UNTIL Submit visible` -> `IF visible Click ELSE Capture & Fail`) runs deterministically with zero arbitrary `Thread.sleep`.
  2. Cancellation/timeout interrupts `RETRY` and `TRY/CATCH` cleanly within seconds.
- **Documentation Deliverables:** Failure Recovery & Retry Guardrails Specification.
- **Risks & Open Decisions:** Migrating `uq_step_results_event_identity` cleanly with zero downtime on existing `step_execution_results` rows (backfill `execution_seq = step_index` in Flyway migration).
- **Estimated Complexity:** **High**

---

### Phase 6: Bounded Loops & Iteration Controls

- **Phase ID & Title:** Phase 6 — Bounded Loops (`WHILE`, `REPEAT_UNTIL`, `FOR_EACH`) & Loop Controls
- **Objective:** Support controlled repetitive flows (pagination, table scanning, multi-item processing, retry polling) with strict infinite-loop protection.
- **Exact Scope:**
  - Loop constructs: `WHILE` (pre-condition using `ConditionGroup`), `REPEAT_UNTIL` (post-condition), `FOR_EACH` (iterating a resolved list variable, dataset subset, or matched Playwright locator collection via index variable e.g., `${item}`, `${_index}`).
  - Loop control steps: `BREAK`, `CONTINUE`.
  - Mandatory guardrails: required `maxIterations` (default e.g. `10`, hard platform cap e.g. `100`), per-iteration `testCaseDeadlineNano` + cancellation check, configurable `onMaxIterationsExceeded` (`FAIL` by default).
- **Included Capabilities:** Bounded loops, element-list/variable iteration, `BREAK`/`CONTINUE`, nested loop + `IF` support (within overall depth cap), iteration-indexed telemetry via `execution_seq` + `loop_iteration`.
- **Excluded Capabilities:** Unbounded `while(true)` loops, recursion.
- **Dependencies:** **Phase 4** (variables/lists), **Phase 5** (`execution_seq` telemetry identity migration & deadline/cancellation patterns).
- **Backend Changes Required:** Validate `maxIterations` bounds, validate `BREAK`/`CONTINUE` are only placed inside an enclosing loop ancestor (`TestCaseValidationService`), update report aggregation queries for multi-iteration step sequences.
- **Execution Core Changes Required:** Loop execution state machine in `FlowExecutionEngine` with `BreakSignal` / `ContinueSignal` scoped strictly to innermost loop and iteration-local variable binding.
- **Worker Changes Required:** Ensure long loops emit incremental `StepExecutionResult` progress without overflowing memory or missing worker lease heartbeats.
- **Frontend / Test Case Editor Changes Required:** Loop block container in `TestCaseEditor.tsx`, `maxIterations` required field, visual `Break` / `Continue` step pills.
- **Data Model / Persistence Changes:** Populate `loop_iteration` and `execution_seq` fields on `StepExecutionResultEntity` (migrated in Phase 5).
- **Validation & Backward Compatibility Considerations:** Non-loop tests retain identical reporting counts and summary metrics.
- **Testing & Verification Strategy:** Pagination test (`WHILE Next button enabled` with `maxIterations = 5`), infinite-loop circuit breaker test (`WHILE true` aborts cleanly at `maxIterations`), `FOR_EACH` table row scan + `BREAK` on match.
- **Acceptance Criteria:**
  1. Unbounded condition hits `maxIterations` circuit breaker cleanly and marks failure with clear diagnostic.
  2. Multi-iteration steps persist and render cleanly in execution reports without unique constraint collisions.
- **Documentation Deliverables:** Loop & Iteration Authoring Guide + Circuit Breaker Policy.
- **Risks & Open Decisions:** Defining summary step pass/fail counts (`totalSteps` = unique authored steps vs. executed step invocations — recommend showing both clearly in UI).
- **Estimated Complexity:** **High**

---

### Phase 7: Reusable Parameterized Components / Keywords with Conditional Flows

- **Phase ID & Title:** Phase 7 — Reusable Conditional Components & Shared Sub-Flows
- **Objective:** Allow teams to extract common conditional workflows (e.g., `"Ensure Logged In"`, `"Dismiss Optional Modals"`, `"Navigate To Tab If Not Active"`) into parameterized reusable components shared across multiple test cases.
- **Exact Scope:**
  - Introduce reusable `TestComponent` / `CALL_COMPONENT` step referencing a project-scoped sub-flow YAML (`<project>/components/<componentId>.yaml`) with declared input/output parameters and referenced `testObjects`.
  - Resolve component graphs at validation & dispatch time: cycle detection (`A -> B -> A` rejected), flattening/bundling all transitive components + `testObjects` into `ExecutionAssignmentPackage` so Grid Workers need zero extra DB calls.
- **Included Capabilities:** Parameterized input/output binding, conditional logic inside reusable components, circular dependency validation, Grid Worker static bundling.
- **Excluded Capabilities:** Cross-project shared component registries (project-scoped Git first).
- **Dependencies:** **Phase 3** (authoring), **Phase 4** (variable scoping), **Phase 5** (recovery/diagnostics).
- **Backend Changes Required:** Component CRUD + Git storage service, transitive object/variable dependency collector, cycle detector in `TestCaseValidationService`.
- **Execution Core Changes Required:** Scoped component frame push/pop in `FlowExecutionEngine` + `ExecutionVariableScope` (isolated local parameters + explicit output mapping).
- **Worker Changes Required:** Deserialize bundled `components` map inside `ExecutionAssignmentPackage`.
- **Frontend / Test Case Editor Changes Required:** Component library editor + `CALL_COMPONENT` step selector with parameter mapping inputs.
- **Data Model / Persistence Changes:** `<project>/components/*.yaml` in project Git repo; `ExecutionAssignmentPackage` additive `components` map.
- **Validation & Backward Compatibility Considerations:** Deleting a component used by a test case triggers dependency guard warning just like Object Repository deletions.
- **Testing & Verification Strategy:** Transitive component resolution tests, cycle detection tests, Grid Worker execution with nested conditional component.
- **Acceptance Criteria:** Two test cases reuse one conditional `"Login If Needed"` component across both local and Grid execution, overriding inputs cleanly.
- **Documentation Deliverables:** Reusable Components & Parameter Contract Guide.
- **Risks & Open Decisions:** Versioning / Git commit pinning (`executionGitRevision` already supported in OpenAutomate handles component consistency cleanly).
- **Estimated Complexity:** **High**

---

### Phase 8: Hierarchical Execution Tree Reporting, Video/Trace Correlation & Analytics

- **Phase ID & Title:** Phase 8 — Hierarchical Branch Visualization, Trace Correlation & Analytics
- **Objective:** Upgrade reporting, Playwright trace/video alignment, and analytics dashboards from flat lists into clear visual decision trees showing why branches were taken, what predicates evaluated to, and how loops/retries unfolded.
- **Exact Scope:**
  - Upgrade `ExecutionResultsModal.tsx`, HTML/JSON report exports, and telemetry DTOs with hierarchical `stepPath` / `parentStepId` tree rendering, collapsible `IF` / `ELSE` / Loop containers, dimmed `"Not Taken"` skipped branches, condition evaluation badges (`TRUE` / `FALSE`, expected vs. actual, evaluation duration), and iteration tabs for loops/retries.
  - Ensure Playwright trace/screenshot/console-log correlation links cleanly to nested `execution_seq` steps.
  - Ensure Grafana / Execution Analytics step metrics distinguish executed steps from `BRANCH_NOT_TAKEN` skips so pass-rate KPIs are not skewed.
- **Included Capabilities:** Tree execution viewer, predicate audit trail (`actual` vs. `expected`), HTML/JSON report parity, accurate analytics pass-rate filtering.
- **Excluded Capabilities:** Live step-through debugger / breakpoints (separate future initiative).
- **Dependencies:** **Phase 2**, **Phase 3**, **Phase 6** (for loop iteration rendering). *(Incremental UI improvements can begin right after Phase 2 and expand after Phase 6.)*
- **Backend Changes Required:** Extend `StepExecutionResponse` and HTML/JSON report generators with hierarchy/condition metadata (`parentStepId`, `branchLabel`, `skipReason`, `executionSeq`, `loopIteration`, `conditionResult`).
- **Execution Core Changes Required:** Populate structured tree metadata on `StepExecutionResult`.
- **Worker Changes Required:** Stream enriched `StepExecutionResult` fields via existing progress channel.
- **Frontend / Test Case Editor Changes Required:** Tree view mode + filter toggles (`Hide Not-Taken Branches`, `Expand All Loops`) in `ExecutionResultsModal.tsx`.
- **Data Model / Persistence Changes:** Read new metadata columns (`parent_step_id`, `branch_key`, `skip_reason`, `condition_summary`) added with/alongside Phase 5/6 telemetry migration.
- **Validation & Backward Compatibility Considerations:** Flat `"1.0"` test results render cleanly in flat or single-level view with zero regression.
- **Testing & Verification Strategy:** UI snapshot/Playwright tests on nested `IF` + loop execution reports + HTML/JSON export schema checks.
- **Acceptance Criteria:** Reviewers can inspect any failed or passed conditional run and immediately see which condition evaluated true/false, its actual DOM/variable value, and every executed vs. skipped branch.
- **Documentation Deliverables:** Conditional Execution Reporting & Telemetry Guide.
- **Risks & Open Decisions:** Keep large loop reports (e.g., 100 iterations) paginated/virtualized in `ExecutionResultsModal.tsx`.
- **Estimated Complexity:** **Medium**

---

## 4. Initial Implementation Recommendation (Next Actionable Phase)

### Recommended First Phase
Execute **Phase 1 (Shared Flow Engine, AST Schema `2.0`, & Validation Foundation)** as a tight, non-breaking architectural prerequisite, immediately followed by **Phase 2 (Runtime Condition Evaluator & Basic `IF` / `ELSE IF` / `ELSE` Execution Parity)** — or deliver them as sequential milestones (`Milestone 1A -> 1B`) before opening visual drag-and-drop editing in Phase 3.

If a single starting slice must be chosen first to kick off engineering work immediately: **Start with Phase 1.**

### Why Phase 1 Must Come First
1. **Unblocks Distributed Parity:** Today, `ExecutionService.java` and `RemoteExecutionRunner.java` own *two separate copies* of the step execution loop. Building `IF`/`ELSE` before unifying that loop inside `execution-core`'s `FlowExecutionEngine` would mean writing branching logic twice and breaking `ExecutionCoreParityTest`.
2. **Prevents Data Model Rewrites:** Locking in the structured AST (`TestStep` tree + Schema `"2.0"` dual validation alongside `"1.0"`) and `TestStepTreeWalker` guarantees that object repository packaging (`ExecutionAssignmentPackage.testObjects`), variable scanning (`VariableInterpolator`), and YAML Git persistence do not silently miss nested steps later.
3. **Zero Risk to Production Users:** Phase 1 keeps all `"1.0"` tests running identically while proving out the shared flow orchestrator under full regression coverage.

### Prerequisites Before Starting Phase 1
1. Sign off on the 5 Pre-Phase-1 architectural lock-ins in [Conditional-Execution-Architecture-Assessment.md](./Conditional-Execution-Architecture-Assessment.md) (Structured AST vs. Flat Markers, Tri-State Condition Policy, `FlowExecutionEngine` in `execution-core`, Schema `"1.0"`/`"2.0"` compatibility, and `MAX_NESTING_DEPTH`).
2. Confirm naming & $\le 32$-character budget for initial flow `ActionType` constants so `StepExecutionResultEntity.action` (`length = 32`) remains compatible until Phase 5/6 DDL changes.

### What Must Strictly Be Excluded From Phase 1
- **No** native JS dialog capture (`alert` / `confirm` / `prompt`) or Chrome extension recorder modifications.
- **No** `WHILE` / `FOR_EACH` loops, `TRY` / `CATCH`, or database schema migrations (`step_execution_results` DDL waits for Phase 5).
- **No** compound `AND` / `OR` expression engines, `SET_VARIABLE`, or reusable sub-components.
- **No** major `TestCaseEditor.tsx` visual tree rewrite in Phase 1 (deferred cleanly to Phase 3 once backend + worker execution parity is verified).

### Definition of Done for Phase 1
1. `FlowExecutionEngine` exists in `execution-core`, and both `ExecutionService.runExecutionOnPage` and `RemoteExecutionRunner.executeAssignmentInternal` delegate step traversal to it with zero behavioral regression on all `"1.0"` tests.
2. `TestStepTreeWalker` recursively traverses conditional AST nodes for validation (`TestCaseValidationService`), variable extraction (`VariableInterpolator`), and Grid Worker payload packaging (`mapObjectsToPayload`).
3. `TestCaseValidationService` accepts `"1.0"` and `"2.0"`, enforces `MAX_NESTING_DEPTH`, and validates unique step IDs across nested trees.
4. `ExecutionCoreParityTest` and existing backend/worker/execution-core Maven test suites pass 100%.
