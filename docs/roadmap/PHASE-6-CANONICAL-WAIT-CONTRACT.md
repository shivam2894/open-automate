# OpenAutomate Phase 6 — Canonical Wait Contract
## Declarative Action Specifications, Execution Semantics, and Parameter Contracts (Reconciled Baseline)

**Document ID:** `OA-CONTRACT-2026-PHASE-6-WAIT-SPEC-REV2`  
**Date:** November 19, 2026  
**Status:** Authoritative Reconciled Engineering Contract  
**Policy:** STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK  

---

## 1. Architectural Philosophy and Design Principles

1. **Condition-Based, Not Delay-Based:**  
   OpenAutomate test steps synchronize on observable browser conditions (DOM state, visibility, attributes, navigation, URL, network responses, and application readiness). Arbitrary fixed sleeps (`Thread.sleep`, `page.waitForTimeout`) are strictly prohibited in test definitions and production execution paths.
2. **Orthogonal, Non-Overlapping Action Set:**  
   Instead of creating dozens of redundant actions, conditions are consolidated into 13 canonical actions configured with explicit, type-safe parameters.
3. **Separation of Locator Construction and Condition Evaluation:**  
   Locator construction uses Object Repository strategy priority and frame scoping without requiring the target element to exist. Condition evaluation against the matching set enforces precise semantics for zero, one, or multiple matches.
4. **Playwright Native Visibility Semantics:**  
   Visibility conditions adhere strictly to Playwright's native visibility definition (non-empty bounding box, not `display: none`, not `visibility: hidden`). Opacity zero alone does not make an element non-visible in native Playwright.
5. **Frame-Aware Execution:**  
   All element-based waits fully integrate with Phase 5 frame resolution (`ACTIVE_FRAME_SCOPE` and `EXPLICIT_FRAME_ANCESTRY`). If an element wait targets an iframe, condition evaluation is confined strictly to that frame scope. Frame detachment during evaluation yields `WAIT_FRAME_DETACHED`.
6. **Unified Monotonic Timeout Budget:**  
   Every wait step operates under a single shared monotonic deadline derived from `System.nanoTime()`. Sub-operations (such as locator resolution and condition polling) share the remaining budget. Sub-operations never reset the clock.

---

## 2. The 13 Canonical Wait Actions Overview

| Category | Action Name | Requires Object | Primary Parameter | Default Timeout | Coordinated Trigger Support |
|:---|:---|:---:|:---|:---:|:---:|
| **Element State** | `WAIT_FOR_ELEMENT_VISIBLE` | Yes | Target Object | 10,000 ms | No |
| **Element State** | `WAIT_FOR_ELEMENT_HIDDEN` | Yes | Target Object | 10,000 ms | No |
| **Element State** | `WAIT_FOR_ELEMENT_PRESENT` | Yes | Target Object | 10,000 ms | No |
| **Element State** | `WAIT_FOR_ELEMENT_ABSENT` | Yes | Target Object | 10,000 ms | No |
| **Element State** | `WAIT_FOR_ELEMENT_ENABLED` | Yes | Target Object | 10,000 ms | No |
| **Element State** | `WAIT_FOR_ELEMENT_DISABLED` | Yes | Target Object | 10,000 ms | No |
| **Element State** | `WAIT_FOR_ELEMENT_STABLE` | Yes | Target Object | 10,000 ms | No |
| **Content & Attribute** | `WAIT_FOR_TEXT` | Yes | `expectedText` | 10,000 ms | No |
| **Content & Attribute** | `WAIT_FOR_ATTRIBUTE` | Yes | `attributeName` | 10,000 ms | No |
| **Navigation & Readiness** | `WAIT_FOR_URL` | No | `url` | 15,000 ms | No |
| **Navigation & Readiness** | `WAIT_FOR_PAGE_READINESS` | No | `state` | 30,000 ms | No |
| **JavaScript State** | `WAIT_FOR_FUNCTION` | No | `predicate` | 10,000 ms | No |
| **Network Synchronization**| `WAIT_FOR_NETWORK_RESPONSE` | Optional | `urlPattern` | 15,000 ms | Yes (Optional trigger `objectId`) |

---

## 3. Matching-Set Semantics for Element Conditions

