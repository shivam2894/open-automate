# OpenAutomate — Complete Infrastructure Integration Matrix
## Architecture Boundaries, Technology Responsibilities & Component Resilience

**Document ID**: `OA-MATRIX-2026-INFRA-001`  
**Baseline Date**: November 19, 2026  
**Status**: Authoritative Infrastructure Integration Specification  
**Engineering Policy**: STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK

---

## 1. Unified Subsystem Architecture & Responsibilities

OpenAutomate integrates 13 primary technologies into one unified platform. Each technology is assigned explicit, non-overlapping architectural responsibilities:

```mermaid
flowchart TD
    subgraph Client["Presentation & Authoring"]
        React["React 18 SPA (Vite + Tailwind)"]
        Admin["Admin Operations Console"]
        Ext["Chrome MV3 Extension (Spy & Recorder)"]
    end

    subgraph Core["Application & Execution Engine"]
        CP["Spring Boot Control Plane (:8080)"]
        EC["Shared execution-core (Zero infra deps)"]
        Worker["Standalone Worker Fleet (Playwright)"]
    end

    subgraph MessagingState["State, Messaging & Cache"]
        PG[("PostgreSQL 16 (Durable Source of Truth)")]
        RMQ["RabbitMQ 3.13 (Async Outbox & Events)"]
        RCache[("Redis Cache (:6379)")]
        RState[("Redis State & Pub/Sub (:6380)")]
    end

    subgraph Observability["Telemetry & Observability Stack"]
        Alloy["Grafana Alloy (OTLP Push Receiver :4317/:4318)"]
        Prom["Prometheus (:9090)"]
        Tempo["Grafana Tempo (Traces :3200)"]
        Loki["Grafana Loki (Logs :3100)"]
        Grafana["Grafana 11 (Dashboards 01–14 :3000)"]
        AM["Alertmanager (:9093)"]
    end

    React --> CP
    Admin --> CP
    Ext --> CP
    CP --> EC
    Worker --> EC
    CP --> PG
    CP --> RMQ
    CP --> RCache
    CP --> RState
    RState -.->|"Pub/Sub Fanout"| CP
    CP -.->|"STOMP WebSocket"| React

    CP --> Alloy
    Worker --> Alloy
    Alloy --> Tempo
    Alloy --> Loki
    Alloy --> Prom
    Prom --> Grafana
    Tempo --> Grafana
    Loki --> Grafana
    Prom --> AM
```

---

## 2. Comprehensive Infrastructure Integration Matrix

| Subsystem / Technology | Ports | Primary Responsibilities | Application Integration Path | Failure & Resilience Behavior | Verification Evidence in Repository |
|---|:---:|---|---|---|---|
| **PostgreSQL 16** | `5432` | Durable platform state, test cases, projects, RBAC, execution records, results, outbox events, Flyway V1–V13 | Spring Data JPA / HikariCP pool in Control Plane | **Authoritative Truth**. Transactions roll back on failure; outbox pattern guarantees eventual consistency. | `src/main/resources/db/migration/`, `V15MigrationValidationTest.java`, real DB `openautomate_p03_test` |
| **RabbitMQ 3.13** | `5672`, `15672` | Asynchronous outbox relay, worker lifecycle events, drain notifications, and telemetry fanout | `OutboxRelayService` via `RabbitTemplate`, `ControlPlaneInboxConsumer` via `@RabbitListener` | Publisher confirms and mandatory return handling. Failure triggers retry in outbox relay. Synchronous claim/start decoupled from queue. | `docker/observability/grafana/dashboards/05-rabbitmq-dispatch-queues.json`, `RabbitMqQueueTelemetryService.java` |
| **Redis Cache** | `6379` | Ephemeral caching (project metadata, parsed test schemas), cache fencing | `RedisDualInstanceConfiguration.java` (`stringRedisCacheTemplate`) | Cache loss causes temporary cache misses, transparently falling back to PostgreSQL. Does NOT corrupt state. | `RedisDualInstanceConfiguration.java`, `RedisCacheFencingService.java` |
| **Redis State & Pub/Sub** | `6380` | Live execution progress broadcast, distributed rate limiting, session revocation cache | `stringRedisStateTemplate`, `ExecutionPubSubBridge.java`, `ExecutionSnapshotService.java` | Isolated instance. Redis loss gracefully falls back to direct database polling in UI without data loss. | `ExecutionPubSubBridge.java`, `DistributedRateLimiterService.java`, `SessionRevocationCacheService.java` |
| **Prometheus** | `9090` | Time-series metric collection and alerting evaluation | Scrapes `/actuator/prometheus` (Control Plane) and Redis/RabbitMQ/PG exporters every 15s | Scrape failures alert via Alertmanager; historical metrics persisted to TSDB storage. | `docker/observability/prometheus/prometheus.yml`, `PlaywrightStepMetricsService.java` |
| **Grafana Tempo** | `3200`, `4317` | High-scale distributed tracing backend | Ingests OTLP traces from Grafana Alloy (`otelcol.exporter.otlp "tempo"`) | Tail-sampling policy retains errors, test failures, and long runs (5s+). Missing spans do not affect test execution. | `docker/observability/alloy/config.alloy`, `12-tempo-traces.json` |
| **Grafana Loki** | `3100` | Log aggregation and indexing backend | Ingests OTLP structured log batches from Alloy (`otelcol.exporter.loki "to_loki"`) | Logs buffered in Alloy memory WAL. Network partition buffers logs without blocking execution threads. | `docker/observability/alloy/config.alloy`, `11-loki-logs-search.json` |
| **Grafana Alloy** | `4317`, `4318`, `12345` | High-performance telemetry pipeline collector | Receives push-based OTLP gRPC/HTTP from CP and Workers | **BLK-09 Resolution**: Zero `/var/run/docker.sock` mounts. Push-based ingress guarantees host security isolation. | `docker/observability/alloy/config.alloy` |
| **Grafana 11** | `3000` | Central operational visualization | Provisioned data sources (Prometheus, Tempo, Loki) and 14 dashboards | Read-only telemetry viewing; independent from execution engine. | `docker/observability/grafana/provisioning/` and dashboards 01–14 |
| **Alertmanager** | `9093` | Alert routing, deduplication, and notification | Evaluates Prometheus alert rules (`alert_rules.yml`) | HA clustering support; routes alerts to webhook/email channels. | `docker/observability/alertmanager/alertmanager.yml`, `prometheus/rules/alert_rules.yml` |

---

## 3. Strict Execution-Core Independence Guarantee

A critical architectural constraint in OpenAutomate is that **`execution-core` must remain strictly independent of infrastructure clients**:
1. `execution-core` contains **zero dependencies** on Redis, RabbitMQ, Spring, PostgreSQL, or Kafka.
2. It interacts solely with Playwright (`com.microsoft.playwright:playwright`) and standard Java standard library.
3. All infrastructure concerns (message queues, caching, database persistence, STOMP broadcasting) are handled exclusively in the `backend` and `worker` adapter layers.
4. This ensures that `StepExecutor` and the Phase 7 assertion engine can be executed identically in embedded unit tests, local Control Plane runs, and isolated distributed worker nodes.
