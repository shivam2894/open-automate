# OpenAutomate — Phase 7 Stage B: Implementation Report
## Production-Grade Assertions and Verification Framework

**Document Version:** 1.1.0  
**Status:** Completed & Source-Level Verified  
**Target Milestone:** Phase 7 Stage B  
**Author:** OpenAutomate Architecture & Core Execution Team  
**Date:** November 2026  

---

## 1. Executive Summary & Policy Compliance

Phase 7 Stage B delivers a production-grade, distributed **Assertions and Verification Framework** for the OpenAutomate platform. This milestone concludes the browser verification subsystem following the completion of earlier interaction phases (Phases 1–6).

### 1.1 Non-Negotiable Engineering Policy Enforcement
- **Strict No Backward Compatibility / No Legacy Preservation**: Legacy assertion structures, ad-hoc string comparisons, and transitional fallback paths have been entirely rejected.
- **Total Elimination of `VERIFY_TEXT_EQUALS`**: The legacy action `VERIFY_TEXT_EQUALS` was completely purged across all platform modules (`execution-core`, `backend`, `worker`, `frontend`, database schemas, and documentation).
- **100% Canonical Contract Adherence**: All assertion interactions are expressed through exactly 17 canonical `ActionType` actions with type-safe parameters, comparison modes, bounded diagnostic serialization, and DOM sensitivity classification.
- **Zero Disabled Tests**: Verification across all modules was achieved with all automated test suites enabled and passing 100%.

---

## 2. Canonical Assertion Actions Inventory

The framework standardizes exactly 17 canonical assertion actions:

| ActionType | Target Object | Mandatory Parameters | Optional Parameters | Comparison Modes Supported |
|---|---|---|---|---|
| `VERIFY_ELEMENT_PRESENT` | Required (Single Element) | None | `timeout` | N/A (DOM attachment presence) |
| `VERIFY_ELEMENT_NOT_PRESENT` | Required (Single Element) | None | `timeout` | N/A (DOM attachment absence) |
| `VERIFY_ELEMENT_VISIBLE` | Required (Single Element) | None | `timeout` | N/A (Layout box visibility) |
| `VERIFY_ELEMENT_NOT_VISIBLE` | Required (Single Element) | None | `timeout` | N/A (Layout box invisibility) |
| `VERIFY_ELEMENT_ENABLED` | Required (Single Element) | None | `timeout` | N/A (Element actionable / not disabled) |
| `VERIFY_ELEMENT_DISABLED` | Required (Single Element) | None | `timeout` | N/A (Element disabled) |
| `VERIFY_CHECKED` | Required (Single Element) | None | `timeout` | N/A (Checkbox `checked` state) |
| `VERIFY_NOT_CHECKED` | Required (Single Element) | None | `timeout` | N/A (Checkbox unchecked state) |
| `VERIFY_RADIO_SELECTED` | Required (Single Element) | None | `timeout` | N/A (Radio button selected) |
| `VERIFY_RADIO_NOT_SELECTED` | Required (Single Element) | None | `timeout` | N/A (Radio button unselected) |
| `VERIFY_SELECTED_OPTION` | Required (Single Element) | `expectedValue` or `expectedValues` or `expectedLabels` | `matchOrder`, `timeout` | `EQUALS`, `CONTAINS`, `REGEX` |
| `VERIFY_TEXT` | Required (Single Element) | `expectedValue` | `comparisonMode`, `timeout` | `EQUALS`, `CONTAINS`, `STARTS_WITH`, `ENDS_WITH`, `REGEX` |
| `VERIFY_ATTRIBUTE` | Required (Single Element) | `attributeName`, `expectedValue` | `comparisonMode`, `timeout` | `EQUALS`, `CONTAINS`, `STARTS_WITH`, `ENDS_WITH`, `REGEX` |
| `VERIFY_INPUT_VALUE` | Required (Single Element) | `expectedValue` | `comparisonMode`, `timeout` | `EQUALS`, `CONTAINS`, `STARTS_WITH`, `ENDS_WITH`, `REGEX` |
| `VERIFY_ELEMENT_COUNT` | Required (Multi / Scoped) | `expectedCount` (non-negative integer) | `timeout` | Exact integer match |
| `VERIFY_PAGE_TITLE` | Prohibited (Page Scope) | `expectedValue` | `comparisonMode`, `timeout` | `EQUALS`, `CONTAINS`, `STARTS_WITH`, `ENDS_WITH`, `REGEX` |
| `VERIFY_URL` | Prohibited (Page Scope) | `expectedValue` | `comparisonMode`, `timeout` | `EQUALS`, `CONTAINS`, `STARTS_WITH`, `ENDS_WITH`, `REGEX` |

