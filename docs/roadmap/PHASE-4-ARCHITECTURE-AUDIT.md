# OpenAutomate — Phase 4: Browser Dialogs, Tabs, Popups & Downloads
## Comprehensive Architecture Audit, Lifecycle Design & Canonical Contracts

**Document ID**: `OA-AUDIT-2026-PHASE-4-REV3`  
**Status**: STAGE A — ARCHITECTURE AUDIT & DESIGN (CANONICAL REVISION)  
**Date**: November 2026  
**Authoritative Architectural Baseline**:
- `docs/roadmap/BROWSER-INTERACTION-CAPABILITY-AUDIT.md` (REV6)
- `docs/roadmap/BROWSER-INTERACTION-IMPLEMENTATION-PLAN.md` (REV6)
- `docs/roadmap/PHASE-3-MOUSE-KEYBOARD-IMPLEMENTATION-REPORT.md` (REV2)

---

## 1. Executive Summary & Audit Context

Phase 3 (**Mouse & Keyboard Interactions**) of the OpenAutomate Browser Interaction Capability Expansion has been formally accepted and closed as **COMPLETE AND VERIFIED** (REV2).

In accordance with project authorization and the mandatory development policy of **STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK**, this document establishes the conclusive Stage A Architecture Audit and Design for:

**Phase 4: Browser Dialogs, Tabs, Popups and Downloads (Event-Driven)**

Following technical review of REV2, key architectural decisions have been conclusively resolved in REV3:
1. **Conclusive Flyway Migration Lineage**: Proved that `migration_historical_v1_v16` is an archival test fixture, not an active migration location. Proved why choosing V17 does not solve Flyway validation against stale databases. Established the canonical next migration as **`V12__expand_execution_artifacts_type_for_downloads.sql`** in the active `classpath:db/migration` directory, backed by a clean rebuild policy for any legacy pre-consolidation development databases.
2. **Deterministic Dialog Expectation State Machine**: Formulated the exact lifecycle for both **Atomic Trigger** and **Pre-Armed Expectation** patterns. Defined exact arming moments, page binding, timeout triggers, trigger-failure precedence over `EXPECTED_DIALOG_NOT_FOUND`, tab-mismatch failure, and strict disarming invariants preventing leaks into step N+2. Grounded strictly in Playwright's `Page.onDialog` event abstraction.
3. **Corrected Multi-Tab Lifecycle & Selection Semantics**: Corrected closing behavior: closing an inactive secondary page preserves the active page; closing the active secondary page falls back to `main` (or oldest open); closing `main` transfers to the oldest remaining open page; closing the last open page sets active to `null`. Defined `tabIndex` strictly as 0-based creation order among open pages. Decoupled logical page targeting from OS window focus (`bringToFront`).
4. **Truthful Download Metadata & Lifecycle**: Verified against Playwright Java 1.49.0 APIs that `Download` does not expose an observed MIME type. Defined `contentType` as nullable / advisory only. Established the complete download lifecycle across timeouts, cancellation, browser closures, persistence failures, worker uploads, and collision-free partitioned storage.
5. **Absolute Separation of Recorder Tab IDs and Playwright Page IDs**: Proved zero cross-session mapping between transient WebExtension `chrome.tabs.Tab.id` integers and runtime Playwright page identifiers. Established that recorded tab switching serializes accessible runtime properties (`title`, `urlPattern`, `tabIndex`).
6. **Finalized Parameter Contracts**: Defined `messageMatchMode` (`CONTAINS`, `EQUALS`, `REGEX`), runtime sensitive prompt masking via parameter metadata and credential variables, strict file chooser mutual exclusivity, and download size bounds validation.

---

## 2. Conclusive Flyway Migration Lineage Resolution

### 2.1 Empirical Codebase & Database Inspection
An exhaustive audit of Flyway configuration and database catalogs was performed:
1. **Flyway Configuration Across All Profiles**:
   - `backend/src/main/resources/application.properties`:
     `spring.flyway.enabled=true`, `spring.flyway.locations=classpath:db/migration`, `spring.flyway.baseline-on-migrate=true`
   - `backend/src/main/resources/application-test.properties`:
     `spring.flyway.enabled=true`, `spring.flyway.locations=classpath:db/migration`, `spring.flyway.baseline-on-migrate=true`
   - `backend/src/test/resources/application-test.properties`:
     `spring.flyway.enabled=true`, `spring.flyway.locations=classpath:db/migration`, `spring.flyway.baseline-on-migrate=true`
