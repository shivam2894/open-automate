# OpenAutomate — Consolidated Deferred-Work Register & Roadmap Reconciliation

**Document Identifier**: `OA-DOC-DEFERRED-WORK-REGISTER-001`  
**Creation Date**: October 24, 2026  
**Classification**: Authoritative Architectural Register & Roadmap Baseline  
**Governing Context**: OpenAutomate Clean-Room Automation Platform (Java 17, Spring Boot 3.3.5, PostgreSQL 14+, Playwright Java 1.48.0, React 18, TypeScript)  
**Overall Status**: Active & Authoritative

---

## 1. Executive Summary & Purpose

### 1.1 Objective
This register establishes the single authoritative, consolidated inventory of all deferred work, accepted architectural limitations, future roadmap candidates, and outstanding operational/integration verification activities across the OpenAutomate platform.

The platform has successfully designed, implemented, and accepted **Stages 0 through 8F** and **Stages 9A through 9F**. During earlier development phases, specific capabilities were explicitly deferred, certain operational boundaries were accepted within approved scopes, and broader enterprise capabilities were documented as future roadmap candidates.

This document consolidates these items to guarantee that:
1. **No Explicitly Deferred Requirement is Lost**: Capabilities deliberately postponed are tracked with exact lineage, dependencies, and rationale.
2. **Completed Stages are Protected**: Stages 0–8 and Stages 9A–9F are recognized as closed and verified. They must not be reopened without verifiable evidence of an in-scope defect.
3. **Proposals are Distinguished from Approved Work**: Unapproved candidate features are classified separately from binding architectural commitments.
4. **Stage 9F Scope is Reconciled and Guarded**: Stage 9F (Local Browser Matrix & Final Stage 9 Closeout) is completed and verified; horizontal clustered coordination and remote browser grid dispatch are decoupled and assigned strictly to Milestones 10 and 11.
5. **Architectural Traceability is Preserved**: All entries trace back to decompiled reverse-engineering artifacts, design assessments, implementation reports, and audit scorecards.

---

## 2. Reconciled Project Status Ledger (Stages 0–9)

| Stage | Subsystem / Focus | Approved Scope | Acceptance Status | Accepted Boundaries & Deferred Items | Dependencies |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Stage 0** | Application Foundation | Spring Boot 3.3.5, Vite 5, REST error envelope, base DTOs | **COMPLETED & CLOSED** | In-memory configuration only | Java 17, Node 22 |
| **Stage 1** | Project Management | `automate.yaml`, registry service, workspace isolation | **COMPLETED & CLOSED** | File-system-only persistence (superseded in Stage 8) | Stage 0 |
| **Stage 2** | Object Repository | YAML multi-strategy locators (8 strategies), atomic file writes | **COMPLETED & CLOSED** | Single-element locators; runtime self-healing deferred | Stage 1 |
| **Stage 3** | Test Case Authoring | Declarative YAML steps (7 core actions), visual editor | **COMPLETED & CLOSED** | Declarative step subset; custom code keywords deferred | Stage 2 |
| **Stage 4** | Playwright Execution Engine | Live Chromium execution, priority locator cascade, SSRF defense | **COMPLETED & CLOSED** | Chromium-only execution; multi-browser matrix deferred | Stage 3 |
| **Stage 5** | Web Spy / Object Spy | CDP-injected element inspection, candidate generation, DOM uniqueness | **COMPLETED & CLOSED** | Desktop browser DOM only; mobile DOM deferred | Stage 4 |
| **Stage 6** | Web Recorder & Playback | CDP event capture agent, action timeline, password privacy masking | **COMPLETED (Under Active Target Verification)** | Verification on real external websites ongoing (`AGENTS.md` §4) | Stage 5 |
| **Stage 7** | Test Suites & Sequential Execution | `suites/<id>.yaml`, `ISOLATED` / `SHARED_SESSION`, failure policies | **COMPLETED & CLOSED** | Sequential execution only; parallel execution deferred to 9B | Stage 3, 4 |
| **Stage 8A–8D** | Operational Persistence & Git Backing | PostgreSQL 14+, Flyway V1, JGit definitions, external artifact root | **COMPLETED & CLOSED** | Single-JVM lock boundary (`ProjectConcurrencyLockService`) | PostgreSQL |
| **Stage 8E1–8E12**| Enterprise Security, RBAC & Governance | Stateful sessions, CSRF, User/Role/Membership models, PAT & Service Accounts | **COMPLETED & CLOSED** | PAT UI deferred (Class D); Admin Audit Explorer UI deferred (Class D) | Stage 8B |
| **Stage 8F** | Security Hardening & End-to-End Validation | Multi-stage security audit, IDOR defense, rollback verification | **COMPLETED & CLOSED** | Live external Jenkins server daemon test deferred | Stage 8E |
| **Stage 9A** | Safe Execution Cancellation & Thread Cleanup | `CANCEL_PENDING -> CANCELLED`, Playwright thread interrupt, CAS transitions | **COMPLETED & CLOSED** | Multi-worker parallel cancellation deferred to 9B | Stage 7, 8 |
| **Stage 9B** | Multi-Worker Parallel Execution & Gatekeeper | 16 global / 8 project workers, two-tier permit gatekeeper, browser isolation | **COMPLETED & CLOSED** | Single-node thread pool only; remote grid dispatch deferred | Stage 9A |
| **Stage 9C** | Worker Heartbeats, Lease Recovery & Fencing | 300s lease TTL, 20s heartbeat, CAS recovery sweeper, `claim_generation` | **COMPLETED & CLOSED** | Single-node lease recovery; multi-node leader election deferred | Stage 9B |
| **Stage 9D** | Data-Driven Test Execution & Dataset Upload | CSV/JSON datasets, variable interpolation, workspace containment, masking, browser-driven upload, Project Files management | **COMPLETED & CLOSED** | Direct raw-path execution superseded by Centralized Data Manager | Stage 9B |
| **Stage 9E** | Persistent Suite Scheduling & Time-Triggered Execution | Flyway V7, `suite_schedules`, dynamic `ThreadPoolTaskScheduler`, atomic CAS | **COMPLETED & CLOSED** | Clustered multi-node distributed locks deferred | Stage 8E, 9B |
| **Stage 9F** | Local Browser Matrix & Final Stage 9 Closeout | Local Chromium, Firefox, WebKit execution, 9A–9E compatibility, integrated regression, single-node load, final closeout | **COMPLETED & CLOSED** | Multi-node grid dispatch deferred to Milestone 11 | Stage 9E |
| **Centralized Data Manager** | Multi-Format Managed Dataset Subsystem | CSV, TSV, JSON, XLS, XLSX, XML, YAML/YML, managed `<projectPath>/data/` storage, Flyway V8 schema, immutable point-in-time snapshots with UPSERT deduplication, 4-tier variable interpolation, pessimistic & optimistic concurrency controls, crash recovery, dataset RBAC, React grid editor & mapping profiles | **COMPLETED & CLOSED** | None | Stage 9D |

