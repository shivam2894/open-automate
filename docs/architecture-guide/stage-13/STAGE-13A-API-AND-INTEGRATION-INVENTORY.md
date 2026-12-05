# Stage 13A — API and Integration Inventory

**Project:** OpenAutomate Architecture & Engineering Guide  
**Stage:** Stage 13A — Discovery, Inventory & Architecture Blueprint  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch / HEAD:** `conditional_execution` @ `f2065a6e2a4119fdc85e46c37deca0b03d5ef075`  
**Verification Basis:** `Verified in source` (static inspection of controllers, filters, clients, configs, and test files; backend/worker test suites were not executed in Stage 13A).

---

## 1. Inventory Summary Counts

| Category | Observed Count | Source Location |
|---|---:|---|
| Backend Controller Files | 41 | `backend/src/main/java/com/openautomate/controller/` (`37` Control Plane/Admin REST/Bridge + `3` Grid Worker + `1` `SpaForwardController`) |
| Worker-to-Control-Plane HTTP Endpoints | 14 | `GridHandshakeController` (2), `GridWorkerController` (3), `GridAssignmentController` (9) |
| Frontend `api` Client Methods (`client.ts`) | 177 | `frontend/src/api/client.ts` (`166` async + `11` URL builders) |
| Frontend Domain API Modules | 4 | `adminDlq.ts` (4), `adminIncidents.ts` (5), `adminLogs.ts` (5), `gridAdmin.ts` (7) |
| WebSocket / STOMP Endpoints & Topic Patterns | 1 endpoint / 4 destination patterns | `/ws/executions`; `/topic/admin/**`, `/topic/project/{projectId}/**`, `/topic/executions/{executionId}`, `/user/queue/**` |
| RabbitMQ Exchanges / Quorum Queues | 7 exchanges / 7 platform + 2 dynamic worker queues | `RabbitMqTopologyConfiguration.java` |
| External Integrations Present | 6 | Playwright `1.49.0`, Local Filesystem Artifacts, Redis Dual-Instance (`6379`/`6380`), OTel/Loki/Tempo/Prometheus/Alertmanager, Nginx |
| Absent Integrations Checked | 3 (`Not found`) | Email/SMTP, S3/MinIO Object Storage, OAuth/OIDC |

---

## 2. Frontend-to-Backend REST APIs (Grouped by Functional Domain)

All `/api/v1/**` endpoints require authentication via `JSESSIONID` (+ `X-XSRF-TOKEN` on `POST`/`PUT`/`PATCH`/`DELETE`) or `Authorization: Bearer oat_...` unless noted as `permitAll()` (`SecurityConfig.java:126-192`).

### Domain 1 — Authentication, Tokens, Workspace & Downloads
| Controller (`backend/src/main/java/com/openautomate/controller/`) | Base Path | Endpoints & Methods | Auth / AuthZ | Primary Tests |
|---|---|---|---|---|
| `AuthController.java` (L1–166) | `/api/v1/auth` | `GET /csrf`, `POST /login`, `POST /logout`, `GET /me`, `POST /change-password`, `POST /bootstrap-dev-admin`, `GET /verify-dev-admin` | `csrf`/`login`/`bootstrap-dev-admin` `permitAll()`; `verify-dev-admin` requires `ROLE_DEV_ADMIN`; others authenticated | `AuthControllerIntegrationTest.java`, `DevAdminBootstrapIntegrationTest.java` |
| `ApiTokenController.java` (L1–49) | `/api/v1/auth/tokens` | `GET`, `POST`, `DELETE /{tokenId}` | Authenticated user (PAT `oat_p_*`) | `PersonalAccessTokenIntegrationTest.java`, `ApiTokenSecurityIntegrationTest.java` |
| `ServiceAccountController.java` (L1–133) | `/api/v1/projects/{projectId}/service-accounts` | `GET`, `POST`, `GET /{saId}`, `PATCH /{saId}`, `DELETE /{saId}`, `GET/POST /{saId}/tokens`, `POST .../rotate`, `DELETE .../{tokenId}` | `PROJECT_READ` (list/get); `MEMBER_MANAGE` + `ProjectRole.OWNER` (mutations) | `ApiTokenSecurityIntegrationTest.java` |
| `WorkspaceController.java` (L1–28) | `/api/v1/workspace` | `GET /default-location` | Authenticated | — |
| `ExtensionDownloadController.java` (L1–65) | `/api/v1/downloads` | `GET /openautomate-extension.zip` | Authenticated | `ExtensionDownloadControllerTest.java` |

