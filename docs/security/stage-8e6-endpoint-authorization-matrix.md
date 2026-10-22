# OpenAutomate — Stage 8E6 Endpoint Authorization Matrix

> **Document Version**: 1.0  
> **Status**: Verified & Enforced  
> **Scope**: Stage 8E6 — Project-Level Authorization for Project Management, Test Cases, and Object Repository APIs

---

## 1. Overview of Stage 8E6 Enforcement

Stage 8E6 enforces project-level RBAC and tenant isolation across:
1. **Project Management APIs** (`ProjectController`, `ProjectService`, `ProjectImportService`, `WorkspaceController`)
2. **Test Case Authoring & Management APIs** (`TestCaseController`, `TestCaseService`, `TestCaseFilesystemService`)
3. **Object Repository APIs** (`ObjectRepositoryController`, `ObjectRepositoryService`, `ObjectRepositoryFilesystemService`)

### Architectural Safeguards
- **Dual-Layer Defense**: Authorization is checked at the REST controller boundary AND inside the service layer (`TestCaseService`, `ObjectRepositoryService`, `ProjectService`).
- **Server-Derived Identity**: The acting user is resolved server-side from `SecurityContextHolder` via `ProjectSecurityService.getCurrentUser()`. Client-supplied user IDs are rejected.
- **Fail-Closed Policy**: Accounts that are `SUSPENDED` or `DEACTIVATED` are rejected immediately with HTTP 403 Forbidden.
- **Platform Administrator Isolation**: Platform administrators (`ROLE_ADMIN`) do NOT silently bypass project tenancy; without active project membership in `project_memberships`, project access is rejected with HTTP 403 Forbidden.
- **Cross-Project IDOR Prevention**: Test cases and test objects are stored strictly within the project-specific workspace directory. Queries with mismatched resource IDs return HTTP 404 (or HTTP 400 on path traversal attempts), preventing resource enumeration or cross-project data leakage.
- **Pre-Side-Effect Evaluation**: Permission enforcement (`securityService.requirePermission(...)`) executes before any filesystem mutations, Git guarded operations, or database writes.

---

## 2. Stage 8E6 Endpoint Authorization Ledger

