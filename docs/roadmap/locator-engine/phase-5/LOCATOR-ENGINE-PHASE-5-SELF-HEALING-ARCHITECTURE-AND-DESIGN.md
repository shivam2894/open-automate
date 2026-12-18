# OpenAutomate — Locator Engine Upgrade
# Phase 5: Self-Healing Architecture, Research & Implementation Design

**Branch:** `locator_enhancement`  
**Baseline HEAD:** `15ea2966b9bc12e5ca0c661f121fc380157432d7`  
**Date:** 2026-12-18  
**Phase Type:** Research & Architecture Design Only (Zero application code, schema, or UI changes)  
**Disposition:** **PASS**

---

## 1. Executive Summary

This document specifies the architecture, algorithms, data model, API contracts, security/privacy controls, UI/UX design, and phased implementation roadmap for **Self-Healing Locators** in OpenAutomate.

Core design principles:
1. **Strict Separation of Outcomes:** Distinguish `NORMAL_RESOLUTION` (primary locator succeeds), `SAVED_LOCATOR_FALLBACK` (another already-saved candidate succeeds), and `HEALED_RESOLUTION` (all saved locators fail; controlled DOM rediscovery identifies a high-confidence replacement).
2. **Never Silently Mutate the Object Repository:** Healed locators are used ephemerally (when permitted by action-risk policy) and persisted as **Healing Proposals** in PostgreSQL; the Git-backed `TestObject` Schema 2.0 JSON is updated **only** upon explicit user approval.
3. **Deterministic V1 (No AI/ML Required):** V1 uses deterministic multi-attribute fingerprinting, Playwright-aligned DOM/ARIA rediscovery, weighted similarity scoring, and hard safety gates.
4. **Single Shared Engine:** All healing logic lives in shared `execution-core` so `LOCAL_ENGINE`, `DISTRIBUTED_GRID`, and `PERSONAL_AGENT` behave identically without altering the frozen Local Agent Revision 2.6 architecture.

---

## 2. Existing Locator-Engine Architecture (Verified in Repository)

- **Extension (`extension/src/content/locator-engine.ts`):** Canonical pipeline (`extractMetadata`, `detectElementArchetype`, `discoverElementContext`, `generateLocatorCandidates`) reusing vendored Playwright `v1.49.0` (`domUtils.ts`, `roleUtils.ts`, `stringUtils.ts`), `@medv/finder` `v4.0.2`, and Chrome DevTools `XPath.ts`. Enforces exact-target identity, uniqueness, stability filtering, deterministic scoring, deduplication, and `maxCandidates = 6`.
- **Object Repository Persistence (`backend/.../ObjectRepositoryFilesystemService.java`, `ObjectRepositoryService.java`):** `TestObject` Schema 2.0 records are stored as Git-backed JSON files in the project workspace (`targetScope`, `isIframeContainer`, `frameAncestry`, `locators`).
- **Execution Dispatch (`backend/.../ExecutionService.java`):** Serializes `TestObject` into `ExecutionAssignmentPackage.TestObjectPayloadDto`.
- **Shared Runtime (`execution-core/.../PlaywrightLocatorResolver.java`):** Resolves `TestObject` across `ROOT_DOCUMENT`, `EXPLICIT_FRAME_ANCESTRY`, and `ACTIVE_FRAME_SCOPE` in Playwright Java `1.49.0`, emitting `ResolvedLocator` and `LocatorAttempt` diagnostics.
- **Cross-Target Runners:** `LOCAL_ENGINE`, `DISTRIBUTED_GRID` (`RemoteExecutionRunner`), and `PERSONAL_AGENT` (`LocalExecutionRunner`) all delegate to `execution-core` (`PlaywrightLocatorResolver` + `StepExecutor`).

---

## 3. Research Methodology and Source References

- Inspected internal codebase and Phase 0–4 reports (`docs/roadmap/locator-engine/phase-0` through `phase-4`).
- Researched open-source Healenium (`https://github.com/healenium/healenium`: `healenium-web`, `healenium-backend`) and Katalon Studio (`SelfHealingExecutor`, Smart XPath, Self-Healing Insights).
- Reviewed public documentation for Tricentis Testim, mabl, Autify, Functionize, and Momentic.
- **Separation of Evidence:** Verified OpenAutomate code is cited by exact path; verified upstream concepts are separated from publicly documented proprietary summaries and **Proposed OpenAutomate Architecture**.

