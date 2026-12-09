# OpenAutomate

> Next-Generation, Independent Desktop & CI Test Automation Platform inspired by Katalon Studio workflows, built with a clean-room modern architecture.

---

## 1. Prerequisites

- **Java Development Kit (JDK)**: Java 21 (configured in `pom.xml`).
- **Apache Maven**: 3.8.x or later (verified with Maven 3.9.11).
- **Node.js**: v18+ (verified with Node.js v24.22.0).
- **npm**: 9+ (verified with npm 12.2.0).
- **PostgreSQL**: 14+ (verified with PostgreSQL 18.3, port 5432).

---

## 2. Repository Structure

```text
.
├── backend/                       # Spring Boot 3.3.x Java 21 Service (Port 8080, WAR packaging)
│   ├── pom.xml
│   └── src/
├── frontend/                      # React 18 / TypeScript / Vite Application (Port 5173)
│   ├── package.json
│   └── src/
├── extension/                     # Chromium Browser Extension for live Web Spy & Web Recorder
├── docker/                        # Docker, Nginx, and observability deployment configs
├── docs/                          # Architecture, design specifications & Feature Explorer reports
│   ├── architecture.md
│   └── feature-explorer/
├── reverse-engineering/           # Katalon Studio 11.6.0 reverse-engineering reports & evidence
├── AGENTS.md                      # Persistent AI agent instructions & evidence lookup matrix
├── .gitignore
└── README.md
```

### 2.1 AI Agent Instructions & Reverse-Engineering Evidence

All AI coding assistants (such as Antigravity) working on this codebase are governed by [`AGENTS.md`](./AGENTS.md). 

Before modifying or implementing features whose workflow overlaps with Katalon Studio, agents must:
1. Consult the relevant technical audits and behavioral evidence in [`reverse-engineering/`](./reverse-engineering/).
2. Distinguish verified observations from inferred behavior and new clean-room design choices.
3. Review existing implementation foundations in `backend/` and `frontend/` before introducing new patterns.
4. Pass all quality gates (`mvn test` and `npm test -- --run`).

---

## 3. Quick Start (Local Development)

### A. Setup PostgreSQL Database

OpenAutomate uses PostgreSQL for operational persistence (projects, executions, step results, suites, artifact metadata).

Ensure PostgreSQL is running locally on port 5432, then create the databases:

```bash
# Create local development and testing databases
createdb -U postgres openautomate
createdb -U postgres openautomate_test
```

Flyway automatically executes versioned migrations (`V1__init_schema.sql`) on backend startup.

Environment variables (optional overrides):
- `SPRING_DATASOURCE_URL`: default `jdbc:postgresql://localhost:5432/openautomate`
- `SPRING_DATASOURCE_USERNAME`: default `postgres`
- `SPRING_DATASOURCE_PASSWORD`: default `postgres`
- `OPENAUTOMATE_ARTIFACTS_DIR`: default `~/.openautomate/artifacts`

### B. Run Backend (Spring Boot)

In a terminal:

```bash
cd backend
mvn spring-boot:run
```

The backend server starts on `http://localhost:8080`.
Operational data is persisted in PostgreSQL; binary artifacts (screenshots, traces) reside in `~/.openautomate/artifacts/`.

### C. Run Frontend (React + Vite)

In a second terminal:

```bash
cd frontend
npm install
npm run dev
```

Open your browser to `http://localhost:5173`.
Vite is preconfigured to proxy `/api/*` requests directly to `http://localhost:8080`.

---

### C. Install Playwright Browser Binaries

To install or verify the Chromium browser used by the execution engine:

```bash
cd backend
mvn exec:java -e -D exec.mainClass=com.microsoft.playwright.CLI -D exec.args="install chromium"
```

---

## 4. Build Commands

### Backend Build (WAR)

```bash
cd backend
mvn clean package -DskipTests=false
```

Produces a deployable WAR in `backend/target/openautomate-backend-0.1.0-SNAPSHOT.war` (for Tomcat 11 or embedded execution).

### Frontend Build (Production Bundle)

```bash
cd frontend
npm run build
```

Generates optimized production assets in `frontend/dist/`.

---

## 5. Running Automated Tests

### Backend Tests (JUnit 5 + MockMvc + Playwright Live Browser)

```bash
cd backend
mvn test
```

