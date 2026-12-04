# STAGE-9 — Metrics and Instrumentation Inventory

## 1. Dependencies & Configuration
- **`backend/pom.xml`:** `spring-boot-starter-actuator` (L54–63), `micrometer-registry-prometheus` (L64–67), `micrometer-java21` (L68–71), `opentelemetry-api`, `opentelemetry-sdk`, `opentelemetry-exporter-otlp` (L72–83). No `micrometer-tracing*`.
- **`worker/pom.xml`:** `micrometer-core` (L71–74), `opentelemetry-api`, `opentelemetry-sdk`, `opentelemetry-sdk-trace`, `opentelemetry-exporter-otlp` (L75–90). No `spring-boot-starter-actuator` or `micrometer-registry-prometheus`.
- **`execution-core/pom.xml`:** Zero Micrometer/OTel dependencies.
- **`backend/src/main/resources/application.properties` (L71–76):** Exposes `health,info,metrics,prometheus` on `management.server.port=${MANAGEMENT_SERVER_PORT:8081}` with `management.prometheus.metrics.export.enabled=true`.

## 2. Implemented Application Metric Emitters

### A. `VirtualThreadMetricsConfiguration` (`backend/.../config/observability/VirtualThreadMetricsConfiguration.java`)
- `jvm_threads_virtual_carrier_pool_size` (Gauge)
- `jvm_threads_virtual_carrier_active` (Gauge)
- `jvm_threads_virtual_carrier_parallelism` (Gauge)
- `jvm_threads_virtual_carrier_queued` (Gauge)

### B. `PlatformExecutionMetricsService` (`backend/.../service/telemetry/PlatformExecutionMetricsService.java`)
- **15s JDBC-refreshed Gauges:** `openautomate_executions_active`, `openautomate_dispatch_queue_depth`, `openautomate_suite_executions_count`, `openautomate_executions_count`, `openautomate_suite_schedules_total_count`, `openautomate_suite_schedules_active_count`, `openautomate_suite_executions_total{status}`, `openautomate_executions_total{status}`.
- **Counters:** `openautomate_dlq_archival_failures_total`, `openautomate_quota_reconciliation_drift_total`, `openautomate_quota_starvation_total{reason}`, `openautomate_execution_terminal_outcomes_total{status}`.

### C. `PlaywrightStepMetricsService` (`backend/.../service/telemetry/PlaywrightStepMetricsService.java`)
- **Timers (percentile histogram + SLO buckets):** `openautomate_step_duration_seconds{action,status}`, `openautomate_invocation_duration_seconds{node_type,action_or_node,status}`.
- **Counters:** `openautomate_step_executions_total{action,status}`, `openautomate_locator_strategy_attempts_total{strategy,outcome}`, `openautomate_invocation_executions_total{node_type,action_or_node,status,skip_reason}`, `openautomate_condition_evaluations_total{outcome}`, `openautomate_retry_outcomes_total{status,attempt_bucket}`, `openautomate_loop_outcomes_total{status,iteration_bucket}`.

### D. `WorkerGridMetricsService` (`backend/.../service/grid/WorkerGridMetricsService.java`, 10s refresh)
- **Gauges:** `openautomate_worker_grid_registered_workers{status="ACTIVE"}`, `openautomate_worker_grid_desired_workers`, `openautomate_worker_grid_capacity_state`, `openautomate_worker_grid_registry_last_refresh_seconds`, `openautomate_worker_grid_healthy_workers`, `openautomate_worker_grid_missing_worker_series`, `openautomate_worker_available{worker_id}`, `openautomate_worker_last_heartbeat_seconds{worker_id,status="ACTIVE"}`, `openautomate_worker_registry_status{worker_id,status}`.

### E. `GridExecutionRecoveryService` (`backend/.../service/grid/GridExecutionRecoveryService.java:134-157`)
- **Counters:** `openautomate.grid.recovery.sweeps`, `openautomate.grid.recovery.expired_detected`, `openautomate.grid.recovery.requeued`, `openautomate.grid.recovery.dead_lettered`, `openautomate.grid.recovery.fenced`, `openautomate.grid.recovery.workers_offline`, `openautomate.grid.recovery.temp_artifacts_cleaned`.
- **Timer:** `openautomate.grid.recovery.sweep_duration`.

### F. Worker-Local Metrics (`worker/.../telemetry/`) — **NOT EXPORTED**
- `openautomate_worker_telemetry_drops_total{reason}` (`shutdown_drain_timeout`, `queue_full`, `shutdown_rejected`) registered on `SimpleMeterRegistry`; not exported to Prometheus or OTLP.

## 3. Instrumentation vs Dashboard/Rule Gaps
- **Implemented in Java, not in dashboards/rules:** `openautomate_worker_telemetry_drops_total`, `openautomate_condition_evaluations_total`, `openautomate_retry_outcomes_total`, `openautomate_loop_outcomes_total`, `openautomate_invocation_duration_seconds`.
- **Referenced in dashboards/rules, not in Java:** `openautomate_outbox_*`, `openautomate_inbox_consumed_events_total`, `openautomate_artifact_*`, `openautomate_storage_authority_up`, `openautomate_inventory_*`, `openautomate_project_quota_*`, `openautomate_dlq_archive_count`, `openautomate_dlq_replay_total`, `openautomate_worker_container_memory_*` (several are emitted by `deployment/observability/inventory/publish-host-inventory.sh` on AlmaLinux).
