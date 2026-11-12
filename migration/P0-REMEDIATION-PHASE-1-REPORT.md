# OpenAutomate — P0 Remediation Phase 1 Implementation Report
## Canonical 16-Container, 8-Network Docker Compose Architecture

> **Remediation Task**: P0 Remediation Phase 1 — Canonical Docker Compose Architecture (`BLK-01`)  
> **Primary Deliverable**: `docker/docker-compose.yml`  
> **Project Name**: `openautomate`  
> **Execution Scope**: Local Compose architecture authoring & non-destructive static validation only (no VM connections, image pulls/builds, container launches, or application source changes).  
> **`BLK-01` Status**: **RESOLVED (Manifest Created & Statically Validated; Runtime Execution Remains Blocked on Downstream P0 Fixes)**

---

## 1. Repository Inspection Performed

Prior to authoring `docker/docker-compose.yml`, the following repository specifications, build definitions, Java sources, deployment scripts, and configuration files were inspected directly:
- **Governance & Audit Docs**: `migration/PHASE-09-DOCKER-AND-DEPLOYMENT-ARCHITECTURE.md` (§2–§15), `migration/PHASE-10-JENKINS-CICD-INTEGRATION.md`, `migration/PHASE-11-CUTOVER-LOAD-TESTING-FAILURE-TESTING-AND-READINESS.md`, `migration/PHASE-11-RECONCILIATION-MATRIX.md`, `migration/PHASE-11-IMPLEMENTATION-READINESS.md`.
- **Phase 10 Pipeline & Scripts**: `Jenkinsfile`, `scripts/deployment/assemble_release_bundle.sh`, `scripts/deployment/orchestrate_deploy.sh`, `scripts/deployment/verify_gates.py`, `scripts/deployment/crash_reconcile.sh`.
- **Legacy Compose & Dockerfiles**: `docker-compose.yml`, `docker-compose.prod.yml`, `docker-compose.all-in-one.yml`, `deployment/observability/docker-compose.observability.yml`, `docker/Dockerfile.control-plane`, `docker/Dockerfile.worker`, `docker/entrypoint-worker.sh`, `.env.example`, `.env.docker.example`, `worker/worker.env.example`.
- **Runtime Configuration & Java Source Bindings**:
  - `backend/src/main/resources/application.properties`, `application-prod.properties`, `application-dev.properties`, `application-test.properties`, `log4j2-spring.xml`
  - `OpenAutomateProperties.java`, `TomcatTrustedProxyConfiguration.java`, `LokiLogProxyService.java`, `RabbitMqQueueTelemetryService.java`, `AlertmanagerWebhookController.java`, `AlertmanagerIncidentWebhookService.java`, `DlqEvidenceService.java`, `GridBootstrapTokenValidator.java`
  - `worker/src/main/resources/application.properties`, `logback-spring.xml`, `WorkerProperties.java`, `WorkerLifecycleManager.java`, `WorkerControlPlaneClient.java`, `RemoteExecutionRunner.java`
  - `Phase05RedisTopologyIntegrationTest.java`, `Phase05RedisOomDegradationIntegrationTest.java`
- **Nginx, Redis & Observability Configs**: `docker/nginx/conf.d/default.conf`, `docker/nginx.conf`, `docker/redis-cache.conf`, `docker/redis-state.conf`, `deployment/observability/{prometheus/prometheus.yml,alloy/config.alloy,loki/loki-config.yml,tempo/tempo-config.yml,alertmanager/alertmanager.yml,grafana/provisioning/dashboards/dashboards.yml,grafana/provisioning/datasources/datasources.yml}`.

---

## 2. Architecture Implemented

Implemented the canonical **16-container, 8-bridge-network** Docker Compose manifest at `docker/docker-compose.yml` under explicit Compose project name `openautomate`, plus safe environment placeholder template `docker/.env.production.example` and 5 Compose-aligned observability configs under `docker/observability/` (preserving legacy root `docker-compose*.yml` and `deployment/observability/` completely untouched).

