# STAGE-9A — Cross-Section Navigation & Deep-Link Audit (Audit E)

## Navigation Matrix
| Origin | Expected Destination | Verified Target ID Exists? | Result | Source Evidence |
|---|---|---|---|---|
| Overview (`ObservabilityOverviewExplorer.tsx:140`) | Configuration Explorer | **FAIL** (`obs-comp-control-plane` / `obs-comp-worker` / `obs-comp-alloy` use `cfg-otlp-endpoint` and `cfg-management-port`) | **FAIL** | `configurationCatalog.ts` uses `cfg-otel-endpoint` (L999) and `cfg-mgmt-server-port` (L970) |
| Distributed Tracing (`DistributedTracingExplorer.tsx:58`) | Configuration Explorer | **FAIL** (`cfg-otlp-endpoint` does not exist) | **FAIL** | `configurationCatalog.ts:999` (`id: 'cfg-otel-endpoint'`) |
| Health & Readiness (`HealthReadinessExplorer.tsx:54`) | Configuration Explorer (`cfg-worker-heartbeat-interval`) | **PASS** | **PASS** | `configurationCatalog.ts:1213` |
| Execution Observability (`ExecutionObservabilityExplorer.tsx:25`) | Execution Engine Explorer (`tab=engine&sub=architecture`) | **PASS** | **PASS** | `ArchitectureGuidePage.tsx:581-590` |
| Telemetry Security (`TelemetrySecurityExplorer.tsx:21,78`) | Security Architecture (`tab=security&sub=infrastructure`) & Config Explorer (`tab=config`) | **PASS** | **PASS** | `ArchitectureGuidePage.tsx:581-590` |
| Metrics / Dashboards / Rules / Troubleshooting | Internal Stage 9 sub-tabs (`?tab=observability&sub=...&item=...`) | **PASS** | **PASS** | `ArchitectureGuidePage.tsx:169-192,315-329,570-593`; `Stage9ObservabilityExplorer.test.tsx:188-198` |

## Findings
- **Finding ID:** `F9A-03`
- **Severity:** `MEDIUM`
- **Exact File Paths:** `frontend/src/data/architecture-guide/observability/observabilityCatalog.ts:38,53,99` and `frontend/src/components/admin/architecture/observability/DistributedTracingExplorer.tsx:58`
- **Relevant IDs:** `cfg-otlp-endpoint`, `cfg-management-port`
- **Evidence:** `observabilityCatalog.ts` and `DistributedTracingExplorer.tsx` pass `'cfg-otlp-endpoint'` and `'cfg-management-port'` to Configuration Explorer, whereas `configurationCatalog.ts` defines `'cfg-otel-endpoint'` (L999) and `'cfg-mgmt-server-port'` (L970).
- **Impact:** Clicking those two Configuration Explorer deep links opens `?tab=config&sub=inventory&item=cfg-otlp-endpoint` without matching the target entry in `ConfigurationInventoryExplorer`.
- **Recommended Correction:** Update `'cfg-otlp-endpoint'` → `'cfg-otel-endpoint'` and `'cfg-management-port'` → `'cfg-mgmt-server-port'` in `observabilityCatalog.ts`, `DistributedTracingExplorer.tsx`, and `STAGE-9-CROSS-SECTION-INTEGRATION-REPORT.md`, and add cross-stage config-ID validation to `validate-architecture-guide.mjs`.
- **Action Type:** Frontend metadata + UI link + documentation fix (not implemented during read-only audit).
