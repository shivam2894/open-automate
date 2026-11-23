# OpenAutomate — Phase 8 Stage B Implementation Plan

**Milestone:** Phase 8 — Data Provider Full Integration Testing  
**Stage:** B — Implementation, Integration & Verification Roadmap  
**Status:** CANONICAL IMPLEMENTATION PLAN (RECONCILED)  
**Scope:** Defines the structured 5-step engineering execution roadmap for Phase 8 Stage B implementation across `execution-core`, `backend`, `worker`, `frontend`, and database migrations.

---

## 1. Implementation Principles & Governance

1. **Strict No Backward Compatibility**: Build the canonical long-term architecture. No legacy wrappers, fallback adapters, or dual execution paths.
2. **Preserve Existing Architecture**: Preserve all approved architecture from Phases 1–7 and Phase 11:
   - PostgreSQL as the sole durable dispatch queue authority.
   - HTTP worker polling with `SELECT ... FOR UPDATE SKIP LOCKED`.
   - `claim_generation` lease fencing and 5-second heartbeating.
   - Long-running worker daemon architecture with in-process browser context recycles.
   - RabbitMQ transactional outbox and lifecycle event notifications.
   - Redis Cache (6379) and Redis State (6380) separation of concerns.
3. **Zero Test Weakening**: Monorepo baseline of 1,724 passing tests must remain 100% green throughout implementation.
4. **Integration-Aware Delivery**: Deliver production-quality code with real PostgreSQL migrations, distributed worker parity, and comprehensive automated test coverage.

---

## 2. 5-Step Stage B Execution Roadmap

```mermaid
flowchart TD
    Step1["Step 1: Core Orchestrator Extraction<br/>(DataProviderExecutionOrchestrator)"] --> Step2["Step 2: Database Schema & Migration<br/>(V15 Flyway Migration)"]
    Step2 --> Step3["Step 3: Direct Test Case Execution & Failure Policies<br/>(ExecutionService Integration)"]
    Step3 --> Step4["Step 4: Frontend Authoring & Monitoring<br/>(TestCaseEditor & Modals)"]
    Step4 --> Step5["Step 5: End-to-End Verification & Closure<br/>(Full Matrix Execution)"]
```

---

### Step 1: Core Orchestrator Extraction (`DataProviderExecutionOrchestrator`)

- **Objective**: Consolidate dataset mapping, snapshotting, and iteration expansion logic into a dedicated, reusable orchestrator in `backend`.
- **Files to Create / Modify**:
  - `backend/src/main/java/com/openautomate/service/data/DataProviderExecutionOrchestrator.java` (New)
  - `backend/src/main/java/com/openautomate/service/suite/SuiteExecutionService.java` (Refactor to use orchestrator)
- **Key Deliverables**:
  - `expandIterations(String projectId, TestCase testCase, DataProviderConfig config)`:
    - Pre-execution validation: Rejects zero-row datasets immediately as `ERROR` with `DATASET_EMPTY`.
    - Validates `maxIterations` ($\min(\text{maxIterations}, \text{rowCount}, 500)$).
    - Captures immutable snapshot into `dataset_execution_snapshots`.
    - Evaluates 4-tier mapping resolution against required test step variables.
    - Generates ordered list of `IterationExecutionPackage`s with masked summaries.

---

### Step 2: Database Schema & Flyway Migration (`V15`)

- **Objective**: Support immutable snapshots and iteration tracking for standalone test case executions without hiding schema drift.
- **Files to Create / Modify**:
  - `backend/src/main/resources/db/migration/V15__phase_08_standalone_test_case_data_provider.sql` (New)
  - `backend/src/main/java/com/openautomate/repository/entity/DatasetExecutionSnapshotEntity.java`
  - `backend/src/main/java/com/openautomate/repository/DatasetExecutionSnapshotJpaRepository.java`
- **Key Deliverables**:
  - Drop legacy constraints `uq_dataset_snapshots_iteration` and `uq_snapshot_suite_sha`.
  - Add check constraint `ck_dataset_snapshot_owner` enforcing `(suite_execution_id IS NOT NULL XOR execution_id IS NOT NULL)`.
  - Add partial unique indexes `uq_snapshot_suite_dataset` and `uq_snapshot_execution_dataset`.
  - Repository lookup and insertion methods for standalone test case execution snapshots.

