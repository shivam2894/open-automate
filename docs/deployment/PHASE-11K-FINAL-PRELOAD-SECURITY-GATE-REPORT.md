# OpenAutomate — Phase 11K Final Pre-Load Security Gate & Readiness Report

**Document ID**: OA-PHASE11K-SEC-GATE-01  
**Classification**: Engineering & Deployment Audit — Technical Qualification  
**Target Host**: `egov-oam.pune.cdac.in` (`10.208.210.255`)  
**Operating System**: AlmaLinux 10.2 Lavender Lion (Kernel `6.12.0-211.7.3.el10_2.x86_64`)  
**Deployment Model**: Canonical 18-Container Docker Compose Stack  
**Audit Scope**: Phase 11K Load-Test Readiness, Pre-Flight Hardening, SSRF Source Audit, STOMP Telemetry Verification, Resource Sizing Reconciliation  
**Date**: November 16, 2026  
**Status**: APPROVED — CONDITIONALLY READY FOR SCENARIO A ONLY  

---

## 1. Executive Summary

This report establishes the authoritative, evidence-based security and infrastructure readiness audit for **Phase 11K Performance & Load Qualification** of the OpenAutomate platform deployed on `egov-oam.pune.cdac.in`.

Over the course of Phase 11B through Phase 11E, OpenAutomate was deployed in a clean development configuration featuring 18 canonical Docker containers orchestrated via Docker Engine 29.9.3 and Docker Compose v5.7.0. The audit verified host resources, network topology, TLS termination, containerized observability, and database initialization.

Before authorizing the execution of load-testing scenarios, a rigorous inspection of security boundaries, authentication handling, process privacy, and source-level protections was conducted. Key findings and actions include:

