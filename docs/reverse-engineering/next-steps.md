# Implementation Roadmap & Milestone Plan

## 1. Roadmap Overview

This implementation roadmap outlines the staged development of the independent test automation platform (**OpenAutomate**). Development begins with a headless, end-to-end CLI runner before layering the visual desktop interface, interactive spy/recorder, and AI assistance.

```mermaid
gantt
    title OpenAutomate Implementation Roadmap
    dateFormat  YYYY-MM-DD
    section Milestone 1
    Core CLI & Playwright Runner          :m1, 2026-11-01, 30d
    section Milestone 2
    Desktop UI & Visual Step Builder      :m2, after m1, 30d
    section Milestone 3
    Interactive Web Spy & Recorder        :m3, after m2, 25d
    section Milestone 4
    Suites, Data-Driven & Self-Healing    :m4, after m3, 25d
    section Milestone 5
    AI Studio Assist & MCP Integration    :m5, after m4, 20d
```

---

## 2. Milestone 1: Headless Web Automation MVP (Core CLI)

### 2.1 Scope & Objective
Build the foundation of the platform: a fast, headless Node.js/TypeScript command-line test runner executing Playwright web tests defined in declarative YAML and structured Object Repositories.

### 2.2 Key Deliverables
- **Project Structure Parser**: Reads `automate.yaml` and sets up execution environments.
- **Object Repository Engine**: Resolves multi-strategy YAML locators (`role`, `testid`, `css`, `xpath`, `text`) to active Playwright Locators.
- **Test Case Interpreter**: Executes YAML test steps (`openUrl`, `click`, `setText`, `verifyTextEquals`, `verifyElementVisible`, `waitForElement`).
- **Reporting Generator**: Produces clean `results.xml` (JUnit) and self-contained interactive `report.html` with step durations and failure screenshots.
- **Standalone CLI**: `openautomate run --project ./my-proj --test TC01 --browser chromium --headless`.

### 2.3 Dependencies
- Node.js >= 22 LTS
- `@playwright/test` & `playwright` (Chromium, Firefox, WebKit)
- `yaml` (YAML 1.2 parser)
- `commander` (CLI argument parsing)
- `ejs` or `handlebars` (HTML report template rendering)

### 2.4 Acceptance Criteria
1. Running `openautomate run` on a sample project successfully launches Chromium, opens a test website, clicks buttons, enters text, and performs assertions without errors.
2. If an assertion fails, a screenshot is automatically captured and embedded in `reports/report.html`.
3. Standalone execution in a GitHub Actions workflow completes successfully without requiring X11/GUI displays.
4. Total execution time for a 10-step web test is < 3 seconds (excluding network latency).

### 2.5 Risks & Mitigation
- **Risk**: Overly rigid YAML step schema limiting user flexibility.
  - *Mitigation*: Support a `customCode` action step allowing raw TypeScript execution when needed.
- **Risk**: Locator ambiguity.
  - *Mitigation*: Enforce locator priority cascade with strict timeout boundaries.

### 2.6 Definition of Done (DoD)
- 100% unit test coverage on locator resolution and YAML parsing.
- Passing end-to-end test suite against controlled local HTTP mock server.
- Published `@openautomate/core` and `@openautomate/cli` internal packages.

---

## 3. Milestone 2: Desktop Visual Shell & Step Builder

### 3.1 Scope & Objective
Create the cross-platform desktop application providing an intuitive visual environment for creating and organizing test cases, test objects, and environments.

### 3.2 Key Deliverables
- **Desktop Application Shell**: Electron 34+ (or Tauri 2.0) with native window frames, menus, and shortcuts.
- **Project Explorer Tree**: Visual tree view of `tests/`, `objects/`, `suites/`, `data/`, and `reports/`.
- **Visual Step Builder**:
  - Drag-and-drop / table-based keyword editor (Action, Target, Parameter table).
  - Monaco code editor tab with real-time bi-directional code synchronization.
- **Object Repository Manager**: Form editor for configuring locator strategies and testing locator validity live against a URL.
- **Live Execution Panel**: Real-time streaming log viewer showing running steps, pass/fail badges, and duration timers.

