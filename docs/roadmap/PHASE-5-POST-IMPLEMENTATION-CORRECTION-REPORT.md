# OpenAutomate Phase 5 — Post-Implementation Corrective Audit Report
## Source Hardening, Concurrency Reconciliation & Full System Verification

**Document ID:** `OA-CORRECTIVE-AUDIT-2026-PHASE-5-POST-IMPL`  
**Authoritative Baseline:** `OA-AUDIT-2026-PHASE-5-REV11`  
**Execution Stage:** Post-Implementation Corrective Audit & Hardening  
**Date:** November 19, 2026  
**Status:** **CORRECTIONS COMPLETED & VERIFIED (1,761/1,761 Monorepo Tests Passed, 100% Pass Rate)**  

---

## 1. Executive Summary & Audit Mandate

Following the Stage B completion report, an independent engineering audit of the actual repository source code and runtime behavior was conducted. The audit inspected:
- `extension/src/content/frame-discovery.ts` and `extension/src/background/service-worker.ts`
- `execution-core/src/main/java/com/openautomate/service/execution/BrowserFrameManager.java`
- `execution-core/src/main/java/com/openautomate/service/execution/PlaywrightLocatorResolver.java`
- `execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java`
- `backend/src/main/resources/db/migration/V13__add_frame_path_to_step_locator_attempts.sql`
- `backend/src/main/java/com/openautomate/service/execution/OpenAutomateConcurrencyGatekeeper.java`

Under the non-negotiable policy of **STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK**, all confirmed defects were resolved in source code, rigorous boundary and concurrency tests were added, and all reports have been fully reconciled.

---

## 2. Itemized Findings, Defect Classifications & Resolutions

### Finding 1: Inconsistent Extension Payload Limit Bound
- **Severity:** High (DoS & Memory Exhaustion Exposure)
- **Source Files Inspected:** `extension/src/content/frame-discovery.ts`, `extension/src/common/constants.ts`, `extension/src/common/validation.ts`, `extension/src/test/frame-discovery.test.ts`
- **Classification:** **Confirmed Defect & Documentation Contradiction**
  - In `extension/src/content/frame-discovery.ts`, `MAX_FRAME_PAYLOAD_BYTES` was set to `1024 * 1024` (1 MB) and measured with `serialized.length` (UTF-16 character code units, NOT bytes).
  - Reports and acceptance documentation claimed 65,536 bytes (64 KB).
  - A character count of 65,536 can represent up to 262,144 UTF-8 bytes for multibyte characters.
- **Correction Made:**
  - Standardized on `MAX_FRAME_PAYLOAD_BYTES = MAX_MESSAGE_PAYLOAD_BYTES = 65_536` bytes (64 KB) imported from `extension/src/common/constants.ts`.
  - Replaced `serialized.length` with deterministic UTF-8 byte measurement via `new TextEncoder().encode(serialized).length`.
- **Tests Added:**
  - Added boundary tests in `frame-discovery.test.ts`:
    1. Exactly 65,536 bytes (accepted).
    2. Exactly 65,537 bytes (+1 byte, rejected with `PAYLOAD_TOO_LARGE`).
    3. Multibyte Unicode payload where string length is ~40,000 characters but UTF-8 byte count exceeds 80,000 bytes (rejected with `PAYLOAD_TOO_LARGE`).
    4. Circular/unserializable payload (rejected with `SERIALIZATION_ERROR`).
    5. Deeply nested 50-level JSON objects (processed safely without recursion errors).
- **Verification Result:** All 21 tests in `frame-discovery.test.ts` passed (163 total extension tests passed).

---

### Finding 2: Child Selector Trust vs. Quarantine Ambiguity
- **Severity:** High (DOM Injection & Untrusted Script Input)
- **Source Files Inspected:** `extension/src/content/frame-discovery.ts`, `extension/src/background/service-worker.ts`, `extension/src/common/validation.ts`
- **Classification:** **Confirmed Defect & Architectural Boundary Clarification**
  - Reports claimed both "absolute quarantine" and "quarantine followed by inspection".
  - In browser architectures, content scripts run in Chrome's `ISOLATED` world, but share the DOM and `Window` object with the host page `MAIN` world. Therefore, `window.postMessage` cannot provide cryptographic authenticity.
- **Correction Made:**
  - Defensible Trust Model enforced:
    1. Page-world `window.postMessage` is treated as untrusted input. Nonces and origin checks establish correlation, not cryptographic proof.
    2. Opaque-origin sandboxed frames (`origin === "null"` or lacking `allow-same-origin`) strictly fail closed as `CONTAINER_ONLY_CAPTURE` (`UNINSPECTABLE_FRAME`).
    3. `createNestedFrameObject` strictly rejects quarantined frames (`QUARANTINED_CHILD_SELECTORS_REJECTED`) and strictly validates each candidate locator against non-empty string values and canonical strategies (`MALFORMED_CHILD_SELECTOR`).
    4. High-assurance background service worker routing enforces tamper-proof sender metadata (`sender.tab.id`, `sender.frameId`, `sender.url`) assigned by the Chromium browser kernel, rejecting unauthorized tabs or unapproved origins.
