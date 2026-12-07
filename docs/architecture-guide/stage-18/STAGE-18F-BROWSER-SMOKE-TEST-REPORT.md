# Stage 18F — Cross-Browser & Responsive Smoke Test Report

**Date:** 2026-12-06  
**Target Under Test:** Compiled production bundle (`frontend/dist` served via `vite preview` at `http://127.0.0.1:4174`)  
**Disposition:** **PASS WITH QUALIFICATIONS** (Chromium verified across all 3 viewports with zero axe violations and zero overflow; Firefox and WebKit blocked by missing local browser binaries)

---

## 1. Chromium Responsive & Accessibility Matrix (`stage18-verify.mjs`)

| Viewport | Projects Overflow | Guide Overflow | Mobile Drawer Escape | `axe-core` Projects Violations | `axe-core` Guide Violations | Screenshot |
|---|---|---|---|---|---|---|
| `1440×900` (Desktop) | `false` | `false` | `N/A` | `0` | `0` | `18f-desktop_1440x900.png` |
| `1280×800` (Laptop) | `false` | `false` | `N/A` | `0` | `0` | `18f-laptop_1280x800.png` |
| `390×844` (Mobile) | `false` | `false` | `true` (closed on `Escape`) | `0` | `0` (after Stage 18G fix) | `18f-mobile_390x844.png` |

### Defect Found & Remediated During Stage 18F
- Initial mobile (`390×844`) `@axe-core/playwright` scan of `/admin/architecture?tab=frontend` reported 1 `scrollable-region-focusable` violation on `<div class="overflow-x-auto">` in `frontend/src/components/admin/architecture/frontend/FrontendOverviewView.tsx` (line 149).
- **Fix Applied:** Added `tabIndex={0}`, `role="region"`, `aria-label="Source Directory Map table"`, and `focus-visible:ring-2` styling, rebuilt `frontend/dist`, and re-verified `0` violations across all 3 viewports.

---

## 2. Blocked by Unavailable Environment

- **Firefox & WebKit:** **BLOCKED BY ENVIRONMENT** — only `chromium-1255` and `chromium_headless_shell-1255` are installed in `~/Library/Caches/ms-playwright/`.
- **Live Backend API Responses:** Browser smoke tests used mocked `/api/v1/*` routes (`vite preview` + Playwright `page.route()`), not a live Control Plane.
