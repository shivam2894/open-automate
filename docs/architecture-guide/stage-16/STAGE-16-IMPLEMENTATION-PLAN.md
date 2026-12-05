# Stage 16 — Implementation Plan
## Production Database Pool Configuration & Enterprise Observability Dashboard Remediation

**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution`  
**Baseline HEAD:** `f2065a6e2a4119fdc85e46c37deca0b03d5ef075`  
**Status:** Active Implementation Plan

---

## 1. Scope & Explicit Boundaries

This stage implements two narrowly scoped production-readiness improvements:

1. **Workstream A — Production HikariCP Connection Pool Configuration**
   - Compute and document an explicit `spring.datasource.hikari.maximum-pool-size` (and supporting pool parameters) for `backend/src/main/resources/application-prod.properties` based on verified PostgreSQL capacity, container limits, Control Plane instance count, zero-DB-access verification for Grid Workers, and other database clients.
   - Add automated backend test coverage verifying the production profile loads the expected HikariCP pool configuration without breaking `dev` or `test` profiles.
2. **Workstream B — Grafana Tempo Dashboard Parity & Enterprise Observability Remediation**
   - Use `stat` filesystem timestamps to establish the newer `12-tempo-traces.json` as the starting source of truth (`docker/observability/grafana/dashboards/12-tempo-traces.json`, mtime `2026-12-04 10:51:01 +0530` vs `deployment/observability/grafana/dashboards/12-tempo-traces.json`, mtime `2026-11-25 01:41:59 +0530`).
   - Verify every PromQL and TraceQL query, datasource UID, panel override, and span/resource attribute against actual Alloy, Tempo, Prometheus, Control Plane, and Worker instrumentation.
   - Preserve valid, non-redundant worker/outlier trace visibility from the older dashboard alongside the newer end-to-end `openautomate.execution_id` execution trace view.
   - Synchronize both `docker/observability/grafana/dashboards/12-tempo-traces.json` and `deployment/observability/grafana/dashboards/12-tempo-traces.json` to parity.
3. **Architecture Guide Sync & Verification**
   - Update affected Architecture Guide metadata if needed while maintaining `npm run validate:guide`, `npx tsc --noEmit`, Vitest tests, `npm run build`, and `node scripts/audit-production-assets.mjs` passing with zero `.md` runtime dependencies.

### Explicit Exclusions
- No changes to `load-tests/` (`F15A-01`, `F15A-02`, `F15A-03`, `F15A-04`, `F15A-06`).
- No changes to `Jenkinsfile`, `preflight.sh`, or database Flyway schemas.
- No `git commit`, `git push`, `git reset`, `git clean`, `git stash`, or deployment execution.
- No deletion of historical Markdown files.

---

## 2. Execution Sequence

1. **Step 1 (Current):** Record Stage 16 Implementation Plan.
2. **Step 2 (Workstream A):** Update `backend/src/main/resources/application-prod.properties` with explicit HikariCP pool sizing (`maximum-pool-size=20`, `minimum-idle=5`, explicit timeouts and leak detection), add a focused Spring profile configuration test, and run `mvn test`.
3. **Step 3 (Workstream B):** Remediate `12-tempo-traces.json` in `docker/observability/grafana/dashboards/` and `deployment/observability/grafana/dashboards/`, validate JSON syntax and query/datasource alignment.
4. **Step 4 (Guide Sync & Verification):** Inspect Stage 8/9/15 Architecture Guide metadata for any stale HikariCP or Tempo dashboard references, update if necessary, and run all frontend/guide validation and build checks.
5. **Step 5 (Deliverables):** Write the remaining four Stage 16 reports under `docs/architecture-guide/stage-16/` and verify final Git status.