| Wait Condition | Zero Matches in DOM | Exactly One Match | Multiple Matches |
|:---|:---|:---|:---|
| **`PRESENT`** | Continue waiting | **Success** | **Ambiguous** (fail with `WAIT_TARGET_AMBIGUOUS`) |
| **`ABSENT`** | **Success** | Continue waiting | Continue waiting |
| **`VISIBLE`** | Continue waiting | Evaluate native Playwright visibility | **Ambiguous** (fail with `WAIT_TARGET_AMBIGUOUS`) |
| **`HIDDEN`** | **Success** | Evaluate native Playwright hidden state | Continue waiting until *all* matching elements are hidden/absent |
| **`ENABLED`** | Continue waiting | Evaluate enabled state (`!disabled && aria-disabled != 'true'`) | **Ambiguous** (fail with `WAIT_TARGET_AMBIGUOUS`) |
| **`DISABLED`** | Continue waiting | Evaluate disabled state (`disabled \|\| aria-disabled == 'true'`) | **Ambiguous** (fail with `WAIT_TARGET_AMBIGUOUS`) |
| **`STABLE`** | Continue waiting | Evaluate geometry stability (bounding box) | **Ambiguous** (fail with `WAIT_TARGET_AMBIGUOUS`) |
| **`TEXT`** | Continue waiting | Evaluate innerText against expected value | **Ambiguous** (fail with `WAIT_TARGET_AMBIGUOUS`) |
| **`ATTRIBUTE`** | Continue waiting | Evaluate attribute presence/value/absence | **Ambiguous** (fail with `WAIT_TARGET_AMBIGUOUS`) |

*Rule against `.first()` masking:* The wait engine evaluates the matching set as a whole. It never blindly calls `.first()` to mask locator ambiguity.

---

## 4. Canonical Action Specifications

---

### Action 1: `WAIT_FOR_ELEMENT_VISIBLE`
- **Purpose:** Waits until exactly one matching element is attached to DOM and satisfies Playwright's native visibility definition (non-empty bounding box, not `display: none`, not `visibility: hidden`).
- **Target Object:** Required.
- **Parameters:** `timeoutMs` (Optional Integer, default 10000).
- **Semantics:** If 0 matches, continues waiting. If 1 match, verifies visible. If >1 matches, fails immediately with `WAIT_TARGET_AMBIGUOUS`.

---

### Action 2: `WAIT_FOR_ELEMENT_HIDDEN`
- **Purpose:** Waits until matching elements are either detached from DOM or non-visible (CSS `display: none`, `visibility: hidden`, or zero bounding box).
- **Target Object:** Required.
- **Parameters:** `timeoutMs` (Optional Integer, default 10000).
- **Semantics:** If 0 matches, succeeds immediately. If 1 match, succeeds when hidden. If >1 matches, succeeds only when all matching elements are hidden.

---

### Action 3: `WAIT_FOR_ELEMENT_PRESENT`
- **Purpose:** Waits until exactly one matching element is attached to the DOM (regardless of visibility).
- **Target Object:** Required.
- **Parameters:** `timeoutMs` (Optional Integer, default 10000).
- **Semantics:** Awaits `WaitForSelectorState.ATTACHED`. Requires `count() == 1`.

---

### Action 4: `WAIT_FOR_ELEMENT_ABSENT`
- **Purpose:** Waits until the matching set has 0 elements in the DOM tree.
- **Target Object:** Required.
- **Parameters:** `timeoutMs` (Optional Integer, default 10000).
- **Semantics:** Awaits `WaitForSelectorState.DETACHED` (`count() == 0`). If already 0 matches, succeeds immediately.

---

### Action 5: `WAIT_FOR_ELEMENT_ENABLED`
- **Purpose:** Waits until exactly one matching element is visible and enabled (`!disabled` and `aria-disabled != "true"`).
- **Target Object:** Required.
- **Parameters:** `timeoutMs` (Optional Integer, default 10000).

---

### Action 6: `WAIT_FOR_ELEMENT_DISABLED`
- **Purpose:** Waits until exactly one matching element is disabled (has `disabled` attribute or `aria-disabled == "true"`).
- **Target Object:** Required.
- **Parameters:** `timeoutMs` (Optional Integer, default 10000).

---

### Action 7: `WAIT_FOR_ELEMENT_STABLE`
- **Purpose:** Waits until exactly one matching element is visible and its geometry `(x, y, width, height)` remains strictly unchanged across consecutive checks separated by `stabilityWindowMs`.
- **Target Object:** Required.
- **Parameters:**
  - `stabilityWindowMs` (Optional Integer, default 200ms, min 50ms, max 1000ms).
  - `timeoutMs` (Optional Integer, default 10000ms).

