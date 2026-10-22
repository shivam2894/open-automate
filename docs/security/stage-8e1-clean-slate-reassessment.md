# OpenAutomate Stage 8E1 — Clean-Slate Reassessment & Target Security Architecture

**Author**: Antigravity (Clean-Room Architecture & Security Engineering)  
**Date**: October 2026  
**Status**: Authoritative Reassessment (Pre-implementation blueprint based on Clean-Slate Authorization)  
**Target Milestone**: Stage 8E (Enterprise Authentication, Authorization & RBAC)  
**Target Deliverable File**: `docs/security/stage-8e1-clean-slate-reassessment.md`  
**Supercedes**: Legacy backward-compatibility assumptions in `docs/stage-8e-auth-rbac-assessment.md`

---

## 1. Executive Summary & What Changed Under Clean-Slate Authorization

On October 22, 2026, the project owner provided authoritative authorization to discard legacy development data and eliminate backward compatibility as a design constraint for Stage 8E. Specifically:
- Existing OpenAutomate projects may be discarded.
- Existing development database records may be deleted.
- Existing development-only data and settings may be reset.
- The database schema and Flyway migrations may be redesigned for a clean implementation.
- Tests, APIs, and service contracts may be updated to require authentication.
- The application may require a fresh database and fresh project setup.

### 1.1 Contrast: Original Stage 8E1 vs. Clean-Slate Stage 8E1

| Architectural Dimension | Original Stage 8E1 (Legacy Compatibility Constraint) | Clean-Slate Stage 8E1 (Long-Term Clean Architecture) |
| :--- | :--- | :--- |
| **Project Ownership** | Complex "Controlled Administrative Adoption" required to handle existing unowned projects. `projects.created_by` remained nullable; unassigned projects required dedicated discovery and assignment APIs. | **Mandatory, non-nullable ownership**. Every project must have an authoritative `owner_id UUID NOT NULL REFERENCES users(id)` and a corresponding `OWNER` row in `project_memberships` from the instant of creation. |
| **Database Schema Strategy** | Incremental migration (`V4__...`) layered on top of older schemas (`V1`–`V3`), leaving dead columns (e.g. unauthenticated `created_by VARCHAR(64)`), nullable foreign keys, and fragmented indexes. | **Consolidated clean baseline schema (`V1__baseline_openautomate_schema.sql`)**. Establishes cohesive relational constraints, strict foreign keys, security auditing, and indexing from Day 1. |
| **Orphaned / Unassigned Projects** | Supported as a first-class state with special administrative workflows and APIs to prevent data loss. | **Eliminated as an architectural concept**. In the long-term system, an unowned project cannot exist at the database level. No orphan management APIs or backfill logic required. |
| **API Authorization Policy** | Addressed backward compatibility by contemplating gradual transition periods or dual-mode endpoints. | **Strict deny-by-default from inception**. All business APIs require authentication and appropriate project permissions. No unauthenticated business access is permitted. |
| **Test Suite Strategy** | Aimed to preserve 242+ unauthenticated tests using pass-through security configurations. | **Complete test suite security refactoring**. Tests are equipped with reusable authentication fixtures (`@WithMockProjectUser`), verifying both authorized workflows and unauthorized rejections (401/403/429). |
| **Administrator Credentials** | Considered seeding fixed default dev credentials (`admin@openautomate.local` / `Admin12345678!`). | **Zero hardcoded credentials**. First administrator bootstrap strictly uses environment variables or auto-generated one-time credentials, even in local development. |

---

## 2. Verified Current Architecture & Source Evidence

The local environment was directly inspected to establish verified baseline facts:

1. **Active PostgreSQL Database**: Connected to `jdbc:postgresql://localhost:5432/openautomate` (user: `postgres`).
   - Verified via `psql`: Active database contains 9 tables (`projects`, `executions`, `step_execution_results`, `step_locator_attempts`, `suite_executions`, `suite_test_case_executions`, `execution_artifacts`, `project_git_credentials`, `flyway_schema_history`).
   - Verified row count: `projects` table currently contains **0 rows**.
   - Verified Flyway history: Contains 3 applied migrations (`V1__init_schema.sql`, `V2__add_suite_git_commit_sha.sql`, `V3__add_project_git_credentials.sql`).
2. **Disk Workspaces**: Located at `~/openautomate-workspace`. Contains legacy directories from prior manual tests, none of which are registered in the current database.
3. **Application Stack**:
   - Backend: Spring Boot 3.3.5, Java 17, Maven build (`pom.xml` currently lacks `spring-boot-starter-security`).
   - Frontend: React 18, Vite 5, TypeScript. `client.ts` uses raw `fetch` without session credentials or CSRF token handling.
   - Automation: Playwright for Java 1.48.0, JGit 6.9.0.
4. **Agent Rules**: Antigravity IDE natively loads `AGENTS.md` from the workspace root as a persistent rule `<RULE[/Users/shivam/Desktop/open-automate/AGENTS.md]>`.

---

## 3. Clean-Slate Database & Flyway Schema Strategy

### 3.1 Schema Consolidation Decision
Because OpenAutomate is pre-production and legacy development data can be reset, maintaining fragmented migrations (`V1` creating loose columns, `V2` patching suite commit SHA, `V3` adding git credentials, `V4` adding auth) is technically inferior.

We evaluate two migration approaches:

- **Approach 1: Consolidated Clean Baseline (`V1__baseline_openautomate_schema.sql`) [RECOMMENDED]**
  - Replaces `V1`, `V2`, and `V3` with a single, normalized, production-grade schema.
  - Foreign keys between `users`, `projects`, `project_memberships`, `executions`, and `security_audit_events` are strictly enforced from table creation.
  - Requires a one-time clean development database reset (`DROP SCHEMA public CASCADE; CREATE SCHEMA public;`).
- **Approach 2: Sequential Evolution (`V4__add_clean_auth_and_rbac.sql`)**
  - Keeps `V1`–`V3` intact and applies `V4`, dropping or altering older unauthenticated columns (`projects.created_by`) and adding new auth tables.
  - Avoids database reset if other developers share the exact same Postgres instance without reset permissions.

**Recommendation**: **Approach 1 (Consolidated Clean Baseline)** is the cleanest engineering solution for the long-term product. The explicit, reproducible development reset procedure below guarantees zero side-effects.

### 3.2 Explicit Development Database Reset Procedure

When Stage 8E2/8E3 execution begins, the development database will be reset using this documented procedure:

```bash
# 1. Terminate any active backend connections
PGPASSWORD=postgres psql -U postgres -h localhost -d openautomate -c "
SELECT pg_terminate_backend(pid) 
FROM pg_stat_activity 
WHERE datname = 'openautomate' AND pid <> pg_backend_pid();"

# 2. Drop and recreate the public schema (resets all tables and flyway history)
PGPASSWORD=postgres psql -U postgres -h localhost -d openautomate -c "
DROP SCHEMA public CASCADE;
CREATE SCHEMA public;
GRANT ALL ON SCHEMA public TO postgres;"

# 3. Verify clean state (should return 0 rows)
PGPASSWORD=postgres psql -U postgres -h localhost -d openautomate -c "\dt"
```

### 3.3 Target Consolidated Schema Specification

