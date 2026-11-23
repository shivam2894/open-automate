# OpenAutomate — Phase 9 Stage A: Canonical Element Interaction Architecture
## Universal Component Classification, Strategy Resolution & Execution Engine

**Document Version:** 1.0.0  
**Phase:** 9 (Stage A: Architecture Audit & Capability Specification)  
**Status:** COMPLETE (Stage A Design Baseline)  
**Authors:** OpenAutomate Architecture & Core Engine Team  
**Date:** November 2026  

---

## 1. Architectural Philosophy & Core Tenets

Enterprise web applications are built using a wide variety of UI component frameworks (React, Angular, Vue, Web Components, Svelte) and component libraries (Ant Design, Material-UI, Tailwind UI / Shadcn, PrimeNG, Angular Material, Mantine, Bootstrap, Quill, TinyMCE, TipTap, Ag-Grid, Flatpickr, etc.).

A naive automation system attempts to write separate, hardcoded automation logic for every library (e.g. `MuiSelectHandler`, `AntdDatePickerHandler`), leading to an unmaintainable codebase of brittle class-name queries that break with every library update.

OpenAutomate adheres to **four non-negotiable architectural tenets**:

1. **W3C WAI-ARIA Standards First**: Modern UI frameworks implement the W3C WAI-ARIA Authoring Practices Guide (APG). By targeting standard ARIA roles (`combobox`, `listbox`, `option`, `slider`, `tree`, `grid`, `row`, `gridcell`) and states (`aria-expanded`, `aria-selected`, `aria-valuenow`, `aria-controls`), OpenAutomate automates 95%+ of accessible enterprise components universally.
2. **Layered Strategy Resolution**: If an element does not strictly follow ARIA standards, execution falls back through a deterministic hierarchy of strategies: ARIA Standard → Native HTML5 → Semantic DOM Heuristics → Behavioral Synthetic Interaction.
3. **Strict Centralization in `execution-core`**: The entire interaction, classification, and strategy resolution engine resides in `execution-core`. Direct Control Plane execution and distributed Worker execution share the identical binary implementation, guaranteeing 100% behavioral parity.
4. **Idempotence, Parity & Verification**: Every advanced element interaction verifies its post-state, enforces strict timeout fencings, participates in cancellation watchdogs, and produces structured diagnostic results.

---

## 2. The Canonical Interaction Pipeline

Every Phase 9 test step flows through a 7-stage deterministic execution pipeline:

```mermaid
flowchart TD
    A["1. Action Request\n(TestStep + Parameters)"] --> B["2. Validation & Interpolation\n(Schema & Data Provider)"]
    B --> C["3. Element Classification\n(Inspect Tag, Role & Capabilities)"]
    C --> D["4. Strategy Resolution\n(Select Best Matching Strategy)"]
    D --> E["5. Interaction Execution\n(Synchronized Driver Operations)"]
    E --> F["6. State Verification\n(Read-back Value / State Validation)"]
    F --> G["7. Execution Result\n(Success / Bounded Diagnostic Failure)"]
```

### Stage 1: Action Request
The test step arrives containing:
- `actionType` (e.g. `SELECT_COMBOBOX_OPTION`, `SET_CONTENTEDITABLE_TEXT`, `SET_SLIDER_VALUE`, `SELECT_CALENDAR_DATE`, `INTERACT_TABLE_CELL`, `EXPAND_TREE_NODE`).
- Target `objectId` (or composite references such as `triggerObjectId`, `containerObjectId`).
- Input `parameters` (e.g. target text, option values, dates, indices, coordinates, modes).
- Execution metadata (timeout, stepIndex, executionId, iterationContext).

### Stage 2: Validation & Interpolation
- **Static Schema Validation**: `TestCaseValidationService` validates parameter constraints before run-time.
- **Data Provider Interpolation**: `VariableInterpolator` resolves `${variable}` tokens from Phase 8 dataset snapshots or active iteration contexts.
- **Sensitivity Masking**: Parameters marked sensitive (`password`, `token`, `secret`) are masked from logs and persisted diagnostics.

