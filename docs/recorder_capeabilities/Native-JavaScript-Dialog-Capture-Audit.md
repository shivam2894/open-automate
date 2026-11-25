# OpenAutomate — Web Recorder Native JavaScript Dialog Capture Audit

**Document Status:** Read-Only Technical Audit  
**Date:** 2026-11-25  
**Target Directory & File:** `docs/recorder_capeabilities/Native-JavaScript-Dialog-Capture-Audit.md`  
**Scope:** Strictly investigative and architectural; zero application source files, manifests, schemas, or configurations were modified during this audit.

---

## Epistemic Classification Legend

Throughout this audit, findings are explicitly categorized as:
- **[VERIFIED FACT]**: Directly observed in repository source code, configuration, or unit test files inspected during this audit.
- **[INFERRED FROM CODE]**: Direct architectural or behavioral consequence logically deduced from verified source code paths.
- **[RECOMMENDATION]**: Engineering proposal derived from audit findings.
- **[UNVERIFIED / EXTERNAL CONSTRAINT]**: Behavior dependent on external browser versions, enterprise policies, or live runtime scenarios not executed during this read-only audit.

---

## 1. Executive Summary

OpenAutomate currently exhibits an **asymmetric capability** between test **execution** and test **recording** for native JavaScript browser dialogs (`window.alert()`, `window.confirm()`, `window.prompt()`, and `beforeunload`):

1. **Test Recording (Web Recorder): NOT SUPPORTED.**  
   - **[VERIFIED FACT]** Neither the active Chrome Extension Web Recorder (`extension/src/content/recorder-agent.ts`, `extension/src/background/service-worker.ts`) nor the legacy server-side Playwright recorder (`WebRecorderSessionWorker.java`, `backend/src/main/resources/recorder/openautomate-recorder-agent.js`) detects, intercepts, or records native JavaScript browser dialogs (`alert`, `confirm`, `prompt`, or `beforeunload`).
   - **[VERIFIED FACT]** `HANDLE_DIALOG` is absent from `SUPPORTED_RECORDER_ACTIONS` in `extension/src/common/constants.ts:66-102`, causing `validateRecordedStepItem()` in `extension/src/common/validation.ts:141-174` to reject any `HANDLE_DIALOG` step if emitted by an agent.
   - **[VERIFIED FACT]** Because `recorder-agent.ts` runs strictly in Chrome's `ISOLATED` content-script world (top frame only, without `allFrames: true`, `"debugger"` permission, or `MAIN`-world prototype instrumentation), native OS-modal browser dialogs produce no DOM events and cannot be observed by existing `document.addEventListener(...)` hooks.

2. **Test Execution (`HANDLE_DIALOG`): FULLY IMPLEMENTED.**  
   - **[VERIFIED FACT]** `execution-core` implements robust, thread-safe, cross-browser (`CHROMIUM`, `FIREFOX`, `WEBKIT`) native dialog handling via `ActionType.HANDLE_DIALOG` (`ActionType.java:42`), `BrowserDialogManager` (`BrowserDialogManager.java`), and `StepExecutor.executeHandleDialog()` (`StepExecutor.java:1893-1945`).
   - **[VERIFIED FACT]** Both **Atomic Trigger** (clicking a trigger element and handling the resulting dialog in a single step) and **Pre-Armed Expectation** (arming step `N` for a dialog triggered by step `N+1`) are implemented, alongside assertion matching (`CONTAINS`, `EQUALS`, `REGEX`), `promptText` input, `isSensitive` masking, and a universal unexpected-dialog safety net.
   - **[VERIFIED FACT]** Backend validation (`TestCaseValidationService.java:561-594`), YAML persistence (`TestCaseFilesystemService.java`), recorded import mapping (`RecordedTestCaseImportService.java:313-321, 888-892`), and Test Case Editor UI (`TestCaseEditor.tsx:3880-4000`) already support `HANDLE_DIALOG`.

3. **Critical Integration Gap Discovered During Audit:**  
   - **[INFERRED FROM CODE]** Even if the recorder were updated to emit a `HANDLE_DIALOG` step *after* recording the triggering `CLICK` step (`[Step 1: CLICK btn, Step 2: HANDLE_DIALOG]`), replaying that sequence would **fail** under the current `StepExecutor` / `BrowserDialogManager` state machine. During Step 1 (`CLICK`), no dialog expectation is armed, so `BrowserDialogManager.handleUnexpectedDialog()` would auto-dismiss `confirm`/`prompt` before Step 2 runs; Step 2 would then arm for Step 3 and either time out (`EXPECTED_DIALOG_NOT_FOUND`) or do nothing.  
   - Therefore, automatic dialog capture **must** either coalesce `(Trigger Action + Dialog Interaction)` into **Atomic `HANDLE_DIALOG` (with `objectId`)** or reorder/synthesize a **Pre-Armed `HANDLE_DIALOG` step *before* the triggering step** during normalization (`RecordedTestCaseImportService.normalizeStepStream()`).

4. **Recommended Architecture:**  
   - **[RECOMMENDATION]** Adopt a **Dual-Channel Browser Extension Capture Strategy** with **Main-World JavaScript Instrumentation (`world: 'MAIN'`, `allFrames: true`, `runAt: 'document_start'`) as the primary zero-friction default**, reserving Chrome DevTools Protocol (`chrome.debugger` / `Page.javascriptDialogOpening`) only as an optional/advanced capability or fallback where `beforeunload` or frozen-prototype edge cases require debugger-level attachment.

---

## 2. Current Architecture

OpenAutomate's recording, authoring, and execution subsystems span four workspace modules:

### 2.1 Active Recording Pipeline (Manifest V3 Chrome Extension + WebApp Bridge)
**[VERIFIED FACT]**
- **Manifest (`extension/manifest.json`):** Declares Manifest V3, background service worker (`background/service-worker.js`), and a `content_scripts` entry for `content/webapp-bridge.js` restricted to OpenAutomate app origins (`localhost`, `127.0.0.1`, `egov-oam.pune.cdac.in`). Permissions are strictly limited to: `["storage", "activeTab", "scripting", "tabs"]`, plus `host_permissions` for `http://*/*` and `https://*/*`.
- **WebApp Communication (`frontend/src/hooks/useExtensionBridge.ts` & `extension/src/content/webapp-bridge.ts`):** The React UI (`WebRecorderSection.tsx`) communicates with the paired extension via exact-origin `window.postMessage` envelopes (`OPENAUTOMATE_WEBAPP` / `OPENAUTOMATE_EXTENSION`), validated at runtime by `validateProtocolEnvelope()` in `extension/src/common/validation.ts:193-359`.
- **Background Orchestrator (`extension/src/background/service-worker.ts`):**
  - On `RECORDER_START` (`lines 710-989`), validates pairing/origin, enforces mutual exclusion with Object Spy, opens a target tab (or uses active tab), waits for `status === 'complete'`, initializes `SessionBufferState` in `chrome.storage` via `initSessionBuffer`, records an initial `OPEN_URL` step, and injects `content/recorder-agent.js` via `chrome.scripting.executeScript({ target: { tabId }, files: ['content/recorder-agent.js'] })`.
  - On `handleTabUpdated` (`lines 360-559`), correlates URL changes with recent interactions (`INTERACTION_NAVIGATION_WINDOW_MS = 10_000`) and re-injects `content/recorder-agent.js` when `changeInfo.status === 'complete'`. Note that `allFrames: true` is **not** passed to `executeScript`.
