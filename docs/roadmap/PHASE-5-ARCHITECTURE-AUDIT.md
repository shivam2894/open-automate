# OpenAutomate — Phase 5 Canonical Architecture & Implementation Blueprint
## Frames and Iframes (Immutable FrameLocator Chains, Explicit Scoping & Tab Isolation)

**Document ID**: `OA-AUDIT-2026-PHASE-5-REV11`  
**Phase**: Phase 5 — Frames and Iframes  
**Stage**: Stage B — Full Implementation, Testing & Verification  
**Status**: STAGE B & POST-IMPLEMENTATION AUDIT COMPLETE — 1,789/1,789 MONOREPO TESTS PASSED (100% PASS)  
**Date**: November 19, 2026  
**Authoritative Baseline**: `docs/roadmap/PHASE-5-ARCHITECTURE-AUDIT.md` (Revision `OA-AUDIT-2026-PHASE-5-REV11`)  
**Mandatory Development Policy**: STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK  

---

## 1. Executive Summary & Document Metadata

Phase 5 of the OpenAutomate Browser Interaction Capability Expansion establishes native, deterministic, and resilient support for **Frames and Iframes (`<iframe>` and `<frame>`)**.

Under the non-negotiable policy of **STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK**, this REV11 blueprint provides the final, technically reconciled canonical architecture across all platform layers (`execution-core`, `backend`, `worker`, `extension`, and `frontend`):

1. **Canonical Domain & Container Contract**:
   - Establishes TestObject Schema `"2.0"` as the sole canonical contract with mandatory `targetScope` (`ROOT_DOCUMENT`, `EXPLICIT_FRAME_ANCESTRY`, `ACTIVE_FRAME_SCOPE`) and mandatory `isIframeContainer: boolean`.
   - **Zero Backward Compatibility**: No Schema 1.0 support, no automatic in-memory upgrades, and no silent defaults. Missing mandatory fields or unsupported schema versions produce immediate, explicit validation failures (`UNSUPPORTED_SCHEMA_VERSION`, `MISSING_MANDATORY_FIELD`).
   - **Mandatory Container Locators**: A frame container TestObject (`isIframeContainer: true`) MUST possess at least one enabled locator targeting the actual `<iframe>` or `<frame>` DOM element in its parent document.
   - `SWITCH_FRAME(targetObjectId)` strictly resolves the container locator in the parent document and switches browsing context to its child frame, rejecting non-container objects at validation and runtime with `INVALID_CONTAINER_OBJECT`.
   - Interactive element actions strictly reject container objects with `UNSUPPORTED_ACTION_FOR_CONTAINER_OBJECT`.
2. **Unified Bounded Frame Readiness Contract**:
   - Unifies all frame resolution pathways (explicit ancestry, container switching, and dynamic `frameIndex` derivation) under a bounded readiness contract.
   - Strictly distinguishes uninitialized content frames (`contentFrame() == null` on attached owner element, polled monotonically up to step deadline before failing with `FRAME_NAVIGATION_TIMEOUT`) from physical DOM detachment (`isDetached() == true` or `!isConnected`, failing immediately with `FRAME_DETACHED`).
3. **Deterministic `frameIndex` Selection & Escaping Precision (DEF-25)**:
   - Revalidates `isConnected` before attribute extraction, revalidates browser-side DOM node identity (`selectedHandle.evaluate("(node, other) => node === other", candidateHandle)`) for each candidate, never silently replaces unexpected tags with `iframe`, skips unsafe XPath characters, and guarantees `ElementHandle` disposal across every exit path.
   - Segregates CSS identifier escaping (`escapeCssIdentifier`), CSS quoted-string attribute escaping (`escapeCssString`), and XPath literal construction (`escapeXPathLiteral` with `concat()`).
4. **Concurrent Frame-Stack Concurrency Protocol (DEF-23)**:
   - Introduces monotonic `stackRevision` per page session, incremented under lock on every stack mutation (push, pop, clear).
   - Atomically captures stack snapshot, `navigationEpoch`, and `stackRevision` under lock; resolves Playwright chains outside the lock.
   - Revalidates `navigationEpoch` and `stackRevision` prior to commit; on concurrent stack mutation conflict, safely re-snapshots and re-resolves within the remaining step budget.
5. **Bidirectional Extension Origin Trust Model (DEF-24)**:
   - Child receiver strictly validates `event.source === window.parent`, nonces, child epochs, and parent origin.
   - Parent receiver strictly validates `event.source === targetIframe.contentWindow`, child origin against `iframe.src`, nonces, request IDs, and parent epochs.
   - Opaque-origin sandboxed frames (`origin === "null"` with required `targetOrigin = "*"`) are documented as unauthenticated; child payload selectors are strictly forbidden from being trusted, enforcing parent-side container verification fallback (`CONTAINER_ONLY_CAPTURE` / `UNINSPECTABLE_FRAME`).
6. **Reconciled Error & Multi-Tier Registries (DEF-22)**:
   - Formally registers `LOCATOR_TIMEOUT` (target element timeout in resolved browsing context) and `EXECUTION_ERROR` (unclassified driver error) in the Normative Platform Error Registry.
   - Four distinct registries: Platform Error Codes (18 codes), Extension Protocol Dispositions & Inspection States, Worker Grid Infrastructure Errors, and Test Validation Issue Codes.
7. **Action Interruption State Machine**:
   - Tracks atomic dispatch phases: `PREPARING` $\rightarrow$ `RESOLVING` $\rightarrow$ `AWAITING_ACTIONABILITY` $\rightarrow$ `DISPATCHED_IN_FLIGHT` $\rightarrow$ `COMPLETED`.
   - Guarantees `uncertain: false` only before dispatch. Once in flight, navigation interruption strictly fails with `ACTION_INTERRUPTED_NAVIGATION` (`uncertain: true`, outcome `FAILED`). Automatic retry is strictly prohibited.
8. **Conservative URL Normalization & Decoupled Privacy**:
   - Normalizes only safe components (scheme lowercase, host Punycode, default port stripping, unreserved percent-encoding). Strictly preserves consecutive path slashes, query parameter order and repeated keys, and SPA hash fragments. Telemetry sanitization strictly decoupled from matching.
9. **Verified Database Lineage & Subsystem Execution**:
   - Confirmed `step_locator_attempts` was created in `V1__init_openautomate_platform.sql` (lines 836–850) with FK `step_result_id`. Target is `V13__add_frame_path_to_step_locator_attempts.sql`.
   - Clearly separates Playwright Java engine capabilities (Chromium, Firefox, WebKit) from Chrome MV3 extension capabilities. Categorizes test matrices as planned Stage B verification specifications.

---

## 2. Non-Normative Revision Change Log (REV1 through REV11 Consolidation)

*This section documents the engineering defects resolved across prior revisions to arrive at the canonical REV11 architecture. Normative sections contain only active specifications.*

| Revision / Finding | Category | Defect Description | Canonical Resolution in REV11 |
|---|---|---|---|
| **REV11 / DEF-22** | Error Registry | Section 7.3 returned `LOCATOR_TIMEOUT` for element timeout, but code was not defined in the Platform Error Registry. | Formally registered `LOCATOR_TIMEOUT` and `EXECUTION_ERROR` in the Normative Platform Error Registry with explicit subsystem, category, trigger conditions, retryability, uncertainty, and diagnostic fields. |
| **REV11 / DEF-23** | Concurrency | `BrowserFrameManager` validated only `navigationEpoch` before committing frame switch, permitting concurrent stack mutations (`SWITCH_TO_PARENT_FRAME`, reset, racing switch) to corrupt the stack. | Added monotonic `stackRevision`. Atomically captures stack snapshot, `navigationEpoch`, and `stackRevision` under lock. Revalidates all invariants before commit. Safely re-resolves within remaining step budget on stack mutation conflict. |
| **REV11 / DEF-24** | Security | Section 11.2 described reading `MessageEvent.origin` but lacked complete bidirectional authorization and clear rules for opaque-origin sandboxed frames. | Specified full bidirectional trust model: child verifies `event.source === window.parent` and parent origin; parent verifies `event.source === targetIframe.contentWindow` and child origin. Opaque-origin sandboxed frames (`targetOrigin = "*"`) cannot authenticate payloads; child selectors forbidden, enforcing parent container fallback. |
| **REV11 / DEF-25** | Reproducibility | `resolveByFrameIndex` lacked revalidation of node connectivity during derivation, silently defaulted unexpected tags to `iframe`, and lacked handle disposal in failure branches. | Revalidates `isConnected` before attribute extraction; revalidates DOM node identity (`node === other`) for each candidate; fails deterministically with `FRAME_LOCATOR_NOT_REPRODUCIBLE` on unexpected tags; skips unsafe XPath characters; guarantees `dispose()` across all exit paths. |
| **REV10 / Finding A** | Container Locators | Consistency report claimed container objects have empty locators, contradicting blueprint Section 6.1 and 6.2. | Reconciled: Container TestObjects (`isIframeContainer: true`) MUST possess $\ge 1$ enabled locator identifying the `<iframe>` or `<frame>` element in parent DOM. `SWITCH_FRAME` resolves container locator; interactive element actions reject it. |
| **REV10 / Finding B** | Zero Backward Compat | Consistency report described in-memory upgrade of Schema 1.0 objects and silent defaults for mandatory fields. | Purged all backward compatibility: Schema 2.0 is the sole contract. Missing or invalid `schemaVersion`, `targetScope`, or `isIframeContainer` strictly fails validation with explicit errors. |
| **REV10 / Finding C** | Multi-Tier Registries | 16-code registry did not cover test matrix outcomes (`UNINSPECTABLE_FRAME`, `DROPPED`, `LEASE_EXPIRED`, 500ms discovery TTL). | Structured into 4 distinct registries: Platform Error Codes, Extension Protocol Dispositions & Inspection States, Worker Grid Infrastructure Errors, and Test Validation Issue Codes. Disambiguated 500ms discovery TTL as `DISCOVERY_TIMEOUT`. |
| **REV10 / Finding D** | Database Lineage | Prior audits disagreed on whether `step_locator_attempts` was created in V1 or V11, and used incorrect foreign key column name. | Inspected repository: `step_locator_attempts` created in `V1__init_openautomate_platform.sql` with FK `step_result_id`. Active head is V12. Phase 5 target confirmed as `V13__add_frame_path_to_step_locator_attempts.sql`. |
| **REV10 / Finding E** | Frame Readiness | `ElementHandle.contentFrame() == null` was checked once or conflated with detachment; lacked unified readiness loop. | Established unified bounded readiness contract: bounded polling wait for `contentFrame() != null` on attached owner, distinguishing initialization timeout (`FRAME_NAVIGATION_TIMEOUT`) from physical removal (`FRAME_DETACHED`). |
| **REV10 / Finding F** | Escaping Contexts | Naively applied CSS identifier escaping inside quoted attribute strings (`[name="..."]`), corrupting dots and colons. | Separated CSS identifier escaping (`escapeCssIdentifier`), CSS quoted attribute escaping (`escapeCssString`), and XPath literal construction (`escapeXPathLiteral` with `concat()`). Verified browser-side DOM identity. |
| **REV10 / Finding G** | Interruption Certainty | Inferred action interruption certainty from exception messages rather than execution-layer dispatch state. | Established atomic dispatch state machine (`PREPARING` $\rightarrow$ `RESOLVING` $\rightarrow$ `AWAITING_ACTIONABILITY` $\rightarrow$ `DISPATCHED_IN_FLIGHT` $\rightarrow$ `COMPLETED`). Guarantees `uncertain: false` only before dispatch. Prohibits auto-retry. |
| **REV10 / Finding H** | URL Normalization | Incomplete test vectors and underspecified normalization rules. | Specified canonical algorithm with 10 explicit test vectors covering scheme/host case, IDN Punycode, default ports, path slashes, dot segments, percent-encoding, query ordering, SPA hash routing, userinfo, and opaque URLs. |
| **REV10 / Finding I** | Capability Claims | Contained unbenchmarked `<0.1ms` FrameLocator claim; conflated engine parity with extension support. | Removed `<0.1ms` claim. Distinguished Playwright engine support (Chromium, Firefox, WebKit) from extension support (Chrome MV3 only). Categorized test matrices as planned Stage B specifications. |
| **DEF-01** (REV8) | Reproducibility | Positional XPath (`iframe[1]`) was emitted for anonymous iframes, defeating `FRAME_LOCATOR_NOT_REPRODUCIBLE`. | Completely removed structural XPath from executable candidates. If no attribute candidate is unique in parent DOM, throws `FRAME_LOCATOR_NOT_REPRODUCIBLE`. |
| **DEF-02** (REV8) | Concurrency | Frame-manager lock held during Playwright resolution caused permanent deadlock with navigation callbacks. | Decoupled resolution from lock. Resolution runs unlocked. Lock held only for brief read snapshots and atomic pre-commit push verified against monotonic navigation epochs. |
| **DEF-03** (REV8) | Driver Exceptions | Claimed driver string checks were eliminated, but Playwright Java 1.49.0 only exposes `PlaywrightException` and `TimeoutError`. | Audited public API surface. Prioritized public typed checks. Isolated driver string matching as explicit, version-pinned heuristics in `PlaywrightErrorClassifier`. |
| **DEF-04** (REV8) | Lifecycle Errors | Conflated missing frame manager registration on open pages with `PAGE_CLOSED`. | Reconciled lookup: physical page closure maps to `PAGE_CLOSED`; open page without registration maps to `FRAME_CONTEXT_NOT_AVAILABLE`; stale generation maps to `PAGE_CLOSED` with `STALE_PAGE_GENERATION`. |
| **DEF-05** (REV8) | Extension Protocol | Ping had child epoch, but pong had parent epoch without echoing child epoch. Trusted payload origins. | Symmetrically include `childDocumentEpoch` and `parentDocumentEpoch` in schemas. Child validates echoed `childDocumentEpoch`. Origins derived strictly from `MessageEvent.origin`. |
| **DEF-06** (REV8) | URL Routes | Collapsed path slashes, stripped fragments, and sorted query parameters, mutating SPA routes. | Conservative normalization preserves consecutive slashes, retains hash fragments, and preserves query parameter order. Decoupled telemetry scrubbing from matching. |
| **DEF-07** (REV8) | Frame Polling | Mapped `associated == null \|\| associated.isDetached()` broadly to `FRAME_DETACHED`. | Monotonic bounded polling wait for content frame initialization distinguishes initialization timeout from physical detachment. |
| **DEF-08** (REV8) | Action Safety | Allowed automatic retry on navigation interruption, risking duplicate execution of non-idempotent actions. | Prohibited automatic retry. Emits `ACTION_INTERRUPTED_NAVIGATION` with outcome `FAILED` (`uncertain: true`). |
| **DEF-09** (REV8) | DOM Identity | Hardcoded `iframe` tag name; assumed Java `ElementHandle.equals()` proves browser DOM node identity. | Dynamic tag detection (`iframe` and `frame`). Browser-side DOM node equality verified via `selectedHandle.evaluate("(node, other) => node === other", candidateHandle)`. |
| **DEF-10** (REV8) | Error Table | Unregistered error codes used in narrative and test cases. | Consolidated normative error registry defining all platform error codes. |
| **DEF-11** (REV8) | Cross-Browser | Conflated Playwright execution parity with extension discovery parity across Firefox and WebKit. | Differentiated Playwright engine execution from Chrome MV3 extension discovery. |
| **DEF-12** (REV8) | Container Contract | Contradictory rules on whether element objects could be passed to `SWITCH_FRAME`. | `SWITCH_FRAME(targetObjectId)` strictly rejects non-container objects (`isIframeContainer: false`) with `INVALID_CONTAINER_OBJECT`. `isIframeContainer: boolean` made mandatory in Schema v2.0. |

