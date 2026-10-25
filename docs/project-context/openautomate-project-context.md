# OpenAutomate — Comprehensive Project Context & Architecture Ledger

> **Document ID**: `OA-CTX-RECOVERY-001`  
> **Status**: **AUTHORITATIVE CONTEXT RECOVERY BASELINE**  
> **Target Milestone**: Post-Stage 8 Closeout / Stage 9 Pre-Gate  
> **Date**: October 24, 2026  
> **Author**: Antigravity Autonomous Systems Architecture & Security Specialist  
> **Current Version**: 1.0.0  
> **Stage 9 Implementation Status**: **STRICTLY BLOCKED** (Pending Explicit Human Authorization)

---

## Section A — Project Overview

### A.1 Purpose & Mission
**OpenAutomate** is a modern, independent, clean-room automated web testing platform inspired by commercial test authoring tools such as Katalon Studio. It unifies declarative, human-readable YAML test and object definitions with the execution speed, modern DevTools protocol (CDP) capabilities, and auto-waiting guarantees of Playwright for Java. It is built to serve both QA test engineers authoring tests visually or recording browser interactions and automated enterprise CI/CD execution environments requiring cryptographic machine authentication, fine-grained Role-Based Access Control (RBAC), and robust data integrity.

### A.2 Technology Stack & Verified Versions

| Layer | Technology | Verified Version | Purpose & Constraints |
| :--- | :--- | :--- | :--- |
| **Backend Runtime** | Java (OpenJDK LTS) | **17** | Core backend language runtime (`java.version: 17` in `pom.xml`). |
| **Backend Framework**| Spring Boot | **3.3.5** | Dependency injection, MVC REST APIs, validation, transactional management. |
| **Security Engine** | Spring Security | **6.3.4** (via Boot 3.3.5) | Stateful session security, BCrypt (cost 12), RBAC, Bearer API token filters. |
| **Browser Engine** | Microsoft Playwright Java | **1.48.0** | Headless and headed Chromium, Firefox, WebKit automation; CDP event capture. |
| **Database** | PostgreSQL | **14+** (tested against **18.3**) | Operational persistence, foreign keys, deferred triggers, partial unique indexes. |
| **Schema Migration** | Flyway | **10.15.0** (with PostgreSQL ext) | Strict sequential SQL migrations (`V1`, `V2`); zero unmanaged DDL (`validate`). |
| **Git Engine** | Eclipse JGit | **6.9.0.202403050737-r** | Embedded Git version control for project YAML definitions. |
| **YAML Serialization**| Jackson YAML Dataformat | **2.17.2** (via Boot) | Bi-directional YAML serialization for `automate.yaml`, tests, objects, suites. |
| **Frontend Runtime** | Node.js / React | **React 18.3.1**, React DOM **18.3.1** | Component-based visual desktop and web user interface. |
| **Language & Typings**| TypeScript | **5.6.3** | Strict static type checking across all client modules and API contracts. |
| **Build & Bundler** | Vite | **5.4.11** | Fast development server with proxy (`/api` -> `8080`) and optimized production build. |
| **Frontend Styling** | Tailwind CSS | **3.4.15** | Design system styling with custom utility components. |
| **Iconography** | Lucide React | **0.460.0** | Clean, accessible SVG iconography throughout workspace navigation. |
| **Frontend Testing** | Vitest & React Testing Library | **Vitest 2.1.5**, RTL **16.0.1** | Fast jsdom-based component, context, and client integration test runner. |

### A.3 High-Level System Architecture

OpenAutomate adheres to a **hybrid architectural storage model** designed around strict separation of concerns:

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                                 CLIENT INTERFACES                                      │
│  React 18 SPA (Vite / Port 5173)         External CI/CD (Jenkins, GitHub Actions, cURL)│
└───────────────────────────┬───────────────────────────────────┬────────────────────────┘
                            │ Cookie + X-XSRF-TOKEN             │ Bearer oat_s_... / oat_p_...
                            ▼                                   ▼
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                         SPRING BOOT BACKEND ENGINE (Port 8080)                          │
│                                                                                        │
│  [Spring Security Filter Chain]                                                        │
│   ├── ApiTokenAuthenticationFilter (Stateless Bearer, 256-bit entropy, SHA-256)        │
│   ├── SessionLifetimeFilter (12h absolute max session timeout)                         │
│   ├── AccountStatusFilter (Immediate revocation on user SUSPENDED/DEACTIVATED)         │
│   ├── MustChangePasswordFilter (Forced credential change modal isolation)              │
│   └── CsrfCookieFilter (CookieCsrfTokenRepository.withHttpOnlyFalse)                   │
│                                                                                        │
│  [Centralized Authorization & Concurrency Layer]                                       │
│   ├── ProjectSecurityService (Tenant boundaries, role evaluation, IDOR prevention)     │
│   ├── ProjectConcurrencyLockService (Single-JVM per-project path ReentrantLock)        │
│   └── SecurityAuditService (Transactional audit event persistence)                     │
│                                                                                        │
│  [Subsystem Controllers & Services]                                                    │
│   ├── Project & Membership Management    ├── Playwright Web Spy & Web Recorder         │
│   ├── Object Repository & Test Authoring ├── Test Suite Sequential Execution Engine    │
│   ├── JGit Repository Service            ├── Workspace Creation Lease Reconciliation   │
│   └── Service Accounts & API Tokens      └── Centralized Artifact Storage Service      │
└──────────────┬───────────────────────────────┬───────────────────────────┬─────────────┘
               │                               │                           │
               ▼                               ▼                           ▼
