# OpenAutomate — Local 18-Container Docker Compose Qualification Report

> **Document Status**: Executed & Verified Locally (`docker/docker-compose.yml` + `docker/docker-compose.mac-dev.yml`)  
> **Compose Stack**: `openautomate` (**18** containers across **8** bridge networks)  
> **Environment Constraints**: Local Docker Desktop on macOS (Apple Silicon / Linux VM backend); AlmaLinux 10 target VM (`egov-oam.pune.cdac.in`) and running `jenkins` container untouched.

---

## 1. Live Qualification Summary

Full end-to-end build, boot, ingress security, distributed Playwright browser execution, observability data flow, failure/recovery drills (`§6`), container hardening inspection (`§8`), and clean teardown (`down -v`) were executed against the real 18-container Docker Compose stack.

Every live runtime bug surfaced during first-time full-stack integration was fixed at its root cause in source/configuration and re-verified on the running stack.

---

## 2. Live Defects Discovered & Fixed During Compose Bring-Up

1. **Linux Bridge `IFNAMSIZ` Limit (`docker/docker-compose.yml` line 26)**:
   - `br-worker-egress` (`16` chars) exceeded Linux's `15`-char `IFNAMSIZ` interface limit; shortened to `br-wrk-egress` (`13` chars).
2. **PostgreSQL 18 Volume Mount Target (`docker/docker-compose.yml` line 537, `docker-compose.mac-dev.yml` line 125)**:
   - `postgres:18.3-alpine` declares `VOLUME /var/lib/postgresql`; updated mount target from `/var/lib/postgresql/data` to `/var/lib/postgresql` (resolving `mkdir: Permission denied` under non-root `user: "70:70"`).
3. **PostgreSQL `v18.3` Exporter Schema (`docker/docker-compose.yml` line 985)**:
   - Upgraded `prometheuscommunity/postgres-exporter` from `v0.15.0` to `v0.17.1`, eliminating `pg_stat_bgwriter.checkpoints_timed` SQL query errors against PG `18.3`.
4. **PostgreSQL Trigger Permission Under `openautomate_app` (`V11__fix_serialize_dev_admin_mutations_security_definer.sql`)**:
   - Runtime `openautomate_app` inserts into `user_platform_roles` triggered `SQLSTATE 42501 permission denied for table platform_bootstrap_state`; `V11` altered `openautomate_system.serialize_dev_admin_mutations()` to `SECURITY DEFINER SET search_path = pg_catalog, pg_temp`.
5. **Non-Root Container Tmpfs Permissions & Alloy Storage Path (`docker/docker-compose.yml`)**:
   - `openautomate-nginx`: added `uid=101,gid=101,mode=0755` on tmpfs `/var/cache/nginx`, `/run`, `/tmp`.
   - `openautomate-alloy`: moved WAL storage from `/var/lib/alloy/data` to tmpfs `/tmp/alloy` (`uid=10001,gid=10001,mode=0755`, `--storage.path=/tmp/alloy`).
   - `openautomate-rabbitmq`: increased healthcheck `timeout: 15s` and `start_period: 35s` for reliable cold boot.
6. **Nginx Grafana Sub-Path Proxy (`docker/nginx/conf.d/default.conf` line 123)**:
   - Changed `proxy_pass http://grafana_backend/;` to `proxy_pass http://grafana_backend;`, resolving an infinite `301` redirect loop with `GF_SERVER_SERVE_FROM_SUB_PATH=true`.
7. **Prometheus Internal Actuator Scrape Access (`backend/src/main/java/com/openautomate/config/SecurityConfig.java`)**:
   - Permitted unauthenticated `GET /actuator/prometheus` strictly when `managementServerPort > 0 && request.getLocalPort() == managementServerPort` (`172.27.0.3:8081`), turning Prometheus scrape `up` while preserving `403 Forbidden` via external Nginx ingress.
8. **Hardened Worker Playwright Driver Extraction & Capability Probe Timeout (`docker/Dockerfile.worker`, `docker/docker-compose*.yml`, `WorkerCapabilityDetector.java`)**:
   - Pre-extracted Playwright `1.49.0` Node driver bundle into `/opt/openautomate/worker/playwright-driver` and passed `-Dplaywright.cli.dir=/opt/openautomate/worker/playwright-driver` in `JAVA_OPTS` so `noexec` `/tmp` tmpfs + `read_only: true` never block driver execution.
   - Added `.setTimeout(10_000)` to `BrowserType.LaunchOptions` in `WorkerCapabilityDetector.isBrowserExecutable`, ensuring headless Firefox SWGL failure inside `cap_drop: ALL` fails closed in `10s` instead of blocking `180s`.
