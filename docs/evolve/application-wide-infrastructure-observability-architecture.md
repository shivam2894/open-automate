# OpenAutomate — Application-Wide Infrastructure Observability Architecture
## Revision 3.4: Push-Based Worker Telemetry, Low-Cardinality LogQL, Distributed Tracing & Multi-VM Telemetry Pipeline

> **Document Version**: 3.4.0 (Authoritative Master Specification)  
> **Status**: PROPOSED TECHNICAL DESIGN (PENDING EXECUTIVE APPROVAL)  
> **Scope**: Observability, Centralized Logging, Push-Based Worker Metrics, Distributed Tracing, Alerting & Governance  
> **Target Infrastructure**: PostgreSQL 18, RabbitMQ 3.13+, Redis 7.2+, OpenAutomate Control Plane, Stateless Grid Workers, Grafana Telemetry Stack  
> **Deployment Target**: AlmaLinux 10 (Single-VM Initial with Host Nginx, Multi-VM Grid Scalability)  
> **Author**: OpenAutomate Core Architecture Group  
> **Date**: November 2026

---

## 1. Executive Summary & Mandatory Architectural Corrections

Revision 3.4 resolves all material contradictions identified during the independent review of Revision 3.1:

1. **Strict Worker Zero-Inbound-Port Invariant**:
   - In Revision 3.1, workers were mistakenly assigned an inbound HTTP listener on port `8081` (`/actuator/prometheus`). This violated the fundamental security invariant that workers have **zero inbound listening ports**.
   - **Revision 3.4 Correction**: Workers run in headless container mode (`spring.main.web-application-type=none`) with **zero inbound HTTP ports**. Telemetry is strictly **push-based**: Worker Micrometer exports metrics outbound via OTLP/gRPC to Grafana Alloy. Worker traces export outbound via OTLP/gRPC to Grafana Alloy. Worker application logs are emitted to structured JSON `stdout` and scraped from Docker container log files by Grafana Alloy.
2. **Loki Label Cardinality Correction**:
   - In Revision 3.1, high-cardinality values (`execution_id`, `trace_id`, `worker_incarnation_id`) were improperly proposed as indexed stream labels.
   - **Revision 3.4 Correction**: Only bounded, low-cardinality streams are indexed as Loki labels (`service_name`, `environment`, `severity`, `browser_engine`, `host_name`, `container_name`). All high-cardinality identifiers are treated as structured metadata or parsed JSON payload fields, queried via LogQL JSON parsers without index explosion.
3. **Realistic Service Logging Pipelines**:
   - PostgreSQL, RabbitMQ, Redis, and Nginx do not use Log4j 2. Revision 3.4 specifies native log parsers for each daemon.
4. **Tempo Architecture & TraceQL Grounding**:
   - Tempo is explicitly defined as an object-storage-backed trace ID look-up and TraceQL scanning engine, supplemented by the Tempo `metrics-generator` pushing SpanMetrics to Prometheus.
5. **Canonical Telemetry Collector Pipeline**:
   - All application components and workers push telemetry through Grafana Alloy as the unified local collector.

