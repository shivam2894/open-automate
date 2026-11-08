# OpenAutomate — Container Infrastructure & Deployment Architecture
## Complete Docker & Multi-Service Deployment Specification (Revision 3.4)

> **Document Version**: 3.4.0 (Authoritative Master Specification)  
> **Status**: PROPOSED TECHNICAL DESIGN (PENDING EXECUTIVE APPROVAL)  
> **Scope**: Dockerfiles, Docker Compose, 16-Container Canonical Production Inventory, Zero-Inbound-Port Workers, Docker Socket Security, CPU Overcommit Analysis, and Storage Budget  
> **Target OS**: AlmaLinux 10 / RHEL 10 / Linux Containers (`/data/open-automate`)  
> **Author**: OpenAutomate Core Architecture Group  
> **Date**: November 2026

---

## 1. Container Infrastructure Topology (16 Canonical Containers + 2 Host Daemons)

Revision 3.4 establishes an enterprise-grade **15-container deployment topology** strictly enforcing worker inbound network isolation, Docker socket decoupling, and predictable CPU allocation on AlmaLinux 10:

```mermaid
flowchart TD
    subgraph HostSystem["AlmaLinux 10 Host System (/data/open-automate)"]
        subgraph HostEdge["Host Edge Layer"]
            HostNginx["Host-Installed Nginx Proxy\n(Ports 80 & 443 / SSL Edge Termination)"]
            HostOps["openautomate-host-ops-agent\n(Unix Domain Socket / Restricted Restarts)"]
        end

        subgraph DockerNetwork["Internal Bridge Network: openautomate-net (172.28.0.0/16)"]
            
            subgraph DataTier["Tier 1: Persistence & Ephemeral State"]
                Postgres["openautomate-postgres\npostgres:18-alpine\nPort: 5432 (Internal Only)"]
                Redis["openautomate-redis\nredis:7.2-alpine\nPort: 6379 (Internal Only)"]
                RabbitMQ["openautomate-rabbitmq\nrabbitmq:3.13-management-alpine\nPorts: 5672, 15672, 15692 (Internal Only)"]
            end

            subgraph ApplicationTier["Tier 2: Control Plane (Zero Docker Socket Access)"]
                ControlPlane["openautomate-control-plane\nopenautomate-control-plane:0.2.0\nPort: 127.0.0.1:8080:8080 (Loopback Published for Host Nginx)"]
            end

            subgraph WorkerTier["Tier 3: Distributed Browser Workers (ZERO Inbound Ports)"]
                WorkerChr["openautomate-worker-chromium-01\n(Zero Inbound Ports / Outbound OTLP)"]
                WorkerFF["openautomate-worker-firefox-01\n(Zero Inbound Ports / Outbound OTLP)"]
                WorkerWK["openautomate-worker-webkit-01\n(Zero Inbound Ports / Outbound OTLP)"]
            end

            subgraph ObservabilityTier["Tier 4: Centralized Telemetry & Governance"]
                Grafana["openautomate-grafana (11.3.0)\nPort: 3000 (Internal Only)"]
                Prometheus["openautomate-prometheus (v2.54.1)\nPort: 9090 (Internal Only)"]
                Loki["openautomate-loki (3.1.1)\nPort: 3100 (Internal Only)"]
                Tempo["openautomate-tempo (2.6.0)\nPorts: 4317, 3200 (Internal Only)"]
                Alloy["openautomate-alloy (v1.3.1)\nPort: 12345, 4317 (Internal Only)"]
                Alertmanager["openautomate-alertmanager (v0.27.0)\nPort: 9093 (Internal Only)"]
                cAdvisor["openautomate-cadvisor (v0.49.1)\nPort: 127.0.0.1:8080:8080 (Loopback Published for Host Nginx)"]
                NodeExp["openautomate-node-exporter (v1.8.2)\nPort: 9100 (Internal Only)"]
            end
        end

        subgraph PersistentVolumes["Host File Storage (/data/open-automate/)"]
            Vol_PG["/postgres (Database Files)"]
            Vol_RMQ["/rabbitmq (Durable Queues)"]
            Vol_Redis["/redis (AOF & Dump)"]
            Vol_Artifacts["/artifacts (Execution Traces, Videos & DLQ)"]
            Vol_Prom["/prometheus (TSDB Metrics)"]
            Vol_Loki["/loki (Compressed Log Chunks)"]
            Vol_Tempo["/tempo (Trace Blocks)"]
            Vol_Alloy["/alloy (positions.yaml)"]
        end
    end

    HostNginx -- "Reverse Proxy (172.28.0.5:8080)" --> ControlPlane
    HostNginx -- "Reverse Proxy /grafana (172.28.0.9:3000)" --> Grafana
    ControlPlane -- "Unix Socket (/run/openautomate/ops.sock)" --> HostOps
    Postgres --> Vol_PG
    RabbitMQ --> Vol_RMQ
    Redis --> Vol_Redis
    ControlPlane --> Vol_Artifacts
    Prometheus --> Vol_Prom
    Loki --> Vol_Loki
    Tempo --> Vol_Tempo
    Alloy --> Vol_Alloy
```

