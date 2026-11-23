# OpenAutomate — Phase 9 Stage A: Object Spy & Web Recorder Design
## Advanced Element Detection, Composite Object Modeling & Semantic Event Coalescing

**Document Version:** 1.0.0  
**Phase:** 9 (Stage A: Architecture Audit & Capability Specification)  
**Status:** COMPLETE (Stage A Design Baseline)  
**Authors:** OpenAutomate Architecture & Core Engine Team  
**Date:** November 2026  

---

## 1. Executive Summary & Objective

The Chrome Extension (`extension/`) and backend Web Recorder services (`backend/src/main/java/com/openautomate/service/recorder/`) enable no-code test authoring via two primary capabilities:
1. **Object Spy**: Interactive element inspection that extracts locators, attributes, and roles into the Object Repository.
2. **Web Recorder**: Real-time event interception that converts user actions in the browser into declarative test steps.

In Phases 1–8, these tools were designed around simple HTML elements (`<button>`, `<input>`, `<a>`, `<select>`). When encountering modern web applications with rich text editors, virtualized lists, ARIA comboboxes, and shadow DOM components, the existing recorder records dozens of noisy, low-level mouse and keyboard events (e.g., clicking intermediate portal wrappers, typing each character, clicking raw `div` calendar numbers).

Phase 9 upgrades both tools to **composite, semantic instruments**:
- **Semantic Object Spy**: Detects composite component roles (e.g., recognizing that an element is an ARIA combobox trigger, an active calendar popover, a slider thumb, or an open shadow host) and generates stable, high-level locators.
- **Coalescing Web Recorder**: Intercepts multi-event sequences (e.g., opening a dropdown, typing a search query, and selecting an item) and collapses them into a single canonical test step (`SELECT_COMBOBOX_OPTION`), eliminating brittle replay failures.

---

## 2. Object Spy Semantic Detection Engine

The extension's inspection agent (`extension/src/content/spy-agent.ts`) and locator engine (`extension/src/content/locator-engine.ts`) are augmented with a **Composite Component Classifier**:

```mermaid
flowchart TD
    A["DOM Hover / Click Event"] --> B["Base Attribute Inspection\n(Tag, ID, Classes, Attributes)"]
    B --> C["Shadow DOM Boundary Check\n(Check element.getRootNode() & Host)"]
    C --> D["ARIA Role & State Detection\n(role, aria-expanded, aria-controls)"]
    D --> E["Composite Classifier\n(Match Component Archetype)"]
    E --> F["Generate Composite Locators & Metadata"]
    F --> G["Render Enriched Spy HUD Badge"]
```

### 2.1 Composite Archetype Classifiers

The spy agent evaluates target elements against seven standardized component archetypes:

#### 1. Rich Text / Contenteditable Editor
- **Detection Heuristics**:
  - `element.isContentEditable === true`.
  - Ancestor has `contenteditable="true"` or class matching `ql-editor`, `tox-edit-area`, `ck-editor`, `ProseMirror`, `tiptap`.
  - Element is an `iframe` with document whose body is `contenteditable`.
- **Extracted Metadata**: `editorType: "CONTENTEDITABLE" | "QUILL" | "TINYMCE" | "CKEDITOR" | "PROSEMIRROR"`.
- **Suggested Canonical Action**: `SET_CONTENTEDITABLE_TEXT`.

#### 2. ARIA Combobox / Custom Dropdown Trigger
- **Detection Heuristics**:
  - `element.getAttribute('role') === 'combobox'`.
  - Element has `aria-haspopup="listbox"` or `aria-haspopup="true"`.
  - Element has `aria-expanded` and `aria-controls` pointing to a `[role="listbox"]` container.
- **Extracted Metadata**: `hasAriaControls: true`, `popupId: element.getAttribute('aria-controls')`.
- **Suggested Canonical Action**: `SELECT_COMBOBOX_OPTION`.

