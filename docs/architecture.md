# OpenAutomate — System Architecture Specification

## 1. Overview & Vision

**OpenAutomate** is an independent, clean-room test automation platform designed to deliver modern, reliable, and lightweight test authoring, management, and execution without the architectural debt and resource overhead of legacy Eclipse RCP applications (such as Katalon Studio).

### Implemented Scope
- **Stage 0: Foundation**: Spring Boot backend architecture, React + TypeScript + Vite frontend, typed API client, centralized error handling, and testing infrastructure.
- **Stage 1: Project Management**: Multi-project registration, standard filesystem structure generation, human-readable versioned YAML descriptor (`automate.yaml`), safe workspace path validation, and non-destructive project registry management.
- **Stage 2: Object Repository**: Human-readable, versioned YAML object definitions stored in `<projectPath>/objects/<objectId>.yaml`. Multi-locator cascade with priority ordering (1..N), enabled status toggles, 8 locator strategies (`TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `TEXT`, `ALT_TEXT`, `CSS`, `XPATH`), atomic writes via temporary files, safe YAML deserialization, case-insensitive project-scoped unique naming, project isolation, and complete React management UI with live search and category filtering.
- **Stage 3: Test Case Authoring & Editor**: Versioned YAML test cases stored in `<projectPath>/tests/<testCaseId>.yaml`. Ordered declarative test steps with stable IDs, 7 supported action types (Navigation: `OPEN_URL`; Interactions: `CLICK`, `SET_TEXT`, `CLEAR_TEXT`; Assertions: `VERIFY_ELEMENT_VISIBLE`, `VERIFY_TEXT`, `VERIFY_TEXT_EQUALS`), Object Repository references by stable ID, deep offline validation service (structural, reference integrity, draft warnings), atomic persistence, duplicate with unique copy names and re-indexed steps, and full React visual step sequence editor with validation panel and unsaved change protection.
- **Stage 4: Playwright Browser Execution Engine (Core MVP)**: Chromium browser execution using Playwright for Java 1.48.0. Isolated `BrowserContext` and `Page` per run, guaranteed `finally` teardown, priority-ordered locator resolution cascade with bounded timeouts and element uniqueness verification, SSRF network safety protection (`NetworkSafetyValidator`), execution REST endpoints (`POST /executions`, `GET /executions/{id}`, `GET /executions`), and complete React execution UI (results modal with polling, progress, per-step timing, matched locator badges, diagnostic toggles, and project execution history).
- **Stage 5: Web Spy / Object Spy (MVP)**: Interactive real-browser element inspection inspired by Katalon Studio. Isolated Chromium context with injected spy agent script (`openautomate-spy-agent.js`), live hover highlight, click interception with visual badge, element metadata extraction (`tagName`, `testId`, `role`, `id`, `name`, `type`, `innerText`, `placeholder`, `ariaLabel`, etc.), automated candidate generation across 8 prioritized strategies (`TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `TEXT`, `ALT_TEXT`, `CSS`, `XPATH`), live locator evaluation against the live DOM (match count and uniqueness check), seamless one-click saving into the project's YAML Object Repository, and dedicated session lifecycle with bounded idle expiration (15 min) and cleanup on shutdown.
- **Stage 6: Web Recorder and Record & Playback (MVP)**: Interactive real-browser test recording inspired by the Katalon Studio recording workflow. Isolated Chromium browser context with injected recorder agent script (`openautomate-recorder-agent.js`), real DOM event capture (main-frame navigation `OPEN_URL`, user clicks `CLICK`, debounced text input `SET_TEXT`), strict zero-password recording guarantee, automatic semantic candidate locator generation and Object Repository object reuse via element signatures, live event timeline in React UI with pause/resume, step editing, reordering, deleting, and manual assertion additions (`VERIFY_ELEMENT_VISIBLE`, `VERIFY_TEXT`, `VERIFY_TEXT_EQUALS`), one-click saving to standard versioned YAML test cases, and immediate execution through the Stage 4 Playwright engine.
- **Stage 7: Test Suites & Sequential Suite Execution**: Comprehensive grouping of test cases into reusable suites stored as versioned YAML in `<projectPath>/suites/<suiteId>.yaml`. Full CRUD operations, duplication with copy naming, test case membership with order preservation and duplicate link rejection, pure offline structural validation, sequential browser execution powered by the Stage 4 Playwright engine, two configurable failure policies (`CONTINUE_ON_FAILURE` vs. `STOP_ON_FAILURE` with `NOT_RUN` classification), atomic report persistence in `<projectPath>/reports/suites/<executionId>.yaml` surviving restarts, live execution progress modal with live counters and inspection links to detailed Stage 4 step results, and React workspace management UI.
- **Stage 8: Enterprise Persistence, JGit Versioning, Artifact Hardening & RBAC**: PostgreSQL 14+ operational repositories, Flyway schema migrations, embedded Eclipse JGit version control for YAML definitions, configurable centralized artifact storage root with streaming SHA-256 verification, and enterprise authentication, role-based access control (RBAC), and service account API tokens.
- **Stage 9A: Safe Execution Cancellation & Thread Cleanup**: Coordinated execution and suite cancellation (`CANCEL_PENDING` -> `CANCELLED`), non-blocking Playwright thread interrupt with 15s graceful and 5s SIGKILL escalation, atomic CAS state machine transitions, and verified database cleanup status (`CLEAN_EXIT`, `BROWSER_LEAK_WARNING`, `UNCONFIRMED_TIMEOUT`).
- **Stage 9B: Multi-Worker Parallel Execution & Admission Control**: Dedicated parallel test suite execution (`PARALLEL` mode) powered by a two-tier admission control gatekeeper (`OpenAutomateConcurrencyGatekeeper`) enforcing a global limit of 16 concurrent workers and 8 workers per project with fair FIFO queueing and deterministic permit release.
- **Stage 9C: Worker Heartbeats, Lease Recovery & Fencing Architecture**: Distributed lease model (`claim_expires_at`, 300s TTL, 20s heartbeat, 30s recovery sweeper), optimistic compare-and-set claim fencing (`claim_generation`), and stale worker write suppression preventing split-brain corruption.
- **Stage 9D: Data-Driven Test Execution**: Native parameterization supporting CSV and JSON datasets, single-pass variable interpolation (`${var}`, `${data.var}`), workspace containment and 5 MB/500-row limits (`ProjectDataFileReader`), whole-file SHA-256 provenance, 5-layer sensitive data masking, and frontend dataset authoring, preview, and iteration results.
- **Stage 9E: Persistent Suite Scheduling & Time-Triggered Execution**: Database-backed test suite scheduling (`suite_schedules` table, Flyway migration `V7`), dynamic `ThreadPoolTaskScheduler` manager, background polling and startup reload, timezone-aware next-run calculation, atomic CAS trigger claiming with deterministic idempotency keys (`scheduleId:scheduledInstant`), trigger-time creator authorization with auto-disable, immutable Git revision pinning via JGit commit trees, configurable misfire policies (`IGNORE`, `FIRE_ONCE_ON_RESTART`, `FIRE_ALL_MISSED`), headless execution propagation, concurrency gatekeeper integration, security audit events, and full React `ScheduleManagementModal` with presets and suite filter.
- **Stage 9F: Local Browser Matrix & Final Stage 9 Closeout**: Verified local Playwright engines for Chromium, Firefox, and WebKit on macOS; multi-engine propagation across test cases, sequential and parallel suites; dynamic ExecutionSettings with browser engine selection, suite editor integration, and real-time execution modal status reporting.
- **Centralized Data Manager**: Enterprise centralized dataset management system under `<projectPath>/data/`. Multi-format parser engine (CSV, TSV, JSON, XLS, XLSX via Apache POI 5.3.0, XML with XXE defense, YAML/YML with safe SnakeYAML), PostgreSQL metadata catalog (`datasets`), named variable mapping profiles (`dataset_variable_mappings`), immutable execution snapshots with atomic deduplication (`dataset_execution_snapshots`), 4-tier variable interpolation, interactive grid editor with dirty-row tracking and optimistic concurrency (`version`), pre-edit backup & atomic file replace, startup crash recovery reconciler, dataset-level RBAC (`DATASET_READ`, `DATASET_WRITE`, `DATASET_DELETE`), and modernized Test Suite Editor.

---

## 2. Monorepo Structure

```text
openautomate/
├── backend/                       # Spring Boot 3.3.x / Java 17 REST API Service
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/com/openautomate/
│       │   │   ├── config/        # CORS & Environment properties
│       │   │   ├── controller/    # Thin REST Controllers (/api/v1)
│       │   │   ├── dto/           # Strongly-typed Request/Response DTOs
│       │   │   ├── exception/     # Centralized GlobalExceptionHandler
│       │   │   ├── model/         # Project, Descriptor, TestObject, TestCase, TestStep, ActionType
│       │   │   └── service/       # Filesystem, Registry, Object Repository & TestCase services
│       │   └── resources/
│       │       └── application.properties
│       └── test/                  # JUnit 5 & MockMvc test suite (242 tests)
├── frontend/                      # React 18 / TypeScript / Vite Application
│   ├── package.json
│   ├── vite.config.ts             # Dev proxy (/api -> http://localhost:8080)
│   ├── tailwind.config.js
│   └── src/
│       ├── api/client.ts          # Typed API client with custom error model
│       ├── components/
│       │   ├── common/            # AppLayout, ConfirmModal
│       │   ├── objects/           # ObjectRepositorySection, ObjectModal, ObjectDetailModal
│       │   ├── tests/             # TestCaseListSection, TestCaseEditor, ValidationResultsPanel
│       │   └── projects/          # CreateProjectModal
│       ├── pages/                 # Project list & Project workspace views
│       ├── types/                 # Shared TypeScript interfaces
│       └── test/                  # Vitest & React Testing Library tests (98 tests)
├── docs/
│   └── architecture.md            # This document
├── reverse-engineering/           # Reference REA investigation reports
├── .gitignore
└── README.md
```

---

## 3. Subsystem Architecture

### 3.1 Backend Architecture

```
                  ┌─────────────────────────────────────────┐
                  │          HTTP REST Client (Vite)        │
                  └────────────────────┬────────────────────┘
                                       │ /api/v1/*
                                       ▼
                  ┌─────────────────────────────────────────┐
                  │  ProjectController                      │
                  │  WorkspaceController                    │
                  │  ObjectRepositoryController             │
                  │  TestCaseController                     │
                  └────────────────────┬────────────────────┘
                                       │
                                       ▼
                  ┌─────────────────────────────────────────┐
                  │  ProjectService                         │
                  │  ObjectRepositoryService                │
                  │  TestCaseService                        │
                  │  TestCaseValidationService              │
                  └─────────┬─────────────────────┬─────────┘
                            │                     │
                            ▼                     ▼
             ┌─────────────────────────┐   ┌─────────────────────────┐
             │ ProjectFilesystemService│   │ ProjectRegistryService  │
             │ ObjectRepositoryFS      │   └───────────┬─────────────┘
             │ TestCaseFilesystemSvc   │               │
             └─────────────┬───────────┘               ▼
                           │                     Local Data Dir
                           ▼                (projects-registry.json)
                   Target Filesystem
               (automate.yaml, objects/ & tests/)
```

1. **Thin Controller Layer**: Validates input constraints (`@Valid`, Jakarta Bean Validation) and maps domain outcomes to canonical HTTP status codes (`201 Created`, `200 OK`, `204 No Content`, `400 Bad Request`, `404 Not Found`, `409 Conflict`).
2. **Business Orchestrator (`ProjectService`, `ObjectRepositoryService`, `TestCaseService`, `TestCaseValidationService`)**: Coordinates cross-cutting rules: name uniqueness (per project), workspace validation, filesystem directory generation, registry updates, locator ordering, step sequencing, offline validation, and atomic writes.
3. **Dedicated Filesystem Services**:
   - `ProjectFilesystemService`: Manages project folder hierarchies and `automate.yaml`.
   - `ObjectRepositoryFilesystemService`: Manages atomic persistence of test objects under `<projectPath>/objects/<objectId>.yaml`. Uses temporary files and `StandardCopyOption.ATOMIC_MOVE` to prevent corrupted files on interrupted writes.
   - `TestCaseFilesystemService`: Manages atomic persistence of test cases under `<projectPath>/tests/<testCaseId>.yaml`. Uses temporary files (`<testCaseId>.yaml.tmp.<timestamp>`) and atomic replace to prevent corrupted definitions.
   - Enforces strict path normalization and traversal prevention (rejects `..`, null bytes, illegal separators).
   - Safe Jackson YAML deserialization with `DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false` into strict typed DTOs, preventing arbitrary class instantiation.
4. **Offline Test Case Validation Service (`TestCaseValidationService`)**:
   - Validates schema versions, non-empty and unique step IDs, action types, required action parameters, valid URL format for `OPEN_URL`, and Object Repository references.
   - Distinguishes structural errors (prevent saving), reference errors (orphaned or deleted object IDs), and non-fatal warnings without browser invocation.
5. **Registry Persistence Service (`ProjectRegistryService`)**:
   - Thread-safe storage using `ReentrantReadWriteLock`.
   - Persists project registrations in `${user.home}/.openautomate/projects-registry.json`.
   - Non-destructive unregistration: removes projects from the registry while strictly preserving user files on disk.

### 3.2 Frontend Architecture

1. **Typed Client (`src/api/client.ts`)**: Encapsulates `fetch` calls, parses structured `ApiError` payloads from the backend, and throws strongly-typed `ApiClientError` instances.
2. **Desktop-First UI Layout (`AppLayout.tsx`)**: Fixed navigation sidebar with branding, quick actions, and periodic backend health probing (`GET /api/v1/workspace/default-location`).
3. **Object Repository UI Components (`src/components/objects/`)**:
   - `ObjectRepositorySection.tsx`: Searchable and category-filterable view of all saved test objects with live counts, primary locator badge previews, and delete confirmation modal.
   - `ObjectModal.tsx`: Comprehensive create and edit modal with dynamic prioritized locators, reordering (Move Up / Down), enable/disable toggles, strategy-specific options (`exact` matching), and client-side validation.
   - `ObjectDetailModal.tsx`: Read-only locator cascade inspection showing execution priority order, strategy types, raw expressions, and copy-to-clipboard functionality.
4. **Test Case UI Components (`src/components/tests/`)**:
   - `TestCaseListSection.tsx`: Searchable and tag-filterable grid of test cases displaying step counts, tags, metadata, with quick actions to create, edit, duplicate, and delete test cases.
   - `TestCaseEditor.tsx`: Comprehensive visual test case step sequence editor with ordered steps, action-type selector, dynamic action-specific parameter forms, live Object Repository dropdown showing strategy badges and orphan object alerts, move-up/down controls, delete-step, validate draft, save test case, and unsaved changes confirmation modal.
   - `ValidationResultsPanel.tsx`: Actionable validation report showing valid status, error/warning counts, issue list with affected step and field, and click-to-focus step navigation.

---

## 4. Project Filesystem & Object Schema

### 4.1 Project Directory Structure

```text
<ProjectDirectory>/
├── automate.yaml             # Core versioned project descriptor
├── objects/                  # Object Repository (Element Locators)
│   ├── login-btn.yaml
│   └── search-box.yaml
├── tests/                    # Test Cases & Execution Sequences
├── suites/                   # Test Execution Suites & Schedules
├── data/                     # Test Data Providers (CSV / JSON)
├── keywords/                 # Reusable Custom Actions & Keywords
├── reports/                  # Generated Execution Reports & Logs
└── .automate/                # Local Engine Cache & Memory
```

### 4.2 Object Repository YAML Specification (`objects/<objectId>.yaml`)

Every test object is saved as an isolated, versioned YAML file named `<objectId>.yaml` inside the project's `objects/` folder:

```yaml
schemaVersion: "1.0"
id: "login-submit-button"
name: "LoginSubmitButton"
description: "Primary submit button on the login form"
category: "Authentication"
locators:
  - id: "loc-1"
    strategy: "TEST_ID"
    value: "btn-login-submit"
    priority: 1
    enabled: true
    exact: false
  - id: "loc-2"
    strategy: "ROLE"
    value: "button[name='Sign In']"
    priority: 2
    enabled: true
    exact: true
  - id: "loc-3"
    strategy: "CSS"
    value: "form#loginForm button.submit-action"
    priority: 3
    enabled: true
    exact: false
  - id: "loc-4"
    strategy: "XPATH"
    value: "//button[@type='submit' and contains(@class, 'submit')]"
    priority: 4
    enabled: false
    exact: false
createdAt: "2026-10-19T20:30:00Z"
updatedAt: "2026-10-19T20:35:00Z"
```

#### Supported Locator Strategies

| Strategy | Enum Value | Description | Strategy-Specific Options |
| :--- | :--- | :--- | :--- |
| **Test ID** | `TEST_ID` | `data-testid` or `data-test` HTML attribute | None |
| **Accessibility Role** | `ROLE` | ARIA role with optional accessible name | `exact` (boolean) |
| **Form Label** | `LABEL` | Associated `<label>` text for input controls | `exact` (boolean) |
| **Placeholder** | `PLACEHOLDER` | `placeholder` attribute text | `exact` (boolean) |
| **Visible Text** | `TEXT` | Inner visible element text | `exact` (boolean) |
| **Alt Text** | `ALT_TEXT` | Image or icon `alt` attribute text | `exact` (boolean) |
| **CSS Selector** | `CSS` | Standard CSS selector expression | None |
| **XPath Expression** | `XPATH` | Document XPath query expression | None |

### 4.3 Test Case YAML Specification (`tests/<testCaseId>.yaml`)

Every test case is persisted as an independent, human-readable, versioned YAML file named `<testCaseId>.yaml` inside the project's `tests/` directory:

```yaml
schemaVersion: "1.0"
id: "login-flow-test-case"
name: "Verify successful login"
description: "Verify that an authorized user can sign in successfully."
tags:
  - smoke
  - authentication
steps:
  - id: "step-1"
    name: "Open login page"
    action: "OPEN_URL"
    parameters:
      url: "https://example.com/login"
  - id: "step-2"
    name: "Enter username"
    action: "SET_TEXT"
    objectId: "username-input-object-id"
    parameters:
      text: "standard_user"
  - id: "step-3"
    name: "Clear password field"
    action: "CLEAR_TEXT"
    objectId: "password-input-object-id"
    parameters: {}
  - id: "step-4"
    name: "Click sign in"
    action: "CLICK"
    objectId: "login-button-object-id"
    parameters: {}
  - id: "step-5"
    name: "Verify dashboard welcome banner visible"
    action: "VERIFY_ELEMENT_VISIBLE"
    objectId: "welcome-banner-object-id"
    parameters: {}
  - id: "step-6"
    name: "Verify welcome message text contains"
    action: "VERIFY_TEXT"
    objectId: "welcome-banner-object-id"
    parameters:
      expectedText: "Welcome back"
  - id: "step-7"
    name: "Verify exact title"
    action: "VERIFY_TEXT_EQUALS"
    objectId: "dashboard-title-object-id"
    parameters:
      expectedText: "User Dashboard"
createdAt: "2026-10-19T21:00:00Z"
updatedAt: "2026-10-19T21:15:00Z"
```

#### Supported Action Types & Validation Rules

| Action | Category | Object Required? | Required Parameters | Validation & Semantics |
| :--- | :--- | :--- | :--- | :--- |
| `OPEN_URL` | Navigation | No | `url` | Must be a valid non-empty URL. Generates warning if non-HTTP/HTTPS. |
| `CLICK` | Interaction | **Yes** | None | References valid Object Repository ID. Dispatches click to target element. |
| `SET_TEXT` | Interaction | **Yes** | `text` | Requires non-null `text` string and valid Object Repository reference. |
| `CLEAR_TEXT` | Interaction | **Yes** | None | Requires valid Object Repository reference. Clears input/textarea value. |
| `VERIFY_ELEMENT_VISIBLE`| Assertion | **Yes** | None | Requires valid Object Repository reference. Asserts element is in DOM & visible. |
| `VERIFY_TEXT` | Assertion | **Yes** | `expectedText` | Requires valid Object Repository reference. Asserts element text *contains* expected substring. |
| `VERIFY_TEXT_EQUALS` | Assertion | **Yes** | `expectedText` | Requires valid Object Repository reference. Asserts element text *exactly matches* expected value. |

#### Object Repository Reference Model
- **Centralized Locators**: Test steps store strictly the stable `objectId` reference; locator cascades remain centralized in `objects/<objectId>.yaml`.
- **Orphan / Deleted Reference Handling**: If an object is deleted or moved, saved test definitions remain intact on disk. The offline `TestCaseValidationService` detects and reports unresolved reference errors (`ERROR` severity) during validation without silently removing or modifying the test step.

---

## 5. Security & Reliability Model

- **Safe YAML Deserialization**: Configured Jackson `YAMLMapper` with typed Java POJOs and disabled polymorphic type handling, preventing unsafe arbitrary Java code execution vulnerabilities.
- **Path Traversal Protection**: Object IDs, test case IDs, and project IDs are validated against strict safe patterns (UUIDs and safe tokens). File paths are normalized and checked to reside strictly within `<projectPath>/objects/` or `<projectPath>/tests/`.
- **Atomic Operations & Rollback**: Writes to `<objectId>.yaml` and `<testCaseId>.yaml` write first to `<id>.yaml.tmp.<timestamp>` followed by an atomic filesystem move (`StandardCopyOption.ATOMIC_MOVE`), preventing half-written or corrupted files on power loss or process kill.
- **Project Isolation**: Projects, objects, and test cases are resolved strictly through registered project IDs (`/api/v1/projects/{projectId}/*`), never from client-supplied directory paths. Data from Project A is strictly isolated from Project B.
- **Name Uniqueness**: Enforces case-insensitive object and test case name uniqueness *per project* (returns `409 Conflict`), while allowing identical names across different projects.
- **Non-Destructive Removal**: Deleting an object or test case removes only its individual YAML file safely, while unregistering a project preserves the entire directory hierarchy on disk.

---

## 6. Documented REST Endpoints (`/api/v1`)

### Project Management

| Method | Endpoint | Description | Status Codes |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/projects` | Creates project directory, `automate.yaml`, and registers it | `201 Created`, `400 Bad Request`, `409 Conflict` |
| `GET` | `/api/v1/projects` | Lists all registered projects in summary format | `200 OK` |
| `GET` | `/api/v1/projects/{id}` | Retrieves full project details & verifies folders | `200 OK`, `404 Not Found` |
| `DELETE` | `/api/v1/projects/{id}` | Unregisters project (preserves files on disk) | `204 No Content`, `404 Not Found` |
| `GET` | `/api/v1/workspace/default-location` | Returns default and allowed workspace paths | `200 OK` |

### Object Repository

| Method | Endpoint | Description | Status Codes |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/projects/{projectId}/objects` | Creates and persists a new web object YAML | `201 Created`, `400 Bad Request`, `409 Conflict`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/objects` | Lists all web objects in project with primary locators | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/objects?category=Auth` | Lists web objects filtered by page/category | `200 OK`, `404 Not Found` |
| `GET` | `/api/v1/projects/{projectId}/objects/{objectId}` | Retrieves full object details including all prioritized locators | `200 OK`, `404 Not Found` |
| `PUT` | `/api/v1/projects/{projectId}/objects/{objectId}` | Updates object metadata and locators atomically | `200 OK`, `400 Bad Request`, `409 Conflict`, `404 Not Found` |
| `DELETE` | `/api/v1/projects/{projectId}/objects/{objectId}` | Deletes object YAML file from project's `objects/` directory | `204 No Content`, `404 Not Found` |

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

