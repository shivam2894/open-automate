# Stage 3B Performance & Bundle Report

**Stage:** 3B — Read-Only Engineering Audit  
**Build Command:** `npm run build` (`tsc && vite build` in `frontend/`)  
**Result:** `✓ built in 7.96s` (`2305` modules transformed)

---

## 1. Measured Production Bundle Output

| Asset | Raw Size | Gzip Size | Assessment |
| --- | ---: | ---: | --- |
| `dist/assets/index-BknPSvKi.js` | `2,365.10 kB` | `523.51 kB` | Main SPA bundle; Architecture Guide adds **0 kB** to initial load |
| `dist/assets/index-uFhBKIqi.css` | `157.25 kB` | `24.41 kB` | Shared global CSS |
| `dist/assets/ArchitectureGuidePage-CFNEInlg.js` | `113.39 kB` | `24.83 kB` | Route-lazy chunk (`React.lazy` in `App.tsx`) |
| `dist/assets/FeatureCatalogSection-BwHfGRLJ.js` | `104.59 kB` | `19.15 kB` | Tab-lazy chunk (`React.lazy` in `ArchitectureGuidePage.tsx`) |
| `dist/assets/ArchitectureFlowCanvas-DIVLRx-m.js` | `5.90 kB` | `2.18 kB` | Tab-lazy React Flow wrapper |
| `dist/assets/ArchitectureFlowCanvas-OPkBMLwD.css` | `15.10 kB` | `2.74 kB` | React Flow CSS isolated from initial bundle |
| `dist/assets/reactflow-B83T4DeS.js` | `394.75 kB` | `132.49 kB` | Manual chunk (`vite.config.ts`) loaded only on `3-View Explorer` |

## 2. Lazy-Loading & Tree-Shaking Findings

- **Positive:** `@xyflow/react` (`394.75 kB`) is completely isolated from both `index` and `FeatureCatalogSection`, loading only when `3-View Explorer` is opened.
- **Risk (`F-A-05`):** `frontend/src/data/architecture-guide/index.ts` re-exports `featureCatalog.ts`. Rollup currently tree-shakes `FEATURE_CATALOG` out of `ArchitectureGuidePage`, but any future non-lazy import touching `FEATURE_CATALOG` via the barrel would pull `104.59 kB` into `ArchitectureGuidePage`.
- **Optimization Opportunity (`F-A-08`):** `FeatureDetailView.tsx` rebuilds `new Map(ARCHITECTURE_COMPONENTS.map(...))` per render; memoizing via `useMemo` aligns it with `FeatureCatalogSection` and `ArchitectureDetailsPanel`.
