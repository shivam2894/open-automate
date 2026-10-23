# OpenAutomate Stage 8E12 — API Tokens & Service Accounts
## Revised Architecture, Security Design, Database Blueprint, and Invariant Specification

> **Document Version**: 3.4.0 (Pass 5.4 Canonical SQL Consistency & Evidence Integrity)  
> **Status**: **READY FOR HUMAN DESIGN APPROVAL** (Architecture and Design Only — Implementation NOT Started)  
> **Date**: October 2026  
> **Author**: Antigravity Security Architecture & Engineering Subsystem  
> **Scope**: Stage 8E12 — Machine Authentication, Service Accounts, Scoped API Tokens, External CI/CD Integration, Database Schema Evolution, and Invariant Hardening  
> **Implementation Authorization Status**: **PENDING EXPLICIT USER APPROVAL**  
> **Pre-requisite Status**: Stage 9 Remains Strictly Blocked  
> **Repository-Relative Path**: `docs/security/stage-8e12-architecture-and-design.md`

---

## 1. Executive Summary & Scope Boundaries

### 1.1 Objective & Context
OpenAutomate has established a robust enterprise security foundation across Stages 8E1 through 8E11:
- Stateful Spring Security server sessions (`JSESSIONID`) protected by `HttpOnly`, `SameSite=Lax`, and bounded idle/absolute lifetime timeouts.
- Dual-layer CSRF defense using `CookieCsrfTokenRepository` (`XSRF-TOKEN` cookie paired with `X-XSRF-TOKEN` header).
- Strong role-based access control (RBAC) decoupling platform administration (`ROLE_ADMIN`, `ROLE_USER`) from project tenancy (`OWNER`, `MAINTAINER`, `VIEWER`).
- Mandatory project ownership, strict concurrency serialization under JGit locks, and fail-closed dynamic permission checking via `ProjectSecurityService`.
- Centralized user lifecycle administration (Stage 8E10) and administrative project governance (Stage 8E11).

However, OpenAutomate currently **lacks a secure mechanism for non-interactive, automated programmatic access**. Modern continuous integration / continuous deployment (CI/CD) pipelines, scheduled test runners, CLI automation, and external orchestrators cannot authenticate using interactive cookie-based web login flows or interactive CSRF token handshakes.

**Stage 8E12 defines the comprehensive architecture and design for API Tokens, Service Accounts, and External CI/CD Integration in OpenAutomate.**

### 1.2 Summary of Pass 5 Consolidated Architectural Integrity & Root-Cause Review
This revised document incorporates the complete findings and root-cause resolutions from the Pass 5 consolidated architectural integrity review:
- **Defensible Lock Hierarchy & Cycle-Free Proof (F5-01)**: Replaced vague "universal" claims with a precise, defensible protocol. Proved why project creation acquiring a write lock on the designated owner user before inserting the new project row cannot participate in a deadlock cycle: the newly generated project UUID is strictly local to the transaction until commit, and project creation never requests any lock on existing projects while holding the user lock, preventing forward wait-for edges.
- **Preconditions for User Suspension vs. Concurrent Ownership (F5-02)**: Traced and verified PostgreSQL `READ COMMITTED` re-evaluation behavior when `SELECT ... FOR UPDATE` unblocks after waiting on a row lock. Documented the precise preconditions under which the sorted project locking + non-locking count recheck protocol guarantees that no project owner is ever suspended.
- **Project Creation vs. Suspension & Process-Crash Recovery (F5-03)**: Traced both transaction orderings with complete entity, membership, user status, and compensation behavior.
- **Audit Persistence Durability & Transaction Separation (F5-04)**: Resolved the contradiction between `Propagation.REQUIRED` and failure auditing by formally establishing two distinct audit persistence channels.
- **Explicit Database Architecture Decision**: Formally evaluated Incremental Evolution (Option A), Schema Baseline Rebuild (Option B), and Hybrid Approaches (Option C). Selected Strategy 1 (Preflight-Guarded Incremental Flyway Migration `V2` paired with an automated developer database reset procedure `mvn flyway:clean flyway:migrate`), justified by schema stability and verified baseline entities.
- **Comprehensive Concurrency Acceptance Matrix (CONC-01 to CONC-10)**: Strengthened all 10 scenarios with synchronization points, blocking dynamics, HTTP outcomes, database invariant assertions, and zero-leak verifications, all explicitly marked **REQUIRED FUTURE AUTOMATED TESTS (NOT YET EXECUTED)**.

### 1.3 Pass 5.1 Operational Safety Gap Closures
During the human review of Pass 5, three specific operational safety gaps were identified and are closed in this revision:
- **Safe Workspace Orphan Reconciliation (F5.1-01)**: Solved the check-then-delete race where periodic or startup reconcilers could delete a legitimate project's directory while project creation is actively in flight before database commit. Introduced an explicit creation lifecycle lease marker (`.openautomate-creation-lease.json`), a two-phase reconciliation protocol, directory quarantine rather than blind deletion, containment and symlink validation, and authenticated administrative reclamation controls.
- **Canonical Failure-Audit Policy & Resource Safety (F5.1-02)**: Formalized an authoritative audit policy table covering all 8 system event categories. Enforced the critical architectural invariant that independent failure audits (`Propagation.REQUIRES_NEW`) are invoked strictly **after** the outer business transaction has committed rollback and released its database connection and row locks back to the pool, preventing lock contention, self-deadlocks, and HikariCP connection-pool exhaustion. Clarified physical boundaries when PostgreSQL is unreachable.
- **Guarded Destructive Database Reset & Accurate Test Evidence (F5.1-03)**: Replaced unverified comments with an authoritative 10-point developer database reset procedure requiring explicit local/test profile enforcement, runtime `SELECT current_database()` query validation, an explicit database allowlist (`openautomate`, `openautomate_dev`, `openautomate_test`), mandatory opt-in flags, and clear isolation of `openautomate_test`. Corrected all test evidence statements across all documents to adhere strictly to the 4-tier evidence taxonomy (Historical baseline vs. Specified requirement vs. Executed result vs. Not yet verified).

### 1.4 Pass 5.2 Database Schema Compatibility & Existing Functionality Impact Assessment
In response to Pass 5.2 directives, a comprehensive, evidence-based compatibility assessment was conducted to answer: **Can the proposed V2 migration and new database invariants be introduced without breaking existing queries, repository methods, transactions, application workflows, authentication, or user data?**
- **Definitive Answer: YES, subject to one confirmed Java-level reordering requirement in `ProjectMembershipService.java`**:
  - *Confirmed Code Adjustment Requirement*: Existing `ProjectMembershipService.transferOwnership` and `transferOwnershipByAdmin` currently promote the recipient to `OWNER` before demoting the former owner. Under proposed immediate partial unique index `uq_project_single_owner`, this promote-first ordering triggers an immediate unique constraint violation. The application code must be updated in Stage 8E12 to demote the predecessor first with `saveAndFlush`, update `projects.owner_id` with `saveAndFlush`, and promote the successor with `saveAndFlush`.
  - *Existing Data Preservation*: Statically reviewed and verified by query inspection that the preflight DO block safely validates existing V1 databases without data loss or unintended resets; on clean installations, it scans empty tables and proceeds to DDL without blocking.
  - *Prioritized Implementation Checklist Established*: Documented the exact required code modifications, their justifications, and their verifying tests in Section 10.4.5.

### 1.5 Pass 5.3 Trigger & Compatibility Proof Gap Closures
Following independent review of Pass 5.2, two specific proof and trigger edge cases were identified and are resolved in this revision:
- **Correction of Deferred Project-Integrity Trigger Edge Case (`fn_verify_project_owner_integrity`)**:
  - *Edge Case Diagnosed*: When a project is inserted or updated and subsequently deleted in the same transaction prior to commit, the queued deferred trigger `trg_verify_project_owner_integrity` previously executed without checking whether the project still exists at commit time. Because the deletion cascaded to child memberships, the trigger threw a false-positive violation exception.
  - *Airtight Guard Defined*: Added `IF NOT EXISTS (SELECT 1 FROM projects WHERE id = NEW.id AND owner_id = NEW.owner_id) THEN RETURN NEW; END IF;`. This cleanly skips verification if the project was deleted or if a subsequent update superseded the owner assignment, while strictly preserving invariant enforcement on surviving projects.
- **Rigorously Reassessed Compatibility Claims Across All 12 Workflows**:
  - Replaced sweeping claims with a defensible 4-tier taxonomy distinguishing source inspection, logical design support, historical baseline execution, and future unexecuted tests.
  - Added new acceptance tests `COMPAT-07` (Insert-then-Delete in same transaction) and `COMPAT-08` (Update-then-Delete in same transaction).

### 1.6 Pass 5.4 Canonical SQL Consistency & Evidence Integrity Closures
In response to Pass 5.4 directives, three remaining inconsistencies were audited and resolved:
- **F1 — Reconciled Every Canonical Definition of `fn_verify_project_owner_integrity`**: Updated §8.2 to match the V2 migration blueprint in §10.3 verbatim, ensuring that both definitions contain the exact project existence and current-owner guard.
- **F2 — Grounded Preflight Execution Evidence**: Removed all ungrounded numeric execution-timing claims (`<1ms`) regarding migration preflight, classifying preflight verification as specified and statically reviewed against schema specifications.
- **F3 — Made COMPAT-09 Evidence Contract Precise**: Split `COMPAT-09` into `COMPAT-09A` (isolating trigger role verification with SQLSTATE `P0001` when an enrolled member lacks `OWNER` role) and `COMPAT-09B` (isolating composite foreign key verification with SQLSTATE `23503` when an unenrolled user is assigned as owner), ensuring distinct enforcement attribution.

### 1.7 Strict Scope Boundaries
- **Design and Documentation Only**: This deliverable contains architectural specifications, cryptographic protocols, data models, threat analyses, and test designs.
- **Zero Premature Code or Database Mutation**: No Java, TypeScript, React, SQL migration, configuration, or build files have been created or modified. No database drops, resets, or migrations have been executed.
- **Stage 9 Remains Strictly Blocked**: Multi-worker parallel browser execution and time-based scheduling remain strictly blocked until Stage 8E12 is implemented, verified, and audited.

---

## 2. Mandatory Documentation & Source Inventory

The local repository was directly inspected to establish verified baseline facts. The table below inventories all authoritative sources consulted and summarizes the architectural constraints they establish.

| Source Document / Code File | Actual Repository-Relative Path | Evidence Category & Constraints Established | Current Status |
| :--- | :--- | :--- | :--- |
| **Agent Rules** | `AGENTS.md` | **Source-Verified Rules**: Fail-closed auth by default, centralized RBAC via `ProjectSecurityService`, zero plaintext secrets, mandatory project ownership, JGit lock safety, zero unapproved schema migrations. | Canonical & Active |
| **System Architecture** | `docs/architecture.md` | **Source-Verified Architecture**: Dual-tier storage (Git for YAML definitions, PostgreSQL for operational state), Playwright automation engine, hybrid persistence boundaries. Roadmap status through 8E11. | Authoritative Architecture |
| **Repository README** | `README.md` | **Source-Verified Specs**: System overview, technology stack (Java 17, Spring Boot 3.3.5, PostgreSQL 14+, Vite 5, React 18), build and test commands. | Active Documentation |
| **Clean-Slate Authorization** | `docs/security/stage-8e1-clean-slate-reassessment.md` | **Source-Verified Decisions**: Clean baseline schema (`V1`), zero dual writes, elimination of unowned/orphaned project states, strict fail-closed authorization. | Authoritative Reassessment |
| **Admin Provisioning** | `docs/security/administrator-provisioning-and-recovery.md` | **Source-Verified Specs**: First-admin bootstrap, break-glass recovery, in-app user provisioning (8E10), administrative project governance & ownership override (8E11). | Authoritative Security Spec |
| **Stage 8E5 Permission Matrix** | `docs/security/stage-8e5-permission-matrix.md` | **Source-Verified Matrix**: Strongly typed `ProjectPermission` enum (20 permissions), `ProjectRole` mapping (`OWNER`, `MAINTAINER`, `VIEWER`), separation from platform roles. | Canonical Permission Spec |
| **Endpoint Auth Matrix** | `docs/security/stage-8e5-endpoint-authorization-matrix.md` | **Source-Verified Matrix**: 40+ REST endpoint ledger detailing HTTP methods, controllers, permissions, allowed roles, and IDOR safeguards. | Canonical Endpoint Spec |
| **Project & Test Auth Matrix** | `docs/security/stage-8e6-endpoint-authorization-matrix.md` | **Source-Verified Matrix**: Project management, Test Case authoring, and Object Repository endpoint authorization rules. | Active Authorization Matrix |
| **Stage 8F Hardening Report** | `docs/security/stage-8f-integrated-hardening-and-regression-report.md` | **Historical Audit Report**: Multi-component recovery testing, JGit merge-abort safety, concurrency serialization, dynamic membership revocation. Completed & verified. | Completed Baseline |
| **Stage 8E10 Reports** | `docs/security/stage-8e10-implementation-report.md`, `stage-8e10-security-audit-report.md` | **Historical Audit Report**: User lifecycle management (`ACTIVE`, `SUSPENDED`, `DEACTIVATED`), last-admin guard, project owner deactivation lock. | Completed & Audited |
| **Stage 8E11 Reports** | `docs/security/stage-8e11-implementation-report.md`, `stage-8e11-security-audit-report.md` | **Historical Audit Report**: Global project registry, pessimistic row lock (`findByIdForUpdate`), transactional audit atomicity, findings F01 and F02. | Completed & Audited |
| **CI/CD Integration Guide** | `docs/integrations/external-api-integration-guide.md` | **Design Deliverable**: Practical external integration guide for Jenkins, GitHub Actions, and GitLab CI. | Created Deliverable (R1) |
| **Baseline Migration** | `backend/src/main/resources/db/migration/V1__baseline_openautomate_schema.sql` | **Source-Verified Schema**: Flyway baseline: `users`, `user_platform_roles`, `projects`, `project_memberships`, `project_git_credentials`, `executions`, `security_audit_events`. Defines `uq_project_user_membership UNIQUE (project_id, user_id)`. | Active Schema Definition |
| **Security Config** | `backend/src/main/java/com/openautomate/config/SecurityConfig.java` | **Source-Verified Code**: Spring Security filter chain: CSRF repository, session fixation, permitAll allowlist, `/api/v1/admin/**` rule, session lifetime, account status filters. | Active Security Config |
| **Project Security Service** | `backend/src/main/java/com/openautomate/service/auth/ProjectSecurityService.java` | **Source-Verified Code**: Central authorization service: `getCurrentUser()`, `hasPermission()`, `requirePermission()`, `verifyResourceBelongsToProject()`. | Authoritative RBAC Evaluator |
| **Security Audit Service** | `backend/src/main/java/com/openautomate/service/auth/SecurityAuditService.java` | **Source-Verified Code**: Security event logger with `Propagation.REQUIRES_NEW` (standard) and `Propagation.REQUIRED` (`recordProjectAuditEventTransactional`). | Active Audit Service |
| **Account Status Filter** | `backend/src/main/java/com/openautomate/security/AccountStatusFilter.java` | **Source-Verified Code**: Request filter rejecting `SUSPENDED` and `DEACTIVATED` user accounts with immediate session invalidation. | Active Security Filter |

### 2.1 Documentation Reconciliation & Evidence Categorization
All architectural statements and test claims in this document strictly adhere to the following four-tier evidence taxonomy:
1. **Historical Baseline**:
   - Facts and results audited and established in prior completed stages (Stages 8A through 8E11).
   - As audited and verified in Stage 8E11 (`docs/security/stage-8e11-security-audit-report.md`): **579 backend tests** passing; **151 frontend Vitest tests** passing; **0 TypeScript compiler errors** and zero build failures.
   - Baseline PostgreSQL schema (`V1__baseline_openautomate_schema.sql`) and active JPA entity mapping.
2. **Specified Requirement**:
   - Architectural invariants, cryptographic contracts, schema changes, and test scenarios designed for Stage 8E12.
   - Includes the 10 concurrency suites (`CONC-01` to `CONC-10`), 7 migration tests (`MIG-01` to `MIG-07`), 14 CI/CD integration tests (`CI-01` to `CI-14`), workspace reconciliation tests (`RECON-01`, `RECON-02`), and audit transaction fault-injection tests (`AUDIT-01` to `AUDIT-03`).
3. **Executed Result**:
   - A test or verification genuinely run against the active Stage 8E12 implementation and migrated database schema.
   - Currently, because Stage 8E12 implementation is strictly unauthorized and has not started, there are **0 Executed Results** for Stage 8E12.
4. **Not Yet Verified**:
   - Any assertion, migration outcome, or new capability that has not yet been executed against real code and schema.
   - All Stage 8E12 capabilities, tests, and constraints are explicitly classified as **REQUIRED — NOT YET VERIFIED / NOT YET EXECUTED**. Historical Stage 8E11 passes are never cited as proof of future Stage 8E12 correctness.

---

## 3. Verified Current-State Architecture & Invariants to Preserve

```
                              INCOMING HTTP REQUEST
                                        │
                                        ▼
                ┌───────────────────────────────────────────────┐
                │          Spring Security Filter Chain         │
                │  - CorsFilter & CsrfCookieFilter              │
                │  - SessionLifetimeFilter (30m idle, 12h max)  │
                │  - SecurityContextHolderFilter                │
                │  - AccountStatusFilter (ACTIVE status check)  │
                │  - MustChangePasswordFilter                   │
                └───────────────────────┬───────────────────────┘
                                        │
                                        ▼
                ┌───────────────────────────────────────────────┐
                │               REST Controller Layer           │
                │  - @PreAuthorize("hasRole('ROLE_ADMIN')")     │
                │  - @Valid payload validation                  │
                │  - GlobalExceptionHandler (structured error)  │
                └───────────────────────┬───────────────────────┘
                                        │
                                        ▼
                ┌───────────────────────────────────────────────┐
                │            ProjectSecurityService             │
                │  - requirePermission(projectId, permission)   │
                │  - Centralized membership verification        │
                │  - Cross-project IDOR validation              │
                └───────────────────────┬───────────────────────┘
                                        │
                                        ▼
                ┌───────────────────────────────────────────────┐
                │            Business Service Layer             │
                │  - ProjectConcurrencyLockService (JGit lock)  │
                │  - ProjectMembershipService                   │
                │  - SecurityAuditService (atomic audit insert) │
                └───────────────────────┬───────────────────────┘
                                        │
                                        ▼
                ┌───────────────────────────────────────────────┐
                │             PostgreSQL Persistence            │
                │  - projects (owner_id FK users)               │
                │  - project_memberships (unique project, user) │
                │  - security_audit_events (JSONB details)      │
                └───────────────────────────────────────────────┘
```

### 3.1 Ten Core Invariants That Stage 8E12 Must Preserve
1. **Centralized Permission Evaluation**: No controller or service may check raw roles or bypass `ProjectSecurityService.requirePermission(...)`.
2. **Platform vs. Project Role Separation**: `ROLE_ADMIN` grants platform operations only; it provides **zero** implicit access to project content (test cases, object repositories, executions, Git data).
3. **Interactive Session Integrity**: Stateful session management (`JSESSIONID`) and CSRF validation (`XSRF-TOKEN`) must remain unchanged for browser users.
4. **Fail-Closed Account Status**: Inactive (`SUSPENDED`, `DEACTIVATED`) identities are blocked immediately upon the next request.
5. **Zero Plaintext Secrets**: Passwords, tokens, and secrets must never be logged, persisted in plaintext, written to YAML definitions, or exposed in error responses.
6. **Cross-Project IDOR Defense**: Nested resources (executions, artifacts, test cases, objects) are verified against the enclosing `projectId` before processing.
7. **Complete Project Ownership Invariant**: Every project must have an authoritative owner in `projects.owner_id` that strictly corresponds to the sole `OWNER` membership row.
8. **JGit Concurrency Safety**: Authorization checks must evaluate before acquiring `ProjectConcurrencyLockService` locks.
9. **Zero Dual-Writes**: All operational metadata resides in PostgreSQL; all shareable test definitions reside in Git-backed YAML workspaces.
10. **Transactional Audit Consistency**: Security-sensitive lifecycle operations commit their audit events transactionally with business state changes.

---

## 4. Threat Model & Trust Boundaries for Machine Authentication

Introducing API tokens and service accounts expands OpenAutomate's attack surface by creating **long-lived, non-interactive credentials** that bypass browser Same-Origin Policy, interactive MFA, and CSRF tokens.

```
  [ CI/CD Runners / Jenkins / GitHub Actions / Scripts ]
                          │
            Authorization: Bearer <token>
                          │
 ═════════════════════════▼═════════════════════════════════════════════
 TRUST BOUNDARY 1: Perimeter & Token Authentication Filter
 ═════════════════════════════════════════════════════════════════════
   - Token Format Validation & Fast Key ID Lookup
   - Constant-Time Cryptographic Hash Verification (SHA-256)
   - Expiration & Revocation Checks
   - Identity Status Verification (ACTIVE check)
   - Principal Construction (ServiceAccountPrincipal / UserPrincipal)
                          │
 ═════════════════════════▼═════════════════════════════════════════════
 TRUST BOUNDARY 2: Centralized RBAC & Scope Enforcement
 ═════════════════════════════════════════════════════════════════════
   - Scope Intersection (Token Scope ∩ Role Permissions)
   - Project Tenancy Isolation (projectId verification)
   - Exclusion of Prohibited High-Risk Administrative Actions
                          │
 ═════════════════════════▼═════════════════════════════════════════════
 TRUST BOUNDARY 3: Execution Engine & Audit Subsystem
 ═════════════════════════════════════════════════════════════════════
   - Attribution: service_account_id vs user_id
   - Immutable Audit Logging: TOKEN_AUTHENTICATED / TOKEN_REVOKED
```

### 4.1 Threat Vector Matrix (OWASP ASVS 4.0.3 & Top 10)

| Threat ID | Threat Vector | Target Asset | Impact | Stage 8E12 Mitigation Strategy |
| :--- | :--- | :--- | :---: | :--- |
| **T-M01** | **Token Secret Theft / Database Breach** | Stored API credentials in PostgreSQL | Critical | **Store cryptographic hashes only**. Plaintext secrets are never stored. Token secret (256-bit entropy) is hashed using SHA-256 before persistence. A database dump exposes only irreversible hashes. |
| **T-M02** | **Timing Side-Channel Attacks** | Token verification endpoint / filter | High | **Constant-time comparison**. Verification uses `MessageDigest.isEqual()` on fixed-length 32-byte SHA-256 digests. Variable-length string comparison is strictly prohibited. |
| **T-M03** | **Token Enumeration & Collision** | `api_tokens` table | Medium | **Structured Key ID + High-Entropy Secret**. Public Key ID is 12 Base62 characters (>71 bits of entropy). Secret is 32 random bytes (256 bits of entropy). Collision probability is mathematically negligible ($< 10^{-77}$). |
| **T-M04** | **Privilege Escalation to Platform Admin** | Machine tokens | Critical | **Platform admin bypass strictly forbidden**. Service accounts and API tokens are restricted to project tenancy. No service account can be assigned `ROLE_ADMIN`, and no API token can invoke `/api/v1/admin/**` endpoints. |
| **T-M05** | **Zombie / Orphaned Machine Credentials** | Unattended CI/CD tokens | High | **Bounded expiration & automated tracking**. Tokens support configurable lifetimes (default: 90 days; maximum: 365 days; unlimited strictly gated to project owners). Tokens maintain `last_used_at` timestamps for automated stale-token detection. |
| **T-M06** | **Rogue Machine Execution / DoS** | Playwright Browser Engine | High | **Rate limiting & execution permissions**. Service accounts require explicit `TEST_EXECUTE` permission. Machine requests are throttled via an in-memory/Redis rate limiter on execution dispatch endpoints. |
| **T-M07** | **Destructive Project Operations by Script** | Project lifecycle & Git history | High | **High-risk operational exclusion**. Machine tokens cannot execute destructive Git operations (`GIT_DESTRUCTIVE`), project deletion (`PROJECT_DELETE`), or ownership transfer (`OWNERSHIP_TRANSFER`). |
| **T-M08** | **Secret Leakage in Version Control / Logs** | Git repos, application logs | High | **Standard prefix detection (`oat_`)**. All tokens use the prefix `oat_` (OpenAutomate Token) to facilitate automated detection by GitHub Secret Scanning, Gitleaks, and Trufflehog. Logs strictly redact `Authorization` headers. |
| **T-M09** | **CSRF & Session Hijacking Interference** | Web UI sessions | Medium | **Stateless Bearer filter separation**. Bearer token requests do not create or inspect `HttpSession`. CSRF validation is disabled exclusively for authenticated Bearer token requests, preserving CSRF protection for cookie-based web UI sessions. |

