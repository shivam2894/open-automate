# OpenAutomate — Phase 9 Stage A: Canonical Action Contract
## Declarative Action Types, Parameter Schemas, Validation & Verification Rules

**Document Version:** 1.0.0  
**Phase:** 9 (Stage A: Architecture Audit & Capability Specification)  
**Status:** COMPLETE (Stage A Design Baseline)  
**Authors:** OpenAutomate Architecture & Core Engine Team  
**Date:** November 2026  

---

## 1. Overview & Non-Negotiable Contract Policy

Phase 9 introduces nine canonical ActionTypes to OpenAutomate's core execution contract:

1. `SET_CONTENTEDITABLE_TEXT`
2. `FORMAT_RICH_TEXT`
3. `SELECT_COMBOBOX_OPTION`
4. `SELECT_CALENDAR_DATE`
5. `SET_SLIDER_VALUE`
6. `INTERACT_TABLE_CELL`
7. `EXPAND_TREE_NODE`
8. `SELECT_TREE_NODE`
9. `SCROLL_TO_VIRTUAL_ITEM`

### Contract Design Rules:
- **Zero Backward Compatibility / Zero Shims**: Contracts are designed strictly for their canonical target state. No deprecated parameter aliases (e.g. `optTxt` vs `optionText`), no fallback adapter methods, and no dual-contract execution paths.
- **Strict Typing & Bounded Enums**: All enum parameters (e.g., `mode`, `command`, `strategy`) are strictly validated against finite sets.
- **Data Provider Interpolation**: All string-valued parameters support Phase 8 `${variable}` interpolation before step dispatch.
- **Sensitive Parameter Redaction**: Any parameter marked `sensitive: true` or named `password`, `secret`, `token` is excluded from plaintext logging and execution diagnostics.
- **Single Source of Truth in `execution-core`**: The contract definitions are shared identically across `backend` (for persistence and API validation) and `execution-core` (for execution).

---

## 2. Canonical ActionType Definitions

```java
package com.openautomate.model;

public enum ActionType {
    // ... Existing Phase 1-8 Actions ...

    // Phase 9: Advanced Element Support
    SET_CONTENTEDITABLE_TEXT,
    FORMAT_RICH_TEXT,
    SELECT_COMBOBOX_OPTION,
    SELECT_CALENDAR_DATE,
    SET_SLIDER_VALUE,
    INTERACT_TABLE_CELL,
    EXPAND_TREE_NODE,
    SELECT_TREE_NODE,
    SCROLL_TO_VIRTUAL_ITEM;

    public boolean requiresObject() {
        return this != OPEN_URL;
    }
}
```

---

## 3. Detailed Parameter Contracts & Execution Specifications

### 3.1 `SET_CONTENTEDITABLE_TEXT`
Automates text entry, replacement, or HTML insertion in rich text editors (Quill, TinyMCE, CKEditor, TipTap, ProseMirror, Slate) and elements with `contenteditable="true"`.

#### Parameter Schema:
| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `text` | String | Conditional | `null` | Plaintext content to insert or set. Required unless `mode` is `CLEAR` or `INSERT_HTML`. |
| `html` | String | Conditional | `null` | Rich HTML snippet to insert (required when `mode` is `INSERT_HTML`). |
| `mode` | String | Optional | `"REPLACE"` | Insertion mode: `"REPLACE"`, `"APPEND"`, `"PREPEND"`, `"CLEAR"`, `"INSERT_HTML"`. |
| `clearBefore`| Boolean | Optional | `false` | Whether to select-all and delete existing content before inserting. Implicitly `true` for `REPLACE`. |
| `typingDelayMs` | Integer | Optional | `0` | Delay between keystrokes (ms) for human-like typing or debounce triggers. |
| `pressEnterAfter` | Boolean | Optional | `false` | Whether to press `Enter` after input (to create a new paragraph or commit). |
| `timeoutMs` | Integer | Optional | Context | Custom step timeout in milliseconds. |