---

## 4. Katalon Studio Findings (Verified Behavior vs Public Documentation)

- **Multi-locator fallback (`SelfHealingExecutor`):** Tries the primary locator first; on `NoSuchElementException`, sequentially tries saved alternative XPaths, attributes, CSS selectors, or image locators.
- **Temporary vs Permanent:** Uses the fallback temporarily during the run and compiles suggestions into **Self-Healing Insights** for explicit **Approve / Reject** review before modifying the `TestObject`.
- **Exclusion Controls:** Allows excluding verification/wait keywords so healing does not mask real assertion failures.
- **OpenAutomate Improvement:** OpenAutomate already handles saved-candidate fallback in `PlaywrightLocatorResolver`; Phase 5 separates `SAVED_LOCATOR_FALLBACK` from genuine `HEALED_RESOLUTION` so saved fallbacks are never misreported as self-healing.

---

## 5. Healenium Findings (`healenium/healenium`)

- **Architecture:** `SelfHealingDriver` (Selenium proxy) intercepts `NoSuchElementException`, sends the last-known-good `Node` tree + current page HTML to `healenium-backend` (`HealingController`), which runs `TreeComparing` (weighted **Longest Common Subsequence (LCS)** across tag, id, classes, attributes, and ancestor path) and returns scored candidates (`HealingResultDto`, `ScoreDto`) above `score-cap`.
- **Limitations for OpenAutomate:**
  1. Selenium `WebDriver` proxy is incompatible with Playwright Java `1.49.0` and OpenAutomate's `TestObject` Schema 2.0 / `FrameAncestry` model.
  2. Storing full HTML/DOM snapshots per element creates storage bloat and privacy risks (capturing sensitive text/form values).
  3. Automatic silent replacement without action-risk gating or user approval can mask broken destructive buttons.
- **Reusable Concept:** Weighted multi-attribute + ancestor-path similarity scoring with a strict minimum confidence threshold (`score-cap`), adapted into a compact, privacy-safe fingerprint model without full-page HTML persistence.

---

## 6. Other Relevant Tool Comparisons (Publicly Documented)

| Tool | Core Mechanism | Approval / Persistence | Takeaway for OpenAutomate V1 |
|---|---|---|---|
| **Testim** | Multi-attribute weighted Smart Locators + ML | Auto-improve after repeated high-confidence runs | Multi-attribute weighting is high value; keep V1 deterministic |
| **mabl** | Multi-attribute fingerprints + environment tracking | Human review when ambiguous | Compact fingerprint + reviewable evidence |
| **Autify** | Visual + AI flexible locators | Cloud dashboard review | Visual comparison deferred to post-V1 |
| **Functionize** | 5D element model + strictness levels (Conservative/Default) | 1-click RCA updates | Configurable healing strictness & action-risk policies |
| **Momentic** | Agentic multi-tier healing + knowledge base | Code diff / PR generation | Tiered rediscovery + explicit diff/approval before repo mutation |

---

## 7. Reusable Source-Code Findings

OpenAutomate already has in `extension/` and `execution-core/`:
- `extractMetadata` & `isSensitiveField` (`locator-engine.ts`) — ready-made privacy-safe attribute extraction.
- `discoverElementContext` (`locator-engine.ts`) — ShadowRoot + iframe context discovery.
- `PlaywrightLocatorResolver` & `LocatorAttempt` (`execution-core`) — runtime uniqueness enforcement & structured failure diagnostics.
- `StepExecutor` (`execution-core`) — centralized action dispatch point for all three targets.

---

## 8. Normal Resolution vs Saved Fallback vs Genuine Healing

