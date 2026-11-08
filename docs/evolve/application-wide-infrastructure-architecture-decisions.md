# OpenAutomate — Application-Wide Infrastructure Architecture Decisions
## Formal Architecture Decision Records (ADRs) (Revision 3.4)

> **Document Version**: 3.4.0 (Authoritative Master Specification)  
> **Status**: PROPOSED TECHNICAL DESIGN (PENDING EXECUTIVE APPROVAL)  
> **Scope**: Foundational Architectural Decision Records for PostgreSQL 18, RabbitMQ, Redis, Zero-Inbound-Port Workers, and Grafana Telemetry Stack  
> **Target Infrastructure**: PostgreSQL 18, RabbitMQ 3.13+, Redis 7.2+, Grafana, Prometheus, Loki, Tempo, Alloy, Alertmanager  
> **Author**: OpenAutomate Core Architecture Group  
> **Date**: November 2026

---

## Index of Architecture Decision Records

| ADR # | Decision Topic | Status | Impact Area |
| :--- | :--- | :--- | :--- |
| **ADR-01** | PostgreSQL 18 as Authoritative System of Record & Quota Authority | Adopted | Data Persistence, Auditability, ACID Guarantees, Quota Safety |
| **ADR-02** | RabbitMQ 3.13+ as Primary Messaging & Task Dispatch Engine | Adopted | Asynchronous Processing, Dispatch Latency, Worker Decoupling |
| **ADR-03** | Redis 7.2+ Multi-Tier Cache & Ephemeral State Architecture | Adopted | Ephemeral Sessions, Liveness, UI Telemetry Fan-Out |
| **ADR-04** | Transactional Outbox Pattern with Publisher Confirms | Adopted | Dual-Write Prevention, Message Durability, At-Least-Once Delivery |
| **ADR-05** | Idempotent Message Consumers via Atomic Inbox Deduplication | Adopted | At-Least-Once Delivery Safety, Telemetry Deduplication |
| **ADR-06** | Pure Outbound AMQP Worker Communication with Zero Inbound Ports | Adopted (Rev 3.2) | Worker Network Isolation, Security Boundaries, Push OTLP |
| **ADR-07** | Shared-Session Worker Affinity via Incarnation-Bound Queues | Adopted (Rev 3.2) | In-Memory BrowserContext Pinning, Incarnation Fencing |
| **ADR-08** | Graceful Cache-Bypass Degraded Mode on Redis Failure | Adopted | High Availability, Fault Tolerance |
| **ADR-09** | Clean-Start Database Schema Redesign without Legacy Debt | Adopted | Relational Normalization, Schema Simplicity |
| **ADR-10** | Multi-Service Containerized Deployment Architecture (15 Containers) | Adopted | Docker Compose, Single-VM & Multi-VM Topologies |
| **ADR-11** | Dependency-Aware 25-Stage Jenkins CI/CD Pipeline | Adopted | Automated Testing, Staged Rollout, Telemetry Health Gates |
| **ADR-12** | Application-Wide Asynchronous Processing Model | Adopted | Non-Blocking UI, Decoupled Background Git & Reports |
| **ADR-13** | Worker Authentication, Incarnation Fencing & Tokens | Adopted | Zombie Worker Protection, Secure Credential Delivery |
| **ADR-14** | Hybrid Clustered Scheduler (PostgreSQL + Redis + RabbitMQ) | Adopted | Distributed Schedule Triggering, Zero Misfires |
| **ADR-15** | Grafana as Primary Observability & Visualization Platform | Adopted | Unified Dashboards, Log Exploration, Trace Correlation |
| **ADR-16** | Prometheus for Time-Series Metrics Collection | Adopted | Metric Scraping, Alert Rule Evaluation, TSDB Storage |
| **ADR-17** | Grafana Loki for Low-Cardinality Label Centralized Logging | Adopted (Rev 3.2) | Stream Cardinality Safety, Parsed JSON Structured Metadata |
| **ADR-18** | Grafana Tempo for Distributed Tracing (TraceQL & SpanMetrics) | Adopted (Rev 3.2) | Block-Storage Trace ID Lookups, TraceQL Filtering, OTLP |
| **ADR-19** | Grafana Alloy as Unified Telemetry Collection Daemon | Adopted | Docker Container Scraping, OTel Collector, Log Pushing |
| **ADR-20** | Alertmanager for Deduplicated Alert Routing & Silencing | Adopted | Alert Deduplication, Webhook Integration, Notification Matrix |
| **ADR-21** | Centralized Worker Logging via Container Stdout & Alloy | Adopted | Elimination of Worker Blind Spots, Structured Log4j 2 JSON |
| **ADR-22** | Admin Log Explorer Integration with Loki & LogQL | Adopted | Deprecation of In-Memory Regex Scans, High-Speed Log Search |
| **ADR-23** | Reconciled RabbitMQ Memory & Disk Resource Governance | Adopted (Rev 3.2) | 1024MB Container Limit, 614MB Watermark, 491MB Early Warning |
| **ADR-24** | Dedicated Controlled DLQ Consumer with AES-256-GCM Encryption | Adopted (Rev 3.2) | Sequential AMQP Consume, Payload Encryption, Outbox Replay |
| **ADR-25** | Redis Multi-Tier Eviction & Session Checkpoint Durability | Adopted (Rev 3.2) | Volatile Cache Separation, Write-Through Session Checkpoints |
| **ADR-26** | Secure Host Operations Agent for Container Lifecycle Governance | Adopted (Rev 3.2) | Prohibition of Docker Socket in Control Plane, Allowlist |
| **ADR-27** | Observability Storage Retention & Resource Budgets | Adopted | 15-Day Metric/Trace Window, 7-Day Worker Logs, 200GB NVMe |
| **ADR-28** | Decoupled 2-Phase Cancellation State Machine with Fencing | Adopted (Rev 3.2) | CANCELLATION_REQUESTED -> CANCELLED, Exact-Once Quota Release |
| **ADR-29** | Prohibition of Indiscriminate Execution Queue Purging | Adopted (Rev 3.2) | Data Integrity, Prevention of Orphaned QUEUED Executions |
| **ADR-30** | Platform-Level `DEV_ADMIN` Role & Single-Active Database Invariant | Adopted (Rev 3.3) | Technical Platform Ownership, PostgreSQL Partial Unique Index |
| **ADR-31** | Atomic DEV_ADMIN Ownership Transfer & Host CLI Emergency Recovery | Adopted (Rev 3.3) | Row-Level Locking, Instant Session Revocation, Disaster Recovery |
| **ADR-32** | Restricting 5 Administrative Consoles to DEV_ADMIN & Default-Deny Policy | Adopted (Rev 3.3) | Defense-in-Depth, Principle of Least Privilege, Route & API Guards |
| **ADR-33** | Canonical 16-Container Topology & AlmaLinux 10 Production Cutover | Adopted (Rev 3.3) | Edge Proxy, Zero-Inbound Workers, Dependency-Aware Orchestration |
| **ADR-34** | Single-Instance Redis `noeviction` with TTL Passive Expiration | Adopted (Rev 3.3) | Session Buffer Protection, Fail-Fast Boundary, Graceful Degradation |
| **ADR-35** | Cursor-Based Snapshot Replay for Lossy Redis Pub/Sub Recovery | Adopted (Rev 3.3) | Real-Time UI Resilience, Out-of-Order Defense, Zero Event Loss |
| **ADR-36** | Mandatory First-User DEV_ADMIN Bootstrap & Atomic Race Defense | Adopted (Rev 3.4) | Platform Bootstrap State, Race-Safe Registration, Token Invalidation |
| **ADR-37** | Durable PostgreSQL Session Revocation Epochs for RBAC Invalidation | Adopted (Rev 3.4) | User Revocation Epochs, Multi-Node Safety, Anti-Stale Token Gate |
| **ADR-38** | Canonical Entity-to-Table Naming & Global Lock Ordering Verification | Adopted (Rev 3.4) | DDL Consistency, JPA Alignment, Deadlock Elimination |
| **ADR-30** | Durable PostgreSQL Incident Lifecycle Management | Adopted (Rev 3.2) | Separation of Alertmanager Silences from Durable Audit Records |
| **ADR-31** | High-Frequency Browser Event Coalescing over OTLP | Adopted (Rev 3.2) | Broker Load Protection, 250ms Telemetry Frame Batching |

