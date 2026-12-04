# Stage 1 — Frontend Architecture

## 1. Route & Authorization Integration
- **Route**: `/admin/architecture` registered in `frontend/src/App.tsx` inside `<Route element={<DevAdminRoute />}>`.
- **Lazy Loading**: `const ArchitectureGuidePage = React.lazy(() => import('./pages/admin/ArchitectureGuidePage'));` wrapped in `<Suspense>`, producing a dedicated `16.80 kB` (`5.57 kB` gzip) chunk with zero impact on non-admin routes.
- **Navigation (`frontend/src/components/layout/AppLayout.tsx`)**:
  - Added `'/admin/architecture'` to `DEV_ADMIN_ROUTES`.
  - Added `Architecture Guide` (`Compass` icon) to the Dev Admin Console sidebar and user profile Dev Admin dropdown.
  - Added `'Architecture Guide'` breadcrumb mapping for `/admin/architecture`.

## 2. Metadata & Source-Link Architecture (`frontend/src/data/architecture-guide/`)
- **Strict Separation**: Metadata (`types.ts`, `sections.ts`, `sourceLinks.ts`) has zero React/UI imports.
- **Safe Source Linking (`sourceLinks.ts`)**:
  - Reads optional `import.meta.env.VITE_REPO_BLOB_URL`, defaulting to `https://github.com/shivam2894/open-automate/blob`.
  - `buildGitHubSourceUrl(ref)` enforces repository-relative paths (rejects leading `/` and `..`) and pins to `ref.commitSha` + optional `#Lstart-Lend`.
  - `buildDevVsCodeUrl(ref)` is gated on `import.meta.env.DEV` and `VITE_LOCAL_WORKSPACE_ROOT` so local machine paths are never emitted in production builds.

## 3. UI Component Hierarchy
```text
ArchitectureGuidePage (BlurFade)
├── GuideHero (Stage 0 pinned SHA copy + GitHub exit report link)
├── LearningLevels (3 SpotlightCard filter buttons: Understand | Explore | Engineer)
└── GuideSectionGrid (filtered count + 1..13 grid)
    └── GuideSectionCard (non-interactive Planned card with icon, level, status badge, capability pills)
```
