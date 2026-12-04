# STAGE-10A — Deployment Inventory

## 1. Canonical Docker Compose (`docker/docker-compose.yml`, 1155 lines)
- **Project Name:** `openautomate` (`L11`)
- **Services:** **`19`** (`L152–1155`) — *(Note: header comment at `L2` says "16-Container, 8-Network", which is stale)*
- **Networks:** **`9`** (`L13–88`): `frontend-net` (`internal: false`), `worker-egress-net` (`internal: false`, bridge `br-wrk-egress`, `enable_ipv6: false`), and 7 `internal: true` networks (`execution-net`, `datastore-net`, `telemetry-ingest-net`, `telemetry-storage-net`, `notification-net`, `management-net`, `telemetry-query-net`).
- **Named Volumes:** **`10`** (`L90–150`), all `driver: local` bind-backed under `/data/open-automate/`: `postgres-data`, `rabbitmq-data`, `redis-state-data`, `projects-data`, `artifacts-data`, `prometheus-data`, `grafana-data`, `loki-data`, `tempo-data`, `alertmanager-data`.

### Service Inventory Table
| # | Service | Image / Build | Role | Published Ports | Networks | Healthcheck | Resource Limits (CPU / RAM / PIDs) |
|---:|---|---|---|---|---|---|---|
| 1 | `openautomate-nginx` | `nginx:1.27-alpine` | TLS edge proxy & static SPA server | `80:80`, `443:443` | `frontend-net` | `nginx -t` + `/healthz` | `0.5 / 256M / 128` |
| 2 | `openautomate-control-plane` | `registry.cdac.in/openautomate/control-plane:0.1.0-SNAPSHOT` | Spring Boot `ROOT.war` Control Plane (:8080 app, :8081 mgmt) | None | 7 networks (`frontend`, `execution`, `datastore`, `telemetry-ingest`, `notification`, `management`, `telemetry-query`) | `:8081/actuator/health/readiness` | `3.0 / 4096M / 512` |
| 3–5 | `openautomate-worker-1..3` (3 services) | `registry.cdac.in/openautomate/worker:0.1.0-SNAPSHOT` | Playwright Grid Workers (`WebApplicationType.NONE`) | None | `execution-net`, `telemetry-ingest-net`, `worker-egress-net` | `/tmp/worker-heartbeat.alive` (`-mmin -1`) | `2.5 / 3072M / 1024` each (`shm_size: 2gb`, `ipc: host`) |
| 6 | `openautomate-postgres` | `postgres:18.3-alpine` | Primary relational store (:5432) | None | `datastore-net` | `pg_isready` + `SELECT 1` | `2.0 / 3072M / 256` |
| 7 | `openautomate-rabbitmq` | `rabbitmq:3.13-management-alpine` | AMQP (:5672) & Management UI (:15672) | None | `frontend-net`, `execution-net`, `telemetry-storage-net` | `rabbitmq-diagnostics` + user check | `1.0 / 768M / 512` |
| 8 | `openautomate-redis-cache` | `redis:7.2-alpine` | Non-persistent cache (`allkeys-lru`, :6379) | None | `datastore-net` | `redis-cli -p 6379 ping` | `0.5 / 768M / 128` |
| 9 | `openautomate-redis-state` | `redis:7.2-alpine` | Persistent state & Pub/Sub (`noeviction` + AOF, :6380) | None | `datastore-net` | `redis-cli -p 6380 ping` | `0.5 / 768M / 128` |
| 10 | `openautomate-prometheus` | `prom/prometheus:v3.13.5` | Metrics TSDB (35d) & rule evaluator (:9090) | None | `telemetry-storage-net`, `management-net` | `wget :9090/-/ready` | `1.0 / 1024M / 256` |
| 11 | `openautomate-grafana` | `grafana/grafana:11.3.0` | Dashboards UI (:3000) | None | `frontend-net`, `telemetry-storage-net` | `wget :3000/api/health` | `0.5 / 512M / 128` |
| 12 | `openautomate-loki` | `grafana/loki:3.2.0` | Log storage (TSDB v13, 14d, :3100) | None | `telemetry-storage-net`, `telemetry-query-net` | `wget :3100/ready` | `0.5 / 512M / 128` |
| 13 | `openautomate-tempo` | `grafana/tempo:2.6.0` | Trace storage (168h, :3200) | None | `telemetry-storage-net` | `wget :3200/ready` | `0.5 / 512M / 128` |
| 14 | `openautomate-alloy` | `grafana/alloy:v1.21.3` | OTLP receiver (:4317/:4318) & tail sampler | None | `telemetry-ingest-net`, `telemetry-storage-net` | `/dev/tcp/127.0.0.1/12345` | `0.5 / 384M / 256` |
| 15 | `openautomate-alertmanager` | `prom/alertmanager:v0.28.0` | Alert webhook router (:9093) | None | `telemetry-storage-net`, `notification-net` | `wget :9093/-/ready` | `0.2 / 128M / 64` |
| 16 | `openautomate-postgres-exporter` | `prometheuscommunity/postgres-exporter:v0.17.1` | PostgreSQL metrics (:9187) | None | `datastore-net`, `telemetry-storage-net` | `wget :9187/metrics` | `0.1 / 64M / 64` |
| 17 | `openautomate-redis-cache-exporter` | `oliver006/redis_exporter:v1.66.0` | Redis Cache metrics (:9121) | None | `datastore-net`, `telemetry-storage-net` | None | `0.1 / 64M / 32` |
| 18 | `openautomate-redis-state-exporter` | `oliver006/redis_exporter:v1.66.0` | Redis State metrics (:9121) | None | `datastore-net`, `telemetry-storage-net` | None | `0.1 / 64M / 32` |
| 19 | `openautomate-portainer` | `portainer/portainer-ce:2.27.1-alpine` | Container fleet UI/API (:9000) | **`9000:9000`** | `frontend-net` | `wget :9000/api/status` | `0.5 / 256M / 64` |

