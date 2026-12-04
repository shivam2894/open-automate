# Stage 3A Source-Reference Count Audit

**Stage:** Stage 3A — Evidence Reconciliation & Source Traceability Audit  
**Metadata File:** `frontend/src/data/architecture-guide/featureCatalog.ts`  
**Audit Utility:** `computeFeatureCatalogReferenceMetrics` in `frontend/src/data/architecture-guide/validation.ts`

---

## 1. Root Cause of the 247 vs. 279 Discrepancy

Neither `247` nor `279` represented unique references:

- **`279` (Original Matrix Total):** The initial Stage 3 matrix generator matched `/path:\s*'/g`, which inadvertently included the `32` `FeatureApiEndpoint.path` strings (`/api/v1/...`, `/ws/executions`) alongside the `247` file/test references (`247 + 32 = 279`).
- **`247` (Feature-source associations):** Total file and test reference entries across all `14` features (`215` `SourceReference` entries + `32` `FeatureTestRef` entries).
- **`170` (Unique source/test reference identities):** Total deduplicated references across all `14` features using deterministic identity `(path, symbol || suiteName, referenceType)` (`138` unique implementation/configuration source-reference identities from `SourceReference` + `32` unique test-reference identities from `FeatureTestRef`).

## 2. Deterministic Breakdown

| Metric | Measured Count |
| --- | ---: |
| Catalog features | 14 |
| **Feature-source associations** (total) | **247** |
| — `SourceReference` associations | 215 |
| — `FeatureTestRef` associations | 32 |
| Sum of per-feature unique references (`247 - 56`) | **191** |
| **Unique source/test reference identities** (`191 - 21`) | **170** |
| — Unique implementation/configuration source-reference identities (`SourceReference`) | 138 |
| — Unique test-reference identities (`FeatureTestRef`) | 32 |
| Same-feature duplicate associations (`implementationTrace` + layer breakdown) | 56 |
| Distinct reference identities shared across multiple features | 8 |
| Repeated cross-feature appearances (`sum(appearances - 1)`) | 21 |

## 3. Grouping by Reference Type & Product Area

- **By `referenceType` (247 associations):** `service` (75), `component` (73), `controller` (42), `test` (32), `entity` (10), `migration` (7), `config` (6), `entry-point` (2).
- **By `productArea` — Method B: Feature membership attribution (non-exclusive, overlapping across `feature.productAreas`):** `frontend` (247), `backend` (247), `execution-core` (97), `extension` (44), `worker` (43), `infrastructure` (35).
- **By `productArea` — Method A: Source-path/module attribution (mutually exclusive across 247 associations):** `frontend/` (99), `backend/` (102), `execution-core/` (17), `extension/` (18), `worker/` (7), `docker/` infrastructure (4).

## 4. Per-Feature Reconciled Counts

| Feature ID | Associations | Unique in Feature |
| --- | ---: | ---: |
| `feat-auth-rbac` | 23 | 18 |
| `feat-project-management` | 19 | 16 |
| `feat-test-authoring` | 22 | 20 |
| `feat-object-repository` | 17 | 13 |
| `feat-web-spy` | 16 | 11 |
| `feat-web-recorder` | 13 | 9 |
| `feat-extension-bridge` | 15 | 10 |
| `feat-local-execution` | 15 | 10 |
| `feat-grid-execution` | 27 | 21 |
| `feat-execution-progress-reporting` | 15 | 12 |
| `feat-execution-artifacts` | 16 | 11 |
| `feat-git-collaboration` | 14 | 11 |
| `feat-data-driven-testing` | 15 | 12 |
| `feat-admin-observability-incidents` | 20 | 17 |
| **Total** | **247** | **170 (global unique)** |
