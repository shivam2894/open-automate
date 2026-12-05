# Stage 15A — Performance Inventory

**Stage:** 15A — Performance, Load Testing & Scalability Explorer Discovery  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch / HEAD:** `conditional_execution` (`f2065a6e2a4119fdc85e46c37deca0b03d5ef075`)

---

## 1. Load & Performance Test Scripts Inventory (`load-tests/`)

Counting method: Direct filesystem inspection of `load-tests/` (`4` executable k6 scenario scripts + `2` shared JS modules + `1` macOS preflight bash script + `1` CA cert; `load-tests/results/` is empty).

| ID | File Path | Type | Executor / Stages / VUs | Thresholds | Env Vars & Auth | CI / Execution Status |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `perf-scenario-a` | `load-tests/scenario-a-api-load.js` (74 lines) | API Load & Latency | `stages`: 2m→25 VUs, 3m→100 VUs, 10m@100 VUs, 1m→0 (`16m` total, `0.5s` sleep) | `http_req_failed: rate<0.001`, `http_req_duration: p(95)<150, p(99)<400` | `OPENAUTOMATE_BASE_URL`, `OPENAUTOMATE_DEVADMIN_EMAIL`, `OPENAUTOMATE_DEVADMIN_PASSWORD`, `OPENAUTOMATE_INSECURE_TLS` (`authenticate()` via CSRF + session login) | **Exists & syntactically structured; NOT wired in `Jenkinsfile`; 0 retained run results** |
| `perf-scenario-b` | `load-tests/scenario-b-dispatch-burst.js` (91 lines) | Grid Dispatch Burst | `shared-iterations`: `10` VUs, `50` iterations, `maxDuration: 5m`; polls up to 15×2s (30s) | `http_req_failed: rate<0.02`, `http_req_duration: p(95)<500` | Same + `OPENAUTOMATE_PROJECT_ID`, `OPENAUTOMATE_TEST_CASE_ID` | **Exists; NOT wired in `Jenkinsfile`; 0 retained run results** |
| `perf-scenario-c` | `load-tests/scenario-c-suite-endurance.js` (54 lines) | Suite Soak / Endurance | `constant-vus`: `2` VUs for `10m`, `15s` sleep, `parallelWorkers: 2` | `http_req_failed: rate<0.05`, `http_req_duration: p(95)<1000` | Same + `OPENAUTOMATE_PROJECT_ID`, `OPENAUTOMATE_SUITE_ID` | **Exists; NOT wired in `Jenkinsfile`; 0 retained run results** |
| `perf-scenario-d` | `load-tests/scenario-d-stomp-fanout.js` (149 lines) | WebSocket / STOMP Fanout | `stages`: 1m→10, 2m→50, 5m@50, 1m→0 (`9m` total); holds WS 30s/iter | `ws_connecting: p(95)<1000`, `ws_stomp_delivery_latency: p(95)<250`, `stomp_errors_received: count<5` | Same + `OPENAUTOMATE_EXECUTION_ID` | **Exists; NOT wired in `Jenkinsfile`; 0 retained run results** |
| `perf-preflight` | `load-tests/preflight.sh` (124 lines) | macOS Preflight Gate | Sequential DNS (`dscacheutil`/`dig`), TCP 443 (`nc`), `/healthz`, `/actuator/health`, CSRF+login | Exit 0 on HTTP 200 | `OPENAUTOMATE_BASE_URL`, `OPENAUTOMATE_DEVADMIN_EMAIL`, `OPENAUTOMATE_DEVADMIN_PASSWORD`, `SSL_CERT_FILE` | **Exists; macOS-specific; manual execution only** |

Shared helper modules: `load-tests/common/config.js` (14 lines), `load-tests/common/auth.js` (78 lines).

---

## 2. Verified Performance Metrics Inventory (Source & Observability)

- **Custom Micrometer Metrics Declared in Java:** `42` metrics (`41` in `backend/src/main/java`, `1` in `worker/src/main/java`: `openautomate_worker_telemetry_drops_total`).
- **Virtual Thread Binders (`VirtualThreadMetricsConfiguration.java`):** `jvm_threads_virtual_carrier_active`, `jvm_threads_virtual_carrier_parallelism`, `jvm_threads_virtual_carrier_pool_size`, `jvm_threads_virtual_carrier_queued`.
- **Execution & Dispatch Metrics:** `openautomate_dispatch_queue_depth`, `openautomate_executions_active`, `openautomate_executions_total`, `openautomate_step_duration_seconds`, `openautomate_invocation_duration_seconds`, `openautomate_grid_recovery_sweep_duration`, `openautomate_quota_starvation_total`.
- **Prometheus Scrape Targets (`docker/observability/prometheus/prometheus.yml`):** `8` jobs (`prometheus`, `openautomate-control-plane`, `openautomate-rabbitmq`, `openautomate-postgres-exporter`, `redis-cache`, `redis-state`, `openautomate-alloy`, `openautomate-node-exporter`). Workers do **not** expose a direct Prometheus scrape endpoint.
- **Grafana Dashboards (`docker/observability/grafana/dashboards/`):** `14` dashboards (`01-platform-executive-slo.json` through `14-tenant-concurrency-quotas.json`).
- **Alert Rules (`docker/observability/prometheus/rules/alert_rules.yml`):** `20` total alerts, of which **13** directly monitor performance/saturation/capacity (`WorkerHeartbeatLost`, `ExecutionQueueBacklog`, `OutboxRelayOldestMessageAgeWarning`, `OutboxRelayOldestMessageAgeCritical`, `RabbitMQMemoryAlarm`, `PostgresConnectionPoolExhausted`, `PostgresDeadlockDetected`, `ExecutionHighFailureRate`, `StorageAuthorityUnresponsive`, `RedisInstanceDown`, `AlloyTelemetryPipelineDropping`, `HostDiskSpaceCritical`, `WorkerCapacityTelemetryDisappeared`).
