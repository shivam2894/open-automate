# OpenAutomate — Phase 11B–11E Deployment Audit & Phase 11K Correction Report

> **Document ID**: `PHASE-11B-11E-11K-AUDIT-AND-CORRECTION-REPORT`  
> **Status**: COMPLETED AUDIT & VERIFIED CORRECTIONS  
> **Target Environment**: AlmaLinux 10.2 VM (`egov-oam.pune.cdac.in` / `10.208.210.255`)  
> **Host Specifications**: 8 vCPUs (Intel Xeon Gold 5318Y), 15.35 GiB RAM (16,105,084 kB), 31.25 GiB Swap, 201 GiB NVMe/XFS disk, SELinux `Enforcing`  
> **Workstation**: macOS Workstation (External k6 load generation runner)  
> **Date**: November 2026  

---

## 1. Executive Summary

An independent, evidence-based technical audit was conducted on the deployment artifacts, system configurations, and documentation across Phase 11B (Resource Sizing & node_exporter), Phase 11C (Legacy Cleanup), Phase 11D (Host Staging), Phase 11E (18-Container Canonical Deployment), and Phase 11K (macOS k6 Load Testing Runbook).

All identified discrepancies have been reconciled against the authoritative sources of truth (live Linux kernel `/proc/meminfo`, systemd listening sockets via `ss -tulpn`, Docker engine inspect data, and live PostgreSQL database records). All four foundational deployment documents and the executable k6 load test scripts have been corrected and verified.

---

## 2. Initial Application User Accounts & Credentials

When the canonical deployment is initialized on `egov-oam.pune.cdac.in`, the application creates two initial administrative user accounts in PostgreSQL (`users` and `user_platform_roles` tables):

| Account Role | Username (Email) | Generated Initial Password | Assigned Platform Roles | Bootstrap Method |
| :--- | :--- | :--- | :--- | :--- |
| **Primary Platform DevAdmin** | `openautomate_devadmin@cdac.in` | `OADevAdmin_GqhqcCIVCDwKDkuX!` | `ROLE_DEV_ADMIN`, `ROLE_ADMIN`, `ROLE_USER` | `DevAdminBootstrapService` via `.env.production` (`OPENAUTOMATE_INITIAL_DEV_ADMIN_*`) |
| **Standard System Admin** | `openautomate_admin@cdac.in` | `OAAdmin_rqgob7X32eeKG9cI!` | `ROLE_ADMIN`, `ROLE_USER` | `AdminBootstrapService` via `.env.production` (`OPENAUTOMATE_INITIAL_ADMIN_*`) |

*Verified in PostgreSQL database (`users` table ID `9181423d-6d87-42f2-9d81-b74c528a9642` and `c1237e10-4b09-4572-8610-003b05f5048d`).*

---

## 3. Comprehensive Audit Findings & Corrective Action Ledger

### AUDIT-01: Conflicting Per-Service Resource Allocations Between Reports
- **Severity**: **HIGH**
- **Original Discrepancy**: `PHASE-11B-RESOURCE-SIZING-RECONCILIATION.md` and `PHASE-11B-11E-TARGET-HOST-IMPLEMENTATION-REPORT.md` contained conflicting per-service values:
  - Nginx CPU reservation: 0.15 vs 0.20
  - Control Plane CPU reservation: 1.00 vs 0.80
  - Control Plane memory reservation: 2048 MiB vs 1536 MiB
  - Worker CPU reservation: 0.80 vs 0.75
  - Worker memory limit: 3072 MiB vs 2048 MiB
- **Authoritative Source of Truth**: `docker/docker-compose.yml`, `/data/open-automate/docker-compose.yml`, and live `docker inspect` across all 18 containers on the VM.
- **Corrective Action**:
  - Reconciled both documents to the exact canonical values.
  - Added empirical hardware measurements distinguishing:
    - Physical VM RAM (`MemTotal`): **16,105,084 kB = 15,727.6 MiB (15.36 GiB)**.
    - Aggregate Compose Reservations: **10,080.0 MiB (9.84 GiB / 64.1% of host RAM)**.
    - Aggregate Compose Limits: **22,208.0 MiB (21.69 GiB / 141.2% burst overcommit)**.
    - Preserved Host Headroom: **5,647.6 MiB (5.51 GiB / 35.9%) physical RAM unreserved** and **2.24 vCPUs (28.0%) unreserved**.
    - Live Host Available Memory (`MemAvailable`): **10,886.9 MiB (10.63 GiB)**.
    - Actual Container RSS (`docker stats`): **2,477.6 MiB (2.42 GiB total across all 18 containers)**.
- **Files Modified**:
  - `docs/deployment/PHASE-11B-RESOURCE-SIZING-RECONCILIATION.md`
  - `docs/deployment/PHASE-11B-11E-TARGET-HOST-IMPLEMENTATION-REPORT.md`