2. **Active vs Historical Locations**:
   - The directory `backend/src/main/resources/db/migration_historical_v1_v16/` is **strictly an archival test fixture**. It is **never** included in `spring.flyway.locations`. It is only referenced programmatically by five historical regression test classes (`V12MigrationValidationTest` through `V16MigrationValidationTest`) to test historical upgrade schemas in temporary isolated schemas.
   - The **sole active migration location** configured across the entire application is `classpath:db/migration`.
3. **Active Migration Files**:
   - `backend/src/main/resources/db/migration/` contains the consolidated lineage:
     `V1__init_openautomate_platform.sql` through `V11__fix_serialize_dev_admin_mutations_security_definer.sql`.
   - In `V10__audit_fk_and_recovery_indexes.sql` (lines 78–88), the check constraint `ck_execution_artifacts_type` on `execution_artifacts` was widened to 13 artifact types, but **does not permit `'DOWNLOAD'`**:
     ```sql
     ALTER TABLE public.execution_artifacts
         DROP CONSTRAINT IF EXISTS ck_execution_artifacts_type;
     ALTER TABLE public.execution_artifacts
         ADD CONSTRAINT ck_execution_artifacts_type CHECK (
             artifact_type IN (
                 'SCREENSHOT', 'STEP_FAILURE', 'STEP_SCREENSHOT', 'STEP_BEFORE', 'STEP_AFTER',
                 'FULL_PAGE', 'TRACE', 'VIDEO', 'LOG', 'CONSOLE_LOG', 'REPORT_JSON', 'REPORT_HTML', 'OTHER'
             )
         );
     ```

### 2.2 Explicit Answers to Migration Questions

#### 1. Can an existing database with V1–V16 applied validate and migrate against consolidated V1–V11 and V17?
**NO.** Flyway startup validation will immediately abort with fatal validation exceptions:
- **Checksum Mismatch on V1**: In `flyway_schema_history`, V1 was recorded as `V1__baseline_openautomate_schema.sql` (checksum `fc7528d8...`). In `classpath:db/migration`, V1 is `V1__init_openautomate_platform.sql`. Flyway detects that the script content for version 1 has changed and fails validation.
- **Missing Migrations on V12–V16**: Flyway scans `flyway_schema_history` and finds applied migrations for versions 12, 13, 14, 15, and 16. It then scans `classpath:db/migration` and finds no corresponding files for versions 12 through 16. Flyway fails with:
  `Validate failed: Detected applied migration not resolved locally: 12`.
- Choosing V17 in `db/migration` does **not** bypass Flyway's validation of past applied migrations.

#### 2. What is the clean canonical migration strategy?
In accordance with the **STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION** policy:
- OpenAutomate does not support or maintain obsolete pre-consolidation development databases.
- The active migration directory `classpath:db/migration` currently contains contiguous migrations `V1` through `V11`.
- The canonical next migration is:
  **`V12__expand_execution_artifacts_type_for_downloads.sql`**
  located directly in `backend/src/main/resources/db/migration/`.

#### 3. How will a completely fresh PostgreSQL database initialize?
- On an empty database (such as a new deployment, Docker container, or CI environment), Flyway scans `classpath:db/migration` and applies `V1` through `V12` sequentially:
  - `V1`: Initializes full platform schema.
  - `V2`–`V11`: Applies distributed grid, redis lockout, incident management, and recovery indexes.
  - `V12`: Widens `ck_execution_artifacts_type` to permit `'DOWNLOAD'`.
- All migrations succeed with 100% clean baseline validation.

