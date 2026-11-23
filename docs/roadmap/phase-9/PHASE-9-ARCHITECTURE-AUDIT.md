# OpenAutomate — Phase 9 Stage A: Architecture & Capability Audit
## Advanced Element Support & Interaction Infrastructure

**Document Version:** 1.0.0  
**Phase:** 9 (Stage A: Architecture Audit & Capability Specification)  
**Status:** COMPLETE (Stage A Design Baseline)  
**Authors:** OpenAutomate Architecture & Core Engine Team  
**Date:** November 2026  

---

## 1. Executive Summary & Audit Baseline

### 1.1 Objective & Context
OpenAutomate has achieved 100% completion across Phases 1 through 8, establishing a production-grade test automation platform featuring:
- Centralized execution in `execution-core` with strict parity between direct Control Plane execution and distributed Worker execution.
- Robust browser lifecycle management powered by Playwright Java.
- Atomic PostgreSQL `SKIP LOCKED` job dispatch, RabbitMQ transactional outbox eventing, and isolated Redis state.
- Frame and iframe context switching (Phase 5).
- Canonical waits and polling synchronization (Phase 6).
- 17 canonical assertion and verification actions (Phase 7).
- Full Data Provider integration with multi-iteration execution, snapshot immutability, and dynamic sensitivity masking (Phase 8).

Phase 9 addresses the core challenge of modern web application testing: **Advanced Element Support**. Contemporary enterprise applications (built with React, Angular, Vue, Web Components, and Lit) rarely rely on primitive HTML5 form controls. Instead, they feature rich text editors, ARIA-driven comboboxes, virtualized data tables, calendar popovers, hierarchical trees, multi-select tag inputs, and shadow DOM encapsulation.

This audit establishes the baseline repository state, examines existing source implementations across all five monorepo modules, analyzes capability gaps across 16 critical element categories, and specifies the architectural transformations required for Phase 9 Stage B.

### 1.2 Monorepo Baseline Verification
The audit was conducted on the canonical repository state:
- **Git Branch:** `java21migration`
- **Git HEAD Commit:** `ad5cec703ebc87b7ad692dd6dda7610060d072b6`
- **Database Schema:** PostgreSQL 18.3 (`openautomate_p03_test`), Flyway migrations V1 through V15 fully validated and active.
- **Monorepo Test Suite Baseline:** **1,909 / 1,909 tests passing (100% green)** across all 5 modules:
  - `execution-core`: 254 tests run, 0 failures, 0 errors, 0 skipped.
  - `worker`: 74 tests run, 0 failures, 0 errors, 0 skipped (including `WorkerCancellationThreadSafetyTest`).
  - `backend`: 1,004 tests run, 0 failures, 0 errors, 0 skipped.
  - `frontend`: 410 unit tests run (50 test suites), 0 failures, 0 errors; Vite production build passes with 0 warnings/errors.
  - `extension`: 167 unit tests run (10 test suites), 0 failures, 0 errors.

---

## 2. Source-Level Implementation Inventory

A rigorous audit of the current source code was conducted across all subsystems:

### 2.1 `execution-core` Module
`execution-core` is the single source of truth for browser automation logic in OpenAutomate.

1. **`ActionType.java`**:
   - Contains 58 enum values spanning Navigation (`OPEN_URL`), Object Interactions (`CLICK`, `DOUBLE_CLICK`, `RIGHT_CLICK`, `HOVER`, `DRAG_TO`, `SCROLL_PAGE`, `SET_TEXT`, `CLEAR_TEXT`, `SELECT_OPTION`, `SELECT_CUSTOM_OPTION`, `PRESS_KEY`), Checkboxes (`CHECK`, `UNCHECK`, `SET_CHECKED`), Radio (`SELECT_RADIO`), Form Controls (`SET_RANGE_VALUE`, `SET_COLOR`, `SET_DATE_TIME`), File Upload (`UPLOAD_FILE`, `SELECT_FILE_CHOOSER`), Browser Lifecycle (`HANDLE_DIALOG`, `SWITCH_TAB`, `CLOSE_TAB`, `SWITCH_TO_MAIN_TAB`, `DOWNLOAD_FILE`, `SWITCH_FRAME`, `SWITCH_TO_PARENT_FRAME`), Synchronization (`WAIT_FOR_*`), and Assertions (`VERIFY_*`).
   - Implements `requiresObject()` and `isAssertion()` helper methods.
   - **Gap:** Completely lacks dedicated ActionTypes for Rich Text / Contenteditable, Calendar Date Selection, Sliders (beyond native `<input type="range">`), Tree Nodes, Table Cells, and Virtualized Container Scrolling.

