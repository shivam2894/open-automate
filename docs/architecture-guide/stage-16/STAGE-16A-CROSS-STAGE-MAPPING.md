# Stage 16A — Cross-Stage Mapping (`STAGE-16A-CROSS-STAGE-MAPPING.md`)

**Evidence Classification:** `VERIFIED` — every target tab, sub-tab, and catalog ID below was extracted directly from `frontend/src/pages/admin/ArchitectureGuidePage.tsx` and `frontend/src/data/architecture-guide/**`.

Stage 16 (`tab=frontend`, planned) connects the browser SPA to every backend, security, configuration, observability, deployment, testing, and performance surface already documented in Stages 2 and 7–15.

---

## 1. Mapping to Stage 2 — 3-View Architecture Explorer (`tab=explorer`)

| Frontend Surface | Stage 2 `ARCHITECTURE_COMPONENTS` IDs | Verified Relationship |
|---|---|---|
| Browser SPA Runtime & Shell | `ctx-browser-spa`, `actor-engineer`, `actor-dev-admin` | Primary React 18 SPA entry (`App.tsx`, `AppLayout.tsx`) used by Engineers and Dev Admins |
| Chrome Extension Bridge | `ctx-extension` | `useExtensionBridge.ts` <-> `extension/content/webapp-bridge.js` |
| Nginx Edge & Backend API | `dep-nginx`, `log-control-plane`, `dep-control-plane` | `/api/v1/*` and `/ws/executions` proxied by Nginx to Spring Boot Control Plane |
| Execution & Realtime Data | `log-execution-core`, `log-worker`, `log-rabbitmq`, `log-redis-state`, `log-postgres` | Frontend triggers runs via Control Plane and consumes live progress over STOMP/WS + polling |
| Embedded Ops Consoles | `dep-grafana`, `dep-prometheus`, `dep-loki`, `dep-tempo`, `dep-portainer` | Embedded via `/admin/grafana`, `/admin/rabbitmq`, `/admin/portainer`, `/admin/logs`, `/admin/metrics` |

---

## 2. Mapping to Stage 7 — Security Architecture (`tab=security`)

| Frontend Security Concern | Stage 7 Sub-Tab (`VALID_STAGE7_SUBS`) | Exact Stage 7 Catalog IDs |
|---|---|---|
| Browser SPA & Nginx TLS / Headers | `browser-security`, `infrastructure` | `sec-browser`, `sec-nginx`, `tb-browser-nginx` |
| Cookie Session & CSRF (`XSRF-TOKEN` -> `X-XSRF-TOKEN`) | `authentication` | `auth-session`, `sec-backend`, `tb-nginx-backend` |
| `ProtectedRoute`, `AdminRoute`, `DevAdminRoute` | `authorization`, `project-isolation` | `role-user`, `role-admin`, `role-dev-admin` |
| Personal Access Tokens UI (`/settings/tokens`) | `tokens-worker` | `auth-oat` |
| Embedded Consoles (`auth_request /api/v1/auth/verify-dev-admin`) | `infrastructure` | `sec-consoles`, `tb-nginx-consoles` |
| WebSocket STOMP Auth Boundary | `browser-security`, `controls-threats` | `tb-ws-stomp` |

---

## 3. Mapping to Stage 8 — Configuration & Environments (`tab=config`)

| Frontend Config Concern | Stage 8 Sub-Tab (`VALID_STAGE8_SUBS`) | Exact Stage 8 Catalog IDs |
|---|---|---|
| Vite Build Env Vars (`VITE_REPO_BLOB_URL`, `VITE_LOCAL_WORKSPACE_ROOT`) | `precedence-secrets`, `inventory` | `prec-frontend-build` |
| Extension Storage Precedence | `precedence-secrets` | `prec-extension-storage` |
| Nginx Edge & Proxy Precedence | `precedence-secrets`, `env-comparison` | `prec-nginx`, `prec-docker-compose` |

---

## 4. Mapping to Stage 9 — Observability & Health (`tab=observability`)

| Frontend Observability Surface | Stage 9 Sub-Tab (`VALID_STAGE9_SUBS`) | Exact Stage 9 Catalog IDs |
|---|---|---|
| `AdminLogExplorerPage` (`/admin/logs` + SSE `/api/v1/admin/logs/stream`) | `logging` | `obs-comp-loki`, `obs-comp-alloy` |
| `AdminMetricsPage` (`/admin/metrics`) | `metrics`, `health` | `obs-comp-control-plane`, `obs-comp-prometheus`, `hc-cp-actuator` |
| `GrafanaConsolePage` (`/admin/grafana`) | `dashboards` | `obs-comp-grafana` |
| `IncidentsPage` (`/admin/incidents`) | `rules-alerts`, `troubleshooting` | `obs-comp-alertmanager` |
| Nginx Edge Health (`/healthz`) | `health` | `hc-nginx-edge` |

