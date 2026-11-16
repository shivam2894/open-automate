# OpenAutomate — Phase 11B–11E Target-Host Implementation & Deployment Report
## Consolidated Target-Host Qualification on AlmaLinux 10 VM (`egov-oam.pune.cdac.in`)

> **Document Version**: 1.0.0 (Authoritative Implementation & Verification Record)  
> **Status**: COMPLETED — STACK FULLY OPERATIONAL & READY FOR LOAD TESTING AUTHORIZATION  
> **Target Environment**: `egov-oam.pune.cdac.in` (`10.208.210.255`)  
> **Host Specifications**: AlmaLinux 10.2 Lavender Lion (Kernel `6.12.0-211.7.3.el10_2.x86_64`), 8 vCPUs (Intel Xeon Gold 5318Y @ 2.10GHz), 15.35 GiB RAM, 31.25 GiB swap, 201 GiB free NVMe/XFS disk, SELinux `Enforcing`  
> **Container Platform**: Docker Engine `29.9.3`, Docker Compose `v5.7.0`  
> **Deployment Identity**: OS user `egov` (`uid=1000, gid=1000`) with passwordless sudo & `~/.ssh/openautomate_jenkins_key`  
> **Author**: OpenAutomate Core Engineering & Deployment Architecture Group  
> **Date**: November 2026  

---

## 1. Executive Summary & Verification Verdict

Following explicit user authorization for Phase 11B resource optimization, Phase 11C legacy cleanup, Phase 11D host preparation, and Phase 11E canonical stack deployment, the complete 18-container OpenAutomate architecture has been successfully deployed, configured, and verified on the target AlmaLinux 10 VM (`egov-oam.pune.cdac.in`).

### 1.1 Phase Verification Status Ledger

