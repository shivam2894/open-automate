# STAGE-9 — Observability Repository Investigation

## 1. Repository & Skill Verification
- **Repository:** `/Users/shivam/Desktop/open-automate`
- **Branch:** `conditional_execution`
- **HEAD SHA:** `23d14c8727fa0b3611dfa4efe021241befb4f086`
- **Frontend Skill Check (Section 3):**
  - `emil-design-eng`: Installed (`/Users/shivam/.agents/skills/emil-design-eng/SKILL.md`)
  - `reactbits`: Installed (`/Users/shivam/.gemini/config/skills/reactbits/SKILL.md`)
  - `ui-ux-pro-max`: Installed (`/Users/shivam/Desktop/open-automate/.agents/skills/ui-ux-pro-max/SKILL.md`)
  - `ui-constructor`: **NOT INSTALLED** (checked `~/.agents/skills`, `~/.gemini/config/skills`, `~/.gemini/antigravity/builtin/skills`, `.agents/skills`).
  - Per Section 3 rules, Phase A repository investigation and documentation were completed, and **frontend/UI implementation (Phase B/C) was stopped** pending skill availability or user authorization.

## 2. Verified Inventory Summary
- **Telemetry Ingestion Paths:**
  1. **Prometheus Direct Scrape (`docker/observability/prometheus/prometheus.yml`, 15s interval):** `openautomate-control-plane` (`:8081/actuator/prometheus`), `openautomate-rabbitmq` (`:15692/metrics/per-object`), `openautomate-postgres-exporter` (`:9187`), `openautomate-redis-cache-exporter` (`:9121`), `openautomate-redis-state-exporter` (`:9121`), `openautomate-alloy` (`:12345`), and `openautomate-node-exporter` (`:9100`, host-level).
  2. **OTLP / Grafana Alloy Pipeline (`docker/observability/alloy/config.alloy`):** Receives OTLP gRPC `:4317` / HTTP `:4318` → tail-sampled traces (`openautomate_sampler`) → **Tempo** (`:4317`); OTLP logs (`loki_hints` → `loki.process`) → **Loki** (`:3100`).
- **Grafana Dashboards:** **14** provisioned dashboards (`01-platform-executive-slo.json` through `14-tenant-concurrency-quotas.json`, `244` non-row panels, `32` row panels) in `docker/observability/grafana/dashboards/`.
- **Prometheus Rules:** **27** recording rules (`docker/observability/prometheus/rules/recording_rules.yml`) and **20** alert rules (`docker/observability/prometheus/rules/alert_rules.yml`, 11 CRITICAL, 9 WARNING) routed to `openautomate-alertmanager:9093` → `/api/v1/incidents/webhook`.
- **Logging:** Control Plane uses Log4j2 (`log4j2-spring.xml`, 16 `RollingFile` JSON appenders + `ConsoleAppender` + `OpenAutomateOtlpLogAppender`); Worker uses Logback (`logback-spring.xml`, `STDOUT_JSON` + `WorkerOtlpLogAppender`). No Promtail or ELK stack exists.

## 3. Major Instrumentation & Pipeline Gaps Discovered
1. **Worker Metrics Not Exported:** `openautomate_worker_telemetry_drops_total` is registered on `SimpleMeterRegistry` in `WorkerTelemetryExportService` / `InstrumentedDiscardOldestPolicy`, but Worker has `WebApplicationType.NONE`, no Actuator/Prometheus registry, and no OTLP metrics exporter.
2. **Broken Distributed Trace Context Propagation:** No `W3CTraceContextPropagator` / `traceparent` extraction in `OtlpTelemetryConfiguration`; `ExecutionAssignmentPackage` carries no `traceparent`; `CloudEventsEnvelope.traceparent` has zero callers; Worker `worker.execution` spans are created retroactively after completion as disconnected root traces.
3. **Zero MDC Population in Worker:** `WorkerOtlpTelemetryConfiguration` and `logback-spring.xml` read `trace_id`, `span_id`, `executionId`, and `correlationId` from MDC, but no code in `worker/src/main/java/` calls `MDC.put(...)` or `ThreadContext.put(...)`.
4. **Log Redaction Gap:** `openautomate-log-template.json`, `log4j2-spring.xml`, `OtlpTelemetryConfiguration.formatJsonLogBody`, `WorkerOtlpTelemetryConfiguration.buildJsonBody`, and `alloy/config.alloy` contain zero secret/token redaction converters (contradicting `migration/PHASE-07-OBSERVABILITY-FOUNDATION.md:865-867`).
5. **Canonical Compose Missing Host Exporters & Scheduler Units:** `docker/docker-compose.yml` does not include `node-exporter` or `cadvisor`, and no systemd `.timer`/service unit exists in `deployment/` to schedule `publish-host-inventory.sh` or run `node_exporter` on the host.
6. **Dashboard/Rule Metrics Without Java Emitters:** `openautomate_outbox_*`, `openautomate_inbox_consumed_events_total`, `openautomate_artifact_*`, `openautomate_storage_authority_up`, `openautomate_inventory_*`, `openautomate_project_quota_*`, `openautomate_dlq_archive_count`, `openautomate_dlq_replay_total`, and `openautomate_worker_container_memory_*` are referenced in dashboards/alerts; host-textfile-sourced metrics depend on `publish-host-inventory.sh` on AlmaLinux rather than Java Micrometer emitters.