┌───────────────────────────────┐ ┌─────────────────────────┐ ┌──────────────────────────┐
│   POSTGRESQL 14+ DATABASE     │ │ GIT-BACKED WORKSPACES   │ │ PERSISTENT ARTIFACT ROOT │
│   (Relational / Operational)  │ │ (Declarative YAML)      │ │ (Runtime Artifacts)      │
│                               │ │                         │ │                          │
│ • users & platform roles      │ │ • automate.yaml         │ │ • Playwright traces      │
│ • projects & memberships      │ │ • objects/<id>.yaml     │ │ • Failure screenshots   │
│ • executions & step results   │ │ • tests/<id>.yaml       │ │ • Step screenshots       │
│ • suite executions & cases    │ │ • suites/<id>.yaml      │ │ • HTML & JSON reports    │
│ • service accounts & tokens   │ │ • .git/ repository      │ │ • Streaming SHA-256 hash │
│ • execution artifact metadata │ │ • .quarantine/ isolation│ │ • Path traversal defense │
│ • security audit events       │ │ • creation leases (.json│ │ • Configurable directory │
└───────────────────────────────┘ └─────────────────────────┘ └──────────────────────────┘
```

1. **Declarative Definitions (Git-Backed Project Workspaces)**:
   - Reside on disk under `~/openautomate-workspace/<projectId>/` (or custom configured paths).
   - Test cases, Object Repository entries, and test suites are stored as clean, declarative YAML files.
   - Version-controlled natively with embedded Eclipse JGit.
   - Fully portable between machines and team repositories.
2. **Operational & Identity Persistence (PostgreSQL Database)**:
   - Stores users, platform roles, project tenancy, project memberships, execution records, step timings, locator attempt histories, service accounts, hashed API tokens, artifact metadata, and security audit events.
   - Managed strictly via Flyway migrations (`V1` baseline and `V2` increments).
   - Zero dual-write architectures; zero fallback reads.
3. **Runtime Execution Artifacts (Persistent Filesystem Storage)**:
   - Playwright `.zip` traces, full-page failure screenshots, step capture PNGs, and self-contained HTML/JSON execution reports are stored in a dedicated persistent directory (`OPENAUTOMATE_ARTIFACTS_DIR`, default `~/.openautomate/artifacts`).
   - Metadata, filesystem paths, MIME types, byte sizes, and streaming SHA-256 integrity checksums are registered in PostgreSQL (`execution_artifacts`).
   - Protected against path traversal breakouts and symlink spoofing.

### A.4 Main Application Entry Points
- **Backend Application**: [`com.openautomate.OpenAutomateApplication`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/OpenAutomateApplication.java) (Spring Boot, default port `8080`, base API path `/api/v1`).
- **Frontend Application**: [`frontend/src/main.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/main.tsx) routing to [`frontend/src/App.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/App.tsx) (Vite development port `5173`).

---

## Section B — Documentation Index

The following table indexes all authoritative documentation, security specifications, audit reports, and integration guides currently present in the OpenAutomate repository:

| Document Path | Purpose | Authority / Status | Important Dependencies & Notes |
| :--- | :--- | :--- | :--- |
| [`AGENTS.md`](file:///Users/shivam/Desktop/open-automate/AGENTS.md) | Mandatory AI agent development rules, security directives, test gates, evidence protocols, and Stage 9 prohibition. | **Permanent Mandate** | Loaded automatically into context; takes precedence over instructions. |
| [`README.md`](file:///Users/shivam/Desktop/open-automate/README.md) | High-level system overview, technology stack, directory structure, and getting started guide. | Informational / Architectural | Summarizes Stages 0–8; marks Stage 9 as strictly blocked. |
| [`docs/architecture.md`](file:///Users/shivam/Desktop/open-automate/docs/architecture.md) | Master system architecture, locator cascade specifications, storage design, and single-node concurrency boundaries. | **Authoritative Specification** | Contains Section 14 (Single-Node Concurrency Boundary) and Section 15 (Stage Roadmap). |
| [`docs/security/stage-8-closeout-and-ci-integration-report.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8-closeout-and-ci-integration-report.md) | Final Stage 8 closeout verdict, test scorecard (616 backend, 154 frontend), and resolution of findings F-01, F-02, F-03. | **Authoritative Acceptance** | Declares Stage 8 COMPLETE & ACCEPTED; maintains Stage 9 strictly blocked. |
| [`docs/security/stage-8-frontend-completeness-audit.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8-frontend-completeness-audit.md) | Systematic audit of 34 endpoints and 10 functional domains, classifying capabilities into Classes A–F. | **Authoritative Audit** | Confirms 26 Class A (complete UI) and 8 Class D (intentionally API-only) capabilities. |
| [`docs/security/stage-8e12-targeted-security-verification-report.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e12-targeted-security-verification-report.md) | Targeted security pass evaluating CONC-01..10, lease reconciliation, token crypto, and quality gate reproducibility. | **Authoritative Audit** | Recorded Findings F-01, F-02, F-03; confirmed zero high/critical vulnerabilities. |
| [`docs/security/stage-8e12-independent-implementation-audit-report.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e12-independent-implementation-audit-report.md) | Full independent technical audit of Stage 8E12 across 10 functional areas. | **Authoritative Audit** | Approved implementation across Flyway V2, token filters, and DB constraints. |
| [`docs/security/stage-8e12-implementation-report.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e12-implementation-report.md) | Detailed implementation report for service accounts, API tokens, DB invariants, and workspace leases. | Historical Implementation | Preceded targeted audit; documents initial implementation claims. |
| [`docs/security/stage-8e12-architecture-and-design.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e12-architecture-and-design.md) | Canonical architectural specification for Stage 8E12, defining CONC-01..10 and RECON-01..10. | **Authoritative Design** | Source design for dual-prefix tokens, DB ownership invariants, and creation leases. |
| [`docs/security/stage-8e12-final-design-correction-report.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e12-final-design-correction-report.md) | Pass 5.5 design review corrections establishing preflight DO block and universal lock ordering. | Design Correction | Establishes $\mathbf{projects} \longrightarrow \mathbf{users}$ lock hierarchy. |
| [`docs/security/stage-8e12-independent-design-review-and-approval-gate.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e12-independent-design-review-and-approval-gate.md) | Pre-implementation architectural approval gate for Stage 8E12. | Historical Gate | Formal approval authorizing Stage 8E12 implementation. |
| [`docs/security/stage-8e12-technical-challenge-review.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e12-technical-challenge-review.md) | Deep technical review of PostgreSQL MVCC, EvalPlanQual, and transaction isolation edge cases. | Design Analysis | Evaluates transactional boundaries and lease reconciliation races. |
| [`docs/security/stage-8f-integrated-hardening-and-regression-report.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8f-integrated-hardening-and-regression-report.md) | Verification of unified security lifecycle, clean-install verification, and regression test suites. | Historical Audit | Confirmed clean startup, admin bootstrap, and security regressions prior to 8E10-12. |
| [`docs/security/stage-8e9-security-regression-and-final-acceptance-report.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e9-security-regression-and-final-acceptance-report.md) | Security regression pass confirming RBAC, project membership, and session lifecycle. | Historical Acceptance | Baseline for project membership and role evaluation. |
| [`docs/security/stage-8e9-stage-8f-evidence-reconciliation-audit.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e9-stage-8f-evidence-reconciliation-audit.md) | Audit reconciling Stage 8E9 and Stage 8F claims against repository evidence. | Historical Audit | Clarified test counts and scope boundaries prior to 8E10. |
| [`docs/security/stage-8e10-implementation-report.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e10-implementation-report.md) & [`...audit-report.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e10-security-audit-report.md) | Platform administrator user management, account status toggling, and temporary credential handling. | Historical Implementation & Audit | Implemented `/admin/users` UI, status transitions, and last-admin protection. |
| [`docs/security/stage-8e11-implementation-report.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e11-implementation-report.md) & [`...audit-report.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e11-security-audit-report.md) | Global project governance, admin project registry, and administrative ownership transfer override. | Historical Implementation & Audit | Implemented `/admin/projects` UI, ownership transfer dialog, and member listing modal. |
| [`docs/security/administrator-provisioning-and-recovery.md`](file:///Users/shivam/Desktop/open-automate/docs/security/administrator-provisioning-and-recovery.md) | Initial administrator bootstrap protocol and database break-glass emergency recovery procedures. | **Authoritative Operator Guide** | Documents `AdminBootstrapService` invariants and manual SQL recovery steps. |
| [`docs/security/stage-8e5-phase-a-baseline.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e5-phase-a-baseline.md), [`...permission-matrix.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e5-permission-matrix.md), [`...endpoint-authorization-matrix.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e5-endpoint-authorization-matrix.md) | Permission definitions, role mappings, and HTTP endpoint authorization matrices for Stages 8E5 & 8E6. | **Authoritative RBAC Reference** | Defines the canonical 19 project permissions and role entitlements. |
| [`docs/integrations/external-api-integration-guide.md`](file:///Users/shivam/Desktop/open-automate/docs/integrations/external-api-integration-guide.md) | Machine-to-machine authentication, token formats, and pipeline examples (Jenkins, GitHub Actions, GitLab CI). | **Authoritative CI/CD Spec** | Technical specification for automated pipeline integration. |
| [`docs/integrations/jenkins-user-guide.md`](file:///Users/shivam/Desktop/open-automate/docs/integrations/jenkins-user-guide.md) | Step-by-step end-user guide for QA/DevOps teams configuring Jenkins pipelines with OpenAutomate. | **Authoritative End-User Guide** | Practical user guide with Declarative Jenkinsfile examples. |
| [`docs/integrations/jenkins-user-guide-validation-report.md`](file:///Users/shivam/Desktop/open-automate/docs/integrations/jenkins-user-guide-validation-report.md) | Technical validation report auditing the Jenkins user guide against source code and test fixtures. | Documentation Validation | Confirms contract fidelity and UI label exactness in `jenkins-user-guide.md`. |
| [`reverse-engineering/application-inventory.md`](file:///Users/shivam/Desktop/open-automate/reverse-engineering/application-inventory.md) | Technical inventory of Katalon Studio 11.6.0 Mach-O binaries, OSGi plugins, and JRE layout. | Reverse-Engineering Baseline | Reverse-engineering evidence foundation. |
| [`reverse-engineering/component-map.md`](file:///Users/shivam/Desktop/open-automate/reverse-engineering/component-map.md) | Subsystem responsibilities, execution keyword mapping, and sequence diagrams from Katalon Studio. | Reverse-Engineering Baseline | Reference execution sequence diagrams and KeywordLogger architecture. |
| [`reverse-engineering/workflow-evidence.md`](file:///Users/shivam/Desktop/open-automate/reverse-engineering/workflow-evidence.md) | Behavioral analysis of 8 core Katalon workflows and underlying XML entity schemas (`.rs`, `.tc`, `.ts`). | Reverse-Engineering Baseline | Schema comparison showing how OpenAutomate unified XML into YAML. |
| [`reverse-engineering/clone-architecture.md`](file:///Users/shivam/Desktop/open-automate/reverse-engineering/clone-architecture.md) | Clean-room architectural evaluation comparing Playwright vs Selenium and YAML vs Groovy. | Architectural Blueprint | Established clean-room rationale for Playwright Java over Selenium WebDriver. |
| [`reverse-engineering/next-steps.md`](file:///Users/shivam/Desktop/open-automate/reverse-engineering/next-steps.md) | Original 5-milestone implementation roadmap created during initial project conception. | Historical Roadmap | Early roadmap draft (note: superseded in technology choice by Java/Spring stack). |

---

## Section C — Development History

### Stages 0–7: Core Application Capabilities
- **Stage 0 — Foundation**: Built baseline Spring Boot 3.3.5 and React 18/TypeScript scaffold. Configured custom JSON exception handling (`GlobalExceptionHandler`), unified `ApiError` format, Vite dev proxy, and initial JUnit 5 / Vitest harnesses.
- **Stage 1 — Project Management**: Implemented multi-project registry (`automate.yaml`), project workspace directory isolation, path validation, and project listing/creation endpoints.
- **Stage 2 — Object Repository**: Created YAML-backed test object model (`<projectId>/objects/<id>.yaml`). Introduced multi-locator strategy with priority cascade (Role -> TestID -> CSS -> XPath -> Text -> Name -> ClassName -> LinkText). Implemented atomic writes to prevent file corruption and the React Object Repository manager.
- **Stage 3 — Test Case Authoring**: Designed `<projectId>/tests/<id>.yaml` containing declarative step definitions supporting 7 core keyword actions (`OPEN_URL`, `CLICK`, `SET_TEXT`, `CLEAR_TEXT`, `VERIFY_TEXT`, `VERIFY_ELEMENT_VISIBLE`, `WAIT_FOR_ELEMENT`). Implemented offline structural and reference validation (`TestCaseValidationService`) and a visual step builder in React.
- **Stage 4 — Playwright Browser Execution**: Embedded driverless Playwright for Java 1.48.0. Built `StepExecutor` with automated locator fallback resolution and dynamic retry. Implemented SSRF and intranet safety filtering via `NetworkSafetyValidator` to prevent malicious loopback exploitation. Created execution timeline UI and history drawers.
- **Stage 5 — Web Spy (Object Spy)**: Created CDP-based browser element inspection tool (`WebSpySessionService`). Injects overlay scripts into live Playwright Chromium pages, inspects hovered DOM elements, generates prioritized locator candidates, calculates live DOM uniqueness scores, and allows one-click persistence to the Object Repository.
- **Stage 6 — Web Recorder & Playback**: Implemented interactive browser recorder (`WebRecorderSessionService`, `openautomate-recorder-agent.js`). Captures user actions in real time over Playwright bindings, distinguishes navigation clicks from manual URL entries, sanitizes password input fields to empty string (`""`) for privacy, coalesces sequential typing events, auto-reuses matching Object Repository entries, and generates executable test cases. *(Under active manual verification protocol per `AGENTS.md` Section 4).*
- **Stage 7 — Test Suites & Sequential Execution**: Built `<projectId>/suites/<id>.yaml` allowing test case batching. Supports execution modes (`ISOLATED` fresh browser per test case, or `SHARED_SESSION` single browser context across cases) and failure policies (`CONTINUE`, `STOP_ON_FAILURE`). Built suite execution drawer and live status monitor.

### Stages 8A–8D: Persistence & Storage Hardening
- **Stage 8A — Clean-Start Storage Audit**: Audited hybrid storage model. Formulated strict zero-legacy-data migration governance; deprecated unmanaged file registries in favor of ACID relational persistence.
- **Stage 8B — PostgreSQL Operational Persistence**: Introduced PostgreSQL 14+ and Flyway baseline migration (`V1__baseline_openautomate_schema.sql`). Moved execution tracking, step results, locator attempts, and suite executions into relational tables with strict transactional boundaries. Zero dual-write architectures.
- **Stage 8C, 8C Upgrade, 8C+ — Git-Backed YAML Definitions & Collaboration**: Embedded Eclipse JGit 6.9. Introduced `ProjectConcurrencyLockService` to serialize filesystem mutations. Implemented complete Git collaboration features: commit with staged files, push/pull/sync, branch switching/creation/deletion, remote management, unified visual diff viewer, interactive conflict resolution, and AES-encrypted Git credential storage (`project_git_credentials`). Safe project deletion with pre-check validation and disk cleanup.
- **Stage 8D — Persistent Artifact Storage Hardening**: Hardened centralized artifact storage root (`OPENAUTOMATE_ARTIFACTS_DIR`). Implemented streaming SHA-256 integrity calculation during file ingestion, automatic MIME detection, strict path-traversal sanitization (`SAFE_FILENAME_PATTERN`), and PostgreSQL metadata indexing (`execution_artifacts`). Added corruption detection and integrity check endpoints.

### Stages 8E1–8E12 and Stage 8F: Enterprise Security, RBAC & Service Accounts
- **Stage 8E1 & 8E2 — Clean-Slate Reassessment & Architectural Foundations**: Threat modeled platform against OWASP ASVS 4.0.3 Level 2 and NIST SP 800-63B. Selected stateful HTTP sessions (`JSESSIONID`) over JWTs for interactive browser users. Established permanent agent safeguards in `AGENTS.md`.
- **Stage 8E3 — Schema, User Model & Secure First-Admin Bootstrap**: Implemented `users` and `user_platform_roles` tables in Flyway `V1`. Implemented BCrypt (cost factor 12) hashing. Built `AdminBootstrapService` which safely auto-provisions the first administrator account if and only if zero users exist, generating a 16-character CSPRNG temporary password printed once to the console. Documented operator break-glass procedures.
- **Stage 8E4 — Authentication, Session Lifecycle & Frontend UX**: Implemented `/api/v1/auth/login`, `/logout`, `/me`, and `/csrf`. Added `CookieCsrfTokenRepository.withHttpOnlyFalse` (`XSRF-TOKEN` cookie, `X-XSRF-TOKEN` header). Built `SessionLifetimeFilter` (12h absolute timeout), `AccountStatusFilter` (immediate revocation on suspension/deactivation), and `MustChangePasswordFilter` (enforcing password update on temporary credentials). Built React login page and modal.
- **Stage 8E5 — RBAC, Memberships & Centralized Permission Evaluation**: Created `project_memberships` table. Implemented `ProjectSecurityService` with 19 granular permissions across three project roles (`OWNER`, `MAINTAINER`, `VIEWER`). Enforced that platform administrators do not silently bypass project tenancy. Added owner-initiated project ownership transfer.
- **Stage 8E6 — Project Lifecycle Protection & Authorization**: Secured project creation (creator becomes `OWNER`), updating, and deletion (`PROJECT_DELETE` restricted to `OWNER` or `ADMIN`). Secured Object Repository and Test Case authoring endpoints with `OBJECT_WRITE` and `TEST_CASE_WRITE`. Added `DeleteProjectModal.tsx` pre-check dialog.
- **Stage 8E7 — Execution, Artifact & Interactive Tool Authorization**: Applied `TEST_EXECUTE` to manual and suite executions, `ARTIFACT_READ` to trace and report downloads, `SPY_USE` to Web Spy sessions, and `RECORDER_USE` to Web Recorder sessions. Eliminated wildcard `@CrossOrigin(origins = "*")` on recorder event ingestion.
- **Stage 8E8 — Git Collaboration RBAC Enforcement**: Restricted Git write operations (`commit`, `sync`, `push`, `pull`, `resolve`) to `MAINTAINER` and `OWNER`. Restricted destructive actions (branch deletion, revert/restore) and Git credential management to `OWNER`.
- **Stage 8E9 — Project Member Management UI & Security Regression**: Built `ProjectMembersSection.tsx` allowing project owners to invite members, update roles, and remove members. Executed full security regression suite.
- **Stage 8E10 — Platform Administrator User Management**: Built `/api/v1/admin/users` endpoints and `UsersManagementPage.tsx` interface. Enabled admins to create users, update roles, toggle status (`ACTIVE`, `SUSPENDED`, `DEACTIVATED`), and reset passwords with temporary credentials. Enforced invariant protecting against deactivating the last active platform administrator.
- **Stage 8E11 — Global Project Governance & Admin Ownership Override**: Built `/api/v1/admin/projects` endpoints and `AdminProjectsPage.tsx`. Enabled admins to view all projects, inspect members (`AdminProjectMembersModal.tsx`), and perform administrative ownership transfers (`AdminTransferOwnershipModal.tsx`).
- **Stage 8E12 — Service Accounts, Dual-Prefix API Tokens, DB Ownership Invariants, Workspace Reconciliation & CI/CD**:
  - Implemented `service_accounts` and `api_tokens` tables in Flyway `V2__service_accounts_and_api_tokens.sql` with preflight validation DO block.
  - Implemented dual-prefix tokens: `oat_s_<keyId>_<secret>` for machine service accounts and `oat_p_<keyId>_<secret>` for personal tokens. Secrets hashed with SHA-256, verified via constant-time `MessageDigest.isEqual`.
  - Implemented stateless `ApiTokenAuthenticationFilter` with safe CSRF bypass on Bearer tokens while preserving strict CSRF on browser sessions.
  - Hardened database single-owner invariants: `uq_project_single_owner` partial unique index, `fk_projects_owner_membership` composite foreign key, and deferred constraint triggers (`trg_verify_project_owner_integrity`, `trg_verify_membership_owner_integrity`, `trg_verify_user_owner_status_integrity`).
  - Implemented crash-resilient 5-minute workspace creation lease protocol and orphan reconciliation engine (`WorkspaceReconciliationService`).
  - Verified Jenkins CI/CD pipeline automation contracts (`JenkinsCiCdIntegrationWorkflowTest`).
  - Built interactive React service account management interface (`ServiceAccountsSection.tsx`).
- **Stage 8F & Final Stage 8 Closeout**: Executed comprehensive security regression and hardening pass (`Stage8FIntegratedSecurityLifecycleTest`). Conducted full frontend completeness audit (26 Class A capabilities, 0 missing screens). Resolved Findings F-01 (concurrency test coverage), F-02 (5-minute lease documentation reconciliation), and F-03 (single-node concurrency boundary documentation). Stage 8 formally complete and accepted across 616 backend tests and 154 frontend tests.

---

## Section D — Current Implementation Map

The table below maps all major system capabilities to their verified source files, entities, controllers, services, repositories, frontend components, and tests:

| Capability Domain | Backend Controllers & Services | JPA Repositories & Entities | Flyway Migrations | Frontend Routes & Components | Automated Tests |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Authentication & Sessions** | [`AuthController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/AuthController.java)<br/>[`AuthenticationService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/auth/AuthenticationService.java)<br/>[`SecurityConfig.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/config/SecurityConfig.java) | [`UserJpaRepository.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/UserJpaRepository.java)<br/>[`UserEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/UserEntity.java) | `V1` | Route: `/login`<br/>[`LoginPage.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/pages/LoginPage.tsx)<br/>[`AuthContext.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/context/AuthContext.tsx)<br/>[`ChangePasswordModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/auth/ChangePasswordModal.tsx) | `AuthControllerIntegrationTest.java`<br/>`SecurityConfigurationIntegrationTest.java`<br/>`AuthIntegration.test.tsx`<br/>`AuthClient.test.ts` |
| **Platform User Admin** | [`AdminUserController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/AdminUserController.java)<br/>[`AdminUserService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/admin/AdminUserService.java) | `UserJpaRepository.java`<br/>[`UserPlatformRoleEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/UserPlatformRoleEntity.java) | `V1` | Route: `/admin/users`<br/>[`UsersManagementPage.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/pages/UsersManagementPage.tsx)<br/>[`CreateUserModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/admin/CreateUserModal.tsx)<br/>[`TemporaryCredentialModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/admin/TemporaryCredentialModal.tsx) | `Stage8E10AdminUserSecurityIntegrationTest.java`<br/>`AdminUserManagement.test.tsx` |
| **Project Management** | [`ProjectController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/ProjectController.java)<br/>[`ProjectService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/ProjectService.java)<br/>[`ProjectRegistryService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/ProjectRegistryService.java) | [`ProjectJpaRepository.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/ProjectJpaRepository.java)<br/>[`ProjectEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/ProjectEntity.java) | `V1` | Route: `/`<br/>[`ProjectsListPage.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/pages/ProjectsListPage.tsx)<br/>[`CreateProjectModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/projects/CreateProjectModal.tsx)<br/>[`DeleteProjectModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/projects/DeleteProjectModal.tsx) | `ProjectControllerIntegrationTest.java`<br/>`ProjectServiceTest.java`<br/>`ProjectsListPage.test.tsx`<br/>`CreateProjectModal.test.tsx`<br/>`DeleteProjectModal.test.tsx` |
| **Admin Project Governance** | [`AdminProjectController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/AdminProjectController.java)<br/>[`AdminProjectService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/admin/AdminProjectService.java) | `ProjectJpaRepository.java`<br/>`ProjectMembershipJpaRepository.java` | `V1` | Route: `/admin/projects`<br/>[`AdminProjectsPage.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/pages/AdminProjectsPage.tsx)<br/>[`AdminTransferOwnershipModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/admin/AdminTransferOwnershipModal.tsx)<br/>[`AdminProjectMembersModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/admin/AdminProjectMembersModal.tsx) | `Stage8E11AdminProjectGovernanceSecurityIntegrationTest.java`<br/>`AdminProjectGovernance.test.tsx` |
| **Project Memberships & RBAC** | [`ProjectMembershipController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/ProjectMembershipController.java)<br/>[`ProjectMembershipService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/ProjectMembershipService.java)<br/>[`ProjectSecurityService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/auth/ProjectSecurityService.java) | [`ProjectMembershipJpaRepository.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/ProjectMembershipJpaRepository.java)<br/>[`ProjectMembershipEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/ProjectMembershipEntity.java) | `V1`, `V2` | Route: `/workspace/:id?tab=members`<br/>[`ProjectMembersSection.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/projects/ProjectMembersSection.tsx) | `ProjectMembershipIntegrationTest.java`<br/>`ProjectOwnershipConstraintIntegrationTest.java`<br/>`ConcurrentMembershipSecurityIntegrationTest.java`<br/>`ProjectMembersSection.test.tsx` |
| **Service Accounts & Tokens** | [`ServiceAccountController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/ServiceAccountController.java)<br/>[`ApiTokenController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/ApiTokenController.java)<br/>[`ServiceAccountService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/ServiceAccountService.java)<br/>[`ApiTokenService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/ApiTokenService.java)<br/>[`ApiTokenAuthenticationFilter.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/security/ApiTokenAuthenticationFilter.java) | [`ServiceAccountJpaRepository.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/ServiceAccountJpaRepository.java)<br/>[`ApiTokenJpaRepository.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/ApiTokenJpaRepository.java)<br/>[`ServiceAccountEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/ServiceAccountEntity.java)<br/>[`ApiTokenEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/ApiTokenEntity.java) | `V2` | Route: `/workspace/:id?tab=service-accounts`<br/>[`ServiceAccountsSection.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/projects/ServiceAccountsSection.tsx) | `ApiTokenSecurityIntegrationTest.java`<br/>`ServiceAccountsSection.test.tsx` |
| **Workspace Reconciliation** | [`AdminMaintenanceController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java)<br/>[`WorkspaceReconciliationService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/WorkspaceReconciliationService.java)<br/>[`ProjectConcurrencyLockService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/ProjectConcurrencyLockService.java) | `ProjectJpaRepository.java`<br/>`SecurityAuditEventJpaRepository.java` | `V1` | Operational Maintenance API (CLI / curl / cron) | `WorkspaceReconciliationIntegrationTest.java` |
| **Object Repository** | [`ObjectRepositoryController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java)<br/>[`ObjectRepositoryService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/ObjectRepositoryService.java)<br/>[`ObjectRepositoryFilesystemService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/ObjectRepositoryFilesystemService.java) | Filesystem YAML (`<projectId>/objects/<id>.yaml`) | N/A | Route: `/workspace/:id?tab=objects`<br/>[`ObjectRepositorySection.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/objects/ObjectRepositorySection.tsx)<br/>[`ObjectModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/objects/ObjectModal.tsx)<br/>[`ObjectDetailModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/objects/ObjectDetailModal.tsx) | `ObjectRepositoryControllerIntegrationTest.java`<br/>`ObjectRepositoryServiceSecurityTest.java`<br/>`ObjectRepositorySection.test.tsx`<br/>`ObjectModal.test.tsx` |
| **Test Case Authoring** | [`TestCaseController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/TestCaseController.java)<br/>[`TestCaseService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/TestCaseService.java)<br/>[`TestCaseValidationService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/TestCaseValidationService.java)<br/>[`TestCaseFilesystemService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/TestCaseFilesystemService.java) | Filesystem YAML (`<projectId>/tests/<id>.yaml`) | N/A | Route: `/workspace/:id?tab=tests`<br/>[`TestCaseListSection.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/tests/TestCaseListSection.tsx)<br/>[`TestCaseEditor.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/tests/TestCaseEditor.tsx)<br/>[`ValidationResultsPanel.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/tests/ValidationResultsPanel.tsx) | `TestCaseControllerTest.java`<br/>`TestCaseServiceSecurityTest.java`<br/>`TestCaseValidationServiceTest.java`<br/>`TestCaseListSection.test.tsx`<br/>`TestCaseEditor.test.tsx` |
| **Test Suite Execution** | [`TestSuiteController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/TestSuiteController.java)<br/>[`TestSuiteService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/suite/TestSuiteService.java)<br/>[`SuiteExecutionService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/suite/SuiteExecutionService.java)<br/>[`SuiteExecutionHistoryService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/suite/SuiteExecutionHistoryService.java) | [`SuiteExecutionJpaRepository.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/SuiteExecutionJpaRepository.java)<br/>[`SuiteTestCaseExecutionJpaRepository.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/SuiteTestCaseExecutionJpaRepository.java)<br/>[`SuiteExecutionEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/SuiteExecutionEntity.java)<br/>[`SuiteTestCaseExecutionEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/SuiteTestCaseExecutionEntity.java) | `V1` | Route: `/workspace/:id?tab=suites`<br/>[`TestSuiteListSection.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/suites/TestSuiteListSection.tsx)<br/>[`TestSuiteEditorModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/suites/TestSuiteEditorModal.tsx)<br/>[`SuiteExecutionModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/suites/SuiteExecutionModal.tsx) | `TestSuiteControllerTest.java`<br/>`SuiteExecutionServiceTest.java`<br/>`PlaywrightSuiteSharedSessionIntegrationTest.java`<br/>`JenkinsCiCdIntegrationWorkflowTest.java`<br/>`TestSuite.test.tsx` |
| **Playwright Execution Engine**| [`ExecutionController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/ExecutionController.java)<br/>[`ExecutionService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/execution/ExecutionService.java)<br/>[`StepExecutor.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/execution/StepExecutor.java)<br/>[`PlaywrightLocatorResolver.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/execution/PlaywrightLocatorResolver.java)<br/>[`NetworkSafetyValidator.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/execution/NetworkSafetyValidator.java) | [`ExecutionJpaRepository.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/ExecutionJpaRepository.java)<br/>[`StepExecutionResultJpaRepository.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/StepExecutionResultJpaRepository.java)<br/>[`StepLocatorAttemptJpaRepository.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/StepLocatorAttemptJpaRepository.java)<br/>[`ExecutionEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/ExecutionEntity.java)<br/>[`StepExecutionResultEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/StepExecutionResultEntity.java)<br/>[`StepLocatorAttemptEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/StepLocatorAttemptEntity.java) | `V1` | Route: `/workspace/:id?tab=executions`<br/>[`ExecutionHistorySection.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/execution/ExecutionHistorySection.tsx)<br/>[`ExecutionResultsModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/execution/ExecutionResultsModal.tsx)<br/>[`ExecutionSettingsModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/execution/ExecutionSettingsModal.tsx)<br/>[`TraceViewerModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/execution/TraceViewerModal.tsx) | `ExecutionControllerTest.java`<br/>`ExecutionServiceTest.java`<br/>`PlaywrightBrowserExecutionIntegrationTest.java`<br/>`NetworkSafetyValidatorTest.java`<br/>`Execution.test.tsx`<br/>`TraceViewer.test.tsx` |
| **Web Spy (Object Spy)** | [`WebSpyController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/WebSpyController.java)<br/>[`WebSpySessionService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/spy/WebSpySessionService.java)<br/>[`LocatorCandidateGenerator.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/spy/LocatorCandidateGenerator.java) | In-memory session manager | N/A | Route: `/workspace/:id?tab=spy`<br/>[`WebSpySection.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/spy/WebSpySection.tsx) | `WebSpyControllerTest.java`<br/>`PlaywrightWebSpyIntegrationTest.java`<br/>`LocatorCandidateGeneratorTest.java`<br/>`WebSpySection.test.tsx` |
| **Web Recorder** | [`WebRecorderController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/WebRecorderController.java)<br/>[`WebRecorderSessionService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/recorder/WebRecorderSessionService.java)<br/>[`WebRecorderSessionWorker.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/recorder/WebRecorderSessionWorker.java) | In-memory session manager | N/A | Route: `/workspace/:id?tab=recorder`<br/>[`WebRecorderSection.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/recorder/WebRecorderSection.tsx) | `WebRecorderControllerTest.java`<br/>`PlaywrightWebRecorderIntegrationTest.java`<br/>`WebRecorderSessionServiceTest.java`<br/>`WebRecorderSection.test.tsx` |
| **Git Collaboration** | [`ProjectGitController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/ProjectGitController.java)<br/>[`GitRepositoryService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/git/GitRepositoryService.java)<br/>[`ProjectGitCredentialService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/git/ProjectGitCredentialService.java)<br/>[`GitCredentialEncryptionService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/git/GitCredentialEncryptionService.java) | [`ProjectGitCredentialJpaRepository.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/ProjectGitCredentialJpaRepository.java)<br/>[`ProjectGitCredentialEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/ProjectGitCredentialEntity.java) | `V1` | Route: `/workspace/:id?tab=git`<br/>[`GitCollaborationSection.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/git/GitCollaborationSection.tsx)<br/>[`BranchManagementModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/git/BranchManagementModal.tsx)<br/>[`RemoteManagementModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/git/RemoteManagementModal.tsx)<br/>[`DiffViewer.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/git/DiffViewer.tsx)<br/>[`ConflictResolutionModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/git/ConflictResolutionModal.tsx)<br/>[`ForcePushConfirmModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/git/ForcePushConfirmModal.tsx) | `ProjectGitControllerTest.java`<br/>`Stage8E8GitSecurityTest.java`<br/>`GitCollaborationIntegrationTest.java`<br/>`GitBranchManagementIntegrationTest.java`<br/>`GitWorkflowAcceptanceAuditTest.java`<br/>`GitCollaboration.test.tsx` |
| **Artifact Storage** | [`ExecutionController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/ExecutionController.java)<br/>[`LocalFilesystemArtifactStorageService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/storage/LocalFilesystemArtifactStorageService.java) | [`ExecutionArtifactJpaRepository.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/ExecutionArtifactJpaRepository.java)<br/>[`ExecutionArtifactEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/ExecutionArtifactEntity.java) | `V1` | Embedded in `ExecutionResultsModal.tsx` and `TraceViewerModal.tsx` | `ArtifactStorageServiceTest.java`<br/>`CentralizedArtifactStorageIntegrationTest.java`<br/>`PersistentArtifactStorageIntegrationTest.java` |
| **External Trace Viewer** | [`ImportedTraceController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/ImportedTraceController.java)<br/>[`ImportedTraceService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/trace/ImportedTraceService.java)<br/>[`PlaywrightTraceArchiveValidator.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/trace/PlaywrightTraceArchiveValidator.java) | [`ImportedTraceJpaRepository.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/ImportedTraceJpaRepository.java)<br/>[`ImportedTraceEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/ImportedTraceEntity.java) | `V9` | Route: `/workspace/:id?tab=traces`<br/>[`TraceViewerSection.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/trace/TraceViewerSection.tsx)<br/>[`TraceViewerModal.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/execution/TraceViewerModal.tsx) | `PlaywrightTraceArchiveValidatorTest.java`<br/>`ImportedTraceServiceTest.java`<br/>`ImportedTraceControllerTest.java`<br/>`ImportedTraceViewer.test.tsx` |
| **Security Audit Logging** | [`SecurityAuditService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/auth/SecurityAuditService.java) | [`SecurityAuditEventJpaRepository.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/SecurityAuditEventJpaRepository.java)<br/>[`SecurityAuditEventEntity.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/SecurityAuditEventEntity.java) | `V1`, `V2` | Operational DB query / Server log correlation (UI explorer scheduled post-Stage 9) | `AuditRollbackFaultInjectionTest.java` |

---

## Section E — Security Model

### E.1 Authentication Separation (Sessions vs Bearer Tokens)
OpenAutomate implements two strictly segregated, non-interfering authentication paths:

```
[ Incoming HTTP Request ]
          │
          ▼
   Does Authorization header start with "Bearer oat_"?
     ├── YES ──► [ ApiTokenAuthenticationFilter ]
     │             • Parses dual prefix (oat_s_ for SA, oat_p_ for PAT)
     │             • Verifies 12-char keyId and 32-byte (43-char) secret
     │             • Hashes secret with SHA-256; compares with MessageDigest.isEqual
     │             • Checks expires_at, revoked_at, and rotation grace period
     │             • Populates SecurityContextHolder with ApiTokenAuthenticationToken
     │             • COMPLETELY STATELESS: Never creates HttpSession, never sets JSESSIONID
     │             • Safe CSRF bypass: Ignored by CsrfFilter exclusively for Bearer oat_*
     │
     └── NO  ──► [ Standard Spring Security Session Chain ]
                   • Looks up JSESSIONID cookie
                   • Enforces SessionLifetimeFilter (max 12h absolute)
                   • Enforces AccountStatusFilter (rejects SUSPENDED/DEACTIVATED instantly)
                   • Enforces MustChangePasswordFilter (isolates temporary credentials)
                   • Enforces CookieCsrfTokenRepository (requires X-XSRF-TOKEN header on mutating verbs)
                   • DaoAuthenticationProvider (BCrypt cost 12 on /api/v1/auth/login)
```

### E.2 Authorization Boundaries & Centralized Evaluation
All project-level authorization is evaluated exclusively through [`ProjectSecurityService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/auth/ProjectSecurityService.java). Direct database queries bypassing `ProjectSecurityService` are strictly prohibited.

#### 1. Platform Roles vs Project Roles
- **Platform Roles** ([`PlatformRole.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/model/auth/PlatformRole.java)):
  - `ROLE_ADMIN`: Platform administrator. Full access to `/api/v1/admin/**` (user provisioning, admin project registry, admin ownership override, workspace maintenance). Does NOT silently bypass project tenancy for project-scoped resources unless an explicit administrative method is invoked.
  - `ROLE_USER`: Standard authenticated user. Can create projects (automatically becomes `OWNER`) and access projects where they hold membership.
- **Project Roles** ([`ProjectRole.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/model/auth/ProjectRole.java)):
  - `OWNER`: Full control of project definitions, memberships, Git credentials, destructive actions, and deletion.
  - `MAINTAINER`: Read and edit access to test cases, test suites, objects, Git sync/commit, and test executions.
  - `VIEWER`: Read-only access to definitions, executions, reports, artifacts, and Git status.

#### 2. Project Permissions Matrix ([`ProjectPermission.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/model/auth/ProjectPermission.java))

| Project Permission | Allowed Project Roles | Scope & Prohibited Operations for Service Accounts |
| :--- | :--- | :--- |
| `PROJECT_READ` | `OWNER`, `MAINTAINER`, `VIEWER` | Read project details and metadata. |
| `PROJECT_UPDATE` | `OWNER`, `MAINTAINER` | Update project name or description. |
| `PROJECT_DELETE` | `OWNER` | **PROHIBITED for machine API tokens**. |
| `MEMBER_READ` | `OWNER`, `MAINTAINER`, `VIEWER` | List project members. |
| `MEMBER_MANAGE` | `OWNER` | Add/remove members, update roles, create service accounts. |
| `OWNERSHIP_TRANSFER` | `OWNER` | **PROHIBITED for machine API tokens**. |
| `OBJECT_READ` | `OWNER`, `MAINTAINER`, `VIEWER` | Read Object Repository definitions. |
| `OBJECT_WRITE` | `OWNER`, `MAINTAINER` | Create/edit Object Repository YAML entries. |
| `TEST_CASE_READ` | `OWNER`, `MAINTAINER`, `VIEWER` | Read test case definitions. |
| `TEST_CASE_WRITE` | `OWNER`, `MAINTAINER` | Create/edit test case YAML steps. |
| `TEST_SUITE_READ` | `OWNER`, `MAINTAINER`, `VIEWER` | Read test suite configurations. |
| `TEST_SUITE_WRITE` | `OWNER`, `MAINTAINER` | Create/edit test suite YAML files. |
| `TEST_EXECUTE` | `OWNER`, `MAINTAINER` | Trigger test case and test suite executions. |
| `EXECUTION_READ` | `OWNER`, `MAINTAINER`, `VIEWER` | View execution history, step results, and logs. |
| `ARTIFACT_READ` | `OWNER`, `MAINTAINER`, `VIEWER` | Download traces, screenshots, and HTML reports. |
| `GIT_READ` | `OWNER`, `MAINTAINER`, `VIEWER` | Read Git branches, commits, remotes, diffs. |
| `GIT_WRITE` | `OWNER`, `MAINTAINER` | Commit changes, push, pull, sync, resolve conflicts. |
| `GIT_DESTRUCTIVE` | `OWNER` | Force push, branch deletion, revert/restore commits. |
| `GIT_CREDENTIAL_MANAGE`| `OWNER` | **PROHIBITED for machine API tokens**. |
| `SPY_USE` | `OWNER`, `MAINTAINER` | Launch and interact with live Web Spy sessions. |
| `RECORDER_USE` | `OWNER`, `MAINTAINER` | Launch and capture interactions via Web Recorder. |

### E.3 Service Account Restrictions
1. **Machine Role Cap**: Service accounts can only be assigned `MAINTAINER` or `VIEWER` roles. Assignment of `OWNER` is rejected by schema check `chk_service_account_role`.
2. **Hard Prohibitions**: Service accounts are categorically prohibited from:
   - Project deletion (`PROJECT_DELETE`).
   - Ownership transfer (`OWNERSHIP_TRANSFER`).
   - Git credential storage (`GIT_CREDENTIAL_MANAGE`).
   - Platform administration endpoints (`/api/v1/admin/**`).
3. **Cross-Project IDOR Barrier**: Service accounts are bound to a single `project_id`. Attempting to access any other project returns `403 Forbidden` (`ACCESS_DENIED`).

### E.4 API Token Cryptography & Lifecycle
- **Entropy**: 256 bits generated via `java.security.SecureRandom`.
- **Token Pattern**: `^oat_(s|p)_([0-9A-Za-z]{12})_([0-9A-Za-z_-]{43})$`
  - `oat_s_`: Service account machine tokens.
  - `oat_p_`: Personal user access tokens.
  - Key ID: 12-character base62 public identifier (`uq_api_tokens_key_id`).
  - Secret: 32-byte (43-character URL-safe base64) cryptographic secret.
- **Storage**: Plaintext is never stored. PostgreSQL stores only `token_hash = SHA-256(secret)`.
- **Single Reveal**: Plaintext secret is returned strictly once upon generation (`CreateApiTokenResponse.rawToken()`).
- **Constant-Time Verification**: Verification hashes the candidate secret and evaluates `MessageDigest.isEqual(...)` to eliminate timing side channels.
- **Rotation Grace Period**: When rotated, previous tokens can be granted a deterministic 7-day grace period (`grace_period_expires_at`), allowing existing CI/CD pipelines to finish without breaking during key rollover.
- **Immediate Revocation**: Explicit revocation immediately marks `revoked_at = CURRENT_TIMESTAMP`, causing instant rejection on subsequent requests.

### E.5 Audit Transactional Rollback Guarantee
Security audit events are written via [`SecurityAuditService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/auth/SecurityAuditService.java) within the enclosing Spring transaction (`Propagation.REQUIRED`). Conclusively proven in [`AuditRollbackFaultInjectionTest.java`](file:///Users/shivam/Desktop/open-automate/backend/src/test/java/com/openautomate/security/AuditRollbackFaultInjectionTest.java): if saving an audit event fails, the entire transaction rolls back cleanly, guaranteeing that no state mutation can ever occur without an accompanying audit record.

---

## Section F — Database and Persistence Model

### F.1 Schema Management & Flyway Migrations
The relational database is PostgreSQL 14+ managed strictly by Flyway.
- `spring.jpa.hibernate.ddl-auto=validate` (Hibernate is forbidden from altering the schema).
- `spring.flyway.baseline-on-migrate=true`.

#### Migration History:
1. [`V1__baseline_openautomate_schema.sql`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V1__baseline_openautomate_schema.sql): Consolidated clean-start enterprise baseline.
   - Tables: `users`, `user_platform_roles`, `projects`, `project_memberships`, `project_git_credentials`, `executions`, `step_results`, `locator_attempts`, `suite_executions`, `suite_execution_cases`, `execution_artifacts`, `security_audit_events`.
2. [`V2__service_accounts_and_api_tokens.sql`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V2__service_accounts_and_api_tokens.sql): Stage 8E12 additions.
   - Pre-migration validation DO block (checks 6 anomaly conditions before any DDL).
   - Tables: `service_accounts`, `api_tokens`.
   - Audit table enhancement: added `service_account_id` foreign key.
   - Constraints & Triggers: `uq_project_single_owner`, `fk_projects_owner_membership`, `trg_verify_project_owner_integrity`, `trg_verify_membership_owner_integrity`, `trg_verify_user_owner_status_integrity`.

### F.2 Key Invariants & Database Constraints

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                              POSTGRESQL RELATIONAL CONSTRAINTS                         │
│                                                                                        │
│  projects                                 project_memberships                          │
│  ┌───────────────────────────┐            ┌───────────────────────────────────┐        │
│  │ id (PK)                   │◄────┐      │ id (PK, UUID)                     │        │
│  │ name (UQ)                 │     │      │ project_id (FK -> projects.id)    │        │
│  │ owner_id (FK -> users.id) │──┐  │      │ user_id (FK -> users.id)          │        │
│  └───────────────────────────┘  │  │      │ role ('OWNER','MAINTAINER',...)   │        │
│               │                 │  │      └───────────────────────────────────┘        │
│               │                 │  │                        ▲                          │
│               │                 │  └────────────────────────┼──────────────────────────┤
│               │                 │   fk_projects_owner_membership (id, owner_id)        │
│               │                 │   REFERENCES project_memberships(project_id, user_id)│
│               │                 │   [DEFERRABLE INITIALLY DEFERRED]                    │
│               │                 │                                                      │
│               │                 │   uq_project_single_owner                            │
│               │                 │   ON project_memberships(project_id)                 │
│               │                 │   WHERE role = 'OWNER'                               │
│               │                 │   [IMMEDIATE PARTIAL UNIQUE INDEX]                   │
│               ▼                 ▼                                                      │
│  users                                                                                 │
│  ┌───────────────────────────┐                                                         │
│  │ id (PK, UUID)             │                                                         │
│  │ email (UQ LOWER)          │                                                         │
│  │ status ('ACTIVE',...)     │                                                         │
│  └───────────────────────────┘                                                         │
│                                                                                        │
│  Deferred Constraint Triggers:                                                         │
│  • trg_verify_project_owner_integrity -> Projects.owner_id is ACTIVE & role = OWNER    │
│  • trg_verify_membership_owner_integrity -> Project retains active matching OWNER row   │
│  • trg_verify_user_owner_status_integrity -> Cannot SUSPEND/DEACTIVATE an owner       │
└────────────────────────────────────────────────────────────────────────────────────────┘
```

1. **Single Owner Guarantee (`uq_project_single_owner`)**:
   - `CREATE UNIQUE INDEX uq_project_single_owner ON project_memberships (project_id) WHERE role = 'OWNER';`
   - Guarantees at the storage engine level that a project can never have more than one owner.
2. **Enrolled Owner Guarantee (`fk_projects_owner_membership`)**:
   - `FOREIGN KEY (id, owner_id) REFERENCES project_memberships (project_id, user_id) DEFERRABLE INITIALLY DEFERRED;`
   - Guarantees that a project's designated owner is always an enrolled member of that project.
3. **Active Owner Trigger (`trg_verify_project_owner_integrity`)**:
   - Evaluated at transaction `COMMIT`. Verifies that the designated owner user is in `ACTIVE` status. Accommodates single-transaction insert-delete (`COMPAT-07`) and update-delete (`COMPAT-08`) cycles.
4. **User Suspension Protection Trigger (`trg_verify_user_owner_status_integrity`)**:
   - Blocks transitioning any user to `SUSPENDED` or `DEACTIVATED` while they remain designated as the owner of one or more projects. Projects must be transferred first.

### F.3 Workspace Creation Lease Protocol & Reconciliation
To prevent abandoned directories from application crashes during workspace initialization:
1. **Creation Lease (`.openautomate-creation-lease.json`)**: Pre-allocated in the workspace directory with `leaseId`, `projectId`, `ownerUserId`, and a **5-minute TTL** (`now.plus(5, ChronoUnit.MINUTES)`). Excluded from Git tracking.
2. **Concurrency Serialization**: Handled under `ProjectConcurrencyLockService` locks.
3. **Reconciliation Service (`WorkspaceReconciliationService.java`)**:
   - `RECON-01`: Active unexpired leases (< 5 min old) with uncommitted DB records are preserved.
   - `RECON-02`: Expired leases (> 5 min old) with no DB record are atomically renamed into `.quarantine/` with a timestamped UUID suffix and audit logged.
   - `RECON-03`: Committed projects with dangling lease files have the residual lease unlinked safely.
   - `RECON-04`: Path traversal breakout (`../`) and symlinks are rejected with security exceptions.
   - `RECON-05`: Retention-based purging permanently cleans old quarantine directories.
   - `RECON-06`: Administrative maintenance endpoints require `ROLE_ADMIN`.

---

## Section G — Test and Build Gates

### G.1 Exact Commands & Execution Environments

| Quality Gate | Exact Command | Execution Directory | Environment Requirements |
| :--- | :--- | :--- | :--- |
| **Backend Full Test Suite** | `mvn test` | `/Users/shivam/Desktop/open-automate/backend` | Java 17, local running PostgreSQL (`openautomate` database), Playwright Chromium binaries installed. |
| **Frontend Test Suite** | `npm test -- --run` | `/Users/shivam/Desktop/open-automate/frontend` | Node.js 18+, dependencies installed via `npm install`. |
| **Frontend Production Build** | `npm run build` | `/Users/shivam/Desktop/open-automate/frontend` | Compiles TypeScript via `tsc` and bundles via Vite. |
| **Concurrency & DB Invariants**| `mvn test -Dtest=ProjectOwnershipConstraintIntegrationTest` | `/backend` | Real PostgreSQL instance; exercises multithreaded latch synchronization. |
| **Jenkins CI/CD Contract** | `mvn test -Dtest=JenkinsCiCdIntegrationWorkflowTest` | `/backend` | MockMvc test verifying HTTP headers, polling, and reports. |
| **API Token Security** | `mvn test -Dtest=ApiTokenSecurityIntegrationTest` | `/backend` | Verifies Bearer authentication, hash verification, and CSRF isolation. |
| **Workspace Reconciliation** | `mvn test -Dtest=WorkspaceReconciliationIntegrationTest` | `/backend` | Real temporary directories, lease serialization, and quarantine moves. |
| **Audit Fault Injection** | `mvn test -Dtest=AuditRollbackFaultInjectionTest` | `/backend` | Mockito SpyBean injecting exceptions into audit saves. |
| **Playwright Web Recorder** | `mvn test -Dtest=PlaywrightWebRecorderIntegrationTest` | `/backend` | Live Chromium browser testing event capture and coalescing. |

### G.2 Historically Reported Quality Gate Figures

The table below records the verified test figures from the latest authoritative reports:

| Report Reference | Report Date | Backend Tests Run & Passed | Frontend Tests Run & Passed | Frontend Build Status | Stage Verdict |
| :--- | :--- | :---: | :---: | :---: | :--- |
| [`stage-8-closeout-and-ci-integration-report.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8-closeout-and-ci-integration-report.md) | 2026-10-24 | **616 / 616 PASSED** | **154 / 154 PASSED** (23 files) | **BUILT IN 2.70s** (0 errors) | **STAGE 8 COMPLETE & ACCEPTED** |
| [`stage-8-frontend-completeness-audit.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8-frontend-completeness-audit.md) | 2026-10-24 | 604+ passed | **154 / 154 PASSED** (23 files) | Built cleanly | **26 Class A, 8 Class D** |
| [`stage-8e12-targeted-security-verification-report.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e12-targeted-security-verification-report.md) | 2026-10-24 | **604 / 604 PASSED** | **154 / 154 PASSED** (23 files) | **BUILT IN 2.84s** (0 errors) | **PASS WITH NON-BLOCKING FINDINGS** |
| [`stage-8e12-independent-implementation-audit-report.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8e12-independent-implementation-audit-report.md) | 2026-10-24 | **604 / 604 PASSED** | **154 / 154 PASSED** (23 files) | **BUILT IN 2.95s** (0 errors) | **PASS** |

*(Note: The test count increased from 604 to 616 tests during Stage 8 closeout due to the addition of 12 tests across `ProjectOwnershipConstraintIntegrationTest.java` and `JenkinsCiCdIntegrationWorkflowTest.java` resolving Findings F-01 and CI contract requirements).*

---

## Section H — Known Issues, Boundaries and Operational Limitations

> **Authoritative Consolidated Register**: All deferred items, accepted architectural limitations, and future roadmap candidates are formally tracked in [`docs/project-context/openautomate-deferred-work-register.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/openautomate-deferred-work-register.md).

The following items represent confirmed boundaries, documented limitations, and deferred capabilities:

1. **Finding F-03 — Single-JVM Concurrency Lock Boundary (`LIM-B01`)**:
   - `ProjectConcurrencyLockService` coordinates workspace operations using an in-memory `ConcurrentHashMap<String, ReentrantLock>`.
   - *Status*: Confirmed design boundary. Fully thread-safe for single-node desktop and server deployments (the Stage 8 architecture).
   - *Cluster Requirement*: Horizontal scaling across multiple OpenAutomate nodes (enterprise post-Stage 9 roadmap) will require distributed coordination, such as PostgreSQL Advisory Locks (`pg_advisory_lock` keyed by project ID hash) or Redis Redlock.
2. **Live Jenkins Server Daemon Verification (`VAL-D01`)**:
   - Testing of the Jenkins Declarative Pipeline was performed against Spring Boot's HTTP engine using MockMvc in [`JenkinsCiCdIntegrationWorkflowTest.java`](file:///Users/shivam/Desktop/open-automate/backend/src/test/java/com/openautomate/security/JenkinsCiCdIntegrationWorkflowTest.java) rather than provisioning a live external Jenkins master and agent.
   - *Status*: Verified contract fidelity at the HTTP request/response level; live daemon testing is an operational deployment activity.
3. **Personal Access Tokens (PAT) UI Integration (`DEF-A01`)**:
   - Backend APIs for personal access tokens (`/api/v1/tokens/personal/**`) are complete and tested.
   - *Status*: Intentionally Class D (API-only). An interactive user-profile settings screen for personal access tokens is scheduled post-Stage 9.
4. **Platform Audit Log Explorer UI (`DEF-A02`)**:
   - Transactional audit event recording via `SecurityAuditService` is complete and verified in PostgreSQL (`security_audit_events`).
   - *Status*: Intentionally Class D (API-only). A dedicated admin UI audit log explorer is designated as an enterprise observability feature post-Stage 9.
5. **Execution Cancellation REST Endpoints**:
   - Dedicated `/api/v1/projects/{projectId}/executions/{id}/cancel` and `/suites/{id}/cancel` REST endpoints were planned during Stage 8 and were **fully implemented, tested, and closed in Stage 9A**.
6. **Web Recorder Real-World Target Verification Protocol (`VAL-D02`)**:
   - Stage 6 Web Recorder is under active verification against real-world websites (e.g. SauceDemo). Per `AGENTS.md` Section 4, agents must never assume recorder defects are resolved without testing navigation correlation, flush guarantees, timeline polling, and password masking.

---

## Section I — Roadmap and Next-Stage Gate

### I.1 Original Roadmap vs Current Implementation Stages
In the initial reverse-engineering documentation ([`reverse-engineering/next-steps.md`](file:///Users/shivam/Desktop/open-automate/reverse-engineering/next-steps.md)), an early 5-milestone roadmap was drafted based on a Node.js CLI and Electron shell. The repository subsequently made clean-room architectural decisions to use **Java 17 / Spring Boot 3.3.5 / Playwright Java / PostgreSQL / React 18**. The canonical roadmap was revised into the numbered Stages 0 through 9 documented in [`AGENTS.md`](file:///Users/shivam/Desktop/open-automate/AGENTS.md) and [`docs/architecture.md`](file:///Users/shivam/Desktop/open-automate/docs/architecture.md):

- Stages 0–7: Core automation features (Completed).
- Stages 8A–8D: Persistence, JGit, and artifact storage hardening (Completed).
- Stages 8E1–8E12: Enterprise security, RBAC, admin governance, service accounts (Completed).
- Stage 8F: Integrated security hardening and Stage 8 closeout (Completed & Accepted).

### I.2 Stage 9 Authoritative Scope & Requirements
The authoritative specification in [`docs/architecture.md`](file:///Users/shivam/Desktop/open-automate/docs/architecture.md) and [`AGENTS.md`](file:///Users/shivam/Desktop/open-automate/AGENTS.md) defines **Stage 9** as:

> **Stage 9: Test Suites Parallel Workers & Scheduling**
> - **Multi-Worker Parallel Execution**: Parallel browser execution pool allowing multiple test cases within a test suite to execute concurrently across isolated Playwright browser contexts (`parallelWorkers: 2..8`).
> - **Time-Based & Cron Execution Scheduling**: Scheduled test suite runs driven by cron expressions (e.g., nightly regression runs) with automated artifact archival.
> - **Execution Cancellation Endpoints**: Dedicated HTTP endpoints (`POST .../cancel`) allowing running executions and suites to be gracefully terminated.
> - **Data-Driven Parameterization**: Data iteration support mapping external CSV/JSON datasets to test case variable inputs.

*Note*: Features such as runtime self-healing locators and clustered multi-node advisory locking belong to broader post-Stage 9 enterprise roadmap considerations.

### I.3 Stage 9 Implementation & Sub-Stage Boundary Policy

> [!NOTE]
> ### **STAGE 9 (9A–9F) FULLY COMPLETED & CLOSED**
> - **Stage 9A (Safe Cancellation & Cleanup)**: COMPLETED & VERIFIED.
> - **Stage 9B (Multi-Worker Parallel Execution & Admission Control)**: COMPLETED & VERIFIED.
> - **Stage 9C (Worker Heartbeats, Lease Recovery & Fencing)**: COMPLETED & VERIFIED.
> - **Stage 9D (Data-Driven Test Execution)**: COMPLETED & VERIFIED.
> - **Stage 9E (Scheduled & Headless Autonomous Test Execution)**: COMPLETED & VERIFIED.
> - **Stage 9F (Local Browser Matrix & Final Stage 9 Closeout)**: COMPLETED & VERIFIED ([`docs/project-context/stage-9f-implementation-and-closeout-report.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/stage-9f-implementation-and-closeout-report.md)).
> - **Centralized Data Manager**: COMPLETED & VERIFIED ([`docs/project-context/data-manager-implementation-plan.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/data-manager-implementation-plan.md)).

---

## Section J — Working Protocol for Future Antigravity Sessions

All future AI agent sessions taking over this repository must adhere to the following 12-step operational protocol:

1. **Read `AGENTS.md` First**: Always inspect `AGENTS.md` at the workspace root before planning or modifying code. Pay particular attention to Section 6 (Test Gates) and Section 7 (Security Safeguards).
2. **Consult This Context Document**: Read this file (`docs/project-context/openautomate-project-context.md`) to re-establish the architectural baseline and locate authoritative specifications.
3. **Consult Authoritative Documentation**: Before touching any subsystem, read its primary specification in `docs/security/`, `docs/architecture.md`, or `docs/integrations/`.
4. **Verify Documentation Freshness**: Check whether any new migration, report, or specification has been committed since this context document was authored.
5. **Inspect Active Source Code**: Never rely exclusively on historical reports. Verify current class signatures, controllers, entities, and tests in `backend/` and `frontend/`.
6. **Check Git Status Before Modifying**: Perform a read-only check of `git status`. Always preserve existing user modifications and untracked files.
7. **Maintain Strict Scope**: Never jump ahead to unassigned or blocked stages (Milestones 10–11 remain strictly unstarted).
8. **Preserve Fixed Invariants**: Never weaken security filters, remove CSRF protections, bypass project tenancy checks, or dilute database triggers.
9. **No Dual-Writes or Unmanaged DDL**: Schema updates must be strictly versioned Flyway SQL migrations.
10. **Execute Required Quality Gates**: When authorized to write code, always run the full test gates before declaring completion:
    - Backend: `mvn test` (must pass 736+ tests).
    - Frontend: `npm test -- --run` (must pass 168+ tests).
    - Build: `npm run build` (must compile with 0 errors).
11. **Report Results Accurately**: Attribute claims to empirical test outputs or specific documents. Never invent test passes.
12. **Update Architecture Documentation**: Update `docs/architecture.md`, `README.md`, and this context document when authorized implementation work changes architecture or lifecycle behavior.

---

## Section K — Context Confidence & Evidence Ledger

| Topic / Area | Evidence Inspected | Confidence Level | Remaining Gap / Ambiguity |
| :--- | :--- | :---: | :--- |
| **Backend Stack & Versions** | `pom.xml`, active source files, Spring Boot properties | **100% Verified** | None. Java 17, Spring Boot 3.3.5, Playwright 1.48.0, PostgreSQL 14+, JGit 6.9 confirmed. |
| **Frontend Stack & Versions** | `package.json`, Vite configuration, TypeScript files | **100% Verified** | None. React 18.3.1, TypeScript 5.6.3, Vite 5.4.11, Tailwind 3.4.15 confirmed. |
| **Stage 8 Closeout Status** | `stage-8-closeout-and-ci-integration-report.md`, git log | **100% Verified** | None. Stage 8 complete, audited, and accepted; git commit `f4ef3f0` records Stage 8 completed. |
| **Test Counts & Gates** | Stage 8 closeout report, targeted audit, test files | **Reported & Inspected** | Latest reports confirm 616 backend, 154 frontend, 0 build errors. Fresh test run not executed to avoid altering runtime. |
| **Database Schema & Invariants** | `V1__baseline...sql`, `V2__service_accounts...sql` | **100% Verified** | None. All constraints, triggers, and partial indexes inspected directly in SQL. |
| **API Tokens & Service Accounts** | `ApiTokenService.java`, `ApiTokenAuthenticationFilter.java` | **100% Verified** | None. Constant-time SHA-256 matching, 256-bit entropy, dual prefix confirmed. |
| **Workspace Leases & Reconciliation**| `WorkspaceReconciliationService.java`, `ProjectService.java` | **100% Verified** | None. 5-minute lease duration verified in code; F-02 documentation discrepancy resolved. |
| **Project Concurrency Boundary** | `ProjectConcurrencyLockService.java`, `architecture.md` | **100% Verified** | None. Single-JVM `ReentrantLock` confirmed; multi-node cluster requirement documented. |
| **Jenkins CI/CD Integration** | `jenkins-user-guide.md`, `JenkinsCiCdIntegrationWorkflowTest.java` | **100% Verified** | None. Tested via MockMvc; physical external Jenkins controller not provisioned in local env. |
| **Stage 9 Boundary & Scope** | `AGENTS.md`, `architecture.md`, stage reports | **100% Verified** | None. Stage 9 is strictly blocked; scope and prerequisites explicitly documented. |
