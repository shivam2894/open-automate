# OpenAutomate Browser Extension — Phase E5 Planning and Readiness Assessment
## Browser Extension REST Synchronization, Authentication Verification, and Object Repository Persistence

**Document Status:** Complete & Verified Planning Specification  
**Date:** October 29, 2026  
**Project:** OpenAutomate  
**Phase:** E5 — REST Synchronization, Authentication & Object Repository Persistence  
**Sub-Phases Proposed:** E5A (Object Repository Synchronization) & E5B (Recorded Test-Case Synchronization)  
**Readiness Verdict:** **READY WITH CONDITIONS**  
**Implementation Authorization:** **AWAITING USER AUTHORIZATION (PLANNING ONLY)**

---

## 1. Executive Summary

Phase E5 transitions OpenAutomate's browser extension from client-side capture and local staging (completed and verified in Phases E1 through E4-R1) to durable, authenticated, project-scoped server persistence.

This planning document establishes the authoritative technical architecture, API contract specifications, credential and authentication evaluations, failure semantics, test strategies, and file-level implementation roadmap for **Phase E5A: Object Repository Synchronization**. It also formally decouples **Phase E5B: Recorded Test-Case Synchronization** into a separately authorized work package.

### Scope Summary
- **Primary Goal (E5A)**: Enable users to persist locally staged Object Spy test objects directly into the Git-backed YAML Object Repository (`<projectId>/objects/<id>.yaml`) of the active project via OpenAutomate's existing REST API (`POST /api/v1/projects/{projectId}/objects`).
- **Single-Owner Persistence Architecture**: The authenticated React WebApp (via `client.ts` and `useExtensionBridge.ts`) owns the save dispatch and lifecycle state, leveraging the user's active session (`JSESSIONID`) and CSRF token (`XSRF-TOKEN`). The browser extension remains credential-free, eliminating secret exposure and cross-origin authentication complexity.
- **Strict Boundaries**: Zero backend schema migrations, zero changes to Playwright execution semantics, zero duplicate endpoints, and zero unauthenticated paths.

### Readiness Verdict
```
========================================================================================
                 FINAL PHASE E5 READINESS ASSESSMENT VERDICT:
                           READY WITH CONDITIONS
========================================================================================
```
The codebase, backend REST APIs, frontend API client, and security layers are fully prepared to support E5A without architectural friction. Three non-blocking conditions must be observed during implementation:
1. **Condition 1 (Contract Normalization)**: The frontend DTO mapper must normalize `TEST_ID` locator values from CSS attribute selectors (`[data-qa="btn"]`) to bare test-ID strings (`btn`) before transmission to match `PlaywrightLocatorResolver`.
2. **Condition 2 (Single-Owner Governance)**: The React WebApp must remain the sole executor of REST calls; the extension background worker must not be granted `cookies` or PAT secrets.
3. **Condition 3 (Subphase Decoupling)**: Recorded Test-Case synchronization (E5B) must not be intermingled with Object Repository synchronization (E5A).

---

## 2. Current Architecture and Verified Baseline

### 2.1 Git Working-Tree Baseline
- **Active Branch**: `main`
- **HEAD Commit**: `560a1cc` (*"Application Log Viewer added"*)
- **Baseline Integrity**: Zero application code or test regressions introduced. Existing untracked files (`extension/`, new test suites, documentation) preserved intact. No Git commits, rebases, or pushes executed.

### 2.2 Subsystem Status
- **Backend**: Spring Boot 3.3.5 running on Java 17. Operational PostgreSQL persistence (Flyway `V12`), Git-backed definitions (Eclipse JGit), and centralized RBAC (`ProjectSecurityService`).
- **Frontend**: React 18, TypeScript, Vite 5, Tailwind CSS. Centralized API client with automatic CSRF header injection (`authFetch`).
- **Browser Extension**: Manifest V3 extension with Vite build (`dist/openautomate-extension.zip`). E1 scaffold, E2 pairing, E3 recorder agent, E4 Object Spy, and E4-R1 locator engine verified (113 automated unit tests passing).

---

## 3. Relevant E4 Decisions and Boundaries

Phase E4 and E4-R1 established strict architectural boundaries that govern Phase E5:

1. **Local-Only Staging**:
   - Element inspection in `spy-agent.ts` extracts metadata and generates 8-strategy locator candidates.
   - Elements are communicated to the WebApp via `SPY_ELEMENT_SELECTED`.
   - In `useExtensionBridge.ts`, captured elements are staged in `sessionStorage` under `openautomate_staged_objects_<projectId>` with initial status `'STAGED_LOCAL'`.
   - No REST calls or backend writes were permitted in Phase E4.