### Stage 3: Element Classification
Before executing any action, the engine inspects the live DOM element to determine its physical capabilities:
- Tag name (`input`, `textarea`, `div`, `span`, `select`, `button`).
- Contenteditable flag (`element.isContentEditable`).
- Explicit and implicit ARIA roles (`role="combobox"`, `role="listbox"`, `role="slider"`, `role="grid"`, `role="tree"`).
- Structural relationships: Child of `contenteditable` container, inside open Shadow Root, inside `iframe`, connected to an ARIA popup via `aria-controls` or `aria-owns`.

### Stage 4: Strategy Resolution
The engine matches the classified element capabilities against the registered interaction strategies for the given `ActionType`. The strategy resolution follows a deterministic priority order:
1. **ARIA Standard Strategy** (e.g., interact via ARIA combobox pattern).
2. **Native HTML5 Strategy** (e.g., standard input/select properties).
3. **Semantic DOM Strategy** (e.g., Selection / Range API, document.execCommand).
4. **Behavioral Coordinate / Keyboard Strategy** (e.g., bounding box clicks, arrow key dispatch).

### Stage 5: Interaction Execution
The selected strategy executes using Playwright Java APIs:
- Auto-scrolls into view using `scrollIntoViewIfNeeded()`.
- Awaits element actionability (visible, enabled, stable).
- Executes coordinated actions (keyboard typing, mouse click, drag offset, or synthetic event dispatch).
- Respects active step timeout and cancellation tokens.

### Stage 6: State Verification
The strategy performs an active read-back to verify that the element successfully transitioned to the desired state:
- For combobox: Option is selected, token tag is present, or `aria-selected="true"`.
- For contenteditable: Inner text or HTML reflects the inserted content.
- For slider: `aria-valuenow` or `input.value` matches the target within configured epsilon tolerance.
- For calendar: Target date is marked active/selected in the calendar DOM or reflected in the companion display input.

### Stage 7: Execution Result
- Returns `StepExecutionResult` with `status: PASSED` and captured metadata (read-back values, execution time).
- On failure, captures error classification (`ElementNotInteractableException`, `OptionNotFoundException`, `StateVerificationException`), redacts sensitive data, and records Playwright failure artifacts (screenshot, DOM snapshot).

---

## 3. Element Classification Engine Architecture

The element classification engine runs in `execution-core` and executes lightweight DOM inspection queries via Playwright's `locator.evaluate(...)`.

```java
package com.openautomate.service.execution.advanced;

/**
 * Metadata describing an inspected live DOM element's capabilities.
 */
public record ElementClassification(
    String tagName,
    String inputType,
    boolean isContentEditable,
    String explicitRole,
    String implicitRole,
    boolean isAriaExpanded,
    String ariaControls,
    String ariaHasPopup,
    boolean isShadowChild,
    boolean isInsideIframe,
    boolean isReadonly,
    boolean isDisabled
) {
    public boolean isCombobox() {
        return "combobox".equalsIgnoreCase(explicitRole) || "combobox".equalsIgnoreCase(implicitRole);
    }

    public boolean isSlider() {
        return "slider".equalsIgnoreCase(explicitRole) || ("input".equalsIgnoreCase(tagName) && "range".equalsIgnoreCase(inputType));
    }

    public boolean isRichTextEditor() {
        return isContentEditable || "textbox".equalsIgnoreCase(explicitRole) && isContentEditable;
    }

    public boolean isCalendarTrigger() {
        return "date".equalsIgnoreCase(inputType) || "datetime-local".equalsIgnoreCase(inputType)
            || ("haspopup".equalsIgnoreCase(ariaHasPopup) && (explicitRole == null || "combobox".equalsIgnoreCase(explicitRole)));
    }
}
```

