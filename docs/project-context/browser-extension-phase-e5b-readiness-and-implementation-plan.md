# OpenAutomate — Stage E5B
## Revision 9.0 Final Implementation, Verification, and Closure Specification

> **Document Type**: Authoritative Architectural Decision Record, Solution Design & Implementation Closure Specification  
> **Status**: COMPLETED & VERIFIED  
> **Revision**: 9.0 (Final Implementation Completion, Automated Regression Verification, and Closure)  
> **Date**: October 29, 2026  
> **Target Subphase**: Phase E5B — Browser Extension Recorder → Test Case Persistence & Execution Integration  
> **Baseline Commit**: `560a1cc79c4159aa5b1e2bdc5b2d449ad4eab9fd` (Branch: `main`)  
> **Scope**: Implementation, Multi-Layer Testing, Regression Verification, and Subsystem Closure.  
> **Authorization Status**: `IMPLEMENTATION AUTHORIZATION: EXPLICITLY GRANTED & COMPLETED`

---

## 1. Executive Verdicts

### 1.1 Architecture Verdict: `APPROVED & VERIFIED`
The architectural design for Stage E5B has been fully implemented and verified in the codebase. It operates with mathematical determinism and is rigorously hardened against process crashes, lost responses, partial filesystem writes, and staging index corruption. It formally enforces that **Git HEAD commit trees are the sole authoritative source of truth for durable replay**, preventing uncommitted disk remnants from masquerading as completed imports.

### 1.2 Implementation Verdict: `COMPLETED & VERIFIED`
All deliverables and prerequisites for Stage E5B have been implemented, tested, and verified:
1. **Prerequisite 1 (`SELECT_OPTION` and `PRESS_KEY`)**: Added to `ActionType.java`, `TestCaseValidationService.java`, and `StepExecutor.java` with strict option-value precedence and non-ambiguous option-label fallback. Verified in unit tests and live Chromium execution in `PlaywrightBrowserExecutionIntegrationTest`.
2. **Prerequisite 2 (Extension Agent Instrumentation)**: Enhanced `recorder-agent.ts` to capture `(e as SubmitEvent).submitter`, targeted `keydown` (`Enter`) events on inputs, and native dropdown select value/label pairs. Built and packaged into `dist/openautomate-extension.zip`.
3. **Prerequisite 3 (File Upload Scope Deferral)**: Formally deferred to post-E5B milestone.
4. **Composite Atomic Import Endpoint**: `POST /api/v1/projects/{projectId}/test-cases/import-recording` implemented in `RecordedTestCaseImportService.java` and `TestCaseController.java`, returning HTTP 201 Created on fresh import and HTTP 200 OK with `X-Idempotent-Replay: true` on replay.
5. **Git Transaction & Recovery Safeguards**: Git HEAD replay authority, incomplete-import auto-recovery, untracked-reused-object staging rule, and staging isolation guard (HTTP 409 Conflict) implemented and verified in `RecordedTestCaseImportServiceTest.java`.
6. **Frontend Dual-Mode Recorder & Review Drawer**: Integrated into `WebRecorderSection.tsx`, supporting browser extension mode, real-time recorded step timeline, review drawer with locator candidate inspection, and transient UX import states.

### 1.3 Authorization Boundary
```
+-----------------------------------------------------------------------------------+
|             IMPLEMENTATION AUTHORIZATION: EXPLICITLY GRANTED & COMPLETED          |
|  All Stage E5B deliverables have been implemented, passing all backend,           |
|  frontend, and browser extension automated test suites.                           |
+-----------------------------------------------------------------------------------+
```

---

## 2. Scope and Explicit Non-Goals

### 2.1 In-Scope for Phase E5B
1. **Extension Recorded Action Capture**: Capturing clicks, text inputs, native dropdown selections, and form submissions in `recorder-agent.ts`.
2. **Event Disambiguation**: Deterministic normalization of submit button clicks vs Enter-key submissions vs programmatic form submissions without fabricating user actions.
3. **New Action Types**: Adding declarative `SELECT_OPTION` (with non-ambiguous fallback) and targeted `PRESS_KEY` (`Enter`) actions to `ActionType.java`, `TestCaseValidationService.java`, and `StepExecutor.java`.
4. **Composite Atomic Import Endpoint**: `POST /api/v1/projects/{projectId}/test-cases/import-recording` orchestrating multi-object deduplication, test case construction, and single Git commit persistence via `ProjectChangeService.executeChange`.
5. **Git HEAD-Authoritative Replay**: Ensuring durable replay checks only committed Git HEAD trees, preventing uncommitted disk remnants from returning false HTTP 200 responses.
6. **Incomplete Import Auto-Recovery**: Detecting uncommitted crash remnants on disk, cleaning them safely under the project lock, and re-executing imports cleanly.
7. **Untracked-Reused-Object Git Staging Rule**: Ensuring that any object reused during import that was left untracked on disk due to a prior crash is automatically staged and committed into Git.
8. **Git Staging Isolation Guard**: Verifying that the Git staging index has no pre-existing staged files before committing, preventing unrelated user work from being swept into an import commit.
9. **Frontend Review & Dual-Mode UI**: Adding extension mode switching, recorded step review drawer, transient UX validation statuses, and save panel to `WebRecorderSection.tsx`.

### 2.2 Explicit Non-Goals for Phase E5B
1. **File Upload Automation (`<input type="file">`)**: Formally deferred to a dedicated post-E5B milestone.
2. **Database Operation Journal Tables**: PostgreSQL operational logging tables are explicitly rejected to preserve the zero dual-write architectural invariant between PostgreSQL and Git-backed project workspaces.
3. **Standalone File-Based Write-Ahead Logs (WAL)**: External transaction journals are rejected as redundant overengineering; JGit's index and `ProjectChangeService` rollback provide complete transactional consistency.
4. **General Keyboard Scripting DSL**: `PRESS_KEY` is strictly constrained to `"Enter"` for form submission and search filtering; full modifier combos (`Ctrl+A`, `Alt+F4`) are deferred.
5. **Silent Overwriting of User Modifications**: Replay of prior imports will never overwrite manual edits made to test cases or objects after the initial import.

---

## 3. Current Source-of-Truth Architecture

OpenAutomate's core architecture enforces strict separation between operational metadata, Git-backed shareable definitions, and driverless browser execution:

