# Execution Trace, Evidence & Reporting Guide (Phase 8)

OpenAutomate Phase 8 correlates **hierarchical execution invocations** (`invocationId`, `parentInvocationId`, `executionSeq`, `executionPath`) with **screenshots**, **console logs**, **Playwright traces**, **videos**, and **downloadable HTML/JSON execution reports** across both Local and Grid Worker execution.

---

## 1. Canonical Correlation Model

Every executed node (`ACTION`, `CONDITIONAL`, `LOOP`, `RETRY`, `TRY_CATCH`, `CALL_COMPONENT`, `VARIABLE`, `WAIT`, `LOOP_CONTROL`) is assigned a unique `invocationId` and sequential `executionSeq` by `FlowExecutionEngine`:

- **Screenshots (`ExecutionArtifactEntity` / `ScreenshotArtifact`)**:
  - Local execution (`ExecutionService.captureStepScreenshot`) attaches `invocationId` and `executionSeq` to `ScreenshotArtifact` and persists `execution_artifacts.invocation_id` via `ExecutionArtifactEntity.fromScreenshot`.
  - Grid Worker execution (`RemoteExecutionRunner` -> `WorkerControlPlaneClient.uploadArtifact` -> `GridAssignmentController.uploadArtifact` -> `GridArtifactService.uploadArtifact`) streams `invocationId` on artifact uploads (`STEP_FAILURE`, `DOWNLOAD`), persisting `execution_artifacts.invocation_id` with a fallback lookup by `(executionId, claimGeneration, dataIterationIndex, stepIndex)` when `invocationId` is omitted.
- **Console Logs (`ConsoleMessageDto`)**:
  - `ConsoleMessageCollector` tracks `currentInvocationId` during node execution and stamps `invocationId` on captured console messages.
- **Traces & Videos (`TraceArtifact`, `VideoArtifact`)**:
  - Captured per browser context/execution via `BrowserSessionContext`, `BrowserVideoManager`, and Playwright tracing, persisted with `execution_artifacts`, and served via `ExecutionArtifactQueryController` (`/api/v1/executions/{executionId}/artifacts`).

---

## 2. Hierarchical HTML & JSON Report Export (`ExecutionReportExporter`)

- **HTML Report (`exportExecutionToHtml`)**:
  - Reconstructs parent-child indentation from `parentInvocationId` and displays `executionSeq`, `nodeType` badges, `branchKey`, `loopIteration`, `attemptNumber`, `skipReason`, and `executionPath`.
  - Correlates screenshots (`ScreenshotArtifact`) and console errors (`ConsoleMessageDto` with `level == ERROR`) by `invocationId` first (falling back to `stepIndex`).
  - Includes an **Execution Evidence** summary for recorded Playwright traces (`/traces`) and videos.
  - Provides interactive client-side filters: **Hide `BRANCH_NOT_TAKEN`** and **Show Failure Path Only**.
  - Masks sensitive values via `maskSensitive(...)`.
- **JSON Report (`exportExecutionToJson`)**:
  - Serializes the full hierarchical `ExecutionResult` including `invocationId`, `parentInvocationId`, `executionSeq`, `executionPath`, and `ScreenshotArtifact.invocationId` with sensitive data masking.

---

## 3. Frontend Execution Results & Tree Viewer

- **Invocation-Correlated Console Errors (`ExecutionResultsModal.tsx`)**:
  - Step-level correlated console errors and the failure banner match by `invocationId` first (falling back to `stepIndex` for legacy payloads).
  - The Console Telemetry drawer filters by `invocationId` (`inv:<id>`) with `executionSeq` and step name labels, falling back to `stepIndex` when `invocationId` is absent.
- **Loop Iteration Pagination (`ExecutionTreeViewer.tsx`)**:
  - Loops with more than 10 iterations (`loopIterationPageSize = 10`) paginate iterations (`Prev` / `Next` + `Showing iterations X–Y of N`) to keep high-iteration trees responsive.
- **Branch & Failure Path Filters (`ExecutionResultsModal.tsx` + `ExecutionTreeViewer.tsx`)**:
  - **Hide Branch-Not-Taken**: hides `BRANCH_NOT_TAKEN` markers and skipped branches.
  - **Show Failure Path**: narrows the tree/list to `FAILED`/`ERROR` nodes and their ancestor containers.

---

## 4. Security & Limitations

- Artifact listing and downloads enforce `ARTIFACT_READ` project authorization (`ProjectSecurityService`), safe filename validation (`SAFE_FILENAME_PATTERN`), and storage-root containment in `ArtifactStorageService`.
- Grid artifact uploads enforce worker identity, constant-time SHA-256 upload token verification, claim-generation fencing, bounded streaming, and SHA-256 checksum verification.
- **Limitation**: Screenshots, videos, and Playwright DOM snapshots are not automatically pixel-redacted; sensitive-text masking applies to textual logs, error diagnostics, and exported reports (`maskSensitive`).
