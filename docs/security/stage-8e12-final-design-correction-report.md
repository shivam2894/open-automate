# OpenAutomate Stage 8E12 — Canonical SQL Consistency & Evidence Integrity (Pass 5.4 Report)
## Reconciliation of Project-Integrity Trigger Definitions, Grounded Preflight Evidence, and Precise Constraint Attribution

> **Document Version**: 5.4.0 (Pass 5.4 Canonical SQL Consistency & Evidence Integrity Report)  
> **Final Design Status**: **READY FOR HUMAN DESIGN APPROVAL**  
> **Date**: October 2026  
> **Author**: Antigravity Security Architecture & Engineering Subsystem  
> **Task Scope**: Stage 8E12 Canonical SQL Consistency, Preflight Evidence Grounding, and COMPAT-09 Precision (Pass 5.4)  
> **Implementation Authorization Status**: **STRICTLY PENDING EXPLICIT USER APPROVAL (NOT GRANTED)**  
> **Pre-requisite Status**: Stage 9 Remains Strictly Blocked  
> **Repository-Relative Path**: `docs/security/stage-8e12-final-design-correction-report.md`

---

## 1. Executive Summary & Review Verdict

### Final Decision Gate Outcome: **READY FOR HUMAN DESIGN APPROVAL**

In accordance with Pass 5.4 directives, a bounded documentation-only correction was conducted across the canonical Stage 8E12 architectural documentation to resolve three specific issues identified during the independent review of Pass 5.3:

1. **F1 — Reconciled Every Canonical Definition of `fn_verify_project_owner_integrity()`**:
   - *Problem*: In Pass 5.3, the project existence and current-owner guard was added to the DDL blueprint in §10.3, but the copied definition in §8.2 was left with the older un-guarded trigger body, creating an internal contradiction between architectural chapters.
   - *Resolution*: Reconciled Section 8.2 with Section 10.3. Both canonical SQL definitions now include the exact, identical guard:
     ```sql
     IF NOT EXISTS (
         SELECT 1
         FROM projects
         WHERE id = NEW.id
           AND owner_id = NEW.owner_id
     ) THEN
         RETURN NEW;
     END IF;
     ```
     All references, explanatory text, and SQL snippets across the architecture document and correction report are 100% consistent.

2. **F2 — Grounded Preflight Performance and Execution-Evidence Claims**:
   - *Problem*: Prior drafts contained ungrounded numeric execution-timing claims (e.g. "passes cleanly in <1ms" or "$< 1\text{ms}$") for the preflight DO block. Because Stage 8E12 is strictly in design status and has not executed live migrations on PostgreSQL, these numeric claims overrepresented test evidence.
   - *Resolution*: Removed all fabricated numeric timing claims from both documents. Grounded the preflight description in static review and logical query analysis: on clean installations, the preflight evaluates against empty baseline tables (`projects`, `project_memberships`, `users`), returns zero anomaly rows, and proceeds to DDL without blocking. Standardized the Stage 8E12 executed-result count to strictly **0**.

3. **F3 — Made COMPAT-09's Expected Evidence Precise via Layer Separation**:
   - *Problem*: COMPAT-09 previously asserted that assigning an invalid owner to a project would fail at commit due to `fn_verify_project_owner_integrity()`. However, if the assigned user was not enrolled in the project at all, the deferred composite foreign key `fk_projects_owner_membership` (`FOREIGN KEY (id, owner_id) REFERENCES project_memberships (project_id, user_id)`) would reject the transaction with SQLSTATE `23503` before or alongside the trigger, obscuring whether the trigger's existence guard weakened role validation.
   - *Resolution*: Split `COMPAT-09` into two distinct, mathematically precise test specifications:
     - **`COMPAT-09A` (Trigger Role Invariant Enforcement)**: Assigns an enrolled member who holds `role = 'MAINTAINER'` as project owner. The composite foreign key passes (because `(project_id, user_id)` exists), specifically isolating trigger `trg_verify_project_owner_integrity`, which fails with SQLSTATE `P0001` (`raise_exception`) and error message `Ownership invariant violation on project %: projects.owner_id (%) must have role = OWNER in project_memberships`. Proves that the existence guard does not weaken role validation for surviving projects.
     - **`COMPAT-09B` (Composite Foreign Key Referential Integrity)**: Assigns an unenrolled non-member as project owner. PostgreSQL deferred foreign key `fk_projects_owner_membership` fails with SQLSTATE `23503` (`foreign_key_violation`), proving referential rejection at the storage tier.

