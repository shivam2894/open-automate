# OpenAutomate — Phase 10 Roadmap Analysis & Scope Definition
## Architectural Contract Reconciliation, Capability Boundaries, Baseline Audit & Stage 10-A Readiness Assessment

**Document Version:** 2.4.0  
**Phase:** Phase 10 (Advanced Browser Capabilities: Network Mocking, Telemetry, Video & Permissions)  
**Status:** RECONCILED ARCHITECTURAL SPECIFICATION & READINESS ASSESSMENT (Planning & Documentation Only — Non-Executable)  
**Author:** Principal Software Architect & Technical Auditor  
**Date:** November 2026  
**Engineering Governance:** ZERO Backward Compatibility, ZERO Legacy Preservation, ZERO Patchwork  

---

## 1. Executive Summary

With the formal audit, reconciliation, and closure of **Phase 9 Stage B (Stages B1 through B7)**, OpenAutomate has established a resilient, verified browser interaction foundation across all five subsystems:
- **Standard Module Unit/Regression Baseline:** 2,088 passing tests across standard Surefire and Vitest runs.
- **Previously Accepted Carry-Forward:** 21 B4 cross-browser integration tests.
- **Stage B6 Accepted Active Baseline:** 2,109 passing tests ($2,088 + 21 = 2,109$).
- **Newly Added B7 Integration Tests:** 47 passing tests (24 B3 cross-browser + 18 B7 cross-browser + 5 B7 backend E2E lifecycle).
- **Cumulative Active Integration Inventory:** 68 passing integration tests ($21 + 47 = 68$).
- **Cumulative Active Test Footprint:** 2,156 passing tests ($2,109 + 47 = 2,156$ or $2,088 + 68 = 2,156$).
- **Cross-Browser Verification:** 63 of 63 integration tests passing green across Chromium, Firefox, and WebKit.
- **All 9 Phase 9 Advanced Actions:** Verified with exact-input and functional parity across local Control Plane and distributed Grid Worker execution.
- **Zero-Legacy Audit:** Certified clean (zero occurrences of `commitMethod`, zero fallback paths, zero compatibility shims).

Following the canonical master roadmap (`docs/roadmap/BROWSER-INTERACTION-IMPLEMENTATION-PLAN.md`), the immediate next phase is **Phase 10: Advanced Browser Capabilities — Network Mocking, Telemetry, Video & Permissions**.

This document serves as the **authoritative, reconciled architectural foundation for Phase 10**. It eliminates all prior ambiguities, establishes canonical contracts for all four target capabilities, preserves previously accepted architecture, resolves database and extension boundaries, provides a reconciled test baseline accounting, and establishes complete implementation readiness for **Stage 10-A**.

---

## 2. Contradiction and Correction Register

An exhaustive audit of preliminary Phase 10 scoping documents and residual contract reviews identified key technical inconsistencies, ambiguous parameter definitions, and invalid architectural assumptions. Every issue is recorded below with empirical repository/API evidence and its authoritative correction.

```
┌────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────┐
│                                                      CONTRADICTION AND CORRECTION REGISTER                                                     │
├────┬────────────────────────────┬──────────────────────────────────────┬──────────────────────────────────┬────────────────────────────┬───────┤
│ ID │ Issue                      │ Original Wording / Flaw              │ Correction                       │ Repository / API Evidence  │ Status│
├────┼────────────────────────────┼──────────────────────────────────────┼──────────────────────────────────┼────────────────────────────┼───────┤
│ C1 │ timeoutMs in Mock Action   │ Defined timeoutMs as max wait for    │ REMOVED timeoutMs completely.    │ Playwright Java Route API  │ FIXED │
│    │                            │ route handler registration.          │ Route registration is immediate  │ has no timeout parameter.  │       │
│    │                            │                                      │ in-memory client operation. No   │ Network delays belong to   │       │
│    │                            │                                      │ latency/delay in Phase 10.       │ Phase 13 chaos injection.  │       │
├────┼────────────────────────────┼──────────────────────────────────────┼──────────────────────────────────┼────────────────────────────┼───────┤
│ C2 │ HTTP Method Set            │ Parameter table listed 6 methods,    │ Synchronized canonical set:      │ RFC 7231 / HTTP standard.  │ FIXED │
│    │                            │ while prose later included HEAD and  │ GET, POST, PUT, DELETE, PATCH,   │ Normalized to uppercase    │       │
│    │                            │ OPTIONS.                             │ HEAD, OPTIONS, *                 │ before validation.         │       │
├────┼────────────────────────────┼──────────────────────────────────────┼──────────────────────────────────┼────────────────────────────┼───────┤
│ C3 │ Route Cleanup Ownership    │ Referenced unrouteAll() in ordinary  │ Ordinary cleanup unroutes ONLY   │ Playwright unroute(url,    │ FIXED │
│    │ & Handler Determinism      │ cleanup, indiscriminately dropping   │ OpenAutomate-managed handlers via│ handler) unbinds specific  │       │
│    │                            │ routes from other components.        │ registry. unrouteAll() restricted│ handlers without dropping  │       │
│    │                            │                                      │ to whole-context destruction.    │ platform routes.           │       │
├────┼────────────────────────────┼──────────────────────────────────────┼──────────────────────────────────┼────────────────────────────┼───────┤
│ C4 │ Routing Scope:             │ Prototyped Page.route() while calling│ Routes registered on             │ BrowserContext.route()     │ FIXED │
│    │ Context vs Page            │ Phase 10 context-level actions.      │ BrowserContext to cover primary  │ covers popups; disables    │       │
│    │                            │ Omitted popup & SW limitations.      │ page + popups. SW limitations    │ HTTP cache automatically;  │       │
│    │                            │                                      │ and cache disablement documented.│ SW policy is documented.   │       │
├────┼────────────────────────────┼──────────────────────────────────────┼──────────────────────────────────┼────────────────────────────┼───────┤
│ C5 │ Console Buffer Eviction    │ Ambiguous stepIndex (null vs 0) and  │ Single canonical: stepIndex=null │ Thread-safe circular       │ FIXED │
│    │ & Step Correlation         │ unspecified behavior when buffer     │ for out-of-step events. FIFO     │ buffer capped at 1,000;    │       │
│    │                            │ reaches 1,000 all-error messages.    │ eviction of non-errors first;    │ truncated=true on drop.    │       │
│    │                            │                                      │ FIFO of errors if all errors.    │                            │       │
├────┼────────────────────────────┼──────────────────────────────────────┼──────────────────────────────────┼────────────────────────────┼───────┤
│ C6 │ Network Safety Threat Model│ Equated route mocking to classical   │ Clarified 4-layer model: browser/│ NetworkSafetyValidator.java│ FIXED │
│    │ & Enforcement Boundaries   │ server-side SSRF without detailing   │ worker egress, redirects, DNS    │ enforces IP/DNS check;     │       │
│    │                            │ metadata and local navigation rules. │ rebinding, metadata denial is    │ local navigation exception │       │
│    │                            │                                      │ unconditional (never bypassed).  │ cannot bypass metadata.    │       │
├────┼────────────────────────────┼──────────────────────────────────────┼──────────────────────────────────┼────────────────────────────┼───────┤
│ C7 │ Video Artifact Naming      │ Unclear popup video naming, context  │ Multiple videos named: video.webm│ BrowserTabManager tracks   │ FIXED │
│    │ & Mapping Determinism      │ close failure masking original test  │ and video-popup-<N>.webm. Context│ pages; rename occurs after │       │
│    │                            │ error, retry/cleanup mechanics.      │ close exceptions suppressed to   │ context close before       │       │
│    │                            │                                      │ preserve test failure. 3x retry. │ upload. Zero schema DDL.   │       │
├────┼────────────────────────────┼──────────────────────────────────────┼──────────────────────────────────┼────────────────────────────┼───────┤
│ C8 │ Video Finalization Failure │ Unspecified execution status when    │ If test passes but required video│ ExecutionResult status     │ FIXED │
│    │ Semantics                  │ test succeeds but video finalization │ finalization fails, result is    │ transitions to FAILED with │       │
│    │                            │ or persistence fails.                │ FAILED (ARTIFACT_FINALIZATION_   │ ARTIFACT_FINALIZATION_     │       │
│    │                            │                                      │ FAILURE). Never silent pass.     │ FAILURE. No new status.    │       │
├────┼────────────────────────────┼──────────────────────────────────────┼──────────────────────────────────┼────────────────────────────┼───────┤
│ C9 │ Versioned Permissions      │ Permission matrix lacked engine/API  │ Pinned to Playwright Java 1.48.0,│ Playwright 1.48.0 bundled  │ FIXED │
│    │ & Canonical Status         │ version context; earlier draft       │ Chromium 130, Firefox 131,       │ revisions; canonical status│       │
│    │                            │ proposed UNSUPPORTED_BY_BROWSER.     │ WebKit 18. Engine failure maps   │ strictly: PASSED, FAILED.  │       │
│    │                            │                                      │ cleanly to canonical FAILED.     │                            │       │
├────┼────────────────────────────┼──────────────────────────────────────┼──────────────────────────────────┼────────────────────────────┼───────┤
│ C10│ Test Count Derivation &    │ Claimed "27-combination matrix"      │ Explicitly derived planned       │ 2,088 standard / 2,156     │ FIXED │
│    │ Baseline Accounting        │ without deriving it; conflated       │ scenarios (24), cross-browser    │ active footprint preserved.│       │
│    │                            │ planned inventory with active tests. │ (45), unit (18), parity (4), etc.│ Planned vs executed split. │       │
├────┼────────────────────────────┼──────────────────────────────────────┼──────────────────────────────────┼────────────────────────────┼───────┤
│ C11│ Database Migration (V16)   │ Proposed Flyway V16 migration to add │ NO DATABASE MIGRATION REQUIRED.  │ V12 migration lines 7-11   │ FIXED │
│    │                            │ video_recorded column to executions. │ execution_artifacts already has  │ supports 'VIDEO' and       │       │
│    │                            │                                      │ VIDEO and CONSOLE_LOG in V12.    │ 'CONSOLE_LOG'. Zero DDL.   │       │
├────┼────────────────────────────┼──────────────────────────────────────┼──────────────────────────────────┼────────────────────────────┼───────┤
│ C12│ Extension Scope Boundary   │ Proposed modifying extension/src/    │ ZERO EXTENSION CHANGES REQUIRED. │ Extension is strictly DOM  │ FIXED │
│    │                            │ types for Phase 10 ActionTypes.      │ Authoring is WebApp/API only.    │ spy/recorder; context actions│      │
│    │                            │                                      │ Do not alter extension enum.     │ are not DOM-recorded.      │       │
├────┼────────────────────────────┼──────────────────────────────────────┼──────────────────────────────────┼────────────────────────────┼───────┤
│ C13│ Worker Upload Endpoint     │ Cited /api/v1/grid/workers/          │ Canonical endpoint:              │ GridAssignmentController.  │ FIXED │
│    │ Canonical Path             │ assignments/{id}/artifacts           │ POST /api/v1/grid/workers/       │ java lines 330–375 with    │       │
│    │                            │                                      │ {workerId}/assignments/          │ HMAC token & CAS fencing.  │       │
│    │                            │                                      │ {assignmentId}/artifacts         │                            │       │
├────┼────────────────────────────┼──────────────────────────────────────┼──────────────────────────────────┼────────────────────────────┼───────┤
│ C14│ C6 Test Category Ambiguity │ C6 was labelled "Backend Integration │ Canonically classified C6 as a   │ Maven Surefire standard run│ FIXED │
│    │                            │ Test" in §14.1 but listed under Unit │ Backend Contract Test in         │ includes all 1,009 backend │       │
│    │                            │ & Contract Tests in §14.3.           │ Category 3. Counted once.        │ contract/service tests.    │       │
├────┼────────────────────────────┼──────────────────────────────────────┼──────────────────────────────────┼────────────────────────────┼───────┤
│ C15│ Distributed Telemetry      │ Distributed Telemetry Parity was not │ Explicitly mapped to scenarios   │ Verifies C1/C2/C5 parity in│ FIXED │
│    │ Parity Mapping             │ mapped to its originating telemetry  │ C1, C2, and C5 under remote Grid │ GridRemoteExecutionEndToEnd│       │
│    │                            │ scenarios in the inventory.          │ Worker execution. Counted once.  │ IntegrationTest.           │       │
├────┼────────────────────────────┼──────────────────────────────────────┼──────────────────────────────────┼────────────────────────────┼───────┤
│ C16│ Distributed Parity Scope   │ Matrix used vague "(Covered X)" label│ Replaced with explicit scope:    │ Avoids overclaiming parity │ FIXED │
│    │ Disambiguation in §14.4    │ implying one parity test proves all  │ exactly 4 dedicated parity tests │ coverage across unverified │       │
│    │                            │ scenarios in that category.          │ identified; others marked as not │ scenarios.                 │       │
│    │                            │                                      │ independently included in parity.│                            │       │
├────┼────────────────────────────┼──────────────────────────────────────┼──────────────────────────────────┼────────────────────────────┼───────┤
│ C17│ Expected Product Outcome vs│ Product outcomes (BLOCKED, FAIL,     │ Separated expected product/engine│ Canonical statuses remain  │ FIXED │
│    │ Test Verification Status   │ REJECT) conflated with test result.  │ outcome from test verification   │ PASSED, FAILED, ERROR. Test│       │
│    │                            │                                      │ status (PLAN: PASS assertion).   │ assertion verifies outcome.│       │
└────┴────────────────────────────┴──────────────────────────────────────┴──────────────────────────────────┴────────────────────────────┴───────┘
```

