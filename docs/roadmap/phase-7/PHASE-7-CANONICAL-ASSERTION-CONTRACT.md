# OpenAutomate — Phase 7: Assertions and Verification Framework
## Document 2: Canonical Assertion Contract Specification (Reconciled)

**Document ID**: `OA-AUDIT-2026-PHASE-7-DOC-002-REV2`  
**Phase**: Phase 7 — Assertions and Verification Framework  
**Stage**: Stage A (Deep Architecture Audit, Canonical Contract Definition & Implementation Planning)  
**Status**: Authoritative Canonical Contract Specification (Reconciled)  
**Engineering Policy**: STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK

---

## 1. Architectural Philosophy & Canonical Design Principles

The Phase 7 Assertion Framework adheres to six foundational principles:

1. **Point-in-Time Determinism**: An assertion evaluates the browser and DOM state at the exact moment of execution. It does not poll, wait for timeouts, or retry. If synchronization is needed, test authors prepend explicit Phase 6 wait actions.
2. **Deterministic Target Resolution**: Single-element assertions (`VERIFY_ELEMENT_VISIBLE`, `VERIFY_TEXT`, `VERIFY_ATTRIBUTE`, etc.) require unambiguous target resolution (`requireUnique = true`). Using `.first()` or `.last()` to conceal multiple DOM matches is strictly prohibited.
3. **Explicit Collection Assertions**: Assertions evaluating counts or multiple elements operate on collections via `VERIFY_ELEMENT_COUNT` with `requireUnique = false`.
4. **Normalized Comparison Modes**: Rather than multiplying ActionTypes for every comparison combination (e.g., `VERIFY_TEXT_CONTAINS`, `VERIFY_TEXT_EQUALS`, `VERIFY_TEXT_NOT_CONTAINS`, `VERIFY_TEXT_MATCHES_REGEX`), text, attribute, URL, title, and count assertions employ standardized `comparisonMode` parameters.
5. **Typed Diagnostics**: Every assertion evaluation produces a structured `AssertionResult` carrying typed expected vs actual values, evaluation duration, comparison mode, target locator diagnostics, and failure codes.
6. **Zero Leakage Security**: Sensitive values (passwords, tokens, secrets) are redacted across all result layers, logs, database entities, and reports.

---

## 2. Canonical ActionType Inventory

The canonical OpenAutomate assertion suite consists of **seventeen (17) orthogonal ActionTypes** organized into four functional categories:

```mermaid
mindmap
  root((Canonical Assertion Suite - 17 Actions))
    Existence & Visibility (4)
      VERIFY_ELEMENT_PRESENT
      VERIFY_ELEMENT_NOT_PRESENT
      VERIFY_ELEMENT_VISIBLE
      VERIFY_ELEMENT_NOT_VISIBLE
    Element State & Form Controls (7)
      VERIFY_ELEMENT_ENABLED
      VERIFY_ELEMENT_DISABLED
      VERIFY_CHECKED
      VERIFY_NOT_CHECKED
      VERIFY_RADIO_SELECTED
      VERIFY_RADIO_NOT_SELECTED
      VERIFY_SELECTED_OPTION
    Content & Properties (4)
      VERIFY_TEXT
      VERIFY_ATTRIBUTE
      VERIFY_INPUT_VALUE
      VERIFY_ELEMENT_COUNT
    Page & Navigation (2)
      VERIFY_PAGE_TITLE
      VERIFY_URL
```

### 2.1 Complete Capability & Parameter Contract Matrix (17 Actions)

