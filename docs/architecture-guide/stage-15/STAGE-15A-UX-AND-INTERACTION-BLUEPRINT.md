# Stage 15A — UX & Interaction Blueprint

**Proposed Section:** Section 17 — Performance, Load Testing & Scalability Explorer  
**Proposed Route:** `/admin/architecture?tab=performance` (protected by `DevAdminRoute` / `ROLE_DEV_ADMIN`)

---

## 1. Seven Interactive Views (`sub=` Query Parameter)

1. **`sub=overview` (Performance Overview):** Summarizes existing k6 scripts (`4`), preflight gate (`1`), verified performance metrics (`42` custom Micrometer + `8` Prometheus scrape jobs), `14` Grafana dashboards, `13` performance alerts, and prominent "Scripts Exist / 0 Retained Runs" status banner.
2. **`sub=load-tests` (Load Test Explorer):** Searchable/filterable explorer for all 4 k6 scenarios + `preflight.sh` showing VU/stage profiles, thresholds, env vars, safety warnings (`F15A-01`, `F15A-02`, `F15A-04`), and source references.
3. **`sub=architecture` (Performance Architecture):** Lazy-loaded `@xyflow/react` diagram (Nginx → Control Plane Virtual Threads → PostgreSQL `SKIP LOCKED` / Dual Redis / RabbitMQ → Worker `FixedThreadPool(maxConcurrency)` → Playwright `/dev/shm` → Artifact Storage) with node inspector and accessible textual equivalent.
4. **`sub=metrics` (Metrics & Dashboards):** Filterable metric catalog distinguishing *Instrumented*, *Exported*, *Scraped*, *Dashboarded*, and *Alerted* metrics, linking directly to Stage 9 (`?tab=observability`) dashboards and alert rules without fabricating live values.
5. **`sub=scalability` (Scalability Explorer):** Separates *Current Architecture*, *Config-Supported Scaling*, *Theoretical/Unverified*, and *Explicit Unknowns* (never inventing RPS or max worker limits).
6. **`sub=troubleshooting` (Performance Troubleshooting):** Symptom-to-diagnosis explorer for DB pool exhaustion, queue backlog, worker saturation, Playwright OOM/`/dev/shm`, RabbitMQ memory alarm, and Redis timeouts, cross-linked to Stage 9 (`obs-comp-*`) and Stage 12 (`diag-exec-stuck-queued`).
7. **`sub=playbooks` (Performance Playbooks):** Safe local/staging k6 execution, result interpretation, latency investigation, worker saturation, queue buildup, DB pressure, and capacity change validation playbooks with safe placeholder env vars and copy-command buttons.

---

## 2. Design System & Cross-Stage Integration

- Reuses OpenAutomate's dark industrial OKLCH tokens, emerald/cyan/amber/rose semantic badges, `Cmd/Ctrl+K` search, URL deep-linking (`item=`), Back/Forward support, and `CrossStageLinksBar`.
- Stage 15C must read and apply `reactbits`, `emil-design-eng`, and `ui-ux-pro-max` skills (and `ui-constructor` if available).
- Cross-stage IDs reused without duplication: Stage 5 (`eng-flow-engine`), Stage 6 (`qry-skip-locked-claim`, `redis-cache`, `redis-state`), Stage 8 (`cfg-exec-max-global-workers`), Stage 9 (`obs-comp-control-plane`, `obs-comp-worker`, `obs-comp-prometheus`), Stage 10 (`manifest-canonical`, `net-execution`), Stage 12 (`diag-exec-stuck-queued`), Stage 13 (`rt-stomp-execution`), Stage 14 (`ci-stage-06-observability-validation`, `F14A-04`).
