# OpenAutomate — Conditional Execution Capability: Architecture Assessment

> **Status:** Planning & Architecture Specification Only (No Code Implemented)  
> **Scope Boundary:** Excludes native JavaScript dialog recording (`window.alert()`, `window.confirm()`, `window.prompt()`) and any Chrome extension recorder dialog hooks.  
> **Target Location:** `docs/conditional_execution/Conditional-Execution-Architecture-Assessment.md`

---

## 1. Executive Summary

OpenAutomate currently executes test cases as strictly linear, top-to-bottom sequences of declarative `TestStep` items. Both the local Control Plane execution loop (`ExecutionService.runExecutionOnPage`) and the distributed Grid Worker loop (`RemoteExecutionRunner.executeAssignmentInternal`) independently iterate a flat `List<TestStep>` with a single `hadFailure` short-circuit flag, delegating individual actions to `execution-core`'s `StepExecutor`.

Introducing **Conditional Execution** (`IF` / `ELSE IF` / `ELSE` / `END IF`, runtime browser-state predicates, optional UI handling, bounded waits/retries, scoped runtime variables, bounded loops, failure recovery, and reusable logic) requires solving three foundational architectural realities upfront so Phase 1 does not trigger repeated breaking rewrites:

1. **Flow Control Must Live in `execution-core` (Shared Execution Parity):** Keeping the step iteration loop duplicated across `ExecutionService` and `RemoteExecutionRunner` would fracture local vs. Distributed Grid execution parity as soon as branching, nesting, retries, or loops are introduced.
2. **Structured Composite AST Nodes vs. Flat Marker Steps:** Using a structured, backward-compatible hierarchical step model (Schema `2.0` supporting recursive conditional/loop branches while remaining compatible with Schema `1.0` flat steps) eliminates fragile index/pairing bugs during step reordering, deletion, object extraction, and variable traversal.
3. **Database Telemetry Identity & Condition-Evaluation Safety:**
   - Existing `AssertionEvaluator` implementations (`ElementStateAssertion`, `ElementVisibilityAssertion`) throw `LocatorResolutionException` on missing (`count == 0`) or ambiguous (`count > 1`) elements; conditional predicates require a tri-safe non-throwing `ConditionEvaluator` that cleanly separates `"condition evaluates to false"` from `"fatal browser/infrastructure error"`.
   - `StepExecutionResultEntity` enforces `@UniqueConstraint(name = "uq_step_results_event_identity", columnNames = {"execution_id", "claim_generation", "data_iteration_index", "step_index"})` and `@Column(name = "action", length = 32)`. Branching alone fits cleanly via unique static or execution indices, whereas **loops and retries** (executing the same step multiple times in one `data_iteration_index`) require schema evolution or monotonic execution sequencing before loop phases ship.

---

## 2. Current Architecture Inspection

### 2.1 Test Case & Step Model Layer
| Component | File | Current Role & Constraints |
|---|---|---|
| `ActionType` | `execution-core/src/main/java/com/openautomate/model/ActionType.java` | Flat enum covering navigation, object interactions, checkboxes/radio/select, file upload, dialogs/tabs/downloads, frames, 13 `WAIT_FOR_*` waits, 17 `VERIFY_*` assertions, 9 advanced element actions, and 4 network/permission actions. Defines `requiresObject()`. |
| `TestStep` | `execution-core/src/main/java/com/openautomate/model/TestStep.java` | Flat step DTO (`id`, `name`, `action`, `objectId`, `parameters`, `sensitiveParameterKeys`, `nonSensitiveParameterKeys`; annotated with `@JsonInclude(JsonInclude.Include.NON_NULL)`). No child/branch container fields today. |
| `TestCase` | `backend/src/main/java/com/openautomate/model/TestCase.java` | Holds `schemaVersion = "1.0"`, `id`, `name`, `description`, `tags`, `List<TestStep> steps`, `DataProviderConfig dataProvider`, `ImportReceipt importReceipt`, `createdAt`, `updatedAt`. |
| `TestStepDto` | `backend/src/main/java/com/openautomate/dto/TestStepDto.java` | Backend API input DTO (`id`, `name`, `@NotNull ActionType action`, `objectId`, `Map<String, Object> parameters`). |
| `TestCaseFilesystemService` | `backend/src/main/java/com/openautomate/service/TestCaseFilesystemService.java` | Atomic YAML persistence under `<projectPath>/tests/<testCaseId>.yaml` via Jackson `YAMLMapper` with `DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES = false`. |
| `TestCaseService` | `backend/src/main/java/com/openautomate/service/TestCaseService.java` | Maps `TestStepDto` to `TestStep` inside `updateTestCase` and persists guarded Git mutations via `gitRepositoryService.executeGuardedMutation(...)` under `"tests/" + testCaseId + ".yaml"`. |
| `TestCaseValidationService` | `backend/src/main/java/com/openautomate/service/TestCaseValidationService.java` | Rejects any `schemaVersion` other than `"1.0"` (`"Unsupported schema version: " + testCase.getSchemaVersion()`), validates unique step IDs, `ActionType`, `requiresObject()`, and action parameters via a single linear `for (int i = 0; i < steps.size(); i++)` loop. |

