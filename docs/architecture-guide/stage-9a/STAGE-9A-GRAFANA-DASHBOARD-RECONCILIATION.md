# STAGE-9A — Grafana Dashboard Reconciliation (Audit C)

## Provisioning Verification
- `docker/observability/grafana/provisioning/dashboards/dashboards.yml`: Provisions `/etc/grafana/dashboards` into `'OpenAutomate Platform'`.
- `docker/observability/grafana/provisioning/datasources/datasources.yml`: Provisions 4 datasources (`openautomate-prometheus` default, `openautomate-loki`, `openautomate-tempo`, `openautomate-alertmanager`).
- **Distinction:** JSON presence in `docker/observability/grafana/dashboards/` proves repository definition (`configuration-verified`), NOT live Grafana query execution.

## 14-Dashboard Reconciliation Table
| # | Dashboard File | UID | Title | Non-Row Panels | Row Panels | Refresh | Default Time | Metadata Match |
|---:|---|---|---|---:|---:|---|---|---|
| 1 | `01-platform-executive-slo.json` | `oam-exec-slo` | Platform Overview & System Health (SLO) | 17 | 4 | `10s` | `now-12h` | Exact Match |
| 2 | `02-control-plane-jvm.json` | `oam-ctrl-jvm` | Backend Server & JVM Performance | 18 | 4 | `5s` | `now-24h` | Exact Match |
| 3 | `03-worker-grid-fleet.json` | `oam-worker-grid` | Test Execution Workers & Browser Fleet | 15 | 5 | `5s` | `now-6h` | Exact Match |
| 4 | `04-postgres-engine.json` | `oam-postgres` | PostgreSQL Database Performance & Queries | 17 | 0 | `5s` | `now-1h` | Exact Match |
| 5 | `05-rabbitmq-dispatch-queues.json` | `oam-rabbitmq` | Message Queue & Task Dispatch (RabbitMQ) | 21 | 0 | `10s` | `now-1h` | Exact Match |
| 6 | `06-transactional-outbox-dlq.json` | `oam-outbox-dlq` | Event Delivery & Dead-Letter Queue (DLQ) | 18 | 0 | `10s` | `now-6h` | Exact Match |
| 7 | `07-playwright-automation-steps.json` | `oam-playwright-steps` | Browser Step Performance & Locators (Playwright) | 21 | 0 | `10s` | `now-24h` | Exact Match |
| 8 | `08-storage-authority-artifacts.json` | `oam-storage-auth` | Test Artifacts & Media Storage (Videos, Traces) | 16 | 5 | `10s` | `now-6h` | Exact Match |
| 9 | `09-redis-cache-state.json` | `oam-redis` | Redis Cache & Session State Performance | 22 | 0 | `10s` | `now-1h` | Exact Match |
| 10 | `10-host-container-infra.json` | `oam-host-infra` | Server & Docker Host Infrastructure (CPU, RAM, Disk) | 20 | 6 | `10s` | `now-24h` | Exact Match |
| 11 | `11-loki-logs-search.json` | `oam-loki-logs` | Application Logs & Search Explorer (Loki) | 11 | 3 | `none` | `now-24h` | Exact Match |
| 12 | `12-tempo-traces.json` | `oam-tempo-traces` | End-to-End Request Traces & Latency (Tempo) | 13 | 5 | `10s` | `now-1h` | Exact Match |
| 13 | `13-suite-reliability-analytics.json` | `oam-suite-analytics` | Test Suite Results & Execution Trends | 18 | 0 | `10s` | `now-24h` | Exact Match |
| 14 | `14-tenant-concurrency-quotas.json` | `oam-tenant-quotas` | Project Concurrency Quotas & Slot Usage | 17 | 0 | `10s` | `now-6h` | Exact Match |
| **Total** | **14 dashboards** | **14 unique UIDs** | — | **244** | **32** | — | — | **100% Match** |

## Finding
None — all 14 dashboard files, UIDs, titles, panel counts (244), row counts (32), datasources, refresh intervals, and time ranges match `GRAFANA_DASHBOARDS` in `observabilityCatalog.ts` 100%.
