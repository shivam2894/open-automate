# Observability Metrics & Dashboard Catalog (Phase 9)

This catalog documents the invocation-centric Micrometer / Prometheus metrics, bounded tag schema, Prometheus rules, Grafana dashboards, and Docker/deployment synchronization implemented in **Phase 9**.

---

## 1. Emitted Micrometer Metrics (`PlaywrightStepMetricsService`)

All metrics below are registered on startup (`@PostConstruct initialize()`) and emitted consistently by **both** Local Control Plane execution (`ExecutionService`) and Grid Worker telemetry ingestion (`ExecutionDispatchService`, guarded by `persistedChange && status.isTerminal()` to prevent double-counting).

| Metric Name | Type | Bounded Tags | Meaning |
|---|---|---|---|
| `openautomate_invocation_executions_total` | Counter | `node_type`, `action_or_node`, `status`, `skip_reason` | Cumulative count of terminal invocation nodes executed. |
| `openautomate_invocation_duration_seconds` | Timer (Histogram) | `node_type`, `action_or_node`, `status` | Execution duration of individual invocation nodes with SLA buckets (`50ms`–`30s`). |
| `openautomate_condition_evaluations_total` | Counter | `outcome` (`TRUE`, `FALSE`, `EVALUATION_ERROR`, `UNKNOWN`) | Conditional node evaluation outcomes and evaluation errors. |
| `openautomate_retry_outcomes_total` | Counter | `status`, `attempt_bucket` (`1`, `2`, `3_PLUS`) | Retry block outcomes bucketed by attempt count. |
| `openautomate_loop_outcomes_total` | Counter | `status`, `iteration_bucket` (`0`, `1_5`, `6_20`, `21_PLUS`) | Loop block outcomes bucketed by iteration count. |
| `openautomate_step_executions_total` | Counter | `action`, `status` | Legacy-compatible step counter (`action` uses `ActionType` for `ACTION` nodes or `NodeType` for container nodes — never fabricated). |
| `openautomate_step_duration_seconds` | Timer (Histogram) | `action`, `status` | Legacy-compatible step duration timer. |
| `openautomate_locator_strategy_attempts_total` | Counter | `strategy`, `outcome` (`MATCHED`, `FALLBACK_MATCHED`, `FAILED`, `TIMEOUT`, `ERROR`) | Smart locator cascade attempts partitioned by strategy and outcome. |
| `openautomate_executions_active` | Gauge | — | Count of active browser executions (`RUNNING`, `DISPATCHED`, `CANCELLING`). |
| `openautomate_dispatch_queue_depth` | Gauge | — | Depth of `execution_dispatch_queue` (`QUEUED`, `RETRY_PENDING`). |
| `openautomate_execution_terminal_outcomes_total` | Counter | `status` | Monotonic counter of completed terminal executions (backing `ExecutionHighFailureRate` alert). |
| `openautomate_dlq_archival_failures_total` | Counter | — | Monotonic counter of DLQ archival failures in `OutboxInboxPersistenceService`. |
| `openautomate_quota_starvation_total` | Counter | `reason` (`PROJECT_QUOTA_EXCEEDED`, `PROJECT_PERMIT_TIMEOUT`, `GLOBAL_PERMIT_TIMEOUT`) | Monotonic counter of concurrency quota/permit exhaustion events (`CanonicalExecutionCoordinationService`, `OpenAutomateConcurrencyGatekeeper`). |
| `openautomate_quota_reconciliation_drift_total` | Counter | — | Monotonic counter incremented by `ConcurrencyReservationService.reconcileProjectQuotas()` when `updated > 0` drifted quota rows are repaired. |
| `openautomate_suite_executions_total` / `count`, `openautomate_executions_total` / `count`, `openautomate_suite_schedules_*` | Gauge | `status` | Authoritative Control Plane DB snapshots in `PlatformExecutionMetricsService` (single source; duplicates removed from `publish-host-inventory.sh`). |

### Bounded Tag Definitions & Cardinality Controls