---

## 3. Files Created

1. `docker/docker-compose.yml` — Canonical 16-container, 8-network, 10-volume Compose specification.
2. `docker/.env.production.example` — Placeholder environment template matching `/data/open-automate/.env.production` (zero real secrets).
3. `docker/observability/prometheus/prometheus.yml` — Direct scrape pools for all 5 Phase 10 `REQUIRED_SCRAPE_JOBS` (`openautomate-control-plane` on `172.27.0.3:8081`, `openautomate-rabbitmq` on `172.25.0.8:15692` with 7-rule `queue_type` relabeling, `openautomate-postgres-exporter:9187`, `openautomate-alloy:12345`, `openautomate-node-exporter` on `172.25.0.1:9100`).
4. `docker/observability/alloy/config.alloy` — OTLP receiver/tail-sampling -> Tempo + self-monitoring remote-write; removes `docker.sock`, `redis-exporter`, `cadvisor`, and containerized `node-exporter` scrapes.
5. `docker/observability/loki/loki-config.yml` — Storage paths aligned strictly to container mount `/loki`.
6. `docker/observability/tempo/tempo.yml` — Storage paths aligned strictly to container mount `/var/tempo` and filename `/etc/tempo/tempo.yml`.
7. `docker/observability/alertmanager/alertmanager.yml` — Webhook delivery pinned to `http://172.26.0.3:8080/api/v1/incidents/webhook` over `notification-net`.
8. `migration/P0-REMEDIATION-PHASE-1-VALIDATION-MATRIX.md` — Architecture validation matrix across all requirements.
9. `migration/P0-REMEDIATION-PHASE-1-REPORT.md` — This implementation report.

---

## 4. Files Modified

1. `migration/PHASE-11-IMPLEMENTATION-READINESS.md` — Updated **only** `BLK-01` status (marked `RESOLVED` for Compose manifest creation & static validation) while leaving all other blockers (`BLK-02`–`BLK-09`, P1 items) and the **`NO-GO`** Phase 11 readiness verdict unchanged.

Zero application source files, Dockerfiles, migrations, Nginx configs, legacy Compose files, `deployment/observability/*` files, or Phase 10 scripts were modified.

---

## 5. Service-by-Service Implementation Summary

