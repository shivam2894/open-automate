# OpenAutomate Stage 8E12 — API Tokens & Service Accounts
## Revised Architecture, Security Design, Database Blueprint, and Invariant Specification

> **Document Version**: 2.5.0 (Pass 3 Concurrency Hardening & Design Audit)  
> **Status**: **REVISED — READY FOR HUMAN REVIEW** (Architecture and Design Only — Implementation NOT Started)  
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

### 1.2 Summary of Final Design Corrections in Version 2.5.0 (Pass 3 Concurrency Audit)
This revised document incorporates all findings from the Pass 3 independent concurrency audit:
- **Deadlock Claim Correction & Risk Mitigation**: Eliminated unsupported claims that application lock ordering makes deadlocks "impossible". Replaced with an evidence-backed engineering protocol: hierarchical lock ordering ($\mathbf{projects} \longrightarrow \mathbf{users}$) with deterministic lexicographical sorting (`ORDER BY id ASC`), bounded lock timeouts (5s), PostgreSQL deadlock detection (SQLSTATE `40P01`) and lock timeout (SQLSTATE `55P03`) handling, Spring exception translation to HTTP `409 Conflict`, and client retry rules.
- **Realistic Concurrency Tracing**: Traced and verified all concurrency edge cases across service boundaries: target user suspension racing with transfer to that user, old owner suspension racing with transfer away, multi-project ownership, project creation racing with user lifecycle mutation, and membership mutations racing with transfers.
- **Clarified Existing vs. Proposed Behavior**: Formally cataloged that current source code in `ProjectMembershipService` promotes before demoting without `saveAndFlush`, and `AdminUserService` executes a non-locking count query. Explicitly designated demote-first flush ordering, target user locking, and sorted project locking as **Stage 8E12 implementation requirements**.
- **10-Scenario Concurrency Acceptance Matrix**: Expanded the acceptance matrix to include 10 comprehensive concurrency scenarios (**CONC-01** through **CONC-10**) with initial states, locked rows, lock acquisition order, expected transaction outcomes, HTTP responses, database invariant guarantees, and required automated tests.
- **Preserved Core CI/CD & Migration Foundations**: Preserved all Pass 2 achievements: HTTP `202 Accepted` trigger contract, valid Declarative Pipeline syntax, preflight DO block at STEP 1 before any DDL, and unambiguous retry policy (1 initial attempt + up to 3 retries, aborting on 4th consecutive failure; reset on HTTP 200).

### 1.3 Strict Scope Boundaries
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
All statements in this document are strictly categorized into:
1. **Source-Verified Facts**:
   - Operational metadata and memberships reside in PostgreSQL; test specifications reside in Git YAML workspaces. Verified via inspected entity classes and `V1__baseline_openautomate_schema.sql`.
   - `project_memberships` in `V1` defines `CONSTRAINT uq_project_user_membership UNIQUE (project_id, user_id)`.
2. **Historical Test Results**:
   - As audited and verified in Stage 8E11 (`docs/security/stage-8e11-security-audit-report.md`): **579 backend tests** passing; **151 frontend Vitest tests** passing; **0 TypeScript compiler errors** and zero build failures.
3. **Clean-Room Design Decisions**:
   - Dedicated `service_accounts` table scoped to `project_id`.
   - SHA-256 storage and constant-time verification for machine tokens.
   - Non-atomic 6-step token rotation protocol with deterministic 7-day predecessor expiration clamping.
   - Incremental Flyway migration `V2` strategy.
   - Mandatory Dual PostgreSQL Deferrable Constraint Triggers for ownership invariant enforcement.
4. **Proposed Contracts**:
   - Machine Bearer token filter (`ApiTokenAuthenticationFilter`).
   - Dedicated external CI/CD execution endpoints (`POST .../suites/{suiteId}/execute`, `GET .../suite-executions/{executionId}`, `GET .../report/json`).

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

##### Realistic Concurrency Protocol, Lock Ordering & Deadlock Mitigation (Corrections F1-C, F4, Pass 3 Audit):
To preserve the ownership invariant under concurrent execution while minimizing deadlock risks, OpenAutomate defines a multi-layered concurrency protocol across the service layer and database schema:

$$\text{Global Lock Ordering Hierarchy: } \mathbf{projects} \longrightarrow \mathbf{users}$$