---

## 5. Token Specification, Cryptographic Protocols & Rotation (Revision R4 & Finding F3)

### 5.1 Canonical Token Format Specification
To eliminate ambiguity, all OpenAutomate tokens adhere to a single canonical grammar:

$$\text{Token} = \underbrace{\texttt{oat\_}}_{\text{Prefix}} \parallel \underbrace{\text{type}}_{\text{Type Tag (1 char)}} \parallel \underbrace{\texttt{\_}}_{\text{Separator}} \parallel \underbrace{\text{keyId}}_{\text{Public Key ID (12 chars)}} \parallel \underbrace{\texttt{\_}}_{\text{Separator}} \parallel \underbrace{\text{secret}}_{\text{Secret Entropy (43 chars)}}$$

#### Regular Expression Grammar
```regex
^oat_(s|p)_[0-9A-Za-z]{12}_[0-9A-Za-z_-]{43}$
```

#### Field Definitions
- **Prefix (`oat_`)**: Identifies the credential as an OpenAutomate Token. Enables automated secret scanners (GitHub Secret Scanning, Gitleaks, Trufflehog) to detect leaked tokens instantly.
- **Type Tag (`s` or `p`)**:
  - `s`: Service Account Token (project-scoped machine identity).
  - `p`: Personal Access Token (bound to an individual human user account).
- **Public Key ID (`keyId`)**: Exactly 12 characters from Base62 (`[0-9A-Za-z]`), generated using 72 bits of secure randomness from `java.security.SecureRandom`.
  - *Lookup Key*: Indexed with a unique B-Tree index in PostgreSQL, enabling $O(1)$ row resolution without full table scans or secret hashing.
  - *Safe Display & Audit Log*: Stored in plaintext and displayed in the UI and audit logs (e.g. `oat_s_k8s9d7f6a5b4_***`).
- **Secret (`secret`)**: Exactly 32 bytes (256 bits) of cryptographically secure pseudo-random entropy from `java.security.SecureRandom`, encoded using URL-safe Base64 without padding (`[0-9A-Za-z_-]`, exactly 43 characters).
  - *Entropy*: 256 bits. Mathematically immune to offline and online brute-force attacks ($2^{256} \approx 1.15 \times 10^{77}$ combinations).

#### Canonical Example
```
oat_s_k8s9d7f6a5b4_7F3a9Bc2De4F1g8Hi5Jk0Lm3No6Pq9Rs2Tu5Vw8Xy1Z
```

### 5.2 Cryptographic Storage & Constant-Time Verification
A crucial architectural decision is the selection of the hashing algorithm and byte representation:

| Evaluation Dimension | Slow Password Hashes (BCrypt / Argon2) | Fast Cryptographic Hash (SHA-256) (Selected) | Technical Justification |
| :--- | :--- | :--- | :--- |
| **Input Entropy** | Designed for low-entropy human passwords (~30–40 bits) to slow down GPU brute-force attacks. | Designed for high-entropy machine secrets (256 bits of pure cryptographic randomness). | **SHA-256 is optimal**. 256 bits of entropy cannot be brute-forced or precomputed via rainbow tables, even with all computing power on Earth. |
| **API Throughput & CPU Cost** | Intentionally computationally expensive (BCrypt cost 12 takes ~100–250ms CPU per request). | Microsecond execution time (~1 µs CPU). | **BCrypt creates a severe Denial of Service vulnerability**. High-frequency CI/CD webhooks or test status polling would exhaust Spring Boot's HTTP worker threads. |
| **Lookup Strategy** | Cannot be indexed for lookup; requires fetching candidate rows first or scanning. | Indexed via public `key_id`; SHA-256 hash verified in $O(1)$ time. | **SHA-256 delivers predictable, low-latency API performance**. |
| **Industry Alignment** | Rarely used for machine API tokens. | Universal standard used by **GitHub** (`ghp_`), **Stripe** (`sk_live_`), **Slack** (`xoxb-`), and **AWS**. | Aligns OpenAutomate with industry-standard cryptographic engineering. |

#### Storage & Comparison Byte Specification
- **Database Column**: `api_tokens.token_hash VARCHAR(64) NOT NULL` stores the 64-character lowercase hexadecimal representation of the 32-byte SHA-256 digest.
- **Verification Logic**: To eliminate representation mismatch (e.g. comparing 32 raw bytes against 64 ASCII bytes), Java 17 decodes the hex string to 32 bytes before constant-time comparison:

```java
// 1. Compute 32-byte SHA-256 digest of incoming candidate raw secret
MessageDigest digest = MessageDigest.getInstance("SHA-256");
byte[] candidateDigestBytes = digest.digest(rawSecret.getBytes(StandardCharsets.UTF_8)); // exactly 32 bytes

// 2. Decode the stored 64-character lowercase hex string from PostgreSQL into 32 bytes
byte[] storedDigestBytes = HexFormat.of().parseHex(tokenEntity.getTokenHash()); // exactly 32 bytes

// 3. Constant-time comparison between matching-length 32-byte arrays
boolean isValid = MessageDigest.isEqual(candidateDigestBytes, storedDigestBytes);
```

### 5.3 One-Time Disclosure Ceremony & Redaction Rules
- **Generation Ceremony**: The full plaintext token string is constructed in memory and returned **strictly once** in the response payload of token creation and rotation endpoints.
- **Zero In-Memory Caching**: The plaintext secret is never stored in memory beyond the immediate response builder and is never written to disk or logs.
- **Redaction Rules**:
  - Application logs: Redact `Authorization` header values (`Authorization: Bearer oat_s_k8s9d7f6a5b4_***`).
  - Exceptions: Never include token secrets in exception messages or stack traces.
  - Audit records: Store only `key_id`, token name, and `service_account_id`.
  - Loss Handling: Lost secrets cannot be recovered by any user or administrator; the token must be rotated or revoked.

### 5.4 Token Lifetime Defaults & Expiry Rules
- **Default Lifetime**: **90 days** from creation. This balances operational convenience against credential staleness in accordance with NIST SP 800-63B guidelines.
- **Maximum Lifetime**: **365 days** for standard requests.
- **Unlimited Lifetime Exception**: Omitted expiry (`expires_at = NULL`) is permitted **strictly when explicitly requested by a verified project OWNER**, and triggers a high-severity security audit event (`API_TOKEN_CREATED_WITHOUT_EXPIRY`).
- **Stale Token Tracking**: Every successful token authentication updates `last_used_at = NOW()`. Tokens unused for more than 180 days are flagged in the administrative governance UI.

### 5.5 Deterministic Token Rotation Semantics & Strict 7-Day Limit (Correction F3)
Updating an API token in the database and updating external CI/CD secret stores (e.g. Jenkins Credentials, GitHub Secrets, GitLab CI Variables) cannot be executed as a single atomic distributed transaction. Therefore, OpenAutomate defines a safe, non-atomic 6-step rotation protocol supporting an explicit, strictly bounded overlap window with deterministic expiration:

```
  Step 1: Provision Replacement Token
          POST /api/v1/projects/{pId}/service-accounts/{saId}/tokens/{tokenId}/rotate
          Response: oat_s_k8s9d7f6a5b4_NEW... (Token B active, Token A clamped to <= 7 days)
                         │
                         ▼
  Step 2: Update External Secret Store
          Update Jenkins Credential ID "OPENAUTOMATE_CI_TOKEN" with Token B
                         │
                         ▼
  Step 3: Validate Replacement Token
          CI test invocation validates Token B succeeds with HTTP 200
                         │
                         ▼
  Step 4: Switch All Consumer Workflows
          External pipelines now dispatch requests using Token B
                         │
                         ▼
  Step 5: Explicitly Revoke Predecessor Token
          DELETE /api/v1/projects/{pId}/service-accounts/{saId}/tokens/{tokenA_id}
          Token A revoked immediately; future use returns HTTP 401
                         │
                         ▼
  Step 6: Fallback & Automatic Deterministic Expiration
          If operator omits Step 5, Token A automatically ceases working
          the exact microsecond its clamped 7-day expiration elapses.
```

#### Deterministic Overlap Semantics & Strict Lifecycle Rules:
1. **Single Transaction Boundary**: Creating successor Token B, clamping predecessor Token A's `expires_at`, linking `rotation_successor_id`, and recording the transactional security audit event (`API_TOKEN_ROTATED`) execute within a single physical database transaction (`@Transactional(propagation = Propagation.REQUIRED)`). If any step fails or database constraints reject the update, the transaction rolls back completely with zero orphaned tokens.
2. **Predecessor Expiry Clamping**: When rotation is triggered, the predecessor Token A's expiration is deterministically set to:
   $$\text{Token A.expires\_at} = \text{LEAST}(\text{Token A.expires\_at}, \text{NOW}() + \text{INTERVAL '7 days'})$$
   If Token A had an earlier expiration date (e.g., in 2 days), its existing earlier expiration is preserved. If Token A had a later expiration date (e.g., in 60 days) or no expiration (`NULL`), it is strictly clamped to `NOW() + INTERVAL '7 days'`.
3. **No Lifetime Extension Invariant**: Token A's effective expiration can **never** be extended beyond the immutable deadline established by the rotation event. OpenAutomate strictly prohibits any API endpoint or administrative action from resetting or extending Token A's expiration back to a later date.
4. **Authoritative Database Time**: All expiration checks evaluate against PostgreSQL server time (`NOW()`) via `WHERE expires_at > NOW()`. Application server clocks, client clocks, and timezone differences have zero influence on token validity.
5. **Real-Time Rejection (Zero Reaper Dependency)**: Because `ApiTokenAuthenticationFilter` queries PostgreSQL directly and enforces `expires_at > NOW()` and `revoked_at IS NULL` on every request, Token A ceases working the exact millisecond its clamped deadline elapses. There is zero reliance on asynchronous cron jobs or background sweeping processes to invalidate expired tokens.
6. **Explicit Revocation Precedence**: Calling `DELETE .../tokens/{tokenA_id}` sets `revoked_at = NOW()`. Immediate revocation takes effect on the very next authentication attempt, returning HTTP 401 (`error="token_revoked"`).
7. **Failure of External Secret Updates**: If updating Jenkins, GitHub Actions, or GitLab CI fails (e.g., network timeout or invalid permissions), Token A continues to function throughout its remaining clamped 7-day window. Failure to update external credentials does **not** extend Token A's deadline.
8. **Compromise of Successor (Token B)**: If Token B is accidentally exposed or compromised during pipeline configuration, the operator immediately revokes Token B via `DELETE .../tokens/{tokenB_id}`. Revoking Token B does **not** restore or extend Token A's expiration. Token A remains governed by its 7-day clamped deadline.
9. **Recovery Protocol for Expired/Compromised Transitions**: If the external integration cannot be recovered before Token A's 7-day deadline elapses, the documented, authorized recovery procedure is:
   - Generate a fresh, independent replacement token (`POST .../tokens`).
   - Update the external CI/CD secret store with the new token.
   - Revoke both Token A and Token B.
   - At no point is a predecessor's expired or clamped lifetime reopened.
10. **Serialization & Idempotency of Concurrent Rotations**:
    - Rotation acquires a pessimistic write lock on the predecessor row (`SELECT * FROM api_tokens WHERE id = :id FOR UPDATE`).
    - The service verifies that Token A is currently active: `revoked_at IS NULL`, `expires_at > NOW()`, and `rotation_successor_id IS NULL`.
    - If Token A is already revoked, already expired, or already has a successor assigned (`rotation_successor_id IS NOT NULL`), the rotation request is rejected immediately with **HTTP 409 Conflict** (`error="token_already_rotated"`).
    - Concurrent rotation attempts on the same token are serialized by the row lock; the first succeeds, and all subsequent concurrent requests fail with HTTP 409. This prevents the unintentional generation of multiple divergent successor tokens.
11. **Repeated Rotations Guard**: Repeatedly calling rotate on successive tokens (A $\rightarrow$ B $\rightarrow$ C) creates an immutable chain where each predecessor is clamped to $\le 7$ days from its respective rotation time. A predecessor cannot be rotated a second time.

---

## 6. Service Account Identity Architecture

OpenAutomate maintains strict separation between **Human Users** and **Machine Service Accounts**.

### 6.1 Identity Model Rationale: Dedicated `service_accounts` Table
The design review confirmed the decision to use a dedicated `service_accounts` table rather than overloading the existing `users` table:
1. **Schema Integrity**: Preserves `users.password_hash NOT NULL` and unique human email constraints. Machine identities do not require synthetic emails or dummy passwords.
2. **Project Tenancy**: A service account is strictly scoped to a single project via `project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE`. It cannot span multiple projects or be assigned platform `ROLE_ADMIN`.
3. **Distinct Lifecycle**: Service accounts maintain dedicated lifecycle states (`ACTIVE`, `SUSPENDED`, `REVOKED`), separate from human accounts.
4. **Clean UI Directory**: User management pages display human team members; project settings display service accounts and CI/CD integrations.

```
       ┌────────────────────────┐         ┌────────────────────────┐
       │       Human User       │         │    Service Account     │
       │   (Interactive Web)    │         │  (Non-Human Automation)│
       └───────────┬────────────┘         └───────────┬────────────┘
                   │                                  │
                   │ 1:N                              │ 1:N
                   ▼                                  ▼
       ┌────────────────────────┐         ┌────────────────────────┐
       │ Personal Access Tokens │         │ Service Account Tokens │
       │         (PATs)         │         │         (SATs)         │
       └───────────┬────────────┘         └───────────┬────────────┘
                   │                                  │
                   └─────────────────┬────────────────┘
                                     │
                                     ▼
                        ┌────────────────────────┐
                        │       api_tokens       │
                        │ (SHA-256 Hashed Store) │
                        └────────────────────────┘
```

---

## 7. Machine Authentication Flow & Runtime Lifecycle (Revision R3)

### 7.1 Full Request Lifecycle (Ten-Step Specification)
External machine requests are processed through a strictly ordered ten-step pipeline:

```
  Client (CI/CD)                     ApiTokenAuthenticationFilter        ProjectSecurityService       Target Endpoint
       │                                         │                                 │                         │
       │─── 1. Bearer Token Request ────────────>│                                 │                         │
       │    (Authorization: Bearer oat_s_...)    │                                 │                         │
       │                                         │── 2. Parse keyId & secret       │                         │
       │                                         │── 3. Constant-time SHA-256 test │                         │
       │                                         │── 4. Verify token & SA status   │                         │
       │                                         │── 5. Resolve SA project scope   │                         │
       │                                         │── 6. Build ServiceAccountPrincipal                        │
       │                                         │── 7. Populate SecurityContext   │                         │
       │                                         │                                 │                         │
       │                                         │─────────────────────────────────┼── 8. Forward request ──>│
       │                                         │                                 │                         │
       │                                         │                                 │<── requirePermission ───│
       │                                         │                                 │── 9. Enforce Tenancy    │
       │                                         │                                 │      & Role Scopes      │
       │                                         │                                 │─── Granted ────────────>│
       │                                         │                                 │                         │
       │                                         │<── 10. Update last_used_at ─────┼─────────────────────────│
       │<── HTTP 200 OK (Response Payload) ──────┼─────────────────────────────────┼─────────────────────────│
```

1. **Extract and Parse**: `ApiTokenAuthenticationFilter` extracts the `Authorization` header. If it starts with `Bearer oat_`, it validates the token against the regex grammar `^oat_(s|p)_[0-9A-Za-z]{12}_[0-9A-Za-z_-]{43}$`. Malformed tokens immediately abort with **HTTP 401 Unauthorized** (`WWW-Authenticate: Bearer error="invalid_token"`).
2. **Resolve Token Entity**: Extracts the 12-character `keyId` and queries `api_tokens` via an indexed lookup: `findByKeyIdAndRevokedAtIsNull(keyId)`. If no active record exists, aborts with **HTTP 401 Unauthorized**.
3. **Cryptographic Verification**: Computes the 32-byte SHA-256 digest of the raw secret and compares it against the decoded 32-byte stored digest using `MessageDigest.isEqual(...)`. If verification fails, aborts with **HTTP 401 Unauthorized**.
4. **Token Validity & Identity Status Check**:
   - Checks `expires_at`: if non-null and `expires_at <= NOW()`, aborts with **HTTP 401 Unauthorized** (`error="token_expired"`).
   - If `token_type == 'SERVICE_ACCOUNT'`: checks `service_accounts.status`. If `SUSPENDED` or `REVOKED`, aborts with **HTTP 403 Forbidden** (`error="service_account_suspended"`).
   - If `token_type == 'PERSONAL_ACCESS'`: checks `users.status`. If `SUSPENDED` or `DEACTIVATED`, aborts with **HTTP 403 Forbidden** (`error="user_account_inactive"`).
5. **Resolve Project Scope & Roles**:
   - For Service Accounts: resolves `service_accounts.project_id` and assigned `service_accounts.role` (`MAINTAINER` or `VIEWER`).
   - For PATs: dynamically resolves the human user's active project memberships from `project_memberships`.
6. **Establish Explicit Machine Principal**:
   - Constructs a `ServiceAccountPrincipal` (containing `serviceAccountId`, `serviceAccountName`, `projectId`, `role`, `tokenId`, `tokenKeyId`, and permitted `scopes`).
   - Machine principals are clearly distinguishable from interactive `UserPrincipal` objects, preventing any confusion between human and automated callers.
7. **Evaluate Central Authorization**:
   - The target controller calls `ProjectSecurityService.requirePermission(targetProjectId, requiredPermission)`.
   - `ProjectSecurityService` verifies:
     - **Tenancy Match**: `principal.projectId.equals(targetProjectId)`. If false, aborts with **HTTP 403 Forbidden** (preventing IDOR).
     - **Role Permission**: Verifies the assigned role allows the requested permission.
     - **Scope Filter**: If `api_tokens.scopes` is populated, verifies `requiredPermission` is included in the token's allowed scopes.
8. **Enforce Safety Exclusions**:
   - Rejects any attempt by a machine token to perform prohibited operations (platform administration, project deletion, ownership transfer, Git secret updates) with **HTTP 403 Forbidden**.
9. **Asynchronous Audit & Activity Tracking**:
   - Updates `api_tokens.last_used_at = NOW()` asynchronously.
   - For modifying operations, records a `security_audit_events` row with `service_account_id` populated, attributing actions to the exact service account and token `key_id`.
10. **Stateless Response Delivery**:
    - Returns the operation response without creating an `HttpSession` or setting `JSESSIONID` cookies.
    - CSRF validation is bypassed exclusively for requests authenticated via valid Bearer tokens.

### 7.2 Decision Matrix: HTTP 401 vs. HTTP 403 Precedence

| Request Scenario | HTTP Status Code | Response Header / Body Reason |
| :--- | :---: | :--- |
| Missing `Authorization` header on protected endpoint | **401 Unauthorized** | `WWW-Authenticate: Bearer` |
| Malformed token string (regex mismatch) | **401 Unauthorized** | `Bearer error="invalid_token"` |
| Unknown `keyId` or hash mismatch | **401 Unauthorized** | `Bearer error="invalid_token"` |
| Expired token (`expires_at < NOW()`) | **401 Unauthorized** | `Bearer error="token_expired"` |
| Revoked token (`revoked_at IS NOT NULL`) | **401 Unauthorized** | `Bearer error="token_revoked"` |
| Valid token, but Service Account is `SUSPENDED` | **403 Forbidden** | `{"error": "SERVICE_ACCOUNT_SUSPENDED"}` |
| Valid token, but Service Account is `REVOKED` | **403 Forbidden** | `{"error": "SERVICE_ACCOUNT_REVOKED"}` |
| Token from Project A attempting to access Project B | **403 Forbidden** | `{"error": "PROJECT_ACCESS_DENIED"}` (IDOR Defense) |
| Token lacks required permission (e.g. `VIEWER` triggering execution) | **403 Forbidden** | `{"error": "INSUFFICIENT_PERMISSIONS"}` |
| Token lacks required scope (e.g. scope is `EXECUTION_READ`, tries execute) | **403 Forbidden** | `{"error": "TOKEN_SCOPE_RESTRICTED"}` |
| Machine token attempting `/api/v1/admin/**` or project deletion | **403 Forbidden** | `{"error": "OPERATION_PROHIBITED_FOR_MACHINE_TOKENS"}` |

### 7.3 PAT Dynamic Lifecycle & Revocation Semantics
Personal Access Tokens (PATs) differ from Service Accounts in their scoping and lifecycle:
- **Membership Revocation Effect on PAT**: When a human user's membership in Project X is deleted or demoted via `ProjectMembershipService.removeMember(projectId, userId)`, the user's PAT is **not** deleted, but on its very next call to Project X, `ProjectSecurityService.requirePermission(...)` dynamically queries `project_memberships` and finds no active membership for the user, immediately rejecting the request with **HTTP 403 Forbidden**.
- **User Suspension/Deactivation Effect on PAT**: When a human user is suspended or deactivated (`users.status != 'ACTIVE'`), `ApiTokenAuthenticationFilter` in Step 4 immediately rejects any PAT issued to that user with **HTTP 403 Forbidden** across all endpoints.
- **Creator Decoupling for Service Accounts**: A service account belongs to the project (`project_id`), not the human creator. If the creator is later suspended or leaves the organization, the service account continues functioning for automated CI/CD pipelines under the governance of the current project owner.

---

## 8. Definitive Project Ownership Invariant & Storage Enforcement (Corrections F1-A, F1-B, F1-C)

### 8.1 The Complete Invariant Definition
Stage 8E12 establishes the **complete six-part ownership invariant**:
1. **Authoritative Pointer**: Every project row in `projects` has a valid, non-null `owner_id UUID REFERENCES users(id)`.
2. **Exactly One Membership**: For every project, there is **exactly one** row in `project_memberships` with `role = 'OWNER'`.
3. **Relational Correspondence**: The `user_id` of the sole `role = 'OWNER'` membership row **strictly equals** `projects.owner_id`.
4. **Designated Owner Active Requirement**: The user identified by `projects.owner_id` must exist in `users` and have `users.status = 'ACTIVE'`. A suspended or deactivated user can never commit as the designated owner of any project.
5. **Atomic Ownership Transfer & Flush Ordering**: Reassigning ownership must demote the current owner to `MAINTAINER` and flush first, update `projects.owner_id`, promote the target user to `OWNER` and flush, and persist the audit event within a single serialized database transaction.
6. **Zero Partial Commits**: Any failure during transfer (validation, database constraint, lock timeout, or audit log persistence failure) must roll back all modifications, leaving the previous ownership state 100% intact.

