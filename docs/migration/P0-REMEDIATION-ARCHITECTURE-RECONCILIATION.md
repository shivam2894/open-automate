# OpenAutomate — P0 Remediation: Architecture Reconciliation

> **Document Status**: Post-Remediation Authoritative Architecture Truth (`Revision 11B`)  
> **Replaces / Reconciles**: Pre-remediation conflicts across `PHASE-09-DOCKER-AND-DEPLOYMENT-ARCHITECTURE.md`, `PHASE-10-JENKINS-CICD-INTEGRATION.md`, `PHASE-11-CUTOVER-LOAD-TESTING-FAILURE-TESTING-AND-READINESS.md`, and live repository code.  
> **Verification Basis**: Directly observed from repository manifests, Java/TypeScript sources, Flyway migrations (`V1`–`V11`), and live 18-container Docker Compose runtime testing (`docker/docker-compose.yml` + `docker/docker-compose.mac-dev.yml`).

---

## 1. Reconciled Container & Network Topology (`18` Containers, `8` Bridge Networks)

Phase 09 originally documented `16` containers; during consolidated P0 remediation, explicit read-only Redis exporters were added for `redis-cache` and `redis-state` to satisfy Alertmanager rules and Grafana Dashboard 09 (`job=~"redis-.*"`), establishing an **18-container** canonical stack under project `openautomate`:

| Category | Container Name | Canonical Service Role / Verified Runtime State |
| :--- | :--- | :--- |
| **Edge Gateway** | `openautomate-nginx` | Non-root `nginx:1.27-alpine` (`101:101`), `CAP_NET_BIND_SERVICE` only, `read_only: true`, tmpfs UID `101:101` (`mode=0755`), serves decoupled static SPA via `/var/www/frontend/current`, terminates TLS, enforces HSTS/security headers, proxies `/api/` (HTTP + WebSocket), SSO-gates `/grafana/` (`$upstream_http_x_auth_user`), blocks `/api/v1/incidents/webhook` (`403`) & `/actuator/prometheus` (`403`). |
| **Control Plane** | `openautomate-control-plane` | Non-root `eclipse-temurin:21-jre-jammy` (`10001:10001`), executable `ROOT.war` (Spring Boot `4.1.2`, Java 21 LTS, embedded Tomcat 11), `read_only: true`, zero browsers, zero embedded Node SPA build, attached to 6 networks (`frontend`, `execution`, `datastore`, `telemetry-ingest`, `notification`, `management`), exposes zero host ports; management port `8081` isolated to `management-net` (`172.27.0.3:8081`). |
| **Workers (x3)** | `openautomate-worker-1`, `openautomate-worker-2`, `openautomate-worker-3` | Non-root `mcr.microsoft.com/playwright/java:v1.49.0-noble` (`10001:10001`, UID `worker-node-01`..`03`), `read_only: true`, `cap_drop: ALL`, `shm_size: 2gb`, `dumb-init`, pre-extracted Playwright Node driver at `/opt/openautomate/worker/playwright-driver` (`-Dplaywright.cli.dir`), IPv6 disabled (`1`), `/tmp/worker-heartbeat.alive` healthcheck, zero inbound ports, attached only to `execution-net`, `telemetry-ingest-net`, and `worker-egress-net`. |
| **Datastores (x4)** | `openautomate-postgres`, `openautomate-rabbitmq`, `openautomate-redis-cache`, `openautomate-redis-state` | `postgres:18.3-alpine` (`70:70`, volume `/var/lib/postgresql`, `01-init-identities.sh`), `rabbitmq:3.13-management-alpine` (`999:999`), `redis:7.2-alpine` (`999:999`, `:6379` `allkeys-lru` cache + `:6380` `noeviction` AOF state, `requirepass` via `0640` `redis.conf`, `REDISCLI_AUTH` healthcheck). |
| **Observability & Exporters (x9)** | `openautomate-prometheus`, `openautomate-grafana`, `openautomate-loki`, `openautomate-tempo`, `openautomate-alloy`, `openautomate-alertmanager`, `openautomate-postgres-exporter`, `openautomate-redis-cache-exporter`, `openautomate-redis-state-exporter` | Unified under `docker/observability/`. `postgres-exporter` updated to `v0.17.1` for PostgreSQL 18 compatibility; Alloy uses `--storage.path=/tmp/alloy` tmpfs (`uid=10001,gid=10001`) with zero `/var/run/docker.sock`; host `openautomate-node-exporter` (`172.25.0.1:9100`) remains a host systemd unit on AlmaLinux 10. |

### Network Bridge Name Reconciliation
- Linux kernel `IFNAMSIZ` limits interface/bridge names to **15 characters**. The legacy doc name `br-worker-egress` (`16` characters) caused Docker network creation failure on Linux; reconciled in `docker/docker-compose.yml` to **`br-wrk-egress`** (`13` characters). AlmaLinux 10 `DOCKER-USER` / `nftables` rules must target `br-wrk-egress`.

