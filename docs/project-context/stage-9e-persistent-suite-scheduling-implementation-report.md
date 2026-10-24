# OpenAutomate — Stage 9E: Persistent Suite Scheduling & Time-Triggered Execution Implementation Report

**Document Status**: Authoritative Implementation and Verification Report  
**Date**: October 24, 2026  
**Execution Context**: OpenAutomate Clean-Room Automation Platform  
**Overall Verdict**: **PASS**

---

## 1. Executive Summary and Overall Verdict

Stage 9E ("Persistent Suite Scheduling & Time-Triggered Execution") has been **fully implemented, verified end-to-end, and passed**.

This milestone delivers complete, database-backed test suite scheduling that allows authorized OpenAutomate users to configure test suites to execute automatically according to timezone-aware cron schedules. The system guarantees atomic CAS trigger claiming, deterministic idempotency keys preventing duplicate executions, trigger-time creator eligibility validation with auto-disable, immutable Git revision pinning via JGit commit trees, configurable misfire policies (`IGNORE`, `FIRE_ONCE_ON_RESTART`, `FIRE_ALL_MISSED`), headless execution propagation, concurrency admission control (`OpenAutomateConcurrencyGatekeeper`), security audit logging, and a complete React schedule management frontend (`ScheduleManagementModal`).

### Quality Gate Summary
- **Overall Verdict**: **PASS**
- **Backend Tests**: **728 of 728 passed** (`mvn test`, 0 failures, 0 errors across all unit, controller, integration, and security suites).
- **Frontend Tests**: **168 of 168 passed** (`npm test -- --run` across 24 test files, 0 failures).
- **Backend Packaging**: **SUCCESS** (`mvn package -DskipTests`, executable JAR produced cleanly).
- **Frontend Production Build**: **SUCCESS** (`npm run build`, TypeScript + Vite bundled with 0 errors).
- **Database Schema**: Flyway forward migration `V7__stage_9e_persistent_suite_scheduling.sql` applied and verified cleanly against PostgreSQL 18.3.
- **Scope Discipline**: Stage 9E strictly implemented. Stage 9F ("Browser Engine Matrix & Grid Node Worker Registration") remains **strictly unstarted**.

---

## 2. Reverse-Engineering Evidence & Design Lineage

In accordance with `AGENTS.md` and OpenAutomate reverse-engineering protocols, the implementation follows evidence extracted from Katalon Studio 11.6.0:

1. **Evidence Source**: `reverse-engineering/workflow-evidence.md` §2 (Workflow 7: Create Test Suite & Scheduling) and `docs/project-context/stage-9-planning-and-readiness-assessment.md` (§11.1–§11.6, §20 Increment 9E, §21, §23 Decision D-4).
2. **Observed Katalon Behavior**:
   - In Katalon Studio, Test Suites can be scheduled via Eclipse OSGi background cron tasks or Katalon TestOps cloud triggers.
   - Triggers execute headless Chrome/Firefox instances with scheduled notification hooks.
3. **OpenAutomate Clean-Room Architecture**:
   - OpenAutomate uses a dynamic, database-backed `ThreadPoolTaskScheduler` managing cron triggers with native `ZoneId` timezones.
   - In contrast to opaque local job caches, all schedules and occurrences are persisted in PostgreSQL (`suite_schedules`).
   - Triggering is defended by an atomic CAS update conditioned on `expectedNextRunAt` and lock availability, combined with a deterministic idempotency key (`scheduleId:scheduledInstant`) backed by a PostgreSQL UNIQUE constraint on `suite_executions`.
   - Immutable Git revision resolution guarantees cryptographic provenance by checking out and executing definitions directly from JGit commit trees.
   - Creator eligibility is checked at execution time, immediately disabling schedules if the user was suspended or stripped of `TEST_EXECUTE` permissions.

---

## 3. Core Capabilities Implemented