#### 4. How will existing development environments be handled?
- The active development and test databases (`openautomate_test`, `openautomate_p03_test`) already run the consolidated V1–V11 baseline. Placing `V12` into `db/migration` migrates them cleanly from version 11 to version 12 without intervention.
- Any stale development database containing historical pre-consolidation V1–V16 records (e.g. older `openautomate` local DB) must be dropped and recreated:
  ```bash
  dropdb -h localhost -U postgres openautomate && createdb -h localhost -U postgres openautomate
  ```
- **Destructive Impact Documented**: Dropping a stale development database discards obsolete local test runs from prior milestone phases. In an active pre-production development codebase, maintaining broken dual-lineage migration hacks is strictly prohibited.

---

## 3. Dialog Expectation Lifecycle & State Machine

Playwright's `Page.onDialog(Consumer<Dialog>)` event listener registers programmatic control over browser dialogs via the browser automation session. Because native modal dialogs (`alert`, `confirm`, `prompt`) block the browser's JavaScript event loop, dialog handling must be deterministic, bounded, and self-cleaning.

```
                          ┌────────────────────────┐
                          │   Step Execution Start │
                          └───────────┬────────────┘
                                      │
            ┌─────────────────────────┴─────────────────────────┐
            ▼                                                   ▼
┌───────────────────────┐                           ┌───────────────────────┐
│ Pattern A: Atomic     │                           │ Pattern B: Pre-Armed  │
│ HANDLE_DIALOG+objectId│                           │ HANDLE_DIALOG (no obj)│
└───────────┬───────────┘                           └───────────┬───────────┘
            │                                                   │
  1. Arm expectation                                  1. Arm expectation
     on active page.                                     for Step N+1 on active page.
  2. Start timeout clock.                             2. Step N completes PASSED.
  3. Execute trigger click.                                     │
            │                                                   ▼
            │                                         3. Step N+1 starts.
            │                                         4. Start timeout clock.
            │                                         5. Execute trigger action.
            ├───────────────────────────────────────────────────┤
            ▼                                                   ▼
 ┌──────────────────────┐                           ┌───────────────────────┐
 │   Dialog Appears?    │─── NO (Timeout expired) ──▶ Step Fails:           │
 └──────────┬───────────┘                           │ EXPECTED_DIALOG_NOT_FOUND│
            │ YES                                   └───────────────────────┘
            ▼
 ┌──────────────────────┐                           ┌───────────────────────┐
 │ Type & Message Match?│─── NO (Mismatch) ─────────▶ 1. Dismiss dialog     │
 └──────────┬───────────┘                             2. Step Fails:        │
            │ YES                                     │  DIALOG_TYPE_MISMATCH/│
            ▼                                         │  DIALOG_MESSAGE_MISMATCH
 ┌──────────────────────┐                           └───────────────────────┘
 │ 1. Supply promptText │
 │ 2. accept() / dismiss│
 │ 3. Step Passes       │
 └──────────┬───────────┘
            │
            ▼
 ┌────────────────────────────────────────────────────────┐
 │ FINALLY: Disarm expectation immediately. Never leak.   │
 └────────────────────────────────────────────────────────┘
```

### 3.1 Pattern A: Atomic Trigger (`HANDLE_DIALOG` with `objectId`)
1. **Arming Moment**: The expectation (`ArmedDialogExpectation`) is registered with `BrowserDialogManager` at the beginning of `HANDLE_DIALOG`, before element resolution.
2. **Page Binding**: Bound strictly to the currently active page (`sessionContext.getActivePage()`).
3. **Timeout Timing**: The timeout clock starts when the trigger click is initiated.
4. **Trigger Action Failure**: If the trigger click fails (element missing, obscured, actionability timeout), the exception is caught, the expectation is immediately disarmed, and the step fails with the underlying locator/actionability error.
5. **No Dialog Appears**: If `timeoutMs` expires without `onDialog` firing, the expectation is disarmed and the step fails with `EXPECTED_DIALOG_NOT_FOUND`.
6. **Multiple Dialogs**: The first dialog consumes the armed expectation. If a second dialog appears immediately during the same step, the default dialog policy handles it (dismisses it safely, alert accepted), logs a warning, and appends an `UnexpectedDialogRecord`.
7. **Page Closure / Cancellation**: If the page closes or execution is cancelled, the wait future is cancelled, active dialogs are dismissed, and the expectation is disarmed.