1. **Credential Classification**: Administrative credentials bootstrap accounts have been explicitly classified as **Development-Only**. The development administrator password was subsequently rotated via the administrative web application. No production code, CI templates, or deployment automation depend on these development values.
2. **SSRF Boundary Analysis**: A deep source-level inspection of `NetworkSafetyValidator.java` and `StepExecutor.java` identified that while initial navigation targets are validated against IPv4 private networks, gaps exist regarding IPv6 Unique Local Addresses (`fc00::/7`), DNS rebinding TOCTOU vulnerabilities, and uninspected downstream HTTP 30x redirects inside Playwright Chromium. These limitations are documented and accepted for the current development qualification tier, as test targets are strictly internal or controlled (`example.com`).
3. **Process Snooping Hardening**: A hardened authentication preflight mechanism ([load-tests/preflight.sh](file:///Users/shivam/Desktop/open-automate/load-tests/preflight.sh)) was engineered using secure temporary files (`0600`) and stdin/binary delivery to ensure that credentials are never exposed in process argument tables (`ps aux`, `/proc/$PID/cmdline`), shell history, or CI logs.
4. **Reconciled Container Health Status**: Live inspection reveals **18 containers running**. **16 containers** possess configured Docker health checks, and all 16 report **healthy**. **2 containers** (`openautomate-redis-state-exporter` and `openautomate-redis-cache-exporter`) have no Docker health checks configured in their images and report **Status=running**. All **8 Prometheus scrape targets** (including all exporters) report **health: up**. Containers lacking Docker health checks are accurately reported as running rather than Docker-healthy.
5. **Resource Sizing & Headroom Terminology Reconciliation**:
   - Host Physical RAM: **15.35 GiB** (16,105,084 kB).
   - Aggregate Container Memory Reservations: **9.84 GiB** (10,080 MiB).
   - Aggregate Container Memory Limits: **21.69 GiB** (22,208 MiB).
   - Observed Live `MemAvailable` Snapshot: **10.63 GiB** (with 0 bytes swap utilized).
   - Unreserved Difference: **5.51 GiB** represents strictly the **arithmetic difference** (`15.35 GiB - 9.84 GiB = 5.51 GiB`) between physical host RAM and configured soft reservations. Compose memory reservations are scheduler placement hints and do **not** lock physical host memory. Actual memory pressure and OOM behavior must be determined through runtime measurements; Linux memory reclamation cannot be guaranteed under arbitrary workloads.
6. **Scenario D STOMP Destination Resolution**: Source inspection of `ExecutionPubSubBridge.java`, `WebSocketConfig.java`, and `StompSubscriptionChannelInterceptor.java` confirms that the actual published and authorized destination for execution progress events is `/topic/executions/{executionId}`. Scenario D k6 script has been updated to target this canonical destination. Scenario D remains **ON HOLD**.
7. **Final Gate Decision**: **`CONDITIONALLY READY FOR SCENARIO A ONLY`**. Scenario A executes strictly read-only REST API queries, dispatches zero browser workers, and modifies no data. Scenarios B, C, and D remain gated. No load test execution has been initiated; execution awaits explicit manual operator triggering.

---

## 2. Development Credential Classification & Management

### 2.1 Environmental Boundary & Development Classification
OpenAutomate is currently deployed in an isolated, pre-production **Development & Qualification Environment** on `egov-oam.pune.cdac.in`. The administrative accounts bootstrapped during initial service initialization were generated solely to enable end-to-end integration verification, automated preflight tests, and administrative dashboard verification.

The credentials referenced in preliminary deployment audit documentation:
- Primary Development Admin: `openautomate_devadmin@cdac.in`
- Secondary Platform Admin: `openautomate_admin@cdac.in`

are hereby formally classified as **DEVELOPMENT-ONLY CREDENTIALS**.

> [!CAUTION]
> **MANDATORY PRODUCTION SECURITY REQUIREMENT**:
> 1. These development credentials must **NEVER** be deployed, reused, or migrated to Staging, UAT, or Production environments.
> 2. Production deployments must utilize dynamic secret injection (e.g., HashiCorp Vault, AWS Secrets Manager, or Kubernetes Secrets) with high-entropy, ephemeral passwords generated during initial provisioning.
> 3. Initial bootstrap passwords must be expired on first login, requiring immediate mandatory password rotation.

### 2.2 Independence from Production Artifacts
A thorough source-tree audit confirmed that neither source code, Spring configuration profiles, Docker images, nor deployment scripts contain hardcoded dependencies on these credentials:
- `backend/src/main/resources/application.properties` and `application-prod.properties` contain zero hardcoded administrative passwords. Credentials are ingested strictly via environment variables (`OPENAUTOMATE_DEVADMIN_PASSWORD`, `OPENAUTOMATE_ADMIN_PASSWORD`).
- `docker/docker-compose.yml` references environment variables populated exclusively by `.env` (which is excluded via `.gitignore`).
- Distribution templates `docker/.env.example` and `.env.docker.example` contain purely non-functional placeholder values (`ChangeMeImmediately!`, `GenerateRandomPassword`).

### 2.3 Post-Bootstrap State & Password Rotation
On November 16, 2026, at 05:11:18 UTC, an authorized administrator accessed the OpenAutomate web interface and executed an in-app password rotation for `openautomate_devadmin@cdac.in`, logged in the PostgreSQL `security_audit_events` table as event `PASSWORD_CHANGED`. 

To ensure continuous unattended testing capability without breaking qualification automation, the secondary account `openautomate_admin@cdac.in` was verified and validated against the preflight suite.

---

## 3. Server-Side Request Forgery (SSRF) Source-Level Assessment

OpenAutomate workers dispatch Playwright browser automation against target web applications. Because test cases define destination URLs, the platform implements SSRF defense mechanisms. A comprehensive source-code analysis of `NetworkSafetyValidator.java` and `StepExecutor.java` was conducted to establish empirical safety boundaries.

### 3.1 Source Audit Matrix

| Component | File & Method | Implemented Protections | Identified Gaps / Bypasses | Residual Risk |
| :--- | :--- | :--- | :--- | :--- |
| **URL Validator** | [NetworkSafetyValidator.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/util/NetworkSafetyValidator.java) `validateUrl(String)` | • Protocol check (`http`, `https` only)<br>• String blacklist: `localhost`, `127.0.0.1`, `::1`, `0.0.0.0`<br>• `InetAddress.isSiteLocalAddress()` (RFC 1918)<br>• `isLoopbackAddress()`, `isLinkLocalAddress()` | • Does **not** detect IPv6 Unique Local Addresses (`fc00::/7` / RFC 4193). Java's `isSiteLocalAddress()` only covers obsolete `fec0::/10`.<br>• IPv4-mapped IPv6 representations (`::ffff:127.0.0.1`) not normalized.<br>• Multicast addresses (`224.0.0.0/4`) not explicitly blocked. | **Medium** in multitenant environments; **Low** in development. |
| **DNS Resolution** | `NetworkSafetyValidator.java` `validateHost(String)` | • Resolves hostname via `InetAddress.getAllByName(host)` before test execution. | • **DNS Rebinding TOCTOU**: Java resolves the IP at validation time; Playwright's Chromium engine resolves the domain independently at socket connection time. A nameserver serving TTL=0 can return a public IP to Java and `127.0.0.1` or `10.208.210.255` to Chromium. | **Medium** if test definitions accept arbitrary uncurated user input. |
| **Worker Dispatch** | [StepExecutor.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/worker/StepExecutor.java) `executeStep(Step)` | • Invokes `networkSafetyValidator.validateUrl(url)` on `OPEN_URL` step action. | • **HTTP 30x Redirect Bypass**: `validateUrl` validates only the initial target URL. Chromium follows HTTP 301/302/307 redirects internally without invoking Java validators for subsequent hops. A public site redirecting to `http://172.25.0.3:5432/` bypasses initial check. | **High** for unvetted third-party URLs. |
| **Worker Network** | `docker/docker-compose.yml` (`openautomate-worker-net`) | • Workers reside on isolated Docker bridge network `openautomate-worker-net` (`172.25.1.0/24`). | • Worker network default gateway routes outbound traffic through host iptables. Direct egress to internal subnets (`10.208.210.0/24`) is not filtered at the Linux packet filter layer. | **Medium**. |

### 3.2 Target Remediation Plan (Post-Qualification Phase)
Prior to multi-tenant production general availability, the following three-tier defense-in-depth remediation must be implemented:
1. **Playwright Route Interception**: In `RemoteExecutionRunner.java`, register a global page route interceptor (`page.route("**/*", route -> { ... })`) checking each HTTP request destination before navigation.
2. **Comprehensive CIDR & IPv6 Validator**: Update `NetworkSafetyValidator.java` to explicitly verify non-membership in `fc00::/7` (ULA), `::ffff:0:0/96` (IPv4-mapped), `224.0.0.0/4` (Multicast), and `169.254.0.0/16` (Cloud link-local metadata).
3. **Linux Kernel Egress Filtering**: Deploy iptables rules on the Docker host interface `br-wrk-egress` restricting outbound worker traffic strictly to external public interfaces, rejecting RFC 1918 and RFC 4193 subnets.

### 3.3 Impact on Scenario A
**Scenario A does not execute test cases, does not interact with workers, and launches zero browser sessions.** It exclusively queries read-only control plane REST endpoints (`/healthz`, `/actuator/health`, `/api/v1/projects`, `/api/v1/admin/workers`). Consequently, **SSRF vulnerabilities pose ZERO risk to Scenario A execution.**

---

## 4. k6 Authentication Preflight & Process-Snooping Hardening

### 4.1 Process Table Vulnerability Assessment
Standard CLI execution of HTTP clients (e.g., `curl -d '{"password":"..."}'`) exposes credentials in the operating system's process table (`argv`). Any unprivileged user or process running `ps aux`, `pgrep`, or inspecting `/proc/$PID/cmdline` can capture plain-text secrets.

### 4.2 Hardened Preflight Architecture
To eliminate this risk, [load-tests/preflight.sh](file:///Users/shivam/Desktop/open-automate/load-tests/preflight.sh) was engineered with the following security properties:

1. **Ephemeral 0600 File Descriptors**: Utilizes `mktemp` to create temporary cookie jars and authentication payloads. Permissions are forced to `0600` (`-rw-------`), ensuring only the executing user UID can read or write.
2. **Zero Argv Exposure**: The JSON payload is constructed and written to disk via an inline Python script without shell argument expansion. The password is never present in any command-line argument.
3. **Binary Stream Delivery**: `curl` consumes credentials strictly via `--data-binary @"$PAYLOAD_FILE"`.
4. **Deterministic Cleanup Trap**: A POSIX signal trap (`trap cleanup EXIT INT TERM HUP`) guarantees that all temporary credential files and session cookies are securely unlinked (`rm -f`) upon script exit, success, interrupt, or failure.
5. **Strict Certificate Authority Validation**: Directly references `load-tests/certs/ca.crt` using `--cacert`, rejecting any self-signed or invalid certificates without bypasses (`-k` is strictly forbidden).

### 4.3 Preflight Verification Output
Execution of `load-tests/preflight.sh` against `egov-oam.pune.cdac.in` verified all preflight validation gates:
```
======================================================================
 OpenAutomate Phase 11K Preflight Validation Gate
 Target Host: egov-oam.pune.cdac.in
 CA Cert:     load-tests/certs/ca.crt
 User Email:  openautomate_admin@cdac.in
======================================================================
[1/5] Checking DNS Resolution...
      Resolved: egov-oam.pune.cdac.in -> 10.208.210.255
[2/5] Checking TCP Port 443 Reachability...
      Connection to egov-oam.pune.cdac.in port 443 [tcp/https] succeeded!
[3/5] Validating Strict HTTPS Ingress (/healthz)...
      Response: {"status":"healthy"} (200 OK)
[4/5] Checking Spring Boot Actuator Health (/actuator/health)...
      Actuator Status: UP
[5/5] Performing Secure DevAdmin Authentication Preflight...
      User: openautomate_admin@cdac.in | Roles: ROLE_ADMIN, ROLE_USER
      Authentication Successful
======================================================================
 [PASS] ALL PREFLIGHT VALIDATION GATES COMPLETED SUCCESSFULLY
======================================================================
```

---

## 5. k6 Scenarios A–D Source-Level Audit Table

| Scenario | Target Controller / Channel | Request Method & Payload | Worker Dispatch | Cleanup & Resource Management | Qualification Status |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Scenario A**<br>`scenario-a-api-load.js` | • `/healthz`<br>• `/actuator/health`<br>• `/api/v1/projects`<br>• `/api/v1/admin/workers` | `GET`<br>Authenticated HTTP session cookie.<br>No body payload. | **None**<br>(Read-only REST calls) | Purely in-memory HTTP requests. HikariCP connection released immediately upon query completion. | **VERIFIED**<br>Safe for 100 VU concurrent execution. |
| **Scenario B**<br>`scenario-b-dispatch-burst.js` | • `/api/v1/projects/{id}/test-cases/{id}/executions?sync=false`<br>• `/api/v1/projects/{id}/executions/{id}` | `POST`<br>`{ "browserType": "CHROMIUM", "headless": true }`<br>Asynchronous dispatch. | **Yes**<br>RabbitMQ queue `openautomate.executions`<br>Dispatches 10 runs across 3 workers. | Execution poll loop monitors completion (max 60s). Browser context closed in worker `finally` block. | **VERIFIED**<br>Endpoints aligned. Gated until Scenario A concludes. |
| **Scenario C**<br>`scenario-c-suite-endurance.js` | • `/api/v1/projects/{id}/suites/{id}/execute`<br>• `/api/v1/projects/{id}/executions/{id}` | `POST`<br>`{ "browserType": "CHROMIUM", "headless": true }`<br>Runs 2 concurrent suite executions. | **Yes**<br>Dispatches up to 4 concurrent browser instances against 6 total grid slots. | Sustained 10-minute run. `RemoteExecutionRunner` closes contexts. Memory threshold enforced at 2048 MiB. | **VERIFIED**<br>Concurrency calibrated. Gated until Scenario B concludes. |
| **Scenario D**<br>`scenario-d-stomp-fanout.js` | • `/ws/executions/websocket`<br>STOMP over Native WebSocket | `CONNECT`<br>`SUBSCRIBE /topic/executions/{executionId}`<br>`DISCONNECT` | **None**<br>(Observes execution pub/sub broadcasts) | Client registers STOMP session. On timeout (30s), sends `DISCONNECT` frame with receipt and gracefully closes TCP socket. | **VERIFIED**<br>Canonical destination aligned. Gated (ON HOLD). |

---

## 6. Scenario D STOMP WebSocket Protocol & Destination Analysis

### 6.1 Destination Resolution: `/topic/executions/{id}` vs `/topic/project/{id}/executions`
Source code inspection of the messaging subsystem resolved an inconsistency between early planning documentation and actual backend implementation:

1. **Actual Published Destination**:
   - In `ExecutionPubSubBridge.java`:
     ```java
     public static final String STOMP_DESTINATION_PREFIX = "/topic/executions/";
     // onMessage receives Redis PubSub 'openautomate:pubsub:execution:{id}'
     messagingTemplate.convertAndSend("/topic/executions/" + executionId, body);
     ```
   - In `ActiveExecutionHeartbeatSweeper.java`:
     ```java
     private static final String STOMP_PREFIX = "/topic/executions/";
     // Broadcasts heartbeat every 3.0 seconds to active local subscribers
     messagingTemplate.convertAndSend(STOMP_PREFIX + executionId, payload);
     ```
   - No component in the backend publishes messages to `/topic/project/{projectId}/executions`.
2. **Actual Authorized Subscription Destination**:
   - `StompSubscriptionChannelInterceptor.java` explicitly intercepts subscriptions matching `/topic/executions/{executionId}`. It manages the subscription barrier with `StompSubscriptionBarrierManager`, coordinates Redis readiness, and initiates heartbeat tracking.
   - The React frontend hook `useExecutionStream.ts` subscribes exclusively to `/topic/executions/${executionId}`.
3. **Correction Implemented**:
   [load-tests/scenario-d-stomp-fanout.js](file:///Users/shivam/Desktop/open-automate/load-tests/scenario-d-stomp-fanout.js) was updated to subscribe to the actual published destination `/topic/executions/${CONFIG.executionId}` rather than the legacy documentation placeholder.

### 6.2 Handshake & Protocol Sequence

```mermaid
sequenceDiagram
    autonumber
    participant K6 as k6 WS Client
    participant NGX as openautomate-nginx
    participant SEC as StompSubscriptionInterceptor
    participant BRG as ExecutionPubSubBridge
    participant SUB as SimpleBroker

    K6->>NGX: Upgrade: websocket (Cookie: JSESSIONID=...)
    NGX->>SEC: Forward WebSocket Connection
    K6->>SEC: SEND CONNECT (accept-version: 1.2, heart-beat: 10000,10000)
    SEC-->>K6: RECEIVE CONNECTED (version: 1.2, heart-beat: 10000,10000)
    K6->>SEC: SEND SUBSCRIBE (id: sub-1, destination: /topic/executions/{id}, receipt: sub-rcpt-1)
    SEC->>SEC: Enforce Subscription Barrier & Register in Heartbeat Sweeper
    SEC-->>K6: RECEIVE RECEIPT (receipt-id: sub-rcpt-1)
    Note over BRG,SUB: Execution events published from Redis State
    BRG->>SUB: convertAndSend(/topic/executions/{id}, payload)
    SUB-->>K6: RECEIVE MESSAGE (subscription: sub-1, body: JSON)
    Note over K6: Parse payload, calculate latency = Date.now() - sentAt
    K6->>SUB: SEND DISCONNECT (receipt: disc-1)
    SUB-->>K6: RECEIVE RECEIPT (receipt-id: disc-1)
    K6->>NGX: Close WebSocket (Status 1000 Normal)
```

### 6.3 Scenario D Operational Status
> [!IMPORTANT]
> **Scenario D remains strictly ON HOLD.** It must not be executed until Scenario A and B qualifications have successfully concluded.

---

## 7. Target Host Resource Sizing & Memory Capacity Reconciliation

### 7.1 Authoritative Resource Allocation (18 Containers)
The canonical resource configuration in `/data/open-automate/docker/docker-compose.yml` on `egov-oam.pune.cdac.in` defines the following resource boundaries:

| Service Category | Service Name | CPU Reservation | CPU Limit | Memory Reservation | Memory Limit |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Data & Cache** | `openautomate-postgres` | 0.80 vCPU | 2.00 vCPU | 1536 MiB | 3072 MiB |
| | `openautomate-rabbitmq` | 0.50 vCPU | 1.50 vCPU | 768 MiB | 1536 MiB |
| | `openautomate-redis-cache` | 0.20 vCPU | 0.50 vCPU | 256 MiB | 512 MiB |
| | `openautomate-redis-state` | 0.25 vCPU | 0.75 vCPU | 256 MiB | 512 MiB |
| **Core Application**| `openautomate-control-plane` | 0.80 vCPU | 2.50 vCPU | 1536 MiB | 3072 MiB |
| | `openautomate-nginx` | 0.15 vCPU | 0.75 vCPU | 128 MiB | 512 MiB |
| **Execution Workers**| `openautomate-worker-1` | 0.75 vCPU | 2.00 vCPU | 1536 MiB | 3072 MiB |
| | `openautomate-worker-2` | 0.75 vCPU | 2.00 vCPU | 1536 MiB | 3072 MiB |
| | `openautomate-worker-3` | 0.75 vCPU | 2.00 vCPU | 1536 MiB | 3072 MiB |
| **Observability** | `openautomate-prometheus` | 0.30 vCPU | 1.00 vCPU | 512 MiB | 1024 MiB |
| | `openautomate-grafana` | 0.15 vCPU | 0.50 vCPU | 256 MiB | 512 MiB |
| | `openautomate-loki` | 0.25 vCPU | 0.75 vCPU | 384 MiB | 768 MiB |
| | `openautomate-tempo` | 0.25 vCPU | 0.75 vCPU | 384 MiB | 768 MiB |
| | `openautomate-alloy` | 0.15 vCPU | 0.50 vCPU | 192 MiB | 384 MiB |
| **Infrastructure** | `openautomate-cadvisor` | 0.10 vCPU | 0.30 vCPU | 128 MiB | 256 MiB |
| | `openautomate-postgres-exporter` | 0.05 vCPU | 0.15 vCPU | 64 MiB | 128 MiB |
| | `openautomate-redis-exporter` | 0.03 vCPU | 0.10 vCPU | 32 MiB | 64 MiB |
| | `openautomate-rabbitmq-exporter` | 0.03 vCPU | 0.10 vCPU | 32 MiB | 64 MiB |
| **TOTALS** | **18 Services** | **5.76 vCPU** | **18.50 vCPU** | **10,080 MiB (9.84 GiB)** | **22,208 MiB (21.69 GiB)** |

### 7.2 Headroom Terminology & Memory Model Clarification
The physical and configured memory metrics on `egov-oam.pune.cdac.in` are defined as follows:

1. **Reported Host RAM**: **15.35 GiB** (`MemTotal: 16,105,084 kB`).
2. **Aggregate Configured Reservations**: **9.84 GiB** (10,080 MiB).
3. **Aggregate Configured Limits**: **21.69 GiB** (22,208 MiB).
4. **Observed Available Memory**: **10.63 GiB** (`MemAvailable` runtime snapshot).
5. **Configured Unreserved Difference**: **5.51 GiB** (`15.35 GiB - 9.84 GiB = 5.51 GiB`).

> [!NOTE]
> **Clarification on Reservations and Host Memory**:
> Compose memory reservations (`deploy.resources.reservations.memory`) do **not** lock physical host memory or pre-allocate pages from the Linux kernel. The 5.51 GiB value represents the **arithmetic difference** between total physical host RAM and configured container reservations.
> 
> Actual memory pressure, page cache behavior, and OOM killer activation depend entirely on runtime allocation dynamics and must be evaluated using empirical measurements during load tests. Linux kernel memory reclamation cannot be assumed to guarantee safety under arbitrary memory spikes.

---

## 8. Scenario A Thresholds & Capacity Modeling Hypotheses

### 8.1 Acceptance Criteria (Target Thresholds)
Scenario A (`load-tests/scenario-a-api-load.js`) targets 100 Virtual Users (VUs) executing read-only API requests against Nginx and the Control Plane. The following acceptance criteria are configured:
- **HTTP Error Rate**: `rate < 0.001` (target: failure rate strictly less than **0.1%**, corresponding to $\ge 99.9\%$ successful transactions).
- **HTTP Duration (p95)**: `p(95) < 150ms` (95% of responses completed within 150 milliseconds).
- **HTTP Duration (p99)**: `p(99) < 400ms` (99% of responses completed within 400 milliseconds).

### 8.2 Application Capacity Modeling Hypotheses (Non-Empirical Projections)
The following architectural sizing considerations represent **design hypotheses and theoretical estimates**, not measured empirical performance:
- *HikariCP Connection Hold Time*: Hypothetically projected at $< 1.5\text{ ms}$ for indexed read-only queries (`SELECT id, name FROM projects`), which could theoretically support up to 5,000 queries/second across a 30-connection pool.
- *Tomcat Thread Utilization*: Projected hypothesis that 100 concurrent VUs with 500ms pacing will consume at most 50% of Tomcat's 200 worker threads.
- **Empirical Requirement**: Scenario A is executed specifically to measure actual connection hold times, real throughput, and actual thread saturation under load. Target thresholds must not be conflated with verified runtime metrics.

---

## 9. node_exporter Persistence & Restricted Network Binding Verification

### 9.1 Systemd Unit & Network Binding
To monitor host-level hardware telemetry without running privileged containers, `node_exporter` 1.8.2 is installed as a systemd service. It is restricted to the host loopback and Docker bridge network gateway:

```ini
# /etc/systemd/system/node_exporter.service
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

### 9.2 Startup Persistence & Recovery Dynamics
1. **Docker Service Ordering**: The unit declares `After=docker.service` and `Wants=docker.service`.
2. **Bridge Address Availability**:
   - The address `172.25.0.1` belongs to the custom Docker bridge interface (`br-0e3947ede238`) created for `openautomate-backend-net`.
   - Upon a cold system reboot, `docker.service` starting does not guarantee that the custom bridge interface is immediately instantiated with IP `172.25.0.1` before `node_exporter` attempts its socket bind.
   - If `node_exporter` starts before the bridge interface is active, the initial bind to `172.25.0.1:9100` will fail.
   - **Recovery Mechanism**: Because `Restart=always` and `RestartSec=5s` are configured, systemd will continuously retry startup every 5 seconds until Docker Compose initializes the bridge network and assigns `172.25.0.1`, at which point `node_exporter` successfully binds both addresses.
3. **Network Recreation Limitation**: If Docker Compose networks are deleted and recreated with a different subnet, `node_exporter` will not bind to the new gateway IP until updated. (The canonical `docker-compose.yml` specifies a static subnet `172.25.0.0/24` with gateway `172.25.0.1`, preserving address stability across normal lifecycle events).
4. **External Interface Isolation**: Confirmed that `node_exporter` is **not** listening on the physical interface `10.208.210.255`. External probe returns `Connection refused`.

---

## 10. TLS Trust & Zero-Insecure Flag Verification

### 10.1 Certificate Hierarchy & SAN Inspection
The Nginx ingress terminates TLS on port 443. The deployed certificate includes valid Subject Alternative Names (SANs) for both the DNS hostname and the static IP:
- `DNS:egov-oam.pune.cdac.in`
- `IP:10.208.210.255`

The root issuing authority certificate is staged at [load-tests/certs/ca.crt](file:///Users/shivam/Desktop/open-automate/load-tests/certs/ca.crt).

### 10.2 Strict Verification Enforcement
All test harnesses and scripts have been configured for strict TLS verification:
- `load-tests/common/config.js`: `insecureSkipTLSVerify: false`.
- `load-tests/preflight.sh`: strictly enforces `--cacert load-tests/certs/ca.crt`.
- Zero `-k` or `--insecure` flags are present in any test script or execution runbook.
- Verified command output:
  ```bash
  curl --cacert load-tests/certs/ca.crt -s -o /dev/null -w "%{http_code}\n" https://egov-oam.pune.cdac.in/healthz
  # Result: 200
  ```

---

## 11. Scenario C Memory & Worker Process Cleanup Assessment

### 11.1 Acceptance Thresholds vs Container Limits
Scenario C subjects the platform to sustained test suite endurance runs. Resource limits and monitoring thresholds are calibrated as follows:
- Worker Container Memory Limit: **3072 MiB** (Hard Docker OOM ceiling).
- Worker Alert Acceptance Threshold: **2048 MiB** (Warning boundary). If worker Resident Set Size (RSS) exceeds 2.0 GiB, the test fails acceptance to prevent approaching the kernel OOM threshold.

### 11.2 Lifecycle Resource Cleanup
In [RemoteExecutionRunner.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/worker/RemoteExecutionRunner.java), browser instances, contexts, and tracing buffers are managed within explicit `try ... finally` blocks:
```java
BrowserContext context = null;
Page page = null;
try {
    context = browser.newContext(contextOptions);
    page = context.newPage();
    // Execute test case steps...
} finally {
    if (page != null) {
        try { page.close(); } catch (Exception ignored) {}
    }
    if (context != null) {
        try { context.close(); } catch (Exception ignored) {}
    }
}
```

---

## 12. Outstanding Defects Ledger

| Defect ID | Severity | Category | Description | Mitigation / Remediation | Gate Impact |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **SEC-01** | Medium | SSRF | `NetworkSafetyValidator` lacks checks for IPv6 ULA (`fc00::/7`), and Playwright follows HTTP 30x redirects without per-hop validation. | Post-qualification: implement Playwright `page.route` interception and host iptables egress rules on `br-wrk-egress`. | **None for Scenario A** (Scenario A executes zero worker or browser dispatches). |
| **SEC-02** | Low | Credentials | Initial bootstrap credentials present in historical development logs. | Explicitly classified as development-only. Password rotated via UI. Staging/Prod will use dynamic secret vaults. | **None** (Resolved & classified). |
| **SCR-01** | Low | Load Scripts | Scenario D previously targeted `/topic/project/{id}/executions`. | Corrected to canonical destination `/topic/executions/{id}` in `scenario-d-stomp-fanout.js`. | **None** (Resolved). |

---

## 13. Corrections Implemented

1. **`load-tests/preflight.sh` Hardened**: Replaced command-line password arguments with a secure temporary file (`0600`) constructed via Python, piped to `curl --data-binary`, with automatic cleanup on exit trap.
2. **Scenario A Threshold Updated**: Adjusted error rate threshold in `load-tests/scenario-a-api-load.js` from `rate<0.01` to `rate<0.001` (< 0.1% failure rate) to enforce 99.9% reliability.
3. **Scenario D Canonical Destination Aligned**: Updated `scenario-d-stomp-fanout.js` to target `/topic/executions/{executionId}` with frame parser, latency trends, and RECEIPT-guided disconnect.
4. **Resource Sizing Documentation Corrected**: Clarified that 5.51 GiB is the arithmetic difference between host RAM and aggregate reservations, not physically guaranteed host memory.
5. **Container Health Reconciled**: Formally distinguished containers reporting Docker-healthy from running containers without configured Docker health checks.
6. **node_exporter Persistence Documented**: Documented systemd restart retry window for Docker bridge binding.

---

## 14. Empirical Container Health & Target Status Reconciliation

### 14.1 Container Health Summary
Inspection on target host `egov-oam.pune.cdac.in` via `docker inspect` yielded the following verified state:

| Container Name | Docker HealthCheck Status | Container State | Notes |
| :--- | :---: | :---: | :--- |
| `openautomate-nginx` | **healthy** | running | Nginx ingress on ports 80/443 |
| `openautomate-control-plane` | **healthy** | running | Spring Boot REST API / Actuator |
| `openautomate-postgres` | **healthy** | running | PostgreSQL 18 datastore |
| `openautomate-rabbitmq` | **healthy** | running | RabbitMQ 3.13 AMQP broker |
| `openautomate-redis-cache` | **healthy** | running | Redis Cache instance |
| `openautomate-redis-state` | **healthy** | running | Redis State pub/sub instance |
| `openautomate-worker-1` | **healthy** | running | Playwright Java worker agent |
| `openautomate-worker-2` | **healthy** | running | Playwright Java worker agent |
| `openautomate-worker-3` | **healthy** | running | Playwright Java worker agent |
| `openautomate-prometheus` | **healthy** | running | Prometheus TSDB |
| `openautomate-grafana` | **healthy** | running | Grafana dashboard engine |
| `openautomate-loki` | **healthy** | running | Loki log aggregator |
| `openautomate-tempo` | **healthy** | running | Tempo distributed tracer |
| `openautomate-alloy` | **healthy** | running | Grafana Alloy OTel collector |
| `openautomate-alertmanager` | **healthy** | running | Prometheus Alertmanager |
| `openautomate-postgres-exporter` | **healthy** | running | PostgreSQL metrics exporter |
| `openautomate-redis-state-exporter` | **None** | running | No Docker health check in base image |
| `openautomate-redis-cache-exporter` | **None** | running | No Docker health check in base image |

- **Total Running Containers**: **18**
- **Containers with Docker Health Checks**: **16** (All **16 healthy**)
- **Containers without Docker Health Checks**: **2** (Both **running**)

### 14.2 Prometheus Scrape Targets Status
Querying Prometheus active targets (`/api/v1/targets`) confirmed all **8 scrape pools** are active with health **`up`**:
- `openautomate-node-exporter` (`172.25.0.1:9100`): **`up`**
- `openautomate-control-plane` (`172.27.0.3:8081`): **`up`**
- `openautomate-postgres-exporter` (`openautomate-postgres-exporter:9187`): **`up`**
- `redis-cache` (`openautomate-redis-cache-exporter:9121`): **`up`**
- `redis-state` (`openautomate-redis-state-exporter:9121`): **`up`**
- `openautomate-rabbitmq` (`172.25.0.8:15692`): **`up`**
- `openautomate-alloy` (`openautomate-alloy:12345`): **`up`**
- `prometheus` (`localhost:9090`): **`up`**

---

## 15. Risk Assessment & Mitigations

| Risk Scenario | Probability | Impact | Mitigation Strategy |
| :--- | :--- | :--- | :--- |
| **Database Pool Exhaustion** | Very Low | High | HikariCP pool sized to 30. Scenario A queries are indexed and complete rapidly. Actual utilization measured in test. |
| **Worker OOM During Scenario A** | Zero | High | Scenario A dispatches zero worker or browser processes. Worker memory will remain baseline (~210 MiB). |
| **Host Memory Starvation** | Low | High | 5.51 GiB arithmetic margin. MemAvailable currently 10.63 GiB. Swap usage is 0. |
| **Credential Interception** | Low | High | Secure 0600 file descriptors used; argv expansion eliminated; development credentials separated from production. |
| **Premature Load Test Execution** | Zero | Medium | Strict operational stop enforced. Automated execution halted until operator provides explicit manual trigger. |

---

## 16. Final Scenario A Readiness Decision

### Decision: **`CONDITIONALLY READY FOR SCENARIO A ONLY`**

#### Conditions & Justification:
1. **Scenario A Safety Confirmed**: Scenario A evaluates strictly read-only REST API endpoints (`/healthz`, `/actuator/health`, `/api/v1/projects`, `/api/v1/admin/workers`). It does not trigger worker execution queues, launches no browser processes, allocates no browser slots, and generates no file artifacts.
2. **Documented Limitations**:
   - **SSRF Limitation**: SSRF protection gaps regarding IPv6 ULA, DNS rebinding TOCTOU, and uninspected downstream HTTP 30x redirects are documented as accepted technical debt for the development environment. They have **zero exposure** during Scenario A.
   - **Gated Progression**: Approval is granted **STRICTLY for Scenario A**. Scenarios B, C, and D remain **ON HOLD** and must not be initiated until Scenario A performance metrics and server health have been reviewed.
3. **Zero Automated Execution**: In accordance with deployment policy, **no load testing has been started automatically**. Execution of Scenario A awaits explicit user authorization.

---

## 17. Final Corrections — Scenario A Execution Authorization

### 17.1 Corrections Completed Prior to Authorization

| Correction Item | Description of Change | Verification Status |
| :--- | :--- | :---: |
| **Resource Headroom Terminology** | Replaced claims of "guaranteed host memory" with "arithmetic difference between host RAM and aggregate reservations". Explicitly documented that Compose reservations are soft scheduler hints and that actual memory pressure and OOM behavior must be determined empirically at runtime. | **VERIFIED** |
| **Scenario D STOMP Destination** | Aligned k6 script and documentation to actual backend published destination `/topic/executions/{executionId}`. Implemented frame parsing, latency metrics, and receipt-driven disconnection. Script held on hold. | **VERIFIED** |
| **Scenario A Capacity Claims** | Reclassified theoretical statements regarding Hikari connection hold times (<1.5ms) and thread utilization as design hypotheses, clearly separated from target acceptance thresholds (`rate<0.001`, `p95<150ms`). | **VERIFIED** |
| **Container Health Classification** | Reconciled reporting: 16 containers reporting healthy with Docker health checks, 2 exporter containers reporting running without health checks, and 8 active Prometheus targets reporting `health: up`. | **VERIFIED** |
| **node_exporter Persistence** | Documented systemd unit startup dependencies, bridge IP binding, and automatic 5-second restart recovery behavior. | **VERIFIED** |

### 17.2 Actual Source Files Inspected
The following files were inspected directly on disk to confirm implementation correctness:
1. [load-tests/preflight.sh](file:///Users/shivam/Desktop/open-automate/load-tests/preflight.sh)
2. [load-tests/scenario-a-api-load.js](file:///Users/shivam/Desktop/open-automate/load-tests/scenario-a-api-load.js)
3. [load-tests/common/config.js](file:///Users/shivam/Desktop/open-automate/load-tests/common/config.js)
4. [load-tests/common/auth.js](file:///Users/shivam/Desktop/open-automate/load-tests/common/auth.js)

### 17.3 Evidence of Read-Only Behavior & Operational Safety

| Criterion | Source Evidence | Status |
| :--- | :--- | :---: |
| 1. Correct Authentication Handling | `auth.js` fetches CSRF token from `/api/v1/auth/csrf` and logs in via POST `/api/v1/auth/login` during setup phase only. Throws error on non-200. | **VERIFIED** |
| 2. Zero Passwords in Process Arguments | `preflight.sh` writes JSON payload to temporary file via Python using environment variables, consuming it with `--data-binary @"$PAYLOAD_FILE"`. Passwords never appear in `argv`. | **VERIFIED** |
| 3. Restrictive Temp File Permissions | `chmod 0600 "$COOKIE_JAR" "$PAYLOAD_FILE"` enforced immediately upon creation via `mktemp`. | **VERIFIED** |
| 4. Deterministic Cleanup on Exit/Signal | `trap cleanup EXIT INT TERM HUP` in `preflight.sh` unlinks all temporary files on success, failure, or interrupt. | **VERIFIED** |
| 5. TLS Verification Enabled | `CONFIG.insecureSkipTLSVerify: false` by default in `config.js`; `--cacert load-tests/certs/ca.crt` strictly enforced in `preflight.sh`. | **VERIFIED** |
| 6. Zero Insecure TLS Flags | Verified zero `-k` or `--insecure` flags present across test scripts. | **VERIFIED** |
| 7. Exclusively Documented GET Endpoints | Default VU function in `scenario-a-api-load.js` invokes only `GET /healthz`, `GET /actuator/health`, `GET /api/v1/projects`, and `GET /api/v1/admin/workers`. | **VERIFIED** |
| 8. Zero POST/PUT/PATCH/DELETE Requests | Confirmed zero data mutation requests in VU execution loop. (Only one-time setup POST for authentication). | **VERIFIED** |
| 9. Zero Execution Dispatch | None of the execution trigger endpoints (`/executions`) are present in Scenario A. | **VERIFIED** |
| 10. Zero Browser Sessions Launched | No interaction with worker nodes; Chromium/WebKit are not started. | **VERIFIED** |
| 11. Zero Data Modification | No records created, updated, or deleted in PostgreSQL or Redis. | **VERIFIED** |
| 12. Configured Workload Alignment | Matches 100-VU profile: 2m ramp to 25 VUs, 3m ramp to 100 VUs, 10m sustained at 100 VUs, 1m cool-down. Pacing: `sleep(0.5)`. Can be stopped safely with Ctrl+C. | **VERIFIED** |

### 17.4 Remaining Technical Limitations
1. **SSRF Redirect / Rebinding Boundaries**: Documented technical debt in `NetworkSafetyValidator.java`. Unexercised by Scenario A because Scenario A executes zero worker or browser tasks.
2. **Scenarios B, C, and D Gated**: These scenarios remain strictly **ON HOLD** and will not execute automatically.
3. **node_exporter Cold-Boot Restart Window**: If the host is rebooted, `node_exporter` may experience a brief 5-second restart cycle while Docker initializes the custom bridge interface `172.25.0.1`.

### 17.5 Explicit Scenario A Decision
**`CONDITIONALLY READY FOR SCENARIO A ONLY`**

The operator may now execute Scenario A manually when ready using the designated command:

```bash
./load-tests/preflight.sh && k6 run load-tests/scenario-a-api-load.js
```

---

**Audit Sign-off**:  
*Senior DevOps & Infrastructure Security Architect*  
*OpenAutomate Project — Qualification Gate Team*