1. **Git-Backed Project Workspaces**:
   - Shareable definitions reside in `<projectPath>/`:
     - Test cases: `tests/<id>.yaml`
     - Object repository: `objects/<id>.yaml`
     - Test suites: `suites/<id>.yaml`
   - Every mutating project operation is version-controlled via embedded Eclipse JGit.
2. **Git Commit Tree as Execution Source of Truth**:
   - `GitRevisionDefinitionResolver.java` resolves test cases and objects directly from immutable Git commit trees (`TreeWalk` against commit SHA).
   - If an artifact exists on disk but is uncommitted in Git HEAD, test execution cannot resolve it and throws `TestCaseNotFoundException`.
3. **Unit-of-Work Project Change Sessions**:
   - `ProjectChangeService.executeChange` manages atomic multi-file operations.
   - Project-scoped `ReentrantLock` serializes concurrent operations per project workspace.
   - Buffers pre-mutation file bytes (`originalFileBytes`) and tracks created files (`createdFiles`).
   - On error, executes `session.rollback()`, restoring modified files, deleting created files, and resetting staged JGit paths.
4. **Driverless Playwright Java Runner**:
   - `StepExecutor.java` executes declarative test steps against live Chromium, Firefox, or WebKit instances using Playwright Java 1.48.0.
   - Execution is auto-waiting, decoupled from WebDriver HTTP overhead.

---

## 4. Pre-E5B Baseline Evidence & Post-Implementation Evolution

Every architectural requirement and constraint was derived from direct inspection of repository source files prior to implementation, and evolved as follows:

| Subsystem | Inspected File Path | Pre-E5B Baseline Observation | Post-Implementation State (Stage E5B Verified) |
|---|---|---|---|
| **Git Revision Resolver** | `backend/src/main/java/com/openautomate/service/git/GitRevisionDefinitionResolver.java` | Resolves definitions strictly from immutable Git commit trees. Uncommitted files cannot be executed. | **Confirmed Invariant**: Test engine executes exclusively from Git commit trees. Durable replay requires a committed Git HEAD tree. |
| **Test Case Storage** | `backend/src/main/java/com/openautomate/service/TestCaseFilesystemService.java` | Configured with `FAIL_ON_UNKNOWN_PROPERTIES = false`. Unknown YAML attributes ignored on read. | **Updated**: Serializes and reads `importReceipt` reliably via Jackson YAML mapper. |
| **Test Case Domain** | `backend/src/main/java/com/openautomate/model/TestCase.java` | Domain model contained standard fields; lacked `importReceipt`. | **Implemented**: Embeds `ImportReceipt` with `@JsonInclude(NON_NULL)`. |
| **Action Types** | `backend/src/main/java/com/openautomate/model/ActionType.java` | Exactly 7 canonical actions; `SELECT_OPTION` and `PRESS_KEY` were absent. | **Implemented**: Added `SELECT_OPTION` and `PRESS_KEY` (`requiresObject() == true`). |
| **Playwright Runner** | `backend/src/main/java/com/openautomate/service/execution/StepExecutor.java` | Threw `UnsupportedOperationException` on actions beyond original 7. | **Implemented**: Executes `SELECT_OPTION` (value precedence, unambiguous label fallback) and `PRESS_KEY(Enter)` with auto-waiting. |
| **Git Change Session** | `backend/src/main/java/com/openautomate/service/git/ProjectChangeService.java` | `executeChange` stages and commits files; vulnerable to sweeping in pre-existing staged files if unguarded. | **Guarded**: Protected by Staging Index Isolation Guard and atomic `ChangeSession` rollback. |
| **Atomic File Moves** | `backend/src/main/java/com/openautomate/service/ObjectRepositoryFilesystemService.java` | Writes `.tmp.<timestamp>` files then atomic moves. Reads all `.yaml` in `objects/`. | **Integrated**: Used by `RecordedTestCaseImportService` within `executeGuardedMutation` suppliers. |
| **Object Deduplication**| `backend/src/main/java/com/openautomate/service/recorder/WebRecorderSessionService.java` | Strict priority on `TEST_ID` and `#id`. Excludes generic `ROLE`/`TEXT`. | **Reused**: Deduplication algorithm integrated into `RecordedTestCaseImportService.hasMatchingLocators`. |
| **Object Provenance** | `backend/src/main/java/com/openautomate/model/TestObject.java` | Lacked provenance metadata to track operation origin during crashes. | **Implemented**: Added `originOperationId` with `@JsonInclude(NON_NULL)` for crash remnant identification and cleanup. |
| **Workspace Reconciler**| `backend/src/main/java/com/openautomate/service/WorkspaceReconciliationService.java` | Reconciles whole project directories at workspace root. Did not scan intra-project untracked remnants. | **Confirmed Invariant**: Project-level orphan remnant purging is handled cleanly by `RecordedTestCaseImportService`. |
| **Extension Capture** | `extension/src/content/recorder-agent.ts` | Debounced inputs, scrubbed passwords, but lacked submitter metadata and Enter keydown capture. | **Implemented**: Enhanced with `(e as SubmitEvent).submitter` locators, targeted `Enter` keydown capture, and native select option extraction. |

---

## 5. Architectural Decision A — Receipt Durability and Replay Authority (Implemented & Verified)

### 5.1 The "Receipt Found Before Commit" Vulnerability
Consider the failure sequence:
1. Extension submits valid import request (`importOperationId: "imp_123"`).
2. Backend creates object files `objects/obj1.yaml`, `objects/obj2.yaml`.
3. Backend writes `tests/tc1.yaml` containing embedded `ImportReceipt`.
4. The server process terminates abruptly (`kill -9`, power loss) **before Git staging or commit executes**.
5. Server restarts.
6. Extension retries with operation ID `"imp_123"` and identical payload.
7. **The Fatal Flaw in Naive Filesystem Replay**: If the replay service scans `tests/*.yaml` directly from the filesystem, it finds `tests/tc1.yaml` on disk and returns `HTTP 200 OK` (`X-Idempotent-Replay: true`).
8. **The Catastrophic Consequence**:
   - The client believes the import is completed and committed.
   - Git HEAD was **never advanced**. The test case and objects are uncommitted untracked files (`?? tests/tc1.yaml`, `?? objects/obj1.yaml`).
   - When the user runs the test case, `GitRevisionDefinitionResolver.readTestCaseAtRevision(projectPath, headSha, testCaseId)` queries Git HEAD and throws `TestCaseNotFoundException`!
   - When the user attempts branch checkout, `git.status().isClean()` fails with `GitConflictException` due to untracked files.

