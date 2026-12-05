# Stage 15C — Findings & Qualifications

1. **Mocked Authentication in Screenshots:** Headless Chrome verification against `vite preview` intercepted `/api/auth/me` with a mocked `ROLE_DEV_ADMIN` profile; live backend `DevAdminRoute` enforcement was not exercised.
2. **Pre-existing Mobile `AppLayout` Sidebar (`F12D-03`):** At `390×844` mobile width (`13-responsive-mobile-390.png`), the shared `AppLayout` left sidebar remains expanded (untouched per Stage 15C rules).
3. **`CrossStageLinksBar` Lookup Scope for Stage 6 Queries & Stage 10 Manifests:** Shared `CrossStageLinksBar.tsx` resolves `DATABASE_TABLES`, `UNIFIED_STORAGE_SYSTEMS`, and `DEPLOYMENT_SERVICES` (`svc-*`), so `qry-skip-locked-claim` and `manifest-canonical` display as `Unavailable Stage 6/10 ref` badges in the UI even though they are valid canonical IDs in `QUERY_DEFINITIONS` and `DOCKER_MANIFESTS`. Left `CrossStageLinksBar.tsx` untouched; can be extended in a future shared-bar polish pass.
4. **Preserved Stage 15A Findings (`F15A-01`–`F15A-06`):** All 6 findings remain open and accurately surfaced in View 1 (`overview`) and View 3 (`load-tests`).
5. **No Load Tests Executed:** Zero k6 or preflight traffic was generated; all 5 scripts remain `script-exists-not-executed` with `0` retained runs.
