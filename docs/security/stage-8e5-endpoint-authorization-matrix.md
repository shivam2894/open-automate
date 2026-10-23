# OpenAutomate — Stage 8E5 Endpoint Authorization Matrix

> **Document Version**: 1.0  
> **Status**: Approved & Authoritative  
> **Scope**: Comprehensive Controller & Endpoint Permission Ledger for Stage 8E5

---

## 1. Overview of Enforcement

Every `/api/v1` endpoint is mapped to an authoritative `ProjectPermission`.
Authorization is evaluated at the controller entrypoint and service boundaries using `ProjectSecurityService`.
Nested resources verify that the resource genuinely belongs to `projectId` (preventing IDOR attacks).
Platform administrators do not silently bypass project membership.

### Reserved Permissions Note
- `PROJECT_UPDATE`: Intentionally reserved in `ProjectPermission.java` (granted to `OWNER` and `MAINTAINER`) for future REST project configuration updates. OpenAutomate currently manages project configuration via `automate.yaml` and Git commits; `PUT /api/v1/projects/{projectId}` is intentionally not implemented.
- Execution Cancellation: `SuiteExecutionStatus.CANCELLED` exists in domain models; dedicated cancel endpoints for test cases and test suites are not implemented and planned for Stage 9.
- Workspace routes: Only `GET /api/v1/workspace/default-location` exists; historical paths `/workspace/browse` and `/workspace/validate` are not implemented.

---

## 2. Comprehensive Endpoint Authorization Ledger

