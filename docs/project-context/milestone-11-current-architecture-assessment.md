# Milestone 11 — Current Architecture Assessment
## Baseline Engine Audit, In-Process Browser Hierarchy, Execution-Core Boundaries & Remote Execution Gaps

**Document Status**: Authoritative Architecture Assessment  
**Milestone**: 11 (Distributed Execution Grid & Remote Browser Runners)  
**Date**: October 31, 2026  
**Author**: Principal Systems Architect, Senior Distributed Systems Engineer & Verification Lead  

---

## 1. Executive Context & Objective

OpenAutomate has achieved robust clustered high availability and multi-node coordination in Milestone 10 (Phases 10A–10E). The Control Plane coordinates across multiple backend nodes sharing PostgreSQL 18.3, utilizing session-level advisory locks, monotonic lease tracking, automated crash recovery sweeps, and leader-elected suite scheduling.

However, **test execution itself remains strictly node-local**. Whenever an automated test case or test suite is executed, Playwright Java spawns node.js driver and browser processes (Chromium, Firefox, WebKit) directly as child processes of the backend application server (Tomcat 10 on the AlmaLinux 10 host). Under heavy concurrent execution, browser memory, rendering, and CPU loads place immense pressure on the application server and risk destabilizing the entire web platform.

This document establishes the exhaustive architectural audit of the current execution engine, maps existing components and process hierarchies, specifies the clean-room `execution-core` boundary, and identifies the precise architectural gaps preventing remote execution.

---

## 2. In-Process Browser Execution Engine Audit

### 2.1 Current Execution Call Chain & Threading Model

Test execution currently flows synchronously through the backend application server:

```
[ User UI Action / REST API Request ]
                 │
                 ▼
     ExecutionController / SuiteExecutionController
                 │
                 ▼
     ExecutionService / SuiteExecutionService
                 │
                 ▼
     OpenAutomateConcurrencyGatekeeper (Local Semaphore: 16 global, 8 per project)
                 │
                 ▼
     Local Thread Pool Executor (Executors.newCachedThreadPool())
                 │
                 ├─────────────────────────────────────────────────────────────┐
                 │                                                             │
                 ▼                                                             ▼
     Playwright.create() (In-Process)                              StepExecutor / LocatorResolver
                 │                                                             │
                 ▼                                                             ▼
     Node.js Driver OS Child Process ($P_2$)                       Resolves locators from disk
                 │                                                             │
                 ▼                                                             ▼
     Chromium / Firefox / WebKit OS Child Process ($P_3$)         Executes actions on Page
                 │                                                             │
                 ▼                                                             ▼
     Step Results -> Written directly to PostgreSQL               Artifacts -> Written to local disk
```

### 2.2 Where Does the Browser Actually Run?

An exhaustive trace through the backend codebase and AlmaLinux deployment records reveals:
1. **Physical Location**: The browser runs **directly on the same physical host machine or VM that hosts Apache Tomcat 10 and PostgreSQL 18.3**.
2. **Process Hierarchy on AlmaLinux 10**:
   - `systemd` manages `tomcat.service` running as system user `tomcat` (PID: $P_1$).
   - `Playwright.create()` in `ExecutionService` launches a bundled Node.js driver binary as an OS child process of Tomcat (`$P_1 \rightarrow P_2$).
   - `browserType.launch(launchOptions)` in `ExecutionService` instructs the driver to launch an OS child process for Chromium, Firefox, or WebKit (`$P_2 \rightarrow P_3$).
   - All communication between Java code and the browser traverses local OS inter-process communication pipes (UNIX domain sockets / stdio pipes).
3. **Threading Model**:
   - For single test executions, tasks are submitted to an unbounded cached thread pool: `Executors.newCachedThreadPool()`.
   - For test suites, tasks are throttled locally by `OpenAutomateConcurrencyGatekeeper`, which maintains a fixed worker pool of up to 16 threads (`ThreadPoolExecutor`) and a semaphore of 16 permits globally and 8 permits per project.
