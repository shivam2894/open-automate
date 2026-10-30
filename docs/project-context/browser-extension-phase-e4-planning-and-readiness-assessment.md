# OpenAutomate Browser Extension — Phase E4 Planning & Readiness Assessment
## Object Spy and Live Element Inspector

> **Document Status**: Authoritative Engineering Architecture & Readiness Plan  
> **Subsystem**: Browser Extension (Phase E4: Object Spy & Live Element Inspector)  
> **Target Browsers**: Google Chrome (Manifest V3), Microsoft Edge (Chromium Manifest V3)  
> **Protocol Version**: `1.0.0`  
> **Date**: October 28, 2026  
> **Author**: Principal Software Architect, Senior Browser Extension Engineer & QA Lead  
> **Target Document Path**: `docs/project-context/browser-extension-phase-e4-planning-and-readiness-assessment.md`  

---

## 1. Executive Summary

### 1.1 Objective and Scope
Phase E4 of the OpenAutomate Browser Extension architecture introduces the **Object Spy and Live Element Inspector**. This capability enables test automation engineers to point, inspect, capture, and validate web elements directly inside their local desktop browser instances (Google Chrome and Microsoft Edge) without running headed browser instances on centralized headless Linux application servers.

This document establishes the authoritative implementation specification, dependency analysis, security invariants, UX/UI interaction architecture, and readiness evaluation for Phase E4.

**Scope Governance**:
- **Phase E4 Scope**: Local element inspection, hover tracking, visual bounding overlay, DOM metadata extraction, 8-strategy canonical locator candidate generation, in-page DOM uniqueness validation, interactive locator testing, and in-memory/local staging of captured test objects.
- **Strict Exclusions**: Phase E4 strictly excludes backend REST synchronization, calling `POST /api/v1/projects/{projectId}/objects`, YAML Object Repository persistence, database modifications, and Chrome Web Store distribution. These capabilities belong to Phase E5 (Backend REST Synchronization) and Phase E6 (Distribution Polish).

### 1.2 Readiness Verdict

### **`READY WITH CONDITIONS`**

The repository foundation is fully prepared for Phase E4:
- The Phase E2 pairing protocol and exact-origin WebApp Bridge are operational and verified.
- The Phase E3 content script bundling and service worker lifecycle management are proven stable with 79 passing extension tests and 265 passing frontend tests.
- Existing Stage 5 Web Spy reference implementations (`backend/src/main/resources/spy/openautomate-spy-agent.js` and `frontend/src/components/spy/WebSpySection.tsx`) provide verified locator extraction and DOM querying routines ready for extension adaptation.

**Conditions Precedent to Implementation Authorization**:
1. **Recorder/Inspector Mutual Exclusion**: Strict state machine guards must be enforced to prevent concurrent execution of recording and element inspection on the same browser tab.
2. **In-Page Locator Uniqueness Calculation**: Live match counts (`document.querySelectorAll` and `document.evaluate`) must be computed directly within the content script in the inspected document context, eliminating server-side round-trips.
3. **Local Staging Isolation**: Staged objects must remain purely in local browser memory and React component state without triggering premature backend calls.

---

## 2. Repository State & Reconnaissance Findings

### 2.1 Workspace Baseline
- **Repository Root**: `/Users/shivam/Desktop/open-automate`
- **Active Git Branch**: `main`
- **Latest Commit**: `560a1cc Application Log Viewer added`
- **Clean Working Tree**: Uncommitted working tree files reflect completed and verified milestones (Clustered Coordination V12, Tomcat deployment guide, and Phase E1–E3 closure reports). Zero code changes or branch resets will be performed during this planning task.