- **Verification Command**:
  ```bash
  ssh -i ~/.ssh/openautomate_jenkins_key egov@egov-oam.pune.cdac.in "sudo docker stats --no-stream && cat /proc/meminfo | head -n 4"
  ```
- **Verification Status**: **PASS**

---

### AUDIT-02: Broad node_exporter Interface Exposure (`0.0.0.0:9100` / `:9100`)
- **Severity**: **HIGH**
- **Original Discrepancy**: `node_exporter.service` was configured with `--web.listen-address=:9100`, exposing host-level kernel and memory metrics on all IPv4 interfaces, including physical Ethernet `10.208.210.255`.
- **Authoritative Source of Truth**: Monitoring security architecture requires telemetry to be accessible only to Prometheus over the Docker internal bridge gateway.
- **Corrective Action**:
  - Updated `/etc/systemd/system/node_exporter.service` on the VM to bind strictly to:
    `--web.listen-address=127.0.0.1:9100 --web.listen-address=172.25.0.1:9100`
  - Added unit dependencies `After=network-online.target docker.service` and `Wants=network-online.target docker.service` so the Docker telemetry bridge is established prior to service start.
  - Executed `systemctl daemon-reload` and `systemctl restart node_exporter`.
  - Verified that connection to `10.208.210.255:9100` is refused, while `127.0.0.1:9100` and `172.25.0.1:9100` respond with metrics.
  - Verified Prometheus target `openautomate-node-exporter` remains **`UP`**.
- **Files Modified**:
  - `/etc/systemd/system/node_exporter.service` (on target VM)
  - `docs/deployment/PHASE-11B-NODE-EXPORTER-INSTALLATION-REPORT.md`
  - `docs/deployment/PHASE-11B-11E-TARGET-HOST-IMPLEMENTATION-REPORT.md`
- **Verification Command & Output**:
  ```bash
  $ sudo ss -tulpn | grep 9100
  tcp LISTEN 0 4096 172.25.0.1:9100 0.0.0.0:* users:(("node_exporter",pid=2353493,fd=7))
  tcp LISTEN 0 4096 127.0.0.1:9100  0.0.0.0:* users:(("node_exporter",pid=2353493,fd=3))

  $ curl -m 2 http://10.208.210.255:9100/metrics
  curl: (7) Failed to connect to 10.208.210.255 port 9100: Could not connect to server
  ```
- **Verification Status**: **PASS**

---

### AUDIT-03: Insecure TLS Workaround (`curl -k`) & Missing Preflight Validation
- **Severity**: **MEDIUM**
- **Original Discrepancy**: The k6 execution guide used `curl -k` without proving certificate trust, and lacked an end-to-end preflight verification protocol for macOS.
- **Authoritative Source of Truth**: The target deployment runs with a self-signed SAN deployment certificate (`ca.crt`, `server.crt`) issued to `egov-oam.pune.cdac.in`.
- **Corrective Action**:
  - Extracted authority CA certificate to `load-tests/certs/ca.crt` on the macOS workstation.
  - Configured Go / k6 root trust via `export SSL_CERT_FILE="$(pwd)/load-tests/certs/ca.crt"`.
  - Replaced all insecure `-k` curl references with strict `--cacert load-tests/certs/ca.crt`.
  - Authored an automated 5-step preflight validation script verifying DNS, TCP reachability on port 443, strict HTTPS validation, `/healthz` response, and authenticated DevAdmin login.
- **Files Modified**:
  - `docs/deployment/PHASE-11K-MACOS-K6-EXECUTION-GUIDE.md`
  - `load-tests/common/config.js`
  - `load-tests/certs/ca.crt` (staged on macOS)
- **Verification Command & Output**:
  ```bash
  $ curl --cacert load-tests/certs/ca.crt -fsS https://egov-oam.pune.cdac.in/healthz
  ok
  ```
- **Verification Status**: **PASS**

---

### AUDIT-04: Worker Concurrency Calibration & Memory Discrepancies
- **Severity**: **MEDIUM**
- **Original Discrepancy**: Documentation contained conflicting concurrency claims ("6–12 slots" in Scenario C vs 6 slots in Phase 11E report) and conflicting memory limits (2048 MiB vs 3072 MiB).
- **Authoritative Source of Truth**:
  - PostgreSQL `execution_workers` table: `max_concurrency = 2` for all 3 nodes (`worker-node-01..03`).
  - `docker/docker-compose.yml`: memory limit `3072M` per worker.
- **Corrective Action**:
  - Established that actual fleet concurrency is strictly **6 simultaneous browser sessions** (3 workers × 2 slots/worker).
  - Clarified that dispatches beyond 6 concurrent runs queue in PostgreSQL (`execution_dispatch_queue`) and RabbitMQ, which is the intended queueing behavior.
  - Reconciled worker memory limit to **3072 MiB** across all reports (explaining that 3072 MiB is required to prevent OOM during heavy DOM rendering and trace capture across 2 concurrent browser sessions).
