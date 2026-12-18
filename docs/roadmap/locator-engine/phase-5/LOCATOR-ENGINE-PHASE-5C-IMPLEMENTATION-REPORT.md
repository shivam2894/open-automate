# OpenAutomate — Locator Engine Phase 5C Implementation Report
## Self-Healing Engine: Healenium Tree Comparison Integration & Runtime DOM Rediscovery

**Date:** 2026-12-19  
**Branch:** `locator_enhancement`  
**Baseline HEAD:** `15ea2966b9bc12e5ca0c661f121fc380157432d7`  
**Status:** IMPLEMENTED & VERIFIED  

---

## 1. Executive Summary

Phase 5C implements OpenAutomate's shared `SelfHealingEngine` inside `execution-core` by directly integrating `com.epam.healenium:tree-comparing:0.4.14` (`PathFinder`, `LCSPathDistance`, `HeuristicNodeDistance`, `Node`, `NodeBuilder`, `Path`, `Scored`) with Playwright Java `1.49.0` DOM candidate extraction, multi-signal confidence scoring, strict safety gates, action-risk classification, Phase 5B-compatible proposal publishing, and immediate pre-action revalidation.

Normal resolution (`NORMAL_RESOLUTION`) and saved secondary fallback (`SAVED_LOCATOR_FALLBACK`) remain the primary path and incur zero healing extraction, Healenium scoring, or proposal-publishing overhead.

---

## 2. Maven Integration & Upstream Reuse

