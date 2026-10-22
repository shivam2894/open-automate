# OpenAutomate — Stage 8E5 Project-Level Permission Matrix & Authorization Policy

> **Document Version**: 1.0  
> **Status**: Approved & Authoritative  
> **Scope**: Stage 8E5 — Project-Level RBAC and Resource Authorization

---

## 1. Dual Authorization Dimensions

OpenAutomate decouples platform-level privileges from project-level access control:

1. **Platform Roles**:
   - `ROLE_ADMIN`: Platform administration (user account lifecycle, platform-wide audit log inspection).
   - `ROLE_USER`: Standard authenticated platform user.
   - **Policy**: Platform roles do **NOT** grant implicit membership or bypass project isolation. An administrator who is not a member of a project cannot read, modify, execute, or delete that project or its resources.
2. **Project Roles**:
   - `OWNER`: Project creator or designated owner. Complete administrative, membership, credential, and destructive authority.
   - `MAINTAINER`: Test automation engineer / team member. Full authoring, execution, Spy, Recorder, and standard Git collaboration authority.
   - `VIEWER`: Read-only stakeholder. Can inspect definitions, execution history, artifacts, reports, and Git history without mutating any state or triggering executions.

---

## 2. Explicit Permission Enum: `ProjectPermission`

The following strongly typed permissions are defined in `com.openautomate.model.auth.ProjectPermission`:

| Permission | Description | Allowed Roles |
| :--- | :--- | :--- |
| `PROJECT_READ` | View project metadata, filesystem configuration, summary | **OWNER**, **MAINTAINER**, **VIEWER** |
| `PROJECT_UPDATE` | *Reserved*: Update project name, description, settings (intentionally reserved permission; no active HTTP endpoint in Stage 8E5; descriptor managed via Git/automate.yaml) | **OWNER**, **MAINTAINER** |
| `PROJECT_DELETE` | Delete project registration, inspect deletion safety check, and optionally delete files from disk | **OWNER** |
| `MEMBER_READ` | View project members and their assigned roles | **OWNER**, **MAINTAINER**, **VIEWER** |
| `MEMBER_MANAGE` | Add new members, update existing member roles, remove members | **OWNER** |
| `OWNERSHIP_TRANSFER` | Atomically transfer project ownership to another active member | **OWNER** |
| `OBJECT_READ` | List and inspect test objects in the Object Repository | **OWNER**, **MAINTAINER**, **VIEWER** |
| `OBJECT_WRITE` | Create, update, or delete test objects in the Object Repository | **OWNER**, **MAINTAINER** |
| `TEST_CASE_READ` | List and inspect test cases and test step definitions | **OWNER**, **MAINTAINER**, **VIEWER** |
| `TEST_CASE_WRITE` | Create, update, validate, or delete test cases | **OWNER**, **MAINTAINER** |
| `TEST_SUITE_READ` | List and inspect test suites, suite definitions, and suite execution status | **OWNER**, **MAINTAINER**, **VIEWER** |
| `TEST_SUITE_WRITE` | Create, update, validate, or delete test suites | **OWNER**, **MAINTAINER** |
| `TEST_EXECUTE` | Trigger test case executions, suite executions, or cancel active executions | **OWNER**, **MAINTAINER** |
| `EXECUTION_READ` | View execution history, step results, locator attempts, JSON/HTML reports | **OWNER**, **MAINTAINER**, **VIEWER** |
| `ARTIFACT_READ` | Download screenshots, trace files, and inspect artifact metadata | **OWNER**, **MAINTAINER**, **VIEWER** |
| `GIT_READ` | View Git status, history, revisions, commits, diffs, branches, remotes, conflicts | **OWNER**, **MAINTAINER**, **VIEWER** |
| `GIT_WRITE` | Create branches, checkout branches, pull, push, resolve/abort conflicts | **OWNER**, **MAINTAINER** |
| `GIT_DESTRUCTIVE` | Delete Git branches, revert commits, restore definitions to historical commits | **OWNER** |
| `GIT_CREDENTIAL_MANAGE`| View, configure, and delete project-scoped Git remote credentials | **OWNER** |
| `SPY_USE` | Start Web Spy sessions, navigate, inspect elements, test locators, save objects | **OWNER**, **MAINTAINER** |
| `RECORDER_USE` | Start Web Recorder sessions, capture actions, pause/resume, save test cases | **OWNER**, **MAINTAINER** |

---

## 3. Project Role Permission Matrix

