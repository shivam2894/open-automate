# OpenAutomate — Browser Interaction Capability Expansion
## Master Implementation Plan and Engineering Sequence

**Document ID**: `OA-PLAN-2026-BROWSER-001-REV4`  
**Baseline Date**: November 2026  
**Status**: Authoritative Implementation Baseline (Phase 0 Approved & Reconciled)  
**Architecture Rule**: Complete integration across Recorder, Object Spy, Editor, Persistence, Data Provider, Playwright Executor, Distributed Workers, and Reporting.

---

## 1. Core Architectural Mandates & Contracts

### 1.1 Recorder-First Acceptance Rules & Phase 1 Workflow Definitions
Every user interaction feature must adhere to the 7-stage completion rule. A passing unit test in `StepExecutorTest` alone does **not** establish feature completion.

#### Phase 1 Capability Workflow Matrix:
| Capability | Recorder Capture Support | Import & Serialization | Editor Configuration | Executor Support | Justification / Notes |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Standard Text Input** | YES (`input` event debounced) | Emits `SET_TEXT` | Full parameter editor | `locator.fill(text)` | Complete end-to-end. |
| **Text Append (`append: true`)** | NO (Editor Config) | Persists `append: true` | Checkbox in editor | `locator.pressSequentially` | **Authoring-time modifier**: DOM input events report final aggregated values; appending is an authoring configuration. |
| **Keystroke Delay (`typingDelayMs`)** | NO (Editor Config) | Persists `typingDelayMs` | Numeric input in editor | Passed to Playwright delay | **Authoring-time tuning**: Emulates human typing cadence; not a separate DOM event. |
| **Native Select (`SELECT_OPTION`)** | YES (`change` on `select`) | Emits `SELECT_OPTION` | Dropdown value/label/index | `locator.selectOption` | Full end-to-end. Emits `optionValue` and `optionLabel`. |
| **Select Verify (`VERIFY_SELECTED_OPTION`)** | NO (Assertion Panel) | Persists assertion step | Expected values / labels | Evaluates `selectedOptions` | **Assertion**: Authored via Spy/HUD assertion panel or Editor. |
| **Custom Dropdown (`SELECT_CUSTOM_OPTION`)** | YES (Composite Open+Pick) | Emits `SELECT_CUSTOM_OPTION`| Trigger + option target | Playwright trigger+select | Coalescer converts open-then-select clicks into compound step. |
| **Checkbox (`CHECK`, `UNCHECK`)** | YES (`change`/`click` on checkbox) | Emits `CHECK`/`UNCHECK` | Full parameter editor | `locator.check()/uncheck()`| Direct event translation based on `el.checked`. |
| **Checkbox Verify (`VERIFY_CHECKED`, `VERIFY_NOT_CHECKED`)** | NO (Assertion Panel) | Persists assertion step | Checkbox state assertion | `locator.isChecked()` | **Assertion**: Authored via Spy/HUD assertion panel or Editor. |
| **Radio Button (`SELECT_RADIO`)** | YES (`click` on radio) | Emits `SELECT_RADIO` | Full parameter editor | `locator.check()` | Direct event translation. |
| **Radio Verify (`VERIFY_RADIO_SELECTED`, `VERIFY_RADIO_NOT_SELECTED`)** | NO (Assertion Panel) | Persists assertion step | Radio state assertion | `locator.isChecked()` | **Assertion**: Authored via Spy/HUD assertion panel or Editor. |
| **Toggle Switches (`role="switch"`)** | YES (`click`/`change`) | Emits `CHECK`/`UNCHECK` | Toggle state editor | `locator.check()/uncheck()`| Treated as semantic checkboxes via `aria-checked` or input state. |
| **Range Slider (`<input type="range">`)** | YES (`change` event) | Emits `SET_RANGE_VALUE` | Numeric slider input | `locator.fill` / evaluate | Captures final slider value on release. |
| **Color Input (`<input type="color">`)** | YES (`change` event) | Emits `SET_COLOR` | Hex color picker | `locator.fill("#rrggbb")` | Captures hex color string. |
| **Native Date/Time (`<input type="date|time">`)** | YES (`change` event) | Emits `SET_DATE_TIME` | Date/time format input | `locator.fill(ISO_STRING)` | Formats as ISO 8601 (`YYYY-MM-DD`, `HH:mm`). |

---

### 1.2 Custom Dropdown Parameter Contract (`SELECT_CUSTOM_OPTION`)
To eliminate ambiguity between raw strings and Object Repository entities, the parameter contract is strictly defined as follows:

```yaml
action: SELECT_CUSTOM_OPTION
objectId: null # Action operates via explicit trigger and option parameters
parameters:
  # 1. Trigger (Required)
  triggerObjectId: "obj-country-dropdown-trigger" # Repository ID of the dropdown open button/container

  # 2. Selection Target (Choose exactly ONE of the following two):
  optionObjectId: "obj-country-option-india"     # Repository ID of target option (Preferred for stable elements)
  # OR:
  optionText: "India"                            # Accessible text / label matching target option

  # 3. Optional Filter / Search
  searchQuery: "Ind"                             # Text typed into dropdown filter/search input prior to selection

  # 4. Multi-Select Behavior
  isMultiSelect: false                           # If true, menu is kept open for subsequent selections

  # 5. Portal Root & Timing
  portalRoot: "div.MuiAutocomplete-popper"       # Optional CSS selector if option list is rendered outside trigger subtree
  timeoutMs: 5000                                # Maximum wait for options to become attached and actionable
```

