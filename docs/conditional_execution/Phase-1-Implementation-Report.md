# OpenAutomate — Phase 1 Conditional Execution Implementation Report

**Status:** Implemented and Verified (Phase 1 Scope Only)  
**Branch:** `conditional_execution`

---

## 1. Executive Summary

Phase 1 establishes the clean-slate architectural foundation for OpenAutomate's Conditional Execution capability across `execution-core`, `backend`, `worker`, `frontend`, and Flyway database migrations (`V1__init_openautomate_platform.sql`).

Key architectural deliverables completed in Phase 1:

1. **Clean-Slate Consolidated Database Baseline (`V1`)**: Consolidated legacy migrations `V1`–`V18` into `backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql` and removed `V2`–`V18`, centered around invocation identity (`invocation_id` primary key on `step_execution_results`, nullable `action`, monotonic `invocation_revision >= 1`, `uq_invocation_exec_seq`, node/branch/control columns, `executions.failed_invocation_id`, `step_locator_attempts.invocation_id`, and `execution_artifacts.invocation_id`).
2. **Canonical Hierarchical `TestNode` AST (`schemaVersion = "2.0"`)**: Replaced linear `TestStep` / `TestStepDto` / `TestStepPayloadDto` authoring and dispatch contracts with polymorphic Jackson-bound `TestNode` trees (`nodes` replacing `steps`), supporting `ActionNode` execution in Phase 1 while defining canonical AST models (`ConditionalNode`, `VariableNode`, `WaitNode`, `RetryNode`, `TryCatchNode`, `LoopNode`, `LoopControlNode`, `CallComponentNode`) and failing explicitly with `UNSUPPORTED_NODE_TYPE` for unimplemented structural nodes until Phases 2–8.
3. **Unified `FlowExecutionEngine` Shared Core**: Extracted shared sequential orchestration (`FlowExecutionEngine`, `ActionNodeExecutor`, `FlowTelemetrySink`, `ActionStepPreparer`, `ActionStepPostProcessor`, `ExecutionGuard`, `ExecutionVariableStack`, `TestNodeTreeWalker`) in `execution-core` and routed both `ExecutionService` (`backend`) and `RemoteExecutionRunner` (`worker`) through it.
4. **Invocation Lifecycle State Machine & Non-Premature Stream Termination**: Implemented monotonic revision and duplicate-event conflict handling (`409 CONFLICT` on same-revision mismatch or post-terminal transitions, idempotent no-op on duplicate/stale events) in `ExecutionDispatchService`, artifact `invocation_id` resolution in `GridArtifactService`, and `STEP_PROGRESS` vs. `EXECUTION_COMPLETED` separation in `frontend/src/hooks/useExecutionStream.ts`.

---

## 2. Database Schema & Migration Summary

### Consolidated Baseline (`V1__init_openautomate_platform.sql`)
- Removed `V2__phase_05_redis_durable_lockout.sql` through `V18__set_system_deployment_configuration_active.sql` and archived historical reference in `docs/conditional_execution/Legacy-Flyway-V1-V18-History.md`.
- **`step_execution_results`**:
  - Primary key: `invocation_id VARCHAR(64)`.
  - Nullable `action VARCHAR(64)` so control/structural node invocations persist cleanly without fake placeholder actions.
  - Structural/invocation metadata: `authored_node_id`, `parent_invocation_id` (self-FK), `component_id`, `execution_path`, `depth`, `node_type`, `branch_key`, `loop_iteration`, `attempt_number`, `execution_seq`, `invocation_revision` (`>= 1`), `last_event_id`, `skip_reason`, `condition_outcome`, `condition_summary`, `error_code`.
  - Unique constraint `uq_invocation_exec_seq` on `(execution_id, claim_generation, data_iteration_index, execution_seq)` and check constraints `ck_invocation_revision_positive`, `ck_parent_not_self`, `ck_step_execution_results_node_type`, `ck_step_execution_results_status`.
- **`executions`**: added `failed_invocation_id VARCHAR(64)`.
- **`step_locator_attempts` & `execution_artifacts`**: linked via `invocation_id` foreign keys referencing `step_execution_results(invocation_id)`.
- Replaced obsolete historical `V12`–`V16` migration tests with `backend/src/test/java/com/openautomate/db/V1BaselineSchemaValidationTest.java`.

> [!NOTE]
> **AlmaLinux Deployment Reset**: Because `V2`–`V18` were consolidated into `V1__init_openautomate_platform.sql`, deploy the updated baseline against a freshly initialized PostgreSQL container/database as planned (do not run incremental migration over a dev DB seeded by an earlier `V1` checksum or old `V1`–`V18` history). Locally, `openautomate` and `openautomate_p03` were left untouched; note that local `openautomate_p03_test` still holds an earlier V1 checksum (`-186254898`) if reused directly without reinitialization.

---

## 3. Code Changes by Module