| Outcome | Trigger Condition | Persisted Proposal? | TestObject Modified? |
|---|---|---|---|
| `NORMAL_RESOLUTION` | Priority-1 enabled locator resolves uniquely (`count === 1`) | No | No |
| `SAVED_LOCATOR_FALLBACK` | Priority-1 fails; a subsequent saved `TestObjectLocator` resolves uniquely | No (logged in step diagnostics) | No |
| `HEALED_RESOLUTION` | All saved locators fail; rediscovery finds a unique candidate passing confidence + safety gates + risk policy | Yes (`PENDING_APPROVAL`) | Only after explicit user `APPROVED` action |

---

## 9. Element Fingerprint Design (*Proposed Design*)

**Storage Principle:** Store a compact, deterministic JSON fingerprint (`<= 4 KB`) in PostgreSQL (`element_fingerprints`) keyed by `(project_id, object_id)` — **never** full-page DOM snapshots and **never** sensitive field values (`isSensitiveField === true` redacts text/placeholder/aria-label).

### Example Proposed Fingerprint JSON
```json
{
  "fingerprintVersion": "1.0",
  "objectId": "obj-checkout-pay",
  "capturedAt": "2026-12-18T17:00:00Z",
  "tagName": "button",
  "inputType": "submit",
  "identity": {
    "testId": "pay-now-btn",
    "testIdAttr": "data-testid",
    "id": "btn-pay",
    "name": "submitPayment"
  },
  "semantic": {
    "role": "button",
    "accessibleName": "Pay Now",
    "labelText": "",
    "placeholder": "",
    "alt": "",
    "title": "Complete payment",
    "textPreview": "Pay Now"
  },
  "structural": {
    "stableClasses": ["btn-primary", "checkout-cta"],
    "containerSelector": "form#checkout-form",
    "ancestorChain": ["main", "form#checkout-form", "div.actions"],
    "siblingTagCount": 2,
    "indexInParent": 1
  },
  "context": {
    "targetScope": "ROOT_DOCUMENT",
    "frameDepth": 0,
    "shadowDepth": 0,
    "shadowHostTags": []
  },
  "visual": null
}
```
*Visual evidence (bounding box / screenshot crop) is excluded from V1 fingerprinting due to viewport fragility, storage cost, and PII exposure; step failure screenshots already capture visual context when needed.*

---

## 10. DOM Rediscovery Architecture (*Proposed Design*)

Triggered **only** when `PlaywrightLocatorResolver` exhausts all saved `TestObjectLocator` candidates and healing is enabled for the project/step:
1. **Context Scoping:** Restrict search to the exact `Page` or `FrameLocator` specified by `targetScope` / `frameAncestry` (and matching `shadowDepth` / `shadowHostTags` if Shadow DOM).
2. **Tiered Candidate Collection (Single Playwright `evaluate` Script in `execution-core`):**
   - **Tier 1 (Identity):** Elements matching `testId`, `id` (non-dynamic), or `name`.
   - **Tier 2 (Semantic):** Elements matching `tagName` + `role` + `accessibleName` / `labelText` / `placeholder` / `alt` / `textPreview`.
   - **Tier 3 (Structural):** Elements inside `containerSelector` with matching `tagName` + `stableClasses` / `ancestorChain`.