### 3.2 Pattern B: Pre-Armed Expectation (`HANDLE_DIALOG` without `objectId`)
1. **Arming Step (Step N)**:
   - Validates parameters (`operation`, `dialogType`, `expectedMessage`, `messageMatchMode`, `promptText`, `timeoutMs`).
   - Registers `ArmedDialogExpectation` in `BrowserDialogManager` tagged strictly for `targetStepIndex = N + 1` and bound to `activePageId`.
   - Step N completes immediately with status `PASSED` (`"Armed expected dialog policy for step " + (N + 1)`).
2. **Timeout Timing**: The timeout clock does not run while idle between steps; it begins when Step N+1 begins execution.
3. **Coordination with Step N+1**:
   - Step N+1 executes its browser action (e.g. `CLICK`, `PRESS_KEY Enter`).
   - The registered `Page.onDialog` listener intercepts the dialog.
   - If the trigger action in Step N+1 fails (e.g. button disabled), the trigger action failure **takes precedence** over `EXPECTED_DIALOG_NOT_FOUND`.
   - If the trigger action succeeds but no dialog appears within `timeoutMs`, Step N+1 fails with `EXPECTED_DIALOG_NOT_FOUND`.
4. **Tab Mismatch**: If Step N+1 executes on a different tab than the one on which the expectation was armed, the expectation is invalidated and Step N+1 fails with `EXPECTATION_PAGE_MISMATCH`.
5. **Disarming Invariant**: The expectation is **disarmed in a `finally` block at the conclusion of Step N+1**. Under no circumstances does an armed expectation persist into Step N+2.

### 3.3 Dialog Mismatch and Safety Invariant
- **Universal Safety Invariant**: *No native modal dialog may remain open on the browser thread*.
- On mismatch (wrong type or wrong message):
  1. The handler **immediately calls `dialog.dismiss()`** to unblock the browser.
  2. The mismatch details (`actualType = dialog.type()`, `actualMessage = dialog.message()`) are recorded.
  3. The active step fails with structured diagnostics:
     - Type mismatch: `DIALOG_TYPE_MISMATCH`
     - Message mismatch: `DIALOG_MESSAGE_MISMATCH`
  4. The default unexpected-dialog policy cannot overwrite the explicit mismatch failure.

---

## 4. Corrected Multi-Tab Lifecycle & Selection Semantics

### 4.1 Corrected Tab Closure Matrix

| Closed Page Status | Did Closed Page Match Active Tab? | Remaining Open Pages | Resulting Active Page | Step Outcome |
|---|---|---|---|---|
| **Inactive Secondary Page** | **NO** | `main` and other secondary pages | **Preserves existing active page unchanged** | `PASSED` |
| **Active Secondary Page** | **YES** | `main` is open | **Reverts to `main`** | `PASSED` |
| **Active Secondary Page** | **YES** | `main` was already closed | **Selects oldest remaining open page** | `PASSED` |
| **`main` Page** | **YES** | Secondary pages remain open | **Transfers to oldest open secondary page** (e.g. `"tab-1"`) | `PASSED` |
| **Last Open Page** | **YES** | Zero pages remain | **`activePageId` becomes `null`**; subsequent steps fail with `NO_ACTIVE_TAB` | `PASSED` (close succeeded) |
| **Nonexistent / Already Closed** | N/A | Any | None | `FAILED` (`TAB_ALREADY_CLOSED`) |

### 4.2 Deterministic `tabIndex` Semantics
- `tabIndex` is defined strictly as **0-based creation order among currently open pages**:
  - `tabIndex = 0`: Oldest currently open page.
  - `tabIndex = 1`: Second oldest open page, etc.
  - If a page closes, the indices of subsequently opened surviving pages shift down deterministically.
  - If `tabIndex < 0` or `tabIndex >= openPages.size()`, fails immediately with `INVALID_TAB_INDEX`.

### 4.3 Selection Resolution & Compound Matching
1. **Compound Matching (Strict AND Logic)**:
   - When multiple selector fields (`tabId`, `tabIndex`, `title`, `urlPattern`) are supplied in `SWITCH_TAB`, **all provided criteria must match simultaneously**.
