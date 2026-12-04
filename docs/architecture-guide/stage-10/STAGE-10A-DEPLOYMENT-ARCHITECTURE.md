# STAGE-10A — Deployment Architecture

## 1. Network & Traffic Topology
- **Public Edge (`frontend-net`, `internal: false`):**
  - Browser → `openautomate-nginx` (`:80`, `:443` TLSv1.2/1.3, `server.crt`/`server.key`).
  - Static React SPA served from `/var/www/frontend/current` (`try_files $uri $uri/ /index.html`).
  - `/api/` → `openautomate-control-plane:8080` (`proxy_buffering off`, `client_max_body_size 100M`, `300s` timeouts).
  - `/ws/` → `openautomate-control-plane:8080` (`Upgrade`/`Connection`, `3600s` timeouts for STOMP).
  - `/actuator/health(/readiness|/liveness)?` → `openautomate-control-plane:8080`; all other `/actuator/` and `/api/v1/incidents/webhook` return `403`.
  - `/grafana/`, `/rabbitmq/`, `/portainer/` → gated by `auth_request /api/v1/auth/verify-dev-admin`.
- **Execution (`execution-net`, `internal: true` + `worker-egress-net`, `internal: false`):**
  - Workers (`worker-node-01..03`) have zero inbound ports and **no** direct DB/Redis/RabbitMQ connections.
  - Workers poll Control Plane (`http://172.22.0.2:8080`) over HTTP (`FOR UPDATE SKIP LOCKED` in PostgreSQL `execution_dispatch_queue`) and reach target websites via `worker-egress-net` (`br-wrk-egress`, IPv6 disabled).
- **Datastores (`datastore-net`, `internal: true`):** Control Plane ↔ PostgreSQL (`:5432`), Redis Cache (`:6379`), Redis State (`:6380`).
- **Telemetry (`telemetry-ingest-net`, `telemetry-storage-net`, `management-net`, `telemetry-query-net`, `notification-net` — all `internal: true`):**
  - Control Plane & Workers → Alloy (`:4318`) → Tempo (`:4317`) & Loki (`:3100`).
  - Prometheus (`:9090`) scrapes Control Plane (`:8081/actuator/prometheus` over `management-net`), RabbitMQ (`:15692`), Postgres/Redis exporters, Alloy (`:12345`), and host `node_exporter` (`:9100`).
  - Alertmanager (`:9093`) → Control Plane `/api/v1/incidents/webhook` over `notification-net`.

## 2. Build, Release & Transactional Deployment Lifecycle
1. **CI (`Jenkinsfile`):** Checkout → Static/Security checks (Checkstyle/SpotBugs invoked, `tsc --noEmit`, Trivy FS) → Maven Surefire + Failsafe + Vitest → `vite build`, `ROOT.war`, `openautomate-worker.jar`, `promtool`/`alloy` checks → Docker builds + Trivy image scans → Push `@sha256` digests (`build.digests`) → `assemble_release_bundle.sh` creates `docker-compose.release.yml` + `release-manifest.json` + `checksums.sha256` and `scp`s to AlmaLinux VM.
2. **Startup Order (`docker-compose.yml`):**
   - Tier 1: Postgres, RabbitMQ, Redis Cache/State, Prometheus, Loki, Tempo, Alertmanager, Portainer.
   - Tier 2: Control Plane (waits for Postgres, RabbitMQ, Redis healthy; runs Flyway `V1` via `openautomate_migrator`), Grafana, Alloy, datastore exporters.
   - Tier 3: Workers 1–3 (wait for Control Plane healthy; validate bootstrap token & register incarnation UUID), Nginx (waits for Control Plane & Grafana healthy).
3. **Deployment & Rollback (`orchestrate_deploy.sh` + `verify_gates.py` + `crash_reconcile.sh`):**
   - Detached `systemd-run` orchestrator verifies checksums, pulls `@sha256` images, switches Nginx/frontend symlinks + recreates app containers, and runs 5-gate verification (`readiness`, Prometheus targets, 3 `ONLINE` workers, Loki `release_id` logs, Tempo `release_id` trace).
   - Automatic rollback (`execute_rollback`) reverts app containers, symlinks, and `current_release.json` on failure, engaging `MAINTENANCE_LOCKOUT` if rollback fails.
4. **Shutdown & Recovery:**
   - All 19 services use `restart: unless-stopped`. `stop_grace_period` is not set in Compose (Docker 10s default); `server.shutdown=graceful` is not set in `application*.properties` (schedulers have 30s termination timeout; OTLP providers flush 3s on `@PreDestroy`; Worker supports `SIGUSR1` drain + `@PreDestroy` deregister).
   - `GridExecutionRecoveryService` runs 10s sweeps (`REQUIRES_NEW` + `SELECT ... FOR UPDATE`) to fence stale workers and requeue/dead-letter expired leases.

## 3. Evidence Matrix (Selected Key Claims)
| Claim | Source File | Line Range | Verification Status |
|---|---|---|---|
| 19 services, 9 networks, 10 volumes | `docker/docker-compose.yml` | `L13-1155` | Verified from configuration |
| Backend packaged & run as executable `ROOT.war` | `backend/pom.xml`, `docker/Dockerfile.control-plane` | `L15,253-270`, `L54,77` | Verified from source/config |
| Worker `WebApplicationType.NONE`, 0 inbound ports | `worker/.../WorkerApplication.java`, `docker/Dockerfile.worker` | `L26`, `L83-84` | Verified from source/config |
| 5-gate release acceptance & app rollback | `scripts/deployment/orchestrate_deploy.sh`, `verify_gates.py` | `L780-1306`, `L157-447` | Verified from source (runtime not verified) |