- **`node_type`**: `NodeType` enum (`ACTION`, `CONDITIONAL`, `VARIABLE`, `WAIT`, `RETRY`, `TRY_CATCH`, `LOOP`, `LOOP_CONTROL`, `CALL_COMPONENT`).
- **`action_or_node`**: `ActionType.name()` when `node_type == ACTION` and `action != null`, otherwise `node_type`.
- **`status`**: `StepExecutionStatus.name()` (`PASSED`, `FAILED`, `ERROR`, `SKIPPED`, `CANCELLED`).
- **`skip_reason`**: normalized bounded set (`NONE`, `BRANCH_NOT_TAKEN`, `CONDITION_ERROR`, `CANCELLED`, `LOOP_BREAK`, `OTHER`).
- **Forbidden High-Cardinality Tags**: `executionId`, `invocationId`, `testCaseId`, `projectId`, `workerId`, `executionPath`, raw error messages, and URLs are **never** emitted as Micrometer tags.

### `BRANCH_NOT_TAKEN` & Status Semantics

- Non-selected conditional branches are recorded with `status="SKIPPED"` and `skip_reason="BRANCH_NOT_TAKEN"`.
- Dashboard pass-rate and failure-rate PromQL expressions filter `{skip_reason!="BRANCH_NOT_TAKEN"}` so non-taken branches never distort pass rates or trigger false failure alerts.

---

## 2. Reconciled Grafana Dashboards

Synchronized between `docker/observability/grafana/dashboards/` and `deployment/observability/grafana/dashboards/`:

- **`01-platform-executive-slo.json`**:
  - Panel 12 (`Execution Throughput & Outcomes`) & Panel 13 (`Quality Gate Test Suite Pass Rate (1h)`) updated to `openautomate_invocation_executions_total{skip_reason!="BRANCH_NOT_TAKEN"}`.
- **`04-postgres-engine.json`**:
  - Audited; all HikariCP (`hikaricp_connections_*`) and PostgreSQL (`pg_stat_database_*`, `pg_database_size_bytes`) panels remain valid against the canonical `V1` schema.
- **`07-playwright-automation-steps.json`**:
  - Panel 2 (`Step Execution Pass Rate`) updated to exclude `BRANCH_NOT_TAKEN`.
  - Added Panels `101`–`105`: Conditional Branch Evaluations, Condition Evaluation Errors, Retry Outcomes by Attempt Bucket, Loop Outcomes by Iteration Bucket, and Invocation Breakdown by Node Type, Status & Skip Reason.
- **`13-suite-reliability-analytics.json`**:
  - Removed misleading hardcoded fallback vectors (`vector(345)`, `vector(4.02)`, `vector(298)`, `vector(6)`).
  - Updated Panels 3, 4, 7, 9, 10, 13 to `openautomate_invocation_executions_total{skip_reason!="BRANCH_NOT_TAKEN"}`.
  - Fixed Panel 11 (`Smart Locator Strategy Match Rate`) from invalid `{status="PASSED"}` to `{outcome=~"MATCHED|FALLBACK_MATCHED"}`.
  - *Note*: Suite-level counters (`openautomate_suite_executions_total`, `openautomate_executions_total`, `openautomate_suite_schedules_*`) in Panels 1, 2, 6, 7, 12 remain outside `PlaywrightStepMetricsService` and fall back to `0` when no suite execution metric emitter is active.

---

## 3. Provisioning, Rules & Synchronization

- **Provisioning**: `docker/observability/grafana/provisioning/` and `deployment/observability/grafana/provisioning/`
- **Prometheus Rules**:
  - `docker/observability/prometheus/rules/alert_rules.yml` & `recording_rules.yml`
  - `deployment/observability/prometheus/alert_rules.yml` & `recording_rules.yml`
- **Sync Check**: `diff -u` confirms `01`, `04`, `07`, `13` dashboards and `alert_rules.yml` / `recording_rules.yml` are identical across `docker/observability/` and `deployment/observability/`.

---

## 4. Validation & Known Limitations

- **Automated Validation**: `PlaywrightStepMetricsServiceTest` and `ObservabilityConsistencyTest` verify `@PostConstruct` null-`action` safety, bounded tags, live/startup parity, JSON/YAML parsing, non-duplicate panel IDs, docker/deployment sync, and PromQL-to-Micrometer metric-name consistency.
- **`promtool`**: Not installed in the local macOS environment (`promtool: not installed`).
- **Live AlmaLinux Grafana VM**: External VM inspection was not performed in this local workspace session and remains pending external verification.