```sql
-- ============================================================================
-- OpenAutomate Stage 8E: Consolidated Enterprise Baseline Schema
-- File: V1__baseline_openautomate_schema.sql
-- ============================================================================

-- 1. Users Table
CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(128) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE', -- ACTIVE, SUSPENDED, DEACTIVATED
    failed_login_attempts INT NOT NULL DEFAULT 0,
    locked_until TIMESTAMP WITH TIME ZONE NULL,
    must_change_password BOOLEAN NOT NULL DEFAULT FALSE,
    last_login_at TIMESTAMP WITH TIME ZONE NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX idx_users_email_lower ON users (LOWER(email));
CREATE INDEX idx_users_status ON users (status);

-- 2. Platform Roles Table
CREATE TABLE user_platform_roles (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL, -- ROLE_ADMIN, ROLE_USER
    assigned_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, role)
);

CREATE INDEX idx_user_platform_roles_user ON user_platform_roles (user_id);

-- 3. Projects Table (Mandatory Owner Reference)
CREATE TABLE projects (
    id VARCHAR(64) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    project_type VARCHAR(32) NOT NULL,
    filesystem_path VARCHAR(1024) NOT NULL,
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX idx_projects_name ON projects (name);
CREATE UNIQUE INDEX idx_projects_path ON projects (filesystem_path);
CREATE INDEX idx_projects_owner ON projects (owner_id);

-- 4. Project Memberships Table (Multi-tenant Project Access)
CREATE TABLE project_memberships (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL, -- OWNER, MAINTAINER, VIEWER
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_project_user_membership UNIQUE (project_id, user_id)
);

CREATE INDEX idx_project_memberships_project ON project_memberships (project_id);
CREATE INDEX idx_project_memberships_user ON project_memberships (user_id);

-- 5. Project Git Credentials Table (Encrypted at Rest)
CREATE TABLE project_git_credentials (
    project_id VARCHAR(64) PRIMARY KEY REFERENCES projects(id) ON DELETE CASCADE,
    auth_type VARCHAR(32) NOT NULL,
    username VARCHAR(255),
    encrypted_secret TEXT NOT NULL,
    secret_iv VARCHAR(64) NOT NULL,
    secret_salt VARCHAR(64) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

-- 6. Executions Table (Linked to Project & User)
CREATE TABLE executions (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    test_case_id VARCHAR(64) NOT NULL,
    test_case_name VARCHAR(255) NOT NULL,
    git_commit_sha VARCHAR(64),
    status VARCHAR(32) NOT NULL,
    start_time TIMESTAMP WITH TIME ZONE NOT NULL,
    end_time TIMESTAMP WITH TIME ZONE,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    total_steps INT NOT NULL DEFAULT 0,
    failed_step_index INT,
    error_message TEXT,
    failure_category VARCHAR(64),
    failure_target_object_id VARCHAR(64),
    failure_target_object_name VARCHAR(255),
    screenshot_on_failure BOOLEAN,
    screenshot_before_step BOOLEAN,
    screenshot_after_step BOOLEAN,
    full_page_screenshot BOOLEAN,
    trace_mode VARCHAR(32),
    json_report_path VARCHAR(255),
    html_report_path VARCHAR(255),
    triggered_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL
);

CREATE INDEX idx_executions_project_time ON executions (project_id, start_time DESC);
CREATE INDEX idx_executions_test_case ON executions (project_id, test_case_id, start_time DESC);

-- 7. Step Execution Results Table
CREATE TABLE step_execution_results (
    id VARCHAR(64) PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    step_id VARCHAR(64),
    step_index INT NOT NULL,
    step_name VARCHAR(255) NOT NULL,
    action VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    resolved_object_id VARCHAR(64),
    resolved_object_name VARCHAR(255),
    matched_locator_strategy VARCHAR(32),
    matched_locator_value TEXT,
    execution_time_ms BIGINT NOT NULL DEFAULT 0,
    retry_count INT NOT NULL DEFAULT 0,
    error_message TEXT,
    failure_category VARCHAR(64),
    screenshot_path VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_step_results_execution ON step_execution_results (execution_id, step_index ASC);

-- 8. Step Locator Attempts Table
CREATE TABLE step_locator_attempts (
    id VARCHAR(64) PRIMARY KEY,
    step_result_id VARCHAR(64) NOT NULL REFERENCES step_execution_results(id) ON DELETE CASCADE,
    strategy VARCHAR(32) NOT NULL,
    locator_value TEXT NOT NULL,
    attempt_order INT NOT NULL,
    status VARCHAR(32) NOT NULL,
    elapsed_time_ms BIGINT NOT NULL DEFAULT 0,
    error_message TEXT
);

CREATE INDEX idx_locator_attempts_step ON step_locator_attempts (step_result_id, attempt_order ASC);

-- 9. Suite Executions Table
CREATE TABLE suite_executions (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    suite_id VARCHAR(64) NOT NULL,
    suite_name VARCHAR(255) NOT NULL,
    status VARCHAR(32) NOT NULL,
    execution_mode VARCHAR(32) NOT NULL,
    git_commit_sha VARCHAR(64),
    total_test_cases INT NOT NULL DEFAULT 0,
    passed_test_cases INT NOT NULL DEFAULT 0,
    failed_test_cases INT NOT NULL DEFAULT 0,
    error_test_cases INT NOT NULL DEFAULT 0,
    start_time TIMESTAMP WITH TIME ZONE NOT NULL,
    end_time TIMESTAMP WITH TIME ZONE,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    error_message TEXT,
    json_report_path VARCHAR(255),
    html_report_path VARCHAR(255),
    triggered_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL
);

CREATE INDEX idx_suite_executions_project_time ON suite_executions (project_id, start_time DESC);

-- 10. Suite Test Case Executions Table
CREATE TABLE suite_test_case_executions (
    id VARCHAR(64) PRIMARY KEY,
    suite_execution_id VARCHAR(64) NOT NULL REFERENCES suite_executions(id) ON DELETE CASCADE,
    execution_id VARCHAR(64) REFERENCES executions(id) ON DELETE SET NULL,
    test_case_id VARCHAR(64) NOT NULL,
    test_case_name VARCHAR(255) NOT NULL,
    sequence_order INT NOT NULL,
    status VARCHAR(32) NOT NULL,
    start_time TIMESTAMP WITH TIME ZONE NOT NULL,
    end_time TIMESTAMP WITH TIME ZONE,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    error_message TEXT
);

CREATE INDEX idx_suite_tc_exec_suite ON suite_test_case_executions (suite_execution_id, sequence_order ASC);

-- 11. Execution Artifacts Metadata Table
CREATE TABLE execution_artifacts (
    id VARCHAR(64) PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    artifact_type VARCHAR(32) NOT NULL,
    filename VARCHAR(255) NOT NULL,
    storage_key VARCHAR(512) NOT NULL,
    content_type VARCHAR(128) NOT NULL,
    file_size_bytes BIGINT NOT NULL DEFAULT 0,
    sha256_hash VARCHAR(64) NOT NULL,
    step_index INT,
    screenshot_phase VARCHAR(32),
    trace_capture_status VARCHAR(32),
    captured_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_artifacts_execution ON execution_artifacts (execution_id);
CREATE INDEX idx_artifacts_storage_key ON execution_artifacts (storage_key);

-- 12. Security Audit Events Table
CREATE TABLE security_audit_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_type VARCHAR(64) NOT NULL,
    user_id UUID NULL REFERENCES users(id) ON DELETE SET NULL,
    user_email VARCHAR(255) NULL,
    ip_address VARCHAR(45) NULL,
    user_agent VARCHAR(255) NULL,
    project_id VARCHAR(64) NULL,
    details JSONB NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_security_audit_created ON security_audit_events (created_at DESC);
CREATE INDEX idx_security_audit_event_type ON security_audit_events (event_type);
CREATE INDEX idx_security_audit_project ON security_audit_events (project_id);
```

---

## 4. Reassessed Authentication & Authorization Architecture

### 4.1 Authentication Mechanism: Stateful Server Sessions with Secure Cookies
The original recommendation of **Stateful Server-Side Sessions (`JSESSIONID`) with HttpOnly Cookies** is confirmed as the target architecture.

#### Key Architectural Requirements:
1. **Public Registration**: Strictly **disabled by default**. OpenAutomate does not expose public registration endpoints.
2. **First-Administrator Bootstrap (Zero Hardcoded Secrets)**:
   - Evaluated on startup if `users` table is empty.
   - Credentials sourced exclusively from environment variables:
     - `OPENAUTOMATE_INITIAL_ADMIN_EMAIL` (default: `admin@openautomate.local`)
     - `OPENAUTOMATE_INITIAL_ADMIN_PASSWORD` (no default)
   - **Crucial Rule**: If `OPENAUTOMATE_INITIAL_ADMIN_PASSWORD` is unset or empty:
     - A secure, cryptographically random 16-character password is generated at runtime via `SecureRandom`.
     - The account is created with `must_change_password = true`.
     - The credentials are printed **once** to console stdout at `WARN` level.
     - **No hardcoded default passwords exist in code, configuration, or properties files.**