2. **E4-R1 Defect Resolutions Inherited**:
   - `SW-01`: Message origin validation prevents unauthorized web tabs from injecting spy data.
   - `SW-02`: Mutual exclusion prevents concurrent Recording and Object Spy sessions.
   - `LOC-01` through `LOC-05`: Strategy-aware DOM text matching, alternative test-ID attributes (`data-qa`, `data-cy`, `data-test`), non-short-circuiting label uniqueness, implicit ARIA roles, and hierarchical `nth-of-type` CSS paths.
   - `STG-01`: Project-scoped staging isolation in `sessionStorage` preventing cross-project object bleed during SPA route navigation.
   - `SW-04`: Background service-worker thread defense-in-depth sanitization of sensitive values (`[REDACTED]`).

---

## 4. Exact Existing Backend API Contract (Analysis A)

The backend Object Repository implementation was verified through direct inspection of `ObjectRepositoryController.java`, `CreateTestObjectRequest.java`, `TestObjectLocatorDto.java`, `ObjectRepositoryService.java`, and `GlobalExceptionHandler.java`.

### 4.1 Endpoint Specification
- **Method**: `POST`
- **Path**: `/api/v1/projects/{projectId}/objects`
- **Path Parameter**: `projectId` (`String`, UUID or project identifier)
- **Consumes**: `application/json`
- **Produces**: `application/json`
- **Required Header (Session Auth)**: `X-XSRF-TOKEN: <token>` (derived from `XSRF-TOKEN` cookie)
- **Required Header (PAT Auth)**: `Authorization: Bearer oat_p_<keyId>_<secret>`
- **Response Status**: `201 Created`
- **Response Header**: `ETag: <gitHeadSha>` (when Git repository is initialized)

### 4.2 Request Body: `CreateTestObjectRequest`
```json
{
  "name": "Submit_Button",
  "description": "Primary submission button on checkout form",
  "category": "Checkout",
  "locators": [
    {
      "id": null,
      "strategy": "TEST_ID",
      "value": "submit-btn",
      "priority": 1,
      "enabled": true,
      "exact": false
    },
    {
      "id": null,
      "strategy": "ROLE",
      "value": "button[name=\"Submit Order\"]",
      "priority": 2,
      "enabled": true,
      "exact": true
    },
    {
      "id": null,
      "strategy": "CSS",
      "value": "button.btn-primary[type=\"submit\"]",
      "priority": 3,
      "enabled": true,
      "exact": null
    }
  ]
}
```

### 4.3 Validation Constraints & Limits
| Field | Type | Required | Constraints |
| :--- | :--- | :--- | :--- |
| `name` | String | **Yes** | `@NotBlank`, `@Size(min=1, max=64)`. Pattern: `^[a-zA-Z0-9_-][a-zA-Z0-9_ -]{0,63}$` (alphanumeric, hyphens, underscores, spaces; cannot start with a space). |
| `description` | String | No | `@Size(max=500)` characters. |
| `category` | String | No | `@Size(max=64)` characters. |
| `locators` | List | **Yes** | `@NotEmpty` (at least 1 locator required). Each element must be `@Valid`. |
| `locators[].strategy`| Enum | **Yes** | `@NotNull`. Must be one of 8 canonical `LocatorStrategy` enum values. |
| `locators[].value` | String | **Yes** | `@NotBlank`. Trimmed length $\ge 1$. |
| `locators[].priority`| int | **Yes** | `@Positive` ($\ge 1$). Default: `1`. |
| `locators[].enabled` | boolean| No | Default: `true`. |
| `locators[].exact` | Boolean| No | Optional boolean modifier (used by `ROLE`, `LABEL`, `TEXT`). |

### 4.4 Canonical Locator Strategies & Compatibility
The backend defines 8 enum values in `com.openautomate.model.LocatorStrategy`:
1. `TEST_ID`: Test ID attribute (`data-testid`, `data-test`, `data-qa`, `data-cy`, etc.).
2. `ROLE`: Accessibility role with optional accessible name (e.g. `button[name="Submit"]`).
3. `LABEL`: Associated `<label>` text.
4. `PLACEHOLDER`: `<input>` placeholder text.
5. `TEXT`: Inner text.
6. `ALT_TEXT`: Image alt attribute.
7. `CSS`: Standard CSS selector.
8. `XPATH`: XPath 1.0 expression.

