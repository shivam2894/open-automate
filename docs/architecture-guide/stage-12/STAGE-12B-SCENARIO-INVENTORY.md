# Stage 12B — Tier-1 Diagnostic Scenario Inventory

**Baseline HEAD:** `f2065a6e2a4119fdc85e46c37deca0b03d5ef075`  
**Total Scenarios:** `10` | **Decision Nodes:** `21` | **Terminal Nodes:** `31` | **Branches:** `42` | **Cross-Stage Refs:** `77` | **Stage 12 Line Ranges Verified:** `76`

| Scenario ID | Title | Root Node | Decision | Terminal | Branches | Key Components | Limitations |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `diag-exec-stuck-queued` | 1. Grid Execution Remains Stuck in QUEUED | `q-cp-health` | 3 | 4 | 6 | `ExecutionDispatchService`, `GridAssignmentController`, `WorkerLifecycleManager` | Local execution uses in-process `ExecutionService`, not `execution_dispatch_queue`. |
| `diag-worker-online-no-work` | 2. Worker Online or Running But Not Receiving Work | `w-handshake` | 2 | 3 | 4 | `GridHandshakeController`, `GridBootstrapAuthenticationFilter`, `WorkerControlPlaneClient` | Token values are never logged or printed in commands. |
| `diag-exec-stuck-running-fenced` | 3. Execution Stuck in RUNNING or Rejected by Fencing | `r-heartbeat` | 2 | 3 | 4 | `ExecutionDispatchService`, `GridExecutionRecoveryService`, `GlobalExceptionHandler`, `RemoteExecutionRunner` | Not every stuck `RUNNING` execution is fencing-related; browser hangs also keep state `RUNNING` until recovery sweeps. |
| `diag-pw-browser-launch-locator` | 4. Playwright Browser Launch or Locator Failure | `pw-phase` | 2 | 3 | 4 | `BrowserSessionContext`, `RemoteExecutionRunner`, `Dockerfile.worker` | Target web app reachability from `worker-egress-net` is runtime-dependent. |
| `diag-infra-nginx-502-504` | 5. Nginx Returns 502 Bad Gateway or 504 Gateway Timeout | `nx-code` | 2 | 3 | 4 | `openautomate-nginx`, `openautomate-control-plane`, `frontend-net` | External host firewall/LB rules outside Docker are host-specific. |
| `diag-db-startup-flyway-hibernate` | 6. Backend Fails Startup Due to PostgreSQL, Flyway, or Hibernate | `db-conn` | 2 | 3 | 4 | `openautomate-postgres`, `Flyway`, `Hibernate` | Forward-only Flyway migrations; rollback does not undo DDL (`F10A-03`). |
| `diag-redis-state-cache` | 7. Redis Connectivity, Memory Pressure, or State Divergence | `rd-instance` | 2 | 3 | 4 | `RedisDualInstanceConfiguration`, `openautomate-redis-cache`, `openautomate-redis-state` | PostgreSQL—not Redis—is authoritative for execution state. |
| `diag-msg-rabbitmq-outbox-dlq` | 8. RabbitMQ Outbox Relay, Backlog, or DLQ Accumulation | `mq-enabled` | 2 | 3 | 4 | `OutboxRelayService`, `ControlPlaneInboxConsumer`, `openautomate-rabbitmq` | Local execution & Worker HTTP polling do not use RabbitMQ for job dispatch. |
| `diag-fe-websocket-stale-ui` | 9. Frontend WebSocket Disconnects or Stale Execution UI | `fe-ws-upgrade` | 2 | 3 | 4 | `WebSocketConfig`, `WebSocketOriginPolicy`, `StompSecurityChannelInterceptor`, `ExecutionPubSubBridge` | WebSocket disconnects affect live UI only; backend execution continues in PostgreSQL. |
| `diag-sec-auth-csrf-401-403` | 10. Authentication, CSRF, or Authorization 401 / 403 Failure | `sec-status` | 2 | 3 | 4 | `SecurityConfig`, `BrowserCookiePolicy`, `AuthContext`, `client.ts` | Never log or inspect raw JWT cookies or XSRF tokens. |
