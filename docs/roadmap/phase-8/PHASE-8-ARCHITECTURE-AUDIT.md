# OpenAutomate — Phase 8 Stage A: Data Provider Architecture & Source Audit

**Milestone:** Phase 8 — Data Provider Full Integration Testing  
**Stage:** A — Architecture Audit, Contract Definition & Implementation Planning  
**Status:** CANONICAL AUDIT (RECONCILED)  
**Scope:** Read-only architecture inspection across `execution-core`, `backend`, `worker`, `frontend`, database schemas, and distributed messaging.

---

## 1. Executive Summary

Phase 8 establishes a complete, deterministic, secure, and distributed Data Provider execution lifecycle across OpenAutomate. This audit provides an exhaustive source-level evaluation of the platform's existing dataset ingestion, parameter mapping, variable interpolation, per-iteration execution context creation, distributed worker grid dispatch, assertion evaluation, failure handling, persistence, and observability.

OpenAutomate currently possesses robust individual building blocks for data-driven testing:
1. A centralized dataset repository and format registry supporting CSV, TSV, JSON, XLSX, XLS, XML, and YAML (`ProjectDatasetService`, `DatasetFormatRegistry`).
2. A single-pass token interpolator with regex security masking (`VariableInterpolator` in `execution-core`).
3. An iteration-aware suite orchestrator (`SuiteExecutionService`) that maps datasets, captures execution snapshots (`dataset_execution_snapshots`), and expands test cases into ordered per-iteration tasks.
4. A distributed worker grid (`RemoteExecutionRunner` in `worker`) that polls for assignments via HTTP `FOR UPDATE SKIP LOCKED`, executes assigned iterations with isolated Playwright browser contexts, streams progress telemetry, and uploads iteration-scoped artifacts (`step_execution_results`, `execution_artifacts`).
5. A deeply immutable step context and assertion engine (`ResolvedStepContext`, `AssertionActionHandler`, `AssertionSensitivityClassifier`) delivered in Phase 7.

However, the audit identified **four major architectural gaps** that must be resolved in Phase 8 Stage B:
- **Gap 1: Direct Test Case Execution Disparity**: While `SuiteExecutionService` can expand datasets into multiple iterations, `ExecutionService.startExecution()` does not possess standalone iteration expansion logic. Triggering execution of a data-driven test case directly (outside a suite) runs only iteration 1 or fails to interpolate.
- **Gap 2: Authoring UI Asymmetry**: Data Provider configuration (`DataProviderConfig`, mapping profiles, and overrides) is fully implemented in `TestSuiteEditorModal.tsx`, but completely missing from `TestCaseEditor.tsx`, despite the underlying domain model (`TestCase.java`) supporting `dataProvider`.
- **Gap 3: Snapshot Lifecycle Contract Uniformity**: Dataset snapshots are captured per suite execution (`uq_snapshot_suite_sha`), but standalone test case executions lack a standardized snapshot lifecycle to guarantee zero-contamination from concurrent dataset edits.
- **Gap 4: Iteration Failure Policy Granularity**: Standalone data-driven test case execution requires a deterministic failure policy (`CONTINUE_ON_FAILURE` vs `STOP_ON_FAILURE`) at the test case level, matching suite policy semantics.

---

## 2. Source-Level Component Inventory & Baseline Analysis

### 2.1 Backend Core Services & Ingestion Layer

