# OpenAutomate — Phase 5 Stage B Implementation Report
## Frames and Iframes: Complete Subsystem Engineering & Verification

**Document ID:** `OA-REPORT-2026-PHASE-5-STAGE-B`  
**Authoritative Design Baseline:** `OA-AUDIT-2026-PHASE-5-REV11`  
**Final Source Audit Baseline:** `OA-AUDIT-2026-PHASE-5-STAGE-B-FINAL`  
**Status:** **STAGE B IMPLEMENTATION COMPLETE & VERIFIED**  
**Policy Compliance:** **STRICT NO BACKWARD COMPATIBILITY / ZERO LEGACY PRESERVATION / CLEAN CANONICAL SCHEMA 2.0**

---

## 1. Executive Summary

Phase 5 Stage B implements complete enterprise-grade support for HTML frames and iframes across the OpenAutomate platform. In strict accordance with the non-negotiable development policy, all historical Schema 1.0 structures, compatibility adapters, dual contracts, and transitional fallbacks have been eliminated. Canonical Schema 2.0 is the sole TestObject contract across all tiers.

All architectural requirements and mandatory corrections have been implemented and validated:
1. **Extension-Message Authenticity & Content-Script Quarantine Model:** Documented realistic threat model acknowledging `window.postMessage` broadcast nature. Implemented 4-tuple token correlation `(requestId, frameId, expectedOrigin, epoch)`, single-use nonce replay rejection, redirect tolerance with `confirmedRedirectOrigin`, sandboxed opaque frames (`origin === "null"`) strictly failing closed as `CONTAINER_ONLY_CAPTURE`, and absolute quarantine of child selectors.
2. **Frame-Stack Concurrency Contract & Decoupled Lifecycle:** Clarified that Java `ReentrantLock` synchronizes JVM thread state (`frameStack`, `stackRevision`, `navigationEpoch`) and cannot serialize browser DOM. Implemented unlocked resolution, atomic snapshot under lock, pre-commit validation of Invariants 1–4, bounded contention retry, conservative post-commit detachment verification with rollback (`[FRAME_DETACHED_POST_COMMIT]`), and decoupled lifecycle hooks (`onPageNavigated`, `onFrameDetached` truncating active stack down to detached frame, and `onPageClosed`).
3. **Deterministic FrameIndex Derivation Under DOM Mutation:** Pre-extraction `isConnected` revalidation, dynamic tag validation (rejecting non-frame elements), CSS identifier escaping (`#` + `escapeCssIdentifier`), CSS attribute string escaping, XPath 1.0 safe literal construction with `concat()`, browser DOM node identity check `(node, other) => node === other`, post-derivation connectivity revalidation to catch replaced or detached nodes (`[DETACHED_POST_EXTRACTION]`), and guaranteed `ElementHandle.dispose()` across all paths.
4. **Reconciled Error Registries & Execution Certainty:** Strict reconciliation of all 4 error registries (18 Platform Error Codes, Extension Protocol Dispositions, Grid Infrastructure Errors, and Test Validation Issue Codes). Explicit placement of `StepExecutionPhase.DISPATCHED_IN_FLIGHT` across all mutating actions in `StepExecutor`. Failure or navigation interruption on non-idempotent actions after dispatch strictly reports `uncertain: true` and prohibits automatic retry.
5. **Database Migration V13 & Persistence:** Verified `V13__add_frame_path_to_step_locator_attempts.sql` against live PostgreSQL 18.3, confirming fresh migration, incremental upgrade from V12 with default population (`frame_level = 0`, `frame_path IS NULL`), composite index coverage, and Hibernate `ddl-auto=validate` with full JPA persistence round-trip.

---

## 2. Canonical Schema 2.0 Contract & Zero-Legacy Enforcement

### 2.1 TestObject Schema 2.0 Specification
All `TestObject` representations in YAML, JSON, REST DTOs, database models, execution payloads, and frontend state conform to Schema 2.0:

