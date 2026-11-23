# OpenAutomate — Phase 7: Assertions and Verification Framework
## Document 6: Frontend Test Authoring & Recorder Integration Design (Reconciled)

**Document ID**: `OA-AUDIT-2026-PHASE-7-DOC-006-REV2`  
**Phase**: Phase 7 — Assertions and Verification Framework  
**Stage**: Stage A (Deep Architecture Audit, Canonical Contract Definition & Implementation Planning)  
**Status**: Authoritative Frontend & Recorder Specification (Reconciled)  
**Engineering Policy**: STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK

---

## 1. Frontend Test Authoring Experience (`TestCaseEditor.tsx`)

The React-based Test Case Editor (`frontend/src/components/tests/TestCaseEditor.tsx`) provides the authoring surface for test cases. In Phase 7, the editor's Action selector and dynamic parameter form subsystem are updated to support the canonical 17 assertion actions.

### 1.1 Action Selector Organization (17 Actions)

The `<optgroup label="Assertion & Verification">` dropdown in `TestCaseEditor.tsx` exposes all 17 canonical actions:

```html
<optgroup label="Assertion & Verification">
  <!-- Existence & Visibility (4) -->
  <option value="VERIFY_ELEMENT_PRESENT">Verify Element Present (in DOM)</option>
  <option value="VERIFY_ELEMENT_NOT_PRESENT">Verify Element Not Present (absent from DOM)</option>
  <option value="VERIFY_ELEMENT_VISIBLE">Verify Element Visible (Rendered)</option>
  <option value="VERIFY_ELEMENT_NOT_VISIBLE">Verify Element Not Visible (Hidden or absent)</option>

  <!-- Element State & Form Controls (7) -->
  <option value="VERIFY_ELEMENT_ENABLED">Verify Element Enabled</option>
  <option value="VERIFY_ELEMENT_DISABLED">Verify Element Disabled</option>
  <option value="VERIFY_CHECKED">Verify Checked</option>
  <option value="VERIFY_NOT_CHECKED">Verify Not Checked</option>
  <option value="VERIFY_RADIO_SELECTED">Verify Radio Selected</option>
  <option value="VERIFY_RADIO_NOT_SELECTED">Verify Radio Not Selected</option>
  <option value="VERIFY_SELECTED_OPTION">Verify Selected Option(s)</option>

  <!-- Content & Attributes (4) -->
  <option value="VERIFY_TEXT">Verify Text Content</option>
  <option value="VERIFY_ATTRIBUTE">Verify Attribute</option>
  <option value="VERIFY_INPUT_VALUE">Verify Form Input Value</option>
  <option value="VERIFY_ELEMENT_COUNT">Verify Element Count</option>

  <!-- Page & Navigation (2) -->
  <option value="VERIFY_PAGE_TITLE">Verify Page Title</option>
  <option value="VERIFY_URL">Verify Page URL</option>
</optgroup>
```

*Note: Obsolete `VERIFY_TEXT_EQUALS` is removed.*

---

### 1.2 Dynamic Parameter Forms Specification

- **`VERIFY_TEXT`**: Inputs for `expectedText` (required), `comparisonMode` (`CONTAINS`, `EQUALS`, `NOT_CONTAINS`, `MATCHES_REGEX`), `textSource` (`INNER_TEXT`, `TEXT_CONTENT`), `ignoreCase`, and `trimWhitespace`.
- **`VERIFY_ATTRIBUTE`**: Inputs for `attributeName` (required), `comparisonMode` (`EQUALS`, `CONTAINS`, `NOT_CONTAINS`, `EXISTS`, `ABSENT`, `MATCHES_REGEX`), `expectedValue` (disabled if `EXISTS` or `ABSENT`), and `ignoreCase`.
- **`VERIFY_INPUT_VALUE`**: Inputs for `expectedValue` (required), `comparisonMode`, `ignoreCase`, and `trimWhitespace`.
- **`VERIFY_ELEMENT_COUNT`**: Inputs for `expectedCount` (number, min 0, required) and `comparisonMode` (`EQUALS`, `AT_LEAST`, `AT_MOST`, `GREATER_THAN`, `LESS_THAN`).
- **`VERIFY_PAGE_TITLE`**: Inputs for `expectedTitle` (required), `comparisonMode`, and `ignoreCase`.
- **`VERIFY_URL`**: Inputs for `expectedUrl` (required), `comparisonMode`, `normalize`, and `ignoreCase`.

---

### 1.3 Client-Side Form Validation

Before saving or initiating execution from `TestCaseEditor.tsx`:
- Missing required fields (`expectedText`, `attributeName`, `expectedCount`, `expectedTitle`, `expectedUrl`) display inline red validation errors.
- Numeric validation prevents negative counts on `VERIFY_ELEMENT_COUNT`.
- Mutually exclusive selection validation on `VERIFY_SELECTED_OPTION` prevents combining single-select and multi-select parameters.

---

### 1.4 Execution Live View & Report Failure Chips

In `ExecutionLiveModal.tsx` and execution report views:
- Assertion failures display a high-contrast chip modal rendering `expectedValue` vs `actualValue`, `diagnosticCode`, `framePath`, and `durationMs`.
- If the step is sensitive, values display `[REDACTED] 🔒` with an explanatory security tooltip.
- **Tempo Drill-Down Link**:
  - Renders a one-click drill-down link targeting `/grafana/explore` using the step's `trace_id`.
  - **Graceful Fallback**: If `trace_id` is blank or Grafana/Tempo is offline, the trace icon is cleanly hidden or disabled; execution results and failure details render without dependency on Grafana availability.

---

## 2. Web Recorder Integration (`WebRecorderSessionService`)

1. **Explicit Authoring Only**: Assertions are authored exclusively via explicit user intent (HUD / Object Spy assertion panel) calling `POST /api/v1/projects/{projectId}/recorder/sessions/{sessionId}/assertions`. Passive assertion injection on clicks is strictly prohibited.
2. **Debounce Flush**: When an assertion is added, `WebRecorderSessionService` flushes any pending text debounces to maintain exact operational ordering.
