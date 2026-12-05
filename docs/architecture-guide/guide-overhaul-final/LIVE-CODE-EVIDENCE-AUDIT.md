# Live-Code Evidence Audit

**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution` | **HEAD:** `f2065a6e2a4119fdc85e46c37deca0b03d5ef075`

---

## 1. Core Claims Verified Against Live Source

| Domain | Claim Verified | Live-Code Evidence Path | Status |
|---|---|---|---|
| Control Plane & Worker boundary | Workers exclude `RabbitAutoConfiguration` and poll `/api/v1/grid/workers/*` over HTTP | `worker/src/main/resources/application.properties`, `WorkerLifecycleManager.java` | `VERIFIED` |
| Grid dispatch & fencing | PostgreSQL `execution_dispatch_queue` uses `FOR UPDATE SKIP LOCKED` + `claimGeneration` fencing | `V1__init_openautomate_platform.sql`, `CanonicalExecutionCoordinationService.java`, `StaleWorkerFencedException.java` | `VERIFIED` |
| Dual Redis separation | Cache (`6379`, `allkeys-lru`) vs State (`6380`, `noeviction` + AOF) | `docker/docker-compose.yml` | `VERIFIED` |
| Transactional Outbox | Outbox relay publishes events to RabbitMQ when `openautomate.messaging.enabled=true` | `OutboxRelayService.java`, `ControlPlaneInboxConsumer.java` | `VERIFIED` |
| Execution engine & AST | `FlowExecutionEngine` runs `9` `TestNode` subtypes and `71` `ActionType`s via Playwright | `TestNode.java`, `FlowExecutionEngine.java`, `ActionType.java`, `BrowserSessionContext.java` | `VERIFIED` |
| Auth & RBAC | Cookie JWT + CSRF (`X-XSRF-TOKEN`), `oat_` API tokens, `owk_` worker bootstrap tokens, `ROLE_DEV_ADMIN` | `SecurityConfig.java`, `StompSecurityChannelInterceptor.java`, `ConsoleLogMasker.java`, `App.tsx` | `VERIFIED` |
| Observability | Grafana Alloy receives OTLP (`4317`/`4318`), forwards traces to Tempo and logs to Loki; 14 dashboards, 20 alert rules | `docker/docker-compose.yml`, `docker/observability/prometheus/prometheus.yml` | `VERIFIED` |
| Historical ADR rationale | `5` ADRs with unrecorded original rationale or `2` unverified runtime claims (`adr-026`, `adr-031-telemetry-coalescing`) | `adrCatalog.ts` | `HISTORICAL CONTEXT` / `NOT VERIFIED` |
