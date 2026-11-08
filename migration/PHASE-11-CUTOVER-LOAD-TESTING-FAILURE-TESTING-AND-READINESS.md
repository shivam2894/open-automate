# OpenAutomate — Phase 11: Cutover, Load Testing, Failure Testing & Readiness

> **Document Status**: Canonical Architecture Specification  
> **Target Baseline**: Java 21 LTS | Spring Boot 3.4.1+ GA | PostgreSQL 18.3 | RabbitMQ 3.13+ | Redis 7.2+ | Playwright 1.48+  
> **Deployment Target**: AlmaLinux 10 Host VM (`egov-oam.pune.cdac.in`) | Root Storage `/data/open-automate/`  
> **Execution Mode**: STRICT DESIGN-ONLY — Awaiting Phase Authorization  

---

## 1. Executive Summary & Cutover Governance

Phase 11 establishes the definitive operational protocols for cutting over OpenAutomate from the legacy AlmaLinux Tomcat 10 deployment to the unified 16-container Docker Compose architecture. It details the step-by-step cutover runbook, the tested rollback procedure, host sizing and container resource allocation models, rigorous high-concurrency load testing plans, chaos/failure injection matrices, and the final implementation authorization checklist.

---

## 2. Production Cutover Runbook

The cutover follows a strictly ordered 7-stage sequence designed for execution during an authorized maintenance window:

```
┌─────────────────┐     ┌─────────────────┐     ┌─────────────────┐     ┌─────────────────┐
│ Stage 1: Pre-   │ ──> │ Stage 2: Maint. │ ──> │ Stage 3: Legacy │ ──> │ Stage 4: State  │
│ Cutover Staging │     │ Window & Drain  │     │ Service Stop    │     │ Backup & Hash   │
└─────────────────┘     └─────────────────┘     └─────────────────┘     └─────────────────┘
                                                                                 │
┌─────────────────┐     ┌─────────────────┐     ┌─────────────────┐              │
│ Stage 7: DNS    │ <── │ Stage 6: Smoke  │ <── │ Stage 5: Docker │ <────────────┘
│ & Traffic Open  │     │ Test & Bootstrap│     │ Compose Launch  │
└─────────────────┘     └─────────────────┘     └─────────────────┘
```

### Stage 1: Pre-Cutover Staging (T - 24 Hours)
1. Verify directory tree permissions on AlmaLinux host:
   ```bash
   mkdir -p /data/open-automate/{postgres/data,rabbitmq/data,redis-state,projects,artifacts,prometheus/tsdb,grafana/data,loki/chunks,tempo/wal,alertmanager/data,nginx/conf.d,nginx/certs,backups}
   chown -R 10001:10001 /data/open-automate/{projects,artifacts,loki,tempo}
   chown -R 70:70 /data/open-automate/postgres
   chown -R 999:999 /data/open-automate/{rabbitmq,redis-state}
   chown -R 65534:65534 /data/open-automate/{prometheus,alertmanager}
   chown -R 472:472 /data/open-automate/grafana
   ```
2. Pre-pull all container images to eliminate network latency during the cutover window:
   ```bash
   docker compose -f /data/open-automate/docker-compose.yml pull
   ```
3. Stage production `.env.production` file with mode `0600` owned by `root:root`.

### Stage 2: Maintenance Window & Active Execution Drain (T - 0:30)
1. Route external ingress to the maintenance landing page:
   ```bash
   cp /data/open-automate/nginx/conf.d/maintenance.conf /etc/nginx/conf.d/default.conf
   nginx -s reload
   ```
2. Put legacy runner into drain mode: wait for active test executions to finish (maximum timeout: 15 minutes). Forcibly terminate non-responsive sessions.

### Stage 3: Legacy Service Shutdown (T - 0:15)
1. Stop legacy application and standalone services:
   ```bash
   systemctl stop tomcat
   systemctl disable tomcat
   ```
2. Kill any lingering unmanaged browser processes:
   ```bash
   pkill -f "playwright" || true
   pkill -f "chromium" || true
   ```