3. **Password Security**:
   - BCrypt with cost factor 12 (or Argon2id via `Argon2PasswordEncoder`).
   - Compliant with NIST SP 800-63B: minimum 12 characters, max 128 characters, all printable characters allowed.
4. **Session Lifecycle & Invalidation**:
   - `POST /api/v1/auth/logout` invalidates the server `HttpSession`, clears `SecurityContext`, and clears client cookies.
   - Session fixation defense via `changeSessionId()` upon successful login.
   - Idle timeout: 30 minutes; Maximum session duration: 12 hours.
   - Disabling or suspending a user account in `users` instantly blocks subsequent requests via user details validation.
5. **Cookie Security**:
   - `HttpOnly = true`: immune to JavaScript access.
   - `SameSite = Lax`: defends against CSRF on top-level navigation while supporting web clients.
   - `Secure = true` in production (dynamically relaxed only when `server.ssl.enabled=false` on local development profile).
6. **CSRF Protection**:
   - Spring Security `CookieCsrfTokenRepository.withHttpOnlyFalse()` providing the token in cookie `XSRF-TOKEN`.
   - Mutating requests (`POST`, `PUT`, `DELETE`, `PATCH`) must supply header `X-XSRF-TOKEN`.
7. **CORS Allowlist**:
   - Controlled via `openautomate.cors.allowed-origins` (defaulting to `http://localhost:5173` for Vite dev proxy).
   - Removed wildcard `@CrossOrigin(origins = "*")` from `WebRecorderController`.
8. **Brute-Force & Enumeration Mitigation**:
   - In-memory rate limiting: 5 failed attempts per IP + email within 15 minutes triggers a temporary 15-minute lock.
   - Constant-time password hashing dummy check when the email does not exist, eliminating timing-based username enumeration.
   - Uniform error response: `"Invalid email or password"`.
9. **Tamper-Evident Security Auditing**:
   - Logs security-relevant actions to `security_audit_events`: `LOGIN_SUCCESS`, `LOGIN_FAILED`, `LOGOUT`, `PASSWORD_CHANGED`, `PROJECT_CREATED`, `PROJECT_DELETED`, `MEMBER_ADDED`, `MEMBER_REMOVED`, `ROLE_CHANGED`, `CREDENTIALS_MUTATED`.
   - **Privacy Guarantee**: Passwords, hashes, raw tokens, and session IDs are strictly filtered and never recorded.

---

## 5. Platform & Project Role Model (Mandatory Ownership)

Under clean-slate rules, every project has mandatory ownership. There are no orphan projects and no anonymous creations.

```
                    PLATFORM LEVEL
     ┌────────────────────────────────────────┐
     │ ROLE_ADMIN                             │  (User management, platform audit)
     │ ROLE_USER                              │  (Standard user, creates projects)
     └───────────────────┬────────────────────┘
                         │
        Creates Project (Becomes OWNER)
                         │
                         ▼
                    PROJECT LEVEL
     ┌────────────────────────────────────────┐
     │ OWNER       Full lifecycle & settings  │
     │ MAINTAINER  Tests, suites, git, spy    │
     │ VIEWER      Read-only definitions/logs │
     └────────────────────────────────────────┘
```

### 5.1 Project Creation & Ownership Guarantee
- When an authenticated user calls `POST /api/v1/projects`, `POST /api/v1/projects/import/git`, `POST /api/v1/projects/register-existing`, or `POST /api/v1/projects/import/zip`:
  1. The authenticated user's ID is retrieved from `SecurityContext`.
  2. The project is created with `owner_id = principal.id`.
  3. A `project_memberships` record is created in the same database transaction linking `(project_id, principal.id, 'OWNER')`.
  4. If either fails, the transaction rolls back completely.

### 5.2 Granular Permissions Matrix

| Permission Token | OWNER | MAINTAINER | VIEWER | ROLE_ADMIN (Platform) |
| :--- | :---: | :---: | :---: | :---: |
| `PROJECT_VIEW` | Yes | Yes | Yes | If member |
| `PROJECT_EDIT` | Yes | Yes | No | If member |
| `PROJECT_DELETE` | Yes | No | No | Optional platform override |
| `PROJECT_MEMBERS_MANAGE` | Yes | No | No | Yes (Admin API) |
| `PROJECT_CREDENTIALS_MANAGE` | Yes | No | No | If member (Owner) |
| `OBJECT_VIEW` | Yes | Yes | Yes | If member |
| `OBJECT_EDIT` | Yes | Yes | No | If member |
| `TESTCASE_VIEW` | Yes | Yes | Yes | If member |
| `TESTCASE_EDIT` | Yes | Yes | No | If member |
| `SUITE_VIEW` | Yes | Yes | Yes | If member |
| `SUITE_EDIT` | Yes | Yes | No | If member |
| `SUITE_EXECUTE` | Yes | Yes | No | If member |
| `EXECUTION_VIEW` | Yes | Yes | Yes | If member |
| `EXECUTION_RUN` | Yes | Yes | No | If member |
| `ARTIFACT_VIEW` | Yes | Yes | Yes | If member |
| `ARTIFACT_DOWNLOAD` | Yes | Yes | Yes | If member |
| `GIT_READ` | Yes | Yes | Yes | If member |
| `GIT_WRITE` | Yes | Yes | No | If member |
| `GIT_SYNC` (fetch/pull/push) | Yes | Yes | No | If member |
| `SPY_LAUNCH` | Yes | Yes | No | If member |
| `RECORDER_LAUNCH` | Yes | Yes | No | If member |

