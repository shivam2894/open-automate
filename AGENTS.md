# OpenAutomate — AI Agent Development Instructions & Reverse-Engineering Guidance

> **Scope**: This document defines persistent development instructions, architectural constraints, and reverse-engineering evidence protocols for all AI coding agents working on the OpenAutomate repository.

---

## 1. Core Operating Principles

Future AI coding sessions working on this repository MUST adhere to these mandatory principles:

1. **Consult Reverse-Engineering Evidence First**: Before implementing, refactoring, or modifying any feature whose behavior, file format, workflow, or mental model overlaps with Katalon Studio, inspect the relevant reports in `reverse-engineering/`.
2. **Search for Concrete Evidence**: Do not merely list the `reverse-engineering/` directory or read only its top-level summary. Use search/grep to locate specific schemas, class names, keyword signatures, and sequence diagrams.
3. **Distinguish Evidence Categories**: In all planning and reporting, explicitly distinguish:
   - **Verified Observations**: Directly extracted from decompiled bytecode, shipped source JARs, active processes, or XML schemas.
   - **Documented Reference Behavior**: Described in official Katalon or Playwright documentation.
   - **Inferences**: Deduced from architectural patterns, class naming, or partial runtime traces.
   - **New Design Decisions**: Clean-room architectural choices made specifically for OpenAutomate.
4. **Never Invent Reference Behavior**: Never claim that an inferred or assumed behavior has been verified in Katalon Studio. If a behavior is unverified or evidence is absent in `reverse-engineering/`, explicitly state that evidence is unavailable.
5. **Consult Existing OpenAutomate Architecture**: Always review `README.md`, `docs/architecture.md`, and the active code in `backend/` and `frontend/` before proposing changes.
6. **Reuse Existing Foundations**: Reuse existing services, DTOs, domain models, validation logic, locator cascade strategies, and UI patterns. Do NOT rebuild parallel abstractions or invent duplicate models.
7. **Preserve Fixed Behavior & Enforce Regressions**: Never break or weaken previously implemented and verified capabilities (e.g., text coalescing, password privacy masking, object reuse, reference validation, pause/resume). Always write automated regression tests.
8. **Update Architecture Documentation**: When making a significant design decision, updating an API schema, or changing lifecycle behavior, update `docs/architecture.md` and `README.md`.
9. **Report Evidence and Gaps**: Every plan and summary must explicitly cite which `reverse-engineering/` documents were consulted, what evidence they provided, and what was inferred or unavailable.
10. **Maintain Strict Scope**: Avoid rebuilding working functionality, introducing unsolicited dependencies, or jumping ahead to unassigned stages.
11. **No Backward Compatibility for Development-Era Data or Architecture**: OpenAutomate is under active development. Never preserve obsolete architecture, duplicate representations, transitional shims, or compatibility adapters solely to support legacy development data or obsolete code. When changes are justified, refactor cleanly and use forward-only migrations. However, existing application functionality that depends on modified tables, services, APIs, or components must continue to work after changes; always update all affected consumers and write regression tests.

---

## 2. Project Technology Stack & Architecture

### Backend
- **Runtime**: Java 17 (OpenJDK 17 LTS).
- **Framework**: Spring Boot 3.3.5.
- **Build Tool**: Apache Maven (3.8+).
- **Browser Automation Core**: Playwright for Java 1.48.0 (Chromium, Firefox, WebKit).
- **Serialization**: Jackson 2.17+ (YAML via `dataformat-yaml` and JSON).
- **Testing**: JUnit 5, AssertJ, MockMvc, Mockito.
- **Default Port**: `8080` (Base API prefix: `/api/v1`).
- **Data Storage**: Local filesystem (`~/.openautomate/` for registry; `~/openautomate-workspace/` for project workspaces).

### Frontend
- **Framework**: React 18 with TypeScript.
- **Build Tool / Bundler**: Vite 5.
- **Styling**: Tailwind CSS with custom utility components.
- **Icons**: Lucide React.
- **Testing**: Vitest, React Testing Library, jsdom.
- **Default Port**: `5173` (Vite dev proxy forwards `/api/*` to `http://localhost:8080`).

---

## 3. Current Implementation Status & Stage Boundaries