Executes 750+ unit, integration, and security tests covering:
- Project creation, listing, retrieval, and non-destructive unregistration.
- Path traversal and security validations.
- Concurrency, registry persistence, and corrupt registry recovery.
- Filesystem rollback on initialization failures with pre-existing directory protection.
- Object repository CRUD operations (`POST`, `GET`, `PUT`, `DELETE`).
- Atomic temporary file writes and replace on disk.
- Safe YAML parsing and resilience against malformed YAML files.
- Duplicate name enforcement per project and multi-project name isolation.
- Locator validation and priority normalization.
- Test case CRUD operations (`POST`, `GET`, `PUT`, `DELETE`, `duplicate`, `validate`).
- Action-type validation and parameter schemas (`OPEN_URL`, `CLICK`, `SET_TEXT`, `CLEAR_TEXT`, `VERIFY_ELEMENT_VISIBLE`, `VERIFY_TEXT`, `VERIFY_TEXT_EQUALS`).
- Offline test case validation service detecting structural errors and missing/unresolved Object Repository references.
- Test case duplication with automated unique naming and re-indexed step identifiers.
- **Stage 4 Execution Engine**: Real-browser Playwright integration test launching Chromium against a local test server and verifying navigation, clicking, text entry, visibility assertions, text containment/equality, and failure classification.
- Locator strategy resolution with priority fallback and bounded timeouts.
- Network safety SSRF protection (blocking loopback/private IPs by default).
- Execution REST endpoints and execution history management.
- **Stage 5 Web Spy / Object Spy Engine**:
  - Semantic locator candidate generation across 8 prioritized strategies (`TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `TEXT`, `ALT_TEXT`, `CSS`, `XPATH`).
  - Session lifecycle management: creation, isolated Chromium context, timeout, idle cleanup, and shutdown hook.
  - In-browser element selection and attribute extraction via injected spy agent.
  - Live locator match evaluation (uniqueness, match count, valid/invalid state).
  - Saving inspected elements directly into the project's YAML Object Repository.
  - Real-browser integration test (`PlaywrightWebSpyIntegrationTest`) validating end-to-end inspection, live candidate extraction, and persistence.
- **Stage 6 Web Recorder & Playback Engine**:
  - Real-browser interaction capture in isolated Chromium instances.
  - Deterministic capture and step conversion for main-frame navigation (`OPEN_URL`), user clicks (`CLICK`), and debounced typing (`SET_TEXT`).
  - Strict privacy enforcement: password field values are never captured, logged, or stored (masked to empty string).
  - Semantic locator candidate generation and automatic Object Repository object reuse via element signatures.
  - Step reordering, editing, removal, and manual assertion creation (`VERIFY_ELEMENT_VISIBLE`, `VERIFY_TEXT`, `VERIFY_TEXT_EQUALS`).
  - Direct atomic persistence to standard YAML test cases and Object Repository definitions.
  - Real-browser end-to-end integration test (`PlaywrightWebRecorderIntegrationTest`) recording real actions, saving the test case, and executing it with Stage 4 Playwright engine to `PASSED`.
- **Stage 7 Test Suites & Sequential Suite Execution Engine**:
  - Test suite YAML persistence in `<projectPath>/suites/<suiteId>.yaml` with atomic temporary writes and path-traversal prevention.
  - Complete suite CRUD operations (`POST`, `GET`, `PUT`, `DELETE`, `duplicate`, `reorder`, `validate`).
  - Configurable failure policies (`CONTINUE_ON_FAILURE` and `STOP_ON_FAILURE`).
  - Sequential browser test execution reusing the Stage 4 Playwright engine.
  - Atomic report persistence in `<projectPath>/reports/suites/<executionId>.yaml` surviving backend restarts.
  - Concurrent execution prevention: active lock per project/suite preventing duplicate parallel runs.
- **Stage 8 Persistent Execution Evidence, Screenshots, Playwright Traces & Reports**:
  - Durable individual execution reports persisted to disk under `<projectPath>/reports/executions/<executionId>/` (`report.yaml`, `report.json`, `report.html`, `screenshots/`, `traces/`).
  - Automatic restart resilience: historical executions discovered and reloaded from disk on startup, replacing reliance on in-memory ring buffer.
  - Configurable screenshot capture on failure, before-step, after-step, and full-page; stored separately from metadata with fault-tolerant non-masking error handling.
  - Native Playwright Java tracing with configurable recording modes (`OFF`, `ON_FAILURE`, `ALL`) and native chunked tracing (`startChunk()`/`stopChunk()`) preserving Stage 7 `SHARED_SESSION` browser continuity.
  - Standalone dark-mode HTML reports and structured JSON exports with password/token sanitization and safe OWASP-compliant HTML escaping.
  - `ArtifactStorageService` abstraction isolating filesystem operations and enforcing strict regex and path-traversal defense.
- **Stage 8B PostgreSQL Foundation & Operational Persistence**:
  - Flyway-managed schema migrations (`V1__init_schema.sql`, `V2__add_suite_git_commit_sha.sql`).
  - PostgreSQL operational repositories for projects, executions, step results, locator attempts, suite executions, suite-case links, and artifact metadata with transactional boundaries.
- **Stage 8C Git-Backed Definitions, JGit Integration & Version-Control Workflows**:
  - Embedded driverless Eclipse JGit lifecycle management (`main` branch, `.gitignore` generation, deferred Git option).
  - Project creation Git options: `INIT_LOCAL` (custom initial branch), `CONNECT_REMOTE` (optional encrypted PAT/password), and `DEFERRED`.
  - Project import from remote Git repository (`POST /projects/import/git`) and ZIP archive (`POST /projects/import/zip`) with strict Zip Slip defense and atomic rollback.
  - Authenticated AES-256-GCM Git credential encryption (`project_git_credentials` table) with master key isolation (`OPENAUTOMATE_ENCRYPTION_KEY` or `~/.openautomate/secrets/master.key`).
  - VS Code-style inline merge conflict resolution (`Accept Current Change`, `Accept Incoming Change`, `Accept Both Changes`, raw editor, preview, real-time YAML syntax validation).
  - Project-scoped fine-grained concurrency locks (`ConcurrentHashMap<String, ReentrantLock>`) serializing mutations per project.
  - Operation-based Git commit architecture (`ProjectChangeService`): cohesive single commits for logical multi-file operations (bulk recorder save, test case duplication, test suite creation), nested session coordination, and empty-commit suppression on no-ops.
  - Precisely scoped staging (staging only session-modified/deleted files, excluding unrelated working-tree modifications) and isolated failure rollback restoring original bytes and unstaging paths.
  - Safe Git revert (`POST /commits/{sha}/revert`) generating inverse commits and historical revision restoration (`POST /commits/{sha}/restore`) generating forward recovery commits with dirty-tree safety checks and non-definition artifact preservation.
  - Immutable-revision execution engine (`GitRevisionDefinitionResolver`) resolving test cases, suites, and referenced test objects directly from Git commit trees with zero disk-tearing.
- **Stage 8C+ Project Lifecycle UX: Safe Deletion, Push Verification & Import Destination Reuse**:
  - Two explicit deletion choices: **Remove from OpenAutomate** (Option A, unregisters database entry while preserving all filesystem files and Git history on disk) vs. **Delete Project from Disk** (Option B, permanently deletes local directory and Git history after preflight safety checks).
  - Pre-disk deletion Git preflight checks under project lock: detects uncommitted working tree changes with explicit warning that pushing will not preserve them; inspects local commits ahead of remote tracking branch.
  - Unpushed local commits decision flow: **Push Changes and Delete** (verifies push to upstream before deleting directory), **Delete Without Pushing** (requires explicit acknowledgment of permanent commit loss), and **Cancel**.
  - Safe handling of non-Git projects and unverifiable push states (`NO_UPSTREAM`, `NO_REMOTE`, `UNREACHABLE_REMOTE`, `DIVERGED`) without false assumptions of synchronization.
  - Protected directory boundaries: canonical path and symlink escape checks prevent deleting filesystem roots, home directories, or workspace roots; centralized external execution artifacts outside the project are never deleted.
  - Pre-existing destination protection: failed Git and ZIP imports track directory creation and never delete pre-existing user directories.
  - Git Import destination inspection and non-destructive HEAD commit comparison: resolves local HEAD SHA and queries remote branch/tag HEAD SHA via JGit `lsRemoteRepository` (zero local/remote modifications); non-blocking warning with abbreviated commit SHAs if commits differ.
  - Reusing and registering existing project directories directly without re-cloning or overwriting local state.
- **Centralized Data Manager**:
  - Flyway V8 schema migration (`datasets`, `dataset_variable_mappings`, `dataset_execution_snapshots`, and `suite_test_case_executions` alterations).
  - Multi-format ingestion handlers: CSV/TSV (RFC 4180), JSON (arrays and object wrappers), Excel XLS/XLSX (Apache POI 5.3.0, ZIP bomb ratio defense, formula cached evaluation, missing `<v>` fallback, formula injection defense), XML (XXE defense with disallowed DOCTYPE and external entities), and YAML/YML (SafeConstructor).
  - Suite execution integration: point-in-time snapshot persistence with atomic deduplication (`insertOrReuseSnapshot`), 4-tier variable mapping resolution, frozen mapping audit in `suite_test_case_executions.resolved_mapping`, and fail-fast initialization rollback.
  - Concurrency & crash recovery: Project ReadWriteLock, optimistic locking (`version`), pre-edit backup (`.bak`), atomic move (`.tmp`), startup reconciler.
  - RBAC: `DATASET_READ`, `DATASET_WRITE`, `DATASET_DELETE` with security audit logging.

### Frontend Tests (Vitest + React Testing Library)

```bash
cd frontend
npm test -- --run
```

Executes 180 unit and integration tests covering:
- Projects list view (empty, loading, and populated states) and Project Import Modal (Git URL & ZIP archive with size limits).
- Project creation with Git options (`INIT_LOCAL`, `CONNECT_REMOTE`, `DEFERRED`).
- First-class Git Collaboration section with repository status, upstream tracking, ahead/behind badges, AES-256-GCM credentials management, grouped working tree changes, commit comparison, and unified/side-by-side diff viewers.
- VS Code-style interactive merge conflict resolution modal with CodeLens actions (`CURRENT`, `INCOMING`, `BOTH`), live YAML validation, and safe merge abort.
- Projects list view (empty, loading, and populated states).
- Project creation form validation and submission.
- Backend API error banner presentation.
- Project workspace metadata, tab switcher (Object Repository, Web Spy, Web Recorder, Test Cases, Test Suites, Executions, Data Manager, Project Overview).
- Non-destructive unregister confirmation workflow.
- Object repository searchable listing and category filtering.
- Dynamic locator management (adding, reordering up/down, toggling enabled, exact matching).
- Object creation and edit form validation.
- Object detail view with locator priority cascade.
- Object delete confirmation workflow.
- Test case searchable listing and tag filtering.
- Visual test case editor with ordered step sequencing, reordering, adding, and deleting steps.
- Action-type switching with action-specific parameter forms.
- Object Repository live dropdown with locator strategy previews and orphan object warnings.
- In-memory draft validation panel with click-to-focus navigation to affected steps.
- Test case saving, duplication, and deletion with confirmation modal.
- Unsaved changes guard preventing accidental navigation loss.
- **Stage 4 Execution UI**: Test execution trigger from card and editor, running spinner and polling, passed execution view with timing and matched locators, failed execution view with error diagnostics, and project execution history list.
- **Stage 5 Web Spy UI**: Interactive launcher, session status banner, in-session navigation, inspect mode toggle, inspected element properties panel (ID, Test ID, Role, Text, Label), candidate locator table with priority reordering, live locator tester tool, and direct save to Object Repository modal.
- **Stage 6 Web Recorder UI**: Interactive launcher with URL safety validation, live session status indicator ("RECORDING" / "PAUSED" / "STOPPED"), pause and resume controls, captured action timeline with step badges, inline step parameter editing, step reordering (up/down) and deletion, manual assertion builder modal (`VERIFY_ELEMENT_VISIBLE`, `VERIFY_TEXT`, `VERIFY_TEXT_EQUALS`), test case saving with editable name/description/tags, discard confirmation modal, and immediate post-save playback via Stage 4 runner.
- **Stage 7 Test Suites UI**: Test suite list with search, tag filters, and latest execution status; test suite creation and editing modal with failure policy selector (`CONTINUE_ON_FAILURE` vs `STOP_ON_FAILURE`); ordered test cases sequence with Move Up/Down controls and duplicate test case prevention; pure offline suite validation; live sequential execution progress modal with live counters and stop reason alert; inspection links directly opening detailed Stage 4 execution results; and historical suite executions drawer.
- **Stage 8 Execution Evidence & Reports UI**: Direct download buttons for standalone HTML and structured JSON execution reports; fully embedded official **Playwright Trace Viewer (v1.48.0)** with action timeline, Before/Action/After DOM snapshots, and network/console inspectors; canonical Playwright Trace (.zip) export; trace status badges (`RECORDED`, `DISCARDED`, `DISABLED`, `FAILED`); evidence screenshot gallery with thumbnail previews and full-resolution lightbox viewer; step-level screenshot preview buttons; and test suite report downloads.
- **External Playwright Trace Import & Library Viewer UI**: Dedicated Trace Viewer navigation tab (`/workspace/:id?tab=traces`) supporting drag-and-drop and file browsing for external Playwright trace archives (`.zip`), multi-phase upload & validation progress, project-scoped SHA-256 deduplication, sortable and searchable trace library with "External Import" provenance badge, inline display rename, direct archive download, and one-click in-app inspection via the reused official Playwright Trace Viewer modal.
- **Centralized Data Manager UI**:
  - Data Manager tab and searchable catalog with format filters and SHA-256 chips.
  - Drag-and-drop Import modal supporting 7 file formats with overwrite protection.
  - Interactive direct-cell input `DatasetGridEditor` with dirty-row tracking, row add/delete, pagination, and conflict resolution banner.
  - Variable mapping profiles modal with auto-match and default toggle.
  - Modernized Test Suite Editor Data Provider drawer with dataset and mapping dropdowns.

---

## 6. Documented REST Endpoints (`/api/v1`)

### Project Management

| Method | Endpoint | Description | Status Codes |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/projects` | Creates a new project folder and registers it | `201 Created`, `400 Bad Request`, `409 Conflict` |
| `GET` | `/api/v1/projects` | Lists all registered projects in summary format | `200 OK` |
| `GET` | `/api/v1/projects/{id}` | Retrieves full project details & verifies folders | `200 OK`, `404 Not Found` |
| `DELETE` | `/api/v1/projects/{id}` | Unregisters project (preserves files on disk) | `204 No Content`, `404 Not Found` |
| `GET` | `/api/v1/workspace/default-location` | Returns default and allowed workspace paths | `200 OK` |

### Object Repository

| Method | Endpoint | Description | Status Codes |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/projects/{projectId}/objects` | Creates a new web object with prioritized locators | `201 Created`, `400 Bad Request`, `409 Conflict`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/objects` | Lists all objects in the project with primary locators | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/objects?category=Auth` | Lists objects filtered by page/category | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/objects/{objectId}` | Retrieves full object details including all locators | `200 OK`, `404 Not Found` |
| `PUT` | `/api/v1/projects/{projectId}/objects/{objectId}` | Updates object metadata and locators | `200 OK`, `400 Bad Request`, `409 Conflict`, `404 Not Found` |
| `DELETE` | `/api/v1/projects/{projectId}/objects/{objectId}` | Deletes object YAML from `objects/` directory | `204 No Content`, `404 Not Found` |

### Test Case Authoring & Management

| Method | Endpoint | Description | Status Codes |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/projects/{projectId}/test-cases` | Creates and persists a new versioned test case YAML | `201 Created`, `400 Bad Request`, `409 Conflict`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/test-cases` | Lists all test cases in project in summary format | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/test-cases/{testCaseId}` | Retrieves full test case with ordered step sequence | `200 OK`, `404 Not Found` |
| `PUT` | `/api/v1/projects/{projectId}/test-cases/{testCaseId}` | Updates test case metadata, steps, and parameters atomically | `200 OK`, `400 Bad Request`, `409 Conflict`, `404 Not Found` |
| `DELETE` | `/api/v1/projects/{projectId}/test-cases/{testCaseId}` | Permanently deletes test case YAML from project's `tests/` | `204 No Content`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/test-cases/{testCaseId}/duplicate` | Duplicates test case with unique copy name and new IDs | `201 Created`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/test-cases/{testCaseId}/validate` | Validates a saved test case against active Object Repository | `200 OK`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/test-cases/validate` | Validates an in-memory draft test case before saving | `200 OK`, `404 Not Found` |

### Playwright Browser Execution (Stage 4)

| Method | Endpoint | Description | Status Codes |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/projects/{projectId}/test-cases/{testCaseId}/executions` | Starts a real Chromium browser execution of the test case | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/executions/{executionId}` | Retrieves execution status, timing, and ordered step results | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/executions` | Lists project execution history (newest first, in-memory) | `200 OK`, `404 Not Found` |

### Web Spy / Object Spy (Stage 5)

| Method | Endpoint | Description | Status Codes |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/projects/{projectId}/spy/sessions` | Starts an isolated Chromium inspection session for the project | `201 Created`, `400 Bad Request`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/spy/sessions/{sessionId}` | Retrieves current session state, URL, page title, and selected element | `200 OK`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/spy/sessions/{sessionId}/navigate` | Navigates the live session to a new safe HTTP/HTTPS URL | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/spy/sessions/{sessionId}/inspect-mode` | Toggles in-browser element hover highlighting and click capture | `200 OK`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/spy/sessions/{sessionId}/select` | Programmatically selects element by selector & generates candidates | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/spy/sessions/{sessionId}/validate-locator` | Evaluates a custom locator strategy and value against the live DOM | `200 OK`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/spy/sessions/{sessionId}/save-object` | Persists inspected element directly to project's YAML Object Repository | `201 Created`, `400 Bad Request`, `409 Conflict`, `404 Not Found` |
| `DELETE` | `/api/v1/projects/{projectId}/spy/sessions/{sessionId}` | Closes browser page, context, and frees session resources | `204 No Content`, `404 Not Found` |

### Web Recorder & Playback (Stage 6)

| Method | Endpoint | Description | Status Codes |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/projects/{projectId}/recorder/sessions` | Starts an isolated Chromium recording session for the project | `201 Created`, `400 Bad Request`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}` | Retrieves current session state, URL, page title, and captured steps | `200 OK`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/navigate` | Explicitly navigates the recorded browser to a new URL and records OPEN_URL | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/pause` | Temporarily suspends recording with guaranteed pre-pause event flush | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/resume` | Resumes active recording of user actions | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/stop` | Stops recording actions and freezes step timeline | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/assertions` | Appends a manual assertion step (`VERIFY_ELEMENT_VISIBLE`, `VERIFY_TEXT`) | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `PUT` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/steps` | Updates recorded step sequence, parameters, or removes steps | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/save-test-case` | Persists new objects to Object Repository and saves test case YAML | `201 Created`, `400 Bad Request`, `404 Not Found` |
| `DELETE` | `/api/v1/projects/{projectId}/recorder/sessions/{sessionId}` | Discards recording session, closes browser, and cleans up resources | `204 No Content`, `404 Not Found` |

### Test Suites & Sequential Suite Execution (Stage 7)

| Method | Endpoint | Description | Status Codes |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/projects/{projectId}/suites` | Creates a new test suite YAML with failure policy and browser execution mode | `201 Created`, `400 Bad Request`, `409 Conflict`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/suites` | Lists all test suites in the project | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/suites/{suiteId}` | Retrieves full suite configuration and ordered test case links | `200 OK`, `404 Not Found` |
| `PUT` | `/api/v1/projects/{projectId}/suites/{suiteId}` | Updates suite metadata, failure policy, browser mode, and test case links | `200 OK`, `400 Bad Request`, `409 Conflict`, `404 Not Found` |
| `DELETE` | `/api/v1/projects/{projectId}/suites/{suiteId}` | Safely deletes test suite YAML without affecting test cases | `204 No Content`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/suites/{suiteId}/duplicate` | Duplicates suite with unique ID and name | `201 Created`, `404 Not Found` |
| `PUT` | `/api/v1/projects/{projectId}/suites/{suiteId}/reorder` | Updates ordering of test cases within the suite | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/suites/{suiteId}/validate` | Validates suite structure, duplicate links, and test case existence | `200 OK`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/suites/{suiteId}/execute` | Asynchronously starts suite execution (`ISOLATED` or `SHARED_SESSION`, sequential or parallel with `parallelWorkers: 1..8`) | `202 Accepted`, `400 Bad Request`, `404 Not Found`, `409 Conflict`, `429 Too Many Requests` |
| `POST` | `/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}/cancel` | Cancels in-flight suite execution and propagates cancellation to active child executions | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}` | Retrieves live or historical suite execution progress and test case summaries | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/suites/{suiteId}/executions` | Lists historical executions for a specific suite (persisted on disk) | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/suite-executions` | Lists project-wide suite execution history | `200 OK`, `404 Not Found` |

