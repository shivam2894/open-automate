# Stage 17B — Baseline and Implementation Plan

## 1. Baseline Snapshot

- **Repository:** `/Users/shivam/Desktop/open-automate`
- **Branch:** `conditional_execution`
- **HEAD:** `064a482b3ecb4e5747abe5ffa7361c6dae614600`
- **Preserved Prior Work:**
  - All Stage 16A–16D deliverables and Stage 16B.2 test fixes.
  - All Stage 17A implementations and reconciliation (`F16A-01` through `F16A-04`, `88/88` Vitest files, `702/702` tests passing, `0` TS errors, `0` asset audit exposures).
- **Current Gaps:**
  - **F16A-05:** `frontend/tsconfig.json` excludes `src/test`, `**/*.test.ts`, `**/*.test.tsx`, `**/*.spec.ts`, and `**/*.spec.tsx`. Test files, mocks, fixtures, and `src/test/setup.ts` are not typechecked by `npm run typecheck` or `npm run build`.
  - **F16A-06:** `frontend/package.json` has no `@playwright/test` or `@axe-core/playwright` dependencies and no browser E2E or automated accessibility test suite (only JSDOM Vitest tests). Chromium/Firefox/WebKit Playwright caches exist locally at `~/Library/Caches/ms-playwright`, and Vite dev server runs on port `5173`.

## 2. Sequential Implementation Plan

### Part 1 — Stage 17B.1: Frontend Test TypeScript Coverage (`F16A-05`)
1. Create `frontend/tsconfig.test.json` extending `./tsconfig.json` with `exclude: ["node_modules", "dist"]` and `types: ["vitest/globals", "@testing-library/jest-dom", "node"]` without weakening `strict`, `noUnusedLocals`, `noUnusedParameters`, or `noFallthroughCasesInSwitch`.
2. Add `typecheck:test` (`tsc -p tsconfig.test.json --noEmit`) and update `typecheck` (`tsc --noEmit && tsc -p tsconfig.test.json --noEmit`) in `frontend/package.json` while keeping `build` (`tsc && vite build`) using production `tsconfig.json`.
3. Fix any real TypeScript errors surfaced in existing test files using properly typed mocks/fixtures (no broad `any` casts or unnecessary `@ts-ignore`/`@ts-expect-error`).
4. Verify all Stage 17B.1 gates (`tsc --noEmit`, `npm run typecheck:test`, `npm run typecheck`, full Vitest suite, `validate:guide`, `npm run build`, `audit-production-assets.mjs`) and produce `STAGE-17B.1-TEST-TYPECHECKING-REPORT.md` before starting Stage 17B.2.

### Part 2 — Stage 17B.2: Real-Browser E2E & Automated Accessibility (`F16A-06`)
1. Install `@playwright/test` and `@axe-core/playwright` in `frontend/` and verify Chromium browser launch.
2. Create `frontend/playwright.config.ts` and `frontend/e2e/` (separate from `src/test/` Vitest files and excluded from `tsconfig.json`, with its own `tsconfig` coverage or `tsconfig.e2e.json`/`tsconfig.test.json` as appropriate).
3. Implement deterministic browser-level network interception (`page.route`) for isolated, reproducible E2E tests (explicitly distinguished from live-backend integration tests) covering startup/routing, auth/session expiry (`401` vs `403`), core project/workspace workflows, execution status/result rendering, and admin/grid views.
4. Implement real-browser `@axe-core/playwright` accessibility checks across Login, Projects List, AppLayout navigation, Workspace/Test Case authoring, Admin/Grid view, a modal/dialog, and Architecture Guide, documenting any justified suppressions.
5. Update Architecture Guide documentation for frontend testing & typechecking, and run all Stage 17B verification gates.
