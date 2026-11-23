# OpenAutomate — Phase 8 Observability Integration Design

**Milestone:** Phase 8 — Data Provider Full Integration Testing  
**Document Type:** Observability Architecture & Telemetry Specification  
**Status:** CANONICAL SPECIFICATION (RECONCILED)  
**Scope:** Defines the OpenTelemetry distributed tracing topology, asynchronous span links, bounded Prometheus metric cardinality, and Loki structured log correlation for Data Provider executions.

---

## 1. Observability Architectural Principles

1. **Strict Cardinality Bounds in Prometheus**:
   - Prometheus metrics must **never** include unbounded or high-cardinality labels such as `execution_id`, `worker_id`, `iteration_index`, `project_id`, or `dataset_id`.
   - Metric labels are strictly restricted to low-cardinality enumerations: `status`, `browser_engine`, `format`.
2. **High-Cardinality Context in Tracing & Logs**:
   - Detailed execution tracking (`execution_id`, `test_case_id`, `dataset_id`, `iteration_index`, `claim_generation`, `worker_id`) is captured via **OpenTelemetry Span Attributes** and **Loki MDC Structured Logging**.
3. **Asynchronous Distributed Span Links**:
   - Worker execution spans are decoupled from Control Plane enqueue spans via **asynchronous Span Links**, accurately reflecting background HTTP worker polling.

---

## 2. Distributed Tracing & Asynchronous Span Links

```
[ Control Plane Span: Orchestrate Data Provider ]
  │
  ├── Span: Validate Parameters & Create Snapshot
  │
  ├── [ Iteration 1 Dispatched to DB Queue ] ──(TraceContext in Package)──┐
  │                                                                       ▼
  │                                                      [ Worker 1 Span: Run Iteration 1 ]
  │                                                      (Asynchronous Span Link to CP Span)
  │                                                        ├── Span: Step 1 (OPEN_URL)
  │                                                        └── Span: Step 2 (VERIFY_TEXT)
  │
  └── [ Iteration 2 Dispatched to DB Queue ] ──(TraceContext in Package)──┐
                                                                          ▼
                                                         [ Worker 2 Span: Run Iteration 2 ]
                                                         (Asynchronous Span Link to CP Span)
                                                           ├── Span: Step 1 (OPEN_URL)
                                                           └── Span: Step 2 (VERIFY_TEXT)
```

### 2.1 Trace Propagation Contract
1. When the Control Plane stages an iteration assignment in `execution_dispatch_queue`, it injects its `W3C TraceContext` (`traceparent`, `tracestate`) into `ExecutionAssignmentPackage`.
2. When a worker leases the task via HTTP polling, it starts a fresh trace root for that iteration and attaches an **asynchronous span link** pointing to the Control Plane enqueue span.
3. Trace viewers (Jaeger, Tempo) navigate seamlessly across scheduling, dispatch, and worker execution without misinterpreting async worker execution as blocking synchronous calls.

### 2.2 Standardized Trace Attributes (High-Cardinality)
Every iteration span and step span carries the following semantic attributes:

| Attribute Key | Type | Description | Example |
| :--- | :--- | :--- | :--- |
| `openautomate.project_id` | `string` | Project UUID | `proj-billing-app` |
| `openautomate.execution_id` | `string` | Root execution UUID | `exec-9a8b7c6d-0001` |
| `openautomate.suite_execution_id` | `string` | Suite ID (if applicable) | `suite-exec-1122` |
| `openautomate.test_case_id` | `string` | Test case definition ID | `tc-checkout-validation` |
| `openautomate.dataset_id` | `string` | Dataset catalog identifier | `ds-payment-cards` |
| `openautomate.dataset_snapshot_id` | `string` | Immutable snapshot ID | `snap-9a8b7c6d` |
| `openautomate.data_iteration_index`| `int` | 1-based iteration index | `3` |
| `openautomate.total_iterations` | `int` | Total iterations in batch | `20` |
| `openautomate.claim_generation` | `int` | Fencing generation number | `1` |
| `openautomate.worker_id` | `string` | Worker identifier | `worker-node-az2-04` |

---

## 3. Prometheus Metrics Specification (Strictly Bounded Cardinality)

All meters are registered with low-cardinality labels to protect Prometheus time-series database scalability:

### 3.1 Counters & Gauges

#### `openautomate_data_provider_iterations_total`
- **Type**: `Counter`
- **Description**: Total number of Data Provider iterations processed.
- **Bounded Labels**:
  - `status`: `PASSED`, `FAILED`, `ERROR`, `SKIPPED`, `CANCELLED`
  - `browser_engine`: `CHROMIUM`, `FIREFOX`, `WEBKIT`

#### `openautomate_data_provider_active_iterations`
- **Type**: `Gauge`
- **Description**: Current number of in-flight Data Provider iterations actively executing.
- **Bounded Labels**:
  - `browser_engine`: `CHROMIUM`, `FIREFOX`, `WEBKIT`

#### `openautomate_dataset_snapshots_total`
- **Type**: `Counter`
- **Description**: Total number of immutable dataset snapshots created.
- **Bounded Labels**:
  - `format`: `CSV`, `JSON`, `XLSX`, `XML`, `YAML`

### 3.2 Timers & Latency Histograms

#### `openautomate_data_provider_iteration_duration_seconds`
- **Type**: `Timer` (Histogram with SLA buckets: 0.5s, 1s, 2s, 5s, 10s, 30s, 60s)
- **Description**: Wall-clock execution time for individual data iterations.
- **Bounded Labels**:
  - `status`: `PASSED`, `FAILED`, `ERROR`
  - `browser_engine`: `CHROMIUM`, `FIREFOX`, `WEBKIT`

#### `openautomate_dataset_interpolation_duration_seconds`
- **Type**: `Timer` (Histogram)
- **Description**: Time spent resolving parameter mappings and interpolating tokens per step.
- **Bounded Labels**:
  - `format`: `CSV`, `JSON`, `XLSX`

---

## 4. Structured Loki Logging with MDC Correlation

All log statements emitted during Data Provider processing use Slf4j MDC (Mapped Diagnostic Context) to ensure full correlation in Grafana Loki:

```java
try (var mdcProject = MDC.putCloseable("projectId", projectId);
     var mdcExec = MDC.putCloseable("executionId", executionId);
     var mdcCase = MDC.putCloseable("testCaseId", testCaseId);
     var mdcIter = MDC.putCloseable("dataIterationIndex", String.valueOf(iterationIndex));
     var mdcGen = MDC.putCloseable("claimGeneration", String.valueOf(claimGeneration))) {

    log.info("Starting Data Provider iteration {}/{} for test case '{}'",
            iterationIndex, totalIterations, testCaseId);
}
```

### 4.1 Sample Loki Log Entry (JSON)
```json
{
  "timestamp": "2026-11-20T11:35:22.450Z",
  "level": "INFO",
  "logger": "com.openautomate.worker.execution.RemoteExecutionRunner",
  "message": "Step 4 [VERIFY_TEXT] assertion PASSED for iteration 2/5",
  "projectId": "proj-billing-app",
  "executionId": "exec-9a8b7c6d-0001",
  "testCaseId": "tc-checkout-validation",
  "dataIterationIndex": "2",
  "claimGeneration": "1",
  "workerId": "worker-node-az2-04"
}
```