---

## 3. Preserved Architecture Decisions

1. **Explicit `TargetScope` Enum**: `ROOT_DOCUMENT`, `EXPLICIT_FRAME_ANCESTRY`, `ACTIVE_FRAME_SCOPE`.
2. **TestObject Schema Version**: Version `"2.0"`. Missing mandatory fields strictly rejected.
3. **Immutable Declarative Frame Ancestry**: Ordered collection of `FrameAncestryEntry`.
4. **Root-Relative Explicit Ancestry Resolution**: `EXPLICIT_FRAME_ANCESTRY` always resolves from page root.
5. **Progressive Drill-Down for `SWITCH_FRAME`**: Resolves relative to current active scope.
6. **Per-Tab Frame Isolation**: Frame stacks partitioned by authoritative `PageSessionKey`.
7. **Strict Ambiguity Failure**: Never advance to another candidate on ambiguity.
8. **Separate Extension and Playwright Recorder Pathways**: Clear event provenance.
9. **Shared `execution-core` Implementation**: Identical resolver for Control Plane and Worker Grid.
10. **Zero Speculative Caching**: Playwright native handles are never retained across steps.

---

## 4. Current Architecture Inventory & Inspected Files

The source audit verified the active implementation across all subsystems:

- `execution-core`:
  - `TestObject.java`, `TestObjectLocator.java`, `LocatorStrategy.java`, `ActionType.java`
  - `PlaywrightLocatorResolver.java`, `BrowserSessionContext.java`, `BrowserTabManager.java`
  - `StepExecutor.java`, `ExecutionAssignmentPackage.java`
- `openautomate-backend`:
  - `ObjectRepositoryService.java`, `TestCaseValidationService.java`, `ExecutionService.java`
  - `WebSpySessionService.java`, `WebRecorderSessionWorker.java`, `RecordedTestCaseImportService.java`
  - `V1__init_openautomate_platform.sql`, `V12__expand_execution_artifacts_type_for_downloads.sql`
- `openautomate-worker`:
  - `RemoteExecutionRunner.java`, `WorkerLifecycleManager.java`
- `openautomate-browser-extension`:
  - `manifest.json`, `service-worker.ts`, `locator-engine.ts`, `spy-agent.ts`, `recorder-agent.ts`, `spy-hud.ts`
- `openautomate-frontend`:
  - `types/index.ts`, `ObjectModal.tsx`, `TestCaseEditor.tsx`, `WebSpySection.tsx`

---

## 5. Canonical Object Scope Model (`TargetScope`)

```java
package com.openautomate.model;

public enum TargetScope {
    ROOT_DOCUMENT,             // Strictly top-level document; ignores active frame stack
    EXPLICIT_FRAME_ANCESTRY,   // Evaluated through its declared frameAncestry chain from root
    ACTIVE_FRAME_SCOPE         // Dynamically inherits the active tab's frame stack
}
```

### 5.1 Scoping Rules & Invariants

1. **`ROOT_DOCUMENT`**:
   - `frameAncestry` must be empty (`null` or `size == 0`).
   - Resolution strictly targets the root `Page`. A preceding `SWITCH_FRAME` step has zero effect on this object.
2. **`EXPLICIT_FRAME_ANCESTRY`**:
   - `frameAncestry` must contain $\ge 1$ entry.
   - Resolves starting from root `Page` through its declared chain. Completely immune to active frame stack.
3. **`ACTIVE_FRAME_SCOPE`**:
   - `frameAncestry` must be empty (`null` or `size == 0`).
   - Resolves within the active tab's current frame stack. Used for reusable contextual elements (e.g. standard modal dialog buttons).
4. **Step-Level Override**:
   - `TestStep.parameters.scopeOverride`: `"ROOT_DOCUMENT"` or `"ACTIVE_FRAME_SCOPE"`. Overrides the object's default scope for that single step.

---

## 6. Canonical Domain and Data Contracts

### 6.1 Authoritative Field-Level Contract Table

| Contract Entity | Field Name | Type | Mandatory? | Null / Empty / Missing Semantics | Cross-Layer Mapping |
|---|---|---|---|---|---|
| **`TestObject`** | `schemaVersion` | `String` | Yes | Must be `"2.0"`. Missing or other value throws `TestObjectValidationException`. | Backend, Worker, Frontend, Extension |
| | `id` | `String` | Yes | Unique UUID or kebab-case identifier. Missing/blank throws validation error. | Backend, Worker, Frontend, Extension |
| | `name` | `String` | Yes | 1–120 characters matching `NAME_PATTERN`. Missing/blank throws validation error. | Backend, Worker, Frontend, Extension |
| | `description` | `String` | No | Optional human-readable description. Null if omitted. | Backend, Frontend |
| | `category` | `String` | No | Optional classification tag. Null if omitted. | Backend, Frontend |
| | `targetScope` | `TargetScope` | Yes | Enum: `ROOT_DOCUMENT`, `EXPLICIT_FRAME_ANCESTRY`, `ACTIVE_FRAME_SCOPE`. Missing throws validation error. | Backend, Worker, Frontend, Extension |
| | `isIframeContainer` | `Boolean` | Yes | True if object represents an `<iframe>` or `<frame>` container element. Missing throws validation error. | Backend, Worker, Frontend, Extension |
| | `frameAncestry` | `List<FrameAncestryEntry>` | Cond. | Mandatory ($\ge 1$ entries) if `EXPLICIT_FRAME_ANCESTRY`; must be empty otherwise. | Backend, Worker, Frontend, Extension |
| | `locators` | `List<TestObjectLocator>` | Yes | Non-empty list ($\ge 1$ enabled locator). Missing/empty throws validation error. | Backend, Worker, Frontend, Extension |
| **`FrameAncestryEntry`** | `level` | `int` | Yes | 1-based sequential depth (1, 2, ...). Non-sequential or $>10$ throws `INVALID_FRAME_ANCESTRY`. | Backend, Worker, Frontend, Extension |
| | `frameName` | `String` | No | Optional informational label or DOM `name`/`id` attribute. Null if omitted. | Backend, Worker, Frontend, Extension |
| | `expectedUrlPattern`| `String` | No | Optional regular expression constraint. If present, validated on save; null if omitted. | Backend, Worker, Frontend, Extension |
| | `locators` | `List<TestObjectLocator>` | Yes | Non-empty list ($\ge 1$ enabled locator) identifying container in parent DOM. | Backend, Worker, Frontend, Extension |
| **`PageSessionKey`** | `pageId` | `String` | Yes | Non-null, non-blank tab/page identifier (e.g. `"main"`, `"tab-1"`). | `execution-core`, Worker |
| | `generation` | `long` | Yes | Monotonically increasing generation ($\ge 1$) allocated by `BrowserTabManager`. | `execution-core`, Worker |

### 6.2 Strict Container Validation Rules

1. **Mandatory Field Invariant**: In Schema v2.0, `isIframeContainer` is mandatory. A missing or null field strictly throws `TestObjectValidationException("Missing mandatory field: isIframeContainer")`.
2. **Action Exclusion**: If `isIframeContainer == true`, the object is strictly rejected when passed to interactive element actions (`CLICK`, `SET_TEXT`, `HOVER`, `DOUBLE_CLICK`, `RIGHT_CLICK`, `CLEAR`, `PRESS_KEY`), throwing **`UNSUPPORTED_ACTION_FOR_CONTAINER_OBJECT`**.
3. **`SWITCH_FRAME` Exclusive Target**: `SWITCH_FRAME(targetObjectId: ...)` accepts **only** TestObjects with `isIframeContainer == true`. If an element object (`isIframeContainer == false`) is passed, test case validation and runtime execution reject it with **`INVALID_CONTAINER_OBJECT`**.
4. **Locators Mandatory on Container**: A container TestObject MUST possess a non-empty `locators` list ($\ge 1$ enabled locator) that identifies the `<iframe>` or `<frame>` DOM element itself in its parent browsing context (e.g. `iframe#payment-frame`, `iframe[name='stripe']`). `isIframeContainer: true` signifies that the object represents the frame boundary; it does **not** mean locators are empty or omitted. When `SWITCH_FRAME(targetObjectId)` is called, the execution engine resolves these locators in the parent document to locate the container element before switching browsing context. Interactive element actions reject container objects because actions interact with elements inside the frame, not the frame container itself.

