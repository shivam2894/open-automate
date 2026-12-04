# Stage 0 — Open Questions, Discrepancies & Decisions

---

## 1. Confirmed Repository Discrepancies (Recorded, Not Silently Altered)

1. **`docs/architecture.md` vs. Current Codebase**: `docs/architecture.md` describes an older Java 17 / Spring Boot 3.3.x / `backend` + `frontend` monorepo; actual code uses **Java 21**, **Spring Boot 4.1.2**, and includes `execution-core` and `worker`.
2. **`docker/docker-compose.yml` Header Comment vs. YAML**: File header states *"16-Container, 8-Network"*; actual YAML defines **19 services / 19 container instances** and **9 networks**.
3. **Root `docker-compose*.yml` & `docs/deployment/*.md`**: Root Compose files are deprecated; `docs/deployment/docker-infrastructure-architecture.md` and `jenkins-pipeline-redesign.md` are marked `PROPOSED`. Canonical implementation is `docker/docker-compose.yml`.
4. **Control Plane Packaging**: `backend/pom.xml` uses `packaging=war` with `spring-boot-starter-tomcat` (`provided`) and `OpenAutomateApplication extends SpringBootServletInitializer`, while `docker/Dockerfile.control-plane` runs it standalone via `java -jar /app/openautomate-control-plane.war` (not external Tomcat).
5. **`Observability-Audit-Report.md` Top Summary vs. § G Closure**: Top summary (line 12) still mentions static `0` quota placeholders, whereas **§ G Final Qualification Closure** (lines 121–144) and `PlatformExecutionMetricsService.java` confirm real instrumentation is implemented.
6. **`12-tempo-traces.json` Sync**: Differs between `deployment/observability/grafana/dashboards/` and `docker/observability/grafana/dashboards/`.
7. **`/trace-viewer/` Nginx Route**: No dedicated `location /trace-viewer/` block in `docker/nginx/conf.d/default.conf`; static trace-viewer assets live in `backend/src/main/resources/static/trace-viewer/` inside `ROOT.war`, while Nginx `location /` serves `/var/www/frontend/current` (copied with `trace-viewer/` during `frontend/dist` build).

---

## 2. Inferred Decisions `[INFERRED — NEEDS CONFIRMATION]`

- **HTTP Polling by Workers vs. RabbitMQ Direct Consume** `[INFERRED — NEEDS CONFIRMATION]`: `WorkerApplication` excludes `RabbitAutoConfiguration` and uses `WorkerControlPlaneClient` over HTTP/HTTPS, likely to keep workers zero-inbound-port, decoupled from RabbitMQ credentials/network, and compatible with 7-tier PostgreSQL lock ordering & `claimGeneration` fencing.
- **Executable WAR Packaging** `[INFERRED — NEEDS CONFIRMATION]`: Maintained to allow either standalone container execution (`java -jar`) or legacy servlet deployment.
- **Dual Redis Instances (Cache `6379` vs. State `6380` `noeviction`)** `[INFERRED — NEEDS CONFIRMATION]`: Separates evictable object/Git caches from non-evictable rate limits, session epochs, and execution snapshots.

---

## 3. Open Decisions & Risks for Stage 1+

1. **Canonical `VITE_REPO_BLOB_URL`**: Confirm `https://github.com/shivam2894/open-automate/blob` (derived from `git remote -v`) is the exact URL to pin against `23d14c8727fa0b3611dfa4efe021241befb4f086` in production builds.
2. **Stage 0 Snapshot Staleness**: Since `backend/` had two recent fixes committed in `23d14c8`, verify whether any local uncommitted work remains in `research/` or elsewhere before Stage 1 begins.
3. **Bundle Budget Risk**: `@xyflow/react` peerDependencies (`react >=18`) are compatible; Stage 1 must still verify Vite `manualChunks` keeps the main SPA chunk unaffected.