### Stage 4: Durable State Backup & Hash Verification (T - 0:10)
1. Take full consistent PostgreSQL dump:
   ```bash
   pg_dump -U postgres -d openautomate -Fc -f /data/open-automate/backups/pre-cutover-$(date +%Y%m%d%H%M).dump
   sha256sum /data/open-automate/backups/pre-cutover-*.dump > /data/open-automate/backups/pre-cutover.sha256
   ```
2. Backup existing Git project repositories and test artifacts:
   ```bash
   tar -czf /data/open-automate/backups/projects-backup.tar.gz /data/open-automate/projects/
   ```

### Stage 5: Docker Compose Stack Launch & Migration Execution (T - 0:00)
1. Launch stateful backing datastores:
   ```bash
   docker compose -f /data/open-automate/docker-compose.yml up -d openautomate-postgres openautomate-rabbitmq openautomate-redis-state openautomate-redis-cache
   ```
2. Await healthy datastore status:
   ```bash
   docker compose ps --filter "health=healthy"
   ```
3. Launch Control Plane container to apply Flyway `V1` consolidated migration:
   ```bash
   docker compose up -d openautomate-control-plane
   docker compose logs -f openautomate-control-plane | grep -E "Flyway Community Edition|Migration V1__baseline.sql"
   ```
4. Launch Workers, Observability components, and Exporters:
   ```bash
   docker compose up -d openautomate-worker-1 openautomate-worker-2 openautomate-worker-3
   docker compose up -d openautomate-alloy openautomate-prometheus openautomate-loki openautomate-tempo openautomate-grafana openautomate-alertmanager openautomate-postgres-exporter
   ```

### Stage 6: Post-Launch Validation, Bootstrap & Smoke Testing (T + 0:15)
1. Check Actuator health endpoint:
   ```bash
   curl -sf http://localhost:8080/actuator/health/readiness | jq .
   ```
2. DEV_ADMIN Bootstrap Verification:
   - Check logs for initial bootstrap token or query `platform_bootstrap_state`:
     ```sql
     SELECT is_bootstrapped FROM platform_bootstrap_state WHERE id = 1;
     ```
   - Complete first-user registration via `POST /api/v1/auth/bootstrap-first-admin` using `BOOTSTRAP_DEV_ADMIN_TOKEN`.
3. Worker Grid Verification:
   - Inspect registered worker nodes in Redis state and Control Plane:
     ```bash
     curl -sf http://localhost:8080/api/v1/admin/workers | jq .
     ```
4. Execute End-to-End Smoke Test Suite:
   - Trigger automated smoke test suite through worker grid. Verify Playwright execution, screenshot generation, artifact streaming, and PostgreSQL execution record completion.

### Stage 7: Traffic Switch & Maintenance Release (T + 0:30)
1. Switch Nginx configuration back to production routing:
   ```bash
   docker compose up -d --force-recreate openautomate-nginx
   ```
2. Verify frontend SPA login page renders at `https://egov-oam.pune.cdac.in`. Maintenance window closed.

---

## 3. Tested Rollback Runbook

If any critical acceptance criteria fail during cutover (e.g., database migration error, worker communication timeout, unresolvable health check failure):

```bash
#!/usr/bin/env bash
set -e
echo "=== INITIATING IMMEDIATE ROLLBACK TO TOMCAT STACK ==="

# 1. Stop all container services
docker compose -f /data/open-automate/docker-compose.yml down -v

# 2. Restore PostgreSQL state if schema was altered
dropdb -U postgres openautomate || true
createdb -U postgres openautomate
pg_restore -U postgres -d openautomate /data/open-automate/backups/pre-cutover-*.dump

# 3. Restore projects and artifacts filesystem
rm -rf /data/open-automate/projects/*
tar -xzf /data/open-automate/backups/projects-backup.tar.gz -C /

# 4. Re-enable and start native Tomcat 10 service
systemctl enable tomcat
systemctl start tomcat

# 5. Restore legacy Nginx routing
cp /etc/nginx/conf.d/openautomate-legacy.conf.bak /etc/nginx/conf.d/default.conf
nginx -s reload

echo "=== ROLLBACK COMPLETE — LEGACY TOMCAT RUNTIME RESTORED ==="
```

---

## 4. Hardware Sizing & Container Resource Allocation Model