---

## 2. Authoritative 15-Container Inventory & Resource Matrix

Every container is explicitly budgeted with CPU limits, CPU shares, memory limits, and storage mounts:

| # | Container Name | Image & Pinned Tag | CPU Limit | CPU Shares | RAM Limit | RAM Reserve | Inbound Ports | Storage Mount |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **1** | `openautomate-postgres` | `postgres:18-alpine` | 2.0 Cores | 1024 | 2048 MB | 1024 MB | 5432 (Internal) | `/data/open-automate/postgres` |
| **2** | `openautomate-rabbitmq` | `rabbitmq:3.13-management-alpine` | 1.0 Core | 512 | 1024 MB | 512 MB | 5672, 15672, 15692 | `/data/open-automate/rabbitmq` |
| **3** | `openautomate-redis` | `redis:7.2-alpine` | 0.5 Cores | 256 | 512 MB | 256 MB | 6379 (Internal) | `/data/open-automate/redis` |
| **4** | `openautomate-control-plane` | `openautomate-control-plane:0.2.0` | 2.0 Cores | 1024 | 2048 MB | 1024 MB | 8080 (Internal) | `/data/open-automate/artifacts`, `/workspaces` |
| **5** | `openautomate-worker-chromium-01` | `openautomate-worker:0.2.0` | 1.5 Cores | 512 | 1536 MB | 768 MB | **ZERO** (None) | `/tmp/playwright-chromium` (tmpfs) |
| **6** | `openautomate-worker-firefox-01` | `openautomate-worker:0.2.0` | 1.5 Cores | 512 | 1536 MB | 768 MB | **ZERO** (None) | `/tmp/playwright-firefox` (tmpfs) |
| **7** | `openautomate-worker-webkit-01` | `openautomate-worker:0.2.0` | 1.5 Cores | 512 | 1536 MB | 768 MB | **ZERO** (None) | `/tmp/playwright-webkit` (tmpfs) |
| **8** | `openautomate-grafana` | `grafana/grafana:11.3.0` | 0.5 Cores | 256 | 384 MB | 192 MB | 3000 (Internal) | `/data/open-automate/grafana` |
| **9** | `openautomate-prometheus` | `prom/prometheus:v2.54.1` | 1.0 Core | 512 | 768 MB | 384 MB | 9090 (Internal) | `/data/open-automate/prometheus` |
| **10**| `openautomate-loki` | `grafana/loki:3.1.1` | 0.5 Cores | 256 | 512 MB | 256 MB | 3100 (Internal) | `/data/open-automate/loki` |
| **11**| `openautomate-tempo` | `grafana/tempo:2.6.0` | 0.5 Cores | 256 | 384 MB | 192 MB | 4317, 3200 (Internal) | `/data/open-automate/tempo` |
| **12**| `openautomate-alloy` | `grafana/alloy:v1.3.1` | 0.5 Cores | 256 | 256 MB | 128 MB | 12345, 4317 (Internal) | `/data/open-automate/alloy`, `/var/lib/docker/containers` (RO) |
| **13**| `openautomate-alertmanager` | `prom/alertmanager:v0.27.0` | 0.2 Cores | 128 | 128 MB | 64 MB | 9093 (Internal) | `/data/open-automate/alertmanager` |
| **14**| `openautomate-cadvisor` | `gcr.io/cadvisor/cadvisor:v0.49.1` | 0.5 Cores | 128 | 256 MB | 128 MB | 8080 (Internal) | `/var/run/docker.sock` (RO), `/sys` (RO) |
| **15**| `openautomate-node-exporter` | `prom/node-exporter:v1.8.2` | 0.2 Cores | 128 | 128 MB | 64 MB | 9100 (Internal) | `/proc` (RO), `/sys` (RO) |

