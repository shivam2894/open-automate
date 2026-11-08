# OpenAutomate — Application-Wide Infrastructure Migration Roadmap
## 19-Phase Implementation Blueprint & AlmaLinux 10 Production Cutover Plan (Revision 3.4)

> **Document Version**: 3.4.0 (Authoritative Master Specification)  
> **Status**: PROPOSED TECHNICAL DESIGN (PENDING EXECUTIVE APPROVAL)  
> **Scope**: Multi-Phase Implementation Plan for PostgreSQL 18, RabbitMQ, Redis, Zero-Inbound Workers, Grafana Telemetry Stack, and AlmaLinux 10 Host Cutover  
> **Target Horizon**: Phases 1 through 19 with Strict Health Gates, SELinux Hardening, and Rollback Safeguards  
> **Author**: OpenAutomate Core Architecture Group  
> **Date**: November 2026

---

## 1. Migration Strategy & Core Phasing Principles

Revision 3.4 establishes an authoritative, phased implementation plan that accounts directly for the **current target environment on AlmaLinux 10 (`egov-oam.pune.cdac.in`)**:
- Current host state: Host-installed Nginx (Ports 80/443 with TLS), Apache Tomcat 10 running `ROOT.war` on port 8080, host-installed PostgreSQL 18 on port 5432, `firewalld` active, and SELinux in `Enforcing` mode.
- Target state: Containerized 16-container Docker Compose deployment, host Nginx retained as the SSL edge termination reverse proxy, Tomcat 10 retired, and zero inbound listening ports on browser workers.

```mermaid
flowchart TD
    subgraph FoundationAndObservability["Foundation & Telemetry Core (Phases 1-6)"]
        P1["Phase 1: Local Docker Infrastructure (Postgres 18, RMQ 3.13, Redis 7.2)"]
        P2["Phase 2: Observability Core (Prometheus, Loki, Tempo, Alloy, Alertmanager)"]
        P3["Phase 3: Clean-Start Database Schema (V1 Complete DDL & ERD)"]
        P4["Phase 4: Structured JSON Logging (Control Plane & Push Workers to Alloy)"]
        P5["Phase 5: Spring AMQP, Redis & Prometheus Metrics Instrumentation"]
        P6["Phase 6: Transactional Outbox, Idempotent Inbox & Distributed Tracing (Tempo)"]
    end

    subgraph MessagingAndWorkers["Messaging & Zero-Inbound Worker Grid (Phases 7-10)"]
        P7["Phase 7: Worker Outbound AMQP & Push OTLP Telemetry (Zero Inbound Ports)"]
        P8["Phase 8: Playwright Decoupling & Unified Grid Dispatch (100% Worker Grid)"]
        P9["Phase 9: Reactive Suite Orchestrator & Distributed Execution Unification"]
        P10["Phase 10: Incarnation-Bound Shared-Session Worker Affinity via Direct Queues"]
    end

    subgraph GovernanceAndServices["Governance, Security & Core Services (Phases 11-14)"]
        P11["Phase 11: RabbitMQ Reconciled Watermarks (614MB), Alarms & Controlled DLQ"]
        P12["Phase 12: Redis Multi-Tier Architecture & Session Checkpoint Durability"]
        P13["Phase 13: Data-Driven Iterations & AES-256-GCM Envelope Encryption"]
        P14["Phase 14: Hybrid Clustered Scheduler (Redis Locks + RMQ Delayed)"]
    end

    subgraph OperationsAndDeployment["Admin Operations, Pipelines & Cutover (Phases 15-19)"]
        P15["Phase 15: Admin Operations Center (Restricted Host Agent, No Docker Socket)"]
        P16["Phase 16: Real-Time UI Telemetry (Redis Pub/Sub) & Async Git Tasks"]
        P17["Phase 17: Container Hardening & Jenkins 25-Stage Pipeline (Telemetry Gates)"]
        P18["Phase 18: AlmaLinux 10 Production Host Cutover & Tomcat 10 Retirement"]
        P19["Phase 19: Chaos Testing, Telemetry Validation & Legacy Decommissioning"]
    end

    FoundationAndObservability --> MessagingAndWorkers --> GovernanceAndServices --> OperationsAndDeployment
```

---

## 2. Detailed 19-Phase Implementation Specifications

### Phase 1: Local Docker Infrastructure Foundation
- **Objective**: Establish reliable development containers for PostgreSQL 18, RabbitMQ 3.13, and Redis 7.2.
- **Affected Containers**: `postgres`, `rabbitmq`, `redis`.
- **Exit Criteria**: All 3 containers report healthy; RabbitMQ native Prometheus plugin endpoint responds at `:15692/metrics`; Redis responds to `PING`.

