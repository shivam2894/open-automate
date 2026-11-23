# OpenAutomate — Observability & Telemetry Instrumentation Matrix
## Canonical Metrics Catalog, Trace Span Taxonomy & Structured Logging Registry

**Document ID**: `OA-MATRIX-2026-INSTRUMENTATION-001`  
**Baseline Date**: November 19, 2026  
**Status**: Authoritative Instrumentation Specification  
**Engineering Policy**: STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK

---

## 1. Prometheus Metrics Catalog

All platform metrics are registered via Micrometer and scraped by Prometheus (`docker/observability/prometheus/prometheus.yml`) at 15-second intervals.

### 1.1 Playwright & Step Execution Metrics (Grafana Dashboard 07)

| Metric Name | Type | Description | Labels | Target Dashboard |
|---|---|---|---|---|
| `openautomate_step_duration_seconds` | Timer | Latency distribution of individual step execution | `action`, `status` | 07: Playwright Automation Steps |
| `openautomate_step_executions_total` | Counter | Total count of executed test steps | `action`, `status` | 07: Playwright Automation Steps |
| `openautomate_locator_strategy_attempts_total` | Counter | Smart locator strategy attempts and outcomes | `strategy`, `outcome` | 07: Playwright Automation Steps |
| `openautomate_assertion_evaluations_total` | Counter | Total assertion executions by outcome and category | `action`, `outcome`, `diagnostic_code` | 07: Playwright Automation Steps |
| `openautomate_wait_duration_seconds` | Timer | Elapsed time spent synchronizing in Phase 6 wait actions | `action`, `status` | 07: Playwright Automation Steps |
| `openautomate_frame_resolution_duration_seconds` | Timer | Time spent chaining and verifying frame locators | `target_scope`, `status` | 07: Playwright Automation Steps |
| `openautomate_browser_launch_duration_seconds` | Timer | Browser startup and context creation latency | `browser_engine`, `headless` | 03: Worker Grid Fleet |
| `openautomate_browser_crashes_total` | Counter | Browser disconnects or process crash events | `browser_engine`, `reason` | 03: Worker Grid Fleet |

### 1.2 Execution Lifecycle & Infrastructure Metrics (Grafana Dashboards 01, 03, 05, 08, 09)

| Metric Name | Type | Description | Labels | Target Dashboard |
|---|---|---|---|---|
| `openautomate_execution_duration_seconds` | Timer | End-to-end execution duration from start to completion | `status`, `execution_mode` | 01: Platform Executive SLO |
| `openautomate_executions_total` | Counter | Total test case executions initiated | `status`, `execution_mode` | 01: Platform Executive SLO |
| `openautomate_execution_cancellations_total` | Counter | Count of cancellations processed | `source`, `reason_category` | 01: Platform Executive SLO |
| `openautomate_worker_slots_available` | Gauge | Available browser execution concurrency across grid | `browser_engine` | 03: Worker Grid Fleet |
| `openautomate_worker_assignments_active` | Gauge | In-flight execution assignments currently leased across worker fleet | `browser_engine` | 03: Worker Grid Fleet |
| `openautomate_dispatch_queue_pending` | Gauge | Pending test cases in PostgreSQL execution_dispatch_queue (polled via SKIP LOCKED) | `priority_level` | 05: RabbitMQ Dispatch Queues |
| `openautomate_rabbitmq_queue_messages` | Gauge | Messages waiting in RabbitMQ broker queues (outbox relay, worker events) | `queue_name` | 05: RabbitMQ Dispatch Queues |
| `openautomate_outbox_pending_total` | Gauge | Pending records waiting in PostgreSQL outbox_events table | None | 06: Transactional Outbox & DLQ |
| `openautomate_outbox_lag_seconds` | Gauge | Delay between transactional outbox insert and RabbitMQ relay | None | 06: Transactional Outbox & DLQ |
| `openautomate_artifact_upload_duration_seconds` | Timer | Time taken to upload and persist screenshots/downloads | `artifact_type`, `status` | 08: Storage Authority Artifacts |
| `openautomate_artifact_upload_failures_total` | Counter | Artifact storage write failures | `artifact_type`, `error_code` | 08: Storage Authority Artifacts |
| `openautomate_redis_cache_operations_total` | Counter | Redis cache lookups, hits, and misses | `operation`, `result` | 09: Redis Cache & State |
| `openautomate_redis_pubsub_messages_total` | Counter | Live execution progress update broadcasts | `channel_group` | 09: Redis Cache & State |

---

## 2. Distributed Trace Span Taxonomy (Grafana Tempo)

OpenTelemetry tracing in OpenAutomate creates a coherent hierarchical tree without cluttering the trace with noisy internal helper spans:

```
[Trace: execution_id]
│
├── [Span: execution.lifecycle] (Root: Control Plane)
│   ├── [Span: dispatch.queue.insert] (Insert execution into dispatch queue)
│   └── [Span: outbox.event.insert] (Insert outbox event)
│
└── [Span Link / Asynchronous Queue Handoff]
    │
    ├── [Span: outbox.relay] (Async OutboxRelayWorker -> RabbitMQ) [Linked to execution_id]
    │
    └── [Span: worker.execution] (Remote Worker root via HTTP poll) [Linked to execution_id]
        ├── [Span: browser.launch] (Playwright browser context init)
        ├── [Span: resource.staging] (Downloading project test resources)
        │
        ├── [Span: test.step.execute: 1 (OPEN_URL)] (Wrapped at service layer)
        │   └── [Span: playwright.navigate]
        │
        ├── [Span: test.step.execute: 2 (WAIT_FOR_ELEMENT_VISIBLE)]
        │   └── [Span: wait.condition.evaluate: VISIBLE]
        │
        ├── [Span: test.step.execute: 3 (SET_TEXT)]
        │   ├── [Span: locator.resolve]
        │   └── [Span: playwright.fill]
        │
        ├── [Span: test.step.execute: 4 (VERIFY_TEXT)]
        │   ├── [Span: locator.resolve]
        │   └── [Span: assertion.evaluate: TEXT]
        │
        └── [Span: artifact.upload] (Streaming screenshot/trace to CP)
```

> [!NOTE]
> `execution-core` maintains pure domain isolation and does not depend on the OpenTelemetry SDK. Step spans (`test.step.execute`) and child spans are created by the service orchestration layer (`ExecutionService` for local runs, `RemoteExecutionRunner` for worker grid runs) via lightweight step lifecycle hooks.

### 2.1 Span Definitions & Standard Attributes

| Span Name | Kind | Emitting Service | Key Attributes | Error Condition |
|---|:---:|---|---|---|
| `execution.submit` | SERVER | Control Plane | `http.method`, `openautomate.execution_id`, `openautomate.project_id` | HTTP 5xx |
| `execution.lifecycle` | INTERNAL | Control Plane | `openautomate.execution_id`, `openautomate.test_case_id`, `execution.status` | Aggregate `FAILED` or `ERROR` |
| `outbox.relay` | PRODUCER | Control Plane | `messaging.system=rabbitmq`, `messaging.destination=exchange.dispatch` (Linked via Span Link) | Unroutable return or NACK |
| `worker.execution` | CONSUMER | Worker Grid | `openautomate.assignment_id`, `openautomate.worker_id`, `claim_generation` (Linked via Span Link) | Fencing or worker timeout |
| `browser.launch` | INTERNAL | Worker Grid | `browser.engine`, `browser.headless`, `browser.version` | Launch crash or license error |
| `resource.staging` | CLIENT | Worker Grid | `resource.count`, `resource.total_bytes` | Download HTTP error |
| `test.step.execute` | INTERNAL | Service Wrapper | `step.index`, `action.type`, `target.scope`, `step.status`, `executor.type` (`CONTROL_PLANE` \| `WORKER`), `openautomate.worker_id` (only when WORKER) | Step `FAILED` or `ERROR` |
| `locator.resolve` | INTERNAL | Service Wrapper | `target.object_id`, `locator.strategy`, `frame.path`, `frame.level` | `LOCATOR_AMBIGUOUS`, `NOT_FOUND` |
| `assertion.evaluate` | INTERNAL | Service Wrapper | `action.type`, `comparison.mode`, `diagnostic.code` | Assertion condition mismatch |
| `wait.evaluate` | INTERNAL | Service Wrapper | `action.type`, `deadline.duration_ms`, `elapsed.duration_ms` | `WAIT_TIMEOUT` |
| `artifact.upload` | CLIENT | Worker Grid | `artifact.type`, `artifact.size_bytes`, `artifact.filename` | Upload token rejection |

---

## 3. Strict Boundary: Telemetry vs. Heavy Binary Execution Artifacts

A critical architectural mandate is the strict physical separation between **monitoring telemetry** and **large browser artifacts**:

```
┌────────────────────────────────────────────────────────┐
│                   TELEMETRY STACK                      │
│ (Alloy -> Prometheus, Loki, Tempo)                     │
├────────────────────────────────────────────────────────┤
│ • Numerical Metrics & Counters                         │
│ • Structured Text Log Lines (MDC tagged)               │
│ • Lightweight OpenTelemetry Trace Spans & Context      │
│ • Diagnostic Codes & Failure Reasons                   │
└────────────────────────────────────────────────────────┘
                           vs
┌────────────────────────────────────────────────────────┐
│              BINARY ARTIFACT REPOSITORY                │
│ (PostgreSQL Metadata + Storage Authority Node Files)   │
├────────────────────────────────────────────────────────┤
│ • Playwright Trace Archives (.zip, 5MB–50MB)           │
│ • Full Page Screenshots (.png, 500KB–5MB)              │
│ • Video Recordings (.webm, 10MB–200MB)                 │
│ • File Downloads (.csv, .pdf, .xlsx, up to 100MB)      │
└────────────────────────────────────────────────────────┘
```

**Rule**: Large binary artifacts are **NEVER** streamed into Loki or Tempo. They are staged to disk, uploaded through `GridArtifactService`, indexed in PostgreSQL `execution_artifacts` table, and referenced by URL in execution reports.