3. **Replacement Locator Synthesis:** For each top candidate element, synthesize canonical Playwright-compatible locators (`TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `CSS`, `XPATH`) using deterministic rules aligned with `locator-engine.ts` and verify **uniqueness (`count === 1`)** in the live Playwright `Page`/`FrameLocator`.

---

## 11. Candidate Scoring Algorithm (*Proposed Design*)

Weighted similarity score normalized to `[0.00, 1.00]`:

| Dimension | Max Weight | Matching Signal |
|---|---|---|
| Identity (`testId`, `id`, `name`) | `0.30` | Exact match on non-dynamic `testId` (`0.30`), `id` (`0.22`), `name` (`0.15`) |
| Semantic (`role`, `accessibleName`, `label`, `placeholder`, `alt`) | `0.35` | Exact `role` (`0.12`) + normalized token similarity on `accessibleName`/`label`/`text` (`0.23`) |
| Element Type & Purpose (`tagName`, `inputType`) | `0.15` | Exact tag + compatible input type |
| Structural & Container Context | `0.20` | Same `containerSelector` (`0.10`) + ancestor LCS similarity (`0.10`) |

### Example Proposed Candidate Scoring Calculation
Scenario: Button `id` changed from `#btn-pay` to `#btn-pay-v2`, `data-testid` removed, `role="button"`, `accessibleName="Pay Now"`, `containerSelector="form#checkout-form"` unchanged:
- Identity: `0.00` (no `testId`/`id`/`name` match)
- Semantic: `0.12` (role=`button`) + `0.23` (accessibleName=`Pay Now`) = `0.35`
- Element Type: `0.15` (`tagName=button`, `type=submit`)
- Structural: `0.10` (`form#checkout-form`) + `0.08` (ancestor LCS `0.8`) = `0.18`
- Contradictory penalty: `-0.05` (`id` changed)
- **Total Confidence:** `0.63` -> Below default `0.75` auto-use threshold -> **Requires User Approval** (or `0.83` if `name="submitPayment"` remained intact -> **Eligible for `HEALED_RESOLUTION` on low/medium-risk actions**).

---

## 12. Confidence Thresholds, Hard Safety Gates & Action Risk Policy (*Proposed Design*)

### Hard Safety Gates (Any Failure = Immediate Rejection Regardless of Score)
1. `count !== 1` (zero or ambiguous match).
2. Candidate belongs to a different frame or unrelated ShadowRoot.
3. Element type contradicts original purpose (e.g., `<a>` vs `<input type="checkbox">`, `<button>` vs `<span>`).
4. Critical identity attribute conflicts (e.g., candidate has a *different* non-empty `data-testid`!).
5. Candidate is hidden/detached when action requires visibility.
6. Top-1 vs Top-2 score margin `< 0.12` (ambiguity gate).

### Action-Risk Policy
- **Low Risk (`ASSERT_*`, `WAIT_*`, `HOVER`, `SCROLL`):** Auto-use allowed when `confidence >= 0.75` (still creates `PENDING_APPROVAL` proposal). Note: `ASSERT_TEXT` / `ASSERT_VALUE` on the healed attribute itself may optionally be excluded by project policy.
- **Medium Risk (`CLICK`, `SELECT_*`, `SET_TEXT` on non-destructive fields):** Auto-use allowed when `confidence >= 0.80`.
- **High Risk (Destructive/Financial/Admin keywords or configurable `requireApprovalForHighRisk`):** **Never** auto-executed on a healed element; execution fails safely with a `PENDING_APPROVAL` proposal attached.

---

## 13. Runtime Sequence Diagram (*Proposed Design*)

```mermaid
sequenceDiagram
    participant Runner as StepExecutor (execution-core)
    participant Resolver as PlaywrightLocatorResolver
    participant Healer as SelfHealingEngine (execution-core)
    participant Page as Playwright Page/Frame
    participant API as Backend Healing API

    Runner->>Resolver: resolve(page, testObject)
    Resolver->>Page: Try Priority-1 locator
    alt Primary succeeds uniquely
        Resolver-->>Runner: NORMAL_RESOLUTION
    else Try remaining saved locators
        Resolver->>Page: Try Priority 2..N
        alt Saved fallback succeeds uniquely
            Resolver-->>Runner: SAVED_LOCATOR_FALLBACK
        else All saved locators fail
            Resolver-->>Runner: LocatorResolutionException
            Runner->>Healer: heal(page, testObject, fingerprint, actionRisk)
            Healer->>Page: Tiered DOM rediscovery + candidate synthesis
            Healer->>Healer: Score + Hard Safety Gates + Uniqueness check
            alt Candidate passes gates & risk policy
                Healer->>Page: Re-validate candidate immediately before action
                Healer-->>Runner: HEALED_RESOLUTION (ephemeral)
                Runner->>API: Submit HealingProposal (PENDING_APPROVAL)
            else Rejected / Below threshold / High-risk
                Healer->>API: Submit HealingProposal (if candidate found) or Failed diagnostic
                Healer-->>Runner: Fail step safely with healing diagnostics
            end
        end
    end
```

---

## 14. Approval Lifecycle (*Proposed Design*)

States: `PENDING_APPROVAL` -> `APPROVED` | `REJECTED` | `EXPIRED` | `SUPERSEDED` (skip `PROPOSED` as redundant with `PENDING_APPROVAL`).
- **On `APPROVED`:** Backend validates optimistic-lock `version`, inserts/promotes the replacement `TestObjectLocator` into the Git-backed `TestObject` Schema 2.0 JSON (deduplicating against existing locators and preserving sequential `priority`), commits via `ObjectRepositoryService`, marks older pending proposals for the same `(objectId, brokenValue)` as `SUPERSEDED`, and refreshes the stored fingerprint.
- **On `REJECTED`:** `TestObject` is untouched; rejection is recorded with a cooldown/suppression key `(project_id, object_id, proposed_strategy, proposed_value)` so identical rejected proposals are not re-suggested.
- **Concurrency:** Unique partial index + optimistic `version` column prevents duplicate `PENDING_APPROVAL` rows when two parallel executions heal the same `TestObject`.

---

## 15. Database Model Proposal (*Proposed Design — PostgreSQL*)

1. **`element_fingerprints`:** `id (UUID PK)`, `project_id (UUID)`, `object_id (VARCHAR)`, `fingerprint_version (VARCHAR)`, `fingerprint_json (JSONB)`, `updated_at (TIMESTAMPTZ)`, `UNIQUE(project_id, object_id)`.
2. **`locator_healing_proposals`:** `id (UUID PK)`, `project_id (UUID)`, `execution_id (UUID)`, `test_case_id (UUID)`, `object_id (VARCHAR)`, `original_strategy`, `original_value`, `proposed_strategy`, `proposed_value`, `confidence (NUMERIC(4,3))`, `matched_evidence (JSONB)`, `contradictory_evidence (JSONB)`, `action_type`, `risk_level`, `auto_used (BOOLEAN)`, `status (VARCHAR)`, `rejection_reason`, `reviewed_by (UUID)`, `reviewed_at`, `version (BIGINT)`, `created_at (TIMESTAMPTZ)`, `expires_at (TIMESTAMPTZ)`.
   - Partial unique index on `(project_id, object_id, proposed_strategy, proposed_value) WHERE status = 'PENDING_APPROVAL'`.
   - Retention: `PENDING_APPROVAL` proposals expire after 30 days (`EXPIRED`); audit history retained 90 days.

---

## 16. API Contract Proposal (*Proposed Design*)

- `PUT /api/v1/projects/{projectId}/objects/{objectId}/fingerprint` — Upsert element fingerprint (from Spy/Recorder or approved heal).
- `GET /api/v1/projects/{projectId}/healing/proposals?status=PENDING_APPROVAL&page=0&size=20` — Paginated proposal list.
- `POST /api/v1/projects/{projectId}/healing/proposals/{proposalId}/approve` — Approve & update `TestObject` (with `Idempotency-Key` & `version`).
- `POST /api/v1/projects/{projectId}/healing/proposals/{proposalId}/reject` — Reject with optional reason.

### Example Proposed `HealingProposalResponse` DTO
```json
{
  "proposalId": "8f1c2d3e-4b5a-6789-0123-456789abcdef",
  "objectId": "obj-checkout-pay",
  "executionId": "exec-9912",
  "status": "PENDING_APPROVAL",
  "resolutionOutcome": "HEALED_RESOLUTION",
  "autoUsed": true,
  "confidence": 0.83,
  "originalLocator": { "strategy": "CSS", "value": "#btn-pay" },
  "proposedLocator": { "strategy": "ROLE", "value": "button[name=\"Pay Now\"]" },
  "matchedEvidence": ["role=button", "accessibleName=Pay Now", "name=submitPayment", "container=form#checkout-form"],
  "contradictoryEvidence": ["id changed: btn-pay -> btn-pay-v2"],
  "version": 1
}
```

---

## 17. Cross-Target Architecture

- **Shared Engine:** `SelfHealingEngine` lives in `execution-core` alongside `PlaywrightLocatorResolver` and `StepExecutor`.
- **Fingerprint Delivery:** `ExecutionService.mapObjectsToPayload()` optionally bundles the compact `ElementFingerprintPayloadDto` inside `ExecutionAssignmentPackage.TestObjectPayloadDto`.
- **Proposal Reporting:** `StepExecutionResult` carries `resolutionOutcome` (`NORMAL_RESOLUTION` | `SAVED_LOCATOR_FALLBACK` | `HEALED_RESOLUTION`) and optional `healingProposal` metadata back through existing `LOCAL_ENGINE`, `DISTRIBUTED_GRID` (`RemoteExecutionRunner`), and `PERSONAL_AGENT` (`LocalExecutionRunner`) result channels — **zero changes to Local Agent Revision 2.6 auth, pairing, lease, or fencing**.

---

## 18. UI/UX Design (*Proposed Design*)

- **Execution Step Details & Report:** Distinct badges for `Normal`, `Fallback` (amber), and `Healed (Pending Approval)` (violet/info) with expandable evidence diff (Original vs Proposed locator, confidence %, matched/contradictory attributes).
- **Object Repository (`TestObject` Detail + Healing Queue):** Pending proposals banner on affected `TestObject`s with side-by-side evidence comparison and **Approve & Update Object** / **Reject** actions.
- **UI Skill Requirement for Future Implementation (Verified on Disk):**
  - `emil-design-eng` (`/Users/shivam/.agents/skills/emil-design-eng`) — **Installed**
  - `reactbits` (`/Users/shivam/.gemini/config/skills/reactbits`) — **Installed**
  - `ui-ux-pro-max` (`/Users/shivam/Desktop/open-automate/.agents/skills/ui-ux-pro-max`) — **Installed**
  - `ui-constructor` — **Not installed** in this environment (`improve-ui` / `improve-react` / `design-taste-frontend` are installed instead).

---

## 19. Privacy and Security Design

- **Never Capture:** Password/hidden/file input values, entered user form data, full-page DOM HTML, or URL query strings containing tokens.
- **Reuse `isSensitiveField(el)`:** Redact `textPreview`, `accessibleName`, and `placeholder` on sensitive fields.
- **Cross-Origin Frames:** Respect same-origin policy; opaque/untrusted frames never emit child fingerprints.
- **Access Control:** Project-scoped authorization on all fingerprint and healing proposal endpoints.

---

## 20. Performance Model

- **Normal Path (`NORMAL_RESOLUTION`):** **0 ms** overhead (no DOM rediscovery or DB writes).
- **Healing Path (only after all saved locators fail):** Budgeted `< 300 ms` total (`<= 1` Playwright `evaluate` pass capped at `maxCandidates = 50` DOM elements, `< 50 ms` scoring, `< 100 ms` uniqueness re-validation).

---

## 21. Failure-Mode Analysis (20 Scenarios)

1. **Button renamed, ID/testId stable:** `NORMAL_RESOLUTION` or `SAVED_LOCATOR_FALLBACK`.
2. **ID changed, role+name stable:** `HEALED_RESOLUTION` (above threshold, `PENDING_APPROVAL`).
3. **Moved to another container:** Penalized; allowed only if strong identity (`testId`/`id`) matches uniquely.
4. **Duplicate buttons introduced:** Hard safety gate rejects (`count > 1` or margin `< 0.12`) -> Fails safely.
5. **New modal appears:** Modal intercepts click or hides target -> Visibility gate prevents clicking wrong background/foreground element.
6. **Replaced with different element type (`button` -> `span`):** Hard type-contradiction gate rejects -> Fails safely.
7. **Target moved to different iframe:** Frame context gate rejects -> Fails safely.
8. **Shadow host replaced:** Only allowed if `testId`/semantic identity uniquely matches within expected depth/policy.
9. **Nested ShadowRoot structure changes:** Re-evaluated via Playwright open-shadow piercing; fails safely if ambiguous.
10. **Framework classes change:** Ignored by stability filter; zero impact on healing.
11. **Multiple visually similar buttons:** Rejected by ambiguity margin `< 0.12`.
12. **Text changes, semantic identity remains:** Healed via `testId`/`id`/`name` + container.
13. **Destructive action target changes:** Blocked from auto-use by High-Risk policy -> Fails safely with `PENDING_APPROVAL`.
14. **Page changes during healing:** Immediate pre-action re-validation catches stale/detached target -> Fails safely.
15. **Two executions heal simultaneously:** Partial unique index + optimistic locking deduplicates proposal.
16. **Approved locator breaks again:** New proposal created against updated baseline.
17. **Stale fingerprint reused:** Lowered confidence; `PENDING_APPROVAL` updated on approval.
18. **Worker disconnects during healing:** Step fails/times out per existing Grid lease/recovery; no partial `TestObject` mutation.
19. **Local Agent disconnects during healing:** Handled by existing Personal Agent lease/heartbeat; no partial `TestObject` mutation.
20. **Healing storage unavailable:** Runtime degrades gracefully to standard `LocatorResolutionException` without crashing execution.

---

## 22. V1 Scope Recommendation

- **V1 Mandatory:** Fingerprint capture (Spy/Recorder), PostgreSQL fingerprint & proposal persistence, 3-outcome classification (`NORMAL_RESOLUTION`, `SAVED_LOCATOR_FALLBACK`, `HEALED_RESOLUTION`), deterministic DOM rediscovery in `execution-core`, weighted scoring + hard safety gates + action-risk policy, explicit approval/rejection UI, execution report badges.
- **V1 Optional:** Configurable per-project confidence thresholds and high-risk keyword list.
- **Future Enhancement:** AI/LLM-assisted semantic healing, visual screenshot-crop similarity, PR/diff export.
- **Not Recommended:** Silent automatic mutation of `TestObject` JSON without user approval.

---

## 23. Future Implementation Roadmap

1. **Phase 5A — Fingerprint Model & Capture:** Add `ElementFingerprint` DTO + `locator-engine.ts` capture in Spy/Recorder.
2. **Phase 5B — DB Schema & Backend APIs:** Flyway migration for `element_fingerprints` + `locator_healing_proposals`, plus REST endpoints & optimistic locking.
3. **Phase 5C — Shared `SelfHealingEngine` in `execution-core`:** Tiered Playwright rediscovery, scoring, safety gates, action-risk policy, and `StepExecutionResult` outcome enum.
4. **Phase 5D — Cross-Target Integration:** Bundle fingerprints in `ExecutionAssignmentPackage` and propagate proposals from `LOCAL_ENGINE`, `DISTRIBUTED_GRID`, and `PERSONAL_AGENT`.
5. **Phase 5E — UI & Approval Workflow:** Object Repository healing queue, diff viewer, and execution report badges (using installed `emil-design-eng`, `reactbits`, `ui-ux-pro-max`).
6. **Phase 5F — Real Chromium & E2E Verification:** Mutation suites, concurrency tests, and cross-target regression.

---

## 24. Testing Strategy for Future Implementation

- **Unit:** Fingerprint normalization/redaction, scoring weights, hard gates, ambiguity margin, proposal state transitions.
- **Real Chromium (`execution-core`):** All 20 failure modes, Shadow DOM, iframes, pre-action revalidation.
- **Integration:** Postgres optimistic locking, approval -> Git `TestObject` update, rejection suppression, `LOCAL_ENGINE`/`DISTRIBUTED_GRID`/`PERSONAL_AGENT` parity.
- **Regression:** Verify `NORMAL_RESOLUTION` adds `0 ms` overhead and Phase 0–4 suites remain 100% green.

---

## 25. Acceptance Criteria & 26. Risks / Open Questions

- **Open Questions for User Review before Phase 5A:**
  1. Default auto-use policy for Medium-Risk actions (`CLICK`, `SET_TEXT`): auto-use at `>= 0.80` with `PENDING_APPROVAL` (recommended), or strictly fail-and-propose?
  2. Retention period for `EXPIRED`/`REJECTED` healing proposals (proposed: 30 days / 90 days).

---

## 27. Final Recommendation

Proceed to **Phase 5A (Fingerprint Model & Capture)** after reviewing the two open policy questions above. **Disposition: PASS.**
