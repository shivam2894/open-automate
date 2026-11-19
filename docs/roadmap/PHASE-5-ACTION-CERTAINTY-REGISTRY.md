# OpenAutomate — Canonical Action Certainty & Dispatch Registry
## Comprehensive Classification, Driver Boundaries & Idempotency Rules

**Document ID:** `OA-REGISTRY-2026-ACTION-CERTAINTY`  
**Authoritative Reference:** [ActionType.java](file:///Users/shivam/Desktop/open-automate/execution-core/src/main/java/com/openautomate/model/ActionType.java), [StepExecutor.java](file:///Users/shivam/Desktop/open-automate/execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java), [StepExecutorTest.java](file:///Users/shivam/Desktop/open-automate/execution-core/src/test/java/com/openautomate/service/execution/StepExecutorTest.java)  
**Version:** 2.0.0 (Action Certainty Hardening & Mode-Specific Idempotency Reconciled)  
**Date:** November 19, 2026  

---

## 1. Architectural Principles of Action Execution

### 1.1 Action Lifecycle Phases
Step execution in `StepExecutor` transitions through five formal, monotonic phases:
1. `PREPARING`: Parameter validation, session resolution, timeout calculation. Failures here produce `isUncertain: false` and are safe for automatic retry.
2. `RESOLVING`: Locator resolution against DOM (root, frame ancestry, or active frame scope). Exceptions here produce `isUncertain: false` (`LOCATOR_TIMEOUT`, `LOCATOR_RESOLUTION_FAILED`) and are safe for automatic retry.
3. `AWAITING_ACTIONABILITY`: Playwright pre-actionability checks (attached, visible, stable, enabled). Exceptions here produce `isUncertain: false`.
4. `DISPATCHED_IN_FLIGHT`: Entered **immediately prior to the driver dispatch call**. If an unhandled exception or navigation interruption occurs while in flight:
   - For **non-idempotent** operations (or mode-specific non-idempotent variations): `isUncertain: true`, and automatic retry is strictly **PROHIBITED**.
   - For **outcome-unknown** errors (`ACTION_INTERRUPTED_NAVIGATION`): `isUncertain: true`, and automatic retry is strictly **PROHIBITED**.
   - For **strictly idempotent** operations: `isUncertain: false` (safe to re-execute).
5. `COMPLETED`: Driver invocation returned successfully.

### 1.2 Taxonomy of Action Categories
- **Application-State Mutation**: Mutates data, form inputs, or triggers backend side effects in the target web application.
- **Browser Interaction**: Simulates user physical input (mouse movement, scroll, keys) without necessarily changing application data.
- **Execution-Context Mutation**: Changes the execution target or browsing scope within the automation engine (tabs, frames, dialogs).
- **Read-Only Verification**: Asserts element presence, text, or state without mutating the browser or application.

---

## 2. Canonical Action Certainty Matrix (All 36 ActionTypes)

| ActionType | Category | Playwright Driver Method | Default State Mutating? | Default Idempotent? | Execution Mode Nuance | Dispatch Boundary (`DISPATCHED_IN_FLIGHT`) | In-Flight Failure Uncertainty | Automatic Retry Allowed? |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `OPEN_URL` | Browser Interaction | `page.navigate(url)` | YES (History & Server Request) | **YES** (Target URL state) | GET is idempotent; interrupted navigation sets `uncertain: true` | Prior to `navigate()` | `false` (unless interrupted) | YES (conditional) |
| `CLICK` | App & Browser Mutation | `locator.click(options)` | YES | **NO** | May trigger transactions / submissions | Prior to `click()` | **`true`** | **NO** |
| `DOUBLE_CLICK` | App & Browser Mutation | `locator.dblclick(options)` | YES | **NO** | May trigger selection or submission | Prior to `dblclick()` | **`true`** | **NO** |
| `RIGHT_CLICK` | App & Browser Mutation | `locator.click(MouseButton.RIGHT)`| YES | **NO** | Spawns context menu | Prior to `click()` | **`true`** | **NO** |
| `HOVER` | Browser Interaction | `locator.hover(options)` | NO | **YES** | Cursor position is idempotent | Prior to `hover()` | `false` | YES |
| `DRAG_TO` | App & Browser Mutation | `locator.dragTo(target)` | YES | **NO** | Moves element position | Prior to `dragTo()` | **`true`** | **NO** |
| `SCROLL_PAGE` | Browser Interaction | `scrollBy` / `scrollTo` / `scrollIntoView` | NO (Viewport) | **NO** (Default relative) | `scrollBy` is cumulative (non-idempotent); `scrollTo` and `scrollIntoView` are idempotent | Prior to scroll call | **`true`** (relative) / `false` (absolute) | Mode-dependent |
| `SET_TEXT` | App-State Mutation | `locator.fill()` / `pressSequentially()`| YES | **YES** (Default fill) | `fill()` overwrites (idempotent); `append: true` / sequential delay is non-idempotent | Prior to dispatch | `false` (fill) / **`true`** (append/delay) | Mode-dependent |
| `CLEAR_TEXT` | App-State Mutation | `locator.clear()` | YES | **YES** | Empty state is idempotent | Prior to `clear()` | `false` | YES |
| `SELECT_OPTION`| App-State Mutation | `locator.selectOption(val)` | YES | **YES** | Final selected value is idempotent | Prior to `selectOption()` | `false` | YES |
| `SELECT_CUSTOM_OPTION`| App-State Mutation | Compound: Trigger `click()` + Option `click()` | YES | **NO** | Compound user clicks | Prior to trigger click | **`true`** | **NO** |
| `PRESS_KEY` | Browser Interaction | `page.keyboard().press(key)` | YES (Key events) | **NO** | Dispatches individual key events | Prior to `press()` | **`true`** | **NO** |
| `CHECK` | App-State Mutation | `locator.check(options)` | YES | **YES** (Ensures checked) | Idempotent final state | Prior to `check()` | `false` | YES |
| `UNCHECK` | App-State Mutation | `locator.uncheck(options)` | YES | **YES** (Ensures unchecked)| Idempotent final state | Prior to `uncheck()` | `false` | YES |
| `SET_CHECKED` | App-State Mutation | `locator.setChecked(bool)` | YES | **YES** (Sets exact state) | Idempotent final state | Prior to `setChecked()` | `false` | YES |
| `SELECT_RADIO` | App-State Mutation | `locator.check(options)` | YES | **YES** (Selects radio) | Idempotent final state | Prior to `check()` | `false` | YES |
| `SET_RANGE_VALUE` | App-State Mutation | `locator.fill(value)` / `evaluate` | YES | **YES** (Sets exact value)| Idempotent final state | Prior to value set | `false` | YES |
| `SET_COLOR` | App-State Mutation | `locator.fill(hex)` | YES | **YES** (Sets exact hex) | Idempotent final state | Prior to `fill()` | `false` | YES |
| `SET_DATE_TIME` | App-State Mutation | `locator.fill(isoString)` | YES | **YES** (Sets exact date)| Idempotent final state | Prior to `fill()` | `false` | YES |
| `UPLOAD_FILE` | App-State Mutation | `locator.setInputFiles(paths)` | YES | **NO** | In-flight I/O / file binding | Prior to `setInputFiles` | **`true`** | **NO** |
| `SELECT_FILE_CHOOSER`| Browser Interaction | `page.waitForFileChooser` + Trigger `click()` | YES | **NO** | Trigger click is non-idempotent | Prior to trigger click | **`true`** | **NO** |
| `HANDLE_DIALOG` | Browser Interaction | `dialogManager.armExpectation` + Trigger `click()` | YES | **NO** | Trigger click is non-idempotent | Prior to trigger click | **`true`** | **NO** |
| `SWITCH_TAB` | Context Mutation | `tabManager.switchToPage(id)` | NO (JVM Context) | **YES** | Target tab context switch | Prior to context switch | `false` | YES |
| `CLOSE_TAB` | Context & Browser Mutation | `targetPage.close()` | YES (Tab closed) | **NO** | Tab destruction cannot be replayed | Prior to `close()` | **`true`** | **NO** |
| `SWITCH_TO_MAIN_TAB` | Context Mutation | `tabManager.switchToMain()` | NO (JVM Context) | **YES** | Context switch to root tab | Prior to context switch | `false` | YES |
| `DOWNLOAD_FILE`| Browser Interaction | `page.waitForDownload` + Trigger `click()` | YES (Network I/O) | **NO** | Trigger click is non-idempotent | Prior to trigger click | **`true`** | **NO** |
| `SWITCH_FRAME` | Context Mutation | `frameManager.executeFrameSwitch` | NO (JVM Context) | **NO** (Stack push) | Monotonic stack mutation | Prior to switch commit | **`true`** | **NO** |
| `SWITCH_TO_PARENT_FRAME`| Context Mutation | `frameManager.switchToParentFrame` | NO (JVM Context) | **NO** (Stack pop) | Monotonic stack mutation | Prior to frame pop | **`true`** | **NO** |
| `VERIFY_ELEMENT_VISIBLE`| Read-Only Verification | `locator.isVisible()` | NO | **YES** | Read-only query | Prior to query | `false` | YES |
| `VERIFY_TEXT` | Read-Only Verification | `locator.innerText()` | NO | **YES** | Read-only query | Prior to query | `false` | YES |
| `VERIFY_TEXT_EQUALS`| Read-Only Verification | `locator.innerText()` | NO | **YES** | Read-only query | Prior to query | `false` | YES |
| `VERIFY_CHECKED`| Read-Only Verification | `locator.isChecked()` | NO | **YES** | Read-only query | Prior to query | `false` | YES |
| `VERIFY_NOT_CHECKED`| Read-Only Verification| `locator.isChecked()` | NO | **YES** | Read-only query | Prior to query | `false` | YES |
| `VERIFY_RADIO_SELECTED`| Read-Only Verification| `locator.isChecked()` | NO | **YES** | Read-only query | Prior to query | `false` | YES |
| `VERIFY_RADIO_NOT_SELECTED`| Read-Only Verification| `locator.isChecked()`| NO | **YES** | Read-only query | Prior to query | `false` | YES |
| `VERIFY_SELECTED_OPTION`| Read-Only Verification| `locator.evaluate("selectedOptions")`| NO | **YES** | Read-only query | Prior to query | `false` | YES |

---

## 3. Deep-Dive Idempotency Semantics by Action Family

### 3.1 Scrolling Operations (`SCROLL_PAGE`)
The engine differentiates three distinct execution modes for `SCROLL_PAGE`:
1. **Cumulative Relative Scroll (`scrollBy`)**:
   - **Playwright Call**: `window.scrollBy({ left: dx, top: dy })` or `container.scrollBy(...)`.
   - **Semantics**: Relative displacement is cumulative. Executing `scrollBy(0, 500)` once scrolls the viewport down 500px; replaying it scrolls down an additional 500px (1000px total).
   - **Classification**: **Non-Idempotent**. If dispatch fails in-flight, `isUncertain: true`, and automatic retry is prohibited.
2. **Absolute Coordinate Scroll (`scrollTo`)**:
   - **Playwright Call**: `window.scrollTo({ left: x, top: y })` or `container.scrollTo(...)` (invoked when `mode: "ABSOLUTE"`).
   - **Semantics**: Setting absolute scroll offsets `(x, y)` establishes the exact target coordinates regardless of current position. Replaying it reaches the identical coordinates.
   - **Classification**: **Idempotent**. In-flight failures report `isUncertain: false` and permit retry.
3. **Element Target Alignment (`scrollIntoViewIfNeeded`)**:
   - **Playwright Call**: `locator.scrollIntoViewIfNeeded(options)` (invoked when `scrollIntoView: true`).
   - **Semantics**: If the element is already within the visible viewport, this operation is a complete no-op; if outside, it scrolls just enough to bring the bounding box into view. Replaying it produces no further displacement.
   - **Classification**: **Idempotent**. In-flight failures report `isUncertain: false`.

### 3.2 Text Entry Operations (`SET_TEXT` vs `CLEAR_TEXT`)
1. **Standard Overwrite Entry (`locator.fill(text)`)**:
   - **Default Mode**: When `append` is false and `typingDelayMs == 0`.
   - **Semantics**: Playwright's `fill()` clears the entire input control before populating the exact string value. Replaying `fill("admin")` multiple times results in the identical final input value `"admin"`.
   - **Classification**: **Idempotent**. `isUncertain: false`.
2. **Sequential Typing & Append Modes (`pressSequentially` / `append: true`)**:
   - **Sequential Mode**: Invoked when `append: true` or `typingDelayMs > 0`.
   - **Semantics**: When `append: true`, text is appended to the existing input contents (cumulative string concatenation). When `typingDelayMs > 0`, Playwright dispatches discrete keyboard events (`keydown`, `keypress`, `keyup`, `input`) per character. If an interruption occurs mid-typing, the target input may hold a partial prefix (e.g., `"adm"` instead of `"admin"`), and replaying would append additional characters or trigger form autosave listeners.
   - **Classification**: **Non-Idempotent**. `isUncertain: true`, automatic retry prohibited.

### 3.3 Navigation (`OPEN_URL`)
- **Navigation Lifecycle**: Invokes `page.navigate(url)`. While HTTP GET is technically idempotent, navigating a browser initiates document unload, history state push (`window.history.pushState`), and backend route handling that may execute non-idempotent server-side workflows.
- **Interruption Boundary**: If navigation is cleanly rejected prior to dispatch (e.g. invalid scheme or safety violation), it reports `isUncertain: false`. If navigation begins and the connection drops or the frame is detached mid-transit, `PlaywrightErrorClassifier` categorizes the failure as `ACTION_INTERRUPTED_NAVIGATION`, which strictly forces `isUncertain: true` and prohibits retry.

### 3.4 Form Controls (`SELECT_OPTION`, `CHECK`, `UNCHECK`, `SET_CHECKED`, `SELECT_RADIO`)
- **Final-State vs Event Side Effects**:
  - `locator.check()` and `locator.setChecked(true)` inspect the current DOM state; if already checked, no DOM change is applied.
  - `locator.selectOption(val)` sets the exact option element.
  - The final DOM state is **strictly idempotent**.
  - *Note on Event Side Effects*: If application JavaScript attaches custom `change` handlers that submit payment or trigger API mutations, replaying could theoretically re-trigger the listener. However, because the browser only dispatches `change` when the underlying value actually transitions, setting an already-checked box produces no secondary change event. Thus, standard form setters are classified as **Idempotent**.

---

## 4. Canonical Retry Contract

```mermaid
flowchart TD
    Start["Step Execution Requested"] --> PhasePrep["1. PREPARING (Validation)"]
    PhasePrep -- "Error" --> FailPrep["Fail Step: isUncertain=false, Retry=ALLOWED"]
    PhasePrep --> PhaseResolve["2. RESOLVING (Locator Resolution)"]
    PhaseResolve -- "Error (LOCATOR_TIMEOUT)" --> FailResolve["Fail Step: isUncertain=false, Retry=ALLOWED"]
    PhaseResolve --> PhaseActionability["3. AWAITING_ACTIONABILITY"]
    PhaseActionability -- "Error (Not Stable/Attached)" --> FailAction["Fail Step: isUncertain=false, Retry=ALLOWED"]
    PhaseActionability --> PhaseInFlight["4. DISPATCHED_IN_FLIGHT (Driver Dispatch)"]
    PhaseInFlight -- "Success" --> Completed["5. COMPLETED (PASSED)"]
    PhaseInFlight -- "Failure Occurred" --> CheckIdempotency{"Is Action/Mode Non-Idempotent OR Navigation Interrupted?"}
    CheckIdempotency -- "YES" --> FailUncertain["Fail Step: isUncertain=true, Retry=STRICTLY PROHIBITED"]
    CheckIdempotency -- "NO" --> FailIdempotent["Fail Step: isUncertain=false, Retry=ALLOWED"]
```

1. **Pre-Dispatch Invariant**: Any failure occurring before the execution phase transitions to `DISPATCHED_IN_FLIGHT` has not reached the target browser DOM or application backend. The execution state is intact, and automatic retry is safe.
2. **Post-Dispatch Invariant**: Once `DISPATCHED_IN_FLIGHT` is entered, any unhandled error for an action classified as non-idempotent (or conditionally non-idempotent under its active parameters) or an error classified as `ACTION_INTERRUPTED_NAVIGATION` immediately flags the result as `isUncertain: true`. Downstream orchestrators and workers are forbidden from performing automatic retries on uncertain step failures.
