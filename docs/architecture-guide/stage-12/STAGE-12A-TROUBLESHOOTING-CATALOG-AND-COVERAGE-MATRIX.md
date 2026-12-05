# Stage 12A — Troubleshooting Catalog & Coverage Matrix

**Stage:** Stage 12A — Discovery & Planning  
**Baseline HEAD:** `f2065a6e2a4119fdc85e46c37deca0b03d5ef075`

---

## 1. Domain Coverage Matrix (Evidence-Based)

| Failure domain | Existing coverage | Gap | Proposed Stage 12 treatment |
|---|---|---|---|
| **Execution** | Stage 5 (`ExecutionService`, `ExecutionDispatchService` flow), Stage 9 (`ts-12` stuck `RUNNING`, `ts-13` progress not visible) | No branching tree for stuck `QUEUED` vs `RUNNING`, fencing rejections (`LeaseExpiredFencedException`, `StaleWorkerFencedException`), cancellation, or missing/duplicated results | **Essential trees:** `diag-exec-stuck-queued`, `diag-exec-stuck-running-fenced`; link to Stage 4/5/9 |
| **Worker** | Stage 5 (`WorkerLifecycleManager`, `RemoteExecutionRunner`), Stage 9 (`ts-08` metrics, `ts-09` logs, `ts-10` not executing, `ts-11` stale heartbeat) | No decision tree separating handshake/auth failure (`GridBootstrapAuthenticationFilter`), polling failure, lease expiry, crash recovery, or MDC scope | **Essential tree:** `diag-worker-online-no-work`; link to `ts-10`/`ts-11` & Stage 11 `term-claim-generation` |
| **Database** | Stage 6 (40 tables, Flyway `V1`), Stage 10 (`dep-find-03` no Flyway undo) | No diagnostic tree for PostgreSQL connection failures, Flyway checksum/migration failures, Hibernate `ddl-auto=validate` mismatches, pool exhaustion, or `DatabaseClockUnavailableException` | **Essential tree:** `diag-db-startup-flyway-hibernate`; follow-up for pool/query contention |
| **Security** | Stage 7 (auth, RBAC, isolation, CSRF, WebSocket origin), Stage 10 (`dep-find-01`/`02`) | No interactive symptom tree for 401 vs 403 vs CSRF `X-XSRF-TOKEN` rejection, API/Worker token failures, project isolation 403, or WebSocket origin rejection (`WebSocketOriginPolicy`) | **Essential tree:** `diag-sec-auth-csrf-401-403`; follow-up for API token & WS origin |
| **Configuration** | Stage 8 (`CONFIGURATION_ENTRIES`, precedence models) | No symptom-driven tree connecting missing env vars (`application-prod.properties` fail-closed) or port mismatches to startup/runtime failures | Cross-link Stage 8 `cfg-*` entries directly inside startup, DB, Redis, and Worker diagnostic steps |
| **Observability** | Stage 9 (`ts-01`..`ts-07`, `ts-16`, `DistributedTracingExplorer`) | Stage 9 scenarios are flat 4-line cards; W3C `traceparent` was just implemented (`106e5cc`) so trace debugging should reflect connected Control Plane ↔ Worker traces | Link `ts-01`..`ts-07` from Stage 12; add trace/log evidence checks inside execution & messaging trees |
| **Deployment** | Stage 10 (`DEPLOYMENT_FINDINGS` `dep-find-01`..`08`, `DeploymentTroubleshootingExplorer`) | Stage 10 covers static/operational findings, not interactive runtime trees for Nginx `502`/`504`, container DNS/network isolation, or volume permission errors | **Essential tree:** `diag-infra-nginx-502-504`; follow-up for volume permissions/healthcheck loops; keep `dep-find-*` in Stage 10 |
| **Frontend** | Code only (`client.ts`, `AuthContext.tsx`, STOMP, `SpaForwardController`, `default.conf`) | Zero troubleshooting documentation for WebSocket/STOMP disconnects, stale UI status, 404 on SPA refresh, or artifact download failures | **Essential tree:** `diag-fe-websocket-stale-ui`; follow-up for SPA refresh/artifact download |
| **Messaging** | Stage 4 (`OutboxRelayService`, `ControlPlaneInboxConsumer`), Stage 9 (`ts-14` RabbitMQ backlog) | No branching tree distinguishing RabbitMQ broker outage vs. Outbox relay failure vs. Consumer DLQ archival vs. Worker HTTP polling | **Essential tree:** `diag-msg-rabbitmq-outbox-dlq` (explicitly clarifying RabbitMQ != Worker job dispatch) |
| **Browser automation** | Stage 5 (`BrowserSessionContext`, 8 `LocatorStrategy`, 71 `ActionType`) | No troubleshooting tree for Playwright launch failures (Chromium/Firefox/WebKit), missing OS libs, locator/iframe failures, or missing trace/screenshot artifacts | **Essential tree:** `diag-pw-browser-launch-locator`; follow-up for missing Playwright trace/artifacts |

---

## 2. Prioritized Initial Scenario Set (Stage 12B/12C)

