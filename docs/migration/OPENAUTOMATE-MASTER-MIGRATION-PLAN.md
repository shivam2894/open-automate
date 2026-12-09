# OpenAutomate — Master Infrastructure Transformation & Migration Plan
## Complete Architecture Redesign from Scratch: Java 21, Spring Boot 4.1+, Tomcat 11, RabbitMQ, Redis, PostgreSQL 18, Distributed Grid, Observability, Docker, Jenkins & DEV_ADMIN Governance

> **Plan Status**: MASTER ARCHITECTURAL SPECIFICATION (STRICT DESIGN-ONLY — PENDING PHASE-BY-PHASE IMPLEMENTATION AUTHORIZATION)  
> **Target Baseline**: OpenAutomate Platform Clean-Start Transformation  
> **Platform Runtime**: Java 21 LTS | Spring Boot 4.1.2 GA | Apache Tomcat 11.0.x | PostgreSQL 18.3 | RabbitMQ 3.13+ | Redis 7.2+ | Playwright 1.49+ | React 18 / Vite 5  
> **Observability**: Prometheus | Grafana | Loki | Tempo | Grafana Alloy / OpenTelemetry Collector | Alertmanager  
> **Infrastructure & CI/CD**: Docker & Docker Compose | Jenkins Automated Pipeline | AlmaLinux 10 Host  
> **Governance Model**: Single Technical Platform Owner (`ROLE_DEV_ADMIN`) | First-User Bootstrap | Role-Preserving Ownership Transfer  
> **Author**: OpenAutomate Architecture Group  
> **Date**: November 2026  

---

## 1. Executive Mission & Strategic Direction

This document establishes the authoritative, dependency-ordered blueprint for completely transforming the OpenAutomate platform from a hybrid, VM-hosted modular monolith into a modern, distributed, containerized, resilient, and fully observable automation engine.

### 1.1 Fundamental Architecture Reset
All previous Revision 3.x migration drafts, transitional plans, and continuation series are formally superseded and discarded as active plans. This master plan starts the migration planning exercise **from scratch**, evaluating the entire application from first principles:
1. **RabbitMQ and Redis as Foundational Infrastructure**: RabbitMQ and Redis are no longer optional future additions or execution-only components. They are foundational infrastructure for the complete application—handling messaging, asynchronous tasks, caching, ephemeral state, coordination, and real-time event streaming application-wide.
2. **PostgreSQL as Authoritative System of Record**: PostgreSQL 18 remains the sole, durable system of record for all persistent application data, relational integrity, transactional reservations, and audit ledgers. Redis and RabbitMQ never replace durable relational authority.
3. **Clean-Start Database Freedom**: The persistence model is redesigned from the foundation. No obsolete schemas, duplicate columns, transitional shims, or legacy data migrations are retained.
4. **Decoupled Distributed Execution**: Browser automation is strictly executed on standalone, containerized Playwright workers. In production, the Control Plane **never** executes browser tests locally.
5. **Rigorous DEV_ADMIN Governance**: Platform technical ownership is anchored to a single active `ROLE_DEV_ADMIN` account via transactional bootstrap, safe role-preserving transfer, and durable session revocation.

---

## 2. Canonical Phase Sequence & Dependency Graph

The transformation is structured into 12 progressive, strictly dependency-ordered phases. Implementation proceeds **one authorized phase at a time**:

```mermaid
flowchart TD
    P00["Phase 00: Current-State Assessment & Migration Foundation"]
    P01["Phase 01: Java 21, Spring Boot 4.1+ & Tomcat 11 Upgrade"]
    P02["Phase 02: Target Architecture, Security & DEV_ADMIN Governance"]
    P03["Phase 03: PostgreSQL Redesign & Durable State Foundation"]
    P04["Phase 04: RabbitMQ Application-Wide Messaging Foundation"]
    P05["Phase 05: Redis Application-Wide Integration"]
    P06["Phase 06: Distributed Worker Grid & Execution Unification"]
    P07["Phase 07: Application-Wide Observability Foundation"]
    P08["Phase 08: Admin Operations Center & DEV_ADMIN Experience"]
    P09["Phase 09: Docker & Container Deployment Architecture"]
    P10["Phase 10: Jenkins CI/CD Pipeline Automation"]
    P11["Phase 11: Cutover, Load Testing, Failure Testing & Sign-Off"]

    P00 --> P01
    P01 --> P02
    P02 --> P03
    P03 --> P04
    P03 --> P05
    P04 --> P06
    P05 --> P06
    P06 --> P07
    P07 --> P08
    P06 --> P09
    P07 --> P09
    P08 --> P09
    P09 --> P10
    P10 --> P11
```