---

## 3. Four Binding Architectural Constraints Implementation

Stage B strictly implemented the four mandatory constraints formulated in Stage A:

### 3.1 Constraint 1: Bounded JSON Diagnostic Serializer (`BoundedDiagnosticSerializer`)
- **JSON Validity Guarantee (RFC 8259)**: Built directly on Jackson 3 (`tools.jackson.databind.ObjectMapper`). All outputs are guaranteed syntactically valid JSON. Primitive values and strings are serialized as valid JSON (`"\"US\""`, `10`, `true`).
- **Strict Size Upper Bound (< 4,000 Characters)**: Serialized outputs are strictly constrained under 4,000 characters.
- **Element-Boundary Truncation**: Collections and arrays are truncated along JSON element boundaries with a standard marker `"... [TRUNCATED]"` rather than mid-string byte cuts.
- **Surrogate-Pair Safety**: String truncation respects Unicode code point boundaries, ensuring high/low surrogate pairs (e.g., emojis) are never split into malformed UTF-16 code units.
- **Pre-Serialization Redaction**: Sensitive values are replaced before serialization with `"\"[REDACTED]\""`, eliminating leakage risks from custom object serializers or formatters.

### 3.2 Constraint 2: Deeply Immutable `ResolvedStepContext`
- Implemented as a Java record `ResolvedStepContext`:
  ```java
  public record ResolvedStepContext(
      String stepId,
      int stepIndex,
      String name,
      ActionType action,
      String targetObjectId,
      Map<String, Object> resolvedParameters,
      Set<String> sensitiveKeys,
      Map<String, ParameterSensitivity> parameterSensitivities,
      int dataIterationIndex
  )
  ```
- **Defensive Copying**: `resolvedParameters`, `sensitiveKeys`, and `parameterSensitivities` maps and sets are copied defensively into `Collections.unmodifiableMap(new LinkedHashMap<>(...))` and `Collections.unmodifiableSet(new LinkedHashSet<>(...))`.
- **Map-Key Normalization Collision Detection**: Validates case-normalized keys and throws `IllegalArgumentException` upon case collisions.
- **Explicit Fail-Safe Policy for Unsupported Mutable POJOs**: Strictly rejects mutable objects throwing `IllegalArgumentException("Unsupported mutable parameter type: ...")` instead of relying on arbitrary `toString()` conversions. Permitted parameter types are strictly whitelisted immutable types (`String`, `Number`, `Boolean`, `Character`, `Enum<?>`, `UUID`, `Temporal`, `Duration`, `Pattern`, and deeply immutable collections).
- **Null Preservation**: Null parameter values are safely preserved without NullPointerExceptions.
- **Accessor Immutability**: All component accessors return unmodifiable structures, preventing mutation during execution or telemetry export.

### 3.3 Constraint 3: Parameter-Specific Sensitivity Classification (`AssertionSensitivityClassifier`)
- **Parameter Sensitivity Mapping**: Classifies individual step parameters into `SENSITIVE`, `NON_SENSITIVE`, and `UNKNOWN`.
- **Key-Specific Evaluation (`evaluatedParamKey`)**: Diagnostic masking is evaluated strictly for the specific parameter under assertion (`evaluatedParamKey`). An unrelated sensitive parameter in the context (such as an API key in a multi-step payload) does NOT mask diagnostic values for non-sensitive parameters.
- **Authoritative Tier 1 Precedence**:
  1. *Action-Aware Filtering*: State and layout assertions (`VERIFY_ELEMENT_VISIBLE`, `VERIFY_ELEMENT_PRESENT`, `VERIFY_ELEMENT_ENABLED`, `VERIFY_ELEMENT_COUNT`) verify layout box presence/visibility, never secret content, and are never masked indiscriminately.
  2. *Explicit Parameter Metadata*: Parameter explicitly marked `SENSITIVE` returns `true` immediately.
  3. *Live Native DOM Password Field Inspection*: If the target element is an `<input type="password">` (verified via `(el) => el instanceof HTMLInputElement && el.type === 'password'`), its value is marked `SENSITIVE` regardless of static test metadata.
  4. *Explicit Parameter Non-Sensitive Metadata*: Parameter explicitly marked `NON_SENSITIVE` returns `false` immediately, overriding Tier 2 heuristics.
  5. *Authoritative Target Object Metadata*: If `TestObject.isSensitive()` is true, returns `true`.
  6. *Tier 2 Heuristic Fallback*: Only applies when sensitivity is `UNKNOWN` (evaluates keyword matching on `evaluatedParamKey`, secret expression interpolation, and object names).
- **Structure Preservation**: Masking preserves assertion structure, comparisonMode, and diagnosticCode, while `expectedValue` and `actualValue` are redacted to `"[REDACTED]"`.