4. **Current Operational Impact**:
   - Every active browser tab consumes approximately 150MB to 400MB of resident RAM and significant CPU rendering cycles.
   - When a test suite executes with 8 parallel workers, Tomcat's host must sustain up to 8 concurrent Chromium processes alongside the Java application server and PostgreSQL database engine.
   - Any unhandled native browser segfault or out-of-memory condition directly threatens the stability of the application server.

### 2.3 Current Authoritative Database State (`executions` Table)
Inspection of existing Flyway migrations confirms that the `executions` table **already contains** the foundational lease and fencing columns introduced in `V5__stage_9c_heartbeats_and_lease_recovery.sql` and `V12__milestone_10_clustered_coordination.sql`:
- `claimed_by_worker VARCHAR(128)`: Populated with worker thread/identifier.
- `claim_expires_at TIMESTAMP WITH TIME ZONE`: Monotonic expiration evaluated via `clock_timestamp()`.
- `claim_generation BIGINT NOT NULL DEFAULT 1`: Monotonically increasing generation counter (starts at 1).
- `last_heartbeat_at TIMESTAMP WITH TIME ZONE`: Timestamp of last verified worker heartbeat.
- Indexes: `idx_executions_lease ON executions (status, claim_expires_at)` and `idx_executions_claim_gen ON executions (id, claim_generation)`.
- Step provenance: `step_execution_results.claim_generation BIGINT NOT NULL DEFAULT 1`.

---

## 3. Reusable Execution Core Boundary (`execution-core`)

A critical objective of Milestone 11 is to avoid duplicating the Playwright execution engine or building a second, diverging browser interaction library. 

Inspection of the existing classes in `backend/src/main/java/com/openautomate/service/execution/` establishes that the browser execution engine can be cleanly extracted into a **shared, headless library module (`execution-core`)** with zero dependencies on Spring MVC controllers, JPA repositories, Hibernate, or server-local project filesystems.

### 3.1 Proposed Module Structure
```
openautomate/
├── backend/                  # Control Plane (Spring Boot 3, ROOT.war, Web MVC, Security, JPA, Orchestrator)
│   └── depends on -> execution-core
├── execution-core/           # Reusable Headless Engine (Step execution, locators, Playwright driver, models)
│   └── dependencies: Playwright Java 1.48.0, Jackson, Slf4j (ZERO database/web dependencies)
├── worker/                   # Standalone Worker Daemon (openautomate-worker.jar, CLI, HTTP/2 Client)
│   └── depends on -> execution-core
└── frontend/                 # React 18 SPA (Vite 5, Tailwind CSS, Lucide Icons)
```

### 3.2 Decoupling Analysis of `StepExecutor`
An inspection of `StepExecutor.java` reveals that it already contains an abstraction hook:
```java
TestObject testObject = (objectResolver != null)
        ? objectResolver.resolveObject(objectId)
        : objectRepositoryService.getObjectEntity(projectId, objectId);
```
In the backend, `ObjectRepositoryService` accesses the local filesystem to load YAML object definitions. In `execution-core/`, `StepExecutor` will be completely decoupled from `ObjectRepositoryService` by making `ObjectResolver` (a simple in-memory functional interface: `TestObject resolveObject(String objectId)`) the mandatory contract. On remote workers, this interface is backed directly by the in-memory `Map<String, TestObject>` supplied in the self-contained `ExecutionAssignmentPackage`.

### 3.3 Component Boundary Ledger

