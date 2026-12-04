# Stage 3C Performance Comparison — OpenAutomate Architecture & Engineering Guide

**Stage:** 3C — Engineering Corrections, Hardening & Regression Verification  
**Build Command:** `npm run build` (`tsc && vite build` in `frontend/`)

---

## 1. Before (Stage 3B) vs. After (Stage 3C) Production Build Measurements

| Metric / Chunk | Stage 3B Baseline | Stage 3C Measured | Delta / Notes |
| --- | ---: | ---: | --- |
| Build Duration | `7.96s` | `8.61s` | `+0.65s` |
| Modules Transformed | `2305` | `2309` | `+4` (`ChunkErrorBoundary` + 3 split domain files) |
| `index-*.js` (Main SPA) | `2,365.10 kB` (`523.51 kB` gz) | `2,365.12 kB` (`523.52 kB` gz) | `+0.02 kB` (essentially unchanged; 0 guide bloat) |
| `ArchitectureGuidePage-*.js` | `113.39 kB` (`24.83 kB` gz) | `115.99 kB` (`25.63 kB` gz) | `+2.60 kB` (`ChunkErrorBoundary` + `useSearchParams`) |
| `FeatureCatalogSection-*.js` | `104.59 kB` (`19.15 kB` gz) | `104.70 kB` (`19.23 kB` gz) | `+0.11 kB` (controlled `selectedFeatureId` prop) |
| `ArchitectureFlowCanvas-*.js` | `5.90 kB` (`2.18 kB` gz) | `6.45 kB` (`2.38 kB` gz) | `+0.55 kB` (`prefers-reduced-motion` listener) |
| `reactflow-*.js` | `394.75 kB` (`132.49 kB` gz) | `394.75 kB` (`132.49 kB` gz) | Unchanged; remains completely isolated |
| `index-*.css` | `157.25 kB` (`24.41 kB` gz) | `157.31 kB` (`24.41 kB` gz) | `+0.06 kB` |
| `ArchitectureFlowCanvas-*.css` | `15.10 kB` (`2.74 kB` gz) | `15.10 kB` (`2.74 kB` gz) | Unchanged |

All lazy-loading boundaries (`ArchitectureGuidePage`, `FeatureCatalogSection`, `ArchitectureFlowCanvas`, `reactflow`) remain intact.
