# Stage 16A — Diagram & Interaction Blueprint (`STAGE-16A-DIAGRAM-AND-INTERACTION-BLUEPRINT.md`)

**Evidence Classification:** `VERIFIED` design blueprint informed by live `ArchitectureFlowCanvas.tsx`, `ArchitectureGuidePage.tsx`, and the 4 mandatory skills (`reactbits`, `emil-design-eng`, `ui-ux-pro-max`, `ui-constructor`).

---

## 1. Mandatory Frontend Skills Integration Summary

| Skill | File Verified | Key Rules Applied to Stage 16 UI |
|---|---|---|
| **ReactBits** | `/Users/shivam/.gemini/config/skills/reactbits/SKILL.md` (69 lines) | Use Tailwind + TypeScript variants when pulling interactive visual primitives; avoid heavy unnecessary dependencies. |
| **Emil Kowalski Design Engineering** | `/Users/shivam/.agents/skills/emil-design-eng/SKILL.md` (684 lines) | Use custom `--ease-out` curves (`cubic-bezier(0.23, 1, 0.32, 1)`), subtle `:active { transform: scale(0.97) }` press feedback on interactive pills/cards, `transform-origin` on popovers, and **never** animate keyboard-initiated high-frequency tab switches or search inputs. |
| **UI/UX Pro Max** | `/Users/shivam/Desktop/open-automate/.agents/skills/ui-ux-pro-max/SKILL.md` (659 lines) | Enforce >= 4.5:1 text contrast, visible `focus-visible` rings, keyboard tab/arrow navigation, `prefers-reduced-motion` compliance, `44x44px` minimum touch targets on mobile/tablet controls, lazy loading, and CLS < 0.1. |
| **ui-constructor** | `/Users/shivam/.gemini/antigravity/skills/ui-constructor/SKILL.md` (141 lines) | Solid opaque content cards (`bg-card`) rather than heavy glassmorphism on dense technical text, `scrollbar-gutter: stable` to prevent horizontal layout shift across sub-tabs, and at most 3 motion effects per view. |

---

## 2. Full-Width Diagram Architecture & Readability Rules

1. **Full-Width Canvas Allocation:** Every interactive `@xyflow/react` diagram in Stage 16 must render inside a dedicated full-width container (`w-full`, minimum height `480px–560px` on desktop, responsive `min-h-[380px]` on smaller viewports) **above** or **below** the detail/evidence inspector panel — never squeezed into a narrow multi-column side-by-side layout that truncates node labels or edge badges.
2. **Edge Label & Node Clarity:**
   - Use generous horizontal/vertical node spacing (`>= 240px` X gap, `>= 130px` Y gap) so edge labels never collide with node borders.
   - Support click-to-inspect node selection, hover/focus highlight of connected edges, `Fit`, `Reset`, and a **Textual Equivalent** toggle right in the diagram toolbar.
3. **Mandatory Textual Equivalent:** Every diagram must render a collapsible/inline **Ordered Runtime Steps / Textual Equivalent** panel beneath the canvas for screen-reader accessibility, keyboard-only navigation, and instant scanning without panning/zooming.

---

## 3. Planned Stage 16 Interactive Diagrams (5 Core Diagrams)

### Diagram 1: Frontend Application Shell, Bootstrap & Route Guard Tree
- **Purpose:** Trace `index.html` -> `main.tsx` -> `App.tsx` (`BrowserRouter` + `AuthProvider`) -> `ProtectedRoute` (`mustChangePassword` gate) -> `AppLayout` (`InAppLayoutContext`) -> `AdminRoute` (`ROLE_ADMIN`) / `DevAdminRoute` (`ROLE_DEV_ADMIN`) -> 18 pages.
- **Interactive Controls:** Filter by role (`Public`, `Authenticated User`, `ROLE_ADMIN`, `ROLE_DEV_ADMIN`); click any route node to inspect guard behavior, URL params, and exact `App.tsx` line range.
- **Textual Equivalent:** Ordered boot sequence (5 steps) + complete 20-route guard table.