| Operation Category | Specific Operation | OWNER | MAINTAINER | VIEWER | Required Permission |
| :--- | :--- | :---: | :---: | :---: | :--- |
| **Project Lifecycle** | View project metadata & details | ✅ | ✅ | ✅ | `PROJECT_READ` |
| | Check deletion safety | ✅ | ❌ | ❌ | `PROJECT_DELETE` |
| | Update project metadata | ✅ | ✅ | ❌ | `PROJECT_UPDATE` *(Reserved: no HTTP endpoint in Stage 8E5)* |
| | Delete project (registry/disk) | ✅ | ❌ | ❌ | `PROJECT_DELETE` |
| **Membership & Access** | List project members | ✅ | ✅ | ✅ | `MEMBER_READ` |
| | Add member to project | ✅ | ❌ | ❌ | `MEMBER_MANAGE` |
| | Update member role | ✅ | ❌ | ❌ | `MEMBER_MANAGE` |
| | Remove member from project | ✅ | ❌ | ❌ | `MEMBER_MANAGE` |
| | Transfer project ownership | ✅ | ❌ | ❌ | `OWNERSHIP_TRANSFER` |
| **Object Repository** | View/list test objects | ✅ | ✅ | ✅ | `OBJECT_READ` |
| | Create/update/delete test objects | ✅ | ✅ | ❌ | `OBJECT_WRITE` |
| **Test Cases** | View/list test cases | ✅ | ✅ | ✅ | `TEST_CASE_READ` |
| | Create/update/delete test cases | ✅ | ✅ | ❌ | `TEST_CASE_WRITE` |
| | Validate test cases offline | ✅ | ✅ | ❌ | `TEST_CASE_WRITE` |
| **Test Suites** | View/list test suites | ✅ | ✅ | ✅ | `TEST_SUITE_READ` |
| | Create/update/delete test suites | ✅ | ✅ | ❌ | `TEST_SUITE_WRITE` |
| | Validate test suites offline | ✅ | ✅ | ❌ | `TEST_SUITE_WRITE` |
| **Execution** | Execute test case | ✅ | ✅ | ❌ | `TEST_EXECUTE` |
| | Execute test suite | ✅ | ✅ | ❌ | `TEST_EXECUTE` |
| | Cancel active suite execution | ✅ | ✅ | ❌ | `TEST_EXECUTE` |
| | View execution history & results | ✅ | ✅ | ✅ | `EXECUTION_READ` |
| | Export JSON & HTML reports | ✅ | ✅ | ✅ | `EXECUTION_READ` |
| | View/download screenshots & traces | ✅ | ✅ | ✅ | `ARTIFACT_READ` |
| **Web Spy** | Start, inspect, save spied objects | ✅ | ✅ | ❌ | `SPY_USE` |
| **Web Recorder** | Start, capture, save recorded steps | ✅ | ✅ | ❌ | `RECORDER_USE` |
| **Git Collaboration** | View status, history, diff, branches | ✅ | ✅ | ✅ | `GIT_READ` |
| | Create branch, checkout, pull, push | ✅ | ✅ | ❌ | `GIT_WRITE` |
| | Revert commit, restore revision | ✅ | ❌ | ❌ | `GIT_DESTRUCTIVE` |
| | Delete branch | ✅ | ❌ | ❌ | `GIT_DESTRUCTIVE` |
| | View/save/delete Git credentials | ✅ | ❌ | ❌ | `GIT_CREDENTIAL_MANAGE` |

---

## 4. Ownership Invariants & Safeguards

1. **Mandatory Ownership**: Every project in PostgreSQL must have an authoritative `owner_id UUID NOT NULL REFERENCES users(id)` and a corresponding `OWNER` membership in `project_memberships`.
2. **Last Owner Protection**: A project must have at least one active `OWNER`. A membership operation cannot demote or remove the last owner of a project.
3. **Recipient-Membership Policy for Ownership Transfer**: Project ownership can only be transferred to an active user who is already an existing member of the project. Attempts to transfer ownership to non-members are rejected with HTTP 400 Bad Request.
4. **Atomic Ownership Transfer with Pessimistic Locking**: Ownership transfer executes under a PostgreSQL pessimistic row lock (`SELECT ... FOR UPDATE` via `findByIdForUpdate` on `projects`). It atomically updates `projects.owner_id`, promotes the recipient's membership to `OWNER`, and demotes the outgoing owner to `MAINTAINER` within a single database transaction.
5. **Membership Self-Removal Policy**:
   - `MAINTAINER` and `VIEWER` members can self-remove (`DELETE /api/v1/projects/{projectId}/members/{membershipId}`) without possessing `MEMBER_MANAGE` permission.
   - A sole `OWNER` cannot self-remove under any circumstances (`Cannot remove the last owner of the project`).
   - The primary project owner (`projects.owner_id`) cannot self-remove without first transferring primary ownership to another active member.
   - Non-members attempting to invoke membership removal receive HTTP 403 Forbidden.
6. **Active Account Requirement**: Membership can only be granted to accounts with `status = ACTIVE`. Deactivated or suspended accounts cannot be added to projects or receive transferred ownership.
7. **Pessimistic Concurrency Serialization**: Role updates, removals, and ownership transfers acquire pessimistic row locks (`findByIdForUpdate`) on `ProjectEntity` to guarantee that concurrent requests cannot demote/remove the last owner or leave the project in an ownerless or corrupt state.
8. **Suite Execution Cancellation Status**: The `TEST_EXECUTE` permission encompasses execution cancellation, reflected in the `SuiteExecutionStatus.CANCELLED` lifecycle model. (A dedicated REST cancel endpoint is scheduled alongside Stage 9 multi-worker execution).
9. **Fail-Closed Access**: If a user is not an active member of a project, any request targeting that project is rejected with HTTP 403 Forbidden.