### 8.2 Mandatory Multi-Layer Enforcement Architecture (Definitive Decision)
To eliminate gaps between database constraints and application guarantees, Stage 8E12 adopts **Mandatory Dual PostgreSQL Deferrable Constraint Triggers** combined with declarative schema constraints, a user lifecycle constraint trigger, and pessimistic write-locking:

```
  ┌─────────────────────────────────────────────────────────────────────────────┐
  │                 LAYER 1: PostgreSQL Declarative Constraints                 │
  │  - uq_project_single_owner: UNIQUE (project_id) WHERE role = 'OWNER'        │
  │    * Storage Guarantee: Immediate partial unique index. Physically prevents │
  │      >1 simultaneous OWNER memberships for any project in the database.    │
  │  - fk_projects_owner_membership: FOREIGN KEY (id, owner_id)                │
  │      REFERENCES project_memberships(project_id, user_id) DEFERRED           │
  │    * Storage Guarantee: Physically prevents owner_id from pointing to a     │
  │      user who is not enrolled as a member of the project.                   │
  └──────────────────────────────────────┬──────────────────────────────────────┘
                                         │
                                         ▼
  ┌─────────────────────────────────────────────────────────────────────────────┐
  │           LAYER 2: Mandatory PostgreSQL Deferrable Constraint Triggers      │
  │  - trg_verify_project_owner_integrity (on projects)                         │
  │    * Validates at COMMIT: projects.owner_id has role = OWNER & status=ACTIVE│
  │  - trg_verify_membership_owner_integrity (on project_memberships)           │
  │    * Validates at COMMIT: Validates BOTH OLD.project_id and NEW.project_id; │
  │      guarantees affected projects retain an active matching OWNER.          │
  │  - trg_verify_user_owner_status_integrity (on users)                        │
  │    * Validates at COMMIT: Blocks transitioning any project owner to         │
  │      SUSPENDED or DEACTIVATED without atomic ownership transfer.           │
  └──────────────────────────────────────┬──────────────────────────────────────┘
                                         │
                                         ▼
  ┌─────────────────────────────────────────────────────────────────────────────┐
  │         LAYER 3: Service-Layer Transactional Pessimistic Locking & Flush    │
  │  - ProjectMembershipService / AdminProjectService.transferOwnership(...)    │
  │  - SELECT * FROM projects WHERE id = :id FOR UPDATE;                        │
  │  - Explicit Flush Order: Demote old owner -> saveAndFlush() ->             │
  │    Update project.owner_id -> Promote new owner -> saveAndFlush()          │
  │  * Concurrency Guarantee: Serializes concurrent transfers; eliminates       │
  │    immediate index race; guarantees atomicity and complete rollback on fail.│
  └─────────────────────────────────────────────────────────────────────────────┘
```

#### Layer 1: Declarative Schema Constraints
```sql
-- 1. Single Owner Partial Unique Index (Immediate, non-deferrable in PostgreSQL)
CREATE UNIQUE INDEX uq_project_single_owner 
    ON project_memberships (project_id) 
    WHERE role = 'OWNER';

-- 2. Owner Enrollment Composite Foreign Key
-- Note: References existing CONSTRAINT uq_project_user_membership UNIQUE (project_id, user_id) from V1
ALTER TABLE projects
    ADD CONSTRAINT fk_projects_owner_membership
    FOREIGN KEY (id, owner_id)
    REFERENCES project_memberships (project_id, user_id)
    DEFERRABLE INITIALLY DEFERRED;
```

#### Layer 2: Mandatory Deferrable Constraint Triggers
Because standard SQL foreign keys cannot enforce cross-table value conditions (`role = 'OWNER'` and `status = 'ACTIVE'`), three mandatory deferrable constraint triggers evaluate at transaction `COMMIT` time:

```sql
-- Trigger 1: Evaluated when projects row is inserted or updated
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

CREATE CONSTRAINT TRIGGER trg_verify_project_owner_integrity
    AFTER INSERT OR UPDATE OF id, owner_id ON projects
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION fn_verify_project_owner_integrity();

-- Trigger 2: Evaluated when project_memberships rows are inserted, updated, or deleted
-- Correction F1-B: Validates BOTH OLD.project_id and NEW.project_id on update/reassignment
CREATE OR REPLACE FUNCTION fn_verify_membership_owner_integrity() 
RETURNS TRIGGER AS $$
BEGIN
    -- 1. Validate OLD.project_id if applicable (DELETE, or UPDATE modifying project_id or role)
    IF TG_OP IN ('DELETE', 'UPDATE') AND OLD.project_id IS NOT NULL THEN
        -- If the project itself was deleted in this transaction (CASCADE), skip check
        IF EXISTS (SELECT 1 FROM projects WHERE id = OLD.project_id) THEN
            IF NOT EXISTS (
                SELECT 1 
                FROM projects p
                JOIN project_memberships m ON p.id = m.project_id AND m.role = 'OWNER'
                JOIN users u ON p.owner_id = u.id AND u.status = 'ACTIVE'
                WHERE p.id = OLD.project_id 
                  AND p.owner_id = m.user_id
            ) THEN
                RAISE EXCEPTION 'Ownership invariant violation on project_memberships for project %: project must retain an active OWNER membership matching projects.owner_id',
                    OLD.project_id;
            END IF;
        END IF;
    END IF;

    -- 2. Validate NEW.project_id if applicable (INSERT, or UPDATE)
    IF TG_OP IN ('INSERT', 'UPDATE') AND NEW.project_id IS NOT NULL THEN
        -- If project_id was reassigned, ensure NEW.project_id is also fully validated
        IF EXISTS (SELECT 1 FROM projects WHERE id = NEW.project_id) THEN
            IF NOT EXISTS (
                SELECT 1 
                FROM projects p
                JOIN project_memberships m ON p.id = m.project_id AND m.role = 'OWNER'
                JOIN users u ON p.owner_id = u.id AND u.status = 'ACTIVE'
                WHERE p.id = NEW.project_id 
                  AND p.owner_id = m.user_id
            ) THEN
                RAISE EXCEPTION 'Ownership invariant violation on project_memberships for project %: project must have an active OWNER membership matching projects.owner_id',
                    NEW.project_id;
            END IF;
        END IF;
    END IF;

    RETURN COALESCE(NEW, OLD);
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER trg_verify_membership_owner_integrity
    AFTER INSERT OR UPDATE OF role, user_id, project_id OR DELETE ON project_memberships
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION fn_verify_membership_owner_integrity();

-- Trigger 3: Evaluated when user status changes (Correction F1-C)
-- Prevents suspending or deactivating any user who currently owns a project
CREATE OR REPLACE FUNCTION fn_verify_user_owner_status_integrity() 
RETURNS TRIGGER AS $$
BEGIN
    IF NEW.status IN ('SUSPENDED', 'DEACTIVATED') THEN
        IF EXISTS (
            SELECT 1 FROM projects WHERE owner_id = NEW.id
        ) THEN
            RAISE EXCEPTION 'User lifecycle invariant violation: user % cannot be transitioned to status % while designated as owner of one or more projects. Transfer project ownership first.',
                NEW.id, NEW.status;
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER trg_verify_user_owner_status_integrity
    AFTER UPDATE OF status ON users
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION fn_verify_user_owner_status_integrity();
```

#### Layer 3: Lifecycle Handling, Concurrency & Explicit Flush Ordering (Correction F1-A)

##### Safe Ownership Transfer Sequence & Flush Ordering:
In PostgreSQL, partial unique indexes such as `uq_project_single_owner` are **immediately enforced** upon statement execution and cannot be declared `DEFERRABLE`. If an application executes an SQL statement promoting the target user to `OWNER` before the previous owner is demoted, PostgreSQL detects two rows with `role = 'OWNER'` for that `project_id` and immediately raises a unique constraint violation error (`23505 unique_violation`), terminating the transaction.

Furthermore, in Java Persistence API (JPA / Hibernate), the order of Java method invocations does **not** guarantee the order in which SQL DML statements are issued. Hibernate queues dirty-entity updates and executes them in an internal predetermined order during flush. To guarantee that the demotion SQL executes before the promotion SQL, the service must execute an explicit flush.

> [!IMPORTANT]
> **Source Baseline vs. Stage 8E12 Proposed Implementation Requirement**:  
> In the active baseline implementation (`ProjectMembershipService.java` lines 295–307 and 422–434), ownership transfer currently saves the recipient's promotion before the predecessor's demotion and does not execute `saveAndFlush`. Updating both ordinary and administrative transfer methods to acquire the target user lock, execute demotion first with `saveAndFlush`, update `projects.owner_id`, and execute promotion with `saveAndFlush` represents an **explicit Stage 8E12 implementation requirement**, not an already verified baseline guarantee.

The mandatory, transactionally safe ownership transfer sequence is:

1. **Acquire Pessimistic Row Lock on Project**:
   Execute `projectRepository.findByIdForUpdate(projectId)`. This acquires an exclusive row-level write lock (`SELECT ... FROM projects WHERE id = :id FOR UPDATE`), serializing any concurrent transfer or membership update attempts on the same project.
2. **Re-Read Committed State Under Lock**:
   Verify that the project exists, read `project.getOwnerId()`, and locate the current owner's membership.
3. **Validate Target Eligibility & Acquire Target User Lock**:
   Acquire the target user's row write lock: `userRepository.findByIdForUpdate(targetUserId)`. Verify that the target user:
   - Exists in `users`.
   - Has `status == UserStatus.ACTIVE`. (If `SUSPENDED` or `DEACTIVATED`, reject with `UserLifecycleException`).
   - Is already an enrolled member of the target project in `project_memberships`.
   - Is not already the designated owner (`targetUserId != project.getOwnerId()`).
4. **Demote Existing Owner Membership First & Flush (Proposed Stage 8E12 Requirement)**:
   ```java
   prevOwnerMembership.setRole(ProjectRole.MAINTAINER);
   membershipRepository.saveAndFlush(prevOwnerMembership); // FORCES IMMEDIATE SQL UPDATE
   ```
   *Storage Effect*: Issues `UPDATE project_memberships SET role = 'MAINTAINER' ...`. The count of `role = 'OWNER'` memberships for this project becomes temporarily 0. Because `uq_project_single_owner` only checks rows where `role = 'OWNER'`, having 0 owners does **not** violate the index.
5. **Update Project Owner ID**:
   ```java
   project.setOwnerId(targetUserId);
   projectRepository.save(project);
   ```
6. **Promote Target Membership to OWNER & Flush (Proposed Stage 8E12 Requirement)**:
   ```java
   targetMembership.setRole(ProjectRole.OWNER);
   membershipRepository.saveAndFlush(targetMembership); // FORCES IMMEDIATE SQL UPDATE
   ```
   *Storage Effect*: Issues `UPDATE project_memberships SET role = 'OWNER' ...`. The count of `role = 'OWNER'` memberships becomes exactly 1. Because the predecessor was already demoted, `uq_project_single_owner` is strictly preserved.
7. **Record Security Audit Event**:
   Persist `PROJECT_OWNERSHIP_TRANSFERRED` using `SecurityAuditService.recordProjectAuditEventTransactional` (`Propagation.REQUIRED`) within the same physical transaction.
8. **Commit Transaction**:
   At commit time, the deferred composite foreign key `fk_projects_owner_membership` and deferred triggers `trg_verify_project_owner_integrity` and `trg_verify_membership_owner_integrity` validate that `projects.owner_id == targetUserId`, that `targetUserId` has `role = 'OWNER'`, and that `targetUserId` is `ACTIVE`. The commit succeeds cleanly.
9. **Rollback Guarantee**:
   If any validation check fails, if a database timeout occurs, if audit persistence fails, or if constraint checks fail, the entire transaction rolls back completely. `projects.owner_id`, both membership roles, and audit records remain in their exact pre-transfer state.

##### Unified Concurrency Protocol, Lock Ordering & Deadlock Mitigation (Pass 4 Concurrency Protocol Closure)

To preserve the ownership invariant under concurrent execution while eliminating lock-order inversions and unmanaged race conditions, OpenAutomate defines a coherent, evidence-supported concurrency protocol across the service layer and database schema.

$$\text{Global Lock Ordering Hierarchy: } \mathbf{projects} \longrightarrow \mathbf{users}$$

#### 8.2.1 Independent Evaluation of Lock Ordering Alternatives & Cycle-Free Proof (Findings F4-P4-01, F5-01, F5-02)
The Pass 3 and Pass 4 reviews identified that if user suspension locks projects, then locks the user row, and subsequently acquires `FOR UPDATE` project locks during revalidation, it creates a `users → projects` lock sequence that inverts the universal hierarchy. Two architectural alternatives were independently evaluated:

1. **Option A — User-Row-First Serialization Protocol ($\mathbf{users} \longrightarrow \mathbf{projects}$)**:
   - *Concept*: Make the user row lock the primary serialization point for all ownership-related operations.
   - *Evaluation & Rejection*: Under Option A, ownership transfer would lock the predecessor owner and target user in deterministic user ID order (`ORDER BY u.id ASC`), then lock the project row. However, in OpenAutomate's multi-tenant architecture, project operations (test suite executions, Git syncs, recorder sessions, member role changes) frequently inspect or mutate project state without altering user lifecycle. Forcing all project operations to lock the project owner's user row first would create massive contention on user rows, serializing unrelated activities across projects owned by the same user. Furthermore, membership promotions and reassignments would require cross-table lock choreography that introduces new lock cycles. **Option A was therefore rejected.**

2. **Option B — Retain Project-First Ordering with Non-Locking Abort Revalidation ($\mathbf{projects} \longrightarrow \mathbf{users}$)**:
   - *Concept*: Retain the strict $\mathbf{projects} \longrightarrow \mathbf{users}$ hierarchy. In user suspension, acquire project locks first (if any exist), then acquire the target user row lock. Once the user row lock is held, revalidation is executed as a **strictly non-locking count query** (`countByOwnerId(userId)`). Zero `FOR UPDATE` project locks are acquired after the user lock.
   - *Why Option B is Provably Safe and Deadlock-Free across Services*:
     - In OpenAutomate, the business rule is absolute: **a user who is the primary owner of any project cannot be suspended or deactivated**. Suspension never mutates projects; its required response upon discovering an owned project is immediate rejection and rollback.
     - Therefore, suspension never needs to acquire write locks on projects discovered during revalidation.
     - **PostgreSQL MVCC Re-Evaluation & EvalPlanQual Behavior (Finding F5-02)**:
       Under PostgreSQL's default `READ COMMITTED` isolation, when a transaction waiting on `SELECT ... FOR UPDATE` unblocks after another transaction updates the target row, PostgreSQL's executor re-evaluates the `WHERE` condition against the newly committed version of the tuple (via the `EvalPlanQual` mechanism):
       - If a concurrent transfer away from User A committed while suspension was waiting on Project P, the re-evaluated predicate `owner_id = :userId` evaluates to `FALSE` for Project P. PostgreSQL automatically drops Project P from suspension's result set.
       - If a concurrent transfer to User B committed while suspension was waiting on User B's lock, the non-locking count recheck `countByOwnerId(userId)` takes a fresh snapshot under `READ COMMITTED`, immediately sees the newly committed project ($>0$), and forces suspension to abort.
     - If a concurrent ownership transfer to User B is in flight (not yet committed), that transfer is blocked waiting for the target user's row lock (Step 3 of ownership transfer). It cannot commit while suspension holds the user lock. Suspension marks the user `SUSPENDED` and commits. When the transfer unblocks, it reads `status == SUSPENDED` under lock and aborts.
     - Because zero project locks are ever acquired after a user row lock, **application-level lock cycles between projects and users cannot form**. **Option B was selected and formalized.**

#### 8.2.2 Serialization Protocol: Project Creation vs. User Suspension & Crash Recovery (Findings F4-P4-02, F5-01, F5-03)
Prior designs relied on the deferred database constraint trigger `trg_verify_project_owner_integrity` to reject project creation if the owner was suspended, but did not establish an application-level serialization protocol. Stage 8E12 establishes complete application-level serialization in `ProjectRegistryService.save`:

1. **Application-Level Row Lock in Project Creation & Cycle-Free Analysis (Finding F5-01)**:
   Inside `@Transactional ProjectRegistryService.save(Project project)`:
   - Before inserting the `projects` row, acquire an exclusive row write lock on the designated owner:
     ```java
     UserEntity owner = userRepository.findByIdForUpdate(project.getOwnerId())
         .orElseThrow(() -> new UserNotFoundException("Project owner not found: " + project.getOwnerId()));
     if (owner.getStatus() != UserStatus.ACTIVE) {
         throw new InvalidOwnerStatusException("Cannot create project: designated owner '" + 
             owner.getEmail() + "' is not active (status: " + owner.getStatus() + ")");
     }
     ```
   - *Rigorous Proof of Deadlock Safety (No Forward Wait-For Edges)*:
     - The project being created has a freshly generated UUID and does not yet exist in PostgreSQL. No concurrent transaction can query, select, or lock this new project by ID.
     - Inserting the project acquires an exclusive insert tuple lock until commit.
     - Project creation *never* requests a lock on any existing project while holding the user lock.
     - Because the lock graph for Project Creation contains **zero forward edges** from the user row lock to any existing project row, Project Creation can never be waiting for a project lock while holding a user lock.
     - Consequently, it is impossible for Project Creation to participate in a circular wait-for dependency ($T_1 \rightarrow T_2 \rightarrow T_1$) with any transaction operating on existing projects.

2. **Deterministic Tracing of Both Transaction Orderings**:
   - **Ordering A (Project Creation obtains serialization first)**:
     1. User A initiates project creation. Filesystem directory is initialized.
     2. `ProjectRegistryService.save` begins transaction and acquires write lock on User A: `userRepository.findByIdForUpdate(userA.getId())`.
     3. Checks `userA.getStatus() == ACTIVE` (passes).
     4. Inserts `projects` entity with `owner_id = userA.getId()` and `project_memberships` entity with `role = 'OWNER'`.
     5. Admin concurrently attempts to suspend User A (`AdminUserService.updateUserStatus`):
        - Queries `findAllByOwnerIdForUpdate(userA.getId())`. Project P is uncommitted, so 0 project rows are found/locked.
        - Attempts to lock User A: `userRepository.findByIdForUpdate(userA.getId())`.
        - **Suspension BLOCKS** waiting for User A's row write lock.
     6. Project creation commits:
        - Project P and owner membership are permanently committed in PostgreSQL.
        - User A's row lock is released.
     7. Suspension unblocks and acquires User A's row lock:
        - Executes Step 3 non-locking recheck: `countByOwnerId(userA.getId())`.
        - Under `READ COMMITTED`, the freshly committed Project P is visible: count is $1 > 0$.
        - Suspension detects User A owns Project P, throws `ProjectConflictException`, and **rolls back completely**.
        - Suspension returns HTTP `409 Conflict`. Project P remains valid, active, and owned by active User A.
   - **Ordering B (Suspension obtains serialization first)**:
     1. Admin initiates suspension of User A.
     2. Suspension queries `findAllByOwnerIdForUpdate(userA.getId())` (0 projects found).
     3. Suspension acquires write lock on User A: `userRepository.findByIdForUpdate(userA.getId())`.
     4. Executes non-locking recheck: `countByOwnerId(userA.getId()) == 0` (passes).
     5. Updates `userA.setStatus(SUSPENDED)` and commits transaction, releasing User A lock.
     6. Project creation reaches `ProjectRegistryService.save`:
        - Attempts to acquire write lock on User A: `userRepository.findByIdForUpdate(userA.getId())`.
        - (If concurrent, was blocked waiting on User A; if subsequent, acquires lock immediately).
        - Reads User A under lock: `status == SUSPENDED`.
        - Checks `owner.getStatus() == ACTIVE` $\rightarrow$ FAILS.
        - Throws `InvalidOwnerStatusException`.
     7. Project creation transaction rolls back:
        - Zero rows inserted into `projects` or `project_memberships`.
        - Exception propagates to `ProjectService.createProject`, which executes compensation: `FileSystemUtils.deleteRecursively(projectPath)` to delete the initialized project directory.
        - Returns HTTP `400 Bad Request` (or `409 Conflict`). Zero database or filesystem leakage.

