# Stage 16 — Workstream B: Grafana Tempo Dashboard Comparison Report

**Dashboard:** `12-tempo-traces.json` (`uid: oam-tempo-traces`, `title: End-to-End Request Traces & Latency (Tempo)`)  
**Files Compared:**
1. `docker/observability/grafana/dashboards/12-tempo-traces.json`
2. `deployment/observability/grafana/dashboards/12-tempo-traces.json`

---

## 1. Authoritative Filesystem Timestamp Comparison (`stat`)

| File | Size (bytes) | `mtime` | Epoch | Disposition |
|---|---|---|---|---|
| `docker/observability/grafana/dashboards/12-tempo-traces.json` | `21003` | `2026-12-04 10:51:01 +0530` | `1796361661` | **NEWER — Starting Source of Truth** |
| `deployment/observability/grafana/dashboards/12-tempo-traces.json` | `29164` | `2026-11-25 01:41:59 +0530` | `1795551119` | **OLDER (~9.4 days behind)** |

All other 13 dashboards (`01`–`11`, `13`, `14`) were verified via `diff -q` to be identical between `docker/observability/grafana/dashboards/` and `deployment/observability/grafana/dashboards/`.

---

## 2. Structural & Panel Diff (Before Reconciliation)

- **Identical across both files:** Header (`100`), Row `101`, Panels `1`–`6` (OTEL & Tempo ingestion/rate stats), Row `102`, Panels `7`–`8` (Span velocity & Service Graph cross-service velocity), Row `103`, Row `105`, Panels `11`–`12` (Tail-sampling buffer & Spanmetrics telemetry rate).
- **Differences identified:**
  - **Panel `9` (`Live Distributed Trace Stream`):**
    - `docker/` (newer): `type: "traces"`, `targets: [{ query: "{ resource.service.name =~ \".*\" }", queryType: "traceql" }]` (missing explicit `datasource` & `refId` on target).
    - `deployment/` (older): `type: "table"`, `tableType: "traces"`, `limit: 50`, explicit `datasource`, Explore link on `traceID`.
  - **Row `104` & Panel `10`:**
    - `docker/` (newer): Row `104` = `🎯 End-to-End Execution Traces (Control Plane ↔ Worker)`; Panel `10` = `type: "traces"`, `targets: [{ query: "{ span.openautomate.execution_id != \"\" }", queryType: "traceql" }]` (missing explicit `datasource` & `refId` on target).
    - `deployment/` (older): Row `104` = `🧪 Worker Test Executions & Latency Outliers`; Panel `10` = `type: "table"`, `tableType: "traces"`, `limit: 50`, `query: "{ resource.service.name = \"openautomate-worker\" || duration >= 500ms || status = error }"`, with clickable `traceID` Explore link and `traceService`/`traceDuration` formatting overrides.
  - **Panel `11` (`Tail-Sampling Buffer Active Traces`):**
    - Both files had a stale override matcher `"Traces in Tail-Sampling Buffer"` that did not match `legendFormat: "Active Traces in Buffer"`.

---

## 3. Reconciliation Outcome

Starting from `docker/observability/grafana/dashboards/12-tempo-traces.json`:
1. Added explicit `"datasource": {"type": "tempo", "uid": "openautomate-tempo"}` and `"refId": "A"` to `targets[0]` in Panels `9` and `10`.
2. Preserved the older dashboard's valid `Worker Execution Traces & Latency/Error Outliers` `table` panel (including its `traceID` Explore link, `openautomate-worker` / `openautomate-control-plane` color mappings, and `traceDuration` gauge) as **Panel `13`** under Row `104` (`gridPos: y=39, h=9, w=24`), shifting Row `105` and Panels `11`–`12` down cleanly by 9 rows (`y=48`, `y=49`).
3. Fixed Panel `11`'s override matcher from `"Traces in Tail-Sampling Buffer"` to `"Active Traces in Buffer"`.
4. Bumped dashboard `version` from `4` to `5`.
5. Synchronized both `docker/observability/grafana/dashboards/12-tempo-traces.json` and `deployment/observability/grafana/dashboards/12-tempo-traces.json` to byte-for-byte parity (`diff -s` confirmed identical; `19` total panel entries).