#### Validation Rules (`TestCaseValidationService`):
1. Target `objectId` is required and must exist in the Object Repository.
2. `mode` must be one of: `"REPLACE"`, `"APPEND"`, `"PREPEND"`, `"CLEAR"`, `"INSERT_HTML"`.
3. If `mode` is `"INSERT_HTML"`, `html` is required and non-blank.
4. If `mode` is `"REPLACE"`, `"APPEND"`, or `"PREPEND"`, `text` is required and non-blank.
5. If `typingDelayMs` is provided, it must be an integer between `0` and `1000`.
6. **Strict HTML Whitelist Policy**: When `mode == "INSERT_HTML"`, markup is parsed and validated against an explicit semantic allowlist:
   - Allowed tags: `p`, `br`, `b`, `strong`, `i`, `em`, `u`, `s`, `strike`, `del`, `span`, `div`, `ul`, `ol`, `li`, `a`, `h1`, `h2`, `h3`, `h4`, `h5`, `h6`, `blockquote`, `pre`, `code`.
   - Disallowed tags: Active content (`script`, `iframe`, `object`, `embed`, `applet`, `style`, `link`, `meta`, `base`, `form`, `input`, `button`, `textarea`, `select`, `svg`, `math`, `img`).
   - Allowed attributes: `href`, `title`, `target` (on `<a>`), `class` (semantic classes).
   - Prohibited attributes: Inline `on*` event handlers, inline `style` attributes, non-whitelisted attributes.
   - Allowed URL schemes: `http:`, `https:`, `mailto:`, or relative (`/`, `./`, `#`). Disallowed schemes: `javascript:`, `vbscript:`, `data:`.
   - Any violation triggers immediate rejection with `[UNSAFE_HTML_REJECTED]`.

#### Diagnostic Codes:
- `[UNSAFE_HTML_REJECTED]`: Disallowed unsafe HTML tags, attributes, event handlers, or dangerous URI schemes detected.
- `[UNSUPPORTED_FRAMEWORK_INSERTION]`: Unsupported framework detected (`.ProseMirror`, `.tiptap`, `[data-slate-editor]`, `.mce-content-body`, `.ck-content`) where direct DOM insertion would corrupt the internal abstract syntax tree or transaction history.
- `[FRAMEWORK_MODEL_UPDATE_FAILED]`: Supported framework (Quill) API update succeeded but subsequent model state verification revealed divergence between DOM and internal model.
- `[ELEMENT_READONLY]`: Target contenteditable has `contenteditable="false"` or `aria-readonly="true"`.
- `[ELEMENT_DISABLED]`: Target contenteditable has `aria-disabled="true"`.

#### Execution Semantics:
1. Target element resolved via `ScopedLocator`.
2. Inspects `element.isContentEditable`. If false and element is not inside an iframe/editor root, throws `ElementNotInteractableException`.
3. Auto-scrolls into view and focuses editor (`locator.focus()`).
4. Plaintext modes (`REPLACE`, `APPEND`, `PREPEND`, `CLEAR`) utilize user-facing keyboard/input operations (`selectNodeContents`, `Backspace`, `Page.keyboard().insertText()` / `type()`).
5. Rich HTML mode (`INSERT_HTML`):
   - Unsupported framework detection (`ProseMirror`, `TipTap`, `Slate`, `TinyMCE`, `CKEditor`): explicitly rejected with `[UNSUPPORTED_FRAMEWORK_INSERTION]`.
   - Supported framework integration (Quill): updates internal document model via `quill.clipboard.dangerouslyPasteHTML()` and invokes `quill.update()`. Verifies resulting text length and throws `[FRAMEWORK_MODEL_UPDATE_FAILED]` if divergence occurs.
   - Plain contenteditable: inserts validated HTML using modern `Range.createContextualFragment()` without `document.execCommand()`, dispatching synthetic `input` and `change` events.
