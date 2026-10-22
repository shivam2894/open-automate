# Independent Test Automation Architecture Specification

## 1. Architectural Vision & Core Principles

This specification proposes an independent, clean-room architecture for a next-generation desktop test automation platform (codename: **OpenAutomate**).

### Problems with Legacy Architecture (Katalon Studio Reference)
- **High Resource Footprint**: Eclipse RCP + JVM requires 2+ GB RAM baseline, causing high CPU/memory utilization on laptops.
- **Heavy Bundling**: Ships 626 OSGi bundles, Eclipse SWT native bridges, and a 300MB bundled JRE.
- **Driver Management Overhead**: Manages separate WebDriver binaries (`chromedriver`, `geckodriver`, `msedgedriver`) prone to browser version mismatch.
- **Verbose Proprietary File Formats**: Split XML metadata (`.tc`, `.rs`, `.ts`) and Groovy scripts (`.groovy`) create merge conflicts in Git and lock users into the proprietary IDE.

### Modern Clean-Room Design Goals
1. **Lightweight & Fast**: Startup in < 1.5 seconds, baseline memory < 150 MB.
2. **Git-Native & Human-Readable**: 100% JSON/YAML + TypeScript/Python definitions. No proprietary XML schemas.
3. **Decoupled Execution Core**: The test runner is a standalone, headless CLI tool that runs in CI/CD pipelines without GUI dependencies; the desktop app is a visual shell over the CLI.
4. **Modern Driverless Engine**: Built on **Playwright** as the primary web automation engine (eliminates WebDriver binary management, auto-waits, fast CDP communication) with **Appium 2.x** for mobile.
5. **AI-Native from Day One**: Built-in Model Context Protocol (MCP) server and self-healing locator heuristics.

---

## 2. Desktop Framework Evaluation & Selection

| Criterion | Option A: Electron (Chromium + Node.js) | Option B: Tauri 2.0 (Rust + Webview) | Option C: Native (macOS SwiftUI / WinUI 3) |
| :--- | :--- | :--- | :--- |
| **Startup Time** | 1.0 – 2.0s | **0.2 – 0.5s** | **< 0.2s** |
| **Memory Footprint** | ~150 – 250 MB | **~40 – 70 MB** | **~30 – 50 MB** |
| **Installer Size** | ~90 – 110 MB | **~15 – 25 MB** | **~20 – 30 MB** |
| **Automation Ecosystem** | **Direct native access** to Node.js Playwright, CDP, Puppeteer, WebdriverIO | Requires child process sidecar for Node.js/Python runners | Requires embedding runtime or IPC to external engines |
| **Cross-Platform Effort**| Single codebase (Windows, macOS, Linux) | Single codebase (web frontend) + native webview quirks | Triple development effort (macOS SwiftUI, Windows WinUI, Linux GTK) |
| **Visual Step Builder** | Web-native (React Flow, Monaco Editor) | Web-native (React Flow, Monaco Editor) | Complex native custom views |

### Architecture Recommendation: **Tauri 2.0 + Node.js Runner Sidecar** (or **Electron 34+**)
- **Selected Baseline**: **Electron 34+ with TypeScript + React** for the MVP phase because the browser automation ecosystem (Playwright, Chrome DevTools Protocol, DOM recording extensions, Monaco code editor) lives natively in the Node.js/browser runtime.
- **Production Evolution**: Transition to **Tauri 2.0** with a bundled Node.js runner sidecar once the core runner stabilizes, reducing application memory footprint to < 60 MB.

---

## 3. Automation Engine Evaluation & Selection

| Feature | Legacy Selenium WebDriver | Playwright (Recommended Core) | WebDriver BiDi (W3C Emerging) |
| :--- | :--- | :--- | :--- |
| **Architecture** | HTTP JSON wire protocol via separate driver process | Direct WebSocket communication over browser devtools protocol | Standardized bi-directional protocol over WebSocket |
| **Driver Management**| Requires per-browser matching binary (`chromedriver`, `geckodriver`) | **Zero driver management**: Bundles pinned browser builds or launches installed Chrome/Edge | Still emerging; requires driver bridge |
| **Synchronization** | Explicit waits required; frequent `ElementNotFoundException` | **Built-in Auto-Wait**: Automatically waits for element actionable states before clicking/typing | Protocol-level waits still in draft |
| **Network Mocking** | Requires third-party proxy (e.g. BrowserMob Proxy) | **Built-in Native Interception**: `page.route()`, HAR recording, mock responses | Supported in CDP, partial in BiDi |
| **Multi-tab & iFrames** | Complex window handle switching | **First-class Contexts**: Direct frame locators (`page.frameLocator(...)`) | Supported |
| **Mobile Automation** | Integrated via Appium | Emulates mobile viewports/user-agents; delegates native apps to Appium | Web only |