---

## 3. Category A — Explicitly Deferred Capabilities

The following capabilities were explicitly evaluated during approved design or implementation phases, but deliberately postponed to subsequent milestones.

### `DEF-A01`: Personal Access Token (PAT) Interactive Management UI
- **Original Source**: `docs/security/stage-8-frontend-completeness-audit.md` §2.5 (Item 95), `docs/project-context/openautomate-project-context.md` §H.3.
- **Original Wording**: *"Intentionally Class D (API-only). An interactive user-profile settings screen for personal access tokens is scheduled post-Stage 9."*
- **Reason for Prior Deferral**: The Stage 8 scope prioritized enterprise machine-to-machine CI/CD automation via Service Accounts (`oat_s_...`). While full backend support for personal tokens (`oat_p_...`) was implemented in `ApiTokenController` (`/api/v1/auth/tokens`), the interactive user-profile settings screen was designated as Class D (API-only) to avoid inflating Stage 8 frontend scope.
- **Resolution**: Fully resolved and implemented in **Milestone 12, Phase 1**. Implemented responsive, accessible React page [PersonalAccessTokensPage.tsx](file:///Users/shivam/Desktop/open-automate/frontend/src/pages/PersonalAccessTokensPage.tsx) at `/settings/tokens`, integrated navigation in [AppLayout.tsx](file:///Users/shivam/Desktop/open-automate/frontend/src/components/layout/AppLayout.tsx), one-time raw secret disclosure modal with copy-to-clipboard, revocation confirmation modal, and status indicators. Backed by [ApiTokenSummaryResponse.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/dto/token/ApiTokenSummaryResponse.java) aliases, backend integration tests in [PersonalAccessTokenIntegrationTest.java](file:///Users/shivam/Desktop/open-automate/backend/src/test/java/com/openautomate/controller/PersonalAccessTokenIntegrationTest.java) (10/10 passed), frontend Vitest suite in [PersonalAccessTokensPage.test.tsx](file:///Users/shivam/Desktop/open-automate/frontend/src/test/PersonalAccessTokensPage.test.tsx) (6/6 passed), and complete frontend test suite (217/217 passed).
- **Status**: **COMPLETED & RESOLVED** (Milestone 12, Phase 1). See canonical plan: `docs/project-context/milestone-12-implementation-plan.md`.
- **Dependencies**: Stage 8E4 (Authentication & User Session Context).
- **Validity**: Deferral closed — capability fully implemented and verified.


### `DEF-A02`: Platform Audit Log Explorer UI
- **Original Source**: `docs/security/stage-8-frontend-completeness-audit.md` §3.1 (Item 2), `docs/project-context/openautomate-project-context.md` §H.4.
- **Original Wording**: *"Intentionally Class D (API-only). A dedicated admin UI audit log explorer is designated as an enterprise observability feature post-Stage 9."*
- **Reason for Prior Deferral**: Transactional audit event recording via `SecurityAuditService` to the PostgreSQL `security_audit_events` table was completed and verified. In single-tenant and dev environments, audit verification was accomplished via PostgreSQL queries and server logs. A full-page administrative audit log filtering UI with search and export was deferred to an enterprise observability milestone.
- **Resolution**: Fully resolved, implemented, and verified in **Milestone 12, Phase 2**. Implemented Flyway migration `V10__security_audit_actor_index.sql` and forward-only migration `V11__security_audit_lower_user_email_index.sql` (`lower(user_email) varchar_pattern_ops` delivering a 33x query speedup from 5.41ms to 0.16ms on 10,000 rows). Extended `SecurityAuditEventJpaRepository` with `JpaSpecificationExecutor`. Implemented `SecurityAuditQueryService` supporting half-open date interval queries (`createdAt >= from && createdAt < to`), actor UUID exact match and case-insensitive email prefix matching (`lower(userEmail) LIKE :term%`) with SQL wildcard escaping, event type and project ID filtering, deterministic sorting (`createdAt DESC, id DESC`), bounded pagination (max 100), and bounded streaming RFC 4180 CSV export with formula injection defense (`'`, `=`, `+`, `-`, `@`, `\t`, `\r` escaping), max 10,000 limit with `X-Export-Limit: 10000` header and `# EXPORT_CAPPED` trailer row signaling. Protected by `@PreAuthorize("hasRole('ROLE_ADMIN')")` in `AdminAuditController` with strict PAT privilege de-escalation enforcement and machine service account token denial (403 Forbidden). Implemented responsive, accessible React admin page `AdminAuditLogPage.tsx` at `/admin/audit`, registered in `App.tsx` and `AppLayout.tsx`, with details slide-over drawer and CSV export. Backed by backend integration tests in `AdminAuditExplorerIntegrationTest.java` (12/12 passed), frontend Vitest suite `AdminAuditLogPage.test.tsx` (7/7 passed), full frontend suite (224/224 passed), and production build `npm run build` (exit code 0).
- **Status**: **COMPLETED, VERIFIED & RESOLVED** (Milestone 12, Phase 2). See canonical plan: `docs/project-context/milestone-12-implementation-plan.md`.
- **Dependencies**: Stage 8E3 (Audit Persistence) and Stage 8E10 (Platform Admin UI).
- **Validity**: Deferral closed — capability fully implemented and verified.

### `DEF-A03`: Operational Workspace Quarantine Management UI
- **Original Source**: `docs/security/stage-8-frontend-completeness-audit.md` §2.6 (Items 103–105).
- **Original Wording**: *"Orphaned directory reconciliation and quarantine maintenance are administrative lifecycle tasks triggered by cron scripts, deployment maintenance pipelines, or platform SREs via curl/automation... no user-facing screen was required or planned for Stage 8."*
- **Reason for Prior Deferral**: In Stage 8, orphaned directory reconciliation and quarantine were implemented as backend APIs without an interactive UI.
- **Resolution**: Fully resolved, implemented, and verified in **Milestone 12, Phase 3**. Features canonical `.quarantine-info.json` metadata format, paginated inventory endpoint (`GET /api/v1/admin/maintenance/quarantined-directories`), two-step typed confirmation permanent purge API (`DELETE /api/v1/admin/maintenance/quarantined-directories/{id}`) strictly requiring JSON request body with zero query-parameter fallback, audit logging (`ORPHANED_WORKSPACE_QUARANTINED`, `ORPHANED_DIRECTORY_PURGED`), strict path confinement, quarantine root protection, symlink rejection (`NOFOLLOW_LINKS`), TOCTOU revalidation under lock, API/UI data minimization (raw filesystem paths omitted), an operational React dashboard at `/admin/maintenance` with Detected Orphans and Quarantine Staging tabs, metadata inspection modal, and a two-step typed confirmation modal. Backed by `WorkspaceReconciliationIntegrationTest` (18/18 passed), `AdminMaintenancePage.test.tsx` (6/6 passed), full Vitest suite (230/230 passed across 33 files), and production build (`npm run build`).
- **Status**: **COMPLETED, VERIFIED & RESOLVED** (Milestone 12, Phase 3). See canonical plan: `docs/project-context/milestone-12-implementation-plan.md`.
- **Dependencies**: Stage 8E12 (Workspace Creation Lease Reconciliation).
- **Validity**: Deferral closed — capability fully implemented, hardened, and verified.

### `DEF-A04`: Excel (`.xlsx`, `.xls`) Data Provider Ingestion
- **Original Source**: `reverse-engineering/next-steps.md` §5.2, `docs/project-context/stage-9-planning-and-readiness-assessment.md` §14.1, `docs/project-context/stage-9d-data-driven-execution-implementation-report.md` §2.
- **Original Wording**: *"Data-Driven Data Providers: Support for CSV, JSON, and Excel (.xlsx) datasets mapped to test case parameters... OpenAutomate intentionally implements CSV and JSON to eliminate heavyweight Apache POI dependencies."*
- **Reason for Prior Deferral**: In Stage 9D, binary spreadsheet ingestion (`.xlsx`) was temporarily deferred to maintain minimal dependencies.
- **Resolution**: Fully resolved and implemented via the **Centralized Data Manager** using Apache POI 5.3.0 (`ExcelDatasetFormatHandler`). Implemented with full ZIP-bomb defenses (`setMinInflateRatio(0.01)`), cached formula extraction without script execution, `#VALUE!`/`#REF!` error reporting, missing `<v>` tag tolerance, macro-enabled `.xlsm` rejection, and formula injection escaping.
- **Status**: **COMPLETED & RESOLVED** (Centralized Data Manager, Version 4.2.0).
- **Dependencies**: Centralized Data Manager subsystem.
- **Validity**: Deferral closed — capability fully implemented and verified.

### `DEF-A05`: Test Case Level Automated Retries (`retryOnFailure`)
- **Original Source**: `reverse-engineering/clone-architecture.md` §4.4, `reverse-engineering/next-steps.md` §5.2.
- **Original Wording**: *"Batch execution of test cases with configurable retry counts (retryOnFailure) and worker concurrency."*
- **Reason for Deferral**: Stage 9B implemented concurrency controls and failure policies (`CONTINUE_ON_FAILURE`, `STOP_ON_FAILURE`). Automated re-execution of individual flaky test cases within a suite iteration was deferred to avoid complicating the core cancellation and lease fencing state machines in Stage 9B/9C.
- **Current State**: Suites halt or continue based on failure policy. Immediate automatic re-execution of a failed step/case is not supported.
- **Planned Milestone**: Future Execution Resilience Milestone.
- **Dependencies**: Stage 9B (Parallel Suite Execution) and Stage 9C (Claim-Generation Fencing).
- **Validity**: Deferral remains valid.

---

## 4. Category B — Accepted Architectural Limitations

The following architectural limitations exist by design in the current implementation, were explicitly evaluated, and were accepted within the scope of completed stages. They are stable and safe for single-node deployments, but define the architectural prerequisites for enterprise clustered environments.

### `LIM-B01`: Single-JVM Concurrency Lock Boundary (`ProjectConcurrencyLockService`)
- **Documented Reference**: `docs/architecture.md` §14.1–§14.2, `docs/project-context/openautomate-project-context.md` §H.1, Finding F-03 in `docs/security/stage-8-closeout-and-ci-integration-report.md`.
- **Current Implementation**: `ProjectConcurrencyLockService` synchronizes project workspace operations (Git commits, pulls, pushes, branch creation, directory creation, orphan reconciliation) using an in-memory `ConcurrentHashMap<String, ReentrantLock>`.
- **Operational Acceptance**: Completely thread-safe for single-node desktop and server deployments. Zero race conditions occur within a single JVM process.
- **Production Implication**: In a multi-node horizontally scaled deployment where multiple OpenAutomate instances mount a shared filesystem (NFS/EFS), independent JVM instances cannot coordinate via in-memory locks.
- **Architectural Resolution Path**: Introduction of PostgreSQL Advisory Locks (`pg_advisory_xact_lock` or `pg_advisory_lock` keyed by 64-bit project ID hash) or Redis Redlock to serialize workspace mutations across cluster nodes.
- **Milestone Assignment**: Post-Stage 9 Distributed Clustered Coordination Milestone.

### `LIM-B02`: Single-Node In-Memory Scheduler Dispatch (`SuiteSchedulerManager`)
- **Documented Reference**: `docs/architecture.md` §19.1, `docs/project-context/stage-9e-persistent-suite-scheduling-implementation-report.md` §9.
- **Current Implementation**: `SuiteSchedulerManager` uses a local Spring `ThreadPoolTaskScheduler` (`poolSize = 4`) to trigger due cron jobs. Atomic PostgreSQL CAS updates (`claimScheduleOccurrence`) and deterministic idempotency keys (`trigger_idempotency_key UNIQUE`) prevent duplicate execution launches even under concurrent trigger loops.
- **Operational Acceptance**: Completely safe against duplicate execution launches on a single node and resilient against node restarts.
- **Production Implication**: If multiple OpenAutomate server instances are booted against the same database without a cluster leader election mechanism, all instances will redundantly query the database for due schedules and attempt atomic CAS claims. While the atomic CAS guarantees that only one instance succeeds in launching the execution, redundant background polling creates unnecessary database contention.
- **Architectural Resolution Path**: Implement a distributed leader election protocol (e.g., Spring Integration Leader Election backed by PostgreSQL advisory locks or ShedLock) so that exactly one cluster instance manages the cron trigger registration and polling loop.
- **Milestone Assignment**: Post-Stage 9 Distributed Clustered Coordination Milestone.

### `LIM-B03`: Single-Node Concurrency Gatekeeper & Worker Quotas
- **Documented Reference**: `docs/architecture.md` §16.2, `docs/project-context/stage-9b-parallel-execution-implementation-report.md` §2.
- **Current Implementation**: `OpenAutomateConcurrencyGatekeeper` enforces worker quotas (16 global workers, 8 per project) using in-memory Java `Semaphore` instances.
- **Operational Acceptance**: Prevents local CPU/memory exhaustion and browser driver starvation on the host running the browser processes.
- **Production Implication**: Across a distributed cluster of worker nodes, total concurrency limits are enforced independently per node rather than centrally pooled. A tenant could consume up to 8 workers per node across $M$ nodes.
- **Architectural Resolution Path**: Centralized database-backed permit leasing or distributed queue dispatch (e.g., Celery/RabbitMQ or PostgreSQL queue tables) if global cluster-wide worker quotas are required.
- **Milestone Assignment**: Milestone 11 (Distributed Execution Grid & Remote Browser Runners).

### `LIM-B04`: Single-Host Browser Process Execution
- **Documented Reference**: `reverse-engineering/clone-architecture.md` §3, `AGENTS.md` §2.
- **Current Implementation**: Playwright launches Chromium, Firefox, or WebKit processes directly on the host machine running the backend JVM.
- **Operational Acceptance**: Delivers ultra-low latency (< 50ms) CDP communication and zero network proxy overhead for local desktop and standalone CI/CD execution.
- **Production Implication**: Limits concurrent browser execution capacity to the CPU and memory limits of the single backend server.
- **Architectural Resolution Path**: Integration with remote Playwright Grid instances or WebDriver BiDi remote endpoints via `browserType.connect(wsEndpoint)`.
- **Milestone Assignment**: Milestone 11 (Distributed Execution Grid & Remote Browser Runners). Stage 9F is strictly confined to local browser matrix verification and integrated closeout.

---

## 5. Category C — Future Roadmap Candidates

The following potential capabilities are described in original reverse-engineering audits or architectural proposals, but are **not yet approved requirements** for active implementation stages. They represent future roadmap candidate options.

### `CAND-C01`: Runtime Self-Healing Locators with Heuristic Scoring
- **Source Documents**: `reverse-engineering/clone-architecture.md` §4.2, `reverse-engineering/next-steps.md` §5.2, `reverse-engineering/component-map.md` §2.7.
- **Description**: In Katalon Studio, when a primary locator breaks due to application DOM changes, the engine evaluates secondary locators and records a self-healing entry. OpenAutomate's Object Repository stores multi-locator priority cascades (`TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `TEXT`, `ALT_TEXT`, `CSS`, `XPATH`). A proposed self-healing runtime would evaluate secondary locators upon timeout of the primary, log a `SELF_HEALED` warning in execution reports, and prompt the user in the Object Repository UI to accept the healed locator update.
- **Approval Status**: Unapproved Candidate Proposal (Explicitly designated post-Stage 9 in `openautomate-project-context.md` §I.2).
- **Prerequisites**: Stage 9 completion, Object Repository baseline (Stage 2).

### `CAND-C02`: Embedded Model Context Protocol (MCP) Server for External AI Agents
- **Source Documents**: `reverse-engineering/clone-architecture.md` §4.7, `reverse-engineering/next-steps.md` §6, `reverse-engineering/component-map.md` §2.8.
- **Description**: Katalon Studio exposes an internal MCP server on port 33699 (`getStudioPageSourceTool`, `getStudioClickTool`, `getStudioSetTextTool`). OpenAutomate was architecturally planned to expose a standard MCP endpoint over HTTP/SSE (`run_test`, `inspect_page`, `generate_steps`, `heal_locator`), allowing external AI coding agents (such as Antigravity IDE) to autonomously execute and repair tests.
- **Approval Status**: Unapproved Candidate Proposal.
- **Prerequisites**: Stage 9 completion, Headless Execution APIs.

### `CAND-C03`: Bi-Directional Visual Step <-> TypeScript Script Code Synchronization
- **Source Documents**: `reverse-engineering/clone-architecture.md` §4.3, `reverse-engineering/next-steps.md` §3.2.
- **Description**: Providing both a visual table step builder and a Monaco code editor tab with bi-directional synchronization between declarative YAML steps and executable TypeScript/Python scripts (`login_success.spec.ts`).
- **Approval Status**: Unapproved Candidate Proposal. OpenAutomate currently standardizes on declarative YAML definitions (`tests/<id>.yaml`) with a rich React visual step editor.
- **Prerequisites**: Core Visual Step Editor (Stage 3).

### `CAND-C04`: Mobile Automation Engine Adapter (Appium 2.x)
- **Source Documents**: `reverse-engineering/clone-architecture.md` §3, `reverse-engineering/component-map.md` §2.8.
- **Description**: Clean-room Appium 2.x client adapter sharing the same unified locator abstraction and step executor to run automated mobile tests on iOS and Android devices.
- **Approval Status**: Unapproved Candidate Proposal.
- **Prerequisites**: Core Playwright Web Engine completion.

### `CAND-C05`: API & Web Service Keyword Testing
- **Source Documents**: `reverse-engineering/component-map.md` §2.8 (`com.kms.katalon.core.webservice`).
- **Description**: Dedicated HTTP request/response test steps (`SEND_REQUEST`, `VERIFY_STATUS_CODE`, `VERIFY_JSON_PATH`) enabling unified end-to-end API and UI automation within the same test suite.
- **Approval Status**: Unapproved Candidate Proposal.
- **Prerequisites**: Declarative YAML execution engine (Stage 3, 4).

---

## 6. Category D — Deferred Validation & Operational Follow-Ups

The following verification activities relate to operational environments or external integrations that remain deferred independently of feature implementation completeness.

### `VAL-D01`: Live External Jenkins Master & Agent Daemon Integration Testing
- **Documented Reference**: `docs/security/stage-8-closeout-and-ci-integration-report.md` §5.1, `docs/project-context/openautomate-project-context.md` §H.2.
- **Scope**: Testing execution triggering and report archiving against an actual live, external Jenkins daemon master and build agent.
- **Current Status**: **Contract-Verified via MockMvc** (`JenkinsCiCdIntegrationWorkflowTest.java`).
- **Evidence**: Verified 10 HTTP scenarios (202 Accepted suite execution trigger, status polling, JSON/HTML report retrieval, token expiration, revocation, tampering, viewer blocking, cross-project IDOR defense). Live daemon testing against a real Jenkins installation remains an operational deployment activity.
- **Follow-up Trigger**: Staging or production environment deployment with pre-configured CI/CD pipelines.

### `VAL-D02`: Web Recorder Verification on Live External Target Applications
- **Documented Reference**: `AGENTS.md` §4, `README.md` Stage 6 status, `docs/project-context/openautomate-project-context.md` §H.6.
- **Scope**: Manual and automated recording against real-world external websites (e.g., SauceDemo, OrangeHRM, e-commerce stores) to verify:
  1. Navigation vs. click interaction correlation (`navigatedTo` parameter rather than redundant `OPEN_URL`).
  2. Event ordering around navigation (clicks must precede destination page interactions).
  3. Pause/resume event flush guarantees (no stale pre-pause keystrokes captured).
  4. Live timeline updates before Stop is clicked.
  5. Strict password privacy masking (`type="password"` text must be sanitized to `""`).
- **Current Status**: **Under Active Verification**. Automated integration test `PlaywrightWebRecorderIntegrationTest` passes against local mock fixtures; comprehensive real-world external target verification protocol remains active.
- **Follow-up Trigger**: Dedicated Stage 6 Target Site Verification session.

### `VAL-D03`: Multi-Node Clustered Concurrency & Recovery Verification
- **Documented Reference**: Section 4 (`LIM-B01`, `LIM-B02`).
- **Scope**: Validating concurrent workspace edits, competing cron claims, and worker lease recovery across two or more separate application server nodes sharing a PostgreSQL database and shared filesystem.
- **Current Status**: **Blocked**. Single-node concurrency is verified by unit and integration tests (e.g., `ScheduleExecutionIntegrationTest` with 5 concurrent threads, `OpenAutomateConcurrencyGatekeeperTest`). Clustered multi-node testing is blocked until clustered distributed locking infrastructure (`LIM-B01`) is implemented.
- **Follow-up Trigger**: Implementation of Post-Stage 9 Distributed Clustered Coordination Milestone.

---

## 7. Stage 9F Scope Reconciliation & Authoritative Baseline

### 7.1 Scope Divergence in Historical Documentation
A documentation divergence existed across repository files regarding the definition and scope of **Stage 9F**:

1. **Original Stage 9 Planning Assessment (`docs/project-context/stage-9-planning-and-readiness-assessment.md` §20)**:
   - Defined **Increment 9F** as: **Integrated Hardening, End-to-End Tests & Stage 9 Closeout**.
   - Focused on comprehensive security review, concurrent load verification, full regression suite execution across Stages 0–8, and final Stage 9 closeout report.
2. **README.md (historical line 415), Project Context (historical line 466), and Stage 9E Reports**:
   - Described **Stage 9F** as: **Multi-Browser Engine Matrix & Grid Node Worker Registration**.
   - Focused on multi-browser engine support (Firefox, WebKit, Chromium) and attached registration of distributed browser execution grid workers.
3. **Historical Deferred-Work Register Draft**:
   - Separated local browser matrix from later distributed infrastructure, but `LIM-B04` erroneously retained an assignment of remote browser endpoints and distributed grid registration to Stage 9F.

### 7.2 Authoritative Reconciled Scope: Stage 9F — Local Browser Matrix and Final Stage 9 Closeout
To establish an internally consistent roadmap and avoid premature architectural redesign, the scope of Stage 9F is definitively reconciled as follows:

#### Included in Stage 9F:
- **Local Browser Execution Engine Matrix**: Verify local browser execution against the supported Chromium, Firefox, and WebKit engines via the actual Playwright Java dependency and supported local installation environment.
- **Browser Lifecycle & Configuration**: Verify browser selection, launch configuration, lifecycle management, context/page isolation, cleanup, and execution result reporting.
- **Stage 9A–9E Feature Compatibility**: Verify full multi-browser compatibility with Stage 9A safe cancellation, Stage 9B parallel workers, Stage 9C heartbeat and recovery leasing, Stage 9D data-driven dataset interpolation, and Stage 9E persistent scheduling.
- **Integrated End-to-End Regression**: Perform integrated regression testing across all completed platform capabilities (authentication, authorization, project membership, tenant isolation, audit logging, Git collaboration, and workspace protections).
- **Single-Node Concurrent Load & Failure Paths**: Perform concurrent-load and failure-path verification strictly within the existing single-node architecture.
- **Final Stage 9 Closeout**: Document test evidence, concrete defects discovered, known limitations, and final Stage 9 acceptance status.

#### Excluded from Stage 9F (Deferred to Subsequent Milestones):
- **Distributed Browser-Grid Dispatch**: Centralized scheduling across remote worker instances (allocated to Milestone 11).
- **Remote Playwright Worker Registration**: Worker registration protocols and heartbeat management across remote machines (allocated to Milestone 11).
- **Central Distributed Worker Queue**: Multi-tenant, cross-machine queueing infrastructure (allocated to Milestone 11).
- **Cluster-Wide Worker-Permit Enforcement**: Cross-node concurrency gatekeeper leasing (allocated to Milestone 11).
- **Distributed Locking or Leader Election**: PostgreSQL advisory locks or Redlock across clustered backend servers (allocated to Milestone 10).
- **Multi-Node Workspace Coordination or Recovery**: Shared filesystem concurrency and cluster-wide sweeper reconciliation (allocated to Milestone 10).

> [!NOTE]
> Stage 9F is **COMPLETED & CLOSED** as of Stage 9F execution verification. See [`stage-9f-implementation-and-closeout-report.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/stage-9f-implementation-and-closeout-report.md).

---

## 8. Dependency-Aware Post-Stage-9 Roadmap

Based on verified prerequisites and architectural dependencies, the recommended sequence for post-Stage 9 development is:

```mermaid
graph TD
    S9E["Stage 9E: Persistent Scheduling<br/>(COMPLETED & CLOSED)"] --> S9F["Stage 9F: Local Browser Matrix<br/>& Final Stage 9 Closeout<br/>(COMPLETED & CLOSED)"]
    S9F --> M10["Milestone 10: Clustered Distributed Coordination<br/>(PostgreSQL Advisory Locks, Redlock, Cluster Sweepers)"]
    M10 --> M11["Milestone 11: Distributed Execution Grid<br/>& Remote Browser Runners"]
    S9F --> M12["Milestone 12: Enterprise Identity & Observability UX<br/>(PAT UI, Admin Audit Explorer UI)"]
    M10 --> M13["Milestone 13: Execution Resilience & Healing<br/>(Self-Healing Locators, Test Retries)"]
    M11 --> M14["Milestone 14: AI Studio Assist & Embedded MCP Server"]
    M11 --> M15["Milestone 15: Cross-Platform Expansion<br/>(Appium Mobile, API Testing)"]
```

### Proposed Milestone Inventory

#### Milestone 9F: Local Browser Matrix & Final Stage 9 Closeout
- **Status**: **COMPLETED & CLOSED** (See [`docs/project-context/stage-9f-implementation-and-closeout-report.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/stage-9f-implementation-and-closeout-report.md)).
- **Scope**:
  - Local browser engine verification across Chromium, Firefox, and WebKit within existing single-node Playwright Java runtime.
  - Browser selection, launch configuration, lifecycle, isolation, cleanup, and result reporting.
  - Full compatibility verification across Stage 9A (cancellation), Stage 9B (parallel workers), Stage 9C (heartbeats/fencing), Stage 9D (data-driven execution), and Stage 9E (persistent scheduling).
  - Multi-stage end-to-end regression validation (auth, RBAC, Git, workspace protections, execution reporting).
  - Single-node concurrent load and failure-path verification.
  - Final Stage 9 acceptance report and closeout.