---

## 2. Database Role Separation & Active Flyway Chain (`V1`–`V11`)

- **Pre-Flyway Roles (`docker/postgres/init/01-init-identities.sh`)**:
  - `openautomate_admin` (`NOLOGIN` owner/governance role)
  - `openautomate_recovery` (`NOLOGIN` recovery governance role)
  - `openautomate_migrator` (`LOGIN INHERIT`, `GRANT openautomate_admin TO openautomate_migrator WITH SET TRUE`, owns Flyway DDL execution)
  - `openautomate_app` (`LOGIN NOINHERIT`, strict DML runtime role, prohibited from DDL)
  - `openautomate_exporter` (`LOGIN`, granted `pg_monitor` for Prometheus PostgreSQL Exporter)
- **Active Flyway Migrations (`backend/src/main/resources/db/migration/`)**:
  - `V1__init_openautomate_platform.sql` .. `V8__phase_08_audit_actor_classification_expansion.sql` (base schema + governance)
  - `V9__controlled_dev_admin_bootstrap_proc.sql` (controlled `DEV_ADMIN` bootstrap stored procedure + `platform_bootstrap_state` governance under `openautomate_admin`)
  - `V10__audit_fk_and_recovery_indexes.sql` (audit foreign keys & recovery indexes)
  - `V11__fix_serialize_dev_admin_mutations_security_definer.sql` (`ALTER FUNCTION openautomate_system.serialize_dev_admin_mutations() SECURITY DEFINER SET search_path = pg_catalog, pg_temp;`, allowing `openautomate_app` triggers on `user_platform_roles` to serialize via `platform_bootstrap_state` without direct table DML privileges)

---

## 3. Worker-to-Control-Plane Communication vs. RabbitMQ Topology

- **Control Plane Messaging (`openautomate-control-plane`)**: Retains RabbitMQ exchanges/queues (`RabbitMqTopologyConfiguration`, `OutboxRelayService`, `ControlPlaneInboxConsumer`, 8 queues observed live on `/api/v1/admin/queues` under `ROLE_DEV_ADMIN`).
- **Worker Runtime (`openautomate-worker-1..3`)**: `WorkerApplication` explicitly excludes `RabbitAutoConfiguration` (`@SpringBootApplication(exclude = {RabbitAutoConfiguration.class})`). Workers communicate exclusively via outbound HTTPS/HTTP polling (`/api/v1/grid/...`) using `OPENAUTOMATE_WORKER_*` environment variables and bearer `owk_` session tokens (`0` worker AMQP connections required).
- **Capability Envelope**: Both `pom.xml` (`1.49.0`) and `Dockerfile.worker` (`mcr.microsoft.com/playwright/java:v1.49.0-noble`) align on Playwright `1.49.0`. Under hardened container constraints (`read_only: true`, `noexec` `/tmp`, `cap_drop: ALL`), Chromium and WebKit report `ONLINE`, while headless Firefox SWGL fails closed within a bounded `10_000 ms` probe timeout (`WorkerCapabilityDetector`).

---

## 4. Nginx Edge Gateway, Actuator Isolation & Grafana SSO

- **Grafana SSO (`docker/nginx/conf.d/default.conf`)**:
  - `AuthController` emits `X-Auth-User` from `/api/v1/auth/verify-dev-admin`; Nginx reads `$upstream_http_x_auth_user` into `X-WEBAUTH-USER`.
  - Upstream proxy `proxy_pass http://grafana_backend;` (without trailing slash) preserves `GF_SERVER_SERVE_FROM_SUB_PATH=true` routing without redirect loops.
- **Actuator Security Isolation (`SecurityConfig.java` + Nginx)**:
  - Nginx allows `/actuator/health/readiness` and blocks external `/actuator/prometheus` (`403 Forbidden`).
  - `SecurityConfig.java` permits unauthenticated `GET /actuator/prometheus` **strictly** when `managementServerPort > 0 && request.getLocalPort() == managementServerPort` (`172.27.0.3:8081` on internal `management-net`). External `8080`/`443` requests to `/actuator/prometheus` receive `403`.

---

## 5. Host Operations & Deployment Orchestration (`DEP-02-P09-02..04`)

- Phase 10 (`Jenkinsfile`, `assemble_release_bundle.sh`, `orchestrate_deploy.sh`, `verify_gates.py`, `crash_reconcile.sh`) executes zero-downtime immutable `@sha256` deployments on the target host via SSH and detached `systemd-run --user`.
- `HostAgentClient` (`openautomate-host-agent` mTLS daemon) remains unimplemented in code (`HostAgentClient == null`); `GridCancellationWatchdogService` logs `DEFERRED_DEPENDENCY [BLK-12 / DEP-02-P09-02..04]` and fails closed without Docker socket mounts on the Control Plane or workers.