### Domain 2 — Projects, Members, Git, Resources & Logs
| Controller | Base Path | Endpoints & Methods | Auth / AuthZ | Primary Tests |
|---|---|---|---|---|
| `ProjectController.java` (L1–108) | `/api/v1/projects` | `POST`, `POST /import/git`, `POST /import/inspect-destination`, `POST /register-existing`, `POST /import/zip`, `GET`, `GET /{id}`, `GET /{id}/deletion-check`, `DELETE /{id}` | Authenticated; `PROJECT_READ`, `PROJECT_DELETE` (`ApiToken` blocked from delete) | `ProjectControllerIntegrationTest.java`, `ProjectSecurityIntegrationTest.java`, `CrossProjectIdorSecurityTest.java` |
| `ProjectMembershipController.java` (L1–64) | `/api/v1/projects/{projectId}` | `GET /members`, `POST /members`, `PATCH /members/{membershipId}`, `DELETE /members/{membershipId}`, `POST /transfer-ownership` | `MEMBER_READ`, `MEMBER_MANAGE`, `OWNERSHIP_TRANSFER` | `ProjectMembershipIntegrationTest.java`, `ConcurrentMembershipSecurityIntegrationTest.java`, `ProjectOwnershipConstraintIntegrationTest.java` |
| `ProjectGitController.java` (L1–354) | `/api/v1/projects/{projectId}/git` | `24` endpoints: `init`, `status`, `history`, `revisions`, `commits/{sha}`, `revert`, `restore`, `diff`, `branches` (`GET`/`POST`/`checkout`/`DELETE`), `remotes` (`GET`/`POST`/`DELETE`), `credentials` (`GET`/`POST`/`DELETE`), `fetch`, `pull`, `push`, `conflicts` (`GET`/`resolve`/`abort`) | `GIT_READ`, `GIT_WRITE`, `GIT_DESTRUCTIVE`, `GIT_CREDENTIAL_MANAGE` (`ApiToken` blocked from credentials) | `ProjectGitControllerTest.java`, `Stage8E8GitSecurityTest.java` |
| `ProjectResourceController.java` (L1–84) | `/api/v1/projects/{projectId}/resources` | `GET`, `POST` (multipart), `DELETE`, `GET /download` | `PROJECT_READ` / `PROJECT_UPDATE` | `ProjectResourceControllerTest.java` |
| `ProjectLogController.java` (L1–59) | `/api/v1/projects/{projectId}/logs` | `POST /query` (Loki proxy) | `PROJECT_READ` (via `LokiLogProxyService`) | — |

