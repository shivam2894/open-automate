# OpenAutomate — Conditional Execution Capability: Architecture Assessment (Clean-Slate Correction)

> **Status:** Clean-Slate Architecture Assessment Only (No Code Implemented, No Database Reset Executed)  
> **Scope Boundary:** Excludes native JavaScript dialog recording (`window.alert()`, `window.confirm()`, `window.prompt()`) and Chrome extension recorder instrumentation.  
> **Companion Documents:**  
> - [Conditional-Execution-Greenfield-Design-Decisions.md](./Conditional-Execution-Greenfield-Design-Decisions.md)  
> - [Conditional-Execution-Roadmap.md](./Conditional-Execution-Roadmap.md)  
> - [Legacy-Flyway-V1-V18-History.md](./Legacy-Flyway-V1-V18-History.md)

---

## 1. Executive Summary

OpenAutomate is deployed for active development on a single AlmaLinux VM environment where all existing database records and dev test cases are disposable and will be initialized cleanly from a fresh PostgreSQL instance and one consolidated Flyway `V1` baseline.

Treating **Conditional Execution as a native first-class subsystem** removes all legacy linear-step bottlenecks upfront:
1. **Canonical Hierarchical `TestNode` Model:** Replace flat `TestCase.steps: List<TestStep>` and Schema `"1.0"` checks with one polymorphic `TestNode` AST across backend, `execution-core`, worker payloads, and frontend authoring.
2. **Shared Hierarchical `FlowExecutionEngine` (`execution-core`):** Eliminate the duplicated `for` loops in `ExecutionService.runExecutionOnPage` and `RemoteExecutionRunner.executeAssignmentInternal`; unify Control Plane and Grid Worker execution over `FlowExecutionContext`, `ExecutionVariableStack`, `FlowControlSignal`, and `FlowTelemetrySink`.
3. **Invocation-Centric Database & Telemetry Model (Consolidated `V1`):** Replace `step_index` uniqueness (`uq_step_results_event_identity`) and `VARCHAR(32)` action column limits directly in a single consolidated `backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql` (removing `V2`–`V18` from the active Flyway classpath in Phase 1). Key rows by `invocation_id`, `authored_node_id`, `parent_invocation_id` (`ON DELETE SET NULL`), `execution_path`, and `execution_seq`, paired with `last_event_id` and monotonic `invocation_revision` for lifecycle progress (`QUEUED`/`PENDING` -> `RUNNING`/`STARTED` -> terminal) and duplicate/stale/conflicting delivery handling, plus bounded branch-level `BRANCH_NOT_TAKEN` skip markers for non-selected conditional branches.
4. **End-to-End Frontend & Observability Reconciliation:** Deliver functional Phase 1 sequential `ActionNode` authoring/execution/invocation-result UX immediately (no deferred blank UI), followed by rich nested authoring (Phase 3), runtime features (Phases 4–8), and Grafana/Prometheus observability reconciliation (**Phase 9**).

---

## 2. Repository Evidence Inspection

### 2.1 Backend Test Model, Validation & Serialization
- `backend/src/main/java/com/openautomate/model/TestCase.java`: Defines `schemaVersion = "1.0"` and flat `List<TestStep> steps`.
- `execution-core/src/main/java/com/openautomate/model/TestStep.java`: Flat action carrier (`id`, `name`, `ActionType action`, `objectId`, `Map<String, Object> parameters`, `sensitiveParameterKeys`, `nonSensitiveParameterKeys`).
- `backend/src/main/java/com/openautomate/service/TestCaseValidationService.java`: Rejects any `schemaVersion` other than `"1.0"` and traverses `testCase.getSteps()` linearly.
- `backend/src/main/java/com/openautomate/service/TestCaseService.java`: `createTestCase`, `updateTestCase`, `duplicateTestCase`, `validateDraft`, and `mapDtoStepsToModel` construct and copy only flat `List<TestStep>`.
- `backend/src/main/java/com/openautomate/service/recorder/RecordedTestCaseImportService.java`: Emits flat `TestStep` items when importing Web Recorder steps.
- `backend/src/main/java/com/openautomate/service/TestCaseFilesystemService.java`: Persists YAML files under `<projectPath>/tests/<testCaseId>.yaml` via Jackson `YAMLMapper`.

