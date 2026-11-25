# OpenAutomate — Browser Capability Increment (Phases 1–11)
# Complete Manual UI Verification Guide & Checklist

**Document ID**: `OA-VERIFY-UI-GUIDE-REV1`  
**Target Environment**: Running Local Docker Stack (`http://localhost:3000`)  
**Test Fixture**: `http://localhost:8000/phase9-all-actions-fixture.html`  
**Test Browser**: Google Chrome (Profile: `Shivam`, with paired OpenAutomate Extension `mddjccoeflpendpjhmgeoaidcinldgoj`)  
**Default Credentials**: `super_admin@cdac.in` / `Admin@123456`  

---

## 1. Verification Preflight & Prerequisites

Ensure the following URLs are open and accessible in your Chrome browser:

1. **OpenAutomate Web Application**: Open [`http://localhost:3000`](http://localhost:3000).
2. **Interactive Test Fixture**: Open [`http://localhost:8000/phase9-all-actions-fixture.html`](http://localhost:8000/phase9-all-actions-fixture.html) in a separate tab.
3. **Workspace Navigation**:
   - Log in using `super_admin@cdac.in` / `Admin@123456`.
   - On the Projects Dashboard, click into your active verification project: **`docker-verify-1795451413`** (or create/open any project).

---

## 2. Quick-Path Verification Workflow (Recommended Sequence)

To verify all 11 phases efficiently without jumping across unrelated tabs, follow this natural 6-step testing flow:

```mermaid
flowchart LR
    A["1. Extension & Object Spy<br/>(Phases 5, 9, 11)"] --> B["2. Web Recorder<br/>(Phases 1, 3, 9, 11)"]
    B --> C["3. Test Case Editor<br/>(Phases 1, 2, 3, 4, 6, 7)"]
    C --> D["4. Data Manager & Grid<br/>(Phase 8)"]
    D --> E["5. Tri-Engine Execution<br/>(Phases 1-9, 11)"]
    E --> F["6. Video & Telemetry<br/>(Phase 10)"]
```

---

## 3. Phase-by-Phase Verification Checklist

### Phase 1: Form Controls (Inputs, Selects, Checkboxes, Radios, HTML5)

#### What was built:
- Specialized text input parameters: `typingDelayMs` (human cadence emulation) and `append: true` (append without clearing).
- Native dropdowns: `SELECT_OPTION` (by visible text, option value, or numeric index), multi-select `<select multiple>`, and assertion `VERIFY_SELECTED_OPTION`.
- Custom dropdowns: `SELECT_CUSTOM_OPTION` (composite trigger open + option pick).
- Checkboxes & toggles: `CHECK`, `UNCHECK`, `SET_CHECKED`, and state assertions `VERIFY_CHECKED`, `VERIFY_NOT_CHECKED` (supports native inputs and `role="switch"`).
- Radio buttons: `SELECT_RADIO` and assertions `VERIFY_RADIO_SELECTED`, `VERIFY_RADIO_NOT_SELECTED`.
- Extended HTML5 controls: Native range sliders (`SET_RANGE_VALUE`), color pickers (`SET_COLOR`), and date/time pickers (`SET_DATE_TIME`), verified via `VERIFY_INPUT_VALUE`.

#### How to verify on the UI:
1. Navigate to **Test Cases** tab $\to$ Click on an existing test case or click **+ New Test Case**.
2. Click **Add Step**:
   - In the **Action Type** dropdown, confirm the presence of:
     - `SET_TEXT`
     - `SELECT_OPTION`
     - `SELECT_CUSTOM_OPTION`
     - `CHECK`, `UNCHECK`, `SET_CHECKED`
     - `SELECT_RADIO`
     - `SET_RANGE_VALUE`
     - `SET_COLOR`
     - `SET_DATE_TIME`
3. Select `SET_TEXT`:
   - Verify parameter fields for **Typing Delay (ms)** (`typingDelayMs`) and **Append Text** (`append: true`) checkbox appear in the step parameter form.
4. Select `SELECT_OPTION`:
   - Verify selection mode dropdown: `By Value`, `By Label`, `By Index`.
5. Select `SET_RANGE_VALUE`:
   - Verify numeric value input is available.
6. Select `SET_COLOR`:
   - Verify hex color string parameter input (`#rrggbb`).

- [ ] **Phase 1 Verified**: Form control actions and specialized parameter editors render and configure correctly in `TestCaseEditor`.

---

### Phase 2: File Upload (Direct DOM File Input & Project Resources)

#### What was built:
- Direct DOM file upload (`UPLOAD_FILE`) targeting `<input type="file">` via Playwright's `locator.setInputFiles()`.
- Dedicated **Project Resources** manager allowing users to upload dummy test files into the workspace container.
- Dropdown selector in `TestCaseEditor` allowing users to select an uploaded project resource directly instead of typing raw file system paths.
- Node-local path security validation blocking path traversal (`../`) and unauthorized symlinks.

#### How to verify on the UI:
1. In the project workspace left navigation sidebar, click on **Test Resources** (or **Project Resources**).
2. Look at the **Project Resources Manager**:
   - Verify that existing uploaded files are listed (e.g. `dummy-upload.txt`, `sample.pdf`, `test-data.csv`) with their file size, type, and upload date.
   - Click **Upload File**, select any dummy file from your machine (e.g. a small `.txt`, `.csv`, or `.png`), and upload it. Confirm it appears immediately in the table.
3. Navigate to **Test Cases** $\to$ Edit a test case $\to$ Add step `UPLOAD_FILE`:
   - Target an `<input type="file">` object (e.g. `obj-file-input` or inspect one on the fixture).
   - In the **File Selection** section:
     - Confirm there is a **Project Resource Dropdown** displaying all files uploaded in your project.
     - Select your uploaded file from the dropdown.
     - Confirm the parameter resolves to `dummy-upload.txt` or `${filePath}` variable.

- [ ] **Phase 2 Verified**: Project Resources allows uploading dummy files and the `UPLOAD_FILE` action provides a dropdown to select project resources.

---

### Phase 3: Mouse & Keyboard Interactions

#### What was built:
- Full canonical Playwright keyboard keys (`Tab`, `Escape`, `Space`, `Enter`, `Backspace`, `Delete`, `ArrowDown`, `ArrowUp`, `ArrowLeft`, `ArrowRight`, `Home`, `End`, `PageDown`, `F1`–`F12`).
- Modifier shortcuts with automatic physical modifier release (`Control+A`, `Control+C`, `Control+V`, `Meta+K`, `Shift+Tab`).
- Element-level (`locator.press`) vs page-level (`page.keyboard().press`) key dispatches.
- Mouse pointer actions: `DOUBLE_CLICK`, `RIGHT_CLICK` (context menu), `HOVER` (triggers CSS `:hover` states and reveals hover menus/tooltips), `DRAG_TO` (source element to destination element), and `SCROLL_PAGE` (direction-based or delta-based container/viewport scrolling).

#### How to verify on the UI:
1. In `TestCaseEditor`, add a new step and verify the following action types exist:
   - `PRESS_KEY`
   - `HOVER`
   - `DOUBLE_CLICK`
   - `RIGHT_CLICK`
   - `DRAG_TO`
   - `SCROLL_PAGE`
2. Test `HOVER`:
   - On the fixture page [`http://localhost:8000/phase9-all-actions-fixture.html`](http://localhost:8000/phase9-all-actions-fixture.html), locate the **Hover Me For Dropdown** button.
   - Hovering mouse over it reveals the hidden dropdown menu items (`Action 1`, `Action 2`).
   - Run a test step with `HOVER` targeting that button; verify execution log shows mouse positioned over element and hover menu rendered.
3. Test `DRAG_TO`:
   - On the fixture page, locate the **Drag & Drop Sandbox** (`#drag-source` and `#drop-target`).
   - A step with `DRAG_TO` configured with Source `#drag-source` and Target `#drop-target` moves the item and turns the target box green (`Dropped!`).

- [ ] **Phase 3 Verified**: Pointer actions (`HOVER`, `DOUBLE_CLICK`, `RIGHT_CLICK`, `DRAG_TO`, `SCROLL_PAGE`) and keyboard shortcuts configure and execute properly.

---

### Phase 4: Browser Dialogs, Tabs, Popups & Downloads

#### What was built:
- Native JavaScript dialog automation: `HANDLE_DIALOG` (accept, dismiss, or supply text for `prompt()`).
- Asynchronous File Chooser event handling (`page.waitForFileChooser`) for custom styled buttons/dropzones that launch OS pickers.
- Multi-Tab & Popup management: `SWITCH_TAB` (by title/URL pattern or index), `CLOSE_TAB`, `SWITCH_TO_MAIN_TAB`.
- Downloads: `page.waitForDownload()` capturing downloaded files and saving them as execution artifacts.

#### How to verify on the UI:
1. In `TestCaseEditor`, check that `HANDLE_DIALOG`, `SWITCH_TAB`, and `CLOSE_TAB` are available in the action catalog.
2. In `HANDLE_DIALOG`:
   - Verify dialog action options: `ACCEPT`, `DISMISS`, `PROMPT_TEXT`.
   - Verify optional `promptText` parameter input.
3. In `SWITCH_TAB`:
   - Verify matching strategy: `By Index` or `By Title / URL Pattern`.

- [ ] **Phase 4 Verified**: Dialog handling, multi-tab switching, and popup step configurations are present and functional.

---

### Phase 5: Frames & Iframes (Immutable FrameLocator Chaining)

#### What was built:
- Elimination of mutable global frame switches (`SWITCH_FRAME` with mutable state prohibited).
- Immutable chained `FrameLocator` resolution: `page.frameLocator("iframe#frame1").frameLocator("iframe#subframe").locator("#element")`.
- `TestObject` schema v2.0 persisting `frameAncestry` list and `isIframeContainer: boolean`.
- Deterministic detached frame failure reporting (`FRAME_DETACHED`).

#### How to verify on the UI:
1. Navigate to **Object Repository** tab in your workspace.
2. Click on any inspected element located inside an iframe (or inspect one on the fixture):
   - Notice the **Frame Ancestry** badge or path list displayed in the object detail drawer (e.g. `iframe#nested-frame-1 > iframe#nested-frame-2`).
   - Notice the toggle/badge for `isIframeContainer`.
3. In `TestCaseEditor`, observe that element actions target the object directly; OpenAutomate resolves the nested frame hierarchy immutably during execution without needing separate "Switch Frame" / "Switch to Default Content" steps.

- [ ] **Phase 5 Verified**: Frame ancestry is displayed on TestObjects and element locators resolve cleanly across iframe boundaries.

---

### Phase 6: Wait & Synchronization Capabilities

#### What was built:
- 13 canonical wait and synchronization actions:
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
  - `WAIT_FOR_PAGE_READINESS` (`networkidle`, `load`, `domcontentloaded`)
  - `WAIT_FOR_FUNCTION` (custom JS predicate)
  - `WAIT_FOR_NETWORK_RESPONSE` (URL pattern & status code)
- Configurable `timeoutMs` per step.

#### How to verify on the UI:
1. In `TestCaseEditor`, click **Add Step** and scroll down to the **Wait & Synchronization** section.
2. Verify all wait actions appear in the dropdown.
3. Select `WAIT_FOR_PAGE_READINESS`:
   - Confirm dropdown options for readiness state: `DOM_CONTENT_LOADED`, `LOAD`, `NETWORK_IDLE`.
4. Select `WAIT_FOR_TEXT`:
   - Confirm target element object input, expected text string, and timeout (ms) fields appear.

- [ ] **Phase 6 Verified**: Synchronization actions with custom timeouts and readiness states are fully exposed in the UI.

---

### Phase 7: Assertions & Verification Framework

#### What was built:
- 17 canonical assertion actions:
  - Presence & Visibility: `VERIFY_ELEMENT_PRESENT`, `VERIFY_ELEMENT_NOT_PRESENT`, `VERIFY_ELEMENT_VISIBLE`, `VERIFY_ELEMENT_NOT_VISIBLE`, `VERIFY_ELEMENT_ENABLED`, `VERIFY_ELEMENT_DISABLED`.
  - Form State: `VERIFY_CHECKED`, `VERIFY_NOT_CHECKED`, `VERIFY_RADIO_SELECTED`, `VERIFY_RADIO_NOT_SELECTED`, `VERIFY_SELECTED_OPTION`.
  - Content & Attributes: `VERIFY_TEXT` (modes: `EQUALS`, `CONTAINS`, `REGEX`, `STARTS_WITH`, `ENDS_WITH`, `caseSensitive`), `VERIFY_ATTRIBUTE`, `VERIFY_INPUT_VALUE`, `VERIFY_ELEMENT_COUNT`.
  - Page Assertions: `VERIFY_PAGE_TITLE`, `VERIFY_URL`.
- Structured failure reporting with **Expected vs Actual** comparison and sensitive password credential masking.

#### How to verify on the UI:
1. In `TestCaseEditor`, add an assertion step (e.g. `VERIFY_TEXT` or `VERIFY_ELEMENT_VISIBLE`).
2. For `VERIFY_TEXT`:
   - Verify comparison mode dropdown: `EQUALS`, `CONTAINS`, `REGEX`, `STARTS_WITH`, `ENDS_WITH`.
   - Check the `Case Sensitive` toggle.
3. Inspect an execution failure in **Executions** tab:
   - Click **View Report** on any failed step.
   - Verify the modal displays a dedicated **Assertion Failure Card** showing:
     - `Expected`: the configured assertion value.
     - `Actual`: the real value captured from the live DOM.
     - Clear distinction between an Assertion Failure (`FAILED`) and a System Exception (`ERROR`).

- [ ] **Phase 7 Verified**: All assertion types render in `TestCaseEditor` and execution reports display structured Expected vs Actual comparisons.

---

### Phase 8: Data-Driven Execution (Data Manager & Tabular Grid Editor)

#### What was built:
- Data Manager workspace tab for CSV/JSON dataset management.
- In-place Tabular Spreadsheet Grid Editor with optimistic concurrency check.
- Dataset column to test case variable mapping with **Auto-Match** algorithm.
- Multi-iteration execution engine running iterations independently and aggregating results under Flyway V15 database constraints.

#### How to verify on the UI:
1. Navigate to the **Data Manager** (or **Data**) tab in your workspace.
2. Click on the **Grid** button next to `verify_users.csv`:
   - Verify the tabular spreadsheet renders columns: `username`, `target_slider`, `expected_status`.
   - Double-click on any cell (e.g. row 1, `Alice`), edit the value, and press Enter.
   - Notice the **Save Changes** button activates.
   - Click **Save Changes**; verify the notification confirms the dataset was persisted successfully.
3. Close the Grid Editor and click **Mappings**:
   - Verify the **Variable Mappings** modal opens.
   - Click **Auto-Match Variables**; confirm it automatically maps `${username}` $\to$ `username` and `${target_slider}` $\to$ `target_slider`.
4. Navigate to **Executions** tab:
   - Locate a data-driven execution (e.g. `Data Driven Range and URL Verification`).
   - Notice the execution card lists both **Iteration 1** and **Iteration 2** with their individual run statuses, duration, and parameter values.

- [ ] **Phase 8 Verified**: Tabular grid editing, cell persistence, variable auto-match, and multi-iteration execution history operate seamlessly.

---

### Phase 9: Advanced Element Support (Rich Text, Sliders, Tables, Comboboxes)

#### What was built:
- `SET_CONTENTEDITABLE_TEXT`: Rich text input and replacement across contenteditable editors (TinyMCE, Quill, CKEditor, TipTap).
- `FORMAT_RICH_TEXT`: Keyboard formatting commands (bold, italic, underline, lists).
- `SET_SLIDER_VALUE`: Universal slider drag and keyboard nudge on `<input type="range">` and ARIA sliders.
- `INTERACT_TABLE_CELL`: Data grid cell targeting by row index, column header, or cell predicate match.
- `SELECT_COMBOBOX_OPTION`: Universal W3C ARIA Combobox with search input and portal option selection.
- `SELECT_CALENDAR_DATE`: Date picker popover traversal.
- `EXPAND_TREE_NODE`, `SELECT_TREE_NODE`, `SCROLL_TO_VIRTUAL_ITEM`.

#### How to verify on the UI:
1. Open the test fixture [`http://localhost:8000/phase9-all-actions-fixture.html`](http://localhost:8000/phase9-all-actions-fixture.html) in Chrome:
   - Notice the dedicated sections:
     - **Unified Range Slider** (`#unified-range-input`)
     - **Rich Text ContentEditable Editor** (`#unified-ce-editor`)
     - **Dynamic Data Table** (`#users-table`) with action buttons on each row.
     - **Custom ARIA Combobox / Autocomplete**
     - **Calendar Date Picker**
2. In `TestCaseEditor`, observe parameter configurations for:
   - `SET_SLIDER_VALUE`: Target slider, target value (e.g. `80`).
   - `SET_CONTENTEDITABLE_TEXT`: Target editor, text content, replace vs append toggle.
   - `INTERACT_TABLE_CELL`: Table target, row identifier (e.g. `data-row-key='user-1'`), column index/name, and action type (`CLICK`, `DOUBLE_CLICK`).

- [ ] **Phase 9 Verified**: Complex component interactions (sliders, rich text editors, data tables, comboboxes) are exposed and verified.

---

### Phase 10: Advanced Browser Capabilities & Execution Telemetry

#### What was built:
- Browser Console Logs and JavaScript errors captured into execution telemetry (`console-logs.json`).
- Playwright full-motion video recording (`video.webm`) at 1280x720 HD.
- In-browser HTML5 video player in the **Execution Results Modal** with:
  - Play / Pause controls
  - Timeline seek and scrub bar
  - Playback speed adjustment (1x, 1.5x, 2x)
  - Direct WebM video file download
- Playwright Trace archive capture (`trace.zip`) with direct download and trace viewer linkage.

#### How to verify on the UI:
1. Navigate to **Executions** tab in your workspace (`http://localhost:3000/workspace/{id}?tab=executions`).
2. On any completed Chromium execution (e.g. the latest run), click **View Report**:
3. Verify the **Execution Results Modal**:
   - **Video Recording Player**:
     - Confirm the video player is displayed with the **1280×720 HD** badge.
     - Click the Play button ($\blacktriangleright$); verify the video streams and plays the recorded browser session showing the slider moving, rich text typing, and button clicks.
     - Drag the timeline seek bar forward and backward; verify the video seeks smoothly to that timestamp.
     - Click **Download Video** to download the raw `.webm` file.
   - **Console Logs Drawer**:
     - Click the **Console Logs** button.
     - Confirm the drawer opens displaying browser console logs, info messages, and JS errors collected during execution.
   - **Playwright Trace**:
     - Confirm the **Trace (.zip)** download button is present.

- [ ] **Phase 10 Verified**: Execution modal streams 1280x720 HD video, supports scrubbing/playback speed, and displays console telemetry logs.

---

### Phase 11: End-to-End Multi-Browser Cross-Engine Regression & Extension

#### What was built:
- OpenAutomate Chrome Manifest V3 Extension (`mddjccoeflpendpjhmgeoaidcinldgoj`).
- Extension Pairing status dialog and badge in WebApp navbar (`Extension Paired to Workspace`).
- Live **Object Spy HUD** on target web pages for point-and-click locator generation, element staging, and direct persistence to the Object Repository.
- Live **Web Recorder** capturing user interactions (clicks, text input, slider drags) with action coalescing, importing into the project as executable test cases.
- Tri-Engine Execution Grid verifying 100% parity across **Chromium 130**, **Firefox 131**, and **WebKit 18** on containerized workers.

#### How to verify on the UI:

#### Part A: Extension Pairing
1. In the WebApp workspace header navbar, observe the green **Extension Paired** badge.
2. Click on the badge:
   - Confirm the **Browser Extension Pairing** modal opens.
   - Verify it shows:
     - `Extension Paired & Active`
     - Current Origin: `http://localhost:3000`
     - Active Project: current project ID/name.

#### Part B: Object Spy HUD
1. Click on the **Web Spy** (or **Object Spy**) tab in your workspace.
2. Select **Browser Extension Mode**.
3. In the Target URL field, enter: `http://localhost:8000/phase9-all-actions-fixture.html`.
4. Click **Start Spy**:
   - The fixture page opens in Chrome.
   - Move your mouse over `#unified-range-input`, `#unified-ce-editor`, and buttons.
   - Notice the interactive HUD overlay highlights each element with a bounding box.
   - Click on an element: the HUD freezes inspection and generates candidate locators (CSS, XPath, Text, ARIA).
   - Click **Stage Object** and **Save to Project**.
   - Return to the WebApp **Object Repository** tab; confirm your spied objects appear in the table.

#### Part C: Web Recorder
1. Click on the **Web Recorder** tab in your workspace.
2. Enter Target URL: `http://localhost:8000/phase9-all-actions-fixture.html` and click **Start Recording**.
3. In the opened fixture tab:
   - Drag the range slider from 50 to 80.
   - Type `"Manual UI Verification Test"` into the rich text editor.
   - Click the table action button for Alice Johnson.
4. Return to the Web Recorder tab and click **Stop Recording**:
   - Verify that the steps were recorded cleanly without duplicate keystroke noise (`OPEN_URL`, `SET_RANGE_VALUE`, `SET_TEXT`, `CLICK`).
5. Type a test case name (e.g. `My_Manual_Recorded_Test`) and click **Import Test Case**.
6. Navigate to **Test Cases** tab; confirm your new test case is listed.

#### Part D: Tri-Engine Multi-Browser Execution
1. Navigate to **Test Cases** $\to$ Select any test case (e.g. `Docker_Browser_Capability_E2E`).
2. Click **Run Test** (or launch Execution Modal):
   - Notice the browser selector dropdown offering:
     - **Chromium**
     - **Firefox**
     - **WebKit**
   - Toggle **Record Video** and select **Trace Mode: ALL**.
3. Run the test on **Chromium** $\to$ Verify it finishes with status **`PASSED`**.
4. Run the test on **Firefox** $\to$ Verify it finishes with status **`PASSED`**.
5. Run the test on **WebKit** $\to$ Verify it finishes with status **`PASSED`**.
6. In **Executions** tab, verify that all three browser engines are displayed with their respective browser badges and report **`PASSED`**.

- [ ] **Phase 11 Verified**: Extension pairing, Object Spy, Web Recorder, and Tri-Engine execution grid (Chromium, Firefox, WebKit) operate end-to-end with 100% parity.

---

## 4. Verification Summary Sign-Off Sheet

| Phase | Capability Domain | Verification Target | Status |
| :---: | :--- | :--- | :---: |
| **Phase 1** | Form Controls & HTML5 | `TestCaseEditor` inputs, selects, checks, radios, slider, color, date | [ ] PASS |
| **Phase 2** | Direct File Upload & Resources | Project Resources manager & `UPLOAD_FILE` resource dropdown | [ ] PASS |
| **Phase 3** | Mouse & Keyboard | Hover, double/right click, drag & drop, scroll, shortcuts | [ ] PASS |
| **Phase 4** | Dialogs, Tabs & Popups | `HANDLE_DIALOG`, `SWITCH_TAB`, `CLOSE_TAB`, file chooser | [ ] PASS |
| **Phase 5** | Frame Hierarchy | Nested iframes, `frameAncestry` in Object Repository | [ ] PASS |
| **Phase 6** | Synchronization | 13 `WAIT_FOR_*` actions, readiness states, step timeouts | [ ] PASS |
| **Phase 7** | Assertions & Reports | 17 `VERIFY_*` actions, structured Expected vs Actual comparison | [ ] PASS |
| **Phase 8** | Data-Driven Execution | Tabular grid editor, cell save, variable auto-match, iterations | [ ] PASS |
| **Phase 9** | Advanced Elements | Contenteditable rich text, sliders, tables, comboboxes, calendars | [ ] PASS |
| **Phase 10** | Video & Telemetry | 1280x720 HD video player, scrubbing, console logs drawer | [ ] PASS |
| **Phase 11** | Extension, Spy, Recorder & Grid | Live MV3 extension, Spy HUD, Recorder import, 3-browser grid | [ ] PASS |

---

*Guide compiled for OpenAutomate Browser Capability Increment verification on Docker.*