### 2.2 Execution Orchestration & Worker Dispatch
| Component | File | Current Role & Constraints |
|---|---|---|
| `ExecutionService` | `backend/src/main/java/com/openautomate/service/execution/ExecutionService.java` | Control Plane execution (`runExecutionOnPage`) iterates a flat `List<TestStep>` with a `for` loop, interpolates each step via `variableInterpolator.interpolateStep`, invokes `stepExecutor.executeStep(...)`, and sets `hadFailure = true` on `FAILED`/`ERROR` (marking remaining steps `SKIPPED`). Also implements `mapTestCaseToPayload` and `mapObjectsToPayload`, which inspect only top-level `tc.getSteps()` (`s.getObjectId()`, `parameters.get("triggerObjectId")`, `parameters.get("optionObjectId")`). |
| `ExecutionAssignmentPackage` | `execution-core/src/main/java/com/openautomate/dto/grid/ExecutionAssignmentPackage.java` | Self-contained Grid Worker assignment payload containing `TestCasePayloadDto` (`List<TestStepPayloadDto>` with flat `stepIndex`, `action`, `targetObjectId`, `parameters`), `Map<String, TestObjectPayloadDto> testObjects`, and `Map<String, String> iterationVariables`. |
| `RemoteExecutionRunner` | `worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java` | Independent Grid Worker loop (`executeAssignmentInternal`) iterating flat `stepDtos`. Calls `variableInterpolator.interpolateStep(rawStep, rowVariables, null)`, executes via `stepExecutor.executeStep(...)`, marks subsequent steps `SKIPPED` after `hadFailure = true`, and streams `StepExecutionResult` via `streamStepProgress(...)`. |
| `StepExecutor` | `execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java` | Single-step dispatcher executing one `TestStep` against `BrowserSessionContext`. Catches typed execution exceptions (`WaitExecutionException`, `AssertionCancellationException`, `AssertionFailureException`, `DialogExecutionException`, `DownloadExecutionException`, `AdvancedElementException`, `ResourceSecurityException`, `IllegalArgumentException`, `LocatorResolutionException`) to build `StepExecutionResult`. |
| `BrowserSessionContext` | `execution-core/src/main/java/com/openautomate/service/execution/BrowserSessionContext.java` | Holds `BrowserContext`, `BrowserTabManager`, `BrowserDialogManager`, `BrowserFrameManager`, `DownloadArtifactSink`, `ManagedRouteRegistry`, `ConsoleMessageCollector`, `BrowserVideoManager`, `testCaseDeadlineNano`, and an already-declared `ConcurrentHashMap<String, String> iterationVariables` (currently unpopulated during step execution). |

