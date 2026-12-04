# Stage 3C.1 Static Asset Exposure Report (`F-A-10`)

**Stage:** 3C.1  
**Finding:** `F-A-10` — Concrete Internal Infrastructure Details in Public Static Assets

---

## 1. Root Cause & Remediation

Frontend `DevAdminRoute` gates UI navigation, not static `.js` chunks served by Nginx. Concrete internal hostnames, internal registry domains, and internal Docker bridge IPv4s (`172.2x.0.x`) previously appeared in `architectureComponents.ts` and `architectureRelationships.ts`, which compiled into `ArchitectureGuidePage-*.js`.

**Applied Zero-Backend Remediation (Symbolic Topology):**
- Replaced concrete internal hostnames, internal registry domain, and private bridge IPv4s across `architectureComponents.ts` (`7` occurrences) and `architectureRelationships.ts` (`3` occurrences) with symbolic network/service labels (e.g., `frontend-net (internal bridge)`, `execution-net -> Control Plane :8080`, `datastore-net -> PostgreSQL :5432`, `management-net -> Control Plane :8081/actuator/prometheus`, `internal container registry`, and verified Nginx symbol `control_plane_backend`).
- Preserved all `sourceRefs`, `evidenceRefs`, architecture views, and textual equivalents.

## 2. Reproducible Production Asset Scan (`frontend/dist/assets/`)

- **Files Scanned:** `7` `.js`/`.css` assets (`totalAssetFiles: 8`, `sourceMapFiles: 0`).
- **Patterns Checked:** Private IPv4s (`172.16-31.x.x`, `10.x.x.x`, `192.168.x.x`), internal domain suffixes, `.internal`/`.corp` hostnames, and PEM private key headers.
- **Genuine Findings:** **`0`** (zero private IPv4s, zero internal domains, zero `.map` files, zero private keys; `0` matches in `ArchitectureGuidePage-Dh3W78yt.js` and `FeatureCatalogSection-C2oFeOLP.js`).
- **False Positives Excluded:** Minified JS property accesses (`s.internal` in `index-r7ktL15u.js`, `i.internal`/`a.internal` in `reactflow-B83T4DeS.js`).
