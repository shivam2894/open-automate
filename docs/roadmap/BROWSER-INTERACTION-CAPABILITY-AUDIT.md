# OpenAutomate — Browser Interaction Capability Audit
**Document ID**: `OA-AUDIT-2026-BROWSER-001-REV4`  
**Status**: Authoritative Baseline Audit (Phase 0 Fully Reconciled)  
**Authority**: OpenAutomate Core Engineering  
**Scope**: Full stack inspection across Web Recorder, Object Spy, Test Case Editor, Persistence Engine, Playwright Executor, Data Provider, Distributed Worker Grid, and Test Suites.

---

## 1. Executive Summary & Audit Methodology

OpenAutomate's browser automation capability currently relies on a shared `execution-core` module that is executed directly by the Spring Boot Control Plane ([`ExecutionService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/execution/ExecutionService.java)) or dispatched across the distributed worker grid via [`RemoteExecutionRunner.java`](file:///Users/shivam/Desktop/open-automate/worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java). 

A comprehensive inspection of the codebase reveals that while the foundation is well-architected (declarative YAML persistence, 8-strategy priority locator resolution, data provider variable interpolation, and Playwright execution wrappers), **the set of supported browser interactions is narrow and several layers are disconnected**:
- **Supported `ActionType` Enums**: Only 9 action types exist in [`ActionType.java`](file:///Users/shivam/Desktop/open-automate/execution-core/src/main/java/com/openautomate/model/ActionType.java) (`OPEN_URL`, `CLICK`, `SET_TEXT`, `CLEAR_TEXT`, `SELECT_OPTION`, `PRESS_KEY`, `VERIFY_ELEMENT_VISIBLE`, `VERIFY_TEXT`, `VERIFY_TEXT_EQUALS`).
- **Editor UI Discrepancy**: The frontend [`TestCaseEditor.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/tests/TestCaseEditor.tsx) only exposes 7 of these 9 actions (`SELECT_OPTION` and `PRESS_KEY` are omitted from `ACTION_DEFINITIONS`).
- **Executor Artificial Constraints**: `PRESS_KEY` in [`StepExecutor.java`](file:///Users/shivam/Desktop/open-automate/execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java#L342) throws an exception for any key other than `"Enter"`.
- **Recorder Gaps**: The in-browser recorder agent ([`openautomate-recorder-agent.js`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/recorder/openautomate-recorder-agent.js)) only emits `OPEN_URL`, `CLICK`, and `TEXT_INPUT`. It does not record `SELECT_OPTION`, `PRESS_KEY`, checkboxes, radio buttons, file uploads, hovers, or dialogs.
- **Missing Interaction Paradigms**: File uploads, complex mouse gestures (hover, drag-and-drop, right-click, double-click), native/custom dialogs, multiple browser tabs, iframes/frames, explicit wait synchronization, and element-state assertions are either completely missing or only partially stubbed.

---

## 2. Master Capability Audit Matrix

### Classification Legend:
- **COMPLETE**: Implemented and verified end-to-end across all 7 layers (including full automated test suites).
- **PARTIAL**: Implemented in some layers, but incomplete in others (e.g. backend executor exists, but omitted from frontend editor, recorder, or missing dedicated tests).
- **MISSING**: Not implemented in any layer.
- **DEFECTIVE**: Implemented but restricted by artificial constraints or flawed logic (e.g. `PRESS_KEY` only allowing "Enter", or checkboxes recorded as blind toggle clicks).
- **NOT APPLICABLE**: Not relevant to that specific subsystem.

| Feature | Recorder | Object Spy | Editor | Persistence | Executor | Data Provider | Tests | Overall Status |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **1.1 Text Inputs (Standard Text / Password / Textarea)** | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | **COMPLETE** |
| **1.1 Number / Email / URL Specialized Inputs** | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | **COMPLETE** |
| **1.1 Text Appending & Keystroke Delay (`append`, `typingDelayMs`)** | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | **COMPLETE** |
| **1.1 Contenteditable Fields / Rich Text** | MISSING | PARTIAL | MISSING | MISSING | MISSING | MISSING | MISSING | **MISSING** |
| **1.2 Native HTML Select (Value & Label Selection)** | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | **COMPLETE** |
| **1.2 Native HTML Select (Index / Multi / `VERIFY_SELECTED_OPTION`)**| COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | **COMPLETE** |
| **1.3 Custom Dropdowns (Generic `SELECT_CUSTOM_OPTION`)** | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | **COMPLETE** |
| **1.4 Checkboxes (`CHECK` / `UNCHECK` / `SET_CHECKED`)** | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | **COMPLETE** |
| **1.4 Checkbox Verification (`VERIFY_CHECKED` / `VERIFY_NOT_CHECKED`)** | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | NOT APPLICABLE | COMPLETE | **COMPLETE** |
| **1.4 Radio Buttons (`SELECT_RADIO`)** | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | **COMPLETE** |
| **1.4 Radio Button Verification (`VERIFY_RADIO_SELECTED` / `VERIFY_RADIO_NOT_SELECTED`)** | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | NOT APPLICABLE | COMPLETE | **COMPLETE** |
| **1.4 Native HTML5 Controls (Toggle / Slider / Color / Native Date-Time)** | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | **COMPLETE** |
| **2.1 File Upload (`UPLOAD_FILE` Direct DOM setInputFiles)** | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | **COMPLETE** |
| **2.2 File Upload Path Security & Node-Local Containment** | NOT APPLICABLE | NOT APPLICABLE | COMPLETE | COMPLETE | COMPLETE | NOT APPLICABLE | COMPLETE | **COMPLETE** |
| **3.1 Mouse Double Click (`DOUBLE_CLICK`)** | MISSING | COMPLETE | MISSING | MISSING | MISSING | NOT APPLICABLE | MISSING | **MISSING** |
| **3.1 Mouse Right Click (`RIGHT_CLICK` / Context Menu)** | MISSING | COMPLETE | MISSING | MISSING | MISSING | NOT APPLICABLE | MISSING | **MISSING** |
| **3.1 Mouse Hover (`HOVER`)** | MISSING | COMPLETE | MISSING | MISSING | MISSING | NOT APPLICABLE | MISSING | **MISSING** |
| **3.1 Mouse Move / Drag & Drop (`DRAG_TO`)** | MISSING | PARTIAL | MISSING | MISSING | MISSING | NOT APPLICABLE | MISSING | **MISSING** |
| **3.1 Mouse Wheel Scrolling (`SCROLL_PAGE`)** | MISSING | NOT APPLICABLE | MISSING | MISSING | MISSING | NOT APPLICABLE | MISSING | **MISSING** |
| **3.2 General Key Press (All Keys / Tab / Esc / Arrows)** | MISSING | NOT APPLICABLE | MISSING | COMPLETE | DEFECTIVE | PARTIAL | DEFECTIVE | **DEFECTIVE** |
| **3.2 Keyboard Shortcuts & Modifiers (Ctrl+A/C/V)** | MISSING | NOT APPLICABLE | MISSING | MISSING | MISSING | NOT APPLICABLE | MISSING | **MISSING** |
| **4.1 JavaScript Dialogs (Alert / Confirm / Prompt)** | MISSING | NOT APPLICABLE | MISSING | MISSING | MISSING | MISSING | MISSING | **MISSING** |
| **4.2 File Chooser Event Handling (`page.waitForFileChooser`)** | MISSING | NOT APPLICABLE | MISSING | MISSING | MISSING | MISSING | MISSING | **MISSING** |
| **4.3 Multi-Tab & Popup Window Lifecycle** | MISSING | NOT APPLICABLE | MISSING | MISSING | MISSING | NOT APPLICABLE | MISSING | **MISSING** |
| **4.4 File Downloads & Verification** | MISSING | NOT APPLICABLE | MISSING | MISSING | MISSING | MISSING | MISSING | **MISSING** |
| **5.1 Single / Nested Iframes (Immutable `FrameLocator` Chains)** | MISSING | DEFECTIVE | MISSING | MISSING | MISSING | NOT APPLICABLE | MISSING | **MISSING** |
| **6.1 Explicit Waits (Visible / Hidden / Attached / State)**| MISSING | NOT APPLICABLE | MISSING | MISSING | MISSING | NOT APPLICABLE | MISSING | **MISSING** |
| **6.2 Page / URL / Network Synchronization Waits** | MISSING | NOT APPLICABLE | MISSING | MISSING | MISSING | MISSING | MISSING | **MISSING** |
| **7.1 Element State Assertions (Exists/Enabled/Disabled)** | MISSING | PARTIAL | MISSING | MISSING | MISSING | NOT APPLICABLE | MISSING | **MISSING** |
| **7.2 Text Assertions (Contains / Equals)** | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | **COMPLETE** |
| **7.2 Attribute & Count Assertions (Attribute Equals/Count)** | MISSING | COMPLETE | MISSING | MISSING | MISSING | MISSING | MISSING | **MISSING** |
| **7.3 Page Assertions (Title / URL / Status)** | MISSING | NOT APPLICABLE | MISSING | MISSING | MISSING | MISSING | MISSING | **MISSING** |
| **8.1 Data Provider Dynamic Interpolation** | COMPLETE | NOT APPLICABLE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | COMPLETE | **COMPLETE** |
| **9.1 Shadow DOM & Web Components** | MISSING | DEFECTIVE | NOT APPLICABLE | NOT APPLICABLE | PARTIAL | NOT APPLICABLE | MISSING | **PARTIAL** |
| **10.1 Screenshots (Step / Failure / Full-page)** | COMPLETE | NOT APPLICABLE | COMPLETE | COMPLETE | COMPLETE | NOT APPLICABLE | COMPLETE | **COMPLETE** |
| **10.2 Network Interception & Configured Response Mocking** | MISSING | NOT APPLICABLE | MISSING | MISSING | MISSING | MISSING | MISSING | **MISSING** |
| **10.3 Console Logs & JS Errors Capture** | NOT APPLICABLE | NOT APPLICABLE | NOT APPLICABLE | PARTIAL | PARTIAL | NOT APPLICABLE | PARTIAL | **PARTIAL** |

---

## 3. Deep-Dive Gap Analysis & Root Cause Audit

### 3.1 Form Controls (Phase 1)
- **1. Text Inputs (`SET_TEXT`, `CLEAR_TEXT`)**:
  - *Current*: `SET_TEXT` uses `locator.fill(text)`. `CLEAR_TEXT` uses `locator.clear()`.
  - *Gap*: Lacks appending mode (`append: boolean`), standardized typing delay emulation (**`typingDelayMs`**), and support for `contenteditable` elements.
  - *Recorder-First Status*: Standard text entry is captured via `openautomate-recorder-agent.js`. Text appending (`append: true`) and artificial typing delays (`typingDelayMs`) represent editor-side execution tuning parameters (browser DOM input events report final aggregated values); they are authored in `TestCaseEditor.tsx` rather than emitted as raw DOM events.
- **2. Native HTML Select (`SELECT_OPTION`, `VERIFY_SELECTED_OPTION`)**:
  - *Current*: Backend executor verifies `<select>` tag, evaluates `disabled`, and attempts `selectOption` via `optionValue` or `optionLabel`.
  - *Defects*:
    - **Editor UI**: Completely absent from `ACTION_DEFINITIONS` in [`TestCaseEditor.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/tests/TestCaseEditor.tsx#L47-L61).
    - **Recorder Agent**: Clicks on `<select>` are recorded as generic `CLICK` events ([`openautomate-recorder-agent.js`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/recorder/openautomate-recorder-agent.js#L440)); `change` event listener does not emit `SELECT_OPTION`.
    - **Executor**: Lacks selection by index (`optionIndex`), multi-select array, and verification action `VERIFY_SELECTED_OPTION`.
  - *Verification Semantics*: `VERIFY_SELECTED_OPTION` supports single-select (via `expectedValue` or `expectedLabel`) and multi-select (via `expectedValues: List<String>` or `expectedLabels: List<String>`).
- **3. Custom Dropdowns (`SELECT_CUSTOM_OPTION`)**:
  - *Current*: Completely missing. Clicks on modern dropdowns (React-Select, Angular Material, MUI, Bootstrap) record as disconnected clicks on arbitrary wrapper `<div>` or `<span>` elements.
  - *Standardized Parameter Contract*:
    - `triggerObjectId` (String, required): Repository ID of the dropdown trigger element.
    - Selection Target (mutually exclusive):
      - `optionObjectId` (String, optional): Repository ID of target option.
      - `optionText` (String, optional): Accessible text/label of target option.
    - `searchQuery` (String, optional): Filter text to type before selecting option.
    - `isMultiSelect` (Boolean, default `false`): Supports multiple option choices without requiring menu re-open.
    - `portalRoot` (String, optional): CSS selector for portal containers attached to `body`.
    - `timeoutMs` (Integer, default `5000`): Bounded wait for options.
  - *Recorder-First Status*: The recorder agent captures the trigger click and the subsequent option click. The coalescing engine in `RecordedTestCaseImportService` recognizes the open-then-select composite sequence; manual authoring in `TestCaseEditor.tsx` provides full configuration.
- **4. Checkboxes and Radio Buttons**:
  - *Current*: Recorded and authored as blind `CLICK` actions.
  - *Defect*: Clicks toggle state. A test expecting a checkbox to be checked will inadvertently uncheck it if already checked.
  - *Requirement*: Dedicated `CHECK`, `UNCHECK`, `SET_CHECKED`, and state assertions **`VERIFY_CHECKED`** and **`VERIFY_NOT_CHECKED`** using Playwright's `locator.check()`, `locator.uncheck()`, and `locator.isChecked()`.
  - *Radio Buttons*: Add `SELECT_RADIO` and state assertions **`VERIFY_RADIO_SELECTED`** and **`VERIFY_RADIO_NOT_SELECTED`**.
  - *Recorder-First Status*: `openautomate-recorder-agent.js` detects `change`/`click` on `input[type="checkbox"]` and emits `CHECK`/`UNCHECK` based on `el.checked`. Radio clicks emit `SELECT_RADIO`. Verification actions (`VERIFY_CHECKED`, `VERIFY_RADIO_SELECTED`, etc.) are assertion steps authored via Object Spy / Recorder HUD or `TestCaseEditor.tsx`.
- **5. Phase Scope Decision for Extended Controls**:
  - **Included in Phase 1 (1.4 Other Form Controls)**:
    - Toggle switches (styled checkboxes and `role="switch"`).
    - Native HTML5 inputs: Range sliders (`<input type="range">`), Color pickers (`<input type="color">`), and Native Date/Time inputs (`<input type="date">`, `<input type="time">`, `<input type="datetime-local">`) via direct standard value setting (`SET_RANGE_VALUE`, `SET_COLOR`, `SET_DATE_TIME` or validated `fill`). Verified via `VERIFY_INPUT_VALUE`.
  - **Deferred to Phase 9 / 1.3**:
    - Complex composite custom calendar/date pickers (popup calendar modals, multi-month pickers, date-range widgets) require compound overlay navigation and are treated as custom widgets.

---

### 3.2 File Upload: Phase 2 vs Phase 4 Architectural Distinction

A critical architectural distinction is established between **Phase 2 (`UPLOAD_FILE`)** and **Phase 4 (`waitForFileChooser`)**:

```
[ Phase 2: UPLOAD_FILE ]
Test Step target: <input type="file"> (visible or hidden)
   │
   ├── 1. Resolve Project-Relative File Path
   ├── 2. Perform Canonical Path Containment Security Check on Node
   └── 3. Playwright Direct Attach: locator.setInputFiles(filePaths)
          (No OS file chooser dialog event involved)

[ Phase 4: FILE CHOOSER EVENT ]
Test Step target: "Upload Document" custom button / dropzone / trigger
   │
   ├── 1. Register Playwright Event Listener: page.waitForFileChooser()
   ├── 2. Trigger Action: triggerLocator.click()
   ├── 3. Catch Asynchronous FileChooser Event from Browser Context
   └── 4. Supply Validated Files: fileChooser.setFiles(filePaths)
          (Handles dynamic JS triggers and popup file dialogs)
```

#### Phase 2 Distributed Security Architecture:
- Validate canonical path containment **on the specific node that accesses the file** (whether Control Plane or Worker Node).
- Validation occurs **strictly after Data Provider variable interpolation** (`${filePath}`).
- Enforce rejection of:
  - Path traversal (`../` or `..\`).
  - Absolute paths outside `<base-dir>/projects/<projectId>/resources/`.
  - Symbolic link escapes outside project resources.
  - Unauthorized cross-project file access.
  - Missing or unreadable files.

---

### 3.3 Mouse and Keyboard Interactions (Phase 3) — COMPLETE AND VERIFIED
- **Standardized Text-Entry Delay**:
  - The canonical parameter name across the entire platform (audit, DTOs, editor, and executor) is **`typingDelayMs`**.
- **Keyboard `PRESS_KEY` (GENERALIZED & CANONICAL)**:
  - Canonical validator and normalizer implemented in `KeyboardKeyValidator.java`. Supports all standard Playwright key identifiers (`Tab`, `Escape`, `Space`, `Backspace`, `Delete`, `Insert`, `Home`, `End`, `PageUp`, `PageDown`, `ArrowDown`, `ArrowUp`, `ArrowLeft`, `ArrowRight`, `F1`-`F12`, etc.) and single printable ASCII/Unicode characters.
  - Compound modifier shortcuts (`Control+A`, `Control+C`, `Control+V`, `Control+X`, `Control+Z`, `Shift+Tab`, `Alt+F4`, `Meta+K`) supported with case-insensitive normalization and automatic release of modifier keys (`Control`, `Alt`, `Shift`, `Meta`) in `finally` blocks via `KeyboardKeyValidator.releaseModifiers(page)`.
  - Element-targeted keypresses invoke `locator.press(key)` with configurable timeout, while page-level keypresses invoke `page.keyboard().press(key)`.
- **Mouse Interactions (IMPLEMENTED & VERIFIED)**:
  - `DOUBLE_CLICK`: Native Playwright locator double-click via `locator.dblclick(options)`.
  - `RIGHT_CLICK`: Native context menu click via `locator.click(new Locator.ClickOptions().setButton(MouseButton.RIGHT))`.
  - `HOVER`: Native pointer hover via `locator.hover(options)` triggering dynamic CSS `:hover` states and reveals hover menus/tooltips.
  - `DRAG_TO`: Dual-object interaction resolving source `objectId` and target `parameters.destinationObjectId` with optional `force` parameter via `sourceLocator.dragTo(destLocator, dragOptions)`.
  - `SCROLL_PAGE`: Supports direction-based (`DOWN`, `UP`, `LEFT`, `RIGHT`) with `amount` pixels or explicit `deltaX`/`deltaY`. Dispatches container scroll when `objectId` is provided, or viewport scroll (`page.mouse().wheel()`) when `objectId` is omitted.
- **Recorder Coalescence & Capture**:
  - Non-character command keys (`Enter`, `Tab`, `Escape`, navigation) and modifier shortcuts are captured as `PRESS_KEY`.
  - Native browser `dblclick` events emit `DOUBLE_CLICK` with automatic deduplication of preceding single `CLICK` events on import.
  - `contextmenu` events emit `RIGHT_CLICK`.
  - HTML5 `dragstart` / `drop` pairs emit `DRAG_TO` capturing source and destination candidate locators.
  - Debounced `mouseover` (>600ms on interactive menu triggers) emits `HOVER`.

---

### 3.4 Browser Dialogs, Tabs, Popups & Downloads (Phase 4)
- **Dialogs**: Native `window.alert()`, `window.confirm()`, and `window.prompt()` freeze execution or auto-dismiss without verification if unhandled. Requires `page.onDialog` default listener and explicit `HANDLE_DIALOG` step.
- **Multi-Tab / Popups**: Test runner currently binds strictly to the initial `Page`. Requires multi-page context listener with `SWITCH_TAB`, `CLOSE_TAB`, and `SWITCH_TO_MAIN_TAB`.
- **Downloads**: Requires `page.waitForDownload()`, saving artifacts under the execution directory, and verifying filename, existence, and size.

---

### 3.5 Frames and Iframes: Immutable `FrameLocator` Resolution (Phase 5)
- **Prohibition of Mutable Global Frame State**:
  - To prevent race conditions, memory leaks, and distributed execution state corruption, explicit mutable frame-switching actions (`SWITCH_FRAME`, `SWITCH_TO_PARENT_FRAME`) are **omitted from the architecture**.
  - All targets residing within iframes store their complete frame ancestry chain directly in `TestObject` metadata:
    ```yaml
    framePath:
      - strategy: CSS
        value: "iframe#payment-frame"
      - strategy: CSS
        value: "iframe.card-details"
    ```
  - `PlaywrightLocatorResolver` creates an immutable chained locator on demand:
    `page.frameLocator("iframe#payment-frame").frameLocator("iframe.card-details").locator(targetSelector)`
  - Guarantees complete idempotence, safe multi-tab execution, and full distributed worker compatibility.
  - Cross-origin frame limitations: Modern browsers restrict synchronous DOM property inspection across cross-origin frames during Web Spy inspection; users must supply explicit frame selectors for cross-origin iframes.

---

### 3.6 Wait and Synchronization (Phase 6)
- Provide dedicated wait actions (`WAIT_FOR_ELEMENT_VISIBLE`, `WAIT_FOR_ELEMENT_HIDDEN`, `WAIT_FOR_ELEMENT_ATTACHED`, `WAIT_FOR_ELEMENT_ENABLED`, `WAIT_FOR_URL`, `WAIT_FOR_NAVIGATION`, `PAUSE`).
- Use Playwright's native auto-waiting states (`WaitForSelectorState`) with step-level configurable timeouts (`timeoutMs`). Avoid blind `Thread.sleep()`.

---

### 3.7 Assertions & Verification Framework (Phase 7)
- **Separation of Concerns**: Clearly distinguish assertion failures (`StepExecutionStatus.FAILED`) from infrastructure/system errors (`StepExecutionStatus.ERROR`).
- **Structured Results**: Return structured `expectedValue` and `actualValue` in `StepFailureDetails`.
- **Secret Masking**: Passwords, tokens, and secret parameters must be scrubbed (`[MASKED]`) from failure diagnostics and reports.

---

### 3.8 Phase 10 vs Phase 12+ Future Backlog Boundaries
To maintain strict architectural boundaries and avoid overlapping scope:
1. **Geolocation & Permissions**:
   - **Phase 10**: Context-level permission grants (e.g. `context.grantPermissions(List.of("geolocation"))`).
   - **Phase 13 Backlog**: Coordinate spoofing and timezone override (`context.setGeolocation(...)`, `context.setTimezoneId(...)`).
2. **Network Capabilities**:
   - **Phase 10**: Deterministic request interception, request/response logging, and static configured API response mocking (`page.route(...)`).
   - **Phase 13 Backlog**: Dynamic network fault injection (`ABORT_ROUTE`, artificial latency delays `DELAY_ROUTE`, offline throttling).
3. **Storage & State**:
   - **Phase 10**: Pure telemetry, network mocking, console logs, and video recording. (Storage is omitted from Phase 10).
   - **Phase 12 Backlog**: Cookie management (`SET_COOKIE`, `GET_COOKIE`), Web Storage (`localStorage`, `sessionStorage`), and authenticated storage state reuse (`storageState.json`).

---

## 4. Cross-Browser Support Classification Rubric

1. **`SUPPORTED`**: The capability executes identically and passes all verification tests on the engine without workarounds.
2. **`SUPPORTED_WITH_LIMITATIONS`**: The capability functions, but with engine-specific caveats (e.g. WebKit file chooser timing differences, Firefox touch event emulation nuances). Caveats must be explicitly documented.
3. **`UNSUPPORTED_BY_BROWSER`**: The underlying browser engine natively prohibits the interaction (e.g. certain proprietary video codecs or browser-specific permissions).
4. **`NOT_APPLICABLE`**: The interaction is headless/OS-specific and does not apply to the browser engine.

---

## 5. Security & Boundary Enforcement Rules

1. **Node-Local Path Containment**:
   - Path validation occurs on the node running the browser (Control Plane or Grid Worker).
   - Validation occurs **strictly after variable interpolation**.
   - Path must resolve inside `<base-dir>/projects/<projectId>/resources/`.
2. **Network Safety**: Target URLs must pass `NetworkSafetyValidator` to prevent SSRF against cloud metadata or private infrastructure.
3. **Sensitive Data Masking**: Fields matching `(?i).*(password|passwd|pwd|secret|token).*` are masked in execution logs, database records, and assertion diagnostics.
4. **Non-Breaking Serialization**: Jackson deserialization maintains `FAIL_ON_UNKNOWN_PROPERTIES=false`. Older test cases deserialize cleanly without migrations.