### 2.3 Reusable Evaluators, Wait Primitives & Variables
| Component | File | Reusable Capabilities & Gaps |
|---|---|---|
| `WaitActionHandler` & `WaitCondition` implementations | `execution-core/src/main/java/com/openautomate/service/execution/wait/WaitActionHandler.java` | Already provides `WaitConditionEvaluator` and 10 condition implementations (`ElementPresenceCondition`, `ElementVisibilityCondition`, `ElementEnablementCondition`, `ElementTextCondition`, `ElementAttributeCondition`, `ElementStabilityCondition`, `JavaScriptFunctionCondition`, `NetworkResponseCondition`, `PageReadinessCondition`, `UrlCondition`). Ideal foundation for wait-integrated conditional checks (`WAIT_UNTIL` + `IF`). |
| `AssertionActionHandler` & `AssertionEvaluator` implementations | `execution-core/src/main/java/com/openautomate/service/execution/assertion/AssertionActionHandler.java`, `ElementVisibilityAssertion.java`, `ElementExistenceAssertion.java`, `ElementStateAssertion.java` | Non-polling, point-in-time browser checks returning `AssertionResult` (pass/fail + expected/actual + diagnostic code). **Gap:** `ElementStateAssertion` (`VERIFY_ELEMENT_ENABLED`, etc.) throws `LocatorResolutionException` (`ASSERTION_TARGET_NOT_FOUND`) when `count == 0`, and `ElementVisibilityAssertion`/`ElementExistenceAssertion` throw `LocatorResolutionException` (`LOCATOR_AMBIGUOUS`) when `count > 1`. Condition evaluation cannot blindly delegate to throwing assertions. |
| `VariableInterpolator` | `execution-core/src/main/java/com/openautomate/service/data/VariableInterpolator.java` | Performs single-pass `${var}` / `{var}` / `${data.var}` string replacement (`VARIABLE_PATTERN`), recursive traversal over nested `Map`/`List` in `parameters`, sensitive key detection (`SENSITIVE_KEY_PATTERN`), and `extractVariableNames(List<TestStep>)`. **Gap:** Only reads static step parameters at top level; does not traverse child branches/conditions or support runtime variable mutation/output capture. |
| `DataProviderExecutionOrchestrator` | `backend/src/main/java/com/openautomate/service/data/DataProviderExecutionOrchestrator.java` | Expands datasets into isolated per-row `Map<String, String>` variables and derives `requiredVars` via `VariableInterpolator.extractVariableNames(steps)`. |

### 2.4 Telemetry, Persistence & Frontend
| Component | File | Current Role & Constraints |
|---|---|---|
| `StepExecutionResult` & `StepExecutionStatus` | `execution-core/src/main/java/com/openautomate/model/execution/StepExecutionResult.java`, `StepExecutionStatus.java` | Carries `stepId`, `stepIndex`, `stepName`, `action`, `status` (`PASSED`, `FAILED`, `SKIPPED`, `CANCELLED`, `ERROR`), locator details, duration, error/diagnostic fields, `frameLevel`, `framePath`, `failureDetails`, `uncertain`, `claimGeneration`, `dataIterationIndex`. |
| `StepExecutionResultEntity` | `backend/src/main/java/com/openautomate/repository/entity/StepExecutionResultEntity.java` | DB entity with `@UniqueConstraint(name = "uq_step_results_event_identity", columnNames = {"execution_id", "claim_generation", "data_iteration_index", "step_index"})`, `action` column `length = 32`, `status` column `length = 32`. |
| `StepExecutionResponse` | `backend/src/main/java/com/openautomate/dto/execution/StepExecutionResponse.java` | Flat REST DTO returned to frontend (`stepId`, `stepIndex`, `stepName`, `action`, `status`, locator metadata, `durationMs`, `errorMessage`, `diagnostic`, `screenshotFilename`, `failureDetails`). |
| Frontend `TestStep` & `TestCaseEditor.tsx` | `frontend/src/types/index.ts`, `frontend/src/components/tests/TestCaseEditor.tsx` | Renders flat `steps.map(...)` cards with index-based reorder (`handleMoveStep`) and removal (`handleRemoveStep`). |
| `ExecutionResultsModal.tsx` | `frontend/src/components/execution/ExecutionResultsModal.tsx` | Renders flat `execution.stepResults.map(...)` sorted by `#stepIndex`. |

---

## 3. Architectural Bottlenecks & Integration Points

1. **Duplicated Flow Control Loops (`ExecutionService` vs. `RemoteExecutionRunner`):**
   - Today, `StepExecutor` executes *only one step*. The outer `for (int i = 0; i < steps.size(); i++)` loop exists independently in `ExecutionService.runExecutionOnPage` and `RemoteExecutionRunner.executeAssignmentInternal`.
   - **Integration Point:** Extract a shared `FlowExecutionEngine` (or `TestCaseFlowCoordinator`) into `execution-core`, invoked identically by both `ExecutionService` and `RemoteExecutionRunner` through callback hooks (`StepProgressSink` / `CancellationProbe` / `ScreenshotHook`).