| Stage | Name | Status | Key Subsystems & Artifacts |
| :--- | :--- | :--- | :--- |
| **Stage 0** | Application Foundation | **Completed** | Spring Boot + Vite setup, error handler, API client, Vitest + JUnit suites. |
| **Stage 1** | Project Management | **Completed** | `automate.yaml`, registry service, project directory isolation, filesystem validation. |
| **Stage 2** | Object Repository | **Completed** | `<projectId>/objects/<id>.yaml`, multi-locator priorities (8 strategies), atomic file writes, React Object Repository manager. |
| **Stage 3** | Test Case Authoring | **Completed** | `<projectId>/tests/<id>.yaml`, 7 actions (`OPEN_URL`, `CLICK`, `SET_TEXT`, `CLEAR_TEXT`, `VERIFY_*`), offline validator, React visual step editor. |
| **Stage 4** | Playwright Execution Engine | **Completed** | Live Chromium execution, priority locator cascade, SSRF `NetworkSafetyValidator`, execution modal, execution history. |
| **Stage 5** | Web Spy / Object Spy | **Completed** | Real-browser element inspection, semantic locator candidate generation, live DOM uniqueness check, one-click repo persistence. |
| **Stage 6** | Web Recorder & Playback | **Under Active Verification** | Browser recording agent, action capture, password masking, step coalescing, object reuse, test case generation, playback. **See Section 4 for critical ongoing defect verification.** |
| **Stage 7** | Test Suites & Sequential Execution | **Completed** | `<projectId>/suites/<id>.yaml`, execution modes (`ISOLATED`, `SHARED_SESSION`), failure policies, suite execution drawer & modal. |
| **Stage 8A** | Persistence Architecture Audit & Clean-Start Plan | **Completed** | Full architectural audit of hybrid storage, clean-start governance without legacy data migrations. |
| **Stage 8B** | PostgreSQL Foundation & Operational Persistence | **Completed** | Flyway-managed schema, PostgreSQL 14+ operational repositories (projects, executions, step results, locator attempts, suite executions, suite-case links, artifact metadata), transactional boundaries, zero dual-write, zero read fallbacks. |
| **Stage 8C** | Git-Backed YAML Definitions & Collaboration | **Completed** | Embedded Eclipse JGit, project-scoped concurrency locks, immutable Git-tree definition resolution, ETag/If-Match optimistic locking, full Git collaboration REST APIs & React UI (branches, remotes, diffs, sync, conflict resolution). |
| **Stage 8D** | Persistent Artifact Storage Hardening | **Completed** | Configurable filesystem artifact storage root (`OPENAUTOMATE_ARTIFACTS_DIR`), streaming SHA-256 integrity calculation, MIME detection, PostgreSQL metadata synchronization (`execution_artifacts`), path traversal & symlink defense, corruption detection API. |
| **Stage 8E** | Enterprise Authentication, Authorization & RBAC | **In Progress (8E4 Audited & Passed)** | Sub-stages 8E1, 8E2, 8E3, 8E4 Completed & Audited. Spring Security, stateful sessions (`JSESSIONID`) + `XSRF-TOKEN` CSRF, consolidated clean schema (`V1`), User/Role/Membership/Audit persistence, mandatory project ownership, safe first-admin bootstrap, auth endpoints, React login/logout, session lifetime & immediate revocation on suspension/deactivation (`AccountStatusFilter`), forced password change modal isolation. Next: 8E5 (Project Membership & RBAC). |
| **Stage 8F** | Security Hardening & End-to-End Validation | *Planned* | Comprehensive security audit, concurrent transaction stress testing, end-to-end integration. |
| **Stage 9** | Test Suites Parallel Workers, Heartbeats, Data-Driven & Scheduling | **Completed & Closed (9A–9F)** | Sub-stages 9A (Safe Cancellation), 9B (Multi-Worker Parallel Execution), 9C (Heartbeats, Lease Recovery & Fencing), 9D (Data-Driven Test Execution), 9E (Persistent Suite Scheduling & Time-Triggered Execution), and 9F (Local Browser Matrix & Final Stage 9 Closeout) completed and verified. Distributed grid execution decoupled to Milestone 11. |
| **Milestone 10** | Clustered High-Availability & Leader Election | **Completed & Closed (10A–10E)** | Multi-node cluster coordination, PostgreSQL advisory locks, cluster scheduler leader election, zero-loss node failover, and operational clustering. |
| **Milestone 11** | Distributed Execution Grid & Remote Browser Runners | **Completed & Closed (11A–11G)** | Sub-stages 11A–11G Completed & Verified. Standalone worker runtime daemon (`openautomate-worker.jar`), PostgreSQL `SKIP LOCKED` dispatch queue, Playwright Chromium/Firefox/WebKit execution, streaming artifact upload, cluster recovery sweeper, monotonic lease fencing, and React Admin Grid Management dashboard. |