### Domain 3 — Test Authoring (Objects, Test Cases, Flow Components, Recorder, Spy, Datasets)
| Controller | Base Path | Endpoints & Methods | Auth / AuthZ | Primary Tests |
|---|---|---|---|---|
| `ObjectRepositoryController.java` (L1–116) | `/api/v1/projects/{projectId}/objects` | `POST`, `GET`, `GET /{objectId}`, `PUT /{objectId}`, `DELETE /{objectId}` (ETag/`If-Match`) | `OBJECT_READ`, `OBJECT_WRITE` | `ObjectRepositoryControllerIntegrationTest.java` |
| `TestCaseController.java` (L1–208) | `/api/v1/projects/{projectId}/test-cases` | `POST`, `GET`, `GET /{testCaseId}`, `PUT /{testCaseId}`, `DELETE /{testCaseId}`, `POST /{testCaseId}/duplicate`, `POST /{testCaseId}/validate`, `POST /validate-draft`, `POST /import-recording` | `TEST_CASE_READ`, `TEST_CASE_WRITE` (+ `OBJECT_WRITE` on import) | `TestCaseControllerTest.java`, `Stage8E6ControllerRbacSecurityTest.java` |
| `FlowComponentController.java` (L1–65) | `/api/v1/projects/{projectId}/components` | `GET`, `GET /{componentId}`, `POST`, `PUT /{componentId}`, `DELETE /{componentId}` | `TEST_CASE_READ`, `TEST_CASE_WRITE` | `Phase7ComponentAndGridParityIntegrationTest.java` |
| `WebRecorderController.java` (L1–132) | `/api/v1/projects/{projectId}/recorder` | `11` session endpoints (`POST /sessions`, `GET`, `events`, `navigate`, `pause`, `resume`, `stop`, `assertions`, `PUT /steps`, `save-test-case`, `DELETE`) | `RECORDER_USE`, `TEST_CASE_WRITE` | `WebRecorderControllerTest.java` |
| `WebSpyController.java` (L1–106) | `/api/v1/projects/{projectId}/spy` | `8` session endpoints (`POST /sessions`, `GET`, `navigate`, `inspect-mode`, `select-element`, `validate-locator`, `save-object`, `DELETE`) | `SPY_USE`, `OBJECT_WRITE` | `WebSpyControllerTest.java` |
| `DatasetController.java` (L1–200) | `/api/v1/projects/{projectId}/datasets` | `12` endpoints (`import`, `list`, `get`, `grid`, `save`, `download`, `delete`, `mappings` CRUD, `auto-match`) | `DATASET_READ`, `DATASET_WRITE`, `DATASET_DELETE` | `DatasetControllerTest.java`, `DatasetSecurityTest.java` |

### Domain 4 — Test Suites, Schedules, Executions, Artifacts, Traces & Analytics
| Controller | Base Path | Endpoints & Methods | Auth / AuthZ | Primary Tests |
|---|---|---|---|---|
| `TestSuiteController.java` (L1–326) | `/api/v1/projects/{projectId}` | `15` mappings: `/suites` CRUD, `duplicate`, `reorder`, `validate`, `execute`, suite execution `get`/`cancel`/`list`, `report.json`, `report.html` | `TEST_SUITE_READ`, `TEST_SUITE_WRITE`, `TEST_EXECUTE`, `EXECUTION_READ` | `TestSuiteControllerTest.java`, `Stage8E7ControllerRbacSecurityTest.java` |
| `ScheduleController.java` (L1–83) | `/api/v1/projects/{projectId}/schedules` | `GET`, `GET /{scheduleId}`, `POST`, `PUT /{scheduleId}`, `PATCH /{scheduleId}/toggle`, `DELETE /{scheduleId}`, `POST /{scheduleId}/trigger` | `TEST_SUITE_READ`, `TEST_SUITE_WRITE` | `ScheduleControllerTest.java`, `ScheduleSecurityTest.java` |
| `ExecutionController.java` (L1–460) | `/api/v1/projects/{projectId}` | `11` mappings: `POST .../executions`, `GET /executions`, `GET /{executionId}`, `iterations`, `sync`/`steps`, `cancel`, `report.json`, `report.html`, `artifacts/...`, `traces/...`, `GET /artifacts` | `TEST_EXECUTE`, `EXECUTION_READ`, `ARTIFACT_READ` + `verifyExecutionBelongsToProject` | `ExecutionControllerTest.java`, `ExecutionCancellationSecurityTest.java`, `Phase2ConditionalParityIntegrationTest.java` |
| `ExecutionArtifactQueryController.java` (L1–147) | `/api/v1/executions/{executionId}/artifacts` | `GET`, `GET /{artifactId}/download` | `ARTIFACT_READ` (resolved via `ExecutionEntity.projectId`) | — |
| `ImportedTraceController.java` (L1–130) | `/api/v1/projects/{projectId}/traces/imported` | `POST` (multipart), `GET`, `GET /{traceId}`, `PUT /{traceId}/rename`, `GET /{traceId}/content`, `DELETE /{traceId}` | `ARTIFACT_READ` | `ImportedTraceControllerTest.java` |
| `ExecutionAnalyticsController.java` (L1–76) | `/api/v1/projects/{projectId}/analytics` | `GET /executions`, `GET /test-cases/{testCaseId}`, `GET /suites/{suiteId}` | `EXECUTION_READ` | `ExecutionAnalyticsControllerSecurityTest.java` |

