# OpenAutomate — Milestone 11: Distributed Execution Grid & Remote Browser Runners
## Comprehensive Architecture Assessment, Strategic Feature Mapping & Implementation Plan

> **Document Status**: Authoritative Architecture Specification & Implementation Plan  
> **Target Version**: OpenAutomate 0.3.0 (Milestone 11)  
> **Prerequisites**: Milestone 10 Closeout (Phases 10A–10E Complete & Closed), Flyway Migrations V1–V12 Immutable  
> **Target Milestone**: Milestone 11 — Distributed Execution Grid & Remote Browser Runners  
> **Subsequent Milestone**: Milestone 12 — Enterprise Identity & Observability UX  

---

## 1. Executive Summary & Mission Overview

OpenAutomate successfully completed and verified **Milestone 10: Clustered Distributed Coordination & Multi-Node Scalability** across 5 sequential phases (10A–10E). The platform's Control Plane now operates as a high-availability cluster across multiple independent backend instances sharing PostgreSQL 18.3, with dual-tier session advisory locks, monotonic lease tracking, automated crash recovery sweeps, and leader-elected suite scheduling.

However, as established in the architectural audit, **test execution itself remains strictly node-local**. Whenever an automated test case or test suite is executed, Playwright Java spawns node.js driver and browser processes (Chromium, Firefox, WebKit) directly as child processes of the backend application server (Tomcat 10 on the AlmaLinux 10 host). Under heavy concurrent execution, browser memory, rendering, and CPU loads place immense pressure on the application server and risk destabilizing the entire web platform.

The strategic mission of **Milestone 11: Distributed Execution Grid & Remote Browser Runners** is to evolve OpenAutomate from a single-machine execution model into a **horizontally scalable, distributed browser execution grid**. The platform decouples centralized orchestration from physical browser execution by introducing independent, headless execution workers that register dynamically, advertise heterogeneous browser capabilities, pull self-contained execution assignments over secure HTTP/2 REST APIs, stream live progress and evidence artifacts, and scale horizontally across bare-metal machines, virtual instances, and container fleets.

---

## 2. Milestone 11 Authoritative Documentation Suite

This master planning document synthesizes the strategic architecture of Milestone 11 and links directly to four dedicated architectural specifications:

1. [`docs/project-context/milestone-11-current-architecture-assessment.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/milestone-11-current-architecture-assessment.md)  
   *Exhaustive audit of the existing Playwright Java execution engine, in-process browser location, Tomcat child process hierarchy, reusable execution core boundary ledger, and the 7 fundamental gaps preventing remote execution today.*
2. [`docs/project-context/milestone-11-distributed-execution-architecture.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/milestone-11-distributed-execution-architecture.md)  
   *Target distributed architecture specification: Single-VM and Multi-VM topologies, Modular Monolith Control Plane on Tomcat 10, Independent `openautomate-worker.jar` daemon, Outbound-Only Worker-Pull model, Decentralized `SKIP LOCKED` dispatch, Single Authoritative Ownership in `executions`, Layered Secret Handling & Egress Security, and 4 Mermaid diagrams.*
3. [`docs/project-context/milestone-11-api-and-data-model-design.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/milestone-11-api-and-data-model-design.md)  
   *Flyway V13 database schema DDL (`execution_workers`, `execution_worker_capabilities`, `execution_dispatch_queue`, `execution_worker_assignments`), queue retry state machine, PostgreSQL SKIP LOCKED evaluation, and complete REST API contracts with JSON request/response payloads.*
4. [`docs/project-context/milestone-11-phase-roadmap.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/milestone-11-phase-roadmap.md)  
   *Seven sequential, dependency-ordered implementation phases (11A through 11G) with objectives, scope, non-goals, backend/frontend/database changes, operational readiness criteria, test strategies, and acceptance criteria.*

---

## 3. Production Deployment Context & Architectural Reconciliation