---

## 6. Endpoint Authorization Strategy (Deny-by-Default)

All existing endpoints across all 9 controllers are brought under strict authorization.

### 6.1 Enforcement Mechanism
- Spring Security Method Security enabled via `@EnableMethodSecurity`.
- Declarative project authorization via a custom evaluator bean:
  ```java
  @PreAuthorize("@projectSecurity.hasPermission(#projectId, 'TESTCASE_EDIT')")
  ```
- Deny-by-default in `SecurityFilterChain`:
  ```java
  http.authorizeHttpRequests(auth -> auth
      .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
      .requestMatchers("/api/v1/auth/csrf").permitAll()
      .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
      .requestMatchers("/api/v1/**").authenticated()
      .anyRequest().denyAll()
  );
  ```

### 6.2 Authoritative Resource Isolation (IDOR Defense)
- When a path references both `projectId` and a sub-resource (e.g. `executionId`, `sessionId`, `testCaseId`):
  1. Verify caller has appropriate permission on `projectId`.
  2. Verify in PostgreSQL that `executionId` authoritatively belongs to `projectId`.
  3. If mismatched, return `404 Not Found` (or `403 Forbidden`), preventing cross-tenant probe attacks.

---

## 7. Frontend Integration Strategy (React 18 / Vite 5)

### 7.1 State Management & Routing
- Create `AuthContext.tsx` providing `user`, `isAuthenticated`, `isLoading`, `login()`, and `logout()`.
- Wrap routes in `App.tsx`:
  - Public routes: `/login`.
  - Protected routes: `/`, `/workspace/:id`, `/admin/*`.
  - Unauthenticated visitors are redirected to `/login?redirect=...`.
- Add `<PermissionGate permission="GIT_WRITE" projectId={projectId}>` to disable mutation controls for `VIEWER` users.

### 7.2 API Client (`client.ts`) Hardening
- Configure `fetch` options:
  - Add `credentials: 'same-origin'` (or `'include'` during dev proxying).
  - Extract `XSRF-TOKEN` from `document.cookie` and attach as `X-XSRF-TOKEN` header on non-GET requests.
  - Global error handling:
    - HTTP 401 triggers `authContext.logout()` and redirects to `/login`.
    - HTTP 403 displays a non-intrusive toast: `"Access Denied: Insufficient permissions for this action"`.

---

## 8. Test Migration Strategy & Authenticated Test Fixtures

### 8.1 Redesign of Test Fixtures
Existing backend tests (242+ tests) currently execute unauthenticated. Rather than using artificial bypasses, tests will be updated with standard Spring Security test fixtures:
- Provide `@WithMockProjectUser(email = "user@test.com", role = "MAINTAINER", projectId = "proj-1")` test annotation.
- Provide `SecurityTestUtils` to easily configure mock authenticated contexts for MockMvc tests.
- Provide `TestAuthenticationContext` for service-layer tests.

### 8.2 Security-Negative Test Matrix
Every controller will be covered by tests asserting:
1. `401 Unauthorized` when calling without a session.
2. `403 Forbidden` when calling as a user with no membership in `projectId`.
3. `403 Forbidden` when calling as a `VIEWER` on mutation endpoints (`POST`, `PUT`, `DELETE`).
4. `403 Forbidden` when submitting a mutating request without `X-XSRF-TOKEN`.
5. `429 Too Many Requests` when triggering brute-force login attempts.

---

## 9. Preservation of Core Functionality & Safeguards

The clean-slate security implementation strictly preserves all hardened safeguards from prior stages:
1. **JGit Safety**: Authorization checks evaluate **before** acquiring `ProjectConcurrencyLockService` locks. Rejection occurs without touching JGit, preventing lock contention or partial repository modifications. Dirty working tree guards and divergence checks remain untouched.
2. **Persistent Artifact Storage**: `LocalFilesystemArtifactStorageService` path traversal sanitization (`SAFE_FILENAME_PATTERN`), symlink defense, and streaming SHA-256 integrity calculation remain active.
3. **SSRF Protection**: `NetworkSafetyValidator` in Web Spy, Web Recorder, and Execution engines continues to enforce network isolation on navigation targets.

---

## 10. Updated Stage 8E Implementation Breakdown (8E2 through 8E9)

The implementation sequence is structured into 8 discrete, independently verifiable sub-stages:

```
[8E1: Clean-Slate Reassessment] ──▶ COMPLETED
       │
       ▼
[8E2: Security Foundations, AGENTS.md Rules & Database Reset Preparation]
       │
       ▼
[8E3: Consolidated Database Schema (V1), Reset Execution & User Provisioning]
       │
       ▼
[8E4: Authentication Engine, Server Sessions, Login/Logout & UI]
       │
       ▼
[8E5: RBAC Engine, Project Memberships & Evaluator Layer]
       │
       ▼
[8E6: Protect Project Management, Test Authoring & Object Repository APIs]
       │
       ▼
[8E7: Protect Execution Engine, Artifact Storage & Web Spy / Web Recorder]
       │
       ▼
[8E8: Protect Git Collaboration, Credentials & Destructive Operations]
       │
       ▼
[8E9: Security Regression Suite, Penetration Testing & Acceptance Review]
```

