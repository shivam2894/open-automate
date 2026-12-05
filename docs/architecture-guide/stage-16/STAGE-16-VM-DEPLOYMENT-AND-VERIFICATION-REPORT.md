# Stage 16 — VM Deployment & End-to-End Verification Report

**Deployment Date:** `2026-12-05`  
**Target VM:** `egov-oam.pune.cdac.in` (`AlmaLinux release 10.2 (Lavender Lion)`, `x86_64`, `8` vCPU, `15Gi` RAM, `217G` disk / `192G` free)  
**Docker / Compose:** `Docker version 29.9.3`, `Docker Compose version v5.7.0`  
**Repository Branch & HEAD:** `conditional_execution` @ `f2065a6e2a4119fdc85e46c37deca0b03d5ef075` (uncommitted Stage 16 working tree deployed directly)  
**Final Disposition:** **PASS WITH QUALIFICATIONS**

---

## 1. Deployment Summary & Artifacts Deployed

1. **Control Plane (`openautomate-control-plane`):**
   - Built `linux/amd64` image `registry.cdac.in/openautomate/control-plane:0.1.0-SNAPSHOT` via `docker/Dockerfile.control-plane` from the Stage 16 working tree.
   - Streamed image to VM (`docker save | gzip -1 | ssh ... 'gunzip | docker load'`) and recreated `openautomate-control-plane` (`docker compose up -d --no-deps --force-recreate openautomate-control-plane`).
2. **Grafana Tempo Dashboard (`12-tempo-traces.json`):**
   - Copied reconciled `docker/observability/grafana/dashboards/12-tempo-traces.json` to `/data/open-automate/grafana/dashboards/12-tempo-traces.json` (`chown 472:472`).
   - Restarted `openautomate-grafana` (`docker compose restart openautomate-grafana`).
   - Verified all 13 other dashboards (`01`–`11`, `13`, `14`) and `datasources.yml` remained untouched (`2026-11-26 05:03`).
3. **VM Commands Executed (State-Changing):**
   - `docker tag sha256:e9ba9bf0806c8cac3c843cec6d4a481f7e195a9f1d4129be306ef68bcb2bcef9 registry.cdac.in/openautomate/control-plane:pre-stage16` -> `0` (rollback tag created)
   - `cp /data/open-automate/grafana/dashboards/12-tempo-traces.json /tmp/12-tempo-traces.json.pre-stage16` -> `0` (dashboard backup)
   - `docker save ... | gzip -1 | ssh ... 'gunzip | docker load'` -> `0`
   - `sudo cp /tmp/12-tempo-traces.json /data/open-automate/grafana/dashboards/12-tempo-traces.json && sudo chown 472:472 ...` -> `0`
   - `docker compose up -d --no-deps --force-recreate openautomate-control-plane` -> `0`
   - `docker compose restart openautomate-grafana` -> `0`

---

## 2. Container / Image Versions Before & After Deployment

| Service | Pre-Deploy Image / ID | Post-Deploy Image / ID | Status |
|---|---|---|---|
| `openautomate-control-plane` | `registry.cdac.in/openautomate/control-plane:0.1.0-SNAPSHOT` (`sha256:e9ba9bf0806c8cac3c843cec6d4a481f7e195a9f1d4129be306ef68bcb2bcef9`) | `registry.cdac.in/openautomate/control-plane:0.1.0-SNAPSHOT` (`sha256:fe7575409e1c1a557c889f4de0d0e3791992952c75a92033f239d9c89055054b`) | **PASS** (healthy) |
| `openautomate-grafana` | `grafana/grafana:11.3.0` (`sha256:a0f881232a6fb71a0554a47d0fe2203b6888fe77f4cefb7ea62bed7eb54e13c3`) | Same (restarted to reload provisioned dashboard) | **PASS** (healthy) |
| `openautomate-postgres` | `postgres:18.3-alpine` (`sha256:54451ecb8ab38c24c3ec123f2fd501303a3a1856a5c66e98cecf2460d5e1e9d7`) | Unchanged | **PASS** (healthy) |
| `openautomate-tempo` | `grafana/tempo:2.6.0` (`sha256:f55a8a1937fff0af3a760d376b476c8327fb30e432d5e7630d7938b67691e822`) | Unchanged | **PASS** (healthy) |
| `openautomate-worker-1..3` | `registry.cdac.in/openautomate/worker:0.1.0-SNAPSHOT` (`sha256:e0249ffac9e886d6b87c3ee14292c800b3b92575a478ee6c1d72b6e056fc75d3`) | Unchanged | **PASS** (all 3 healthy) |

---

## 3. HikariCP Effective Runtime Settings & PostgreSQL Connection Budget