### 2.2 Extension Subsystem Inventory (`extension/`)
- **Manifest**: [`extension/manifest.json`](file:///Users/shivam/Desktop/open-automate/extension/manifest.json) conforms strictly to Manifest V3. Declares minimal permissions: `"storage"`, `"activeTab"`, `"scripting"`, `"tabs"`.
- **Service Worker**: [`extension/src/background/service-worker.ts`](file:///Users/shivam/Desktop/open-automate/extension/src/background/service-worker.ts) implements request routing, origin trust validation, 60s TTL pairing challenge management, and session recovery (`checkAndRecoverSession`).
- **Content Scripts**:
  - `content/webapp-bridge.ts`: Injected only on OpenAutomate application domains (`localhost`, `127.0.0.1`, `egov-oam.pune.cdac.in`). Relays messages between web application and extension.
  - `content/recorder-agent.ts`: Injected dynamically into target pages via `chrome.scripting.executeScript`. Bundled into an IIFE classic script via esbuild in `scripts/copy-assets.js`.
- **Storage Layer**: [`extension/src/common/storage.ts`](file:///Users/shivam/Desktop/open-automate/extension/src/common/storage.ts) provides abstractions over `chrome.storage.local` (config, approved origins) and `chrome.storage.session` (pairing challenges, recording session buffers).
- **Test Baseline**: 79 tests passing in Vitest across 7 files (`build.test.ts`, `manifest.test.ts`, `pairing.test.ts`, `protocol.test.ts`, `recorder.test.ts`, `security.test.ts`, `storage.test.ts`).

### 2.3 Frontend Subsystem Inventory (`frontend/`)
- **React Stack**: React 18.3, TypeScript 5.6, Tailwind CSS, Lucide icons, Vite 5.4.
- **Extension Bridge Hook**: [`frontend/src/hooks/useExtensionBridge.ts`](file:///Users/shivam/Desktop/open-automate/frontend/src/hooks/useExtensionBridge.ts) manages pairing state (`isExtensionDetected`, `pairingStatus`, `pairedOrigin`, `pairedProjectId`).
- **Layout Integration**: [`frontend/src/components/layout/AppLayout.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/layout/AppLayout.tsx) renders the browser extension connection status pill in the top header and mounts the pairing modal.
- **Object Repository Section**: [`frontend/src/components/objects/ObjectRepositorySection.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/objects/ObjectRepositorySection.tsx) displays objects, locators, and has a "Spy Web" launcher button (`onOpenWebSpy`).
- **Existing Web Spy Section**: [`frontend/src/components/spy/WebSpySection.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/spy/WebSpySection.tsx) is a 785-line component currently driving the server-side Playwright Web Spy session. It includes element details display, candidate locator tables, custom locator testing, and save modals.

### 2.4 Backend Subsystem Inventory (`backend/`)
- **Object Repository Controller**: [`backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java) exposes `POST /api/v1/projects/{projectId}/objects`.
- **Request Contract**: `CreateTestObjectRequest` requires:
  - `name`: 1–64 characters, regex `^[a-zA-Z0-9_-][a-zA-Z0-9_ -]{0,63}$`.
  - `description`: Optional, max 500 characters.
  - `category`: Optional, max 64 characters.
  - `locators`: Non-empty list of `TestObjectLocatorDto` (`strategy`, `value`, `priority`, `enabled`, `exact`).
- **Canonical Locator Enum**: `LocatorStrategy` (`TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `TEXT`, `ALT_TEXT`, `CSS`, `XPATH`).
- **Resolution Engine**: `PlaywrightLocatorResolver` resolves objects by checking enabled locators in ascending priority order (1..N) and enforcing uniqueness.

---

## 3. Existing Architecture & Reusable Components

The following existing assets will be directly leveraged for Phase E4 without duplicating models:

```
+-----------------------------------------------------------------------------------------+
|                                REUSABLE FOUNDATIONS                                     |
+-----------------------------------------------------------------------------------------+
| Content Script Engine  | backend/.../spy/openautomate-spy-agent.js                              |
|                        | -> Bounding box overlay, pointer event suppression, tag badge |
+------------------------+----------------------------------------------------------------+
| Canonical Strategies   | LocatorStrategy enum (8 strategies)                            |
|                        | TEST_ID, ROLE, LABEL, PLACEHOLDER, TEXT, ALT_TEXT, CSS, XPATH   |
+------------------------+----------------------------------------------------------------+
| Candidate Generator    | backend/.../spy/LocatorCandidateGenerator.java                 |
| Logic                  | -> Adapt ranking rules into TypeScript content script           |
+------------------------+----------------------------------------------------------------+
| Extension Message Bus  | extension/src/common/types.ts & validation.ts                  |
|                        | -> ProtocolMessageEnvelope with exact origin verification      |
+------------------------+----------------------------------------------------------------+
| UI Visuals & Layout    | frontend/src/components/spy/WebSpySection.tsx                  |
|                        | -> Reuse candidate table, uniqueness badges, locator tester     |
+-----------------------------------------------------------------------------------------+
```

---

## 4. Katalon Studio Reference Comparison

Reverse-engineering evidence gathered from Katalon Studio 11.6.0 (Build 239) in `reverse-engineering/workflow-evidence.md` (Workflow 4: "Create an Object Repository Entry") and `reverse-engineering/application-inventory.md`:

| Capability | Katalon Studio Evidence | Current OpenAutomate Capability | Proposed Phase E4 Design | Evidence Confidence |
| :--- | :--- | :--- | :--- | :--- |
| **Spy Launch Mechanism** | Unpacked extension loaded into dedicated Chrome profile (`Chrome/Object Spy/`). | Server-side Playwright spawns Chromium on server (`WebSpySessionService`). | Client extension injects inspector into active tab via `chrome.scripting`. | **Verified Observation** (Katalon source & OpenAutomate codebase) |
| **In-Page Highlighting** | `selenium-browserbot.js` injects outline box on mouseover. | `openautomate-spy-agent.js` injects `#__openautomate_spy_overlay`. | Adapt `openautomate-spy-agent.js` into draggable Shadow DOM overlay with tag badge. | **Verified Observation** (Inspected script in backend resources) |
| **Element Capture Action** | Hotkey `Alt + ~` or click to capture. | Capturing click event suppresses page links/forms. | Click on element in inspect mode intercepts event (`preventDefault`, `stopImmediatePropagation`) and captures metadata. | **Verified Observation** (Workflow 4 §1) |
| **Locator Candidate Generation** | Generates XPaths (attributes, relative, hierarchical) and CSS selector. | Backend `LocatorCandidateGenerator` generates 8 canonical strategies. | In-page TypeScript engine generates all 8 canonical strategies immediately in browser. | **Verified Observation** (Katalon `.rs` XML vs OpenAutomate Java) |
| **Live DOM Uniqueness Testing** | Spy dialog tests selector match count against live browser. | Server calls Playwright `page.locator(sel).count()`. | Content script executes `document.querySelectorAll` / `document.evaluate` and returns match count in real time. | **Proposed Design** (Optimized for zero server latency) |
| **Object Name Suggestion** | Formats tag + text/id (e.g. `btn_Login`, `txt_Username`). | `suggestObjectName` in `WebSpySection.tsx` formats prefix + sanitized name. | Port `suggestObjectName` to suggest standard prefixes (`btn_`, `txt_`, `lbl_`, `chk_`, `sel_`). | **Verified Observation** (Katalon XML & OpenAutomate frontend) |
| **Persistence Boundary** | Commits directly to `.rs` XML files in project directory. | Server persists `<id>.yaml` to disk via REST API. | **Local Staging Only**: Staged in browser memory / React state. Persistence deferred to E5. | **New Design Decision** (Strict Phase E4 governance) |

---

## 5. Phase E4 Scope & Explicit Exclusions

### 5.1 Authorized Scope (Phase E4)
1. **Interactive Element Inspector Agent (`extension/src/content/spy-agent.ts`)**:
   - Throttled mouse movement tracking (`elementFromPoint(x, y)`).
   - Semi-transparent bounding box highlight overlay with selector badge.
   - Click interception during inspect mode (`preventDefault`, `stopImmediatePropagation`).
   - Extraction of safe DOM metadata: tag, attributes (`id`, `name`, `type`, `placeholder`, `aria-*`, `data-testid`, `title`, `alt`), dimensions, visibility, enabled state.
   - In-page generation of 8 canonical locator candidates.
   - In-page live DOM uniqueness and match count evaluation.
2. **Interactive In-Page Spy HUD Overlay (`extension/src/content/spy-hud.ts`)**:
   - Draggable, Shadow DOM-isolated HUD overlay showing current status (`INSPECTING`, `ELEMENT_SELECTED`, `PAUSED`).
   - Action controls: `Pause/Resume Inspection`, `Clear Selection`, `Close Spy`.
   - Element summary badge and quick-copy locator button.
3. **Service Worker Spy Lifecycle Coordinator (`extension/src/background/service-worker.ts`)**:
   - Enforces single-tab inspection ownership.
   - Manages transitions: `IDLE` $\rightarrow$ `INSPECTING` $\rightarrow$ `ELEMENT_CAPTURED` $\rightarrow$ `STOPPED`.
   - Mutual exclusion: Rejects inspection start if Web Recorder is actively recording on that tab.
   - Handles tab navigation (`chrome.tabs.onUpdated`) and tab closure (`chrome.tabs.onRemoved`).
4. **Interactive Locator Validation Tool**:
   - Content script receives custom selector expressions (`CSS` or `XPATH`) from the UI.
   - Evaluates match count and highlights matches in the target DOM.
5. **Frontend Local Staging Experience (`frontend/src/components/spy/`)**:
   - Modernized Spy Section connecting to the extension bridge.
   - Displays captured element properties and candidate locator table.
   - Interactive candidate selection (toggle enabled, change priority, choose primary).
   - "Stage Object Locally" button saving inspection result to in-memory/session state.
   - Clear visual indicators distinguishing `STAGED_LOCAL` from server-persisted objects.

### 5.2 Explicit Exclusions (Strict Scope Safeguards)
- **NO Backend Object Persistence**: Zero calls to `POST /api/v1/projects/{projectId}/objects` or `WebSpyController.java`.
- **NO Database Migrations**: Zero changes to Flyway scripts or PostgreSQL tables.
- **NO Backend Code Modifications**: Backend Java classes remain untouched.
- **NO Execution Engine Modifications**: Server-side Playwright executor remains untouched.
- **NO Web Store Packaging**: Distribution remains developer-mode unpacked ZIP.

---

## 6. Architecture & Subsystem Responsibilities

```
+---------------------------------------------------------------------------------------------------+
| TARGET WEB APPLICATION TAB (e.g., https://saucedemo.com)                                          |
|                                                                                                   |
|  [ Target DOM Elements ] <--- mousemove / click intercept --- [ Content Script: spy-agent.ts ]   |
|                                                                    |                              |
|  [ Highlight Bounding Overlay ] <--- render bounding box ---------+                              |
|  [ Shadow DOM Floating Spy HUD ] <--- status & controls -----------+                              |
|                                                                    |                              |
|                                                               chrome.runtime                      |
|                                                                .sendMessage()                     |
+--------------------------------------------------------------------|------------------------------+
                                                                     v
+---------------------------------------------------------------------------------------------------+
| EXTENSION BACKGROUND SERVICE WORKER (service-worker.ts)                                            |
|                                                                                                   |
|  - Validates caller tab ownership & enforces mutual exclusion with Web Recorder                   |
|  - Coordinates SPY_START, SPY_STOP, SPY_SELECT, SPY_VALIDATE messages                             |
|  - Maintains ephemeral spy session context in chrome.storage.session                              |
|  - Bridges events to WebApp Bridge content script via chrome.tabs.sendMessage                      |
+--------------------------------------------------------------------|------------------------------+
                                                                     v
+---------------------------------------------------------------------------------------------------+
| OPENAUTOMATE WEB APPLICATION (http://localhost:5173 or https://egov-oam.pune.cdac.in)            |
|                                                                                                   |
|  [ WebApp Bridge (webapp-bridge.ts) ] <--- exact-origin postMessage --- [ window.postMessage ]     |
|                                                                                |                  |
|  [ React Frontend (WebSpySection.tsx) ] <--------------------------------------+                  |
|   - Live Element Metadata Card (tag, attributes, visibility)                                      |
|   - Prioritized Locator Candidates Table (uniqueness badges, priority controls)                   |
|   - Live Custom Locator Tester (evaluates selector against active tab)                            |
|   - Locally Staged Objects List (In-memory review before E5 sync)                                 |
+---------------------------------------------------------------------------------------------------+
```

---

## 7. Object Spy Interaction Workflow

```mermaid
sequenceDiagram
    autonumber
    actor Tester as Test Engineer
    participant WebApp as React WebApp (WebSpySection)
    participant Bridge as WebApp Bridge (Content Script)
    participant SW as Extension Service Worker
    participant TargetTab as Target Page (spy-agent.ts)

    Tester->>WebApp: 1. Click "Start Object Spy" on active project
    WebApp->>Bridge: 2. postMessage(SPY_START, { targetUrl })
    Bridge->>SW: 3. chrome.runtime.sendMessage(SPY_START)
    SW->>SW: 4. Verify pairing, check eligible URL, verify Recorder not active
    SW->>TargetTab: 5. chrome.scripting.executeScript(spy-agent.js)
    SW-->>WebApp: 6. SPY_STARTED { sessionId, tabId, targetUrl }
    WebApp-->>Tester: 7. Displays "Inspector Active: Hover and click element in target tab"

    loop Interactive Hover & Inspection
        Tester->>TargetTab: 8. Moves mouse over DOM elements
        TargetTab->>TargetTab: 9. Throttled elementFromPoint -> update bounding overlay & badge
    end

    Tester->>TargetTab: 10. Clicks target element (e.g., Login Button)
    TargetTab->>TargetTab: 11. Intercepts click (preventDefault, stopPropagation)
    TargetTab->>TargetTab: 12. Extracts safe metadata & generates 8 locator candidates
    TargetTab->>TargetTab: 13. Evaluates in-page uniqueness (querySelectorAll / evaluate)
    TargetTab->>SW: 14. sendMessage(SPY_ELEMENT_SELECTED, { metadata, candidates })
    SW->>Bridge: 15. Forward to WebApp
    Bridge->>WebApp: 16. postMessage(SPY_ELEMENT_SELECTED)
    WebApp-->>Tester: 17. Displays element attributes, suggested name, & prioritized locators

    opt Live Locator Custom Testing
        Tester->>WebApp: 18. Types custom CSS/XPath & clicks "Test"
        WebApp->>SW: 19. sendMessage(SPY_VALIDATE_LOCATOR, { strategy, value })
        SW->>TargetTab: 20. Evaluates selector in target DOM
        TargetTab-->>SW: 21. Returns { matchCount, unique, valid }
        SW-->>WebApp: 22. Displays match count badge (e.g. "1 of 1 match (Unique)")
    end

    Tester->>WebApp: 23. Clicks "Stage Object Locally"
    WebApp->>WebApp: 24. Adds to local staged objects list (STAGED_LOCAL)
    WebApp-->>Tester: 25. Confirms object staged locally (zero backend calls)
```

---

## 8. Locator Generation & Validation Design

### 8.1 The 8 Canonical Strategies
In strict conformance with `com.openautomate.model.LocatorStrategy`, the in-page spy engine generates and ranks candidates using these 8 strategies:

| Priority Rank | Strategy | Evaluation Rules | Uniqueness Test |
| :---: | :--- | :--- | :--- |
| **1** | `TEST_ID` | Checks `data-testid`, `data-test`, `data-qa`, `data-cy`, `data-test-id`. | `document.querySelectorAll('[data-testid="..."]').length === 1` |
| **2** | `ROLE` | Computes accessible role + accessible name (e.g. `button[name="Submit"]`). | Evaluated against standard ARIA attribute matching and accessible text. |
| **3** | `LABEL` | Associated `<label for="...">` or enclosing `<label>`. | Resolves input bound to label and verifies single match. |
| **4** | `PLACEHOLDER` | `placeholder` attribute on inputs and textareas. | `document.querySelectorAll('[placeholder="..."]').length === 1` |
| **5** | `TEXT` | Exact text content $< 50$ characters without line breaks. | `document.evaluate("//tag[text()='...']", ...).snapshotLength === 1` |
| **6** | `ALT_TEXT` | `alt` attribute on images or `title` attributes. | `document.querySelectorAll('[alt="..."]').length === 1` |
| **7** | `CSS` | `#id` (escaped), `tag.class1.class2`, or attribute combination. | `document.querySelectorAll(css).length === 1` |
| **8** | `XPATH` | Unique ID XPath (`//tag[@id='...']`) or shortest unique hierarchical relative XPath. | `document.evaluate(xpath, ...).snapshotLength === 1` |

### 8.2 In-Page Match Count & Uniqueness Algorithm
Rather than making network requests to a server, the content script evaluates locator candidates directly against the live DOM:
```typescript
function testLocatorMatch(strategy: CanonicalLocatorStrategy, value: string): { matchCount: number; isValid: boolean; error?: string } {
  try {
    if (strategy === 'XPATH' || value.startsWith('//') || value.startsWith('/')) {
      const result = document.evaluate(value, document, null, XPathResult.ORDERED_NODE_SNAPSHOT_TYPE, null);
      return { matchCount: result.snapshotLength, isValid: true };
    } else {
      // CSS, TEST_ID, PLACEHOLDER, ALT_TEXT, ROLE
      const selector = toQuerySelector(strategy, value);
      const elements = document.querySelectorAll(selector);
      return { matchCount: elements.length, isValid: true };
    }
  } catch (err: any) {
    return { matchCount: 0, isValid: false, error: err.message };
  }
}
```

---

## 9. Element Metadata & Privacy Policy

### 9.1 Collected Metadata Attributes
The content script collects only safe structural attributes necessary for test automation:
- `tagName`: Tag in lowercase (e.g. `button`, `input`, `a`).
- `id`: Element ID string (if present).
- `name`: Element name attribute (if present).
- `type`: Input type (e.g. `text`, `checkbox`, `submit`).
- `role`: ARIA role or computed accessible role.
- `accessibleName`: Computed accessible name (truncated to 80 chars).
- `labelText`: Associated label string (truncated to 80 chars).
- `placeholder`: Placeholder string (truncated to 80 chars).
- `alt` / `title`: Image alternate text or title tooltip.
- `testId`: Test ID attribute value.
- `visible`: Boolean indicating whether element occupies layout space.
- `enabled`: Boolean (`!element.disabled`).
- `boundingRect`: `{ top, left, width, height }` for visual bounding box.

### 9.2 Strict Sensitive Data Exclusions
1. **Password Field Scrubbing**: Elements where `type="password"`, `autocomplete` contains "password", or name/id matches sensitive patterns (`secret|token|password|pin|cvv`) will **NEVER have their `value` attribute extracted**. The value is forced to `""` in the content agent and marked `isSensitive: true`.
2. **Exclusion of Full DOM Subtrees**: Inner HTML, outer HTML, and ancestor/descendant DOM subtrees are never captured. Text previews are strictly truncated to 100 characters.
3. **Payload Bounds**: Metadata payloads are strictly limited to $< 64$ KB.

---

## 10. Proposed Message Contracts

All messages conform to `ProtocolMessageEnvelope<T>` established in Phase E2:

### 10.1 `SPY_START`
- **Sender**: WebApp or Popup
- **Receiver**: Background Service Worker
- **Payload**:
  ```typescript
  {
    targetTabId?: number;
    targetUrl: string;
    projectId?: string;
  }
  ```
- **Validation**: Verifies sender origin is trusted; verifies target tab is eligible (HTTP/HTTPS); verifies Web Recorder is not active on target tab.
- **Response**: `{ success: boolean; data?: { sessionId: string; tabId: number; status: 'INSPECTING' }; error?: ErrorPayload }`

### 10.2 `SPY_ELEMENT_SELECTED`
- **Sender**: Content Script (`spy-agent.ts`)
- **Receiver**: Service Worker $\rightarrow$ WebApp Bridge $\rightarrow$ React Frontend
- **Payload**:
  ```typescript
  {
    sessionId: string;
    timestamp: number;
    metadata: InspectedElementMetadata;
    candidates: LocatorCandidate[];
    suggestedName: string;
  }
  ```
- **Validation**: Enforces tab ID matches active spy session; sanitizes sensitive field values; validates candidate structure.

### 10.3 `SPY_VALIDATE_LOCATOR`
- **Sender**: React Frontend
- **Receiver**: Service Worker $\rightarrow$ Content Script (`spy-agent.ts`)
- **Payload**:
  ```typescript
  {
    sessionId: string;
    strategy: CanonicalLocatorStrategy;
    value: string;
  }
  ```
- **Response**:
  ```typescript
  {
    success: boolean;
    data: {
      strategy: CanonicalLocatorStrategy;
      value: string;
      matchCount: number;
      isUnique: boolean;
      isValid: boolean;
      errorMessage?: string;
    };
  }
  ```

### 10.4 `SPY_STOP`
- **Sender**: WebApp, Popup, or Content Script HUD
- **Receiver**: Service Worker $\rightarrow$ Content Script (`spy-agent.ts`)
- **Action**: Removes highlight overlay, unmounts Spy HUD, detaches mouse and click listeners, marks spy session `IDLE`.

---

## 11. Recorder and Inspector Coexistence Policy

### Policy Decision: Strict Mutual Exclusion

```
+-----------------------------------------------------------------------------------------+
|                               MUTUAL EXCLUSION MATRIX                                   |
+--------------------------+------------------------------+-------------------------------+
| Active State             | User Requests                | Enforced System Action        |
+--------------------------+------------------------------+-------------------------------+
| Recording (RECORDING)    | Start Object Spy             | REJECT with error:            |
|                          |                              | "Cannot start Object Spy while|
|                          |                              | recording is active. Pause or |
|                          |                              | stop recording first."        |
+--------------------------+------------------------------+-------------------------------+
| Recording (PAUSED)       | Start Object Spy             | PERMIT:                       |
|                          |                              | Temporarily suspends recording|
|                          |                              | agent listeners during inspect|
+--------------------------+------------------------------+-------------------------------+
| Object Spy (INSPECTING)  | Start Recording              | REJECT with error:            |
|                          |                              | "Cannot start recording while |
|                          |                              | Object Spy is inspecting."    |
+--------------------------+------------------------------+-------------------------------+
```

**Architectural Rationale**:
- If Web Recorder and Object Spy simultaneously listened to clicks on the target page, the spy's click interception (`e.preventDefault()`, `e.stopImmediatePropagation()`) would either prevent the recorder from capturing the user action, or the user action would trigger unwanted page navigation while the inspector tried to inspect element attributes.
- By enforcing strict mutual exclusion, event race conditions and listener interference are eliminated.

---

## 12. Navigation, Frames, and Dynamic Pages

### 12.1 Page Navigation & SPA Routing
- **Full Page Reload / Navigation**: Monitored by `chrome.tabs.onUpdated`. If the active tab navigates to a new URL while spy is active, the service worker re-injects `spy-agent.js` once `status === 'complete'`, maintaining inspection continuity without crashing.
- **Client-Side SPA Routing**: Because the spy agent listens to `mousemove` dynamically, DOM mutations caused by React/Vue/Angular do not invalidate the inspector.

### 12.2 Frames & Iframes Policy
- **Phase E4 Initial Scope**: **Top-level document only**.
- **Rationale**: Cross-origin `<iframe>` elements cannot be inspected via standard DOM queries without injecting into all sub-frames (`all_frames: true`). Sub-frame injection across third-party ad networks or tracking scripts poses privacy and security risks.
- If the user hovers over an `<iframe>`, the inspector highlights the frame element itself (`<iframe id="..." name="...">`) as the target object. Full sub-frame penetration is documented as a future enhancement.

### 12.3 Shadow DOM Policy
- **Open Shadow DOM**: The content script inspects open shadow roots via `element.shadowRoot`.
- **Closed Shadow DOM**: Closed shadow roots (`mode: 'closed'`) are inaccessible to JavaScript by browser design; the inspector captures the custom web component host element.

### 12.4 Unsupported Pages
- Attempts to inspect restricted pages (`chrome://`, `edge://`, `about:blank`, Chrome Web Store) are rejected upfront with `RECORDER_INELIGIBLE_PAGE`. The UI displays a clear guidance message directing the tester to navigate to an HTTP or HTTPS application.

---

## 13. UX / UI Component Specification

### 13.1 WebApp Object Spy View (`frontend/src/components/spy/`)
The frontend will feature an updated, tab-integrated Object Spy panel:

```
+---------------------------------------------------------------------------------------------------+
| Project: OpenAutomate Demo Workspace  >  Web Spy                                                   |
+---------------------------------------------------------------------------------------------------+
| [ Target URL: https://saucedemo.com           ] [ ⏺ Start Spy Session ] [ ⏸ Pause ] [ ⏹ Close ]    |
| Status: Connected to Chrome Extension (Active Tab: 101)                                           |
+---------------------------------------------------------------------------------------------------+
| INSPECTED ELEMENT SUMMARY                       | CANDIDATE LOCATORS (Prioritized)                |
| Tag: <button>                                   | [X] 1. TEST_ID: [data-testid="login-button"]     |
| Role: button                                    |     Badge: [1 of 1 match (Unique)]  Score: 100    |
| Accessible Name: "Login"                        | [ ] 2. ROLE: button[name="Login"]               |
| Text: "LOGIN"                                   |     Badge: [1 of 1 match (Unique)]  Score: 90     |
| Visible: Yes    Enabled: Yes                    | [ ] 3. CSS: #login-button                       |
| Suggested Name: btn_login                       |     Badge: [1 of 1 match (Unique)]  Score: 60     |
+-------------------------------------------------+-------------------------------------------------+
| LIVE LOCATOR TESTER                             | LOCALLY STAGED OBJECTS (Memory Only - E4)       |
| Strategy: [ CSS      v ]                        | 1. btn_login (button) [TEST_ID] - Staged Local  |
| Selector: [ #login-button                     ] | 2. txt_username (input) [ROLE]  - Staged Local  |
| [ Test Locator in Browser ]                     |                                                 |
| Result: "✓ 1 element matched (Unique)"          | [ Stage Current Object ]  [ Clear Staged List ] |
+---------------------------------------------------------------------------------------------------+
```

### 13.2 Floating In-Page Spy HUD Overlay
- Draggable pill injected into the target browser page.
- Visual elements:
  - Cyan badge: `SPYING` with element icon.
  - Quick instruction: `"Hover over any element and click to inspect. Press Esc to exit."`
  - Current hover preview: `tag#id.class`.

---

## 14. E5 Boundary and Persistence Strategy

To preserve strict Phase E4 scope, the system explicitly separates local staging from backend persistence:

```
+----------------------------------------------------+
| PHASE E4 (Local Inspection & Staging)               |
| - Inspects element in local browser                |
| - Generates & validates 8 canonical locators       |
| - User reviews & customizes priority order         |
| - User clicks "Stage Object Locally"               |
| - Stored in React Memory / Session Storage:        |
|   state: 'STAGED_LOCAL'                            |
| - ZERO REST calls to backend                       |
+----------------------------------------------------+
                          |
                          | (Future Phase E5)
                          v
+----------------------------------------------------+
| PHASE E5 (Backend REST Synchronization)            |
| - Maps Staged Object -> CreateTestObjectRequest:   |
|   { name, description, category, locators }        |
| - Dispatches POST /api/v1/projects/{id}/objects    |
| - Persists to YAML Object Repository (<id>.yaml)   |
| - Updates status to 'PERSISTED'                    |
+----------------------------------------------------+
```

---

## 15. Implementation Breakdown (Phase E4 Tasks)

When authorized, Phase E4 should be executed in 6 small, independently verifiable tasks:

```
+---------------------------------------------------------------------------------------+
| Task ID | Task Title               | Scope & Artifacts                                |
+---------+--------------------------+--------------------------------------------------+
| E4-T1   | Message Protocol & Types | Define SPY_* envelopes & types in common/types.ts|
| E4-T2   | In-Page Spy Agent        | Build content/spy-agent.ts (hover, click, meta)  |
| E4-T3   | In-Page Uniqueness Engine| Compute 8-strategy locators & live match counts  |
| E4-T4   | Service Worker Lifecyle  | Mutual exclusion, tab ownership, navigation sync |
| E4-T5   | React WebSpy Integration | Modernize WebSpySection.tsx to connect to bridge |
| E4-T6   | Tests & Quality Gates    | Vitest suites, security negative tests, build    |
+---------------------------------------------------------------------------------------+
```

---

## 16. Testing Strategy

### 16.1 Automated Extension Unit Tests (`extension/src/test/spy.test.ts`)
- URL eligibility validation (permits valid HTTP/HTTPS, rejects `chrome://`, `about:blank`).
- Mutual exclusion tests (rejects `SPY_START` when `RECORDING` is active).
- Cross-tab security tests (rejects spy commands from unassigned tab IDs).
- Sensitive field masking verification (verifies password fields have `value = ""`).
- Live locator testing (verifies CSS and XPath evaluation returns accurate match counts).

### 16.2 Frontend Component Tests (`frontend/src/test/WebSpySection.test.tsx`)
- Rendering launcher state with extension detected.
- Handling `SPY_ELEMENT_SELECTED` messages and populating the candidate table.
- Changing candidate priority order and preferred locator selection.
- Staging objects locally without invoking `api.createTestObject` or mutating the backend.

### 16.3 Regression Verification Commands
- `cd extension && npm run lint` (0 TypeScript errors).
- `cd extension && npm test` (all 79+ tests passing).
- `cd extension && npm run build` (clean Vite + esbuild bundling).
- `cd extension && npm run package` (valid ZIP packaging).
- `cd frontend && npm test -- --run` (all 265+ frontend tests passing).
- `cd frontend && npm run build` (clean frontend production build).

---

## 17. Security & Privacy Assessment

1. **Exact-Origin Command Authorization**: Only verified OpenAutomate web applications paired under Phase E2 may initiate spy sessions. Target web pages cannot initiate spy sessions or query extension configuration.
2. **Password & Credential Masking**: Password values are scrubbed immediately at the content-script layer before any message dispatch.
3. **Absence of Remote Exfiltration**: Inspected element metadata is strictly shared between the target tab and the paired OpenAutomate application. No third-party network requests are made.
4. **DOM Injection Safety**: Text from target pages is rendered in React using standard JSX escaping, eliminating XSS vulnerabilities from malicious target page content.

---

## 18. Risk Register

| ID | Risk Description | Likelihood | Impact | Mitigation Strategy | Verification Method |
| :---: | :--- | :---: | :---: | :--- | :--- |
| **R-1** | Recorder and Spy collision | Medium | High | Enforce mutual exclusion: reject `SPY_START` while recording. | Unit test in `service-worker.test.ts` |
| **R-2** | Target page navigates during spy | High | Medium | `chrome.tabs.onUpdated` detects navigation and re-injects agent. | Navigation lifecycle test |
| **R-3** | Inaccurate uniqueness claims | Medium | High | Content script verifies match count against live DOM with `querySelectorAll`. | Unit test with duplicate DOM nodes |
| **R-4** | Sensitive credential leakage | Low | Critical | Force `value = ""` on all password and credential fields. | Privacy unit test in `spy.test.ts` |
| **R-5** | Premature backend persistence | Low | High | Decouple local staging from REST API. No POST calls in E4. | Mock API spy asserting 0 POST calls |

---

## 19. Architectural Decision Register (ADR)

| Decision ID | Topic | Decision | Status | Rationale |
| :---: | :--- | :--- | :---: | :--- |
| **ADR-E4-1** | Entry Point | Primary: WebApp WebSpySection. Secondary: Extension Popup. | **Approved** | Provides deep integration with the Object Repository while offering convenient browser-side controls. |
| **ADR-E4-2** | Coexistence Policy | Strict Mutual Exclusion between Recorder and Spy. | **Approved** | Eliminates event suppression conflicts and click listener collisions. |
| **ADR-E4-3** | Match Count Engine | In-page DOM queries (`querySelectorAll` and `document.evaluate`). | **Approved** | Zero network latency and 100% fidelity to the actual inspected DOM state. |
| **ADR-E4-4** | Persistence Scope | In-memory / React state staging only (Phase E4). REST persistence deferred to E5. | **Approved** | Preserves strict phase governance and enables offline inspection review. |

---

## 20. Dependencies & Compatibility Requirements

- **Extension Permissions**: Verified that existing permissions (`"storage"`, `"activeTab"`, `"scripting"`, `"tabs"`) are completely sufficient. **No manifest permission changes are required.**
- **Build Pipeline**: esbuild in `scripts/copy-assets.js` will bundle `spy-agent.ts` into `dist/content/spy-agent.js` alongside `recorder-agent.js`.
- **Backward Compatibility**: All existing E1 scaffold, E2 pairing, and E3 recorder contracts remain unchanged.

---

## 21. Acceptance Criteria for Phase E4 Implementation

When Phase E4 is authorized for implementation, it must meet the following criteria before closure:
- [ ] Content script `spy-agent.ts` is bundled cleanly into `dist/content/spy-agent.js`.
- [ ] Hovering over target web elements renders the bounding box overlay and tag badge.
- [ ] Clicking an element in inspect mode intercepts the event and extracts safe metadata.
- [ ] 8 canonical locator candidates are generated and evaluated for uniqueness in the live DOM.
- [ ] Password and sensitive fields have their values strictly sanitized to `""`.
- [ ] Live custom locator tester returns accurate match counts (`0`, `1 (Unique)`, or `N (Ambiguous)`).
- [ ] Web Recorder and Object Spy enforce mutual exclusion.
- [ ] Captured objects can be staged locally in the WebApp without triggering backend persistence.
- [ ] All extension and frontend automated tests pass (zero regressions).

---

## 22. Readiness Verdict

### **`READY WITH CONDITIONS`**

The codebase and architectural specifications are fully mature and ready for Phase E4 implementation once explicit authorization is granted.

---

## 23. Recommended Next Action

1. User reviews this planning and readiness assessment.
2. User provides explicit authorization to begin Phase E4 implementation.
3. Upon authorization, implement Phase E4 starting with Task E4-T1 (Message Protocol & Types) and Task E4-T2 (In-Page Spy Agent).