```mermaid
flowchart TD
    subgraph Host_AlmaLinux["Host VM / Multi-VM Node (AlmaLinux 10)"]
        subgraph Workers_ZeroInbound["Stateless Worker Grid (Zero Inbound Ports)"]
            W_CR["Worker Chromium\n(headless web-application-type=none)"]
            W_FF["Worker Firefox\n(headless web-application-type=none)"]
            W_WK["Worker WebKit\n(headless web-application-type=none)"]
        end

        subgraph ControlPlane_Container["Control Plane"]
            CP["OpenAutomate Control Plane\n(Spring Boot 3.3.5 / Port 8080)"]
        end

        subgraph Infrastructure_Containers["Data & Broker Services"]
            PG["PostgreSQL 18\n(Port 5432)"]
            RMQ["RabbitMQ 3.13+\n(Ports 5672, 15672, 15692)"]
            RDS["Redis 7.2+\n(Port 6379)"]
        end

        subgraph LocalCollector["Unified Telemetry Collector"]
            ALLOY["Grafana Alloy Daemon\n(OTLP gRPC: 4317 / Docker Log Tailer)"]
        end

        subgraph Exporters["Stateless Host & Service Exporters"]
            CADV["cAdvisor (Port 8080 internal)"]
            NODE["Node Exporter (Port 9100)"]
            PG_EXP["postgres_exporter (Port 9187)"]
            RDS_EXP["redis_exporter (Port 9121)"]
        end

        subgraph CentralTelemetryCore["Centralized Observability Core"]
            PROM["Prometheus 2.54+\n(TSDB Metrics Storage :9090)"]
            LOKI["Grafana Loki 3.1+\n(Chunk Storage :3100)"]
            TEMPO["Grafana Tempo 2.6+\n(Block Storage :3200)"]
            ALERT["Alertmanager 0.27+\n(Routing & Silencing :9093)"]
            GRAF["Grafana 11.3+\n(Dashboards & Explorer :3000)"]
        end
    end

    %% Worker Push Telemetry (Strictly Outbound)
    W_CR & W_FF & W_WK -- "1. Outbound OTLP Metrics (Push gRPC:4317)" --> ALLOY
    W_CR & W_FF & W_WK -- "2. Outbound OTLP Traces (Push gRPC:4317)" --> ALLOY
    W_CR & W_FF & W_WK -- "3. Log4j 2 JSON stdout" --> ALLOY

    %% Control Plane Telemetry
    CP -- "Outbound OTLP Traces (Push gRPC:4317)" --> ALLOY
    CP -- "Log4j 2 JSON stdout" --> ALLOY
    CP -- "Scrape /actuator/prometheus" --> PROM

    %% Native Broker & DB Metrics
    RMQ -- "Scrape :15692/metrics" --> PROM
    PG --> PG_EXP --> PROM
    RDS --> RDS_EXP --> PROM
    CADV & NODE --> PROM

    %% Native Service Logs
    RMQ & RDS & PG -- "stdout/stderr" --> ALLOY

    %% Collector Forwarding
    ALLOY -- "Loki Push API (3100)" --> LOKI
    ALLOY -- "OTLP Trace Forwarding (4317)" --> TEMPO
    ALLOY -- "Prometheus Remote Write (9090)" --> PROM

    %% Dashboards & Alerts
    PROM --> GRAF
    LOKI --> GRAF
    TEMPO --> GRAF
    PROM -- "Firing Alerts" --> ALERT
    ALERT -- "Webhook Incident Notifications" --> CP
```

---

## 2. Worker Zero-Inbound-Port Telemetry Specification

### 2.1 The Architectural Invariant (INV-3)
Standalone worker daemons (`openautomate-worker.jar`) execute untrusted web automation workloads against external web applications. To eliminate any inbound attack surface:
- Workers have **ZERO listening network ports**.
- Workers do **NOT** run an embedded HTTP server (Tomcat, Jetty, or Undertow). `spring.main.web-application-type=none` is strictly enforced.
- The previous Revision 3.1 design proposing `/actuator/prometheus` on port `8081` is **permanently excised**.

### 2.2 Push-Based OTLP Metrics Pipeline
Worker application and Playwright execution metrics are exported outbound via OpenTelemetry:
1. **Micrometer OTLP Registry**: The worker includes `io.micrometer:micrometer-registry-otlp`.
2. **Push Interval**: Every 10 seconds, the worker batches active counters, gauges, and timers and initiates an **outbound gRPC connection** to the local Grafana Alloy collector at `alloy:4317`.
3. **Exported Worker Metrics**:
   - `openautomate.worker.slots.total`: Configured concurrency capacity (default: 2).
   - `openautomate.worker.slots.occupied`: Active Playwright browser sessions currently running.
   - `openautomate.worker.browser.launches`: Total browser launch count.
   - `openautomate.worker.browser.crashes`: Total abnormal browser terminations.
   - `openautomate.worker.step.duration`: Execution time histogram per automated test step.
   - `openautomate.worker.heartbeat.rtt`: Round-trip lease renewal latency.
4. **Alloy Ingestion & Prometheus Exposing**:
   - Grafana Alloy receives OTLP metrics over gRPC port `4317` via its `otelcol.receiver.otlp` component.
   - Alloy forwards the metrics to Prometheus using either `prometheus.remote_write` or exposes them on Alloy's internal metrics scrape endpoint (`alloy:12345/metrics`).

---

## 3. Loki Low-Cardinality Label Architecture & LogQL Strategy