### `execution-core`
- **Flow AST (`model/flow/`)**: `TestNode`, `NodeType`, `ActionNode`, `ConditionalNode`, `ConditionalBranch`, `ConditionGroup`, `ConditionClause`, `ConditionType`, `ComparisonOperator`, `LogicalOperator`, `MatchPolicy`, `VariableNode`, `VariableOperation`, `VariableScope`, `WaitNode`, `RetryNode`, `RetryPolicy`, `TryCatchNode`, `LoopNode`, `LoopType`, `LoopControlNode`, `LoopControlType`, `CallComponentNode`, `TestNodeTreeWalker`.
- **Execution Engine (`service/execution/flow/`)**: `FlowExecutionEngine`, `NodeExecutor`, `ActionNodeExecutor`, `NodeExecutionContext`, `FlowExecutionContext`, `FlowExecutionResult`, `FlowExecutionStatus`, `FlowControlSignal`, `FlowTelemetrySink`, `InvocationOutcome`, `ActionStepPreparer`, `ActionStepPostProcessor`, `ExecutionGuard`, `ExecutionVariableStack`, `ConditionEvaluator`, `ComponentResolver`.
- **Updated Contracts**: `StepExecutionStatus` (`QUEUED`, `PENDING`, `STARTED`, `RUNNING`, `PASSED`, `FAILED`, `SKIPPED`, `CANCELLED`, `ERROR`, `lifecycleRank()`, `isTerminal()`, `isNonTerminal()`), `StepExecutionResult`, `DownloadArtifact`, `ConsoleMessageDto`, `ConsoleMessageCollector`, `VariableInterpolator` (`extractVariableNamesFromNodes`), `ExecutionAssignmentPackage` (`TestCasePayloadDto.nodes`), `AssignmentProgressRequestDto`, `AssignmentCompleteRequestDto` (`failedInvocationId`).
- **Tests**: `TestNodeSerializationTest`, `TestNodeTreeWalkerTest`, `FlowExecutionEngineTest`.

### `backend`
- **DTOs & Models**: Updated `TestCase` (`schemaVersion = "2.0"`, `nodes`), `CreateTestCaseRequest`, `UpdateTestCaseRequest`, `TestCaseResponse`, `TestCaseSummaryResponse` (`nodeCount`), `ValidationIssue` (`authoredNodeId`, `nodePath`), `ExecutionResult` (`failedInvocationId`), `ScreenshotArtifact`, `ExecutionResponse`, `StepExecutionResponse`, `ExecutionArtifactResponse`; deleted `dto/TestStepDto.java`.
- **Persistence**: Updated `StepExecutionResultEntity`, `StepLocatorAttemptEntity`, `ExecutionArtifactEntity`, `ExecutionEntity`, `StepExecutionResultJpaRepository`, `StepLocatorAttemptJpaRepository`, `ExecutionJpaRepository`.
- **Services & Controllers**:
  - `TestCaseService`, `TestCaseValidationService` (requires `schemaVersion = "2.0"`, recursively walks nested branches/blocks, reports `UNSUPPORTED_NODE_TYPE` for non-`ActionNode` types), `RecordedTestCaseImportService`, `WebRecorderSessionService`, `DataProviderExecutionOrchestrator`, `SuiteExecutionService`.
  - `ExecutionService` (executes via `FlowExecutionEngine`; emits `STEP_PROGRESS` / `EXECUTION_COMPLETED` via optional `ExecutionPubSubBridge`).
  - `ExecutionDispatchService` (invocation lifecycle/revision state machine with `409 CONFLICT` on same-rev mismatch or post-terminal transition; nullable `action` support).
  - `GridArtifactService` (populates `ExecutionArtifactEntity.invocationId` from `StepExecutionResultJpaRepository` when `stepIndex` is supplied), `PlaywrightStepMetricsService` (`CONTROL_NODE` fallback), `ExecutionReportFilesystemService`, `ExecutionReportExporter`, `ExecutionArtifactQueryController`.

### `worker`
- Refactored `RemoteExecutionRunner.java` to execute `pkg.getTestCase().getNodes()` through `FlowExecutionEngine` using `ActionStepPreparer`, `ActionStepPostProcessor`, `FlowTelemetrySink` (`RUNNING` rev 1 -> terminal rev 2), and `ExecutionGuard`, plus `failedInvocationId` completion propagation.
- Updated `RemoteExecutionRunnerTest`, `Phase06ExecutionStartHandshakeTest`, `RemoteExecutionCancellationHardeningTest`, `RemoteWaitExecutionTest`, and `WorkerCancellationThreadSafetyTest`.

