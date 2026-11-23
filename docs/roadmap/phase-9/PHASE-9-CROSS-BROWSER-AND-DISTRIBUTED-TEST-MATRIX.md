# OpenAutomate — Phase 9 Stage A: Cross-Browser & Distributed Test Matrix
## Engine Parity, Browser Matrix, Fixture Architectures & Verification Strategy

**Document Version:** 1.0.0  
**Phase:** 9 (Stage A: Architecture Audit & Capability Specification)  
**Status:** COMPLETE (Stage A Design Baseline)  
**Authors:** OpenAutomate Architecture & Core Engine Team  
**Date:** November 2026  

---

## 1. Objective & Verification Philosophy

Phase 9 introduces sophisticated element automation logic that interacts deeply with the browser's DOM rendering engine, event dispatch pipelines, layout boxes, and accessibility trees. 

To ensure commercial-grade robustness, the verification architecture for Phase 9 must enforce:
1. **Tri-Engine Cross-Browser Compatibility**: Chromium (Blink), Firefox (Gecko), and WebKit (Safari) have subtle differences in how they handle `contenteditable`, mouse drags, shadow DOM event retargeting, and keyboard modifiers. All 9 Phase 9 actions must execute deterministically across all three engines.
2. **Strict Direct vs Distributed Execution Parity**: Control Plane direct execution (`StepExecutor.java`) and distributed Worker execution (`RemoteExecutionRunner.java`) must produce 100% identical outcomes, failure reasons, and diagnostics.
3. **Deterministic HTML Fixtures**: Verification must not rely on flaky public third-party websites. It must use self-contained, high-fidelity mock HTML fixtures representing standard enterprise design systems (MUI, Ant Design, Quill, Ag-Grid, Web Components).

---

## 2. Cross-Browser Engine Compatibility Matrix

| ActionType | Chromium (Blink) | Firefox (Gecko) | WebKit (Safari) | Known Engine Nuances & Mitigations |
|------------|------------------|-----------------|-----------------|-----------------------------------|
| `SET_CONTENTEDITABLE_TEXT` | Full Native | Full Native | Full Native | **WebKit Nuance:** WebKit does not consistently fire `beforeinput` on programmatic selection collapse. Mitigation: OpenAutomate evaluates an explicit DOM Range update followed by synthetic `beforeinput` and `input` events. |
| `FORMAT_RICH_TEXT` | Full Native | Full Native | Full Native | **Keyboard Shortcut Nuance:** Chromium/Firefox use `Control+B` on Linux/Windows and `Meta+B` on macOS. WebKit in headless mode strictly requires platform-correct modifier keys. `StepExecutor` detects OS platform via Playwright capabilities. |
| `SELECT_COMBOBOX_OPTION` | Full Native | Full Native | Full Native | **Portal Stacking Nuance:** In WebKit headless, portal menus rendered at `document.body` sometimes have sub-pixel offset rounding. OpenAutomate relies on Playwright's `locator.click({ force: false })` which waits for element stability and layout settling. |
| `SELECT_CALENDAR_DATE` | Full Native | Full Native | Full Native | **Native Input Overlay:** Firefox exposes internal date picker popup shadow roots differently from Chromium. Mitigated by OpenAutomate's dual-modality: prioritizes W3C ARIA calendar widgets and falls back to ISO input assignment. |
| `SET_SLIDER_VALUE` | Full Native | Full Native | Full Native | **Mouse Drag Precision:** WebKit mouse move events during drag can suffer from rounding jitter if track length is odd-numbered pixels. Mitigated by OpenAutomate's keyboard nudging fallback loop to reach exact target step value. |
| `INTERACT_TABLE_CELL` | Full Native | Full Native | Full Native | **Cell Border & Scrolling:** In virtualized tables, table cell bounding boxes may be partially obscured by fixed headers. OpenAutomate enforces `scrollIntoViewIfNeeded()` on the cell's parent row before clicking. |
| `EXPAND_TREE_NODE` | Full Native | Full Native | Full Native | Standard ARIA `aria-expanded` and toggle click behavior is identical across all three engines. |
| `SELECT_TREE_NODE` | Full Native | Full Native | Full Native | Standard ARIA `aria-selected` behavior is identical across all three engines. |
| `SCROLL_TO_VIRTUAL_ITEM` | Full Native | Full Native | Full Native | **Virtualizer Debounce:** Different virtualizer libraries debounce scroll events differently across browsers (16ms vs 60ms). OpenAutomate incorporates a 100ms stability sleep between incremental container scroll increments. |

---

## 3. Direct Control Plane vs Distributed Worker Parity

### 3.1 Parity Invariant
Because OpenAutomate mandates that all browser execution logic resides exclusively in `execution-core`, both runners call the exact same methods:

```mermaid
flowchart TD
    subgraph Control Plane Direct Execution
        A1["Backend API / Controller"] --> A2["ExecutionService.java"]
        A2 --> A3["Playwright BrowserContext / Page"]
        A3 --> A4["StepExecutor.java\n(execution-core)"]
    end

    subgraph Distributed Worker Execution
        B1["PostgreSQL SKIP LOCKED / RabbitMQ"] --> B2["Worker Poller / Listener"]
        B2 --> B3["RemoteExecutionRunner.java"]
        B3 --> B4["Playwright BrowserContext / Page"]
        B4 --> A4
    end

    A4 --> C["AdvancedElementDispatcher\n(execution-core)"]
    C --> D["7 Strategy Handlers"]
```

### 3.2 Parity Test Coverage Plan
In Stage B, `execution-core/src/test/java/com/openautomate/service/execution/ExecutionCoreParityTest.java` will be extended to test every Phase 9 action under:
1. Direct simulated execution within local process.
2. Worker execution via `RemoteExecutionRunnerTest` with isolated assignment packages.
3. Verification that both modes produce identical:
   - `StepExecutionStatus` (`PASSED` vs `FAILED`).
   - `durationMs` bounds.
   - `resolvedObjectId` and `resolvedObjectName`.
   - `StepFailureDetails` (same error class, sanitized diagnostic message, and stack trace format).

---

## 4. Self-Contained Test Fixtures

To ensure fast, deterministic, reproducible tests without external network dependencies, Stage B will implement dedicated HTML fixtures in `execution-core/src/test/resources/fixtures/advanced/`:

### 4.1 Fixture Inventory:
1. `rich-text-editor.html`:
   - Simulates a Quill-style and TinyMCE-style editor with a toolbar, `contenteditable="true"` container, formatting buttons, and an iframe-encapsulated editor.
2. `aria-combobox.html`:
   - Implements a W3C APG-compliant combobox with `role="combobox"`, `aria-expanded`, `aria-controls`, a portal-rendered `role="listbox"`, search filter input, and a multi-select token/tag container.
3. `calendar-widget.html`:
   - Implements a popup date picker with header navigation ("<", ">"), month/year title, disabled past dates, and a `role="grid"` table of days.
4. `slider-controls.html`:
   - Implements a standard `<input type="range">`, a horizontal ARIA slider (`role="slider"` with `aria-valuenow`), a vertical ARIA slider, and a dual-handle min/max slider.
5. `data-grid.html`:
   - Implements a complex data table with sortable column headers, pagination controls, row selection checkboxes, inline editable status cells, and a virtualized DOM container recycling rows.
6. `tree-view.html`:
   - Implements an accessible file explorer tree (`role="tree"`, `role="treeitem"`, `role="group"`) with expandable folders and lazy-loaded child nodes.
7. `shadow-dom-component.html`:
   - Implements a custom Web Component (`<user-profile-card>`) with open Shadow Root containing encapsulated buttons, inputs, and a slotted template.

---

## 5. Negative & Boundary Test Cases

A robust automation system must fail gracefully with actionable diagnostic information. Stage B tests will verify:

| Failure Scenario | Target Action | Expected Exception | Diagnostic Verification |
|------------------|---------------|--------------------|-------------------------|
| Target element is not contenteditable | `SET_CONTENTEDITABLE_TEXT` | `ElementNotInteractableException` | Error message clearly states element lacks `contenteditable="true"` and is not an editor root. |
| Option does not exist in combobox | `SELECT_COMBOBOX_OPTION` | `OptionNotFoundException` | Error message lists up to 10 available options found in the open listbox. |
| Calendar year/month unreachable | `SELECT_CALENDAR_DATE` | `CalendarTraversalException` | Navigates max clicks (e.g. 60 months) before aborting; reports last visible month. |
| Slider value exceeds max | `SET_SLIDER_VALUE` | `SliderOutOfBoundsException` | Error states value `150` exceeds `aria-valuemax` of `100`. |
| Table column header does not exist | `INTERACT_TABLE_CELL` | `TableCellNotFoundException` | Error states column `"NonExistent"` not found among available headers. |
| Tree path segment missing | `SELECT_TREE_NODE` | `TreeNodeNotFoundException` | Error specifies which path segment in breadcrumb failed to resolve. |
| Virtualized item never mounts | `SCROLL_TO_VIRTUAL_ITEM` | `VirtualizedItemNotFoundException` | Error confirms 25 scroll iterations were exhausted without matching target. |
| Step timeout exceeded | All Phase 9 Actions | `PlaywrightTimeoutException` | Cancellation watchdog aborts cleanly without orphaned browser threads. |
| Cancellation token triggered mid-step | All Phase 9 Actions | `StepExecutionInterruptedException` | Immediate clean step termination; browser context preserved or torn down cleanly. |

---

## 6. Monorepo Green Baseline Invariant

All Phase 9 tests across all 5 modules must maintain the monorepo's **100% green test suite invariant** (zero test regressions across existing 1,909 tests).