### 6.3 Canonical YAML Examples

#### Example 1: Standard Element with Explicit Frame Ancestry (Schema 2.0)
```yaml
schemaVersion: "2.0"
id: "obj-stripe-card-cvc"
name: "Stripe Card CVC Input"
description: "CVC input field inside Stripe payment nested iframe"
category: "Payment"
targetScope: "EXPLICIT_FRAME_ANCESTRY"
isIframeContainer: false
frameAncestry:
  - level: 1
    frameName: "stripe-elements-container"
    expectedUrlPattern: "https://js\\.stripe\\.com/v3/.*"
    locators:
      - strategy: "CSS"
        value: "iframe[name^='__privateStripeFrame']"
        priority: 1
        enabled: true
      - strategy: "XPATH"
        value: "//iframe[contains(@src, 'js.stripe.com')]"
        priority: 2
        enabled: true
locators:
  - strategy: "CSS"
    value: "input[name='cvc']"
    priority: 1
    enabled: true
  - strategy: "XPATH"
    value: "//input[@autocomplete='cc-csc']"
    priority: 2
    enabled: true
createdAt: "2026-11-19T02:00:00Z"
updatedAt: "2026-11-19T02:00:00Z"
```

#### Example 2: Root-Level Iframe Container TestObject
```yaml
schemaVersion: "2.0"
id: "container-payment-frame"
name: "Payment Gateway Container"
description: "Top-level payment gateway iframe container for SWITCH_FRAME actions"
category: "Payment"
targetScope: "ROOT_DOCUMENT"
isIframeContainer: true
frameAncestry: []
locators:
  - strategy: "CSS"
    value: "iframe#payment-frame"
    priority: 1
    enabled: true
createdAt: "2026-11-19T02:00:00Z"
updatedAt: "2026-11-19T02:00:00Z"
```

### 6.4 Strict Zero Backward Compatibility & Rejection Policy

1. **Schema 2.0 Only**: Schema `"2.0"` is the sole canonical contract across all modules (`execution-core`, `backend`, `worker`, `extension`, `frontend`). Schema 1.0 is completely retired. Any payload with missing `schemaVersion` or `schemaVersion != "2.0"` is rejected immediately with `TestObjectValidationException` (`UNSUPPORTED_SCHEMA_VERSION`).
2. **No Automatic In-Memory Upgrades**: The platform does not silently convert, migrate, or adapt legacy Schema 1.0 payloads.
3. **No Silent Field Defaults**: Mandatory fields (`schemaVersion`, `targetScope`, `isIframeContainer`, `locators`) MUST be present. If `targetScope` or `isIframeContainer` is omitted, validation strictly fails with `MISSING_MANDATORY_FIELD` (`targetScope` is NOT defaulted to `ROOT_DOCUMENT`; `isIframeContainer` is NOT defaulted to `false`).
4. **Locators Must Target Container in Parent**: If `isIframeContainer == true`, the locators list must resolve to an `HTMLIFrameElement` or `HTMLFrameElement` in the parent document. Supplying an empty locators list fails validation with `MISSING_MANDATORY_FIELD` (`locators`).
createdAt: "2026-11-19T02:00:00Z"
updatedAt: "2026-11-19T02:00:00Z"
```

---

## 7. PlaywrightLocatorResolver & Error Classification

### 7.1 Monotonic Clock Timeout Accounting

Resolution deadlines are governed strictly by monotonic `System.nanoTime()`:

```java
long deadlineNano = System.nanoTime() + ((long) overallTimeoutMs * 1_000_000L);
```

Before attempting candidate $i$, the remaining budget is computed:
```java
long remainingNanos = deadlineNano - System.nanoTime();
if (remainingNanos <= 0) {
    throw new LocatorResolutionException(testObject.getId(), testObject.getName(),
            "FRAME_NAVIGATION_TIMEOUT", "Total step timeout budget exhausted during frame resolution");
}
long remainingMs = Math.max(1, remainingNanos / 1_000_000L);
long perCandidateTimeoutMs = Math.min(remainingMs, candidateTimeoutConfigMs);
```

Candidate attachment timeout (`TimeoutError`) indicates candidate absence within that candidate's slice, NOT overall step timeout. If a candidate times out but `deadlineNano - System.nanoTime() > 0`, the resolver advances cleanly to the next candidate.

### 7.2 Six-Stage Resolution Pipeline

```java
Frame currentFrame = page.mainFrame();
for (FrameAncestryEntry entry : testObject.getFrameAncestry()) {
    boolean levelResolved = false;
    
    for (TestObjectLocator candidate : entry.getEnabledLocators()) {
        long candidateRemainingNanos = deadlineNano - System.nanoTime();
        if (candidateRemainingNanos <= 0) break;
        long candidateTimeoutMs = Math.min(candidateRemainingNanos / 1_000_000L, perCandidateTimeoutMs);

        // Stage 1: Candidate Attachment Wait
        Locator candidateOwner = currentFrame.locator(candidate.getValue());
        try {
            candidateOwner.waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.ATTACHED)
                    .setTimeout(candidateTimeoutMs));
        } catch (TimeoutError te) {
            continue; // Candidate absent in this slice; advance to next candidate
        } catch (PlaywrightException pe) {
            throw PlaywrightErrorClassifier.classify(
                    ResolutionStage.FRAME_OWNER_WAIT, ActionType.RESOLVE,
                    TargetType.FRAME_OWNER, pe, sessionContext, page, currentFrame);
        }

        // Stage 2: Snapshot Uniqueness Verification
        int count = candidateOwner.count();
        if (count == 0) continue;
        if (count > 1) {
            throw new LocatorResolutionException(testObject.getId(), testObject.getName(),
                    "FRAME_AMBIGUOUS", String.format("Frame selector '%s' matched %d elements at level %d",
                    candidate.getValue(), count, entry.getLevel()));
        }

        // Stage 3: Exact Iframe Owner Association & Content Frame Polling
        ElementHandle ownerHandle = null;
        try {
            ownerHandle = candidateOwner.elementHandle(new Locator.ElementHandleOptions().setTimeout(candidateTimeoutMs));
            if (ownerHandle == null) continue;
            
            Frame associated = pollForContentFrame(ownerHandle, deadlineNano);
            if (associated == null) {
                throw new LocatorResolutionException(testObject.getId(), testObject.getName(),
                        "FRAME_NAVIGATION_TIMEOUT", "Content frame failed to commit a document within timeout budget");
            }
            if (associated.isDetached()) {
                throw new LocatorResolutionException(testObject.getId(), testObject.getName(),
                        "FRAME_DETACHED", "Browsing context physically detached during association");
            }

            // Stage 4: URL Constraint Matching (Optional)
            validateUrlConstraintIfPresent(entry, associated);

            currentFrame = associated;
            levelResolved = true;
            break;
        } finally {
            if (ownerHandle != null) ownerHandle.dispose();
        }
    }

    if (!levelResolved) {
        if (System.nanoTime() >= deadlineNano) {
            throw new LocatorResolutionException(testObject.getId(), testObject.getName(),
                    "FRAME_NAVIGATION_TIMEOUT", "Resolution budget exhausted while finding frame level " + entry.getLevel());
        }
        throw new LocatorResolutionException(testObject.getId(), testObject.getName(),
                "FRAME_NOT_FOUND", "No enabled locator resolved to an attached frame at level " + entry.getLevel());
    }
}

// Stage 5 & 6: Root Target Element Locator in Resolved Frame Context
Locator targetLocator = currentFrame.locator(targetCandidate.getValue());

/**
 * Unified bounded readiness polling for content frame initialization.
 * Distinguishes uninitialized content frames from physical DOM detachment.
 */
private Frame pollForContentFrame(ElementHandle ownerHandle, long deadlineNano) {
    while (System.nanoTime() < deadlineNano) {
        // 1. Verify owner element remains physically connected in parent DOM
        Boolean isConnected = (Boolean) ownerHandle.evaluate("el => el.isConnected");
        if (isConnected == null || !isConnected) {
            throw new LocatorResolutionException(null, null, "FRAME_DETACHED",
                    "Owner frame element was removed from parent DOM during initialization");
        }

        // 2. Poll content frame handle
        Frame contentFrame = ownerHandle.contentFrame();
        if (contentFrame != null) {
            if (contentFrame.isDetached()) {
                throw new LocatorResolutionException(null, null, "FRAME_DETACHED",
                        "Content frame detached immediately upon initialization");
            }
            return contentFrame;
        }

        // 3. Monotonic sleep bounded by remaining step budget
        long remainingMs = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(deadlineNano - System.nanoTime());
        if (remainingMs <= 0) break;
        try {
            Thread.sleep(Math.min(25, remainingMs));
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new LocatorResolutionException(null, null, "FRAME_NAVIGATION_TIMEOUT",
                    "Interrupted while polling for content frame initialization");
        }
    }
    return null; // Bounded deadline exhausted while owner element remained connected
}
```

### 7.3 Centralized `PlaywrightErrorClassifier` & API Boundaries

In Playwright Java 1.49.0, only `com.microsoft.playwright.PlaywrightException` and `com.microsoft.playwright.TimeoutError` are public API types. Classification prioritizes public typed states (`page.isClosed()`, `frame.isDetached()`, `ex instanceof TimeoutError`) and isolates driver string matching as explicit, version-pinned heuristics:

```java
package com.openautomate.service.execution;

import com.microsoft.playwright.Frame;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.TimeoutError;

public class PlaywrightErrorClassifier {

    public enum ResolutionStage {
        LIFECYCLE_CHECK, FRAME_OWNER_WAIT, FRAME_ASSOCIATION, TARGET_ELEMENT_WAIT, ACTION_DISPATCH
    }

    public enum TargetType {
        FRAME_OWNER, TARGET_ELEMENT
    }

