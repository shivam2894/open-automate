# Stage 3A.1 Product-Area Attribution Audit

**Stage:** 3A.1 — Final Metrics & Terminology Reconciliation

---

## 1. Methodology Identified for Previously Reported Counts

The Stage 3A product-area breakdown (`frontend: 247`, `backend: 247`, `execution-core: 97`, `extension: 44`, `worker: 43`, `infrastructure: 35`) used **Method B — Feature membership attribution (non-exclusive)**:

- Every reference association belonging to a feature was counted under **each** `productArea` listed in `feature.productAreas`.
- Because all `14` features include both `'frontend'` and `'backend'` in `productAreas`, both totals equal `247`, and the sum across all 6 areas (`713`) is **non-exclusive** and intentionally exceeds `247`.

## 2. Side-by-Side Comparison (Method B vs. Method A)

| Product Area | Method B: Feature Membership (Non-Exclusive) | Method A: Source-Path/Module Attribution (Mutually Exclusive) |
| --- | ---: | ---: |
| `frontend` | 247 | 99 (`frontend/...`) |
| `backend` | 247 | 102 (`backend/...`) |
| `execution-core` | 97 | 17 (`execution-core/...`) |
| `extension` | 44 | 18 (`extension/...`) |
| `worker` | 43 | 7 (`worker/...`) |
| `infrastructure` | 35 | 4 (`docker/...`) |
| **Sum** | **713 (overlapping)** | **247 (exact partition)** |

Both counts were independently reproduced from `frontend/src/data/architecture-guide/featureCatalog.ts`.