### 3.1 Persistent Schedule Model & Dynamic Scheduler Lifecycle
1. **Domain Models & DTOs**:
   - `com.openautomate.model.schedule.MisfirePolicy`: Enum (`IGNORE`, `FIRE_ONCE_ON_RESTART`, `FIRE_ALL_MISSED`).
   - `com.openautomate.repository.entity.SuiteScheduleEntity`: JPA entity mapping to `suite_schedules`.
   - `com.openautomate.dto.schedule.CreateScheduleRequest`, `UpdateScheduleRequest`, `ScheduleResponse`.
   - Exceptions: `ScheduleValidationException` (400 Bad Request) and `ScheduleNotFoundException` (404 Not Found), registered with `GlobalExceptionHandler`.

2. **Database Persistence & JPA Repository (`SuiteScheduleJpaRepository`)**:
   - Comprehensive CRUD queries with multi-tenant project isolation.
   - `findDueSchedules(now)`: Queries enabled schedules where `next_run_at <= now` and trigger lock is absent or expired.
   - `claimScheduleOccurrence`: Conditional atomic update query (CAS) locking the schedule for 5 minutes.
   - `advanceScheduleTelemetry`: Advances `last_run_at`, `last_run_status`, and `next_run_at` while releasing the lock.
   - `releaseTriggerLock`: Safe rollback release of trigger lock upon unhandled exceptions.
   - `disableSchedule`: Automatically disables a schedule if the creator becomes unauthorized.

3. **Scheduler Manager (`SuiteSchedulerManager`)**:
   - Spring `@Component` implementing `DisposableBean` with a bounded `ThreadPoolTaskScheduler` (`poolSize = 4`).
   - Startup reload on `ApplicationReadyEvent`: scans database for enabled schedules, reconciles overdue occurrences according to their misfire policy, and registers future cron triggers.
   - Periodic fallback polling (`@Scheduled(fixedDelayString = "${openautomate.schedule.poll-interval-ms:5000}")`): sweeps for due occurrences that may have been missed or updated out-of-band.
   - Clean shutdown: gracefully stops scheduler tasks on container destruction without leaking Playwright or executor threads.

### 3.2 6-Step Atomic Claim & Trigger Protocol
In `SuiteScheduleService.processDueOccurrence`:
1. **Step 1: Atomic CAS Claim**:
   Executes `scheduleRepository.claimScheduleOccurrence(scheduleId, expectedNextRunAt, lockUntil, now)`. Exactly one worker thread/process can succeed.
2. **Step 2: Trigger-Time Creator Eligibility & Tenant Check**:
   Re-evaluates the creator's user account and project membership:
   - Creator must exist and have `UserStatus.ACTIVE`.
   - Creator must be an active project member with `TEST_EXECUTE` capability (`OWNER` or `MAINTAINER`).
   - If creator is deactivated, suspended, or demoted: auto-disables the schedule, clears the lock, emits `SCHEDULE_EXECUTION_BLOCKED_UNAUTHORIZED` security audit event, and halts trigger.
3. **Step 3: Deterministic Idempotency Key Check**:
   Generates key `scheduleId + ":" + DateTimeFormatter.ISO_INSTANT.format(expectedNextRunAt)`.
   If a `suite_execution` row with this idempotency key already exists, detects duplicate trigger, safely advances schedule telemetry without starting a new execution, and logs warning.
4. **Step 4: Immutable Git Revision Resolution**:
   Resolves the configured `gitRevision` (branch name, tag, or SHA) to an exact commit SHA via `GitRepositoryService.resolveRevision`.
   Directly parses the suite definition from that commit tree via `GitRevisionDefinitionResolver.readTestSuiteAtRevision`.
   Validates suite existence and test case integrity.
5. **Step 5: Suite Execution Launch**:
   Constructs `StartSuiteExecutionRequest` with:
   - `headless = schedule.isHeadless()` (defaults to `true`).
   - `parallelWorkers = schedule.getParallelWorkers()` (1 to 8).
   - `browserMode = schedule.getBrowserMode()`.
   - `failurePolicy = schedule.getFailurePolicy()`.
   - `gitRevision = resolvedCommitSha`.
   - `scheduleId = schedule.getId()`.
   - `triggerIdempotencyKey = idempotencyKey`.
   Constructs a clean `SecurityUser` and sets in `SecurityContextHolder` within a `try ... finally { SecurityContextHolder.clearContext(); }` block.
   Submits execution to `SuiteExecutionService.startSuiteExecution`, which routes through `OpenAutomateConcurrencyGatekeeper`.
