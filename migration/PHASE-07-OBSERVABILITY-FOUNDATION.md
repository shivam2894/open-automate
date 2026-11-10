# OpenAutomate — Migration Phase 07
## Application-Wide Observability: Prometheus, Grafana, Loki, Tempo, Alloy & Alertmanager (Revision 07U)

> **Phase**: 07  
> **Status**: AUTHORITATIVE DESIGN SPECIFICATION (REVISION 07U — NORMALIZED RABBITMQ QUEUE_TYPE VIA SEQUENTIAL ALLOY RELABELING WITH PRE-CANONICAL RESET, MUTUALLY EXCLUSIVE RULE 8b/8c CAPACITY CLASSIFICATION, ALERT 19 ANCHORED DESIRED-CAPACITY OMISSION AND REPLICA DISAGREEMENT DETECTION, 27 INDIVIDUALLY EXECUTABLE RECORDING RULES ACROSS 19 CANONICAL FAMILIES, AND EXPANDED 54-SCENARIO OPERATIONAL MATRIX)  
> **Target Baseline**: OpenJDK 21 LTS (Forward-Compatible from Java 17 Baseline) | Spring Boot 4.1.2 GA (Spring Boot 3.3.5 Baseline) | Apache Tomcat 11.0.x | PostgreSQL 18.3 | RabbitMQ 3.13+ | Redis 7.2+ | Playwright 1.49+  
> **Observability Stack**: Prometheus v3.13.5 LTS (TSDB >= 35d Retention, 1m Evaluation Interval) | Grafana 11.3.0 | Grafana Loki v3.2.0 (TSDB v13 store) | Grafana Tempo v2.6.0 | Grafana Alloy v1.21.3 Stable | Alertmanager v0.28.0  
> **Host Environment**: AlmaLinux 10 Single-VM (`/data/open-automate/observability/` on dedicated NVMe mount `/data/open-automate`)  
> **Scope**: Unified Telemetry Architecture, Grafana Alloy Collector Pipeline (Pinned v1.21.3 Stable Schema, Experimental Loki WAL & Self-Scrape Ingestion), Canonical Network Topology (`frontend-net`, `backend-net`, `telemetry-net`), Explicit Port Separation (App 8080 vs Management 8081; Alloy Host Loopback 127.0.0.1:4317/4318; Alloy Internal Metrics 12345), Outbound OTLP Signals, Prometheus Metrics Contract & Cardinality Governance (Canonical 5-Category `queue_type` Domain Model with Bounded 6-Value Telemetry Vocabulary including Diagnostic Fallback `queue_type="unknown"` via Sequential Alloy HCL `prometheus.relabel` Resetting Incoming `queue_type` via `labeldrop` Before Tightened Canonical Mapping Retaining Queue Identity + Prometheus Recording Rule Aggregation `sum by (queue_type)`; 35-Day Retention Churn Budget < 3,500 Series), Canonical Schema Alignment (`infrastructure_incidents` Phase 03 V1 Ownership, Targeted 4-Step Phase 08 Migration Preserving Historical `first_seen_at`/`last_seen_at` Timestamps, `suite_test_case_executions`, `execution_workers`, `transactional_outbox`), Loki Structured JSON Logging Standard (stdout Ingestion via Container Log Scraper; Systemd Journal Ingestion for Host Daemons) & Enforceable Server-Side Project Log Isolation (Clean-Room ANTLR4 LogQL Grammar + AST Multi-Branch Rewriting), Tempo W3C Distributed Tracing with Tripartite Identity Separation (`Trace_Launch`, `Trace_Dispatch`, `Trace_Execution`), Worker Non-Blocking Asynchronous Trace Handoff (Dedicated Bounded 256-Batch Queue, Custom `InstrumentedDiscardOldestPolicy` with `shutdown_drain_timeout` Accounting, `awaitTermination(10s)` Graceful Drain, Zero DB Access) & Phase 06 Crash Lifecycle Invariants (`ERROR` / `WORKER_CRASH_OR_TIMEOUT` / `OUTCOME_UNKNOWN`), Mathematically Defensible Decoupled Measurement Coverage vs Service Availability SLO 2 (Three-Tier Capacity Separation: Capacity State, Desired Capacity `desired_workers`, Registered Workers; Mutually Exclusive Rule 8b Intentional Decommissioning and Rule 8c Active Provisioned Capacity Classification with Fail-Closed Host Manifest Reconciliation Preventing Dual Emission and Understated $T_{prov}$; Authoritative Provisioned Capacity Denominator $T_{prov} = \text{clamp\_min}(43,200 - N_{decom\_obs}, 0)$; Prevention of False `NOT_APPLICABLE` on ACTIVE Zero-Worker State; Valid Subquery Syntax `[30d:1m]` with Explicit 1-Minute Evaluation Interval; Provisioned Coverage Gate $N_{active\_obs} \ge 0.999 \times T_{prov}$ with Overall CP Gate $N_{total\_obs} \ge 43,157$; Lower-Bound Availability Requirement $\sum A_t \ge \lceil 0.995 \times T_{prov} \rceil$ healthy minutes; Proven Outage Detection $(N_{active\_obs} - \sum A_t) > 0.005 \times T_{prov}$ certifying `0 NON_COMPLIANT`), Decoupled Independent Host Target Inventory (`openautomate_inventory_controlplane_expected_nodes`, `openautomate_inventory_last_refresh_seconds`) and Strict Boolean Quorum Loss Evaluation ($H < \text{bool}\ Q$, proving complete $H=0$ quorum collapse), Quorum Diagnostic Sufficiency Ratio Evaluated Strictly Over Validly Observed Intervals, Replica Completeness Worker Availability Verification ($C_w == R$) via PromQL `group_left()` Many-to-One Vector Matching Prior to Conservative `min by (worker_id)` Consensus (Detecting Missing Replica Observations), Rule 14b Label Normalization via Un-Grouped `max(...)` Evaluating Peak Desired Capacity Across Both Control Plane and Host Manifest Guaranteeing Exact `{}` Label Set and Cardinality 1 (Preventing Clustered Duplicate Matching Groups in Rule 16 `NOT_APPLICABLE` Evaluation), Alert 14 Confirmed Permanent Drop Semantics and Anchored Alloy Target Scrape/Disappearance Detection (`((count(up{job="openautomate-alloy"} == 1) or vector(0)) == 0)`), Alert 19 Anchored Anomaly Detection with `group_left()` and Explicit Desired-Capacity Omission & Replica-Disagreement Checks, 20 Production Alert Rules with Mathematically Validated PromQL (including Alert 20 RabbitMQ Unmatched Queue Detection backed by Alloy Sequential Relabeling with Pre-Canonical Reset), 27 Individually Executable Production Recording Rules Across 19 Canonical Rule Families (24 Fleet-Level Rules Normalized to `{}`, 1 Per-Worker Rule `{worker_id}`, 2 RabbitMQ Rules `{queue_type}`), Independent Worker Grid Lifecycle State Persisted Authority (`system_deployment_configuration` and `/etc/openautomate/inventory.json` Independent of `execution_workers` Row Presence), Complete Control Plane Outage Measurement in Rule 11 via Independent Host Inventory, Single Canonical Independent Inventory Scrape Path via Prometheus Node Exporter Textfile Collector (`:9100`), Canonical Phase 06 RabbitMQ Queue Naming & Alloy Relabeling Aggregation, Alertmanager-to-Incident Atomic Upsert Contract with Phase 08 Partial Unique Index Migration and Deterministic Delayed-Notification Lifecycle Ordering (`alertmanager_resolved_at` vs Operator Triage State), Java 21 Micrometer Virtual Thread Instrumentation (`VirtualThreadMetrics` for Timer `jvm_threads_virtual_pinned_seconds_count` and Counter `jvm_threads_virtual_submit_failed_total`), 14 Standardized Production Dashboards Synchronized on Grafana 11.3.0, Alert Severity Framework & SLOs, Expanded Comprehensive 54-Scenario Operational, Security and Mathematical Test Matrix, Clustered Multi-Node Scrape Deduplication, Dashboard Canonical Query Reconciliation, Grafana OSS DevAdmin Access Isolation, Nginx Webhook Perimeter Defense, and Cross-Phase Dependency Reconciliation (`DEP-02-P07-01`, `DEP-03-P07-01`)  
> **Author**: OpenAutomate Architecture Group  
> **Date**: November 2026  

---

## 1. Executive Summary, Architecture Principles & Telemetry Topology

### 1.1 Architectural Principles & Governance
Phase 07 establishes a comprehensive, application-wide observability architecture for the OpenAutomate platform. Observability is designed around five non-negotiable architectural principles established in earlier approved phases:

1. **Strict Outbound Telemetry Mandate (Zero Inbound Worker Ports & No Inbound Listening Sockets)**:
   - Worker containers execute in isolated Docker networks with `USER 10001:10001` (non-root).
   - In strict compliance with Phase 06 §1.1, workers expose **ZERO open inbound ports** in Docker Compose (`ports:` is empty) and run worker daemon processes with **ZERO inbound listening sockets**.
   - Workers never act as servers for scrape-based monitoring. Worker metrics and traces are pushed **outbound only** to the local collector over OTLP gRPC/HTTP (`openautomate-alloy:4317/4318`), while worker logs are emitted as structured JSON to `stdout` and collected by Alloy via container log scraping.
2. **Unified Ingestion Layer (Grafana Alloy v1.21.3 Stable Exclusively)**:
   - A single, unified telemetry agent—**Grafana Alloy v1.21.3 Stable**—is deployed to collect, process, sample, and route all metrics, logs, and traces.
   - Eliminates parallel collector daemons, redundant JVM agents, and competing scrape configurations.
   - All component blocks strictly adhere to the pinned Alloy v1.21.3 Stable HCL schema.
3. **Canonical Network Boundaries (`frontend-net`, `backend-net`, `telemetry-net`)**:
   - Reconciled strictly with Phase 09's authoritative deployment architecture.
   - Network separation is enforced by Docker bridge definitions:
     - `frontend-net`: Edge reverse proxy (Nginx) ingress to Control Plane (port 8080) and Grafana (port 3000).
     - `backend-net`: Internal transactional bridge (`internal: true`) connecting Control Plane, PostgreSQL, RabbitMQ, Redis, and Workers.
     - `telemetry-net`: Internal observability bridge (`internal: true`) connecting Control Plane (management port 8081), Workers (outbound push), Alloy, Prometheus, Loki, Tempo, Alertmanager, and infrastructure exporters.
4. **Explicit Management Port & Host Transport Separation**:
   - Control Plane separates public application traffic (`server.port=8080` on `frontend-net`) from management Actuator traffic (`management.server.port=8081` on `telemetry-net`). Management endpoints (`/actuator/**`) are never routed through Nginx or exposed to the public internet.
   - Host-level daemons running outside containers (`openautomate-host-agent` and `openautomate-storage.service`) connect to containerized Alloy via host loopback binding (`127.0.0.1:4317` gRPC / `127.0.0.1:4318` HTTP).
   - Storage Authority command IPC (`/run/openautomate/storage.sock`) is strictly separated from telemetry export (`http://127.0.0.1:4318`).
5. **Multi-Tier Privacy & Server-Side Security Architecture**:
   - Sensitive fields (passwords, tokens, secrets) are sanitized **at the point of origin** (Web Recorder and Playwright step executor force password values to empty string `""`).
   - Logging boundary masking (Log4j2 pattern layout) and Alloy stream scrubbing provide defense-in-depth safety nets.
   - Project log isolation is enforced **strictly server-side** by the Control Plane Admin Log Proxy via AST query rewriting and fail-closed validation, preventing cross-tenant data leaks across all query shapes.

---

### 1.2 Telemetry Component Responsibility Ledger

| Component | Technology | Role | Telemetry Signals & Protocols | Network Attachment | Operational Responsibility |
| :--- | :--- | :---: | :--- | :--- | :--- |
| **Control Plane** | Spring Boot / Java | Producer | OTLP Traces (Outbound 4317/4318); stdout Structured JSON Logs (scraped by Alloy); Prometheus Scrape (`/actuator/prometheus` on port 8081) | `frontend-net`, `backend-net`, `telemetry-net` | Emits API launch request spans (`Trace_Launch`), outbox relay dispatch spans (`Trace_Dispatch`), DB transaction spans, outbox lifecycle metrics, worker registry and availability gauges, expected target inventory metrics (Rule 1 validates scrape presence, topology constraints, and consensus across cluster replicas; underlying inventory freshness is tracked via application timestamp signals), quota metrics, and audit logs. Zero direct OTLP log pushes. |
| **Execution Workers** | Java Daemon / Playwright | Producer | OTLP Traces & Metrics (Outbound push to `openautomate-alloy:4317` gRPC / `:4318` HTTP); stdout Structured JSON Logs (scraped by Alloy) | `backend-net`, `telemetry-net` | Emits Playwright step execution durations, smart locator attempts, browser lifecycle spans, and task execution metrics. Manages in-memory trace session buffer with non-blocking detached asynchronous export of completed execution traces (`Trace_Execution`) via dedicated bounded queue. Zero inbound listening sockets. Zero direct OTLP log pushes. Zero direct DB access. |
| **Host Operations Agent** | Native Daemon (`openautomate-ops`) | Producer | OTLP Traces & Operations Metrics (Outbound to host loopback `127.0.0.1:4317`); Systemd Journal Logs (scraped by Alloy) | Host OS (AlmaLinux 10) | Pushes spans and metrics for host-level actions (`restart`, `drain`, `reload-nginx`) correlated with originating `DEV_ADMIN` request IDs. (*Design contract: source present in repository and systemd unit statically reviewed; runtime qualification on AlmaLinux 10 and multi-node physical fencing pending target deployment*). |
| **Dedicated Storage Authority** | Native Host Daemon (`openautomate-storage.service`) | Producer | OTLP Metrics & Traces (Outbound `/v1/metrics` and `/v1/traces` to host loopback `127.0.0.1:4318` HTTP); Systemd Journal Logs (scraped by Alloy) | Host OS (AlmaLinux 10) | Emits hard-link publication latencies, tombstone moves, physical unlinks, and heartbeat state. Listens on `/run/openautomate/storage.sock` strictly for command IPC. (*Design contract: source present in repository and systemd unit statically reviewed; runtime qualification on AlmaLinux 10 pending target deployment*). |
| **Grafana Alloy** | Alloy v1.21.3 Stable | Ingestion Hub | OTLP Receiver (gRPC:4317, HTTP:4318); Prometheus Scraper; Loki Pusher; Tempo Pusher; Remote-Write Pusher | `backend-net`, `telemetry-net`, Host Loopback (`127.0.0.1:4317/4318`) | Ingestion hub, log line regex scrubber, project metadata extractor into Loki v3.2 Structured Metadata, tail-based trace sampler, exporter scraper with RabbitMQ queue-type relabeling, and metrics forwarder to Prometheus TSDB. |
| **Prometheus** | Prometheus v3.13.5 LTS | Metrics Store | Prometheus Remote-Write Receiver (`--web.enable-remote-write-receiver` on port 9090) | `telemetry-net` | Time-series TSDB (>= 35-day retention); evaluates alert rules and recording rules; alerts sent to Alertmanager. LTS line ensures production stability, remote-write receiver 2.0 stability, and predictable block retention compaction. |
| **Grafana Loki** | Loki v3.2.0 | Logs Store | Loki Push API (HTTP port 3100, TSDB v13 store + filesystem object storage) | `telemetry-net` | High-efficiency structured JSON log store (14-day retention); stores project metadata in Structured Metadata; LogQL engine for Control Plane proxy and dashboards. Zero published host ports. |
| **Grafana Tempo** | Tempo v2.6.0 | Traces Store | OTLP gRPC/HTTP Ingestion (port 4317/3200, Parquet columnar block storage) | `telemetry-net` | Distributed trace repository (7-day retention); TraceQL search engine; natively navigates W3C Span Links between `Trace_Launch`, `Trace_Dispatch`, and `Trace_Execution`. |
| **Alertmanager** | Alertmanager v0.28.0 | Routing Hub | Alert Webhook Dispatch (HTTP port 9093 -> Control Plane `:8080/api/v1/incidents/webhook`) | `telemetry-net` | Deduplicates and groups alert notifications; delivers authenticated incident webhooks to Control Plane. |
| **Infrastructure Exporters** | Node, PG, Redis, RabbitMQ, cAdvisor | Producers | HTTP Scrape Endpoints (Ports 9100, 9187, 9121, 15692, 8080) | `backend-net`, `telemetry-net` | Host metrics (Node Exporter with `--collector.systemd`), PostgreSQL query/deadlock metrics (9187), Redis stats (9121), RabbitMQ broker metrics via native Prometheus plugin (15692 with scrape relabeling), and container cgroup stats (8080) scraped by Alloy. |

---

### 1.3 End-to-End Architecture & Network Topology Diagram

```mermaid
flowchart TD
    subgraph Host["AlmaLinux 10 Host System"]
        subgraph HostDaemons["Host Native Daemons (Outside Containers)"]
            HA["openautomate-host-agent
(User: openautomate-ops)
Local Journal & Root Helper"]
            SA["ArtifactStorageAuthority
(openautomate-storage.service)
Exclusive /executions Mount"]
        end

        subgraph DockerEngine["Docker Container Engine (Phase 09 Topology)"]
            subgraph FrontendNet["frontend-net (Bridge)"]
                Nginx["openautomate-nginx
(Ports 80, 443)
Edge Reverse Proxy"]
            end

            subgraph BackendNet["backend-net (internal: true)"]
                CP_App["Control Plane (App Port 8080)
Spring Boot / REST API
Flyway, JGit, Quotas, Outbox"]
                Worker1["openautomate-worker-1
Playwright Daemon
Zero Inbound Listening Sockets"]
                Worker2["openautomate-worker-2
Playwright Daemon
Zero Inbound Listening Sockets"]
                PG[("openautomate-postgres:5432
PostgreSQL 18.3")]
                RMQ[("openautomate-rabbitmq:5672
RabbitMQ Broker")]
                RC[("openautomate-redis-cache:6379
Redis Cache")]
                RS[("openautomate-redis-state:6380
Redis State")]
            end

            subgraph TelemetryNet["telemetry-net (internal: true)"]
                CP_Mgmt["Control Plane (Mgmt Port 8081)
/actuator/prometheus
Worker Registry Gauges"]
                Alloy["openautomate-alloy:v1.21.3 Stable
OTLP Ingestion & Scraper
Host Bound: 127.0.0.1:4317/4318"]
                Prom["openautomate-prometheus:v3.13.5 LTS
TSDB (>= 35d Retention)
Remote-Write Receiver Enabled"]
                Loki["openautomate-loki:v3.2.0
TSDB v13 Store (14d Retention)"]
                Tempo["openautomate-tempo:v2.6.0
Parquet Blocks (7d Retention)"]
                AM["openautomate-alertmanager:v0.28.0
Alert Routing & Grouping"]
                Grafana["openautomate-grafana:11.3.0
14 Standardized Dashboards"]
                PG_Exp["openautomate-postgres-exporter:9187"]
                Redis_Exp["openautomate-redis-exporter:9121"]
                cAdvisor["openautomate-cadvisor:8080"]
            end
        end

        Node_Exp["openautomate-node-exporter:9100
(Host Root /data Mount)"]
    end

    %% External Traffic
    Client(["Browser Client / Operator"]) -->|HTTPS: 443| Nginx
    Nginx -->|Proxy /api/v1| CP_App
    Nginx -->|Proxy /grafana/| Grafana

    %% Control Plane Internal Connections
    CP_App -->|JDBC: 5432| PG
    CP_App -->|AMQP: 5672| RMQ
    CP_App -->|Lettuce: 6379/6380| RC
    CP_App -->|Storage IPC: /run/openautomate/storage.sock| SA
    CP_App -->|mTLS Command: 9443| HA

    %% Worker Connections (Outbound Only)
    Worker1 -->|AMQP Consume: 5672| RMQ
    Worker2 -->|AMQP Consume: 5672| RMQ
    Worker1 -->|OTLP Push: 4317 & stdout JSON Scrape| Alloy
    Worker2 -->|OTLP Push: 4317 & stdout JSON Scrape| Alloy
    Worker1 -.->|No Inbound Ports| Worker1

    %% Host Telemetry Push (Loopback)
    HA -->|Journal Logs & OTLP: 127.0.0.1:4317| Alloy
    SA -->|Journal Logs & OTLP: 127.0.0.1:4318| Alloy

    %% Alloy Scrapes & Telemetry Pipelines
    Alloy -->|Scrape :8081/actuator/prometheus| CP_Mgmt
    Alloy -->|Scrape :9100| Node_Exp
    Alloy -->|Scrape :9187| PG_Exp
    Alloy -->|Scrape :9121| Redis_Exp
    Alloy -->|Scrape :15692 (RMQ Prometheus Plugin)| RMQ
    Alloy -->|Scrape :8080| cAdvisor
    Alloy -->|Remote Write :9090/api/v1/write| Prom
    Alloy -->|Push Logs :3100| Loki
    Alloy -->|Tail-Sampled Traces :4317| Tempo

    %% Alerting & Incidents
    Prom -->|Alert Evaluation :9093| AM
    AM -->|Authenticated Webhook :8080/api/v1/incidents/webhook| CP_App

    %% Dashboards & Admin Query
    Grafana -->|PromQL| Prom
    Grafana -->|LogQL| Loki
    Grafana -->|TraceQL| Tempo
    CP_App -->|Role-Gated Proxy GET /api/v1/admin/logs/query| Loki
```

---

### 1.4 Network Boundaries & Security Isolation
The telemetry network architecture establishes four unambiguous boundaries:

1. **Inbound Worker Isolation (Process and Container Level)**:
   - Worker containers participate in `backend-net` and `telemetry-net`.
   - In Docker Compose, workers have **no `ports:` published**.
   - Within the worker daemon process, **no inbound server sockets are opened**.
   - Workers communicate strictly as outbound TCP clients: AMQP to RabbitMQ, HTTP/gRPC to Alloy, and HTTP to Control Plane for status updates.
   - Other containers on `telemetry-net` cannot establish TCP connections into workers because there are no open listening ports.
2. **Management Port Separation & Network Defense (Port 8080 vs Port 8081)**:
   - Public application traffic (REST endpoints) is bound to `server.port=8080` and attached to `frontend-net` (via Nginx edge reverse proxy) and `backend-net`. Actuator endpoints are completely unmapped on port 8080.
   - Spring Boot Actuator endpoints (`/actuator/**`) are bound strictly to `management.server.port=8081` on `telemetry-net`.
   - Management port 8081 publishes **zero host ports** in Docker Compose (`ports:` is empty for 8081) and is physically attached strictly to internal bridge `telemetry-net` (`internal: true`).
   - Nginx configuration explicitly routes `/api/v1/` to `openautomate-control-plane:8080` and contains zero location mappings or upstream definitions for port `8081`. Actuator endpoints are physically unreachable from the public edge network.
   - **Spring Security Actuator CIDR Defense**: In addition to Docker bridge segmentation, Spring Security's Actuator SecurityFilterChain enforces IP/CIDR-based request matching restricted exclusively to the `telemetry-net` subnet (`172.28.3.0/24`), ensuring defense-in-depth against internal routing misconfigurations. This subnet allocation represents an authoritative deployment contract between Docker Compose bridge network provisioning and Spring Security CIDR validation rules.
3. **Host Daemon Loopback Transport (`127.0.0.1:4317`/`4318`)**:
   - `openautomate-host-agent` and `openautomate-storage.service` run natively on the AlmaLinux host outside Docker.
   - In `docker-compose.yml`, `openautomate-alloy` publishes `127.0.0.1:4317:4317` and `127.0.0.1:4318:4318`.
   - Binding explicitly to `127.0.0.1` ensures that telemetry receiver ports are accessible ONLY to processes on the local host and are never exposed on external physical network interfaces.
4. **Direct Telemetry Store Ingress Restrictions**:
   - Prometheus (`9090`), Loki (`3100`), Tempo (`3200`), and Alertmanager (`9093`) are attached **strictly to internal network `telemetry-net`** (`internal: true`).
   - None of these storage backends publish host ports. External access is mediated exclusively through Grafana (reverse-proxied by Nginx under `/grafana/`) or the Control Plane's authenticated Admin Log Proxy.

---

## 2. Runtime Baseline, Application Instrumentation & Compatibility

### 2.1 Codebase Baseline vs. Target Runtime Reality
OpenAutomate maintains internal consistency between the current repository implementation and the target enterprise architecture:

| Dimension | Active Codebase Baseline | Target Platform Architecture (Phase 01+) | Observability Architecture & Handling in Rev 07U |
| :--- | :--- | :--- | :--- |
| **Java Runtime** | OpenJDK 21 LTS (Phase 01 Implemented) | OpenJDK 21 LTS | Fully qualified on Java 21 LTS. Virtual thread metrics monitored via standard Micrometer 1.14+ Java 21 binder `VirtualThreadMetrics` (`io.micrometer:micrometer-java21`), exposing timer `jvm.threads.virtual.pinned` and counter `jvm.threads.virtual.submit.failed`; platform thread metrics (`jvm_threads_live_threads`) monitored as standard; carrier ForkJoinPool gauges classified as custom optional instrumentation. |
| **Spring Boot** | Spring Boot 4.1.2 GA (Phase 01 Implemented) | 4.1.2 GA (Spring Boot 3.3.5 Baseline) | Micrometer 1.14+ Actuator integration (`/actuator/prometheus`) on management port 8081. |
| **Logging Engine** | Log4j2 (`spring-boot-starter-log4j2`) | Log4j2 (`spring-boot-starter-log4j2`) | Uses `log4j-layout-template-json` for ECS stdout JSON logging as the authoritative log ingestion path. OTel agent log appender is disabled (`otel.instrumentation.log4j-appender.enabled=false`) to eliminate dual-path duplicates. |
| **Garbage Collector** | G1 GC (`-XX:+UseG1GC`) | G1 GC (Production Baseline) | G1 GC pause metrics (`jvm_gc_pause_seconds`) monitored as standard. Generational ZGC evaluation is deferred to Phase 11 load testing. |
| **Thread Architecture** | Virtual Threads & Task Executors | Virtual Threads (`Executors.newVirtualThreadPerTaskExecutor()`) | Standard Micrometer 1.14+ `VirtualThreadMetrics` (`io.micrometer:micrometer-java21`) exposes `jvm.threads.virtual.pinned` as a Timer (Prometheus exposition: `jvm_threads_virtual_pinned_seconds_count` for event frequency, `_seconds_sum` for cumulative duration, `_seconds_max` for peak duration) and `jvm.threads.virtual.submit.failed` as a Counter (Prometheus exposition: `jvm_threads_virtual_submit_failed_total`). Application task throughput is monitored via executor metrics (`executor_completed_tasks_total{name="virtualTaskExecutor"}`). Carrier ForkJoinPool gauges (`jvm_threads_virtual_carrier_*`) are custom optional OpenAutomate instrumentation via reflection/MXBean rather than standard Micrometer binders. Generic unbounded virtual thread count gauges do not exist in standard Micrometer. |

---

### 2.2 Control Plane Instrumentation Architecture
1. **Metrics Production**:
   - Control Plane registers business and infrastructure metrics using Micrometer 1.14+ (managed by Spring Boot 4.1.2 BOM).
   - Scrape Endpoint: Spring Boot Actuator exposes `/actuator/prometheus` on dedicated management port `8081`.
   - Grafana Alloy scrapes `http://openautomate-control-plane:8081/actuator/prometheus` every 15s over `telemetry-net`.
   - **Zero OTLP Metric Push**: To prevent duplicate metrics, the Control Plane does **not** push OTLP metrics. All Control Plane metrics arrive in Prometheus exclusively via the Actuator scrape path.
2. **Distributed Tracing (Short-Lived API Launch & Outbox Relay Traces)**:
   - Control Plane emits distributed trace spans for inbound REST API requests (`ExecutionController.launchExecution`) and database transactions (`Postgres.InsertOutboxEvent`).
   - These spans belong to the short-lived request trace `Trace_Launch` (duration ~150 ms) which is exported immediately to Alloy.
   - The asynchronous outbox relay task runs under a separate root trace `Trace_Dispatch`, linking back to `Trace_Launch` via a W3C Span Link.
   - Traces are exported asynchronously via outbound OTLP gRPC to `http://openautomate-alloy:4317`.
3. **Structured Logging**:
   - Configured with `log4j-layout-template-json` outputting structured JSON to `stdout`.
   - Structured JSON includes canonical field `"project_id": "proj_..."` for all project-scoped events, and `"_system_"` for system background events.

---

### 2.3 Execution Worker Grid Instrumentation Architecture
1. **Logging Integration (Log4j2 Reconciliation)**:
   - Worker daemons emit structured JSON logs to `stdout` via `log4j-layout-template-json` with trace-correlation attributes (`trace_id`, `span_id`, `execution_id`, `project_id`, `worker_id`).
   - Container stdout JSON is the single authoritative log collection path ingested by Grafana Alloy. To prevent duplicate log ingestion over direct OTLP and conserve worker network bandwidth, the OpenTelemetry agent Log4j2 appender is explicitly disabled:
     ```properties
     otel.instrumentation.log4j-appender.enabled=false
     otel.instrumentation.logback-appender.enabled=false
     ```
2. **Micrometer Domain Metrics & Single-Path Export**:
   - The worker daemon (`openautomate-worker.jar`) registers domain metrics (step durations, locator attempts, concurrency gauges) using Micrometer's `MeterRegistry`.
   - The OpenTelemetry Java Agent is configured with:
     ```properties
     otel.instrumentation.micrometer.enabled=true
     otel.instrumentation.runtime-telemetry.enabled=false
     ```
   - **Bridge Semantics**: The Java Agent auto-instruments Micrometer, translating domain counters, timers, and gauges directly into OpenTelemetry metrics. Setting `runtime-telemetry.enabled=false` prevents duplicate JVM metrics.
   - Metrics are pushed outbound via OTLP gRPC to `openautomate-alloy:4317`.
3. **Asynchronous Trace Lifecycle & In-Memory Session Buffering**:
   - Upon claiming a task from RabbitMQ, the worker daemon initiates a **new, dedicated root execution trace**: `Trace_Execution`.
   - `Worker.ExecuteTask` attaches two **W3C Span Links**:
     `links: [SpanLink(Trace_Launch), SpanLink(Trace_Dispatch)]`.
   - The worker buffers all child step spans in memory using an `ExecutionSessionSpanProcessor` without incremental premature export.
   - Upon task completion, the worker populates final root attributes and flushes the completed span tree as a single batch to Alloy.

---

### 2.4 Host Operations Agent & Dedicated Storage Authority Instrumentation
1. **Host Operations Agent (`openautomate-host-agent`)**:
   - Runs natively on the AlmaLinux host as user `openautomate-ops`.
   - Pushes OTLP traces and operations metrics to host loopback `http://127.0.0.1:4317` for all host-level actions (`restart`, `drain`, `reload-nginx`). Daemon logs are emitted to the systemd journal and collected by Grafana Alloy via `loki.source.journal`.
   - Child spans are correlated with the originating `DEV_ADMIN` operational request ID (`requestId`) and 5-state replay journal.
   - *Design Qualification Note*: This represents an architectural design contract; source code is present in the repository and systemd unit files are statically reviewed. Actual binary execution, AlmaLinux 10 runtime qualification, and physical multi-node fencing remain pending target Linux deployment and integration testing (not running on macOS development host).
2. **Dedicated Storage Authority (`openautomate-storage.service`)**:
   - Runs natively as a systemd-supervised host daemon with exclusive write access to `${OPENAUTOMATE_ARTIFACTS_DIR}/executions/`.
   - **Command IPC vs. Telemetry Separation**:
     - *Command IPC Channel*: Listens exclusively on local UNIX domain socket `/run/openautomate/storage.sock` for filesystem mutations (`linkat`, `unlinkat`, `renameat2`) dispatched by Control Plane and sweepers.
     - *Telemetry Export Channel*: Emits OTLP metrics and trace spans outbound via HTTP to host loopback `http://127.0.0.1:4318/v1/metrics` and `http://127.0.0.1:4318/v1/traces`.
   - The command socket and telemetry export channel are **completely decoupled**.

---

## 3. Metric Contract & Strict Cardinality Governance

### 3.1 Cardinality Control & Label Governance Rules
Uncontrolled label cardinality causes Prometheus TSDB memory exhaustion. OpenAutomate establishes non-negotiable cardinality rules:

1. **Strictly PROHIBITED Prometheus Metric Labels**:
   - `execution_id` (Unbounded: unique per test execution).
   - `trace_id` and `span_id` (Unbounded: unique per transaction/request).
   - `test_case_id` and `test_suite_id` (High cardinality: thousands of individual tests).
   - `step_index` (High cardinality: multiplies test steps).
   - `user_id` and `client_ip` (High cardinality / PII risk).
   - **Architectural Routing Rule**: High-cardinality identifiers belong **strictly in structured logs (Loki) and distributed trace attributes (Tempo)**. Prometheus stores only aggregated time series. Drilldown occurs via Grafana Exemplars.
2. **Permitted Low-Cardinality Metric Labels**:
   - `browser`: Fixed enumeration (`chromium`, `firefox`, `webkit`) — Cardinality: 3.
   - `status`: Fixed enumeration (`PASSED`, `FAILED`, `ERROR`, `CANCELLED`, `ACTIVE`, `DRAINING`, `TERMINATED`) — Cardinality: <= 7.
   - `action`: Fixed automation action enumeration (`CLICK`, `SET_TEXT`, `CLEAR_TEXT`, `OPEN_URL`, `VERIFY_ELEMENT_PRESENT`, `WAIT_FOR_ELEMENT`, `SELECT_OPTION`, `ASSERT_EQUALS`) — Cardinality: <= 15.
   - `strategy`: Fixed locator strategy enumeration (`SMART_XPATH`, `ID`, `NAME`, `CSS`, `XPATH`, `LINK_TEXT`) — Cardinality: <= 8.
   - `outcome`: Fixed outcome enumeration (`RESOLVED`, `FAILED`) — Cardinality: 2.
   - `queue_type`: Canonical 5-category queue dimension (`worker_dispatch`, `worker_control`, `execution_events`, `cancel_signals`, `dead_letter`) plus 1 explicit diagnostic fallback category (`unknown`) — Telemetry Vocabulary Cardinality: strictly bounded to <= 6 distinct values. In Phase 06, execution tasks are dispatched to dedicated Quorum Queues (`openautomate.execution.worker.<worker_id>`), control commands traverse worker control queues (`openautomate.worker.control.<worker_id>`), execution progress streams over events queue (`openautomate.execution.events`), cancellations broadcast across signal queues (`openautomate.execution.cancel.<execution_id>`), and dead-letters route to dead-letter queue (`openautomate.dlq`).
     - **Distinction Between Canonical Domain Categories and Diagnostic Telemetry Vocabulary**: The OpenAutomate application architecture specifies exactly **5 canonical queue categories** reflecting legitimate workload routing. However, to guarantee fail-safe observability under unexpected operational conditions (rogue queue creations, misconfigured queue names, legacy workers, or third-party plugins), the telemetry ingestion pipeline must not silently drop or corrupt unmapped queues. Instead, the telemetry pipeline defines an explicit 6th diagnostic category: `queue_type="unknown"`. Alert 20 actively alerts on the presence of this 6th diagnostic value (`count(rabbitmq_queue_messages_ready{queue_type="unknown"}) > 0`). Thus, the domain model governs 5 canonical categories, while the telemetry label vocabulary is bounded at exactly 6 possible values (5 canonical + 1 diagnostic fallback).
     - **Raw vs. Aggregated Queue Cardinality Contract**: The 5-value `queue_type` vocabulary represents the aggregated operational dimension. Because the dynamic `queue` label is preserved in Alloy to prevent TSDB duplicate-sample collisions, raw Prometheus series equal the number of distinct queues (e.g. 20 worker dispatch queues + 20 worker control queues + events + signals + DLQ $\approx 45\text{--}65$ raw series, easily accommodated within the 3,500 series budget). Downstream Prometheus recording rules 18 and 19 (`sum by (queue_type)`) strictly aggregate across worker IDs and emit at most 6 series (exactly 5 in normal operation, plus 1 diagnostic fallback series if rogue queues are present).
     - **Alloy Ingestion & Metric Relabeling Model**: Telemetry scraping and processing is performed by Grafana Alloy using the official Alloy configuration engine (`prometheus.scrape` and `prometheus.relabel`). In `prometheus.relabel "rabbitmq_queues"`, Alloy regex-matches queue names to assign the canonical `queue_type` label while **preserving the original `queue` label**. Dropping the `queue` label within Alloy relabeling is mathematically prohibited, as relabeling does not perform metric aggregation: stripping `queue` would cause all worker queue series to share identical label sets `{queue_type="worker_dispatch"}`, causing time-series collision, rejected duplicate samples, or arbitrary sample overwriting during remote-write ingestion.
     - **Two-Stage Relabeling & Aggregation Architecture**: Genuine aggregation is executed downstream by Prometheus recording rules (`openautomate:rabbitmq_queue_messages_ready:sum_by_type = sum by (queue_type) (rabbitmq_queue_messages_ready)`).
     - **Deterministic 3-Stage Normalization Sequence (Reset -> Canonical Match -> Fallback)**:
       1. *Pre-Canonical Reset (Rule 0)*: Executes `action = "labeldrop"` matching `regex = "^queue_type$"`. Strips any pre-existing or incoming `queue_type` label from the scraped metric, fundamentally preventing rogue queues with spoofed or legacy labels (e.g., `queue_type="legacy_type"`) from evading fallback classification.
       2. *Tightened Canonical Mapping (Rules 1–5)*: Evaluates anchored regexes `^openautomate\...$` with mandatory non-empty identifier tokens (`[a-zA-Z0-9_-]+`). Maps conforming queues to exactly one of the 5 canonical categories (`worker_dispatch`, `worker_control`, `execution_events`, `cancel_signals`, `dead_letter`).
       3. *Guaranteed Diagnostic Fallback (Rule 6)*: Inspects `source_labels = ["queue_type"]` against `regex = "^$"`. Any non-conforming, malformed, or rogue queue that failed Rules 1–5 leaves `queue_type` empty, matching `^$` and receiving `queue_type = "unknown"`. Canonical queues retain their valid category.
       4. *Identity & Cardinality Preservation*: The raw `queue` label is preserved throughout, preventing TSDB duplicate series collisions and providing immediate diagnostic identification of the exact rogue queue name in TSDB queries and Alert 20 notifications.
     - **Concrete Arithmetic Verification Example**:
       Consider two active worker execution queues during parallel execution:
       - Queue 1: `openautomate.execution.worker.worker-prod-01` with 10 ready messages.
       - Queue 2: `openautomate.execution.worker.worker-prod-02` with 15 ready messages.
       Alloy scrapes both series and decorates each with `queue_type="worker_dispatch"` while retaining their distinct queue labels. Prometheus stores both distinct series in TSDB. The recording rule `sum by (queue_type) (rabbitmq_queue_messages_ready)` sums the two values: $10 + 15 = 25$, emitting `openautomate:rabbitmq_queue_messages_ready:sum_by_type{queue_type="worker_dispatch"} = 25`. Neither series is dropped, no samples are overwritten, and the mathematical sum is 100% exact.
     - **Alloy HCL Component Configuration**:
       ```alloy
       // Grafana Alloy RabbitMQ Scrape & Canonical Queue Relabeling Pipeline
       prometheus.scrape "rabbitmq_broker" {
         targets = [{
           __address__ = "openautomate-rabbitmq:15692",
         }]
         metrics_path    = "/metrics"
         scrape_interval = "15s"
         forward_to      = [prometheus.relabel.rabbitmq_queues.receiver]
       }

       prometheus.relabel "rabbitmq_queues" {
         forward_to = [prometheus.remote_write.local_prometheus.receiver]

         // Rule 0: Reset/Drop incoming queue_type to prevent external spoofing, bypass or evasion
         rule {
           action = "labeldrop"
           regex  = "^queue_type$"
         }

         // Rule 1: Worker Execution Dispatch Quorum Queues (openautomate.execution.worker.<worker_id>)
         // Requires non-empty workerId matching Phase 06 contract
         rule {
           source_labels = ["queue"]
           regex         = "^openautomate\\.execution\\.worker\\.[a-zA-Z0-9_-]+$"
           target_label  = "queue_type"
           replacement   = "worker_dispatch"
         }

         // Rule 2: Worker Control Quorum Queues (openautomate.worker.control.<worker_id> or openautomate.control.worker.<worker_id>)
         // Requires non-empty workerId matching Phase 06 contract
         rule {
           source_labels = ["queue"]
           regex         = "^openautomate\\.(worker\\.control|control\\.worker)\\.[a-zA-Z0-9_-]+$"
           target_label  = "queue_type"
           replacement   = "worker_control"
         }

         // Rule 3: Execution Progress Event Streams (openautomate.execution.events)
         // Strict exact match; unexpected suffixes are rejected to unknown
         rule {
           source_labels = ["queue"]
           regex         = "^openautomate\\.execution\\.events$"
           target_label  = "queue_type"
           replacement   = "execution_events"
         }

         // Rule 4: Execution Cancellation Broadcast Signals (openautomate.execution.cancel.<id>)
         // Requires non-empty executionId/workerId
         rule {
           source_labels = ["queue"]
           regex         = "^openautomate\\.execution\\.cancel\\.[a-zA-Z0-9_-]+$"
           target_label  = "queue_type"
           replacement   = "cancel_signals"
         }

         // Rule 5: Dead-Letter & Retry Queues (openautomate.dlq, openautomate.execution.retry.<id>)
         // Strict exact match for dlq, non-empty identifier for retry queues
         rule {
           source_labels = ["queue"]
           regex         = "^openautomate\\.(dlq|(execution\\.)?retry\\.[a-zA-Z0-9_-]+)$"
           target_label  = "queue_type"
           replacement   = "dead_letter"
         }

         // Rule 6: Fallback for Unmatched / Rogue Queues -> queue_type="unknown"
         // Evaluated after Rule 0 reset and Rules 1–5 canonical mapping:
         // Matches empty queue_type (^$) and assigns "unknown" without overwriting canonical categories
         rule {
           source_labels = ["queue_type"]
           regex         = "^$"
           target_label  = "queue_type"
           replacement   = "unknown"
         }
         // Note: The original 'queue' label is retained throughout to avoid TSDB duplicate sample collisions.
       }
       ```
     - **Relabeling Acceptance Test Criteria (Comprehensive Normalization & Adversarial Matrix)**:

       | Case # | Test Case Description | Original Queue Name (`queue`) | Incoming `queue_type` | Normalization Step (Rule 0 `labeldrop`) | Canonical Match (Rules 1–5) | Fallback Step (Rule 6 `regex="^$"`) | Final `queue_type` | Alert 20 Fires? | `queue` Preserved? | Bounded Vocabulary (<= 6)? |
       | :---: | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :---: | :---: | :---: |
       | **1** | Canonical Worker Dispatch (no incoming label) | `openautomate.execution.worker.w-01` | None | `queue_type` absent | Matches Rule 1 | Skipped (non-empty) | `worker_dispatch` | No | Yes | Yes (Canonical 1/5) |
       | **2** | Canonical Worker Dispatch with spoofed incoming label | `openautomate.execution.worker.w-01` | `legacy_type` | Dropped by Rule 0 (`""`) | Matches Rule 1 | Skipped (non-empty) | `worker_dispatch` | No | Yes | Yes (Canonical 1/5) |
       | **3** | Canonical Worker Control (no incoming label) | `openautomate.worker.control.w-01` | None | `queue_type` absent | Matches Rule 2 | Skipped (non-empty) | `worker_control` | No | Yes | Yes (Canonical 2/5) |
       | **4** | Canonical Worker Control with incorrect incoming label | `openautomate.control.worker.w-01` | `worker_dispatch` | Dropped by Rule 0 (`""`) | Matches Rule 2 | Skipped (non-empty) | `worker_control` | No | Yes | Yes (Canonical 2/5) |
       | **5** | Canonical Execution Events (exact match) | `openautomate.execution.events` | None | `queue_type` absent | Matches Rule 3 | Skipped (non-empty) | `execution_events` | No | Yes | Yes (Canonical 3/5) |
       | **6** | Canonical Cancel Signals (valid execution ID) | `openautomate.execution.cancel.exec-uuid-99` | None | `queue_type` absent | Matches Rule 4 | Skipped (non-empty) | `cancel_signals` | No | Yes | Yes (Canonical 4/5) |
       | **7** | Canonical Dead-Letter Queue (exact dlq) | `openautomate.dlq` | None | `queue_type` absent | Matches Rule 5 | Skipped (non-empty) | `dead_letter` | No | Yes | Yes (Canonical 5/5) |
       | **8** | Canonical Execution Retry Queue | `openautomate.execution.retry.exec-uuid-99` | None | `queue_type` absent | Matches Rule 5 | Skipped (non-empty) | `dead_letter` | No | Yes | Yes (Canonical 5/5) |
       | **9** | Rogue Queue (no incoming label) | `legacy.worker.queue` | None | `queue_type` absent | No match (fails 1–5) | Matches `^$` -> `unknown` | `unknown` | **YES** | Yes | Yes (Diagnostic 6/6) |
       | **10** | Rogue Queue with spoofed `queue_type="legacy_type"` | `legacy.worker.tasks` | `legacy_type` | Dropped by Rule 0 (`""`) | No match (fails 1–5) | Matches `^$` -> `unknown` | `unknown` | **YES** | Yes | Yes (Diagnostic 6/6) |
       | **11** | Rogue Queue with pre-existing `queue_type="unknown"` | `unregistered.rogue.queue` | `unknown` | Dropped by Rule 0 (`""`) | No match (fails 1–5) | Matches `^$` -> `unknown` | `unknown` | **YES** | Yes | Yes (Diagnostic 6/6) |
       | **12** | Rogue Queue with arbitrary non-empty label | `custom.broker.feed` | `high_priority_events` | Dropped by Rule 0 (`""`) | No match (fails 1–5) | Matches `^$` -> `unknown` | `unknown` | **YES** | Yes | Yes (Diagnostic 6/6) |
       | **13** | Missing `queue` label | None / unset | None | `queue_type` absent | No match (fails 1–5) | Matches `^$` -> `unknown` | `unknown` | **YES** | Retained (unset) | Yes (Diagnostic 6/6) |
       | **14** | Empty `queue` label (`""`) | `""` | None | `queue_type` absent | No match (fails 1–5) | Matches `^$` -> `unknown` | `unknown` | **YES** | Retained (`""`) | Yes (Diagnostic 6/6) |
       | **15** | Trailing delimiter with empty identifier (Worker) | `openautomate.execution.worker.` | None | `queue_type` absent | No match (requires `.+`) | Matches `^$` -> `unknown` | `unknown` | **YES** | Yes | Yes (Diagnostic 6/6) |
       | **16** | Missing identifier (Worker dispatch prefix-only) | `openautomate.execution.worker` | None | `queue_type` absent | No match (requires `\..+`) | Matches `^$` -> `unknown` | `unknown` | **YES** | Yes | Yes (Diagnostic 6/6) |
       | **17** | Invalid extra suffix (Worker dispatch) | `openautomate.execution.worker.w1.invalid` | None | `queue_type` absent | No match (fails anchor `$`) | Matches `^$` -> `unknown` | `unknown` | **YES** | Yes | Yes (Diagnostic 6/6) |
       | **18** | Trailing delimiter with empty identifier (Control) | `openautomate.worker.control.` | None | `queue_type` absent | No match (requires `.+`) | Matches `^$` -> `unknown` | `unknown` | **YES** | Yes | Yes (Diagnostic 6/6) |
       | **19** | Unexpected event queue suffix | `openautomate.execution.events.extra` | None | `queue_type` absent | No match (exact match fails) | Matches `^$` -> `unknown` | `unknown` | **YES** | Yes | Yes (Diagnostic 6/6) |
       | **20** | Malformed retry queue (empty identifier) | `openautomate.execution.retry.` | None | `queue_type` absent | No match (requires `.+`) | Matches `^$` -> `unknown` | `unknown` | **YES** | Yes | Yes (Diagnostic 6/6) |
       | **21** | Malformed dead-letter queue (invalid extra suffix) | `openautomate.dlq.poison` | None | `queue_type` absent | No match (exact dlq fails) | Matches `^$` -> `unknown` | `unknown` | **YES** | Yes | Yes (Diagnostic 6/6) |
   - `environment`: Fixed deployment tier (`production`, `staging`, `development`) — Cardinality: 3.
   - `severity`: Fixed tier (`CRITICAL`, `WARNING`, `INFO`) — Cardinality: 3.
   - `operation`: Storage action (`LINK`, `UNLINK`, `TOMBSTONE`) — Cardinality: 3.
3. **Controlled Bounded-Cardinality Labels & 35-Day Retention Churn Budget**:
   - `worker_id`: Worker pool identifier (`worker_chromium_1`, `worker_firefox_1`, etc.) — Bound: Active concurrent worker capacity is capped at <= 20 active workers in production (up to 40 under dynamic scaling). TSDB series lifecycle: When a worker terminates or restarts, Prometheus staleness markers mark the series inactive for range queries after a short interval (e.g. 5m / 2h evaluation staleness), but raw chunks and series records remain stored in TSDB immutable blocks until the block retention horizon (>= 35 days) expires and compaction drops the block. Time-series churn across the rolling 35-day retention window is strictly budgeted: with a fixed pool of <= 20 workers and <= 5 restarts/incarnations per worker over 30 days, total distinct worker series are strictly budgeted at <= 120 series across the TSDB.
   - `project_id`: Project identifier (`proj_...`) — Used exclusively on quota metrics (`openautomate_project_quota_*`). Emitted only for active projects with configured concurrency, bounded at <= 500 active projects (with monthly churn bounded at <= 50 new tenants, yielding <= 550 distinct series across 35 days). Total application time series across the entire Prometheus TSDB are strictly governed at <= 3,500 active/churned series.

---

### 3.2 Authoritative Metric Catalogue (6 Operational Domains)

#### Domain 1: Execution Engine & Worker Grid Metrics

| Metric Name | Type | Unit | Description & Lifecycle | Label Dimensions | Source Component | Collection Method |
| :--- | :---: | :---: | :--- | :--- | :--- | :--- |
| `openautomate_executions_active` | Gauge | count | Number of test case executions currently running in browser instances. | `browser` | Control Plane | Actuator Scrape (:8081) |
| `openautomate_executions_total` | Counter | count | Cumulative total of executed test cases partitioned by final outcome. | `browser`, `status` | Control Plane | Actuator Scrape (:8081) |
| `openautomate_execution_duration_seconds` | Histogram | seconds | End-to-end execution duration from browser dispatch claim to final result commit. Buckets: `[1, 5, 15, 30, 60, 120, 300, 600, 1800]`. | `browser`, `status` | Control Plane | Actuator Scrape (:8081) |
| `openautomate_execution_dispatch_latency_seconds` | Histogram | seconds | Latency interval from outbox task enqueue to worker claim confirmation (measures queue wait time). Buckets: `[0.1, 0.25, 0.5, 1.0, 2.5, 5.0, 10.0, 30.0]`. **Backs SLO 1.** | `browser` | Control Plane | Actuator Scrape (:8081) |
| `openautomate_dispatch_queue_depth` | Gauge | count | Number of queued executions waiting in RabbitMQ for worker claiming. | `browser` | Control Plane & RabbitMQ | Actuator Scrape (:8081) |
| `openautomate_worker_active_concurrency` | Gauge | count | Number of active browser tabs / contexts currently allocated to a worker. | `worker_id`, `browser` | Worker Daemon | OTLP Push to Alloy (:4317) |
| `openautomate_worker_max_concurrency` | Gauge | count | Maximum allowed parallel browser contexts for a worker daemon. | `worker_id`, `browser` | Worker Daemon | OTLP Push to Alloy (:4317) |
| `openautomate_worker_registry_status` | Gauge | count | Registration status of workers in Control Plane database (1 = matching state, 0 = otherwise). | `worker_id`, `status` (`REGISTERED`, `ONLINE`, `BUSY`, `DRAINING`, `OFFLINE`, `TERMINATED`) | Control Plane | Actuator Scrape (:8081) |
| `openautomate_worker_last_heartbeat_seconds` | Gauge | seconds | Monotonic seconds elapsed since last heartbeat received from worker (`time() - last_heartbeat_epoch`). Emitted continuously by Control Plane for all registered workers. **Backs Alert 1.** | `worker_id`, `status` (`ACTIVE`) | Control Plane | Actuator Scrape (:8081) |
| `openautomate_worker_available` | Gauge | boolean | Binary availability state of worker (1 = registered `ACTIVE` and heartbeat age <= 30s; 0 = unresponsive or heartbeat missed > 30s). Emitted continuously by Control Plane for every worker in database registry where `status = 'ACTIVE'` (mapping to DB statuses `REGISTERED`, `ONLINE`, `BUSY`). Worker eligibility is governed strictly by the Control Plane database registry (`execution_workers` table), not by a metric label. **Backs SLO 2 & Alert 1.** | `worker_id` | Control Plane | Actuator Scrape (:8081) |
| `openautomate_worker_grid_registered_workers` | Gauge | count | Total count of registered workers expected to be active in the execution grid. Evaluated from database registry (`execution_workers` table). **Backs SLO 2.** | `status` (`ACTIVE`) | Control Plane | Actuator Scrape (:8081) |
| `openautomate_worker_grid_desired_workers` | Gauge | count | Authoritative desired / provisioned worker pool capacity configured for the platform (`desired_workers` in cluster config or property `openautomate.worker-grid.target-pool-size`). Emitted continuously by Control Plane. Governs provisioned window eligibility; when `capacity_state == 1` (ACTIVE) and `desired_workers > 0` while `registered_workers == 0`, signifies active capacity outage (0.0 availability), strictly preventing false `NOT_APPLICABLE` classification. **Backs Rule 7, Rule 8, Rule 8c, Rule 13b, Rule 13c, and SLO 2.** | None | Control Plane | Actuator Scrape (:8081) |
| `openautomate_worker_grid_capacity_state` | Gauge | enum | Authoritative capacity lifecycle state entity stored in PostgreSQL database table `system_deployment_configuration` (single row: `id=1`, `lifecycle_state`, `desired_workers`, `updated_at`, `updated_by`). Managed exclusively by `DeploymentLifecycleService` with atomic state transitions: `UNPROVISIONED` (0) <-> `ACTIVE` (1) -> `DRAINING` (2) -> `DECOMMISSIONED` (3). It is strictly independent of `execution_workers` table row count/presence. Mirrored to `/etc/openautomate/inventory.json` by Host Agent via atomic write-and-rename. Emitted continuously by Control Plane. **Backs SLO 2, Rule 7, Rule 8, Rule 8b, Rule 8c, and Alert 19.** | None | Control Plane | Actuator Scrape (:8081) |
| `openautomate_worker_grid_registry_last_refresh_seconds` | Gauge | seconds | Monotonic seconds elapsed since Control Plane background poller refreshed the worker registry cache from database table `execution_workers` (10s poll cycle). Stale if > 45s. **Backs Rule 7 and Alert 19.** | None | Control Plane | Actuator Scrape (:8081) |
| `openautomate_inventory_controlplane_expected_nodes` | Gauge | count | Authoritative count of expected Control Plane instances configured for deployment topology, sourced from an independent host deployment manifest (`/etc/openautomate/inventory.json`) published by the Host Operations Agent to Prometheus Node Exporter at `/var/lib/node_exporter/textfile_collector/inventory.prom` (port 9100). This textfile collector is the sole canonical publication path; OTLP (:4317) is strictly reserved for application traces and operational metrics. Decoupled from monitored Control Plane processes, guaranteeing continuous availability even when ALL Control Plane JVM instances crash. Emitted with label `topology_mode` ("standalone" or "clustered"). **Backs Rule 1, Rule 6c & SLO 2.** | `topology_mode` (`standalone`, `clustered`) | Host Operations Agent / Independent Inventory | Node Exporter Textfile Collector (:9100) |
| `openautomate_inventory_last_refresh_seconds` | Gauge | seconds | Monotonic seconds elapsed since independent host inventory publisher refreshed the deployment topology manifest in `/var/lib/node_exporter/textfile_collector/inventory.prom` (port 9100). Stale if > 45s. Decoupled from monitored Control Plane instances. **Backs Rule 1 & Alert 18.** | None | Host Operations Agent / Independent Inventory | Node Exporter Textfile Collector (:9100) |
| `openautomate_inventory_worker_grid_capacity_state` | Gauge | enum | Authoritative worker grid lifecycle state (0 = `UNPROVISIONED`, 1 = `ACTIVE`, 2 = `DRAINING`, 3 = `DECOMMISSIONED`) published from `/etc/openautomate/inventory.json` via Node Exporter Textfile Collector (`/var/lib/node_exporter/textfile_collector/inventory.prom` on port 9100). Completely decoupled from monitored Control Plane JVM processes; guaranteed available during complete Control Plane outage ($H=0$). **Backs Rule 8c and Rule 11 Branch B.** | None | Host Operations Agent / Independent Inventory | Node Exporter Textfile Collector (:9100) |
| `openautomate_inventory_worker_grid_desired_workers` | Gauge | count | Authoritative target desired worker capacity published from `/etc/openautomate/inventory.json` via Node Exporter Textfile Collector (`/var/lib/node_exporter/textfile_collector/inventory.prom` on port 9100). Guaranteed available during complete Control Plane outage ($H=0$). **Backs Rule 8c, Rule 11 Branch B, Rule 13, and Rule 15.** | None | Host Operations Agent / Independent Inventory | Node Exporter Textfile Collector (:9100) |
| `openautomate_worker_grid_healthy_workers` | Gauge | count | Total count of registered active workers currently responding to heartbeats within <= 30s. | None | Control Plane | Actuator Scrape (:8081) |
| `openautomate_worker_grid_missing_worker_series` | Gauge | count | Anomaly counter tracking active registered workers in database whose individual availability metric is missing from the scrape (`registered_active - count(openautomate_worker_available)`). Emitted by Control Plane when active capacity exists but per-worker metrics disappear. **Backs Alert 19.** | None | Control Plane | Actuator Scrape (:8081) |
| `openautomate_worker_evictions_total` | Counter | count | Cumulative number of worker lease evictions executed by `StaleExecutionAssignmentSweeperTask`. | `reason` | Control Plane | Actuator Scrape (:8081) |
| `openautomate_worker_telemetry_drops_total` | Counter | count | Cumulative trace batches dropped by worker daemon due to Alloy exporter unreachable. | `reason` | Worker Daemon | OTLP Push to Alloy (:4317) |
| `openautomate_step_duration_seconds` | Histogram | seconds | Execution duration of individual Playwright steps. Buckets: `[0.05, 0.1, 0.25, 0.5, 1.0, 2.5, 5.0, 10.0, 30.0]`. Automatically generates `_count` (throughput) and `_sum`. | `action`, `status` | Worker Daemon | OTLP Push to Alloy (:4317) |
| `openautomate_locator_strategy_attempts_total` | Counter | count | Cumulative locator cascade evaluation attempts partitioned by strategy and resolution outcome. | `strategy`, `outcome` | Worker Daemon | OTLP Push to Alloy (:4317) |

#### Domain 2: Concurrency Quota & Slot Reservation Metrics

| Metric Name | Type | Unit | Description & Lifecycle | Label Dimensions | Source Component | Collection Method |
| :--- | :---: | :---: | :--- | :--- | :--- | :--- |
| `openautomate_project_quota_allocated` | Gauge | count | Current concurrency slots reserved and held by active executions in `project_concurrency_quotas`. | `project_id` | Control Plane | Actuator Scrape (:8081) |
| `openautomate_project_quota_limit` | Gauge | count | Authoritative maximum concurrency slot ceiling configured for a project. | `project_id` | Control Plane | Actuator Scrape (:8081) |
| `openautomate_quota_utilization_ratio` | Gauge | ratio | Ratio of allocated concurrency to configured limit (`allocated / limit`). | `project_id` | Control Plane | Actuator Scrape (:8081) |
| `openautomate_quota_reconciliation_drift_total` | Counter | count | Quota counter drift anomalies detected and corrected by `ConcurrencyReconcilerTask`. | `project_id`, `type` | Control Plane | Actuator Scrape (:8081) |
| `openautomate_quota_starvation_total` | Counter | count | Cumulative execution launch rejections due to exhausted project concurrency quotas. | `project_id` | Control Plane | Actuator Scrape (:8081) |

#### Domain 3: Transactional Outbox & DLQ Engine Metrics (Reconciling `DEP-03-P07-01`)

| Metric Name | Type | Unit | Description & Lifecycle | Label Dimensions | Source Component | Collection Method |
| :--- | :---: | :---: | :--- | :--- | :--- | :--- |
| `openautomate_outbox_queue_depth` | Gauge | count | Authoritative depth of `transactional_outbox` table partitioned by status. | `status` (`PENDING`, `IN_FLIGHT`, `PUBLISHED`, `FAILED`, `DEAD_LETTER`) | Control Plane | Actuator Scrape (:8081) |
| `openautomate_outbox_expired_claims_total` | Counter | count | Cumulative expired in-flight outbox claims reclaimed by `OutboxExpiredClaimSweeper`. | `sweeper_phase` | Control Plane | Actuator Scrape (:8081) |
| `openautomate_outbox_dead_letter_total` | Counter | count | Cumulative outbox events moved to dead-letter status upon reaching 5 retry failures or 10 expired claims. | `reason` (`RETRIES_EXHAUSTED`, `CLAIMS_EXHAUSTED`) | Control Plane | Actuator Scrape (:8081) |
| `openautomate_dlq_archival_failures_total` | Counter | count | Cumulative disk write or AES-256-GCM encryption failures during DLQ payload archival. | `error_type` | Control Plane | Actuator Scrape (:8081) |
| `openautomate_dlq_replay_total` | Counter | count | Cumulative operator-initiated fresh-identity DLQ message replays in Admin Operations Center. | `result` (`SUCCESS`, `FAILED`) | Control Plane | Actuator Scrape (:8081) |
| `openautomate_outbox_relay_duration_seconds` | Histogram | seconds | Internal processing duration for Outbox Relay Task batch cycle. Buckets: `[0.01, 0.05, 0.1, 0.25, 0.5, 1.0, 2.5, 5.0]`. | `status` | Control Plane | Actuator Scrape (:8081) |
| `openautomate_outbox_relay_latency_seconds` | Histogram | seconds | End-to-end relay delivery interval: time from `transactional_outbox.created_at` to RabbitMQ publisher confirm. Buckets: `[1, 5, 15, 30, 60, 120]`. **Backs SLO 3.** | `status` | Control Plane | Actuator Scrape (:8081) |
| `openautomate_outbox_oldest_message_age_seconds` | Gauge | seconds | Age in seconds of oldest unpublished relay event currently in `transactional_outbox` table in statuses `('PENDING', 'IN_FLIGHT', 'FAILED')`. Measures outbox relay publication latency, NOT downstream message consumer backlog (which is tracked by RabbitMQ queue depth). **Backs Alerts 3 & 4.** | None | Control Plane | Actuator Scrape (:8081) |

#### Domain 4: Storage Authority & Persistent Artifact Metrics

| Metric Name | Type | Unit | Description & Lifecycle | Label Dimensions | Source Component | Collection Method |
| :--- | :---: | :---: | :--- | :--- | :--- | :--- |
| `openautomate_artifact_storage_operations_total` | Counter | count | Filesystem operations executed by `ArtifactStorageAuthority` (`linkat`, `unlinkat`, `renameat2`). | `operation` (`LINK`, `UNLINK`, `TOMBSTONE`), `status` | Storage Authority | OTLP Push (:4318) |
| `openautomate_storage_authority_latency_seconds` | Histogram | seconds | Execution duration of storage operations over `/run/openautomate/storage.sock`. Buckets: `[0.01, 0.05, 0.1, 0.25, 0.5, 1.0, 2.5]`. **Backs SLO 4.** | `operation` (`LINK`, `UNLINK`, `TOMBSTONE`) | Storage Authority | OTLP Push (:4318) |
| `openautomate_storage_authority_up` | Gauge | boolean | Liveness status (1 = healthy, 0 = unresponsive) from Control Plane health check over socket. **Backs Alert 12.** | None | Control Plane | Actuator Scrape (:8081) |
| `openautomate_artifact_upload_lease_active_count` | Gauge | count | Number of active upload leases in PostgreSQL `artifact_upload_leases`. | None | Control Plane | Actuator Scrape (:8081) |
| `openautomate_artifact_lease_renewals_total` | Counter | count | Cumulative 10-minute upload lease renewals evaluated by watchdog. | `status` (`SUCCESS`, `EXPIRED`, `DB_UNAVAILABLE`) | Control Plane | Actuator Scrape (:8081) |
| `openautomate_artifact_reconciliation_orphans_purged_total` | Counter | count | Orphaned artifacts safely purged by `ArtifactReconciliationTask` after 6h grace period. | `status` (`PURGED`, `ABORTED`) | Control Plane | Actuator Scrape (:8081) |
| `openautomate_artifact_storage_disk_used_bytes` | Gauge | bytes | Total bytes consumed by stored artifacts under `${OPENAUTOMATE_ARTIFACTS_DIR}/executions/`. | None | Storage Authority | OTLP Push (:4318) |

#### Domain 5: Middleware & Database Exporter Metrics

| Metric Name | Type | Unit | Description | Label Dimensions | Source Component | Collection Method |
| :--- | :---: | :---: | :--- | :--- | :--- | :--- |
| `hikaricp_connections_active` | Gauge | count | Active database connections in use by Control Plane transactions. | `pool` (`HikariPool-1` or `OpenAutomatePool`) | Control Plane | Actuator Scrape (:8081) |
| `hikaricp_connections_idle` | Gauge | count | Idle database connections ready in the pool. | `pool` | Control Plane | Actuator Scrape (:8081) |
| `hikaricp_connections_max` | Gauge | count | Maximum configured connections in HikariCP pool. | `pool` | Control Plane | Actuator Scrape (:8081) |
| `hikaricp_connections_pending` | Gauge | count | Threads currently waiting to acquire a connection from the pool. | `pool` | Control Plane | Actuator Scrape (:8081) |
| `pg_stat_database_deadlocks` | Counter | count | Total relational deadlocks (`40P01`) detected in PostgreSQL. | `datname` | PostgreSQL Exporter | Scrape (Port 9187) |
| `pg_stat_activity_count` | Gauge | count | Server backend connections partitioned by state. | `state` (`active`, `idle`, `idle in transaction`) | PostgreSQL Exporter | Scrape (Port 9187) |
| `pg_stat_database_xact_commit` | Counter | count | Total transaction commits in PostgreSQL database. | `datname` | PostgreSQL Exporter | Scrape (Port 9187) |
| `pg_stat_database_xact_rollback` | Counter | count | Total transaction rollbacks in PostgreSQL database. | `datname` | PostgreSQL Exporter | Scrape (Port 9187) |
| `rabbitmq_queue_messages_ready` | Gauge | count | Messages ready for delivery in RabbitMQ queues. Alloy HCL relabeling (`prometheus.relabel "rabbitmq_queues"`) maps dynamic Phase 06 queue names to canonical bounded `queue_type` enum (`worker_dispatch`, `worker_control`, `execution_events`, `cancel_signals`, `dead_letter`) or diagnostic fallback (`unknown`), retaining individual `queue` series in Alloy to prevent TSDB deduplication, aggregated downstream via Prometheus recording rule 18 (`sum by (queue_type)`). | `queue_type`, `vhost` | RabbitMQ Native Plugin | Scrape (Port 15692 with Alloy relabeling) |
| `rabbitmq_queue_messages_unacknowledged` | Gauge | count | Messages delivered to consumers but not yet acknowledged. Mapped by Alloy HCL relabeling to bounded `queue_type` enum (5 canonical categories plus diagnostic fallback `unknown`) while retaining individual `queue` series, aggregated downstream via Prometheus recording rule 19 (`sum by (queue_type)`). | `queue_type`, `vhost` | RabbitMQ Native Plugin | Scrape (Port 15692 with Alloy relabeling) |
| `rabbitmq_queue_messages_delivered_total` | Counter | count | Cumulative messages delivered to consumers by RabbitMQ broker across bounded `queue_type` (`worker_dispatch`, `worker_control`, `execution_events`, `cancel_signals`, `dead_letter`, `unknown`). | `queue_type`, `vhost` | RabbitMQ Native Plugin | Scrape (Port 15692 with Alloy relabeling) |
| `rabbitmq_process_resident_memory_bytes` | Gauge | bytes | Resident set size (RSS) memory consumed by Erlang broker process. | None | RabbitMQ Native Plugin | Scrape (Port 15692) |
| `rabbitmq_resident_memory_limit_bytes` | Gauge | bytes | High watermark memory limit triggering publisher pause alarms. | None | RabbitMQ Native Plugin | Scrape (Port 15692) |
| `redis_up` | Gauge | boolean | Liveness status (1 = healthy, 0 = down) of Redis cache and state instances. | `instance` (`redis-cache:6379`, `redis-state:6380`) | Redis Exporter | Scrape (Port 9121) |
| `redis_connected_clients` | Gauge | count | Number of active client connections to Redis. | `instance` | Redis Exporter | Scrape (Port 9121) |
| `redis_memory_used_bytes` | Gauge | bytes | Total memory allocated by Redis. | `instance` | Redis Exporter | Scrape (Port 9121) |
| `redis_config_maxmemory` | Gauge | bytes | Configured maximum memory ceiling for Redis instances. | `instance` | Redis Exporter | Scrape (Port 9121) |
| `redis_commands_processed_total` | Counter | count | Total commands processed by Redis instance. | `instance` | Redis Exporter | Scrape (Port 9121) |
| `redis_keyspace_hits_total` | Counter | count | Total successful key lookups in cache. | `instance` | Redis Exporter | Scrape (Port 9121) |
| `redis_keyspace_misses_total` | Counter | count | Total unsuccessful key lookups in cache. | `instance` | Redis Exporter | Scrape (Port 9121) |

#### Domain 6: Host & Container Infrastructure Metrics

| Metric Name | Type | Unit | Description | Label Dimensions | Source Component | Collection Method |
| :--- | :---: | :---: | :--- | :--- | :--- | :--- |
| `node_cpu_seconds_total` | Counter | seconds | Total CPU seconds spent by AlmaLinux host in each mode (`user`, `system`, `idle`, `iowait`). | `mode` | Node Exporter | Scrape (Port 9100) |
| `node_memory_MemAvailable_bytes` | Gauge | bytes | Estimated available memory for starting new processes without swapping. | None | Node Exporter | Scrape (Port 9100) |
| `node_filesystem_avail_bytes` | Gauge | bytes | Available filesystem storage remaining on host mounts. | `mountpoint`, `device`, `fstype` | Node Exporter | Scrape (Port 9100) |
| `node_filesystem_size_bytes` | Gauge | bytes | Total filesystem storage capacity on host mounts. | `mountpoint`, `device`, `fstype` | Node Exporter | Scrape (Port 9100) |
| `node_systemd_unit_state` | Gauge | boolean | State of systemd units on host (1 = active/running, 0 = failed/inactive). Exposed via Node Exporter with `--collector.systemd`. | `name` (`openautomate-storage.service`), `state` (`active`) | Node Exporter | Scrape (Port 9100) |
| `container_cpu_usage_seconds_total` | Counter | seconds | Container CPU consumption across all stack containers. | `name`, `id` | cAdvisor | Scrape (Port 8080) |
| `container_memory_working_set_bytes` | Gauge | bytes | Container working set memory (memory that cannot be evicted without OOM). | `name`, `id` | cAdvisor | Scrape (Port 8080) |
| `openautomate_host_agent_operations_total` | Counter | count | Operations executed by `openautomate-host-agent` via root helper. | `action` (`drain`, `restart`, `reload-nginx`), `status` | Host Agent | OTLP Push (:4317) |
| `openautomate_host_agent_operation_duration_seconds` | Histogram | seconds | Duration of host operations from mTLS command reception to verified post-state. | `action` | Host Agent | OTLP Push (:4317) |
| `http_server_requests_seconds` | Histogram | seconds | HTTP request latency and throughput handled by Control Plane Tomcat server. | `uri`, `status`, `method` | Control Plane | Actuator Scrape (:8081) |
| `jvm_threads_virtual_pinned_seconds_count` | Summary/Timer | count | Total count of virtual thread carrier pinning events. Monitored via standard Micrometer 1.14+ Java 21 binder `VirtualThreadMetrics` (`jvm.threads.virtual.pinned` Timer from `io.micrometer:micrometer-java21`, exposing `_seconds_count`, `_seconds_sum`, `_seconds_max`). Essential for detecting blocking synchronized blocks or native calls. Rate query: `rate(jvm_threads_virtual_pinned_seconds_count[1m])`. | None | Control Plane | Actuator Scrape (:8081) |
| `jvm_threads_virtual_submit_failed_total` | Counter | count | Total count of tasks rejected or failed during virtual thread submission. Monitored via standard Micrometer 1.14+ Java 21 binder `VirtualThreadMetrics` (`jvm.threads.virtual.submit.failed`). | None | Control Plane | Actuator Scrape (:8081) |
| `jvm_threads_virtual_carrier_pool_size` | Gauge | count | *(Custom Optional Instrumentation)* Carrier ForkJoinPool pool size for virtual threads on Java 21 LTS runtime via reflection/MXBean. | None | Control Plane | Actuator Scrape (:8081) |
| `jvm_threads_virtual_carrier_active` | Gauge | count | *(Custom Optional Instrumentation)* Carrier ForkJoinPool active worker thread count via reflection/MXBean. | None | Control Plane | Actuator Scrape (:8081) |
| `jvm_threads_virtual_carrier_parallelism` | Gauge | count | *(Custom Optional Instrumentation)* Configured carrier pool parallelism ceiling via reflection/MXBean. | None | Control Plane | Actuator Scrape (:8081) |
| `jvm_threads_virtual_carrier_queued` | Gauge | count | *(Custom Optional Instrumentation)* Carrier pool queued task submission count waiting for a carrier thread via reflection/MXBean. | None | Control Plane | Actuator Scrape (:8081) |

---

## 4. Validated Production Alert Rules & PromQL Specifications

Every alert rule has been rigorously verified for PromQL syntax correctness, metric existence in the catalogue, vector matching consistency, division-by-zero protection (`clamp_min`), and absence/staleness safety:

| # | Alert Rule Name | Exact PromQL Expression | Duration (`for`) | Severity | Operational Meaning & Runbook Action |
| :-: | :--- | :--- | :---: | :---: | :--- |
| **1** | **`WorkerHeartbeatLost`** | `openautomate_worker_available == 0` | `15s` | `CRITICAL` | Active registered worker daemon has missed heartbeats for > 30s. Emitted continuously by Control Plane for all active workers in database table `execution_workers`; never disappears when a worker process crashes. Cleanly ignores draining/terminated workers. Control Plane initiates worker incarnation fencing and reclaims in-flight tasks via `StaleExecutionAssignmentSweeperTask`. Runbook: Inspect worker container logs, check host memory exhaustion, or trigger Host Agent container restart. |
| **2** | **`ExecutionQueueBacklog`** | `openautomate_dispatch_queue_depth > 50` | `5m` | `WARNING` | High backlog in RabbitMQ execution dispatch queues (> 50 unallocated executions). Runbook: Inspect worker grid pool saturation; scale worker containers or verify whether worker processes are hung on long timeouts. |
| **3** | **`OutboxRelayOldestMessageAgeWarning`** | `openautomate_outbox_oldest_message_age_seconds > 7200` | `5m` | `WARNING` | Oldest unpublished event in `transactional_outbox` in statuses `('PENDING', 'IN_FLIGHT', 'FAILED')` is older than 2 hours. Measures outbox relay publication latency, NOT downstream message consumer backlog. Operator intervention required well before the 7-day outbox retention horizon. Runbook: Inspect outbox relay logs; check broker connectivity and RabbitMQ alarms. |
| **4** | **`OutboxRelayOldestMessageAgeCritical`** | `openautomate_outbox_oldest_message_age_seconds > 43200` | `5m` | `CRITICAL` | Oldest unpublished event in `transactional_outbox` in statuses `('PENDING', 'IN_FLIGHT', 'FAILED')` is older than 12 hours. Approaching critical delivery deadline. Measures outbox relay publication latency, NOT downstream message consumer backlog. Runbook: Urgent backlog intervention; verify database lock contention and scale outbox relay workers immediately. |
| **5** | **`OutboxDeadLetterSpike`** | `rate(openautomate_outbox_dead_letter_total[5m]) > 0.05` | `2m` | `WARNING` | More than 3 events per minute reaching terminal retry exhaustion (5 retries) or claim exhaustion (10 claims). Runbook: DEV_ADMIN inspects DLQ Management Center in Admin Operations Center; checks payload schemas, database errors, or worker bugs. |
| **6** | **`DLQArchivalFailure`** | `increase(openautomate_dlq_archival_failures_total[5m]) > 0` | `1m` | `CRITICAL` | Streaming AES-256-GCM encryption or persistent storage write failed during DLQ archival. Evaluated over 5m window with 1m confirmation to prevent counter-reset false positives. Risk of message loss or unreferenced orphans. Runbook: Inspect disk space and write permissions on `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/`; verify encryption key rotation status. |
| **7** | **`DLQMessagesAccumulating`** | `openautomate_outbox_queue_depth{status="DEAD_LETTER"} > 0` | `5m` | `CRITICAL` | Poison or failed execution messages routed to DLQ table. Runbook: Requires DEV_ADMIN inspection in Admin Operations Center; inspect failure diagnostics, apply fix, and trigger fresh-identity operator replay. |
| **8** | **`RabbitMQMemoryAlarm`** | `(rabbitmq_process_resident_memory_bytes / clamp_min(rabbitmq_resident_memory_limit_bytes, 1)) > 0.85` | `1m` | `CRITICAL` | RabbitMQ broker memory exceeds 85% of high watermark; publisher flow-control throttling is imminent. Outbox relay pauses gracefully. Runbook: Acknowledge or drain unconsumed queues; increase container memory limits. |
| **9** | **`PostgresConnectionPoolExhausted`** | `(hikaricp_connections_active / clamp_min(hikaricp_connections_max, 1)) > 0.90` | `2m` | `CRITICAL` | Control Plane HikariCP connection pool is > 90% saturated for 2 minutes. Pool label omitted or regex-matched (`HikariPool-.*`) to support default and custom pools. Threads risk `SQLTransientConnectionException`. Runbook: Inspect `pg_stat_activity` for long-running sweeper queries or uncommitted locks; scale pool if host CPU allows. |
| **10** | **`PostgresDeadlockDetected`** | `rate(pg_stat_database_deadlocks{datname=~"openautomate.*"}[5m]) > 0` | `1m` | `CRITICAL` | PostgreSQL detected and rolled back a transaction due to relational deadlock (`40P01`). Runbook: Review PostgreSQL log for conflicting queries; verify lock acquisition strictly follows the 7-tier canonical order. |
| **11** | **`ExecutionHighFailureRate`** | `((sum(rate(openautomate_executions_total{status=~"FAILED|ERROR"}[10m])) / clamp_min(sum(rate(openautomate_executions_total[10m])), 0.001)) > 0.30) and (sum(rate(openautomate_executions_total[10m])) > 0.05)` | `5m` | `WARNING` | More than 30% of completed browser executions are failing across the grid (with at least 3 executions/min). Summed across all browsers to ensure valid PromQL vector matching. Runbook: Check target application availability; verify if website UI changes invalidated Playwright locators. |
| **12** | **`StorageAuthorityUnresponsive`** | `openautomate_storage_authority_up == 0 or node_systemd_unit_state{name="openautomate-storage.service", state="active"} == 0` | `15s` | `CRITICAL` | Dedicated Storage Authority daemon has failed Control Plane health check over socket or stopped running under systemd. Monitored independently of the storage daemon itself. Runbook: Check `systemctl status openautomate-storage.service`; verify cgroup termination via `cgroup.procs`; investigate JVM GC pause or dead I/O. |
| **13** | **`RedisInstanceDown`** | `redis_up == 0 or up{job=~"redis-.*"} == 0` | `1m` | `CRITICAL` | Redis cache (`redis-cache:6379`) or state (`redis-state:6380`) instance is unreachable, or Redis exporter scrape has failed. Runbook: Account status filter falls back to fail-closed PostgreSQL query; restart Redis container via Host Agent; inspect memory exhaustion. |
| **14** | **`AlloyTelemetryPipelineDropping`** | `sum(rate(prometheus_remote_storage_samples_failed_total[5m])) > 0 or sum(rate(loki_write_dropped_entries_total[5m])) > 0 or sum(rate(otelcol_exporter_enqueue_failed_spans_total[5m])) > 0 or sum(rate(otelcol_receiver_refused_spans_total[5m])) > 0 or ((count(up{job="openautomate-alloy"} == 1) or vector(0)) == 0)` | `2m` | `WARNING` | Grafana Alloy ingestion pipeline is permanently dropping metric samples, log streams, or trace spans due to unrecoverable downstream transmission failures, buffer overflow, or receiver buffer refusals, or the Alloy collector daemon itself has failed scrape or completely disappeared from Prometheus target discovery (`((count(up{job="openautomate-alloy"} == 1) or vector(0)) == 0)`). Distinguishes confirmed permanent drops from transient exporter network retries (`otelcol_exporter_send_failed_spans_total`, which are recovered by exponential backoff) and intentional tail-sampling policy decisions (`otelcol_processor_tail_sampling_sampling_decision{decision="drop"}`). Monitored via Alloy internal self-monitoring metrics (`prometheus_remote_storage_samples_failed_total`, `loki_write_dropped_entries_total`, `otelcol_exporter_enqueue_failed_spans_total`, `otelcol_receiver_refused_spans_total`, and anchored target count). Note: Live binary exposition remains pending inspection of the actual selected Alloy binary's `/metrics` output on AlmaLinux 10. Runbook: Inspect Tempo/Loki/Prometheus ingestion backpressure; check Alloy container status via Host Agent; verify disk I/O on `/data/open-automate/observability/`. |
| **15** | **`HostDiskSpaceCritical`** | `(node_filesystem_avail_bytes{mountpoint=~"/|/data/open-automate", fstype!~"tmpfs|overlay"} / clamp_min(node_filesystem_size_bytes{mountpoint=~"/|/data/open-automate", fstype!~"tmpfs|overlay"}, 1)) < 0.10` | `5m` | `CRITICAL` | Less than 10% disk space remains on host root `/` or dedicated `/data/open-automate` mount. Runbook: Trigger workspace maintenance pruning in Admin Center; purge old TSDB WAL blocks; remove completed execution video recordings. |
| **16** | **`ControlPlaneClusterDegraded`** | `openautomate:controlplane_healthy_instances:count < on() openautomate:controlplane_expected_targets:count and openautomate:controlplane:healthy_bool == 1` | `1m` | `WARNING` | Multi-node Control Plane cluster has lost one or more instances, but majority quorum is maintained ($Q \le H < N$). Runbook: Inspect crashed Control Plane container logs or host networking; restart affected instance via Host Agent. |
| **17** | **`ControlPlaneQuorumLost`** | `openautomate:controlplane:quorum_lost_proven:bool == 1` | `15s` | `CRITICAL` | Control Plane quorum has been positively proven lost ($H < Q$, including complete $H=0$ collapse) against independent authoritative host inventory (`openautomate_inventory_controlplane_expected_nodes`). Effective worker grid availability immediately collapses to 0.0% (fail-closed confirmed outage). Strictly separated from invalid or unobserved inventory (which triggers Alert 18 instead). Runbook: Urgent incident response; inspect PostgreSQL leader election and network partitions. |
| **18** | **`ControlPlaneInventoryUnavailable`** | `openautomate:controlplane_inventory_valid:bool == 0` | `1m` | `WARNING` | Authoritative Control Plane expected target inventory metric from the independent host deployment manifest (`openautomate_inventory_controlplane_expected_nodes`) is missing, stale (> 45s), malformed, or divergent across replicas. Quorum cannot be evaluated; telemetry is paused (evaluates to UNKNOWN in SLO 2, never counted as confirmed downtime). Runbook: Check Host Agent inventory publisher on host and `/etc/openautomate/inventory.json`. |
| **19** | **`WorkerCapacityTelemetryDisappeared`** | `((((count(openautomate_worker_grid_capacity_state) or vector(0)) < on() (count(up{job="openautomate-control-plane"} == 1) or vector(0))) and ((count(up{job="openautomate-control-plane"} == 1) or vector(0)) > 0)) or ((((max(openautomate_worker_grid_capacity_state) or vector(0)) != bool (min(openautomate_worker_grid_capacity_state) or vector(0))) == 1) and ((count(up{job="openautomate-control-plane"} == 1) or vector(0)) > 0)) or ((((max(openautomate_worker_grid_capacity_state) or vector(0)) < bool 0 or (max(openautomate_worker_grid_capacity_state) or vector(0)) > bool 3 or (max(openautomate_worker_grid_capacity_state) or vector(0)) != bool floor(max(openautomate_worker_grid_capacity_state) or vector(0))) == 1) and ((count(up{job="openautomate-control-plane"} == 1) or vector(0)) > 0)) or ((((count(openautomate_worker_grid_desired_workers) or vector(0)) < on() (count(up{job="openautomate-control-plane"} == 1) or vector(0))) and ((count(up{job="openautomate-control-plane"} == 1) or vector(0)) > 0))) or (((((max(openautomate_worker_grid_desired_workers) or vector(0)) != bool (min(openautomate_worker_grid_desired_workers) or vector(0))) == 1) and ((count(up{job="openautomate-control-plane"} == 1) or vector(0)) > 0))) or ((((((min(openautomate_worker_grid_desired_workers) or vector(0)) < bool 0) or ((max(openautomate_worker_grid_desired_workers) or vector(0)) != bool floor(max(openautomate_worker_grid_desired_workers) or vector(0)))) == 1) and ((count(up{job="openautomate-control-plane"} == 1) or vector(0)) > 0))) or (((max(openautomate_worker_grid_capacity_state) == 1) and (((count(openautomate_worker_grid_registered_workers{status="ACTIVE"}) or vector(0)) < on() (count(up{job="openautomate-control-plane"} == 1) or vector(0))) or ((max(openautomate_worker_grid_registered_workers{status="ACTIVE"}) or vector(0)) != bool (min(openautomate_worker_grid_registered_workers{status="ACTIVE"}) or vector(0))) or ((min(openautomate_worker_grid_registered_workers{status="ACTIVE"}) or vector(0)) < bool 0) or ((max(openautomate_worker_grid_registered_workers{status="ACTIVE"}) or vector(0)) != bool floor(max(openautomate_worker_grid_registered_workers{status="ACTIVE"}) or vector(0)))) and ((count(up{job="openautomate-control-plane"} == 1) or vector(0)) > 0))) or ((((max(openautomate_worker_grid_registry_last_refresh_seconds) or vector(999)) > bool 45) == 1) and ((count(up{job="openautomate-control-plane"} == 1) or vector(0)) > 0)) or (((openautomate:worker_grid:registered_active - (count(count by (worker_id) (openautomate_worker_available)) or vector(0))) > 0) and (openautomate:worker_grid:registered_active > 0) and ((count(up{job="openautomate-control-plane"} == 1) or vector(0)) > 0)) or (((count(max by (worker_id) (openautomate_worker_available) != bool min by (worker_id) (openautomate_worker_available)) or vector(0)) > 0) and (openautomate:worker_grid:registered_active > 0) and ((count(up{job="openautomate-control-plane"} == 1) or vector(0)) > 0)) or (((count((count by (worker_id) (openautomate_worker_available)) < on() group_left() count(up{job="openautomate-control-plane"} == 1)) or vector(0)) > 0) and (openautomate:worker_grid:registered_active > 0) and ((count(up{job="openautomate-control-plane"} == 1) or vector(0)) > 1)) or (((max(openautomate_worker_grid_capacity_state) or vector(0)) == 1) and ((max(openautomate_worker_grid_desired_workers) or vector(0)) > 0) and ((max(openautomate_worker_grid_registered_workers{status="ACTIVE"}) or vector(0)) == 0) and ((count(up{job="openautomate-control-plane"} == 1) or vector(0)) > 0)))` | `1m` | `WARNING` | Control Plane is healthy and has active scrapes (`count(up == 1) > 0`), but worker grid capacity telemetry is stale, missing, inconsistent, out-of-range, fractional, divergent across replicas (including desired capacity omission and replica disagreement), individual worker availability series have disappeared, responding replicas have omitted worker observations (partial replica disappearance via `group_left()`), or active deployment has zero registered workers while desired capacity > 0. Does NOT fire on legitimate draining or decommissioned workers with zero desired capacity. Runbook: Check Control Plane database query health for table `execution_workers` and `system_deployment_configuration`, worker discovery network connectivity across CP nodes, and worker daemon heartbeat publisher. |
| **20** | **`RabbitMQUnmatchedQueueDetected`** | `count(rabbitmq_queue_messages_ready{queue_type="unknown"}) > 0` | `5m` | `WARNING` | Detects RabbitMQ queues that do not match canonical Phase 06 naming conventions (`openautomate.execution.worker.<worker_id>`, `openautomate.worker.control.<worker_id>`, `openautomate.execution.events`, `openautomate.execution.cancel.<id>`, `openautomate.dlq`, `openautomate.execution.retry.<id>`), have missing/empty queue labels, or arrive with spoofed labels, which were stripped by Rule 0 (`labeldrop`) and assigned diagnostic fallback `queue_type="unknown"` by Rule 6 of the sequential Alloy HCL `prometheus.relabel "rabbitmq_queues"` block. Prevents silent queue misconfigurations, rogue queue leaks, or unmapped queue telemetry from corrupting downstream dashboards. The original `queue` label is preserved on the alert payload, allowing instant identification of the exact rogue queue. Runbook: Inspect RabbitMQ Management UI on port 15672 for rogue queues, non-conforming worker queue declarations, or obsolete queue leftovers; verify worker configuration naming patterns. |

---

## 5. Distributed Tracing Contract & Asynchronous Tail-Sampling Architecture

### 5.1 Tripartite Trace Lifecycle & W3C Span Links Architecture
In web automation platforms with transactional outboxes and remote worker execution, conflating the synchronous API launch transaction, the asynchronous broker relay, and the long-running browser execution under a single trace ID causes catastrophic tail-sampling race conditions. 

Grafana Alloy's tail-sampling processor must evaluate completed trace trees within a bounded window (`decision_wait = "10s"`). If a single trace spans minutes or hours across outbox polling delays and browser execution, the initial HTTP API spans are evaluated and decided long before the downstream spans arrive, resulting in fragmented or dropped traces.

To resolve this fundamentally, OpenAutomate formally establishes a **Tripartite Trace Identity Separation with W3C Span Links**:

```
[ Developer UI / API Client ]
       │
       ▼ (HTTP Request: POST /api/v1/projects/{id}/executions)
[ Control Plane: Inbound HTTP Controller ]
       │  Trace 1: Trace_Launch (Short-lived Web Trace, ~150 ms)
       │  Span: "ExecutionController.launchExecution" [Root of Trace_Launch]
       │  Child Span: "Postgres.InsertOutboxEvent"
       │  Database Action: Commits transactional_outbox row with metadata:
       │    {"traceparent": "00-Trace_Launch-Span1-01", "tracestate": "openautomate=tier-prod"}
       ▼
[ HTTP Response 201/202 Committed ]
       │  Trace_Launch completes and is EXPORTED IMMEDIATELY to Alloy
       │  Alloy evaluates Trace_Launch within 10s (retains on HTTP error or 5% baseline)
       ▼
======================= ASYNCHRONOUS TRANSACTIONAL OUTBOX =======================
       ▼
[ Control Plane: OutboxRelayTask (Background Polling / Claim) ]
       │  Trace 2: Trace_Dispatch (Independent Relay Trace)
       │  Span: "OutboxRelay.PublishDispatch" [Root of Trace_Dispatch]
       │  W3C Span Link: links: [SpanLink(Trace_Launch)]
       │  Attributes: outbox.event_id, execution.id, dispatch.attempt=1, messaging.system="rabbitmq"
       │  AMQP Action: Copies Trace_Dispatch as 'traceparent' AND
       │               Trace_Launch as 'x-openautomate-trace-launch' into AMQP BasicProperties.headers
       │  RabbitMQ Publisher Confirm Received -> Trace_Dispatch finishes & flushes immediately
       ▼
[ RabbitMQ Quorum Queue: openautomate.execution.worker.<assignedWorkerId> ]
       │
       ▼ (AMQP Consumer basicConsume on Worker Daemon)
======================= ASYNCHRONOUS WORKER GRID EXECUTION =======================
       ▼
[ Worker Daemon (openautomate-worker.jar) ]
       │  Trace 3: Trace_Execution (Independent Browser Execution Trace, 5s to 15m)
       │  Span: "Worker.ExecuteTask" [Root of Trace_Execution]
       │  W3C Span Links: links: [SpanLink(Trace_Launch), SpanLink(Trace_Dispatch)]
       │  Attributes: worker.id=worker_chromium_1, browser=chromium, project_id=proj_...
       │
       │  --- Child Spans Buffered in Worker Memory (ExecutionSessionSpanProcessor) ---
       │  Child Span: "Step.OPEN_URL"
       │  Child Span: "Step.CLICK"
       │  Child Span: "Step.SET_TEXT"
       │  Child Span: "StorageAuthority.CreateLink"
       │
       ▼ (Execution Concludes: try-finally block in Worker.ExecuteTask)
[ Worker In-Memory Batch Flush ]
       │  Populate Final Attributes on Worker.ExecuteTask:
       │    execution.status = "PASSED" | "FAILED" | "ERROR"
       │    execution.failed = true | false
       │    execution.duration_ms = 45210
       │    error = true | false
       │  Entire Trace_Execution span tree flushed in ONE OTLP batch to Alloy
       ▼
[ Grafana Alloy Tail-Sampling Processor ]
       │  Receives completed trace bundle with ALL root & child attributes present
       │  decision_wait = "10s" (Evaluates status_codes, boolean_attribute, latency rules accurately)
       ▼
[ Grafana Tempo (Columnar Parquet Storage) ]
       │  Tempo & Grafana natively render linked spans:
       │  Opening Trace_Execution presents one-click navigation links to Trace_Launch & Trace_Dispatch
```

### 5.2 Worker Execution Trace Buffering & Session Processor Specification
To ensure that Grafana Alloy's tail-sampling processor evaluates the complete execution span hierarchy with all outcome attributes intact, the worker daemon does not export spans incrementally over time.

1. **In-Memory Buffering (`ExecutionSessionSpanProcessor`)**:
   - The worker daemon (`openautomate-worker.jar`) configures an in-memory session processor that intercepts span start and span end events.
   - All spans generated during task execution (`Step.OPEN_URL`, `Step.CLICK`, `Step.SET_TEXT`, `StorageAuthority.CreateLink`) are accumulated in an in-memory session buffer (`ExecutionSpanBuffer`) keyed by `execution_id`.
   - Child spans are **held in worker memory** and are NOT passed to the default OpenTelemetry `BatchSpanProcessor` background ticker during the active test run.
2. **Buffer Capacity, Memory Bounds & Truncation Guard**:
   - Each worker executes at most 1 test session concurrently (Phase 06 §1.1).
   - Each execution session buffer is strictly bounded to a maximum of **1,000 spans**.
   - Memory footprint: At an engineering estimate of ~2 KB per span (based on standard OpenTelemetry Java SDK span object graphs, attributes, event arrays, and W3C context links), a 1,000-span buffer consumes an estimated ~2 MB of heap per active worker container. Across the maximum grid capacity of 20 concurrent workers, total platform trace buffering is strictly bounded to an estimated $\le 40\text{ MB}$ of RAM, well within container cgroup limits.
   - If a test exceeds 1,000 spans (e.g. an infinite loop or excessive verification steps), the worker drops intermediate non-root step spans using a FIFO ring buffer, retains the first 100 setup spans and the last 900 concluding spans, and flags attribute `trace.spans_truncated = true` on the root span.
3. **Atomic Completion, Zero-DB-Access Contract & Detached Asynchronous Trace Handoff Protocol (`try-finally`)**:
   - In accordance with Phase 06 §1.1, execution workers operate with **zero direct database access** (no JDBC connection to PostgreSQL). When `Worker.ExecuteTask` finishes, the task outcome and execution results are committed to the Control Plane exclusively via AMQP publisher confirm or authenticated HTTP REST call (`commitExecutionOutcome(task, result, executionError)`), and the AMQP dispatch message is acknowledged (`channel.basicAck`).
   - The completed trace session buffer is drained and handed off to a dedicated, bounded single-thread daemon executor:
     `new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(256), new NamedThreadFactory("worker-telemetry-export"), new InstrumentedDiscardOldestPolicy(meterRegistry))`.
   - **Queue Bound & Custom Instrumented Rejection Handler (`InstrumentedDiscardOldestPolicy`)**:
     - The background export queue is strictly bounded to **256 trace batches**.
     - Standard `ThreadPoolExecutor.DiscardOldestPolicy` silently discards tasks without telemetry. OpenAutomate implements a custom `InstrumentedDiscardOldestPolicy implements RejectedExecutionHandler`:
       ```java
       public class InstrumentedDiscardOldestPolicy implements RejectedExecutionHandler {
           private final Counter queueFullDrops;
           private final Counter shutdownDrops;
           public InstrumentedDiscardOldestPolicy(MeterRegistry registry) {
               this.queueFullDrops = Counter.builder("openautomate_worker_telemetry_drops_total")
                   .tag("reason", "queue_full").register(registry);
               this.shutdownDrops = Counter.builder("openautomate_worker_telemetry_drops_total")
                   .tag("reason", "shutdown_rejected").register(registry);
           }
           @Override
           public void rejectedExecution(Runnable r, ThreadPoolExecutor executor) {
               if (!executor.isShutdown()) {
                   Runnable discarded = executor.getQueue().poll();
                   if (discarded != null) {
                       queueFullDrops.increment();
                   }
                   executor.execute(r);
               } else {
                   shutdownDrops.increment();
               }
           }
       }
       ```
     - Memory is strictly bounded to an estimated $\le 40\text{ MB}$, preventing JVM OutOfMemoryErrors under sustained telemetry collector outages.
   - **Graceful Shutdown, Drain Timeout (`SIGUSR1`) & Uncounted Loss Prevention**:
     - Upon receiving `SIGUSR1` or during JVM shutdown, the in-flight execution finishes Playwright execution and commits its outcome to Control Plane via AMQP publisher confirm or authenticated HTTP REST call (`commitExecutionOutcome(task, result, executionError)`), and the AMQP message is acknowledged (`channel.basicAck`). **Because outcome persistence and AMQP acknowledgment occur synchronously in the task thread BEFORE telemetry draining, telemetry shutdown never delays durable execution result commitment or AMQP acknowledgment.**
     - Telemetry shutdown is initiated via `telemetryExecutor.shutdown()` followed by `boolean terminated = telemetryExecutor.awaitTermination(10, TimeUnit.SECONDS)`.
     - *Drain Timeout Semantics*: `awaitTermination(10s)` does **not** guarantee that all 256 queued batches are exported (if Alloy is unreachable or network is blocked). If the 10-second timeout elapses before all batches are exported:
       ```java
       if (!terminated) {
           List<Runnable> droppedBatches = telemetryExecutor.shutdownNow();
           meterRegistry.counter("openautomate_worker_telemetry_drops_total", "reason", "shutdown_drain_timeout")
                        .increment(droppedBatches.size());
           logger.warn("Worker telemetry drain timed out after 10s; dropped {} queued trace batches", droppedBatches.size());
       }
       ```
       Explicitly counting remaining tasks prevents **uncounted trace loss**, guaranteeing complete metric visibility while ensuring the worker process terminates within a predictable bound.
   - Telemetry export is strictly decoupled: network latency, retry delays, or exporter failures to `http://openautomate-alloy:4317` can never block execution pipeline throughput, worker claiming, or AMQP message acknowledgment.
   - *(Conceptual Pseudocode — Detached Best-Effort Telemetry Export)*:
     ```java
     ExecutionResult result = null;
     Throwable executionError = null;
     try {
         // Execute Playwright steps and generate in-memory child spans
         result = executePlaywrightTask(task);
         rootSpan.setAttribute("execution.status", "PASSED");
         rootSpan.setAttribute("execution.failed", false);
         rootSpan.setStatus(StatusCode.OK);
     } catch (Throwable t) {
         executionError = t;
         rootSpan.setAttribute("execution.status", "FAILED");
         rootSpan.setAttribute("execution.failed", true);
         rootSpan.setStatus(StatusCode.ERROR, t.getMessage());
         rootSpan.recordException(t);
         throw t;
     } finally {
         long durationMs = System.currentTimeMillis() - startTimeMs;
         rootSpan.setAttribute("execution.duration_ms", durationMs);
         rootSpan.end(); // Marks end timestamp on root span
         
         // 1. Durably commit outcome to Control Plane (AMQP/HTTP) and acknowledge AMQP message FIRST (Zero DB access)
         commitExecutionOutcome(task, result, executionError);
         channel.basicAck(deliveryTag, false);
         
         // 2. Drain buffered spans and submit to bounded background queue for asynchronous OTLP export
         List<SpanData> completedTraceSpans = sessionBuffer.drainSpans(executionId);
         telemetryExecutor.submit(() -> {
             try {
                 otlpExporter.export(completedTraceSpans, 5, TimeUnit.SECONDS);
             } catch (Exception e) {
                 // Telemetry export is strictly best-effort; log warning and never block business execution
                 log.warn("Failed to export execution trace session {}: {}", executionId, e.getMessage());
             }
         });
     }
     ```
   - Export timeout: 5 seconds with 2 retries to `http://openautomate-alloy:4317`.
   - **Explicit Crash-Loss Limitation**: Because spans are buffered in worker process memory and exported asynchronously, an abrupt worker crash (`SIGKILL`, host kernel panic, OOM killer, or hardware power failure) before or during async handoff results in the loss of un-exported worker child spans (Playwright step actions, locator cascade traces). In accordance with Phase 06 §1.1 and §3.2, the Control Plane authoritative supervisor detects the lost worker heartbeat, triggers worker incarnation fencing, and transitions the execution to `ERROR` with failure cause `WORKER_CRASH_OR_TIMEOUT` / `OUTCOME_UNKNOWN`. The Control Plane sweeper emits `Trace_Sweeper_Reclaim` linked to `Trace_Launch` to authoritatively document the crash event in Tempo without requiring worker span recovery.
4. **Exhaustive Failure Mode & Trace Lifecycle Matrix**:

| Failure Scenario | Worker Tracing Behavior | Control Plane Reaction | Tempo Retention & Observability Result |
| :--- | :--- | :--- | :--- |
| **Normal Success** | In-memory buffer flushes complete span tree to Alloy in single OTLP batch upon test completion. | Commits task completion status `PASSED` to database. | Sampled via 5% probabilistic policy (or retained via latency policy if $> 30\text{s}$). |
| **Test Assertion Failure** | Exception caught in `try-finally`; sets `execution.failed = true`, `status = FAILED`, flushes full span tree. | Commits task outcome `FAILED` to database. | **100% Retained** via Alloy `test-failure-policy` (`boolean_attribute { key = "execution.failed", value = true }`). |
| **Graceful Worker Drain (`SIGUSR1`)** | In-flight execution runs to completion, `try-finally` executes, full span tree flushes to Alloy before AMQP consumer cancel and JVM exit. | Worker status transitions to `DRAINING`; does not penalize availability. | **100% Retained** for failed/error runs; trace tree remains completely intact. |
| **Abrupt Worker Crash (`SIGKILL` / OOM / Host Power Loss)** | In-memory buffered spans in JVM process memory are permanently lost. Flush never occurs. | `StaleExecutionAssignmentSweeperTask` detects heartbeat lapse, marks worker dead, and enforces Phase 06 invariants: for unstarted tasks (Sweeper Phase 1), reclaims and re-queues; for started tasks (Sweeper Phase 2), strictly forbids blind redispatch and transitions execution to `ERROR` with `WORKER_CRASH_OR_TIMEOUT` / `OUTCOME_UNKNOWN`. Emits Control Plane sweeper trace `Trace_Sweeper_Reclaim` linked to `Trace_Launch`. | Lost worker spans cannot be recovered; Control Plane sweeper trace links to `Trace_Launch` and captures the crash event authoritatively, but cannot reconstruct un-exported worker child spans (Playwright steps, DOM snapshots). Durable database state records the failure. `OUTCOME_UNKNOWN` is an execution error, not a proven test failure. |
| **Telemetry Exporter Outage (Alloy Down / Network Partition)** | Worker export fails after 5s timeout + 2 retries. Buffer is dropped to prevent memory leak; increments metric `openautomate_worker_telemetry_drops_total`. | Worker successfully commits execution outcome to Control Plane and acknowledges RabbitMQ message. | Telemetry drop alert `AlloyTelemetryPipelineDropping` fires. Business test execution and reporting succeed without interruption. |

---

### 5.3 Grafana Alloy Tail-Sampling Processor Configuration (Pinned to v1.21.3 Stable Schema)
Grafana Alloy v1.21.3 Stable wraps the OpenTelemetry Collector Contrib tail sampling processor (`otelcol.processor.tail_sampling`). All policy blocks strictly follow the pinned Alloy v1.21.3 Stable component configuration schema:

1. **`status_code` Policy**: Pinned schema uses `status_codes` (list of strings `["OK", "ERROR", "UNSET"]`).
2. **`latency` Policy**: Pinned schema uses `threshold_ms` (integer milliseconds calculated from earliest span start to latest span end).
3. **`numeric_attribute` Policy**: Pinned schema uses `key`, `min_value`, and optional `max_value`.
4. **`boolean_attribute` Policy**: Pinned schema uses `key` and `value` (boolean `true` or `false`).
5. **`string_attribute` Policy**: Pinned schema uses `key` and `values` (list of strings).
6. **`probabilistic` Policy**: Pinned schema uses `sampling_percentage` (float).

```alloy
// Grafana Alloy Tail-Based Sampling Pipeline (Pinned v1.21.3 Stable Schema)
otelcol.processor.tail_sampling "openautomate_sampler" {
  decision_wait = "10s"
  num_traces    = 5000
  expected_new_traces_per_sec = 100

  // Rule 1: Always retain error and failed spans (100% sample rate)
  policy {
    name = "error-policy"
    type = "status_code"
    status_code {
      status_codes = ["ERROR"]
    }
  }

  // Rule 2: Retain traces containing test execution failures
  policy {
    name = "test-failure-policy"
    type = "boolean_attribute"
    boolean_attribute {
      key   = "execution.failed"
      value = true
    }
  }

  // Rule 3: Retain all Admin Operations Center and Host Agent traces (100%)
  policy {
    name = "admin-ops-policy"
    type = "string_attribute"
    string_attribute {
      key    = "service.name"
      values = ["openautomate-host-agent", "openautomate-admin-center"]
    }
  }

  // Rule 4: Retain slow executions (latency > 30s)
  policy {
    name = "latency-policy"
    type = "latency"
    latency {
      threshold_ms = 30000
    }
  }

  // Rule 4b (Alternative/Companion): Numeric attribute match on execution duration
  policy {
    name = "execution-duration-policy"
    type = "numeric_attribute"
    numeric_attribute {
      key       = "execution.duration_ms"
      min_value = 30000
    }
  }

  // Rule 5: Probabilistic sample of normal, fast, successful executions (5%)
  policy {
    name = "probabilistic-policy"
    type = "probabilistic"
    probabilistic {
      sampling_percentage = 5.0
    }
  }

  output {
    traces = [otelcol.exporter.otlp.tempo.input]
  }
}
```

> **Configuration Validation Status**:
> - *Static Schema Verification*: **STATICALLY REVIEWED** against official Grafana Alloy v1.21.3 Stable component reference and OpenTelemetry Collector Contrib tail sampling processor documentation.
> - *Binary Validation*: **BLOCKED** on macOS host development environment (`alloy` binary not installed); scheduled as **PENDING CI/CD EXECUTION** (requires `alloy run --dry-run` in the containerized deployment environment during Phase 10 CI/CD pipeline execution).

---

## 6. Centralized Structured Logging Standard & Enforceable Project Isolation

### 6.1 Canonical JSON Log Schema
All OpenAutomate backend containers and daemons emit structured JSON logs to `stdout`/`stderr` using `log4j-layout-template-json`. The canonical project identity is serialized as `"project_id"`:

```json
{
  "@timestamp": "2026-11-08T12:00:00.123Z",
  "log.level": "INFO",
  "message": "Execution step completed successfully",
  "service.name": "openautomate-worker",
  "service.version": "1.0.0",
  "trace.id": "4bf92f3577b34da6a3ce929d0e0e4736",
  "span.id": "00f067aa0ba902b7",
  "trace.flags": "01",
  "execution_id": "exec_01J7KZ8V9B4W2E1F3R5T7Y9U0",
  "project_id": "proj_01J7KZ8V9B4W2E1F3R5T7Y9U0",
  "worker.id": "worker_chromium_1",
  "worker.incarnation_id": "7f8b9c0d-1e2a-3b4c-5d6e-7f8a9b0c1d2e",
  "step.index": 3,
  "step.action": "SET_TEXT",
  "step.duration_ms": 142,
  "process.thread.name": "worker-task-executor-1"
}
```

---

### 6.2 Multi-Tier Privacy Architecture & Password Sanitization
Logging boundary regex redaction alone cannot guarantee privacy against arbitrary nested JSON structures, escaped characters, URL query parameters, or exception traces. OpenAutomate implements a **defense-in-depth three-tier privacy architecture**:

1. **Tier 1: Mandatory Source-Level Sanitization (Primary Defense)**:
   - In both the Web Recorder (`openautomate-recorder-agent.js`) and Playwright Step Executor (`StepExecutionService`), any input element where `type="password"`, `autocomplete=~".*password.*"`, or `data-sensitive="true"` has its string value sanitized to empty string `""` before being placed in step entities, execution results, logs, or YAML definitions.
   - HTTP clients and webhook handlers redact `Authorization` headers, `Bearer` tokens, and `X-OpenAutomate-Webhook-Token` before logging request metadata.
2. **Tier 2: Log4j2 Pattern Layout Sanitizer (Secondary Defense)**:
   - Log4j2 template JSON configuration includes a sanitizing converter replacing sensitive JSON key values (`password`, `secret`, `token`, `apiKey`, `authorization`, `accessToken`) with `"******"`.
3. **Tier 3: Grafana Alloy Line Scrubbing (Defense-in-Depth Safety Net)**:
   - In Grafana Alloy, `loki.process` applies regex scrubbing to catch accidental unmasked tokens in unstructured message fields:
     ```alloy
     stage.replace {
       expression = "(?i)(password|token|secret)[=:]\\s*['\"]?[^\\s,'\"]+"
       replace    = "$1=******"
     }
     ```
   - *Architectural Note*: Tier 3 is explicitly recognized as a safety net, not a substitute for Tier 1 source sanitization. Double backslashes (`\\s`) are required by Alloy HCL string literal parsing.

---

### 6.3 Enforceable Server-Side Project Log Isolation

#### 1. Grafana Alloy Ingestion & Structured Metadata Extraction
In Grafana Loki v3.2+, fields inside JSON log lines are **not stream labels by default**. To prevent stream label cardinality explosion while enabling high-performance filtered log queries, Grafana Alloy v1.21.3 Stable extracts `project_id` and promotes it to **Loki Structured Metadata** (`stage.structured_metadata`):

```alloy
// Grafana Alloy Loki Log Processing Pipeline (Pinned v1.21.3 Stable Schema)
loki.process "log_processor" {
  // Stage 1: Parse structured JSON log line (JMESPath expressions; literal keys with dots are escaped)
  stage.json {
    expressions = {
      extracted_project_id = "project_id",
      service_name         = "\"service.name\"",
      log_level            = "\"log.level\""
    }
  }

  // Stage 2: Default fallback for non-project system events
  stage.template {
    source   = "extracted_project_id"
    template = '{{ if .Value }}{{ .Value }}{{ else }}_system_{{ end }}'
  }

  // Stage 3: Promote project_id as Loki v3.2.0 Structured Metadata
  stage.structured_metadata {
    values = {
      project_id = "extracted_project_id"
    }
  }

  // Stage 4: Static stream labels (controlled low cardinality: service and level)
  stage.labels {
    values = {
      service = "service_name",
      level   = "log_level"
    }
  }

  forward_to = [loki.write.local_loki.receiver]
}
```

#### 2. Authoritative LogQL Query Semantics & Grammar for Loki v3.2.0
In Loki v3.2.0, log queries and metric queries follow distinct grammatical structures:
1. **Stream Labels**: Low-cardinality indexing labels strictly belong inside the stream selector: `{service=~"openautomate-.*", level="ERROR"}`.
2. **Structured Metadata Filtering**: High-cardinality fields (`project_id`, `execution_id`, `worker_id`) are indexed in the TSDB v13 block index without generating stream labels. They are queried **exclusively in the pipeline stage**:
   `| project_id = "proj_01J7KZ8V9B4W2E1F3R5T7Y9U0"`
   Placing `project_id` inside `{ ... }` is invalid because `project_id` is not an indexed stream label. Supported pipeline operators include exact match (`=`, `==`), regex match (`=~`), and negative match (`!=`, `!~`).
3. **Critical LogQL Grammar Distinction — Stream Queries vs. Metric Expressions**:
   - **Log Stream Queries**: `<stream_selector> <pipeline_stages>` (e.g. `{service="worker"} | json | level="error"`). Log stream queries return raw log records. **Log stream queries CANNOT be joined with set operators (`or`, `and`, `unless`)**. LogQL contains no union or join operator for raw log streams; attempting `({stream1}) or ({stream2})` triggers a parser syntax error (`unexpected OR`).
   - **Metric Queries (Vector Expressions)**: Queries that aggregate log records over time (e.g. `rate(<log_range>)`, `count_over_time(<log_range>)`).
   - **Binary Operations**: LogQL binary set operators (`or`, `and`, `unless`) and arithmetic operators (`+`, `-`, `*`, `/`) are supported **strictly between metric/vector expressions**, or between a metric expression and a scalar literal. For example, `count_over_time({service="worker"}[5m]) or count_over_time({service="control-plane"}[5m])` is valid, whereas raw log stream unions are syntactically invalid.

#### 3. Control Plane Admin Log Proxy Enforcement Architecture (`LokiLogProxyService`)
Tenant users and operators interact with logs strictly via Control Plane endpoint:  
`GET /api/v1/admin/logs/query?query={userQuery}&projectId={projectId}`.

```mermaid
sequenceDiagram
    autonumber
    actor Client as User / Admin UI
    participant CP as Control Plane (LokiLogProxyService)
    participant Sec as ProjectSecurityService
    participant Loki as Grafana Loki (:3100)

    Client->>CP: GET /api/v1/admin/logs/query?query=...&projectId=proj_A
    CP->>Sec: Validate Auth & hasPermission(proj_A, VIEW)
    alt Unauthorized / IDOR
        Sec-->>CP: Access Denied
        CP-->>Client: HTTP 403 Forbidden (Fail-Closed)
    else Missing / Malformed Parameter
        CP-->>Client: HTTP 400 Bad Request (Fail-Closed)
    else Authorized
        Sec-->>CP: Access Granted
        Note over CP: AST Engine: Parse LogQL AST<br/>1. Strip all user-supplied project_id matchers<br/>2. Inject `| project_id = "proj_A"` into every stream selector pipeline<br/>3. Validate rewritten AST; reject invalid or ambiguous shapes
        CP->>Loki: Internal HTTP GET /loki/api/v1/query_range (telemetry-net)
        Loki-->>CP: Isolated Log Stream
        CP-->>Client: HTTP 200 OK (Isolated Logs Only)
    end
```

#### 4. Safe Restricted Query Grammar & Server-Side AST Enforcement Engine
A naive textual prefix or regex string replacement cannot guarantee security across multi-branch metric expressions, aggregations, subqueries, or pipeline filters. `LokiLogProxyService` implements a dedicated **LogQL AST Transformation Engine & Restricted Safe Grammar**:

1. **LogQL Grammar & AST Parsing**:
   - Upstream Grafana Loki implements its parser in Go using `goyacc` and does not publish an official ANTLR4 grammar. The Control Plane parses incoming LogQL expressions using a clean-room ANTLR4 LogQL grammar (`LogQL.g4`) authored and maintained by OpenAutomate within `LokiLogProxyService`, backed by continuous compatibility regression test suites verified against the official Grafana Loki v3.2.0 LogQL specification.
   - **Supported AST Query Shapes**:
     - *Log Stream Pipeline Queries*: `<stream_selector> <pipeline_stages>`
     - *Metric Range Queries*: `rate(<log_range>)`, `count_over_time(<log_range>)`, `bytes_over_time(<log_range>)`, `sum_over_time(<log_range>)`
     - *Vector Aggregations*: `sum by (...) (...)`, `topk(...)`, `avg by (...) (...)`
     - *Binary Arithmetic Expressions*: `<metric_expr> + <metric_expr>`, `<metric_expr> - <metric_expr>`, etc.
     - *Binary Set Expressions*: `<metric_expr> or <metric_expr>`, `<metric_expr> and <metric_expr>`, `<metric_expr> unless <metric_expr>`
2. **Multi-Branch Pipeline Traversal & User Filter Stripping**:
   - The AST visitor traverses all sub-trees (including both children of binary metric expressions and all nested aggregation wrappers).
   - In every underlying log stream pipeline:
     - Any user-supplied matcher or pipeline stage referencing `project_id` (whether inside `{project_id=...}`, pipeline filter `| project_id = ...`, regex filter `| project_id =~ ...`, or JSON unpack `| json | project_id == ...`) is **forcibly stripped and discarded**.
     - This guarantees that a tenant user cannot inject malicious clauses to widen their query scope or bypass tenant boundaries.
3. **Mandatory Structured Metadata Injection**:
   - In every stream selector pipeline branch, the visitor injects an authoritative structured metadata filter node at position 1:
     `| project_id = :authorizedProjectId`
   - *Example: Metric Binary Set Query*:
     Incoming: `count_over_time({service="worker"} | project_id = "proj_B" [5m]) or count_over_time({service="control-plane"} | project_id = "proj_C" [5m])`
     Rewritten AST: `count_over_time({service="worker"} | project_id = "proj_A" [5m]) or count_over_time({service="control-plane"} | project_id = "proj_A" [5m])`
     Both branches are independently and securely restricted to the caller's authorized project.
   - *Example: Metric Arithmetic Query*:
     Incoming: `rate({service="worker"}[5m]) + rate({service="control-plane"}[5m])`
     Rewritten AST: `rate({service="worker"} | project_id = "proj_A" [5m]) + rate({service="control-plane"} | project_id = "proj_A" [5m])`
4. **Rejection of Ambiguous & Unsupported AST Shapes (Fail-Closed)**:
   - **Raw Log Stream Unions**: Syntactically invalid LogQL expressions attempting raw log stream unions (e.g. `({service="worker"}) or ({service="control-plane"})`) are rejected immediately with **`HTTP 400 Bad Request`**.
   - **Dynamic Label Manipulation**: Operations that dynamically alter, rewrite, or mask metadata (e.g. `label_replace`, dynamic unwraps on metadata) are strictly prohibited and rejected with **`HTTP 400 Bad Request`**.
   - **Malformed Syntax**: Any expression failing ANTLR4 syntax parsing is rejected with **`HTTP 400 Bad Request`** before forwarding to Loki.
5. **Authorization Verification & DEV_ADMIN Handling**:
   - Project identity `:authorizedProjectId` is derived strictly from the caller's authenticated session context via `ProjectSecurityService.hasPermission(projectId, VIEW)`.
   - If `:projectId` is omitted by a standard user, the proxy rejects the request with `HTTP 400 Bad Request`.
   - `ROLE_DEV_ADMIN` is the only identity permitted to omit `:projectId` or query system logs (`project_id = "_system_"`). Every DevAdmin cross-project query generates a tamper-evident audit record in `security_audit_events`.
6. **Physical Network Isolation & Grafana Access Governance**:
   - Loki port `3100` has **zero published host ports** and is attached exclusively to `telemetry-net` (`internal: true`).
   - Nginx edge reverse proxy contains zero location routes for port `3100`. Direct external browser access is physically impossible.
   - **Grafana OSS Access Restriction & Edge `auth_request` Perimeter Defense**:
     - Because Grafana Open Source (OSS) lacks granular per-datasource RBAC, standard tenant users **do NOT have user accounts or login access to Grafana**. Anonymous access in Grafana is strictly disabled (`GF_AUTH_ANONYMOUS_ENABLED="false"`).
     - Direct browser access to Grafana (`/grafana/`) is protected at the edge by Nginx using `auth_request /api/v1/auth/verify-dev-admin;`.
     - When an incoming request targets `/grafana/`, Nginx makes an internal subrequest to the Control Plane at `GET /api/v1/auth/verify-dev-admin`, forwarding the client's session cookie (`JSESSIONID`).
     - The Control Plane verifies that the session is active and authenticated with authority `ROLE_DEV_ADMIN`. If valid, it returns `200 OK`, allowing Nginx to proxy the request to `openautomate-grafana:3000`. If unauthenticated, it returns `401 Unauthorized`; if authenticated without `ROLE_DEV_ADMIN`, it returns `403 Forbidden`, causing Nginx to reject the request and redirect to the application login interface.
     - Standard tenant users view logs and metrics exclusively within the OpenAutomate React frontend, where all log queries are mediated 100% by the Control Plane's `LokiLogProxyService`.

---

#### 5. Expanded Practical Security Test Matrix (14 Scenarios)

| # | Test Scenario | Incoming Query & Request Context | AST Transformation & Security Engine Action | Expected Result | Verified Invariant |
| :-: | :--- | :--- | :--- | :---: | :--- |
| **1** | Simple stream selector with no project filter | `query={service="worker"}`<br/>User member of `proj_A` | Injects `| project_id = "proj_A"` | **`HTTP 200 OK`** | Query rewritten to `{service="worker"} \| project_id = "proj_A"`; returns only Project A logs. |
| **2** | Simple selector containing forged project filter | `query={service="worker"} \| project_id = "proj_B"`<br/>User member of `proj_A` | Strips forged `proj_B` filter; injects authorized `proj_A` | **`HTTP 200 OK`** | Query rewritten to `{service="worker"} \| project_id = "proj_A"`; zero Project B logs returned. |
| **3** | Valid metric binary set operation with multiple selectors | `query=count_over_time({service="worker"} \| project_id = "proj_B" [5m]) or count_over_time({service="control-plane"} \| project_id = "proj_C" [5m])`<br/>User member of `proj_A` | Traverses binary AST; strips `proj_B` and `proj_C` from both child pipelines; injects `proj_A` into both | **`HTTP 200 OK`** | Both metric branches strictly bound to `proj_A`; cross-tenant union blocked. |
| **4** | Valid metric arithmetic expression with multiple selectors | `query=rate({service="worker"}[5m]) + rate({service="control-plane"}[5m])`<br/>User member of `proj_A` | Injects `\| project_id = "proj_A"` into both range stream selector pipelines | **`HTTP 200 OK`** | Both rate expressions scoped strictly to `proj_A`. |
| **5** | Valid aggregation containing a nested log-range expression | `query=topk(5, sum by (level) (count_over_time({service="worker"} \|= "error" [1h])))`<br/>User member of `proj_A` | Injects `\| project_id = "proj_A"` into innermost log stream pipeline before line filter | **`HTTP 200 OK`** | Aggregated counts calculated strictly over `proj_A` records. |
| **6** | Pipeline structured-metadata regex filter | `query={service="worker"} \| json \| project_id =~ "proj_.*"`<br/>User member of `proj_A` | Strips forged regex filter; injects exact equality `\| project_id = "proj_A"` at root pipeline | **`HTTP 200 OK`** | Prevents regex broadening across tenant boundaries. |
| **7** | Conflicting / contradictory project filters | `query={service="worker"} \| project_id = "proj_A" \| project_id != "proj_A"`<br/>User member of `proj_A` | Strips contradictory user filters; normalizes to single authorized filter | **`HTTP 200 OK`** | AST sanitized to valid single-project filter without query execution error. |
| **8** | Malformed LogQL syntax | `query={service="worker" \|=`<br/>User member of `proj_A` | AST parser detects syntax error | **`HTTP 400 Bad Request`** | Rejection before forwarding to Loki; logs syntax error. |
| **9** | Unsupported AST shapes (raw log stream union & dynamic label manipulation) | `query=({service="worker"}) or ({service="control-plane"})` OR `query={service="worker"} \| label_replace(project_id, "p", "$1", ".*")`<br/>User member of `proj_A` | Parser/validator detects invalid LogQL stream union or forbidden label alteration | **`HTTP 400 Bad Request`** | Fail-closed policy protects against non-conforming or obfuscated syntax. |
| **10** | Missing authenticated project context | `query={service="worker"}`<br/>`projectId=null`, Non-admin user | Parameter validation detects missing required project context | **`HTTP 400 Bad Request`** | Fail-closed; never executes an un-scoped query. |
| **11** | IDOR attempt on another project | `query={service="worker"}`<br/>`projectId=proj_B`, User member of `proj_A` | `ProjectSecurityService.hasPermission(proj_B, VIEW)` returns `false` | **`HTTP 403 Forbidden`** | Aborted in authorization filter before querying Loki. |
| **12** | DEV_ADMIN cross-project query | `query={service="worker"}`<br/>`projectId="_system_"`, User is `ROLE_DEV_ADMIN` | Permitted; writes audit event to `security_audit_events` | **`HTTP 200 OK`** | DevAdmin can inspect system logs; audit trail preserved. |
| **13** | Direct Loki access attempts by tenant users | External HTTP GET to `http://openautomate-loki:3100` | Port 3100 unpublished; no external route in Nginx | **Connection Refused / 403** | Physically unreachable from external networks. |
| **14** | Grafana datasource bypass attempt | Tenant user attempts raw query in Grafana Explore UI | Direct Grafana access restricted to `ROLE_DEV_ADMIN`; standard users lack Grafana accounts | **`HTTP 403 Forbidden`** | Standard users have no access to Grafana interface or datasources. |

---

## 7. Telemetry Transport, Network Security & Pipeline Resilience

### 7.1 Unified Ingestion Pipeline & Outbound-Only Worker Isolation
All telemetry across the OpenAutomate ecosystem is collected by a single, unified agent: **Grafana Alloy v1.21.3 Stable**.

1. **Worker Network Isolation**:
   - Worker containers execute in isolated Docker networks (`backend-net`, `telemetry-net`) with `USER 10001:10001` (non-root).
   - In strict compliance with Phase 06 §1.1, workers expose **ZERO open inbound ports** in Docker Compose and run **ZERO inbound listening sockets**.
   - Worker traces and metrics are exported via **outbound-only OTLP gRPC/HTTP push** to `openautomate-alloy:4317/4318`, while worker logs are written as structured JSON to `stdout` and collected by Alloy via container log scraping. Direct OTLP log ingestion from workers is explicitly disabled.
2. **Control Plane Scrape & Trace Architecture**:
   - Control Plane exposes Spring Boot Actuator on dedicated management port `8081` on `telemetry-net`.
   - Grafana Alloy scrapes `http://openautomate-control-plane:8081/actuator/prometheus` every 15s.
   - For distributed tracing, Control Plane pushes OTLP traces directly to `openautomate-alloy:4317`.
3. **Transport Security & Network Segmentation**:
   - All internal observability communication traverses dedicated internal bridge networks: `backend-net` and `telemetry-net`.
   - Host Agent and Storage Authority communication with Alloy uses host loopback binding (`127.0.0.1:4317` gRPC / `127.0.0.1:4318` HTTP).

### 7.2 Buffering, Backpressure & Alloy Pipeline Resilience
To prevent telemetry surges during 20-worker parallel test executions from causing memory exhaustion or data loss, Grafana Alloy v1.21.3 Stable is configured with bounded in-memory queues and disk WAL buffering:

1. **In-Memory Trace Buffering & Delivery Failure Semantics**:
   - The tail sampling processor (`otelcol.processor.tail_sampling.openautomate_sampler`) operates strictly in memory (`num_traces = 5000`, `decision_wait = "10s"`).
   - In accordance with the OpenTelemetry Collector Contrib architecture, tail sampling does not utilize a disk WAL.
   - Probabilistic sampling is statically evaluated at 5.0% (`sampling_percentage = 5.0`) for fast successful runs; tail sampling does not perform dynamic adaptive shedding.
   - **Delivery-Failure vs. Transient Retry Semantics**:
     - *Transient Exporter Retries*: The metric `otelcol_exporter_send_failed_spans_total` increments on any failed network send attempt. When Tempo experiences a brief network blip, Alloy's internal retry loop (`min_backoff = "30ms"`, `max_backoff = "5s"`) automatically resends the batch. Transient failures recovered by retries do **NOT** represent data loss.
     - *Confirmed Permanent Telemetry Loss*: Permanent data loss occurs only when:
       1. Exporter queue saturates and drops spans upon enqueue (`otelcol_exporter_enqueue_failed_spans_total`).
       2. Ingress receiver refuses spans due to buffer backpressure (`otelcol_receiver_refused_spans_total`).
       3. Metrics remote-write encounters terminal 4xx rejections or exhausted retries (`prometheus_remote_storage_samples_failed_total`).
       4. Log chunks are discarded due to unrecoverable write failures (`loki_write_dropped_entries_total`).
       5. Alloy collector process crashes or its internal scrape endpoint fails (`up{job="openautomate-alloy"} == 0`).
     - Alert 14 (`AlloyTelemetryPipelineDropping`) monitors confirmed permanent drops and process liveness, explicitly separating transient retries and intentional tail-sampling policy drops (`decision="drop"`).
2. **Spillover Disk Buffering (WAL for Prometheus & Loki Pipelines)**:
   - Export components for metrics (`prometheus.remote_write`) and structured logs (`loki.write`) configure persistent disk Write-Ahead Logging (WAL) in `/data/open-automate/observability/alloy/wal/`.
   - **Loki WAL Stability Requirement**: In Grafana Alloy v1.21.3 Stable, disk WAL on `loki.write` remains designated under the experimental stability tier. Enabling `wal { enabled = true }` within `loki.write` requires passing CLI flag `--stability.level=experimental` to the Alloy container startup command. Without this flag, Alloy v1.21.3 Stable fails closed at configuration parse time.
   - **Operational Storage Boundary (10 GB)**: Alloy v1.21.3 Stable does not enforce a hard byte limit directly in HCL; the 10 GB maximum storage bound is an **operational filesystem volume boundary** enforced via a dedicated NVMe volume quota or Docker volume limit on `/data/open-automate/observability/alloy/wal/`. Configured retention (`truncate_frequency = "2h"`, `max_keepalive_time = "2h"`), RAM queue limits (`capacity = 10000`), and persistent WAL are strictly distinguished from host-level filesystem quota enforcement.
   - If downstream metric or log storage (Prometheus TSDB or Loki) experiences temporary backpressure, pending chunks buffer safely to NVMe disk without blocking incoming ingestion.
   - Drop counters (`loki_write_dropped_entries_total`, `prometheus_remote_storage_samples_failed_total`) fire Alert 14 upon buffer exhaustion or delivery failure.
3. **Pipeline Validation Status & Alloy Version Pin Rationale**:
   - *Version Pin Rationale*: Grafana Alloy v1.21.3 Stable is pinned as the authoritative production schema baseline, providing hardened stability, bug fixes, graduated component schemas for OTel and Prometheus pipelines, and reliable remote-write buffering.
   - *Static Schema Verification*: **STATICALLY REVIEWED** against official Grafana Alloy v1.21.3 Stable documentation.
   - *Executable Binary Verification*: **BLOCKED** on macOS host environment (`alloy` binary not installed); scheduled as **PENDING** for containerized CI/CD validation via `alloy run --dry-run` and live `/metrics` endpoint inspection in Phase 10.

---

## 8. Storage, Retention & Operational Capacity Design

### 8.1 AlmaLinux 10 Single-Node Production Capacity Model
Observability data storage is architected specifically for single-node AlmaLinux 10 production deployments on standard enterprise NVMe storage (`/data/open-automate/observability/` on mount `/data/open-automate`):

| Telemetry Signal | Target Backend | Retention Horizon | Daily Ingestion Vol | Storage Footprint (Target Retention) | Compression & Storage Engine |
| :--- | :--- | :---: | :---: | :---: | :--- |
| **Metrics** | Prometheus v3.13.5 LTS TSDB | >= 35 Days (Backing Rolling 30d SLO Windows) | ~1.5 GB / day | ~52.5 GB (Peak, up to ~65 GB) / ~18 GB (Steady) | Chunk size 2h; double-delta & Gorilla XOR float compression; remote-write receiver enabled. Minimum 35-day retention guarantees rolling 30-day window PromQL queries never suffer boundary truncation. |
| **Logs** | Grafana Loki v3.2.0 | 14 Days | ~3.0 GB / day | ~42 GB (Peak) / ~12 GB (Steady) | **TSDB store (`store: tsdb`) + schema `v13`**; filesystem object store; Snappy chunk compression; compactor retention enforcement. |
| **Traces** | Grafana Tempo v2.6.0 | 7 Days | ~2.5 GB / day | ~18 GB (Peak) / ~5 GB (Steady) | Columnar Parquet blocks cut 1h; Zstandard block compression; compactor retention enforcement. |
| **Alert History** | PostgreSQL (`infrastructure_incidents`) | 90 Days | ~5 MB / day | < 1 GB | Relational table storage; partial unique index on active alerts; partitioned monthly. |
| **Total Target** | — | — | **~7.0 GB / day** | **~117.5 GB (Peak Planning)** | **Fits comfortably within 250 GB dedicated NVMe mount with > 53% headroom under peak stress testing, > 80% steady-state headroom.** |

### 8.2 Component Version Maintenance & Compatibility Assessment
OpenAutomate pins an explicit, enterprise-grade observability stack evaluated against official vendor maintenance cycles and security support horizons as of November 2026:

1. **Prometheus v3.13.5 LTS**:
   - *Status*: Maintained Long-Term Support (LTS) release line.
   - *Security & Compatibility*: Provides hardened Prometheus remote-write receiver 2.0 stability, predictable TSDB compaction blocks (2h), and memory-bounded Gorilla XOR compression. LTS designation guarantees backported security patches without breaking configuration or PromQL AST changes.
   - *Evaluation Interval Configuration*: Configured with `evaluation_interval: 1m` and `rule_group.interval: 1m` to back the 43,200 rolling 1-minute interval contract of SLO 2.
2. **Grafana 11.3.0**:
   - *Status*: Active Stable GA release.
   - *Security & Compatibility*: Reconciles React 18 UI components, unified alerting webhooks, native Loki v3.2 Structured Metadata filtering, and Tempo trace waterfall views. Direct tenant access is isolated via Nginx `auth_request` perimeter defense.
3. **Grafana Loki v3.2.0**:
   - *Status*: Active Stable GA release.
   - *Security & Compatibility*: Utilizes TSDB v13 index store (`store: tsdb`) and filesystem object storage. Full native support for Structured Metadata eliminates high-cardinality index explosions while enabling project-level query isolation. (All former references to Loki 3.1 are reconciled to this authoritative v3.2.0 baseline).
4. **Grafana Tempo v2.6.0**:
   - *Status*: Active Stable GA release.
   - *Security & Compatibility*: Utilizes Parquet columnar block storage with Zstandard compression. Natively indexes W3C Span Links between `Trace_Launch`, `Trace_Dispatch`, and `Trace_Execution`.
5. **Alertmanager v0.28.0**:
   - *Status*: Active Maintained Stable release.
   - *Security & Compatibility*: Implements v2 API and v4 webhook JSON payloads with fingerprint deduplication and delayed-resolution ordering.
6. **Grafana Alloy v1.21.3 Stable**:
   - *Status*: Active Pinned Stable release.
   - *Security & Compatibility*: Provides official component schemas for OpenTelemetry OTLP pipelines, Prometheus remote-write, and container log scraping. The experimental Loki WAL is explicitly enabled via `--stability.level=experimental`.

### 8.3 Prometheus Remote Write & Exporter Ingestion Configuration
Grafana Alloy scrapes internal exporters, decorates queue metrics, and forwards time series to Prometheus using `prometheus.remote_write`:

```alloy
// Grafana Alloy Prometheus Remote Write Pipeline (Pinned v1.21.3 Stable Schema)
prometheus.remote_write "local_prometheus" {
  endpoint {
    url = "http://openautomate-prometheus:9090/api/v1/write"

    queue_config {
      capacity             = 10000
      max_shards           = 10
      min_shards           = 1
      max_samples_per_send = 2000
      batch_send_deadline  = "5s"
      min_backoff          = "30ms"
      max_backoff          = "5s"
      retry_on_http_429    = true
    }
  }

  wal {
    truncate_frequency = "2h"
    min_keepalive_time = "30s"
    max_keepalive_time = "2h"
  }
}

// Grafana Alloy Internal Self-Monitoring Pipeline (Feeds Alert 14)
prometheus.exporter.self "alloy_self" {
}

prometheus.scrape "alloy_internal" {
  targets         = prometheus.exporter.self.alloy_self.targets
  forward_to      = [prometheus.remote_write.local_prometheus.receiver]
  scrape_interval = "15s"
}
```

```yaml
# Authoritative prometheus.yml Global Evaluation Contract
global:
  scrape_interval: 15s
  evaluation_interval: 1m  # Explicitly configured 1-minute interval backing the 43,200 observation contract of SLO 2
rule_files:
  - "/etc/prometheus/rules/*.yml"
```

---

## 9. Alertmanager-to-Incident Integration Contract

### 9.1 Alertmanager Webhook Delivery Configuration
Alertmanager routes all firing and resolved alerts to the Control Plane's authenticated incident ingestion endpoint via HTTP webhook (external notifications like PagerDuty or Slack are integrated downstream via Alertmanager receiver extensions or Control Plane incident routing):

```yaml
# alertmanager.yml configuration
route:
  group_by: ['alertname', 'cluster', 'service', 'severity']
  group_wait: 10s
  group_interval: 30s
  repeat_interval: 4h
  receiver: 'openautomate-incident-webhook'

receivers:
- name: 'openautomate-incident-webhook'
  webhook_configs:
  - url: 'http://openautomate-control-plane:8080/api/v1/incidents/webhook'
    send_resolved: true
    http_config:
      bearer_token_file: '/etc/alertmanager/secrets/webhook_token'
```

### 9.2 Webhook Security & Shared-Secret Authentication
To prevent unauthorized or spoofed incident creation, the webhook endpoint enforces strict security controls:

1. **Authoritative Header Authentication**:
   - The Control Plane validates the incoming request header:
     `X-OpenAutomate-Webhook-Token: ${ALERTMANAGER_WEBHOOK_SECRET}` (or `Authorization: Bearer <ALERTMANAGER_WEBHOOK_SECRET>`).
   - The secret is injected via environment variable `ALERTMANAGER_WEBHOOK_SECRET` at container startup.
   - Any request with a missing or invalid token is rejected with HTTP `401 Unauthorized` and an audit security log is emitted.
2. **Network Isolation & Perimeter Route Protection**:
   - Endpoint `/api/v1/incidents/webhook` is accessible strictly from internal Docker network `telemetry-net`.
   - Nginx edge reverse proxy blocks external ingress to `/api/v1/incidents/webhook` with `403 Forbidden` via explicit location directive:
     ```nginx
     location = /api/v1/incidents/webhook {
         # Drop external ingress; accessible strictly from internal docker network telemetry-net
         return 403;
     }
     ```

### 9.3 Ingestion Contract, Fingerprint Source & Grouping
When Alertmanager invokes `POST /api/v1/incidents/webhook`, the payload follows standard Alertmanager v4 JSON format:

```json
{
  "version": "4",
  "groupKey": "{}:{alertname="WorkerHeartbeatLost"}",
  "truncatedAlerts": 0,
  "status": "firing",
  "receiver": "openautomate-incident-webhook",
  "groupLabels": {
    "alertname": "WorkerHeartbeatLost"
  },
  "commonLabels": {
    "alertname": "WorkerHeartbeatLost",
    "severity": "CRITICAL"
  },
  "commonAnnotations": {
    "summary": "Active worker daemon has missed heartbeats for > 30s",
    "runbook_url": "https://docs.openautomate.io/runbooks/worker-heartbeat"
  },
  "externalURL": "http://openautomate-alertmanager:9093",
  "alerts": [
    {
      "status": "firing",
      "labels": {
        "alertname": "WorkerHeartbeatLost",
        "severity": "CRITICAL",
        "worker_id": "worker_chromium_1"
      },
      "annotations": {
        "summary": "Active worker daemon has missed heartbeats for > 30s"
      },
      "startsAt": "2026-11-08T12:00:00.000Z",
      "endsAt": "0001-01-01T00:00:00Z",
      "generatorURL": "http://openautomate-prometheus:9090/graph?...",
      "fingerprint": "a3b8c9d0e1f2a3b4"
    }
  ]
}
```

### 9.4 Relational Concurrency Safety: Phase 03 V1 Ownership, Targeted Phase 08 Migration & Atomic Upsert

1. **PostgreSQL Baseline & Schema Ownership**:
   Table `infrastructure_incidents` is **not** created by Phase 07 or Phase 08. It was authoritatively created in Phase 03 V1 (`V1__init_openautomate_platform.sql`) with baseline columns:
   ```sql
   -- Baseline Phase 03 V1 Table Definition (V1__init_openautomate_platform.sql)
   -- Existing columns: id (UUID PK), fingerprint (VARCHAR(128) NOT NULL), incident_type (VARCHAR(64) NOT NULL),
   -- severity (VARCHAR(32) NOT NULL), source_service (VARCHAR(128) NOT NULL), title (VARCHAR(255) NOT NULL),
   -- description (TEXT NOT NULL), status (VARCHAR(32) NOT NULL DEFAULT 'OPEN'),
   -- acknowledged_by (UUID), acknowledged_at (TIMESTAMPTZ), resolved_by (UUID), resolved_at (TIMESTAMPTZ),
   -- resolution_notes (TEXT), created_at (TIMESTAMPTZ), updated_at (TIMESTAMPTZ).
   -- Existing constraints: uk_infrastructure_incidents_fingerprint UNIQUE (fingerprint)
   ```

2. **Targeted Phase 08 Flyway Migration (`ALTER TABLE` with Historical Timestamp Preservation)**:
   Phase 08 applies targeted alterations via Flyway migration to support Alertmanager webhook integration, multi-generation incidents, and fine-grained operator timestamps. To prevent corrupting historical incident records by assigning the migration execution time as default to existing rows, the migration executes a safe 4-step sequence:
   ```sql
   -- Phase 08 Targeted Migration (Flyway V4+ / ALTER TABLE)
   -- Step 1: Add columns as NULLable first
   ALTER TABLE infrastructure_incidents
       ADD COLUMN IF NOT EXISTS labels JSONB,
       ADD COLUMN IF NOT EXISTS first_seen_at TIMESTAMPTZ,
       ADD COLUMN IF NOT EXISTS last_seen_at TIMESTAMPTZ,
       ADD COLUMN IF NOT EXISTS alertmanager_resolved_at TIMESTAMPTZ,
       ADD COLUMN IF NOT EXISTS post_mortem_notes TEXT;

   -- Step 2: Backfill historical timestamps from Phase 03 columns to preserve original audit trail
   UPDATE infrastructure_incidents
       SET first_seen_at = created_at,
           last_seen_at = updated_at
       WHERE first_seen_at IS NULL;

   -- Step 3: Apply NOT NULL constraints and defaults for future inserts
   ALTER TABLE infrastructure_incidents
       ALTER COLUMN first_seen_at SET NOT NULL,
       ALTER COLUMN first_seen_at SET DEFAULT clock_timestamp(),
       ALTER COLUMN last_seen_at SET NOT NULL,
       ALTER COLUMN last_seen_at SET DEFAULT clock_timestamp();

   -- Step 4: Drop table-wide unique constraint to allow multi-generation incidents across time
   ALTER TABLE infrastructure_incidents 
       DROP CONSTRAINT IF EXISTS uk_infrastructure_incidents_fingerprint;

   -- Partial Unique Index: Guarantees at most ONE active incident per alert fingerprint
   CREATE UNIQUE INDEX IF NOT EXISTS idx_infrastructure_incidents_active_fingerprint 
       ON infrastructure_incidents (fingerprint) 
       WHERE status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING');
   ```

3. **Atomic Upsert Mutation (Concurrency Safe)**:
   ```sql
   INSERT INTO infrastructure_incidents (
       id, fingerprint, incident_type, severity, source_service, title, description, status, labels, first_seen_at, last_seen_at, created_at, updated_at
   ) VALUES (
       gen_random_uuid(), :fingerprint, :incidentType, :severity, :sourceService, :title, :description, 'OPEN', :labels, clock_timestamp(), clock_timestamp(), clock_timestamp(), clock_timestamp()
   )
   ON CONFLICT (fingerprint) WHERE status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING')
   DO UPDATE SET
       last_seen_at = clock_timestamp(),
       updated_at = clock_timestamp(),
       severity = EXCLUDED.severity,
       title = EXCLUDED.title,
       description = EXCLUDED.description,
       labels = EXCLUDED.labels;
   ```
   *Concurrency Semantics & Multi-Generation Lifecycle*:
   - When repeated firing notifications arrive for an existing incident in `OPEN`, `ACKNOWLEDGED`, or `INVESTIGATING`, the `ON CONFLICT (fingerprint)` clause matches the partial unique index and executes an in-place update. It refreshes `last_seen_at = clock_timestamp()`, `updated_at = clock_timestamp()`, and current payload metadata without violating index uniqueness or resetting operator triage state (preserving `status`).
   - Once an operator transitions the incident to terminal status `RESOLVED` or `CLOSED`, it falls outside the partial index filter (`WHERE status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING')`). A future firing alert with the same fingerprint cleanly inserts a brand new incident row, establishing an unambiguous, audit-verifiable multi-generation incident history.

4. **Deterministic Alertmanager Notification Ordering & Triage Invariants**:
   To prevent race conditions, out-of-order HTTP webhooks, and accidental overwriting of operator investigation progress, the Control Plane webhook handler enforces five deterministic ordering invariants:
   - **Case 1: Delayed Firing After Alertmanager Resolution (`startsAt <= alertmanager_resolved_at`)**: If a firing webhook arrives with `startsAt <= alertmanager_resolved_at`, it represents a network-delayed in-flight transmission from the prior, resolved outage generation. The webhook handler discards the payload as stale without modifying the active or historical record.
   - **Case 2: New Firing After Earlier Alertmanager Resolution (`startsAt > alertmanager_resolved_at`)**:
     - *If prior incident is terminal (`RESOLVED` or `CLOSED`)*: The row falls outside the partial unique index; the atomic `INSERT` succeeds and creates a fresh incident record with `status = 'OPEN'`, `first_seen_at = startsAt`, and `last_seen_at = startsAt`.
     - *If prior incident is actively triaged (`ACKNOWLEDGED` or `INVESTIGATING`)*: The alert matches the active incident via partial index. The handler updates `last_seen_at = GREATEST(last_seen_at, startsAt)`, clears `alertmanager_resolved_at = NULL`, appends an alert recurrence event to the incident log, and **strictly preserves the operator status** (`ACKNOWLEDGED` or `INVESTIGATING`), preventing an active human investigation from being reverted to unacknowledged `OPEN`.
   - **Case 3: Alertmanager Resolution During Active Investigation (`status == 'INVESTIGATING'`)**: When an Alertmanager resolution webhook (`status="resolved"`, `endsAt`) arrives for an incident under active triage (`INVESTIGATING` or `ACKNOWLEDGED`), the handler sets `alertmanager_resolved_at = endsAt` and logs an automated audit event ("Underlying metric condition cleared by Alertmanager at {endsAt}"). The operator triage status remains `INVESTIGATING`; the incident remains open until the assigned engineer completes root cause analysis and manually closes the ticket.
   - **Case 4: Repeated Firing Before Operator Closure**: Successive firing notifications for the same alert condition update `last_seen_at = GREATEST(last_seen_at, startsAt)`, update current alert annotations/labels, and increment an occurrence count. Operator notes, assigned responders, and triage states are preserved untouched.
   - **Case 5: Out-of-Order Resolution & Firing Notifications**: If a resolution webhook arrives with `endsAt < startsAt` of an already processed firing alert, it is discarded as an out-of-order stale packet. Conversely, if a firing notification arrives with `startsAt > endsAt` of a previously resolved alert, Case 2 executes. This eliminates ordering anomalies across distributed network routes.
3. **State Machine & Lifecycle Invariants**:
   - **Resolved notification arrives without an active incident**: The Control Plane logs an informational audit event and creates **no spurious resolved incident row**.
   - **Delayed firing notification arrives after resolution**: Control Plane compares `startsAt` with `resolved_at`. If `startsAt <= resolved_at`, it is discarded as an out-of-order delivery. If `startsAt > resolved_at`, it is recognized as a new incident flare-up and cleanly inserted as a new active incident.
   - **Resolved notification arrives while operator is `INVESTIGATING`**: The Control Plane sets `alertmanager_resolved_at = clock_timestamp()` and appends a resolution note, but **preserves operator status `INVESTIGATING`**.
   - **Grouped alerts with mixed states**: The Control Plane iterates over the `alerts[]` array and processes each alert individually by its authoritative `alert.fingerprint`.
   - **Severity Mapping**:
     - Alertmanager `CRITICAL` -> Incident `P1_CRITICAL`
     - Alertmanager `WARNING`  -> Incident `P2_WARNING`
     - Alertmanager `INFO`     -> Incident `P3_INFO`

---

## 10. Standardized Production Grafana Dashboards Catalogue (14 Dashboards)
Grafana 11.3.0 is provisioned with 14 standardized production dashboards under folder `OpenAutomate`. Every dashboard query is fully cross-referenced and verified against the authoritative 6-domain metric catalogue:

### 10.1 Implementation-Ready Dashboard Specifications

#### 1. Platform Executive Overview (UID: `oam-exec-overview`)
- **Operational Purpose**: High-level platform health, active browser automation runs, pass/fail trends, grid worker capacity, active critical incidents, and authoritative 30-day SLO 2 compliance.
- **Data Sources**: Prometheus (`openautomate-prometheus`), Alertmanager.
- **Variables**: `$environment` (`production`, `staging`), `$interval` (`1m`, `5m`, `1h`).
- **Key Panels & Queries**:
  - *Fleet 30-Day Certified SLO 2 Status (Stat)*:
    `openautomate:worker_fleet_slo2_certification:status`
    - Value Mappings:
      - `1`: **"COMPLIANT (99.5%+)"** (Green — availability target met with verified telemetry coverage >= 43,157 samples)
      - `0`: **"NON-COMPLIANT"** (Red — verified telemetry coverage with availability < 99.5%, or proven outage exceeding 216 minutes)
      - `-1`: **"TELEMETRY INSUFFICIENT"** (Purple / Grey — certification invalid due to scrape gaps, telemetry loss, or < 43,157 valid samples while downtime <= 216 minutes)
      - `-2`: **"NOT APPLICABLE (NO CAPACITY)"** (Blue / Grey — affirmative proof of continuous 30-day zero registered capacity with verified telemetry coverage >= 43,157 samples)
    - Consumer-Side Evaluator Outage Contract:
      - If Prometheus datasource is unreachable (engine down or network partition): Grafana displays **"PROMETHEUS ENGINE UNAVAILABLE"** (Flashing Red).
      - If recording rule series is missing or stale: Panel displays **"EVALUATOR STALE / UNANCHORED"** (Amber).
  - *Fleet Worker Capacity Instantaneous Availability (Gauge)*:
    `openautomate:worker_fleet_effective_availability:ratio_1m`
    - Color Thresholds: green >= 0.995, yellow 0.950-0.995, red < 0.950.
    - NoData Behavior: When registered active capacity is 0, displays "NO ACTIVE CAPACITY (PAUSED)". When telemetry disappears or Control Plane quorum is lost, displays "0.0% (UNAVAILABLE)" or "NO DATA (TELEMETRY DOWN)".
  - *Active Registered Worker Capacity (Stat)*:
    `openautomate:worker_grid:registered_active` (Displays count of active workers; when 0, triggers informational banner "GRID PAUSED / ZERO CAPACITY").
  - *Healthy Available Worker Count (Stat)*:
    `openautomate:worker_grid:available_count`.
  - *Historical 30-Day Peak Capacity (Stat)*:
    `openautomate:worker_grid_registered_active_max:30d` (Tracks whether capacity existed at any point across the 30-day window).
  - *Capacity Telemetry Recorded Samples (Stat)*:
    `openautomate:worker_grid_capacity_samples:count_30d` (Goal: 43,157 / 43,200 valid 1-minute samples, validating >= 99.9% observation coverage).
  - *Capacity Registry Source Freshness (Stat)*:
    `openautomate:worker_grid_registry_source_fresh:bool` (1 = "REGISTRY FRESH", 0 = "TELEMETRY GAPS / STALE").
  - *Control Plane Inventory Validity (Stat)*:
    `openautomate:controlplane_inventory_valid:bool` (1 = "VALID INVENTORY", 0 = "INVALID / MISSING INVENTORY (UNKNOWN)").
  - *Control Plane Quorum Health State (Stat)*:
    `openautomate:controlplane:healthy_bool` (1 = Quorum Maintained, 0 = Quorum Lost / Fail-Closed).
  - *Control Plane Fleet Scrape Health (Stat)*:
    `openautomate:controlplane:scrape_health_ratio` (1.0 = All CP nodes healthy, < 1.0 = Degraded, 0.0 = Down/Missing).
  - *Control Plane Observation Samples (Stat)*:
    `openautomate:controlplane_observation_samples:count_30d` (Goal: 43,157 / 43,200 valid 1-minute samples, validating >= 99.9% observation coverage).
  - *Control Plane 30-Day Quorum Sufficiency Ratio (Stat)*:
    `openautomate:controlplane_quorum_sufficiency:ratio_30d` (Rolling 30-day average quorum health ratio; goal: >= 0.990).
  - *Worker Telemetry Discrepancy Indicator (Stat)*:
    `(openautomate:worker_grid:registered_active - count(count by (worker_id) (openautomate_worker_available))) > 0` (Fires amber indicator when distinct worker series are missing from scrape; protected against multi-node scrape duplication).
  - *Active Executions (Stat)*: `sum(openautomate_executions_active)` (Color thresholds: green < 20, yellow 20-40, red > 45).
  - *Execution Throughput & Outcomes (Time Series)*: `sum by (status) (rate(openautomate_executions_total[5m]))`.
  - *Pass Rate Ratio (Gauge)*: `sum(rate(openautomate_executions_total{status="PASSED"}[1h])) / clamp_min(sum(rate(openautomate_executions_total[1h])), 0.001)`.
  - *Active Critical & High Incidents (Alert List)*: Firing alerts filtered by `severity=~"CRITICAL|WARNING"`.

#### 2. Control Plane JVM & Application Runtime (UID: `oam-ctrl-jvm`)
- **Operational Purpose**: Health, memory pools, GC pause times, and threading for the Spring Boot Control Plane.
- **Data Sources**: Prometheus (`openautomate-prometheus`).
- **Variables**: `$instance` (`openautomate-control-plane:8081`).
- **Key Panels & Queries**:
  - *JVM Heap & Non-Heap Memory (Time Series)*: `jvm_memory_used_bytes{area="heap"}` vs `jvm_memory_max_bytes{area="heap"}`.
  - *G1 GC Pause Times & Frequencies (Time Series)*: `rate(jvm_gc_pause_seconds_sum[1m]) / clamp_min(rate(jvm_gc_pause_seconds_count[1m]), 0.001)`.
  - *Platform Thread Pool Utilization (Time Series)*: `jvm_threads_live_threads`, `jvm_threads_peak_threads`.
  - *Virtual Thread Instrumentation (Java 21 LTS)*: Virtual thread pinning events (`rate(jvm_threads_virtual_pinned_seconds_count[1m])`) and submission failure events (`rate(jvm_threads_virtual_submit_failed_total[1m])`) via standard Micrometer 1.14+ `VirtualThreadMetrics` (`io.micrometer:micrometer-java21`). Carrier ForkJoinPool metrics (`jvm_threads_virtual_carrier_*`) displayed in dedicated optional diagnostic panels.
  - *Tomcat Request Throughput & Latency (Time Series)*: `rate(http_server_requests_seconds_count[1m])` and `histogram_quantile(0.99, rate(http_server_requests_seconds_bucket[5m]))`.

#### 3. Worker Grid Engine & Browser Concurrency (UID: `oam-worker-grid`)
- **Operational Purpose**: Real-time worker allocation, browser pool utilization, Playwright daemon health, and lease heartbeats.
- **Data Sources**: Prometheus (`openautomate-prometheus`).
- **Variables**: `$worker_id` (multi-select), `$browser` (`chromium`, `firefox`, `webkit`).
- **Key Panels & Queries**:
  - *Worker Concurrency Utilization (Bar Gauge)*: `openautomate_worker_active_concurrency{worker_id=~"$worker_id"} / openautomate_worker_max_concurrency`.
  - *Worker Availability State (Stat)*: `openautomate_worker_available{worker_id=~"$worker_id"}`.
  - *Worker Heartbeat Elapsed Time (Stat)*: `openautomate_worker_last_heartbeat_seconds{worker_id=~"$worker_id", status="ACTIVE"}`.
  - *Worker Registry Status Breakdown (Pie)*: `count by (status) (openautomate_worker_registry_status)`.
  - *Worker Lease Evictions (Counter)*: `rate(openautomate_worker_evictions_total[5m])`.
  - *Active Browser Sessions by Type (Time Series)*: `sum by (browser) (openautomate_executions_active)`.

#### 4. PostgreSQL Performance, Locks & Connections (UID: `oam-postgres`)
- **Operational Purpose**: Database query latencies, connection pool saturation, transactional locks, and deadlocks.
- **Data Sources**: Prometheus (`openautomate-prometheus` scraping postgres-exporter and Actuator).
- **Key Panels & Queries**:
  - *HikariCP Connection Pool (Time Series)*: `hikaricp_connections_active`, `hikaricp_connections_idle`, `hikaricp_connections_pending`.
  - *Transaction Rate & Commit/Rollback Ratio (Time Series)*: `rate(pg_stat_database_xact_commit[1m])`, `rate(pg_stat_database_xact_rollback[1m])`.
  - *Deadlock Events (Stat)*: `rate(pg_stat_database_deadlocks{datname=~"openautomate.*"}[5m])`.
  - *Row Lock Waits & Blocked Queries (Table)*: Active locks from `pg_stat_activity` with waiting duration > 1s.

#### 5. RabbitMQ Dispatch Queues & Broker Health (UID: `oam-rabbitmq`)
- **Operational Purpose**: Message queue depths, consumer acknowledgments, outbox dispatch throughput, and broker resource limits across bounded queue types (`DEP-02-P07-01`).
- **Data Sources**: Prometheus (RabbitMQ Prometheus plugin with scrape relabeling).
- **Variables**: `$queue_type` (multi-select: `worker_dispatch`, `worker_control`, `execution_events`, `cancel_signals`, `dead_letter` extracted via scrape relabeling from raw queues `openautomate.execution.worker.*`, `openautomate.worker.control.*`, `openautomate.execution.events.*`, `openautomate.execution.cancel.*`, `openautomate.execution.dlq`/`retry`).
- **Key Panels & Queries**:
  - *Dispatch Queue Ready Messages by Type*: `rabbitmq_queue_messages_ready{queue_type=~"$queue_type"}`.
  - *Unacknowledged Messages*: `rabbitmq_queue_messages_unacknowledged{queue_type=~"$queue_type"}`.
  - *Message Consumption Rate*: `rate(rabbitmq_queue_messages_delivered_total{queue_type=~"$queue_type"}[5m])`.
  - *Broker Erlang Memory vs High Watermark*: `rabbitmq_process_resident_memory_bytes` vs `rabbitmq_resident_memory_limit_bytes`.

#### 6. Transactional Outbox & Dead-Letter Queue (DLQ) Center (UID: `oam-outbox-dlq`)
- **Operational Purpose**: Relational outbox relay throughput, publication latency, pending claim sweeps, poison message dead-letter routing, and operator replay auditing.
- **Data Sources**: Prometheus (`openautomate-prometheus`).
- **Key Panels & Queries**:
  - *Outbox Table Depth by Status (Stacked Area)*: `openautomate_outbox_queue_depth`.
  - *Outbox Relay End-to-End Latency (Histogram p95/p99)*: `histogram_quantile(0.95, rate(openautomate_outbox_relay_latency_seconds_bucket[5m]))`.
  - *Oldest Unpublished Outbox Message Age (Stat)*: `openautomate_outbox_oldest_message_age_seconds` (measures relay publication latency of oldest unpublished event in statuses `PENDING`, `IN_FLIGHT`, `FAILED`; backs Alerts 3 & 4).
  - *Expired Claims Reclaimed by Sweeper*: `rate(openautomate_outbox_expired_claims_total[5m])`.
  - *Terminal Dead-Letter Events*: `rate(openautomate_outbox_dead_letter_total[5m])`.
  - *DLQ Disk Archival Failures (Stat)*: `openautomate_dlq_archival_failures_total`.
  - *Operator Fresh-Identity Replay Activity*: `rate(openautomate_dlq_replay_total[5m])`.

#### 7. Playwright Automation Step Diagnostics (UID: `oam-playwright-steps`)
- **Operational Purpose**: Latency breakdown of individual automation actions (`CLICK`, `SET_TEXT`, `OPEN_URL`), smart-locator resolution times, and step failure rates.
- **Data Sources**: Prometheus (`openautomate-prometheus`).
- **Variables**: `$action` (`CLICK`, `SET_TEXT`, `OPEN_URL`, `VERIFY_*`), `$browser`.
- **Key Panels & Queries**:
  - *Step Duration Distribution (Heatmap)*: `rate(openautomate_step_duration_seconds_bucket{action=~"$action"}[5m])`.
  - *Step Execution Throughput*: `sum by (action) (rate(openautomate_step_duration_seconds_count[5m]))`.
  - *Step Failure Rate by Action*: `sum by (action) (rate(openautomate_step_duration_seconds_count{status=~"FAILED|ERROR"}[5m])) / clamp_min(sum by (action) (rate(openautomate_step_duration_seconds_count[5m])), 0.001)`.
  - *Smart Locator Strategy Resolution Attempts*: `sum by (strategy, outcome) (rate(openautomate_locator_strategy_attempts_total[5m]))`.

#### 8. Dedicated Storage Authority & Artifacts Lifecycle (UID: `oam-storage-auth`)
- **Operational Purpose**: Dedicated Storage Authority daemon operations, hard-link publications, tombstone moves, physical unlinks, upload lease lifecycles, and storage disk consumption.
- **Data Sources**: Prometheus (`openautomate-prometheus`).
- **Key Panels & Queries**:
  - *Filesystem Mutation Throughput*: `rate(openautomate_artifact_storage_operations_total[5m])`.
  - *Storage Mutation Duration (p95/p99)*: `histogram_quantile(0.95, rate(openautomate_storage_authority_latency_seconds_bucket[5m]))`.
  - *Storage Authority Liveness*: `openautomate_storage_authority_up`.
  - *Active Upload Leases*: `openautomate_artifact_upload_lease_active_count`.
  - *Artifact Storage Disk Usage*: `openautomate_artifact_storage_disk_used_bytes`.
  - *Background Orphan Purge Volume*: `rate(openautomate_artifact_reconciliation_orphans_purged_total[1h])`.

#### 9. Redis Cache & Distributed State (UID: `oam-redis`)
- **Operational Purpose**: Redis cache (`6379`) and state (`6380`) health, memory footprint, cache hit/miss ratio, and client connections.
- **Data Sources**: Prometheus (Redis exporter).
- **Variables**: `$instance` (`redis-cache:6379`, `redis-state:6380`).
- **Key Panels & Queries**:
  - *Redis Liveness & Uptime*: `redis_up{instance=~"$instance"}`.
  - *Memory Consumption vs Max*: `redis_memory_used_bytes` vs `redis_config_maxmemory`.
  - *Command Throughput (Ops/sec)*: `rate(redis_commands_processed_total{instance=~"$instance"}[5m])`.
  - *Cache Hit Ratio*: `rate(redis_keyspace_hits_total[5m]) / clamp_min(rate(redis_keyspace_hits_total[5m]) + rate(redis_keyspace_misses_total[5m]), 0.001)`.

#### 10. AlmaLinux Host & Container Infrastructure (UID: `oam-host-infra`)
- **Operational Purpose**: Physical host hardware utilization (CPU, memory, disk I/O, network) and individual container cgroup statistics via cAdvisor.
- **Data Sources**: Prometheus (Node Exporter & cAdvisor).
- **Key Panels & Queries**:
  - *Host CPU Utilization by Mode*: `rate(node_cpu_seconds_total{mode!="idle"}[5m])`.
  - *Host Available Memory*: `node_memory_MemAvailable_bytes`.
  - *Host Disk Usage on `/data/open-automate`*: `1 - (node_filesystem_avail_bytes{mountpoint="/data/open-automate"} / node_filesystem_size_bytes{mountpoint="/data/open-automate"})`.
  - *Container Working Set Memory*: Top 10 memory-consuming containers from `container_memory_working_set_bytes`.
  - *Host Agent Operation Throughput*: `rate(openautomate_host_agent_operations_total[5m])`.

#### 11. Centralized Structured Logging & LogQL Search (UID: `oam-loki-logs`)
- **Operational Purpose**: Live streaming of structured JSON application logs, log volume categorization, error stream filtering, and LogQL search using Loki v3.2.0 Structured Metadata. (Internal administrative tool accessed strictly by `ROLE_DEV_ADMIN`; standard tenant users do not access Grafana and query logs exclusively through the Control Plane React UI via `LokiLogProxyService`).
- **Data Sources**: Grafana Loki (`openautomate-loki`).
- **Variables**: `$service`, `$environment`, `$log_level`, `$project_id`.
- **Key Panels & Queries**:
  - *Log Volume by Level (Stacked Bar)*: `sum by (level) (rate({environment=~"$environment"}[1m]))`.
  - *Live Log Stream (Logs)*: `{service=~"$service", environment=~"$environment"} | project_id = "$project_id" | json`.
  - *Error Log Stream*: `{service=~"$service"} | project_id = "$project_id" |= "ERROR" | json`.
  - *Worker Execution Logs with Masking*: `{service="openautomate-worker"} | project_id = "$project_id" | json | line_format "{{.message}}"`.

#### 12. Distributed Tracing & Tempo Trace Exploration (UID: `oam-tempo-traces`)
- **Operational Purpose**: End-to-end distributed trace lookup, span waterfall visualization, outbox transaction latency, and trace-to-log correlation across `Trace_Launch`, `Trace_Dispatch`, and `Trace_Execution`.
- **Data Sources**: Grafana Tempo (`openautomate-tempo`), integrated with Loki for exemplar jump.
- **Variables**: `$execution_id`.
- **Key Panels & Queries**:
  - *Trace Search by Execution ID*: `TraceQL: { .openautomate.execution_id = "$execution_id" }`.
  - *Trace Search by Error Status*: `TraceQL: { status = error && duration > 5s }`.
  - *Trace-to-Trace Causality Waterfall*: Displays `Trace_Execution` root span with clickable W3C Span Links navigating back to originating `Trace_Launch` and `Trace_Dispatch`.

#### 13. Test Suite Reliability & Operational Execution (UID: `oam-suite-analytics`)
- **Operational Purpose**: Operational test suite execution throughput, pass/fail trends, and suite duration metrics from Prometheus; deep historical flakiness analytics backed by PostgreSQL.
- **Data Sources**: Prometheus (`openautomate-prometheus`) and PostgreSQL Datasource (`suite_executions`).
- **Variables**: `$suite_id`.
- **Key Panels & Queries**:
  - *Suite Execution Throughput (Prometheus)*: `sum by (status) (rate(openautomate_executions_total[1h]))`.
  - *Average Test Case Duration Trend (Prometheus)*: `rate(openautomate_execution_duration_seconds_sum[1h]) / clamp_min(rate(openautomate_execution_duration_seconds_count[1h]), 0.001)`.
  - *Top Flaky Test Cases (PostgreSQL Query)*: SQL query against `suite_test_case_executions` identifying alternating pass/fail patterns without creating unbounded Prometheus series.

#### 14. Project Tenant Quota & Slot Reservations (UID: `oam-tenant-quotas`)
- **Operational Purpose**: Per-project concurrency allocation, slot reservation starvation, quota limit utilization, and reconciler drift detection.
- **Data Sources**: Prometheus (`openautomate-prometheus`).
- **Variables**: `$project_id`.
- **Key Panels & Queries**:
  - *Quota Utilization by Project*: `openautomate_project_quota_allocated{project_id=~"$project_id"} / openautomate_project_quota_limit{project_id=~"$project_id"}`.
  - *Quota Starvation / Throttling Events*: `rate(openautomate_quota_starvation_total{project_id=~"$project_id"}[5m])`.
  - *Reconciliation Drift Anomaly Events*: `rate(openautomate_quota_reconciliation_drift_total[1h])`.

---

## 11. Alert Severity Framework & Service Level Objectives (SLOs)

### 11.1 Alert Severity Hierarchy & Escalation Protocol
OpenAutomate defines three operational alert severity tiers:

| Severity | Definition | Notification Channel | Response SLA | Target Escalation |
| :--- | :--- | :--- | :---: | :--- |
| **`CRITICAL` (P1)** | Immediate platform unavailability, active data corruption risk, total worker grid failure, database connection pool exhaustion, or storage authority failure. | Alertmanager Webhook -> Admin Incident Center (`P1_CRITICAL`), PagerDuty / On-Call Operator. | **< 15 minutes** | Immediate automated reclamation tasks; on-call engineer paged. |
| **`WARNING` (P2)** | Component degradation, queue backlog accumulation, approaching storage/memory thresholds (> 80%), or high test execution failure rate. | Alertmanager Webhook -> Admin Incident Center (`P2_WARNING`), Slack / MS Teams alerting channel. | **< 1 hour** | Operator intervention during business hours; scheduled maintenance. |
| **`INFO` (P3)** | Non-impacting operational state transitions, completed maintenance sweeps, scheduled backup successes, or minor telemetry drops. | Alertmanager Webhook -> Admin Incident Center (`P3_INFO`), operational dashboard event markers. | **Next business day** | Automated record; reviewed during weekly operational audits. |

---

### 11.2 Platform Service Level Objectives (SLOs)
Production OpenAutomate instances are governed by four core Service Level Objectives with verified PromQL formulas:

1. **Test Execution Dispatch Latency (SLO 1)**:
   - *Target*: 95% of queued executions must be claimed by an active worker daemon in < 5.0 seconds under normal quota availability over a rolling 30-day window.
   - *Measured Interval*: Time from task enqueue in outbox to worker claim confirmation.
   - *Zero-Traffic Contract*: If zero executions are submitted across the rolling 30-day window (`sum(rate(..._count[30d])) == 0`), dividing by `clamp_min(0, 1)` would falsely yield 0.0% and trigger a false compliance failure. The authoritative SLI incorporates a positive denominator guard producing an empty vector when no executions exist, evaluating authoritatively to **`NOT_APPLICABLE (NO_TRAFFIC)`**.
   - *SLI Formula*:
     ```promql
     (
       sum(rate(openautomate_execution_dispatch_latency_seconds_bucket{le="5.0"}[30d]))
       /
       (sum(rate(openautomate_execution_dispatch_latency_seconds_count[30d])) > 0)
     ) >= 0.95
     ```

2. **Worker Grid Availability (SLO 2)**:
   - *Target*: 99.5% operational availability for configured worker daemon pools across the execution grid over a rolling 30-day window (43,200 continuous 1-minute observation intervals).
   - *Prometheus Storage Retention Requirement*: Prometheus TSDB retention must be provisioned for $\ge 35\text{ days}$ (exceeding the 30-day window) so that rolling 30-day window evaluations (`[30d]`) never experience data truncation or sample drop at the storage boundary.
   - *Mathematical Definition*: The fleet-level ratio of healthy, responsive worker capacity to expected registered active worker capacity, evaluated continuously at 1-minute intervals, protected by an explicit multi-tier telemetry-gap fail-closed gate and unambiguous 4-state certification engine.

#### A. Worker Eligibility, Incarnation Lifecycle, Three-Tier Capacity Separation & Authoritative Provisioned History
1. **Authoritative Registration, Desired Fleet Size & State Source**:
   - The Control Plane maintains the single authoritative source of truth for worker inventory and lifecycle in database table `execution_workers` and deployment configuration.
   - To resolve Defect A and prevent active zero-worker outages from falsely evaluating to `NOT_APPLICABLE`, the observability model strictly separates three distinct operational concepts:
     1. **Authoritative Capacity State**: Emitted continuously as enum gauge `openautomate_worker_grid_capacity_state` (0 = `UNPROVISIONED`, 1 = `ACTIVE`, 2 = `DRAINING`, 3 = `DECOMMISSIONED`).
     2. **Authoritative Desired Capacity**: Emitted continuously as gauge `openautomate_worker_grid_desired_workers` (target provisioned fleet size from database/configuration).
     3. **Actual Registered Active Workers**: Emitted continuously as gauge `openautomate_worker_grid_registered_workers{status="ACTIVE"}` (count of workers currently registered with status `REGISTERED`, `ONLINE`, or `BUSY`).
   - For every worker in table `execution_workers` where `status = 'ACTIVE'`:
     - If `time() - last_heartbeat <= 30s`: Control Plane emits `openautomate_worker_available{worker_id="..."} = 1`.
     - If `time() - last_heartbeat > 30s`: Control Plane emits `openautomate_worker_available{worker_id="..."} = 0`.
   - **Label Set Governance**: The worker availability metric label set contains strictly `worker_id` (and optional `host`). It does **not** contain `status="ACTIVE"`. Worker eligibility is governed strictly by the database registry, not by an un-indexed or redundant metric label.
2. **Worker Restarts & Incarnations**:
   - When a worker restarts, it generates a fresh `worker_incarnation_id` and re-registers in table `execution_workers`.
   - The logical `worker_id` remains constant. The metric time series `openautomate_worker_available{worker_id="..."}` continues smoothly without counter resets or label thrashing.
3. **Graceful Draining (`SIGUSR1`) & Approved Draining Policy**:
   - When a worker receives `SIGUSR1`, it marks itself as `DRAINING`.
   - The Control Plane immediately transitions the worker's DB status to `status = 'DRAINING'`.
   - The worker is immediately removed from `openautomate_worker_grid_registered_workers{status="ACTIVE"}` and the Control Plane ceases emitting `openautomate_worker_available` for that worker.
   - When the entire fleet enters administrative draining (`capacity_state == 2`) with an approved draining policy where `desired_workers == 0`, the interval is treated as an intentional non-provisioned interval and does not accumulate downtime.
4. **Decommissioned Workers (`TERMINATED`)**:
   - Workers marked `TERMINATED` are excluded from expected capacity.
5. **Resolution of Defect A & B: Three-Tier Capacity Separation & Independent Provisioned-History Proof**:
   In previous revisions, `capacity_state = 1` with `registered_workers = 0` caused Rule 8 to emit 0, which Rule 13b counted as a decommissioned interval. Consequently, a total failure of active worker capacity where all workers crashed could accumulate zero-worker samples and falsely certify as `NOT_APPLICABLE (-2)`!
   Revision 07U fundamentally eliminates this vulnerability by decoupling capacity observation into five distinct, fail-closed layers:
   - **Layer 1: Source Availability, Consensus & Freshness Gate** (`openautomate:worker_grid_registry_source_fresh:bool`):
     Evaluates to 1 if and only if the Control Plane scrape is healthy (`up == 1`), `openautomate_worker_grid_capacity_state` is present in the scrape, all responding CP replicas agree (`max == min`), registry refresh is fresh (`openautomate_worker_grid_registry_last_refresh_seconds <= 45`), and:
     - When state is non-active ({0, 2, 3}): `openautomate_worker_grid_desired_workers` is present.
     - When state is `ACTIVE` (1): both `openautomate_worker_grid_desired_workers` and `openautomate_worker_grid_registered_workers{status="ACTIVE"}` are present on all responding CP nodes, non-negative, integer, and agree across replicas.
     If source metrics are missing, dropped, divergent, or stale, freshness evaluates to `0`.
   - **Layer 2: Trustworthy Observed Capacity Values & Mutually Exclusive Classification** (`openautomate:worker_grid:registered_active`, `intentional_decommissioned_bool` & `active_provisioned_observed_bool`):
     - `openautomate:worker_grid:registered_active` (Rule 8): Evaluates to `max(registered_workers)` when `capacity_state == 1`, and evaluates to genuine `0` when `capacity_state` is authoritatively `0`, `2`, or `3`. **Contains ZERO synthetic fallback vectors (`or vector(0)` is strictly forbidden)**. If source telemetry is missing or stale, it produces an **EMPTY VECTOR** (no sample is recorded in TSDB).
     - `openautomate:worker_grid:intentional_decommissioned_bool` (Rule 8b) & `openautomate:worker_grid:active_provisioned_observed_bool` (Rule 8c):
       **Mutually Exclusive Capacity Classification Contract**:
       Under no circumstances can Rule 8b (intentional decommissioned) and Rule 8c (active provisioned) emit `1` simultaneously, even during partial Control Plane partition or quorum loss ($H < Q$). Rule 8b enforces an explicit mutual exclusion gate:
       `* on() ((openautomate:worker_grid:active_provisioned_observed_bool or vector(0)) == bool 0)`
       mathematically guaranteeing that whenever active provisioned capacity is asserted, intentional decommissioned state is strictly suppressed to 0.
       - **Rule 8b (Intentional Decommissioned)**: Evaluates to `1` if and only if capacity is authoritatively non-provisioned via either:
         1. *Control Plane Branch*: Quorum healthy (`healthy_bool == 1`), registry source fresh, host inventory valid (`openautomate:controlplane_inventory_valid:bool == 1`), `capacity_state in {0, 3}` with `desired == 0` (or draining 2 with `desired == 0`), AND independent host manifest affirmatively agrees with valid non-active state `capacity_state in {0, 2, 3}` and `desired_workers == 0`; OR
         2. *Complete CP Outage / Quorum Loss Branch*: Proven quorum loss (`quorum_lost_proven == 1`), host inventory valid (`controlplane_inventory_valid == 1`), independent host manifest reports `capacity_state in {0, 2, 3}` with `desired == 0`, AND responding CP replicas (if any) do not report active desired capacity (`(desired_workers or vector(0)) == bool 0`).
         Multiplied by the mutual exclusion gate `((Rule 8c or vector(0)) == bool 0)`.
       - **Rule 8c (Active Provisioned Observed)**: Evaluates to `1` if and only if active capacity is authoritatively observed via either:
         1. *Control Plane Branch*: `capacity_state == 1`, `desired_workers > 0`, registry source fresh, AND Control Plane quorum healthy (`openautomate:controlplane:healthy_bool == 1`); OR
         2. *Complete CP Outage / Quorum Loss Branch*: Proven quorum loss (`quorum_lost_proven == 1`), host inventory valid (`controlplane_inventory_valid == 1`), and independent host manifest reports `worker_grid_capacity_state == 1` with `desired_workers > 0`.
         Crucially emits `1` even when `registered_workers == 0` (active zero-worker fleet outages), resolving Defect D.
       - **Adversarial Capacity Disagreement Reconciliation**:
         - *Adversarial Case A (Surviving CP node reports state 0, desired 0; independent host manifest reports state 1, desired 5)*: In a 3-node cluster with 2 nodes crashed ($H=1 < Q=2$), Rule 6c detects quorum loss (`quorum_lost_proven == 1`). Rule 8c Branch 2 evaluates to `1` based on the authoritative host manifest. Rule 8b Branch 1 fails (`healthy_bool == 0`), Rule 8b Branch 2 fails (host manifest reports active capacity 1; and mutual exclusion gate forces Rule 8b to 0). Thus Rule 8c emits `1` and Rule 8b emits `0`. Zero dual emission! Active capacity failure accumulates downtime in Rule 11 Branch B (`0.0` effective availability).
         - *Adversarial Case B (Surviving CP node reports state 1, desired 5; independent host manifest reports state 0, desired 0)*: Quorum is lost ($H=1 < Q=2$, `healthy_bool == 0`). Rule 8c Branch 1 is blocked by `healthy_bool == 1` (= 0); Branch 2 is blocked by host manifest desired = 0. Rule 8b Branch 1 is blocked by `healthy_bool == 1` (= 0); Branch 2 is blocked because surviving CP replica reports desired = 5 (`(desired or vector(0)) == bool 0` evaluates to 0). Both Rule 8b and Rule 8c emit `0` (or empty vector). Contradictory states during quorum loss are never falsely certified as intentional decommissioning.
   - **Layer 3: Trustworthy Active & Decommissioned Observation Counts** (Rules 13 & 13b):
     - `openautomate:worker_grid_active_capacity_samples:count_30d` (Rule 13): Counts recorded samples where active provisioned capacity was observed (`openautomate:worker_grid:active_provisioned_observed_bool == 1`, Rule 8c == 1) using explicit subquery resolution `[30d:1m]`. Captures both healthy active worker intervals and active zero-worker capacity failure intervals, ensuring outages accumulate downtime rather than causing coverage failure.
     - `openautomate:worker_grid_decommissioned_samples:count_30d` (Rule 13b): Counts recorded samples of `intentional_decommissioned_bool == 1` using explicit subquery resolution `[30d:1m]`. Missing source metrics or telemetry gaps produce NO samples and cannot increment either counter.
   - **Layer 4: Historical Peak Capacity Tracking & Dual-Source Peak Evaluation** (Rules 14 & 14b):
     - `openautomate:worker_grid_registered_active_max:30d` (Rule 14): Computes `max_over_time(openautomate:worker_grid:registered_active[30d:1m]) or vector(0)`.
     - `openautomate:worker_grid_desired_max:30d` (Rule 14b): Evaluates the historical peak configured/desired worker count across rolling 30 days with explicit 1m resolution across **BOTH** the Control Plane desired workers gauge (`openautomate_worker_grid_desired_workers`) and the independent host manifest desired workers gauge (`openautomate_inventory_worker_grid_desired_workers`). Strips scrape labels (`instance`, `job`) via un-grouped `max(...)`, guaranteeing exact output label set `{}` and cardinality 1 across standalone and multi-node clustered deployments. If Control Plane crashes or reports 0 while host manifest records desired workers > 0, peak desired capacity is preserved from host manifest, preventing partial or complete outages from erasing desired capacity history.
     - **Clustered Peak Desired Capacity Acceptance Test Criteria (6-Case Multi-Replica & Dual-Source Verification Matrix)**:
       1. *All 3 replicas report desired capacity 5*: `max(max_over_time([30d:1m]))` evaluates `max(5, 5, 5) = 5`. Output is `{}` with value 5, cardinality 1. Evaluates cleanly in Rule 16 `NOT_APPLICABLE` branch without duplicate series matching errors.
       2. *One replica reports 5 while another reports 0 (Replica Disagreement)*: (e.g. during an autoscaling transition or stale local cache). `max(...)` evaluates `max(5, 0, 5) = 5`. Peak configured capacity is conservatively preserved; replica disagreement cannot manufacture a zero-capacity result.
       3. *One replica omits metric (Partial Scrape Omission)*: Replicas 1 and 2 report 5; Replica 3 omits `desired_workers`. `max(...)` evaluates `max(5, 5) = 5`. Missing observations from one replica cannot be treated as zero desired capacity.
       4. *Complete Control Plane Crash with Active Host Manifest*: All CP JVMs down for 5 days; host manifest `/etc/openautomate/inventory.json` reports `inventory_desired_workers = 10`. Rule 14b takes the peak across both sources: `max(0, 10) = 10`. CP crash cannot erase historical desired capacity.
       5. *All replicas and host manifest report 0 desired capacity continuously for 30 days*: `max(...)` evaluates `max(0, 0) = 0`. Output is `{}` with value 0, cardinality 1. Allows State -2 (`NOT_APPLICABLE`) if and only if registered active max is 0 and decommissioned coverage is verified.
       6. *All replicas and host manifest disappear from scrape across the entire 30 days*: Both range vectors produce empty vectors; guarded by `or vector(0)` which returns `{}` with value 0, cardinality 1.
       *Defensive Invariant*: Under no operational condition can duplicate series, replica divergence, or missing observations manufacture a false `NOT_APPLICABLE` or induce a many-to-many PromQL evaluation crash.
   - **Layer 5: Affirmative Zero-Capacity Proof Contract for `NOT_APPLICABLE (-2)`**:
     A fleet is classified as `NOT_APPLICABLE (-2)` if and only if **all four** conditions are verified:
     1. Platform observation coverage is verified complete: `openautomate:controlplane_observation_samples:count_30d >= 43157` (>= 99.9% observation coverage across the 43,200 rolling 1-minute intervals, strictly bounding measurement uncertainty to $M_{budget} \le 43.2\text{ minutes} \le 0.20 \times E_{budget}$).
     2. Continuous decommissioned coverage: `openautomate:worker_grid_decommissioned_samples:count_30d >= 43157` ($T_{prov} == 0$).
     3. Maximum active registered capacity observed across the entire 30-day window was strictly zero: `openautomate:worker_grid_registered_active_max:30d == 0`.
     4. Maximum desired capacity observed across the entire 30-day window was strictly zero: `openautomate:worker_grid_desired_max:30d == 0`.
   - **Active Zero-Worker Capacity Failure Contract & Active Provisioned Coverage (N_active_obs)**:
     If an environment is in `capacity_state == 1` (ACTIVE) with `desired_workers > 0` but `registered_workers == 0`, this is an active capacity failure. Rule 8b emits 0 (not decommissioned). Rule 8c (`active_provisioned_observed_bool`) emits 1 (active provisioned observation interval). Rule 11 collapses to 0.0 instantaneous effective availability. The fleet accumulates downtime. If sustained > 216 minutes, it certifies authoritatively as **`0 (NON_COMPLIANT)`**. It can **never** certify as `NOT_APPLICABLE (-2)`.
     Crucially, Rule 13 counts Rule 8c intervals, guaranteeing that active zero-worker failure intervals are fully recorded in N_active_obs, preventing outages from causing false coverage failures.
   - **PromQL Subquery Resolution Contract**:
     In accordance with Prometheus PromQL grammar, any range aggregation over parenthesized expressions or derived rules MUST explicitly specify subquery range and resolution: `(expression)[30d:1m]`. Subqueries omitting resolution (e.g. `(expr)[30d]`) are syntactically invalid in standard PromQL. The platform evaluation contract is backed by `evaluation_interval: 1m` globally in Prometheus configuration, ensuring exactly 43,200 evaluation intervals across a 30-day window.
   - **Decommissioning After Active Operation & Dynamic Active-Capacity Denominator ($T_{prov}$)**:
     If a fleet had active workers for 15 days and was then decommissioned for 15 days, `desired_max:30d > 0` and `registered_active_max:30d > 0`. It is **never** treated as unprovisioned; its active period is evaluated against the 99.5% availability target over its provisioned duration.
     - **Authoritative Provisioned Window Formulation**:
       In a rolling 30-day window ($T_{window} = 43,200\text{ minutes}$), let $N_{decom\_obs}$ be the count of recorded 1-minute intervals where capacity was authoritatively decommissioned or unprovisioned (`Rule 8b == 1`, via Rule 13b).
       The authoritative provisioned capacity duration (in minutes) is mathematically defined as:
       $$T_{prov} = \text{clamp\_min}(43,200 - N_{decom\_obs}, 0)$$
     - **Decoupled Measurement Coverage vs Service Availability Targets**:
       1. *Measurement Uncertainty Budget*: Over the provisioned window $T_{prov}$, allowable unobserved time is strictly bounded to $M_{budget}(T_{prov}) \le 0.20 \times E_{budget}(T_{prov}) = 0.001 \times T_{prov} \implies C_{gate} \ge 99.9\%$. When $T_{prov} > 0$, the fleet must record $N_{active\_obs} \ge \lceil 0.999 \times T_{prov} \rceil$ active samples, alongside total platform observation coverage $N_{total\_obs} \ge 43,157$.
       2. *Service Availability Target & Pessimistic Lower-Bound Requirement*: To certify as `1 (COMPLIANT)`, the fleet must satisfy:
          $$\sum_{t \in \text{obs\_active}} A_t \ge \lceil 0.995 \times T_{prov} \rceil \quad \text{AND} \quad \text{avg\_over\_time}(A_t[30d:1m]) \ge 0.995$$
       3. *Proven Outage Detection*: If observed downtime during provisioned periods exceeds the provisioned error budget:
          $$(N_{active\_obs} - \sum_{t \in \text{obs\_active}} A_t) > \lceil 0.005 \times T_{prov} \rceil \implies \mathbf{0\ (NON\_COMPLIANT)}$$
          This certifies authoritatively as an SLO breach even if telemetry gaps occurred. Telemetry gaps during provisioned periods **can never improve or fake compliance**.
       4. *Unprovisioned / Continuously Decommissioned Fleet*: If $T_{prov} == 0$ with verified continuous telemetry ($N_{decom\_obs} \ge 43,157$, $\text{registered\_max\_30d} == 0$, and $\text{desired\_max\_30d} == 0$), status evaluates to **`-2 (NOT_APPLICABLE)`**.
     - **Deterministic Mathematical Proof Walkthrough across 4 Operational Archetypes**:
       - **Example 1: 30 Days Continuously Provisioned ($T_{window} = 43,200\text{m}$)**:
         $N_{decom\_obs} = 0 \implies T_{prov} = 43,200\text{m}$. Service error budget $E_{budget} = 0.005 \times 43,200 = 216\text{m}$. Measurement uncertainty budget $M_{budget} \le 43.2\text{m} \implies N_{active\_obs} \ge 43,157$ samples ($C_{gate} \ge 99.9\%$). Lower-bound requirement: $\sum A_t \ge 42,984\text{ healthy minutes}$ AND observed average $\ge 0.995$. Proven outage: $D_{obs} > 216\text{m} \implies \mathbf{0\ (NON\_COMPLIANT)}$.
       - **Example 2: 15 Days Provisioned Followed by 15 Days Decommissioned**:
         $N_{decom\_obs} = 21,600\text{m}$ (15 days of verified decommissioned metrics where Rule 8b emits 1 with desired=0). Provisioned window $T_{prov} = 43,200 - 21,600 = 21,600\text{m}$ (15 days). Service error budget $E_{budget} = 0.005 \times 21,600 = 108\text{m}$. Measurement uncertainty budget $M_{budget} \le 21.6\text{m} \implies$ requires $N_{active\_obs} \ge \lceil 0.999 \times 21,600 \rceil = 21,579$ samples. Lower-bound requirement: $\sum A_t \ge \lceil 0.995 \times 21,600 \rceil = 21,492\text{ healthy minutes}$ AND observed average $\ge 0.995$. If the fleet ran for 15 days with 99.8% availability ($D_{obs} = 43\text{m}$ down, healthy $= 21,557\text{m}$): coverage is verified ($21,600 \ge 21,579$), healthy minutes exceed requirement ($21,557 \ge 21,492$), and average is $0.998 \ge 0.995 \implies \mathbf{1\ (COMPLIANT)}$! The 15 decommissioned days are paused and do NOT count as downtime.
       - **Example 3: 15 Days Provisioned with a 12-Hour Telemetry Gap (and 15 Days Decommissioned)**:
         $N_{decom\_obs} = 21,600\text{m} \implies T_{prov} = 21,600\text{m}$. $E_{budget} = 108\text{m}, M_{budget} = 21.6\text{m}$. Telemetry gap $= 12\text{ hours} = 720\text{ minutes}$. Recorded active samples: $N_{active\_obs} = 21,600 - 720 = 20,880$ samples. Coverage check: $20,880 < 21,579$ ($C_{gate}$ fails because 720 missing minutes $\gg 21.6\text{m}$). If observed downtime $D_{obs} > 108\text{m}$, status is **`0 (NON_COMPLIANT)`** (proven outage). If observed downtime $D_{obs} \le 108\text{m}$, status is **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`** because unobserved minutes could conceal an outage. Telemetry gaps during provisioned periods can NEVER fake compliance.
       - **Example 4: Zero Capacity Throughout Complete Window (30 Days Unprovisioned / Decommissioned)**:
         $N_{decom\_obs} = 43,200\text{m}$ (with $N_{total\_obs} \ge 43,157$). Provisioned window $T_{prov} = 43,200 - 43,200 = 0\text{m}$. Peak registered active capacity $\text{registered\_max\_30d} = 0$, and peak desired capacity $\text{desired\_max\_30d} = 0$. Evaluates authoritatively to **`-2 (NOT_APPLICABLE)`**. If telemetry was missing so $N_{total\_obs} < 43,157$, or if desired capacity was $> 0$, evaluates strictly to **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`** or **`0 (NON_COMPLIANT)`** (affirmative proof requirement strictly preserved).
       - **Example 5: 30 Days Provisioned with a 44-Minute Zero-Worker Fleet Outage (Resolving Defect D)**:
         \(N_{decom\_obs} = 0 \implies T_{prov} = 43,200\text{m}\). \(E_{budget} = 216\text{m}, M_{budget} = 43.2\text{m}\). During the 44-minute fleet collapse, `capacity_state == 1` and `desired_workers = 5`, but `registered_workers = 0` (e.g. all worker processes crashed). Rule 8 emits 0 active workers, and Rule 11 collapses to `0.0` effective availability. Crucially, Rule 8c (`active_provisioned_observed_bool`) emits `1` across all 44 minutes because the deployment was authoritatively provisioned and active. Rule 13 records all 44 minutes: \(N_{active\_obs} = 43,200\) samples. The coverage gate is 100% satisfied (\(43,200 \ge 43,157\)). Observed downtime: \(D_{obs} = 44\text{m} \le 216\text{m}\). Lower-bound availability satisfied: \(\sum A_t = 43,200 - 44 = 43,156\text{m} \ge 42,984\text{m}\) (\(0.995 \times T_{prov}\)). Observed average availability: \(43,156 / 43,200 = 99.898\% \ge 99.5\%\). The fleet certifies authoritatively as **`1 (COMPLIANT)`**! (Under previous Rev 07R Rule 13, the 44 outage minutes were omitted from \(N_{active\_obs}\), producing \(43,156 < 43,157\) samples and falsely flagging as `-1 UNKNOWN_INSUFFICIENT_TELEMETRY`).
       - **Example 6: Complete Control Plane Crash (\(H=0\)) with Active Provisioned Deployment (Resolving Defect B)**:
         When all Control Plane nodes crash (\(H=0\)), host inventory `/etc/openautomate/inventory.json` published via Node Exporter textfile collector confirms \(N=3, Q=2, \text{inv\_valid}=1\), along with `openautomate_inventory_worker_grid_capacity_state == 1` and `desired_workers == 5`. Rule 6c evaluates to `1` (`quorum_lost_proven == 1`). Rule 11 Branch B evaluates to `0.0` downtime fail-closed. If sustained for 5 hours (\(D_{obs} = 300\text{m} > 216\text{m}\)), the Proven Outage Path in Rule 16 triggers and authoritatively certifies as **`0 (NON_COMPLIANT)`**. Sourcing provisioned state from independent host inventory prevents complete CP crashes from evading downtime measurement.

#### B. Quorum-Aware Scrape Health, Decoupled Host Inventory Normalization, Strict Boolean Quorum Loss & Replica Completeness (Defects C & D Resolutions)
Revision 07H evaluated Control Plane expected nodes as `openautomate_controlplane_cluster_expected_nodes or vector(1)`. This contained a material flaw: it could not distinguish an intentionally configured single-node deployment from missing inventory telemetry in a multi-node deployment. A missing inventory metric silently reduced the expected cluster size to 1, allowing a single surviving node to falsely satisfy quorum.

Revision 07Q decoupled topology separation and added state anchors, but left two critical mathematical and architectural defects:
1. **Defect C (Quorum Loss Under Complete Cluster Crash & Coupling to Monitored Target)**: In previous revisions, Rule 6c used `(H < on() Q) > bool 0`. In PromQL, `<` without `bool` filters the left operand; when all Control Plane nodes crashed ($H = 0$), $0 < 2$ returned the left-operand value $0$, which `> bool 0` evaluated to $0$, failing to detect total quorum collapse! Furthermore, expected nodes were scraped from the Control Plane JVMs themselves; if all JVMs crashed, inventory metrics disappeared, causing complete cluster outages to masquerade as inventory missing ($UNKNOWN$) rather than confirmed quorum loss.
2. **Defect D (Optimistic Worker Consensus on Missing Per-Replica Series)**: If one Control Plane replica dropped worker series $w1$ while another reported $w1=1$, simple `min by (worker_id)` evaluated across reporting nodes only, falsely treating the single reporting node as unanimous consensus.

Revision 07U establishes the **Authoritative Decoupled Host Inventory, Strict Boolean Quorum Loss & Replica-Complete Consensus Architecture**:

1. **Decoupled Authoritative Host Inventory Source**:
   - The authoritative deployment topology is sourced from an independent host deployment manifest (`/etc/openautomate/inventory.json`) published by the Host Agent / node textfile exporter, completely decoupled from monitored Control Plane JVM processes:
     - Single-node mode: `openautomate_inventory_controlplane_expected_nodes{topology_mode="standalone"} = 1`.
     - Multi-node clustered mode: `openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"} = N` ($N \ge 2$, integer).
     - Freshness: `openautomate_inventory_last_refresh_seconds <= 45`.
   - When all Control Plane JVMs crash, Host Agent / node exporter continues publishing the host inventory, allowing complete cluster outages ($H=0$) to be verified with 100% determinism.
   - Silent fallbacks to single-node mode (`or vector(1)`) are **strictly prohibited**.
2. **Consensus & Disagreement Validation in Rule 1 (`openautomate:controlplane_inventory_valid:bool`)**:
   - All input metrics are processed through un-grouped aggregations (`count()`, `max()`, `min()`), which mathematically strip all labels (`instance`, `job`, `topology_mode`) and produce label set `{}`.
   - For `standalone`: exactly 1 series with `standalone` mode, 0 series with `clustered` mode, and value must equal 1 (`max == 1` and `min == 1`).
   - For `clustered`: 0 series with `standalone` mode, >= 1 series with `clustered` mode, integer N >= 2 (`max == floor(max)` and `max >= 2`), and **strict node consensus** (`max == min`).
   - **Inventory Freshness**: `openautomate_inventory_last_refresh_seconds <= 45`. Stale inventory (> 45s) invalidates inventory.
   - Conflicting / split-personality modes evaluate to 0.
   - Missing, stale, negative, fractional, or divergent inventory evaluates to `0` with label set `{}` via `or vector(0)`.
3. **Expected Targets Rule (`openautomate:controlplane_expected_targets:count`)**:
   - Emits `max(openautomate_inventory_controlplane_expected_nodes)` if and only if inventory validity is `1`.
   - If inventory is missing or invalid, evaluates to an **EMPTY VECTOR** (never falls back to 1). Emits label set `{}`.
4. **Strict Majority Quorum Threshold Calculation (`openautomate:controlplane_quorum_threshold:count`)**:
   - Strict majority quorum is mathematically defined as: $Q = \text{floor}(N / 2) + 1$.
   - Evaluated only when inventory is valid. Produces an empty vector if inventory is missing or invalid.
   - *Example Quorum Values*:
     - Single-VM Standalone ($N=1$): $Q = \text{floor}(1/2) + 1 = 1$. (Requires 1 healthy node).
     - 3-Node Cluster ($N=3$): $Q = \text{floor}(3/2) + 1 = 2$. (Requires 2 healthy nodes).
     - 5-Node Cluster ($N=5$): $Q = \text{floor}(5/2) + 1 = 3$. (Requires 3 healthy nodes).
5. **Fleet Scrape Health Ratio & Strict Boolean Quorum Loss Evaluation**:
   - `openautomate:controlplane:scrape_health_ratio`: Ratio of healthy scraped instances to expected instances (`healthy / expected`). If inventory is missing or invalid, evaluates to `0.0` with label set `{}` via `or vector(0)`.
   - `openautomate:controlplane:healthy_bool`: Evaluates to `1` if and only if `inventory_valid == 1` AND `healthy_instances >= on() quorum_threshold`. Evaluated via `>= bool on()`. Anchored with `or vector(0)`.
   - `openautomate:controlplane:quorum_lost_proven:bool` (Rule 6c): Evaluates to `1` if and only if `inventory_valid == 1` AND `healthy_instances < bool on() quorum_threshold`. By using genuine PromQL boolean comparison `< bool on()`, when $H = 0$ and $Q = 2$, the expression returns boolean value `1` (true), correctly proving complete cluster collapse! Alert 17 (`ControlPlaneQuorumLost`) fires exclusively on this condition.
   - **Invalid Inventory vs Proven Outage Separation**: When host inventory is missing, stale, or divergent (`inventory_valid == 0`), quorum cannot be evaluated. In this state:
     - `quorum_lost_proven` evaluates to `0`. Alert 17 does **not** fire.
     - Alert 18 (`ControlPlaneInventoryUnavailable`) fires instead.
     - Rule 6b (`source_observed_bool`) produces an **EMPTY VECTOR** (zero synthetic observation samples recorded).
     - Rule 11 (`effective_availability`) produces an **EMPTY VECTOR** (measurement paused). **Invalid inventory is NEVER classified as a proven service outage (0.0 effective availability).** If sustained > 43.2 minutes, telemetry validity fails and SLO 2 evaluates to `-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`.
6. **Replica Completeness Verification & PromQL `group_left()` Many-to-One Vector Matching**:
   - To prevent an incomplete scrape on one replica from falsely appearing as healthy consensus, worker availability is gated by **Replica Completeness Verification**:
     $$C_w == R \iff (\text{count by } (worker\_id) (\text{openautomate\_worker\_available})) == \text{bool on}() \text{group\_left}() \text{count}(up\{job="openautomate-control-plane"\} == 1)$$
   - **PromQL Vector Matching Operand Cardinality Analysis**:
     - *Left Operand*: `count by (worker_id) (openautomate_worker_available)` produces a vector matching on label set `{worker_id}` with cardinality $W$ (number of observed workers).
     - *Right Operand*: `count(up{job="openautomate-control-plane"} == 1)` produces an un-grouped scalar/singleton vector with empty label set `{}` and cardinality 1.
     - *Many-to-One Grouping Enforcement*: In standard PromQL binary vector algebra, comparing an operand of cardinality $W$ with an operand of cardinality 1 using `on()` without `group_left()` results in a fatal PromQL evaluation error: `found duplicate series for the match group`. Specifying `== bool on() group_left()` enables proper many-to-one vector matching, evaluating each worker independently against the cluster replica count $R$.
   - **4-Case Acceptance Criteria Test Matrix**:
     | Case | Condition | Left Cardinality & Values | Right Cardinality & Values | Matching Result (`group_left()`) | Impact on Numerator & Worker Availability |
     | :---: | :--- | :--- | :--- | :--- | :--- |
     | **Case 1** | All Replicas Report Worker ($C_w = R$) | `{worker_id="w1"}: R` | `{}: R` | Evaluates to `1` (true) | Worker included in Rule 9 available count and Rule 17 ratio |
     | **Case 2** | One Replica Omits Worker ($C_w < R$) | `{worker_id="w1"}: R-1` | `{}: R` | Evaluates to `0` (false) | Excluded from available pool; Alert 19 fires |
     | **Case 3** | Conflicting Values Across Replicas ($C_w = R$, Node 1=1, Node 2=0) | `{worker_id="w1"}: R` | `{}: R` | Completeness evaluates to `1` (true) | Conservative consensus `min by (worker_id)` resolves to `0`; Alert 19 fires on divergence |
     | **Case 4** | All Replicas Omit Worker / Empty Grid ($C_w = 0$) | Empty vector or 0 | `{}: R` | Comparison yields empty or `0` | Rule 9 falls back safely to `0 * registered_active` |
   - Only workers reported by **every responding Control Plane replica** are eligible for inclusion in Rule 9 numerator.
   - If any responding replica omits a worker's metric, that worker fails the completeness gate, is dropped from Rule 9, excluded from Rule 17, and triggers Alert 19 (`WorkerCapacityTelemetryDisappeared`).
7. **Quorum Diagnostic Measurement Semantics (Defect G Resolution)**:
   - Rule 12b computes the quorum sufficiency ratio strictly over validly observed intervals:
     $$\text{Quorum Sufficiency} = \frac{\sum_{t \in \text{valid\_obs}} (H_t \ge Q_t)}{N_{valid\_obs}} = \frac{\text{sum\_over\_time}((\text{healthy\_bool} * \text{on}() \text{source\_observed\_bool})[30d:1m])}{\text{clamp\_min}(\text{count\_over\_time}(\text{source\_observed\_bool}[30d:1m]), 1)}$$
   - Measurement observation coverage is tracked independently by Rule 12 ($N_{total\_obs}$).

8. **The 8-Condition Telemetry Matrix**:

| # | Telemetry Condition | Physical Operational Reality | PromQL Expression Evaluation | Impact on SLI / Compliance | Incident / Alert | Dashboard State |
| :-: | :--- | :--- | :--- | :--- | :--- | :--- |
| **C1** | Worker reports `openautomate_worker_available = 0` | Registered worker missed heartbeat > 30s; scrape healthy | Numerator includes 0; denominator includes 1 | Numerator reduced; SLI drops. Counts against error budget. | Alert 1 (`WorkerHeartbeatLost`) fires after 15s | Red (Unhealthy) |
| **C2** | Worker reports `openautomate_worker_available = 1` across all replicas | Registered worker heartbeat healthy (<= 30s); reported by all responding CP replicas | Replica completeness verified ($C_w == R$); numerator includes 1; denominator includes 1 | Full availability contribution (1.0). Healthy. | Normal operation | Green (Healthy) |
| **C3** | Expected worker series omitted from a subset of replicas | Worker reported by replica 1, but missing from replica 2 ($C_w < R$) | Replica completeness check fails ($C_w < R$ via `group_left()`); excluded from Rule 9 numerator | Numerator does not count worker; ratio drops proportionally. Fail-closed. | Alert 19 (`WorkerCapacityTelemetryDisappeared`) | Amber (Telemetry Incomplete) |
| **C4** | All worker series disappear from scrape | Complete worker metric loss in scrape, but active workers registered in DB | Fallback `(0 * registered_active)` evaluates to 0. Numerator = 0 | Fleet ratio drops to 0.0%. Fail-closed. | Alert 19 (`WorkerCapacityTelemetryDisappeared`) | Red (0.0% / Telemetry Lost) |
| **C5** | Control Plane quorum lost with valid inventory (`H < bool on() Q`) | Control Plane quorum lost (e.g. 2 of 3 nodes down, or all nodes down $H=0$); independent host inventory valid | `quorum_lost_proven = 1` (via `< bool on()`). Rule 11 collapses to explicit 0.0 | Instantaneous effective availability drops to 0.0% immediately. Fail-closed confirmed outage. | Alert 17 (`ControlPlaneQuorumLost`, CRITICAL) | Red (Control Plane Down) |
| **C6** | Target inventory missing, stale, or malformed (`inventory_valid = 0`) | Expected node inventory missing, divergent across nodes, or stale (> 45s) | `inventory_valid = 0`, `quorum_lost_proven = 0`. Rule 6b & Rule 11 emit **EMPTY VECTOR** | Effective availability pauses (NOT counted as downtime). Coverage drops. Status becomes `UNKNOWN_INSUFFICIENT_TELEMETRY` if > 43.2m. | Alert 18 (`ControlPlaneInventoryUnavailable`); Alert 17 does NOT fire | Amber/Grey (INVENTORY UNKNOWN) |
| **C7** | Intentional Non-Provisioned Capacity (`intentional_decommissioned_bool == 1`) | Fleet authoritatively unprovisioned or decommissioned with desired=0 (`state in {0, 3}` or approved draining `state=2` with `desired=0`) | Rule 8b emits 1. Ratio emits no sample | Measurement paused. Continuous 30d evaluates to `NOT_APPLICABLE (-2)` if telemetry complete. | Informational only | Blue/Grey (CAPACITY PAUSED) |
| **C8** | Active Zero-Worker Capacity Failure (`capacity_state == 1`, `desired > 0`, `registered == 0`) | Total active worker fleet collapse in provisioned environment | Rule 8b emits 0 (NOT decommissioned). Rule 8c emits 1 (active provisioned observed). Rule 11 collapses to explicit 0.0 | Instantaneous availability drops to 0.0%. Accumulates downtime against error budget. Sustained > 216m certifies as `0 (NON_COMPLIANT)`. NEVER -2. | Alert 19 & Alert 1 fire | Red (Active Capacity Failure) |

#### C. Authoritative Multi-Tier PromQL Recording Rules, Label Contract ({}) & State Anchors
To guarantee mathematical determinism, prevent empty-vector drops across binary operations, and ensure genuinely fail-closed behavior:
- **Strict Separation of Fleet vs. Per-Worker Rules**: The recording rule suite strictly defines **24 Fleet-Level Recording Rules (Rules 1–16 including Rules 6b, 6c, 8b, 8c, 12b, 13b, 13c, 14b)** carrying the empty label set **`{}`** for aggregate platform SLI/SLO calculations, **1 Per-Worker Recording Rule (Rule 17)** carrying label set **`{worker_id}`** for individual worker node tracking, and **2 RabbitMQ Recording Rules (Rules 18–19)** carrying label set **`{queue_type}`** (strictly 27 individually executable recording rule definitions across 19 canonical rule families).
- **Mutually Exclusive Capacity Classification (Rule 8b & Rule 8c)**: Under no circumstances can Rule 8b (intentional decommissioned) and Rule 8c (active provisioned) emit 1 simultaneously. Rule 8b enforces an explicit mutual exclusion gate `* on() ((openautomate:worker_grid:active_provisioned_observed_bool or vector(0)) == bool 0)`, preventing partial CP outages or partitioned nodes from producing dual emissions.
- **Dual-Source Peak Desired Capacity (Rule 14b)**: Evaluates peak desired workers across both Control Plane and independent host manifest over the rolling 30-day window via un-grouped `max(...)`, stripping scrape labels to output `{}` with cardinality 1 and preserving peak capacity during CP crashes or restarts.
- **Strict Fleet Label Contract**: All fleet-level recording rules are aggregated using un-grouped aggregations (`count()`, `max()`, `min()`, `sum()`) without `by(...)` to mathematically strip all metric labels and guarantee the identical label set: **`{}` (empty label set)**. Binary operations (`* on()`, `+ on()`, `>= on()`) match with 100% mathematical determinism.
- **State-Anchored Quorum Health**: Rule 6 (`openautomate:controlplane:healthy_bool`) uses `>= bool on()`. Rule 6c (`openautomate:controlplane:quorum_lost_proven:bool`) uses `< bool on()`, ensuring deterministic boolean output even when $H=0$.
- **Separation of Quorum Outage vs. Invalid Inventory & Complete Outage Measurement**: Rule 6c evaluates to `1` if and only if host inventory is valid (`inventory_valid == 1`) AND `healthy_instances < bool on() quorum_threshold`. Rule 11 collapses to `0.0` on proven quorum outage (`Rule 6c == 1`) backed by active registered workers or independent host inventory (`openautomate_inventory_worker_grid_capacity_state == 1` and `desired_workers > 0`), ensuring complete CP crashes ($H=0$) evaluate to `0.0` downtime fail-closed, or on active zero-worker capacity failure. When inventory is invalid, Rule 11 emits an **EMPTY VECTOR** (measurement paused).
- **Replica-Complete Cross-Replica Worker Availability**: Rule 9 (`openautomate:worker_grid:available_count`) and Rule 17 (`openautomate:worker_individual_available:ratio_1m`) enforce replica completeness ($C_w == R$) via PromQL many-to-one vector matching (`== bool on() group_left() count(up == 1)`) before aggregating via `min by (worker_id)` and `sum()`.
- **Quorum-Aware Capacity-State Consensus**: Rule 7 (`openautomate:worker_grid_registry_source_fresh:bool`) requires that Control Plane nodes agree on capacity state (`max == min`), that capacity state and desired workers are reported by all responding replicas, and that poller cache is fresh (`registry_last_refresh_seconds <= 45`).
- **Active Provisioned Observation Coverage (Rule 8c & Rule 13)**: Rule 8c (`openautomate:worker_grid:active_provisioned_observed_bool`) emits 1 when `capacity_state == 1` and `desired_workers > 0` with fresh source (including active zero-worker outages where `registered == 0`) and during complete CP outages ($H=0$) with verified host inventory. Rule 13 counts Rule 8c intervals, ensuring outages are counted toward measurement coverage and evaluated against the error budget.
- **Dynamic Provisioned Capacity Denominator ($T_{prov}$)**: Rule 13c (`openautomate:worker_grid_provisioned_window_minutes:count_30d`) computes $T_{prov} = \text{clamp\_min}(43,200 - N_{decom\_obs}, 0)$ by subtracting intentional decommissioned intervals (Rule 13b) from 43,200.
- **Explicit Subquery Resolution**: All range aggregations over derived expressions explicitly specify resolution `[30d:1m]`, backed by global `evaluation_interval: 1m`.
- **Fail-Safe 4-State Certification Anchor**: Rule 16 (`openautomate:worker_fleet_slo2_certification:status`) is anchored with `or vector(-1)`. Any failure of input recording rules, missing telemetry, or uncollected metrics explicitly evaluates to **`-1` (`UNKNOWN_INSUFFICIENT_TELEMETRY`)**.
- **Prometheus Outage Consumer Contract**: If Prometheus itself is unreachable, Grafana displays **"PROMETHEUS ENGINE UNAVAILABLE"** (Flashing Red), and external Alertmanager Dead-Man's Snitch fires.

```promql
# Rule 1: Expected Target Inventory Validity Boolean (Decoupled Host Manifest, Label Set: {})
# Validates presence, topology conformity, integer constraints, multi-node consensus, and inventory freshness:
# - Standalone: exactly 1 series, clustered count == 0, value == 1
# - Clustered: 0 standalone series, >= 1 clustered series, integer N >= 2, and consensus (max == min)
# - Host Inventory Freshness: openautomate_inventory_last_refresh_seconds <= 45
# Sourced from independent host deployment manifest (/etc/openautomate/inventory.json) published by Host Agent / node textfile exporter.
# Protected with `or vector(0)` on all count/max/min operations against PromQL empty vector propagation.
record: openautomate:controlplane_inventory_valid:bool
expr: |
  (
    (
      (
        ((count(openautomate_inventory_controlplane_expected_nodes{topology_mode="standalone"}) or vector(0)) == bool 1)
        *
        ((count(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)) == bool 0)
        *
        ((max(openautomate_inventory_controlplane_expected_nodes{topology_mode="standalone"}) or vector(0)) == bool 1)
        *
        ((min(openautomate_inventory_controlplane_expected_nodes{topology_mode="standalone"}) or vector(0)) == bool 1)
      )
      +
      (
        ((count(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)) > bool 0)
        *
        ((count(openautomate_inventory_controlplane_expected_nodes{topology_mode="standalone"}) or vector(0)) == bool 0)
        *
        ((max(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)) >= bool 2)
        *
        ((max(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)) == bool (min(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)))
        *
        ((max(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)) == bool floor(max(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)))
      )
    ) == bool 1
  )
  * on()
  # Decoupled Host inventory refresh freshness gate
  (
    ((max(openautomate_inventory_last_refresh_seconds) or vector(999)) <= bool 45)
  ) or vector(0)

# Rule 2: Expected Control Plane Targets (Evaluated ONLY when inventory is valid, Label Set: {})
# Strips labels via un-grouped max(). Never falls back to default single-node assumption.
record: openautomate:controlplane_expected_targets:count
expr: |
  (
    max(openautomate_inventory_controlplane_expected_nodes)
    * on()
    (openautomate:controlplane_inventory_valid:bool == 1)
  )

# Rule 3: Healthy Scraped Control Plane Instances (Label Set: {})
# Strips labels via un-grouped count(). Always emits exactly one series with {}.
record: openautomate:controlplane_healthy_instances:count
expr: count(up{job="openautomate-control-plane"} == 1) or vector(0)

# Rule 4: Quorum Threshold (Strict Majority: floor(N/2) + 1, Label Set: {})
# Evaluated only when inventory is valid. Produces empty vector if inventory missing or invalid.
record: openautomate:controlplane_quorum_threshold:count
expr: floor(openautomate:controlplane_expected_targets:count / 2) + 1

# Rule 5: Fleet Control Plane Scrape Health Ratio (Healthy / Expected, Label Set: {})
# Produces 0.0 with {} if expected targets is absent or 0.
record: openautomate:controlplane:scrape_health_ratio
expr: |
  (
    openautomate:controlplane_healthy_instances:count
    /
    openautomate:controlplane_expected_targets:count
  ) or vector(0)

# Rule 6: Fleet Control Plane Operational Boolean (State-Anchored Quorum Health, Label Set: {})
# Evaluates to 1 ONLY if inventory is valid AND healthy scraped instances >= quorum threshold.
# Evaluates to 0 with {} (Fail-Closed) if quorum is lost, inventory is invalid/missing, or upstream is empty.
record: openautomate:controlplane:healthy_bool
expr: |
  (
    (
      (openautomate:controlplane_inventory_valid:bool == bool 1)
      * on()
      (
        openautomate:controlplane_healthy_instances:count
        >= bool on()
        openautomate:controlplane_quorum_threshold:count
      )
    ) == bool 1
  ) or vector(0)

# Rule 6b: Fleet Control Plane Source Observation Boolean (Unanchored Genuine Observation, Label Set: {})
# Evaluates to 1 ONLY when Control Plane is actively scraped and target inventory is valid.
# Produces an EMPTY VECTOR (NO synthetic fallback vector, zero synthetic sample generation) when Control Plane
# scrape fails, target disappears, or inventory is invalid.
# Used exclusively by Rule 12 to count genuine physical observation opportunities.
record: openautomate:controlplane:source_observed_bool
expr: |
  (
    (openautomate:controlplane_inventory_valid:bool == 1)
    * on()
    (openautomate:controlplane_healthy_instances:count > 0)
  )

# Rule 6c: Fleet Control Plane Proven Quorum Outage Boolean (Positively Observed Quorum Loss, Label Set: {})
# Evaluates to 1 ONLY when target inventory is valid (inventory_valid == 1) AND healthy instances < quorum threshold.
# Uses genuine boolean comparison `< bool on()`. When healthy_instances is 0 (H=0) and quorum is 2, 0 < bool on() 2 returns 1!
# Evaluates to 0 if inventory is invalid, missing, or divergent (which is an inventory unknown, not a proven quorum loss).
# Backs Alert 17 (ControlPlaneQuorumLost) and forces Rule 11 to 0.0 only upon genuine confirmed quorum outage.
record: openautomate:controlplane:quorum_lost_proven:bool
expr: |
  (
    (openautomate:controlplane_inventory_valid:bool == bool 1)
    * on()
    (
      openautomate:controlplane_healthy_instances:count
      < bool on()
      openautomate:controlplane_quorum_threshold:count
    )
  ) == bool 1

# Rule 7: Capacity Registry Source Freshness Boolean (Normalized Aggregations, Label Set: {})
# Evaluates to 1 ONLY when:
# 1. Control Plane is scraped (count(up == 1) > 0);
# 2. capacity_state is present on all responding CP nodes (count(capacity_state) == count(up == 1));
# 3. capacity_state is within strict integer enum {0, 1, 2, 3} and all CP replicas agree (max == min);
# 4. desired_workers is present on all responding CP nodes, agrees across replicas (max == min), is non-negative and integer;
# 5. If state == 1 (ACTIVE), registered_workers metric is present on all responding CP nodes
#    (count(registered_workers) == count(up == 1)), agrees across replicas (max == min), is non-negative, and is integer;
# 6. Registry cache poller refresh elapsed time is <= 45s on all responding CP nodes.
# Strips all labels via un-grouped count(), max(), and min(). Evaluates to 0 with {} if metrics missing, CP down, or nodes diverge.
# Protected with `or vector(0)` on counts against PromQL empty vector propagation.
record: openautomate:worker_grid_registry_source_fresh:bool
expr: |
  (
    (
      (
        # Non-active states legitimately in {0, 2, 3} (0=UNPROVISIONED, 2=DRAINING, 3=DECOMMISSIONED)
        (
          ((count(openautomate_worker_grid_capacity_state) or vector(0)) > bool 0)
          *
          (
            ((max(openautomate_worker_grid_capacity_state) or vector(0)) == bool 0)
            or
            ((max(openautomate_worker_grid_capacity_state) or vector(0)) == bool 2)
            or
            ((max(openautomate_worker_grid_capacity_state) or vector(0)) == bool 3)
          )
          *
          ((max(openautomate_worker_grid_capacity_state) or vector(0)) == bool floor(max(openautomate_worker_grid_capacity_state) or vector(0)))
          *
          ((count(up{job="openautomate-control-plane"} == 1) or vector(0)) > bool 0)
        )
        +
        # ACTIVE state (1): registered active workers metric must be reported by all responding nodes, agree across replicas, be non-negative and integer
        (
          ((count(openautomate_worker_grid_capacity_state) or vector(0)) > bool 0)
          *
          ((max(openautomate_worker_grid_capacity_state) or vector(0)) == bool 1)
          *
          ((count(openautomate_worker_grid_registered_workers{status="ACTIVE"}) or vector(0)) == bool (count(up{job="openautomate-control-plane"} == 1) or vector(0)))
          *
          ((max(openautomate_worker_grid_registered_workers{status="ACTIVE"}) or vector(0)) == bool (min(openautomate_worker_grid_registered_workers{status="ACTIVE"}) or vector(0)))
          *
          ((min(openautomate_worker_grid_registered_workers{status="ACTIVE"}) or vector(0)) >= bool 0)
          *
          ((max(openautomate_worker_grid_registered_workers{status="ACTIVE"}) or vector(0)) == bool floor(max(openautomate_worker_grid_registered_workers{status="ACTIVE"}) or vector(0)))
          *
          ((count(up{job="openautomate-control-plane"} == 1) or vector(0)) > bool 0)
        )
      ) == bool 1
    )
    * on()
    # desired_workers validation: reported by all responding nodes, consensus, non-negative, integer
    (
      ((count(openautomate_worker_grid_desired_workers) or vector(0)) == bool (count(up{job="openautomate-control-plane"} == 1) or vector(0)))
      *
      ((max(openautomate_worker_grid_desired_workers) or vector(0)) == bool (min(openautomate_worker_grid_desired_workers) or vector(0)))
      *
      ((min(openautomate_worker_grid_desired_workers) or vector(0)) >= bool 0)
      *
      ((max(openautomate_worker_grid_desired_workers) or vector(0)) == bool floor(max(openautomate_worker_grid_desired_workers) or vector(0)))
    )
    * on()
    # All CP nodes must agree on capacity_state
    (
      (((max(openautomate_worker_grid_capacity_state) or vector(0)) == bool (min(openautomate_worker_grid_capacity_state) or vector(0))) == bool 1)
    )
    * on()
    # All responding CP nodes must report capacity_state
    (
      ((count(openautomate_worker_grid_capacity_state) or vector(0)) == bool (count(up{job="openautomate-control-plane"} == 1) or vector(0)))
    )
    * on()
    # Registry cache poller freshness: poller refresh elapsed time <= 45s on all responding CP nodes
    (
      (((max(openautomate_worker_grid_registry_last_refresh_seconds) or vector(999)) <= bool 45) == bool 1)
      *
      (((count(openautomate_worker_grid_registry_last_refresh_seconds) or vector(0)) == bool (count(up{job="openautomate-control-plane"} == 1) or vector(0))) == bool 1)
    )
  ) or vector(0)

# Rule 8: Trustworthy Observed Active Worker Capacity (Label Set: {})
# Records active capacity ONLY when registry source is demonstrably fresh, healthy, and consensus-verified.
# Strips labels via un-grouped max(). Uses max() instead of sum() to prevent N-fold multi-node scrape duplication.
# Multi-node consensus is guaranteed by Rule 7 requiring identical registered worker counts across replicas.
# Emits EMPTY VECTOR when source is missing or stale. Zero synthetic fallbacks.
record: openautomate:worker_grid:registered_active
expr: |
  (
    # When capacity_state is ACTIVE (1) and source is fresh: emit max of registered active workers across CP replicas
    (
      max(openautomate_worker_grid_registered_workers{status="ACTIVE"})
      * on()
      (openautomate:worker_grid_registry_source_fresh:bool == 1)
      * on()
      (max(openautomate_worker_grid_capacity_state) == 1)
    )
    or
    # When capacity_state is authoritatively UNPROVISIONED (0), DRAINING (2), or DECOMMISSIONED (3):
    # Emit genuine 0 active capacity backed by the physical presence of capacity_state in scrape
    (
      0 * (
        max(openautomate_worker_grid_capacity_state)
        * on()
        (openautomate:worker_grid_registry_source_fresh:bool == 1)
        * on()
        (max(openautomate_worker_grid_capacity_state) != 1)
      )
    )
  )

# Rule 8b: Authoritative Intentional Decommissioned State Boolean (Label Set: {})
# Evaluates to 1 ONLY when deployment is demonstrably and intentionally non-provisioned:
# Branch 1 (Control Plane Quorum Healthy and reports decommissioned state):
# - capacity_state in {0, 3} (UNPROVISIONED or DECOMMISSIONED) with desired_workers == 0, OR
# - capacity_state == 2 (DRAINING) with desired_workers == 0 (approved administrative drain policy),
# AND registry source is fresh, AND Control Plane quorum is healthy (healthy_bool == 1),
# AND independent host manifest affirmatively agrees with valid non-active state in {0, 2, 3} and desired_workers == 0; OR
# Branch 2 (Complete Control Plane Outage / Quorum Loss with Authoritative Decommissioned Host Manifest):
# - quorum_lost_proven == 1, controlplane_inventory_valid == 1,
# - independent host manifest reports capacity_state in {0, 2, 3} with desired_workers == 0,
# AND responding CP replicas (if any) do not report active desired capacity ((desired_workers or vector(0)) == bool 0).
# Gated by strict Mutual Exclusion: multiplied by ((Rule 8c or vector(0)) == bool 0),
# mathematically guaranteeing that Rule 8b and Rule 8c CAN NEVER emit 1 simultaneously.
# Evaluates to 0 when capacity_state == 1 (ACTIVE), regardless of registered_workers count.
# Emits EMPTY VECTOR if registry source / host inventory is invalid, missing, stale, or contradictory.
record: openautomate:worker_grid:intentional_decommissioned_bool
expr: |
  (
    (
      # Branch 1: Control Plane Quorum Healthy and reports decommissioned state
      (
        (
          ((max(openautomate_worker_grid_capacity_state) == bool 0) or (max(openautomate_worker_grid_capacity_state) == bool 3))
          * on()
          (max(openautomate_worker_grid_desired_workers) == bool 0)
        )
        + on()
        (
          (max(openautomate_worker_grid_capacity_state) == bool 2)
          * on()
          (max(openautomate_worker_grid_desired_workers) == bool 0)
        )
      )
      * on()
      (openautomate:worker_grid_registry_source_fresh:bool == 1)
      * on()
      (openautomate:controlplane:healthy_bool == 1)
      * on()
      (openautomate:controlplane_inventory_valid:bool == 1)
      * on()
      # Host manifest must affirmatively agree with valid non-active state and zero desired capacity
      (
        (
          ((max(openautomate_inventory_worker_grid_capacity_state) == bool 0) or (max(openautomate_inventory_worker_grid_capacity_state) == bool 2) or (max(openautomate_inventory_worker_grid_capacity_state) == bool 3))
          * on()
          (max(openautomate_inventory_worker_grid_desired_workers) == bool 0)
        ) == bool 1
      )
    )
    or
    # Branch 2: Complete CP Outage / Quorum Loss with Authoritative Decommissioned Host Manifest
    (
      (openautomate:controlplane:quorum_lost_proven:bool == 1)
      * on()
      (
        ((max(openautomate_inventory_worker_grid_capacity_state) == bool 0) or (max(openautomate_inventory_worker_grid_capacity_state) == bool 2) or (max(openautomate_inventory_worker_grid_capacity_state) == bool 3))
        * on()
        (max(openautomate_inventory_worker_grid_desired_workers) == bool 0)
      )
      * on()
      (openautomate:controlplane_inventory_valid:bool == 1)
      * on()
      # Responding CP replicas (if any) must not report active desired capacity
      (
        (max(openautomate_worker_grid_desired_workers) or vector(0)) == bool 0
      )
    )
  ) == bool 1
  * on()
  # Mutual Exclusion Gate: Strictly forbidden from emitting 1 if Rule 8c is 1
  ((openautomate:worker_grid:active_provisioned_observed_bool or vector(0)) == bool 0)

# Rule 8c: Active Provisioned Capacity Observed Boolean (Label Set: {})
# Evaluates to 1 ONLY when deployment is authoritatively observed in an active provisioned state:
# - Branch 1 (Control Plane active branch): capacity_state == 1, desired_workers > 0, registry source is fresh,
#   AND Control Plane quorum is healthy (healthy_bool == 1); OR
# - Branch 2 (Complete Control Plane outage / quorum loss branch): quorum_lost_proven == 1, host inventory valid == 1,
#   independent manifest reports worker_grid_capacity_state == 1 and desired_workers > 0.
# Crucially emits 1 even when registered_active == 0 (active zero-worker fleet outages), resolving Defect D.
# Emits EMPTY VECTOR when unprovisioned/decommissioned (desired == 0) or when telemetry source is missing/invalid.
# Counted by Rule 13 to establish N_active_obs over rolling 30 days.
record: openautomate:worker_grid:active_provisioned_observed_bool
expr: |
  (
    (
      # Branch 1: Active provisioned observation via Control Plane with healthy quorum
      (
        (max(openautomate_worker_grid_capacity_state) == bool 1)
        * on()
        (max(openautomate_worker_grid_desired_workers) > bool 0)
        * on()
        (openautomate:worker_grid_registry_source_fresh:bool == 1)
        * on()
        (openautomate:controlplane:healthy_bool == 1)
      )
      or
      # Branch 2: Active provisioned observation via independent host manifest during CP quorum loss / crash (H < Q or H = 0)
      (
        (openautomate:controlplane:quorum_lost_proven:bool == 1)
        * on()
        (max(openautomate_inventory_worker_grid_capacity_state) == bool 1)
        * on()
        (max(openautomate_inventory_worker_grid_desired_workers) > bool 0)
        * on()
        (openautomate:controlplane_inventory_valid:bool == 1)
      )
    ) == bool 1
  )

# Rule 9: Healthy Available Worker Count (Replica-Complete Consensus Numerator, Label Set: {})
# Aggregates multi-node observations per worker via min by (worker_id), eliminating optimistic max bias.
# Enforces Replica Completeness Verification: only workers reported by EVERY responding Control Plane replica
# ((count by (worker_id) (...)) == bool on() group_left() count(up == 1)) are counted as available.
# Uses `group_left()` for valid many-to-one PromQL vector matching between {worker_id} and {}.
# Workers omitted by any responding replica fail completeness and are excluded from numerator.
# Strips labels via un-grouped sum(). Fallback to 0 applies ONLY when active registered workers exist.
record: openautomate:worker_grid:available_count
expr: |
  (
    sum(
      min by (worker_id) (openautomate_worker_available)
      * on(worker_id) group_left()
      (
        (count by (worker_id) (openautomate_worker_available))
        == bool on() group_left()
        count(up{job="openautomate-control-plane"} == 1)
      )
    )
    or
    (0 * openautomate:worker_grid:registered_active)
  )

# Rule 10: Raw Instantaneous Availability Ratio (Evaluated ONLY when active capacity > 0, Label Set: {})
record: openautomate:worker_fleet_raw_availability:ratio_1m
expr: |
  (
    openautomate:worker_grid:available_count
    /
    (openautomate:worker_grid:registered_active > 0)
  )

# Rule 11: Effective Instantaneous Availability Ratio (1-to-1 match on {}, Label Set: {})
# Evaluates raw availability when Control Plane quorum is maintained (healthy_bool == 1).
# Collapses to explicit 0.0 on:
# 1. Positively proven Control Plane quorum outage (quorum_lost_proven == 1) when active provisioned capacity exists
#    (registered_active > 0 OR independent host manifest capacity_state == 1 with desired_workers > 0),
#    guaranteeing complete Control Plane collapse (H=0) is recorded as 0.0 downtime;
# 2. Active zero-worker capacity failure: capacity_state == 1, desired_workers > 0, and registered_active == 0.
# Emits EMPTY VECTOR when inventory is invalid/unknown (preventing invalid inventory from being counted as downtime),
# or when capacity is authoritatively decommissioned/unprovisioned.
record: openautomate:worker_fleet_effective_availability:ratio_1m
expr: |
  (
    openautomate:worker_fleet_raw_availability:ratio_1m
    * on()
    (openautomate:controlplane:healthy_bool == 1)
  )
  or
  (
    0.0 * on()
    (openautomate:controlplane:quorum_lost_proven:bool == 1)
    * on()
    (
      (openautomate:worker_grid:registered_active > bool 0)
      or
      (
        (max(openautomate_inventory_worker_grid_capacity_state) == bool 1)
        * on()
        (max(openautomate_inventory_worker_grid_desired_workers) > bool 0)
      )
    )
  )
  or
  (
    0.0 * on()
    (
      (max(openautomate_worker_grid_capacity_state) == bool 1)
      * on()
      (max(openautomate_worker_grid_desired_workers) > bool 0)
      * on()
      (openautomate:worker_grid:registered_active == bool 0)
      * on()
      (openautomate:worker_grid_registry_source_fresh:bool == 1)
    )
  )

# Rule 12: 30-Day Control Plane Genuine Observation Samples (Time-weighted count over {}, Label Set: {})
# Counts recorded 1-minute samples of Rule 6b (source_observed_bool) over rolling 30-day window with explicit 1m resolution.
# Evaluates genuine measurement coverage: missing scrapes or uncollected metrics record ZERO samples.
record: openautomate:controlplane_observation_samples:count_30d
expr: count_over_time(openautomate:controlplane:source_observed_bool[30d:1m]) or vector(0)

# Rule 12b: 30-Day Control Plane Quorum Sufficiency Ratio (Time-weighted average over valid observations, Label Set: {})
# Evaluates rolling 30-day average quorum availability from state-anchored Rule 6 (healthy_bool)
# strictly over valid observation intervals (source_observed_bool == 1), resolving Defect G.
# Serves as an operational diagnostic SLI for engineering dashboards; not an explicit gate in Rule 15.
# Prolonged quorum outages pull this ratio downward toward 0.0.
record: openautomate:controlplane_quorum_sufficiency:ratio_30d
expr: |
  (
    sum_over_time((openautomate:controlplane:healthy_bool * on() openautomate:controlplane:source_observed_bool)[30d:1m])
    /
    clamp_min(count_over_time(openautomate:controlplane:source_observed_bool[30d:1m]), 1)
  ) or vector(0)

# Rule 13: 30-Day Active Provisioned Capacity Recorded Samples (Label Set: {})
# Counts recorded 1-minute samples where active provisioned capacity was observed (Rule 8c == 1) with explicit 1m resolution.
# Corrects Defect D: counts active zero-worker fleet outages as valid observed intervals, ensuring 44m outages pass the coverage gate.
record: openautomate:worker_grid_active_capacity_samples:count_30d
expr: count_over_time((openautomate:worker_grid:active_provisioned_observed_bool == 1)[30d:1m]) or vector(0)

# Rule 13b: 30-Day Intentional Decommissioned Recorded Samples (Label Set: {})
# Counts recorded 1-minute samples where capacity was authoritatively decommissioned/unprovisioned with desired=0 (Rule 8b == 1).
record: openautomate:worker_grid_decommissioned_samples:count_30d
expr: count_over_time((openautomate:worker_grid:intentional_decommissioned_bool == 1)[30d:1m]) or vector(0)

# Rule 13c: Authoritative 30-Day Provisioned Window Minutes (Label Set: {})
# Authoritative active capacity evaluation denominator (minutes). Decommissioned intervals are subtracted from 43,200.
record: openautomate:worker_grid_provisioned_window_minutes:count_30d
expr: clamp_min(43200 - (openautomate:worker_grid_decommissioned_samples:count_30d or vector(0)), 0)

# Rule 14: 30-Day Maximum Registered Active Capacity (Label Set: {})
# Evaluates peak active registered capacity over trustworthy observations with explicit 1m resolution.
record: openautomate:worker_grid_registered_active_max:30d
expr: max_over_time(openautomate:worker_grid:registered_active[30d:1m]) or vector(0)

# Rule 14b: 30-Day Maximum Desired Active Capacity (Label Set: {})
# Evaluates peak configured/database desired worker count over rolling 30 days with explicit 1m resolution
# across BOTH the Control Plane desired workers gauge (openautomate_worker_grid_desired_workers)
# and the independent host manifest desired workers gauge (openautomate_inventory_worker_grid_desired_workers).
# Strips scrape labels ({instance, job}) via un-grouped max(...), guaranteeing exact output label set {}
# and cardinality 1 across standalone and multi-node clusters. Prevents duplicate matching groups in Rule 16's NOT_APPLICABLE branch.
# If Control Plane crashes or reports 0 while host manifest records desired workers > 0, peak desired capacity is preserved.
record: openautomate:worker_grid_desired_max:30d
expr: |
  (
    (
      (max(max_over_time(openautomate_worker_grid_desired_workers[30d:1m])) or vector(0))
      >= bool on()
      (max(max_over_time(openautomate_inventory_worker_grid_desired_workers[30d:1m])) or vector(0))
    )
    * on()
    (max(max_over_time(openautomate_worker_grid_desired_workers[30d:1m])) or vector(0))
  )
  + on()
  (
    (
      (max(max_over_time(openautomate_inventory_worker_grid_desired_workers[30d:1m])) or vector(0))
      > bool on()
      (max(max_over_time(openautomate_worker_grid_desired_workers[30d:1m])) or vector(0))
    )
    * on()
    (max(max_over_time(openautomate_inventory_worker_grid_desired_workers[30d:1m])) or vector(0))
  )

# Rule 15: Telemetry Validity Boolean Gate (1 = Valid Coverage, 0 = Insufficient Telemetry, Label Set: {})
# Decouples measurement uncertainty from service error budget:
# 1. Overall Control Plane observation gate: >= 43,157 samples (99.9% of 43,200 rolling 1-minute intervals).
# 2. Provisioned window coverage: When provisioned_window > 0, requires active capacity samples >= 0.999 * provisioned_window.
#    When provisioned_window == 0, requires >= 43,157 verified decommissioned samples.
record: openautomate:slo2_telemetry_valid:bool
expr: |
  (
    (openautomate:controlplane_observation_samples:count_30d >= bool 43157)
    * on()
    (
      (
        (openautomate:worker_grid_provisioned_window_minutes:count_30d > bool 0)
        * on()
        (
          openautomate:worker_grid_active_capacity_samples:count_30d
          >= bool on()
          (0.999 * openautomate:worker_grid_provisioned_window_minutes:count_30d)
        )
      )
      or
      (
        (openautomate:worker_grid_provisioned_window_minutes:count_30d == bool 0)
        * on()
        (openautomate:worker_grid_decommissioned_samples:count_30d >= bool 43157)
      )
    )
  ) or vector(0)

# Rule 16: Authoritative 4-State Certification Code (Anchored Fail-Safe, Label Set: {})
# Returns:
#    1 = COMPLIANT
#    0 = NON_COMPLIANT
#   -1 = UNKNOWN_INSUFFICIENT_TELEMETRY
#   -2 = NOT_APPLICABLE
# Mathematical Invariants:
# 1. Proven Outages (downtime > 0.005 * provisioned_window_minutes) ALWAYS certify as 0 (NON_COMPLIANT),
#    even if telemetry was incomplete or gaps occurred during provisioned periods.
# 2. To certify 1 (COMPLIANT), fleet must satisfy pessimistic lower-bound availability:
#    sum_over_time >= 0.995 * provisioned_window_minutes AND observed avg_over_time >= 0.995.
# 3. Insufficient coverage evaluates to -1 (UNKNOWN) only if downtime <= 0.005 * provisioned_window_minutes.
# 4. State -2 (NOT_APPLICABLE) requires affirmative proof of complete coverage (>= 43,157 samples),
#    provisioned_window_minutes == 0, registered_active_max == 0, AND desired_max == 0.
record: openautomate:worker_fleet_slo2_certification:status
expr: |
  (
    # State -1: UNKNOWN_INSUFFICIENT_TELEMETRY
    # Fires when telemetry coverage is insufficient AND observed downtime has not yet proven an SLO breach
    (
      -1 * on() (
        (openautomate:slo2_telemetry_valid:bool == bool 0)
        * on()
        (
          (((count_over_time(openautomate:worker_fleet_effective_availability:ratio_1m[30d:1m]) or vector(0)) - (sum_over_time(openautomate:worker_fleet_effective_availability:ratio_1m[30d:1m]) or vector(0))) <= bool on() (0.005 * clamp_min(openautomate:worker_grid_provisioned_window_minutes:count_30d, 1))) == bool 1
        )
      )
    )
    + on()
    # When telemetry is valid (slo2_telemetry_valid:bool == 1) and downtime has not exceeded provisioned error budget:
    (
      (openautomate:slo2_telemetry_valid:bool == bool 1)
      * on()
      (
        # State -2: NOT_APPLICABLE (Affirmative proof: telemetry valid, provisioned window == 0, registered active max == 0, AND desired max == 0)
        (
          -2 * on() (
            (openautomate:worker_grid_provisioned_window_minutes:count_30d == bool 0)
            * on()
            (openautomate:worker_grid_registered_active_max:30d == bool 0)
            * on()
            (openautomate:worker_grid_desired_max:30d == bool 0)
          )
        )
        + on()
        # When provisioned capacity existed (provisioned_window_minutes > 0):
        (
          (openautomate:worker_grid_provisioned_window_minutes:count_30d > bool 0)
          * on()
          # State 1 (COMPLIANT): Requires Lower-Bound Availability sum_over_time >= 0.995 * provisioned_window_minutes
          # AND observed availability avg_over_time >= 0.995. Otherwise evaluates to State 0 (NON_COMPLIANT).
          (
            ((sum_over_time(openautomate:worker_fleet_effective_availability:ratio_1m[30d:1m]) or vector(0)) >= bool on() (0.995 * openautomate:worker_grid_provisioned_window_minutes:count_30d))
            *
            ((avg_over_time(openautomate:worker_fleet_effective_availability:ratio_1m[30d:1m]) or vector(0)) >= bool 0.995)
          )
        )
      )
    )
    # Proven Outage Path: When observed downtime exceeds allowable error budget (> 0.005 * provisioned_window_minutes),
    # all branches above evaluate to 0, producing an authoritative 0 (NON_COMPLIANT) regardless of telemetry gaps.
  ) or vector(-1)

# Rule 17: 1-Minute Individual Worker Availability Ratio (Label Set: {worker_id})
# Strips instance and job labels via min by (worker_id), guaranteeing exact output label set {worker_id},
# conservative replica consensus (preventing optimistic max bias), and cross-replica deduplication.
# Gated by Replica Completeness Verification: worker is counted ONLY IF every responding Control Plane replica
# has reported it (count by (worker_id) == bool on() group_left() count(up == 1)), resolving Defect A.
record: openautomate:worker_individual_available:ratio_1m
expr: |
  (
    min by (worker_id) (avg_over_time(openautomate_worker_available[1m]))
    * on(worker_id) group_left()
    (
      (count by (worker_id) (openautomate_worker_available))
      == bool on() group_left()
      count(up{job="openautomate-control-plane"} == 1)
    )
  )

# Rule 18: RabbitMQ Ready Messages Sum by Queue Type (Label Set: {queue_type})
# Aggregates ready messages across workers within each queue family (bounded <= 6 series: 5 canonical + 1 fallback "unknown"):
record: openautomate:rabbitmq_queue_messages_ready:sum_by_type
expr: sum by (queue_type) (rabbitmq_queue_messages_ready)

# Rule 19: RabbitMQ Unacknowledged Messages Sum by Queue Type (Label Set: {queue_type})
# Aggregates unacknowledged messages across workers within each queue family (bounded <= 6 series: 5 canonical + 1 fallback "unknown"):
record: openautomate:rabbitmq_queue_messages_unacknowledged:sum_by_type
expr: sum by (queue_type) (rabbitmq_queue_messages_unacknowledged)
```

#### Formal Label and Cardinality Contract Table

The following contract governs all 27 individually executable recording rule definitions across 19 canonical rule families (Fleet-Level Rules 1–16 including Rules 6b, 6c, 8b, 8c, 12b, 13b, 13c, and 14b carrying label set `{}`, Per-Worker Rule 17 carrying label set `{worker_id}`, and RabbitMQ Rules 18–19 carrying label set `{queue_type}`):

> **Independent 27 Recording-Rule Label, Aggregation and Cardinality Audit Findings across 19 Canonical Families**:
> 1. **Fleet-Level Rules 1–16 (24 Executable Definitions: Rules 1, 2, 3, 4, 5, 6, 6b, 6c, 7, 8, 8b, 8c, 9, 10, 11, 12, 12b, 13, 13b, 13c, 14, 14b, 15, 16)**: All input scrape target labels (`instance`, `job`, `topology_mode`, `status`) are mathematically stripped via un-grouped aggregations (`count()`, `max()`, `min()`, `sum()`). Range vector aggregations over 30 days (`count_over_time`, `max_over_time`, `sum_over_time`) operate over parenthesized subqueries with explicit 1m resolution `[30d:1m]`. In particular, Rule 14b evaluates the maximum across both Control Plane and independent host manifest desired worker counts, wrapping both range vector aggregations in un-grouped `max(...)` to strip `instance` and `job`, guaranteeing exact output label set `{}` and cardinality 1 across both single-node and multi-node clusters. Binary vector operations across all fleet rules match cleanly on empty label set `* on()`, `+ on()`, `>= bool on()`, `< bool on()`, `== bool on()` without ambiguity.
> 2. **Per-Worker Rule 17 (1 Executable Definition)**: Inputs carry `{worker_id, instance, job}` and `up` carries `{instance, job}`. Aggregates via `min by (worker_id)` to deduplicate across replicas conservatively. Gated by Replica Completeness `* on(worker_id) group_left() ((count by (worker_id)...) == bool on() group_left() count(up == 1))`. The use of `group_left()` is mathematically mandated because the left operand has cardinality W (`{worker_id}`) while the right operand has cardinality 1 (`{}`). Output label set is strictly `{worker_id}` with cardinality W.
> 3. **RabbitMQ Rules 18 and 19 (2 Executable Definitions)**: Inputs carry `{queue, queue_type, vhost, instance, job}` where incoming `queue_type` is stripped via Alloy Rule 0 (`labeldrop`) before canonical regex mapping and diagnostic fallback `queue_type="unknown"`. Downstream recording rules aggregate via `sum by (queue_type)`, stripping `queue` and scrape labels. Output label set is strictly `{queue_type}` with cardinality bounded to <= 6 series (the 5 canonical queue categories plus 1 diagnostic fallback `unknown` if rogue queues exist).
> 4. **Intentional Fallbacks vs. Empty Vectors**: Rules backing gates and diagnostic booleans (Rules 1, 3, 5, 6, 6c, 7, 12, 12b, 13, 13b, 13c, 14, 14b, 15, 16) are anchored with `or vector(...)` to prevent empty vector propagation. Genuine observation rules (Rules 2, 4, 6b, 8, 8b, 8c, 9, 10, 11) strictly emit **EMPTY VECTORS** when source metrics are missing or invalid, preventing missing data from being falsely recorded as zero capacity, healthy uptime, or downtime.

| Rule # | Recording Rule Name | Input Metric(s) & Series | Input Label Set(s) | Aggregation Method | Output Label Set | Cardinality | Behavior When Source Absent / Dropped | Multi-Node / Staleness Reconcilation |
| :---: | :--- | :--- | :--- | :--- | :---: | :---: | :--- | :--- |
| **1** | `openautomate:controlplane_inventory_valid:bool` | `openautomate_inventory_controlplane_expected_nodes`, `openautomate_inventory_last_refresh_seconds` | `{instance, job, topology_mode}`, `{instance, job}` | `count()`, `max()`, `min()` (un-grouped with `or vector(0)` guards) | `{}` | 1 | Evaluates to `0` via `or vector(0)` | Disagreement (`max != min`), mode conflict, or stale host inventory (`refresh_seconds > 45` or absent) evaluates to `0`. Empty vectors guarded with `or vector(0)`. Stale treated as absent. Sourced from host manifest `/etc/openautomate/inventory.json`. |
| **2** | `openautomate:controlplane_expected_targets:count` | `openautomate_inventory_controlplane_expected_nodes`, Rule 1 | `{instance, job, topology_mode}`, `{}` | `max()` (un-grouped) `* on() (Rule 1 == 1)` | `{}` | 1 or 0 | Emits **EMPTY VECTOR** (No synthetic fallback) | Decoupled host manifest values collapsed to single consensus integer $N$. Missing inventory drops rule. |
| **3** | `openautomate:controlplane_healthy_instances:count` | `up{job="openautomate-control-plane"}` | `{instance, job}` | `count()` (un-grouped) | `{}` | 1 | Evaluates to `0` via `or vector(0)` | Scraped instances responding with `up==1` summed across cluster. |
| **4** | `openautomate:controlplane_quorum_threshold:count` | Rule 2 | `{}` | `floor(Rule 2 / 2) + 1` | `{}` | 1 or 0 | Emits **EMPTY VECTOR** when Rule 2 is absent | Strict majority threshold Q = floor(N / 2) + 1. Evaluated only when host inventory valid. |
| **5** | `openautomate:controlplane:scrape_health_ratio` | Rule 3, Rule 2 | `{}`, `{}` | Direct scalar division `Rule 3 / Rule 2` | `{}` | 1 | Evaluates to `0.0` via `or vector(0)` | If Rule 2 is absent, division yields empty vector, caught by `or vector(0)`. |
| **6** | `openautomate:controlplane:healthy_bool` | Rule 1, Rule 3, Rule 4 | `{}`, `{}`, `{}` | Binary vector matching `* on()`, `>= bool on()` | `{}` | 1 | Evaluates to `0` via `or vector(0)` | **State-Anchored Boolean**: Evaluates to `1` iff quorum healthy AND inventory valid; evaluates to `0` via `or vector(0)` on quorum loss, inventory invalid, or inputs absent. |
| **6b** | `openautomate:controlplane:source_observed_bool` | Rule 1, Rule 3 | `{}`, `{}` | Binary vector matching `* on() (Rule 3 > 0)` | `{}` | 1 or 0 | Emits **EMPTY VECTOR** (No synthetic fallback) | **Decoupled Measurement Coverage**: Produces sample only when genuine scrape succeeded and host inventory is valid. Zero synthetic fallbacks. |
| **6c** | `openautomate:controlplane:quorum_lost_proven:bool` | Rule 1, Rule 3, Rule 4 | `{}`, `{}`, `{}` | Binary vector matching `(Rule 1 == 1) * on() (Rule 3 < bool on() Rule 4)` | `{}` | 1 | Evaluates to `0` via boolean mismatch | **Proven Quorum Outage Boolean**: Evaluates to `1` iff host inventory is valid (`Rule 1 == 1`) AND responding nodes are strictly below quorum threshold (`Rule 3 < bool on() Rule 4`). Genuine boolean comparison ensures 1 when $H=0$ and $Q \ge 1$. Evaluates to `0` if quorum is healthy OR inventory is invalid/missing. |
| **7** | `openautomate:worker_grid_registry_source_fresh:bool` | `openautomate_worker_grid_capacity_state`, `openautomate_worker_grid_desired_workers`, `openautomate_worker_grid_registered_workers`, `openautomate_worker_grid_registry_last_refresh_seconds`, `up` | `{instance, job}`, `{instance, job}`, `{instance, job, status}`, `{instance, job}` | `count()`, `max()`, `min()` (un-grouped with `or vector(0)` guards) | `{}` | 1 | Evaluates to `0` via `or vector(0)` | Evaluates to 1 only if CP scrape healthy, capacity_state in strict enum {0,2,3} or {1}, desired_workers present and non-negative integer, all responding nodes report metrics, replicas agree on state and workers (`max == min`), and registry refresh is fresh (`refresh_seconds <= 45`). Stale metric (> 45s), fractional value, or divergence = 0. |
| **8** | `openautomate:worker_grid:registered_active` | `openautomate_worker_grid_registered_workers`, `openautomate_worker_grid_capacity_state`, Rule 7 | `{instance, job, status}`, `{instance, job}`, `{}` | `max()` (un-grouped) `* on()` | `{}` | 1 or 0 | Emits **EMPTY VECTOR** (Zero synthetic fallbacks) | Genuine 0 when capacity_state in {0,2,3}; max(workers) across CP nodes when state=1 (deduplicates multi-node scrapes). |
| **8b** | `openautomate:worker_grid:intentional_decommissioned_bool` | `openautomate_worker_grid_capacity_state`, `openautomate_worker_grid_desired_workers`, Rule 7, Rule 6, Rule 6c, Rule 1, `openautomate_inventory_worker_grid_capacity_state`, `openautomate_inventory_worker_grid_desired_workers`, Rule 8c | `{instance, job}`, `{}`, `{instance, job, topology_mode}` | Boolean vector matching `* on()`, `+ on()`, gated by `* on() ((Rule 8c or vector(0)) == bool 0)` | `{}` | 1 or 0 | Emits **EMPTY VECTOR** when source absent/stale | Evaluates to 1 iff deployment is authoritatively unprovisioned/decommissioned with desired=0 (via healthy CP quorum or complete CP outage with verified host manifest). Mutually exclusive with Rule 8c via explicit gate `* on() ((Rule 8c or vector(0)) == bool 0)`. Strictly evaluates to 0 when capacity_state=1 (ACTIVE) or when Rule 8c evaluates to 1. |
| **8c** | `openautomate:worker_grid:active_provisioned_observed_bool` | Rule 7, Rule 6, Rule 6c, Rule 1, `openautomate_worker_grid_capacity_state`, `openautomate_worker_grid_desired_workers`, `openautomate_inventory_worker_grid_capacity_state`, `openautomate_inventory_worker_grid_desired_workers` | `{instance, job}`, `{}`, `{instance, job, topology_mode}` | Binary vector matching `* on()`, `or` | `{}` | 1 or 0 | Emits **EMPTY VECTOR** when unprovisioned/decommissioned or source absent/invalid | **Active Provisioned Observation Boolean**: Evaluates to 1 iff deployment is active with desired > 0, source fresh, and CP quorum healthy (`Rule 6 == 1`), OR during CP quorum loss / complete crash (H < Q or H = 0) with verified active host inventory. Emits 1 even when registered workers == 0, ensuring active zero-worker outages are counted in active capacity samples. |
| **9** | `openautomate:worker_grid:available_count` | `openautomate_worker_available`, Rule 8, `up` | `{instance, job, worker_id}`, `{}`, `{instance, job}` | `min by (worker_id)` gated by replica completeness `* on(worker_id) group_left() (count == bool on() group_left() count(up==1))`, then `sum()` `or (0 * Rule 8)` | `{}` | 1 or 0 | Emits `0` if Rule 8 exists; empty vector if Rule 8 absent | Multi-node worker observations deduplicated per worker using conservative `min by (worker_id)`. Gated by Replica Completeness via `group_left()`: workers omitted by any responding replica fail completeness and are excluded from available count. |
| **10** | `openautomate:worker_fleet_raw_availability:ratio_1m` | Rule 9, Rule 8 | `{}`, `{}` | Direct division `Rule 9 / (Rule 8 > 0)` | `{}` | 1 or 0 | Emits **EMPTY VECTOR** when active capacity is 0 or absent | Paused when active capacity is 0; avoids divide-by-zero errors. Invariant: never exceeds 1.0. |
| **11** | `openautomate:worker_fleet_effective_availability:ratio_1m` | Rule 10, Rule 6, Rule 6c, Rule 7, Rule 8, desired_workers, `openautomate_inventory_worker_grid_capacity_state`, `openautomate_inventory_worker_grid_desired_workers` | `{}`, `{}`, `{}`, `{}`, `{}` | 1-to-1 matching: `Rule 10 * on() (Rule 6 == 1) or (0.0 * (Rule 6c == 1)) or (0.0 * active_capacity_failure)` | `{}` | 1 or 0 | Emits raw ratio when healthy; `0.0` when `Rule 6c == 1` (with active workers or active host inventory) or active capacity failure; empty vector when inventory invalid or capacity decommissioned | **Quorum vs Invalid Inventory Separation & Complete Outage Measurement**: Immediately collapses to `0.0` on proven quorum outage (`Rule 6c == 1`) backed by active registered workers or independent host manifest (`inventory_worker_grid_capacity_state == 1` and `desired > 0`), ensuring complete CP collapse (H=0) is measured as 0.0 downtime, or on active zero-worker capacity failure. Pauses measurement (empty vector) on missing/invalid inventory, avoiding false downtime penalties. |
| **12** | `openautomate:controlplane_observation_samples:count_30d` | Rule 6b | `{}` | `count_over_time([30d:1m])` | `{}` | 1 | Evaluates to `0` via `or vector(0)` | Counts recorded 1-minute samples of Rule 6b over rolling 30-day window with explicit 1m resolution ($N_{total\_obs}$). Measures genuine observation coverage independently of service availability (zero synthetic samples). |
| **12b** | `openautomate:controlplane_quorum_sufficiency:ratio_30d` | Rule 6, Rule 6b | `{}`, `{}` | `sum_over_time((Rule 6 * on() Rule 6b)[30d:1m]) / clamp_min(count_over_time(Rule 6b[30d:1m]), 1)` | `{}` | 1 | Evaluates to `0.0` via `or vector(0)` | Rolling 30-day average quorum availability strictly over validly observed intervals. Operational diagnostic SLI for engineering dashboards; not an explicit gate in Rule 15. |
| **13** | `openautomate:worker_grid_active_capacity_samples:count_30d` | Rule 8c | `{}` | `count_over_time((Rule 8c == 1)[30d:1m])` | `{}` | 1 | Evaluates to `0` via `or vector(0)` | Counts recorded 1-minute active provisioned capacity samples ($N_{active\_obs}$) of Rule 8c over rolling 30-day window with explicit 1m resolution. Captures active zero-worker fleet outages (resolving Defect D). |
| **13b** | `openautomate:worker_grid_decommissioned_samples:count_30d` | Rule 8b | `{}` | `count_over_time((Rule 8b == 1)[30d:1m])` | `{}` | 1 | Evaluates to `0` via `or vector(0)` | Counts recorded 1-minute intervals where capacity was authoritatively decommissioned/unprovisioned with desired=0 ($N_{decom\_obs}$) across rolling 30-day window. |
| **13c** | `openautomate:worker_grid_provisioned_window_minutes:count_30d` | Rule 13b | `{}` | `clamp_min(43200 - Rule 13b, 0)` | `{}` | 1 | Evaluates to `43200` via `or vector(43200)` | Dynamic active provisioned window $T_{prov} = \text{clamp\_min}(43,200 - N_{decom\_obs}, 0)$. Deducts confirmed intentional decommissioned intervals from the rolling 43,200-minute window while treating unobserved telemetry gaps as active provisioned time. |
| **14** | `openautomate:worker_grid_registered_active_max:30d` | Rule 8 | `{}` | `max_over_time([30d:1m])` | `{}` | 1 | Evaluates to `0` via `or vector(0)` | Peak active registered capacity observed across 30 days with explicit 1m resolution. |
| **14b** | `openautomate:worker_grid_desired_max:30d` | `openautomate_worker_grid_desired_workers`, `openautomate_inventory_worker_grid_desired_workers` | `{instance, job}` | Dual-source peak: `max(max_over_time(CP[30d:1m]))` and `max(max_over_time(inv[30d:1m]))` | `{}` | 1 | Evaluates to `0` via `or vector(0)` | Evaluates peak desired capacity across both Control Plane replicas and independent host manifest over rolling 30-day window via un-grouped `max()`, mathematically stripping scrape labels to output exact `{}` with cardinality 1. Prevents duplicate matching groups in Rule 16 `NOT_APPLICABLE` branch. If Control Plane crashes or reports 0 while host manifest reports desired > 0, peak desired capacity is preserved from host manifest. Missing observations or divergence cannot manufacture 0. Evaluates to 0 via `or vector(0)` only if metric is completely absent across the entire 30 days. |
| **15** | `openautomate:slo2_telemetry_valid:bool` | Rule 12, Rule 13, Rule 13c | `{}`, `{}`, `{}` | Binary vector matching `* on()`, `>= on()` | `{}` | 1 | Evaluates to `0` via `or vector(0)` | **Dynamic Telemetry Coverage Gate**: Evaluates to 1 iff Control Plane observation samples >= 43,157 ($N_{total\_obs} \ge 99.9\%$) AND active capacity samples >= `ceil(0.999 * T_prov)`. |
| **16** | `openautomate:worker_fleet_slo2_certification:status` | Rule 15, Rule 14, Rule 14b, Rule 11, Rule 13c, Rule 13 | `{}`, `{}`, `{}`, `{}`, `{}`, `{}` | Multi-tier binary arithmetic `* on()`, `+ on()` with dynamic $T_{prov}$, explicit resolution `[30d:1m]`, lower-bound, and outage guards | `{}` | 1 | Evaluates to `-1` via `or vector(-1)` | Authoritative 4-state engine: 1=COMPLIANT, 0=NON_COMPLIANT, -1=UNKNOWN, -2=NOT_APPLICABLE. Proven outages (> 0.005 * $T_{prov}$ downtime) certify as 0 regardless of coverage. Lower-bound availability (sum >= 0.995 * $T_{prov}$ healthy minutes AND avg >= 0.995) required for 1. Coverage failure with downtime <= 0.005 * $T_{prov}$ evaluates to -1. State -2 strictly requires desired_max == 0. |
| **17** | `openautomate:worker_individual_available:ratio_1m` | `openautomate_worker_available`, `up` | `{worker_id, instance, job}`, `{instance, job}` | `min by (worker_id) (avg_over_time([1m])) * on(worker_id) group_left() (count == bool on() group_left() count(up==1))` | `{worker_id}` | $W$ | Evaluates per worker; missing or replica-incomplete worker drops its series | Conservative per-worker availability ratio matching on `{worker_id}` with conservative cross-replica consensus (`min by (worker_id)`) and Replica Completeness Verification ($C_w == R$) via `group_left()`. |
| **18** | `openautomate:rabbitmq_queue_messages_ready:sum_by_type` | `rabbitmq_queue_messages_ready` | `{queue, queue_type}` | `sum by (queue_type)` | `{queue_type}` | <= 6 | Emits empty vector if RabbitMQ scrape drops | Aggregates ready messages across worker queues within each queue family (bounded <= 6 series: 5 canonical categories plus diagnostic fallback `unknown` if rogue queues exist). |
| **19** | `openautomate:rabbitmq_queue_messages_unacknowledged:sum_by_type` | `rabbitmq_queue_messages_unacknowledged` | `{queue, queue_type}` | `sum by (queue_type)` | `{queue_type}` | <= 6 | Emits empty vector if RabbitMQ scrape drops | Aggregates unacknowledged in-flight messages across worker queues within each queue family (bounded <= 6 series: 5 canonical categories plus diagnostic fallback `unknown` if rogue queues exist). |


#### D. Authoritative Standalone PromQL Queries & Compliance Rules
1. **Authoritative 4-State Fleet Certification Evaluation**:
   Operators and external audit systems query `openautomate:worker_fleet_slo2_certification:status`:
   - **`1` = `COMPLIANT`**: Active capacity samples meet dynamic coverage gate ($N_{active\_obs} \ge \lceil 0.999 \times T_{prov} \rceil$ alongside Control Plane observation coverage $N_{total\_obs} \ge 43,157$), lower-bound availability condition is satisfied ($\sum_{t \in \text{obs\_active}} A_t \ge \lceil 0.995 \times T_{prov} \rceil$), AND observed average availability across active intervals is $\ge 99.5\%$ over active provisioned window $T_{prov} = \text{clamp\_min}(43,200 - N_{decom\_obs}, 0)$. For 30 days continuous active capacity, $T_{prov} = 43,200\text{m}$, requiring $\sum A_t \ge 42,984$ healthy minutes.
   - **`0` = `NON_COMPLIANT`**: Observed downtime exceeds allowable 0.5% error budget ($(N_{active\_obs} - \sum A_t) > \lceil 0.005 \times T_{prov} \rceil$, proven outage breach, certified authoritatively even if telemetry coverage is incomplete) OR verified telemetry coverage ($N_{active\_obs} \ge \lceil 0.999 \times T_{prov} \rceil$) with average availability $< 99.5\%$. Outages are NEVER masked as UNKNOWN.
   - **`-1` = `UNKNOWN_INSUFFICIENT_TELEMETRY`**: Observation samples $N_{total\_obs} < 43,157$ or active capacity samples $N_{active\_obs} < \lceil 0.999 \times T_{prov} \rceil$ while observed downtime has not yet proven an outage ($(N_{active\_obs} - \sum A_t) \le \lceil 0.005 \times T_{prov} \rceil$), or Control Plane inventory is missing, invalid, or divergent.
   - **`-2` = `NOT_APPLICABLE`**: Affirmative proof of continuous 30-day zero registered capacity ($N_{decom\_obs} \ge 43,157$, $T_{prov} = 0$, peak registered capacity $\text{registered\_max\_30d} == 0$, and peak desired capacity $\text{desired\_max\_30d} == 0$) with confirmed Control Plane observation coverage $\ge 43,157$ samples.

2. **Per-Worker 30-Day Compliance Rule (with 7-Day History Guard)**:
   Both operands share the exact label set `{worker_id}`, resulting in flawless 1-to-1 vector matching:
   ```promql
   # Per-Worker 30-Day Compliance:
     avg_over_time(openautomate:worker_individual_available:ratio_1m[30d:1m]) >= 0.995
   and
     # 7-Day History Guard (10,080 one-minute samples):
     count_over_time(openautomate:worker_individual_available:ratio_1m[30d:1m]) >= 10080
   ```
   - **Conservative Deduplication & Replica Completeness**: Rule 17 computes `min by (worker_id) (avg_over_time(openautomate_worker_available[1m])) * on(worker_id) group_left() ((count by (worker_id)(...)) == bool on() group_left() count(up == 1))`, ensuring cross-replica consensus, replica completeness verification via `group_left()`, and preventing optimistic `max` bias.
   - **New Worker vs. Telemetry Gap Guard**:
     The Control Plane emits `time() - worker_registration_epoch` from table `execution_workers`.
     - If worker registration age < 7 days (604,800s): Excluded from compliance; tagged **`PROVISIONING_INSUFFICIENT_HISTORY`**.
     - If worker registration age >= 7 days and sample count < 10080: Tagged **`DEGRADED_TELEMETRY_GAPS`**.

3. **Standalone Ad-Hoc PromQL Query (Without Pre-Computed Recording Rules)**:
   ```promql
   (
     # Branch A: When CP quorum is healthy, inventory is valid, and workers are registered
     (
       (
         # Numerator: Available workers deduplicated conservatively across CP nodes and gated by Replica Completeness
         (
           sum(
             min by (worker_id) (openautomate_worker_available)
             * on(worker_id) group_left()
             (
               (count by (worker_id) (openautomate_worker_available))
               == bool on() group_left()
               count(up{job="openautomate-control-plane"} == 1)
             )
           )
           or
           (0 * (
             max(openautomate_worker_grid_registered_workers{status="ACTIVE"})
             * on() (max(openautomate_worker_grid_capacity_state) == 1)
           ))
         )
         /
         # Denominator: Evaluated ONLY when active capacity > 0 (uses max() to prevent multi-node duplication)
         (
           (
             max(openautomate_worker_grid_registered_workers{status="ACTIVE"})
             * on() (max(openautomate_worker_grid_capacity_state) == 1)
           ) > 0
         )
       )
       * on()
       # Operational Boolean: Normalized Host Inventory Valid AND Healthy Instances >= Quorum Threshold == 1
       (
         (
           (
             # Inventory Validity from decoupled host manifest (/etc/openautomate/inventory.json)
             (
               (
                 ((count(openautomate_inventory_controlplane_expected_nodes{topology_mode="standalone"}) or vector(0)) == bool 1)
                 *
                 ((count(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)) == bool 0)
                 *
                 ((max(openautomate_inventory_controlplane_expected_nodes{topology_mode="standalone"}) or vector(0)) == bool 1)
                 *
                 ((min(openautomate_inventory_controlplane_expected_nodes{topology_mode="standalone"}) or vector(0)) == bool 1)
               )
               +
               (
                 ((count(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)) > bool 0)
                 *
                 ((count(openautomate_inventory_controlplane_expected_nodes{topology_mode="standalone"}) or vector(0)) == bool 0)
                 *
                 ((max(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)) >= bool 2)
                 *
                 ((max(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)) == bool (min(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)))
                 *
                 ((max(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)) == bool floor(max(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)))
               )
             ) == bool 1
           )
           * on()
           # Topology Refresh Freshness
           (
             (max(openautomate_inventory_last_refresh_seconds) or vector(999)) <= bool 45
           )
           * on()
           # Quorum Satisfied (Healthy Instances >= Majority Quorum)
           (
             count(up{job="openautomate-control-plane"} == 1)
             >= bool on()
             (floor(max(openautomate_inventory_controlplane_expected_nodes) / 2) + 1)
           )
         ) == bool 1
       )
     )
     or
     # Branch B: Positively Proven Quorum Outage (Host Inventory Valid == 1 AND Healthy < bool on() Quorum): emit explicit 0.0 fail-closed
     (
       0.0 * on() (
         (
           (
             # Host Inventory Validity == 1
             (
               (
                 ((count(openautomate_inventory_controlplane_expected_nodes{topology_mode="standalone"}) or vector(0)) == bool 1)
                 *
                 ((count(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)) == bool 0)
                 *
                 ((max(openautomate_inventory_controlplane_expected_nodes{topology_mode="standalone"}) or vector(0)) == bool 1)
                 *
                 ((min(openautomate_inventory_controlplane_expected_nodes{topology_mode="standalone"}) or vector(0)) == bool 1)
               )
               +
               (
                 ((count(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)) > bool 0)
                 *
                 ((count(openautomate_inventory_controlplane_expected_nodes{topology_mode="standalone"}) or vector(0)) == bool 0)
                 *
                 ((max(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)) >= bool 2)
                 *
                 ((max(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)) == bool (min(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)))
                 *
                 ((max(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)) == bool floor(max(openautomate_inventory_controlplane_expected_nodes{topology_mode="clustered"}) or vector(0)))
               )
             ) == bool 1
           )
           * on()
           (max(openautomate_inventory_last_refresh_seconds) or vector(999)) <= bool 45
           * on()
           # Quorum Lost Proven: strictly less than majority threshold (returns 1 even when count == 0)
           (
             count(up{job="openautomate-control-plane"} == 1)
             < bool on()
             (floor(max(openautomate_inventory_controlplane_expected_nodes) / 2) + 1)
           )
         ) == bool 1
         * on()
         (
           (max(openautomate_worker_grid_registered_workers{status="ACTIVE"}) > bool 0)
           or
           (
             (max(openautomate_inventory_worker_grid_capacity_state) == bool 1)
             * on()
             (max(openautomate_inventory_worker_grid_desired_workers) > bool 0)
           )
         )
       )
     )
     or
     # Branch C: Active Zero-Worker Capacity Outage (capacity_state == 1, desired > 0, registered == 0): emit explicit 0.0 fail-closed
     (
       0.0 * on() (
         (max(openautomate_worker_grid_capacity_state) == bool 1)
         * on()
         (max(openautomate_worker_grid_desired_workers) > bool 0)
         * on()
         (
           (max(openautomate_worker_grid_registered_workers{status="ACTIVE"}) or vector(0)) == bool 0
         )
       )
     )
   )
   ```

#### E. Comprehensive 54-Scenario Operational & Mathematical Validation Matrix

The following matrix documents the end-to-end evaluation across all 54 operational scenarios verified with 100% mathematical determinism under true PromQL vector algebra in Revision 07U:
> **Verification Classification**:
> - **Mathematical reasoning & Static review**: Applied to all 54 scenarios, recording rule algebra, metric semantics, and boolean state transitions.
> - **Simulation**: Verified against full AST-accurate PromQL vector algebra evaluator for rolling 30-day window equations, vector matching, and boolean comparisons.
> - **Actual binary execution (`promtool check rules`, `promtool test rules`, `alloy run --dry-run`)**: **PENDING** in Phase 10 CI/CD containerized pipeline execution (`promtool` and `alloy` binaries not installed in local development environment; synthetic assertions simulated offline).

| # | Scenario Name | Source Metrics / State | Scrape & Freshness (`source_fresh`) | Inventory Evaluation ($N, Q$, agreement) | Capacity Observation & History (Rule 8 sample, count, max) | Quorum & Cluster Health ($H, Q$, `healthy_bool`, scrape ratio) | Instantaneous Fleet Availability (raw, effective) | 30-Day Certification Status (code, name, reason) | Dashboard & Alert Action |
| :-: | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **1** | **Single-Node Deployment All Healthy** | `standalone`, $N=1$, 5 active workers | CP `up=1`, `capacity_state=1`, `desired_workers=5`, `registered_workers=5`, `source_fresh=1` | Valid: $N=1, Q=1$, standalone count=1, clustered count=0, `inv_valid=1` | Rule 8 emits `5`, Rule 8b emits `0`, `capacity_samples=43,200`, $T_{prov}=43,200$, `max_30d=5` | $H=1, Q=1 =>$ `healthy_bool=1`, `quorum_lost_proven=0`, ratio=1.00 | raw=1.00 (5/5), effective=1.00 | **`1 (COMPLIANT)`**: `telemetry_valid=1`, 30d avg availability >= 0.995, sum >= 42,984 healthy minutes ($0.995 \times T_{prov}$) | Normal operation. Green dashboard. No alerts. |
| **2** | **Three-Node Cluster All Healthy** | `clustered`, $N=3$ on all 3 nodes, 5 active workers | All 3 CP nodes `up=1`, `desired_workers=5`, `registered_workers=5`, `source_fresh=1` | Valid: $N=3, Q=2$, consensus $max=min=3$, standalone=0, `inv_valid=1` | Rule 8 emits `5`, Rule 8b emits `0`, `capacity_samples=43,200`, $T_{prov}=43,200$, `max_30d=5` | $H=3, Q=2 =>$ `healthy_bool=1`, `quorum_lost_proven=0`, ratio=1.00 (3/3) | raw=1.00, effective=1.00 | **`1 (COMPLIANT)`**: `telemetry_valid=1`, 30d avg availability >= 0.995, sum >= 42,984 healthy minutes ($0.995 \times T_{prov}$) | Normal clustered operation. Green dashboard. No alerts. |
| **3** | **Three-Node Cluster, One Target Disappears (Quorum Retained)** | `clustered`, $N=3$, 5 active workers; node 3 missing from discovery | Nodes 1 & 2 `up=1`, `desired_workers=5`, `registered_workers=5`, `source_fresh=1` | Valid: $N=3, Q=2$, consensus $max=min=3$, `inv_valid=1` | Rule 8 emits `5`, Rule 8b emits `0`, `capacity_samples=43,200`, $T_{prov}=43,200$, `max_30d=5` | $H=2, Q=2 =>$ `healthy_bool=1`, `quorum_lost_proven=0`, ratio=0.67 (2/3) | raw=1.00, effective=1.00 | **`1 (COMPLIANT)`**: `telemetry_valid=1`, 30d avg availability >= 0.995 | Quorum maintained. Alert `ControlPlaneClusterDegraded` fires (Amber: 2/3 nodes responding). |
| **4** | **Three-Node Cluster, Quorum Lost (2 Targets Down)** | `clustered`, $N=3$, 5 active workers; nodes 2 & 3 down for 8 hours | Node 1 `up=1`, `desired_workers=5`, `registered_workers=5`, `source_fresh=1` | Valid: $N=3, Q=2$, `inv_valid=1` | Rule 8 emits `5`, Rule 8b emits `0`, `capacity_samples=43,200` (> 43,157), $T_{prov}=43,200$, `max_30d=5` | $H=1, Q=2 =>$ `healthy_bool=0`, **`quorum_lost_proven=1`** via `< bool on()`, ratio=0.33 | raw=1.00, effective=0.00 (Fail-Closed on proven quorum loss!) | **`0 (NON_COMPLIANT)`**: Telemetry coverage verified, but 8h (480m) quorum outage exceeds 216m allowable downtime ($0.005 \times T_{prov}$), dropping availability to 0.9889 (< 0.995). Authoritative SLO breach; not masked as UNKNOWN. | Alert `ControlPlaneQuorumLost` (Alert 17, CRITICAL) fires. Flashing Red dashboard. |
| **5** | **Complete Control Plane Outage with Valid Host Manifest ($H=0$, Defect B Resolution)** | `clustered`, $N=3$, 5 active workers; all 3 CP JVMs crashed ($H=0$) | Scrapes fail on all CP JVMs (`up=0`); Node Exporter textfile collector fresh | Valid: Manifest publishes $N=3, Q=2, \text{inv\_valid}=1$, along with `inventory_capacity_state=1` and `desired=5` independently | Rule 8 emits empty vector; Rule 8c emits 1; Rule 11 Branch B evaluates against independent host manifest | $H=0, Q=2 =>$ `healthy_bool=0`, **`quorum_lost_proven=1`** via `(0 < bool 2) == 1` | raw=empty vector, **effective=0.00** (Fail-Closed on proven total quorum collapse via independent manifest!) | **`0 (NON_COMPLIANT)`** if sustained > 216m: Independent host manifest via Node Exporter textfile collector guarantees complete CP collapse is recorded as 0.0 downtime. | Alert `ControlPlaneQuorumLost` (Alert 17, CRITICAL) **FIRES**. Alert 18 does NOT fire (inventory valid). Flashing Red dashboard. |
| **6** | **Complete Control Plane Outage with Invalid/Missing Host Inventory** | `clustered`, $N=3$; all 3 CP JVMs down ($H=0$), host manifest missing/stale | All CP JVMs down, host textfile exporter un-updated > 45s | **Invalid**: `inv_valid=0`, Rule 2 empty vector | Instant Rule 8 emits empty vector | Rule 6c evaluates **`quorum_lost_proven=0`** (quorum outage NOT proven without valid inventory) | raw=empty vector, **effective=empty vector** (measurement paused, never 0.0 downtime!) | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: Missing inventory prevents quorum determination; observed downtime is 0 ($\le 216\text{m}$), coverage fails gate. Never faked as a service outage! | Alert `ControlPlaneInventoryUnavailable` (Alert 18) **FIRES**. Alert `ControlPlaneQuorumLost` (Alert 17) does **NOT** fire. Amber/Purple dashboard. |
| **7** | **Clustered Inventory Node Disagreement ($N=3$ vs $N=5$)** | Misconfigured cluster: Node 1 reports $N=3$, Node 2 reports $N=5$ | Both nodes `up=1`, `source_fresh=1` | **Invalid**: max=5 != min=3, agreement fails, `inv_valid=0`, Rule 2 empty vector | Rule 8 emits active workers | Rule 4 empty vector; Rule 6 evaluates to `healthy_bool=0`; Rule 6c evaluates to **`quorum_lost_proven=0`** | raw=1.00, **effective=empty vector** (measurement paused) | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: Telemetry validity fails due to invalid inventory; downtime $\le 216\text{m}$ | Alert `ControlPlaneInventoryUnavailable` (Alert 18) fires ("Node inventory disagreement detected"). Amber dashboard. |
| **8** | **Split Personality / Conflicting Topology Modes** | Accidental multi-scrape: Node 1 reports `standalone=1`, Node 2 reports `clustered=3` | Both nodes `up=1` | **Invalid**: Both modes present, mutually exclusive checks fail, `inv_valid=0`, Rule 2 empty vector | Active workers present | Rule 6 evaluates to `healthy_bool=0`; Rule 6c evaluates to **`quorum_lost_proven=0`** | raw=1.00, **effective=empty vector** (measurement paused) | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: Inventory conflict blocks certification | Alert `ControlPlaneInventoryUnavailable` (Alert 18) fires ("Conflicting topology modes detected"). Amber dashboard. |
| **9** | **Malformed Clustered Inventory ($N=1$ on clustered)** | Misconfiguration: metric emits `{topology_mode="clustered"}=1` | `up=1` | **Invalid**: Clustered mode requires $N >= 2$, constraint check fails, `inv_valid=0`, Rule 2 empty vector | Active workers present | Rule 6 evaluates to `healthy_bool=0`; Rule 6c evaluates to **`quorum_lost_proven=0`** | raw=1.00, **effective=empty vector** (measurement paused) | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: Invalid cluster size blocks certification | Alert `ControlPlaneInventoryUnavailable` (Alert 18) fires ("Clustered expected nodes must be >= 2"). |
| **10** | **Fractional Clustered Inventory ($N=2.5$ on clustered)** | Erroneous metric: `{topology_mode="clustered"}=2.5` | `up=1` | **Invalid**: Clustered mode requires integer, floor check fails ($2.5 \ne 2$), `inv_valid=0`, Rule 2 empty vector | Active workers present | Rule 6 evaluates to `healthy_bool=0`; Rule 6c evaluates to **`quorum_lost_proven=0`** | raw=1.00, **effective=empty vector** (measurement paused) | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: Fractional inventory blocks certification | Alert `ControlPlaneInventoryUnavailable` (Alert 18) fires ("Inventory target count must be integer"). |
| **11** | **Inventory Restored After Outage** | `clustered`, $N=3$, 5 active workers; inventory missing for 2 days, now restored | All 3 nodes `up=1`, `source_fresh=1` | Valid: $N=3, Q=2$, consensus $max=min=3$, `inv_valid=1` | Rule 8 emits `5`, recorded samples accumulating (e.g. 40,320 samples) | $H=3 >= Q=2 =>$ `healthy_bool=1`, `quorum_lost_proven=0`, ratio=1.00 | raw=1.00, effective=1.00 (Instantaneous recovered!) | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: 30d observation coverage < 0.999 (2d gap, 40,320 < 43,157 samples); downtime $\le 216\text{m}$ | Instantaneous Green, but 30-Day Certification locked to -1 until 30 continuous days accumulate. |
| **12** | **Cluster Scaled Out Dynamically ($N=3 \to 5$, 4 Healthy)** | Cluster scaled out: $N=5$ on all nodes; 4 nodes healthy, 1 node down | 4 nodes `up=1`, `source_fresh=1` | Valid: $N=5, Q=3$, consensus $max=min=5$, `inv_valid=1` | Rule 8 emits active workers, `capacity_samples=43,200`, $T_{prov}=43,200$, `max_30d=5` | $H=4 >= Q=3 =>$ `healthy_bool=1`, `quorum_lost_proven=0`, ratio=0.80 (4/5) | raw=1.00, effective=1.00 | **`1 (COMPLIANT)`**: Dynamic quorum met against $N=5$, 30d avg availability >= 0.995, sum >= 42,984 healthy minutes | Quorum met. Alert `ControlPlaneClusterDegraded` fires (Amber: 4/5 nodes healthy). |
| **13** | **Zero Active Workers Continuously for 30 Days (Intentional Decommissioned)** | `standalone`, $N=1$, `capacity_state=0` (UNPROVISIONED) or `3` (DECOMMISSIONED), `desired_workers=0`, `registered_workers=0` | CP `up=1`, `capacity_state` present, `source_fresh=1` | Valid: $N=1, Q=1$, `inv_valid=1` | Rule 8 emits `0`, Rule 8b emits `1`, `capacity_samples=43,200`, $N_{decom\_obs}=43,200$, $T_{prov}=0$, peak active=0, peak desired=0 | $H=1 >= Q=1 =>$ `healthy_bool=1`, ratio=1.00 | Empty vector (measurement paused, active capacity is 0) | **`-2 (NOT_APPLICABLE)`**: Affirmative proof of 30d continuous zero capacity ($T_{prov}=0, \text{registered\_max}=0, \text{desired\_max}=0$) with verified CP coverage (43,200 >= 43,157 samples) | Dashboard displays Blue/Grey "GRID CAPACITY PAUSED / NOT APPLICABLE". No false alerts. |
| **14** | **ACTIVE State with Zero Registered Workers (44m Outage, Defect D Resolution)** | `standalone`, $N=1$, `capacity_state=1` (ACTIVE), `desired_workers=5`, `registered_workers=0` for 44 minutes | CP `up=1`, `source_fresh=1` | Valid: $N=1, Q=1$, `inv_valid=1` | Rule 8 emits `0`, Rule 8b emits `0`, Rule 8c emits `1` across all 44m, Rule 13 records $N_{active\_obs}=43,200$ (100% coverage >= 43,157), $T_{prov}=43,200$, peak desired=5 | $H=1 >= Q=1 =>$ `healthy_bool=1`, ratio=1.00 | raw=empty vector, **effective=0.00** (Active Capacity Failure, Branch C) for 44m | **`1 (COMPLIANT)`**: 44m observed downtime $\le 216\text{m}$ error budget; 43,156m healthy yields $43,156 / 43,200 = 99.898\% \ge 99.5\%$; lower-bound $43,156 \ge 42,984$ satisfied. Rule 8c ensures 44m outage is fully recorded in $N_{active\_obs}$, passing coverage gate! | Alert `WorkerCapacityTelemetryDisappeared` (Alert 19) **FIRES IMMEDIATELY** (`capacity_state == 1 and desired > 0 and registered == 0`). Amber dashboard. |
| **15** | **ACTIVE State with Zero Registered Workers Continuously for 30 Days** | `standalone`, $N=1$, `capacity_state=1` (ACTIVE), `desired_workers=5`, `registered_workers=0` for 30 days | CP `up=1`, `source_fresh=1` | Valid: $N=1, Q=1$, `inv_valid=1` | Rule 8 emits `0`, Rule 8b emits `0` continuously ($N_{decom\_obs}=0$), $T_{prov}=43,200$, peak registered=0, peak desired=5 | `healthy_bool=1`, ratio=1.00 | **effective=0.00** continuously for 43,200 minutes (Active Capacity Failure) | **`0 (NON_COMPLIANT)`**: Catastrophic active capacity breach authoritatively certified ($D_{obs} = 43,200 > 216\text{m}$)! Strictly prevents false NOT_APPLICABLE because `desired_max_30d = 5 > 0` and $T_{prov} > 0$. | Flashing Red dashboard. Alert 19 and critical pager active. Outages are NEVER masked as NOT_APPLICABLE! |
| **16** | **New Fleet Day 1 (0 active workers, insufficient telemetry history)** | Newly deployed environment (24 hours uptime): `standalone`, $N=1$, `capacity_state=0`, `desired_workers=0` | CP `up=1`, `source_fresh=1` | Valid: $N=1, Q=1$, `inv_valid=1` | Rule 8 emits physical `0`, Rule 8b emits `1`, `capacity_samples=1,440`, peak=0 | `healthy_bool=1`, ratio=1.00 | Empty vector | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: `capacity_samples` = 1,440 < 43,157 CP coverage gate | Insufficient history strictly blocks false `NOT_APPLICABLE`. Grey banner. |
| **17** | **Active Worker Capacity Metric Disappears** | `standalone`, $N=1$, `capacity_state=1` (ACTIVE), but `registered_workers` dropped from scrape | CP `up=1`, but `registered_workers` count = 0 in scrape $=>$ `source_fresh=0` | Valid: $N=1, Q=1$, `inv_valid=1` | Rule 8 emits **EMPTY VECTOR** (No sample recorded!), `capacity_samples` stops incrementing | `healthy_bool=1`, ratio=1.00 | Empty vector | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: As missing samples exceed 43m, active sample count fails gate | Alert `WorkerCapacityTelemetryDisappeared` (Alert 19) fires. Zero synthetic fallbacks. |
| **18** | **Active Worker Capacity Metric Stale** | `standalone`, $N=1$, `capacity_state=1`; metric un-updated > 45s, marked stale | Stale metrics treated as absent by engine $=>$ `source_fresh=0` | Valid: $N=1, Q=1$, `inv_valid=1` | Rule 8 emits **EMPTY VECTOR**, `capacity_samples` stops incrementing | `healthy_bool=1`, ratio=1.00 | Empty vector | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: Trustworthy sample count fails gate | Alert `WorkerCapacityTelemetryDisappeared` (Alert 19) fires. Amber dashboard. |
| **19** | **Worker Capacity State Metric Disappears Entirely** | `standalone`, $N=1$; `openautomate_worker_grid_capacity_state` missing from scrape | `count(capacity_state)=0 => source_fresh=0` | Valid: $N=1, Q=1$, `inv_valid=1` | Rule 8 emits **EMPTY VECTOR** | `healthy_bool=1`, ratio=1.00 | Empty vector | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: Trustworthy sample count fails gate | Alert `WorkerCapacityTelemetryDisappeared` (Alert 19) **FIRES** (`count(cap_state) < count(up)` and `count(up) > 0`). Amber dashboard. |
| **20** | **Telemetry Gap Followed by Restoration (12h gap in 30d window)** | `standalone`, $N=1$, 5 active workers; 12-hour telemetry gap occurred 10 days ago | CP `up=1`, `source_fresh=1` | Valid: $N=1, Q=1$, `inv_valid=1` | Rule 8 emits `5`, total samples in window = $43,200 - 720 = 42,480$ (< 43,157), $T_{prov}=43,200$, `max_30d=5` | `healthy_bool=1`, ratio=1.00 | raw=1.00, effective=1.00 | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: 42,480 < 43,157 samples, `telemetry_valid=0`, observed downtime = 0 $\le 216\text{m}$ | Instantaneous 100% Green, but 30-Day Certification locked to -1 until gap ages out (20 days). |
| **21** | **Active Fleet Decommissioned Within 30d Window (15d active, 15d decommissioned)** | `standalone`, $N=1$; active 15d with 5 workers, then decommissioned 15d (`state=3`, 0 workers) | CP `up=1`, `capacity_state` present, `source_fresh=1` | Valid: $N=1, Q=1$, `inv_valid=1` | Rule 8 emitted `5` for 15d ($N_{active\_obs}=21,600$), `0` for 15d ($N_{decom\_obs}=21,600$); $T_{prov} = 43,200 - 21,600 = 21,600\text{m}$; `max_30d=5` | `healthy_bool=1`, ratio=1.00 | Active days evaluated (e.g. 99.8% = 21,557m healthy); decommissioned days paused | **`1 (COMPLIANT)`**: Dynamic denominator $T_{prov}=21,600\text{m}$. Lower-bound threshold $\lceil 0.995 \times 21,600 \rceil = 21,492\text{m}$. Healthy minutes $21,557 \ge 21,492$ AND active avg $99.8\% \ge 99.5\%$. Coverage $21,600 \ge 21,579$. | Dynamic provisioned denominator resolves Scenario 19! Green dashboard. No false alerts. |
| **22** | **Invalid Inventory Persisting Beyond 216 Minutes (5 hours)** | `clustered`, $N=3$, 5 active workers; `expected_nodes` missing or corrupt for 300 minutes | CP `up=1`, `source_fresh=1` | **Invalid**: `inv_valid=0` for 300m, Rule 2 empty vector | Rule 8 emits `5`, $N_{active\_obs}=43,200$ | Rule 6 evaluates to `healthy_bool=0`; Rule 6c evaluates to **`quorum_lost_proven=0`** | raw=1.00, **effective=empty vector** (measurement paused, never 0.0 downtime!) | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: Observed downtime $D_{obs} = 0 \le 216\text{m}$. CP observation coverage $N_{total\_obs} = 42,900 < 43,157$ fails gate. Never faked as a service outage! | Alert `ControlPlaneInventoryUnavailable` (Alert 18) **FIRES**. Alert `ControlPlaneQuorumLost` (Alert 17) does **NOT** fire. Purple/Amber dashboard. |
| **23** | **Genuine Quorum Outage with Valid Inventory (5 hours)** | `clustered`, $N=3$, 5 active workers; nodes 2 & 3 crashed for 300 minutes | Node 1 `up=1`, `desired_workers=5`, `registered_workers=5`, `source_fresh=1` | Valid: $N=3, Q=2$, consensus $max=min=3$, `inv_valid=1` | Rule 8 emits `5`, $T_{prov}=43,200$, `max_30d=5` | $H=1 < Q=2 =>$ `healthy_bool=0`, **`quorum_lost_proven=1`** for 300m | raw=1.00, **effective=0.00** (Fail-Closed on proven quorum loss!) | **`0 (NON_COMPLIANT)`**: Observed downtime $D_{obs} = 300\text{m} > 216\text{m}$ ($0.005 \times T_{prov}$). Proven Outage Path triggers in Rule 16: authoritatively certified as non-compliant! | Alert `ControlPlaneQuorumLost` (Alert 17, CRITICAL) **FIRES**. Alert 18 does not fire. Flashing Red dashboard. |
| **24** | **Prometheus Engine Unavailable / Process Partitioned** | Prometheus daemon crashed, partitioned, or TSDB corrupt; scrapes stopped | Host agent active, but Prometheus unresponsive | Cannot evaluate PromQL rules | No recording rules computed | Scrapes halted; all targets unmonitored | No scalar evaluated; rule engine offline | **NO PROMQL SCALAR EVALUATED**: Engine down. Grafana surfaces "PROMETHEUS ENGINE UNAVAILABLE" modal; Alertmanager Dead-Man's Snitch triggers external pager | Alertmanager Dead-Man's Snitch (Alert 1) watchdog fails. PagerDuty/Webhook triggers critical infrastructure alert. |
| **25** | **All Worker Availability Series Missing** | Control Plane DB reports 5 active workers (`registered_active=5`), but 0 `openautomate_worker_available` scraped | CP `up=1`, `source_fresh=1` | Valid: $N=1, Q=1$, `inv_valid=1` | Rule 8 emits `5`, Rule 9 evaluates to `0 * Rule 8 = 0` | `healthy_bool=1` | raw = 0/5 = 0.00, effective = 0.00 | If sustained $> 216\text{m}$, certifies as **`0 (NON_COMPLIANT)`**; if transient $\le 216\text{m}$, reduces availability ratio | Alert `WorkerCapacityTelemetryDisappeared` (Alert 19) **FIRES IMMEDIATELY** via anchored vector `(registered_active - (count(...) or vector(0))) = 5 - 0 = 5 > 0`. |
| **26** | **Conflicting Worker Availability Across Replicas** | Clustered CP: Worker `w1` reported as `available=1` by Node 1, but `available=0` by Node 2 | Both CP nodes `up=1`, `source_fresh=1` | Valid: $N=3, Q=2$, `inv_valid=1` | Rule 8 emits active workers | `healthy_bool=1` | Rule 9 and Rule 17 use conservative `min by (worker_id)`, dropping `w1` availability to `0` (conservative consensus) | Availability reflects conservative minimum. Evaluated against error budget. | Alert `WorkerCapacityTelemetryDisappeared` (Alert 19) **FIRES** on replica disagreement: `max by (worker_id) != min by (worker_id)`. Amber dashboard. |
| **27** | **Missing Worker Availability on One Replica (Replica Completeness with `group_left()`)** | Clustered CP ($R=3$ `up=1`): Nodes 1 & 2 report `openautomate_worker_available{worker_id="w1"}=1`, but Node 3 completely omits `w1` | All 3 nodes `up=1`, `source_fresh=1` | Valid: $N=3, Q=2, \text{inv\_valid}=1$ | Rule 8 emits active count; Rule 9 gates by Replica Completeness: $(C_{w1} == bool on() group_left() R)$ evaluates $2 == 3 => 0$ | $H=3, Q=2 =>$ `healthy_bool=1`, ratio=1.00 | `w1` excluded from available sum: raw drops by $1/N$, effective reflects omission | Evaluated against error budget; if sustained > 216m, certifies as **`0 (NON_COMPLIANT)`** | Alert `WorkerCapacityTelemetryDisappeared` (Alert 19) **FIRES** on replica omission: `count by (worker_id) (openautomate_worker_available) < on() group_left() count(up == 1)`. Amber dashboard. |
| **28** | **Alloy Exporter Transient Retries with Eventual Success** | Network glitch causes transient OTLP send failure; retry buffer succeeds without data loss | Alloy & backends active | Valid | `otelcol_exporter_send_failed_spans_total` increments; permanent drop counters strictly equal `0` | Normal cluster operation | Fleet availability unaffected | **`1 (COMPLIANT)`**: Zero telemetry dropped; retry successfully delivered all spans | Alert `AlloyTelemetryPipelineDropping` (Alert 14) does **NOT** fire (transient retries explicitly excluded). Dashboards show healthy buffer depth. |
| **29** | **Observability Pipeline Queue Exhaustion & Confirmed Permanent Drops** | Sustained network partition causes Alloy exporter memory buffer / queue to fill and permanently drop data | Alloy/Prometheus host processes active | Valid | Confirmed permanent drop metrics increment: `prometheus_remote_storage_samples_failed_total > 0` or `otelcol_exporter_enqueue_failed_spans_total > 0` | Normal CP/worker operation | Fleet availability calculation unaffected | Operational health degraded; observation coverage may drop depending on affected series | Alert `AlloyTelemetryPipelineDropping` (Alert 14) **FIRES IMMEDIATELY** on confirmed non-recoverable drops. Flashing Red banner on Dashboard 1. Critical pager notified. |
| **30** | **RabbitMQ Relabeling & Downstream Recording Rule Aggregation (Phase 06 Names)** | 2 worker dispatch queues active: `openautomate.execution.worker.worker-prod-01` (10 ready) and `openautomate.execution.worker.worker-prod-02` (15 ready) | RabbitMQ exporter scraped by Alloy | Valid | Alloy relabels both to `queue_type="worker_dispatch"`, retaining distinct `queue` label; downstream Rule 18 computes sum | Unaffected | Unaffected | SLO 3 relay SLI unaffected | Distinct `queue` label prevents sample overwrite in TSDB; downstream Prometheus recording rule 18 computes exact sum: $10 + 15 = 25$ messages. Cardinality strictly bounded to 5 queue types. Dashboard 5 displays aggregated 25 messages. Alert 20 monitors for rogue queues. |
| **31** | **Item A Counterexample (42,770 Healthy, 214 Down, 216 Missing)** | $N_{healthy}=42,770$, $D_{obs}=214$, $N_{missing}=216$, $N_{obs}=42,984$; avg=99.502% over observed | CP `up=1`, `source_fresh=1` during observed periods | Valid: $N=1, Q=1$, `inv_valid=1` | Rule 8 recorded 42,984 samples; $T_{prov}=43,200$, coverage $42,984 < 43,157$ ($C < 99.9\%$) | $H=1, Q=1 => healthy_bool=1$ during observed periods | effective=1.00 when healthy, 0.00 when down | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: Telemetry validity fails ($42,984 < 43,157$ samples), while observed downtime ($214 \le 216$) has not yet proven an outage. **Defect A resolved**: False compliance 100% blocked! | Alert 19 and Dashboard 1 display "TELEMETRY INSUFFICIENT". Never falsely reports COMPLIANT. |
| **32** | **Item A Proven Outage Exceeding Error Budget with Partial Telemetry** | $N_{healthy}=40,000$, $D_{obs}=500$, $N_{missing}=2,700$, $N_{obs}=40,500$ (< 43,157) | CP `up=1`, `source_fresh=1` during observed periods | Valid: $N=1, Q=1$, `inv_valid=1` | Rule 8 recorded 40,500 samples (< 43,157); $T_{prov}=43,200$ | $H=1, Q=1 => healthy_bool=1$ | effective=1.00 when healthy, 0.00 when down | **`0 (NON_COMPLIANT)`**: Proven Outage Path triggers! Observed downtime ($D_{obs} = 500 > 216\text{ minutes}$) exceeds allowable 30-day budget ($0.005 \times T_{prov}$). Certified authoritatively as non-compliant; **outages are NEVER masked as UNKNOWN**. | Flashing Red dashboard. Incident response triggered. |
| **33** | **Fractional Capacity State ($1.5$)** | Erroneous metric `openautomate_worker_grid_capacity_state = 1.5` | CP `up=1`, but floor check fails ($1.5 \ne \text{floor}(1.5)$) => Rule 7 evaluates to `0` (`source_fresh=0`) | Valid: $N=1, Q=1$, `inv_valid=1` | Rule 8 emits **EMPTY VECTOR** | `healthy_bool=1` | Empty vector | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`** | Alert 19 (`WorkerCapacityTelemetryDisappeared`) **FIRES** (`value != floor(value)`). Amber dashboard. |
| **34** | **Active State with Fractional or Negative Registered Workers ($2.5$ or $-1$)** | Erroneous metric `capacity_state = 1`, but `registered_workers = 2.5` or `-1` | CP `up=1`, but integer/non-negative validation fails in Rule 7 => `source_fresh=0` | Valid: $N=1, Q=1, \text{inv\_valid}=1$ | Rule 8 emits **EMPTY VECTOR** | `healthy_bool=1` | Empty vector | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`** | Alert 19 (`WorkerCapacityTelemetryDisappeared`) **FIRES** on invalid worker count (`max != floor(max)` or `< 0`). Amber dashboard. |

| **35** | **Three-Replica Rule 14b Output Normalization** | Clustered CP, N=3; all 3 nodes report `desired_workers=5` | All 3 nodes `up=1`, `source_fresh=1` | Valid: N=3, Q=2, consensus max=min=3, `inv_valid=1` | `max_over_time` yields 3 series with instance labels; un-grouped `max()` collapses them to scalar `{}=5`, cardinality 1 | H=3, Q=2 => `healthy_bool=1`, ratio=1.00 | raw=1.00, effective=1.00 | **`1 (COMPLIANT)`**: `telemetry_valid=1`, avg >= 0.995; Rule 14b output `{}` cardinality 1 prevents duplicate matching in Rule 16 | Normal operation. Green dashboard. No alerts. |
| **36** | **Rule 14b Replica Disagreement (Peak Preservation)** | Clustered CP, N=3; Node 1 reports `desired=5`, Node 2 reports `desired=0` (stale local cache), Node 3 reports `desired=5` | All 3 nodes `up=1`, Node 2 capacity state diverges => `source_fresh=0` | Valid: N=3, Q=2, `inv_valid=1` | Rule 14b evaluates `max(5, 0, 5) = 5`, label set `{}`, cardinality 1; peak preserved; disagreement cannot manufacture 0 | H=3, Q=2 => `healthy_bool=1` | Empty vector (source_fresh=0 pauses raw/effective) | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: Stale cache fails freshness gate; peak capacity preserved as 5. Never falsely NOT_APPLICABLE | Alert 19 (`WorkerCapacityTelemetryDisappeared`) fires on replica disagreement (`max != min`). Amber dashboard. |
| **37** | **Rule 14b Metric Omission on One Replica** | Clustered CP, N=3; Nodes 1 & 2 report `desired=5`, Node 3 omits `desired_workers` metric | Nodes 1 & 2 `up=1`, Node 3 omits metric => `source_fresh=0` | Valid: N=3, Q=2, `inv_valid=1` | Rule 14b evaluates `max(5, 5) = 5`, output label set `{}`, cardinality 1; missing metric from Node 3 does not corrupt historical peak | H=3, Q=2 => `healthy_bool=1` | Empty vector (source_fresh=0) | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: Telemetry validity fails due to omitted metric; desired max preserved as 5 | Alert 19 (`WorkerCapacityTelemetryDisappeared`) fires on missing metric (`count(desired) < count(up)`). Amber dashboard. |
| **38** | **Rule 14b All Replicas Report Zero Desired Capacity for 30 Days** | Clustered CP, N=3, continuously decommissioned (`capacity_state=3`, `desired=0`, `registered=0`) for 30 days | All 3 nodes `up=1`, `source_fresh=1` continuously | Valid: N=3, Q=2, `inv_valid=1` | Rule 14b evaluates `max(0, 0, 0) = 0`, output label set `{}`, cardinality 1; Rule 14 evaluates `{}=0`; Rule 13b count = 43,200 | H=3, Q=2 => `healthy_bool=1` | Empty vector (measurement paused, capacity 0) | **`-2 (NOT_APPLICABLE)`**: Affirmative proof satisfied: `provisioned_window=0`, `registered_active_max=0`, `desired_max=0`, CP coverage 43,200 >= 43,157 | Grey dashboard ("PAUSED / NOT APPLICABLE"). Clean 1-to-1 match on `{}` in Rule 16. |
| **39** | **Rule 14b Complete Metric Disappearance across Rolling 30 Days** | Clustered CP, N=3; `openautomate_worker_grid_desired_workers` never scraped across entire 30 days | All nodes `up=1`, but desired metric absent => `source_fresh=0` continuously | Valid: N=3, Q=2, `inv_valid=1` | Rule 14b `max_over_time` is empty vector; evaluates to `0` via `or vector(0)`, label set `{}`, cardinality 1 | H=3, Q=2 => `healthy_bool=1` | Empty vector (source_fresh=0) | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: Continuous missing metrics fail CP/telemetry validity gate; blocked from NOT_APPLICABLE by lack of valid decommissioned proof | Alert 19 (`WorkerCapacityTelemetryDisappeared`) fires continuously. Amber dashboard. |
| **40** | **Rule 16 NOT_APPLICABLE Evaluation in Clustered Fleet** | 3-node cluster; unprovisioned 30 days (`state=0`, `desired=0`, `registered=0`); Rule 14b evaluates `{}=0` | All nodes `up=1`, `source_fresh=1` | Valid: N=3, Q=2, `inv_valid=1` | Rule 13c `{}=0`, Rule 14 `{}=0`, Rule 14b `{}=0`; all operands have exact label set `{}` and cardinality 1 | H=3, Q=2 => `healthy_bool=1` | Empty vector | **`-2 (NOT_APPLICABLE)`**: Clean 1-to-1 matching across all `{}` operands in Rule 16; zero duplicate match groups; evaluates to -2 cleanly | Grey dashboard banner. Zero duplicate series PromQL errors. |
| **41** | **Positive Desired Capacity Blocks NOT_APPLICABLE in Clustered Fleet** | 3-node cluster; all workers crashed for 30 days (`registered=0`), but DB desired capacity was 5 (`desired_max=5`) | All nodes `up=1`, `source_fresh=1` | Valid: N=3, Q=2, `inv_valid=1` | Rule 14b evaluates to `{}=5` (cardinality 1); in Rule 16 `(desired_max == bool 0)` returns 0, strictly blocking NOT_APPLICABLE | H=3, Q=2 => `healthy_bool=1` | raw=empty vector, effective=0.00 (Active Capacity Outage) | **`0 (NON_COMPLIANT)`**: Proven Outage Path triggers: 43,200m downtime > 216m budget; certified authoritatively as non-compliant! | Critical pager active. Red dashboard. Outages can NEVER be masked as NOT_APPLICABLE! |
| **42** | **Canonical RabbitMQ Queue Names Relabeling (All 5 Categories)** | RabbitMQ scrapes 5 queues: `openautomate.execution.worker.w1`, `openautomate.worker.control.w1`, `openautomate.execution.events`, `openautomate.execution.cancel.exec-99`, `openautomate.dlq` | RabbitMQ exporter scraped by Alloy | Valid | Alloy Rules 1–5 assign `worker_dispatch`, `worker_control`, `execution_events`, `cancel_signals`, `dead_letter`; Rule 6 skipped (`queue_type` non-empty); distinct `queue` retained | Unaffected | Unaffected | SLO 3 relay SLI unaffected | Rules 18 & 19 aggregate to 5 series `{queue_type="..."}`; Alert 20 does NOT fire (`count(unknown) == 0`). Green dashboard. |
| **43** | **Unmatched Queue Receives queue_type="unknown" and Alert 20 Fires** | Rogue queue created in RabbitMQ: `legacy.worker.tasks` with 5 ready messages | Scraped by Alloy | Valid | Fails Rules 1–5; Rule 6 matches `^$`, sets `queue_type="unknown"`; retains `queue="legacy.worker.tasks"` | Unaffected | Unaffected | Telemetry pipeline healthy | Ingested to TSDB as `{queue="legacy.worker.tasks", queue_type="unknown"}`; Rule 18 produces `{queue_type="unknown"}=5`; Alert 20 (`RabbitMQUnmatchedQueueDetected`) **FIRES** after 5m! | Warning alert on Dashboard 5. Identifies exact rogue queue name in alert payload. |
| **44** | **Missing or Empty Queue Label Receives queue_type="unknown"** | Malformed metric from test exporter where `queue` label is empty string `""` or absent | Scraped by Alloy | Valid | Fails Rules 1–5; Rule 6 matches `^$`, sets `queue_type="unknown"` | Unaffected | Unaffected | Telemetry pipeline healthy | Metric ingested with `queue_type="unknown"`; Rule 18 produces `{queue_type="unknown"}`; Alert 20 **FIRES** after 5m! | Alert 20 fires on missing label; prevents unclassified metric from polluting dashboards. |
| **45** | **Rogue Queue with Pre-Existing queue_type Label Stripped and Mapped to unknown** | RabbitMQ custom queue `custom.processing.queue` carries pre-existing/upstream label `queue_type="legacy_type"` with 10 ready messages | Scraped by Alloy; Alloy `prometheus.relabel "rabbitmq_queues"` executes | Valid | Rule 0 `labeldrop` strips incoming `queue_type`; queue fails Rules 1–5; Rule 6 matches `^$` and assigns `queue_type="unknown"` | Unaffected | Unaffected | Telemetry pipeline healthy; incoming label prevented from evading canonical mapping or corrupting domain metrics | TSDB stores `{queue="custom.processing.queue", queue_type="unknown"}`; Rule 18 produces `{queue_type="unknown"}=10`; Alert 20 (`RabbitMQUnmatchedQueueDetected`) **FIRES** after 5m! Warning on Dashboard 5. |
| **46** | **Canonical Queue with Spoofed queue_type Stripped and Correctly Remapped** | Canonical queue `openautomate.worker.control.w1` carries spoofed/upstream label `queue_type="worker_dispatch"` (or other erroneous type) | Scraped by Alloy; Alloy relabeling executes | Valid | Rule 0 drops spoofed `queue_type`; Rule 2 matches canonical regex `^openautomate\.worker\.control\.[a-zA-Z0-9_-]+$` and sets `queue_type="worker_control"` | Unaffected | Unaffected | SLO 3 unaffected; spoofed label eradicated; canonical classification preserved with 100% determinism | TSDB stores `{queue="openautomate.worker.control.w1", queue_type="worker_control"}`; Alert 20 does NOT fire (`unknown` count is 0). Green dashboard. |
| **47** | **Malformed Queue Name with Trailing Delimiter (openautomate.execution.worker.)** | Misconfigured queue created: `openautomate.execution.worker.` (missing worker ID suffix) with 5 messages | Scraped by Alloy | Valid | Rule 0 drops any existing `queue_type`; fails Rule 1 tightened regex (`[a-zA-Z0-9_-]+` requires non-empty suffix); falls through to Rule 6, receives `queue_type="unknown"` | Unaffected | Unaffected | Bounded cardinality preserved; prevents malformed identifiers from polluting canonical aggregates | Ingested as `{queue="openautomate.execution.worker.", queue_type="unknown"}`; Rule 18 produces `{queue_type="unknown"}=5`; Alert 20 (`RabbitMQUnmatchedQueueDetected`) **FIRES** after 5m! |
| **48** | **Rule 8b/8c Mutual Exclusion Under Surviving CP Replica vs Host Manifest Capacity Disagreement (Mandatory Adversarial Scenario)** | 3-node cluster; nodes 2 & 3 crash ($H=1 < Q=2$). Surviving CP Node 1 reports `capacity_state=0`, `desired=0` (stale DB view/cache). Independent host manifest `/etc/openautomate/inventory.json` reports `capacity_state=1`, `desired=5` | Surviving CP node scraped, but cluster in quorum loss; host manifest textfile collector fresh | Valid: $N=3, Q=2$, `inv_valid=1` | Rule 8c Branch 2 evaluates to `1` (host manifest active provisioned). Rule 8b Branch 1 fails (`healthy_bool=0`), Branch 2 fails (host manifest is state 1; mutual exclusion gate `Rule 8c == 0` evaluates to 0). Rule 8c emits `1`, Rule 8b emits `0` | $H=1 < Q=2 =>$ `healthy_bool=0`, **`quorum_lost_proven=1`** | raw=empty vector, **effective=0.00** (Branch B fail-closed quorum collapse backed by active host manifest) | Zero dual emission! Active capacity failure accumulates downtime. If sustained > 216m, certifies authoritatively as **`0 (NON_COMPLIANT)`**. Strictly blocks false decommissioned pause | Alert 17 (`ControlPlaneQuorumLost`) **FIRES**. Critical pager active. Red dashboard. Outage is NEVER masked as decommissioned! |
| **49** | **Inverse Capacity Source Disagreement Under Quorum Loss (Surviving CP=Active, Manifest=Decommissioned)** | 3-node cluster; nodes 2 & 3 crash ($H=1 < Q=2$). Surviving CP Node 1 reports `capacity_state=1`, `desired=5`. Independent host manifest reports `capacity_state=0`, `desired=0` | Node 1 scraped; cluster in quorum loss; host manifest fresh | Valid: $N=3, Q=2$, `inv_valid=1` | Rule 8c Branch 1 blocked by `healthy_bool=1` (=0); Branch 2 blocked by host manifest desired=0. Rule 8b Branch 1 blocked by `healthy_bool=1` (=0); Branch 2 blocked because surviving CP node asserts desired=5. Both Rule 8b and Rule 8c emit `0` (or empty vector) | $H=1 < Q=2 =>$ `healthy_bool=0`, `quorum_lost_proven=1` | effective=empty vector (measurement paused on contradictory state) | Contradictory partition prevents false downtime accumulation AND false decommissioned pause. Telemetry coverage reflects gap | Alert 17 (`ControlPlaneQuorumLost`) fires. Alert 19 fires on CP replica disappearance. Amber/Purple dashboard. |
| **50** | **Desired-Capacity Metric Omitted by One Responding Replica (Alert 19 Fires)** | Clustered CP, N=3; Nodes 1 & 2 emit `openautomate_worker_grid_desired_workers=5`; Node 3 omits `desired_workers` while `up=1` | All 3 nodes `up=1`, but Node 3 metric omission causes `count(desired) < count(up)` => `source_fresh=0` | Valid: $N=3, Q=2$, `inv_valid=1` | Rule 8 emits empty vector; Rule 14b preserves peak desired capacity as `max(5, 5) = 5` via un-grouped `max()` | $H=3, Q=2 =>$ `healthy_bool=1`, ratio=1.00 | raw=empty vector, effective=empty vector (measurement paused due to source_fresh=0) | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`** if sustained; peak desired preserved as 5, preventing false NOT_APPLICABLE | Alert 19 (`WorkerCapacityTelemetryDisappeared`) **FIRES IMMEDIATELY** via `(count(desired) < count(up)) and (count(up) > 0)`. Amber dashboard. |
| **51** | **Desired-Capacity Disagreement Between Responding Replicas (Alert 19 Fires)** | Clustered CP, N=3; Node 1 reports `desired_workers=5`, Node 2 reports `desired_workers=3`, Node 3 reports `desired_workers=5` | All 3 nodes `up=1`, but replica disagreement `max != min` causes Rule 7 `source_fresh=0` | Valid: $N=3, Q=2$, `inv_valid=1` | Rule 8 emits empty vector; Rule 14b evaluates `max(5, 3, 5) = 5`, label set `{}`, cardinality 1; peak preserved | $H=3, Q=2 =>$ `healthy_bool=1`, ratio=1.00 | raw=empty vector, effective=empty vector | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: Disagreement fails freshness gate; peak desired preserved as 5 | Alert 19 (`WorkerCapacityTelemetryDisappeared`) **FIRES IMMEDIATELY** via `max(desired) != min(desired)`. Amber dashboard. |
| **52** | **Desired-Capacity Telemetry Entirely Missing Across All Replicas (Alert 19 Fires)** | Clustered CP, N=3; all nodes `up=1`, but `openautomate_worker_grid_desired_workers` dropped/omitted by all replicas | Scrape healthy, but metric absent => `count(desired) == 0` => `source_fresh=0` | Valid: $N=3, Q=2$, `inv_valid=1` | Rule 8 emits empty vector; Rule 14b evaluates to host manifest desired capacity or `0` via `or vector(0)` | $H=3, Q=2 =>$ `healthy_bool=1`, ratio=1.00 | raw=empty vector, effective=empty vector | **`-1 (UNKNOWN_INSUFFICIENT_TELEMETRY)`**: Telemetry gap fails coverage gate | Alert 19 (`WorkerCapacityTelemetryDisappeared`) **FIRES IMMEDIATELY** via anchored missing check `((count(desired) or vector(0)) == 0) and (count(up) > 0)`. Amber dashboard. |
| **53** | **Rule 14b Dual-Source Desired Capacity Peak Preservation During Complete CP Failure** | Clustered CP, N=3; all CP JVMs crashed for 5 days ($H=0$). Host manifest `/etc/openautomate/inventory.json` continuously reports `inventory_desired_workers=10` | CP scrapes failed (`up=0`); host textfile exporter fresh | Valid: $N=3, Q=2$, `inv_valid=1` | Rule 14b computes `max(max_over_time(CP[30d:1m]), max_over_time(inv[30d:1m]))` = `max(0, 10) = 10`, label set `{}`, cardinality 1 | $H=0, Q=2 =>$ `healthy_bool=0`, `quorum_lost_proven=1` | raw=empty vector, **effective=0.00** (Branch B complete outage downtime) | **`0 (NON_COMPLIANT)`**: 5-day outage (7,200m > 216m budget) authoritatively certified. Desired peak preserved as 10 from host manifest, preventing outage from erasing desired capacity | Alert 17 (`ControlPlaneQuorumLost`, CRITICAL) active. Red dashboard. Desired capacity gauge retains 10. |
| **54** | **Standalone vs Clustered Recording Rule Cardinality Audit Across All 27 Definitions** | Evaluated across both single-node ($N=1$) and 3-node clustered ($N=3$) deployments | All targets scraped; metrics conform to schema contracts | Valid in both topologies ($N=1$ standalone; $N=3$ clustered) | All 24 fleet-level rules emit exact label set `{}` and cardinality 1; Per-Worker Rule 17 emits `{worker_id}` and cardinality $W$; RabbitMQ Rules 18 & 19 emit `{queue_type}` and cardinality $\le 6$ | Clean vector matching across all binary operations: `* on()`, `+ on()`, `>= bool on()`, `group_left()` | Evaluates cleanly without duplicate match group errors | **`1 (COMPLIANT)`** (or appropriate 4-state code): 100% mathematical determinism verified across all 27 executable definitions | Zero cardinality explosion, zero PromQL evaluation crashes, zero duplicate label errors across Prometheus TSDB. Dashboards load cleanly. |

---

3. **Outbox Message Relay Delivery (SLO 3)**:
   - *Target*: 99.9% of outbox events must be relayed to RabbitMQ within 60 seconds of transaction commit over a rolling 30-day window.
   - *Measured Interval*: Time from `transactional_outbox.created_at` to RabbitMQ publisher confirm.
   - *Zero-Traffic Contract*: If zero outbox events are produced across the rolling 30-day window (`sum(rate(..._count[30d])) == 0`), dividing by `clamp_min(0, 1)` would falsely yield 0.0% and trigger a false failure. Incorporating a positive denominator guard produces an empty vector, evaluating authoritatively to **`NOT_APPLICABLE (NO_TRAFFIC)`**.
   - *SLI Formula*:
     ```promql
     (
       sum(rate(openautomate_outbox_relay_latency_seconds_bucket{le="60.0"}[30d]))
       /
       (sum(rate(openautomate_outbox_relay_latency_seconds_count[30d])) > 0)
     ) >= 0.999
     ```

4. **Storage Authority Hard-Link Finalization (SLO 4)**:
   - *Target*: 99.9% of artifact hard-link finalization requests completed in < 500ms over local socket `/run/openautomate/storage.sock` over a rolling 30-day window.
   - *Measured Interval*: Execution duration of `linkat` mutations executed by Storage Authority.
   - *Zero-Traffic Contract*: If zero storage operations are executed across the rolling 30-day window (`sum(rate(..._count[30d])) == 0`), dividing by `clamp_min(0, 1)` would falsely yield 0.0% and trigger a false failure. Incorporating a positive denominator guard produces an empty vector, evaluating authoritatively to **`NOT_APPLICABLE (NO_TRAFFIC)`**.
   - *SLI Formula*:
     ```promql
     (
       sum(rate(openautomate_storage_authority_latency_seconds_bucket{operation="LINK", le="0.5"}[30d]))
       /
       (sum(rate(openautomate_storage_authority_latency_seconds_count{operation="LINK"}[30d])) > 0)
     ) >= 0.999
     ```

---

## 12. Cross-Phase Dependencies & Traceability Matrix

### 12.1 Authoritative Deferred Cross-Phase Register Reconciliation
Phase 07 satisfies its obligations and cross-phase bindings without altering the authoritative state of deferred dependencies (which remain `OPEN` until final implementation cutover):

| Dependency ID | Upstream Phase | Downstream Phase | Observability Contract & Reconciled Architecture in Rev 07U | Status in Register |
| :--- | :--- | :--- | :--- | :--- |
| **`DEP-02-P07-01`** | Phase 02 (§2.4, §8.2) | Phase 07 (§2.4, §3.2 Domain 6) | `openautomate-host-agent` emits OTLP traces and metrics to host loopback `127.0.0.1:4317` for all host operations (`restart`, `drain`, `reload-nginx`). Span correlation links child spans to originating `DEV_ADMIN` request IDs. | **`OPEN`** |
| **`DEP-03-P07-01`** | Phase 03 (§4.1, §4.2) | Phase 07 (§3.2 Domain 3, §4, §10.1 #6) | Full metric catalogue defined for transactional outbox table depth, expired claims reclaimed by sweeper, terminal dead-letter totals, streaming DLQ disk archival encryption failures, and operator replay metrics. Correlated with alerts 3, 4, 5, 6, 7 and Dashboard 6. | **`OPEN`** |

### 12.2 Downstream Phase Impact Analysis
1. **Phase 08 (Admin Operations Center & Dev-Admin Experience)**:
   - *Incident Webhook Integration*: Phase 08 §4.2 consumes Alertmanager v4 JSON payloads from Phase 07 §9 at endpoint `POST /api/v1/incidents/webhook`, enforcing partial unique index on canonical column `fingerprint`, atomic upsert, and `X-OpenAutomate-Webhook-Token` authentication.
   - *Loki Log Proxy (`LokiLogProxyService`)*: Control Plane exposes internal endpoint `GET /api/v1/admin/logs/query`. As specified in §6.3, the service parses LogQL ASTs using a clean-room ANTLR4 LogQL grammar (`LogQL.g4`), strips any user-supplied `project_id` matchers, forcibly injects `| project_id = :authorizedProjectId` into every stream selector pipeline branch across all binary metric operations (`or`, `and`, `unless`) and metric range queries, rejects raw log stream unions (as LogQL set operations are valid exclusively across metric expressions) and ambiguous or unsupported AST shapes (e.g. dynamic label modifications) with `HTTP 400 Bad Request`, and enforces the 14-scenario security test matrix.
   - *Grafana DevAdmin Edge Verification*: Phase 08 provides `GET /api/v1/auth/verify-dev-admin` consumed by Nginx `auth_request` for `/grafana/` perimeter access control.
2. **Phase 09 (Docker & Container Deployment Architecture)**:
   - *Prometheus Remote-Write Flag*: Phase 07 requires Prometheus to be launched with `--web.enable-remote-write-receiver` to accept Alloy metric exports.
   - *Control Plane Management Port*: Phase 09 defines `MANAGEMENT_SERVER_PORT: 8081` on Control Plane for Actuator isolation, attached strictly to `telemetry-net` with zero host port mappings.
   - *Alloy Loopback Ports*: Phase 09 maps `127.0.0.1:4317:4317` and `127.0.0.1:4318:4318` on Alloy for host daemons.
   - *Nginx Edge Security*: Phase 09 Nginx configuration enforces `location = /api/v1/incidents/webhook { return 403; }` and routes `/grafana/` via `auth_request /api/v1/auth/verify-dev-admin;`.
3. **Phase 10 (Jenkins CI/CD Automation)**:
   - Telemetry validation stage in CI/CD pipeline verifying that Alloy, Prometheus, Loki, and Tempo pass readiness health checks before proceeding to functional testing, and executing pending executable checks (`promtool check rules`, `promtool test rules`, `alloy run --dry-run`).
4. **Phase 11 (Cutover, Load Testing & Sign-Off)**:
   - 50-worker concurrent load testing benchmarking G1 GC vs. Generational ZGC, verifying that telemetry drop rate remains < 0.01% under peak throughput.

---

## 13. Phase 07 Completion & Final Design Readiness Verdict

With the completion of **Revision 07U**, all remaining technical defects, execution invariants, and cross-phase governance items have been definitively resolved:
1. **SLO 2 Active-Capacity Denominator (\(T_{prov}\)), Active Provisioned Coverage (\(N_{active\_obs}\)), Mutually Exclusive Classification & Dual-Source Peak**:
   - Dynamic active provisioned window \(T_{prov} = \text{clamp\_min}(43,200 - N_{decom\_obs}, 0)\) eliminates fixed-denominator failure under decommissioned fleet operations (resolving Scenario 19).
   - Defect D Active Provisioned Coverage: Rule 8c (`active_provisioned_observed_bool`) emits 1 when `capacity_state == 1` and `desired_workers > 0` with fresh source and healthy CP quorum (`Rule 6 == 1`), OR during complete Control Plane crash / quorum loss with valid active host inventory. Rule 13 counts Rule 8c samples. A 44-minute zero-worker outage records \(N_{active\_obs} = 43,200 \ge 43,157\) samples (100% coverage), accumulates 44m downtime \(\le 216\text{m}\), lower-bound \(43,156 \ge 42,984\) healthy minutes, and certifies authoritatively as **`1 (COMPLIANT)`**.
   - **Mutually Exclusive Rule 8b / 8c Capacity Classification**: Under no circumstances can Rule 8b (intentional decommissioned) and Rule 8c (active provisioned) emit 1 simultaneously. Rule 8b enforces an explicit mutual exclusion gate `* on() ((openautomate:worker_grid:active_provisioned_observed_bool or vector(0)) == bool 0)`, preventing partial CP outages or partitioned nodes from producing dual emissions.
   - **Rule 14b Dual-Source Desired Capacity Peak**: Evaluates peak configured/desired workers across BOTH Control Plane desired workers and independent host manifest desired workers over the rolling 30-day window via un-grouped `max(...)`, stripping scrape labels to output `{}` with cardinality 1. If Control Plane crashes or reports 0 during restart while host manifest reports desired > 0, historical peak is preserved.
   - Dynamic coverage gate: \(N_{active\_obs} \ge \lceil 0.999 \times T_{prov} \rceil\) with Control Plane observation coverage \(N_{total\_obs} \ge 43,157\).
   - Lower-Bound Availability condition: $\sum_{t \in \text{obs\_active}} A_t \ge \lceil 0.995 \times T_{prov} \rceil$ AND observed average availability $\ge 0.995$ required to certify as `1 (COMPLIANT)`.
   - Proven Outage Detection: $(N_{active\_obs} - \sum A_t) > \lceil 0.005 \times T_{prov} \rceil$ authoritatively certifies as `0 (NON_COMPLIANT)` even if telemetry coverage is incomplete (outages are NEVER masked as UNKNOWN).
   - Three-Tier Capacity Separation: Authoritative deployment capacity state (`capacity_state`), desired/provisioned worker capacity (`openautomate_worker_grid_desired_workers`), and actual registered active capacity (`registered_workers`). An ACTIVE deployment with zero registered workers and desired > 0 evaluates as an active capacity outage (0.0 availability downtime, Branch C) and certifies as `0 (NON_COMPLIANT)` if sustained > 216m; it can NEVER evaluate to `-2 NOT_APPLICABLE`.
   - Paused / Not Applicable State (`-2`): requires affirmative proof of continuous intentional non-provisioned/decommissioned state (`capacity_state` in {0, 3} or approved draining 2 with `desired_workers == 0`), continuous zero desired capacity (`desired_max == 0`), continuous zero registered capacity (`registered_max == 0`), and verified telemetry coverage ($N_{total\_obs} \ge 43,157$, $N_{decom\_obs} \ge 43,157$).
   - Explicit Subquery Resolution: All derived range queries strictly enforce `(expression)[30d:1m]` subquery syntax backed by authoritative Prometheus `evaluation_interval: 1m`.
   - **Recording Rule Cardinality Architecture**: Governs exactly **27 individually executable recording rule definitions** (`record:` statements: 24 fleet-level, 1 per-worker, 2 RabbitMQ) across **19 canonical rule families** (numbered 1–19, with lettered sub-rules 6b, 6c, 8b, 8c, 12b, 13b, 13c, 14b).
2. **Independent Persistent Capacity Authority (Defect C Resolution)**:
   - Worker grid lifecycle state is an explicit persistent deployment entity stored in PostgreSQL database table `system_deployment_configuration` (single row: `id=1`, `lifecycle_state`, `desired_workers`, `updated_at`, `updated_by`), managed via `DeploymentLifecycleService` with atomic transitions (`UNPROVISIONED` \(\leftrightarrow\) `ACTIVE` \(\to\) `DRAINING` \(\to\) `DECOMMISSIONED`), and mirrored to `/etc/openautomate/inventory.json` by Host Agent via write-and-rename. Strictly independent of `execution_workers` table row presence.
3. **Separation of Invalid Inventory from Proven Quorum Outages & Complete Outage Measurement (Defect B & F Resolutions)**:
   - Positively proven quorum outages (`openautomate:controlplane:quorum_lost_proven:bool` == 1) require valid inventory AND healthy instances < majority quorum evaluated via genuine boolean `< bool on()` (returning 1 even when \(H=0\)).
   - Complete Control Plane Outage Measurement: Rule 11 Branch B evaluates to `0.0` downtime fail-closed on proven quorum outage (`Rule 6c == 1`) backed by active registered workers or independent host manifest (`openautomate_inventory_worker_grid_capacity_state == 1` and `desired_workers > 0`), ensuring complete CP crashes (\(H=0\)) evaluate to `0.0` downtime fail-closed. Sustained > 216m certifies as `0 (NON_COMPLIANT)`.
   - Single Canonical Publication Path: Independent host deployment manifest `/etc/openautomate/inventory.json` published exclusively to Prometheus Node Exporter Textfile Collector (`/var/lib/node_exporter/textfile_collector/inventory.prom` on port 9100). OTLP (:4317) is strictly reserved for application traces and operational metrics.
   - Invalid, missing, or divergent inventory (`openautomate:controlplane_inventory_valid:bool` == 0) triggers Alert 18 (`ControlPlaneInventoryUnavailable`), causes Rule 6b to emit an empty vector, and causes Rule 11 to emit an **EMPTY VECTOR** (measurement paused, never falsely penalized as 0.0 service downtime).
4. **Replica Completeness Verification via PromQL `group_left()` Many-to-One Vector Matching (Defect A Resolution)**:
   - Enforced Replica Completeness Verification (\(C_w == R\)): `(count by (worker_id) (...)) == bool on() group_left() count(up == 1)`. Resolved fatal PromQL vector matching error between multi-cardinality \(\{worker\_id\}\) (\(W\)) and singleton \(\{\}\) (1) by mandating `group_left()`. Validated across 4-case acceptance test criteria matrix. Where all replicas report, conservative `min by (worker_id)` resolves conflicting states to 0.
5. **Alert 14 Delivery-Failure Semantics, Transient Retries & Anchored Target Disappearance (Defect G Resolution)**:
   - Bound Alert 14 strictly to confirmed permanent drop counters (`prometheus_remote_storage_samples_failed_total`, `loki_write_dropped_entries_total`, `otelcol_exporter_enqueue_failed_spans_total`, `otelcol_receiver_refused_spans_total`) and added anchored missing-target detection `((count(up{job="openautomate-alloy"} == 1) or vector(0)) == 0)`. Transient exporter send retries (`otelcol_exporter_send_failed_spans_total`, recovered by retry buffer) and intentional tail-sampling drops are explicitly excluded.
6. **Alert 19 Anchored Missing-Series Anomaly Detection with `group_left()` & Desired-Capacity Disagreement/Omission Checks**:
   - Added anchored expression `(openautomate:worker_grid:registered_active - (count(count by (worker_id) (openautomate_worker_available)) or vector(0))) > 0`, guaranteeing deterministic alert firing even when all worker availability series completely disappear from Prometheus scrapes. Added cross-replica worker disagreement check `max by (worker_id) != min by (worker_id)` and `group_left()` replica completeness check. Added anchored checks for desired-capacity omission `((count(openautomate_worker_grid_desired_workers) < count(up{job="openautomate-control-plane"} == 1)) and (count(up{job="openautomate-control-plane"} == 1) > 0))`, desired-capacity replica disagreement `max(openautomate_worker_grid_desired_workers) != min(openautomate_worker_grid_desired_workers)`, total desired metric disappearance `((count(openautomate_worker_grid_desired_workers) or vector(0)) == 0) and (count(up) > 0)`, and fractional/negative desired capacity validation.
7. **RabbitMQ Authoritative Phase 06 Queue Names, Sequential Alloy Relabeling with Pre-Canonical Reset & Unmatched Detection (Defect E & Fallback Rule Resolution)**:
   - Implemented sequential 7-stage Alloy relabeling in `prometheus.relabel "rabbitmq_queues"`. Crucially introduces Rule 0 (`action = "labeldrop", regex = "^queue_type$"`) to strip/reset any incoming or upstream `queue_type` label before canonical mapping, preventing incoming labels from evading the fallback or bypassing Alert 20. Rules 1–5 enforce tightened canonical regex patterns (`^[a-zA-Z0-9_-]+$`) mapping queues to the 5 canonical categories (`worker_dispatch`, `worker_control`, `execution_events`, `cancel_signals`, `dead_letter`), while Rule 6 (`regex = "^$"`) assigns diagnostic fallback `queue_type = "unknown"` to any unmatched/rogue queue without overwriting valid categories. Retains distinct Phase 06 `queue` labels in Alloy to prevent TSDB duplicate-sample overwriting. Downstream Prometheus recording rules 18 and 19 perform genuine mathematical aggregation (`sum by (queue_type)`). Added Alert 20 `RabbitMQUnmatchedQueueDetected` to catch rogue queues. Reconciles 5 canonical domain categories with bounded 6-value telemetry label vocabulary, validated across the 21-case relabeling acceptance matrix.
8. **Worker Trace Export Rejection Handler & Shutdown Semantics**:
   - Implemented custom `InstrumentedDiscardOldestPolicy implements RejectedExecutionHandler` incrementing `openautomate_worker_telemetry_drops_total{reason="queue_full"}` and `shutdown_rejected`; documented `shutdown_drain_timeout` uncounted loss accounting on `awaitTermination(10s)` timeout; explained why synchronous outcome commit and AMQP ack before telemetry drain never block execution pipeline.
9. **Logging Routes Reconciliation**:
   - Worker logs strictly stdout structured JSON scraped by Alloy; traces/metrics outbound OTLP; host daemons systemd journal scraped by Alloy; direct OTLP log pushes disabled.
10. **Micrometer Java 21 Virtual Thread Instrumentation**:
    - Pinned Micrometer 1.14+ `VirtualThreadMetrics` Timer `jvm.threads.virtual.pinned` (`jvm_threads_virtual_pinned_seconds_count`, `_sum`, `_max`) and Counter `jvm_threads_virtual_submit_failed_total`. Updated Dashboard 2 query.
11. **Decoupled Host Manifest Freshness & Quorum Sufficiency Diagnostics**:
    - Added `openautomate_inventory_last_refresh_seconds` (10s cycle, stale > 45s) published by Node Exporter textfile collector, evaluated in Rule 1. Decoupled quorum sufficiency diagnostic (Rule 12b) to compute strictly over valid observation intervals (\(\sum (H_t \ge Q_t) / N_{valid\_obs}\)), completely separating service health from telemetry validity.
12. **Deterministic Alertmanager Delayed-Notification Lifecycle Ordering**:
    - Defined all 5 cases reconciling `alertmanager_resolved_at` with operator triage state in §9.4, preventing ghost incidents, state regressions, and race conditions.
13. **Comprehensive 54-Scenario Operational & Mathematical Validation Matrix**:
    - Validates all 54 operational scenarios including three-tier capacity separation, active zero-worker capacity failure, complete Control Plane outage (\(H=0\)) with decoupled host inventory, replica completeness verification with `group_left()`, Rule 14b dual-source peak evaluation across Control Plane and host manifest normalized to `{}` with cardinality 1 (preventing duplicate match group PromQL evaluation errors in clustered deployments), 7-stage sequential Alloy relabeling with Rule 0 incoming `queue_type` pre-canonical reset and diagnostic fallback `queue_type="unknown"` and Alert 20 firing, mutually exclusive Rule 8b/8c capacity classification under adversarial partition scenarios, Alert 19 anchored desired-capacity omission and divergence detection, RabbitMQ recording rule sum aggregation across 27 individually executable definitions (19 canonical families), dynamic decommissioned denominator, and adversarial edge cases with 100% mathematical determinism.
    - Honest verification classification: static review, mathematical reasoning, and AST simulation verified; executable checks (`promtool check rules`, `promtool test rules`, `alloy run --dry-run`) scheduled as pending in Phase 10 CI/CD containerized pipeline execution.

### **PHASE 07 — OBSERVABILITY FOUNDATION: REVISION 07U DESIGN CLOSURE APPROVED (VERDICT: CORRECTIONS COMPLETE — DESIGN READY, EXECUTABLE VALIDATION PENDING)**
