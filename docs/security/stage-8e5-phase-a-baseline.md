# OpenAutomate — Stage 8E5 Phase A Baseline Architecture & Inspection Report

> **Document Date**: 2026-10-22  
> **Author**: Antigravity Security Agent  
> **Stage**: Stage 8E5 — Project-Level RBAC, Membership Management & Resource Authorization  
> **Status**: Verified Baseline Established

---

## 1. Discovered Architecture & Baseline Verification

### 1.1 System & Runtime Baseline
- **Operating System**: macOS 15.3.1 (Darwin 24.3.0 arm64)
- **Backend**: Spring Boot 3.3.5 / Spring Security 6.3.4 / Java 17 LTS / Maven 3.9+
- **Frontend**: React 18.3.1 / TypeScript 5.5.3 / Vite 5.4.21 / Tailwind CSS 3.4.14
- **Databases**:
  - Development Database: `jdbc:postgresql://localhost:5432/openautomate` (PostgreSQL 14.13)
  - Integration Test Database: `jdbc:postgresql://localhost:5432/openautomate_test` (PostgreSQL 14.13)
- **Git Working Tree**:
  - Branch: `main`
  - Clean state preserved (untracked repository files only; zero destructive actions).

### 1.2 Flyway Schema & Database Entities
1. **Flyway Migrations**:
   - Location: `backend/src/main/resources/db/migration/V1__baseline_openautomate_schema.sql`
   - Active Flyway Version: `1` (`baseline openautomate schema`, status `SUCCESS`) applied cleanly on both `openautomate` and `openautomate_test`.
2. **Current Schema & Mappings**:
   - `users`: Managed by `UserEntity.java` (`id UUID`, `email`, `password_hash`, `full_name`, `status`, `must_change_password`, `failed_login_attempts`, `locked_until`).
   - `user_platform_roles`: Managed by `UserPlatformRoleEntity.java` (`ROLE_ADMIN`, `ROLE_USER`).
   - `projects`: Managed by `ProjectEntity.java` (`id VARCHAR(64)`, `name`, `owner_id UUID NOT NULL REFERENCES users(id)`).
   - `project_memberships`: Managed by `ProjectMembershipEntity.java` (`id UUID`, `project_id VARCHAR(64) REFERENCES projects(id)`, `user_id UUID REFERENCES users(id)`, `role VARCHAR(32)` (`OWNER`, `MAINTAINER`, `VIEWER`), unique constraint `uq_project_user_membership (project_id, user_id)`).
   - `security_audit_events`: Managed by `SecurityAuditEventEntity.java` (`id UUID`, `event_type`, `user_email`, `ip_address`, `details`, `created_at`).
   - `project_git_credentials`: Managed by `ProjectGitCredentialEntity.java` (`project_id`, `encrypted_username`, `encrypted_token`).
   - Operational entities: `ExecutionEntity`, `ExecutionArtifactEntity`, `StepExecutionResultEntity`, `StepLocatorAttemptEntity`, `SuiteExecutionEntity`, `SuiteTestCaseExecutionEntity`.
3. **Database Schema Consistency Check**:
   - The schema and entity models already include all tables, columns, foreign keys, and unique constraints necessary for project memberships and ownership invariants. No schema migration is required; the existing schema supports all Stage 8E5 requirements cleanly without any database reset.

### 1.3 Verified Quality Gate Baseline (Pre-Implementation)
- **Backend Test Suite (`mvn test`)**:
  - Tests Run: **389**
  - Failures: **0**, Errors: **0**, Skipped: **0**
  - Execution Time: **05:48 min**
- **Frontend Test Suite (`npm test -- --run`)**:
  - Test Files: **19 passed (19)**
  - Tests: **137 passed (137)**
  - Execution Time: **36.70 s**
- **Frontend Production Build (`npm run build`)**:
  - Result: **SUCCESS** (0 TypeScript errors, bundle generated in `dist/`)

---

## 2. Existing Protections (Stage 8E1–8E4)

1. **Authentication Engine**:
   - `DaoAuthenticationProvider`, `CustomUserDetailsService`, `SecurityUser`, `BCryptPasswordEncoder` (cost 12).
   - Normalized email handling (`email.trim().toLowerCase()`).
   - Generic authentication failure responses and dummy BCrypt hash verification for nonexistent users.
   - Dual rate-limiting: IP attempt tracker (10 failures in 15 mins) and account lockout (5 consecutive failures in 15 mins).
2. **Session Security & Invariants**:
   - Stateful session management via `JSESSIONID` (`HttpOnly`, `SameSite=Lax`).
   - CSRF protection via `CookieCsrfTokenRepository.withHttpOnlyFalse()` with `XSRF-TOKEN` cookie and required `X-XSRF-TOKEN` header on mutating requests.
   - Session fixation defense (`SessionFixationProtectionStrategy`).
   - 30-minute idle session timeout and 12-hour absolute session ceiling via `SessionLifetimeFilter`.
   - Immediate session revocation on account suspension or deactivation via `AccountStatusFilter`.
