# Stage 5 — Execution Engine Architecture Report

**Component Count:** `9` engine components, `10` dependencies (`engineComponents.ts`)  
**Explorer:** `frontend/src/components/admin/architecture/execution-engine/ExecutionEngineArchitectureExplorer.tsx`

---

## 1. Local vs. Grid Caller Comparison

1. **Local Caller (`ExecutionService.java`)**: Invokes `Playwright.create()` at line 1683 (and line 909 in `createSharedBrowserSession`), captures `BEFORE_STEP`/`AFTER_STEP`/`FAILURE` screenshots, reads upload files from `projectPath/resources`, and runs `FlowExecutionEngine` sync or on `executorService`.
2. **Grid Caller (`RemoteExecutionRunner.java`)**: Performs correlated `/start` handshake (up to 3 attempts in 10s), invokes `Playwright.create()` at line 326, downloads resources via `GET /resources`, captures max 1 `FAILURE` screenshot, uploads `console-logs.json`, `trace.zip`, `video.webm`, and `DOWNLOAD`s, and streams revision 1/2 to `POST /progress`.
3. **Shared `execution-core`**: Identical AST interpreter, 71-action `StepExecutor`, 8-strategy `PlaywrightLocatorResolver`, `VariableInterpolator`, and `BrowserSessionContext` managers.