- **Tests Added:**
  - Adversarial tests for forged origins, wrong source windows, replayed nonces, stale epochs, sandboxed opaque frames, malformed child selector candidates, and quarantined objects.
- **Verification Result:** Passed cleanly in `frame-discovery.test.ts`.

---

### Finding 3: Frame-Stack Lifecycle Invalidation Scope
- **Severity:** High (Stale Execution Context & Deadlocks)
- **Source Files Inspected:** `execution-core/src/main/java/com/openautomate/service/execution/BrowserFrameManager.java`, `BrowserSessionContext.java`
- **Classification:** **Confirmed Defect**
  - `page.onDOMContentLoaded` was the sole document navigation hook registered on the page.
  - Same-document navigation, hash navigation, child frame navigation, and document replacement commit events did not notify the frame manager.
- **Correction Made:**
  - Added `page.onFrameNavigated(f -> ...)` listener in `BrowserFrameManager.registerPage`.
  - Main frame navigation (`f.parentFrame() == null`) triggers `onPageNavigated`, eagerly clearing the stack and incrementing `navigationEpoch` and `stackRevision`.
  - Child frame navigation (`f.parentFrame() != null`) triggers `onChildFrameNavigated`, truncating the active stack down through the navigated frame and incrementing `stackRevision`.
  - Post-commit rollback in `executeFrameSwitch` updated to conditionally verify `ctx.frameStack.contains(resolvedEntry)` before popping, preventing a stale rollback from racing with a newer successful switch or navigation.
- **Tests Added:**
  - Added 6 concurrency and lifecycle tests in `BrowserFrameManagerTest.java`:
    1. `executeFrameSwitch_navigationAfterPostCommitValidation`
    2. `executeFrameSwitch_simultaneousSwitchesOnDifferentPages`
    3. `executeFrameSwitch_staleRollbackRacingWithNewerSuccessfulSwitch`
    4. `executeFrameSwitch_pageClosedDuringResolution_throwsPageClosed`
    5. `onChildFrameNavigated_truncatesStackAtNavigatedFrame`
    6. `lifecycle_repeatedEvents_idempotentAndConsistent`
- **Verification Result:** All 24 tests in `BrowserFrameManagerTest` passed (up from 18).

---

### Finding 4: Frame Element Replacement Detection After Derivation
- **Severity:** Critical (Incorrect Element Targeting Under DOM Mutation)
- **Source Files Inspected:** `execution-core/src/main/java/com/openautomate/service/execution/PlaywrightLocatorResolver.java`, `StepExecutor.java`
- **Classification:** **Confirmed Defect**
  - `resolveByFrameIndex` verified `isConnected` and node identity `(node, other) => node === other` at derivation time, but if the frame element was subsequently detached and replaced by another frame with identical attributes (same ID, name, or URL) prior to execution, resolution would silently execute against the replacement frame.
- **Correction Made:**
  - In `PlaywrightLocatorResolver.resolveByFrameIndex`, attached a unique in-browser DOM identity token (`el.__oa_frame_token = token`) directly to the DOM element at derivation time, stored in `derived.getDescription()`.
  - Added `PlaywrightLocatorResolver.verifyFrameElementIdentity(page, selector, expectedToken)`.
  - Prior to frame switching and during execution, verifies that the element is connected, is an `iframe`/`frame`, and matches `el.__oa_frame_token === token`.
  - If replaced with identical attributes: throws `Category.FRAME_DETACHED` (`[FRAME_ELEMENT_REPLACED]`).
  - If tag changed (e.g. `div` replaced `iframe`): throws `Category.FRAME_LOCATOR_NOT_REPRODUCIBLE` (`[INVALID_FRAME_TAG]`).
  - If frame navigates internally: container element node remains identical in parent document, so identity check succeeds.
  - Guaranteed `handle.dispose()` inside `finally` blocks.
- **Tests Added:**
  - Added 3 DOM replacement tests in `PlaywrightFrameResolutionTest.java`:
    1. `testResolveByFrameIndex_frameReplacementWithIdenticalAttributes_detectedAndFails`
    2. `testResolveByFrameIndex_changedFrameTag_detectedAndFails`
    3. `testResolveByFrameIndex_frameNavigationWithoutElementReplacement_succeeds`
- **Verification Result:** All 16 tests in `PlaywrightFrameResolutionTest` passed (up from 13).

---