---

### Detailed Architecture Decision Records (Revision 3.4 Selected Highlights)

#### ADR-06: Pure Outbound AMQP Worker Communication with Zero Inbound Ports
- **Context**: In Revision 3.1, workers were assigned an inbound HTTP listener on port `8081` (`/actuator/prometheus`). This violated the fundamental security rule that workers must expose zero inbound attack surface.
- **Decision**: Excised the inbound HTTP server completely (`spring.main.web-application-type=none`). Workers export metrics outbound via OTLP/gRPC to Grafana Alloy port `4317`. Workers export traces outbound via OTLP/gRPC to Grafana Alloy. Logs are written to stdout.
- **Consequences**: Workers maintain **zero listening ports**; network isolation is 100% preserved.

#### ADR-17: Grafana Loki for Low-Cardinality Label Centralized Logging
- **Context**: Revision 3.1 suggested indexing high-cardinality fields (`execution_id`, `trace_id`, `worker_incarnation_id`) as Loki stream labels, which causes index stream explosion and high memory consumption.
- **Decision**: Index **strictly low-cardinality labels** (`service_name`, `environment`, `severity`, `browser_engine`, `host_name`, `container_name`). All execution and trace identifiers are treated as structured metadata or parsed JSON payload fields, queried via LogQL JSON expressions (`| json | execution_id = "..."`).
- **Consequences**: Low memory consumption in Loki; index stability; fast query execution without stream explosion.