    /**
     * Centralized classifier pinned strictly to Playwright Java 1.49.0 semantics.
     */
    public static LocatorResolutionException classify(
            ResolutionStage stage, ActionType action, TargetType targetType,
            Exception ex, BrowserSessionContext ctx, Page page, Frame frame) {

        // 1. Typed API Checks (Guaranteed Public Contracts)
        if (page != null && page.isClosed()) {
            return new LocatorResolutionException(null, null, "PAGE_CLOSED", "Target page or tab has closed");
        }
        if (frame != null && frame.isDetached()) {
            return new LocatorResolutionException(null, null, "FRAME_DETACHED", "Target frame physically detached");
        }
        if (ex instanceof TimeoutError) {
            if (targetType == TargetType.FRAME_OWNER) {
                return new LocatorResolutionException(null, null, "FRAME_NAVIGATION_TIMEOUT", "Frame readiness timeout exceeded");
            } else {
                return new LocatorResolutionException(null, null, "LOCATOR_TIMEOUT", "Element search timeout exceeded");
            }
        }

        // 2. Version-Specific Heuristics (Playwright Java 1.49.0 Driver Strings)
        String msg = ex.getMessage();
        if (msg != null) {
            if (msg.contains("Target page, context or browser has been closed")) {
                return new LocatorResolutionException(null, null, "PAGE_CLOSED", "Browser context closed during execution");
            }
            if (msg.contains("Frame was detached")) {
                return new LocatorResolutionException(null, null, "FRAME_DETACHED", "Frame detached during call");
            }
            if (msg.contains("strict mode violation")) {
                if (targetType == TargetType.FRAME_OWNER) {
                    return new LocatorResolutionException(null, null, "FRAME_AMBIGUOUS", "Multiple frame elements matched frame selector");
                } else {
                    return new LocatorResolutionException(null, null, "AMBIGUOUS_ELEMENT", "Multiple elements matched target selector");
                }
            }
            if (msg.contains("Execution context was destroyed") || msg.contains("Navigation interrupted")) {
                return new LocatorResolutionException(null, null, "ACTION_INTERRUPTED_NAVIGATION", "Action interrupted by frame navigation");
            }
        }

        // 3. Fallback based on stage
        if (stage == ResolutionStage.FRAME_OWNER_WAIT) {
            return new LocatorResolutionException(null, null, "FRAME_NOT_FOUND", "Frame owner resolution failed: " + msg, ex);
        }
        return new LocatorResolutionException(null, null, "EXECUTION_ERROR", "Playwright execution error: " + msg, ex);
    }
}
```

---

## 8. Conservative URL Normalization & Association Policy

### 8.1 Conservative URL Normalization Algorithm

To prevent altering route semantics, OpenAutomate enforces a strict, conservative normalization algorithm that transforms only semantically non-significant syntactic variations while preserving routing semantics:

1. **Opaque & Non-Hierarchical Schemes**: URLs with schemes `about:`, `data:`, `javascript:`, or `blob:` are not parsed as hierarchical URIs. They are normalized only by lowercasing the scheme prefix; the opaque scheme-specific part is preserved verbatim without trimming or character decoding.
2. **Scheme Normalization**: Lowercased (`HTTP:` $\rightarrow$ `http:`, `HTTPS:` $\rightarrow$ `https:`).
3. **Host & IDN Normalization**: Lowercased; internationalized domain names (IDN) normalized to ASCII Punycode via RFC 3492 / RFC 5891 (`xn--...`). Trailing root dot is stripped (`example.com.` $\rightarrow$ `example.com`).
4. **Default Port Removal**: Ports matching default schemes stripped (`:80` for `http:`, `:443` for `https:`). Explicit non-default ports (`:8080`, `:8443`, `:3000`) are strictly preserved.
5. **Path Preservation**: Consecutive path slashes (`//`) are strictly **preserved** (in many backend routers and microservices, `/a//b` $\ne$ `/a/b` and represents distinct routing or empty path parameters). Dot segments (`.` and `..`) are resolved per RFC 3986 Section 5.2.4 only for standard hierarchical HTTP/HTTPS URLs. Empty path on hierarchical URLs is normalized to `/`.
6. **Percent-Encoding Normalization (RFC 3986 Section 2)**:
   - Unreserved characters (`[A-Za-z0-9-_.~]`): Decoded from percent-encoding to literal characters (e.g. `%41` $\rightarrow$ `A`, `%7E` $\rightarrow$ `~`).
   - Reserved characters (`:`, `/`, `?`, `#`, `[`, `]`, `@`, `!`, `$`, `&`, `'`, `(`, `)`, `*`, `+`, `,`, `;`, `=`): Preserved as-is (if encoded, percent-encoding preserved with uppercase hex digits, e.g. `%2f` $\rightarrow$ `%2F`).
7. **Query Parameter Preservation**: Parameter order and repeated keys are strictly **preserved**. Query parameters are **never sorted**, preventing breakage of parameter-order-dependent routers or HMAC signature validation.
8. **Fragment (Hash) Preservation**: Hash fragments (`#...`) are strictly **preserved** to support SPA client-side routing (e.g. `#/dashboard/settings`).
9. **User Information**: Embedded credentials (`user:pass@`) are preserved verbatim during URL matching; they are redacted exclusively when emitted to database telemetry or logs.
10. **Telemetry Decoupling**: Telemetry privacy scrubbing (scrubbing query tokens and passwords) is strictly isolated to logging and **never applied to URLs evaluated during constraint matching**.

### 8.2 Normative Test Vectors Matrix

| Vector # | Category | Input URL | Normalized URL (for Matching) | Telemetry Scrubbed URL | Safety Justification |
|---|---|---|---|---|---|
| **V-01** | Scheme & Host Case | `HTTPS://Example.COM:443/app/view` | `https://example.com/app/view` | `https://example.com/app/view` | Lowercase scheme/host; default port 443 stripped. |
| **V-02** | International Host (IDN) | `https://münchen.de/checkout` | `https://xn--mnchen-3ya.de/checkout` | `https://xn--mnchen-3ya.de/checkout` | RFC 3492 Punycode host conversion. |
| **V-03** | Non-Default Port | `http://example.com:8080/api` | `http://example.com:8080/api` | `http://example.com:8080/api` | Non-default port 8080 strictly preserved. |
| **V-04** | Consecutive Slashes | `https://api.com/v1//resource///item` | `https://api.com/v1//resource///item` | `https://api.com/v1//resource///item` | Consecutive path slashes preserved to maintain router semantics. |
| **V-05** | Dot Segments | `https://example.com/a/b/../c/./d/` | `https://example.com/a/c/d/` | `https://example.com/a/c/d/` | RFC 3986 5.2.4 relative dot segment resolution. |
| **V-06** | Percent-Encoding | `https://example.com/%41%7E%2f%20test` | `https://example.com/A~%2F%20test` | `https://example.com/A~%2F%20test` | Unreserved `%41`, `%7E` decoded; reserved `%2F`, `%20` preserved uppercase. |
| **V-07** | Query Ordering & Dups | `https://api.com/q?b=1&a=2&b=3` | `https://api.com/q?b=1&a=2&b=3` | `https://api.com/q?b=1&a=2&b=3` | Parameter order and duplicate `b` keys preserved; not sorted. |
| **V-08** | SPA Hash Routing | `https://app.com/client#/checkout/step2` | `https://app.com/client#/checkout/step2` | `https://app.com/client#/checkout/step2` | Hash fragment `#...` strictly preserved for client-side routing. |
| **V-09** | User Information | `https://dev-admin:secret99@auth.com/login` | `https://dev-admin:secret99@auth.com/login` | `https://[REDACTED_USERINFO]@auth.com/login` | Credentials preserved during match; redacted in database/telemetry. |
| **V-10** | Opaque / Non-HTTP | `data:text/html;charset=utf-8,<h1>OK</h1>` | `data:text/html;charset=utf-8,<h1>OK</h1>` | `data:text/html;charset=utf-8,<h1>OK</h1>` | Non-hierarchical opaque URI preserved verbatim. |

---

## 9. Deadlock-Free Authoritative Page Lifecycle Architecture

### 9.1 Deadlock-Free Synchronization Boundary

To guarantee that frame-manager locking cannot deadlock with Playwright's single-threaded event loop and navigation callbacks, **all Playwright resolution, waits, and network interactions execute entirely outside the manager lock**:

```
[ Thread 1: Step Execution ]                   [ Playwright Event Thread / Thread 2 ]
1. Read stack snapshot & revisions (brief lock)
2. Resolve Playwright Frame (NO LOCK HELD)
   - Auto-waits for elements                    --> Dispatches page.onNavigation
   - Traverses content frames                   --> Calls invalidateFrameStackOnNavigation()
   - Validates URLs                                 (acquires brief lock, clears stack,
3. Acquire lock for Pre-Commit check:                increments navigationEpoch & stackRevision, releases)
   - verify state == ACTIVE
   - verify navigationEpoch unchanged
   - verify stackRevision unchanged
   - push resolved entry to stack
   - increment stackRevision
4. Release lock immediately
```

Because the manager lock is held strictly for in-memory stack and revision mutations and is never held across blocking Playwright RPC calls or event listener dispatches, the specific deadlock scenario where an execution thread blocks on Playwright while holding the manager lock (preventing navigation listeners on the Playwright connection thread from acquiring the lock) is prevented by invariant.

### 9.2 Complete Encapsulated Implementation

```java
package com.openautomate.service.execution;

import com.openautomate.model.FrameAncestryEntry;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

public class BrowserFrameManager {

    public enum LifecycleState {
        ACTIVE, CLOSING, CLOSED
    }

    private static class TabFrameContext {
        private final PageSessionKey sessionKey;
        private final ReentrantLock lock = new ReentrantLock();
        private final Condition closureCondition = lock.newCondition();
        private final Deque<FrameAncestryEntry> stack = new ArrayDeque<>();
        private final AtomicReference<LifecycleState> state = new AtomicReference<>(LifecycleState.ACTIVE);
        private final AtomicLong navigationEpoch = new AtomicLong(1);
        private final AtomicLong stackRevision = new AtomicLong(1);

        private TabFrameContext(PageSessionKey sessionKey) {
            this.sessionKey = sessionKey;
        }
    }

    private final ConcurrentMap<String, TabFrameContext> currentContexts = new ConcurrentHashMap<>();

    public void registerPageSession(PageSessionKey newKey, long timeoutMs) {
        Objects.requireNonNull(newKey, "newKey must not be null");
        long deadlineNano = System.nanoTime() + (timeoutMs * 1_000_000L);

        while (true) {
            TabFrameContext existing = currentContexts.get(newKey.pageId());
            if (existing != null) {
                if (existing.sessionKey.generation() >= newKey.generation()) {
                    throw new IllegalStateException("Duplicate or stale page session registration: " + newKey);
                }
                existing.lock.lock();
                try {
                    while (existing.state.get() != LifecycleState.CLOSED) {
                        long remainingNanos = deadlineNano - System.nanoTime();
                        if (remainingNanos <= 0) {
                            throw new LifecycleCoordinationException("Timeout waiting for older session to close: " + existing.sessionKey);
                        }
                        try {
                            if (!existing.closureCondition.await(remainingNanos, TimeUnit.NANOSECONDS)) {
                                throw new LifecycleCoordinationException("Timeout waiting for closure of " + existing.sessionKey);
                            }
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            throw new LifecycleCoordinationException("Interrupted awaiting closure of " + existing.sessionKey, ie);
                        }
                    }
                } finally {
                    existing.lock.unlock();
                }
            }

            TabFrameContext newCtx = new TabFrameContext(newKey);
            if (existing == null) {
                if (currentContexts.putIfAbsent(newKey.pageId(), newCtx) == null) return;
            } else {
                if (currentContexts.replace(newKey.pageId(), existing, newCtx)) return;
            }
        }
    }

    public void executeFrameSwitch(PageSessionKey key, FrameResolverAction resolver, long timeoutMs) {
        long deadlineNano = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);

        while (true) {
            long remainingNanos = deadlineNano - System.nanoTime();
            if (remainingNanos <= 0) {
                throw new LocatorResolutionException(null, null, "FRAME_NAVIGATION_TIMEOUT",
                        "Timeout budget exhausted during concurrent frame switch resolution");
            }
            long candidateTimeoutMs = Math.max(1, TimeUnit.NANOSECONDS.toMillis(remainingNanos));

            // Step 1: Read current stack snapshot, observed epoch & stackRevision under brief lock
            TabFrameContext ctx = resolveContext(key);
            List<FrameAncestryEntry> currentStack;
            long observedEpoch;
            long observedStackRevision;
            ctx.lock.lock();
            try {
                validateActiveState(ctx, key);
                currentStack = List.copyOf(ctx.stack);
                observedEpoch = ctx.navigationEpoch.get();
                observedStackRevision = ctx.stackRevision.get();
            } finally {
                ctx.lock.unlock();
            }

            // Step 2: Perform Playwright Resolution OUTSIDE the lock
            FrameAncestryEntry resolvedEntry = resolver.resolve(currentStack, candidateTimeoutMs);

            // Step 3: Atomic Pre-Commit Check & Push (BRIEF LOCK)
            ctx.lock.lock();
            try {
                validateActiveState(ctx, key);
                if (ctx.navigationEpoch.get() != observedEpoch) {
                    throw new LocatorResolutionException(null, null, "ACTION_INTERRUPTED_NAVIGATION",
                            "Frame navigation occurred while resolving frame switch; aborting commit");
                }
                if (ctx.stackRevision.get() != observedStackRevision) {
                    // Concurrent stack mutation detected (SWITCH_TO_PARENT_FRAME, executeResetToMain, or racing SWITCH_FRAME).
                    // Resolution is pre-dispatch context switching; safely re-snapshot and re-resolve if deadline budget remains.
                    continue;
                }
                ctx.stack.push(resolvedEntry);
                ctx.stackRevision.incrementAndGet();
                return;
            } finally {
                ctx.lock.unlock();
            }
        }
    }

    public void executeSwitchToParent(PageSessionKey key) {
        TabFrameContext ctx = resolveContext(key);
        ctx.lock.lock();
        try {
            validateActiveState(ctx, key);
            if (!ctx.stack.isEmpty()) {
                ctx.stack.pop();
                ctx.stackRevision.incrementAndGet();
            }
        } finally {
            ctx.lock.unlock();
        }
    }

    public void executeResetToMain(PageSessionKey key) {
        TabFrameContext ctx = resolveContext(key);
        ctx.lock.lock();
        try {
            validateActiveState(ctx, key);
            ctx.stack.clear();
            ctx.stackRevision.incrementAndGet();
        } finally {
            ctx.lock.unlock();
        }
    }

    public List<FrameAncestryEntry> getActiveFrameStackSnapshot(PageSessionKey key) {
        TabFrameContext ctx = resolveContext(key);
        ctx.lock.lock();
        try {
            validateActiveState(ctx, key);
            return List.copyOf(ctx.stack);
        } finally {
            ctx.lock.unlock();
        }
    }

    public void invalidateFrameStackOnNavigation(PageSessionKey key) {
        TabFrameContext ctx = currentContexts.get(key.pageId());
        if (ctx == null || ctx.sessionKey.generation() != key.generation()) return;
        ctx.lock.lock();
        try {
            ctx.stack.clear();
            ctx.navigationEpoch.incrementAndGet();
            ctx.stackRevision.incrementAndGet();
        } finally {
            ctx.lock.unlock();
        }
    }

    public void onPageClosed(PageSessionKey key) {
        if (key == null) return;
        TabFrameContext ctx = currentContexts.get(key.pageId());
        if (ctx == null || ctx.sessionKey.generation() != key.generation()) return;

        if (!ctx.state.compareAndSet(LifecycleState.ACTIVE, LifecycleState.CLOSING)) return;

        ctx.lock.lock();
        try {
            ctx.state.set(LifecycleState.CLOSED);
            ctx.stack.clear();
            ctx.closureCondition.signalAll();
        } finally {
            ctx.lock.unlock();
        }
        currentContexts.remove(key.pageId(), ctx);
    }

    private TabFrameContext resolveContext(PageSessionKey key) {
        if (key == null) {
            throw new LocatorResolutionException(null, null, "PAGE_CLOSED", "Page session key is null");
        }
        TabFrameContext ctx = currentContexts.get(key.pageId());
        if (ctx == null) {
            throw new LocatorResolutionException(null, null, "FRAME_CONTEXT_NOT_AVAILABLE",
                    "Page session " + key + " is not registered in frame manager (initialization failure)");
        }
        return ctx;
    }

    private void validateActiveState(TabFrameContext ctx, PageSessionKey key) {
        if (ctx.sessionKey.generation() != key.generation()) {
            throw new LocatorResolutionException(null, null, "PAGE_CLOSED",
                    "Stale page session operation: requested " + key + " but active is " + ctx.sessionKey);
        }
        if (ctx.state.get() != LifecycleState.ACTIVE) {
            throw new LocatorResolutionException(null, null, "PAGE_CLOSED",
                    "Page session " + key + " is in state " + ctx.state.get());
        }
    }

    @FunctionalInterface
    public interface FrameResolverAction {
        FrameAncestryEntry resolve(List<FrameAncestryEntry> currentStack, long timeoutMs);
    }
}
```