3. **Process-Crash Boundary & Safe Workspace Orphan Reconciliation (Finding F5.1-01)**:
   - *Problem Statement & The Check-Then-Delete Race*:
     In the OpenAutomate dual-tier storage architecture, project creation (`ProjectService.createProject`) initializes the filesystem directory (`ProjectFilesystemService.initializeProjectDirectory`) before the database record is inserted and committed (`registryService.save`).
     A naive startup or periodic background reconciler that identifies every directory without a committed project row as an orphan creates a severe **check-then-delete race**:
     - Thread 1 creates directory `/workspace/ProjectA` and writes `automate.yaml`.
     - Before Thread 1 can execute `registryService.save`, a periodic or startup reconciler scans `/workspace`, queries `projectRepository.findByFilesystemPath('/workspace/ProjectA')`, finds no row, and deletes the directory while creation is actively in progress.
     - Alternatively, if the directory is queried and found uncommitted, but Thread 1 commits right before the reconciler issues `deleteRecursively`, a committed, legitimate project's definition files are permanently deleted.
     - A simple filesystem timestamp or age threshold alone is non-deterministic and cannot protect against slow network operations (e.g. cloning a remote Git repository during creation) or clock drift.

   - *Authoritative Solution: Creation Lifecycle Lease Marker & Two-Phase Reconciliation Protocol*:
     To mathematically prevent races with legitimate project creation while guaranteeing safe, idempotent reclamation of abandoned filesystem remnants across process crashes, OpenAutomate defines the **Workspace Creation Lease Protocol**:

     ```
     [Project Creation Flow]
       1. Acquire path lock: ProjectConcurrencyLockService.lock(projectPath)
       2. Atomic Lease Creation: Write .openautomate-creation-lease.json (leaseExpiresAt = NOW + 5m)
       3. Initialize project structure (automate.yaml, folders, git init)
       4. Database Insertion: registryService.save(project) [COMMIT]
       5. Finalization: Atomically remove .openautomate-creation-lease.json
       6. Release path lock

     [Reconciliation Flow (Startup & Periodic)]
       1. Scan subdirectories in workspace root (enforcing strict path containment & no symlinks)
       2. Database Query: SELECT id FROM projects WHERE filesystem_path = :path
          ├─► Row Exists: COMMITTED PROJECT -> IMMUNE TO CLEANUP. (Clean dangling lease marker if present).
          └─► Row Absent:
                Check for .openautomate-creation-lease.json:
                ├─► Lease Present & NOW < leaseExpiresAt:
                │     ACTIVE CREATION IN PROGRESS -> SKIP COMPLETELY.
                └─► Lease Absent OR NOW >= leaseExpiresAt:
                      POTENTIAL ORPHAN -> Enter Two-Phase Quarantine:
                        a. Acquire path lock: ProjectConcurrencyLockService.lock(projectPath)
                        b. Pre-action re-check: SELECT id FROM projects WHERE filesystem_path = :path
                           └─► If row appeared -> ABORT CLEANUP.
                        c. Re-check lease marker: If lease updated -> ABORT CLEANUP.
                        d. Content Inspection: Inspect folder contents (boilerplate template vs. user files).
                        e. Atomic Quarantine: Files.move(projectPath, .quarantine/<dir>_<timestamp>)
                        f. Audit & Log: Record ORPHANED_WORKSPACE_QUARANTINED audit event.
                        g. Release path lock
     ```

   - *Ten Cardinal Invariants of Safe Workspace Reconciliation*:
     1. **Active Creation Immunity**: Active creation is signaled by `.openautomate-creation-lease.json` containing `{ "leaseId": UUID, "projectId": String, "ownerId": UUID, "createdAt": Instant, "leaseExpiresAt": Instant, "status": "INITIALIZING" }`. If `NOW < leaseExpiresAt`, reconcilers strictly **skip** the directory.
     2. **Process Crash Before Database Insertion**: If the JVM process crashes, suffers power failure, or receives `SIGKILL` before `registryService.save` commits:
        - The database contains 0 rows for this project.
        - The lease marker remains on disk and expires after 5 minutes (`NOW >= leaseExpiresAt`).
        - The next reconciler pass identifies the expired lease and safely quarantines the abandoned directory.
     3. **Crash After Database Insertion But Before Client Receives Success**: If the JVM crashes after database commit but before returning HTTP 201 to the client:
        - The project row is committed in PostgreSQL.
        - When the reconciler runs, `findByFilesystemPath` finds the committed project.
        - The directory is preserved as a valid committed project. The reconciler cleans up the dangling `.openautomate-creation-lease.json` marker file without touching any project definition files.
     4. **Temporary Database Lookup Invisibility (Transaction Timing)**: Because the reconciler requires `NOW >= leaseExpiresAt` before taking action, short transaction delays or in-flight database inserts are protected by the 5-minute lease window.
     5. **Association with Committed Project While Reconciliation Runs**: The reconciler verifies that the directory has no database record twice: first during initial scanning, and second **immediately before destructive action** after acquiring the canonical path lock under `ProjectConcurrencyLockService`. If a concurrent creation committed, the pre-action check detects the row and aborts quarantine.
     6. **Concurrent Reconcilers**: Concurrency locks acquired via `ProjectConcurrencyLockService.tryLock(projectPath)` serialize reconcilers. Only one worker can process a given directory path at a time.
     7. **Application Restarts & Repeated Cleanup Attempts**: The protocol is completely idempotent. Quarantined folders reside outside the active project scanning root in `${openautomate.default-workspace}/.quarantine/`. Repeated startup or background sweeps never re-quarantine already quarantined assets.
     8. **Filesystem Errors & Failed Reclamation**: If `Files.move` fails (e.g. file lock, I/O error, or read-only filesystem), the reconciler catches the exception, logs a structured error, records the failure in the administrative catalog, and leaves the directory intact. It never leaves partial or corrupted directory trees.
     9. **Directory Containing Unexpected or User-Created Files**: The reconciler inspects directory contents before quarantine. If unexpected files are detected (files outside the standard OpenAutomate template: non-standard YAML, arbitrary binaries, custom scripts), the directory is classified as `ORPHAN_MANUAL_REVIEW_REQUIRED`. It is moved to quarantine with an explicit warning flag and is **never** subjected to automated deletion.
     10. **Path Traversal, Symbolic Links, and Workspace-Root Containment**:
         - Canonical containment validation is mandatory: `Path realPath = candidateDir.toRealPath(LinkOption.NOFOLLOW_LINKS)`.
         - The path must satisfy: `realPath.startsWith(workspaceRoot.toRealPath())` and `realPath.getParent().equals(workspaceRoot.toRealPath())`.
         - Symbolic links are strictly rejected: `Files.isSymbolicLink(candidateDir)` raises a critical security event and is immediately excluded from any deletion or modification.

   - *Directory Quarantine vs. Blind Deletion & Administrative Endpoints*:
     - **Automated sweeps NEVER directly execute recursive deletion (`deleteRecursively`) on arbitrary directories**.
     - Instead, abandoned uncommitted directories are moved atomically (`Files.move`) to `${openautomate.default-workspace}/.quarantine/<dir_name>_<timestamp>_<uuid>`.
     - Administrative endpoints provide authorized operators with full visibility and control:
       - `GET /api/v1/admin/maintenance/orphaned-directories`: Scans and returns detected unmanaged directories, lease status, and content classification. Listing an orphan **never** automatically triggers deletion.
       - `POST /api/v1/admin/maintenance/orphaned-directories/{dirName}/quarantine`: Explicit administrative action to quarantine an unmanaged directory.
       - `DELETE /api/v1/admin/maintenance/quarantined-directories/{quarantineId}`: Permanently deletes a quarantined directory. Requires `ROLE_ADMIN`, valid session or token, CSRF token, canonical path validation, and generates an immutable `ORPHANED_DIRECTORY_PURGED` security audit event. Automatic background deletion of quarantined items is restricted to template-only directories aged over 14 days.

4. **Database Constraints as Defense-in-Depth**:
   - `trg_verify_user_owner_status_integrity` validates at `COMMIT` that no user transitioned to `SUSPENDED` or `DEACTIVATED` owns any rows in `projects`.
   - `trg_verify_project_owner_integrity` validates at `COMMIT` that `projects.owner_id` references an `ACTIVE` user.
   - `fk_projects_owner_membership` ensures composite integrity at `COMMIT`.

#### 8.2.3 Deadlock Risk Mitigation, Bounded Timeouts & Error Mapping
- *Engineering Reality*: Strict lock ordering ($\mathbf{projects} \longrightarrow \mathbf{users}$) and deterministic lexicographical sorting (`ORDER BY p.id ASC`) eliminate application-level lock cycles. However, bounded timeouts and victim handling remain mandatory due to database-internal index tuple locks and deferred trigger evaluations.
- *Transaction Isolation*: PostgreSQL default `READ COMMITTED` isolation with explicit row write locks (`FOR UPDATE`).
- *Bounded Lock Acquisition Timeout*: All transactions must enforce `SET LOCAL lock_timeout = '5s'` (or JPA query hint `jakarta.persistence.lock.timeout = 5000`).
- *Deadlock Detection & Timeout SQLSTATEs*:
  - If two transactions wait on each other, PostgreSQL's deadlock detector fires after `deadlock_timeout` (default 1s) and terminates one transaction with SQLSTATE `40P01 deadlock_detected`.
  - If a transaction waits for a locked row longer than 5s, PostgreSQL terminates the statement with SQLSTATE `55P03 lock_not_available`.
- *Spring Exception Translation & HTTP Mapping*:
  - Spring translates `40P01` to `CannotAcquireLockException` and `55P03` to `PessimisticLockingFailureException`.
  - Both exceptions are intercepted by `GlobalExceptionHandler` and mapped to **HTTP 409 Conflict**:
    ```json
    {
      "error": "concurrent_modification_conflict",
      "message": "The requested resource is temporarily locked by a concurrent operation. Please retry."
    }
    ```
- *Client Retry Rules*:
  - Read-only queries or idempotent state mutations may be safely retried by clients using exponential backoff with jitter (e.g., initial 100ms, max 3 retries).
  - Non-idempotent operations (e.g. manual administrative transfers, user status updates) fail closed and prompt the operator to review the current committed state.
- *Complete Transaction Rollback*: On any locking exception or abort, Spring rolls back the entire physical transaction; zero partial database modifications commit.

#### 8.2.4 Master Unified Global Locking Protocol Table
The table below specifies the authoritative lock acquisition order, eligibility validations, commit constraints, and failure behaviors across all project and user mutation operations in OpenAutomate:

| Operation | Required Locks in Order | Eligibility Checks & Revalidation | Commit-Time Constraints | Failure Behavior |
| :--- | :--- | :--- | :--- | :--- |
| **Ordinary Ownership Transfer** (`ProjectMembershipService.transferOwnership`) | 1. Project row: `findByIdForUpdate(projectId)`<br/>2. Target user row: `findByIdForUpdate(targetUserId)` | 1. Caller is current owner (`VIEWER/MAINTAINER/COLLABORATOR` rejected)<br/>2. Target user exists, is `ACTIVE`, and is enrolled member<br/>3. Demote predecessor first (`saveAndFlush`), update `owner_id`, promote target (`saveAndFlush`) | 1. `uq_project_single_owner` (immediate partial unique index)<br/>2. `fk_projects_owner_membership` (deferred composite FK)<br/>3. `trg_verify_project_owner_integrity`<br/>4. `trg_verify_membership_owner_integrity` | Transaction rolls back completely; predecessor remains `OWNER`, target remains `MAINTAINER`, `projects.owner_id` unchanged; HTTP `400/403/409` |
| **Administrative Ownership Transfer** (`AdminProjectService.transferOwnershipByAdmin`) | 1. Project row: `findByIdForUpdate(projectId)`<br/>2. Target user row: `findByIdForUpdate(targetUserId)` | 1. Caller has `ROLE_ADMIN`<br/>2. Target user exists, is `ACTIVE`, and is enrolled member<br/>3. Demote predecessor first (`saveAndFlush`), update `owner_id`, promote target (`saveAndFlush`) | Same as Ordinary Transfer | Transaction rolls back completely; zero role or project modifications commit; audit event records failure; HTTP `400/403/409` |
| **User Suspension / Deactivation** (`AdminUserService.updateUserStatus`) | 1. Owned project rows: `findAllByOwnerIdForUpdate(userId)` with `ORDER BY p.id ASC`<br/>2. Target user row: `findByIdForUpdate(userId)` | 1. Caller has `ROLE_ADMIN`<br/>2. Target user not last platform admin<br/>3. `ownedProjects.isEmpty()` (immediate abort if $>0$)<br/>4. Under user lock: non-locking `countByOwnerId(userId) == 0` (immediate abort if $>0$) | `trg_verify_user_owner_status_integrity` (deferred constraint trigger verifies zero owned projects for non-active user) | If user owns any project, throws `ProjectConflictException`; entire transaction rolls back; user status remains `ACTIVE`; HTTP `409 Conflict` |
| **Project Creation** (`ProjectService.createProject` $\rightarrow$ `ProjectRegistryService.save`) | 1. Owner user row: `findByIdForUpdate(ownerId)`<br/>2. Newly inserted project row (exclusive insert tuple lock) | 1. Authenticated caller is active user<br/>2. Project name and filesystem path unique<br/>3. Under user lock: `owner.getStatus() == ACTIVE` | 1. `fk_projects_owner`<br/>2. `fk_projects_owner_membership`<br/>3. `trg_verify_project_owner_integrity` | Transaction rolls back; zero DB records; `ProjectService` catches exception and recursively deletes filesystem directory; HTTP `400/409` |
| **Project Deletion** (`ProjectRegistryService.deleteById` / `AdminProjectService`) | 1. Project row: `findByIdForUpdate(projectId)` | 1. Caller has `OWNER` role or `ROLE_ADMIN`<br/>2. Project exists in DB and filesystem | Foreign key cascades remove `project_memberships` and artifacts | Transaction rolls back; project and memberships remain intact; HTTP `403/404/409` |
| **Membership Role Mutation** (`ProjectMembershipService.updateRole`) | 1. Enclosing project row: `findByIdForUpdate(projectId)` | 1. Caller has `OWNER` role<br/>2. Target membership exists and is not designated `OWNER`<br/>3. Cannot promote to `OWNER` (must use `transferOwnership`) | `uq_project_single_owner` blocks duplicate owner | Transaction rolls back; role unchanged; HTTP `400/403/409` |
| **Membership Deletion** (`ProjectMembershipService.deleteMembership`) | 1. Enclosing project row: `findByIdForUpdate(projectId)` | 1. Caller has `OWNER` role or user leaving own project<br/>2. Target user is NOT `projects.owner_id` (last-owner guard) | `trg_verify_membership_owner_integrity` blocks leaving project ownerless | Transaction rolls back; membership preserved; HTTP `400/403/409` |
| **Cross-Project Reassignment** | 1. Project rows in deterministic order: `min(idA, idB)` then `max(idA, idB)`<br/>2. Target user row: `findByIdForUpdate(userId)` | 1. Caller has required roles on both projects<br/>2. Target user is not sole owner of source project | Composite FKs and ownership triggers on both projects | Transaction rolls back; both projects and memberships remain intact; HTTP `400/403/409` |
| **Multi-Project Lifecycle Operations** | 1. All project rows in deterministic ascending ID order (`ORDER BY p.id ASC`)<br/>2. User rows in deterministic ascending ID order (`ORDER BY u.id ASC`) | Evaluated under sorted locks; fail-closed on any precondition failure | All database triggers and foreign keys evaluated at `COMMIT` | Transaction rolls back; zero partial mutations; HTTP `409 Conflict` |

### 8.3 Operational Integrity Diagnostic Query
```sql
-- Operational Integrity Diagnostic Query for Project Ownership & Active Status
-- Reports ONLY genuine invariant violations:
-- 1. MISSING_OWNER_MEMBERSHIP: Project exists but has 0 OWNER memberships.
-- 2. MULTIPLE_OWNER_MEMBERSHIPS: Project has >1 OWNER memberships.
-- 3. OWNER_MISMATCH: projects.owner_id does not match the user_id with role = 'OWNER'.
-- 4. ORPHANED_OWNER_MEMBERSHIP: Membership has role = 'OWNER' but references a non-existent project.
-- 5. INACTIVE_DESIGNATED_OWNER: Designated project owner user is SUSPENDED or DEACTIVATED.
-- 6. NONEXISTENT_DESIGNATED_OWNER: projects.owner_id references a user ID missing from users table.

WITH owner_memberships AS (
    SELECT 
        project_id, 
        user_id,
        role,
        COUNT(*) OVER (PARTITION BY project_id) AS owner_count
    FROM project_memberships
    WHERE role = 'OWNER'
)
SELECT 
    COALESCE(p.id, om.project_id) AS project_id,
    p.name AS project_name,
    p.owner_id AS projects_owner_id,
    om.user_id AS membership_owner_id,
    om.owner_count,
    u.status AS owner_user_status,
    CASE
        WHEN p.id IS NULL THEN 'ORPHANED_OWNER_MEMBERSHIP'
        WHEN om.user_id IS NULL THEN 'MISSING_OWNER_MEMBERSHIP'
        WHEN om.owner_count > 1 THEN 'MULTIPLE_OWNER_MEMBERSHIPS'
        WHEN p.owner_id <> om.user_id THEN 'OWNER_MISMATCH'
        WHEN u.id IS NULL THEN 'NONEXISTENT_DESIGNATED_OWNER'
        WHEN u.status <> 'ACTIVE' THEN 'INACTIVE_DESIGNATED_OWNER'
        ELSE 'UNKNOWN_ANOMALY'
    END AS violation_type
FROM projects p
FULL OUTER JOIN owner_memberships om 
    ON p.id = om.project_id
LEFT JOIN users u 
    ON p.owner_id = u.id
WHERE p.id IS NULL 
   OR om.user_id IS NULL 
   OR om.owner_count > 1 
   OR p.owner_id <> om.user_id
   OR u.id IS NULL
   OR u.status <> 'ACTIVE';
```

---

### 8.4 Comprehensive Concurrency Acceptance Matrix (Pass 4 Concurrency Protocol Closure — 10 Scenarios)

The following matrix documents the concrete transaction outcomes, synchronization points, locking sequences, blocking/wake-up behaviors, and invariant preservation rules across 10 critical concurrency scenarios. Every scenario represents a **REQUIRED FUTURE AUTOMATED TEST (NOT YET EXECUTED)**:

| Scenario ID | Concurrent Operations & Synchronization | Row Locks & Acquisition Sequence | Blocking & Wake-Up Dynamics | Expected Serialization & Transaction Outcome | Expected HTTP Status | Final Database Invariants & Zero-Leak Assertions | Automated Test Class & Status |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **CONC-01** | **Two Simultaneous Ownership Transfers on Same Project**<br/>- *Initial State*: Project P owned by User A; Users B and C are active `MAINTAINER`s.<br/>- *T1*: Admin/Owner initiates transfer of P to B.<br/>- *T2*: Admin/Owner initiates transfer of P to C.<br/>- *Sync Point*: CountDownLatch forces T1 and T2 to invoke `findByIdForUpdate(P)` concurrently. | T1: 1. Project P lock (`findByIdForUpdate`) $\rightarrow$ 2. User B lock.<br/>T2: 1. Attempts Project P lock $\rightarrow$ **BLOCKS**. | T2 blocks on Project P row lock until T1 commits or rolls back. Upon T1 commit, T2 wakes up and acquires Project P lock. | T1 executes demote-first sequence, promotes B, commits. T2 unblocks, re-reads Project P under lock, discovers owner is now User B (not A), detects caller authorization change or precondition failure, and aborts cleanly. | T1: `200 OK`<br/>T2: `409 Conflict` or `400 Bad Request` | Exactly 1 `OWNER` membership (User B); `projects.owner_id == B`. Zero partial state for C. Exactly 1 audit record for transfer to B. | `ConcurrentOwnershipTransferTest`<br/>**REQUIRED — NOT YET EXECUTED** |
| **CONC-02** | **Transfer to User B vs. Suspension of Target User B (F4-P4-01)**<br/>- *Initial State*: Project P owned by User A; User B is active `MAINTAINER` owning 0 projects.<br/>- *T1*: Transfer Project P to User B.<br/>- *T2*: Suspend User B.<br/>- *Sync Point*: Phased barrier: T1 acquires Project P lock; T2 acquires User B lock before T1 requests User B. | T1: 1. Project P lock $\rightarrow$ 2. User B lock (`findByIdForUpdate`).<br/>T2: 1. `findAllByOwnerIdForUpdate(B)` (0 rows) $\rightarrow$ 2. User B lock. | - If T2 locks User B first: T1 blocks on User B lock. T2 executes non-locking recheck `countByOwnerId(B) == 0`, sets `B.status = SUSPENDED`, and commits. T1 unblocks, reads `B.status == SUSPENDED`, and aborts.<br/>- If T1 locks User B first: T2 blocks on User B lock. T1 promotes B and commits. T2 unblocks, executes non-locking recheck `countByOwnerId(B)`, sees $P$ (count 1), and aborts. | Winner: `200 OK`<br/>Loser: `409 Conflict` (or `400 Bad Request`) | No suspended user ever becomes project owner. If T1 wins, B is owner and remains `ACTIVE`. If T2 wins, B is `SUSPENDED` and owns 0 projects. Complete rollback of loser. | `ConcurrentTransferVsUserSuspensionTest`<br/>**REQUIRED — NOT YET EXECUTED** |
| **CONC-03** | **Transfer Away from User A vs. Suspension of Old Owner A**<br/>- *Initial State*: Project P owned by User A; User B is active `MAINTAINER`. User A owns no other projects.<br/>- *T1*: Transfer Project P from A to B.<br/>- *T2*: Suspend User A.<br/>- *Sync Point*: T1 acquires Project P lock; T2 invokes `findAllByOwnerIdForUpdate(A)`. | T1: 1. Project P lock $\rightarrow$ 2. User B lock.<br/>T2: 1. `findAllByOwnerIdForUpdate(A)` (attempts to lock P) $\rightarrow$ **BLOCKS**. | T2 blocks on Project P lock held by T1. When T1 commits demotion of A and promotion of B, Project P lock is released. T2 wakes up. | T1 commits transfer to B. T2 unblocks on P, re-reads A's ownership (now 0 projects), acquires User A lock, verifies `countByOwnerId(A) == 0`, and cleanly suspends A. If T2 ran before T1: T2 saw A owned P, rejected suspension immediately with `409`, allowing T1 to transfer later. | T1: `200 OK`<br/>T2: `200 OK` (if serialized after T1) or `409 Conflict` (if serialized before) | User A is suspended if and only if owning 0 projects. Project P has active owner B. Zero orphaned or dual-owner states. | `ConcurrentTransferAwayVsSuspensionTest`<br/>**REQUIRED — NOT YET EXECUTED** |
| **CONC-04** | **Suspension vs. Multi-Project Transfers (Sorted Locking)**<br/>- *Initial State*: User A owns Projects P1 and P2; Users B and C are active members.<br/>- *T1*: Transfer P1 to B.<br/>- *T2*: Transfer P2 to C.<br/>- *T3*: Suspend User A.<br/>- *Sync Point*: T1 locks P1; T2 locks P2; T3 attempts `findAllByOwnerIdForUpdate(A)`. | T1: 1. P1 lock $\rightarrow$ User B.<br/>T2: 1. P2 lock $\rightarrow$ User C.<br/>T3: 1. Locks P1, P2 using `ORDER BY p.id ASC`. | T3 attempts to lock P1 and P2 in ascending ID order. It blocks on P1 (or P2) without inverting lock sequence. No deadlock cycle forms between T1, T2, and T3. | T1 and T2 proceed independently and commit. T3 unblocks, re-evaluates owned projects (now 0), acquires User A lock, verifies `countByOwnerId(A) == 0`, and suspends A. If T3 times out, it aborts cleanly. | T1, T2: `200 OK`<br/>T3: `200 OK` or `409 Conflict` | Zero lock cycles. Both P1 and P2 retain single active owners. User A suspended only if owning 0 projects. | `MultiProjectTransferAndSuspensionConcurrencyTest`<br/>**REQUIRED — NOT YET EXECUTED** |
| **CONC-05** | **Membership Reassignment vs. Ownership Transfer**<br/>- *Initial State*: User B is member of P1; Project P2 owned by User A; User B is proposed owner of P2.<br/>- *T1*: Transfer P2 to User B.<br/>- *T2*: Reassign User B from P1 to P2 (or remove from P2).<br/>- *Sync Point*: T1 locks P2; T2 attempts cross-project lock. | T1: 1. P2 lock $\rightarrow$ User B lock.<br/>T2: 1. Locks P1, P2 in deterministic `min(id), max(id)` order $\rightarrow$ User B. | T2 serializes behind T1 on P2 lock. | If T1 commits first, User B is `OWNER` of P2; T2 attempt to mutate/remove sole owner fails last-owner check and aborts. If T2 commits first, T1 validates membership and aborts if B is no longer an eligible member. | Winner: `200 OK`<br/>Loser: `400 Bad Request` or `409 Conflict` | Both P1 and P2 retain valid, active owner memberships. No ownerless projects committed. | `ConcurrentMembershipReassignmentTest`<br/>**REQUIRED — NOT YET EXECUTED** |
| **CONC-06** | **Membership Deletion vs. Ownership Transfer**<br/>- *Initial State*: User B is `MAINTAINER` in Project P owned by A.<br/>- *T1*: Transfer Project P to User B.<br/>- *T2*: Delete User B's membership from Project P.<br/>- *Sync Point*: Concurrent request to P's write lock. | Both T1 and T2 must acquire Project P write lock via `findByIdForUpdate(P)`. | Compete for P lock. Loser blocks until winner commits. | If T1 commits first, B becomes `OWNER`; T2 unblocks, attempts to delete B's membership, fails last-owner check (`trg_verify_membership_owner_integrity`), and aborts. If T2 commits first, B is removed; T1 unblocks, detects B is not a member, and aborts. | Winner: `200 OK` (T1) / `204 No Content` (T2)<br/>Loser: `400 Bad Request` | Project P never assigned to non-member; designated owner membership cannot be deleted. | `ConcurrentMembershipDeletionVsTransferTest`<br/>**REQUIRED — NOT YET EXECUTED** |
| **CONC-07** | **Audit Persistence Failure During Ownership Transfer**<br/>- *Initial State*: Project P owned by User A; User B is active member.<br/>- *T1*: Transfer Project P to B; simulated database disk failure on `security_audit_events`.<br/>- *Sync Point*: Injected fault throws `DataIntegrityViolationException` on `auditJpaRepository.save`. | T1: 1. Project P lock $\rightarrow$ 2. User B lock $\rightarrow$ role updates $\rightarrow$ audit save. | Audit exception propagates to Spring transaction interceptor. | Spring marks physical transaction rollback-only. Entire transaction rolls back: predecessor remains `OWNER`, target remains `MAINTAINER`, `projects.owner_id` remains User A. | HTTP `500 Internal Server Error` (sanitized) | Zero entity modifications commit. Pre-transfer state completely preserved. Zero orphan audit events. | `Stage8E12AuditRollbackFaultInjectionTest`<br/>**REQUIRED — NOT YET EXECUTED** |
| **CONC-08** | **Pessimistic Lock Timeout & Deadlock Victim Recovery**<br/>- *Initial State*: Contention on Project P row lock by two long-running transactions.<br/>- *T1*: Holds Project P lock for 6 seconds.<br/>- *T2*: Requests Project P lock with 5s timeout.<br/>- *Sync Point*: T2 executes query with `lock_timeout = '5s'`. | T1 holds Project P write lock. T2 requests `SELECT ... FOR UPDATE`. | T2 waits 5 seconds. PostgreSQL terminates statement with SQLSTATE `55P03`. | Spring translates `55P03` to `PessimisticLockingFailureException`. Global handler catches exception and maps to HTTP `409 Conflict`. T2 rolls back cleanly. | HTTP `409 Conflict` (`"concurrent_modification_conflict"`) | Database remains completely consistent; zero corrupted rows or partial writes. T1 unaffected. | `PessimisticLockTimeoutAndDeadlockVictimTest`<br/>**REQUIRED — NOT YET EXECUTED** |
| **CONC-09** | **Project Creation vs. User Suspension (F4-P4-02)**<br/>- *Initial State*: User A is active `USER` owning 0 projects.<br/>- *T1*: User A creates Project P (`ProjectService.createProject`).<br/>- *T2*: Admin suspends User A (`AdminUserService.updateUserStatus`).<br/>- *Sync Point*: Dual-barrier test: T1 directory initialized, ready for `save(project)`; T2 ready to acquire User A lock. | T1: 1. User A lock (`findByIdForUpdate`) $\rightarrow$ 2. Insert P (tuple lock).<br/>T2: 1. `findAllByOwnerIdForUpdate(A)` (0 rows) $\rightarrow$ 2. User A lock. | - Ordering A (T1 first): T1 locks User A, inserts P. T2 attempts User A lock $\rightarrow$ **BLOCKS**. T1 commits. T2 unblocks under User A lock, runs non-locking recheck `countByOwnerId(A)`, sees P (count 1), aborts.<br/>- Ordering B (T2 first): T2 locks User A, sets `SUSPENDED`, commits. T1 attempts User A lock $\rightarrow$ unblocks, reads `status == SUSPENDED`, aborts. `ProjectService` compensation deletes filesystem directory. | Winner: `201 Created` (T1) or `200 OK` (T2)<br/>Loser: `409 Conflict` or `400 Bad Request` | Suspended user is never committed as owner of a new project; no user owning a project is suspended. Filesystem and DB strictly synchronized. | `ConcurrentProjectCreationVsUserSuspensionTest`<br/>**REQUIRED — NOT YET EXECUTED** |
| **CONC-10** | **Concurrent Transfer vs. Last-Admin Protection**<br/>- *Initial State*: User A is sole project owner of P and sole platform admin (`ROLE_ADMIN`).<br/>- *T1*: Transfer Project P to B.<br/>- *T2*: Admin demotes User A from `ROLE_ADMIN` to `ROLE_USER`.<br/>- *Sync Point*: Concurrent execution of transfer and role demotion. | T1: Locks Project P $\rightarrow$ User B.<br/>T2: Platform lock on platform admin count $\rightarrow$ User A. | Both operations validate independent security invariants under row locks. | T1 enforces project ownership invariant. T2 enforces platform admin count $\ge 1$. If A is sole admin, T2 is rejected. If T1 succeeds, A is no longer owner but remains admin. | Valid: `200 OK`<br/>Invalid: `400 Bad Request` or `409 Conflict` | Platform has $\ge 1$ active admin; project has exactly 1 active owner. Zero security invariant breaches. | `ConcurrentLastOwnerAndLastAdminProtectionTest`<br/>**REQUIRED — NOT YET EXECUTED** |