#### Critical Contract Normalization Insight (Condition 1)
In `PlaywrightLocatorResolver.java` (lines 149–154), the backend execution engine processes `TEST_ID` as:
```java
case TEST_ID:
    String escapedVal = escapeCssValue(value);
    return page.locator(String.format(
        "[data-testid='%s'], [data-test='%s'], [data-test-id='%s'], [data-automation-id='%s'], [data-qa='%s'], [data-cy='%s']",
        escapedVal, escapedVal, escapedVal, escapedVal, escapedVal, escapedVal
    ));
```
Because the resolver automatically wraps the value in multi-attribute brackets, the backend requires a **bare identifier string** (e.g. `"submit-btn"`). If the frontend sends `"[data-qa=\"submit-btn\"]"`, the resolver produces `"[data-testid='[data-qa=\"submit-btn\"]']"`, causing execution failures.  
**Resolution**: The E5A frontend DTO mapper (`mapStagedObjectToCreateRequest`) must extract the bare token `meta.testId` or strip enclosing `[attr="..."]` syntax when mapping to strategy `TEST_ID`.

### 4.5 Service & Persistence Flow
1. **Authorization**: `securityService.requirePermission(projectId, ProjectPermission.OBJECT_WRITE)` verifies that the authenticated caller has `OWNER` or `MAINTAINER` role on `projectId`. Throws `AccessDeniedException` (403) or `ProjectNotFoundException` (404).
2. **Duplicate Detection**: `ObjectRepositoryService.createObject` reads all existing objects in `<projectPath>/objects/` and performs a case-insensitive name check:
   ```java
   boolean nameExists = existingObjects.stream()
       .anyMatch(obj -> obj.getName().equalsIgnoreCase(trimmedName));
   if (nameExists) throw new TestObjectConflictException("An object named '" + trimmedName + "' already exists in this project");
   ```
   Throws `TestObjectConflictException` mapped to HTTP `409 Conflict`.
3. **Locator Sorting & Normalization**: Validates locators and sorts them by `priority` ascending.
4. **Git-Guarded Mutation**: Assigns a new `UUID.randomUUID().toString()`, serializes to YAML (`objects/<objectId>.yaml`), and commits the change to the project's Git repository via `gitRepositoryService.executeGuardedMutation`.
5. **Response**: Returns `201 Created` with `TestObjectResponse` containing `schemaVersion: "1.0"`, `id`, `name`, `description`, `category`, `locators`, `createdAt`, and `updatedAt`.

---

## 5. Authentication & Credential Handling (Analysis B)

### 5.1 Comprehensive Authentication Comparison

| Evaluation Criterion | Option 1: Stateful Session Auth (`JSESSIONID` + `XSRF-TOKEN`) | Option 2: Personal Access Token (`Authorization: Bearer oat_p_...`) |
| :--- | :--- | :--- |
| **Primary Location of Execution** | **React WebApp (`client.ts`)** | Background Service Worker (`api-client.ts`) |
| **Credential Material** | HTTP-only `JSESSIONID` + Readable `XSRF-TOKEN` cookie | Sensitive plaintext token string (`oat_p_...`) |
| **Storage Mechanism** | Standard browser cookie jar (managed by browser) | `chrome.storage.local` in extension storage |
| **Extension Credential Exposure** | **Zero**. Extension never handles, reads, or stores cookies. | **High**. Raw secret stored in extension sandbox. |
| **CSRF Requirement** | Mandatory `X-XSRF-TOKEN` header on mutating requests. Supported natively by `authFetch`. | Exempt from CSRF (per `SecurityConfig:121-124`). |
| **User Experience** | **Seamless**. User is already logged into the web application. Saving is 1-click. | **High friction**. User must navigate to Settings $\rightarrow$ PAT $\rightarrow$ Generate $\rightarrow$ Copy $\rightarrow$ Open Popup $\rightarrow$ Paste. |
| **Session Lifetime & Expiration** | Bound to user web session (12-hr absolute max, revoked on logout). | Up to 90 days or non-expiring. Revocation requires manual admin/user action. |
| **Cross-Origin Host Permissions** | None required. Request is same-origin or proxied. | Extension requires `host_permissions: ["<all_urls>"]` or backend URL pattern. |
| **Implementation Complexity** | **Low**. 95% of client infrastructure already exists in `client.ts`. | **High**. Requires new extension REST client, storage, popup UI, and token management. |
| **Target Page Exfiltration Risk** | **Zero**. Target website cannot access WebApp cookies. | Moderate. Malicious script exploiting service worker port could probe storage. |

### 5.2 Recommendation: Option 1 (Stateful Session Auth via WebApp)
**Option 1 is decisively recommended for Phase E5A.**