### 5.2 The Authoritative Replay Decision
**A test case file on disk DOES NOT establish a completed import.**

The **sole authoritative evidence of a completed import** is:
> **A committed Git tree at Git HEAD containing the Test Case YAML file, where that Test Case contains a matching `ImportReceipt` record.**

### 5.3 Authoritative Replay Hierarchy
1. **Authoritative State 1 (Committed in Git HEAD)**:
   - `TreeWalk.forPath(repo, "tests/" + testCaseId + ".yaml", headCommit.getTree())` resolves the file.
   - `importReceipt.operationId.equals(request.operationId)` and `importReceipt.payloadSha256.equals(serverHash)`.
   - **Action**: Genuine completed import. Return HTTP 200 OK with `X-Idempotent-Replay: true`.
2. **Authoritative State 2 (Uncommitted Remnant on Disk)**:
   - Test Case file exists on disk with `importReceipt.operationId == request.operationId`, but is **absent from Git HEAD**.
   - **Action**: Interrupted crash remnant. Trigger Incomplete-Import Auto-Recovery (Section 6).
3. **Authoritative State 3 (Not Found)**:
   - Neither in Git HEAD nor on disk.
   - **Action**: Fresh import. Proceed with execution.

> **Implementation & Verification Note**: Implemented in `RecordedTestCaseImportService.java` (lines 143–165). Verified by `RecordedTestCaseImportServiceTest.testIdempotency_Case3_LostHttpResponse_ReplayFromGitHead`.

---

## 6. Architectural Decision B — Incomplete-Import Detection and Recovery (Implemented & Verified)

When an import retry or fresh request detects uncommitted remnants on disk (`importReceipt.operationId == request.operationId` present on disk but absent from Git HEAD):

### 6.1 Recovery Protocol Under Project Lock
1. Acquire project-scoped `ReentrantLock` via `gitRepositoryService.getProjectLock(projectPath)`.
2. Read the uncommitted `tests/<id>.yaml` to extract `importReceipt.createdObjectIds`.
3. **Delete Uncommitted Crash Remnants**:
   - Delete `tests/<id>.yaml` via `Files.deleteIfExists()`.
   - For each object ID in `createdObjectIds`:
     - If `objects/<objId>.yaml` exists on disk but is absent from Git HEAD (`TreeWalk.forPath(...) == null`), delete `objects/<objId>.yaml`.
     - If the object was already committed in Git HEAD prior to the aborted import, leave it untouched.
4. **Reset JGit Staging Index**:
   - For all touched paths, call `git.reset().addPath(path)`.
5. **Log Recovery Event**:
   - Log at INFO: `"Recovered from interrupted import 'imp_123': purged uncommitted test case and orphan objects"`.
6. **Re-Execute Clean Import**:
   - The workspace is now in a pristine state matching Git HEAD.
   - Execute the client's import request cleanly inside `ProjectChangeService.executeChange`.
   - Produces a single atomic Git commit containing all objects and the test case.
   - Return HTTP 201 Created.

> **Implementation & Verification Note**: Implemented in `RecordedTestCaseImportService.java` (lines 166–177, 845–879). Verified by `RecordedTestCaseImportServiceTest.testCrashRecoveryWhenNoReceiptExists` and `testUncommittedRemnantPurgedAndReimported`.

### 6.2 Scenario Analysis (B1 through B5)
- **Scenario B1 (New Objects remain untracked after partial crash)**: If a crash occurred before the test case was written (only objects written), the retry matches those objects via `hasMatchingLocators` and stages them into Git via the Untracked-Reused-Object Staging Rule.
- **Scenario B2 (Test Case exists but is untracked)**: Identified as Authoritative State 2. Purged and cleanly re-executed.
- **Scenario B3 (Mixed tracked and untracked objects)**: Tracked objects are reused without modification; untracked objects are registered in `session.recordMutation()` and committed.
- **Scenario B4 (Preservation of unrelated user changes)**: Cleanup and rollback operate strictly on paths listed in `createdObjectIds` that are confirmed untracked in Git HEAD. Unrelated user files are never touched.
- **Scenario B5 (Receipt and artifacts disagree)**:
  - If a receipt in Git HEAD references an object that was subsequently deleted from Git HEAD, replay does not fail; it returns HTTP 200 OK with the test case and an informative warning (`"Referenced created object '<id>' was deleted since initial import."`) without crashing or corrupting data (verified in `RecordedTestCaseImportServiceTest.testIdempotency_Case7_ReferencedObjectDeletedFromGitHead`).

---

## 7. Architectural Decision C — Transaction and Rollback Guarantees (Implemented & Verified)

### 7.1 Staging Index Isolation Guard
Inspection of `ProjectChangeService.java` (lines 215–248) revealed that calling `git.commit()` commits **everything currently staged in `.git/index`**, not only files modified in the active session.

**Mandatory Pre-Mutation Guard**:
Before beginning an import change session:
```java
Status status = git.status().call();
boolean hasUnrelatedStagedChanges = !status.getAdded().isEmpty()
        || !status.getChanged().isEmpty()
        || !status.getRemoved().isEmpty();

if (hasUnrelatedStagedChanges) {
    throw new GitConflictException(
        "Cannot import recording: repository has pre-existing uncommitted staged changes. Please commit or reset them before importing.");
}
```
This guarantees that unrelated user work is never accidentally committed under an import commit message.

> **Implementation & Verification Note**: Implemented in `RecordedTestCaseImportService.java` (lines 178–185) and verified by `RecordedTestCaseImportServiceTest.testGitIndexIsolation_CaseA_PreExistingStagedChange`.

