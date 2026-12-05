# Stage 16 — Workstream B: Telemetry Alignment Report

**Dashboard:** `12-tempo-traces.json` (`uid: oam-tempo-traces`, version `5`)  
**Datasource UIDs Verified (`datasources.yml`):**
- Prometheus: `openautomate-prometheus` (`http://openautomate-prometheus:9090`)
- Tempo: `openautomate-tempo` (`http://openautomate-tempo:3200`)
- Loki: `openautomate-loki` (`http://openautomate-loki:3100`)

---

## 1. Panel-by-Panel Query & Instrumentation Verification

| Panel ID | Title | Type | Query / Expression | Verification Source | Status |
|---|---|---|---|---|---|
| `1` | OTEL Ingestion Velocity | `stat` | `sum(rate(otelcol_receiver_accepted_spans_total[5m]))` | `docker/observability/alloy/config.alloy` (`otelcol.receiver.otlp` + `prometheus.exporter.self`) & `prometheus.yml` (`openautomate-alloy:12345`) | Verified |
| `2` | Tempo Exported Spans | `stat` | `sum(rate(otelcol_exporter_sent_spans_total[5m]))` | `docker/observability/alloy/config.alloy` (`otelcol.exporter.otlp "tempo"`) | Verified |
| `3` | Span Calls Velocity | `stat` | `sum(rate(traces_spanmetrics_calls_total[5m]))` | `docker/observability/tempo/tempo.yml:39-52` (`metrics_generator.processors: [service-graphs, span-metrics]` -> `remote_write`) | Verified |
| `4` | Service Graph Request Rate | `stat` | `sum(rate(traces_service_graph_request_total[5m]))` | `tempo.yml:52` (`service-graphs` processor) | Verified |
| `5` | Service Graph Failures | `stat` | `sum(rate(traces_service_graph_request_failed_total[5m])) or vector(0)` | `tempo.yml:52` (`service-graphs` processor; `or vector(0)` keeps stat panel green at zero failures) | Verified |
| `6` | OTEL Receiver Drops | `stat` | `sum(rate(otelcol_receiver_refused_spans_total[5m])) or vector(0)` | `alloy/config.alloy` (`otelcol.receiver.otlp`; `or vector(0)` keeps stat panel green at zero drops) | Verified |
| `7` | Span Execution Velocity by Operation | `timeseries` | `sum by (span_name) (rate(traces_spanmetrics_calls_total[5m]))` | `tempo.yml:52` (`span-metrics` processor) | Verified |
| `8` | Service Graph Cross-Service Transaction Velocity | `timeseries` | `sum by (client, server) (rate(traces_service_graph_request_total[5m]))` | `tempo.yml:52` (`service-graphs` processor) | Verified |
| `9` | Live Distributed Trace Stream (W3C Trace Context Waterfall) | `traces` | `{ resource.service.name =~ ".*" }` | `OtlpTelemetryConfiguration.java` (`openautomate-control-plane`), `WorkerOtlpTelemetryConfiguration.java` (`openautomate-worker`) | Verified (added target datasource & `refId`) |
| `10` | End-to-End Execution Traces (Control Plane ↔ Worker) | `traces` | `{ span.openautomate.execution_id != "" }` | `OtlpTelemetryConfiguration.java:194` & `WorkerTelemetryExportService.java` (`openautomate.execution_id` attribute) + `W3cTraceContext` / `traceparent` | Verified (added target datasource & `refId`) |
| `13` | Worker Execution Traces & Latency/Error Outliers | `table` | `{ resource.service.name = "openautomate-worker" || duration >= 500ms || status = error }` | `WorkerOtlpTelemetryConfiguration.java:250` (`service.name="openautomate-worker"`), Tempo TraceQL `duration` & `status` intrinsics | Verified (preserved from older file) |
| `11` | Tail-Sampling Buffer Active Traces | `timeseries` | `max(otelcol_processor_tail_sampling_sampling_traces_on_memory)` | `alloy/config.alloy:57` (`otelcol.processor.tail_sampling "openautomate_sampler"`) | Verified (fixed override matcher) |
| `12` | Tempo Spanmetrics Telemetry Data Rate | `timeseries` | `sum(rate(traces_spanmetrics_size_total[5m]))` & `sum by (span_name) (...)` | `tempo.yml:52` (`span-metrics` processor) | Verified |

---

## 2. Anti-Fabrication Confirmation

- Zero unbacked or fabricated PromQL/TraceQL metrics exist in the reconciled `12-tempo-traces.json`.
- Every `span.*` and `resource.*` attribute queried (`span.openautomate.execution_id`, `resource.service.name`) is emitted by actual Control Plane (`OtlpTelemetryConfiguration.java`, `OutboxRelayService.java`, `ControlPlaneInboxConsumer.java`) and Worker (`WorkerOtlpTelemetryConfiguration.java`, `WorkerTelemetryExportService.java`, `RemoteExecutionRunner.java`) OpenTelemetry instrumentation.