---

## 3. Canonical Phase 10 Contract

Phase 10 introduces exactly four new canonical browser interaction actions into `execution-core` and the platform:

```java
package com.openautomate.model;

public enum ActionType {
    // ... Existing Core and Phase 9 Actions ...
    
    // Phase 10: Advanced Browser Capabilities
    MOCK_NETWORK_RESPONSE,
    CLEAR_NETWORK_MOCKS,
    GRANT_PERMISSIONS,
    CLEAR_PERMISSIONS
}
```

### 3.1 Action Definitions and Parameter Schemas

```
┌────────────────────────────────────────────────────────────────────────────────────────────────────────┐
│                                       CANONICAL ACTION SCHEMAS                                         │
├────────────────────────┬───────────────────┬───────────┬───────────────┬───────────────────────────────┤
│ ActionType             │ Parameter Key     │ Type      │ Default       │ Constraints / Description     │
├────────────────────────┼───────────────────┼───────────┼───────────────┼───────────────────────────────┤
│ MOCK_NETWORK_RESPONSE  │ urlPattern        │ String    │ (Required)    │ Glob pattern or regex:pattern.│
│                        │ httpMethod        │ String    │ "*"           │ Canonical: GET, POST, PUT,    │
│                        │                   │           │               │ DELETE, PATCH, HEAD, OPTIONS, │
│                        │                   │           │               │ or * (case-insensitive enum). │
│                        │ statusCode        │ Integer   │ 200           │ Integer range: 100 to 599.    │
│                        │ contentType       │ String    │ "application/ │ Valid MIME type string.       │
│                        │                   │           │ json"         │                               │
│                        │ responseBody      │ String    │ ""            │ Static body string (JSON/text)│
│                        │                   │           │               │ supports ${var} interpolation.│
│                        │ responseHeaders   │ Map<S,S>  │ {}            │ Optional HTTP response headers│
├────────────────────────┼───────────────────┼───────────┼───────────────┼───────────────────────────────┤
│ CLEAR_NETWORK_MOCKS    │ urlPattern        │ String    │ null          │ Optional. If provided, unroute│
│                        │                   │           │               │ managed pattern. If null/empty│
│                        │                   │           │               │ clears all managed routes.    │
├────────────────────────┼───────────────────┼───────────┼───────────────┼───────────────────────────────┤
│ GRANT_PERMISSIONS      │ permissions       │ List<Str> │ (Required)    │ Non-empty list of permission  │
│                        │                   │           │               │ tokens (e.g. geolocation).    │
│                        │ origin            │ String    │ null          │ Optional target origin URL.   │
│                        │                   │           │               │ If omitted, applies context-  │
│                        │                   │           │               │ wide to all origins.          │
├────────────────────────┼───────────────────┼───────────┼───────────────┼───────────────────────────────┤
│ CLEAR_PERMISSIONS      │ (none)            │ -         │ -             │ Clears all permissions across │
│                        │                   │           │               │ the active BrowserContext.    │
└────────────────────────┴───────────────────┴───────────┴───────────────┴───────────────────────────────┘
```

### 3.2 Context-Level Nature & Target Resolution

Unlike Phase 0–9 actions, Phase 10 actions are **Context-Level / Page-Level Configuration Actions**.
- They do **not** target a DOM element.
- `targetLocator`, `selector`, or `elementId` are **strictly prohibited** for Phase 10 actions.
- `TestCaseValidationService` validates that `targetLocator` is null or empty when action type is one of the four Phase 10 types; non-empty locators result in an HTTP 400 validation error.
- Execution occurs directly against `BrowserSessionContext` (`BrowserContext` for network mocking and permissions).

---

## 4. Network Mocking Contract

### 4.1 Routing Scope: Context-Level Interception
OpenAutomate binds network interception at the **`BrowserContext` level** (`browserContext.route(...)`).
- **Primary Page & Popups:** Because route handlers are attached to the `BrowserContext`, all pages currently open or subsequently opened during the test case (such as child tabs or popups created via `window.open`) automatically inherit the registered network mocks.
- **Service Worker Interception & Limitations:**
  - Playwright's network routing does **not** intercept requests initiated from Service Workers by default.
  - In OpenAutomate, the context policy is `ServiceWorkerPolicy.ALLOW` (standard browser web behavior).
  - Explicit Limitation: Background network requests dispatched exclusively from Service Worker threads without traversing the window fetch/XHR stack bypass Playwright route handlers.
- **HTTP Cache Invalidation:**
  - Registering any Playwright route handler on a `BrowserContext` automatically disables the browser's HTTP cache for that context. Every HTTP request reaches the Playwright route pipeline or network, guaranteeing deterministic static mock fulfillment without stale browser cache hits.

### 4.2 Pattern Syntax: Glob vs Regex
1. **Glob Pattern (Default):**
   - If `urlPattern` does not begin with `regex:`, it is evaluated as a URL glob pattern.
   - Wildcards:
     - `*` matches any characters except `/`.
     - `**` matches any characters including `/`.
     - `?` matches a single character.
   - Example: `**/api/v1/users/**` matches `https://example.com/api/v1/users/123`.
2. **Regex Pattern (`regex:` Prefix):**
   - If `urlPattern` begins with `regex:`, the prefix is stripped and the remainder is compiled into a `java.util.regex.Pattern` passed to Playwright's regex route handler:
     ```java
     Pattern pattern = Pattern.compile(urlPattern.substring(6));
     browserContext.route(pattern, handler);
     ```
   - ReDoS Protection: Patterns are evaluated against a bounded complexity checker to reject catastrophic backtracking expressions.

### 4.3 Matching Precedence & Overlapping Rules
- **Playwright LIFO Rule:** Playwright evaluates route handlers in **reverse order of registration** (last registered matches first).
- If Step 1 registers `**/api/**` returning 200, and Step 2 registers `**/api/users` returning 404, a request to `/api/users` evaluates Step 2 first and receives 404.

### 4.4 Query Parameter Handling
- URL matching evaluates against the **complete URL string**, including query parameters (e.g. `https://example.com/api/search?q=test`).
- Globs matching path alone must end with `*` or `**` (e.g. `**/api/search*`) to match requests containing query strings.

### 4.5 Canonical HTTP Method Set & Normalization
- Canonical allowed methods: `GET`, `POST`, `PUT`, `DELETE`, `PATCH`, `HEAD`, `OPTIONS`, `*`.
- Input values are trimmed and normalized to uppercase prior to validation and execution.
- When `httpMethod` is `*` (default), the route handler intercepts all HTTP verbs.
- When a specific method is configured (e.g. `POST`), the route handler checks `route.request().method()`. If the method does not match, it calls `route.fallback()` (or `route.resume()`) to pass the request through.