- **Active Spring Profile:** `prod` (`The following 1 profile is active: "prod"`) — **PASS**
- **Env Overrides in `/data/open-automate/.env*` / `docker-compose.yml`:** None (`NONE_FOUND`) — **PASS**
- **Live Actuator Metrics (`http://172.27.0.3:8081/actuator/prometheus`):**
  - `hikaricp_connections_max{pool="OpenAutomateProdPool"} = 20.0` — **PASS**
  - `hikaricp_connections_min{pool="OpenAutomateProdPool"} = 5.0` — **PASS**
  - `hikaricp_connections{pool="OpenAutomateProdPool"} = 9.0` (`active=1.0`, `idle=8.0`, `pending=0.0`, `timeout_total=0.0`) — **PASS**
  - `hikaricp_connections_usage_seconds_max{pool="OpenAutomateProdPool"} = 0.286` (286 ms max usage; zero 60s leak-detection false positives or warnings) — **PASS**
- **Control Plane Startup & Readiness:**
  - `OpenAutomateProdPool - Start completed.`
  - `Started OpenAutomateApplication in 30.743 seconds`
  - `/actuator/health/readiness` -> `{"status":"UP"}` — **PASS**
- **PostgreSQL Connection Budget (`SHOW max_connections;` = `100`):**
  - Pre-deploy `openautomate_app`: `10` connections
  - Post-deploy `openautomate_app`: `9` `idle` connections (max capped at `20`), `openautomate_exporter`: `1`, `postgres`: `2`, background workers: `7` — well within `max_connections=100` — **PASS**
- **Worker Isolation:**
  - `openautomate-worker-1..3` attached only to `openautomate_execution-net`, `openautomate_telemetry-ingest-net`, `worker-egress-net` (zero `datastore-net`, zero DB connections) — **PASS**

---

## 4. Backend & Frontend Test Results

- **Backend JDK 21 Tests (`maven:3.9-eclipse-temurin-21`, OpenJDK `21.0.12.1+1-LTS`):**
  - Command: `mvn -B -pl backend -am test -Dtest=ProdHikariPoolConfigurationTest,OpenAutomatePropertiesTest -Dsurefire.failIfNoSpecifiedTests=false`
  - Result: **PASS** (`Tests run: 6, Failures: 0, Errors: 0, Skipped: 0`; `ProdHikariPoolConfigurationTest`: 2/2, `OpenAutomatePropertiesTest`: 4/4; exit code `0`).
- **Frontend / Guide Checks (prior to VM deploy):**
  - `npx tsc --noEmit`: **PASS**
  - `npm run validate:guide`: **PASS** (`499` paths verified, `131` Stage 15 line ranges verified)
  - `npx vitest run src/test/Stage15PerformanceMetadata.test.tsx src/test/auditProductionAssets.test.ts`: **PASS** (22/22)
  - `npm run build` & `node scripts/audit-production-assets.mjs`: **PASS** (`0` genuine exposures)

---

## 5. Grafana Datasources, Dashboard & Live Query Verification

- **Grafana Health (`http://127.0.0.1:3000/api/health`):** `{"database": "ok", "version": "11.3.0"}` — **PASS**
- **Datasources Verified (`/api/datasources`):**
  - `openautomate-tempo` (`tempo`, `http://openautomate-tempo:3200`) — **PASS**
  - `openautomate-prometheus` (`prometheus`, `http://openautomate-prometheus:9090`) — **PASS**
  - `openautomate-loki` (`loki`, `http://openautomate-loki:3100`) — **PASS**
  - `openautomate-alertmanager` (`alertmanager`, `http://openautomate-alertmanager:9093`) — **PASS**
- **Provisioned Dashboard (`/api/dashboards/uid/oam-tempo-traces`):**
  - `uid=oam-tempo-traces`, `title=End-to-End Request Traces & Latency (Tempo)`, `panels=19` — **PASS**
  - Panels `9` & `10` verified with `datasource: openautomate-tempo` & `refId: A` — **PASS**
  - Panel `11` override matcher verified as `Active Traces in Buffer` — **PASS**
  - Panel `13` (`Worker Execution Traces & Latency/Error Outliers`, `table`) verified with `limit=50`, `tableType=traces` — **PASS**
- **Visual Browser Inspection of Grafana UI:** **NOT TESTED** (Nginx `/grafana/` enforces authentication returning `401 Authorization Required` without interactive browser credentials; API & query execution verified directly inside `openautomate-grafana`).

### Panel-by-Panel Live Query & Telemetry Matrix