### 2.1 Dependency Rationale
- **Phase 00 precedes all work**: Establishes the real codebase baseline, inventories every workflow, and classifies components before modifying dependencies.
- **Phase 01 precedes infrastructure implementation**: The Java 21 LTS, Spring Boot 4.1.2 GA, and Apache Tomcat 11.0.x baseline defines the compiler, runtime, virtual threads, and shared core models that subsequent phases depend upon (with AMQP, Redis, and Observability starters phased into their respective infrastructure phases).
- **Phase 02 precedes schema and services**: Platform security boundaries, DEV_ADMIN invariants, crash-safe first-user bootstrap mechanics, and emergency recovery stored procedure dictate user, role, and audit tables.
- **Phase 03 precedes messaging and workers**: PostgreSQL durable tables, single-owner deferred constraint triggers, emergency recovery stored procedure, transactional outbox, and reservation ledgers must exist before RabbitMQ publishers and workers can persist state.
- **Phases 04 & 05 precede Phase 06**: RabbitMQ exchanges/queues and Redis progress caches must be operational before execution workers can dispatch tasks and stream progress.
- **Phase 06 precedes Phase 07**: The unified worker execution pipeline defines the telemetry signals (metrics, logs, traces) that the observability stack collects.
- **Phases 07 & 08 precede Phase 09**: Observability exporters and Admin Operations Center endpoints dictate the container topology and ports configured in Docker Compose.
- **Phase 09 precedes Phase 10**: The containerized compose stack is the deployment target automated by the Jenkins pipeline.
- **Phase 10 precedes Phase 11**: Automated CI/CD and deployment gates are required to execute load testing, failure injection, and production cutover.

---

## 3. Technology Responsibilities & Architecture Principles

| Infrastructure Component | Authoritative Role & Responsibilities | Prohibited Usage & Non-Goals |
| :--- | :--- | :--- |
| **PostgreSQL 18** | Sole system of record for all durable state: users, credentials, project definitions, test cases, test suites, executions, step results, quota reservations, audit history, and outbox ledger. | Must **not** store high-frequency telemetry samples, ephemeral progress heartbeats, or real-time UI streaming buffers. |
| **RabbitMQ 3.13+** | Foundational asynchronous task dispatch, decoupled worker communication, execution cancellation, scheduler notifications, background project operations, and durable dead-lettering. | Must **not** be treated as a durable execution database. A message is a delivery vehicle, not authoritative state. |
| **Redis 7.2+** | High-speed multi-tier cache, ephemeral progress snapshots, active session locks, rate limiting, and real-time WebSocket/STOMP fan-out. | Must **not** be the sole authority for important application state, session epochs, or audit history. Redis loss must not corrupt durable state. |
| **Control Plane** | Modular monolith handling REST APIs, authentication, authorization, Git collaboration, test authoring, suite orchestration, outbox relay, and administrative governance. | Must **never** execute Playwright browser automation locally in production. |
| **Execution Workers** | Outbound-only, standalone Playwright browser runners executing Chromium, Firefox, and WebKit test cases. | Must **not** expose inbound HTTP ports, must **not** access PostgreSQL directly, and do **not** own authoritative execution state. |
| **Observability Stack** | Centralized Prometheus metrics, Loki structured logs, Tempo distributed traces, Alloy/OTel collectors, and Alertmanager incident routing. | Must **not** replace application-native operational workflows or require inbound worker scraping ports. |

---

## 4. Application-Wide Infrastructure Integration Summary

