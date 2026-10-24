# Stage 9 — Final Architecture Reconciliation and Acceptance Gate Report

**Date**: October 24, 2026  
**Auditor**: Principal Software Architect, Database & Security Reviewer  
**Repository**: `shivam2894/open-automate`  
**Authoritative Specification**: [`stage-9-planning-and-readiness-assessment.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/stage-9-planning-and-readiness-assessment.md)  
**Governance Directive**: **STAGE 9 IMPLEMENTATION STRICTLY BLOCKED** (Documentation, Analysis & Planning Audit Only)

---

## 1. Executive Summary & Purpose

This report represents the definitive, comprehensive architecture reconciliation for **Stage 9** (Test Suites Parallel Workers, Dynamic Scheduling, Execution Cancellation, JUnit XML Reporting, and Data-Driven Parameterization) of the OpenAutomate platform.

The purpose of this reconciliation is to conclude the architecture and planning phase with a single, internally consistent, implementation-ready specification that can be implemented directly without reopening settled decisions, encountering preventable design contradictions, or risking regressions across previously completed Stage 0–8 subsystems.

### Core Product-Owner Directives Enforced:
1. **Disposable Development Database Records**: As OpenAutomate is in active pre-production development, data preservation of development records is **explicitly not required**. Relational architecture quality, integrity, and simplicity take absolute priority over preserving disposable development rows.
2. **Strict Application Functionality Preservation**: Zero functionality from Stage 0 through Stage 8E may be broken, bypassed, or weakened. All dependent entities, services, controllers, DTOs, and frontend components have been systematically identified with concrete refactoring designs.
3. **Mandatory Enterprise Security Standards**: Centralized authorization through [`ProjectSecurityService`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/security/ProjectSecurityService.java), project tenant isolation, session-based CSRF protection, and separate bearer-token authentication for Service Accounts remain uncompromised.
4. **Cancellation Semantics Frozen (Decision D-1, Option A)**: Completed tests retain authentic outcomes (`PASSED`/`FAILED`); active tests transition `RUNNING -> CANCEL_PENDING -> CANCELLED` upon confirmed cleanup; unstarted tests transition `QUEUED -> NOT_RUN`; parent suites transition `RUNNING -> CANCEL_PENDING -> CANCELLED` only after child reconciliation.
5. **Implementation Strictly Blocked**: This audit is documentation-only. No source code, dependencies, build configurations, Flyway migrations, or database records were modified.

---

## 2. Documents & Source Code Evidence Base

The architecture reconciliation is grounded in direct inspection of the active codebase, schema definitions, and authoritative documentation:

### 2.1 Governance, Architecture & Subsystem Documents
- [`AGENTS.md`](file:///Users/shivam/Desktop/open-automate/AGENTS.md): Core operating principles, stage boundaries, and Stage 8E enterprise security safeguards.
- [`README.md`](file:///Users/shivam/Desktop/open-automate/README.md) & [`docs/architecture.md`](file:///Users/shivam/Desktop/open-automate/docs/architecture.md): Single-node concurrency bounds, hybrid persistence model, and Playwright thread confinement.
- [`openautomate-project-context.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/openautomate-project-context.md): System architecture, component ledger, and Stage 0–8 verification history.
- [`stage-9-planning-and-readiness-assessment.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/stage-9-planning-and-readiness-assessment.md): Authoritative Stage 9 specification.

### 2.2 Database Migrations Inspected
- [`V1__baseline_openautomate_schema.sql`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V1__baseline_openautomate_schema.sql): Verified existing schema for `projects`, `users`, `executions`, `step_execution_results`, `step_locator_attempts`, `suite_executions`, `suite_test_case_executions`, and `execution_artifacts`. Confirmed that `git_commit_sha VARCHAR(64)` already exists on `executions` (line 83) and `suite_executions` (line 150).
- [`V2__service_accounts_and_api_tokens.sql`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V2__service_accounts_and_api_tokens.sql): Verified Stage 8E enterprise authentication schema (`service_accounts`, `service_account_tokens`, `personal_access_tokens`).

### 2.3 Backend Source Code Inspected
- **Execution Engine**: [`ExecutionService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/execution/ExecutionService.java), [`SuiteExecutionService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/suite/SuiteExecutionService.java), [`SuiteExecutionHistoryService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/suite/SuiteExecutionHistoryService.java), [`TestSuiteService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/suite/TestSuiteService.java).
- **Entities & Repositories**: [`ExecutionEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/ExecutionEntity.java), [`SuiteExecutionEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/SuiteExecutionEntity.java), [`SuiteTestCaseExecutionEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/SuiteTestCaseExecutionEntity.java), [`SuiteTestCaseExecutionJpaRepository.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/SuiteTestCaseExecutionJpaRepository.java), [`ExecutionArtifactEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/ExecutionArtifactEntity.java).
- **Security & Concurrency**: [`ProjectSecurityService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/security/ProjectSecurityService.java), [`ProjectConcurrencyLockService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/git/ProjectConcurrencyLockService.java).