### 3.1 The Cardinality Hazard & Design Correction
In Grafana Loki, every unique combination of label key-value pairs creates a new **stream**. Creating streams with high-cardinality values (such as `execution_id`, `trace_id`, or `worker_incarnation_id`) creates millions of tiny chunk streams, exhausting Loki index memory and degrading query performance.

### 3.2 Authoritative Label vs. Structured Metadata Rules

```mermaid
flowchart LR
    LOG_LINE["Incoming Structured JSON Log Line"] --> PARSER["Alloy / Docker Log Parser"]
    
    subgraph StreamLabels["Indexed Stream Labels (Low Cardinality ONLY)"]
        L1["service_name (e.g. openautomate-worker)"]
        L2["environment (e.g. production)"]
        L3["severity (e.g. ERROR, WARN, INFO)"]
        L4["browser_engine (e.g. chromium, firefox, webkit)"]
        L5["host_name (e.g. almalinux-vm-01)"]
        L6["container_name (Controlled Cardinality: 15 containers)"]
    end

    subgraph StructuredMetadata["Structured Metadata / Parsed Payload (High Cardinality)"]
        M1["execution_id"]
        M2["suite_execution_id"]
        M3["project_id"]
        M4["trace_id & span_id"]
        M5["worker_id & worker_incarnation_id"]
        M6["message_id"]
        M7["action_type & step_index"]
        M8["stack_trace & error_type"]
    end

    PARSER --> StreamLabels
    PARSER --> StructuredMetadata
```

| Field Name | Storage Classification | Indexed Stream Label? | Description & Justification |
| :--- | :--- | :--- | :--- |
| `service_name` | Stream Label | **YES** | Low cardinality (`control-plane`, `worker`, `rabbitmq`, `redis`, `postgres`, `nginx`). |
| `environment` | Stream Label | **YES** | Low cardinality (`production`, `staging`, `development`). |
| `severity` | Stream Label | **YES** | Low cardinality (`INFO`, `WARN`, `ERROR`, `FATAL`, `DEBUG`). |
| `browser_engine` | Stream Label | **YES** | Low cardinality (`chromium`, `firefox`, `webkit`, `none`). |
| `container_name` | Stream Label | **YES** | Bounded cardinality (15 named containers in Docker Compose). |
| `execution_id` | **Parsed Field / Metadata** | **NO** | High cardinality (UUID per test run). Filtered via LogQL JSON expression. |
| `suite_execution_id` | **Parsed Field / Metadata** | **NO** | High cardinality (UUID per suite run). Filtered via LogQL JSON expression. |
| `project_id` | **Parsed Field / Metadata** | **NO** | High cardinality across multi-tenant deployments. Enforced in query filter. |
| `trace_id` / `span_id` | **Parsed Field / Metadata** | **NO** | High cardinality. Linked to Tempo trace view via derived fields. |
| `worker_incarnation_id`| **Parsed Field / Metadata** | **NO** | High cardinality. Preserved for worker restart forensics. |

### 3.3 Authoritative LogQL Query Strategy
To find all logs for a specific execution across Control Plane, Workers, and Browser execution without exploding the Loki index:

```logql
{service_name=~"openautomate-.*", environment="production"} 
  | json 
  | execution_id = "004fd3ed-d651-4342-88b9-bc5b9c07d381"
```

To filter errors for a specific worker:
```logql
{service_name="openautomate-worker", severity="ERROR", browser_engine="firefox"} 
  | json 
  | worker_id = "worker-docker-firefox-01"
```

### 3.4 Loki Storage, Compaction & Retention
- **Chunk Storage**: Local filesystem directory `/data/open-automate/loki/chunks` (Single-VM) or MinIO / S3 bucket (Multi-VM).
- **Index Format**: `tsdb` shipper index format with 24-hour table periods.
- **Compaction**: Loki compactor runs continuously, merging chunks older than 2 hours and enforcing retention rules:
  - Worker application logs: **7 days**.
  - Control Plane logs: **14 days**.
  - Infrastructure service logs (DB, Broker): **14 days**.
  - Debug logs: **24 hours**.

---

## 4. Realistic Centralized Logging Pipeline by Service

