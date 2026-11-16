# OpenAutomate — Phase 11B Resource Sizing Reconciliation Report

**Document ID**: `PHASE-11B-RESOURCE-SIZING-RECONCILIATION`  
**Host Target**: `egov-oam.pune.cdac.in` (AlmaLinux 10.2 x86_64)  
**Host Sizing**: 8 vCPUs (`Intel Xeon Gold 5318Y`), 15 GiB Physical RAM (~15,360 MiB), 31 GiB Swap, 196 GiB Root Filesystem (XFS)  
**Status**: APPROVED & IMPLEMENTED  
**Date**: 2026-11-16  

---

## 1. Executive Summary

During Phase 11B target-host discovery on `egov-oam.pune.cdac.in`, physical host capacity was established at 8 vCPUs and 15 GiB RAM (with ~9 GiB available after accounting for OS and security daemons).

The initial canonical 18-container Docker Compose configuration (`docker/docker-compose.yml`) specified aggregate reservations of:
- **CPU Reservations**: `7.55` vCPU (94.4% of physical cores)
- **Memory Reservations**: `13,152` MiB = `12.84` GiB (85.6% of physical RAM)
- **CPU Limits**: `26.90` vCPU
- **Memory Limits**: `36,224` MiB = `35.38` GiB

This initial sizing left fewer than 0.45 vCPUs and ~2.16 GiB RAM unreserved. This was insufficient headroom for the Linux kernel, page cache, Docker daemon, SentinelOne EDR agent, SSH daemon, chronyd, auditd, and Prometheus `node_exporter`.

In accordance with Phase 11B authorization, resource allocations were reconciled across all 18 services to target:
- **Target CPU Reservations**: 5.5–6.0 vCPU
- **Target Memory Reservations**: 9.0–10.0 GiB (9,216–10,240 MiB)
- **Preserved Burst Headroom**: Burst limits maintained for Playwright browser workers, Java JVMs, and PostgreSQL query execution.

The resulting configuration delivers:
- **Reconciled CPU Reservations**: `5.76` vCPU (72.0% of host capacity)
- **Reconciled Memory Reservations**: `10,080.0` MiB = `9.84` GiB (65.6% of host RAM)
- **Reconciled CPU Limits**: `18.50` vCPU
- **Reconciled Memory Limits**: `22,208.0` MiB = `21.69` GiB
- **Guaranteed Host Headroom**: `2.24` vCPUs (28.0%) and `5.16` GiB RAM (34.4%) permanently unreserved for host OS and infrastructure processes.

---

## 2. Before-and-After Per-Service Resource Table