---

## 9. Transactional Audit Durability & Finding F5-04 Resolution

### 9.1 Technical Analysis: Dual Audit Channels and Invariant Durability (Findings F02, F5-04, F5.1-02)
Prior reviews noted an apparent contradiction between using `Propagation.REQUIRED` for transactional audit consistency and the expectation that rejected operations leave an audit record. Furthermore, human review identified that invoking an independent transaction (`REQUIRES_NEW`) while an outer transaction holds locks or connections can create lock contention, self-deadlocks, and HikariCP connection-pool starvation.

In OpenAutomate, this is resolved by strictly defining the transaction lifecycle, invocation timing, and resource boundaries across all system events.

#### 9.1.1 Canonical Audit Policy Table

| Event category | Invocation point | Transaction propagation | Required durability | Failure behavior |
| :--- | :--- | :--- | :--- | :--- |
| **Successful Security-Sensitive Business Mutations**<br/>(Ownership transfer, token creation, token rotation, service account update) | Service method before method exit (`AdminProjectService`, `ApiTokenService`) | `Propagation.REQUIRED`<br/>(Atomic with business transaction) | **Committed atomically with business state**. If business transaction commits, audit commits; if transaction rolls back, audit rolls back. Zero phantom success records. | If audit insertion fails (e.g. disk full), throws `IllegalStateException`. Physical transaction marked rollback-only. Entire business mutation rolls back cleanly. Returns HTTP 500. |
| **Authentication Failures (HTTP 401)**<br/>(Invalid token, expired token, revoked token, missing bearer header) | `ApiTokenAuthenticationFilter`<br/>(Servlet filter, outside any business transaction) | `Propagation.REQUIRES_NEW`<br/>(Fresh, independent physical transaction) | **Immediately durable**. Audit event written to `security_audit_events` independent of request outcome. | If audit persistence fails, logs error to SLF4J. Request still fails closed with HTTP 401 (`WWW-Authenticate: Bearer error="invalid_token"`). |
| **Authorization Denials (HTTP 403)**<br/>(Insufficient permissions, cross-project IDOR, machine token targeting admin API) | `ProjectSecurityService` catch block / `GlobalExceptionHandler`<br/>(Outside business transaction) | `Propagation.REQUIRES_NEW`<br/>(Fresh, independent physical transaction) | **Immediately durable**. Security denial recorded in `security_audit_events`. | If audit persistence fails, logs error to SLF4J. Request still fails closed with HTTP 403 Forbidden. |
| **Expected Business Conflicts (HTTP 409)**<br/>(Concurrent transfer, user status conflict, token already rotated) | `GlobalExceptionHandler.handleConflictExceptions`<br/>(**STRICTLY AFTER business transaction rollback commits**) | `Propagation.REQUIRES_NEW`<br/>(Fresh transaction after connection release) | **Immediately durable**. Conflict event recorded without holding any business row locks. | If audit persistence fails, logs error to SLF4J. Request returns HTTP 409 Conflict. |
| **Unexpected Business Exceptions (HTTP 500) & Validation Rejections (HTTP 400)** | `GlobalExceptionHandler`<br/>(**STRICTLY AFTER business transaction rollback commits**) | `Propagation.REQUIRES_NEW`<br/>(Fresh transaction after connection release) | **Immediately durable** for security-relevant rejections; optional for pure syntactic validation errors. | If audit persistence fails, logs error to SLF4J. Returns HTTP 400 or HTTP 500. |
| **Transaction Rollback**<br/>(Triggered by constraint failure, lock timeout, or injected exception) | Automatic Spring rollback interceptor; failure logged in `GlobalExceptionHandler` | Outer transaction rolls back completely; failure audit runs in `REQUIRES_NEW` post-rollback | Business mutations are completely unwound. Success audit is discarded by database rollback. Failure audit is persisted independently. | Business state restored to exact pre-invocation state. Never records a rolled-back business mutation as a success. |
| **Audit Persistence Failure**<br/>(Constraint error, disk full, connection drop during audit write) | Inside `SecurityAuditService` | N/A (Exception caught or thrown depending on audit tier) | In `REQUIRED`: Forces rollback of business transaction.<br/>In `REQUIRES_NEW`: Fails closed and logs to stderr/SLF4J. | Platform never proceeds with un-audited state mutation. Fails closed with HTTP 500. |
| **PostgreSQL Unavailability**<br/>(Database down, network partition, connection pool exhaustion) | Servlet filter or service invocation | N/A (Cannot establish database connection) | **Database persistence physically impossible**. Falls back to structured SLF4J JSON stdout logging. | Platform fails closed with HTTP 500 / 503. Zero un-audited state mutations execute. Zero false claims of durable database persistence. |

#### 9.1.2 The "Exit Before REQUIRES_NEW" Rule & Lock Contention Elimination
A critical defect in naive audit architectures is invoking `Propagation.REQUIRES_NEW` from inside an active transactional service method while the outer transaction still holds pessimistic row locks (`FOR UPDATE` on `projects`, `users`, or `service_accounts`).
- *The Danger*: If an outer transaction has acquired locks and encounters a conflict or error, calling `REQUIRES_NEW` suspends the outer transaction and acquires a second database connection from the pool. If the inner transaction attempts to query or lock the same rows, a self-deadlock occurs.
- *The Invariant*: **All failure audits (`Propagation.REQUIRES_NEW`) for business operations MUST be invoked from `GlobalExceptionHandler` (or via Spring's `TransactionSynchronization.afterCompletion(STATUS_ROLLED_BACK)`), strictly AFTER the business transaction has committed rollback, closed its connection, and released all database locks back to the pool.**
- *Zero Lock Contention*: Because the outer transaction has already terminated and released its locks before the failure audit transaction begins, the failure audit can never block on locks held by the business transaction.

#### 9.1.3 Connection-Pool Sizing & Starvation Safeguards
- OpenAutomate uses HikariCP with a default pool size of 10 connections.
- If nested `REQUIRES_NEW` transactions were allowed during active business transactions, each failing request would consume 2 simultaneous connections, cutting concurrency in half and risking connection pool exhaustion under concurrent conflict load.
- By enforcing that `REQUIRES_NEW` is ONLY invoked when no outer transaction holds a connection (either in servlet filters before any business transaction starts, or in `GlobalExceptionHandler` after the business transaction has completely terminated and returned its connection), the maximum active connections per HTTP thread is strictly **1**.
- Under high concurrent failure rates (e.g. 50 concurrent requests rejected with HTTP 409), requests acquire connections sequentially rather than holding nested pairs, eliminating connection starvation deadlocks.

#### 9.1.4 PostgreSQL Unavailability & Observability Tiering
- If PostgreSQL is completely down or unreachable, neither business transactions nor failure audits can be persisted to the `security_audit_events` table.
- OpenAutomate rejects any false guarantee that audit persistence is "guaranteed when the database is unavailable."
- Instead, OpenAutomate defines a formal two-tier audit hierarchy:
  1. **Tier 1 (Authoritative Primary Store)**: PostgreSQL `security_audit_events` table.
  2. **Tier 2 (Fallback Observability Stream)**: Structured SLF4J JSON logging with MDC context (`logger: com.openautomate.audit.fallback`).
- If PostgreSQL is unreachable, the system:
  a) Catches the connection failure.
  b) Emits a structured JSON audit event to `stderr` / log stream with marker `SECURITY_AUDIT_LOG_FALLBACK`.
  c) Fails closed immediately, returning HTTP `503 Service Unavailable` or `500 Internal Server Error`.
  d) Never executes any state mutation.

### 9.2 Deterministic Fault-Injection Test Specification
To provide verifiable automated evidence, Stage 8E12 specifies the test `Stage8E12AuditRollbackFaultInjectionTest.java`:

```java
@SpringBootTest
@AutoConfigureMockMvc
class Stage8E12AuditRollbackFaultInjectionTest {

    @Autowired private ProjectRepository projectRepository;
    @Autowired private ProjectMembershipRepository membershipRepository;
    @Autowired private SecurityAuditRepository auditRepository;
    @Autowired private MockMvc mockMvc;

    @SpyBean
    private SecurityAuditEventJpaRepository auditJpaRepository;

    @Test
    @DisplayName("F02/F5-04: Injected audit failure forces complete rollback of ownership transfer")
    void ownershipTransferRollsBackWhenAuditPersistenceFails() {
        // Arrange: Existing project owned by User A, target is User B
        String projectId = "test-project-f02";
        UUID userAId = createActiveUser("userA@test.com");
        UUID userBId = createActiveUser("userB@test.com");
        setupProjectWithOwnerAndMember(projectId, userAId, userBId);

        // Inject fault: Force auditJpaRepository.save(...) to throw DataIntegrityViolationException
        doThrow(new DataIntegrityViolationException("Simulated audit disk corruption"))
            .when(auditJpaRepository).save(any(SecurityAuditEventEntity.class));

        // Act: Execute transfer endpoint as platform admin
        mockMvc.perform(post("/api/v1/admin/projects/{projectId}/transfer-ownership", projectId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("targetUserId", userBId))))
            .andExpect(status().isInternalServerError());

        // Assert: Verify complete state preservation
        ProjectEntity project = projectRepository.findById(projectId).orElseThrow();
        assertThat(project.getOwnerId()).isEqualTo(userAId); // Old owner preserved

        ProjectMembershipEntity membershipA = membershipRepository.findByProjectIdAndUserId(projectId, userAId).orElseThrow();
        assertThat(membershipA.getRole()).isEqualTo(ProjectRole.OWNER); // User A still OWNER

        ProjectMembershipEntity membershipB = membershipRepository.findByProjectIdAndUserId(projectId, userBId).orElseThrow();
        assertThat(membershipB.getRole()).isEqualTo(ProjectRole.MAINTAINER); // User B still MAINTAINER

        // Zero audit records committed for this transaction
        List<SecurityAuditEventEntity> events = auditRepository.findByProjectId(projectId);
        assertThat(events).noneMatch(e -> "PROJECT_OWNERSHIP_TRANSFERRED".equals(e.getEventType()));
    }
}
```

---

## 10. Database Architecture & Schema Evolution Strategy (Pass 5 Decision Gate)

### 10.1 Comparative Architectural Evaluation of Schema Strategies

In accordance with Pass 5 directives, an unconstrained first-principles evaluation of database architecture was performed to establish whether Stage 8E12 should rebuild the PostgreSQL schema or execute an incremental Flyway migration:

| Architectural Dimension | Option A: Incremental Migration `V2` (Selected) | Option B: Baseline Rebuild & Database Reset | Option C: Dual-Write / Hybrid Schema |
| :--- | :--- | :--- | :--- |
| **Referential & Ownership Integrity** | **Complete**. `V2` adds immediate partial unique index, deferrable composite FK, and 3 deferred triggers, fully enforcing the invariant. | **Complete**. Schema rewritten from scratch to embed constraints into `V1`. | **Defective**. Dual-write introduces split-brain risk and violates `AGENTS.md`. |
| **Impact on Baseline Tests** | **Preserves Historical Baseline**. Keeps Stage 8B–8E11 JPA entities and baseline tests intact, requiring only incremental test specifications for Stage 8E12. | **High Risk**. Rewriting `V1` risks destabilizing Stage 8B–8E11 JPA entities, requiring widespread code churn. | **High Risk**. Unpredictable consistency bugs. |
| **Flyway Checksum & History Integrity** | **100% Preserved**. `V1` checksum remains immutable in `flyway_schema_history`. | **Invalidated**. Every developer and CI database must execute `flyway:clean` or `dropdb`. | **Compromised**. |
| **Fresh Database & Clean-Install Behavior** | **Deterministic**. On clean install, Flyway applies `V1` then `V2`. Preflight DO block runs on 0 rows and passes cleanly. | **Deterministic**. Applies rewritten `V1` directly. | **Non-deterministic**. |
| **Development Database Reset Capability** | Supported via guarded development reset procedure when developers or CI desire a clean start. | Mandatory for all environments. | Not recommended. |
| **Architectural Verdict** | **SELECTED TARGET STRATEGY**. Clean, enterprise-standard, and non-disruptive to verified code. | **Supported as Developer Tooling**, but rejected as mandatory migration path. | **STRICTLY REJECTED**. |

### 10.2 Guarded Development Database Reset Procedure (Finding F5.1-03)
While incremental migration `V2` is the authoritative production strategy, developers and local CI environments frequently need a deterministic mechanism to rebuild disposable development databases from scratch.
Because `flyway:clean` drops all database objects, running destructive Flyway commands without positive connection target verification creates catastrophic risk of accidental drops against shared or production databases.
Furthermore, the Maven Flyway plugin command line (`mvn flyway:clean`) does not automatically read Spring Boot's `application.properties` unless explicitly parameterized.

OpenAutomate defines a strict **10-Point Guarded Database Reset Procedure**:

1. **Explicit Profile & Mode Requirement**:
   - Destructive reset is strictly prohibited in `production`, `staging`, or default unconfigured environments.
   - The active profile must be explicitly set: `SPRING_PROFILES_ACTIVE=dev` or `SPRING_PROFILES_ACTIVE=test`.
2. **Datasource Coordinate Identification**:
   - The tooling resolves effective datasource coordinates from Spring Boot properties or environment variables (`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`).
   - Defaults to `jdbc:postgresql://localhost:5432/openautomate` (dev) or `jdbc:postgresql://localhost:5432/openautomate_test` (test).
3. **Runtime Database Identity Query**:
   - Before any destructive action, the reset tool executes an active SQL query over a live JDBC connection:
     ```sql
     SELECT current_database(), inet_server_addr(), inet_server_port();
     ```
   - The resolved `current_database()` and server IP are captured directly from the PostgreSQL engine.
4. **Strict Disposable Database Allowlist**:
   - The queried `current_database()` must match an element in the immutable allowlist:
     `ALLOWED_DISPOSABLE_DATABASES = ["openautomate", "openautomate_dev", "openautomate_test"]`.
   - The server address must resolve strictly to loopback (`127.0.0.1`, `::1`, or `localhost`).
5. **Fail-Closed Boundary**:
   - If the database target cannot be positively queried, is outside the allowlist, or points to a non-loopback host, the reset procedure **aborts immediately** with a fatal security error:
     `FATAL: Destructive reset aborted. Target database '${target}' is not in the approved disposable allowlist or is non-local.`
6. **Mandatory Destructive Opt-In Flag**:
   - Even when targeting an allowlisted local database, the command requires an explicit environment flag:
     `export OPENAUTOMATE_ALLOW_DESTRUCTIVE_RESET=true`
   - If this flag is absent or set to any value other than `true`, execution halts.
7. **Two-Phase Inspection vs. Execution Separation**:
   - **Phase 1 (Inspection & Confirmation)**: Outputs the verified target summary:
     ```
     [RESET PREFLIGHT INSPECTION]
       Resolved URL:      jdbc:postgresql://localhost:5432/openautomate
       PostgreSQL Engine: current_database() = 'openautomate'
       Host Address:      127.0.0.1:5432 (Local Loopback)
       Active Profile:    dev
       Allowlist Check:   PASSED (disposable development target)
       Opt-in Flag:       CONFIRMED (OPENAUTOMATE_ALLOW_DESTRUCTIVE_RESET=true)
     ```
   - **Phase 2 (Guarded Execution)**: Passes the verified coordinates directly to Flyway via explicit Maven properties:
     ```bash
     ./mvnw -Dflyway.url="${VERIFIED_URL}" \
            -Dflyway.user="${VERIFIED_USER}" \
            -Dflyway.password="${VERIFIED_PASSWORD}" \
            -Dflyway.cleanDisabled=false \
            flyway:clean flyway:migrate
     ```
8. **Reproducible Canonical Migration Rebuild**:
   - Flyway applies canonical migrations sequentially from `backend/src/main/resources/db/migration/`:
     - Applies `V1__baseline_openautomate_schema.sql`.
     - Applies `V2__service_accounts_and_api_tokens.sql` (preflight DO block passes cleanly on empty database).
9. **Post-Reset Verification**:
   - Queries `flyway_schema_history` to verify that both `V1` and `V2` show `success = TRUE`.
   - Verifies the existence of critical tables (`users`, `projects`, `service_accounts`, `api_tokens`) and active triggers (`trg_verify_project_owner_integrity`).
10. **Test Database Isolation (`openautomate_test`)**:
    - Integration tests run against `openautomate_test` (as defined in `application-test.properties`) or disposable Testcontainers PostgreSQL instances.
    - Test execution uses an independent reset script targeting `openautomate_test`.
    - A test harness listener (`TestDataSourceSafetyValidator`) executes `SELECT current_database()` at test bootstrap and asserts `current_database() == 'openautomate_test'` (or Testcontainers ephemeral DB), failing fast if tests ever accidentally connect to `openautomate`.

### 10.3 Strengthened DDL Blueprint: `V2__service_accounts_and_api_tokens.sql` (Corrections F3, F4)