1. **Row Locks Acquired by Each Operation**:
   - **Project Ownership Transfer (`transferOwnership` / `transferOwnershipByAdmin`)**:
     1. Locks project row: `projectRepository.findByIdForUpdate(projectId)`.
     2. Re-reads project state under lock.
     3. Locks target user row: `userRepository.findByIdForUpdate(targetUserId)`.
     4. Adheres strictly to the $\mathbf{projects} \longrightarrow \mathbf{users}$ hierarchy.
   - **Human User Suspension & Deactivation (`AdminUserService.updateUserStatus`)**:
     - *Source-Verified Finding*: The current implementation in `AdminUserService.updateUserStatus` executes `projectRepository.countByOwnerId(targetUser.getId())`, which is a non-locking query that does not serialize against concurrent ownership transfers.
     - ***Stage 8E12 Implementation Requirement***: `AdminUserService.updateUserStatus` MUST be updated during Stage 8E12 to acquire row-level write locks on all projects currently owned by the user in **deterministic, ascending project ID order**:
       ```java
       List<ProjectEntity> ownedProjects = projectRepository.findAllByOwnerIdForUpdate(targetUser.getId());
       if (!ownedProjects.isEmpty()) {
           throw new ProjectConflictException("Cannot deactivate user who is the primary owner of active project(s). Transfer project ownership before deactivating.");
       }
       ```
       Where repository query defines deterministic lexicographical sorting:
       ```sql
       SELECT p FROM ProjectEntity p WHERE p.ownerId = :userId ORDER BY p.id ASC
       ```
       If any project is found, the service throws `ProjectConflictException` and rolls back immediately (releasing project locks). Only if `ownedProjects.isEmpty()` does the service proceed to acquire the user row lock `userRepository.findByIdForUpdate(targetUser.getId())` and update the status.
   - **Project Membership Modification & Deletion (`ProjectMembershipService`)**:
     - All membership role updates (`updateRole`) and removals (`deleteMembership`) must acquire the enclosing project's pessimistic row lock via `projectRepository.findByIdForUpdate(projectId)` before modifying membership rows.
     - Removing or demoting the designated owner is rejected prior to DML issuance and physically blocked by `trg_verify_membership_owner_integrity`.
   - **Cross-Project Operations (e.g. Membership Reassignment)**:
     - When an operation touches multiple projects (Project A and Project B), both project rows MUST be locked in deterministic ascending lexicographical order: `min(idA, idB)` followed by `max(idA, idB)`.

2. **Analysis of Critical Concurrency Races**:
   - **Race A: Transfer to User B vs. Suspension of Target User B**:
     - *Case 1 (Suspension runs first)*: User B owns 0 projects. Suspension checks owned projects (0 found), locks User B row. Transfer of Project P to User B locks Project P, then attempts to acquire User B lock. Transfer blocks on User B lock. Suspension sets `User B.status = SUSPENDED` and commits, releasing lock. Transfer unblocks, re-reads User B under lock, observes `status == SUSPENDED`, throws `UserLifecycleException`, and rolls back.
     - *Case 2 (Transfer runs first)*: Transfer locks Project P, then locks User B. Suspension attempts to lock User B and blocks. Transfer updates Project P owner to User B and commits, releasing User B lock. Suspension unblocks under User B lock, re-reads owned projects under lock, finds Project P, throws `ProjectConflictException`, and rolls back.
     - *Defense-in-Depth*: Even if an application lock were omitted, `trg_verify_user_owner_status_integrity` evaluates at `COMMIT` time, sees User B owns Project P, raises an exception, and rolls back the suspension.
   - **Race B: Transfer away from Owner A vs. Suspension of Old Owner A**:
     - Transfer locks Project P, demotes User A to `MAINTAINER`, updates `projects.owner_id = User B`, and commits.
     - If suspension runs after transfer commits: User A owns 0 projects, so suspension succeeds cleanly.
     - If suspension runs while transfer is pending: Suspension attempts to lock Project P, blocks on Project P lock, and serializes cleanly after transfer commits.
   - **Race C: Project Creation vs. User Suspension**:
     - `ProjectService.createProject` sets `projects.owner_id = currentUser.getId()`.
     - If suspension commits first: At commit of project creation, deferred trigger `trg_verify_project_owner_integrity` executes `SELECT 1 FROM users WHERE id = NEW.owner_id AND status = 'ACTIVE'`. Because owner is suspended, the trigger raises an exception and rolls back project creation.
     - If project creation commits first: At commit of suspension, deferred trigger `trg_verify_user_owner_status_integrity` checks `SELECT 1 FROM projects WHERE owner_id = NEW.id`. Because user now owns the new project, the trigger raises an exception and rolls back user suspension.
   - **Race D: Multi-Project Ownership**:
     - If User A owns Project 1, Project 2, and Project 3, `findAllByOwnerIdForUpdate` locks all three projects using `ORDER BY id ASC`. This prevents lock cycle inversion if another concurrent administrative process inspects multiple projects.