---

## 10. `SWITCH_FRAME` & Truthful `frameIndex` Selection

### 10.1 Complete Context-Aware CSS and XPath Escaping Implementation

Arbitrary DOM attribute values must never be concatenated into selector strings unescaped. Furthermore, **CSS identifier escaping (`CSS.escape()`) must never be applied inside quoted attribute strings (`[attr="..."]`)**, as escaping dots and colons in quoted strings injects unintended literal backslashes:

```java
package com.openautomate.service.execution;

public class SelectorEscapeUtils {

    /**
     * W3C CSSOM CSS.escape() implementation for identifiers (e.g. ID selectors '#foo', tag names).
     */
    public static String escapeCssIdentifier(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        int len = s.length();
        for (int i = 0; i < len; i++) {
            char c = s.charAt(i);
            // Null character
            if (c == '\u0000') {
                sb.append('\uFFFD');
                continue;
            }
            // Control characters (0x01-0x1F, 0x7F)
            if ((c >= 0x0001 && c <= 0x001F) || c == 0x007F) {
                sb.append('\\').append(Integer.toHexString(c)).append(' ');
                continue;
            }
            // Leading digit or leading hyphen followed by digit
            if (i == 0 && c >= '0' && c <= '9') {
                sb.append('\\').append(Integer.toHexString(c)).append(' ');
                continue;
            }
            if (i == 1 && c >= '0' && c <= '9' && s.charAt(0) == '-') {
                sb.append('\\').append(Integer.toHexString(c)).append(' ');
                continue;
            }
            // Standard CSS identifier characters
            if (c == '-' || c == '_' || c >= 0x0080 || (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                sb.append(c);
            } else {
                sb.append('\\').append(c);
            }
        }
        return sb.toString();
    }

    /**
     * Escapes an attribute value for use inside a double-quoted CSS string: [attr="..."]
     * Escapes backslashes, double quotes, control characters, and line breaks while preserving
     * literal dots, colons, spaces, and supplementary Unicode code points.
     */
    public static String escapeCssString(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        int len = s.length();
        for (int i = 0; i < len; i++) {
            char c = s.charAt(i);
            if (c == '\u0000') {
                sb.append('\uFFFD');
            } else if (c == '\\') {
                sb.append("\\\\");
            } else if (c == '"') {
                sb.append("\\\"");
            } else if (c == '\n') {
                sb.append("\\a ");
            } else if (c == '\r') {
                sb.append("\\d ");
            } else if (c == '\t') {
                sb.append("\\9 ");
            } else if (c == '\f') {
                sb.append("\\c ");
            } else if (c < 0x0020 || c == 0x007F) {
                sb.append('\\').append(Integer.toHexString(c)).append(' ');
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * Constructs a safe XPath 1.0 string literal. If the string contains both single and double quotes,
     * uses concat() to safely assemble the literal without syntax errors.
     */
    public static String escapeXPathLiteral(String s) {
        if (s == null) return "''";
        if (!s.contains("'")) return "'" + s + "'";
        if (!s.contains("\"")) return "\"" + s + "\"";
        
        StringBuilder sb = new StringBuilder("concat(");
        String[] parts = s.split("'", -1);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append(", \"'\", ");
            sb.append("'").append(parts[i]).append("'");
        }
        sb.append(")");
        return sb.toString();
    }

    /**
     * Verifies that a string contains only characters representable in safe XPath 1.0 string literals.
     * Rejects null bytes and invalid XML control characters that would corrupt XPath syntax.
     */
    public static boolean isSafeXPathString(String s) {
        if (s == null) return false;
        int len = s.length();
        for (int i = 0; i < len; i++) {
            char c = s.charAt(i);
            // Null byte or non-whitespace ASCII control characters
            if (c == 0x0000 || (c < 0x0020 && c != '\t' && c != '\r' && c != '\n')) {
                return false;
            }
        }
        return true;
    }
}
```

### 10.2 Truthful `frameIndex` Selection & Browser-Side Identity Verification

```java
public FrameAncestryEntry resolveByFrameIndex(Frame parentFrame, int frameIndex, long timeoutMs) {
    long deadlineNano = System.nanoTime() + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(timeoutMs);
    Locator allFrames = parentFrame.locator("iframe, frame");
    List<ElementHandle> handles = allFrames.elementHandles();
    try {
        if (frameIndex < 0 || frameIndex >= handles.size()) {
            throw new LocatorResolutionException(null, null, "FRAME_NOT_FOUND",
                    String.format("Frame index %d out of bounds (parent contains %d frames)", frameIndex, handles.size()));
        }
        ElementHandle selectedHandle = handles.get(frameIndex);
        
        // 1. Revalidate node connectivity before attribute extraction
        Boolean isConnected = (Boolean) selectedHandle.evaluate("el => el.isConnected");
        if (isConnected == null || !isConnected) {
            throw new LocatorResolutionException(null, null, "FRAME_DETACHED",
                    "Selected frame element detached from DOM during attribute extraction");
        }

        // 2. Bounded polling wait for content frame readiness
        Frame contentFrame = pollForContentFrame(selectedHandle, deadlineNano);
        if (contentFrame == null) {
            throw new LocatorResolutionException(null, null, "FRAME_NAVIGATION_TIMEOUT",
                    "Selected frame has not committed a document within timeout budget");
        }
        if (contentFrame.isDetached()) {
            throw new LocatorResolutionException(null, null, "FRAME_DETACHED", "Selected frame is detached");
        }

        // 3. Determine tag name dynamically (never silently fallback on unexpected tags)
        String tagName = (String) selectedHandle.evaluate("el => el.tagName.toLowerCase()");
        if (!"iframe".equals(tagName) && !"frame".equals(tagName)) {
            throw new LocatorResolutionException(null, null, "FRAME_LOCATOR_NOT_REPRODUCIBLE",
                    "Selected element is not a frame container: tag name is <" + tagName + ">");
        }

        List<TestObjectLocator> durableLocators = new ArrayList<>();
        int priority = 1;

        // Candidate 1: ID selector (CSS identifier escaping)
        String id = selectedHandle.getAttribute("id");
        if (id != null && !id.isBlank()) {
            String css = tagName + "#" + SelectorEscapeUtils.escapeCssIdentifier(id);
            if (isDurableAndUnique(parentFrame, css, selectedHandle)) {
                durableLocators.add(new TestObjectLocator(LocatorStrategy.CSS, css, priority++, true));
            }
        }

        // Candidate 2: Name selector (CSS quoted-string escaping + safe XPath literal)
        String name = selectedHandle.getAttribute("name");
        if (name != null && !name.isBlank()) {
            String css = tagName + "[name=\"" + SelectorEscapeUtils.escapeCssString(name) + "\"]";
            if (isDurableAndUnique(parentFrame, css, selectedHandle)) {
                durableLocators.add(new TestObjectLocator(LocatorStrategy.CSS, css, priority++, true));
            }
            if (SelectorEscapeUtils.isSafeXPathString(name)) {
                String xpath = "//" + tagName + "[@name=" + SelectorEscapeUtils.escapeXPathLiteral(name) + "]";
                if (isDurableAndUnique(parentFrame, xpath, selectedHandle)) {
                    durableLocators.add(new TestObjectLocator(LocatorStrategy.XPATH, xpath, priority++, true));
                }
            }
        }

        // Candidate 3: Title selector (CSS quoted-string escaping)
        String title = selectedHandle.getAttribute("title");
        if (title != null && !title.isBlank()) {
            String css = tagName + "[title=\"" + SelectorEscapeUtils.escapeCssString(title) + "\"]";
            if (isDurableAndUnique(parentFrame, css, selectedHandle)) {
                durableLocators.add(new TestObjectLocator(LocatorStrategy.CSS, css, priority++, true));
            }
        }

        // Candidate 4: Static Src (CSS quoted-string escaping, omitting volatile blob/data URIs)
        String src = selectedHandle.getAttribute("src");
        if (src != null && !src.isBlank() && !src.startsWith("data:") && !src.startsWith("blob:")) {
            String css = tagName + "[src=\"" + SelectorEscapeUtils.escapeCssString(src) + "\"]";
            if (isDurableAndUnique(parentFrame, css, selectedHandle)) {
                durableLocators.add(new TestObjectLocator(LocatorStrategy.CSS, css, priority++, true));
            }
        }

        // Verification Gate: Positional XPath is NEVER added to durableLocators
        if (durableLocators.isEmpty()) {
            throw new LocatorResolutionException(null, null, "FRAME_LOCATOR_NOT_REPRODUCIBLE",
                    String.format("Frame at index %d has no unique durable attributes in parent document", frameIndex));
        }

        return new FrameAncestryEntry(
                1,
                (name != null && !name.isBlank()) ? name : (tagName + "-index-" + frameIndex),
                null, // URL constraint optional; never auto-injected
                durableLocators
        );
    } finally {
        for (ElementHandle h : handles) {
            if (h != null) {
                try { h.dispose(); } catch (Exception ignored) {}
            }
        }
    }
}

private boolean isDurableAndUnique(Frame parentFrame, String selector, ElementHandle expectedOwner) {
    try {
        Boolean isConnected = (Boolean) expectedOwner.evaluate("el => el.isConnected");
        if (isConnected == null || !isConnected) return false;

        Locator loc = parentFrame.locator(selector);
        if (loc.count() != 1) return false;
        ElementHandle actualOwner = loc.elementHandle();
        try {
            if (actualOwner == null) return false;
            Boolean isSame = (Boolean) expectedOwner.evaluate("(node, other) => node === other", actualOwner);
            return Boolean.TRUE.equals(isSame);
        } finally {
            if (actualOwner != null) actualOwner.dispose();
        }
    } catch (PlaywrightException pe) {
        return false; // DOM mutation occurred during check; candidate is not durable
    }
}
```

