# OpenAutomate — Infrastructure Capacity and Load Validation Plan
## Resource Budgeting, CPU Overcommit Modeling, Storage Sizing & Stress Testing (Revision 3.4)

> **Document Version**: 3.4.0 (Authoritative Engineering Specification)  
> **Status**: APPROVED ENGINEERING SPECIFICATION (STRICT DESIGN-ONLY — PENDING IMPLEMENTATION AUTHORIZATION)  
> **Scope**: Target Host Sizing (8 Cores, 16GB RAM, 200GB NVMe), Container Resource Limits (CFS Quotas/Shares), Sizing Bounds, Retention Policies & Multi-Hour Peak Load Validation Plan  
> **Author**: OpenAutomate Core Architecture Group  
> **Date**: November 2026  

---

## 1. Target Hardware Environment & Operating Constraints

The production deployment target for OpenAutomate Revision 3.4 is specified as:
- **Server Identity**: `egov-oam.pune.cdac.in`
- **Operating System**: AlmaLinux 10 (Kernel 6.x, x86_64, SELinux Enforcing)
- **CPU Capacity**: 8 Physical / Virtual SMT Cores (2.4 GHz+ base)
- **RAM Capacity**: 16.0 GB DDR4/DDR5 ECC RAM
- **Storage Subsystem**: 200 GB High-IOPS NVMe SSD (PCIe Gen4, direct mounted)
- **Network Interface**: 1 Gbps Full-Duplex Ethernet
- **Edge Reverse Proxy**: Host-installed Nginx (handling TLS 1.3 on Ports 80 and 443)

---

## 2. Container Resource Allocations & CPU Overcommit Analysis

### 2.1 CPU Allocation & CFS Scheduling Strategy
OpenAutomate utilizes Docker CFS (Completely Fair Scheduler) configurations combining:
- `cpu_shares`: Soft dynamic weights to ensure priority during high CPU contention.
- `cpus` (or `cpu_quota` / `cpu_period`): Hard ceiling limits to prevent any single service from starving critical operating system processes or database engines.

```
Total Nominal CPU Limit Allocation: 14.5 Cores (1.8x Overcommit Ratio)
Normal Operating Load: ~3.2 Cores (40% Host Utilization)
Peak Saturated Load (6 Concurrency Slots Active): ~6.6 Cores (82% Host Utilization)
Host OS & Nginx Buffer: 1.4 Cores Reserved
```

### 2.2 Memory (RAM) Budget Breakdown

```mermaid
pie title RAM Allocation Budget (16.0 GB Total)
    "Control Plane (JVM + Metaspace)" : 2560
    "Chromium Worker (Java + Browser)" : 2560
    "Firefox Worker (Java + Browser)" : 2560
    "WebKit Worker (Java + Browser)" : 2048
    "PostgreSQL 18" : 2048
    "RabbitMQ Broker" : 1024
    "Redis" : 512
    "Prometheus TSDB" : 1024
    "Loki Log Storage" : 768
    "Tempo Tracing" : 512
    "Grafana & Alertmanager" : 384
    "Alloy & Exporters" : 512
    "AlmaLinux 10 OS & Nginx Edge" : 1488
```

| Container / Process Name | Memory Limit (`mem_limit`) | Memory Reservation (`mem_reservation`) | CPU Quota (`cpus`) | CPU Shares (`cpu_shares`) | Internal Runtime Limits / Heap Flags |
| :--- | :---: | :---: | :---: | :---: | :--- |
| **Control Plane** | `2560 MB` | `1536 MB` | `2.0` | `1024` | `-Xms1024m -Xmx2048m -XX:+UseG1GC` |
| **Worker Chromium** | `2560 MB` | `1024 MB` | `2.0` | `1024` | `-Xms256m -Xmx512m` + ~1.5GB for 2 Chromium tabs |
| **Worker Firefox** | `2560 MB` | `1024 MB` | `2.0` | `1024` | `-Xms256m -Xmx512m` + ~1.5GB for 2 Firefox tabs |
| **Worker WebKit** | `2048 MB` | `768 MB` | `1.5` | `768` | `-Xms256m -Xmx512m` + ~1.2GB for 2 WebKit tabs |
| **PostgreSQL 18** | `2048 MB` | `1024 MB` | `1.5` | `1536` | `shared_buffers = 1024MB`, `work_mem = 16MB` |
| **RabbitMQ 3.13** | `1024 MB` | `512 MB` | `1.0` | `768` | Watermark limit: `614 MB` (`vm_memory_high_watermark = 0.6`) |
| **Redis 7.2** | `512 MB` | `256 MB` | `0.5` | `512` | `maxmemory 384mb`, `maxmemory-policy noeviction` |
| **Prometheus** | `1024 MB` | `512 MB` | `0.75` | `512` | `--storage.tsdb.retention.time=15d` |
| **Grafana Loki** | `768 MB` | `384 MB` | `0.75` | `512` | Retention: `168h` (7 days) |
| **Grafana Tempo** | `512 MB` | `256 MB` | `0.5` | `256` | Block retention: `48h` (2 days) |
| **Grafana** | `256 MB` | `128 MB` | `0.5` | `256` | Internal SQLite cache limit: `64MB` |
| **Alertmanager** | `128 MB` | `64 MB` | `0.25` | `128` | Silences and alerts database |
| **Grafana Alloy** | `256 MB` | `128 MB` | `0.5` | `256` | In-memory trace/log pipeline buffers |
| **cAdvisor + Exporters** | `320 MB` | `160 MB` | `0.5` | `256` | cAdvisor (128M), Node (64M), PG (64M), Redis (64M) |
| **Host OS & Edge Nginx** | *Unconfined* | *Baseline ~1.4GB* | *Host* | *Host* | Kernel, SELinux, Nginx workers, systemd |
| **TOTALS** | **15.86 GB** | **8.55 GB** | **14.25** | — | **Fits safely inside 16.0 GB Physical Host RAM** |