### Architecture Recommendation:
- **Primary Engine**: **Playwright** for Web and API automation.
- **Mobile Engine Adapter**: **Appium 2.x** client adapter sharing the same unified locator abstraction.

---

## 4. Subsystem Specifications

### 4.1 Project Model & File Layout

All project configurations use human-readable YAML/JSON:

```text
my-test-project/
├── automate.yaml                      # Project metadata & environments
├── objects/                           # Object Repository (YAML files)
│   ├── login_page.yaml
│   └── dashboard_page.yaml
├── tests/                             # Test Cases
│   ├── auth/
│   │   ├── login_success.test.yaml    # Declarative visual step model
│   │   └── login_success.spec.ts      # Bi-directionally synced TypeScript script
├── suites/                            # Test Suites
│   └── regression.suite.yaml
├── data/                              # Test Data Providers
│   └── users.csv
├── keywords/                          # Reusable Custom Actions
│   └── common_auth.ts
├── reports/                           # Output HTML, JUnit XML, Traces
└── .automate/                         # Local cache & self-healing memory
```

#### `automate.yaml` (Project Descriptor)
```yaml
name: "E-Commerce Test Automation"
version: "1.0.0"
defaultEnvironment: "staging"
environments:
  staging:
    baseUrl: "https://staging.example.com"
  production:
    baseUrl: "https://example.com"
browserSettings:
  browser: "chromium" # chromium, firefox, webkit
  headless: false
  viewport: { width: 1280, height: 720 }
  timeout: 15000
selfHealing:
  enabled: true
  confidenceThreshold: 0.75
```

---

### 4.2 Object Repository & Self-Healing Locator Model

Rather than brittle single-string locators, each object stores a **prioritized locator cascade**:

```yaml
# objects/login_page.yaml
elements:
  - id: "btn_login"
    name: "Login Submit Button"
    description: "Main CTA on login modal"
    strategies:
      - type: "role"
        value: "button[name='Log In']"
        priority: 1
      - type: "testid"
        value: "login-submit-button"
        priority: 2
      - type: "css"
        value: "#modal-login form button.btn-primary"
        priority: 3
      - type: "xpath"
        value: "//button[@type='submit' and contains(., 'Log In')]"
        priority: 4
      - type: "text"
        value: "Log In"
        priority: 5
    selfHealingHistory:
      lastSuccessfulStrategy: "role"
      failCount: 0
```

**Self-Healing Algorithm**:
1. Runner attempts locators in order of priority (`role` -> `testid` -> `css` -> `xpath` -> `text`).
2. If Strategy 1 fails or times out (after a fast 1.5s sub-timeout), Strategy 2 is evaluated immediately.
3. If an alternate strategy succeeds:
   - The step passes without breaking the test run.
   - The runner logs a `SELF_HEALED` warning in the report.
   - The `.automate/healed_locators.json` registry is updated, and the IDE prompts the user: *"Locator for 'btn_login' changed. Accept suggested update?"*

---

### 4.3 Dual-Mode Test Case Representation (Visual <-> Code)

Every test case can be edited in **Visual Step Mode** (for manual testers) and **Code Mode** (for SDETs), with real-time bi-directional synchronization.

#### Declarative Step Model (`login_success.test.yaml`)
```yaml
id: "TC01_LoginSuccess"
name: "Successful User Authentication"
tags: ["auth", "smoke"]
variables:
  - name: "email"
    defaultValue: "user@example.com"
  - name: "password"
    defaultValue: "Secret123!"
steps:
  - action: "openUrl"
    params: { url: "${baseUrl}/login" }
  - action: "setText"
    target: "login_page.txt_email"
    params: { text: "${email}" }
  - action: "setText"
    target: "login_page.txt_password"
    params: { text: "${password}", masked: true }
  - action: "click"
    target: "login_page.btn_login"
  - action: "verifyElementVisible"
    target: "dashboard_page.user_avatar"
    params: { timeout: 10000 }
  - action: "verifyTextEquals"
    target: "dashboard_page.welcome_heading"
    params: { expected: "Welcome back, User!" }
```