2. **Flat Step Traversal Blind Spots:**
   - `TestCaseValidationService`, `VariableInterpolator.extractVariableNames`, `ExecutionService.mapTestCaseToPayload`, and `ExecutionService.mapObjectsToPayload` assume every actionable reference lives on top-level `testCase.getSteps()`.
   - **Integration Point:** Introduce a single reusable `TestStepTreeWalker` (shared in `execution-core` and reused by `backend`) that visits all steps, conditions, compound condition operands, `thenSteps` / `elseIfBranches` / `elseSteps`, `try` / `catch` / `finally` blocks, and loop bodies so validation, object collection, variable scanning, and secret masking never miss nested nodes.

3. **Condition Semantics vs. Assertion Failure Semantics:**
   - `IF button is enabled` on a dynamic page where the button has not rendered (`count == 0`) must evaluate to **`false`**, not abort the test with `LOCATOR_NOT_FOUND`.
   - Meanwhile, genuine corrupt configurations (missing Object Repository ID, malformed selector/regex, closed browser context) must still raise an execution error rather than silently taking the `ELSE` branch.
   - **Integration Point:** Add a dedicated `ConditionEvaluator` service in `execution-core` returning a typed `ConditionEvaluationResult` (`matched`, `outcome = TRUE | FALSE | EVALUATION_ERROR`, `actualSummary`, `diagnosticCode`), built over Playwright locator resolution and reusing predicate logic from `WaitCondition` / `AssertionEvaluator` without letting "not found" throw into test failure.

4. **Database Result Identity Under Loops & Retries:**
   - For simple `IF` / `ELSE IF` / `ELSE`, every step inside a test still executes **at most once** per `data_iteration_index`, so static or execution-ordered `step_index` remains unique under `uq_step_results_event_identity`.
   - For **retries** and **loops** (`WHILE`, `FOR_EACH`), the same authoring step executes $N$ times within one `data_iteration_index`. Writing multiple `StepExecutionResultEntity` rows with the same `(execution_id, claim_generation, data_iteration_index, step_index)` violates `uq_step_results_event_identity`.
   - **Integration Point:** Preserve linear compatibility in early phases (`step_index`), then introduce a Flyway DB migration in the Loop/Retry phase adding monotonic `execution_seq` / `loop_iteration` (updating the unique constraint and telemetry DTOs).

5. **`ActionType` Enum & DB Column Length (`length = 32`):**
   - `StepExecutionResultEntity.action` is bounded at `VARCHAR(32)`. Any new `ActionType` enum constants (`IF_BLOCK`, `ELSE_IF`, `SET_VARIABLE`, `TRY_CATCH`, `WHILE_LOOP`, `FOR_EACH_LOOP`, `BREAK`, `CONTINUE`) must remain $\le 32$ characters (or migrate column width via Flyway).

6. **Cross-Iteration Isolation for Data-Driven Tests:**
   - `BrowserSessionContext.iterationVariables` already exists as a per-session `ConcurrentHashMap<String, String>`, unused by step execution loops.
   - **Integration Point:** Wire a clean layered `ExecutionVariableScope` per execution/data row:
     - Layer 1: Immutable Project/Environment defaults
     - Layer 2: Immutable Dataset Row variables (from `DataProviderExecutionOrchestrator`)
     - Layer 3: Mutable Runtime Test Variables scoped strictly to a single `(executionId, claimGeneration, dataIterationIndex)` session.

---

## 4. Major Architectural Decisions Matrix

Each decision below resolves an architectural fork before implementation begins.

### Decision 1: Conditional Block Data Representation (Structured Tree AST vs. Flat Control-Flow Marker Steps)
- **Options Considered:**
  1. *Option A — Flat Control-Flow Marker Steps (`IF`, `ELSE_IF`, `ELSE`, `END_IF` as flat siblings in `List<TestStep>`)*
  2. *Option B — Structured Composite AST Inside `TestStep` (e.g., container `ActionType` / `stepType` owning typed `ConditionGroup` + `branches` / `thenSteps` / `elseSteps` / `bodySteps` nested inside `TestStep`)*
- **Recommended Approach:** **Option B — Structured Composite AST on `TestStep` (Schema `2.0`, backward-compatible with Schema `1.0` flat steps).**
- **Trade-offs:**
  - *Option A (Flat Markers):* Easier initial DTO mapping, **but** deeply fragile everywhere else: reordering steps in `TestCaseEditor.handleMoveStep` can move `END_IF` above `IF`, deleting an `IF` orphans `ELSE`/`END_IF`, UI indentation must be recomputed via stack scans on every edit, and later loops (`WHILE`) + `TRY/CATCH` make flat index jumping error-prone.
  - *Option B (Structured AST):* Guarantees structural validity by construction (impossible to mismatch `IF`/`END_IF`), makes drag/move/delete of an entire `IF` block atomic in the UI, cleanly supports nesting, `ELSE IF` lists, and future `WHILE`/`FOR_EACH`/`TRY_CATCH` nodes. Requires recursive traversal in `TestStepTreeWalker` and `TestCasePayloadDto`.
