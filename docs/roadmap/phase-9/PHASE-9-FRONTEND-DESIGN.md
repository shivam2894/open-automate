# OpenAutomate — Phase 9 Stage A: Frontend UI & Authoring Design
## Action Categories, Dynamic Step Editors, Client-Side Validation & Execution Diagnostics

**Document Version:** 1.0.0  
**Phase:** 9 (Stage A: Architecture Audit & Capability Specification)  
**Status:** COMPLETE (Stage A Design Baseline)  
**Authors:** OpenAutomate Architecture & Core Engine Team  
**Date:** November 2026  

---

## 1. Executive Summary & UI Architecture

The OpenAutomate test authoring experience centers on `TestCaseEditor.tsx` in `frontend/src/components/tests/`. Test steps are authored declaratively by selecting an `ActionType`, associating an Object Repository item, and configuring action-specific parameters.

Phase 9 significantly enhances this experience:
1. **Reorganized Action Taxonomy**: Introduces clear, intuitive categories for modern UI components ("Rich Text & Editors", "Advanced Selection & Dropdowns", "Date & Calendar Controls", "Sliders & Range", "Grids & Tables", "Hierarchical Trees", "Virtualized Containers").
2. **Context-Aware Dynamic Parameter Forms**: Renders specialized form controls (e.g. tag chips for multi-select, calendar pickers for date actions, coordinate grids for table actions, breadcrumb editors for trees) with real-time client-side validation.
3. **Data Provider Token Auto-Complete**: Seamlessly suggests available dataset columns `${column_name}` inside all textual parameters.
4. **Enriched Execution Diagnostics**: Displays detailed post-execution feedback (e.g., read-back values, resolved table coordinates, calendar traversal steps, slider tolerance checks) in `ExecutionResultsModal.tsx`.

---

## 2. Updated Action Categories in `TestCaseEditor.tsx`

The `ACTION_TYPES` registry in `TestCaseEditor.tsx` is organized into the following categories:

| Category | ActionType | Display Label | Target Object Required | Description |
|----------|------------|---------------|------------------------|-------------|
| **Navigation** | `OPEN_URL` | Open URL | No | Navigate browser to target URL |
| **Basic Interaction** | `CLICK`, `DOUBLE_CLICK`, `RIGHT_CLICK`, `HOVER`, `DRAG_TO`, `SCROLL_PAGE`, `SET_TEXT`, `CLEAR_TEXT`, `PRESS_KEY` | (Standard actions) | Yes (except `SCROLL_PAGE`, `PRESS_KEY`) | Basic DOM mouse and keyboard operations |
| **Standard Form Controls** | `SELECT_OPTION`, `CHECK`, `UNCHECK`, `SET_CHECKED`, `SELECT_RADIO`, `SET_COLOR`, `UPLOAD_FILE` | (Standard actions) | Yes | Native HTML5 inputs, radio buttons, checkboxes, file uploads |
| **Rich Text & Editors** | `SET_CONTENTEDITABLE_TEXT` | Set Rich Text / Contenteditable | Yes | Set, append, replace, or insert HTML in rich text editors |
| | `FORMAT_RICH_TEXT` | Format Rich Text | Yes | Apply bold, italic, lists, links, or clear formatting |
| **Advanced Selection** | `SELECT_COMBOBOX_OPTION` | Select Combobox / Multi-Select Option | Yes | Trigger and select options in custom dropdowns, comboboxes, and tag inputs |
| **Date & Calendar** | `SELECT_CALENDAR_DATE` | Select Calendar Date | Yes | Select dates or ranges in custom calendar widgets and date pickers |
| **Sliders & Range** | `SET_SLIDER_VALUE` | Set Slider / Range Value | Yes | Set numeric values on native range inputs or custom ARIA sliders |
| **Grids & Tables** | `INTERACT_TABLE_CELL` | Interact with Table / Grid Cell | Yes | Target and operate on table cells by row/column index or column header |
| **Hierarchical Trees** | `EXPAND_TREE_NODE` | Expand / Collapse Tree Node | Yes | Expand or collapse nodes in hierarchical tree structures |
| | `SELECT_TREE_NODE` | Select Tree Node | Yes | Select leaf nodes in hierarchical trees via path breadcrumbs |
| **Virtualized Lists** | `SCROLL_TO_VIRTUAL_ITEM` | Scroll to Virtualized Item | Yes | Incrementally scroll virtualized containers until target item is mounted |
| **Browser Lifecycle** | `HANDLE_DIALOG`, `SELECT_FILE_CHOOSER`, `SWITCH_TAB`, `CLOSE_TAB`, `SWITCH_TO_MAIN_TAB`, `SWITCH_FRAME`, `SWITCH_TO_PARENT_FRAME`, `DOWNLOAD_FILE` | (Lifecycle actions) | Conditional | Browser tabs, dialogs, downloads, and iframe switching |
| **Synchronization & Waits** | `WAIT_FOR_*` (13 actions) | (Phase 6 Waits) | Conditional | Explicit condition and polling waits |
| **Assertions & Verification** | `VERIFY_*` (17 actions) | (Phase 7 Assertions) | Conditional | State and value verification assertions |