### 4.6 Variable Interpolation
- `VariableInterpolator` interpolates execution dataset variables (`${var}`) inside `urlPattern`, `responseBody`, and values of `responseHeaders` prior to route handler attachment.

### 4.7 Deterministic Route Removal, Registry & Cleanup Ownership
To avoid accidental unrouting of internal platform routes, `BrowserSessionContext` maintains a **Managed Route Registry**:
- Every `MOCK_NETWORK_RESPONSE` records its compiled pattern, normalized pattern string, and exact `Consumer<Route>` handler reference in the session registry.
- **Pattern-Level Clear (`CLEAR_NETWORK_MOCKS` with `urlPattern`):**
  - Normalizes the input pattern string.
  - Locates all OpenAutomate-managed route registrations matching that normalized pattern.
  - For each matching registration, invokes Playwright `browserContext.unroute(pattern, handler)` passing the exact registered handler reference.
  - Clears all OpenAutomate mocks under that pattern (including multiple methods) without removing unrelated routes owned by other platform subsystems.
- **Clear-All (`CLEAR_NETWORK_MOCKS` without `urlPattern`):**
  - Iterates every OpenAutomate-managed route in the registry and unroutes each by exact handler reference via `browserContext.unroute(pattern, handler)`.
  - Clears the session registry.
  - Strictly does **NOT** invoke `browserContext.unrouteAll()` during ordinary route cleanup, ensuring that routes owned by other accepted platform mechanisms (such as internal tracing, asset capture, or recorder proxies) are not indiscriminately dropped.
- **Lifecycle Boundary — Whole-Context Destruction:**
  - Distinct from ordinary managed-route cleanup, when a test case completes its entire execution lifecycle, the entire Playwright `BrowserContext` is destroyed via `browserContext.close()`. Context destruction tears down all context-scoped memory, pages, and network hooks.
  - Ordinary cleanup within an active session relies exclusively on exact handler unrouting via the Managed Route Registry.

---

## 5. Permission Compatibility Contract

### 5.1 Versioned Verification Context
Permission behavior is defined against the verified engine runtime:
- **Playwright Java Engine:** 1.48.0
- **Bundled Engine Revisions:**
  - Chromium: 130.0.6723.31 (Revision 1140)
  - Firefox: 131.0 (Revision 1465)
  - WebKit: 18.0 (Revision 2083)

### 5.2 Tri-Engine Compatibility Matrix

```
┌────────────────────────────────────────────────────────────────────────────────────────────────────────┐
│                                   TRI-ENGINE PERMISSION MATRIX                                         │
├────────────────────┬───────────────────┬───────────────────┬───────────────────┬───────────────────────┤
│ Permission Token   │ Chromium 130      │ Firefox 131       │ WebKit 18         │ Playwright Behavior   │
├────────────────────┼───────────────────┼───────────────────┼───────────────────┼───────────────────────┤
│ geolocation        │ SUPPORTED         │ SUPPORTED         │ SUPPORTED         │ Granted on Context    │
├────────────────────┼───────────────────┼───────────────────┼───────────────────┼───────────────────────┤
│ notifications      │ SUPPORTED         │ SUPPORTED         │ UNSUPPORTED       │ WebKit throws error   │
├────────────────────┼───────────────────┼───────────────────┼───────────────────┼───────────────────────┤
│ camera             │ SUPPORTED         │ SUPPORTED         │ UNSUPPORTED       │ WebKit throws error   │
├────────────────────┼───────────────────┼───────────────────┼───────────────────┼───────────────────────┤
│ microphone         │ SUPPORTED         │ SUPPORTED         │ UNSUPPORTED       │ WebKit throws error   │
├────────────────────┼───────────────────┼───────────────────┼───────────────────┼───────────────────────┤
│ clipboard-read     │ SUPPORTED         │ UNSUPPORTED       │ UNSUPPORTED       │ Non-Chromium throws   │
├────────────────────┼───────────────────┼───────────────────┼───────────────────┼───────────────────────┤
│ clipboard-write    │ SUPPORTED         │ SUPPORTED         │ UNSUPPORTED       │ WebKit throws error   │
├────────────────────┼───────────────────┼───────────────────┼───────────────────┼───────────────────────┤
│ midi               │ SUPPORTED         │ UNSUPPORTED       │ UNSUPPORTED       │ Non-Chromium throws   │
└────────────────────┴───────────────────┴───────────────────┴───────────────────┴───────────────────────┘
```

### 5.3 Canonical Status Mapping & Error Handling
In accordance with OpenAutomate's zero-patchwork governance:
- **No Non-Standard Statuses:** Statuses such as `UNSUPPORTED_BY_BROWSER` or `PASSED_WITH_LIMITATION` are strictly prohibited. The canonical execution status enum (`PASSED`, `FAILED`, `ERROR`) remains unmodified.
- **Supported Permission Grant:** Executed via `context.grantPermissions(permissions, options)` -> returns `StepExecutionStatus.PASSED`.
- **Unsupported Permission Grant:** When an underlying browser engine throws an unsupported feature exception (e.g. WebKit rejecting `notifications`), the step execution completes with `StepExecutionStatus.FAILED`.
  - The step result populates `StepFailureDetails` with:
    - `failureType = "UNSUPPORTED_BROWSER_CAPABILITY"`
    - `message = "Browser engine 'webkit' does not support permission 'notifications'."`
- **Invalid Permission Token:** Unrecognized permission tokens are rejected by `TestCaseValidationService` at draft validation time (HTTP 400). If bypassed, runtime execution fails with `StepExecutionStatus.FAILED`.
- **Permission Reset:** `CLEAR_PERMISSIONS` executes `context.clearPermissions()` -> returns `StepExecutionStatus.PASSED`.

---

## 6. Console Telemetry Contract

### 6.1 Telemetry Collection Architecture
Console telemetry is collected per test-case execution through native Playwright listeners registered on `Page` creation:
1. `page.onConsoleMessage(msg -> collector.recordConsole(msg))`
2. `page.onPageError(error -> collector.recordPageError(error))`

### 6.2 Bounded Buffer & Eviction Policy
- `ConsoleMessageCollector` maintains a thread-safe, bounded circular buffer per test case.
- **Maximum Buffer Size:** `maxMessages = 1,000`.
- **Deterministic Eviction Policy:**
  1. When the buffer reaches 1,000 entries and a new message arrives:
     - If the buffer contains any non-error entries (`DEBUG`, `INFO`, `WARN`), evict the **oldest non-error entry** (preferential retention of errors).
     - If the buffer is completely full of `ERROR` entries, evict the **oldest `ERROR` entry** (FIFO eviction among errors).
  2. The boolean flag `truncated` is set to `true` the first time ANY message is dropped/evicted due to capacity exhaustion.
  3. The buffer size strictly never exceeds 1,000 entries under any circumstances.

### 6.3 Console Log Record Schema

```json
{
  "timestamp": "2026-11-21T18:32:10.142Z",
  "level": "ERROR",
  "text": "Uncaught TypeError: Cannot read properties of undefined (reading 'submit')",
  "location": "https://example.com/assets/app.js:412:18",
  "stepIndex": 3
}
```

- **Log Level Enum:** `DEBUG`, `INFO`, `WARN`, `ERROR`.
- **Timestamps:** Exact ISO 8601 UTC timestamp with millisecond precision.
- **Canonical Step Index Correlation:**
  - Active steps are 1-based integers ($1, 2, \dots, N$).
  - Any console message or page error occurring outside an executing step (e.g. during initial page navigation before Step 1, or after the final step) has **`stepIndex = null`** (in Java `Integer stepIndex = null` and JSON `"stepIndex": null`). The representation `stepIndex = 0` is deprecated and prohibited.

### 6.4 Secret Redaction
Before buffering or serialization, all console message text and location strings are scrubbed using canonical redaction patterns:
- Auth headers / Bearer tokens: `Bearer\s+[A-Za-z0-9\-\._~\+\/]+=*` -> `Bearer [MASKED]`
- Query parameter keys matching `(?i)(password|token|secret|key|api_key|access_token)=([^&]+)` -> `$1=[MASKED]`
- Common sensitive JSON keys -> `"[MASKED]"`

### 6.5 Dual Persistence and Diagnostic Model
1. **Immediate Step Diagnostic:** Any `onPageError` or `ERROR`-level console message emitted during step execution is attached directly to `StepExecutionResult.diagnostic.consoleErrors` (list of strings, max 10 entries) for immediate display on failed step cards.
2. **Complete Execution Log Artifact:** The complete bounded 1,000-message buffer is serialized to `console-logs.json` and registered in `execution_artifacts` with `artifact_type = 'CONSOLE_LOG'`.

---

## 7. Video Artifact Lifecycle Contract

### 7.1 Recording Scope, Page Tracking & Deterministic Naming
- **Canonical Granularity:** Test-Case Level (configured on `BrowserContext`).
- Configured at context initialization:
  ```java
  new Browser.NewContextOptions()
      .setRecordVideoDir(tempArtifactDir)
      .setRecordVideoSize(1280, 720)
  ```
- **Page Video Association & Distinguishing Primary vs Popups:**
  - In `BrowserSessionContext`, the initial page created with the context is registered in `BrowserTabManager` with page ID `"main"` (the primary page).
  - Secondary pages (child tabs or popups opened via `window.open` or link targets) are tracked via `tabManager.addPageCreatedListener(page -> ...)` and assigned sequential, monotonically increasing 1-based popup indices (`popup-1`, `popup-2`, etc.) matching their chronological creation order.
  - While pages are active, OpenAutomate maps each `Page` reference (and its page ID) to its Playwright `page.video().path()`.
- **Resolution After Finalization & Timing of Canonical Renaming:**
  - Playwright records each page into an internally generated temporary filename (e.g. `<uuid>.webm`).
  - When `browserContext.close()` completes, Playwright finishes writing and releases file locks on all `.webm` files in `recordVideoDir`.
  - Canonical renaming occurs immediately **after context closure finalization** and **before artifact registration or worker streaming upload**:
    - The primary page video is renamed/copied to `video.webm`.
    - Secondary popup videos are renamed/copied to `video-popup-1.webm`, `video-popup-2.webm`, etc., matching their 1-based creation sequence.
  - **Collision and Ordering Behavior:** Because popup indices are assigned from an atomic counter in creation order, popup numbering is strictly deterministic and collision-free. If a popup was closed before any video frames were recorded and Playwright produced no file, that missing file is omitted without shifting the indices of other recorded popups.