### Centralized Data Manager & Datasets

| Method | Endpoint | Description | Status Codes |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/projects/{projectId}/datasets/upload` | Ingests multipart dataset file (CSV, TSV, JSON, XLS, XLSX, XML, YAML/YML) with format parsing and security validation, saving to `<projectPath>/data/` | `200 OK`, `400 Bad Request`, `403 Forbidden`, `404 Not Found`, `409 Conflict`, `413 Payload Too Large` |
| `GET` | `/api/v1/projects/{projectId}/datasets` | Lists all datasets for the project with formats, columns, row counts, sizes, SHA-256 hashes, and in-use flags | `200 OK`, `403 Forbidden`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/datasets/{datasetId}` | Retrieves full dataset metadata | `200 OK`, `403 Forbidden`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/datasets/{datasetId}/download` | Downloads raw dataset file with appropriate MIME type | `200 OK`, `403 Forbidden`, `404 Not Found` |
| `DELETE` | `/api/v1/projects/{projectId}/datasets/{datasetId}` | Deletes dataset; rejects with 409 Conflict if actively used by running suites | `204 No Content`, `400 Bad Request`, `403 Forbidden`, `404 Not Found`, `409 Conflict` |
| `GET` | `/api/v1/projects/{projectId}/datasets/{datasetId}/grid` | Fetches dataset grid rows with pagination and column definitions | `200 OK`, `403 Forbidden`, `404 Not Found` |
| `PUT` | `/api/v1/projects/{projectId}/datasets/{datasetId}/grid` | Saves modified cell/row edits with optimistic version check (`expectedVersion`), pre-edit backup, and atomic move | `200 OK`, `400 Bad Request`, `403 Forbidden`, `404 Not Found`, `409 Conflict` |
| `GET` | `/api/v1/projects/{projectId}/datasets/{datasetId}/mappings` | Lists named column-to-variable mapping profiles for the dataset | `200 OK`, `403 Forbidden`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/datasets/{datasetId}/mappings` | Creates a new named variable mapping profile | `201 Created`, `400 Bad Request`, `403 Forbidden`, `404 Not Found`, `409 Conflict` |
| `PUT` | `/api/v1/projects/{projectId}/datasets/{datasetId}/mappings/{mappingId}` | Updates variable mapping rules and default profile toggle | `200 OK`, `400 Bad Request`, `403 Forbidden`, `404 Not Found`, `409 Conflict` |
| `DELETE` | `/api/v1/projects/{projectId}/datasets/{datasetId}/mappings/{mappingId}` | Deletes named variable mapping profile | `204 No Content`, `403 Forbidden`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/datasets/{datasetId}/mappings/auto-match` | Computes automatic column-to-variable matching candidates against test case parameters | `200 OK`, `400 Bad Request`, `403 Forbidden`, `404 Not Found` |

### Persistent Execution Evidence, Screenshots & Reports (Stage 8)

| Method | Endpoint | Description | Status Codes |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/projects/{projectId}/executions` | Lists persisted execution history surviving restarts | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/executions/{executionId}` | Retrieves execution details including artifact metadata | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/executions/{executionId}/report.json` | Downloads structured JSON execution report | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/executions/{executionId}/report.html` | Downloads standalone HTML execution report | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/executions/{executionId}/artifacts` | Lists all execution artifacts with SHA-256 checksums, MIME types, and integrity status | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/executions/{executionId}/artifacts/screenshots/{filename}` | Downloads PNG screenshot artifact | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/executions/{executionId}/artifacts/traces/{filename}` | Downloads Playwright trace archive (`trace.zip`) | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}/report.json` | Downloads structured JSON suite execution report | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}/report.html` | Downloads standalone HTML suite execution report | `200 OK`, `404 Not Found` |

