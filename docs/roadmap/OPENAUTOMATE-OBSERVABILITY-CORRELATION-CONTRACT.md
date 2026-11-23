# OpenAutomate — Canonical Observability & Trace Correlation Contract
## Distributed Trace Context Propagation, MDC Logging Schema & Correlation Topology

**Document ID**: `OA-CONTRACT-2026-CORRELATION-001`  
**Baseline Date**: November 19, 2026  
**Status**: Authoritative Architectural Contract  
**Engineering Policy**: STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK

---

## 1. End-to-End Correlation Architecture & Propagation Topology

To provide seamless, click-through observability from user interactions in the React frontend down to individual Playwright browser DOM operations on remote worker nodes, OpenAutomate enforces a canonical **W3C Trace Context** correlation topology:

```mermaid
sequenceDiagram
    autonumber
    participant React as React Frontend
    participant CP as Control Plane (Spring Boot)
    participant DB as PostgreSQL
    participant RMQ as RabbitMQ
    participant Worker as Standalone Worker
    participant Browser as Playwright Browser
    participant Redis as Redis State (Pub/Sub)
    participant Alloy as Grafana Alloy / Tempo / Loki

    React->>CP: POST /api/v1/test-cases/{id}/execute [traceparent: 00-4bf92f...-01]
    Note over CP: Extract W3C TraceContext<br/>Set MDC: trace_id, execution_id, executor_type=CONTROL_PLANE<br/>Start Span: "execution.submit"
    CP->>DB: Save ExecutionEntity (status=QUEUED, claim_generation=null, worker_id=null)
    CP->>DB: Insert Transactional Outbox Event (payload carries traceparent)
    CP->>RMQ: OutboxRelayService publishes to exchange (headers: traceparent, execution_id)
    Worker->>CP: GET /api/v1/grid/workers/assignments/poll (HTTP)
    Note over CP: Lease assignment via SKIP LOCKED<br/>Sets worker_id=worker-03, claim_generation=1
    CP-->>Worker: HTTP 200: Delivers AssignmentPackage<br/>(carries traceparent, claim_generation=1, sensitiveParameterKeys)
    Note over Worker: Starts Operational Root Span "worker.execution"<br/>Attaches ASYNCHRONOUS SPAN LINK to CP traceparent<br/>Binds MDC: trace_id, execution_id, executor_type=WORKER, worker_id=worker-03, claim_generation=1
    Note over Worker: Creates Child Span "test.step.execute" under "worker.execution"
    Worker->>Browser: Dispatches Action via StepExecutor (Playwright)
    Browser-->>Worker: Step Outcome (PASSED / FAILED in 12ms)
    Worker->>CP: POST /assignments/{id}/progress [carries claim_generation=1, traceparent in header]
    CP->>DB: Validate claim_generation & update step_execution_results
    CP->>Redis: Publish progress to "openautomate:pubsub:execution:{id}"
    Redis-->>CP: ExecutionPubSubBridge receives event
    CP-->>React: STOMP WebSocket broadcast on "/topic/executions/{id}"
    Note over React: UI renders live step status & failure chip
    Worker->>Alloy: OTLP Push Traces -> Tempo (:4317) [worker.execution linked via Span Link] & Logs -> Loki (:3100)
    CP->>Alloy: OTLP Push Traces -> Tempo (:4317) & Logs -> Loki (:3100)
```

---

## 2. Lifecycle-Aware Correlation Identifiers Schema

Correlation identifiers are bound progressively as execution transitions through its lifecycle. A boundary must **never** require or synthesize empty values for identifiers that do not yet exist at that stage.

> [!IMPORTANT]
> **Executor Identity vs. Worker Identity**:
> - `executor_type` defines whether the step is being executed directly in the Control Plane (`CONTROL_PLANE`) or dispatched to a remote grid worker (`WORKER`).
> - `worker_id` is populated **only** when `executor_type == WORKER`. It must remain `null` / omitted during local Control Plane executions; the system must **never** fabricate synthetic worker IDs such as `worker_id=control_plane`.
> - `claim_generation` is bound **only** after an assignment lease has actually been established in the dispatch queue.
> - `client_ip` is **explicitly excluded** from universal trace and log correlation requirements to prevent PII / sensitive data leakage across telemetry systems. Security audit logging retains a separate, access-controlled audit policy.