3. **Forced Password Changes**:
   - `MustChangePasswordFilter` blocks users flagged with `must_change_password=true` from business endpoints with HTTP 403 `PASSWORD_CHANGE_REQUIRED`.
   - `ProtectedRoute.tsx` isolates the forced password modal, preventing workspace components from mounting in the background DOM.
4. **Current Authorization Boundary (Transitional Gap)**:
   - In Stage 8E4, `/api/v1/auth/csrf`, `/api/v1/auth/login`, and `/error` are public.
   - All other endpoints require platform authentication (`SecurityUser`).
   - **Gap to be closed in Stage 8E5**: Project-level authorization is currently missing. Authenticated users can access, modify, or delete any project and its child resources regardless of membership. Project membership APIs do not yet exist, and resource-to-project ownership validation is not yet enforced.

---

## 3. Source Files Requiring Modification & Creation

### 3.1 Backend Components to Create
1. `com.openautomate.model.auth.ProjectPermission`:
   - Strongly typed enum of permissions (`PROJECT_READ`, `PROJECT_UPDATE`, `PROJECT_DELETE`, `MEMBER_READ`, `MEMBER_MANAGE`, `OWNERSHIP_TRANSFER`, `OBJECT_READ`, `OBJECT_WRITE`, `TEST_CASE_READ`, `TEST_CASE_WRITE`, `TEST_SUITE_READ`, `TEST_SUITE_WRITE`, `TEST_EXECUTE`, `EXECUTION_READ`, `ARTIFACT_READ`, `GIT_READ`, `GIT_WRITE`, `GIT_DESTRUCTIVE`, `GIT_CREDENTIAL_MANAGE`, `SPY_USE`, `RECORDER_USE`).
2. `com.openautomate.service.auth.ProjectSecurityService`:
   - Authoritative service evaluating project roles and permissions:
     - `hasPermission(String projectId, ProjectPermission permission)`
     - `requirePermission(String projectId, ProjectPermission permission)`
     - `getProjectRole(String projectId)`
     - `isMember(String projectId)`
     - `getCurrentUser()`
     - `verifyResourceBelongsToProject(String resourceProjectId, String targetProjectId, String resourceType, String resourceId)`
3. `com.openautomate.service.ProjectMembershipService`:
   - Business service for managing project memberships:
     - `listMembers(String projectId)`
     - `addMember(String projectId, AddMemberRequest request)`
     - `updateMemberRole(String projectId, UUID membershipId, UpdateMemberRoleRequest request)`
     - `removeMember(String projectId, UUID membershipId)`
     - `transferOwnership(String projectId, TransferOwnershipRequest request)`
     - Enforces last-owner preservation, active account validation, and atomic updates.
4. `com.openautomate.controller.ProjectMembershipController`:
   - REST endpoints under `/api/v1/projects/{projectId}/members`:
     - `GET /api/v1/projects/{projectId}/members`
     - `POST /api/v1/projects/{projectId}/members`
     - `PATCH /api/v1/projects/{projectId}/members/{membershipId}`
     - `DELETE /api/v1/projects/{projectId}/members/{membershipId}`
     - `POST /api/v1/projects/{projectId}/transfer-ownership`
5. DTOs:
   - `com.openautomate.dto.auth.ProjectMemberResponse`
   - `com.openautomate.dto.auth.AddProjectMemberRequest`
   - `com.openautomate.dto.auth.UpdateProjectMemberRoleRequest`
   - `com.openautomate.dto.auth.TransferProjectOwnershipRequest`
6. Exceptions:
   - `com.openautomate.exception.AccessDeniedException` (or mapping Spring `AccessDeniedException` to HTTP 403 JSON).
   - `com.openautomate.exception.OwnershipTransferException`.
   - `com.openautomate.exception.InvalidMembershipOperationException`.

### 3.2 Backend Components to Modify
1. `ProjectController.java`:
   - Assign authenticated user as `ownerId` on project creation and imports (`createProject`, `importFromGit`, `importFromZip`, `registerExisting`).
   - Filter `listProjects()` to return projects where the user is a member (or platform admin override policy).
   - Require `PROJECT_READ` for `getProject()` and `checkDeletion()`.
   - Require `PROJECT_DELETE` for `deleteProject()`.
2. `TestCaseController.java`:
   - Require `TEST_CASE_READ` for listing/getting test cases.
   - Require `TEST_CASE_WRITE` for creating/updating/deleting test cases.