#### 3. Calendar & Date Picker Controls
- **Detection Heuristics**:
  - Element has `role="gridcell"` inside a `[role="grid"]` calendar container.
  - Element is an `<input>` with `type="date"` or `type="datetime-local"`.
  - Element has placeholder matching date patterns (`YYYY-MM-DD`, `MM/DD/YYYY`, `DD/MM/YYYY`).
  - Container has `aria-roledescription="calendar"`.
- **Suggested Canonical Action**: `SELECT_CALENDAR_DATE`.

#### 4. Sliders and Range Handles
- **Detection Heuristics**:
  - `element.getAttribute('role') === 'slider'`.
  - `element.tagName === 'INPUT' && element.type === 'range'`.
- **Extracted Metadata**: `ariaValueMin`, `ariaValueMax`, `ariaValueNow`, `orientation: "horizontal" | "vertical"`.
- **Suggested Canonical Action**: `SET_SLIDER_VALUE`.

#### 5. Interactive Tables & Data Grids
- **Detection Heuristics**:
  - `element.closest('table')` OR `element.closest('[role="grid"]')`.
  - Resolves cell coordinates: `cell.cellIndex` or column header text via `th` mapping.
- **Suggested Canonical Action**: `INTERACT_TABLE_CELL`.

#### 6. Hierarchical Tree Nodes
- **Detection Heuristics**:
  - `element.getAttribute('role') === 'treeitem'`.
  - Computes ancestor breadcrumb chain: traverses parent `[role="treeitem"]` elements up to root `[role="tree"]`.
- **Suggested Canonical Action**: `EXPAND_TREE_NODE` or `SELECT_TREE_NODE`.

#### 7. Shadow DOM Hosts & Encapsulated Elements
- **Detection Heuristics**:
  - `element.getRootNode() instanceof ShadowRoot`.
  - Retrieves shadow host: `const host = (element.getRootNode() as ShadowRoot).host`.
- **Locator Generation**: Produces pierced selector syntax: `hostSelector >> shadow=elementSelector`.

---

## 3. Web Recorder Semantic Event Coalescing

The raw event stream from a user recording session is noisy and granular:
- Typing in a rich text editor emits dozens of `beforeinput`, `input`, `keydown`, `keyup` events.
- Selecting a combobox option emits a trigger `click`, a popup `open`, multiple `input` search events, and an option `click`.

The **Web Recorder Coalescer Engine** buffers and collapses these events into atomic, reliable test steps:

```mermaid
flowchart LR
    A["Raw DOM Events\n(Clicks, Keystrokes, Inputs)"] --> B["Event Buffer &\nState Machine"]
    B --> C["Coalesce Timer\n(Debounce Window)"]
    C --> D["Composite Action Generator"]
    D --> E["Emit Canonical Step\n(e.g. SELECT_COMBOBOX_OPTION)"]
```

### 3.1 Combobox Coalescing State Machine
1. **Trigger Click**: User clicks combobox trigger. State machine enters `COMBOBOX_OPENED` state and stores `triggerObjectId`.
2. **Search Input (Optional)**: If user types into the search box, the keystrokes are coalesced into `searchQuery` rather than generating separate `SET_TEXT` steps.
3. **Option Click**: User clicks target option.
4. **Coalesced Step Emission**: State machine immediately synthesizes a single step:
   ```json
   {
     "actionType": "SELECT_COMBOBOX_OPTION",
     "objectId": "obj_combobox_trigger_123",
     "parameters": {
       "optionText": "United States",
       "searchQuery": "United",
       "selectionMode": "SINGLE"
     }
   }
   ```
5. State machine resets to `IDLE`.

### 3.2 Rich Text Input Debouncing
1. User focuses `contenteditable` container and types.
2. The coalescer accumulates keystrokes in a memory buffer.
3. Once user pauses typing for `INPUT_DEBOUNCE_DELAY_MS` (500ms) or blurs the editor:
   ```json
   {
     "actionType": "SET_CONTENTEDITABLE_TEXT",
     "objectId": "obj_rich_editor_456",
     "parameters": {
       "text": "Meeting notes for Q4 Roadmap...",
       "mode": "REPLACE",
       "clearBefore": true
     }
   }
   ```