---

### Step 3: Direct Test Case Execution & Failure Policy Integration

- **Objective**: Enable multi-iteration execution when a test case is executed directly via API or UI, integrating canonical race resolution for `STOP_ON_FAILURE`.
- **Files to Modify**:
  - `backend/src/main/java/com/openautomate/service/execution/ExecutionService.java`
  - `backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java`
  - `backend/src/main/java/com/openautomate/controller/ExecutionController.java`
  - `backend/src/main/java/com/openautomate/model/data/DataProviderConfig.java`
  - `backend/src/main/java/com/openautomate/model/execution/ExecutionResult.java`
- **Key Deliverables**:
  - In `ExecutionService.startExecution()`:
    - If `request.getDataIterationIndex()` is null and the test case or request defines `dataProvider`:
      - Trigger multi-iteration execution via `DataProviderExecutionOrchestrator`.
      - Loop through iterations, enforcing `CONTINUE_ON_FAILURE` vs `STOP_ON_FAILURE`.
      - Enqueue assignments to PostgreSQL `execution_dispatch_queue` for worker HTTP polling via `FOR UPDATE SKIP LOCKED`.
      - Aggregate child iteration outcomes into parent `ExecutionResult` using the Canonical Parent Aggregation Function.
  - Implement 10-point distributed race condition resolution for `STOP_ON_FAILURE`:
    - Mark unleased queue items as `SKIPPED`.
    - Signal `cancellationRequested: true` to in-flight workers via heartbeat response.
  - Add `GET /api/v1/projects/{projectId}/executions/{executionId}/iterations` endpoint.

---

### Step 4: Frontend UI Authoring & Monitoring Integration

- **Objective**: Provide authoring controls in `TestCaseEditor.tsx` and enhance iteration inspection modals.
- **Files to Modify**:
  - `frontend/src/components/tests/TestCaseEditor.tsx`
  - `frontend/src/components/suites/TestCaseIterationsModal.tsx`
  - `frontend/src/api/client.ts`
  - `frontend/src/types/index.ts`
- **Key Deliverables**:
  - **Data Provider Panel in TestCaseEditor**:
    - Dataset selection dropdown with format badges.
    - Mapping profile selection and inline overrides table.
    - Parameter auto-match button.
    - 5-row interactive parameter preview.
    - Iteration failure policy selector (`CONTINUE_ON_FAILURE` / `STOP_ON_FAILURE`).
  - **TestCaseIterationsModal Enhancements**:
    - Direct support for standalone test case execution iteration viewing.
    - Inlined `ExpandableErrorMessage` with redacted sensitive value badges.

---

### Step 5: End-to-End Verification, Parity & Closure

- **Objective**: Execute the complete Phase 8 Test Matrix across all modules and produce final reports.
- **Verification Deliverables**:
  - Run all unit, integration, distributed grid, security, and frontend tests.
  - Verify 100% green test suite across `execution-core`, `backend`, `worker`, and `frontend`.
  - Export standalone HTML reports and verify zero secret leakage.
  - Update `BROWSER-INTERACTION-IMPLEMENTATION-PLAN.md` with Phase 8 closure status.
  - Author `PHASE-8-STAGE-B-IMPLEMENTATION-REPORT.md` and `PHASE-8-STAGE-B-VERIFICATION-RESULTS.md`.

---

## 3. Stage B Acceptance Criteria

1. Standalone test cases configured with a Data Provider execute all $N$ iterations cleanly and deterministically.
2. Suite test cases configured with a Data Provider continue to execute flawlessly with zero regression.
3. Parameter mapping adheres strictly to the 4-tier resolution hierarchy.
4. Concurrent edits to datasets in the Grid Editor during test execution do not affect in-flight runs (immutable snapshot guarantee).
5. Passwords, tokens, and credentials are completely redacted from failure diagnostics, reports, and logs.
6. The full monorepo test suite passes with zero failures.