| Component / Class | Existing Location | Target Module | Responsibility & Dependency Verification |
| :--- | :--- | :---: | :--- |
| `StepExecutor` | `service.execution` | `execution-core` | Translates declarative `TestStep` into Playwright page actions. Decoupled from `ObjectRepositoryService` via in-memory `ObjectResolver`. Zero JPA/web imports. |
| `PlaywrightLocatorResolver` | `service.execution` | `execution-core` | 8-strategy prioritized locator cascade (Smart XPath, XPath, CSS, Id, Name, Text). Pure Playwright Page evaluation. Zero database/filesystem imports. |
| `ResolvedLocator` | `service.execution` | `execution-core` | Pure data transfer object representing matched selector strategy, timing, and score. |
| `NetworkSafetyValidator` | `service.execution` | `execution-core` | Validates target URLs against loopback, link-local, and private cloud metadata endpoints. |
| `BrowserEngine` | `model.execution` | `execution-core` | Enum representing browser types (`CHROMIUM`, `FIREFOX`, `WEBKIT`) and Playwright driver resolution. |
| `TestStep`, `TestObject`, `Locator`, `ActionType` | `model` | `execution-core` | Declarative automation domain models. Pure Java POJOs with Jackson annotations. |
| `StepExecutionResult`, `StepExecutionStatus` | `model.execution` | `execution-core` | Outcome, diagnostic logs, duration, and error category for individual steps. |
| `ExecutionAssignmentPackage` | *New in 11D* | `execution-core` | Self-contained, immutable JSON payload containing test steps, resolved locators, and variables. |
| `ExecutionService` | `service.execution` | `backend` | Control Plane orchestrator. Handles project permissions, Git commit resolution, database persistence, and queueing. |
| `SuiteExecutionService` | `service.suite` | `backend` | Control Plane suite coordinator. Enforces failure policies, manages data provider iterations, and calculates suite aggregates. |
| `ArtifactStorageService` | `service.storage` | `backend` | Control Plane filesystem and PostgreSQL artifact persistence. |
| `ExecutionRecoveryService` | `service.execution` | `backend` | Control Plane recovery sweeper. Governs database lease expirations and zombie fencing. |

---

## 4. Existing Execution & Worker Abstractions Ledger

| Component / Class | Current Location | Current Responsibility | Reusable for Milestone 11? |
| :--- | :--- | :--- | :--- |
| `ExecutionService` | `service.execution` | Orchestrates single test case lifecycle, launches local Playwright, runs steps, captures traces. | **PARTIALLY**: Keep as the Control Plane execution service; delegate remote execution to the dispatch queue. |
| `SuiteExecutionService` | `service.suite` | Orchestrates suite execution, resolves data iterations, coordinates parallel workers via thread pool. | **REUSABLE**: Remains in Control Plane as the top-level suite coordinator and task generator. |
| `OpenAutomateConcurrencyGatekeeper` | `service.execution` | JVM-local Semaphore gatekeeper (16 global, 8 project permits) with local thread pool. | **RETAINED FOR LOCAL / SUPERSEDED FOR GRID**: Retained for backward-compatible local execution; remote grid execution uses database queue limits. |
| `ActiveExecutionContext` | `ExecutionService$ActiveExecutionContext` | In-memory tracker of running test case thread, cancellation latch, claim generation. | **REUSABLE**: Adapt to track remote worker assignment instead of local thread reference. |
| `ActiveSuiteContext` | `SuiteExecutionService$ActiveSuiteContext` | In-memory tracker of running suite, active child execution IDs, cancellation latch. | **REUSABLE**: Retain in Control Plane to track suite-level progress. |
| `StepExecutor` | `service.execution` | Translates declarative steps into Playwright API calls on an active `Page`. | **HIGHLY REUSABLE**: Moved to `execution-core`; reused directly by both local engine and remote worker daemon. |
| `PlaywrightLocatorResolver` | `service.execution` | Multi-strategy locator cascade and healing on Playwright `Page`. | **HIGHLY REUSABLE**: Moved to `execution-core`; reused directly by both local engine and remote worker daemon. |
| `ExecutionHeartbeatService` | `service.execution` | Renews execution leases in PostgreSQL using `clock_timestamp()`. | **REUSABLE**: Control Plane continues to accept worker heartbeats and update lease timestamps. |
| `ExecutionRecoveryService` | `service.execution` | Startup and periodic clustered sweeper reclaiming expired leases and fencing zombies. | **HIGHLY REUSABLE**: Directly governs remote worker lease timeouts, requeuing, and fencing. |
| `ClusterNodeRegistryService` | `service.cluster` | Registers backend Spring Boot cluster nodes in `cluster_nodes`. | **NOT FOR WORKERS**: Backend cluster nodes represent Tomcat application servers. Workers have distinct lifecycles, capabilities, and security boundaries. |
| `ClusterSchedulerLeaderService` | `service.cluster` | Elects single leader backend node for scheduled suite execution and maintenance sweeps. | **REUSABLE**: Leader node runs background recovery and worker liveness sweeps; worker polling remains fully distributed via `SKIP LOCKED`. |
| `ArtifactStorageService` | `service.storage` | Stores screenshots/traces to filesystem and registers in `execution_artifacts`. | **REUSABLE**: Control Plane uses this service to receive and persist worker artifact uploads. |
| `BrowserEngine` | `model.execution` | Enum for CHROMIUM, FIREFOX, WEBKIT. | **EXTENDABLE**: Extended in `execution-core` to support branded channels (CHROME, EDGE) and version metadata. |