---

## 5. Mapping to Stage 10 — Deployment & Infrastructure (`tab=deployment`)

| Frontend Deployment Surface | Stage 10 Sub-Tab (`VALID_STAGE10_SUBS`) | Exact Stage 10 Catalog IDs |
|---|---|---|
| Static SPA Served by Nginx (`/var/www/frontend/current`) | `services`, `manifests` | `svc-nginx`, `manifest-canonical`, `net-frontend` |
| Jenkins Stage 4 (`Deploy Frontend SPA`) | `pipeline`, `lifecycle`, `environments` | `svc-nginx`, `svc-control-plane` |
| Admin Console Proxies (`/grafana/`, `/rabbitmq/`, `/portainer/`) | `networks`, `services` | `svc-grafana`, `svc-rabbitmq`, `svc-portainer`, `net-management` |

---

## 6. Mapping to Stage 11 — Decisions & Extension Playbooks (`tab=decisions` & `tab=extensions`)

| Frontend Topic | Stage 11 Tab & Sub-Tab | Exact Stage 11 Catalog IDs |
|---|---|---|
| Adding a New Frontend Feature / Route / API Method | `tab=extensions&sub=playbooks` | `ext-frontend-feature` |
| Local Frontend Dev (`vite` `:5173` + `/api` proxy) | `tab=extensions&sub=local-setup` | `ext-local-dev-grid` |
| Architectural Decisions & Frontend Glossary Terms | `tab=decisions&sub=adrs` / `glossary` | `ADR_CATALOG` (29 IDs), `GLOSSARY_TERMS` (42 IDs) |

---

## 7. Mapping to Stage 12 — Troubleshooting (`tab=troubleshooting`)

| Frontend Failure Symptom | Stage 12 `DIAGNOSTIC_SCENARIOS` ID |
|---|---|
| Live execution UI stale / WS disconnected / polling degraded | `diag-fe-websocket-stale-ui` |
| 401 / 403 / CSRF token rejection on frontend mutations | `diag-sec-auth-csrf-401-403` |
| Nginx 502/504 Bad Gateway on `/api/` or `/ws/` | `diag-infra-nginx-502-504` |

---

## 8. Mapping to Stage 13 — APIs & Messaging (`tab=apis`)

| Frontend Integration Surface | Stage 13 Sub-Tab (`VALID_STAGE13_SUBS`) | Exact Stage 13 Catalog IDs |
|---|---|---|
| `src/api/client.ts` (178 `api.*` methods) & 4 Admin Modules | `rest`, `overview` | Stage 13 REST endpoint catalog |
| `useExecutionStream.ts` (STOMP `/ws/executions` + `800ms` polling fallback) | `websocket` | `rt-ws-transport`, `rt-stomp-execution`, `rt-http-polling-degraded` |
| `adminLogs.ts` `createLogEventSource` (`/api/v1/admin/logs/stream`) | `websocket` | `rt-sse-admin-logs` |
| `DlqRecordsPage` (`/admin/dlq`) | `rabbitmq` | RabbitMQ DLQ endpoints & exchanges |

---

## 9. Mapping to Stage 14 — Testing & Quality Gates (`tab=testing`)

| Frontend Quality Surface | Stage 14 Sub-Tab (`VALID_STAGE14_SUBS`) | Exact Stage 14 Catalog IDs |
|---|---|---|
| Vitest + Testing Library (`85` files, `673` cases) | `suites`, `architecture` | `surf-frontend` (`frontend` surface), `surf-extension` (`extension` surface) |
| Jenkins Lint/Typecheck & Vitest Gates | `ci-gates`, `traceability` | `ci-stage-02-static-analysis`, `ci-stage-05-frontend-vitest` |
| Known Frontend/CI Test Gaps | `playbooks`, `ci-gates` | `F14A-01` through `F14A-08` |

---

## 10. Mapping to Stage 15 — Performance & Scalability (`tab=performance`)

| Frontend Performance Surface | Stage 15 Sub-Tab (`VALID_STAGE15_SUBS`) | Exact Stage 15 Catalog IDs |
|---|---|---|
| Control Plane API Latency Impacting SPA | `architecture`, `metrics`, `load-tests` | `perf-comp-control-plane`, `scale-control-plane`, `perf-scenario-a`..`d` |
| WebSocket & Execution Stream Scaling | `scalability`, `troubleshooting` | `perf-comp-control-plane`, `perf-comp-dual-redis` |