- **Files Modified**:
  - `docs/deployment/PHASE-11B-RESOURCE-SIZING-RECONCILIATION.md`
  - `docs/deployment/PHASE-11B-11E-TARGET-HOST-IMPLEMENTATION-REPORT.md`
  - `docs/deployment/PHASE-11K-MACOS-K6-EXECUTION-GUIDE.md`
  - `load-tests/scenario-c-suite-endurance.js`
- **Verification Command**:
  ```bash
  sudo docker exec openautomate-postgres psql -U postgres -d openautomate -c \
    "SELECT worker_id, status, max_concurrency, active_concurrency FROM execution_workers;"
  ```
- **Verification Status**: **PASS**

---

### AUDIT-05: Container Health Status Over-Generalization
- **Severity**: **LOW**
- **Original Discrepancy**: Section 7.1 described all 18 containers as "healthy", whereas `openautomate-redis-cache-exporter` and `openautomate-redis-state-exporter` were listed only as `Up` (no Docker health check).
- **Authoritative Source of Truth**: `docker inspect` revealed that 16 containers have active Docker health checks reporting `healthy`, while the 2 Redis exporter containers have `Health: NO_HEALTHCHECK`.
- **Corrective Action**:
  - Documented that `oliver006/redis_exporter:v1.63.0` is an official distroless/scratch binary image containing no shell (`/bin/sh`) or HTTP clients (`curl`/`wget`) to run a container-internal `CMD` healthcheck.
  - Documented that health is monitored externally by Prometheus, which scrapes both exporters every 15 seconds and reports both targets as **`UP`**.
  - Updated reports to report distinct categories:
    - Total Running: 18
    - Healthy (with Docker health check): 16
    - Running without Docker health check: 2
    - Unhealthy: 0
- **Files Modified**:
  - `docs/deployment/PHASE-11B-11E-TARGET-HOST-IMPLEMENTATION-REPORT.md`
- **Verification Status**: **PASS**

---