2. **`StepExecutor.java`**:
   - Dispatches each `ActionType` via a switch statement and tracks lifecycle via `StepExecutionPhase`.
   - Manages locator resolution using `ScopedLocator.java`.
   - Contains existing extended action implementations:
     - `executeSelectCustomOption(...)`: Implements a multi-step workflow (click trigger, optional fill search query, click option by text or objectId). However, it relies on brittle hardcoded CSS classes (`.ant-select-open`, `.Mui-expanded`, `.ant-select-item-option`, `.MuiAutocomplete-option`), lacks multi-select token support, does not handle virtualized option lists, and lacks keyboard navigation fallbacks.
     - `executeSetRangeValue(...)`: Evaluates a JavaScript snippet on the element to set `el.value`, verify `min`/`max`/`step`, and dispatch `input`/`change` events. Fails completely if the slider is implemented via custom `div` elements with `role="slider"`.
     - `executeSetColor(...)`: Requires target element to be `<input type="color">`. Fails on custom palette/picker popups.
     - `executeSetDateTime(...)`: Strictly validates ISO-8601 strings and sets `el.value` on `<input type="date">`, `<input type="time">`, or `<input type="datetime-local">`. Modern UI libraries (MUI X DatePicker, Ant Design DatePicker, Flatpickr, React-DatePicker) render custom input fields with read-only displays and overlay calendar grids; setting `el.value` directly either throws or does not trigger the library's internal state updates.

