# OpenAutomate — Cross-Phase Observability & Architecture Audit (Phases 1–6 Retrospective)
## Retrospective Audit of Structured Logging, Metrics, Tracing, and Correlation Across All Completed Browser Interaction Phases

**Document ID**: `OA-AUDIT-2026-CROSS-PHASE-OBS-001-REV2`  
**Baseline Commit**: `ad5cec703ebc87b7ad692dd6dda7610060d072b6`  
**Git Branch**: `java21migration`  
**Status**: Authoritative Observability Audit (Reconciled with Source Evidence)  
**Date**: November 19, 2026  
**Engineering Policy**: STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK

---

## 1. Executive Summary & Audit Baseline

This retrospective audit evaluates the actual implementation status of observability across the six completed browser interaction phases:
- **Phase 1**: Form Controls (Inputs, Selects, Checkboxes, Radios, HTML5)
- **Phase 2**: Secure File Upload (Direct DOM & Node-Local Security)
- **Phase 3**: Mouse & Keyboard Interactions (Hovers, Context Menu, General Keys)
- **Phase 4**: Dialogs, Tabs, Popups & Downloads (Event-Driven)
- **Phase 5**: Frames & Iframes (Immutable FrameLocator Chains & Deterministic Scoping)
- **Phase 6**: Waits & Synchronization (Monotonic Clamping & Cooperative Cancellation)

### Truthful Implementation Status Clarification
**Important Statement of Evidence**: Previous summary statements incorrectly stated that findings OBS-01 through OBS-04 had already been corrected. **This document explicitly clarifies that findings OBS-01 through OBS-04 are identified gaps in the current source code** (`ad5cec703ebc87b7ad692dd6dda7610060d072b6`). They represent approved architectural contracts and design requirements that are scheduled for implementation in Stage B. The working tree remains intentionally clean during this Stage A audit.

---

## 2. Phase-by-Phase Observability Audit Matrix

The following matrix documents the verified implementation status for each completed phase:

| Phase | Structured Logging | Prometheus Metrics | Distributed Tracing | CP-Worker Correlation | Error Classification | Step/Browser Identifiers | Telemetry Propagation | Redaction | Frontend Diagnostics | Verified Source Status |
|---|:---:|:---:|:---:|:---:|:---:|:---:|:---:|:---:|:---:|:---:|
| **Phase 1: Forms** | Partial (ad-hoc SLF4J) | Present in worker grid; **Missing in local CP** | Missing step-level child spans | Partial (via progress HTTP) | Wrapped in `IllegalArgumentException` | Present in StepExecutionResult | Streamed via worker progress | Incomplete (bare passwords unmasked) | Rendered in step result | **PARTIALLY IMPLEMENTED (Gaps identified)** |
| **Phase 2: File Upload** | Implemented (Security reasons logged) | Present (`UPLOAD_FILE` timer/counter) | Missing step child span | Implemented | High (`ResourceSecurityException` categories) | Present (`stepIndex`, `claimGeneration`) | Streamed | Present (paths validated & sanitized) | Rendered with failure category | **IMPLEMENTED** |
| **Phase 3: Mouse & Keys** | Implemented | Present (Timers & counters registered) | Missing step child span | Implemented | Present | Present | Streamed | Present (`sanitizeSensitiveStepOutput`) | Rendered in step result | **IMPLEMENTED** |
| **Phase 4: Dialogs & Tabs** | Implemented (`DialogExecutionException`) | Present | Missing step child span | Implemented | High (`TAB_NOT_FOUND`, `DIALOG_DISMISSED`) | Present (`PageSessionKey`, generation) | Streamed | Present | Rendered with dialog details | **IMPLEMENTED** |
| **Phase 5: Frames** | Implemented (`frameLevel`, `framePath`) | Present (`step_locator_attempts`) | Missing frame resolution span | Implemented | High (`FRAME_DETACHED`, `FRAME_LOCATOR_NOT_REPRODUCIBLE`) | High (Monotonic `PageSessionKey`, epoch) | Streamed with frame metadata | Present | Rendered with frame path | **HARDENED & VERIFIED** |
| **Phase 6: Waits** | High (Structured reason & duration) | Present (Timers & counters registered) | Missing wait condition poll span | Implemented | High (10 `WaitFailureReason` categories) | High (`ScopedLocator`, monotonic deadline) | Streamed with wait diagnostics | Present | Full duration & reason display | **HARDENED & VERIFIED** |

---

## 3. Reconciled Observability Findings (OBS-01 through OBS-04)

### OBS-01: Direct Control Plane Execution Metrics
- **Current Source Evidence**:
  - In `backend/src/main/java/com/openautomate/service/execution/ExecutionService.java` (lines 1385–1420), local test case step execution adds `stepResult` to `result.getStepResults()` and persists to PostgreSQL, but never calls `playwrightStepMetricsService.recordStep(...)`.
  - In `backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java` (lines 718–724), worker progress updates invoke `stepMetricsService.recordStep(...)`.
- **Actual Status**: Genuine source-level omission in local Control Plane execution.
- **Resolution**: Planned for Stage B Task 5. `ExecutionService.executeTestCaseLocally` will invoke `playwrightStepMetricsService.recordStep(...)` at the step completion boundary. Single instrumentation boundary: only the node/service finalizing the step result invokes recording, preventing double-counting.

### OBS-02: Step-Level Distributed Tracing
- **Current Source Evidence**:
  - `backend/src/main/java/com/openautomate/config/observability/OtlpTelemetryConfiguration.java` (lines 150–205) creates an OpenTelemetry server span for incoming HTTP requests (`/api/v1/...`).
  - `execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java` (lines 280–692) executes individual test steps without creating OpenTelemetry child spans (`test.step.execute`).
- **Actual Status**: Incomplete trace coverage below the HTTP servlet boundary.
- **Resolution**: Planned for Stage B Task 5/6. Wrap step execution in lightweight child spans (`test.step.execute`) carrying bounded low-cardinality attributes (`action.type`, `step.index`, `target.scope`, `step.status`). Asynchronous queue operations will use **Span Links** rather than broken parent-child hierarchies.

### OBS-03: Structured Failure Classification
- **Current Source Evidence**:
  - In `StepExecutor.java`, Phase 1 form controls throw raw `IllegalArgumentException` (e.g. lines 1019–1022 in `executeVerifySelectedOption`), which gets caught as generic `INVALID_ARGUMENT`.
- **Actual Status**: Inconsistent error classification across early phases.
- **Resolution**: Planned for Stage B Task 2/3. Refactor all verification actions into `com.openautomate.service.execution.assertion` evaluators that throw typed `AssertionExecutionException` with standardized diagnostic codes.

### OBS-04: Sensitive-Value Redaction
- **Current Source Evidence**:
  - In `StepExecutor.java` (lines 481–496), `AssertionFailureException` passes bare `expectedValue` and `actualValue` directly into `StepFailureDetails`.
  - In `backend/src/main/java/com/openautomate/service/execution/ExecutionReportExporter.java` (line 27), `PASSWORD_PATTERN` only matches key-value assignments (`password = "secret"`), failing to match bare strings in expected/actual fields.
- **Actual Status**: Security defect present in existing codebase.
- **Resolution**: Planned for Stage B Task 2. Implement `AssertionSensitivityClassifier` to enforce in-memory redaction to `"[REDACTED]"` on the executing node before log emission, worker progress streaming, database persistence, and report export.