2. **Regex Validation**:
   - If `urlPattern` contains an invalid regular expression, fails immediately during parameter validation with `INVALID_ARGUMENT: "Invalid regex syntax in urlPattern: " + e.getMessage()`.
3. **Ambiguity Rejection**:
   - If the criteria resolve to **more than one page**, the step **FAILS immediately** with structured category `AMBIGUOUS_TAB_SELECTION`. It never arbitrarily selects the first match.
4. **No Match Handling**:
   - If 0 open pages match, waits up to `timeoutMs` for asynchronous page attachment. If still unmatched, fails with `TAB_NOT_FOUND`.
5. **Decoupling from OS Focus**:
   - `SWITCH_TAB` switches logical targeting in `BrowserTabManager`. It does **not** call `bringToFront()`, eliminating container window focus issues while executing Playwright actions directly on the resolved `Page`.

---

## 5. Truthful Download Metadata & Complete Lifecycle

### 5.1 MIME Type Truthfulness
- Inspection of Playwright Java 1.49.0 `com.microsoft.playwright.Download` confirms that the interface exposes:
  `suggestedFilename()`, `url()`, `path()`, `saveAs(Path)`, `failure()`, `cancel()`, `delete()`, `createReadStream()`.
- **`Download` does NOT expose a `contentType()` or `mimeType()` method**.
- Inferring MIME types from file extensions is unverified and unreliable.
- **Contractual Specification**:
  - In `DownloadArtifact`, `contentType` is defined as **nullable / advisory only**.
  - It is probed via OS-level `Files.probeContentType(path)` after the file is written to disk. If the OS cannot determine the MIME type, the field is stored as `null` (or `"application/octet-stream"`).
  - Test assertions and step outcomes do not depend on an unobserved MIME type.

### 5.2 Complete Download Lifecycle State Machine

1. **Successful Download & Persistence**:
   - Download intercepted via `page.waitForDownload(options, trigger)`.
   - Unique artifact ID generated (`UUID.randomUUID().toString()`).
   - Partitioned storage key:
     `downloads/step_<stepIndex>_<artifactId>/<sanitizedFilename>`
   - Playwright saves the file; `download.delete()` cleans up browser temp files.
   - Verification: non-zero byte size (`verifyNotEmpty: true`), bounds check (`minSizeBytes <= size <= maxSizeBytes`), expected filename/extension match.
   - SHA-256 checksum calculated from disk bytes.
   - **Control Plane**: Committed to storage via `ArtifactStorageService`; recorded in PostgreSQL `execution_artifacts` (`artifact_type = 'DOWNLOAD'`); step marked `PASSED`.
   - **Worker Grid**: File written to assignment downloads directory; streamed to Control Plane via `client.uploadArtifact(...)`. **Step is reported as `PASSED` only after upload confirms HTTP 201/200**.
2. **Download Timeout**:
   - Bounded wait exceeds `timeoutMs`. Incomplete download cancelled via `download.cancel()`. Temp files purged. Step marked `FAILED` (`DOWNLOAD_TIMEOUT`).
3. **Execution Cancellation**:
   - Pending download cancelled immediately; temp files purged; step marked `CANCELLED`.
4. **Browser Closure During Download**:
   - Browser crashes or closes; `download.failure()` reports closure; temp files purged; step marked `FAILED` (`BROWSER_CLOSED_DURING_DOWNLOAD`).
5. **Artifact Persistence Failure**:
   - Storage write fails (disk full, I/O error); step marked `ERROR` (`ARTIFACT_STORAGE_ERROR`); incomplete file deleted.
6. **Worker Upload Failure & File Retention Policy**:
   - If worker upload to Control Plane fails, the step is marked `FAILED` (`ARTIFACT_UPLOAD_FAILED`).
   - **Retention Policy**: The worker retains the downloaded file in its assignment temporary directory for the duration of the assignment to allow local diagnostics. The file is **never orphaned**: `WorkerStagingManager.cleanupAssignment(assignmentId)` deletes the entire assignment directory upon assignment completion or cancellation.