9. **Control Plane Restart Worker Capability Re-Registration (`WorkerRegistryService.java` lines 140–145)**:
   - Added `workerRepository.saveAndFlush(workerEntity)` and `capabilityRepository.flush()` after `deleteByWorkerIdAndWorkerIncarnationId(...)`, fixing `uq_worker_capability` `SQLSTATE 23505` duplicate-key failures when workers re-registered after Control Plane restarts.
10. **Execution Dispatch Assignment ID & Rejection DTO (`ExecutionDispatchService.java`, `AssignmentRejectRequestDto.java`)**:
    - Persisted `execution.setCurrentAssignmentId(assignmentId)` before saving `ExecutionEntity`, fixing `CanonicalExecutionCoordinationService.confirmExecutionStart` HTTP `409` assignment ID mismatch.
    - Updated `AssignmentRejectRequestDto.retryable` to `Boolean = Boolean.TRUE` with `@JsonAlias("requeue")` and null-safe accessors for Jackson 3 compatibility (`FAIL_ON_NULL_FOR_PRIMITIVES`).

---

## 3. Verified Live Stack Check Results

- **18-Container Health**: All 18 containers (`nginx`, `control-plane`, `worker-1..3`, `postgres`, `rabbitmq`, `redis-cache`, `redis-state`, `prometheus`, `grafana`, `loki`, `tempo`, `alloy`, `alertmanager`, `postgres-exporter`, `redis-cache-exporter`, `redis-state-exporter`) reached `Up` & `healthy`. Control Plane bootstrapped `openautomate_devadmin@cdac.in` and logged `StartupReadinessCoordinator ... enabled=true`. Workers operated with `0` AMQP references and registered `worker-node-01..03` (`Chromium 130.0.6723.58` rev `1148` + `WebKit 18.0` rev `2104` `ONLINE`).
- **Nginx HTTPS Ingress, Auth & Security Headers**:
  - `/` -> `200`, `/healthz` -> `200`, `/actuator/health/readiness` -> `200` (`UP`), `/actuator/prometheus` -> `403`, `/api/v1/incidents/webhook` -> `403`.
  - `/grafana/` & `/api/v1/admin/queues`: `ROLE_ADMIN` -> `403`; `ROLE_DEV_ADMIN` -> `200` (8 RabbitMQ queues visible on `/api/v1/admin/queues`).
  - `/api/v1/admin/logs/sources` -> `200` (`16` log sources).
  - Security headers (`X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Strict-Transport-Security`) and CORS preflight `200` verified.
- **End-to-End Browser Execution & Artifact Persistence**:
  - Live distributed Chromium execution (`executionId=d13b27e3-e633-4598-92c1-dfdb35833bc1`) dispatched and completed `status=PASSED` in `1230ms` on `worker-node-03`, persisting verified `report.json`, `report.yaml`, and `report.html` (`existsOnDisk=true`, `integrityValid=true`).
- **Observability Data Flow**:
  - Prometheus: all `7` in-stack scrape jobs `up` (`openautomate-node-exporter` expected `down` locally as an external Linux host unit).
  - Loki: streaming worker & Control Plane logs verified.
  - Tempo: distributed trace captured with `openautomate.release_id = mac-e2e-rel-001`.
  - Alertmanager: webhook delivery verified, creating `2` `OPEN` rows in PostgreSQL `infrastructure_incidents`.
- **Failure & Recovery Drills (`§6`)**:
  - `SIGKILL` `openautomate-worker-1` -> fenced/marked `OFFLINE` by Control Plane -> restarted cleanly and returned `ONLINE`.
  - Restarted `redis-cache`, `redis-state`, `postgres`, and `rabbitmq` -> all 18 containers self-healed to `healthy` and `/actuator/health/readiness` returned `200 UP`.
- **Container Hardening & Clean Teardown (`§8`)**:
  - Verified `ReadonlyRootfs=true` on `nginx`, `control-plane`, `worker-1`, `redis-cache`; `CapDrop=[ALL]`; `no-new-privileges:true`; worker `10001:10001`; worker IPv6 disabled (`1`); worker-to-PostgreSQL TCP isolation enforced; clean `down -v` + `/tmp/openautomate-mac-data` cleanup executed (`jenkins` container untouched).