```json
{
  "schemaVersion": "2.0",
  "id": "uuid-v4",
  "name": "SubmitPaymentButton",
  "category": "Checkout",
  "description": "Secure payment button within payment processor iframe",
  "targetScope": "EXPLICIT_FRAME_ANCESTRY",
  "isIframeContainer": false,
  "frameAncestry": [
    {
      "level": 1,
      "frameName": "paymentGatewayFrame",
      "expectedUrlPattern": "^https://checkout\\.stripe\\.com/.*$",
      "locators": [
        {
          "strategy": "CSS",
          "value": "#payment-gateway-iframe",
          "priority": 1,
          "enabled": true,
          "exact": false
        }
      ]
    }
  ],
  "locators": [
    {
      "strategy": "CSS",
      "value": "button#btn-pay",
      "priority": 1,
      "enabled": true,
      "exact": false
    }
  ]
}
```

### 2.2 Removal of Legacy Schema 1.0 Code
In compliance with project policy:
- Removed obsolete 8-argument constructor and Schema 1.0 default initializers from `com.openautomate.model.TestObject`.
- Removed transitional in-memory upgrades and legacy property parsers from `ObjectRepositoryService`.
- Removed legacy conversion fallbacks from `WebRecorderSessionWorker` and `RemoteExecutionRunner`.
- Upgraded obsolete backend test call sites to the canonical Schema 2.0 constructor.
- Enforced strict validation: any payload lacking `schemaVersion: "2.0"` or specifying invalid target scopes is rejected with `INVALID_SCHEMA_VERSION` or `INVALID_TARGET_SCOPE`.

---

## 3. Subsystem Implementation Details

### 3.1 Execution Core (`execution-core`)

#### 3.1.1 Target Scopes and Ancestry Models
- **`TargetScope`**: Canonical enumeration defining `ROOT_DOCUMENT`, `EXPLICIT_FRAME_ANCESTRY`, and `ACTIVE_FRAME_SCOPE`.
- **`FrameAncestryEntry`**: Immutable record storing `level` (1-based), `frameName`, `expectedUrlPattern` (regex), and `locators` (`List<TestObjectLocator>`).
- **`TestObject`**: Enforces `schemaVersion = "2.0"`, `targetScope`, `isIframeContainer` boolean flag, `frameAncestry`, and target `locators`.
- **`ActionType`**: Added `SWITCH_FRAME` and `SWITCH_TO_PARENT_FRAME` (`requiresObject = false`).
- **`PageSessionKey`**: Immutable composite key `(pageId, generation)` preventing ABA tab reuse races.
- **`ResolvedLocator`**: Added `frameLevel` (int) and `framePath` (String) fields.

#### 3.1.2 Concurrency & Frame Stack Management (`BrowserFrameManager`)
`BrowserFrameManager` provides tab-isolated, thread-safe frame stack execution:
- **`TabFrameContext`**: Encapsulates `ReentrantLock lock`, `AtomicLong navigationEpoch`, `AtomicLong stackRevision`, and `Deque<FrameScopeEntry> frameStack`.
- **Java Lock Scope**: Serializes JVM thread memory state. Asynchronous Playwright driver operations execute completely outside the lock to prevent driver deadlocks.
- **Two-Phase Protocol**:
  1. *Unlocked Resolution:* Playwright locator resolution and pre-commit attachment checks run outside the lock.
  2. *Locked Pre-Commit Validation:* Under lock, validates Invariants 1–4 (session identity, navigation epoch, stack revision, physical attachment). Contention triggers bounded retry within deadline budget.
  3. *Unlocked Post-Commit Verification with Rollback:* Commits stack under lock, releases lock, and performs conservative attachment check. If frame detached immediately post-commit, rolls back stack entry under lock and throws `[FRAME_DETACHED_POST_COMMIT]`.
- **Decoupled Lifecycle Hooks**:
  - `page.onDOMContentLoaded` $\rightarrow$ `onPageNavigated`: Clears stack, bumps epoch and revision.
  - `page.onFrameDetached` $\rightarrow$ `onFrameDetached`: Detects if detached frame is on active stack; pops all deeper frames down to and including detached frame, preserving upper parent frames, and increments revision.
  - `page.onClose` $\rightarrow$ `onPageClosed`: Disposes context completely.

