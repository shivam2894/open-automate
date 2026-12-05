# Stage 14A — UX and Implementation Blueprint: Section 16

**Stage:** Stage 14A — Discovery, Audit & Implementation Blueprint  
**Proposed Section:** Section 16 — Testing & Quality Engineering Explorer  
**Proposed Route:** `/admin/architecture?tab=testing&sub=<view>&item=<id>` (protected by `DevAdminRoute` / `ROLE_DEV_ADMIN`)

---

## 1. Avoiding Duplication with Existing Guide Sections

- **Stage 7 (`security`)** already catalogs the 6 core security test suites (`SECURITY_TESTS`). Section 16 cross-links to Stage 7 rather than re-explaining threat models.
- **Stage 10 (`deployment`)** already covers Docker Compose topology and release deployment (`flow-build-ci`, `verify_gates.py`). Section 16 focuses on **testing & quality-gate enforcement** across all 11 `Jenkinsfile` stages, unwired checks, and module test suites.
- **Stage 11 (`extensions`)** covers developer extension playbooks. Section 16 adds **testing playbooks** (how to run, isolate, and debug each module's tests).

---

## 2. Proposed Information Architecture (7 Views)

| `sub` Key | View Title | Core Content & Interactions |
|---|---|---|
| `overview` | **Testing Overview** | Inventory cards across all 6 test surfaces (`backend` 231, `execution-core` 49, `worker` 16, `frontend` 79, `extension` 11, `scripts/load-tests`), test pyramid summary, and quick links to views |
| `architecture` | **Test Architecture** | Lazy-loaded `@xyflow/react` diagram (+ `Textual Equivalent`) illustrating test layers, mock boundaries (`@WebMvcTest`, `HttpServer`, `jsdom`, `ClusterTestHarness`), and infra dependencies |
| `suites` | **Test Suites Explorer** | Searchable/filterable catalog of representative & critical test suites across modules (filter by module, framework, infra dependency, evidence status; inspect production classes, scenarios, and run commands) |
| `environments` | **Test Environment & Fixtures** | Provisioning guide for PostgreSQL (`_test` guard, `V1BaselineSchemaValidationTest`), dual Redis (`6379`/`6380`), RabbitMQ (`5672`), `@TempDir`, Playwright binaries, and `ClusterTestHarness` |
| `ci-gates` | **CI/CD Quality Gates** | 11-stage `Jenkinsfile` pipeline explorer distinguishing: (1) Configured blocking CI gates, (2) Manual dev scripts, (3) Unwired repo checks (`validate:guide`, `audit-production-assets`, `extension`), and (4) Broken/missing gates (`checkstyle`/`spotbugs`, coverage, live E2E) |
| `traceability` | **Feature-to-Test Traceability** | End-to-end `Feature -> Production Class -> Test Class -> CI Gate` table with honest `verified` / `partially-verified` / `not-found-in-current-repository` statuses |
| `playbooks` | **Testing Playbooks** | Verified command recipes for running backend unit/IT, execution-core, worker, frontend (`--testTimeout=15000`), extension, and guide/asset audits, plus copy buttons and failure troubleshooting links |

---

## 3. Learning Levels, Accessibility & Performance

- **Learning Levels (`Understand` / `Explore` / `Engineer`):**
  - *Understand:* Test pyramid, module boundaries, and what requires Docker/local infra vs pure unit tests.
  - *Explore:* Interactive Test Architecture graph, 11-stage CI pipeline, and Test Suites filtering.
  - *Engineer:* Exact Maven/Vitest commands, `application-test.properties` flags, source line ranges, and `CrossStageLinksBar` jumps to Stages 5, 6, 7, 8, 10, 11, 12, and 13.
- **Accessibility & Motion:** Keyboard-navigable tabs/lists, `focus-visible:ring-2`, `aria-live` fallback notices, icon+text badges, `Textual Equivalent` for graphs, and `useReducedMotion()`.
- **Metadata Architecture (`frontend/src/data/architecture-guide/testing/`):**
  `testingTypes.ts`, `testingOverviewCatalog.ts`, `testSuitesCatalog.ts`, `testInfrastructureCatalog.ts`, `ciQualityGatesCatalog.ts`, `testTraceabilityCatalog.ts`, `testingPlaybooksCatalog.ts`, `testingValidation.ts`, `index.ts` — integrated into `sections.ts` (`sortOrder: 15`), `ArchitectureGuidePage.tsx` (`tab=testing`), and `validate-architecture-guide.mjs`.