6. **State Verification**: Asserts target text or markup exists in resulting editor DOM.

---

### 3.2 `FORMAT_RICH_TEXT`
Applies rich text formatting commands to currently selected text or focused editor.

#### Parameter Schema:
| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `command` | String | Required | — | Formatting operation: `"BOLD"`, `"ITALIC"`, `"UNDERLINE"`, `"STRIKETHROUGH"`, `"ORDERED_LIST"`, `"UNORDERED_LIST"`, `"CLEAR_FORMAT"`, `"LINK"`. |
| `linkUrl` | String | Conditional | `null` | URL target when `command` is `"LINK"`. Must use safe scheme (`http:`, `https:`, `mailto:`, relative). |
| `selectAll` | Boolean | Optional | `true` | If true (default), selects all editor content before applying format. If false, preserves existing partial selection or cursor position. |
| `timeoutMs` | Integer | Optional | Context | Custom step timeout in milliseconds. |

#### Validation Rules:
1. Target `objectId` is required.
2. `command` must be one of the 8 canonical format commands: `BOLD`, `ITALIC`, `UNDERLINE`, `STRIKETHROUGH`, `ORDERED_LIST`, `UNORDERED_LIST`, `CLEAR_FORMAT`, `LINK`.
3. If `command == "LINK"`, `linkUrl` is required, must match safe scheme (`http:`, `https:`, `mailto:`, relative), and cannot use `javascript:`, `vbscript:`, or `data:`.

#### Diagnostic Codes:
- `[UNSAFE_HTML_REJECTED]`: Dangerous URL scheme detected in `linkUrl` for `LINK` command.
- `[UNSUPPORTED_FORMATTING_STRATEGY]`: No discoverable toolbar button, supported framework API, or standard keyboard shortcut exists for the requested command (`document.execCommand` is strictly removed).
- `[FORMATTING_VERIFICATION_FAILED]`: Post-execution state verification failed because expected markup (`<b>`, `<strong>`, `<i>`, `<em>`, `<u>`, `<s>`, `<ol>`, `<ul>`, `<a>`) or computed CSS styling was absent from editor DOM.

#### Execution Semantics:
1. Focuses editor.
2. If `selectAll == true`, selects all editor contents; if `selectAll == false`, strictly preserves active selection or collapsed caret.
3. Execution attempts three discrete, verified execution channels in strict priority order:
   - **Channel 1 (Toolbar Button)**: Resolves scoped toolbar buttons matching command within editor container (`ancestor::*[contains(@class, 'control-group') or ...]`). For `LINK`, arms atomic dialog expectation or one-time dialog handler. Clicks button.
   - **Channel 2 (Framework API)**: Detects verified framework APIs (e.g. Quill `quill.format(format, value)`). Dispatches model-synchronized format operation.
   - **Channel 3 (Keyboard Shortcuts)**: Dispatches platform-aware keyboard shortcut (`Control+B` / `Meta+B` for BOLD, `Control+I` / `Meta+I` for ITALIC, `Control+U` / `Meta+U` for UNDERLINE).
4. If all strategies fail, throws `ElementNotInteractableException` with `[UNSUPPORTED_FORMATTING_STRATEGY]`.
5. **State Verification**: Inspects resulting `innerHTML`; throws `[FORMATTING_VERIFICATION_FAILED]` if formatting markup or styling is missing.

---

### 3.3 `SELECT_COMBOBOX_OPTION`
Universal action for custom dropdowns, comboboxes, searchable listboxes, multi-select components, and token/tag inputs.

