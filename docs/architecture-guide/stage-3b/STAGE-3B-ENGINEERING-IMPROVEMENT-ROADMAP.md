# Stage 3B Engineering Improvement Roadmap (Proposed Stage 3C)

**Stage:** 3B — Read-Only Engineering Audit  
**Note:** Implementation requires separate authorization for Stage 3C.

---

## Priority 1 — Correctness, Security & Evidence Integrity

1. **`F-A-01` (P1) — Fix `OnboardingPathSection` same-mount user-switch `localStorage` leak**
   - **Benefit:** Prevents leaking previous user's onboarding progress on in-place `user?.id` transitions.
   - **Risk / Complexity:** Low risk, **Small** (`OnboardingPathSection.tsx`), UI unchanged, no backend changes.
   - **Regression Test:** Rerender `OnboardingPathSection` with updated `useAuth().user.id` without unmounting and assert `user-2`'s `localStorage` key remains empty.
   - **Independent:** Yes (Order #1).
2. **`F-A-02` (P2) — Fix `feat-auth-rbac` summary (`JSESSIONID` vs. JWT)**
   - **Benefit:** Eliminates documentation mismatch against `SecurityConfig.java:45`.
   - **Risk / Complexity:** Zero risk, **Small** (`featureCatalog.ts`), no backend/UI changes.
   - **Independent:** Yes (Order #2).

## Priority 2 — Performance & Architecture

3. **`F-A-04` (P2) — Add `ErrorBoundary` around `React.lazy` `<Suspense>` boundaries**
   - **Benefit:** Graceful retry UI instead of page crash on chunk-load errors.
   - **Risk / Complexity:** Low risk, **Small** (`ArchitectureGuidePage.tsx`, `ArchitectureExplorerSection.tsx`), minimal UI fallback.
   - **Independent:** Yes (Order #3).
4. **`F-A-03` (P2) — Sync active tab & selected feature with `useSearchParams()`**
   - **Benefit:** Deep-linking and browser Back/Forward support.
   - **Risk / Complexity:** Low risk, **Small** (`ArchitectureGuidePage.tsx`, `FeatureCatalogSection.tsx`).
   - **Independent:** Yes (Order #4).
5. **`F-A-05` & `F-A-08` (P2/P3) — Isolate `featureCatalog` from root barrel & memoize `componentMap` in `FeatureDetailView`**
   - **Benefit:** Prevents accidental non-lazy bundling of `104.59 kB` catalog data and eliminates per-render `Map` allocation.
   - **Risk / Complexity:** Low risk, **Small**, no UI changes.
   - **Independent:** Yes (Order #5).

## Priority 3 — Testing & Accessibility

6. **`F-A-07` (P3) — Respect `prefers-reduced-motion: reduce` on `ArchitectureFlowCanvas` animated edges**
   - **Risk / Complexity:** Low risk, **Small**, UI polish only.
   - **Independent:** Yes (Order #6).

## Priority 4 — Maintainability & Developer Experience

7. **`F-A-06` & `F-A-09` (P2/P3) — CI/Vitest baseline-SHA file check & domain splitting of metadata files before Stage 4**
   - **Risk / Complexity:** Low risk, **Medium**, no UI/backend changes.
   - **Independent:** Yes (Order #7).
