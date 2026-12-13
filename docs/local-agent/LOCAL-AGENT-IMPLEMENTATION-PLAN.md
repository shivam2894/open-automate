# OpenAutomate — User-Side Local Runner / Desktop Agent Implementation Plan

## 1. Objective

Allow OpenAutomate users to download and run a lightweight **Local Agent** on their own PC (Windows, macOS, or Linux) so test cases and suites can execute using **their own CPU, RAM, local browser, and local/VPN network**—while streaming step progress, screenshots, videos, console logs, and Playwright traces back to the OpenAutomate web application.

---

## 2. Why This Fits OpenAutomate's Existing Architecture

OpenAutomate's [`worker/`](../../worker/src/main/java/com/openautomate/worker/WorkerApplication.java) module is already a standalone Spring Boot runtime that:
- Communicates with `openautomate-control-plane` **purely outbound over HTTP/HTTPS** (`WorkerControlPlaneClient`)—requiring **zero inbound firewall ports** and **no direct access** to PostgreSQL, Redis, or RabbitMQ.
- Executes tests locally using `execution-core` and [`RemoteExecutionRunner`](../../worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java).
- Reports heartbeats, step results, and uploads screenshots, videos, and Playwright traces back to the server so `ExecutionResultsModal`, live streaming, and Analytics work without changing the reporting pipeline.

What is missing today is **per-user ownership/isolation**, **personal pairing**, **UI target selection**, and **end-user desktop packaging**.

---

## 3. Architecture Overview

```text
┌─────────────────────────────────────┐         Outbound HTTPS (443)         ┌──────────────────────────────────┐
│ User's PC (Windows / macOS / Linux) │ ─────────────────────────────────────▶ │ OpenAutomate Control Plane       │
│                                     │                                        │                                  │
│  OpenAutomate Local Agent           │  1. Register with User Pairing Token   │  - WorkerRegistryService         │
│  (Bundled JRE 21 + worker.jar +     │  2. Poll user-scoped queue             │  - ExecutionDispatchService      │
│   Playwright Chromium/Firefox/WebKit│  3. Stream step results & artifacts    │  - GridAssignmentController      │
│   + Optional Tray UI)               │ ◀───────────────────────────────────── │  - PostgreSQL / Redis / Storage  │
└─────────────────────────────────────┘     Assignment Package + Settings      └──────────────────────────────────┘
```

### Execution Target Modes
1. **`SHARED_GRID` (Default):** Runs headlessly on the server's shared Docker workers (`openautomate-worker-1..3`).
2. **`PERSONAL_AGENT` (My Local Agent):** Dispatches only to a Local Agent paired to the **triggering user** (`owner_user_id`), running on their PC (optionally with **Headed / Visible Browser** mode enabled).

---

## 4. Database Schema Changes (`V3__personal_local_agents.sql`)

Extend the existing PostgreSQL schema (following `V2__video_retention_and_local_reference.sql`):

1. **`execution_workers` (`ExecutionWorkerEntity`):**
   - `worker_scope VARCHAR(32) NOT NULL DEFAULT 'SHARED_GRID'` (`SHARED_GRID` | `PERSONAL_AGENT`)
   - `owner_user_id VARCHAR(64) NULL` (FK to `users.id`; required when `worker_scope = 'PERSONAL_AGENT'`)
   - `display_name VARCHAR(128) NULL` (friendly PC name shown in UI, e.g. `"Shivam's MacBook"`)
   - Index on `(worker_scope, owner_user_id, status)`

2. **`execution_dispatch_queue`:**
   - `target_scope VARCHAR(32) NOT NULL DEFAULT 'SHARED_GRID'`
   - `target_owner_user_id VARCHAR(64) NULL`
   - `target_worker_id VARCHAR(64) NULL` (optional: target a specific PC if the user has multiple paired devices)
   - Index on `(status, target_scope, target_owner_user_id)`

3. **`local_agent_pairing_tokens` (optional if using dedicated one-time pairing codes instead of raw PATs):**
   - `id`, `user_id`, `token_hash`, `expires_at`, `consumed_at`, `created_at`
   - Allows generating a short-lived 6–8 character or one-click pairing token in the UI that exchanges for a scoped worker session token on registration.

---

## 5. Backend Implementation (`backend/`, `execution-core/`, `worker/`)

### 5.1 User-Scoped Registration & Session Auth
- **Current state:** `WorkerRegistryService` only accepts the global `OPENAUTOMATE_GRID_BOOTSTRAP_TOKEN`.
- **Plan:**
  - Add a user-authenticated pairing endpoint: `POST /api/v1/local-agents/pairing-tokens` (generates a short-lived pairing token tied to the authenticated user).
  - Extend `POST /api/v1/grid/workers/register` (or add `POST /api/v1/local-agents/register`):
    - If `bootstrapToken` matches global grid token → register as `SHARED_GRID` (`owner_user_id = null`).
    - If `pairingToken` (or `oat_p_...` PAT) is valid → register as `PERSONAL_AGENT` with `owner_user_id = token.userId`, returning a standard worker session token.
  - Add user management endpoints:
    - `GET /api/v1/local-agents` — list the signed-in user's paired local agents (status, hostname, OS, browsers, active jobs, last heartbeat).
    - `DELETE /api/v1/local-agents/{workerId}` — revoke/disconnect a user's personal agent (only allowed for `owner_user_id == currentUser.id`).

