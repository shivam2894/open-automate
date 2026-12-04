# Stage 0 — Source Reference Inventory

**Pinned Baseline Revision:** `23d14c8727fa0b3611dfa4efe021241befb4f086`  
**Canonical Blob Base:** `https://github.com/shivam2894/open-automate/blob/23d14c8727fa0b3611dfa4efe021241befb4f086`  
**Note:** Two backend files (`CanonicalExecutionCoordinationService.java` and `ActiveExecutionHeartbeatSweeper.java`) are committed in `23d14c8`; `docs/architecture-guide/` is local-uncommitted.

---

## 1. `execution-core`

| Path | Symbol | Responsibility | Revision | Evidence | Status |
|---|---|---|---|---|---|
| `execution-core/pom.xml` | `execution-core` | Maven JAR module (`playwright 1.49.0`, Jackson, SLF4J) | `23d14c8` | Direct read | `VERIFIED` |
| `execution-core/src/main/java/com/openautomate/model/flow/TestNode.java` | `TestNode` | Polymorphic AST interface (9 subtypes) | `23d14c8` | Direct read / grep | `VERIFIED` |
| `execution-core/src/main/java/com/openautomate/service/execution/flow/FlowExecutionEngine.java` | `FlowExecutionEngine.execute(...)` | Registers & dispatches 9 `NodeExecutor`s | `23d14c8` | Direct read / grep | `VERIFIED` |
| `execution-core/src/main/java/com/openautomate/service/execution/flow/ConditionalNodeExecutor.java` | `ConditionalNodeExecutor` | IF / ELSE IF / ELSE (`MAX_NESTING_DEPTH = 5`) | `23d14c8` | Inspected via researcher | `VERIFIED` |
| `execution-core/src/main/java/com/openautomate/service/execution/flow/LoopNodeExecutor.java` | `LoopNodeExecutor` | `WHILE`, `REPEAT_UNTIL`, `FOR_COUNT`, `FOR_EACH` (`HARD_MAX_ITERATIONS = 1000`) | `23d14c8` | Inspected via researcher | `VERIFIED` |
| `execution-core/src/main/java/com/openautomate/service/execution/flow/LoopControlNodeExecutor.java` | `LoopControlNodeExecutor` | `BREAK_LOOP` & `CONTINUE_LOOP` control signals | `23d14c8` | Inspected via researcher | `VERIFIED` |
| `execution-core/src/main/java/com/openautomate/service/execution/flow/TryCatchNodeExecutor.java` | `TryCatchNodeExecutor` | `TRY`/`CATCH`/`FINALLY` (`_error` binding, bypasses on fatal/cancel/fence) | `23d14c8` | Inspected via researcher | `VERIFIED` |
| `execution-core/src/main/java/com/openautomate/service/execution/flow/WaitNodeExecutor.java` | `WaitNodeExecutor` | Polling condition waits (`MAX_TIMEOUT_MS = 300_000`) | `23d14c8` | Inspected via researcher | `VERIFIED` |
| `execution-core/src/main/java/com/openautomate/service/execution/flow/RetryNodeExecutor.java` | `RetryNodeExecutor` | Bounded retry (`MAX_ATTEMPTS_LIMIT = 10`, `MAX_BACKOFF_MS = 30_000`) | `23d14c8` | Inspected via researcher | `VERIFIED` |
| `execution-core/src/main/java/com/openautomate/service/execution/flow/CallComponentNodeExecutor.java` | `CallComponentNodeExecutor` | Reusable component invocation (`MAX_COMPONENT_DEPTH = 10`, cycle/scope isolation) | `23d14c8` | Inspected via researcher | `VERIFIED` |
| `execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java` | `StepExecutor` | Playwright web action & phase execution | `23d14c8` | Inspected via researcher | `VERIFIED` |
| `execution-core/src/main/java/com/openautomate/service/execution/ExecutionGuard.java` | `ExecutionGuard` | Cancellation, fencing, deadline checks | `23d14c8` | Inspected via researcher | `VERIFIED` |
| `execution-core/src/main/java/com/openautomate/service/execution/BrowserSessionContext.java` | `BrowserSessionContext` | `AutoCloseable` Playwright `BrowserContext`, tabs, video, console | `23d14c8` | Inspected via researcher | `VERIFIED` |
| `execution-core/src/main/java/com/openautomate/service/execution/ConsoleLogMasker.java` | `ConsoleLogMasker.mask(...)` | Redacts `Bearer`, `owk_`, `aut_`, query/JSON secrets | `23d14c8` | Inspected via researcher | `VERIFIED` |

---

## 2. `backend` (Control Plane)

