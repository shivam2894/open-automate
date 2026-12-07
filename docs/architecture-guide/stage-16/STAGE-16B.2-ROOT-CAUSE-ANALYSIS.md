# Stage 16B.2 — Root-Cause Analysis (`STAGE-16B.2-ROOT-CAUSE-ANALYSIS.md`)

---

## 1. Baseline Attribution (Stage 16B vs Pre-Stage 16B `064a482`)

Using a temporary detached Git worktree at `064a482b3ecb4e5747abe5ffa7361c6dae614600` (prior to any Stage 16A/16B files), we proved that **zero** failures were introduced by Stage 16B:
- **8** failures (`F16B-R01` through `F16B-R08`) failed identically on `064a482`.
- The remaining **7** original failures (`F16B-R09` through `F16B-R15`, and `F16B-R16..R21` under heavier CPU load) passed `68/68` when run in smaller batches on `064a482`, proving they were caused by `@testing-library/react`'s `1000ms` default `asyncUtilTimeout` racing with `React.lazy` dynamic imports under 86-file parallel Vitest worker contention.

---

## 2. Detailed Root Causes

1. **Root Cause 1 — Stale Stage 9 Panel Count (`F16B-R01`):**
   - Commit `9fecd46` (*"Align Architecture Guide DB locking counts and Stage 9 dash-12 panel count with live source code"*) updated `dash-12` (`openautomate-tempo.json`) in `observabilityCatalog.ts`, raising the 14-dashboard panel sum to `245` (`17+18+15+17+21+18+21+16+22+20+11+14+18+17 = 245`).
   - `Stage9ObservabilityExplorer.test.tsx:51` was not updated from `244` to `245`.

2. **Root Cause 2 — Incomplete `@xyflow/react` Mocks (`F16B-R02`..`F16B-R08`):**
   - `SmartFlowPrimitives.tsx` (`useDraggableFlowState`, lines 201–207) imports `useNodesState`, `useEdgesState`, `MiniMap`, `BaseEdge`, `EdgeLabelRenderer`, `getBezierPath`, and `getSmoothStepPath` from `@xyflow/react`, and Stage 6/7/8 explorers use `BackgroundVariant.Dots`.
   - Five older test files (`Stage4DataFlowExplorers.test.tsx`, `Stage5ExecutionEngineExplorers.test.tsx`, `Stage6DatabaseStorageExplorers.test.tsx`, `Stage7SecurityArchitectureExplorers.test.tsx`, `Stage8ConfigurationExplorer.test.tsx`) defined partial `vi.mock('@xyflow/react', ...)` factories lacking these exports.

3. **Root Cause 3 — `1000ms` `asyncUtilTimeout` on Lazy `Suspense` Chunks (`F16B-R09`..`F16B-R21`):**
   - `ArchitectureGuidePage.tsx` and several sub-explorers lazy-load heavy catalog+UI chunks via `createRetryableLazy` + `Suspense`.
   - Under 86-file concurrent Vitest execution, `import(...)` frequently exceeds `@testing-library/react`'s `1000ms` default `waitFor` ceiling. Configuring `asyncUtilTimeout: 10000` in `src/test/setup.ts` resolves the race without weakening any assertion or disabling concurrency.
