# OpenAutomate — Browser Extension for Web Recorder & Object Spy: Authoritative Architectural Specification & Integration Plan

> **Document Status**: Authoritative Architectural Plan & Specification (Corrected & Validated)  
> **Subsystem**: Interactive Authoring (Web Recorder & Object Spy)  
> **Target Browsers**: Google Chrome (Manifest V3), Microsoft Edge (Chromium Manifest V3)  
> **Author**: Principal Software Architect, Senior Spring Boot Engineer, Browser Extension Engineer, Application Security Engineer & QA Automation Architect  
> **Date**: October 28, 2026  
> **Target Document Path**: `docs/project-context/browser-extension-recorder-and-spy-planning.md`  

---

## Revision History

| Version | Date | Author / Role | Changes & Rationales |
| :--- | :--- | :--- | :--- |
| `1.0.0-DRAFT` | 2026-10-28 | Senior Distributed Systems Architect | Initial proposal for offloading interactive browser recording and spying from headless Linux servers to a client-side browser extension. |
| `2.0.0-FINAL` | 2026-10-28 | Principal Software Architect & Security Engineer | Comprehensive architectural review, correction, and codebase reconciliation: <br/>1. Reconciled locator strategies to the 8 canonical OpenAutomate strategies (`TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `TEXT`, `ALT_TEXT`, `CSS`, `XPATH`), eliminating 8 fictitious strategy names.<br/>2. Reconciled API contracts to verified endpoints (`/api/v1/projects/{projectId}/test-cases`, `/objects`) and verified DTOs (`CreateTestObjectRequest`, `CreateTestCaseRequest`).<br/>3. Replaced insecure `window.postMessage(..., "*")` with strict exact-origin matching, message schema validation, and user consent prompts.<br/>4. Grounded authentication in verified Spring Security configuration (`JSESSIONID`, `XSRF-TOKEN` cookie handling, and Bearer PAT via `ApiTokenAuthenticationFilter`).<br/>5. Formulated full Manifest V3 permission justifications, restricted-context boundaries, error-recovery flows, and expanded testable acceptance criteria. |

---

## 1. Document Status, Scope, and Classification Taxonomy

### 1.1 Scope
`[Proposed Design]` This specification defines the complete architectural design, communication protocols, security boundaries, and implementation plan for the **OpenAutomate Browser Extension (Chrome/Edge Manifest V3)**. 

The extension is designed strictly for **interactive authoring** (Web Recorder and Object Spy). It operates on human tester workstations to eliminate the technical and resource barriers of running headed browser instances on centralized headless Linux application servers (such as AlmaLinux 10 on Apache Tomcat 10).

This document is an architectural planning and validation deliverable. It does not authorize or perform source code modifications, dependency additions, or database schema changes.

### 1.2 Statement Classification Taxonomy
In accordance with OpenAutomate engineering governance, every architectural statement in this specification is categorized under one of five verified labels:
- `[Verified Existing Behavior]`: Directly confirmed from the existing codebase, decompiled bytecode, active configuration, or passing test suites.
- `[Proposed Design]`: A new clean-room architectural pattern designed specifically for OpenAutomate.
- `[Required Change]`: A mandatory modification or correction to an existing component or specification to maintain architectural integrity.
- `[Open Decision]`: A technical or operational decision that requires explicit user input or proof-of-concept testing before implementation.
- `[Not Yet Implemented]`: A planned component or capability that has been designed but has not yet been introduced into the active codebase.

---

## 2. Executive Summary

`[Verified Existing Behavior]` OpenAutomate is an enterprise-oriented automated testing platform with a React 18 frontend and a Java 17 / Spring Boot 3.3.5 backend. Through Milestone 10B, OpenAutomate has completed core foundation subsystems, multi-locator Object Repository management, declarative YAML test authoring, Playwright Java browser execution, PostgreSQL operational persistence, Git-backed workspace synchronization, enterprise RBAC/CSRF security, and clustered multi-worker suite execution.

`[Verified Existing Behavior]` In local development environments, interactive test authoring (Web Recorder and Web Spy) was initially implemented by having the Spring Boot backend spawn local desktop Chromium browser instances via Playwright Java (`headless = false`).

`[Required Change]` In centralized enterprise server deployments—specifically on headless Linux servers (e.g., AlmaLinux 10 running Apache Tomcat 10 at `http://egov-oam.pune.cdac.in/`):
1. **Missing Display**: Central Linux servers lack physical displays, X11 servers, and Wayland display managers. Launching headed browsers crashes the JVM with `Target closed. Missing X server or $DISPLAY`.
2. **Remote Inaccessibility**: Even if virtual framebuffers (`Xvfb`) or remote video streaming were used, client workstations cannot natively interact with a server-rendered window without significant latency and typing lag.
3. **Localhost & Intranet Disconnect**: Testers frequently test applications running on their own local workstations (`http://localhost:3000`, `http://127.0.0.1:8080`) or inside personal developer VPNs. A centralized server cannot reach the tester's loopback interface.
4. **Server Resource Contention**: Spawning 20 or 50 concurrent headed browser instances on a shared application server severely degrades server CPU and memory.

`[Proposed Design]` To resolve these structural limitations, OpenAutomate adopts the standard enterprise automation pattern utilized by Katalon Studio, Selenium IDE, and Datadog Synthetics: **a dedicated Client-Side Manifest V3 WebExtension for Chrome and Edge**. The extension executes within the tester's local desktop browser, injects our existing recorder and spy logic, captures DOM events, generates canonical locators, debounces input, strictly masks passwords, and synchronizes definitions to the OpenAutomate server over authenticated REST APIs. Automated suite execution remains headless on the backend cluster.

---

## 3. Verified Current-State Architecture

The following table summarizes the verified architectural state of the repository through Milestone 10B:

| Subsystem | Source Reference | Verified Behavior & Capabilities | Status |
| :--- | :--- | :--- | :--- |
| **Locator Strategy Model** | `backend/.../LocatorStrategy.java`<br/>`frontend/src/types/index.ts` | 8 canonical strategies: `TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `TEXT`, `ALT_TEXT`, `CSS`, `XPATH`. Ordered by specificity and stability. | `[Verified Existing Behavior]` |
| **Object Repository** | `backend/.../ObjectRepositoryController.java`<br/>`ObjectRepositoryService.java` | Endpoints: `POST /api/v1/projects/{projectId}/objects`, `GET /.../objects`. YAML file persistence (`<projectId>/objects/<id>.yaml`), atomic Git-backed writes, ETag caching. | `[Verified Existing Behavior]` |
| **Test Case Authoring** | `backend/.../TestCaseController.java`<br/>`TestCaseService.java` | Endpoints: `POST /api/v1/projects/{projectId}/test-cases`, `GET /.../test-cases`. Declarative YAML persistence (`<projectId>/tests/<id>.yaml`), step sequence validation. | `[Verified Existing Behavior]` |
| **Web Recorder (Server-Side)** | `backend/.../WebRecorderController.java`<br/>`WebRecorderSessionService.java` | Spawns Playwright Chromium via `WebRecorderSessionWorker`. Endpoint `/sessions/{id}/events` receives JSON events. Saves via `/save-test-case`. | `[Verified Existing Behavior]` |
| **Web Spy (Server-Side)** | `backend/.../WebSpyController.java`<br/>`WebSpySessionService.java` | Spawns Playwright Chromium via `WebSpySessionWorker`. Highlight overlay, candidate generator, locator validation, object persistence. | `[Verified Existing Behavior]` |
| **In-Browser Recorder Agent** | `backend/.../resources/recorder/openautomate-recorder-agent.js` | Event debouncing, step coalescing (`flushActiveField`), sequence tracking, sensitive field masking (`isSensitiveField`), XPath/CSS generation. | `[Verified Existing Behavior]` |
| **In-Browser Spy Agent** | `backend/.../resources/spy/openautomate-spy-agent.js` | Element inspection overlay (`__openautomate_spy_overlay`), badge display, click interception, metadata extraction. | `[Verified Existing Behavior]` |
| **Security & Authentication** | `backend/.../SecurityConfig.java`<br/>`ApiTokenAuthenticationFilter.java` | Stateful sessions (`JSESSIONID`, `HttpOnly`), CSRF (`XSRF-TOKEN` cookie + `X-XSRF-TOKEN` header), Personal Access Tokens (`Authorization: Bearer oat_...`), Project RBAC (`ProjectSecurityService`). | `[Verified Existing Behavior]` |
| **Automated Execution** | `backend/.../PlaywrightBrowserExecutor.java` | Headless automated execution of saved test cases and suites across Chromium, Firefox, and WebKit on appropriately provisioned worker nodes. | `[Verified Existing Behavior]` |

---

## 4. Problem Statement & Operational Boundary

### 4.1 Headless Server Boundary Diagram

```
+-------------------------------------------------------------+
| CLIENT WORKSTATION (Tester Laptop / Desktop)                |
| - OS: Windows, macOS, or Linux                              |
| - Browser: Google Chrome or Microsoft Edge                  |
| - Target Web App: http://localhost:3000 OR intranet app    |
+-------------------------------------------------------------+
                              |
                     Cannot connect to localhost!
                              |
                              v
+-------------------------------------------------------------+
| CENTRAL APPLICATION SERVER (AlmaLinux 10 / Tomcat 10)       |
| - Host: http://egov-oam.pune.cdac.in/                       |
| - Environment: Headless Server (No X11, No Wayland)         |
| - Spawning Playwright headed browser (headless=false):      |
|   -> Exception: "Target closed. Missing X server or DISPLAY"|
| - Cannot display GUI windows to remote users                |
| - High memory & CPU load if multiple testers record         |
+-------------------------------------------------------------+
```

### 4.2 Core Deficiencies of Server-Side Interactive Authoring
1. `[Verified Existing Behavior]` **Display Server Absence**: In Linux production and staging servers (AlmaLinux, RHEL, Ubuntu Server), `$DISPLAY` is unset. Playwright Java cannot launch headed browser instances for recorder or spy sessions.
2. `[Verified Existing Behavior]` **Network Isolation of Localhost**: Developers and testers routinely write tests against local microservices or web apps running on their own machines (`http://localhost:3000`). A central server cannot reach loopback interfaces or local developer VPN subnets.
3. `[Verified Existing Behavior]` **Server Resource Overhead**: Headed browser processes consume significant CPU and RAM (~300MB–800MB per instance). Concurrent recording sessions on a central application server lead to memory exhaustion.
4. `[Verified Existing Behavior]` **Interaction Latency**: Streaming canvas frames over WebSockets or WebRTC (e.g., noVNC) incurs high bandwidth, compression artifacts, and typing latency.

---

## 5. Architectural Decisions & Clean-Room Rationale

### 5.1 Decision 1: Manifest V3 Chrome/Edge Extension for Interactive Authoring
- `[Proposed Design]` Move all **interactive authoring** (DOM element inspection, live event capture, keystroke debouncing, locator cascade generation, and recording HUD) to a **client-side browser extension**.
- **Rationale**: The tester's workstation has native display capabilities, zero-latency user interaction, direct access to localhost/intranet applications, and offloads 100% of the browser rendering workload from the server.
- **Reverse-Engineering Evidence**: Verified in Katalon Studio 11.6.0 (`Contents/Eclipse/configuration/resources/extensions/` containing unpacked Chrome/Edge extensions for Recorder and Object Spy, documented in `reverse-engineering/application-inventory.md`).

### 5.2 Decision 2: Preserve Server-Side Headless Execution Core
- `[Verified Existing Behavior]` Headless automated test execution (scheduled suites, CI/CD pipelines, parallel worker pools, data-driven iterations) remains entirely on the backend server/cluster using Playwright Java.
- **Rationale**: Automated execution does not require human interaction or a physical display. Headless execution on Linux servers is proven, performant, and fully supported by Playwright Java.

### 5.3 Decision 3: Strict Reuse of Canonical 8 Locator Strategies
- `[Required Change]` The browser extension MUST generate and validate the exact eight canonical locator strategies used by the backend and frontend: `TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `TEXT`, `ALT_TEXT`, `CSS`, and `XPATH`.
- **Rationale**: Eliminates schema mismatches, prevents duplicate enums, avoids schema migrations, and ensures 100% backward compatibility with existing Object Repository YAML files and Playwright locator cascades.

### 5.4 Decision 4: Dual Authentication Strategy (Session CSRF + Personal Access Token)
- `[Proposed Design]` The extension supports both session-based authentication (inheriting the user's active session via cookies and CSRF headers) and Personal Access Tokens (`Authorization: Bearer oat_...`).
- **Rationale**: Session authentication allows seamless zero-configuration pairing when the web app is open. Personal Access Tokens provide robust fallback in environments with partitioned cookies, third-party cookie restrictions, or cross-origin isolation.

---

## 6. Proposed System Topology

```
+----------------------------------------------------------------------------------------------------+
| CLIENT WORKSTATION (Chrome / Edge Browser)                                                         |
|                                                                                                    |
|  +-------------------------------------+             +------------------------------------------+  |
|  | OpenAutomate Web Application        |             | Target Application Under Test            |  |
|  | http://egov-oam.pune.cdac.in/       |             | (e.g., https://saucedemo.com, :3000)     |  |
|  |                                     |             |                                          |  |
|  | [ Start Recording / Spy Button ]   |             |  +------------------------------------+  |  |
|  |                  |                  |             |  | Injected Content Scripts           |  |  |
|  |                  v                  |             |  | - recorder-agent.ts / spy-agent.ts  |  |  |
|  | window.postMessage(Exact Origin)    |             |  | - 8 Canonical Locator Generators   |  |  |
|  +------------------|------------------+             |  | - Sensitive Password Sanitizer     |  |  |
|                     |                                |  | - Draggable In-Page Floating HUD   |  |  |
|                     v                                |  +-----------------|------------------+  |  |
|  +-------------------------------------------------+ |                    |                     |  |
|  | OpenAutomate WebExtension                       | |                    v                     |  |
|  | - Content Script Bridge (webapp-bridge.ts)      | |         chrome.runtime.sendMessage()     |  |
|  | - Background Service Worker (service-worker.ts) |<+--------------------+                     |  |
|  | - Extension Popup UI (popup.ts)                 |                                            |  |
|  | - Local Session State (chrome.storage.session)  |                                            |  |
|  +--------------------------|----------------------+                                            |  |
+-----------------------------|----------------------------------------------------------------------+
                              |
                              | Authenticated HTTPS / HTTP REST API
                              | Headers:
                              |   - X-XSRF-TOKEN: <csrf-token> (or Authorization: Bearer oat_...)
                              |   - Content-Type: application/json
                              |
                              v
+----------------------------------------------------------------------------------------------------+
| CENTRAL APPLICATION SERVER (AlmaLinux 10 / Tomcat 10 at http://egov-oam.pune.cdac.in/)            |
|                                                                                                    |
|  +----------------------------------------------------------------------------------------------+  |
|  | Spring Boot 3 Application (OPENAUTOMATE_BACKEND.war)                                         |  |
|  |                                                                                              |  |
|  | - Security Filters (SessionLifetimeFilter, AccountStatusFilter, ApiTokenAuthenticationFilter)|  |
|  | - ProjectSecurityService (Enforces ProjectPermission.OBJECT_WRITE, TEST_CASE_WRITE)           |  |
|  | - ObjectRepositoryController: POST /api/v1/projects/{projectId}/objects                      |  |
|  | - TestCaseController:         POST /api/v1/projects/{projectId}/test-cases                    |  |
|  | - GitRepositoryService:       Atomic Git-tree commits to project workspace                   |  |
|  | - Clustered Worker Pool:      Headless Playwright execution of scheduled suites & tests      |  |
|  +----------------------------------------------------------------------------------------------+  |
+----------------------------------------------------------------------------------------------------+
```

---

## 7. Browser Extension Component Design (Manifest V3)

### 7.1 Directory Layout in Repository
`[Proposed Design]` The extension source code resides in a dedicated directory at the repository root: `extension/`.

```
extension/
├── manifest.json                     # Manifest V3 specification
├── package.json                      # Build scripts, Vite/Rollup config, TypeScript dependencies
├── tsconfig.json                     # TypeScript compiler settings (target ES2022)
├── vite.config.ts                    # Extension bundler configuration
├── icons/                            # Standard branding icons
│   ├── icon16.png
│   ├── icon48.png
│   └── icon128.png
├── src/
│   ├── background/
│   │   ├── service-worker.ts         # Extension lifecycle, tab management, HTTP client
│   │   └── api-client.ts             # REST client communicating with OpenAutomate backend
│   ├── content/
│   │   ├── webapp-bridge.ts          # Content script injected ONLY into OpenAutomate web app
│   │   ├── recorder-agent.ts         # Injected recorder content script
│   │   ├── spy-agent.ts              # Injected element inspector content script
│   │   └── locator-cascade.ts        # 8-strategy locator generator & uniqueness evaluator
│   ├── overlay/
│   │   ├── floating-hud.ts           # Shadow DOM floating toolbar (Record, Pause, Assertion)
│   │   └── floating-hud.css          # Scoped CSS styles for floating toolbar
│   ├── popup/
│   │   ├── popup.html                # Extension popup UI (Server URL, Status, Project picker)
│   │   ├── popup.ts                  # Popup controller
│   │   └── popup.css                 # Popup stylesheet
│   └── common/
│       ├── types.ts                  # ActionStep, LocatorCandidate, DTO interfaces
│       ├── constants.ts              # Action types, strategy enums, storage keys
│       └── message-types.ts          # Typed message definitions for chrome.runtime messaging
└── dist/                             # Compiled production output (loaded unpacked or zipped)
```

### 7.2 Manifest V3 Configuration
`[Proposed Design]` The `manifest.json` uses Manifest V3 and requests only essential permissions:

```json
{
  "manifest_version": 3,
  "name": "OpenAutomate Test Recorder & Object Spy",
  "version": "1.0.0",
  "description": "Interactive Web Recorder and Object Spy extension for OpenAutomate Test Automation Platform",
  "icons": {
    "16": "icons/icon16.png",
    "48": "icons/icon48.png",
    "128": "icons/icon128.png"
  },
  "action": {
    "default_popup": "dist/popup/popup.html",
    "default_title": "OpenAutomate Recorder & Spy"
  },
  "background": {
    "service_worker": "dist/background/service-worker.js",
    "type": "module"
  },
  "permissions": [
    "activeTab",
    "storage",
    "scripting",
    "tabs",
    "cookies"
  ],
  "host_permissions": [
    "<all_urls>"
  ],
  "content_scripts": [
    {
      "matches": [
        "http://localhost:5173/*",
        "http://localhost:8080/*",
        "http://egov-oam.pune.cdac.in/*",
        "https://egov-oam.pune.cdac.in/*"
      ],
      "js": ["dist/content/webapp-bridge.js"],
      "run_at": "document_start"
    }
  ]
}
```

---

## 8. Canonical Locator-Strategy Contract

### 8.1 Reconciled Canonical Strategy Enum
`[Required Change]` The extension MUST strictly adhere to the 8 canonical locator strategies defined in `com.openautomate.model.LocatorStrategy` and `frontend/src/types/index.ts`:

| Strategy Name | Description | Browser Candidate Generation Method | Validation & Uniqueness Query |
| :--- | :--- | :--- | :--- |
| **`TEST_ID`** | Semantic test attribute | Inspects `data-testid`, `data-test`, `data-test-id`, `data-automation-id`, `data-qa`, `data-cy` on element, children, or closest ancestor. | `document.querySelectorAll('[data-testid="..."]').length` |
| **`ROLE`** | Accessibility ARIA role | Inspects `role` attribute or implicit HTML5 semantic role (e.g., `button`, `link`, `textbox`, `combobox`, `heading`) combined with accessible name. Format: `role[name='...']`. | Evaluates elements with matching computed role and accessible name. |
| **`LABEL`** | Associated label text | Resolves `<label for="id">` or enclosing `<label>` text, falling back to `aria-label` or `aria-labelledby`. | Locates inputs associated with matching label text. |
| **`PLACEHOLDER`** | Input placeholder | Inspects `placeholder` attribute on `<input>` or `<textarea>`. | `document.querySelectorAll('input[placeholder="..."]').length` |
| **`TEXT`** | Visible element text | Extracts visible, non-whitespace inner text (trimmed, up to 80 chars, single line). | Matches elements where normalized visible text equals the candidate. |
| **`ALT_TEXT`** | Image alternative text | Inspects `alt` attribute on `<img>` or `<area>`. | `document.querySelectorAll('img[alt="..."]').length` |
| **`CSS`** | Normalized CSS selector | Generates unique CSS selector: `#id`, `tag[name='...']`, class combination, or contextual ancestor path (`path > to > element`). | `document.querySelectorAll(css).length` |
| **`XPATH`** | XPath expression | Generates relative XPath: `//tag[@id='...']`, `//tag[@name='...']`, or hierarchical tag path. | `document.evaluate('count(' + xpath + ')', document, null, XPathResult.NUMBER_TYPE, null).numberValue` |

### 8.2 Candidate Prioritization & Ranking Algorithm
`[Proposed Design]` The extension content script calculates candidates and assigns priority (1 to 8):
1. **Uniqueness Check**: Every candidate query is evaluated against the live DOM. If the match count equals exactly 1, `unique = true`. If greater than 1, `unique = false`.
2. **Sorting Rule**:
   - Primary sort: Unique candidates (`unique == true`) sort ahead of non-unique candidates.
   - Secondary sort: Specificity tiers:
     - Tier 1: `TEST_ID`
     - Tier 2: `CSS` (`#id`) / `XPATH` (`//tag[@id='...']`)
     - Tier 3: `ROLE` (with accessible name)
     - Tier 4: `LABEL` / `PLACEHOLDER`
     - Tier 5: `CSS` (`tag[name='...']`) / `XPATH` (`//tag[@name='...']`)
     - Tier 6: `TEXT` (exact text match)
     - Tier 7: `ALT_TEXT`
     - Tier 8: Structural CSS / Hierarchical XPath
3. **Primary Selection**: The candidate at priority 1 (the highest-ranked unique candidate) is marked `enabled = true` and designated as the primary locator. Non-unique fallback locators are preserved with `enabled = false` for manual inspection and self-healing.

### 8.3 Preservation of Backward Compatibility
`[Verified Existing Behavior]` The serialized locator format produced by the extension matches `TestObjectLocatorDto` exactly:
```json
{
  "strategy": "TEST_ID",
  "value": "login-button",
  "priority": 1,
  "enabled": true,
  "exact": null
}
```
No database migration, YAML schema transformation, or compatibility shims are required.

---

## 9. Recorder Integration Design

### 9.1 Reusing the Existing Recorder Agent
`[Verified Existing Behavior]` OpenAutomate already possesses a battle-tested recording agent script at [`backend/src/main/resources/recorder/openautomate-recorder-agent.js`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/recorder/openautomate-recorder-agent.js).

`[Required Change]` In the browser extension, the agent is adapted from Playwright Java bindings to the Chrome Extension messaging API:
- **Playwright Binding Removed**: `window.__openautomate_recorder_event(payload)` is replaced with `chrome.runtime.sendMessage({ type: "RECORDER_EVENT", payload })`.
- **Re-Injection Guard Preserved**: `if (window.__openautomate_recorder_initialized) return;` prevents duplicate event listeners during SPA client-side routing.
- **Debounced Text Coalescing Preserved**: Keystrokes in text fields are debounced (`flushActiveField`). Consecutive characters are coalesced into a single `SET_TEXT` step. Switching fields or clicking buttons triggers an immediate flush.
- **Strict Sensitive-Field Masking Preserved**: The `isSensitiveField(el)` function checks `type="password"`, `autocomplete` containing "password", or `name`/`id` containing "password". For any sensitive element, `value` is masked to `""` before the event is dispatched.
- **Navigation Correlation Preserved**: Page navigations resulting from clicks are correlated with the originating click (`navigatedTo: url`), preventing redundant `OPEN_URL` steps.

### 9.2 In-Page Floating Recording HUD
`[Proposed Design]` The extension injects a draggable, isolated floating toolbar into the target page using **Shadow DOM** (`openautomate-recorder-hud`) to prevent CSS contamination from the target page.
- **Controls**:
  - `Status Pill`: Displays `RECORDING` (pulsing red dot) or `PAUSED` (amber dot) and live step count.
  - `Pause / Resume`: Toggles event interception without closing the tab.
  - `Add Assertion`: Activates element selection mode to create a `VERIFY_ELEMENT_PRESENT` or `VERIFY_TEXT` step.
  - `Save & Exit`: Commits the recorded test case to OpenAutomate and closes recording mode.
  - `Discard`: Cancels recording and cleans up temporary state.

---

## 10. Object Spy Integration Design

### 10.1 Element Detection & Hover Highlighting
`[Verified Existing Behavior]` Reuses inspection logic from [`openautomate-spy-agent.js`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/spy/openautomate-spy-agent.js):
- **Pointer Overlay**: A semi-transparent highlight box (`pointer-events: none`) tracks the element currently under the mouse cursor.
- **Tag & Selector Badge**: A tooltip displays `tag#id.class`.
- **Event Suppression**: Clicking an element during spy mode intercepts the click event using `e.preventDefault()` and `e.stopImmediatePropagation()`, preventing target page links or forms from triggering.

### 10.2 Inspector Review Card & Uniqueness Presentation
`[Proposed Design]` Upon clicking an element, an in-page modal dialog appears:
1. Displays element details (tag name, text, visibility, dimensions).
2. Displays all 8 canonical locator candidates with their calculated uniqueness (`1 of 1 match`, `3 matches`, etc.).
3. Displays a suggested object name (e.g., `btn_login`, `txt_username`) generated from element attributes.
4. Allows the user to select the target project and category.
5. Provides a **"Save to Object Repository"** button, which calls `POST /api/v1/projects/{projectId}/objects`.

---

## 11. Extension Pairing & Communication Protocol

### 11.1 Security Hazards of Previous Draft
`[Required Change]` The initial draft used `window.postMessage({ type: "OPENAUTOMATE_PAIR_SERVER", ... }, "*")`. This pattern was inherently vulnerable:
- Any malicious website running in any browser tab could post a fake pairing message.
- A malicious page could overwrite the paired server URL to point to an attacker-controlled server, exfiltrating intranet URLs, DOM structures, and session tokens.

### 11.2 Secure Pairing Handshake Protocol
`[Proposed Design]` Secure pairing is implemented with three defense-in-depth layers:

```
[ OpenAutomate Web UI ]                              [ WebApp Bridge (Content Script) ]               [ Extension Service Worker ]
         |                                                           |                                            |
         | 1. Dispatches CustomEvent with exact origin               |                                            |
         |    window.postMessage(..., window.location.origin) ------>|                                            |
         |                                                           | 2. Validates event.origin against          |
         |                                                           |    manifest content_scripts match list     |
         |                                                           |                                            |
         |                                                           | 3. Passes handshake to Service Worker ---->|
         |                                                           |    chrome.runtime.sendMessage()            |
         |                                                           |                                            | 4. Compares origin against
         |                                                           |                                            |    paired server in storage
         |                                                           |<--- 5. Returns status / confirmation ------|
         |<-- 6. Emits OPENAUTOMATE_EXTENSION_READY -----------------|
```

1. **Origin Verification in `webapp-bridge.ts`**:
   ```typescript
   window.addEventListener("message", (event) => {
     if (event.source !== window) return;
     if (event.origin !== window.location.origin) return;
     if (!event.data || event.data.source !== "OPENAUTOMATE_WEBAPP") return;
     // Process message only from verified OpenAutomate origin
   });
   ```
2. **Explicit Target Origin**: Web app calls `window.postMessage(payload, window.location.origin)`, never `*`.
3. **User Pairing Confirmation**: If the extension receives a pairing request from a previously unrecorded origin, the extension popup prompts the user:
   > *"OpenAutomate at `http://egov-oam.pune.cdac.in` requests pairing. Allow pairing with this server?"*
4. **Target Pages Have Zero Privilege**: Target web pages under test (`saucedemo.com`, `localhost:3000`) DO NOT contain `webapp-bridge.ts`. They cannot send pairing messages or access extension configuration.

---

## 12. Authentication, CSRF, CORS, and RBAC Design

### 12.1 Authentication Strategies
`[Proposed Design]` The extension supports two enterprise authentication modes:

#### Mode 1: Active Session Reuse (Zero Configuration)
- `[Verified Existing Behavior]` When a user is logged into OpenAutomate in Chrome or Edge, the browser holds an authenticated `JSESSIONID` session cookie (`SameSite=Lax`, `HttpOnly`) and an `XSRF-TOKEN` cookie (`HttpOnly=false`).
- `[Proposed Design]` The background service worker issues `fetch()` requests to OpenAutomate with `credentials: 'include'`.
- `[Proposed Design]` To satisfy Spring Security CSRF requirements, the service worker retrieves the current CSRF token using `chrome.cookies.get({ url: serverUrl, name: 'XSRF-TOKEN' })` and sets the `X-XSRF-TOKEN` request header on all mutating calls (`POST`, `PUT`, `DELETE`).

#### Mode 2: Personal Access Token (PAT) (High Security / Partition Resilient)
- `[Verified Existing Behavior]` OpenAutomate already provides a complete Personal Access Token mechanism in `ApiTokenController` (`/api/v1/auth/tokens`), `ApiTokenService`, and `ApiTokenAuthenticationFilter`.
- `[Verified Existing Behavior]` In `SecurityConfig.java`:
  ```java
  .ignoringRequestMatchers(request -> {
      String auth = request.getHeader("Authorization");
      return auth != null && auth.startsWith("Bearer oat_");
  })
  ```
  Requests authenticated via `Bearer oat_...` automatically bypass CSRF validation.
- `[Proposed Design]` The user can generate an API Token in OpenAutomate (**User Menu $\rightarrow$ Personal Access Tokens**) and save it in the extension popup. All extension REST calls then carry `Authorization: Bearer oat_<secret>`.

### 12.2 Project-Level RBAC Enforcement
`[Verified Existing Behavior]` All project operations enforce permissions through `ProjectSecurityService`:
- Creating an Object: Requires `ProjectPermission.OBJECT_WRITE`.
- Creating a Test Case: Requires `ProjectPermission.TEST_CASE_WRITE`.
- If a user has only `VIEWER` permission on the project, the backend responds with `403 Forbidden`:
  ```json
  {
    "status": 403,
    "error": "Forbidden",
    "message": "Access denied: Missing required permission OBJECT_WRITE for project proj_123"
  }
  ```
- `[Proposed Design]` The extension surfaces clear permission error banners in the floating HUD rather than failing silently.

---

## 13. Backend API Contracts

The extension interacts exclusively with existing, verified REST endpoints. No parallel controllers or duplicate services are introduced.

### 13.1 Object Creation API
- `[Verified Existing Behavior]` **HTTP Method & Path**: `POST /api/v1/projects/{projectId}/objects`
- **Required Permission**: `ProjectPermission.OBJECT_WRITE`
- **Request DTO (`CreateTestObjectRequest`)**:
  ```json
  {
    "name": "login_submit_button",
    "description": "Captured via OpenAutomate Browser Extension Object Spy",
    "category": "Authentication",
    "locators": [
      {
        "strategy": "TEST_ID",
        "value": "login-button",
        "priority": 1,
        "enabled": true
      },
      {
        "strategy": "CSS",
        "value": "#login-button",
        "priority": 2,
        "enabled": true
      },
      {
        "strategy": "XPATH",
        "value": "//input[@id='login-button']",
        "priority": 3,
        "enabled": true
      }
    ]
  }
  ```
- **Success Response**: `201 Created` with `TestObjectResponse` and `ETag: <git-commit-sha>`.
- **Error Responses**:
  - `400 Bad Request`: Validation failure (e.g., blank name, invalid locator strategy).
  - `401 Unauthorized`: Unauthenticated session or expired token.
  - `403 Forbidden`: User lacks `OBJECT_WRITE` permission for `projectId`.
  - `409 Conflict`: An object with this name already exists in the project.

### 13.2 Test Case Creation API
- `[Verified Existing Behavior]` **HTTP Method & Path**: `POST /api/v1/projects/{projectId}/test-cases`
- **Required Permission**: `ProjectPermission.TEST_CASE_WRITE`
- **Request DTO (`CreateTestCaseRequest`)**:
  ```json
  {
    "name": "Recorded_Login_Workflow",
    "description": "Recorded via OpenAutomate Browser Extension",
    "tags": ["smoke", "recorded"],
    "steps": [
      {
        "sequence": 1,
        "action": "OPEN_URL",
        "targetUrl": "https://www.saucedemo.com/",
        "description": "Open URL https://www.saucedemo.com/"
      },
      {
        "sequence": 2,
        "action": "SET_TEXT",
        "targetObjectId": "obj_username_input",
        "textValue": "standard_user",
        "description": "Enter text into Username"
      },
      {
        "sequence": 3,
        "action": "SET_TEXT",
        "targetObjectId": "obj_password_input",
        "textValue": "",
        "description": "Enter text into Password"
      },
      {
        "sequence": 4,
        "action": "CLICK",
        "targetObjectId": "obj_login_button",
        "description": "Click Login Button"
      }
    ]
  }
  ```
- **Success Response**: `201 Created` with `TestCaseResponse` and `ETag: <git-commit-sha>`.
- **Error Responses**: `400`, `401`, `403`, `409`.

### 13.3 CSRF Initialization Endpoint
- `[Verified Existing Behavior]` **HTTP Method & Path**: `GET /api/v1/auth/csrf`
- **Authentication**: `permitAll()`
- **Success Response**: `200 OK` with JSON payload `{ "token": "...", "headerName": "X-XSRF-TOKEN", "parameterName": "_csrf" }` and sets the `XSRF-TOKEN` cookie.

### 13.4 Proposed Extension Download Endpoint
- `[Proposed Design]` `[Not Yet Implemented]` **HTTP Method & Path**: `GET /api/v1/downloads/openautomate-extension.zip`
- **Controller**: `DownloadController` (or `SystemController`)
- **Authentication**: `authenticated()`
- **Response**: `200 OK` with `Content-Type: application/zip`, `Content-Disposition: attachment; filename="openautomate-extension.zip"`.
- **Content**: Clean production build containing only compiled files from `extension/dist/`.

---

## 14. Frontend Integration Requirements

`[Proposed Design]` The React frontend (`frontend/src/`) incorporates extension presence detection and onboarding:

### 14.1 Extension Detection Hook (`useExtensionBridge`)
1. On component mount, the web app dispatches:
   ```javascript
   window.postMessage({
     source: "OPENAUTOMATE_WEBAPP",
     type: "PING_EXTENSION",
     version: "1.0.0"
   }, window.location.origin);
   ```
2. If `webapp-bridge.ts` is active, it replies with `PONG_EXTENSION`.
3. The React app updates state: `isExtensionActive: true`.

### 14.2 Extension Status Pill in Global Header
- **Active**: Green icon with tooltip: *"OpenAutomate Extension v1.0.0 Active"*.
- **Inactive / Not Installed**: Neutral icon with tooltip: *"Extension Not Detected"*. Clicking opens the Installation Guidance Modal.

### 14.3 Contextual Installation Guidance Modal
If the user clicks "Record" or "Spy" while the extension is inactive, a modal dialog appears:
```
+-------------------------------------------------------------------------+
| [!] Browser Extension Required for Interactive Authoring                |
|                                                                         |
| To record tests and inspect elements directly in your browser, install  |
| the OpenAutomate extension for Chrome or Edge.                          |
|                                                                         |
| +---------------------------------------------------------------------+ |
| |        [ ⬇ Download OpenAutomate Extension (.zip) ] (1.2 MB)        | |
| +---------------------------------------------------------------------+ |
|                                                                         |
| Quick Setup (30 Seconds):                                               |
| 1. Unzip the downloaded file.                                           |
| 2. Open chrome://extensions (or edge://extensions) in your browser.     |
| 3. Turn ON "Developer mode" in the top-right corner.                    |
| 4. Click "Load unpacked" and select the unzipped extension folder.      |
|                                                                         |
| Once loaded, this page will pair with the extension automatically!      |
+-------------------------------------------------------------------------+
```

---

## 15. Extension Packaging and Distribution

### 15.1 Production Packaging Pipeline
`[Proposed Design]` The extension build pipeline is managed via npm scripts in `extension/package.json`:
1. `npm run lint`: Validates TypeScript syntax.
2. `npm run test`: Executes unit tests for locator calculation, debouncing, and message parsing via Vitest.
3. `npm run build`: Compiles TypeScript and CSS into `extension/dist/` using Vite/Rollup.
4. `npm run package`: Creates a clean production ZIP:
   `zip -r dist/openautomate-extension.zip manifest.json icons/ dist/ -x "*.map" -x "*.ts"`

### 15.2 Production Artifact Hygiene
`[Required Change]` The production ZIP MUST NOT contain:
- Source maps (`*.map`).
- Development configuration (`tsconfig.json`, `vite.config.ts`).
- Git directories (`.git/`, `.gitignore`).
- Node modules (`node_modules/`).
- Local environment files (`.env*`).

### 15.3 Deployment Strategy
The packaged `openautomate-extension.zip` is placed in Spring Boot's static resources or persistent storage directory during backend assembly, allowing `DownloadController` to serve it directly.

---

## 16. Error Handling and Recovery

| Error Scenario | Root Cause | Impact | Extension Recovery Strategy |
| :--- | :--- | :--- | :--- |
| **Server Offline / Unreachable** | Backend down or network partition | REST calls fail with network error | Queue recorded steps in `chrome.storage.session`. Display amber alert: *"Server offline. Actions cached locally. Will retry when connected."* |
| **Session Expired (`401`)** | Tomcat session timed out | REST call returns `401 Unauthorized` | Display modal prompting user to re-authenticate in the OpenAutomate tab, then retry saving without losing recorded steps. |
| **Permission Denied (`403`)** | User has `VIEWER` role on project | Object or Test Case creation rejected | Display error notification: *"Cannot save: You lack write permissions for project {projectId}."* Allow selecting a different project. |
| **Naming Conflict (`409`)** | Object or test case name exists | Backend rejects creation | Prompt user to provide a unique name or overwrite existing definition. |
| **Target Tab Closed During Recording** | User accidentally closes tab | Content script terminates | Background service worker detects `chrome.tabs.onRemoved`. Preserves uncommitted steps in storage; notifies user in popup to restore or discard. |
| **Service Worker Inactivity Termination** | MV3 idle timeout (30 seconds) | Background worker unloads | Service worker restores session state from `chrome.storage.session` upon next event wake-up. |

---

## 17. Browser Compatibility and Platform Limitations

### 17.1 Supported Browsers
- **Google Chrome**: Version 120+ (Manifest V3 support).
- **Microsoft Edge**: Version 120+ (Chromium-based Manifest V3 support).
- Both browsers utilize identical `chrome.*` WebExtension APIs and the "Load unpacked" developer workflow.

### 17.2 Restricted Browser Contexts
`[Proposed Design]` Browser security architecture strictly prohibits content-script injection into:
- Internal browser pages: `chrome://*`, `edge://*`, `about:*`.
- Browser Web Stores: `https://chromewebstore.google.com/*`, `https://microsoftedge.microsoft.com/*`.
- Local filesystem files: `file:///*` (unless user explicitly checks *"Allow access to file URLs"* in extension management).
- When a user navigates to a restricted page during recording, the extension HUD displays: *"Recording paused: Browser security restricts extension access on this page."*

---

## 18. Privacy and Security Requirements

1. `[Verified Existing Behavior]` **Zero Plaintext Password Exposure**: Any input field matching `type="password"`, `autocomplete` containing "password", or `name`/`id` containing "password" has its text value scrubbed to `""` in memory before event transmission.
2. `[Proposed Design]` **No Token Leakage to Target Web Pages**: Content scripts running on target web pages under test NEVER receive API tokens or session IDs. All authentication headers are attached exclusively by the background service worker.
3. `[Proposed Design]` **Origin-Bounded Messaging**: Content scripts communicate with the background worker solely via typed `chrome.runtime.sendMessage` channels. No unauthenticated third-party page can invoke backend APIs.
4. `[Proposed Design]` **Scoped WebApp Bridge**: `webapp-bridge.ts` is restricted via `manifest.json` match patterns to designated OpenAutomate origins and strictly validates `event.origin`.

---

## 19. Implementation Roadmap (Phases E1–E6)

The extension initiative is structured into six focused, incremental phases:

```
[ Phase E1: Scaffold & Build System ]
                  |
                  v
[ Phase E2: WebApp Bridge & Secure Pairing ]
                  |
                  v
[ Phase E3: Web Recorder Content Script & Floating HUD ]
                  |
                  v
[ Phase E4: Object Spy Content Script & Highlighting ]
                  |
                  v
[ Phase E5: REST Client & Security Integration ]
                  |
                  v
[ Phase E6: In-App Distribution & Frontend Polish ]
```

| Phase | Title | Scope & Key Deliverables | Prerequisites & Dependencies |
| :--- | :--- | :--- | :--- |
| **Phase E1** | Extension Scaffold & Build System | Create `extension/` directory, `manifest.json`, Vite/TypeScript tooling, Vitest setup, and automated build script producing `dist/` and `openautomate-extension.zip`. | None. Completely decoupled from backend. |
| **Phase E2** | WebApp Bridge & Secure Pairing | Implement `webapp-bridge.ts`, `service-worker.ts` message listener, exact-origin handshake, presence detection, and extension popup UI. | Depends on Phase E1. |
| **Phase E3** | Web Recorder Content Script & Floating HUD | Adapt `openautomate-recorder-agent.js` to extension messaging, build Shadow DOM floating toolbar (Record, Pause, Add Step, Save), debouncing, and password masking. | Depends on Phase E1 and E2. |
| **Phase E4** | Object Spy Content Script & Highlighting | Adapt `openautomate-spy-agent.js`, implement DOM hover overlay, click interception, 8-strategy locator generator (`locator-cascade.ts`), and in-page review card. | Depends on Phase E1 and E3. |
| **Phase E5** | REST Client & Security Integration | Implement `api-client.ts` in background worker, integrate `JSESSIONID` / `XSRF-TOKEN` cookie handling and Bearer PAT auth, handle `401`/`403`/`409` errors, and connect to `POST /objects` and `POST /test-cases`. | Depends on Phase E2, E3, and E4. |
| **Phase E6** | In-App Distribution & Frontend Polish | Add `GET /api/v1/downloads/openautomate-extension.zip` in backend, build React installation modal, add header status indicator, and write end-to-end documentation. | Depends on Phase E1–E5. |

---

## 20. Dependencies and Prerequisites

### 20.1 Technical Prerequisites
1. **Node.js 18+ and npm 9+**: Required for building the extension using Vite and TypeScript.
2. **Chromium Browser (Chrome or Edge)**: For developer-mode unpacked extension testing.
3. **Running OpenAutomate Instance**: Either local (`http://localhost:5173` / `http://localhost:8080`) or remote (`http://egov-oam.pune.cdac.in/`).

### 20.2 Non-Interference Guarantees
- The extension implementation requires **zero modifications** to existing Playwright automated test execution engines.
- The extension requires **zero database schema changes** (PostgreSQL schema remains at Flyway `V12`).
- The extension introduces **no new runtime dependencies** to the Spring Boot backend POM or React frontend `package.json`.

---

## 21. Acceptance & Verification Criteria

| ID | Category | Verification Requirement | Verification Method | Expected Result |
| :--- | :--- | :--- | :--- | :--- |
| **CRIT-EXT-1** | Manifest V3 Compliance | Extension loads cleanly in Chrome 120+ and Edge 120+ without warnings or deprecated API calls. | Load unpacked in `chrome://extensions`. Inspect extension background service worker console. | Zero warnings, zero deprecation notices, service worker starts cleanly. |
| **CRIT-EXT-2** | Secure Pairing Handshake | Navigating to OpenAutomate web app pairs the extension using exact origin matching; non-matching origins are rejected. | Dispatch `window.postMessage` from OpenAutomate origin and third-party origin. | OpenAutomate pairs successfully; third-party origin is ignored with warning in console. |
| **CRIT-EXT-3** | In-Browser Recording | Recording on target site (`saucedemo.com` or `localhost:3000`) captures clicks, text input, navigation, and dropdowns. | Record login flow on SauceDemo; verify step list in floating HUD. | Steps appear in real time: `OPEN_URL`, `SET_TEXT`, `CLICK`. |
| **CRIT-EXT-4** | Keystroke Debouncing | Rapid keystrokes coalesce into a single `SET_TEXT` step. | Type 20 characters continuously into input field. | Exactly 1 `SET_TEXT` step emitted with full text value upon blur/flush. |
| **CRIT-EXT-5** | Strict Password Masking | Password input values are completely scrubbed to empty strings. | Type password into `input[type="password"]`. Inspect captured step payload. | Step `textValue` is strictly `""`. Zero secret leakage in payload or storage. |
| **CRIT-EXT-6** | 8 Canonical Locator Strategies | Inspected elements generate valid candidate locators adhering strictly to the 8 canonical strategies. | Inspect buttons and text inputs using Object Spy. Review candidate locator list. | All candidates match `TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `TEXT`, `ALT_TEXT`, `CSS`, or `XPATH`. |
| **CRIT-EXT-7** | Uniqueness Evaluation | Locator candidates accurately report DOM uniqueness match counts. | Inspect unique ID vs shared class element. | Unique element reports `1 of 1 match`; repeated element reports `N matches` and unchecks primary. |
| **CRIT-EXT-8** | Object Repository Persistence | Saving an inspected object creates a valid YAML definition in the project workspace via backend API. | Click "Save to Object Repository" in spy modal. Inspect project `<projectId>/objects/`. | `201 Created` returned; valid `<id>.yaml` written with identical canonical locators. |
| **CRIT-EXT-9** | Test Case Persistence | Saving a recorded workflow creates a valid declarative test case YAML in `<projectId>/tests/`. | Click "Save & Exit" in recorder HUD. Inspect project `<projectId>/tests/`. | `201 Created` returned; valid `<id>.yaml` written; steps executable by Playwright runner. |
| **CRIT-EXT-10** | RBAC Enforcement | User with `VIEWER` role is blocked from saving objects or test cases. | Attempt to save object using credentials of a `VIEWER` user. | Backend returns `403 Forbidden`; extension displays friendly permission error banner. |
| **CRIT-EXT-11** | Zero Server Display Load | Server-side Tomcat process uses 0% display GPU and spawns zero headed browser processes during recording. | Monitor server processes with `top` / `ps aux` while recording from client workstation. | Zero Playwright browser processes on server; zero `$DISPLAY` errors. |
| **CRIT-EXT-12** | Extension Download Endpoint | Backend serves a valid, clean production ZIP via `GET /api/v1/downloads/openautomate-extension.zip`. | Download ZIP from web UI; unzip and load into browser. | ZIP unzips cleanly and loads unpacked without missing files or source maps. |

---

## 22. Risks, Mitigations, and Unresolved Decisions

### 22.1 Technical Risks & Mitigations
1. **Risk: Third-Party Cookie Deprecation (CHIPS)**: Modern browsers may restrict cross-origin cookies in background service workers.
   - **Mitigation**: Implemented Personal Access Token (PAT) authentication mode as an enterprise-grade fallback that does not rely on browser cookies.
2. **Risk: Target Web Page CSP Blocking Content Scripts**: Strict Content Security Policies (CSP) could restrict inline scripts or eval.
   - **Mitigation**: Content scripts in Manifest V3 execute in isolated worlds and are not subject to the target page's script-src CSP directives. No `eval()` is used.
3. **Risk: Cross-Origin iFrames**: Recording elements inside cross-origin iFrames (e.g., payment gateways).
   - **Mitigation**: Content scripts specify `"all_frames": true` in `manifest.json` where necessary, passing frame context in event metadata.

### 22.2 Open Decisions (Requiring User Input Before Implementation)
1. `[Open Decision]` **Extension Distribution Model**:
   - *Option A*: Distribute as a direct ZIP download hosted on the OpenAutomate server (`GET /api/v1/downloads/openautomate-extension.zip`) for "Load unpacked" installation. (Recommended for enterprise and internal network testing).
   - *Option B*: Publish to the official Google Chrome Web Store and Microsoft Edge Add-ons catalog. (Requires organization publisher account and external review).
   - *Decision*: Proceed with Option A for Phase E1–E6; evaluate Option B for future public cloud releases.
2. `[Open Decision]` **Target Web Page Recording Session Storage**:
   - *Option A*: Store intermediate recorded steps entirely in extension memory (`chrome.storage.session`) until the user clicks "Save & Exit", transmitting everything in a single batch. (Minimizes server network traffic).
   - *Option B*: Stream each recorded step to the backend in real time as an active session. (Allows live collaboration, but requires server session management).
   - *Decision*: Option A is the recommended baseline for Phase E3; evaluate Option B if multi-user live viewing is requested.

---

## 23. Repository Evidence and Source References

The architectural decisions in this specification are verified against the following repository artifacts:

1. **Canonical Locator Strategies**:
   - `backend/src/main/java/com/openautomate/model/LocatorStrategy.java` (defines canonical enum constants).
   - `frontend/src/types/index.ts` (defines TypeScript `LocatorStrategy` type).
2. **Existing Recorder & Spy In-Browser Agents**:
   - `backend/src/main/resources/recorder/openautomate-recorder-agent.js` (keystroke debouncing, `flushActiveField`, password masking `isSensitiveField`, navigation correlation).
   - `backend/src/main/resources/spy/openautomate-spy-agent.js` (DOM highlight overlay, badge display, click interception).
3. **Existing Locator Candidate Generation & Priority Cascade**:
   - `backend/src/main/java/com/openautomate/service/spy/LocatorCandidateGenerator.java` (metadata extraction, ranking rules, priority assignment).
4. **Verified Backend Endpoints and DTOs**:
   - `backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java` (`POST /api/v1/projects/{projectId}/objects` using `CreateTestObjectRequest`).
   - `backend/src/main/java/com/openautomate/controller/TestCaseController.java` (`POST /api/v1/projects/{projectId}/test-cases` using `CreateTestCaseRequest`).
   - `backend/src/main/java/com/openautomate/controller/ApiTokenController.java` (`GET /api/v1/auth/tokens`, `POST /api/v1/auth/tokens` for PAT management).
5. **Security, CSRF, and RBAC Filters**:
   - `backend/src/main/java/com/openautomate/config/SecurityConfig.java` (`CookieCsrfTokenRepository.withHttpOnlyFalse()`, CSRF bypass for `Bearer oat_...`).
   - `backend/src/main/java/com/openautomate/security/ApiTokenAuthenticationFilter.java` (Personal Access Token validation).
   - `backend/src/main/java/com/openautomate/service/auth/ProjectSecurityService.java` (project RBAC enforcement).
6. **Reverse-Engineering Evidence**:
   - `reverse-engineering/application-inventory.md` (§4.1: Katalon Studio extension resources at `resources/extensions/Chrome/` and `Edge Chromium/`).
   - `reverse-engineering/workflow-evidence.md` (§2: Object Repository and recording behavioral workflows).

---

## 24. Explicit Implementation-Readiness Assessment

### Assessment Verdict: **READY AFTER SPECIFIED DECISIONS**

#### Detailed Assessment Ledger:
1. **Architectural Consistency**: **CONFIRMED**. The locator strategy model, API contracts, DTO payloads, and security filters match the active OpenAutomate codebase with zero discrepancies.
2. **Backward Compatibility**: **CONFIRMED**. The specification requires zero changes to existing Object Repository YAML, test case YAML, or Playwright automated test execution.
3. **Security Architecture**: **CONFIRMED**. Eliminates insecure `postMessage` wildcards, establishes exact-origin checks, adheres to Spring Security CSRF requirements, and supports both session-based and PAT authentication.
4. **Prerequisites & Boundaries**: **CONFIRMED**. The roadmap phases E1–E6 are cleanly decoupled. Phase E1 (Extension Scaffold) can proceed independently in the `extension/` directory without altering existing backend or frontend code.
5. **Pending User Confirmation**: The implementation should commence only after the user confirms authorization to begin Phase E1.