Grounding:
1. The user inspecting elements with Object Spy is actively working in the OpenAutomate web application where the Spy was launched.
2. The React web app already possesses an active session, an authenticated user principal, and an authoritative `activeProjectId`.
3. `frontend/src/api/client.ts` already provides `objectsApi.createObject(projectId, payload)` with `authFetch`, which automatically handles cookie credentials, reads `XSRF-TOKEN`, sets `X-XSRF-TOKEN`, and parses `ApiClientError`.
4. Storing PAT tokens inside the extension background worker introduces unnecessary security risk, credential synchronization bugs, and user friction without providing any architectural benefit for in-browser interactive testing.

---

## 6. Pairing, Trust, and Authorization Boundaries (Analysis C)

Phase E5 must maintain strict separation between three distinct security concepts:

```
+-----------------------------------------------------------------------------------+
| 1. EXTENSION-TO-WEBAPP PAIRING (Local IPC Handshake)                              |
|    - Bound to trusted origin (e.g. http://localhost:5173).                        |
|    - Guarantees extension only sends element captures to verified OpenAutomate.   |
|    - DOES NOT authenticate the user or authorize backend operations.              |
+-----------------------------------------------------------------------------------+
                                         |
                                         v
+-----------------------------------------------------------------------------------+
| 2. BACKEND AUTHENTICATION (Spring Security)                                       |
|    - Enforced by SessionLifetimeFilter, AccountStatusFilter, and DaoAuthProvider. |
|    - Validates caller identity via JSESSIONID (or Bearer PAT).                    |
|    - Rejects unauthenticated callers with 401 Unauthorized.                       |
+-----------------------------------------------------------------------------------+
                                         |
                                         v
+-----------------------------------------------------------------------------------+
| 3. PROJECT-LEVEL AUTHORIZATION (ProjectSecurityService)                           |
|    - Evaluates project membership in PostgreSQL (project_memberships).            |
|    - Enforces OBJECT_WRITE permission (OWNER or MAINTAINER only).                 |
|    - Rejects non-members or VIEWERS with 403 Forbidden.                           |
+-----------------------------------------------------------------------------------+
```

### Mandatory Security Invariants
1. **Pairing is Not Authorization**: A paired extension cannot write to any project unless the browser session is authenticated as a user with `OBJECT_WRITE` on that specific `projectId`.
2. **Independent Server Enforcement**: The backend evaluates `securityService.requirePermission(projectId, ProjectPermission.OBJECT_WRITE)` independently on every `POST` request. Frontend claims of pairing or project ID are never trusted without server-side verification.
3. **No Credential Transmission to Inspected Tabs**: The extension content scripts (`spy-agent.ts`, `spy-hud.ts`) injected into external target pages (e.g. `saucedemo.com`) never receive session tokens, PATs, or CSRF tokens. All messages to the background worker contain only DOM metadata and locator strings.
4. **Project Isolation**: If the user switches projects in the React web app, `activeProjectId` changes. The backend enforces that the target `projectId` in the URL matches the user's project permissions.

---

## 7. Object Lifecycle and Failure Semantics (Analysis D)

### 7.1 Proposed Staged Object State Machine
```
[ CAPTURED IN DOM ]
        |
        v
  STAGED_LOCAL  <---------------------------------------------+
        |                                                     |
        | (User clicks "Save to Project")                     | (Preserve object for retry)
        v                                                     |
   PERSISTING   ----------------------------------------------+
        |       (On: 400 Validation, 401 Auth, 403 Forbidden, |
        |        409 Conflict, or Network Timeout)            |
        v (On: 201 Created)                                   |
   PERSISTED                                                  |
        |                                                     |
        +---> [ Transferred to Object Repository & removed    |
                from pending staged list ]                    |
```

### 7.2 Failure Handling Matrix
| Failure Scenario | HTTP Status | Cause | UI & Object Behavior | Recovery Action |
| :--- | :--- | :--- | :--- | :--- |
| **Validation Failure** | `400 Bad Request` | Invalid name pattern, blank locator value, name $>64$ chars. | Status reverts to `STAGED_LOCAL`. Staged object is preserved. Error message displayed under the card. | User edits object name or locators directly in staging review card and clicks Save again. |
| **Authentication Expired** | `401 Unauthorized` | Session timed out ($>12$ hours) or user logged out. | Status reverts to `STAGED_LOCAL`. Staged object is preserved in `sessionStorage`. Login modal opens. | User re-authenticates. Staged object remains intact; user clicks Save again. |
| **Authorization Denied** | `403 Forbidden` | User is a `VIEWER` or not a member of the project. | Status reverts to `STAGED_LOCAL`. Staged object is preserved. Banner: *"Permission denied: OBJECT_WRITE required"*. | User switches to a project where they have write permissions or requests role upgrade. |
| **Duplicate Name Conflict** | `409 Conflict` | An object with the same name already exists in this project. | Status reverts to `STAGED_LOCAL`. Staged object is preserved. Banner: *"Object named '...' already exists"*. | User renames the object in the staging card (e.g. appending `_v2`) and re-saves. |
| **Network Failure / Timeout** | `0` or Network Error | Network disconnected, server restarting, or timeout. | Status reverts to `STAGED_LOCAL`. Staged object is preserved. Banner: *"Network failure. Server unreachable"*. | User checks connectivity and retries. |
| **Ambiguous Outcome** | Network Timeout | Server may have committed Git write before response was lost. | Status reverts to `STAGED_LOCAL`. Staged object is preserved. | User clicks Retry. If already saved, backend returns 409 Conflict with clear message, preventing data loss. |

