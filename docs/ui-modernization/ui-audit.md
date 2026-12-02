# OpenAutomate — Existing UI/UX Audit

**Date:** 2026-12-02  
**Scope:** Existing OpenAutomate React frontend (`frontend/src/`), audited against the `ui-constructor` skill (`SKILL.md`, `anti-slop.md`, `library.md`, `poc-patterns.md`).

---

## 1. Executive Summary

OpenAutomate already has a strong dark industrial emerald/cyan palette in `frontend/src/index.css` and a solid token foundation in `frontend/src/styles/design-system.tsx`. However, incremental feature additions have introduced **significant visual drift**, especially across Admin Console, Execution Center, and Test Management screens:

1. **Glassmorphism overuse on content surfaces (`137` `backdrop-blur-*` usages)** — content cards, data tables, and telemetry panels use `bg-card/60 backdrop-blur-md` or `bg-slate-900/60 backdrop-blur-md`, reducing text contrast and risking blur/opacity animation freezes. Per `ui-constructor`, glass belongs on **navigation/floating chrome**, while content cards should use **solid frosted fills** (`--surface-card`, no `backdrop-filter`).
2. **Hard-coded `slate-*` & off-brand `purple/indigo` accents** — `TestCaseEditor.tsx` (451 hits), `ExecutionResultsModal.tsx` (169 hits), `GridWorkersPage.tsx` (86 hits), `UsersManagementPage.tsx` (88 hits), `AdminMetricsPage.tsx` (`from-purple-600 to-indigo-600`), and `SystemHealthOverviewTab.tsx` (`from-purple-950/40`) bypass semantic tokens (`--card`, `--border`, `--primary`, `--cyan`).
3. **Missing layout-stability & reduced-motion polish** — `html { scrollbar-gutter: stable; }` is absent from `index.css`, causing horizontal layout shifts when navigating between short and long routes.
4. **Inconsistent component primitives** — Buttons, tables, status pills, empty states, and modal backdrops vary between `ds.*` classes and ad-hoc Tailwind utility strings (`rounded-xl` vs `rounded-2xl`, `px-3.5 py-2` vs `px-4 py-2`).

---

## 2. Detailed Inventory of Findings

### A. Global Design Tokens & Layout (`index.css`, `design-system.tsx`, `AppLayout.tsx`)
| Issue | Location | Proposed Correction |
|---|---|---|
| Missing `scrollbar-gutter: stable` | `frontend/src/index.css` | Add `html { scrollbar-gutter: stable; }` to eliminate route-switch layout jumps. |
| Content cards & tables apply `backdrop-blur-*` | `frontend/src/styles/design-system.tsx` (`ds.card.base`, `ds.card.flat`, `ds.card.interactive`, `ds.table.wrapper`) | Replace with solid surface fills (`bg-[var(--surface-card)]`, `bg-[var(--surface-card-muted)]`) and hairline borders; reserve glass (`--surface-chrome` + `backdrop-blur-md`) for chrome (`AppLayout` header/sidebar, modals). |
| Top header chrome lacks subtle active-edge polish | `frontend/src/components/layout/AppLayout.tsx` | Keep header/sidebar strictly outside any page-transition wrapper; apply unified chrome surface + subtle `BorderBeam` accent (reduced-motion safe). |

### B. Dashboard & Execution Analytics (`ExecutionAnalyticsSection.tsx`, `AdminMetricsPage.tsx`, `SystemHealthOverviewTab.tsx`)
| Issue | Location | Proposed Correction |
|---|---|---|
| Stock purple/indigo CTA & banner gradients clash with emerald/cyan identity | `AdminMetricsPage.tsx:184`, `SystemHealthOverviewTab.tsx:63-114` | Recolor to OpenAutomate semantic tokens (`ds.button.primary`, `bg-card`, `border-border`, emerald/cyan status indicators). |
| Heavy `backdrop-blur-md` on telemetry cards & tables | `AdminMetricsPage.tsx`, `SystemHealthOverviewTab.tsx` | Switch content cards to solid `--surface-card` surfaces. |
| Static KPI numbers & flat topology summary | `ExecutionAnalyticsSection.tsx`, `SystemHealthOverviewTab.tsx` | Add `AnimatedCircularProgressBar` (Magic UI) for pass-rate / capacity rings, `AnimatedBeam` (Magic UI) for Control Plane ↔ Workers ↔ Storage topology, and `BlurFade` (Magic UI) for restrained section entrance (≤ 3 FX per page). |

### C. Execution Center & Grid Monitoring (`ExecutionHistorySection.tsx`, `GridWorkersPage.tsx`, `GridQueuePage.tsx`)
| Issue | Location | Proposed Correction |
|---|---|---|
| Hard-coded `bg-slate-900/60`, `border-slate-800`, `backdrop-blur-md` on worker/queue tables | `GridWorkersPage.tsx`, `GridQueuePage.tsx` | Migrate to `ds.table.*` and `ds.card.solid` semantic tokens (`bg-card`, `border-border`, `bg-surface`). |
| Dense worker/queue rows lack subtle motion hierarchy | `ExecutionHistorySection.tsx`, `GridQueuePage.tsx` | Use `AnimatedList` (Magic UI) / `AnimatedContent` selectively for live run & queue items with keyboard-accessible focus states. |
| Worker utilization shown only as plain text/bar | `GridWorkersPage.tsx` | Pair `CountUp` + `SpotlightCard` + `AnimatedCircularProgressBar` on summary KPIs. |

### D. Test Management & Admin Screens (`ProjectsListPage.tsx`, `TestCaseEditor.tsx`, `AdminLogExplorerPage.tsx`, `UsersManagementPage.tsx`, `IncidentsPage.tsx`, `DlqRecordsPage.tsx`)
| Issue | Location | Proposed Correction |
|---|---|---|
| Content cards use `backdrop-blur-md` | `ProjectsListPage.tsx:247,300`, `GridWorkersPage.tsx`, `GridQueuePage.tsx` | Keep `TiltedCard` and `PaperCrumple` intact on `ProjectsListPage`, but use solid card fill (`bg-card`) so card text stays razor-sharp. |
| Ad-hoc table headers, search inputs, and refresh buttons | `GridWorkersPage.tsx`, `GridQueuePage.tsx`, `UsersManagementPage.tsx`, `IncidentsPage.tsx` | Standardize on `ds.input.search`, `ds.button.*`, `ds.badge.*`, and `ds.table.*`. |

---

## 3. Components to Retain (Already Strong)
- `LoginPage.tsx` + `OpenAutomateBrand.tsx` + `LoginShowcase.tsx` (`ElectricLogo`, `DotGrid`, `BlurText`, `ShinyText`)
- `ProjectsListPage.tsx` (`TiltedCard`, `PaperCrumple`, `CountUp`, `StarBorder`)
- `AmbientCanvasBackdrop` & `TopCardHighlight` in `design-system.tsx`
- Existing chart components (`DonutChart.tsx`, `DurationBarChart.tsx`, `TimeSeriesChart.tsx`, `SegmentedProgressBar.tsx`)
- All existing API clients, routing, auth guards, and Playwright trace viewer integration.