#### Parameter Schema:
| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `optionText` | String | Conditional | `null` | Text of target option (exact or substring). |
| `optionValues`| List<String> | Conditional | `null` | Array of option texts for multi-select (`selectionMode="MULTI"`). |
| `optionIndex` | Integer | Conditional | `null` | 0-based index of option to select. |
| `selectionMode` | String | Optional | `"SINGLE"` | Mode: `"SINGLE"`, `"MULTI"`, `"SELECT_ALL"`, `"CLEAR_ALL"`. |
| `searchQuery` | String | Optional | `null` | Text to type into the combobox search input before selecting. |
| `portalRoot` | String | Optional | `null` | Explicit CSS selector for portal overlay container if outside body. |
| `exactMatch` | Boolean | Optional | `false` | Whether option text matching must be exact or case-insensitive substring. |
| `preserveExisting` | Boolean | Optional | `false` | If true in `"MULTI"` mode, preserves existing token selections rather than clearing. |
| `timeoutMs` | Integer | Optional | Context | Custom step timeout in milliseconds. |

#### Validation Rules:
1. Target `objectId` (the combobox trigger) is required.
2. `selectionMode` must be one of: `"SINGLE"`, `"MULTI"`, `"SELECT_ALL"`, `"CLEAR_ALL"`.
3. If `selectionMode == "SINGLE"`: Exactly one of `optionText` or `optionIndex` must be provided.
4. If `selectionMode == "MULTI"`: `optionValues` must be non-empty, OR `optionText` provided.
5. If `selectionMode == "CLEAR_ALL"` or `"SELECT_ALL"`, neither `optionText` nor `optionIndex` is required.

#### Diagnostic Codes:
- `[OPTION_NOT_FOUND]`: Option matching text or index does not exist in the open combobox/listbox popup.
- `[AMBIGUOUS_OPTION_MATCH]`: Multiple options match substring query when `exactMatch: false`.
- `[ELEMENT_DISABLED]`: Target option has `aria-disabled="true"` or `disabled` attribute.
- `[ELEMENT_NOT_INTERACTABLE]`: Combobox popup could not be opened or located in the DOM.

#### Execution Semantics:
1. Resolves combobox trigger.
2. Inspects `aria-expanded`. If not expanded, clicks trigger and awaits listbox visibility (`role="listbox"`, `role="menu"`).
3. If `searchQuery` provided: Types query into focused search input and awaits option list stabilization.
4. In `SINGLE` mode: Locates option matching `optionText` or `optionIndex`, scrolls into view, and clicks.
5. In `MULTI` mode: Iterates over `optionValues`, clicking each matching option in the open listbox.
6. In `CLEAR_ALL` mode: Clicks combobox clear icon or removes active tag tokens.
7. **State Verification**: Verifies option acquired `aria-selected="true"`, or trigger contains selected text/token.

---

### 3.4 `SELECT_CALENDAR_DATE`
Automates calendar widgets, date pickers, and date range inputs.

#### Parameter Schema:
| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `date` | String | Required | — | Target date string in ISO-8601 format (`YYYY-MM-DD`). |
| `endDate` | String | Optional | `null` | Target end date for date-range pickers (`YYYY-MM-DD`). |
| `format` | String | Optional | `"YYYY-MM-DD"` | Display format if direct typing is supported (e.g. `"MM/DD/YYYY"`). |
| `interactionMode` | String | Optional | `"AUTO"` | Mode: `"AUTO"` (try direct then calendar), `"CALENDAR_ONLY"`, `"DIRECT_ONLY"`. |
| `timeoutMs` | Integer | Optional | Context | Custom step timeout in milliseconds. |

#### Validation Rules:
1. Target `objectId` (the date input or trigger button) is required.
2. `date` is required and must strictly match ISO format `^\d{4}-\d{2}-\d{2}$`.
3. If `endDate` provided, must strictly match `^\d{4}-\d{2}-\d{2}$` and cannot precede `date`.
4. `interactionMode` must be one of: `"AUTO"`, `"CALENDAR_ONLY"`, `"DIRECT_ONLY"`.

