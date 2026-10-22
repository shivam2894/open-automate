# OpenAutomate Stage 8E1 — Enterprise Authentication and RBAC Architecture Assessment

**Author**: Antigravity (Clean-Room Architecture & Security Engineering)  
**Date**: October 2026  
**Status**: Assessment & Blueprint (Implementation strictly pending review and approval)  
**Target Milestone**: Stage 8E (Enterprise Authentication, Authorization & RBAC)  
**Scope**: OpenAutomate Backend (Spring Boot 3.3.5 / Java 17) & Frontend (React 18 / TypeScript / Vite 5)

---

## Executive Summary

This document establishes the architecture blueprint, threat model, and implementation roadmap for **Stage 8E: Enterprise Authentication and Role-Based Access Control (RBAC)** in OpenAutomate.

In accordance with Stage 8E1 directives:
1. **Inspection and Analysis Only**: No application code, database migrations, dependencies, or configuration have been altered.
2. **Evidence-Based Baseline**: All findings are verified against the active codebase, including 9 REST controllers, 3 Flyway migrations, JGit transaction managers, persistent storage engines, and React client modules.
3. **Enterprise Security Standards**: Architected according to **OWASP ASVS 4.0.3 Level 2**, **OWASP Top 10 (2021)**, and **NIST SP 800-63B** digital identity guidelines.
4. **Preservation of Core Guarantees**: Preserves Stage 8B operational PostgreSQL persistence, Stage 8C JGit concurrency locking, Stage 8D streaming SHA-256 artifact integrity and path-traversal safeguards, and the zero-legacy-data migration mandate.

---

## 1. Verified Current Architecture & Source Evidence

A comprehensive inspection of the OpenAutomate repository was conducted. The table below documents the verified implementation state and supporting source files.