```mermaid
flowchart TD
    subgraph ServiceLogSources["Service-Specific Log Formats"]
        S_APP["Control Plane & Workers\n(Log4j 2 JSON stdout)"]
        S_RMQ["RabbitMQ 3.13\n(log.console.formatter = json stdout)"]
        S_RDS["Redis 7.2\n(Standard Text stdout)"]
        S_PG["PostgreSQL 18\n(log_destination = stderr / text)"]
        S_NGX["Nginx Edge\n(JSON access.log format)"]
    end

    subgraph DockerHost["Host Docker Engine (/var/lib/docker/containers)"]
        D_LOGS["Docker JSON-File Driver\n(max-size: 50m, max-file: 3)"]
    end

    subgraph AlloyEngine["Grafana Alloy Log Pipeline"]
        A_DISC["discovery.docker\n(Inspects Container Names & Labels)"]
        A_TAIL["loki.source.file\n(Tracks Offsets in positions.yaml)"]
        A_PARSE["loki.process\n(Service-Specific JSON/Regex Stages)"]
    end

    subgraph LokiStorage["Grafana Loki"]
        L_PUSH["POST /loki/api/v1/push\n(Compressed Chunks)"]
    end

    S_APP & S_RMQ & S_RDS & S_PG & S_NGX --> D_LOGS
    D_LOGS --> A_DISC --> A_TAIL --> A_PARSE --> L_PUSH
```

### 4.1 Log Formats & Parser Configurations

1. **Control Plane & Workers**:
   - *Format*: Native Log4j 2 JSON Layout emitting single-line JSON records to stdout.
   - *Parser*: Alloy `stage.json` extracts `timestamp`, `severity`, `logger_name`, `message`, `stack_trace`, and structured metadata.
2. **RabbitMQ 3.13**:
   - *Format*: Structured JSON on stdout configured via `rabbitmq.conf`:
     ```ini
     log.console = true
     log.console.level = info
     log.console.formatter = json
     ```
   - *Parser*: Alloy `stage.json` extracts RabbitMQ `level`, `msg`, `pid`, `subsystem`.
3. **Redis 7.2**:
   - *Format*: Native Redis text logging (`[pid] timestamp level message`).
   - *Parser*: Alloy `stage.regex` parses standard Redis log lines:
     `^(?P<pid>\d+):(?P<role>[XCSM]) (?P<timestamp>\d+ \w+ \d+:\d+:\d+\.\d+) (?P<level>[.*#-]) (?P<message>.*)$`
4. **PostgreSQL 18**:
   - *Format*: Configured in `postgresql.conf`:
     ```ini
     log_destination = 'stderr'
     logging_collector = off
     log_line_prefix = '%m [%p] %q%u@%d '
     ```
   - *Parser*: Alloy `stage.multiline` groups multi-line SQL error stack traces, followed by `stage.regex` extracting timestamp, PID, user, database, and query error text.
5. **Nginx Edge Proxy**:
   - *Format*: Structured JSON access log configured in `nginx.conf`:
     ```nginx
     log_format json_analytics escape=json
       '{"time_local":"$time_iso8601",'
       '"client_ip":"$remote_addr",'
       '"request_method":"$request_method",'
       '"request_uri":"$request_uri",'
       '"status":$status,'
       '"body_bytes_sent":$body_bytes_sent,'
       '"request_time":$request_time,'
       '"upstream_response_time":"$upstream_response_time"}';
     access_log /var/log/nginx/access.json.log json_analytics;
     ```
   - *Parser*: Alloy `stage.json` parses web access metrics.

### 4.2 Log Continuity, Rotation & Crash Guarantees
- **File Offset Tracking**: Alloy writes file offsets and device inodes to a persistent volume mount at `/data/open-automate/alloy/positions.yaml`.
- **Container Restart Continuity**: When a worker or Control Plane container restarts, Docker creates a new container ID or continues writing to the current log file. Alloy correlates the container name via the Docker socket, checks `positions.yaml`, and resumes streaming from the exact byte offset within 500ms of container boot.
- **Log Rotation Handling**: Docker rotates files when reaching 50MB (`max-file: 3`). Alloy detects file truncation and inode rotation, draining the rotated file before opening the newly created file.
- **Realistic Durability Statement**: Under ungraceful host power loss (kernel crash or power cut), logs buffered in container stdout pipes that were not yet flushed to `/var/lib/docker/containers` may be lost (typically < 100ms of log stream). Zero log loss cannot be guaranteed without synchronous file sync (`fsync`), which would degrade Playwright execution performance.

---

## 5. Grafana Tempo Distributed Tracing Architecture