---

## 11. Symmetric Cross-Origin Extension Discovery Protocol

### 11.1 Normative Schemas with Symmetric Document Epochs

```typescript
interface FrameDiscoveryPing {
  type: 'OPENAUTOMATE_FRAME_DISCOVERY_PING';
  protocolVersion: '1.0';
  requestId: string;           // UUIDv4
  nonce: string;               // 64-char hex (256-bit crypto-random)
  childDocumentEpoch: number;  // Monotonic epoch of child document
  parentDocumentEpoch: number; // Monotonic epoch of parent document
  parentOrigin: string;        // Dispatched parent origin for child validation
  timestamp: number;
}

interface FrameDiscoveryPong {
  type: 'OPENAUTOMATE_FRAME_DISCOVERY_PONG';
  protocolVersion: '1.0';
  requestId: string;
  nonce: string;
  childDocumentEpoch: number;  // Echoed child epoch for child-side validation
  parentDocumentEpoch: number; // Echoed parent epoch for parent-side validation
  childOrigin: string;         // Self-reported child origin (or "null" if opaque)
  containerLocators: Array<{ strategy: string; value: string; priority: number }>;
  frameName?: string;
  expectedUrlPattern?: string;
}
```

### 11.2 Bidirectional Origin Trust Model & Authorization Handshake

1. **Child Receiver Protocol (Inside Frame Context)**:
   - **`event.source` Validation**: Child strictly validates `event.source === window.parent`. If false, message is immediately `DROPPED`.
   - **Parent Origin Validation**: Compares browser-reported `event.origin` against `ping.parentOrigin`. If unexpected or mismatched, message is `DROPPED`.
   - **Epoch & Nonce Verification**: Child verifies `ping.childDocumentEpoch === currentChildEpoch` and `ping.parentDocumentEpoch >= lastReceivedParentEpoch`. If child navigated while request was in-flight, `currentChildEpoch` was incremented, discarding stale requests (`DROPPED`).
   - **Response Dispatch**: On validation success, constructs `FrameDiscoveryPong` and calls `window.parent.postMessage(pong, event.origin)`.

2. **Parent Receiver Protocol (Parent Document Context)**:
   - **`event.source` Validation**: Parent strictly validates `event.source === targetIframeElement.contentWindow`. If from an unexpected window, message is `DROPPED`.
   - **Expected Child Origin Validation**: Parent derives expected child origin from `targetIframeElement.src` (for hierarchical HTTP/HTTPS URLs). If `event.origin !== expectedChildOrigin`, message is `DROPPED`.
   - **In-Flight Request Correlation**: Parent looks up `pending = activeRequests.get(pong.requestId)`. If not found (timed out after 500ms or duplicate), message is `DROPPED`.
   - **Replay & Stale Token Protection**: Parent verifies `pong.nonce === pending.nonce`, `pong.parentDocumentEpoch === currentParentEpoch`, and `pong.childDocumentEpoch === pending.expectedChildEpoch`. Removes request from map immediately (single-use guarantee).

3. **Opaque-Origin Sandboxed Frames (`sandbox="allow-scripts"` without `allow-same-origin`)**:
   - **Why `targetOrigin = "*"` is Required**: In the HTML Living Standard, sandboxed iframes without `allow-same-origin` possess an opaque origin serialized as `"null"`. Calling `postMessage(msg, "null")` throws a DOMException `SyntaxError` in browser engines or fails to match. Passing `"*"` is technically required to communicate with opaque-origin contexts.
   - **What Cannot Be Authenticated**: With `origin === "null"` and `targetOrigin = "*"`, the message origin cannot be cryptographically or domain-authenticated. Any script running inside that sandboxed context can post messages with `origin === "null"`. Nonce and epoch prove temporal request correlation, NOT sender authenticity.
   - **Forbidden Data Invariant**: The parent content script **strictly forbids trusting any selectors, locators, DOM element paths, or executable code supplied in the child payload**.
   - **Parent-Side Independent Verification**: The parent content script inspects the `<iframe>` element itself from the parent's own DOM context using its own trusted parent-side locators.
   - **Inspection Fallback**: Transitions to `CONTAINER_ONLY_CAPTURE` (or `UNINSPECTABLE_FRAME` if container cannot be resolved uniquely). Telemetry records `OPAQUE_ORIGIN_UNAUTHENTICATED`.

### 11.3 Request Lifecycle & Byte Bounds

- **Byte Limit**: `new TextEncoder().encode(JSON.stringify(payload)).length <= 65536`. Oversized payloads are discarded, emitting `FRAME_PAYLOAD_TOO_LARGE`.
- **Single-Use TTL**: Requests expire after **500ms**; late or duplicate responses are discarded with protocol disposition `DISCOVERY_TIMEOUT`.
- **Navigation Invalidation**: `beforeunload` increments document epochs, invalidating all pending discovery requests immediately.

---

## 12. Verified Cross-Browser Realities

| Subsystem | Environment | Verified Architectural Guarantees | Documented Limitations |
|---|---|---|---|
| **Direct Headless** | Chromium | Full multi-tab, OOPIF cross-origin frame execution. | Renderer crashes mapped to `PAGE_CLOSED`. |
| **Direct Headless** | Firefox | Site Isolation (Fission) frame execution. | Heavier memory footprint under concurrency. |
| **Direct Headless** | WebKit | Isolated process contexts. | ITP blocks third-party cookies in cross-origin frames by default. |
| **Browser Extension**| Chrome MV3 | Supported: DOM inspection, content script injection, `postMessage`. | Firefox and WebKit extension parity is NOT claimed or supported. |

---

## 13. Web Recorder Architecture (Separation of Event Sources)

```
Pathway A: WebExtension Recorder (In-Page)
  └─► recorder-agent.ts (allFrames: true)
       └─► Computes local element locators + frameAncestry (via Section 11 protocol)
            └─► Dispatches RECORDER_EVENT to service-worker.ts
                 └─► POST /api/v1/projects/{id}/recorder/sessions/{id}/events

Pathway B: Backend Headless Playwright Recorder (Control Plane)
  └─► WebRecorderSessionWorker.java
       └─► Injects openautomate-recorder-agent.js via page.addInitScript
            └─► page.exposeBinding("__openautomate_recorder_event", (source, args) -> ...)
                 └─► source.frame() identifies native Playwright Frame
                      └─► Traverses frame.parentFrame() up to mainFrame()
                           └─► Evaluates frame.frameElement() in parent context
```

Both pathways produce normalized payloads with `targetScope: EXPLICIT_FRAME_ANCESTRY` and mandatory `isIframeContainer: false`.

---

## 14. Frontend and Backend Integration Blueprint

1. **`ObjectModal.tsx` & `ObjectDetailModal.tsx`**:
   - Radio group for `TargetScope`: `ROOT_DOCUMENT`, `EXPLICIT_FRAME_ANCESTRY`, `ACTIVE_FRAME_SCOPE`.
   - Distinct visual badge for `[Iframe Container]` (`isIframeContainer: true`).
   - Frame Ancestry Builder: Level cards, frame name, optional expected URL pattern, candidate locators.
2. **`TestCaseEditor.tsx`**:
   - Exposes `SWITCH_FRAME` and `SWITCH_TO_PARENT_FRAME` under the `"Browser Lifecycle"` category.
   - Rejects container objects when assigned to interactive steps (`CLICK`, `SET_TEXT`).
   - Shows a frame badge `⧉ Frame (2)` next to steps targeting frame-aware objects.
3. **`WebSpySection.tsx`**:
   - Displays frame ancestry breadcrumbs in the inspector header (`Main > iframe#payment > input#card`).

---

## 15. Telemetry Privacy Hardening & Database Impact

### 15.1 Structured URL Sanitization Contract

Before persisting URLs or frame breadcrumbs to logs or `step_locator_attempts`:
1. **User Credentials**: `https://user:pass@host/` $\rightarrow$ stripped.
2. **Query String**: `?token=...` $\rightarrow$ stripped to `[QUERY_SCRUBBED]`.
3. **Fragment**: `#token=...` $\rightarrow$ stripped to `[FRAGMENT_SCRUBBED]`.
4. **Sensitive Path Segments**: Segments matching `/(token|jwt|session|auth)/[^/]+` $\rightarrow$ sanitized.
5. **Frame Names**: Attribute values matching password/secret regex $\rightarrow$ masked as `[MASKED_FRAME_NAME]`.

### 15.2 Flyway Migration `V13`

File: `backend/src/main/resources/db/migration/V13__add_frame_path_to_step_locator_attempts.sql`

```sql
-- OpenAutomate Phase 5: Frame Path Telemetry in Step Locator Attempts
ALTER TABLE public.step_locator_attempts
    ADD COLUMN frame_level INT NOT NULL DEFAULT 0,
    ADD COLUMN frame_path TEXT;

ALTER TABLE public.step_locator_attempts
    ADD CONSTRAINT ck_step_locator_attempts_frame_level CHECK (frame_level >= 0);

COMMENT ON COLUMN public.step_locator_attempts.frame_level IS
    '0 for top-level document, 1+ for nested iframe depth.';

COMMENT ON COLUMN public.step_locator_attempts.frame_path IS
    'Sanitized frame hierarchy breadcrumb (e.g. iframe#payment > iframe.card-challenge).';

CREATE INDEX idx_locator_attempts_step_frame
    ON public.step_locator_attempts (step_result_id, frame_level);

CREATE INDEX idx_locator_attempts_frame_level
    ON public.step_locator_attempts (frame_level)
    WHERE frame_level > 0;
```

### 15.3 Verified Flyway Migration Lineage & Entity Alignment

- **Lineage Verification**: Source inspection of `backend/src/main/resources/db/migration/` confirms that `step_locator_attempts` was initially created in `V1__init_openautomate_platform.sql` (lines 836–850) with foreign key `step_result_id REFERENCES step_execution_results(id) ON DELETE CASCADE`.
- **Active Migration Head**: Current migration head is `V12__expand_execution_artifacts_type_for_downloads.sql`. Phase 5 establishes `V13__add_frame_path_to_step_locator_attempts.sql`.
- **JPA Entity Mapping**: `StepLocatorAttemptEntity.java` maps `@Column(name = "frame_level", nullable = false) private int frameLevel = 0;` and `@Column(name = "frame_path", columnDefinition = "TEXT") private String framePath;` with matching fields in execution-core `LocatorAttempt.java`.

---

## 16. Frame Lifecycle, Resource Management, and Action Safety

### 16.1 Storage Contract

`BrowserFrameManager` stores strictly **declarative logical selector ancestry + URL constraints**. It never caches native Playwright `Frame` or `Locator` handles across steps.

### 16.2 Action Safety and Interruption Certainty State Machine

