# Stage 13B — Catalog Inventory

**Stage:** Stage 13B — Metadata Catalogs & Validation  
**HEAD SHA:** `f2065a6e2a4119fdc85e46c37deca0b03d5ef075`

---

## 1. Aggregate Metadata Counts (Verified by `npm run validate:guide`)

| Catalog Item | Verified Count |
|---|---:|
| Control Plane / Admin / Actuator REST Controllers | **37** |
| REST Handler Entries | **220** |
| Unique REST `(HTTP_METHOD, FULL_PATH)` Pairs | **241** |
| Frontend API Modules (`client.ts` 177 + 4 domain modules 21) | **5** modules (**198** functions) |
| Worker-to-Control-Plane Endpoints (`Worker -> Control Plane`) | **14** |
| Worker Authentication Token Families (`owk_boot_*`, `owk_sess_*`, `aut_*`) | **3** |
| Realtime Channels (`websocket`, `stomp`, `redis-pubsub`, `sse`, `http-polling`) | **6** |
| RabbitMQ Durable Exchanges (`STAGE13_RABBITMQ_EXCHANGES`) | **7** |
| RabbitMQ Platform Quorum Queues (`STAGE13_RABBITMQ_PLATFORM_QUEUES`) | **7** |
| RabbitMQ Dynamic Per-Worker Queues (`STAGE13_RABBITMQ_DYNAMIC_QUEUES`) | **2** |
| RabbitMQ Message / Event Types (`STAGE13_RABBITMQ_MESSAGES`) | **4** |
| Messaging Feature Flags (`STAGE13_MESSAGING_FEATURE_FLAGS`) | **3** |
| External Integrations Present | **9** |
| Explicitly Absent Integrations (`not-found-in-current-repository`) | **3** |
| Cross-Stage References Validated | **58** |
| Unique Stage 13 Source Paths | **115** |
| Stage 13 Source Line Ranges Verified | **780** |

---

## 2. Worker Authentication Token Taxonomy (`workerApiCatalog.ts`)

| Token Family | Issued By | Consumed / Validated By | Storage / Lifecycle | Endpoints |
|---|---|---|---|---|
| `owk_boot_*` (`tok-owk-boot`) | Operator / `GRID_BOOTSTRAP_TOKEN` | `GridBootstrapTokenValidator` (`MessageDigest.isEqual` SHA-256) | Environment-managed shared secret | `GET /handshake`, `POST /validate-bootstrap`, `POST /register` |
| `owk_sess_*` (`tok-owk-sess`) | `GridWorkerController.register` -> `WorkerRegistryService` | `GridSessionTokenService` (SHA-256 on `ExecutionWorkerEntity`) | Per-incarnation; cleared on 401/409/deregister | `/heartbeat`, `/deregister`, `/assignments/*` |
| `aut_*` (`tok-aut`) | `ExecutionDispatchService` in `ExecutionAssignmentPackage` | `GridBootstrapAuthenticationFilter` (`UPLOAD`) + `GridArtifactService` | Assignment-scoped upload window; 403 on expiry | `POST .../assignments/{assignmentId}/artifacts` |

---

## 3. Realtime & RabbitMQ Nuances Recorded

- **Realtime Protocols Kept Distinct:** Raw WebSocket + SockJS (`/ws/executions`), STOMP topics (`/topic/executions/{id}`, `/topic/admin/**`, `/topic/project/{id}/**`, `/user/queue/**`), Redis State (`6380`) Pub/Sub (`ExecutionPubSubBridge`), SSE (`GET /api/v1/admin/logs/stream`), and `800ms` degraded HTTP polling (`/sync`).
- **RabbitMQ vs. Worker Grid Dispatch:** RabbitMQ handles Control Plane durable CloudEvents (`OutboxRelayService` -> Quorum Queues -> `ControlPlaneInboxConsumer` with 7-day retention & AES-256-GCM DLQ archival); Worker job dispatch uses PostgreSQL `execution_dispatch_queue` (`FOR UPDATE SKIP LOCKED`) polled over HTTPS.
- **Messaging Feature Flags:** `openautomate.messaging.enabled` gates `RabbitMqTopologyConfiguration`; `openautomate.messaging.relay-enabled` gates `OutboxRelayService`; `openautomate.messaging.sweeper-enabled` gates `OutboxExpiredClaimSweeper`.
- **Known Unverified Items:** Cleanup lifecycle of dynamic per-worker RabbitMQ queues (`rmq-dyn-exec-worker`, `rmq-dyn-ctrl-worker`) is explicitly marked `partially-verified` (`cleanupBehavior: 'not-verified'`); `POST /api/v1/grid/workers/validate-bootstrap` has no direct caller in `WorkerControlPlaneClient` (`partially-verified`).