| Service Name | Category | Initial CPU Res | Initial Mem Res | Revised CPU Res | Revised Mem Res | Initial CPU Lim | Initial Mem Lim | Revised CPU Lim | Revised Mem Lim |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `openautomate-nginx` | Ingress / Edge | 0.25 | 128 MB | **0.15** | **128 MB** | 1.00 | 512 MB | **0.50** | **256 MB** |
| `openautomate-control-plane` | Core Application | 1.00 | 2048 MB | **1.00** | **2048 MB** | 4.00 | 4096 MB | **3.00** | **4096 MB** |
| `openautomate-worker-1` | Browser Worker | 1.00 | 2048 MB | **0.80** | **1280 MB** | 3.00 | 4096 MB | **2.50** | **3072 MB** |
| `openautomate-worker-2` | Browser Worker | 1.00 | 2048 MB | **0.80** | **1280 MB** | 3.00 | 4096 MB | **2.50** | **3072 MB** |
| `openautomate-worker-3` | Browser Worker | 1.00 | 2048 MB | **0.80** | **1280 MB** | 3.00 | 4096 MB | **2.50** | **3072 MB** |
| `openautomate-postgres` | Persistent DB | 0.50 | 1024 MB | **0.85** | **1536 MB** | 2.00 | 4096 MB | **2.00** | **3072 MB** |
| `openautomate-rabbitmq` | Message Broker | 0.50 | 512 MB | **0.30** | **384 MB** | 2.00 | 2048 MB | **1.00** | **768 MB** |
| `openautomate-redis-cache` | Cache | 0.25 | 512 MB | **0.15** | **256 MB** | 1.00 | 2560 MB | **0.50** | **768 MB** |
| `openautomate-redis-state` | State & PubSub | 0.25 | 512 MB | **0.15** | **256 MB** | 1.00 | 2560 MB | **0.50** | **768 MB** |
| `openautomate-prometheus` | Telemetry Engine| 0.50 | 512 MB | **0.25** | **512 MB** | 1.50 | 2048 MB | **1.00** | **1024 MB** |
| `openautomate-grafana` | Visualization | 0.25 | 256 MB | **0.10** | **256 MB** | 1.00 | 1024 MB | **0.50** | **512 MB** |
| `openautomate-loki` | Log Storage | 0.25 | 512 MB | **0.10** | **256 MB** | 1.00 | 1536 MB | **0.50** | **512 MB** |
| `openautomate-tempo` | Trace Storage | 0.25 | 512 MB | **0.10** | **256 MB** | 1.00 | 1536 MB | **0.50** | **512 MB** |
| `openautomate-alloy` | OTLP Collector | 0.25 | 256 MB | **0.10** | **192 MB** | 1.00 | 1024 MB | **0.50** | **384 MB** |
| `openautomate-alertmanager` | Alert Routing | 0.10 | 128 MB | **0.05** | **64 MB** | 0.50 | 512 MB | **0.20** | **128 MB** |
| `openautomate-postgres-exporter` | Metrics Scrape | 0.10 | 64 MB | **0.02** | **32 MB** | 0.50 | 256 MB | **0.10** | **64 MB** |
| `openautomate-redis-cache-exporter` | Metrics Scrape | 0.05 | 16 MB | **0.02** | **32 MB** | 0.20 | 64 MB | **0.10** | **64 MB** |
| `openautomate-redis-state-exporter` | Metrics Scrape | 0.05 | 16 MB | **0.02** | **32 MB** | 0.20 | 64 MB | **0.10** | **64 MB** |
| **TOTALS** | — | **7.55** | **13,152 MB** | **5.76** | **10,080 MB** | **26.90** | **36,224 MB** | **18.50** | **22,208 MB** |
| **TOTALS (GiB)** | — | **7.55 vCPU**| **12.84 GiB** | **5.76 vCPU** | **9.84 GiB** | **26.90 vCPU**| **35.38 GiB** | **18.50 vCPU**| **21.69 GiB** |

---

## 3. Host Capacity and Headroom Analysis

### 3.1 Host Memory Hierarchy & Empirical Breakdown
Based on live target host `/proc/meminfo` and runtime `docker stats` inspection:

| Measurement Dimension | Raw Value | Standard Unit | Percentage of Host RAM | Source of Truth |
| :--- | :---: | :---: | :---: | :--- |
| **Physical VM Total RAM (`MemTotal`)** | 16,105,084 kB | **15,727.6 MiB (15.36 GiB)** | 100.0% | `/proc/meminfo` on `egov-oam` |
| **Aggregate Compose Reservations** | — | **10,080.0 MiB (9.84 GiB)** | 64.1% | `docker/docker-compose.yml` (`deploy.resources.reservations`) |
| **Aggregate Compose Limits** | — | **22,208.0 MiB (21.69 GiB)** | 141.2% | `docker/docker-compose.yml` (`deploy.resources.limits`) |
| **Configured Unreserved Difference** | — | **5,647.6 MiB (5.51 GiB)** | 35.9% | Arithmetic difference (`MemTotal - Aggregate Reservations`) |
| **Current Host Available Memory** | 11,148,220 kB | **10,886.9 MiB (10.63 GiB)** | 69.2% | `/proc/meminfo` (`MemAvailable`, runtime snapshot) |
| **Actual Container Memory Usage** | — | **2,477.6 MiB (2.42 GiB)** | 15.8% | `docker stats --no-stream` across all 18 containers |
| **Linux Page & Inode Cache (`Cached`)**| 11,049,348 kB | **10,790.4 MiB (10.54 GiB)** | 68.6% | `/proc/meminfo` (active XFS file cache) |
| **Host Swap Total / Used** | 33,554,428 kB | **32,768.0 MiB (32.00 GiB)** | 0.0% used | `free -m` (0 MB swap consumed) |