### 3.4 Constraint 4: Observability Correlation & Lease/Span Separation
- **Span-Link Decoupling**: Remote worker execution traces and Control Plane dispatch traces are linked using OpenTelemetry Span Links rather than child span nesting across distributed execution boundaries.
- **Claim Generation Isolation**: Distributed worker assignment leases maintain an independent `claim_generation` counter in PostgreSQL, preventing race conditions during heartbeat renewals, fencing, or test step failures.

---

## 4. Execution Core Evaluator Subsystem

The `execution-core` module implements dedicated evaluator classes in package `com.openautomate.service.execution.assertion.evaluator`:

1. **`ElementExistenceAssertion`**: Evaluates `VERIFY_ELEMENT_PRESENT` and `VERIFY_ELEMENT_NOT_PRESENT` strictly as point-in-time checks via `locator.count()`. Zero polling or waiting is performed.
2. **`ElementVisibilityAssertion`**: Evaluates `VERIFY_ELEMENT_VISIBLE` and `VERIFY_ELEMENT_NOT_VISIBLE` strictly as point-in-time layout box checks via `locator.isVisible()`. Zero polling or waiting is performed.
3. **`ElementStateAssertion`**: Evaluates element actionable states (`VERIFY_ELEMENT_ENABLED`, `VERIFY_ELEMENT_DISABLED`, `VERIFY_CHECKED`, `VERIFY_NOT_CHECKED`, `VERIFY_RADIO_SELECTED`, `VERIFY_RADIO_NOT_SELECTED`) using Playwright point-in-time checks (`locator.isEnabled(new IsEnabledOptions().setTimeout(0))`, `locator.isChecked(new IsCheckedOptions().setTimeout(0))`).
4. **`ElementSelectAssertion`**: Point-in-time evaluation of `VERIFY_SELECTED_OPTION`:
   - Evaluates immediate select options via single `locator.evaluate(...)`.
   - Supports single-select and multi-select dropdowns.
   - Matches by option value or option display label.
   - Enforces parameter exclusivity (`expectedValue`, `expectedValues`, `expectedLabels`).
   - Rejects duplicate elements in expected lists with `IllegalArgumentException`.
   - Supports `matchOrder=true` (exact sequence) and `matchOrder=false` (set equivalence).
   - Generates structured diff diagnostics: `(missing: [...], unexpected: [...])`.
5. **`ElementTextAssertion`**: Evaluates `VERIFY_TEXT` using point-in-time `locator.innerText(new InnerTextOptions().setTimeout(0))` with normalized whitespace and comparison modes (`EQUALS`, `CONTAINS`, `STARTS_WITH`, `ENDS_WITH`, `REGEX`).
6. **`ElementAttributeAssertion`**: Evaluates `VERIFY_ATTRIBUTE` using `locator.getAttribute(attributeName, new GetAttributeOptions().setTimeout(0))`.
7. **`ElementInputValueAssertion`**: Evaluates `VERIFY_INPUT_VALUE` using `locator.inputValue(new InputValueOptions().setTimeout(0))`.
8. **`ElementCountAssertion`**: Evaluates `VERIFY_ELEMENT_COUNT` against immediate `locator.count()`. Enforces `expectedCount >= 0`.
9. **`PageTitleAssertion`**: Evaluates `VERIFY_PAGE_TITLE` against immediate `page.title()`.
10. **`PageUrlAssertion`**: Evaluates `VERIFY_URL` against immediate `page.url()`.

### 4.1 Point-in-Time Semantics vs. Phase 6 Synchronization Waits
- None of the 10 evaluators invoke `locator.waitFor()` or poll for future state.
- Assertion `timeoutMs` acts strictly as an overall defensive step execution budget (halting runaway script execution), NOT as a synchronization polling window.
- If an element condition does not hold at the precise moment of execution, the assertion immediately fails (in $< 50$ms), even if the condition would be satisfied later. Subsequent DOM mutations do not alter the already-failed result.
- Conversely, Phase 6 synchronization actions (`WAIT_FOR_ELEMENT_PRESENT`, `WAIT_FOR_ELEMENT_VISIBLE`, etc.) poll until condition satisfaction or timeout.

### 4.2 Scoped Locator Cascade Resolution
`ScopedLocator.getPrimaryLocator()` resolves candidate locators in priority order:
- Inspects candidates in order (`PRIORITY_1` down to lowest).
- If a candidate locator has `count() == 0`, dynamically cascades to next candidate in DOM.
- Records the winning locator in `matchedLocatorDef`.
- `AssertionActionHandler` propagates `result.setMatchedLocatorStrategy()` and `result.setMatchedLocatorValue()` into `StepExecutionResult`.

