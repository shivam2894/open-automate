# OpenAutomate Stage 8E12 — Independent Design Review and Approval Gate Report

> **Document Version**: 1.0.0  
> **Evaluation Stage**: Stage 8E12 (API Tokens, Service Accounts, and Ownership Hardening)  
> **Review Scope**: Documentation, Architecture & Design Consistency Audit following Pass 5.4  
> **Status**: **REVIEW COMPLETE — READY FOR HUMAN DESIGN APPROVAL**  
> **Implementation Authorization**: **STRICTLY PENDING HUMAN APPROVAL** (Zero code executed; Stage 9 remains strictly blocked)  
> **Repository Path**: `docs/security/stage-8e12-independent-design-review-and-approval-gate.md`

---

## 1. Executive Verdict & Core Determination

### Verdict: **READY FOR HUMAN DESIGN APPROVAL**

An independent, evidence-based architectural review of OpenAutomate Stage 8E12 was performed following Pass 5.4. All previous architectural gaps and evidence integrity issues identified in Passes 5.1 through 5.3 have been resolved.

### Core Findings & Baseline Realities:
1. **Zero Unresolved Material Discrepancies**:
   - The canonical deferred constraint trigger definitions in §8.2 and §10.3 of `docs/security/stage-8e12-architecture-and-design.md` are **verbatim identical**, both featuring the essential existence and current-owner guard:
     ```sql
     IF NOT EXISTS (
         SELECT 1 FROM projects 
         WHERE id = NEW.id 
           AND owner_id = NEW.owner_id
     ) THEN
         RETURN NEW;
     END IF;
     ```
   - All ungrounded numeric execution-timing claims (`<1ms`) regarding migration preflights have been eliminated and properly classified as statically reviewed against empty baseline tables.
   - The `COMPAT-09` test specification has been separated into `COMPAT-09A` (isolating PL/pgSQL trigger role enforcement, SQLSTATE `P0001`) and `COMPAT-09B` (isolating composite foreign key referential integrity, SQLSTATE `23503`).
2. **Strict Change Boundary Adherence**:
   - **Zero production code changes** were made in this review.
   - **Zero database migrations or resets** were executed.
   - **Zero credentials, tokens, or hashes** were generated.
   - All 579 backend tests and 151 frontend tests remain the **historical Stage 8E11 baseline**.
   - Current executed test count for Stage 8E12 is strictly **0**. All new test suites (`CONC-01..10`, `COMPAT-01..09B`, `MIG-01..07`, `CI-01..14`, `RECON-01..04`, `AUDIT-01..03`) are marked **REQUIRED — NOT YET EXECUTED**.
3. **Stage 9 Gate**:
   - Stage 9 (Test Suites Parallel Workers & Scheduling) remains **strictly blocked**.

---

## 2. Documents & Source Files Reviewed

