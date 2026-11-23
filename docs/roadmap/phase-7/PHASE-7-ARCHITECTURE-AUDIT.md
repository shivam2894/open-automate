# OpenAutomate — Phase 7: Assertions and Verification Framework
## Document 1: Comprehensive Architecture Audit & Current-State Inventory (Reconciled)

**Document ID**: `OA-AUDIT-2026-PHASE-7-DOC-001-REV2`  
**Phase**: Phase 7 — Assertions and Verification Framework  
**Stage**: Stage A (Deep Architecture Audit, Canonical Contract Definition & Implementation Planning)  
**Baseline Commit**: `ad5cec703ebc87b7ad692dd6dda7610060d072b6`  
**Git Branch**: `java21migration`  
**Working Tree Status**: Clean (0 uncommitted modifications)  
**Date**: November 19, 2026  
**Status**: Authoritative Architectural Audit (Reconciled with Observability Stack)  
**Engineering Policy**: STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK

---

## 1. Executive Summary & Audit Baseline

Phase 7 of OpenAutomate expands the browser automation platform's verification capabilities from the rudimentary form-control assertions created in Phase 1 into a complete, enterprise-grade, deterministic, and security-hardened **Assertions and Verification Framework**.

This document establishes the verified architectural baseline of the OpenAutomate monorepo following the completion of Phase 6 (Waits and Synchronization) and the cross-phase retrospective audit.

### 1.1 Verified Repository Baseline
- **Git Branch**: `java21migration`
- **Current HEAD Commit**: `ad5cec703ebc87b7ad692dd6dda7610060d072b6` (`feat(phase-5-6): complete frames, iframes, and canonical waits & synchronization subsystems`)
- **Working Tree**: Completely clean; zero untracked or unstaged implementation files.
- **Java Runtime**: OpenJDK 25 (targeting `release 21` bytecode compilation)
- **Maven**: 3.9.11
- **Playwright Java Engine**: `com.microsoft.playwright:playwright:1.49.0`
- **Database Engine**: PostgreSQL 16/17 (verified with real database `openautomate_p03_test`)
- **Active Flyway Migrations**: V1 through V13 (`V1__init_openautomate_platform.sql` through `V13__add_frame_path_to_step_locator_attempts.sql`)
- **Observability Stack**: Prometheus (:9090), Grafana Tempo (:3200), Grafana Loki (:3100), Grafana Alloy (:4317/:4318), Grafana 11 Dashboards 01–14 (:3000)
- **Total Passing Regression Suite**: **1,823 tests passed / 0 failures / 0 errors / 0 skipped** across all 5 projects:
  - `execution-core`: 187 tests
  - `worker`: 69 tests
  - `backend`: 990 tests
  - `extension`: 167 tests
  - `frontend`: 410 tests (50 test suites)

---

## 2. Existing Verification Action Inventory & Source Trace

An exhaustive source inspection was performed across `execution-core`, `backend`, `worker`, `extension`, and `frontend` to inventory every existing verification action, its implementation details, execution paths, and test coverage.

### 2.1 Complete ActionType Inventory Matrix

