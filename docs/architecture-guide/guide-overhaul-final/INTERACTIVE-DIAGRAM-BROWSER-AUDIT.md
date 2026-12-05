# Interactive Diagram Browser Audit

**Tooling Used:** Production build (`vite preview` on `127.0.0.1:4173`) + real headless Google Chrome (`/Applications/Google Chrome.app`) driven over Chrome DevTools Protocol (`9222`) with `/api/v1/auth/me` mocked as `ROLE_DEV_ADMIN`.

---

## 1. Real Browser Geometry & Visual Findings

- **Full-Width Confirmation:** Every inspected ReactFlow canvas measured `rfWidth === parentWidth` (`1078–1112px` at `1440x900`, `918px` at `1280x800`, `696px` at `1024x768`) with `overflowX: false` (`docW === winW`) across all `23` captures.
- **Visual Defects Found & Fixed During Audit:**
  1. `DataFlowExplorer.tsx`: Added `key={activeFlow.id}` and `fitViewOptions={{ padding: 0.25 }}` after initial capture showed nodes anchored near the bottom edge.
  2. `EntityRelationshipExplorer.tsx`: Truncated multi-column composite FK labels at `26` chars (`…`) with `labelBgStyle` so labels no longer overlap adjacent table nodes.
  3. `ExtensionImpactGraph.tsx`: Widened bipartite horizontal separation (`x: 0` vs `x: 580`) to prevent middle-column edge label crowding.
  4. `PerformanceArchitectureGraph.tsx`: Widened node grid (`x: 20, 410, 800`, `y: 20, 210, 410`), added `smoothstep` edge routing, and truncated edge labels cleanly at `30` chars.
- **Screenshots Captured & Inspected:** `23` PNGs saved under `docs/architecture-guide/guide-overhaul/evidence/` (`01-home-desktop.png` through `23-mobile-390-home.png`), including desktop (`1440x900`, `1280x800`), tablet (`1024x768`), and mobile (`390x844`).