---

### 1.3 Frame Architecture: Immutable `FrameLocator` Chaining
- **Prohibition of Mutable Global Frame State**:
  - `SWITCH_FRAME` and `SWITCH_TO_PARENT_FRAME` are **prohibited and removed from the roadmap**. Mutable global frame state creates race conditions during distributed worker retries and breaks multi-tab isolation.
- **Immutable Chained Resolution**:
  - Frame ancestry is stored directly in `TestObject.framePath` (List of frame locators from top window to parent frame).
  - During execution, [`PlaywrightLocatorResolver.java`](file:///Users/shivam/Desktop/open-automate/execution-core/src/main/java/com/openautomate/service/execution/PlaywrightLocatorResolver.java) chains `FrameLocator` instances:
    ```java
    FrameLocator current = page.frameLocator(frame1);
    for (int i = 1; i < framePath.size(); i++) {
        current = current.frameLocator(framePath.get(i));
    }
    Locator target = current.locator(targetSelector);
    ```
  - Every step resolves its target element independently and immutably.
- **Cross-Origin Limitation**: Modern browser security prevents the Object Spy from synchronously reading DOM attributes of cross-origin iframes. In such cases, the user supplies the explicit iframe CSS/XPath selector in the Object Repository.

---

### 1.4 Native Select Verification Semantics (`VERIFY_SELECTED_OPTION`)
- **Canonical Action Name**: **`VERIFY_SELECTED_OPTION`**.
- **Single-Select `<select>`**:
  - Parameters: `expectedValue: String` OR `expectedLabel: String`.
  - Semantics: Reads `select.selectedOptions[0]` and verifies exact string equality against `expectedValue` (if provided) or `expectedLabel` (if provided).
- **Multi-Select `<select multiple>`**:
  - Parameters: `expectedValues: List<String>` OR `expectedLabels: List<String>`.
  - Optional flag: `matchExactOrder: boolean` (default `false`).
  - Semantics: Reads `Array.from(select.selectedOptions)` and verifies that all expected items are selected.
- **Structured Failure**: Populates `expectedValue` and `actualValue` in `StepFailureDetails`.

---

### 1.5 File Upload Security & Distinction: Phase 2 vs Phase 4
- **Phase 2 — Direct `UPLOAD_FILE` (`locator.setInputFiles`)**:
  - Targets known `<input type="file">` elements (visible or hidden).
  - Uses Playwright's `locator.setInputFiles(filePaths)` directly on the DOM element without triggering OS file picker dialogs.
  - Enforces canonical path containment **on the executing node** (Control Plane or Worker), **strictly after Data Provider variable interpolation**.
  - Rejects traversal (`../`), absolute paths outside `<project>/resources/`, and unauthorized symlinks.
- **Phase 4 — Asynchronous File Chooser Event Handling (`page.waitForFileChooser`)**:
  - Targets custom buttons, dropzones, or JS triggers that invoke native OS file pickers asynchronously where no `<input type="file">` is directly locatable.
  - Catches the asynchronous browser event via `page.waitForFileChooser(() -> trigger.click())` and supplies validated files.

---

### 1.6 Phase 10 vs Phase 12+ Future Backlog Boundaries
- **Phase 10: Advanced Browser Capabilities**:
  - Scope: Network request/response interception, configured static API response mocking (`page.route`), console logs & JS errors capture, video recording, and context-level permission grants (e.g. `context.grantPermissions(List.of("geolocation"))`).
  - *Storage and Fault Injection are strictly excluded from Phase 10.*
- **Phase 12+ Backlog**:
  - **Phase 12**: Cookie management, Web Storage (`localStorage`, `sessionStorage`), authenticated storage state reuse (`storageState.json`), and Test Case Dependency Management.
  - **Phase 13**: Dynamic network fault injection (`ABORT_ROUTE`, `DELAY_ROUTE`, offline emulation), and GPS coordinate / timezone spoofing (`context.setGeolocation`, `context.setTimezoneId`).

---

## 2. Phase Dependency Graph

```mermaid
flowchart TD
    P0["Phase 0: Baseline Audit & Reconciled Contracts (APPROVED)"] --> P1["Phase 1: Form Controls (Inputs, Selects, Checks, Radios, HTML5)"]
    P1 --> P2["Phase 2: File Upload (Direct DOM setInputFiles, Node-Local Security)"]
    P1 --> P3["Phase 3: Mouse & Keyboard Interactions (Hovers, Context Menu, General Keys)"]
    P3 --> P4["Phase 4: Dialogs, Tabs, Popups & Downloads (File Chooser Event)"]
    P1 --> P5["Phase 5: Frames & Iframes (Immutable FrameLocator Chains)"]
    P1 --> P6["Phase 6: Wait & Synchronization Capabilities"]
    P6 --> P7["Phase 7: Assertions & Verification Framework"]
    P2 --> P8["Phase 8: Data Provider Full Integration Testing"]
    P3 --> P8
    P7 --> P8
    P5 --> P9["Phase 9: Advanced Element Support (Shadow DOM, SVG, Composite Calendars)"]
    P4 --> P10["Phase 10: Advanced Browser Capabilities (Network Mocking, Telemetry, Video, Permissions)"]
    P8 --> P11["Phase 11: End-to-End Multi-Browser Regression (Chromium/Firefox/WebKit)"]
    P9 --> P11
    P10 --> P11
```

---

## 3. Phased Implementation Sequence & Acceptance Criteria

### Phase 1: Form Controls
- **Scope**:
  - **1.1 Text Inputs**: Add `append: boolean` and **`typingDelayMs: number`** to `SET_TEXT`; support specialized inputs (email, number, URL, password).
  - **1.2 Native Select**: Expose `SELECT_OPTION` in `TestCaseEditor.tsx`; add `change` event in recorder agent; support select by index (`optionIndex`), multi-select, and verification action **`VERIFY_SELECTED_OPTION`**.
  - **1.3 Custom Dropdowns**: Implement generic `SELECT_CUSTOM_OPTION` using the standardized contract.
  - **1.4 Checkboxes & Toggles**: Implement `CHECK`, `UNCHECK`, `SET_CHECKED`, and state assertions **`VERIFY_CHECKED`** and **`VERIFY_NOT_CHECKED`**. Support `role="switch"`.
  - **1.4 Radio Buttons**: Implement `SELECT_RADIO` and state assertions **`VERIFY_RADIO_SELECTED`** and **`VERIFY_RADIO_NOT_SELECTED`**.
  - **1.4 Extended HTML5 Controls**:
    - Range sliders (`<input type="range">`): `SET_RANGE_VALUE` sets numeric value, verified via `VERIFY_INPUT_VALUE`.
    - Color pickers (`<input type="color">`): `SET_COLOR` sets hex `#rrggbb`, verified via `VERIFY_INPUT_VALUE`.
    - Native Date/Time inputs (`<input type="date|time|datetime-local">`): Sets ISO 8601 strings, verified via `VERIFY_INPUT_VALUE`.
- **Status**: **COMPLETED AND VERIFIED (Phase 1 Form Controls Fully Implemented across all 7 layers)**
- **Dependencies**: Phase 0.
- **Concrete Acceptance Criteria**:
  - **Recorder-First**: Selecting an option in `<select>`, clicking a checkbox, or clicking a radio button in the browser records the correct `ActionType` (`SELECT_OPTION`, `CHECK`, `UNCHECK`, `SELECT_RADIO`).
  - **State Assertions**: `VERIFY_CHECKED`, `VERIFY_NOT_CHECKED`, `VERIFY_RADIO_SELECTED`, `VERIFY_RADIO_NOT_SELECTED`, and `VERIFY_SELECTED_OPTION` execute cleanly, passing when state matches and throwing structured `StepExecutionStatus.FAILED` with expected vs actual values when state mismatches.
  - **HTML5 Verification**: Setting value on range slider, color picker, and date/time input updates the DOM property and passes `VERIFY_INPUT_VALUE` across Chromium, Firefox, and WebKit (respecting ISO 8601 formats).
  - **Distributed Parity**: Control Plane and Worker Grid execute all form controls with identical behavior.

---

### Phase 2: File Upload (Direct DOM File Input)
- **Scope**:
  - Implement `ActionType.UPLOAD_FILE` operating directly on `<input type="file">`.
  - Node-local path containment validator rejecting `..`, absolute escapes, and symlinks outside `<project>/resources/`.
  - Validate file path **strictly after Data Provider variable interpolation** (`${filePath}`).
  - Playwright `locator.setInputFiles()` supporting single, multiple, and file replacement.
- **Status**: **COMPLETED**
- **Dependencies**: Phase 1.
- **Acceptance Criteria**:
  - Successful direct upload on both local backend and worker nodes.
  - Security validator blocks traversal attempts and unauthorized cross-project file access on whichever node executes the step.

---

### Phase 3: Mouse and Keyboard Interactions
- **Scope**:
  - Keyboard: Generalize `PRESS_KEY` by removing the "Enter"-only restriction; support all canonical Playwright keys (`Tab`, `Escape`, `Space`, `Backspace`, `Delete`, `Insert`, `Home`, `End`, `PageUp`, `PageDown`, `ArrowDown`, `ArrowUp`, `ArrowLeft`, `ArrowRight`, `F1`-`F12`, etc.).
  - Keyboard Shortcuts: Modifier key combinations (`Control+A`, `Control+C`, `Control+V`, `Control+X`, `Control+Z`, `Control+Y`, `Shift+Tab`, `Alt+F4`, `Meta+K`, etc.) with case-insensitive normalization and automatic release of modifiers in `finally` blocks.
  - Keyboard Target: Support both element-level keypress (`locator.press(key)`) and page-level keypress (`page.keyboard().press(key)`).
  - Mouse: Add `DOUBLE_CLICK`, `RIGHT_CLICK` (context menu), `HOVER`, `DRAG_TO` (source to target with `force` option), and `SCROLL_PAGE` (direction with `amount` pixels or explicit `deltaX`/`deltaY`, container vs viewport).
  - Recorder: Non-character command key capture, modifier combination shortcuts, single-click deduplication before `DOUBLE_CLICK`, `dragstart`/`drop` dual-object capture, and debounced hover detection (>600ms on interactive menu triggers).
- **Status**: **COMPLETED AND VERIFIED (Phase 3 Mouse & Keyboard Interactions Fully Implemented across all 7 layers)**
- **Dependencies**: Phase 1.
- **Acceptance Criteria**:
  - General key press and modifier shortcuts execute reliably across Chromium, Firefox, and WebKit on page and element targets, with physical modifier release guaranteed.
  - Hover triggers dynamic CSS `:hover` states and reveals hover-dependent menus and tooltips.
  - Double click and right click dispatch native pointer events.
  - Drag to successfully moves elements to destination target locators.
  - Scroll page handles direction-based and delta-based scrolling across both scrollable containers and page viewports.
  - Distributed Parity: Control Plane and Worker Grid execute all Phase 3 interactions with identical behavior.

---

### Phase 4: Browser Dialogs, Tabs, Popups and Downloads (Event-Driven)
- **Scope**:
  - Native Dialogs: Auto-listener for `alert`, `confirm`, `prompt`; explicit `HANDLE_DIALOG` step (accept/dismiss/prompt text).
  - File Chooser Event Handling: `page.waitForFileChooser()` paired with trigger action for custom upload buttons and dropzones.
  - Multi-Tab / Popups: Multi-page context listener; `SWITCH_TAB`, `CLOSE_TAB`, `SWITCH_TO_MAIN_TAB`.
  - Downloads: `page.waitForDownload()`; verify filename, existence, and size; persist download artifacts in execution report.
- **Status**: **COMPLETED AND VERIFIED (Phase 4 Dialogs, Tabs, Popups, and Downloads Fully Implemented & Accepted)**
- **Dependencies**: Phase 1, Phase 3.
- **Acceptance Criteria**:
  - No hanging execution on unexpected JavaScript alerts or confirms.
  - File chooser events triggered by custom buttons are intercepted and supplied with validated files.
  - Popups and new tabs automated and closed cleanly.

---

### Phase 5: Frames and Iframes (Immutable FrameLocator Chains & Deterministic Scoping)
- **Scope**:
  - Declarative, ordered frame ancestry metadata persisted in `TestObject.frameAncestry` (`schemaVersion: "2.0"`).
  - Canonical `TargetScope` enum (`ROOT_DOCUMENT`, `EXPLICIT_FRAME_ANCESTRY`, `ACTIVE_FRAME_SCOPE`) with mandatory `isIframeContainer: boolean` in Schema v2.0.
  - Strict zero backward compatibility: Schema 2.0 is the sole contract with zero in-memory upgrades or silent field defaults.
  - Mandatory container locators: Container TestObjects (`isIframeContainer: true`) must possess at least one enabled locator targeting the container element in parent DOM.
  - Strict container-only TestObject contract: `SWITCH_FRAME(targetObjectId)` accepts only `isIframeContainer: true`; element objects are rejected with `INVALID_CONTAINER_OBJECT` at validation and runtime. Interactive element actions reject container objects with `UNSUPPORTED_ACTION_FOR_CONTAINER_OBJECT`.
  - Multi-stage `PlaywrightLocatorResolver` with monotonic `System.nanoTime()` clock deadlines, candidate attachment auto-waiting, snapshot count uniqueness, exact owner association with bounded content-frame polling, and target locators rooted in the resolved `Frame` browsing context (`associatedFrame.locator(...)`) to strictly fail mid-operation replacements with `FRAME_DETACHED`.
  - Authoritative page lifecycle identity (`PageSessionKey` with monotonic generation allocated by `BrowserTabManager`) and deadlock-free operation-level lock protocol in `BrowserFrameManager` (resolution executed outside lock, lock held only for atomic pre-commit push with monotonic navigation epoch validation).
  - Strict physical distinction between frame detachment (`FRAME_DETACHED`), same-context document navigation, and eager parent-navigation frame stack invalidation.
  - Truthful `frameIndex` selection evaluating single DOM snapshots across `<iframe>` and `<frame>`, context-aware CSS escaping (identifier vs quoted attribute string) and XPath `concat()`, browser-side element identity verification (`node === other`), prohibiting positional structural XPath from executable candidates, and failing deterministically with `FRAME_LOCATOR_NOT_REPRODUCIBLE` if no candidate is unique.
  - Centralized `PlaywrightErrorClassifier` pinned to Playwright Java 1.49.0 semantics, isolating driver string matching as version-specific heuristics.
  - Four distinct registries: 18 Platform Error Codes (including `LOCATOR_TIMEOUT` and `EXECUTION_ERROR`), Extension Protocol Dispositions & Inspection States, Worker Grid Infrastructure Errors, and Test Validation Issue Codes.
  - Action interruption state machine tracking atomic dispatch phases to defensibly establish `uncertain: false` vs `uncertain: true`, strictly prohibiting automatic retry of non-idempotent actions after uncertain dispatch.
  - Bidirectional cross-origin extension discovery protocol distinguishing `childDocumentEpoch` and `parentDocumentEpoch`, origin derivation from `MessageEvent.origin`, `event.source` identity checks, 500ms timeouts (`DISCOVERY_TIMEOUT`), and deterministic byte-measured payload bounds (`<= 65536` bytes), with unauthenticated opaque sandboxed frame fallback.
  - Truthful 3-state inspection fallback (`SUCCESSFUL_ELEMENT_INSPECTION`, `CONTAINER_ONLY_CAPTURE`, `UNINSPECTABLE_FRAME`).
  - Conservative, semantically safe URL normalization algorithm preserving repeated path slashes, SPA hash fragments, and query parameter ordering, validated by 10 normative test vectors.
  - Active Flyway migration `V13` adding frame diagnostics (`frame_level`, `frame_path`) to `step_locator_attempts` (which was created in `V1` with FK `step_result_id`).
  - Four planned testing matrices: Matrix A (Playwright Engine Integration across Chromium, Firefox, WebKit: 16 tests), Matrix B (Browser Extension Integration in Chrome MV3: 12 tests), Matrix C (Distributed Worker Grid Parity: 8 tests), and Matrix D (Frontend & Repository Validation: 8 tests).
- **Status**: **STAGE B COMPLETE & ACCEPTED (Fully Implemented, Hardened & Verified — 1,789/1,789 Monorepo Tests Passed)**
- **Dependencies**: Phase 1, Phase 4.
- **Authoritative Architecture Blueprint**: [`PHASE-5-ARCHITECTURE-AUDIT.md`](./PHASE-5-ARCHITECTURE-AUDIT.md) (Revision `OA-AUDIT-2026-PHASE-5-REV11`)
- **Stage B & Final Hardening Deliverables**:
  - Final Corrective Source Audit: [`PHASE-5-FINAL-CORRECTIVE-SOURCE-AUDIT.md`](./PHASE-5-FINAL-CORRECTIVE-SOURCE-AUDIT.md)
  - Final Identity & Lifecycle Contract: [`PHASE-5-FINAL-IDENTITY-LIFECYCLE-CONTRACT.md`](./PHASE-5-FINAL-IDENTITY-LIFECYCLE-CONTRACT.md)
  - Final Extension Trust Boundary: [`PHASE-5-FINAL-EXTENSION-TRUST-BOUNDARY.md`](./PHASE-5-FINAL-EXTENSION-TRUST-BOUNDARY.md)
  - Canonical Action Certainty Registry (v2.0.0): [`PHASE-5-ACTION-CERTAINTY-REGISTRY.md`](./PHASE-5-ACTION-CERTAINTY-REGISTRY.md)
  - Final Verification Results: [`PHASE-5-FINAL-VERIFICATION-RESULTS.md`](./PHASE-5-FINAL-VERIFICATION-RESULTS.md)
  - Final Acceptance & Closure Report (v3.0.0): [`PHASE-5-FINAL-ACCEPTANCE-REPORT.md`](./PHASE-5-FINAL-ACCEPTANCE-REPORT.md)
  - Post-Implementation Corrective Audit: [`PHASE-5-POST-IMPLEMENTATION-CORRECTION-REPORT.md`](./PHASE-5-POST-IMPLEMENTATION-CORRECTION-REPORT.md)
  - Stage B Source Code Audit: [`PHASE-5-STAGE-B-FINAL-SOURCE-CODE-AUDIT.md`](./PHASE-5-STAGE-B-FINAL-SOURCE-CODE-AUDIT.md)
  - Stage B Implementation Report: [`PHASE-5-STAGE-B-IMPLEMENTATION-REPORT.md`](./PHASE-5-STAGE-B-IMPLEMENTATION-REPORT.md)
  - Stage B Test Results Matrix: [`PHASE-5-STAGE-B-TEST-RESULTS.md`](./PHASE-5-STAGE-B-TEST-RESULTS.md)
- **Acceptance Criteria**:
  - Elements inside nested iframes (3+ levels deep) spied, saved, and executed immutably without mutable global state or memory leaks.
  - Container-only objects restricted strictly to frame switching and rejected by interactive element actions.
  - Procedural frame switching maintains tab isolation with authoritative page session generation verification and zero lock duplication races during tab closure.
  - Frame replacement mid-operation deterministically fails with `FRAME_DETACHED`.
  - Derived frameIndex candidates without unique parent DOM resolution fail with `FRAME_LOCATOR_NOT_REPRODUCIBLE`.
  - Navigation during an action strictly disallows automatic retry on non-idempotent actions and flags completion uncertainty (`ACTION_INTERRUPTED_NAVIGATION`).
  - All tests across Matrix A (16 engine tests across Chromium, Firefox, WebKit), Matrix B (12 extension tests), Matrix C (8 worker parity tests), and Matrix D (8 frontend/repo tests) pass cleanly upon execution in Stage B.

---

### Phase 6: Wait and Synchronization Capabilities
- **Scope**:
  - Dedicated synchronization steps:
    - `WAIT_FOR_ELEMENT_VISIBLE`
    - `WAIT_FOR_ELEMENT_HIDDEN`
    - `WAIT_FOR_ELEMENT_PRESENT`
    - `WAIT_FOR_ELEMENT_ABSENT`
    - `WAIT_FOR_ELEMENT_ENABLED`
    - `WAIT_FOR_ELEMENT_DISABLED`
    - `WAIT_FOR_ELEMENT_STABLE`
    - `WAIT_FOR_TEXT`
    - `WAIT_FOR_ATTRIBUTE`
    - `WAIT_FOR_URL`
    - `WAIT_FOR_PAGE_READINESS`
    - `WAIT_FOR_FUNCTION`
    - `WAIT_FOR_NETWORK_RESPONSE`
  - Configurable timeout per step (`timeoutMs`) and monotonic deadline clamping.
  - Active frame scoping, explicit frame ancestry, cooperative cancellation, and distributed Control Plane/Worker parity.
- **Status**: **COMPLETED AND VERIFIED (Phase 6 Waits and Synchronization Fully Implemented & Accepted)**
- **Dependencies**: Phase 1, Phase 5.
- **Authoritative Architecture Blueprint**: [`PHASE-6-ARCHITECTURE-AUDIT.md`](./PHASE-6-ARCHITECTURE-AUDIT.md) (Revision `OA-AUDIT-2026-PHASE-6-REV2`)
- **Stage B Final Acceptance Report**: [`PHASE-6-STAGE-B-FINAL-ACCEPTANCE-REPORT.md`](./PHASE-6-STAGE-B-FINAL-ACCEPTANCE-REPORT.md)
- **Acceptance Criteria**:
  - All 13 canonical wait actions implemented, tested, and verified across all subsystems.
  - Monotonic deadline calculation, cooperative cancellation, and non-blocking interval polling.
  - 100% green test results across all 5 projects (`execution-core`, `worker`, `backend`, `extension`, `frontend`).

---

### Phase 7: Assertions and Verification Framework
- **Scope**:
  - General state & presence assertions: `VERIFY_ELEMENT_PRESENT`, `VERIFY_ELEMENT_NOT_PRESENT`, `VERIFY_ELEMENT_VISIBLE`, `VERIFY_ELEMENT_NOT_VISIBLE`, `VERIFY_ELEMENT_ENABLED`, `VERIFY_ELEMENT_DISABLED`.
  - Form & toggle assertions: `VERIFY_CHECKED`, `VERIFY_NOT_CHECKED`, `VERIFY_RADIO_SELECTED`, `VERIFY_RADIO_NOT_SELECTED`, `VERIFY_SELECTED_OPTION`.
  - Content assertions: `VERIFY_TEXT` (with parameterized comparison modes), `VERIFY_ATTRIBUTE`, `VERIFY_INPUT_VALUE`, `VERIFY_ELEMENT_COUNT`.
  - Page assertions: `VERIFY_PAGE_TITLE`, `VERIFY_URL`.
  - Structured error details with `expectedValue` and `actualValue` while scrubbing sensitive credentials.
- **Status**: **COMPLETED AND VERIFIED (Phase 7 Assertions and Verification Framework Fully Implemented, Source-Level Verified & Formally Closed)**
- **Dependencies**: Phase 1, Phase 6.
- **Stage B Implementation Report**: [`PHASE-7-STAGE-B-IMPLEMENTATION-REPORT.md`](file:///Users/shivam/Desktop/open-automate/PHASE-7-STAGE-B-IMPLEMENTATION-REPORT.md)
- **Stage B Verification & Test Results**: [`PHASE-7-STAGE-B-TEST-AND-VERIFICATION-RESULTS.md`](file:///Users/shivam/Desktop/open-automate/PHASE-7-STAGE-B-TEST-AND-VERIFICATION-RESULTS.md)
- **Acceptance Criteria**:
  - Clear distinction between assertion failure (`FAILED`) and runtime crash (`ERROR`).
  - All 17 canonical assertion actions implemented, tested, and verified across all subsystems.
  - Point-in-time assertion evaluation (zero polling) with defensive step execution budget.
  - Multi-browser parity verified across Chromium, Firefox, and WebKit (all 17 assertions passed).
  - Deeply immutable `ResolvedStepContext` with case-normalized key collision detection and unsupported mutable POJO rejection.
  - Parameter-specific sensitivity classification with Tier 1 live DOM password field override and zero credential leakage.
  - 100% green test results across all modules (1,724 / 1,724 tests passing).

---

### Phase 8: Data Provider Full Integration Testing
- **Scope**:
  - Comprehensive validation of all Phase 1–7 actions under multi-iteration Data Provider runs.
  - Verify that variable resolution (`${param}`) is isolated per iteration without row-to-row contamination.
  - Mandatory end-to-end data test: Username, Dropdown, Checkbox, File Upload across iterations 1, 2, and 3.
  - Standalone test case and test suite multi-iteration execution architecture.
  - Atomic dataset execution snapshotting with strict exclusive ownership (`ck_dataset_snapshot_owner`).
  - Strict iteration failure policies (`CONTINUE_ON_FAILURE` vs `STOP_ON_FAILURE` with remaining iterations marked `SKIPPED`).
  - Parameter-specific trace suppression and dynamic DOM password input sensitivity masking.
  - Full frontend Data Provider authoring and multi-iteration execution result inspection.
- **Status**: **COMPLETED & VERIFIED** (November 2026)
- **Dependencies**: Phases 1 through 7.
- **Acceptance Criteria**:
  - Multi-iteration suite verifies dynamic values resolve independently.
  - Retries do not reuse stale parameter values.
  - Unified multi-iteration expansion and snapshotting via `DataProviderExecutionOrchestrator`.
  - Canonical parent status aggregation ($ERROR \succ FAILED \succ CANCELLED \succ SKIPPED \succ PASSED$) with authoritative failure protection.
  - Database schema migration V15 enforcing partial unique indexes, exclusive ownership, and cascading execution cleanup.
  - Dynamic `<input type="password">` detection in `StepExecutor` with pre-capture trace suppression preventing credential leakage.
  - Worker cancellation thread safety isolating watchdog threads and fencing expired claim generations.
  - 100% monorepo green test suite across all 5 modules (1,909 / 1,909 tests passing).

---

### Phase 9: Advanced Element Support
- **Scope**:
  - Reusable Canonical Interaction Pipeline: `Action Request → Validation → Element Classification → Strategy Resolution → Interaction Execution → Verification → Result`.
  - 9 Canonical ActionTypes:
    - `SET_CONTENTEDITABLE_TEXT`: Rich text input, replacement, and HTML injection across contenteditable editors (TinyMCE, Quill, CKEditor, TipTap, Slate).
    - `FORMAT_RICH_TEXT`: Keyboard formatting shortcuts and DOM command dispatches (bold, italic, underline, lists, links).
    - `SELECT_COMBOBOX_OPTION`: Universal W3C ARIA Combobox state machine, single and multi-select token arrays, search query filtering, portal root overlay resolution, and keyboard arrow fallbacks.
    - `SELECT_CALENDAR_DATE`: Date picker and calendar popover automation with month/year traversal and date range selection.
    - `SET_SLIDER_VALUE`: Universal slider handler supporting native `<input type="range">`, ARIA `role="slider"`, bounding box drag math, and keyboard nudge refinement.
    - `INTERACT_TABLE_CELL`: Table and data grid cell targeting by row/column index, column header names, or row predicate matches, supporting click, double-click, inline editing, and row selection.
    - `EXPAND_TREE_NODE`: Hierarchical tree node expansion and collapse with lazy-load synchronization.
    - `SELECT_TREE_NODE`: Tree leaf node selection via hierarchical breadcrumb paths.
    - `SCROLL_TO_VIRTUAL_ITEM`: Incremental container scrolling loop for virtualized lists and DOM-recycled containers.
  - Open Shadow DOM piercing and boundary introspection (`ScopedLocator` `>>` operator).
  - Chrome Extension Object Spy composite archetype detection and Web Recorder semantic event coalescing.
  - Frontend `TestCaseEditor.tsx` dynamic parameter forms and real-time validation.
- **Status**: **STAGE B1 COMPLETE & VERIFIED** (November 2026)
- **Dependencies**: Phase 1, Phase 4, Phase 5, Phase 6, Phase 7, Phase 8.
- **Authoritative Stage A Specification Package**:
  - Architecture & Capability Audit: [`PHASE-9-ARCHITECTURE-AUDIT.md`](./phase-9/PHASE-9-ARCHITECTURE-AUDIT.md)
  - Canonical Element Interaction Architecture: [`PHASE-9-CANONICAL-ELEMENT-INTERACTION-ARCHITECTURE.md`](./phase-9/PHASE-9-CANONICAL-ELEMENT-INTERACTION-ARCHITECTURE.md)
  - Canonical Action Contract: [`PHASE-9-CANONICAL-ACTION-CONTRACT.md`](./phase-9/PHASE-9-CANONICAL-ACTION-CONTRACT.md)
  - Object Spy & Recorder Design: [`PHASE-9-OBJECT-SPY-AND-RECORDER-DESIGN.md`](./phase-9/PHASE-9-OBJECT-SPY-AND-RECORDER-DESIGN.md)
  - Frontend Design: [`PHASE-9-FRONTEND-DESIGN.md`](./phase-9/PHASE-9-FRONTEND-DESIGN.md)
  - Cross-Browser & Distributed Test Matrix: [`PHASE-9-CROSS-BROWSER-AND-DISTRIBUTED-TEST-MATRIX.md`](./phase-9/PHASE-9-CROSS-BROWSER-AND-DISTRIBUTED-TEST-MATRIX.md)
  - Competitive Capability Analysis: [`PHASE-9-COMPETITIVE-CAPABILITY-ANALYSIS.md`](./phase-9/PHASE-9-COMPETITIVE-CAPABILITY-ANALYSIS.md)
  - Stage B Implementation Plan: [`PHASE-9-IMPLEMENTATION-PLAN.md`](./phase-9/PHASE-9-IMPLEMENTATION-PLAN.md)
  - Stage A Final Reconciliation Report: [`PHASE-9-STAGE-A-FINAL-RECONCILIATION-REPORT.md`](./phase-9/PHASE-9-STAGE-A-FINAL-RECONCILIATION-REPORT.md)
- **Stage B1 Deliverables & Reports**:
  - Stage B1 Implementation Report: [`PHASE-9-STAGE-B1-IMPLEMENTATION-REPORT.md`](./phase-9/PHASE-9-STAGE-B1-IMPLEMENTATION-REPORT.md)
  - Stage B1 Test & Verification Results: [`PHASE-9-STAGE-B1-TEST-AND-VERIFICATION-RESULTS.md`](./phase-9/PHASE-9-STAGE-B1-TEST-AND-VERIFICATION-RESULTS.md)
- **Stage B2 Deliverables & Reports**:
  - Stage B2 Implementation Report: [`PHASE-9-STAGE-B2-IMPLEMENTATION-REPORT.md`](./phase-9/PHASE-9-STAGE-B2-IMPLEMENTATION-REPORT.md)
  - Stage B2 Test & Verification Results: [`PHASE-9-STAGE-B2-TEST-AND-VERIFICATION-RESULTS.md`](./phase-9/PHASE-9-STAGE-B2-TEST-AND-VERIFICATION-RESULTS.md)
- **Stage B3 Deliverables & Reports**:
  - Stage B3 Implementation Report: [`PHASE-9-STAGE-B3-IMPLEMENTATION-REPORT.md`](./phase-9/PHASE-9-STAGE-B3-IMPLEMENTATION-REPORT.md)
  - Stage B3 Test & Verification Results: [`PHASE-9-STAGE-B3-TEST-AND-VERIFICATION-RESULTS.md`](./phase-9/PHASE-9-STAGE-B3-TEST-AND-VERIFICATION-RESULTS.md)
- **Stage B4 Deliverables & Reports**:
  - Stage B4 Implementation Report: [`PHASE-9-STAGE-B4-IMPLEMENTATION-REPORT.md`](./phase-9/PHASE-9-STAGE-B4-IMPLEMENTATION-REPORT.md)
  - Stage B4 Test & Verification Results: [`PHASE-9-STAGE-B4-TEST-AND-VERIFICATION-RESULTS.md`](./phase-9/PHASE-9-STAGE-B4-TEST-AND-VERIFICATION-RESULTS.md)
- **Acceptance Criteria**:
  - All 9 canonical Phase 9 ActionTypes implemented exclusively in `execution-core`.
  - 100% parity between Control Plane direct execution and distributed Worker execution.
  - Tri-engine test pass rate across Chromium, Firefox, and WebKit without regressions.
  - Chrome Extension Object Spy identifies composite archetypes and Web Recorder coalesces complex interactions into atomic steps.
  - 100% monorepo green test suite preserved (2,014 / 2,014 passing tests).

---

### Phase 10: Advanced Browser Capabilities
- **Scope**:
  - Network request/response interception, API mocking, and network assertions.
  - Console log and uncaught JS error capture into execution telemetry.
  - Video recording configuration and playback in execution reports.
  - Context-level browser permission grants (`context.grantPermissions(List.of("geolocation", "notifications"))`).
- **Status**: **COMPLETED & VERIFIED** (Closure Report: [`docs/roadmap/phase-10/PHASE-10-CLOSURE-REPORT.md`](file:///Users/shivam/Desktop/open-automate/docs/roadmap/phase-10/PHASE-10-CLOSURE-REPORT.md))
- **Dependencies**: Phase 4.
- **Acceptance Criteria**:
  - Mocked network routes return configured responses.
  - JavaScript errors collected and surfaced in execution telemetry.

---

### Phase 11: End-to-End Multi-Browser Regression
- **Scope**:
  - Full end-to-end regression across Chromium, Firefox, and WebKit:
    1. Create project.
    2. Spy elements.
    3. Record interactions.
    4. Edit test steps.
    5. Save and reload test case.
    6. Execute with dataset.
    7. Review reports, traces, and artifacts.
- **Status**: **COMPLETED & VERIFIED** (Verification Report: [`docs/roadmap/phase-11/PHASE-11-IMPLEMENTATION-AND-VERIFICATION-REPORT.md`](file:///Users/shivam/Desktop/open-automate/docs/roadmap/phase-11/PHASE-11-IMPLEMENTATION-AND-VERIFICATION-REPORT.md))
- **Dependencies**: All preceding phases.
- **Acceptance Criteria**:
  - 100% test pass rate across supported combinations.
  - Zero regressions on legacy test cases.

---

## 4. Future Enhancements Backlog Reference

Additional capabilities outside the core Phase 1–11 interaction scope are tracked in the dedicated backlog document:
[`docs/roadmap/BROWSER-INTERACTION-FUTURE-ENHANCEMENTS.md`](file:///Users/shivam/Desktop/open-automate/docs/roadmap/BROWSER-INTERACTION-FUTURE-ENHANCEMENTS.md).