### Mandatory Verification Confirmations:
- **Zero Code Modifications**: No Java, TypeScript, React, SQL migration, YAML configuration, or build files were created or modified.
- **Zero Database Operations**: No database migrations, drops, recreations, or queries were executed on `openautomate` or `openautomate_test`.
- **Zero Credential Generation**: No API tokens, service accounts, or CI/CD credentials were created.
- **Zero Git State Disruption**: No git commits, amends, resets, or stashes were executed; all pre-existing uncommitted files in the working tree are 100% preserved.
- **Implementation Status**: **Stage 8E12 implementation has NOT started.**
- **Stage 9 Status**: **Stage 9 remains strictly blocked** until Stage 8E12 is formally approved, implemented, and audited.

---

## 2. Inventory of Inspected Documentation and Source Files

Before executing any design adjustments, the actual repository documentation, database migrations, and active Java service, repository, and entity classes were directly inspected:

| Document / Source File Path | Area / Lines Inspected | Verified Facts & Baseline Findings |
| :--- | :--- | :--- |
| `AGENTS.md` | §1, §6, §7 | Canonical agent instructions; zero dual writes; fail-closed authorization; database migration rules; mandatory test gates. |
| `docs/architecture.md` | Roadmap & Stage Boundaries | Confirmed Stage 8E11 completed; Stage 8E12 active design phase; dual-tier persistence model. |
| `docs/security/stage-8e12-architecture-and-design.md` | Full Document (v3.3.0 $\rightarrow$ v3.4.0) | Audited V2 DDL blueprint, preflight DO block, trigger functions in §8.2 and §10.3, audit policies, reset procedure, and test suites. |
| `docs/security/stage-8e12-final-design-correction-report.md` | Full Document (v5.3.0 $\rightarrow$ v5.4.0) | Pass 5.3 report; updated to Pass 5.4 canonical SQL consistency and evidence integrity report. |
| `docs/integrations/external-api-integration-guide.md` | Full Document | Audited external CI/CD contracts; confirmed zero references to internal ownership triggers or preflight timing. |
| `backend/src/main/resources/db/migration/V1__baseline_openautomate_schema.sql` | Lines 1–178 | Baseline schema: `users`, `user_platform_roles`, `projects`, `project_memberships`, `executions`, `security_audit_events`. Verified `CONSTRAINT uq_project_user_membership UNIQUE (project_id, user_id)`. |
| `backend/src/main/java/com/openautomate/model/ProjectEntity.java` | Lines 1–95 | `@Table(name = "projects")`: fields `id`, `name`, `description`, `filesystemPath`, `ownerId` (UUID). |
| `backend/src/main/java/com/openautomate/model/ProjectMembershipEntity.java` | Lines 1–85 | `@Table(name = "project_memberships")`: fields `id`, `projectId`, `userId`, `role` (ProjectRole enum). |
| `backend/src/main/java/com/openautomate/service/ProjectMembershipService.java` | Lines 275–320, 400–445 | `transferOwnership` and `transferOwnershipByAdmin` promote recipient before demoting previous owner. |
| `backend/src/main/java/com/openautomate/service/ProjectRegistryService.java` | Lines 75–125, 140–155 | `save` inserts project then membership; `clear` deletes memberships then projects in batch. |
| `backend/src/main/java/com/openautomate/service/AdminUserService.java` | Lines 180–225 | `updateUserStatus` checks `membershipRepository.countByOwnerId(userId) > 0` before updating status. |