### 5.1 Architecture & Search Mechanism
Tempo does **NOT** operate as an arbitrary indexed SQL database. Tempo stores traces as immutable compacted blocks partitioned by time in `/data/open-automate/tempo/blocks`.

```mermaid
flowchart TD
    subgraph TelemetrySpans["Distributed Span Generation"]
        S_CP["Control Plane REST Span\n(W3C traceparent injected)"]
        S_PUB["Outbox Publisher Span\n(AMQP traceparent header)"]
        S_WORKER["Worker Execution Span\n(Child of AMQP Header)"]
        S_PW["Playwright Step Span\n(Child of Worker Span)"]
    end

    subgraph AlloyCollector["Grafana Alloy Daemon"]
        OTEL_REC["otelcol.receiver.otlp (:4317)"]
        OTEL_EXP["otelcol.exporter.otlp (:4317)"]
    end

    subgraph TempoStorage["Grafana Tempo Core"]
        INGEST["Tempo Ingester (gRPC 4317)"]
        BLOCKS["Block Storage Partition (2-hour blocks)"]
        METRICS_GEN["Tempo metrics-generator\n(SpanMetrics & ServiceGraphs)"]
    end

    subgraph PrometheusScrape["Prometheus TSDB"]
        PROM_TSDB["SpanMetrics Time-Series\n(traces_spanmetrics_latency_bucket)"]
    end

    subgraph GrafanaUI["Grafana 11.3 UI"]
        GRAF_TRACE["TraceQL Waterfall View\n(Search by trace_id or TraceQL)"]
    end

    S_CP & S_PUB & S_WORKER & S_PW --> OTEL_REC --> OTEL_EXP --> INGEST --> BLOCKS
    INGEST --> METRICS_GEN --> PROM_TSDB
    PROM_TSDB --> GRAF_TRACE
    BLOCKS --> GRAF_TRACE
```

1. **Primary Lookup**: Fast direct lookup by 128-bit hex `trace_id`. The Control Plane stores the root `trace_id` in PostgreSQL `executions.trace_id`. The Admin UI links directly to Tempo via URL: `/explore?left={"datasource":"tempo","queries":[{"query":"${trace_id}"}]}`.
2. **TraceQL Search**: Tempo searches trace spans using TraceQL expressions over structured span attributes:
   ```traceql
   { resource.service.name = "openautomate-worker" && span.status = "error" } 
     | select(span.execution_id, span.step_index)
   ```
3. **Tempo Metrics-Generator (SpanMetrics)**: Tempo inspects incoming span streams in real time, synthesizing standard RED metrics (Rate, Errors, Duration) and exporting them to Prometheus. This enables Grafana dashboards to display request latency histograms and error rates without querying raw trace blocks.
4. **Sampling Strategy**:
   - Failed test executions: **100% sampling** (tail-based or head-based error sampling).
   - Successful automated test runs: **100% sampling** during development; **20% sampling** in high-throughput production grids.
   - Internal health checks (`/actuator/health`, `redis ping`): **0% sampling** (dropped at collector).

---

## 6. Multi-VM Distributed Telemetry Pipeline

When OpenAutomate scales from a single VM to a distributed multi-node grid (Control Plane VM + dedicated Worker Grid VMs):

```mermaid
flowchart LR
    subgraph WorkerVM_1["Worker Node 1 (AlmaLinux 10)"]
        W1["Workers (Cr/Ff/Wk)"]
        ALLOY_1["Local Grafana Alloy Daemon"]
    end

    subgraph WorkerVM_2["Worker Node 2 (AlmaLinux 10)"]
        W2["Workers (Cr/Ff/Wk)"]
        ALLOY_2["Local Grafana Alloy Daemon"]
    end

    subgraph CentralHubVM["Central Control Plane & Telemetry Host"]
        HUB_LOKI["Central Grafana Loki (:3100)"]
        HUB_TEMPO["Central Grafana Tempo (:4317)"]
        HUB_PROM["Central Prometheus (:9090)"]
        HUB_GRAF["Central Grafana UI (:3000)"]
    end

    W1 -- "OTLP Push & stdout" --> ALLOY_1
    W2 -- "OTLP Push & stdout" --> ALLOY_2

    ALLOY_1 & ALLOY_2 -- "mTLS WireGuard / HTTPS Push" --> HUB_LOKI
    ALLOY_1 & ALLOY_2 -- "mTLS OTLP gRPC (Port 4317)" --> HUB_TEMPO
    ALLOY_1 & ALLOY_2 -- "Prometheus Remote Write (Port 9090)" --> HUB_PROM
```

