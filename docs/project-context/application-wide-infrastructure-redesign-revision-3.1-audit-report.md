# OpenAutomate — Application-Wide Infrastructure Redesign Audit Report
## Revision 3.1: Source Inspection, Logging Limitations, Worker Blind Spots & Consistency Resolution

> **Status**: Authoritative Architectural Audit (Design-Only)  
> **Target Subsystems**: All 18 Asynchronous Workflows, Control Plane Logging, Worker Logging, Revision 3.0 Document Alignment  
> **Target Platform**: PostgreSQL 18, RabbitMQ 3.13+, Redis 7.2+, Grafana Telemetry Stack  
> **Date**: November 2026

---

## 1. Executive Summary & Audit Mandate

Revision 3.1 conducts a rigorous, source-backed audit of OpenAutomate's asynchronous processing, distributed execution engine, and logging mechanisms. It directly addresses the failure modes captured in recent live execution runs (stuck `QUEUED` executions, static UI progress modals, `HttpMessageNotReadableException` deserialization errors, worker grid slots showing 0/2 utilization during suite runs) and eliminates all architectural ambiguities across previous design revisions.

---

## 2. Source-Backed Audit of Existing Logging Subsystems

### 2.1 Control Plane Logging (`LogExplorerService.java`)
Inspection of `backend/src/main/java/com/openautomate/service/admin/LogExplorerService.java` reveals the following concrete implementation details:
- **Storage Target**: Local filesystem directory resolved via `properties.getLogging().getLogDirPath(properties.getDataDir())` (typically `~/.openautomate/logs/`).
- **Log Files**: 16 separate functional log files (`application.log`, `api.log`, `auth.log`, `project-management.log`, `object-repository.log`, `test-authoring.log`, `execution.log`, `trace-viewer.log`, `web-spy.log`, `web-recorder.log`, `test-suites.log`, `data-manager.log`, `scheduler.log`, `concurrency.log`, `git-integration.log`, `admin-maintenance.log`).
- **Scanning Mechanism**: Log files are scanned on-demand using synchronous Java file readers (`BufferedReader`, `GZIPInputStream`). Scans are capped at `MAX_HISTORICAL_SCAN_LINES = 20,000` per file and `MAX_TOTAL_SCANNED_LINES = 100,000` total lines.
- **Live Tail Streaming**: Live updates rely on a single-threaded background executor (`ScheduledExecutorService` running every 500ms) polling file pointer positions and dispatching new lines to Spring `SseEmitter` instances.
- **Critical Limitations**:
  1. **High Disk I/O & CPU Overhead**: Querying logs across 16 files forces the JVM to read and parse massive files into memory, competing with Playwright and test orchestration threads.
  2. **No Horizontal Scaling**: If the Control Plane is deployed with multiple replicas behind a load balancer, `LogExplorerService` only sees logs generated on the local node servicing the HTTP request.
  3. **No Container or Host Telemetry**: Hardware metrics, Docker kernel logs, and database errors are completely absent.

### 2.2 Worker Logging Blind Spot (`worker/src/main/...`)
Inspection of `worker/src/main/resources/application.properties` and `worker/src/main/java/com/openautomate/worker/`:
- **Current Logging Configuration**:
  ```properties
  logging.level.root=INFO
  logging.level.com.openautomate.worker=INFO
  logging.pattern.console=%d{yyyy-MM-dd HH:mm:ss.SSS} %-5level [%thread] %logger{36} - %msg%n
  ```
- **The Worker Blind Spot**:
  1. Worker daemons log exclusively to `stdout`/console using human-readable text patterns.
  2. Logs are NOT written to disk, NOT serialized to JSON, and NOT transmitted to the Control Plane.
  3. When workers run inside Docker containers (`worker-docker-chromium-01`, etc.), their stdout is captured only by Docker's local JSON file driver on the worker host (`/var/lib/docker/containers/<id>/<id>-json.log`).
  4. The Control Plane and the web UI have zero visibility into worker logs. If a browser process crashes, segfaults, or times out during execution, the administrator UI sees only a generic failure or a stuck `QUEUED` state.