---

## 3. Dynamic Parameter Form Specifications

When an author selects a Phase 9 `ActionType` in `TestCaseEditor.tsx`, the editor renders a specialized form layout:

### 3.1 `SET_CONTENTEDITABLE_TEXT` Form
- **Mode Selector**: Dropdown (`REPLACE`, `APPEND`, `PREPEND`, `CLEAR`, `INSERT_HTML`). Default: `REPLACE`.
- **Text / HTML Input Area**: Multi-line syntax-highlighted textarea. If `mode === 'INSERT_HTML'`, labels as "HTML Content"; otherwise labels as "Text to Insert". Disabled if `mode === 'CLEAR'`. Supports `${variable}` interpolation.
- **Clear Before Insertion**: Checkbox (`clearBefore`). Auto-checked and disabled when `mode === 'REPLACE'`.
- **Typing Delay (ms)**: Number input (`0` to `1000`). Default: `0` (instant batch insertion).
- **Press Enter After**: Checkbox (`pressEnterAfter`). Inserts trailing paragraph break.

### 3.2 `FORMAT_RICH_TEXT` Form
- **Format Command**: Dropdown (`BOLD`, `ITALIC`, `UNDERLINE`, `STRIKETHROUGH`, `ORDERED_LIST`, `UNORDERED_LIST`, `LINK`, `CLEAR_FORMAT`).
- **Link URL**: Visible and required only when `command === 'LINK'`. Validates URL syntax.
- **Select All First**: Checkbox (`selectAll`). Applies format to entire editor content.

### 3.3 `SELECT_COMBOBOX_OPTION` Form
- **Selection Mode**: Segmented toggle control (`SINGLE`, `MULTI`, `SELECT_ALL`, `CLEAR_ALL`).
- **Target Option (Single Mode)**: 
  - Input for `optionText` (with substring/exact toggle).
  - Alternative: Number input for `optionIndex` (0-based).
- **Target Options (Multi Mode)**:
  - Interactive Tag Input: Author types value and presses Enter to add chips to `optionValues` array.
- **Search Query**: Optional text input (`searchQuery`) to filter options before selection.
- **Portal Root Selector**: Optional advanced input for explicit container selector if overlay renders outside `body`.

### 3.4 `SELECT_CALENDAR_DATE` Form
- **Target Date**: Date input picker + ISO-8601 text field (`YYYY-MM-DD`). Supports `${variable}`.
- **Date Range End Date**: Optional date input (`endDate`) for range pickers. Validates `endDate >= date`.
- **Interaction Mode**: Dropdown (`AUTO`, `CALENDAR_ONLY`, `DIRECT_ONLY`). Default: `AUTO`.
- **Format Mask**: Optional format string (e.g. `YYYY-MM-DD`, `MM/DD/YYYY`).