### Domain 5 — Administration, Observability, Grid Management & Infrastructure
| Controller | Base Path | Endpoints & Methods | Auth / AuthZ | Primary Tests |
|---|---|---|---|---|
| `AdminUserController.java` (L1–92) | `/api/v1/admin/users` | `9` endpoints: `POST`, `GET`, `GET /{userId}`, `PATCH /status`, `PUT/PATCH /roles`, `reset-password`, `unlock`, `transfer-dev-admin` | `ROLE_ADMIN` (`transfer-dev-admin` requires `ROLE_DEV_ADMIN`) | `Stage8E10AdminUserSecurityIntegrationTest.java` |
| `AdminProjectController.java` (L1–57) | `/api/v1/admin/projects` | `GET`, `GET /{projectId}`, `GET /{projectId}/members`, `POST /{projectId}/transfer-ownership` | `ROLE_ADMIN` | `Stage8E11AdminProjectGovernanceSecurityIntegrationTest.java` |
| `AdminAuditController.java` (L1–68) | `/api/v1/admin/audit-events` | `GET`, `GET /export` (CSV) | `ROLE_ADMIN` | `AdminAuditExplorerIntegrationTest.java` |
| `AdminMetricsController.java` (L1–67) | `/api/v1/admin/metrics` | `GET`, `GET /health`, `POST /gc` | `ROLE_ADMIN` | `AdminMetricsControllerTest.java` |
| `AdminMaintenanceController.java` (L1–195) | `/api/v1/admin/maintenance` | `8` endpoints (`cluster-nodes`, `orphaned-directories`, `workspaces/orphans`, `quarantine`, `retention-policy`, `quarantined-directories`) | `ROLE_ADMIN` / `ROLE_DEV_ADMIN` (workspace/retention require `ROLE_DEV_ADMIN`) | `AdminMaintenanceControllerTest.java` |
| `AdminLogController.java` (L1–233) | `/api/v1/admin/logs` | `POST /query` (LogQL), `GET /sources`, `GET /query`, `GET /context`, `GET /stream` (SSE), `GET /export` | `ROLE_ADMIN`/`ROLE_DEV_ADMIN` (`POST /query` requires `ROLE_DEV_ADMIN`) | `AdminLogControllerSecurityTest.java` |
| `AdminDlqController.java` (L1–221) | `/api/v1/admin/dlq/records` | `GET`, `GET /{id}`, `POST /{id}/inspect`, `POST /{id}/replay`, `POST /{id}/discard` | `ROLE_DEV_ADMIN` | `Phase08AdminOperationsCenterIntegrationTest.java` |
| `AdminIncidentController.java` (L1–244) | `/api/v1/admin/incidents` | `GET`, `GET /{id}`, `POST /{id}/{acknowledge,investigate,resolve,close}` | `ROLE_DEV_ADMIN` | `Phase08AdminOperationsCenterIntegrationTest.java` |
| `AdminQueueController.java` (L1–168) | `/api/v1/admin/queues` | `GET`, `GET /{queueName}`, `DELETE /{queueName}/purge` (always 403) | `ROLE_DEV_ADMIN` | `AdminQueueControllerTest.java` |
| `AdminPortainerController.java` (L1–146) | `/api/v1/admin/portainer` | `POST /session` (sets `portainer_api_key` cookie) | `ROLE_DEV_ADMIN` | — |
| `AdminWorkerController.java` (L1–74) | `/api/v1/admin/workers` | `GET`, `GET /{workerId}`, `POST /{workerId}/{drain,resume}` | `ROLE_DEV_ADMIN` | — |
| `GridWorkerAdminController.java` (L1–93) | `/api/v1/admin/grid/workers` | `GET`, `GET /{workerId}`, `POST /{workerId}/{drain,resume,terminate}` | `ROLE_ADMIN` | `GridWorkerAdminControllerTest.java` |
| `GridQueueAdminController.java` (L1–44) | `/api/v1/admin/grid/queue` | `GET`, `DELETE /{executionId}` | `ROLE_ADMIN` | `GridQueueAdminControllerTest.java` |
| `AlertmanagerWebhookController.java` (L1–146) | `/api/v1/incidents/webhook` | `POST` | `permitAll()` + trusted IP/CIDR + shared secret | `AlertmanagerWebhookControllerTest.java` |
| `ActuatorHealthBridgeController.java` (L1–73) | `/actuator/health` | `GET`, `GET /readiness`, `GET /liveness` | `permitAll()` | — |
| `SpaForwardController.java` (L1–25) | `/` (MVC view) | `GET /`, `/login`, `/workspace/**`, `/settings/**`, `/admin/**`, `/projects/**` | `permitAll()` | — |

