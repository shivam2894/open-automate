# Stage 0 — Observability Baseline

**Authoritative Source:** `docs/conditional_execution/Observability-Audit-Report.md` § G (*Final Qualification Closure*) + `backend/src/main/java/com/openautomate/service/telemetry/` + `docker/observability/`

**Closure Disposition:** `OBSERVABILITY QUALIFICATIONS — CLOSED WITH EXTERNAL LIMITATIONS`

---

## 1. Telemetry Ingestion Paths (Separated)

1. **Direct Prometheus Scraping (`docker/observability/prometheus/prometheus.yml`, 15s interval)**:
   - `openautomate-control-plane` (`172.27.0.3:8081/actuator/prometheus`, `management-net`) — **authoritative source for JVM, HTTP, Hikari, execution, suite, schedule, step, and quota metrics**.
   - `openautomate-rabbitmq` (`172.25.0.8:15692/metrics/per-object`) with 7-rule `queue_type` relabeling.
   - `openautomate-postgres-exporter` (`:9187`), `openautomate-redis-cache-exporter` (`:9121`), `openautomate-redis-state-exporter` (`:9121`).
   - `openautomate-node-exporter` (`172.25.0.1:9100`, host + AlmaLinux textfile collector).
   - `openautomate-alloy` (`:12345`).
2. **OTLP / Alloy Pipeline (`docker/observability/alloy/config.alloy`)**:
   - Control Plane & Workers export OTLP (`4317` gRPC / `4318` HTTP) → **Alloy**:
     - **Traces**: Tail-sampled (`error-policy`, `test-failure-policy`, `worker-execution-policy`, `important-lifecycle-and-execution-policy`, `admin-ops-policy`, `latency-policy`, `execution-duration-policy`, 5% `probabilistic-policy`) → **Tempo** (`:4317`).
     - **Logs**: OTLP logs → **Loki** (`:3100`).
     - **Metrics**: OTLP / worker metrics → Prometheus remote-write (`/api/v1/write`).

---

## 2. Verified Application Metric Emitters

- **`PlatformExecutionMetricsService`** (`backend/.../service/telemetry/PlatformExecutionMetricsService.java`):
  - `openautomate_executions_active`, `openautomate_dispatch_queue_depth`, `openautomate_suite_executions_count`, `openautomate_executions_count`, `openautomate_suite_schedules_total_count`, `openautomate_suite_schedules_active_count`, `openautomate_suite_executions_total`, `openautomate_executions_total`.
  - **Quota Starvation & Drift (Closure § G.1)**:
    - `openautomate_quota_starvation_total{reason}` (`PROJECT_QUOTA_EXCEEDED`, `PROJECT_PERMIT_TIMEOUT`, `GLOBAL_PERMIT_TIMEOUT`) — wired to `CanonicalExecutionCoordinationService` & `OpenAutomateConcurrencyGatekeeper`.
    - `openautomate_quota_reconciliation_drift_total` — wired to `ConcurrencyReservationService.reconcileProjectQuotas()` (increments only when `updated > 0` drifted rows are repaired).
    - Verified by `ConcurrencyQuotaMetricsTest` (2/2) & `PlatformExecutionMetricsServiceTest` (2/2).
- **`PlaywrightStepMetricsService`**: `openautomate_step_duration_seconds`, `openautomate_locator_strategy_attempts_total`, `openautomate_step_executions_total`, plus Phase 9 invocation/condition/retry/loop series.
- **`WorkerGridMetricsService`**: `openautomate_worker_available`, `openautomate_worker_last_heartbeat_seconds`, `openautomate_worker_registry_status`, `openautomate_worker_grid_*`.

---

## 3. Prometheus Rules & 14 Grafana Dashboards

- **Recording Rules (`docker/observability/prometheus/rules/recording_rules.yml` & `deployment/...`)**: **27** recording rules across 19 families (`promtool check rules` passed).
- **Alert Rules (`docker/observability/prometheus/rules/alert_rules.yml` & `deployment/...`)**: **20** production alert rules (`promtool check rules` passed) routed to `openautomate-alertmanager:9093` → `/api/v1/incidents/webhook`.
- **14 Provisioned Grafana Dashboards (`docker/observability/grafana/dashboards/`)**:
  `01-platform-executive-slo.json` through `14-tenant-concurrency-quotas.json`.
  - **Closure § G.2**: Duplicate `SUITE_STATS`, `EXEC_STATS`, `SCHED_STATS` removed from `publish-host-inventory.sh`; Dashboard 13 uses `sum(...)` directly.
  - **Closure § G.3**: Misleading `or vector(0)` fallbacks removed from Dashboards `03`, `13`, and `14`; remaining `or vector(0)` in `13:732` and `14:119` are legitimate numerator zero-fills inside `/ clamp_min(..., 1) * 100`.

---

## 4. Host-Only Metrics & Verification Limitations

- **AlmaLinux Host Textfile Collector (`deployment/observability/inventory/publish-host-inventory.sh`)**:
  - Script, Prometheus rules, and Grafana dashboards exist and pass static validation (`promtool`).
  - Live host emission (`openautomate_inventory_*`, `openautomate_storage_authority_up`, `openautomate_worker_container_memory_*`, `openautomate_project_quota_*`, `openautomate_outbox_*`, `openautomate_dlq_*`, `openautomate_inbox_*`) **requires the AlmaLinux systemd host** and was not executed on macOS.