| Panel | Query / Target | Syntax Valid | Executes | Real Data Returned | Status |
|---|---|---|---|---|---|
| `1` | `sum(rate(otelcol_receiver_accepted_spans_total[5m]))` | Yes | Yes (`success`) | Yes (`3.66 ops/s`) | **PASS** |
| `2` | `sum(rate(otelcol_exporter_sent_spans_total[5m]))` | Yes | Yes (`success`) | Yes (`3.67 ops/s`) | **PASS** |
| `3` | `sum(rate(traces_spanmetrics_calls_total[5m]))` | Yes | Yes (`success`) | Yes (`1.84 ops/s`) | **PASS** |
| `4` | `sum(rate(traces_service_graph_request_total[5m]))` | Yes | Yes (`success`) | Yes (`1.84 ops/s`) | **PASS** |
| `5` | `sum(rate(traces_service_graph_request_failed_total[5m])) or vector(0)` | Yes | Yes (`success`) | Yes (`0` via fallback) | **PASS** |
| `6` | `sum(rate(otelcol_receiver_refused_spans_total[5m])) or vector(0)` | Yes | Yes (`success`) | Yes (`0` via fallback) | **PASS** |
| `7` | `sum by (span_name) (rate(traces_spanmetrics_calls_total[5m]))` | Yes | Yes (`success`) | Yes (`8` `span_name` series) | **PASS** |
| `8` | `sum by (client, server) (rate(traces_service_graph_request_total[5m]))` | Yes | Yes (`success`) | Yes (`user -> openautomate-control-plane`) | **PASS** |
| `9` | `{ resource.service.name =~ ".*" }` | Yes | Yes (`200`) | Yes (`5+` Control Plane traces) | **PASS** |
| `10` | `{ span.openautomate.execution_id != "" }` | Yes | Yes (`200`) | **No (`trace_count=0`)** — no execution traces currently in Tempo window | **PASS (No Matching Telemetry)** |
| `11` | `max(otelcol_processor_tail_sampling_sampling_traces_on_memory)` | Yes | Yes (`success`) | Yes (`5000`) | **PASS** |
| `12` | `sum(rate(traces_spanmetrics_size_total[5m]))` & `sum by (span_name)` | Yes | Yes (`success`) | Yes (`607.30 B/s`, `8` series) | **PASS** |
| `13` | `{ resource.service.name = "openautomate-worker" \|\| duration >= 500ms \|\| status = error }` | Yes | Yes (`200`) | Yes (`3` traces, e.g., `557ms` worker register) | **PASS** |

---

## 6. Smoke Tests, Logs & Regression Checks

- **Nginx HTTPS Frontend `/`:** HTTP `200` — **PASS**
- **Nginx HTTPS `/healthz`:** HTTP `200` — **PASS**
- **Control Plane `/api/v1/auth/csrf`:** HTTP `200` (CSRF token returned) — **PASS**
- **Nginx `/grafana/api/health`:** HTTP `401` (auth protection active) — **PASS**
- **Worker Re-registration After Control Plane Restart:** `openautomate-worker-1` logged `Worker registration successful! Status: REGISTERED` and all 3 workers (`1..3`) are healthy — **PASS**
- **Authenticated User Login & Test Execution Dispatch:** **NOT TESTED** (no test account/project credentials used or invented; explains empty `openautomate.execution_id` traces in Panel 10).
- **Container & Resource Regression:** All `19` containers running (`17` with healthchecks all `healthy`, `2` redis exporters `Up 9 days`), disk `12%` used (`192G` free), memory `5.6Gi / 15Gi` used (`9.8Gi` available) — **PASS**
- **Logs Observed:** Only standard startup deprecation warnings (`"stringified" flag ... deprecated`, Spring AOP `GenericFilterBean.init` CGLIB warning, `InitializeUserDetailsBeanManagerConfigurer` info/warn) and expected transient worker heartbeat re-registration during Control Plane container recreation. Zero HikariCP pool errors or leak warnings.

---

## 7. Rollback Readiness

- Pre-Stage 16 Control Plane image preserved on VM as `registry.cdac.in/openautomate/control-plane:pre-stage16`.
- Pre-Stage 16 `12-tempo-traces.json` backed up on VM at `/tmp/12-tempo-traces.json.pre-stage16`.
- Zero database migrations or volume modifications were performed; rollback is non-destructive (`docker tag pre-stage16 ... && docker compose up -d --no-deps --force-recreate openautomate-control-plane`).

---

## 8. Final Disposition

**PASS WITH QUALIFICATIONS** — Production HikariCP configuration (`OpenAutomateProdPool`, `max=20`, `min=5`), JDK 21 backend tests (`6/6`), reconciled `12-tempo-traces.json` dashboard provisioning, all 11 live PromQL queries, and Tempo TraceQL execution are verified on the AlmaLinux 10 VM. Qualifications: (1) Panel 10 (`span.openautomate.execution_id != ""`) executed cleanly (`200`) with `0` matching traces because no test execution was dispatched, (2) interactive login & execution dispatch were not tested, and (3) visual browser rendering of Grafana behind `/grafana/` auth was not tested.