- **Prerequisites**: Stage 9E completed.
- **Excluded**: Remote distributed browser grid dispatch, remote worker registration, and clustered coordination (allocated strictly to Milestone 10 and Milestone 11).

#### Milestone 10: Clustered Distributed Coordination & Multi-Node Scalability
- **Status**: Proposed.
- **Scope**:
  - Replace JVM-local `ConcurrentHashMap<String, ReentrantLock>` in `ProjectConcurrencyLockService` with PostgreSQL Advisory Locks (`pg_advisory_xact_lock` / `pg_advisory_lock` keyed by project ID 64-bit hash) or Redis Redlock.
  - Cluster leader election for `SuiteSchedulerManager` using Spring Integration Leader Election backed by PostgreSQL advisory locks or ShedLock.
  - Distributed database-backed workspace creation leases and cluster-wide sweeper reconciliation.
  - Multi-node concurrency and recovery integration test suite (`VAL-D03`).
- **Prerequisites**: Stage 9 Closeout.

#### Milestone 11: Distributed Execution Grid & Remote Browser Runners
- **Status**: Proposed.
- **Scope**:
  - Worker node agent registration protocol.
  - Remote Playwright browser execution via `browserType.connect(wsEndpoint)` or Playwright Grid containers.
  - Centralized cluster-wide worker queueing and permit allocation.