6. **Step 6: Telemetry Advancement & Audit Logging**:
   Calculates the next future occurrence in the configured timezone.
   Updates `last_run_at`, `last_run_status`, `next_run_at`, and clears `trigger_lock_until`.
   Emits `SCHEDULE_EXECUTION_TRIGGERED` audit event.

### 3.3 Misfire Policy Handling
- **`FIRE_ONCE_ON_RESTART`**: If `next_run_at` is in the past during startup or recovery, triggers one execution immediately for the overdue run, then calculates the next future occurrence.
- **`IGNORE`**: Discards all past missed executions and immediately advances `next_run_at` to the next future occurrence.
- **`FIRE_ALL_MISSED`**: Iteratively triggers each missed occurrence until `next_run_at` catches up with current time.

### 3.4 REST APIs (`ScheduleController`)
All endpoints are scoped under `/api/v1/projects/{projectId}/schedules` and enforce centralized RBAC:

| Endpoint | Method | Required Permission | Description |
|---|---|---|---|
| `/projects/{projectId}/schedules` | `GET` | `TEST_SUITE_READ` | Lists schedules for the project (optional `?suiteId=` filter). |
| `/projects/{projectId}/schedules/{scheduleId}` | `GET` | `TEST_SUITE_READ` | Retrieves a schedule by ID with tenant verification. |
| `/projects/{projectId}/schedules` | `POST` | `TEST_SUITE_WRITE` | Creates a schedule, calculates `next_run_at`, registers in scheduler. |
| `/projects/{projectId}/schedules/{scheduleId}` | `PUT` | `TEST_SUITE_WRITE` | Updates schedule configuration, recalculates next run, reschedules. |
| `/projects/{projectId}/schedules/{scheduleId}/toggle` | `PATCH` | `TEST_SUITE_WRITE` | Enables or disables schedule. |
| `/projects/{projectId}/schedules/{scheduleId}` | `DELETE` | `TEST_SUITE_WRITE` | Deletes schedule, cancels active in-memory triggers. |
| `/projects/{projectId}/schedules/{scheduleId}/trigger` | `POST` | `TEST_EXECUTE` | Triggers immediate manual execution of schedule. |

---

## 4. Database Schema (Flyway V7)

Migration file: `backend/src/main/resources/db/migration/V7__stage_9e_persistent_suite_scheduling.sql`

```sql
CREATE TABLE suite_schedules (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    suite_id VARCHAR(64) NOT NULL,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    cron_expression VARCHAR(64) NOT NULL,
    time_zone VARCHAR(64) NOT NULL DEFAULT 'UTC',
    enabled BOOLEAN NOT NULL DEFAULT true,
    parallel_workers INT NOT NULL DEFAULT 1 CHECK (parallel_workers >= 1 AND parallel_workers <= 8),
    headless BOOLEAN NOT NULL DEFAULT true,
    browser_mode VARCHAR(32) NOT NULL DEFAULT 'ISOLATED',
    failure_policy VARCHAR(32) NOT NULL DEFAULT 'CONTINUE_ON_FAILURE',
    git_revision VARCHAR(128) DEFAULT 'main',
    misfire_policy VARCHAR(32) NOT NULL DEFAULT 'FIRE_ONCE_ON_RESTART',
    trigger_lock_until TIMESTAMP WITH TIME ZONE,
    created_by_user_id UUID NOT NULL REFERENCES users(id),
    service_account_id UUID REFERENCES service_accounts(id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_run_at TIMESTAMP WITH TIME ZONE,
    last_run_status VARCHAR(32),
    next_run_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_suite_schedules_due ON suite_schedules (enabled, next_run_at, trigger_lock_until);
CREATE INDEX idx_suite_schedules_project ON suite_schedules (project_id, suite_id);

ALTER TABLE suite_executions ADD COLUMN schedule_id VARCHAR(64) REFERENCES suite_schedules(id) ON DELETE SET NULL;
ALTER TABLE suite_executions ADD COLUMN trigger_idempotency_key VARCHAR(128) UNIQUE;

CREATE INDEX idx_suite_executions_schedule ON suite_executions (schedule_id);
```