---

## 5. Playwright Browser Execution Engine (Stage 4)

### 5.1 Architecture & Lifecycle Management

The execution subsystem provides a clean-room browser execution runner leveraging **Playwright for Java** (`com.microsoft.playwright:playwright:1.48.0`) targeting Chromium:

```
[REST Client / UI]
        │ POST /test-cases/{id}/executions
        ▼
[ExecutionController] ──> [ExecutionService]
                              │
         ┌────────────────────┴────────────────────┐
         │ 1. Pre-execution offline validation     │
         │ 2. Isolated Chromium launch             │
         │ 3. Isolated BrowserContext & Page       │
         │ 4. Step iteration & fallback cascade    │
         │ 5. Guaranteed finally resource cleanup   │
         └────────────────────┬────────────────────┘
                              │
             ┌────────────────┴────────────────┐
             ▼                                 ▼
   [NetworkSafetyValidator]         [PlaywrightLocatorResolver]
   - Scheme verification (http/https)- Multi-locator priority (1..N)
   - SSRF / loopback blocking       - Bounded per-locator timeouts
   - Localhost dev opt-in           - Exact matching & ARIA role parser
                                    - Usability & uniqueness check
```

1. **Centralized Engine Isolation**: Each execution creates an isolated `BrowserContext` and `Page`. Mutable cookies, caches, and storage state are isolated and cleaned up.
2. **Guaranteed Teardown**: Resources (`Page`, `BrowserContext`, `Browser`, `Playwright`) are closed in `finally` blocks, preventing leaked processes or memory on failure or unhandled exceptions.
3. **Execution History**: Managed in-memory via `ConcurrentHashMap<String, Deque<ExecutionResult>>` (newest first, bounded to 50 runs per project). Note: in-memory for Stage 4 MVP; resets on backend restart.
4. **Status Classification**:
   - `RUNNING`: Browser is active and executing steps.
   - `PASSED`: All test steps completed successfully with matching assertions.
   - `FAILED`: An assertion or element locator resolution failed (actionable diagnostic recorded).
   - `ERROR`: Browser launch, network safety, or infrastructure failure.
5. **Execution Progress Tracking & Structured Diagnostics**:
   - `totalSteps`: Retains authoritative total step count from the test case definition throughout all execution lifecycle states (`RUNNING`, `FAILED`, `PASSED`, `ERROR`). Frontend polling uses this authoritative total to display accurate progress (e.g., `4 / 14 Passed`), avoiding misleading `4 / 4` progress when partial results are returned while running.
   - `StepFailureDetails`: Exposes structured error categorization (`LOCATOR_RESOLUTION_FAILED`, `ASSERTION_FAILED`, `TIMEOUT`, `SECURITY`), concise human-readable summaries, ordered `locatorAttempts` table metadata, and collapsible technical diagnostics with copy actions.

### 5.2 Supported Actions & Locator Semantics

| Action Type | Operation & Fallback Behavior |
| :--- | :--- |
| `OPEN_URL` | Validates URL scheme and security destination; navigates with `DOMCONTENTLOADED` wait condition. |
| `CLICK` | Resolves target object across enabled locators in ascending priority order (1..N); verifies element uniqueness; executes click. |
| `SET_TEXT` | Resolves object via priority fallback; fills target input/textarea with configured `text`. |
| `CLEAR_TEXT` | Resolves object; clears input value. |
| `VERIFY_ELEMENT_VISIBLE` | Resolves object; asserts visibility on active page. |
| `VERIFY_TEXT` | Resolves object; asserts inner text contains `expectedText` substring. |
| `VERIFY_TEXT_EQUALS` | Resolves object; compares exact normalized text against `expectedText`. |

### 5.3 Network Safety (SSRF Protection)

