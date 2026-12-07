# Stage 18R-G — Cross-Browser & Responsive Verification

**Date:** 2026-12-07T00:12+05:30  
**Disposition:** **PASS WITH QUALIFICATIONS** (Chromium verified live on VM unauthenticated entry & on compiled `frontend/dist`; Firefox and WebKit blocked by missing local binaries)

---

## 1. Live VM (`https://egov-oam.pune.cdac.in`) — Chromium

| Viewport | Path Tested | Redirected URL | Overflow | `axe-core` Violations | Page Errors |
|---|---|---|---|---|---|
| `1440×900` | `/admin/architecture` | `https://egov-oam.pune.cdac.in/login` | `false` | `0` | `0` |
| `390×844` | `/admin/architecture` | `https://egov-oam.pune.cdac.in/login` | `false` | `0` | `0` |

## 2. Compiled `frontend/dist` (`vite preview` + Playwright Mocked API) — Chromium

- `1440×900`, `1280×800`, `390×844`: `0` horizontal overflow, `0` `@axe-core/playwright` violations, mobile drawer closes on `Escape`, Architecture Guide, global search, and toast notifications verified.

## 3. Blocked by Environment

- **Firefox & WebKit:** **BLOCKED BY ENVIRONMENT** (not installed in `~/Library/Caches/ms-playwright/`).
- **Live Authenticated VM Routes (`/admin/architecture`, Execution Views):** **BLOCKED** (no authorized credentials or projects on VM).