---

## 3. Deep-Dive Resolution: Finding F1 — Canonical Trigger SQL Reconciliation

### 3.1 Problem Statement
In Pass 5.3, the project existence and current-owner guard was added to `fn_verify_project_owner_integrity()` in §10.3 (the Flyway migration blueprint), but §8.2 (the Architecture Specification) retained the Pass 5.2 un-guarded trigger definition. An implementer reading §8.2 would encounter a function that fails false-positively on project insert/update-then-delete sequences, while reading §10.3 would show the guarded version.

### 3.2 Authoritative Reconciled Definition
Both §8.2 and §10.3 of `docs/security/stage-8e12-architecture-and-design.md` now contain the exact, canonical SQL definition:

```sql
CREATE OR REPLACE FUNCTION fn_verify_project_owner_integrity() 
RETURNS TRIGGER AS $$
BEGIN
    -- Guard: If the project was deleted in the same transaction prior to commit,
    -- or if a subsequent update in the same transaction superseded this owner assignment,
    -- this queued deferred trigger event is obsolete and must not fail on non-existent rows.
    IF NOT EXISTS (
        SELECT 1 FROM projects 
        WHERE id = NEW.id 
          AND owner_id = NEW.owner_id
    ) THEN
        RETURN NEW;
    END IF;

    -- Verify that projects.owner_id has role = 'OWNER' in project_memberships
    IF NOT EXISTS (
        SELECT 1 FROM project_memberships 
        WHERE project_id = NEW.id 
          AND user_id = NEW.owner_id 
          AND role = 'OWNER'
    ) THEN
        RAISE EXCEPTION 'Ownership invariant violation on project %: projects.owner_id (%) must have role = OWNER in project_memberships', 
            NEW.id, NEW.owner_id;
    END IF;

    -- Verify that projects.owner_id references an ACTIVE user
    IF NOT EXISTS (
        SELECT 1 FROM users 
        WHERE id = NEW.owner_id 
          AND status = 'ACTIVE'
    ) THEN
        RAISE EXCEPTION 'Ownership invariant violation on project %: designated owner % must have status = ACTIVE in users',
            NEW.id, NEW.owner_id;
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
```

### 3.3 Semantic Verification Across All Four Transaction Sequences:
1. **Insert Project and Delete in Same Transaction**: At commit, `NOT EXISTS (SELECT 1 FROM projects WHERE id = NEW.id AND owner_id = NEW.owner_id)` evaluates to TRUE. Trigger returns `NEW` without error.
2. **Update Project Owner and Delete in Same Transaction**: At commit, project row does not exist. Obsolete trigger event returns `NEW` cleanly.
3. **Ordinary Ownership Transfer**: Project survives with `owner_id = NEW.owner_id`. Guard evaluates to FALSE. Trigger strictly validates that the new owner has `role = 'OWNER'` in `project_memberships` and `status = 'ACTIVE'` in `users`.
4. **Delete Existing Project Without Preceding Insert/Update**: Trigger is strictly `AFTER INSERT OR UPDATE OF id, owner_id` and does not fire on `DELETE projects`. Cascaded membership deletion is safely handled by `trg_verify_membership_owner_integrity` via its `OLD.project_id` existence check.

---

## 4. Deep-Dive Resolution: Finding F2 — Grounded Preflight Evidence

### 4.1 Problem Statement
Prior drafts stated that the preflight DO block "passes cleanly in <1ms on clean installations" or "completes in $< 1\text{ms}$". Because Stage 8E12 has not been authorized for implementation and no live migrations have been run against a PostgreSQL engine, these numeric timing claims overrepresented the evidence base.

