# STAGE-9 — Health and Execution Observability

## 1. Health & Readiness Architecture
- **Control Plane Actuator:** `management.server.port=8081`, `probes.enabled=true`, `show-details=when-authorized` (`prod`). Zero custom `HealthIndicator` beans; relies on Spring Boot auto-configured DB, Redis, RabbitMQ, diskSpace, livenessState, and readinessState indicators.
- **`ActuatorHealthBridgeController`:** Exposes `GET /actuator/health`, `/readiness`, `/liveness` on port `8080`.
- **Nginx Edge (`default.conf`):** `/healthz` returns `200 ok`; `/actuator/health(/readiness|/liveness)?` proxies to Control Plane; all other `/actuator/` paths return `403`.
- **Docker Compose Healthchecks:** Control Plane checks `:8081/actuator/health/readiness`; Workers check freshness (`-mmin -1.0`) of `/tmp/worker-heartbeat.alive` written atomically by `WorkerLifecycleManager.touchHeartbeatFile()` only after acknowledged Control Plane heartbeats (`GridWorkerController.heartbeat`). `WorkerGridMetricsService` marks `openautomate_worker_available = 1` when status is in `{REGISTERED, ONLINE, BUSY}` and `lastHeartbeatAt <= 30s`.

## 2. Local vs Grid Execution Observability
- **Local Execution (`ExecutionService`):**
  - `CorrelationIdFilter` + `LoggingContext` set `correlationId`, `projectId`, `executionId`, `testCaseId` in Log4j2 `ThreadContext` and propagate via `LoggingContext.wrap(...)`.
  - `FlowTelemetrySink` publishes `STEP_PROGRESS` and `EXECUTION_COMPLETED` via `ExecutionPubSubBridge` → Redis State `openautomate:pubsub:execution:{id}` → STOMP `/topic/executions/{id}`.
  - `PlaywrightStepMetricsService` and `PlatformExecutionMetricsService` record step/invocation/terminal metrics.
  - **Gap:** Zero OTel `Tracer`/`Span` instrumentation inside `ExecutionService`.
- **Grid Execution (`ExecutionDispatchService` + `WorkerLifecycleManager` + `RemoteExecutionRunner`):**
  - Dispatch uses PostgreSQL `execution_dispatch_queue` + `FOR UPDATE SKIP LOCKED` polling (`POST /api/v1/grid/workers/{workerId}/assignments/poll`) — **not** RabbitMQ.
  - Progress (`POST .../progress`), artifacts (`POST .../artifacts`), and completion (`POST .../complete`) flow over HTTPS to Control Plane, which records `PlaywrightStepMetricsService`, `PlatformExecutionMetricsService`, and publishes `ExecutionPubSubBridge` events.
  - `GridExecutionRecoveryService` runs 10s/15s/60s sweeps emitting `openautomate.grid.recovery.*` metrics.
  - **Gaps:** No `traceparent` on `ExecutionAssignmentPackage` or `WorkerControlPlaneClient`; worker `worker.execution` spans are disconnected root traces; zero `MDC.put(...)` calls in `worker/src/main/java/`.