### 7.3 Concurrency & Double-Click Prevention
- When Save is clicked, `isPersisting` is set to `true` for that object ID.
- The Save button is disabled and displays a spinning loader (`Loader2`).
- Other staged object save buttons remain accessible, but concurrent saves to the same project are executed sequentially or safely isolated by backend JGit concurrency locks (`ProjectConcurrencyLockService`).

---

## 8. E5A vs. E5B Scope Reconciliation

The master extension roadmap (`browser-extension-recorder-and-spy-planning.md`) references both Object Repository persistence and Test Case creation under Phase E5. To maintain strict engineering governance and prevent regression of Stage 6 recorder verification, Phase E5 is explicitly decomposed into two sequential, separately authorized subphases:

```
+---------------------------------------------------------------------------------+
| PHASE E5A: Object Repository REST Synchronization & Persistence (CURRENT SCOPE)  |
| - Scope: Object Spy captured elements staged in React sessionStorage.           |
| - Target API: POST /api/v1/projects/{projectId}/objects                         |
| - Target Artifact: <projectId>/objects/<id>.yaml (Git-backed)                   |
| - Complexity: Low/Medium (maps single element with 8 locators).                 |
| - Zero impact on test case runner or recorder state machine.                   |
+---------------------------------------------------------------------------------+
                                         |
                                         v
+---------------------------------------------------------------------------------+
| PHASE E5B: Recorded Test-Case Synchronization (SEPARATE FUTURE WORK PACKAGE)    |
| - Scope: Multi-step browser recorder buffer (SessionBufferState).               |
| - Target API: POST /api/v1/projects/{projectId}/test-cases                      |
| - Target Artifact: <projectId>/tests/<id>.yaml + auto-generated object entries. |
| - Complexity: High (step coalescing, object deduplication, action translation). |
| - Requires separate authorization after E5A is complete and verified.          |
+---------------------------------------------------------------------------------+
```

### Recommendation
Execute Phase E5A exclusively. Phase E5B remains deferred and unauthorized.

---

## 9. Frontend & Extension Integration Architecture (Analysis E)

### 9.1 Data Flow: Capture to Persistence
```
[ Inspected Tab ]
       |
       | 1. User clicks DOM element
       v
[ spy-agent.ts ]
       |
       | 2. Computes candidates via locator-engine.ts
       | 3. Masks sensitive values ([REDACTED])
       v
[ service-worker.ts ]
       |
       | 4. Sanitizes sensitive data (SW-04)
       | 5. Relays to paired WebApp tab via chrome.tabs.sendMessage
       v
[ webapp-bridge.ts ]
       |
       | 6. Relays to window via exact-origin postMessage
       v
[ useExtensionBridge.ts ]
       |
       | 7. Receives SPY_ELEMENT_SELECTED
       | 8. User stages object -> stored in sessionStorage (STAGED_LOCAL)
       v
[ WebSpySection.tsx ]
       |
       | 9. User clicks "Save to Project" on Staged Object card
       | 10. Maps StagedTestObject -> CreateTestObjectPayload
       v
[ client.ts: objectsApi.createObject ]
       |
       | 11. Dispatches POST /api/v1/projects/{projectId}/objects
       |     Includes JSESSIONID cookie and X-XSRF-TOKEN header
       v
[ Spring Boot: ObjectRepositoryController ]
       |
       | 12. Enforces OBJECT_WRITE via ProjectSecurityService
       | 13. Commits objects/<id>.yaml via GitRepositoryService
       v
[ WebSpySection.tsx ]
       |
       | 14. Receives 201 Created (TestObjectResponse)
       | 15. Removes from staged list in sessionStorage
       | 16. Triggers onObjectSaved() -> refreshes Object Repository list
```