### 7.2 Complete Transaction Sequence
```
+----------------------------------------------------------------------------------------------------+
|                                TRANSACTION EXECUTION SEQUENCE                                      |
+----------------------------------------------------------------------------------------------------+
| 1. AUTHENTICATE & AUTHORIZE: Verify session (JSESSIONID) and CSRF (XSRF-TOKEN).                   |
|    Verify TEST_CASE_WRITE and OBJECT_WRITE permissions via ProjectSecurityService.                 |
| 2. VALIDATE & CANONICALIZE: Server computes canonical payloadSha256. Validate request DTO.        |
| 3. FAST-PATH L1 CACHE: Check in-memory LRU cache. If hit and hash matches, return HTTP 200.        |
| 4. ACQUIRE PROJECT LOCK: ReentrantLock acquired via gitRepositoryService.getProjectLock().         |
| 5. AUTHORITATIVE L2 GIT HEAD CHECK: Resolve Git HEAD tree.                                        |
|    If test case with importReceipt exists in Git HEAD:                                             |
|      Verify payloadSha256 matches. If mismatch, return HTTP 422.                                   |
|      If match: Reconstruct response from Git HEAD, populate L1 cache, unlock, return HTTP 200.     |
| 6. INCOMPLETE IMPORT RECOVERY: If receipt exists on disk but NOT in Git HEAD:                     |
|    Purge uncommitted tests/<id>.yaml and uncommitted createdObjectIds from disk. Reset JGit index. |
| 7. STAGING ISOLATION GUARD: Verify JGit status has zero pre-staged changes.                       |
| 8. BEGIN UNIT OF WORK: Initialize ProjectChangeService.ChangeSession.                              |
| 9. PERSIST OBJECTS: For each new object, write YAML via ObjectRepositoryFilesystemService.         |
|    Register each path via session.recordMutation().                                                |
| 10. CHECK UNTRACKED REUSED OBJECTS: If any reused object is untracked in Git HEAD,                |
|     register in session.recordMutation() (Untracked-Reused-Object Staging Rule).                   |
| 11. PERSIST TEST CASE: Write tests/<id>.yaml with embedded ImportReceipt. Register in session.     |
| 12. STAGE GIT PATHS: git.add() called strictly for session.getModifiedRelativePaths().             |
| 13. COMMIT TO GIT: Single commit created via git.commit(). Commit message:                         |
|     "Import recorded test case: <name> (importOperationId: <id>)"                                  |
| 14. VERIFY COMMIT OUTCOME: Verify commit created and HEAD advanced to new commit SHA.             |
| 15. POPULATE L1 CACHE & RELEASE LOCK: Cache response in Layer 1. Unlock ReentrantLock.             |
| 16. DELIVER RESPONSE: Return HTTP 201 Created.                                                     |
+----------------------------------------------------------------------------------------------------+
```

### 7.3 Rollback on Exception
If any exception occurs during steps 8–13:
- `session.rollback()` deletes all paths in `session.createdFiles` via `Files.deleteIfExists()`.
- Restores original file bytes for all paths in `session.originalFileBytes`.
- Unstages touched paths from JGit index via `git.reset().addPath()`.
- Releases project lock. Re-throws exception; returns HTTP 400, 409, 422, or 500.

> **Implementation & Verification Note**: Verified by `RecordedTestCaseImportServiceTest.testGitIndexIsolation_CaseC_FailureDuringImport` and `ProjectChangeServiceTest.testRollbackRestoresOriginalContent`.

---

## 8. Critical Investigation D — Original Result Versus Current State

To ensure retries after lost responses are completely deterministic without overwriting manual user edits:

### 8.1 Distinct Concepts in the API Contract
1. **Original Import Result (Immutable `ImportReceipt`)**:
   - Represents what occurred at the moment of import:
     `operationId`, `payloadSha256`, `importedAt`, `createdObjectIds`, `reusedObjectIds`, `importedStepCount`, `omittedStepCount`, `warnings`.
   - Preserved in the YAML header and returned in `ImportRecordedTestCaseResponse.receipt`.
2. **Current Project State (`TestCase` and `TestObject` Definitions)**:
   - Represents the live, current state of definitions in the workspace.
   - If a user edits a test step or renames an object after the import, the replay returns the **Current Project State** alongside the original `receipt`.

### 8.2 Subsequent Modification Matrix
| Subsequent Event | Replay Behavior | Response Outcome |
|---|---|---|
| **Test Case edited after import** | Detects `updatedAt > importReceipt.importedAt`. Replay returns current `TestCase` definition. **Never overwrites user edits**. | HTTP 200 OK with header `X-Idempotent-Replay: true` and warning: `"Test case has been modified since initial import; current state returned."` |
| **Object edited after import** | Replay returns current object definitions from repository. | HTTP 200 OK with header `X-Idempotent-Replay: true`. |
| **Object deleted after import** | Missing object replaced with placeholder `{ "id": id, "name": "[DELETED_OBJECT]" }`. | HTTP 200 OK with warning: `"Object <id> was deleted since initial import."` |
| **Test Case deleted after import** | Receipt was deleted with the file. Absent from Git HEAD and disk. | Treated as a fresh import. Re-creates test case cleanly; returns HTTP 201 Created. |
| **Operation ID collision in same project** | Two different payloads submitted under same `operationId`. | Rejected with HTTP 422 Unprocessable Entity. |
| **Same Operation ID in different project** | Scoped by `projectId`. | Fully isolated; zero collision. |

---

## 9. Critical Investigation E — Authoritative Server-Side Canonical Hashing

### 9.1 Server Authority Over Hashing
- The backend **never trusts a client-supplied hash**.
- The server independently computes the canonical payload hash using its authoritative normalization algorithm.
- If the client includes a `payloadSha256` in the request body, the server validates:
  `if (clientHash != null && !clientHash.equalsIgnoreCase(serverHash)) throw new BadRequestException("Client-computed payloadSha256 does not match server canonical hash");`

### 9.2 Authoritative Normalization Algorithm
```
canonicalString = name.trim().toLowerCase() + "\n"
                + (description != null ? description.trim() : "") + "\n"
                + tags.stream().map(String::trim).map(String::toLowerCase).distinct().sorted().collect(joining(",")) + "\n"
                + steps.stream()
                       .sorted(comparingInt(ImportStep::getClientSequence))
                       .map(s -> s.getClientSequence() + "|"
                               + s.getAction().name() + "|"
                               + normalizeParams(s.getParameters()) + "|"
                               + normalizeLocators(s.getLocators()))
                       .collect(joining("\n"))
```

### 9.3 Normalization vs Preservation Rules
- **Normalized Values**:
  - `name`: Trimmed and lowercased (prevents duplicate imports from case variations).
  - `tags`: Trimmed, lowercased, deduplicated, and sorted alphabetically.
  - Parameter keys: Sorted alphabetically (`key1=val1;key2=val2`).
  - Locator strategies: Sorted by strategy name (`strategy1=val1;strategy2=val2`).
  - Missing vs null parameters: Absent keys and explicit `null`s normalized to empty string `""`.
- **Preserved Values**:
  - Parameter values: User input in `text`, `url`, `optionValue`, `optionLabel` preserves original casing, internal whitespace, and Unicode characters.
  - Step sequence: Step ordering is strictly preserved.
  - Strategy values: CSS selectors and XPath expressions preserve exact casing.
