# STAGE-10A — Findings and Gaps

1. **`F10A-01` (`HIGH` — Security / Separate Remediation): Portainer Port `9000:9000` Exposed Directly & Privileged Docker Socket**
   - **Evidence:** `docker/docker-compose.yml:1122-1135` publishes `"9000:9000"` on `openautomate-portainer` (bypassing Nginx `auth_request` on `/portainer/`) and mounts `/var/run/docker.sock` without `cap_drop`/`read_only`.
   - **Impact:** Direct host-port access to `:9000` bypasses Control Plane Dev Admin authentication.
   - **Scope:** Document in Stage 10; requires separate Compose/firewall remediation.

2. **`F10A-02` (`HIGH` — Security / Separate Remediation): Static Base64 RabbitMQ Credentials in Nginx Proxy & HTML `sub_filter`**
   - **Evidence:** `docker/nginx/conf.d/default.conf:188,194` injects a hardcoded Base64 `Authorization: Basic ...` header and seeds `localStorage` via `sub_filter` for `/rabbitmq/`, and `/rabbitmq/` + `/portainer/` do not strip `X-Auth-*` headers.
   - **Impact:** Static credential embedded in Nginx config and delivered to authenticated Dev Admin browsers.
   - **Scope:** Document in Stage 10; requires separate security remediation.

3. **`F10A-03` (`HIGH` — Operational / Separate Remediation): No Flyway Undo or Database Rollback During Release Rollback**
   - **Evidence:** `docker/docker-compose.yml:233-236` runs Flyway migrations automatically on Control Plane startup, while `scripts/deployment/orchestrate_deploy.sh:780-953` only rolls back containers, Nginx configs, and frontend symlinks.
   - **Impact:** If a release introduces a breaking schema migration, rolling back the Control Plane container leaves the newer schema in PostgreSQL.
   - **Scope:** Document in Stage 10 lifecycle/rollback view.

4. **`F10A-04` (`MEDIUM` — CI/CD Mismatch): `Jenkinsfile` Invokes Unconfigured Checkstyle & SpotBugs Plugins**
   - **Evidence:** `Jenkinsfile:77` runs `mvn checkstyle:check spotbugs:check -B`, but `pom.xml` (no `<parent>`), `backend/pom.xml`, `worker/pom.xml`, and `execution-core/pom.xml` declare zero Checkstyle or SpotBugs plugins in `build/plugins` or `pluginManagement`.
   - **Impact:** Confirmed POM configuration omission and potential Maven plugin-resolution failure (`spotbugs:check` is not in default `org.apache.maven.plugins` prefix); runtime Jenkins pipeline failure was not executed/demonstrated in this static audit.
   - **Scope:** Document in Stage 10 Build & Release Pipeline.

5. **`F10A-05` (`MEDIUM` — Verification Script / Environment Dependency): `verify_gates.py` Defaults to `localhost:9090/:3100/:3200`**
   - **Evidence:** `scripts/deployment/verify_gates.py` defaults `PROM_URL`/`LOKI_URL`/`TEMPO_URL` to localhost ports, whereas `docker/docker-compose.yml` publishes zero host ports for Prometheus, Loki, or Tempo.
   - **Impact:** Gates 2, 4, and 5 require explicit environment overrides or internal network execution on the VM.
   - **Scope:** Document in Stage 10 Build & Release / Troubleshooting.

6. **`F10A-06` (`MEDIUM` — Infrastructure / Host Gap, Cross-Ref `F9A-02`): Canonical Compose Omits `node-exporter`, `cAdvisor`, and Inventory Timer**
   - **Evidence:** `docker/docker-compose.yml` omits `node-exporter`/`cAdvisor`, `prometheus.yml:102-107` targets `172.25.0.1:9100`, and `deployment/` contains no systemd timer for `publish-host-inventory.sh`.
   - **Scope:** Document in Stage 10 Host Prerequisites & Cross-Link to Stage 9.

7. **`F10A-07` (`MEDIUM` — Lifecycle / Shutdown): `stop_grace_period` & `server.shutdown=graceful` Not Configured**
   - **Evidence:** No service in `docker/docker-compose.yml` sets `stop_grace_period` (Docker 10s default applies), and `application*.properties` does not set `server.shutdown=graceful`.
   - **Impact:** In-flight HTTP requests or long Playwright browser steps during container stop may hit the 10s SIGKILL window.
   - **Scope:** Document in Stage 10 Deployment Lifecycle.

8. **`F10A-08` (`LOW` — Documentation / TLS): Stale Compose Header & Missing HTTP→HTTPS Redirect**
   - **Evidence:** `docker/docker-compose.yml:2` header claims `16-Container, 8-Network` (actual: `19` services, `9` networks, `10` volumes); `default.conf:33` listens on `:80` without redirecting to `:443`; `redis-cache-exporter` and `redis-state-exporter` lack Compose `healthcheck`s.
   - **Scope:** Document accurately in Stage 10 inventory.
