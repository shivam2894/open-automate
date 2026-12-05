# Stage 13D — Findings Register

**Audit Date:** 2026-12-04  
**Scope:** Stage 13 (13A Discovery, 13B Metadata & Validation, 13C UI — Section 15)

| Finding ID | Severity | Status | Origin | File / Evidence | Description & Disposition |
|---|---|---|---|---|---|
| `F13C-01` | INFO | **Open (Accepted / Outside Scope)** | Pre-existing (`AppLayout.tsx`) | `docs/architecture-guide/stage-13/evidence/10-mobile-responsive.png` | At `390x844`, the shared `AppLayout` persistent sidebar occupies part of the viewport when expanded (collapsible via existing sidebar toggle). Untouched as outside Stage 13 scope; recommend separate `AppLayout` mobile review if desired. |
| `F13C-02` | INFO | **Accepted Limitation** | Verification environment | `docs/architecture-guide/stage-13/evidence/*.png` | Stage 13C screenshots were captured against `frontend/dist` with an in-memory `ROLE_DEV_ADMIN` `/api/v1/auth/me` stub rather than a live backend auth session. `DevAdminRoute` protection remains verified in `App.tsx` and `ArchitectureGuidePage.test.tsx`. |
| `F13C-03` | INFO | **Confirmed & Retained** | Backend / Worker source | `GridHandshakeController.java:37`, `RabbitMqTopologyConfiguration.java:241-307` | Independent grep confirmed zero `worker/` callers for `POST /api/v1/grid/workers/validate-bootstrap` and zero queue cleanup calls for `declareWorkerQueues`. Both remain visibly marked `partially-verified` / `not-verified` in Stage 13 metadata and UI. |
| `F13C-04` | INFO | **Accepted Test Timing** | Pre-existing (`vite.config.ts`) | `frontend/vite.config.ts` | Default `5000ms` Vitest timeout is tight under 79-file parallel execution; `--testTimeout=15000` yields deterministic `79/79` (`615/615`) completion. |
| `F13D-01` | LOW | **Fixed** | Stage 13C (`ApiExplorerSection.tsx`) | `frontend/src/components/admin/architecture/apis/ApiExplorerSection.tsx` (L84-95) | Global API Search (`Cmd/Ctrl+K`) did not dismiss/clear results on `Escape`. Added `Escape` handler in `keydown` listener and verified via `Stage13ApiExplorer.test.tsx`. |
| `F13D-02` | MEDIUM | **Fixed** | Stage 13C (`ApiExplorerSection.tsx` & 5 sub-explorers) | `ApiExplorerSection.tsx`, `RestApiExplorer.tsx`, `WorkerApiExplorer.tsx`, `RealtimeExplorer.tsx`, `RabbitMqExplorer.tsx`, `IntegrationExplorer.tsx` | `onOpenTroubleshooting` was passed by `ArchitectureGuidePage.tsx` to `ApiExplorerSection` but not destructured or forwarded to the 5 sub-explorers' `ApiCrossStageLinks`. Forwarded across all 5 sub-explorers and verified via `Stage13ApiExplorer.test.tsx`. |