---

## 3. Storage Allocation & Retention Budget (200 GB NVMe)

| Filesystem Path / Volume | Component | Initial Allocation | Growth Rate / 1000 Runs | Retention Period | Sizing Ceiling |
| :--- | :--- | :---: | :---: | :---: | :---: |
| `/` (Root Host OS & Docker) | AlmaLinux 10, Docker Images | `20 GB` | Fixed | OS Updates | `30 GB` |
| `/var/lib/docker/volumes/pg_data` | PostgreSQL 18 DB | `5 GB` | `150 MB` | Indefinite (System of Record) | `30 GB` |
| `/var/lib/docker/volumes/rabbitmq_data` | RabbitMQ (Mnesia & Queues) | `1 GB` | Ephemeral | Transitory message drain | `10 GB` |
| `/var/lib/docker/volumes/redis_data` | Redis AOF & RDB Snapshots | `500 MB` | Ephemeral | Checkpoints only | `5 GB` |
| `/var/lib/docker/volumes/prometheus_data` | Prometheus TSDB | `2 GB` | `500 MB / week` | `15 days` | `20 GB` |
| `/var/lib/docker/volumes/loki_data` | Loki Chunks & Index | `2 GB` | `1.5 GB / week` | `7 days (168h)` | `25 GB` |
| `/var/lib/docker/volumes/tempo_data` | Tempo Traces | `1 GB` | `800 MB / week` | `2 days (48h)` | `10 GB` |
| `/var/lib/openautomate/artifacts` | Traces, Videos, Screenshots | `5 GB` | `2.5 GB / 1000 runs` | `30 days` (Cleaned by sweeper) | **`50 GB`** |
| `/var/log` & Scratch Headroom | Host Logs, Emergency Headroom | `5 GB` | Logrotated | 14 days | `20 GB` |
| **TOTAL NVMe STORAGE** | — | **41.5 GB** | — | — | **200 GB** |

---

## 4. Workload Assumptions & Concurrency Model

1. **Active Concurrency Slots**: Exactly 6 parallel browser contexts:
   - Chromium Worker: 2 slots.
   - Firefox Worker: 2 slots.
   - WebKit Worker: 2 slots.
2. **Execution Velocity**: Average test case executes 15 user steps across 30 seconds. Peak throughput across 6 slots yields **12 test cases per minute (720 tests/hour)**.
3. **Telemetry Throughput**:
   - Metrics: ~45 metric samples/sec ingested into Prometheus via Alloy.
   - Logs: ~120 log lines/min during active execution, peaking at 400 lines/min during failure dumps.
   - Traces: 100% of failed test executions generate full Playwright trace zips; successful tests sampled at 10%. Average trace artifact size: 1.8 MB.

---

## 5. Multi-Hour Peak Load Validation Test Plan

Before implementation sign-off, the deployment architecture must execute the following automated validation scenarios:

### 5.1 Scenario 1: Sustained Peak Concurrency (4-Hour Endurance Run)
- **Objective**: Verify that 6 concurrent browser slots (2 Chromium, 2 Firefox, 2 WebKit) operating continuously for 4 hours do not trigger memory leaks, RabbitMQ watermark alarms, or database connection pool exhaustion.
- **Success Criteria**:
  - Zero out-of-memory (OOM) killed containers (`docker events | grep oom` yields 0).
  - RabbitMQ memory remains strictly below 491 MB alert threshold.
  - PostgreSQL active connections remain <= 35 (pool size configured to 50).
  - 100% of test step results correctly written to PostgreSQL.

### 5.2 Scenario 2: Worker Crash & Chaos Redelivery Validation
- **Objective**: Induce unexpected worker container crashes (`docker kill openautomate-worker-firefox-01`) during active multi-worker suite execution.
- **Success Criteria**:
  - Control Plane detects dead worker within 30 seconds via missing heartbeat.
  - In-flight steps marked `OUTCOME_UNKNOWN`; test marked `FAILED`.
  - Quota reservations released with zero counter drift.
  - Fresh worker container spawned by Docker restarts with new `incarnation_id`; old incarnation rejected by monotonic fencing.

### 5.3 Scenario 3: Telemetry Pipeline Load & Drop Verification
- **Objective**: Emit 5,000 log lines per minute from 3 concurrent workers and verify Loki ingestion latency.
- **Success Criteria**:
  - Loki ingestion delay remains <= 1.5 seconds.
  - Zero dropped logs in Grafana Alloy memory buffer.
  - Low-cardinality label indexing ensures chunk count remains < 250 chunks.

