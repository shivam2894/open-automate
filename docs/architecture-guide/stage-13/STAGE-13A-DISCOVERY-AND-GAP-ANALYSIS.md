# Stage 13A — Discovery and Gap Analysis: API & Integration Explorer

**Project:** OpenAutomate Architecture & Engineering Guide  
**Stage:** Stage 13A — Discovery, Inventory & Architecture Blueprint (Read-Only Planning)  
**Target Section:** Section 15 — API & Integration Explorer  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution`  
**HEAD SHA:** `f2065a6e2a4119fdc85e46c37deca0b03d5ef075`

---

## 1. Executive Summary & Existing API Architecture

OpenAutomate exposes a multi-transport integration surface built on **Java 21 / Spring Boot** (Control Plane), **Java / Playwright 1.49.0** (standalone Execution Worker + `execution-core`), and **React / TypeScript** (`frontend/src/api/` + native WebSocket STOMP framing).

Inspection of the current repository (`Verified in source`) confirms five distinct communication planes that must never be conflated:

1. **Frontend-to-Backend REST APIs (`/api/v1/**`)**: `37` Control Plane & Admin REST controllers (plus `SpaForwardController` MVC view forwarder and `ActuatorHealthBridgeController` at `/actuator/health`) consumed by `frontend/src/api/client.ts` (`177` methods) and `4` domain API modules (`adminDlq.ts`, `adminIncidents.ts`, `adminLogs.ts`, `gridAdmin.ts`), plus SSE log streaming (`/api/v1/admin/logs/stream` via `EventSource`).
2. **Worker-to-Control-Plane HTTP APIs (`/api/v1/grid/**`)**: `3` worker-facing controllers (`GridHandshakeController`, `GridWorkerController`, `GridAssignmentController` — `14` endpoints total) called exclusively via **Worker-initiated outbound HTTP/HTTPS requests** from `WorkerControlPlaneClient`. Workers never accept inbound Control Plane connections and explicitly exclude RabbitMQ auto-configuration (`worker/src/main/resources/application.properties:1-6`).
3. **Frontend Real-Time WebSocket & STOMP (`/ws/executions`)**: Raw WebSocket + SockJS endpoint in `WebSocketConfig.java` backed by Redis State (`6380`) Pub/Sub (`ExecutionPubSubBridge`), `StompSubscriptionBarrierManager`, and `ActiveExecutionHeartbeatSweeper`. `frontend/src/hooks/useExecutionStream.ts` manually frames STOMP over native `WebSocket` alongside `800ms` degraded HTTP polling.
4. **RabbitMQ Control Plane Messaging**: Durable quorum-queue topology (`7` exchanges, `7` platform quorum queues, `2` dynamic per-worker quorum queues) driven by `OutboxRelayService` (`FOR UPDATE SKIP LOCKED`, publisher confirms + returns) and `ControlPlaneInboxConsumer` (`ackMode=MANUAL`, 7-day retention horizon, DLX `dlq.poison`, AES-256-GCM encrypted `DlqArchiveRecordEntity`). RabbitMQ handles Control Plane CloudEvents durability—**not** Worker job dispatch, which uses PostgreSQL `execution_dispatch_queue` polled over HTTPS.
5. **Local vs. Grid Execution**: `ExecutionService` (`backend/src/main/java/com/openautomate/service/execution/ExecutionService.java:454-532`) routes distributed runs to `ExecutionDispatchService.enqueueExecution(...)` for Worker HTTP polling, while local runs execute in-process on the Control Plane.

---

## 2. Existing Architecture Guide Coverage vs. Documentation Gaps

| Existing Guide Area | What Is Already Documented | What Is Missing (Stage 13 Scope) |
|---|---|---|
| **Stage 3 (`Feature Catalog`)** | 14 high-level product features (`feat-*`) mapped to source files | No endpoint-level REST catalog, HTTP method/path index, or DTO request/response field contracts |
| **Stage 4 (`Data Flows`)** | 5 data flows & 10 sequence diagrams (including Worker 2s polling, Outbox/Inbox, WebSocket `ExecutionPubSubBridge`) | No searchable API/channel explorer linking every frontend `api.*` call (`177` methods) to its controller, DTO, service, repository, and tests |
| **Stage 6 (`Database & Storage`)** | 40 tables, 7 RabbitMQ exchanges/queues, 2 Redis instances, 5 storage systems | No endpoint-to-table/queue/Redis traceability or API payload contract inspection |
| **Stage 7 (`Security`)** | 4 auth mechanisms (Session+CSRF, `oat_*`, `owk_*`/`aut_*`, `DevAdminRoute`) & 8 trust boundaries | No per-endpoint auth/RBAC/`ProjectPermission` lookup table across all `41` controllers |
| **Stage 8 (`Configuration`)** | 43 config entries (`VITE_*`, `openautomate.*`, `application-prod.properties`) | No integration view showing how `openautomate.messaging.*`, `openautomate.redis.enabled`, `openautomate.grid.enabled`, and `OTEL_EXPORTER_OTLP_ENDPOINT` alter runtime API/messaging behavior |
| **Stage 11 (`Decisions & Extensions`)** | 43 ADRs, 18 glossary terms, 10 extension playbooks | No developer reference for adding/testing a new REST endpoint, DTO, or Worker endpoint end-to-end |
| **Stage 12 (`Troubleshooting`)** | 10 diagnostic trees (stuck queued, worker no work, WS stale UI, 401/403) | Diagnostic symptom trees only; not a structural API reference or contract explorer |

---

## 3. End-to-End Traceability Chains (Verified in Source)

1. **Frontend REST Execution Chain (`Verified in source`):**
   `ExecutionSection` / `TestCaseEditor` → `api.startExecution(...)` (`frontend/src/api/client.ts`) → `authFetch` (`credentials: 'include'`, `X-XSRF-TOKEN`) → `POST /api/v1/projects/{projectId}/test-cases/{testCaseId}/executions` → `ExecutionController.startExecution` (`TEST_EXECUTE`) → `ExecutionRequest` / `ExecutionResponse` → `ExecutionService` → `ExecutionDispatchService.enqueueExecution` → `ExecutionJpaRepository` / `ExecutionDispatchQueueJpaRepository` → PostgreSQL `executions` / `execution_dispatch_queue`.
2. **Worker Polling & Execution Chain (`Verified in source`):**
   `WorkerLifecycleManager.pollOnce` → `WorkerControlPlaneClient.pollAssignment` (`Bearer owk_sess_...`, `X-Worker-Id`, `traceparent`) → `GridBootstrapAuthenticationFilter` (`GridSessionTokenService`) → `GridAssignmentController.pollAssignments` → `ExecutionDispatchService.pollAndClaimAssignment` (`FOR UPDATE SKIP LOCKED`) → `ExecutionAssignmentPackage` → `RemoteExecutionRunner` (`execution-core` `BrowserEngine` / Playwright) → `WorkerControlPlaneClient.reportAssignmentProgress` / `uploadArtifact` / `completeAssignment` (and `WorkerTelemetryExportService` → Grafana Alloy `:4318` `/v1/traces`).
3. **WebSocket / STOMP Real-Time Chain (`Verified in source`):**
   `ExecutionPubSubBridge.publishEvent` / `ActiveExecutionHeartbeatSweeper.sweepActiveSubscriptions` → Redis State `6380` (`openautomate:pubsub:execution:{id}`) → `ExecutionPubSubBridge.onMessage` → `SimpMessagingTemplate.convertAndSend("/topic/executions/" + executionId)` → `WebSocketConfig` (`/ws/executions`, `StompSecurityChannelInterceptor`, `StompSubscriptionBarrierManager`) → `useExecutionStream` (`frontend/src/hooks/useExecutionStream.ts`) → `ExecutionResultsModal.tsx`.
4. **RabbitMQ Outbox / Inbox Chain (`Verified in source`):**
   Domain service writes `outbox_events` → `OutboxRelayService.relayBatch` (`FOR UPDATE SKIP LOCKED`, `mandatory=true`, `CorrelationData` confirm) → RabbitMQ Exchange (`openautomate.execution.events` / `openautomate.worker.registration`) → Quorum Queue (`queue.controlplane.*`) → `ControlPlaneInboxConsumer` (`ackMode=MANUAL`, 7-day retention check, `inbox_consumed_events` SHA-256 idempotency) → `ExecutionClaimAndStartConsumers` / `WorkerRegistrationConsumer` (or `DlqEvidenceService` AES-256-GCM archival to `dlq_archive_records`).

---

## 4. Security, Configuration & Testing Observations

1. **Auth & Tenancy Boundaries (`Verified in source`):**
   - `SecurityConfig.java` (`L126-192`) enforces stateful `JSESSIONID` + `X-XSRF-TOKEN` (`CookieCsrfTokenRepository.withHttpOnlyFalse()`), stateless `Bearer oat_*` (`ApiTokenAuthenticationFilter`), stateless `Bearer owk_*` (`GridBootstrapAuthenticationFilter`), and `ROLE_ADMIN`/`ROLE_DEV_ADMIN` on `/api/v1/admin/**`.
   - `ProjectSecurityService.java` (`L142`, `L183-265`) enforces strict project membership with **no** platform-admin bypass and blocks `ApiTokenAuthenticationToken` from `PROJECT_DELETE`, `OWNERSHIP_TRANSFER`, and `GIT_CREDENTIAL_MANAGE`.
   - `AdminQueueController.purgeQueue` (`DELETE /api/v1/admin/queues/{queueName}/purge`, `L163-166`) intentionally fails closed with `403 Forbidden` (purging disabled by policy).
2. **Messaging Flag Nuance (`Verified in source`):**
   - `openautomate.messaging.enabled` gates `@ConditionalOnProperty` on `RabbitMqTopologyConfiguration` (`L20`), whereas `OutboxRelayService` and `OutboxExpiredClaimSweeper` are gated by `openautomate.messaging.relay-enabled` and `openautomate.messaging.sweeper-enabled` (default `true`, `false` in `application-test.properties`), and `@RabbitListener`s in `ControlPlaneInboxConsumer` depend on Spring AMQP auto-configuration.
3. **Exception Disclosure (`Verified in source`):**
   - `GlobalExceptionHandler.java` (`L1-401`) maps domain exceptions to structured `ApiErrorResponse` JSON without stack traces, including `StaleWorkerFencedException` (`409`), `CapacityExceededException` (`429`, `Retry-After: 30`), and `DatabaseClockUnavailableException` (`503`).
4. **Testing Coverage (`Verified in source`):**
   - `backend/src/test/java/com/openautomate/controller/` + `security/` contain `64` controller/security/integration test files; `worker/src/test/` contains `16` test files; `frontend/src/test/` contains `77` test files. (Backend/worker test execution was not run in Stage 13A; listed as `Verified in source` for file existence, `Not verified` for live runtime execution in Stage 13A.)
5. **External Integrations Verified Absent (`Not found`):**
   - **Email / SMTP**, **S3 / MinIO Object Storage**, and **OAuth / OIDC Providers** are **not** present in POMs or source (`ArtifactStorageService` has only `LocalFilesystemArtifactStorageService`).

---

## 5. Implementation Complexity, Risks & Unresolved Questions

- **Complexity:** Medium-High for metadata authoring (`41` controllers, `~190+` REST/Grid endpoints, `177` frontend `api.*` methods, `7` RabbitMQ exchanges/queues, `4` STOMP topic patterns), Low-Medium for UI (reusing `ArchitectureFlowCanvas` / `@xyflow/react`, `CrossStageLinksBar`, `SourceRefList`, and `TroubleshootingSection` search/filter patterns).
- **Key Risks:**
  1. Duplicating Stage 4 sequence diagrams or Stage 7 security rules instead of cross-linking (`CrossStageLinksBar`).
  2. Accidentally placing real tokens/secrets or unredacted headers in example payloads (mitigated by strict placeholder rules + `audit-production-assets.mjs`).
  3. Metadata drift if endpoint counts/paths are hand-maintained without automated validator checks against controller files.
- **Unresolved Questions for Stage 13B:**
  1. Should Stage 13B catalog every individual REST endpoint (`~180+`) or group fine-grained CRUD endpoints by controller/resource while detailing representative full-traceability chains? (Recommended: catalog all `41` controllers + all `14` Worker endpoints + all STOMP/RabbitMQ/External channels, with full field-level DTO schemas for core/representative endpoints.)