3. **Deadlock Risk Mitigation, Bounded Timeouts & Error Mapping (Correction C)**:
   - *Engineering Reality*: Strict lock ordering and lexicographical sorting **mitigate** deadlock risk significantly, but cannot mathematically guarantee deadlock impossibility across complex relational graphs with concurrent foreign-key validations, index scans, and dynamic query predicates.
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
     - Non-idempotent operations (e.g. manual administrative transfers) fail closed and prompt the operator to review the current committed state.
   - *Complete Transaction Rollback*: On any locking exception or abort, Spring rolls back the entire physical transaction; zero partial database modifications commit.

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

### 8.4 Comprehensive Concurrency Acceptance Matrix (Pass 3 Audit — 10 Scenarios)

The following matrix documents the concrete transaction outcomes, locking behavior, and invariant preservation rules across 10 critical concurrency scenarios. These scenarios represent **future implementation acceptance tests** that must be implemented and executed during Stage 8E12:

| Scenario ID | Concurrent Operations & Initial State | Locked Rows & Acquisition Order | Expected Serialization & Transaction Outcome | Expected HTTP Result | Final Database Invariants & Audit Guarantee | Automated Test Needed (Required, Not Yet Executed) |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **CONC-01** | **Two Simultaneous Ownership Transfers on Same Project**<br/>Project P owned by User A; Tx1 transfers to User B, Tx2 transfers to User C. | Tx1 acquires Project P lock (`findByIdForUpdate`). Tx2 blocks on Project P lock. | Tx1 completes demote-first transfer to User B and commits. Tx2 unblocks, re-reads Project P under lock, detects previous owner is no longer User A, terminates cleanly. | Tx1: `200 OK`<br/>Tx2: `409 Conflict` or `400 Bad Request` | Exactly 1 OWNER membership (User B); `projects.owner_id == User B`. Exactly 1 audit record for User B. | `testConcurrentOwnershipTransfersOnSameProjectSerialized()` |
| **CONC-02** | **Transfer to User B vs. Suspension of Target User B**<br/>User B is active member of Project P; Tx1 transfers P to B, Tx2 suspends B. | Tx1 locks Project P, then attempts User B. Tx2 locks User B (0 owned projects). | If Tx2 locks User B first, Tx1 blocks; Tx2 suspends B and commits; Tx1 unblocks, sees B is `SUSPENDED`, aborts. If Tx1 locks B first, Tx2 blocks; Tx1 commits; Tx2 unblocks, sees B owns P, aborts. | Winner: `200 OK`<br/>Loser: `409 Conflict` or `400 Bad Request` | Designated owner is never suspended. Invariant strictly preserved; failed tx rolls back completely. | `testTransferToUserRacingWithUserSuspension()` |
| **CONC-03** | **Transfer Away from User A vs. Suspension of Old Owner A**<br/>User A owns Project P; Tx1 transfers P to B, Tx2 suspends A. | Tx1 locks Project P, then User B. Tx2 queries `findAllByOwnerIdForUpdate(A)`. | Tx1 demotes A to `MAINTAINER` and commits. Tx2 unblocks, finds A owns 0 projects, suspends A successfully. If Tx2 runs first, it sees A owns P and rejects suspension. | Both: `200 OK` (if Tx1 commits first)<br/>or Tx2: `409 Conflict` | User A is suspended only when no longer owner of Project P. Project P has active owner User B. | `testTransferAwayFromOwnerRacingWithOldOwnerSuspension()` |
| **CONC-04** | **Suspension vs. Transfers Across Multiple Projects**<br/>User A owns Projects P1 and P2; Tx1 suspends A, Tx2 transfers P1 to B, Tx3 transfers P2 to C. | Tx1 locks P1 and P2 using `ORDER BY id ASC`. Tx2 locks P1. Tx3 locks P2. | Deterministic lexicographical sorting prevents lock cycles. If transfers commit first, Tx1 suspends A. If Tx1 locks first, transfers wait or fail on lock timeout. | Serialized outcomes; any timed-out tx returns `409 Conflict` | All projects retain active owners. No orphaned projects; no uncontrolled deadlock cycles. | `testSuspensionRacingWithMultiProjectTransfersSorted()` |
| **CONC-05** | **Membership Reassignment vs. Ownership Transfer**<br/>User B member of P1; Tx1 transfers P1 to B, Tx2 reassigns B to Project P2. | Tx1 locks P1, then B. Tx2 locks P1 and P2 in sorted order (`min`, `max`). | Serialized by P1 lock. If Tx2 reassigns B first, Tx1 detects B is not a member of P1 and aborts. If Tx1 commits first, Tx2 attempt to reassign sole owner fails `trg_verify_membership_owner_integrity`. | Winner: `200 OK`<br/>Loser: `400 Bad Request` or `409 Conflict` | Both P1 and P2 retain exactly 1 valid, active owner. | `testMembershipReassignmentRacingWithOwnershipTransfer()` |
| **CONC-06** | **Membership Deletion vs. Ownership Transfer**<br/>User B member of P1; Tx1 transfers P1 to B, Tx2 deletes B's membership from P1. | Both Tx1 and Tx2 must acquire Project P1 write lock via `findByIdForUpdate`. | Serialized on P1 lock. If Tx2 deletes B first, Tx1 detects B is not a member and aborts. If Tx1 commits first, B becomes owner and cannot be deleted. | Winner: `200 OK`<br/>Loser: `400 Bad Request` or `409 Conflict` | P1 never transferred to non-member; designated owner membership cannot be deleted. | `testMembershipDeletionRacingWithOwnershipTransfer()` |
| **CONC-07** | **Audit Persistence Failure During Ownership Transfer**<br/>Ownership transfer transaction in progress; audit database connection fails. | Tx locks Project P and User B. DML updates executed. Audit fails. | `recordProjectAuditEventTransactional` (`Propagation.REQUIRED`) throws unchecked exception. Spring transaction marks rollback-only. | `500 Internal Server Error` (sanitized) | Zero entity mutations commit. Project owner, memberships, and audit logs remain 100% in pre-transfer state. | `testAuditPersistenceFailureForcesCompleteRollback()` |
| **CONC-08** | **Lock Timeout or Deadlock Victim**<br/>Two concurrent transactions wait on conflicting locks for $> 5$ seconds. | Conflicting locks held; `lock_timeout = '5s'` or PostgreSQL deadlock detector fires. | PostgreSQL aborts statement (`55P03` or `40P01`). Spring throws exception. Physical transaction rolls back cleanly. | `409 Conflict` (`error="concurrent_modification_conflict"`) | Zero partial state committed. Client receives actionable retry response; database state pristine. | `testLockTimeoutAndDeadlockVictimCleanRollback()` |
| **CONC-09** | **Concurrent Project Creation vs. User Lifecycle Change**<br/>User A creates Project P (Tx1) while Admin suspends User A (Tx2). | Tx1 creates P with `owner_id = A`. Tx2 sets `A.status = SUSPENDED`. | If Tx2 commits first, Tx1 commit triggers `trg_verify_project_owner_integrity`, sees A suspended, rolls back P. If Tx1 commits first, Tx2 commit triggers `trg_verify_user_owner_status_integrity`, rolls back suspension. | Winner: `201 Created` or `200 OK`<br/>Loser: `409 Conflict` or `400 Bad Request` | No suspended user ever becomes owner of a newly created project; no project owner is suspended. | `testProjectCreationRacingWithUserSuspension()` |
| **CONC-10** | **Concurrent Transfer vs. Last-Admin or Last-Owner Protection**<br/>User A is sole project owner and sole platform admin. Tx1 transfers project; Tx2 demotes admin role. | Tx1 locks project row. Tx2 checks active admin count under lock. | Both invariants independently enforced: Project must retain exactly 1 owner; platform must retain $\ge 1$ active admin. | Valid: `200 OK`<br/>Invalid: `409 Conflict` or `400 Bad Request` | Platform admin count $\ge 1$; project owner count $== 1$. Both security invariants strictly maintained. | `testOwnershipTransferRacingWithLastAdminProtection()` |