- **Reason for Recommendation:** Eliminates structural corruption across UI authoring, YAML Git diffs, validation, and Control-Plane-to-Worker dispatch while supporting every future phase cleanly.
- **Must Be Finalized Before Phase 1?** **YES (Critical Lock-in).**

---

### Decision 2: Condition Expression Representation (Typed Declarative Model vs. Free-Text DSL vs. Hybrid Restricted Expressions)
- **Options Considered:**
  1. *Option A — Pure Text DSL (e.g., `"el('btnSubmit').isVisible && ${count} > 0"`)*
  2. *Option B — Strictly Typed Declarative Predicate Tree (`ConditionGroup` with `ALL`/`ANY` combinators + typed `ConditionClause` referencing `ConditionType`, `objectId`, `operator`, `expectedValue`, `timeoutMs`)*
  3. *Option C — Hybrid: Typed Declarative Predicate Tree (Phase 1–2) + Safe Bounded Value Expression Functions in Variables Phase (`${len(var)}`, arithmetic/regex comparisons, zero arbitrary eval)*
- **Recommended Approach:** **Option C (Typed Predicate Tree as the primary AST in Phases 1–4, augmented safely with typed operators & restricted value expressions — never raw JS/SpEL arbitrary code execution).**
- **Trade-offs:**
  - *Option A:* Hard for non-programmer UI authors, fragile under Object Repository renames (`objectId` references get broken inside strings), and injection-prone if evaluated as scripts.
  - *Option C:* Keeps `objectId` strongly typed so Object Repository dependency tracking (`mapObjectsToPayload`, rename/delete guards) works automatically, drives structured no-code dropdowns in `TestCaseEditor.tsx`, cleanly compiles `AND`/`OR`/`NOT` groups in Phase 4, and prevents unsafe arbitrary `eval()`.
- **Reason for Recommendation:** Aligns directly with OpenAutomate's Object Repository model and visual Test Case Editor without locking out compound boolean logic or variable comparisons later.
- **Must Be Finalized Before Phase 1?** **YES.**

---

### Decision 3: Where Flow Control Executes (Control Plane vs. Shared `execution-core` Engine)
- **Options Considered:**
  1. *Option A — Control Plane evaluates conditions over RPC/Worker callbacks; Worker remains a dumb single-step runner.*
  2. *Option B — Both `ExecutionService` and `RemoteExecutionRunner` maintain separate branching loops.*
  3. *Option C — Unified `FlowExecutionEngine` inside `execution-core` used by both Control Plane local execution and Grid Worker execution.*
- **Recommended Approach:** **Option C — Unified `FlowExecutionEngine` in `execution-core`.**
- **Trade-offs:**
  - *Option A:* Unacceptable network latency on every `IF`/`WHILE` tick and breaks autonomous offline/resilient Grid Worker runs (`ExecutionAssignmentPackage`).
  - *Option B:* Guaranteed drift between local runs and Grid runs.
  - *Option C:* Zero network round-trips for condition evaluation, 100% behavioral parity across Chromium/Firefox/WebKit and local/grid modes, testable offline via `execution-core` unit/integration tests.
- **Reason for Recommendation:** OpenAutomate's architecture intentionally packages the full test payload into `ExecutionAssignmentPackage` for autonomous worker execution; `execution-core` is already the single source of truth for `StepExecutor`, `WaitActionHandler`, and `AssertionActionHandler`.
- **Must Be Finalized Before Phase 1?** **YES.**

---

### Decision 4: Missing Element / Ambiguous Locator Policy During Condition Checks
- **Options Considered:**
  1. *Option A — Reuse `AssertionActionHandler` directly (throws `LocatorResolutionException` on `count == 0` in `ElementStateAssertion` and `count > 1` in `ElementVisibilityAssertion`).*
  2. *Option B — Silently swallow ALL exceptions as `false`.*
  3. *Option C — Explicit Tri-State Evaluation Policy: missing target (`count == 0`) means `ELEMENT_EXISTS = false`, `ELEMENT_VISIBLE = false`, `ELEMENT_ENABLED = false` (or `ELEMENT_NOT_EXISTS = true`), whereas missing Object Repository definition, invalid regex/parameter, `PAGE_CLOSED`, or multiple ambiguous matches (`count > 1` unless configured `first`/`any` match mode) surface `EVALUATION_ERROR`.*