The classifier extracts this record via a single atomic evaluation call, preventing multiple network/IPC round-trips over the Playwright driver.

---

## 4. Component Interaction Strategies

### 4.1 Rich Text & Contenteditable Strategy
Modern rich text editors (TinyMCE, Quill, CKEditor, ProseMirror, TipTap, Slate) do not use `<textarea>`. They use `contenteditable="true"` elements with custom virtual DOM trees.

The `ContenteditableStrategy` executes via three synchronized modalities:
1. **Focus & Selection Modality**:
   - Focuses the editor container: `locator.focus()`.
   - Uses the DOM `Selection` and `Range` APIs to position the cursor at the end, beginning, or select-all (`document.createRange()`, `window.getSelection()`).
2. **Keyboard Typing Modality**:
   - Dispatches keystrokes via Playwright's `Page.keyboard().type(text, options)` or `Page.keyboard().insertText(text)`.
   - Dispatches Enter for paragraphs (`Page.keyboard().press("Enter")`) or Shift+Enter for soft line breaks.
   - Dispatches formatting shortcuts (`Control+b` / `Meta+b` for bold, `Control+i` / `Meta+i` for italic).
3. **HTML Insertion Modality (Direct Replacement)**:
   - Evaluates a safe innerHTML / DOM parser insertion snippet, followed by synthetic `input` and `beforeinput` event dispatches so the editor framework's internal store (ProseMirror Transaction, Redux, Quill Delta) updates cleanly.
4. **Iframe-Encapsulated Editors (TinyMCE / CKEditor Classic)**:
   - If the editor resides inside an iframe, the strategy automatically resolves the frame context using OpenAutomate's Phase 5 `ScopedLocator` frame scoping, executing all actions within the editor's child frame document.

### 4.2 Advanced Combobox & Multi-Select Strategy
Replaces the brittle, library-specific logic of `SELECT_CUSTOM_OPTION` with a universal W3C ARIA Combobox state machine:

1. **Trigger Inspection & Opening**:
   - Checks `aria-expanded`. If `false` (or absent and menu is hidden), clicks the trigger element.
   - Awaits the option container becoming visible (`role="listbox"`, `role="menu"`, or referenced by `aria-controls` / `aria-owns`).
2. **Portal Overlay Resolution**:
   - Modern frameworks render option popups in a portal container directly under `document.body`.
   - The strategy searches for the active listbox via:
     1. Element with ID matching `trigger.getAttribute('aria-controls')` or `'aria-owns'`.
     2. Visible `[role="listbox"]` or `[role="menu"]` on the page.
     3. Configured `portalRoot` locator fallback.
3. **Filter & Search Execution**:
   - If `searchQuery` is provided:
     - Identifies the search input: active focused element, trigger `<input>`, or search input within the portal listbox.
     - Types the search query and awaits option list stabilization (debouncing filter delay).
4. **Option Selection**:
   - **Text Match**: Finds `[role="option"]` matching option text (exact or substring).
   - **Index Match**: Targets option by 0-based index.
   - **Keyboard Navigation Fallback**: Dispatches `ArrowDown` until the target option acquires focus / `aria-activedescendant`, followed by `Enter`.
5. **Multi-Select & Tag / Token Handling**:
   - In `MULTI` mode, sequentially selects multiple options without closing the dropdown.
   - In `CLEAR_ALL` mode, clicks the combobox clear button or removes all existing selected tag tokens (`[role="button"][aria-label*="remove"]`).
   - In `SELECT_ALL` mode, clicks the "Select All" control or executes bulk selection.

### 4.3 Calendar & Date Picker Strategy
Provides reliable automation of calendar pickers:

1. **Dual-Modal Execution**:
   - **Direct Input Fallback**: If the input is not `readonly`, attempts direct typing with automatic format conversion, followed by `blur`.
   - **Calendar Traversal Modality**: If input is `readonly` or explicit calendar interaction is requested:
     1. Clicks input/trigger to open the calendar popover.
     2. Awaits calendar container (`role="grid"`, `[role="dialog"]`, or `.calendar-container`).
     3. **Year/Month Navigation**: Reads the current calendar header (e.g. "November 2026"). If target date is in a different month/year, clicks the "Next Month" (`aria-label="Next month"`) or "Previous Month" button repeatedly until the target month is visible.
     4. **Day Selection**: Targets the grid cell corresponding to the target day: `[role="gridcell"]:not([aria-disabled="true"])` matching day number or formatted date.
     5. Clicks the target cell and awaits calendar popover closure or confirmation ("Apply" / "OK" button).
2. **Date Range Selection**:
   - Executes start-date selection followed by end-date selection in multi-date or range calendars.
3. **Locale & Format Normalization**:
   - Supports standard ISO dates (`YYYY-MM-DD`) and converts to application formats via parameter specifications.

### 4.4 Universal Slider & Range Strategy
Automates both native HTML5 sliders and custom ARIA sliders:

1. **Native `<input type="range">`**:
   - Sets `el.value`, verifies `min`, `max`, `step`, and dispatches `input` and `change` events.
2. **Custom ARIA Slider (`role="slider"`)**:
   - Reads `aria-valuemin`, `aria-valuemax`, and current `aria-valuenow`.
   - **Bounding Box Drag Modality**:
     - Computes the slider track bounding box: `{ x, y, width, height }`.
     - Calculates target pixel offset:
       - Horizontal: `targetX = track.x + (targetValue - min) / (max - min) * track.width`.
       - Vertical: `targetY = track.y + track.height - (targetValue - min) / (max - min) * track.height`.
     - Performs mouse drag: `page.mouse().move(startX, startY)` → `down()` → `move(targetX, targetY)` → `up()`.
   - **Keyboard Nudging Fallback**:
     - Focuses slider handle and dispatches `ArrowRight` / `ArrowUp` (to increment) or `ArrowLeft` / `ArrowDown` (to decrement) until `aria-valuenow` equals target value.
3. **Dual-Handle Range Sliders**:
   - Accepts handle identifier (`START` / `END`, `MIN` / `MAX`) to target the appropriate slider thumb.

### 4.5 Tables & Interactive Grids Strategy
Automates data grids (Ag-Grid, DataTables, TanStack Table, Material Table):

1. **Cell Addressing & Target Resolution**:
   - **Coordinate Addressing**: Targets cell by row index and column index: `row[rowIndex].col[colIndex]`.
   - **Header-Based Addressing**: Targets cell by row index and column header name: `row[rowIndex].col["Email"]`.
   - **Predicate Row Matching**: Finds the row where column `"User"` contains `"Alice"`, then targets the cell in column `"Status"` of that row.
2. **Grid Interaction Modes**:
   - `CLICK`: Clicks the resolved cell (e.g. for row selection).
   - `DOUBLE_CLICK`: Double-clicks cell (e.g. to trigger inline editor).
   - `SET_CELL_VALUE`: Enters text into the active inline editor and presses `Enter` or `Tab`.
   - `SELECT_ROW_CHECKBOX`: Clicks the row selection checkbox in the target row.
3. **Pagination & Sorting Synchronization**:
   - Coordinates with table headers to trigger sort clicks and awaits table content reload.

### 4.6 Tree View & Hierarchical Selector Strategy
Automates hierarchical trees (`role="tree"`, `role="treeitem"`):

1. **Path-Based Navigation**:
   - Accepts a hierarchical breadcrumb path: `["Documents", "Reports", "2026", "Q3_Summary.pdf"]`.