| # | Action Identifier | Present in ActionType | Implemented in StepExecutor | Direct Control Plane | Distributed Worker | Frontend Form Support | Recorder Support | Automated Browser Tests |
|---|---|:---:|:---:|:---:|:---:|:---:|:---:|:---:|
| 1 | `VERIFY_ELEMENT_VISIBLE` | YES | YES | YES | YES | Basic (no params) | YES (`addAssertion`) | **NO** (idempotency check only) |
| 2 | `VERIFY_TEXT` | YES | YES | YES | YES | Basic (`expectedText`) | YES (`addAssertion`) | Partial (Parity test only) |
| 3 | `VERIFY_TEXT_EQUALS` | YES | YES | YES | YES | Basic (`expectedText`) | YES (`addAssertion`) | Partial (Parity test only) |
| 4 | `VERIFY_CHECKED` | YES | YES | YES | YES | Basic (no params) | NO | YES (`StepExecutorTest`) |
| 5 | `VERIFY_NOT_CHECKED` | YES | YES | YES | YES | Basic (no params) | NO | YES (`StepExecutorTest`) |
| 6 | `VERIFY_RADIO_SELECTED` | YES | YES | YES | YES | Basic (no params) | NO | YES (`StepExecutorTest`) |
| 7 | `VERIFY_RADIO_NOT_SELECTED` | YES | YES | YES | YES | Basic (no params) | NO | YES (`StepExecutorTest`) |
| 8 | `VERIFY_SELECTED_OPTION` | YES | YES | YES | YES | Full parameter form | NO | YES (`StepExecutorTest`) |
| 9 | `VERIFY_TEXT_NOT_CONTAINS` | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** |
| 10 | `VERIFY_ATTRIBUTE` | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** |
| 11 | `VERIFY_INPUT_VALUE` | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** |
| 12 | `VERIFY_ELEMENT_COUNT` | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** |
| 13 | `VERIFY_ELEMENT_ENABLED` | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** |
| 14 | `VERIFY_ELEMENT_DISABLED` | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** |
| 15 | `VERIFY_ELEMENT_NOT_VISIBLE` | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** |
| 16 | `VERIFY_ELEMENT_PRESENT` | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** |
| 17 | `VERIFY_ELEMENT_NOT_PRESENT` | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** |
| 18 | `VERIFY_PAGE_TITLE` | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** |
| 19 | `VERIFY_URL` | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** | **NO** |

---

## 3. Major Architectural Findings & Critical Defects