### Phase 2: Observability Architecture Foundation
- **Objective**: Deploy the Grafana Telemetry Stack locally to provide an immediate observability backbone.
- **Affected Containers**: `grafana` (3000), `prometheus` (9090), `loki` (3100), `tempo` (4317), `alloy` (12345), `alertmanager` (9093).
- **Configuration**: Standard dashboard volume provisioning at `/etc/grafana/provisioning/dashboards/`.
- **Exit Criteria**: Grafana UI loads; Prometheus scrapes targets; Loki push endpoint ready.

### Phase 3: Clean-Start Database Schema (V1 Baseline)
- **Objective**: Execute the production-complete Flyway migration (`V1__init_openautomate_platform.sql`) on PostgreSQL 18.
- **Database Changes**: Creates all 28 authoritative tables with complete constraints, indexes, foreign keys, and 5-state step status checks.
- **Exit Criteria**: `mvn test` passes on schema validation; zero dual-write tables exist.

### Phase 4: Structured JSON Logging & Centralized Collection
- **Objective**: Standardize all logging to structured Log4j 2 JSON format across Control Plane and Worker Daemons.
- **Modules Affected**: `backend`, `worker`.
- **Configuration**: Low-cardinality stream labels (`service_name`, `environment`, `severity`, `browser_engine`, `container_name`); high-cardinality IDs parsed via LogQL.
- **Exit Criteria**: Worker startup logs, browser errors, and Control Plane logs appear in Loki; sensitive parameters are masked to `***REDACTED***`.

### Phase 5: Spring AMQP, Redis & Prometheus Metrics Instrumentation
- **Objective**: Configure Spring Boot 3.3.5 with Spring AMQP, Redis Lettuce client, and Prometheus Micrometer registry.
- **Exit Criteria**: Control Plane metrics exposed at `/actuator/prometheus`; Redis and RabbitMQ exporters scraping successfully.

### Phase 6: Transactional Outbox, Idempotent Inbox & Distributed Tracing
- **Objective**: Build the `TransactionalOutboxPublisher` with RabbitMQ publisher confirms and integrate OpenTelemetry distributed tracing via Tempo.
- **Features**: W3C `traceparent` context injected into AMQP message headers; atomic inbox deduplication.
- **Exit Criteria**: Traces flow uninterrupted across Control Plane -> RabbitMQ -> Tempo.

### Phase 7: Worker Outbound AMQP Client & Push OTLP Telemetry (Zero Inbound Ports)
- **Objective**: Implement the standalone worker daemon with **zero inbound HTTP ports** (`spring.main.web-application-type=none`).
- **Telemetry**: Worker pushes OTLP metrics and traces outbound to Grafana Alloy via gRPC port `4317`.
- **Exit Criteria**: Worker consumes tasks from RabbitMQ, executes Playwright steps, and pushes metrics without exposing any listening network ports.

### Phase 8: Playwright Decoupling & Unified Grid Dispatch
- **Objective**: Completely decouple the Playwright browser engine from the Control Plane. 100% of browser execution runs on remote workers.
- **Enforcement**: Invariant INV-1 enforced at compile time; Playwright dependencies removed from `backend/pom.xml`.
- **Exit Criteria**: Single test case execution triggers via REST API, dispatches through RabbitMQ, executes on a worker container, and reports results to PostgreSQL.

### Phase 9: Reactive Suite Orchestrator & Distributed Execution Unification
- **Objective**: Refactor `SuiteExecutionService` to dispatch child executions asynchronously via RabbitMQ instead of blocking local JVM threads.
- **Features**: Parallel workers allocated dynamically; suite completion gated on AMQP finalization barrier.
- **Exit Criteria**: Multi-worker suite execution distributes iterations across remote workers simultaneously; grid worker slots show accurate utilization.

### Phase 10: Incarnation-Bound Shared-Session Worker Affinity
- **Objective**: Implement shared-session execution pinning test iterations to a specific worker container bound to `(worker_id, worker_incarnation_id)`.
- **Exit Criteria**: Shared-session suite preserves browser cookies across test cases; worker crash triggers immediate incarnation mismatch rejection.

### Phase 11: RabbitMQ Reconciled Watermarks (614MB), Alarms & Controlled DLQ
- **Objective**: Configure Erlang memory watermarks (0.60 / 614MB), disk free thresholds (5GB), and implement the dedicated Controlled DLQ Consumer.
- **Features**: Sequential DLQ consumption, AES-256-GCM payload encryption, UUID storage paths, outbox-driven replay.
- **Exit Criteria**: Simulated poison message routes to `openautomate.dlq`, triggers Alertmanager notification, archives to disk, and replays safely via outbox.

### Phase 12: Redis Multi-Tier Architecture & Session Checkpoint Durability
- **Objective**: Implement 5-tier Redis data separation: volatile query caches (`volatile-lru`), protected Web Spy / Recorder session buffers with PostgreSQL write-through checkpoints, and authoritative PostgreSQL quota locking.
- **Exit Criteria**: Memory pressure test evicts volatile query caches while active Web Spy sessions remain intact.