### Tier 1 — Essential Initial Set (10 Interactive Diagnostic Trees)
1. **`diag-exec-stuck-queued`** (`Execution`): *"Grid execution remains stuck in QUEUED"* — Checks Control Plane health $\rightarrow$ `execution_dispatch_queue` record (`ExecutionDispatchService`) $\rightarrow$ Worker heartbeat/status (`ONLINE` vs `BUSY` vs `FENCED`) $\rightarrow$ browser engine match $\rightarrow$ Worker `/poll` & `/ack`.
2. **`diag-worker-online-no-work`** (`Worker`): *"Worker is running/online but receives or completes no assignments"* — Checks `GridHandshakeController` / `GridBootstrapAuthenticationFilter` token auth $\rightarrow$ `workerIncarnationId` match $\rightarrow$ `claimGeneration` fencing (`StaleWorkerFencedException` / `LeaseExpiredFencedException`) $\rightarrow$ `RemoteExecutionRunner`.
3. **`diag-exec-stuck-running-fenced`** (`Execution`): *"Execution stays RUNNING, or completion/progress is rejected"* — Distinguishes Worker crash/lease expiry (`GridExecutionRecoveryService`) vs. stale worker fencing vs. `ExecutionPubSubBridge` Redis Pub/Sub vs. STOMP delivery.
4. **`diag-pw-browser-launch-locator`** (`Browser Automation`): *"Playwright browser launch fails or step locator times out"* — Distinguishes `BrowserEngine` executable/dependency failure (`Dockerfile.worker` Playwright 1.49) vs. `BrowserSessionContext` init vs. `TargetScope` / `frameAncestry` / `LocatorStrategy` mismatch.
5. **`diag-infra-nginx-502-504`** (`Infrastructure / Startup`): *"Nginx returns 502 Bad Gateway or 504 Gateway Timeout"* — Checks `openautomate-control-plane` health & `/actuator/health/readiness` $\rightarrow$ Docker `frontend-net` DNS resolution $\rightarrow$ `proxy_read_timeout` (`300s` API / `3600s` WS) $\rightarrow$ backend startup failure.
6. **`diag-db-startup-flyway-hibernate`** (`Database`): *"Backend fails to start due to PostgreSQL, Flyway, or Hibernate validation"* — Distinguishes Postgres reachability/auth (`datastore-net`) vs. Flyway migration checksum/SQL failure (`V1__init_openautomate_platform.sql`) vs. `spring.jpa.hibernate.ddl-auto=validate` schema mismatch.
7. **`diag-redis-state-cache`** (`Redis`): *"Redis connection fails, memory pressure occurs, or execution snapshot is stale"* — Separates `openautomate-redis-cache` vs. `openautomate-redis-state` (`RedisDualInstanceConfiguration`), auth mismatch, and Stage 8A.1 memory ceiling (`768M` container vs `2048mb` `maxmemory`, linking `ts-15`).
8. **`diag-msg-rabbitmq-outbox-dlq`** (`Messaging`): *"RabbitMQ backlog grows, DLQ records accumulate, or Outbox stops relaying"* — Clearly separates RabbitMQ broker/network (`management-net` / `execution-net`) vs. `OutboxRelayService` publisher confirms/returns vs. `ControlPlaneInboxConsumer` 7-day retention / malformed frame DLX rejection.
9. **`diag-fe-websocket-stale-ui`** (`Frontend & Real-Time`): *"Execution progress stops updating in UI or WebSocket disconnects"* — Checks browser `/ws/` upgrade & Nginx `proxy_read_timeout 3600s` $\rightarrow$ `WebSocketOriginPolicy` / `StompSecurityChannelInterceptor` origin & auth check $\rightarrow$ Redis State Pub/Sub (`ExecutionPubSubBridge`) $\rightarrow$ `ActiveExecutionHeartbeatSweeper`.
10. **`diag-sec-auth-csrf-401-403`** (`Security`): *"API returns 401/403 or login/CSRF validation fails"* — Distinguishes expired/missing JWT cookie (`BrowserCookiePolicy`) vs. missing `X-XSRF-TOKEN` (`AuthContext` CSRF priming / `client.ts`) vs. RBAC role denial (`Admin` / `DEV_ADMIN`) vs. project isolation denial.

### Tier 2 — Follow-Up Scenarios (Stage 12.1 / Future)
- `diag-db-pool-deadlock` (HikariCP pool exhaustion, slow queries, `DatabaseClockUnavailableException`).
- `diag-artifact-missing` (Artifact metadata in PostgreSQL vs. `/data/open-automate/artifacts` volume or `UploadTokenExpiredException`).
- `diag-fe-refresh-404-download` (SPA refresh routing via `SpaForwardController` / Nginx `try_files` and file download headers).
- `diag-infra-volume-selinux` (AlmaLinux 10 `:Z`/`:z` SELinux labels, UID `101`/`472`/`65534`/`10001` ownership mismatches).

### Tier 3 — Future Enhancements
- Live diagnostic command generator / parameterized `executionId` & `traceId` query builder linking directly to Grafana Loki/Tempo URLs.