OpenAutomate is deployed in production on a dedicated **AlmaLinux 10** virtual machine with public domain **`https://egov-oam.pune.cdac.in`**. The architecture reconciliation establishes two deployment topologies:

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│              Topology 1: Single-VM Co-located Deployment (AlmaLinux 10 Host)                    │
│                                                                                                 │
│  Public Request ──> Nginx (Port 443 / 80)                                                       │
│                           │                                                                     │
│             ┌─────────────┴──────────────────────────────┐                                      │
│             ▼                                            ▼                                      │
│  React SPA Static Files                        Tomcat 10 (Port 8080)                            │
│  (/var/www/openautomate)                       [ ROOT.war Control Plane ]                       │
│                                                          ▲                                      │
│                                                          │ JDBC (Port 5432)                     │
│                                                          ▼                                      │
│                                                PostgreSQL 18.3                                  │
│                                                          ▲                                      │
│                                                          │ (No direct DB connection)            │
│                                                          │                                      │
│  Systemd Service (user: openautomate-worker)             │                                      │
│  [ openautomate-worker.jar Daemon ]                      │                                      │
│  Outbound HTTPS Poll: https://egov-oam.pune.cdac.in ─────┘ (via Nginx Port 443)                 │
└─────────────────────────────────────────────────────────────────────────────────────────────────┘

┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│             Topology 2: Target Multi-VM Distributed Grid Deployment                             │
│                                                                                                 │
│    Control Plane Server (AlmaLinux 10)                     Remote Worker Nodes                  │
│    Nginx (Port 443) <──────────────── Outbound HTTPS ───── [ Linux Runner VM / Docker ]        │
│          │                           (Poll / Stream)        [ openautomate-worker.jar ]         │
│          ▼                                                  [ Chromium / Firefox / WebKit ]     │
│    Tomcat 10 (Port 8080)                                                                        │
│    [ ROOT.war ]                      Outbound HTTPS                                             │
│          │          <──────────────── (Poll / Stream) ───── [ Windows Runner VM ]               │
│          ▼                                                  [ openautomate-worker.jar ]         │
│    PostgreSQL 18.3                                          [ Google Chrome / MS Edge ]         │
└─────────────────────────────────────────────────────────────────────────────────────────────────┘
```

### Core Architecture Invariants:
1. **Control Plane Preserved as Modular Monolith**: Deployed as `ROOT.war` on Tomcat 10 on internal loopback port 8080 (`127.0.0.1:8080`). No microservices fragmentation.
2. **Worker as Independent Daemon Process**: Packaged as `openautomate-worker.jar`, executed by `systemd` under dedicated OS user `openautomate-worker`. Completely decoupled from the Tomcat process tree.
3. **Outbound-Only Worker-Pull Architecture**: Workers initiate all connections via outbound HTTPS requests to the public URL `https://egov-oam.pune.cdac.in`. The Control Plane never initiates inbound connections to workers.
4. **Decentralized Queue Claiming**: Any Control Plane backend node can service worker poll requests atomically using PostgreSQL `SELECT ... FOR UPDATE SKIP LOCKED`. Milestone 10 leader election is not a bottleneck on worker polling.
5. **Single Authoritative Ownership**: Execution ownership is anchored in PostgreSQL `executions` via `(id, claim_generation, claim_expires_at)`. Stale writes are fenced with `409 Conflict`.
6. **Reusable Execution Core Boundary**: Reusable execution classes (`StepExecutor`, `PlaywrightLocatorResolver`, `ResolvedLocator`, `NetworkSafetyValidator`) are isolated into an independent `execution-core/` module, decoupled from JPA, web servlets, and server-local project filesystems.

---

## 4. Worker Capabilities, Browser Management & Provisioning

### 4.1 Supported Browser Matrix
The Distributed Execution Grid supports heterogeneous execution across modern browser engines and branded channels:

| Browser Family | Playwright Driver Engine | Branded Channels | Supported Host OS | Headless / Headed |
| :--- | :--- | :--- | :--- | :--- |
| **Chromium** | `playwright.chromium()` | `chromium` (default) | Linux, Windows, macOS | Headless (Headed on X11/Wayland) |
| **Google Chrome** | `playwright.chromium()` | `chrome` | Linux, Windows, macOS | Headless / Headed |
| **Microsoft Edge** | `playwright.chromium()` | `msedge` | Windows, Linux, macOS | Headless / Headed |
| **Mozilla Firefox** | `playwright.firefox()` | `firefox` | Linux, Windows, macOS | Headless / Headed |
| **WebKit** | `playwright.webkit()` | `webkit` | Linux, macOS, Windows* | Headless / Headed (*Win experimental) |