1. **`openautomate-nginx` (`nginx:1.27-alpine`)**: Non-root `101:101`, `cap_drop: ALL` + `NET_BIND_SERVICE`, `read_only: true`, publishes only `80:80` and `443:443`, mounts `conf.d`, `certs`, and parent `/data/open-automate/frontend` on `frontend-net` (`172.20.0.2`). Tracks `BLK-08` header bug and external `/actuator/` conflict as open items.
2. **`openautomate-control-plane` (`registry.cdac.in/openautomate/control-plane:0.1.0-SNAPSHOT`)**: `10001:10001`, `read_only: true`, zero published ports, attaches to 6 canonical networks (`frontend`, `execution`, `datastore`, `telemetry-ingest`, `notification`, `management`). Uses actual Spring env bindings (`SPRING_PROFILES_ACTIVE: prod`, `OPENAUTOMATE_DEFAULT_WORKSPACE`, `OPENAUTOMATE_STORAGE_ARTIFACTS_DIR`, `OPENAUTOMATE_LOGGING_DIR`, `OPENAUTOMATE_TRUSTED_PROXY_IP`, `OPENAUTOMATE_SECURITY_TRUSTED_PROXIES`, `ALERTMANAGER_WEBHOOK_SECRET`, `OPENAUTOMATE_GRID_BOOTSTRAP_TOKEN`, `OPENAUTOMATE_INITIAL_ADMIN_*`). Remains blocked on `BLK-02`, `BLK-04`, `BLK-05`, `BLK-07`.
3. **`openautomate-worker-1..3` (`registry.cdac.in/openautomate/worker:0.1.0-SNAPSHOT`)**: Identities `worker-node-01..03`, `10001:10001`, `read_only: true`, `shm_size: '2gb'`, IPv6 disabled (`sysctls`), attaches strictly to `execution-net` (`.11`–`.13`), `telemetry-ingest-net`, and `worker-egress-net` (`zero` DB/Redis/host-port access). Uses actual `WorkerProperties` `OPENAUTOMATE_WORKER_*` HTTP polling env vars rather than fabricated AMQP job-consumption settings; omits `/tmp/worker-heartbeat.alive` probe pending `BLK-03`. Blocked on `BLK-02` (worker Dockerfile `root` + JDK 17) & Playwright `1.49.0`/`v1.48.0` alignment.
4. **`openautomate-postgres` (`postgres:18.3-alpine`)**: `70:70`, `datastore-net` (`172.23.0.3`), DB `openautomate`, mounts `postgres-data` and `/data/open-automate/postgres/init`. Blocked on missing `01-init-identities.sh` (`BLK-04`).
5. **`openautomate-rabbitmq` (`rabbitmq:3.13-management-alpine`)**: `999:999`, `execution-net` (`172.22.0.3`), `telemetry-storage-net` (`172.25.0.8`), management UI bound strictly to `127.0.0.1`, Prometheus metrics bound strictly to `172.25.0.8:15692`. Tracks open mismatch with `RabbitMqQueueTelemetryService` (`15672`).
6. **`openautomate-redis-cache` & `openautomate-redis-state` (`redis:7.2-alpine`)**: `999:999`, isolated Cache (`6379`, `read_only: true`, `allkeys-lru`, `2560M` limit matching `redis-cache.conf` `2048mb`) and State (`6380`, `noeviction` + AOF on `redis-state-data`, `2560M` limit) on `datastore-net` (`.4`, `.5`).
7. **`openautomate-prometheus` (`prom/prometheus:v3.13.5`)**: `65534:65534`, `35d` retention, remote-write enabled, mounts `prometheus.yml` + `rules/` + `prometheus-data`, attaches to `telemetry-storage-net` (`.10`) + `management-net` (`.2`), `extra_hosts: host.docker.internal:172.25.0.1`.
8. **`openautomate-grafana` (`grafana/grafana:11.3.0`)**: `472:472`, sub-path `/grafana/`, auth-proxy whitelist `127.0.0.1, 172.20.0.2`, mounts `provisioning/` + `dashboards/` + `grafana-data`.
9. **`openautomate-loki` (`grafana/loki:3.2.0`) & `openautomate-tempo` (`grafana/tempo:2.6.0`)**: `10001:10001`, storage paths aligned to `/loki` and `/var/tempo` on `telemetry-storage-net` (`.5`, `.6`).
10. **`openautomate-alloy` (`grafana/alloy:v1.21.3`)**: `10001:10001`, zero `docker.sock`, `--stability.level=experimental`, WAL on tmpfs `/var/lib/alloy/data`, attached to `telemetry-ingest`, `telemetry-storage`, `datastore` networks.
11. **`openautomate-alertmanager` (`prom/alertmanager:v0.28.0`)**: `65534:65534`, `telemetry-storage-net` (`.7`) + `notification-net` (`.2`), mounts `webhook_token` secret (`:ro,Z`).
12. **`openautomate-postgres-exporter` (`prometheuscommunity/postgres-exporter:v0.15.0`)**: `65534:65534`, `read_only: true`, `datastore-net` (`.6`) + `telemetry-storage-net` (`.9`).

---

## 6. Network Architecture