---

### Action 8: `WAIT_FOR_TEXT`
- **Purpose:** Waits until the unique target element's text matches the expected text condition.
- **Target Object:** Required.
- **Parameters:**
  - `expectedText` (Required String).
  - `matchType` (Optional String: `"CONTAINS"` [default] or `"EQUALS"`).
  - `caseSensitive` (Optional Boolean, default `false`).
  - `trimWhitespace` (Optional Boolean, default `true`).
  - `timeoutMs` (Optional Integer, default 10000ms).

---

### Action 9: `WAIT_FOR_ATTRIBUTE`
- **Purpose:** Waits until a DOM attribute exists, equals a value, contains a substring, or is removed.
- **Target Object:** Required.
- **Parameters:**
  - `attributeName` (Required String).
  - `expectedValue` (Optional String).
  - `matchType` (Optional String: `"EQUALS"` [default], `"CONTAINS"`, or `"ABSENT"`).
  - `caseSensitive` (Optional Boolean, default `false`).
  - `timeoutMs` (Optional Integer, default 10000ms).

---

### Action 10: `WAIT_FOR_URL`
- **Purpose:** Waits until page URL matches the target URL, substring, or regex. Fully supports client-side SPA routing (`pushState`, `replaceState`, hash changes).
- **Target Object:** None (`requiresObject() == false`).
- **Parameters:**
  - `url` (Required String).
  - `matchType` (Optional String: `"CONTAINS"` [default], `"EQUALS"`, or `"REGEX"`).
  - `timeoutMs` (Optional Integer, default 15000ms).

---

### Action 11: `WAIT_FOR_PAGE_READINESS`
- **Purpose:** Waits until page reaches browser lifecycle load state: `DOMCONTENTLOADED` (default), `LOAD`, or `NETWORKIDLE` (with documented caveats).
- **Target Object:** None (`requiresObject() == false`).
- **Parameters:**
  - `state` (Optional String: `"DOMCONTENTLOADED"` [default], `"LOAD"`, `"NETWORKIDLE"`).
  - `timeoutMs` (Optional Integer, default 30000ms).

---

### Action 12: `WAIT_FOR_FUNCTION`
- **Purpose:** Waits until a safe JavaScript boolean predicate evaluates to truthy in page context.
- **Target Object:** None (`requiresObject() == false`).
- **Parameters:**
  - `predicate` (Required String, e.g. `"() => window.appReady === true"`).
  - `pollingIntervalMs` (Optional Integer, default 100ms, bounds: 25ms - 2000ms).
  - `timeoutMs` (Optional Integer, default 10000ms).
- **Security & Validation Contract:**
  1. Predicate must not be blank and must not exceed 2048 characters.
  2. Evaluated strictly in page context via `page.waitForFunction(...)`.
  3. No access to JVM or worker host environment. Page navigation during evaluation raises structured `WAIT_NAVIGATION_INTERRUPTED`.

---

### Action 13: `WAIT_FOR_NETWORK_RESPONSE`
- **Purpose:** Synchronizes on an HTTP response matching URL pattern, HTTP method, and status code.
- **Target Object:** Optional (`requiresObject() == false`).
- **Parameters:**
  - `urlPattern` (Required String glob or regex, e.g. `"/api/orders*"`).
  - `httpMethod` (Optional String, e.g. `"POST"`).
  - `expectedStatus` (Optional Integer, e.g. 200).
  - `timeoutMs` (Optional Integer, default 15000ms).
- **Event-Ordering Contract (Use Case A vs Use Case B):**
  1. **Coordinated Trigger-and-Wait (Use Case B):** When `step.getObjectId()` is specified, the step arms the response listener *before* clicking the trigger element:
     ```java
     page.waitForResponse(predicate, options, () -> triggerLocator.click());
     ```
     This eliminates race conditions where fast API responses complete before a standalone wait step begins.
  2. **Standalone Response Wait (Use Case A):** When `step.getObjectId()` is omitted, the step listens for responses arriving during its execution window:
     ```java
     page.waitForResponse(predicate, options, () -> {});
     ```
  3. **Guaranteed Cleanup:** The listener is guaranteed to unhook upon response receipt, timeout, or cancellation.