### 9.2 Key Component Responsibilities
- **`WebSpySection.tsx`**: Renders the "Locally Staged Objects" list. Adds an inline "Save to Project" button, an "Edit Name/Category" toggle, a loading indicator during persistence, and an error alert if the save fails.
- **`useExtensionBridge.ts`**: Exposes `persistStagedObject(id: string)` and `persistAllStagedObjects()`, which call `objectsApi.createObject`, handle status transitions, and update `sessionStorage`.
- **`client.ts`**: Reused without modification. `objectsApi.createObject(projectId, payload)` already exists and handles `authFetch` with CSRF tokens.

---

## 10. Automated Test Strategy (Analysis F)

### 10.1 Backend Test Plan
Existing test conventions (`MockMvc`, Spring Security test helpers) will be used to verify:
1. `POST /api/v1/projects/{projectId}/objects` returns `201 Created` with valid `CreateTestObjectRequest` and authenticated user with `MAINTAINER` role.
2. Returns `401 Unauthorized` when called without authentication.
3. Returns `403 Forbidden` when called by an authenticated user with `VIEWER` role (IDOR defense).
4. Returns `403 Forbidden` when called by an authenticated user who is not a member of `projectId`.
5. Returns `400 Bad Request` when object name violates regex or locator list is empty.
6. Returns `409 Conflict` when an object with the same name already exists in the project.
7. Verifies that `objects/<id>.yaml` is created on disk and committed to Git with the correct commit message.

### 10.2 Frontend Test Plan (`vitest`)
Dedicated frontend tests in `frontend/src/test/WebSpyExtensionPersistence.test.tsx`:
1. **Successful Save**: Mocks `objectsApi.createObject` resolving with `TestObjectResponse`. Verifies staged object is removed from `sessionStorage` and `onObjectSaved` is called.
2. **DTO Normalization**: Verifies that `TEST_ID` strategy value `"[data-qa=\"submit-btn\"]"` is normalized to `"submit-btn"` in the outgoing request payload.
3. **Validation Error (400)**: Mocks `objectsApi.createObject` rejecting with 400. Verifies staged object remains in `stagedObjects` and an inline error is displayed.
4. **Auth Error (401)**: Mocks 401 response. Verifies staged object is preserved and auth error prompt is displayed.
5. **Conflict Error (409)**: Mocks 409 response. Verifies staged object is preserved and conflict error is displayed.
6. **Network Failure**: Mocks network rejection. Verifies staged object is preserved and retry is possible.
7. **Button Double-Click Guard**: Simulates rapid double-click on Save button. Verifies `objectsApi.createObject` is called exactly once.
8. **Batch Save ("Save All")**: Staged list with 3 objects; verifies all 3 are persisted sequentially and cleared on completion.

### 10.3 Extension Test Plan
Existing 8 extension test suites (113 tests) must continue to pass without regression. Extension unit tests will verify that element selection messaging remains decoupled from persistence.

### 10.4 Execution Commands
```bash
# Backend verification
cd backend && ./mvnw test -Dtest=ObjectRepositoryControllerIntegrationTest,Stage8E7ControllerRbacSecurityTest

# Frontend verification
cd frontend && npx vitest run src/test/WebSpyExtensionPersistence.test.tsx

# Full regression suites
cd extension && npm test
cd frontend && npm test -- --run
cd frontend && npm run build
```

---

## 11. File-Level Implementation Plan (Analysis G)

### Work Package 0: Contract Verification & Baseline (WP0)
- **Task E5-T01**: Verify that `backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java` and `CreateTestObjectRequest.java` accept all 8 canonical locator strategies and validate constraints.
  - *Files*: `backend/src/main/java/com/openautomate/dto/CreateTestObjectRequest.java`, `backend/src/main/java/com/openautomate/dto/TestObjectLocatorDto.java`.
  - *Action*: Inspect and verify without code changes.

### Work Package 1: Frontend DTO Normalization & Helper (WP1)
- **Task E5-T02**: Implement `mapStagedObjectToCreatePayload` utility in `frontend/src/utils/objectMapper.ts` (new file).
  - *Files*: `frontend/src/utils/objectMapper.ts` (New).
  - *Action*: Maps `StagedTestObject` to `CreateTestObjectPayload`. Formats name, category, and description. Sorts locators by priority. Strips `[attr="val"]` wrapping for `TEST_ID` strategy to bare token.
  - *Dependencies*: None.
  - *Tests*: Unit test in `frontend/src/test/objectMapper.test.ts`.