### 2.2 Duplicated Execution Loops & Grid Payload Packaging
- `backend/src/main/java/com/openautomate/service/execution/ExecutionService.java`:
  - `runExecutionOnPage` (lines 2006–2140) iterates flat `List<TestStep>` with `for (int i = 0; i < steps.size(); i++)`, interpolates variables upfront via `variableInterpolator.interpolateStep`, checks worker fencing / cooperative cancellation, runs `stepExecutor.executeStep`, sets `hadFailure = true`, and marks remaining steps `SKIPPED`.
  - `mapTestCaseToPayload` & `mapObjectsToPayload` (lines 2247–2301) scan only top-level `tc.getSteps()`.
- `execution-core/src/main/java/com/openautomate/dto/grid/ExecutionAssignmentPackage.java`: Bundles `TestCasePayloadDto` (`List<TestStepPayloadDto> steps` with flat `stepIndex`, `action`, `targetUrl`, `targetObjectId`, `inputText`, `parameters`), `Map<String, TestObjectPayloadDto> testObjects`, and `Map<String, String> iterationVariables`.
- `worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java`: `executeAssignmentInternal` (lines 533–786) duplicates the flat `for` loop over `stepDtos`, performs fencing/cancellation checks, runs `variableInterpolator.interpolateStep`, invokes `stepExecutor.executeStep`, and streams `StepExecutionResult` via `streamStepProgress`.
- `execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java`: Single leaf-step dispatcher; contains zero control-flow constructs.

### 2.3 Evaluators, Waits & Variable Interpolation
- `execution-core/src/main/java/com/openautomate/service/execution/BrowserSessionContext.java`: Holds Playwright `BrowserContext`, tab/dialog/frame/download/route/console/video managers, `testCaseDeadlineNano`, and an unused `ConcurrentHashMap<String, String> iterationVariables`.
- `execution-core/src/main/java/com/openautomate/service/execution/wait/WaitActionHandler.java`: Provides `WaitConditionEvaluator` and 10 modular `WaitCondition` predicates (`ElementPresenceCondition`, `ElementVisibilityCondition`, `ElementEnablementCondition`, `ElementTextCondition`, `ElementAttributeCondition`, `ElementStabilityCondition`, `JavaScriptFunctionCondition`, `NetworkResponseCondition`, `PageReadinessCondition`, `UrlCondition`).
- `execution-core/src/main/java/com/openautomate/service/execution/assertion/`: `ElementStateAssertion` throws `LocatorResolutionException` (`ASSERTION_TARGET_NOT_FOUND`) on `count == 0`, and `ElementVisibilityAssertion`/`ElementExistenceAssertion` throw `LocatorResolutionException` (`LOCATOR_AMBIGUOUS`) on `count > 1`. Condition checks require non-throwing tri-state predicate semantics (`TRUE` / `FALSE` / `EVALUATION_ERROR`).
- `execution-core/src/main/java/com/openautomate/service/data/VariableInterpolator.java`: Supports `${var}`, `{var}`, `${data.var}`, nested Map/List parameter replacement, and `SENSITIVE_KEY_PATTERN` secret masking; lacks runtime variable scope mutation and hierarchical `TestNode` traversal.
- `backend/src/main/java/com/openautomate/service/data/DataProviderExecutionOrchestrator.java`: Expands dataset iterations cleanly and collects required variables from flat steps.