### 4.2 Authoritative Grounding
1. **Removal of Unsubstantiated Timing**: All occurrences of `<1ms`, `$< 1\text{ms}$`, and "passes instantly" were removed from `docs/security/stage-8e12-architecture-and-design.md` (§1.4, §10.1, §10.4.4) and this report.
2. **Evidence Reclassification**: Preflight verification is classified as **Specified and Statically Reviewed**:
   - Query inspection establishes that on a clean installation, the DO block scans empty tables (`projects`, `project_memberships`, `users`).
   - The CTE queries return zero anomaly rows, `v_inconsistent_count = 0`, and the block proceeds directly to DDL statements without raising an exception.
3. **Execution Count Integrity**: The declared Stage 8E12 executed-result count remains strictly **0**, maintaining perfect adherence to the 4-tier evidence taxonomy.

---

## 5. Deep-Dive Resolution: Finding F3 — COMPAT-09 Evidence Precision

### 5.1 Problem Statement
COMPAT-09 originally specified that updating `projects.owner_id = userB.id` where User B lacks `role = 'OWNER'` in `project_memberships` must fail at commit.
However, in OpenAutomate's dual-layer database defense:
- **Layer 1: Composite Foreign Key**: `fk_projects_owner_membership` references `project_memberships(project_id, user_id)`.
- **Layer 2: Deferred Constraint Trigger**: `trg_verify_project_owner_integrity` validates that `projects.owner_id` has `role = 'OWNER'` and `status = 'ACTIVE'`.

If a test assigns an owner who is not enrolled in the project at all, `fk_projects_owner_membership` fails with foreign key violation (SQLSTATE `23503`) at commit. This proves foreign key enforcement, but does **not** prove that the trigger's existence guard preserves role validation!

### 5.2 Precise Layer Separation: COMPAT-09A vs. COMPAT-09B
To provide incontrovertible runtime evidence of both enforcement layers, `COMPAT-09` is formally divided:

#### COMPAT-09A: Trigger Role Invariant Enforcement (Enrolled Non-Owner Member)
- **Preconditions**: Project P1 exists; User B is an active enrolled member of P1 with `role = 'MAINTAINER'`.
- **Action**: In a transaction, update `projects.owner_id = userB.id` without updating User B's role to `OWNER` in `project_memberships`. Attempt to commit.
- **Expected Outcome**:
  - Composite FK `fk_projects_owner_membership` **passes** (because the tuple `(P1, User B)` exists in `project_memberships`).
  - At commit, `trg_verify_project_owner_integrity` executes:
    - Existence guard `NOT EXISTS (SELECT 1 FROM projects WHERE id = NEW.id AND owner_id = NEW.owner_id)` evaluates to FALSE (project P1 exists with owner User B).
    - Trigger queries `project_memberships` for `role = 'OWNER'`, finds 0 rows, and executes `RAISE EXCEPTION`.
  - Transaction fails and rolls back with PostgreSQL SQLSTATE **`P0001`** (`raise_exception`) and error message containing:
    `Ownership invariant violation on project P1: projects.owner_id (...) must have role = OWNER in project_memberships`.
- **Evidence Contract**: Specifically isolates and proves that `fn_verify_project_owner_integrity()` enforces the `role = 'OWNER'` invariant on surviving projects and was not weakened or bypassed by the existence guard.

#### COMPAT-09B: Composite Foreign Key Referential Integrity (Unenrolled Non-Member)
- **Preconditions**: Project P1 exists; User C is an active user who is NOT enrolled in Project P1.
- **Action**: In a transaction, update `projects.owner_id = userC.id`. Attempt to commit.
- **Expected Outcome**:
  - At commit, PostgreSQL evaluates deferred composite foreign key `fk_projects_owner_membership`.
  - Because `(P1, User C)` is not present in `project_memberships`, the composite foreign key rejects the transaction.
  - Transaction fails and rolls back with PostgreSQL SQLSTATE **`23503`** (`foreign_key_violation`), naming constraint `fk_projects_owner_membership`.
- **Evidence Contract**: Proves referential integrity enforcement at the storage tier, clearly distinguished from trigger-based role enforcement.

---

## 6. Complete Master Compatibility & Migration Test Matrix