### 4.2 Worker Provisioning & Systemd Daemon Service
1. **Systemd Service on AlmaLinux 10 Host**:
   - Packaged as executable fat JAR: `/opt/openautomate/worker/openautomate-worker.jar`.
   - Run under dedicated user: `openautomate-worker:openautomate-worker`.
   - Browser cache directory: `/data/open-automate/worker/playwright-browsers`.
   - Verified Playwright browser installation: `java -Dloader.main=com.microsoft.playwright.CLI -jar /opt/openautomate/worker/openautomate-worker.jar install`.
2. **Containerized Fleet Mode**:
   - Multi-architecture Docker image: `openautomate/worker:0.2.0-linux-amd64` / `arm64`.
   - Base image: `eclipse-temurin:17-jre-jammy` with pre-installed Playwright 1.48.0 system libraries.
   - Pre-installed browser binaries in image cache at `/ms-playwright`. Immediate startup (< 2s).

---

## 5. Reuse of Milestone 10 Coordination Foundation

Milestone 11 directly reuses the rock-solid PostgreSQL primitives verified in Milestone 10:

| Milestone 10 Primitive | Milestone 11 Reuse in Distributed Grid |
| :--- | :--- |
| **1. `clock_timestamp()` Monotonic Leases** | Control Plane calculates all worker assignment lease expirations using PostgreSQL server-side `clock_timestamp()`. Worker and client clocks are strictly untrusted. |
| **2. `claim_generation` Fencing Token** | Every execution retains its `claim_generation` counter in `executions` (from V5). When a task is recovered from an unresponsive worker, the counter increments ($N \to N+1$). Zombie worker writes are rejected at the database boundary with `409 Conflict`. |
| **3. Cluster Recovery Sweeper** | `ExecutionRecoveryService` runs on the elected scheduler leader node to detect expired worker leases, re-enqueue retryable tasks with exponential backoff, and update suite counters. |
| **4. Clustered Scheduler Leader Election** | `ClusterSchedulerLeaderService` coordinates background tasks (worker liveness sweeper, schedule misfire reconciliation, cluster recovery) while leaving routine worker polling decentralized across all nodes. |
| **5. Project Advisory Locks** | Control Plane continues to lock Git repositories and project files during payload generation without exposing locks or database connections to remote workers. |

---

## 6. Product Feature Mapping & Capabilities

### 6.1 Mapping Distributed Execution to Existing Features
- **Test Case Editor**: Transparently executes single tests on remote workers. The user selects a target browser (e.g. "Google Chrome on Windows") and the test runs seamlessly on a matching remote worker.
- **Test Suites (Sequential & Parallel)**: The suite coordinator generates discrete `SuiteExecutionTask` items. In parallel mode, tasks are dispatched simultaneously across multiple independent remote workers, multiplying execution throughput.
- **Data-Driven Testing**: Each iteration of a data-driven test case is dispatched as an independent task to the worker pool with its specific row variables pre-interpolated.
- **Object Repository & Self-Healing Locators**: The locator cascade logic runs directly inside the worker runtime using `PlaywrightLocatorResolver`. Candidate locator resolutions and healing logs are reported back in step execution telemetry.
- **Web Spy & Web Recorder**: Web Spy and Web Recorder continue operating via the Chrome Browser Extension and CDP agent directly in the user's browser, completely independent of the execution grid.
- **Execution Analytics & History**: Executions record the `worker_id`, `worker_hostname`, and `os` in PostgreSQL, enabling rich analytics on runner performance and test execution distribution.

---

## 7. Non-Functional Requirements & Measurable Targets

| Metric | Target Specification | Measurement Context / SLA |
| :--- | :--- | :--- |
| **Worker Registration Latency** | $< 100\text{ ms}$ | From worker HTTP request to DB insert and token generation. |
| **Heartbeat Frequency** | $5\text{ seconds}$ | Worker emits periodic liveness probe every 5s. |
| **Failure Detection SLA** | $15\text{ seconds}$ | Worker marked `OFFLINE` after 3 consecutive missed heartbeats. |
| **Task Dispatch Latency** | $< 50\text{ ms}$ | Time from queue insertion to worker poll pickup with warm workers. |
| **Assignment Ack Timeout** | $10\text{ seconds}$ | If worker fails to ack assignment within 10s, task is re-enqueued. |
| **Worker Concurrency Limit** | Bounded: default 2 | Configured per worker based on RAM ($\text{min}(\text{max}, \text{ram\_mb}/2048)$). |
| **Browser Cold-Start Time** | $< 1.5\text{ seconds}$ | Playwright process launch on pre-warmed host/container. |
| **Artifact Upload Bandwidth** | Streaming HTTP/2 | Chunked transfer encoding without buffering full zip in JVM heap. |
| **Zombie Recovery Time** | $< 35\text{ seconds}$ | Lease expiry (30s) + recovery sweep evaluation interval (5s). |
| **Initial Supported Fleet** | Up to 100 concurrent workers | Validated capacity for single Control Plane cluster without Redis. |