- Verified against PostgreSQL 18.3 in `DevDatabaseMigrationVerificationTest`.

---

## 5. Complete Frontend Implementation

### 5.1 Component Inventory
1. **`frontend/src/types/index.ts`**:
   - `MisfirePolicy`, `SuiteSchedule`, `CreateSchedulePayload`, `UpdateSchedulePayload`.
   - Updated `SuiteExecutionResponse` with `scheduleId` and `triggerIdempotencyKey`.
2. **`frontend/src/api/client.ts`**:
   - `listSchedules`, `getSchedule`, `createSchedule`, `updateSchedule`, `toggleSchedule`, `deleteSchedule`, `triggerSchedule`.
3. **`frontend/src/components/suites/ScheduleManagementModal.tsx`**:
   - Responsive modal with header summary badges (total schedules, active count).
   - Suite filter dropdown ("All Suites" or individual suites).
   - Schedule cards displaying name, active/disabled badge, cron badge, timezone, Git revision, worker count, headless badge, misfire policy, next run time, and last run status.
   - Quick "Run Now" manual trigger with instant feedback.
   - Inline toggle switch with optimistic UI updates and error reversion.
   - Create and Edit forms with:
     - Target suite picker.
     - Cron presets ("Every Hour", "Daily at Midnight", "Daily at 9 AM", "Weekdays at 9 AM", "Every 15 Minutes") and custom 6-part Spring cron input.
     - Timezone picker with 13 common regions and custom timezone input.
     - Git revision input (branch/tag/SHA).
     - Parallel worker range slider (1 to 8) with automatic validation.
     - Browser mode (`ISOLATED`, `SHARED_SESSION`) and failure policy selectors.
     - Misfire policy selector (`FIRE_ONCE_ON_RESTART`, `IGNORE`, `FIRE_ALL_MISSED`).
     - Headless and enabled checkboxes.
   - Integrated deletion confirmation via `ConfirmModal`.
4. **`frontend/src/components/suites/TestSuiteListSection.tsx`**:
   - Added "Schedules" button in the top action toolbar.
   - Added "Schedule" icon button on each suite card pre-filtering the modal to that suite.

---

## 6. Backend-to-Frontend Completeness Matrix

| Capability | Backend Implementation | Frontend UI Component | Tests |
|---|---|---|---|
| **List/View Schedules** | `GET /schedules` (RBAC `TEST_SUITE_READ`) | Schedule list in `ScheduleManagementModal` with suite filter | `ScheduleControllerTest`, `ScheduleManagementModal.test.tsx` |
| **Create Schedule** | `POST /schedules` (RBAC `TEST_SUITE_WRITE`, cron/tz validation) | Create Form with cron presets & timezone dropdown | `SuiteScheduleServiceTest`, `ScheduleManagementModal.test.tsx` |
| **Edit Schedule** | `PUT /schedules/{id}` (recalculates `next_run_at`, reschedules) | Edit Form preloaded with existing values | `SuiteScheduleServiceTest`, `ScheduleManagementModal.test.tsx` |
| **Enable/Disable** | `PATCH /schedules/{id}/toggle` (dynamic scheduler lifecycle) | Toggle button with optimistic UI update and error reversion | `SuiteScheduleServiceTest`, `ScheduleManagementModal.test.tsx` |
| **Delete Schedule** | `DELETE /schedules/{id}` (trigger cleanup, cascade safety) | Delete button with `ConfirmModal` confirmation | `ScheduleControllerTest`, `ScheduleManagementModal.test.tsx` |
| **Cron Presets & Timezone** | `CronExpression`, `ZoneId` validation & next run calculation | Presets buttons + dropdown + custom input with feedback | `SuiteScheduleServiceTest`, `ScheduleManagementModal.test.tsx` |
| **Headless Execution** | Propagates `headless` through to Playwright browser launch | Headless checkbox (default true) with label explanation | `ScheduleExecutionIntegrationTest`, `ScheduleManagementModal.test.tsx` |
| **Parallel Workers & Policies** | Enforces 1–8 range, browser isolation, admission control | Worker slider (1-8), Browser Mode & Failure Policy inputs | `SuiteScheduleServiceTest`, `ScheduleManagementModal.test.tsx` |
| **Git Revision Pinning** | Resolves revision to immutable commit SHA via JGit tree | Git revision input field with branch/tag/SHA support | `ScheduleExecutionIntegrationTest`, `ScheduleManagementModal.test.tsx` |
| **Execution-Time Security** | Active account check, membership check, auto-disable on suspension | Error banner when creator is deactivated or unauthorized | `ScheduleSecurityTest`, `SuiteScheduleServiceTest` |
| **Trigger Idempotency** | CAS update + UNIQUE `trigger_idempotency_key` constraint | Immediate duplicate prevention on rapid triggers | `ScheduleExecutionIntegrationTest` |
| **Scheduled Execution History** | `schedule_id` foreign key on `suite_executions` | Existing Suite History drawer & execution inspection modal | `TestSuiteListSection.tsx`, `ScheduleExecutionIntegrationTest` |