- **In-Page Agent (`extension/src/content/recorder-agent.ts`):**
  - Executes in Chrome's `ISOLATED` content-script world.
  - Mounts a Shadow DOM floating HUD (`RecorderHud` in `extension/src/content/recorder-hud.ts`).
  - Attaches DOM capturing listeners (`useCapture = true`) on `document` / `window` for: `click`, `focusin`, `input`, `change`, `keydown`, `dblclick`, `scroll` (window), `contextmenu`, `dragstart`, `drop`, `mouseover`, `mouseout`, `blur`, `submit`, and `beforeunload` (used solely to call `flushActiveField(true)`).
  - Extracts 8 canonical locator strategies (`TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `TEXT`, `ALT_TEXT`, `CSS`, `XPATH`) via `locator-engine.ts` and masks sensitive fields using `SENSITIVE_FIELD_REGEX`.
- **Recording Import (`WebRecorderSection.tsx:191-331` & `RecordedTestCaseImportService.java`):**
  - When importing, `WebRecorderSection.tsx` transforms `extensionBridge.recorderSteps` into `ImportRecordedTestCaseRequest` and calls `POST` import API.
  - `RecordedTestCaseImportService.importRecording()` validates canonical payload SHA-256 hashes, runs `normalizeStepStream()` (`lines 440-600`) to deduplicate/coalesce events, creates/reuses `TestObject` YAML files, validates via `TestCaseValidationService`, and commits atomically to Git via `ProjectChangeService`.

### 2.2 Secondary / Legacy Recording Service (Server-Side Playwright)
**[VERIFIED FACT]**
- `WebRecorderController.java`, `WebRecorderSessionService.java`, `WebRecorderSessionWorker.java`, and `backend/src/main/resources/recorder/openautomate-recorder-agent.js` still exist in the backend codebase.
- `WebRecorderSessionWorker` launches headless/headed Chromium directly from the Spring Boot backend (`playwright.chromium().launch(...)`), binds `page.exposeFunction("__openautomate_recorder_event", ...)`, and injects `openautomate-recorder-agent.js`.
- However, `WebRecorderSection.tsx` (`lines 488-640`) enforces the Browser Extension as the sole UI launcher ("Extension Launcher View (Default & Only View when Paired)"), and `WebRecorderSessionWorker.java` registers only `page.onClose` and `page.onFrameNavigated` — it does **not** attach `page.onDialog(...)`.

### 2.3 Execution & Validation Pipeline
**[VERIFIED FACT]**
- **Shared Core (`execution-core`):** Defines `ActionType`, `TestStep`, `BrowserSessionContext`, `BrowserDialogManager`, and `StepExecutor`.
- **Worker / Control Plane Execution:** `BrowserSessionContext` attaches `BrowserDialogManager` (`attachToPage`) to the initial page (`"main"`) and every dynamically created popup/tab via `tabManager.addPageCreatedListener(...)` (`BrowserSessionContext.java:62, 77`).
- **Persistence:** `TestCaseFilesystemService.java` persists `TestCase` and `TestStep` (including `ActionType`, `objectId`, `parameters`, `sensitiveParameterKeys`) atomically to `<projectPath>/tests/<testCaseId>.yaml` via `YAMLMapper`.

---

## 3. Current Recording Capability

### 3.1 Native Dialog Audit Matrix (`alert`, `confirm`, `prompt`)

| Evaluation Criterion | `window.alert()` | `window.confirm()` | `window.prompt()` |
| :--- | :--- | :--- | :--- |
| **1. Detected during recording?** | **No** *(Verified)* | **No** *(Verified)* | **No** *(Verified)* |
| **2. Message text captured?** | **No** *(Verified)* | **No** *(Verified)* | **No** *(Verified)* |
| **3. Dialog type captured?** | **No** *(Verified)* | **No** *(Verified)* | **No** *(Verified)* |
| **4. Accept / Dismiss captured?** | **No** *(Verified)* | **No** *(Verified)* | **No** *(Verified)* |
| **5. Prompt input text captured?** | N/A | N/A | **No** *(Verified)* |
| **6. Converted into recorded step?** | **No** *(Verified)* | **No** *(Verified)* | **No** *(Verified)* |
| **7. Persisted & restored as step?** | N/A (not emitted) | N/A (not emitted) | N/A (not emitted) |
| **8. Can recorder continue after dialog?** | **Yes** *(Inferred)* — click prior to dialog is usually sent before JS blocks; once user clicks OK, DOM listeners resume | **Yes** *(Inferred)* — DOM listeners resume after user closes dialog, though step sequence omits the confirm choice | **Yes** *(Inferred)* — DOM listeners resume after user closes dialog, though input & choice are lost |
| **9. Can recording session become blocked or corrupted?** | **Partially** *(Inferred)* — While dialog is open, page main-thread JS freezes (including `recorder-agent.ts` debounce timers & HUD buttons); if dialog fires inside `click` handler *before* `flushActiveField` completes or before navigation correlation expires, navigation attribution (`INTERACTION_NAVIGATION_WINDOW_MS = 10s`) can drift if user pauses >10s reading the dialog | **Yes (Semantic Corruption)** *(Inferred)* — Subsequent recorded steps depend on whether user clicked OK vs Cancel, yet no `HANDLE_DIALOG` step was captured; replay will trigger `BrowserDialogManager`'s unexpected-dialog auto-dismiss (`false`), diverging from a user's `Accept` (`true`) path | **Yes (Data & Semantic Corruption)** *(Inferred)* — Any downstream DOM state driven by the prompt's returned string will not exist during replay because `promptText` was never recorded and `BrowserDialogManager` will auto-dismiss unexpected prompts as `null` |
| **10. Differs across browser engines?** | Recorder only runs in Chromium via Chrome Extension MV3 (also Chromium in legacy `WebRecorderSessionWorker`); Firefox/WebKit recording does not exist *(Verified)* | Same *(Verified)* | Same *(Verified)* |

### 3.2 Classification of Browser Dialog & Modal Categories

To avoid misclassifying DOM overlays as native dialogs, OpenAutomate's capabilities are strictly separated across four categories:

| Category | Examples | Part of Page DOM? | Recorded by Current Extension? | Execution Support in `execution-core` |
| :--- | :--- | :--- | :--- | :--- |
| **1. Native JavaScript Browser Dialogs** | `window.alert()`, `window.confirm()`, `window.prompt()`, `beforeunload` confirmation | **No** (OS/browser-chrome modal, halts page JS loop) | **No** *(Verified)* | **Yes** — `ActionType.HANDLE_DIALOG` via `BrowserDialogManager` (`page.onDialog`) |
| **2. HTML-Based Modals & Overlays** | React/MUI/AntD `<div role="dialog">`, cookie banners, Bootstrap modals, custom confirmation popups | **Yes** (standard DOM subtree) | **Yes** — recorded as normal `CLICK` / `SET_TEXT` / composite actions *(Verified)* | **Yes** — standard `CLICK`, `SET_TEXT`, `WAIT_FOR_*`, `VERIFY_*` |
| **3. Browser-Native Permission Dialogs** | Geolocation, Camera, Microphone, Notifications, Clipboard (`navigator.permissions` / Chrome permission prompts) | **No** (browser chrome permission prompt, outside DOM and outside `page.onDialog`) | **No** *(Verified)* | **Partial (Proactive)** — `GRANT_PERMISSIONS` / `CLEAR_PERMISSIONS` (`BrowserPermissionStrategyHandler.java`), not reactive prompt clicking |
| **4. Other Browser/OS Native UI** | OS File Open dialog (`<input type="file">`), Download Save-As bar, HTTP Basic Auth prompt, Autofill/Save-Password bubble | **No** (except `<input type="file">` trigger element in DOM) | **Partial** — `<input type="file">` `change` event captures `UPLOAD_FILE` (`recordedFileName`, `unassociated: true`); HTTP Basic Auth / Save-Password / Print dialogs are **not** captured *(Verified)* | **Partial** — `UPLOAD_FILE`, `SELECT_FILE_CHOOSER` (`page.onFileChooser`), `DOWNLOAD_FILE` (`page.onDownload`); HTTP Auth / Print / OS Save-Password not modeled |

---

## 4. Existing `HANDLE_DIALOG` Execution Implementation

**[VERIFIED FACT]** The execution engine already contains a complete, enterprise-grade `HANDLE_DIALOG` implementation across `execution-core` and `backend`:

### 4.1 Action Contract & Parameters
- **Enum (`execution-core/.../ActionType.java:42, 116-122`):** `ActionType.HANDLE_DIALOG`. `requiresObject()` explicitly returns `false` because `objectId` is optional (required for Pattern A atomic trigger, omitted for Pattern B pre-armed expectation).
- **Idempotency (`StepExecutor.java:91-92`):** `isNonIdempotent()` returns `true` for `HANDLE_DIALOG`, preventing blind automatic retries after dispatch.
- **Supported Parameters (`StepExecutor.java:1895-1916`, `TestCaseValidationService.java:561-594`, `TestCaseEditor.tsx:3880-3999`):**
  - `operation`: `"accept"` or `"dismiss"` (case-insensitive; defaults to `"accept"` if omitted). Validated by `TestCaseValidationService` (`Set.of("accept", "dismiss")`, unless parameterized `${...}`).
  - `dialogType` *(optional)*: `"alert"`, `"confirm"`, `"prompt"`, `"beforeunload"` (case-insensitive). If specified, mismatch fails with `DIALOG_TYPE_MISMATCH`.
  - `expectedMessage` *(optional)*: String or regex pattern checked against `dialog.message()`.
  - `messageMatchMode` *(optional, default `"CONTAINS"`)*: `"CONTAINS"`, `"EQUALS"`, or `"REGEX"` (validates regex syntax at save time in `TestCaseValidationService.java:582-592`).
  - `promptText` *(optional)*: Submitted via `dialog.accept(promptText)` when `operation` is `"accept"`.
  - `isSensitive` *(optional boolean)*: When `true`, masks `promptText` in `BrowserDialogManager` logs (`[MASKED]`, `BrowserDialogManager.java:234`), and `ExecutionReportExporter.java:29` includes `promptText` in its redaction regex pattern (`(?i)(['"]?(?:password|passwd|pwd|secret|token|promptText)['"]?...)`).
  - `timeoutMs` *(optional integer)*: Overrides step timeout (defaults to step `timeoutMs` > 0 else `5000` ms).

### 4.2 Playwright Listener Registration & Lifecycle (`BrowserDialogManager.java`)
- **Registration (`BrowserSessionContext.java:62, 77` & `BrowserDialogManager.java:161-167`):** Every Playwright `Page` (initial `"main"` page and every popup/new tab created via `BrowserTabManager`) invokes `dialogManager.attachToPage(page, pageId)`, registering `page.onDialog(dialog -> handleDialogEvent(dialog, pageId))`.
- **Two Execution Patterns (`StepExecutor.java:1920-1944` & `StepExecutor.java:342-356, 556-563`):**
  - **Pattern A — Atomic Trigger (`objectId` present):**
    1. Calls `dialogManager.armAtomicExpectation(activePageId, ...)` **before** resolving/clicking `objectId`.
    2. Resolves locator and executes `resolved.getLocator().click(...)`.
    3. Calls `dialogManager.awaitExpectation(exp, effectiveTimeout)` waiting on `CompletableFuture<DialogHandlingResult>`.
    4. `finally` block always invokes `dialogManager.disarmExpectation()`.
  - **Pattern B — Pre-Armed Expectation (`objectId` null/blank):**
    1. `HANDLE_DIALOG` at `stepIndex` calls `dialogManager.armPreArmedExpectation(stepIndex + 1, activePageId, ...)`, and Step `N` completes immediately (`PASSED`).
    2. When `StepExecutor.executeStep()` executes step `N + 1`, lines `342-355` detect `armedExp.getTargetStepIndex() == stepIndex`, verify `armedExp.appliesToPage(activePageId)` (else throw `EXPECTATION_PAGE_MISMATCH`), execute step `N + 1`'s Playwright action, and then lines `556-562` call `dialogManager.awaitExpectation(...)` inside a `try/finally` block that **always** calls `dialogManager.disarmExpectation()`—preventing expectation leaks into step `N + 2` even if step `N + 1` fails.

### 4.3 Mismatch, Timeout, Unexpected Dialogs, and Cleanup
- **Universal Safety Dismissal on Mismatch (`BrowserDialogManager.java:194-224`):** If an armed expectation matches the page, `markConsumed()` atomically claims it (`AtomicBoolean`). If `dialogType` or `expectedMessage` mismatches, `BrowserDialogManager` **immediately calls `dialog.dismiss()`** before completing the future with failure (`DIALOG_TYPE_MISMATCH` or `DIALOG_MESSAGE_MISMATCH`), ensuring the Playwright browser thread never freezes.
- **Cross-Page Safety (`lines 179-192`):** If a dialog appears on `pageId != expectedPageId` while armed, it dismisses immediately and fails with `EXPECTATION_PAGE_MISMATCH`.
- **Page Closure Safety (`lines 370-387`):** `BrowserSessionContext` hooks `tabManager.addPageClosedListener` to invoke `dialogManager.onPageClosed(pageId)`, immediately failing any armed expectation with `PAGE_CLOSED`.
- **Timeout (`lines 331-345`):** If no dialog triggers within `timeoutMs`, `Future.get()` throws `TimeoutException`, mapped to `DialogExecutionException("EXPECTED_DIALOG_NOT_FOUND", ...)`. Note that if step `N+1` itself fails (e.g., `LOCATOR_RESOLUTION_FAILED`), step `N+1` throws before `awaitExpectation()` runs, and `finally` disarms cleanly—preserving trigger-failure precedence (`StepExecutorTest.java:2499-2516`).
- **Unexpected Dialog Policy (`BrowserDialogManager.java:256-271`):** When no expectation is armed (`currentExpectation == null`), `handleUnexpectedDialog()` auto-accepts `alert` (`dialog.accept()`) and auto-dismisses `confirm`, `prompt`, and `beforeunload` (`dialog.dismiss()`), logging a warning and appending an `UnexpectedDialogRecord` in memory. *(Note: `getUnexpectedDialogs()` is defined on `BrowserDialogManager`, but grep across `execution-core/`, `backend/`, and `worker/` confirms no report exporter currently surfaces `unexpectedDialogs` in execution reports.)*

### 4.4 Existing Test Coverage & Direct Reusability Assessment
- **[VERIFIED FACT]** `execution-core/src/test/java/com/openautomate/service/execution/StepExecutorTest.java:2282-2519` contains 5 comprehensive integration tests against a live local server and real Playwright browsers:
  1. `testPhase4_HandleDialog_Alert_CrossBrowser` (Chromium, Firefox, WebKit; both Pattern A & Pattern B)
  2. `testPhase4_HandleDialog_Confirm_AcceptAndDismiss`
  3. `testPhase4_HandleDialog_Prompt_InputAndSensitive`
  4. `testPhase4_HandleDialog_MismatchesAndUniversalSafetyDismissal`
  5. `testPhase4_HandleDialog_TimeoutAndPrecedence`
  *(Caveat: These tests were inspected in source code during this audit, not re-executed in this read-only turn.)*
- **Can the execution implementation be reused directly to *execute* recorded `HANDLE_DIALOG` steps?**
  - **Yes**, `StepExecutor` / `BrowserDialogManager` / `TestCaseValidationService` / `RecordedTestCaseImportService` / `TestCaseEditor` **already accept and execute `HANDLE_DIALOG` steps without changing the execution core**—**provided** the recorder generates valid `HANDLE_DIALOG` parameters (`operation` lowercase/uppercase `"ACCEPT"`/`"DISMISS"`, `dialogType`, `expectedMessage`, `promptText`) **and** orders/coalesces the step as either **Atomic (`objectId` = trigger element)** or **Pre-Armed (positioned immediately *before* the triggering step)**.

---

## 5. Source Code Evidence

| Component | File Path | Key Symbols / Lines | Verified Role / Observation |
| :--- | :--- | :--- | :--- |
| Extension Manifest | `extension/manifest.json` | `lines 20-47` | MV3; permissions `storage`, `activeTab`, `scripting`, `tabs`; **no `debugger` permission**; no `MAIN` world content scripts |
| Recorder Action Registry | `extension/src/common/constants.ts` | `SUPPORTED_RECORDER_ACTIONS` (`lines 66-102`) | Lists 30 supported actions; **`HANDLE_DIALOG` is missing** |
| Extension Types | `extension/src/common/types.ts` | `RecordedStepItem` (`lines 160-236`), `ExtensionMessageType` (`lines 260-315`) | Has `operation`, `parameters`, `locators`, `targetDescription`, but no dialog-specific fields or message types |
| Extension Protocol Validation | `extension/src/common/validation.ts` | `validateRecordedStepItem()` (`lines 141-174`) | Rejects any step whose `action` is not in `SUPPORTED_RECORDER_ACTIONS` |
| Extension Service Worker | `extension/src/background/service-worker.ts` | `RECORDER_START` (`710-989`), `handleTabUpdated` (`360-559`), `RECORDER_EVENT` (`1272-1463`) | Injects `recorder-agent.js` into top frame only (no `allFrames: true`); no `chrome.debugger` listeners; deduplicates/coalesces text & composite steps |
| Extension Recorder Agent | `extension/src/content/recorder-agent.ts` | Event listeners (`lines 433-1126`), `dispatchRecordedAction()` (`lines 319-394`) | Isolated world; listens only to DOM events + `beforeunload` flush; no `alert`/`confirm`/`prompt` wrapper |
| Extension Recorder HUD | `extension/src/content/recorder-hud.ts` | `RecorderHud` (`lines 18-410`) | Shadow DOM pill (`#openautomate-recorder-hud-host`) showing status, step count, toast, pause/resume/stop/discard |
| Extension Cross-Frame Protocol | `extension/src/content/frame-discovery.ts` | `FrameDiscoveryManager` (`lines 1-333`) | Explains Isolated vs Main world trust boundary (`lines 4-29`); currently used for Spy cross-frame inspection, not `recorder-agent.ts` |
| Frontend Extension Bridge | `frontend/src/hooks/useExtensionBridge.ts` | `useExtensionBridge()` (`lines 63-1142`) | Relays `RECORDER_*` messages between React UI and `webapp-bridge.js` |
| Frontend Recorder UI | `frontend/src/components/recorder/WebRecorderSection.tsx` | `executeImportRecording()` (`lines 191-331`), `getActionBadgeColor()` (`lines 333-386`) | Maps `s.parameters`, `s.operation`, `s.locators` into `ImportRecordedTestStep`; `HANDLE_DIALOG` lacks badge color styling |
| Frontend Types & Editor | `frontend/src/types/index.ts`, `frontend/src/components/tests/TestCaseEditor.tsx` | `ActionType` (`index.ts:176`), `HANDLE_DIALOG` editor UI (`TestCaseEditor.tsx:101, 1416, 1472, 3880-4000`) | Full editor UI for `operation`, `dialogType`, `expectedMessage`, `messageMatchMode`, `promptText`, `isSensitive`, optional trigger `objectId` |
| Backend Recorder Import | `backend/src/main/java/com/openautomate/service/recorder/RecordedTestCaseImportService.java` | `doImport()` (`lines 313-321`), `normalizeStepStream()` (`lines 440-600`), `buildStepName()` (`lines 888-892`), `buildStepParameters()` (`lines 1108-1110`) | Already resolves optional `objectId` for `HANDLE_DIALOG`, names it `"Handle dialog (...)"`, and preserves `parameters`; **`normalizeStepStream()` has no `(Trigger + Dialog)` coalescing/reordering** |
| Legacy Server Recorder | `backend/src/main/java/com/openautomate/service/recorder/WebRecorderSessionWorker.java` | `start()` (`lines 85-204`) | Launches Chromium Playwright session with `onClose` & `onFrameNavigated`; **no `page.onDialog()`** |
| Backend Step Validation & YAML | `backend/src/main/java/com/openautomate/service/TestCaseValidationService.java`, `TestCaseFilesystemService.java` | `TestCaseValidationService` (`lines 134, 561-594`), `TestCaseFilesystemService` (`lines 73-100`) | Validates `HANDLE_DIALOG` params & optional `objectId`; YAML persists `TestStep` generically |
| Execution Dialog Engine | `execution-core/src/main/java/com/openautomate/service/execution/BrowserDialogManager.java` | `attachToPage()` (`161-167`), `handleDialogEvent()` (`169-254`), `handleUnexpectedDialog()` (`256-271`), `armAtomicExpectation()` / `armPreArmedExpectation()` (`296-321`) | Registers `page.onDialog`; manages atomic & pre-armed expectations via `CompletableFuture`, auto-dismisses mismatches/unexpected dialogs |
| Execution Step Dispatcher | `execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java` | `isNonIdempotent()` (`91`), pre-arm check (`342-355, 556-563`), `executeHandleDialog()` (`1893-1945`) | Executes Pattern A (atomic click + await) and Pattern B (pre-arm for `stepIndex + 1`) |
| Dialog Execution Tests | `execution-core/src/test/java/com/openautomate/service/execution/StepExecutorTest.java` | `lines 2282-2519` | 5 tests covering Alert (3 engines), Confirm (Accept/Dismiss), Prompt (text + sensitive), Mismatch safety dismissal, Timeout & Failure precedence |

---

## 6. Recording Architecture Options

### 6.1 Approach A — Chrome DevTools Protocol (`chrome.debugger`)

Chrome MV3 extensions can request the `"debugger"` permission and attach to the recorded `tabId` via `chrome.debugger.attach({ tabId }, '1.3')`, enabling `Page.enable` and listening to `chrome.debugger.onEvent` for `Page.javascriptDialogOpening` and `Page.javascriptDialogClosed`.

- **Captured Telemetry (CDP Events):**
  - `Page.javascriptDialogOpening`: `{ url, frameId, message, type ('alert'|'confirm'|'prompt'|'beforeunload'), hasBrowserHandler, defaultPrompt }`.
  - `Page.javascriptDialogClosed`: `{ result (boolean: true=accepted, false=dismissed), userInput (string: text entered in prompt) }`.
- **Evaluation Against OpenAutomate Architecture:**
  - **Permissions:** Requires adding `"debugger"` to `extension/manifest.json` `permissions`. Currently **not used** anywhere in `extension/`.
  - **Compatibility with Recording Lifecycle:** Service worker already owns `buffer.tabId` (`service-worker.ts:743, 935`). `chrome.debugger.attach` can occur in `RECORDER_START` and `detach` in `RECORDER_STOP` / `RECORDER_DISCARD` / `onRemoved`.
  - **Trigger Association:** `Page.javascriptDialogOpening` arrives in the service worker directly after `RECORDER_EVENT` (`CLICK`, `SET_TEXT`, `PRESS_KEY`, etc.), allowing time-window + `frameId` correlation with `buffer.lastInteractionStepSequence` (similar to `INTERACTION_NAVIGATION_WINDOW_MS` for `OPEN_URL` correlation).
  - **Browser Compatibility:** Chromium/Edge only (extension already targets Chromium).
  - **Enterprise & UX Restrictions (Major Drawbacks):**
    1. **Global Chrome Infobar Warning:** Attaching `chrome.debugger` displays an un-dismissible browser-wide banner: *"OpenAutomate Test Recorder & Spy started debugging this browser"* (with a "Cancel" button that detaches the debugger mid-recording).
    2. **DevTools Conflict:** Only **one** debugger client can attach to a tab in standard Chrome usage unless carefully coordinated; opening Chrome DevTools (`F12`) while recording commonly detaches `chrome.debugger` (`onDetach` reason `'canceled_by_user'` or `'target_closed'`), breaking dialog capture whenever a QA engineer inspects the page.
    3. **Enterprise Policy & Store Rejection Risk:** Many corporate Chrome policies block `"debugger"` via `ExtensionSettings` or `DeveloperToolsAvailability = 2` (disallowing DevTools/debugger APIs), and Chrome Web Store reviews apply strict scrutiny to `"debugger"`.
    4. **MV3 Service Worker Sleep & Detach Cleanup:** If the MV3 service worker terminates while idle, `chrome.debugger` attachment state must be managed carefully; uncleaned attachments linger until the tab closes.

### 6.2 Approach B — Main-World JavaScript Instrumentation (`world: 'MAIN'`)

In Chrome Manifest V3, an extension can inject a tiny instrumentation script into the page's **`MAIN` world** (using `chrome.scripting.executeScript({ target: { tabId, allFrames: true }, world: 'MAIN', ... })` or `chrome.scripting.registerContentScripts` with `world: 'MAIN'`, `runAt: 'document_start'`, `allFrames: true`), wrapping `window.alert`, `window.confirm`, and `window.prompt`:

```javascript
// Conceptual instrumentation (NOT implemented)
const origConfirm = window.confirm;
window.confirm = function(message) {
  const startTs = Date.now();
  const result = origConfirm.apply(this, arguments); // Shows real native dialog & blocks until user responds
  window.dispatchEvent(new CustomEvent('__oa_native_dialog__', {
    detail: { dialogType: 'confirm', message: String(message ?? ''), operation: result ? 'ACCEPT' : 'DISMISS', timestamp: startTs }
  }));
  return result;
};
```

- **Evaluation Against OpenAutomate Architecture:**
  - **Permissions:** Requires **zero new permissions**! `extension/manifest.json` already has `"scripting"`, `"tabs"`, `"activeTab"`, and `host_permissions` (`http://*/*`, `https://*/*`). Chrome MV3 supports `world: 'MAIN'` natively via `"scripting"`.
  - **Preservation of Original Dialog Behavior & Return Values:**
    - Calling `origAlert.apply(this, arguments)`, `origConfirm.apply(this, arguments)`, or `origPrompt.apply(this, arguments)` displays the **authentic native browser dialog** to the user.
    - The browser pauses synchronously inside `orig*.apply(...)` until the user clicks OK/Cancel or enters text.
    - Immediately upon user dismissal, the wrapper receives the exact boolean (`confirm`), exact string or `null` (`prompt`), or completion (`alert`), preserving 100% of the website's intended JavaScript state!
  - **Relay to Isolated World:** Because `CustomEvent` dispatched on `window` (with serialized `detail`, never sharing mutable objects or prototypes) crosses the `MAIN` ↔ `ISOLATED` world boundary on the same document Window, `recorder-agent.ts` (running in `ISOLATED` world) receives the event and forwards `RECORDER_EVENT` to `service-worker.ts` via tamper-proof `chrome.runtime.sendMessage`.
  - **Trust & Spoofing Mitigation (`frame-discovery.ts` threat model):** As documented in `extension/src/content/frame-discovery.ts:15-20`, page-world scripts can observe/emit `CustomEvent`s on `window`. Using a per-injection randomized event name/channel token passed via `args` of `chrome.scripting.executeScript(..., world: 'MAIN', func: ..., args: [channelToken])` (or gating acceptance on active recording state + recent interaction) prevents accidental noise, though a malicious page explicitly targeting the extension could still spoof events from `MAIN` world (acceptable threat profile when recording an untrusted AUT, as the user explicitly chooses to record interactions on that page).
  - **Limitations of Main-World Instrumentation:**
    1. **Cannot Capture `beforeunload`:** Native `beforeunload` confirmation dialogs are triggered by setting `event.returnValue` or returning a string from a `beforeunload` listener—not by calling a `window.*` function.
    2. **Early Caching Race:** If an application caches `const nativeAlert = window.alert;` before the wrapper installs, calls to `nativeAlert()` bypass the wrapper. Mitigated by registering a dynamic `MAIN`-world content script with `runAt: 'document_start'` before page navigation commits (`chrome.scripting.registerContentScripts` or `webNavigation.onCommitted`).
    3. **Cross-Origin / Sandboxed Iframes:** Requires `allFrames: true` in both `MAIN`-world wrapper injection and `recorder-agent.js` injection; sandboxed iframes without `allow-scripts` cannot run JS (nor trigger `alert`), while sandboxed iframes without `allow-modals` cannot show dialogs anyway.
    4. **Prototype Modification Risk:** Strict pages inspecting `window.alert.toString()` or freezing `window` properties (`Object.defineProperty(window, 'alert', { writable: false })`) could detect or block overwriting. Using `Object.defineProperty` carefully with `try/catch` and preserving `.toString` metadata reduces footprint.

### 6.3 Approach C — Other Viable Approaches

1. **Hybrid Architecture (Main-World Instrumentation Default + Optional CDP Toggle):**
   - **[RECOMMENDATION]** Use `MAIN`-world instrumentation (`runAt: 'document_start'`, `allFrames: true`) as the default mechanism so 99% of `alert`, `confirm`, and `prompt` interactions are captured seamlessly with zero extra permissions, no infobar, and full DevTools compatibility. Optionally allow an advanced user setting ("Enable CDP Dialog Capture for `beforeunload` / Strict Frames") if `debugger` permission is granted as an `optional_permission` in MV3 (`optional_permissions: ["debugger"]` requested via `chrome.permissions.request(...)` only when opted in).
2. **Server-Side Playwright Recorder (`WebRecorderSessionWorker` + `page.onDialog`):**
   - `WebRecorderSessionWorker.java` already owns a real Playwright `Page` where `page.onDialog(dialog -> ...)` captures all 4 dialog types (`alert`, `confirm`, `prompt`, `beforeunload`) across all frames without touching page JS prototypes.
   - **Why it is NOT viable as the primary path today:** `WebRecorderSection.tsx` has retired the Playwright recorder UI in favor of the Chrome Extension (`Extension Launcher View (Default & Only View when Paired)`). Furthermore, during headless/remote Playwright recording, the human user cannot see or click a native browser dialog unless OpenAutomate streams the browser viewport and builds a custom remote UI dialog modal in React that blocks the Playwright `onDialog` callback until the user responds over HTTP/WebSocket.

### 6.4 Comparative Matrix

| Dimension | Approach A: CDP (`chrome.debugger`) | Approach B: Main-World JS (`world: 'MAIN'`) | Approach C-1: Hybrid (Main-World + `optional_permissions` CDP) | Approach C-2: Playwright `WebRecorderSessionWorker` |
| :--- | :--- | :--- | :--- | :--- |
| **Captures `alert`/`confirm`/`prompt`** | Yes | Yes | Yes | Yes (if interactive UI exists) |
| **Captures `beforeunload`** | Yes | No (functionally not a `window.*` call) | Optional (when CDP opted in) | Yes |
| **Extra Manifest Permissions** | `"debugger"` (high-friction warning) | **None** (`"scripting"` already present) | None by default; `"debugger"` optional | N/A |
| **Chrome Infobar Disruption** | Yes ("started debugging this browser") | **No** | No by default | N/A (server browser) |
| **DevTools (`F12`) Conflict** | High (user DevTools detaches debugger) | **None** | None by default | N/A |
| **Enterprise Policy Friction** | High (`DeveloperToolsAvailability` blocks) | **Low** | Low | Server-managed |
| **Prompt Input Capture** | Via `javascriptDialogClosed.userInput` *(Verify per Chrome version)* | **100% deterministic** (direct return value of `origPrompt`) | **100% deterministic** | Requires custom React modal |
| **Fit With Current OpenAutomate UI** | Moderate | **Excellent** (extension-first architecture) | **Excellent** | Poor (legacy/headless backend path) |

---

## 7. Technical Risks and Limitations

1. **Synchronous JS Thread Freeze & Timing Race with `CLICK` / `SET_TEXT` Flushing:**
   - **[INFERRED FROM CODE]** When a user clicks a button whose `onclick` handler calls `window.alert(...)` or `window.confirm(...)` synchronously, the browser executes `document.addEventListener('click', ..., true)` **in capture phase (`useCapture = true`, `recorder-agent.ts:627`)** *before* the element's bubble-phase `onclick` or framework handler runs!
   - **Implication:** The `CLICK` event's `chrome.runtime.sendMessage({ type: 'RECORDER_EVENT' })` is dispatched *before* the dialog freezes the page, **OR** if the alert is triggered during a capture-phase/inline handler or via `focus`/`blur`/`change`, `sendMessage` callback (`hud.updateState`) won't fire until the user dismisses the dialog.
   - **Debounce Hazard:** If typing in an `<input>` triggers `onblur` → `alert()` (`recorder-agent.ts:1076-1086`), `flushActiveField(true)` sends `SET_TEXT` just before the dialog opens; however, if `input` debounce (`300ms`) was still pending and another event triggers an alert, `clearTimeout` / callback execution pauses until the dialog closes.

2. **Navigation Window Expiration (`INTERACTION_NAVIGATION_WINDOW_MS`):**
   - **[VERIFIED FACT]** `service-worker.ts:67, 393` correlates page navigation with the last interaction only if `(now - lastInteractionTime) < 10_000` (10 seconds).
   - **[INFERRED FROM CODE]** If a `confirm("Submit order?")` stays open for 12 seconds while the user reads it, and clicking "OK" causes a page redirect, `lastInteractionTimestamp` from the `CLICK` will have expired (>10s), potentially creating a spurious standalone `OPEN_URL` step unless the `HANDLE_DIALOG` event refreshes `buffer.lastInteractionTimestamp = now`.

3. **Lack of `allFrames: true` Injection in Current Extension:**
   - **[VERIFIED FACT]** `service-worker.ts:502, 954` injects `recorder-agent.js` without `allFrames: true`. Any `alert()`, `confirm()`, or `prompt()` triggered from inside an `<iframe>` will be missed completely unless both `MAIN`-world instrumentation and `recorder-agent.js` support multi-frame injection (`allFrames: true`, plus `frameAncestry` / `framePath` tracking).

4. **Step Ordering Mismatch With `StepExecutor` / `BrowserDialogManager`:**
   - **[VERIFIED FACT]** During recording, the physical chronological order of completion is: `(1) User clicks button` → `(2) Native dialog opens and user accepts/dismisses it`.
   - **[VERIFIED FACT]** During execution (`StepExecutor.java:342-355, 1920-1944`), `HANDLE_DIALOG` **must** execute *atomically with* the trigger (`objectId` set) or *immediately before* the trigger (`objectId` null, pre-armed for `stepIndex + 1`). Emitting `[CLICK, HANDLE_DIALOG]` in naive chronological order breaks replay.

5. **Security & Privacy of Captured `prompt()` Input:**
   - **[VERIFIED FACT]** `recorder-agent.ts:91-114, 344-347` strictly scrubs sensitive `<input>` values (`password`, `token`, `otp`, `cvv`, etc.) on the client before transmission.
   - **[INFERRED FROM CODE]** A `window.prompt("Enter PIN / API Token")` does not have an `<input>` DOM element for `isSensitiveField(el)` heuristics! If the prompt message asks for a secret/password/PIN, the recorder should run `SENSITIVE_FIELD_REGEX` against the dialog `message` (and offer a mask/redact toggle) and leverage `HANDLE_DIALOG`'s existing `isSensitive` parameter (`StepExecutor.java:1905-1908`).

6. **CSP / Prototype Freezing / Non-Standard Embedded Contexts:**
   - **[INFERRED FROM CODE]** Even in `MAIN` world, pages using `Object.freeze(window)` or checking native function signatures (`window.alert.toString()`) could resist instrumentation; Chrome Extension MV3 `world: 'MAIN'` via `chrome.scripting` bypasses page script-tag CSP restrictions (`script-src 'self'`), avoiding inline `<script>` CSP violations.

7. **Browser Dialogs Triggered on Page Load (`DOMContentLoaded`) or Asynchronous Timers:**
   - **[INFERRED FROM CODE]** If a page calls `alert()` immediately on page load (before `document_start`? No — `document_start` runs before DOM scripts; before `RECORDER_START` attaches if user attaches to an already-open tab, yes) or via `setTimeout` unrelated to a button click, there is no triggering `CLICK` step to coalesce into Atomic Pattern A. Such dialogs must be emitted as standalone Pre-Armed `HANDLE_DIALOG` before the navigation (`OPEN_URL`) or wait step, or handled carefully during normalization.

---

## 8. Recording-Time Dialog Resolution Strategy

A native dialog blocks the browser until resolved. How the recorder handles resolution directly determines test fidelity and data safety:

1. **NEVER Auto-Accept or Auto-Dismiss During Recording:**
   - **[RECOMMENDATION]** The recorder **must never** silently auto-accept (`ACCEPT`) or auto-dismiss (`DISMISS`) native dialogs during interactive recording.
   - **Rationale:** Auto-accepting a `confirm("Delete this production customer?")` could destructively delete data, submit forms, or mutate server state without user consent. Auto-dismissing prevents the user from recording an acceptance path altogether.

2. **Capture the Real Human User Interaction (Recommended Strategy):**
   - **[RECOMMENDATION]** Allow the real native browser dialog to appear normally so the human tester sees the exact website prompt and clicks **OK**, **Cancel**, or types into the **Prompt** input box.
   - Under **Main-World Instrumentation**, calling `origAlert` / `origConfirm` / `origPrompt` naturally delegates resolution to the human user and captures the exact outcome (`ACCEPT` vs `DISMISS`, `promptText`, `dialogType`, `message`) as soon as the user acts—with **zero artificial UI overlay** needed and **zero side-effect alteration**!
   - Under **CDP (`chrome.debugger`)**, if enabled, the debugger must **not** auto-call `Page.handleJavaScriptDialog`, allowing the human to interact with the native browser dialog directly while listening to `Page.javascriptDialogOpening` + `Page.javascriptDialogClosed` *(exact Chrome behavior to be verified in prototype testing)*.

3. **Handling Unexpected Dialogs, Cascading Dialogs, & Recording Failure Mid-Dialog:**
   - **Cascading Dialogs:** If clicking OK on a `confirm` triggers a follow-up `alert("Deleted!")`, Main-World wrappers capture each call cleanly on the call stack and emit sequential events in exact execution order (`confirm` first, `alert` second).
   - **Extension/Session Stopped While Dialog Is Open:** If the user discards/stops recording from the WebApp tab while a native dialog is open on the target tab, `chrome.tabs.sendMessage(tabId, { type: 'RECORDER_FLUSH' })` will time out after `350ms` (`service-worker.ts:1144`) — this is already safely bounded! `service-worker.ts` transitions `sessionBuffer` to `STOPPED`/`IDLE`, so when the user later closes the native dialog, `RECORDER_EVENT` is cleanly ignored (`buffer.status !== 'RECORDING'`, `service-worker.ts:1297`).
   - **Deduplication:** Both `alert()` (single completion) and `confirm()`/`prompt()` (one invocation per wrapper call) execute once per native dialog. Pairing each event with a monotonic `dialogInvocationId` in the wrapper prevents duplicate recording across multiple frames or listeners.

---

## 9. Integration With the Existing Test Step Model

### 9.1 Target Step Representation

The captured dialog maps cleanly to the existing `ActionType.HANDLE_DIALOG` model:

**Option 1 — Atomic Trigger Step (Preferred when triggered immediately by an interactive element such as `CLICK` / `DOUBLE_CLICK` / `SUBMIT`):**
```json
{
  "action": "HANDLE_DIALOG",
  "objectId": "<resolved-btn-object-id>",
  "name": "Handle confirm (ACCEPT) via Delete Button",
  "parameters": {
    "operation": "ACCEPT",
    "dialogType": "CONFIRM",
    "expectedMessage": "Are you sure you want to delete this record?",
    "messageMatchMode": "EQUALS"
  }
}
```

**Option 2 — Pre-Armed Step (Fallback when triggered by `SET_TEXT`, `SELECT_OPTION`, `OPEN_URL`, `PRESS_KEY`, async timer, or cascading second dialog):**
```json
// Step N (inserted BEFORE the triggering step N+1)
{
  "action": "HANDLE_DIALOG",
  "objectId": null,
  "name": "Handle alert (ACCEPT)",
  "parameters": {
    "operation": "ACCEPT",
    "dialogType": "ALERT",
    "expectedMessage": "Saved successfully!",
    "messageMatchMode": "CONTAINS"
  }
}
// Step N+1: The step that actually triggers the dialog (e.g., OPEN_URL, SELECT_OPTION, or first HANDLE_DIALOG)
```

### 9.2 Complete End-to-End Integration Path

```text
Native Dialog (`alert` / `confirm` / `prompt`)
        │
        ▼  [MISSING] Main-World Hook (world: 'MAIN') or CDP (chrome.debugger)
Recorder Content Agent (`recorder-agent.ts`)
        │  [MISSING] `HANDLE_DIALOG` handler + custom event bridge;
        │            Add `'HANDLE_DIALOG'` to `SUPPORTED_RECORDER_ACTIONS` (`constants.ts`)
        ▼
Extension Service Worker (`service-worker.ts`)
        │  [MISSING] Correlate dialog with preceding trigger interaction
        │            (e.g., coalesce `CLICK` + `HANDLE_DIALOG` into Atomic `HANDLE_DIALOG`,
        │             or reorder non-click trigger behind Pre-Armed `HANDLE_DIALOG`);
        │            Refresh `lastInteractionTimestamp` for post-dialog navigation correlation
        ▼
Frontend Bridge & WebRecorder UI (`useExtensionBridge.ts`, `WebRecorderSection.tsx`)
        │  [PARTIAL] `WebRecorderSection.tsx` already spreads `parameters`, `operation`, `locators`;
        │            Add `HANDLE_DIALOG` badge style & friendly step summary display
        ▼
Backend Import & Normalization (`RecordedTestCaseImportService.java`)
        │  [PARTIAL] `doImport()` (lines 313-321) ALREADY resolves optional trigger `objectId`
        │            and preserves `parameters`; `buildStepName()` already formats `HANDLE_DIALOG`;
        │            [MISSING] Safety-net coalescing/reordering in `normalizeStepStream()`
        ▼
Validation & Git/YAML Persistence (`TestCaseValidationService.java`, `TestCaseFilesystemService.java`)
        │  [EXISTING ✅] Already validates `operation`, `dialogType`, `messageMatchMode`, regex,
        │                and optional `objectId`; persists YAML cleanly
        ▼
Test Case Editor (`TestCaseEditor.tsx:3880-4000`)
        │  [EXISTING ✅] Already renders full editor controls for `HANDLE_DIALOG`
        ▼
Execution Core (`StepExecutor.java:1893-1945` & `BrowserDialogManager.java`)
        │  [EXISTING ✅] Already executes Atomic (Pattern A) & Pre-Armed (Pattern B) via Playwright `page.onDialog`
```

### 9.3 Subtle Normalization Cases to Address During Implementation
1. **Multiple Cascading Dialogs on One Click:** If clicking a single button triggers an `confirm` followed immediately by an `alert`:
   - Step `N`: Pre-Armed `HANDLE_DIALOG` (`objectId: null`) for the second dialog? **Wait — important verification from `StepExecutor.java`!**
   - **[VERIFIED FACT]** Look at `BrowserDialogManager.java:299-307` and `StepExecutor.java:342-346, 556-562`: `BrowserDialogManager` holds **a single** `currentExpectation` slot (`private volatile ArmedDialogExpectation currentExpectation`), and `armAtomicExpectation()` calls `disarmExpectation()`.
   - **[INFERRED FROM CODE]** Therefore, Pattern A (`HANDLE_DIALOG` with `objectId`) **only consumes ONE dialog** per click! If a single `CLICK` triggers *two* synchronous dialogs back-to-back (`confirm()` then `alert()`), the second dialog would hit `handleUnexpectedDialog` unless `BrowserDialogManager` later adds queued expectations or multiple synchronous dialogs are documented as a current execution constraint.
2. **Trigger Is Not a `CLICK` (e.g. `<select>` `onchange` triggers `confirm()`):**
   - `StepExecutor.executeHandleDialog` Pattern A (`StepExecutor.java:1930`) hardcodes `.click(...)` when `objectId` is present.
   - Therefore, if a dialog is triggered by `SELECT_OPTION`, `SET_TEXT` (on blur), `PRESS_KEY`, or `OPEN_URL`, the recorder/importer **must not** collapse it into Pattern A (`objectId` on `HANDLE_DIALOG`). Instead, it **must** emit **Pattern B (Pre-Armed `HANDLE_DIALOG` with `objectId = null` placed immediately *before* the `SELECT_OPTION` / `SET_TEXT` / `OPEN_URL` step)**!
   - *(Checking `StepExecutor.java:342-356, 556-562`: `executeStep` checks `isArmedForThisStep` before running the `switch (action)` and calls `dialogManager.awaitExpectation()` after ANY action type—so Pattern B natively works with `SELECT_OPTION`, `SET_TEXT`, `PRESS_KEY`, `OPEN_URL`, etc.!)*

---

## 10. Relationship With Conditional Test Execution

**[VERIFIED FACT]** Per `docs/evolve/openautomate-future-evolution-roadmap.md:646-798`, OpenAutomate plans to introduce a Composite AST test model (`Schema 2.0`) featuring `CONDITION_BLOCK` (`IF` / `ELSE IF` / `ELSE` / `END IF`) with condition predicates including:
- `ELEMENT_VISIBLE`, `ELEMENT_PRESENT`, `ELEMENT_ENABLED`, `URL_MATCHES`, `TEXT_MATCHES`, `VARIABLE_EXPRESSION`.

### 10.1 Why Native JavaScript Dialogs Cannot Be Treated as CSS Selector Conditions
1. **Absent From the DOM:** Native `alert()`, `confirm()`, and `prompt()` dialogs do not create nodes in the webpage DOM. Calling `ELEMENT_VISIBLE` or `ELEMENT_PRESENT` with any CSS or XPath selector will **always** return `false` / `0`.
2. **Execution-Loop Freeze:** In Playwright and real browsers, an open native dialog blocks `page.evaluate()`, `locator.isVisible()`, `locator.count()`, and `page.url()` calls until the `page.onDialog` listener resolves the dialog! Evaluating an `IF (ELEMENT_VISIBLE ...)` probe while a native dialog is already open would hang until timeout or crash.
3. **Already Handled Out-of-Band Before Polling:** In OpenAutomate, `BrowserDialogManager` intercepts dialogs *synchronously inside Playwright's `page.onDialog` callback* the instant they open. By the time a subsequent `IF` step evaluates a condition, any dialog from the prior step has either already been resolved (by `HANDLE_DIALOG`) or auto-dismissed (by `handleUnexpectedDialog`).

### 10.2 How Native Dialog Capture Complements Conditional Execution
**[RECOMMENDATION]** Native dialogs and conditional execution solve two distinct layers and should work together via a **hybrid approach**:

1. **Primary Mechanism — Automatically Captured `HANDLE_DIALOG` Steps:**
   - Deterministic dialogs triggered by known user flows (e.g., clicking "Delete" always opens a `confirm`) should be captured automatically by Web Recorder as explicit `HANDLE_DIALOG` steps (Atomic or Pre-Armed).
2. **Conditional / Optional Dialogs — Dialog-Aware Conditional & Event Handling:**
   - For data-driven or non-deterministic flows (e.g., an enterprise form triggers `window.confirm("Tax ID override?")` *only* for certain dataset rows, or shows a session warning randomly):
     - **Short-term / Deterministic Branching:** When the condition is predictable from data or UI state (e.g., `IF (${country} == 'INTL')`), users can wrap a `HANDLE_DIALOG` step inside the `THEN` branch of `CONDITION_BLOCK`, and a normal `CLICK` inside the `ELSE` branch!
     - **Optional / Unpredictable Native Dialogs:** Adding an `optional: true` flag (or `ifPresent` behavior / dedicated `ON_DIALOG` / `DIALOG_APPEARED` context flag in `BrowserDialogManager`) lets a pre-armed `HANDLE_DIALOG` succeed without throwing `EXPECTED_DIALOG_NOT_FOUND` if no dialog appeared, and optionally records a context variable (e.g. `${lastDialogAppeared}`, `${lastDialogMessage}`) that an `IF (VARIABLE_EXPRESSION)` block can inspect on the next step!
   - Meanwhile, **HTML modals** (cookie banners, custom `<div role="dialog">` popups) should continue using standard `ELEMENT_VISIBLE` predicates inside the planned `IF / ELSE` Conditional Execution engine (or `page.addLocatorHandler`), completely separate from native `HANDLE_DIALOG`.

---

## 11. Recommended Architecture

**[RECOMMENDATION]**

Implement automatic native JavaScript dialog capture using **Main-World JavaScript Instrumentation (`world: 'MAIN'`, `allFrames: true`, `runAt: 'document_start'`) inside the Chrome Extension** paired with **Normalization & Coalescing in `service-worker.ts` + `RecordedTestCaseImportService.java`**.

### Why This Architecture Is Optimal for OpenAutomate
1. **Zero Permission Escalation:** Reuses existing `"scripting"` + `host_permissions` in `extension/manifest.json` without introducing `"debugger"`, Chrome's global *"started debugging this browser"* infobar, DevTools conflicts, or enterprise Group Policy blockers.
2. **Authentic User Interaction & Prompt Capture:** Calling the original native dialog function (`origAlert`/`origConfirm`/`origPrompt`) keeps the real browser dialog visible to the user, prevents accidental data loss from auto-clicking, and guarantees deterministic capture of `confirm` booleans and `prompt` strings.
3. **Seamless Alignment With Existing Execution Core:**
   - Coalescing `(CLICK + dialog)` → **Pattern A Atomic `HANDLE_DIALOG (objectId = clickTarget)`** directly matches `StepExecutor.executeHandleDialog`'s atomic path.
   - Reordering `(Non-Click Trigger + dialog)` → **Pattern B Pre-Armed `HANDLE_DIALOG (objectId = null)` + Trigger Step** directly matches `StepExecutor`'s pre-armed `stepIndex + 1` path.
4. **Full Reusability:** `ActionType.HANDLE_DIALOG`, `TestCaseValidationService`, `TestCaseFilesystemService`, `TestCaseEditor`, `BrowserDialogManager`, and `StepExecutor` require **zero core schema or runtime rewrites** for single-dialog flows.

*(Optional Future Escape Hatch: If enterprise users later require `beforeunload` recording or encounter applications that freeze `window.alert`, CDP capture can be added incrementally behind Chrome's `optional_permissions: ["debugger"]` without affecting the default experience.)*

---

## 12. Implementation Readiness Assessment

| Subsystem | Readiness Level | Assessment Details |
| :--- | :--- | :--- |
| **Execution Core (`StepExecutor`, `BrowserDialogManager`)** | **Ready (95%)** | Already supports Pattern A (atomic) and Pattern B (pre-armed), all 3 Playwright engines, regex/exact/contains matching, sensitive prompt masking, and unexpected-dialog safety dismissal. *(Minor future enhancement: support queued expectations if a single click triggers >1 sequential dialog, and surface `unexpectedDialogs` in execution reports.)* |
| **Persistence & Validation (`TestCaseFilesystemService`, `TestCaseValidationService`)** | **Ready (100%)** | `HANDLE_DIALOG` validation rules and YAML serialization are fully implemented and tested. |
| **Test Case Editor (`TestCaseEditor.tsx`)** | **Ready (100%)** | Full configuration UI for `HANDLE_DIALOG` already exists (`lines 3880-4000`). |
| **Backend Recorder Import (`RecordedTestCaseImportService.java`)** | **Mostly Ready (75%)** | `doImport()` and `buildStepParameters()` already handle `HANDLE_DIALOG` + optional trigger `objectId`. Needs normalization logic in `normalizeStepStream()` to coalesce `(CLICK + HANDLE_DIALOG)` or reorder `(Pre-Armed HANDLE_DIALOG + Trigger)` if the extension hasn't already done so, plus `expectedMessage` sanitization. |
| **Frontend WebRecorder UI (`WebRecorderSection.tsx`, `useExtensionBridge.ts`)** | **Mostly Ready (85%)** | Already maps `parameters`, `operation`, and `locators` for any step. Needs badge styling (`getActionBadgeColor`) and clear step preview formatting (`Dialog: CONFIRM (ACCEPT)`) in the live step list. |
| **Chrome Extension (`extension/src/*`)** | **Requires Implementation (20%)** | Needs: (1) `HANDLE_DIALOG` added to `SUPPORTED_RECORDER_ACTIONS` (`constants.ts`); (2) `MAIN`-world `alert`/`confirm`/`prompt` wrapper injected at `document_start` across `allFrames: true`; (3) `recorder-agent.ts` `CustomEvent` listener + `allFrames: true` support; (4) `service-worker.ts` interaction correlation / atomic coalescing & navigation timestamp refresh. |

### Sequencing vs. Planned Conditional Execution Feature
- **[RECOMMENDATION]** Native JavaScript dialog capture **can and should be implemented before (or independently in parallel with) Conditional Test Execution**.
  - **Why:** Native dialog capture requires no AST/Schema 2.0 changes (`TestStep` flat list already supports `HANDLE_DIALOG`), unblocks users recording legacy/enterprise apps that use `window.alert`/`confirm`/`prompt` immediately, and cleanly establishes `HANDLE_DIALOG` as an atomic building block that `CONDITION_BLOCK` can later branch around.

---

## 13. Proposed Future Implementation Phases

> *Note: Listed for planning only; no phase has been executed.*

### Phase 1: Extension Protocol & `MAIN`-World Instrumentation
- Add `'HANDLE_DIALOG'` to `SUPPORTED_RECORDER_ACTIONS` in `extension/src/common/constants.ts` and extend `RecordedStepItem` in `extension/src/common/types.ts` with optional dialog fields (`dialogType`, `operation`, `expectedMessage`, `messageMatchMode`, `promptText`).
- Implement `extension/src/content/dialog-hook.ts` (compiled for `world: 'MAIN'`) to wrap `window.alert`, `window.confirm`, and `window.prompt`, preserving original behavior and dispatching a tokenized `CustomEvent` on `window`.
- Update `extension/src/background/service-worker.ts` to register/inject the `MAIN`-world hook (`runAt: 'document_start'`, `allFrames: true`) when `RECORDER_START` begins, and unregister cleanly on `RECORDER_STOP` / `RECORDER_DISCARD` / tab close.
- Update `recorder-agent.ts` to listen for the tokenized dialog event, apply `SENSITIVE_FIELD_REGEX` scrubbing against `message` when capturing `promptText` (setting `isSensitive: true` if sensitive), and dispatch `RECORDER_EVENT` with action `HANDLE_DIALOG`.

### Phase 2: Step Correlation, Coalescing & Pre-Armed Reordering
- In `extension/src/background/service-worker.ts` (`RECORDER_EVENT`), detect incoming `HANDLE_DIALOG` steps within a correlation window after an interaction step:
  - If immediately preceded by `CLICK` (on a target that did not navigate): coalesce the preceding `CLICK` step's `locators`, `suggestedObjectName`, and `targetDescription` into an **Atomic `HANDLE_DIALOG` step** (or let `normalizeStepStream` do it deterministically, updating live HUD step count accurately).
  - If preceded by a non-click trigger (`SELECT_OPTION`, `SET_TEXT`, `PRESS_KEY`, `OPEN_URL`): reorder to emit **Pre-Armed `HANDLE_DIALOG` (`locators: []`) immediately before the trigger step**.
  - Refresh `buffer.lastInteractionTimestamp = now` upon dialog resolution so post-dialog page redirects correlate accurately with the trigger rather than emitting spurious `OPEN_URL` steps.
- Add idempotent defense-in-depth coalescing/reordering rules inside `RecordedTestCaseImportService.normalizeStepStream()`.

### Phase 3: Frontend WebRecorder UI Polish & Multi-Frame Readiness
- Add `HANDLE_DIALOG` badge color and user-friendly step preview metadata (showing Dialog Type, Operation, Message preview, and masked indicator for sensitive prompt text) in `WebRecorderSection.tsx`.
- Update `RecorderHud` toast messages to display e.g. `Dialog: CONFIRM (ACCEPT)`.
- Add `allFrames: true` support to `recorder-agent.js` injection (with `frameAncestry` metadata) so dialogs triggered inside same-origin and cross-origin iframes are also captured cleanly.

### Phase 4: Verification & Automated Test Suite
- Extension unit tests (`Vitest` + `jsdom`): verify `validateRecordedStepItem` for `HANDLE_DIALOG`, `MAIN`-world wrapper preservation of `alert`/`confirm`/`prompt` return values, sensitive prompt detection, and `service-worker.ts` coalescing (`CLICK` → Atomic `HANDLE_DIALOG`, `SELECT_OPTION` → Pre-Armed `HANDLE_DIALOG` + `SELECT_OPTION`).
- Backend unit tests (`JUnit 5`): verify `RecordedTestCaseImportServiceTest` with recorded `HANDLE_DIALOG` imports (both atomic and pre-armed) and `TestCaseValidationServiceTest`.
- End-to-end Playwright verification: record/import simulated `alert`, `confirm` (Accept & Dismiss), and `prompt` (with text) flows, then execute them via `StepExecutor` to verify round-trip pass fidelity.

### Phase 5 (Optional / Post-Conditional Execution): Enhanced Edge Cases
- Add `optional: true` / `DIALOG_APPEARED` state capture in `BrowserDialogManager` for conditional `IF/ELSE` branching on data-dependent native dialogs.
- Support queued `ArmedDialogExpectation`s in `BrowserDialogManager` for single clicks that trigger multiple sequential native dialogs.
- Consider opt-in `optional_permissions: ["debugger"]` (`Page.javascriptDialogOpening`) only if `beforeunload` recording becomes a product requirement.

---

## 14. Files and Components That Would Require Changes

> *Read-only inventory for future implementation planning. None of these files were modified.*

| File / Component | Reason for Future Modification |
| :--- | :--- |
| `extension/src/common/constants.ts` | Add `'HANDLE_DIALOG'` to `SUPPORTED_RECORDER_ACTIONS` |
| `extension/src/common/types.ts` | Add optional dialog metadata fields to `RecordedStepItem` |
| `extension/src/common/validation.ts` | Validate `HANDLE_DIALOG` parameters in `validateRecordedStepItem()` |
| *(New)* `extension/src/content/dialog-hook.ts` | `MAIN`-world wrapper for `window.alert`, `window.confirm`, `window.prompt` |
| `extension/src/content/recorder-agent.ts` | Listen for tokenized dialog events from `MAIN` world, mask sensitive prompts, dispatch `RECORDER_EVENT` |
| `extension/src/background/service-worker.ts` | Register/unregister `MAIN`-world script (`runAt: 'document_start'`, `allFrames: true`); coalesce/reorder `HANDLE_DIALOG` with trigger step; refresh `lastInteractionTimestamp` |
| `extension/vite.config.ts` / `manifest.json` | Build output entry for `dialog-hook.js` (`web_accessible_resources` if needed, or dynamic `registerContentScripts` with zero manifest permission changes) |
| `frontend/src/components/recorder/WebRecorderSection.tsx` | Add `HANDLE_DIALOG` color badge & rich step label rendering in live recorder list |
| `backend/src/main/java/com/openautomate/service/recorder/RecordedTestCaseImportService.java` | Add server-side `(Trigger + HANDLE_DIALOG)` coalescing/reordering safety rules in `normalizeStepStream()` and `buildStepName()` dialog summary |
| `extension/src/test/*.test.ts` & `backend/src/test/.../RecordedTestCaseImportServiceTest.java` | Automated unit & integration tests for dialog capture and import normalization |

*(Note: `execution-core` — `ActionType.java`, `BrowserDialogManager.java`, `StepExecutor.java` — and `TestCaseEditor.tsx` / `TestCaseValidationService.java` / `TestCaseFilesystemService.java` **do not require changes** for core `alert`/`confirm`/`prompt` capture and replay.)*

---

## 15. Final Conclusion

OpenAutomate is in an unusually strong position to add automatic native JavaScript dialog capture:

1. **Today's Reality:** Native `alert()`, `confirm()`, and `prompt()` dialogs are **not** captured during Web Recorder sessions (verified across `extension/` and `WebRecorderSessionWorker.java`), which causes silent step omission and semantic divergence on `confirm` and `prompt` flows.
2. **Execution Readiness:** The hardest runtime piece—cross-browser Playwright `page.onDialog` handling (`BrowserDialogManager` and `StepExecutor.executeHandleDialog`), validation (`TestCaseValidationService`), YAML persistence, and editor UI (`TestCaseEditor`)—is **already fully built and battle-tested** in `execution-core` and `backend`.
3. **Clear Path Forward:** By introducing `MAIN`-world JavaScript instrumentation (`world: 'MAIN'`, `allFrames: true`, `runAt: 'document_start'`) inside the existing Chrome Extension (requiring zero new manifest permissions and zero UX disruption) and coalescing/ordering captured events into OpenAutomate's existing Pattern A (Atomic) and Pattern B (Pre-Armed) `HANDLE_DIALOG` representations, the team can deliver reliable end-to-end native dialog record-and-playback ahead of the planned Conditional Execution engine.