All test specifications strictly adhere to the **4-Tier Test Evidence Taxonomy**:
- **Historical Baseline**: Stage 8E11 verified tests (579 backend tests, 151 frontend Vitest tests). Status: **PASSING**.
- **Specified Requirements**: Stage 8E12 test specifications. Status: **REQUIRED — NOT YET EXECUTED**.
- **Executed Results**: Real test execution against Stage 8E12 code. Status: **0 (Implementation not authorized)**.
- **Not Yet Verified**: All new invariants. Status: **PENDING IMPLEMENTATION**.

| Test Identifier | Category | Preconditions | Action / Test Flow | Expected Outcome | Defect / Regression Detected | Execution Status |
| :--- | :--- | :--- | :--- | :--- | :--- | :---: |
| **MIG-01** | Clean Install | Fresh PostgreSQL database. | Apply `V1` then `V2` via Flyway. | Preflight runs on 0 rows; all DDL commits; `V1` and `V2` marked success in `flyway_schema_history`. | Detects DDL syntax errors or circular constraint definitions on fresh DB. | **REQUIRED — NOT YET EXECUTED** |
| **MIG-02** | Data Preservation | Populated V1 database with users, projects, executions, audit logs. | Apply `V2` via Flyway. | Preflight passes; all V2 objects created; `SELECT COUNT(*)` on all existing tables matches pre-migration counts 100%. | Detects unintended row drops, column corruption, or schema lockouts. | **REQUIRED — NOT YET EXECUTED** |
| **MIG-03** | Preflight Abort: Missing Owner | Project seeded with 0 `OWNER` memberships. | Attempt Flyway migrate `V2`. | Preflight DO block aborts at STEP 1; zero DDL executed; database remains at intact V1. | Detects failure of preflight to catch missing owner anomalies. | **REQUIRED — NOT YET EXECUTED** |
| **MIG-04** | Preflight Abort: Inactive Owner | Project owner user seeded with status `SUSPENDED`. | Attempt Flyway migrate `V2`. | Preflight DO block aborts at STEP 1; zero silent status mutations; zero schema changes. | Detects failure to catch inactive owner anomaly. | **REQUIRED — NOT YET EXECUTED** |
| **MIG-05** | Preflight Abort: Owner Mismatch | `projects.owner_id != membership.user_id`. | Attempt Flyway migrate `V2`. | Preflight DO block aborts at STEP 1; prints project ID and violation details; rolls back cleanly. | Detects failure to catch owner mismatch. | **REQUIRED — NOT YET EXECUTED** |
| **MIG-06** | Injected DDL Error | Inject syntax error into STEP 5 of `V2`. | Attempt Flyway migrate `V2`. | Transactional DDL rolls back STEP 2–4; zero partial `service_accounts` table present in schema. | Detects partial DDL commits on PostgreSQL. | **REQUIRED — NOT YET EXECUTED** |
| **MIG-07** | Migration Rerun | Correct inconsistent records via script. | Re-run Flyway migrate `V2`. | Preflight passes; DDL completes cleanly; schema upgraded to V2. | Detects migration failure after manual remediation. | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-01** | Ownership Transfer | Project owned by User A; User B is member (`MAINTAINER`). | Call `transferOwnership` with demote-first sequence (`saveAndFlush`). | Predecessor demoted to MAINTAINER (0 owners momentarily); successor promoted to OWNER (1 owner); commit passes HTTP 200. | Detects collision with immediate partial unique index `uq_project_single_owner`. | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-02** | Project Creation | Active User A in PostgreSQL. | Call `ProjectRegistryService.save(project)`. | Write lock acquired on User A; project and membership inserted; deferred FK and trigger pass at commit; HTTP 201. | Detects foreign key ordering failures during JPA project creation. | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-03** | Storage Invariant Enforcement | User A has status `SUSPENDED`. | Direct SQL insert into `projects` with `owner_id = userA.id`. | Transaction commit aborts with PostgreSQL exception from `trg_verify_project_owner_integrity`. | Detects bypass of owner active status enforcement. | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-04** | Cascading Deletion Safety | Project P with 3 members. | Call `projectRepository.deleteById(P.id)` or `clear()`. | Cascades delete project and members; trigger skips verification via `OLD.project_id` check; commits cleanly. | Detects false-positive trigger rejections during legitimate project deletion or test cleanup. | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-05** | User Suspension DB Guard | User A is designated owner of Project P. | Direct SQL: `UPDATE users SET status = 'SUSPENDED' WHERE id = userA.id`. | Commit aborts with exception from `trg_verify_user_owner_status_integrity`. | Detects direct SQL bypass of user lifecycle protections. | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-06** | Hibernate Entity Compatibility | DB migrated to V2 (extra nullable column `service_account_id`). | Start Spring Boot app context with unmapped field in `SecurityAuditEventEntity.java`. | Application context starts cleanly with 0 validation errors; existing audit writes execute without error. | Detects Hibernate `ddl-auto=validate` failure caused by unmapped nullable DB columns. | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-07** | Insert-then-Delete in Same Tx | Active User A in PostgreSQL. | In single transaction: insert project then delete project before commit. | Deferred trigger evaluates existence guard; detects project was deleted; returns cleanly without error; commit succeeds. | Detects false-positive trigger violation on deleted project when queued trigger executes at commit. | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-08** | Update-then-Delete in Same Tx | Project P1 owned by User A. | In single transaction: update `projects.owner_id = userB.id`, then delete project before commit. | Deferred trigger evaluates existence guard; detects project was deleted; returns cleanly; commit succeeds. | Detects trigger failure when an in-flight owner update is followed by project deletion before commit. | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-09A** | Trigger Role Invariant Isolation | Project P1 exists; User B is enrolled `MAINTAINER`. | Update `projects.owner_id = userB.id` without promoting User B to `OWNER`. Attempt commit. | Composite FK passes; trigger executes and fails with SQLSTATE `P0001` (`raise_exception`); rolls back completely. | Specifically isolates and proves that `fn_verify_project_owner_integrity()` enforces role invariant on surviving projects. | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-09B** | Composite FK Isolation | Project P1 exists; User C is not enrolled in P1. | Update `projects.owner_id = userC.id`. Attempt commit. | Deferred composite FK `fk_projects_owner_membership` fails with SQLSTATE `23503` (`foreign_key_violation`); rolls back. | Distinguishes foreign key constraint enforcement from trigger-based role enforcement. | **REQUIRED — NOT YET EXECUTED** |
| **CONC-01..10** | Concurrency Suites | Specified in Architecture doc §14.4. | Concurrent transfers, suspensions, creation races, token rotations. | All serialization, locking order, and isolation invariants upheld. | Detects race conditions, lock inversions, or deadlocks. | **REQUIRED — NOT YET EXECUTED** |
| **RECON-01..04** | Workspace Reconciler | Specified in Architecture doc §14.5. | Lease marker validation, quarantine moves, symlink rejection. | Active project creation immune to deletion; orphans quarantined. | Detects check-then-delete race during project creation. | **REQUIRED — NOT YET EXECUTED** |
| **AUDIT-01..03** | Audit Transaction Safety | Specified in Architecture doc §14.6. | Simulated failure during audit save; failure audit in exception handler. | Business mutations rolled back; failure audit runs post-rollback with 1 active connection. | Detects connection pool starvation or self-deadlocks. | **REQUIRED — NOT YET EXECUTED** |

