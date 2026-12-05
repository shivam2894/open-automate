# Stage 15A — Metadata & Validation Design

**Proposed Location:** `frontend/src/data/architecture-guide/performance/` (not created in Stage 15A)

---

## 1. Proposed Modules

- `performanceTypes.ts` — Strict TypeScript interfaces (`zero any`) for:
  - `LoadTestScriptEntry` (`executionStatus: 'script-exists-not-executed' | 'executed-with-results'`, `safetyWarnings`, `thresholds`, `requiredEnvVars`)
  - `PerformanceComponentEntry` (Control Plane, Worker, Infra bottlenecks, concurrency controls, config keys)
  - `PerformanceMetricEntry` (explicit boolean flags: `instrumented`, `exported`, `scraped`, `dashboarded`, `alerted`)
  - `ScalabilityDimensionEntry` (`verifiedCapability`, `theoreticalCapability`, `unknownCapacities`, `bottlenecks`)
  - `PerformanceFailureScenarioEntry` (symptoms, metrics, logs, alert name, recovery steps, `verificationStatus`)
  - `PerformancePlaybookEntry` (safe placeholder commands, preconditions, caveats)
  - `PerformanceValidationResult`
- `performanceOverviewCatalog.ts`, `loadTestCatalog.ts`, `performanceMetricsCatalog.ts`, `scalabilityCatalog.ts`, `performanceTroubleshootingCatalog.ts`, `performancePlaybooksCatalog.ts`
- `performanceValidation.ts` — `validateStage15Metadata` reusing `validateSourceReferenceLineRange` from `../sourceRefValidation`
- `index.ts` — Barrel export wired into `frontend/src/data/architecture-guide/index.ts` and `frontend/scripts/validate-architecture-guide.mjs`.

---

## 2. Anti-Fabrication Validation Rules

`validateStage15Metadata` must reject:
1. Duplicate entity IDs or empty `sourceRefs` / invalid `commitSha` / out-of-bounds `lineRange` / unsafe `..` paths.
2. Any `LoadTestScriptEntry` claiming `'executed-with-results'` without retained result artifact path.
3. Any `PerformanceMetricEntry` marked `dashboarded: true` without a `dashboardRefs` link or `alerted: true` without an `alertNames` entry.
4. Any `ScalabilityDimensionEntry` that omits `unknownCapacities` when benchmarks are absent.
5. Any playbook command containing hardcoded real passwords or unredacted tokens.
6. Unknown cross-stage IDs when `Stage15CrossStageContext` sets are supplied.