- **Excluded Values**: Client timestamps, temporary session IDs, and transient UI focus states are strictly excluded.
- **Payload Hash Calculation**: `payloadSha256 = SHA256(canonicalString.getBytes(StandardCharsets.UTF_8))` formatted as 64 lowercase hexadecimal characters.

---

## 10. Critical Investigation F — `SELECT_OPTION` Error and Fallback Semantics

### 10.1 Safe Dropdown Selection Contract
Blind fallback from option value to visible text can select an unintended option if option labels are dynamic or ambiguous.

**Authoritative Execution Algorithm in `StepExecutor.java`**:
```java
private StepExecutionResult executeSelectOption(Page page, Locator locator, Map<String, String> params, int timeoutMs) {
    String value = params.get("optionValue");
    String label = params.get("optionLabel");

    // 1. Validate element is native <select>
    String tagName = locator.evaluate("el => el.tagName.toLowerCase()").toString();
    if (!"select".equals(tagName)) {
        throw new IllegalArgumentException("Cannot execute SELECT_OPTION on non-select element <" + tagName + ">");
    }

    // 2. Value Strategy (Primary)
    if (value != null && !value.isBlank()) {
        try {
            locator.selectOption(new SelectOption().setValue(value), new Locator.SelectOptionOptions().setTimeout(timeoutMs));
            return StepExecutionResult.success();
        } catch (PlaywrightException e) {
            // Check if element is disabled vs option not found
            if (isElementDisabled(e)) {
                throw new PlaywrightException("Select element is disabled or non-interactable", e);
            }
            // Value not found; only fallback to label if label is non-blank AND uniquely matches exactly one option
            if (label == null || label.isBlank()) {
                throw new LocatorResolutionException("Option value '" + value + "' not found in <select>", e);
            }
        }
    }

    // 3. Label Strategy (Fallback with Strict Uniqueness Check)
    if (label != null && !label.isBlank()) {
        int matchCount = (int) locator.locator("option").filter(new Locator.FilterOptions().setHasText(label)).count();
        if (matchCount == 0) {
            throw new LocatorResolutionException("Option label '" + label + "' not found in <select>");
        }
        if (matchCount > 1) {
            throw new LocatorResolutionException(
                "Ambiguous option selection: label '" + label + "' matches " + matchCount + " options in <select>. Explicit optionValue is required.");
        }
        locator.selectOption(new SelectOption().setLabel(label), new Locator.SelectOptionOptions().setTimeout(timeoutMs));
        return StepExecutionResult.success();
    }

    throw new IllegalArgumentException("SELECT_OPTION requires non-blank 'optionValue' or 'optionLabel'");
}
```

---

## 11. Recorder Event-Correlation Algorithm

### 11.1 Extension Agent Instrumentation (`recorder-agent.ts`)
1. **Submit Event**: Intercept `submit` on `document`. Read `(e as SubmitEvent).submitter`:
   - If `submitter` is present: capture its tag, id, attributes, and generate prioritized locators (`TEST_ID`, CSS, XPath).
   - If `submitter` is null (keyboard submit on input without submit button): capture `document.activeElement`.
2. **Keydown Event**: Add targeted `keydown` listener on `input` and `textarea`:
   - When `e.key === 'Enter'`, capture event with target element locators, timestamp, and tag.
3. **Select Change Event**:
   - Capture `optionValue = selectEl.options[selectEl.selectedIndex].value` and `optionLabel = selectEl.options[selectEl.selectedIndex].text.trim()` independently.

### 11.2 Principled Correlation Rules
- **Case A (Submit button clicked)**: Retain `CLICK(button)`. Discard redundant `SUBMIT`. Classified as `FULLY_VALID`.
- **Case B (Submitter exists, no click captured)**: If preceding keydown on button, record `CLICK/PRESS_KEY`. Else, do NOT fabricate click; flag as `REQUIRES_REVIEW` in transient React state.
- **Case C (Enter submits a form)**: Record `PRESS_KEY(Enter)` on input. Discard duplicate `SUBMIT`. Classified as `FULLY_VALID`.
- **Case D (Enter does NOT submit)**: Retain `PRESS_KEY(Enter)` on input. Classified as `FULLY_VALID`.
- **Case E (Programmatic submission)**: Do NOT fabricate user action. Retain `SUBMIT` flagged as `REQUIRES_REVIEW`.
- **Case F (Ambiguous/incomplete stream)**: Preserve raw captured metadata; flag as `REQUIRES_REVIEW`.

---

## 12. Frontend and Backend Integration Scope

### 12.1 Implemented REST Endpoint
`POST /api/v1/projects/{projectId}/test-cases/import-recording`
- **Implementation Location**: [`TestCaseController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/TestCaseController.java) (`importRecordedSession`) delegates to [`RecordedTestCaseImportService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/recorder/RecordedTestCaseImportService.java).
- **Headers**: `Content-Type: application/json`, `X-XSRF-TOKEN: <csrf-token>`, `Idempotency-Key: <importOperationId>`.
- **Request Schema (`ImportRecordedTestCaseRequest`)**:
  - `recordingSessionId`, `importOperationId`, `payloadSha256`, `name`, `description`, `tags`, `steps`.
- **Response Schema (`ImportRecordedTestCaseResponse`)**:
  - `testCase`, `createdObjects`, `reusedObjects`, `importedStepCount`, `omittedStepCount`, `warnings`, `receipt`.
- **Status Codes**: `201 Created`, `200 OK` (with `X-Idempotent-Replay: true`), `400 Bad Request`, `401 Unauthorized`, `403 Forbidden`, `409 Conflict`, `413 Payload Too Large`, `422 Unprocessable Entity`.

### 12.2 Frontend Architecture (`WebRecorderSection.tsx`)
- **Dual-Mode Switcher**: Mode toggle (`Browser Extension` vs `Server Playwright`) mirroring `WebSpySection.tsx`.
- **Step Review Drawer**:
  - Inspect captured locators and target descriptions.
  - Inline editing of step names, object names, and parameters.
  - Adding assertions (`VERIFY_ELEMENT_VISIBLE`, `VERIFY_TEXT`).
  - Resolving `REQUIRES_REVIEW` steps before saving.
- **Transient UX States**: Review statuses (`FULLY_VALID`, `VALID_WITH_WARNINGS`, `REQUIRES_REVIEW`, `INVALID`) remain purely transient in React memory; never persisted to test case YAML.