- **Recommended Approach:** **Option C — Tri-State Policy (`TRUE` / `FALSE` / `EVALUATION_ERROR`).**
- **Trade-offs:**
  - *Option A:* Breaks core optional-element use cases like `IF optionalButton is enabled` because absent elements throw errors.
  - *Option B:* Dangerous silent bug masking — a typo in an object ID or closed browser tab would silently enter the `ELSE` branch instead of failing the test.
  - *Option C:* Clean separation between expected DOM absence (`false`) and broken test/runtime infrastructure (`ERROR`), plus an explicit `matchPolicy` option (`STRICT_SINGLE` vs. `ANY_MATCH`) for dynamic lists/banners.
- **Reason for Recommendation:** Prevents silent false positives/negatives in enterprise CI runs while making optional UI checks intuitive.
- **Must Be Finalized Before Phase 1?** **YES.**

---

### Decision 5: Point-in-Time Condition Evaluation vs. Built-In Bounded Wait Window
- **Options Considered:**
  1. *Option A — Always zero-wait snapshot (`timeoutMs = 0`).*
  2. *Option B — Always wait 30s default before entering `ELSE`.*
  3. *Option C — Default `timeoutMs = 0` (fast point-in-time evaluation using attached/visible checks without stalling negative checks) with an explicit optional `waitTimeoutMs` per condition (capped by platform ceiling) and dedicated `WAIT_UNTIL` integration in Phase 5.*
- **Recommended Approach:** **Option C — Default `0ms` point-in-time + optional bounded `waitTimeoutMs`.**
- **Trade-offs:** Waiting 30 seconds on an optional cookie banner that appears only 5% of the time slows every passing test by 30 seconds (`Option B`). Conversely, dynamic SPAs often need a short 1–3s grace window after click/navigation (`Option C`). Supporting `waitTimeoutMs` (default `0`, optional e.g. `0–10000ms` bounded by `testCaseDeadlineNano`) handles both cleanly.
- **Reason for Recommendation:** Keeps fast tests fast while cleanly accommodating asynchronous SPA transitions.
- **Must Be Finalized Before Phase 1?** **YES (data model field `timeoutMs` on `ConditionClause` reserved from Phase 1).**

---

### Decision 6: Handling Skipped Branches in Execution Results & Pass/Fail Aggregation
- **Options Considered:**
  1. *Option A — Omit non-taken branch steps entirely from telemetry.*
  2. *Option B — Emit explicit branch decision metadata AND mark unexecuted steps in non-taken branches with a clear non-failure status (`SKIPPED` + reason/branch marker `NOT_TAKEN_BRANCH`) without tripping `hadFailure = true`.*
- **Recommended Approach:** **Option B (Emit conditional evaluation record + explicit `SKIPPED` or `NOT_SELECTED` branch telemetry with structured parent block metadata), paired with Phase 8 tree visualization.**
- **Trade-offs:** Omitting non-taken branches confuses users comparing the 10-step editor against a 6-step execution report. Marking them `SKIPPED` with `skipReason = BRANCH_NOT_TAKEN` (distinct from `PRIOR_STEP_FAILED`) keeps execution audit trails transparent while keeping `StepExecutionStatus.PASSED/SKIPPED` compatible with existing `StepExecutionResultEntity` constraints.
- **Reason for Recommendation:** Zero breaking change to `StepExecutionStatus` in `StepExecutionResultEntity` (`length = 32`), full auditability of which branch won and why.
- **Must Be Finalized Before Phase 1?** **YES.**

---

### Decision 7: Nesting Depth & Control-Flow Complexity Guardrails
- **Recommended Approach:** Support arbitrary recursive AST in schema up to a validated **maximum nesting depth (e.g., 5 levels)**, enforced in `TestCaseValidationService` and `FlowExecutionEngine` (plus Phase 6 `maxIterations` circuit breaker and `testCaseDeadlineNano` check on every node entry).
- **Trade-offs:** Unbounded nesting leads to unreadable tests, stack overflow risks, and deeply nested UI rendering issues; a configurable server-validated depth limit (`MAX_NESTING_DEPTH = 5`) protects readability and worker memory.
- **Must Be Finalized Before Phase 1?** **YES (define constant & validation rule in Phase 1).**