Implemented all 8 Phase 09 bridge networks identically:
- External-egress/ingress only where required: `frontend-net` (`172.20.0.0/24`, Nginx `:80/:443`), `worker-egress-net` (`172.21.0.0/24`, Linux bridge `br-worker-egress`, `enable_ipv6: false`).
- Strictly `internal: true`: `execution-net` (`172.22.0.0/24`), `datastore-net` (`172.23.0.0/24`), `telemetry-ingest-net` (`172.24.0.0/24`), `telemetry-storage-net` (`172.25.0.0/24`), `notification-net` (`172.26.0.0/28`), `management-net` (`172.27.0.0/28`).
- **Source Mismatch Recorded**: Control Plane is excluded from `telemetry-storage-net` (preserving Phase 09 §4.1 isolation) and RabbitMQ binds HTTP Management `15672` strictly to `127.0.0.1` (§8.3). Consequently, Control Plane's `LokiLogProxyService` (`http://openautomate-loki:3100`) and `RabbitMqQueueTelemetryService` (`http://openautomate-rabbitmq:15672/api/queues`) are unreachable across the isolated topology until explicitly reconciled later.

---

## 7. Storage Architecture

- Preserved Phase 09 §6's 10 `driver: local` bind-backed volumes targeting `/data/open-automate/{postgres/data,rabbitmq/data,redis-state/data,projects,artifacts,prometheus/tsdb,grafana/data,loki/chunks,tempo/wal,alertmanager/data}`.
- Kept all data and Phase 10 mutable symlinks/releases under `/data/open-automate/...` outside versioned `releases/<RELEASE_ID>/` directories, ensuring `docker compose -p openautomate -f releases/<ID>/docker-compose.release.yml up -d --no-deps ...` works regardless of working directory and never requires `down -v`.
- **Reconciliation Fixes**:
  - Control Plane maps `OPENAUTOMATE_DEFAULT_WORKSPACE=/data/open-automate/projects`, `OPENAUTOMATE_STORAGE_ARTIFACTS_DIR=/data/open-automate/artifacts`, and `OPENAUTOMATE_LOGGING_DIR=/app/tmp/logs` (tmpfs) because `read_only: true` forbids unmounted `/data/open-automate/logs` creation on boot (note persistent file logs for `LogExplorerService` remain a design choice to evaluate in host storage prep).
  - Read-only config mounts added for Prometheus rules (`/etc/prometheus/rules`), Grafana dashboards (`/etc/grafana/dashboards`), and Alertmanager webhook token (`/etc/alertmanager/secrets/webhook_token`).

---

## 8. Security Configuration

- Zero hardcoded passwords, tokens, keys, or insecure fallback defaults in `docker/docker-compose.yml` or `docker/.env.production.example`.
- All 16 containers drop all capabilities (`cap_drop: [ALL]`, Nginx adding only `NET_BIND_SERVICE`), enforce `security_opt: [no-new-privileges:true]`, enforce per-service PID limits under `deploy.resources.limits.pids` (128/256/512/1024/64), bind non-root UIDs, and omit `/var/run/docker.sock` everywhere.
- `openautomate-worker-1..3` disable kernel IPv6 via sysctls and attach to `br-worker-egress` (`enable_ipv6: false`) with zero DB/Redis/host-port exposure.
- Runtime enforcement of `10001:10001` on CP/Workers remains dependent on `BLK-02`, and `101:101` Nginx private TLS key access requires group-readable key permissions (`0440 root:101`) on VM.

---

## 9. Health-Check Design

- Replaced bare `ping`/port checks with authenticated/real readiness checks:
  - `openautomate-postgres`: `pg_isready -h 127.0.0.1` + `PGPASSWORD` `psql SELECT 1`
  - `openautomate-rabbitmq`: `rabbitmq-diagnostics -q check_running`
  - `openautomate-redis-cache` / `openautomate-redis-state`: `REDISCLI_AUTH` `redis-cli ping`
  - `openautomate-control-plane`: `curl -fsS http://172.27.0.3:8081/actuator/health/readiness`
  - `openautomate-nginx`: `nginx -t && wget /healthz`
  - `openautomate-prometheus` / `grafana` / `loki` / `tempo` / `alloy` / `alertmanager`: real readiness/health endpoints; `postgres-exporter` probes `/metrics`