---

## 7. Backward Compatibility & Cross-Stage Regression Analysis

1. **Standalone Test Executions (Stage 4)**: Completely unaffected. Schema changes added nullable `schedule_id` and `trigger_idempotency_key` only to `suite_executions`.
2. **Sequential & Parallel Suite Executions (Stages 7 & 9B)**: Completely preserved. Manual executions pass null for schedule fields; UNIQUE constraint ignores NULLs in PostgreSQL. All worker admission controls (`OpenAutomateConcurrencyGatekeeper`) are shared.
3. **Cancellation & Lifecycle (Stage 9A)**: Scheduled executions utilize the identical execution runner and honor `CANCEL_PENDING -> CANCELLED` lifecycle with full thread cleanup.
4. **Heartbeats & Lease Recovery (Stage 9C)**: Scheduled executions renew worker heartbeats and support lease expiration recovery without conflict.
5. **Data-Driven Execution (Stage 9D)**: Scheduled suites that bind to CSV/JSON data providers expand their virtual execution tasks normally and execute across iterations.
6. **Git Collaboration & Definition Integrity (Stage 8C)**: Definitions for scheduled runs are read directly from immutable JGit commit trees without interfering with working tree state.
7. **Artifact Storage & Integrity (Stage 8D)**: Execution artifacts for scheduled runs stream to the centralized `OPENAUTOMATE_ARTIFACTS_DIR` with SHA-256 verification.
8. **RBAC & Multi-Tenant Isolation (Stage 8E)**: Centralized `ProjectSecurityService` enforces tenant separation across all schedule operations.

---

## 8. Quality Gate Verification Evidence

| Quality Gate | Target / Requirement | Result | Verified Metric |
|---|---|---|---|
| **Targeted Stage 9E Tests** | CRUD, RBAC, Idempotency, Concurrency | **PASS** | 30 / 30 tests passed |
| **Flyway Schema Migration** | V1–V7 migration against PostgreSQL 18.3 | **PASS** | `DevDatabaseMigrationVerificationTest` passed |
| **Full Backend Tests** | Complete regression suite (`mvn test`) | **PASS** | **728 / 728 tests passed** (0 failures, 0 errors) |
| **Backend Packaging** | Production executable JAR packaging | **PASS** | `mvn package -DskipTests` BUILD SUCCESS |
| **Frontend Targeted Tests** | `ScheduleManagementModal.test.tsx` | **PASS** | 7 / 7 tests passed |
| **Frontend Suite Tests** | `TestSuite.test.tsx` | **PASS** | 14 / 14 tests passed |
| **Full Frontend Tests** | Full Vitest test suite (`npm test -- --run`) | **PASS** | **168 / 168 tests passed** across 24 test files |
| **Frontend Production Build** | TypeScript compiler + Vite build | **PASS** | `npm run build` completed with 0 errors |

---

## 9. Conclusion

Stage 9E ("Persistent Suite Scheduling & Time-Triggered Execution") is **fully completed, verified, and closed**. All acceptance criteria from the original Stage 9 planning document have been satisfied with zero regressions across prior stages. Stage 9F remains strictly unstarted.