---

## 3. CPU Overcommit & Memory Budget Analysis (8 Cores, 16GB RAM)

### 3.1 CPU Overcommit Analysis
- **Nominal Limit Sum**: $2.0 + 1.0 + 0.5 + 2.0 + (3 \times 1.5) + 0.5 + 1.0 + 0.5 + 0.5 + 0.5 + 0.2 + 0.5 + 0.2 = \mathbf{13.9\text{ Cores}}$.
- **Overcommit Ratio**: $13.9 \div 8.0 = \mathbf{1.74 : 1}$.
- **Operational Reality & CFS Scheduling**:
  - In Docker on Linux, `cpus: '2.0'` enforces a Completely Fair Scheduler (CFS) quota (`cpu.cfs_quota_us`), which represents an upper burst ceiling, **not** dedicated hardware reservation.
  - Test automation workloads are inherently bursty: browser engines consume CPU heavily during page navigation and locator evaluation (200–800ms bursts), remaining idle while waiting for network responses or DOM mutations.
  - To prevent CPU starvation under 100% CPU saturation, container `cpu_shares` are weighted:
    - High Priority (`1024` shares): Control Plane, PostgreSQL.
    - Medium Priority (`512` shares): RabbitMQ, Workers, Prometheus.
    - Low Priority (`256` / `128` shares): Redis, Loki, Tempo, Alloy, Alertmanager, Exporters.
  - Under peak load, the Linux kernel distributes CPU cycles proportionally according to these shares, guaranteeing that Control Plane REST endpoints and database transactions never stall.

### 3.2 Memory Allocation & Safety Margin
- **Total Memory Limit Sum**: **12.9 GB**.
- **Realistic Active Memory Footprint**: **9.8 GB** under concurrent execution of a 2-worker test suite.
- **Host OS & Buffer Cache Reserve**:
  - $16.0\text{ GB} - 12.9\text{ GB} = \mathbf{3.1\text{ GB}}$ reserved exclusively for AlmaLinux kernel operations, file system buffer caches, and network socket buffers.
  - Linux kernel OOM killer risk is eliminated because total container limits remain comfortably below physical host memory.

### 3.3 Storage Capacity & Disk Exhaustion Safeguards
- **15-Day Storage Projection**:
  - Prometheus TSDB: 12 GB.
  - Loki Compressed Chunks: 18 GB.
  - Tempo Trace Blocks: 10 GB.
  - Application Artifacts (Videos, Traces, Screenshots): 45 GB.
  - PostgreSQL Data & WAL: 25 GB.
  - RabbitMQ & Redis Persistent Logs: 10 GB.
  - **Total 15-Day Projection**: **120 GB**.
- **Host Disk Requirement**:
  - Minimum Host Disk Size: **200 GB NVMe SSD**.
  - Host Disk Free Space Threshold: **80 GB (40%) safety headroom**, comfortably exceeding the 5GB RabbitMQ disk alarm watermark.