- `openautomate-worker-1..3` intentionally omit a `healthcheck` block because `WorkerLifecycleManager` does not emit `/tmp/worker-heartbeat.alive` (`BLK-03`) and workers have `WebApplicationType.NONE`.

---

## 10. Phase 10 Compatibility Results

- Verified against `scripts/deployment/assemble_release_bundle.sh` (lines 281–417):
  - File path `docker/docker-compose.yml` matches candidate priority #1.
  - Project name `name: openautomate` matches `-p openautomate`.
  - All 5 required release services (`openautomate-control-plane`, `openautomate-worker-1`, `openautomate-worker-2`, `openautomate-worker-3`, `openautomate-nginx`) exist at clean 2-space indentation with zero `build:` directives, pinned Nginx tag (`nginx:1.27-alpine`), and expected registry family prefixes so `assemble_release_bundle.sh` rewrites `control-plane` and `worker-1..3` cleanly to immutable `@sha256` digests in `docker-compose.release.yml`.
- **Important Phase 10 Deployment Env Note**: `orchestrate_deploy.sh` invokes `docker compose -p openautomate -f releases/<ID>/docker-compose.release.yml config -q` and `up -d` without `--env-file`. On the VM, `/data/open-automate/.env.production` must be sourced into the deployment environment or symlinked appropriately for YAML `${VAR}` interpolation.

---

## 11. Validation Commands & Observed Results

| # | Command | Result | Scope / Notes |
| :-: | :--- | :--- | :--- |
| 1 | `docker compose -f docker/docker-compose.yml config -q` | **PASS (exit 0)** | Validated Compose schema without `.env` overrides. |
| 2 | `docker compose --env-file docker/.env.production.example -f docker/docker-compose.yml config --format json` | **PASS (exit 0)** | Resolved full canonical Compose JSON into scratch artifact. |
| 3 | Python structural/IP/port/volume/secret/Phase-10 parser suite against resolved JSON + `docker/docker-compose.yml` | **PASS (exit 0)** | Confirmed 16 services, `name: openautomate`, 8 networks, 34 unique IPs within CIDRs, only Nginx `80/443` published, 10 `/data/open-automate/...` volumes, zero `docker.sock`/hardcoded secrets, total resources `7.45 / 26.50 vCPU` and `13,120 / 36,096 MiB`, and exact `assemble_release_bundle.sh` service-digest mapping simulation. |
| 4 | `ruby -ryaml` YAML parse across `docker/docker-compose.yml` and all 4 YAML observability templates | **PASS (exit 0)** | Confirmed valid YAML syntax. |
| 5 | Tool availability check (`command -v promtool alloy`) | **NOT AVAILABLE LOCALLY** | `promtool` and `alloy` binaries not installed on macOS workstation; Alloy/Prometheus binary linting (`promtool check config`, `alloy validate`) was not performed locally. |
| 6 | Runtime image builds/pulls / `docker compose up` / remote VM execution | **NOT EXECUTED (Out of Scope)** | Forbidden by Phase 1 scope constraints and blocked by `BLK-02`..`BLK-07`. |

---

## 12. Remaining Blockers

All non-`BLK-01` blockers from Phase 11 remain **OPEN**:
- `BLK-02` (Java 17 Dockerfiles & root worker), `BLK-03` (missing worker heartbeat file emitter), `BLK-04` (missing `01-init-identities.sh`), `BLK-05` (missing/locked `ROLE_DEV_ADMIN` bootstrap path), `BLK-06` (`tsc --noEmit` 12 errors), `BLK-07` (failing backend tests + stale `V12`–`V16` DB tests), `BLK-08` (Nginx `X-Auth-User` mismatch), `BLK-09` (Observability container-log shipping & cross-net `LokiLogProxyService`/`RabbitMqQueueTelemetryService` access), plus P1 Playwright `1.49.0`/`v1.48.0` version skew, Worker AMQP wiring, Nginx `/actuator/` exposure, `HostAgentClient`, and `server.key` UID `101` ACL.

---

## 13. Deviations from Phase 09 §6 and Justification

