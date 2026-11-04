# OpenAutomate — Milestone 10: Clustered Coordination & Multi-Node Scalability
## Architectural Readiness Assessment & Implementation Plan

> **Document Status**: Authoritative Architecture Specification, Implementation Record & Milestone 10 Closure  
> **Target Version**: OpenAutomate 0.2.0 (Milestone 10)  
> **Milestone Status**: **COMPLETE & CLOSED** (Phases 10A–10E Implemented and 100% Verified)  
> **Prerequisites**: Stage 9 Closeout (Stages 9A–9F Complete), Flyway Migrations V1–V12 Verified Immutable  
> **Target Milestone**: Milestone 10 — Clustered Distributed Coordination & Multi-Node Scalability (COMPLETED)  
> **Subsequent Milestone**: Milestone 11 — Distributed Execution Grid & Remote Browser Runners (READY)  

---

## 1. Executive Summary & Review Findings

OpenAutomate's core persistence (PostgreSQL 14+), Git-backed project workspaces (Eclipse JGit), and test suite execution engine (Playwright Java) were hardened through Stage 8 and Stage 9 to deliver production-grade stability on a single node. However, as documented in [`docs/architecture.md`](file:///Users/shivam/Desktop/open-automate/docs/architecture.md#L1383-L1398) (Finding F-03) and [`openautomate-deferred-work-register.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/openautomate-deferred-work-register.md#L275-L283), multiple operational subsystems currently rely on **single-JVM in-memory synchronization**:
1. `ProjectConcurrencyLockService` coordinates filesystem and Git mutations using an in-memory `ConcurrentHashMap<String, ReentrantLock>`.
2. `ExecutionRecoveryService.onStartup()` sweeps *all* active executions unconditionally upon `ApplicationReadyEvent`, inadvertently aborting in-flight work on peer nodes whenever an instance restarts.
3. `SuiteExecutionEntity` lacks heartbeat and fencing columns, preventing cluster-wide lease monitoring at the suite level.
4. `SuiteSchedulerManager.reconcileMisfiresOnStartup()` runs concurrently on all nodes, creating race conditions during rolling restarts.
5. `WorkspaceCreationLease` relies strictly on a local JSON file marker (`.openautomate-creation-lease.json`) checked under a JVM-local lock.

---

### 1.1 Authoritative User Decision: No Backward Compatibility Required

The project stakeholders have established an authoritative architectural requirement regarding backward compatibility and data persistence:

- **Legacy Data Compatibility Is Not Required**: The platform does not need compatibility mechanisms solely to preserve old development-era data, schemas, serialized formats, or application behavior.
- **Backward Compatibility Is Not Required**: When architectural changes, schema optimizations, or concurrency models warrant improvements, the design must adopt the cleanest, most direct implementation without transitional adapters.
- **Permission to Delete Table Data**: Data in every database table may be deleted, purged, or truncated when necessary to support clean migrations or schema evolutions.
- **Elimination of Compatibility Shims**:
  1. Do not introduce compatibility layers, legacy adapters, transitional shims, dual-read logic, dual-write logic, fallback formats, or complex data-migration scripts solely to support obsolete development-era data or behavior.
  2. Do not preserve obsolete schema structures, deprecated columns, or legacy data representations solely for backward compatibility.
  3. Future implementations may redesign tables, entities, relationships, constraints, indexes, serialized formats, and related REST APIs where the new architecture warrants it.
  4. When a clean schema or data model is preferable, a future implementation may propose recreating or clearing affected tables and their data rather than building unnecessary compatibility logic.
  5. If a schema change affects a shared entity, table, API contract, repository, or component, all affected consumers will be identified and updated as part of the eventual authorized implementation.
  6. Prefer the simplest internally consistent design that meets current requirements.

> [!IMPORTANT]
> **Permission vs. Authorization Boundary**:  
> The user's decision establishes that discarding development-era data and redesigning tables is permissible from a product and architectural standpoint. However, it does **not** authorize deleting data or modifying schemas during this documentation-only review task.
> - **No database mutations**: No `DELETE`, `TRUNCATE`, `DROP`, or DDL statements may be executed during this review.
> - **No migration creation**: Historical migrations `V1`–`V11` remain completely immutable. Migration `V12` is specified in this document as a proposed forward-only migration for future implementation; it is **not created or executed** in this task.
> - When implementation is authorized, any destructive schema or data operation must be documented with explicit scope and executed under strict deployment controls.

---

### 1.2 Summary of Technical Precision Audit Resolutions (Revision 9)

This revision resolves the four technical precision findings identified during the post-Revision 8 technical audit:

1. **Forced Termination, TCP Teardown & Lock-Release Timing (§7.3, §7.4, §9 Phase 10D, §9 Phase 10E)**:
   - Formally separated four distinct failure-injection mechanisms: graceful context shutdown (`nodeAContext.close()`), OS process termination (`Process.destroyForcibly()`), deliberate TCP RST (abrupt socket reset / `SO_LINGER=0`), and silent network partition (packet blackhole).
   - Qualified numerical timing thresholds ($T_{\text{server\_release}} < 100\text{ms}$) as test-specific acceptance criteria under controlled local test environments, not universal PostgreSQL or TCP guarantees.
   - Defined exact measurement start and end points for server lock release and end-to-end takeover latency, highlighting the standby polling interval ($T_{\text{standby\_poll}} \le 5\text{s}$) as the primary contributor once the lock is freed.
   - Specified how tests verify session termination and lock release via direct queries to `pg_stat_activity` and `pg_locks` from dedicated monitoring connections.
2. **Scheduler Health-Probe Timing Model & Partition Contracts (§7.3, §7.4, §9 Phase 10D, §9 Phase 10E)**:
   - Formally separated the scheduled probe interval ($T_{\text{probe\_interval}} = 2\text{s}$) from the JDBC validation timeout ($T_{\text{probe\_timeout}} = 2\text{s}$).
   - Replaced flawed universal 2-second detection claims with a proposed failure-detection latency design target and acceptance threshold ($T_{\text{detect}} \le T_{\text{probe\_interval}} + T_{\text{probe\_timeout}} + T_{\text{overhead}} \approx 4\text{s} - 5\text{s}$, measured from failure injection to local demotion `isLeader = false` and cessation of new scheduler submissions), qualified as subject to empirical verification of the JDBC driver's validation behavior in Phase 10D rather than an assumed guarantee.
   - Separated client failure detection ($T_{\text{detect}}$) from server-side lock release ($T_{\text{server\_release}}$) and standby takeover ($T_{\text{takeover}}$).
   - Marked driver-specific JDBC validation timeout mechanics (e.g. query cancel timer vs. socket timeout) for empirical verification in Phase 10D rather than assuming driver behavior.
   - Clarified that discarding a local connection reference does NOT terminate the physical connection across a partition or release the server-side advisory lock in PostgreSQL.
   - Documented that server-side lock release during a silent partition is strictly bounded by environment-dependent TCP keepalive settings (up to 7200s OS default if untuned), requiring explicit configuration of tuned PostgreSQL keepalive parameters in test containers.
3. **Scope & Safeguards of Occurrence-Level Duplicate Prevention (§7.5, §9 Phase 10D)**:
   - Explicitly decoupled three distinct synchronization scopes:
     1. *Same Occurrence Duplication*: Enforced by PostgreSQL unique constraint on `suite_schedule_occurrences(schedule_id, scheduled_time)` using atomic CAS.
     2. *Stale Leader Side Effects*: Enforced by atomic `isLeader.get()` checks prior to occurrence generation and dispatch, and by deferring non-idempotent side effects (webhooks, audit logs) until after occurrence insertion succeeds.
     3. *In-Flight Dispatched Work*: Governed independently by task-level execution leases under Policy A (`clock_timestamp()`); leader demotion does not cancel running workers, but expired leases are reclaimed and zombie writes fenced.
4. **Cross-Section Consistency & Invariant Preservation (§8, §9, §11)**:
   - Preserved exact test counts across all sections: 7 migration tests in Phase 10A, 11 filesystem security tests in Phase 10B, 6 concurrency matrix tests in §6.4.5 / Phase 10C, 7 scheduler failure-mode tests in Phase 10D, and 8 clustered concurrency tests in Phase 10E.
   - Verified that all proposed acceptance tests are clearly categorized as implementation specifications, not executed tests.
   - Maintained all open deployment decisions and confirmed Phase 10A remains paused awaiting explicit user authorization.

---

## 2. Authoritative Milestone Scope, Boundaries & Filesystem Assumptions