### Host VM Specifications (AlmaLinux 10 Target VM)
- **CPU**: 16 vCPUs (x86_64).
- **RAM**: 64 GB DDR4/DDR5 ECC.
- **Disk**: 1 TB NVMe SSD (PCIe Gen4) mounted at `/data`.
- **Network**: 10 Gbps virtual interface.

### Container Resource Budgeting Ledger

| Container Service | Reserved CPU | CPU Limit | Reserved RAM | RAM Limit | Primary Storage Footprint |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `openautomate-nginx` | 0.25 | 1.0 | 128 MB | 512 MB | Ephemeral / Static dist |
| `openautomate-control-plane` | 1.0 | 4.0 | 2048 MB | 4096 MB | Projects & Artifact mounts |
| `openautomate-worker-1` | 1.0 | 3.0 | 2048 MB | 4096 MB | 2 GB tmpfs (`/dev/shm`) |
| `openautomate-worker-2` | 1.0 | 3.0 | 2048 MB | 4096 MB | 2 GB tmpfs (`/dev/shm`) |
| `openautomate-worker-3` | 1.0 | 3.0 | 2048 MB | 4096 MB | 2 GB tmpfs (`/dev/shm`) |
| `openautomate-postgres` | 1.0 | 2.0 | 2048 MB | 4096 MB | `/data/.../postgres` (100 GB) |
| `openautomate-rabbitmq` | 0.5 | 2.0 | 1024 MB | 2048 MB | `/data/.../rabbitmq` (20 GB) |
| `openautomate-redis-cache` | 0.25 | 1.0 | 512 MB | 1280 MB | Memory only (`allkeys-lru`) |
| `openautomate-redis-state` | 0.5 | 1.0 | 1024 MB | 2560 MB | `/data/.../redis-state` (10 GB) |
| `openautomate-prometheus` | 0.5 | 1.5 | 1024 MB | 2048 MB | `/data/.../prometheus` (50 GB) |
| `openautomate-grafana` | 0.25 | 1.0 | 256 MB | 1024 MB | `/data/.../grafana` (5 GB) |
| `openautomate-loki` | 0.5 | 1.0 | 512 MB | 1536 MB | `/data/.../loki` (100 GB) |
| `openautomate-tempo` | 0.5 | 1.0 | 512 MB | 1536 MB | `/data/.../tempo` (50 GB) |
| `openautomate-alloy` | 0.25 | 1.0 | 256 MB | 1024 MB | Ephemeral buffer |
| `openautomate-alertmanager` | 0.1 | 0.5 | 64 MB | 512 MB | `/data/.../alertmanager` (2 GB) |
| `openautomate-postgres-exporter`| 0.05 | 0.5 | 32 MB | 256 MB | Ephemeral |
| **Total Allocation** | **7.65 Cores**| **25.5 Cores (Burst)**| **13.5 GB** | **31.1 GB (Peak)**| **349 GB Total Storage** |

*Note: Leaves 8.35 vCPUs and ~33 GB RAM available to the host OS, buffer cache, and peak parallel Playwright worker rendering spikes.*

---

## 5. High-Concurrency Load Testing Plan

Load testing validates system stability under sustained peak workloads before opening traffic to enterprise users:

### Test Scenario Matrix
1. **Scenario A: High-Concurrency REST API Load (Control Plane)**:
   - Tool: k6 / Gatling.
   - Workload: 1,000 requests/second across `/api/v1/projects`, `/api/v1/test-cases`, and execution queries.
   - Duration: 30 minutes continuous.
   - Target KPI: P95 response time < 50ms, P99 < 150ms, 0.00% HTTP 5xx errors.
2. **Scenario B: Distributed Worker Dispatch Stress**:
   - Workload: 50 concurrent test case execution requests queued simultaneously via AMQP across 3 worker containers.
   - Target KPI: Zero dropped tasks. All 50 executions transition cleanly through `QUEUED` -> `CLAIMED` -> `RUNNING` -> `COMPLETED`. AMQP claim latency < 100ms.
3. **Scenario C: Mass Data-Driven Suite Iterations**:
   - Workload: 5 parallel test suites executing data-driven iteration sets (500 total browser test runs).
   - Target KPI: Stable worker memory (zero browser zombie leaks), `/dev/shm` usage strictly < 60%, total execution completion time within linear scaling variance (+/- 10%).