### 3.3 Dependencies
- Electron 34 / React 19 / TypeScript / Tailwind CSS
- Monaco Editor (`@monaco-editor/react`)
- TanStack Table (for manual step builder grid)
- `@openautomate/core` & `@openautomate/cli`

### 3.4 Acceptance Criteria
1. User can launch the desktop app, open an existing project, create a new test case visually, and save it to disk.
2. Clicking "Run" in the desktop UI streams live step execution logs into the bottom panel.
3. Memory consumption of the desktop application remains < 180 MB during active test runs.

### 3.5 Definition of Done (DoD)
- Multi-platform desktop builds (macOS DMG, Windows NSIS, Linux AppImage).
- Responsive UI rendering on both macOS Retina and standard DPI displays.

---

## 4. Milestone 3: Interactive Web Spy & Element Recorder

### 4.1 Scope & Objective
Enable one-click element capture and automated script recording from real browser interactions without manual locator authoring.

### 4.2 Key Deliverables
- **CDP-Injected Web Spy**:
  - Launches an instrumented browser window.
  - Overlays element highlight borders and inspects hovered DOM nodes.
  - Captures element tag, text, role, accessibility attributes, CSS path, and optimized XPath with a single hotkey.
- **Interactive Web Recorder**:
  - Records user clicks, navigation, typing, and dropdown selections in real time.
  - Generates both new Object Repository entries and sequential test steps automatically.
- **Smart Locator Generation**: Heuristic algorithm that automatically generates 4 distinct locator strategies ranked by resilience.

### 4.3 Acceptance Criteria
1. User can click "Spy Web", hover over any button or input on a page, press `Cmd + Click`, and see the element added to the Object Repository with semantic locators.
2. User can record a 5-step form filling sequence and immediately replay it with 100% pass rate.

### 4.4 Definition of Done (DoD)
- Verified recording compatibility across Chrome, Edge, and Firefox.
- Zero external browser extension installation required (uses native Chrome DevTools Protocol injection).

---

## 5. Milestone 4: Test Suites, Data-Driven Execution & Self-Healing

### 5.1 Scope & Objective
Scale the platform for enterprise regression testing with parallel test suites, CSV/Excel data parameterization, and self-healing locator fallbacks.

### 5.2 Key Deliverables
- **Test Suite Editor & Runner**: Batch execution of test cases with configurable retry counts (`retryOnFailure`) and worker concurrency (`parallelWorkers: 4`).
- **Data-Driven Data Providers**: Support for CSV, JSON, and Excel (`.xlsx`) datasets mapped to test case parameters.
- **Self-Healing Locator Engine**: Automatic runtime fallback to secondary strategies when primary locators change, accompanied by a visual "Healed Locators" review prompt.

### 5.3 Acceptance Criteria
1. Running a 50-test suite with 4 workers finishes in ~25% of sequential execution time.
2. Modifying an element ID on the test page triggers the self-healing fallback; the test passes and records a healing recommendation in the report.

---

## 6. Milestone 5: AI Studio Assist & Model Context Protocol (MCP)

### 6.1 Scope & Objective
Integrate AI agent assistance into the platform via standard Model Context Protocol (MCP) endpoints and local LLM workflows.

### 6.2 Key Deliverables
- **Embedded MCP Server**: Exposes tools (`run_test`, `inspect_page`, `generate_steps`, `heal_locator`) over HTTP/SSE.
- **Studio Assist Chat Assistant**: In-app AI side panel that can answer questions about test failures, write tests from natural language prompts, and refactor brittle locators.

### 6.3 Acceptance Criteria
1. External AI agents (e.g. Antigravity IDE, Claude Desktop) can connect to OpenAutomate's MCP server and autonomously execute and verify tests.

---

## 7. Recommended First Implementation Milestone

The immediate priority is **Milestone 1 (Headless Web Automation MVP)**:
- **Duration**: 4 Weeks
- **Core Focus**: Build `@openautomate/core` (Playwright wrapper, YAML parser, multi-strategy locator engine) and `@openautomate/cli`.
- **Target Outcome**: A functional CLI tool capable of running web tests reliably with zero JVM/WebDriver overhead, producing interactive HTML reports and JUnit XML.