### 2.4 Database Schema (`V1`–`V18`), Telemetry Ingestion & Reporting
- `backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql` + `V2`–`V18` + `backend/src/main/resources/application.properties` (`spring.jpa.hibernate.ddl-auto=validate`, `spring.flyway.locations=classpath:db/migration`):
  - `step_execution_results` currently enforces `CONSTRAINT uq_step_results_event_identity UNIQUE (execution_id, claim_generation, data_iteration_index, step_index)`, `step_index INT NOT NULL`, and `action VARCHAR(32) NOT NULL`.
  - `step_locator_attempts` references `step_execution_results(id) ON DELETE CASCADE` (with V13 `frame_level` & `frame_path`).
  - `execution_artifacts` links screenshots via nullable `step_index INT` and `uq_artifacts_idempotency (execution_id, claim_generation, idempotency_key)`.
  - `backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java`: `recordStepProgress` (lines 674–717) deduplicates incoming worker telemetry by `(executionId, claimGeneration, iterationIndex, stepIndex)` via `StepExecutionResultJpaRepository.findByExecutionAndStep`, throwing HTTP `409 CONFLICT` on status/action mismatch. `completeAssignment` (lines 877–901) likewise deduplicates on `StepExecutionResultEntity::getStepIndex`.
  - `ExecutionResponse.java`, `StepExecutionResponse.java`, `ExecutionStepSyncResponseDto.java`, `ExecutionReportExporter.java`: Transport and export flat `List<StepExecutionResponse>` ordered strictly by `stepIndex`.

### 2.5 Thorough Frontend Audit (`frontend/src/`)
Direct inspection identifies flat-step and `stepIndex` assumptions across every authoring and reporting surface:
1. **TypeScript Contracts (`frontend/src/types/index.ts`):**
   - `TestStep` (line 228), `TestCase.steps` (line 242), `CreateTestCasePayload.steps` (line 266), `UpdateTestCasePayload.steps` (line 276) represent only flat step arrays.
   - `ValidationIssue` (line 284) has only `stepId`, `stepIndex`, `field`, lacking `authoredNodeId` / `nodePath`.
   - `StepExecutionResult` (line 329), `ScreenshotArtifact.stepIndex` (line 353), `ExecutionArtifactResponse.stepIndex` (line 400), `ConsoleMessageDto.stepIndex` (line 388), `ExecutionResult.failedStepIndex` (line 448), and `ExecutionStepSyncResponse` (line 509) assume scalar `stepIndex`.
2. **Test Case Authoring (`TestCaseEditor.tsx`, `ValidationResultsPanel.tsx`, `TestCaseListSection.tsx`, `WebRecorderSection.tsx`):**
   - `TestCaseEditor.tsx` holds `steps: TestStep[]` (line 163), `normalizeStepsForPayload` (line 564), variable scanning `steps.forEach(...)` (line 295), Data Provider `${var}` guidance, flat `steps.map(...)` (line 1292), index-based `handleMoveStep`/`handleRemoveStep`, and `validationResult.issues.filter(i => i.stepIndex === idx + 1)` (line 1297).
   - `ValidationResultsPanel.tsx` routes click-to-focus via `issue.stepIndex`.
   - `TestCaseListSection.tsx` displays `tc.stepCount`.
   - `WebRecorderSection.tsx` maps recorded events to `ImportRecordedTestStep[]` -> must emit canonical `ActionNode`s cleanly (without touching native JS dialogs).
3. **Live Streaming & Results UI (`hooks/useExecutionStream.ts`, `ExecutionResultsModal.tsx`):**
   - `useExecutionStream.ts` (lines 62–81) deduplicates live streamed steps in `mergeStepsIntoExecution` using `new Map<number, StepExecutionResult>()` keyed by `s.stepIndex`, sorting by `stepIndex` and tracking `lastProcessedSeqRef` using `Math.max(...stepIndex)`. Any repeated invocation (retry or loop) or dynamic branch would collide or misorder! Must key by `invocationId` and sort/checkpoint by `executionSeq`.
   - `ExecutionResultsModal.tsx` keys rendered rows by `step.stepId || idx`, renders `#${step.stepIndex}`, and filters console errors (`consoleLogs.filter(l => l.stepIndex === step.stepIndex)`) and screenshots by `stepIndex`.