1. **Execution Dispatch State Machine**:
   To guarantee that completion uncertainty is technically defensible and never inferred merely from generic exception messages, `StepExecutor` implements an explicit atomic state machine for every action execution:
   ```
   [PREPARING] ──► [RESOLVING] ──► [AWAITING_ACTIONABILITY] ──► [DISPATCHED_IN_FLIGHT] ──► [COMPLETED]
   ```
   - **`PREPARING`**: Parameter validation, page lookup, session generation verification.
   - **`RESOLVING`**: Frame ancestry traversal and target element locator construction.
   - **`AWAITING_ACTIONABILITY`**: Auto-waiting for target element actionability (visible, attached, stable).
   - **`DISPATCHED_IN_FLIGHT`**: The exact instant Playwright's RPC dispatch call (`locator.click()`, `locator.press()`, `page.mouse()`) is submitted across the process wire to the browser engine or OS event queue.
   - **`COMPLETED`**: Event confirmed dispatched and post-action assertions completed.
2. **Defensible Interruption Classification**:
   - **Action Unstarted (`uncertain: false`)**: If navigation, frame detachment, or context destruction occurs while in `PREPARING`, `RESOLVING`, or `AWAITING_ACTIONABILITY`, the engine guarantees that no pointer or keyboard event was ever dispatched to the browser window. Execution fails with **`FRAME_DETACHED`** or **`ELEMENT_DETACHED`** (`uncertain: false`).
   - **Action In-Flight (`uncertain: true`)**: If navigation occurs after transitioning to `DISPATCHED_IN_FLIGHT`, the pointer/keyboard event has already entered the browser or OS queue and may have triggered real-world side effects (e.g. backend transaction, credit card charge). Execution fails with **`ACTION_INTERRUPTED_NAVIGATION`** (`uncertain: true`, outcome `FAILED`).
   - **Defensive Principle**: If driver state cannot definitively verify pre-dispatch status, the engine strictly defaults to `uncertain: true`.
3. **Strict Non-Idempotency Retry Prohibition**:
   Automatic retries of actions that fail with `uncertain: true` or `ACTION_INTERRUPTED_NAVIGATION` are **strictly prohibited** across all execution modes (direct and worker grid).

---

## 17. Authoritative Multi-Tier Error, Disposition & Validation Registries

### 17.1 Normative Phase 5 Platform Error Registry

| Error Code | Subsystem | Category | Trigger Condition | Retryable | Uncertain | Structured Diagnostics | User-Facing |
|---|---|---|---|---|---|---|---|
| `PAGE_CLOSED` | `execution-core` | Lifecycle | `page.isClosed() == true` or target page destroyed | No | No | `pageId`, `generation` | Yes |
| `FRAME_CONTEXT_NOT_AVAILABLE` | `execution-core` | Lifecycle | Page open, but frame manager registration missing | No | No | `pageId` | Yes |
| `FRAME_NOT_FOUND` | `execution-core` | Resolution | All frame candidates fail to resolve to attached owner | Yes (idempotent) | No | `level`, `attemptedCandidates` | Yes |
| `FRAME_AMBIGUOUS` | `execution-core` | Resolution | Candidate matches $>1$ frame owners in parent DOM | No | No | `level`, `selector`, `matchCount` | Yes |
| `FRAME_DETACHED` | `execution-core` | Resolution | Frame physically detached or browsing context destroyed | No | No | `frameId`, `url` | Yes |
| `FRAME_NAVIGATION_TIMEOUT` | `execution-core` | Resolution | Step deadline exhausted during frame readiness wait | No | No | `timeoutMs`, `budgetRemaining` | Yes |
| `FRAME_URL_MISMATCH` | `execution-core` | Resolution | Committed URL fails configured regular expression | No | No | `committedUrlSanitized`, `pattern` | Yes |
| `FRAME_LOCATOR_NOT_REPRODUCIBLE` | `execution-core` | Resolution | `frameIndex` selection has no unique durable attributes | No | No | `frameIndex`, `availableAttributes` | Yes |
| `AMBIGUOUS_ELEMENT` | `execution-core` | Resolution | Target element selector matches $>1$ elements in frame | No | No | `selector`, `matchCount` | Yes |
| `LOCATOR_TIMEOUT` | `execution-core` | Resolution | Step deadline exhausted while searching for target element in resolved browsing context | Yes (idempotent) | No | `selector`, `targetObjectId`, `timeoutMs`, `budgetRemainingMs`, `framePath` | Yes |
| `ELEMENT_DETACHED` | `execution-core` | Execution | Target element detached from DOM during action | Yes (idempotent) | No | `selector` | Yes |
| `ACTION_INTERRUPTED_NAVIGATION` | `execution-core` | Execution | Frame navigated while action was in flight | **NO** | **YES** | `actionType`, `navigationEpoch` | Yes |
| `EXECUTION_ERROR` | `execution-core` | Execution | Unclassified Playwright driver runtime error | No | **YES** | `message`, `driverState` | Yes |
| `FRAME_ACCESS_DENIED` | `extension` | Security | Browser CSP or sandbox blocks extension script injection | No | No | `targetOrigin` | Yes |
| `INVALID_FRAME_ANCESTRY` | `backend` | Validation | Ancestry depth $>10$ or non-sequential levels | No | No | `declaredDepth` | Yes |
| `INVALID_CONTAINER_OBJECT` | `backend` | Validation | `SWITCH_FRAME` passed object with `isIframeContainer: false` | No | No | `targetObjectId` | Yes |
| `UNSUPPORTED_ACTION_FOR_CONTAINER_OBJECT` | `backend` | Validation | Element action called on container object | No | No | `actionType`, `targetObjectId` | Yes |
| `FRAME_PAYLOAD_TOO_LARGE` | `extension` | Protocol | Extension discovery message exceeds 64KB byte limit | No | No | `byteLength` | Internal |

### 17.2 Extension Protocol Dispositions & Inspection Fallback States

These outcomes represent extension message dispositions and inspection tri-state outcomes, distinguished from platform execution errors:

| Code / Identifier | Category | Meaning & Subsystem Trigger | Expected Handling | Telemetry & UI Behavior |
|---|---|---|---|---|
| `DELIVERED` | Protocol Disposition | Discovery message successfully transmitted and acknowledged. | Pipeline proceeds with element capture. | Internal protocol log. |
| `DISCOVERY_TIMEOUT` | Protocol Disposition | Child content script failed to respond within 500ms request TTL. | Triggers fallback to `CONTAINER_ONLY_CAPTURE`. | Warning in spy session log. |
| `DROPPED` | Protocol Disposition | Stale, duplicate, or origin-mismatched discovery message. | Discarded silently by window event listener. | Debug log; no error raised. |
| `REJECTED_PAYLOAD_TOO_LARGE` | Protocol Disposition | Outbound discovery message payload exceeds 64KB UTF-8 limit. | Discarded; emits platform error `FRAME_PAYLOAD_TOO_LARGE`. | Telemetry error event. |
| `SUCCESSFUL_ELEMENT_INSPECTION`| Inspection Tri-State | Extension successfully inspected element inside frame context. | Stages canonical TestObject with explicit frame ancestry. | Normal spy staging UI. |
| `CONTAINER_ONLY_CAPTURE` | Inspection Tri-State | Cross-origin or restricted boundary prevented child DOM access. | Stages frame container TestObject (`isIframeContainer: true`). | Yellow badge with container notice. |
| `UNINSPECTABLE_FRAME` | Inspection Tri-State | Frame entirely uninspectable due to strict sandbox or CSP. | Inspection halted for that frame; surfaces warning dialog. | Red warning banner in spy HUD. |

### 17.3 Distributed Worker Grid Infrastructure Errors

Infrastructure errors managed by the Worker Grid Control Plane lease and node supervision system:

| Error Code | Category | Subsystem Meaning | Expected Platform Handling |
|---|---|---|---|
| `LEASE_EXPIRED` | Grid Infrastructure | Worker assignment lease expired or superseded by scheduler. | Worker execution halted; telemetry rejected by Control Plane. |
| `ASSIGNMENT_CANCELLED` | Grid Infrastructure | Task cancellation requested by user or timeout supervisor. | Worker tears down browser session and frees slot. |
| `WORKER_NODE_UNAVAILABLE` | Grid Infrastructure | Worker node disconnected or unresponsive during assignment. | Control Plane reschedules assignment to healthy node. |

### 17.4 Test Case Validation Issue Codes

Validation issues produced by `TestCaseValidationService` when validating schemas and step parameters:

| Issue Code | Subsystem | Trigger Condition |
|---|---|---|
| `MISSING_MANDATORY_FIELD` | Backend / Frontend | Missing `schemaVersion`, `targetScope`, `isIframeContainer`, or `locators`. |
| `UNSUPPORTED_SCHEMA_VERSION` | Backend / Frontend | `schemaVersion` is missing or not equal to `"2.0"`. |
| `INVALID_CONTAINER_OBJECT` | Backend Validation | `SWITCH_FRAME` passed TestObject with `isIframeContainer: false`. |
| `UNSUPPORTED_ACTION_FOR_CONTAINER_OBJECT` | Backend Validation | Interactive action (`CLICK`, etc.) passed TestObject with `isIframeContainer: true`. |
| `INVALID_FRAME_ANCESTRY` | Backend Validation | `frameAncestry` depth $> 10$, non-sequential levels, or missing locators. |
| `MUTUALLY_EXCLUSIVE_PARAMETERS` | Backend Validation | `SWITCH_FRAME` provided both `targetObjectId` and inline parameters. |
| `INVALID_REGEX_PATTERN` | Backend Validation | `expectedUrlPattern` contains invalid regular expression syntax. |

---

## 18. Shared Execution Contracts: Direct versus Distributed Worker Grid

- `ExecutionAssignmentPackage.TestObjectPayloadDto` serializes `targetScope`, `isIframeContainer`, and `frameAncestry`.
- In-memory `TestObjectResolver` on remote workers reconstructs the canonical `TestObject`.
- Both Control Plane direct execution and distributed worker nodes run the identical `StepExecutor`, `PlaywrightLocatorResolver`, and `PlaywrightErrorClassifier` in `execution-core`.
- Worker telemetry reports include `claimGeneration`. If an assignment lease expires or is superseded, delayed frame resolution telemetry is rejected by the Control Plane with `LEASE_EXPIRED`.

---

## 19. Invariant Traceability & Testing Matrices

> [!NOTE]
> **Planned Test Specifications (Stage B Execution Gate — None of these tests have been executed in Stage A)**.  
> The 44 test cases across Matrices A through D define the normative acceptance criteria for Stage B implementation.

### 19.1 Invariant-to-Contract-to-Test Traceability Matrix

