# STAGE-9 — Telemetry Security and Reliability

## 1. Endpoint Exposure & Authorization
- `SecurityConfig.java:160-164,185`: `GET /actuator/health/**` and `/actuator/info` are `permitAll()`; `GET /actuator/prometheus` is `permitAll()` **only** on `managementServerPort` (`8081`, bound to isolated `management-net`); all other `/actuator/**` require `ROLE_ADMIN` or `ROLE_DEV_ADMIN`.
- `docker/nginx/conf.d/default.conf`:
  - `/api/v1/incidents/webhook` returns `403` externally (Alertmanager delivers internally over `notification-net`).
  - `/actuator/` (other than health/liveness/readiness) returns `403`.
  - `/grafana/` is protected by `auth_request /api/v1/auth/verify-dev-admin` and strips spoofed `X-Auth-User`, `X-Auth-Role`, `X-WEBAUTH-USER` headers.
  - Prometheus, Loki, Tempo, and Alertmanager have no Nginx ingress routes.

## 2. Log Redaction Gap (Still Open — Stage 7 Cross-Reference)
- `migration/PHASE-07-OBSERVABILITY-FOUNDATION.md:865-867` described a Log4j2 JSON sanitizing converter and Alloy `loki.process` regex scrubbing, but **source verification confirms neither is implemented**:
  - `openautomate-log-template.json`, `log4j2-spring.xml`, `OtlpTelemetryConfiguration.formatJsonLogBody`, `WorkerOtlpTelemetryConfiguration.buildJsonBody`, and `docker/observability/alloy/config.alloy` perform no secret/token redaction.
  - `LoggingContext.sanitizeCorrelationId()` only sanitizes `correlationId` against CRLF/log injection.

## 3. Exporter Failure & Backpressure Behavior
- Both `OtlpTelemetryConfiguration` and `WorkerOtlpTelemetryConfiguration` return `OpenTelemetry.noop()` when `OTEL_EXPORTER_OTLP_ENDPOINT` is blank.
- Configured OTLP HTTP exporters use `5s` timeouts, `2s` batch intervals, `256` max batch size, and `3s` shutdown flush.
- Worker trace export runs asynchronously via `WorkerTelemetryExportService` (`ArrayBlockingQueue(256)` + `InstrumentedDiscardOldestPolicy` + `10s` shutdown drain) so telemetry backpressure never blocks test execution.