#### Diagnostic Codes:
- `[DATE_DISABLED]`: Target calendar day cell has `aria-disabled="true"` or `.disabled` class.
- `[DATE_CELL_NOT_FOUND]`: Target date cell could not be found within the calendar popover view.
- `[CALENDAR_NAVIGATION_BUDGET_EXCEEDED]`: Month navigation budget (120 clicks / 10 years) exhausted while attempting to reach target month/year.
- `[CALENDAR_TRAVERSAL_FAILED]`: Calendar popover could not be located or native input rejected value.
- `[DATE_COMMIT_VERIFICATION_FAILED]`: Post-interaction state verification failed because target input/element value remained empty, HTML5 validation check (`checkValidity()`) failed, application validation was violated (`aria-invalid="true"` or `.is-invalid`), or selected start date/range end date was not committed into the element.

#### Full Date Identity Rule (Mandatory):
Custom calendar grids regularly render spillover days from adjacent months (e.g., October 30/31 cells inside a November calendar grid). Strategies selecting cells solely by day number (e.g. text "31") suffer from false-positive ambiguous clicks. Calendar strategies must enforce Full Date Identity resolution:
1. Match exact ISO date attribute: `[data-date="YYYY-MM-DD"]` or `[data-value="YYYY-MM-DD"]`.
2. Match accessible full-date label: `[aria-label*="Month Day, Year"]`.
3. Match active month day cell excluding spillover: `[role="gridcell"]:not(.other-month):not(.prev-month):not(.next-month)`.

#### Execution Semantics:
1. **Branch A: Native HTML5 Date Inputs (`date`, `datetime-local`)**:
   - Unless `interactionMode == "CALENDAR_ONLY"`, sets value via Playwright `locator.fill()`.
   - On `datetime-local`, existing time components (e.g. `T14:30`) are strictly preserved.
   - Dispatches synthetic `input` and `change` events.
   - Verifies committed DOM value and HTML5 validity (`checkValidity()`, `.is-invalid`, `aria-invalid`). Throws `[DATE_COMMIT_VERIFICATION_FAILED]` on validation failure.
2. **Branch B: Custom Calendar Widget / Popover**:
   - Resolves or opens calendar popover (`role="dialog"`, `.calendar-popover`, `role="grid"`).
   - Reads calendar header (month & year) and navigates via bounded month buttons (budget: 120 clicks). Throws `[CALENDAR_NAVIGATION_BUDGET_EXCEEDED]` if budget exhausted.
   - Resolves target day cell using Full Date Identity hierarchy. Rejects disabled dates with `[DATE_DISABLED]`. Clicks cell.
   - If `endDate` is provided: navigates to end month/year and selects end day cell.
   - **Committed State Verification**: Asserts start date (and end date if specified) is present in target input value or inner text; throws `[DATE_COMMIT_VERIFICATION_FAILED]` if element remains empty or does not contain selected dates.

---

### 3.5 `SET_SLIDER_VALUE`
Automates both native HTML5 `<input type="range">` and custom ARIA sliders (`role="slider"`).

#### Parameter Schema:
| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `value` | Double | Required | — | Target numeric value to set on the slider. |
| `handle` | String | Optional | `"PRIMARY"` | For dual-handle sliders: `"PRIMARY"`, `"START"` / `"MIN"`, `"END"` / `"MAX"`. |
| `interactionMode` | String | Optional | `"AUTO"` | Mode: `"AUTO"`, `"DRAG"`, `"KEYBOARD"`, `"VALUE_PROPERTY"`. |
| `tolerance` | Double | Optional | `0.001` | Allowed floating-point difference during read-back verification. |
| `relative` | Boolean | Optional | `false` | If true, treats `value` as relative offset from current slider value. |
| `timeoutMs` | Integer | Optional | Context | Custom step timeout in milliseconds. |

#### Validation Rules:
1. Target `objectId` is required.
2. `value` must be a valid finite number.
3. `handle` must be one of: `"PRIMARY"`, `"START"`, `"END"`, `"MIN"`, `"MAX"`.
4. `interactionMode` must be one of: `"AUTO"`, `"DRAG"`, `"KEYBOARD"`, `"VALUE_PROPERTY"`.
5. `tolerance` must be a non-negative number if provided.