| Component | File Path | Responsibilities & Observed Behaviors |
| :--- | :--- | :--- |
| `ProjectDatasetService` | `backend/.../service/data/ProjectDatasetService.java` | Manages project dataset uploads, validation, versioning, SHA-256 calculation, and workspace storage (`<project>/data/<filename>`). Validates size (5 MB max), rows (500 max), and schema. Emits `DATASET_IMPORTED` audit events. |
| `DatasetEditorService` | `backend/.../service/data/DatasetEditorService.java` | Provides cell-level grid editing, pagination, optimistic concurrency checking via `expectedVersion`, atomic file rewriting, and pessimistic locking via `findByIdForUpdate`. |
| `DatasetMappingService` | `backend/.../service/data/DatasetMappingService.java` | Manages `DatasetVariableMappingEntity` profiles. Enforces unique profile names per dataset, validates column existence, supports default profile designation, and provides `autoMatchColumns` heuristic matching. |
| `DatasetFormatRegistry` | `backend/.../service/data/format/DatasetFormatRegistry.java` | Injects format handlers (`CsvDatasetFormatHandler`, `ExcelDatasetFormatHandler`, `JsonDatasetFormatHandler`, `YamlDatasetFormatHandler`, `XmlDatasetFormatHandler`). Infers format from file extension. |
| `ProjectDataFileReader` | `backend/.../service/data/ProjectDataFileReader.java` | Low-level filesystem reader with path traversal protection (`toRealPath()`), symlink defense, project locking, and SHA-256 validation. |
| `DatasetController` | `backend/.../controller/DatasetController.java` | Exposes REST endpoints (`/api/v1/projects/{projectId}/datasets`) for upload, list, get, delete, download, grid inspection, edits, mapping CRUD, and auto-matching. Protected by `ProjectSecurityService`. |

### 2.2 Execution & Orchestration Layer

| Component | File Path | Responsibilities & Observed Behaviors |
| :--- | :--- | :--- |
| `VariableInterpolator` | `execution-core/.../service/data/VariableInterpolator.java` | Shared utility in `execution-core`. Uses regex `\$?\{([a-zA-Z0-9_.-]+)\}` to interpolate parameters from row variables. Enforces single-pass substitution (no recursive injection). Dynamically marks sensitive keys based on token and column names. |
| `SuiteExecutionService` | `backend/.../service/suite/SuiteExecutionService.java` | Primary orchestrator for suite-level data-driven tests. Implements 4-tier mapping resolution, snapshots datasets into `dataset_execution_snapshots`, expands test cases into `SuiteExecutionTask`s, masks sensitive data summaries, and coordinates execution. |
| `ExecutionService` | `backend/.../service/execution/ExecutionService.java` | Executes individual test cases. Handles local execution via Playwright and distributed enqueuing via `ExecutionDispatchService`. Receives pre-split `dataIterationIndex` and `iterationVariables`, but lacks native iteration expansion for direct test case execution. |
| `ExecutionDispatchService` | `backend/.../service/grid/ExecutionDispatchService.java` | Stages `ExecutionAssignmentPackage` in PostgreSQL `execution_dispatch_queue`. Manages HTTP polling claims (`FOR UPDATE SKIP LOCKED`), lease renewals, and telemetry ingestion tagged with `dataIterationIndex`. |

### 2.3 Distributed Worker Execution (`worker`)

| Component | File Path | Responsibilities & Observed Behaviors |
| :--- | :--- | :--- |
| `RemoteExecutionRunner` | `worker/.../worker/execution/RemoteExecutionRunner.java` | Long-running daemon worker. Polls Control Plane via HTTP, claims iteration assignments, initializes fresh in-process Playwright `BrowserContext`, interpolates `rawStep` using `variableInterpolator.interpolateStep()`, executes steps via `StepExecutor`, streams telemetry with `dataIterationIndex`, and uploads iteration-tagged artifacts. |
| `StepExecutor` | `execution-core/.../service/execution/StepExecutor.java` | Executes individual actions. Interacts with `AssertionActionHandler` and `PlaywrightLocatorResolver`. Records step timing, locator attempt history, and failure details. |

### 2.4 Assertion & Step Context Layer (`execution-core`)