### Phase 13: Data-Driven Iterations & AES-256-GCM Envelope Encryption
- **Objective**: Implement asynchronous dataset iteration expansion and encrypt sensitive dataset columns before publishing to AMQP.
- **Exit Criteria**: 100-row CSV dataset dispatches in parallel across worker grid with passwords masked and encrypted.

### Phase 14: Hybrid Clustered Scheduler (Redis Locks + RMQ Delayed Messages)
- **Objective**: Refactor suite scheduling to use Redis distributed locks for leader election and RabbitMQ delayed messages for time-triggered execution.
- **Exit Criteria**: Scheduled suites trigger with zero misfires and automatic failover upon leader node termination.

### Phase 15: Admin Operations Center (Restricted Host Agent, No Docker Socket)
- **Objective**: Deploy the Admin Operations Center and the standalone `openautomate-host-ops-agent`.
- **Security**: Control Plane has zero Docker socket access. Worker restarts execute via host ops agent with container regex allowlist.
- **Exit Criteria**: Admin searches logs via Loki/LogQL; triggers worker restart safely from the web console.

### Phase 16: Real-Time UI Telemetry (Redis Pub/Sub) & Asynchronous Git Tasks
- **Objective**: Replace HTTP polling loops in execution modals with Redis Pub/Sub WebSocket fanout; offload Git clone/push tasks to background queues.
- **Exit Criteria**: Execution progress modal animates smoothly in real time without polling; long-running Git clones return `202 Accepted` immediately.

### Phase 17: Container Hardening & Jenkins 25-Stage Pipeline (Telemetry Gates)
- **Objective**: Package all 15 services into production Docker images and execute the 25-stage Jenkins declarative pipeline.
- **Verification**: Stage 20 verifies every Prometheus target individually and queries Loki within a 5-minute window; Stage 22 audits smoke test trace in Tempo.
- **Exit Criteria**: Pipeline builds, tests, deploys, and verifies telemetry ingestion cleanly.

### Phase 18: AlmaLinux 10 Production Host Cutover & Tomcat 10 Retirement
- **Objective**: Execute the production cutover on `egov-oam.pune.cdac.in`.
- **Cutover Protocol**: Detailed in Section 3 below.
- **Exit Criteria**: Host Nginx proxies to containerized Control Plane; Tomcat 10 service stopped and disabled; all 15 containers healthy.

### Phase 19: Chaos Testing, Telemetry Validation & Legacy Decommissioning
- **Objective**: Execute end-to-end resilience tests (broker restarts, worker crashes, network partitions), validate Prometheus alert firing, and decommission legacy code.
- **Exit Criteria**: 100% test pass rate across unit, integration, and chaos suites; zero legacy code remains in the repository.

---

## 3. AlmaLinux 10 Production Cutover Protocol (Phase 18 Details)

```mermaid
sequenceDiagram
    autonumber
    actor DevOps as DevOps Engineer
    participant Host as AlmaLinux 10 Host (egov-oam)
    participant Nginx as Host Nginx Proxy (:80 / :443)
    participant Tomcat as Apache Tomcat 10 (:8080)
    participant Docker as Docker Compose (15 Containers)
    participant PG as PostgreSQL 18 (Container / Host)

    DevOps->>Host: 1. Acquire Maintenance Lock
    DevOps->>Nginx: 2. Deploy Maintenance Page (HTTP 503)
    DevOps->>Tomcat: 3. systemctl stop tomcat10 && systemctl disable tomcat10
    Note over Tomcat: Port 8080 released on host

    DevOps->>Host: 4. Configure SELinux contexts (container_manage_cgroup 1, :z on mounts)
    DevOps->>Host: 5. Verify /data/open-automate volume permissions (uid 10001)
    
    DevOps->>Docker: 6. docker compose -f docker-compose.prod.yml up -d
    Docker->>Docker: Start Postgres, RabbitMQ, Redis, Telemetry, Control Plane, Workers
    
    DevOps->>Docker: 7. Await Actuator Health (:8080/actuator/health -> UP)
    DevOps->>Docker: 8. Execute Telemetry Health Ingestion Audit
    
    DevOps->>Nginx: 9. Update /etc/nginx/conf.d/openautomate.conf to proxy to 127.0.0.1:8080
    DevOps->>Nginx: 10. systemctl reload nginx
    DevOps->>DevOps: 11. Run Automated Production Smoke Test via HTTPS
    DevOps->>Host: 12. Release Maintenance Lock (Cutover Complete)
```