### Work Package 2: Extension Bridge Hook Persistence Integration (WP2)
- **Task E5-T03**: Extend `useExtensionBridge.ts` with `persistStagedObject` and `persistAllStagedObjects` methods.
  - *Files*: `frontend/src/hooks/useExtensionBridge.ts`.
  - *Action*: Adds asynchronous persistence methods using `objectsApi.createObject(activeProjectId, payload)`. Tracks per-object `isSaving` state. Updates `sessionStorage` upon success or failure. Reverts to `STAGED_LOCAL` on error.
  - *Dependencies*: E5-T02.

### Work Package 3: WebSpySection UI Persistence Controls (WP3)
- **Task E5-T04**: Update `WebSpySection.tsx` locally staged objects list to render persistence controls.
  - *Files*: `frontend/src/components/spy/WebSpySection.tsx`.
  - *Action*:
    - Add "Save to Project" button to each staged object card in the review list.
    - Add "Save All Staged" batch button in the header.
    - Display inline loading spinner when persisting.
    - Display inline error banner if persistence fails.
    - Call `onObjectSaved()` prop when any object is successfully saved.
    - Provide inline edit button to modify object name or category prior to saving.
  - *Dependencies*: E5-T03.

### Work Package 4: Automated Testing & Verification (WP4)
- **Task E5-T05**: Write comprehensive frontend unit and integration tests.
  - *Files*: `frontend/src/test/WebSpyExtensionPersistence.test.tsx` (New).
  - *Action*: Test success, 400, 401, 403, 409, network timeout, double-click prevention, and batch save.
  - *Dependencies*: E5-T04.

### Work Package 5: Closure & Verification Report (WP5)
- **Task E5-T06**: Run all regression gates and produce closure report.
  - *Files*: `docs/project-context/browser-extension-phase-e5-implementation-and-closure-report.md` (New).

---

## 12. Risk Register & Mitigations (Analysis H)

| Risk ID | Description | Severity | Likelihood | Impact | Mitigation Strategy | Owner |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **RSK-E5-01** | `TEST_ID` locator selector mismatch causes Playwright execution failure. | High | High | High | Normalize `TEST_ID` value to bare attribute token in `objectMapper.ts` before dispatching REST call. | Frontend |
| **RSK-E5-02** | User session expires while staging objects, causing save failure and potential data loss. | High | Medium | Medium | Staged objects are stored in `sessionStorage` and never deleted on 401; user can log in and re-save without loss. | Frontend |
| **RSK-E5-03** | User with `VIEWER` role attempts to save, receiving 403 Forbidden. | Medium | Medium | Low | Display clear error explaining that `OBJECT_WRITE` permission is required; preserve staged object so user can switch projects. | Frontend |
| **RSK-E5-04** | Duplicate object name causes 409 Conflict. | Medium | High | Low | Catch 409 and display inline error *"Object named '...' already exists"*; allow inline rename and immediate retry. | Frontend |
| **RSK-E5-05** | Double-clicking Save button triggers duplicate concurrent requests. | Medium | High | Medium | Disable Save button and set `isPersisting: true` immediately upon click; backend Git lock prevents corruption. | Frontend |
| **RSK-E5-06** | Cross-project object bleed if user changes active project in SPA. | High | Low | High | Staged objects in `sessionStorage` are partitioned by `openautomate_staged_objects_<projectId>` (enforced in E4-R1 `STG-01`). | Frontend |
| **RSK-E5-07** | Network drop leaves client uncertain if object was created. | Medium | Low | Medium | Preserve staged object. On retry, if created, backend safely returns 409 Conflict without corrupting repository. | Frontend |

---

## 13. Acceptance Criteria & Quality Gates

Phase E5A will be declared complete when all of the following verifiable criteria are satisfied:

1. **Successful Persistence**: Clicking "Save to Project" on any locally staged object in `WebSpySection.tsx` persists the object to `<projectId>/objects/<id>.yaml` via `POST /api/v1/projects/{projectId}/objects`.
2. **Repository Refresh**: Upon successful save, the Object Repository table refreshes automatically (`onObjectSaved()`) and displays the newly saved object.
3. **Staged List Cleanup**: Persisted objects are removed from `sessionStorage` staged objects list; remaining unpersisted objects stay intact.
4. **Data Preservation on Error**: If a save fails (400, 401, 403, 409, or network timeout), the staged object is **never lost or discarded**. The card displays the specific error and remains editable.
5. **Locator Fidelity**: All 8 canonical locator strategies can be saved and accurately resolved by `PlaywrightLocatorResolver`. Specifically, `TEST_ID` values are saved as bare tokens.
6. **Project Isolation**: Staged objects cannot be saved to unauthorized projects or bleed across project boundaries.
7. **Regression Protection**: Zero failures across backend tests (`mvn test`), frontend tests (`vitest run`), and extension tests (113 tests). Zero TypeScript or build errors.