---

## 7. Prioritized Implementation Checklist for Stage 8E12

When Stage 8E12 implementation is authorized, the following concrete modifications must be incorporated in priority order:

| Priority | Target Component | Required Code or DDL Modification | Architectural Rationale | Verifying Test Identifier |
| :---: | :--- | :--- | :--- | :---: |
| **P1** | `ProjectMembershipService.java` (lines 295–307, 422–434) | Reorder ownership transfer to demote-first sequence: `saveAndFlush(previousOwner)`, `saveAndFlush(project)`, `saveAndFlush(newOwner)`. | **CRITICAL / FUNCTIONAL**: Prevents immediate violation of non-deferrable partial unique index `uq_project_single_owner`. | `COMPAT-01` |
| **P2** | `db/migration/V2__service_accounts_and_api_tokens.sql` | Include project existence guard in `fn_verify_project_owner_integrity()`: `IF NOT EXISTS (SELECT 1 FROM projects WHERE id = NEW.id AND owner_id = NEW.owner_id) THEN RETURN NEW; END IF;`. | **CRITICAL / CORRECTNESS**: Prevents false-positive invariant violations when a project is inserted/updated and deleted in the same transaction. | `COMPAT-07`, `COMPAT-08`, `COMPAT-09A` |
| **P3** | `ProjectRegistryService.java` (lines 80–120) | Add pessimistic write lock on owner user (`userRepository.findByIdForUpdate(ownerId)`) and assert `owner.getStatus() == UserStatus.ACTIVE` before insert. | **CONCURRENCY / SAFETY**: Prevents race conditions between concurrent project creation and owner suspension (Finding F4-P4-02 / F5-01). | `CONC-01`, `COMPAT-02` |
| **P4** | `ProjectRegistryService.java` (lines 140–155) | Ensure `clear()` executes `deleteAllInBatch()` for both memberships and projects within the same `@Transactional` boundary. | **CORRECTNESS**: Guarantees commit-time trigger bypass during test harness cleanup. | `COMPAT-04` |
| **P5** | `SecurityAuditEventEntity.java` | Add `@Column(name = "service_account_id") private UUID serviceAccountId;` with getter and setter. | **MODEL ENHANCEMENT**: Enables attribution of security events to service accounts while keeping Hibernate mapping in sync with V2 schema. | `COMPAT-06` |
| **P6** | `application.properties` | Verify Flyway executes in a single physical transaction (`flyway.group=false` on PostgreSQL). | **MIGRATION SAFETY**: Ensures atomic rollback if preflight or DDL fails. | `MIG-06` |