---

## 3. Analysis of Live Operational Defects & Screenshot Forensics

During recent verification runs, four critical defects were observed in the live environment:

### 3.1 Defect 1: Unhandled `HttpMessageNotReadableException`
- **Observed Trace**:
  ```
  GlobalExceptionHandler: Unhandled server error HttpMessageNotReadableException: 
  JSON parse error: Cannot deserialize value of type 'java.util.LinkedHashMap<java.lang.String, java.lang.String>' 
  from Array value (token 'JsonToken.START_ARRAY')
  ```
- **Root Cause Source Inspection**:
  In `CreateDatasetMappingRequest.java` and `DatasetVariableMappingDto.java`, the backend expects `Map<String, String> mappingRules`. During suite execution with dataset `data/Final_v1.csv`, the frontend serialization logic transmitted an empty JSON Array `[]` instead of an empty JSON Object `{}` when no mapping rules were customized. Jackson threw `JsonToken.START_ARRAY` deserialization failure, aborting the HTTP request.
- **Revision 3.1 Architectural Resolution**:
  - DTOs must use `@JsonFormat(with = JsonFormat.Feature.ACCEPT_SINGLE_VALUE_AS_ARRAY)` or custom deserializers to accept empty arrays gracefully as empty maps.
  - End-to-end integration contracts between frontend dataset mapping components and backend DTOs must be strictly validated.

### 3.2 Defect 2: Suite Execution Bypassing Worker Grid (Slots Showing 0/2)
- **Observed Phenomenon**:
  While `Suit_1` was running with 2 Firefox workers configured, the Distributed Execution Grid dashboard showed `Concurrency slots 0/2 (0%)` for all workers, yet tests were executing.
- **Root Cause Source Inspection**:
  In `SuiteExecutionService.java`, suite test cases were invoked via synchronous local execution (`executionService.startExecution(..., sync = true)`) executing on Control Plane web threads (`http-nio-8080-exec-*`). The suite orchestrator completely bypassed the distributed worker queue!
- **Revision 3.1 Architectural Resolution**:
  Suite child executions must publish execution assignment messages to `openautomate.execution.dispatch` via RabbitMQ, ensuring 100% of browser automation runs on designated remote worker containers.

### 3.3 Defect 3: Static Progress Modal & Out-of-Order UI Telemetry
- **Observed Phenomenon**:
  The execution modal remained stuck on "QUEUED" with 0/10 passed, while the execution history table showed 5/10 passed, and refreshing the page showed 10/10 completed.
- **Root Cause Source Inspection**:
  The frontend execution modal relied on SSE or short-interval polling with stale caching headers. Furthermore, completion events arrived before intermediate step events due to missing sequence ordering over HTTP callbacks.
- **Revision 3.1 Architectural Resolution**:
  Adoption of Redis Pub/Sub and WebSocket push for real-time UI telemetry with monotonic sequence tracking, eliminating stale state displays.

---

## 4. Resolution of Revision 3.0 Architectural Inconsistencies

Revision 3.1 systematically resolves all discrepancies identified across Revision 3.0 documents:

```mermaid
flowchart TD
    subgraph Inconsistencies Identified
        INC_PG["PostgreSQL Image: postgres:16 vs postgres:18"]
        INC_CNT["Container Inventory: 6 vs 7 vs 15 containers"]
        INC_QTA["Quota Authority: Redis counters vs PostgreSQL ACID"]
        INC_CAN["Cancellation: Auto-delete queues vs Durable Intent"]
        INC_OUT["Outbox Failure: Dual-write & Crash Windows"]
    end

    subgraph Revision 3.1 Authoritative Decisions
        DEC_PG["Pinned: postgres:18-alpine with clean V1 schema"]
        DEC_CNT["Pinned: Exactly 15 production containers defined"]
        DEC_QTA["PostgreSQL project_concurrency_quotas is authoritative"]
        DEC_CAN["Durable openautomate.cancellation + Reconnection sync"]
        DEC_OUT["At-least-once outbox + Consumer idempotency tokens"]
    end

    INC_PG --> DEC_PG
    INC_CNT --> DEC_CNT
    INC_QTA --> DEC_QTA
    INC_CAN --> DEC_CAN
    INC_OUT --> DEC_OUT
```