### 3.1 SELinux & Firewall Hardening
1. **SELinux Permissions**:
   ```bash
   sudo setsebool -P container_manage_cgroup 1
   sudo semanage fcontext -a -t container_file_t "/data/open-automate(/.*)?"
   sudo restorecon -Rv /data/open-automate
   ```
2. **Firewall Rules (`firewalld`)**:
   ```bash
   sudo firewall-cmd --permanent --add-service=http
   sudo firewall-cmd --permanent --add-service=https
   sudo firewall-cmd --reload
   ```
   All database, message broker, Redis, and worker ports remain strictly internal to Docker's bridge network (`172.28.0.0/16`) and are inaccessible from the external network.

### 3.2 Rollback Safeguards
- If container deployment fails during Phase 18:
  1. Stop Docker Compose: `docker compose down`.
  2. Restore Tomcat 10: `systemctl start tomcat10`.
  3. Reload Nginx to proxy back to Tomcat: `systemctl reload nginx`.
  4. Services restore to previous operational state in under 60 seconds.


---

## 5. AlmaLinux 10 Production Cutover, Database Preservation & Rollback Plan (Revision 3.4)

### 5.1 Pre-Cutover Host Preservation (Zero Data Loss Invariant)
The host `egov-oam.pune.cdac.in` currently operates host PostgreSQL 18 on port 5432 and Tomcat 10 on port 8080.
Under clean-start governance (Rule 11), old development-era databases are not migrated into the new schema, BUT **they must be preserved completely on disk until final production acceptance**:

```bash
# Step 1: Stop Tomcat 10 service
sudo systemctl stop tomcat10
sudo systemctl disable tomcat10

# Step 2: Take complete physical and logical snapshot of host PostgreSQL 18
sudo -u postgres pg_dumpall --clean --if-exists | gzip > /data/backups/pre_cutover_postgres_$(date +%Y%m%d_%H%M%S).sql.gz

# Step 3: Rebind host PostgreSQL or stop it to release port 5432 for Docker
sudo systemctl stop postgresql-18
sudo systemctl disable postgresql-18
sudo cp -r /var/lib/pgsql/18/data /data/backups/pgsql_18_data_frozen/

# Step 4: Archive existing application workspaces and artifacts
sudo tar -czvf /data/backups/openautomate_workspace_frozen.tar.gz /home/openautomate/openautomate-workspace/
sudo tar -czvf /data/backups/openautomate_artifacts_frozen.tar.gz /var/lib/openautomate/artifacts/
```

### 5.2 Network & Security Configuration (Nginx, SELinux, firewalld)
1. **Host Nginx Edge Proxy**:
   Nginx configuration `/etc/nginx/conf.d/openautomate.conf` is updated to proxy to the containerized Control Plane:
   ```nginx
   upstream control_plane {
       server 127.0.0.1:8080; # Proxies to openautomate-control-plane published port 127.0.0.1:8080:8080
       keepalive 32;
   }
   
   server {
       listen 443 ssl http2;
       server_name egov-oam.pune.cdac.in;
       
       # Existing SSL certificates preserved in-place
       ssl_certificate /etc/pki/tls/certs/openautomate.crt;
       ssl_certificate_key /etc/pki/tls/private/openautomate.key;
       
       location / {
           proxy_pass http://control_plane;
           proxy_set_header Host $host;
           proxy_set_header X-Real-IP $remote_addr;
           proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
           proxy_set_header X-Forwarded-Proto https;
           
           # WebSocket STOMP upgrade support
           proxy_http_version 1.1;
           proxy_set_header Upgrade $http_upgrade;
           proxy_set_header Connection "upgrade";
       }
   }
   ```
2. **SELinux Hardening**:
   Ensure Docker volumes and Unix sockets have proper SELinux contexts:
   ```bash
   sudo semanage fcontext -a -t container_file_t "/data/open-automate/volumes(/.*)?"
   sudo restorecon -Rv /data/open-automate/volumes
   sudo setsebool -P httpd_can_network_connect 1
   ```
3. **firewalld Rules**:
   Ensure internal Docker ports are blocked from external interfaces; only ports 80 and 443 remain publicly accessible:
   ```bash
   sudo firewall-cmd --zone=public --add-service=http --permanent
   sudo firewall-cmd --zone=public --add-service=https --permanent
   sudo firewall-cmd --reload
   ```

### 5.3 Deterministic Rollback Procedure
If the post-deployment health gates fail or acceptance testing rejects the deployment:
1. `docker compose -f /data/open-automate/docker-compose.yml down`
2. Restore host PostgreSQL: `sudo systemctl start postgresql-18`
3. Restore Tomcat 10: `sudo systemctl start tomcat10`
4. Revert Nginx upstream to original Tomcat port.
5. Re-enable Tomcat service: `sudo systemctl enable tomcat10`.
6. Host returns to pre-cutover state with zero data destruction.