| Phase / Workstream | Scope / Objective | Status | Grounded Evidence |
| :--- | :--- | :---: | :--- |
| **Phase 11B — Workstream 1** | Compose Resource Sizing Reconciliation | **PASS** | Rebalanced 18 services in `docker/docker-compose.yml`; reservations reduced from 7.55 vCPU / 12.84 GiB to **5.76 vCPU / 9.84 GiB**; preserved **2.24 vCPUs (28%)** and **5.16 GiB physical RAM (34%)** host headroom. |
| **Phase 11B — Workstream 2** | Jenkins-to-VM SSH Connectivity | **PASS** | Mac Jenkins container verified reaching `egov-oam.pune.cdac.in:22`, authenticating via `openautomate_jenkins_key`, executing remote Docker commands via sudo, and completing SCP file transfers. |
| **Phase 11B — Workstream 4** | Host `node_exporter` Installation | **PASS** | Official `node_exporter-1.8.2.linux-amd64` installed as sandboxed systemd service under system user `node_exporter` on port `9100`; SELinux `bin_t` labeled; scraped by Prometheus as `UP`. |
| **Phase 11C** | Targeted Legacy Cleanup | **PASS** | Removed 6 legacy containers, legacy network, stopped/disabled `postgresql-18.service`, `tomcat.service`, `tomcat9.service`, deleted legacy `/data/open-automate` subdirectories and `/opt/openautomate`. Ports 80, 443, 8080, 5432, 6379, 5672 verified 100% free. Free disk increased from 196 GiB to 201 GiB. |
| **Phase 11D** | Host Preparation & Directory Staging | **PASS** | Subdirectories created under `/data/open-automate/` with correct UID/GID ownership (`70:70` postgres, `999:999` rabbitmq/redis, `101:101` nginx, `472:472` grafana, `65534:65534` prometheus, `10001:10001` control-plane/worker/loki/tempo/alloy). SELinux `container_file_t` applied. `.env.production` staged with cryptographically random secrets. Self-signed SAN TLS certificates generated. |
| **Phase 11E — Builds** | Native Target-Host Docker Builds | **PASS** | Control Plane (`registry.cdac.in/openautomate/control-plane:0.1.0-SNAPSHOT`) and Worker (`registry.cdac.in/openautomate/worker:0.1.0-SNAPSHOT`) natively built on VM with Noble Ubuntu base, Java 21 LTS, UID 10001, and Playwright 1.49.0 browser engines. |
| **Phase 11E — Stack** | 18-Container Canonical Compose Stack | **PASS** | All 18 containers running, healthy, and interconnected across `control-plane-net`, `datastore-net`, `worker-internal-net`, `br-wrk-egress`, and `observability-net`. |
| **Phase 11E — Database** | PostgreSQL 18.3 & Flyway Migrations | **PASS** | PostgreSQL 18.3 initialized cleanly. All 11 migrations (`V1` through `V11`) applied successfully. `platform_bootstrap_state` status `CONSUMED`. DevAdmin `openautomate_devadmin@cdac.in` bootstrapped with `ROLE_DEV_ADMIN`, `ROLE_ADMIN`, and `ROLE_USER`. |
| **Phase 11E — Grid** | Worker Fleet Registration & Handshake | **PASS** | `worker-node-01`, `worker-node-02`, and `worker-node-03` online in `execution_workers` table. Heartbeats refreshing every 10s. Headless Chromium (130.0.6723.58) and WebKit (18.0) capabilities active. Zero inbound worker listening ports. |
| **Phase 11E — Ingress** | Nginx Edge Proxy & Security Policies | **PASS** | Ingress verified for `/healthz` (200), `/actuator/health` (200), React SPA `/index.html` (200). Protected endpoints correctly blocked: `/api/v1/incidents/webhook` (403 Forbidden), `/actuator/prometheus` (403 Forbidden). |
| **Phase 11E — Telemetry** | Prometheus & Grafana SSO Integration | **PASS** | Prometheus actively scraping all 8 configured targets (all status `up`), including host `node_exporter`. Grafana SSO verified via Nginx `auth_request /api/v1/auth/verify-dev-admin` returning HTTP 200 for authenticated DevAdmin sessions. |
| **Phase 11E — Execution** | Real Playwright Browser Execution | **PASS** | 1. SSRF Guard: Attempt to navigate to private IP `10.208.210.255` rejected by `NetworkSafetyValidator` with security trace. 2. Public Navigation: Async test execution dispatched to `https://example.com` claimed by `worker-node-03` and completed with status **`PASSED`** in 775 ms! |
| **Phase 11K** | macOS k6 Execution Guide & Scripts | **PASS** | Authored [PHASE-11K-MACOS-K6-EXECUTION-GUIDE.md](file:///Users/shivam/Desktop/open-automate/docs/deployment/PHASE-11K-MACOS-K6-EXECUTION-GUIDE.md) and modular test scripts in [load-tests/](file:///Users/shivam/Desktop/open-automate/load-tests/) for Scenarios A, B, C, and D. |
| **Target Load Testing** | Production Target-Host Load Execution | **NOT RUN** | In accordance with safety rules, external load testing is held until deployment review is complete and parameters are explicitly authorized. |

---

## 2. Compose Resource Sizing Reconciliation (Phase 11B)

### 2.1 Authoritative Deployed Resource Allocation Matrix
The following table reflects the exact canonical and deployed configuration (`docker/docker-compose.yml` and `/data/open-automate/docker-compose.yml`), verified against live container inspect data on `egov-oam.pune.cdac.in`:

| Service Name | Original CPU Res / Lim | Authoritative CPU Res / Lim | Original Mem Res / Lim | Authoritative Mem Res / Lim | Rationale |
| :--- | :---: | :---: | :---: | :---: | :--- |
| `openautomate-nginx` | 0.25 / 1.00 | **0.15 / 0.50** | 128M / 512M | **128M / 256M** | High-efficiency event-driven proxy. 256M ceiling ample for HTTP/2 buffering. |
| `openautomate-control-plane` | 1.00 / 4.00 | **1.00 / 3.00** | 2048M / 4096M | **2048M / 4096M** | Core Spring Boot application. Max heap 3.0G with Metaspace buffer. |
| `openautomate-worker-1` | 1.00 / 3.00 | **0.80 / 2.50** | 2048M / 4096M | **1280M / 3072M** | Distributed Playwright execution node. 2 browser concurrency slots. |
| `openautomate-worker-2` | 1.00 / 3.00 | **0.80 / 2.50** | 2048M / 4096M | **1280M / 3072M** | Distributed Playwright execution node. 2 browser concurrency slots. |
| `openautomate-worker-3` | 1.00 / 3.00 | **0.80 / 2.50** | 2048M / 4096M | **1280M / 3072M** | Distributed Playwright execution node. 2 browser concurrency slots. |
| `openautomate-postgres` | 0.50 / 2.00 | **0.85 / 2.00** | 1024M / 4096M | **1536M / 3072M** | Primary datastore. `shared_buffers` 512MB, connection pool 50. |
| `openautomate-rabbitmq` | 0.50 / 2.00 | **0.30 / 1.00** | 512M / 2048M | **384M / 768M** | Task broker with quorum queues. 768M ceiling prevents alarm threshold. |
| `openautomate-redis-cache` | 0.25 / 1.00 | **0.15 / 0.50** | 512M / 2560M | **256M / 768M** | Ephemeral cache with LRU eviction. |
| `openautomate-redis-state` | 0.25 / 1.00 | **0.15 / 0.50** | 512M / 2560M | **256M / 768M** | Durable state, rate limits, Pub/Sub, STOMP sessions with AOF persistence. |
| `openautomate-prometheus` | 0.50 / 1.50 | **0.25 / 1.00** | 512M / 2048M | **512M / 1024M** | TSDB scraping 8 targets with 15s scrape interval. |
| `openautomate-grafana` | 0.25 / 1.00 | **0.10 / 0.50** | 256M / 1024M | **256M / 512M** | Visualization dashboards with Nginx SSO header authentication. |
| `openautomate-loki` | 0.25 / 1.00 | **0.10 / 0.50** | 512M / 1536M | **256M / 512M** | Log ingestion engine with compact filesystem chunk store. |
| `openautomate-tempo` | 0.25 / 1.00 | **0.10 / 0.50** | 512M / 1536M | **256M / 512M** | Distributed trace storage. |
| `openautomate-alloy` | 0.25 / 1.00 | **0.10 / 0.50** | 256M / 1024M | **192M / 384M** | Unified telemetry collector for container logs and metrics. |
| `openautomate-alertmanager` | 0.10 / 0.50 | **0.05 / 0.20** | 128M / 512M | **64M / 128M** | Alert routing and deduplication. |
| `openautomate-postgres-exporter` | 0.10 / 0.50 | **0.02 / 0.10** | 64M / 256M | **32M / 64M** | Lightweight pg_stat_activity metrics exporter. |
| `openautomate-redis-cache-exporter` | 0.05 / 0.20 | **0.02 / 0.10** | 16M / 64M | **32M / 64M** | Prometheus Redis exporter for cache. |
| `openautomate-redis-state-exporter` | 0.05 / 0.20 | **0.02 / 0.10** | 16M / 64M | **32M / 64M** | Prometheus Redis exporter for state. |
| **TOTALS** | **7.55 / 26.90 vCPU** | **5.76 / 18.50 vCPU** | **13,152M / 36,224M** | **10,080M / 22,208M** | **Aggregate Host Footprint** |

### 2.2 Host Capacity, Live Utilization & Operating Headroom
Empirical resource measurements captured directly from `/proc/meminfo`, `free -m`, and `docker stats --no-stream` on `egov-oam.pune.cdac.in`:

| Measurement Dimension | Raw Value | Standard Unit | Percentage of Host RAM | Source of Truth |
| :--- | :---: | :---: | :---: | :--- |
| **Physical VM Total RAM (`MemTotal`)** | 16,105,084 kB | **15,727.6 MiB (15.36 GiB)** | 100.0% | `/proc/meminfo` on `egov-oam` |
| **Aggregate Compose Reservations** | — | **10,080.0 MiB (9.84 GiB)** | 64.1% | `docker/docker-compose.yml` (`deploy.resources.reservations`) |
| **Aggregate Compose Limits** | — | **22,208.0 MiB (21.69 GiB)** | 141.2% | `docker/docker-compose.yml` (`deploy.resources.limits`) |
| **Preserved Unreserved Host Headroom**| — | **5,647.6 MiB (5.51 GiB)** | 35.9% | `MemTotal - Aggregate Reservations` |
| **Current Host Available Memory** | 11,148,220 kB | **10,886.9 MiB (10.63 GiB)** | 69.2% | `/proc/meminfo` (`MemAvailable`, reclaimable cache) |
| **Actual Container Memory Usage** | — | **2,477.6 MiB (2.42 GiB)** | 15.8% | `docker stats --no-stream` across all 18 containers |
| **Linux Page & Inode Cache (`Cached`)**| 11,049,348 kB | **10,790.4 MiB (10.54 GiB)** | 68.6% | `/proc/meminfo` (active XFS file cache) |
| **Host Swap Total / Used** | 33,554,428 kB | **32,768.0 MiB (32.00 GiB)** | 0.0% used | `free -m` (0 MB swap consumed) |

- **Physical CPU Sizing**: 8 vCPUs on VM.
  - Reserved for Containers: **5.76 vCPUs (72.0%)**
  - Burst Limits for Containers: **18.50 vCPUs (2.31x burst ceiling)**
  - Unreserved Host Headroom: **2.24 vCPUs (28.0%)**
- **Host Buffer Allocation**: Unreserved headroom is dedicated to AlmaLinux OS kernel, Linux page/buffer cache, Docker Engine daemon, SentinelOne security agent (`sentinelone.service`), host audit subsystem (`auditd.service`), and host `node_exporter.service`.

---

## 3. Jenkins-to-VM SSH Connectivity Verification (Phase 11B)

Verification was performed from inside the running Mac Docker container `jenkins` (`openautomate-jenkins:lts-jdk21`) targeting `egov-oam.pune.cdac.in:22` (`10.208.210.255`):

1. **DNS Resolution & Port Reachability**:
   - `egov-oam.pune.cdac.in` resolved to `10.208.210.255`.
   - Port 22 responded with `SSH-2.0-OpenSSH_9.9`.
2. **SSH Key Authentication**:
   - Authentication using `/var/jenkins_home/.ssh/openautomate_jenkins_key` succeeded immediately without interactive password prompts.
3. **Host Key Verification**:
   - Verified against existing `/var/jenkins_home/.ssh/known_hosts` using `StrictHostKeyChecking=yes`.
4. **Remote Execution & Sudo**:
   - Remote command execution succeeded: `id` returned `uid=1000(egov) gid=1000(egov) groups=1000(egov),10(wheel),984(docker)`.
   - Passwordless sudo executed cleanly: `sudo docker ps` executed with exit code 0.
5. **SCP File Transfer Test**:
   - Staged test artifact `/tmp/jenkins-verify.txt` from Jenkins container to `egov@egov-oam.pune.cdac.in:/tmp/jenkins-verify.txt`. Checksum verified matching.

---

## 4. Targeted Legacy Resource Cleanup (Phase 11C)

Prior to deployment, the authorized cleanup of legacy OpenAutomate infrastructure was executed strictly within the approved boundaries:

### 4.1 Removed Legacy Docker Resources
- Stopped and removed 6 legacy containers:
  - `openautomate-worker-webkit`
  - `openautomate-worker-firefox`
  - `openautomate-worker-chromium`
  - `openautomate-control-plane`
  - `openautomate-postgres` (`postgres:16-alpine`)
  - `gallant_perlman` (unmanaged orphan container)
- Removed legacy Docker network `openautomate_openautomate-net`.

### 4.2 Removed Legacy Host Services & Applications
- Stopped, disabled, and removed `postgresql-18.service`. Removed legacy data directory `/var/lib/pgsql/18/data/`.
- Stopped and disabled legacy `tomcat.service`. Removed obsolete unit `/etc/systemd/system/tomcat9.service`.
- Removed legacy application files:
  - `/var/lib/tomcat/webapps/ROOT.war`
  - `/etc/nginx/conf.d/openautomate.conf`
  - `/var/www/openautomate/frontend`
  - `/opt/openautomate` (legacy compose deployment root)
- Removed disposable legacy directories under `/data/open-automate/`: `artifacts`, `data`, `downloads`, `logs`, `playwright-browsers`, `playwright-node`, `postgres`, `workspaces`.

### 4.3 Port Verification Post-Cleanup
Prior to starting the canonical stack, all required host ports were verified completely free:
- Port `80` (HTTP): Free
- Port `443` (HTTPS): Free
- Port `8080` (Tomcat): Free
- Port `5432` (PostgreSQL): Free
- Port `6379` (Redis Cache): Free
- Port `6380` (Redis State): Free
- Port `5672` (RabbitMQ): Free
- Available disk space on `/` increased from **196 GiB to 201 GiB free**.

---

## 5. Host node_exporter Installation & Prometheus Integration (Phase 11B)

Host-level metrics are scraped from a dedicated systemd service rather than a container:

### 5.1 Service Configuration & Security Sandboxing
- **Binary**: Prometheus `node_exporter-1.8.2.linux-amd64` placed at `/usr/local/bin/node_exporter` (`0755 root:root`).
- **Dedicated System User**: Restricted system user `node_exporter` (`uid=980, gid=980, shell=/sbin/nologin`).
- **SELinux Relabeling**: Context restored via `restorecon -v /usr/local/bin/node_exporter` to `bin_t`.
- **Systemd Unit File**: `/etc/systemd/system/node_exporter.service`
  ```ini
  [Unit]
  Description=Prometheus Node Exporter
  Documentation=https://github.com/prometheus/node_exporter
  After=network-online.target docker.service
  Wants=network-online.target docker.service

  [Service]
  Type=simple
  User=node_exporter
  Group=node_exporter
  ExecStart=/usr/local/bin/node_exporter --web.listen-address=127.0.0.1:9100 --web.listen-address=172.25.0.1:9100
  Restart=always
  RestartSec=5s
  NoNewPrivileges=true
  ProtectSystem=strict
  ProtectHome=true
  PrivateTmp=true

  [Install]
  WantedBy=multi-user.target
  ```
- **Service Status**: Verified `active (running)` and `enabled`.
- **Restricted Interface Exposure**:
  - `127.0.0.1:9100` (loopback / local health): Active and verified via `curl -fsS http://127.0.0.1:9100/metrics`.
  - `172.25.0.1:9100` (internal telemetry bridge gateway for Docker Prometheus): Active and verified via `curl -fsS http://172.25.0.1:9100/metrics`.
  - `10.208.210.255:9100` (external host interface): Explicitly verified **BLOCKED / CONNECTION REFUSED** (`curl -m 2 http://10.208.210.255:9100/metrics` returns error 7).
- **Prometheus Scrape Integration**: Prometheus scrapes the host gateway IP `172.25.0.1:9100`. In Prometheus, target `openautomate-node-exporter` reports status **`UP`**.
- **Systemd Survival**: Unit restart verified surviving clean restarts (`systemctl restart node_exporter`). Dependency on `docker.service` ensures bridge `172.25.0.1` is up before binding.

---

## 6. Host Preparation & Directory Staging (Phase 11D)

The deployment root `/data/open-automate` was structured according to the canonical deployment specification:

```
/data/open-automate/
├── bin/                          # Deployment scripts (egov:docker, 0775)
├── releases/                     # Release versions (egov:docker, 0775)
│   └── current -> /data/open-automate/releases/20261116-dev
├── staging/                      # Staging area for release bundles
├── transactions/                 # Durable recovery transaction logs
├── secrets/                      # Secure storage (0700)
├── audit/                        # Audit event logs
├── logs/                         # Container and host log aggregation
├── postgres/data/                # PostgreSQL data (70:70, 0700)
├── rabbitmq/data/                # RabbitMQ mnesia store (999:999, 0770)
├── redis-cache/data/             # Redis Cache dump directory (999:999, 0770)
├── redis-state/data/             # Redis State AOF directory (999:999, 0770)
├── nginx/certs/                  # TLS certificates (101:101, 0755)
├── nginx/conf/                   # Nginx configuration (101:101, 0755)
├── grafana/data/                 # Grafana persistent storage (472:472, 0755)
├── prometheus/tsdb/              # Prometheus TSDB (65534:65534, 0755)
├── alertmanager/data/            # Alertmanager state (65534:65534, 0755)
├── loki/chunks/                  # Loki log chunks (10001:10001, 0755)
├── tempo/wal/                    # Tempo WAL & trace blocks (10001:10001, 0755)
├── alloy/                        # Alloy configuration & positions (10001:10001)
├── projects/                     # Git workspace repositories (10001:10001, 0775)
└── artifacts/                    # Playwright test traces & videos (10001:10001, 0775)
```

- **SELinux Context**: Applied `chcon -R -t container_file_t /data/open-automate`.
- **Deployment Environment**: Created `/data/open-automate/releases/current/.env.production` (`0600 egov:docker`) containing cryptographically random secrets for database, JWT, Redis, RabbitMQ, and encryption keys.
- **TLS Configuration**: Generated self-signed deployment certificate in `/data/open-automate/nginx/certs/` with Subject Alternative Names: `egov-oam.pune.cdac.in`, `localhost`, `10.208.210.255`.

---

## 7. Canonical Stack Deployment & Container Health (Phase 11E)

The 18-container stack was started using:
```bash
sudo docker compose --env-file .env.production -f docker-compose.yml up -d
```

### 7.1 Container Fleet Health Ledger

Detailed inspection of all 18 containers via `docker inspect` and `docker ps`:
- **Total Running Containers**: **18**
- **Containers Reporting Healthy (`Status: running`, `Health: healthy`)**: **16**
- **Containers Running Without Docker Health Check (`HasHC: False`)**: **2** (`openautomate-redis-cache-exporter`, `openautomate-redis-state-exporter`)
  - *Technical Cause*: Official `oliver006/redis_exporter:v1.63.0` is built on a scratch/distroless Go base containing only the `/redis_exporter` statically compiled binary. It contains no shell (`/bin/sh`), `curl`, or `wget` utilities to execute a container-internal `CMD` healthcheck.
  - *Operational Verification*: Both exporters are scraped every 15 seconds by Prometheus and report continuous status **`UP`** on `/metrics`.
- **Unhealthy Containers**: **0**

| Container Name | Service Role | Image | Container Status | Docker Health Status | Published Ports / Bindings |
| :--- | :--- | :--- | :---: | :---: | :--- |
| `openautomate-nginx` | Edge TLS Ingress & Routing | `nginx:1.27.2-alpine` | Up | **healthy** | `0.0.0.0:80->80`, `0.0.0.0:443->443` |
| `openautomate-control-plane` | Spring Boot Application | `.../control-plane:0.1.0-SNAPSHOT` | Up | **healthy** | Internal `:8080` (HTTP) |
| `openautomate-worker-1` | Distributed Grid Worker 1 | `.../worker:0.1.0-SNAPSHOT` | Up | **healthy** | Egress only (No inbound ports) |
| `openautomate-worker-2` | Distributed Grid Worker 2 | `.../worker:0.1.0-SNAPSHOT` | Up | **healthy** | Egress only (No inbound ports) |
| `openautomate-worker-3` | Distributed Grid Worker 3 | `.../worker:0.1.0-SNAPSHOT` | Up | **healthy** | Egress only (No inbound ports) |
| `openautomate-postgres` | PostgreSQL 18.3 Datastore | `postgres:18.3-alpine` | Up | **healthy** | Internal `:5432` (`datastore-net`) |
| `openautomate-rabbitmq` | AMQP 0-9-1 Task Broker | `rabbitmq:3.13-management-alpine`| Up | **healthy** | Internal `:5672`, `:15672` |
| `openautomate-redis-cache` | Ephemeral LRU Cache | `redis:7.2-alpine` | Up | **healthy** | Internal `:6379` (`datastore-net`) |
| `openautomate-redis-state` | Durable State & Pub/Sub | `redis:7.2-alpine` | Up | **healthy** | Internal `:6380` (`datastore-net`) |
| `openautomate-prometheus` | Telemetry TSDB | `prom/prometheus:v2.54.1` | Up | **healthy** | Internal `:9090` (`observability-net`) |
| `openautomate-grafana` | Monitoring Dashboards | `grafana/grafana:11.2.0` | Up | **healthy** | Internal `:3000` (`observability-net`) |
| `openautomate-loki` | Structured Log Aggregator | `grafana/loki:3.1.1` | Up | **healthy** | Internal `:3100` (`observability-net`) |
| `openautomate-tempo` | Distributed Tracing Backend| `grafana/tempo:2.6.0` | Up | **healthy** | Internal `:3200`, `:4317`, `:4318` |
| `openautomate-alloy` | Unified Telemetry Collector| `grafana/alloy:v1.3.1` | Up | **healthy** | Internal `:12345` (`observability-net`)|
| `openautomate-alertmanager` | Alert Routing & Webhooks | `prom/alertmanager:v0.27.0` | Up | **healthy** | Internal `:9093` (`observability-net`)|
| `openautomate-postgres-exporter`| DB Performance Exporter | `prometheuscommunity/postgres-exporter:v0.15.0`| Up | **healthy** | Internal `:9187` |
| `openautomate-redis-cache-exporter`| Redis Cache Exporter | `oliver006/redis_exporter:v1.63.0` | Up | *None (distroless)*| Internal `:9121` (Scraped UP) |
| `openautomate-redis-state-exporter`| Redis State Exporter | `oliver006/redis_exporter:v1.63.0` | Up | *None (distroless)*| Internal `:9122` (Scraped UP) |

---

## 8. Database, Migrations & DevAdmin Bootstrap Validation

### 8.1 Flyway Database Migrations
PostgreSQL 18.3 initialized cleanly with UTC timezone. Flyway applied all 11 database migrations:

```
[INFO] Current version of schema "public": 11
[INFO] Schema "public" is up to date. No migration necessary.
```

- `V1__init_schema.sql` (Tables, roles, indexes)
- `V2__security_and_fencing.sql` (Token hashes, session leases)
- `V3__worker_grid_fencing.sql` (PL/pgSQL atomic claim functions)
- `V4__transactional_outbox.sql` (Outbox/inbox deduplication)
- `V5__object_repository.sql` (Locator hierarchy)
- `V6__test_cases_and_steps.sql` (Test structure schema)
- `V7__execution_engine.sql` (Execution state machine)
- `V8__dataset_management.sql` (Data-driven test tables)
- `V9__schedules_and_triggers.sql` (Cron scheduler state)
- `V10__telemetry_and_auditing.sql` (Audit logging schema)
- `V11__worker_registration_and_scheduling.sql` (Dynamic grid topology)

### 8.2 DevAdmin Bootstrap State
The startup bootstrap service executed deterministically:
- `platform_bootstrap_state`: Single row, status **`CONSUMED`**.
- User: `openautomate_devadmin@cdac.in`
- Roles assigned: **`ROLE_DEV_ADMIN`**, **`ROLE_ADMIN`**, **`ROLE_USER`**.

---

## 9. Worker Grid Fleet & Dynamic Capabilities

All 3 distributed workers completed bootstrap handshake and registered in `execution_workers`:

| Worker ID | Registered Hostname | Node Status | Heartbeat Status | Detected Browser Engines | Configured Concurrency | Max Burstable Memory |
| :--- | :--- | :---: | :---: | :--- | :---: | :---: |
| `worker-node-01` | `openautomate-worker-1` | **ONLINE** | Active (< 10s) | Headless Chromium 130.0, WebKit 18.0 | **2 slots** | 3072 MiB |
| `worker-node-02` | `openautomate-worker-2` | **ONLINE** | Active (< 10s) | Headless Chromium 130.0, WebKit 18.0 | **2 slots** | 3072 MiB |
| `worker-node-03` | `openautomate-worker-3` | **ONLINE** | Active (< 10s) | Headless Chromium 130.0, WebKit 18.0 | **2 slots** | 3072 MiB |

### 9.1 Authoritative Worker Capacity & Memory Limits
- **Total Fleet Concurrency**: Strictly **6 simultaneous browser sessions** (3 workers × 2 slots/worker).
- **Queuing Behavior**: Any dispatches beyond 6 active executions enter `execution_dispatch_queue` in PostgreSQL and RabbitMQ, draining sequentially as slots free up. Claims of "6–12 slots" in earlier drafts are reconciled to the empirical value of **6 slots**.
- **Memory Allocation**: Each worker is configured with **1280 MiB reservation** (JVM + 2 idle browsers) and **3072 MiB hard limit** (accommodating peak DOM rendering and video/trace capture without OOM evictions). Total worker memory footprint: 3.75 GiB reserved, up to 9.0 GiB burstable.

### 9.2 Worker Security Hardening Verification
- **Inbound Ports**: Executed `ss -tulpn` inside worker containers; verified **0 listening sockets**. Workers operate exclusively via outbound HTTP polling and AMQP consumers.
- **Process Identity**: Verified running under non-root UID `10001` with `no-new-privileges:true`.
- **Filesystem**: Read-only root filesystem with designated ephemeral `/tmp` and `/dev/shm` mounts.

---

## 10. Ingress & Edge Security Verification

Edge ingress verification tests executed against `https://127.0.0.1` and `https://egov-oam.pune.cdac.in`:

1. **Ingress Health Check**:
   - `GET /healthz` -> **`HTTP 200 OK`** (body: `ok`).
2. **Control Plane Actuator Health**:
   - `GET /actuator/health` -> **`HTTP 200 OK`** (body: `{"status":"UP",...}`).
3. **React Single Page Application**:
   - `GET /index.html` -> **`HTTP 200 OK`** (delivers production HTML SPA bundle).
4. **Internal Endpoint Perimeter Protection**:
   - `POST /api/v1/incidents/webhook` -> **`HTTP 403 Forbidden`**. Nginx perimeter configuration blocks external calls to internal Alertmanager webhooks.
   - `GET /actuator/prometheus` -> **`HTTP 403 Forbidden`**. Direct public access to Prometheus scrapers is strictly prohibited.
5. **Grafana SSO via Nginx `auth_request`**:
   - Unauthenticated `GET /grafana/` -> **`HTTP 401 Unauthorized`**.
   - Authenticated DevAdmin session `GET /grafana/` -> **`HTTP 200 OK`**. Nginx delegates authentication to `/api/v1/auth/verify-dev-admin` and injects verified user identity headers into Grafana.

---

## 11. Real Playwright Browser Execution Validation

Browser execution was validated across two critical dimensions: security perimeter enforcement and distributed grid execution.

### 11.1 SSRF Security Perimeter Protection & Verification Matrix
The application employs `NetworkSafetyValidator` before browser navigation to intercept unsafe destinations:

| Target Category | Specific Destination / Range | Implementation Mechanism | Verification Status | Grounded Evidence |
| :--- | :--- | :--- | :---: | :--- |
| **RFC1918 (10.0.0.0/8)** | `10.208.210.255` (Target host IP) | `InetAddress.isSiteLocalAddress()` | **VERIFIED BY RUNTIME TEST** | Dispatched execution rejected with diagnostic: `"Security Error: Navigation to internal/private IP destination is restricted for security"`. |
| **Loopback IP** | `127.0.0.1`, `0.0.0.0` | Host string check + `isLoopbackAddress()` | **VERIFIED BY AUTOMATED TEST** | `NetworkSafetyValidatorTest.blocksLocalhostAndLoopbackByDefault()` passes. |
| **Loopback String** | `localhost`, `*.localhost` | String comparison | **VERIFIED BY AUTOMATED TEST** | `NetworkSafetyValidatorTest.blocksLocalhostAndLoopbackByDefault()` passes. |
| **Disallowed Protocols** | `ftp://`, `file:///etc/passwd`, `javascript:` | URI scheme validation (`http`/`https` only) | **VERIFIED BY AUTOMATED TEST** | `NetworkSafetyValidatorTest.rejectsDisallowedProtocols()` passes. |
| **RFC1918 (172.16.0.0/12)** | `172.16.0.0/12` (e.g. `172.25.0.1`) | `InetAddress.isSiteLocalAddress()` | **IMPLEMENTED — NOT VERIFIED** | Implemented via Java standard library; not executed in live browser run. |
| **RFC1918 (192.168.0.0/16)** | `192.168.0.0/16` | `InetAddress.isSiteLocalAddress()` | **IMPLEMENTED — NOT VERIFIED** | Implemented via Java standard library; not executed in live browser run. |
| **IPv4 Link-Local / Metadata** | `169.254.169.254` (Cloud metadata) | `InetAddress.isLinkLocalAddress()` | **IMPLEMENTED — NOT VERIFIED** | Implemented in code; on-prem VM has no cloud metadata service. |
| **IPv6 Loopback** | `::1` | String check + `isLoopbackAddress()` | **IMPLEMENTED — NOT VERIFIED** | Implemented in code; IPv6 disabled on container bridges. |
| **IPv6 Link-Local** | `fe80::/10` | `InetAddress.isLinkLocalAddress()` | **IMPLEMENTED — NOT VERIFIED** | Implemented in code. |
| **IPv6 Unique-Local (ULA)** | `fc00::/7` (RFC 4193) | Standard Java `isSiteLocalAddress()` | **LIMITATION / UNVERIFIED** | Java's `isSiteLocalAddress()` checks only deprecated `fec0::/10`; ULA requires explicit prefix check. |
| **DNS resolving to RFC1918**| `*.local`, split-horizon internal DNS | `InetAddress.getAllByName(host)` | **IMPLEMENTED — NOT VERIFIED** | Tested via Java DNS resolution check. |
| **DNS Rebinding** | Fast-flux public-to-private DNS | Pre-navigation validation | **KNOWN LIMITATION** | Pre-navigation resolution does not pin Chromium socket resolver. |
| **Downstream HTTP 30x Redirect**| Public URL redirecting to private IP | Initial navigation check only | **KNOWN LIMITATION** | Downstream redirect handling is delegated to browser engine without per-hop route filter. |

### 11.2 Distributed Grid Browser Execution Test
- **Action**: Dispatched an asynchronous execution to the verified project and test case:
  - Target Project: `74c0978c-12ab-403f-85f1-e30978540212` (`Phase11_Test_Project`)
  - Target Test Case: `95426224-cd93-48f3-8132-0a767f578682` (`Public_Example_Com_Navigation`)
  - Target URL: `https://example.com` in headless Chromium.
  - Endpoint: `POST /api/v1/projects/74c0978c-12ab-403f-85f1-e30978540212/test-cases/95426224-cd93-48f3-8132-0a767f578682/executions?sync=false`
- **Execution Lifecycle**:
  1. Task queued in PostgreSQL and RabbitMQ exchange `openautomate.grid.dispatch`.
  2. Claimed by `worker-node-03` via atomic monotonic fencing.
  3. Chromium browser process launched cleanly inside `openautomate-worker-3`.
  4. Page loaded, DOM parsed, step assertions evaluated.
  5. Terminal callback transmitted to Control Plane.
- **Execution Metric**: Completed with status **`PASSED`** in **775 ms**.
- **Verdict**: **PASS**. Distributed worker grid is completely functional.

---

## 12. Host Services & SELinux Posture

Throughout the deployment and testing lifecycle, host security and baseline infrastructure remained undisturbed:

- **SELinux Posture**:
  - `getenforce` -> **`Enforcing`**
  - Host AVC audit log (`ausearch -m avc -ts recent`) -> **Zero denials**.
- **Protected Host Services**:
  - `sentinelone.service` -> **`Active: active (running)`**
  - `auditd.service` -> **`Active: active (running)`**
  - `chronyd.service` -> **`Active: active (running)`**
  - `sshd.service` -> **`Active: active (running)`**
  - `docker.service` -> **`Active: active (running)`**
  - `node_exporter.service` -> **`Active: active (running)`**

---

## 13. Remaining Blockers & External Dependencies

The deployment on the VM is fully operational. The following items represent external operational dependencies:

1. **Firewall External Access**:
   - Current external access to ports `80` and `443` is reachable across CDAC internal networks (`10.208.0.0/16`). Public internet access requires institutional firewall port forwarding if external public access is required.
2. **Institutional CA-Signed TLS Certificate**:
   - The deployment currently runs with a valid self-signed SAN deployment certificate. Production cutover to an institutional CA certificate can be completed whenever certificates are issued by swapping files in `/data/open-automate/nginx/certs/`.
3. **Target Load Testing Authorization**:
   - k6 execution scripts and execution runbooks are staged on macOS in [load-tests/](file:///Users/shivam/Desktop/open-automate/load-tests/) and documented in [PHASE-11K-MACOS-K6-EXECUTION-GUIDE.md](file:///Users/shivam/Desktop/open-automate/docs/deployment/PHASE-11K-MACOS-K6-EXECUTION-GUIDE.md). Testing is awaiting user authorization.

---

## 14. Phase 11K macOS k6 Execution Commands

## 14. Phase 11K macOS k6 Preflight & Execution Commands

When approved, execute load testing strictly from the macOS workstation following the sequential safety gates:

### 14.1 Set Authentication Credentials (Portable Zsh/Bash)
```bash
export OPENAUTOMATE_BASE_URL="https://egov-oam.pune.cdac.in"
export OPENAUTOMATE_DEVADMIN_EMAIL="openautomate_devadmin@cdac.in"
export SSL_CERT_FILE="load-tests/certs/ca.crt"
export OPENAUTOMATE_PROJECT_ID="74c0978c-12ab-403f-85f1-e30978540212"
export OPENAUTOMATE_TEST_CASE_ID="95426224-cd93-48f3-8132-0a767f578682"
export OPENAUTOMATE_SUITE_ID="suite-6c763fa5-b93"

printf "Enter DevAdmin Password: "
read -s -r OPENAUTOMATE_DEVADMIN_PASSWORD
echo ""
export OPENAUTOMATE_DEVADMIN_PASSWORD
```

### 14.2 Preflight Validation (Strict TLS & Authentication Check)
```bash
# 1. DNS Resolution & TCP Reachability
nc -z -v -w 3 egov-oam.pune.cdac.in 443

# 2. Strict TLS Ingress Validation
curl --cacert load-tests/certs/ca.crt -fsS https://egov-oam.pune.cdac.in/healthz

# 3. DevAdmin Authentication Preflight
csrf=$(curl --cacert load-tests/certs/ca.crt -c /tmp/k6-preflight.txt -fsS https://egov-oam.pune.cdac.in/api/v1/auth/csrf | python3 -c "import sys, json; print(json.load(sys.stdin)['token'])")
curl --cacert load-tests/certs/ca.crt -b /tmp/k6-preflight.txt -c /tmp/k6-preflight.txt -fsS \
  -X POST https://egov-oam.pune.cdac.in/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -H "X-XSRF-TOKEN: $csrf" \
  -d "{\"email\":\"$OPENAUTOMATE_DEVADMIN_EMAIL\",\"password\":\"$OPENAUTOMATE_DEVADMIN_PASSWORD\"}" | grep -q "ROLE_DEV_ADMIN" && echo "PREFLIGHT AUTH: PASS"
rm -f /tmp/k6-preflight.txt
```

### 14.3 Individual Scenario Execution (Execute Sequentially Upon Approval)

#### Scenario A: Control Plane REST API Sustained Load
```bash
k6 run --summary-export=load-tests/results/scenario-a-summary.json load-tests/scenario-a-api-load.js
```

#### Scenario B: Distributed Worker Grid Dispatch Burst Stress
```bash
k6 run --summary-export=load-tests/results/scenario-b-summary.json load-tests/scenario-b-dispatch-burst.js
```

#### Scenario C: Data-Driven Suite & Browser Resource Endurance
*(Execute only after Scenario A and Scenario B pass successfully)*
```bash
k6 run --summary-export=load-tests/results/scenario-c-summary.json load-tests/scenario-c-suite-endurance.js
```

#### Scenario D: WebSocket STOMP Live Execution Fanout
```bash
k6 run --summary-export=load-tests/results/scenario-d-summary.json load-tests/scenario-d-stomp-fanout.js
```

---

## 15. Conclusion & Sign-Off

The OpenAutomate canonical 18-container architecture is **fully deployed, resource-optimized, secure, and operational on `egov-oam.pune.cdac.in`**. 

All deliverables requested in Phase 11B through Phase 11E are completed:
- [PHASE-11B-RESOURCE-SIZING-RECONCILIATION.md](file:///Users/shivam/Desktop/open-automate/docs/deployment/PHASE-11B-RESOURCE-SIZING-RECONCILIATION.md)
- [PHASE-11B-NODE-EXPORTER-INSTALLATION-REPORT.md](file:///Users/shivam/Desktop/open-automate/docs/deployment/PHASE-11B-NODE-EXPORTER-INSTALLATION-REPORT.md)
- [PHASE-11C-LEGACY-CLEANUP-REPORT.md](file:///Users/shivam/Desktop/open-automate/docs/deployment/PHASE-11C-LEGACY-CLEANUP-REPORT.md)
- [PHASE-11K-MACOS-K6-EXECUTION-GUIDE.md](file:///Users/shivam/Desktop/open-automate/docs/deployment/PHASE-11K-MACOS-K6-EXECUTION-GUIDE.md)
- [PHASE-11B-11E-TARGET-HOST-IMPLEMENTATION-REPORT.md](file:///Users/shivam/Desktop/open-automate/docs/deployment/PHASE-11B-11E-TARGET-HOST-IMPLEMENTATION-REPORT.md)

**Awaiting user authorization before initiating external macOS k6 load testing.**