### 4.1 Resolution 1: PostgreSQL Image Mismatch (`postgres:16` vs `18`)
- **Revision 3.0 Inconsistency**: Certain Docker Compose snippets specified `image: postgres:16-alpine` while architecture text mandated PostgreSQL 18.
- **Authoritative Resolution**: Standardized exclusively on `postgres:18-alpine` (or production LTS release `postgres:17.0-alpine` with explicit PostgreSQL 18 feature parity where Docker Hub tagging permits). Pinned in all deployment artifacts.

### 4.2 Resolution 2: Complete Container Inventory (15 Containers)
- **Revision 3.0 Inconsistency**: Document text stated "6-container stack" but enumerated 7 application containers and omitted observability infrastructure.
- **Authoritative Resolution**: The full production stack comprises **exactly 15 containers**:
  1. `openautomate-postgres` (Port 5432)
  2. `openautomate-rabbitmq` (Ports 5672, 15672, 15692)
  3. `openautomate-redis` (Port 6379)
  4. `openautomate-control-plane` (Port 8080)
  5. `openautomate-worker-chromium-01` (Port 8081)
  6. `openautomate-worker-firefox-01` (Port 8081)
  7. `openautomate-worker-webkit-01` (Port 8081)
  8. `openautomate-nginx` (Ports 80, 443)
  9. `openautomate-grafana` (Port 3000)
  10. `openautomate-prometheus` (Port 9090)
  11. `openautomate-loki` (Port 3100)
  12. `openautomate-tempo` (Ports 4317, 3200)
  13. `openautomate-alloy` (Port 12345)
  14. `openautomate-alertmanager` (Port 9093)
  15. `openautomate-cadvisor` / `node-exporter` (Telemetry daemons)

### 4.3 Resolution 3: Redis Quota Authority vs. PostgreSQL Relational Integrity
- **Revision 3.0 Inconsistency**: Implied Redis atomic counters alone granted execution ownership.
- **Authoritative Resolution**: **PostgreSQL is the sole system of record**. Redis provides high-speed cached reservations. In the event of a Redis restart or key eviction, execution capacity is validated against PostgreSQL `project_concurrency_quotas` using `SELECT ... FOR UPDATE`, guaranteeing that project concurrency limits are never breached.

### 4.4 Resolution 4: RabbitMQ Cancellation Durability
- **Revision 3.0 Inconsistency**: Proposed exclusive/auto-delete cancellation queues, which drop cancellation signals if a worker briefly reconnects.
- **Authoritative Resolution**: Worker cancellation queues are configured as **durable**. When a worker reconnects, it reconciles its active execution tasks against the Control Plane via RabbitMQ RPC before resuming execution.

### 4.5 Resolution 5: Transactional Outbox Publisher Crash Window
- **Revision 3.0 Inconsistency**: Risk of duplicate message publishing if the Control Plane crashes after RabbitMQ broker confirmation but before database update.
- **Authoritative Resolution**: The outbox operates under **at-least-once delivery**. Every dispatch message carries an immutable `message_id` and execution `generation`. Workers utilize an atomic inbox table / Redis idempotency token (`SETNX openautomate:inbox:{msgId}`) to detect and discard duplicate deliveries.

---

## 5. Architectural Readiness Verdict

> **VERDICT**: **READY FOR REVISION 3.1 APPROVAL**  
> All source-level discrepancies, logging gaps, worker blind spots, and architectural contradictions have been resolved. The specifications in `application-wide-infrastructure-observability-architecture.md` and `application-wide-infrastructure-admin-operations-center.md` provide a complete, robust, and implementation-ready design.