---

## 8. Explicit List of Remaining Uncertainties and Unexecuted Tests

In compliance with the evidence protocol, the following items are explicitly recorded:

1. **Static Review Limitation**: While the interaction between Java entities, Spring Data repositories, PostgreSQL transactions, and triggers has been mathematically traced and verified against PostgreSQL 14+ specifications, static inspection cannot replace runtime execution.
2. **All Stage 8E12 Tests are Unexecuted**: Because Stage 8E12 implementation has not been authorized, zero Stage 8E12 migration, concurrency, or compatibility tests have been run against active code. They remain strictly **REQUIRED — NOT YET EXECUTED**.
3. **Database Driver Autocommit Behavior**: It is assumed that the production and test JDBC datasource configurations maintain `autocommit = false` during Flyway migrations. This must be confirmed in Spring configuration when implementing Stage 8E12.

---

## 9. Final Recommendation: READY FOR HUMAN DESIGN APPROVAL

### Summary of Approval Readiness:
1. **Canonical Trigger SQL Reconciled (F1 Resolved)**: Section 8.2 and Section 10.3 are 100% identical and consistent, embedding the exact existence/current-owner guard.
2. **Preflight Evidence Grounded (F2 Resolved)**: Fabricated execution-timing claims (`<1ms`) were eliminated; preflight is classified as specified and statically reviewed.
3. **Evidence Contract Precise (F3 Resolved)**: COMPAT-09 is cleanly split into `COMPAT-09A` (isolating trigger role verification with SQLSTATE `P0001`) and `COMPAT-09B` (isolating composite foreign key referential integrity with SQLSTATE `23503`).
4. **Safety Boundaries Intact**: Zero code or database mutations were made during this assessment.

### Final Stopping Condition:
**Execution is halted. Awaiting user review, architectural feedback, and explicit implementation authorization before proceeding to Stage 8E12 implementation.**