| Lifecycle Boundary | Available & Required Correlation Context | Context Explicitly NOT Present Yet | Emission Channels |
|---|---|---|---|
| **1. Incoming HTTP Ingress** (`OtlpHttpRequestTracingFilter`) | `trace_id`, `span_id`, `http.method`, `http.route` | `execution_id`, `test_case_id`, `step_id`, `assignment_id`, `executor_type`, `worker_id` | HTTP Server Span, Ingress Access Logs |
| **2. Execution Creation & Queueing** (`ExecutionService`, `execution_dispatch_queue`) | `trace_id`, `execution_id`, `test_case_id`, `project_id`, `execution_mode`, `executor_type` | `step_id`, `step_index`, `assignment_id`, `worker_id`, `claim_generation` | DB Entity, Outbox Event, Lifecycle Span, CP Service Logs |
| **3. Worker Assignment Lease** (`/poll` via PostgreSQL `SKIP LOCKED`) | `trace_id`, `execution_id`, `assignment_id`, `executor_type` (`WORKER`), `worker_id`, `claim_generation`, `browser_engine` | `step_id`, `step_index`, `action_type`, `data_iteration_index` | DB Assignment Entity, Assignment Package, Worker Lease Logs |
| **4. Step Execution** (`StepExecutor` in CP Local or Worker) | `trace_id`, `span_id`, `execution_id`, `step_id`, `step_index`, `action_type`, `target_object_id`, `executor_type` (`CONTROL_PLANE` \| `WORKER`), `worker_id` (only when `WORKER`), `claim_generation` (only when leased) | Completed duration, terminal status (bound upon completion) | Step Child Span, Step MDC Logs, Progress Telemetry DTO |
| **5. Data Provider Iteration** (Data-driven executions) | `execution_id`, `test_case_id`, `data_iteration_index`, `step_index` | N/A | Step Result Entity, Iteration Log Context |

---

## 3. Propagation Across Architectural Boundaries & Asynchronous Tracing

### 3.1 Synchronous Parent-Child Spans vs. Asynchronous Span Links
OpenTelemetry tracing in OpenAutomate strictly mirrors actual execution execution models rather than forcing artificial parent-child hierarchies across asynchronous handoffs:

1. **Synchronous In-Process Execution (Parent-Child Spans)**:
   - When an execution or worker thread runs synchronously, child spans are created directly under the active execution span:
     `worker.execution` (or `execution.local`) → `test.step.execute` → `playwright.action` / `assertion.evaluate`.
2. **Asynchronous Outbox Relay (Span Link)**:
   - `OutboxRelayService` runs on a background scheduler polling PostgreSQL `outbox_events`.
   - The relay operation starts an independent span `outbox.relay` on the scheduler thread and attaches a **Span Link** to the originating `execution_id` trace context.
3. **Asynchronous RabbitMQ Message Consumption (Span Link)**:
   - Consumers (`ControlPlaneInboxConsumer`) extract `traceparent` from message headers.
   - The consumer span `inbox.consume` links to the producer's trace via a **Span Link**, preserving causal correlation without corrupting synchronous latency aggregation.
4. **PostgreSQL-Backed Worker Assignment Handoff (Span Link)**:
   - Workers poll `/api/v1/grid/workers/assignments/poll` on a periodic HTTP timer.
   - The HTTP poll request completes with HTTP 200 upon delivering the `ExecutionAssignmentPackage`.
   - When `RemoteExecutionRunner` starts executing the package in a local Playwright browser process, it creates a new operational root span `worker.execution` with a **Span Link** to the originating execution trace context. This prevents a 10-minute test run from becoming an artificial child of a 5-millisecond polling HTTP request.
5. **Worker Progress Telemetry (Span Link / Trace Context)**:
   - Worker progress updates are dispatched via `POST /api/v1/grid/workers/assignments/{id}/progress`.
   - Each HTTP progress call carries the worker's traceparent in headers and links back to the active execution trace.

---

## 4. MDC Logging Schema for Control Plane and Workers

Every SLF4J / Log4j2 log line emitted during step execution MUST populate the following MDC context keys:

```
[MDC Keys]
trace_id            = 4bf92f3577b34da6a3ce929d0e0e4736
span_id             = 00f067aa0ba902b7
execution_id        = exec-8f2e4b01...
step_index          = 4
action_type         = VERIFY_TEXT
executor_type       = WORKER (or CONTROL_PLANE)
worker_id           = worker-03 (populated ONLY when executor_type == WORKER; omitted/null for CONTROL_PLANE)
claim_generation    = 1 (populated ONLY when established; omitted/null for local CP execution)
```

### Log Format in Console and Loki:

**Remote Grid Worker Execution Log**:
```
2026-11-19 19:42:01.125 [worker-exec-1] INFO  com.openautomate.service.execution.StepExecutor - [trace_id=4bf92f3577b34da6a3ce929d0e0e4736 span_id=00f067aa0ba902b7 execution_id=exec-8f2e4b01 step_index=4 action=VERIFY_TEXT executor=WORKER worker=worker-03 generation=1] Executing step 4 ('Verify Header') on target 'obj-header' in frame 'root'
```

**Local Control Plane Execution Log**:
```
2026-11-19 19:42:01.125 [cp-exec-1] INFO  com.openautomate.service.execution.StepExecutor - [trace_id=4bf92f3577b34da6a3ce929d0e0e4736 span_id=00f067aa0ba902b7 execution_id=exec-8f2e4b01 step_index=4 action=VERIFY_TEXT executor=CONTROL_PLANE] Executing step 4 ('Verify Header') on target 'obj-header' in frame 'root'
```

In Grafana Loki (`11-loki-logs-search.json`), clicking the `trace_id` chip immediately navigates to the exact trace in Grafana Tempo (`12-tempo-traces.json`), providing seamless log-to-trace drill-down.

---

## 5. Metric Cardinality Boundary Protection

To prevent cardinality explosion in Prometheus:
- **Strictly Allowed Metric Labels** (Low Cardinality, bounded values):
  - `action`: Canonical ActionType name (bounded to declared enum constants)
  - `status`: `PASSED`, `FAILED`, `ERROR`, `CANCELLED`
  - `strategy`: `ID`, `CSS`, `XPATH`, `TEXT`, `NAME`, `TEST_ID`, `PLACEHOLDER`, `ROLE`
  - `browser_engine`: `CHROMIUM`, `FIREFOX`, `WEBKIT`
  - `error_category`: `ASSERTION_FAILED`, `LOCATOR_RESOLUTION_FAILED`, `FRAME_DETACHED`, `TIMEOUT`, `SECURITY`
  - `diagnostic_code`: Canonical diagnostic code enum
- **PROHIBITED Metric Labels** (High Cardinality, causes memory leaks and TSDB degradation):
  - `execution_id` (NEVER in Prometheus labels)
  - `trace_id` / `span_id` (NEVER in Prometheus labels)
  - `step_id` / `step_name` (NEVER in Prometheus labels)
  - `target_object_id` / `selector_value` (NEVER in Prometheus labels)
  - `expected_value` / `actual_value` (NEVER in Prometheus labels)
  - `worker_id` (NEVER in Prometheus labels; dynamic container worker IDs must reside exclusively in Loki logs and Tempo traces)

---

## 6. Tempo UI Drill-Down & Graceful Degradation Contract

The React frontend (`ExecutionLiveModal.tsx` and execution report views) provides an optional one-click drill-down link from step failure chips directly to the distributed trace in Grafana Tempo:

1. **Trace-ID Acquisition**: The `trace_id` is passed as a top-level string field on `StepExecutionResult` / `ExecutionResponseDto`.
2. **Authorized Route Construction**:
   The frontend constructs the navigation URL targeting the provisioned Grafana reverse proxy:
   `/grafana/explore?left=%7B%22datasource%22:%22tempo%22,%22queries%22:%5B%7B%22queryType%22:%22traceId%22,%22query%22:%22${traceId}%22%7D%5D%7D`
3. **Resilience & Fallback Contract**:
   - If `trace_id` is absent, blank, or OTLP export is disabled (`management.otlp.tracing.export.enabled=false`), the UI suppresses the trace chip entirely.
   - If Grafana or Tempo is offline or unreachable, clicking the link opens in a new tab without interrupting or corrupting the test execution view or result rendering.
   - No parallel custom observability proxy API is introduced; standard Grafana exploration is leveraged directly.