---

## 8. Final Architecture Decision Report

### A. Current State
OpenAutomate has completed Milestone 10. The Control Plane features robust clustering, distributed advisory locking, persistent node identity, lease recovery, and leader election. However, Playwright browser automation is strictly bound to the backend Tomcat Spring Boot process, constraining concurrency and overburdening the application server.

### B. Architectural Gaps
Seven key gaps prevent remote execution today: in-process browser launching within Tomcat, absence of a worker registry, lack of an asynchronous execution queue, no remote task transport protocol, direct filesystem coupling for project YAMLs, direct filesystem coupling for artifact output, and database credential exposure.

### C. Recommended Architecture
OpenAutomate adopts an **Asymmetric Control Plane vs. Execution Worker** architecture. The Control Plane runs on the existing Spring Boot cluster deployed as `ROOT.war` on Tomcat 10 behind Nginx (`https://egov-oam.pune.cdac.in`), managing persistence, project definitions, scheduling, and queueing in PostgreSQL (`SKIP LOCKED`). Execution workers run as lightweight, standalone daemons (`openautomate-worker.jar`) that communicate outbound over TLS HTTP/2 REST APIs with **zero direct database credentials**. Tasks are distributed as self-contained JSON execution packages, and artifacts are streamed back via assignment-bound upload tokens.

### D. Major Trade-Offs & Decisions
1. **PostgreSQL vs. Redis**: Selected PostgreSQL 18.3 using `SELECT ... FOR UPDATE SKIP LOCKED` for task queueing, preserving transactional ACID boundaries and avoiding additional infrastructure overhead.
2. **Decentralized Polling vs. Leader Bottleneck**: Worker polling is serviced by any backend node via `SKIP LOCKED`; background recovery and misfire sweepers run on the leader node.
3. **Single Authoritative Ownership**: Authoritative ownership is anchored strictly in `executions (claimed_by_worker, claim_generation, claim_expires_at)`; `execution_worker_assignments` is the tracking/audit ledger.
4. **Early Generation Fencing**: Generation fencing checks are built into Phase 11C/11D so that the very first remote execution is protected against stale writes, before Phase 11F adds the background sweeper.
5. **Multi-Artifact Assignment Upload Tokens**: Scoped assignment token (`aut_...`) replaces fragile single-use tokens, supporting multiple uploads per test execution with a 5-minute post-completion grace period.

### E. Phase Roadmap
Milestone 11 is broken into 7 dependency-ordered phases:
- **Phase 11A**: Distributed Grid Architecture & Worker Foundation.
- **Phase 11B**: Worker Registry, Dynamic Discovery & Capability Management (Flyway V13).
- **Phase 11C**: Execution Queue, Decentralized Dispatch (`SKIP LOCKED`) & Initial Fencing.
- **Phase 11D**: Remote Browser Execution Engine, Payload Packaging & Fenced Telemetry.
- **Phase 11E**: Remote Artifact Streaming & Multi-Upload Token.
- **Phase 11F**: Worker Resilience, Cluster Recovery Sweeper & Stale Zombie Requeuing.
- **Phase 11G**: Multi-Worker Integration, Cross-Browser Grid & UI Validation (`VAL-D04`).

---

## 9. Explicit Final Verdict & Implementation Gate

# **`READY FOR PHASE 11A IMPLEMENTATION`**

The architectural reconciliation, system design, feature mapping, API contracts, database schema, operational runbooks, and implementation roadmap for Milestone 11 are thoroughly documented, internally consistent, and fully verified.

> [!IMPORTANT]
> **Implementation Hold**: In accordance with project instructions, **Milestone 11 implementation (Phase 11A) remains paused**. No source code changes, database migrations, or dependency additions may be initiated until explicit authorization is granted by the user.
