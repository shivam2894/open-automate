# Stage 3C.1C Production Asset Verification

**Stage:** 3C.1C  
**Command:** `node scripts/audit-production-assets.mjs` (against fresh `npm run build` output)  
**Exit Code:** `1` (2 genuine `CRED_GENERIC_PASSWORD` findings in `assets/index-r7ktL15u.js:5362`)

---

## 1. Complete Production Output (`frontend/dist/`)

- **Total Generated Files:** `38` (`6,430,249` bytes)
- **Text-Based Assets Scanned:** `32` (`15` `.js`, `10` `.css`, `6` `.html`, `1` `.svg`)
- **Binary Assets Classified:** `6` (`4` `.png`, `1` `.ico`, `1` `.ttf`)
- **Source Maps (`.map`):** `0`
- **Symbolic Topology (`ArchitectureGuidePage-Dh3W78yt.js`):** `frontend-net`, `execution-net`, `datastore-net`, `management-net`, `control_plane_backend` all `true`.

## 2. Scan Summary

| Category | Raw | Genuine | False Positives | Unresolved |
| --- | ---: | ---: | ---: | ---: |
| Private IPv4 & Loopback | 1 | **0** | 1 | **0** |
| Internal Hostnames & Domains | 44 | **0** | 44 | **0** |
| Generic Password Assignments | 39 | **2** | 37 | **0** |
| All Other Credential / Key / Map Rules | 0 | **0** | 0 | **0** |

- **Architecture Guide Chunks (`ArchitectureGuidePage-Dh3W78yt.js`, `FeatureCatalogSection-C2oFeOLP.js`, `ArchitectureFlowCanvas-Cm635bbN.js`):** `0` genuine exposures, `0` unresolved.
- **Main App Bundle (`assets/index-r7ktL15u.js:5362`):** `2` genuine `CRED_GENERIC_PASSWORD` findings (`<REDACTED>`, from `PortainerConsolePage.tsx:16,22`).