4. **Scenario D: Real-Time WebSocket Fanout**:
   - Workload: 100 concurrent frontend clients subscribed to live execution timelines via WebSocket STOMP.
   - Target KPI: Event delivery latency from Redis Pub/Sub through Control Plane to browser client < 25ms. Zero dropped frame updates.

---

## 6. Chaos & Failure Testing Matrix

| Failure Injection Scenario | Injection Mechanism | Expected System Recovery Behavior | Recovery SLO |
| :--- | :--- | :--- | :--- |
| **Worker Container Sudden Kill** | `docker kill -s 9 openautomate-worker-1` during active Playwright run | Control Plane detects missed lease heartbeat via `LeaseSweeper`. Task is marked for lease recovery. Idempotent outbox reschedules run or marks failed cleanly if non-retryable. Worker 2 and 3 continue uninterrupted. Docker restarts Worker 1. | `< 30s` |
| **RabbitMQ Temporary Drop** | `docker stop openautomate-rabbitmq` for 60 seconds | Spring AMQP and Worker daemon enter exponential backoff reconnect loop. In-flight messages hold unacknowledged in memory. When RabbitMQ resumes, connections re-establish, un-ACKed messages reprocess. Zero message loss. | `< 15s` post-restore |
| **Redis State Container Crash** | `docker kill openautomate-redis-state` | Control Plane immediately falls back to direct PostgreSQL queries for rate limits and active lease verification. Redis restarts, replays AOF log within 5 seconds, and restores state cache. | `< 5s` post-restart |
| **PostgreSQL Transient Outage** | Network blip or Postgres restart during peak load | HikariCP pool detects broken connections, blocks new transactions, and reconnects upon health restoration. Transactional Outbox ensures all uncommitted dispatch events are preserved durably. | `< 10s` post-restore |
| **Control Plane Restart** | `docker restart openautomate-control-plane` | Workers continue browser execution independently, buffering status events in local memory/RabbitMQ. When CP returns, it ingests buffered events and updates DB without aborting active runs. | Zero aborted worker runs |
| **Terminal Outbox Retry Dead-Lettering** | Mock AMQP broker returning repeated NACKs/timeouts for outbox event | After 5th failed publication attempt (`retry_count + 1 >= 5`), `OutboxRelayService` executes the Shared Durable Archival Contract: outbox row transitions to `DEAD_LETTER`, AES-256-GCM encrypted payload is written to unique claim-token path `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/<id>.<claim_token>.enc` with streaming SHA-256, `dlq_archive_records` row is inserted, and `infrastructure_incidents` is registered. Row never loops in `FAILED`. | `< 5s` post-5th failure |
| **Expired Claim Sweeper Recovery** | Inject `IN_FLIGHT` outbox row with `claim_expires_at <= clock_timestamp()` and `attempt_count = 10` | `OutboxExpiredClaimSweeper` executes 3-phase protocol: (1) atomically claims row via `FOR UPDATE SKIP LOCKED` setting unique `claim_token` and advancing lease; (2) stream-encrypts payload via AES-256-GCM to temporary file, calculates SHA-256, and atomically renames to `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/<id>.<claim_token>.enc` without holding DB locks; (3) executes conditional terminal transition on `id` + `claim_token` + `claim_owner`, asserting `ROW_COUNT == 1`, inserting `dlq_archive_records` and `infrastructure_incidents`. Zero infinite crash loops. | `< 60s` (sweeper interval) |
| **Stale Relay & Sweeper Lease Fencing** | Relay or Sweeper A claims row with token A; process stalls beyond lease expiry; Node B re-claims row with token B; Node A resumes and attempts terminal update | Node A update matches 0 rows (`claim_token` mismatch). Stale Node A's late storage write produces `<id>.<token_a>.enc`, which never collides with or overwrites Node B's `<id>.<token_b>.enc`. Unreferenced `<id>.<token_a>.enc` is pruned after 24h by orphan cleaner. Database remains completely uncorrupted. | Immediate (0 rows updated) |
| **Canonical FK Parent Pre-Locking Concurrency** | High-concurrency quota allocation across multiple threads for executions within the same suite | Transacting threads explicitly acquire `FOR KEY SHARE` parent locks in ascending canonical hierarchy order (`suite_executions` Pos 6, then `executions` Pos 7) prior to inserting `concurrency_reservations` (Pos 9). Referential integrity checks pass without conversion deadlock. Bounded retry handles rare engine-level index contention. | `< 100ms` per allocation |
| **DLQ Archival Storage Failure Recovery** | Simulate disk full or read-only filesystem during DLQ stream encryption | Storage write fails; database dead-letter CTE is NOT executed; outbox event remains in previous state (or lease expires for sweeper retry); alert `DLQArchivalFailure` triggers; payload is preserved in PostgreSQL. | Fail-safe abort |
| **Persistent Storage Orphan Cleanup** | Create unreferenced `.enc` file in `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/` older than 24h | Maintenance reconciler compares storage files against `dlq_archive_records.encrypted_payload_storage_path` and deletes unreferenced files older than 24 hours. | Scheduled maintenance run |
| **Fresh-Identity Operator DLQ Replay & Dual Audit** | `ROLE_DEV_ADMIN` executes replay from Operations Center with required reason | Service verifies record is `ARCHIVED`, reads and decrypts payload from disk path, validates SHA-256, creates NEW outbox event with fresh UUID and `event_timestamp = clock_timestamp()` (mapping to CloudEvents `time`), updates `dlq_archive_records` to `REPLAY_QUEUED` (and upon confirmed broker publication to `REPLAYED`) while preserving original evidence immutably, and appends audit events to `security_audit_events`. Consumer processes fresh event without age rejection. | `< 2s` |
| **7-Day Message Retention Horizon Rejection** | Inject AMQP message with CloudEvents `time` older than 7 days | Consumer reads canonical `time` attribute from CloudEvents envelope, detects expiration, rejects message without mutating business entities, and routes to DLQ (`MESSAGE_EXPIRED_BEYOND_RETENTION`). | Immediate rejection |
| **Slowly-Draining Queue Message Age Alerts** | Simulate message aging in congested RabbitMQ queue | Prometheus monitors `rabbitmq_queue_messages_max_age_seconds`: triggers `QueueMessageAgeWarning` at > 2 hours and `QueueMessageAgeCritical` at > 12 hours, alerting operators days before the 7-day inbox retention window is reached. | Immediate on threshold |

