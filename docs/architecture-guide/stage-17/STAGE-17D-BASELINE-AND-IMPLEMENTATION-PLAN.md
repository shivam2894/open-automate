# Stage 17D — Baseline and Implementation Plan

## 1. Baseline Snapshot

- **Repository:** `/Users/shivam/Desktop/open-automate`
- **Branch:** `conditional_execution`
- **HEAD:** `064a482b3ecb4e5747abe5ffa7361c6dae614600`
- **Preserved Prior Work:** All Stage 16, Stage 17A, Stage 17B, and Stage 17C changes and reports preserved intact.

## 2. Skills Read & Applied

1. `ReactBits` (`/Users/shivam/.gemini/config/skills/reactbits/SKILL.md`)
2. `emil-design-eng` (`/Users/shivam/.agents/skills/emil-design-eng/SKILL.md`) — custom drawer easing (`cubic-bezier(0.32, 0.72, 0, 1)`), press feedback (`active:scale-[0.97]`), non-overlapping toast stacking, reduced-motion respect.
3. `UI/UX Pro Max` (`/Users/shivam/Desktop/open-automate/.agents/skills/ui-ux-pro-max/SKILL.md`) — 44×44px minimum touch targets on mobile triggers/dismissals, WCAG contrast & non-color severity indicators, `prefers-reduced-motion`, no horizontal overflow.
4. `ui-constructor` (`/Users/shivam/.gemini/antigravity/skills/ui-constructor/SKILL.md`) — dark industrial chrome, solid frosted overlays, consistent emerald/cyan accents.

## 3. Sequential Implementation Plan

### Stage 17D.1 — Mobile Drawer Navigation (`F16A-11`)
- Refactor `AppLayout.tsx` sidebar navigation into a shared `renderSidebarContent(isMobileMode)` helper so desktop (`hidden md:flex`) and mobile drawer share one navigation source of truth without duplicate DOM trees when closed.
- Add mobile hamburger trigger (`md:hidden`, `min-h-[44px] min-w-[44px]`, `aria-expanded`, `aria-controls="mobile-navigation-drawer"`, `aria-label="Open navigation menu"`) in `<header>`.
- Render modal mobile drawer (`role="dialog"`, `aria-modal="true"`, `aria-label="Navigation menu"`) with backdrop scrim, close button, Escape handling, Tab focus containment, focus-on-open / focus-restore-on-close, body scroll lock with unmount cleanup, route-change auto-close, and `motion-reduce:transition-none`.
- Verify Stage 17D.1 with Vitest + Playwright mobile/desktop E2E + axe-core before starting Stage 17D.2.

### Stage 17D.2 — Global Toast Notification System (`F16A-12`)
- Create `frontend/src/context/ToastContext.tsx` (`ToastProvider`, `useToast`) supporting `success`, `error`, `warning`, `info`, title + message, optional duration / persistent mode, manual dismiss, max visible stack cap (`4`), pause-on-hover/focus, duplicate/rapid timer safety, unmount timer cleanup, `role="status"` / `role="alert"` live regions, and safe React text rendering.
- Mount `<ToastProvider>` once in `frontend/src/App.tsx` around `<BrowserRouter>` (outside page routes so toasts persist across navigation).
- Integrate into representative flows (`CreateProjectModal.tsx` success/error feedback + `DlqRecordsPage.tsx` replay/discard success/error feedback) while preserving inline form validation and error banners.
