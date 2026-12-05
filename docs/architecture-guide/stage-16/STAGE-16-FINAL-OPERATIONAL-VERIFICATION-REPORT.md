# Stage 16 — Final Operational Verification & Closure Report

**Date:** `2026-12-05`  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch & HEAD:** `conditional_execution` @ `f2065a6e2a4119fdc85e46c37deca0b03d5ef075`  
**Target VM:** `egov-oam.pune.cdac.in` (`AlmaLinux release 10.2 (Lavender Lion)`, `x86_64`)  
**Final Disposition:** **PASS WITH QUALIFICATIONS**

---

## 1. Objective & Scope

This operational verification assessed the three remaining Stage 16 qualifications from [STAGE-16-VM-DEPLOYMENT-AND-VERIFICATION-REPORT.md](file:///Users/shivam/Desktop/open-automate/docs/architecture-guide/stage-16/STAGE-16-VM-DEPLOYMENT-AND-VERIFICATION-REPORT.md):
1. Verification A — Controlled test execution and execution trace propagation into Grafana Tempo (`Panel 10`).
2. Verification B — Authenticated Grafana Tempo dashboard visual inspection at desktop viewport.
3. Verification C — End-to-end distributed tracing matrix (`Frontend → Control Plane → Execution Worker → OTLP Telemetry → Tempo → Grafana`).

All mandatory scope restrictions were observed: zero code/config/dashboard edits, zero container restarts/redeploys, zero database mutations, and zero Git operations.

---

## 2. Initial Deployment Baseline (Re-Verified Live)

| Component / Check | Live Observed State | Status |
|---|---|---|
| Control Plane Container & Image | `openautomate-control-plane` (`cbc1fc2437bc`, `Up 8 minutes (healthy)`), Image `sha256:fe7575409e1c1a557c889f4de0d0e3791992952c75a92033f239d9c89055054b` | **PASS** |
| HikariCP Runtime Pool (`/actuator/prometheus`) | `OpenAutomateProdPool`: `max=20.0`, `min=5.0`, `total=9.0`, `active=1.0`, `idle=8.0`, `pending=0.0` | **PASS** |
| Grafana Health & Dashboard | `grafana/grafana:11.3.0` (`c6f6960a9c95`, `healthy`, `database: ok`), UID `oam-tempo-traces`, `19` panels | **PASS** |
| Tempo Health | `grafana/tempo:2.6.0` (`80be030fbeb1`, `healthy`, `/ready` -> `ready`) | **PASS** |
| Workers & Infrastructure | `openautomate-worker-1..3`, `postgres`, `nginx`, `alloy`, `prometheus`, `loki` all `healthy` | **PASS** |

---

## 3. Verification A — Actual Test Execution and Execution Traces

- **Test Account / Project Availability:**
  - Inspected `users` and `projects` in `openautomate` PostgreSQL:
    - Bootstrap accounts exist (`admin@cdac.in`, `dev_admin@cdac.in`; `OPENAUTOMATE_DEV_ADMIN_STARTUP_BOOTSTRAP_ENABLED=true`).
    - `projects` table contains **`0` rows** (`project_count = 0`).
  - Per Stage 16 rules prohibiting creating accounts, creating projects/test cases, or modifying user data:
    - **Status:** **`BLOCKED — TEST ACCOUNT/PROJECT UNAVAILABLE`** (specifically, no dedicated test project or existing harmless test case exists in the deployed database).
- **Controlled Execution & Execution ID / Trace ID:** **BLOCKED** (not executed).
- **Panel 10 (`{ span.openautomate.execution_id != "" }`) Inspection:**
  - Executed directly against Tempo `/api/search`: HTTP `200`, `trace_count=0`.
  - Authenticated Nginx route `/grafana/api/dashboards/uid/oam-tempo-traces` (via `dev_admin@cdac.in` session cookie, `LOGIN_STATUS: 200`) confirmed Panel `10` is configured with datasource `openautomate-tempo`, `refId: A`, and query `{ span.openautomate.execution_id != "" }`, but no execution traces currently exist in Tempo to display.

---

## 4. Verification B — Authenticated Grafana Visual Inspection

- **Authenticated Route Check (API/HTTP):**
  - Authenticated as `dev_admin@cdac.in` via `POST https://localhost/api/v1/auth/login` -> HTTP `200` (credentials read locally inside VM from `/data/open-automate/.env`, never printed).
  - `GET https://localhost/grafana/api/health` -> HTTP `200`.
  - `GET https://localhost/grafana/api/dashboards/uid/oam-tempo-traces` -> HTTP `200`.
  - `GET https://localhost/grafana/d/oam-tempo-traces/end-to-end-request-traces-and-latency-tempo` -> HTTP `200` (`64858` bytes).
- **Visual Browser Inspection:**
  - Invoked the `browser` subagent (`a35788cd-3904-4fad-a262-2a7490f0da0e`) to inspect `https://egov-oam.pune.cdac.in/grafana/d/oam-tempo-traces/end-to-end-request-traces-and-latency-tempo` at `1440x900`.
  - Chrome DevTools MCP failed to connect: `Could not find DevToolsActivePort for chrome at /Users/shivam/Library/Application Support/Google/Chrome/DevToolsActivePort`.
  - **Status:** **`NOT VERIFIED — AUTHENTICATED BROWSER ACCESS UNAVAILABLE`** (screenshots not captured).

---

## 5. Verification C — End-to-End Distributed Tracing Matrix

| Layer | Status | Evidence Source & Timestamp | Execution / Trace ID |
|---|---|---|---|
| **Frontend** | **BLOCKED** | `projects` table has `0` rows; no test case available to initiate an execution request (`2026-12-05`). | N/A |
| **Control Plane** | **PASS (non-execution)** / **BLOCKED (execution)** | HTTP ingress & worker-control traces observed in Tempo (`POST /api/v1/grid/workers/register`, `assignments/poll`, `heartbeat`); execution dispatch blocked by `0` projects. | Sample Trace IDs: `2d308ce975f8764ed92d4101df308a5f`, `2099add59804a9ddcf31d61d3a8cc0e4` |
| **Execution Worker** | **BLOCKED** | `openautomate-worker-1..3` are `healthy` and `REGISTERED`, but no execution assignment could be dispatched. | N/A |
| **Worker telemetry** | **BLOCKED** | No execution ran to emit `worker.execution` / `worker.step.*` spans. | N/A |
| **Telemetry ingestion** | **PASS** | Alloy OTLP pipeline metrics active in Prometheus (`otelcol_receiver_accepted_spans_total` `~3.66 ops/s`, `otelcol_exporter_sent_spans_total` `~3.67 ops/s`). | N/A |
| **Tempo** | **PASS (non-execution)** / **NOT VERIFIED (execution)** | Tempo `/ready` -> `ready`; Panel `9` returns `5+` traces, Panel `13` returns `3` `557ms` registration traces, Panel `10` returns `0` execution traces. | `2099add59804a9ddcf31d61d3a8cc0e4` (`557ms`) |
| **Grafana** | **PASS (API/HTTP)** / **NOT VERIFIED (visual)** | Authenticated `/grafana/d/oam-tempo-traces/...` returns HTTP `200`; visual browser rendering `NOT VERIFIED — AUTHENTICATED BROWSER ACCESS UNAVAILABLE`. | N/A |

---

## 6. Issues, Blockers & Closure Assessment

1. **Blocker 1 (Verification A & C):** Deployed `openautomate` PostgreSQL database has `0` projects and `0` test cases (`projects` = `0` rows). A dedicated test project and harmless test case must be provisioned by an operator before an actual execution trace (`openautomate.execution_id`) can be generated and verified in Tempo / Panel `10`.
2. **Blocker 2 (Verification B):** Chrome remote debugging (`DevToolsActivePort`) was unavailable on the local workstation, preventing authenticated browser screenshots of Grafana.

**Final Disposition:** **PASS WITH QUALIFICATIONS**  
Stage 16 infrastructure, HikariCP configuration (`OpenAutomateProdPool`, `max=20`, `min=5`), JDK 21 backend tests (`6/6`), dashboard provisioning (`oam-tempo-traces`), live PromQL metrics, and Tempo API execution are all verified healthy. Formal closure of the remaining operational qualifications requires: (1) creating/authorizing a dedicated test project & harmless test case and executing one run to observe `openautomate.execution_id` in Tempo Panel `10`, and (2) enabling Chrome remote debugging + authenticated browser session to visually inspect and screenshot the Grafana dashboard.