| # | ActionType | Target Scope | Required Object | Parameters & Types | Default Values | Evaluator Class |
|---|---|---|:---:|---|---|---|
| 1 | `VERIFY_ELEMENT_PRESENT` | Element | YES | None | N/A | `ElementExistenceAssertion` |
| 2 | `VERIFY_ELEMENT_NOT_PRESENT` | Element Collection | YES | None | N/A | `ElementExistenceAssertion` |
| 3 | `VERIFY_ELEMENT_VISIBLE` | Element | YES | None | N/A | `ElementVisibilityAssertion` |
| 4 | `VERIFY_ELEMENT_NOT_VISIBLE` | Element | YES | None | N/A | `ElementVisibilityAssertion` |
| 5 | `VERIFY_ELEMENT_ENABLED` | Element | YES | None | N/A | `ElementStateAssertion` |
| 6 | `VERIFY_ELEMENT_DISABLED` | Element | YES | None | N/A | `ElementStateAssertion` |
| 7 | `VERIFY_CHECKED` | Element | YES | None | N/A | `ElementStateAssertion` |
| 8 | `VERIFY_NOT_CHECKED` | Element | YES | None | N/A | `ElementStateAssertion` |
| 9 | `VERIFY_RADIO_SELECTED` | Element | YES | None | N/A | `ElementStateAssertion` |
| 10 | `VERIFY_RADIO_NOT_SELECTED`| Element | YES | None | N/A | `ElementStateAssertion` |
| 11 | `VERIFY_SELECTED_OPTION` | Native `<select>` | YES | `expectedValue: String`<br>`expectedLabel: String`<br>`expectedValues: List<String>`<br>`expectedLabels: List<String>`<br>`matchExactOrder: Boolean` | `matchExactOrder: false` | `ElementSelectAssertion` |
| 12 | `VERIFY_TEXT` | Element | YES | `expectedText: String` (req)<br>`comparisonMode: Enum`<br>`textSource: Enum`<br>`ignoreCase: Boolean`<br>`trimWhitespace: Boolean` | `comparisonMode: CONTAINS`<br>`textSource: INNER_TEXT`<br>`ignoreCase: false`<br>`trimWhitespace: true` | `ElementTextAssertion` |
| 13 | `VERIFY_ATTRIBUTE` | Element | YES | `attributeName: String` (req)<br>`expectedValue: String`<br>`comparisonMode: Enum`<br>`ignoreCase: Boolean` | `comparisonMode: EQUALS`<br>`ignoreCase: false` | `ElementAttributeAssertion` |
| 14 | `VERIFY_INPUT_VALUE` | Input/Textarea | YES | `expectedValue: String` (req)<br>`comparisonMode: Enum`<br>`ignoreCase: Boolean`<br>`trimWhitespace: Boolean` | `comparisonMode: EQUALS`<br>`ignoreCase: false`<br>`trimWhitespace: true` | `ElementInputValueAssertion` |
| 15 | `VERIFY_ELEMENT_COUNT` | Element Collection | YES | `expectedCount: Integer` (req, >=0)<br>`comparisonMode: Enum` | `comparisonMode: EQUALS` | `ElementCountAssertion` |
| 16 | `VERIFY_PAGE_TITLE` | Page | **NO** | `expectedTitle: String` (req)<br>`comparisonMode: Enum`<br>`ignoreCase: Boolean`<br>`trimWhitespace: Boolean` | `comparisonMode: EQUALS`<br>`ignoreCase: false`<br>`trimWhitespace: true` | `PageTitleAssertion` |
| 17 | `VERIFY_URL` | Page | **NO** | `expectedUrl: String` (req)<br>`comparisonMode: Enum`<br>`ignoreCase: Boolean`<br>`normalize: Boolean` | `comparisonMode: EQUALS`<br>`ignoreCase: false`<br>`normalize: true` | `PageUrlAssertion` |

---

## 3. Detailed Category Semantics & Pass/Fail Rules

### 3.1 Point-in-Time Immediate Evaluation Behavior per Playwright Operation

To enforce strict point-in-time evaluation without introducing hidden auto-waits, each Playwright operation is invoked with explicit zero-timeout semantics:

1. **Locator Counting (`VERIFY_ELEMENT_COUNT`, `VERIFY_ELEMENT_PRESENT`, `VERIFY_ELEMENT_NOT_PRESENT`)**:
   - `locator.count()`: Playwright's `count()` evaluates the immediate DOM snapshot and returns an integer instantaneously without auto-waiting.
2. **Visibility Inspection (`VERIFY_ELEMENT_VISIBLE`, `VERIFY_ELEMENT_NOT_VISIBLE`)**:
   - `locator.isVisible()`: In Playwright Java, `isVisible()` executes synchronously against the immediate DOM state and returns a `boolean` without auto-waiting.