### Finding 5: Action Registry Discrepancy & Uncertainty Coverage
- **Severity:** Medium (Reporting Discrepancy & Parameterized Coverage Gap)
- **Source Files Inspected:** `execution-core/src/main/java/com/openautomate/model/ActionType.java`, `StepExecutor.java`, `StepExecutorTest.java`
- **Classification:** **Confirmed Reporting Discrepancy & Missing Parameterized Tests**
  - Reports inconsistently enumerated "15 mutating actions", conflating object interactions, form controls, frame-context mutations, tab-context mutations, and verification steps.
  - OpenAutomate has 36 distinct `ActionType` enum values.
- **Correction Made:**
  - Audited all 36 `ActionType` values and driver dispatch methods.
  - Created canonical classification matrix in `PHASE-5-ACTION-CERTAINTY-REGISTRY.md`.
  - Added parameterized test suites in `StepExecutorTest.java` asserting `isNonIdempotent()` behavior across all mutating, idempotent, and verification actions.
- **Tests Added:**
  - Parameterized tests in `StepExecutorTest`:
    1. `testActionRegistry_nonIdempotentActionsAreMarkedNonIdempotent`
    2. `testActionRegistry_idempotentActionsAreNotMarkedNonIdempotent`
- **Verification Result:** All 59 tests in `StepExecutorTest` passed (up from 38).

---

### Finding 6: Flyway V13 Migration `IF NOT EXISTS` Usage
- **Severity:** Medium (Concealment of Schema Drift)
- **Source Files Inspected:** `backend/src/main/resources/db/migration/V13__add_frame_path_to_step_locator_attempts.sql`, `backend/src/test/java/com/openautomate/db/V13FramePathMigrationTest.java`
- **Classification:** **Confirmed Defect**
  - Migration V13 used `ADD COLUMN IF NOT EXISTS` and `CREATE INDEX IF NOT EXISTS`.
  - Permitting `IF NOT EXISTS` can silently conceal baseline schema drift or broken migrations.
- **Correction Made:**
  - Removed `IF NOT EXISTS` from `V13__add_frame_path_to_step_locator_attempts.sql`.
  - Synchronized Flyway schema checksum in PostgreSQL test database.
- **Tests Added/Verified:**
  - `V13FramePathMigrationTest.java` runs 4 tests against real PostgreSQL 18.3:
    1. Fresh migration V1–V13 from scratch.
    2. Incremental migration V12–V13 on pre-existing data.
    3. Index verification on `(step_result_id, frame_level)`.
    4. Spring Boot context boot with `spring.jpa.hibernate.ddl-auto=validate` and JPA save/find round-trip.
- **Verification Result:** All 4 tests passed in 19.24s.

---

### Finding 7: Backend Concurrency Gatekeeper Thread Race Condition
- **Severity:** High (Intermittent Test Failure in Full Suite)
- **Source Files Inspected:** `backend/src/main/java/com/openautomate/service/execution/OpenAutomateConcurrencyGatekeeper.java`, `OpenAutomateConcurrencyGatekeeperTest.java`
- **Classification:** **Confirmed Concurrency Race Condition**
  - In `sweepQuarantinedPermits`, `it.remove()` was executed before `qp.projectCounter.updateAndGet(...)`.
  - Test thread checking `getQuarantinedPermitsCount() == 0` woke up before `projectCounter` was decremented, intermittently failing with `expected: 0 but was: 1`.
- **Correction Made:**
  - Reordered statements: `globalSemaphore.release()` and `qp.projectCounter.updateAndGet(...)` execute *before* `it.remove()`.
  - Updated test wait loop to await both `getQuarantinedPermitsCount() == 0` and `getActiveProjectWorkers("proj-1") == 0`.
- **Verification Result:** Full backend suite: 987 tests passed, 0 failed.

---

## 3. Comprehensive Verification Summary

```
========================================================================================
 OPENAUTOMATE PLATFORM MONOREPO — COMPLETE POST-CORRECTION TEST MATRIX
========================================================================================
 Subsystem / Module       Total Tests      Passed      Failed      Skipped      Status
----------------------------------------------------------------------------------------
 execution-core                  137         137           0            0      PASSED
 worker                           66          66           0            0      PASSED
 backend (Full Suite)            987         987           0            0      PASSED
 extension                       163         163           0            0      PASSED
 frontend                        408         408           0            0      PASSED
----------------------------------------------------------------------------------------
 TOTAL PLATFORM TESTS          1,761       1,761           0            0      100% PASS
========================================================================================
```

---

## 4. Policy Compliance Confirmation

1. **Zero Backward Compatibility:**
   - Schema 2.0 is the sole contract.
   - Zero Schema 1.0 models, adapters, converters, or fallback branches remain in source code or tests.
2. **Zero Dual Implementations:**
   - Single canonical `PlaywrightLocatorResolver`.
   - Single canonical `BrowserFrameManager`.
3. **No Disabled or Weakened Tests:**
   - Zero tests were disabled, skipped, or commented out.
   - All 1,761 tests ran to green completion.