---

## 14. Dependencies and Unresolved Decisions

### Dependencies
- **Phase E4-R1**: Complete and verified (closure report in `docs/project-context/browser-extension-phase-e4-r1-remediation-and-verification-report.md`).
- **PostgreSQL & Flyway Schema**: Operational at Flyway `V12`. No schema changes required for E5A.
- **Git Operational Layer**: `GitRepositoryService` operational.

### Unresolved Decisions Requiring Explicit User Direction
1. **Single-Owner WebApp Architecture**: Does the user approve having the React WebApp own the REST call via `JSESSIONID` / `XSRF-TOKEN` (as strongly recommended in Section 5), keeping the extension service worker completely free of user credentials?
2. **Subphase Decoupling**: Does the user approve implementing Phase E5A (Object Repository synchronization) first, while keeping Phase E5B (Recorded Test-Case synchronization) deferred as a separate subsequent work package?

---

## 15. Readiness Verdict & Authorization Boundary

### Final Verdict: `READY WITH CONDITIONS`

**Criteria Satisfied**:
- Complete end-to-end trace from element inspection to Git-backed YAML persistence verified in source code.
- Existing REST endpoints (`POST /api/v1/projects/{projectId}/objects`) and client methods (`objectsApi.createObject`) are fully operational.
- Security and authorization boundaries rigorously analyzed.
- Full task breakdown, test plan, and risk register documented.

**Non-Blocking Conditions**:
- User must approve the single-owner WebApp architecture (Option 1).
- User must approve decoupling E5A and E5B.
- DTO normalization for `TEST_ID` must be included in Task E5-T02.

```
========================================================================================
                              AUTHORIZATION BOUNDARY
  Phase E5 implementation has NOT been started.
  No source files, tests, build configurations, or dependencies have been modified.
  This document is a planning specification awaiting explicit user authorization.
========================================================================================
```

---

## 16. Sources Inspected

### Backend Java Source Code
- `backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java` (lines 1–116)
- `backend/src/main/java/com/openautomate/dto/CreateTestObjectRequest.java` (lines 1–73)
- `backend/src/main/java/com/openautomate/dto/TestObjectLocatorDto.java` (lines 1–113)
- `backend/src/main/java/com/openautomate/dto/TestObjectResponse.java` (lines 1–95)
- `backend/src/main/java/com/openautomate/model/LocatorStrategy.java` (lines 1–22)
- `backend/src/main/java/com/openautomate/service/ObjectRepositoryService.java` (lines 1–210)
- `backend/src/main/java/com/openautomate/service/execution/PlaywrightLocatorResolver.java` (lines 145–214)
- `backend/src/main/java/com/openautomate/service/auth/ProjectSecurityService.java` (lines 173–225)
- `backend/src/main/java/com/openautomate/config/SecurityConfig.java` (lines 1–237)
- `backend/src/main/java/com/openautomate/security/ApiTokenAuthenticationFilter.java` (lines 1–124)
- `backend/src/main/java/com/openautomate/service/ApiTokenService.java` (lines 1–450)
- `backend/src/main/java/com/openautomate/exception/GlobalExceptionHandler.java` (lines 1–220)

### Frontend TypeScript / React Source Code
- `frontend/src/api/client.ts` (lines 120–175, 330–380)
- `frontend/src/types/index.ts` (lines 80–125, 430–480)
- `frontend/src/hooks/useExtensionBridge.ts` (lines 25–90, 345–415)
- `frontend/src/components/spy/WebSpySection.tsx` (lines 325–380, 1210–1288)

### Browser Extension Source Code
- `extension/src/background/service-worker.ts` (lines 1090–1175, 1410–1560)
- `extension/src/content/locator-engine.ts` (lines 1–40, 509–545)
- `extension/src/content/spy-agent.ts` (lines 245–270)
- `extension/src/content/spy-hud.ts` (lines 1–215)
- `extension/src/content/webapp-bridge.ts` (lines 1–160)
- `extension/src/common/constants.ts` (lines 1–45)
- `extension/src/common/types.ts` (lines 50–95, 140–210)

### Documentation Inspected
- `docs/project-context/browser-extension-recorder-and-spy-planning.md`
- `docs/project-context/browser-extension-phase-e4-planning-and-readiness-assessment.md`
- `docs/project-context/browser-extension-phase-e4-implementation-and-closure-report.md`
- `docs/project-context/browser-extension-phase-e4-security-and-integration-audit-report.md`
- `docs/project-context/browser-extension-phase-e4-r1-remediation-and-verification-report.md`
- `docs/architecture.md`