4. **Frontend Test Suite (`frontend/src/test/`):**
   - `Execution.test.tsx`, `ExecutionPhase10.test.tsx`, `ExecutionStreamRecovery.test.tsx`, `Phase11E2EWorkflow.test.tsx`, `TestCaseEditor.test.tsx`, `TestCaseEditorPhase9.test.tsx`, `TestCaseListSection.test.tsx`, `TraceViewer.test.tsx` all build mock fixtures using `steps` and `stepIndex`.

### 2.6 Observability, Metrics & Grafana Dashboards (`docker/observability/` & `deployment/observability/`)
Inspection reveals Grafana reads telemetry **via Prometheus/Loki/Tempo (not direct PostgreSQL SQL)** configured in `datasources.yml`:
- **Metric Producer (`backend/src/main/java/com/openautomate/service/telemetry/PlaywrightStepMetricsService.java`):**
  - `@PostConstruct` calls `stepResultRepository.findAll()`, reads `entity.getAction().name()`, pre-registers counters/timers for `ActionType` × (`PASSED`, `FAILED`, `ERROR`), and exposes:
    - `openautomate_step_duration_seconds` (`action`, `status`)
    - `openautomate_step_executions_total` (`action`, `status`)
    - `openautomate_locator_strategy_attempts_total` (`strategy`, `outcome`)
  - **Incompatibilities with Clean-Slate Model:** Container nodes (`CONDITIONAL`, `LOOP`, `TRY_CATCH`, `RETRY`, `COMPONENT`) can have `action == null` (would throw/default wrongly to `"CLICK"`), `SKIPPED` (`BRANCH_NOT_TAKEN` vs `PRIOR_FAILURE`), condition evaluations (`EVALUATION_ERROR`), loop iterations, and retries are invisible or distort pass-rate ratios.
- **Dashboards Referencing Step Telemetry (present in both `docker/observability/grafana/dashboards/` and `deployment/observability/grafana/dashboards/`):**
  - `07-playwright-automation-steps.json` (10+ PromQL panels on `openautomate_step_duration_seconds_*` & `openautomate_locator_strategy_attempts_total`)
  - `13-suite-reliability-analytics.json` (PromQL panels on `openautomate_step_executions_total` & duration histograms; contains hardcoded fallback `vector(345)` / `vector(6)`)
  - `01-platform-executive-slo.json` (SLO step status rate & error-ratio panels using `openautomate_step_executions_total`)
  - Note: `docker/observability/` and `deployment/observability/` both store dashboards/configs (`12-tempo-traces.json` already diverges between them), requiring synchronized updates in Phase 9.

---

## 3. Component Classification Matrix (Clean-Slate Governance)

