# Stage 11 — Architecture & UX Blueprint
## Engineering Decisions (ADRs), Domain Glossary & Developer Extension Guide

**Project:** OpenAutomate  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution`  
**Baseline HEAD SHA:** `23d14c8727fa0b3611dfa4efe021241befb4f086`  
**Revision:** Stage 11A.1 Corrected Blueprint

---

## 1. Recommended Stage 11 Objective

Implement **two complementary, source-reconciled Guide sections** that eliminate onboarding ambiguity and guide safe code contributions:
1. **Section 12 — Architecture Decisions (ADRs) & Glossary** (`/admin/architecture?tab=decisions&sub=<subSection>&item=<itemId>`)
2. **Section 13 — Developer Extension Guide** (`/admin/architecture?tab=extensions&sub=<subSection>&item=<itemId>`)

---

## 2. User Experience & Navigation Structure

- **Learning Levels:**
  - **Understand:** Domain Glossary & High-Level Decision Summaries (why Control Plane & Workers are separated, Local vs. Grid).
  - **Explore:** Decision Reconciliation Matrix (Documented ADR vs. Actual Code) & Extension Impact Graph.
  - **Engineer:** Practical step-by-step Extension Playbooks & Local Development Setup (`local-setup`).
- **URL Deep Linking:**
  - `/admin/architecture?tab=decisions&sub=adrs|reconciliation|glossary&item=<catalog-or-term-id>`
  - `/admin/architecture?tab=extensions&sub=playbooks|local-setup|checklists&item=<playbook-id>`
  - Invalid `sub` or `item` parameters fail gracefully to section defaults; browser back/forward navigation preserved via `useSearchParams`.
  - All deep links target **unique catalog IDs** (never ambiguous ADR numbers).
- **Search Integration:** Quick-jump search inside both sections covering unique ADR catalog IDs, ADR numbers/titles, reconciliation/rationale status, glossary terms, playbook titles, target modules, and `SourceReference` symbols.

---

## 3. Metadata Architecture

### A. ADR Model (`AdrRecord`) — Independent Reconciliation & Rationale Dimensions
To prevent conflating current code verification with historical design rationale:
- `id`: Unique, stable catalog ID (e.g., illustrative placeholder `adr-030-dev-admin-role` vs. `adr-030-incident-lifecycle` for duplicate-numbered entries).
- `adrNumber`: Original documented ADR number (e.g., `'ADR-02'`, `'ADR-30'`), preserved verbatim — never silently renumbered or merged without source evidence.
- `duplicateNumberWarning?: string`: Explicit documentation-quality flag surfaced in the UI when two records share the same `adrNumber` (e.g., `ADR-30`, `ADR-31` in `docs/evolve/application-wide-infrastructure-architecture-decisions.md`).
- `sourceDocument` & `sourceFiles`: Exact source file path and line range.
- `documentedStatus`: Historical status text from source doc (e.g., `'Adopted'`).
- `codeReconciliationStatus`: Explicit enum:
  - `'verified-implemented'`
  - `'superseded-in-code'`
  - `'partially-implemented'`
  - `'not-implemented'`
  - `'not-verified'`
- `rationaleKnown: boolean`: Independent boolean (`Known` vs. `Unknown / Pending Owner Confirmation` in UI). An ADR may be `superseded-in-code` or `verified-implemented` while `rationaleKnown` is `false`. Historical rationale must **never** be inferred from current code.
- `context`, `decision`, `consequences`, `reconciliationNotes`, `relatedStageIds`, `sourceFiles`.

### B. ADR Inventory Coverage
- Catalog **every identifiable ADR record** from `docs/evolve/application-wide-infrastructure-architecture-decisions.md` (`38+` records, including duplicate `ADR-30`/`ADR-31` and drift candidates `ADR-02`, `ADR-06`, `ADR-10`, `ADR-33`) plus baseline decisions from `docs/architecture-guide/stage-0/STAGE-0-OPEN-QUESTIONS-AND-DECISIONS.md`.
- Clearly distinguish fully reconciled records from records pending owner confirmation, without inventing missing content.

### C. Extension Playbook Model (`ExtensionPlaybook`) — 10 Playbooks
Must cover all **10** playbooks:
1. `ext-local-dev-grid` — **Local Development Environment & First Grid Execution** (featured in `local-setup` and `playbooks`): prerequisites (Java 21, Maven 3.9+, Node, PostgreSQL, Redis 6379/6380, RabbitMQ optional/required distinction), module orientation, starting `backend` / `frontend` / standalone `worker`, outbound HTTP polling model (`OPENAUTOMATE_WORKER_CONTROL_PLANE_URL`, `OPENAUTOMATE_WORKER_BOOTSTRAP_TOKEN` placeholder), first Grid execution, logs/observability, and safe shutdown.
2. `ext-browser-action` (`ActionType`)
3. `ext-locator-strategy` (`LocatorStrategy`)
4. `ext-test-node` (`TestNode` AST subtype)
5. `ext-rest-endpoint` (REST Endpoint & `GlobalExceptionHandler` exception)
6. `ext-flyway-migration` (Flyway Migration — forward-only `V2__*.sql`, never edit applied `V1`, `F10A-03` rollback limitation, data-loss review for destructive ops, DB compatibility tests, `rationaleKnown: false` for single-file `V1`)
7. `ext-frontend-feature` (Frontend Feature & Route Guard)
8. `ext-micrometer-metric` (Micrometer Metric & Grafana/Prometheus wiring)
9. `ext-config-property` (Configuration Property & Stage 8 registration)
10. `ext-compose-service` (Compose Service & Stage 10 registration)

Each playbook must include: `purpose`, `whenToUse`, `prerequisites`, `affectedModules`, `startingFilesAndSymbols`, `steps` (ordered `1..N`), `contractsAndCompatibility`, `testsToAddOrUpdate`, `verificationCommands` (labeled `required` / `conditional` / `manual` / `proposed-requires-verification`), `securityImplications`, `crossStageLinks`, `commonMistakesAndDoNotModify`, and `sourceFiles`.

### D. Cross-Stage Validation Contract (`Stage11CrossStageContext`)
Cross-stage validation in `decisionsExtensionsValidation.ts` is **mandatory** at compile time and runtime (no silent skipping):

| Stage | Required Context Field | Catalog / IDs Validated |
|---|---|---|
| Stage 2 | `validStage2Ids` | `ARCHITECTURE_COMPONENTS` (`dep-*` & logical component IDs) |
| Stage 6 | `validStage6Ids` | `DATABASE_TABLES` & `UNIFIED_STORAGE_SYSTEMS` |
| Stage 7 | `validStage7Ids` | Stable IDs from `SECURITY_COMPONENTS` (`sec-*`), `TRUST_BOUNDARIES` (`tb-*`), `AUTH_MECHANISMS` (`auth-*`), `AUTHORIZATION_ROLES` (`role-*`) (no invented IDs) |
| Stage 8 | `validConfigIds` | `CONFIGURATION_ENTRIES` (`cfg-*`) |
| Stage 9 | `validObservabilityIds` | `OBSERVABILITY_COMPONENTS` (`obs-comp-*`), `HEALTH_CHECKS` (`hc-*`) |
| Stage 10 | `validDeploymentIds` | `DEPLOYMENT_SERVICES` (`svc-*`) |

If any referenced ID cannot be resolved at runtime, validation fails deterministically and UI components render an explicit `"Unavailable reference"` fallback.

### E. Impact Graph Evidence Rules
- Reuse existing lazy-loaded `@xyflow/react` dependency (no new graph library).
- Every edge must declare `evidenceKind`: `'verified-source' | 'documented-architecture' | 'inferred-conceptual'` with distinct visual styling/legend, stable node IDs/source refs, no invented edges, and a keyboard-accessible textual equivalent.

---

## 4. Accessibility & Security Requirements

- **Accessibility:** Semantic headings/landmarks, `aria-current="page"`, `aria-pressed`, non-color-only status badges (`Superseded in Code`, `Rationale Unknown`, `Duplicate ADR #`, `Verified`), `useReducedMotion()`, and keyboard-navigable textual graph equivalents.
- **Security:** Zero credentials, tokens, passwords, or internal hostnames; verified by `audit-production-assets.mjs`.