| HTTP Method | Path Pattern | Controller | Required Permission | Allowed Roles | Nested IDOR Validation |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Project Endpoints** | | | | | |
| `GET` | `/api/v1/projects` | `ProjectController` | Authenticated | All (filtered) | Returns only projects where caller is member |
| `POST` | `/api/v1/projects` | `ProjectController` | Authenticated | Any Active User | Caller assigned as authoritative `OWNER` |
| `POST` | `/api/v1/projects/import/git` | `ProjectController` | Authenticated | Any Active User | Caller assigned as authoritative `OWNER` |
| `POST` | `/api/v1/projects/import/zip` | `ProjectController` | Authenticated | Any Active User | Caller assigned as authoritative `OWNER` |
| `POST` | `/api/v1/projects/register-existing` | `ProjectController` | Authenticated | Any Active User | Caller assigned as authoritative `OWNER` |
| `POST` | `/api/v1/projects/import/inspect-destination` | `ProjectController` | Authenticated | Any Active User | Filesystem path safety check |
| `GET` | `/api/v1/projects/{projectId}` | `ProjectController` | `PROJECT_READ` | OWNER, MAINTAINER, VIEWER | Validates project exists and user is member |
| `GET` | `/api/v1/projects/{projectId}/deletion-check` | `ProjectController` | `PROJECT_DELETE` | **OWNER only** | Validates project exists and caller is OWNER |
| `PUT` | `/api/v1/projects/{projectId}` | *NOT IMPLEMENTED* | `PROJECT_UPDATE` | OWNER, MAINTAINER | Descriptor managed via Git/filesystem; REST update planned for future stage |
| `DELETE` | `/api/v1/projects/{projectId}` | `ProjectController` | `PROJECT_DELETE` | **OWNER only** | Validates project exists and caller is OWNER |
| **Membership Endpoints** | | | | | |
| `GET` | `/api/v1/projects/{projectId}/members` | `ProjectMembershipController` | `MEMBER_READ` | OWNER, MAINTAINER, VIEWER | Validates project exists and caller is member |
| `POST` | `/api/v1/projects/{projectId}/members` | `ProjectMembershipController` | `MEMBER_MANAGE` | **OWNER only** | Validates caller is OWNER, target active user |
| `PATCH` | `/api/v1/projects/{projectId}/members/{membershipId}` | `ProjectMembershipController` | `MEMBER_MANAGE` | **OWNER only** | Enforces last-owner invariant & valid project |
| `DELETE` | `/api/v1/projects/{projectId}/members/{membershipId}` | `ProjectMembershipController` | `MEMBER_MANAGE` / Self | OWNER or Self | Prevents removing last owner of project |
| `POST` | `/api/v1/projects/{projectId}/transfer-ownership` | `ProjectMembershipController` | `OWNERSHIP_TRANSFER` | **OWNER only** | Atomically transfers primary owner & demotes prev |
| **Object Repository Endpoints** | | | | | |
| `GET` | `/api/v1/projects/{projectId}/objects` | `ObjectRepositoryController` | `OBJECT_READ` | OWNER, MAINTAINER, VIEWER | Validates project membership |
| `GET` | `/api/v1/projects/{projectId}/objects/{objectId}` | `ObjectRepositoryController` | `OBJECT_READ` | OWNER, MAINTAINER, VIEWER | Validates object belongs to project |
| `POST` | `/api/v1/projects/{projectId}/objects` | `ObjectRepositoryController` | `OBJECT_WRITE` | OWNER, MAINTAINER | Validates project membership & write role |
| `PUT` | `/api/v1/projects/{projectId}/objects/{objectId}` | `ObjectRepositoryController` | `OBJECT_WRITE` | OWNER, MAINTAINER | Validates object belongs to project & write role |
| `DELETE` | `/api/v1/projects/{projectId}/objects/{objectId}` | `ObjectRepositoryController` | `OBJECT_WRITE` | OWNER, MAINTAINER | Validates object belongs to project & write role |
| **Test Case Endpoints** | | | | | |
| `GET` | `/api/v1/projects/{projectId}/test-cases` | `TestCaseController` | `TEST_CASE_READ` | OWNER, MAINTAINER, VIEWER | Validates project membership |
| `GET` | `/api/v1/projects/{projectId}/test-cases/{testCaseId}` | `TestCaseController` | `TEST_CASE_READ` | OWNER, MAINTAINER, VIEWER | Validates test case belongs to project |
| `POST` | `/api/v1/projects/{projectId}/test-cases` | `TestCaseController` | `TEST_CASE_WRITE` | OWNER, MAINTAINER | Validates project membership & write role |
| `PUT` | `/api/v1/projects/{projectId}/test-cases/{testCaseId}` | `TestCaseController` | `TEST_CASE_WRITE` | OWNER, MAINTAINER | Validates test case belongs to project |
| `DELETE` | `/api/v1/projects/{projectId}/test-cases/{testCaseId}` | `TestCaseController` | `TEST_CASE_WRITE` | OWNER, MAINTAINER | Validates test case belongs to project |
| `POST` | `/api/v1/projects/{projectId}/test-cases/{testCaseId}/duplicate` | `TestCaseController` | `TEST_CASE_WRITE` | OWNER, MAINTAINER | Validates test case belongs to project |
| `POST` | `/api/v1/projects/{projectId}/test-cases/{testCaseId}/validate` | `TestCaseController` | `TEST_CASE_WRITE` | OWNER, MAINTAINER | Validates test case belongs to project |
| `POST` | `/api/v1/projects/{projectId}/test-cases/validate-draft` | `TestCaseController` | `TEST_CASE_WRITE` | OWNER, MAINTAINER | Validates project membership |
| **Test Suite Endpoints** | | | | | |
| `GET` | `/api/v1/projects/{projectId}/suites` | `TestSuiteController` | `TEST_SUITE_READ` | OWNER, MAINTAINER, VIEWER | Validates project membership |
| `GET` | `/api/v1/projects/{projectId}/suites/{suiteId}` | `TestSuiteController` | `TEST_SUITE_READ` | OWNER, MAINTAINER, VIEWER | Validates suite belongs to project |
| `POST` | `/api/v1/projects/{projectId}/suites` | `TestSuiteController` | `TEST_SUITE_WRITE` | OWNER, MAINTAINER | Validates project membership & write role |
| `PUT` | `/api/v1/projects/{projectId}/suites/{suiteId}` | `TestSuiteController` | `TEST_SUITE_WRITE` | OWNER, MAINTAINER | Validates suite belongs to project |
| `DELETE` | `/api/v1/projects/{projectId}/suites/{suiteId}` | `TestSuiteController` | `TEST_SUITE_WRITE` | OWNER, MAINTAINER | Validates suite belongs to project |
| `POST` | `/api/v1/projects/{projectId}/suites/{suiteId}/duplicate` | `TestSuiteController` | `TEST_SUITE_WRITE` | OWNER, MAINTAINER | Validates suite belongs to project |
| `PUT` | `/api/v1/projects/{projectId}/suites/{suiteId}/reorder` | `TestSuiteController` | `TEST_SUITE_WRITE` | OWNER, MAINTAINER | Validates suite belongs to project |
| `POST` | `/api/v1/projects/{projectId}/suites/{suiteId}/validate` | `TestSuiteController` | `TEST_SUITE_WRITE` | OWNER, MAINTAINER | Validates suite belongs to project |
| `POST` | `/api/v1/projects/{projectId}/suites/{suiteId}/execute` | `TestSuiteController` | `TEST_EXECUTE` | OWNER, MAINTAINER | Validates suite belongs to project |
| `GET` | `/api/v1/projects/{projectId}/suites/{suiteId}/executions` | `TestSuiteController` | `EXECUTION_READ` | OWNER, MAINTAINER, VIEWER | Validates suite belongs to project |
| `GET` | `/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}` | `TestSuiteController` | `EXECUTION_READ` | OWNER, MAINTAINER, VIEWER | Validates execution belongs to project |
| `GET` | `/api/v1/projects/{projectId}/suite-executions` | `TestSuiteController` | `EXECUTION_READ` | OWNER, MAINTAINER, VIEWER | Validates project membership |
| `GET` | `/api/v1/projects/{projectId}/suite-executions/{executionId}` | `TestSuiteController` | `EXECUTION_READ` | OWNER, MAINTAINER, VIEWER | Validates execution belongs to project |
| `GET` | `/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}/report.json`<br/>*and* `/api/v1/projects/{projectId}/suite-executions/{executionId}/report.json` | `TestSuiteController` | `EXECUTION_READ` | OWNER, MAINTAINER, VIEWER | Validates execution belongs to project |
| `GET` | `/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}/report.html`<br/>*and* `/api/v1/projects/{projectId}/suite-executions/{executionId}/report.html` | `TestSuiteController` | `EXECUTION_READ` | OWNER, MAINTAINER, VIEWER | Validates execution belongs to project |
| *Note* | *Suite Execution Cancellation* | *NOT IMPLEMENTED* | `TEST_EXECUTE` | OWNER, MAINTAINER | `SuiteExecutionStatus.CANCELLED` model state exists; endpoint planned for Stage 9 |
| **Execution & Artifact Endpoints** | | | | | |
| `POST` | `/api/v1/projects/{projectId}/test-cases/{testCaseId}/executions` | `ExecutionController` | `TEST_EXECUTE` | OWNER, MAINTAINER | Validates test case belongs to project |
| `POST` | `/api/v1/projects/{projectId}/executions/{executionId}/cancel` | *NOT IMPLEMENTED* | `TEST_EXECUTE` | OWNER, MAINTAINER | Individual execution cancellation planned for Stage 9 |
| `GET` | `/api/v1/projects/{projectId}/executions` | `ExecutionController` | `EXECUTION_READ` | OWNER, MAINTAINER, VIEWER | Validates project membership |
| `GET` | `/api/v1/projects/{projectId}/executions/{executionId}` | `ExecutionController` | `EXECUTION_READ` | OWNER, MAINTAINER, VIEWER | Validates execution belongs to project |
| `GET` | `/api/v1/projects/{projectId}/executions/{executionId}/report.json` | `ExecutionController` | `EXECUTION_READ` | OWNER, MAINTAINER, VIEWER | Validates execution belongs to project |
| `GET` | `/api/v1/projects/{projectId}/executions/{executionId}/report.html` | `ExecutionController` | `EXECUTION_READ` | OWNER, MAINTAINER, VIEWER | Validates execution belongs to project |
| `GET` | `/api/v1/projects/{projectId}/executions/{executionId}/artifacts` | `ExecutionController` | `ARTIFACT_READ` | OWNER, MAINTAINER, VIEWER | Validates execution belongs to project |
| `GET` | `/api/v1/projects/{projectId}/executions/{executionId}/artifacts/screenshots/{filename}`<br/>*and* `/api/v1/projects/{projectId}/executions/{executionId}/screenshots/{filename}` | `ExecutionController` | `ARTIFACT_READ` | OWNER, MAINTAINER, VIEWER | Validates execution belongs to project |
| `GET` | `/api/v1/projects/{projectId}/executions/{executionId}/artifacts/traces` *(or `/traces`)*<br/>*and* `/api/v1/projects/{projectId}/executions/{executionId}/artifacts/traces/{filename}` *(or `/traces/{filename}`)* | `ExecutionController` | `ARTIFACT_READ` | OWNER, MAINTAINER, VIEWER | Validates execution belongs to project |
| **Web Spy Endpoints** | | | | | |
| `POST` | `/api/v1/projects/{projectId}/spy/sessions` | `WebSpyController` | `SPY_USE` | OWNER, MAINTAINER | Validates project membership & write role |
| `GET` | `/api/v1/projects/{projectId}/spy/sessions/{sessionId}` | `WebSpyController` | `SPY_USE` | OWNER, MAINTAINER | Validates session belongs to project |
| `POST` | `/api/v1/projects/{projectId}/spy/sessions/{sessionId}/navigate` | `WebSpyController` | `SPY_USE` | OWNER, MAINTAINER | Validates session belongs to project |
| `POST` | `/api/v1/projects/{projectId}/spy/sessions/{sessionId}/inspect-mode` | `WebSpyController` | `SPY_USE` | OWNER, MAINTAINER | Validates session belongs to project |
| `POST` | `/api/v1/projects/{projectId}/spy/sessions/{sessionId}/select-element` | `WebSpyController` | `SPY_USE` | OWNER, MAINTAINER | Validates session belongs to project |
| `POST` | `/api/v1/projects/{projectId}/spy/sessions/{sessionId}/validate-locator` | `WebSpyController` | `SPY_USE` | OWNER, MAINTAINER | Validates session belongs to project |
| `POST` | `/api/v1/projects/{projectId}/spy/sessions/{sessionId}/save-object` | `WebSpyController` | `OBJECT_WRITE` | OWNER, MAINTAINER | Validates session belongs to project |
| `DELETE` | `/api/v1/projects/{projectId}/spy/sessions/{sessionId}` | `WebSpyController` | `SPY_USE` | OWNER, MAINTAINER | Validates session belongs to project |
| **Web Recorder Endpoints** | | | | | |
| `POST` | `/api/v1/projects/{projectId}/recorder/sessions` | `WebRecorderController` | `RECORDER_USE` | OWNER, MAINTAINER | Validates project membership & write role |
| `GET` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}` | `WebRecorderController` | `RECORDER_USE` | OWNER, MAINTAINER | Validates session belongs to project |
| `POST` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/events` | `WebRecorderController` | `RECORDER_USE` | OWNER, MAINTAINER | Validates session belongs to project |
| `POST` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/navigate` | `WebRecorderController` | `RECORDER_USE` | OWNER, MAINTAINER | Validates session belongs to project |
| `POST` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/pause` | `WebRecorderController` | `RECORDER_USE` | OWNER, MAINTAINER | Validates session belongs to project |
| `POST` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/resume` | `WebRecorderController` | `RECORDER_USE` | OWNER, MAINTAINER | Validates session belongs to project |
| `POST` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/stop` | `WebRecorderController` | `RECORDER_USE` | OWNER, MAINTAINER | Validates session belongs to project |
| `POST` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/assertions` | `WebRecorderController` | `RECORDER_USE` | OWNER, MAINTAINER | Validates session belongs to project |
| `PUT` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/steps` | `WebRecorderController` | `RECORDER_USE` | OWNER, MAINTAINER | Validates session belongs to project |
| `POST` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/save-test-case` | `WebRecorderController` | `TEST_CASE_WRITE` | OWNER, MAINTAINER | Validates session belongs to project |
| `DELETE` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}` | `WebRecorderController` | `RECORDER_USE` | OWNER, MAINTAINER | Validates session belongs to project |
| **Git Collaboration Endpoints** | | | | | |
| `GET` | `/api/v1/projects/{projectId}/git/status` | `ProjectGitController` | `GIT_READ` | OWNER, MAINTAINER, VIEWER | Validates project membership |
| `GET` | `/api/v1/projects/{projectId}/git/history` | `ProjectGitController` | `GIT_READ` | OWNER, MAINTAINER, VIEWER | Validates project membership |
| `GET` | `/api/v1/projects/{projectId}/git/revisions` | `ProjectGitController` | `GIT_READ` | OWNER, MAINTAINER, VIEWER | Validates project membership |
| `GET` | `/api/v1/projects/{projectId}/git/commits/{sha}` | `ProjectGitController` | `GIT_READ` | OWNER, MAINTAINER, VIEWER | Validates project membership |
| `GET` | `/api/v1/projects/{projectId}/git/diff` | `ProjectGitController` | `GIT_READ` | OWNER, MAINTAINER, VIEWER | Validates project membership |
| `GET` | `/api/v1/projects/{projectId}/git/branches` | `ProjectGitController` | `GIT_READ` | OWNER, MAINTAINER, VIEWER | Validates project membership |
| `GET` | `/api/v1/projects/{projectId}/git/remotes` | `ProjectGitController` | `GIT_READ` | OWNER, MAINTAINER, VIEWER | Validates project membership |
| `GET` | `/api/v1/projects/{projectId}/git/conflicts` | `ProjectGitController` | `GIT_READ` | OWNER, MAINTAINER, VIEWER | Validates project membership |
| `POST` | `/api/v1/projects/{projectId}/git/init` | `ProjectGitController` | `GIT_WRITE` | OWNER, MAINTAINER | Validates project membership & write role |
| `POST` | `/api/v1/projects/{projectId}/git/branches` | `ProjectGitController` | `GIT_WRITE` | OWNER, MAINTAINER | Validates project membership & write role |
| `POST` | `/api/v1/projects/{projectId}/git/branches/checkout` | `ProjectGitController` | `GIT_WRITE` | OWNER, MAINTAINER | Validates project membership & write role |
| `POST` | `/api/v1/projects/{projectId}/git/remotes` | `ProjectGitController` | `GIT_WRITE` | OWNER, MAINTAINER | Validates project membership & write role |
| `POST` | `/api/v1/projects/{projectId}/git/fetch` | `ProjectGitController` | `GIT_WRITE` | OWNER, MAINTAINER | Validates project membership & write role |
| `POST` | `/api/v1/projects/{projectId}/git/pull` | `ProjectGitController` | `GIT_WRITE` | OWNER, MAINTAINER | Validates project membership & write role |
| `POST` | `/api/v1/projects/{projectId}/git/push` | `ProjectGitController` | `GIT_WRITE` | OWNER, MAINTAINER | Validates project membership & write role |
| `POST` | `/api/v1/projects/{projectId}/git/conflicts/resolve` | `ProjectGitController` | `GIT_WRITE` | OWNER, MAINTAINER | Validates project membership & write role |
| `POST` | `/api/v1/projects/{projectId}/git/conflicts/abort` | `ProjectGitController` | `GIT_WRITE` | OWNER, MAINTAINER | Validates project membership & write role |
| `POST` | `/api/v1/projects/{projectId}/git/commits/{sha}/revert` | `ProjectGitController` | `GIT_DESTRUCTIVE` | **OWNER only** | Validates caller is OWNER |
| `POST` | `/api/v1/projects/{projectId}/git/commits/{sha}/restore` | `ProjectGitController` | `GIT_DESTRUCTIVE` | **OWNER only** | Validates caller is OWNER |
| `DELETE` | `/api/v1/projects/{projectId}/git/branches/{branchName}` | `ProjectGitController` | `GIT_DESTRUCTIVE` | **OWNER only** | Validates caller is OWNER |
| `DELETE` | `/api/v1/projects/{projectId}/git/remotes/{name}` | `ProjectGitController` | `GIT_WRITE` | OWNER, MAINTAINER | Validates project membership & write role |
| `GET` | `/api/v1/projects/{projectId}/git/credentials` | `ProjectGitController` | `GIT_CREDENTIAL_MANAGE` | **OWNER only** | Validates caller is OWNER; never exposes token |
| `POST` | `/api/v1/projects/{projectId}/git/credentials` | `ProjectGitController` | `GIT_CREDENTIAL_MANAGE` | **OWNER only** | Validates caller is OWNER |
| `DELETE` | `/api/v1/projects/{projectId}/git/credentials` | `ProjectGitController` | `GIT_CREDENTIAL_MANAGE` | **OWNER only** | Validates caller is OWNER |
| **Platform Authentication Endpoints** | | | | | |
| `POST` | `/api/v1/auth/login` | `AuthController` | Public (PermitAll) | Anyone | Authenticates credentials, creates session |
| `POST` | `/api/v1/auth/logout` | `AuthController` | Authenticated | Any Active User | Invalidates session and clears CSRF |
| `GET` | `/api/v1/auth/me` | `AuthController` | Authenticated | Any Active User | Returns current user details and platform roles |
| `GET` | `/api/v1/auth/csrf` | `AuthController` | Public (PermitAll) | Anyone | Generates and issues CSRF cookie |
| `POST` | `/api/v1/auth/change-password` | `AuthController` | Authenticated | Any Active User | Allows user password change |
| **Workspace Utility Endpoints** | | | | | |
| `GET` | `/api/v1/workspace/default-location` | `WorkspaceController` | Authenticated | Any Active User | Safe directory location helper (non-project) |
| *Note* | `/api/v1/workspace/browse` & `/validate` | *NOT IMPLEMENTED* | N/A | N/A | Non-existent endpoints; directory browsing handled natively or via default-location |
| **Platform Administration: User Management (Stage 8E10)** | | | | | |
| `POST` | `/api/v1/admin/users` | `AdminUserController` | `ROLE_ADMIN` | Platform Admin | Provisions user with temporary password |
| `GET` | `/api/v1/admin/users` | `AdminUserController` | `ROLE_ADMIN` | Platform Admin | Paginated directory of platform users |
| `GET` | `/api/v1/admin/users/{id}` | `AdminUserController` | `ROLE_ADMIN` | Platform Admin | Inspects single user details & owned projects |
| `PATCH` | `/api/v1/admin/users/{id}/status` | `AdminUserController` | `ROLE_ADMIN` | Platform Admin | Updates account status (ACTIVE/SUSPENDED/DEACTIVATED) |
| `POST` | `/api/v1/admin/users/{id}/reset-password` | `AdminUserController` | `ROLE_ADMIN` | Platform Admin | Issues temporary password and resets password flag |
| `POST` | `/api/v1/admin/users/{id}/unlock` | `AdminUserController` | `ROLE_ADMIN` | Platform Admin | Resets failed login attempts and lockout |
| **Platform Administration: Project Governance (Stage 8E11)** | | | | | |
| `GET` | `/api/v1/admin/projects` | `AdminProjectController` | `ROLE_ADMIN` | Platform Admin | Global project registry with search, status filter, bounded pagination |
| `GET` | `/api/v1/admin/projects/{id}` | `AdminProjectController` | `ROLE_ADMIN` | Platform Admin | Project governance metadata inspection |
| `GET` | `/api/v1/admin/projects/{id}/members` | `AdminProjectController` | `ROLE_ADMIN` | Platform Admin | Project member list for transfer target selection |
| `POST` | `/api/v1/admin/projects/{id}/transfer-ownership` | `AdminProjectController` | `ROLE_ADMIN` | Platform Admin | Explicit ownership reassignment under pessimistic lock with transactional audit |