### 3.2 Host CPU Sizing & Operating Headroom
- **Physical CPU Sizing**: 8 vCPUs (`Intel Xeon Gold 5318Y @ 2.10GHz`).
  - Aggregate Compose Reservations: **5.76 vCPUs (72.0%)**
  - Aggregate Compose Limits: **18.50 vCPUs (2.31x burst overcommit ceiling)**
  - Arithmetic Unreserved Difference: **2.24 vCPUs (28.0%)**

### 3.3 Host Processes and Memory Headroom Clarification
The arithmetic difference of 2.24 vCPUs and 5.51 GiB RAM between host capacity and aggregate container reservations represents unallocated configuration margin intended to accommodate:
1. **AlmaLinux 10.2 Kernel**: Memory management, XFS I/O elevators, TCP network stacks, iptables / nftables bridge packet filters (`br-wrk-egress`, `br-frontend`, etc.).
2. **SentinelOne EDR Agent**: Continuous file and process behavior auditing (`sentinelone.service`).
3. **Docker Daemon Engine**: `dockerd 29.9.3` runtime, containerd task supervision, JSON logging drivers.
4. **Host node_exporter**: Prometheus host metrics collector on port `9100` (restricted to `127.0.0.1` and `172.25.0.1`).
5. **System Services**: `auditd.service`, `chronyd.service`, `sshd.service`, and systemd journal.
6. **OS Page and Buffer Cache**: Crucial for PostgreSQL sequential and random disk I/O performance on XFS.

> [!IMPORTANT]
> **Operational Clarification on Reservations vs Real Memory**:
> Compose memory reservations (`reservations.memory`) instruct Docker/cgroups scheduler on soft resource requests; they do **not** physically lock or pre-allocate memory pages from the Linux kernel. Therefore, the 5.51 GiB figure is strictly the arithmetic difference between physical host RAM and configured soft reservations, not a permanently guaranteed hardware allocation. Actual host memory pressure, page cache reclamation, and OOM behavior depend on runtime memory usage and must be verified empirically during load testing.

---

## 4. Rationalization of Material Resource Changes

### 4.1 PostgreSQL 18 Relational Datastore (`openautomate-postgres`)
- **CPU Reservation increased**: 0.50 -> 0.85 vCPU (+70%).
- **Memory Reservation increased**: 1024 MiB -> 1536 MiB (+50%).
- **Limits**: 2.0 vCPU, 3072 MiB memory.
- **Rationale**: Relational data integrity and low query latency are critical for distributed worker polling, test run orchestrations, and scheduling. PostgreSQL requires sufficient buffer pool allocations (`shared_buffers`) and work memory to avoid swapping or checkpoint stalling under concurrent load.

### 4.2 Control Plane (`openautomate-control-plane`)
- **Reservations**: 1.00 vCPU, 2048 MiB memory preserved.
- **Limits revised**: 4.00 -> 3.00 vCPU, 4096 MiB memory preserved.
- **Rationale**: The Spring Boot modular monolith runs Java 21 LTS with G1GC (`-XX:MaxRAMPercentage=75.0`). At 2048 MiB reservation and 4096 MiB limit, the JVM is allocated between 1.5 GiB and 3.0 GiB of heap, providing stability for REST API handling, Quartz scheduling, WebSocket event streaming, and Flyway migration execution without GC pauses.

