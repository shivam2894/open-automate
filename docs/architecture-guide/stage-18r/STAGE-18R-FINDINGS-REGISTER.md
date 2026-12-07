# Stage 18R — Findings Register

**Date:** 2026-12-07T00:12+05:30  
**Branch:** `conditional_execution` (`064a482b3ecb4e5747abe5ffa7361c6dae614600`)

| ID | Component | Severity | Classification | Description & Evidence |
|---|---|---|---|---|
| `S18R-01` | VM Nginx & Frontend (`egov-oam.pune.cdac.in`) | High | **VERIFIED (DRIFT)** / **DEFERRED** | Deployed `/data/open-automate/nginx/conf.d/default.conf` (`sha256: 1d1b14ad...`) and `/data/open-automate/frontend/current -> releases/0.1.0` (`Dec 5 13:25`) predates Stages 16C–18: `GET /`, `/index.html`, `/assets/*.js`, `/assets/*.css` lack Stage 17C `Cache-Control` and restrictive CSP. Deferred because production/VM deployment is out of Stage 18R scope. |
| `S18R-02` | `SecurityConfig.java` (`HEAD` vs `GET`) | Low | **VERIFIED** / **ACCEPTED LIMITATION** | Live `HEAD /api/v1/auth/csrf` and `HEAD /actuator/health` return `401` because `SecurityConfig` permits `HttpMethod.GET` only, whereas `GET` returns `200`. Browsers use `GET`; probes using `curl -I` (`HEAD`) receive `401`. |
| `S18R-03` | Live Auth (`ROLE_DEV_ADMIN` vs non-`DEV_ADMIN`) | High | **BLOCKED BY ENVIRONMENT** | `openautomate` DB has `users=2`, `projects=0`, `executions=0`; no authorized test credentials available in this session and creating/modifying accounts is prohibited. |
| `S18R-04` | Live End-to-End Execution & Persistence | High | **BLOCKED BY ENVIRONMENT** | Workers `1–3`, Control Plane, RabbitMQ (`13` queues), and PostgreSQL `18.3` are healthy and polling, but `projects=0` and `executions=0` on the VM and creating persistent test data without authorization is prohibited. |
| `S18R-05` | Local `@SpringBootTest` DB Suite | Medium | **BLOCKED BY ENVIRONMENT** | Local `openautomate_p03_test` PostgreSQL DB has a pre-existing Flyway V1 checksum mismatch (`-186254898` vs `2026228956`); destructive repair prohibited. |
| `S18R-06` | Firefox & WebKit Browsers | Low | **BLOCKED BY ENVIRONMENT** | Only Chromium is installed in `~/Library/Caches/ms-playwright/`. |
| `S18R-07` | Live Jenkins Pipeline Execution | Medium | **NOT VERIFIED** | Only static validation + local `tar` packaging executed; production/VM Jenkins deployment prohibited. |