---

## 4. Stage 6 Special Focus & Verification Protocol

> **CRITICAL DIRECTIVE**: Stage 6 (Web Recorder) is currently undergoing manual verification against real target sites (e.g., SauceDemo). **Do NOT assume defects are resolved or mark them as fixed merely because an earlier agent report claimed success.**

When working on or verifying Stage 6, agents must explicitly check and test:

1. **Navigation vs. Interaction Distinction**:
   - Browser navigation caused by a user action (e.g., clicking `Login` or a product link) MUST be correlated with the originating click step (`navigatedTo: <url>`). It must NOT be recorded as an independent, redundant `OPEN_URL` step.
   - Genuine user-initiated navigation (initial session URL, or explicit navigation via the recorder toolbar) MUST continue to produce an `OPEN_URL` step.
   - Redirect chains must collapse into destination updates rather than creating extra steps.
2. **Event Ordering Around Navigation**:
   - Clicking a link or submit button must retain the click as the user action before subsequent interactions on the new page are captured.
   - Timing races between CDP's `frameNavigated` event and the browser runtime's async `CLICK` binding must not cause out-of-order steps or drop clicks.
3. **Pause / Resume Event Flush Guarantee**:
   - Clicking Pause MUST flush in-browser debounced text and commit pending events before setting the session status to `PAUSED`.
   - Interactions performed while paused must be rejected.
   - Resuming must start a fresh capture interval without replaying stale pre-pause events.
   - Stopping and saving must apply the same flush guarantees.
4. **Live Timeline Updates**:
   - Moving from username to password or clicking a control MUST expose the completed step in the React timeline while recording continues, without requiring the user to click Stop.
   - In-place parameter updates (typing text, updated navigation targets) must be detected and reflected by the UI polling loop.
   - Out-of-order network responses must be discarded via sequence request tracking.
5. **Strict Privacy Masking**:
   - Password fields (`type="password"`, autocomplete passwords, or `data-sensitive`) MUST always have their text sanitized to empty string (`""`) in both agent and backend. Never expose secrets in the timeline, logs, or saved YAML.
6. **Object Repository Integrity**:
   - Every step referencing an element must resolve to a valid, persisted object in the project's Object Repository. No dangling `MISSING IN REPO` references are allowed.

---

## 5. Reverse-Engineering Evidence Map & Lookup Procedure

The `reverse-engineering/` directory contains detailed technical audits and analyses of Katalon Studio 11.6.0 (Build 239). Before touching any related feature, search the corresponding documents listed below.

```
reverse-engineering/
├── application-inventory.md    # Technical audit of installed app, OSGi plugins, JRE, Mach-O binary
├── clone-architecture.md       # Clean-room architectural evaluation (Playwright, YAML, desktop shells)
├── component-map.md            # Subsystem maps, component responsibility ledgers, sequence diagrams
├── next-steps.md               # 5-milestone implementation roadmap
├── phase-a-b-initial-report.md # Reverse-engineering tool verification (REA, Hopper, Mach-O, JVM)
└── workflow-evidence.md        # Behavioral analysis of 8 core Katalon workflows with XML schemas
```

### Feature-to-Evidence Matrix