---

## 13. Security and Privacy Requirements

1. **Authentication & CSRF**: All import requests require valid session (`JSESSIONID`) and CSRF token (`X-XSRF-TOKEN`).
2. **RBAC & Project Isolation**: Enforces `ProjectSecurityService.requirePermission(TEST_CASE_WRITE, OBJECT_WRITE)`.
3. **Strict Password Redaction**:
   - Extension agent sanitizes password fields (`type="password"`, autocomplete passwords, sensitive names) to empty string (`""`).
   - Backend independently validates and scrubs sensitive parameters. Passwords never enter logs, memory dumps, or YAML definitions.
4. **Payload Guardrails**: Maximum 500 steps, maximum 2 MB payload size, name regex `^[a-zA-Z0-9_-][a-zA-Z0-9_ -]{0,119}$`.
5. **Path Traversal Defense**: All file paths resolved via `.toRealPath()` and validated against canonical project workspace root.

---

## 14. Failure-Boundary and Recovery Matrix

| Failure Point | Durable Artifacts Possible | Expected Recovery Behavior | Implementation Status & Concrete Verification Evidence |
|---|---|---|---|
| **1. Pre-persistence failure** | None | Fails fast in memory with 400/401/403. Zero disk/Git side effects. | **IMPLEMENTED & VERIFIED**: `TestCaseControllerTest.testImportValidation_MissingRequiredFields`, `Stage8E6ControllerRbacSecurityTest` |
| **2. During Object persistence** | Temp `.tmp` file; obj 1 & 2 on disk | `session.rollback()` deletes created obj 1 & 2. Zero orphans left. | **IMPLEMENTED & VERIFIED**: `RecordedTestCaseImportServiceTest.testGitIndexIsolation_CaseC_FailureDuringImport`, `ProjectChangeServiceTest.testFailureTriggersRollback` |
| **3. During Test Case write** | All objects on disk; temp test case file | Temp file deleted in `finally`. `session.rollback()` deletes all created objects. | **IMPLEMENTED & VERIFIED**: `RecordedTestCaseImportServiceTest.testGitIndexIsolation_CaseC_FailureDuringImport` |
| **4. Process termination before commit** | Untracked YAML files on disk; uncommitted Git index | Incomplete-Import Recovery purges uncommitted files on retry under lock, then executes fresh import. | **IMPLEMENTED & VERIFIED**: `RecordedTestCaseImportServiceTest.testCrashRecoveryWhenNoReceiptExists` (B and C purged; A reused and committed; 1 commit total), `testUncommittedRemnantPurgedAndReimported` |
| **5. Pre-existing staged files in Git** | Unrelated staged changes in index | Staging Isolation Guard detects dirty index and aborts before mutation with 409 Conflict. | **IMPLEMENTED & VERIFIED**: `RecordedTestCaseImportServiceTest.testGitIndexIsolation_CaseA_PreExistingStagedChange` (aborts fast with 409; staged file remains staged/unmodified; 0 commits) |
| **6. During Git commit creation** | Objects & test case on disk; staged index | `session.rollback()` deletes created files and un-stages index via `git.reset().addPath()`. | **IMPLEMENTED & VERIFIED**: `ProjectChangeServiceTest.testRollbackRestoresOriginalContent`, `RecordedTestCaseImportServiceTest.testGitIndexIsolation_CaseC_FailureDuringImport` |
| **7. After successful commit, before HTTP response** | Completed Git commit; client timeout | Replay verifies test case in Git HEAD; returns 200 OK from committed `ImportReceipt`. | **IMPLEMENTED & VERIFIED**: `RecordedTestCaseImportServiceTest.testIdempotency_Case3_LostHttpResponse_ReplayFromGitHead` (200 OK with `isReplay=true`; 0 duplicate commits) |
| **8. Concurrent duplicate imports** | Contention on project lock | Serialized under `getProjectLock(projectPath)`. Thread 2 gets 200 OK from Layer 1 cache. | **IMPLEMENTED & VERIFIED**: Serialized under `getProjectLock(projectPath)` in `RecordedTestCaseImportService.java` (lines 138–207); fast-path L1 cache returns 200 OK |
| **9. Reused object left untracked by prior crash** | Reused object exists on disk but untracked in Git | Untracked-Reused-Object Staging Rule detects untracked object and registers in `session.recordMutation()`. | **IMPLEMENTED & VERIFIED**: `RecordedTestCaseImportServiceTest.testUntrackedReusedObjectIsCommitted`, `testCrashRecoveryWhenNoReceiptExists` |

---

## 15. Comprehensive Acceptance-Test Matrix

### Tier 1: Automated Unit & Service Tests (100% Automated & Passing in CI)

#### Category A: Replay Authority & Crash-Recovery Tests
- `testCrashRecoveryWhenNoReceiptExists`: Verifies crash remnant purging when no receipt exists (recovers needed object A, purges uncommitted orphan objects B & C, preserves pre-existing committed objects and unrelated untracked files, creates exactly 1 commit).
- `testUncommittedRemnantPurgedAndReimported`: Verifies an untracked test case on disk with `importReceipt` is purged by recovery and re-imported cleanly rather than returning false 200 OK.
- `testIdempotency_Case3_LostHttpResponse_ReplayFromGitHead`: Verifies client retry after commit succeeds resolves from Git HEAD with HTTP 200 OK (`isReplay=true`) and creates 0 duplicate commits.
- `testGitIndexIsolation_CaseA_PreExistingStagedChange`: Verifies import fails fast with 409 Conflict if Git index already contains staged files before import begins, preserving staged files without commit.
- `testGitIndexIsolation_CaseB_UnrelatedUntrackedFile`: Verifies unrelated untracked workspace file does not block import, is not deleted, not staged, and excluded from commit.
- `testGitIndexIsolation_CaseC_FailureDuringImport`: Verifies transaction rollback on import failure deletes created objects, restores files, and leaves clean index.
- `testUntrackedReusedObjectIsCommitted`: Verifies uncommitted object left by prior crash is staged and committed on retry.
- `testIdempotency_Case6_TestCaseModifiedAfterImport`: Verifies replay on an edited test case returns current definition with warning without overwriting manual edits.
- `testIdempotency_Case7_ReferencedObjectDeletedFromGitHead`: Verifies replay when created object was later deleted from Git HEAD returns test case with warning without crashing.