### Diagram 2: Request Lifecycle, Auth, CSRF & Error Normalization Pipeline
- **Purpose:** Visualize `UI Action` -> `api.<method>()` (`src/api/client.ts`) -> `authFetch()` (`credentials: 'include'`, `getCookie('XSRF-TOKEN')` -> `X-XSRF-TOKEN` on mutating verbs) -> Nginx `/api/` proxy -> Spring Control Plane -> `handleResponse<T>()` (`204`, `ApiError`, field map flattening) -> `ApiClientError` / React state.
- **Interactive Controls:** Toggle between `Read (GET)`, `Mutation (POST/PUT/DELETE with CSRF)`, `Multipart Upload (FormData)`, and `Error / 401 Path` (highlighting the current absence of a global 401 interceptor).
- **Textual Equivalent:** Step-by-step HTTP request/response lifecycle list.

### Diagram 3: Hybrid Realtime Execution Stream & Degraded Fallback (`useExecutionStream`)
- **Purpose:** Show concurrent dual-path execution updates in `src/hooks/useExecutionStream.ts`:
  - Primary: `ws(s)://<host>/ws/executions` -> STOMP `CONNECT` (`10s` heartbeat) -> `SUBSCRIBE /topic/executions/{id}` (`receipt:sub-ready-{id}`).
  - Resilience: `800ms` degraded HTTP polling (`api.getExecution`), `10_000ms` inactivity watchdog -> `api.syncExecutionSteps`, `500`-item arrival buffer overflow reset, `visibilitychange` instant resync, and `shouldAdvanceInvocation` monotonic merge.
- **Interactive Controls:** Scenario toggle (`Healthy STOMP Stream`, `Sequence Gap Detected`, `WebSocket Closed -> 800ms Polling Fallback`, `Tab Backgrounded -> Foreground Resync`).
- **Textual Equivalent:** Numbered state-transition table for STOMP, polling, and cleanup.

### Diagram 4: Frontend State & Storage Ownership Map
- **Purpose:** Map all 5 state tiers (`AuthContext`, `InAppLayoutContext`, `useSearchParams` URL state, `localStorage`/`sessionStorage` keys, and local `useState` / `useEffect`) and explicitly contrast against absent external stores (Redux/Zustand/React Query).
- **Interactive Controls:** Filter by persistence scope (`Memory / Context`, `URL Query`, `sessionStorage`, `localStorage`).
- **Textual Equivalent:** Key-value storage & context inventory table.

### Diagram 5: Vite Build, Nginx Edge Routing & Jenkins SPA Delivery Pipeline
- **Purpose:** Trace `frontend/src/*` -> `tsc` + `vite build` (`manualChunks: { reactflow }`) -> `Jenkinsfile.deploy` Stage 4 (`frontend-dist.tar.gz` -> `/data/open-automate/frontend/releases/0.1.0` -> `current` symlink -> `nginx -s reload`) -> `docker/nginx/conf.d/default.conf` (`location /` & `location /admin` SPA fallback + `/api/` + `/ws/` + `/grafana|rabbitmq|portainer/` `auth_request`).
- **Interactive Controls:** Click each stage (`Local Dev Vite Proxy :5173`, `CI Build`, `VM Symlink Release`, `Runtime Nginx Routing`) to inspect config/gap notes (e.g., missing asset `Cache-Control`, hardcoded `0.1.0`).
- **Textual Equivalent:** 4-stage build-to-browser delivery checklist.

---

## 4. Accessibility & Interaction Specifications

- **Keyboard Navigation:** All sub-tab bars use `role="tablist"` / `role="tab"` with `aria-selected` and Left/Right arrow support; diagram node lists provide keyboard-focusable node selector pills beneath each canvas.
- **Focus & Motion:** Every interactive element uses `focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary`; `ArchitectureFlowCanvas` respects `prefers-reduced-motion` by disabling edge animations and smooth transitions when reduced motion is preferred.
- **Learning Levels & Plain Language:** Every subsection opens with a plain-language overview + prerequisite tech links (React, TypeScript, React Router, Tailwind CSS, Vite, Vitest, STOMP, SSE, CSRF, OKLCH) that open official docs in a new tab (`target="_blank" rel="noopener noreferrer"`), plus full expansions for all acronyms (SPA, CSRF, SSE, STOMP, DOM, CLS, CSP, PAT, DLQ).