3. **`ScopedLocator.java`**:
   - Resolves element locators across 8 strategies (`TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `TEXT`, `ALT_TEXT`, `CSS`, `XPATH`).
   - Supports frame scoping via `FrameLocator`.
   - Uses Playwright's native locator resolution which pierces open Shadow DOM by default for CSS and text selectors (`>>` operator).
   - **Gap:** Does not expose explicit Shadow DOM boundary traversal, host identification, or slot distribution introspection.

### 2.2 `backend` Module
1. **`TestCaseValidationService.java`**:
   - Validates step parameters for all 58 action types at API boundaries before persistence or execution.
   - Enforces parameter presence, type consistency, and Object Repository reference integrity.
   - **Gap:** Validation rules only exist for the initial 58 actions; no validation schemas exist for advanced element interaction parameters.

2. **`WebRecorderSessionService.java` & Recorder Controllers**:
   - Manages live recording sessions, pairing tokens, and step persistence.
   - Relies on actions streamed from the Chrome extension.

### 2.3 `worker` Module
1. **`RemoteExecutionRunner.java`**:
   - Consumes `ExecutionAssignmentPackage`, initializes Playwright `BrowserContext` and `Page`, and directly invokes `StepExecutor.java`.
   - **Architectural Parity:** Because `RemoteExecutionRunner` delegates 100% of browser action execution to `StepExecutor`, any capability added to `execution-core` immediately achieves parity between Control Plane direct execution and distributed Worker execution without duplicate code paths.

### 2.4 `frontend` Module
1. **`TestCaseEditor.tsx`**:
   - Provides step authoring UI grouped into: Navigation, Interaction, Form Controls, Browser Lifecycle, Synchronization & Waits, and Assertions.
   - Renders dynamic parameter input fields based on `actionType`.
   - **Gap:** Missing action categories, field configurations, and visual helpers for Rich Text, Comboboxes/Token-Inputs, Calendar Pickers, Sliders, Tables, and Trees.

### 2.5 `extension` Module
1. **`locator-engine.ts`**:
   - Implements 8 canonical locator strategies, computes uniqueness scores, normalizes whitespace, and extracts element metadata.
2. **`spy-agent.ts`**:
   - Implements live element inspection HUD, highlights hover targets, captures element tag, role, and attributes, and suggests object names.
   - **Gap:** Does not classify high-level composite controls (e.g., recognizing that an element is an option within a specific combobox trigger, or detecting that an element resides within a Shadow Root).
3. **`recorder-agent.ts`**:
   - Intercepts clicks, changes, and keydowns.
   - Coalesces sequential text inputs and scrubs sensitive fields.
   - **Gap:** Records raw low-level clicks on custom dropdown items or calendar days rather than high-level semantic actions like `SELECT_COMBOBOX_OPTION` or `SELECT_CALENDAR_DATE`.

---

## 3. Comprehensive Phase 9 Capability Matrix

Each capability across the 16 target categories is classified under one of five canonical statuses:
- **COMPLETE**: Fully supported, architecturally sound, and verified in existing code.
- **PARTIALLY IMPLEMENTED**: Basic or limited implementation exists, but lacks advanced modern capabilities.
- **IMPLEMENTED BUT ARCHITECTURALLY INCOMPLETE**: Implemented via brittle ad-hoc logic or UI-library-specific hacks without an extensible strategy pattern.
- **MISSING**: Completely absent from OpenAutomate.
- **REQUIRES REDESIGN**: Existing implementation fundamentally conflicts with canonical architecture or fails under standard enterprise conditions.

| # | Interaction Category | Current Status | Current Source Location | Critical Gaps & Shortcomings |
|---|----------------------|----------------|-------------------------|------------------------------|
| 1 | **Rich Text & Contenteditable Editors** | **MISSING** | None (`SET_TEXT` assumes HTML input/textarea) | Cannot type or replace text in `contenteditable` divs, TinyMCE, Quill, CKEditor, ProseMirror, TipTap, Slate; no formatting actions (bold, italic, lists, links); no selection-all or cursor manipulation; no iframe editor isolation. |
| 2 | **Contenteditable Elements** | **MISSING** | None | `SET_TEXT` uses Playwright `fill()`, which throws `Element is not an <input>, <textarea> or [contenteditable]` or clears formatting nodes in complex editors. |
| 3 | **Custom Comboboxes & Listboxes** | **IMPLEMENTED BUT ARCHITECTURALLY INCOMPLETE** | `StepExecutor.java` (`SELECT_CUSTOM_OPTION`) | Relies on hardcoded CSS classes (`.ant-select-*`, `.MuiAutocomplete-*`). Fails on custom ARIA `role="combobox"` / `role="listbox"`, virtualized option containers, and portal menus outside the trigger subtree. |
| 4 | **Searchable Dropdowns & Async Autocomplete** | **PARTIALLY IMPLEMENTED** | `StepExecutor.java` (`SELECT_CUSTOM_OPTION.searchQuery`) | Basic search typing exists, but lacks debounced wait for network suggestions, async loading spinner synchronization, and keyboard-driven selection (ArrowDown + Enter). |
| 5 | **Multi-Select & Tag / Token Inputs** | **MISSING** | None | Cannot select multiple values in a single step; cannot add or remove token tags; cannot clear all tags; cannot verify selected token collection. |
| 6 | **Date Pickers & Calendar Widgets** | **IMPLEMENTED BUT ARCHITECTURALLY INCOMPLETE** | `StepExecutor.java` (`SET_DATE_TIME`) | Only supports native `<input type="date">` via direct value injection. Completely fails on popup calendar widgets (MUI, AntD, Flatpickr, React-DatePicker), month/year navigation, date ranges, and disabled date validation. |
| 7 | **Time Pickers** | **PARTIALLY IMPLEMENTED** | `StepExecutor.java` (`SET_DATE_TIME`) | Supports native `<input type="time">`, but lacks support for custom clock face pickers, scrollable column time pickers (HH/mm/ss/AM-PM), and 12/24-hour conversions. |
| 8 | **Sliders & Range Controls** | **IMPLEMENTED BUT ARCHITECTURALLY INCOMPLETE** | `StepExecutor.java` (`SET_RANGE_VALUE`) | Evaluates JS solely against `<input type="range">`. Completely fails on custom ARIA sliders (`role="slider"`), vertical sliders, fractional drag calculations, and dual-handle range sliders (min/max handles). |
| 9 | **Color Pickers** | **PARTIALLY IMPLEMENTED** | `StepExecutor.java` (`SET_COLOR`) | Works for native `<input type="color">`, but fails on custom canvas/palette pickers, opacity/alpha sliders, and RGB/HSL input modes. |
| 10 | **Tables & Interactive Grids** | **MISSING** | None (only basic element clicking) | Cannot target cells by row/column index or column header name (`row[2].col["Status"]`); no row selection; no inline cell editing; no pagination/sorting synchronization; no virtualized grid row scrolling. |
| 11 | **Tree Views & Hierarchical Selectors** | **MISSING** | None | Cannot expand/collapse hierarchical tree nodes (`role="treeitem"`); cannot navigate path-based trees (`"Finance > 2026 > Q3"`); no synchronization for lazy-loaded tree child nodes. |
| 12 | **Virtualized Lists & DOM Recycling** | **MISSING** | None | Elements outside the active virtual viewport are detached from the DOM. OpenAutomate cannot scroll virtual containers into view incrementally to materialize target items. |
| 13 | **Shadow DOM Components** | **PARTIALLY IMPLEMENTED** | `ScopedLocator.java` (Playwright native `>>`) | Playwright automatically pierces open Shadow DOM for CSS and text locators. However, Object Spy cannot inspect shadow root boundaries, cannot identify custom shadow hosts, and cannot provide visual feedback for encapsulated elements. |
| 14 | **Complex Form Controls (Radio/Checkbox Groups)** | **COMPLETE** | `StepExecutor.java` (`CHECK`, `UNCHECK`, `SET_CHECKED`, `SELECT_RADIO`) | Robust support implemented in Phase 1 & 7. Idempotent check state, ARIA `role="checkbox"`/`role="radio"` evaluation, and verification actions are fully functional. |
| 15 | **File Upload & Download Interception** | **COMPLETE** | `StepExecutor.java` (`UPLOAD_FILE`, `SELECT_FILE_CHOOSER`, `DOWNLOAD_FILE`) | Robust support implemented in Phase 1 & 4. Intercepts native inputs, custom button file choosers, and browser download events cleanly. |
| 16 | **Dynamic & Asynchronously Rendered Elements** | **PARTIALLY IMPLEMENTED** | `StepExecutor.java` (Phase 6 `WAIT_FOR_*`) | Phase 6 wait actions provide explicit synchronization. However, advanced actions lack embedded auto-wait state machines (e.g., waiting for calendar popover animations or combobox option filtering). |

---

## 4. Root Cause Analysis of Existing Deficiencies

### 4.1 Absence of an Element Classification Engine
Currently, OpenAutomate treats elements uniformly as generic Playwright `Locator` targets. When a test step executes, the system resolves the locator and immediately attempts an operation (e.g., `locator.fill()` or `locator.click()`). 

If the target element is:
- A `contenteditable` `<div>` (e.g. Quill or Slate), `fill()` throws an error because the element is not an `<input>` or `<textarea>`.
- An ARIA slider (`<div role="slider" aria-valuenow="50">`), `SET_RANGE_VALUE` throws because `el.tagName !== 'input'`.
- A custom calendar input, setting `el.value` fails to trigger the framework's synthetic state store (React/Redux/Vue), leaving the submitted form empty.

**Architectural Root Cause:** OpenAutomate lacks an **Element Classification and Strategy Resolution** pipeline that inspects target element capabilities (tag name, ARIA role, `isContentEditable`, shadow root presence, parent container semantics) before dispatching the interaction strategy.

### 4.2 Fragility of Library-Specific Heuristics in `SELECT_CUSTOM_OPTION`
In `StepExecutor.java`, `SELECT_CUSTOM_OPTION` relies on hardcoded CSS classes:
```java
// Brittle hardcoded CSS class detection in existing StepExecutor.java:
Locator searchInput = page.locator("input:focus, [role='combobox']:focus, .ant-select-selection-search-input:visible, .MuiAutocomplete-input:visible");
Locator roleOption = scope.locator("[role='option'], li, .ant-select-item-option, .MuiAutocomplete-option, .custom-opt");
```
**Why this is architecturally unacceptable:**
1. **Coupling to Specific Vendors:** Code is tightly coupled to specific versions of Ant Design and Material-UI. It fails completely on Tailwind UI, Shadcn, PrimeNG, Angular Material, Bootstrap, Mantine, or custom enterprise design systems.
2. **Missing W3C ARIA Standards Compliance:** The W3C WAI-ARIA Combobox design pattern specifies standard attributes (`role="combobox"`, `aria-expanded`, `aria-controls`, `role="listbox"`, `role="option"`, `aria-selected`). By relying on class names instead of ARIA semantics, OpenAutomate fails to automate accessible enterprise components reliably.
3. **Single Selection Only:** The current contract cannot select multiple items in a multi-select combobox or tag/token input.

### 4.3 Brittle Date/Time Value Setting vs Calendar UI Traversal
`SET_DATE_TIME` currently attempts:
```java
el.value = val;
el.dispatchEvent(new Event('input', { bubbles: true }));
el.dispatchEvent(new Event('change', { bubbles: true }));
```
While this works for simple HTML5 `<input type="date">`, real-world enterprise applications frequently:
1. Make the `<input>` element `readonly` to force users to interact with a popup calendar widget.
2. Render calendar days inside a portal overlay (`document.body > div.datepicker-portal`).
3. Require month/year pagination and disabled-date validation.
4. Format dates according to locale-dependent patterns (e.g., `DD/MM/YYYY`, `MM/DD/YYYY`, `YYYY-MM-DD`).

### 4.4 Disconnect Between Execution Core and Extension Recorder/Spy
Currently:
- The Chrome extension's Object Spy identifies basic HTML elements and extracts locators, but cannot identify composite widgets (e.g. recognizing that a `div` is a calendar date cell or that an `input` belongs to an ARIA combobox).
- The Web Recorder records raw clicks on calendar cells or dropdown items rather than generating a consolidated, atomic, declarative step (`SELECT_CALENDAR_DATE` or `SELECT_COMBOBOX_OPTION`). When replayed, these low-level clicks fail because the dropdown animation timing or calendar month differs from the recording session.

---

## 5. Architectural Requirements for Phase 9

To achieve commercial-grade capabilities comparable to Katalon Studio, mabl, and TestComplete, OpenAutomate requires:

1. **Strict Centralization in `execution-core`**:
   All browser interaction strategies must reside entirely in `execution-core`. Neither `backend`, `worker`, `frontend`, nor `extension` may implement independent execution logic.
2. **Reusable Strategy Pattern (Decoupled from Frameworks)**:
   Interactions must prioritize W3C ARIA standards and DOM capability detection first, standard HTML semantics second, and robust behavioral fallback sequences third. No vendor-specific class names.
3. **First-Class Canonical Action Contracts**:
   Define declarative, parameter-validated ActionTypes for:
   - Rich Text & Contenteditable (`SET_CONTENTEDITABLE_TEXT`, `FORMAT_RICH_TEXT`).
   - Advanced Comboboxes & Multi-Select (`SELECT_COMBOBOX_OPTION`).
   - Calendar & Date Pickers (`SELECT_CALENDAR_DATE`).
   - Universal Sliders (`SET_SLIDER_VALUE`).
   - Tables & Data Grids (`INTERACT_TABLE_CELL`).
   - Hierarchical Trees (`EXPAND_TREE_NODE`, `SELECT_TREE_NODE`).
   - Virtualized Container Scrolling (`SCROLL_TO_VIRTUAL_ITEM`).
4. **Composite Object Spy & Semantic Recorder**:
   Upgrade the extension to detect ARIA roles, shadow DOM hosts, and composite component hierarchies, producing clean canonical actions during recording.
5. **Observability, Parity, and Security**:
   Maintain 100% parity across direct and worker execution, integrate with Phase 8 Data Provider interpolation and sensitivity masking, enforce timeouts and cancellation fencings, and prevent arbitrary unsafe JavaScript execution.

---

## 6. Audit Sign-Off & Transition to Document Package

This audit confirms that OpenAutomate's foundational architecture (Phases 1–8) is robust, modular, and ready to host advanced element automation. The deficiencies identified above are not structural platform flaws; they represent missing higher-level interaction abstractions that will be canonically defined in the remaining Phase 9 Stage A specifications.