### 4.3 Cooperative Cancellation & Container Object Rejection
- Before executing any assertion, `AssertionActionHandler` verifies `sessionContext.isCancelled()`. If cancelled, it halts immediately with `ExecutionCancelledException`.
- If an assertion action targets a `CONTAINER` test object (or an object with child objects), `AssertionActionHandler` rejects execution with `IllegalArgumentException: Assertions cannot target CONTAINER test objects`.

---

## 5. Database Schema & Persistence Integration

### 5.1 Flyway Migration: `V14__add_assertion_diagnostic_fields_to_step_results.sql`
The PostgreSQL schema for `step_execution_results` was expanded with diagnostic columns through strictly deterministic DDL without `IF NOT EXISTS` or failure concealment:
```sql
ALTER TABLE step_execution_results
    ADD COLUMN error_category VARCHAR(64),
    ADD COLUMN diagnostic_code VARCHAR(64),
    ADD COLUMN expected_value TEXT,
    ADD COLUMN actual_value TEXT,
    ADD COLUMN comparison_mode VARCHAR(32);

CREATE INDEX idx_step_results_diagnostic_code
    ON step_execution_results (diagnostic_code)
    WHERE diagnostic_code IS NOT NULL;
```

### 5.2 Entity & DTO Mapping
- `StepExecutionResultEntity.java`: Fully mapped `errorCategory`, `diagnosticCode`, `expectedValue`, `actualValue`, and `comparisonMode`.
- DTO conversion methods (`toEntity` / `toDto`) bidirectionally synchronize all five diagnostic fields between `execution-core` and PostgreSQL.

---

## 6. Control Plane Validation & Exporter Integration

### 6.1 `TestCaseValidationService`
- Expanded to validate all 17 canonical assertion actions.
- Enforces object requirements (`ActionType.requiresObject()` vs forbidden for page-level assertions).
- Enforces mandatory parameters (`expectedValue`, `attributeName`, `expectedCount`).
- Enforces valid comparison modes and regex syntax compilation at test case save time.
- Validates parameter exclusivity in select assertions.

### 6.2 `ExecutionReportExporter`
- Renders assertion diagnostic panels in exported HTML reports:
  - Expected Value (with syntax formatting or `[REDACTED]` badge).
  - Actual Value (with diff highlights).
  - Comparison Mode badge (`EQUALS`, `CONTAINS`, `REGEX`).
  - Diagnostic Code badge (`ASSERTION_TEXT_MISMATCH`, `ASSERTION_TIMEOUT`, etc.).

### 6.3 `WebRecorderSessionService`
- Purged `VERIFY_TEXT_EQUALS`.
- Emits canonical `VERIFY_TEXT` and `VERIFY_ELEMENT_VISIBLE` actions during live recording.

---

## 7. Worker & Remote Execution Integration

### 7.1 `RemoteExecutionRunner`
- Transmits sensitivity metadata (`sensitiveParameterKeys` and `nonSensitiveParameterKeys`) in `ExecutionAssignmentPackage`.
- Reconstructs `TestStep` contexts with sensitivity tags preserved.
- Handles assertion failures uniformly, populating structured diagnostic fields and streaming them to the Control Plane.

---

## 8. Frontend Visual Editor & Recorder Integration

### 8.1 TypeScript Types (`frontend/src/types/index.ts`)
- Added all 17 canonical assertion actions to `ActionType`.
- Purged `VERIFY_TEXT_EQUALS`.
- Added `ComparisonMode` union type: `'EQUALS' | 'CONTAINS' | 'STARTS_WITH' | 'ENDS_WITH' | 'REGEX'`.
- Added diagnostic fields to `StepExecutionResult` interface.

### 8.2 Visual Test Case Editor (`frontend/src/components/tests/TestCaseEditor.tsx`)
- Form fields dynamically adapt to the selected assertion:
  - Single text expected value inputs for `VERIFY_TEXT`, `VERIFY_INPUT_VALUE`, `VERIFY_PAGE_TITLE`, `VERIFY_URL`.
  - Attribute name + expected value inputs for `VERIFY_ATTRIBUTE`.
  - Multi-select value list with order-matching checkbox for `VERIFY_SELECTED_OPTION`.
  - Integer count input for `VERIFY_ELEMENT_COUNT`.
  - Dropdown selector for `comparisonMode` (with regex helper badge).
- Visual indicator when parameter is flagged sensitive.

### 8.3 Web Recorder (`frontend/src/components/recorder/WebRecorderSection.tsx`)
- Replaced legacy text assertions with canonical `VERIFY_TEXT` and `VERIFY_ELEMENT_VISIBLE`.