---

## 3. Worker-to-Control-Plane HTTP APIs (`/api/v1/grid/**`)

All `14` endpoints are **Worker-initiated outbound HTTP/HTTPS requests** (`WorkerControlPlaneClient.java`, `ROLE_GRID_WORKER`, CSRF-exempt for `Bearer owk_*`, propagating W3C `traceparent`).

| Controller | Endpoint | Direction & Client Method | Auth Token | Fencing / Contract Notes |
|---|---|---|---|---|
| `GridHandshakeController` | `GET /api/v1/grid/handshake` | Worker → CP (`validateBootstrap`) | Bootstrap (`owk_boot_*`) | Retries 5xx/IO; fails fast 401/403/404 |
| `GridHandshakeController` | `POST /api/v1/grid/workers/validate-bootstrap` | Worker → CP (validation check) | Bootstrap | Returns `status`, `workerId`, `controlPlaneVersion` |
| `GridWorkerController` | `POST /api/v1/grid/workers/register` | Worker → CP (`register`) | Bootstrap | Validates `X-Worker-Id`; returns `201` + `owk_sess_*` |
| `GridWorkerController` | `POST /api/v1/grid/workers/{workerId}/heartbeat` | Worker → CP (`sendHeartbeat`, 5s) | Session (`owk_sess_*`) | Incarnation check; returns `drainRequested` |
| `GridWorkerController` | `POST /api/v1/grid/workers/{workerId}/deregister` | Worker → CP (`deregister`) | Session | Graceful shutdown |
| `GridAssignmentController` | `POST .../assignments/poll` | Worker → CP (`pollAssignment`, 2s) | Session | PostgreSQL `FOR UPDATE SKIP LOCKED` on `execution_dispatch_queue` |
| `GridAssignmentController` | `POST .../{assignmentId}/ack` | Worker → CP (`acknowledgeAssignment`) | Session | Checks `claimGeneration` + Policy A lease; 409 sets `fenced=true` |
| `GridAssignmentController` | `POST .../{assignmentId}/start` | Worker → CP (`confirmStart`) | Session | `200` or `409`; timeout triggers `rejectAssignment` |
| `GridAssignmentController` | `POST .../{assignmentId}/heartbeat` | Worker → CP (`sendAssignmentHeartbeat`, 5s) | Session | Renews lease; piggybacks `cancellationRequested` |
| `GridAssignmentController` | `POST .../{assignmentId}/reject` | Worker → CP (`rejectAssignment`) | Session | e.g. `"START_CONFIRMATION_TIMEOUT"` |
| `GridAssignmentController` | `POST .../{assignmentId}/progress` | Worker → CP (`reportAssignmentProgress`) | Session | Returns `"FENCED"` on 409 |
| `GridAssignmentController` | `POST .../{assignmentId}/complete` | Worker → CP (`completeAssignment`) | Session | Final execution status; `"FENCED"` on 409 |
| `GridAssignmentController` | `POST .../{assignmentId}/artifacts` | Worker → CP (`uploadArtifact`) | `X-Artifact-Upload-Token` (`aut_`) / Session | Multipart upload; `201` or `200` (idempotent retry) |
| `GridAssignmentController` | `GET .../{assignmentId}/resources` | Worker → CP (`downloadAssignmentResource`) | Session | Streams project resource; atomic `.part` write on Worker |