### 2.1 Governance & Architectural Specifications
- [`AGENTS.md`](file:///Users/shivam/Desktop/open-automate/AGENTS.md): Core operating principles, test quality gates, and enterprise security safeguards (Sections 1, 3, 6, 7).
- [`docs/architecture.md`](file:///Users/shivam/Desktop/open-automate/docs/architecture.md): Lines 1340–1355 confirming Stage 8E12 is in design-only status and Stage 9 remains blocked.
- [`docs/security/stage-8e12-architecture-and-design.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e12-architecture-and-design.md): Version 3.4.0 (audited in full, 1915 lines).
- [`docs/security/stage-8e12-final-design-correction-report.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e12-final-design-correction-report.md): Version 5.4.0 (audited in full, 380 lines).
- [`docs/integrations/external-api-integration-guide.md`](file:///Users/shivam/Desktop/open-automate/docs/integrations/external-api-integration-guide.md): Version 3.1.0 (audited in full, 938 lines).

### 2.2 Database Baseline & Active Source Files
- [`V1__baseline_openautomate_schema.sql`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V1__baseline_openautomate_schema.sql): Lines 40–115 (tables `projects`, `project_memberships`, `users`, `security_audit_events`).
- [`ProjectMembershipService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/ProjectMembershipService.java): Active ownership transfer implementation, lines 285–330 and 410–445.
- [`ProjectRegistryService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/ProjectRegistryService.java): Project creation and member initialization (`save`, `createProject`).
- [`AdminUserService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/AdminUserService.java): User status update (`updateUserStatus`, lines 185–225) and last-admin protections.
- [`SecurityAuditService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/SecurityAuditService.java): Audit event persistence and propagation semantics.
- [`ProjectSecurityService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/ProjectSecurityService.java): Tenancy checks, role evaluation, and IDOR prevention.
- Relevant repositories and filters: `ProjectJpaRepository.java`, `ProjectMembershipJpaRepository.java`, `UserJpaRepository.java`, `AccountStatusFilter.java`, `SessionLifetimeFilter.java`.

### 2.3 Files Unavailable or Partially Inspected
- None. All requested documents, baseline migrations, services, repositories, and security filters exist at their expected paths and were inspected in full.

### 2.4 Documented Discrepancies Resolved in Pass 5.4
- **Trigger Snippet Asymmetry**: Resolved. Pass 5.3 had updated §10.3 with the existence guard but left §8.2 un-guarded. In Pass 5.4, §8.2 was updated to match §10.3 verbatim.
- **Preflight Timing Overstatement**: Resolved. Claims that the preflight query executed in $<1\text{ms}$ on a live database were removed from both documents; preflight is now accurately classified as statically reviewed against empty baseline tables.
- **COMPAT-09 Error Conflation**: Resolved. The original test asserted failure on an unenrolled user, which PostgreSQL's foreign key rejects with `23503` before the trigger evaluates. Splitting into `COMPAT-09A` (enrolled member with `MAINTAINER` role $\rightarrow$ `P0001`) and `COMPAT-09B` (unenrolled non-member $\rightarrow$ `23503`) provides exact, testable contracts for both enforcement layers.

---

## 3. Findings Classification Ledger

| Finding ID | Classification | Description | Architectural Impact | Resolution Status |
| :--- | :--- | :--- | :--- | :--- |
| **F1** | **Critical** | Canonical SQL consistency of deferred constraint trigger `fn_verify_project_owner_integrity` across §8.2 and §10.3 | Without the existence guard, insert-then-delete or update-then-delete sequences within a single transaction abort during deferred check on deleted rows. | **RESOLVED** (Verbatim consistency across §8.2 and §10.3) |
| **F2** | **High** | Demote-first JPA flush sequence vs. immediate partial unique index `uq_project_single_owner` | In PostgreSQL, partial unique indexes cannot be `DEFERRABLE`. Promoting before demoting causes immediate SQLSTATE `23505`. Explicit `saveAndFlush` demote-first is mandatory. | **RESOLVED** (Specified in §8.2, §10.2; verified baseline distinction) |
| **F3** | **High** | Concurrency hierarchy ($\mathbf{projects} \longrightarrow \mathbf{users}$) and deadlock-free user suspension | Eliminates reverse lock acquisition (`users \rightarrow projects`) by enforcing non-locking count queries (`countByOwnerId`) under row lock. | **RESOLVED** (Cycle-free lock proof and EvalPlanQual analysis in §8.2.1, §8.4) |
| **F4** | **High** | Safe workspace orphan reconciliation and check-then-delete race elimination | Startup sweeps could delete legitimate project folders during in-flight creation. Protocol requires 5-minute creation lease, two-phase sweep, path locks, and quarantine. | **RESOLVED** (10 Cardinal Invariants in §8.2.2, specifications `RECON-01..04`) |
| **F5** | **Medium** | Audit transaction boundaries and HikariCP connection pool starvation prevention | Nested `REQUIRES_NEW` transactions while holding business row locks cause self-deadlocks and connection pool exhaustion. "Exit Before REQUIRES_NEW" rule established. | **RESOLVED** (Audit policy table and failure-audit rules in §9.1) |
| **F6** | **High** | Incremental Flyway migration `V2` safety and destructive reset guardrails | Preserves immutable `V1` checksum. Preflight DO block runs before any DDL. 10-point reset procedure requires explicit opt-in and loopback-only verification. | **RESOLVED** (Step 1 DO block in §10.3, reset checklist in §10.2) |
| **F7** | **Medium** | Machine token lifecycle, external CI/CD contracts, and secret disclosure prevention | 7-day predecessor expiration clamping upon rotation; strict prohibition of machine tokens on admin endpoints; stdin curl configuration (`-K -`) keeps secrets off `argv`. | **RESOLVED** (Authorization matrix §11, Jenkins/GHA/GitLab guides in companion doc) |

---

## 4. Finding-Resolution Matrix (F1–F7)

### F1 — Ownership Integrity & Database Triggers
- **Canonical Guard Structure**:
  ```sql
  IF NOT EXISTS (
      SELECT 1 FROM projects 
      WHERE id = NEW.id 
        AND owner_id = NEW.owner_id
  ) THEN
      RETURN NEW;
  END IF;
  ```
- **Evaluation Across Key Transaction Scenarios**:
  1. *Project insertion followed by deletion in same transaction*: Trigger queued with `NEW.id = P`. Project P is deleted before commit. At commit, guard evaluates `NOT EXISTS (...) == TRUE` $\rightarrow$ returns `NEW`. Transaction commits cleanly (`204 No Content`).
  2. *Owner update followed by project deletion in same transaction*: Trigger queued with `NEW.owner_id = B`. Project P is deleted before commit. Guard detects row absence $\rightarrow$ returns `NEW`. Transaction commits cleanly.
  3. *Ordinary ownership transfer*: Owner demoted to `MAINTAINER` and flushed; `projects.owner_id` set to B; B promoted to `OWNER` and flushed. At commit:
     - `trg_verify_project_owner_integrity` validates B has `role = 'OWNER'` and `status = 'ACTIVE'` $\rightarrow$ passes.
     - `trg_verify_membership_owner_integrity` validates project retains active owner B $\rightarrow$ passes.
  4. *Surviving project with owner membership having wrong role*: Composite FK passes (user enrolled); `trg_verify_project_owner_integrity` role check finds 0 rows $\rightarrow$ throws `RAISE EXCEPTION` (SQLSTATE `P0001`). Entire transaction rolls back.
  5. *Surviving project assigned to enrolled but inactive user*: `trg_verify_project_owner_integrity` user status check fails $\rightarrow$ throws `RAISE EXCEPTION` (SQLSTATE `P0001`). Entire transaction rolls back.
  6. *Owner assignment to non-member user*: Composite foreign key `fk_projects_owner_membership` evaluates at commit $\rightarrow$ rejects with SQLSTATE `23503` (`foreign_key_violation`).
  7. *Project deletion with cascading membership deletion*: In `fn_verify_membership_owner_integrity`, `EXISTS (SELECT 1 FROM projects WHERE id = OLD.project_id)` returns `FALSE` $\rightarrow$ skips check and returns `OLD`. Cascading deletion commits cleanly.
  8. *Membership reassignment between projects*: Trigger validates both `OLD.project_id` and `NEW.project_id`. If either project is left without an active owner, throws `P0001` and aborts.

### F2 — Ownership Transfer & Partial Unique Index
- **Immediate Index Invariant**: PostgreSQL `CREATE UNIQUE INDEX uq_project_single_owner ON project_memberships(project_id) WHERE role = 'OWNER'` is immediate and non-deferrable.
- **Mandatory JPA Flush Sequence**:
  1. Lock project row: `projectRepository.findByIdForUpdate(projectId)`.
  2. Validate target eligibility and acquire target user lock: `userRepository.findByIdForUpdate(targetUserId)`.
  3. Demote existing owner membership: `prevMembership.setRole(MAINTAINER)` $\rightarrow$ `membershipRepository.saveAndFlush(prevMembership)`. (Count of owner rows becomes temporarily 0; does not violate index).
  4. Update project owner: `project.setOwnerId(targetUserId)` $\rightarrow$ `projectRepository.save(project)`.
  5. Promote target user: `targetMembership.setRole(OWNER)` $\rightarrow$ `membershipRepository.saveAndFlush(targetMembership)`. (Count of owner rows becomes 1).
  6. Persist audit event: `SecurityAuditService.recordProjectAuditEventTransactional` (`Propagation.REQUIRED`) within same transaction.
  7. Commit: Deferred composite FK and triggers validate final state. If audit write or any constraint fails, entire operation rolls back.
- **Scope**: Applied to both `ProjectMembershipService.transferOwnership` and `AdminProjectService.transferOwnershipByAdmin`.

### F3 — Concurrency & Lock Ordering
- **Global Lock Ordering Hierarchy**: $\mathbf{projects} \longrightarrow \mathbf{users}$.
- **Cycle-Free Suspension Protocol**:
  - `AdminUserService.updateUserStatus` acquires project write locks first (`findAllByOwnerIdForUpdate(userId)`), then acquires the user row lock (`userRepository.findByIdForUpdate(userId)`).
  - Once the user row lock is held, revalidation is executed as a **strictly non-locking count query** (`countByOwnerId(userId)`). Zero `FOR UPDATE` project locks are acquired after the user lock.
- **PostgreSQL MVCC & EvalPlanQual Dynamics**:
  - Under `READ COMMITTED`, if a suspension transaction blocks on a project lock while a concurrent transfer away commits, PostgreSQL's executor re-evaluates the `WHERE owner_id = :userId` clause via `EvalPlanQual`. The project is dropped from the suspension result set.
  - If a transfer to User B commits while suspension was waiting on User B's lock, the non-locking count recheck sees the newly committed project ($>0$) and forces suspension to abort cleanly with HTTP 409.
- **Project Creation vs. Suspension**:
  - `ProjectRegistryService.save` locks User A (`findByIdForUpdate`) and inserts the project tuple. Because the new project has zero prior existence, no other transaction can hold a lock on it. Project creation has **zero forward wait-for edges**, making deadlocks mathematically impossible.

### F4 — Workspace Orphan Reconciliation
- **The Check-Then-Delete Race**: Solved by replacing naive timestamp/existence checks with the **Workspace Creation Lease Protocol**:
  1. Project creation writes `.openautomate-creation-lease.json` (valid for 5 minutes) before initializing folders.
  2. Startup/periodic reconcilers scan workspace subdirectories. If a directory has no DB row:
     - If lease is present and valid (`NOW < leaseExpiresAt`), reconciler strictly **skips**.
     - If lease is absent or expired, reconciler acquires path lock under `ProjectConcurrencyLockService`, re-checks database row and lease marker, inspects directory contents, and moves directory to `${openautomate.default-workspace}/.quarantine/<name>_<timestamp>_<uuid>`.
  3. **Zero Blind Deletions**: Automated sweeps never invoke recursive deletion on project directories. Quarantined folders require explicit administrative review (`GET /api/v1/admin/maintenance/orphaned-directories`) or deletion (`DELETE .../quarantined-directories/{id}`).
  4. **Path Traversal & Symlinks**: Real path containment validation (`toRealPath(NOFOLLOW_LINKS)`); symlinks are rejected with critical security alerts.

### F5 — Audit Transaction Semantics
- **Atomic Success Audits**: Successful mutations use `Propagation.REQUIRED`. Audit record commits atomically with business state. If business mutation rolls back, audit rolls back. Zero phantom success records. If audit persistence fails, business mutation rolls back cleanly.
- **Independent Failure Audits**: Authentication failures (HTTP 401) and authorization denials (HTTP 403) use `Propagation.REQUIRES_NEW` from servlet filters or security evaluators outside business transactions.
- **"Exit Before REQUIRES_NEW" Rule**: Business conflict audits (HTTP 409) in `GlobalExceptionHandler` execute `REQUIRES_NEW` strictly **after the business transaction has committed rollback, closed its connection, and released its locks**. Maximum active connections per HTTP thread is strictly **1**, preventing HikariCP pool starvation.
- **Two-Tier Audit Hierarchy**: Tier 1 is PostgreSQL `security_audit_events`. If PostgreSQL is unavailable, Tier 2 emits structured SLF4J JSON logs (`SECURITY_AUDIT_LOG_FALLBACK`) and fails closed with HTTP 503/500, never executing un-audited state mutations.

### F6 — Migration & Destructive-Operation Safety
- **Incremental Flyway Migration `V2__service_accounts_and_api_tokens.sql`**: Preserves immutable `V1` checksum in `flyway_schema_history`.
- **Preflight DO Block (STEP 1 Guarantee)**:
  - Runs before all DDL statements.
  - Queries `projects`, `project_memberships`, and `users` using a full outer join and window function (`COUNT(*) OVER (PARTITION BY project_id)`).
  - Detects all 6 anomaly classes: orphaned owner membership, missing owner membership, multiple owner memberships, owner ID mismatch, nonexistent owner, inactive owner.
  - Aborts immediately with descriptive error message if any anomaly is found; zero DDL is executed.
- **Guarded Development Reset**: 10-point checklist. Requires `SPRING_PROFILES_ACTIVE=dev|test`, live engine query `SELECT current_database(), inet_server_addr()`, allowlist validation (`openautomate`, `openautomate_dev`, `openautomate_test` on loopback only), and explicit environment opt-in flag `OPENAUTOMATE_ALLOW_DESTRUCTIVE_RESET=true`.

### F7 — API Tokens & External CI/CD Integration
- **Token Format**: `^oat_(s|p)_[0-9A-Za-z]{12}_[0-9A-Za-z_-]{43}$`. 12-character Base62 Key ID for $O(1)$ database lookup; 43-character URL-safe Base64 secret with 256 bits CSPRNG entropy. Stored as 64-character SHA-256 hex hash.
- **Stateless Bearer Transport**: Evaluated in `ApiTokenAuthenticationFilter`. Zero `HttpSession` or cookie creation. CSRF validation bypassed for Bearer requests (no ambient cookie credentials).
- **Prohibited Operations**: Machine tokens are strictly blocked (HTTP 403) from platform administration (`/api/v1/admin/**`), project deletion, ownership transfer, Git credentials modification, and historical Git restore.
- **Rotation & Deterministic 7-Day Limit**: Predecessor token expiration is clamped to $\text{LEAST}(\text{expires\_at}, \text{NOW}() + 7\text{ days})$. Predecessor lifetime can never be extended.
- **CI/CD Pipeline Quality Gates**:
  - Production reference pipelines for Jenkins, GitHub Actions, and GitLab CI.
  - Passes tokens via stdin (`-K -`), keeping secrets completely off Unix process argument lists (`argv`).
  - Strict HTTP contract validation: trigger returns `202 Accepted` (rejecting any other code); polling returns `200 OK`; report download returns `200 OK`.
  - Unambiguous bounded retry policy: 1 initial attempt plus up to 3 consecutive retries for transient transport errors (aborts on 4th consecutive failure); counter resets on HTTP 200. Permanent HTTP errors (401, 403, 500) fail immediately with 0 retries.
  - Mandatory report validation: downloads `report.json`, validates `.id == EXEC_ID`, validates `.status == FINAL_STATUS`, verifies `PASSED`.

---

## 5. Compatibility & Concurrency Test Matrix (All Required — Not Yet Executed)

| Test ID | Test Category & Scenario Name | Target Constraints / Mechanisms | Expected Outcome & HTTP Code | Automated Test Class | Execution Status |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **COMPAT-01** | Ownership Transfer Demote-First vs. Partial Index | `uq_project_single_owner`, `saveAndFlush` | Demote to 0 owners passes; promote to 1 owner commits cleanly. HTTP 200. | `ProjectOwnershipTransferIntegrationTest` | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-02** | Project Creation Multi-Statement Ordering | `findByIdForUpdate(user)`, composite FK | Multi-statement insert passes deferred FK check at commit. HTTP 201. | `ProjectRegistryServiceSecurityTest` | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-03** | Rejection of Inactive Designated Owner | `trg_verify_project_owner_integrity` | Direct insert/update with suspended user aborts at commit with `P0001`. | `ProjectOwnershipConstraintTest` | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-04** | Cascading Project Deletion Trigger Safety | `fn_verify_membership_owner_integrity` | Project delete cascades to members; trigger detects project deleted and skips. | `ProjectLifecycleSecurityTest` | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-05** | Direct SQL Prevention of Owner Suspension | `trg_verify_user_owner_status_integrity` | SQL update of user status aborts at commit with `P0001`. | `UserLifecycleConstraintTest` | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-06** | Hibernate Entity Validation Against V2 | `spring.jpa.hibernate.ddl-auto=validate` | Context starts cleanly with nullable column on `security_audit_events`. | `HibernateSchemaValidationTest` | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-07** | Insert-then-Delete in Single Transaction | `fn_verify_project_owner_integrity` guard | Existence guard detects row deleted prior to commit; returns `NEW`. HTTP 204. | `ProjectTransactionalLifecycleTest` | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-08** | Update-then-Delete in Single Transaction | `fn_verify_project_owner_integrity` guard | Existence guard detects obsolete event on deleted project; returns `NEW`. | `ProjectTransactionalLifecycleTest` | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-09A** | Trigger Invariant Isolation (Enrolled Non-Owner) | `trg_verify_project_owner_integrity` | Composite FK passes; trigger raises `P0001` (`role = OWNER` check). Rollback. | `ProjectOwnerTriggerIsolationTest` | **REQUIRED — NOT YET EXECUTED** |
| **COMPAT-09B** | Composite FK Isolation (Unenrolled Non-Member) | `fk_projects_owner_membership` | Composite FK fails at commit with `23503` (`foreign_key_violation`). Rollback. | `ProjectOwnerConstraintIsolationTest` | **REQUIRED — NOT YET EXECUTED** |
| **CONC-01** | Simultaneous Ownership Transfers on Same Project | `findByIdForUpdate(project)` | Serialized on project lock; first succeeds, second aborts cleanly. HTTP 409. | `ConcurrentOwnershipTransferTest` | **REQUIRED — NOT YET EXECUTED** |
| **CONC-02** | Transfer to User B vs. Suspension of Target B | Universal lock hierarchy, non-locking count | Serialized on User B lock; loser aborts cleanly; suspended user never owns. | `ConcurrentTransferVsUserSuspensionTest` | **REQUIRED — NOT YET EXECUTED** |
| **CONC-03** | Transfer Away from A vs. Suspension of Old Owner | `findAllByOwnerIdForUpdate(A)`, EvalPlanQual | Re-evaluated predicate drops transferred project; suspension succeeds after. | `ConcurrentTransferAwayVsSuspensionTest` | **REQUIRED — NOT YET EXECUTED** |
| **CONC-04** | Suspension vs. Multi-Project Transfers | Ordered locking (`ORDER BY p.id ASC`) | Ascending lock acquisition eliminates cross-project lock cycles. | `MultiProjectTransferConcurrencyTest` | **REQUIRED — NOT YET EXECUTED** |
| **CONC-05** | Membership Reassignment vs. Ownership Transfer | Deterministic `min(id), max(id)` project lock | Reassignment serializes behind transfer; last-owner check enforced. | `ConcurrentMembershipReassignmentTest` | **REQUIRED — NOT YET EXECUTED** |
| **CONC-06** | Membership Deletion vs. Ownership Transfer | `findByIdForUpdate(project)` | Deletion serializes; owner membership cannot be deleted. | `ConcurrentMembershipDeletionTest` | **REQUIRED — NOT YET EXECUTED** |
| **CONC-07** | Audit Persistence Failure During Transfer | Transactional rollback (`Propagation.REQUIRED`) | Disk fault rolls back predecessor demotion, successor promotion, and owner ID. | `Stage8E12AuditRollbackFaultInjectionTest` | **REQUIRED — NOT YET EXECUTED** |
| **CONC-08** | Pessimistic Lock Timeout & Victim Handling | `lock_timeout = '5s'`, SQLSTATE `55P03` | Timeout translated to `PessimisticLockingFailureException` $\rightarrow$ HTTP 409. | `PessimisticLockTimeoutTest` | **REQUIRED — NOT YET EXECUTED** |
| **CONC-09** | Project Creation vs. User Suspension | `findByIdForUpdate(user)` | User lock serialization; zero forward wait-for edges; no lock cycles. | `ConcurrentProjectCreationVsSuspensionTest`| **REQUIRED — NOT YET EXECUTED** |
| **CONC-10** | Concurrent Transfer vs. Last-Admin Demotion | Platform admin lock vs. project lock | Both security invariants enforced independently under row locks. | `ConcurrentLastAdminProtectionTest` | **REQUIRED — NOT YET EXECUTED** |

---

## 6. CI/CD Integration-Guide Consistency Matrix

| Integration Guide Element | Architecture Document § Reference | Integration Guide § Reference | Verification Status | Coherence Determination |
| :--- | :--- | :--- | :--- | :--- |
| **Token Format & Grammar** | §3.1, §4.1 (`^oat_(s\|p)_...`) | §2.1 (`oat_s_<keyId>_<secret>`) | Match | Identical 12-char Key ID and 43-char Base64 secret grammar. |
| **Stateless Bearer Transport** | §4.2 (`ApiTokenAuthenticationFilter`) | §1, §1.1 (Stateless, 0 cookies) | Match | Identical session isolation and CSRF bypass rules for Bearer requests. |
| **Execution Trigger Contract** | §11.1, §12 (`POST .../execute`) | §2.3 Endpoint 1 (`202 Accepted`) | Match | Both mandate asynchronous execution dispatch returning strictly `202 Accepted`. |
| **Status Polling Contract** | §12 (`GET .../suite-executions/{id}`) | §2.3 Endpoint 2 (`200 OK`) | Match | Identical schema and terminal status values (`PASSED`, `FAILED`, `CANCELLED`, `STOPPED`). |
| **Report Download Contract** | §12 (`GET .../report/json`) | §2.3 Endpoint 3 (`200 OK`) | Match | Both define JSON report retrieval for CI quality gate evaluation. |
| **Prohibited Operations** | §11.2 (Admin, Project Delete, Transfer) | §1.1, §5.1 (Prohibited for machine tokens) | Match | Identical 403 Forbidden enforcement on high-risk operations. |
| **Deterministic 7-Day Rotation** | §5.3 (Clamped to $\le 7$ days) | §3.3 (Deterministic 7-day limit, 0 extension) | Match | Both enforce strict immutable 7-day predecessor expiration. |
| **Argv Secret Leakage Defense** | §12 (Stdin curl config `-K -`) | §3.2, §3.3 (Stdin piping into `curl -K -`) | Match | Eliminates token disclosure on `/proc/$PID/cmdline` and `ps aux`. |
| **Bounded Retry Policy** | §12 (1 initial + 3 consecutive retries) | §3.2, §4.3 (1 initial + 3 retries, reset on 200) | Match | Identical retry logic; 401/403/500 permanent errors fail with 0 retries. |
| **Mandatory Report Validation** | §12 (Validate report.json against exec ID) | §3.2, §4.3 (Validate ID, status, and JSON syntax)| Match | Quality gates fail closed if report is missing, corrupt, or mismatched. |

---

## 7. Precise Separation of Evidence Categories

In strict accordance with `AGENTS.md` operating principles, all technical assertions are categorized by evidential provenance:

1. **Historical Executed Tests (Stage 8E11 Baseline)**:
   - 579 backend tests passing (100%).
   - 151 frontend Vitest tests passing (100%).
   - Zero TypeScript compiler errors; zero Vite build failures.
   - Proves stability of interactive session authentication, CSRF validation, project ownership, and RBAC up to Stage 8E11.
2. **Current Executed Tests (Stage 8E12)**:
   - **Strictly 0 tests executed**. Stage 8E12 has not been authorized or implemented.
3. **Static Source & Document Review**:
   - Inspection of `V1__baseline_openautomate_schema.sql` constraints and table definitions.
   - Inspection of `ProjectMembershipService.java` showing baseline save ordering (`targetMembership` saved before `prevOwnerMembership`) and absence of `saveAndFlush`.
   - Inspection of `AdminUserService.java` showing user status update logic.
   - Static verification of PL/pgSQL function syntax and PostgreSQL table structures in §8.2 and §10.3.
4. **Logical Analysis & Deductions**:
   - PostgreSQL partial unique indexes cannot be deferrable; demoting before promoting with explicit `saveAndFlush` is mathematically required to prevent immediate `23505` unique violations.
   - PostgreSQL `EvalPlanQual` re-evaluates `WHERE` conditions upon unblocking under `READ COMMITTED`, guaranteeing transferred projects drop from suspension queries.
   - Project creation lock graph contains zero forward wait-for edges from user row lock to any existing project lock, proving deadlock impossibility.
   - Creation lease protocol prevents the check-then-delete race across JVM process crashes.
5. **Required Future Tests (Pending Implementation Authorization)**:
   - 10 Concurrency suites (`CONC-01` to `CONC-10`).
   - 10 Compatibility/Regression suites (`COMPAT-01` to `COMPAT-09B`).
   - 7 Migration suites (`MIG-01` to `MIG-07`).
   - 14 CI/CD pipeline integration suites (`CI-01` to `CI-14`).
   - 4 Workspace orphan reconciliation suites (`RECON-01` to `RECON-04`).
   - 3 Failure-audit rollback and safety suites (`AUDIT-01` to `AUDIT-03`).

---

## 8. Documentation-Only Corrections Status

Following Pass 5.4, **zero additional documentation corrections are required**. The architecture document (`stage-8e12-architecture-and-design.md` v3.4.0), correction report (`stage-8e12-final-design-correction-report.md` v5.4.0), and external integration guide (`external-api-integration-guide.md` v3.1.0) are completely aligned, internally coherent, and verified against repository source code.

---

## 9. Recommended Next Step & Explicit Human Approval Gate

### Current Governance Status: **HALTED AT DESIGN GATE**

This review concludes that the Stage 8E12 architectural design, database migration blueprint, concurrency protocols, and test specifications are **complete, robust, internally consistent, and ready for human design approval**.

### Mandatory Human Decision Required:
To proceed, the human repository owner must evaluate this report and choose one of the following paths:

1. **Authorize Stage 8E12 Implementation**:
   - Authorizes creation of `V2__service_accounts_and_api_tokens.sql`.
   - Authorizes implementation of `ServiceAccountEntity`, `ApiTokenEntity`, repositories, services, and `ApiTokenAuthenticationFilter`.
   - Authorizes updating `ProjectMembershipService` and `AdminProjectService` to enforce the demote-first JPA flush sequence.
   - Authorizes implementation of the 48 specified automated test cases (`COMPAT`, `CONC`, `MIG`, `CI`, `RECON`, `AUDIT`).
2. **Request Further Design Refinements**:
   - Provide specific design feedback or modifications to architectural parameters.
3. **Defer Stage 8E12**:
   - Maintain repository in its current stable baseline state.

> **CRITICAL DIRECTIVE**: Awaiting explicit human authorization before executing any code modifications or database operations. Stage 9 remains strictly blocked.