### Finding 1: Locator Ambiguity Concealment via `.first()`
In [`StepExecutor.java`](file:///Users/shivam/Desktop/open-automate/execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java), lines 796–847 and 1420–1490:
- Every existing assertion method passes `requireUnique = false` to `resolveObject(...)`.
- The code subsequently invokes `resolved.getLocator().first().isVisible(...)` or `resolved.getLocator().first().innerText(...)`.
- **Architectural Violation**: If a page has 5 buttons matching the locator (e.g. `button.submit`), the assertion silently inspects only the first element in the DOM tree, concealing locator ambiguity and giving false positive assertion results when the author intended to target an unambiguous element. Single-element assertions must enforce strict locator uniqueness (`requireUnique = true`).

### Finding 2: Uncontrolled Auto-Waiting & Conflation with Synchronization
In [`StepExecutor.java`](file:///Users/shivam/Desktop/open-automate/execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java):
- `executeVerifyElementVisible` uses `isVisible(new IsVisibleOptions().setTimeout(timeoutMs))`
- `executeVerifyText` uses `innerText(new InnerTextOptions().setTimeout(timeoutMs))`
- **Architectural Violation**: Playwright's `innerText(options)` auto-waits up to `timeoutMs` (defaulting to 30,000ms) for an element to become attached, visible, and stable. If the element is missing or not visible, `innerText()` hangs for 30 seconds before throwing a `TimeoutError`. This conflates point-in-time verification with Phase 6 waits. An assertion should evaluate current DOM state immediately without introducing unexpected 30-second delays.

### Finding 3: Plaintext Credential Leakage in Assertion Diagnostics
In [`StepExecutor.java`](file:///Users/shivam/Desktop/open-automate/execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java), lines 481–496:
- When `AssertionFailureException` is caught, raw `afe.getExpectedValue()` and `afe.getActualValue()` are stored into `StepFailureDetails`.
- In [`ExecutionReportExporter.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/execution/ExecutionReportExporter.java), `maskSensitive(...)` uses a regex (`PASSWORD_PATTERN`) that strictly looks for key-value assignments such as `password = "secret"`.
- **Security Defect**: Bare values in `expectedValue` (e.g. an interpolated `${password}` parameter) or `actualValue` (e.g. text read from an input field) do not match the key-value regex. As a result, sensitive passwords, API keys, and session tokens are written in plain text to database diagnostics, worker progress telemetry, and downloaded execution reports.

### Finding 4: Inappropriate FAILED vs ERROR Classification
In [`StepExecutor.java`](file:///Users/shivam/Desktop/open-automate/execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java), lines 1019–1022:
- Inside `executeVerifySelectedOption`:
  ```java
  try {
      actualSelected = (List<Map<String, Object>>) locator.first().evaluate("el => { if (el.tagName.toLowerCase() !== 'select') throw new Error('Target is not a native <select>'); ... }");
  } catch (Exception ex) {
      throw new AssertionFailureException("Failed to read selected options on '" + resolved.getTestObject().getName() + "': " + ex.getMessage());
  }
  ```
- **Architectural Defect**: If the user targets a `<div>` instead of a `<select>`, this is an invalid target / configuration ERROR, not an assertion value mismatch (`FAILED`). Catching general exceptions and wrapping them in `AssertionFailureException` causes fatal test misclassifications.

### Finding 5: Missing Cancellation Check at Step Entry
In [`StepExecutor.java`](file:///Users/shivam/Desktop/open-automate/execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java), line 300+:
- `StepExecutor.executeStep(...)` does not check `sessionContext.isCancelled()` at method entry.
- While Phase 6 wait actions periodically check cancellation in their polling loops, assertions and non-wait actions rely entirely on `ExecutionService` or `RemoteExecutionRunner` checking cancellation before dispatching the step. If cancellation is triggered between the loop check and step invocation, the assertion proceeds to interact with the browser.

### Finding 6: Observability Disparity Between Local and Distributed Executions
- In [`ExecutionDispatchService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java), worker progress reports trigger `playwrightStepMetricsService.recordStep(...)`, updating Prometheus metrics.
- In [`ExecutionService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/execution/ExecutionService.java), direct Control Plane local execution does NOT record metrics into `PlaywrightStepMetricsService`, leaving local runs invisible on Grafana Dashboard 07.

### Finding 7: Unstructured Assertion Diagnostics in Database Persistence
- `StepExecutionResultEntity` persists `error_message` and `diagnostic` as unstructured `TEXT` columns.
- `expected_value`, `actual_value`, `error_category`, and `diagnostic_code` are omitted from the database schema, forcing reports and APIs to parse ad-hoc strings to reconstruct failure reasons.

---

## 4. Frontend Impact Matrix

| Frontend Component | Affected File | Required UI & Contract Changes |
|---|---|---|
| **Test Case Editor** | `frontend/src/components/tests/TestCaseEditor.tsx` | Redesign `<optgroup label="Assertion & Verification">` with all 17 canonical actions; remove obsolete `VERIFY_TEXT_EQUALS`. Add dynamic parameter form panels for `VERIFY_TEXT`, `VERIFY_ATTRIBUTE`, `VERIFY_INPUT_VALUE`, `VERIFY_ELEMENT_COUNT`, `VERIFY_PAGE_TITLE`, and `VERIFY_URL`. |
| **Action Types Definition** | `frontend/src/types/index.ts` | Update `ActionType` union with all 17 canonical assertion actions. |
| **Object Repository Modal** | `frontend/src/components/objects/ObjectModal.tsx` | Integrate frame ancestry and target scope for assertion targets. |
| **Live Execution View** | `frontend/src/components/execution/ExecutionLiveModal.tsx` | Render live step progress with structured assertion mismatch chips (`expectedValue` vs `actualValue`). |
| **Execution Reports** | `frontend/src/components/execution/ExecutionReportView.tsx` | Display diagnostic codes, comparison mode, and masked credential badges. |
| **Admin Observability Center** | `frontend/src/components/admin/AdminObservabilityCenter.tsx` | Embed and link Grafana Dashboards 01, 03, 07, 11 (Loki), and 12 (Tempo). |

---

## 5. Audit Conclusion

The existing verification architecture in OpenAutomate is fragmented, mixes point-in-time verification with auto-waiting, conceals locator ambiguity with `.first()`, lacks structured persistence for failure details, and exposes sensitive credentials in failure reports.

Stage A provides the reconciled canonical architectural design to resolve all findings across `execution-core`, `backend`, `worker`, `extension`, and `frontend`.