| Component | Classification | Repository Evidence & Action |
|---|---|---|
| IAM, RBAC, DevAdmin & Security Audit (`users`, `ProjectSecurityService`, `SecurityAuditService`) | **Reuse Unchanged** | Orthogonal to test execution; security invariants from `V1`, `V2`, `V8`–`V11` remain untouched in consolidated `V1`. |
| Grid Worker Registry, Fencing, Leases & Quotas (`execution_workers`, `execution_worker_assignments`, `execution_dispatch_queue`, `concurrency_reservations`) | **Reuse Unchanged** | Claim-generation fencing and reservation logic remain authoritative at assignment level. |
| Git Storage & Revision Pinning (`GitRepositoryService`, `GitRevisionDefinitionResolver`) | **Reuse Unchanged** | Commit-pinned test/object YAML persistence works directly with canonical `TestNode` YAML. |
| Object Repository & Frame-Aware Locators (`ObjectRepositoryService`, `TestObject`, `PlaywrightLocatorResolver`, `BrowserFrameManager`) | **Reuse Unchanged** | Schema `"2.0"` `TestObject` frame ancestry resolves locators for both `ActionNode` and `ConditionEvaluator`. |
| `BrowserSessionContext` & Sub-Managers (Tab/Dialog/Download/Route/Console/Video) | **Reuse with Clean Interface Extension** | Retain Playwright session resource lifecycle; upgrade `iterationVariables` slot into caller-controlled `ExecutionVariableStack` + correlate console/artifacts by `invocationId`/`executionSeq`. |
| `StepExecutor` & Playwright Action/Wait/Assertion Handlers | **Reuse with Clean Interface Redesign** | Retain all atomic browser actions and `WaitCondition` predicates; accept dynamic `ExecutionVariableStack` lookup + `ConditionEvaluator` facade without throwing on missing optional DOM elements. |
| `DataProviderExecutionOrchestrator` & `VariableInterpolator` | **Reuse with Clean Interface Redesign** | Retain dataset snapshots & `${var}` + `SENSITIVE_KEY_PATTERN` masking; drive variable discovery through `TestNodeTreeWalker` and perform late per-node interpolation instead of static test-start interpolation. |
| `ExecutionService` & `RemoteExecutionRunner` | **Reuse Lifecycle / Replace Execution Loops** | Keep browser launch, fencing checks, heartbeats, cancellation polling, and artifact upload; **delete both `for` loops** and invoke `execution-core`'s `FlowExecutionEngine`. |
| `TestCase`, `TestStep`, `TestStepDto`, `TestCasePayloadDto`, `TestStepPayloadDto`, `TestCaseValidationService` | **Replace** | Replace flat `steps` model and `"1.0"` lock with single canonical `TestNode` hierarchy and recursive validator (`TestCase` YAML, REST DTOs, and `ExecutionAssignmentPackage`). |
| Telemetry Schema, `StepExecutionResultEntity`, `ExecutionArtifactEntity` step links, `ExecutionDispatchService` step progress, `ExecutionResponse` / `StepExecutionResponse` / `ExecutionReportExporter` | **Replace** | Replace `V1` with consolidated `V1__init_openautomate_platform.sql` and remove `V2`–`V18` from active Flyway directory in Phase 1; drop `step_index` uniqueness and `action VARCHAR(32)` in favor of `invocation_id`, `authored_node_id`, `parent_invocation_id` (`ON DELETE SET NULL`), `execution_path`, `execution_seq`, and `invocation_revision` + `last_event_id` lifecycle idempotency (`QUEUED -> RUNNING -> PASSED`, bounded branch-level `BRANCH_NOT_TAKEN` skip markers). |
| `TestCaseEditor.tsx`, `ExecutionResultsModal.tsx`, `useExecutionStream.ts`, `ValidationResultsPanel.tsx`, `WebRecorderSection.tsx` | **Replace Step Containers / Update Contracts** | Upgrade Phase 1 immediately to canonical `nodes`, `invocationId`, `invocationRevision`, and `executionSeq` (deduplicating live stream updates safely across lifecycle transitions); expand into full nested tree authoring & branch-level skipped subtree reconstruction from `TestCase.nodes` in Phase 3. |
| `PlaywrightStepMetricsService` & Grafana Dashboards (`01`, `07`, `13`) | **Redesign & Reconcile (Phase 9)** | Update metrics dimensions (`node_type`, `action`, `status`, `skip_reason`), startup scan safety for nullable `action` and branch-level `BRANCH_NOT_TAKEN` markers, and Grafana panels cleanly in Phase 9. |
| Dual Schema `"1.0"`/`"2.0"` Adapters, Active `V2`–`V18` Patch Chain, Old Step-Index Migration Tests | **Remove as Obsolete** | Disposable dev environment on AlmaLinux VM resets manually to consolidated `V1` only (`V2`–`V18` removed from active Flyway classpath; history preserved in Git and `Legacy-Flyway-V1-V18-History.md`). |