#### Synchronized TypeScript Script (`login_success.spec.ts`)
```typescript
import { test, expect } from '@openautomate/core';
import { LoginPage, DashboardPage } from '../objects';

test('TC01_LoginSuccess', async ({ page, vars }) => {
  const loginPage = new LoginPage(page);
  const dashboard = new DashboardPage(page);

  await page.goto('/login');
  await loginPage.txtEmail.fill(vars.email);
  await loginPage.txtPassword.fill(vars.password);
  await loginPage.btnLogin.click();

  await expect(dashboard.userAvatar).toBeVisible({ timeout: 10000 });
  await expect(dashboard.welcomeHeading).toHaveText('Welcome back, User!');
});
```

---

### 4.4 Data-Driven Execution Model

Test suites bind external datasets to test case parameters:

```yaml
# suites/regression.suite.yaml
name: "Nightly Regression Suite"
parallelWorkers: 4
retryOnFailure: 1
tests:
  - testId: "TC01_LoginSuccess"
    enabled: true
    dataProvider:
      type: "csv"
      file: "data/users.csv"
      mapping:
        email: "CSV_COLUMN_EMAIL"
        password: "CSV_COLUMN_PASS"
```

The runner expands the test into $N$ executions where each row in `users.csv` executes as an isolated test case with its own log and screenshot ledger.

---

### 4.5 Execution Engine & Worker Pool Architecture

```mermaid
graph TD
    CLI["OpenAutomate CLI / Desktop UI"] -->|Starts run with options| Master["Execution Master Process"]
    Master -->|Reads project config & suites| Planner["Test Execution Planner"]
    Planner -->|Schedules test batches| Pool["Worker Pool Manager"]

    subgraph Workers["Isolated Subprocess Workers"]
        W1["Worker 1 (Node.js)<br/>Playwright Context 1"]
        W2["Worker 2 (Node.js)<br/>Playwright Context 2"]
        W3["Worker 3 (Node.js)<br/>Playwright Context 3"]
        W4["Worker 4 (Node.js)<br/>Playwright Context 4"]
    end

    Pool --> W1
    Pool --> W2
    Pool --> W3
    Pool --> W4

    W1 -->|IPC Event Stream| Aggregator["Real-Time Log & Event Aggregator"]
    W2 -->|IPC Event Stream| Aggregator
    W3 -->|IPC Event Stream| Aggregator
    W4 -->|IPC Event Stream| Aggregator

    Aggregator -->|WebSockets| UILogger["Desktop UI Live Execution Panel"]
    Aggregator -->|Writes| Reports["HTML Report / JUnit XML / Playwright Trace"]
```

---

### 4.6 Reporting & Diagnostics

Every execution generates:
1. **Interactive HTML Dashboard**:
   - Executive pass/fail metrics, duration histograms, and test suite breakdowns.
   - Expandable step trees with embedded before/after DOM screenshots.
   - Built-in Playwright Trace Viewer link for step-by-step DOM time-travel inspection.
2. **Standard JUnit XML (`results.xml`)**: Clean CI integration for GitHub Actions, GitLab CI, and Jenkins.
3. **Network HAR Recording**: Captures all HTTP requests, status codes, and latencies during test execution.

---

### 4.7 Model Context Protocol (MCP) Server

To provide native integration with AI coding assistants, OpenAutomate will expose an embedded MCP server from Day 1:
- `openautomate_run_test({ testId, browser, headless })`: Executes specific test cases and returns structured step results and error traces.
- `openautomate_inspect_page({ url })`: Navigates to a page and extracts semantic locator candidates.
- `openautomate_generate_test_case({ prompt, pageUrl })`: Drafts declarative YAML steps from a user description.
- `openautomate_heal_locator({ objectId, failureScreenshot })`: Analyzes updated page DOM to propose healed locators.

---

## 5. Architectural Tradeoffs & Experimental Decisions

| Decision Area | Proposed Direction | Alternative Option | Experimentation Plan |
| :--- | :--- | :--- | :--- |
| **GUI Framework** | Electron 34 + React | Tauri 2.0 + Rust | Build a prototype launcher in both; measure memory footprint and Playwright IPC communication latency. |
| **DSL Synchronization** | YAML as canonical source, generated TypeScript | Pure TypeScript with AST parser for visual builder | Test round-trip AST modification (Babel vs Ts-Morph) to ensure manual code edits don't corrupt visual builder nodes. |
| **Self-Healing Threshold** | Multi-strategy weighted scoring | LLM-based DOM element relocalization | Benchmark speed of weighted heuristic scoring (fast, < 50ms) vs local LLM element relocalization (slow, ~1-2s). |