| # | Phase 09 §6 Specification | Implemented in `docker/docker-compose.yml` | Technical Justification (Source-Driven) |
| :-: | :--- | :--- | :--- |
| **D-01** | Top-level `version: '3.8'` | Removed `version`; added `name: openautomate` | Modern Compose `v2.39.2` flags `version` as obsolete; `name: openautomate` enforces Phase 10's `-p openautomate`. |
| **D-02** | Service-level `pids_limit: N` alongside `deploy.resources.limits` | Moved `pids: N` inside `deploy.resources.limits` | Compose `v2.39.2` **rejected** `pids_limit` alongside `deploy.resources.limits` (`can't set distinct values on 'pids_limit' and 'deploy.resources.limits.pids'`). |
| **D-03** | `openautomate-redis-cache` `limits.memory: 1280M`, `res: 256M` | Set `limits.memory: 2560M`, `res: 512M` | `docker/redis-cache.conf` sets `maxmemory 2048mb` (asserted >= 1 GiB by `Phase05RedisTopologyIntegrationTest`); `1280M` would cause kernel OOM kill. |
| **D-04** | CP `SPRING_PROFILES_ACTIVE: production`, `OPENAUTOMATE_PROJECTS_DIR`, `OPENAUTOMATE_ARTIFACTS_DIR` | `SPRING_PROFILES_ACTIVE: prod`, `OPENAUTOMATE_DEFAULT_WORKSPACE`, `OPENAUTOMATE_STORAGE_ARTIFACTS_DIR`, `OPENAUTOMATE_LOGGING_DIR: /app/tmp/logs`, `OPENAUTOMATE_TRUSTED_PROXY_IP`, `ALERTMANAGER_WEBHOOK_SECRET`, `OPENAUTOMATE_GRID_BOOTSTRAP_TOKEN`, `OPENAUTOMATE_INITIAL_ADMIN_*` | Repo has `application-prod.properties` (no `-production.properties`); `OpenAutomateProperties` binds `default-workspace`, `storage.artifacts-dir`, `logging.dir` rather than `PROJECTS_DIR`/`ARTIFACTS_DIR`; `TomcatTrustedProxyConfiguration` requires `OPENAUTOMATE_TRUSTED_PROXY_IP`; `read_only: true` requires writable log path. |
| **D-05** | Workers `WORKER_ID`, `CONTROL_PLANE_URL`, `RABBITMQ_WORKER_01..03`, `/tmp/worker-heartbeat.alive` probe, `/opt/openautomate-worker/tmp` | `OPENAUTOMATE_WORKER_*` HTTP vars, `/opt/openautomate/worker/tmp`, omitted worker healthcheck | `WorkerProperties` binds `OPENAUTOMATE_WORKER_*`; workers run HTTP polling via `WorkerControlPlaneClient` (no RabbitMQ job consumer); `WorkerLifecycleManager` omits `/tmp/worker-heartbeat.alive` (`BLK-03`); `Dockerfile.worker` WORKDIR is `/opt/openautomate/worker`. |
| **D-06** | Prometheus `30d`, no rules mount; Grafana no dashboards mount; Alertmanager no `webhook_token` mount; Alloy without `--stability.level=experimental` or tmpfs WAL | Added `rules/`, `dashboards/`, `webhook_token` mounts; Prom `35d`; Alloy `--stability.level=experimental` + `--storage.path=/var/lib/alloy/data` tmpfs | Required by actual `prometheus.yml`, `recording_rules.yml` (Phase 07 SLO 2 >=35d), `dashboards.yml`, `alertmanager.yml`, and `config.alloy` (`otelcol.*`). |
| **D-07** | Nginx `wget /healthz`; Postgres `pg_isready`; RabbitMQ `ping`; Exporter `/` | `nginx -t && wget /healthz`; authenticated `pg_isready` + `psql SELECT 1`; `check_running`; `/metrics` | Aligns strictly with Prompt §8 non-process, genuine readiness checks. |