### 7.2 Finalization Failure Semantics & Error Precedence
- Video files are finalized by Playwright **only when `BrowserContext` is closed**.
- Deterministic closure is guaranteed in a `finally` block in `ExecutionService` and `RemoteExecutionRunner`.
- **Error Precedence & Status Mapping (Preserving Canonical Status Model):**
  - **Rule 1 (Test Steps Failed + Finalization Failed):** The original test failure (assertion failure or step error) is preserved as the authoritative primary outcome (`FAILED` or `ERROR`). The finalization failure is attached via `e.addSuppressed(closeException)` and logged. The original test failure is **never** masked.
  - **Rule 2 (Test Steps Succeeded + Finalization Failed):** When `recordVideo = true` is requested, video recording is a mandatory execution deliverable. If video finalization or artifact persistence fails (e.g. disk I/O, corrupted container, upload failure after 3 retries):
    - The execution result transitions to `ExecutionStatus.FAILED`.
    - It is **never** silently treated as `PASSED`.
    - `failureDetails` is populated with `failureType = "ARTIFACT_FINALIZATION_FAILURE"` and a descriptive diagnostic message (e.g. `"Video recording was requested but artifact finalization failed: <error>"`).
    - No new execution status is added; canonical `FAILED` is used.
- **Cleanup Behavior:** Even upon finalization failure, temporary video files on disk are safely purged in an error-handling block, preventing disk exhaustion on workers and control plane.

### 7.3 Distributed Worker Streaming & Cleanup
- Distributed workers stream finalized `.webm` files to the Control Plane using the canonical endpoint:
  ```http
  POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts
  ```
- Handled with 5-minute post-completion grace period, HMAC upload token validation, and CAS `claim_generation` fencing.
- Worker performs up to 3 retries with exponential backoff ($1\text{s}, 2\text{s}, 4\text{s}$) on transient network failures.
- Upon successful upload, temporary video files on the worker disk are immediately deleted.

### 7.4 Zero Database Schema Changes
- All video artifacts are persisted in the existing `execution_artifacts` table.
- **NO `video_recorded` column in `executions`. NO Flyway `V16` migration.**

---

## 8. Database Migration Decision (Flyway V16 Analysis)

### 8.1 Empirical Schema Inspection
Inspection of existing PostgreSQL migrations confirms:
- `V1__init_openautomate_platform.sql`: Created `execution_artifacts` table.
- `V12__expand_execution_artifacts_type_for_downloads.sql` (lines 7–11):
  ```sql
  ALTER TABLE execution_artifacts
      DROP CONSTRAINT IF EXISTS ck_execution_artifacts_type;

  ALTER TABLE execution_artifacts
      ADD CONSTRAINT ck_execution_artifacts_type
      CHECK (artifact_type IN ('SCREENSHOT', 'VIDEO', 'TRACE', 'LOG', 'DOWNLOAD', 'CONSOLE_LOG'));
  ```

### 8.2 Architectural Verdict
**NO FLYWAY V16 DATABASE MIGRATION IS REQUIRED FOR PHASE 10.**  
`execution_artifacts` already contains check constraint values `'VIDEO'` and `'CONSOLE_LOG'`. Video presence is derived from artifact associations, avoiding redundant denormalized flags.

---

## 9. Extension Impact Decision

### 9.1 Functional Boundary
OpenAutomate's Chrome Extension (`extension/`) is an authoring tool designed exclusively for live DOM element inspection via the Object Spy HUD and recording user interactions.

### 9.2 Context Actions vs DOM Recording
- Phase 10 capabilities (`MOCK_NETWORK_RESPONSE`, `CLEAR_NETWORK_MOCKS`, `GRANT_PERMISSIONS`, `CLEAR_PERMISSIONS`) are context-level actions authored declaratively in the WebApp Test Case Editor or configured via API.
- The Chrome Extension does not capture or inject network route mocking or browser permission overrides into recorded user sessions.

### 9.3 Architectural Verdict
**ZERO EXTENSION CHANGES ARE REQUIRED FOR PHASE 10.**  
The extension's `ActionType` enum in `extension/src/common/types.ts` must **not** be modified.

---

## 10. Security and Network Safety Contract

### 10.1 Layered Defense Architecture & Threat Model
Browser route mocking is not classical server-side SSRF because mock payloads are fulfilled inside the browser engine. The actual threats are:
1. **Worker/Browser Egress to Prohibited Destinations:** Tests attempting to navigate to or route through internal administrative interfaces or cloud metadata endpoints.
2. **Data Exfiltration via Fall-Through:** Malicious scripts attempting to read cloud metadata via unrouted fallback requests.
3. **ReDoS Denial of Service:** Catastrophic regex backtracking in user-authored regex patterns.

To mitigate these threats, OpenAutomate enforces a **4-Layer Defense Architecture**:

```
┌────────────────────────────────────────────────────────────────────────────────────────────────────────┐
│                                   4-LAYER NETWORK DEFENSE ARCHITECTURE                                 │
├───────┬───────────────────────────────┬────────────────────────────────────────────────────────────────┤
│ Layer │ Component / Boundary          │ Security Function & Guarantees                                 │
├───────┼───────────────────────────────┼────────────────────────────────────────────────────────────────┤
│ 1     │ TestCaseValidationService     │ • Syntactic validation of urlPattern, httpMethod, status.      │
│       │ (Control Plane Authoring)     │ • Rejection of static patterns explicitly naming metadata IPs. │
│       │                               │ • ReDoS complexity check rejecting nested quantifiers.         │
├───────┼───────────────────────────────┼────────────────────────────────────────────────────────────────┤
│ 2     │ BrowserContext.route          │ • Fulfills matched requests in-memory without network egress.  │
│       │ (Core Route Interception)     │ • Selective interception: unmatched requests fall through.     │
├───────┼───────────────────────────────┼────────────────────────────────────────────────────────────────┤
│ 3     │ NetworkSafetyValidator        │ • Validates navigation URLs before page navigation.            │
│       │ (Core Navigation Gate)        │ • Normalizes hostnames, IPv4-mapped IPv6, and alternate formats│
│       │                               │ • Mandatory, unconditional metadata denial (never bypassed).   │
│       │                               │ • Blocks loopback & RFC 1918 private subnets by default.       │
├───────┼───────────────────────────────┼────────────────────────────────────────────────────────────────┤
│ 4     │ Worker Host Network Isolation │ • OS/Container network egress filtering (iptables / VPC egress)│
│       │ (Infrastructure Perimeter)    │ • Mitigates DNS rebinding, unrouted traffic, and redirects.    │
└───────┴───────────────────────────────┴────────────────────────────────────────────────────────────────┘
```

### 10.2 Mandatory Security Controls & Clear Enforcement Boundaries
1. **Unconditional Cloud Metadata Denial:**
   - Target addresses: `169.254.169.254`, `metadata.google.internal`, and the entire link-local range `169.254.0.0/16`.
   - **Invariable Rule:** Access or navigation matching cloud metadata destinations is **unconditionally blocked and rejected**.
   - **Critical Boundary:** The `openautomate.execution.allow-local-navigation=true` configuration **NEVER overrides or bypasses metadata endpoint denial**.