| Automation Feature | Primary Evidence Document | Relevant Sections & Evidence | Known Gaps / Inferences |
| :--- | :--- | :--- | :--- |
| **Object Repository & Locators** | `workflow-evidence.md`<br/>`component-map.md`<br/>`clone-architecture.md` | - `workflow-evidence.md` §2 (Workflow 4: Create Object Repository Entry, XML schema `WebElementEntity.xml`).<br/>- `component-map.md` §2.7 (Object Repository & Smart XPath).<br/>- `clone-architecture.md` §4.1 (YAML object model). | Heuristic weight scoring for self-healing locator fallback is encapsulated in bytecode and partially inferred. |
| **Test Cases & Script Authoring** | `workflow-evidence.md`<br/>`component-map.md` | - `workflow-evidence.md` §2 (Workflow 2: Create Test Case, `TestCaseEntity.xml`; Workflow 3: Browser Interactions & Assertions).<br/>- `component-map.md` §2.4, §2.5 (Core Engine & Groovy Script Engine). | Katalon splits `.tc` XML metadata from `.groovy` scripts; OpenAutomate intentionally unifies these into single declarative YAML files. |
| **Web Spy (Object Spy)** | `application-inventory.md`<br/>`next-steps.md`<br/>`workflow-evidence.md` | - `application-inventory.md` §4.1 (Plugins: `com.kms.katalon.composer.spy`).<br/>- `next-steps.md` §4 (Milestone 3: CDP-Injected Web Spy & Smart Locators).<br/>- `workflow-evidence.md` §2 (Workflow 4: Element inspection). | Katalon's internal Eclipse SWT spy dialog was blocked from live UI capture by macOS TCC; OpenAutomate uses a clean-room CDP/Playwright injection agent. |
| **Web Recorder & Event Capture** | `application-inventory.md`<br/>`next-steps.md` | - `application-inventory.md` §4.1 (Plugins: `com.kms.katalon.composer.recorder`).<br/>- `next-steps.md` §4 (Milestone 3: Interactive Web Recorder). | Katalon's browser recorder extension details were not decompiled in the initial audit. OpenAutomate implements a dedicated in-browser JavaScript agent (`openautomate-recorder-agent.js`) communicating over Playwright bindings. |
| **Execution Engine & Runner** | `component-map.md`<br/>`workflow-evidence.md`<br/>`clone-architecture.md` | - `component-map.md` §2.6 (WebUI Module keywords), §3.1 (Test Case Execution Sequence Diagram).<br/>- `workflow-evidence.md` §2 (Workflow 5: Execute a Test).<br/>- `clone-architecture.md` §3 (Playwright vs. WebDriver evaluation). | Katalon relies on Selenium 4 + native WebDriver binaries; OpenAutomate intentionally uses driverless Playwright Java for speed and auto-waiting. |
| **Execution Reporting & Logs** | `workflow-evidence.md`<br/>`component-map.md`<br/>`next-steps.md` | - `workflow-evidence.md` §2 (Workflow 6: Inspect Execution Logs & Reports, `.log` & `JUnit_Report.xml` formats).<br/>- `component-map.md` §2.5 (`KeywordLogger`).<br/>- `next-steps.md` §2.2 (Milestone 1 JUnit XML & HTML report templates). | Full HTML report generator is scheduled for Stage 8. |
| **Test Suites & Data-Driven** | `workflow-evidence.md`<br/>`component-map.md`<br/>`next-steps.md` | - `workflow-evidence.md` §2 (Workflow 7: Create Test Suite, `TestSuiteEntity.xml`; Workflow 8: Data-Driven Iterations).<br/>- `component-map.md` §3.2 (Data-Driven Iteration Sequence Diagram).<br/>- `next-steps.md` §5 (Milestone 4: Test Suites & Parallel Workers). | Scheduled for Stage 7. |
| **AI Assist & MCP Integration** | `application-inventory.md`<br/>`component-map.md`<br/>`phase-a-b-initial-report.md` | - `application-inventory.md` §1, §4.1 (`com.katalon.automation.mcp` on port 33699).<br/>- `component-map.md` §2.8 (Studio Automation MCP Server & Tools).<br/>- `phase-a-b-initial-report.md` §2 (Active MCP tools). | Verified active MCP tools in Katalon: `getStudioPageSourceTool`, `getStudioClickTool`, `getStudioSetTextTool`. |

### Evidence Search Procedure for AI Agents
When starting a task:
1. Identify the domain of the task (e.g., Recorder, Spy, Object Repository, Test Execution).
2. Use `grep_search` on `reverse-engineering/` with specific terms (e.g., `WebElementEntity`, `smart-xpath`, `TestCaseExecutor`, `framenavigated`).
3. View the matching sections using `view_file`.
4. Note which findings are **verified facts** from Katalon 11.6.0 versus clean-room design recommendations in `clone-architecture.md`.
5. Explicitly state the evidence source in your initial plan and response.