---

## 5. Architectural Gaps Preventing Remote Execution Today

The investigation reveals **seven fundamental architectural gaps** that currently prevent OpenAutomate from executing tests across remote browser workers:

### Gap 1: In-Process Browser Binding
- **Defect/Limitation**: `Playwright.create()` and `browserType.launch()` are called directly within the backend Spring Boot process running inside Apache Tomcat 10.
- **Consequence**: Backend nodes require local browser dependencies (`gtk`, `nss`, `x11`, `libasound`). Memory and CPU consumption spike on the application server during large test suites.

### Gap 2: Lack of a Remote Worker Identity and Registry Model
- **Defect/Limitation**: The only registered entities in PostgreSQL are `cluster_nodes` (Milestone 10), which represent full Spring Boot backend instances.
- **Consequence**: There is no table, entity, or registry for external worker processes. The system cannot distinguish a Linux Chromium runner from a Windows Edge runner.

### Gap 3: Absence of an Asynchronous Execution Queue & Dispatcher
- **Defect/Limitation**: Execution dispatch is currently a direct method call (`executionService.startExecution()`) on a local Java thread.
- **Consequence**: If no local thread is free or if executions must be distributed across machines, there is no persistent queue or scheduling mechanism to buffer, route, and assign tasks to available workers.

### Gap 4: No Remote Task Protocol or Transport
- **Defect/Limitation**: There is no serialization format or network protocol to transmit a test case definition (steps, locators, dataset variables) to an external process and receive streaming status events back.
- **Consequence**: Test execution cannot leave the local JVM memory boundary.

### Gap 5: Direct Filesystem Coupling for Project Definitions
- **Defect/Limitation**: `ExecutionService` and `StepExecutor` resolve TestObjects and TestCases by reading directly from the local project workspace path (`Path projectPath`).
- **Consequence**: A remote worker running on another machine or container has no access to the backend's local disk without either shared NFS or an explicit execution payload packaging mechanism.

### Gap 6: Direct Filesystem Coupling for Artifact Storage
- **Defect/Limitation**: Playwright writes traces (`context.tracing().stop(path)`) and screenshots (`page.screenshot(path)`) directly to the local filesystem path resolved by `ArtifactStorageService`.
- **Consequence**: Remote workers cannot write artifacts to the backend's disk without a dedicated artifact upload API.

### Gap 7: Security Boundary & Database Credential Exposure
- **Defect/Limitation**: All current execution components query PostgreSQL directly.
- **Consequence**: If a remote worker were simply deployed as a backend instance, it would require full database credentials, violating the principle of least privilege and exposing project data.

---

## 6. Summary: The Mandate for Milestone 11

To overcome these gaps without destabilizing the working AlmaLinux 10 deployment:
1. **Preserve `ROOT.war` on Tomcat 10** as the authoritative Control Plane.
2. **Extract `execution-core`** as a shared, headless Java library containing `StepExecutor` and locator logic.
3. **Introduce `openautomate-worker.jar`** as an independent, outbound-polling daemon running as a separate operating-system process under `systemd`.
4. **Route all worker communication over HTTPS** through the existing Nginx reverse proxy (`https://egov-oam.pune.cdac.in/api/v1/grid/...`) with **zero direct database access for workers**.
5. **Enforce strict lease ownership and generation fencing** in PostgreSQL before any remote task is dispatched.