| Path | Symbol | Responsibility | Revision | Evidence | Status |
|---|---|---|---|---|---|
| `backend/src/main/java/com/openautomate/OpenAutomateApplication.java` | `OpenAutomateApplication` | Spring Boot entry point (`extends SpringBootServletInitializer`) | `23d14c8` | Inspected via researcher | `VERIFIED` |
| `backend/src/main/java/com/openautomate/config/SecurityConfig.java` | `securityFilterChain(...)` | Session + CSRF + `oat_`/`owk_` filters + URL authorization | `23d14c8` | Grep + researcher | `VERIFIED` |
| `backend/src/main/java/com/openautomate/service/auth/ProjectSecurityService.java` | `ProjectSecurityService` | Project membership, roles, ServiceAccount restrictions | `23d14c8` | Inspected via researcher | `VERIFIED` |
| `backend/src/main/java/com/openautomate/service/execution/ExecutionService.java` | `ExecutionService` | Local Playwright execution orchestration & persistence | `23d14c8` | Grep + researcher | `VERIFIED` |
| `backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java` | `ExecutionDispatchService` | `FOR UPDATE SKIP LOCKED` queue claiming & assignment ack | `23d14c8` | Grep + researcher | `VERIFIED` |
| `backend/src/main/java/com/openautomate/service/grid/CanonicalExecutionCoordinationService.java` | `finalizeExecution(...)` | 7-tier lock order, worker capacity release, Redis snapshot unlink | `23d14c8` | Direct read | `VERIFIED` |
| `backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java` | `GridExecutionRecoveryService` | Lease recovery, `claimGeneration` fencing, `.tmp-*` cleanup | `23d14c8` | Grep + researcher | `VERIFIED` |
| `backend/src/main/java/com/openautomate/service/grid/GridCancellationWatchdogService.java` | `GridCancellationWatchdogService` | `CANCEL_PENDING` watchdog & process termination | `23d14c8` | Grep + researcher | `VERIFIED` |
| `backend/src/main/java/com/openautomate/service/grid/WorkerSessionLeaseService.java` | `WorkerSessionLeaseService` | Shared-session browser affinity leases | `23d14c8` | Grep + researcher | `VERIFIED` |
| `backend/src/main/java/com/openautomate/service/grid/GridArtifactService.java` | `GridArtifactService` | Streaming worker artifact upload & token validation | `23d14c8` | Researcher + VM log | `VERIFIED` |
| `backend/src/main/java/com/openautomate/service/execution/ExecutionSnapshotService.java` | `ExecutionSnapshotService` | 24h Redis State (`6380`) progress snapshots + PG fallback | `23d14c8` | Direct read | `VERIFIED` |
| `backend/src/main/java/com/openautomate/service/websocket/ActiveExecutionHeartbeatSweeper.java` | `ActiveExecutionHeartbeatSweeper` | 3s STOMP `/topic/executions/{id}` heartbeat & Redis sync | `23d14c8` | Direct read | `VERIFIED` |
| `backend/src/main/java/com/openautomate/service/telemetry/PlatformExecutionMetricsService.java` | `PlatformExecutionMetricsService` | Authoritative execution, suite, schedule, quota starvation/drift metrics | `23d14c8` | Direct grep + audit § G | `VERIFIED` |
| `backend/src/main/java/com/openautomate/service/telemetry/PlaywrightStepMetricsService.java` | `PlaywrightStepMetricsService` | Step duration, locator attempts, conditional/loop/retry series | `23d14c8` | Researcher + audit § G | `VERIFIED` |
| `backend/src/main/java/com/openautomate/service/grid/WorkerGridMetricsService.java` | `WorkerGridMetricsService` | Worker availability, heartbeat age, registry & grid gauges | `23d14c8` | Researcher + audit § G | `VERIFIED` |

---

## 3. `worker`

| Path | Symbol | Responsibility | Revision | Evidence | Status |
|---|---|---|---|---|---|
| `worker/src/main/java/com/openautomate/worker/WorkerApplication.java` | `WorkerApplication` | Headless Boot entry (`RabbitAutoConfiguration` excluded) | `23d14c8` | Researcher | `VERIFIED` |
| `worker/src/main/java/com/openautomate/worker/lifecycle/WorkerLifecycleManager.java` | `WorkerLifecycleManager` | Registration, heartbeats, assignment poll & lease loops | `23d14c8` | Researcher | `VERIFIED` |
| `worker/src/main/java/com/openautomate/worker/net/WorkerControlPlaneClient.java` | `WorkerControlPlaneClient` | Outbound HTTP/HTTPS client to `/api/v1/grid/**` | `23d14c8` | Researcher | `VERIFIED` |
| `worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java` | `RemoteExecutionRunner` | Runs `FlowExecutionEngine` & uploads artifacts | `23d14c8` | Researcher | `VERIFIED` |

---

## 4. `frontend`, `extension` & `docker`

| Path | Symbol | Responsibility | Revision | Evidence | Status |
|---|---|---|---|---|---|
| `frontend/src/App.tsx` | `App` | SPA routes, `ProtectedRoute`, `AdminRoute`, `DevAdminRoute` | `23d14c8` | Researcher | `VERIFIED` |
| `frontend/src/components/layout/AppLayout.tsx` | `AppLayout` | Sidebar, Admin/Dev Admin nav, breadcrumbs, extension pill | `23d14c8` | Direct read | `VERIFIED` |
| `frontend/src/styles/design-system.tsx` | `ds` | Unified OKLCH chrome/card/button/table tokens | `23d14c8` | Direct read | `VERIFIED` |
| `frontend/src/api/client.ts` | `authFetch`, `api` | `/api/v1` client with `credentials: 'include'` & `X-XSRF-TOKEN` | `23d14c8` | Researcher | `VERIFIED` |
| `frontend/src/hooks/useExecutionStream.ts` | `useExecutionStream` | Native WebSocket STOMP (`/ws/executions`) + HTTP fallback | `23d14c8` | Researcher | `VERIFIED` |
| `extension/src/background/service-worker.ts` | MV3 service worker | Origin-validated pairing & tab session routing | `23d14c8` | Researcher | `VERIFIED` |
| `extension/src/content/locator-engine.ts` | Locator Engine | 8-strategy canonical locator generator | `23d14c8` | Researcher | `VERIFIED` |
| `docker/docker-compose.yml` | `openautomate` | 19-service, 9-network, 10-volume production topology | `23d14c8` | Researcher | `VERIFIED` |
| `docker/nginx/conf.d/default.conf` | Nginx vhost | TLS, SPA fallback, `/api/` & `/ws/` proxy, `auth_request` | `23d14c8` | Researcher | `VERIFIED` |