| Component | File Path | Responsibilities & Observed Behaviors |
| :--- | :--- | :--- |
| `ResolvedStepContext` | `execution-core/.../assertion/ResolvedStepContext.java` | Deeply immutable record containing `stepId`, `stepIndex`, `action`, `resolvedParameters`, `sensitiveParameterKeys`, `parameterSensitivities`, and `dataIterationIndex`. Guarantees case-normalized key collision rejection and prevents post-construction mutation. |
| `AssertionActionHandler` | `execution-core/.../assertion/AssertionActionHandler.java` | Coordinates 14 assertion types. Resolves locators, constructs `ResolvedStepContext` with `dataIterationIndex`, evaluates assertions, and passes results to `AssertionSensitivityClassifier`. |
| `AssertionSensitivityClassifier` | `execution-core/.../assertion/AssertionSensitivityClassifier.java` | Tri-state sensitivity classifier (`SENSITIVE`, `NON_SENSITIVE`, `UNKNOWN`). Enforces native DOM `<input type="password">` precedence over author-declared flags. Redacts values using `BoundedDiagnosticSerializer`. |

---

## 3. Detailed Lifecycle Tracing & Flow Analysis

### 3.1 Dataset Ingestion and Validation Flow
```
Upload File (MultipartFile)
  ├── ProjectSecurityService.requirePermission(DATASET_WRITE)
  ├── Filename sanitization & path traversal check (SAFE_FILENAME_PATTERN)
  ├── File size limit check (<= 5 MB)
  ├── Staging in <projectPath>/data/.tmp/upload_<uuid>.part
  ├── Format resolution via DatasetFormatRegistry
  ├── FormatHandler.parse() -> TabularDataset (columns, rows)
  │     ├── Hard limits check (rows <= 500, columns <= 100, cells <= 50,000)
  │     └── Cell length check (<= 4,000 chars)
  ├── SHA-256 computation over full file bytes
  ├── Atomic move from staging to <projectPath>/data/<filename>
  ├── PostgreSQL upsert into `datasets` table (version incremented on overwrite)
  └── Audit event `DATASET_IMPORTED` logged
```

### 3.2 4-Tier Parameter Mapping Hierarchy
When resolving what value to inject into a test step parameter `${variableName}`:
1. **Tier 1 (Link / Execution Overrides)**: Direct key-value overrides specified on the test case or suite link (`mappingOverrides`). Takes highest precedence.
2. **Tier 2 (Named Mapping Profile)**: Explicit profile referenced by `mappingId` (`DatasetVariableMappingEntity.mappingRules`).
3. **Tier 3 (Default Mapping Profile)**: Default profile for the dataset (`isDefault = true`).
4. **Tier 4 (Exact Direct Header Match)**: Case-sensitive fallback where parameter name matches dataset column header (`columnNames.contains(variableName)`).

If a required variable extracted from test steps via `VariableInterpolator.extractVariableNames()` cannot be resolved through any tier, validation fails immediately with `TestSuiteValidationException` or `TestCaseValidationException`.

### 3.3 Variable Interpolation Flow
```
Raw TestStep (e.g. SET_TEXT with text="${userEmail}")
  │
  ├── VariableInterpolator.interpolateStep(rawStep, rowVariables, columnMapping)
  │     ├── Clone TestStep (deep clone parameters)
  │     ├── Single-pass regex replacement: ${userEmail} -> "alice@corp.internal"
  │     ├── Check sensitivity:
  │     │     Is token or mapped column matching (?i).*(password|passwd|pwd|secret|token).*?
  │     │     YES -> add to sensitiveParameterKeys, remove from nonSensitiveParameterKeys
  │     │     NO  -> add to nonSensitiveParameterKeys (if not already sensitive)
  │     └── Cloned TestStep with substituted parameters returned
  │
  ├── Control Plane / Worker passes interpolated step to StepExecutor
  │
  ├── StepExecutor passes step to AssertionActionHandler
  │
  ├── AssertionActionHandler constructs deeply immutable ResolvedStepContext
  │     └── Case-normalized key collision rejection enforced
  │
  └── Assertion evaluates; if failed, AssertionSensitivityClassifier masks values
```

