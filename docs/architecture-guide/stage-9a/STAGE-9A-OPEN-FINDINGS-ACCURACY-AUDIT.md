# STAGE-9A — Open Findings & Qualification Accuracy Audit (Audit F)

## Open-Finding Accuracy Matrix
| Finding | Verified Against Current Source? | Stage 9 Representation Accurate? | Disposition |
|---|---|---|---|
| 1. Log4j2 / OTLP / Alloy secret redaction not implemented | Yes (`openautomate-log-template.json`, `log4j2-spring.xml`, `OtlpTelemetryConfiguration.java`, `alloy/config.alloy`) | Yes (`obs-find-log-redaction`, `TelemetrySecurityExplorer.tsx`) | Accurate |
| 2. Distributed trace context propagation incomplete | Yes (`OtlpTelemetryConfiguration.java`, `ExecutionAssignmentPackage.java`, `CloudEventsEnvelope.java`) | Yes (`obs-find-worker-trace-disconnected`, `DistributedTracingExplorer.tsx`) | Accurate |
| 3. Worker MDC not populated | Yes (`WorkerOtlpTelemetryConfiguration.java:191-201`, `logback-spring.xml`, zero `MDC.put` in `worker/src/main/java/`) | Yes (`obs-find-worker-mdc-empty`, `LoggingPipelineExplorer.tsx`) | Accurate |
| 4. Worker telemetry-drop metric not exported | Yes (`WorkerTelemetryExportService.java:56-62`, `SimpleMeterRegistry`) | Yes (`obs-find-worker-metrics-unexported`, `MetricsExplorer.tsx`) | Accurate |
| 5. Redis maxmemory exceeds enforced cgroup limit | Yes (`redis-cache.conf:12` 2048mb, `redis-state.conf:12` 1024mb, `docker-compose.yml:657,698` 768M, plus Stage 8A.1 VM evidence: 768 MiB cgroup enforced, 1.08M/1.49M idle usage) | Yes (`obs-find-redis-memory-latent`, `ts-15-redis-memory-limit`) — explicitly marks latent risk unresolved | Accurate |
| 6. Canonical Compose omits host exporter & inventory timer | Yes (`docker/docker-compose.yml`, `prometheus.yml:102-107`, `deployment/`) | Yes (`obs-find-host-exporters-compose`, `ts-16-host-metrics-missing`) | Accurate |

## Finding
None — all 6 unresolved findings are accurately represented in both Stage 9 metadata and UI without any false "resolved" or "runtime-verified" claims.