---

## 4. Docker Socket Decoupling & Security Boundaries

1. **No Docker Socket in Application Containers**:
   - `openautomate-control-plane` has **zero** volume mounts to `/var/run/docker.sock`.
   - `openautomate-worker-*` containers have **zero** volume mounts to `/var/run/docker.sock`.
2. **Restricted Host Operations Agent**:
   - Administrative worker restarts route through `openautomate-host-ops-agent` running on the host, communicating over a protected Unix domain socket with an explicit regex allowlist (`^openautomate-worker-(chromium|firefox|webkit)-\d{2}$`).
3. **cAdvisor Read-Only Exemption**:
   - Only `openautomate-cadvisor` mounts `/var/run/docker.sock:ro` solely for reading container resource statistics. cAdvisor runs with `read_only: true` security options and dropped Linux capabilities.

---

## 5. Production Docker Compose Manifest Snippet (Revision 3.4)

```yaml
version: '3.8'

networks:
  openautomate-net:
    driver: bridge
    ipam:
      config:
        - subnet: 172.28.0.0/16

services:
  openautomate-postgres:
    image: postgres:18-alpine
    container_name: openautomate-postgres
    restart: unless-stopped
    environment:
      POSTGRES_DB: openautomate
      POSTGRES_USER: ${POSTGRES_USER}
      POSTGRES_PASSWORD: ${POSTGRES_PASSWORD}
    volumes:
      - /data/open-automate/postgres:/var/lib/postgresql/data
    networks:
      openautomate-net:
        ipv4_address: 172.28.0.2
    deploy:
      resources:
        limits:
          cpus: '2.0'
          memory: 2048M
        reservations:
          cpus: '0.5'
          memory: 1024M
    cpu_shares: 1024

  openautomate-rabbitmq:
    image: rabbitmq:3.13-management-alpine
    container_name: openautomate-rabbitmq
    restart: unless-stopped
    environment:
      RABBITMQ_DEFAULT_USER: ${RABBITMQ_USER}
      RABBITMQ_DEFAULT_PASS: ${RABBITMQ_PASS}
    volumes:
      - /data/open-automate/rabbitmq:/var/lib/rabbitmq
      - ./rabbitmq.conf:/etc/rabbitmq/rabbitmq.conf:ro
    networks:
      openautomate-net:
        ipv4_address: 172.28.0.3
    deploy:
      resources:
        limits:
          cpus: '1.0'
          memory: 1024M
    cpu_shares: 512

  openautomate-control-plane:
    image: openautomate-control-plane:0.2.0
    container_name: openautomate-control-plane
    restart: unless-stopped
    environment:
      SPRING_DATASOURCE_URL: jdbc:postgresql://172.28.0.2:5432/openautomate
      SPRING_RABBITMQ_HOST: 172.28.0.3
      SPRING_DATA_REDIS_HOST: 172.28.0.4
      MANAGEMENT_OTLP_TRACING_ENDPOINT: "http://172.28.0.12:4317"
    volumes:
      - /data/open-automate/artifacts:/data/artifacts
      - /data/open-automate/workspaces:/data/workspaces
      - /run/openautomate/ops.sock:/run/openautomate/ops.sock:ro
    networks:
      openautomate-net:
        ipv4_address: 172.28.0.5
    deploy:
      resources:
        limits:
          cpus: '2.0'
          memory: 2048M
    cpu_shares: 1024

  openautomate-worker-chromium-01:
    image: openautomate-worker:0.2.0
    container_name: openautomate-worker-chromium-01
    restart: unless-stopped
    environment:
      OPENAUTOMATE_WORKER_ID: worker-docker-chromium-01
      OPENAUTOMATE_WORKER_ENGINES: CHROMIUM
      OPENAUTOMATE_RABBITMQ_HOST: 172.28.0.3
      MANAGEMENT_OTLP_TRACING_ENDPOINT: "http://172.28.0.12:4317"
      MANAGEMENT_OTLP_METRICS_EXPORT_URL: "http://172.28.0.12:4317"
    ports: [] # STRICT ZERO INBOUND PORTS
    expose: []
    tmpfs:
      - /tmp/playwright-chromium:size=512M
    networks:
      openautomate-net:
        ipv4_address: 172.28.0.6
    deploy:
      resources:
        limits:
          cpus: '1.5'
          memory: 1536M
    cpu_shares: 512
```