3. **Text Content Extraction (`VERIFY_TEXT`)**:
   - Visible Text: `locator.innerText(new Locator.InnerTextOptions().setTimeout(0))`
   - DOM Text: `locator.textContent(new Locator.TextContentOptions().setTimeout(0))`
   - Point-in-time guarantee: Passing `setTimeout(0)` forces Playwright to read the property immediately without entering its standard 30-second actionability wait loop.
4. **Attribute Extraction (`VERIFY_ATTRIBUTE`)**:
   - `locator.getAttribute(attributeName, new Locator.GetAttributeOptions().setTimeout(0))`
5. **Input Value Extraction (`VERIFY_INPUT_VALUE`)**:
   - `locator.inputValue(new Locator.InputValueOptions().setTimeout(0))`
6. **Checkbox & Radio State Inspection (`VERIFY_CHECKED`, `VERIFY_NOT_CHECKED`, `VERIFY_RADIO_SELECTED`, `VERIFY_RADIO_NOT_SELECTED`)**:
   - Strict separation between native and ARIA controls (NO blind OR combination):
     - **Native HTML Controls (`<input type="checkbox">`, `<input type="radio">`)**: Evaluates the native DOM property `HTMLInputElement.checked` as authoritative.
     - **Custom ARIA Controls (`role="checkbox"`, `role="switch"`, `role="radio"`, `role="menuitemcheckbox"`, `role="menuitemradio"`)**: Evaluates `aria-checked` attribute (`"true"` vs `"false"`/`"mixed"`).
     - **Incompatible Targets (non-toggle elements)**: Throws `ASSERTION_TARGET_INVALID` resulting in `StepExecutionStatus.ERROR` (Category `INVALID_TARGET_ELEMENT`). Non-toggle elements cannot be verified for checked state.
7. **Interactive Element State (`VERIFY_ELEMENT_ENABLED`, `VERIFY_ELEMENT_DISABLED`)**:
   - `locator.isEnabled(new Locator.IsEnabledOptions().setTimeout(0))` and `locator.isDisabled(new Locator.IsDisabledOptions().setTimeout(0))`
8. **Select Option Inspection (`VERIFY_SELECTED_OPTION`)**:
   - Evaluated synchronously via JavaScript on native `<select>` element:
     `locator.evaluate("el => Array.from(el.selectedOptions).map(opt => ({ value: opt.value, label: opt.text.trim() }))")`
9. **Page Navigation State (`VERIFY_PAGE_TITLE`, `VERIFY_URL`)**:
   - `page.title()` and `page.url()`: Synchronous, instantaneous in-memory properties of the active Playwright `Page`.

---

### 3.2 Action-Specific Cardinality & Locator Resolution Matrix (All 17 Actions)

Assertions resolve locators via `buildScopedLocator` without forcing DOM presence checks before evaluation. The evaluator then applies the normative action-specific cardinality rules:

| # | ActionType | Zero Matches (`count == 0`) | Exactly One Match (`count == 1`) | Multiple Matches (`count > 1`) |
|---|---|---|---|---|
| 1 | `VERIFY_ELEMENT_PRESENT` | **FAILED** (`ASSERTION_PRESENCE_MISMATCH`) | **PASSED** | **ERROR** (`LOCATOR_AMBIGUOUS`) |
| 2 | `VERIFY_ELEMENT_NOT_PRESENT` | **PASSED** (collection absent) | **FAILED** (`ASSERTION_PRESENCE_MISMATCH`) | **FAILED** (`ASSERTION_PRESENCE_MISMATCH`) *(Multiple matches prove presence; not ambiguity)* |
| 3 | `VERIFY_ELEMENT_VISIBLE` | **FAILED** (`ASSERTION_VISIBILITY_MISMATCH`, actual: not in DOM) | Evaluate `isVisible()`: `true` -> **PASSED**, `false` -> **FAILED** (`ASSERTION_VISIBILITY_MISMATCH`, in DOM but hidden) | **ERROR** (`LOCATOR_AMBIGUOUS`) |
| 4 | `VERIFY_ELEMENT_NOT_VISIBLE` | **PASSED** (absent from DOM, therefore hidden) | Evaluate `isVisible()`: `false` -> **PASSED** (in DOM but hidden), `true` -> **FAILED** (`ASSERTION_VISIBILITY_MISMATCH`, visible) | **ERROR** (`LOCATOR_AMBIGUOUS`) *(Cannot verify intended target is hidden if selector is ambiguous)* |
| 5 | `VERIFY_ELEMENT_ENABLED` | **ERROR** (`ASSERTION_TARGET_NOT_FOUND`) | Evaluate `isEnabled()`: `true` -> **PASSED**, `false` -> **FAILED** (`ASSERTION_STATE_MISMATCH`) | **ERROR** (`LOCATOR_AMBIGUOUS`) |
| 6 | `VERIFY_ELEMENT_DISABLED` | **ERROR** (`ASSERTION_TARGET_NOT_FOUND`) | Evaluate `isDisabled()`: `true` -> **PASSED**, `false` -> **FAILED** (`ASSERTION_STATE_MISMATCH`) | **ERROR** (`LOCATOR_AMBIGUOUS`) |
| 7 | `VERIFY_CHECKED` | **ERROR** (`ASSERTION_TARGET_NOT_FOUND`) | Native: `el.checked`<br>ARIA: `aria-checked="true"`<br>Checked -> **PASSED**; Unchecked/Mixed -> **FAILED** (`ASSERTION_STATE_MISMATCH`); Incompatible target -> **ERROR** (`ASSERTION_TARGET_INVALID`) | **ERROR** (`LOCATOR_AMBIGUOUS`) |
| 8 | `VERIFY_NOT_CHECKED` | **ERROR** (`ASSERTION_TARGET_NOT_FOUND`) | Native: `!el.checked`<br>ARIA: `aria-checked="false"`<br>Unchecked -> **PASSED**; Checked/Mixed -> **FAILED** (`ASSERTION_STATE_MISMATCH`); Incompatible target -> **ERROR** (`ASSERTION_TARGET_INVALID`) | **ERROR** (`LOCATOR_AMBIGUOUS`) |
| 9 | `VERIFY_RADIO_SELECTED` | **ERROR** (`ASSERTION_TARGET_NOT_FOUND`) | Native: `el.checked`<br>ARIA: `aria-checked="true"`<br>Selected -> **PASSED**; Unselected -> **FAILED** (`ASSERTION_STATE_MISMATCH`); Incompatible target -> **ERROR** (`ASSERTION_TARGET_INVALID`) | **ERROR** (`LOCATOR_AMBIGUOUS`) |
| 10 | `VERIFY_RADIO_NOT_SELECTED`| **ERROR** (`ASSERTION_TARGET_NOT_FOUND`) | Native: `!el.checked`<br>ARIA: `aria-checked="false"`<br>Unselected -> **PASSED**; Selected -> **FAILED** (`ASSERTION_STATE_MISMATCH`); Incompatible target -> **ERROR** (`ASSERTION_TARGET_INVALID`) | **ERROR** (`LOCATOR_AMBIGUOUS`) |
| 11 | `VERIFY_SELECTED_OPTION` | **ERROR** (`ASSERTION_TARGET_NOT_FOUND`) | Evaluate selected options against expected value/labels: match -> **PASSED**, mismatch -> **FAILED** (`ASSERTION_SELECT_OPTION_MISMATCH`) | **ERROR** (`LOCATOR_AMBIGUOUS`) |
| 12 | `VERIFY_TEXT` | **ERROR** (`ASSERTION_TARGET_NOT_FOUND`) | Extract text point-in-time and compare: match -> **PASSED**, mismatch -> **FAILED** (`ASSERTION_TEXT_MISMATCH`) | **ERROR** (`LOCATOR_AMBIGUOUS`) |
| 13 | `VERIFY_ATTRIBUTE` | **ERROR** (`ASSERTION_TARGET_NOT_FOUND`) | Extract attribute point-in-time and compare: match -> **PASSED**, mismatch -> **FAILED** (`ASSERTION_ATTRIBUTE_MISMATCH`) | **ERROR** (`LOCATOR_AMBIGUOUS`) |
| 14 | `VERIFY_INPUT_VALUE` | **ERROR** (`ASSERTION_TARGET_NOT_FOUND`) | Extract input value point-in-time and compare: match -> **PASSED**, mismatch -> **FAILED** (`ASSERTION_INPUT_VALUE_MISMATCH`) | **ERROR** (`LOCATOR_AMBIGUOUS`) |
| 15 | `VERIFY_ELEMENT_COUNT` | Compare `0` with `expectedCount` via `comparisonMode`: match -> **PASSED**, mismatch -> **FAILED** (`ASSERTION_COUNT_MISMATCH`) | Compare `1` with `expectedCount` via `comparisonMode`: match -> **PASSED**, mismatch -> **FAILED** (`ASSERTION_COUNT_MISMATCH`) | Compare `N` with `expectedCount` via `comparisonMode`: match -> **PASSED**, mismatch -> **FAILED** (`ASSERTION_COUNT_MISMATCH`) |
| 16 | `VERIFY_PAGE_TITLE` | N/A (Target-less) | N/A (Target-less) | Evaluate `page.title()`: match -> **PASSED**, mismatch -> **FAILED** (`ASSERTION_TITLE_MISMATCH`) |
| 17 | `VERIFY_URL` | N/A (Target-less) | N/A (Target-less) | Evaluate `page.url()`: match -> **PASSED**, mismatch -> **FAILED** (`ASSERTION_URL_MISMATCH`) |