2. **Recursive Node Traversal & Expansion**:
   - For each ancestor node in the path:
     - Locates tree item by text or `aria-label`.
     - Checks `aria-expanded`. If `false`, clicks the expander toggle (`[aria-expanded="false"]` or `.tree-toggle`).
     - Awaits lazy-loaded children: Waits until child nodes are attached in the DOM (Phase 6 synchronization).
3. **Terminal Node Interaction**:
   - Clicks or double-clicks the target leaf node.
   - Verifies `aria-selected="true"` or active selection highlighting.

### 4.7 Virtualized List & Container Scrolling Strategy
Automates infinite scroll feeds and virtualized lists (react-window, react-virtualized, ag-grid virtual scroll):

1. **Incremental Container Scrolling**:
   - Identifies the scrollable container (`overflow-y: auto / scroll`).
   - If target element is not in DOM:
     - Calculates container client height.
     - Incrementally scrolls container down by `viewportHeight * 0.8` using `container.evaluate(el => el.scrollTop += delta)`.
     - Pauses for DOM recycling / rendering window (e.g. 100ms).
     - Checks if target element has been materialized in the DOM.
     - Repeats up to `maxScrollIterations` (default 20).
2. **Target Materialization & Action**:
   - Once target element appears in DOM, calls `locator.scrollIntoViewIfNeeded()`.
   - Executes requested action (click, select, verify).

---

## 5. Shadow DOM Integration & Piercing

Playwright provides native CSS selector piercing through open Shadow Roots by default:
- Standard CSS locator `my-component button.submit` pierces shadow roots automatically.
- Text locators `hasText: 'Submit'` pierce shadow roots automatically.

However, OpenAutomate's architecture formalizes **two critical enhancements**:
1. **Explicit Shadow Host Piercing Operator (`>>`)**:
   - When a test object requires explicit host disambiguation, `ScopedLocator` supports standard Playwright syntax:
     `#user-profile-card >> shadow=button.save`
2. **Closed Shadow DOM Handling**:
   - W3C standards strictly prohibit external JavaScript or automation drivers from inspecting closed shadow roots (`mode: 'closed'`).
   - OpenAutomate explicitly documents this boundary: closed shadow roots cannot be pierced without application-level instrumentation (such as attaching the shadow root in open mode during test builds). OpenAutomate produces a clear diagnostic error when encountering an impenetrable closed root rather than hanging or timing out.

---

## 6. Parity, Synchronization & Error Handling

### 6.1 Direct vs Distributed Parity Invariant
Because all 7 strategy handlers run inside `execution-core/src/main/java/com/openautomate/service/execution/advanced/`, both execution engines invoke the exact same code:
- **Control Plane Direct Execution**: `StepExecutor.java` dispatches to `AdvancedElementDispatcher`.
- **Distributed Worker Execution**: `RemoteExecutionRunner.java` invokes `StepExecutor.java`, which dispatches to `AdvancedElementDispatcher`.
No divergence, duplicate logic, or engine shims exist.

### 6.2 Error Classification Hierarchy
All advanced element failures are classified under OpenAutomate's canonical error hierarchy:
- `ElementNotInteractableException`: Element is covered, hidden, or disabled.
- `OptionNotFoundException`: Target option text or index does not exist in combobox listbox.
- `CalendarTraversalException`: Unable to navigate to target year/month within maximum click budget.
- `SliderOutOfBoundsException`: Target slider value violates `min`, `max`, or `step` constraints.
- `TableCellNotFoundException`: Row or column coordinate could not be resolved in the target table.
- `TreeNodeNotFoundException`: Hierarchical path node could not be found or expanded.
- `VirtualizedItemNotFoundException`: Element failed to materialize after exhausting scroll iterations.
- `StateVerificationException`: Interaction completed, but read-back verification failed.

---

## 7. Architecture Certification

The Canonical Element Interaction Architecture fulfills all Phase 9 requirements by providing a decoupled, standards-based, extensible framework that eliminates library-specific fragility and ensures reliable automation of modern enterprise web applications.