- **Local Collector per VM**: Every remote worker host runs a lightweight local Grafana Alloy daemon.
- **Network Boundary Security**: Remote Alloy agents push telemetry to the central host over TLS (mTLS) or an encrypted WireGuard VPN tunnel (`10.100.0.0/24`). No monitoring ports are exposed to the public internet.
- **Local Buffering**: If the network connection between a worker VM and the central host is interrupted, Alloy buffers telemetry records on disk (`file_storage` WAL buffer, max 2GB) and resumes delivery upon network reconnection.

---

## 7. Storage, Retention & Disk Exhaustion Safeguards

To ensure that telemetry data does not exhaust host disk storage:

| Subsystem | Storage Engine | Retention Window | Storage Budget (15-Day Target) | Auto-Pruning & Enforcement |
| :--- | :--- | :--- | :--- | :--- |
| **Prometheus** | Local TSDB Blocks | 15 Days | **12 GB** | `--storage.tsdb.retention.time=15d`, `--storage.tsdb.retention.size=15GB` |
| **Loki Logs** | Snappy Chunks | 14 Days (App), 7 Days (Workers) | **18 GB** | Loki Compactor table cleanup rules |
| **Tempo Traces** | Parquet Blocks | 15 Days | **10 GB** | Tempo Block Compactor retention config |
| **Artifact Storage** | Host Filesystem (`/artifacts`)| Managed Retention | **45 GB** | Explicit retention policies with impact preview |
| **TOTAL BUFFER** | Host Storage Volume | N/A | **85 GB Total** | Minimum host volume size: **200 GB NVMe** (40GB safety buffer) |

---

## 8. Verification Invariants & Readiness Status

1. **Zero Inbound Ports on Workers**: Workers maintain zero open ports; all metrics, traces, and logs flow strictly outbound to Alloy.
2. **Cardinality Safety**: Loki indexes only 6 bounded low-cardinality stream labels; high-cardinality IDs are stored as structured JSON metadata.
3. **Trace-to-Log Correlation**: LogQL queries extract `trace_id`, providing one-click navigation between log lines in Loki and span waterfalls in Tempo.


---

## 7. Concrete Spring Boot 3.3.5 OTLP Metrics & Tracing Configuration (Revision 3.4)

### 7.1 Exact Maven Dependency Alignment
In Spring Boot 3.3.5, metrics export and distributed tracing utilize distinct Micrometer bridges:

```xml
<!-- Distributed Tracing via OpenTelemetry Bridge -->
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-tracing-bridge-otel</artifactId>
</dependency>
<dependency>
    <groupId>io.opentelemetry</groupId>
    <artifactId>opentelemetry-exporter-otlp</artifactId>
</dependency>

<!-- Push-Based Metrics Export via Micrometer OTLP Registry -->
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-registry-otlp</artifactId>
</dependency>
```

### 7.2 Transport Protocol & Endpoint Specification
- **Tracing (gRPC over Port 4317)**: OpenTelemetry OTLP exporter transmits trace batches over HTTP/2 gRPC to Grafana Alloy at `http://alloy:4317`.
- **Metrics (HTTP/Protobuf over Port 4318)**: `micrometer-registry-otlp` natively transmits push metrics over HTTP POST with Protobuf payloads to Grafana Alloy at `http://alloy:4318/v1/metrics` every 10 seconds.
- **Grafana Alloy Receiver Configuration**:
```alloy
otelcol.receiver.otlp "default" {
  grpc {
    endpoint = "0.0.0.0:4317"
  }
  http {
    endpoint = "0.0.0.0:4318"
  }

  output {
    metrics = [otelcol.exporter.prometheus.metrics.input]
    traces  = [otelcol.exporter.otlp.tempo.input]
  }
}
```

### 7.3 DEV_ADMIN Telemetry Authorization Safeguards
All telemetry visualization consoles (Grafana dashboards, Loki raw log streams, and Tempo trace waterfalls) are **strictly restricted to `ROLE_DEV_ADMIN`**. Business administrators (`ROLE_ADMIN`) and standard authors (`ROLE_USER`) are strictly blocked from Grafana SSO and the backend `/api/v1/admin/logs/*` proxy endpoints.