2. **Private Network & Loopback Rules:**
   - Loopback (`127.0.0.1`, `localhost`, `::1`) and RFC 1918 private subnets (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`) are blocked by default.
   - Permitted only in isolated development/test environments when `allowLocalNavigation = true`.
3. **Alternate Address Encodings:**
   - `NetworkSafetyValidator` normalizes IPv4-mapped IPv6 addresses (e.g. `::ffff:169.254.169.254`), decimal representations, and octal encodings prior to evaluation.
4. **Protocol Restriction:** Only `http` and `https` schemes are permitted. Internal schemes (`file:`, `data:`, `chrome:`, `about:`) are rejected.
5. **Regex Complexity Check:** User regex patterns (prefixed with `regex:`) are evaluated for nesting and catastrophic backtracking; complex or nested quantifier patterns are rejected by `TestCaseValidationService`.

### 10.3 Explicit Boundaries: What Route Mocking Does NOT Provide Alone
To avoid security overclaiming:
- **Unmatched Requests:** Route mocking is selective. Requests that do not match a configured mock pattern fall through to standard browser network egress. Route mocking alone is **not** an egress firewall.
- **HTTP Redirects (301/302/307):** If a mocked or remote endpoint responds with an HTTP redirect to a metadata or prohibited destination, subsequent requests are evaluated against route handlers. If unrouted, defense relies on Layer 3 (navigation validation for top-level navigation) and Layer 4 (worker network perimeter firewalls).
- **DNS Rebinding:** If a public domain resolves to a benign IP during pre-navigation validation, but rebinds to an internal private IP on subsequent browser fetch, application-level pre-checks cannot detect the change. Layer 4 infrastructure VPC egress firewalls on worker nodes enforce the true boundary.
- **Service Workers:** Requests dispatched by background Service Workers bypass Playwright route handlers under `ServiceWorkerPolicy.ALLOW`.

---

## 11. Distributed Worker Upload Contract

### 11.1 Canonical Endpoint
Artifact streaming from distributed workers to the Control Plane utilizes the existing, hardened endpoint:
```http
POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts
Content-Type: multipart/form-data
X-Artifact-Upload-Token: <token>
```

### 11.2 Authentication & Concurrency Fencing
As implemented in `GridAssignmentController.java` (lines 330–375):
1. **Worker Principal Authentication:** Enforces that the calling HTTP client presents valid worker credentials matching `{workerId}`.
2. **HMAC Upload Token Validation:** `X-Artifact-Upload-Token` is verified against the constant-time SHA-256 hash `uploadTokenHash` issued in the assignment dispatch package.
3. **CAS Generation Fencing (`claim_generation`):** If a worker's lease expired and the assignment was reassigned, the CAS check rejects the upload with HTTP 409 Conflict.
4. **Grace Period Window:** Artifacts are accepted up to 5 minutes after assignment completion.
5. **Idempotency & Checksum Verification:** SHA-256 integrity verification prevents file corruption and gracefully handles upload retries.

---

## 12. Reconciled Test Baseline

### 12.1 Ground-Truth Accounting Matrix

The following table provides the unambiguous, verified test accounting across the entire OpenAutomate repository:

```
┌────────────────────────────────────────────────────────────────────────────────────────────────────────┐
│                                   RECONCILED TEST BASELINE MATRIX                                      │
├───────────────────────────────┬───────────────────────────┬──────────────┬──────────────┬──────────────┤
│ Subsystem / Component         │ Test Framework / Tool     │ Standard Run │ Integration  │ Active Total │
├───────────────────────────────┼───────────────────────────┼──────────────┼──────────────┼──────────────┤
│ 1. backend                    │ Maven Surefire (Unit)     │ 1,009        │ -            │ 1,009        │
│ 2. execution-core             │ Maven Surefire (Unit)     │ 409          │ -            │ 409          │
│ 3. worker                     │ Maven Surefire (Unit)     │ 74           │ -            │ 74           │
│ 4. frontend                   │ Vitest (Unit / Component) │ 414          │ -            │ 414          │
│ 5. extension                  │ Vitest (Unit / Component) │ 182          │ -            │ 182          │
├───────────────────────────────┼───────────────────────────┼──────────────┼──────────────┼──────────────┤
│ **STANDARD MODULE RUN SUM**   │                           │ **2,088**    │ -            │ **2,088**    │
├───────────────────────────────┼───────────────────────────┼──────────────┼──────────────┼──────────────┤
│ 6. Carry-Forward Integration  │ Stage B4 Cross-Browser    │ -            │ 21           │ 21           │
├───────────────────────────────┼───────────────────────────┼──────────────┼──────────────┼──────────────┤
│ **ACCEPTED B6 ACTIVE BASELINE**│ ($2,088 + 21)             │ -            │ -            │ **2,109**    │
├───────────────────────────────┼───────────────────────────┼──────────────┼──────────────┼──────────────┤
│ 7. Newly Added B7 Integration │ Stage B3 Cross-Browser    │ -            │ 24           │ 24           │
│ 8. Newly Added B7 Integration │ Stage B7 Cross-Browser    │ -            │ 18           │ 18           │
│ 9. Newly Added B7 Integration │ Stage B7 E2E Lifecycle    │ -            │ 5            │ 5            │
├───────────────────────────────┼───────────────────────────┼──────────────┼──────────────┼──────────────┤
│ **CUMULATIVE INTEGRATION INV**│ ($21 + 24 + 18 + 5)       │ -            │ **68**       │ **68**       │
├───────────────────────────────┼───────────────────────────┼──────────────┼──────────────┼──────────────┤
│ **ACTIVE TEST FOOTPRINT**     │ ($2,109 + 47 or 2,088 + 68)│ -            │ -           │ **2,156**    │
└───────────────────────────────┴───────────────────────────┴──────────────┴──────────────┴──────────────┘
```

### 12.2 Distinguishing Active Footprint vs Planned Phase 10 Tests
- **Active Footprint (Ground Truth Today):** 2,156 passing tests (2,088 standard unit + 68 integration).
- **Planned Phase 10 Test Additions (Derived in §14):**
  - **45** Tri-Engine Cross-Browser Integration Tests.
  - **4** Single-Engine Execution Integration Tests.
  - **18** Core Unit and Backend Contract Tests.
  - **4** Distributed Parity Integration Tests.
  - **6** Frontend Component Tests (Vitest).
  - **Total Planned New Tests:** **77 tests**.
  - **Projected Active Footprint at Phase 10 Closure:** $2,156 + 77 = \mathbf{2,233\text{ tests}}$.
- **Rule:** Planned tests are **never** counted toward active baseline totals until implemented and verified green with real execution logs.

---

## 13. Reconciled Stage 10-A through 10-H Dependency Plan

```
┌────────────────────────────────────────────────────────────────────────────────────────────────────────┐
│                                  STAGE DEPENDENCY FLOWCHART                                            │
├────────────────────────────────────────────────────────────────────────────────────────────────────────┤
│                                                                                                        │
│   [Stage 10-A: Contracts, Schemas & Draft Validation]                                                  │
│                 │                                                                                      │
│                 ▼                                                                                      │
│   [Stage 10-B: Core Engine — Network Mocking & Managed Route Registry]                                 │
│                 │                                                                                      │
│                 ▼                                                                                      │
│   [Stage 10-C: Core Engine — Browser Permission Management & Cross-Engine Execution]                   │
│                 │                                                                                      │
│                 ▼                                                                                      │
│   [Stage 10-D: Core Engine — Console Telemetry Capture & Buffer Bounding]                              │
│                 │                                                                                      │
│                 ▼                                                                                      │
│   [Stage 10-E: Core Engine — Video Recording Lifecycle, Finalization & Persistence]                    │
│                 │                                                                                      │
│                 ▼                                                                                      │
│   [Stage 10-F: Distributed Grid Worker Interception, Telemetry & Video Artifact Streaming]             │
│                 │                                                                                      │
│                 ▼                                                                                      │
│   [Stage 10-G: WebApp Authoring, Step Diagnostics & Video Playback UI]                                 │
│                 │                                                                                      │
│                 ▼                                                                                      │
│   [Stage 10-H: End-to-End Integration, Parity Validation & Cross-Browser Closure]                       │
│                                                                                                        │
└────────────────────────────────────────────────────────────────────────────────────────────────────────┘
```

### 13.1 Stage 10-A: Architectural Contracts, Action Types & Schema Definition
- **Status:** COMPLETED & VERIFIED.
- **Objective:** Establish canonical enum entries, DTOs, parameter models, execution request/dispatch options, and Layer-1 draft validation schemas for Phase 10 actions.
- **Prerequisites:** Phase 10 Scope Definition sign-off.
- **Modules Involved:** `execution-core`, `backend`.
- **Contracts Consumed:** `ActionType.java`, `ExecutionRequest.java`.
- **Contracts Produced:** Phase 10 `ActionType` values, `MockNetworkResponseParamsDto` (without timeoutMs), `GrantPermissionsParamsDto`, `ConsoleMessageDto`, `ExecutionConfigurationDto` telemetry flags, Layer-1 draft validation in `TestCaseValidationService`.
- **Completed Code Changes:** Add 4 action types to `ActionType.java`; add parameter DTOs in `com.openautomate.dto.browser`; update `ExecutionRequest` and `ExecutionConfigurationDto`; implement draft validation rules in `TestCaseValidationService` (HTTP method uppercase normalization, status code range check, non-empty permission check, target object/locator rejection, ReDoS check, metadata IP denial).
- **Prohibited Changes:** DO NOT modify `extension/` code; DO NOT create Flyway `V16` migration; DO NOT add `timeoutMs` or mock delay.
- **Verification Plan:** Unit tests verifying JSON serialization, validation constraints, and DTO round-trip.
- **Acceptance Criteria:** Compiles cleanly across all modules; serialization and validation tests passing.
- **Completion Evidence:** `Stage-10-A-Verification-Report.md` (6/6 DTO tests, 23/23 backend validation tests, 419 execution-core tests passing).

### 13.2 Stage 10-B: Core Engine — Network Mocking & Managed Route Registry
- **Status:** AUTHORIZED & PENDING IMPLEMENTATION.
- **Objective:** Implement `BrowserContext` route interception, deterministic managed unrouting registry, pattern matching (glob & `regex:`), `${var}` variable interpolation, and Layer-2/Layer-3 network safety enforcement in `execution-core`.
- **Prerequisites:** Stage 10-A completed and approved.
- **Modules Involved:** `execution-core`.
- **Contracts Consumed:** `MOCK_NETWORK_RESPONSE`, `CLEAR_NETWORK_MOCKS`, `MockNetworkResponseParamsDto` from Stage 10-A.
- **Contracts Produced:** `NetworkRouteStrategyHandler.java`, managed route registry in `BrowserSessionContext`.
- **Permitted Code Changes:** Implement `NetworkRouteStrategyHandler` in `com.openautomate.service.execution.advanced`; register handler with `StepExecutor`; implement managed route registry in `BrowserSessionContext`.
- **Prohibited Changes:** DO NOT implement permission handlers (deferred to Stage 10-C); DO NOT introduce mock delays (`sleep`); DO NOT bypass `NetworkSafetyValidator`; DO NOT introduce custom non-standard execution statuses; DO NOT use `unrouteAll()` in ordinary cleanup.
- **Verification Plan:** Headless Playwright integration tests verifying route mocking across HTTP methods (`GET, POST, PUT, DELETE, PATCH, HEAD, OPTIONS, *`), query params, regex patterns, `${var}` interpolation, pattern unrouting, clear-all unrouting, and metadata security blocking.
- **Acceptance Criteria:** Mocks return configured responses without network egress; unrouting deterministic; metadata destinations blocked; existing tests green.
- **Completion Evidence:** `NetworkRouteStrategyHandlerTest` and `Stage-10-B-Verification-Report.md` green.

### 13.3 Stage 10-C: Core Engine — Browser Permission Management & Cross-Engine Execution
- **Status:** PENDING.
- **Objective:** Implement context-wide and origin-scoped browser permission grants and clears, and engine capability failure mapping in `execution-core`.
- **Prerequisites:** Stage 10-B completed.
- **Modules Involved:** `execution-core`.
- **Contracts Consumed:** `GRANT_PERMISSIONS`, `CLEAR_PERMISSIONS`, `GrantPermissionsParamsDto` from Stage 10-A.
- **Contracts Produced:** `BrowserPermissionStrategyHandler.java`.
- **Permitted Code Changes:** Implement `BrowserPermissionStrategyHandler` in `com.openautomate.service.execution.advanced`; register with `StepExecutor`; map unsupported engine failures to canonical `StepExecutionStatus.FAILED` with `UNSUPPORTED_BROWSER_CAPABILITY`.
- **Prohibited Changes:** DO NOT introduce custom non-standard statuses (e.g. `UNSUPPORTED_BY_BROWSER`); DO NOT modify network routes.
- **Verification Plan:** Cross-browser Playwright tests verifying permission grants and clearing across Chromium, Firefox, and WebKit (including WebKit notifications rejection).
- **Acceptance Criteria:** Supported permissions granted without prompts; WebKit unsupported permissions fail with canonical `FAILED`; `clearPermissions` resets context permissions.
- **Completion Evidence:** `BrowserPermissionStrategyHandlerTest` and `Stage-10-C-Verification-Report.md` green.

### 13.4 Stage 10-D: Core Engine — Console Telemetry Capture & Buffer Bounding
- **Status:** PENDING.
- **Objective:** Implement console message listeners, page error handlers, bounded circular buffer (1,000 max), secret redaction, step correlation (`stepIndex = null` outside steps), and JSON artifact serialization in `execution-core`.
- **Prerequisites:** Stage 10-C completed.
- **Modules Involved:** `execution-core`.
- **Contracts Consumed:** `BrowserSessionContext.java`, `ConsoleMessageDto.java`, `StepExecutionResult.java`.
- **Contracts Produced:** `ConsoleMessageCollector.java`, `console-logs.json` artifact generator.
- **Permitted Code Changes:** Attach listeners in `BrowserSessionContext`; populate step diagnostic `consoleErrors`; redact sensitive tokens; serialize `console-logs.json`.
- **Prohibited Changes:** DO NOT create unbounded memory buffers; DO NOT log unmasked secrets; DO NOT use deprecated `stepIndex = 0`.
- **Verification Plan:** Unit and Playwright tests verifying console capture, error capture, secret scrubbing, buffer bounding at 1,000 entries with error preferential retention, and step index correlation.
- **Acceptance Criteria:** Messages captured, redacted, bounded, and serialized to `CONSOLE_LOG` artifact.
- **Completion Evidence:** `ConsoleMessageCollectorTest` and `Stage-10-D-Verification-Report.md` green.

### 13.5 Stage 10-E: Core Engine — Video Recording Lifecycle, Finalization & Persistence
- **Status:** PENDING.
- **Objective:** Implement context-level video recording lifecycle, multi-page video tracking (`video.webm`, `video-popup-<N>.webm`), deterministic post-close finalization, failure precedence rules, and local artifact persistence in `execution-core` and `backend`.
- **Prerequisites:** Stage 10-D completed.
- **Modules Involved:** `execution-core`, `backend`.
- **Contracts Consumed:** `ExecutionConfigurationDto.recordVideo`, `BrowserSessionContext.java`.
- **Contracts Produced:** Video options builder, popup video naming resolver, finalization error handler (`ARTIFACT_FINALIZATION_FAILURE`), local artifact storage registration.
- **Permitted Code Changes:** Configure `setRecordVideoDir` in `BrowserSessionContext`; track popup page IDs chronologically; rename files post-closure; register `VIDEO` artifacts in `execution_artifacts`.
- **Prohibited Changes:** DO NOT alter database schema or create Flyway migrations; DO NOT mask test step failures with finalization errors.
- **Verification Plan:** Headless Playwright tests verifying video file generation, multi-page popup naming, failure precedence (Rule 1: original failure preserved; Rule 2: passing test fails with `ARTIFACT_FINALIZATION_FAILURE` on close error).
- **Acceptance Criteria:** Valid `.webm` files produced for primary and popup pages; error precedence strictly enforced; zero database migrations.
- **Completion Evidence:** `PlaywrightVideoRecordingTest` and `Stage-10-E-Verification-Report.md` green.

### 13.6 Stage 10-F: Distributed Grid Worker Interception, Telemetry & Video Artifact Streaming
- **Status:** PENDING.
- **Objective:** Enable distributed Grid Workers to execute Phase 10 actions, collect telemetry, record video, and stream video and console log artifacts to Control Plane with retry backoff and fencing.
- **Prerequisites:** Stage 10-E completed.
- **Modules Involved:** `worker`, `backend`.
- **Contracts Consumed:** `ExecutionAssignmentPackage`, HMAC upload token, CAS `claim_generation`.
- **Contracts Produced:** Distributed artifact streaming client calling `POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts`.
- **Permitted Code Changes:** Update `RemoteExecutionRunner` and `WorkerLifecycleManager` for video finalization and streaming upload; enforce worker local disk cleanup.
- **Prohibited Changes:** DO NOT bypass HMAC token or CAS generation fencing; DO NOT retain temporary video files on worker disk after upload.
- **Verification Plan:** End-to-end distributed execution integration test asserting worker video generation, upload retry backoff, CAS fencing, and Control Plane verification.
- **Acceptance Criteria:** Worker executes Phase 10 actions, streams artifacts to Control Plane, and worker disk is purged.
- **Completion Evidence:** `GridRemoteExecutionEndToEndIntegrationTest` green and `Stage-10-F-Verification-Report.md`.

### 13.7 Stage 10-G: WebApp Authoring, Step Diagnostics & Video Playback UI
- **Status:** PENDING.
- **Objective:** Provide user interface authoring controls for Phase 10 actions and render video playback and console log drawer in execution results.
- **Prerequisites:** Stage 10-F completed.
- **Modules Involved:** `frontend`.
- **Contracts Consumed:** Backend REST APIs and artifact endpoints.
- **Contracts Produced:** Updated `TestCaseEditor.tsx`, HTML5 video player component, console log drawer with level filtering in `ExecutionResultsModal.tsx`.
- **Permitted Code Changes:** Form controls for Phase 10 actions; HTML5 video player; console logs viewer with log level filtering.
- **Prohibited Changes:** DO NOT modify `extension/` code; DO NOT introduce unsafe raw HTML injection in log rendering.
- **Verification Plan:** Vitest component tests in `TestCaseEditor.test.tsx` and `ExecutionResultsModal.test.tsx`.
- **Acceptance Criteria:** Users can author network mocks and permissions, view video playback, and inspect console logs in WebApp UI.
- **Completion Evidence:** Frontend Vitest suite 100% green and `Stage-10-G-Verification-Report.md`.

### 13.8 Stage 10-H: End-to-End Integration, Parity Validation & Cross-Browser Closure
- **Status:** PENDING.
- **Objective:** Final verification across all three engines (Chromium, Firefox, WebKit) and execution modes (local vs distributed), certifying complete monorepo health and closing Phase 10.
- **Prerequisites:** Stage 10-G completed.
- **Modules Involved:** Monorepo (`backend`, `execution-core`, `worker`, `frontend`, `extension`).
- **Contracts Consumed:** Full system implementation across all prior stages.
- **Contracts Produced:** Phase 10 Closure Report and signed verification matrices.
- **Permitted Code Changes:** Test suites and documentation only; zero functional code changes.
- **Prohibited Changes:** DO NOT weaken assertions or skip tests; DO NOT leave unverified scenarios.
- **Verification Plan:** Full monorepo regression across all modules + 45 tri-engine cross-browser tests + 4 single-engine integration tests + 18 unit/contract tests + 4 distributed parity tests + 6 frontend component tests (77 total planned tests).
- **Acceptance Criteria:** 100% green test suite across all modules (2,233 tests); local vs worker exact parity certified; tri-engine matrix certified.
- **Completion Evidence:** `PHASE-10-CLOSURE-REPORT.md` and `Stage-10-H-Verification-Report.md`.

---

## 14. Phase 10-H Verification Matrix & Scenario Derivation

### 14.1 Complete Scenario Inventory & Explicit Execution Scope
The Phase 10 verification scope encompasses exactly **24 distinct capability scenarios**, each assigned an explicit execution scope:

```
┌────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────┐
│                                       PHASE 10 SCENARIO SCOPE ASSIGNMENT TABLE                                         │
├────┬────────────────────┬──────────────────────────────────────────┬─────────────────────────────┬─────────────────────┤
│ ID │ Capability         │ Scenario Description                     │ Explicit Execution Scope    │ Test Count Derived  │
├────┼────────────────────┼──────────────────────────────────────────┼─────────────────────────────┼─────────────────────┤
│ N1 │ Network Mocking    │ Static JSON mock (200 OK)                │ Tri-Engine Integration      │ 3 (Cr, Fx, Wk)      │
│ N2 │ Network Mocking    │ Error response mock (404 / 500)          │ Tri-Engine Integration      │ 3 (Cr, Fx, Wk)      │
│ N3 │ Network Mocking    │ Custom headers & HTTP method filtering   │ Tri-Engine Integration      │ 3 (Cr, Fx, Wk)      │
│ N4 │ Network Mocking    │ URL Glob pattern matching & query params │ Tri-Engine Integration      │ 3 (Cr, Fx, Wk)      │
│ N5 │ Network Mocking    │ URL Regex pattern matching (regex:)      │ Tri-Engine Integration      │ 3 (Cr, Fx, Wk)      │
│ N6 │ Network Mocking    │ Variable interpolation in mock payload   │ Tri-Engine Integration      │ 3 (Cr, Fx, Wk)      │
│ N7 │ Network Mocking    │ Deterministic pattern-specific unroute   │ Tri-Engine Integration      │ 3 (Cr, Fx, Wk)      │
│ N8 │ Network Mocking    │ Clear all managed mock routes            │ Tri-Engine Integration      │ 3 (Cr, Fx, Wk)      │
│ N9 │ Network Mocking    │ Mandatory metadata endpoint blocking     │ Tri-Engine Integration      │ 3 (Cr, Fx, Wk)      │
├────┼────────────────────┼──────────────────────────────────────────┼─────────────────────────────┼─────────────────────┤
│ P1 │ Permissions        │ Grant supported permission (geolocation) │ Tri-Engine Integration      │ 3 (Cr, Fx, Wk)      │
│ P2 │ Permissions        │ Unsupported permission grant (WebKit)    │ Tri-Engine Integration      │ 3 (Cr, Fx, Wk)      │
│ P3 │ Permissions        │ Clear permissions on context             │ Tri-Engine Integration      │ 3 (Cr, Fx, Wk)      │
│ P4 │ Permissions        │ Invalid permission token rejection       │ Tri-Engine Integration      │ 3 (Cr, Fx, Wk)      │
├────┼────────────────────┼──────────────────────────────────────────┼─────────────────────────────┼─────────────────────┤
│ C1 │ Console Telemetry  │ Log / Info / Warn capture                │ Single-Engine (Cr) Integr.  │ 1 test              │
│ C2 │ Console Telemetry  │ Error / uncaught exception capture       │ Single-Engine (Cr) Integr.  │ 1 test              │
│ C3 │ Console Telemetry  │ Bounded buffer eviction at 1,000 entries │ Unit Test (Core Collector)  │ 1 test              │
│ C4 │ Console Telemetry  │ Sensitive secret redaction ([MASKED])    │ Unit Test (Core Collector)  │ 1 test              │
│ C5 │ Console Telemetry  │ Step correlation (stepIndex = null)      │ Single-Engine (Cr) Integr.  │ 1 test              │
│ C6 │ Console Telemetry  │ JSON artifact persistence (CONSOLE_LOG)  │ Backend Contract Test (Cat3)│ 1 test              │
├────┼────────────────────┼──────────────────────────────────────────┼─────────────────────────────┼─────────────────────┤
│ V1 │ Video Recording    │ Context video generation (.webm)         │ Tri-Engine Integration      │ 3 (Cr, Fx, Wk)      │
│ V2 │ Video Recording    │ Clean finalization & failure precedence  │ Tri-Engine Integration      │ 3 (Cr, Fx, Wk)      │
│ V3 │ Video Recording    │ Multi-page / popup deterministic naming  │ Single-Engine (Cr) Integr.  │ 1 test              │
│ V4 │ Video Recording    │ Worker upload, grace period & CAS fencing│ Distributed Parity (Video)  │ 1 test              │
│ V5 │ Video Recording    │ In-app frontend video playback           │ Frontend Component (Vitest) │ 1 test              │
└────┴────────────────────┴──────────────────────────────────────────┴─────────────────────────────┴─────────────────────┘
```

### 14.2 Derivation of the 45 Cross-Browser Integration Tests
The **45 Tri-Engine Cross-Browser Integration Tests** are derived directly from the scenarios assigned to the Tri-Engine scope:
1. **Network Mocking Scenarios (N1 through N9):** 9 scenarios $\times$ 3 browser engines = **27 tests**.
2. **Permission Scenarios (P1 through P4):** 4 scenarios $\times$ 3 browser engines = **12 tests**.
3. **Core Video Scenarios (V1 and V2):** 2 scenarios $\times$ 3 browser engines = **6 tests**.
- **Total Tri-Engine Cross-Browser Tests:** $27 + 12 + 6 = \mathbf{45\text{ tests}}$.

### 14.3 Full Test Scope Reconciliation & Category Breakdown (77 Planned Tests)
To ensure complete and transparent accounting across all test categories without duplicate counting:

```
┌────────────────────────────────────────────────────────────────────────────────────────────────────────┐
│                                   PLANNED TEST CATEGORY BREAKDOWN                                      │
├────┬───────────────────────────────────────┬──────────┬────────────────────────────────────────────────┤
│ Cat│ Category Name                         │ Test Cnt │ Explicit Itemized Scope / Mapping              │
├────┼───────────────────────────────────────┼──────────┼────────────────────────────────────────────────┤
│ 1  │ Tri-Engine Cross-Browser Integration  │ 45       │ • 27 Network (N1–N9 across Cr, Fx, Wk)         │
│    │                                       │          │ • 12 Permissions (P1–P4 across Cr, Fx, Wk)     │
│    │                                       │          │ • 6 Video (V1, V2 across Cr, Fx, Wk)           │
├────┼───────────────────────────────────────┼──────────┼────────────────────────────────────────────────┤
│ 2  │ Single-Engine Execution Integration   │ 4        │ • C1: Console message capture (Chromium)       │
│    │                                       │          │ • C2: Uncaught page error capture (Chromium)   │
│    │                                       │          │ • C5: Step index correlation (stepIndex=null)  │
│    │                                       │          │ • V3: Multi-page / popup video naming          │
├────┼───────────────────────────────────────┼──────────┼────────────────────────────────────────────────┤
│ 3  │ Core Unit & Backend Contract Tests    │ 18       │ • 8 Backend validation (TestCaseValidation)    │
│    │                                       │          │ • 4 ActionType & DTO serialization tests       │
│    │                                       │          │ • 2 Core Collector unit tests (C3 buffer, C4)  │
│    │                                       │          │ • 2 Managed Route Registry unit tests          │
│    │                                       │          │ • 1 Backend CONSOLE_LOG persistence test (C6)  │
│    │                                       │          │ • 1 Video path resolution / naming contract    │
├────┼───────────────────────────────────────┼──────────┼────────────────────────────────────────────────┤
│ 4  │ Distributed Parity Integration Tests  │ 4        │ • 1 Network Parity (derived from N1)           │
│    │                                       │          │ • 1 Permission Parity (derived from P1)        │
│    │                                       │          │ • 1 Telemetry Parity (derived from C1/C2/C5)   │
│    │                                       │          │ • 1 Video Upload & CAS Parity (scenario V4)    │
├────┼───────────────────────────────────────┼──────────┼────────────────────────────────────────────────┤
│ 5  │ Frontend Component Tests (Vitest)     │ 6        │ • 3 TestCaseEditor authoring form tests        │
│    │                                       │          │ • 1 ExecutionResultsModal video player (V5)    │
│    │                                       │          │ • 2 ExecutionResultsModal console viewer tests │
├────┼───────────────────────────────────────┼──────────┼────────────────────────────────────────────────┤
│    │ **TOTAL PLANNED NEW PHASE 10 TESTS**  │ **77**   │ Sum of Categories 1 through 5: 45+4+18+4+6=77  │
└────┴───────────────────────────────────────┴──────────┴────────────────────────────────────────────────┘
```

#### Detailed Accounting Clarifications:
1. **Canonical Classification of C6:**
   - Scenario C6 (`CONSOLE_LOG` artifact persistence) is canonically classified under **Category 3 (Core Unit & Backend Contract Tests)**.
   - *Scope:* Verifies JSON serialization of the bounded 1,000-message buffer into `console-logs.json`, filesystem storage via `ExecutionReportFilesystemService`, and database artifact record registration with `artifact_type = 'CONSOLE_LOG'` and SHA-256 calculation.
   - *Accounting Rule:* C6 is counted **exactly once** in Category 3. It is not counted in Category 2 (Single-Engine Integration Tests).
2. **Explicit Mapping of Distributed Telemetry Parity:**
   - The Distributed Telemetry Parity Test (1 test) in Category 4 is a derived integration test verifying the telemetry contracts established in **C1 (Console message capture), C2 (Uncaught error capture), and C5 (Step correlation)** across the distributed worker boundary.
   - *Scope:* Verifies that a test case executed remotely by `RemoteExecutionRunner` on a distributed Grid Worker captures console messages (C1) and page errors (C2), correlates them to step lifecycle (C5), attaches severe errors to `StepExecutionResult.diagnostic.consoleErrors`, and streams `console-logs.json` as a `CONSOLE_LOG` artifact to `POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts`. The resulting step telemetry and artifact metadata exhibit exact structural and functional parity with direct Control Plane local execution.
   - *Accounting Rule:* Distributed Telemetry Parity is counted **exactly once** in Category 4 as a derived parity test. It does not duplicate the single-engine telemetry tests (C1, C2, C5) in Category 2, nor does it introduce a new capability scenario.

### 14.4 Tri-Engine Verification Matrix Table

The following matrix records the planned verification scope across browser engines, the dedicated distributed parity integration tests, the expected product/browser execution outcomes, and the planned test verification assertion statuses:

```
┌────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────┐
│                                                    PHASE 10-H VERIFICATION MATRIX                                                      │
├────┬────────────────────┬─────────────────────────────┬───────────────────────────┬──────────┬─────────┬────────┬──────────────────────────┬──────┤
│ ID │ Capability         │ Test Scenario               │ Expected Execution Outcome│ Chromium │ Firefox │ WebKit │ Distributed Parity Scope │ Status│
├────┼────────────────────┼─────────────────────────────┼───────────────────────────┼──────────┼─────────┼────────┼──────────────────────────┼──────┤
│ N1 │ Network Mocking    │ Static JSON Mock (200 OK)   │ SUCCESSFUL (200 OK)       │ VERIFY   │ VERIFY  │ VERIFY │ DEDICATED PARITY (N1)    │ PLAN │
│ N2 │ Network Mocking    │ Error Response Mock (500)   │ SUCCESSFUL (500 Error)    │ VERIFY   │ VERIFY  │ VERIFY │ Not Included in Parity   │ PLAN │
│ N3 │ Network Mocking    │ Custom Headers & Method (*) │ SUCCESSFUL                │ VERIFY   │ VERIFY  │ VERIFY │ Not Included in Parity   │ PLAN │
│ N4 │ Network Mocking    │ URL Glob Matching & Queries │ SUCCESSFUL                │ VERIFY   │ VERIFY  │ VERIFY │ Not Included in Parity   │ PLAN │
│ N5 │ Network Mocking    │ URL Regex Matching (regex:) │ SUCCESSFUL                │ VERIFY   │ VERIFY  │ VERIFY │ Not Included in Parity   │ PLAN │
│ N6 │ Network Mocking    │ Variable Interpolation      │ SUCCESSFUL                │ VERIFY   │ VERIFY  │ VERIFY │ Not Included in Parity   │ PLAN │
│ N7 │ Network Mocking    │ Pattern-Specific Unroute    │ SUCCESSFUL                │ VERIFY   │ VERIFY  │ VERIFY │ Not Included in Parity   │ PLAN │
│ N8 │ Network Mocking    │ Clear All Managed Routes    │ SUCCESSFUL                │ VERIFY   │ VERIFY  │ VERIFY │ Not Included in Parity   │ PLAN │
│ N9 │ Network Mocking    │ Metadata Denial (Security)  │ BLOCKED (Security)        │ VERIFY   │ VERIFY  │ VERIFY │ Not Included in Parity   │ PLAN │
├────┼────────────────────┼─────────────────────────────┼───────────────────────────┼──────────┼─────────┼────────┼──────────────────────────┼──────┤
│ P1 │ Permissions        │ Grant Geolocation           │ SUCCESSFUL                │ VERIFY   │ VERIFY  │ VERIFY │ DEDICATED PARITY (P1)    │ PLAN │
│ P2 │ Permissions        │ Unsupported Permission (Wk) │ FAILED on WebKit*         │ VERIFY   │ VERIFY  │ VERIFY │ Not Included in Parity   │ PLAN │
│ P3 │ Permissions        │ Clear Permissions on Context│ SUCCESSFUL                │ VERIFY   │ VERIFY  │ VERIFY │ Not Included in Parity   │ PLAN │
│ P4 │ Permissions        │ Invalid Permission Token    │ REJECTED (400)            │ VERIFY   │ VERIFY  │ VERIFY │ Not Included in Parity   │ PLAN │
├────┼────────────────────┼─────────────────────────────┼───────────────────────────┼──────────┼─────────┼────────┼──────────────────────────┼──────┤
│ C1 │ Console Telemetry  │ Log / Info / Warn Capture   │ SUCCESSFUL                │ VERIFY   │ -       │ -      │ DEDICATED PARITY (C1,2,5)│ PLAN │
│ C2 │ Console Telemetry  │ Error / Exception Capture   │ SUCCESSFUL                │ VERIFY   │ -       │ -      │ DEDICATED PARITY (C1,2,5)│ PLAN │
│ C3 │ Console Telemetry  │ Buffer Bounding (1,000 max) │ SUCCESSFUL                │ (Unit)   │ -       │ -      │ N/A (Unit Test)          │ PLAN │
│ C4 │ Console Telemetry  │ Secret Redaction ([MASKED]) │ SUCCESSFUL                │ (Unit)   │ -       │ -      │ N/A (Unit Test)          │ PLAN │
│ C5 │ Console Telemetry  │ Step Correlation (step=null)│ SUCCESSFUL                │ VERIFY   │ -       │ -      │ DEDICATED PARITY (C1,2,5)│ PLAN │
│ C6 │ Console Telemetry  │ JSON Artifact Persistence   │ SUCCESSFUL                │ (Backend)│ -       │ -      │ N/A (Backend Contract)   │ PLAN │
├────┼────────────────────┼─────────────────────────────┼───────────────────────────┼──────────┼─────────┼────────┼──────────────────────────┼──────┤
│ V1 │ Video Recording    │ Context Video Generation    │ SUCCESSFUL                │ VERIFY   │ VERIFY  │ VERIFY │ Not Included in Parity   │ PLAN │
│ V2 │ Video Recording    │ Clean Finalization & Errors │ SUCCESSFUL                │ VERIFY   │ VERIFY  │ VERIFY │ Not Included in Parity   │ PLAN │
│ V3 │ Video Recording    │ Multi-Page / Popup Naming   │ SUCCESSFUL                │ VERIFY   │ -       │ -      │ Not Included in Parity   │ PLAN │
│ V4 │ Video Recording    │ Artifact Upload & CAS Fence │ SUCCESSFUL                │ VERIFY   │ -       │ -      │ DEDICATED PARITY (V4)    │ PLAN │
│ V5 │ Video Recording    │ In-App Frontend Playback    │ SUCCESSFUL                │ (UI)     │ (UI)    │ (UI)   │ N/A (Frontend Component) │ PLAN │
└────┴────────────────────┴─────────────────────────────┴───────────────────────────┴──────────┴─────────┴────────┴──────────────────────────┴──────┘
```

#### Matrix Semantics & Execution Invariants:
1. **Expected Execution Outcome vs Test Status:**
   - The **"Expected Execution Outcome"** column describes the intended behavior of the browser or platform:
     - `SUCCESSFUL`: Action completes normally (`StepExecutionStatus.PASSED`).
     - `BLOCKED (Security)`: Navigation to cloud metadata (`169.254.169.254`) is blocked by `NetworkSafetyValidator`. The test passes by asserting that navigation was prohibited.
     - `FAILED on WebKit*`: WebKit natively rejects notifications permission; Playwright throws an unsupported exception that `StepExecutor` cleanly maps to canonical `StepExecutionStatus.FAILED` with `StepFailureDetails` (`UNSUPPORTED_BROWSER_CAPABILITY`). The test passes by asserting that this canonical failure was produced.
     - `REJECTED (400)`: Invalid permission tokens are rejected during test case draft validation with HTTP 400. The test passes by asserting the rejection.
   - The **"Status"** column indicates the planning status (`PLAN`) of the test addition. All 77 planned tests are designed to achieve a test assertion verification result of `PASS` when the actual behavior matches the specified expected execution outcome.
2. **Distributed Parity Scope Boundaries:**
   - Exactly **4 dedicated distributed parity integration tests** are planned in Category 4:
     - `DEDICATED PARITY (N1)`: Verifies static route mock registration and fulfillment on distributed Grid Workers vs Local Control Plane.
     - `DEDICATED PARITY (P1)`: Verifies context permission grants on distributed Grid Workers vs Local Control Plane.
     - `DEDICATED PARITY (C1,2,5)`: Verifies console message capture (C1), error capture (C2), and step correlation (C5) on distributed Grid Workers vs Local Control Plane.
     - `DEDICATED PARITY (V4)`: Verifies video artifact streaming upload, HMAC tokens, CAS generation fencing, and grace periods on distributed Grid Workers vs Local Control Plane.
   - Scenarios marked `Not Included in Parity` are verified locally within the tri-engine or single-engine test suites and are **not** independently executed as distributed worker parity tests. Testing N1 parity does not claim or prove distributed parity for N2–N9; testing P1 parity does not claim or prove distributed parity for P2–P4; testing V4 upload parity does not claim or prove distributed parity for V1–V3.
   - Scenarios marked `N/A` are verified in unit, backend contract, or frontend component tests that do not involve remote worker dispatch.

---

## 15. Remaining Architectural Decisions

All 17 correction items, residual issues (A through E), accounting clarifications, and matrix semantics have been fully resolved with empirical repository and API evidence:
1. **`timeoutMs`:** Removed completely from `MOCK_NETWORK_RESPONSE`.
2. **HTTP Method Enum:** Pinned to `GET, POST, PUT, DELETE, PATCH, HEAD, OPTIONS, *` with uppercase normalization.
3. **Route Cleanup Ownership (Issue A):** Managed session registry unroutes matching handlers by exact reference; ordinary cleanup never calls `unrouteAll()`; whole-context destruction documented separately.
4. **Context-Level Routing:** Bound to `BrowserContext` to cover primary pages and popups; Service Worker limitations and automatic HTTP cache disablement documented.
5. **Console Buffer & Step Correlation:** Thread-safe circular buffer capped at 1,000 with error preferential retention; canonical `stepIndex = null` for out-of-step events.
6. **Network Safety Enforcement Boundary (Issue E):** 4-layer defense model; mandatory metadata denial (`169.254.169.254`) unconditionally enforced; local navigation exception cannot override metadata block; redirects and DNS rebinding boundaries documented.
7. **Video Artifact Naming & Mapping (Issue C):** Primary page mapped to `video.webm`; popups mapped chronologically via `BrowserTabManager` to `video-popup-<N>.webm`; canonical renaming occurs post-context-close prior to upload.
8. **Video Finalization Failure Semantics (Issue D):** Rule 1 preserves original test failure with suppressed finalization exception; Rule 2 transitions passing test to `FAILED` (`ARTIFACT_FINALIZATION_FAILURE`) if video finalization/upload fails; zero new execution statuses.
9. **Versioned Permissions:** Pinned to Playwright 1.48.0 and bundled browser builds; canonical statuses strictly `PASSED`, `FAILED`.
10. **Test Count Derivation & Accounting (Issue B):** Explicit derivation of 24 scenarios, 45 tri-engine tests, 4 single-engine tests, 18 unit tests, 4 parity tests, 6 frontend tests (77 total planned tests), reconciled against the active 2,156 baseline.
11. **Database Schema:** Zero DDL migrations required. Existing `execution_artifacts` and `executions` tables fully support Phase 10.
12. **Extension Boundary:** Zero extension modifications. Extension remains strictly a DOM recorder.
13. **Worker Upload Endpoint:** Verified canonical path with HMAC token, CAS fencing, and 5-minute grace period.
14. **Canonical C6 Classification:** C6 is canonically classified under Category 3 (Core Unit & Backend Contract Tests) as a backend persistence test, counted exactly once.
15. **Distributed Telemetry Parity Mapping:** Explicitly mapped to scenarios C1, C2, and C5 as a derived parity test in Category 4, counted exactly once.
16. **Distributed Parity Scope Disambiguation (§14.4):** Replaced vague references with explicit identification of the 4 dedicated parity tests (N1, P1, C1/C2/C5, V4) and explicit `Not Included in Parity` marking for scenarios tested only locally.
17. **Execution Outcome vs Test Verification Status (§14.4):** Separated expected product/browser behavior (`BLOCKED`, `FAILED on WebKit`, `REJECTED`) from test assertion results (`PLAN: PASS`), preventing misinterpretation of expected failures as failing tests.

**Conclusion:** **ZERO UNRESOLVED ARCHITECTURAL DECISIONS REMAIN.**

---

## 16. Final Stage 10-A Readiness Assessment

The architectural audit, contract reconciliation, residual defect closure, and verification-matrix semantic correction passes for Phase 10 are complete:
- **Contract Integrity:** Fully reconciled, internally consistent, and specified without speculative parameters.
- **Preservation Policy:** All existing accepted architecture, invariants, test accounting, and failure-handling rules preserved intact.
- **Contradiction Elimination:** All 17 items in the Contradiction and Correction Register resolved with empirical evidence.
- **Subsystem Decoupling:** Subsystem boundaries strictly preserved; Chrome extension and database schemas protected from unnecessary modification.
- **Test Baseline Accounting:** Preserved to ground truth (2,088 standard / 2,109 active baseline / 2,156 active footprint). Planned test additions (77) clearly distinguished from executed evidence.
- **Engineering Governance:** Zero backward compatibility, zero legacy preservation, and zero patchwork enforced.

### Authoritative Determination:

```
================================================================================
                    STAGE 10-A READY FOR AUTHORIZATION
================================================================================
```
The architecture, contracts, and verification plans for Phase 10 are complete, validated, and ready for Stage 10-A execution upon authorization.