| Architecture Invariant | Canonical Contract Section | Test Identifier | Test Layer | Categorized Expected Outcome |
|---|---|---|---|---|
| Single Iframe Resolution | Section 7.2 | `TC-ENG-01` | Engine (`execution-core`) | Platform Success: `SUCCESS` |
| Deep Nested Frames (3+ levels) | Section 7.2 | `TC-ENG-02` | Engine (`execution-core`) | Platform Success: `SUCCESS` |
| Frame Selector Ambiguity | Section 7.2 | `TC-ENG-03` | Engine (`execution-core`) | Platform Error: `FRAME_AMBIGUOUS` |
| Mid-Operation Detachment | Section 8.1, 16.2 | `TC-ENG-04` | Engine (`execution-core`) | Platform Error: `FRAME_DETACHED` |
| Target Element Ambiguity in Frame | Section 7.3 | `TC-ENG-05` | Engine (`execution-core`) | Platform Error: `AMBIGUOUS_ELEMENT` |
| Committed URL Regex Match | Section 8.1, 8.2 | `TC-ENG-06` | Engine (`execution-core`) | Platform Success: `SUCCESS` |
| Committed URL Regex Mismatch | Section 8.1, 8.2 | `TC-ENG-07` | Engine (`execution-core`) | Platform Error: `FRAME_URL_MISMATCH` |
| Frame Stack Push & Pop | Section 9.2 | `TC-ENG-08` | Engine (`execution-core`) | Platform Success: `SUCCESS` |
| Reset to Main Scope | Section 9.2, 10.1 | `TC-ENG-09` | Engine (`execution-core`) | Platform Success: `SUCCESS` |
| Frame Index Dynamic Tag Derivation | Section 10.2 | `TC-ENG-10` | Engine (`execution-core`) | Platform Success: `SUCCESS` |
| Non-Reproducible Frame Index Failure | Section 10.2 | `TC-ENG-11` | Engine (`execution-core`) | Platform Error: `FRAME_LOCATOR_NOT_REPRODUCIBLE` |
| Zero Handle Leaks in Heavy Loop | Section 7.2 | `TC-ENG-12` | Engine (`execution-core`) | Platform Success: `SUCCESS` |
| Inter-Step Frame Replacement | Section 8.1 | `TC-ENG-13` | Engine (`execution-core`) | Platform Success: `SUCCESS` |
| Eager Parent Navigation Invalidation | Section 9.2, 16.2 | `TC-ENG-14` | Engine (`execution-core`) | Platform Error: `FRAME_NOT_FOUND` |
| Escaped Special Chars in Selectors | Section 10.1 | `TC-ENG-15` | Engine (`execution-core`) | Platform Success: `SUCCESS` |
| Navigation During Non-Idempotent Action | Section 16.2 | `TC-ENG-16` | Engine (`execution-core`) | Platform Error: `ACTION_INTERRUPTED_NAVIGATION` |
| Same-Origin Extension Inspection | Section 11.2 | `TC-EXT-01` | Extension MV3 | Inspection State: `SUCCESSFUL_ELEMENT_INSPECTION` |
| Cross-Origin postMessage Discovery | Section 11.2 | `TC-EXT-02` | Extension MV3 | Protocol Disposition: `DELIVERED` |
| Opaque Sandboxed Origin Fallback | Section 11.2 | `TC-EXT-03` | Extension MV3 | Inspection State: `CONTAINER_ONLY_CAPTURE` |
| Container-Only Inspection Staging | Section 6.2, 11.2 | `TC-EXT-04` | Extension MV3 | Inspection State: `CONTAINER_ONLY_CAPTURE` |
| Recursive Discovery Depth (Max 10) | Section 11.3 | `TC-EXT-05` | Extension MV3 | Protocol Disposition: `DELIVERED` |
| 500ms Discovery Timeout Rejection | Section 11.3 | `TC-EXT-06` | Extension MV3 | Protocol Disposition: `DISCOVERY_TIMEOUT` |
| Oversized Payload Rejection (>64KB) | Section 11.3 | `TC-EXT-07` | Extension MV3 | Platform Error: `FRAME_PAYLOAD_TOO_LARGE` |
| Inaccessible Restricted Frame Warning | Section 11.2 | `TC-EXT-08` | Extension MV3 | Inspection State: `UNINSPECTABLE_FRAME` |
| Child Document Epoch Mismatch | Section 11.1, 11.2 | `TC-EXT-09` | Extension MV3 | Protocol Disposition: `DROPPED` |
| Wrong Origin Rejection | Section 11.2 | `TC-EXT-10` | Extension MV3 | Protocol Disposition: `DROPPED` |
| Navigation During Discovery Invalidation | Section 11.3 | `TC-EXT-11` | Extension MV3 | Protocol Disposition: `DROPPED` |
| Replayed Discovery Response Rejection | Section 11.3 | `TC-EXT-12` | Extension MV3 | Protocol Disposition: `DROPPED` |
| Worker Assignment Serialization | Section 18 | `TC-WRK-01` | Worker Grid | Platform Success: `SUCCESS` |
| Worker Shared Resolver Execution | Section 18 | `TC-WRK-02` | Worker Grid | Platform Success: `SUCCESS` |
| Worker Task Cancellation Cleanup | Section 16.1, 18 | `TC-WRK-03` | Worker Grid | Platform Success: `SUCCESS` |
| Worker Telemetry Sanitization | Section 15.1, 15.2 | `TC-WRK-04` | Worker Grid | Platform Success: `SUCCESS` |
| Lease Fencing Token Validation | Section 18 | `TC-WRK-05` | Control Plane | Infrastructure Error: `LEASE_EXPIRED` |
| Remote Worker Page Closure Mapping | Section 7.3, 9.2 | `TC-WRK-06` | Worker Grid | Platform Error: `PAGE_CLOSED` |
| Bounded Generation Handoff Coordination| Section 9.2 | `TC-WRK-07` | Worker Grid | Platform Success: `SUCCESS` |
| Stale Generation Access Rejection | Section 9.2 | `TC-WRK-08` | Worker Grid | Platform Error: `PAGE_CLOSED` |
| Schema v2.0 Missing Fields Rejection | Section 6.1 | `TC-FE-01` | Frontend / Repo | Validation Error: `MISSING_MANDATORY_FIELD` |
| Container Object Action Rejection | Section 6.2 | `TC-FE-02` | Frontend / Repo | Validation Error: `UNSUPPORTED_ACTION_FOR_CONTAINER_OBJECT` |
| Switch Frame Element Object Rejection | Section 6.2, 10.1 | `TC-FE-03` | Backend Validation | Validation Error: `INVALID_CONTAINER_OBJECT` |
| Frame Ancestry Visual Builder Editing | Section 14 | `TC-FE-04` | Frontend UI | Platform Success: `SUCCESS` |
| Frame Badge Display in Test Editor | Section 14 | `TC-FE-05` | Frontend UI | Platform Success: `SUCCESS` |
| Mutually Exclusive Switch Parameters | Section 10.1 | `TC-FE-06` | Backend Validation | Validation Error: `MUTUALLY_EXCLUSIVE_PARAMETERS` |
| Recorded Frame Deduplication | Section 13 | `TC-FE-07` | Backend Import | Platform Success: `SUCCESS` |
| Invalid Regex Pattern Rejection | Section 8.1 | `TC-FE-08` | Backend Validation | Validation Error: `INVALID_REGEX_PATTERN` |

---

## 20. Performance Considerations & Anti-Patterns

1. **No Speculative Caching**: Caching native `Frame` or `Locator` handles across steps is strictly prohibited. Playwright's lazy `FrameLocator` is a lightweight, declarative in-memory chain constructed without immediate synchronous RPC calls to the browser process; DOM queries are deferred until action dispatch.
2. **Depth Cap**: `frameAncestry` is capped at a maximum depth of **10 levels** to prevent runaway recursive DOM loops.
3. **Partitioned Timeout Budgets**: Frame levels share the overall step budget, ensuring a missing frame never hangs execution.

---

## 21. Exact Implementation Sequence (Stage B Blueprint)

```mermaid
flowchart TD
    S1["1. execution-core Models<br/>(TargetScope, PageSessionKey, FrameAncestryEntry, TestObject v2.0 with mandatory isIframeContainer)"] --> S2["2. execution-core Resolvers<br/>(PlaywrightLocatorResolver, PlaywrightErrorClassifier, BrowserTabManager session tracking, BrowserFrameManager, StepExecutor)"]
    S2 --> S3["3. Backend Services & DTOs<br/>(ObjectRepositoryService, TestCaseValidationService, ExecutionService)"]
    S3 --> S4["4. Backend Playwright Spy & Recorder<br/>(WebSpySessionService, WebRecorderSessionWorker, RecordedTestCaseImportService)"]
    S4 --> S5["5. Extension Spy & Recorder<br/>(manifest.json, locator-engine.ts, spy-agent.ts, recorder-agent.ts, service-worker.ts)"]
    S5 --> S6["6. Frontend UI<br/>(types/index.ts, ObjectModal.tsx, ObjectDetailModal.tsx, TestCaseEditor.tsx)"]
    S6 --> S7["7. Database Migration V13 & Test Matrix Execution<br/>(Surefire, Vitest, Cross-Browser Integration Tests)"]
```

---

## 22. Acceptance Criteria & Architectural Closure Gate

Stage B will be accepted when:
1. All 16 Playwright Engine integration tests in Matrix A pass cleanly across Chromium, Firefox, and WebKit without regressions.
2. All 12 Browser Extension integration tests in Matrix B pass in supported Chrome MV3 environments.
3. All 8 Distributed Worker Grid tests in Matrix C pass with verified direct/worker parity.
4. All 8 Frontend and Repository validation tests in Matrix D pass cleanly.
5. Actual execution results and test counts are reported transparently during Stage B verification.

---

## 23. Stage B Final Implementation Sign-Off & Acceptance

Stage B implementation, post-implementation source hardening, and system-level verification have been completed and officially accepted:
- **Total Platform Tests Verified**: **1,789 tests passed across monorepo (100% pass, 0 failed, 0 skipped)**.
- **Targeted Phase 5 Suites**: **819 tests passed** across all 5 subsystems.
- **Final Corrective Source Audit**: [`docs/roadmap/PHASE-5-FINAL-CORRECTIVE-SOURCE-AUDIT.md`](./PHASE-5-FINAL-CORRECTIVE-SOURCE-AUDIT.md) (`OA-AUDIT-2026-PHASE-5-FINAL-CORRECTIVE`)
- **Final Identity & Lifecycle Contract**: [`docs/roadmap/PHASE-5-FINAL-IDENTITY-LIFECYCLE-CONTRACT.md`](./PHASE-5-FINAL-IDENTITY-LIFECYCLE-CONTRACT.md) (`OA-CONTRACT-2026-FRAME-IDENTITY-LIFECYCLE`)
- **Final Extension Trust Boundary**: [`docs/roadmap/PHASE-5-FINAL-EXTENSION-TRUST-BOUNDARY.md`](./PHASE-5-FINAL-EXTENSION-TRUST-BOUNDARY.md) (`OA-SEC-2026-EXTENSION-TRUST-BOUNDARY`)
- **Canonical Action Certainty Registry (v2.0.0)**: [`docs/roadmap/PHASE-5-ACTION-CERTAINTY-REGISTRY.md`](./PHASE-5-ACTION-CERTAINTY-REGISTRY.md) (`OA-REGISTRY-2026-ACTION-CERTAINTY`)
- **Final Verification Results**: [`docs/roadmap/PHASE-5-FINAL-VERIFICATION-RESULTS.md`](./PHASE-5-FINAL-VERIFICATION-RESULTS.md) (`OA-RESULTS-2026-PHASE-5-FINAL-VERIFICATION`)
- **Final Engineering Acceptance & Closure Report (v3.0.0)**: [`docs/roadmap/PHASE-5-FINAL-ACCEPTANCE-REPORT.md`](./PHASE-5-FINAL-ACCEPTANCE-REPORT.md)
- **Post-Implementation Corrective Audit**: [`docs/roadmap/PHASE-5-POST-IMPLEMENTATION-CORRECTION-REPORT.md`](./PHASE-5-POST-IMPLEMENTATION-CORRECTION-REPORT.md) (`OA-CORRECTIVE-AUDIT-2026-PHASE-5-POST-IMPL`)
- **Stage B Source Code Audit**: [`docs/roadmap/PHASE-5-STAGE-B-FINAL-SOURCE-CODE-AUDIT.md`](./PHASE-5-STAGE-B-FINAL-SOURCE-CODE-AUDIT.md) (`OA-AUDIT-2026-PHASE-5-STAGE-B-SOURCE-AUDIT`)
- **Stage B Final Verification Results**: [`docs/roadmap/PHASE-5-STAGE-B-FINAL-VERIFICATION-RESULTS.md`](./PHASE-5-STAGE-B-FINAL-VERIFICATION-RESULTS.md) (`OA-VERIFY-2026-PHASE-5-STAGE-B-FINAL`)
- **Stage B Implementation Report**: [`docs/roadmap/PHASE-5-STAGE-B-IMPLEMENTATION-REPORT.md`](./PHASE-5-STAGE-B-IMPLEMENTATION-REPORT.md)
- **Stage B Final Acceptance Report**: [`docs/roadmap/PHASE-5-STAGE-B-FINAL-ACCEPTANCE-REPORT.md`](./PHASE-5-STAGE-B-FINAL-ACCEPTANCE-REPORT.md)

---

**End of Consolidated Architecture Blueprint (Stage A — REV11 Canonical Architecture & Stage B Acceptance)**  
*Phase 5 is formally ACCEPTED and CLOSED. Advance to Phase 6.*