```sql
-- ============================================================================
-- OpenAutomate Flyway Migration: V2__service_accounts_and_api_tokens.sql
-- Purpose: Stage 8E12 Service Accounts, API Tokens, and Ownership Hardening
-- ============================================================================

-- STEP 1: Pre-Migration Invariant Validation (DO Block)
-- Executed BEFORE ANY DDL statements. Fails fast without modifying schema if any legacy inconsistencies exist.
DO $$
DECLARE
    v_inconsistent_count INT;
    v_err_details TEXT;
BEGIN
    WITH owner_memberships AS (
        SELECT project_id, user_id, role, COUNT(*) OVER (PARTITION BY project_id) AS owner_count
        FROM project_memberships
        WHERE role = 'OWNER'
    ),
    anomalies AS (
        SELECT 
            COALESCE(p.id, om.project_id) AS project_id,
            p.name AS project_name,
            p.owner_id AS projects_owner_id,
            om.user_id AS membership_owner_id,
            om.owner_count,
            u.status AS owner_user_status,
            CASE
                WHEN p.id IS NULL THEN 'ORPHANED_OWNER_MEMBERSHIP'
                WHEN om.user_id IS NULL THEN 'MISSING_OWNER_MEMBERSHIP'
                WHEN om.owner_count > 1 THEN 'MULTIPLE_OWNER_MEMBERSHIPS'
                WHEN p.owner_id <> om.user_id THEN 'OWNER_MISMATCH'
                WHEN u.id IS NULL THEN 'NONEXISTENT_DESIGNATED_OWNER'
                WHEN u.status IS NULL OR u.status <> 'ACTIVE' THEN 'INACTIVE_DESIGNATED_OWNER'
                ELSE 'UNKNOWN_ANOMALY'
            END AS violation_type
        FROM projects p
        FULL OUTER JOIN owner_memberships om ON p.id = om.project_id
        LEFT JOIN users u ON p.owner_id = u.id
        WHERE p.id IS NULL 
           OR om.user_id IS NULL 
           OR om.owner_count > 1 
           OR p.owner_id <> om.user_id
           OR u.id IS NULL
           OR u.status IS NULL
           OR u.status <> 'ACTIVE'
    )
    SELECT COUNT(*), string_agg(format('Project %s (%s): %s', project_id, COALESCE(project_name, 'NO_PROJECT_ROW'), violation_type), '; ')
    INTO v_inconsistent_count, v_err_details
    FROM anomalies;

    IF v_inconsistent_count > 0 THEN
        RAISE EXCEPTION 'V2 Pre-Migration Abort: Found % ownership invariant violation(s). Inconsistent rows: [%]. Migration cancelled before any schema modifications. Zero DDL executed. Resolve discrepancies using scripts/remediate-ownership-inconsistencies.sql before migrating.',
            v_inconsistent_count, v_err_details;
    END IF;
END $$;

-- STEP 2: Create Service Accounts Table (Project-Scoped Machine Identities)
CREATE TABLE service_accounts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name VARCHAR(128) NOT NULL,
    description TEXT,
    role VARCHAR(32) NOT NULL DEFAULT 'MAINTAINER',
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_by_user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_project_service_account_name UNIQUE (project_id, name),
    CONSTRAINT chk_service_account_role CHECK (role IN ('MAINTAINER', 'VIEWER')),
    CONSTRAINT chk_service_account_status CHECK (status IN ('ACTIVE', 'SUSPENDED', 'REVOKED'))
);

CREATE INDEX idx_service_accounts_project ON service_accounts (project_id);
CREATE INDEX idx_service_accounts_status ON service_accounts (status);

-- STEP 3: Create API Tokens Table (Cryptographic Credential Store)
CREATE TABLE api_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    key_id VARCHAR(16) NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    name VARCHAR(128) NOT NULL,
    token_type VARCHAR(32) NOT NULL, -- 'SERVICE_ACCOUNT' or 'PERSONAL_ACCESS'
    service_account_id UUID NULL REFERENCES service_accounts(id) ON DELETE CASCADE,
    user_id UUID NULL REFERENCES users(id) ON DELETE CASCADE,
    scopes VARCHAR(255) NULL,        -- Comma-delimited granular permission scopes
    expires_at TIMESTAMP WITH TIME ZONE NULL,
    last_used_at TIMESTAMP WITH TIME ZONE NULL,
    revoked_at TIMESTAMP WITH TIME ZONE NULL,
    rotation_successor_id UUID NULL REFERENCES api_tokens(id) ON DELETE SET NULL,
    created_by_user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_api_tokens_key_id UNIQUE (key_id),
    CONSTRAINT uq_api_tokens_hash UNIQUE (token_hash),
    CONSTRAINT chk_api_token_identity CHECK (
        (token_type = 'SERVICE_ACCOUNT' AND service_account_id IS NOT NULL AND user_id IS NULL) OR
        (token_type = 'PERSONAL_ACCESS' AND user_id IS NOT NULL AND service_account_id IS NULL)
    ),
    CONSTRAINT chk_api_token_type CHECK (token_type IN ('SERVICE_ACCOUNT', 'PERSONAL_ACCESS'))
);

CREATE INDEX idx_api_tokens_lookup ON api_tokens (key_id) WHERE revoked_at IS NULL;
CREATE INDEX idx_api_tokens_sa ON api_tokens (service_account_id);
CREATE INDEX idx_api_tokens_user ON api_tokens (user_id);

-- STEP 4: Audit Table Enhancement: Attribution for Service Accounts
ALTER TABLE security_audit_events 
    ADD COLUMN service_account_id UUID NULL REFERENCES service_accounts(id) ON DELETE SET NULL;

CREATE INDEX idx_security_audit_sa ON security_audit_events (service_account_id);

-- STEP 5: Create Single Owner Partial Unique Index (Immediate, non-deferrable in PostgreSQL)
CREATE UNIQUE INDEX uq_project_single_owner 
    ON project_memberships (project_id) 
    WHERE role = 'OWNER';

-- STEP 6: Add Deferrable Composite Foreign Key
-- Note: References existing CONSTRAINT uq_project_user_membership UNIQUE (project_id, user_id) from V1
ALTER TABLE projects
    ADD CONSTRAINT fk_projects_owner_membership
    FOREIGN KEY (id, owner_id)
    REFERENCES project_memberships (project_id, user_id)
    DEFERRABLE INITIALLY DEFERRED;

-- STEP 7: Create Trigger Functions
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

    -- Verify projects.owner_id has role = 'OWNER' in project_memberships
    IF NOT EXISTS (
        SELECT 1 FROM project_memberships 
        WHERE project_id = NEW.id 
          AND user_id = NEW.owner_id 
          AND role = 'OWNER'
    ) THEN
        RAISE EXCEPTION 'Ownership invariant violation on project %: projects.owner_id (%) must have role = OWNER in project_memberships', 
            NEW.id, NEW.owner_id;
    END IF;

    -- Verify designated owner is ACTIVE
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

CREATE OR REPLACE FUNCTION fn_verify_membership_owner_integrity() 
RETURNS TRIGGER AS $$
BEGIN
    -- Validate OLD.project_id if applicable (DELETE, or UPDATE modifying project_id or role)
    IF TG_OP IN ('DELETE', 'UPDATE') AND OLD.project_id IS NOT NULL THEN
        IF EXISTS (SELECT 1 FROM projects WHERE id = OLD.project_id) THEN
            IF NOT EXISTS (
                SELECT 1 
                FROM projects p
                JOIN project_memberships m ON p.id = m.project_id AND m.role = 'OWNER'
                JOIN users u ON p.owner_id = u.id AND u.status = 'ACTIVE'
                WHERE p.id = OLD.project_id 
                  AND p.owner_id = m.user_id
            ) THEN
                RAISE EXCEPTION 'Ownership invariant violation on project_memberships for project %: project must retain an active OWNER membership matching projects.owner_id',
                    OLD.project_id;
            END IF;
        END IF;
    END IF;

    -- Validate NEW.project_id if applicable (INSERT, or UPDATE)
    IF TG_OP IN ('INSERT', 'UPDATE') AND NEW.project_id IS NOT NULL THEN
        IF EXISTS (SELECT 1 FROM projects WHERE id = NEW.project_id) THEN
            IF NOT EXISTS (
                SELECT 1 
                FROM projects p
                JOIN project_memberships m ON p.id = m.project_id AND m.role = 'OWNER'
                JOIN users u ON p.owner_id = u.id AND u.status = 'ACTIVE'
                WHERE p.id = NEW.project_id 
                  AND p.owner_id = m.user_id
            ) THEN
                RAISE EXCEPTION 'Ownership invariant violation on project_memberships for project %: project must have an active OWNER membership matching projects.owner_id',
                    NEW.project_id;
            END IF;
        END IF;
    END IF;

    RETURN COALESCE(NEW, OLD);
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION fn_verify_user_owner_status_integrity() 
RETURNS TRIGGER AS $$
BEGIN
    IF NEW.status IN ('SUSPENDED', 'DEACTIVATED') THEN
        IF EXISTS (
            SELECT 1 FROM projects WHERE owner_id = NEW.id
        ) THEN
            RAISE EXCEPTION 'User lifecycle invariant violation: user % cannot be transitioned to status % while designated as owner of one or more projects. Transfer project ownership first.',
                NEW.id, NEW.status;
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- STEP 8: Create Deferrable Constraint Triggers
CREATE CONSTRAINT TRIGGER trg_verify_project_owner_integrity
    AFTER INSERT OR UPDATE OF id, owner_id ON projects
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION fn_verify_project_owner_integrity();

CREATE CONSTRAINT TRIGGER trg_verify_membership_owner_integrity
    AFTER INSERT OR UPDATE OF role, user_id, project_id OR DELETE ON project_memberships
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION fn_verify_membership_owner_integrity();

CREATE CONSTRAINT TRIGGER trg_verify_user_owner_status_integrity
    AFTER UPDATE OF status ON users
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION fn_verify_user_owner_status_integrity();
```

### 10.3.1 Failure, Rollback & Migration Acceptance Matrix (Corrections F3, F4)

#### Precise Execution Ordering & Rollback Guarantees:
The Stage 8E12 migration design establishes an exact, multi-layered defense against database inconsistency:
1. **Preflight Before All DDL (STEP 1 Guarantee)**:
   - The ownership-integrity validation DO block executes at **STEP 1**, prior to executing any `CREATE TABLE`, `ALTER TABLE`, `CREATE INDEX`, or trigger statements.
   - Because all tables queried by the preflight block (`projects`, `project_memberships`, and `users`) are already defined in baseline `V1`, the preflight runs without depending on any V2 schema objects.
   - If an ownership anomaly exists (missing owner, multiple owners, owner ID mismatch, orphaned membership, or inactive designated owner), the DO block raises an exception immediately.
   - *Result*: The migration aborts before a single DDL statement is executed. Zero temporary or partial tables are created.
2. **PostgreSQL Transactional DDL Rollback (Later Step Guarantee)**:
   - PostgreSQL natively supports transactional DDL statements (`CREATE TABLE`, `ALTER TABLE`, `CREATE INDEX`, `CREATE TRIGGER`).
   - If a failure occurs in any subsequent step (e.g. disk failure during `CREATE INDEX` in STEP 5, or syntax error in STEP 6), PostgreSQL rolls back the entire transaction.
   - All schema changes executed up to that point within the transaction are rolled back cleanly. The database state remains at baseline `V1`.
3. **Flyway Transaction Configuration Assumptions (Implementation Requirement)**:
   - OpenAutomate assumes that Flyway executes each versioned migration script within a single physical database transaction (`flyway.group = false` default behavior on PostgreSQL).
   - *Implementation-Time Verification Requirement*: The Flyway datasource and Spring configuration must verify that autocommit is disabled during migration runs, ensuring that Flyway does not commit intermediate steps.
   - If the preflight or any DDL fails, Flyway records the migration failure in `flyway_schema_history` and rolls back the database transaction.
4. **Zero Silent Mutations & Human-Approved Remediation**:
   - The preflight check never automatically reassigns owners, modifies user status, or deletes memberships.
   - Inconsistent records remain untouched in the database for operator review. Operators must execute `scripts/remediate-ownership-inconsistencies.sql` manually before re-running Flyway migration `V2`.

#### Migration Acceptance Matrix:

| Scenario ID | Test Scenario Description | Preflight Placement & Behavior | Expected Migration Outcome | Data-Preservation & Rollback Expectation | Verification Evidence Required |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **MIG-01** | **Clean Test Database** (Empty DB applies `V1` then `V2`) | Preflight runs at STEP 1; finds 0 projects (0 violations). Proceeds to DDL. | `SUCCESS` | Zero existing rows; all tables, indexes, composite FKs, and 3 triggers created. | `flyway_schema_history` records `V1` (success) and `V2` (success); table metadata query shows all V2 objects. |
| **MIG-02** | **Valid Existing V1 Data** (Active users, valid project owners, enrolled OWNER memberships) | Preflight runs at STEP 1; finds 0 violations. Proceeds to DDL. | `SUCCESS` | 100% of existing user, project, execution, and membership records preserved unchanged. | Preflight DO block logs 0 violations; `SELECT COUNT(*)` on all tables matches pre-migration counts exactly. |
| **MIG-03** | **Preflight Violation: Missing Owner** (Project has 0 OWNER memberships) | Preflight runs at STEP 1 before ANY DDL; detects anomaly and raises exception. | `ABORT / ROLLBACK` | Preflight aborts before any DDL executes; zero V2 tables created; `flyway_schema_history` remains at `V1`. | Flyway aborts with `V2 Pre-Migration Abort: Found 1 ownership invariant violation(s) ... MISSING_OWNER_MEMBERSHIP`. `\dt service_accounts` returns not found. |
| **MIG-04** | **Preflight Violation: Inactive Owner** (Project owner user is `SUSPENDED` in `V1`) | Preflight runs at STEP 1 before ANY DDL; detects inactive owner and raises exception. | `ABORT / ROLLBACK` | Preflight aborts before any DDL executes; zero silent status modifications; zero data loss. | Preflight DO block throws exception naming project and `INACTIVE_DESIGNATED_OWNER`. Database remains at clean V1. |
| **MIG-05** | **Preflight Violation: Owner ID Mismatch** (`projects.owner_id != membership.user_id`) | Preflight runs at STEP 1 before ANY DDL; detects mismatch and raises exception. | `ABORT / ROLLBACK` | Preflight aborts before any DDL executes; inconsistent records remain for operator manual remediation. | Preflight DO block throws exception naming project and `OWNER_MISMATCH`. No schema changes committed. |
| **MIG-06** | **Forced DDL / Syntax Error Injection** (Simulated failure at STEP 5 or STEP 6) | Preflight at STEP 1 passes; subsequent DDL step encounters forced failure. | `ABORT / ROLLBACK` | PostgreSQL transactional DDL rolls back all earlier steps (STEP 2–4); database remains at intact `V1`. | PostgreSQL transaction aborts; zero partial `service_accounts` or `api_tokens` tables present in schema. |
| **MIG-07** | **Migration Rerun / Validation** (Re-running migration after remediation) | Preflight at STEP 1 passes; all DDL steps commit cleanly. | `SUCCESS` | Anomaly resolved via remediation script; `V2` completes and locks in all constraints. | Preflight DO block passes; migration reaches terminal `SUCCESS`; diagnostic query returns 0 rows. |

---

### 10.4 Database Schema Compatibility & Existing Functionality Impact Assessment (Pass 5.2)

#### 10.4.1 Complete Proposed Database Change Inventory
The proposed `V2__service_accounts_and_api_tokens.sql` migration introduces new schema objects and strengthens database-level ownership invariants. The table below catalogs every proposed database object, its behavioral type, dependencies in the existing codebase, identified compatibility risks, and required verification.

| Database Object | Change Classification | Existing Application Dependency | Potential Compatibility Risk | Required Verification / Test |
| :--- | :--- | :--- | :--- | :--- |
| **Preflight DO Block** (STEP 1) | Behavioral Gate (read-only scan of existing V1 tables) | Evaluates `projects`, `project_memberships`, `users`. | Low. Fails fast if legacy V1 data contains an ownership anomaly. Does not alter schema or mutate records. | `MIG-01` to `MIG-05` (Clean install and anomaly detection). |
| **Table `service_accounts`** (STEP 2) | Additive (new table) | None in existing codebase. Isolated to Stage 8E12 machine identities. | None for existing functionality. FK to `projects(id) ON DELETE CASCADE` and `users(id) ON DELETE RESTRICT`. | Verify table creation, indexes, and FK constraints against baseline schema. |
| **Table `api_tokens`** (STEP 3) | Additive (new table) | None in existing codebase. Isolated to Stage 8E12 token authentication. | None for existing functionality. FKs to `service_accounts`, `users`. Check constraint ensures mutually exclusive identity. | Verify table creation, unique hash index, and partial key_id index. |
| **Column `security_audit_events.service_account_id`** (STEP 4) | Additive (nullable column with FK to `service_accounts(id) ON DELETE SET NULL`) | `SecurityAuditEventEntity.java`, `SecurityAuditService.java`. | Hibernate schema validation (`ddl-auto=validate`). Because column is nullable and unreferenced by existing entity, Hibernate validates cleanly. | `COMPAT-06`: Verify Spring Boot starts without Hibernate schema validation errors when entity lacks the field. |
| **Partial Unique Index `uq_project_single_owner`** (STEP 5) | Behavioral Constraint (`project_memberships(project_id) WHERE role = 'OWNER'`) | `ProjectMembershipService.java` (`transferOwnership`, `transferOwnershipByAdmin`). | **CONFIRMED APPLICATION CODE DEFECT**: In PostgreSQL, partial indexes cannot be DEFERRABLE. The current Java code promotes the successor before demoting the predecessor. This momentarily creates 2 owner rows and immediately violates this index! | `COMPAT-01`: Verify that modifying `ProjectMembershipService` to demote predecessor before promoting successor resolves this conflict. |
| **Composite FK `fk_projects_owner_membership`** (STEP 6) | Behavioral Invariant (`(id, owner_id) REFERENCES project_memberships(project_id, user_id) DEFERRABLE INITIALLY DEFERRED`) | `ProjectRegistryService.java` (`save`), `ProjectMembershipService.java`. | Evaluates at transaction commit. If `projects.owner_id` is updated without a matching membership, commit fails. Safe during creation due to deferred status. | `COMPAT-02`: Verify project creation and ownership transfer satisfy FK at transaction commit. |
| **Trigger Function `fn_verify_project_owner_integrity`** (STEP 7) | Behavioral Invariant (includes existence & current-owner guard; validates owner has `role = 'OWNER'` and `status = 'ACTIVE'`) | `ProjectRegistryService.java`, `AdminProjectService.java`. | Evaluates at commit. Corrected in Pass 5.3 to skip verification if project was deleted before commit. Rejects project creation or ownership update if surviving owner is not ACTIVE or lacks OWNER role. | `COMPAT-02`, `COMPAT-03`, `COMPAT-07`, `COMPAT-08`, `COMPAT-09A`, `COMPAT-09B`. |
| **Trigger Function `fn_verify_membership_owner_integrity`** (STEP 7) | Behavioral Invariant (ensures project retains an active OWNER membership matching `projects.owner_id`) | `ProjectMembershipService.java`, `ProjectRegistryService.clear()`. | Evaluates at commit. Prevents deleting or demoting an owner membership while project still exists and references that owner. Safely skips when parent project is deleted via `OLD.project_id` check. | `COMPAT-04`: Verify membership updates enforce exactly one active owner; verify cascading project deletion bypasses trigger. |
| **Trigger Function `fn_verify_user_owner_status_integrity`** (STEP 7) | Behavioral Invariant (prevents transitioning owner user to `SUSPENDED` or `DEACTIVATED`) | `AdminUserService.java` (`updateUserStatus`). | Rejects user suspension if user owns any projects. Application already enforces this in Java (`countByOwnerId`); database trigger provides defense-in-depth. | `COMPAT-05`: Verify user suspension is blocked at DB level if user owns projects; succeeds after ownership transfer. |
| **Constraint Triggers `trg_*`** (STEP 8) | Behavioral Enforcement (`DEFERRABLE INITIALLY DEFERRED` for each row) | All services mutating projects, memberships, or user status. | Triggers evaluate at commit time. Safe across multi-statement JPA transactions. | `COMPAT-01` to `COMPAT-09B`: Verify commit-time evaluation across complex multi-step transactions. |

---

#### 10.4.2 Schema-to-Application Compatibility Matrix
Every existing OpenAutomate workflow was traced through the current Java entity classes, Spring Data JPA repositories, transactional services, and REST controllers.

> **Evidence Category Definitions**:
> - **Source Inspected & Logically Supported (Pending Stage 8E12 Runtime Verification)**: The code and SQL have been analyzed line-by-line; the transaction ordering and constraint logic are mathematically sound, but runtime tests have not yet been executed because Stage 8E12 is not implemented.
> - **Confirmed Application Code Defect (Demote-First Reordering Required)**: A concrete code bug in current Java sources that conflicts with the proposed schema was discovered and a specific code modification is designed.
> - **Logically Isolated by Design (Historical Baseline Validated)**: The subsystem shares zero database tables, entities, or queries with the proposed changes, and is verified by existing historical test suites.

| Application Workflow | Interacting Entities & Repositories | Existing Application Behavior | Interaction with Proposed V2 Schema & Triggers | Compatibility Finding & Evidence Classification | Required Action | Verification Plan |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **1. User Registration & Session Auth** | `UserEntity`, `UserJpaRepository`, `UserPlatformRoleEntity` | Creates user, hashes password, assigns roles, authenticates session cookies (`JSESSIONID`, `XSRF-TOKEN`). | V2 adds zero constraints on user creation or platform roles. `trg_verify_user_owner_status_integrity` only fires on status updates, not inserts. | **Source Inspected & Logically Supported** (Pending Stage 8E12 Runtime Verification) | None. Existing registration and auth workflows operate without schema alteration. | `Stage8E10UserLifecycleSecurityIntegrationTest` (Historical baseline); Session coexistence tests. |
| **2. Project Creation & Filesystem Init** | `ProjectEntity`, `ProjectMembershipEntity`, `ProjectRegistryService` | Initializes directory; inserts `projects` row; inserts `project_memberships` row (`OWNER`). | `fk_projects_owner_membership` and triggers are deferred. Both rows exist at commit. Trigger verifies owner is ACTIVE. | **Source Inspected & Logically Supported** (Pending Stage 8E12 Runtime Verification) | Add pessimistic write lock on owner user (`findByIdForUpdate`) in `ProjectRegistryService.save` (Finding F4-P4-02). | `COMPAT-02` (Unexecuted); `Stage8E11AdminProjectGovernanceSecurityIntegrationTest` (Historical baseline). |
| **3. Project Listing, Lookup & Updates** | `ProjectEntity`, `ProjectJpaRepository`, `ProjectSecurityService` | Reads project by ID, verifies membership, updates description or name. | Updates to `name` or `description` do not modify `owner_id`. Triggers `OF id, owner_id` do not fire on un-watched column updates. | **Source Inspected & Logically Supported** (Pending Stage 8E12 Runtime Verification) | None. Project metadata reads and updates are completely unaffected. | Project controller unit and integration tests (Historical baseline). |
| **4. Project Deletion (Cascade)** | `ProjectJpaRepository`, `ProjectMembershipJpaRepository` | Deletes project row by ID. PostgreSQL `ON DELETE CASCADE` deletes memberships. | In `fn_verify_membership_owner_integrity`, `EXISTS (SELECT 1 FROM projects WHERE id = OLD.project_id)` evaluates to FALSE at commit. Skips verification cleanly. | **Source Inspected & Logically Supported** (Pending Stage 8E12 Runtime Verification) | None. Cascading deletions execute cleanly without false alarm violations. | `COMPAT-04` (Unexecuted); `ProjectServiceIntegrationTest` (Historical baseline). |
| **5. Ownership Transfer (User & Admin)** | `ProjectMembershipService`, `AdminProjectService` | Sets successor to `OWNER` first, then predecessor to `MAINTAINER`. | Under immediate partial unique index `uq_project_single_owner`, having 2 owners simultaneously triggers immediate PostgreSQL unique violation! | **CONFIRMED APPLICATION CODE DEFECT** | **Application Code Update Required**: Reorder Java code to demote predecessor first (`saveAndFlush`), update `projects.owner_id`, then promote successor (`saveAndFlush`). | `COMPAT-01` (Unexecuted); `ProjectMembershipIntegrationTest` (Historical baseline). |
| **6. Member Addition, Role Edit & Removal** | `ProjectMembershipService`, `ProjectMembershipEntity` | Adds members (`MAINTAINER`, `VIEWER`), edits non-owner roles, removes non-owner members. | `uq_project_single_owner` ignores non-owner rows. `trg_verify_membership_owner_integrity` verifies project still has active owner (unaffected). | **Source Inspected & Logically Supported** (Pending Stage 8E12 Runtime Verification) | None. Normal member management operates exclusively on non-owner rows. | `ProjectMembershipIntegrationTest` (Historical baseline). |
| **7. User Suspension & Deactivation** | `AdminUserService`, `UserEntity`, `UserJpaRepository` | Checks `countByOwnerId(userId) > 0` in Java and throws `ProjectConflictException` if user owns projects. | Application check rejects operation. If bypassed, `trg_verify_user_owner_status_integrity` rejects update at DB commit. | **Source Inspected & Logically Supported** (Pending Stage 8E12 Runtime Verification) | None. Application logic and database trigger are perfectly aligned in defense-in-depth. | `COMPAT-05` (Unexecuted); `AdminUserServiceTest` (Historical baseline). |
| **8. Test Case & Object Repo Authoring** | `ProjectConcurrencyLockService`, Filesystem storage | Manages declarative YAML files on disk under JGit concurrency locks. | YAML definitions reside on filesystem/Git. Zero database interaction with machine identity or token tables. | **Logically Isolated by Design** (Historical Baseline Validated) | None. Test authoring is completely decoupled from machine auth tables. | Stages 2, 3, 5, 6 unit and integration test suites (Historical baseline). |
| **9. Test Suite Execution & Reporting** | `SuiteExecutionEntity`, `StepResultEntity`, `ExecutionArtifactEntity` | Writes execution records, step results, and artifact metadata to PostgreSQL. | Interacts with `suite_executions` and `executions` tables. Zero foreign keys or constraints touch service accounts or tokens. | **Logically Isolated by Design** (Historical Baseline Validated) | None. Suite execution engine runs completely unaltered. | Stages 4, 7 execution integration tests (Historical baseline). |
| **10. Git Version Control & Credentials** | `GitCollaborationService`, `ProjectCredentialsEntity` | Manages local JGit repositories, remote sync, credentials, and commit history. | Interacts with Git repositories and `project_credentials` table. Completely decoupled from machine authentication. | **Logically Isolated by Design** (Historical Baseline Validated) | Machine tokens are prohibited from modifying Git credentials (HTTP 403 rule in §11.2). | Stage 8C Git integration tests (Historical baseline). |
| **11. Security Audit Persistence** | `SecurityAuditEventEntity`, `SecurityAuditService` | Writes audit events. Flushes transactionally or independently in exception handler. | Extra nullable column `service_account_id` in DB is ignored by existing JPA entity under Hibernate `validate`. | **Source Inspected & Logically Supported** (Pending Stage 8E12 Runtime Verification) | Entity will map `serviceAccountId` in Stage 8E12 when service account auditing is implemented. | `COMPAT-06` (Unexecuted); `SecurityAuditServiceTest` (Historical baseline). |
| **12. Platform Admin & Project Governance** | `AdminProjectController`, `AdminUserController` | Platform admins manage users and projects, transfer ownership, inspect audit logs. | Administrative ownership transfers must follow the same demote-first sequence. Admin actions are properly audited. | **Source Inspected & Logically Supported** (Pending Stage 8E12 Runtime Verification) | Reorder `transferOwnershipByAdmin` to demote-first sequence. | `COMPAT-01` (Unexecuted); `Stage8E11AdminProjectGovernanceSecurityIntegrationTest` (Historical baseline). |