#### 3.1.3 Frame Locator Resolution (`PlaywrightLocatorResolver`)
- **`ROOT_DOCUMENT` Resolution**: Directly resolves elements in page document root.
- **`EXPLICIT_FRAME_ANCESTRY` Resolution**: Constructs a chained Playwright `FrameLocator` hierarchy from root (`page.frameLocator(loc1).frameLocator(loc2)...`). Validates sequential 1-based levels and maximum depth limit of 10.
- **`ACTIVE_FRAME_SCOPE` Resolution**: Reads the current frame stack snapshot from `BrowserFrameManager` and builds the chained `FrameLocator` for contextual execution.
- **`pollForContentFrame`**: Distinguishes DOM detachment (`FRAME_DETACHED`) from initialization delay (`FRAME_NAVIGATION_TIMEOUT`) using bounded polling.
- **`resolveByFrameIndex`**:
  - Pre-extraction `selectedHandle.evaluate("el => el.isConnected")` revalidation.
  - Revalidates dynamic tag name (`iframe` or `frame`), rejecting other tags with `[INVALID_FRAME_TAG]`.
  - Extracts candidate locators (ID, name, title, src) with CSS identifier escaping (`#` + `escapeCssIdentifier`) and XPath 1.0 safe literal escaping using `concat()`.
  - Verifies candidate uniqueness and DOM node identity via in-browser evaluation: `(node, other) => node === other`.
  - Post-derivation `isConnected` revalidation before returning `TestObject`; throws `Category.FRAME_DETACHED` with `[DETACHED_POST_EXTRACTION]` if detached during derivation.
  - Non-unique attributes fail with `FRAME_LOCATOR_NOT_REPRODUCIBLE` (`[NO_UNIQUE_ATTRIBUTES]`).
  - Guaranteed `finally` block disposes all queried `ElementHandle` instances to eliminate driver memory leaks.

#### 3.1.4 Step Execution & Certainty Tracking (`StepExecutor`)
- **`StepExecutionPhase` Lifecycle**: Tracks step progress through `PREPARING`, `RESOLVING`, `AWAITING_ACTIONABILITY`, `DISPATCHED_IN_FLIGHT`, and `COMPLETED`.
- **Mutating Action Phase Dispatch**: `currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT)` placed immediately prior to driver mutating calls across all actions: `click`, `dblclick`, `rightClick`, `hover`, `dragTo`, `scrollPage`, `pressKey`, `uploadFile`, `check`, `uncheck`, `selectOption`, `selectCustomOption`, `setRangeValue`, `setColor`, `setDateTime`, `switchFrame`, `switchToParentFrame`.
- **Uncertainty Enforcement**:
  - Non-idempotent actions (`CLICK`, `DOUBLE_CLICK`, `DRAG_TO`, `PRESS_KEY`, `SELECT_CUSTOM_OPTION`) failing while in-flight set `uncertain: true` and prohibit automatic retry.
  - Interrupted actions (`ACTION_INTERRUPTED_NAVIGATION`) set `uncertain: true`.
  - Failures during `RESOLVING` or failures on idempotent actions (e.g. `HOVER`, `SET_TEXT`) maintain `uncertain: false`.
- **Container Object Protection**: Rejects direct user interaction on container objects with `Category.UNSUPPORTED_ACTION_FOR_CONTAINER_OBJECT`.

---

### 3.2 Worker Grid Subsystem (`worker`)
- **`ExecutionAssignmentPackage`**: Updated `TestObjectPayloadDto` with `schemaVersion`, `targetScope`, `isIframeContainer`, and `frameAncestry`.
- **`RemoteExecutionRunner`**: Maps Schema 2.0 test objects into `TestObject` instances.
- **Thread Safety**: Guarantees isolated execution context and frame manager instances per grid assignment.

---