---

## 6. Development Workflow & Quality Gates

Before declaring any coding task complete, execute and pass all applicable quality gates:

1. **Backend Tests**:
   ```bash
   cd backend && mvn test
   ```
   All unit, controller, and integration tests must pass (242+ tests).
2. **Frontend Tests**:
   ```bash
   cd frontend && npm test -- --run
   ```
   All Vitest component and hook tests must pass (98+ tests).
3. **Frontend Production Build**:
   ```bash
   cd frontend && npm run build
   ```
   Zero TypeScript compiler errors or Vite build failures.
4. **Live Playwright Integration Tests**:
   Ensure integration tests running live Chromium instances (e.g., `PlaywrightBrowserExecutionIntegrationTest`, `PlaywrightWebSpyIntegrationTest`, `PlaywrightWebRecorderIntegrationTest`) pass completely.
5. **Regression Protection**:
   Never weaken test assertions to pass a build. If a change alters expected behavior, justify the change against architecture specifications and update tests deliberately.

---

## 7. Enterprise Authentication, RBAC & Security Safeguards (Stage 8E+)

All future development on OpenAutomate MUST comply with these mandatory security rules:

1. **Authentication by Default**: Every REST endpoint must require authentication unless explicitly designated and justified as public (e.g. `/api/v1/auth/login`, `/api/v1/auth/csrf`).
2. **Centralized RBAC & Project Isolation**: All project-scoped operations must enforce permissions through `ProjectSecurityService.hasPermission(projectId, permission)`. Raw database or filesystem operations bypassing tenant/project checks are strictly prohibited.
3. **Mandatory Project Ownership**: Every project must have an authoritative `owner_id UUID NOT NULL REFERENCES users(id)` and a corresponding `OWNER` membership. Orphaned or unowned projects must never be created.
4. **Enterprise Security Standards**: Follow OWASP ASVS Level 2, OWASP Top 10, and NIST SP 800-63B guidelines. Passwords must be hashed with BCrypt (cost >= 12) or Argon2id. Never serialize passwords, secrets, or tokens in API responses or logs.
5. **Preserve JGit Safety & Locking**: Authorization checks must evaluate before acquiring `ProjectConcurrencyLockService` locks. Never bypass dirty-working-tree guards, remote divergence checks, or commit verification.
6. **Preserve Persistent Storage & Integrity**: Maintain fail-fast validation for `OPENAUTOMATE_ARTIFACTS_DIR`, strict path traversal regex (`SAFE_FILENAME_PATTERN`), and streaming SHA-256 integrity verification.
7. **Separation of Project Definitions & Artifacts**: Shareable YAML definitions (tests, suites, objects) remain in Git-backed project workspaces; runtime execution artifacts (traces, videos, reports) remain in centralized persistent storage.
8. **No Dual Writes or Unmanaged Schemas**: Schema changes must strictly follow Flyway sequential versioning. Never introduce dual-write systems or silent read fallbacks.
9. **Security-Negative & Regression Testing**: Every new controller endpoint or service mutation must be accompanied by automated security tests verifying:
   - 401 when unauthenticated.
   - 403 when authenticated as a non-member (IDOR prevention).
   - 403 when authenticated as `VIEWER` attempting mutation.
   - 200/201 when authenticated as authorized `MAINTAINER` or `OWNER`.
10. **Zero Hardcoded Credentials**: Never hardcode administrator or test credentials in production code, configuration files, or properties. First-admin provisioning must use environment variables or runtime-generated one-time credentials displayed once through an access-controlled mechanism.
11. **Strict CORS & CSRF**: Never use wildcard `@CrossOrigin(origins = "*")` on authenticated endpoints. Maintain CSRF token validation on all mutating endpoints. Distinguish the JavaScript-readable `XSRF-TOKEN` cookie from the HttpOnly session cookie.
12. **Authorization Invariants & Safe Overrides**: Platform administrators do NOT silently bypass project tenancy; administrative overrides must be explicit policies. Demoting or removing the last project owner is strictly prohibited unless an atomic replacement is assigned. Child resources (executions, artifacts, recorder sessions) must always be validated against their enclosing project before modification or return.
13. **Evidence Before Completion**: Verify security assertions with actual `mvn test` execution and explicit test logs before claiming task completion.