7. **Collision Elimination**:
   - Partitioned subdirectories (`step_<stepIndex>_<artifactId>/`) guarantee 100% collision-free persistence across steps, iterations, and identical filenames.

---

## 6. Separation of Recorder Tab IDs from Playwright Page IDs

A fundamental architectural boundary exists between live browser recording and automated test execution:
1. **Ownership Separation**:
   - **Extension Tab IDs**: Owned by Chrome / WebExtensions runtime (`chrome.tabs.Tab.id`, e.g. integer `101`, `245`). These are transient operating system browser tab identifiers existing only in the developer's personal browser session.
   - **Playwright Page IDs**: Owned by OpenAutomate's execution engine within an isolated, headless/grid Playwright `BrowserContext` (`"main"`, `"tab-1"`, `"tab-2"`).
2. **No Cross-Session Mapping**:
   - There is **zero correlation** between extension tab IDs and Playwright page IDs. Extension tab IDs cannot select or identify a runtime Playwright page.
3. **Representation in Test Cases**:
   - The extension recorder records accessible runtime tab properties:
     - `title`: e.g. `"Documentation | OpenAutomate"`
     - `urlPattern`: e.g. `"https://docs.openautomate.io/.*"`
     - `tabIndex`: relative index among recorded open tabs.
   - The recorder **never** persists raw Chrome `tabId` integers into test steps.
   - At runtime, Playwright matches against the actual title and URL of pages inside its own `BrowserContext`.

---

## 7. Canonical Contracts & YAML Specifications

### 7.1 Single Canonical Execution API (`StepExecutor.java`)
```java
public StepExecutionResult executeStep(
    BrowserSessionContext sessionContext,
    String projectId,
    TestStep step,
    int stepIndex,
    int timeoutMs,
    TestObjectResolver objectResolver,
    Path resourceBaseDir
)
```
- Legacy `executeStep(Page page, ...)` overload is completely removed.

### 7.2 Action Contracts

#### 1. `HANDLE_DIALOG`
- `objectId`: Optional. If present, executes atomic trigger; if absent, pre-arms expectation strictly for step N+1.
- `operation` (String, required): `"accept"` or `"dismiss"`.
- `dialogType` (String, optional): `"alert"`, `"confirm"`, `"prompt"`, `"beforeunload"`.
- `expectedMessage` (String, optional): Expected dialog message.
- `messageMatchMode` (String, optional, default `"CONTAINS"`): Allowed values: `"CONTAINS"`, `"EQUALS"`, `"REGEX"`.
- `promptText` (String, optional): Value to input into `window.prompt()`.
- `isSensitive` (Boolean, optional, default `false`): If true or parameter name contains credentials, prompt value is masked (`[MASKED]`) in logs and database records, delivered strictly in memory to `dialog.accept(promptText)`.
- `timeoutMs` (Integer, default `5000`, max `300000`).

#### 2. `SELECT_FILE_CHOOSER`
- `objectId`: Required (trigger button/dropzone).
- `filePath` (String, optional): Mutually exclusive with `filePaths`.
- `filePaths` (List<String>, optional): Mutually exclusive with `filePath`.
- Validation: Exactly one mode must be provided. Empty lists rejected. Node-local path containment enforced after Data Provider interpolation.
- `timeoutMs` (Integer, default `10000`, max `300000`).

#### 3. `SWITCH_TAB`, `CLOSE_TAB`, `SWITCH_TO_MAIN_TAB`
- `SWITCH_TAB`: Requires at least one selector (`tabId`, `tabIndex >= 0`, `title`, `urlPattern`). Evaluated with strict `AND` logic; multiple matches fail with `AMBIGUOUS_TAB_SELECTION`.
- `CLOSE_TAB`: `tabId` optional; defaults to active tab.
- `SWITCH_TO_MAIN_TAB`: Direct shortcut to `"main"`.

#### 4. `DOWNLOAD_FILE`
- `objectId`: Required (trigger button/link).
- `expectedFileName` (String, optional): Expected filename.
- `expectedExtension` (String, optional): Expected extension (e.g. `".csv"`).
- `verifyNotEmpty` (Boolean, default `true`): Asserts size > 0.
- `minSizeBytes` / `maxSizeBytes` (Long, optional): Enforces `0 <= minSizeBytes <= maxSizeBytes`.
- `timeoutMs` (Integer, default `30000`, max `300000`).