- **Module:** `execution-core/pom.xml`
- **Dependency:** `com.epam.healenium:tree-comparing:0.4.14` (excluding `org.slf4j:slf4j-simple` to preserve Spring Boot's SLF4J binding).
- **Direct Upstream Classes Used:** `PathFinder`, `LCSPathDistance`, `HeuristicNodeDistance`, `Node`, `NodeBuilder`, `Path`, `Scored` in `HealeniumTreeAdapter`.
- **NodeBuilder Ordering:** `NodeBuilder.setAttributes(...)` is invoked before `setId(...)` and `setClasses(...)` (verified via `tree-comparing-0.4.14.jar` bytecode inspection) so `id` and `classes` are preserved.
- **No `JsoupHTMLParser`:** Live browser open `ShadowRoot`s cannot be parsed from `page.content()`, so `PlaywrightCandidateExtractor` evaluates directly inside Playwright `Page` / `Frame` contexts.

---

## 3. Architecture & Implemented Components

| Component | Path | Responsibility |
|---|---|---|
| `ResolutionOutcome` | `execution-core/src/main/java/com/openautomate/model/execution/ResolutionOutcome.java` | Distinguishes `NORMAL_RESOLUTION`, `SAVED_LOCATOR_FALLBACK`, and `HEALED_RESOLUTION`. |
| `ResolvedLocator` | `execution-core/src/main/java/com/openautomate/service/execution/ResolvedLocator.java` | Carries `ResolutionOutcome` across `PlaywrightLocatorResolver` and `StepExecutor`. |
| `PlaywrightCandidateExtractor` | `execution-core/src/main/java/com/openautomate/service/execution/healing/PlaywrightCandidateExtractor.java` | Bounded (`<= 100` candidates, `<= 1500` visited nodes/frame) extraction across accessible same-origin frames and open/nested `ShadowRoot`s with `FingerprintPrivacyFilter` redaction. |
| `HealeniumTreeAdapter` | `execution-core/src/main/java/com/openautomate/service/execution/healing/HealeniumTreeAdapter.java` | Maps Phase 5A `ElementFingerprint`s to Healenium `Path`/`Node` trees and runs `PathFinder(new LCSPathDistance(), new HeuristicNodeDistance())` (`scoreCap = -1.0`). |
| `HealingSafetyGateEvaluator` | `execution-core/src/main/java/com/openautomate/service/execution/healing/HealingSafetyGateEvaluator.java` | Computes weighted confidence (`Identity 0.30`, `Semantic 0.35`, `Element Type 0.15`, `Structure 0.20`), enforces `0.12` runner-up ambiguity margin, and checks all hard safety gates. |
| `ActionRiskClassifier` | `execution-core/src/main/java/com/openautomate/service/execution/healing/ActionRiskClassifier.java` | Classifies actions into `LOW` (`>= 0.75`), `MEDIUM` (`>= 0.80`), and `HIGH` (never auto-executes; unknown/null actions default to `HIGH`). |
| `HealingProposalPublisher` | `execution-core/src/main/java/com/openautomate/service/execution/healing/HealingProposalPublisher.java` | Decoupled publisher interface matching Phase 5B `CreateHealingProposalRequest` fields. |
| `SelfHealingEngine` | `execution-core/src/main/java/com/openautomate/service/execution/healing/SelfHealingEngine.java` | Orchestrates fingerprint validation, staleness check (90d default), extraction, Healenium scoring, safety gates, proposal publishing, risk enforcement, and immediate pre-action revalidation. |
| `PlaywrightLocatorResolver` & `StepExecutor` | `execution-core/src/main/java/com/openautomate/service/execution/` | Tags `NORMAL_RESOLUTION` vs `SAVED_LOCATOR_FALLBACK` and invokes `SelfHealingEngine` only on `LocatorResolutionException` when configured with a reference fingerprint. |

---

## 4. Safety Gates, Action Risk & TOCTOU Protection

1. **Frame & Shadow Context Compatibility:** Candidates in a mismatched iframe depth or ShadowRoot host chain are rejected (`FRAME_CONTEXT_MISMATCH`, `SHADOW_CONTEXT_MISMATCH`). Closed ShadowRoots remain inaccessible and fail safely.
2. **Explicit Identity Conflict:** Candidates with a conflicting `data-testid` or conflicting stable `id` are rejected (`CONFLICTING_EXPLICIT_IDENTITY`).
3. **Element Type & Action Compatibility:** Incompatible tags/input types, invisible candidates, disabled candidates (for non-wait/verify actions), and non-editable targets (for text-entry actions) are rejected.
4. **Uniqueness:** Candidates must resolve uniquely (`count == 1`) inside their target frame/shadow context.
5. **Ambiguity Margin:** Top-1 must lead runner-up by at least `0.12` (`AMBIGUITY_MARGIN`), checked before threshold rejection.
6. **Action Risk Policy:** `HIGH`-risk actions (including destructive semantic targets like `delete`, `pay`, `checkout`, `revoke`) still create healing proposals for human approval using the `0.80` quality gate, but are blocked from auto-execution (`HIGH_RISK_ACTION_REQUIRES_APPROVAL`).
7. **Immediate Pre-Action Revalidation:** Immediately before returning `HEALED_RESOLUTION`, `SelfHealingEngine` re-verifies `count == 1`, `isVisible()`, `el.isConnected`, `tagName`, and `data-testid` to prevent TOCTOU races (`PRE_ACTION_REVALIDATION_FAILED`).

---

## 5. Closure Corrections & Policy Clarifications

1. **Actual Proposal Persistence Adapter (`BackendHealingProposalPublisher`):**
   - Implemented `backend/src/main/java/com/openautomate/service/healing/BackendHealingProposalPublisher.java` and `BackendHealingProposalPublisherFactory.java` bridging `HealingProposalPublisher` to Phase 5B `HealingProposalService.createProposal(projectId, request)`.
   - Preserves `ProjectPermission.OBJECT_WRITE` authorization, `idempotencyKey` deduplication, `objectRevision`, and non-mutation of Git-backed `TestObject`s until explicit user approval.
   - `SelfHealingEngine.publishSafely` catches persistence/authorization errors without bypassing safety gates, and `HIGH`-risk actions remain blocked from auto-execution even when publishing fails.
   - Verified by `BackendHealingProposalPublisherIntegrationTest` (2/2 passed).
2. **Action-Boundary Revalidation (`StepExecutor` -> `ResolvedLocator`):**
   - `StepExecutor` tracks the active `TestStep` (`ActionType`, `stepId`) into `HealingContext` and invokes `resolved.revalidateAtActionBoundary()` immediately before Playwright action dispatch whenever `ResolutionOutcome == HEALED_RESOLUTION`.
   - Revalidation verifies uniqueness (`count == 1`), visibility (`isVisible()`), attachment (`el.isConnected`), `tagName`, stable `data-testid`/`id`, ShadowRoot/frame context, and action compatibility (`enabled` / `editable`).
   - Verified in real Chromium by `stepExecutorActionBoundaryRevalidationBlocksMutatedCandidate` (post-resolution mutation blocks `CLICK` dispatch) and `stepExecutorNormalAndHealedEndToEnd`.
3. **Action-Risk Policy (`ActionRiskClassifier`):**
   - **LOW** (`>= 0.75`, auto-execute allowed): read-only waits, hovers, scrolls, and assertions (`VERIFY_*`, `WAIT_*`, `HOVER`, `SCROLL_PAGE`).
   - **MEDIUM** (`>= 0.80`, auto-execute allowed): standard UI interactions (`CLICK`, `SET_TEXT`, `SELECT_OPTION`, `CHECK`, etc.) **only** when confidence `>= 0.80`, runner-up margin `>= 0.12`, all hard safety gates pass, pre-action revalidation passes, and the target does not match destructive semantic keywords.
   - **HIGH** (never auto-executes, regardless of confidence): destructive semantic targets (`delete`, `remove`, `pay`, `checkout`, `revoke`, `approve`, `grant`, `admin`, etc.) and high-impact actions (`UPLOAD_FILE`, `CLOSE_TAB`, etc.). Proposals are still created using the `0.80` candidate quality gate for human review, while runtime execution is blocked (`HIGH_RISK_ACTION_REQUIRES_APPROVAL`).
   - **Unknown / `null`:** Conservatively classified as `HIGH` (never auto-executes).
4. **Performance Evidence Clarification:**
   - **Saved fallback (~1005 ms):** Caused by `PlaywrightLocatorResolver.resolveInDocumentRoot` enforcing `perLocatorTimeoutMs = Math.max(1000, ...)` on the failing primary locator before falling back to the secondary locator (~5 ms).
   - **Normal resolution (~4–7 ms):** Executes `PlaywrightLocatorResolver.resolve` directly with **zero healing-specific work** (`SelfHealingEngine` is invoked only inside `catch (LocatorResolutionException)` in `StepExecutor.resolveObjectById`).

---

## 6. Verification Results

### Phase 5C Unit, Browser, Regression & Backend Integration Suites
- `HealeniumTreeAdapterUnitTest`: **4/4 passed** (direct `PathFinder`/`LCSPathDistance`/`HeuristicNodeDistance` ranking, deterministic ordering, null/empty handling, and `LOW`/`MEDIUM`/`HIGH`/`null` action-risk classifications).
- `SelfHealingEngineBrowserTest`: **25/25 passed** (20 real Chromium scenarios, `HIGH`-risk & `unknown/null` blocking, `StepExecutor` action-boundary revalidation blocking, `StepExecutor` end-to-end healing, and real Chromium benchmark).
- Full `execution-core` regression suite (`mvn -pl execution-core test`): **579/579 passed** (0 failures, 0 errors, 0 skipped).
- `BackendHealingProposalPublisherIntegrationTest` + `HealingPersistenceServiceTest`: **5/5 passed** (proving persisted Phase 5B `LocatorHealingProposalEntity` creation, `OBJECT_WRITE` authorization, idempotency, `objectRevision`, and `TestObject` non-mutation).
- Downstream compile check (`mvn -pl backend,worker,local-agent test-compile`): **BUILD SUCCESS**.

### Real Chromium Performance Benchmark (`PHASE5C_BENCHMARK`, 2 warm-ups, 10 iterations)
- **Normal resolution:** median `3 ms`, p95 `3 ms` (zero healing overhead; comparable to Phase 4 benchmark `medianMs=3.88, p95Ms=21.76` in the same run)
- **Saved fallback:** median `1004 ms`, p95 `1005 ms` (bounded by `1000 ms` primary locator timeout floor, zero healing overhead)
- **Small DOM heal (~30 elements):** median `12 ms`, p95 `16 ms`
- **Medium DOM heal (~250 elements):** median `12 ms`, p95 `13 ms`
- **Large DOM heal (~1200 elements):** median `16 ms`, p95 `18 ms`
- **Open Shadow DOM heal:** median `10 ms`, p95 `10 ms`

---

## 7. Final Disposition & Next Phase Readiness

**Final Disposition:** **PASS** — Phase 5C closure corrections, proposal persistence adapter, action-boundary revalidation, action-risk verification, and regression suites are complete with no remaining blockers. Pending user authorization, Phase 5D/5E can wire remote worker/agent proposal publishing transport and UI proposal review workflows.