### 5.2 Strictly Isolated Dispatch (`ExecutionDispatchService`)
- Enforce strict tenant/user isolation in worker polling (`pollNextAssignment`):
  - **`SHARED_GRID` workers** may **only** claim queue items where `target_scope = 'SHARED_GRID'`.
  - **`PERSONAL_AGENT` workers** may **only** claim queue items where `target_scope = 'PERSONAL_AGENT'` AND `target_owner_user_id = worker.ownerUserId` (and if `target_worker_id` is set, `target_worker_id = worker.workerId`).
- A personal agent can **never** receive jobs from other users, and server grid workers will **never** pick up a job targeted at `PERSONAL_AGENT`.

### 5.3 Headed Browser & Local Network Behavior
- **Headed Mode:** In `ExecutionConfiguration`, allow `headless = false` when `targetScope = PERSONAL_AGENT` so the user can watch the browser run live on their PC.
- **Local/VPN Site Access:** On `PERSONAL_AGENT`, allow local/private IP navigation (`allow-local-navigation=true` for the agent) so users can test apps on their own `localhost` or corporate VPN, while continuing to block cloud metadata endpoints (`169.254.169.254`, etc.).
- **Local Cleanup:** Ensure `WorkerStagingManager` cleans up temporary staged datasets/screenshots/videos from the user's PC once uploaded to the Control Plane.

### 5.4 Agent Distribution Endpoint
- Add `GET /api/v1/downloads/local-agent/{platform}` (`windows`, `macos`, `linux`) in `ExtensionDownloadController` (or a new `AgentDownloadController`) using the same multi-tier resolution pattern as `ExtensionDistributionService`.

---

## 6. Frontend UI & UX (`frontend/`)

1. **Local Agent Status & Pairing Modal (accessible from Top Bar & Execution Settings):**
   - Top-bar status pill (similar to `Extension Paired`): shows **`Local Agent: Connected (1)`** or **`Local Agent: Offline`**.
   - **Modal tabs/sections:**
     - **Download & Install:** Platform cards (Windows, macOS, Linux) with one-click download and copyable launch/pair command.
     - **Pair New PC:** Generate a short-lived pairing token (with countdown timer, matching the Extension pairing UX).
     - **My Connected PCs:** Table showing PC name, OS, browser capabilities, status (`ONLINE` / `BUSY` / `OFFLINE`), and a **Disconnect** button.

2. **Execution Target Selector (in Execution Settings & Run Controls):**
   - **Execution Target:**
     - `Server Grid (Headless)` (default)
     - `My Local Agent` (shows connected PC selector if >1 agent is online)
   - **Browser Visibility (when `My Local Agent` is selected):**
     - Toggle: `Run Headless` vs `Show Live Browser Window`.
   - **Clear Feedback & Error Handling:** If the user triggers a run with `My Local Agent` selected while no personal agent is online, show a clear, actionable message via `errorHandler.ts` prompting them to start/pair their Local Agent (or switch back to Server Grid).

---

## 7. Desktop Packaging & Distribution Strategy

### Phase 1: Self-Contained CLI / Installer (`jpackage` + Bundled Playwright)
- Package `worker/target/openautomate-worker.jar` with a minimal JRE 21 (`jlink`) and Playwright browser runtime into native installers/archives:
  - **Windows:** `.zip` / `.exe` (`openautomate-agent.exe --server https://egov-oam.pune.cdac.in --token <PAIRING_TOKEN>`)
  - **macOS:** `.dmg` / `.tar.gz`
  - **Linux:** `.tar.gz` / `.deb`
- Store pairing config (server URL + refresh/session token) locally in `~/.openautomate-agent/config.json` (with `0600` file permissions) so users only pair **once**.

### Phase 2: System-Tray Desktop App (Tauri or Electron)
- Lightweight tray app wrapping the Phase 1 agent binary:
  - System tray icon showing `Connected • Idle`, `Running Step X/Y`, or `Disconnected`.
  - Simple UI window to paste the Server URL & Pairing Token, view live agent logs, and toggle auto-start on login.

---

## 8. Security & Safety Checklist

- [ ] Personal agent **cannot** access or poll jobs belonging to other users (`target_owner_user_id` enforced server-side in SQL/service layer).
- [ ] Pairing tokens are single-use, hashed at rest (`SHA-256`), and expire in 5 minutes.
- [ ] Global `OPENAUTOMATE_GRID_BOOTSTRAP_TOKEN` is **never** shipped in user-downloadable agent packages.
- [ ] Sensitive step values (passwords, PATs) remain masked in `ConsoleLogSanitizer` and local agent logs.
- [ ] Admin Grid Workers UI (`GridWorkersPage`) clearly distinguishes `SHARED_GRID` infrastructure workers from `PERSONAL_AGENT` user workers without exposing private user test payloads.

---

## 9. Phased Delivery Plan

| Phase | Scope | Key Deliverables |
| :--- | :--- | :--- |
| **Phase 1** | **DB & Backend Isolation** | `V3__personal_local_agents.sql`, `ExecutionWorkerEntity` & `ExecutionDispatchService` scope/owner isolation, `/api/v1/local-agents/*` endpoints, integration tests verifying cross-user isolation |
| **Phase 2** | **Worker Pairing & Headed Mode** | `worker/` support for `--token` / `--server` config file persistence, headed browser flag (`headless=false`), automatic staging cleanup |
| **Phase 3** | **Frontend UI** | Top-bar `Local Agent` pill, Pairing & Download modal, Execution Settings `Execution Target` selector (`Server Grid` vs `My Local Agent`), Vitest tests |
| **Phase 4** | **Packaging & Distribution** | `jpackage` build scripts for Windows/macOS/Linux + `/api/v1/downloads/local-agent/{platform}` endpoint |
| **Phase 5** | **Desktop Tray App (Optional)** | Tauri/Electron tray UI with auto-reconnect and status indicator |