- Restricts initial navigation to `http` and `https` protocols.
- Blocks loopback (`127.0.0.1`, `localhost`, `::1`), link-local (`169.254.0.0/16`), and private IP ranges (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`) by default.
- Provides a development/testing opt-in flag: `openautomate.execution.allow-local-navigation=true`.

---

---

## 6. Web Spy / Object Spy Subsystem (Stage 5)

### 6.1 Architectural Trade-Off Analysis: Embedded Iframe vs. Dedicated Headed Browser

When designing the element inspection workflow in a web-based test automation IDE, there are two primary architectures:

| Criteria | Embedded Iframe Approach | Dedicated Headed Chromium Browser (OpenAutomate Chosen Architecture) |
| :--- | :--- | :--- |
| **Cross-Origin & Frame Busting** | Blocked by standard web security (`X-Frame-Options: SAMEORIGIN`, `Content-Security-Policy: frame-ancestors`). Requires fragile proxying and rewriting of all HTML/JS assets. | Immune to framing restrictions; native Chromium browser loads sites directly with standard HTTP/HTTPS headers. |
| **DOM & Browser Fidelity** | Proxied DOM may exhibit broken styles, failing web sockets, blocked third-party cookies, and incorrect layout bounds. | 100% native layout, font rendering, CSS calculations, animations, and JS execution identical to actual test runs. |
| **Playwright Engine Cohesion** | Cannot use Playwright's locator resolver directly against an in-app iframe without bidirectional synchronization layers. | Direct, high-speed execution using Playwright Java APIs against the live `Page` instance. |
| **Element Highlight & Interception** | Requires injecting synthetic overlays inside the React app or rewritten iframes. | Native injected spy agent (`openautomate-spy-agent.js`) renders fixed floating overlays and catches mouse events directly in the page context. |
| **Verdict** | Fragile, complex proxying, broken on modern secure sites. | **Chosen Approach**: Clean, robust, isolated headed Chromium window paired with a reactive web-based Spy Console. |

### 6.2 Inspection Session Lifecycle

```
[User Action: Launch Web Spy]
         │
         ▼
[NetworkSafetyValidator] ──► Fails: 400 Bad Request
         │ Passes
         ▼
[WebSpySessionService.startSession()]
         │
         ├── Launches isolated Playwright Chromium instance
         ├── Creates new BrowserContext (with custom viewport 1280x800)
         ├── Registers Page event listeners (dialogs, crashes, close events)
         ├── Navigates to target URL with DOMCONTENTLOADED wait
         ├── Injects spy agent script (window.__OPENAUTOMATE_SPY__)
         └── Exposes binding (window.__openautomate_on_element_selected)
         │
         ▼
[Inspection Session State: ACTIVE / ELEMENT_SELECTED]
         │
         ├── User hovers over DOM: Injected agent draws emerald highlight & tag badge
         ├── User clicks element: Agent intercepts event, extracts attributes, calls binding
         ├── Backend generates prioritized candidate locators & queries live DOM
         ├── User tests or customizes locators in React console
         ├── User clicks "Save to Object Repository": Persisted atomically to objects/<id>.yaml
         │
         ▼
[User Action: End Session / Browser Close / 15-min Idle Expiration / Shutdown]
         │
         └── Closes Page, Context, and Browser process; clears in-memory session
```

1. **Isolation**: Every inspection session allocates an independent `BrowserContext` and `Page`. Mutable cookies, cache, and DOM states are never shared with test executions or other sessions.
2. **Session Cleanup & Idle Expiration**:
   - Explicit user termination (`DELETE /api/v1/projects/{projectId}/spy/{sessionId}`) closes the browser and frees memory immediately.
   - Browser close detection: If the user closes the Chromium window directly, the session state is marked `CLOSED`.
   - Bounded idle expiration: Scheduled task (`@Scheduled(fixedDelay = 60000)`) purges sessions inactive for more than 15 minutes.
   - Shutdown hook (`@PreDestroy`): Closes all open browser processes during backend shutdown.
3. **Data Privacy Guarantee**:
   - `openautomate-spy-agent.js` and `LocatorCandidateGenerator` strictly omit or mask `password` input values, authorization headers, cookies, and tokens.
   - Passwords and secret values are never collected, logged, or persisted into the Object Repository.

### 6.3 Semantic Locator Candidate Generation & Validation

When an element is selected or recorded, `LocatorCandidateGenerator` inspects its attributes and generates candidate locators prioritized by reliability and element specificity:
1. `TEST_ID`: High-stability unique test attributes (`data-testid`, `data-test`, `data-test-id`, `data-automation-id`, `data-qa`, `data-cy`).
2. `CSS` (`#id`): Unique, stable element ID CSS selector (`#<id>` with CSS character escaping).
3. `XPATH` (`//tag[@id='...']`): Unique, stable element ID XPath expression with safe escaping.
4. `ROLE`: Accessible ARIA roles combined with accessible names (`role[name='...']`).
5. `LABEL`: Text from associated `<label>` elements or `aria-label`.
6. `PLACEHOLDER`: Input `placeholder` attributes.
7. `CSS` attribute: Stable attribute CSS selectors (e.g. `tag[name='...']`).
8. `TEXT`: Exact visible inner text for interactive elements (`<= 80` chars).
9. `ALT_TEXT`: Image/graphic `alt` attributes.
10. `XPATH` attribute: Stable attribute XPath expressions (e.g. `//tag[@name='...']`).
11. Structural `CSS` / `XPATH`: Hierarchical fallbacks with contextual ancestor traversal.

For each candidate, the generator evaluates the expression against the live DOM using Playwright to populate:
- `matchCount`: Exact number of matching elements on the current page.
- `unique`: `true` if and only if `matchCount === 1` and matched element attributes match the captured element metadata.
- `valid`: `true` if the locator syntax is valid and without evaluation errors.

---

## 7. Web Recorder and Record & Playback Architecture (Stage 6)

### 7.1 Objective & Design Principles

The Web Recorder enables test authors to create complete, robust test cases simply by interacting with real web pages in a Chromium browser, mirroring the core workflow of Katalon Studio's Web Recorder.

Key design principles:
1. **Real Browser Events**: No simulated or synthesized event streams; real DOM event listeners intercept user actions in Chromium.
2. **Deterministic Step Coalescing & Field-Entry Lifecycle**: Consecutive keystrokes on an input element are tracked via an active field lifecycle (`element`, `currentValue`, `isSensitive`, `hasCommitted`, `lastReportedValue`). Keystrokes are coalesced into a single logical `SET_TEXT` step. Subsequent typing updates the pending step in-place, while explicit field exits (blur, clicking another field, interactive click, navigation, pause, or stop) flush and finalize the step cleanly. Legitimate repeated actions on the same field later in the recording session produce a distinct new step.
3. **Strict Privacy Enforcement**: Sensitive fields (`type="password"`, autocomplete passwords, names/ids containing `password`, or `data-sensitive="true"`) are never captured, transmitted, or logged. Their text payload is sanitized to an empty string (`""`) both in the client agent and in the backend service, with sentinel verification in automated tests.
4. **Intelligent Object Reuse & Strict Disambiguation**: Interactions with elements are first checked against the session cache and secondly checked against the project's Object Repository (`objects/*.yaml`). An existing object is reused only when its primary stable identifiers (`TEST_ID`, `#id`) match exactly. Objects are never equated solely based on generic roles (e.g. `button[name='Add to cart']`) or common button text, preventing repeated items from hijacking other objects.
5. **Conflict-Free Disambiguated Persistence**: When saving a recording, newly captured objects are checked against existing repository names. If a name conflict exists with different locators, unique disambiguated names (`<name>_1`, `<name>_2`) are assigned. Temporary session IDs are mapped to persisted IDs, and every step's object reference is strictly verified to exist in the repository before the test case YAML is saved, eliminating dangling `MISSING IN REPO` errors.
6. **Sequence Ordering & Filtered Click Capture**: In-browser events carry monotonic sequence counters and millisecond timestamps. Clicks on text fields or labels associated with inputs are filtered out, while interactive clicks trigger an immediate synchronous flush of any pending text before the click event is emitted, guaranteeing deterministic action order.
7. **Full Native Model Compatibility**: Generated steps and objects conform exactly to the Stage 2 Object Repository schema and Stage 3 Test Case schema, and can immediately be executed by the Stage 4 execution engine.

### 7.2 Recording Session Lifecycle

```
[User Action: Launch Web Recorder]
         │
         ▼
[NetworkSafetyValidator] ──► Fails: 400 Bad Request
         │ Passes
         ▼
[WebRecorderSessionService.startSession()]
         │
         ├── Launches isolated Playwright Chromium instance
         ├── Creates new BrowserContext (with custom viewport 1280x800)
         ├── Registers Page event listeners (navigation, close, crash events)
         ├── Exposes binding (window.__openautomate_recorder_event)
         ├── Injects recorder agent script (openautomate-recorder-agent.js)
         └── Navigates to initial target URL (records OPEN_URL step)
         │
         ▼
[Recording Session State: RECORDING / PAUSED / STOPPED]
         │
         ├── User navigates: Browser emits 'framenavigated' -> captures main-frame OPEN_URL
         ├── User clicks interactive element: Flushes pending active field -> captures CLICK step
         ├── User types: Agent tracks activeField, debounces (400ms) -> captures/updates SET_TEXT in-place
         ├── Backend generates semantic locators, reuses repository objects & session signature map
         ├── User can Pause / Resume / Reorder / Edit / Delete steps / Add Assertions
         ├── User clicks "Save as Test Case":
         │     ├── Flushes in-browser input & finalizes pending text steps
         │     ├── Resolves and disambiguates newly captured objects
         │     ├── Atomically persists objects to objects/<id>.yaml via ObjectRepositoryService
         │     ├── Verifies all step targetObjectIds resolve to persisted objects
         │     └── Atomically persists test case to tests/<id>.yaml via TestCaseService
         │
         ▼
[User Action: Discard / Stop / Browser Close / 20-min Idle Expiration / Shutdown]
         │
         └── Closes Page, Context, and Browser process; clears in-memory session
```

### 7.3 Object Resolution & Deduplication Strategy

For every captured element interaction:
1. **Signature Extraction**: Compute a deterministic element signature:
   - Priority 1: `data-testid` / `data-test` / `data-qa` / `data-cy`.
   - Priority 2: `id` attribute.
   - Priority 3: `name` attribute.
   - Priority 4: Generated CSS selector.
   - Priority 5: Generated XPath expression.
2. **Session Cache & Two-Phase Project Repository Lookup**:
   - First check session cache for an identical element signature.
   - Second perform two-phase matching against `objectRepositoryService.getAllObjects(projectId)`:
     - **Phase 1 (Exact Unique Identity)**: High-confidence exact match on `TEST_ID` or `#id` CSS/XPath locators. If found, returns the matched repository object immediately.
     - **Phase 2 (Semantic Candidate Match)**: Evaluates semantic locators (name, placeholder, label, alt, specific CSS/XPath) while enforcing `hasConflictingIdentity`: if an inspected element possesses a different `testId` or `#id` than the repository candidate, reuse is rejected.
     - **Bare Role Locator Protection**: `ROLE` locators without an accessible name (e.g. bare `ROLE: button`) are marked `enabled: false` by `LocatorCandidateGenerator` and are explicitly excluded from repository object matching. An existing repository object with a bare role cannot match unrelated buttons on any page.
3. **Event-Level Deduplication (`eventId`)**: Every client interaction payload generates a unique `eventId` (`evt-<timestamp>-<random>`). The backend session tracks processed IDs in `processedEventIds`, preventing duplicate callback invocations or dual-dispatch across page transitions.
4. **Candidate Generation**: If new, generate candidates across 8 prioritized strategies using `LocatorCandidateGenerator`, validate against the live DOM, and create a new `TestObject` with sanitized naming (`tag_identifier`).
5. **Disambiguated Batch Persistence**: On saving the recording, all newly captured objects are verified against existing repository names, safely disambiguated if necessary, persisted to `<projectPath>/objects/<id>.yaml`, and verified to ensure no dangling references exist before the test case YAML is saved.
6. **Non-Blocking Candidate Generation**: During interactive recording, locator candidates are generated synchronously from inspected DOM attributes (`generateCandidatesFromMetadata`) without dispatching blocking Playwright `count()` queries against navigating or unloading pages, eliminating thread stalls during page transitions.

### 7.4 Navigation Classification, Event Ordering & Deterministic Correlation

The recorder deterministically preserves actual user interaction order across page navigations:
1. **Monotonic Client Sequence Counter**:
   - The browser recorder agent maintains a persistent counter across page navigations using tab `sessionStorage` (with fallback to `window.name`).
   - Every user action (`CLICK`, `TEXT_INPUT`) dispatched to the backend carries a strictly monotonic `clientSequence` and `clientTimestamp`.
2. **Deterministic Step Placement (`insertAndReindexStep`)**:
   - Steps arriving at the backend are inserted based on `(clientSequence, clientTimestamp)`, guaranteeing that actions initiated earlier in the browser (such as clicking a product link on an inventory page) are always placed before actions on subsequent pages (such as Add to cart and Back to products), even if CDP delivery is interleaved.
   - All step sequences in the session are re-indexed `1..N` dynamically.
3. **Explicit Navigation**:
   - Initial session launch to the specified starting URL.
   - User invoking explicit navigation via the recorder toolbar form (`POST /sessions/{sessionId}/navigate`).
   - Marked with `explicitNavigationInProgress = true` or `session.getSteps().isEmpty()`, generating a single dedicated `OPEN_URL` step and clearing interaction correlation pointers.
4. **Interaction-Caused Navigation**:
   - Navigation triggered by clicking links, buttons, form submissions, or OAuth redirects.
   - Correlated using the originating action step (`lastInteractionStep`) within an interaction window (`INTERACTION_NAVIGATION_WINDOW_MS = 10000ms`).
   - The originating user action (e.g., `CLICK Login` or `CLICK Sauce Labs Backpack`) is preserved in the timeline. The destination URL is attached as metadata (`navigatedTo: <url>`) on the interaction step rather than generating a redundant `OPEN_URL` step.
5. **Out-of-Order / Racing CDP Navigation Handling**:
   - Browser navigation (`page.onFrameNavigated`) may arrive over CDP before the asynchronous JavaScript binding for the initiating `CLICK` event resolves.
   - When navigation arrives without an explicit flag or active interaction step, it is buffered into `pendingNavigationUrl`.
   - When the subsequent `CLICK` arrives, it immediately consumes `pendingNavigationUrl`, attaching `navigatedTo` to the click step.
6. **Automatic Redirect Cascades**:
   - Subsequent navigations occurring within `REDIRECT_CHAIN_WINDOW_MS = 1000ms` update the originating step's destination URL without inserting intermediate steps.

### 7.5 Pause Boundary & Guaranteed Event Flush Protocol

Pausing recording is treated as a deterministic event boundary:
1. **Pre-Pause Flush**: Before changing session status to `PAUSED`, the backend invokes in-browser `flushInput()` over CDP to finalize any debounced or un-blurred text inputs and flushes in-flight events.
2. **Atomic State Transition**: Pending text steps are committed and assigned permanent sequence indices. The session status then transitions to `PAUSED`, and the in-browser agent's event listeners are disabled (`__openautomate_recording_enabled = false`).
3. **Paused Interaction Rejection**: Any stray interaction events reaching the backend while in `PAUSED` state are immediately discarded.
4. **Clean Resumption**: Resuming resets interaction correlation timestamps and enables the browser agent without replaying stale pre-pause events.
5. **Stop & Save Guarantees**: `stopRecording()` and `saveTestCase()` execute the same flush guarantee before tearing down browser contexts or serializing test cases to disk.

### 7.7 Dedicated Single-Threaded Session Worker & Pure Read-Only GET Architecture

To decouple browser event dispatch from frontend HTTP polling and guarantee strict thread confinement for Playwright resources, OpenAutomate enforces a dedicated session worker model:

```
[Frontend Polling / User Actions]
       │
       ├── GET /sessions/{id}  ──► WebRecorderSessionService.getSession()
       │                             │ (100% Pure Read-Only Snapshot via session.getStateLock())
       │                             └──► Returns WebRecorderSessionResponse (0 Playwright calls)
       │
       └── POST (pause/resume/navigate/stop/discard)
               │
               ▼
       WebRecorderSessionService
               │ Submits serialized command
               ▼
       [WebRecorderSessionWorker] (Single Thread: "recorder-worker-{sessionId}")
               ├── Owns Playwright, Browser, BrowserContext, Page exclusively
               ├── Bounded periodic heartbeat (250ms fixed-delay pump via page.evaluate)
               │     ├── Flushes completed debounced text inputs from browser agent
               │     └── Pushes pending browser-binding events through Playwright driver
               ├── Serialized command queue (start, pause, resume, navigate, stop, discard)
               │     └── Explicit CompletableFuture timeouts with error propagation
               └── Lifecycle Teardown:
                     ├── Closes Page, Context, Browser, Playwright on worker thread
                     └── Shuts down ScheduledExecutorService cleanly
```

1. **Strict Single-Thread Confinement**:
   - For every active recording session, exactly one authoritative `WebRecorderSessionWorker` is created with a single-thread `ScheduledExecutorService` (`recorder-worker-{sessionId}`).
   - All Playwright operations (browser launch, context creation, page navigation, JavaScript binding callbacks, script injection, pause/resume state toggling, element flushing, and browser/context teardown) execute strictly on this worker thread.
   - Spring Boot Tomcat HTTP request threads never call Playwright APIs directly.

2. **Background Driver Pumping Without Frontend Polling**:
   - Playwright for Java requires method invocations on a connection or page to process and dispatch incoming CDP binding callbacks from the browser runtime.
   - The worker executes a bounded periodic heartbeat (`scheduleWithFixedDelay(250ms)`) running a non-destructive input flush (`page.evaluate("flushInput(false)")`).
   - This pumps the Playwright driver event pipe and commits captured actions (such as completing username input and tabbing to password) in real time even when 0 GET requests are made by the client.

3. **Pure Read-Only `getSession()`**:
   - `WebRecorderSessionService.getSession()` is completely side-effect free and idempotent. It performs no `page.evaluate()`, no input flushing, no Playwright driver pumping, and no state mutations.
   - Thread-safe snapshots are captured using `WebRecorderSessionResponse.fromModel(session)` synchronized on `session.getStateLock()`, guaranteeing consistent step sequences and timing metadata without blocking on slow browser operations.
   - Frontend polling frequency can be changed freely or multiple dashboard tabs can be opened without affecting recording performance or event capture.

4. **Serialized API Commands with Explicit Error Propagation**:
   - Interactive commands (`pause`, `resume`, `navigate`, `stop`, `discard`) are submitted to the session worker as tasks returning `CompletableFuture<T>`.
   - Each command enforces explicit, bounded completion timeouts (e.g., 10s for pause/stop/resume, 20s for navigation, 35s for startup).
   - Any runtime failure inside Playwright (e.g., invalid navigation URL, closed target page) is propagated to the requesting HTTP controller as a typed exception (`400 Bad Request` or `500 Internal Server Error`).

5. **Resource Management & Concurrency Limits**:
   - Session concurrency is capped at `MAX_CONCURRENT_SESSIONS = 5` to prevent host resource exhaustion.
   - Each worker terminates cleanly when stopped or discarded: closing the `Page`, `BrowserContext`, `Browser`, and `Playwright` instances before shutting down its `ScheduledExecutorService`.
   - Spring Boot `@PreDestroy` shutdown hook cleans up all active session workers and browser processes.

---

## 8. Stage 7 — Test Suites & Sequential Suite Execution Architecture

### 8.1 Architectural Goals & Reverse-Engineering Alignment
In Katalon Studio (`reverse-engineering/workflow-evidence.md` §2 Workflow 7), test suites are persisted as XML files (`Test Suites/<SuiteName>.ts`) mapping `TestSuiteEntity` and containing ordered `testCaseLink` elements (`guid`, `testCaseId`, `isRun`).

OpenAutomate adheres to clean-room architectural principles:
- **Unified YAML Persistence**: Suites are stored as versioned, human-readable YAML documents in `<projectPath>/suites/<suiteId>.yaml`, completely mirroring the patterns of Object Repository (`objects/<id>.yaml`) and Test Cases (`tests/<id>.yaml`).
- **Reuse of Stage 4 Engine**: Suite execution invokes the proven Playwright Java execution engine (`ExecutionService.startExecution(..., sync=true)`) sequentially. No secondary browser engine is introduced.
- **Atomic Operations & Security**: Every file write is atomic (temporary file + `ATOMIC_MOVE`), protected by strict regex ID validation (`^[a-zA-Z0-9_-]{1,64}$`) and path-traversal prevention.

### 8.2 Test Suite YAML Model Specification
```yaml
schemaVersion: "1.0"
id: "suite-a1b2c3d4e5f6"
name: "Regression Test Suite"
description: "Core smoke and regression test flow"
tags:
  - "smoke"
  - "regression"
failurePolicy: "STOP_ON_FAILURE" # or "CONTINUE_ON_FAILURE"
browserMode: "SHARED_SESSION"    # or "ISOLATED" (default)
testCases:
  - id: "link-001"
    testCaseId: "tc-login-success"
    order: 1
  - id: "link-002"
    testCaseId: "tc-checkout-flow"
    order: 2
createdAt: "2026-10-20T10:00:00Z"
updatedAt: "2026-10-20T10:15:00Z"
```

### 8.3 Failure Policies
OpenAutomate Stage 7 implements two deterministic suite-level failure policies:
1. **`CONTINUE_ON_FAILURE`**:
   - When an individual test case ends with `FAILED` or `ERROR`, the engine records its execution diagnostics, increments `failedCount`, and proceeds to execute the next test case in the sequence.
   - The overall suite execution status is marked `FAILED` if any test case failed, or `PASSED` if all test cases passed.
2. **`STOP_ON_FAILURE`**:
   - When an individual test case fails or errors, subsequent test cases are immediately skipped and marked with the explicit status `NOT_RUN`.
   - The engine halts browser scheduling, records the `stopReason` explaining the exact failure point, sets overall suite status to `FAILED`, and commits the report.

### 8.4 Configurable Suite Browser Execution Modes & Shared Session Lifecycle
Stage 7 introduces configurable browser-session reuse across sequential test cases:
1. **`ISOLATED` (Default)**:
   - Each test case starts with a fresh, isolated Playwright browser instance, context, and page.
   - Cookies, local storage, and page history are completely isolated between test cases.
   - Browser resources are cleanly closed immediately after each individual test case finishes.
2. **`SHARED_SESSION`**:
   - A single Playwright `Browser`, `BrowserContext`, and `Page` are created once at suite inception and reused across all test cases.
   - Preserves session cookies, local storage, and DOM state across sequential test cases.
   - Ideal for multi-step user journeys (e.g. Test Case 1 logs in, Test Case 2 manipulates the cart, Test Case 3 performs checkout).
   - Test Case compatibility: If a test case begins with an explicit `OPEN_URL`, Playwright navigates to the destination while preserving cookies. If a test case omits `OPEN_URL`, it continues directly on the active DOM page established by preceding test cases.
   - Guaranteed Teardown: `SharedBrowserSession` implements thread-safe idempotent closure (`close()`). An outer `try ... finally` block in `SuiteExecutionService.runSequentialSuite` guarantees browser processes are closed when the suite completes, errors, stops under `STOP_ON_FAILURE`, or is cancelled.
   - Concurrency Isolation: Each suite execution creates an independent `SharedBrowserSession`. Multiple concurrent suite runs never share browser instances or contexts.

```text
  [HTTP Client]
        │ POST /api/v1/projects/{projectId}/suites/{suiteId}/execute
        ▼
  [TestSuiteController]
        │
        ▼
  [SuiteExecutionService]
        ├── 1. Validate Suite Definition (Offline Structural & Reference Check)
        ├── 2. Prevent Concurrent Runs (activeSuiteExecutions locks "projectId:suiteId")
        ├── 3. Immutable Snapshot of Test Case Order & Resolved Browser Mode
        ├── 4. Submit to Cached Thread Pool (Non-blocking HTTP 202 Accepted)
        │
        ▼
  [Sequential Worker Loop]
        ├── If SHARED_SESSION:
        │     └── Initialize ExecutionService.createSharedBrowserSession(request)
        ├── try:
        │     └── Loop over snapshotted TestSuiteTestCaseLink in order:
        │           ├── Update live progress: currentTestCaseIndex, currentTestCaseName
        │           ├── If SHARED_SESSION:
        │           │     Invoke ExecutionService.executeWithSession(projectId, tcId, req, sharedSession)
        │           │   Else (ISOLATED):
        │           │     Invoke ExecutionService.startExecution(projectId, tcId, req, sync=true)
        │           ├── Check terminal state (PASSED, FAILED, ERROR)
        │           └── Apply Failure Policy (CONTINUE_ON_FAILURE vs STOP_ON_FAILURE)
        └── finally:
              ├── If SHARED_SESSION: sharedSession.close() (guaranteed teardown)
              ├── Compute aggregate metrics: passedCount, failedCount, notRunCount, durationMs
              ├── Save execution report to disk: <projectPath>/reports/suites/<executionId>.yaml
              └── Release activeSuiteExecutions concurrency lock
```

### 8.5 Suite Execution Report Persistence & Restart Resilience
Suite executions are saved to `<projectPath>/reports/suites/<suiteExecutionId>.yaml` using atomic writes.
- Survives application restarts and crashes.
- Bounded to the latest 50 executions per project.
- Stores individual `executionId`s for each test case run, allowing users to drill down directly into the existing Stage 4/6 step-level diagnostic viewer.

### 8.6 REST API Specification
- `POST   /api/v1/projects/{projectId}/suites`: Create test suite (`201 Created`)
- `GET    /api/v1/projects/{projectId}/suites`: List all test suites for project (`200 OK`)
- `GET    /api/v1/projects/{projectId}/suites/{suiteId}`: Get suite details (`200 OK`)
- `PUT    /api/v1/projects/{projectId}/suites/{suiteId}`: Update suite details and test cases (`200 OK`)
- `DELETE /api/v1/projects/{projectId}/suites/{suiteId}`: Delete suite safely without affecting test cases (`204 No Content`)
- `POST   /api/v1/projects/{projectId}/suites/{suiteId}/duplicate`: Duplicate suite with unique ID and name (`201 Created`)
- `PUT    /api/v1/projects/{projectId}/suites/{suiteId}/reorder`: Explicitly reorder test cases (`200 OK`)
- `POST   /api/v1/projects/{projectId}/suites/{suiteId}/validate`: Pure offline validation of suite and referenced test cases (`200 OK`)
- `POST   /api/v1/projects/{projectId}/suites/{suiteId}/execute`: Asynchronously launch sequential execution (`202 Accepted`)
- `GET    /api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}`: Get execution progress and results (`200 OK`)
- `GET    /api/v1/projects/{projectId}/suites/{suiteId}/executions`: List execution history for a suite (`200 OK`)
- `GET    /api/v1/projects/{projectId}/suite-executions`: List all suite execution history for the project (`200 OK`)

---

---

## 9. Stage 8 — Persistent Execution Evidence, Screenshots, Playwright Traces & Reports

### 9.1 Durable Individual Execution Reports
Prior to Stage 8, individual test execution results were maintained exclusively in an in-memory ring buffer (bounded to 200 runs). Stage 8 establishes durable filesystem-backed persistence:
- **Storage Location**: `<projectPath>/reports/executions/<executionId>/`
  - `report.yaml`: Primary authoritative structured execution snapshot (YAML).
  - `report.json`: Sanitized, standalone JSON execution export.
  - `report.html`: Standalone, self-contained HTML execution report with embedded CSS.
  - `screenshots/`: Execution screenshot PNG files.
  - `traces/`: Playwright trace archives (`trace.zip`).
- **Restart Resilience**: On backend startup or reboot, `ExecutionReportFilesystemService` scans `<projectPath>/reports/executions/` and dynamically repopulates execution history into memory, ensuring zero data loss across application restarts.
- **Atomic Persistence**: Reports are serialized into `.tmp` sibling files and atomically committed via `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)`.

### 9.2 Artifact Storage Abstraction & Security Defense
OpenAutomate decouples browser execution services from physical filesystem operations via the `ArtifactStorageService` interface:
```java
public interface ArtifactStorageService {
    ScreenshotArtifact storeScreenshot(String projectId, String executionId, int stepIndex, ScreenshotPhase phase, byte[] pngBytes);
    TraceArtifact storeTrace(String projectId, String executionId, Path sourceTraceFile);
    byte[] loadScreenshot(String projectId, String executionId, String filename);
    byte[] loadTrace(String projectId, String executionId, String filename);
    void discardTrace(String projectId, String executionId, String filename);
    List<ScreenshotArtifact> listScreenshots(String projectId, String executionId);
    TraceArtifact getTrace(String projectId, String executionId);
}
```
**Security & Path-Traversal Defense**:
- **Identifier Validation**: Project IDs, execution IDs, suite IDs, and artifact filenames are strictly validated against `^[a-zA-Z0-9_-]{1,64}$` and `^[a-zA-Z0-9_.-]{1,128}$`. Any string containing `..`, `/`, `\`, or null bytes is immediately rejected with an `IllegalArgumentException`.
- **Path Normalization**: All file resolutions use `baseDir.resolve(safeName).normalize()` followed by `startsWith(baseDir)` boundary verification before any I/O occurs.
- **Secret Redaction**: Passwords, auth tokens, and sensitive inputs (`type="password"`, `password`, `token`, `secret`) are sanitized to `[PROTECTED]` in HTML reports, JSON exports, and failure diagnostics.

### 9.3 Screenshot Capture Lifecycle
Screenshots are captured using the active Playwright `Page` instance without spawning auxiliary browsers:
- **Modes Supported**:
  - `captureScreenshotsOnFailure`: Enabled by default (`true`). Automatically captured during step failure or timeout before page teardown.
  - `captureScreenshotsBeforeStep`: Optional per-step capture before action dispatch.
  - `captureScreenshotsAfterStep`: Optional per-step capture after action completion.
  - `captureFullPageScreenshots`: Configurable full-page scrolling capture.
- **Fault-Tolerant Capture**: If screenshot capture fails (e.g. browser context closed unexpectedly or headless renderer crash), the error is logged as a diagnostic warning on the step result without masking or overwriting the original assertion or interaction error.
- **Step Association**: Each captured screenshot records `stepIndex`, `phase` (`FAILURE`, `BEFORE_STEP`, `AFTER_STEP`), timestamp, and relative storage key.

### 9.4 Playwright Tracing & Shared-Session Chunk Boundaries
Tracing is integrated directly into Playwright Java's `BrowserContext.tracing()` API:
- **Recording Modes**:
  - `OFF`: Tracing disabled.
  - `ON_FAILURE` (Default): Tracing active; discarded on pass, exported to `trace.zip` on failure.
  - `ALL`: Trace exported on both pass and failure.
- **Isolated Execution Boundary**: For standalone test runs and `ISOLATED` suites, `tracing().start(new Tracing.StartOptions().setScreenshots(true).setSnapshots(true).setSources(true))` starts before the initial step and `tracing().stop(new Tracing.StopOptions().setPath(tempTrace))` stops on finalization.
- **Shared-Session Boundary (`SHARED_SESSION`)**:
  In Stage 7 sequential suites with shared browser sessions, calling `tracing().stop()` would destroy the tracing context on the persistent browser session. OpenAutomate solves this using Playwright Java's native **chunked tracing**:
  ```java
  // At test case boundary in shared session:
  context.tracing().startChunk(new Tracing.StartChunkOptions().setTitle(testCaseName));
  ...
  // At test case completion:
  context.tracing().stopChunk(new Tracing.StopChunkOptions().setPath(tempTrace));
  ```
  This preserves cookies, local storage, DOM state, and the active session for subsequent test cases while generating discrete, self-contained per-test-case `trace.zip` archives.
- **Trace Inspection**: Inspect traces directly inside OpenAutomate using the embedded Playwright Trace Viewer (`View Trace`), or offline via `npx playwright show-trace trace.zip`.

### 9.5 Downloadable Report Formats
- **JSON Export (`report.json`)**:
  Stable JSON schema containing execution metadata, timing, counts, ordered step results with locator cascade diagnostics, and artifact references.
- **Standalone HTML Report (`report.html`)**:
  Self-contained HTML5 report with embedded responsive dark theme CSS. Contains summary metric cards, execution details, interactive step table, locator cascade breakdown, and sanitized failure diagnostics. Works offline without external CDN dependencies. All dynamic user strings are strictly escaped using OWASP-compliant HTML escaping to prevent XSS vulnerabilities.

### 9.6 REST API Specification
- `GET /api/v1/projects/{projectId}/executions`: List persisted execution history (`200 OK`)
- `GET /api/v1/projects/{projectId}/executions/{executionId}`: Get execution details with artifact metadata (`200 OK`)
- `GET /api/v1/projects/{projectId}/executions/{executionId}/report.json`: Download JSON execution report (`200 OK`, `application/json`)
- `GET /api/v1/projects/{projectId}/executions/{executionId}/report.html`: Download standalone HTML execution report (`200 OK`, `text/html;charset=UTF-8`)
- `GET /api/v1/projects/{projectId}/executions/{executionId}/artifacts/screenshots/{filename}` and `GET /api/v1/projects/{projectId}/executions/{executionId}/screenshots/{filename}`: Download PNG screenshot (`200 OK`, `image/png`, compatible with standalone HTML relative asset links)
- `GET /api/v1/projects/{projectId}/executions/{executionId}/artifacts/traces/{filename}` and `GET /api/v1/projects/{projectId}/executions/{executionId}/traces/{filename}`: Download Playwright trace archive (`200 OK`, `application/zip`)
- `GET /api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}/report.json`: Download suite JSON report (`200 OK`, `application/json`)
- `GET /api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}/report.html`: Download suite HTML report (`200 OK`, `text/html;charset=UTF-8`)

### 9.7 Containerized Deployments & Persistent Volumes
When deploying OpenAutomate in containerized environments (Docker, Kubernetes):
> [!IMPORTANT]
> The OpenAutomate workspace directory (`~/openautomate-workspace` or configured `openautomate.storage.workspace-root`) and project registry directory (`~/.openautomate/` or `openautomate.storage.base-dir`) MUST be mounted to persistent storage volumes (e.g. Kubernetes PVC or Docker named volume). Ephemeral container filesystems do NOT survive container restarts or replacements.

### 9.8 Future Target Architecture Roadmap
The long-term enterprise target architecture for OpenAutomate separates concerns across three tiers:
1. **Definitions in Git**: Test definitions (`tests/*.yaml`), Object Repositories (`objects/*.yaml`), and Suites (`suites/*.yaml`) will sync with version-controlled Git repositories (GitHub/GitLab/Bitbucket), supporting team branching and PR-based review workflows.
2. **Operational Data in PostgreSQL**: Execution histories, step results, run statistics, schedules, users, teams, and RBAC policies will migrate from local filesystem caches to PostgreSQL.
3. **Artifact Storage in S3 / MinIO**: The `ArtifactStorageService` abstraction is engineered to enable drop-in S3-compatible cloud storage drivers without altering the Playwright execution engine.

### 9.9 Stage 8.1 — Execution Settings UI, Trace Controls & Debugging Usability

Stage 8.1 introduces granular user configuration for screenshot capture and Playwright tracing, durable recording of effective settings in execution reports, and improved trace debugging usability:

#### 1. Execution Settings Configuration & Defaults
Execution settings can be configured via the dedicated **Execution Settings** modal accessible from the Test Case List, Test Case Editor, Test Suite List, and Recorder Playback toolbar:
- **Screenshot Settings**:
  - `captureScreenshotsOnFailure` (Default: `true` / alias `screenshotOnFailure`): Automatically captures a DOM snapshot when any step fails or times out.
  - `captureScreenshotsBeforeStep` (Default: `false` / alias `screenshotBeforeStep`): Captures a DOM snapshot immediately prior to step action dispatch.
  - `captureScreenshotsAfterStep` (Default: `false` / alias `screenshotAfterStep`): Captures a DOM snapshot immediately following step action completion.
  - `captureFullPageScreenshots` (Default: `false` / alias `fullPageScreenshot`): Captures the full scrollable page DOM height rather than clipping to the browser viewport.
- **Playwright Tracing Modes (`TraceRecordingMode`)**:
  - `ON_FAILURE` (Default): Captures trace events in memory during execution. If the test passes, the temporary trace chunk is discarded. If any step fails, the trace archive is retained and persisted as `trace.zip`.
  - `ALL`: Records and retains `trace.zip` unconditionally for both passing and failing runs.
  - `OFF`: Completely disables Playwright tracing for maximum execution throughput.

#### 2. Propagation Across All Execution Paths
Configured settings are passed in the execution request payload and propagated consistently across:
1. **Individual Test Execution** (`POST /api/v1/projects/{projectId}/tests/{testCaseId}/execute`): Passed via `ExecutionRequest`.
2. **Suite Sequential Execution** (`POST /api/v1/projects/{projectId}/suites/{suiteId}/execute`): Passed via `StartSuiteExecutionRequest` and propagated down to each individual test case executed in the suite.
3. **Shared Session Suites (`SHARED_SESSION`)**: In shared-browser suites, chunked tracing boundaries (`tracing().startChunk()` / `tracing().stopChunk()`) honor the selected trace recording mode per test case while preserving browser context and cookies.
4. **Recorder Playback**: Replaying recorded test cases passes the active execution settings.
5. **Re-Run Behavior**: When re-running a test or suite from the execution modal, the backend snapshot's effective settings are reused, ensuring deterministic replayability.

#### 3. Client-Side Preferences Persistence
User settings are persisted in browser `localStorage` (`openautomate_execution_settings_v1`, with legacy fallback to `openautomate_execution_settings`):
- Persisted across modal openings and page refreshes.
- Validated with strict type-guards on load; corrupted or partial data safely falls back to defaults without breaking the UI.
- No sensitive credentials, tokens, or cookies are ever stored in local settings.

#### 4. Durable Effective Settings in Execution Reports
- Every `ExecutionResult` and `SuiteExecutionResult` captures the effective settings used for that specific run: `screenshotOnFailure`, `screenshotBeforeStep`, `screenshotAfterStep`, `fullPageScreenshot`, and `traceMode`.
- Persisted durably in `report.yaml`, `report.json`, and rendered in standalone `report.html` overview grids.
- **Backward Compatibility**: Historical reports created prior to Stage 8.1 deserialize cleanly. Missing settings are gracefully presented as "Not Recorded (Legacy Run)" without falsely claiming historical values.

#### 5. Playwright Trace Usability & Debugging Guidance
Users downloading Playwright trace archives (`trace.zip`) previously encountered confusion when viewing raw internal files (`trace.trace`, `trace.network`, `resources/`). Stage 8.1 improves usability:
- **Trace Archive Preservation**: `.zip` download action remains available for offline analysis.
- **Trace Instructions Panel & Quick Command**: Provides a copyable CLI command:
  ```bash
  npx playwright show-trace /path/to/trace.zip
  ```
  with an inline copy button and note that Node.js (`npx`) is required for the local viewer even though OpenAutomate executes via Playwright for Java.
- **Educational Context**: Explains that the archive contains serialized DOM snapshots, locator evaluation trees, action timelines, and network activity.
- **Official Documentation Link**: Directs users to the authoritative Playwright Trace Viewer documentation (`https://playwright.dev/docs/trace-viewer`).
- **Availability State Badges**: Accurately reflects trace status: `RECORDED` (with archive size), `DISCARDED` (passed in `ON_FAILURE` mode), `DISABLED` (tracing switched off), or `FAILED` (with diagnostic capture error). Download button is hidden when no archive exists.

### 9.10 Stage 8.2 — Fully Embedded Playwright Trace Viewer

Stage 8.2 completes the in-app trace inspection experience by serving the official Playwright Trace Viewer directly within OpenAutomate:

#### 1. Official Viewer Distribution & Version Pinning
- **Distribution Source**: Extracted directly from `com.microsoft.playwright:driver-bundle:1.48.0` (`driver/*/package/lib/vite/traceViewer`).
- **Pinned Version**: **Playwright Trace Viewer v1.48.0**. Byte-for-byte identical to the internal trace engine used by OpenAutomate's Playwright Java backend.
- **Components Included**:
  - `index.html` & `embedded.html`: Primary viewer entry points.
  - `sw.bundle.js`: Official Playwright Service Worker handling zip decompression (`ZipReader`), `.trace` event deserialization, snapshot interception, and asset resolution (`/snapshotInfo/`, `/snapshot/`, `/sha1/`).
  - Production JavaScript chunks, style bundles, icons (`playwright-logo.svg`), and web font assets (`codicon.DCmgc-ay.ttf`).

#### 2. Asset Serving Strategy (Development & Production)
- **Frontend (Vite)**: Assets reside in `frontend/public/trace-viewer/`. Served directly by Vite during development at `/trace-viewer/index.html` and bundled verbatim to `frontend/dist/trace-viewer/` during `npm run build`.
- **Backend (Spring Boot)**: Assets reside in `backend/src/main/resources/static/trace-viewer/`. Spring Boot serves them directly at `/trace-viewer/**` with automatic MIME-type detection and CORS allowances configured in `WebConfig`.
- **Service Worker Scope**: The Service Worker registers at `/trace-viewer/sw.bundle.js` with scope `/trace-viewer/`, strictly encapsulating trace interceptors without interfering with the parent React application.

#### 3. Secure Trace Loading Architecture
- **Validated Storage Abstraction**: Traces are loaded through `ArtifactStorageService.loadExecutionArtifact` using validated storage keys (`traces/trace.zip`), never raw or client-supplied server paths.
- **Security Boundary Verification**:
  - `validateId`: Validates project and execution identifiers against strict alphanumeric/hyphen patterns.
  - `validateFilename`: Enforces filename safety and explicitly rejects directory traversal attempts (`..`, `/`, `\`).
  - Project and execution boundaries ensure cross-project trace exfiltration attempts return 404/400.
- **Trace Resource Endpoint**:
  - `GET /api/v1/projects/{projectId}/executions/{executionId}/artifacts/traces/{filename}` (and alias `/traces/{filename}`): Returns `200 OK`, `Content-Type: application/zip`, `Content-Disposition: attachment; filename="trace.zip"`.
- **Query Resolution**: The viewer is invoked with the validated absolute HTTP trace URL:
  `/trace-viewer/index.html?trace=${encodeURIComponent(traceUrl)}`.
  Because the request is same-origin, no CORS or cross-origin restrictions occur.

#### 4. In-App User Experience & Suite Support
- **Dedicated "View Trace" Action**: Displayed next to `Trace (.zip)` in `ExecutionResultsModal` whenever a trace is `RECORDED`.
- **Full-Screen Trace Viewer Modal (`TraceViewerModal`)**:
  - Full-screen or large viewing area with test case name and execution ID.
  - Action timeline with frame filmstrip and timing markers (0.0s to duration).
  - Actions panel detailing every Playwright operation (`newPage`, `navigate`, `waitFor`, `fill`, `click`, etc.).
  - Visual DOM snapshot view with Before/Action/After state tabs.
  - Diagnostic tabs: Locator, Call, Log, Errors, Console, Network, and Source.
  - Download ZIP shortcut and "New Tab" button to open in a dedicated browser window.
  - Escape key and Close button cleanly close the viewer and restore user context without page reload.
- **Suite Execution Support**: In `SuiteExecutionModal`, each test case item includes a direct **View Trace** button when that test case recorded a trace. The viewer opens only the selected test case's own trace archive.

#### 5. Stage 8.2.1 — Trace Viewer UI Cleanup & Download ZIP Fix
- **Single Canonical "View Trace" Button**: Removed duplicate button from Playwright Tracing sub-card. Exactly one application-level "View Trace" button is maintained in the top-level `Execution Evidence & Reports` action row.
- **Obsolete Instruction Panel Removal**: Removed `$ npx playwright show-trace` command banner and collapsible instructions panel in favor of the embedded viewer.
- **Download ZIP Reliability**: Fixed embedded Trace Viewer wrapper download behavior to ensure canonical `.zip` file extension and proper RFC-compliant `Content-Disposition: attachment; filename="trace.zip"` HTTP headers, preventing headless Chrome/browser download renaming to random UUIDs. Both the modal's `Trace (.zip)` action and the embedded viewer's `Download ZIP` action consistently yield valid, uncorrupted Playwright trace ZIP archives.

#### 6. Compatibility & Known Limitations
- **Format Compatibility**: Fully compatible with all traces recorded under `ON_FAILURE` and `ALL` modes, including chunked traces from `SHARED_SESSION` suites.
- **Discarded / Disabled Traces**: If trace recording was `OFF` or discarded on successful runs (`ON_FAILURE`), the UI displays an informative status explanation instead of a broken button.

### 9.11 External Playwright Trace Import & Library Viewer

OpenAutomate enables users to import external Playwright trace archives (`.zip`) produced by external CI/CD pipelines, CLI runs, or local test suites, and inspect them directly inside OpenAutomate using the existing embedded Playwright Trace Viewer.

#### 1. End-to-End Workflow
1. User navigates to **Trace Viewer** in the left sidebar navigation (`/workspace/:id?tab=traces`).
2. User drags and drops or browses for a Playwright trace archive (`.zip` up to 150 MB).
3. The backend validates archive integrity, rejects zip bombs/path traversals, extracts metadata (browser name, browser version, action count, duration), and streams to managed storage.
4. SHA-256 deduplication detects identical trace uploads within the project, avoiding duplicate physical files.
5. Imported trace appears in the sortable, searchable trace library with "External Import" provenance badge.
6. User clicks **Open Trace**, which seamlessly reuses the existing `TraceViewerModal` to load the archive into the embedded Playwright Trace Viewer v1.48.0 iframe.
7. User can download the original archive, rename the display title, or safely delete the trace and its managed storage artifacts.

#### 2. Archive Security & Validation Safeguards
Untrusted upload archives are validated under strict defensive policies before persistence:
- **Archive Format**: Strictly `.zip` archives.
- **Upload Limit**: Maximum 150 MB compressed archive size.
- **Decompression Limit**: Maximum 600 MB total uncompressed size (preventing zip bombs).
- **Entry Limits**: Maximum 15,000 zip entries; maximum 100 MB per individual entry.
- **Path Traversal Defense**: Rejects any entry containing `..`, `/`, `\`, or absolute paths.
- **Playwright Trace Signature**: Requires presence of essential Playwright trace events (`.trace` or `.network` entries, e.g. `trace.trace`, `trace.network`, `test.trace`).

#### 3. Database Persistence (`V9__imported_playwright_traces.sql`)
Operational metadata is persisted in the PostgreSQL `imported_traces` table via forward-only migration:
- `id` (VARCHAR(64), Primary Key)
- `project_id` (VARCHAR(64), Foreign Key to `projects`)
- `name` (VARCHAR(255), user-friendly display name)
- `original_filename` (VARCHAR(255), original filename for safe download headers)
- `storage_path` (VARCHAR(512), managed relative storage key)
- `size_bytes` (BIGINT)
- `sha256_hash` (VARCHAR(64), indexed for duplicate detection)
- `validation_status` (VARCHAR(32), e.g. `READY`, `FAILED`)
- `browser_name`, `browser_version`, `trace_duration_ms`, `metadata` (JSONB)
- `created_at`, `updated_at`, `created_by_user_id`, `updated_by_user_id`

#### 4. REST API Endpoints
- `POST /api/v1/projects/{projectId}/traces/imported`: Ingest multipart trace archive.
- `GET /api/v1/projects/{projectId}/traces/imported`: List all imported traces for project (ordered by creation date desc).
- `GET /api/v1/projects/{projectId}/traces/imported/{traceId}`: Retrieve trace metadata.
- `PUT /api/v1/projects/{projectId}/traces/imported/{traceId}/rename`: Rename display name without touching physical archive.
- `GET /api/v1/projects/{projectId}/traces/imported/{traceId}/content`: Stream trace archive (default `inline` for viewer, `?download=true` for browser download attachment).
- `DELETE /api/v1/projects/{projectId}/traces/imported/{traceId}`: Permanently delete trace metadata and managed storage artifact.

---

## 10. Stage 8B — PostgreSQL Foundation & Operational Persistence

### Overview & Clean-Start Decision
OpenAutomate Stage 8B establishes PostgreSQL as the authoritative, transactional persistence engine for operational data. As decided in Stage 8A, OpenAutomate is a pre-production platform, and previous development data is disposable. Stage 8B implements a clean-start architecture with:
- **Zero Legacy Data Migration**: No historical flat-file YAML/JSON import tools or migration ledgers.
- **Zero Dual-Write Persistence**: All operational state writes directly to PostgreSQL.
- **Zero Read Fallbacks**: History queries and operational records resolve strictly against PostgreSQL.

### Database Schema & Flyway Versioning
The database schema is initialized and maintained via versioned Flyway migrations (`db/migration/V1__init_schema.sql`).

```
                    ┌───────────────────────────┐
                    │          PROJECTS         │
                    │  (id, name, path, type)   │
                    └─────────────┬─────────────┘
                                  │ 1:N
        ┌─────────────────────────┴─────────────────────────┐
        ▼                                                   ▼
┌──────────────────────────────┐              ┌──────────────────────────────┐
│          EXECUTIONS          │              │       SUITE_EXECUTIONS       │
│ (id, test_case_id, status)   │              │ (id, suite_id, status, etc.) │
└──────────────┬───────────────┘              └──────────────┬───────────────┘
               │ 1:N                                         │ 1:N
       ┌───────┴───────┐                                     ▼
       ▼               ▼                        ┌──────────────────────────────┐
┌──────────────┐ ┌─────────────┐                │ SUITE_TEST_CASE_EXECUTIONS   │
│ STEP_RESULTS │ │  ARTIFACTS  │                │(id, suite_exec_id, order,..) │
└──────┬───────┘ └─────────────┘                └──────────────────────────────┘
       │ 1:N
       ▼
┌──────────────┐
│   LOCATOR    │
│   ATTEMPTS   │
└──────────────┘
```

#### Core Database Tables:
1. `projects`: Centrally registered projects with unique names and validated workspace paths.
2. `executions`: Individual test case execution runs, durations, statuses (`PASSED`, `FAILED`, `ERROR`, `RUNNING`), effective execution settings (`screenshot_on_failure`, `trace_mode`), and error summaries.
3. `step_execution_results`: Ordered step execution results, action types, matched locator strategies, and step durations.
4. `step_locator_attempts`: Smart locator evaluation cascade attempts with priorities, locator values, and resolution diagnostics.
5. `suite_executions`: Sequential test suite execution records, failure policies (`CONTINUE_ON_FAILURE`, `STOP_ON_FAILURE`), browser modes, and pass/fail counts.
6. `suite_test_case_executions`: Association records linking suite runs to individual test executions with execution ordering and status summaries.
7. `execution_artifacts`: Metadata ledger for screenshots, trace archives (`trace.zip`), and reports, storing MIME types, sizes, SHA-256 hashes, and storage keys.

### Local Development Setup & Database Reset
- **Default Database**: `openautomate` on `localhost:5432` (`postgres:postgres`).
- **Test Database**: `openautomate_test` on `localhost:5432`.
- **Environment Variables**:
  - `SPRING_DATASOURCE_URL`: JDBC URL (e.g., `jdbc:postgresql://localhost:5432/openautomate`)
  - `SPRING_DATASOURCE_USERNAME`: PostgreSQL user
  - `SPRING_DATASOURCE_PASSWORD`: PostgreSQL password
  - `OPENAUTOMATE_ARTIFACTS_DIR`: Persistent directory for binary execution artifacts (`~/.openautomate/artifacts`).
- **Safe Reset Command**:
  ```bash
  dropdb -U postgres openautomate && createdb -U postgres openautomate
  dropdb -U postgres openautomate_test && createdb -U postgres openautomate_test
  ```
  Flyway automatically creates the full schema on the next application startup.

---

## 11. Stage 8C — Git-Backed YAML Definitions & JGit Integration

### 11.1 Architecture & Embedded Engine
OpenAutomate Stage 8C introduces version-controlled, Git-backed storage for all project declarative definitions (`automate.yaml`, `objects/*.yaml`, `tests/*.yaml`, `suites/*.yaml`).
- **Driverless Embedded Engine**: OpenAutomate uses Eclipse JGit (`6.9.0.202403050737-r`) embedded directly in the Spring Boot JVM. There is zero dependency on the host operating system's `git` executable, ensuring identical cross-platform behavior across developer workstations, Docker containers, and CI/CD pipelines.
- **Repository Lifecycle & Initialization**:
  - Every project directory managed by OpenAutomate contains an embedded Git repository at `<projectPath>/.git`.
  - The default branch is established as `main`.
  - A standard `.gitignore` is created and committed automatically during project initialization, excluding runtime artifacts and reports:
    ```gitignore
    reports/
    artifacts/
    .openautomate/
    *.log
    *.tmp
    ```
  - **Ownership-Tracking Clean Rollback Guarantee**: If project directory creation fails or Git initialization fails during project creation:
    - Pre-existing target directories are rejected upfront with `ProjectConflictException` (`409 Conflict`) before modifying any path.
    - If the project directory was newly created by the current operation (`directoryCreatedByUs == true`), it is cleanly rolled back on failure.
    - Pre-existing user directories and external files are never deleted or modified.

### 11.2 Operation-Based Automatic Commits & Logical Operation Coordination
Rather than generating fragmented commits per individual file write, OpenAutomate coordinates changes at the **logical operation** level via `ProjectChangeService`:
- **Single Commit per Logical Operation**: High-level operations that touch multiple definition files—such as saving a Web Recorder session (which persists multiple newly recorded objects and generates the recorded test case) or duplicating a test case—produce exactly **one cohesive Git commit** representing the user's completed action:
  - Example: `Record session: SauceDemo Purchase (6 objects, 9 steps)`
  - Example: `Duplicate test case: Valid Login Test -> Valid Login Test (Copy)`
  - Example: `Update test case: Valid Login Test`
- **Session-Based Operation Coordination (`ProjectChangeService`)**:
  - The service utilizes thread-local `ChangeSession` contexts to manage active operations.
  - When an outer operation begins (`projectChangeService.executeChange(projectPath, "Record session...", ...)`) an active session is bound to the calling thread.
  - Nested internal mutations (e.g., individual calls to `ObjectRepositoryFilesystemService.saveObject` and `TestCaseFilesystemService.saveTestCase`) automatically detect and join the outer session without creating redundant intermediate commits.
  - If a single-file operation is performed directly without an outer wrapper, it executes as its own standalone single-commit operation.
- **No-Op Change Suppression**:
  - When an operation does not result in any actual content modifications across the tracked definition files (e.g., saving identical YAML), `ProjectChangeService` evaluates `git.status()` against session paths and cleanly suppresses the creation of empty, meaningless commits.

### 11.3 Project-Scoped Concurrency, Precise Staging & Isolated Rollback
To eliminate race conditions, prevent dirty commits, and ensure rock-solid data integrity:
- **Project-Scoped Lock**: Fine-grained per-project locks (`ConcurrentHashMap<String, ReentrantLock> projectLocks`) ensure that all operations targeting the same project workspace are strictly serialized, while independent projects execute concurrently with zero contention.
- **Optimistic Concurrency Control (`If-Match`)**:
  - The mutation pipeline validates the client-supplied `If-Match` header against the project's current Git HEAD commit SHA before touching disk.
  - If stale, the request is rejected immediately with `OptimisticLockingConflictException` (HTTP 409) with zero disk alteration.
- **Precise Staging Scoping**:
  - Unlike naive `git add -A` or staging the whole working directory, `ProjectChangeService` tracks the exact relative paths added, modified, or deleted within the active session (`modifiedRelativePaths`, `deletedRelativePaths`).
  - Only paths modified or deleted during that specific operation are staged (`git.add().addFilepattern(path)` or `git.rm().addFilepattern(path)`).
  - Any unrelated, pre-existing dirty files in the developer's working directory remain uncommitted and untouched.
- **Isolated Failure Rollback**:
  - Before writing or deleting any file on disk, `ProjectChangeService` captures an in-memory backup of the original bytes (or notes that the file is newly created).
  - If an error or exception occurs mid-operation (e.g., disk full, malformed schema, or unhandled failure), the rollback routine:
    1. Restores modified files to their original backed-up bytes.
    2. Deletes any files that were newly created during the session.
    3. Unstages only the session's paths using `git.reset().addPath(relativePath)`.
  - The working tree is safely restored to its exact pre-operation state without wiping unrelated user modifications.

### 11.4 Optimistic Concurrency Control (ETag & If-Match)
To prevent dirty writes and lost updates in multi-client or multi-tab environments, OpenAutomate enforces HTTP standard optimistic concurrency:
- **ETag Header**: All definition read and write endpoints (`GET`, `PUT`, `POST`) expose an `ETag` header containing the project's current Git HEAD commit SHA (e.g., `ETag: "714cb69ea10797568dacf3069802c5f0cd86743e"`).
- **If-Match Verification**: Clients supply the `If-Match` header on mutating requests (`PUT`, `DELETE`). If omitted, requests are permitted for backward compatibility. If supplied, the header must match the project's current Git HEAD commit SHA.
- **Conservative Project-Level Concurrency**: Because OpenAutomate definitions form an interdependent graph (suites reference test cases; test cases reference objects), the project-wide HEAD SHA acts as the version vector. An update to any definition safely invalidates concurrent stale mutations across the project.

### 11.5 Immutable-Revision Execution Engine
Prior to Stage 8C, executions loaded definitions directly from the mutable working tree on disk. If a user edited an object locator or test step while an execution was running, the test run could observe tearing or mutated state.

Stage 8C guarantees **immutable-revision execution integrity**:
1. **Target Commit Resolution**: When an execution begins (`POST /executions` or `POST /suites/{id}/execute`), the target commit SHA is resolved:
   - If a specific `gitRevision` is provided in the request, it is resolved to an exact commit SHA.
   - Otherwise, the repository's current `HEAD` commit SHA is resolved.
2. **Git Tree-Walk Resolution**:
   - Instead of reading files from disk, `GitRevisionDefinitionResolver` uses JGit's `TreeWalk` to open the exact Git commit tree for the resolved SHA.
   - The `TestCase` or `TestSuite` YAML definition is parsed directly from the commit tree bytes.
   - Every `TestObject` referenced by the test steps is dynamically resolved from that exact same Git commit tree.
   - For suite executions, child test case executions inherit and execute against that exact resolved `gitCommitSha`.
3. **Audit Trail Persistence**:
   - The resolved `gitCommitSha` is persisted in PostgreSQL in the `executions` and `suite_executions` tables (Flyway migration `V2__add_suite_git_commit_sha.sql`).
   - The execution response DTOs include `gitCommitSha` for full traceability.
4. **Zero-Tearing Guarantee**: Even if the working directory on disk is subsequently modified, overwritten, or deleted, the in-flight test execution runs exclusively against the immutable Git commit tree snapshot.

### 11.6 Safe Commit Revert & Historical Revision Restoration
OpenAutomate provides safe, user-friendly mechanisms to undo individual commits or restore entire project definitions to historical checkpoints while maintaining strict data integrity:
- **Revert Commit (`POST /api/v1/projects/{projectId}/git/commits/{sha}/revert`)**:
  - Uses JGit's native `RevertCommand` to compute and commit an inverse patch undoing the changes introduced by a specific commit.
  - Preserves linear Git history without destructive rewrites or force pushing.
  - **Clean Working Tree Requirement**: Verifies that the working tree is clean before executing. If uncommitted changes exist, the operation is blocked (`409 Conflict`) to prevent accidental clobbering.
  - Supports optional custom commit messages (defaults to `Revert "<shortMessage>"`).
- **Restore Project to Revision (`POST /api/v1/projects/{projectId}/git/commits/{sha}/restore`)**:
  - Safely restores the state of all project definitions (`automate.yaml`, `objects/`, `tests/`, `suites/`) to their exact content at any historical commit.
  - **TreeWalk Forward Recovery**: Uses JGit's `TreeWalk` diff against the target commit tree to update existing definitions, re-create deleted definitions, and remove definitions that did not exist at the target revision.
  - Creates a **forward recovery commit** (e.g., `Restore project state to commit <sha>`), preserving unbroken linear history, immutable audit trails, and all prior commits.
  - **Preservation of Non-Definition Artifacts**: Runtime execution reports (`reports/`), binary artifacts and traces (`artifacts/`), and database records in PostgreSQL are strictly excluded and preserved intact.
  - **Clean Working Tree Requirement**: Blocked (`409 Conflict`) if uncommitted changes are present in the working tree.

### 11.7 Complete Git Collaboration REST Endpoints
- `GET /api/v1/projects/{projectId}/git/status`: Returns current branch, HEAD commit SHA, clean status, untracked/modified files, conflicting files, and total commit count.
- `GET /api/v1/projects/{projectId}/git/history?maxCount=50`: Returns the ordered commit history with commit SHA, author, timestamp, and message.
- `GET /api/v1/projects/{projectId}/git/revisions`: Lists available commit revision SHAs for execution pinning.
- `GET /api/v1/projects/{projectId}/git/commits/{sha}`: Returns detailed commit metadata, parent SHAs, and line-level diff entries for changed files.
- `POST /api/v1/projects/{projectId}/git/commits/{sha}/revert`: Reverts a specific commit safely by creating an inverse commit.
- `POST /api/v1/projects/{projectId}/git/commits/{sha}/restore`: Restores project definitions to a historical revision via a forward recovery commit.
- `GET /api/v1/projects/{projectId}/git/diff?oldSha=&newSha=`: Returns unified patch diffs either between working tree and HEAD, or between two arbitrary revisions.
- `GET /api/v1/projects/{projectId}/git/branches`: Lists local and remote-tracking branches with current checkout indicators.
- `POST /api/v1/projects/{projectId}/git/branches`: Creates a new branch from HEAD or a specified startPoint SHA.
- `POST /api/v1/projects/{projectId}/git/branches/checkout`: Switches branches safely (rejects dirty working trees).
- `DELETE /api/v1/projects/{projectId}/git/branches/{branchName}`: Deletes a branch (rejects active branch and protected default branches).
- `GET /api/v1/projects/{projectId}/git/remotes`: Lists configured remotes with sanitized URLs.
- `POST /api/v1/projects/{projectId}/git/remotes`: Adds a new remote upstream repository.
- `DELETE /api/v1/projects/{projectId}/git/remotes/{name}`: Removes a remote repository.
- `POST /api/v1/projects/{projectId}/git/fetch`: Fetches remote refs without modifying the working tree.
- `POST /api/v1/projects/{projectId}/git/pull`: Pulls remote changes into current branch, detecting merge conflicts cleanly.
- `POST /api/v1/projects/{projectId}/git/push`: Pushes branch commits to remote, detecting non-fast-forward rejections cleanly.
- `GET /api/v1/projects/{projectId}/git/conflicts`: Lists files currently in merge conflict state.
- `POST /api/v1/projects/{projectId}/git/conflicts/resolve`: Resolves a conflict via OURS, THEIRS, or MANUAL edited YAML (with syntax validation) and stages the resolved file.
- `POST /api/v1/projects/{projectId}/git/conflicts/abort`: Resets merge conflicts back to HEAD safely.

### 11.8 Secure Git Credential Persistence (AES-256-GCM)
OpenAutomate provides secure persistence for Git authentication credentials (personal access tokens, passwords, and SSH keys) on a per-project basis:
- **Authenticated Encryption**: All tokens are encrypted using **AES-256-GCM** (Galois/Counter Mode), guaranteeing both confidentiality and ciphertext integrity.
- **Randomized IV & Tag**: Every encryption operation generates a cryptographically secure 12-byte random initialization vector (IV) and appends a 128-bit authentication tag. Ciphertexts are formatted as `ENC(v1:<base64-iv>:<base64-ciphertext-with-tag>)`.
- **Master Encryption Key Isolation**: The 256-bit AES master key is stored strictly outside the database. It is resolved from the environment variable `OPENAUTOMATE_ENCRYPTION_KEY` or automatically provisioned in `~/.openautomate/secrets/master.key` with strict POSIX filesystem permissions (`chmod 600`).
- **Database Schema**: Managed by Flyway migration `V3__add_project_git_credentials.sql`, credentials are stored in `project_git_credentials`:
  ```sql
  CREATE TABLE project_git_credentials (
      project_id VARCHAR(64) PRIMARY KEY,
      auth_type VARCHAR(32) NOT NULL DEFAULT 'PASSWORD',
      username VARCHAR(255),
      encrypted_token TEXT NOT NULL,
      created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
      updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
  );
  ```
- **Secret Redaction & Preview Masking**: Plaintext tokens are never logged or exposed via REST APIs. The preview API endpoint `GET /api/v1/projects/{projectId}/git/credentials` returns only sanitized metadata (`usernamePreview`, `tokenPreview` e.g., `ghp_****ab12`).
- **Zero Premature User Authentication**: In compliance with the Stage 8 boundary (Stage 8E planned for user auth), credentials belong to the project workspace and remain cleanly decoupled from user management.

### 11.9 Project Creation Git Workflows
When creating a project via `POST /api/v1/projects` or the React creation dialog, users can choose between three version-control configurations:
1. **Initialize Local Git Repository (`INIT_LOCAL`)** (Default):
   - Initializes a fresh embedded JGit repository in the project directory.
   - Sets the initial branch name (`main` by default, or user-customized).
   - Generates `.gitignore` and creates the initial baseline commit.
2. **Connect Existing Remote Repository (`CONNECT_REMOTE`)**:
   - Initializes local Git repository.
   - Configures the specified remote repository URL (e.g. `origin`).
   - If user opt-in is selected, securely encrypts and stores the supplied Git credentials (PAT/password) in `project_git_credentials`.
   - Never performs silent force-pushing against the remote.
3. **Configure Git Later (`DEFERRED`)**:
   - Generates the standard project folder structure and `automate.yaml` without creating a `.git` directory.
   - The UI displays an uninitialized Git banner with an "Initialize Local Git Repository" action.
   - Status endpoint returns `initialized: false`, preventing unwanted premature auto-initialization.

### 11.10 Project Import: Git URL & ZIP Archives
Users can import existing OpenAutomate or compatible automation projects via two secure mechanisms:
1. **Import from Remote Git Repository (`POST /api/v1/projects/import/git`)**:
   - Clones the target repository using driverless JGit into a managed workspace directory.
   - Checks out the specified branch or tag.
   - Validates the project directory structure; if `automate.yaml` is absent, generates a baseline descriptor from directory contents.
   - Registers the project with PostgreSQL.
   - Persists encrypted credentials if requested.
   - **Atomic Rollback Guarantee**: If cloning, validation, or registration fails, the newly cloned directory is cleanly removed.
2. **Import from ZIP Archive (`POST /api/v1/projects/import/zip`)**:
   - Accepts multipart ZIP file uploads up to 250 MB uncompressed and 5,000 entries.
   - **Zip Slip Defense**: Validates each ZIP entry's canonical path strictly against the destination directory (`entryDestination.normalize().startsWith(targetDir)`), immediately rejecting directory traversal attempts (`../`).
   - Preserves existing `.git` repositories inside the archive or initializes a fresh Git repository if absent.
   - Registers the imported project and descriptors cleanly, with atomic rollback on any failure.

### 11.11 VS Code-Style Interactive Merge Conflict Resolution
When pulling changes or merging branches produces merge conflicts (`CONFLICT` status):
- **Conflict Marker Parsing**: Backend and frontend accurately parse all standard conflict markers:
  ```text
  <<<<<<< HEAD (Current Change)
  name: Local Object
  =======
  name: Remote Object
  >>>>>>> origin/main (Incoming Change)
  ```
- **Inline CodeLens Actions**:
  - `Accept Current Change` (Ours): Keeps local lines and strips markers.
  - `Accept Incoming Change` (Theirs): Keeps incoming lines and strips markers.
  - `Accept Both Changes`: Retains both current and incoming content cleanly separated by line breaks.
- **Three Inspection Modes**:
  - **Interactive**: Visual diff view with inline CodeLens action buttons above each conflict block.
  - **Raw Editor**: Direct text editing of the conflicted file with syntax highlighting.
  - **Preview**: Rendered preview of the resulting file before confirmation.
- **Real-Time YAML Syntax Validation**: Evaluates the edited content in real-time, blocking confirmation if invalid YAML syntax or unresolved `<<<<<<<` conflict markers remain.
- **Safe Staging & Commit**:
  - User explicitly clicks `Confirm & Stage Resolved File` to stage the resolution.
  - When all conflicted files are resolved, JGit automatically finalizes and commits the merge.
  - Users can click `Abort Merge & Reset to HEAD` at any point to restore the working tree to the pre-merge state.

---

## 12. Stage 8D — Persistent Artifact Storage Hardening

### 12.1 Configurable Storage Root & Local/Centralized Resolution
OpenAutomate Stage 8D hardens the storage of binary and heavy execution artifacts (screenshots, Playwright trace archives, JSON, YAML, and HTML reports):
- **Configurable Artifact Root**: Artifact storage can be redirected to a dedicated, high-performance volume, network share, or container mount via:
  - Application property: `openautomate.storage.artifacts-dir`
  - Environment variable: `OPENAUTOMATE_ARTIFACTS_DIR`
  - Mode selector property: `openautomate.storage.mode` (`LOCAL` or `CENTRALIZED`, via `OPENAUTOMATE_STORAGE_MODE`)
- **Default Local Mode**:
  - When no centralized root is explicitly configured (empty `artifactsDir` and mode unset or `LOCAL`), artifacts are strictly contained inside the project workspace at:
    `<projectPath>/reports/executions/<executionId>/<relativeKey>`
  - Preserves local developer workflow and isolation without external storage configuration.
- **Explicit Centralized Mode**:
  - When an external root is configured (via `OPENAUTOMATE_ARTIFACTS_DIR` or `mode=CENTRALIZED`), all execution artifacts, reports, traces, and screenshots are stored strictly under:
    `<configuredStorageRoot>/<projectId>/executions/<executionId>/<relativeKey>`
  - Workspace directory contains zero execution artifacts, preventing local bloat and separating immutable definitions from runtime evidence.
  - Cross-project isolation is strictly guaranteed: identical execution IDs across different projects are partitioned by `projectId`.
  - If centralized mode is explicitly selected but the root directory is unavailable or unwritable, the engine fails fast with `FilesystemOperationException` rather than silently falling back to the local project directory.

### 12.2 Streaming SHA-256 Checksums & Content-Type Detection
To ensure data integrity, detect corruption or tampering, and prevent memory exhaustion:
- **Streaming Hash Calculation**:
  - Stream writes utilize Java's `DigestInputStream` with `MessageDigest.getInstance("SHA-256")`, streaming data directly to disk while computing the 256-bit hexadecimal hash in a single pass without buffering large archives into memory.
  - Byte array writes compute the SHA-256 digest directly via `MessageDigest`.
- **MIME Content-Type Classification**:
  - `detectContentType(path)` accurately determines MIME types based on file extension and format:
    - `.png` -> `image/png`
    - `.zip` -> `application/zip`
    - `.json` -> `application/json`
    - `.html` / `.htm` -> `text/html; charset=UTF-8`
    - `.yaml` / `.yml` -> `application/x-yaml`
    - Fallback -> `application/octet-stream`

### 12.3 PostgreSQL Artifact Metadata Synchronization
Every stored artifact is registered and tracked in PostgreSQL (`execution_artifacts` table):
- Columns: `id`, `execution_id`, `artifact_type`, `filename`, `storage_key`, `content_type`, `file_size_bytes`, `sha256_hash`, `step_index`, `screenshot_phase`, `trace_capture_status`, `error_message`, `captured_at`.
- Artifact types supported: `SCREENSHOT`, `TRACE`, `REPORT_JSON`, `REPORT_HTML`.
- Checksums and metadata are persisted within transactional boundaries and survive application restarts.

### 12.4 Integrity Verification & Tampering Detection
- **`verifyArtifactIntegrity(projectPath, executionId, relativeKey, expectedSha256)`**:
  - Reads the on-disk file and recomputes the SHA-256 digest.
  - Compares in constant time against `expectedSha256`.
  - Returns `true` if intact, `false` if modified, corrupted, truncated, or missing.
  - Does not throw unexpected exceptions for missing files, returning `false` gracefully.

### 12.5 Security: Path Traversal & Symlink Defense
- **Path Sanitization**:
  - `executionId` is strictly validated against `^[a-zA-Z0-9_-]{1,64}$`.
  - `relativeKey` is strictly validated against `^[a-zA-Z0-9_.-/]{1,256}$`.
  - Path traversal sequences (`..`, absolute paths, leading slashes) are strictly rejected with `IllegalArgumentException`.
- **Symlink Defense**:
  - File resolution verifies `resolvedPath.toRealPath().startsWith(executionDir.toRealPath())` or `normalize().startsWith(executionDir.normalize())`.
  - Symbolic links pointing outside the allocated execution directory are immediately rejected with `SecurityException`.

### 12.6 REST API: Execution Artifacts Endpoint
Stage 8D introduces a dedicated endpoint for querying and verifying execution artifacts:
- **Endpoint**: `GET /api/v1/projects/{projectId}/executions/{executionId}/artifacts`
- **Response**: Array of `ExecutionArtifactResponse`:
  ```json
  [
    {
      "id": "c1f7a28b-...",
      "executionId": "exec-101",
      "artifactType": "SCREENSHOT",
      "filename": "step_1_passed.png",
      "storageKey": "screenshots/step_1_passed.png",
      "contentType": "image/png",
      "fileSizeBytes": 45120,
      "sha256Hash": "a1b2c3d4...",
      "stepIndex": 1,
      "screenshotPhase": "AFTER_STEP",
      "existsOnDisk": true,
      "integrityValid": true
    }
  ]
  ```

---

## 13. Project Lifecycle: Safe Deletion, Push Verification, and Import Directory Reuse

### 13.1 Two Explicit Deletion Modes
To avoid user confusion between unregistering a project and permanently destroying files, the UI and API present two distinct, non-ambiguous actions:
- **Option A — Remove from OpenAutomate (`deleteFromDisk: false`)**:
  - Removes the project's registry entry and PostgreSQL operational metadata (executions, step results, suite executions, artifact rows).
  - Preserves the entire filesystem directory on disk: `.git` history, branches, uncommitted working tree modifications, YAML definitions, execution reports, and artifacts.
  - Leaves the repository immediately available for re-registration or reuse.
- **Option B — Delete Project from Disk (`deleteFromDisk: true`)**:
  - Requires preflight verification and explicit confirmation.
  - Permanently deletes the project's local directory, Git repository, definitions, working-tree changes, and project-local artifacts.
  - Cascades operational record cleanup in PostgreSQL.

### 13.2 Pre-Disk Deletion Verification & Git Safety Protocol
Under fine-grained per-project concurrency lock (`ProjectConcurrencyLockService`), the engine inspects the local repository state via JGit before any destructive action:
1. **Uncommitted Changes Check**:
   - Inspects working tree via `git.status().call()`.
   - Distinguishes staged, modified, and untracked changes.
   - Explains that OpenAutomate automatically commits definition edits, but non-definition files or ignored artifacts are not committed.
   - Explicitly warns that pushing existing commits will NOT preserve uncommitted changes.
   - Requires explicit checkbox acknowledgment (`confirmDeleteUncommitted`) before proceeding.
2. **Local Unpushed Commits Check**:
   - Inspects upstream tracking branch (`branch.upstream`) or configured remote (`origin/<branch>`).
   - Counts commits local HEAD is ahead of remote via `LogCommand`.
   - If ahead:
     - **Push Changes and Delete (`pushBeforeDelete: true`)**: Contacts the remote using encrypted project Git credentials via JGit, pushes the local branch, verifies the push succeeded, and only then deletes the directory. If the push fails (rejection, divergence, auth error), the directory and registration are untouched.
     - **Delete Without Pushing (`pushBeforeDelete: false, confirmDeleteUnpushed: true`)**: Requires explicit user confirmation acknowledging permanent loss of local Git commits and history.
     - **Cancel**: Closes dialog with zero filesystem or database mutations.
3. **Unverifiable Push States**:
   - Handled cleanly for `NO_UPSTREAM`, `NO_REMOTE`, `UNREACHABLE_REMOTE`, `DIVERGED`, `EMPTY_REPO`.
   - System never falsely concludes commits are pushed when status is unverifiable.
   - Requires confirmation to delete without pushing.
4. **Non-Git Projects**:
   - Bypasses Git verification, explains permanent file deletion, and requires explicit confirmation.
5. **Filesystem Traversal & Centralized Storage Safety**:
   - `validateProjectDirectoryForDeletion`: Canonicalizes paths (`toRealPath()` / `normalize()`) to prevent symlink escapes.
   - Rejects deletion of filesystem roots (`/`), user home (`~`), workspace root (`~/openautomate-workspace`), or parent directories.
   - External centralized artifact storage (`OPENAUTOMATE_ARTIFACTS_DIR`) is never deleted or modified when deleting a project directory.

### 13.3 Git Import Destination Reuse & Non-Destructive HEAD Comparison
During Git project import, if a directory already exists at the destination location:
1. **Registered Project**: Displays "Project Already Registered" with a direct link to open the workspace.
2. **Valid Unregistered Project**: Offers "Reuse Existing Directory & Register" keeping local state.
3. **Remote vs. Local HEAD Comparison**:
   - Without checking out, pulling, or altering the working tree, queries the remote branch/tag commit SHA using JGit's `lsRemoteRepository` with configured credentials.
   - Resolves existing local repository HEAD commit SHA.
   - Status outcomes:
     - `MATCH`: Both local and remote point to identical commit SHA.
     - `DIFFER`: Displays non-blocking warning with abbreviated commit SHAs (e.g., Local: `aaaa111`, Remote: `bbbb111`), allowing the user to review or proceed.
     - `REMOTE_UNAVAILABLE`: Displays notice without assuming commits match.
4. **Pre-Existing Directory Rollback Safety**:
   - `ProjectImportService` tracks `directoryCreatedByUs`. If a Git clone or ZIP import fails, pre-existing directories are never deleted during rollback.

---

## 14. Authentication Design Decision for Stage 8E

### Decision Summary: Stateful Server Sessions with CSRF Protection
As established in Stage 8E1 and 8E2 (see `docs/security/stage-8e1-clean-slate-reassessment.md` and `docs/security/administrator-provisioning-and-recovery.md`):
1. **Session Management**: Stateful HTTP sessions managed by Spring Security via secure, `HttpOnly`, `SameSite=Lax` `JSESSIONID` cookies.
2. **CSRF Defense**: Cookie-based double-submit CSRF defense via Spring Security's `CookieCsrfTokenRepository` exposing `XSRF-TOKEN` to JavaScript client headers (`X-XSRF-TOKEN`).
3. **Password Security**: BCrypt password encoding with cost factor 12. Zero hardcoded credentials. Cryptographically secure random temporary passwords with mandatory first-login password changes (`must_change_password=true`).
4. **Authorization Model**:
   - Platform Roles: `ROLE_ADMIN`, `ROLE_USER` stored in PostgreSQL `user_platform_roles`.
   - Project-Level Authorization: Two-layer RBAC via `project_memberships` table (`OWNER`, `MAINTAINER`, `VIEWER`).
   - Mandatory Project Ownership: `projects.owner_id UUID NOT NULL REFERENCES users(id)` and matching `OWNER` membership invariant.
5. **Schema Governance**: Consolidated Flyway migration (`V1__baseline_openautomate_schema.sql`) replacing legacy incremental migrations under a clean-slate development policy.

---

## 14. Single-Node Concurrency Boundary & Operational Architecture (Finding F-03 Resolution)

### 14.1 Current Single-JVM Concurrency Lock Boundary
`ProjectConcurrencyLockService` implements an in-memory lock coordination mechanism backed by a `ConcurrentHashMap<String, ReentrantLock>`. This service serializes concurrent filesystem mutations within a single JVM process:
- Workspace creation lease writing and filesystem initialization (`ProjectService.createProject`).
- Git repository operations (commit, pull, push, branch creation, conflict resolution).
- Workspace orphan directory reconciliation and quarantine moves (`WorkspaceReconciliationService`).

### 14.2 Operational Assumption & Cluster Coordination Prerequisites
- **Current Operational Assumption**: OpenAutomate Stage 8 operates as a single-node application instance accessing a local or network-attached workspace filesystem. Within this single JVM, `ReentrantLock` guarantees zero race conditions between worker threads, web requests, and background jobs.
- **Horizontal Scaling & Multi-Node Clusters**: In a clustered environment where multiple OpenAutomate JVM instances share a common filesystem, in-memory `ReentrantLock` cannot synchronize across process boundaries.
- **Required Coordination Mechanism for Clustering**: When scaling horizontally across multiple nodes (post-Stage 9 enterprise roadmap):
  1. PostgreSQL Advisory Locks (`pg_advisory_xact_lock` / `pg_advisory_lock` keyed by project ID 64-bit hash) or a distributed lock manager (e.g., Redis Redlock) must be introduced to coordinate cross-instance workspace mutations.
  2. Workspace lease reconciliation must leverage database-backed distributed leases rather than single-node memory locks.
- **Strict Boundary**: No distributed coordination infrastructure (Redis, advisory locks, cluster queues) is introduced in Stage 8, maintaining strict architectural scope while clearly documenting the operational boundary.

---

## 15. Stage 8 Governance & Implementation Roadmap Boundaries

- **Stage 8A**: Persistence Architecture Audit & Clean-Start Plan — **Completed**.
- **Stage 8B**: PostgreSQL Foundation & Operational Persistence — **Completed**.
- **Stage 8C**: Git-Backed YAML Definitions & JGit Integration — **Completed**.
- **Stage 8C Upgrade**: Git UX, Project Creation, Import & Credential Management — **Completed**.
- **Stage 8C+**: Project Lifecycle UX: Safe Deletion, Push Verification & Import Destination Reuse — **Completed**.
- **Stage 8D**: Persistent Artifact Storage Hardening — **Completed**.
- **Stage 8E1**: Clean-Slate Security Architecture Reassessment — **Completed**.
- **Stage 8E2**: Security Foundations, Dependencies & Permanent Agent Safeguards — **Completed**.
- **Stage 8E3**: Consolidated Database Schema, User Model & Secure Administrator Provisioning — **Completed**.
- **Stage 8E4**: Authentication Endpoints, Stateful Session Management & Frontend Login UX — **Completed & Audited**.
- **Stage 8E5**: Project Membership Management, RBAC Evaluators & Ownership Transfer — **Completed & Audited**.
- **Stage 8E6**: Project Lifecycle Protection, Cascade Deletion & Security Integration — **Completed & Audited**.
- **Stage 8E7**: Git Collaboration RBAC Enforcement — **Completed & Audited**.
- **Stage 8E8**: Execution, Artifact & Web Recorder Access Control — **Completed & Audited**.
- **Stage 8E9**: Project Member Management UI & RBAC Integration — **Completed & Audited**.
- **Stage 8E10**: Platform Administration & In-App User Management — **Completed & Audited**.
- **Stage 8E11**: Administrative Project Governance & Ownership Override — **Completed & Audited** (`docs/security/stage-8e11-security-audit-report.md`).
- **Stage 8E12**: API Tokens, Service Accounts, Database Ownership Invariants & Workspace Creation Lease Reconciliation Protocol — **Completed & Verified** (`docs/security/stage-8e12-implementation-report.md`).
- **Stage 8F**: Enterprise Security Hardening & End-to-End Validation — **Completed & Audited**.
- **Stage 9A**: Execution Cancellation and Lifecycle Correctness — **Completed & Verified** (`docs/project-context/stage-9a-cancellation-implementation-report.md`).
- **Stage 9B**: Multi-Worker Parallel Execution — **Completed & Verified** (`docs/project-context/stage-9b-parallel-execution-implementation-report.md`).
- **Stage 9C**: Worker Heartbeats, Lease Recovery & Claim-Generation Fencing — **Completed & Verified** (`docs/project-context/stage-9c-heartbeat-and-lease-recovery-implementation-report.md`).
- **Stage 9D**: Data-Driven Test Execution — **Completed & Verified** (`docs/project-context/stage-9d-data-driven-execution-implementation-report.md`).
- **Stage 9F**: Local Browser Matrix & Final Stage 9 Closeout — **Completed & Verified** ([`docs/project-context/stage-9f-implementation-and-closeout-report.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/stage-9f-implementation-and-closeout-report.md)).

> **Deferred-Work Register**: For the full consolidated register of explicitly deferred capabilities, accepted single-node architectural boundaries, future roadmap candidates, and operational follow-ups, see [`docs/project-context/openautomate-deferred-work-register.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/openautomate-deferred-work-register.md).

---

## 16. Stage 9B — Multi-Worker Parallel Execution Architecture

### 16.1 Overview and Execution Model
Stage 9B introduces multi-worker parallel execution for test cases within test suites:
- **Suite-Level Parallelism**: Test suites can configure `parallelWorkers: 1..8`.
  - `parallelWorkers = 1`: Preserves existing deterministic sequential execution (`runSequentialSuite`).
  - `parallelWorkers = 2..8`: Enables parallel execution across child test cases (`runParallelSuite`).
- **Two-Tier Concurrency Gatekeeper**:
  - Global Concurrency Ceiling: Hard ceiling of 16 active worker permits across the entire application instance (`openautomate.execution.max-global-workers=16`).
  - Per-Project Fairness Ceiling: At most 8 concurrent workers per project (`openautomate.execution.max-project-workers=8`).
  - Bounded permit acquisition with timeout (30s) returning HTTP 429 Too Many Requests (`CapacityExceededException`) if limits are exhausted.
- **Strict Browser Isolation**:
  - Parallel execution requires `browserMode = ISOLATED`.
  - Combining `parallelWorkers > 1` with `browserMode = SHARED_SESSION` is rejected fast with HTTP 400 Bad Request at both suite creation/update and execution startup.
  - Every concurrently executing test case receives its own thread-confined Playwright, Browser, BrowserContext, and Page instances.
- **Cancellation & Lifecycle Integration (Stage 9A Baseline)**:
  - Cancelling an in-flight parallel suite halts further child dispatch, marks unstarted children `NOT_RUN`, and propagates cancellation concurrently to all active child executions (`activeChildExecutionIds`).
  - Active children follow `RUNNING -> CANCEL_PENDING -> CANCELLED` lifecycle.
  - Permits are released safely via `WorkerPermit.close()` in `finally` blocks, preventing permit leaks under normal completion, failures, timeouts, and cancellation.
- **Deterministic Result Aggregation**:
  - Child test cases execute asynchronously across threads, and aggregate metrics (`passedCount`, `failedCount`, `notRunCount`, `testCaseResults`) update atomically.
  - Terminal status is resolved with strict precedence: `ERROR > CANCELLED > FAILED > PASSED`.
- **Database & Persistence**:
  - Flyway migration `V4__stage_9b_parallel_execution.sql` adds `parallel_workers INT NOT NULL DEFAULT 1 CHECK (parallel_workers >= 1 AND parallel_workers <= 8)` to `suite_executions`.
  - Child executions persist independent operational records and artifacts in PostgreSQL and disk.
- **Security & Multi-Tenancy**:
  - All suite operations enforce `ProjectSecurityService.requirePermission(projectId, TEST_EXECUTE)`.
  - Spring Security `SecurityContext` is propagated across thread boundaries to parallel workers.

---

## 17. Stage 9C — Worker Heartbeats, Lease Recovery & Claim-Generation Fencing Architecture

### 17.1 Worker Heartbeats and Lease Semantics
- **5-Minute Lease TTL (`claim_expires_at`)**: Every active execution has an authoritative lease expiration timestamp in PostgreSQL (`claim_expires_at`). Default TTL is 300 seconds (5 minutes) from creation or latest heartbeat (`openautomate.execution.lease-ttl-seconds=300`).
- **Heartbeat Daemon (`ExecutionHeartbeatService`)**:
  - Background scheduler runs every 20 seconds (`openautomate.execution.heartbeat-interval-ms=20000`).
  - Active workers register their `(executionId, claimGeneration)`.
  - Heartbeat queries execute conditional database updates:
    ```sql
    UPDATE executions
    SET last_heartbeat_at = :heartbeatAt,
        claim_expires_at = :claimExpiresAt
    WHERE id = :id
      AND claim_generation = :generation
      AND status = :expectedStatus
    ```
  - If a heartbeat update returns 0 affected rows, the worker is fenced out or terminal. The heartbeat service immediately unregisters the execution and flags `fencedExecutions.add(executionId)`.
  - Workers check their fenced status before executing each test step and abort promptly if fenced.

### 17.2 Claim-Generation Fencing Invariant
- **The Core Fencing Invariant**:
  > *After recovery or cancellation commits a newer claim generation `G + 1`, a worker holding an older claim generation `G` cannot commit protected writes.*
- **Protected Write Paths**:
  1. **Step Execution Results (`step_execution_results`)**: Carries `claim_generation BIGINT NOT NULL`. Verified under parent execution lock.
  2. **Execution Artifacts (`execution_artifacts`)**: Carries `claim_generation BIGINT NOT NULL`.
  3. **Execution Reports (`ExecutionReportFilesystemService.saveExecutionReport`)**: Enforces transactional parent read with `findByIdForShare(id)` (`SELECT ... FOR SHARE`). If `entity.getClaimGeneration() > result.getClaimGeneration()`, throws `StaleWorkerFencedException` and aborts the transaction without persisting steps or artifacts.
  4. **Terminal Completion (`finalizeExecutionFenced`, `finalizeCancellationFenced`)**: Performs conditional atomic updates matching `claim_generation = :generation`. If 0 rows are updated, the completion update fails and the stale worker is fenced out.

### 17.3 Expired-Lease Detection and Stale-Worker Recovery (`ExecutionRecoveryService`)
- **Periodic Lease Sweeper**:
  - Runs periodically every 30 seconds (`openautomate.execution.recovery-interval-ms=30000`).
  - Identifies active candidates:
    ```sql
    SELECT * FROM executions
    WHERE status IN ('RUNNING', 'CANCEL_PENDING')
      AND claim_expires_at IS NOT NULL
      AND claim_expires_at < NOW()
    ```
- **Atomic Compare-and-Set Recovery**:
  - Executes single-statement conditional CAS:
    ```sql
    UPDATE executions
    SET status = 'ERROR',
        cleanup_status = 'UNCONFIRMED_TIMEOUT',
        claim_generation = claim_generation + 1,
        end_time = NOW(),
        error_message = 'Execution lease expired; recovered by background watchdog'
    WHERE id = :id
      AND status IN ('RUNNING', 'CANCEL_PENDING')
      AND claim_expires_at IS NOT NULL
      AND claim_expires_at < NOW()
    ```
  - Exactly one recovery attempt wins the CAS race; losing attempts see 0 rows updated and back off safely.
  - The generation increment fences any stale worker thread that may still be alive.
- **Application Startup Sweeper**:
  - On application boot (`ApplicationReadyEvent`), recovers any orphaned `RUNNING` or `CANCEL_PENDING` single executions and suite executions left behind from previous server process restarts, setting their status to `ERROR` (`cleanup_status = 'UNCONFIRMED_TIMEOUT'`).
- **Security Audit Logging**:
  - All recovery actions emit structured project audit events through `SecurityAuditService` (`EXECUTION_RECOVERY`).

### 17.4 Thread, Browser and Permit Quarantine Boundaries
- The database cannot verify that a hung worker thread or browser process has exited.
- When a worker fails cleanup or its lease expires while the thread is still active, the permit is not immediately returned to the free pool.
- `OpenAutomateConcurrencyGatekeeper` supports `quarantine(Thread workerThread)`: the permit is withheld from the concurrency pool until the background `quarantine-monitor` confirms the worker thread is dead (`isAlive() == false`), preventing hung threads from exceeding concurrency limits.
- Playwright objects remain strictly confined to the owning worker thread. Watchdog and recovery threads never invoke Playwright APIs on foreign threads.

### 17.5 Database & Flyway Schema
- Forward-only migration `V5__stage_9c_heartbeats_and_lease_recovery.sql`:
  - `executions`: `claimed_by_worker VARCHAR(128)`, `claim_expires_at TIMESTAMPTZ`, `claim_generation BIGINT NOT NULL DEFAULT 1`, `last_heartbeat_at TIMESTAMPTZ`.
  - `step_execution_results`: `claim_generation BIGINT NOT NULL DEFAULT 1`.
  - `execution_artifacts`: `claim_generation BIGINT NOT NULL DEFAULT 1`.
  - Partial B-tree indexes for fast sweeper lookups on expired claims and active statuses.

---

## 18. Stage 9D — Data-Driven Test Execution Architecture

### 18.1 Overview & Data Provider Model
Stage 9D introduces native, bounded, data-driven test execution into OpenAutomate:
- **Declarative YAML Binding**: Test Suite test case links (`TestSuiteTestCaseLink`) support an optional `dataProvider` configuration:
  ```yaml
  testCases:
    - testCaseId: "tc-login"
      order: 1
      dataProvider:
        datasetId: "ds_users_prod"
        mappingId: "map_qa_env"
        mappingOverrides:
          customVar: "col_header"
  ```
- **Supported Formats**: CSV, TSV, JSON, XLS, XLSX, XML, YAML, YML (managed via Centralized Data Manager).
- **Workspace Containment**: Dataset files reside strictly within `<projectPath>/data/`, managed authoritatively via the Data Manager catalog.

> [!NOTE]
> **Subsystem Evolution**: The initial Stage 9D file-based data provider format (`dataProvider.file`) was superseded by the **Centralized Data Manager** (Section 21). Suites now reference managed datasets by persistent identifier (`dataProvider.datasetId`), bind to named mapping profiles (`dataProvider.mappingId`), support 8 data formats, and capture immutable deduplicated snapshots at execution start. Raw filesystem-path execution is completely removed.

### 18.2 Ingestion Safety & Bounded Limits (`ProjectDataFileReader`)
- **Path Traversal Defense**: All dataset file paths are normalized and resolved via `projectPath.resolve(filePath).normalize().toRealPath()`. Any path escaping the project directory boundary throws `DataFileNotFoundException` or `IllegalArgumentException`. Symlinks pointing outside the workspace root are strictly rejected.
- **5 MB Buffer Limit**: Files are ingested through a bounded streaming buffer (`MAX_FILE_SIZE_BYTES = 5 * 1024 * 1024`). Attempting to read files exceeding 5 MB throws typed `DataFileTooLargeException` (HTTP 413).
- **500 Rows Ceiling**: Datasets are constrained to at most 500 rows (`MAX_ROW_LIMIT = 500`). Datasets exceeding 500 rows throw `DataRowLimitExceededException` (HTTP 422), preventing unbounded virtual task explosion.
- **Whole-File Integrity**: A full-file SHA-256 checksum is computed during ingestion and persisted with execution metadata, providing immutable dataset provenance.

### 18.3 Virtual Task Expansion Model
- **Pre-Execution Expansion**: In `SuiteExecutionService.startSuiteExecution`, links with data providers are parsed and expanded into $N$ virtual execution tasks (`SuiteExecutionTask`), where $N$ is the number of rows in the dataset.
- **Reporting Metrics**: `totalTestCases` on the suite execution reflects the sum of all expanded tasks.
- **Task Identification**: Display names are formatted as `<tcName> [<iterationIndex>/<totalIterations>]`.
- **Worker Execution Compatibility**:
  - In sequential mode (`runSequentialSuite`), iterations run in sequence `1..N`.
  - In parallel mode (`runParallelSuite`), expanded tasks are dispatched across available worker permits (`1..8`), respecting the project concurrency limit.
- **Failure Policy Semantics**: Under `STOP_ON_FAILURE`, any iteration failure halts subsequent unstarted iterations, which are marked `NOT_RUN`.

### 18.4 Parameter Interpolation & Privacy Masking (`VariableInterpolator`)
- **Syntax**: Supports `${varName}` and `${data.varName}` expressions within step parameters (`url`, `text`, `expectedText`).
- **Mapping Resolution**: Looks up explicit column overrides in `DataProviderConfig.mapping`, falling back to direct column matching.
- **Retention**: Unmatched variable expressions are left untouched to prevent unintended corruption of non-parameterized inputs.
- **Five-Layer Privacy Masking**:
  - Keys matching `(?i).*(password|passwd|pwd|secret|token).*` are evaluated in-memory during step execution.
  - Automatically masked as `[MASKED]` in `iterationDataSummary` persisted in PostgreSQL.
  - Masked in all logs, step result diagnostics, execution reports, and frontend UI displays.

### 18.5 Database Schema & Flyway Migration (V6)
- Migration `V6__stage_9d_data_driven_execution.sql`:
  - `executions`: `data_iteration_index INT`, `total_iterations INT`, `iteration_data_summary TEXT`, `dataset_path VARCHAR(512)`, `dataset_sha256 VARCHAR(64)`.
  - `step_execution_results`: `data_iteration_index INT`.
  - `suite_executions`: `dataset_path VARCHAR(512)`, `dataset_sha256 VARCHAR(64)`.
  - `suite_test_case_executions`: `iteration_index INT`, `total_iterations INT`, `iteration_data_summary TEXT`, `dataset_path VARCHAR(512)`, `dataset_sha256 VARCHAR(64)`.
  - Composite Index: `idx_executions_iteration ON executions (project_id, test_case_id, data_iteration_index)`.

### 18.6 Dataset Upload & Management Workflow (Stage 9D Enhancement)
To eliminate reliance on shell access or manual filesystem staging on remote servers, Stage 9D incorporates production-grade browser-driven dataset upload and lifecycle management:
- **Project-Scoped Multipart Endpoints**:
  - `POST /api/v1/projects/{projectId}/datasets` and `/upload`: Accepts multipart `file`, optional `format` (`CSV` | `JSON`), and `overwrite` flag (`false` by default). Returns `DatasetUploadResponse` containing filename, relative path, row count, column names, size in bytes, SHA-256 checksum, and initial preview rows.
  - `GET /api/v1/projects/{projectId}/datasets`: Discovers all eligible `.csv` and `.json` files in `<projectPath>/data/`, parses column headers/row counts, and cross-references active test suites to report `referencedSuites`.
  - `DELETE /api/v1/projects/{projectId}/datasets?file=<fileName>&force=<boolean>`: Safely deletes a dataset file. Rejects with HTTP 409 `DatasetInUseException` if currently bound to any active test suite unless `force=true` is explicitly provided.
- **Security & Multi-Tenant Isolation**:
  - Upload and deletion require `ProjectPermission.TEST_SUITE_WRITE`; listing and preview require `ProjectPermission.TEST_SUITE_READ` enforced by `ProjectSecurityService`.
  - Filename sanitization (`^[a-zA-Z0-9._-]+$`) and explicit rejection of path traversal sequences (`..`, `/`, `\\`) guarantee strict workspace containment.
  - Audited via `SecurityAuditService.recordProjectAuditEvent` (`DATASET_UPLOADED`, `DATASET_DELETED`) capturing user ID, email, IP, project ID, and file metadata.
- **Atomic Storage & Mounted Volume Compatibility**:
  - Destination physically resolves to `<configured-workspace-root>/<projectPath>/data/<fileName>`.
  - Uploads stream to temporary buffer files (`.tmp.<uuid>`) before atomic rename (`StandardCopyOption.ATOMIC_MOVE`), ensuring incomplete uploads are never visible to test executions.
  - Duplicate uploads without `overwrite=true` reject with HTTP 409 `DatasetConflictException`.
  - Compatible with Docker/Kubernetes persistent volume mounts configured at `OPENAUTOMATE_WORKSPACE_ROOT` (or default `~/openautomate-workspace`).
- **Frontend Integration**:
  - **Edit Test Suite Modal**: Drag-and-drop dropzone with native file picker (`.csv`, `.json`), automatic Data Provider path population (`data/<fileName>`), attached dataset card displaying row count/columns, collision banner with "Overwrite & Replace", and detach action.
  - **Project Files (`structure` tab)**: Dedicated `DatasetManagementSection` under `data/` displaying dataset cards with format tags, valid/invalid badges, row/column counts, suite usage indicators (`Used by: <suiteId>`), in-browser modal preview, and reference-aware deletion with warning modal.

---

## 19. Stage 9E — Persistent Suite Scheduling & Time-Triggered Execution Architecture

Stage 9E delivers robust, database-backed scheduling that automatically triggers test suite executions on defined cron schedules with full multi-tenant isolation, authorization, and Git revision pinning.

### 19.1 Architectural Principles & Lifecycle
1. **Authoritative Persistence**: All schedule definitions reside in the PostgreSQL `suite_schedules` table. In-memory scheduler registrations are reconstructed from the database on startup and kept in sync dynamically on CRUD operations.
2. **Spring ThreadPoolTaskScheduler Manager**: `SuiteSchedulerManager` manages a bounded background thread pool (`openautomate.schedule.threadPoolSize=4`) that reconciles schedules on application ready (`ApplicationReadyEvent`), executes periodic polling for due occurrences (`openautomate.schedule.pollIntervalMs=5000`), and gracefully shuts down resources (`DisposableBean`).
3. **Atomic CAS Trigger Protocol**: Competing processes or concurrent trigger loops claim due schedules using an atomic SQL update conditioned on `expectedNextRunAt` and lock availability:
   ```sql
   UPDATE suite_schedules
   SET trigger_lock_until = :lockUntil, updated_at = :now
   WHERE id = :scheduleId AND enabled = true
     AND (trigger_lock_until IS NULL OR trigger_lock_until < :now)
     AND (next_run_at = :expectedNextRunAt OR (next_run_at < :now AND :expectedNextRunAt < :now))
   ```
4. **Deterministic Idempotency Key**: Each trigger generates an idempotency key formatted as `scheduleId:scheduledInstant` (e.g., `sched-1:2026-10-25T00:00:00Z`). A UNIQUE constraint on `suite_executions.trigger_idempotency_key` guarantees that duplicate execution records can never be created.
5. **Execution-Time Authorization & Auto-Disable**: At the trigger instant, the creator's user account and project membership are re-validated:
   - User account must be `ACTIVE`.
   - User must have an active project membership with `TEST_EXECUTE` role permissions (`OWNER` or `MAINTAINER`).
   - If creator is deactivated, suspended, or removed, the execution is blocked, the schedule is automatically disabled (`enabled = false`), an audit event `SCHEDULE_EXECUTION_BLOCKED_UNAUTHORIZED` is emitted, and the trigger lock is safely cleared.
6. **Immutable Git Revision Pinning**:
   - The schedule's configured `gitRevision` (branch, tag, or SHA) is resolved to an exact immutable commit SHA using `GitRepositoryService.resolveRevision`.
   - The test suite YAML definition is parsed directly from that commit tree using `GitRevisionDefinitionResolver.readTestSuiteAtRevision`.
   - The immutable commit SHA is stamped on the resulting `suite_executions` and individual test case executions for cryptographic provenance.
7. **Headless Execution & Concurrency Integration**:
   - The schedule's `headless` setting is passed to `StartSuiteExecutionRequest` and propagated down to Playwright browser launch (`new LaunchOptions().setHeadless(true)`).
   - Configured `parallelWorkers` (1 to 8) and `failurePolicy` are submitted through `OpenAutomateConcurrencyGatekeeper` (16 global workers, 8 per project), ensuring schedule triggers never bypass admission control.
8. **Misfire Policies**:
   - `FIRE_ONCE_ON_RESTART`: Executes the missed occurrence once upon restart, then advances `next_run_at` to the next future time.
   - `IGNORE`: Discards all past missed executions and immediately advances `next_run_at` to the next future occurrence.
   - `FIRE_ALL_MISSED`: Executes missed occurrences sequentially until caught up.

### 19.2 Database Schema (Flyway V7)
- **`suite_schedules`**:
  - `id VARCHAR(64) PRIMARY KEY`
  - `project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE`
  - `suite_id VARCHAR(64) NOT NULL`
  - `name VARCHAR(255) NOT NULL`
  - `description TEXT`
  - `cron_expression VARCHAR(64) NOT NULL`
  - `time_zone VARCHAR(64) NOT NULL DEFAULT 'UTC'`
  - `enabled BOOLEAN NOT NULL DEFAULT true`
  - `parallel_workers INT NOT NULL DEFAULT 1 CHECK (parallel_workers >= 1 AND parallel_workers <= 8)`
  - `headless BOOLEAN NOT NULL DEFAULT true`
  - `browser_mode VARCHAR(32) NOT NULL DEFAULT 'ISOLATED'`
  - `failure_policy VARCHAR(32) NOT NULL DEFAULT 'CONTINUE_ON_FAILURE'`
  - `git_revision VARCHAR(128) DEFAULT 'main'`
  - `misfire_policy VARCHAR(32) NOT NULL DEFAULT 'FIRE_ONCE_ON_RESTART'`
  - `trigger_lock_until TIMESTAMP WITH TIME ZONE`
  - `created_by_user_id UUID NOT NULL REFERENCES users(id)`
  - `service_account_id UUID REFERENCES service_accounts(id)`
  - `created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP`
  - `updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP`
  - `last_run_at TIMESTAMP WITH TIME ZONE`
  - `last_run_status VARCHAR(32)`
  - `next_run_at TIMESTAMP WITH TIME ZONE`
- **`suite_executions` enhancements**:
  - `schedule_id VARCHAR(64) REFERENCES suite_schedules(id) ON DELETE SET NULL`
  - `trigger_idempotency_key VARCHAR(128) UNIQUE`
- **Indexes**:
  - `idx_suite_schedules_due ON suite_schedules (enabled, next_run_at, trigger_lock_until)`
  - `idx_suite_schedules_project ON suite_schedules (project_id, suite_id)`
  - `idx_suite_executions_schedule ON suite_executions (schedule_id)`

---

## 20. Stage 9F — Local Browser Matrix & Final Stage 9 Closeout

### 20.1 Overview and Execution Model
Stage 9F completes the local browser-engine execution matrix and closes out Stage 9:
- **Supported Engines**:
  - `CHROMIUM`: Google Chrome / Chromium engine (default across test cases and suites).
  - `FIREFOX`: Mozilla Firefox Gecko engine.
  - `WEBKIT`: Apple Safari WebKit engine.
- **Engine Polymorphism**:
  - Encapsulated via `com.openautomate.model.execution.BrowserEngine` enum with `resolveBrowserType(Playwright)`.
  - Supports string aliases (`chromium`, `firefox`, `webkit`, uppercase and lowercase) with `@JsonValue` and `@JsonCreator`.
  - Automatically defaults to `CHROMIUM` if unspecified, maintaining strict backwards compatibility.
- **Full Execution Path Propagation**:
  - Propagated through `ExecutionRequest`, `ExecutionResponse`, `ExecutionResult`, `TestSuite`, `CreateTestSuiteRequest`, `UpdateTestSuiteRequest`, `TestSuiteResponse`, `StartSuiteExecutionRequest`, `SuiteExecutionResult`, and `SuiteExecutionResponse`.
  - Propagated through sequential suite executions (`runSequentialSuite`) and multi-worker parallel suite executions (`runParallelSuite`).
  - Thread-isolated Playwright instance per parallel worker guarantees engine independence.
- **Zero Schema Migrations**:
  - Test suite browser preference is stored directly in Git-backed YAML (`suites/<id>.yaml`) under `browser: CHROMIUM | FIREFOX | WEBKIT`.
  - Execution result models record the active browser in operational JSON execution reports and API DTOs without database schema changes.
- **Frontend Integration**:
  - `ExecutionSettingsModal`: Added Browser Engine selection cards with visual status badges.
  - `TestSuiteEditorModal`: Added Default Browser Engine radio group (`Chromium`, `Firefox`, `WebKit`).
  - `ExecutionResultsModal`: Dynamic status indicator (`Running in Chromium / Firefox / WebKit`) and dynamic Engine card.
  - `SuiteExecutionModal`: Added dynamic browser engine badge in execution header.
  - `executionSettings.ts`: Full localStorage persistence and propagation across test case and suite rerun workflows.
- **Verification Summary**:
  - All 3 local browser engines verified with real Playwright browser binaries on macOS (`Darwin 24.3.0`).
  - 5 targeted browser matrix integration tests passing (`PlaywrightBrowserMatrixIntegrationTest`).
  - 3 targeted browser engine smoke tests passing (`PlaywrightBrowserMatrixSmokeTest`).
  - 736 of 736 backend tests passing (`mvn test`).
  - 168 of 168 frontend tests passing (`npm test -- --run`).
  - Production frontend build succeeding with 0 TypeScript compiler errors (`npm run build`).

---

## 21. Centralized Data Manager Architecture

### 21.1 Overview and System Goals
The Centralized Data Manager replaces ad-hoc filesystem-based data provider files with a first-class, managed data management subsystem for OpenAutomate. It provides:
1. **Managed Storage**: Authoritative files stored under `<projectPath>/data/<datasetId>.<format>` with project-relative path containment and automatic directory provisioning.
2. **PostgreSQL Catalog**: The `datasets` table maintains dataset metadata, column definitions (JSONB array), row counts, file sizes, SHA-256 provenance hashes, and optimistic lock versions.
3. **Multi-Format Ingestion**: Unified parsing for CSV, TSV, JSON, XLS, XLSX, XML, and YAML/YML with enterprise security defenses (XXE, ZIP bombs, formula injection, arbitrary deserialization).
4. **Execution Snapshots**: Point-in-time immutable copies stored in `dataset_execution_snapshots` with atomic deduplication (`UNIQUE(suite_execution_id, dataset_sha256)`) via native PostgreSQL UPSERT.
5. **Reusable Variable Mappings**: Named column-to-variable profiles stored in `dataset_variable_mappings` supporting default profiles and 4-tier precedence resolution.
6. **Concurrent Editing & Crash Recovery**: Pessimistic read/write locks, optimistic version checks, pre-edit backup (`.bak`), atomic file swap, and automatic startup recovery for orphaned temporary files.
7. **Clean-Start Governance**: Zero backwards compatibility or fallbacks for legacy Stage 9D `dataProvider.file` configurations.

### 21.2 Database Schema (Flyway V8 Migration)
Flyway migration `V8__centralized_data_manager.sql` establishes four foundational schema components:
- **`datasets`**:
  - `id VARCHAR(64) PRIMARY KEY`
  - `project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE`
  - `name VARCHAR(255) NOT NULL`
  - `description TEXT`
  - `format VARCHAR(16) NOT NULL` (e.g., `CSV`, `TSV`, `JSON`, `XLS`, `XLSX`, `XML`, `YAML`)
  - `file_path VARCHAR(512) NOT NULL` (relative path, e.g., `data/<id>.<ext>`)
  - `file_size_bytes BIGINT NOT NULL`
  - `row_count INT NOT NULL DEFAULT 0`
  - `columns JSONB NOT NULL DEFAULT '[]'::jsonb`
  - `sha256 VARCHAR(64) NOT NULL`
  - `version INT NOT NULL DEFAULT 1` (optimistic locking)
  - `created_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL`
  - `created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP`
  - `updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP`
  - Constraints & Indexes: `UNIQUE(project_id, name)`, `idx_datasets_project_id`, `idx_datasets_sha256`.
- **`dataset_variable_mappings`**:
  - `id VARCHAR(64) PRIMARY KEY`
  - `dataset_id VARCHAR(64) NOT NULL REFERENCES datasets(id) ON DELETE CASCADE`
  - `project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE`
  - `name VARCHAR(255) NOT NULL`
  - `description TEXT`
  - `is_default BOOLEAN NOT NULL DEFAULT false`
  - `column_variable_rules JSONB NOT NULL DEFAULT '{}'::jsonb`
  - `created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP`
  - `updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP`
  - Constraints & Indexes: `UNIQUE(dataset_id, name)`, `idx_dataset_variable_mappings_dataset`.
- **`dataset_execution_snapshots`**:
  - `id VARCHAR(64) PRIMARY KEY`
  - `suite_execution_id VARCHAR(64) NOT NULL REFERENCES suite_executions(id) ON DELETE CASCADE`
  - `dataset_id VARCHAR(64) REFERENCES datasets(id) ON DELETE SET NULL`
  - `dataset_name VARCHAR(255) NOT NULL`
  - `dataset_format VARCHAR(16) NOT NULL`
  - `dataset_sha256 VARCHAR(64) NOT NULL`
  - `columns JSONB NOT NULL DEFAULT '[]'::jsonb`
  - `rows_data JSONB NOT NULL DEFAULT '[]'::jsonb`
  - `row_count INT NOT NULL DEFAULT 0`
  - `captured_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP`
  - Constraints & Indexes: `UNIQUE(suite_execution_id, dataset_sha256)`, `idx_dataset_snapshots_execution`.
- **`suite_test_case_executions` Alterations**:
  - Added `dataset_snapshot_id VARCHAR(64) REFERENCES dataset_execution_snapshots(id) ON DELETE SET NULL`
  - Added `iteration_index INT DEFAULT 0`
  - Added `resolved_mapping JSONB DEFAULT '{}'::jsonb`
  - Indexes: `idx_suite_tc_exec_snapshot (dataset_snapshot_id)`.

### 21.3 Multi-Format Ingestion & Defenses
The format handler registry (`DatasetFormatRegistry`) delegates parsing to format-specific implementations:
- **CSV & TSV (`CsvDatasetFormatHandler`)**:
  - Powered by Apache Commons CSV (RFC 4180).
  - Explicit header detection, whitespace trimming, empty-row suppression, and automatic comma/tab delimiter detection.
- **JSON (`JsonDatasetFormatHandler`)**:
  - Powered by Jackson `ObjectMapper`.
  - Accepts top-level JSON array of flat objects or root object containing a single array property.
- **Excel XLS & XLSX (`ExcelDatasetFormatHandler`)**:
  - Powered by Apache POI 5.3.0 (`poi`, `poi-ooxml`).
  - **ZIP-Bomb Defense**: Sets POIXML `setMinInflateRatio(0.01)` to prevent decompressive expansion attacks.
  - **Formula Evaluation**: Evaluates formula cells with `DataFormatter.formatRawCellContents()` using cached formula results without triggering external recalculation.
  - **Missing `<v>` Fallback**: Safely handles OpenXML cells missing explicit `<v>` elements.
  - **Error Value Classification**: Maps Excel `#VALUE!`, `#REF!`, `#DIV/0!`, `#N/A` errors to descriptive error strings.
  - **Formula Injection Mitigation**: Escapes cells prefixed with `=`, `+`, `-`, or `@` to neutralize DDE injection risks upon export.
- **XML (`XmlDatasetFormatHandler`)**:
  - Custom DOM flattening parser with strict **XXE Defense**:
    - `FEATURE_SECURE_PROCESSING = true`
    - `disallow-doctype-decl = true`
    - Disables external general entities and external parameter entities.
  - Parses repeated row elements into uniform columns.
- **YAML & YML (`YamlDatasetFormatHandler`)**:
  - Powered by SnakeYAML with `SafeConstructor`.
  - Rejects custom tags, executable Java objects, or polymorphic class loaders.
- **Format Ingestion Limits (Version 4.2.0 Specification)**:
  - Maximum file size: 5 MB (`5,242,880` bytes checked before ingestion).
  - Maximum row limit: 500 rows (`MAX_DATASET_ROWS`).
  - Maximum column limit: 100 columns (`MAX_DATASET_COLUMNS`).
  - Maximum total cells: 50,000 cells (`MAX_DATASET_CELLS`).
  - Maximum cell content length: 32,768 characters (`MAX_CELL_LENGTH`).

### 21.4 Suite Execution Snapshot Lifecycle & Variable Resolution
When a data-driven test suite initiates execution:
1. **Atomic Snapshot Capture**:
   - Computes whole-file SHA-256 of the dataset.
   - Executes native SQL `insertOrReuseSnapshot`:
     ```sql
     INSERT INTO dataset_execution_snapshots (id, suite_execution_id, dataset_id, dataset_name, dataset_format, dataset_sha256, columns, rows_data, row_count, captured_at)
     VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, NOW())
     ON CONFLICT (suite_execution_id, dataset_sha256) DO NOTHING;
     ```
   - If a snapshot for that execution and content SHA-256 already exists, it is reused.
   - If the dataset is deleted, renamed, or modified on disk during execution, the running suite remains unaffected because it executes entirely against the immutable snapshot rows in PostgreSQL.
2. **4-Tier Variable Mapping Precedence**:
   For each test case in the suite, variable mappings are resolved using the following order:
   - **Tier 1 (Highest)**: Inline `mappingOverrides` defined in the suite configuration for that test case.
   - **Tier 2**: Selected `mappingId` profile defined in the suite link.
   - **Tier 3**: Default mapping profile flagged with `is_default = true` on the dataset.
   - **Tier 4 (Fallback)**: Exact, case-sensitive direct column-name matching against dataset column headers.
   - If the test case specifies no parameters, all dataset columns are matched to identical variable names by default.
3. **Frozen Execution Audit**:
   - The resolved mapping for each test case iteration is frozen and persisted as JSONB in `suite_test_case_executions.resolved_mapping`.
   - Iteration index is recorded in `suite_test_case_executions.iteration_index`.
4. **Fail-Fast Initialization Guard**:
   - If a referenced `datasetId` does not exist or fails to parse, the suite execution fails immediately during the initialization phase:
     - Sets status to `FAILED`.
     - Records `stop_reason = "Dataset not found: <id>"` or error diagnostics.
     - Releases any acquired concurrency permits.
     - Dispatches zero worker threads.

### 21.5 Concurrency, Safe Editing & Crash Recovery
- **Locking Architecture**:
  - Project-level `ReentrantReadWriteLock` prevents concurrent file read/write contention.
  - Database row-level pessimistic locking (`findByIdForUpdate` with `PESSIMISTIC_WRITE`) protects metadata during mutations.
  - Optimistic locking via `version INT` detects concurrent UI modifications (throws `DatasetConflictException` resulting in HTTP `409 Conflict`).
- **Safe 3-Step File Swap**:
  1. Writes existing content to `<filePath>.bak`.
  2. Writes modified dataset content to `<filePath>.tmp`.
  3. Atomically replaces `<filePath>` with `<filePath>.tmp` via `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)`.
  4. Deletes `<filePath>.bak` upon successful transaction completion.
- **Startup Crash Recovery Reconciler**:
  - `DatasetEditorService.reconcileDanglingFiles()` executes on Spring Boot startup via `@PostConstruct`.
  - Scans project `<projectPath>/data/` directories for lingering `.tmp` and `.bak` files from unexpected server terminations and cleans them up cleanly.
- **In-Use Deletion Defense**:
  - Attempting to delete a dataset referenced by an active suite execution (`RUNNING` or `QUEUED`) returns HTTP `409 Conflict`.

### 21.6 Role-Based Access Control (RBAC) & Audit Events
- **Dataset Permissions**:
  - `DATASET_READ`: Required for listing, inspecting, downloading, previewing, and mapping evaluation. Granted to `OWNER`, `MAINTAINER`, `TESTER`, `VIEWER`.
  - `DATASET_WRITE`: Required for uploading, modifying cells/rows in the grid editor, and managing mapping profiles. Granted to `OWNER`, `MAINTAINER`, `TESTER`.
  - `DATASET_DELETE`: Required for permanently deleting datasets and mapping profiles. Granted to `OWNER`, `MAINTAINER`.
- **Security Audit Events**:
  - Emits structured audit events (`DATASET_UPLOAD`, `DATASET_EDIT`, `DATASET_DELETE`, `DATASET_MAPPING_CREATE`, `DATASET_MAPPING_DELETE`) to the `security_audit_logs` table.

### 21.7 Frontend User Experience
- **Dedicated Data Manager View**:
  - Accessible via the **Data Manager** tab in the Project Workspace navigation.
  - Searchable catalog with format filters (CSV, JSON, Excel, XML, YAML), row/column summary chips, SHA-256 provenance badges, and download triggers.
- **Import Dataset Modal**:
  - Drag-and-drop file ingestion supporting `.csv`, `.tsv`, `.json`, `.xls`, `.xlsx`, `.xml`, `.yaml`, `.yml`.
  - Client-side format detection and overwrite confirmation checkbox.
- **Direct-Cell Grid Editor**:
  - High-performance tabular editor rendering live inputs in every cell.
  - Tracks dirty row indices with visual highlight indicators.
  - Add Row, Delete Row, and discard changes capabilities.
  - Concurrent modification banner prompting reload upon version mismatch.
- **Variable Mapping Profiles Modal**:
  - Profile selector with create, rename, delete, and set default actions.
  - Interactive column rule builder mapping dataset headers to test case variables.
  - One-click Auto-Match to pair columns with test case parameters.
- **Modernized Test Suite Editor**:
  - Streamlined Data Provider drawer with dataset selection dropdown.
  - Mapping profile selector dropdown.
  - Summary card displaying total rows, columns, and format.
  - Direct test case variable overrides table.

---

## 22. Hierarchical Data-Driven Test Suite Execution Architecture

### 22.1 Overview & System Hierarchy
For large datasets, rendering every individual iteration as a card on the main suite execution screen creates visual clutter and hinders monitoring. The hierarchical execution-monitoring system reorganizes execution visualization into a 4-tier model:

$$\text{Test Suite} \longrightarrow \text{Test Cases} \longrightarrow \text{Iterations} \longrightarrow \text{Individual Execution Results}$$

- **Scenario A (Non-Data-Driven Suites)**: When no test case in the suite configures a Data Provider, the existing execution modal, flat test-case cards, and interactions are preserved unconditionally.
- **Scenario B (Data-Driven & Mixed Suites)**: When at least one test case uses a Data Provider, the hierarchical interface activates:
  - The main suite screen renders **exactly one summary card per configured test case**.
  - A 50-iteration test case renders as a single card with live iteration metrics (`completed / total iterations`, breakdown of `Passed`, `Failed`, `Running`, `Pending`).
  - Clicking `"View Iterations (N)"` on a data-driven card opens the dedicated `TestCaseIterationsModal`.
  - Non-data-driven test cases in mixed suites are displayed as single execution units (`1 / 1`) with direct result inspection.

### 22.2 Authoritative Progress Calculation
- **Terminal States**: `completedIterations = passed + failed + error + cancelled`.
- **Active Iteration Exclusion**: Iterations in `RUNNING` or `CANCEL_PENDING` states are strictly excluded from completed counts to prevent premature completion reporting.
- **Percent Complete**: `Math.round((completedIterations / totalIterations) * 100)`, with divide-by-zero protection (0% when total is 0).
- **Mixed Suite Aggregation**: Total planned units equals the sum of planned iterations for data-driven cases plus 1 for each non-data-driven case. Suite totals reconcile exactly across all terminal and pending states.

### 22.3 Backend DTOs & Grouping API
- `SuiteTestCaseGroupResponse`: Authoritative server-side aggregation containing `testCaseId`, `testCaseName`, `dataDriven`, `datasetPath`, `totalIterations`, `completedIterations`, status counts (`passedCount`, `failedCount`, `runningCount`, `pendingCount`, `cancelledCount`, `errorCount`), `durationMs`, and lightweight `iterations` summaries.
- `SuiteExecutionResponse.buildTestCaseGroups(...)`: Static helper that aggregates raw iteration summaries into groups without introducing N+1 queries.
- `SuiteExecutionService`: Automatically flags `result.setDataDriven(hasDataProviders)` during execution initialization, guaranteeing that initialization failures retain data-driven status.

### 22.4 Frontend Iteration Detail Modal (`TestCaseIterationsModal`)
- **Bounded Rendering & Pagination**: High-efficiency paginated table with configurable page sizes (10, 20, 50, 100 rows) preventing DOM exhaustion on large datasets.
- **Filtering & Search**: Status filter chips (`All`, `Passed`, `Failed`, `Running`, `Pending`) and search bar filtering by iteration index, input data, or error message.
- **Strict Privacy Masking**: Sensitive variables and input parameters are masked in summaries.
- **Seamless Result Inspection**: Clicking `"Inspect"` delegates directly to the existing execution result modal (`onInspectResult`), loading the specific iteration's step-by-step traces, logs, and screenshots.

---

## 23. Enterprise Execution Analytics & Metrics Architecture

### 23.1 System Overview & Placements

The Execution Analytics and Metrics architecture provides enterprise-grade observability and diagnostic insights across automated test runs without introducing separate unmanaged datastores or third-party charting dependencies:

1. **Placement A — Project Execution Analytics Dashboard**:
   - Project-scoped navigation entry (`Execution Analytics`) located beneath `Executions`.
   - Comprehensive KPI summary cards (Total Runs, Passed, Failed, Errors, Pass Rate %, Unique Tests, Iterations, Average Duration).
   - Period-over-period delta comparisons with equivalent preceding intervals (`24h`, `7d`, `30d`, `90d`, custom).
   - Responsive pure SVG outcome distribution donut chart with interactive click-to-filter capability.
   - Switchable time-series volume and reliability chart (Volume, Outcomes, Pass Rate trend).
   - Execution duration distribution benchmarks (P50 Median, Average, P90, Min, Max).
   - Ranked performance tables for slowest test cases and most failure-prone test cases (with low-sample indicators).
   - Recent execution activity table with direct link to inspect execution traces and screenshots.
2. **Placement B — Test Suite Execution Summary**:
   - Enhanced modal summary view with 7 KPI metrics: Planned Units, Completed, Passed, Failed, Running/Pending, Pass Rate %, and Total Duration.
   - Interactive segmented progress bar and SVG outcome donut chart.
   - Preserves non-data-driven flat execution presentation while maintaining hierarchical aggregation for data-driven suites.
3. **Placement C — Individual Test Execution Results**:
   - Step outcome summary visualization: Total steps, Passed, Failed, Skipped/Not Run, with a segmented progress bar.
   - Slowest steps performance ranking bar chart identifying execution bottlenecks versus functional defects.
   - Enhanced failure diagnostics context and sensitive data masking.
4. **Placement D — Offline-Capable HTML Execution Reports**:
   - Downloadable standalone HTML reports generated with embedded SVG charts and CSS.
   - Zero external scripts, CDN calls, or internet connectivity required.
   - Hierarchical `<details>` accordions grouping data-driven test cases and iterations.
5. **Placement E — Test Case and Test Suite Historical Trends**:
   - Entity-specific historical trends (`GET /projects/{projectId}/analytics/test-cases/{testCaseId}` and `/suites/{suiteId}`) exposing pass rate over time, duration trend, and last success/failure timestamps.

### 23.2 Metric Calculations & Counting Rules

- **Pass Rate**:
  $$\text{Pass Rate} = \frac{\text{Passed Units}}{\text{Completed Terminal Units}} \times 100$$
  where $\text{Completed Terminal Units} = \text{Passed} + \text{Failed} + \text{Error} + \text{Cancelled}$. Non-terminal units (`RUNNING`, `CANCEL_PENDING`, `QUEUED`) are strictly excluded from the denominator. If terminal units equal 0, pass rate displays as `—`.
- **Completion Percentage**:
  $$\text{Completion Percentage} = \min\left(100, \frac{\text{Completed Terminal Units}}{\text{Total Planned Units}} \times 100\right)$$
- **Zero Double-Counting**:
  - Suite executions and individual test case executions represent distinct execution boundaries and are aggregated separately.
  - Test case runs are counted under "Total Runs", while test suite executions are displayed in a dedicated "Suite Runs Summary" banner.
- **Period Comparisons**:
  - Compares the selected window $[T_{\text{start}}, T_{\text{end}}]$ with the equivalent preceding duration $[T_{\text{start}} - \Delta T, T_{\text{start}}]$.
  - Pass rate change is expressed in percentage points ($\text{pp}$).
  - Failure count, volume, and average duration changes are expressed as relative percentage changes ($\%$).

### 23.3 REST API Endpoints & Authorization

| Endpoint | Method | Permission Required | Description |
| :--- | :--- | :--- | :--- |
| `/api/v1/projects/{projectId}/analytics/executions` | `GET` | `EXECUTION_READ` | Aggregated analytics, time-series, durations, and rankings for project (`timeRange`, `from`, `to`). |
| `/api/v1/projects/{projectId}/analytics/test-cases/{testCaseId}` | `GET` | `EXECUTION_READ` | Historical execution trend metrics for a specific test case (`timeRange`, `from`, `to`). |
| `/api/v1/projects/{projectId}/analytics/suites/{suiteId}` | `GET` | `EXECUTION_READ` | Historical execution trend metrics for a specific test suite (`timeRange`, `from`, `to`). |

All endpoints enforce `ProjectSecurityService.requirePermission(projectId, ProjectPermission.EXECUTION_READ)`. Unauthenticated requests receive 401/403, non-members receive 403 Forbidden, and cross-project/non-existent entities return 404 Not Found. Custom date ranges require valid timestamps (`from < to`, no future start dates) or reject with 400 Bad Request.

---

## 24. Enterprise Logging System & Infrastructure (Phase 1)

### 24.1 Architecture & Framework Selection

OpenAutomate uses **SLF4J 2.x** (`org.slf4j:slf4j-api`) as its primary logging abstraction across all backend controllers, services, and security components, backed by **Apache Log4j 2** (`log4j-core` 2.23.1) as the active runtime implementation via `spring-boot-starter-log4j2` and `log4j-slf4j2-impl`.

The default Logback implementation (`spring-boot-starter-logging`, `logback-classic`, `logback-core`, `log4j-to-slf4j`) has been completely excluded from the dependency tree. Apache POI's transitive `log4j-api` aligns directly with the Spring Boot-managed Log4j 2 version (2.23.1).

Centralized logging is configured in [log4j2-spring.xml](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/log4j2-spring.xml) with structured JSON events defined in [openautomate-log-template.json](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/openautomate-log-template.json) via `log4j-layout-template-json`.

### 24.2 Functional Logger Categories & File Taxonomy

Rather than directing all output to a monolithic file, OpenAutomate routes log events across 16 functional rolling file appenders plus standard console output:

| Functional Log File | Logger Category / Package Mapping | Description |
| :--- | :--- | :--- |
| `application.log` | `ROOT`, Spring, Flyway, Hibernate, uncategorized | General application events, framework lifecycle, and uncategorized diagnostics. |
| `api.log` | `com.openautomate.controller`, `api` | HTTP/REST request activity, endpoint dispatching, and controller diagnostics. |
| `auth.log` | `com.openautomate.security`, `com.openautomate.service.auth`, `com.openautomate.service.ProjectMembershipService`, `com.openautomate.service.ApiTokenService`, `com.openautomate.service.ServiceAccountService`, `auth` | Authentication, token resolution, session tracking, password gates, and authorization evaluations. |
| `project-management.log` | `com.openautomate.service.Project*`, `com.openautomate.service.Workspace*`, `project-management` | Project registration, workspace filesystem lifecycle, and quarantine management. |
| `object-repository.log` | `com.openautomate.service.ObjectRepository*`, `object-repository` | Object Repository YAML definitions, locator cascade validation, and atomic file operations. |
| `test-authoring.log` | `com.openautomate.service.TestCase*`, `test-authoring` | Test case authoring, offline validation rules, step reordering, and YAML persistence. |
| `execution.log` | `com.openautomate.service.execution`, `com.openautomate.service.ExecutionService`, `execution` | Test execution lifecycle, Playwright browser actions, priority locator cascades, and failure diagnostics. |
| `trace-viewer.log` | `com.openautomate.service.trace`, `com.openautomate.service.artifact`, `com.openautomate.service.storage`, `trace-viewer` | Trace viewer packaging, persistent artifact filesystem operations, and SHA-256 integrity verification. |
| `web-spy.log` | `com.openautomate.service.spy`, `web-spy` | Browser spy inspection sessions, CDP injection, live DOM highlighting, and locator candidate generation. |
| `web-recorder.log` | `com.openautomate.service.recorder`, `web-recorder` | Web recorder sessions, action interception, step coalescing, navigation correlation, and password masking. |
| `test-suites.log` | `com.openautomate.service.suite`, `test-suites` | Test suite definitions, execution orchestration, failure policy handling, and worker dispatching. |
| `data-manager.log` | `com.openautomate.service.data`, `data-manager` | Dataset ingestion (CSV, TSV, JSON, XLS, XLSX, XML, YAML), parameter mapping profiles, and variable interpolation. |
| `scheduler.log` | `com.openautomate.service.schedule`, `scheduler` | Suite scheduler coordinator, recurring cron execution, trigger claiming, and execution reaping. |
| `concurrency.log` | `com.openautomate.service.concurrency`, `com.openautomate.service.ProjectConcurrencyLockService`, `concurrency` | Concurrency gatekeeper admission, global/project worker limits, JGit workspace locks, and lease fencing. |
| `git-integration.log` | `com.openautomate.service.git`, `git-integration` | Embedded JGit operations, branch management, commit generation, remote synchronization, and conflict resolution. |
| `admin-maintenance.log`| `com.openautomate.service.admin`, `com.openautomate.service.analytics`, `admin-maintenance` | Administrative maintenance, system health, and execution analytics aggregation. |

All category loggers have `additivity="false"`, meaning events emit to their dedicated functional file and standard console (`ConsoleAppender`) without duplicate entries accumulating in `application.log`.

### 24.3 Rolling, Retention, and Compression Policy

Every functional file appender enforces size-based and time-based rolling policies:

- **Active File**: Readable uncompressed JSON log (`<category>.log`).
- **Trigger 1 (Size)**: Rolls over whenever an individual log file reaches **50 MB** (`SizeBasedTriggeringPolicy size="${LOG_MAX_FILE_SIZE:-50MB}"`).
- **Trigger 2 (Time)**: Rolls over daily at midnight UTC (`TimeBasedTriggeringPolicy interval="1" modulate="true"`).
- **Archive Format**: Predictable compressed archives with date and sequence index: `<category>-%d{yyyy-MM-dd}-%i.log.gz`.
- **Retention Limit**: Archives older than **30 days** are automatically deleted (`IfLastModified age="${LOG_MAX_HISTORY:-30d}"`).
- **Total Size Cap**: If accumulated archives for an individual appender exceed **2 GB**, the oldest archives are pruned (`IfAccumulatedFileSize exceeds="${LOG_TOTAL_SIZE_CAP:-2GB}"`).
- **Shutdown Safety**: Log4j 2 manages file channels deterministically and flushes buffers upon JVM shutdown hooks.

### 24.4 Structured JSON Schema

Rolling file logs use Log4j 2's `JsonTemplateLayout` with the following standardized event schema:

```json
{
  "timestamp": "2026-10-26T22:20:30.123Z",
  "level": "INFO",
  "logger": "com.openautomate.service.execution.StepExecutor",
  "threadName": "openautomate-worker-1",
  "message": "Starting automated step verification for locator cascade",
  "appName": "openautomate-backend",
  "appVersion": "0.1.0-SNAPSHOT",
  "nodeId": "node-1",
  "correlationId": "req-987abc-456",
  "projectId": "proj-100",
  "testCaseId": "tc-50",
  "suiteId": "suite-10",
  "executionId": "exec-999-xyz",
  "exception": "java.lang.IllegalStateException",
  "exceptionMessage": "Element not attached to DOM",
  "stackTrace": "java.lang.IllegalStateException: Element not attached...\n\tat ..."
}
```

### 24.5 Correlation IDs & Context Propagation

Request correlation is enforced by `CorrelationIdFilter` (`Ordered.HIGHEST_PRECEDENCE`):

1. **Header Evaluation**: Reads `X-Correlation-ID` (or fallback `X-Request-ID`).
2. **Sanitization**: Candidates must match `^[a-zA-Z0-9_\-]+$` and length $\le 64$. Invalid, blank, or CRLF injection candidates are replaced with a secure random UUID string (`UUID.randomUUID().toString()`).
3. **Context Binding**: Stored in `ThreadContext` via `LoggingContext.setCorrelationId(...)`.
4. **Response Attachment**: Echoed back to the client in the `X-Correlation-ID` response header (exposed via CORS).
5. **Leak Defense**: Wrapped in a strict `finally { LoggingContext.clear(); }` block ensuring zero thread-local leaks.
6. **Async Propagation**: `LoggingContext.wrap(Runnable)` and `LoggingContext.wrap(Callable)` capture calling context and restore it in asynchronous tasks.

### 24.6 Docker & Multi-Node Deployment

The logging system is designed for containerized and multi-node deployments with persistent storage mounts:

- **Configurable Log Root Directory**: Controlled via `openautomate.logging.dir` property, with fallback to environment variable `OPENAUTOMATE_LOG_DIR`, and default `${user.home}/.openautomate/logs`.
- **Node Identifier**: Controlled via `openautomate.logging.node-id` (env: `OPENAUTOMATE_NODE_ID`, default: `node-1`), embedded in all structured JSON log records.
- **Docker Mount**: In Docker deployments, mount a host directory or named volume to `/var/log/openautomate` and set `OPENAUTOMATE_LOG_DIR=/var/log/openautomate`.
- **Multi-Node Volume Isolation**: When multiple container instances share a single persistent network volume (NFS/EFS), set distinct `OPENAUTOMATE_NODE_ID` values and configure node-isolated subdirectories (e.g. `/var/log/openautomate/${OPENAUTOMATE_NODE_ID}`) to prevent concurrent rotation collisions on active files.

### 24.7 Subsystem Log Level Configuration

Category-specific levels can be adjusted dynamically through standard Spring Boot configuration properties or environment variables without code modification:

```properties
# Enable DEBUG for Playwright engine and locator attempts without flooding other logs
logging.level.com.openautomate.service.execution=DEBUG

# Enable DEBUG for suite scheduler and recurring trigger claiming
logging.level.com.openautomate.service.schedule=DEBUG

# Enable TRACE for concurrency gatekeeper and lease fencing
logging.level.com.openautomate.service.concurrency=TRACE

# Enable DEBUG for JGit synchronization and workspace quarantine
logging.level.com.openautomate.service.git=DEBUG
```

### 24.8 Archive Inspection & Decompression

Archived logs are standard gzip-compressed files with predictable names: `<category>-%d{yyyy-MM-dd}-%i.log.gz`.

Operations engineers can inspect archives directly on host or container filesystems without manual extraction:

```bash
# Search for a specific correlation ID across all compressed execution archives
zgrep "req-987abc-456" /var/log/openautomate/execution-*.log.gz

# Stream uncompressed JSON events into jq for formatted inspection
zcat /var/log/openautomate/auth-2026-10-26-1.log.gz | jq '.'

# Extract an archive in place
gzip -d /var/log/openautomate/scheduler-2026-10-26-1.log.gz
```

### 24.9 Troubleshooting & Resilience

1. **Missing Directory**: If the target log directory does not exist on startup, `LoggingDirectoryInitializer` automatically creates it (`Files.createDirectories`) before appenders lock channels.
2. **Permission Denied**: If the directory is read-only or owned by another user, `LoggingDirectoryInitializer` logs an ERROR to console stdout. The `ConsoleAppender` continues emitting all events to stdout unhindered.
3. **Disk Space Exhaustion**: The dual rolling policy prunes archives older than 30 days and enforces a 2 GB total size cap per functional appender to prevent unmanaged filesystem exhaustion.
4. **Clean File Handle Shutdown**: Log4j 2 registers a JVM shutdown hook that ensures all channel buffers are flushed and locked file descriptors released upon SIGTERM.

### 24.10 Sensitive Data Protections

- Passwords entered during Web Recording are masked to empty strings (`""`) in [openautomate-recorder-agent.js](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/static/recorder/openautomate-recorder-agent.js) before transmission.
- Personal Access Tokens (PATs) and API keys log only the 12-character lookup prefix (`keyId`) in [ApiTokenService.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/ApiTokenService.java), never the raw secret token.
- `GlobalExceptionHandler` logs sanitized error summaries and does not serialize raw `Authorization` or `Cookie` request headers.
- Persistent security audit records remain isolated in the PostgreSQL `security_audit_events` table and are not dumped into application logs.

### 24.11 Enterprise Logging Instrumentation & Observability Architecture (Phase 2)

Phase 2 establishes end-to-end logging instrumentation across all backend subsystems with strict asynchronous context propagation, enterprise log-level policy, and comprehensive secret masking.

#### 24.11.1 Log-Level Policy & Architectural Routing

OpenAutomate enforces a strict 5-level logging policy routed to 16 functional log files:

| Level | Purpose & Usage Rule | Target Functional Destination | Example Subsystems & Events |
| :--- | :--- | :--- | :--- |
| **ERROR** | Unrecoverable failures, unexpected exceptions, broken invariants, aborted runs, system degradation | `application.log`, `execution.log`, `test-suites.log`, `scheduler.log` | Unhandled controller exceptions, execution watchdog timeouts, database failures, unresolvable test definitions |
| **WARN** | Handled anomalies, degraded fallbacks, client validation rejections, missing optional locators, retry attempts | `api.log`, `execution.log`, `scheduler.log`, `git-integration.log` | DTO validation rejections (`MethodArgumentNotValidException`), optimistic locking conflicts, locator candidate misses, duplicate idempotency keys, misfired schedules |
| **INFO** | Significant state transitions, lifecycle milestones, administrative actions, dataset uploads, execution starts/completions | Corresponding functional appender | Project creation, test suite started/completed, scheduled trigger claimed, Web Spy/Recorder session launched, dataset uploaded/deleted, user role changed |
| **DEBUG** | Fine-grained operational diagnostics, locator cascade attempts, browser event dispatches, step timings, intermediate evaluations | Functional file when level is elevated to DEBUG | Step duration breakdown, individual locator candidate resolution (timeout, 0 match, >1 match), recorded click/text events |
| **TRACE** | Extreme low-level tracing, internal lock acquisition/release, lease fencing heartbeats, raw byte counts | Functional file when level is elevated to TRACE | `OpenAutomateConcurrencyGatekeeper` lease acquisitions, Git low-level tree diffing |

#### 24.11.2 Asynchronous Context Propagation, Nested Restoration & Thread Isolation

Because OpenAutomate relies extensively on asynchronous thread pools (`CachedThreadPool` for single test cases, dedicated thread pools for test suites, concurrent parallel worker pools, and scheduled executors), standard `ThreadLocal` context does not cross thread boundaries automatically.

To solve this without context pollution, thread leakage, or accidental destruction of parent scopes:
1. **ThreadContext Wrapper**: All background dispatches wrap submitted `Runnable`, `Callable`, or `Supplier` instances using `LoggingContext.wrap(...)`.
2. **Context Snapshotting & Pre-Execution Clearing**: `LoggingContext.wrap` captures a snapshot of the active Log4j `ThreadContext` on the calling thread. Inside the target worker thread, existing context is saved as `previous`, the thread is wiped clean (`ThreadContext.clearAll()`), and the captured snapshot is installed (`ThreadContext.putAll(context)`).
3. **Execution & Context Restoration**: Inside a `finally` block, `LoggingContext.wrap` clears the worker thread and restores `previous` (if any). For clean pooled workers, `previous` is empty, leaving the thread unpolluted. For nested asynchronous or inline invocations, the enclosing parent's context is completely restored.
4. **Scoped Context Management**: Synchronous blocks and nested routines utilize `LoggingContext.enterScope()` with try-with-resources to temporarily introduce child coordinates (e.g. `testCaseId`, child `executionId`) and guarantee automatic restoration of the enclosing context upon exit.
5. **Parallel Worker Isolation**: In `SuiteExecutionService.runParallelSuite`, child workers inherit the parent suite's `correlationId`, `projectId`, and `suiteId`, while independently binding their unique child `testCaseId` and child `executionId`.
6. **Synthetic Correlation IDs for Schedulers**: Non-HTTP triggers (e.g. `SuiteScheduleService.processDueOccurrence` and startup misfire reconciliation) generate deterministic synthetic correlation IDs formatted as `sched-<scheduleId[:8]>-<randomUUID[:8]>`.

#### 24.11.3 Sensitive Data Protection & Zero Credential Leakage

OpenAutomate guarantees that credentials, secrets, tokens, and form input passwords never leak into log files or console streams:
1. **Git Remote URLs**: `GitRepositoryService.sanitizeUrl` strips embedded basic authentication and Personal Access Tokens (`oauth2:ghp_...` or `user:pass@`) from both remote URLs and exception messages before logging.
2. **Input Passwords**: Web Recorder and Web Spy interactions mask password fields (`type="password"`, autocomplete passwords, and `isSensitive=true`) to empty strings (`""`). The `StepExecutor` logs target element names without emitting input text parameter values.
3. **API Keys & PATs**: `ApiTokenService` only ever logs the 12-character identifier prefix (`keyId`), never raw token hashes or cleartext secrets.
4. **Session Cookies & Headers**: `CorrelationIdFilter` and `GlobalExceptionHandler` omit `Cookie`, `Set-Cookie`, and `Authorization` header contents from all log statements.

#### 24.11.4 Phase 2 Verification & Closure

Phase 2 (Comprehensive Enterprise Logging Instrumentation) is formally verified and closed with zero defects. All backend logging coordinates, asynchronous restoration wrappers, and credential sanitization defenses are fully operational.

### 24.12 Stage 3: Enterprise Application Log Explorer & Observability Dashboard Architecture

Stage 3 implements a complete, enterprise-grade Observability Console providing technical precision, real-time diagnostic workflows, high-density visualization, and strict administrator authorization across all 16 functional log sources.

```
+------------------------------------------------------------------------------------------------------------------+
|                              OpenAutomate Enterprise Application Log Explorer (Stage 3)                          |
+------------------------------------------------------------------------------------------------------------------+
| Header: Category Context | Live Tail Status (LIVE / CONNECTING / PAUSED / STOPPED) | Follow Tail | Refresh | Export  |
+------------------------------------------------------------------------------------------------------------------+
| Metric Summary Cards: Total Matching Events | Errors & Fatal | Warnings | Info Events | Debug/Trace              |
+------------------------------------------------------------------------------------------------------------------+
| Activity Volume Histogram: Multi-Segment Time Buckets (Error in Red, Warn in Amber, Info in Sky, Debug in Slate) |
+------------------------------------------------------------------------------------------------------------------+
| Categories (16 Sources) | Filter Toolbar: Search Bar | Level Pills | Time Presets | Filter Popover               |
| - All Categories        | Active Filter Chips: Removable Query Pills & Clear All Action                          |
| - General Application   +-------------------------------------------------------------+--------------------------+
| - API & HTTP            | Monospace Dense Log Table:                                  | Sliding Record Inspector |
| - Auth & Security       | [Time] [Level] [Source] [Logger] [Message] [Pills]          | - Header & Badges        |
| - Project Management    | 12:00:00.123 ERROR exec  StepExecutor Step failed (corr-123)| - Quick Diagnostic Bar:  |
| - Execution Engine      | 12:00:01.456 INFO  auth  UserService  Login ok (corr-456)   |   * Copy JSON / ID       |
| - Web Spy / Recorder    | 12:00:02.789 WARN  git   GitService   Fetch diverged        |   * Filter Correlation   |
| - Concurrency / Locks   | ...                                                         |   * Filter Execution     |
| - Git Integration       +-------------------------------------------------------------+   * View Context (±10)   |
| - Admin Maintenance     | Pagination Controls: Previous | Page X of Y | Next          | - Metadata Key-Values    |
|   (File size & status)  | (Follow Tail auto-scrolls dynamically when Live Tail active)| - Stack Trace Expander   |
+-------------------------+-------------------------------------------------------------+--------------------------+
```

#### 24.12.1 Backend Architecture & API Surface

All log access operations are encapsulated within `LogExplorerService` and exposed via `AdminLogController`, strictly restricted to platform administrators:

- **Security Enforcement**: `@PreAuthorize("hasRole('ADMIN')")` protects all endpoints. Non-administrators and unauthenticated requests are rejected with `403 Forbidden` / `401 Unauthorized`.
- **API Endpoints**:
  1. `GET /api/v1/admin/logs/sources`: Discovers all 16 configured log files, reporting file existence, readability, size in bytes, last modified timestamp, and active node ID.
  2. `GET /api/v1/admin/logs/query`: Performs structured historical queries spanning active `.log` files, compressed `.log.gz` archives, and historical uncompressed files. Supports multi-level selection, bounded time range (`from`, `to`), keyword search across message and exception traces, exact correlation ID, project ID, execution ID, suite ID, test case ID, logger substring, and node ID. Returns `LogPageResponse` including paginated entries, summary metrics, a 12-bucket time histogram, and execution metadata (`scanTruncated`, `filesSearched`, `archivesSearched`).
  3. `GET /api/v1/admin/logs/context`: Retrieves surrounding contextual entries ($\pm 10$ records) chronologically ordered around a target timestamp within a specific source (searching across active and historical archive files in a $\pm 4$-hour window) to aid causal failure analysis.
  4. `GET /api/v1/admin/logs/stream`: Establishes a live Server-Sent Events (SSE) connection streaming newly written log events in real time from active `.log` files.
  5. `GET /api/v1/admin/logs/export`: Streams up to 5,000 matching log entries from active and historical archive files as CSV or JSON via `StreamingResponseBody`.

#### 24.12.2 Security Safeguards & Confinement

1. **Strict Path Confinement**: The service maps incoming source IDs strictly through a canonical whitelist (`SOURCE_MAP`). Arbitrary client filenames, relative traversal sequences (`../`), and symlink escapes outside `${openautomate.logging.dir}` are rejected with `IllegalArgumentException` / `SecurityException`.
2. **Archive Validation**: Dynamic historical archive discovery validates filenames against strict regex `^([a-z0-9-]+)-(\d{4}-\d{2}-\d{2})-(\d+)\.log(?:\.gz)?$`, matches prefix against whitelisted source identifiers, and canonicalizes all paths via `toRealPath()` before opening.
3. **Zip Bomb Mitigation**: Compressed archives are decompressed in memory using `GZIPInputStream` (never written or extracted to disk). A stream wrapper enforces `MAX_UNCOMPRESSED_BYTES_PER_FILE = 50MB` per file; any archive exceeding this cap is truncated with an error log without crashing the search.
4. **Spreadsheet Formula Injection Defense**: CSV exports sanitize every cell value starting with `=`, `+`, `-`, `@`, `\t`, or `\r` by prepending a single quote (`'`), neutralizing CSV/Excel injection attacks.
5. **Untrusted Data Rendering**: The frontend treats log text, stack traces, and metadata as untrusted strings, rendering them exclusively as text nodes without executing dynamic HTML (`dangerouslySetInnerHTML` is prohibited).
6. **Session Lifetime & Heartbeats**: Live SSE connections enforce a 5-minute timeout with 15-second heartbeat ping comments (`: ping`), preventing orphaned proxy connections and stale reader threads.

#### 24.12.3 Resource Safeguards & Performance Boundaries

- **Dual Bounded Scan Limits**:
  - `MAX_HISTORICAL_SCAN_LINES = 20,000`: Scans up to 20,000 matching entries before terminating with `scanTruncated: true`.
  - `MAX_TOTAL_SCANNED_LINES = 100,000`: Hard ceiling on raw lines processed across all candidate files to protect CPU and memory.
- **Archive Pre-Filtering**: When querying bounded time ranges (`from`, `to`), archive filenames with dates strictly before `fromDate.minusDays(1)` or after `toDate.plusDays(1)` are pruned before opening, preventing unnecessary decompression while allowing safety margin for timezone offsets.
- **Export Limit**: CSV and JSON downloads are capped at `MAX_EXPORT_LIMIT = 5,000` records.
- **Live Buffer Limit**: The browser client maintains a bounded FIFO buffer of at most 1,000 live entries (`MAX_LIVE_CLIENT_BUFFER`), preventing memory leaks and DOM bloat during high-throughput logging.
- **Concurrent Stream Cap**: Active SSE tail connections are limited to 10 concurrent streams per node (`MAX_CONCURRENT_STREAMS`), with automatic resource reclamation upon completion, client timeout, or disconnect.

#### 24.12.4 Frontend Timezone, Calendar Navigation & Mode Separation

- **Calendar Day & Stepper Navigation**: The UI provides single-day selection with Prev/Next day steppers, quick relative presets (15m, 1h, 4h, 24h, 7d), and custom datetime-local bounds.
- **Timezone Transparency**: All dates and times are resolved and rendered in the user's browser timezone (with timezone badge e.g. `IST (UTC+05:30)`). Table rows display stacked full dates (`27 Oct 2026`) and millisecond timestamps (`00:38:06.123`) with full ISO 8601 hover tooltips.
- **Live Tail vs. Historical Mode Separation**: Live Tail streaming is only active for live monitoring on active files. When an administrator selects a historical day or past range, the UI enters Historical Mode, stops SSE streaming, and queries active and archived logs synchronously. A persistent "Return to Live" action restores real-time streaming.

#### 24.12.5 Local File System vs. Distributed Multi-Node Limitation

The initial Stage 3 Application Log Explorer implementation reads directly from local file appenders and historical `.log.gz` archives configured in the active node's Log4j 2 runtime. In a multi-node cluster, a viewer running on a single instance inspects that node's local files. Full distributed log centralization (e.g. OpenSearch, Vector, or Elasticsearch cluster collector) is decoupled and scheduled for future enterprise grid milestones.

---

## 25. Milestone 10: Clustered Coordination & High Availability Architecture (Phase 10A Foundation)

### 25.1 Clustered Node Registry & Liveness Architecture
Phase 10A establishes the foundation for multi-node clustered coordination without introducing premature runtime locks or altering execution behavior.

```
+---------------------------------------------------------------------------------------------------------+
|                                  PostgreSQL Clustered Coordination Schema (V12)                         |
+---------------------------------------------------------------------------------------------------------+
| Table: cluster_nodes                                                                                    |
|   node_id (VARCHAR(64))                 PK (composite)                                                  |
|   incarnation_id (UUID)                 PK (composite)  -> Unique per process restart                   |
|   host_port (VARCHAR(255))              NOT NULL                                                        |
|   status (VARCHAR(32))                  NOT NULL        -> ACTIVE, DRAINING, TERMINATED, DEAD           |
|   registered_at (TIMESTAMPTZ)           NOT NULL                                                        |
|   last_heartbeat_at (TIMESTAMPTZ)       NOT NULL                                                        |
|   metadata (JSONB)                      NOT NULL DEFAULT '{}'                                           |
|   Index: idx_cluster_nodes_liveness (status, last_heartbeat_at)                                         |
+---------------------------------------------------------------------------------------------------------+
| Alterations: suite_executions                                                                           |
|   claimed_by_worker (VARCHAR(64))       NULL (worker/node identity)                                     |
|   claim_expires_at (TIMESTAMPTZ)        NULL (active lease boundary)                                    |
|   claim_generation (BIGINT)             NOT NULL DEFAULT 0 (CAS monotonic fencing token)                |
|   last_heartbeat_at (TIMESTAMPTZ)       NULL (worker liveness probe)                                    |
|   Index: idx_suite_executions_active_lease (status, claim_expires_at)                                   |
|          WHERE status IN ('RUNNING', 'CANCEL_PENDING')                                                  |
+---------------------------------------------------------------------------------------------------------+
```

### 25.2 Node Incarnation & Heartbeat Lifecycle
1. **Incarnation Generation**: Each application process generates a fresh, ephemeral `UUID incarnationId` upon startup. A process crash and immediate restart with the same `nodeId` produces a new distinct `incarnationId`, preventing split-brain zombie writes and stale lease heartbeats.
2. **Registration & Heartbeats**: `ClusterNodeRegistryService` persists the node record on `@PostConstruct` as `ACTIVE` with current timestamp and JSON metadata (Java version, OS, PID, cores). A scheduled task updates `last_heartbeat_at` every 10 seconds.
3. **Graceful Deregistration**: A `@PreDestroy` shutdown hook transitions node status to `TERMINATED` immediately upon graceful shutdown.
4. **Retention Purging**: Terminal nodes (`TERMINATED`, `DEAD`) older than 7 days are automatically purged to prevent unbounded catalog accumulation.
5. **Cluster Diagnostics Endpoint**: `GET /api/v1/admin/maintenance/cluster-nodes` exposes real-time node cluster topology, status, and health metrics, secured with `@PreAuthorize("hasRole('ADMIN')")`.

### 25.3 Fail-Fast Schema Governance & Migration Validation
Flyway forward migration `V12__milestone_10_clustered_coordination.sql` adheres strictly to fail-fast DDL governance:
- **No `IF NOT EXISTS` / `IF EXISTS`**: Explicit object creation guarantees that out-of-band schema drift or partial migrations immediately abort with PostgreSQL standard error codes (`42P07` for duplicate tables/indexes, `42701` for duplicate columns).
- **Historical Immutability**: Migrations `V1` through `V11` remain strictly immutable, verified by automated SHA-256 and byte-length regression tests in `V12MigrationValidationTest`.
- **Atomic Rollback**: In case of conflicting objects during migration, Flyway leaves the preceding baseline intact without corrupting production state.

---

## 26. Browser Extension Subsystem: Object Spy, Live Element Inspector & Local Staging (Phase E4)

### 26.1 Architectural Objective & Zero-Server Overhead Model
Phase E4 introduces native, in-browser Object Spy and Element Inspection capabilities to the OpenAutomate Manifest V3 extension, providing architectural alignment with Katalon Studio's Object Spy.
Instead of requiring a server-side Chromium instance to render pages across remote networks:
1. **Client-Native Inspection**: The extension injects an isolated inspector script (`content/spy-agent.js`) directly into any HTTP/HTTPS web application running in the user's active Chrome or Edge browser.
2. **In-Page Uniqueness Engine**: Rather than round-tripping locator evaluation to the backend, `spy-agent.js` computes 8 canonical locator strategies and executes live in-page DOM queries (`document.querySelectorAll` and `document.evaluate`) directly inside the inspected document, providing instant match counts (`1 of 1 match (Unique)` or `N matches`).
3. **Draggable Shadow DOM Floating HUD**: Injects `#openautomate-spy-hud-host` with an isolated Shadow Root (`attachShadow({ mode: 'open' })`) that prevents stylesheet contamination, rendering live inspection status (`SPYING`, `PAUSED`, `CAPTURED`), hover tag preview, controls (`Pause`, `Re-inspect`, `Close`), and toast banners.
4. **Strict Privacy Sanitization**: Password inputs, credential tokens, and fields with sensitive autocomplete or names matching `secret|token|password|pin|cvv` have their `value` and `textPreview` unconditionally scrubbed to empty string (`""`) on both the client content agent and the background service worker before dispatching `SPY_ELEMENT_SELECTED`.
5. **Phase E4 Local Staging Governance**: Inspected objects are staged strictly in browser session memory and React state (`status: 'STAGED_LOCAL'`). Zero HTTP calls are made to backend endpoints (`POST /api/v1/projects/{projectId}/objects`), preserving strict phase governance until Phase E5 backend synchronization.

### 26.2 Mutual Exclusion & State Machine Guards
Running Web Recorder and Object Spy simultaneously on the same tab causes click suppression and event listener collisions. The background service worker enforces strict mutual exclusion:
- If Web Recorder is `RECORDING`, `SPY_START` is rejected with `SPY_CONFLICT_RECORDING`.
- If Object Spy is `INSPECTING` or `ELEMENT_SELECTED`, `RECORDER_START` is rejected with `INVALID_STATE_TRANSITION`.
- If Web Recorder is `PAUSED`, starting Object Spy is permitted.
- Active tab closure (`chrome.tabs.onRemoved`) automatically transitions active spy sessions to `INTERRUPTED`.