## 2. Additional Compose Manifests in Repository (6 Additional; 7 Total Including Canonical)
- **Active Secondary / Standalone (`3`):**
  - `docker/docker-compose.mac-dev.yml` (297 lines): macOS Docker Desktop override resetting bind-backed volumes and scaling down resources across 18 services (omits Portainer; binds Nginx to `127.0.0.1:8088`/`8443`).
  - `docker/docker-compose.local-verify.yml` (222 lines): 7-service standalone local verification stack (`postgres:16`, fixture HTTP server, control-plane, 3 browser-filtered workers, frontend Nginx).
  - `deployment/observability/docker-compose.observability.yml`: Phase 07 standalone observability stack (includes `openautomate-node-exporter` and `openautomate-cadvisor`).
- **Deprecated / Legacy Root Manifests (`3`):**
  - `docker-compose.yml`, `docker-compose.prod.yml`, `docker-compose.all-in-one.yml`: Marked `DEPRECATED LEGACY COMPOSE FILE`.

## 3. Packaging, CI/CD & Deployment Scripts
- **Backend:** `backend/pom.xml:15,253-270` builds executable `ROOT.war`; `Dockerfile.control-plane:54,76-77` runs `java $JAVA_OPTS -jar /app/openautomate-control-plane.war` under `dumb-init` on `eclipse-temurin:21-jre-jammy` (UID `10001`).
- **Frontend:** `frontend/package.json:10` (`tsc && vite build` -> `frontend/dist`) served statically by `openautomate-nginx` from `/var/www/frontend/current`.
- **Worker:** `worker/pom.xml:16,101-120` builds `openautomate-worker.jar`; `Dockerfile.worker:4,28-38,81` runs on `mcr.microsoft.com/playwright/java:v1.49.0-noble` with pre-extracted driver (`-Dplaywright.cli.dir=/opt/openautomate/worker/playwright-driver`) and `WebApplicationType.NONE`.
- **CI/CD & Orchestration:** `Jenkinsfile` (454 lines), `Jenkinsfile.deploy` (361 lines), `scripts/deployment/{assemble_release_bundle.sh, orchestrate_deploy.sh, verify_gates.py, crash_reconcile.sh}`, `deployment/systemd/{openautomate-crash-reconcile.service, openautomate-storage.service}`, `deployment/observability/{docker-compose.observability.yml, scripts/init-observability-storage.sh, scripts/validate-observability-stack.sh, inventory/publish-host-inventory.sh}`.

## 4. Configuration & Secret Sources (Redacted)
| Key / Source | Component | Source | Default | Required | Sensitive | Evidence |
|---|---|---|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | Control Plane | Compose `environment:` | `prod` in Compose (`dev` in `application.properties`) | Yes | No | `docker-compose.yml:228` |
| `POSTGRES_APP_PASSWORD`, `POSTGRES_MIGRATOR_PASSWORD` | Postgres / Control Plane | Compose `.env` / shell | None | Yes | Yes | `docker-compose.yml:232-236` |
| `REDIS_CACHE_PASSWORD`, `REDIS_STATE_PASSWORD` | Redis / Control Plane | Compose `.env` / shell | None | Yes | Yes | `docker-compose.yml:647,688` |
| `OPENAUTOMATE_DLQ_ENCRYPTION_KEY`, `OPENAUTOMATE_ENCRYPTION_KEY` | Control Plane | Compose `environment:` (`System.getenv`) | None (fail-closed in prod) | Yes | Yes | `DlqEvidenceService.java:132`, `GitCredentialEncryptionService.java:50` |
| `OPENAUTOMATE_WORKER_BOOTSTRAP_TOKEN` | Worker | Compose `environment:` | `""` | Yes | Yes | `docker-compose.yml:347` |
| `OPENAUTOMATE_PORTAINER_PASSWORD_FILE` | Control Plane / Portainer | Bind `/data/open-automate/portainer/admin_pass` | None | Yes | Yes | `docker-compose.yml:277,1130` |
| `webhook_token` | Alertmanager | Bind `/data/open-automate/alertmanager/secrets/webhook_token` | None | Yes | Yes | `docker-compose.yml:967` |
| `VITE_REPO_BLOB_URL` | Frontend | Build-time Vite env | Fallback in `sourceLinks.ts` | No | No | `sourceLinks.ts:32-99` |
