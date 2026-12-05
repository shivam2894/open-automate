# Stage 13A — Architecture and UX Blueprint: API & Integration Explorer

**Project:** OpenAutomate Architecture & Engineering Guide  
**Stage:** Stage 13A — Discovery, Inventory & Architecture Blueprint  
**Target Section:** Section 15 — API & Integration Explorer  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch / HEAD:** `conditional_execution` @ `f2065a6e2a4119fdc85e46c37deca0b03d5ef075`

---

## 1. Existing Architecture Guide Integration

- **Section Registration:** Add Section 15 (`id: 'apis'`, `sortOrder: 14`) to `GUIDE_SECTIONS` in `frontend/src/data/architecture-guide/sections.ts`, initially `planned` in Stage 13B and promoted to `available` in Stage 13C.
- **Tab & Deep-Link Convention:** Integrate into `ArchitectureGuidePage.tsx` (`GuideTab` `'apis'`, `VALID_TABS`) inside the existing `<DevAdminRoute />` boundary (`frontend/src/App.tsx`).
  - Matches Stage 4–11 `sub` + `item` URL query-parameter convention:
    - `/admin/architecture?tab=apis` (defaults to `sub=overview`)
    - `?tab=apis&sub=rest&item=<endpointId>`
    - `?tab=apis&sub=worker&item=<endpointId>`
    - `?tab=apis&sub=websocket&item=<destinationId>`
    - `?tab=apis&sub=rabbitmq&item=<channelId>`
    - `?tab=apis&sub=integrations&item=<integrationId>`
  - Preserves unrelated query parameters, supports browser `Back`/`Forward`, and falls back safely with a warning banner on invalid `sub` or `item` values.
- **Zero New Backend / DB:** Static, strongly typed TypeScript metadata bundled in the frontend, lazy-loaded via `React.lazy()` + `ChunkErrorBoundary`.

---

## 2. Proposed Subsection Structure (Consolidating 12 Candidates into 6 Cohesive Views)

To avoid duplicating Stage 4 (Data Flows), Stage 7 (Security), and Stage 9 (Observability) or fragmenting related details across 12 sparse tabs, Stage 13 consolidates the 12 candidate topics into **6 cohesive sub-views** (`VALID_STAGE13_SUBS`):

| `sub` Key | View Title | Consolidated Coverage |
|---|---|---|
| `overview` | **API Overview & Communication Planes** | High-level map of the 5 planes (Frontend REST, Worker HTTP Polling, WebSocket/STOMP, RabbitMQ Outbox/Inbox, External Integrations), auth summary, and cross-plane traceability diagram |
| `rest` | **REST API Catalog & Traceability** | Searchable/filterable catalog of all 37 Control Plane/Admin REST controllers grouped by 5 domains, plus Endpoint Detail Drawer showing: HTTP contract, Request/Response DTO fields, Auth/RBAC/`ProjectPermission`, `GlobalExceptionHandler` error responses, **Frontend → Controller → Service → Repository → DB** traceability chain, safe `curl` copy, and test refs |
| `worker` | **Worker-to-Control-Plane APIs** | All 14 `/api/v1/grid/**` endpoints with explicit direction (`Worker → CP`), `owk_boot_*` / `owk_sess_*` / `aut_` token rules, `claimGeneration` + Policy A fencing (`409`), and retry/timeout config |
| `websocket` | **WebSocket & STOMP Explorer** | `/ws/executions` lifecycle, `WebSocketOriginPolicy`, `StompSecurityChannelInterceptor`, `StompSubscriptionBarrierManager`, Redis State (`6380`) Pub/Sub → `ExecutionPubSubBridge` → `useExecutionStream` React hook chain |
| `rabbitmq` | **RabbitMQ Messaging Explorer** | 7 exchanges, 7 platform + 2 dynamic quorum queues, `OutboxRelayService` & `ControlPlaneInboxConsumer` (7-day horizon, DLX `dlq.poison`), `openautomate.messaging.*` flag behavior, and explicit contrast with Worker HTTP polling |
| `integrations` | **External Integrations** | Playwright `1.49.0`, `LocalFilesystemArtifactStorageService`, Dual-Instance Redis (`6379`/`6380`), OTel/Loki/Tempo/Prometheus/Alertmanager, Nginx reverse proxy, plus explicit `Not found` status for SMTP/S3/OAuth |

---

## 3. UX, Interactions & Learning Levels

- **Search & Filters:** Filter by text (path, controller, DTO, service, frontend `api.*` method), domain, HTTP method (`GET`/`POST`/`PUT`/`PATCH`/`DELETE`), and auth mechanism (`Session+CSRF`, `PAT/SA oat_*`, `Worker owk_*`, `Public`, `ROLE_DEV_ADMIN`).
- **Learning Levels (`Understand` / `Explore` / `Engineer`):**
  - *Understand:* Communication plane summary, plain-language purpose, and caller/callee roles.
  - *Explore:* Interactive `@xyflow/react` traceability flow (reusing `ArchitectureFlowCanvas` patterns + `Textual Equivalent` accessible toggle), endpoint contracts, and auth/RBAC badges.
  - *Engineer:* Full DTO field tables, `GlobalExceptionHandler` status codes, `SourceRefList` links, safe placeholder-only `curl`/JSON examples, test file references, and `CrossStageLinksBar` jumps to Stages 4, 6, 7, 8, 10, 11, and 12.
- **Accessibility & Motion:** Keyboard-navigable list/detail selection, `focus-visible:ring-2`, `aria-live` status announcements, `useReducedMotion()` support, and mandatory textual equivalents for every ReactFlow diagram.

---

## 4. Metadata & Validation Architecture (`frontend/src/data/architecture-guide/apis/`)

Separate, modular catalogs feeding a unified `index.ts`:
- `apiTypes.ts` — Discriminated/typed interfaces: `ApiDomain`, `RestEndpointSpec`, `WorkerEndpointSpec`, `DtoSchemaSpec`, `WebSocketChannelSpec`, `RabbitMqChannelSpec`, `ExternalIntegrationSpec`, `TraceabilityChainStep`, `ErrorResponseSpec`.
- `restApiCatalog.ts` — Domain-grouped REST endpoints, DTOs, frontend `client.ts`/module callers, controller/service/repo/DB chains, and test refs.
- `workerApiCatalog.ts` — All 14 Worker-to-Control-Plane endpoints, direction, fencing, retry/timeout, and tests.
- `realtimeMessagingCatalog.ts` — WebSocket/STOMP destinations & RabbitMQ exchanges/queues/Outbox/Inbox contracts.
- `externalIntegrationsCatalog.ts` — Verified external integrations + verified absences.
- `apiValidation.ts` — `validateStage13Metadata(...)` integrated into `validate-architecture-guide.mjs`:
  1. Unique IDs across all catalogs (`rest`, `worker`, `websocket`, `rabbitmq`, `integrations`).
  2. Valid HTTP methods (`GET`, `POST`, `PUT`, `PATCH`, `DELETE`) and canonical `/api/v1/...` or `/actuator/...` paths.
  3. Valid `SourceReference` repo paths and line ranges (zero workingTreeOnly/untracked leaks).
  4. Valid `CrossStageLinksBar` IDs against Stages 2, 6, 7, 8, 9, 10.
  5. Safe example/payload sanitization (rejects real credentials, `owk_`/`oat_`/`aut_` non-placeholder literals, or raw private IPs).
  6. Completeness checks (every endpoint has auth, error specs, and verified/marked traceability steps).