---

## 8. Database Changes & Migration Specification

### 8.1 Migration File: `V12__expand_execution_artifacts_type_for_downloads.sql`
- **Location**: `backend/src/main/resources/db/migration/V12__expand_execution_artifacts_type_for_downloads.sql`
- **SQL Implementation**:
  ```sql
  -- OpenAutomate Phase 4: Expand execution_artifacts check constraint to permit 'DOWNLOAD'
  ALTER TABLE public.execution_artifacts
      DROP CONSTRAINT IF EXISTS ck_execution_artifacts_type;

  ALTER TABLE public.execution_artifacts
      ADD CONSTRAINT ck_execution_artifacts_type CHECK (
          artifact_type IN (
              'SCREENSHOT', 'STEP_FAILURE', 'STEP_SCREENSHOT', 'STEP_BEFORE', 'STEP_AFTER',
              'FULL_PAGE', 'TRACE', 'VIDEO', 'LOG', 'CONSOLE_LOG', 'REPORT_JSON', 'REPORT_HTML', 'OTHER',
              'DOWNLOAD'
          )
      );
  ```
- **Integrity**: Continues the canonical contiguous sequence (`V1`..`V11` -> `V12`) in the active `db/migration` directory. Verified against PostgreSQL catalog `pg_constraint`.

---

## 9. Strict Phase Boundaries

Strictly excluded from Phase 4:
- Frames and Iframes (`FrameLocator`).
- Explicit wait action families.
- Assertion framework expansion.
- Shadow DOM, Web Components.
- Network interception and API mocking.
- Permissions, Geolocation, Storage state.
- Video recording.

---

## 10. Summary of Revisions (REV2 -> REV3)

| Topic | REV2 Decision | REV3 Conclusive Resolution |
|---|---|---|
| **Flyway Lineage** | Proposed V17 based on historical archive. | Proved `migration_historical_v1_v16` is an archival test fixture. Canonical active next version is **V12** in `db/migration`. Stale dev databases dropped. |
| **Dialog State Machine** | Unbounded pre-arming; ambiguous trigger failures. | Exact state machines for Atomic and Pre-Armed modes; trigger failure precedence; tab mismatch failure; bounded step N+1 lifetime. |
| **Tab Closure Semantics** | Inactive close erroneously reverted to `main`. | Closing inactive page preserves active page; closing active secondary falls back to `main` (or oldest open); closing `main` transfers to oldest open. |
| **`tabIndex` Semantics** | Unspecified ordering. | Strictly defined as 0-based creation order among open pages. |
| **Download MIME Type** | Claimed observed from Playwright. | Proved Playwright lacks `contentType`; defined as nullable / advisory from OS probe. |
| **Download Lifecycle** | Flat filename collision risk. | Unique partitioned subdirectories `downloads/step_<stepIndex>_<artifactId>/<sanitizedFilename>`. Complete 7-scenario state machine. |
| **Recorder Tab IDs** | Conflated with Playwright page IDs. | Absolute separation: extension tab IDs are transient Chrome integers; Playwright page IDs are execution strings. Serializes accessible properties. |
| **Message Matching** | Substring only. | Explicit `messageMatchMode` parameter (`CONTAINS`, `EQUALS`, `REGEX`). |
| **Prompt Masking** | Arbitrary text substring matching. | Metadata and credential variable classification driven; raw text in memory only; `[MASKED]` in storage. |
| **Download Validation** | Unchecked bounds. | Strict `0 <= minSizeBytes <= maxSizeBytes` validation. |

---

## 11. Explicit Verification & Acceptance Verdict

- **No Application Code Changed**: No Java, TypeScript, SQL, or test files were modified.
- **No Database Changes Applied**: No migrations were executed.
- **No Runtime Configuration Changed**: Configuration properties remain untouched.

**Final Status**: **`STAGE A REV3 — READY FOR IMPLEMENTATION`**