### 3.4 Canonical Distributed Grid Execution Flow
```
Control Plane (ExecutionService & ExecutionDispatchService)
  ├── 1. Expands Data Provider into N iterations
  ├── 2. Creates immutable snapshot in PostgreSQL dataset_execution_snapshots
  ├── 3. Inserts N assignment rows into PostgreSQL execution_dispatch_queue (Status: QUEUED)
  └── 4. Emits outbox lifecycle notification to RabbitMQ
  │
Worker (RemoteExecutionRunner Daemon)
  ├── 1. Polls Control Plane via HTTP POST /api/v1/grid/workers/{workerId}/assignments/poll
  │      (Control Plane executes SELECT ... FOR UPDATE SKIP LOCKED)
  ├── 2. Receives ExecutionAssignmentPackage with iterationVariables and dataIterationIndex
  ├── 3. Creates fresh in-process BrowserContext and Page
  ├── 4. Reconstructs raw TestStep and runs VariableInterpolator.interpolateStep()
  ├── 5. Executes steps sequentially via StepExecutor
  ├── 6. Streams progress telemetry via HTTP POST with dataIterationIndex
  ├── 7. Emits heartbeats every 5s extending claim lease in PostgreSQL
  ├── 8. Uploads failure screenshots and traces tagged with dataIterationIndex
  └── 9. Submits assignment completion via HTTP POST
  │
Control Plane
  ├── Persists StepExecutionResultEntity with (execution_id, claim_generation, data_iteration_index, step_index)
  └── Aggregates parent execution status using Canonical Parent Aggregation Function
```

---

## 4. Architectural Gaps & Resolution Strategy

### Gap 1: Test Case Direct Execution Lacks Iteration Expansion
- **Current Behavior**: `ExecutionService.startExecution()` only creates a single `ExecutionResult`. If a test case defines `dataProvider`, running it directly from the UI or API executes only one iteration.
- **Resolution Strategy**:
  1. Extract the iteration expansion, mapping resolution, and snapshotting engine into a dedicated `DataProviderExecutionOrchestrator` service in `backend`.
  2. In `ExecutionService.startExecution()`, if `request.getDataIterationIndex()` is not set and the test case has a `dataProvider`, invoke `DataProviderExecutionOrchestrator` to generate child executions (one per row) and aggregate them under a parent execution, mirroring the behavior of `SuiteExecutionService`.

### Gap 2: Test Case Authoring UI Lacks Data Provider Controls
- **Current Behavior**: `TestCaseEditor.tsx` has no controls for assigning a dataset or mapping variables.
- **Resolution Strategy**:
  1. Add a "Data Provider" panel in `TestCaseEditor.tsx`.
  2. Allow selecting from project datasets, selecting/creating mapping profiles, viewing auto-matched columns, and previewing the first 5 rows with resolved variables.
  3. Save `dataProvider` configuration directly into the test case YAML via `TestCaseService`.

### Gap 3: Snapshot Lifecycle Contract
- **Current Behavior**: `dataset_execution_snapshots` has legacy constraints `uq_dataset_snapshots_iteration` and `uq_snapshot_suite_sha` scoped only to `suite_execution_id`. Standalone executions cannot cleanly record snapshots under this schema.
- **Resolution Strategy**:
  1. Deploy Flyway migration `V15` dropping legacy constraints and adding partial unique indexes for both `suite_execution_id` and `execution_id`.
  2. Implement unified snapshot creation in `ProjectDatasetService` and `DataProviderExecutionOrchestrator`.

### Gap 4: Iteration Failure Policy
- **Current Behavior**: Suite executions support `failure_policy`, but standalone test case executions lack a configurable iteration failure policy.
- **Resolution Strategy**:
  1. Add `iterationFailurePolicy` (`CONTINUE_ON_FAILURE`, `STOP_ON_FAILURE`) to `DataProviderConfig`.
  2. Enforce policy in the execution loop with canonical 10-point distributed race condition resolution.
