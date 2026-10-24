# Stage 9 — Targeted Fencing Correction and Final Consistency Audit Report

> **Document Status**: Authoritative Architecture Correction & Final Consistency Audit  
> **Target Subsystem**: Stage 9 (Multi-Worker Parallel Execution Engine & Suite Scheduling)  
> **Governing Documents**:  
> - [stage-9-planning-and-readiness-assessment.md](file:///Users/shivam/Desktop/open-automate/docs/project-context/stage-9-planning-and-readiness-assessment.md)  
> - [stage-9-final-architecture-reconciliation-report.md](file:///Users/shivam/Desktop/open-automate/docs/project-context/stage-9-final-architecture-reconciliation-report.md)  
> - [docs/architecture.md](file:///Users/shivam/Desktop/open-automate/docs/architecture.md)  
> - [AGENTS.md](file:///Users/shivam/Desktop/open-automate/AGENTS.md)  
> **Implementation Status**: **STRICTLY BLOCKED** pending explicit product-owner authorization.

---

## 1. Executive Summary & Objective

This report documents the resolution of two critical database-design inconsistencies identified in the Stage 9 architecture specification, executes a repository-wide documentation consistency audit, analyzes ten mandatory concurrency scenarios, and evaluates the final Stage 9 acceptance criteria.

### The Two Identified Critical Defects

1. **Defect 1 (Parent-Key Mutability wedging Stale-Worker Recovery):**  
   The previous plan proposed a composite unique key on `executions (id, claim_generation)` and composite foreign keys from `step_execution_results (execution_id, claim_generation)` and `execution_artifacts (execution_id, claim_generation)`. Under PostgreSQL's default `ON UPDATE NO ACTION` foreign key behavior, attempting to increment `executions.claim_generation = claim_generation + 1` during recovery or cancellation failed with foreign key violation `23503` if any step results or artifacts had already been persisted by the worker.

2. **Defect 2 (Nullable Foreign Key Evading Fencing Enforcement):**  
   The previous plan specified `execution_artifacts.claim_generation BIGINT NULL`. Under PostgreSQL's default `MATCH SIMPLE` foreign key semantics, any composite foreign key referencing `(id, claim_generation)` where one column is `NULL` completely bypasses referential integrity verification. Consequently, an artifact could be registered with `claim_generation = NULL`, evading the intended generation constraint entirely.

---

## 2. Evaluation of Architectural Approaches

### Approach A: Stable Execution Identity with Transactional Fencing (Selected)
- **Primary / Foreign Key Model**:
  - `executions.id UUID PRIMARY KEY` provides the single, stable relational identity.
  - `step_execution_results` and `execution_artifacts` maintain simple, stable foreign keys:
    - `FOREIGN KEY (execution_id) REFERENCES executions(id) ON DELETE CASCADE`.
  - `claim_generation BIGINT NOT NULL` is retained on child tables (`step_execution_results`, `execution_artifacts`) as an **immutable provenance epoch** recording which claim generation persisted the record.
- **Fencing Mechanism**:
  - Enforced at query execution time via conditional DML and rowcount validation:
    ```sql
    INSERT INTO step_execution_results (id, execution_id, step_index, status, claim_generation, ...)
    SELECT :id, :executionId, :stepIndex, :status, :assignedGen, ...
    WHERE EXISTS (
        SELECT 1 FROM executions 
        WHERE id = :executionId 
          AND claim_generation = :assignedGen 
          AND status = 'RUNNING'
    );
    ```
  - The persistence adapter asserts `rowsInserted == 1`. If `rowsInserted == 0`, the transaction rolls back immediately and throws `StaleWorkerFencedException`.
- **Generation Increment Behavior**:
  - Recovery and cancellation increment `executions.claim_generation = claim_generation + 1` via an atomic row update without modifying child foreign keys.
  - Historical step results and artifact metadata belonging to earlier generations remain 100% intact, readable, and associated with the parent execution.

### Approach B: Composite Generation Foreign Keys (Evaluated & Rejected)
- **Mechanics**:
  - Retain `executions UNIQUE (id, claim_generation)` and composite foreign keys `(execution_id, claim_generation)`.
  - When recovery increments `claim_generation`, one of two relational configurations must be chosen:
    1. `ON UPDATE NO ACTION` (default): Fails immediately whenever historical records exist. Recovery is completely wedged.
    2. `ON UPDATE CASCADE`: Cascades the update to all existing `step_execution_results` and `execution_artifacts`.
- **Why Approach B was Rejected**:
  - **Erasure of Historical Provenance**: Cascading the update rewrites historical records created by a dead or hung worker to attribute them to the recovery process or a newly spawned worker claim. Auditability is lost.
  - **Transaction Contention & Lock Escalation**: Under `ON UPDATE CASCADE`, incrementing `claim_generation` on a long-running execution with hundreds of step results acquires row-level exclusive locks on every child row. If a hung worker is slow-writing, deadlocks and lock escalation occur.
  - **Referential Mismatch**: Step results and artifacts do not belong to the *new* generation; they were produced under the *old* generation. A composite foreign key fundamentally mismodels an immutable historical event as a dependent child of a mutable operational pointer.

### Architectural Decision
**Approach A is authoritatively selected.** It cleanly separates the immutable relational hierarchy (`execution_id`) from the operational concurrency epoch (`claim_generation`), guarantees non-blocking recovery updates, and enforces zero-trust conditional writes at the database boundary.

---

## 3. Relational Schema and Constraint Definition

The corrected DDL definitions for Stage 9 persistence are specified below:

```sql
-- Executions table: Single stable PK; claim_generation is operational fencing epoch
CREATE TABLE executions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    test_id VARCHAR(255) NOT NULL,
    status VARCHAR(50) NOT NULL DEFAULT 'PENDING',
    execution_type VARCHAR(50) NOT NULL DEFAULT 'TEST_CASE',
    parent_suite_execution_id UUID REFERENCES suite_executions(id) ON DELETE CASCADE,
    triggered_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    assigned_worker_id VARCHAR(255) NULL,
    claim_generation BIGINT NOT NULL DEFAULT 1,
    lease_expires_at TIMESTAMP WITH TIME ZONE NULL,
    started_at TIMESTAMP WITH TIME ZONE NULL,
    completed_at TIMESTAMP WITH TIME ZONE NULL,
    error_message TEXT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_exec_status CHECK (
        status IN ('PENDING', 'RUNNING', 'CANCEL_PENDING', 'CANCELLED', 'PASSED', 'FAILED', 'ERROR')
    )
);

CREATE INDEX idx_executions_lease_recovery 
    ON executions(status, lease_expires_at) 
    WHERE status IN ('RUNNING', 'CANCEL_PENDING');

-- Step Execution Results: Stable FK to executions; immutable claim_generation NOT NULL (no default)
CREATE TABLE step_execution_results (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    execution_id UUID NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    step_index INTEGER NOT NULL,
    step_name VARCHAR(255) NOT NULL,
    action_type VARCHAR(100) NOT NULL,
    target_object_id VARCHAR(255) NULL,
    status VARCHAR(50) NOT NULL,
    claim_generation BIGINT NOT NULL,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    error_message TEXT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_step_execution_index UNIQUE (execution_id, step_index),
    CONSTRAINT chk_step_status CHECK (
        status IN ('PASSED', 'FAILED', 'ERROR', 'CANCELLED', 'NOT_RUN')
    )
);

CREATE INDEX idx_step_results_fencing 
    ON step_execution_results(execution_id, claim_generation);

-- Execution-Owned Artifacts: Mandatory NOT NULL claim_generation (no default); Stable FK to executions
CREATE TABLE execution_artifacts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    execution_id UUID NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    claim_generation BIGINT NOT NULL,
    artifact_type VARCHAR(50) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    storage_path TEXT NOT NULL,
    file_size_bytes BIGINT NOT NULL,
    sha256_checksum VARCHAR(64) NOT NULL,
    mime_type VARCHAR(100) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_execution_artifact_path UNIQUE (execution_id, file_name),
    CONSTRAINT chk_artifact_type CHECK (
        artifact_type IN ('SCREENSHOT', 'TRACE', 'VIDEO', 'LOG', 'REPORT', 'HAR')
    )
);

CREATE INDEX idx_artifacts_execution_fencing 
    ON execution_artifacts(execution_id, claim_generation);

-- Suite-Level Artifacts: Completely decoupled from single test claim_generations
CREATE TABLE suite_execution_artifacts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    suite_execution_id UUID NOT NULL REFERENCES suite_executions(id) ON DELETE CASCADE,
    artifact_type VARCHAR(50) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    storage_path TEXT NOT NULL,
    file_size_bytes BIGINT NOT NULL,
    sha256_checksum VARCHAR(64) NOT NULL,
    mime_type VARCHAR(100) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_suite_artifact_path UNIQUE (suite_execution_id, file_name),
    CONSTRAINT chk_suite_artifact_type CHECK (
        artifact_type IN ('SUITE_REPORT', 'SUITE_LOG', 'SUMMARY_CSV')
    )
);
```

---

## 4. Execution-Owned vs. Suite-Owned Artifact Fencing Rules

1. **Mandatory Non-Nullable Generation**: `execution_artifacts.claim_generation BIGINT NOT NULL` prevents missing generation values from bypassing fencing checks.
2. **Execution-Owned Scope**: Screenshots, action traces, video recordings, Playwright HAR captures, and step logs belong to specific test executions. They MUST be registered using the worker's assigned `claim_generation`.
3. **Decoupled Suite Artifacts**: Suite-level artifacts (consolidated HTML reports, execution summaries) belong to `suite_executions` and are persisted in `suite_execution_artifacts`. They do not possess a single worker claim generation and are immune to test-worker fencing.
4. **Filesystem vs. Database Staging**:
   - Workers write files to persistent storage with streaming SHA-256 calculation.
   - Database metadata registration occurs within the fenced transaction.
   - If the database write fails or is rejected (rowcount == 0), the transaction rolls back, and the artifact cleaner flags the unregistered file as an orphaned candidate for quarantine. Completed executions are unaffected because their metadata is already committed.

---

## 5. Comprehensive Analysis of the Ten Concurrency Scenarios

| Scenario | Transactions & Row Locks | State & Generation Checks | Commit / Rollback Outcome | Historical Data Integrity | Filesystem Reconciliation |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **1. Worker has persisted steps; recovery increments generation** | Recovery Tx acquires row lock on `executions (id)`. Worker Tx is idle between steps. | Recovery validates `status = 'RUNNING' AND lease_expires_at < NOW()`. Updates `claim_generation = claim_generation + 1`, `assigned_worker_id = NULL`. | Recovery Tx commits. Worker's next step write will see generation mismatch. | All previously committed step results from generation $N$ remain intact in `step_execution_results`. | Valid files referenced by committed DB records remain untouched. |
| **2. Stale worker attempts step insert after generation increment** | Worker Tx issues conditional `INSERT ... SELECT ... WHERE EXISTS (...)`. Acquires lock on `step_execution_results` candidate row only. | Worker passes `claim_generation = N`, but `executions.claim_generation` is now $N+1$. `WHERE EXISTS` evaluates to `FALSE`. | 0 rows inserted. Worker adapter detects rowcount == 0, rolls back Tx, terminates execution thread with `StaleWorkerFencedException`. | Generation $N$ step results unaffected. No corrupt generation $N+1$ records created. | No files created for step results. |
| **3. Stale worker attempts artifact registration after generation increment** | Worker Tx issues conditional `INSERT INTO execution_artifacts ... SELECT ... WHERE EXISTS (...)`. | Evaluates `executions.claim_generation = N` (now $N+1$). `WHERE EXISTS` evaluates to `FALSE`. | 0 rows inserted. Worker Tx rolls back immediately. Throws `StaleWorkerFencedException`. | Generation $N$ artifact metadata untouched. | File on disk is unreferenced in DB; scheduled artifact scavenger detects orphaned file and quarantines it. |
| **4. Valid worker completes step while cancellation begins** | Worker Tx 1: Conditional `INSERT` for step result. Cancellation Tx 2: `SELECT ... FOR UPDATE` on `executions (id)`. | If Tx 1 commits before Tx 2 acquires lock, step commits. Tx 2 then reads state, transitions `status = 'CANCEL_PENDING'`. Worker sees `CANCEL_PENDING` on next heartbeat and halts. | Both commit in strict serializable order. | Step result committed cleanly. Subsequent steps prevented. | Artifact associated with committed step is valid. |
| **5. Natural execution completion races with cancellation completion** | Worker Tx: `UPDATE executions SET status = 'PASSED', completed_at = NOW() WHERE id = :id AND claim_generation = :gen AND status = 'RUNNING'`. Cancellation Tx: `UPDATE executions SET status = 'CANCELLED' WHERE id = :id AND status = 'CANCEL_PENDING'`. | Worker checks `status = 'RUNNING'`. Cancellation checks `status = 'CANCEL_PENDING'`. | If Worker commits before cancellation request sets `CANCEL_PENDING`, test completes as `PASSED`. If `CANCEL_PENDING` was set, Worker's completion query updates 0 rows and worker halts; cleanup sets `CANCELLED`. | No inconsistent split-brain status. Deterministic final state. | Files corresponding to completed test are preserved. |
| **6. Startup recovery races with active worker database write** | Startup Recovery acquires `SELECT ... FOR UPDATE` on stale executions (`lease_expires_at < NOW()`). Worker Tx attempts step insert. | Recovery checks lease expiry. If lease is expired, increments generation. | If worker was delayed, recovery commits first; worker's conditional insert returns 0 rows and is rejected. | Completed work prior to lease expiry remains intact. | Unregistered late files quarantined. |
| **7. Two recovery attempts race to fence the same execution** | Recovery Tx 1 & 2 attempt: `UPDATE executions SET claim_generation = claim_generation + 1 WHERE id = :id AND claim_generation = :expectedGen`. | First Tx updates row and sets generation to $N+1$. Second Tx matches 0 rows. | First recovery succeeds; second recovery detects 0 rows updated and safely backs off. | Exactly one generation increment occurs. | No filesystem impact. |
| **8. Transaction fails after updating execution state and related records** | Worker Tx updates step result and execution status within single `@Transactional` boundary. | Database constraint or network failure triggers exception before commit. | Spring transaction manager issues `ROLLBACK`. All changes in transaction reverted. | Database remains in last known valid state. | Artifact cleaner removes uncommitted file upon exception handling. |
| **9. Worker loses claim after writing file but before DB registration** | Worker writes file to disk; recovery increments claim generation; worker attempts conditional `INSERT` into `execution_artifacts`. | Fencing check evaluates `claim_generation = N` against DB ($N+1$). Evaluates to `FALSE`. | DB insert rejected (0 rows). Worker rolls back. Worker thread aborts. | No invalid artifact record exists in PostgreSQL. | Orphaned file is safely quarantined by storage scavenger without affecting active artifacts. |
| **10. Artifact record submitted without required claim generation** | Worker client or caller attempts `INSERT INTO execution_artifacts` with `claim_generation = NULL`. | PostgreSQL column definition: `claim_generation BIGINT NOT NULL`. | PostgreSQL immediately raises `not_null_violation (23502)`. Transaction aborted. | Integrity preserved. No rows inserted. | Local temporary file discarded. |

---

## 6. Regression Compatibility Across Affected Persistence Paths

| Persistence Path | Existing Behavior to Preserve | Affected Dependencies | Required Regression Tests | Intentional Behavior Change |
| :--- | :--- | :--- | :--- | :--- |
| **Individual Test Execution** | Executions persist step results and artifacts to PostgreSQL. | `executions`, `step_execution_results`, `execution_artifacts`. | `ExecutionPersistenceTest`, `StepResultPersistenceTest`. | Add default `claim_generation = 1` and conditional query checks. |
| **Suite Execution Tracking** | Sequential suite runner creates child executions with `parent_suite_execution_id`. | `suite_executions`, `executions`. | `SuiteSequentialExecutionTest`. | None. Stable execution FK ensures suite execution links remain identical. |
| **Step-Result Persistence** | Steps inserted sequentially with unique index on `(execution_id, step_index)`. | `StepExecutionResultRepository`. | `StepResultConditionalFencingTest`. | Conditional `INSERT ... SELECT ... WHERE EXISTS` with rowcount check. |
| **Execution Logs & Status Updates** | Execution status transitions (`PENDING → RUNNING → PASSED/FAILED`). | `ExecutionLifecycleService`. | `ExecutionStatusTransitionTest`. | Lease heartbeat updates `lease_expires_at` and checks `claim_generation`. |
| **Screenshots, Traces, Videos** | Artifact storage writes file to disk, verifies SHA-256, stores record in DB. | `ArtifactStorageService`, `execution_artifacts`. | `ArtifactIntegrityAndFencingTest`. | `claim_generation` is required (`NOT NULL`) on registration. |
| **Cancellation & Worker Cleanup** | `CANCEL_PENDING` halts execution; cleanup releases browser resources; transitions to `CANCELLED`. | `WorkerProcessManager`, `ExecutionLifecycleService`. | `ExecutionCancellationFencingTest`. | Generation incremented upon worker process kill to prevent lingering post-kill writes. |
| **Startup Recovery & Stale Fencing** | Unclaimed or expired leases recovered on startup. | `SchedulerRecoveryService`. | `SchedulerStartupRecoveryTest`. | Increment `claim_generation` without violating foreign keys; existing step results preserved. |
| **Scheduled Execution** | Cron trigger schedules suite runs. | `suite_schedules`, `suite_executions`. | `SuiteSchedulerExecutionTest`. | Schedules trigger suites; worker claims use generation tokens. |
| **Data-Driven Iterations** | Multiple iterations run sequentially or concurrently. | `executions` (iteration index). | `DataDrivenExecutionPersistenceTest`. | Each iteration has unique execution ID and claim generation. |
| **JUnit XML & HTML Reporting** | Reports generated from committed database records. | `ExecutionReportService`. | `ReportGenerationIntegrityTest`. | Reports read all steps regardless of `claim_generation` provenance. |
| **Stage 0–8 Subsystems (Auth, Object Repo, Git, Spy, Recorder)** | Complete stability and zero functional regression. | Security filters, Git service, Object repositories. | Full test suite (`mvn test`, `npm test`). | Zero regression. Unchanged subsystem contracts. |

---

## 7. Repository Consistency Audit Log

A comprehensive repository-wide audit was performed across all project documentation. The following files were reviewed and reconciled:

1. **`docs/project-context/stage-9-planning-and-readiness-assessment.md`**:
   - Replaced all occurrences of `uq_executions_id_claim_gen` and composite foreign keys (`fk_step_results_execution_fencing`, `fk_artifacts_execution_fencing`) with stable `executions(id)` foreign keys and `claim_generation BIGINT NOT NULL`.
   - Updated §16.3 DDL schema definitions.
   - Expanded §33.5 to detail Approach A vs Approach B and include the full 10 Concurrency Scenarios Matrix.
   - Updated §33.8 verification tests to assert conditional insert zero-row detection and PostgreSQL `23502` rejection of null artifact generation.
2. **`docs/project-context/stage-9-final-architecture-reconciliation-report.md`**:
   - Updated §10.2 planned test specifications (Tests 9 and 10) to test rowcount validation and non-nullable generation constraint.
   - Updated §11.2 to specify Approach A stable execution identity and query-level conditional fencing.
3. **Repository-Wide Search Verification**:
   - Zero occurrences of `uq_executions_id_claim_gen` remain in the repository.
   - Zero occurrences of `fk_step_results_execution_fencing` or `fk_artifacts_execution_fencing` remain in the repository.
   - Zero occurrences of nullable `execution_artifacts.claim_generation` remain in the Stage 9 target specification.

---

## 8. Objective Acceptance Gate Evaluation

| # | Acceptance Criterion | Evaluation Result | Evidentiary Basis |
| :--- | :--- | :--- | :--- |
| 1 | Schema allows claim-generation changes without violating FKs when historical child records exist | **SATISFIED** | Stable FK `FOREIGN KEY (execution_id) REFERENCES executions(id)` allows updating `executions.claim_generation` with zero child constraint locks or violations. |
| 2 | Preserves valid historical step results and artifact records | **SATISFIED** | Child records retain immutable `claim_generation` recording creation epoch; no cascading rewrites or deletions. |
| 3 | Database relationship and transactional fencing jointly prevent stale-worker writes | **SATISFIED** | Conditional DML (`WHERE EXISTS ... AND claim_generation = :gen AND status = 'RUNNING'`) with adapter rowcount == 1 assertion halts stale workers. |
| 4 | Concurrent generation changes and worker writes have defined, coherent locking behavior | **SATISFIED** | Analyzed across Scenarios 1, 4, 5, 6, and 7; explicit row locking semantics (`SELECT ... FOR UPDATE` on parent row). |
| 5 | Execution-owned artifacts cannot bypass fencing through missing generation information | **SATISFIED** | `execution_artifacts.claim_generation BIGINT NOT NULL` rejects missing/null values with PostgreSQL error `23502`. |
| 6 | Suite-level artifact ownership clearly separated from execution-level ownership | **SATISFIED** | `suite_execution_artifacts` references `suite_executions(id)` without execution claim generation dependencies. |
| 7 | All ten concurrency scenarios have explicit, technically justified outcomes | **SATISFIED** | Fully documented with locks, checks, outcomes, data integrity, and filesystem cleanup in §5 of this report and §33.5 of planning doc. |
| 8 | Existing Stage 0–8 persistence dependencies accounted for in compatibility matrix | **SATISFIED** | §6 details all affected persistence paths and regression test requirements. |
| 9 | Authoritative planning document and reconciliation report agree | **SATISFIED** | Reconciled §16.3, §33.5, and §33.8 of planning document with §10.2 and §11.2 of reconciliation report. |
| 10 | Repository-wide documentation searches find zero contradictory descriptions | **SATISFIED** | Grep searches confirm zero legacy composite foreign key or nullable artifact generation definitions remain. |
| 11 | Distinguishes design correctness from implementation and test evidence | **SATISFIED** | Target schema and tests are explicitly identified as proposed specifications for implementation authorization; unverified tests are marked as such. |
| 12 | Zero application code, migrations, database contents, or runtime state modified | **SATISFIED** | Verified via `git status --short`; only markdown documentation files in `docs/project-context/` were created or updated. |

---

## 9. Final Readiness Verdict

**Verdict: READY FOR IMPLEMENTATION AUTHORIZATION**

All architectural inconsistencies regarding claim-generation fencing, foreign-key mutability, and artifact generation nullability have been corrected. The relational design and transactional concurrency model are coherent, robust, and implementation-ready.

> [!CAUTION]
> **Stage 9 Implementation Remains Strictly Blocked.**  
> In accordance with project governance, no application code, Flyway migrations, database modifications, or dependencies may be altered until separate, explicit implementation authorization is granted by the product owner.
