# Stage 11 — Implementation Roadmap

**Project:** OpenAutomate  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution`  
**Baseline HEAD SHA:** `23d14c8727fa0b3611dfa4efe021241befb4f086`  
**Revision:** Stage 11A.1 Corrected Roadmap

---

## 1. Proposed Phased Implementation Plan

| Phase | Title | Objective |
|---|---|---|
| **Stage 11A / 11A.1** | Discovery, Blueprint & Corrections *(Complete)* | Repository discovery, gap analysis, and corrected implementation blueprint |
| **Stage 11B** | Metadata & Validation Foundation | Complete ADR, Glossary, and 10-Playbook catalogs + mandatory Stage 2/6/7/8/9/10 cross-stage validator + CLI & Vitest tests |
| **Stage 11C** | UI, Routing & Interactive Playbooks | Lazy-loaded `DecisionsAndGlossarySection` & `DeveloperExtensionSection`, URL deep-linking, search, and evidence-tagged `@xyflow/react` impact graph |
| **Stage 11D** | Final Audit, Verification & Closure | Independent read-only audit, full verification suite, screenshot evidence, and closure matrix |

*(Note: Stage 11B/11C/11D are NOT started and require explicit authorization.)*

---

## 2. Phase Details & Acceptance Criteria

### Stage 11B — Metadata & Validation Foundation
- **Files to Create:** `decisionsExtensionsTypes.ts`, `adrCatalog.ts`, `glossaryCatalog.ts`, `extensionPlaybooksCatalog.ts`, `decisionsExtensionsValidation.ts`, `Stage11DecisionsExtensionsMetadata.test.tsx`.
- **Files to Modify:** `frontend/src/data/architecture-guide/index.ts`, `frontend/scripts/validate-architecture-guide.mjs`.
- **Acceptance Criteria:**
  - Mandatory `Stage11CrossStageContext` covering Stage 2, 6, 7 (`sec-*`/`tb-*`/`auth-*`/`role-*`), 8 (`cfg-*`), 9 (`obs-comp-*`/`hc-*`), and 10 (`svc-*`).
  - Independent `codeReconciliationStatus` enum and `rationaleKnown: boolean` (zero fabricated rationale).
  - All identifiable ADRs cataloged with unique IDs and duplicate-number flags for `ADR-30`/`ADR-31`.
  - All `10` playbooks (including `Local Development Environment & First Grid Execution` and forward-only `Flyway Migration` safety) validated for non-empty required fields, sequential steps, and `validateSourceReferenceLineRange`.

### Stage 11C — UI & Navigation
- **Files to Create:** `DecisionsAndGlossarySection.tsx`, `DeveloperExtensionSection.tsx`, `ExtensionPlaybookPlayer.tsx`, `ExtensionImpactGraph.tsx`, `Stage11DecisionsExtensionsUI.test.tsx`, screenshots under `docs/architecture-guide/stage-11/evidence/`.
- **Files to Modify:** `frontend/src/data/architecture-guide/sections.ts`, `frontend/src/pages/admin/ArchitectureGuidePage.tsx`.
- **Acceptance Criteria:** URL deep-linking (`tab=decisions`, `tab=extensions`), graceful invalid param fallback, duplicate-ADR warning badge, `Unknown / Pending Owner Confirmation` rationale badge, evidence-distinguished `@xyflow/react` graph + textual equivalent, keyboard/reduced-motion accessibility, `0` genuine exposures in `audit-production-assets.mjs`.

### Stage 11D — Final Audit & Verification
- **Deliverables:** `STAGE-11D-FINAL-AUDIT-REPORT.md`, `STAGE-11D-VERIFICATION-MATRIX.md`.

---

## 3. Multi-Module Playbook Verification Matrix

Verification types are explicitly classified as **Required**, **Conditional**, **Manual**, or **Runtime-Only (not guaranteed by unit tests)**:

| Playbook | Affected Modules | Verification Coverage & Commands |
|---|---|---|
| **Local Dev & First Grid Execution** | `backend`, `frontend`, `worker`, infra | **Manual / Runtime-Only:** PostgreSQL/Redis startup, `mvn -pl backend spring-boot:run`, `cd frontend && npm run dev`, `mvn -pl worker spring-boot:run` *(proposed / requires runtime verification)* |
| **Add Browser Action (`ActionType`)** | `execution-core`, `backend`, `frontend` | **Required:** `mvn -pl execution-core test`, `cd frontend && npm test && npm run lint`; **Conditional:** `mvn -pl backend test` |
| **Add Locator Strategy (`LocatorStrategy`)** | `execution-core`, `backend`, `extension`, `frontend` | **Required:** `mvn -pl execution-core test`, `cd extension && npm test && npm run lint`, `cd frontend && npm test` |
| **Add `TestNode` AST Subtype** | `execution-core`, `backend`, `frontend` | **Required:** `mvn -pl execution-core test` (Jackson roundtrip + `FlowExecutionEngine`), `mvn -pl backend test`, `cd frontend && npm test` |
| **Add REST Endpoint & Exception** | `backend`, `frontend` | **Required:** `mvn -pl backend test` (`GlobalExceptionHandler` + controller tests), `cd frontend && npm run lint && npm test` |
| **Add Flyway Migration** | `backend`, PostgreSQL | **Required:** `mvn -pl backend test` (schema/JPA compatibility); **Manual:** forward-only & data-loss review (`F10A-03`) |
| **Add Frontend Feature** | `frontend` | **Required:** `cd frontend && npx tsc --noEmit && npx vitest run && npm run build` |
| **Add Micrometer Metric** | `backend`, `worker`, observability | **Required:** `mvn -pl backend test` (metrics tests), `npm run validate:guide` (Stage 9 cross-links); **Conditional:** `promtool` / dashboard JSON check |
| **Add Configuration Property** | `backend` / `worker` / `frontend`, `docker/` | **Required:** module unit tests, `npm run validate:guide` (Stage 8 `cfg-*` links); **Conditional:** `docker compose -f docker/docker-compose.yml config` |
| **Add Compose Service** | `docker/`, `scripts/deployment/` | **Required:** `docker compose -f docker/docker-compose.yml config` *(requires Docker CLI)*, `npm run validate:guide` (Stage 10 `svc-*` links); **Conditional:** `verify_gates.py` |

### Stage 11 Guide Verification Commands (`frontend/`)
```bash
npx tsc --noEmit
npm run validate:guide
npx vitest run --testTimeout=15000
npm run build
node scripts/audit-production-assets.mjs
```

---

## 4. Risks & Mitigations

- **Risk:** Inventing historical rationale for legacy ADRs (`ADR-02`, `ADR-06`, `ADR-10`, `ADR-33`).  
  **Mitigation:** Enforce `rationaleKnown: false` + independent `codeReconciliationStatus`.
- **Risk:** Line-range drift if source files change later.  
  **Mitigation:** Pin `SourceReference`s to `STAGE_0_BASELINE_SHA` and verify via `validate-architecture-guide.mjs`.