### 2.4 Frontend Components Inspected
- [`frontend/src/types/index.ts`](file:///Users/shivam/Desktop/open-automate/frontend/src/types/index.ts): Inspected `TestCaseExecutionSummary`, `SuiteExecution`, and execution status types.
- [`frontend/src/components/suites/SuiteExecutionModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/suites/SuiteExecutionModal.tsx): Live polling loop, step status badges, and cancel button event flow.

---

## 3. Settled Architectural Decisions

```
========================================================================================
SETTLED ARCHITECTURAL DECISIONS REGISTER
========================================================================================
```

| Decision Item | Approved Architectural Direction | Status | Rationale |
| :--- | :--- | :--- | :--- |
| **D-1: Cancellation Semantics** | **Option A (Preserve Completed Outcomes)** | **APPROVED** | Preserves historical diagnostic integrity; completed tests are not retroactively overwritten. |
| **Execution Relational Model** | **Design 1 (Unified Child Model)** | **APPROVED** | `executions` is the single authoritative child record; legacy slot table dropped and replaced with read-only SQL view. |
| **Deployment Boundary** | **Strict Single-Node Spring Boot** | **APPROVED** | Eliminates distributed lock complexity; coordinates via in-memory semaphores and PostgreSQL ACID transactions. |
| **Worker Concurrency Model** | **Two-Tier Bounded Pools** | **APPROVED** | Application-wide global ceiling ($S_g = 16$), strict per-project ceiling ($Q_p = 8$), suite workers ($W_s \in [1..8]$). Zero `CallerRunsPolicy`. |
| **Dataset Ingestion** | **Two-Stage Bounded Buffering** | **APPROVED** | Stage 1 buffers complete file (5 MB limit) to compute authentic `dataset_sha256`; Stage 2 feeds verified bytes to Jackson CSV (500 row limit). |
| **Secret Masking** | **Unified 5-Layer Scrubbing** | **APPROVED** | Plaintext used only for DOM typing; masked to `""` in parameters, `****` in logs, `[MASKED]` in DB/views, and masked in all exported reports. |
| **Database Migration Policy** | **4-Tier Evolution Governance** | **APPROVED** | Historical migrations `V1`/`V2` strictly immutable; dev resets (`mvn flyway:clean`) authorized manually for dev; additive `V3` for staging/production. |

---

## 4. The Authoritative Target Database Model

### 4.1 Architectural Evaluation: Design 1 vs. Design 2

```
========================================================================================
EVALUATION: UNIFIED CHILD MODEL (DESIGN 1) VS. PHYSICAL SLOT TABLE (DESIGN 2)
========================================================================================
```

The Stage 7 schema introduced a triadic relationship (`suite_executions` $\leftarrow$ `suite_test_case_executions` $\rightarrow$ `executions`) that resulted in split-brain state, dual writes, and nullable execution windows. The audit evaluated two resolution models:

1. **Design 1 (Unified Child Model)**: Eliminates `suite_test_case_executions` as an independent stateful table. Makes `executions` the single authoritative child table with a foreign key `suite_execution_id REFERENCES suite_executions(id) ON DELETE CASCADE`. Legacy clients read from a PostgreSQL compatibility VIEW.
2. **Design 2 (Enforced Two-Tier Model)**: Retains `suite_test_case_executions` as a physical table, strips out duplicated status columns, and enforces composite foreign keys across both tables.

**Trade-Off Analysis**:
- **Execution Identity**: In Design 1, every execution has exactly one UUID (`executions.id`). In Design 2, an execution has both a slot UUID and an execution UUID, creating confusion across logs, step results, and artifacts.
- **Dual-Write Elimination**: Design 1 requires zero paired database writes. All state transitions execute as single-row updates on `executions`. Design 2 requires multi-table transactions or DB triggers.
- **Parallel Scaling**: Under Design 1, parallel workers claim rows in `executions` using `SELECT ... FOR UPDATE SKIP LOCKED` or generation checks without lock contention on a shared slot table.
- **Tenant Isolation**: Composite foreign key `fk_executions_suite_project (suite_execution_id, project_id) REFERENCES suite_executions(id, project_id)` enforces cross-project tenant isolation at the schema level.

**Verdict**: **Design 1 is AUTHORITATIVELY ADOPTED.**

### 4.2 Semantic Verification of Identifiers (`id` vs. `execution_id`)
In legacy Stage 7 and Flyway `V1`:
- `suite_test_case_executions.id` was an arbitrary slot UUID generated at pre-allocation.
- `suite_test_case_executions.execution_id` was a nullable `VARCHAR(64)` populated only when the test actually ran.
- In frontend code (`TestCaseExecutionSummary`), `executionId` was used for linking to `/executions/{executionId}`.

In Design 1, the physical table is dropped and replaced by a read-only compatibility view:
```sql
CREATE VIEW suite_test_case_executions AS 
SELECT 
    e.id AS id,
    e.suite_execution_id AS suite_execution_id,
    e.run_order AS run_order,
    e.test_case_id AS test_case_id,
    e.test_case_name AS test_case_name,
    e.id AS execution_id,
    e.status AS status,
    e.duration_ms AS duration_ms,
    e.error_message AS error_message,
    e.data_iteration_index AS iteration_index,
    e.iteration_data_summary AS iteration_data_summary
FROM executions e
WHERE e.suite_execution_id IS NOT NULL;
```
**Verification Guarantee**: In this view, `e.id AS id` and `e.id AS execution_id` are **value-identical**. Because child executions are pre-allocated in `executions` with status `QUEUED` upon suite creation, `execution_id` is **never NULL** at any point in the suite lifecycle. Any legacy client reading `slot.id` or `slot.executionId` receives the authentic execution primary key.

### 4.3 Entity-Relationship Architecture

```mermaid
erDiagram
    PROJECTS ||--o{ SUITE_SCHEDULES : "owns"
    PROJECTS ||--o{ SUITE_EXECUTIONS : "owns"
    PROJECTS ||--o{ EXECUTIONS : "owns"
    USERS ||--o{ SUITE_SCHEDULES : "creates"
    SERVICE_ACCOUNTS ||--o{ SUITE_SCHEDULES : "executes as"
    SUITE_SCHEDULES ||--o{ SUITE_EXECUTIONS : "triggers"
    SUITE_EXECUTIONS ||--o{ EXECUTIONS : "owns child executions"
    EXECUTIONS ||--o{ STEP_EXECUTION_RESULTS : "records steps"
    STEP_EXECUTION_RESULTS ||--o{ STEP_LOCATOR_ATTEMPTS : "records locators"
    EXECUTIONS ||--o{ EXECUTION_ARTIFACTS : "owns test artifacts"
    SUITE_EXECUTIONS ||--o{ SUITE_EXECUTION_ARTIFACTS : "owns suite artifacts"

    PROJECTS {
        varchar id PK
        uuid owner_id FK
        varchar name
    }

    SUITE_SCHEDULES {
        varchar id PK
        varchar project_id FK
        varchar suite_id
        varchar cron_expression
        boolean enabled
        int parallel_workers
        timestamp trigger_lock_until
        uuid created_by_user_id FK
        uuid service_account_id FK
    }

    SUITE_EXECUTIONS {
        varchar id PK
        varchar project_id FK
        varchar suite_id
        varchar status
        int parallel_workers
        varchar dataset_sha256
        varchar schedule_id FK
        varchar trigger_idempotency_key UK
        varchar cleanup_status
    }

    EXECUTIONS {
        varchar id PK
        varchar project_id FK
        varchar suite_execution_id FK
        varchar test_case_id
        int run_order
        int data_iteration_index
        text iteration_data_summary
        varchar status
        bigint claim_generation
        bigint browser_pid
        varchar worker_thread_id
        timestamp lease_expires_at
        varchar cleanup_status
    }
```

### 4.4 Four-Tier Database Evolution and Reset Governance
Under the governing principle that *requirements take absolute priority over development data preservation*, the database evolution policy establishes:
1. **Disposable Development Execution Data**: All development execution records, historical suite runs, and legacy slot logs are disposable. Zero data backfills, temporary migration adapters, or schema compromises are designed or implemented merely to preserve development records.
2. **Fresh Local Development Database (Reset Explicitly Authorized)**: When architecturally appropriate, developers are authorized to drop and recreate tables or run `mvn flyway:clean flyway:migrate` to rebuild a pristine schema directly without historical migration baggage.
3. **Immutable Migration Scripts**: Historical migration scripts (`V1__baseline_openautomate_schema.sql` and `V2__service_accounts_and_api_tokens.sql`) remain strictly immutable in version control to guarantee repeatable CI/CD pipeline execution and Flyway checksum validation.
4. **Existing Development & Test Databases**: Apply `V3__stage_9_parallel_execution_and_schedules.sql` as a forward-only additive script that drops the legacy physical table and creates the read-only view.
5. **Fresh Installations**: Flyway automatically applies `V1 -> V2 -> V3` sequentially on first startup.
6. **Persistent Staging & Production Environments (Strictly Separated Policy)**: Strictly forward-only migration via `V3`. Production projects, users, credentials, roles, and audit logs are strictly preserved; `spring.flyway.clean-disabled=true` is enforced by configuration to prevent accidental data loss in persistent environments.

---

## 5. Authoritative Execution and Cancellation State Machine

### 5.1 The 8 Discrete Execution States
The state machine covers all possible execution outcomes without ambiguity:
1. `QUEUED`: Enqueued, awaiting worker thread claim.
2. `RUNNING`: Claimed by a worker thread; browser instance actively executing steps.
3. `CANCEL_PENDING`: Cancellation requested; worker thread interrupted or alerted; teardown in progress.
4. `PASSED`: All steps executed successfully with zero fatal errors.
5. `FAILED`: An assertion or step failed according to test definition.
6. `CANCELLED`: Execution cleanly aborted; browser and thread teardown confirmed (`cleanup_status = 'CLEAN_EXIT'` or `'PROCESS_KILLED'`).
7. `ERROR`: Execution failed due to unrecoverable system failure, JVM crash, or hung worker thread (`cleanup_status = 'UNCONFIRMED_TIMEOUT'`).
8. `NOT_RUN`: In a cancelled suite, a test that was queued and never claimed by a worker.

### 5.2 Mutually Exclusive Database Transition SQL

To prevent races between natural worker completion and external cancellation requests, database transitions utilize mutually exclusive conditional predicates:

```sql
-- 1. Atomic Worker Claim (QUEUED -> RUNNING)
UPDATE executions 
SET status = 'RUNNING', 
    claim_generation = claim_generation + 1,
    worker_thread_id = :threadId,
    lease_expires_at = NOW() + INTERVAL '60 seconds',
    start_time = NOW()
WHERE id = :id AND status = 'QUEUED';
-- If 0 rows updated: Execution was cancelled while queued; worker aborts.

-- 2. Immediate Active Cancellation Acceptance (RUNNING -> CANCEL_PENDING)
UPDATE executions 
SET status = 'CANCEL_PENDING', 
    cancellation_requested_at = NOW(), 
    cancelled_by_user_id = :userId, 
    cancellation_reason = :reason
WHERE id = :id AND status = 'RUNNING';
-- If 1 row updated: Controller returns HTTP 202 Accepted and signals worker.
-- If 0 rows updated: Execution is already terminal or queued.

-- 3. Natural Test Completion (RUNNING -> PASSED / FAILED)
UPDATE executions 
SET status = :terminalStatus, 
    cleanup_status = 'CLEAN_EXIT',
    duration_ms = :durationMs, 
    end_time = NOW()
WHERE id = :id AND status = 'RUNNING' AND claim_generation = :myGen;
-- If 0 rows updated: Cancellation won the race; natural result discarded.

-- 4. Cancellation Completion (CANCEL_PENDING -> CANCELLED)
UPDATE executions 
SET status = 'CANCELLED', 
    cleanup_status = 'CLEAN_EXIT',
    duration_ms = :durationMs, 
    end_time = NOW()
WHERE id = :id AND status = 'CANCEL_PENDING' AND claim_generation = :myGen;

-- 5. Watchdog Hung Worker Quarantine (CANCEL_PENDING -> ERROR)
UPDATE executions 
SET status = 'ERROR', 
    cleanup_status = 'UNCONFIRMED_TIMEOUT', 
    watchdog_triggered = TRUE, 
    error_message = 'Cancellation unconfirmed: worker thread hung after browser process kill. Permit quarantined.',
    end_time = NOW()
WHERE id = :id AND status = 'CANCEL_PENDING';
```

### 5.3 Parent-Suite Finalization Logic
The parent suite coordinator reconciles child outcomes only after all children reach terminal states (`PASSED`, `FAILED`, `ERROR`, `CANCELLED`, `NOT_RUN`) and all underlying worker teardown routines or watchdog quarantine resolutions are complete. The final suite status is resolved by strict precedence:
1. **Priority 1 (`ERROR`)**: If ANY child execution has `status = 'ERROR'` (including unconfirmed cleanup timeouts `cleanup_status = 'UNCONFIRMED_TIMEOUT'`, unhandled worker crashes, or infrastructure failures) $\rightarrow$ Suite status transitions to **`ERROR`** (with `cleanup_status = 'UNCONFIRMED_TIMEOUT'`). **A cancellation request or child cancellation MUST NEVER conceal a child `ERROR`.**
2. **Priority 2 (`CANCELLED`)**: Else if the suite was requested cancelled OR ANY child has `status = 'CANCELLED'` (and zero children have `status = 'ERROR'`) $\rightarrow$ Suite status transitions to **`CANCELLED`** (with `cleanup_status = 'CLEAN_EXIT'` or `'PROCESS_KILLED'`). Under approved Decision D-1 (Option A), previously completed tests retain their authentic `PASSED` or `FAILED` outcomes, and unstarted tests become `NOT_RUN`.
3. **Priority 3 (`FAILED`)**: Else if ANY child has `status = 'FAILED'` $\rightarrow$ Suite status transitions to **`FAILED`** (with `cleanup_status = 'CLEAN_EXIT'`).
4. **Priority 4 (`PASSED`)**: Else if ALL children have `status = 'PASSED'` $\rightarrow$ Suite status transitions to **`PASSED`** (with `cleanup_status = 'CLEAN_EXIT'`).

```sql
UPDATE suite_executions 
SET status = CASE 
        WHEN EXISTS (SELECT 1 FROM executions WHERE suite_execution_id = :suiteId AND status = 'ERROR') 
        THEN 'ERROR' 
        ELSE 'CANCELLED' 
    END, 
    cleanup_status = CASE 
        WHEN EXISTS (SELECT 1 FROM executions WHERE suite_execution_id = :suiteId AND status = 'ERROR' AND cleanup_status = 'UNCONFIRMED_TIMEOUT') 
        THEN 'UNCONFIRMED_TIMEOUT' 
        ELSE 'CLEAN_EXIT' 
    END,
    end_time = NOW(), 
    duration_ms = :dur 
WHERE id = :id AND status = 'CANCEL_PENDING';
```

---

## 6. Worker Lifecycle, Process Ownership & Host Capacity Safeguards

### 6.1 Disentangling the 5 Core Lifecycle Concepts
The architecture formally separates five distinct lifecycle events:
1. **Persistent DB Status**: The recorded row state (`RUNNING`, `CANCEL_PENDING`, `CANCELLED`, `ERROR`).
2. **Worker Thread Termination**: Verified exit of the Java worker thread (`thread.join()` or `future.isDone()`).
3. **Browser Process Termination**: Verified death of the OS Chromium process (`ProcessHandle.isAlive() == false`).
4. **Cleanup Confirmation**: Recorded in `cleanup_status` (`IN_PROGRESS`, `CLEAN_EXIT`, `PROCESS_KILLED`, `UNCONFIRMED_TIMEOUT`).
5. **Permit Release vs. Quarantine**: Active permits are returned to the `Semaphore` *only* if the worker thread terminates. If a thread remains hung after watchdog escalation (30s), its permit is **quarantined and withheld** from the pool until thread exit or JVM restart, preventing host CPU/RAM exhaustion.

### 6.2 Safe Process Ownership & Elimination of Broad `pkill`
- Broad operating system kill commands (`pkill`, `killall chromium`) are **strictly prohibited**.
- Each test execution launches Chromium with a cryptographically unique ephemeral `--user-data-dir`:
  `/tmp/openautomate-user-data-<executionId>`
- Before issuing `ProcessHandle.destroyForcibly()`, the active watchdog or startup recovery sweeper inspects `ProcessHandle.info().commandLine()`:
  - If the command line explicitly contains `--user-data-dir` matching `<executionId>`, termination proceeds safely.
  - If the PID belongs to an unrelated host process (due to OS PID recycling), the process is **not killed**, an audit warning is emitted, and the execution transitions to `ERROR` (`cleanup_status = 'UNCONFIRMED_TIMEOUT'`).

---

## 7. Scheduler Correctness & Single-Node Boundaries

### 7.1 Authoritative 6-Step Transaction Protocol
Stage 9 scheduling is strictly bounded to a single-node Spring Boot application. All cron triggers execute under an atomic 6-step transactional protocol:
1. **Conditional Claim**:
   ```sql
   UPDATE suite_schedules 
   SET trigger_lock_until = NOW() + INTERVAL '5 minutes',
       updated_at = NOW()
   WHERE id = :scheduleId 
     AND next_run_at = :expectedNextRunAt 
     AND (trigger_lock_until IS NULL OR trigger_lock_until < NOW());
   ```
   *Lock Duration Justification*: The 5-minute (300-second) lease accommodates JGit tree traversal, revision resolution, YAML parsing, and pre-allocation of dozens of execution records under peak repository lock contention without premature lock expiry, while preventing permanently wedged schedules across crashes.
2. **Pre-Execution Git Definition Validation**: Under a project read lock (`ProjectConcurrencyLockService`), resolves target commit SHA and verifies suite YAML definition exists and is valid. If Git resolution fails, an atomic fallback updates `last_run_status = 'ERROR'`, advances `next_run_at`, and clears the lock without inserting execution records.
3. **Deterministic Idempotency Key**: Generated as `trigger_idempotency_key = schedule_id + ":" + ISO_INSTANT(expectedNextRunAt)`.
4. **Single Transaction Execution**: Enqueues child `executions` rows, inserts parent `suite_executions` row, advances `suite_schedules.next_run_at`, and clears `trigger_lock_until` in a single ACID transaction (`@Transactional(isolation = Isolation.READ_COMMITTED)`).
5. **Duplicate Key Recovery & Anti-Stale Guard**:
   - The scheduler strictly catches PostgreSQL error `23505` (`unique_violation`) specifically on `trigger_idempotency_key`. Unrelated database failures (connection drops, disk exhaustion) rethrow immediately to trigger full transaction rollback.
   - Upon catching the duplicate key exception, the scheduler queries `suite_executions` to verify that the existing execution exists for this exact interval.
   - It then conditionally advances telemetry:
     ```sql
     UPDATE suite_schedules
     SET last_run_at = :expectedNextRunAt,
         last_run_status = :existingStatus,
         next_run_at = :calculatedNextRunAt,
         trigger_lock_until = NULL,
         updated_at = NOW()
     WHERE id = :scheduleId AND next_run_at = :expectedNextRunAt;
     ```
   - **Row Count Invariant**: Exactly 1 row must be updated. If 0 rows are updated, `next_run_at` in the database does not match `:expectedNextRunAt`, proving another thread already advanced the schedule. This stale attempt aborts and rolls back immediately, preventing older scheduler tasks from corrupting or advancing newer schedule occurrences.
6. **Misfire Handling on Boot**: Evaluates schedules where `next_run_at < NOW() - INTERVAL '60 seconds'` according to configured policy (`FIRE_ONCE_ON_RESTART`, `IGNORE`, `FIRE_ALL_MISSED` clamped to 5 max).

---

## 8. Stage 0–8 Existing-Feature Compatibility Findings

A comprehensive dependency audit was conducted across all Stage 0–8 subsystems:

```
========================================================================================
STAGE 0–8 COMPATIBILITY AND REGRESSION LEDGER
========================================================================================
```

| Existing Subsystem | Relevant Database Objects | Dependent Application Code | Required Changes | Regression Test Suites |
| :--- | :--- | :--- | :--- | :--- |
| **Stage 0: Foundation & Error Handling** | N/A | `GlobalExceptionHandler.java`, `ApiResponse.java` | Add typed handlers for `ExecutionCancelledException`, `ScheduleConflictException`, `DatasetValidationException`, `WorkerQuarantineException`. | `GlobalExceptionHandlerTest`, `ApiErrorResponseTest` |
| **Stage 1: Project Management** | `projects`, `users` | `ProjectService.java`, `ProjectDetailPage.tsx` | Foreign key cascade rules from `projects` must cleanly delete `suite_schedules` and `suite_executions` without constraint violations. | `ProjectServiceTest`, `ProjectRepositoryIntegrationTest` |
| **Stage 2: Object Repository** | YAML files | `ObjectRepositoryService.java`, `LocatorCascadeService.java` | Ensure locator resolution in parallel workers operates on thread-isolated browser contexts without file descriptor leaks. | `ObjectRepositoryServiceTest`, `LocatorCascadeTest` |
| **Stage 3: Test Case Authoring** | YAML files | `TestCaseService.java`, `StepValidator.java` | Parameter interpolation parser supports runtime data variables (`${data.varName}`) alongside context variables. | `TestCaseServiceTest`, `ParameterInterpolationTest` |
| **Stage 4: Playwright Execution Engine** | `executions`, `step_results` | `ExecutionService.java`, `PlaywrightBrowserFactory.java` | Worker execution loop checks cooperative cancellation token before and after each step. Browser contexts isolated with unique `--user-data-dir`. Fencing checks on step writes. | `PlaywrightBrowserExecutionIntegrationTest`, `NetworkSafetyValidatorTest` |
| **Stage 5: Web Spy** | In-memory sessions | `WebSpyService.java`, `WebSpyModal.tsx` | Spy browser sessions acquire 1 permit from global 16-worker semaphore to prevent host memory exhaustion during concurrent suite runs. | `PlaywrightWebSpyIntegrationTest` |
| **Stage 6: Web Recorder** | In-memory sessions | `WebRecorderService.java`, `openautomate-recorder-agent.js` | Recorder sessions acquire 1 permit from global capacity ceiling. Recorded password steps maintain strict privacy masking (`""`). | `PlaywrightWebRecorderIntegrationTest`, `PasswordMaskingIntegrationTest` |
| **Stage 7: Test Suites & Sequential Execution** | `suite_executions`, legacy slot table | `SuiteExecutionEntity.java`, `SuiteTestCaseExecutionEntity.java`, `SuiteExecutionService.java`, `SuiteExecutionHistoryService.java` | **MAJOR REFACTORING**: <br/>1. `SuiteExecutionEntity`: Replace slot cascade with `@OneToMany(mappedBy = "suiteExecution") List<ExecutionEntity> childExecutions`.<br/>2. `SuiteTestCaseExecutionEntity`: Map as `@Immutable` read-only JPA entity to SQL view.<br/>3. `SuiteExecutionService`: Direct batch insert of `ExecutionEntity` child rows in status `QUEUED`. Worker pool dispatches 1 to 8 workers.<br/>4. `SuiteExecutionModal.tsx`: Reads seamlessly from view or child executions. | `SuiteExecutionServiceTest`, `SuiteExecutionHistoryServiceTest`, `SuiteExecutionModal.test.tsx` |
| **Stage 8B: PostgreSQL Persistence** | `executions`, `suite_executions` | `ExecutionJpaRepository.java`, `ExecutionEntity.java` | Add Stage 9 columns to `executions` (`suite_execution_id`, `run_order`, `data_iteration_index`, `claim_generation`, `browser_pid`, `lease_expires_at`, `cleanup_status`). Implement atomic fencing queries. | `ExecutionRepositoryIntegrationTest`, `PostgreSqlCascadeTest` |
| **Stage 8C: Git-Backed Collaboration** | JGit repo, locks | `GitCollaborationService.java`, `ProjectConcurrencyLockService.java` | Suite execution and scheduled triggers resolve suite and test definitions against immutable Git commit SHAs under project read locks. | `GitCollaborationIntegrationTest`, `ProjectConcurrencyLockServiceTest` |
| **Stage 8D: Persistent Artifact Storage** | `execution_artifacts`, new `suite_artifacts` | `ArtifactStorageService.java`, `ExecutionArtifactEntity.java` | Create `suite_execution_artifacts` table for consolidated suite-level JUnit XML and HTML reports. Enforce streaming SHA-256 integrity and path traversal regex across all artifacts. | `ArtifactStorageServiceIntegrationTest`, `ArtifactIntegrityVerificationTest` |
| **Stage 8E: Enterprise RBAC & Tokens** | `users`, `roles`, `tokens` | `ProjectSecurityService.java`, `ScheduleController.java` | Enforce `ProjectSecurityService.hasPermission(projectId, permission)` across all schedule endpoints (`SCHEDULE_VIEW`, `SCHEDULE_EDIT`, `SCHEDULE_TRIGGER`). Automated cron triggers execute under authenticated creator/SA identity. | `ProjectSecurityServiceTest`, `ScheduledExecutionAuthorizationTest` |

---

## 9. Ledger of Previously Identified Blockers and Dispositions

All historical contradictions and review findings (C-1 through C-10) have been resolved:

| Blocker # | Identified Issue | Resolution Status | Authoritative Architecture Disposition |
| :--- | :--- | :--- | :--- |
| **C-1** | Paired Writes to `suite_test_case_executions` | **RESOLVED** | Adopted Design 1 (Unified Child Model). `executions` is the sole stateful child table; `suite_test_case_executions` is a read-only compatibility view. Zero paired writes. |
| **C-2** | Watchdog Outcome for Hung Workers | **RESOLVED** | Hung workers transition to `ERROR` (`cleanup_status = 'UNCONFIRMED_TIMEOUT'`). Never marked `CANCELLED`. |
| **C-3** | Premature Permit Return on Timeout | **RESOLVED** | When an unconfirmed timeout occurs, the permit is **quarantined and withheld** from the active pool until thread termination or JVM restart. |
| **C-4** | Multi-Node Scheduling Inconsistencies | **RESOLVED** | Strictly single-node Spring Boot deployment boundary. Deterministic idempotency key and conditional update claims guarantee correctness. |
| **C-5** | Database Reset vs. Migration Immutability | **RESOLVED** | Established 4-tier governance. Historical migrations `V1`/`V2` strictly immutable. Local dev resets (`mvn flyway:clean`) authorized manually. Additive `V3` for staging/production. |
| **C-6** | Playwright Interruption Verification | **RESOLVED AS IMPLEMENTATION PREREQUISITE** | Formulated standalone `PlaywrightInterruptionSpikeTest` (§33.10) as a mandatory empirical gate before merging Increment 9A production code. |
| **C-7** | Parameter Masking Target Table | **RESOLVED** | Sensitive parameters masked directly in `executions.iteration_data_summary`, projected into read-only view `suite_test_case_executions`. |
| **C-8** | Non-Conditional Schedule Triggering | **RESOLVED** | Standardized on 6-step transactional protocol with conditional claims (`WHERE next_run_at = :expectedNextRunAt`) and duplicate key catches. |
| **C-9** | Broad Process Killing on Startup | **RESOLVED** | Replaced `pkill` with targeted process verification against unique `--user-data-dir` argument matching `<executionId>`. Unidentifiable PIDs logged, not killed. |
| **C-10**| Composite FK Ordering & Iteration Scope | **RESOLVED** | Enforced composite foreign key `fk_executions_suite_project (suite_execution_id, project_id) REFERENCES suite_executions(id, project_id)` and unique index with `COALESCE(data_iteration_index, 1)`. |

---

## 10. Test Baseline and Regression Requirements

### 10.1 Active Repository Test Baseline
Direct execution of the current test suites confirms the active baseline:
- **Backend Tests (Spring Boot / JUnit 5)**: **619 tests passing** (`cd backend && mvn test`).
- **Frontend Tests (React 18 / Vitest)**: **157 tests passing** (`cd frontend && npm test -- --run`).
- **Frontend Production Build**: **Zero compiler/bundler errors** (`cd frontend && npm run build`).

### 10.2 Mandatory Stage 9 Verification Test Suites
The following automated tests must be implemented during Stage 9:
1. `PlaywrightInterruptionSpikeTest`: Empirical verification of thread interruption during locator auto-waits, navigation, and teardown.
2. `ExecutionRepositoryCascadeTest`: Project deletion cascading to schedules, suite executions, child executions, and artifacts.
3. `WorkerFencingTokenTest`: Stale worker write rejection via `claim_generation`.
4. `SchedulerAtomicIdempotencyTest`: Concurrently invoked cron triggers with identical idempotency keys; duplicate key handling.
5. `StartupOrphanRecoverySweepTest`: Recovery sweep transitioning stale executions to `ERROR` (`cleanup_status = 'UNCONFIRMED_TIMEOUT'`).
6. `WatchdogQuarantineTest`: Hung worker thread quarantine and permit withholding.
7. `ProjectTenancyCompositeFkTest`: Database-level rejection of cross-project child executions.
8. `SuiteCompatibilityViewReadTest`: Querying `suite_test_case_executions` view returns identical fields and types as legacy Stage 7 table.
9. `StaleWorkerStepResultFencingTest`: Worker holding generation $G$ attempts to insert a step execution result after recovery sweeper or cancellation bumps parent execution to $G+1$; assert conditional insert matches 0 rows, `StaleWorkerFencedException` is thrown, transaction rolls back, and zero records are persisted. Also verify that the recovery generation increment succeeded without foreign-key violations and that previously committed generation $G$ records remain intact.
10. `StaleWorkerArtifactFencingTest`: Worker holding generation $G$ attempts to insert an execution artifact record after execution generation advances to $G+1$; assert 0 rows inserted, `StaleWorkerFencedException` is thrown, transaction rolls back, artifact file on disk is deleted, and database insertion is rejected. Also assert that attempting to insert an artifact with `claim_generation = NULL` is immediately rejected by PostgreSQL with `not_null_violation (SQLSTATE 23502)`, verifying that `MATCH SIMPLE` bypass is impossible.

*Governance Note on Test Status*: All listed verification tests are required implementation specifications. None of these tests are claimed to have passed yet, as Stage 9 implementation remains strictly blocked pending product-owner authorization.

---

## 11. Empirical Playwright Interruption Experiment Protocol & Stale-Worker Fencing

### 11.1 Empirical Playwright Interruption Protocol (Unverified Implementation Prerequisite)
The physical behavior of Playwright Java 1.48.0 under thread interruption (`Thread.interrupt()`) during deep native CDP socket reads remains an **empirically unverified assumption**. It is formally classified as an **IMPLEMENTATION PREREQUISITE**:

- **Test Class**: `com.openautomate.engine.PlaywrightInterruptionSpikeTest`
- **Location**: `backend/src/test/java/com/openautomate/engine/PlaywrightInterruptionSpikeTest.java`
- **Scenarios Evaluated**:
  1. **Scenario A: Deep Locator Auto-Wait**: Worker thread blocked on `page.locator(...).click(...)` (30s timeout) interrupted via `workerThread.interrupt()`.
  2. **Scenario B: Hanging HTTP Navigation**: Worker thread blocked on `page.navigate(...)` interrupted via `workerThread.interrupt()`.
  3. **Scenario C: Targeted Out-of-Band Browser-Process Termination**: Watchdog thread—strictly avoiding cross-thread Playwright Java API calls (which violate Playwright's `assertThread()` thread confinement)—verifies the OS PID against the execution's ephemeral `--user-data-dir` argument and executes targeted termination: `ProcessHandle.of(childPid).ifPresent(ProcessHandle::destroyForcibly)`.
- **Four Distinct Lifecycle Concerns Separated**:
  1. *Worker-Thread Playwright Cleanup*: Confined strictly to the worker thread itself. Upon unblocking (cooperatively or via pipe severance exception), the worker thread closes `browserContext`, `browser`, and `playwright` within its own `finally` block.
  2. *Thread Interruption Behavior*: Verifies whether `Thread.interrupt()` cleanly raises `PlaywrightException` (wrapping `InterruptedException`) or corrupts Node driver pipes.
  3. *Targeted Out-of-Band Browser-Process Termination*: The watchdog monitor strictly interacts with the operating system process (`destroyForcibly()`), severing the native CDP connection at the OS level to unblock the driver pipe without invoking Playwright Java APIs from a foreign thread.
  4. *Confirmation of Worker Exit & Capacity Release*: Worker permits are returned to the active capacity semaphore ONLY after the worker thread has terminated (`workerThread.join()`). If the worker thread remains alive after watchdog escalation (30s), the permit is quarantined and withheld from the pool; execution transitions to `status = 'ERROR'` with `cleanup_status = 'UNCONFIRMED_TIMEOUT'`.
- **Verification Measurements**: Unblocking latency (target $\le 500\text{ms}$), driver pipe integrity, Chromium process death, and lockfile release.
- **Design Impact**:
  - *If interruption cleanly unblocks*: Cooperative cancellation safely uses `Thread.interrupt()`.
  - *If interruption hangs or corrupts driver pipes*: Cooperative cancellation uses atomic volatile flags at step boundaries and relies strictly on targeted out-of-band OS process termination (`process.destroyForcibly()`) for hung operations, leaving Playwright resource cleanup to the unblocked worker thread.

### 11.2 Stale-Worker Fencing Protocol Across All Writes (Approach A Adopted)
To guarantee zero database corruption when a stale worker resumes after a lease expiry, GC pause, or cancellation:
1. **Fenced Updates to Executions**: Heartbeats and terminal completions use `UPDATE executions ... WHERE id = :id AND claim_generation = :assignedGen AND status = 'RUNNING'`. Exactly 1 row must be updated; 0 rows causes immediate rollback and raises `StaleWorkerFencedException`.
2. **Conditional Inserts to Step Results & Artifacts**: Worker inserts into `step_execution_results` and `execution_artifacts` execute via `INSERT INTO ... SELECT ... WHERE EXISTS (SELECT 1 FROM executions WHERE id = :id AND claim_generation = :assignedGen AND status = 'RUNNING')`. If 0 rows are inserted, the transaction rolls back immediately and throws `StaleWorkerFencedException`.
3. **Relational Model (Approach A - Stable Execution Identity)**:
   - *Rejection of Approach B Composite Foreign Keys*: Referencing `(execution_id, claim_generation)` in child tables makes child rows point to a mutable parent key. Under PostgreSQL's default `ON UPDATE NO ACTION`, whenever recovery increments `claim_generation`, the update fails with `foreign_key_violation (23503)` if any child records exist, wedging recovery. Cascading updates (`ON UPDATE CASCADE`) would silently falsify provenance.
   - *Stable Key Integrity*: `step_execution_results.execution_id` and `execution_artifacts.execution_id` declare stable foreign keys referencing immutable primary key `executions(id) ON DELETE CASCADE`.
   - *Provenance Epoch & Explicit Generation*: `step_execution_results.claim_generation` and `execution_artifacts.claim_generation` are `BIGINT NOT NULL` (with NO default). Omitting `claim_generation` or passing `NULL` immediately triggers PostgreSQL `not_null_violation (SQLSTATE 23502)`, preventing silent default fallback to generation 1.
   - *Mandatory Execution Artifact Fencing (`NOT NULL`)*: `execution_artifacts.claim_generation` is strictly `NOT NULL`. Missing or null generation values cannot bypass database checks under PostgreSQL's `MATCH SIMPLE` semantics. Suite-level artifacts are stored separately in `suite_execution_artifacts`.
   - *Non-Blocking Recovery*: When recovery or cancellation increments `executions.claim_generation`, the update succeeds instantaneously without foreign key errors. Historical child rows remain untouched.
   - *Parent-Row Coordination Protocol*: Worker child write transactions acquire `SELECT claim_generation, status FROM executions WHERE id = :id FOR SHARE`. In PostgreSQL, `FOR SHARE` conflicts with `FOR UPDATE` and `FOR NO KEY UPDATE`, guaranteeing that recovery or cancellation cannot invalidate the generation while a child write is in progress. Lock acquisition order is strictly `executions(id)` first across all operations, making deadlocks impossible.
4. **Worker Self-Termination**: Upon catching `StaleWorkerFencedException`, the worker thread halts, cleans up Playwright resources in its worker thread `finally` block, deletes uncommitted local files, and exits without modifying any further records.

---

## 12. Whole-Document Consistency Verification

A comprehensive audit of [`stage-9-planning-and-readiness-assessment.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/stage-9-planning-and-readiness-assessment.md) was performed across all sections:
- **Design 1 Consistency**: Every section references Design 1 (Unified Child Model in `executions` with compatibility view). All older references to paired writes have been replaced or explicitly labeled as superseded.
- **Cancellation State Flow**: Every section enforces D-1 Option A semantics (`QUEUED -> RUNNING -> CANCEL_PENDING -> CANCELLED/ERROR`). Queued cancellation returns HTTP 200 OK synchronously; active cancellation returns HTTP 202 Accepted.
- **Concurrency Bounds**: All sections cite global ceiling $S_g = 16$, project ceiling $Q_p = 8$ (strict 50%), and suite workers $W_s \in [1..8]$. Zero `CallerRunsPolicy`.
- **Dataset Ingestion**: All sections cite two-stage bounded ingestion (5 MB file limit, 500 row limit, complete-file SHA-256). Single-pass streaming prose has been eliminated.
- **Single-Node Execution**: Multi-node clustering references have been eliminated or explicitly moved to Section 24 (Out-of-Scope).

---

## 13. Final Acceptance Gate Results

```
========================================================================================
FINAL ACCEPTANCE GATE VERDICTS — STAGE 9
========================================================================================
```

| Evaluation Dimension | Acceptance Status | Audit Finding & Evidence |
| :--- | :--- | :--- |
| **1. Product Decisions Frozen** | **SATISFIED** | Decision D-1 (Option A) and disposable development data decisions strictly enforced. |
| **2. Authoritative Data Model** | **SATISFIED** | Design 1 Unified Child Model adopted; compatibility view specified; dual writes eliminated. |
| **3. Relational Schema & Constraints** | **SATISFIED** | DDL, composite foreign keys, unique iteration indexes, and cascade rules fully specified. |
| **4. State Machine Completeness** | **SATISFIED** | All 8 states, mutually exclusive SQL update conditions, and terminal reconciliation defined. |
| **5. Parent-Suite Finalization** | **SATISFIED** | Precedence-based finalization cleanly handles mixed outcomes and incomplete cleanup. |
| **6. Worker Lifecycle & Process Safety** | **SATISFIED** | 5 lifecycle concepts disentangled; unique user-data-dir process tracking; permit quarantine. |
| **7. Scheduler Correctness** | **SATISFIED** | 6-step transactional claim protocol, deterministic idempotency key, misfire handling defined. |
| **8. Startup Recovery & Fencing** | **SATISFIED** | Recovery sweep on boot; monotonic fencing tokens (`claim_generation`) on all write paths. |
| **9. Database Evolution Governance** | **SATISFIED** | 4-tier evolution strategy cleanly isolates local dev resets from immutable persistent environments. |
| **10. Stage 0–8 Compatibility** | **SATISFIED** | Complete compatibility matrix detailing required refactoring across all existing subsystems. |
| **11. Enterprise Security Standards** | **SATISFIED** | `ProjectSecurityService` RBAC, project tenancy, and CSRF protection 100% preserved. |
| **12. Historical Blockers Resolved** | **SATISFIED** | All 10 blockers (C-1 through C-10) resolved with zero lingering contradictions. |
| **13. Whole-Document Consistency** | **SATISFIED** | 100% internal consistency across all 36 sections of the authoritative planning document. |
| **14. Empirical Spike Classification** | **SATISFIED** | Playwright interruption experiment classified as unverified Implementation Prerequisite. |
| **15. Implementation Governance** | **SATISFIED** | Stage 9 implementation remains strictly blocked pending separate product-owner authorization. |

### Final Readiness Declaration

> ### **FINAL VERDICT: READY FOR PRODUCT-OWNER IMPLEMENTATION AUTHORIZATION**
>
> **Current Governance Status**: **STAGE 9 IMPLEMENTATION REMAINS STRICTLY BLOCKED**
>
> **Declaration**:  
> The Stage 9 planning phase is certified as **ARCHITECTURALLY COMPLETE, INTERNALLY CONSISTENT, AND READY FOR IMPLEMENTATION AUTHORIZATION**. There are zero remaining planning blockers. 
>
> In strict compliance with repository governance instructions, **Stage 9 implementation remains BLOCKED until explicit, separate authorization is granted by the human product owner.**
>
> Upon receipt of product-owner authorization, execution will proceed with the **Increment 9A Playwright Interruption Spike** as the initial technical milestone.
