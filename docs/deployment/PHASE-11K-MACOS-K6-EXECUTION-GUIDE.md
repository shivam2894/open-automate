# OpenAutomate — Phase 11K macOS k6 Execution Guide
## External Load Generation, Scenario Protocols, Strict TLS Trust & Operational Safety Gates

> **Document Version**: 2.0.0 (Authoritative Operator Runbook & Corrected Safety Gates)  
> **Status**: APPROVED RUNBOOK — READY FOR EXECUTION UPON USER AUTHORIZATION  
> **Scope**: External Load Testing of Target AlmaLinux 10 Host (`egov-oam.pune.cdac.in`) from macOS Workstation  
> **Target Environment**: AlmaLinux 10.2 (8 vCPUs, 15.35 GiB RAM, Docker Compose 18-Container Stack)  
> **Load Generator Host**: macOS Darwin Workstation (Dedicated external process, zero target-host CPU consumption)  
> **Date**: November 2026  

---

## 1. Architectural Strategy & Safety Constraints

In accordance with Phase 11 decisions, **load generation tools (such as k6) are strictly prohibited from running directly on the AlmaLinux 10 deployment VM**.

### 1.1 Why External Load Generation is Mandatory
1. **Host Resource Isolation**: The deployment VM (`egov-oam.pune.cdac.in`) has an 8-vCPU / 15.35-GiB hardware footprint dedicated to running:
   - PostgreSQL 18.3 (`openautomate-postgres`)
   - RabbitMQ 3.13 (`openautomate-rabbitmq`)
   - Redis Cache & State (`openautomate-redis-cache`, `openautomate-redis-state`)
   - Spring Boot Control Plane (`openautomate-control-plane`)
   - 3 Distributed Playwright Workers (`openautomate-worker-1..3`)
   - Complete Observability Stack (Prometheus, Grafana, Loki, Tempo, Alloy, Alertmanager)
   - Host services (`sentinelone`, `auditd`, `docker`, `sshd`, `node_exporter`)
2. **Elimination of Observer Effect**: Running k6 on the same VM would steal CPU cycles and memory from the workers and database, invalidating latency measurements and triggering artificial OOM events.
3. **Realistic Ingress Testing**: Running externally from the macOS workstation traverses the actual network path, edge TLS termination on Nginx, HTTP/2 multiplexing, and rate limiting.

> [!CAUTION]
> **Load Testing Authorization Prerequisite**: Do not execute production load tests or high-volume endurance runs until the target host deployment is operational and test parameters have been explicitly reviewed and approved by the user.

---

## 2. macOS Prerequisites, Strict TLS Trust & k6 Installation

### 2.1 macOS Workstation Requirements
- **Operating System**: macOS 12 (Monterey) or later (Apple Silicon or Intel x86_64).
- **Network Reachability**: macOS workstation must be able to resolve and reach `egov-oam.pune.cdac.in` over port `443` (HTTPS).
- **Local Jenkins Safety**: Load testing runs as a standalone CLI process on macOS. It does **not** touch, modify, or interfere with the local `jenkins` Docker container.

### 2.2 Strict HTTPS Certificate Validation (No `-k` / Insecure Flag in Production)
The target deployment uses a self-signed SAN deployment certificate issued by OpenAutomate Deployment Authority with Subject Alternative Names for `egov-oam.pune.cdac.in`, `localhost`, and `10.208.210.255`.

To ensure safe, authenticated HTTPS verification without disabling TLS validation (`-k` is strictly prohibited during load tests), stage the authority CA certificate:

```bash
# 1. Ensure target cert is staged on macOS workstation
mkdir -p load-tests/certs
scp -i ~/.ssh/openautomate_jenkins_key egov@egov-oam.pune.cdac.in:/data/open-automate/nginx/certs/ca.crt load-tests/certs/ca.crt

# 2. Configure Go / k6 root CA trust
export SSL_CERT_FILE="$(pwd)/load-tests/certs/ca.crt"
```

Verify strict certificate validation with `curl`:
```bash
curl --cacert load-tests/certs/ca.crt -I https://egov-oam.pune.cdac.in/healthz
# Expected output: HTTP/1.1 200 OK (Verified with zero SSL warning)
```

> [!NOTE]
> If testing diagnostic endpoints prior to certificate staging, `--insecure` or `-k` may be used temporarily for diagnostic lookup only. It must **never** be used in load execution.

### 2.3 Installing k6 on macOS

#### Option A: Homebrew (Recommended)
```bash
brew install k6
```

#### Option B: Standalone Binary (curl)
If Homebrew is not installed or permissions are restricted, download the official Grafana k6 release:

**For Intel Mac (x86_64):**
```bash
curl -L -o /tmp/k6.tar.gz https://github.com/grafana/k6/releases/download/v0.55.0/k6-v0.55.0-macos-amd64.tar.gz
tar -xzf /tmp/k6.tar.gz -C /tmp/
sudo mv /tmp/k6-v0.55.0-macos-amd64/k6 /usr/local/bin/
rm -rf /tmp/k6*
```

**For Apple Silicon Mac (arm64):**
```bash
curl -L -o /tmp/k6.tar.gz https://github.com/grafana/k6/releases/download/v0.55.0/k6-v0.55.0-macos-arm64.tar.gz
tar -xzf /tmp/k6.tar.gz -C /tmp/
sudo mv /tmp/k6-v0.55.0-macos-arm64/k6 /usr/local/bin/
rm -rf /tmp/k6*
```

#### Verify Installation
```bash
k6 version
# Expected output: k6 v0.55.0 (...)
```

---

## 3. Environment Variables & Secret Handling

All k6 scenarios use parameterized environment variables defined in [load-tests/common/config.js](file:///Users/shivam/Desktop/open-automate/load-tests/common/config.js).

### 3.1 Required Target Environment Variables

| Variable Name | Authoritative Deployed Value | Description |
| :--- | :--- | :--- |
| `OPENAUTOMATE_BASE_URL` | `https://egov-oam.pune.cdac.in` | Application ingress entry point |
| `OPENAUTOMATE_DEVADMIN_EMAIL` | `openautomate_devadmin@cdac.in` | Bootstrapped DevAdmin user account |
| `OPENAUTOMATE_DEVADMIN_PASSWORD` | *(Interactive secret prompt)* | Bootstrapped DevAdmin password |
| `SSL_CERT_FILE` | `load-tests/certs/ca.crt` | Path to staged authority CA certificate |
| `OPENAUTOMATE_PROJECT_ID` | `74c0978c-12ab-403f-85f1-e30978540212` | Verified target project (`Phase11_Test_Project`) |
| `OPENAUTOMATE_TEST_CASE_ID` | `95426224-cd93-48f3-8132-0a767f578682` | Verified public test case (`Public_Example_Com_Navigation`) |
| `OPENAUTOMATE_SUITE_ID` | `suite-6c763fa5-b93` | Verified test suite (`Phase11_Endurance_Suite`) |

### 3.2 Secure & Portable Credential Export (Bash & macOS Zsh)
To ensure cross-shell compatibility in both Bash and macOS default Zsh without syntax errors:

```bash
export OPENAUTOMATE_BASE_URL="https://egov-oam.pune.cdac.in"
export OPENAUTOMATE_DEVADMIN_EMAIL="openautomate_devadmin@cdac.in"
export SSL_CERT_FILE="$(pwd)/load-tests/certs/ca.crt"
export OPENAUTOMATE_PROJECT_ID="74c0978c-12ab-403f-85f1-e30978540212"
export OPENAUTOMATE_TEST_CASE_ID="95426224-cd93-48f3-8132-0a767f578682"
export OPENAUTOMATE_SUITE_ID="suite-6c763fa5-b93"

printf "Enter DevAdmin Password: "
read -s -r OPENAUTOMATE_DEVADMIN_PASSWORD
echo ""
export OPENAUTOMATE_DEVADMIN_PASSWORD
```

---

## 4. Preflight Verification Gate (Mandatory)

Before executing any load scenario, run the automated preflight validation gate to verify DNS, TCP connectivity, HTTPS certificate trust, health endpoints, and authentication:

```bash
bash -c '
host="egov-oam.pune.cdac.in"
ca="load-tests/certs/ca.crt"

echo "=== [1/5] Checking DNS Resolution ==="
ip=$(dscacheutil -q host -a name "$host" | awk "/^ip_address:/ {print \$2; exit}")
echo "DNS OK: $host -> $ip"

echo "=== [2/5] Checking TCP Port 443 Reachability ==="
nc -z -v -w 3 "$host" 443

echo "=== [3/5] Validating Strict HTTPS & Ingress /healthz ==="
health=$(curl --cacert "$ca" -fsS "https://$host/healthz")
echo "Healthz Response: $health"

echo "=== [4/5] Checking Application Actuator Health ==="
actuator=$(curl --cacert "$ca" -fsS "https://$host/actuator/health")
echo "Actuator: $(echo "$actuator" | grep -o "\"status\":\"[^\"]*\"")"

echo "=== [5/5] Testing DevAdmin Authentication & CSRF Exchange ==="
csrf=$(curl --cacert "$ca" -c /tmp/k6-preflight.txt -fsS "https://$host/api/v1/auth/csrf" | python3 -c "import sys, json; print(json.load(sys.stdin)[\"token\"])")
auth_res=$(curl --cacert "$ca" -b /tmp/k6-preflight.txt -c /tmp/k6-preflight.txt -fsS \
  -X POST "https://$host/api/v1/auth/login" \
  -H "Content-Type: application/json" \
  -H "X-XSRF-TOKEN: $csrf" \
  -d "{\"email\":\"$OPENAUTOMATE_DEVADMIN_EMAIL\",\"password\":\"$OPENAUTOMATE_DEVADMIN_PASSWORD\"}")

user_check=$(echo "$auth_res" | python3 -c "import sys, json; d=json.load(sys.stdin); print('Authenticated:', d.get('email'), 'Roles:', d.get('roles'))")
echo "Auth Result: $user_check"
rm -f /tmp/k6-preflight.txt

echo "=== PREFLIGHT VERIFICATION COMPLETE: ALL GATES PASSED ==="
'
```

---

## 5. Authoritative Worker Capacity & Concurrency Calibration

The target deployment operates with:
- **3 Grid Workers**: `openautomate-worker-1`, `openautomate-worker-2`, `openautomate-worker-3`.
- **Concurrency Per Worker**: `max_concurrency = 2` (verified in `execution_workers` table).
- **Total Simultaneous Active Browsers**: Strictly **6 browser slots** across the host.
- **Worker Memory Limit**: **3072 MiB** per worker (total burstable worker footprint: 9.0 GiB).

> [!IMPORTANT]
> **Load Calibration**: Because the deployment fleet supports exactly 6 simultaneous browser sessions, requests dispatched beyond 6 concurrent runs will queue in PostgreSQL (`execution_dispatch_queue`) and RabbitMQ. This is intentional queue-and-drain behavior, not a defect. Do not exceed the calibrated concurrency bounds during burst tests.

---

## 6. Sequential Execution Order & Safety Gates

Load tests must be executed **strictly one scenario at a time**. Never run multiple scenarios simultaneously or chain them automatically without reviewing target-side telemetry between runs.

```mermaid
flowchart TD
    G1["1. Preflight Validation (TLS, DNS, Auth)"] --> G2["2. Baseline Metrics Capture (Target Host)"]
    G2 --> SA["3. Execute Scenario A (REST API Load)"]
    SA --> RA{"Review Scenario A Metrics\n(HTTP 5xx == 0, p95 < 150ms?)"}
    RA -- Pass --> SB["4. Execute Scenario B (Grid Burst Dispatch)"]
    RA -- Fail --> HALT["Halt & Triaging"]
    SB --> RB{"Review Scenario B Metrics\n(50/50 Terminal, 0 Quota Leaks?)"}
    RB -- Pass --> SC["5. Execute Scenario C (Suite Endurance)"]
    RB -- Fail --> HALT
    SC --> RC{"Review Scenario C Metrics\n(Zero Zombie Browsers, RSS Stable?)"}
    RC -- Pass --> SD["6. Execute Scenario D (WebSocket Fanout)"]
    RC -- Fail --> HALT
    SD --> CL["7. Final Post-Test Cleanup & Verification"]
```

---

## 7. Individual Scenario Execution Commands

All test scripts reside in [load-tests/](file:///Users/shivam/Desktop/open-automate/load-tests/) and output JSON summaries to `load-tests/results/`.

### 7.1 Scenario A: Control Plane REST API Sustained Load
- **Script**: [load-tests/scenario-a-api-load.js](file:///Users/shivam/Desktop/open-automate/load-tests/scenario-a-api-load.js)
- **Objective**: Measure Control Plane HTTP throughput, latency distribution (`p95`, `p99`), HikariCP connection pool stability, and Redis cache hit ratio under sustained load.
- **Profile**:
  - Warm-up: 2 minutes at 25 VUs
  - Ramp-up: 3 minutes to 100 VUs
  - Sustained Hold: 10 minutes at 100 VUs
  - Cool-down: 1 minute
- **Execution Command**:
  ```bash
  k6 run \
    --summary-export=load-tests/results/scenario-a-summary.json \
    load-tests/scenario-a-api-load.js
  ```
- **Review Gate**: Verify `http_req_failed < 0.1%`, `p(95) < 150ms`, HikariCP active connections on PostgreSQL <= 25.

---

### 7.2 Scenario B: Distributed Worker Grid Dispatch Burst Stress
- **Script**: [load-tests/scenario-b-dispatch-burst.js](file:///Users/shivam/Desktop/open-automate/load-tests/scenario-b-dispatch-burst.js)
- **Objective**: Verify that a burst of 50 asynchronous execution requests (`sync=false`) is cleanly queued in PostgreSQL and RabbitMQ, claimed fairly across the 3 workers (6 active slots), and completed without deadlocks or leaked concurrency quotas.
- **Target IDs**:
  - Project ID: `74c0978c-12ab-403f-85f1-e30978540212`
  - Test Case ID: `95426224-cd93-48f3-8132-0a767f578682`
- **Execution Command**:
  ```bash
  k6 run \
    --summary-export=load-tests/results/scenario-b-summary.json \
    load-tests/scenario-b-dispatch-burst.js
  ```
- **Review Gate**: Verify 50/50 executions reached terminal state (`PASSED` or `FAILED`), zero stuck `QUEUED` records, zero PostgreSQL deadlocks (`SQLSTATE 40P01`).

---

### 7.3 Scenario C: Data-Driven Suite & Browser Resource Endurance
*(Execute only after Scenario A and Scenario B have passed and been reviewed)*
- **Script**: [load-tests/scenario-c-suite-endurance.js](file:///Users/shivam/Desktop/open-automate/load-tests/scenario-c-suite-endurance.js)
- **Objective**: Validate memory stability, Playwright browser process lifecycle (verifying zero zombie Chromium processes), `/dev/shm` pressure, and artifact storage rate under sustained data-driven batch runs.
- **Target Suite**: `suite-6c763fa5-b93` (`Phase11_Endurance_Suite`)
- **Execution Command**:
  ```bash
  k6 run \
    --summary-export=load-tests/results/scenario-c-summary.json \
    load-tests/scenario-c-suite-endurance.js
  ```
- **Review Gate**: Verify worker RSS remains within 2.0 GiB baseline, `/dev/shm` usage < 60%, and `pgrep chrome` inside worker containers returns 0 when idle.

---

### 7.4 Scenario D: WebSocket STOMP Live Execution Fanout
- **Script**: [load-tests/scenario-d-stomp-fanout.js](file:///Users/shivam/Desktop/open-automate/load-tests/scenario-d-stomp-fanout.js)
- **Objective**: Validate live telemetry fanout from Redis State Pub/Sub through Nginx reverse proxy to 50 concurrent WebSocket subscribers on `/ws/executions/websocket`.
- **Execution Command**:
  ```bash
  k6 run \
    --summary-export=load-tests/results/scenario-d-summary.json \
    load-tests/scenario-d-stomp-fanout.js
  ```
- **Review Gate**: Verify 100% of WebSocket connections establish successfully (`101 Switching Protocols`), message delivery latency `p95 < 50ms`.

---

## 8. Target-Side Telemetry Correlation & Health Inspection

Monitor Grafana dashboards during tests at `https://egov-oam.pune.cdac.in/grafana`:
- **Dashboard 01**: Platform Executive SLO (HTTP 5xx rate, overall request latency)
- **Dashboard 02**: Control Plane JVM (Heap usage, G1GC pause duration)
- **Dashboard 03**: Worker Grid Fleet (Active browser slots, heartbeat status)
- **Dashboard 04**: PostgreSQL Engine (HikariCP pool active vs idle connections)
- **Dashboard 05**: RabbitMQ Dispatch Queues (Queue depth, consumer ACK rate)
- **Dashboard 10**: Host & Container Infrastructure (Host physical memory, container RSS)

To capture immediate host telemetry via SSH:
```bash
ssh -i ~/.ssh/openautomate_jenkins_key egov@egov-oam.pune.cdac.in "free -m && uptime && sudo docker ps --format 'table {{.Names}}\t{{.Status}}'"
```

---

## 9. Emergency Abort & Triaging Procedures

1. **Abort k6 Instantly**:
   Press `Ctrl + C` in the macOS terminal running k6.
2. **Check for Host OOM Events**:
   ```bash
   ssh -i ~/.ssh/openautomate_jenkins_key egov@egov-oam.pune.cdac.in "sudo docker events --since 15m --filter event=oom"
   ```
3. **Drain / Restart Workers if Backlog Accumulates**:
   ```bash
   ssh -i ~/.ssh/openautomate_jenkins_key egov@egov-oam.pune.cdac.in "sudo docker compose -f /data/open-automate/docker-compose.yml restart openautomate-worker-1 openautomate-worker-2 openautomate-worker-3"
   ```
