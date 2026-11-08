# OpenAutomate — Application-Wide Infrastructure Architecture Decisions
## Formal Architecture Decision Records (ADRs) (Revision 3.2)

> **Document Version**: 3.2.0 (Authoritative Master Specification)  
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
| **ADR-30** | Durable PostgreSQL Incident Lifecycle Management | Adopted (Rev 3.2) | Separation of Alertmanager Silences from Durable Audit Records |
| **ADR-31** | High-Frequency Browser Event Coalescing over OTLP | Adopted (Rev 3.2) | Broker Load Protection, 250ms Telemetry Frame Batching |

---

### Detailed Architecture Decision Records (Revision 3.2 Selected Highlights)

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