**Tests:** `34` backend Grid tests (`Grid*ControllerTest`, `Grid*IntegrationTest`, `Phase06*IntegrationTest`) + `16` worker tests (`WorkerControlPlaneClientTest`, `WorkerLifecycleManagerTest`, `RemoteExecutionRunnerTest`, etc.).

---

## 4. WebSocket & STOMP Inventory

- **Endpoint:** `/ws/executions` (raw WebSocket + `.withSockJS()`) in `WebSocketConfig.java:56-62`.
- **Origin Policy:** `WebSocketOriginPolicy.java:17-103` — fails closed in `prod` if allowlist is empty; rejects wildcards `*`.
- **Inbound Auth & Authorization:** `StompSecurityChannelInterceptor.java:39-238` intercepts `CONNECT`, `SUBSCRIBE`, `SEND`:
  - `/topic/admin/**`: `ROLE_DEV_ADMIN` only (rejects `ServiceAccountPrincipal`); tracked by `AuthoritativeStompSessionRevalidationTask` (30s PostgreSQL revalidation, 15s DB outage tolerance).
  - `/topic/project/{projectId}/**`: `PROJECT_READ`.
  - `/topic/executions/{executionId}`: `EXECUTION_READ` (plus `StompSubscriptionBarrierManager` 5s barrier verifying Redis Pub/Sub readiness before emitting `RECEIPT`).
  - `/user/queue/`: authenticated non-revoked user.
- **Publishers:** No `@MessageMapping` / `@SendTo` controllers exist. Only `ExecutionPubSubBridge` (`Redis State 6380 PatternTopic("openautomate:pubsub:execution:*")`) and `ActiveExecutionHeartbeatSweeper` (`3s` `HEARTBEAT` frames) publish via `SimpMessagingTemplate`.
- **Frontend Client:** `frontend/src/hooks/useExecutionStream.ts:72-487` (used by `ExecutionResultsModal.tsx`) manually frames STOMP `CONNECT`/`SUBSCRIBE` over native `WebSocket` alongside `800ms` degraded HTTP polling and a `10s` inactivity watchdog.
- **Tests:** `Stage7BWebSocketAndCookieSecurityTest.java`, `AuthoritativeStompSessionRevalidationTaskTest.java`, `Phase05StompSubscriptionBarrierIntegrationTest.java`, `Phase05ExecutionSnapshotPubSubIntegrationTest.java`, `ExecutionStreamRecovery.test.tsx`.

---

## 5. RabbitMQ Messaging Inventory