### 4.1 RabbitMQ Application-Wide Scope
RabbitMQ is deployed as the asynchronous backbone across 6 core functional domains:
1. **Execution Dispatch & Worker Grid**: Dedicated queues per browser engine (`execution.dispatch.chromium`, `firefox`, `webkit`), task acknowledgement, capacity-aware worker consumption.
2. **Execution Telemetry & Lifecycle Events**: Topic exchange broadcasting `worker.registered`, `worker.heartbeat`, `execution.started`, `execution.progress`, `execution.completed`, `execution.failed`.
3. **Cancellation & Fencing Control**: Dedicated control exchange fanning out cancellation frames (`execution.cancel.*`) and incarnation fencing signals directly to active workers.
4. **Scheduler Triggers**: Scheduled cron suite triggers published as asynchronous dispatch events, decoupling cron evaluation from execution dispatch.
5. **Long-Running Workspace Operations**: Asynchronous project import/export, large dataset parsing (Excel/CSV/XML), Git remote synchronization, and bulk test case compilation.
6. **Administrative & Maintenance Operations**: Background artifact pruning, workspace directory reconciliation, and DLQ message replay workflows.

### 4.2 Redis Application-Wide Scope
Redis is deployed across two distinct logical instances to guarantee eviction isolation:
1. **Redis Cache Instance (`allkeys-lru`)**:
   - Multi-tier caching for project descriptors, Object Repository element locators, dataset schemas, and user profile metadata.
2. **Redis Protected State & Real-Time Instance (`noeviction`)**:
   - **Ephemeral Progress Snapshots**: O(1) live execution snapshots replacing high-frequency React HTTP polling (800ms poll loops excised).
   - **Real-Time WebSocket / STOMP Fan-Out**: Redis Pub/Sub distributing execution progress, worker state changes, and incident alerts across clustered Control Plane nodes to browser clients.
   - **Durable Session Revocation Acceleration**: Sub-millisecond lookup of `users.session_revocation_epoch` in `AccountStatusFilter`.
   - **Distributed Rate Limiting**: Sliding-window token buckets for authentication attempts, API token invocations, and public endpoints.

---

## 5. Platform Governance & Security Invariants

1. **Single Platform Owner (`ROLE_DEV_ADMIN`)**: Exactly one active `ROLE_DEV_ADMIN` account exists after initial deployment, enforced via database-level deferred constraint triggers and singleton state mutexes. Ordinary `ROLE_ADMIN` users cannot grant, transfer, or modify DEV_ADMIN privileges.
2. **First-User Bootstrap**: On a clean database, bootstrap is anchored to singleton `platform_bootstrap_state`. The first user registering via a deployment-generated 256-bit token automatically receives `ROLE_DEV_ADMIN` + `ROLE_USER`. Provisioning uses a crash-safe file-first protocol that strictly forbids silent token rotation. Once consumed, the token hash is wiped and bootstrap is permanently closed (`is_bootstrapped = TRUE`).
3. **Safe 5-Case Ownership Transfer**: Current DEV_ADMIN initiates transfer via step-up re-authentication. The transaction demotes the former owner to `ROLE_ADMIN` and elevates the active target, safely handling composite PK `(user_id, role)` collisions and preserving unrelated roles.
4. **Host-Side Emergency Recovery Procedure**: If the sole DEV_ADMIN account is locked out or incapacitated, authorized host operators execute emergency recovery via `/usr/local/bin/openautomate-admin`. Database mutations are mediated strictly through a `SECURITY DEFINER` stored procedure (`openautomate_system.emergency_transfer_dev_admin`) under a least-privilege role (`openautomate_recovery`), completely barring direct table mutations.
5. **Durable Multi-Node Session Revocation**: Every user account carries an authoritative monotonic `session_revocation_epoch` in PostgreSQL. Active sessions enforce exact epoch equality (`issued_session_epoch == current_epoch`). Role transfers, suspensions, or deactivations increment the epoch in PostgreSQL; reliable transactional outbox fan-out evicts Redis cache keys, with short Redis TTLs guaranteeing a strictly bounded stale authorization window.
6. **Dashboard Access Policy**: Existing Grid Workers, Dispatch Queue, Application Log Explorer, Workspace Maintenance, and System Metrics dashboards become strictly `ROLE_DEV_ADMIN` only. `ROLE_ADMIN` is restricted to project, user, and team management.

---

## 6. Phase Document Index & Navigation

Every detailed architectural design, database DDL, messaging schema, and deployment specification is maintained strictly in its designated phase document within `migration/`:

| Phase | Specification Document | Primary Focus & Deliverables |
| :---: | :--- | :--- |
| **00** | [`PHASE-00-CURRENT-STATE-AND-MIGRATION-FOUNDATION.md`](./PHASE-00-CURRENT-STATE-AND-MIGRATION-FOUNDATION.md) | Codebase audit, existing workflow inventory, obsolete mechanism classification, historical lessons. |
| **01** | [`PHASE-01-JAVA-21-SPRING-BOOT-UPGRADE.md`](./PHASE-01-JAVA-21-SPRING-BOOT-UPGRADE.md) | Java 21 LTS runtime, Spring Boot 4.1.2 GA, Tomcat 11, Jackson 3, dual-executable WAR, 1,293 preliminary source annotation matches. |
| **02** | [`PHASE-02-TARGET-ARCHITECTURE-AND-PLATFORM-GOVERNANCE.md`](./PHASE-02-TARGET-ARCHITECTURE-AND-PLATFORM-GOVERNANCE.md) | Ecosystem architecture, DEV_ADMIN governance, crash-safe bootstrap protocol, 5-case role transfer, deferred constraint triggers, emergency recovery stored procedure, worker capability routing. |
| **03** | [`PHASE-03-POSTGRESQL-REDESIGN-AND-DURABLE-STATE-FOUNDATION.md`](./PHASE-03-POSTGRESQL-REDESIGN-AND-DURABLE-STATE-FOUNDATION.md) | Clean-start 33-table DDL, deferred constraint triggers, emergency recovery procedure, transactional outbox/inbox, quota reservation ledger, lock ordering. |
| **04** | [`PHASE-04-RABBITMQ-APPLICATION-WIDE-MESSAGING-FOUNDATION.md`](./PHASE-04-RABBITMQ-APPLICATION-WIDE-MESSAGING-FOUNDATION.md) | AMQP exchanges, routing keys, quorum queues, delivery guarantees, DLQ operations, crash reconciliation. |
| **05** | [`PHASE-05-REDIS-APPLICATION-WIDE-INTEGRATION.md`](./PHASE-05-REDIS-APPLICATION-WIDE-INTEGRATION.md) | Dual-instance topology, caching, progress snapshots, WebSocket fan-out, session epoch acceleration. |
| **06** | [`PHASE-06-DISTRIBUTED-WORKER-GRID-AND-EXECUTION-UNIFICATION.md`](./PHASE-06-DISTRIBUTED-WORKER-GRID-AND-EXECUTION-UNIFICATION.md) | Unified suite/test execution pipeline, worker daemon, incarnation fencing, shared sessions, streaming artifacts. |
| **07** | [`PHASE-07-OBSERVABILITY-FOUNDATION.md`](./PHASE-07-OBSERVABILITY-FOUNDATION.md) | Prometheus metrics, Loki structured logging, Tempo distributed tracing, Alloy collector, Alertmanager. |
| **08** | [`PHASE-08-ADMIN-OPERATIONS-CENTER-AND-DEV-ADMIN-EXPERIENCE.md`](./PHASE-08-ADMIN-OPERATIONS-CENTER-AND-DEV-ADMIN-EXPERIENCE.md) | React Admin Operations Center, dashboard authorization registry, DLQ management, incident tracking. |
| **09** | [`PHASE-09-DOCKER-AND-DEPLOYMENT-ARCHITECTURE.md`](./PHASE-09-DOCKER-AND-DEPLOYMENT-ARCHITECTURE.md) | Complete multi-container Docker Compose stack, production Dockerfiles, networking, volumes, non-root security. |
| **10** | [`PHASE-10-JENKINS-CICD-INTEGRATION.md`](./PHASE-10-JENKINS-CICD-INTEGRATION.md) | Declarative CI/CD pipeline, automated build/test/scan, SSH deployment, telemetry acceptance gates. |
| **11** | [`PHASE-11-CUTOVER-LOAD-TESTING-FAILURE-TESTING-AND-READINESS.md`](./PHASE-11-CUTOVER-LOAD-TESTING-FAILURE-TESTING-AND-READINESS.md) | Production cutover runbook, rollback procedures, capacity sizing, load testing, chaos failure matrix. |
| **Cross-Phase** | [`DEFERRED-CROSS-PHASE-DEPENDENCIES.md`](./DEFERRED-CROSS-PHASE-DEPENDENCIES.md) | Authoritative tracking register for concrete cross-phase implementation, configuration, and verification obligations. |

---

## 7. Implementation Boundary & Review Protocol

This master plan and all linked phase documents are **strict design specifications**. No application code, database DDL, Docker images, or infrastructure services will be deployed or modified until each phase is individually reviewed and formally authorized by the engineering team.

