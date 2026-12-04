# Stage 3C.1A Findings & False Positives

**Stage:** 3C.1A — Comprehensive Production Asset Security Verification

---

## 1. Scan Summary Across All 32 Text Assets

| Category | Raw Matches | Genuine Exposures | False Positives | Unresolved |
| --- | ---: | ---: | ---: | ---: |
| Private IPv4 & Loopback | 1 | **0** | 1 | **0** |
| Internal Hostnames & Domains | 44 | **0** | 44 | **0** |
| Credentials & Tokens | 0 | **0** | 0 | **0** |
| PEM Private Keys | 0 | **0** | 0 | **0** |
| Source Map References | 0 | **0** | 0 | **0** |
| `.map` Files | 0 | **0** | 0 | **0** |
| **Total** | **45** | **0** | **45** | **0** |

## 2. False-Positive Classifications

- **Private IPv4 & Loopback (`1` raw match):** Standard loopback / bundled third-party Playwright Trace Viewer reference under `dist/trace-viewer/`, not an embedded OpenAutomate infrastructure endpoint.
- **Internal Hostnames & Domains (`44` raw matches):**
  - Minified JavaScript property accesses (`s.internal`, `i.internal`, `a.internal`) in `assets/index-*.js` and `assets/reactflow-*.js`.
  - Bundled Playwright Trace Viewer third-party strings under `dist/trace-viewer/`.
- **Architecture Guide Chunks (`ArchitectureGuidePage-Dh3W78yt.js`, `FeatureCatalogSection-C2oFeOLP.js`, `ArchitectureFlowCanvas-Cm635bbN.js`):** **`0`** raw or genuine matches across all 5 security categories.