---

## 9. Transactional Audit Consistency & Finding F02 Disposition

### 9.1 Technical Analysis of Finding F02
Stage 8E11 Finding F02 observed that while integration tests verified validation failures do not persist audit events, there was no automated fault-injection test proving that a database persistence failure during `SecurityAuditService.recordProjectAuditEventTransactional` forces the enclosing business transaction and entity mutations to roll back.

In OpenAutomate:
- `SecurityAuditService.recordAuditEvent(...)` defaults to `Propagation.REQUIRES_NEW` (for perimeter failures like failed logins that must commit even if an operation fails).
- `SecurityAuditService.recordProjectAuditEventTransactional(...)` explicitly uses `Propagation.REQUIRED`. When called inside an active `@Transactional` business method, it participates in the **same physical database transaction**.
- If `security_audit_events` persistence fails (e.g., database constraint violation, connection timeout, disk full), an unchecked exception is propagated to Spring's transaction interceptor, which marks the transaction as rollback-only and rolls back all database mutations (including the project owner update and membership role changes).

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
    @DisplayName("F02: Injected audit failure forces complete rollback of ownership transfer")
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

## 10. Database Schema Evolution & Migration Strategy (Revision R6 & Finding F4)

### 10.1 Comparative Analysis of Migration Strategies