#### Diagnostic Codes:
- `[SLIDER_OUT_OF_BOUNDS]`: Requested value is less than slider minimum or greater than maximum.
- `[SLIDER_HANDLE_CROSSING_VIOLATION]`: Start handle value exceeds End handle value (or vice-versa) on dual-handle sliders.
- `[SLIDER_VALUE_MISMATCH]`: Committed slider value differs from requested target by more than `tolerance`.

#### Execution Semantics:
1. Resolves slider element or track.
2. If native `<input type="range">` and `interactionMode != "DRAG"`: Dispatches value update with event bubbling.
3. If custom ARIA slider:
   - Reads `aria-valuemin`, `aria-valuemax`, and current `aria-valuenow`. Validates target `value` is within range.
   - Computes target pixel coordinates on slider track.
   - Performs mouse drag from handle to target coordinates.
   - If read-back value differs by more than `tolerance`, applies keyboard `ArrowRight` / `ArrowLeft` nudges to reach exact step value.
4. **State Verification**: Reads `aria-valuenow` or `el.value`; verifies `Math.abs(actual - target) <= tolerance`.

---

### 3.6 `INTERACT_TABLE_CELL`
Automates interactive tables and data grids (`<table>`, `<thead>`, `<tbody>`, `<tr>`, `<th>`, `<td>` and W3C ARIA `grid`, `row`, `gridcell`, `columnheader`).

#### Parameter Schema:
| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `rowIndex` | Integer | Conditional | `null` | 0-based row index in the table/grid body. |
| `rowKey` | String | Conditional | `null` | Unique row identifier matching `data-key`, `data-row-key`, `data-id`, or `id`. |
| `rowMatchColumn` | String | Conditional | `null` | Column header name used to identify the target row. |
| `rowMatchValue` | String | Conditional | `null` | Cell value used to identify the target row. |
| `columnIndex` | Integer | Conditional | `null` | 0-based column index in the table/grid row. |
| `columnHeader` | String | Conditional | `null` | Column header label or accessible name (e.g. `"Role"`). |
| `operation` | String | Optional | `"CLICK"` | Operation: `"CLICK"`, `"DOUBLE_CLICK"`, `"RIGHT_CLICK"`, `"HOVER"`, `"SET_VALUE"`, `"CLEAR"`, `"VERIFY_VALUE"`, `"SELECT_ROW"`, `"READ"`. |
| `cellValue` | String | Conditional | `null` | Value to enter when `operation` is `"SET_VALUE"`. |
| `expectedValue` | String | Conditional | `null` | Expected text for `"VERIFY_VALUE"`. |
| `targetControlSelector` | String | Optional | `null` | CSS selector for nested child controls (e.g. `button.edit`, `input.select-row`). |
| `commitMode` | String | Optional | `"AUTO"` | Commit trigger after cell edit: `"ENTER"`, `"TAB"`, `"BLUR"`, `"ESCAPE"`, `"CANCEL"`, `"AUTO"`. |
| `timeoutMs` | Integer | Optional | Context | Custom step timeout in milliseconds. |

#### Validation Rules (`TestCaseValidationService`):
1. Target `objectId` (table or grid container) is required.
2. Must specify row target: either `rowIndex`, `rowKey`, OR both (`rowMatchColumn` AND `rowMatchValue`).
3. Must specify column target: either `columnIndex` OR `columnHeader`.
4. `operation` must be one of: `"CLICK"`, `"DOUBLE_CLICK"`, `"RIGHT_CLICK"`, `"HOVER"`, `"SET_VALUE"`, `"CLEAR"`, `"VERIFY_VALUE"`, `"SELECT_ROW"`, `"READ"`.
5. If `operation == "SET_VALUE"`, `cellValue` is required.
6. If `operation == "VERIFY_VALUE"`, `expectedValue` is required.

