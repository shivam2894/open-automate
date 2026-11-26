# OpenAutomate — Application-Wide Observability, Telemetry & Metrics Integrity Audit Report

**Branch**: `conditional_execution`  
**HEAD**: `93c6e788ff95f7f6e9306267ae5837f6e9e39168d`

---

## A. Executive Disposition

**`OBSERVABILITY AUDIT — PASS WITH QUALIFICATIONS`**

All application-level execution, suite, invocation, dispatch-queue, and DLQ-archival metric emitters have been reconciled in-process on the Control Plane, Prometheus recording/alerting rules pass `promtool check rules`, and all 14 Grafana dashboards have been inventoried and synchronized across `docker/observability/` and `deployment/observability/`. Qualifications remain for host-level `publish-host-inventory.sh` placeholder counters (`openautomate_quota_starvation_total`, `openautomate_quota_reconciliation_drift_total`) and external runtime stack scraping.

---

## B. Complete Canonical Metric Inventory & Emitter Coverage Matrix

### 1. Control Plane Micrometer Metrics (`/actuator/prometheus`)

| Metric Name | Type | Owning Component / Emitter | Tags / Labels | Consumers | Status |
|---|---|---|---|---|---|
| `openautomate_invocation_executions_total` | Counter | `PlaywrightStepMetricsService` (`ExecutionService`, `ExecutionDispatchService`, `@PostConstruct`) | `node_type`, `action_or_node`, `status`, `skip_reason` | Dashboards 01, 07, 13 | **Verified** |
| `openautomate_invocation_duration_seconds` | Timer | `PlaywrightStepMetricsService` | `node_type`, `action_or_node`, `status` | Prometheus / Dashboards | **Verified** |
| `openautomate_condition_evaluations_total` | Counter | `PlaywrightStepMetricsService` | `outcome` (`TRUE`, `FALSE`, `EVALUATION_ERROR`, `UNKNOWN`) | Dashboard 07 (#101, #102) | **Verified** |
| `openautomate_retry_outcomes_total` | Counter | `PlaywrightStepMetricsService` | `status`, `attempt_bucket` (`1`, `2`, `3_PLUS`) | Dashboard 07 (#103) | **Verified** |
| `openautomate_loop_outcomes_total` | Counter | `PlaywrightStepMetricsService` | `status`, `iteration_bucket` (`0`, `1_5`, `6_20`, `21_PLUS`) | Dashboard 07 (#104) | **Verified** |
| `openautomate_step_executions_total` | Counter | `PlaywrightStepMetricsService` | `action`, `status` | Dashboard 13 | **Verified** |
| `openautomate_step_duration_seconds` | Timer | `PlaywrightStepMetricsService` | `action`, `status` | Dashboards 07, 13 | **Verified** |
| `openautomate_locator_strategy_attempts_total` | Counter | `PlaywrightStepMetricsService` | `strategy`, `outcome` | Dashboards 07, 13 | **Verified** |
| `openautomate_executions_active` | Gauge | `PlatformExecutionMetricsService` (added in audit) | — | Dashboard 03 (#4, #5, #10) | **Verified (Remediated)** |
| `openautomate_dispatch_queue_depth` | Gauge | `PlatformExecutionMetricsService` (added in audit) | — | `alert_rules.yml` (`ExecutionQueueBacklog`) | **Verified (Remediated)** |
| `openautomate_execution_terminal_outcomes_total` | Counter | `PlatformExecutionMetricsService` (`ExecutionService`, `ExecutionDispatchService`) | `status` | `alert_rules.yml` (`ExecutionHighFailureRate`) | **Verified (Remediated)** |
| `openautomate_dlq_archival_failures_total` | Counter | `PlatformExecutionMetricsService` (`OutboxInboxPersistenceService`) | — | `alert_rules.yml` (`DLQArchivalFailure`) | **Verified (Remediated)** |
| `openautomate_suite_executions_total` | Gauge | `PlatformExecutionMetricsService` + `publish-host-inventory.sh` | `status` (`PASSED`, `FAILED`, `ERROR`, `RUNNING`, `CANCELLED`) | Dashboard 13 (#1, #6, #7) | **Verified (Remediated)** |
| `openautomate_suite_executions_count` | Gauge | `PlatformExecutionMetricsService` + `publish-host-inventory.sh` | — | Dashboard 13 (#1, #2) | **Verified (Remediated)** |
| `openautomate_executions_total` | Gauge | `PlatformExecutionMetricsService` + `publish-host-inventory.sh` | `status` | Dashboard 13 (#6, #7) | **Verified (Remediated)** |
| `openautomate_executions_count` | Gauge | `PlatformExecutionMetricsService` + `publish-host-inventory.sh` | — | Dashboard 13 (#2) | **Verified (Remediated)** |
| `openautomate_suite_schedules_total_count` / `active_count` | Gauge | `PlatformExecutionMetricsService` + `publish-host-inventory.sh` | — | Dashboard 13 (#12) | **Verified (Remediated)** |
| `openautomate_worker_available`, `openautomate_worker_last_heartbeat_seconds`, `openautomate_worker_registry_status`, `openautomate_worker_grid_*` | Gauge | `WorkerGridMetricsService` | `worker_id`, `status` | Dashboards 01, 03, 14; `recording_rules.yml`; `alert_rules.yml` | **Verified** |
| `openautomate_grid_recovery_*` (8 meters) | Counter / Timer | `GridExecutionRecoveryService` | — | Dashboard 03 (#6, #13) | **Verified** |
| `jvm_threads_virtual_carrier_*` (4 gauges) | Gauge | `VirtualThreadMetricsConfiguration` | — | Dashboard 02 | **Verified** |

### 2. Worker Micrometer Metrics

| Metric Name | Type | Emitter | Tags | Status |
|---|---|---|---|---|
| `openautomate_worker_telemetry_drops_total` | Counter | `InstrumentedDiscardOldestPolicy`, `WorkerTelemetryExportService` | `reason` (`queue_full`, `shutdown_rejected`, `drain_timeout`) | **Verified** |

### 3. Host Inventory Textfile Collector (`deployment/observability/inventory/publish-host-inventory.sh`)

| Metric Group | Source | Consumers | Status |
|---|---|---|---|
| `openautomate_inventory_*` | `/etc/openautomate/inventory.json` | Dashboard 10, `recording_rules.yml` | **External (AlmaLinux host)** |
| `openautomate_storage_authority_up`, `openautomate_artifact_*` | `/data/open-automate/artifacts` | Dashboards 01, 08; `alert_rules.yml` | **External (AlmaLinux host)** |
| `openautomate_worker_container_memory_*` | cgroup v2 (`memory.current`/`memory.max`) | Dashboard 03 (#11, #12, #14) | **External (AlmaLinux host)** |
| `openautomate_project_quota_limit`, `allocated` | PostgreSQL `project_concurrency_quotas` | Dashboard 14 | **External (AlmaLinux host)** |
| `openautomate_outbox_*`, `openautomate_dlq_*`, `openautomate_inbox_*` | PostgreSQL `transactional_outbox`, `dlq_archive_records`, `inbox_consumed_events` | Dashboard 06, `alert_rules.yml` | **External (AlmaLinux host)** |
| `openautomate_quota_starvation_total`, `openautomate_quota_reconciliation_drift_total` | Hardcoded `0` in `publish-host-inventory.sh` | Dashboard 14 (#5, #6, #11, #12) | **Qualification (Static 0 placeholder)** |

---

## C. Dashboard Inventory Summary (All 14 Dashboards)

All 14 dashboards under `docker/observability/grafana/dashboards/` and `deployment/observability/grafana/dashboards/` were audited:
- **01 (`01-platform-executive-slo.json`)**: Reconciled to `openautomate_invocation_executions_total{skip_reason!="BRANCH_NOT_TAKEN"}` (Panels 12, 13); SLO recording rules verified via `promtool`.
- **02 (`02-control-plane-jvm.json`)**: Standard Spring Boot JVM / Micrometer / Virtual Thread metrics — valid.
- **03 (`03-worker-grid-fleet.json`)**: Previously broken `openautomate_executions_active` (Panels 4, 5, 10) now emitted by `PlatformExecutionMetricsService`; `openautomate_grid_recovery_*` and `openautomate_worker_*` verified.
- **04 (`04-postgres-engine.json`)**: Standard HikariCP and `pg_stat_database_*` metrics — valid.
- **05 (`05-rabbitmq-dispatch-queues.json`)**: RabbitMQ `/metrics/per-object` + `recording_rules.yml` `queue_type` relabeling — valid.
- **06 (`06-transactional-outbox-dlq.json`)**: Outbox/DLQ/Inbox metrics from `publish-host-inventory.sh` — valid in AlmaLinux deployment.
- **07 (`07-playwright-automation-steps.json`)**: Reconciled with invocation-centric metrics + Panels 101–105 (conditions, errors, retries, loops, node/skip breakdown) — valid.
- **08 (`08-storage-authority-artifacts.json`)**: Storage authority filesystem metrics from `publish-host-inventory.sh` — external host dependency.
- **09 (`09-redis-cache-state.json`)**: `redis-cache` / `redis-state` exporter metrics — valid.
- **10 (`10-host-container-infra.json`)**: `node_exporter` + `openautomate_inventory_*` — external host dependency.
- **11 (`11-loki-logs-search.json`)** & **12 (`12-tempo-traces.json`)**: Loki / Tempo datasource dashboards.
- **13 (`13-suite-reliability-analytics.json`)**: Reconciled — removed misleading `or vector(100)` on Panel 1, switched to `max(...)` aggregation to prevent cross-job double-counting, backed by `PlatformExecutionMetricsService` + `PlaywrightStepMetricsService`.
- **14 (`14-tenant-concurrency-quotas.json`)**: Removed misleading `or vector(3)` fallback on Panel 4 (`or vector(0)`).

---

## D. Findings & Remediation

1. **Missing Control-Plane Emitters (`openautomate_executions_active`, `openautomate_dispatch_queue_depth`, `openautomate_dlq_archival_failures_total`) & AlmaLinux-only Suite Metrics**:
   - **Root Cause**: No Java service registered active execution counts, dispatch queue depth, DLQ archival failure counters, or suite/execution gauges in Micrometer.
   - **Remediation**: Implemented `PlatformExecutionMetricsService` and wired terminal hooks in `ExecutionService`, `ExecutionDispatchService`, and `OutboxInboxPersistenceService`.
   - **Verification**: `PlatformExecutionMetricsServiceTest` (2/2 passed) & `ObservabilityConsistencyTest` (2/2 passed).
2. **`alert_rules.yml` `ExecutionHighFailureRate` Gauge-Rate Defect**:
   - **Root Cause**: Alert 11 applied `rate()` to the `openautomate_executions_total` gauge snapshot instead of a monotonic counter.
   - **Remediation**: Added monotonic counter `openautomate_execution_terminal_outcomes_total{status}` and updated Alert 11 in both `docker/observability/prometheus/rules/alert_rules.yml` and `deployment/observability/prometheus/alert_rules.yml`.
   - **Verification**: `promtool check rules` via `prom/prometheus:latest` passed (27 recording rules, 20 alert rules).
3. **Dashboard 13 & 14 Misleading Fallback Vectors & Missing `CANCELLED` Status**:
   - **Root Cause**: Dashboard 13 Panel 1 had `or vector(100)` (displaying 100% pass rate with 0 runs); Dashboard 14 Panel 4 had `or vector(3)`; `publish-host-inventory.sh` omitted `CANCELLED` and counted child data-driven rows in `EXEC_STATS`.
   - **Remediation**: Updated Dashboard 13, Dashboard 14, synced to `deployment/observability/`, and updated `publish-host-inventory.sh` SQL queries (`WHERE parent_execution_id IS NULL` + `CANCELLED`).

---

## E. Test & Validation Evidence

| Check / Command | Scope | Exit Code | Result |
|---|---|---|---|
| `mvn -pl backend test -Dtest="PlaywrightStepMetricsServiceTest,PlatformExecutionMetricsServiceTest,ObservabilityConsistencyTest"` | Unit + metric registration + dashboard JSON/metric consistency + YAML rule parsing | `0` | **6 passed, 0 failed, 0 skipped** (20.75 s) |
| `docker run --rm --entrypoint promtool -v .../rules:/rules:ro prom/prometheus:latest check rules /rules/recording_rules.yml /rules/alert_rules.yml` | Official Prometheus `promtool` validation on both `docker/` and `deployment/` rule sets | `0` | **27 recording rules + 20 alert rules valid** |
| `diff -u` on Dashboards 13, 14 & `alert_rules.yml` | Docker vs deployment sync | `0` | **0 differences** |

---

## F. Remaining Gaps & Operational Assessment

- **Remaining Gaps**:
  1. `openautomate_quota_starvation_total` and `openautomate_quota_reconciliation_drift_total` in `publish-host-inventory.sh` remain static `0` placeholders until backed by persistent quota-rejection/drift counters.
  2. Live scrape of a full multi-container Prometheus + Grafana + Postgres + RabbitMQ stack was not booted end-to-end in this session (`promtool` rule validation and unit/consistency suites ran cleanly).
- **Operational Trust Assessment**:
  - **Execution & Step/Invocation Analytics**: Trusted (`PlaywrightStepMetricsService` + `PlatformExecutionMetricsService`, `BRANCH_NOT_TAKEN` excluded from failure/pass-rate distortion).
  - **Suite-Level Reliability Analytics**: Trusted (in-process `PlatformExecutionMetricsService` + `publish-host-inventory.sh`, `max(...)` aggregation).
  - **Worker Health & Grid Recovery**: Trusted (`WorkerGridMetricsService` + `GridExecutionRecoveryService`).
  - **Queue & Alerting Rules**: Trusted for `ExecutionQueueBacklog`, `ExecutionHighFailureRate`, `DLQArchivalFailure` (validated via `promtool`).
  - **Quota Starvation / Drift Panels (Dashboard 14 #5, #6, #11, #12)**: Qualified (static `0` in `publish-host-inventory.sh`).

---

## G. Final Qualification Closure

**Closure Disposition**: **`OBSERVABILITY QUALIFICATIONS — CLOSED WITH EXTERNAL LIMITATIONS`**

### 1. Qualification A — Real Quota Starvation & Reconciliation Drift Telemetry
- **Root Cause**: `publish-host-inventory.sh` emitted hardcoded `0` placeholders for `openautomate_quota_starvation_total` and `openautomate_quota_reconciliation_drift_total`.
- **Remediation**:
  - Added monotonic counters `openautomate_quota_starvation_total{reason}` (`PROJECT_QUOTA_EXCEEDED`, `PROJECT_PERMIT_TIMEOUT`, `GLOBAL_PERMIT_TIMEOUT`) and `openautomate_quota_reconciliation_drift_total` in `PlatformExecutionMetricsService`.
  - Wired `CanonicalExecutionCoordinationService` (project quota exhaustion), `OpenAutomateConcurrencyGatekeeper` (project/global permit timeouts), and `ConcurrencyReservationService.reconcileProjectQuotas()` (increments only when `updated > 0` drifted rows are repaired).
  - Removed static `0` placeholders from `publish-host-inventory.sh` and updated Dashboard 14 Panels `#5`, `#6`, `#11`, `#12` to use bounded labels without `project_id`.
- **Regression Tests**: `ConcurrencyQuotaMetricsTest` (2/2 passed) & `PlatformExecutionMetricsServiceTest` (2/2 passed).

### 2. Qualification B — Single-Source Suite & Execution Metric Reconciliation
- **Root Cause**: `publish-host-inventory.sh` and `PlatformExecutionMetricsService` both emitted `openautomate_suite_executions_*`, `openautomate_executions_*`, and `openautomate_suite_schedules_*`, requiring `max(...)` masking in Dashboard 13.
- **Remediation**: Removed duplicate `SUITE_STATS`, `EXEC_STATS`, and `SCHED_STATS` from `publish-host-inventory.sh`, making `PlatformExecutionMetricsService` (`/actuator/prometheus`) the sole authoritative emitter, and updated Dashboard 13 to use `sum(...)` directly.

### 3. Qualification C — Missing-Data Semantics Across Dashboards
- **Remediation**: Removed misleading `or vector(0)` fallbacks from primary operational gauges/counters in Dashboards `03` (`#4`, `#5`, `#6`, `#10`), `13` (`#2`, `#3`, `#6`, `#12`, `#13`), and `14` (`#2`, `#3`, `#4`, `#5`, `#6`, `#11`, `#12`) so missing emitters render **No Data** instead of a fake healthy `0`. Retained legitimate arithmetic zero-fills in `01#7`, `01#13`, and `13#11`.

### 4. Qualification D — Live Docker Prometheus & Grafana Verification
- **Prometheus (`prom/prometheus:latest`)**: `promtool check rules` passed on both `docker/` and `deployment/` rule sets (`27` recording rules + `20` alert rules); live Prometheus container loaded `2` groups / `47` rules and evaluated `8/8` representative PromQL queries from Dashboards `01`, `03`, `07`, `13`, `14` with `status: "success"`.
- **Grafana (`grafana/grafana:latest`)**: Live Grafana container provisioned all **14 dashboards** from `docker/observability/grafana/provisioning/` + `dashboards/` (`/etc/grafana/dashboards`).
- **Closure Test Run**: `mvn -pl backend test -Dtest="PlaywrightStepMetricsServiceTest,PlatformExecutionMetricsServiceTest,ConcurrencyQuotaMetricsTest,ObservabilityConsistencyTest"` -> **9 passed, 0 failed, 0 skipped** (14.18 s).
- **Remaining External Limitation**: AlmaLinux host-only textfile collector metrics (`openautomate_inventory_*`, `openautomate_storage_authority_up`, `openautomate_worker_container_memory_*`, `openautomate_project_quota_*`, `openautomate_outbox_*`, `openautomate_dlq_*`, `openautomate_inbox_*`) require the AlmaLinux systemd host environment and were not booted on macOS.