### Playwright Trace Import & Library Viewer

| Method | Endpoint | Description | Status Codes |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/projects/{projectId}/traces/imported` | Uploads and validates an external Playwright trace archive (`.zip`) | `201 Created`, `400 Bad Request`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/traces/imported` | Lists all imported traces for a project (ordered by newest first) | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/traces/imported/{traceId}` | Retrieves metadata for a specific imported trace | `200 OK`, `404 Not Found` |
| `PUT` | `/api/v1/projects/{projectId}/traces/imported/{traceId}/rename` | Renames the user-friendly display name of an imported trace | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/traces/imported/{traceId}/content` | Streams trace archive (`inline` for viewer, `?download=true` for attachment) | `200 OK`, `404 Not Found` |
| `DELETE` | `/api/v1/projects/{projectId}/traces/imported/{traceId}` | Permanently deletes trace metadata and managed storage artifact | `204 No Content`, `404 Not Found` |

### Git-Backed Definitions & Collaboration (Stage 8C)

| Method | Endpoint | Description | Status Codes |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/projects/{projectId}/git/status` | Returns branch, HEAD SHA, clean/dirty state, conflicts, and commit count | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/git/history` | Retrieves chronological commit history | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/git/revisions` | Lists available Git commit revision SHAs | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/git/commits/{sha}` | Retrieves commit details with parent SHAs and line-level diffs | `200 OK`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/git/commits/{sha}/revert` | Reverts a specific commit safely by creating an inverse commit | `200 OK`, `400 Bad Request`, `409 Conflict` |
| `POST` | `/api/v1/projects/{projectId}/git/commits/{sha}/restore` | Restores project definitions to historical revision via forward recovery commit | `200 OK`, `400 Bad Request`, `409 Conflict` |
| `GET` | `/api/v1/projects/{projectId}/git/diff` | Generates unified line-level diffs (working tree or revision comparison) | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/git/branches` | Lists local and remote-tracking branches with current checkout | `200 OK`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/git/branches` | Creates a new branch from HEAD or specified start point | `201 Created`, `400 Bad Request` |
| `POST` | `/api/v1/projects/{projectId}/git/branches/checkout` | Switches branch safely (rejects uncommitted working tree changes) | `200 OK`, `400 Bad Request` |
| `DELETE` | `/api/v1/projects/{projectId}/git/branches/{name}` | Deletes a branch (protects checked-out and default branches) | `204 No Content`, `400 Bad Request` |
| `GET` | `/api/v1/projects/{projectId}/git/remotes` | Lists configured remotes with sanitized URLs | `200 OK`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/git/remotes` | Adds an upstream Git remote configuration | `201 Created`, `400 Bad Request` |
| `DELETE` | `/api/v1/projects/{projectId}/git/remotes/{name}` | Removes a remote repository configuration | `204 No Content`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/git/fetch` | Fetches remote refs without modifying working tree | `200 OK`, `400 Bad Request` |
| `POST` | `/api/v1/projects/{projectId}/git/pull` | Pulls remote changes with clean merge conflict detection | `200 OK`, `400 Bad Request` |
| `POST` | `/api/v1/projects/{projectId}/git/push` | Pushes branch commits with non-fast-forward rejection detection | `200 OK`, `400 Bad Request` |
| `GET` | `/api/v1/projects/{projectId}/git/conflicts` | Lists files currently in merge conflict state | `200 OK`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/git/conflicts/resolve` | Resolves conflict (OURS, THEIRS, MANUAL with YAML validation) | `200 OK`, `400 Bad Request` |
| `POST` | `/api/v1/projects/import/git` | Imports project from remote Git URL with descriptor validation | `201 Created`, `400 Bad Request` |
| `POST` | `/api/v1/projects/import/zip` | Imports project from ZIP archive with Zip Slip defense | `201 Created`, `400 Bad Request` |
| `POST` | `/api/v1/projects/{projectId}/git/init` | Initializes local Git repository with customizable branch | `200 OK`, `400 Bad Request` |
| `GET` | `/api/v1/projects/{projectId}/git/credentials` | Retrieves preview of saved credentials (no plaintext secrets) | `200 OK`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/git/credentials` | Securely persists Git credentials encrypted with AES-256-GCM | `200 OK`, `400 Bad Request` |
| `DELETE` | `/api/v1/projects/{projectId}/git/credentials` | Deletes stored Git credentials for project | `204 No Content`, `404 Not Found` |
| `POST` | `/api/v1/projects/{projectId}/git/conflicts/abort` | Aborts in-progress merge, resetting repository state to HEAD | `200 OK`, `400 Bad Request` |

---

## 7. Stage Status

- [x] **Stage 0**: Application Foundation (Spring Boot + React + Vite + Testing)
- [x] **Stage 1**: Project Management (Creation, Registry, automate.yaml, Folders)
- [x] **Stage 2**: Object Repository (Multi-Locator Schemas, Priorities & YAML Persistence)
- [x] **Stage 3**: Test Case Authoring & Editor (Versioned YAML, 7 Action Types, Object Repo Link, Validation)
- [x] **Stage 4**: Playwright Browser Automation Runner (Chromium Launch, 7 Actions, Locator Cascade, UI Modal & History)
- [x] **Stage 5**: Web Spy / Object Spy (Live Browser Element Inspection, Semantic Locators, Live Validation & Save)
- [ ] **Stage 6**: Web Recorder & Record and Playback (*Under active manual verification* — verifying click ordering around navigation, live timeline visibility before Stop, and preserving pre-pause flush guarantees)
- [x] **Stage 7**: Test Suites & Sequential Suite Execution (`ISOLATED` vs `SHARED_SESSION` browser modes, `CONTINUE_ON_FAILURE` vs `STOP_ON_FAILURE`, persistent YAML reports in `reports/suites/`)
- [x] **Stage 8A**: Persistence Architecture Audit & Clean-Start Plan (Eliminated dual-writes and fallback anti-patterns)
- [x] **Stage 8B**: PostgreSQL Foundation & Operational Persistence (Flyway migrations, transactional operational repositories)
- [x] **Stage 8C**: Git-Backed YAML Definitions & JGit Integration (Driverless JGit, ETag/If-Match concurrency, immutable-revision execution)
- [x] **Stage 8D**: Persistent Artifact Storage Hardening (Configurable external storage root via `OPENAUTOMATE_ARTIFACTS_DIR`, default local workspace containment under `reports/executions/`, streaming SHA-256 checksums, MIME detection, PostgreSQL metadata tracking, traversal & symlink defense, corruption detection)
- [x] **Stage 8E1**: Clean-Slate Security Architecture Reassessment (Stateful sessions, consolidated schema design, OWASP ASVS Level 2, mandatory project ownership)
- [x] **Stage 8E2**: Security Foundations, Dependencies & Permanent Agent Safeguards (Spring Security, BCrypt cost 12, CSRF cookie repository, security integration tests, AGENTS.md Section 7)
- [x] **Stage 8E3**: Consolidated Database Schema, User Model & Secure Administrator Provisioning (Consolidated V1 baseline migration, User/Role/Membership/Audit entities & repositories, safe first-admin bootstrap service with generated temporary password and break-glass recovery)
- [x] **Stage 8E4**: Authentication Endpoints, Stateful Session Management & Frontend Login UI (Spring Security session management, `JSESSIONID`, `XSRF-TOKEN`, login/logout, password change modal)
- [x] **Stage 8E5**: Project Membership Management, RBAC Evaluators & Ownership Transfer (Project roles `OWNER`, `MAINTAINER`, `VIEWER`, atomic single-owner transfer, member CRUD)
- [x] **Stage 8E6**: Project Lifecycle Protection, Cascade Deletion & Security Integration (Transactional project creation/deletion, cascading cleanup across operational tables, audit events)
- [x] **Stage 8E7**: Git Collaboration RBAC Enforcement (Role-gated branch creation/switching, remote pushes, discard changes, commit authorization)
- [x] **Stage 8E8**: Execution, Artifact & Web Recorder Access Control (Permission-checked test runs, artifact download security, recorder session isolation)
- [x] **Stage 8E9**: Project Member Management UI & RBAC Integration (React membership drawer, role badges, member invitation/removal, transfer ownership dialog)
- [x] **Stage 8E10**: Platform Administration & In-App User Management (User list with search/filtering, bounded pagination, user creation with temporary passwords, role grants/revocations, account suspension/deactivation with immediate session invalidation)
- [x] **Stage 8E11**: Administrative Project Governance & Ownership Override (Admin project directory, non-member project inspection, administrative ownership override, orphan prevention)
- [x] **Stage 8E12**: API Tokens, Service Accounts, Database Ownership Invariants & Workspace Creation Lease Reconciliation Protocol (Flyway V2 migration, dual token prefixes `oat_s_...` / `oat_p_...`, partial unique index `uq_project_single_owner`, composite FK `fk_projects_owner_membership`, deferred constraint trigger `trg_verify_project_owner_integrity`, workspace creation lease `.openautomate-creation-lease.json` reconciliation & quarantine, CI/CD pipeline integration, React Service Accounts UI)
- [x] **Stage 8F**: Security Hardening & End-to-End Validation (Comprehensive multi-stage regression testing, cross-project IDOR defense, fault-injection audit rollback verification)
- [x] **Stage 9A**: Safe Execution Cancellation, Thread Cleanup & State Machine Correctness
- [x] **Stage 9B**: Multi-Worker Parallel Execution & Admission Control (16 global workers, 8 per-project fairness limit)
- [x] **Stage 9C**: Worker Heartbeats, Lease Recovery & Claim-Generation Fencing Architecture
- [x] **Stage 9D**: Data-Driven Test Execution & Dataset Management (Native CSV/JSON parameterization, Single-Pass Variable Interpolation, Browser-Driven File Upload & Replacement, Project Files Dataset Management, Reference-Aware Deletion, Safe Ingestion & Workspace Containment, 5-Layer Sensitive Data Masking, Frontend Data Provider Authoring & Preview)
- [x] **Stage 9F**: Local Browser Matrix & Final Stage 9 Closeout (Verified local Playwright engines for Chromium, Firefox, and WebKit on macOS; multi-engine propagation across test cases, sequential and parallel suites; dynamic ExecutionSettings with browser engine selection, suite editor integration, and real-time execution modal status reporting; full 736 backend and 168 frontend regression pass)
- [x] **Centralized Data Manager**: Multi-format managed dataset subsystem (CSV, TSV, JSON, XLS, XLSX, XML, YAML/YML), authoritative storage under `<projectPath>/data/`, Flyway V8 schema (`datasets`, `dataset_variable_mappings`, `dataset_execution_snapshots`), immutable point-in-time snapshots with native UPSERT deduplication, 4-tier variable interpolation, pessimistic & optimistic concurrency controls, pre-edit backup & startup crash recovery reconciler, dataset RBAC (`DATASET_READ`, `DATASET_WRITE`, `DATASET_DELETE`), interactive React grid editor with dirty-row tracking, variable mapping profiles modal, and modernized Test Suite Editor.
- [x] **Advanced Test Authoring & Control Flow**: Conditional execution (`IF` / `ELSE IF` / `ELSE` blocks, `ALL` / `ANY` / `NOT` condition groups, nested condition depth validation), Loops (`FOR_EACH`, `WHILE`, `REPEAT`, `BREAK`, `CONTINUE`), Variables, `TRY_CATCH` & `RETRY` error recovery, and Reusable Components (`CALL_COMPONENT`).
- [x] **Browser Extension Integration (`extension/`)**: Paired Chromium extension for live in-browser Web Spy element inspection, locator validation, and Web Recorder action capture directly into Object Repository and Test Cases.
- [x] **Schedules, Analytics & Project Resources**: Recurring Test Suite Schedules (6-field Spring cron expressions, presets, timezones, Git revision pinning, parallel workers, failure/misfire policies, and `Run Now`), Execution Analytics (pass rates, slow tests, failure breakdown), and Project Test Resources for file-upload steps.
- [x] **Live Execution Streaming & Evidence**: WebSocket/STOMP live execution streaming (`useExecutionStream`) with automatic polling fallback, step-level screenshots (before/after/on-failure), video recording, console logs, and embedded Playwright Trace Viewer.
- [x] **Feature Explorer (User Manual)**: Interactive `/feature-explorer` learning center with 24 beginner-friendly guides, 132 visual steps across 6 normal-user categories, Learn Mode & Quick Reference Mode, real application screenshots with numbered callouts, search, deep-linking, and 23 glossary terms.
- [x] **Platform Administration & Grid Observability**: Admin Console & Dev Admin Console with User Management, Project Governance, Audit Logs, Log Explorer, Maintenance & Quarantine, System Metrics, and Distributed Grid Workers & Queue management.
- [x] **Centralized Error Sanitization & Traceable Logging**: Frontend (`frontend/src/utils/errorHandler.ts`) and Backend (`GlobalExceptionHandler.java`) sanitize raw technical, network, HTML/proxy, database, and stack-trace errors into meaningful user-facing messages while logging paired `[UI Error]` / `[API Error]` entries (`userMessage` + `originalMessage`) so any displayed error can be traced in logs.