#### Table Commit Support Boundaries:
Table cell editing and commit verification rely strictly on observable DOM transitions:
1. For transient inline editors, the editor element must close (unmount or become hidden).
2. A real user-facing focus transition is executed on blur (via `page.locator("body").click()`).
3. The post-commit rendered text of the cell must match `cellValue` and survive a 150ms stabilization check.
4. If an active editor remains unclosed, has validation errors (`aria-invalid="true"` or `.is-invalid`), or does not reflect the committed value in the observable DOM, the operation is rejected with `[TABLE_CELL_COMMIT_FAILED]`.
5. Fixture-level verification does NOT claim universal internal framework-model persistence across unreflected React/Vue/Angular state stores.

#### Diagnostic Codes:
- `[TABLE_NOT_FOUND]`: Table or grid container not found on page.
- `[TABLE_ROW_NOT_FOUND]`: Target row could not be resolved by index, key, or predicate match.
- `[TABLE_ROW_AMBIGUOUS]`: Multiple rows matched the predicate criteria without disambiguating key.
- `[TABLE_COLUMN_NOT_FOUND]`: Column header text or index could not be resolved.
- `[TABLE_COLUMN_AMBIGUOUS]`: Column header label matched multiple columns ambiguously.
- `[TABLE_CELL_NOT_FOUND]`: Cell at target coordinates does not exist in resolved row.
- `[TABLE_CELL_NOT_EDITABLE]`: Target cell does not support edit operation (`contenteditable="false"` or readonly).
- `[TABLE_CELL_COMMIT_FAILED]`: Cell value did not persist after commit trigger (`ENTER`, `TAB`, `BLUR`).
- `[TABLE_CELL_VALUE_MISMATCH]`: Cell value verification mismatch.

---

### 3.7 `EXPAND_TREE_NODE` & `SELECT_TREE_NODE`
Automates hierarchical trees (`role="tree"`, `role="treeitem"`, `role="group"`, nested lists `ul`/`li`).

#### Parameter Schema (`EXPAND_TREE_NODE`):
| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `nodePath` | List<String> \| String | Required | — | Hierarchical path array, e.g. `["Root", "Folder1", "Subfolder"]` or `"Root > Folder1 > Subfolder"`. |
| `desiredState` | String | Optional | `"EXPAND"` | Desired expansion state: `"EXPAND"`, `"COLLAPSE"`, `"TOGGLE"`. |
| `lazyLoadTimeoutMs` | Integer | Optional | `5000` | Timeout in ms awaiting asynchronous lazy-load child rendering. |
| `timeoutMs` | Integer | Optional | Context | Custom step timeout in milliseconds. |

#### Parameter Schema (`SELECT_TREE_NODE`):
| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `nodePath` | List<String> \| String | Required | — | Hierarchical path to target leaf or parent node. |
| `selectionMode` | String | Optional | `"SINGLE"` | Mode: `"SINGLE"`, `"MULTI"`, `"TOGGLE"`, `"CHECK"`, `"UNCHECK"`, `"DOUBLE_CLICK"`. |
| `expectedState` | String | Optional | `null` | Verified post-selection state: `"SELECTED"`, `"UNSELECTED"`, `"INDETERMINATE"`. |
| `lazyLoadTimeoutMs` | Integer | Optional | `5000` | Timeout in ms awaiting intermediate node expansion. |
| `timeoutMs` | Integer | Optional | Context | Custom step timeout in milliseconds. |

#### Validation Rules:
1. Target `objectId` (tree container or root item) is required.
2. `nodePath` is required and must contain at least 1 non-blank string segment.
3. `desiredState` must be one of: `"EXPAND"`, `"COLLAPSE"`, `"TOGGLE"`.
4. `selectionMode` must be one of: `"SINGLE"`, `"MULTI"`, `"TOGGLE"`, `"CHECK"`, `"UNCHECK"`, `"DOUBLE_CLICK"`.

