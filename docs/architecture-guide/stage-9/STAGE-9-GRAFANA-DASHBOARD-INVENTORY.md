# STAGE-9 — Grafana Dashboard Inventory

## Provisioning
- **Datasources (`docker/observability/grafana/provisioning/datasources/datasources.yml`):**
  1. `Prometheus` (`uid: openautomate-prometheus`, default, `http://openautomate-prometheus:9090`, `15s`)
  2. `Loki` (`uid: openautomate-loki`, `http://openautomate-loki:3100`, `derivedFields` regex `"trace_id":\s*"(\w+)` → Tempo)
  3. `Tempo` (`uid: openautomate-tempo`, `http://openautomate-tempo:3200`, `tracesToLogs` → Loki)
  4. `Alertmanager` (`uid: openautomate-alertmanager`, `http://openautomate-alertmanager:9093`)
- **Dashboard Provisioner (`docker/observability/grafana/provisioning/dashboards/dashboards.yml`):** Loads `/etc/grafana/dashboards` into folder `'OpenAutomate Platform'`.

## Dashboard Catalog (**14** Dashboards, `244` Non-Row Panels, `32` Row Panels)

1. **`01-platform-executive-slo.json`** — *Platform Overview & System Health (SLO)* (`uid: oam-exec-slo`, Prometheus, 17 panels / 4 rows, `10s`, `now-12h`)
2. **`02-control-plane-jvm.json`** — *Backend Server & JVM Performance* (`uid: oam-ctrl-jvm`, Prometheus, 18 panels / 4 rows, `5s`, `now-24h`)
3. **`03-worker-grid-fleet.json`** — *Test Execution Workers & Browser Fleet* (`uid: oam-worker-grid`, Prometheus, 15 panels / 5 rows, `5s`, `now-6h`)
4. **`04-postgres-engine.json`** — *PostgreSQL Database Performance & Queries* (`uid: oam-postgres`, Prometheus, 17 panels / 0 rows, `5s`, `now-1h`)
5. **`05-rabbitmq-dispatch-queues.json`** — *Message Queue & Task Dispatch (RabbitMQ)* (`uid: oam-rabbitmq`, Prometheus, 21 panels / 0 rows, `10s`, `now-1h`)
6. **`06-transactional-outbox-dlq.json`** — *Event Delivery & Dead-Letter Queue (DLQ)* (`uid: oam-outbox-dlq`, Prometheus, 18 panels / 0 rows, `10s`, `now-6h`)
7. **`07-playwright-automation-steps.json`** — *Browser Step Performance & Locators (Playwright)* (`uid: oam-playwright-steps`, Prometheus, 21 panels / 0 rows, `10s`, `now-24h`)
8. **`08-storage-authority-artifacts.json`** — *Test Artifacts & Media Storage (Videos, Traces)* (`uid: oam-storage-auth`, Prometheus, 16 panels / 5 rows, `10s`, `now-6h`)
9. **`09-redis-cache-state.json`** — *Redis Cache & Session State Performance* (`uid: oam-redis`, Prometheus, 22 panels / 0 rows, `10s`, `now-1h`)
10. **`10-host-container-infra.json`** — *Server & Docker Host Infrastructure (CPU, RAM, Disk)* (`uid: oam-host-infra`, Prometheus, 20 panels / 6 rows, `10s`, `now-24h`)
11. **`11-loki-logs-search.json`** — *Application Logs & Search Explorer (Loki)* (`uid: oam-loki-logs`, Loki, 11 panels / 3 rows, no refresh, `now-24h`, vars: `environment`, `container`, `level`, `search`)
12. **`12-tempo-traces.json`** — *End-to-End Request Traces & Latency (Tempo)* (`uid: oam-tempo-traces`, Prometheus + Tempo, 13 panels / 5 rows, `10s`, `now-1h`)
13. **`13-suite-reliability-analytics.json`** — *Test Suite Results & Execution Trends* (`uid: oam-suite-analytics`, Prometheus, 18 panels / 0 rows, `10s`, `now-24h`)
14. **`14-tenant-concurrency-quotas.json`** — *Project Concurrency Quotas & Slot Usage* (`uid: oam-tenant-quotas`, Prometheus, 17 panels / 0 rows, `10s`, `now-6h`, var: `project_id`)

*(Note: Presence of dashboard JSON files proves repository definition only; live Grafana query data depends on active metric emitters and host exporters.)*