### 3.5 `SET_SLIDER_VALUE` Form
- **Target Value**: Number input with step buttons (`value`). Supports floating-point values and `${variable}`.
- **Slider Handle**: Dropdown for dual-handle controls (`PRIMARY`, `START` / `MIN`, `END` / `MAX`).
- **Interaction Mode**: Dropdown (`AUTO`, `DRAG`, `KEYBOARD`, `VALUE_PROPERTY`).
- **Tolerance Epsilon**: Number input (`tolerance`, default `0.001`).

### 3.6 `INTERACT_TABLE_CELL` Form
- **Row Targeting Selector**: Radio toggle:
  - *By Row Index*: Number input `rowIndex` (0-based).
  - *By Row Value Match*: Input pair: `rowMatchColumn` (column header name) and `rowMatchValue` (cell text).
- **Column Targeting Selector**: Radio toggle:
  - *By Column Header*: Text input `columnHeader` (e.g. `"Status"`, `"Action"`).
  - *By Column Index*: Number input `columnIndex` (0-based).
- **Operation**: Dropdown (`CLICK`, `DOUBLE_CLICK`, `SET_VALUE`, `SELECT_ROW`, `HOVER`).
- **Cell Value**: Visible and required only when `operation === 'SET_VALUE'`.

### 3.7 `EXPAND_TREE_NODE` & `SELECT_TREE_NODE` Form
- **Hierarchical Path Input**: Breadcrumb list editor:
  - Author enters path segments separated by `>` (e.g. `Finance > Invoices > 2026 > Q3.pdf`).
  - Automatically parses into array `["Finance", "Invoices", "2026", "Q3.pdf"]`.
- **Tree Operation Mode (for EXPAND)**: Toggle between `Expand` and `Collapse`.
- **Selection Mode (for SELECT)**: Toggle between `Single Click` and `Double Click`.

### 3.8 `SCROLL_TO_VIRTUAL_ITEM` Form
- **Target Specification**: Radio toggle:
  - *By Text*: Text input `targetText`.
  - *By Selector*: CSS selector `targetSelector`.
- **Scroll Direction**: Dropdown (`DOWN`, `UP`, `RIGHT`, `LEFT`). Default: `DOWN`.
- **Max Scroll Iterations**: Number input (`1` to `100`, default `25`).
- **Scroll Delta (px)**: Number input (default `400`).

---

## 4. Real-Time Client Validation & Feedback

The frontend implements client-side validation using the same schema rules as `TestCaseValidationService`:
- Immediate red outline and inline validation badge if required parameters are missing or out of bounds.
- In `TestCaseEditor.tsx`, the save/update button displays the total issue count, preventing submission of invalid steps.
- Clean warnings if `${variable}` syntax contains unbalanced braces or illegal characters.

---

## 5. Execution Results & Diagnostic UI

In `ExecutionResultsModal.tsx`, Phase 9 execution steps display rich, domain-specific execution telemetry:

```
Step 4: SELECT_COMBOBOX_OPTION on 'country_selector' [PASSED]
  Mode: SINGLE | Option: 'United States'
  Resolved Locator: [role="combobox"] >> [role="option"][name="United States"]
  Read-back State: aria-selected="true" | Duration: 245ms

Step 5: INTERACT_TABLE_CELL on 'users_grid' [PASSED]
  Target: Row[match: Email="alice@example.com"] x Col["Status"]
  Operation: SET_VALUE -> "Active"
  Read-back Value: "Active" | Duration: 180ms
```

On failure, the modal displays the categorized failure reason (e.g. `TableCellNotFoundException: Column header "Status" not found among ["ID", "Name", "Email", "Role"]`) alongside the standard Playwright failure screenshot and DOM snapshot links.