---

### Decision 8: Schema Versioning & Backward Compatibility (`1.0` -> `2.0`)
- **Recommended Approach:** Upgrade `TestCase` and `TestCaseValidationService` to accept **both `"1.0"` and `"2.0"`**:
  - `"1.0"` test cases remain 100% valid untouched (flat `List<TestStep>`).
  - `"2.0"` enables control-flow `ActionType` containers (`IF_BLOCK`, later loops/try-catch), condition clauses, and metadata; saving a test containing conditional blocks writes `schemaVersion = "2.0"` (while flat tests can stay `"1.0"` or seamlessly upgrade).
  - `TestCaseFilesystemService` (`YAMLMapper` with `FAIL_ON_UNKNOWN_PROPERTIES = false`) reads both transparently.
- **Reason for Recommendation:** Zero migration downtime for existing repositories and full Git rollback safety.
- **Must Be Finalized Before Phase 1?** **YES.**

---

### Decision 9: Object Repository Dependency Extraction & Worker Packaging
- **Recommended Approach:** Update `ExecutionService.mapObjectsToPayload` and `VariableInterpolator.extractVariableNames` to use `TestStepTreeWalker` recursively across all branches, condition clauses, and parameter maps before dispatching `ExecutionAssignmentPackage` to Grid Workers.
- **Reason for Recommendation:** If an `ELSE` branch references `txt_dashboard_welcome`, the Grid Worker cannot fetch it mid-run from PostgreSQL; it must be bundled in `ExecutionAssignmentPackage.testObjects` upfront.
- **Must Be Finalized Before Phase 1?** **YES.**

---

### Decision 10: Variable Scope Lifecycle & Data-Provider Isolation
- **Recommended Approach:** Promote `BrowserSessionContext.iterationVariables` into a structured `ExecutionVariableContext` instantiated cleanly per `dataIterationIndex`. Prevent runtime `SET_VARIABLE` mutations from bleeding back into `DataProviderExecutionOrchestrator` rows or sibling workers; apply `VariableInterpolator.isSensitiveKey` masking to condition/variable diagnostics.
- **Must Be Finalized Before Phase 1?** **Phase 4 Prerequisite** (interface/hook reserved in Phase 1 `FlowExecutionEngine`, full implementation in Phase 4).

---

### Decision 11: Telemetry Model Evolution for Loops & Retries (`uq_step_results_event_identity`)
- **Recommended Approach:** Keep Phase 1–3 branching compatible with `uq_step_results_event_identity(execution_id, claim_generation, data_iteration_index, step_index)` using deterministic per-test flat execution ordering or static step slot emission. Defer the PostgreSQL Flyway schema migration (adding `execution_seq` / `loop_iteration` + `parent_step_id` / `step_path`) specifically to the **Retry & Loop Phases (Phases 5–6)**.
- **Reason for Recommendation:** Avoids blocking Phase 1–2 delivery on database migrations while designing the `StepExecutionResult` payload extension cleanly ahead of time.
- **Must Be Finalized Before Phase 1?** **Design reserved in Phase 1; DB migration executed in Phase 5/6.**

---

### Decision 12: Reusable Conditional Logic Boundary
- **Recommended Approach:** Keep reusable sub-flows / parameterized components as a **dedicated later phase (Phase 7)** rather than overloading Phase 1–3 `TestCase` conditional ASTs.
- **Reason for Recommendation:** Reusable components introduce cross-file Git reference resolution, circular dependency detection, and parameter binding contracts that are orthogonal to single-test conditional execution.

---

## 5. Summary of Pre-Phase-1 Architectural Lock-Ins

Before writing Phase 1 production code, lock in:
1. Structured composite AST fields on `TestStep` / `TestCasePayloadDto` + Schema `"1.0"` & `"2.0"` dual acceptance.
2. Typed `ConditionGroup` / `ConditionClause` model (with reserved `timeoutMs`, `negated`, `matchPolicy`).
3. Extraction of shared `FlowExecutionEngine` & `TestStepTreeWalker` into `execution-core`.
4. Tri-state `ConditionEvaluationResult` (`TRUE` / `FALSE` / `EVALUATION_ERROR`) contract for Playwright predicates.
5. Recursive collection of `testObjects` and `variables` into `ExecutionAssignmentPackage`.