- **Prerequisites**: Milestone 10 (Clustered Coordination).

#### Milestone 12: Enterprise Identity & Observability UX
- **Status**: In Progress (Phase 1 & Phase 2 Complete).
- **Canonical Plan**: `docs/project-context/milestone-12-implementation-plan.md`.
- **Scope**:
  - Personal Access Token (PAT) management screen in user profile (`DEF-A01`) — **Completed & Verified (Phase 1)**.
  - Platform Administrator Audit Log Explorer UI with date filtering, actor search, and CSV export (`DEF-A02`) — **Completed & Verified (Phase 2)**.
  - Operational maintenance dashboard for orphaned workspace directory quarantine and purge (`DEF-A03`) — Complete & Closed (Phase 3).
- **Prerequisites**: Stage 8E10, Stage 8E12.


#### Milestone 13: Execution Resilience & Self-Healing Locators
- **Status**: Proposed Candidate.
- **Scope**:
  - Self-healing locator execution fallback algorithm with weighted heuristic scoring (`CAND-C01`).
  - Visual "Healed Locators" review prompt in Object Repository manager.
  - Configurable test case retry on failure (`retryOnFailure: 1..3`) (`DEF-A05`).
  - Excel (`.xlsx`) data provider ingestion support (`DEF-A04`).
