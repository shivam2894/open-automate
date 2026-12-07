# Stage 17B.2 — Automated Accessibility Testing Report (F16A-06 Part B)

## 1. Tooling & Integration

- **Selected Tool:** `@axe-core/playwright` (`AxeBuilder`) integrated into Playwright (`Chromium`).
- **Rule Tags:** `['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']`.
- **Command:** `cd frontend && npm run test:e2e:a11y` (`playwright test e2e/accessibility.spec.ts`).
- **Reporting:** Each audited screen attaches a structured JSON report (`a11y-<screen>`) to Playwright `testInfo` containing `screenName`, `disabledRules`, `id`, `impact`, `help`, `helpUrl`, and `targets` (CSS selectors) without exposing sensitive data.

## 2. Screens Audited (`frontend/e2e/accessibility.spec.ts`)

1. `LoginPage` (`/login`)
2. `ProjectsListPage + AppLayout` (`/`)
3. `CreateProjectModal` (open modal on `/`)
4. `ProjectWorkspacePage (Test Cases)` (`/workspace/proj-1?tab=tests`)
5. `GridWorkersPage` (`/admin/grid/workers`)
6. `ArchitectureGuidePage` (`/admin/architecture`)

## 3. Pre-Existing Accessibility Findings (`A11Y-17B-01` – `A11Y-17B-03`) & Documented Suppressions

Initial real-browser `axe-core` runs detected **3 pre-existing accessibility violations**. None of these three issues have been fixed in Stage 17B, and their narrow suppressions in `frontend/e2e/accessibility.spec.ts` (`DOCUMENTED_PREEXISTING_SUPPRESSIONS`) **remain in place** until remediated and verified in a future authorized stage.

### Roadmap Ownership Decision (`Q17B-01`)
Stage 17C (`F16A-07`–`F16A-10`) is strictly scoped to Nginx caching/CSP, Jenkins versioning, and Vite `/ws` proxy configuration. Stage 17D (`F16A-11`, `F16A-12`) is reserved for Mobile Drawer Navigation (`AppLayout.tsx`) and global `ToastProvider` (`App.tsx`). To keep Stage 17C and Stage 17D scopes unambiguous, `A11Y-17B-01`, `A11Y-17B-02`, and `A11Y-17B-03` are assigned to one canonical owner: **Stage 17E — Accessibility and E2E Regression Hardening** (proposed future stage, Accessibility Remediation track). `A11Y-17B-02` carries a coordination dependency with Stage 17D because both touch `AppLayout.tsx` controls, not an alternative ownership assignment.

### `A11Y-17B-01` — Color Contrast (`color-contrast`)
1. **Exact axe-core rule ID:** `color-contrast`
2. **Affected page and component:** `LoginPage` (decorative workflow preview panel) and `GridWorkersPage` (`frontend/src/pages/admin/GridWorkersPage.tsx`)
3. **Relevant selector or element:** `.ring-primary/25.text-primary-soft.w-[58px]`, `.truncate.text-[11px].text-foreground/90` on `LoginPage`; `.text-slate-500` text elements (lines 387, 479, 482, 544, 554, 659–694, 740) on `GridWorkersPage`
4. **Current behavior:** Computed text/background contrast ratio falls below the WCAG 2 AA 4.5:1 minimum on dark backgrounds.
5. **Expected accessible behavior:** All visible text and UI labels meet >= 4.5:1 contrast ratio (or >= 3:1 for large text).
6. **Severity/impact:** `serious`
7. **Proposed remediation:** Adjust `.text-primary-soft`, `.text-foreground/90`, and `.text-slate-500` tokens on dark slate surfaces to `slate-300`/`slate-400` or compliant theme tokens.
8. **Required regression tests:** Remove `'color-contrast'` from `DOCUMENTED_PREEXISTING_SUPPRESSIONS` in `e2e/accessibility.spec.ts` and re-run `npm run test:e2e:a11y`.
9. **Verification criteria:** Zero `color-contrast` violations across all 6 audited screens in `e2e/accessibility.spec.ts`.
10. **Stage assignment:** `Stage 17E` (Accessibility Remediation track).

### `A11Y-17B-02` — Accessible Name and Visible Label Mismatch (`label-content-name-mismatch`)
1. **Exact axe-core rule ID:** `label-content-name-mismatch`
2. **Affected page and component:** `AppLayout` (`frontend/src/components/layout/AppLayout.tsx`, present on `ProjectsListPage`, `GridWorkersPage`, and authenticated pages)
3. **Relevant selector or element:** `.mt-2.5` (`AppLayout.tsx:649`, `aria-label="Playwright Trace Viewer"`) and `button[aria-haspopup="true"]` (`AppLayout.tsx:971-972`, `aria-label="User profile menu"`)
4. **Current behavior:** Button `aria-label` overrides the accessible name without containing the visible button text.
5. **Expected accessible behavior:** Accessible name includes the visible text (WCAG 2.5.3 Label in Name) or omits redundant `aria-label` when visible text is already present.
6. **Severity/impact:** `serious`
7. **Proposed remediation:** Remove redundant `aria-label` when sidebar is expanded (keeping it only when icon-only collapsed) and align the user profile trigger's `aria-label` or visible label.
8. **Required regression tests:** Remove `'label-content-name-mismatch'` from `DOCUMENTED_PREEXISTING_SUPPRESSIONS` and verify `AppLayout.test.tsx` + `npm run test:e2e:a11y`.
9. **Verification criteria:** Zero `label-content-name-mismatch` violations in `e2e/accessibility.spec.ts` and all `AppLayout.test.tsx` unit tests passing.
10. **Stage assignment:** `Stage 17E` (Accessibility Remediation track; dependency: coordinate with `Stage 17D` `AppLayout.tsx` mobile drawer changes).

### `A11Y-17B-03` — Missing Accessible Names on Select Controls (`select-name`)
1. **Exact axe-core rule ID:** `select-name`
2. **Affected page and component:** `ProjectWorkspacePage` (Test Cases tab) and `GridWorkersPage` (`frontend/src/pages/admin/GridWorkersPage.tsx:429`)
3. **Relevant selector or element:** `select`
4. **Current behavior:** `<select>` filter/selector elements lack an associated `<label>` or `aria-label` attribute.
5. **Expected accessible behavior:** Every `<select>` control exposes a descriptive accessible name via `<label htmlFor>` or `aria-label`.
6. **Severity/impact:** `critical`
7. **Proposed remediation:** Add explicit `aria-label` (or `<label htmlFor>`) to the status/filter `<select>` elements in `GridWorkersPage.tsx` and the Test Cases view.
8. **Required regression tests:** Remove `'select-name'` from `DOCUMENTED_PREEXISTING_SUPPRESSIONS`, add `getByLabelText` / `getByRole('combobox', { name: ... })` assertions, and run `npm run test:e2e:a11y`.
9. **Verification criteria:** Zero `select-name` violations across all audited screens in `e2e/accessibility.spec.ts`.
10. **Stage assignment:** `Stage 17E` (Accessibility Remediation track).

## 4. Limitations

- Automated `axe-core` scanning in Chromium verifies DOM/ARIA semantics and computed contrast for rendered states only; it does not replace manual screen-reader or full keyboard-focus-order testing.
