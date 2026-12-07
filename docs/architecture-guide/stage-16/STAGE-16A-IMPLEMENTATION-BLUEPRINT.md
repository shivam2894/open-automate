# Stage 16A — Implementation Blueprint (`STAGE-16A-IMPLEMENTATION-BLUEPRINT.md`)

**Evidence Classification:** `VERIFIED` architectural blueprint for **future Stage 16B (metadata catalogs & validator)** and **Stage 16C (UI explorer, diagrams & tests)**. **Do NOT implement in Stage 16A.**

---

## 1. Recommended Guide Integration (`tab=frontend`)

- **Tab ID:** `'frontend'` added to `GuideTab` and `VALID_TABS` in `frontend/src/pages/admin/ArchitectureGuidePage.tsx`.
- **Nav Group:** `'Engineering & Scale'` (alongside `apis`, `testing`, `performance`).
- **Section Card in `frontend/src/data/architecture-guide/sections.ts`:**
  - `id: 'frontend'`, `title: 'Frontend Architecture & Engineering'`, `tab: 'frontend'`, linking to official React, TypeScript, Vite, Tailwind CSS, React Router, and Vitest docs.

---

## 2. Recommended Subsections (`VALID_STAGE16_SUBS` — 8 Subsections)

| Sub-Tab ID | Title | Plain-Language Goal & Live-Code Coverage |
|---|---|---|
| `overview` | **Overview & Repository Map** | Distinguish `frontend/` SPA vs `extension/` MV3 vs `public/trace-viewer/` (and confirm AccessLens is absent); directory map (`472` files), tech stack versions, prerequisite doc links. |
| `bootstrap-routing` | **Bootstrap, Routing & Auth** | `index.html` -> `main.tsx` -> `App.tsx` -> `AuthProvider` -> `ProtectedRoute` / `AdminRoute` / `DevAdminRoute`; complete 20-route inventory, cookie + CSRF `XSRF-TOKEN` flow, `mustChangePassword`. |
| `state-apis` | **State & API Client** | 5-tier state model (2 contexts, 2 hooks, `useSearchParams`, `localStorage`/`sessionStorage`, local `useState`), `api/client.ts` (`authFetch`, `handleResponse`, `ApiClientError`), 4 admin modules, 3 traced E2E data flows. |
| `design-forms` | **Design System & Forms** | OKLCH tokens (`index.css`, `tailwind.config.js`), `ds.*` (`design-system.tsx`), `@base-ui/react` primitives, `motion/react` + `prefers-reduced-motion`, controlled `useState` form validation patterns. |
| `realtime-errors` | **Realtime & Error Resilience** | `useExecutionStream` (manual STOMP/WS + `800ms` polling + `10s` watchdog + `500`-item buffer), SSE `EventSource` logs, `5s` admin polling, `ChunkErrorBoundary`, retry buttons, `F16A-01..04` gaps. |
| `testing-build` | **Testing, Build & Delivery** | Vitest `jsdom` (`85` files, `673` cases), `vite.config.ts` (`manualChunks`), `tsconfig.json`, `docker/nginx/conf.d/default.conf` SPA routing + `auth_request`, `Jenkinsfile.deploy` Stage 4. |
| `workflows` | **Developer Workflows** | All 16 repository-specific playbooks from `STAGE-16A-DEVELOPER-WORKFLOWS.md` (adding routes, APIs, forms, realtime hooks, tests, refactoring safely). |
| `cross-stage` | **Cross-Stage & Gaps Ledger** | Clickable deep-links to Stages 2 and 7–15 (`?tab=...&sub=...&item=...`) + transparent `F16A-01..12` gaps register. |

---

## 3. Planned Stage 16B Metadata Catalog Structure

Create directory `frontend/src/data/architecture-guide/frontend/`:
- `types.ts` — typed interfaces (`FrontendAppEntry`, `FrontendRouteEntry`, `FrontendStateMechanism`, `FrontendApiModuleEntry`, `FrontendRealtimeChannel`, `FrontendWorkflowPlaybook`, `FrontendGapFinding`, `FrontendDiagramSpec`) all carrying `sourceRefs: SourceReference[]` and `evidenceStatus: 'VERIFIED' | 'PARTIALLY VERIFIED'`.
- `frontendInventoryCatalog.ts` — apps, `package.json` dependencies, directory map, and 20-route table.
- `frontendRuntimeCatalog.ts` — bootstrap sequence, state tiers, `client.ts` + 4 domain modules, 3 traced flows, forms, realtime channels, and error/resilience patterns.
- `frontendDeliveryCatalog.ts` — Vitest suite breakdown, Vite config, Nginx SPA/proxy rules, Jenkins Stage 4, and `F16A-01..12` findings.
- `frontendWorkflowsCatalog.ts` — 16 developer workflows + official prerequisite learning links.
- `frontendDiagramsCatalog.ts` — node/edge specs + textual equivalents for the 5 Stage 16 diagrams.
- `validateStage16Metadata.ts` — structural, cross-reference, duplicate-ID, and `sourceRefs` validator wired into `frontend/scripts/validate-architecture-guide.mjs`.

---

## 4. Planned Stage 16C UI Component Architecture

Create directory `frontend/src/components/admin/architecture/frontend/` (lazy-loaded from `ArchitectureGuidePage.tsx` via `createRetryableLazy` + `ChunkErrorBoundary`):
- `FrontendExplorerSection.tsx` — sub-tab bar (`role="tablist"`), learning-level framing, prerequisite doc pills (`target="_blank"`), invalid `?sub=` safe fallback banner, and cross-stage navigation callbacks.
- `FrontendOverviewTab.tsx`
- `FrontendBootstrapRoutingTab.tsx`
- `FrontendStateApisTab.tsx`
- `FrontendDesignFormsTab.tsx`
- `FrontendRealtimeErrorsTab.tsx`
- `FrontendTestingBuildTab.tsx`
- `FrontendWorkflowsTab.tsx`
- `FrontendCrossStageTab.tsx`
- `FrontendInteractiveDiagram.tsx` — full-width `@xyflow/react` canvas (`w-full min-h-[500px]`) with role/scenario toggles, Fit/Reset, keyboard node selector pills, and mandatory ordered **Textual Equivalent** panel below.

---

## 5. Planned Verification Gates for Stage 16B & 16C

1. `cd frontend && npm run validate:guide` — verifies all Stage 16 `sourceRefs` / `testRefs` against `STAGE_0_BASELINE_SHA` and zero broken cross-stage links.
2. `cd frontend && npm run typecheck` — zero TypeScript errors.
3. `cd frontend && npm test` — add `Stage16FrontendMetadata.test.tsx` and `Stage16FrontendExplorer.test.tsx` (testing sub-tab URL sync, diagram textual equivalents, cross-stage deep links, and safe fallback on invalid `?sub=`).
4. `cd frontend && npm run build` — verify clean Vite production bundle with lazy-loaded Stage 16 chunk.