| HTTP Method | Path Pattern | Controller | Service | Required Permission | Allowed Roles | Nested Resource / IDOR Safeguards |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Project Management** | | | | | | |
| `GET` | `/api/v1/projects` | `ProjectController` | `ProjectService.listProjects()` | Authenticated | All active platform users | Filtered by `securityService.getAccessibleProjectIds()`: returns only projects where caller is an active member. |
| `POST` | `/api/v1/projects` | `ProjectController` | `ProjectService.createProject()` | Authenticated | Any active user | Derives `ownerId` server-side; registers project and creates authoritative `OWNER` membership. |
| `POST` | `/api/v1/projects/import/git` | `ProjectController` | `ProjectImportService.importFromGit()` | Authenticated | Any active user | Derives `ownerId` server-side; caller becomes authoritative `OWNER`. |
| `POST` | `/api/v1/projects/import/zip` | `ProjectController` | `ProjectImportService.importFromZip()` | Authenticated | Any active user | Derives `ownerId` server-side; caller becomes authoritative `OWNER`; Zip-slip defense. |
| `POST` | `/api/v1/projects/register-existing` | `ProjectController` | `ProjectImportService.registerExistingProject()` | Authenticated | Any active user | Derives `ownerId` server-side; caller becomes authoritative `OWNER`. |
| `POST` | `/api/v1/projects/import/inspect-destination` | `ProjectController` | `ProjectImportService.inspectDestination()` | Authenticated | Any active user | Verifies active user identity; strictly validates filesystem path within allowed workspaces. |
| `GET` | `/api/v1/projects/{id}` | `ProjectController` | `ProjectService.getProjectDetails()` | `PROJECT_READ` | **OWNER**, **MAINTAINER**, **VIEWER** | Enforces active project membership; non-members get 403; missing project returns 404. |
| `GET` | `/api/v1/projects/{id}/deletion-check` | `ProjectController` | `ProjectService.checkDeletion()` | `PROJECT_DELETE` | **OWNER only** | Enforces `PROJECT_DELETE`; non-owners (MAINTAINER, VIEWER, non-members) get 403. |
| `DELETE` | `/api/v1/projects/{id}` | `ProjectController` | `ProjectService.deleteProject()` | `PROJECT_DELETE` | **OWNER only** | Enforces `PROJECT_DELETE` before acquiring Git lock, deleting disk files, or unregistering DB record. |
| **Test Case Authoring** | | | | | | |
| `GET` | `/api/v1/projects/{projectId}/test-cases` | `TestCaseController` | `TestCaseService.listTestCases()` | `TEST_CASE_READ` | **OWNER**, **MAINTAINER**, **VIEWER** | Enforces `TEST_CASE_READ` at controller and service; returns only test cases inside project directory. |
| `GET` | `/api/v1/projects/{projectId}/test-cases/{testCaseId}` | `TestCaseController` | `TestCaseService.getTestCase()` | `TEST_CASE_READ` | **OWNER**, **MAINTAINER**, **VIEWER** | Enforces `TEST_CASE_READ`; reads strictly from `projectPath/tests/{testCaseId}.yaml`; 404 if missing or belongs to another project. |
| `POST` | `/api/v1/projects/{projectId}/test-cases` | `TestCaseController` | `TestCaseService.createTestCase()` | `TEST_CASE_WRITE` | **OWNER**, **MAINTAINER** | Enforces `TEST_CASE_WRITE` before filesystem write and Git guarded mutation; VIEWER gets 403. |
| `PUT` | `/api/v1/projects/{projectId}/test-cases/{testCaseId}` | `TestCaseController` | `TestCaseService.updateTestCase()` | `TEST_CASE_WRITE` | **OWNER**, **MAINTAINER** | Enforces `TEST_CASE_WRITE` before mutating; verifies resource exists in target project; optimistic lock check. |
| `DELETE` | `/api/v1/projects/{projectId}/test-cases/{testCaseId}` | `TestCaseController` | `TestCaseService.deleteTestCase()` | `TEST_CASE_WRITE` | **OWNER**, **MAINTAINER** | Enforces `TEST_CASE_WRITE` before deleting; verifies resource exists in target project; optimistic lock check. |
| `POST` | `/api/v1/projects/{projectId}/test-cases/{testCaseId}/duplicate` | `TestCaseController` | `TestCaseService.duplicateTestCase()` | `TEST_CASE_WRITE` | **OWNER**, **MAINTAINER** | Enforces `TEST_CASE_WRITE`; copies only within project workspace. |
| `POST` | `/api/v1/projects/{projectId}/test-cases/{testCaseId}/validate` | `TestCaseController` | `TestCaseService.validateTestCase()` | `TEST_CASE_WRITE` | **OWNER**, **MAINTAINER** | Enforces `TEST_CASE_WRITE`; references validated strictly against current project's Object Repository. |
| `POST` | `/api/v1/projects/{projectId}/test-cases/validate-draft` | `TestCaseController` | `TestCaseService.validateDraft()` | `TEST_CASE_WRITE` | **OWNER**, **MAINTAINER** | Enforces `TEST_CASE_WRITE`; references validated strictly against current project's Object Repository. |
| **Object Repository** | | | | | | |
| `GET` | `/api/v1/projects/{projectId}/objects` | `ObjectRepositoryController` | `ObjectRepositoryService.listObjects()` | `OBJECT_READ` | **OWNER**, **MAINTAINER**, **VIEWER** | Enforces `OBJECT_READ` at controller and service; returns only objects inside project directory. |
| `GET` | `/api/v1/projects/{projectId}/objects/{objectId}` | `ObjectRepositoryController` | `ObjectRepositoryService.getObject()` | `OBJECT_READ` | **OWNER**, **MAINTAINER**, **VIEWER** | Enforces `OBJECT_READ`; reads strictly from `projectPath/objects/{objectId}.yaml`; 404 if missing or in another project. |
| `POST` | `/api/v1/projects/{projectId}/objects` | `ObjectRepositoryController` | `ObjectRepositoryService.createObject()` | `OBJECT_WRITE` | **OWNER**, **MAINTAINER** | Enforces `OBJECT_WRITE` before filesystem write and Git guarded mutation; VIEWER gets 403. |
| `PUT` | `/api/v1/projects/{projectId}/objects/{objectId}` | `ObjectRepositoryController` | `ObjectRepositoryService.updateObject()` | `OBJECT_WRITE` | **OWNER**, **MAINTAINER** | Enforces `OBJECT_WRITE` before mutating; verifies resource exists in target project; optimistic lock check. |
| `DELETE` | `/api/v1/projects/{projectId}/objects/{objectId}` | `ObjectRepositoryController` | `ObjectRepositoryService.deleteObject()` | `OBJECT_WRITE` | **OWNER**, **MAINTAINER** | Enforces `OBJECT_WRITE` before deleting; verifies resource exists in target project; optimistic lock check. |
| **Workspace Utility** | | | | | | |
| `GET` | `/api/v1/workspace/default-location` | `WorkspaceController` | Configuration | Authenticated | Any active platform user | Returns configured filesystem root; no project data exposed. |

---

## 3. Explicitly Non-Implemented Endpoints (Reserved / Deferred)

To preserve strict architectural scope boundaries, the following endpoints remain intentionally non-implemented:
- `PUT /api/v1/projects/{projectId}`: Reserved for future stage. Project configuration is currently managed via `automate.yaml` and Git commits.
- `POST /api/v1/projects/{projectId}/executions/{executionId}/cancel`: Reserved for Stage 9 multi-worker execution.
- `GET /api/v1/workspace/browse` and `/workspace/validate`: Not implemented; filesystem access is controlled via `default-location` and server-side path safety validators.