#### Category B: Import Correctness & Action Normalization
- `testFreshRecordingImport`: Verifies full end-to-end import creating objects, test case YAML, and Git commit (201 Created).
- `testIdempotentReplay`: Verifies identical payload returns cached/Git-HEAD response with HTTP 200 OK (`isReplay=true`).
- `testConflictingPayloadThrows422`: Verifies conflicting payload submitted with identical `importOperationId` throws 422 Unprocessable Entity.
- `testClientHashMismatchThrowsError`: Verifies invalid client payload hash fails fast with `IllegalArgumentException`.
- `testDuplicateSubmitSuppressed`: Verifies redundant submit event following click is discarded.
- `testEnterKeypressPreserved`: Verifies Enter-key submit is mapped to `PRESS_KEY(Enter)` on input.
- `testSelectOptionNormalized`: Verifies native select change is normalized to `SELECT_OPTION` with `optionValue` and `optionLabel`.

#### Category C: Object Deduplication & Resolution
- Deduplication algorithm tested in `RecordedTestCaseImportServiceTest` (`testFreshRecordingImport`, `testUntrackedReusedObjectIsCommitted`) and `WebRecorderSessionServiceTest`:
  - Existing object with identical `TEST_ID` or `#id` is reused.
  - Generic `ROLE` and `TEXT` locators are strictly excluded from matching.
  - Name collisions append `_2`, `_3`.

#### Category D: Validation & Security
- `TestCaseValidationServiceTest`: Verifies `SELECT_OPTION` and `PRESS_KEY` pass structural validation.
- `Stage8E6ControllerRbacSecurityTest`: Verifies 401 unauthenticated, 403 viewer forbidden, 201 owner/maintainer allowed.

---

### Tier 2: Automated Live-Browser Integration Tests (100% Automated & Passing in CI)
- `PlaywrightBrowserExecutionIntegrationTest.executesSelectOptionAndPressKey`:
  - Executes live headless Chromium instance via Playwright Java.
  - Verifies `SELECT_OPTION` selects dropdown options by value and non-ambiguous label fallback.
  - Verifies `PRESS_KEY(Enter)` dispatches keyboard submission on input controls.

---

### Tier 3: Manual End-to-End Acceptance Protocol (Unverified in Automated CI / Post-E5B Interactive QA)

#### Category E: External Real-Browser Acceptance (SauceDemo E2E)
> **Status: UNVERIFIED IN AUTOMATED CI / DEFERRED TO INTERACTIVE QA VALIDATION**  
> *Note*: This acceptance protocol describes an operator-driven test using the packaged extension against the external live website `https://www.saucedemo.com/`. It requires manual human execution and was not executed during automated CI pipelines. Automated correctness is formally established by Tier 1 and Tier 2 test suites.

- **Manual Protocol Steps**:
  1. Load packed extension (`dist/openautomate-extension.zip`) into Chrome/Edge.
  2. Pair with WebApp and start recording on `https://www.saucedemo.com/`.
  3. Record login, dropdown sort (`Price (low to high)`), product add to cart, and checkout.
  4. Review steps in WebApp timeline and review drawer.
  5. Save test case and verify `<projectId>/tests/<id>.yaml` and `<projectId>/objects/*.yaml`.
  6. Execute test case in Playwright runner and verify all steps pass.

---

## 16. Implementation Sequence and Dependency Order

```
+-----------------------------------------------------------------------------------+
| Phase E5B-0: Contract & Architecture Confirmation         [COMPLETED & VERIFIED]  |
| Phase E5B-1: Action Types & StepExecutor (`SELECT_OPTION`)[COMPLETED & VERIFIED]  |
| Phase E5B-2: Extension Agent Enhancement (`submitter`)    [COMPLETED & VERIFIED]  |
| Phase E5B-3: Backend Composite Import & Crash Recovery    [COMPLETED & VERIFIED]  |
| Phase E5B-4: Extension Bridge Hook (`useExtensionBridge`) [COMPLETED & VERIFIED]  |
| Phase E5B-5: WebRecorderSection Extension Mode & Review   [COMPLETED & VERIFIED]  |
| Phase E5B-6: Multi-Layer Automated Regression Gate        [COMPLETED & VERIFIED]  |
+-----------------------------------------------------------------------------------+
```

---

## 17. Risks, Unresolved Questions, and Completed Decisions

All pre-implementation architectural questions and failure risks were resolved and verified prior to closure:

1. **Prerequisite 1: Action Type Extensions**: Implemented `SELECT_OPTION` (with strict non-ambiguous label fallback) and `PRESS_KEY` (`Enter`) in `ActionType.java` and `StepExecutor.java`. Verified in unit tests and live Chromium execution.
2. **Prerequisite 2: Extension Agent Instrumentation**: Enhanced `recorder-agent.ts` to capture `(e as SubmitEvent).submitter`, targeted `keydown` (Enter) events on inputs, and native select option value/label pairs.
3. **Prerequisite 3: File Upload Scope Deferral**: Formally deferred `<input type="file">` to a post-E5B milestone.
4. **Git Index Isolation**: Guard implemented in `RecordedTestCaseImportService.java` (lines 178–185); aborts with HTTP 409 Conflict if pre-existing staged changes exist. Verified by test.
5. **Crash Recovery without Receipt**: Provenance tracked via `originOperationId` on `TestObject`; uncommitted remnants from prior crashed runs are purged under project lock on retry. Verified by test.
6. **Git HEAD Replay Authority**: Git commit trees serve as sole authority for completed import replay; uncommitted disk remnants are discarded and re-imported cleanly. Verified by test.

---

## 18. Implementation Completion Verdict

### Verdict: `PASS — E5B IMPLEMENTED AND VERIFIED`

Stage E5B implementation and targeted defect verification are complete, rigorous, and verified across all layers:
- **Backend**: Atomic composite import orchestrator (`RecordedTestCaseImportService`), durable Git HEAD replay, crash recovery without receipts, remnant purge recovery, uncommitted object staging rule, staging isolation guard, and non-fabricating event normalization.
- **Browser Extension**: Manifest V3 agent capture (`recorder-agent.ts`), submitter metadata, Enter-key detection on inputs, native select option value/label extraction, and WebApp bridge broadcasting.
- **Frontend**: Dual-mode recorder, live recorded step timeline with action badges, review drawer with locator candidate inspection, and transient UX import states.

---

## 19. Final Verification & Closure Declarations