### `frontend`
- **Types & Streaming**: Updated `frontend/src/types/index.ts` and `frontend/src/hooks/useExecutionStream.ts` to separate `STEP_PROGRESS` from terminal `EXECUTION_COMPLETED`, key step state by `invocationId || ${iter}:${seq}`, enforce monotonic revision updates, and enter `isReconnecting` on `ws.onclose`.
- **Components**: Updated `TestCaseEditor.tsx`, `TestCaseListSection.tsx`, `ValidationResultsPanel.tsx`, and `ExecutionResultsModal.tsx` for `schemaVersion = "2.0"` and `nodes`.
- **Tests**: Updated `TestCaseListSection.test.tsx`, `TestCaseEditor.test.tsx`, `TestCaseEditorPhase9.test.tsx`, `TestCaseEditorPhase10.test.tsx`, and added non-premature termination & stale revision tests in `ExecutionStreamRecovery.test.tsx`.

---

## 4. Verification Results

All builds and tests were executed with `JAVA_HOME=/usr/local/Cellar/openjdk/25/libexec/openjdk.jdk/Contents/Home` (Java 21 target release). Backend DB verification ran against an isolated temporary database `openautomate_phase1_test` initialized cleanly from `V1__init_openautomate_platform.sql` and dropped immediately after testing.

| Module | Command / Scope | Result | Notes |
|---|---|---|---|
| `execution-core` | `mvn -pl execution-core test` | **505 run, 0 failed, 0 errors, 0 skipped** | Full module test suite including AST serialization, tree walker, `FlowExecutionEngine`, and Playwright step tests. |
| `worker` | `mvn -pl worker test` | **83 run, 0 failed, 0 errors, 0 skipped** | Full module test suite including `RemoteExecutionRunnerTest` (12/12). |
| `backend` (compile) | `mvn -pl backend test-compile` | **Compiled 214 test files cleanly (0 errors)** | Zero compilation errors across the full backend test suite. |
| `backend` (unit, DB & service suite) | Targeted 19-class run (`openautomate_phase1_test`, Redis/RabbitMQ disabled) | **215 run, 0 failures, 2 errors, 0 skipped** | **213 passed**, including `V1BaselineSchemaValidationTest` (`1/1`), `DevDatabaseMigrationVerificationTest` (`1/1`), Hibernate `ddl-auto=validate`, `GridAtomicFencingAndIdempotencyIntegrationTest` (`14/14`), `ExecutionDispatchServiceTest` (`35/35`), `TestCaseValidationServiceTest` (`23/23`), `TestCaseServiceTest` (`9/9`), `TestCaseAuthoringLifecycleIntegrationTest` (`3/3`), `GitOperationalPersistenceIntegrationTest` (`9/9`), `RecordedTestCaseImportServiceTest` (`30/30`), `WebRecorderSessionServiceTest` (`24/24`). The 2 errors were 30s Awaitility timeouts in `SuiteDataProviderExecutionIntegrationTest` waiting for remote grid worker consumption while RabbitMQ/grid workers are not running locally. |
| `backend` (Playwright live execution) | `PlaywrightBrowserExecutionIntegrationTest,ExecutionServiceTest,ExecutionDispatchServiceTest` | **46 run, 0 failed, 0 errors, 0 skipped** | Verifies live Chromium Playwright execution via `FlowExecutionEngine`. |
| `backend` (remaining infra-dependent suites) | Full Redis/RabbitMQ/multi-worker integration suite | **Compiled cleanly; not executed** | Local Redis/RabbitMQ containers were not running in this workspace. |
| `frontend` (build & Phase 1 suite) | `npx tsc --noEmit && npm run build` + 6 targeted Vitest suites | **Typecheck + build passed (0 errors); 6 files / 41 tests passed** | Verified `ExecutionStreamRecovery.test.tsx`, `TestCaseEditor.test.tsx`, `TestCaseEditorPhase9.test.tsx`, `TestCaseEditorPhase10.test.tsx`, `TestCaseListSection.test.tsx`, `ExecutionPhase10.test.tsx`. |
| `frontend` (unrelated pre-existing failures) | `src/test/Execution.test.tsx`, `WebRecorderSection.test.tsx`, `WebSpySection.test.tsx` | **Pre-existing failures observed** | `Execution.test.tsx` (`1 failed, 13 passed` — `liveElapsedSec` renders `'0s'` where test expects `'In progress...'`); `WebRecorderSection.test.tsx` & `WebSpySection.test.tsx` also failed prior to any Phase 1 edits and were not modified. |

---

## 5. Readiness & Out-of-Scope Boundaries

- **Out of scope in Phase 1 (Preserved Untouched)**: Native JavaScript browser dialog (`alert`, `confirm`, `prompt`) capture in the Web Recorder/extension and runtime execution for structural AST nodes (`CONDITIONAL`, `VARIABLE`, `WAIT`, `RETRY`, `TRY_CATCH`, `LOOP`, `LOOP_CONTROL`, `CALL_COMPONENT`), which remain gated by `UNSUPPORTED_NODE_TYPE` for Phases 2–8.
