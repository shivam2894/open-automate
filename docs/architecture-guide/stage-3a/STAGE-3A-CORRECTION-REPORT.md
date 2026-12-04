# Stage 3A Correction Report

**Stage:** Stage 3A — Evidence Reconciliation & Source Traceability Audit

---

## Finding A — Source-Reference Count Discrepancy (247 vs. 279)

- **Root Cause:** The original Stage 3 matrix generator matched `path:` strings including `32` `FeatureApiEndpoint.path` entries (`247 + 32 = 279`). Furthermore, `247` is the total **feature-source associations** (`215` `SourceReference` + `32` `FeatureTestRef`), whereas deduplicating by `(path, symbol || suiteName, referenceType)` yields **`170` unique source references** (`138` `SourceReference` + `32` `FeatureTestRef`).
- **Correction Applied:** Added `computeFeatureCatalogReferenceMetrics` in `frontend/src/data/architecture-guide/validation.ts`; reconciled `STAGE-3-FEATURE-TRACEABILITY-MATRIX.md`, `STAGE-3-REPOSITORY-RESEARCH-REPORT.md`, `STAGE-3-IMPLEMENTATION-REPORT.md`, and `STAGE-3-EXIT-REPORT.md`.

## Finding B — Semantic Source Verification Audit

- **Root Cause:** Three API entries in `frontend/src/data/architecture-guide/featureCatalog.ts` had drifted path/controller strings compared to the Java controllers.
- **Correction Applied:**
  1. `feat-extension-bridge`: `GET /api/v1/downloads/extension` → `GET /api/v1/downloads/openautomate-extension.zip`
  2. `feat-local-execution`: `POST /api/v1/projects/{projectId}/test-cases/{testCaseId}/execute` → `POST /api/v1/projects/{projectId}/test-cases/{testCaseId}/executions`
  3. `feat-execution-progress-reporting`: `WS/STOMP /ws/executions` controller `'ExecutionController'` → `'WebSocketConfig'`

## Finding C — Source-Link Revision Strategy

- **Investigation:** Verified `23d14c8727fa0b3611dfa4efe021241befb4f086` in Git history and confirmed all `170` unique path/symbol references exist at that commit (`0` missing).
- **Correction Applied:** Documented the baseline pinning, optional `lineRange`, URL sanitization, and future update workflow in `STAGE-3A-SOURCE-LINK-REVISION-STRATEGY.md`; added automated unit tests in `frontend/src/test/ArchitectureGuidePage.test.tsx`.