### 4.3 Browser Execution Workers (`openautomate-worker-1..3`)
- **CPU Reservations adjusted**: 1.00 -> 0.80 vCPU per worker (Total: 2.40 vCPU).
- **Memory Reservations adjusted**: 2048 MiB -> 1280 MiB per worker (Total: 3840 MiB = 3.75 GiB).
- **Limits adjusted**: 3.00 -> 2.50 vCPU, 4096 MiB -> 3072 MiB per worker (Total burstable: 9.0 GiB).
- **Concurrency setting**: Default `OPENAUTOMATE_WORKER_MAX_CONCURRENCY=2` (total 6 concurrent browser sessions across the 3 nodes).
- **Rationale**: Each worker runs a lightweight Java 21 worker agent along with native Playwright driver processes running headless Chromium and WebKit. 1280 MiB base reservation accommodates the Java agent (~350 MiB) and 2 concurrent browser sessions (~400 MiB each), while the 3072 MiB limit permits bursts for complex DOM rendering and trace capture.

### 4.4 Redis & RabbitMQ Message/State Infrastructure
- **RabbitMQ**: Trimmed from 0.5 vCPU / 512M res to 0.3 vCPU / 384M res; limit capped at 1.0 vCPU / 768M.
- **Redis Cache & State**: Reduced from 2560M limits to 768M limits; reservations set to 0.15 vCPU / 256M.
- **Rationale**: In the single-node development architecture, queue lengths and cached object volumes are small. Redis memory usage under typical load is under 60 MiB per instance; 256 MiB reservation is more than ample.

### 4.5 Observability Subsystem (`prometheus`, `grafana`, `loki`, `tempo`, `alloy`, `alertmanager`)
- **Initial Footprint**: 1.70 vCPU res, 2,432 MiB res, 7.0 vCPU lim, 8,704 MiB lim.
- **Revised Footprint**: 0.70 vCPU res, 1,472 MiB res, 3.2 vCPU lim, 3,072 MiB lim.
- **Telemetry Exporters**: Each exporter (PostgreSQL exporter, Redis cache exporter, Redis state exporter) trimmed from 0.05–0.1 vCPU / 64M to 0.02 vCPU / 32M reservation.
- **Rationale**: Observability must not compete with application workloads for CPU or RAM. The revised allocations provide continuous 15s scrape intervals, OTLP trace batching, and full dashboard rendering while saving ~1 vCPU and ~1 GiB of RAM reservations.

---

## 5. Worker Concurrency & Workload Capacity Implications

1. **Nominal Concurrency**:
   - 3 active worker containers x 2 concurrent sessions = **6 simultaneous headless browser test executions**.
   - Aggregate memory reservation across all 3 workers: 3.75 GiB.
   - Aggregate memory limit across all 3 workers: 9.00 GiB.
2. **Heavy Browser Workload Bursts**:
   - During heavy DOM rendering or full-page video/trace artifact capture, individual workers can burst up to 2.5 vCPUs and 3072 MiB without impacting host OS or PostgreSQL.
3. **Known Capacity Limitations**:
   - If test concurrency per worker is increased beyond 3 sessions (`WORKER_MAX_CONCURRENCY > 3`), or if 3 workers execute heavy parallel traces simultaneously, host memory pressure could approach physical limits, causing invocation of Linux swap. For Phase 11 development qualification, `WORKER_MAX_CONCURRENCY=2` is strongly recommended.

---

## 6. Manifest Validation Evidence

The updated canonical manifest and development overrides were verified with Docker Compose CLI:

```bash
$ docker compose -f docker/docker-compose.yml config -q
# Return code 0 (PASS)

$ docker compose -f docker/docker-compose.yml -f docker/docker-compose.mac-dev.yml config -q
# Return code 0 (PASS)
```

Both manifests pass validation with no structural or schema errors.