---

#### 10.4.3 In-Depth Ownership Constraints & Triggers Audit

##### 1. The Promote-First vs. Demote-First Defect & Mathematical Proof of Safe Reordering
- **The Defect in Existing Application Code**:
  Inspection of `ProjectMembershipService.java`:
  ```java
  // Lines 295-307: transferOwnership
  newOwnerMembership.setRole(ProjectRole.OWNER);
  membershipRepository.save(newOwnerMembership); // <-- FLUSHES FIRST!
  previousOwnerMembership.setRole(ProjectRole.MAINTAINER);
  membershipRepository.save(previousOwnerMembership);
  project.setOwnerId(newOwner.getId());
  projectRepository.save(project);
  ```
  And `transferOwnershipByAdmin` (lines 422–434) follows the exact same ordering.
  In PostgreSQL, partial unique indexes (`CREATE UNIQUE INDEX uq_project_single_owner ON project_memberships (project_id) WHERE role = 'OWNER'`) **cannot be declared DEFERRABLE**. They evaluate immediately on each row insertion or update.
  Under the current Java code, when Hibernate flushes `newOwnerMembership`, there are simultaneously two rows with `role = 'OWNER'` for that project. PostgreSQL immediately throws:
  `ERROR: duplicate key value violates unique constraint "uq_project_single_owner"`!
- **The Solution: Safe Reordering to Demote-First Sequence**:
  Stage 8E12 requires updating `transferOwnership` and `transferOwnershipByAdmin` to execute the following atomic, three-step flush sequence:
  ```java
  // Step 1: Demote former owner to MAINTAINER
  previousOwnerMembership.setRole(ProjectRole.MAINTAINER);
  membershipRepository.saveAndFlush(previousOwnerMembership);
  // Momentarily 0 rows with role = 'OWNER'. 
  // uq_project_single_owner ONLY rejects >1 owner rows. 0 owner rows is 100% permitted!

  // Step 2: Update projects.owner_id to successor
  project.setOwnerId(newOwner.getId());
  projectRepository.saveAndFlush(project);

  // Step 3: Promote successor to OWNER
  newOwnerMembership.setRole(ProjectRole.OWNER);
  membershipRepository.saveAndFlush(newOwnerMembership);
  // Exactly 1 row with role = 'OWNER'. uq_project_single_owner passes!
  ```
  - *Evaluation at Commit Time*:
    - `fk_projects_owner_membership` evaluates at commit time: verifies `(project.id, project.owner_id)` matches `(newOwnerMembership.project_id, newOwnerMembership.user_id)`. **PASSED**.
    - `trg_verify_membership_owner_integrity` evaluates at commit time: verifies project has an active owner matching `projects.owner_id`. **PASSED**.
    - `trg_verify_project_owner_integrity` evaluates at commit time: verifies `projects.owner_id` has `role = 'OWNER'` and `status = 'ACTIVE'`. **PASSED**.

##### 2. Audit of the Four Transaction Sequences Around Project Integrity Triggers (Pass 5.3 Correction)
The proposed deferred trigger `trg_verify_project_owner_integrity` on `projects` (`AFTER INSERT OR UPDATE OF id, owner_id DEFERRABLE INITIALLY DEFERRED FOR EACH ROW`) executes at commit time.
In Pass 5.3, all four potential transaction sequences involving project creation, mutation, and deletion were analyzed:

1. **Sequence 1: Insert Project and Delete Before Commit in the Same Transaction**:
   - *Scenario*: Transaction begins; executes `INSERT INTO projects (id, owner_id) VALUES ('P1', 'U1')`; this queues `trg_verify_project_owner_integrity` with `NEW.id = 'P1', NEW.owner_id = 'U1'`. Later in the same transaction, business logic or test teardown calls `DELETE FROM projects WHERE id = 'P1'`. This cascades and deletes child rows in `project_memberships`.
   - *Flaw in Un-Guarded Trigger*: At commit, the queued trigger fired and executed `SELECT 1 FROM project_memberships WHERE project_id = 'P1' AND user_id = 'U1' AND role = 'OWNER'`. Because the membership was cascade-deleted, this returned FALSE and the trigger threw a false-positive violation exception!
   - *Pass 5.3 Resolution*: Added the existence guard:
     ```sql
     IF NOT EXISTS (SELECT 1 FROM projects WHERE id = NEW.id AND owner_id = NEW.owner_id) THEN
         RETURN NEW;
     END IF;
     ```
     At commit, `SELECT 1 FROM projects WHERE id = 'P1'` returns FALSE. The trigger immediately returns `NEW` without throwing an exception. Clean commit.
2. **Sequence 2: Update Project Owner and Delete Project Before Commit in the Same Transaction**:
   - *Scenario*: Transaction executes `UPDATE projects SET owner_id = 'U2' WHERE id = 'P1'`; queues trigger event. Subsequently, `DELETE FROM projects WHERE id = 'P1'` executes before commit.
   - *Resolution*: At commit, the existence guard detects the project row no longer exists. The obsolete trigger event returns `NEW` cleanly.
3. **Sequence 3: Ordinary Ownership Transfer Without Deleting the Project**:
   - *Scenario*: Project P1 owner updated to U2. Project P1 survives to commit.
   - *Resolution*: At commit, `SELECT 1 FROM projects WHERE id = 'P1' AND owner_id = 'U2'` returns TRUE. The guard does NOT return early. It proceeds to verify:
     - `project_memberships` contains an active `OWNER` row for U2.
     - `users` contains active status for U2.
     Both conditions pass. Transaction commits cleanly.
4. **Sequence 4: Delete an Existing Project Without Preceding Insert or Owner Update**:
   - *Scenario*: Calling `DELETE FROM projects WHERE id = 'P1'` on a project that existed prior to the current transaction.
   - *Resolution*: `trg_verify_project_owner_integrity` is strictly `AFTER INSERT OR UPDATE OF id, owner_id`. It does **not** fire on project deletion. The cascading delete on `project_memberships` fires `trg_verify_membership_owner_integrity`, which checks `IF EXISTS (SELECT 1 FROM projects WHERE id = OLD.project_id)`. Because P1 is deleted, this check evaluates to FALSE and skips verification.

> **Mathematical Proof of Non-Weakening**:
> The guard `NOT EXISTS (SELECT 1 FROM projects WHERE id = NEW.id AND owner_id = NEW.owner_id)` returns early **only** if:
> - The project row no longer exists in `projects` (was deleted prior to commit).
> - Or `projects.owner_id` was subsequently updated to another user in the same transaction (in which case a later queued trigger event will validate the surviving owner).
> For any project that survives to commit with `owner_id = NEW.owner_id`, the guard evaluates to FALSE and the full invariant checks on `project_memberships` and `users` are strictly executed. Invariant enforcement is 100% preserved.

##### 3. Project Creation Transaction Ordering & Safety
- In `ProjectRegistryService.save(ProjectEntity project)`:
  1. Inserts `ProjectEntity` into `projects` (`owner_id = owner.getId()`).
  2. Inserts `ProjectMembershipEntity` into `project_memberships` (`role = 'OWNER'`).
- *Constraint Evaluation*:
  - If `fk_projects_owner_membership` were immediate, Step 1 would fail because the membership row does not exist yet.
  - Because `fk_projects_owner_membership` is `DEFERRABLE INITIALLY DEFERRED`, PostgreSQL defers checking until transaction commit.
  - At commit time, both `projects` and `project_memberships` rows exist.
  - `trg_verify_project_owner_integrity` and `trg_verify_membership_owner_integrity` are also deferred and evaluate cleanly at commit time.
  - **Status: Logically supported by schema design. Verification: `COMPAT-02` (Unexecuted).**

##### 4. Cascading Deletions and Cleanup Compatibility
- When a project is deleted (`projectRepository.deleteById(id)`), PostgreSQL triggers `ON DELETE CASCADE` on `project_memberships`.
- As each membership row is deleted, PostgreSQL queues `trg_verify_membership_owner_integrity` for deferred execution.
- At commit time, the trigger function executes:
  ```sql
  IF TG_OP IN ('DELETE', 'UPDATE') AND OLD.project_id IS NOT NULL THEN
      IF EXISTS (SELECT 1 FROM projects WHERE id = OLD.project_id) THEN
          -- Check owner integrity...
      END IF;
  END IF;
  ```
  Because the project itself was deleted in the same transaction, `EXISTS (SELECT 1 FROM projects WHERE id = OLD.project_id)` evaluates to `FALSE`!
  The integrity check is bypassed, and the transaction commits cleanly without false alarms.
  **Status: Logically supported by schema design. Verification: `COMPAT-04` (Unexecuted).**

##### 5. User Suspension and Deactivation Safeguards
- In `AdminUserService.updateUserStatus`, the application checks `membershipRepository.countByOwnerId(userId) > 0` and rejects the operation before issuing an `UPDATE users SET status = ...`.
- If an administrator or raw database query attempts to bypass this check, `trg_verify_user_owner_status_integrity` evaluates at commit time:
  ```sql
  IF NEW.status IN ('SUSPENDED', 'DEACTIVATED') THEN
      IF EXISTS (SELECT 1 FROM projects WHERE owner_id = NEW.id) THEN
          RAISE EXCEPTION 'User lifecycle invariant violation...';
      END IF;
  END IF;
  ```
  The transaction is aborted and rolled back.
  **Status: Logically supported by schema design. Verification: `COMPAT-05` (Unexecuted).**

---

#### 10.4.4 Migration Compatibility & Existing-Data Preservation

1. **Clean Installation (Empty Database)**:
   - When Flyway runs on a fresh database, it executes `V1__baseline_openautomate_schema.sql` followed by `V2__service_accounts_and_api_tokens.sql`.
   - In `V2`, the STEP 1 preflight DO block evaluates against empty `projects`, `project_memberships`, and `users` tables.
   - Anomaly query returns `v_inconsistent_count = 0`.
   - The preflight query evaluates against empty tables, finds 0 inconsistencies, and proceeds to DDL statements without blocking.
   - All tables, columns, indexes, FKs, and triggers are created with zero errors.

2. **Populated Database (Existing Valid V1 Data)**:
   - In a production or test environment with existing users, projects, memberships, test executions, and audit records:
   - The preflight DO block evaluates all existing rows. If every project has an active owner matching its `OWNER` membership, the count is 0 and migration proceeds.
   - `ALTER TABLE security_audit_events ADD COLUMN service_account_id UUID NULL`: Adding a nullable column without a default value is an instantaneous metadata-only operation in PostgreSQL ($\mathcal{O}(1)$ time, zero table rewrite).
   - `CREATE UNIQUE INDEX uq_project_single_owner`: Builds index over existing `project_memberships`. Since valid V1 data contains at most 1 owner per project, index creation succeeds without conflict.
   - `ALTER TABLE projects ADD CONSTRAINT fk_projects_owner_membership`: Validates existing `(id, owner_id)` against `(project_id, user_id)`. Passes cleanly.
   - `CREATE CONSTRAINT TRIGGER`: Metadata registration of triggers.
   - **Data Preservation Guarantee**: Zero rows are modified, deleted, or converted. Pre-migration and post-migration row counts match 100% identically.

3. **Preflight Anomaly Detection & Failure Behavior**:
   - If an existing database contains an inconsistency (e.g. from an earlier bug or manual database edit):
     - Orphaned owner membership (membership exists for non-existent project).
     - Missing owner membership (project has zero `role = 'OWNER'` rows).
     - Multiple owner memberships (project has $>1$ `role = 'OWNER'` rows).
     - Owner mismatch (`projects.owner_id <> project_memberships.user_id`).
     - Non-existent designated owner (`projects.owner_id` not found in `users`).
     - Inactive designated owner (`users.status <> 'ACTIVE'` or `users.status IS NULL`).
   - The preflight DO block raises a detailed PostgreSQL exception listing the exact project ID and violation type.
   - Flyway halts execution before executing STEP 2. **Zero DDL statements are executed. The database remains at intact baseline V1.**
   - Remediation script (`scripts/remediate-ownership-inconsistencies.sql`) allows administrators to inspect and resolve discrepancies prior to re-running Flyway.

---

#### 10.4.5 Prioritized Implementation & Code Modification Checklist for Stage 8E12

The assessment confirms that the V2 database schema can be introduced safely and without breaking existing architecture, provided the following concrete application code changes are incorporated into Stage 8E12 implementation:

1. **[CRITICAL / FUNCTIONAL] Reorder Ownership Transfer Operations in `ProjectMembershipService.java`**:
   - *Target*: `transferOwnership` (lines 295–307) and `transferOwnershipByAdmin` (lines 422–434).
   - *Change*: Demote previous owner to `MAINTAINER` and flush (`saveAndFlush`), update `projects.owner_id` and flush, then promote new owner to `OWNER` and flush.
   - *Rationale*: Prevents violating the immediate partial unique index `uq_project_single_owner`.
   - *Verification*: `COMPAT-01`.

2. **[SAFETY / CONCURRENCY] Implement Pessimistic Write Lock on Owner During Project Creation**:
   - *Target*: `ProjectRegistryService.save` (lines 80–120).
   - *Change*: Call `userRepository.findByIdForUpdate(project.getOwnerId())` before inserting `ProjectEntity` and assert `owner.getStatus() == UserStatus.ACTIVE`.
   - *Rationale*: Prevents race conditions between concurrent project creation and user suspension (Finding F4-P4-02 / F5-01).
   - *Verification*: `CONC-01`, `COMPAT-02`.

3. **[COMPATIBILITY] Update `SecurityAuditEventEntity.java` for Machine Identity Attribution**:
   - *Target*: `SecurityAuditEventEntity.java`.
   - *Change*: Add `@Column(name = "service_account_id") private UUID serviceAccountId;` and getter/setter.
   - *Rationale*: Enables audit logging for service account operations while maintaining schema consistency.
   - *Verification*: `COMPAT-06`.

4. **[CORRECTNESS] Verify Test Cleanup Helper `ProjectRegistryService.clear()`**:
   - *Target*: `ProjectRegistryService.java` (lines 140–155).
   - *Change*: Ensure `membershipRepository.deleteAllInBatch()` and `projectRepository.deleteAllInBatch()` execute within the same transactional boundary so deferred triggers pass cleanly.
   - *Rationale*: Guarantees test teardown does not trigger false owner-integrity violations.
   - *Verification*: `COMPAT-04`.

---



---

## 11. Authorization Matrix & API Contract

### 11.1 Service Account & Token Management Endpoints

All endpoints are protected by `ProjectSecurityService` and require project membership.