---

## 7. Implementation Authorization Checklist & Gate Protocol

Implementation across Phases 01 through 11 shall proceed **strictly one phase at a time**, requiring explicit verification against this master checklist:

- [ ] **Phase 01 Authorized**: Java 21 LTS runtime validated, Maven multi-module POM refactored, Spring Boot 3.4+ upgraded, all 242+ backend tests green with Virtual Threads.
- [ ] **Phase 02 Authorized**: DEV_ADMIN governance, first-user singleton bootstrap, and 5-case role transfer verified.
- [ ] **Phase 03 Authorized**: Flyway V1 33-table baseline created, Transactional Outbox/Inbox integrated, zero-defensive quota release and reconciler verified.
- [ ] **Phase 04 Authorized**: RabbitMQ Quorum Queues, CloudEvents AMQP schemas, publisher confirms, and encrypted DLQ operational.
- [ ] **Phase 05 Authorized**: Dual-instance Redis (Cache `allkeys-lru` + State `noeviction`) and WebSocket STOMP fanout operational.
- [ ] **Phase 06 Authorized**: Playwright worker daemon decoupled, generation fencing active, and zero-inbound worker security verified.
- [ ] **Phase 07 Authorized**: Prometheus, Grafana, Loki, Tempo, and Alloy observability pipeline running and scraping metrics.
- [ ] **Phase 08 Authorized**: React Operations Center deployed, DEV_ADMIN dashboard authorization enforced, DLQ management operational.
- [ ] **Phase 09 Authorized**: 16-container Docker Compose stack configured with non-root security and SELinux `:Z` volumes.
- [ ] **Phase 10 Authorized**: Jenkinsfile CI/CD pipeline passing with Testcontainers, Trivy scans, and 4 telemetry acceptance gates.
- [ ] **Phase 11 Authorized**: Cutover smoke test passed, load testing KPIs satisfied, and production traffic authorized by DEV_ADMIN.