| Subsystem | Verified State in Active Codebase | Primary Source Evidence |
| :--- | :--- | :--- |
| **Authentication & Session State** | **Zero authentication currently exists.** All `/api/v1/*` routes are unauthenticated and openly accessible. `pom.xml` does not yet declare `spring-boot-starter-security`. No user, session, or credential tables exist in PostgreSQL. | [pom.xml](file:///Users/shivam/Desktop/open-automate/backend/pom.xml)<br/>[application.properties](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/application.properties)<br/>[V1__init_schema.sql](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V1__init_schema.sql) |
| **User Identity & Account Provisioning** | No user entity or provisioning pipeline exists. The `projects` table has an optional `created_by VARCHAR(64)` column (added in V1), but it is populated with null or arbitrary unverified strings. | [ProjectEntity.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/ProjectEntity.java)<br/>[ProjectRegistryService.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/ProjectRegistryService.java) |
| **Project Registration & Storage** | Projects are registered in PostgreSQL (`projects` table) and materialized on the local filesystem (`~/openautomate-workspace/<projectName>`). No user ownership, team tenancy, or access restrictions exist. | [ProjectController.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/ProjectController.java)<br/>[DefaultProjectLifecycleService.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/project/DefaultProjectLifecycleService.java) |
| **PostgreSQL & Flyway Migrations** | 3 Flyway migrations exist (`V1__init_schema.sql`, `V2__add_suite_git_commit_sha.sql`, `V3__add_project_git_credentials.sql`). Schema updates are strictly managed via Flyway (`spring.jpa.hibernate.ddl-auto=validate`, `spring.flyway.baseline-on-migrate=true`). | [V1__init_schema.sql](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V1__init_schema.sql)<br/>[V2__add_suite_git_commit_sha.sql](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V2__add_suite_git_commit_sha.sql)<br/>[V3__add_project_git_credentials.sql](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V3__add_project_git_credentials.sql) |
| **Git / JGit Operations & Safeguards** | Full Git collaboration engine with embedded Eclipse JGit. Operates under fine-grained per-project concurrency locks (`ProjectConcurrencyLockService`). Enforces dirty-working-tree protection, remote divergence checks, operation-scoped rollback, and git credential encryption. | [ProjectGitController.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/ProjectGitController.java)<br/>[ProjectGitService.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/git/ProjectGitService.java)<br/>[ProjectConcurrencyLockService.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/git/ProjectConcurrencyLockService.java) |
| **Persistent Artifact Storage** | Centralized filesystem artifact storage (`OPENAUTOMATE_ARTIFACTS_DIR`) with fail-fast validation, streaming SHA-256 integrity calculation, MIME detection, and PostgreSQL metadata indexing (`execution_artifacts`). Strict path-traversal sanitization (`SAFE_FILENAME_PATTERN`). No caller authorization exists. | [LocalFilesystemArtifactStorageService.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/storage/LocalFilesystemArtifactStorageService.java)<br/>[ExecutionController.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/ExecutionController.java) |
| **Test Authoring & Execution APIs** | Object Repository, Test Cases, and Test Suites support YAML definition persistence and execution. Objects support ETag/If-Match concurrency control. Executions run Playwright Chromium/Firefox/WebKit with locator cascades. Any caller can mutate definitions or trigger executions. | [ObjectRepositoryController.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java)<br/>[TestCaseController.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/TestCaseController.java)<br/>[TestSuiteController.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/TestSuiteController.java) |
| **Interactive Web Tools** | Web Spy (`/api/v1/projects/{id}/spy/*`) and Web Recorder (`/api/v1/projects/{id}/recorder/*`) manage live Playwright browser sessions. Notably, `WebRecorderController` contains an unauthenticated `@CrossOrigin(origins = "*")` endpoint for browser event ingest. | [WebSpyController.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/WebSpyController.java)<br/>[WebRecorderController.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/WebRecorderController.java) |
| **Frontend Architecture** | React 18, TypeScript, Vite 5. React Router with `AppLayout`, `ProjectsListPage`, and `ProjectWorkspacePage`. API client (`client.ts`) uses standard `fetch` without credential headers, session cookies, or CSRF handling. Global error handling extracts `ApiError` payloads. | [App.tsx](file:///Users/shivam/Desktop/open-automate/frontend/src/App.tsx)<br/>[client.ts](file:///Users/shivam/Desktop/open-automate/frontend/src/api/client.ts) |
| **Quality & Test Practice** | Backend: 242+ tests (`mvn test`) covering unit, controller MockMvc, JPA repositories, JGit, and Playwright execution. Frontend: 98+ Vitest tests (`npm test -- --run`). Build: `npm run build` with zero TypeScript errors. | [backend/src/test](file:///Users/shivam/Desktop/open-automate/backend/src/test)<br/>[frontend/src/test](file:///Users/shivam/Desktop/open-automate/frontend/src/test) |
| **Agent Instruction Loading** | Agent instructions are loaded via `AGENTS.md` located at the workspace root, which Antigravity natively loads into the session context as a persistent rule `<RULE[...]>` on every turn. | [AGENTS.md](file:///Users/shivam/Desktop/open-automate/AGENTS.md) |

---

## 2. Security Assessment & Identified Vulnerability Gaps

### 2.1 Critical Gaps in Current Implementation

1. **Unauthenticated API Surface**: Any HTTP client capable of reaching port 8080 can perform arbitrary read, write, execution, and deletion operations across all projects.
2. **Insecure Direct Object Reference (IDOR)**: Endpoints accept `projectId`, `testCaseId`, `suiteId`, and `executionId` path variables without checking whether the requester has permission to access the target resource.
3. **Unprotected Destructive Operations**: Endpoints such as `DELETE /api/v1/projects/{id}?deleteFromDisk=true`, `POST .../git/commits/{sha}/restore`, and `DELETE .../git/branches/{branch}` execute immediately upon request without privilege checks or audit trails.
4. **Unrestricted Browser Process Spawning**: Calls to `POST .../test-cases/{id}/executions`, `POST .../suites/{id}/executions`, `POST .../spy/sessions`, and `POST .../recorder/sessions` trigger system-level Playwright Chromium processes and network navigation to arbitrary targets, allowing Denial of Service (DoS) and resource exhaustion.
5. **Permissive CORS on Event Ingest**: `WebRecorderController` exposes `@CrossOrigin(origins = "*")` on `POST /sessions/{sessionId}/events`. While originally intended for browser page injection callbacks, wildcard CORS with unauthenticated sessions exposes the session to cross-site event spoofing.
6. **Absence of CSRF Protection**: Because Spring Security is not installed, no CSRF defense (tokens or SameSite cookie verification) exists for state-changing endpoints.
7. **Unprotected Sensitive Artifact Downloads**: Endpoints serving Playwright execution traces, screenshots, and HTML reports allow unauthenticated downloads of test artifacts that may contain DOM snapshots, network payloads, or UI data.

---

## 3. Threat Model (OWASP ASVS & Top 10 Mapping)

The threat model evaluates OpenAutomate against OWASP Top 10 (2021) and OWASP ASVS 4.0.3 Level 2 criteria.

```
       [ External Network / Browser Client ]
                         │
                 HTTP / HTTPS TLS
                         │
    ═════════════════════▼══════════════════════════════════════
    TRUST BOUNDARY 1: Perimeter / Spring Security Filter Chain
    ══════════════════════════════════════════════════════════════
      - TLS Enforcement & HSTS
      - CORS Policy & Origin Validation
      - Rate Limiting / Brute-Force Throttling
      - CSRF Token Filter (CookieCsrfTokenRepository)
      - Session Cookie Validation (HttpOnly, Secure, SameSite)
      - SecurityContext Initialization (Authentication)
                         │
    ═════════════════════▼══════════════════════════════════════
    TRUST BOUNDARY 2: Controller & Method Authorization Layer
    ══════════════════════════════════════════════════════════════
      - Platform Role Evaluation (@PreAuthorize)
      - Project Membership & Role Evaluation (ProjectSecurityService)
      - IDOR & Resource Scope Verification
                         │
    ═════════════════════▼══════════════════════════════════════
    TRUST BOUNDARY 3: Core Service & Data Persistence Boundary
    ══════════════════════════════════════════════════════════════
      - ProjectConcurrencyLockService (JGit Lock)
      - Git Service & Disk Deletion Safeguards
      - Artifact Storage Service (Path Traversal & SHA-256)
      - PostgreSQL Operational Repositories
```

### Threat Analysis Matrix

| # | Threat Vector | Target Assets | Existing Controls | Proposed Stage 8E Mitigations | Verification & Security Tests Needed |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **T1** | **Authentication Bypass** | All REST controllers & services | None | Spring Security filter chain enforcing authenticated sessions on all `/api/v1/**` endpoints except `/api/v1/auth/login`. | MockMvc negative test: unauthenticated requests to all endpoints return `401 Unauthorized`. |
| **T2** | **Privilege Escalation (Vertical)** | User management, platform configuration, project claim | None | `ROLE_ADMIN` check via `@PreAuthorize("hasRole('ADMIN')")`. `ROLE_USER` denied access. | Test `ROLE_USER` invoking user creation or platform admin endpoints receives `403 Forbidden`. |
| **T3** | **IDOR & Cross-Project Access** | Projects, Object Repo, Test Cases, Suites, Executions, Git, Artifacts | None | Enforce `ProjectSecurityService.hasPermission(projectId, permission)` on all project-scoped paths. Validate resource-to-project ownership (e.g. execution belongs to project). | Multi-tenant test: User A (member of Project 1) attempts access to Project 2 resources; receives `403 Forbidden` or `404 Not Found`. |
| **T4** | **Session Theft & Fixation** | `JSESSIONID` cookie, authenticated context | None | Session fixation protection (`changeSessionId()`), `HttpOnly`, `Secure` (in prod), `SameSite=Lax` (or `Strict`), idle timeout (30m), absolute timeout (12h). | Test session ID rotates upon successful authentication. Test cookie flags. |
| **T5** | **CSRF & Cross-Origin Attacks** | State-changing POST, PUT, DELETE, PATCH endpoints | None | Spring Security `CookieCsrfTokenRepository.withHttpOnlyFalse()` requiring `X-XSRF-TOKEN` header on mutations. Restrictive CORS configuration matching configured origins. Remove `@CrossOrigin(origins = "*")`. | Test POST/DELETE without CSRF token returns `403 Invalid CSRF Token`. Test cross-origin request rejection. |
| **T6** | **Brute-Force & Account Enumeration** | `/api/v1/auth/login` | None | In-memory/Caffeine-based login rate limiter (5 failed attempts per IP+account per 15 min triggers temporary lockout). Constant-time password verification on non-existent accounts to eliminate timing side-channels. Generic error: "Invalid email or password". | Test 6 rapid failed logins triggers `429 Too Many Requests`. Test response time parity for existent vs non-existent usernames. |
| **T7** | **Credential & Password Exposure** | Password hashes, git credentials, test inputs | Stage 6 masks passwords in test steps; JGit credentials encrypted at rest. | Password hashing using BCrypt (cost factor 12) or Argon2id. Passwords never serialized in JSON responses (`@JsonProperty(access = WRITE_ONLY)`). Logs sanitized against credential leaks. | Test User DTO serialization never outputs password hash. Test audit logs omit sensitive secrets. |
| **T8** | **Unauthorized Git Mutations & Deletions** | Git repository, commit history, working tree, branches | JGit concurrency locks, dirty working tree guards | Require `PROJECT_MAINTAINER` for Git commit/push/pull/revert; require `PROJECT_OWNER` for branch deletion and permanent project disk deletion. Authorization verified before acquiring JGit locks. | Test `PROJECT_VIEWER` attempting Git push or commit revert receives `403 Forbidden` before JGit lock acquisition. |
| **T9** | **Unauthorized Artifact Access & Traversal** | Screenshots, traces, reports | `SAFE_FILENAME_PATTERN`, path traversal rejection, streaming SHA-256 check | Bind artifact downloads to enclosing `projectId`. Verify caller has `ARTIFACT_VIEW` on project. Validate that `executionId` belongs to `projectId`. Maintain strict path traversal guards. | Test cross-project artifact download attempt fails. Test traversal `../` in filename returns 400/404. |
| **T10** | **Information Disclosure in Errors & Logs** | Stack traces, internal paths, SQL errors | `GlobalExceptionHandler` formats `ApiError` | Ensure `GlobalExceptionHandler` strips internal exception details, class names, and filesystem paths from 401/403/500 responses in production profile. | Test error responses return standard `ApiError` without server stack traces. |
| **T11** | **Account Disabling & Membership Revocation** | Active sessions, in-flight operations | None | Spring Security `SessionRegistry` or SecurityContext invalidation on user suspension. Project membership checks evaluated per HTTP request, immediately blocking revoked users on next interaction. | Test suspended user's active session cookie is rejected on subsequent request. Test revoked project member is instantly blocked from project workspace. |
| **T12** | **Future Feature Authorization Gaps** | Parallel execution, scheduler, cloud runners | None | Design extensible enum-based `Permission` registry with fail-closed defaults. Unmapped endpoints default to `denyAll()`. | Architect centralized permission evaluation filter and security test base class. |

---

## 4. Authentication Architecture Recommendation & Rationale

### 4.1 Recommendation: Stateful Server-Side Sessions with Secure Cookies

We recommend **Spring Security Stateful HTTP Sessions (`JSESSIONID`) with Secure, HttpOnly Cookies** over stateless JSON Web Tokens (JWT).

#### Rationale & Comparison

| Criterion | Stateful Server-Side Sessions (Recommended) | Stateless JWT (Bearer Tokens) |
| :--- | :--- | :--- |
| **XSS Protection** | **Superior**: Stored in `HttpOnly` cookies. JavaScript cannot access the session token, neutralizing client-side credential theft via XSS. | **Vulnerable**: Stored in `localStorage` or memory, accessible to any injected script or malicious dependency. |
| **Session Revocation** | **Immediate**: Immediate server-side invalidation upon logout, password change, account suspension, or membership revocation. | **Complex**: Requires distributed blacklists (Redis/DB) or waiting for short-lived tokens to expire, defeating "statelessness". |
| **CSRF Defense** | Handled natively via Spring Security's `CookieCsrfTokenRepository` (`XSRF-TOKEN` cookie paired with `X-XSRF-TOKEN` request header). | Less vulnerable to traditional CSRF if bearer headers are used, but vulnerable to CSRF if stored in cookies. |
| **Architectural Fit** | **Natural fit**: OpenAutomate is a unified web application with stateful Playwright browser instances, interactive spy/recorder sessions, and local project locking. Single-node or small cluster deployment does not require distributed token infrastructure. | Unnecessary overhead: Adds JWT signing, key rotation, refresh token databases, and claims parsing without benefits for a dedicated web UI. |
| **Standard Support** | Built-in, zero-dependency Spring Security `SecurityFilterChain`, `HttpSessionSecurityContextRepository`, and `SessionRegistry`. | Requires external libraries (e.g. `jjwt` or `nimbus-jose-jwt`) and custom filters. |

### 4.2 Credential Storage & Verification
- **Hashing Algorithm**: **BCrypt** with work factor 12 (or **Argon2id** via Spring Security's `Argon2PasswordEncoder` with memory=65536, iterations=3, parallelism=1).
- **NIST SP 800-63B Alignment**:
  - Minimum password length: 12 characters.
  - Maximum password length: at least 64 characters (no arbitrary truncation).
  - All printable ASCII and Unicode characters accepted.
  - Rate limiting on authentication attempts.
  - No insecure composition rules (e.g. mandatory special character complexity) that encourage weak patterns.

### 4.3 Session Lifecycle & Cookie Configuration
- **Cookie Attributes**:
  - `Name`: `JSESSIONID`
  - `HttpOnly`: `true` (prohibits JavaScript DOM access)
  - `Secure`: `true` in production (`false` conditionally in local dev over plain HTTP)
  - `SameSite`: `Lax` (protects against CSRF while allowing top-level navigation)
  - `Path`: `/`
- **Session Timeouts**:
  - Idle timeout: 30 minutes.
  - Absolute maximum lifetime: 12 hours.
- **Fixation Protection**: `sessionManagement().sessionFixation().changeSessionId()` on successful authentication.
- **Logout Flow**: Calling `POST /api/v1/auth/logout` explicitly invalidates the `HttpSession`, clears the `SecurityContext`, removes any cached authentication from `SessionRegistry`, and sends a cleared `Set-Cookie` header.

### 4.4 CSRF Protection
- Configured via `http.csrf(csrf -> csrf.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse()))`.
- Server provides CSRF token in an un-HttpOnly cookie named `XSRF-TOKEN`.
- Frontend API client reads `XSRF-TOKEN` and attaches it as `X-XSRF-TOKEN` header on all mutating requests (`POST`, `PUT`, `DELETE`, `PATCH`).
- Safe idempotent methods (`GET`, `HEAD`, `OPTIONS`) do not require the CSRF token.

### 4.5 CORS & Origin Policy
- Application configuration `openautomate.security.cors.allowed-origins` specifies allowed frontend origins (e.g. `http://localhost:5173`).
- Wildcard `origins = "*"` is strictly prohibited when credentials are enabled.
- The anomalous `@CrossOrigin(origins = "*")` on `WebRecorderController`'s event endpoint will be removed and replaced with standard authenticated session validation.

### 4.6 Frontend API Client Integration (`client.ts`)
- Set `credentials: 'same-origin'` (or `'include'` for cross-port dev proxy) on all `fetch` requests.
- Add an interceptor/helper to extract `XSRF-TOKEN` from `document.cookie` and set `headers['X-XSRF-TOKEN']` on mutations.
- Centralized 401 handling: when an API call returns 401, trigger a global `AUTH_EXPIRED` event to transition the React app to the login screen.
- Centralized 403 handling: display an access-denied toast notification specifying the missing permission.

---

## 5. User Provisioning & Project Ownership Policy

### 5.1 Account Provisioning Model
- **Public Registration**: **Disabled by default**. OpenAutomate is an enterprise automation system, not a public multi-tenant SaaS. Self-registration risks unauthorized resource exhaustion through browser execution.
- **Administrator Provisioning**: Platform `ADMIN` users can create new user accounts via `POST /api/v1/admin/users`, specifying email, full name, temporary password, and initial platform role (`ROLE_USER` or `ROLE_ADMIN`).
- **First-Administrator Bootstrap**:
  - On application startup, the system checks if any user exists in the `users` table.
  - If the table is empty:
    1. Read environment variables `OPENAUTOMATE_INITIAL_ADMIN_EMAIL` and `OPENAUTOMATE_INITIAL_ADMIN_PASSWORD`.
    2. If provided, create the initial admin account with these credentials.
    3. If not provided, generate a secure random 16-character password, create account `admin@openautomate.local`, print the credentials **once** to the startup log at `WARN` level, and set `must_change_password = true`.
  - In local development (`local` profile), a pre-configured seed admin (`admin@openautomate.local` / `Admin12345678!`) can be provisioned automatically for developer ergonomics, strictly gated by profile.

### 5.2 Existing Projects & Ownership Policy (Clean-Start & Zero-Legacy-Data Migration)

#### The Problem
The current `projects` table has projects created in Stages 1–8D where `created_by` is null or contains unverified string data. Projects also exist on disk. There are no project membership records.

#### Proposed Policy: "Controlled Administrative Adoption"
1. **No Silent Auto-Assignment**: Existing projects will NOT be automatically assigned to the first user who logs in.
2. **No Blanket Public Access**: Existing projects will NOT be visible or accessible to ordinary users (`ROLE_USER`) until explicitly assigned.
3. **Fail-Closed Isolation**: Any project in the database without an assigned `OWNER` in `project_memberships` is classified as `ORPHANED` / `UNASSIGNED`.
4. **Administrative Adoption Interface**:
   - Only users with `ROLE_ADMIN` can view unassigned projects (`GET /api/v1/admin/projects/unassigned`).
   - The platform admin can:
     - Assign an existing user as `PROJECT_OWNER` (`POST /api/v1/admin/projects/{projectId}/assign-owner`).
     - Adopt the project themselves as `PROJECT_OWNER`.
     - Delete or unregister the orphaned project.
5. **Fresh Projects**: Every new project created or imported after Stage 8E assigns `PROJECT_OWNER` membership to the authenticated user creating it within the same database transaction.
6. **Preservation of No-Legacy-Data Migration**: No artificial SQL script will invent user accounts or guess ownership. Unassigned projects remain safely isolated until intentionally claimed or assigned by the administrator.

---

## 6. Two-Layer RBAC Model & Permission Matrix

OpenAutomate adopts a **Two-Layer Authorization Architecture**:
1. **Platform Roles**: Govern system-level capabilities (user management, platform settings, unassigned project adoption).
2. **Project Roles**: Govern access to project definitions, test execution, Object Repository, and Git operations within a specific project.

### 6.1 Role Definitions

#### Platform Roles
- `ROLE_ADMIN`: Platform Administrator. Manages users, views platform audit logs, configures system storage, and adopts or assigns unassigned projects.
- `ROLE_USER`: Standard Application User. Can log in, manage their own profile, create new projects (becoming their `OWNER`), and access projects where they have assigned project membership.

#### Project Roles
- `OWNER`: Full project lifecycle authority. Can delete the project, unregister from platform, manage project members and assign roles, manage Git credentials, and perform all Maintainer actions.
- `MAINTAINER`: Definition authoring and test engineering. Can create/edit/delete test cases, suites, and test objects; run tests and suites; launch Web Spy and Web Recorder; perform Git commit, push, pull, branch, and conflict resolution; download artifacts. Cannot delete project or alter project memberships.
- `VIEWER`: Read-only stakeholder. Can view project overview, test cases, suites, object repository, execution history, execution reports, and artifacts. Cannot modify definitions, execute tests, run spy/recorder, or mutate Git.

### 6.2 Granular Permission Definitions

To avoid rigid role-coupling and accommodate future features (e.g., CI/CD tokens, parallel test workers), operations are gated by explicit `Permission` tokens:

```
Platform Permissions:
  - USER_READ, USER_WRITE, PLATFORM_CONFIG, PROJECT_ADOPT, PROJECT_CREATE

Project Permissions:
  - PROJECT_VIEW, PROJECT_EDIT, PROJECT_DELETE, PROJECT_MEMBERS_MANAGE, PROJECT_CREDENTIALS_MANAGE
  - OBJECT_VIEW, OBJECT_EDIT
  - TESTCASE_VIEW, TESTCASE_EDIT
  - SUITE_VIEW, SUITE_EDIT, SUITE_EXECUTE
  - EXECUTION_VIEW, EXECUTION_RUN
  - ARTIFACT_VIEW, ARTIFACT_DOWNLOAD
  - GIT_READ, GIT_WRITE, GIT_SYNC
  - SPY_LAUNCH, RECORDER_LAUNCH
```

#### Role-to-Permission Mapping Table

| Permission | OWNER | MAINTAINER | VIEWER | Platform ADMIN |
| :--- | :---: | :---: | :---: | :---: |
| `PROJECT_VIEW` | Yes | Yes | Yes | Yes (if member or adopting) |
| `PROJECT_EDIT` | Yes | Yes | No | No (unless member) |
| `PROJECT_DELETE` | Yes | No | No | Optional Admin override |
| `PROJECT_MEMBERS_MANAGE` | Yes | No | No | Yes (via Admin API) |
| `PROJECT_CREDENTIALS_MANAGE` | Yes | No | No | No (unless member) |
| `OBJECT_VIEW` | Yes | Yes | Yes | No (unless member) |
| `OBJECT_EDIT` | Yes | Yes | No | No (unless member) |
| `TESTCASE_VIEW` | Yes | Yes | Yes | No (unless member) |
| `TESTCASE_EDIT` | Yes | Yes | No | No (unless member) |
| `SUITE_VIEW` | Yes | Yes | Yes | No (unless member) |
| `SUITE_EDIT` | Yes | Yes | No | No (unless member) |
| `SUITE_EXECUTE` | Yes | Yes | No | No (unless member) |
| `EXECUTION_VIEW` | Yes | Yes | Yes | No (unless member) |
| `EXECUTION_RUN` | Yes | Yes | No | No (unless member) |
| `ARTIFACT_VIEW` | Yes | Yes | Yes | No (unless member) |
| `ARTIFACT_DOWNLOAD` | Yes | Yes | Yes | No (unless member) |
| `GIT_READ` | Yes | Yes | Yes | No (unless member) |
| `GIT_WRITE` | Yes | Yes | No | No (unless member) |
| `GIT_SYNC` (push/pull/fetch) | Yes | Yes | No | No (unless member) |
| `SPY_LAUNCH` | Yes | Yes | No | No (unless member) |
| `RECORDER_LAUNCH` | Yes | Yes | No | No (unless member) |

---

## 7. Complete Endpoint-by-Endpoint Permission Matrix

This inventory maps every existing endpoint in the OpenAutomate backend to its required security controls.

### 7.1 Workspace & Project Management (`WorkspaceController`, `ProjectController`)

| HTTP Method & Route | Controller & Service Source | Auth Req? | Required Permission | Scope & Ownership Check | Destructive / Privileged? | IDOR / Threat Risk | Required Security Tests |
| :--- | :--- | :---: | :--- | :--- | :---: | :--- | :--- |
| `GET /api/v1/workspace/default-location` | `WorkspaceController`<br/>`ProjectRegistryService` | Yes | `PROJECT_CREATE` | Platform (authenticated user) | No | None (reads server config) | Test 401 when unauthenticated. |
| `POST /api/v1/projects` | `ProjectController`<br/>`DefaultProjectLifecycleService` | Yes | `PROJECT_CREATE` | Platform (caller assigned as `OWNER`) | No | Resource exhaustion (disk creation) | Test user creates project and automatically receives `OWNER` membership. |
| `POST /api/v1/projects/import/git` | `ProjectController`<br/>`DefaultProjectLifecycleService` | Yes | `PROJECT_CREATE` | Platform (caller assigned as `OWNER`) | No | Remote URL injection, disk overwrite | Validate remote URL, test caller becomes `OWNER`. |
| `POST /api/v1/projects/import/inspect-destination` | `ProjectController`<br/>`DefaultProjectLifecycleService` | Yes | `PROJECT_CREATE` | Platform | No | Path traversal | Test path traversal payload rejected. |
| `POST /api/v1/projects/register-existing` | `ProjectController`<br/>`DefaultProjectLifecycleService` | Yes | `PROJECT_CREATE` | Platform (caller assigned as `OWNER`) | No | Arbitrary directory registration | Validate directory is within workspace, assign `OWNER`. |
| `POST /api/v1/projects/import/zip` | `ProjectController`<br/>`ProjectRegistryService` | Yes | `PROJECT_CREATE` | Platform (caller assigned as `OWNER`) | No | Zip Slip path traversal | Verify Zip Slip defense + caller receives `OWNER`. |
| `GET /api/v1/projects` | `ProjectController`<br/>`ProjectRegistryService` | Yes | Authenticated | User-filtered (only projects where caller has membership) | No | Horizontal data leakage | Test User A only sees projects they belong to; does not see Project B. |
| `GET /api/v1/projects/{id}` | `ProjectController`<br/>`ProjectRegistryService` | Yes | `PROJECT_VIEW` | Project: user has membership in `{id}` | No | Cross-project metadata leak | Test non-member receives `403 Forbidden` or `404 Not Found`. |
| `GET /api/v1/projects/{id}/deletion-check` | `ProjectController`<br/>`DefaultProjectLifecycleService` | Yes | `PROJECT_DELETE` | Project: caller is `OWNER` | No | IDOR inspection | Test non-owner receives `403 Forbidden`. |
| `DELETE /api/v1/projects/{id}` | `ProjectController`<br/>`DefaultProjectLifecycleService` | Yes | `PROJECT_DELETE` | Project: caller is `OWNER` | **Yes (Destructive)** | Unauthorized project unregister or disk wipe | Test `MAINTAINER` and `VIEWER` cannot delete project. Only `OWNER` succeeds. |

### 7.2 Object Repository (`ObjectRepositoryController`)

| HTTP Method & Route | Controller & Service Source | Auth Req? | Required Permission | Scope & Ownership Check | Destructive / Privileged? | IDOR / Threat Risk | Required Security Tests |
| :--- | :--- | :---: | :--- | :--- | :---: | :--- | :--- |
| `GET /api/v1/projects/{projectId}/objects` | `ObjectRepositoryController`<br/>`ObjectRepositoryService` | Yes | `OBJECT_VIEW` | Project membership in `{projectId}` | No | Cross-project object leak | Test non-member receives 403. Test member receives list. |
| `GET /api/v1/projects/{projectId}/objects/{id}` | `ObjectRepositoryController`<br/>`ObjectRepositoryService` | Yes | `OBJECT_VIEW` | Project membership in `{projectId}` | No | IDOR object inspection | Test non-member cannot read object definition. |
| `POST /api/v1/projects/{projectId}/objects` | `ObjectRepositoryController`<br/>`ObjectRepositoryService` | Yes | `OBJECT_EDIT` | Project: `OWNER` or `MAINTAINER` | No | Unauthorized object mutation | Test `VIEWER` cannot create object; receives 403. |
| `PUT /api/v1/projects/{projectId}/objects/{id}` | `ObjectRepositoryController`<br/>`ObjectRepositoryService` | Yes | `OBJECT_EDIT` | Project: `OWNER` or `MAINTAINER` | No | Definition tamper, concurrency bypass | Test `VIEWER` cannot update object. Test ETag concurrency preserved. |
| `DELETE /api/v1/projects/{projectId}/objects/{id}` | `ObjectRepositoryController`<br/>`ObjectRepositoryService` | Yes | `OBJECT_EDIT` | Project: `OWNER` or `MAINTAINER` | **Yes** | Deletion of critical test locators | Test `VIEWER` cannot delete object. Test `MAINTAINER` can delete. |

### 7.3 Test Cases (`TestCaseController`)

| HTTP Method & Route | Controller & Service Source | Auth Req? | Required Permission | Scope & Ownership Check | Destructive / Privileged? | IDOR / Threat Risk | Required Security Tests |
| :--- | :--- | :---: | :--- | :--- | :---: | :--- | :--- |
| `GET /api/v1/projects/{projectId}/test-cases` | `TestCaseController`<br/>`TestCaseService` | Yes | `TESTCASE_VIEW` | Project membership in `{projectId}` | No | Test case metadata leak | Test non-member receives 403. |
| `GET /api/v1/projects/{projectId}/test-cases/{id}` | `TestCaseController`<br/>`TestCaseService` | Yes | `TESTCASE_VIEW` | Project membership in `{projectId}` | No | Script / step leakage | Test non-member receives 403. |
| `POST /api/v1/projects/{projectId}/test-cases` | `TestCaseController`<br/>`TestCaseService` | Yes | `TESTCASE_EDIT` | Project: `OWNER` or `MAINTAINER` | No | Unauthorized test creation | Test `VIEWER` receives 403. |
| `PUT /api/v1/projects/{projectId}/test-cases/{id}` | `TestCaseController`<br/>`TestCaseService` | Yes | `TESTCASE_EDIT` | Project: `OWNER` or `MAINTAINER` | No | Unauthorized step mutation | Test `VIEWER` receives 403. |
| `DELETE /api/v1/projects/{projectId}/test-cases/{id}` | `TestCaseController`<br/>`TestCaseService` | Yes | `TESTCASE_EDIT` | Project: `OWNER` or `MAINTAINER` | **Yes** | Test definition loss | Test `VIEWER` receives 403. `MAINTAINER` succeeds. |
| `POST /api/v1/projects/{projectId}/test-cases/{id}/duplicate` | `TestCaseController`<br/>`TestCaseService` | Yes | `TESTCASE_EDIT` | Project: `OWNER` or `MAINTAINER` | No | Test duplication | Test `VIEWER` receives 403. |
| `POST /api/v1/projects/{projectId}/test-cases/{id}/validate` | `TestCaseController`<br/>`TestCaseService` | Yes | `TESTCASE_VIEW` | Project membership in `{projectId}` | No | Validation bypass | Test non-member receives 403. |

### 7.4 Test Suites (`TestSuiteController`)

| HTTP Method & Route | Controller & Service Source | Auth Req? | Required Permission | Scope & Ownership Check | Destructive / Privileged? | IDOR / Threat Risk | Required Security Tests |
| :--- | :--- | :---: | :--- | :--- | :---: | :--- | :--- |
| `GET /api/v1/projects/{projectId}/suites` | `TestSuiteController`<br/>`TestSuiteService` | Yes | `SUITE_VIEW` | Project membership in `{projectId}` | No | Suite definition leak | Test non-member receives 403. |
| `GET /api/v1/projects/{projectId}/suites/{id}` | `TestSuiteController`<br/>`TestSuiteService` | Yes | `SUITE_VIEW` | Project membership in `{projectId}` | No | Suite details leak | Test non-member receives 403. |
| `POST /api/v1/projects/{projectId}/suites` | `TestSuiteController`<br/>`TestSuiteService` | Yes | `SUITE_EDIT` | Project: `OWNER` or `MAINTAINER` | No | Unauthorized suite creation | Test `VIEWER` receives 403. |
| `PUT /api/v1/projects/{projectId}/suites/{id}` | `TestSuiteController`<br/>`TestSuiteService` | Yes | `SUITE_EDIT` | Project: `OWNER` or `MAINTAINER` | No | Suite configuration tamper | Test `VIEWER` receives 403. |
| `DELETE /api/v1/projects/{projectId}/suites/{id}` | `TestSuiteController`<br/>`TestSuiteService` | Yes | `SUITE_EDIT` | Project: `OWNER` or `MAINTAINER` | **Yes** | Suite definition loss | Test `VIEWER` receives 403. |
| `POST /api/v1/projects/{projectId}/suites/{id}/duplicate` | `TestSuiteController`<br/>`TestSuiteService` | Yes | `SUITE_EDIT` | Project: `OWNER` or `MAINTAINER` | No | Suite duplication | Test `VIEWER` receives 403. |
| `PUT /api/v1/projects/{projectId}/suites/{id}/reorder` | `TestSuiteController`<br/>`TestSuiteService` | Yes | `SUITE_EDIT` | Project: `OWNER` or `MAINTAINER` | No | Sequence tamper | Test `VIEWER` receives 403. |
| `POST /api/v1/projects/{projectId}/suites/{id}/validate` | `TestSuiteController`<br/>`TestSuiteService` | Yes | `SUITE_VIEW` | Project membership in `{projectId}` | No | Validation check | Test non-member receives 403. |
| `POST /api/v1/projects/{projectId}/suites/{id}/executions` | `TestSuiteController`<br/>`TestSuiteExecutionService` | Yes | `SUITE_EXECUTE` | Project: `OWNER` or `MAINTAINER` | **Yes (Resource)** | DoS via unconstrained browser spawning | Test `VIEWER` cannot launch suite execution; receives 403. |
| `GET /api/v1/projects/{projectId}/suites/executions/{executionId}` | `TestSuiteController`<br/>`TestSuiteExecutionService` | Yes | `SUITE_VIEW` | Project membership in `{projectId}` | No | Suite execution leak | Test non-member receives 403. |
| `GET /api/v1/projects/{projectId}/suites/{id}/executions` | `TestSuiteController`<br/>`TestSuiteExecutionService` | Yes | `SUITE_VIEW` | Project membership in `{projectId}` | No | Suite history leak | Test non-member receives 403. |
| `GET .../suites/executions/{executionId}/report.json` | `TestSuiteController`<br/>`TestSuiteReportExporter` | Yes | `ARTIFACT_VIEW` | Project membership in `{projectId}` | No | Report data leak | Test non-member receives 403. |
| `GET .../suites/executions/{executionId}/report.html` | `TestSuiteController`<br/>`TestSuiteReportExporter` | Yes | `ARTIFACT_VIEW` | Project membership in `{projectId}` | No | Report HTML leak | Test non-member receives 403. |

### 7.5 Executions & Artifacts (`ExecutionController`)

| HTTP Method & Route | Controller & Service Source | Auth Req? | Required Permission | Scope & Ownership Check | Destructive / Privileged? | IDOR / Threat Risk | Required Security Tests |
| :--- | :--- | :---: | :--- | :--- | :---: | :--- | :--- |
| `POST .../test-cases/{id}/executions` | `ExecutionController`<br/>`ExecutionService` | Yes | `EXECUTION_RUN` | Project: `OWNER` or `MAINTAINER` | **Yes (Resource)** | Playwright browser DoS | Test `VIEWER` cannot run execution; receives 403. |
| `GET .../executions/{executionId}` | `ExecutionController`<br/>`ExecutionService` | Yes | `EXECUTION_VIEW` | Project membership; verify `executionId` belongs to `{projectId}` | No | IDOR execution status leak | Test user from other project receives 403 or 404. |
| `GET .../executions` | `ExecutionController`<br/>`ExecutionService` | Yes | `EXECUTION_VIEW` | Project membership in `{projectId}` | No | Execution history leak | Test non-member receives 403. |
| `GET .../executions/{id}/report.json` | `ExecutionController`<br/>`ArtifactStorageService` | Yes | `ARTIFACT_VIEW` | Project membership in `{projectId}` | No | Test output exposure | Test non-member cannot download report. |
| `GET .../executions/{id}/report.html` | `ExecutionController`<br/>`ArtifactStorageService` | Yes | `ARTIFACT_VIEW` | Project membership in `{projectId}` | No | HTML report exposure | Test non-member cannot view report. |
| `GET .../screenshots/{filename}` | `ExecutionController`<br/>`ArtifactStorageService` | Yes | `ARTIFACT_VIEW` | Project membership; filename sanitized | No | Sensitive screenshot leak, path traversal | Test non-member receives 403. Test path traversal rejected. |
| `GET .../traces` & `/traces/{filename}` | `ExecutionController`<br/>`ArtifactStorageService` | Yes | `ARTIFACT_DOWNLOAD`| Project membership; trace archive download | No | Network log / trace exposure | Test non-member cannot download Playwright trace. |
| `GET .../executions/{id}/artifacts` | `ExecutionController`<br/>`ExecutionArtifactJpaRepository` | Yes | `ARTIFACT_VIEW` | Project membership in `{projectId}` | No | Artifact metadata enumeration | Test non-member cannot list artifacts. |

### 7.6 Project Git Operations (`ProjectGitController`)

| HTTP Method & Route | Controller & Service Source | Auth Req? | Required Permission | Scope & Ownership Check | Destructive / Privileged? | IDOR / Threat Risk | Required Security Tests |
| :--- | :--- | :---: | :--- | :--- | :---: | :--- | :--- |
| `POST .../git/init` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_WRITE` | Project: `OWNER` or `MAINTAINER` | No | Git init on directory | Test `VIEWER` receives 403. |
| `GET .../git/status` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_READ` | Project membership in `{projectId}` | No | Status enumeration | Test non-member receives 403. |
| `GET .../git/history` & `.../revisions` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_READ` | Project membership in `{projectId}` | No | Commit log inspection | Test non-member receives 403. |
| `GET .../git/commits/{sha}` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_READ` | Project membership in `{projectId}` | No | Commit inspection | Test non-member receives 403. |
| `POST .../git/commits/{sha}/revert` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_WRITE` | Project: `OWNER` or `MAINTAINER` | **Yes** | History / code revert | Test `VIEWER` cannot revert commit; receives 403. |
| `POST .../git/commits/{sha}/restore` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_WRITE` | Project: `OWNER` or `MAINTAINER` | **Yes** | Working tree restore | Test `VIEWER` cannot restore commit; receives 403. |
| `GET .../git/diff` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_READ` | Project membership in `{projectId}` | No | Diff inspection | Test non-member receives 403. |
| `GET .../git/branches` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_READ` | Project membership in `{projectId}` | No | Branch enumeration | Test non-member receives 403. |
| `POST .../git/branches` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_WRITE` | Project: `OWNER` or `MAINTAINER` | No | Branch creation | Test `VIEWER` receives 403. |
| `POST .../git/branches/checkout` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_WRITE` | Project: `OWNER` or `MAINTAINER` | No | Working tree checkout | Test `VIEWER` receives 403. |
| `DELETE .../git/branches/{branchName}` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_WRITE` | Project: `OWNER` or `MAINTAINER` | **Yes** | Branch deletion | Test `VIEWER` cannot delete branch. |
| `GET .../git/remotes` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_READ` | Project membership in `{projectId}` | No | Remote URL leak | Test non-member receives 403. |
| `POST .../git/remotes` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_WRITE` | Project: `OWNER` or `MAINTAINER` | No | Malicious remote configuration | Test `VIEWER` cannot add remote. |
| `DELETE .../git/remotes/{name}` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_WRITE` | Project: `OWNER` or `MAINTAINER` | No | Remote removal | Test `VIEWER` cannot delete remote. |
| `GET .../git/credentials` | `ProjectGitController`<br/>`ProjectGitCredentialsService` | Yes | `PROJECT_CREDENTIALS_MANAGE` | Project: `OWNER` only | No | Credential preview | Test `MAINTAINER` and `VIEWER` cannot access credentials. |
| `POST .../git/credentials` | `ProjectGitController`<br/>`ProjectGitCredentialsService` | Yes | `PROJECT_CREDENTIALS_MANAGE` | Project: `OWNER` only | **Yes (Security)**| Credential overwrite / theft | Test only `OWNER` can save credentials. |
| `DELETE .../git/credentials` | `ProjectGitController`<br/>`ProjectGitCredentialsService` | Yes | `PROJECT_CREDENTIALS_MANAGE` | Project: `OWNER` only | No | Credential deletion | Test only `OWNER` can delete credentials. |
| `POST .../git/fetch` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_SYNC` | Project: `OWNER` or `MAINTAINER` | No | External network sync | Test `VIEWER` receives 403. |
| `POST .../git/pull` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_SYNC` | Project: `OWNER` or `MAINTAINER` | **Yes** | Working tree merge/conflict | Test `VIEWER` receives 403. |
| `POST .../git/push` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_SYNC` | Project: `OWNER` or `MAINTAINER` | **Yes** | Remote code push | Test `VIEWER` cannot push to remote Git. |
| `GET .../git/conflicts` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_READ` | Project membership in `{projectId}` | No | Conflict inspection | Test non-member receives 403. |
| `POST .../git/conflicts/resolve` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_WRITE` | Project: `OWNER` or `MAINTAINER` | **Yes** | Conflict resolution commit | Test `VIEWER` receives 403. |
| `POST .../git/conflicts/abort` | `ProjectGitController`<br/>`ProjectGitService` | Yes | `GIT_WRITE` | Project: `OWNER` or `MAINTAINER` | **Yes** | Merge abort / reset | Test `VIEWER` receives 403. |

### 7.7 Web Spy & Web Recorder (`WebSpyController`, `WebRecorderController`)

| HTTP Method & Route | Controller & Service Source | Auth Req? | Required Permission | Scope & Ownership Check | Destructive / Privileged? | IDOR / Threat Risk | Required Security Tests |
| :--- | :--- | :---: | :--- | :--- | :---: | :--- | :--- |
| `POST .../spy/sessions` | `WebSpyController`<br/>`WebSpySessionService` | Yes | `SPY_LAUNCH` | Project: `OWNER` or `MAINTAINER` | **Yes (Resource)** | Playwright browser DoS / SSRF | Test `VIEWER` cannot launch Web Spy; receives 403. |
| `GET .../spy/sessions/{id}` | `WebSpyController`<br/>`WebSpySessionService` | Yes | `SPY_LAUNCH` | Project membership; session bound to project | No | Live browser inspection leak | Test non-member cannot inspect spy session. |
| `POST .../spy/sessions/{id}/navigate` | `WebSpyController`<br/>`WebSpySessionService` | Yes | `SPY_LAUNCH` | Project: `OWNER` or `MAINTAINER` | No | Arbitrary browser navigation | SSRF validator + permission check. |
| `POST .../spy/sessions/{id}/inspect-mode` | `WebSpyController`<br/>`WebSpySessionService` | Yes | `SPY_LAUNCH` | Project: `OWNER` or `MAINTAINER` | No | Session manipulation | Test permission enforced. |
| `POST .../spy/sessions/{id}/select-element` | `WebSpyController`<br/>`WebSpySessionService` | Yes | `SPY_LAUNCH` | Project: `OWNER` or `MAINTAINER` | No | Session manipulation | Test permission enforced. |
| `POST .../spy/sessions/{id}/validate-locator` | `WebSpyController`<br/>`WebSpySessionService` | Yes | `SPY_LAUNCH` | Project: `OWNER` or `MAINTAINER` | No | Live DOM query execution | Test permission enforced. |
| `POST .../spy/sessions/{id}/save-object` | `WebSpyController`<br/>`WebSpySessionService` | Yes | `OBJECT_EDIT` | Project: `OWNER` or `MAINTAINER` | No | Object Repo persistence | Test `VIEWER` cannot persist spy object. |
| `DELETE .../spy/sessions/{id}` | `WebSpyController`<br/>`WebSpySessionService` | Yes | `SPY_LAUNCH` | Project: `OWNER` or `MAINTAINER` | No | Browser termination | Test session closed cleanly. |
| `POST .../recorder/sessions` | `WebRecorderController`<br/>`WebRecorderSessionService` | Yes | `RECORDER_LAUNCH`| Project: `OWNER` or `MAINTAINER` | **Yes (Resource)** | Browser process DoS / SSRF | Test `VIEWER` cannot launch recorder. |
| `GET .../recorder/sessions/{id}` | `WebRecorderController`<br/>`WebRecorderSessionService` | Yes | `RECORDER_LAUNCH`| Project membership; session bound to project | No | Recorded action stream leak | Test non-member receives 403. |
| `POST .../recorder/sessions/{id}/events` | `WebRecorderController`<br/>`WebRecorderSessionService` | Yes | `RECORDER_LAUNCH`| Project membership; session bound to project | No | Injected script event spoofing | Verify session token / auth cookie; remove wildcard CORS. |
| `POST .../recorder/sessions/{id}/navigate` | `WebRecorderController`<br/>`WebRecorderSessionService` | Yes | `RECORDER_LAUNCH`| Project: `OWNER` or `MAINTAINER` | No | Browser navigation | SSRF validator + permission check. |
| `POST .../recorder/sessions/{id}/pause` & `/resume` | `WebRecorderController`<br/>`WebRecorderSessionService` | Yes | `RECORDER_LAUNCH`| Project: `OWNER` or `MAINTAINER` | No | State change | Test permission enforced. |
| `POST .../recorder/sessions/{id}/stop` | `WebRecorderController`<br/>`WebRecorderSessionService` | Yes | `RECORDER_LAUNCH`| Project: `OWNER` or `MAINTAINER` | No | State change | Test permission enforced. |
| `POST .../recorder/sessions/{id}/assertions` | `WebRecorderController`<br/>`WebRecorderSessionService` | Yes | `RECORDER_LAUNCH`| Project: `OWNER` or `MAINTAINER` | No | Assertion addition | Test permission enforced. |
| `PUT .../recorder/sessions/{id}/steps` | `WebRecorderController`<br/>`WebRecorderSessionService` | Yes | `RECORDER_LAUNCH`| Project: `OWNER` or `MAINTAINER` | No | Step sequence modification | Test permission enforced. |
| `POST .../recorder/sessions/{id}/save-test-case` | `WebRecorderController`<br/>`WebRecorderSessionService` | Yes | `TESTCASE_EDIT` | Project: `OWNER` or `MAINTAINER` | No | Test case persistence | Test `VIEWER` cannot save recorded test. |
| `DELETE .../recorder/sessions/{id}` | `WebRecorderController`<br/>`WebRecorderSessionService` | Yes | `RECORDER_LAUNCH`| Project: `OWNER` or `MAINTAINER` | No | Browser cleanup | Test session closed cleanly. |

---

## 8. Git/JGit Architecture Preservation Requirements

The JGit subsystem in OpenAutomate is a core architectural asset hardened across Stages 8B–8D. The RBAC implementation must adhere to strict constraints:

1. **Authorization Before Locking**: Authorization checks (`ProjectSecurityService.hasPermission(...)`) must evaluate and succeed **before** acquiring the project's reentrant lock (`ProjectConcurrencyLockService.acquireWriteLock(...)`). An unauthorized caller must be rejected immediately without locking the repository or creating lock contention.
2. **Preserve Dirty-Working-Tree Guards**: Authentication and authorization must not bypass `git.status()` checks that guard against overwriting uncommitted user changes during checkouts, pulls, reverts, or branch switches.
3. **No Automatic Force Mutations**: Security failures must never trigger automatic git resets, cleanups, stashes, or force pushes.
4. **Operation-Scoped Recovery**: Existing compensation logic in `ProjectGitService` (e.g. restoring pre-pull commit on merge failure) must remain intact and must not be interrupted by authorization timeouts mid-operation.
5. **Git Credential Security**: Git credentials stored in `project_git_credentials` (added in Flyway `V3`) must only be viewable and editable by users with `PROJECT_OWNER` role on that project.

---

## 9. Persistent Storage & Artifact Security Preservation

The centralized artifact storage system implemented in Stage 8D must be secured without weakening existing protections:

1. **Path Traversal Defense**: The regex whitelist `SAFE_FILENAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_.-]{1,128}$")` and explicit `..` rejection in `ExecutionController` must remain the primary defense against path traversal.
2. **Two-Tier IDOR Validation**:
   - Step 1: Verify the caller has `ARTIFACT_VIEW` on `projectId`.
   - Step 2: Authoritatively verify in PostgreSQL (`executions` / `execution_artifacts`) that `executionId` belongs to `projectId`. This prevents cross-project artifact leakage where an attacker uses an execution ID from Project B under Project A's URL.
3. **Preserve Streaming SHA-256 Check**: The streaming checksum verification on artifact download and the database integrity metadata must continue to operate unchanged.
4. **Fail-Fast Centralized Storage**: The configuration check ensuring `OPENAUTOMATE_ARTIFACTS_DIR` exists and is writable must remain fail-fast. No silent fallback to unapproved temporary directories is permitted.

---

## 10. Database Schema Plan (Flyway `V4__create_auth_and_rbac_schema.sql`)

The proposed schema is designed for PostgreSQL 14+, following the exact conventions established in `V1__init_schema.sql` through `V3__add_project_git_credentials.sql`.

```sql
-- ============================================================================
-- OpenAutomate Stage 8E: Enterprise Authentication and RBAC Schema
-- Flyway Migration: V4__create_auth_and_rbac_schema.sql
-- ============================================================================

-- 1. Users Table
CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(128) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE', -- ACTIVE, SUSPENDED, DELETED
    failed_login_attempts INT NOT NULL DEFAULT 0,
    locked_until TIMESTAMP WITH TIME ZONE NULL,
    must_change_password BOOLEAN NOT NULL DEFAULT FALSE,
    last_login_at TIMESTAMP WITH TIME ZONE NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX idx_users_email_lower ON users (LOWER(email));
CREATE INDEX idx_users_status ON users (status);

-- 2. Platform Roles Table (user-to-platform-role mapping)
CREATE TABLE user_platform_roles (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL, -- ROLE_ADMIN, ROLE_USER
    assigned_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, role)
);

CREATE INDEX idx_user_platform_roles_user ON user_platform_roles (user_id);

-- 3. Project Memberships Table (user-to-project-role mapping)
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

-- 4. Security Audit Events Table (tamper-evident security logging)
CREATE TABLE security_audit_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_type VARCHAR(64) NOT NULL, -- LOGIN_SUCCESS, LOGIN_FAILURE, LOGOUT, PROJECT_DELETE, ROLE_CHANGE, etc.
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

### Transaction & Lifecycle Handling
- **Account Disabling / Suspension**: Setting `status = 'SUSPENDED'` in `users` causes the next authenticated request from that user to be rejected by the security filter (via custom `UserDetailsService` or security context check), terminating the session.
- **Membership Revocation**: When a membership row is deleted from `project_memberships`, the affected user is immediately blocked from all subsequent actions on that project because `ProjectSecurityService` performs live database lookups (or short-lived request-scoped cached lookups).
- **Cascade Deletion**: If a project is deleted by its `OWNER`, all associated `project_memberships` rows are cleaned up automatically via `ON DELETE CASCADE`.

---

## 11. Reusable Architecture for Future RBAC Extensions

Future sub-stages and future stages (e.g. Stage 9 Parallel Workers, Test Scheduling, Cloud Runners, CI/CD API Keys) require a clean, repeatable pattern for adding authorization.

```
       Controller Method Annotation:
       @PreAuthorize("@projectSecurity.hasPermission(#projectId, 'TESTCASE_EDIT')")
                                 │
                                 ▼
       ProjectSecurityService.java:
       1. Extract Principal (Authenticated User UUID)
       2. If Principal has ROLE_ADMIN -> allow privileged admin actions if applicable
       3. Fetch ProjectMembership(projectId, userId)
       4. Map ProjectRole (OWNER, MAINTAINER, VIEWER) to Set<Permission>
       5. Return permissions.contains(requiredPermission)
```

### Implementation Guidelines for Developers
1. **Never Hardcode Role Names in Controllers**: Do not write `@PreAuthorize("hasRole('MAINTAINER')")` on project endpoints. Always use permission tokens via `ProjectSecurityService`:
   ```java
   @PreAuthorize("@projectSecurity.hasPermission(#projectId, 'SUITE_EXECUTE')")
   ```
2. **Standard Error Representation**:
   - `401 Unauthorized`: Client is not authenticated. Payload: `ApiError` with `message: "Authentication required"`.
   - `403 Forbidden`: Client is authenticated but lacks required permission. Payload: `ApiError` with `message: "Insufficient permissions for project <projectId>"`.
3. **Frontend Reusable Components**:
   - `<ProtectedRoute>`: Redirects unauthenticated users to `/login`.
   - `<PermissionGate permission="GIT_WRITE" projectId={currentProject.id}>`: Conditionally renders or disables mutation buttons (e.g. Commit, Push, Delete) based on the user's role in the active project.
4. **Automated Security Test Base**:
   - Implement `BaseSecurityIntegrationTest` providing `@WithMockProjectUser(userId = "...", role = "MAINTAINER", projectId = "...")` test annotations to rapidly write security-negative tests.

---

## 12. Permanent Agent Instruction Mechanism Assessment

### Assessment of Current Configuration
- **IDE Environment**: Antigravity IDE (macOS).
- **Supported Mechanism**: Antigravity automatically detects and parses `AGENTS.md` in the workspace root, injecting its content into the model's system prompt within a `<RULE[/Users/shivam/Desktop/open-automate/AGENTS.md]>` block on every interaction.
- **Verification**: Confirmed active in the system prompt of the current session.
- **Conflicting Files**: No `.agents`, `AGENT.md`, or conflicting IDE rule files exist in the repository.

### Proposed Additions to `AGENTS.md` (To be applied in Stage 8E2)

The following permanent section will be added to `AGENTS.md` under a new section **Section 7: Enterprise Authentication, RBAC & Security Safeguards**:

```markdown
---

## 7. Enterprise Authentication, RBAC & Security Safeguards (Stage 8E+)

All future development on OpenAutomate MUST comply with these mandatory security rules:

1. **Authentication by Default**: Every new REST endpoint must require authentication unless explicitly designated and justified as a public endpoint (e.g. `/api/v1/auth/login`).
2. **Centralized RBAC & Project Isolation**: All project-scoped operations must enforce permissions through `ProjectSecurityService.hasPermission(projectId, permission)`. Direct or raw database access bypassing tenant/project checks is strictly prohibited.
3. **Enterprise Security Standards**: Follow OWASP ASVS Level 2, OWASP Top 10, and NIST SP 800-63B guidelines. Passwords must be hashed with BCrypt (cost >= 12) or Argon2id. Never serialize passwords or secret tokens in responses or logs.
4. **Preserve JGit Safety & Locking**: Authorization checks must evaluate before acquiring `ProjectConcurrencyLockService` locks. Never bypass dirty-working-tree guards, remote divergence checks, or commit verification.
5. **Preserve Persistent Storage & Integrity**: Maintain fail-fast validation for `OPENAUTOMATE_ARTIFACTS_DIR`, strict path traversal regex (`SAFE_FILENAME_PATTERN`), and streaming SHA-256 integrity verification.
6. **Separation of Project Definitions & Artifacts**: Shareable YAML definitions (tests, suites, objects) remain in Git-backed project workspaces; runtime execution artifacts (traces, videos, reports) remain in centralized persistent storage.
7. **No Unapproved Migrations or Dual Writes**: Schema changes must strictly follow Flyway sequential versioning (`V4__...`). Never introduce dual-write systems or silent read fallbacks.
8. **Security-Negative & Regression Testing**: Every new controller endpoint or service mutation must be accompanied by automated security tests verifying:
   - 401 when unauthenticated.
   - 403 when authenticated as a non-member (IDOR prevention).
   - 403 when authenticated as `VIEWER` attempting mutation.
   - 200/201 when authenticated as authorized `MAINTAINER` or `OWNER`.
9. **No Insecure CORS or CSRF Disabling**: Never use wildcard `@CrossOrigin(origins = "*")` with credentials. Maintain CSRF token validation on all mutating endpoints.
10. **Evidence Before Completion**: Verify security assertions with actual `mvn test` execution and explicit test logs before claiming task completion.
```

---

## 13. Stage 8E Implementation Breakdown (8E2 through 8E9)

To ensure high quality, zero regressions, and manageable review boundaries, Stage 8E is broken down into 8 sequential sub-stages:

```
[8E1: Assessment & Blueprint] (Current Sub-Stage)
       │
       ▼
[8E2: Architecture Approval, AGENTS.md Update & Security Foundations]
       │
       ▼
[8E3: User Model, Database Schema (V4) & Account Provisioning]
       │
       ▼
[8E4: Authentication Core, Server Sessions, Login/Logout & UI]
       │
       ▼
[8E5: RBAC Foundation, Project Memberships & Adoption Workflow]
       │
       ▼
[8E6: Endpoint Protection — Project Management, Test Authoring & Objects]
       │
       ▼
[8E7: Endpoint Protection — Execution Engine, Artifacts & Spy/Recorder]
       │
       ▼
[8E8: Endpoint Protection — Git Collaboration, Credentials & Deletions]
       │
       ▼
[8E9: Security Regression Suite, Penetration Testing & Acceptance Review]
```

### Detailed Sub-Stage Specifications

#### Stage 8E2: Architecture Approval, Permanent Agent Rules & Security Foundations
- **Scope**: Finalize approved architecture decisions, update `AGENTS.md` with Section 7 security rules, add `spring-boot-starter-security` to backend `pom.xml`, configure baseline `SecurityFilterChain` (permit all while wiring infrastructure), configure CORS and CSRF baseline, establish security test fixture utilities (`BaseSecurityTest`).
- **Dependencies**: Stage 8E1 approval.
- **Files Likely to Change**: `AGENTS.md`, `backend/pom.xml`, `SecurityConfig.java`, `CorsConfig.java`, `CsrfCookieFilter.java`, `BaseSecurityTest.java`.
- **Required Tests**: Context loads test, CSRF token generation test, baseline security filter test.
- **Acceptance Criteria**: `mvn test` passes completely with Spring Security initialized without breaking existing unauthenticated tests.
- **Excluded Work**: Restricting endpoints, database migrations, UI changes.

#### Stage 8E3: User Model, Database Schema & Secure Account Provisioning
- **Scope**: Implement Flyway migration `V4__create_auth_and_rbac_schema.sql` (`users`, `user_platform_roles`, `project_memberships`, `security_audit_events`), JPA entities, repositories, BCrypt password encoder bean, first-admin startup bootstrap service, admin user management service & controller.
- **Dependencies**: Stage 8E2.
- **Files Likely to Change**: `V4__create_auth_and_rbac_schema.sql`, `UserEntity.java`, `UserPlatformRoleEntity.java`, `ProjectMembershipEntity.java`, `SecurityAuditEventEntity.java`, `UserJpaRepository.java`, `AdminUserService.java`, `AdminUserController.java`, `AdminBootstrapService.java`.
- **Required Tests**: JPA repository tests, user provisioning tests, password hashing tests, first-admin bootstrap test.
- **Acceptance Criteria**: Schema validates under `ddl-auto=validate`, first admin account initializes securely from environment or auto-generates credentials.
- **Excluded Work**: Session authentication, protecting business endpoints.

#### Stage 8E4: Authentication Core, Server Sessions, Login/Logout & Frontend Auth
- **Scope**: Implement `CustomUserDetailsService`, authentication controller (`POST /api/v1/auth/login`, `POST /api/v1/auth/logout`, `GET /api/v1/auth/me`), login rate limiter (brute-force defense), session fixation protection, React authentication context (`AuthContext.tsx`), login screen (`LoginPage.tsx`), API client credentials and CSRF header wiring.
- **Dependencies**: Stage 8E3.
- **Files Likely to Change**: `AuthController.java`, `LoginRateLimiterService.java`, `SecurityConfig.java`, `client.ts`, `AuthContext.tsx`, `LoginPage.tsx`, `App.tsx`.
- **Required Tests**: Login success/failure tests, brute-force lockout tests, session rotation tests, logout tests, frontend login hook tests.
- **Acceptance Criteria**: Users can log in, receive secure `JSESSIONID` and `XSRF-TOKEN` cookies, refresh page while retaining session, and log out cleanly.
- **Excluded Work**: Project-level RBAC enforcement.

#### Stage 8E5: RBAC Foundation, Project Memberships & Ownership Adoption
- **Scope**: Implement `ProjectSecurityService` with `@PreAuthorize` integration, project membership management APIs (`GET/POST/DELETE /api/v1/projects/{id}/members`), unassigned project administrative adoption APIs, project creation hook assigning creator as `PROJECT_OWNER`.
- **Dependencies**: Stage 8E4.
- **Files Likely to Change**: `ProjectSecurityService.java`, `ProjectMemberController.java`, `ProjectMemberService.java`, `AdminProjectAdoptionController.java`, `DefaultProjectLifecycleService.java`.
- **Required Tests**: Project membership assignment tests, unassigned project claim tests, creator ownership tests.
- **Acceptance Criteria**: Projects require membership to access; platform admin can adopt orphaned projects; new projects assign `OWNER` to creator.
- **Excluded Work**: Protecting specific definition/execution endpoints.

#### Stage 8E6: Protect Project Management, Test Authoring & Object Repository APIs
- **Scope**: Apply security annotations to `ProjectController`, `ObjectRepositoryController`, `TestCaseController`, and `TestSuiteController`. Update frontend project workspace to respect viewer vs maintainer permissions.
- **Dependencies**: Stage 8E5.
- **Files Likely to Change**: `ProjectController.java`, `ObjectRepositoryController.java`, `TestCaseController.java`, `TestSuiteController.java`, frontend workspace navigation and mutation buttons.
- **Required Tests**: Security-negative MockMvc tests for all test authoring and object repository endpoints (401, 403 non-member, 403 viewer mutation).
- **Acceptance Criteria**: Viewers cannot create, edit, or delete test cases, suites, or objects. Non-members cannot view project contents.
- **Excluded Work**: Execution and Git endpoints.

#### Stage 8E7: Protect Execution Engine, Artifact Storage & Web Spy / Web Recorder
- **Scope**: Apply security annotations to `ExecutionController`, `WebSpyController`, and `WebRecorderController`. Remove `@CrossOrigin(origins = "*")` from recorder event endpoint. Enforce two-tier IDOR check on artifact downloads (execution belongs to project).
- **Dependencies**: Stage 8E6.
- **Files Likely to Change**: `ExecutionController.java`, `WebSpyController.java`, `WebRecorderController.java`, `ExecutionService.java`, `WebSpySessionService.java`, `WebRecorderSessionService.java`.
- **Required Tests**: Execution trigger authorization tests (viewer blocked), cross-project execution status IDOR test, artifact download authorization test, spy/recorder launch authorization test.
- **Acceptance Criteria**: Only maintainers/owners can trigger executions or launch browser tools. Artifact downloads are authenticated and strictly project-isolated.
- **Excluded Work**: Git collaboration endpoints.

#### Stage 8E8: Protect Git Collaboration, Credentials & Destructive Operations
- **Scope**: Apply security annotations to `ProjectGitController`. Ensure authorization checks occur before acquiring JGit locks. Protect Git credential storage (restricted to `PROJECT_OWNER`). Protect project disk deletion (restricted to `PROJECT_OWNER`).
- **Dependencies**: Stage 8E7.
- **Files Likely to Change**: `ProjectGitController.java`, `ProjectController.java`, `ProjectGitCredentialsService.java`, `DefaultProjectLifecycleService.java`.
- **Required Tests**: Viewer blocked from Git push/commit/revert, non-owner blocked from viewing Git credentials or deleting project, authorization rejection verifies zero JGit locks acquired.
- **Acceptance Criteria**: Git mutations and credential management strictly enforce role permissions without bypassing existing JGit safeguards.
- **Excluded Work**: Acceptance review and final documentation.

#### Stage 8E9: Security Regression Suite, Penetration Testing & Acceptance Review
- **Scope**: Execute full security regression test suite (unauthenticated attacks, IDOR sweeps, CSRF verification, brute force, permission bypass). Update `README.md`, `docs/architecture.md`, and API documentation. Final Stage 8E acceptance review.
- **Dependencies**: Stage 8E8.
- **Files Likely to Change**: `docs/architecture.md`, `README.md`, security test suite files.
- **Required Tests**: Full backend test suite (300+ tests including security suite), full frontend test suite, frontend production build.
- **Acceptance Criteria**: Zero security regressions, all quality gates pass, documentation completely aligned.

---

## 14. Key Architectural Decisions Requiring User Approval

Before proceeding to Stage 8E2, the following key architectural decisions are submitted for user review and approval:

1. **Authentication Mechanism**:
   - *Decision*: Stateful server-side sessions with secure, `HttpOnly`, `SameSite=Lax` cookies (`JSESSIONID`) and Spring Security `CookieCsrfTokenRepository` (`XSRF-TOKEN`).
   - *Alternative Considered*: Stateless JWT access tokens in headers + refresh token database.
   - *Rationale*: Protects against XSS token theft, enables instant session revocation upon account deactivation, aligns with stateful browser execution sessions, and avoids redundant token infrastructure.
2. **Account Provisioning Policy**:
   - *Decision*: Administrator-provisioned accounts with a secure first-admin bootstrap (via environment variables or auto-generated one-time credentials). Public self-registration is disabled.
   - *Rationale*: Prevents unauthorized external users from consuming server resources via headless Playwright browser executions.
3. **Existing Projects & Ownership Policy**:
   - *Decision*: "Controlled Administrative Adoption". Existing projects remain fail-closed and unassigned until a platform `ADMIN` claims them or assigns them to a user. Newly created projects assign `OWNER` to the creator.
   - *Rationale*: Preserves the strict zero-legacy-data migration constraint without guessing project ownership or granting blanket access.
4. **Two-Layer Role Hierarchy**:
   - *Decision*: Platform Roles (`ROLE_ADMIN`, `ROLE_USER`) + Project Roles (`OWNER`, `MAINTAINER`, `VIEWER`), backed by granular permission tokens evaluated via `ProjectSecurityService`.
   - *Rationale*: Separates system-level administration from project-level test authoring and prevents role-bloat for future features.

---

## 15. Conclusion & Recommended Next Step

Stage 8E1 inspection and planning is complete. The OpenAutomate architecture, existing safeguards, and security vulnerabilities have been thoroughly mapped without modifying any application code, database schemas, or dependencies.

**Recommended Next Step**:
Upon user review and approval of this assessment report and the architectural decisions outlined in Section 14, proceed to **Stage 8E2: Architecture Approval, Permanent Agent Rules & Security Foundations**.