---

## 6. Verification & Security Invariants

1. **Zero Listening Ports on Workers**: Workers maintain zero open ports. All telemetry is push-based over outbound gRPC to Alloy.
2. **Zero Docker Socket in Control Plane**: Application containers cannot issue Docker commands.
3. **Safe Storage Headroom**: Total 15-day storage projection (120 GB) leaves 80 GB safety buffer on 200 GB NVMe host storage.


---


> [!WARNING]
> **cAdvisor Docker Socket Security Boundary**:
> `openautomate-cadvisor` mounts `/var/run/docker.sock:ro` (read-only) strictly to collect container CPU, memory, and I/O metrics. While read-only mounting prevents direct container creation or mutation commands, access to the Docker socket allows reading raw container inspection metadata. The cAdvisor container is isolated within the internal `openautomate-net` bridge and never published to external host interfaces.

## 8. Canonical Service & Container Inventory Reconciliation (Revision 3.4)

To resolve discrepancies in container counts across documentation, Revision 3.4 provides the **definitive canonical classification** across containerized services and host-installed daemons:

### 8.1 Docker Compose Container Inventory (16 Total Containers)
1. `openautomate-postgres`: PostgreSQL 18 Relational System of Record.
2. `openautomate-rabbitmq`: RabbitMQ 3.13-management Message Broker.
3. `openautomate-redis`: Redis 7.2 Cache & Session Coordination.
4. `openautomate-control-plane`: Spring Boot 3.3.5 Control Plane Orchestrator.
5. `openautomate-worker-chromium-01`: Headless Playwright Chromium Worker (0 Inbound Ports).
6. `openautomate-worker-firefox-01`: Headless Playwright Firefox Worker (0 Inbound Ports).
7. `openautomate-worker-webkit-01`: Headless Playwright WebKit Worker (0 Inbound Ports).
8. `openautomate-grafana`: Grafana 11.3 Telemetry Dashboards (DEV_ADMIN SSO).
9. `openautomate-prometheus`: Prometheus 2.54 Time-Series Metric Store.
10. `openautomate-loki`: Loki 3.1 Structured Log Engine (Low-cardinality streams).
11. `openautomate-tempo`: Tempo 2.6 Distributed Trace Engine (TraceQL).
12. `openautomate-alloy`: Grafana Alloy 1.3 Telemetry Collector (OTLP gRPC/HTTP).
13. `openautomate-alertmanager`: Alertmanager 0.27 Alert Router & Silencer.
14. `openautomate-cadvisor`: cAdvisor 0.49 Container Resource Telemetry.
15. `openautomate-node-exporter`: Node Exporter 1.8 Host Hardware Telemetry.
16. `openautomate-postgres-exporter`: Prometheus PostgreSQL Exporter 0.15.

*(Note: Redis exporter is embedded natively within Grafana Alloy via `prometheus.exporter.redis`; RabbitMQ exposes Prometheus metrics natively via `rabbitmq_prometheus` on port 15692. No standalone container required for either).*

### 8.2 Host-Level Daemons (2 Processes on AlmaLinux 10)
1. **Host Nginx**: Edge reverse proxy handling TLS 1.3 termination on ports 80/443, proxying to `openautomate-control-plane:8080`.
2. **Host Operations Agent**: Standalone daemon (`openautomate-host-ops-agent`) running under systemd, exposing `/var/run/openautomate/ops.sock` for worker container restarts.