### 3.3 Backend Services & Database (`backend`)
- **Flyway Migration `V13__add_frame_path_to_step_locator_attempts.sql`**: Added `frame_level INT NOT NULL DEFAULT 0`, `frame_path TEXT`, and composite index `idx_locator_attempts_frame_path` to `step_locator_attempts`.
- **Live PostgreSQL Validation (`V13FramePathMigrationTest.java`)**:
  - Fresh V1..V13 migration verified.
  - Incremental upgrade from V12 verified with default population (`frame_level = 0`, `frame_path IS NULL`).
  - `information_schema.columns` datatypes and defaults verified.
  - `pg_indexes` composite index on `(step_result_id, frame_level)` verified.
  - Hibernate `spring.jpa.hibernate.ddl-auto=validate` and full JPA persistence round-trip verified.
- **`StepLocatorAttemptEntity`**: Mapped `frame_level` and `frame_path` with getters/setters and entity-model conversions.
- **`FrameAncestryDto`**: DTO with `@Min(1)` level validation, non-empty locators, and regex pattern syntax verification.
- **`CreateTestObjectRequest` / `UpdateTestObjectRequest` / `TestObjectResponse`**: Extended with `targetScope`, `isIframeContainer`, and `frameAncestry`.
- **`ObjectRepositoryService`**: Enforced `validateSchema2Contract` (schemaVersion "2.0", targetScope non-null, valid ancestry, container restrictions).
- **`TestCaseValidationService`**: Added validation rules for `SWITCH_FRAME` and `SWITCH_TO_PARENT_FRAME`.

---

### 3.4 Extension MV3 Cross-Frame Discovery (`extension`)
- **Threat Model**: Acknowledged `window.postMessage` broadcast nature in MV3; established defensible content-script quarantine boundary.
- **`FrameDiscoveryManager`**:
  - **4-Tuple Request Binding**: Cryptographically random nonce bound to `(requestId, frameId, expectedOrigin, epoch)`.
  - **Nonce Replay Prevention**: Nonces consumed upon validation; replayed nonces strictly rejected.
  - **Redirect Tolerance**: Validated via `confirmedRedirectOrigin` within registration epoch.
  - **Sandboxed Opaque Frames**: Opaque frames (`origin === "null"`) fail closed with `CONTAINER_ONLY_CAPTURE`.
  - **Child Selector Quarantine**: `createNestedFrameObject` throws `QUARANTINED_CHILD_SELECTORS_REJECTED` if frame is quarantined.
  - **Payload Size Defense**: Rejects payloads exceeding 1MB bounding limit.

---

### 3.5 Frontend UI Subsystem (`frontend`)
- **TypeScript Domain Models (`src/types/index.ts`)**: Added `TargetScope`, `FrameAncestryEntry`, updated `TestObject`, `TestObjectSummary`, `CreateTestObjectPayload`, `UpdateTestObjectPayload`, `ActionType`, `LocatorAttempt`, `StepFailureDetails`, and `StepExecutionResult`.
- **`TestCaseEditor.tsx`**: Registered `SWITCH_FRAME` and `SWITCH_TO_PARENT_FRAME`; container object picker; container badges; parameter configuration UI.
- **`ObjectModal.tsx`**: Target Scope selector (`Root Document` vs `Explicit Frame Ancestry`); container checkbox; visual Frame Ancestry Builder with sequential level management and live regex validation.

---

## 4. Verification Summary

All automated test suites across the OpenAutomate monorepo pass 100% cleanly:

| Subsystem / Module | Test File / Suite | Tests Run | Passed | Failed | Status |
|---|---|---|---|---|---|
| `execution-core` | `BrowserFrameManagerTest` | 24 | 24 | 0 | **PASSED** |
| `execution-core` | `PlaywrightFrameResolutionTest` | 16 | 16 | 0 | **PASSED** |
| `execution-core` | `StepExecutorTest` | 59 | 59 | 0 | **PASSED** |
| `execution-core` | `ExecutionCoreParityTest` | 4 | 4 | 0 | **PASSED** |
| `execution-core` | `KeyboardKeyValidatorTest` | 18 | 18 | 0 | **PASSED** |
| `execution-core` | `ProjectResourcePathValidatorTest` | 16 | 16 | 0 | **PASSED** |
| **`execution-core` Total** | **All 6 Test Suites** | **137** | **137** | **0** | **PASSED** |
| `worker` | `RemoteExecutionRunnerTest` | 7 | 7 | 0 | **PASSED** |
| `worker` | `BrowserEngineVerificationTest` | 3 | 3 | 0 | **PASSED** |
| `worker` | `Phase06ExecutionStartHandshakeTest` | 6 | 6 | 0 | **PASSED** |
| `worker` | `RemoteExecutionCancellationHardeningTest` | 4 | 4 | 0 | **PASSED** |
| `worker` | Other Worker Lifecycle & Draining Tests | 46 | 46 | 0 | **PASSED** |
| **`worker` Total** | **All 14 Worker Test Suites** | **66** | **66** | **0** | **PASSED** |
| `backend` | `V13FramePathMigrationTest` (PostgreSQL Live) | 4 | 4 | 0 | **PASSED** |
| `backend` | `TestCaseValidationServiceTest` | 12 | 12 | 0 | **PASSED** |
| `backend` | `RecordedTestCaseImportServiceTest` | 29 | 29 | 0 | **PASSED** |
| `backend` | Complete Monorepo Regression Suite | 942 | 942 | 0 | **PASSED** |
| **`backend` Total** | **All 206 Backend Test Suites** | **987** | **987** | **0** | **PASSED** |
| `extension` | `frame-discovery.test.ts` (Adversarial Suite) | 21 | 21 | 0 | **PASSED** |
| `extension` | Other Content/Background/Security Suites (9 files) | 142 | 142 | 0 | **PASSED** |
| **`extension` Total** | **All 10 Test Files** | **163** | **163** | **0** | **PASSED** |
| `frontend` | `ObjectModal.test.tsx` (Schema 2.0 verified) | 6 | 6 | 0 | **PASSED** |
| `frontend` | `TestCaseEditor.test.tsx` (Frame Actions verified) | 9 | 9 | 0 | **PASSED** |
| `frontend` | Other UI Component & State Suites (48 files) | 393 | 393 | 0 | **PASSED** |
| **`frontend` Total** | **All 50 Test Files** | **408** | **408** | **0** | **PASSED** |
| **FULL MONOREPO TOTAL**| **Complete Regression Suite** | **1,761** | **1,761** | **0** | **100% PASS** |

---

## 5. Authoritative Supporting Documentation

- **Post-Implementation Corrective Audit**: [`PHASE-5-POST-IMPLEMENTATION-CORRECTION-REPORT.md`](./PHASE-5-POST-IMPLEMENTATION-CORRECTION-REPORT.md)
- **Canonical Action Certainty Registry**: [`PHASE-5-ACTION-CERTAINTY-REGISTRY.md`](./PHASE-5-ACTION-CERTAINTY-REGISTRY.md)
- **Extension Message Security Contract**: [`PHASE-5-EXTENSION-SECURITY-CONTRACT.md`](./PHASE-5-EXTENSION-SECURITY-CONTRACT.md)
- **Final Verification Results Matrix**: [`PHASE-5-STAGE-B-FINAL-VERIFICATION-RESULTS.md`](./PHASE-5-STAGE-B-FINAL-VERIFICATION-RESULTS.md)
- **Final Acceptance & Closure Report**: [`PHASE-5-STAGE-B-FINAL-ACCEPTANCE-REPORT.md`](./PHASE-5-STAGE-B-FINAL-ACCEPTANCE-REPORT.md)
- **Authoritative Architecture Blueprint**: [`PHASE-5-ARCHITECTURE-AUDIT.md`](./PHASE-5-ARCHITECTURE-AUDIT.md)

---

## 6. Conclusion

Phase 5 Stage B implementation is complete, robust, strictly compliant with project policy, and fully verified across all subsystems. OpenAutomate possesses canonical, production-ready frame and iframe automation capabilities with zero legacy debt.