3. `TestSuiteController.java`:
   - Require `TEST_SUITE_READ` for listing/getting suites and suite executions.
   - Require `TEST_SUITE_WRITE` for creating/updating/deleting test suites.
   - Require `TEST_EXECUTE` for executing or canceling test suites.
4. `ObjectRepositoryController.java`:
   - Require `OBJECT_READ` for listing/getting test objects.
   - Require `OBJECT_WRITE` for creating/updating/deleting test objects.
5. `ExecutionController.java`:
   - Require `TEST_EXECUTE` for starting test executions.
   - Require `EXECUTION_READ` for getting execution results, summaries, and reports.
   - Require `ARTIFACT_READ` for downloading screenshots, traces, and artifact metadata.
   - Verify that execution ID genuinely belongs to `projectId`.
6. `WebRecorderController.java`:
   - Require `RECORDER_USE` for starting, capturing, pausing, resuming, navigating, stopping recorder sessions.
   - Require `TEST_CASE_WRITE` / `OBJECT_WRITE` for saving recorded sessions to project definitions.
   - Verify that recorder session ID genuinely belongs to `projectId`.
7. `WebSpyController.java`:
   - Require `SPY_USE` for starting, navigating, selecting elements, and stopping spy sessions.
   - Require `OBJECT_WRITE` for saving spied objects to Object Repository.
   - Verify that spy session ID genuinely belongs to `projectId`.
8. `ProjectGitController.java`:
   - Require `GIT_READ` for status, history, revisions, commits, diff, branches, remotes, conflicts.
   - Require `GIT_WRITE` for branches create/checkout, pull, push, conflict resolution.
   - Require `GIT_DESTRUCTIVE` for branch deletion, commit revert, commit restore.
   - Require `GIT_CREDENTIAL_MANAGE` for reading, saving, and deleting Git credentials.
9. `ProjectService.java` & `ProjectImportService.java`:
   - Accept authenticated user ID and enforce ownership assignment.
10. `GlobalExceptionHandler.java`:
    - Ensure consistent JSON structure for `AccessDeniedException` (HTTP 403 `FORBIDDEN`).

### 3.3 Frontend Components to Create & Modify
1. Types:
   - Update `frontend/src/types/auth.ts` and `frontend/src/types/index.ts` to include `ProjectMember`, `ProjectRole`, `ProjectPermission`.
2. API Client:
   - Update `frontend/src/api/client.ts` with project membership endpoints (`getProjectMembers`, `addProjectMember`, `updateProjectMemberRole`, `removeProjectMember`, `transferProjectOwnership`).
3. UI Components:
   - Create `frontend/src/components/projects/ProjectMembersSection.tsx` (member list, role badges, add member modal, change role, remove member, transfer ownership).
   - Integrate `members` tab into `ProjectWorkspacePage.tsx`.
   - Permission-aware UI disablement / hiding for viewers and maintainers.
4. Tests:
   - Frontend unit & integration tests covering project members UI, role display, permission checks, and 403 handling.

---

## 4. Implementation Plan & Milestones

1. **Phase B — Permission Model & Security Service**:
   - Implement `ProjectPermission` enum.
   - Implement `ProjectSecurityService` with caching-free authoritative database checks.
   - Document permission matrix in `docs/security/stage-8e5-permission-matrix.md`.
2. **Phase C — Project Membership Management**:
   - Implement DTOs, `ProjectMembershipService`, and `ProjectMembershipController`.
   - Implement last-owner preservation, atomic ownership transfer, and validation rules.
   - Add security audit logging for all membership operations.
3. **Phase D — Resource & Endpoint Protection**:
   - Protect all 9 controllers and relevant service operations.
   - Enforce nested resource ownership checks (preventing cross-project IDOR).
   - Document endpoint matrix in `docs/security/stage-8e5-endpoint-authorization-matrix.md`.
4. **Phase E — Audit Logging & Error Handling**:
   - Audit membership additions, role updates, removals, ownership transfers, and unauthorized destructive attempts.
5. **Phase F — Frontend Project Roles & Membership UI**:
   - Add `ProjectMembersSection` and integrate with `ProjectWorkspacePage`.
   - Update API client and write frontend Vitest tests.
6. **Phase H — Comprehensive Security Regression Testing**:
   - Write targeted security integration tests (`ProjectSecurityIntegrationTest`, `ProjectMembershipIntegrationTest`, `CrossProjectIdorSecurityTest`).
   - Run full regression suites (`mvn test`, `npm test -- --run`, `npm run build`).
   - Create `docs/security/stage-8e5-security-test-report.md`.
7. **Phase I — Independent Self-Audit & Acceptance Gate**:
   - Create `docs/security/stage-8e5-implementation-report.md`.
   - Verify every gate criterion before final presentation.