#### ADR-23: Reconciled RabbitMQ Memory & Disk Resource Governance
- **Context**: Revision 3.1 contained contradictory memory thresholds (1024MB container limit, 60% relative watermark, 60% warning, 75% critical).
- **Decision**: Reconciled the thresholds:
  1. Container limit: `1024 MB` (Docker cgroups v2).
  2. Erlang VM memory watermark: `0.60` relative = **614 MB**. At 614MB, RabbitMQ blocks publishers.
  3. Early Warning Alert (`RabbitMQMemoryWarning`): Triggers at **491 MB** (80% of watermark / 48% of container limit) to allow remediation *before* publishers are blocked.
  4. Critical Alert (`RabbitMQMemoryAlarm`): Triggers immediately when `rabbitmq_alarms{resource="memory"} == 1` (at 614 MB).
  5. Disk limit: `5 GB` free space limit on persistent volume. Warning alert at 7.5 GB free.
- **Consequences**: Clear, non-contradictory alerting hierarchy; prevents unexpected publisher freezes.

#### ADR-24: Dedicated Controlled DLQ Consumer with AES-256-GCM Encryption
- **Context**: Revision 3.1 improperly assumed the RabbitMQ Management API `get` endpoint could fetch messages by ID, and stored plaintext payloads on disk.
- **Decision**: Implemented a dedicated background DLQ Consumer Service that consumes sequentially from `openautomate.dlq` on demand. Payloads written to `/artifacts/dlq/` are encrypted with AES-256-GCM using generated UUID paths (`{random_uuid}.enc`). Replay operations insert authorized messages into PostgreSQL `transactional_outbox`.
- **Consequences**: Safe, auditable dead-letter message inspection and replay without path traversal or plaintext data leakage.

#### ADR-25: Redis Multi-Tier Eviction & Session Checkpoint Durability
- **Context**: Revision 3.1 erroneously claimed keys with TTLs could not be evicted under `volatile-lru`.
- **Decision**: Segmented Redis data into tiers:
  1. Query caches: volatile with short TTLs (safe to evict).
  2. Web Spy & Web Recorder sessions: persistent keys with write-through checkpoints to PostgreSQL on step addition and pause.
  3. Worker liveness: volatile with PostgreSQL heartbeat fallback.
  4. Concurrency quotas: volatile hints with authoritative PostgreSQL locks (`SELECT ... FOR UPDATE`).
- **Consequences**: Active test recording sessions cannot be lost under cache memory pressure.

#### ADR-26: Secure Host Operations Agent for Container Lifecycle Governance
- **Context**: Mounting `/var/run/docker.sock` into the Control Plane allows arbitrary container execution and host compromise.
- **Decision**: Prohibited mounting Docker socket in Control Plane. Deployed a locked-down `openautomate-host-ops-agent` on the host, communicating over a protected Unix domain socket with a strict regex allowlist (`^openautomate-worker-(chromium|firefox|webkit)-\d{2}$`).
- **Consequences**: Control Plane can restart worker containers safely without having root access to the host Docker daemon.

