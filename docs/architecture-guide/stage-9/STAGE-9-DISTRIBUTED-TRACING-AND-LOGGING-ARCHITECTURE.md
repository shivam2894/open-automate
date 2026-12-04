# STAGE-9 — Distributed Tracing and Logging Architecture

## 1. Distributed Tracing Architecture
- **SDK:** Raw OpenTelemetry Java SDK (`OpenTelemetrySdk`, `SdkTracerProvider`, `OtlpHttpSpanExporter`) in `OtlpTelemetryConfiguration.java` (Control Plane) and `WorkerOtlpTelemetryConfiguration.java` (Worker). Micrometer Tracing is **not** used.
- **Activation & Fallback:** Enabled when `OTEL_EXPORTER_OTLP_ENDPOINT` is non-blank (`http://openautomate-alloy:4318` in `docker/docker-compose.yml`); otherwise cleanly returns `OpenTelemetry.noop()`.
- **Batching:** `BatchSpanProcessor` with `2s` schedule delay, `256` max batch size, `5s` exporter timeout, and `3s` `@PreDestroy` flush.
- **Control Plane Spans:**
  - `otlpHttpRequestTracingFilter` (`OncePerRequestFilter`, `@Order(Ordered.HIGHEST_PRECEDENCE + 10)`): creates `SpanKind.SERVER` span per HTTP request, sets `openautomate.retain=false` on `/actuator/health*` and `/healthz` unless HTTP >= 500 or exception, extracts `executionId` from URI into `openautomate.execution_id`, and sets SLF4J `MDC` `trace_id` / `span_id`.
  - `control-plane.startup` span on `ApplicationReadyEvent`.
- **Worker Spans:**
  - `worker.startup` span on `ApplicationReadyEvent`.
  - `WorkerTelemetryExportService.exportExecutionTraceAsync(...)` (called from `RemoteExecutionRunner.java:1152`) builds a root `worker.execution` (`SpanKind.CONSUMER`) span with child `worker.step.<ACTION>` spans on a bounded single-thread executor (`QUEUE_CAPACITY=256`, `InstrumentedDiscardOldestPolicy`). `ExecutionSpanBuffer.java` exists but has zero callers.
- **Trace Context Propagation Gaps:**
  - No `W3CTraceContextPropagator` / `traceparent` extraction on incoming HTTP requests.
  - `WorkerControlPlaneClient` does not inject `traceparent` or `X-Correlation-ID` headers.
  - `ExecutionAssignmentPackage` carries no `traceparent` or `traceId`.
  - `CloudEventsEnvelope.traceparent` has zero callers.
- **Collector & Storage:** Grafana Alloy (`docker/observability/alloy/config.alloy`) tail-samples via `openautomate_sampler` (errors, `execution.failed=true`, `openautomate-worker`, `openautomate.retain=true`, `openautomate-host-agent`/`admin-center`, latency >30s, execution duration >=30s, 5% probabilistic) → **Tempo** (`:4317`, `168h` retention, `service-graphs` & `span-metrics` remote-written to Prometheus with exemplars).

## 2. Centralized Logging Architecture
- **Control Plane (`backend/src/main/resources/log4j2-spring.xml`, 568 lines):**
  - `ConsoleAppender` (`PatternLayout` with `%X{correlationId}`) + **16 `RollingFile` appenders** (`application.log`, `api.log`, `auth.log`, `project-management.log`, `object-repository.log`, `test-authoring.log`, `execution.log`, `trace-viewer.log`, `web-spy.log`, `web-recorder.log`, `test-suites.log`, `data-manager.log`, `scheduler.log`, `concurrency.log`, `git-integration.log`, `admin-maintenance.log`) using `JsonTemplateLayout` (`openautomate-log-template.json`, `50MB` max file, `30d` / `2GB` cap).
  - `OpenAutomateOtlpLogAppender` attached programmatically to Log4j2 root logger (`INFO`) exporting JSON log bodies to `<OTLP>/v1/logs`.
  - `LoggingContext` (`ThreadContext`) manages `correlationId` (sanitized against CRLF, max 64 chars), `projectId`, `testCaseId`, `suiteId`, `executionId`, `nodeId`, `userId`, with `wrap(...)` for async propagation.
- **Worker (`worker/src/main/resources/logback-spring.xml`, 48 lines):**
  - `STDOUT_JSON` (`LoggingEventCompositeJsonEncoder`) + `WorkerOtlpLogAppender` exporting to `<OTLP>/v1/logs`.
  - **Gap:** Zero `MDC.put(...)` or `ThreadContext.put(...)` calls exist in `worker/src/main/java/`, so worker logs lack `executionId` and `correlationId`.
- **Docker, Collector, Storage & Visualization:**
  - All 19 Compose services use `json-file` (`50m` x `5`, `25m` x `3` for Redis exporters, `50m` x `3` for Portainer).
  - **Grafana Alloy (`v1.21.3`)** receives OTLP logs (`:4317`/`:4318`) → `loki_hints` → `otlp_enrich` → **Grafana Loki (`v3.2.0`, `:3100`, TSDB v13, 14d retention)** → **Grafana (`v11.3.0`)** (`11-loki-logs-search.json` + Tempo `trace_id` derivedFields). Neither Promtail nor ELK exists.