### Detailed Sub-Stage Specifications

#### Stage 8E2: Security Foundations, AGENTS.md Rules & Database Reset Preparation
- **Scope**: Update `AGENTS.md` with permanent security rules. Add `spring-boot-starter-security` and `spring-security-test` to `pom.xml`. Create initial security configuration (CORS, CSRF, security filter chain with permit-all for baseline wiring). Implement `BaseSecurityTest` utilities.
- **Dependencies**: Stage 8E1 approval.
- **Target Files**: `AGENTS.md`, `backend/pom.xml`, `SecurityConfig.java`, `CorsConfig.java`, `BaseSecurityTest.java`.
- **Acceptance Criteria**: `mvn test` passes completely with Spring Security initialized.
- **Excluded**: Restricting endpoints, database schema reset.

#### Stage 8E3: Consolidated Database Schema (V1), Reset Execution & User Provisioning
- **Scope**: Execute verified development database reset (`DROP SCHEMA public CASCADE; CREATE SCHEMA public;`). Deploy consolidated `V1__baseline_openautomate_schema.sql`. Implement User, Platform Role, and Project Membership entities/repositories. Implement secure first-admin bootstrap (zero hardcoded secrets).
- **Dependencies**: Stage 8E2.
- **Target Files**: `V1__baseline_openautomate_schema.sql`, `UserEntity.java`, `UserPlatformRoleEntity.java`, `ProjectMembershipEntity.java`, `SecurityAuditEventEntity.java`, `AdminBootstrapService.java`, `UserRepository.java`.
- **Acceptance Criteria**: Database resets cleanly, consolidated schema validates under `ddl-auto=validate`, first admin initializes securely without hardcoded credentials.
- **Excluded**: Session controllers, UI screens.

#### Stage 8E4: Authentication Engine, Server Sessions, Login/Logout & Frontend UI
- **Scope**: Implement `AuthController` (`/login`, `/logout`, `/me`, `/csrf`). Implement brute-force login rate limiter. Configure session fixation and cookie settings. Implement React `AuthContext.tsx`, `LoginPage.tsx`, and `client.ts` session/CSRF handling.
- **Dependencies**: Stage 8E3.
- **Target Files**: `AuthController.java`, `LoginRateLimiterService.java`, `AuthContext.tsx`, `LoginPage.tsx`, `client.ts`, `App.tsx`.
- **Acceptance Criteria**: User can log in with secure cookie, session survives page reload, logout invalidates session on server, brute force locks account, CSRF tokens validated.
- **Excluded**: Project-level RBAC enforcement.

#### Stage 8E5: RBAC Engine, Project Memberships & Evaluator Layer
- **Scope**: Implement `ProjectSecurityService` with `@PreAuthorize` evaluator. Implement project membership management APIs (`GET/POST/DELETE /api/v1/projects/{id}/members`). Update project creation to irrevocably bind creator as `OWNER`.
- **Dependencies**: Stage 8E4.
- **Target Files**: `ProjectSecurityService.java`, `ProjectMemberController.java`, `ProjectMemberService.java`, `DefaultProjectLifecycleService.java`.
- **Acceptance Criteria**: Creating a project assigns `OWNER` to creator in database. Membership APIs allow `OWNER` to add maintainers/viewers. Evaluator correctly resolves permissions.
- **Excluded**: Securing definition/execution endpoints.

#### Stage 8E6: Protect Project Management, Test Authoring & Object Repository APIs
- **Scope**: Apply security annotations to `ProjectController`, `ObjectRepositoryController`, `TestCaseController`, and `TestSuiteController`. Refactor existing controller tests with authenticated fixtures (`@WithMockProjectUser`). Update frontend workspace navigation for viewers.
- **Dependencies**: Stage 8E5.
- **Target Files**: `ProjectController.java`, `ObjectRepositoryController.java`, `TestCaseController.java`, `TestSuiteController.java`, associated test files.
- **Acceptance Criteria**: Viewers cannot create, edit, or delete test objects, test cases, or suites. Non-members receive 403. Authenticated test suite passes.
- **Excluded**: Execution and Git endpoints.

#### Stage 8E7: Protect Execution Engine, Artifact Storage & Web Spy / Web Recorder
- **Scope**: Apply security annotations to `ExecutionController`, `WebSpyController`, and `WebRecorderController`. Remove wildcard CORS from recorder event endpoint. Enforce two-tier IDOR validation on artifact downloads. Refactor execution and spy tests.
- **Dependencies**: Stage 8E6.
- **Target Files**: `ExecutionController.java`, `WebSpyController.java`, `WebRecorderController.java`, associated test files.
- **Acceptance Criteria**: Only maintainers/owners can launch executions, spy, or recorder sessions. Artifact downloads are authenticated and strictly isolated to enclosing project.
- **Excluded**: Git collaboration endpoints.

#### Stage 8E8: Protect Git Collaboration, Credentials & Destructive Operations
- **Scope**: Apply security annotations to `ProjectGitController`. Ensure authorization checks execute **before** acquiring `ProjectConcurrencyLockService` locks. Protect Git credentials (restricted to `OWNER`). Protect project disk deletion (restricted to `OWNER`).
- **Dependencies**: Stage 8E7.
- **Target Files**: `ProjectGitController.java`, `ProjectController.java`, `ProjectGitCredentialsService.java`, associated test files.
- **Acceptance Criteria**: Git mutations and credential management strictly enforce permissions. Unauthorized requests fail fast before acquiring repository locks.
- **Excluded**: Final acceptance review.