---

### 3.3 Text Assertions (`VERIFY_TEXT`)

The canonical `VERIFY_TEXT` unifies text verification into a single, parameter-driven contract:
- Parameters:
  - `expectedText` (String, required)
  - `comparisonMode` (Enum, default `CONTAINS`): `CONTAINS`, `EQUALS`, `NOT_CONTAINS`, `MATCHES_REGEX`
  - `textSource` (Enum, default `INNER_TEXT`): `INNER_TEXT` (visible text), `TEXT_CONTENT` (DOM text)
  - `ignoreCase` (Boolean, default `false`)
  - `trimWhitespace` (Boolean, default `true`)

---

### 3.4 Attribute Assertions (`VERIFY_ATTRIBUTE`)
- Parameters: `attributeName` (req), `expectedValue`, `comparisonMode` (`EQUALS`, `CONTAINS`, `NOT_CONTAINS`, `EXISTS`, `ABSENT`, `MATCHES_REGEX`), `ignoreCase`.

### 3.5 Input Value Assertions (`VERIFY_INPUT_VALUE`)
- Parameters: `expectedValue` (req), `comparisonMode` (`EQUALS`, `CONTAINS`, `NOT_CONTAINS`, `MATCHES_REGEX`), `ignoreCase`, `trimWhitespace`.

### 3.6 Element Count Assertions (`VERIFY_ELEMENT_COUNT`)
- Parameters: `expectedCount` (req, integer >= 0), `comparisonMode` (`EQUALS`, `GREATER_THAN`, `LESS_THAN`, `AT_LEAST`, `AT_MOST`). Operates on collections (`requireUnique = false`).

### 3.7 Page Title & URL Assertions
- `VERIFY_PAGE_TITLE`: `expectedTitle` (req), `comparisonMode`, `ignoreCase`.
- `VERIFY_URL`: `expectedUrl` (req), `comparisonMode`, `normalize`, `ignoreCase`.

---

## 4. Elimination of Obsolete Actions

Following the **STRICT NO BACKWARD COMPATIBILITY** policy:
- Obsolete `VERIFY_TEXT_EQUALS` is removed and replaced by `VERIFY_TEXT` with `comparisonMode: EQUALS`.
- Redundant actions (`VERIFY_TEXT_NOT_CONTAINS`, `VERIFY_URL_EQUALS`, `VERIFY_URL_CONTAINS`) are replaced by parameterized `comparisonMode`.