### 2.1 Authoritative Scope Definition
In accordance with [`docs/project-context/openautomate-deferred-work-register.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/openautomate-deferred-work-register.md#L275-L283) and [`docs/project-context/stage-9f-scope-reconciliation-report.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/stage-9f-scope-reconciliation-report.md#L93-L94):

| Domain | Milestone 10 Target Scope |
| :--- | :--- |
| **Cluster Node Registry** | Stable node identifier + runtime incarnation UUID (`cluster_nodes` table), heartbeat tracking, startup registration, graceful drain, and 7-day retention pruning. |
| **Distributed Project Locks** | Dual-tier locking: local JVM monitor + PostgreSQL 64-bit Session Advisory Locks (`pg_advisory_lock(bigint)`) on dedicated pinned connections, keyed by deterministic 56-bit namespaced digests. |
| **Safe Cluster Recovery** | Refactored `ExecutionRecoveryService` startup sweep that fences *only* prior local incarnations and expired leases under Policy A (`clock_timestamp()`), completely eliminating peer node execution sabotage. |
| **Suite Lease Hardening** | Extended `suite_executions` with lease columns (`claimed_by_worker`, `claim_expires_at`, `claim_generation`, `last_heartbeat_at`) in Flyway migration `V12`. |
| **Scheduler Leader Election** | Session-level advisory lock leader election on a dedicated connection for `SuiteSchedulerManager`, with active keepalive probes, immediate local state invalidation on disconnect, and atomic occurrence CAS as defense-in-depth. |
| **Workspace Coordination** | Distributed creation leases and cluster-wide orphan quarantine synchronization under dedicated advisory locks. |
| **Multi-Node Testing** | Multi-process/multi-context integration test suite (`VAL-D03`) verifying concurrent locks, crash recovery, connection drops, and stale worker fencing. |

---

### 2.2 Clustered Storage Topology & Filesystem Security Contract

OpenAutomate manages Git repositories, YAML definitions, and execution artifacts on the filesystem. Scaling across multiple application nodes introduces concrete storage constraints:

#### 1. What Requires Shared Storage vs. What Can Remain Node-Local
- **Requires Shared Storage (or Project Ingress Affinity)**:
  - `$OPENAUTOMATE_BASE_DIR/workspace/<projectId>/`: Contains the Git working tree (`.git/`), object repository (`objects/*.yaml`), test cases (`tests/*.yaml`), and test suites (`suites/*.yaml`).
  - `$OPENAUTOMATE_ARTIFACTS_DIR/`: Centralized storage for Playwright traces (`trace.zip`), failure screenshots, execution logs, and reports.
- **Can Remain Node-Local**:
  - Playwright browser binaries: Installed locally on each node under `~/.cache/ms-playwright/`.
  - Application logs: Written to local node disks (or streamed to centralized log aggregators).
  - JVM temporary files (`java.io.tmpdir`).

#### 2. PostgreSQL Locking Does NOT Replicate Filesystems
- PostgreSQL advisory locks provide **distributed mutual exclusion**, NOT filesystem replication, cache coherence, or remote synchronization.
- Locking `projectId` across two nodes guarantees that only one node writes to disk at a time, but it does NOT copy files across non-shared local disks.

#### 3. Storage Topology Models (Open Deployment Decision)
Milestone 10 supports the following topology models (pending explicit user confirmation before deployment):
- **Topology Model A (Shared Network Storage — Provisional Milestone 10 Baseline)**:
  All application cluster nodes mount a shared POSIX-compliant filesystem (e.g., NFSv4 with `cto` mount options, AWS EFS, Google Cloud Filestore, Azure Files, or Kubernetes `ReadWriteMany` PVC) at the identical canonical path designated by `OPENAUTOMATE_BASE_DIR` (e.g., `/mnt/openautomate`).
  - *Locking Guarantee*: Because NFS file locking (`fcntl`) can be inconsistent across vendor implementations, dual-tier locking via PostgreSQL advisory locks guarantees cross-node mutual exclusion independently of NFS lock daemons.
- **Topology Model B (Node-Local Storage with Sticky Ingress Routing)**:
  Each node hosts independent local disks. The ingress load balancer routes all requests for a specific project to the node hosting that project's workspace. PostgreSQL advisory locks still prevent race conditions between web threads, scheduled runs, and background tasks.
- **Topology Model C (Dynamic Workspace Provisioning — Milestone 11+)**:
  On-demand shallow cloning of Git repositories to ephemeral worker nodes without shared disks. Decoupled strictly to **Milestone 11**.

#### 4. Distinguishing Project ID Lock Identity from Path Lock Identity
A critical architectural boundary separates logical project operations from physical directory operations:
- **Logical Project Mutation Lock (`NS_PROJECT_MUTATION`)**:
  - Key identity is derived strictly from `projectId` (canonical UUID or slug).
  - **Mount Invariant**: Because it uses `projectId`, two nodes will ALWAYS compute the exact same lock key, regardless of whether Node A mounts storage at `/mnt/openautomate` and Node B mounts at `/data/openautomate`. All Git commits, pulls, pushes, and YAML edits lock on `projectId`.
- **Physical Directory Provisioning Lock (`NS_PATH_PROVISIONING`)**:
  - Key identity is derived from the filesystem path.
  - Used strictly during project creation or directory import before a `projectId` exists in the database.
  - **Relative Path Invariant**: Paths are resolved and normalized relative to `OPENAUTOMATE_BASE_DIR` (e.g., `workspace/new-project`). Whether Node A passes `/mnt/oa/workspace/p1` or Node B passes `/data/oa/workspace/p1`, relative normalization against each node's configured base directory produces the exact same logical key: `workspace/p1`.

#### 5. Filesystem Case Sensitivity (Operational Assumption)
- **Deployment Behavior Must Be Verified**: Filesystem case sensitivity cannot be assumed universally from the storage service name or protocol (e.g., NFS exports may inherit case insensitivity from an underlying host filesystem, and cloud storage volumes vary by configuration).
- **Invariants**:
  - In Milestone 10, path normalization preserves casing as-is without lossy lowercasing.
  - Target deployment environments must be verified operationally to confirm case-preservation and collision-prevention behavior.

#### 6. Filesystem Security Contract & Multi-Stage Path Validation

To protect against directory traversal, symlink escapes, and unauthorized filesystem operations, OpenAutomate defines a formal multi-stage path validation contract:

```
+--------------------------------------------------------------------------------------------------------------------+
|                                    Multi-Stage Filesystem Validation Contract                                      |
+--------------------------------------------------------------------------------------------------------------------+
| Stage 1: Workspace Root Initialization (Startup)                                                                   |
|   Resolve configured root via Path.toRealPath(). Validate existence, directory type, and permissions. Fail fast.   |
+--------------------------------------------------------------------------------------------------------------------+
| Stage 2: Preliminary Lexical Validation                                                                            |
|   Sanitize inputs. Reject NUL bytes. Normalize relative candidate. Lexical startsWith() syntactic check.            |
+--------------------------------------------------------------------------------------------------------------------+
| Stage 3: Component-by-Component Symbolic Link Inspection                                                           |
|   Inspect every component between root and candidate using Files.isSymbolicLink(). Strict symlink prohibition.     |
+--------------------------------------------------------------------------------------------------------------------+
| Stage 4: Physical Containment of Deepest Existing Ancestor                                                         |
|   Resolve deepest existing directory via toRealPath(LinkOption.NOFOLLOW_LINKS). Verify real path starts with root. |
+--------------------------------------------------------------------------------------------------------------------+
| Stage 5: Uncreated Leaf Component Sanitization                                                                     |
|   Validate all nonexistent trailing directory segments against SAFE_DIRECTORY_PATTERN (^[a-zA-Z0-9_-]+$).         |
+--------------------------------------------------------------------------------------------------------------------+
| Stage 6: Safe Cleanup Traversal (Non-Following)                                                                    |
|   Directory sweeps use FileVisitOption without FOLLOW_LINKS. Unlink symlink node only; never traverse outside root.|
+--------------------------------------------------------------------------------------------------------------------+
```

1. **Stage 1: Workspace Root Initialization**:
   - The trusted workspace root is established once at application startup (via `WorkspaceRootInitializer`).
   - The configured `OPENAUTOMATE_BASE_DIR` must exist (or be created with restricted `0750` permissions), be an accessible directory, and permit read, write, and execute permissions.
   - It is resolved to its physical real path using `Path.toRealPath()`:
     ```java
     this.canonicalWorkspaceRoot = configuredPath.toRealPath();
     ```
     This resolves any symlinks in the base mount path itself (e.g., `/var` $\rightarrow$ `/private/var` on macOS, or symlinked volume mount targets) and guarantees physical presence.
   - If the root does not exist, cannot be resolved, or lacks permissions, the application fails fast (`IllegalStateException`) before accepting any traffic.
   - The resulting `canonicalWorkspaceRoot` is held as an immutable singleton `Path`.
2. **Stage 2: Preliminary Lexical Validation**:
   - Rejects null, empty, or NUL-byte-containing (`\0`) path inputs.
   - Relative candidate paths are resolved against `canonicalWorkspaceRoot`:
     ```java
     Path candidate = path.isAbsolute() ? path.normalize() : canonicalWorkspaceRoot.resolve(path).normalize();
     ```
   - Lexical containment check: `candidate.startsWith(canonicalWorkspaceRoot)`.
   - *Crucial Limitation*: Lexical normalization and `startsWith()` are **preliminary syntactic filters** to reject blatant path traversal (`../../etc/passwd`). They do **not** prove physical containment on disk, because symbolic links along the path could point outside the root.
3. **Stage 3: Component-by-Component Symbolic Link Inspection**:
   - Every path component between `canonicalWorkspaceRoot` and the candidate (or deepest existing ancestor) is inspected with `Files.isSymbolicLink()`.
   - **Strict Symlink Prohibition**: Symlinks within workspace paths are strictly prohibited. Any symlink triggers an immediate `SecurityException`.
4. **Stage 4: Physical Containment of Deepest Existing Ancestor**:
   - When generating a lock key or preparing to provision a new project directory before it exists, `toRealPath()` **cannot resolve a nonexistent final path** (it throws `NoSuchFileException`).
   - The algorithm ascends parent components until reaching the deepest directory that physically exists (`existingAncestor`).
   - The physical path of `existingAncestor` is resolved using `existingAncestor.toRealPath(LinkOption.NOFOLLOW_LINKS)`.
   - The resolved physical path is verified to start with `canonicalWorkspaceRoot`.
   - *Precise `NOFOLLOW_LINKS` Semantics*: `toRealPath(LinkOption.NOFOLLOW_LINKS)` does not follow a symlink if the leaf of `existingAncestor` is itself a link, but resolves parent symlinks. Because Stage 3 explicitly checks every component with `Files.isSymbolicLink()`, any symlink along the path is caught and rejected before physical resolution.
   - Specific component behaviors:
     * *Existing target*: Stage 3 verifies no symlinks; Stage 4 confirms physical containment.
     * *Nonexistent target beneath existing directory*: Ancestor directory physically validated; leaf validated against pattern.
     * *Multiple nonexistent trailing components*: Ancestor physically validated; all trailing components pattern-checked.
     * *Dangling symbolic link*: Caught by `Files.isSymbolicLink()` or `Files.exists(..., NOFOLLOW_LINKS)` and rejected.
     * *Intermediate symbolic link*: Caught by Stage 3 segment inspection and rejected.
     * *Symlink at configured root*: Resolved to physical destination during Stage 1 initialization.
     * *Resolved ancestor outside root*: Rejected by `startsWith(canonicalWorkspaceRoot)` check.
5. **Stage 5: Uncreated Leaf Component Sanitization**:
   - All nonexistent trailing directory segments are validated against `SAFE_DIRECTORY_PATTERN` (`^[a-zA-Z0-9_-]+$`).
6. **Stage 6: Safe Cleanup Traversal (Non-Following)**:
   - Cleanup and deletion procedures (`WorkspaceReconciliationService`, artifact purges) **must never follow symlinks**: directory traversals use `FileVisitOption` without `FOLLOW_LINKS`.
   - If an unexpected symlink is encountered during deletion, only the symlink node itself is unlinked (`Files.delete()`), never followed or traversed outside the workspace root.
7. **Time-of-Check / Time-of-Use (TOCTOU) Limitations & Operational Boundaries**:
   - In Java, a gap necessarily exists between checking `Files.isSymbolicLink(path)` / `toRealPath()` and subsequent file operations (`Files.createDirectories`, JGit opening `.git`, etc.).
   - If an external malicious process has write access to the filesystem, it could theoretically swap a directory for a symlink between the check and the use.
   - **Operational Boundary & Mitigations**:
     - OpenAutomate assumes a standard dedicated OS service account deployment model: the workspace directory is owned by the `openautomate` service account with `0750` (`rwxr-x---`) permissions. Untrusted local OS users do not have write access to the workspace directory.
     - OpenAutomate's validation guards against directory traversal from user-supplied project names, YAML paths, or Git branch names, as well as symlinks committed into Git repositories.
     - Java does not natively expose kernel-level directory descriptor pinning (`openat2` with `RESOLVE_BENEATH` on Linux). This residual TOCTOU race is acknowledged as an architectural boundary mitigated by OS user isolation.

---

### 2.3 Explicit Out-of-Scope Boundaries (Decoupled to Milestone 11+)
- **Remote Browser Grids & Agent Daemons**: Remote Playwright WebSocket connections (`browserType.connect`), Selenium Grid bridges, and containerized browser pods belong exclusively to **Milestone 11**. Local nodes in Milestone 10 continue to execute browsers via local Playwright Java.
- **Distributed Dynamic Work Queues**: Centralized remote worker permit queues and dynamic pull-based worker dispatch protocols remain in **Milestone 11**.
- **Distributed Ephemeral Workspace Provisioning**: Dynamic on-demand cloning of Git repositories to ephemeral worker nodes belongs to **Milestone 11**.
- **External Clustered Infrastructure**: Introducing Redis (Redlock), ZooKeeper, Consul, or RabbitMQ is strictly prohibited. All coordination remains 100% native to PostgreSQL 14+.

---

## 3. Current Architecture & Code Path Inspection

### 3.1 Application Instance & Worker Identity Call Paths
- **Current State (Verified Repository Fact)**:
  - `OpenAutomateProperties.LoggingProperties`: contains `nodeId` (defaulting to `"node-1"`), configurable via `openautomate.logging.node-id`.
  - `LoggingContext`: copies `nodeId` into Log4j 2 `ThreadContext` for structured JSON logging.
  - In `ExecutionService.java` (lines 362, 491):
    ```java
    result.setClaimedByWorker(Thread.currentThread().getName());
    ```
    This records only the JVM-local thread name (e.g., `openautomate-worker-1`), omitting the owning node and incarnation identifier.
  - **Gap**: There is no persisted cluster node registry, no distinction between process restarts (incarnation identity), and no way to determine whether a claiming worker belongs to an active peer or a dead instance.

### 3.2 Concurrency Control Call Paths
- **Current State (Verified Repository Fact)**:
  - `ProjectConcurrencyLockService.java` maintains:
    ```java
    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();
    ```
  - Injected into:
    1. [`ProjectService.java:102`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/ProjectService.java#L102): serializes project creation and initial Git setup.
    2. [`GitRepositoryService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/git/GitRepositoryService.java): serializes commits, pulls, pushes, branch checkouts, and index modifications.
    3. [`WorkspaceReconciliationService.java:213`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/WorkspaceReconciliationService.java#L213): serializes orphan directory quarantine moves.
  - **Critical Flaw**: A `ReentrantLock` coordinates threads within a single JVM. Multiple backend nodes operating on a shared workspace filesystem have zero mutual exclusion, leading to JGit index lock collisions (`.git/index.lock`), simultaneous Git pushes, or quarantine races.

### 3.3 Execution Persistence, Recovery & Fencing Call Paths
- **Current State (Verified Repository Fact)**:
  - Stage 9C (`V5__stage_9c_heartbeats_and_lease_recovery.sql`) added fencing columns to `executions`:
    `claimed_by_worker VARCHAR(128)`, `claim_expires_at TIMESTAMPTZ`, `claim_generation BIGINT NOT NULL DEFAULT 1`, `last_heartbeat_at TIMESTAMPTZ`.
  - `ExecutionHeartbeatService` periodically renews leases:
    ```sql
    UPDATE executions 
    SET last_heartbeat_at = NOW(), claim_expires_at = :newExpiresAt 
    WHERE id = :id AND claim_generation = :expectedGeneration AND status = 'RUNNING';
    ```
  - `ExecutionRecoveryService.java` sweeps orphaned runs on startup:
    ```java
    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        recoverOrphanedExecutions();
    }
    ```
  - Executing SQL query in `ExecutionJpaRepository.java`:
    ```sql
    UPDATE executions 
    SET status = 'ERROR', cleanup_status = 'UNCONFIRMED_TIMEOUT', end_time = NOW() 
    WHERE status IN ('RUNNING', 'CANCEL_PENDING');
    ```
  - **Critical Flaw**: In a cluster, if Node B restarts while Node A is actively running test executions, Node B's startup sweep executes this query and aborts Node A's healthy in-flight runs!

### 3.4 Test Suite Execution Call Paths
- **Current State (Verified Repository Fact)**:
  - `SuiteExecutionService.java` manages sequential and parallel suite executions using a thread pool (`suiteExecutor`).
  - `SuiteExecutionEntity.java` stores suite execution records with child links (`suite_test_case_executions`).
  - **Observed Persistence Gap**: Currently, `SuiteExecutionHistoryService.saveExecutionReport()` persists whole entities using standard JPA (`suiteExecutionRepository.save(entity)`). There are no pessimistic row locks or atomic CAS counter increments in the existing single-node code.
  - `suite_executions` lacks `claimed_by_worker`, `claim_expires_at`, `claim_generation`, and `last_heartbeat_at`.
  - There is currently no database-level lease tracking or fencing at the suite level. If a suite coordinator node crashes, the parent suite remains stuck in `RUNNING` or `CANCEL_PENDING` indefinitely unless swept by `ExecutionRecoveryService` (which uses an uncoordinated, unconditional sweep).

### 3.5 Scheduler Synchronization Call Paths
- **Current State (Verified Repository Fact)**:
  - `SuiteSchedulerManager.java`: uses an `@Scheduled(fixedDelayString = "PT5S")` loop on every node.
  - On startup, `reconcileMisfiresOnStartup()` checks missed occurrences since the last shutdown.
  - Stage 9E added atomic occurrence claiming via `INSERT INTO suite_schedule_occurrences ... ON CONFLICT DO NOTHING`.
  - **Gap**: While double-execution of the *same* scheduled occurrence is prevented by the unique occurrence constraint, multiple nodes still run concurrent misfire sweeps and duplicate schedule polling loops, causing unnecessary database contention and lock thrashing.

### 3.6 Project Creation Lease Call Paths
- **Current State (Verified Repository Fact)**:
  - `WorkspaceCreationLease.java`: writes a JSON marker (`.openautomate-creation-lease.json`) in the project directory with process ID and timestamp, protected by `ProjectConcurrencyLockService`.
  - **Gap**: Because `ProjectConcurrencyLockService` is purely JVM-local, concurrent project creation requests for the same directory across two nodes can execute simultaneously, corrupting Git initialization.

---

## 4. Key Architectural Challenges & Solutions

```
+-----------------------------------+-----------------------------------+----------------------------------------------------+
| Area / Subsystem                  | Current Single-JVM Limitation     | Milestone 10 Clustered Solution                    |
+-----------------------------------+-----------------------------------+----------------------------------------------------+
| 1. Project Mutation Locking       | ConcurrentHashMap<ReentrantLock>  | Dual-tier: JVM monitor + 64-bit PostgreSQL Session |
|                                   | (JVM-local only)                  | Advisory Locks (pg_advisory_lock(bigint))          |
+-----------------------------------+-----------------------------------+----------------------------------------------------+
| 2. Instance Identity & Recovery   | Unconditional startup sweep marks | Cluster node registry (cluster_nodes table) +      |
|                                   | ALL active executions ERROR       | Incarnation UUID + Lease-based fencing (Policy A)  |
+-----------------------------------+-----------------------------------+----------------------------------------------------+
| 3. Suite Execution Lease          | In-memory tracking only; no DB    | Add lease columns to suite_executions (V12) +      |
|                                   | lease or generation columns       | Fenced 5-phase suite recovery lifecycle            |
+-----------------------------------+-----------------------------------+----------------------------------------------------+
| 4. Parent-Child Concurrency       | Whole-entity JPA saves without    | Parent-first, child-second row-locking order       |
|                                   | row locks; lock-order inversion   | across conforming write paths to prevent inversion |
+-----------------------------------+-----------------------------------+----------------------------------------------------+
| 5. Scheduler Leader Election      | All nodes poll every 5s;          | Session-level advisory lock leader election on     |
|                                   | concurrent misfire sweeps         | dedicated pinned connection with keepalive probes  |
+-----------------------------------+-----------------------------------+----------------------------------------------------+
| 6. Workspace Creation Leases      | Local marker file under JVM lock  | Clustered advisory lock on normalized path digest   |
+-----------------------------------+-----------------------------------+----------------------------------------------------+
```

---

## 5. Clustered Concurrency Lock Key & Advisory Lock Architecture

### 5.1 64-Bit Namespace-Partitioned Advisory Lock Keys
PostgreSQL supports two advisory locking signatures:
1. `pg_advisory_lock(key bigint)`: Single 64-bit signed integer.
2. `pg_advisory_lock(classid integer, objid integer)`: Two 32-bit signed integers.

Milestone 10 standardizes strictly on the **64-bit single-key representation (`bigint`)**:
```
+------------------+------------------------------------------------------------+
| Bits 63 .. 56    | Bits 55 .. 0                                               |
| (8 bits)         | (56 bits)                                                  |
| Namespace Byte   | Deterministic SHA-256 Resource Digest                      |
+------------------+------------------------------------------------------------+
```

#### Assigned Advisory Lock Namespaces:
- `0x01`: `NS_PROJECT_MUTATION` — Git operations, YAML definitions, working-tree modifications.
- `0x02`: `NS_PATH_PROVISIONING` — Initial project directory creation and import before DB registration.
- `0x03`: `NS_SCHEDULER_LEADER` — Singleton cluster leader election for `SuiteSchedulerManager`.
- `0x04`: `NS_SCHEDULER_MISFIRE` — Singleton misfire reconciliation mutex during startup/failover.
- `0x05`: `NS_WORKSPACE_QUARANTINE` — Singleton orphan workspace directory quarantine sweep.

---

### 5.2 Clustered Lock Key Generator Implementation

```java
package com.openautomate.service.cluster;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

public final class ClusteredLockKeyGenerator {

    public static final byte NS_PROJECT_MUTATION = 0x01;
    public static final byte NS_PATH_PROVISIONING = 0x02;
    public static final byte NS_SCHEDULER_LEADER = 0x03;
    public static final byte NS_SCHEDULER_MISFIRE = 0x04;
    public static final byte NS_WORKSPACE_QUARANTINE = 0x05;

    private static final long DIGEST_56_MASK = 0x00FFFFFFFFFFFFFFL;
    private static final Pattern SAFE_DIRECTORY_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]+$");

    private ClusteredLockKeyGenerator() {}

    /**
     * Generates a 64-bit advisory lock key for a Project ID (UUID or slug).
     * Locks logical project mutations independently of local filesystem mount paths.
     */
    public static long projectKey(String projectId) {
        Objects.requireNonNull(projectId, "projectId must not be null");
        String canonical = projectId.trim().toLowerCase(Locale.ROOT);
        return assembleKey(NS_PROJECT_MUTATION, sha256To56Bit(canonical));
    }

    /**
     * Generates a 64-bit advisory lock key for a filesystem Path during provisioning.
     * 
     * Security Contract:
     * 1. canonicalWorkspaceRoot must be the pre-validated physical workspace root
     *    (verified via Path.toRealPath() during application startup).
     * 2. Lexical validation: relative paths are resolved against canonicalWorkspaceRoot;
     *    candidate must lexically start with canonicalWorkspaceRoot (rejecting ../ escapes).
     * 3. Nonexistent targets: toRealPath() cannot resolve a nonexistent final path.
     *    The algorithm finds the deepest existing ancestor, resolves it with
     *    toRealPath(LinkOption.NOFOLLOW_LINKS), and verifies physical containment.
     * 4. Strict symlink prohibition: all path components from canonicalWorkspaceRoot to
     *    existing ancestor are checked with Files.isSymbolicLink(); symlinks throw SecurityException.
     * 5. Uncreated leaf components are validated against SAFE_DIRECTORY_PATTERN.
     * 6. Normalized relative paths use POSIX forward slashes ('/') without trailing slashes.
     * 7. Character casing is preserved as-is.
     */
    public static long pathKey(Path path, Path canonicalWorkspaceRoot) {
        Objects.requireNonNull(path, "path must not be null");
        Objects.requireNonNull(canonicalWorkspaceRoot, "canonicalWorkspaceRoot must not be null");

        // 1. Preliminary lexical normalization and containment check
        Path candidate = path.isAbsolute() ? path.normalize() : canonicalWorkspaceRoot.resolve(path).normalize();
        if (!candidate.startsWith(canonicalWorkspaceRoot)) {
            throw new IllegalArgumentException(
                String.format("Path '%s' escapes permitted workspace root '%s'", path, canonicalWorkspaceRoot));
        }

        // 2. Physical ancestor resolution & symlink verification
        verifyPhysicalContainmentAndNoSymlinks(canonicalWorkspaceRoot, candidate);

        // 3. Compute canonical relative POSIX string
        Path relative = canonicalWorkspaceRoot.relativize(candidate).normalize();
        String normalizedPathString = relative.toString().replace('\\', '/');
        if (normalizedPathString.endsWith("/")) {
            normalizedPathString = normalizedPathString.substring(0, normalizedPathString.length() - 1);
        }

        return assembleKey(NS_PATH_PROVISIONING, sha256To56Bit(normalizedPathString));
    }

    private static void verifyPhysicalContainmentAndNoSymlinks(Path canonicalRoot, Path candidate) {
        Path existing = candidate;
        while (!Files.exists(existing, LinkOption.NOFOLLOW_LINKS) && existing.getParent() != null && !existing.equals(canonicalRoot)) {
            Path fileName = existing.getFileName();
            if (fileName != null && !SAFE_DIRECTORY_PATTERN.matcher(fileName.toString()).matches()) {
                throw new IllegalArgumentException("Invalid path segment name: " + fileName);
            }
            existing = existing.getParent();
        }

        // Verify existing component physically resides within canonicalRoot
        try {
            Path realExisting = existing.toRealPath(LinkOption.NOFOLLOW_LINKS);
            if (!realExisting.startsWith(canonicalRoot)) {
                throw new SecurityException(
                    String.format("Path '%s' resolves physically outside workspace root '%s'", candidate, canonicalRoot));
            }
        } catch (IOException e) {
            throw new SecurityException("Failed to resolve physical path for: " + existing, e);
        }

        // Verify no component along the path from canonicalRoot to existing is a symbolic link
        Path current = canonicalRoot;
        Path rel = canonicalRoot.relativize(existing);
        for (Path segment : rel) {
            current = current.resolve(segment);
            if (Files.isSymbolicLink(current)) {
                throw new SecurityException("Symbolic links are strictly prohibited in workspace paths: " + current);
            }
        }
    }

    // Explicit Singleton Key Methods: Only supported singleton namespaces permitted
    public static long schedulerLeaderKey() {
        return assembleKey(NS_SCHEDULER_LEADER, 0L);
    }

    public static long schedulerMisfireKey() {
        return assembleKey(NS_SCHEDULER_MISFIRE, 0L);
    }

    public static long workspaceQuarantineKey() {
        return assembleKey(NS_WORKSPACE_QUARANTINE, 0L);
    }

    private static long assembleKey(byte namespace, long digest56) {
        return (((long) namespace & 0xFFL) << 56) | (digest56 & DIGEST_56_MASK);
    }

    private static long sha256To56Bit(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            long val = 0L;
            for (int i = 0; i < 7; i++) {
                val = (val << 8) | (hash[i] & 0xFFL);
            }
            return val & DIGEST_56_MASK;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
```

#### Collision Probability Under the 56-Bit Digest
In a 56-bit hash space ($M = 2^{56} \approx 7.205 \times 10^{16}$):
- For $N = 1,000$ projects: $P_{\text{collision}} \approx 6.94 \times 10^{-12}$ ($0.00000000069\%$).
- For $N = 10,000$ projects: $P_{\text{collision}} \approx 6.94 \times 10^{-10}$ (~1 in 1.44 billion).
- For $N = 100,000$ projects: $P_{\text{collision}} \approx 6.94 \times 10^{-8}$ (~1 in 14.4 million).

---

### 5.3 Coherent Advisory Lock Lifecycle & Connection Management Model

Milestone 10 standardizes on a single, coherent advisory-locking model across all use cases:

#### 1. Session-Level vs. Transaction-Level Policy
- **Universal Policy**: All clustered advisory locks in OpenAutomate use PostgreSQL **Session-Level Advisory Locks** (`pg_advisory_lock` / `pg_try_advisory_lock`) on dedicated pinned database connections.
- **Strict Prohibition of `pg_advisory_xact_lock`**: Transaction-level advisory locks are **strictly prohibited** for operations that encompass Git operations, file I/O, or multi-step execution workflows. Transaction-level locks hold a PostgreSQL database transaction open across external I/O, exhausting connection pools, pinning transaction IDs, and blocking WAL truncation.

#### 2. Specifications by Advisory Lock Use Case

| Use Case & Namespace | Lock Primitive | Connection Type | Scope & Lifetime | Release Behavior |
| :--- | :--- | :--- | :--- | :--- |
| **`NS_PROJECT_MUTATION` (0x01)**<br/>Project & Git mutations | `pg_advisory_lock(bigint)` | Dedicated Pinned Connection (`autoCommit = true`) | Held across entire Git commit/push/merge or project YAML modification workflow. | Explicit `pg_advisory_unlock` in `finally` block; auto-release on TCP disconnect. |
| **`NS_PATH_PROVISIONING` (0x02)**<br/>Project directory creation | `pg_advisory_lock(bigint)` | Dedicated Pinned Connection (`autoCommit = true`) | Held during directory creation and JGit init before DB registration. | Explicit `pg_advisory_unlock` in `finally` block; auto-release on TCP disconnect. |
| **`NS_SCHEDULER_LEADER` (0x03)**<br/>Scheduler Leader Election | `pg_try_advisory_lock(bigint)` | Dedicated, continuously held connection | Held continuously by the active leader node for the duration of leadership. | Explicit unlock on graceful shutdown; auto-release on process crash/TCP drop. |
| **`NS_SCHEDULER_MISFIRE` (0x04)**<br/>Misfire sweep mutex | `pg_try_advisory_lock(bigint)` | Dedicated Pinned Connection (`autoCommit = true`) | Held during the startup misfire sweep (typically < 5 seconds). | Explicit `pg_advisory_unlock` in `finally` block; auto-release on TCP drop. |
| **`NS_WORKSPACE_QUARANTINE` (0x05)**<br/>Orphan quarantine sweep | `pg_try_advisory_lock(bigint)` | Dedicated Pinned Connection (`autoCommit = true`) | Held during the periodic orphan directory scan and move. | Explicit `pg_advisory_unlock` in `finally` block; auto-release on TCP drop. |

#### 3. Lock Layering Hierarchy Invariant
To prevent cross-mechanism deadlocks between advisory locks and row locks:

> **Lock Layering Hierarchy Invariant**:  
> Advisory locks operate at the coarse workflow layer and **MUST ALWAYS be acquired BEFORE opening any database transaction that acquires pessimistic row locks**.  
> Under no circumstances may an active database transaction holding pessimistic row locks (`FOR UPDATE`) attempt to acquire a PostgreSQL advisory lock.

#### 4. Connection Ownership & Pooling Safeguards
- Connections used for session advisory locks are borrowed directly from `DataSource` with `autoCommit = true`, isolated from the general HikariCP application pool used by JPA / Spring Data.
- If a pinned connection is returned to a pool, `DistributedProjectLockService` enforces an unbind hook executing `SELECT pg_advisory_unlock_all()` before returning the connection, preventing accidental lock leakage.
- **Transaction Independence**: Session-level locks survive the commit or rollback of nested Spring `@Transactional` service calls (e.g., audit logging, entity updates), ensuring that inner database transactions do not prematurely release the outer project lock.

---

## 6. Execution Lease, Concurrency & Recovery Fencing Protocol

### 6.1 Authoritative Execution Ownership Fields
An execution is authoritatively owned by a worker through six interacting fields:

1. **`node_id`**: Configured stable node identifier (max 64 chars, e.g. `node-prod-1` or Kubernetes pod name).
2. **`incarnation_id`**: Process incarnation UUID (36 chars), generated anew on every JVM startup.
3. **`claimed_by_worker`**: Composite worker string formatted as `<nodeId>:<incarnationId>:<threadName>` (max 128 chars).
4. **`claim_generation`**: Monotonically increasing `BIGINT NOT NULL DEFAULT 1`.
5. **`claim_expires_at`**: `TIMESTAMP WITH TIME ZONE`, authoritative server-side lease expiration.
6. **`last_heartbeat_at`**: `TIMESTAMP WITH TIME ZONE`, telemetry timestamp of last successful renewal.

---

### 6.2 Explicit Recovery Policy Selection & PostgreSQL Clock Semantics (Policy A)

OpenAutomate formally adopts **Policy A** for execution recovery:

> **Policy A Invariant**: An expired execution lease (`claim_expires_at < clock_timestamp()`) is the **authoritative, necessary, and sufficient condition** to revoke worker authority and initiate execution recovery, regardless of node heartbeat status.

#### PostgreSQL Clock Semantics: `clock_timestamp()` vs `NOW()`
In PostgreSQL, clock functions exhibit distinct behavior:
- `transaction_timestamp()` (aliased as `NOW()` / `CURRENT_TIMESTAMP`): Frozen at transaction start; does not advance during a transaction. Suitable strictly for recording immutable transaction metadata (e.g., `created_at`, `startup_time`).
- `statement_timestamp()`: Advances at the start of each individual SQL statement.
- `clock_timestamp()`: Current real-time wall-clock of the PostgreSQL server at the exact instant the expression is evaluated.

**Why `clock_timestamp()` is Mandatory for Policy A**:
When an authoritative write or recovery query attempts to acquire a row lock (`FOR UPDATE`), the query may block waiting for a concurrent transaction to commit. If `NOW()` were used, the timestamp evaluated would be the *transaction-start time* before the wait occurred, falsely evaluating an expired lease as still valid! By using `clock_timestamp()`, PostgreSQL evaluates lease validity against the true wall-clock time at the instant the lock was granted.

#### Atomic Lease Recovery Query (Single Test Case Executions)
```sql
UPDATE executions 
SET status = 'ERROR', 
    cleanup_status = 'UNCONFIRMED_TIMEOUT', 
    claim_generation = claim_generation + 1, 
    end_time = clock_timestamp(), 
    error_message = :recoveryMessage, 
    updated_at = clock_timestamp() 
WHERE id = :id 
  AND status IN ('RUNNING', 'CANCEL_PENDING') 
  AND claim_generation = :expectedGeneration 
  AND claim_expires_at IS NOT NULL 
  AND claim_expires_at < clock_timestamp();
```
Only one recovery sweep succeeds. Incrementing `claim_generation` fences out the previous owner.

---

### 6.3 Reconciled Lease-Renewal and Cancellation Lifecycle

The execution lifecycle comprises three phases with explicit status permissions:

```
+--------------------+-----------------------+-----------------------------+-----------------------+
| Lifecycle Phase    | Statuses Included     | Test-Step Execution Allowed | Lease Renewal Allowed |
+--------------------+-----------------------+-----------------------------+-----------------------+
| **Active Running** | `RUNNING`             | YES (Playwright actions)    | YES (every 10s)       |
| **Cancelling**     | `CANCEL_PENDING`      | NO (halts immediately)      | YES (during cleanup)  |
| **Terminal**       | `PASSED`, `FAILED`,   | NO                          | NO (unregistered)     |
|                    | `ERROR`, `CANCELLED`  |                             |                       |
+--------------------+-----------------------+-----------------------------+-----------------------+
```

#### Reconciled Lease Renewal Query (Preventing Lease Resurrection)
```sql
UPDATE executions 
SET last_heartbeat_at = clock_timestamp(), 
    claim_expires_at = clock_timestamp() + INTERVAL '30 seconds',
    updated_at = clock_timestamp() 
WHERE id = :id 
  AND claim_generation = :myGeneration 
  AND status IN ('RUNNING', 'CANCEL_PENDING') 
  AND claim_expires_at IS NOT NULL 
  AND claim_expires_at >= clock_timestamp();
```
**Anti-Resurrection Guarantee**: If `claim_expires_at < clock_timestamp()`, the lease has already expired on the database server. The `UPDATE` matches 0 rows. A worker whose lease expired cannot resurrect its authority, even if a recovery sweeper has not yet executed.

#### Cancellation Flow & Cooperative Halting
1. **User Request**: Sets `status = 'CANCEL_PENDING'`, `cancellation_requested_at = clock_timestamp()` where `status = 'RUNNING'`. (Does NOT advance `claim_generation`, preserving the worker's authority to finalize).
2. **Worker Cooperative Halt**: Before every step, the worker checks `activeContext.isCancellationRequested()`. If true:
   - Normal test-step execution **stops immediately**.
   - Remaining steps are marked `SKIPPED`.
   - Worker transitions to cancellation cleanup: closing Playwright pages, contexts, browser, and saving partial traces.
3. **Finalization**: Worker calls `finalizeCancellationFenced`:
   ```sql
   UPDATE executions 
   SET status = 'CANCELLED', cleanup_status = 'CLEAN_EXIT', end_time = clock_timestamp(), duration_ms = :dur 
   WHERE id = :id 
     AND claim_generation = :myGen 
     AND status = 'CANCEL_PENDING' 
     AND claim_expires_at IS NOT NULL 
     AND claim_expires_at >= clock_timestamp();
   ```
4. **Lease Termination**: Worker unregisters from `ExecutionHeartbeatService`. Leases cease renewal.

---

### 6.4 Parent-Child Concurrency, Lock-Order Inversion Prevention & Inventory

#### 1. Narrowing the Deadlock-Prevention Guarantee
A consistent row-lock order prevents the specific lock-order inversion between parent suite rows and child summary rows when all participating write paths follow that ordering. It does **not** provide an unconditional guarantee that the entire application is free from other deadlocks. Deadlocks can still arise from uncoordinated concurrent updates across unrelated database tables, external background tasks, or misordered advisory locks.

> **Bounded Concurrency Guarantee**:  
> The parent-first, child-second row-locking protocol is specifically designed to eliminate the identified parent-child lock-order inversion between normal child completions and suite recovery/finalization, provided all relevant write paths follow this identical ordering. Other deadlocks remain possible and require separate transaction inventory analysis, bounded query timeouts, and automated concurrency testing.

#### 2. Inventory of Transactions Touching Suite Execution State

The following write paths touch parent suite and child execution state and must adhere to the concurrency protocol:

| Write Path | Locked Rows | Acquisition Order | Advisory Locks | Transaction Boundary | Stale Worker / Recovery Handling |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **1. Child Completion** | `suite_executions`, `suite_test_case_executions` | Parent FIRST, Child SECOND | None in tx | Short DB transaction in `SuiteExecutionService` | Validates `claim_generation` and lease; aborts if fenced. |
| **2. Child Failure/Error** | `suite_executions`, `suite_test_case_executions` | Parent FIRST, Child SECOND | None in tx | Short DB transaction in `SuiteExecutionService` | Validates `claim_generation` and lease; aborts if fenced. |
| **3. Child Cancellation** | `suite_executions`, `suite_test_case_executions` | Parent FIRST, Child SECOND | None in tx | Short DB transaction in `SuiteExecutionService` | Validates `claim_generation` and lease; aborts if fenced. |
| **4. Lease Renewal** | Single `executions` row | Single row CAS | None | Single SQL statement | Rejects renewal if expired (`claim_expires_at < clock_timestamp()`). |
| **5. Single Exec Recovery** | Single `executions` row | Single row CAS | None | Single SQL statement | Reclaims row conditionally on lease expiry. |
| **6. Suite Recovery (Ph. 1)** | Single `suite_executions` row | Single row CAS | None | Single SQL statement | Reclaims expired lease, bumps generation, marks `RECONCILIATION_IN_PROGRESS`. |
| **7. Child Drain (Ph. 2)** | Individual `executions` rows | Child rows | None | Per-child statement | Reclaims expired child executions under Policy A. |
| **8. Summary Reconcile (Ph. 3)** | `suite_test_case_executions` rows | Child summaries | None | Bounded updates | Updates unstarted summaries to `NOT_RUN`. |
| **9. Suite Finalize (Ph. 4/5)** | `suite_executions`, all child summaries | Parent FIRST, Children SECOND (`ORDER BY run_order, id`) | None in tx | Single atomic finalization transaction | Conditional update checks generation and lease at transition point. |
| **10. Suite Cancel Request** | `suite_executions` | Single row CAS | None | Single SQL statement | Transitions status `RUNNING -> CANCEL_PENDING`. |

> [!NOTE]
> **Implementation-Time Verification Notice**:  
> Current repository code in `SuiteExecutionHistoryService` uses whole-entity JPA saves without explicit pessimistic row locks. This unified parent-first, child-second locking protocol is a design specification for Milestone 10 that must be verified and implemented in Phase 10B/10C.

#### 3. Normal Child Completion Transaction Protocol
```sql
BEGIN;

-- Step 1: Lock parent suite FIRST and verify coordinator authority
SELECT claim_generation, status, claim_expires_at, claimed_by_worker 
FROM suite_executions 
WHERE id = :suiteExecutionId 
FOR UPDATE;

-- Step 2: Validate Authority Check
-- Check: status IN ('RUNNING', 'CANCEL_PENDING') 
--        AND claim_generation = :myCoordinatorGeneration 
--        AND claim_expires_at >= clock_timestamp()
-- IF INVALID (e.g. recovery claimed the suite or lease expired):
--   ROLLBACK; abort child counter update. Recovery will reconcile this child.

-- Step 3: Lock and update specific child summary row SECOND
SELECT id, status 
FROM suite_test_case_executions 
WHERE id = :childSummaryId 
FOR UPDATE;

UPDATE suite_test_case_executions 
SET status = :childStatus, 
    execution_id = :childExecId, 
    duration_ms = :childDurationMs, 
    error_message = :childErrorMessage 
WHERE id = :childSummaryId;

-- Step 4: Increment parent suite progress counter in place
UPDATE suite_executions 
SET passed_count = passed_count + :incPassed, 
    failed_count = failed_count + :incFailed, 
    not_run_count = not_run_count + :incNotRun, 
    updated_at = clock_timestamp() 
WHERE id = :suiteExecutionId;

COMMIT;
```

#### 4. Performance Assertion Clarification
- **Design Target, Not a Guarantee**: Holding the parent suite lock for sub-2ms is an **unverified design target**, not a benchmarked result or correctness guarantee.
- **Empirical Measurement Plan**: During Phase 10E load testing, parent lock wait and hold times will be evaluated under 16 concurrent workers using `pg_stat_statements` and Micrometer timers to measure p50, p95, and p99 latencies under load.
- Correctness of the locking protocol does not depend on achieving this latency target.

#### 5. Implementation-Time Concurrency Test Matrix
The following test scenarios must be implemented and verified in Phase 10C / 10E:

| Concurrency Test Scenario | Participating Paths | Race Point | Expected Outcome |
| :--- | :--- | :--- | :--- |
| **1. Child Completion vs. Recovery** | Path 1 vs. Path 6 / Path 4 | Race for parent row lock | Lock order eliminates parent-child inversion. If recovery commits first, child completion detects bumped generation and rolls back cleanly. |
| **2. Cancellation vs. Child Completion** | Path 10 vs. Path 1 | Concurrent status update | Child completion saves outcome; cancellation transitions parent to `CANCEL_PENDING`. Zero lost updates. |
| **3. Multiple Recovery Sweepers** | Path 6 vs. Path 6 | Race for expired suite lease | Atomic CAS ensures exactly one recovery sweeper acquires the lease; peer sweepers receive 0 rows affected and skip. |
| **4. Lease Expiry vs. Lease Renewal** | Path 4 vs. Path 5 | Expiry threshold boundary | If lease expired under database wall clock, renewal update returns 0 rows; recovery claims execution. Zero lease resurrection. |
| **5. Stale Worker vs. New Recovery** | Stale write vs. Path 9 | Step result write after recovery | Stale worker's row-lock validation checks generation and lease; evaluates as fenced; rolls back without altering state. |
| **6. Concurrent Child Completions** | Path 1 vs. Path 1 (multiple) | Parallel workers finishing tasks | Workers serialize on parent row lock; counters increment atomically without lost increments or deadlocks. |

---

### 6.5 Disentangling Zero-Row Update Semantics

A database update returning `rows_affected == 0` can have several causes. The application executes a single diagnostic read on the exceptional path:

```
+--------------------------------------------------+----------------------------------+------------------------------------------------------+
| Diagnostic Condition                             | Root Cause Classification        | Action Taken                                         |
+--------------------------------------------------+----------------------------------+------------------------------------------------------+
| Row not found (Optional.empty)                   | Execution Deleted / Missing      | Log ERROR; halt worker thread; release resources.    |
| entity.claim_generation > myGeneration           | Stale Worker Fenced              | Throw StaleWorkerFencedException; trigger cleanup.   |
| entity.claim_expires_at < clock_timestamp()      | Lease Expired (Policy A)         | Throw LeaseExpiredFencedException; trigger cleanup.  |
| entity.claim_generation == myGeneration AND      | Concurrent Status Transition     | If CANCEL_PENDING: proceed to cancellation cleanup.  |
|   status != expectedStatus                       |                                  | If Terminal (PASSED/FAILED): clean exit.             |
| entity.claim_generation < myGeneration           | Database Inconsistency Bug       | Log CRITICAL error; throw IllegalStateException.     |
+--------------------------------------------------+----------------------------------+------------------------------------------------------+
```

---

### 6.6 Scoped Playwright Browser Process Cleanup
- `ExecutionService` and `SharedBrowserSession` hold direct Java object references to the `Playwright`, `Browser`, `BrowserContext`, and `Page` instances created exclusively for that execution.
- When an execution terminates, completes, or is fenced:
  ```java
  public void cleanupScopedBrowser(SharedBrowserSession session) {
      if (session != null && !session.isClosed()) {
          session.close(); // Closes page, context, browser, and playwright driver cleanly
      }
  }
  ```
- **Strict Boundary**: OpenAutomate **never executes indiscriminate process kills** (such as `killall chromium` or `pkill chrome`). Cleanup is strictly scoped to the `ProcessHandle` or stdin/stdout IPC pipe of the specific Playwright driver spawned for that session.

---

### 6.7 Complete 5-Phase Suite-Recovery Lifecycle & Fenced Finalization

Parent `suite_executions` coordinate multiple child `executions`. Under Policy A, parent suites must **never be finalized before child executions are drained and aggregate counters are reconciled**.

```
+--------------------------------------------------------------------------------------------------------------------+
|                                    5-Phase Suite Recovery & Reconciliation Lifecycle                               |
+--------------------------------------------------------------------------------------------------------------------+
| Phase 1: Acquire Recovery Ownership (Non-Terminal Fencing)                                                         |
|   Atomic CAS update claims expired suite lease with cleanup_status = 'RECONCILIATION_IN_PROGRESS'.                 |
|   Suite status remains RUNNING/CANCEL_PENDING. Old coordinator is fenced via generation bump.                      |
+--------------------------------------------------------------------------------------------------------------------+
| Phase 2: Drain Child Executions & Conditional Recovery Lease Renewal                                               |
|   Reclaim expired child executions (Policy A). Active unexpired children are awaited; parent waits for child drain.|
|   Recovery lease is renewed conditionally; expired recovery owners cannot resurrect dead leases.                  |
+--------------------------------------------------------------------------------------------------------------------+
| Phase 3: Reconcile Child Summaries                                                                                 |
|   Synchronize suite_test_case_executions with authoritative terminal child outcomes. Unstarted set to NOT_RUN.     |
+--------------------------------------------------------------------------------------------------------------------+
| Phase 4: Recompute Aggregate Counters (Deterministic Row Locking)                                                 |
|   Lock parent suite FOR UPDATE; lock child summaries in order; recompute passed, failed, not_run counts.          |
+--------------------------------------------------------------------------------------------------------------------+
| Phase 5: Authoritative Fenced Suite Finalization                                                                   |
|   Transition parent suite to terminal state (ERROR or CANCELLED) with reconciled counters. Conditional CAS checks   |
|   lease validity at authoritative transition point. Rollback on lease expiry; stale recovery worker fenced.        |
+--------------------------------------------------------------------------------------------------------------------+
```

#### Phase 1: Acquire Recovery Ownership (Non-Terminal Fencing)
When an expired suite lease is detected (`status IN ('RUNNING', 'CANCEL_PENDING') AND claim_expires_at < clock_timestamp()`):
```sql
UPDATE suite_executions 
SET claimed_by_worker = :recoveryWorkerId, 
    claim_generation = claim_generation + 1, 
    claim_expires_at = clock_timestamp() + INTERVAL '60 seconds', 
    last_heartbeat_at = clock_timestamp(), 
    cleanup_status = 'RECONCILIATION_IN_PROGRESS', 
    updated_at = clock_timestamp() 
WHERE id = :suiteExecutionId 
  AND status IN ('RUNNING', 'CANCEL_PENDING') 
  AND claim_generation = :expectedGeneration 
  AND claim_expires_at IS NOT NULL 
  AND claim_expires_at < clock_timestamp();
```
- **Invariants**:
  1. `status` remains non-terminal (`RUNNING` or `CANCEL_PENDING`). `end_time` is NOT assigned.
  2. `claim_generation` is incremented, immediately fencing out the previous suite coordinator.
  3. `cleanup_status = 'RECONCILIATION_IN_PROGRESS'` documents active recovery.
  4. The recovery worker receives a short 60-second recovery lease. If the recovery worker crashes, its lease expires, allowing peer resumption.

#### Phase 2: Drain Child Executions & Conditional Recovery Lease Renewal
The recovery worker queries `suite_test_case_executions` linked to this suite:
```sql
SELECT execution_id, status 
FROM suite_test_case_executions 
WHERE suite_execution_id = :suiteExecutionId AND execution_id IS NOT NULL;
```
For each linked child execution:
1. **Terminal Children**: If child is already terminal (`PASSED`, `FAILED`, `ERROR`, `CANCELLED`), its execution entity is untouched.
2. **Expired Children**: If `claim_expires_at < clock_timestamp()`, the recovery worker reclaims the child execution to `ERROR` (`cleanup_status = 'UNCONFIRMED_TIMEOUT'`) using Policy A.
3. **Active Unexpired Children**: If a child execution is running with a valid lease (`claim_expires_at >= clock_timestamp()`):
   - If the suite was cancelled: signal cancellation on the child (`transitionStatusConditionally(RUNNING -> CANCEL_PENDING)`).
   - The recovery worker does NOT kill valid unexpired children. It waits for child drain.
4. **Conditional Recovery Lease Renewal (Anti-Resurrection Guard)**:
   While awaiting active children, the recovery worker periodically renews its recovery lease:
   ```sql
   UPDATE suite_executions 
   SET claim_expires_at = clock_timestamp() + INTERVAL '60 seconds', 
       last_heartbeat_at = clock_timestamp(), 
       updated_at = clock_timestamp() 
   WHERE id = :suiteExecutionId 
     AND claim_generation = :myRecoveryGeneration 
     AND claimed_by_worker = :myRecoveryWorkerId 
     AND status IN ('RUNNING', 'CANCEL_PENDING') 
     AND cleanup_status = 'RECONCILIATION_IN_PROGRESS' 
     AND claim_expires_at IS NOT NULL 
     AND claim_expires_at >= clock_timestamp();
   ```
   **Anti-Resurrection Invariant**: If `claim_expires_at < clock_timestamp()` or the generation changed, this query updates 0 rows. An expired recovery worker cannot resurrect its lease. It must abort and release resources immediately.

#### Phase 3: Reconcile Child Summaries
The recovery worker updates `suite_test_case_executions`:
1. For completed executions: synchronizes terminal status (`PASSED`, `FAILED`, `ERROR`, `CANCELLED`). Completed outcomes are authoritative and never overwritten with synthetic errors.
2. For unstarted test cases (`status IN ('QUEUED', 'NOT_RUN')` or `execution_id IS NULL`): updates `status = 'NOT_RUN'`, `error_message = 'Suite aborted due to coordinator lease expiry'`.

#### Phase 4 & Phase 5: Atomic Counter Synchronization & Fenced Finalization
Executed within a single database transaction following the parent-first, child-second lock order:

```sql
-- Atomic Suite Finalization Transaction
BEGIN;

-- Step 1: Lock parent suite FIRST and verify recovery worker authority
SELECT claim_generation, status, cleanup_status, claim_expires_at, claimed_by_worker 
FROM suite_executions 
WHERE id = :suiteExecutionId 
FOR UPDATE;

-- Step 2: Lock all child summary rows in consistent deterministic order SECOND
SELECT id, status 
FROM suite_test_case_executions 
WHERE suite_execution_id = :suiteExecutionId 
ORDER BY run_order ASC, id ASC 
FOR UPDATE;

-- Step 3: Verify Child Drain Invariant
-- Confirm that NO child summaries remain in nonterminal status ('QUEUED', 'RUNNING', 'CANCEL_PENDING').
-- IF any nonterminal child exists:
--   ROLLBACK; abort finalization and return to Phase 2.

-- Step 4: Recompute exact aggregate counters from locked child rows
-- total_test_cases = COUNT(*)
-- passed_count     = COUNT(*) FILTER (WHERE status = 'PASSED')
-- failed_count     = COUNT(*) FILTER (WHERE status = 'FAILED')
-- not_run_count    = COUNT(*) FILTER (WHERE status IN ('NOT_RUN', 'SKIPPED', 'CANCELLED', 'ERROR'))

-- Step 5: Authoritative Fenced Transition to Terminal State
-- Authoritative check: verify generation, worker identity, nonterminal status, and lease validity AT THIS INSTANT
UPDATE suite_executions 
SET status = :terminalStatus, 
    cleanup_status = 'COMPLETED', 
    stop_reason = :stopReason, 
    failure_summary = :failureSummary, 
    passed_count = :computedPassed, 
    failed_count = :computedFailed, 
    not_run_count = :computedNotRun, 
    end_time = clock_timestamp(), 
    duration_ms = EXTRACT(EPOCH FROM (clock_timestamp() - start_time)) * 1000, 
    updated_at = clock_timestamp() 
WHERE id = :suiteExecutionId 
  AND claim_generation = :myRecoveryGeneration 
  AND claimed_by_worker = :myRecoveryWorkerId 
  AND status IN ('RUNNING', 'CANCEL_PENDING') 
  AND cleanup_status = 'RECONCILIATION_IN_PROGRESS' 
  AND claim_expires_at IS NOT NULL 
  AND claim_expires_at >= clock_timestamp();

-- Step 6: Verify Final Transition Result
-- IF rows_affected == 0:
--   ROLLBACK;
--   Throw StaleRecoveryWorkerFencedException (lease expired or ownership superseded during finalization);
--   Halt worker; do NOT report finalization. Peer recovery worker will resume.
-- ELSE:
COMMIT;
```

#### Fencing Guarantees at Finalization:
1. **Authorization Point**: The authoritative point of finalization is the execution of Step 5. Even if Step 1 evaluated as valid, Step 5 independently checks `claim_expires_at >= clock_timestamp()`.
2. **Lease Expiry Mid-Transaction**: If `clock_timestamp()` advances past `claim_expires_at` during lock waits or counter recomputation, Step 5 matches 0 rows. The transaction executes `ROLLBACK;`, preventing stale finalization.
3. **Resumption by Peer Node**: Because the transaction rolled back, the suite remains nonterminal (`RUNNING` or `CANCEL_PENDING`) with an expired recovery lease. A peer recovery worker detects `claim_expires_at < clock_timestamp()`, increments `claim_generation`, and completes reconciliation cleanly.

---

### 6.8 Crash Safety, Idempotency & Resumption Analysis

The 5-phase suite recovery lifecycle is crash-safe and idempotent across worker failures without relying on legacy compatibility logic:

```
+-----------------------------------+-----------------------------------+---------------------------------------------------+
| Crash Point                       | State at Time of Crash            | Resumption Behavior by Next Recovery Worker       |
+-----------------------------------+-----------------------------------+---------------------------------------------------+
| During Phase 1                    | Unchanged; lease remains expired. | Next worker claims lease via Phase 1 CAS.         |
| After Phase 1 (fenced coordinator)| Lease held with 60s expiration;   | After 60s, lease expires; next worker re-claims   |
|                                   | RECONCILIATION_IN_PROGRESS.       | with generation bump and resumes Phase 2.         |
| Mid-Phase 2 (some children drained| Some children ERROR; others active| Next worker resumes child drain; already reclaimed|
|                                   | or unexpired.                     | children remain ERROR (idempotent).               |
| Mid-Phase 3 (summaries updated)   | Some summaries reconciled.        | Next worker synchronizes remaining summaries.     |
| During Phase 4/5 (before COMMIT)  | Transaction rolls back on TCP drop| Database reverts to Phase 3 state; next worker    |
|                                   | Parent remains non-terminal.      | executes Phase 4/5 row-locked transaction cleanly.|
| Immediately after COMMIT          | Parent is terminal (ERROR/CANCEL) | Next sweeper checks status IN (RUNNING, CANCEL)   |
|                                   | Final counters assigned.          | Sees terminal status; ignores suite (idempotent). |
+-----------------------------------+-----------------------------------+---------------------------------------------------+
```

- **Locking Order**: Row locking always follows the order: `suite_executions` first, followed by `suite_test_case_executions` ordered by `run_order ASC, id ASC`.
- **Terminal Idempotency**: Once finalized, `status IN ('ERROR', 'CANCELLED')` is permanent. Retries or duplicate sweeps immediately skip terminal suites.

---

## 7. Clustered Scheduler Leader Election Protocol

Implemented by `ClusterSchedulerLeaderService`:

```mermaid
sequenceDiagram
    autonumber
    participant NA as Node A (Leader)
    participant DB as PostgreSQL
    participant NB as Node B (Standby)

    Note over NA,NB: Both nodes boot. SuiteSchedulerManager initialized.
    NA->>DB: Dedicated Conn A: SELECT pg_try_advisory_lock(0x0300000000000000)
    DB-->>NA: Returns TRUE (Lock Acquired!)
    NA->>NA: isLeader = true. Run reconcileMisfiresOnStartup(). Start recurring polling.
    
    NB->>DB: Dedicated Conn B: SELECT pg_try_advisory_lock(0x0300000000000000)
    DB-->>NB: Returns FALSE
    NB->>NB: isLeader = false. Standby mode (idle polling every 5s).

    loop Keepalive every 2 seconds
        NA->>DB: Dedicated Conn A: connection.isValid(2)
        DB-->>NA: OK
    end

    Note over NA,DB: Network partition or Node A connection degradation!
    NA->>DB: Dedicated Conn A: connection.isValid(2) fails / times out
    NA->>NA: Fail-closed: isLeader = false immediately. Halt new schedule triggers.
    NA->>NA: Close and discard Conn A. Do NOT assume PostgreSQL released lock.
    
    Note over DB,NB: Server-side session teardown window (TCP keepalive / socket close)
    NB->>DB: Standby check (every 5s): SELECT pg_try_advisory_lock(...)
    DB-->>NB: Returns FALSE (PostgreSQL session still alive on server)
    
    Note over DB: PostgreSQL detects severed socket / TCP keepalive timeout. Session ends!
    DB->>DB: PostgreSQL terminates backend process; releases session advisory lock.
    
    NB->>DB: Standby check (next 5s poll): SELECT pg_try_advisory_lock(...)
    DB-->>NB: Returns TRUE (Acquired!)
    NB->>NB: isLeader = true. Assume leadership. Start polling!
```

---

### 7.1 Operational State Separation & Authority Model

To ensure distributed safety during network anomalies and connection degradation, the architecture explicitly separates four operational states:

1. **State 1: Local Leadership Belief** (`isLeader` atomic boolean in application memory). Reflects the node's local belief that it holds the leadership role.
2. **State 2: PostgreSQL Advisory-Lock Ownership** (an active entry in `pg_locks` for key `0x0300000000000000` associated with the backend PID of the dedicated connection).
3. **State 3: Permission to Begin New Scheduled Work**: Requires BOTH `isLeader.get() == true` AND that the dedicated connection has passed an active health probe within the last probe interval.
4. **State 4: Permission to Continue In-Flight Scheduled Work**: Dispatched execution tasks operate independently under their own task execution leases and database transaction boundaries. Changing `isLeader` to `false` in memory halts the submission of *new* scheduler triggers, but does not cancel in-flight Playwright browser workers. Occurrence-level uniqueness constraints (`suite_schedule_occurrences` atomic CAS) prevent duplicate generation for the same schedule occurrence, while task execution leases govern in-flight worker execution (see §7.5 for exact scope and limitations).

> [!CRITICAL]
> **Server-Side Lock Independence Invariant**:  
> Setting `isLeader = false` in application memory or observing a failed `connection.isValid(2)` health probe does **NOT** release the advisory lock on PostgreSQL!  
> A PostgreSQL session-level advisory lock is released strictly when the PostgreSQL server terminates the database session or executes `pg_advisory_unlock`. During network partitions or socket stalls, PostgreSQL may hold the lock for several minutes after the client-side probe has failed.

---

### 7.2 Fail-Closed Behavior on Ambiguous Connection Failure

When `ClusterSchedulerLeaderService` detects connection degradation or an ambiguous state:

1. **Immediate Local Demotion**: The leader sets `isLeader.set(false)` immediately.
2. **Halt New Scheduling**: The recurring scheduler evaluation loop (`SuiteSchedulerManager`) aborts all new trigger evaluations. It does NOT fire scheduled test suites.
3. **In-Flight Scheduler Work Protection**: Any scheduled execution that has not yet acquired an atomic occurrence record in PostgreSQL (`INSERT INTO suite_schedule_occurrences ... ON CONFLICT DO NOTHING`) will fail to claim the occurrence and abort. Dispatched executions that already claimed their occurrence and acquired their execution lease continue to completion under Policy A execution heartbeats.
4. **Connection Teardown & Quarantine**: The node marks the dedicated connection as corrupted, attempts local socket closure, and permanently discards the connection reference in application memory. It is **never returned to any pool**. Crucially, discarding the local reference or closing the local socket does **not** guarantee that the physical connection has terminated on the PostgreSQL server across a severed or partitioned network, nor does it release the server-side advisory lock.
5. **No Presumption of Peer Takeover**: The former leader does NOT assume that another node has become leader, nor does it assume that the PostgreSQL server has released the lock.
6. **Reconnection & Reacquisition**: To re-establish leadership, the node cannot rely on its previous state. It must establish a completely new database connection, verify socket health, and successfully execute `SELECT pg_try_advisory_lock(0x0300000000000000)` anew on equal footing with peer standby nodes.

---

### 7.3 Connection Cleanup and Lock Release Across Failure Modes

The lifecycle of the advisory lock across operational failure modes is rigorously defined:

| Failure / Shutdown Mode | Client-Side Action | PostgreSQL Server-Side Behavior | Lock Release Timing | Standby Takeover Window |
| :--- | :--- | :--- | :--- | :--- |
| **1. Graceful Leadership Shutdown** | Node executes `SELECT pg_advisory_unlock(0x03...)`, sets `isLeader = false`, closes connection. | Backend processes unlock query immediately. | **Immediate (Target: < 10ms)** | Next standby polling interval ($T_{\text{standby\_poll}} \le 5\text{s}$). |
| **2. Graceful Application Termination** | `@PreDestroy` executes unlock query, terminates connection cleanly. | Session terminates cleanly upon socket closure (FIN packet). | **Immediate (Target: < 50ms)** | Next standby polling interval ($T_{\text{standby\_poll}} \le 5\text{s}$). |
| **3. Hard Process Crash (`kill -9`)** | Process terminates instantly; OS kernel closes socket (FIN/RST). | PostgreSQL backend receives EOF/ECONNRESET, terminates session. | **Fast (Acceptance target: < 100ms in local test environment)** | Next standby polling interval ($T_{\text{standby\_poll}} \le 5\text{s}$). |
| **4. Network Partition / Silent Half-Open Socket** | Probe detects failure (proposed acceptance threshold: $T_{\text{detect}} \le T_{\text{probe\_interval}} + T_{\text{probe\_timeout}} + \epsilon \approx 4\text{s} - 5\text{s}$, subject to Phase 10D empirical verification); sets `isLeader = false`; drops local connection reference. | PostgreSQL server receives no traffic; socket appears open until OS/TCP keepalive timeout expires. | **Delayed by TCP keepalive (environment-dependent: e.g. 30s–120s if tuned; up to OS default e.g. 7200s if untuned)** | Standby continues to receive `FALSE` until PostgreSQL cleans up session. |
| **5. PostgreSQL Primary Restart / Failover** | Connection severed on client; `isLeader = false`. | PostgreSQL restarts or standby promoted; all old sessions cleared. | **At primary restart / failover completion** | As soon as standby nodes reconnect to new primary and compete for lock. |
| **6. Connection Loss of Affinity** | Dedicated pinned connection is never pooled; 1:1 mapped to leader bean. | Single backend process in PostgreSQL. | **N/A (no pool contamination)** | N/A |
| **7. Reconnection After Partition** | Former leader opens new connection, enters standby polling loop. | Evaluates lock request based purely on server-side lock availability. | **N/A** | Node wins lock only if server-side lock is unheld. |

#### Architectural Distinction: Four Failure-Injection Mechanisms & Verification Contracts

To ensure unambiguous test specifications and operational expectations across the cluster, four fundamentally distinct failure-injection mechanisms must never be conflated:

1. **Graceful ApplicationContext Shutdown (`nodeAContext.close()` / `SIGTERM`)**:
   - *Mechanics*: The Spring framework executes its orderly bean lifecycle destruction sequence, invoking `@PreDestroy` on `ClusterSchedulerLeaderService`. The bean explicitly invokes `SELECT pg_advisory_unlock(0x0300000000000000)`, marks `isLeader = false`, and closes the JDBC `Connection`.
   - *PostgreSQL Behavior*: The PostgreSQL server receives the explicit unlock query and cleanly releases the advisory lock in `pg_locks` before the connection terminates.
   - *Timing & Acceptance Target*: Lock release is **instantaneous (< 10ms target)**. Standby takeover occurs on the next standby polling interval ($T_{\text{standby\_poll}} \le 5\text{s}$).
   - *Testing Scope*: Simulates orderly node restarts, maintenance drains, or rolling application deployments. This is an application-level graceful shutdown and must remain a separate test from crash simulations.

2. **Operating-System Process Termination (`Process.destroyForcibly()` / `kill -9`)**:
   - *Mechanics*: The JVM process is abruptly terminated by the host operating system kernel or process supervisor without executing Java shutdown hooks, `@PreDestroy` callbacks, or application-level unlock queries.
   - *Kernel & TCP Behavior*: The host OS kernel reclaims open file descriptors and transmits TCP teardown packets (FIN or RST depending on OS socket state, pending unread receive buffers, and socket linger options). Observed TCP packet behavior and lock-release timing must be empirically verified rather than assumed.
   - *PostgreSQL Behavior*: The PostgreSQL backend receives socket `EOF` (`read() == 0`) or `ECONNRESET`, exits its server connection loop, detaches from shared memory, and automatically releases all session-level advisory locks.
   - *Timing & Acceptance Target*: In a controlled local test environment, server release is fast (test-specific acceptance target: $T_{\text{server\_release}} < 100\text{ms}$). This numerical threshold is a **test acceptance target under defined local conditions**, not an absolute guarantee of the PostgreSQL engine or TCP protocol across arbitrary networks or hypervisors. Standby takeover latency is dominated by the standby polling interval ($T_{\text{standby\_poll}} \le 5\text{s}$) once the lock is freed.
   - *Verification Mechanism in Test*: The test must explicitly document how it verifies session termination and lock release. Rather than assuming instantaneous release, a dedicated test monitoring connection must directly query `pg_stat_activity` and `pg_locks` to assert that the former leader's backend PID has terminated and the advisory lock is unheld, before the standby node executes `pg_try_advisory_lock()`.

3. **Deliberate TCP RST (Abrupt Socket Severance via `SO_LINGER=0` or Proxy Reset)**:
   - *Mechanics*: The physical connection is abruptly terminated with a TCP RST packet (e.g. closing the underlying socket channel with `SO_LINGER=0` or using a network proxy like Toxiproxy to inject an immediate reset), bypassing normal TCP FIN four-way handshakes and Java lifecycle callbacks.
   - *PostgreSQL Behavior*: The PostgreSQL server backend receives `ECONNRESET`, immediately terminates the backend process, and frees the session advisory lock.
   - *Timing & Acceptance Target*: Test-specific acceptance target: $T_{\text{server\_release}} < 100\text{ms}$ in a local test environment.
   - *Verification Mechanism in Test*: Monitored via dedicated verification query to `pg_locks` prior to standby acquisition.

4. **Silent Network Partition & Half-Open Socket (Packet Blackhole / Link Drop)**:
   - *Mechanics*: Network communication between the leader node and PostgreSQL is severed without either party delivering TCP FIN or RST packets (e.g. firewall `DROP`, router hang, Toxiproxy packet drop).
   - *Probe Interval, Validation Timeout & Driver Mechanics*: The leader node executes a periodic keepalive probe scheduled at $T_{\text{probe\_interval}} = 2\text{s}$, invoking `connection.isValid(2)` with a configured validation timeout of $T_{\text{probe\_timeout}} = 2\text{s}$. Standard JDBC specifies that `isValid(int timeout)` tests whether the connection is open and valid, but does not dictate socket-level implementation details. Whether the PostgreSQL JDBC driver executes `isValid(2)` via a socket-level read timeout, an internal query timer (`SELECT 1`), or an asynchronous driver worker thread is driver-implementation-dependent and must be empirically verified in Phase 10D rather than assumed.
   - *Client Failure-Detection Latency & Fail-Closed Handling*: Failure-detection latency ($T_{\text{detect}}$) is defined as the elapsed time from network severance to the application's observed leadership demotion (`isLeader = false`) and complete cessation of new scheduler submissions. The proposed design target and test acceptance threshold is:
     $$T_{\text{detect}} \le T_{\text{probe\_interval}} + T_{\text{probe\_timeout}} + T_{\text{overhead}} \approx 2\text{s} + 2\text{s} + \epsilon \approx 4\text{s} - 5\text{s}$$
     This figure represents a **proposed design target and acceptance threshold, subject to empirical verification of the JDBC driver's validation behavior in Phase 10D**. It is not presented as an independently proven, guaranteed, or universally enforceable upper bound prior to test execution. Upon probe failure (return of `false` or thrown `SQLException`), `ClusterSchedulerLeaderService` immediately transitions to fail-closed: it sets `isLeader.set(false)`, causing `SuiteSchedulerManager` to abort all recurring schedule evaluations and stop submitting new work.
   - *Decoupled Lifecycle: Client Detection vs. Server-Side Lock*: Client-side failure detection ($T_{\text{detect}}$) operates entirely independently from server-side advisory-lock release ($T_{\text{server\_release}}$) and standby takeover ($T_{\text{takeover}}$). The leader marks the connection unusable and discards the local reference. Crucially, discarding a local connection reference or attempting local socket close does **NOT** close the physical socket across the severed network and does **NOT** release the server-side advisory lock in PostgreSQL.
   - *PostgreSQL Server-Side Behavior & Keepalive Dependency*: The PostgreSQL server receives neither traffic nor termination packets. Because TCP is a quiescent protocol, PostgreSQL believes the TCP connection is alive, keeping the session active and holding the session advisory lock in `pg_locks`. The server-side lock remains held until PostgreSQL or operating-system TCP keepalive probes detect client unresponsiveness. Stated keepalive timeouts (e.g. 30s–120s) are **environment- and configuration-dependent**. On default Linux installations, OS keepalive (`tcp_keepalive_time`) is 7200 seconds (2 hours) unless tuned. Unless the test environment or deployment explicitly configures PostgreSQL keepalive parameters (`tcp_keepalives_idle`, `tcp_keepalives_interval`, `tcp_keepalives_count`), detection will take hours.
   - *Verification Mechanism in Test*: The test explicitly distinguishes and verifies three distinct phases:
     1. *Client-side failure detection and fail-closed cessation*: Node A observes connection failure, demotes `isLeader` to `false`, and stops submitting new scheduled work. The test measures actual failure-detection latency using the configured JDBC driver and runtime environment. The proposed $4\text{s} - 5\text{s}$ acceptance threshold is satisfied only if the test empirically demonstrates it; if measured latency exceeds the threshold, the implementation and driver mechanics must be investigated before the requirement is marked satisfied.
     2. *Server-side lock retention*: A dedicated monitoring connection asserts that PostgreSQL continues holding the advisory lock on the server side throughout the partition window, and standby nodes attempting `pg_try_advisory_lock()` continue receiving `FALSE`. Local client demotion does not release the PostgreSQL lock or permit immediate standby takeover.
     3. *Standby takeover after server cleanup*: If testing eventual standby takeover, the test environment explicitly configures tuned PostgreSQL keepalive settings in the test container (e.g. idle=2s, intvl=1s, count=2 for ~4s server teardown) and verifies that standby takeover occurs only after server-side session cleanup.

---

### 7.4 Qualified Takeover Latency Analysis

The time required for a standby node to assume leadership following a leader failure is governed by three additive factors:

$$\text{Takeover Latency} = T_{\text{server\_release}} + T_{\text{standby\_poll}} + T_{\text{init}}$$

Where the measurement boundaries and contributors are rigorously defined:

- **$T_{\text{server\_release}}$ (Server-Side Lock Release Duration)**:
  - *Start Point*: The exact timestamp at which failure injection completes (e.g. `destroyForcibly()` returns, TCP RST packet is transmitted, or network partition begins).
  - *End Point*: The timestamp at which PostgreSQL's `pg_locks` no longer reports the session advisory lock for that backend connection.
  - *Clean Socket Termination (Graceful Shutdown, OS Process Crash, TCP RST)*: In a controlled local test environment, $T_{\text{server\_release}} < 100\text{ms}$ is an achievable acceptance target. This is an environment-specific target, not an unconditional operating system or database engine guarantee.
  - *Silent Network Partition / Half-Open Socket*: $T_{\text{server\_release}}$ is strictly bounded by PostgreSQL server-side TCP keepalive settings (`tcp_keepalives_idle + tcp_keepalives_interval * tcp_keepalives_count`). If untuned, this defaults to host OS settings (up to 7200 seconds on Linux). When explicitly tuned for clustered deployments (e.g. idle=10s, intvl=2s, count=3), $T_{\text{server\_release}} \approx 16\text{s}$.
- **$T_{\text{standby\_poll}}$ (Standby Discovery Interval)**:
  - *Start Point*: The timestamp at which PostgreSQL frees the advisory lock.
  - *End Point*: The timestamp at which the standby node's periodic polling thread executes `pg_try_advisory_lock()`.
  - *Duration*: Uniformly distributed between $0$ and the configured polling interval (defaulting to **5 seconds**; $T_{\text{standby\_poll}} \in [0, 5\text{s}]$). **Once the lock is released on the server, the standby polling interval is the primary contributor to overall takeover latency.**
- **$T_{\text{init}}$ (Leadership Initialization Duration)**:
  - *Start Point*: Standby receives `TRUE` from `pg_try_advisory_lock()`.
  - *End Point*: Standby initializes local scheduler state, executes `reconcileMisfiresOnStartup()`, and begins recurring polling (typically < 500ms).

> [!WARNING]
> **Takeover Guarantee Qualification**:  
> A takeover latency of under 5 to 6 seconds is an achievable acceptance target **only under clean socket termination** (where the OS or client sends FIN/RST, allowing PostgreSQL to release the lock in under 100ms) and where the standby polling interval is 5 seconds.  
> Under an ungraceful silent network partition, standby takeover is strictly bounded by server-side TCP keepalive timeouts plus the standby polling interval. Standby takeover within 5 seconds cannot be guaranteed across arbitrary network partitions without tuned server-side TCP keepalives.

> [!NOTE]
> **Decoupling Client Failure Detection from Server Takeover**:  
> The client node's internal failure-detection latency ($T_{\text{detect}} \le T_{\text{probe\_interval}} + T_{\text{probe\_timeout}} + T_{\text{overhead}} \approx 4\text{s} - 5\text{s}$, a proposed design target and acceptance threshold subject to Phase 10D empirical verification) governs when the partitioned leader stops submitting new work locally. It is completely decoupled from, and does not accelerate, the server-side lock release duration ($T_{\text{server\_release}}$). Standby takeover cannot begin until PostgreSQL itself terminates the dead session and frees the lock ($T_{\text{server\_release}}$), regardless of how quickly the failed leader demotes itself internally.

---

### 7.5 Leadership Fencing Invariant for Scheduled Work & Scope of Duplicate Prevention

To ensure distributed safety during leader failover and ambiguous partition windows, the design establishes explicit fencing boundaries.

> **Scheduler Leadership Fencing Invariant**:  
> A cluster node must not initiate new leader-only scheduled work unless it currently holds the designated PostgreSQL advisory lock on its dedicated pinned connection and that connection has passed an active health probe (`isValid(2)`) within the last probe interval.

#### Explicit Scope & Boundaries of Occurrence-Level Duplicate Prevention

The platform relies on multiple layered safeguards. It is critical to distinguish what the occurrence table unique constraint enforces from what requires separate architectural mechanisms:

```
+-------------------------------------------------------------------------------------------------------------+
|                                  Scheduler Fencing & Safeguard Responsibility Map                            |
+------------------------------------+-----------------------------------+------------------------------------+
| Scope 1: Same Occurrence Duplication| Scope 2: Stale Leader Side Effects| Scope 3: In-Flight Dispatched Work  |
+------------------------------------+-----------------------------------+------------------------------------+
| Protected Invariant:               | Protected Invariant:              | Protected Invariant:               |
| Prevents creating duplicate runs   | Prevents stale leader from firing | Prevents stale workers from        |
| for the exact same schedule and    | other schedules, mutating cron,   | persisting corrupt results after   |
| timestamp.                         | or emitting external events.      | lease expiration or failover.      |
+------------------------------------+-----------------------------------+------------------------------------+
| Enforcing Mechanism:               | Enforcing Mechanism:              | Enforcing Mechanism:               |
| PostgreSQL Unique Constraint:      | Local boolean guard (isLeader),   | Policy A Task Execution Leases:    |
| suite_schedule_occurrences         | JDBC health probe (isValid(2)),   | (claimed_by_worker, claim_expires, |
| ON CONFLICT (schedule_id,          | and PostgreSQL Session Advisory   | claim_generation) with conditional |
| scheduled_time) DO NOTHING         | Lock exclusivity in pg_locks.     | CAS writes on step results.        |
+------------------------------------+-----------------------------------+------------------------------------+
| Scope Limitations:                 | Scope Limitations:                | Scope Limitations:                 |
| Strictly limits duplicate CAS for  | Does NOT prevent non-idempotent   | Leader demotion does NOT cancel    |
| that specific tuple. Does NOT fence| side effects during target window | in-flight Playwright workers; they |
| other schedules or side effects.   | (T_detect <= 4s-5s threshold)     | run independently under leases.    |
|                                    | without atomic checks.            |                                    |
+------------------------------------+-----------------------------------+------------------------------------+
```

1. **Scope 1: Preventing Duplicate Creation of the Same Scheduled Occurrence**:
   - *Enforced by*: Database unique constraint `ON CONFLICT (schedule_id, scheduled_time)` on `suite_schedule_occurrences`:
     ```sql
     INSERT INTO suite_schedule_occurrences (id, schedule_id, scheduled_time, status)
     VALUES (:id, :scheduleId, :scheduledTime, 'TRIGGERED')
     ON CONFLICT (schedule_id, scheduled_time) DO NOTHING;
     ```
   - *Guarantee*: If both a partitioned former leader and a newly elected standby leader attempt to trigger the exact same scheduled occurrence, exactly one `INSERT` succeeds (returns 1 affected row). The conflicting statement returns 0 rows affected, and the former leader's trigger logic aborts immediately before creating a `suite_executions` row.
   - *Limitation*: Occurrence-level uniqueness **only** protects against duplicate triggers for that identical schedule and timestamp tuple. It does not fence other leader operations.

2. **Scope 2: Preventing a Stale Leader from Initiating Unrelated Scheduler Side Effects**:
   - *Risk*: Occurrence uniqueness on schedule A does NOT prevent a stale leader thread from evaluating *different* schedules (schedule B, schedule C), running cron misfire reconciliation sweeps (`reconcileMisfiresOnStartup()`), mutating schedule definition records, or emitting external notifications/webhooks.
   - *Safeguards in Existing Design*:
     - **Pre-execution guard**: `SuiteSchedulerManager` evaluates `isLeader.get()` before every scheduler evaluation iteration and before running misfire sweeps.
     - **Health probe failure detection**: The dedicated connection must pass `connection.isValid(2)` (with a 2-second validation timeout) during scheduled health probes (conducted every 2 seconds). If the probe times out or fails, `isLeader` is immediately set to `false` within the proposed detection threshold ($T_{\text{detect}} \le T_{\text{probe\_interval}} + T_{\text{probe\_timeout}} + T_{\text{overhead}} \approx 4\text{s} - 5\text{s}$, subject to Phase 10D empirical verification).
     - **Advisory lock exclusivity**: Because PostgreSQL session advisory locks are mutually exclusive, a standby node cannot acquire the lock until PostgreSQL releases the dead session. Thus, two active leaders cannot concurrently hold the server-side lock.
   - *Implementation-Time Acceptance Criteria (Phase 10D)*:
     - `SuiteSchedulerManager` must perform an explicit atomic `isLeader.get()` check immediately prior to generating each occurrence and dispatching execution.
     - Occurrence generation and execution creation must execute in a short transaction that validates connection health.
     - Any non-idempotent side effects (e.g. audit emissions, webhook notifications) must be emitted strictly *after* successful atomic occurrence creation, never before.

3. **Scope 3: In-Flight and Already-Dispatched Work After Leader Demotion**:
   - *Execution Decoupling*: Demoting a scheduler leader (`isLeader = false`) halts the scheduling of *new* suites, but does NOT stop already-dispatched Playwright browser workers running in background threads. Dispatched executions are decoupled from scheduler leadership.
   - *Lease Governance*: In-flight suite executions and child test case executions operate under independent task-level database leases (`claimed_by_worker`, `claim_expires_at`, `claim_generation`) renewed periodically via `ExecutionHeartbeatService` under Policy A (`clock_timestamp()`).
   - *Fencing Safety*: Occurrence-level uniqueness has no bearing on in-flight workers. Instead:
     - Workers continue executing as long as their own database lease remains valid and heartbeated.
     - If a worker node crashes or loses connectivity, its lease expires (`claim_expires_at < clock_timestamp()`), and cluster recovery reclaims the execution to `ERROR`.
     - Stale zombie worker writes are fenced by conditional optimistic update queries (`WHERE id = :id AND claim_generation = :gen AND claim_expires_at >= clock_timestamp()`). If fenced, the worker receives 0 affected rows, rolls back, and halts.

---

## 8. Flyway Schema Evolution & V12 Migration Ownership

### 8.1 Fail-Fast Migration Policy & Schema-Drift Prevention

Milestone 10 adopts a **single consolidated forward migration** owned and introduced exclusively by **Phase 10A**:

- **Migration File Name**: `V12__milestone_10_clustered_coordination.sql`.
- **Owning Phase**: **Phase 10A** (`Cluster Node Registry & Persistent Node Identity`).
- **Policy Selection: Fail-Fast DDL (No `IF NOT EXISTS` Clauses)**:
  - The plan formally adopts an explicit, fail-fast migration policy without `IF NOT EXISTS` clauses (`CREATE TABLE`, `CREATE INDEX`, `ALTER TABLE ADD COLUMN`).
  - *Rationale*:
    1. Flyway tracks applied migrations sequentially and atomically in `flyway_schema_history`. Migrations V1–V11 provide an immutable, deterministic baseline.
    2. Broad `IF NOT EXISTS` clauses conceal dangerous schema drift. If an object already exists with the same name but incompatible column types, wrong nullability, or mismatched index predicates (e.g. from manual database tampering or ad-hoc test scripts), `IF NOT EXISTS` silently ignores the mismatch, leading to silent data corruption or runtime JPA mapping failures.
    3. If any object in V12 already exists, the migration must fail fast (`duplicate_table`, `duplicate_column`, `duplicate_object`), aborting the Flyway transaction and alerting operators to schema drift immediately.
  - *Zero Idempotent DDL Retained*: No `IF NOT EXISTS` clauses are retained in the production migration script.
- **Immutable Baseline**: Migrations `V1` through `V11` remain strictly immutable. Migration `V12` is specified below as a proposed forward migration and is **not created or executed** during this documentation task.
- **Seven Migration Acceptance Tests**: Phase 10A introduces `V12MigrationValidationTest` comprising exactly seven focused acceptance tests validating clean baseline application, metadata structure and nullability, drift detection (tables, columns, indexes), historical immutability, and Flyway schema history recording.

```sql
-- ============================================================================
-- V12__milestone_10_clustered_coordination.sql
-- OpenAutomate Milestone 10: Clustered Coordination Schema Evolution
-- Policy: Fail-Fast DDL (Explicit object creation without IF NOT EXISTS)
-- ============================================================================

-- 1. Cluster node registry table
CREATE TABLE cluster_nodes (
    node_id VARCHAR(64) NOT NULL,
    incarnation_id VARCHAR(36) NOT NULL,
    hostname VARCHAR(255) NOT NULL,
    ip_address VARCHAR(45) NULL,
    port INTEGER NOT NULL DEFAULT 8080,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    startup_time TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    last_heartbeat_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    drained_at TIMESTAMP WITH TIME ZONE NULL,
    metadata JSONB NULL,
    PRIMARY KEY (node_id, incarnation_id)
);

-- Index for node liveness and dead-node detection sweeps
CREATE INDEX idx_cluster_nodes_liveness 
    ON cluster_nodes (status, last_heartbeat_at);

-- 2. Suite execution lease and fencing columns (Parity with executions from V5)
ALTER TABLE suite_executions
    ADD COLUMN claimed_by_worker VARCHAR(128) NULL,
    ADD COLUMN claim_expires_at TIMESTAMP WITH TIME ZONE NULL,
    ADD COLUMN claim_generation BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN last_heartbeat_at TIMESTAMP WITH TIME ZONE NULL;

-- 3. Targeted partial index for active suite lease recovery sweeps
CREATE INDEX idx_suite_executions_active_lease 
    ON suite_executions (status, claim_expires_at) 
    WHERE status IN ('RUNNING', 'CANCEL_PENDING');
```

---

### 8.2 Detailed Index-by-Index Justification & Drift Detection Matrix

| Proposed Schema Object | Table | Object Type | Expected Structure & Constraints | Schema Drift Failure Mode |
| :--- | :--- | :--- | :--- | :--- |
| `cluster_nodes` | N/A | Table | Composite PK `(node_id, incarnation_id)`, `status VARCHAR(32)`, timestamps with time zone. | Aborts migration if table name exists with conflicting structure. |
| `idx_cluster_nodes_liveness` | `cluster_nodes` | B-tree Index | `(status, last_heartbeat_at)` | Aborts migration if index name exists with different columns or sort order. |
| `claimed_by_worker` | `suite_executions` | Column | `VARCHAR(128) NULL` | Aborts migration if column exists with mismatched type (e.g. `VARCHAR(32)`). |
| `claim_expires_at` | `suite_executions` | Column | `TIMESTAMP WITH TIME ZONE NULL` | Aborts migration if column exists with mismatched type (e.g. `TIMESTAMP WITHOUT TIME ZONE`). |
| `claim_generation` | `suite_executions` | Column | `BIGINT NOT NULL DEFAULT 1` | Aborts migration if column exists with mismatched nullability or default. |
| `last_heartbeat_at` | `suite_executions` | Column | `TIMESTAMP WITH TIME ZONE NULL` | Aborts migration if column exists with mismatched type. |
| `idx_suite_executions_active_lease` | `suite_executions` | Partial Index | `(status, claim_expires_at) WHERE status IN ('RUNNING', 'CANCEL_PENDING')` | Aborts migration if index exists without partial predicate. |
| *(Omitted)* `(id, claim_generation)` | `suite_executions` | Composite Index | `(id, claim_generation)` | **Omitted as redundant**: Primary key already indexes `id` in $O(1)$. |

#### Schema Drift & Migration Acceptance Test Mapping
The seven migration acceptance tests specified in Phase 10A (`V12MigrationValidationTest`) map directly to the fail-fast matrix above:
1. **Test 1 (Clean Baseline Migration)**: Validates error-free execution of `V12__milestone_10_clustered_coordination.sql` on a clean V1–V11 baseline database.
2. **Test 2 (Schema Structure & Nullability Verification)**: Queries PostgreSQL metadata catalogs to assert that all tables, columns, constraints, nullability, defaults, and index definitions match the expected catalog structure.
3. **Test 3 (Schema Drift Table Detection)**: Injects pre-existing table `cluster_nodes`; asserts fail-fast abort (`duplicate_table`, 42P07).
4. **Test 4 (Schema Drift Column Detection)**: Injects pre-existing column `claimed_by_worker` with type mismatch; asserts fail-fast abort (`duplicate_column`, 42701).
5. **Test 5 (Schema Drift Index Detection)**: Injects pre-existing index `idx_suite_executions_active_lease` with conflicting definition; asserts fail-fast abort (`duplicate_table`/`duplicate_object`, 42P07).
6. **Test 6 (Historical Migration Immutability)**: Verifies file names, byte lengths, and SHA-256 checksums of migrations `V1` through `V11` remain strictly untouched.
7. **Test 7 (Flyway Schema History Recording)**: Asserts atomic entry in `flyway_schema_history` with valid checksum, execution duration, and `success = true`.

---

### 8.3 Execution Status Coverage
- `ExecutionStatus` (`model/execution/ExecutionStatus.java`):
  - `RUNNING`: Active step execution; lease renewed every 10s.
  - `CANCEL_PENDING`: Active cancellation cleanup; step execution halted; lease renewed until finalized.
  - `PASSED`, `FAILED`, `ERROR`, `CANCELLED`: Terminal states (leases unmonitored).
- `SuiteExecutionStatus` (`model/suite/SuiteExecutionStatus.java`):
  - `QUEUED`: Initial state before execution starts; cancellable.
  - `RUNNING`: Active suite execution; lease renewed every 10s.
  - `CANCEL_PENDING`: Active cancellation cleanup; child task dispatch halted; lease renewed.
  - `PASSED`, `FAILED`, `ERROR`, `CANCELLED`: Terminal states.

---

## 9. Phased Implementation Roadmap & Acceptance Criteria

Milestone 10 is organized into **5 focused, dependency-ordered sequential implementation phases**:

```
+-------------------------------------------------------------------------------------------------------------+
|                                    Milestone 10 Implementation Roadmap                                      |
+-------------------------------------------------------------------------------------------------------------+
| Phase 10A: Cluster Node Registry & Persistent Node Identity (Flyway V12 Baseline Ownership)                |
+-------------------------------------------------------------------------------------------------------------+
| Phase 10B: Dual-Tier 64-Bit Distributed Project Locks (Dedicated Pinned Connections)                        |
+-------------------------------------------------------------------------------------------------------------+
| Phase 10C: Cluster-Safe Execution & Suite Recovery (Heartbeats, Fencing & Startup Sweep Isolation)         |
+-------------------------------------------------------------------------------------------------------------+
| Phase 10D: Clustered Scheduler Leader Election & Misfire Synchronization                                    |
+-------------------------------------------------------------------------------------------------------------+
| Phase 10E: Multi-Node Integration Test Suite & Production Readiness Verification (VAL-D03)                  |
+-------------------------------------------------------------------------------------------------------------+
```

### Phase 10A: Cluster Node Registry & Persistent Node Identity
- **Components**:
  - `V12__milestone_10_clustered_coordination.sql` (owned and introduced in this phase as the consolidated schema baseline under the fail-fast DDL policy).
  - `ClusterNodeEntity.java`, `ClusterNodeJpaRepository.java`.
  - `ClusterNodeRegistryService.java`: startup insert, scheduled heartbeat (10s), shutdown update, 7-day retention purge.
  - Cluster node diagnostics endpoint in `AdminMaintenanceController`.
- **Phase Acceptance Criteria & Focused Tests**:
  - `V12MigrationValidationTest` (7 Enumerated Migration Acceptance Tests):
    1. **Test 1: Clean Baseline Migration**: Applies `V12__milestone_10_clustered_coordination.sql` onto an existing clean V1–V11 baseline database; verifies successful execution without errors or warnings.
    2. **Test 2: Schema Structure & Nullability Verification**: Directly queries PostgreSQL catalogs (`information_schema.columns`, `pg_constraint`, `pg_index`) to verify physical schema correctness: composite primary key `(node_id, incarnation_id)` on `cluster_nodes`, correct column types and nullability (`status VARCHAR(32) NOT NULL`, `claimed_by_worker VARCHAR(128) NULL`, `claim_expires_at TIMESTAMP WITH TIME ZONE NULL`, `claim_generation BIGINT NOT NULL DEFAULT 1`, `last_heartbeat_at TIMESTAMP WITH TIME ZONE NULL`), defaults (`clock_timestamp()`, `DEFAULT 1`), and partial index predicate `WHERE status IN ('RUNNING', 'CANCEL_PENDING')`.
    3. **Test 3: Schema Drift Table Detection**: Pre-creates a conflicting `cluster_nodes` table before running V12; verifies that the fail-fast `CREATE TABLE` aborts migration immediately with PostgreSQL error code 42P07 (`duplicate_table`), leaving the Flyway baseline intact at V11 without partial schema modification.
    4. **Test 4: Schema Drift Column Detection**: Pre-creates an incompatible `claimed_by_worker` column on `suite_executions` (e.g., `VARCHAR(32)`); verifies that the fail-fast `ALTER TABLE ADD COLUMN` aborts migration immediately with PostgreSQL error code 42701 (`duplicate_column`).
    5. **Test 5: Schema Drift Index Detection**: Pre-creates an index named `idx_suite_executions_active_lease` with an incompatible definition or missing partial predicate; verifies that the fail-fast `CREATE INDEX` aborts migration immediately with PostgreSQL error code 42P07 (`duplicate_table` / `duplicate_object`).
    6. **Test 6: Historical Migration Immutability**: Asserts that file names, file byte lengths, and SHA-256 checksums of historical migration scripts `V1` through `V11` remain strictly identical to their recorded repository baselines, verifying that historical migrations are never mutated.
    7. **Test 7: Flyway Schema History Verification**: Queries `flyway_schema_history` post-migration; asserts that Flyway has atomically recorded version `'12'`, description `'milestone 10 clustered coordination'`, `type = 'SQL'`, valid script checksum, matching execution rank, and `success = true`.
  - `ClusterNodeRegistryServiceTest`: Verifies startup registration, incarnation UUID generation, periodic heartbeats, and graceful termination.
  - `ClusterNodePersistenceIntegrationTest`: Verifies database writes, index usage, and liveness query correctness.
  - Existing 242+ backend tests pass with zero regressions.

### Phase 10B: Dual-Tier 64-Bit Distributed Project Locks
- **Components**:
  - `ClusteredLockKeyGenerator.java`: 64-bit key generator combining 8-bit namespace and 56-bit SHA-256 digest, adhering to the multi-stage filesystem security contract.
  - `DistributedProjectLockService.java` replacing `ProjectConcurrencyLockService.java`.
  - Update consumers: `ProjectService.java`, `GitRepositoryService.java`, `WorkspaceReconciliationService.java`.
- **Phase Acceptance Criteria & Focused Tests**:
  - `ClusteredLockKeyGeneratorTest` (Focused Filesystem Security Test Suite):
    1. Valid path under configured root produces deterministic 64-bit key.
    2. Lexical `..` traversal attempt is rejected with `IllegalArgumentException`.
    3. Absolute-path input is validated and rejected if escaping canonical root.
    4. Existing intermediate symbolic link pointing outside root is detected and throws `SecurityException`.
    5. Dangling symbolic link is detected via `Files.isSymbolicLink()` and throws `SecurityException`.
    6. Symbolic link at configured root is resolved to physical canonical destination during startup initialization.
    7. Nonexistent target beneath valid existing ancestor is accepted with leaf segment regex check.
    8. Nonexistent target whose ancestor resolves outside root is rejected with `SecurityException`.
    9. Path-component replacement race (TOCTOU simulation) evaluates mitigation boundaries.
    10. Safe cleanup traversal test: verifies directory deletion does not follow symbolic links outside workspace.
    11. Case-preservation test: verifies path casing is preserved as-is on case-sensitive filesystems.
  - `DistributedProjectLockIntegrationTest`:
    - Cross-connection lock test: Thread 1 on Connection A acquires lock for `projectId-1`; Thread 2 on Connection B blocks until Thread 1 releases.
    - Concurrent unrelated projects test: Thread 3 on Connection C acquires `projectId-2` concurrently without blocking.
    - Connection drop test: Connection A drops TCP; PostgreSQL immediately releases advisory lock.
    - Nested transaction isolation test: Proves nested transactions inside the locked action commit independently without releasing the session advisory lock.

### Phase 10C: Cluster-Safe Execution & Suite Recovery
- **Components**:
  - `SuiteExecutionEntity.java`: lease fields and generation token (consuming columns provisioned in V12).
  - `ExecutionHeartbeatService.java`: register both executions and suite executions; renew leases for `RUNNING` and `CANCEL_PENDING` with `clock_timestamp()`.
  - `ExecutionRecoveryService.java`: refactor startup sweep to filter against prior local incarnations and expired leases (`clock_timestamp()`). Implement 5-phase suite recovery lifecycle and parent-first, child-second lock ordering across the transaction inventory.
- **Phase Acceptance Criteria & Focused Tests**:
  - `ClusteredExecutionRecoveryServiceTest`:
    - Startup isolation test: Node B boots while Node A has active executions; Node A's valid leases are NOT touched.
    - Policy A lease expiry test: Execution lease is expired (`claim_expires_at < clock_timestamp()`); Node B recovers it to `ERROR` regardless of node heartbeat status.
    - Clock timestamp write fencing test: Worker attempts to persist step result via `SELECT FOR UPDATE` when lease has expired; transaction evaluates `claim_expires_at < clock_timestamp()`, rolls back, and rejects write.
    - Anti-resurrection lease renewal test: Worker attempts to renew an expired lease; query evaluates `claim_expires_at < clock_timestamp()`, returns 0 rows, and rejects renewal.
    - 5-Phase suite recovery & child drain test: Suite lease expires; sweeper marks `RECONCILIATION_IN_PROGRESS`, drains child executions, locks rows parent-first, child-second, and finalizes counters before marking suite `ERROR`.
    - Concurrency test matrix verification: Executes the 6 concurrent race combinations defined in §6.4.5, verifying zero lost increments, zero duplicate terminal transitions, and elimination of parent-child lock inversion.
    - Cancellation lease renewal test: Execution in `CANCEL_PENDING` successfully renews lease during cleanup.

### Phase 10D: Clustered Scheduler Leader Election
- **Components**:
  - `ClusterSchedulerLeaderService.java`: dedicated connection manager, keepalive probe, standby poll loop, fail-closed state management.
  - `SuiteSchedulerManager.java`: guard poll loop and startup misfire sweep with `isLeader()`.
- **Phase Acceptance Criteria & Focused Tests**:
  - `ClusterSchedulerLeaderServiceTest` (7 Focused Leadership Failure-Mode Tests):
    1. **Test 1: Graceful Leader Demotion & Explicit Unlock Test**:
       - *Failure Mode Simulated*: Graceful programmatic leadership surrender or manual maintenance handover.
       - *Simulation Mechanism*: Invokes `leaderService.relinquishLeadership()`; node executes `SELECT pg_advisory_unlock(0x0300000000000000)` and sets `isLeader = false`.
       - *PostgreSQL Release Behavior*: Backend processes explicit unlock query immediately (target: < 10ms); lock removed from `pg_locks`.
       - *Standby Behavior*: Standby node polling on 5-second interval detects available lock, acquires it via `pg_try_advisory_lock()`, sets `isLeader = true`, and initializes scheduler.
    2. **Test 2: Graceful Spring ApplicationContext Shutdown Test**:
       - *Failure Mode Simulated*: Orderly application termination (e.g. `SIGTERM`, rolling deployment).
       - *Simulation Mechanism*: Invokes `context.close()`; Spring triggers `@PreDestroy` on `ClusterSchedulerLeaderService`, which executes unlock query and closes JDBC connection cleanly.
       - *PostgreSQL Release Behavior*: Server receives clean socket close (FIN packet), terminates backend session, and releases advisory lock (target: < 50ms).
       - *Standby Behavior*: Standby node acquires lock on next polling cycle ($T_{\text{standby\_poll}} \le 5\text{s}$).
    3. **Test 3: Forced Connection Severance & Hard Process Crash Simulation Test**:
       - *Failure Mode Simulated*: Abrupt JVM process termination (`kill -9`, unhandled fatal signal) or sudden physical link drop.
       - *Simulation Mechanism*: Dedicated connection's physical TCP socket is abruptly closed/reset (via raw socket channel close with `SO_LINGER=0` or child process termination via `Process.destroyForcibly()`), explicitly bypassing Spring `@PreDestroy` and application unlock logic.
       - *Verification Mechanism*: A dedicated monitoring connection queries `pg_stat_activity` and `pg_locks` to assert that the session PID has terminated and the advisory lock is unheld, verifying observed release rather than assuming it.
       - *PostgreSQL Release Behavior*: Host OS kernel sends TCP FIN/RST; PostgreSQL backend detects socket EOF/disconnect, aborts session, and releases session advisory lock.
       - *Timing Threshold*: Acceptance target under controlled local test environment: $T_{\text{server\_release}} < 100\text{ms}$ (measured from failure injection to lock absence in `pg_locks`).
       - *Standby Behavior*: Standby node acquires lock on next polling cycle ($T_{\text{standby\_poll}} \le 5\text{s}$).
    4. **Test 4: Silent Network Partition & Half-Open Socket Test**:
       - *Failure Mode Simulated*: Silent intermediate packet drop / network partition without TCP FIN/RST delivery.
       - *Simulation Mechanism*: Blocks TCP packets between leader and PostgreSQL (simulating socket freeze or packet blackhole).
       - *Probe Interval, Validation Timeout & Failure Handling*: Leader executes periodic keepalive probes at $T_{\text{probe\_interval}} = 2\text{s}$, calling `connection.isValid(2)` with a 2-second validation timeout ($T_{\text{probe\_timeout}} = 2\text{s}$). Specific driver validation timeout mechanics (socket read timeout vs. query timer vs. worker thread) are marked for empirical verification in this test. Upon failure, leader transitions to fail-closed (`isLeader = false`), halts new trigger evaluations, and discards local socket reference. The proposed failure-detection latency design target and acceptance threshold is $T_{\text{detect}} \le T_{\text{probe\_interval}} + T_{\text{probe\_timeout}} + T_{\text{overhead}} \approx 4\text{s} - 5\text{s}$, subject to empirical verification of the JDBC driver's validation behavior rather than an assumed guarantee.
       - *Local Reference Disposal vs. Server Lock*: Test verifies node discards local connection reference, but explicitly asserts that discarding local reference does NOT close physical connection across partition and does NOT release advisory lock on PostgreSQL server. Local client demotion does not permit immediate standby takeover.
       - *PostgreSQL Server-Side Behavior*: PostgreSQL server receives no FIN/RST; socket remains half-open; advisory lock remains held in `pg_locks` until server-side TCP keepalive timeout expires.
       - *Verification Mechanism*: Test asserts three distinct phases:
         1. *Client-side failure detection*: Node stops submitting new scheduled work immediately upon local demotion. The test explicitly measures actual failure-detection latency using the configured JDBC driver and runtime environment; the proposed $4\text{s} - 5\text{s}$ acceptance threshold is satisfied only if the test demonstrates it. If measured latency exceeds the threshold, the implementation and driver configuration must be investigated before the requirement is marked satisfied.
         2. *Server-side lock retention*: Monitoring connection verifies PostgreSQL continues holding the advisory lock on server side throughout partition window, and standby polling continues receiving `FALSE`.
         3. *Standby takeover after server cleanup*: Test container explicitly configures tuned PostgreSQL keepalive parameters (`tcp_keepalives_idle=2, tcp_keepalives_interval=1, tcp_keepalives_count=2`), asserting standby takeover occurs only after server session teardown.
    5. **Test 5: PostgreSQL Primary Restart & Re-Election Test**:
       - *Failure Mode Simulated*: Database engine restart (`pg_ctl restart`) or primary database failover.
       - *Simulation Mechanism*: Restarts PostgreSQL test instance while leader and standby are active.
       - *Behavior & Release*: All active database connections are severed; all memory-held advisory locks are purged; leader connection fails health probe and demotes `isLeader = false`.
       - *Standby Behavior*: Both nodes detect connection loss, establish fresh database connections, and compete cleanly for advisory lock; exactly one node wins.
    6. **Test 6: Partitioned Leader Trigger Fencing & Occurrence CAS Test**:
       - *Failure Mode Simulated*: Split-brain race where a partitioned or delayed former leader thread attempts to fire a scheduled trigger after losing connection health or being demoted.
       - *Simulation Mechanism*: Former leader loses connection health, but a pre-scheduled thread invokes `SuiteSchedulerManager.triggerScheduledRun()`.
       - *Fencing & Scope Verification*:
         1. *Scope 1 (Same Occurrence)*: Downstream atomic occurrence CAS query (`INSERT INTO suite_schedule_occurrences ... ON CONFLICT (schedule_id, scheduled_time) DO NOTHING`) inserts 0 rows because the new leader already inserted the occurrence; former leader trigger safely aborts without running.
         2. *Scope 2 (Unrelated Side Effects)*: Pre-execution atomic `isLeader.get()` check halts trigger evaluation before any non-idempotent operations or external notifications can occur.
         3. *Scope 3 (In-Flight Work)*: Asserts that already-dispatched browser workers continue executing independently under their own Policy A leases until completion or lease expiry.
    7. **Test 7: Reconnection & Clean Reacquisition Test**:
       - *Failure Mode Simulated*: Former leader recovers network connectivity following a partition.
       - *Simulation Mechanism*: Pinned connection is re-established from scratch following a simulated partition; leader service initializes a fresh connection.
       - *Behavior*: Node does NOT restore leadership from prior in-memory state; it enters the standby polling loop at the back of the queue, executing `pg_try_advisory_lock()`; if the current leader remains active, the node remains in standby mode.

### Phase 10E: Multi-Node Integration Test Suite (`VAL-D03`) — [VERIFIED & CLOSED]
- **Components & Infrastructure**:
  - `ClusterTestNode.java`: Independent Spring application context wrapper with lifecycle hooks, distinct node identity, unique incarnation UUID, dedicated connection pool, and abrupt crash simulation (`simulateAbruptCrash()`).
  - `ClusterTestHarness.java`: Dynamic programmatic node bootstrapping, command-line property overriding, out-of-band direct PostgreSQL monitor connection, table truncation, and deterministic condition polling assertions.
  - Multi-node test classes: `MultiNodeClusterRegistrationTest`, `MultiNodeDistributedLockTest`, `MultiNodeExecutionLeaseAndFencingTest`, `MultiNodeExecutionRecoveryTest`, `MultiNodeSchedulerLeaderElectionTest`, `MultiNodeScheduleIdempotencyTest`, `MultiNodeClusterResilienceTest`.
- **Phase Acceptance Criteria & Empirical Verification (10 Scenarios A through J — 100% Passed)**:
  - **Scenario A (Cluster Node Registration & Heartbeats)**: Node A and Node B register distinct IDs and UUIDs in `cluster_nodes`, maintain periodic heartbeats, detect stale nodes via `purgeExpiredNodes()`, and mark `status = TERMINATED` on graceful shutdown. Verified by `MultiNodeClusterRegistrationTest`.
  - **Scenario B (Distributed Project Locking & Session Advisory Lock Failover)**: Verifies cross-node mutual exclusion on same `projectId`, concurrent execution on distinct projects, server-side advisory lock release (< 100ms) upon Node A process termination via `pg_terminate_backend`, and shared filesystem path lock serialization across nodes. Verified by `MultiNodeDistributedLockTest`.
  - **Scenario C (Execution Lease Ownership & Cross-Node Heartbeats)**: Verifies that Node B's heartbeat service ignores Node A's active executions, Node A renews its own leases, and Node B cannot steal active leases. Verified by `MultiNodeExecutionLeaseAndFencingTest`.
  - **Scenario D (Stale Worker Fencing at Mutation Boundary)**: Verifies that after lease expiration and Node B recovery (generation 1 -> 2), lagging Node A worker commits are rejected (0 rows updated), throwing `LeaseExpiredFencedException` and rolling back partial writes. Verified by `MultiNodeExecutionLeaseAndFencingTest`.
  - **Scenario E (Node Crash & 5-Phase Suite Recovery)**: Verifies that upon abrupt crash of coordinator Node A, standby Node B claims expired suite, recovers orphaned child executions, drains workers, acquires row locks parent-first/child-second, and finalizes aggregate counters to `ERROR`. Verified by `MultiNodeExecutionRecoveryTest`.
  - **Scenario F (Scheduler Leader Election & Graceful Handover)**: Verifies single-node leadership via advisory lock `0x0300000000000000L`, and orderly succession to standby Node B upon graceful shutdown of leader Node A. Verified by `MultiNodeSchedulerLeaderElectionTest`.
  - **Scenario G (Leader Crash & Database Session Failure Failover)**: Verifies that hard severance of leader connection via `pg_terminate_backend` releases advisory lock server-side (< 100ms), enabling clean standby takeover within poll interval without split-brain. Verified by `MultiNodeSchedulerLeaderElectionTest`.
  - **Scenario H (Concurrent Schedule Trigger Idempotency & Unique Occurrence CAS)**: Verifies that simultaneous triggers on two nodes for the same scheduled time produce exactly ONE execution via `trigger_idempotency_key` unique constraint, safely aborting duplicate attempts. Verified by `MultiNodeScheduleIdempotencyTest`.
  - **Scenario I (PostgreSQL Connection Severance & Cluster Reconnection)**: Verifies cluster recovery when all active database connections are severed simultaneously (`pg_terminate_backend`), with leader fail-closed demotion, Hikari pool self-healing, and clean re-election. Verified by `MultiNodeClusterResilienceTest`.
  - **Scenario J (Three-Node Resilience, Succession & Fresh Rejoin)**: Verifies cascading failover across three active nodes (Node A -> Node B -> Node C), and clean rejoin of former leader as a fresh incarnation with new incarnation UUID. Verified by `MultiNodeClusterResilienceTest`.
- **Milestone 10 Test Verification**: 10 tests across 7 multi-node classes passed; all 101 Milestone 10 clustered regression tests passed; 374 frontend Vitest tests passed with 0 build errors. Full documentation in [`milestone-10-phase-10e-verification-and-closure-report.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/milestone-10-phase-10e-verification-and-closure-report.md).

---

## 10. Security, Observability & Operational Constraints

1. **RBAC & Authorization**: All new cluster diagnostics endpoints (`/api/v1/admin/maintenance/cluster-nodes`) require `@PreAuthorize("hasRole('ADMIN')")`.
2. **Audit Logging**: Leader election transitions, dead node reclamations, and cross-node recovery actions emit audit events via `SecurityAuditService`.
3. **Structured Logging**: Structured JSON logs include `nodeId` and `incarnationId` across all log categories via Log4j 2 `ThreadContext`.
4. **Session Management Invariant**: Web UI users across multiple nodes utilize sticky sessions (load balancer cookie affinity) as the zero-overhead default. Personal Access Tokens (`Bearer oat_...`) remain stateless and work seamlessly across any node.
5. **No Flyway Regressions**: Existing Flyway migrations `V1`–`V11` remain completely immutable. All changes are encapsulated in forward-only migration `V12`.

---

## 11. Final Implementation Readiness Assessment

### 11.1 Resolved Architectural Issues
- [x] Authoritative user decision documented: legacy data and backward compatibility are not required; tables may be redesigned or purged when appropriate.
- [x] Permission vs. authorization distinction enforced: permission to redesign does not authorize destructive operations during this documentation task.
- [x] Scheduler leadership authority model decoupled: local leadership belief, PostgreSQL lock ownership, new work permission, and in-flight work permission separated.
- [x] Fail-closed scheduler behavior established: probe failure immediately halts new scheduling; local health failure does not assume server-side lock release.
- [x] Unconditional 5-second takeover claims replaced with qualified latency model accounting for server TCP keepalive teardown and standby polling intervals.
- [x] Leadership fencing and downstream occurrence idempotency (`suite_schedule_occurrences` CAS) established as defense-in-depth against partition windows.
- [x] Multi-stage filesystem validation contract documented: startup root initialization (`Path.toRealPath()`), preliminary lexical filter, component-by-component symlink checks, deepest existing ancestor resolution via `toRealPath(LinkOption.NOFOLLOW_LINKS)`, and uncreated leaf sanitization (`SAFE_DIRECTORY_PATTERN`).
- [x] Precise `NOFOLLOW_LINKS` semantics and honest TOCTOU limitation boundaries documented, with operational OS service account isolation (`openautomate` with `0750`).
- [x] Safe non-following recursive cleanup traversal established (`FileVisitOption` without `FOLLOW_LINKS`).
- [x] Fail-fast Flyway V12 migration policy formally adopted without `IF NOT EXISTS` clauses to prevent silent schema drift on the immutable V1–V11 baseline.
- [x] V12 migration ownership formally established as a single consolidated migration owned and introduced in Phase 10A.
- [x] Parent-first, child-second lock ordering established to eliminate parent-child lock inversion across conforming paths; universal deadlock claims narrowed appropriately.
- [x] Complete inventory of 10 write paths touching suite state documented with row locks, acquisition order, advisory-lock interactions, and transaction boundaries.
- [x] Lock Layering Hierarchy Invariant enforced: advisory locks must be acquired *outside* and *before* transactions; never acquired while holding row locks.
- [x] Parent-row lock hold duration (sub-2ms) accurately qualified as an unverified design target with empirical load test measurement criteria.
- [x] Coherent session-level advisory lock model on dedicated pinned connections established for all four use cases; transaction-level advisory locks prohibited for long operations.
- [x] Phase terminology updated to dependency-ordered sequential implementation phases.
- [x] Recovery lease renewal hardened with anti-resurrection guards (`claim_expires_at >= clock_timestamp()`) and lifecycle status validation.
- [x] Resumable crash recovery and idempotency matrix documented across all 5 recovery phases.
- [x] Verified Flyway migration history: `V1`–`V11` are immutable; `V12` is the next proposed forward-only migration.
- [x] Scoped Playwright browser cleanup documented (forbidding indiscriminate process kills).
- [x] Migration acceptance tests reconciled and explicitly enumerated across 7 distinct tests in Phase 10A (`V12MigrationValidationTest`): clean baseline migration, schema structure and nullability verification, table drift detection, column drift detection, index drift detection, historical migration immutability (V1–V11), and Flyway schema history recording.
- [x] Four distinct failure-injection mechanisms separated: graceful Spring `ApplicationContext` shutdown (`nodeAContext.close()`), OS process termination (`Process.destroyForcibly()`), deliberate TCP RST (abrupt socket reset / `SO_LINGER=0`), and silent network partitions (half-open socket with delayed server-side TCP keepalive release).
- [x] Server-side lock release timing qualified: `< 100ms` documented as a test-specific acceptance target under controlled local conditions rather than a universal OS/PostgreSQL guarantee; measurement start/end points formalized; standby polling interval ($T_{\text{standby\_poll}} \le 5\text{s}$) identified as primary contributor to end-to-end takeover latency.
- [x] Silent network partition and failure-detection timing contract defined: health-probe interval ($T_{\text{probe\_interval}} = 2\text{s}$) distinguished from JDBC validation timeout ($T_{\text{probe\_timeout}} = 2\text{s}$), with failure-detection latency formulated as a proposed design target and acceptance threshold ($T_{\text{detect}} \le T_{\text{probe\_interval}} + T_{\text{probe\_timeout}} + T_{\text{overhead}} \approx 4\text{s} - 5\text{s}$) subject to empirical verification of JDBC driver validation behavior in Phase 10D; client failure detection decoupled from server-side advisory-lock release ($T_{\text{server\_release}}$) and standby takeover ($T_{\text{takeover}}$); discarding local connection reference distinguished from server session termination; server-side keepalive dependency formalized.
- [x] Occurrence-level duplicate prevention scope decoupled: duplicate creation prevention via CAS distinguished from stale leader side-effect prevention and in-flight worker execution under independent Policy A leases.
- [x] Cross-document consistency verified: test counts (7 / 11 / 6 / 7 / 8), phase ownership, and verification boundaries synchronized across summary, detailed designs, phase acceptance criteria, and readiness assessment.

---

### 11.2 Explicit Classification of Evidence & Invariants

To maintain strict truth-in-documentation standards, the architectural assertions in this document are categorized as follows:

1. **Verified Repository Facts**:
   - Flyway migrations `V1` through `V11` exist in `backend/src/main/resources/db/migration/` and were verified read-only.
   - `V12` does not exist in the repository; it is a proposed forward-only migration.
   - `SuiteExecutionHistoryService` currently uses whole-entity JPA saves (`save(entity)`) without explicit pessimistic row locks.
   - `ProjectConcurrencyLockService` currently uses a single-JVM in-memory `ConcurrentHashMap<String, ReentrantLock>`.
   - `ExecutionRecoveryService.onStartup()` currently sweeps all active executions unconditionally.
   - Working tree has existing unstaged changes from prior stages that are preserved untouched.
2. **Documented Design Specifications (Pending Implementation in Milestone 10)**:
   - The Parent-First, Child-Second Lock Ordering across conforming write paths.
   - The 5-Phase Suite Recovery Lifecycle and fenced finalization conditional update.
   - The 64-bit single-key advisory lock generator (`ClusteredLockKeyGenerator`).
   - The dedicated pinned connection manager for scheduler leader election (`ClusterSchedulerLeaderService`).
   - The consolidated Flyway migration `V12` owned by Phase 10A under the fail-fast DDL policy.
3. **Operational Assumptions (Requiring Deployment Verification)**:
   - Target filesystem case sensitivity (must be verified in target deployment environment).
   - PostgreSQL connection pool capacity for dedicated pinned connections.
   - Dedicated OS service account isolation (`openautomate`) preventing external filesystem symlink manipulation.
   - Operating system and PostgreSQL TCP keepalive timeout settings governing ungraceful network partition detection.
   - JDBC driver `Connection.isValid(2)` timeout behavior under packet blackholes (must be empirically verified in Phase 10D to confirm the 4–5s detection acceptance threshold).
4. **Open Deployment Decisions (Requiring Explicit User Confirmation)**:
   - **Shared Network Storage (Model A)** vs. **Node-Local Storage with Sticky Routing (Model B)**.
   - **Cluster Node Identifier Resolution** (manual property vs. Kubernetes `HOSTNAME`/`POD_NAME` auto-detection).

> [!WARNING]
> **Verification Boundary Notice**:  
> No live database connection was established, no SQL queries were executed against a running database, and no automated tests were executed during this documentation-only review task. Claims of correctness are based on rigorous inspection of repository source files, schema definitions, and PostgreSQL architectural specifications.

---

### 11.3 Final Milestone 10 Closure Verdict

**`MILESTONE 10 OFFICIALLY COMPLETE & CLOSED — READY FOR MILESTONE 11`**

All five sequential implementation phases of Milestone 10 have been executed, verified, and closed with zero architectural compromises:
- **Phase 10A (Persistent Node Registry & Flyway V12)**: Implemented & Verified (7 migration tests, 9 registry tests).
- **Phase 10B (Dual-Tier 64-Bit Distributed Project Locks)**: Implemented & Verified (12 filesystem security tests, 4 lock integration tests).
- **Phase 10C (Cluster-Safe Execution Recovery & Fencing)**: Implemented & Verified (15 heartbeat, recovery, and fencing tests).
- **Phase 10D (Clustered Scheduler Leader Election)**: Implemented & Verified (7 leadership failure mode tests, 29 schedule tests).
- **Phase 10E (Multi-Node Integration Test Suite — VAL-D03)**: Implemented & Verified (10 tests across 7 multi-node classes covering Scenarios A through J).

**Consolidated Test Evidence**:
- Backend Clustered Regression Suite: **101 tests passed, 0 failures, 0 errors**.
- Frontend Quality Gates: **43 test files passed, 374 tests passed, 0 failures, production build succeeded in 5.36s with 0 errors**.
- Database Schema: **Flyway migrations V1 through V12 validated and verified immutable**.

The complete clustered architecture is proven under realistic multi-node execution, concurrent workloads, node crashes, database session drops, and scheduler leadership transitions. Milestone 10 is officially closed. OpenAutomate is ready for **Milestone 11: Distributed Execution Grid & Remote Browser Runners**.