- **Topology (`RabbitMqTopologyConfiguration.java:21-319`):**
  - `7` durable exchanges: `openautomate.worker.registration` (Direct), `openautomate.worker.dispatch` (Direct), `openautomate.execution.control` (Topic), `openautomate.execution.events` (Topic), `openautomate.scheduler.topic` (Topic), `openautomate.background.direct` (Direct), `openautomate.dead-letter.direct` (Direct).
  - `7` platform quorum queues: `queue.controlplane.worker-registration`, `queue.controlplane.worker-lifecycle`, `queue.controlplane.execution-telemetry`, `queue.controlplane.execution-terminal`, `queue.scheduler.triggers`, `queue.background.tasks`, `queue.platform.dead-letter`.
  - `2` dynamic per-worker quorum queues (`declareWorkerQueues`): `openautomate.execution.worker.{workerId}`, `openautomate.control.worker.{workerId}`.
- **Outbox & Sweeper:** `OutboxRelayService.java` (`FOR UPDATE SKIP LOCKED`, batch 50, `mandatory=true`, 5s publisher confirm, `<5` retries exponential backoff, `>=5` AES-256-GCM DLQ archival via `DlqEvidenceService`); `OutboxExpiredClaimSweeper.java` (60s sweep, `attempt_count >= 10` archival).
- **Inbox Consumer:** `ControlPlaneInboxConsumer.java` (`ackMode=MANUAL` on 4 Control Plane queues; `CloudEventsEnvelope` validation; 7-day retention horizon check; `inbox_consumed_events` SHA-256 idempotency; `basicReject(..., false)` → `dlq.poison`).
- **Config Flags:** `openautomate.messaging.enabled` gates `RabbitMqTopologyConfiguration`; `openautomate.messaging.relay-enabled` gates `OutboxRelayService`; `openautomate.messaging.sweeper-enabled` gates `OutboxExpiredClaimSweeper`.
- **Tests:** `Phase04TopologyIntegrationTest`, `Phase04OutboxPublisherIntegrationTest`, `Phase04InboxConsumerIntegrationTest`, `Phase04DlqSecurityHardeningIntegrationTest`, `Phase04ExpiredClaimSweeperIntegrationTest`, `Phase03OutboxInboxIntegrationTest`, `RabbitMqQueueTelemetryServiceTest`, `RabbitMqRelabelingMatrixTest`.

---

## 6. External Integrations

| Integration | Status | Implementation & Purpose |
|---|---|---|
| **Playwright `1.49.0`** | **Present** (`Verified in source`) | `execution-core` (`BrowserEngine`, `PlaywrightLocatorResolver`, `PlaywrightErrorClassifier`), `worker` (`RemoteExecutionRunner`), `backend` (`ExecutionService`, `WebSpySessionService`, `WebRecorderSessionWorker`) |
| **Filesystem Artifact Storage** | **Present** (`Verified in source`) | `LocalFilesystemArtifactStorageService.java` (`LOCAL` & `CENTRALIZED` modes, atomic writes, SHA-256 checksums) |
| **Redis Dual-Instance** | **Present** (`Verified in source`) | `RedisDualInstanceConfiguration.java`: Cache (`6379`) & State/PubSub (`6380`) + 3 Lua scripts (`backend/src/main/resources/lua/*.lua`) |
| **OTel / Loki / Tempo / Prometheus / Alertmanager** | **Present** (`Verified in source`) | `OtlpTelemetryConfiguration.java` & `WorkerOtlpTelemetryConfiguration.java` (OTLP/HTTP to Alloy `:4318`), `LokiLogProxyService.java`, `/actuator/prometheus`, `AlertmanagerWebhookController.java` |
| **Nginx Reverse Proxy** | **Present** (`Verified in source`) | `docker/nginx/conf.d/default.conf` (TLS, SPA fallback, `/ws/` 3600s, `/api/` 300s, `auth_request /api/v1/auth/verify-dev-admin` for `/grafana/`, `/rabbitmq/`, `/portainer/`, blocks external `/actuator/` & `/api/v1/incidents/webhook`) |
| **Email / SMTP, S3 / MinIO, OAuth / OIDC** | **Not found** (`Verified in source`) | Confirmed absent from POMs and Java/TS sources |
