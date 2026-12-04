# Stage 5 — Step Pipeline and Browser Lifecycle Report

**Counts:** `7` pipeline stages (`stepExecutionPipeline.ts`), `5` browser lifecycle phases (`browserLifecycle.ts`)

---

## 1. 7-Stage Step Execution Pipeline (`ActionNodeExecutor` → `StepExecutor`)

1. Sequence Entry & `ExecutionGuard` check (`FlowExecutionEngine.executeSequence`).
2. `VariableInterpolator.interpolateStep()` deep clone + sensitive key tagging.
3. Revision-1 `RUNNING` telemetry (`onInvocationStarted`) + `ConsoleMessageCollector` context bind.
4. Optional `ActionStepPreparer.prepare()` + `StepExecutor` `PREPARING` + `testCaseDeadlineNano` clamp.
5. `PlaywrightLocatorResolver.resolve()` (`StepExecutionPhase.RESOLVING`).
6. `ActionType` dispatch (`StepExecutionPhase.DISPATCHED_IN_FLIGHT`). Note: `AWAITING_ACTIONABILITY` exists in `StepExecutionPhase` enum (L59) but is never assigned.
7. `COMPLETED`, `ActionStepPostProcessor.postProcess()`, and Revision-2 terminal `onInvocationCompleted()`.

---

## 2. Browser Lifecycle (`BrowserEngine`: `CHROMIUM`, `FIREFOX`, `WEBKIT`)

- `BrowserEngine.resolveBrowserType(playwright)` maps `CHROMIUM`, `FIREFOX`, `WEBKIT` with no engine-specific branching in `execution-core`.
- `BrowserSessionContext` owns `BrowserTabManager` (`"main"`, `"tab-N"`, deterministic active-tab reversion), `BrowserDialogManager` (auto-accepts unexpected `alert`, auto-dismisses `confirm`/`prompt`/`beforeunload`), `BrowserFrameManager` (per-tab `ReentrantLock` + `navigationEpoch`), `DownloadArtifactSink`, `BrowserVideoManager` (`1280x720`, `video.webm`, `video-popup-N.webm`), and `ConsoleMessageCollector` (1000-entry preferential error retention).
- **Critical cleanup ordering**: Callers must close `Page` and `BrowserContext` **before** calling `BrowserVideoManager.finalizeVideos()`, then close `Browser` and `Playwright`.