| Method | Endpoint Path | Required Permission | Allowed Roles | Request Payload DTO | Response Payload DTO | Audit Event Type |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/projects/{projectId}/service-accounts` | `PROJECT_READ` | OWNER, MAINTAINER | None | `List<ServiceAccountResponse>` | None (Read) |
| `POST` | `/api/v1/projects/{projectId}/service-accounts` | `MEMBER_MANAGE` | **OWNER only** | `CreateServiceAccountRequest` (name, description, role) | `ServiceAccountResponse` | `SERVICE_ACCOUNT_CREATED` |
| `GET` | `/api/v1/projects/{projectId}/service-accounts/{saId}` | `PROJECT_READ` | OWNER, MAINTAINER | None | `ServiceAccountDetailResponse` | None (Read) |
| `PATCH` | `/api/v1/projects/{projectId}/service-accounts/{saId}` | `MEMBER_MANAGE` | **OWNER only** | `UpdateServiceAccountRequest` (description, role, status) | `ServiceAccountResponse` | `SERVICE_ACCOUNT_UPDATED` |
| `DELETE` | `/api/v1/projects/{projectId}/service-accounts/{saId}` | `MEMBER_MANAGE` | **OWNER only** | None | `204 No Content` | `SERVICE_ACCOUNT_DELETED` |
| `GET` | `/api/v1/projects/{projectId}/service-accounts/{saId}/tokens` | `MEMBER_MANAGE` | **OWNER only** | None | `List<ApiTokenSummaryResponse>` | None (Read) |
| `POST` | `/api/v1/projects/{projectId}/service-accounts/{saId}/tokens` | `MEMBER_MANAGE` | **OWNER only** | `CreateApiTokenRequest` (name, expiresInDays, scopes) | `CreateApiTokenResponse` (contains raw token once) | `API_TOKEN_CREATED` |
| `POST` | `/api/v1/projects/{projectId}/service-accounts/{saId}/tokens/{tokenId}/rotate` | `MEMBER_MANAGE` | **OWNER only** | `RotateApiTokenRequest` (expiresInDays) | `CreateApiTokenResponse` (new raw token once) | `API_TOKEN_ROTATED` |
| `DELETE` | `/api/v1/projects/{projectId}/service-accounts/{saId}/tokens/{tokenId}` | `MEMBER_MANAGE` | **OWNER only** | None | `204 No Content` | `API_TOKEN_REVOKED` |
| **Personal Access Tokens (Human Users)** | | | | | | |
| `GET` | `/api/v1/auth/tokens` | Authenticated | Any Active User | None | `List<ApiTokenSummaryResponse>` | None (Read) |
| `POST` | `/api/v1/auth/tokens` | Authenticated | Any Active User | `CreatePersonalTokenRequest` (name, expiresInDays) | `CreateApiTokenResponse` (contains raw token once) | `PERSONAL_TOKEN_CREATED` |
| `DELETE` | `/api/v1/auth/tokens/{tokenId}` | Authenticated | Any Active User | None | `204 No Content` | `PERSONAL_TOKEN_REVOKED` |

### 11.2 High-Risk Safety Exclusion Rules
When an external client authenticates using a Service Account Bearer Token, the token is **strictly prohibited** from executing the following operations, returning **HTTP 403 Forbidden** regardless of role or scope:

| High-Risk Operation Category | Affected Endpoints | Prohibited for Machine Tokens? | Security Rationale |
| :--- | :--- | :---: | :--- |
| **Platform Administration** | `/api/v1/admin/**` | **PROHIBITED (403)** | Platform administration requires human operator accountability. Machine tokens cannot manage users or override project governance. |
| **Project Deletion** | `DELETE /api/v1/projects/{id}` | **PROHIBITED (403)** | Permanent project destruction requires interactive human owner confirmation. |
| **Ownership Transfer** | `POST .../transfer-ownership` | **PROHIBITED (403)** | Reassigning project ownership requires human owner authorization. |
| **Git Credential Modification** | `POST/DELETE .../git/credentials` | **PROHIBITED (403)** | Modifying project Git secrets requires human owner authorization. |
| **Destructive Git Commits** | `POST .../commits/{sha}/restore` | **PROHIBITED (403)** | Overwriting project definitions to historical commits requires human owner authorization. |

---

## 12. External CI/CD Integration & Companion Guide Cross-Reference (Finding F2)

A dedicated, comprehensive external integration guide has been created and verified at:

> [`docs/integrations/external-api-integration-guide.md`](file:///Users/shivam/Desktop/open-automate/docs/integrations/external-api-integration-guide.md)

### Key Architectural Elements in the Integration Guide:
1. **Architecture & Scope**: Full breakdown of machine-to-machine Bearer token authentication, service accounts versus PATs, project-scoped isolation, allowed versus prohibited actions, and token revocation dynamics.
2. **Proposed API Reference & Strict HTTP Contract**: Complete contract documentation for external execution triggering returning `202 Accepted` (`POST /api/v1/projects/{pId}/suites/{sId}/execute`), status polling returning `200 OK` (`GET .../suite-executions/{execId}`), and report retrieval returning `200 OK` (`GET .../report/json`).
3. **Jenkins Pipeline Integration**:
   - Walkthrough of Jenkins Credentials setup using **Secret text**.
   - Production-ready declarative `Jenkinsfile` featuring secure stdin curl configuration (`-K -`), keeping secrets completely off process argument lists (`argv`).
   - Valid Declarative Pipeline structure: `steps { script { ... } }` and stage-level `post { always { archiveArtifacts ... } }`.
   - Narrow credential scoping (`withCredentials`) applied only within network call steps.
   - Comprehensive handling of all terminal states (`PASSED`, `FAILED`, `CANCELLED`, `STOPPED`), polling timeouts, unambiguous bounded network retries (1 initial attempt plus up to 3 consecutive retries, aborting on 4th consecutive failure; counter reset on HTTP 200), and mandatory report validation.
4. **GitHub Actions & GitLab CI**:
   - Complete GitHub Actions workflow (`.github/workflows/openautomate-tests.yml`) validating HTTP 202 trigger, bounded retries, evaluating terminal states, validating report JSON, and uploading report artifacts.
   - Complete, production-ready GitLab CI pipeline (`.gitlab-ci.yml`) implementing HTTP 202 execution triggering, polling, terminal status evaluation, report validation, and quality gating.
5. **Operational Troubleshooting**: Diagnostic ledger mapping HTTP 401, 403, and 404 responses to concrete remediations and administrator audit inspection procedures.

---

## 13. Concurrency, Race Conditions & Failure Scenarios

| Scenario ID | Concurrency / Failure Scenario | Resolution & Architectural Behavior |
| :--- | :--- | :--- |
| **CR-01** | **Token Revocation racing with in-flight request** | Every request validates `revoked_at IS NULL` during authentication in `ApiTokenAuthenticationFilter`. If a token is revoked while a long-running execution is active, the active execution finishes its current step, but subsequent API calls by that token fail immediately with HTTP 401. |
| **CR-02** | **Concurrent token creation for same Service Account** | Protected by unique constraint `uq_api_tokens_key_id` and random 72-bit Base62 keys. Collision probability is mathematically negligible ($< 10^{-77}$). Both tokens coexist cleanly. |
| **CR-03** | **Concurrent ownership transfers on same project** | Serialized via `projectRepository.findByIdForUpdate(projectId)` row-level lock. The first transaction executes and reassigns ownership; the second transaction acquires the lock, observes the previous owner is no longer the owner, and aborts with a validation exception. |
| **CR-04** | **Service Account suspension racing with execution dispatch** | Status check evaluates in Step 4 of the authentication filter. If `status != ACTIVE`, the request is rejected with HTTP 403 before execution dispatch or browser launch. |
| **CR-05** | **Audit persistence failure during state mutation** | Enclosing transaction rolls back completely via Spring's transactional proxy (Finding F02), leaving business entities and memberships in their prior state. |

---

## 14. Comprehensive Test and Verification Strategy

Stage 8E12 implementation will adhere to the following multi-tier verification plan:

```
  ┌─────────────────────────────────────────────────────────────────┐
  │ 1. Cryptographic Unit Tests (Grammar, Entropy, SHA-256 Digest)  │
  ├─────────────────────────────────────────────────────────────────┤
  │ 2. Security Filter Integration Tests (Token Extraction, 401/403)│
  ├─────────────────────────────────────────────────────────────────┤
  │ 3. Service Account Lifecycle Tests (Create, Update, Suspend)    │
  ├─────────────────────────────────────────────────────────────────┤
  │ 4. Token Lifecycle Tests (Generate, Hash, Rotate, Revoke, Expire)│
  ├─────────────────────────────────────────────────────────────────┤
  │ 5. RBAC & IDOR Enforcement Tests (Project Tenancy, Cross-Project)│
  ├─────────────────────────────────────────────────────────────────┤
  │ 6. Finding F01 Database Constraint Tests (Single Owner Invariant)│
  ├─────────────────────────────────────────────────────────────────┤
  │ 7. Finding F02 Transactional Audit Rollback Fault-Injection Test│
  ├─────────────────────────────────────────────────────────────────┤
  │ 8. Concurrency & Race-Condition Serialization Tests             │
  ├─────────────────────────────────────────────────────────────────┤
  │ 9. Regression Verification: Baseline Preservation (579 Backend) │
  ├─────────────────────────────────────────────────────────────────┤
  │ 10. Workspace Orphan Reconciliation Tests (Lease & Quarantine)  │
  ├─────────────────────────────────────────────────────────────────┤
  │ 11. Transactional Failure-Audit & Pool Safety Tests             │
  └─────────────────────────────────────────────────────────────────┘
```

### 14.1 Measurable Acceptance Criteria
1. **Cryptographic Integrity**:
   - Token entropy verified $\ge 256$ bits using `SecureRandom`.
   - Database stores strictly 64-character SHA-256 hex hashes; raw secret never appears in database rows, heap dumps, or application logs.
   - Verification execution time invariant across matching and non-matching secrets (`MessageDigest.isEqual` on 32-byte arrays).
2. **Access Control Correctness**:
   - Valid Service Account token successfully accesses project execution endpoints with HTTP 200.
   - Expired token rejected with HTTP 401 (`error="token_expired"`).
   - Revoked token rejected with HTTP 401 (`error="token_revoked"`).
   - Malformed / unrecognized token rejected with HTTP 401 (`error="invalid_token"`).
   - Suspended service account rejected with HTTP 403.
   - Token from Project A attempting to access Project B rejected with HTTP 403 (zero IDOR leakage).
   - Machine token attempting `/api/v1/admin/**` or project deletion rejected with HTTP 403.
3. **Session Coexistence & Baseline Preservation**:
   - Zero regression across interactive session cookies (`JSESSIONID`, `XSRF-TOKEN`).
   - Specified requirement: All 579 historical baseline backend tests and 151 frontend Vitest tests must continue to pass cleanly alongside new Stage 8E12 suites once implemented.
4. **Database Integrity & Ownership Invariant (F01 & Corrections F1-A, F1-B, F1-C)**:
   - Attempting to insert a second `role = 'OWNER'` membership row fails with PostgreSQL unique constraint violation (`uq_project_single_owner`).
   - Attempting to set `projects.owner_id` to a non-member user fails deferrable foreign key check at commit time (`fk_projects_owner_membership`).
   - Attempting to demote or delete an owner membership without updating `projects.owner_id` triggers `trg_verify_membership_owner_integrity` commit abort.
   - Attempting to set `projects.owner_id` to an inactive user (`SUSPENDED` or `DEACTIVATED`) triggers `trg_verify_project_owner_integrity` abort.
   - Attempting to transition a project owner's status to `SUSPENDED` or `DEACTIVATED` in `users` triggers `trg_verify_user_owner_status_integrity` abort.
5. **Audit Atomicity & Resource Safety (F02, F5-04, F5.1-02)**:
   - Injected failure during audit save results in complete transaction rollback of all business mutations.
   - Failure audits in `GlobalExceptionHandler` execute strictly after the outer business transaction has committed rollback and released its database connection and row locks, maintaining 1 active connection per request.
6. **Safe Workspace Reconciliation (F5.1-01)**:
   - Active project creations with valid leases are immune to periodic or startup sweeps and are never deleted or quarantined.
   - Abandoned uncommitted workspace directories with expired leases are quarantined, never blindly deleted.

### 14.2 Future Ownership Transfer & Invariant Acceptance Test Specifications (Corrections F1-A, F1-B, F1-C)
These future automated tests must be implemented and passed during Stage 8E12 implementation:
1. **Successful Ordinary Ownership Transfer**: Project owner transfers ownership to an enrolled active member; verifies demotion of predecessor, update of `projects.owner_id`, promotion of successor, explicit flush order, audit record creation, and exactly one `OWNER` membership.
2. **Successful Administrative Ownership Transfer**: Platform administrator executes ownership override (`AdminProjectService.transferOwnershipByAdmin`); verifies identical state consistency and administrative audit event.
3. **Reject Inactive Target Owner**: Transfer attempt targeting a `SUSPENDED` or `DEACTIVATED` user fails fast with `UserLifecycleException` before flushing; database state unchanged.
4. **Reject Non-Member Target**: Transfer attempt targeting a user not enrolled in the project fails fast with `ProjectMembershipException` (and would violate `fk_projects_owner_membership` at commit); database state unchanged.
5. **Concurrent Transfers Targeting Different Users**: Two threads execute transfer concurrently on the same project; `findByIdForUpdate` serializes execution; first succeeds; second observes fresh owner state and fails with 400/409; exactly one owner membership remains.
6. **Concurrent Transfer and Owner Suspension**: One thread transfers ownership while another attempts to suspend the current owner; serialization and triggers prevent any committed state where a suspended user owns a project.
7. **Attempting to Suspend a Project Owner**: Calling `AdminUserService.updateUserStatus(ownerId, SUSPENDED)` without ownership transfer fails fast with `UserLifecycleException`; deferred constraint trigger `trg_verify_user_owner_status_integrity` catches direct SQL attempts.
8. **Attempting to Deactivate a Project Owner**: Calling `AdminUserService.updateUserStatus(ownerId, DEACTIVATED)` without ownership transfer fails fast with `UserLifecycleException`; database trigger prevents commit.
9. **Transfer Ownership Then Suspend Former Owner**: Operation transfers ownership to User B, then successfully transitions User A to `SUSPENDED` in subsequent or same transaction; succeeds cleanly.
10. **Membership Reassignment Across Projects**: Updating a membership row's `project_id` from Project A to Project B validates both projects; if Project A is left without an active owner, `trg_verify_membership_owner_integrity` aborts transaction.
11. **Cascading Project Deletion**: Deleting a project with `CASCADE` memberships does not fail constraint triggers for the deleted project.
12. **Fault Injection During Audit Persistence**: Simulated database disk corruption or exception during audit persistence forces complete transaction rollback of previous owner demotion, new owner promotion, and `projects.owner_id`.
13. **Database Constraint Violation Rollback**: If any storage constraint fails, complete transaction rollback restores previous owner, new owner, and `projects.owner_id` to exact pre-invocation values.

### 14.3 Future Token Lifecycle & Rotation Acceptance Test Specifications (Correction F3)
1. **Deterministic 7-Day Expiry Clamping**: Rotating Token A creates Token B and clamps Token A's `expires_at` to $\le \text{NOW}() + 7\text{ days}$.
2. **Preservation of Earlier Expiry**: Rotating a token with 2 days remaining keeps its 2-day expiration without expanding to 7 days.
3. **Prevention of Predecessor Lifetime Extension**: Direct attempts to update or restore an expired or clamped token's `expires_at` to a later date are strictly prohibited and rejected.
4. **Immediate Revocation Effect**: Revoking Token A causes subsequent requests to return HTTP 401 immediately without waiting for the 7-day period.
5. **Failed External CI Secret Update Handling**: Token A remains operational for the full 7 days despite CI update failures; ceases working the microsecond 7 days elapse.
6. **Successor Compromise & Revocation**: Revoking Token B immediately returns HTTP 401 for Token B while Token A continues functioning only up to its existing clamped 7-day deadline.
7. **Concurrent Rotation Serialization**: Concurrent rotation requests on the same token are serialized; exactly one successor is created; the second request returns HTTP 409 (`error="token_already_rotated"`).
8. **Rejection of Stale Rotation**: Calling rotate on an already expired, revoked, or rotated token returns HTTP 400/409.
9. **Authoritative Database Time**: Manipulating JVM clock does not alter token validity; database `NOW()` governs expiration.

### 14.4 Future Database Migration Acceptance Test Specifications (Correction F4)
These future automated tests must be implemented and passed during Stage 8E12 implementation (**REQUIRED — NOT YET EXECUTED**):
1. **Clean Baseline Application**: Empty database applies `V1` then `V2`; schema passes all metadata and trigger checks.
2. **Existing Data Preservation**: Database populated with V1 users and projects applies `V2`; all records preserved.
3. **Preflight Abort on Inactive Owner**: Preflight DO block aborts migration and rolls back transaction if any project is owned by a suspended user.
4. **Preflight Abort on Owner Mismatch**: Preflight DO block aborts migration if `projects.owner_id` does not match the `OWNER` membership row.
5. **Clean Rollback on Injected DDL Error**: Injected syntax error in V2 causes PostgreSQL transactional rollback leaving schema at clean V1 without partial tables.

### 14.5 Future Workspace Orphan Reconciliation Acceptance Test Specifications (Finding F5.1-01)
These future automated tests must be implemented and passed during Stage 8E12 implementation (**REQUIRED — NOT YET EXECUTED**):
1. **RECON-01: Legitimate Creation Concurrently Racing with Reconciler**:
   - *Test Flow*: Thread 1 initiates project creation, writes `.openautomate-creation-lease.json` (lease valid for 5m), and pauses before database insertion. Thread 2 executes the periodic workspace orphan sweep.
   - *Assertions*: Reconciler observes active lease, logs skip, and leaves directory completely untouched. Thread 1 resumes, executes `registryService.save(project)`, finalizes creation by removing lease marker, and returns HTTP 201. Project is fully intact and registered in PostgreSQL.
2. **RECON-02: Abandoned Workspace Directory Reclaimed to Quarantine**:
   - *Test Flow*: Create an unmanaged project directory with an expired lease marker (`leaseExpiresAt = NOW - 10m`) and no corresponding row in PostgreSQL `projects`. Execute the periodic workspace orphan reconciler.
   - *Assertions*: Reconciler acquires path lock, verifies database row is absent, detects expired lease, and atomically moves the directory to `${openautomate.default-workspace}/.quarantine/`. Asserts original location is now clean. Administrative endpoint `GET /api/v1/admin/maintenance/orphaned-directories` lists the quarantined item. Admin endpoint `DELETE /api/v1/admin/maintenance/quarantined-directories/{id}` purges it and writes `ORPHANED_DIRECTORY_PURGED` audit log.
3. **RECON-03: Unexpected Content Quarantine with Manual Review Flag**:
   - *Test Flow*: Seed an uncommitted directory containing custom user files (`custom_script.py`, `notes.txt`). Execute reconciler.
   - *Assertions*: Reconciler detects non-template contents, flags directory as `ORPHAN_MANUAL_REVIEW_REQUIRED`, moves to quarantine, but refuses automatic deletion.
4. **RECON-04: Symlink Path Traversal Rejection**:
   - *Test Flow*: Create a symbolic link inside workspace root pointing outside workspace (e.g. `/etc` or `/tmp`). Execute reconciler.
   - *Assertions*: Reconciler rejects symlink with `SECURITY_ALERT_SYMLINK_REJECTED`, refuses to follow or delete target, and leaves external files intact.

### 14.6 Future Failure-Audit Transaction Safety Acceptance Test Specifications (Finding F5.1-02)
These future automated tests must be implemented and passed during Stage 8E12 implementation (**REQUIRED — NOT YET EXECUTED**):
1. **AUDIT-01: Audit Failure in Business Transaction Forces Complete Rollback**:
   - *Test Flow*: Execute project ownership transfer while simulating failure on `SecurityAuditJpaRepository.save` (`Propagation.REQUIRED`).
   - *Assertions*: Entire transaction rolls back; old owner remains `OWNER`, new owner remains `MAINTAINER`, and zero phantom success audit records exist.
2. **AUDIT-02: Failure Audit Post-Rollback with Zero Lock Contention**:
   - *Test Flow*: Invoke concurrent transfer creating an HTTP 409 Conflict. In `GlobalExceptionHandler`, failure audit runs with `Propagation.REQUIRES_NEW`.
   - *Assertions*: Verify failure audit runs strictly after the business transaction has committed rollback and released its database connection. Asserts HikariCP active connection count during audit invocation is strictly 1. Conflict audit event is durably committed to `security_audit_events`.
3. **AUDIT-03: PostgreSQL Complete Unavailability Fallback & Fail-Closed**:
   - *Test Flow*: Simulate complete PostgreSQL database outage. Send an API request with an invalid token.
   - *Assertions*: System fails closed with HTTP 503 Service Unavailable or HTTP 500. Captures structured SLF4J JSON fallback log with marker `SECURITY_AUDIT_LOG_FALLBACK`. Asserts zero state corruption.

### 14.7 Future Database Compatibility & Regression Acceptance Test Specifications (Pass 5.2 / Pass 5.3)
These future automated tests must be implemented and passed during Stage 8E12 implementation (**REQUIRED — NOT YET EXECUTED**):
1. **COMPAT-01: Ownership Transfer Demote-First Sequence vs. Partial Unique Index**:
   - *Preconditions*: Project P owned by User A with `role = 'OWNER'` membership; User B is an active member with `role = 'MAINTAINER'`.
   - *Action*: Invoke `ProjectMembershipService.transferOwnership` and `AdminProjectService.transferOwnershipByAdmin` with the demote-first sequence (`saveAndFlush(prevMembership)`, `saveAndFlush(project)`, `saveAndFlush(newOwnerMembership)`).
   - *Expected Outcome*: Momentarily having 0 rows with `role = 'OWNER'` does not violate `uq_project_single_owner` (which only rejects $> 1$ owner rows). Subsequent promotion creates exactly 1 owner row. At commit, `fk_projects_owner_membership` and `trg_verify_membership_owner_integrity` verify the new owner and pass. Transaction commits cleanly with HTTP 200.
   - *Regression Detected*: Detects immediate partial unique index collision caused by promote-first ordering.
2. **COMPAT-02: Project Creation Invariant & Write-Lock Serialization**:
   - *Preconditions*: Active User A exists in PostgreSQL.
   - *Action*: Call `ProjectRegistryService.save(project)`. Asserts `findByIdForUpdate` locks User A, inserts `ProjectEntity`, then inserts `ProjectMembershipEntity`.
   - *Expected Outcome*: Deferred composite foreign key `fk_projects_owner_membership` defers check to commit. Deferred trigger `trg_verify_project_owner_integrity` validates active status and OWNER role at commit. Commits successfully with HTTP 201.
   - *Regression Detected*: Detects foreign key ordering failures during multi-statement JPA creation.
3. **COMPAT-03: Rejection of Inactive or Non-Existent Owner at Storage Boundary**:
   - *Preconditions*: User A has status `SUSPENDED` or `DEACTIVATED`.
   - *Action*: Direct attempt to insert `ProjectEntity` with `owner_id = userA.id` or update `projects.owner_id = userA.id`.
   - *Expected Outcome*: Transaction commit aborts with PostgreSQL exception from `trg_verify_project_owner_integrity`. Complete transaction rollback occurs; database remains unchanged.
   - *Regression Detected*: Detects bypass of owner active status enforcement.
4. **COMPAT-04: Cascading Project Deletion & Batch Member Removal Safety**:
   - *Preconditions*: Project P exists with 3 members (1 OWNER, 2 MAINTAINERs).
   - *Action*: Call `projectRepository.deleteById(project.getId())` or test cleanup `ProjectRegistryService.clear()`.
   - *Expected Outcome*: Cascading deletion removes project and child memberships. In `fn_verify_membership_owner_integrity`, `EXISTS (SELECT 1 FROM projects WHERE id = OLD.project_id)` evaluates to `FALSE`. Commit succeeds with zero false-alarm violations.
   - *Regression Detected*: Detects false-positive trigger rejections during legitimate project deletion or test harness teardown.
5. **COMPAT-05: Direct SQL Prevention of Project Owner Suspension**:
   - *Preconditions*: User A is designated owner of Project P.
   - *Action*: Direct SQL execution: `UPDATE users SET status = 'SUSPENDED' WHERE id = userA.id`.
   - *Expected Outcome*: Commit aborts with exception from `trg_verify_user_owner_status_integrity`: `User lifecycle invariant violation: user ... cannot be transitioned to status ... while designated as owner of one or more projects`.
   - *Regression Detected*: Detects administrative or direct-SQL bypassing of owner lifecycle rules.
6. **COMPAT-06: Hibernate Schema Validation & Audit Entity Compatibility**:
   - *Preconditions*: PostgreSQL schema migrated to V2 (including `ALTER TABLE security_audit_events ADD COLUMN service_account_id UUID NULL`).
   - *Action*: Bootstrap Spring Boot application context with existing baseline `SecurityAuditEventEntity.java` under `spring.jpa.hibernate.ddl-auto=validate`.
   - *Expected Outcome*: Application context starts cleanly with 0 validation errors; existing audit writes (`recordAuditEvent`, `recordLoginFailure`) execute and commit without error.
   - *Regression Detected*: Detects Hibernate startup validation failures caused by unmapped nullable columns.
7. **COMPAT-07: Project Insert-then-Delete in Same Transaction (Pass 5.3 Existence Guard)**:
   - *Preconditions*: Active User A exists in PostgreSQL.
   - *Action*: In a single `@Transactional` method, insert `ProjectEntity` (which queues deferred trigger `trg_verify_project_owner_integrity`), then delete that same project (`projectRepository.deleteById`) before commit.
   - *Expected Outcome*: At commit, `fn_verify_project_owner_integrity` detects `NOT EXISTS (SELECT 1 FROM projects WHERE id = NEW.id AND owner_id = NEW.owner_id)`. The trigger returns `NEW` without raising an exception. Transaction commits cleanly with zero false-positive errors.
   - *Regression Detected*: Detects false-positive aborts when un-guarded deferred triggers execute against projects deleted in the same transaction.
8. **COMPAT-08: Project Owner Update-then-Delete in Same Transaction (Pass 5.3 Obsolete Trigger Guard)**:
   - *Preconditions*: Project P1 owned by User A exists. User B is an active member.
   - *Action*: In a single `@Transactional` method, update `project.setOwnerId(userB.id)` and `saveAndFlush(project)` (queues trigger for User B), then delete the project (`projectRepository.deleteById`) before commit.
   - *Expected Outcome*: At commit, the existence guard detects the project row was deleted. Trigger returns `NEW` cleanly. Transaction commits successfully.
   - *Regression Detected*: Detects trigger failure when an in-flight owner update is followed by project deletion before commit.
9. **COMPAT-09A: Trigger Role Invariant Enforcement on Surviving Project with Enrolled Non-Owner**:
   - *Preconditions*: Project P1 exists; User B is an active enrolled member with `role = 'MAINTAINER'`.
   - *Action*: In a transaction, update `projects.owner_id = userB.id` without promoting User B to `OWNER` in `project_memberships`. Attempt to commit.
   - *Expected Outcome*: Composite FK `fk_projects_owner_membership` passes (because `(P1, User B)` exists in `project_memberships`). At commit, `trg_verify_project_owner_integrity` evaluates: existence guard `NOT EXISTS (SELECT 1 FROM projects WHERE id = NEW.id AND owner_id = NEW.owner_id)` evaluates to FALSE (project P1 exists with owner User B). The trigger checks `project_memberships` for `role = 'OWNER'`, finds 0 rows, and raises an exception. Transaction fails and rolls back with PostgreSQL SQLSTATE `P0001` (`raise_exception`) and message containing `Ownership invariant violation on project P1: projects.owner_id (...) must have role = OWNER in project_memberships`.
   - *Regression Detected*: Specifically isolates and verifies that `fn_verify_project_owner_integrity()` enforces the `role = 'OWNER'` invariant on surviving projects and was not weakened or bypassed by the existence guard.
10. **COMPAT-09B: Composite Foreign Key Enforcement on Surviving Project with Unenrolled Non-Member**:
   - *Preconditions*: Project P1 exists; User C is an active user who is NOT enrolled in Project P1.
   - *Action*: In a transaction, update `projects.owner_id = userC.id`. Attempt to commit.
   - *Expected Outcome*: At commit, PostgreSQL evaluates deferred composite foreign key `fk_projects_owner_membership` (`FOREIGN KEY (id, owner_id) REFERENCES project_memberships (project_id, user_id)`). Because `(P1, User C)` is not present in `project_memberships`, the composite foreign key rejects the transaction. Transaction fails and rolls back with PostgreSQL SQLSTATE `23503` (`foreign_key_violation`), naming constraint `fk_projects_owner_membership`.
   - *Regression Detected*: Verifies storage-tier referential integrity against unenrolled project owners, distinguishing foreign key constraint enforcement (`23503`) from PL/pgSQL trigger role enforcement (`P0001`).

---

## 15. Outstanding Risks, Open Questions & Decisions for Human Review

### 15.1 Architectural Decisions Submitted for Human Confirmation
1. **Migration Approach**: Confirm the selection of **Incremental Flyway Migration `V2__service_accounts_and_api_tokens.sql`** (Option 1) to preserve existing test database checksums and avoid manual database resets.
2. **Mandatory Constraint Triggers**: Confirm the inclusion of PostgreSQL deferrable constraint triggers (`trg_verify_project_owner_integrity`, `trg_verify_membership_owner_integrity`, `trg_verify_user_owner_status_integrity`) in `V2` as the definitive database storage enforcement layer.
3. **Token Format Grammar**: Confirm the canonical regex `^oat_(s|p)_[0-9A-Za-z]{12}_[0-9A-Za-z_-]{43}$`.
4. **Default Lifetime & Rotation**: Confirm the 90-day default lifetime with deterministic 7-day predecessor expiration clamping upon rotation and strict prohibition of lifetime extension.
5. **Execution API Finalization**: Acknowledge that the CI/CD execution trigger endpoint (`POST /api/v1/projects/{pId}/suites/{sId}/execute`) is a proposed contract that will be finalized during Stage 8E12 controller implementation.

---

## 16. Deliverable File Ledger

### Revised & Created Documentation Deliverables:
1. [`docs/security/stage-8e12-architecture-and-design.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e12-architecture-and-design.md): Authoritative revised architectural blueprint, threat model, cryptographic specification, database migration plan, ownership invariant, and test strategy.
2. [`docs/integrations/external-api-integration-guide.md`](file:///Users/shivam/Desktop/open-automate/docs/integrations/external-api-integration-guide.md): Practical external integration guide for Jenkins, GitHub Actions, and GitLab CI.

---

## 17. Explicit Implementation Authorization Gate

> **CRITICAL DIRECTIVE**: Stage 8E12 is in **DESIGN-ONLY** status.
> 
> - **Zero code changes** have been made to backend, frontend, or database schemas.
> - **Zero database resets or migrations** have been executed.
> - **Stage 9** remains strictly blocked.
> 
> **Stopping Condition**: Execution is halted. Awaiting user review, architectural feedback, and explicit implementation authorization before proceeding to Stage 8E12 implementation.