#### ADR-28: Decoupled 2-Phase Cancellation State Machine with Fencing
- **Context**: Race conditions occur when a user cancels an execution while a worker is completing the final step.
- **Decision**: Implemented a 2-phase lifecycle: `RUNNING` -> `CANCELLATION_REQUESTED` -> `CANCELLED`. Monotonic generation tokens fence delayed callbacks; capacity quotas are released strictly once upon entering terminal state.
- **Consequences**: Zero double-release quota corruption; predictable cancellation behavior.

#### ADR-29: Prohibition of Indiscriminate Execution Queue Purging
- **Context**: Revision 3.1 contained contradictory references to emergency queue purging.
- **Decision**: Indiscriminate purging of execution dispatch, cancellation, and scheduler queues is strictly prohibited in the UI. Purging leaves PostgreSQL executions in an orphaned `QUEUED` state. Dead-letter queues allow only controlled archival, replay, and discard.
- **Consequences**: Relational integrity and capacity quotas cannot be corrupted by accidental queue flushes.

#### ADR-30: Durable PostgreSQL Incident Lifecycle Management
- **Context**: Alertmanager silences are ephemeral and do not represent durable administrative incident resolution.
- **Decision**: Delineated boundaries: Alertmanager handles alert routing and temporary muting; OpenAutomate owns durable incident records, acknowledgment, and post-mortem audit trails in PostgreSQL `infrastructure_incidents`.
- **Consequences**: Full compliance audit trails; incident history survives Alertmanager container restarts.


---

## ADR-30: Platform-Level DEV_ADMIN Role & Database-Level Single-Active Invariant

### Context
Milestone 11 and Revision 3.4 relied on `ROLE_ADMIN` for all administrative and operational activities. However, business administrators managing test cases should not possess access to low-level infrastructure diagnostics, container drains, Loki stream queries, or AMQP queues. Furthermore, there must be exactly one authoritative technical owner of the deployment at any time.

### Decision
1. Introduce platform role `ROLE_DEV_ADMIN`.
2. Enforce exactly one active `DEV_ADMIN` account at the database engine level via PostgreSQL partial unique index:
   ```sql
   CREATE UNIQUE INDEX uk_single_active_dev_admin ON user_platform_roles (role) WHERE role = 'ROLE_DEV_ADMIN';
   ```
3. Ordinary `ADMIN` users can never assign, promote, or alter `ROLE_DEV_ADMIN`.

### Consequences
- **Positive**: Absolute mathematical guarantee against multiple concurrent developer administrators; strict role separation.
- **Negative**: Ownership transfer requires dedicated transactional APIs and authentication verification.

---

## ADR-31: Atomic DEV_ADMIN Ownership Transfer & Host CLI Emergency Recovery

### Context
Reassigning technical ownership cannot use ordinary role mutation APIs without risking TOCTOU races or orphaned states.

### Decision
1. Ownership transfer is executed in a single atomic transaction with `SELECT ... FOR UPDATE` locks on both rows.
2. The former `DEV_ADMIN` is demoted to `ROLE_ADMIN`; target user is elevated to `ROLE_DEV_ADMIN`.
3. Active sessions for both users are immediately evicted in Redis via `auth:revoked_sessions`.
4. Disaster recovery (e.g. employee offboarding without password) is restricted to a host-only root CLI utility (`openautomate-admin cli dev-admin recover`), completely inaccessible from the web UI.

---

## ADR-32: Restricting 5 Administrative Consoles to DEV_ADMIN & Default-Deny Policy

### Context
Allowing standard `ADMIN` users to access worker daemons, raw Loki logs, or queue internals introduces severe operational hazards.

### Decision
1. Strictly restrict 5 consoles to `ROLE_DEV_ADMIN`:
   - Grid Workers (`/admin/grid/workers`)
   - Dispatch Queue (`/admin/grid/dispatch`)
   - Application Log Explorer (`/admin/logs`)
   - Workspace Maintenance (`/admin/workspace`)
   - System Health & Metrics (`/admin/system/health`)
2. Enforce across UI navigation, React route guards, and backend `@PreAuthorize("hasRole('DEV_ADMIN')")`.
3. Future Dashboard Policy: Default-allow for `DEV_ADMIN`, default-deny for `ADMIN`.

---