- **Prerequisites**: Stage 9D, Stage 9E.

#### Milestone 14: AI Studio Assist & Embedded Model Context Protocol (MCP) Server
- **Status**: Proposed Candidate.
- **Scope**:
  - Embedded MCP server exposing OpenAutomate tools over standard HTTP/SSE transport (`CAND-C02`).
  - In-app Studio Assist panel for natural-language test generation and locator refactoring.
- **Prerequisites**: Core headless execution APIs, Object Repository.

#### Milestone 15: Cross-Platform Expansion (Mobile & API Automation)
- **Status**: Proposed Candidate.
- **Scope**:
  - Appium 2.x mobile automation engine adapter for iOS and Android (`CAND-C04`).
  - Web service and REST API test keyword actions (`CAND-C05`).
- **Prerequisites**: Declarative YAML execution engine (Stage 3, 4).

---

## 9. Permanent Architectural & Security Invariants

All future work on deferred items or subsequent milestones must strictly preserve the architectural and security invariants established across Stages 0–9E:

1. **Centralized RBAC Enforcement**: All project-scoped mutations and executions must evaluate permissions through `ProjectSecurityService.requirePermission(...)`. No direct repository, filesystem, or scheduler operation may bypass tenant or project permission checks.
2. **Mandatory Project Ownership**: Every project must have an authoritative `owner_id UUID NOT NULL REFERENCES users(id)` and an atomic single-owner membership constraint. Orphaned projects are strictly prohibited.
3. **Execution-Time Security & Auto-Disable**: Scheduled and background executions must re-verify creator user status and project permissions at execution time. Deactivated or unauthorized creators trigger immediate schedule auto-disable and audit event generation.
4. **Driverless Playwright Execution**: Core web automation relies on Playwright Java without intermediate WebDriver bridge binaries.
5. **Thread Confinement**: Playwright objects (`Page`, `BrowserContext`, `Browser`) remain strictly confined to their owning worker thread. Watchdog or recovery threads must never invoke Playwright instances across threads.
6. **Deterministic Fencing & CAS Updates**: All operational state changes (`executions`, `suite_executions`, `suite_schedules`) must use conditional compare-and-set updates with monotonically increasing generation counters (`claim_generation`) to prevent stale writes.
7. **Zero Dual-Writes & Zero Read Fallbacks**: Shareable YAML definitions reside in Git-backed project workspaces; operational execution data resides in PostgreSQL; execution artifacts reside in the configured persistent storage root with streaming SHA-256 integrity verification.
8. **Forward-Only Database Migrations**: Historical Flyway migrations (V1–V7) must never be modified. All schema changes must follow forward-only numbered Flyway scripts.
