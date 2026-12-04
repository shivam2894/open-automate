# Stage 3A.1 Count Reconciliation — OpenAutomate Architecture & Engineering Guide

**Stage:** 3A.1 — Final Metrics & Terminology Reconciliation  
**Metadata Source:** `frontend/src/data/architecture-guide/featureCatalog.ts`  
**Deterministic Helper:** `computeFeatureCatalogReferenceMetrics` (`frontend/src/data/architecture-guide/validation.ts`)

---

## 1. Complete 247 / 191 / 170 Arithmetic

| Metric | Formula / Meaning | Verified Count |
| --- | --- | ---: |
| Total feature-source associations | `215` `SourceReference` + `32` `FeatureTestRef` | **247** |
| Same-feature duplicate associations | References listed in both `implementationTrace` and layer breakdowns | **56** |
| Sum of per-feature unique references | `247 - 56` | **191** |
| Repeated cross-feature appearances | `sum(appearances - 1)` across the `8` shared identities | **21** |
| **Globally unique source/test reference identities** | `191 - 21` (`138` `SourceReference` + `32` `FeatureTestRef`) | **170** |

## 2. The 8 Shared Reference Identities & 21 Repeated Cross-Feature Appearances

**Why `8` shared identities produce `21` repeated appearances:**
- **`8`** is the count of *distinct* reference identities referenced by more than one feature.
- **`21`** is the sum of *additional* cross-feature appearances beyond each identity's first global occurrence (`appearances - 1`).

| # | Canonical Identity Key (`path::symbol_or_suite::referenceType`) | Features | Appearances | Repeated (`n - 1`) |
| ---: | --- | --- | ---: | ---: |
| 1 | `frontend/src/pages/ProjectWorkspacePage.tsx::ProjectWorkspacePage::component` | `feat-project-management`, `feat-test-authoring`, `feat-object-repository`, `feat-web-spy`, `feat-web-recorder`, `feat-local-execution`, `feat-execution-progress-reporting`, `feat-git-collaboration`, `feat-data-driven-testing` | 9 | 8 |
| 2 | `frontend/src/api/client.ts::api::service` | `feat-project-management`, `feat-test-authoring`, `feat-object-repository`, `feat-local-execution`, `feat-execution-artifacts`, `feat-git-collaboration`, `feat-data-driven-testing` | 7 | 6 |
| 3 | `frontend/src/hooks/useExtensionBridge.ts::useExtensionBridge::component` | `feat-web-spy`, `feat-web-recorder`, `feat-extension-bridge` | 3 | 2 |
| 4 | `backend/src/main/java/com/openautomate/service/TestCaseService.java::TestCaseService::service` | `feat-test-authoring`, `feat-web-recorder` | 2 | 1 |
| 5 | `backend/src/main/java/com/openautomate/service/ObjectRepositoryService.java::ObjectRepositoryService::service` | `feat-object-repository`, `feat-web-spy` | 2 | 1 |
| 6 | `backend/src/main/java/com/openautomate/controller/ExecutionController.java::ExecutionController::controller` | `feat-local-execution`, `feat-execution-progress-reporting` | 2 | 1 |
| 7 | `execution-core/src/main/java/com/openautomate/service/execution/flow/FlowExecutionEngine.java::FlowExecutionEngine::service` | `feat-local-execution`, `feat-grid-execution` | 2 | 1 |
| 8 | `worker/src/main/java/com/openautomate/worker/net/WorkerControlPlaneClient.java::WorkerControlPlaneClient::service` | `feat-grid-execution`, `feat-execution-artifacts` | 2 | 1 |
| **Total** | **8 distinct shared identities** | — | **29** | **21** |