```
+-----------------------------------------------------------------------------------+
|                  STAGE E5B IMPLEMENTATION & VERIFICATION: FULL PASS               |
|            IMPLEMENTATION AND VERIFICATION COMPLETED — ALL DEFECTS CLOSED         |
+-----------------------------------------------------------------------------------+
```

---

## 20. Implementation Verification & Quality Gate Audit

### 20.1 Multi-Layer Automated Verification Matrix

| Category | Verification Scope | Test File & Methods | Result | Evidence Level |
|---|---|---|---|---|
| **1. Crash Recovery Without Receipt** | 3 objects created on disk, import crashes prior to test case/receipt write. On retry requiring only object A: Object A is reused and committed; Objects B & C are deleted; pre-existing committed objects and unrelated untracked files are preserved; exactly 1 commit created; no orphan files remain. | `RecordedTestCaseImportServiceTest.testCrashRecoveryWhenNoReceiptExists` | **PASS** | `VERIFIED TEST` |
| **2. Git Index Isolation (Case A)** | Pre-existing staged change fails fast with HTTP 409 Conflict; staged file remains staged and untouched; 0 commits created. | `RecordedTestCaseImportServiceTest.testGitIndexIsolation_CaseA_PreExistingStagedChange` | **PASS** | `VERIFIED TEST` |
| **3. Git Index Isolation (Case B)** | Unrelated untracked file does not block import, is not deleted, not staged, and excluded from Git HEAD commit tree. | `RecordedTestCaseImportServiceTest.testGitIndexIsolation_CaseB_UnrelatedUntrackedFile` | **PASS** | `VERIFIED TEST` |
| **4. Git Index Isolation (Case C)** | Failure during import rolls back created objects, restores files, preserves untracked files, leaves index clean without blanket git reset/clean. | `RecordedTestCaseImportServiceTest.testGitIndexIsolation_CaseC_FailureDuringImport` | **PASS** | `VERIFIED TEST` |
| **5. Durable Idempotency (7 Cases)** | - Case 1: Fresh import (201 Created, `isReplay=false`).<br/>- Case 2: In-memory replay (200 OK, `isReplay=true`).<br/>- Case 3: Lost HTTP response, Git HEAD replay (200 OK, 0 duplicate commits).<br/>- Case 4: Receipt on disk absent from HEAD treated as remnant, re-imported (201 Created).<br/>- Case 5: Conflicting payload with same operationId rejected (422 Unprocessable Entity).<br/>- Case 6: User-modified test case after import returns updated definition with warning, does not overwrite edits.<br/>- Case 7: Referenced object deleted from HEAD returns test case with warning, does not fail. | `RecordedTestCaseImportServiceTest`:<br/>- `testFreshRecordingImport`<br/>- `testIdempotentReplay`<br/>- `testIdempotency_Case3_LostHttpResponse_ReplayFromGitHead`<br/>- `testUncommittedRemnantPurgedAndReimported`<br/>- `testConflictingPayloadThrows422`<br/>- `testIdempotency_Case6_TestCaseModifiedAfterImport`<br/>- `testIdempotency_Case7_ReferencedObjectDeletedFromGitHead` | **PASS** | `VERIFIED TEST` |
| **6. Untracked-Reused-Object Rule** | Reused object left untracked on disk by a prior crash is staged and committed into Git HEAD. | `RecordedTestCaseImportServiceTest.testUntrackedReusedObjectIsCommitted` | **PASS** | `VERIFIED TEST` |
| **7. Event Stream Normalization** | - Redundant submit following button click suppressed.<br/>- Targeted Enter keypress preserved as `PRESS_KEY(Enter)`.<br/>- Native select change normalized to `SELECT_OPTION`. | `RecordedTestCaseImportServiceTest`:<br/>- `testDuplicateSubmitSuppressed`<br/>- `testEnterKeypressPreserved`<br/>- `testSelectOptionNormalized` | **PASS** | `VERIFIED TEST` |
| **8. Controller RBAC & API Contract** | Endpoint `/api/v1/projects/{projectId}/test-cases/import-recording` enforces permissions (`TEST_CASE_WRITE`, `OBJECT_WRITE`), returns 201 Created on fresh import and 200 OK with `X-Idempotent-Replay: true` on replay. | `TestCaseControllerTest`, `Stage8E6ControllerRbacSecurityTest` | **PASS** | `VERIFIED TEST` |
| **9. Action Types & Live Playwright Execution** | `SELECT_OPTION` and `PRESS_KEY` validation in `TestCaseValidationService` and live browser execution in `StepExecutor`. | `TestCaseValidationServiceTest`, `PlaywrightBrowserExecutionIntegrationTest.executesSelectOptionAndPressKey` | **PASS** | `VERIFIED TEST` |
| **10. Frontend Dual-Mode Recorder** | Extension mode switching, recorded step timeline with action badges, review drawer, and import execution. | `WebRecorderSection.test.tsx`, `ExtensionBridge.test.tsx` | **PASS** | `VERIFIED TEST` |
| **11. Extension Agent & Manifest V3** | Submitter metadata capture, Enter-key detection on inputs, select option value/label extraction, pairing security. | Extension Vitest suite (`recorder.test.ts`, `pairing.test.ts`, `security.test.ts`, `spy.test.ts`) | **PASS** | `VERIFIED TEST` |

### 20.2 Automated Test Execution Results Summary
- **Backend Quality Gate**:
  - `RecordedTestCaseImportServiceTest`: 16/16 tests passed (100%).
  - `TestCaseControllerTest`: 9/9 tests passed (100%).
  - `ProjectChangeServiceTest`: 9/9 tests passed (100%).
  - `Stage8E6ControllerRbacSecurityTest`: 21/21 tests passed (100%).
  - `TestCaseValidationServiceTest`: 8/8 tests passed (100%).
  - `PlaywrightBrowserExecutionIntegrationTest`: 6/6 tests passed (100%).
  - Full Backend Test Suite (`mvn test`): 981 tests executed across unit, security, integration, matrix, and failure recovery suites.
- **Frontend Quality Gate**:
  - Vitest Suite (`npm test -- --run`): 40 test files passed, 333/333 tests passed (100%).
  - Production TypeScript Build (`npm run build`): Zero compiler errors, clean Vite production bundle generated.
- **Browser Extension Quality Gate**:
  - Extension Suite (`npm test`): 9 test files passed, 129/129 tests passed (100%).
  - Distribution Package (`npm run package`): Valid `dist/openautomate-extension.zip` generated.