The review required comparing incremental Flyway migration `V2` against rebuilding the baseline schema:

| Evaluation Dimension | Strategy 1: Incremental Flyway Migration `V2` (Selected) | Strategy 2: Target Redesign with Baseline Reset |
| :--- | :--- | :--- |
| **Flyway Checksum Integrity** | **100% Preserved**. Existing `V1` checksum in `flyway_schema_history` remains untouched. | **Broken**. Modifying `V1` invalidates existing checksums across all developer and CI databases. |
| **Developer & Test Database Impact** | **Zero Friction**. Running `mvn test` automatically applies `V2` via Flyway. No manual `dropdb` / `createdb` required. | **High Friction**. Requires manual or scripted database resets for every developer and test environment. |
| **Existing Data Preservation** | **Preserved**. Seamlessly migrates existing user, project, and execution rows. | **Destructive**. Requires dropping all existing records or running non-standard repair scripts. |
| **Fresh Install Behavior** | Flyway applies `V1` then `V2` sequentially, arriving at the identical target schema. | Flyway applies updated `V1` directly. |
| **Rollback & Reproducibility** | Standard, enterprise-accepted evolutionary database migration pattern. | Non-standard baseline churn for a project with established stage gates. |
| **Recommendation** | **RECOMMENDED & SELECTED**. Safe, fully automated, and enterprise-standard. | **Rejected**. Unnecessarily disruptive to local and CI test environments. |

### 10.2 Strengthened DDL Blueprint: `V2__service_accounts_and_api_tokens.sql` (Corrections F3, F4)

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
                WHEN u.status <> 'ACTIVE' THEN 'INACTIVE_DESIGNATED_OWNER'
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

### 10.3 Failure, Rollback & Migration Acceptance Matrix (Corrections F3, F4)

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
  │ 9. Regression Suite: Existing Session Auth & 579 Backend Tests  │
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
3. **Session Coexistence**:
   - Zero regression across interactive session cookies (`JSESSIONID`, `XSRF-TOKEN`).
   - All 579 existing backend tests and 151 frontend Vitest tests pass cleanly.
4. **Database Integrity & Ownership Invariant (F01 & Corrections F1-A, F1-B, F1-C)**:
   - Attempting to insert a second `role = 'OWNER'` membership row fails with PostgreSQL unique constraint violation (`uq_project_single_owner`).
   - Attempting to set `projects.owner_id` to a non-member user fails deferrable foreign key check at commit time (`fk_projects_owner_membership`).
   - Attempting to demote or delete an owner membership without updating `projects.owner_id` triggers `trg_verify_membership_owner_integrity` commit abort.
   - Attempting to set `projects.owner_id` to an inactive user (`SUSPENDED` or `DEACTIVATED`) triggers `trg_verify_project_owner_integrity` abort.
   - Attempting to transition a project owner's status to `SUSPENDED` or `DEACTIVATED` in `users` triggers `trg_verify_user_owner_status_integrity` abort.
5. **Audit Atomicity (F02)**:
   - Injected failure during audit save results in complete transaction rollback of all business mutations.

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
1. **Clean Baseline Application**: Empty database applies `V1` then `V2`; schema passes all metadata and trigger checks.
2. **Existing Data Preservation**: Database populated with V1 users and projects applies `V2`; all records preserved.
3. **Preflight Abort on Inactive Owner**: Preflight DO block aborts migration and rolls back transaction if any project is owned by a suspended user.
4. **Preflight Abort on Owner Mismatch**: Preflight DO block aborts migration if `projects.owner_id` does not match the `OWNER` membership row.
5. **Clean Rollback on Injected DDL Error**: Injected syntax error in V2 causes PostgreSQL transactional rollback leaving schema at clean V1 without partial tables.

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