#### Stage 8E9: Security Regression Suite, Penetration Testing & Acceptance Review
- **Scope**: Execute full security regression test suite (unauthenticated attacks, IDOR sweeps, CSRF verification, brute force, permission bypass). Update `README.md`, `docs/architecture.md`, and API documentation. Final Stage 8E acceptance review.
- **Dependencies**: Stage 8E8.
- **Target Files**: `docs/architecture.md`, `README.md`, security test suite files.
- **Acceptance Criteria**: Zero security regressions, all quality gates pass, documentation completely aligned.

---

## 11. Permanent Agent Instruction Rules (To be Added to `AGENTS.md` in Stage 8E2)

```markdown
---

## 7. Enterprise Authentication, RBAC & Security Safeguards (Stage 8E+)

All future development on OpenAutomate MUST comply with these mandatory security rules:

1. **Authentication by Default**: Every REST endpoint must require authentication unless explicitly designated and justified as public (e.g. `/api/v1/auth/login`, `/api/v1/auth/csrf`).
2. **Centralized RBAC & Project Isolation**: All project-scoped operations must enforce permissions through `ProjectSecurityService.hasPermission(projectId, permission)`. Raw database or filesystem operations bypassing tenant/project checks are strictly prohibited.
3. **Mandatory Project Ownership**: Every project must have an authoritative `owner_id UUID NOT NULL REFERENCES users(id)` and a corresponding `OWNER` membership. Orphaned or unowned projects must never be created.
4. **Enterprise Security Standards**: Follow OWASP ASVS Level 2, OWASP Top 10, and NIST SP 800-63B guidelines. Passwords must be hashed with BCrypt (cost >= 12) or Argon2id. Never serialize passwords, secrets, or tokens in API responses or logs.
5. **Preserve JGit Safety & Locking**: Authorization checks must evaluate before acquiring `ProjectConcurrencyLockService` locks. Never bypass dirty-working-tree guards, remote divergence checks, or commit verification.
6. **Preserve Persistent Storage & Integrity**: Maintain fail-fast validation for `OPENAUTOMATE_ARTIFACTS_DIR`, strict path traversal regex (`SAFE_FILENAME_PATTERN`), and streaming SHA-256 integrity verification.
7. **Separation of Project Definitions & Artifacts**: Shareable YAML definitions (tests, suites, objects) remain in Git-backed project workspaces; runtime execution artifacts (traces, videos, reports) remain in centralized persistent storage.
8. **No Dual Writes or Unmanaged Schemas**: Schema changes must strictly follow Flyway sequential versioning. Never introduce dual-write systems or silent read fallbacks.
9. **Security-Negative & Regression Testing**: Every new controller endpoint or service mutation must be accompanied by automated security tests verifying:
   - 401 when unauthenticated.
   - 403 when authenticated as a non-member (IDOR prevention).
   - 403 when authenticated as `VIEWER` attempting mutation.
   - 200/201 when authenticated as authorized `MAINTAINER` or `OWNER`.
10. **Zero Hardcoded Credentials**: Never hardcode administrator or test credentials in production code, configuration files, or properties. First-admin provisioning must use environment variables or runtime-generated one-time credentials displayed once through an access-controlled mechanism.
11. **Strict CORS & CSRF**: Never use wildcard `@CrossOrigin(origins = "*")` on authenticated endpoints. Maintain CSRF token validation on all mutating endpoints. Distinguish the JavaScript-readable `XSRF-TOKEN` cookie from the HttpOnly session cookie.
12. **Authorization Invariants & Safe Overrides**: Platform administrators do NOT silently bypass project tenancy; administrative overrides must be explicit policies. Demoting or removing the last project owner is strictly prohibited unless an atomic replacement is assigned. Child resources (executions, artifacts, recorder sessions) must always be validated against their enclosing project before modification or return.
13. **Evidence Before Completion**: Verify security assertions with actual `mvn test` execution and explicit test logs before claiming task completion.
```

---

## 12. Authoritative Design Corrections Addendum (Pre-Stage 8E2)

The following corrections are formally incorporated into the Stage 8E architecture and implementation plan:

### 12.1 Database Reset Safety & Target Verification
1. **Never Assume Connection Parameters**: Do not assume the database username is `postgres` or password is `postgres`. The reset procedure must inspect the effective Spring DataSource configuration (`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`) and verify that the target host, port, database, and schema belong strictly and exclusively to OpenAutomate development.
2. **Explicit User Presentation**: In Stage 8E3, before executing `DROP SCHEMA public CASCADE`, the agent must output the exact target host, port, database name, and row counts of all affected tables, pausing for confirmation if any target detail is ambiguous or if foreign databases/tables could be impacted.
3. **Preservation of Non-Database Assets**: The reset is strictly restricted to PostgreSQL operational data. Project files in `~/openautomate-workspace`, the repository source tree, Git commit history, and artifact directories must remain untouched.
4. **Pre-Migration Verification**: Following the schema drop in Stage 8E3, verify that the schema is completely empty before triggering Flyway to apply `V1__baseline_openautomate_schema.sql`.

