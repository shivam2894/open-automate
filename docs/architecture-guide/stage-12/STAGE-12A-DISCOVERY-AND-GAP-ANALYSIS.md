# Stage 12A — Troubleshooting & Diagnostic Trees: Discovery & Gap Analysis

**Project:** OpenAutomate Architecture & Engineering Guide  
**Stage:** Stage 12A — Discovery, Gap Analysis & Implementation Blueprint (Read-Only Planning)  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution`  
**HEAD SHA:** `f2065a6e2a4119fdc85e46c37deca0b03d5ef075`  

---

## 1. Repository State, Git & Deployment Verification

Before discovery, the repository and VM deployment state were verified read-only:

- **Branch & Sync:** `conditional_execution` is in sync with `origin/conditional_execution` (`## conditional_execution...origin/conditional_execution`).
- **HEAD SHA:** `f2065a6e2a4119fdc85e46c37deca0b03d5ef075` (`docs(architecture-guide): update Stage 9 tracing and Worker MDC status for W3C traceparent propagation`).
- **Recent Commits:**
  - `f2065a6` — Stage 9 Architecture Guide updates for W3C `traceparent` propagation & Worker MDC.
  - `106e5cc` — Unified W3C `traceparent` propagation across HTTP ingress, RabbitMQ Outbox/Inbox, `ExecutionAssignmentPackage`, `WorkerControlPlaneClient`, `WorkerTelemetryExportService`, and Grafana `12-tempo-traces.json`.
  - `70fe13b` — Architecture Guide Stages 0–11D, Portainer admin proxy, and WebSocket/cookie security hardening.
  - `23d14c8` — Previous baseline (`Stage 0–11D` audit baseline).
- **Working Tree:** Clean tracked tree; only local untracked `.agents/` and `research/` directories remain on disk.
- **Stage 11D Status:** Completed and closed (`STAGE-11D-FINAL-AUDIT-REPORT.md` and `STAGE-11D-VERIFICATION-MATRIX.md` present on disk; Stage 11D.1 was not required).
- **VM Deployment (`egov-oam.pune.cdac.in`):** Completed and idle. All `19` Docker Compose services in `/data/open-automate` are running and healthy (`openautomate-control-plane`, `openautomate-worker-1..3`, `openautomate-grafana`, `openautomate-nginx`, `openautomate-postgres`, `openautomate-redis-cache`, `openautomate-redis-state`, `openautomate-rabbitmq`, `openautomate-loki`, `openautomate-tempo`, `openautomate-alloy`, `openautomate-prometheus`, `openautomate-alertmanager`, `openautomate-portainer`, and exporters), and `https://localhost/` returns `HTTP 200`.

---

## 2. Existing Troubleshooting Coverage (Stages 9, 10, 11)

### 2.1 Stage 9 — `ObservabilityTroubleshootingExplorer` (`TROUBLESHOOTING_SCENARIOS`)
- **Location:** `frontend/src/data/architecture-guide/observability/observabilityFlows.ts` (`ts-01` through `ts-16`) rendered by `ObservabilityTroubleshootingExplorer.tsx`.
- **Current Capabilities:** Searchable flat list of 16 scenarios (`metrics`, `dashboards`, `Prometheus`, `Alertmanager`, `Loki`, `Tempo`, `worker`, `Redis`, `RabbitMQ`, `host`) with `symptoms`, `likelyCauses[]`, 4 linear steps (`firstCheck`, `expectedEvidence`, `nextStep`, `safeRecovery`), `relatedDashboardIds`, `relatedAlertIds`, and `sourceFiles` (`SourceRefList`).
- **Identified Limitations:**
  1. **No branching logic:** All 16 items are flat 4-line text cards—no interactive `Yes/No` or multi-outcome decision nodes.
  2. **No cross-stage navigation:** `ObservabilityTroubleshootingExplorer` does not receive `onOpenStage` (unlike `DistributedTracingExplorer` or `CrossStageLinksBar`), so developers cannot jump to Stage 5/6/7/8/10/11 artifacts from a troubleshooting card.
  3. **Domain gaps:** Covers observability, worker heartbeat/stuck running, RabbitMQ backlog, and Redis memory (`ts-15`), but lacks dedicated trees for startup/Flyway/Hibernate failures, Playwright browser launch/locator failures, frontend auth/CSRF/WebSocket failures, worker fencing/lease expiry, and API/security 401/403/502 errors.

