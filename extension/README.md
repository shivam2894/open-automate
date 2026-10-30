# OpenAutomate Browser Extension (Chrome & Edge Manifest V3)

> **Phase E1**: Extension Scaffold, Manifest V3 and Build Verification  
> **Status**: Verified and Production-Ready Scaffold

---

## 1. Overview

The OpenAutomate Browser Extension provides interactive test recording (**Web Recorder**) and DOM element inspection (**Object Spy**) directly inside human testers' local desktop browsers (Google Chrome and Microsoft Edge).

By running in the tester's local browser, the extension eliminates the requirement for headed display servers (`$DISPLAY`, X11, Wayland) on centralized headless Linux application servers (e.g., AlmaLinux 10 on Apache Tomcat 10) and effortlessly tests local developer applications (`http://localhost:3000`).

---

## 2. Approved Architectural Decisions

- **Decision 1: Distribution Model — Option A**:
  - Initially distributed as a clean, downloadable ZIP package (`openautomate-extension.zip`).
  - Loaded into Chrome and Edge using Developer Mode's **"Load unpacked"** feature.
  - Store publication (Chrome Web Store / Edge Add-ons) is deferred to later milestones.
- **Decision 2: Recording Buffer — Option A**:
  - Uses `chrome.storage.session` as an in-memory buffer for recorded user interactions during active sessions.
  - Intercepted steps remain buffered locally in browser memory until the user explicitly selects **Save & Exit**.
  - If a network error occurs during submission, the buffer is preserved for retry.
  - Cleared explicitly upon successful commit or user discard.

---

## 3. Directory Layout

```
extension/
├── manifest.json              # Manifest V3 specification
├── package.json               # Build tools (Vite, TypeScript, Vitest)
├── tsconfig.json              # TypeScript compilation config
├── vite.config.ts             # Multi-entry Vite bundler configuration
├── .gitignore                 # Ignores dist/, node_modules/, *.zip
├── README.md                  # Developer & installation guide
├── icons/                     # Official OpenAutomate PNG icons (16, 48, 128px)
│   ├── icon16.png
│   ├── icon48.png
│   └── icon128.png
├── scripts/
│   ├── copy-assets.js         # Copies manifest & icons to dist/ and validates structure
│   └── package.js             # Enforces artifact hygiene and generates openautomate-extension.zip
├── src/
│   ├── background/
│   │   └── service-worker.ts  # Manifest V3 service worker lifecycle & message router
│   ├── content/
│   │   └── webapp-bridge.ts   # Exact-origin window.postMessage bridge for OpenAutomate
│   ├── popup/
│   │   ├── popup.html         # Extension popup HTML UI shell
│   │   ├── popup.css          # Dark-slate theme stylesheet matching OpenAutomate web app
│   │   └── popup.ts           # Popup controller (server URL config, buffer inspection)
│   ├── common/
│   │   ├── constants.ts       # Canonical 8 locator strategies & system constants
│   │   ├── storage.ts         # chrome.storage.local and chrome.storage.session wrapper
│   │   └── types.ts           # TypeScript interfaces for messages, config & buffers
│   └── test/
│       ├── manifest.test.ts   # Vitest suite verifying Manifest V3 schema and entry points
│       └── storage.test.ts    # Vitest suite verifying Decision 2 session buffer state
└── dist/                      # Generated production output (loaded unpacked or zipped)
    ├── manifest.json
    ├── openautomate-extension.zip
    ├── icons/
    ├── background/
    ├── content/
    └── popup/
```

---

## 4. Manifest V3 Permissions in Phase E1

To adhere to the principle of least privilege, Phase E1 requests strictly the minimum permissions required for scaffolding:

| Permission | Scope | Justification in Phase E1 |
| :--- | :--- | :--- |
| **`storage`** | Local & Session Storage | Required for `chrome.storage.session` (Decision 2 recording buffer) and `chrome.storage.local` (extension configuration). |

### Deliberately Deferred Permissions (Phases E2–E5)
- `activeTab`: Deferred to Phase E3/E4 when user initiates recording or element inspection.
- `scripting`: Deferred to Phase E3/E4 for injecting recorder and spy content scripts into target web pages.
- `tabs`: Deferred to Phase E3 for tracking tab URL changes during recording.
- `cookies`: Deferred to Phase E5 for reading `XSRF-TOKEN` cookie during session authentication.
- `<all_urls>` host permissions: Deferred to Phase E3/E4 when recording arbitrary web applications.

---

## 5. Development & Build Commands

All extension commands are executed within the `extension/` directory:

```bash
cd extension

# 1. Install dependencies
npm install

# 2. Typecheck with TypeScript
npm run lint

# 3. Run unit tests
npm test

# 4. Compile production build into dist/
npm run build

# 5. Package clean distributable ZIP (dist/openautomate-extension.zip)
npm run package
```

---

## 6. How to Load Unpacked in Chrome & Edge

### Google Chrome
1. Build the extension: `cd extension && npm run build`.
2. Open Chrome and navigate to `chrome://extensions`.
3. In the top-right corner, toggle **Developer mode** to **ON**.
4. Click the **Load unpacked** button in the top-left corner.
5. In the file picker, select the `openautomate/extension/dist/` directory.
6. The extension **"OpenAutomate Test Recorder & Object Spy"** appears in the extensions list.
7. Click the extension puzzle icon in the Chrome toolbar and pin **OpenAutomate** to view the popup.

### Microsoft Edge
1. Build the extension: `cd extension && npm run build`.
2. Open Edge and navigate to `edge://extensions`.
3. In the left sidebar, turn **Developer mode** to **ON**.
4. Click **Load unpacked**.
5. Select the `openautomate/extension/dist/` directory.
6. Click the extension icon in the Edge toolbar to interact with the popup.