### 3.3 Calendar Date Coalescing
1. User clicks date input; calendar popup opens.
2. User clicks month navigation arrows (e.g. "Next Month" twice).
3. User clicks day "15".
4. The coalescer ignores the intermediate navigation clicks and captures the final resolved date from the clicked day cell (`2026-11-15`):
   ```json
   {
     "actionType": "SELECT_CALENDAR_DATE",
     "objectId": "obj_date_picker_trigger_789",
     "parameters": {
       "date": "2026-11-15",
       "format": "YYYY-MM-DD",
       "interactionMode": "AUTO"
     }
   }
   ```

### 3.4 Slider Drag Coalescing
1. User clicks and drags slider handle across the track.
2. The browser fires dozens of `mousemove` and `input` events.
3. The coalescer listens for `mouseup` / `change` and emits only the final resting value:
   ```json
   {
     "actionType": "SET_SLIDER_VALUE",
     "objectId": "obj_volume_slider_101",
     "parameters": {
       "value": 75.0,
       "handle": "PRIMARY",
       "interactionMode": "AUTO"
     }
   }
   ```

---

## 4. Floating HUD Upgrades

The extension's in-page Floating HUDs (`spy-hud.ts` and `recorder-hud.ts`) are enhanced with visual indicators for advanced elements:

### 4.1 Spy HUD Visual Enhancements
When hovering over an element, the Spy HUD displays:
- **Element Archetype Badge**: 
  - `[ARIA Combobox]` (Purple badge)
  - `[Rich Text Editor]` (Blue badge)
  - `[Calendar GridCell]` (Green badge)
  - `[Slider Control]` (Orange badge)
  - `[Shadow DOM Host]` (Yellow badge)
  - `[Data Grid Cell (Row 3, Col "Status")]` (Cyan badge)
- **Host Context**: Displays enclosing Shadow Host or Frame ID if encapsulated.
- **Direct Add Button**: Adds the composite object directly to the project's Object Repository with auto-generated semantic names (e.g. `combobox_country_selector`, `editor_meeting_notes`).

### 4.2 Recorder HUD Visual Enhancements
- Displays live coalescing status:
  - `"Recording Combobox Selection (waiting for option click)..."`
  - `"Recording Rich Text Input (typing)..."`
  - `"Captured SELECT_CALENDAR_DATE: 2026-11-15"`

---

## 5. Extension-to-Backend Protocol Upgrades

Recorded actions are transmitted via the existing WebSocket / HTTP bridge (`RecordedStepItem`):

```typescript
export interface RecordedStepItem {
  id: string;
  stepIndex: number;
  actionType:
    | 'CLICK'
    | 'SET_TEXT'
    // ... Existing actions ...
    | 'SET_CONTENTEDITABLE_TEXT'
    | 'FORMAT_RICH_TEXT'
    | 'SELECT_COMBOBOX_OPTION'
    | 'SELECT_CALENDAR_DATE'
    | 'SET_SLIDER_VALUE'
    | 'INTERACT_TABLE_CELL'
    | 'EXPAND_TREE_NODE'
    | 'SELECT_TREE_NODE'
    | 'SCROLL_TO_VIRTUAL_ITEM';
  objectId?: string;
  objectName?: string;
  locatorCandidates: LocatorCandidate[];
  parameters: Record<string, unknown>;
  timestamp: number;
  frameContext?: {
    isInsideFrame: boolean;
    frameUrl?: string;
    frameIndex?: number;
  };
  shadowContext?: {
    isInsideShadowDom: boolean;
    hostSelector?: string;
  };
}
```

The backend `WebRecorderSessionService.java` directly ingests this payload and persists standard `TestStep` entities without transformation, preserving 100% contract alignment.