### 2.2 Stage 10 — `DeploymentTroubleshootingExplorer` (`DEPLOYMENT_FINDINGS`)
- **Location:** `frontend/src/data/architecture-guide/deployment/deploymentCatalog.ts` (`8` findings) rendered by `DeploymentTroubleshootingExplorer.tsx`.
- **Current Capabilities:** Severity-filtered (`HIGH`/`MEDIUM`/`LOW`) audit findings (`Portainer 9000 exposure`, `Static Base64 RabbitMQ credentials in Nginx`, `No Flyway undo during rollback`, `Jenkins Checkstyle/SpotBugs`, `verify_gates.py localhost defaults`, `Compose omits node-exporter/cAdvisor`, `Missing stop_grace_period`, `Stale Compose comment`).
- **Assessment:** These are **operational/security architecture findings**, not interactive symptom-based diagnostic trees. They must remain in Stage 10 and be cross-linked from Stage 12 when relevant (e.g., Flyway rollback, graceful shutdown, Nginx/Portainer).

### 2.3 Stage 11 — `EXTENSION_PLAYBOOKS`, `ADR_CATALOG`, `GLOSSARY_TERMS`
- **Assessment:** Stage 11 playbooks (`ext-1`..`ext-10`), ADRs (`43`), and Glossary terms (`18`) already explain *why* design choices exist (e.g., Worker outbound HTTPS polling vs. RabbitMQ control, Claim Generation fencing, Transactional Outbox, W3C Trace Context). Stage 12 should link directly to these via `CrossStageLinksBar` instead of duplicating explanations.

---

## 3. Actual Codebase Findings Grounding Stage 12

Inspection of the current codebase confirmed the following architectural facts:

1. **Worker Dispatch Uses HTTP Polling, Not RabbitMQ:**
   - `worker/src/main/resources/application.properties` and `GridAssignmentController.java` (`/api/v1/grid/workers/{workerId}/assignments/poll`) use PostgreSQL `SELECT ... FOR UPDATE SKIP LOCKED` (`ExecutionDispatchQueueJpaRepository`) polled by Workers over HTTPS.
   - RabbitMQ (`OutboxRelayService` / `ControlPlaneInboxConsumer`) handles durable Control Plane messaging (`worker.registration`, `worker.lifecycle`, `execution.telemetry`, `execution.terminal`) with manual ACKs, 7-day retention horizon checks, and DLQ archival—NOT worker job dispatch.
2. **Backend Exception Handling (`GlobalExceptionHandler.java`):**
   - Maps domain validation/not-found/conflict/fencing exceptions (`LeaseExpiredFencedException`, `StaleWorkerFencedException`, `StaleRecoveryWorkerFencedException`, `CapacityExceededException`, `DatabaseClockUnavailableException`, `UploadTokenExpiredException`) to structured `ApiErrorResponse` JSON (`status`, `error`, `message`, `timestamp`, `errors`).
3. **Frontend Auth, CSRF & Real-Time (`client.ts`, `AuthContext.tsx`, `default.conf`):**
   - `AuthContext.tsx` primes CSRF cookies before login; `client.ts` injects `X-XSRF-TOKEN` on state-changing requests.
   - `docker/nginx/conf.d/default.conf` serves SPA fallback (`try_files $uri $uri/ /index.html;`), upgrades WebSocket connections (`/ws/` with `proxy_read_timeout 3600s` and `/api/` with `300s`), and defines `error_page 502 503 504 /50x.html;`.
4. **Unified Distributed Tracing (`f2065a6` / `106e5cc`):**
   - W3C `traceparent` is now propagated across Control Plane HTTP ingress (`OtlpTelemetryConfiguration`), RabbitMQ Outbox/Inbox, `ExecutionAssignmentPackage`, `WorkerControlPlaneClient`, and `WorkerTelemetryExportService`, with `trace_id`/`span_id`/`executionId` populated in Worker MDC during `RemoteExecutionRunner.executeAssignment()`.
   - Local `ExecutionService` still uses Log4j2 `ThreadContext` without OTel `Tracer` spans.

---

## 4. Evidence Classifications & Limitations

Stage 12 metadata will strictly enforce three evidence classifications:
- `verified-source`: Backed by exact inspected source/config/test files and verified line ranges.
- `documented-architecture`: Backed by reconciled Stage 0–11 Architecture Guide artifacts.
- `inferred-conceptual`: Operational diagnostic reasoning or recovery steps not directly enforced by a single code assertion (must be labeled explicitly and never presented as proven code fact).

**Limitations noted during discovery:**
- No live failure injection was performed against `egov-oam.pune.cdac.in` during Stage 12A (read-only rule).
- Incident frequency statistics are intentionally omitted because no production incident database exists in the repository.