#### Diagnostic Codes:
- `[TREE_NOT_FOUND]`: Target tree container not found on page.
- `[TREE_NODE_NOT_FOUND]`: Node segment in path not found under current scope.
- `[TREE_NODE_AMBIGUOUS]`: Node segment matches multiple sibling items ambiguously.
- `[TREE_NODE_NOT_EXPANDABLE]`: Leaf node does not have children or expander control.
- `[TREE_NODE_EXPANSION_FAILED]`: Node did not reach desired expanded/collapsed state within timeout.
- `[TREE_NODE_SELECTION_FAILED]`: Target tree node selection failed to achieve requested selection mode.
- `[TREE_NODE_STATE_UNVERIFIABLE]`: Tree node selection state could not be verified.

---

### 3.8 `SCROLL_TO_VIRTUAL_ITEM`
Automates virtualized lists, grids, and infinite scroll containers with DOM recycling and dynamic viewport materialization.

#### Parameter Schema:
| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `targetText` | String | Conditional | `null` | Exact or word-boundary text of target item to discover. |
| `targetSelector`| String | Conditional | `null` | CSS selector of target item. |
| `itemKey` | String | Conditional | `null` | Unique item identifier matching `data-key`, `data-index`, or `data-id`. |
| `direction` | String | Optional | `"DOWN"` | Direction: `"DOWN"`, `"UP"`, `"RIGHT"`, `"LEFT"`. |
| `scrollDelta` | Integer | Optional | `400` | Pixels to scroll per iteration. |
| `maxScrollIterations` | Integer | Optional | `25` | Maximum scroll iterations (1 to 100) before search budget exhausted. |
| `alignment` | String | Optional | `"NEAREST"` | Target alignment in container: `"START"`, `"CENTER"`, `"END"`, `"NEAREST"`. |
| `timeoutMs` | Integer | Optional | Context | Custom step timeout in milliseconds. |

#### Validation Rules:
1. Target `objectId` (the scrollable container) is required.
2. Exactly one of `targetText`, `targetSelector`, or `itemKey` must be provided.
3. `direction` must be one of: `"DOWN"`, `"UP"`, `"RIGHT"`, `"LEFT"`.
4. `maxScrollIterations` must be between `1` and `100`.
5. `alignment` must be one of: `"START"`, `"CENTER"`, `"END"`, `"NEAREST"`.

#### Diagnostic Codes:
- `[VIRTUAL_CONTAINER_NOT_FOUND]`: Container locator did not resolve to any element.
- `[VIRTUAL_CONTAINER_NOT_SCROLLABLE]`: Target element has no scrollable overflow (`scrollHeight <= clientHeight` and non-scrollable overflow).
- `[VIRTUAL_ITEM_NOT_FOUND]`: End of container reached without finding target item.
- `[VIRTUAL_SEARCH_TIMEOUT]`: Execution budget timeout expired before item discovered.
- `[VIRTUAL_SEARCH_BUDGET_EXHAUSTED]`: `maxScrollIterations` budget exhausted without finding item.
- `[VIRTUAL_LOADING_FAILED]`: Infinite scroll loader failed to mount subsequent items.

---

## 4. Contract Reconciliation & Compatibility Notice

The 9 canonical actions defined above completely supersede all previous ad-hoc implementations:
- `SELECT_CUSTOM_OPTION` is canonically replaced by `SELECT_COMBOBOX_OPTION`.
- Primitive `<input type="date">` handling in `SET_DATE_TIME` is superseded by `SELECT_CALENDAR_DATE`.
- Single `<input type="range">` handling in `SET_RANGE_VALUE` is superseded by `SET_SLIDER_VALUE`.

In strict adherence to the **ZERO BACKWARD COMPATIBILITY** policy, no legacy aliases or dual-contract shims will be maintained in Stage B. All step definitions, test suites, and validation services will use the unified Phase 9 canonical contracts.