## ADR-33: Canonical 16-Container Topology & AlmaLinux 10 Production Cutover

### Context
Container inventory counts varied between 13 and 17 across earlier drafts. The production target is AlmaLinux 10 with host Nginx and PostgreSQL 18.

### Decision
1. Establish a canonical 16-container inventory in Docker Compose: Postgres 18, RabbitMQ 3.13, Redis 7.2, Control Plane, 3 Workers, Grafana, Prometheus, Loki, Tempo, Alloy, Alertmanager, cAdvisor, Node Exporter, and Postgres Exporter.
2. Host Nginx retained for edge TLS termination; Tomcat 10 retired; zero-inbound ports on workers.
3. Cutover preserves the old PostgreSQL data directory until validation gates pass completely.

---

## ADR-34: Single-Instance Redis `noeviction` with TTL Passive Expiration

### Context
Redis `maxmemory-policy` is an instance-wide setting. Running multiple Redis containers on a 16GB host adds unnecessary memory overhead.

### Decision
Configure the single Redis instance with `maxmemory 384mb` and `maxmemory-policy noeviction`. Volatile query cache keys use explicit TTLs (reclaimed passively and via active sampling). All Web Spy & Web Recorder sessions use synchronous write-through checkpoints to PostgreSQL.

---

## ADR-35: Cursor-Based Snapshot Replay for Lossy Redis Pub/Sub Recovery

### Context
Redis Pub/Sub is fire-and-forget. Network disconnects between UI and Control Plane cause missed step results.

### Decision
The React UI tracks `highestSeenStepIndex`. Reconnecting clients send their cursor; the Control Plane snapshots and replays missing steps from PostgreSQL before streaming live events.


---

## ADR-36: Mandatory First-User DEV_ADMIN Bootstrap & Atomic Race Defense

### Context
In initial deployments, establishing the technical platform owner must be automatic for the first registrant while preventing race conditions, unauthorized takeovers on public interfaces, or accidental reopening of bootstrap mode.

### Decision
1. Introduce singleton table `platform_bootstrap_state` in PostgreSQL.
2. The initial registration endpoint `POST /api/v1/auth/bootstrap-dev-admin` locks `platform_bootstrap_state` row `FOR UPDATE`, verifies `is_bootstrapped == FALSE` and constant-time compares the deployment bootstrap token.
3. Atomically inserts the user into `users` and assigns `ROLE_DEV_ADMIN` in `user_platform_roles` in the same transaction.
4. Marks `is_bootstrapped = TRUE` permanently. Subsequent calls return `410 Gone`.

### Consequences
- **Positive**: First registered user automatically becomes DEV_ADMIN with zero manual database tampering. Concurrent registration races are fully serialized by row locks.
- **Negative**: Initial setup requires access to the deployment-generated bootstrap token.

---

## ADR-37: Durable PostgreSQL Session Revocation Epochs for RBAC Invalidation

### Context
Redis Pub/Sub is fire-and-forget; if a cluster node or network blip drops a session invalidation broadcast, a demoted former DEV_ADMIN could continue calling developer APIs.

### Decision
1. Add `session_revocation_epoch BIGINT NOT NULL DEFAULT 1` to `users`.
2. Every session captures `authenticated_epoch`.
3. Ownership transfer or password reset increments `session_revocation_epoch` in PostgreSQL.
4. `AccountStatusFilter` on every node evaluates the session epoch against Redis cache (fallback to PostgreSQL). Sessions with `authenticated_epoch < current_epoch` are immediately rejected with 401.

### Consequences
- **Positive**: Complete multi-replica consistency; zero vulnerability to missed Pub/Sub events.

---

## ADR-38: Canonical Entity-to-Table Naming & Global Lock Ordering Verification

### Context
Prior drafts used conflicting names (`test_executions` vs `executions`, `worker_nodes` vs `execution_workers`).

### Decision
1. Standardize on canonical names: `executions`, `step_execution_results`, `execution_worker_assignments`, `execution_workers`, `suite_executions`, `suite_test_case_executions`, `concurrency_reservations`.
2. Strictly enforce global row-lock acquisition order: `users` -> `projects` -> `quotas` -> `suites` -> `suite_executions` -> `executions` -> `execution_worker_assignments` -> `concurrency_reservations` -> `execution_workers` -> `scheduler_leases`.
