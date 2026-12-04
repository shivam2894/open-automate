# Stage 3C.1C Verification Report

**Stage:** 3C.1C

---

## 1. Commands Executed & Observed Results

| Command | Result | Details |
| --- | --- | --- |
| `npx tsc --noEmit` | **PASS** | `0` errors |
| `npm run validate:guide` | **PASS** | `30` components, `34` relationships, `3` views, `14` features, `247` associations, `170` unique refs, `179` baseline paths verified |
| `npm run build` | **PASS** | `8.83s` (`2310` modules, `38` files / `6,430,249` bytes) |
| `npx vitest run src/test/auditProductionAssets.test.ts` | **PASS** | `3/3` tests in `1.43s` |
| `node scripts/audit-production-assets.mjs` | **EXIT 1** | `2` genuine `CRED_GENERIC_PASSWORD` findings in `assets/index-r7ktL15u.js:5362` (`PortainerConsolePage.tsx:16,22`); `0` exposures in Architecture Guide chunks; `0` unresolved |
