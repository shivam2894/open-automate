# Stage 3B Security & Accessibility Report

**Stage:** 3B — Read-Only Engineering Audit

---

## 1. Security & Access Control

- **Route Protection:** `/admin/architecture` in `frontend/src/App.tsx` is wrapped by `DevAdminRoute` (`frontend/src/components/auth/DevAdminRoute.tsx`), which verifies `isAuthenticated` and `user?.roles?.includes('ROLE_DEV_ADMIN')`, redirecting `ROLE_ADMIN` and `ROLE_USER` to `/` and unauthenticated users to `/login`.
- **Source-Link Safety (`sourceLinks.ts`):** Rejects leading `/`, `\`, `..`, `%2e`/`%2f`/`%5c`, `?`, `#`, whitespace, non-40-hex SHAs, and invalid `VITE_REPO_BLOB_URL` origins. `buildDevVsCodeUrl` is gated on `import.meta.env.DEV && VITE_LOCAL_WORKSPACE_ROOT` and cannot appear in production builds.
- **LocalStorage Safety (`OnboardingPathSection.tsx`):** Stores only step ID strings under `openautomate_arch_onboarding_completed:<user.id>` (no PII/tokens). However, **`F-A-01` (P1)** leaks `completedIds` across a same-mount `user.id` transition due to `useEffect` ordering.
- **Internal Infrastructure Details (`F-A-10`, P4):** `architectureData.ts` embeds internal hostnames/IPs (`egov-oam.pune.cdac.in`, `registry.cdac.in`, `172.20-27.x.x`), gated behind `ROLE_DEV_ADMIN`.

## 2. Accessibility & Responsive Design

- **Keyboard & ARIA:** Tabs use `role="tablist"`/`role="tab"`/`aria-selected`; toggle groups use `aria-pressed`; inspectors use `aria-live="polite"`; `FeatureDetailView` focuses `Back to Feature Catalog` on mount; evidence badges pair icons with text (never color alone).
- **Textual Equivalents:** Both `ArchitectureExplorerSection` (inline `Evidence:` + `syncMode` + `direction`) and `FeatureTraceFlow` (`Textual Trace` toggle) provide full non-visual alternatives.
- **Reduced Motion (`F-A-07`, P3):** `ArchitectureFlowCanvas` async edges set `animated: true` unconditionally without checking `prefers-reduced-motion: reduce`.
- **Mobile Sidebar (`F-B-01`, P2):** `AppLayout` defaults to `256px` width on `390x844` until `Collapse sidebar` (`64px`) is clicked.
- **Browser Limitation:** Stage 3B did not re-run headless Chrome; responsive behavior relies on Stage 2A & Stage 3 browser captures (`1440x900`, `768x1024`, `390x844`).
