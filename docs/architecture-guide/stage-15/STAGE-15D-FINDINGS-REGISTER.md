# Stage 15D — Findings & Qualifications Register

**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution` | **HEAD:** `f2065a6e2a4119fdc85e46c37deca0b03d5ef075`

---

## 1. Stage 15A Open Engineering Findings (Surfaced in Guide, Out of Scope to Remediate Here)

| ID | Severity | Status | Summary |
| --- | --- | --- | --- |
| `F15A-01` | High | Open (External to Guide) | `load-tests/common/config.js` and `load-tests/preflight.sh` default `OPENAUTOMATE_BASE_URL` to an external deployment hostname and use placeholder/hardcoded UUIDs. (Note: Stage 15C `audit_stage15` already redacted bridge IPv4 targets and external default hostname from frontend guide catalogs.) |
| `F15A-02` | High | Open (External to Guide) | `load-tests/common/auth.js` checks `OPENAUTOMATE_API_TOKEN` but does not implement `Bearer` header injection. |
| `F15A-03` | Medium | Open (External to Guide) | k6 scenarios and `preflight.sh` are not wired into `Jenkinsfile`; `load-tests/results/` contains `0` retained benchmark outputs. |
| `F15A-04` | Medium | Open (External to Guide) | `scenario-b-dispatch-burst.js` and `scenario-c-suite-endurance.js` lack teardown cleanup for orphaned executions. |
| `F15A-05` | Low | Open (External to Guide) | `application-prod.properties` omits a HikariCP `maximum-pool-size` override; workers lack a direct Prometheus scrape endpoint (relying on OTLP/Alloy push). |
| `F15A-06` | Informational | Open (External to Guide) | `load-tests/preflight.sh` uses macOS `dscacheutil` before falling back to `dig`. |

---

## 2. Stage 15D Audit & Shared-Component Qualifications

| ID | Severity | Status | Summary & Evidence |
| --- | --- | --- | --- |
| `F15D-01` | Low | Pre-existing External Divergence | `docker/observability/grafana/dashboards/12-tempo-traces.json` differs from `deployment/observability/grafana/dashboards/12-tempo-traces.json` (`13` of `14` dashboards are identical). |
| `F15D-02` | Low | Open Shared-Component Qualification | `CrossStageLinksBar.tsx` does not import `QUERY_DEFINITIONS` or `DOCKER_MANIFESTS`, so valid target IDs `qry-skip-locked-claim` (`entityRepositoryCatalog.ts`) and `manifest-canonical` (`deploymentCatalog.ts`) render as `Unavailable Stage 6/10 ref` badges in the UI. |
| `F12D-03` | Informational | Pre-existing Shared Layout | `AppLayout` sidebar remains expanded at `390x844` mobile (`13-responsive-mobile-390.png`). |
| `F12D-04` | Informational | Verification Qualification | Playwright evidence screenshots (`01`–`13`) used mocked `ROLE_DEV_ADMIN` `/api/auth/me` interception rather than live backend authentication. |
| `F12D-05` | Informational | Test Harness Qualification | Full frontend Vitest suite (`npm test -- --run`) requires `--testTimeout=15000` for clean completion (`83` files, `666` tests). |

---

## 3. Summary

- **Critical / High Stage 15 UI or Metadata Defects:** `0`
- **Blocking Closure Issues:** `0`
- **All Stage 15C Asset Security Checks:** `0` genuine exposures, `0` unresolved (`audit-production-assets.mjs`).