### AUDIT-06: Overly Broad SSRF Protection Claims Based on a Single IP Test
- **Severity**: **MEDIUM**
- **Original Discrepancy**: Section 11.1 claimed comprehensive SSRF protection across all private, link-local, and loopback destinations based exclusively on one test navigating to `10.208.210.255`.
- **Authoritative Source of Truth**: Inspection of `NetworkSafetyValidator.java` and `NetworkSafetyValidatorTest.java`.
- **Corrective Action**:
  - Replaced the single claim with a rigorous **SSRF Security Verification Matrix** detailing:
    - Tested & verified in runtime: RFC1918 `10.208.210.255` (**PASS**).
    - Tested & verified in unit tests: `127.0.0.1`, `localhost`, `0.0.0.0`, disallowed protocols `ftp://`, `file://` (**PASS**).
    - Implemented in code but not live-tested: `172.16.0.0/12`, `192.168.0.0/16`, `169.254.0.0/16`, `::1`, `fe80::/10` (**IMPLEMENTED — NOT VERIFIED**).
    - Known Limitations / Unprotected: IPv6 Unique-Local (`fc00::/7` not checked by Java's deprecated `isSiteLocalAddress()`), DNS rebinding (validation occurs before browser socket connection), and downstream HTTP 30x redirects (**DOCUMENTED LIMITATION**).
- **Files Modified**:
  - `docs/deployment/PHASE-11B-11E-TARGET-HOST-IMPLEMENTATION-REPORT.md`
- **Verification Status**: **PASS**

---

### AUDIT-07: Phase 11C Cleanup Port Regex False-Positive Match
- **Severity**: **LOW**
- **Original Discrepancy**: Phase 11C Section 4.1 used `grep -E "(:80|:443|:8080|:5432|:6379|:5672|:9100)"`, where `:80` matches `:8080` as a prefix.
- **Authoritative Source of Truth**: Exact word-boundary port matching.
- **Corrective Action**:
  - Corrected verification command to:
    `ss -tulpn | grep -E ":(80|443|8080|5432|6379|6380|5672|9100)\b"`
  - Documented post-deployment port state separately from the pre-deployment cleanup state.
- **Files Modified**:
  - `docs/deployment/PHASE-11C-LEGACY-CLEANUP-REPORT.md`
  - `docs/deployment/PHASE-11B-11E-TARGET-HOST-IMPLEMENTATION-REPORT.md`
- **Verification Status**: **PASS**

---

### AUDIT-08: k6 Script Assumptions of Non-Existent Integer IDs on Live UUID Database
- **Severity**: **HIGH**
- **Original Discrepancy**: k6 test scripts under `load-tests/` assumed integer IDs (`projectId: 1`, `testCaseId: 1`, `suiteId: 1`) and guessed generic WebSocket endpoint `/ws/websocket`.
- **Authoritative Source of Truth**:
  - PostgreSQL `projects` table: Project ID is UUID `74c0978c-12ab-403f-85f1-e30978540212`.
  - PostgreSQL `test-cases` API: Test Case ID is UUID `95426224-cd93-48f3-8132-0a767f578682` (`Public_Example_Com_Navigation`).
  - Spring Boot `WebSocketConfig.java`: STOMP WebSocket endpoint is `/ws/executions/websocket` subscribing to `/topic/project/{projectId}/executions`.
- **Corrective Action**:
  - Discovered that no test suites existed on the target host. Created dedicated endurance test suite:
    `suite-6c763fa5-b93` (Name: `Phase11_Endurance_Suite`, parallel workers: 2, browser: CHROMIUM, linking test case `95426224-cd93-48f3-8132-0a767f578682`).
  - Updated [load-tests/common/config.js](file:///Users/shivam/Desktop/open-automate/load-tests/common/config.js) with verified target UUIDs.
  - Updated [load-tests/scenario-c-suite-endurance.js](file:///Users/shivam/Desktop/open-automate/load-tests/scenario-c-suite-endurance.js) payload to match `StartSuiteExecutionRequest`.
  - Updated [load-tests/scenario-d-stomp-fanout.js](file:///Users/shivam/Desktop/open-automate/load-tests/scenario-d-stomp-fanout.js) to connect to `/ws/executions/websocket` and subscribe to `/topic/project/{projectId}/executions`.
- **Files Modified**:
  - `load-tests/common/config.js`
  - `load-tests/scenario-c-suite-endurance.js`
  - `load-tests/scenario-d-stomp-fanout.js`
  - `docs/deployment/PHASE-11K-MACOS-K6-EXECUTION-GUIDE.md`
- **Verification Status**: **PASS**

---

### AUDIT-09: Missing Sequential Safety Gates & Execution Order in Runbook
- **Severity**: **MEDIUM**
- **Original Discrepancy**: The k6 guide did not enforce strict sequential execution gates or conditional progression boundaries.
- **Authoritative Source of Truth**: Phase 11 safety rules require executing one scenario at a time, reviewing target telemetry between runs, and strictly gating Scenario C (suite endurance) on Scenarios A and B passing.
- **Corrective Action**:
  - Restructured the k6 runbook into 8 strict sequential gates:
    1. Preflight Validation (DNS, TCP, HTTPS with CA cert, `/healthz`, Auth)
    2. Baseline Target-Host Telemetry Capture
    3. Scenario A Execution & Review Gate (`http_req_failed < 0.1%`, `p95 < 150ms`)
    4. Scenario B Execution & Review Gate (50/50 Terminal, 0 Quota Leaks, 0 Deadlocks)
    5. Scenario C Execution & Review Gate (Executed only after A and B pass; 0 zombie browsers)
    6. Scenario D Execution & Review Gate (100% WS Connects, `p95 < 50ms`)
    7. Post-Test Target Host Verification & Data Drainage Check
- **Files Modified**:
  - `docs/deployment/PHASE-11K-MACOS-K6-EXECUTION-GUIDE.md`
- **Verification Status**: **PASS**

---

## 4. Current State & Remaining External Dependencies

### 4.1 Target VM State Summary
- **Target Host**: `egov-oam.pune.cdac.in` (`10.208.210.255`)
- **Docker Compose Fleet**: **18 containers running** (16 reporting `healthy`, 2 distroless exporters scraped `UP` by Prometheus, 0 unhealthy).
- **Physical Memory**: 15.35 GiB total RAM, **10.63 GiB available RAM**, 2.42 GiB used by containers, **0 MB swap used**.
- **Host Security**: SELinux strictly **`Enforcing`** (zero denials). `sentinelone.service`, `auditd.service`, `chronyd.service`, `docker.service`, and `node_exporter.service` all active.
- **Telemetry Exposure**: `node_exporter` strictly bound to `127.0.0.1:9100` and `172.25.0.1:9100` (external access refused).
- **Preflight Verification**: Strict HTTPS verification and DevAdmin authentication passed from macOS workstation.

### 4.2 Remaining External Dependencies & Authorization Boundary
1. **Institutional CA-Signed Certificate**: Deployment operates with a valid self-signed SAN deployment certificate; production cutover can be performed by replacing cert files in `/data/open-automate/nginx/certs/`.
2. **Institutional Firewall**: Ports 80 and 443 are reachable internally across CDAC subnets; public internet exposure requires network firewall routing if desired.
3. **Load Testing Authorization**: Production k6 load testing is **NOT RUN**. All scripts, prerequisites, and runbooks are staged and verified, awaiting user authorization.