### 12.2 Flyway Baseline & Schema Completeness
1. **Source-Derived Schema**: `V1__baseline_openautomate_schema.sql` must not be an illustrative snippet. It must be derived directly from active JPA entity definitions (`ProjectEntity`, `ExecutionEntity`, `StepExecutionResultEntity`, `StepLocatorAttemptEntity`, `SuiteExecutionEntity`, `SuiteTestCaseExecutionEntity`, `ExecutionArtifactEntity`, `ProjectGitCredentialsEntity`), existing Flyway migrations (`V1`, `V2`, `V3`), and repository queries to preserve every required column, data type, foreign key, index, and cascade rule.
2. **Flyway Ownership**: `spring.jpa.hibernate.ddl-auto=validate` remains active. Flyway retains exclusive ownership of schema creation and lifecycle.

### 12.3 First Administrator Bootstrap
1. **Zero Hardcoded Passwords**: No default passwords in code, properties, or scripts.
2. **Single-Display One-Time Credential**: If `OPENAUTOMATE_INITIAL_ADMIN_PASSWORD` is unset, generate a 16-character alphanumeric password using `SecureRandom`. Display it once to the bootstrap console log with a prominent warning, and immediately set `must_change_password = true` in `users`.
3. **Idempotence & Re-bootstrap Prevention**: The bootstrap service checks `users` count inside a transaction. Once any user exists, the bootstrap is permanently disabled to prevent privilege escalation.
4. **Lost Administrator Recovery**: Document a dedicated CLI/management procedure (e.g. `mvn spring-boot:run -Dspring-boot.run.arguments="--openautomate.admin.reset-password=<email>"`) or database update command requiring direct host access to provision a replacement administrator.

### 12.4 Session, Lifetime & CSRF Correctness
1. **Standard Framework Lifecycle**: Rely strictly on Spring Security's native `HttpSessionSecurityContextRepository`, `sessionFixation().changeSessionId()`, and `SecurityContextLogoutHandler`. Do not hand-roll custom session token generators or invalidators.
2. **Dual-Cookie Distinction**:
   - `JSESSIONID`: `HttpOnly=true`, `Secure=true` (in prod), `SameSite=Lax`. Stored by the browser and inaccessible to JavaScript.
   - `XSRF-TOKEN`: `HttpOnly=false`, `SameSite=Lax`. Readable by JavaScript for setting the `X-XSRF-TOKEN` request header on mutations.
3. **Explicit Absolute Lifetime**: In addition to servlet idle timeout (30 minutes), implement an absolute session lifetime (12 hours) by recording `session_created_at` timestamp in the `HttpSession` and verifying it via an `AbsoluteSessionLifetimeFilter`.
4. **Integration Testing**: Test real HTTP sessions and cookies over MockMvc/TestRestTemplate, not only mocked SecurityContexts.

### 12.5 Authorization Invariants & Project Isolation
1. **No Silent Admin Bypasses**: Having `ROLE_ADMIN` does not grant automatic access to private project test definitions, execution history, or Git operations. Administrative access is restricted to platform administration (`/api/v1/admin/**`) unless explicitly granted project membership.
2. **Last Owner Protection**: A project `OWNER` cannot be deleted or have their role demoted if they are the sole `OWNER` of the project. A replacement `OWNER` must be assigned atomically in the same transaction.
3. **Two-Tier Child Resource Verification**: Any endpoint resolving a sub-resource (`executionId`, `suiteExecutionId`, `sessionId`, `artifactId`) must authoritatively verify that the sub-resource belongs to the `projectId` specified in the path before reading or mutating it.
4. **Pre-Lock Authorization**: Authorization checks must evaluate before acquiring `ProjectConcurrencyLockService` write locks.

### 12.6 Audit Terminology & Rate Limiter Scope
1. **Audit Log Terminology**: The table `security_audit_events` is designated as an **application audit log**, not a cryptographic tamper-evident ledger.
2. **Rate Limiter Extensibility**: The in-memory login rate limiter is acknowledged as single-instance (in-memory state resets on application restart). Its interface (`LoginRateLimiter`) will be designed to allow drop-in replacement by a Redis/distributed store if multi-instance clustering is introduced in the future.
3. **Zero Secret Logging**: No passwords, password hashes, session IDs, CSRF tokens, or Git personal access tokens may ever be written to `security_audit_events` or application logs.

### 12.7 Stage Boundaries & Transitional Development Risk
1. **Stage 8E2 Scope**: Updates `AGENTS.md` rules, adds Spring Security dependencies, creates foundational `SecurityConfig`, CORS, CSRF, and security test fixture utilities (`BaseSecurityTest`). **Does not reset the database, alter existing migrations, or implement authentication endpoints.**
2. **Transitional State Acknowledgment**: While baseline security infrastructure is wired in Stage 8E2, endpoints will temporarily remain accessible under an explicit development-profile filter until endpoints are protected in Stages 8E5–8E8. This development-stage window is strictly bounded and resolved across the immediate substages.
3. **Downstream Milestones**: Stage 8F and Stage 9 remain strictly blocked until Stage 8E9 acceptance review passes completely.

---

## 13. Conclusion & Readiness Recommendation

### 13.1 Readiness Declaration
The revised architecture blueprint, incorporating all Stage 8E1 Final Design Corrections, is complete, evidence-based, and fully aligned with enterprise standards.

### 13.2 Explicit Recommendation
The architecture is **READY** to proceed to **Stage 8E2: Security Foundations, AGENTS.md Rules & Database Reset Preparation**.
