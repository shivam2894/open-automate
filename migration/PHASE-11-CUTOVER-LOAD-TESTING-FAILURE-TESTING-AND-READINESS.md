# OpenAutomate — Phase 11: Clean Development Deployment, Qualification, Load Testing & Failure Recovery

> **Document Status**: Canonical Phase 11 Specification — Revision 11B (Post-P0-Remediation & Local Compose Qualified)  
> **Objective**: **Clean Development Deployment, Infrastructure Cleanup, Docker Compose Initialization, Functional Verification, Load Testing and Failure-Recovery Qualification.**  
> **Source-Verified Stack**: Java 21 LTS | Spring Boot 4.1.2 | Embedded Tomcat 11 (`ROOT.war`) | PostgreSQL 18.3 | RabbitMQ 3.13+ | Redis 7.2+ | Playwright 1.49.0 (code + `mcr.microsoft.com/playwright/java:v1.49.0-noble` worker image) | React + Vite (`frontend/dist`) | Nginx 1.27 Alpine  
> **Target Environment**: AlmaLinux 10 Development VM (`egov-oam.pune.cdac.in`) | Application Root `/data/open-automate/`  
> **Execution Status**: **PRE-DEPLOYMENT REMEDIATIONS COMPLETE & LOCALLY QUALIFIED — READY FOR TARGET ALMALINUX 10 EXECUTION (`11B`–`11K` PENDING HOST RUN)**

---

## Executive Context & Scope Boundaries

OpenAutomate is currently in development on a shared/existing AlmaLinux 10 VM that hosts an obsolete legacy deployment (legacy Tomcat 10 + `ROOT.war`, legacy host-level Nginx configuration, old application containers, old application-specific volumes/networks, and disposable PostgreSQL/Redis/RabbitMQ application state).

This specification governs the **controlled cleanup of obsolete OpenAutomate resources** and the **fresh, clean Docker Compose development deployment** of the current architecture defined in:
- `migration/PHASE-09-DOCKER-AND-DEPLOYMENT-ARCHITECTURE.md` (Canonical 16-container architecture)
- `migration/PHASE-10-JENKINS-CICD-INTEGRATION.md` (Revision 10F CI/CD & transactional deployment)
- The actual OpenAutomate repository source code and configuration files

### Core Governance Invariants

1. **No Legacy Data Migration**: There is **NO requirement** to migrate legacy projects, test cases, object repositories, execution history, artifacts, database rows, or old application configuration. PostgreSQL is initialized cleanly from scratch using the canonical active Flyway chain (`V1`–`V8`).
2. **Scoped Cleanup Only — Zero Indiscriminate Host Wipe**: Disposable legacy OpenAutomate artifacts may be removed **only** after read-only inventory verification in Phase 11B and strict confirmation per target in Phase 11C. OS configuration, SSH access, host networking/DNS, Docker Engine/Compose, reusable TLS certificates, host monitoring, and unrelated workloads (including Jenkins if co-located or external) **must be preserved**.
3. **Protect New Persistent State**: Once the new development deployment initializes `/data/open-automate/` volumes, routine rollback **must never** run `docker compose down -v` or delete newly initialized database/project/artifact state.
4. **Source-Over-Docs Truth**: Wherever Phase 09 or Phase 10 documentation disagrees with repository source code or manifests, this document records the discrepancy and treats unimplemented items as **blockers** rather than assuming runtime readiness.

---

## 11A — Architecture and Documentation Reconciliation

> Full line-by-line comparisons are maintained in `migration/PHASE-11-RECONCILIATION-MATRIX.md` and `migration/PHASE-11-DOCUMENTATION-CORRECTION-REPORT.md`.

### 11A.1 Canonical Target Architecture Established from Phase 09, Phase 10 & Repo
- **Application Runtime**: Java 21 LTS (`pom.xml`: `<java.version>21</java.version>`), Spring Boot `4.1.2`, Control Plane packaged as repackaged executable `ROOT.war` (embedded Tomcat 11 via `spring-boot-maven-plugin`), Worker packaged as `openautomate-worker.jar` (`worker/pom.xml`, `WebApplicationType.NONE`), Frontend built statically by Vite (`frontend/dist/`).
- **Target Topology (Phase 09 §2, §6)**: 16 containers managed under Docker Compose project `-p openautomate` across **8 bridge networks** (`frontend-net`, `worker-egress-net`/`br-worker-egress`, `execution-net`, `datastore-net`, `telemetry-ingest-net`, `telemetry-storage-net`, `notification-net`, `management-net`) plus host-level `node_exporter` on `172.25.0.1:9100`:
  - Edge: `openautomate-nginx` (`nginx:1.27-alpine`)
  - Control Plane: `openautomate-control-plane`
  - Workers: `openautomate-worker-1`, `openautomate-worker-2`, `openautomate-worker-3` (`worker-node-01`..`03`)
  - Datastores & Messaging: `openautomate-postgres` (`postgres:18.3-alpine`), `openautomate-rabbitmq` (`rabbitmq:3.13-management-alpine`), `openautomate-redis-cache` (`redis:7.2-alpine`, `:6379`, `allkeys-lru`), `openautomate-redis-state` (`redis:7.2-alpine`, `:6380`, `noeviction` + AOF)
  - Observability: `openautomate-prometheus` (`v3.13.5`), `openautomate-grafana` (`11.3.0`), `openautomate-loki` (`3.2.0`), `openautomate-tempo` (`2.6.0`), `openautomate-alloy` (`v1.21.3`), `openautomate-alertmanager` (`v0.28.0`), `openautomate-postgres-exporter` (`v0.15.0`)
- **Target Deployment Flow (Phase 10)**: `Jenkinsfile` builds/scans immutable `@sha256` images -> `scripts/deployment/assemble_release_bundle.sh` generates `target/staging_bundle/` (`docker-compose.release.yml`, `release-manifest.json`, `checksums.sha256`, `frontend/`, `nginx/conf.d/`, deployment scripts) -> transferred to `/data/open-automate/staging/<RELEASE_ID>/` -> executed by detached `systemd-run --user` running `orchestrate_deploy.sh` + `verify_gates.py` + `crash_reconcile.sh`.
- **Canonical Flyway Chain**: Strictly **`V1` through `V8`** in `backend/src/main/resources/db/migration/` (`V1__init_openautomate_platform.sql` .. `V8__phase_08_audit_actor_classification_expansion.sql`), creating **40 tables** (`34` in V1 + `1` in V2 + `4` in V3 + `1` in V4) and `pgcrypto` extension. Legacy `V1`–`V16` reside archived in `backend/src/main/resources/db/migration_historical_v1_v16/`.
- **Frontend & Proxy Model**: Decoupled static `frontend/dist` deployed to `/data/open-automate/frontend/releases/<RELEASE_ID>/` with atomic relative symlink `/data/open-automate/frontend/current`, served directly by containerized `openautomate-nginx` (`docker/nginx/conf.d/default.conf`), which terminates TLS and proxies `/api/` and `/grafana/`.

### 11A.2 Pre-Execution Blockers — Remediated Locally (Audit Trail)
All P0 blockers and P1 integration defects identified in Revision 11A have been remediated in source/manifests and qualified locally on an 18-container Docker Compose stack (`docker/docker-compose.yml` + `docker/docker-compose.mac-dev.yml`); full details and remaining host-only items (`HostAgentClient` / `DEP-02-P09-02..04` and target AlmaLinux 10 cutover steps) are documented in `migration/P0-REMEDIATION-CONSOLIDATED-IMPLEMENTATION-REPORT.md` and `migration/P0-REMEDIATION-REMAINING-BLOCKERS.md`:

1. **`docker/docker-compose.yml` (`P0` -> Remediated)**: Canonical Compose manifest (`openautomate-control-plane`, `openautomate-worker-1..3`, `openautomate-nginx`, PostgreSQL 18.3, RabbitMQ, Redis Cache/State, Prometheus, Grafana, Loki, Tempo, Alloy, Alertmanager, Postgres Exporter, plus Redis Exporter / Docker socket proxy where configured) created and validated live with all 18 containers UP and healthy.
2. **Dockerfiles Upgraded to Java 21 & Non-Root UID `10001` (`P0` -> Remediated)**:
   - `docker/Dockerfile.control-plane` upgraded to JDK 21 (`ROOT.war`), removed Playwright and Node frontend embedding, runs as UID `10001`.
   - `docker/Dockerfile.worker` upgraded to JDK 21 + `mcr.microsoft.com/playwright/java:v1.49.0-noble` (matching `pom.xml`), `USER 10001:10001`, `dumb-init`, pre-extracted Node Playwright driver bundle (`/opt/openautomate/worker/playwright-driver`), and healthcheck support.
3. **Worker Heartbeat File (`P0` -> Remediated)**: Worker writes `/tmp/worker-heartbeat.alive` and `/tmp/worker-ready` and registers cleanly (`Chromium` + `WebKit` `ONLINE`; Firefox SWGL headless probe bounded by 10s launch timeout).
4. **PostgreSQL Bootstrap Script (`P0` -> Remediated)**: Added `docker/postgres/init/01-init-identities.sh` provisioning `openautomate_migrator`, `openautomate_app`, `openautomate_exporter` + PG 18 `/var/lib/postgresql` mount target, and added `V11__fix_serialize_dev_admin_mutations_security_definer.sql` (`V1`–`V11` active Flyway chain).
5. **`ROLE_DEV_ADMIN` Bootstrap Path (`P0` -> Remediated)**: `DevAdminBootstrapService` (via `StartupReadinessCoordinator`) provisions `openautomate_devadmin@cdac.in` and `ROLE_DEV_ADMIN` cleanly under `V11` `SECURITY DEFINER`, unblocking `/api/v1/admin/workers`, `/api/v1/admin/queues`, and `/grafana/` SSO.
6. **Nginx Config Fixes (`P1` -> Remediated)**: Fixed `$upstream_http_x_auth_user`, `/grafana/` sub-path `proxy_pass http://grafana_backend;`, security headers, `/actuator/prometheus` port isolation (`managementServerPort`), and non-root `/var/cache/nginx` tmpfs ownership (`uid=101,gid=101`).
7. **Worker Runtime & Env Bindings (`P1` -> Remediated)**: Aligned Compose `OPENAUTOMATE_WORKER_*` env bindings, `ExecutionDispatchService` assignment ID persistence before dispatch, `AssignmentRejectRequestDto` Jackson 3 compatibility, and `WorkerRegistryService` duplicate capability flush on CP restart.
8. **Observability Consolidation (`P1` -> Remediated)**: Unified Prometheus (`openautomate-postgres-exporter:v0.17.1` + `managementServerPort` actuator scrape), Loki, Tempo, Alloy (`/tmp/alloy` tmpfs), and Alertmanager webhook -> `infrastructure_incidents`; `openautomate-node-exporter` remains a host systemd dependency on AlmaLinux 10 (`172.25.0.1:9100`).
9. **CI Gate Build/Test Fixes (`P0` -> Remediated)**: Fixed frontend `TS6133` errors (`tsc` + 400 Vitest tests + `vite build` passing), cleaned up JDK 21 test concurrency/shutdown issues, and added `ProductionStartupSchedulerActivationIntegrationTest` verifying OpenJDK 21 virtual threads + scheduler/JpaQueryExecution stability.
10. **Host Agent Unimplemented (`DEP-02-P09-02..04`)**: `HostAgentClient.java` is an interface with zero implementations; no native `openautomate-host-agent` or `replay_journal.db` exists in repository.

---

## 11B — AlmaLinux Server Inventory (Strictly Read-Only)

**Rule**: Zero write, stop, delete, reload, or prune commands may be executed during Phase 11B. Capture all outputs into an immutable operator audit bundle on the workstation or `/tmp/openautomate-inventory-$(date +%Y%m%d%H%M).log` (outside `/data/open-automate/`).

### 11B.1 Operating System, Hardware & Security Baseline
```bash
echo "=== 11B.1 OS & HARDWARE INVENTORY ==="
hostnamectl
cat /etc/redhat-release
uname -r -m
nproc
lscpu | grep -E "Model name|CPU\(s\)|Thread|Core|Socket"
free -h
df -hT
lsblk -f
getenforce
sestatus
sysctl user.max_user_namespaces vm.overcommit_memory net.ipv4.ip_forward net.ipv6.conf.all.disable_ipv6
```
- **Decision Criteria**:
  - Must confirm AlmaLinux 10 (`x86_64`), SELinux `Enforcing` (do not disable), `user.max_user_namespaces > 0` for Chromium sandboxing, and sufficient RAM/CPU/NVMe capacity on the filesystem backing `/data/open-automate/` (see §11J.4 Sizing).

### 11B.2 Host Services & Legacy Process Inventory
```bash
echo "=== 11B.2 SYSTEMD & HOST SERVICES ==="
systemctl list-unit-files --type=service --state=enabled
systemctl list-units --type=service --state=running
for svc in nginx tomcat tomcat10 postgresql postgresql-18 postgresql-16 redis rabbitmq-server jenkins docker node_exporter; do
  echo "--- Service: $svc ---"
  systemctl status "$svc" --no-pager 2>/dev/null || echo "NOT_INSTALLED_OR_INACTIVE"
done
systemctl list-units 'openautomate*' --all --no-pager
systemctl --user list-units 'openautomate*' --all --no-pager 2>/dev/null || true
ls -la /etc/systemd/system/*openautomate* /etc/systemd/system/*tomcat* /etc/nginx/conf.d/ 2>/dev/null || true
ls -la /var/lib/tomcat*/webapps/ /opt/tomcat*/webapps/ /opt/open* /data/ 2>/dev/null || true
ps aux | grep -E "java|tomcat|nginx|postgres|redis|rabbit|jenkins|playwright|chromium|node_exporter" | grep -v grep
```
- **Decision Criteria**:
  - Distinguish **host-managed legacy OpenAutomate services** (e.g., `tomcat` hosting `ROOT.war`, legacy `/etc/nginx/conf.d/*` proxying OpenAutomate, host `postgresql*`, `redis`, `rabbitmq-server`) from **unrelated system/institutional services** (SSH, `firewalld`, `chronyd`, `docker`, unrelated host workloads).
  - Verify whether `node_exporter` is already installed on the host and which user/flags/textfile directory (`/var/lib/node_exporter/textfile_collector`) it uses.

### 11B.3 Docker Engine, Containers, Images, Networks & Volumes Inventory
```bash
echo "=== 11B.3 DOCKER INVENTORY ==="
docker version
docker compose version
docker info | grep -E "Server Version|Storage Driver|Cgroup|Security Options|Docker Root Dir"
docker ps -a --format "table {{.ID}}\t{{.Names}}\t{{.Image}}\t{{.Status}}\t{{.Ports}}"
docker inspect --format '{{.Name}} | Restart={{.HostConfig.RestartPolicy.Name}} | Project={{index .Config.Labels "com.docker.compose.project"}} | WorkingDir={{index .Config.Labels "com.docker.compose.project.working_dir"}}' $(docker ps -aq) 2>/dev/null || true
docker images --format "table {{.Repository}}\t{{.Tag}}\t{{.ID}}\t{{.Size}}\t{{.CreatedAt}}"
docker network ls
docker volume ls
docker compose ls -a
```
- **Decision Criteria**:
  - Identify each container's Compose project label (`com.docker.compose.project`), working directory, image, bind mounts, and restart policy (`unless-stopped`/`always` containers must not auto-respawn unintentionally during cleanup).
  - Tag containers, volumes, and networks strictly into OpenAutomate-owned legacy items vs unrelated containers (including Jenkins or non-OpenAutomate tools). **Any ambiguous container/volume is flagged `MANUAL REVIEW REQUIRED`.**

### 11B.4 Networking, Firewall, DNS & TLS Certificates
```bash
echo "=== 11B.4 NETWORKING, FIREWALL, DNS & TLS ==="
ss -tulpn
firewall-cmd --list-all-zones
nft list ruleset | head -n 120
iptables -S DOCKER-USER 2>/dev/null || true
cat /etc/resolv.conf
grep -E "egov-oam" /etc/hosts 2>/dev/null || true
find /etc/nginx /etc/pki /etc/letsencrypt /data -maxdepth 4 \( -name "*.crt" -o -name "*.pem" -o -name "*.key" \) 2>/dev/null
# For each discovered certificate file (read-only expiry & SAN check; NEVER dump private keys):
# openssl x509 -in <CERT_PATH> -noout -subject -issuer -dates -ext subjectAltName
```
- **Decision Criteria**:
  - Confirm nothing unrelated occupies ports `80` and `443` once legacy host Nginx / Tomcat are inventoried.
  - Identify existing institutional TLS certificates (`server.crt`, `server.key`, `ca.crt`) and verify non-expired validity dates and `egov-oam.pune.cdac.in` SAN coverage so valid certificates are preserved for reuse under `/data/open-automate/nginx/certs/`.

### 11B.5 Jenkins Location, Ownership & Role Inspection
**Do NOT assume Jenkins is absent, local, or obsolete.** Determine all four facts explicitly:
```bash
echo "=== 11B.5 JENKINS DISCOVERY ==="
# 1. Host package / systemd / process check
rpm -qa | grep -i jenkins || true
systemctl status jenkins --no-pager 2>/dev/null || true
ls -ld /var/lib/jenkins /etc/sysconfig/jenkins 2>/dev/null || true
# 2. Containerized Jenkins controller or agent check
docker ps -a --format '{{.Names}}\t{{.Image}}\t{{.Ports}}' | grep -iE "jenkins|jnlp|agent" || true
# 3. Deployer SSH/agent user check (is this VM a Jenkins build agent, external SSH target, or controller?)
id deployer 2>/dev/null || true
grep -rn "jenkins" /home/*/.ssh/authorized_keys /etc/ssh/ 2>/dev/null || true
ss -tulpn | grep -E ":8080|:50000|:8443" || true
```
- **Decision Matrix**:
  - **External Jenkins Controller** (matches Phase 10 `Jenkinsfile`: external controller SSHes into `deployer@egov-oam.pune.cdac.in` to stage and run `systemd-run --user`): No Jenkins service/container will appear on the VM except `deployer` SSH authorized key & registry login if any. Preserve `deployer` account and SSH trust.
  - **Containerized Jenkins / Agent on VM**: Container name/image contains `jenkins`; inspect Compose project and volumes (`/var/jenkins_home` or named volume). **MUST PRESERVE** unless separate architecture change explicitly replaces it.
  - **Host-Installed Jenkins (`jenkins.service`)**: Running via RPM/systemd on `:8080` or custom port. Note port conflict risk if Jenkins uses `:8080` directly on host vs container bridge (`openautomate-nginx` binds `:80/:443`; CP `:8080` stays internal in Phase 09, reducing conflict, unless old Tomcat/Jenkins share host `:8080`). **MUST PRESERVE** institutional CI/CD data, credentials, and SSH keys.

---

## 11C — Controlled Legacy Infrastructure Cleanup

Cleanup executes **only after** Phase 11B inventory sign-off.

### 11C.1 Resource Ownership Classification Taxonomy
Every inventoried VM resource **must** be assigned one classification before any command runs:
1. **`Safe to remove`**: Explicitly confirmed obsolete legacy OpenAutomate artifacts with zero external dependents (e.g., stopped `tomcat` OpenAutomate `ROOT.war`, legacy host Nginx OpenAutomate vhost after backup, legacy OpenAutomate containers/volumes/networks from pre-Phase-09 deployments).
2. **`Safe to remove after ownership verification`**: Resources that appear OpenAutomate-related (`postgresql-18`/`postgresql-16` host DB clusters named `openautomate`, `redis`/`rabbitmq-server` host data dirs, dangling `openautomate*` images, old `/opt/open*` or `/data/open-automate` remnants) where operator must first verify no other service or team shares that daemon or volume. If unclear -> **`MANUAL REVIEW REQUIRED`**.
3. **`Must preserve`**: AlmaLinux 10 OS, `/etc/ssh/sshd_config` & `authorized_keys`, NetworkManager/DNS (`/etc/resolv.conf`, `/etc/hosts`), `docker.service` & `docker-compose-plugin`, `firewalld`, valid institutional TLS certs/CAs (`*.crt`, `*.key`), Jenkins infrastructure (host, container, agent, credentials, SSH keys), host `node_exporter` (if retained for Phase 09/07), unrelated containers/volumes/networks/services.
4. **`Requires administrator approval`**: Dropping host PostgreSQL clusters/packages, stopping shared host Redis/RabbitMQ daemons, removing an entire pre-existing `/data/open-automate/` directory if any valid certs or unrelated subdirectories exist inside it.

### 11C.2 Strictly Prohibited Commands
The following are **BANNED** during Phase 11 cleanup:
- `docker system prune -a --volumes`
- `docker volume prune` (unrestricted) / `docker network prune` (unrestricted) / `docker image prune -a`
- `rm -rf /data/*`, `rm -rf /etc/nginx`, `rm -rf /var/lib/*`
- Blanket removal of Jenkins containers, `jenkins.service`, `/var/lib/jenkins`, or `~/.ssh`
- Blanket `systemctl disable` / deletion of non-OpenAutomate systemd units
- Removing `docker-ce`, `docker-compose-plugin`, `openssh-server`, or disabling SELinux

### 11C.3 Five-Step Safeguarded Cleanup Procedures

#### Target 1: Legacy Tomcat 10 Service & `ROOT.war` Deployment
- **Classification**: `Safe to remove` (after confirming Tomcat serves only legacy OpenAutomate).
1. **Inspection command**:
   ```bash
   systemctl status tomcat --no-pager; ls -la /var/lib/tomcat*/webapps/ /opt/tomcat*/webapps/ 2>/dev/null; ss -tulpn | grep java
   ```
2. **Clearly defined target**: Host systemd unit `tomcat.service` (or `tomcat10.service`) and legacy `ROOT.war` / unpacked `ROOT/` under verified Tomcat webapps directory.
3. **Confirmation condition**: Tomcat process cmdline/config confirms it serves OpenAutomate `ROOT.war` only (and NOT Jenkins or an unrelated institutional WAR).
4. **Exact cleanup command**:
   ```bash
   systemctl stop tomcat
   systemctl disable tomcat
   # Archive manifest metadata if desired, then remove ONLY the confirmed OpenAutomate WAR/exploded dir:
   rm -rf /opt/tomcat/webapps/ROOT /opt/tomcat/webapps/ROOT.war
   pkill -u tomcat -f "catalina" || true
   ```
   *(Adjust path strictly to the directory observed in step 1; never wildcard `webapps/*` if other apps exist.)*
5. **Post-cleanup verification command**:
   ```bash
   systemctl is-active tomcat || true; ss -tulpn | grep 8080 || echo "Port 8080 clear"
   ```

#### Target 2: Legacy Host-Level Nginx Application Configuration
- **Classification**: `Safe to remove after ownership verification` (containerized `openautomate-nginx` requires exclusive binding of host ports `80` and `443`).
1. **Inspection command**:
   ```bash
   systemctl status nginx --no-pager; nginx -T 2>/dev/null | grep -E "server_name|proxy_pass|listen|ssl_certificate"; ls -la /etc/nginx/conf.d/
   ```
2. **Clearly defined target**: OpenAutomate vhost file `/etc/nginx/conf.d/<openautomate>.conf` and host `nginx.service` **if** no unrelated vhost uses host Nginx.
3. **Confirmation condition**: `nginx -T` confirms no unrelated institutional domains/locations remain on host Nginx; TLS cert/key paths (`ssl_certificate*`) are noted and copied/preserved safely BEFORE disabling host Nginx. If unrelated sites also share host Nginx -> **`Requires administrator approval`** (cannot coexist on `80/443` with containerized Nginx).
4. **Exact cleanup command**:
   ```bash
   mkdir -p /root/openautomate-legacy-nginx-backup
   cp -a /etc/nginx/nginx.conf /etc/nginx/conf.d /root/openautomate-legacy-nginx-backup/
   rm -f /etc/nginx/conf.d/openautomate*.conf
   systemctl stop nginx
   systemctl disable nginx
   ```
5. **Post-cleanup verification command**:
   ```bash
   systemctl is-active nginx || true; ss -tulpn | grep -E ":(80|443)\s" || echo "Ports 80/443 free"
   ```

#### Target 3: Obsolete OpenAutomate Systemd Services
- **Classification**: `Safe to remove after ownership verification`.
1. **Inspection command**:
   ```bash
   systemctl list-unit-files 'openautomate*' --no-pager
   systemctl cat openautomate-storage.service openautomate-crash-reconcile.service 2>/dev/null || true
   ```
2. **Clearly defined target**: Specific legacy `openautomate*.service` units confirmed obsolete by step 1 (do NOT delete Phase 10 `openautomate-crash-reconcile.service` if actively intended for deployment, and never delete `openautomate-observability.service` unless migrating from standalone Phase 07 to unified Phase 09 Compose).
3. **Confirmation condition**: `systemctl cat` confirms unit belongs solely to legacy OpenAutomate setup.
4. **Exact cleanup command**:
   ```bash
   systemctl stop <CONFIRMED_LEGACY_UNIT>.service
   systemctl disable <CONFIRMED_LEGACY_UNIT>.service
   rm -f /etc/systemd/system/<CONFIRMED_LEGACY_UNIT>.service
   systemctl daemon-reload
   ```
5. **Post-cleanup verification command**:
   ```bash
   systemctl list-units 'openautomate*' --all --no-pager
   ```

#### Target 4: Legacy OpenAutomate Containers, Networks & Volumes
- **Classification**: `Safe to remove after ownership verification`.
1. **Inspection command**:
   ```bash
   docker ps -a --filter "label=com.docker.compose.project=open-automate" --filter "label=com.docker.compose.project=openautomate" --format "{{.ID}} {{.Names}} {{.Image}}"
   docker network ls --filter "name=openautomate" --filter "name=telemetry-net"
   docker volume ls --filter "name=openautomate" --filter "name=open-automate"
   ```
2. **Clearly defined target**: Exact container IDs/names, Compose networks (`openautomate-net`, `openautomate_*`, `backend-net` if exclusive), and old application Docker volumes verified in step 1 NOT to belong to Jenkins or unrelated stacks.
3. **Confirmation condition**: Every named container, volume, and network in the removal list has zero non-OpenAutomate containers attached (`docker network inspect` / `docker ps -a --filter volume=<vol>`).
4. **Exact cleanup command**:
   ```bash
   # Use targeted Compose teardown where compose project dir exists, or explicit verified IDs/names:
   docker compose -p <LEGACY_PROJECT_NAME> down --remove-orphans
   docker rm -f <EXPLICIT_LEGACY_CONTAINER_NAMES> 2>/dev/null || true
   docker volume rm <EXPLICIT_VERIFIED_LEGACY_VOLUMES> 2>/dev/null || true
   docker network rm <EXPLICIT_VERIFIED_LEGACY_NETWORKS> 2>/dev/null || true
   ```
5. **Post-cleanup verification command**:
   ```bash
   docker ps -a; docker volume ls; docker network ls
   ```

#### Target 5: Disposable Legacy Application Databases & Host Postgres / Redis / RabbitMQ State
- **Classification**: `Requires administrator approval`.
1. **Inspection command**:
   ```bash
   systemctl status postgresql* redis* rabbitmq-server --no-pager 2>/dev/null || true
   # If host PostgreSQL is running: list databases cleanly
   sudo -u postgres psql -c "\l" 2>/dev/null || true
   ls -la /data/open-automate/ 2>/dev/null || true
   ```
2. **Clearly defined target**: Host `openautomate` database (and/or legacy `/data/open-automate/{postgres,rabbitmq,redis-state,projects,artifacts,observability}` directories).
3. **Confirmation condition**: Database inspection confirms ONLY OpenAutomate tables exist; valid TLS certs under `/data/open-automate/nginx/certs/` (if any) are copied safely aside first; administrator explicitly approves dropping disposable dev state. If any non-OpenAutomate DB exists on host PostgreSQL, drop ONLY the `openautomate` database rather than stopping PostgreSQL (`MANUAL REVIEW REQUIRED`).
4. **Exact cleanup command**:
   ```bash
   # Preserve any valid reusable certs first:
   # cp -a /data/open-automate/nginx/certs /root/openautomate-preserved-certs/
   # If host Postgres is dedicated solely to legacy OpenAutomate:
   systemctl stop postgresql-18 2>/dev/null || systemctl stop postgresql 2>/dev/null || true
   systemctl disable postgresql-18 2>/dev/null || systemctl disable postgresql 2>/dev/null || true
   # For legacy data directories explicitly targeted (after preserving certs):
   rm -rf /data/open-automate/{postgres,rabbitmq,redis-cache,redis-state,projects,artifacts,observability,prometheus,grafana,loki,tempo,alloy,alertmanager,frontend,staging,releases,transactions,bin}
   ```
5. **Post-cleanup verification command**:
   ```bash
   ls -la /data/open-automate/ 2>/dev/null || echo "Clean target root"; ss -tulpn | grep -E ":(5432|5672|6379|6380)\s" || echo "Datastore ports clear"
   ```

#### Target 6: Old Application Images & Obsolete Temp Playwright Processes
- **Classification**: `Safe to remove after ownership verification`.
1. **Inspection command**: `docker images | grep -E "openautomate|open-automate"`; `pgrep -af "playwright|chromium|firefox|webkit" || true`
2. **Clearly defined target**: Explicitly versioned legacy `openautomate/*` image IDs no longer referenced by running containers or Phase 10 `current_release.json`; lingering host-level unmanaged browser PIDs from legacy Tomcat runs.
3. **Confirmation condition**: Confirmed zero running containers reference those image IDs and PIDs do not belong to an unrelated service.
4. **Exact cleanup command**: `docker image rm <EXPLICIT_IMAGE_IDS>` and targeted `kill -TERM <PIDS>`.
5. **Post-cleanup verification command**: `docker images | grep -E "openautomate|open-automate" || true`

---

## 11D — Host Preparation

### 11D.1 Target Host Directory Tree (`/data/open-automate/`)
This hierarchy reconciles **Phase 09 §5 & §6**, **Phase 10 `orchestrate_deploy.sh` / `crash_reconcile.sh`**, and **repository observability configs**:

```text
/data/open-automate/                                  (0750 deployer:deployer or root:root per SSH policy)
├── .env.production                                   (0600 root:root)       # Runtime secrets (NEVER committed)
├── current_release.json                              (0640 deployer:deployer)# Managed by orchestrate_deploy.sh
├── bin/                                              (0750 deployer:deployer)# Installed crash_reconcile.sh
├── secrets/                                          (0700 deployer:deployer)# e.g. reconcile-devadmin.token (0600)
├── audit/                                            (0750 deployer:deployer)# Emergency lockout override audit JSONs
├── logs/                                             (0750 deployer:deployer)# Orchestrator/reconciler logs
├── releases/                                         (0750 deployer:deployer)# Committed release manifests & compose files
├── staging/                                          (0750 deployer:deployer)# Incoming Jenkins Stage 9 bundles
├── transactions/                                     (0750 deployer:deployer)# tx-release-*.json transactional state
├── backups/                                          (0750 root:root)       # New dev-environment pg_dump/manual backups
├── postgres/
│   ├── data/                                         (0700 70:70)           # postgres:18.3-alpine (or Docker named volume)
│   └── init/                                         (0750 root:root)       # 01-init-identities.sh (BLOCKER: must author)
├── rabbitmq/
│   └── data/                                         (0700 999:999)         # Mnesia / Raft quorum WAL
├── redis-cache/
│   └── redis.conf                                    (0640 root:999)        # docker/redis-cache.conf + requirepass
├── redis-state/
│   ├── redis.conf                                    (0640 root:999)        # docker/redis-state.conf + requirepass
│   └── data/                                         (0700 999:999)         # Multi-part AOF appendonlydir/
├── projects/                                         (0750 10001:10001)     # JGit repos shared with Control Plane
├── artifacts/                                        (0750 10001:10001)     # Traces, screenshots, dlq/*.enc
├── frontend/
│   ├── releases/                                     (0755 deployer:deployer)# Static bundles extracted by Phase 10
│   └── current -> releases/<RELEASE_ID>              (relative symlink; mounted via parent /data/open-automate/frontend)
├── nginx/
│   ├── conf.d/
│   │   ├── releases/                                 (0755 deployer:deployer)# Versioned Nginx conf.d releases
│   │   └── default.conf -> releases/<RELEASE_ID>/default.conf
│   └── certs/                                        (0750 root:101; private keys 0440 root:101 or 0400 root:root if root reads/master drops)
│       ├── server.crt
│       ├── server.key
│       └── ca.crt                                    # Required by Phase 10 verify_gates.py --ca-cert
├── prometheus/
│   ├── prometheus.yml                                (0644 root:root)       # + recording_rules.yml & alert_rules.yml mounts
│   └── tsdb/                                         (0750 65534:65534)
├── alertmanager/
│   ├── alertmanager.yml                              (0644 root:root)       # + secrets/webhook_token
│   └── data/                                         (0750 65534:65534)
├── grafana/
│   ├── provisioning/                                 (0755 root:root)       # datasources + dashboards (14 JSONs)
│   └── data/                                         (0750 472:472)
├── loki/
│   ├── loki-config.yml                               (0644 root:root)       # NOTE: reconcile paths with Phase 09 §6 vs observability/
│   └── chunks/                                       (0750 10001:10001)
├── tempo/
│   ├── tempo.yml                                     (0644 root:root)       # NOTE: repo file is tempo-config.yml!
│   └── wal/                                          (0750 10001:10001)
└── alloy/
    └── config.alloy                                  (0644 root:root)
```
And on host outside `/data/open-automate/`:
- `/var/lib/node_exporter/textfile_collector/` (`0755`, owned by host `node_exporter` publisher / `root`, atomic writes by `deployment/observability/inventory/publish-host-inventory.sh`)
- `/etc/openautomate/inventory.json` (sourced from `deployment/observability/inventory/inventory.json.example`)

> **Important Directory/Volume Discrepancies Observed**:
> 1. Phase 09 §6 defines **named Docker local volumes** (`postgres-data`, `rabbitmq-data`, `redis-state-data`, `projects-data`, `artifacts-data`, `prometheus-data`, `grafana-data`, `loki-data`, `tempo-data`, `alertmanager-data`) rather than direct `/data/open-automate/<service>/data` bind mounts, except Phase 09 §5 lists host directories under `/data/open-automate/`. Final `docker/docker-compose.yml` must consistently pick either named volumes or explicit host bind paths (`:Z`/`:z`) so backup and capacity assumptions match.
> 2. Nginx runs as `user: "101:101"` in Phase 09 §6; therefore `/data/open-automate/nginx/certs/server.key` with mode `0400 root:root` would fail to open inside a non-root `101:101` worker/master Nginx process unless Nginx starts master as root or key is readable by GID `101` (`0440 root:101`).

### 11D.2 SELinux Governance (`Enforcing`)
- Maintain SELinux `Enforcing` (`getenforce` -> `Enforcing`).
- Apply `:Z` (private unshared container label) to single-container data/config mounts (`postgres/data:rw,Z`, `rabbitmq/data:rw,Z`, `redis-state/data:rw,Z`, `redis-cache/redis.conf:ro,Z`, `prometheus/tsdb:rw,Z`, `grafana/data:rw,Z`, `loki/chunks:rw,Z`, `tempo/wal:rw,Z`, `alertmanager/data:rw,Z`, `alloy/config.alloy:ro,Z`).
- Apply `:z` (shared label) to multi-container or host-plus-container shared directories (`nginx/conf.d:ro,z`, `nginx/certs:ro,z`, `frontend:ro,z`, `projects:rw,z`, `artifacts:rw,z`).
- Run `restorecon -Rv /data/open-automate/` prior to launching containers.

### 11D.3 Environment Configuration & Secret Management
- Store host runtime secrets exclusively in `/data/open-automate/.env.production` (`0600`, never committed to Git). Required variables (placeholders only — never commit real values):
  - Database: `POSTGRES_DB_ADMIN_USER`, `POSTGRES_DB_ADMIN_PASSWORD`, `POSTGRES_MIGRATOR_PASSWORD`, `POSTGRES_APP_PASSWORD`, `POSTGRES_EXPORTER_PASSWORD`
  - RabbitMQ: `RABBITMQ_ADMIN_USER`, `RABBITMQ_ADMIN_PASSWORD`, `RABBITMQ_APP_USER`, `RABBITMQ_APP_PASSWORD`, `RABBITMQ_WORKER_01_PASSWORD`, `RABBITMQ_WORKER_02_PASSWORD`, `RABBITMQ_WORKER_03_PASSWORD`
  - Redis: `REDIS_CACHE_PASSWORD`, `REDIS_STATE_PASSWORD` (must also match `requirepass` inside `/data/open-automate/redis-{cache,state}/redis.conf`)
  - Security & Bootstrap: `OPENAUTOMATE_DLQ_ENCRYPTION_KEY` (256-bit hex/base64), `OPENAUTOMATE_DLQ_LEGACY_ENCRYPTION_KEY`, `ALERTMANAGER_WEBHOOK_SECRET`, `OPENAUTOMATE_GRID_BOOTSTRAP_TOKEN` (`owk_boot_...`), `OPENAUTOMATE_INITIAL_ADMIN_EMAIL`, `OPENAUTOMATE_INITIAL_ADMIN_PASSWORD`, `GRAFANA_ADMIN_PASSWORD`
- Redis passwords must NOT be passed on CLI `--requirepass`; inject into mode `0640 root:999` `redis.conf` files and use `REDISCLI_AUTH` inside Compose healthchecks (Phase 09 §8.4, §14 #19).
- Phase 10 ephemeral deployer tokens live strictly in volatile tmpfs `/run/user/<deployer_uid>/deploy-<TX_ID>.token` (`0600`) and are deleted by `Jenkinsfile` `post` / `orchestrate_deploy.sh` EXIT trap; persistent post-reboot reconciler tokens reside at `/data/open-automate/secrets/reconcile-devadmin.token` (`0600`).

### 11D.4 Docker Networks, Host Firewall & Kernel Requirements
- **8 Docker Bridge Networks** (created via canonical Compose manifest once `docker/docker-compose.yml` exists):
  - `frontend-net` (`172.20.0.0/24`, `internal: false`)
  - `worker-egress-net` (`172.21.0.0/24`, bridge `br-wrk-egress` [13 chars <= Linux 15-char `IFNAMSIZ`], `enable_ipv6: false`, `internal: false`)
  - `execution-net` (`172.22.0.0/24`, `internal: true`)
  - `datastore-net` (`172.23.0.0/24`, `internal: true`)
  - `telemetry-ingest-net` (`172.24.0.0/24`, `internal: true`)
  - `telemetry-storage-net` (`172.25.0.0/24`, `internal: true`)
  - `notification-net` (`172.26.0.0/28`, `internal: true`)
  - `management-net` (`172.27.0.0/28`, `internal: true`)
- **Firewall Rules**:
  - Public ingress allowed strictly on TCP `80` and `443` (`openautomate-nginx`).
  - Telemetry zone (`openautomate-telemetry`, Phase 09 §10.2) permits source `172.25.0.10/32` (`openautomate-prometheus`) -> host `172.25.0.1:9100` (`node_exporter`).
  - `DOCKER-USER` rules on bridge `br-worker-egress` drop RFC 1918 (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`), loopback (`127.0.0.0/8`), CGNAT (`100.64.0.0/10`), cloud metadata (`169.254.0.0/16`), raw forward TCP/UDP port `53` (forcing DNS via Docker resolver `127.0.0.11`), and all IPv6 forwarding (`Phase 09 §4.2`).
- **Kernel Requirement**: Verify `sysctl user.max_user_namespaces` > 0 before starting workers so Chromium user-namespace sandboxing works without `--no-sandbox`.

---

## 11E — Docker Compose Deployment

### 11E.1 Consuming the Phase 10 CI/CD Release Workflow
Phase 11 **must not duplicate Phase 10 build logic**; it consumes the Phase 10 pipeline once blockers in §11A.2 are fixed:

1. **Bundle Creation & Arrival**:
   - `Jenkinsfile` Stages 1–8 validate toolchains (`OpenJDK-21`, `Maven-3.9.9`, `Node-20.x`, `trivy`, `promtool`, `alloy`), run static analysis/tests/scans, build `control-plane` and `worker` images, push to `registry.cdac.in/openautomate/*`, capture immutable `@sha256` digests in `build.digests`, and run `scripts/deployment/assemble_release_bundle.sh <RELEASE_ID> <IMAGE_TAG>`.
   - `assemble_release_bundle.sh` validates `frontend/dist`, validates `docker/nginx/conf.d/*.conf` (security headers + brace balance), enforces internal symlink containment, generates SHA-256 `checksums.sha256` & `release-manifest.json`, rewrites service image lines in `docker/docker-compose.yml` to immutable `@sha256` digests producing `target/staging_bundle/docker-compose.release.yml`, and packages `orchestrate_deploy.sh`, `verify_gates.py`, and `crash_reconcile.sh` (`PHASE10_CONTRACT_VERSION="10F.2"`).
   - Stage 9 transfers `target/staging_bundle/*` via SCP over verified `SSH_KNOWN_HOSTS` to `/data/open-automate/staging/<RELEASE_ID>/`.
2. **Compose Placement, Env Injection & Execution**:
   - Stage 10 invokes detached `systemd-run --user --unit=openautomate-deploy-<RELEASE_ID> ... orchestrate_deploy.sh <RELEASE_ID>`.
   - Under exclusive `.deploy.lock` (`flock`) and clean `MAINTENANCE_LOCKOUT` preflight, `orchestrate_deploy.sh` promotes the staged files into `/data/open-automate/releases/<RELEASE_ID>/` (preserving `docker-compose.release.yml`), deploys versioned `frontend/releases/<RELEASE_ID>/` and `nginx/conf.d/releases/<RELEASE_ID>/`, and invokes:
     ```bash
     docker compose -p openautomate -f /data/open-automate/releases/<RELEASE_ID>/docker-compose.release.yml up -d --no-deps ...
     ```
     *Note on Base Backing Services*: On a **clean initial deployment**, backing datastores (`openautomate-postgres`, `openautomate-rabbitmq`, `openautomate-redis-cache`, `openautomate-redis-state`) and observability services (`openautomate-prometheus`, `openautomate-grafana`, `openautomate-loki`, `openautomate-tempo`, `openautomate-alloy`, `openautomate-alertmanager`, `openautomate-postgres-exporter`) must be started and healthy **before** `orchestrate_deploy.sh` runs `--no-deps` on `openautomate-control-plane`, `openautomate-worker-1..3`, and `openautomate-nginx` (or included in an initial Compose bootstrap bring-up order per Phase 09 §13.2 Steps 7–12). Ensure `.env.production` is passed cleanly (`--env-file /data/open-automate/.env.production` or symlink `.env`).
3. **Startup Dependency Ordering & Readiness**:
   - Tier 1 (Datastores): `openautomate-postgres` (`pg_isready`), `openautomate-rabbitmq` (`rabbitmq-diagnostics ping`), `openautomate-redis-cache` & `openautomate-redis-state` (`REDISCLI_AUTH=... redis-cli ping`).
   - Tier 2 (Control Plane): Starts after Tier 1 healthy; applies Flyway `V1`–`V8`; Phase 09 healthcheck polls `http://172.27.0.3:8081/actuator/health/readiness`.
   - Tier 3 (Workers + Observability): `openautomate-worker-1..3` register as `worker-node-01..03` (verified by `verify_gates.py` Gate 3); Observability containers start and become healthy.
   - Tier 4 (Edge Nginx): Starts after Control Plane & Grafana healthy; `/healthz` returns `200 ok`.
4. **Acceptance Gates & Failed Startup Handling**:
   - `verify_gates.py` runs 5 gates: (1) Control Plane readiness HTTPS/TLS, (2) Prometheus 5 core scrape jobs (`openautomate-control-plane`, `openautomate-rabbitmq`, `openautomate-postgres-exporter`, `openautomate-alloy`, `openautomate-node-exporter`), (3) Worker Grid (`worker-node-01..03` online, unique canonical lowercase UUID incarnation, heartbeat <= 60s), (4) Loki release log presence, (5) Tempo trace presence.
   - Any failure prior to commit triggers automatic rollback inside `orchestrate_deploy.sh`; fatal unverified rollback or crash during critical section engages `MAINTENANCE_LOCKOUT` and transitions to `ROLLBACK_FAILED` / `RECOVERY_REQUIRED` for `crash_reconcile.sh`.

### 11E.2 Containerized Nginx Ingress Specification (`docker/nginx/conf.d/default.conf`)
- **Non-Conflict Mandate**: Host `nginx.service` **must be stopped and disabled** (§11C Target 2) before `openautomate-nginx` binds host `0.0.0.0:80` and `0.0.0.0:443`. Two Nginx instances cannot bind `80`/`443` simultaneously.
- **Ports & TLS**: Container binds `80` and `443 ssl` (`server_name egov-oam.pune.cdac.in`) using `/etc/nginx/certs/server.crt` and `/etc/nginx/certs/server.key` (protocols `TLSv1.2 TLSv1.3`), plus HSTS and security headers (`X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`). `ca.crt` must also exist in `/data/open-automate/nginx/certs/ca.crt` for `verify_gates.py`.
- **Frontend & SPA Routing**: `root /var/www/frontend/current;` mounts parent `/data/open-automate/frontend:/var/www/frontend:ro,z`; `location /` and `location /admin` resolve `try_files $uri $uri/ /index.html;` dynamically across symlink switches.
- **Backend API & WebSocket Routing**: `location /api/` proxies to `http://openautomate-control-plane:8080` (`HTTP/1.1`), forwarding `Host`, `X-Real-IP`, `X-Forwarded-For`, `X-Forwarded-Proto`, plus WebSocket `Upgrade` & `Connection "upgrade"`, `client_max_body_size 100M`, `300s` read/send timeouts.
- **Security & Known Config Caveats**:
  - `location = /api/v1/incidents/webhook` returns `403` externally (Alertmanager posts directly over internal `notification-net`).
  - **CAVEAT 1 (Header Mismatch Bug)**: `location /grafana/` uses `auth_request /api/v1/auth/verify-dev-admin;` and reads `$upstream_http_x_dev_admin_user`, but `AuthController.java` returns `X-Auth-User` -> **must be corrected to `$upstream_http_x_auth_user` in `docker/nginx/conf.d/default.conf` (and Phase 09 §9.1) before Grafana SSO proxy works**.
  - **CAVEAT 2 (Management Exposure)**: `docker/nginx/conf.d/default.conf` currently exposes `location /actuator/` over TLS `443` so `verify_gates.py` Gate 1 can query `/actuator/health/readiness`, contradicting Phase 09 §4.3 isolation. Decide and document exact scope before execution.
- **Validation Commands** (post-deployment):
  ```bash
  docker compose -p openautomate -f <ACTIVE_RELEASE_COMPOSE> exec openautomate-nginx nginx -t
  curl -sf http://127.0.0.1:80/healthz   # Expected: "ok"
  curl --cacert /data/open-automate/nginx/certs/ca.crt -sf https://egov-oam.pune.cdac.in/
  ```

---

## 11F — Fresh Database Initialization

### 11F.1 Database & Role Bootstrap Prerequisites
- PostgreSQL `18.3-alpine` starts against an **empty** PGDATA volume (`/data/open-automate/postgres/data` or empty `postgres-data`). No `pg_restore` from legacy host PostgreSQL is performed.
- Database created via container env: `POSTGRES_DB=openautomate`.
- **Pre-Flyway Role Script Required (BLOCKER)**: Author `/data/open-automate/postgres/init/01-init-identities.sh` (`0750 root:root`, idempotent, safe `psql -v ON_ERROR_STOP=1` variable escaping `:'var'`) to create before Flyway runs:
  - `openautomate_migrator` (schema/DDL owner running Flyway via `SPRING_FLYWAY_USER`)
  - `openautomate_app` (DML-only login role used by `SPRING_DATASOURCE_USERNAME`)
  - `openautomate_exporter` (`pg_monitor` role for `openautomate-postgres-exporter`)
  - Pre-grant or align ownership with `V1` roles (`openautomate_admin`, `openautomate_recovery`, `openautomate_app` created inside `V1 DO $$ ... $$` block; note `openautomate_app` NOLOGIN vs LOGIN must be reconciled in `01-init-identities.sh`!).
- **Runtime Env Override Required**: `application-prod.properties` defaults to `openautomate_prod` DB and `openautomate` user; Compose **must** inject `SPRING_DATASOURCE_URL=jdbc:postgresql://openautomate-postgres:5432/openautomate`, `SPRING_DATASOURCE_USERNAME=openautomate_app`, `SPRING_FLYWAY_URL`, and `SPRING_FLYWAY_USER=openautomate_migrator`.

### 11F.2 Complete Canonical Flyway Migration Chain (`V1`–`V8`)
Inspected directly from `backend/src/main/resources/db/migration/`:
- **First Version**: `V1` (`V1__init_openautomate_platform.sql`)
- **Last Version**: `V8` (`V8__phase_08_audit_actor_classification_expansion.sql`)
- **Repeatable Migrations (`R__*`)**: **None** (`0` files).
- **Ordered Execution Chain**:
  1. `V1__init_openautomate_platform.sql`: Extension `pgcrypto`; roles `openautomate_admin`, `openautomate_app`, `openautomate_recovery`; schema `openautomate_system`; **34 tables**; `DEV_ADMIN` serialization triggers & `emergency_transfer_dev_admin` procedure; immutable `security_audit_events` & `dlq_archive_records` triggers; quota allocation/release functions; least-privilege `REVOKE UPDATE, DELETE` on `platform_bootstrap_state`, `security_audit_events`, and `dlq_archive_records` for `openautomate_app`.
  2. `V2__phase_05_redis_durable_lockout.sql`: Adds `users.last_failed_login_at`; creates **1 table** (`ip_lockout_records` + partial index `idx_ip_lockout_locked_until`).
  3. `V3__phase_06_distributed_worker_grid.sql`: Creates **4 tables** (`artifact_storage_authority_leadership`, `artifact_storage_coordination`, `artifact_upload_leases`, `artifact_reconciliation_claims`) and 4 coordination PL/pgSQL functions under `openautomate_system` + grants to `openautomate_app`.
  4. `V4__phase_07_system_deployment_configuration.sql`: Creates **1 table** (`system_deployment_configuration`, single row `id=1`, `UNPROVISIONED`, `desired_workers=0`).
  5. `V5__update_infrastructure_incidents_partial_unique.sql`: Extends `infrastructure_incidents` with JSONB `labels`, `first_seen_at`, `last_seen_at`, `alertmanager_resolved_at`, `closed_at`, `closed_by`, `post_mortem_notes`; replaces global fingerprint unique constraint with `idx_infrastructure_incidents_active_fingerprint`; adds `execution_workers.drain_started_at`.
  6. `V6__phase_08_incident_supersession_and_drain_reconciliation.sql`: Adds `superseded_at` and `superseded_by_incident_id` + index to `infrastructure_incidents`.
  7. `V7__phase_08_superseded_status_and_db_clock_drain.sql`: Expands `ck_infrastructure_incidents_status` to permit `'SUPERSEDED'`; adds partial index `idx_execution_workers_draining_deadline`.
  8. `V8__phase_08_audit_actor_classification_expansion.sql`: Updates `ck_security_audit_client_ip` so non-HTTP internal prefixes `system:%`, `service:%`, and `worker:%` allow `NULL` `client_ip`.
- **Total Canonical Tables**: **40 tables** (`34 + 1 + 4 + 1`).

### 11F.3 Post-Migration Verification Queries & Failure Handling
```sql
-- 1. Verify exact 8 applied Flyway migrations cleanly completed (success = true)
SELECT installed_rank, version, description, type, script, checksum, success
FROM flyway_schema_history
ORDER BY installed_rank;

-- 2. Verify all 40 tables exist in public schema and extensions loaded
SELECT count(*) AS table_count FROM information_schema.tables WHERE table_schema = 'public' AND table_type = 'BASE TABLE';
SELECT extname, extversion FROM pg_extension WHERE extname = 'pgcrypto';

-- 3. Verify singleton anchors initialized
SELECT id, is_bootstrapped, token_status FROM platform_bootstrap_state;
SELECT id, lifecycle_state, desired_workers FROM system_deployment_configuration;

-- 4. Verify least-privilege restrictions on openautomate_app (must return f / false for UPDATE/DELETE)
SELECT has_table_privilege('openautomate_app', 'public.platform_bootstrap_state', 'UPDATE') AS pbs_upd,
       has_table_privilege('openautomate_app', 'public.security_audit_events', 'DELETE') AS audit_del,
       has_table_privilege('openautomate_app', 'public.dlq_archive_records', 'DELETE') AS dlq_del;
```
- **Application Connectivity Verification**: Inspect `openautomate-control-plane` startup logs for HikariCP pool initialization under `openautomate_app` and `Started OpenAutomateApplication`, plus `/actuator/health/readiness` reporting `db: UP`.
- **Failure Handling**: If a migration fails during startup, Control Plane aborts startup cleanly; Flyway Community does **NOT** auto-undo. **NEVER** run `docker compose down -v` as routine rollback once valid data exists. On initial uninitialized dev DB bring-up before any traffic, inspect logs -> fix SQL/role script -> clean failed DB only after explicit operator authorization and re-run from clean state. If an existing post-init schema migration (`V9+`) fails later, apply forward-fix SQL or restore from logical `pg_dump` (§11J.2).

---

## 11G — Application Bootstrap and Functional Verification

### 11G.1 Source-Verified Bootstrap & Endpoint Behavior
Inspection of `backend/src/main/java` establishes these exact facts (replacing erroneous claims in legacy Phase 11):
1. **Standard Initial Admin (`AdminBootstrapService.java`)**: Executes automatically on `ApplicationReadyEvent` ONLY when `users` count is `0`. Uses `OPENAUTOMATE_INITIAL_ADMIN_EMAIL` (default `openautomate_admin@cdac.in`) and `OPENAUTOMATE_INITIAL_ADMIN_PASSWORD` (if blank, generates a one-time random password logged once to stdout with `must_change_password = true`). **Assigns `ROLE_ADMIN` and `ROLE_USER` only — does NOT assign `ROLE_DEV_ADMIN`.**
2. **`ROLE_DEV_ADMIN` Anchor (`PlatformBootstrapStateService.java`)**: Singleton row is `platform_bootstrap_state.id = 'GLOBAL_PLATFORM_STATE'` (**`VARCHAR(32)`**, NOT `id = 1`). There is **NO `/api/v1/auth/bootstrap-first-admin` endpoint** in the codebase, and **no controller/CLI runner** currently invokes `PlatformBootstrapStateService.issueBootstrapToken()` / `consumeBootstrapToken()`. Furthermore, `V1` revokes `UPDATE` on `platform_bootstrap_state` from `openautomate_app`. **This is a P0 bootstrap blocker** unless a sanctioned `DEV_ADMIN` provisioning path (using privileged migration/recovery/admin context as designed) is implemented before Phase 11G!
3. **Verified API Endpoints**:
   - Auth & CSRF (`AuthController`, `SecurityConfig`): `GET /api/v1/auth/csrf` (sets `XSRF-TOKEN`), `POST /api/v1/auth/login`, `POST /api/v1/auth/logout`, `GET /api/v1/auth/me`, `POST /api/v1/auth/change-password`, `GET /api/v1/auth/verify-dev-admin` (requires `ROLE_DEV_ADMIN`).
   - Worker Grid Admin (Dual Controllers):
     - `AdminWorkerController`: `/api/v1/admin/workers` (`GET`, `GET /{workerId}`, `POST /{workerId}/drain`, `POST /{workerId}/resume`) -> strictly `@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")`. (Used by Phase 10 `verify_gates.py`.)
     - `GridWorkerAdminController`: `/api/v1/admin/grid/workers` (`GET`, `GET /{workerId}`, `POST /{workerId}/drain`, `POST /{workerId}/resume`, `POST /{workerId}/terminate`) -> `@PreAuthorize("hasRole('ADMIN')")`.
   - Grid Worker Runtime Protocol (HTTP polling/REST with `Bearer owk_...` via `GridBootstrapAuthenticationFilter`):
     - `GET /api/v1/grid/handshake`, `POST /api/v1/grid/workers/validate-bootstrap`, `POST /api/v1/grid/workers/register`, `POST /api/v1/grid/workers/{workerId}/heartbeat`, `POST /api/v1/grid/workers/{workerId}/deregister`
     - `POST /api/v1/grid/workers/{workerId}/assignments/{poll,ack,/{id}/start,/{id}/heartbeat,/{id}/reject,/{id}/progress,/{id}/complete,/{id}/artifacts}`
   - Execution, Artifacts & Tokens:
     - `POST /api/v1/auth/tokens` (`ApiTokenController` -> `oat_` PATs), `POST /api/v1/projects/{projectId}/test-cases/{testCaseId}/executions`, `GET /api/v1/projects/{projectId}/executions/{executionId}`, `GET /api/v1/executions/{executionId}/artifacts`.

### 11G.2 End-to-End Functional Smoke-Test Sequence (12 Steps)
All external HTTP/HTTPS calls use Nginx (`https://egov-oam.pune.cdac.in`, verifying `--cacert /data/open-automate/nginx/certs/ca.crt`); internal checks run on `management-net` / service containers.

| Step | Smoke Test | Procedure | Expected Evidence / Pass Criteria |
| :-: | :--- | :--- | :--- |
| **1** | **Frontend Loads** | `curl --cacert ca.crt -sI https://egov-oam.pune.cdac.in/` and browser open | `200 OK`; React SPA loads from `/var/www/frontend/current/index.html` with HSTS & security headers; zero console 404/MIME errors on `/assets/*`. |
| **2** | **Backend Readiness** | Probe `172.27.0.3:8081/actuator/health/readiness` (and Nginx route if enabled) | HTTP `200`, JSON `{"status":"UP"}` covering `db`, `rabbit`, `redis`. |
| **3** | **Initial Admin Auth** | `GET /api/v1/auth/csrf` -> `POST /api/v1/auth/login` with bootstrapped credentials (change password if `mustChangePassword=true`) | HTTP `200`, `JSESSIONID`/`SESSION` cookie issued; `/api/v1/auth/me` returns user + roles (`ROLE_DEV_ADMIN` if provisioned). |
| **4** | **App UI & Project Access** | Log into UI, create sample project via `POST /api/v1/projects`, create test case & public target URL | Project persisted in PostgreSQL (`projects`) and JGit repository created under `/data/open-automate/projects/`. |
| **5** | **Worker Startup & Online** | Verify `openautomate-worker-1..3` logs and query `GET /api/v1/admin/grid/workers` + `GET /api/v1/admin/workers` | Workers `worker-node-01`, `worker-node-02`, `worker-node-03` show `status = ONLINE`, distinct lowercase `workerIncarnationId`, fresh `lastHeartbeatAt` (< 60s), Chromium/Firefox/WebKit capabilities detected. |
| **6** | **Execution Submission** | `POST /api/v1/projects/{projectId}/test-cases/{testCaseId}/executions` (`remote` / grid mode) | Execution row created (`QUEUED`), entry inserted in `execution_dispatch_queue` & `transactional_outbox`. |
| **7** | **Worker Assignment** | Observe worker logs / `execution_worker_assignments` | Worker receives assignment via `/assignments/poll` (`WorkerControlPlaneClient`), ACKs and confirms `/assignments/{id}/start` before browser action (`Claimed` -> `Running`). |
| **8** | **Playwright Browser Launch** | Inspect worker container logs & `ps` inside worker during execution | Target Playwright engine launches headless browser under non-root UID `10001` with Chromium sandbox active. |
| **9** | **Test Steps Execute** | Execute multi-step test against public test URL (non-RFC1918) | `StepExecutor` completes steps; `step_execution_results` & `step_locator_attempts` rows committed. |
| **10** | **Result & Messaging/Redis** | Query `GET /api/v1/projects/{projectId}/executions/{executionId}` and subscribe STOMP WS | Execution completes (`PASSED`/`COMPLETED`), progress/completion persisted; Redis State pub/sub delivers WebSocket update; RabbitMQ shows healthy connections/queues with zero backlog. |
| **11** | **Logs, Metrics & Traces** | Query Prometheus metrics, Loki logs (`{container="openautomate-control-plane"}`), Tempo traces (`openautomate.release_id`) | Live metrics scraped; structured JSON logs in Loki; distributed trace across CP & Worker in Tempo. |
| **12** | **Artifact Persistence** | Query `GET /api/v1/executions/{executionId}/artifacts` and download trace/screenshot | Artifacts uploaded via multipart `/assignments/{id}/artifacts`, persisted under `/data/open-automate/artifacts/`, downloadable with matching SHA-256 checksum. |

### 11G.3 Mandatory Positive & Negative Verification Cases
- **Positive**: CSRF token validation succeeds on `POST /api/v1/projects`; `Bearer oat_...` PAT bypasses CSRF cleanly for API automation (`SecurityConfig` line 131); worker re-registers smoothly with fresh `workerIncarnationId` on container restart.
- **Negative**:
  1. Unauthenticated `GET /api/v1/projects` -> `401 Unauthorized`.
  2. `POST /api/v1/projects` with session cookie but missing `X-XSRF-TOKEN` -> `403 Forbidden`.
  3. Non-`ROLE_DEV_ADMIN` (`ROLE_ADMIN` or `ROLE_USER`) calling `GET /api/v1/admin/workers`, `GET /api/v1/auth/verify-dev-admin`, `GET /api/v1/admin/dlq/records`, or subscribing STOMP `/topic/admin/**` -> `403 Forbidden` / STOMP access denied.
  4. Invalid `owk_boot_` token on `POST /api/v1/grid/workers/validate-bootstrap` -> `401`/`403` + security audit event logged.
  5. External client `POST https://egov-oam.pune.cdac.in/api/v1/incidents/webhook` -> Nginx returns `403 Forbidden`.
  6. Test step targeting `http://127.0.0.1:8080` or `http://169.254.169.254/latest/meta-data` -> rejected by `NetworkSafetyValidator` (`SecurityException`) and blocked by `br-worker-egress` firewall.
  7. Suspended/deactivated user's active HTTP/STOMP session -> terminated via `AccountStatusFilter` + `AuthoritativeStompSessionRevalidationTask`.

---

## 11H — Security and Infrastructure Verification

> Do **NOT** mark any property verified solely from Phase 09 prose. Each row separates source/config evidence currently in the repository from required runtime verification.

| Security / Infra Property | Phase 09 Design Guarantee | Repository Source / Config Evidence | Runtime / Pre-Deploy Verification Required |
| :--- | :--- | :--- | :--- |
| **1. Zero Worker Inbound Listening Ports** | Worker has no web server and exposes zero published or internal ports. | **Verified in code**: `WorkerApplication.java` sets `WebApplicationType.NONE`; `worker/pom.xml` excludes `spring-boot-starter-web`. **Missing**: `docker/docker-compose.yml` not in repo. | After Compose launch: `docker exec openautomate-worker-1 ss -tulpn` must return empty; `docker port openautomate-worker-1` empty. |
| **2. No Direct Database Access (Workers)** | Workers excluded from `datastore-net`, lack JDBC driver and Postgres credentials. | **Verified in code**: `worker/pom.xml` has zero Postgres/JPA dependencies; `WorkerLifecycleManager` communicates strictly over HTTP (`WorkerProperties`). | `docker inspect openautomate-worker-1 --format '{{json .NetworkSettings.Networks}}'` shows no `datastore-net`; `env` has zero `POSTGRES`/`DATASOURCE` vars; `nc -zv 172.23.0.3 5432` times out. |
| **3. No Direct Redis Access (Workers)** | Workers excluded from `datastore-net` and lack Redis credentials/clients. | **Verified in code**: `worker/pom.xml` has no Redis starter. | `env` has zero `REDIS_*` secrets; network test to `172.23.0.4:6379` & `172.23.0.5:6380` fails/unreachable. |
| **4. Zero Docker Socket Mount** | Neither Control Plane nor Workers mount `/var/run/docker.sock`. | **Gap**: `deployment/observability/docker-compose.observability.yml` mounts `/var/run/docker.sock:ro` on Alloy (must NOT exist on CP/workers or Phase 09 Alloy). | `docker inspect` `.HostConfig.Binds` & `.Mounts` across all containers must show zero `/var/run/docker.sock` on CP/Workers (and Phase 09 Alloy). |
| **5. Non-Root Execution & Linux Hardening** | CP, Workers (`10001:10001`), Nginx (`101:101`), Postgres (`70:70`), RabbitMQ/Redis (`999:999`), Prom/AM (`65534:65534`), Grafana (`472:472`), `cap_drop: ALL`, `no-new-privileges`, `read_only`, `pids_limit`. | **BLOCKER**: `docker/Dockerfile.worker` currently runs as **`root`** (`USER` unset); `Dockerfile.control-plane` uses UID `1001`. | Remediate Dockerfiles + Compose; runtime `docker exec ... id` must return exact non-root UID/GID and `CapEff: 0000000000000000` in `/proc/self/status`. |
| **6. SELinux `Enforcing` & `:Z`/`:z` Labels** | Host SELinux remains `Enforcing`; single-container volumes `:Z`, shared `:z`. | Documented in Phase 09 §5.1; `docker-compose.prod.yml` currently mounts monolithic `:Z`. | `getenforce` == `Enforcing`; `ls -Zd /data/open-automate/*` shows `container_file_t`; zero `avc: denied` in `ausearch -m avc -ts recent`. |
| **7. Controlled Worker Egress & IPv6 Block** | Workers reach public HTTP/S only via `br-worker-egress` (`enable_ipv6: false`), RFC1918/metadata/raw-53/IPv6 blocked; app SSRF guard active. | **Partial code evidence**: `NetworkSafetyValidator.java` blocks `localhost`, private/link-local/loopback IPs when `allow-local-navigation=false`. **Missing**: Compose `worker-egress-net` & host firewalld/`DOCKER-USER` scripts not in repo. | Automated & manual container egress probe from `openautomate-worker-1` trying `169.254.169.254`, `172.23.0.3`, raw `8.8.8.8:53`, and IPv6 target -> all dropped while HTTPS `example.com` succeeds. |
| **8. Worker Authentication** | Workers authenticate statelessly with `Bearer owk_boot_...` / session tokens `owk_...`. | **Verified in code**: `GridBootstrapAuthenticationFilter.java` (`GridWorkerAuthenticationToken`, constant-time check via `GridBootstrapTokenValidator` / `GridSessionTokenService`, stateless zero HTTP session creation). | Negative test without `owk_` header or invalid secret returns `401` JSON without `JSESSIONID`; verified by `GridHandshakeControllerTest` & `GridBootstrapTokenValidatorTest`. |
| **9. Worker Identity & Incarnation** | Unique `workerId` + UUID `workerIncarnationId` per process boot prevents split-brain zombies. | **Verified in code**: `WorkerLifecycleManager.java` generates immutable `UUID.randomUUID()` per startup; `verify_gates.py` enforces unique canonical lowercase UUIDs. | Kill & restart worker container; confirm new `workerIncarnationId` created and old incarnation fenced. |
| **10. Lease & Generation Fencing** | Monotonic `claim_generation` & `worker_incarnation_id` reject stale callbacks/completes (`409 Conflict`). | **Verified by tests**: `CanonicalExecutionCoordinationService`, `V3` PL/pgSQL functions, `Phase06CanonicalCoordinationAndHandshakeIntegrationTest`, `Phase06SweeperAndFencingIntegrationTest`, `WorkerDrainIncarnationFencingPostgresIntegrationTest`. | Live runtime check submitting a stale `claim_generation` / old `workerIncarnationId` -> rejected (`409`); original execution state preserved. |
| **11. Execution Assignment Validation** | Workers confirm `/assignments/{id}/start` (and `reject` when draining/shutting down) prior to browser actions. | **Verified in code/tests**: `RemoteExecutionRunner.java` runs correlated start handshake before `page.navigate(...)`; covered by `Phase06ExecutionStartHandshakeTest` & `GridAtomicFencingAndIdempotencyIntegrationTest`. | Runtime verification under cancellation race confirms zero external browser navigation occurs before Control Plane `start` confirmation. |
| **12. Telemetry Idempotency** | Progress, terminal, and outbox/inbox events deduplicate on identity/generation/7-day horizon. | **Verified in code/tests**: `OutboxInboxPersistenceService`, `inbox_consumed_events`, `ControlPlaneInboxConsumer`, `Phase04InboxConsumerIntegrationTest`, `GridAtomicFencingAndIdempotencyIntegrationTest`. | Replaying duplicate completion/progress payload with identical correlation/step identity does not corrupt step counts or execution status. |

---

## 11I — Load Testing (Development Environment Capacity Qualification)

> **Critical Scope Disclaimer**: Legacy Phase 11 listed high-volume figures (`1,000 req/s`, `50 concurrent execution dispatches`, `500 concurrent browser runs`, `100 concurrent WebSocket clients`). These are **UNVERIFIED DESIGN TARGETS**, NOT established capabilities. A single AlmaLinux 10 development VM running `openautomate-worker-1..3` (with `WORKER_MAX_CONCURRENCY=2..4` each -> 6 to 12 browser slots total) **CANNOT safely sustain "500 concurrent simultaneous browser processes"**, and a 32 GB VM overcommits Phase 09's `34.00 GiB` container limits. All targets below must distinguish **Dev VM Sustainable Baseline (calibrated to 11B hardware)** from **Aspirational Target Thresholds**.

### 11I.1 Scenario Matrix & Complete Execution Protocol

All four scenarios share common prerequisites: stack healthy for >= 10 minutes, synthetic load test project & non-destructive mock target server reachable via allowed egress, isolated from institutional production systems, with Prometheus/Loki/Tempo capturing full metrics over the run.

#### Scenario A: Control Plane REST API Sustained Load
- **Objective**: Measure HTTP API throughput, latency distribution (`avg`, `p95`, `p99`), HikariCP pool pressure, Redis cache hit behavior, and GC pause impact through Nginx TLS ingress. *(Legacy target: `1,000 req/s`.)*
- **Environment Requirements**: All 16 containers healthy; CP `4.0` vCPU / `4096 MiB` limit; Postgres `4096 MiB`; 11B VM resources verified.
- **Test Tool**: `k6` (running from a separate load generator host or non-worker network namespace to avoid starving SUT CPU).
- **Test Data**: Seeded dev test project with 50 test cases, 10 Object Repository entries, 5 execution summaries, authenticated `Authorization: Bearer oat_...` PAT token.
- **Ramp-Up / Warm-Up / Duration / Concurrency**: Warm-up `2 min` @ `50 VUs`; Ramp-up `3 min` -> step levels (`100`, `250`, `500`, up to target `1,000 req/s` or saturation point); Sustained hold `15 min` (dev qualification) / `30 min` (full stress); Measurement interval `10s` buckets in `k6` + `15s` Prometheus scrape (`1m` PromQL evaluation).
- **Success Criteria**: At calibrated Dev VM ceiling, error rate (`HTTP 5xx` + timeouts) `= 0.00%` (strictly `< 0.1%`), HikariCP `pending_threads = 0`, Redis cache latency `p99 < 5ms`, zero container OOMKills. Record highest RPS sustaining `p95 < 50ms`, `p99 < 150ms` honestly rather than assuming `1,000 req/s`.
- **Failure Criteria**: `HTTP 5xx > 0.5%`, HikariCP connection timeout, Control Plane heap exhaustion/`OOM`, Nginx upstream `502`/`504`.
- **Resource Measurements & Retained Evidence**: Capture all 14 mandatory metrics (table §11I.2); archive `k6` JSON summary, Grafana dashboard PNG/JSON snapshots (`Dashboards 01, 02, 04, 09, 10`), `docker stats` time series, HikariCP & JVM GC telemetry.

#### Scenario B: Distributed Worker Grid Dispatch Burst Stress
- **Objective**: Verify queue fairness, lease acquisition, quota reservation (`allocate_concurrency_reservation`), `/assignments/poll` + `/start` handshake, and zero dropped tasks under burst dispatch. *(Legacy target: `50 concurrent dispatches` queued cleanly across 3 workers.)*
- **Environment Requirements**: Control Plane + `openautomate-worker-1..3` online (`maxConcurrency` explicitly recorded, e.g., `2` or `4` per worker = `6`–`12` active slots; remaining dispatches queue in `execution_dispatch_queue`).
- **Test Tool**: `k6` or Python `asyncio` REST dispatcher hitting `POST /api/v1/projects/{projectId}/test-cases/{testCaseId}/executions`.
- **Test Data**: Deterministic 5-step Playwright test case (3s–5s per run against local/allowlisted HTTP fixture target).
- **Ramp-Up / Warm-Up / Duration / Concurrency**: Warm-up `5` single runs; Burst dispatch `50` concurrent execution requests in `< 5s`; Hold/drain until all `50` reach terminal state (`~10`–`15 min` total window); Measurement interval every `2s`.
- **Success Criteria**: `50/50` executions reach deterministic terminal state (`0` stuck in `QUEUED`/`CLAIMED`, `0` quota leaks in `project_concurrency_quotas`, `0` deadlocks `40P01`, `0` worker OOMs); `/dev/shm` usage `< 60%`.
- **Failure Criteria**: Stuck executions, quota reservation negative/drift, worker crash, Postgres `40P01` serialization failures.
- **Resource Measurements & Retained Evidence**: SQL audit (`SELECT status, count(*) ...`), `project_concurrency_quotas` pre/post comparison, Dashboard 03 & 05 exports, worker logs.

#### Scenario C: Data-Driven Parallel Suite & Browser Resource Endurance
- **Objective**: Measure linear scaling, browser launch latency, memory stability (zombie Chromium/Playwright process check), `/dev/shm` pressure, and artifact write throughput across sequential/batched iterations. *(Explicit Correction: Replaces unverified "500 concurrent browser runs simultaneously" claim with sequential/queued data-driven batches — e.g., `5` suites × `20–100` dataset rows = `100–500` total queued browser runs bounded by `worker-1..3` total active concurrency `6–12` — NEVER 500 concurrent processes on one VM.)*
- **Environment Requirements**: 3 workers (`shm_size: 2gb`, `memory: 4096M` each), artifact volume capacity monitored (> 20 GB free).
- **Test Tool**: OpenAutomate Suite Execution API (`POST /api/v1/projects/{projectId}/suites/{suiteId}/execute`) with CSV dataset fixture.
- **Test Data**: 5 test suites × dataset rows (`100` total runs for dev smoke endurance; scale to `500` sequential/queued runs only if disk & duration allow), capturing screenshot + trace per run.
- **Ramp-Up / Warm-Up / Duration / Concurrency**: Warm-up `1` suite (`5` rows); Trigger `5` suites staggered by `15s`; Active browser concurrency capped at `sum(worker.maxConcurrency)` (`6`–`12` simultaneous browsers); Run to completion (`30–90 min`); Sample every `15s`.
- **Success Criteria**: `0` orphaned browser PIDs post-completion (`pgrep` inside workers == 0 active browsers when idle), worker RSS stabilized without monotonic leak, `/dev/shm` `< 60%`, all artifacts checksum-verified, disk growth predictable (`MB / run`).
- **Failure Criteria**: Zombie Chromium processes growing RSS until container OOM (`exit 137`), `/dev/shm` full causing browser crash, trace upload `413`/`500`.
- **Resource Measurements & Retained Evidence**: Worker process tree before/during/after, `/dev/shm` df logs, `/data/open-automate/artifacts/` growth delta, Dashboard 07 & 08 snapshots.

#### Scenario D: WebSocket STOMP Live Execution Fanout
- **Objective**: Validate Redis State Pub/Sub -> `ExecutionPubSubBridge` -> STOMP WebSocket delivery latency and stability with concurrent browser subscribers. *(Target: `100 concurrent WebSocket clients`.)*
- **Environment Requirements**: `openautomate-redis-state` (`:6380`, `client-output-buffer-limit pubsub 32mb 8mb 60`), `openautomate-nginx` WebSocket headers enabled, active background execution stream.
- **Test Tool**: `k6/ws` or Node/Python STOMP WebSocket client harness establishing cookie-authenticated sessions subscribing to `/topic/projects/{projectId}/executions`.
- **Test Data**: Valid session cookies for authorized project viewer user(s); active suite generating continuous step telemetry events.
- **Ramp-Up / Warm-Up / Duration / Concurrency**: Warm-up `10` clients (`1 min`); Ramp `10 -> 100` WS clients over `2 min`; Hold `15 min` while triggering executions every `10s`; Measurement interval `1s` client event lag histograms.
- **Success Criteria**: `100/100` STOMP sessions stay connected cleanly (`0` unexpected drops), message delivery latency `< 50ms` `p95` (goal `< 25ms` local), Redis State `client_output_buffer` below warning, `AuthoritativeStompSessionRevalidationTask` imposes negligible DB load.
- **Failure Criteria**: Nginx WebSocket timeout disconnects, Redis `pubsub` client output buffer evictions, STOMP broker saturation, dropped progress frames.
- **Resource Measurements & Retained Evidence**: WS client connect/drop/lag CSV, Redis `INFO stats` + `CLIENT LIST`, Dashboard 09 & Control Plane JVM thread/memory graphs.

### 11I.2 Mandatory Metrics Captured Across Every Scenario
1. Throughput (`req/s` or `executions/min`)
2. Average latency
3. `p95` latency
4. `p99` latency
5. Error rate (`%`)
6. CPU utilization (per-container + host total)
7. Memory utilization (RSS, JVM heap, `/dev/shm`)
8. PostgreSQL HikariCP connection pool utilization (`active / max`, `pending`)
9. RabbitMQ queue depth (`messages_ready`, `messages_unacknowledged`)
10. Redis Cache & State latency (`ping` / command `p99`, AOF rewrite pauses)
11. Worker utilization (`active_concurrency / max_concurrency`)
12. Playwright browser startup time (`ms`)
13. End-to-end execution duration (`s`)
14. Artifact storage growth (`MB` total and per execution)

---

## 11J — Failure & Recovery Testing, Rollback Strategy, Observability & Hardware Sizing

### 11J.1 Evidence Classification Legend
- **`VERIFIED BY AUTOMATED TEST`**: Backed by unit/integration tests observed in repository (`scripts/deployment/test_*.py`, `backend/src/test/...`, `worker/src/test/...`). Note: `Phase 10` script tests use local `flock`/`sleep`/`docker`/`ssh` shims on macOS (`PHASE-10-REGRESSION-EVIDENCE.md`).
- **`IMPLEMENTED — NOT VERIFIED`**: Code exists in repository, not yet proven in live AlmaLinux 10 Docker environment or failed/unverified under current JDK/test run.
- **`MANUAL VERIFICATION REQUIRED`**: Requires live runtime chaos injection on the deployed AlmaLinux 10 stack.
- **`NOT IMPLEMENTED`**: Code or infrastructure required to support the contract is missing from repository.

### 11J.2 Failure and Recovery Verification Matrix (17+ Scenarios)

| # | Failure | Injection procedure | Expected system behavior | Recovery mechanism | Verification evidence |
| :-: | :--- | :--- | :--- | :--- | :--- |
| **1** | **Worker Process Termination (`SIGKILL` / `SIGSEGV`)** | `docker exec openautomate-worker-1 pkill -9 java` during active browser run (note: kills PID 1 child under `dumb-init`, triggering container exit/restart). | Active run stops mid-execution; Control Plane misses assignment/worker heartbeat. | `StaleExecutionAssignmentSweeperTask` & `GridExecutionRecoveryService` reclaim timed-out claims / transition interrupted runs safely (or `OUTCOME_UNKNOWN`); container restarts via `unless-stopped` with new `workerIncarnationId`. | **`VERIFIED BY AUTOMATED TEST`** (unit/integration recovery logic in `GridRecoveryConcurrencyIntegrationTest`, `Phase06SweeperAndFencingIntegrationTest`) + **`MANUAL VERIFICATION REQUIRED`** in live Docker (`Dockerfile.worker` currently lacks `dumb-init`). |
| **2** | **Worker Container Termination** | `docker kill -s 9 openautomate-worker-1` mid-execution. | Worker drops offline; `worker-2` & `worker-3` keep processing unaffected. | `worker_session_leases` expires; sweeper reclaims unstarted dispatches / handles started interrupted run without duplicate blind execution; container restarts with fresh UUID. | **`IMPLEMENTED — NOT VERIFIED`** in live container runtime -> **`MANUAL VERIFICATION REQUIRED`**. |
| **3** | **RabbitMQ Unavailable** | `docker stop openautomate-rabbitmq` for `60s` while dispatching executions. | Backend `OutboxRelayService` cannot obtain broker ACK; `transactional_outbox` retains unsent dispatch records durably (`FAILED`/backoff up to retry limit). **Worker Caveat**: Workers currently poll HTTP (`WorkerControlPlaneClient`), NOT AMQP! | When RabbitMQ recovers, `OutboxRelayService` publishes queued `transactional_outbox` rows cleanly; quorum queues replay Raft WAL (`rabbitmq/data`); **zero `worker` AMQP reconnection because worker runs HTTP polling**. | **`VERIFIED BY AUTOMATED TEST`** (Outbox durability in `Phase04OutboxPublisherIntegrationTest` / `OutboxRelayService`) + **`MANUAL VERIFICATION REQUIRED`** live broker stop. Worker AMQP queue consumer: **`NOT IMPLEMENTED`**. |
| **4** | **Redis Unavailable (Cache or State)** | `docker kill openautomate-redis-state` (or `-cache`). | Rate limiting falls back to durable Postgres (`ip_lockout_records` / `users.locked_until`); `AccountStatusFilter` falls back fail-closed to Postgres; WS/PubSub drops & STOMP revalidator checks DB (`AuthoritativeStompSessionRevalidationTask`). | On restart, Redis State replays multi-part AOF (`appendfsync everysec`) and resumes Pub/Sub & epoch cache; Redis Cache rebuilds lazily (`allkeys-lru`). | **`VERIFIED BY AUTOMATED TEST`** (`Phase05SessionRevocationIntegrationTest`, `Phase05RateLimitingDurableLockoutIntegrationTest`) + **`MANUAL VERIFICATION REQUIRED`** for live AOF replay & WS recovery. |
| **5** | **PostgreSQL Unavailable** | `docker stop openautomate-postgres` for `20s` under load. | HikariCP fails active DB queries (`500`/`503` on API calls); Control Plane readiness probe fails (`DOWN`); `AuthoritativeStompSessionRevalidationTask` closes active admin STOMP sockets after DB outage threshold (>= 30s). | Postgres restarts cleanly against persistent volume; HikariCP reconnects; Control Plane readiness flips `UP`; no uncommitted state corruption. | **`VERIFIED BY AUTOMATED TEST`** (STOMP outage close logic in `AuthoritativeStompSessionRevalidationTaskTest`) + **`MANUAL VERIFICATION REQUIRED`** for live Postgres outage. |
| **6** | **Control Plane Restart** | `docker restart openautomate-control-plane` while worker executes a multi-step test. | Worker HTTP calls (`/progress`, `/complete`, `/heartbeat`) encounter transient `Connection refused` and retry via `RetryPolicy` (`worker/net/RetryPolicy.java`) — **they are NOT buffered via RabbitMQ**. | Provided downtime < retry/lease window, worker completes callback once Control Plane `/actuator/health/readiness` returns `UP`; otherwise `ExecutionRecoveryService` runs on `ApplicationReadyEvent`. | **`IMPLEMENTED — NOT VERIFIED`** (`RetryPolicyTest` unit-tested, `ExecutionRecoveryService` exists) -> **`MANUAL VERIFICATION REQUIRED`** (also `DockerCompose` missing). |
| **7** | **Network Interruption (Container Bridge Partition)** | `docker network disconnect execution-net openautomate-worker-1` for `15s`, then reconnect. | Worker heartbeats & assignment polls fail cleanly (`RetryPolicy`). | Reconnect restores HTTP session or triggers re-registration; any expired lease transitions deterministically. | **`MANUAL VERIFICATION REQUIRED`**. |
| **8** | **Expired Worker Leases** | Pause worker (`docker pause openautomate-worker-1`) past `lease_expires_at` / `claim_expires_at`. | Worker ceases heartbeats (`worker_session_leases`, assignment heartbeat). | `StaleExecutionAssignmentSweeperTask` uses conditional CAS on `claim_generation` + `worker_incarnation_id` + `clock_timestamp()` to mark worker `OFFLINE` / reclaim unstarted assignment. | **`VERIFIED BY AUTOMATED TEST`** (`Phase06SweeperAndFencingIntegrationTest`, `GridRecoveryConcurrencyIntegrationTest`) + **`MANUAL VERIFICATION REQUIRED`**. |
| **9** | **Stale Worker Fencing** | Unpause stalled worker and let it post `/assignments/{id}/complete` with superseded `claim_generation` or old `workerIncarnationId`. | Control Plane rejects stale callback with `409 Conflict` (`CanonicalExecutionCoordinationService` / `GridWorkerController`), protecting DB quota & terminal status. | Winning incarnation outcome remains intact; stale worker stops/re-registers. | **`VERIFIED BY AUTOMATED TEST`** (`GridAtomicFencingAndIdempotencyIntegrationTest`, `WorkerDrainIncarnationFencingPostgresIntegrationTest`) + **`MANUAL VERIFICATION REQUIRED`**. |
| **10** | **Duplicate Telemetry Events** | Replay identical `POST .../progress` or AMQP CloudEvents message twice. | Inbox deduplicates via `inbox_consumed_events` / event UUID constraint without double-counting step results. | Idempotent 200/ignored ACK with zero duplicate rows. | **`VERIFIED BY AUTOMATED TEST`** (`Phase04InboxConsumerIntegrationTest`, `GridAtomicFencingAndIdempotencyIntegrationTest`) + **`MANUAL VERIFICATION REQUIRED`**. |
| **11** | **Outbox Recovery & Expired Claim Sweeper** | Simulate broker NACK x5 or stalled `IN_FLIGHT` row past `claim_expires_at` (`attempt_count = 10`). | `OutboxRelayService` (after 5 failures) & `OutboxExpiredClaimSweeper` execute 3-phase claim -> AES-256-GCM disk write (`<id>.<claim_token>.enc`) -> multi-CTE `DEAD_LETTER` transition + audit + incident. | Failed row never infinite-loops; claim token fencing blocks late claimant overwrite. | **`VERIFIED BY AUTOMATED TEST`** (`Phase04OutboxPublisherIntegrationTest`, `Phase04ExpiredClaimSweeperIntegrationTest`, `Phase04DlqSecurityHardeningIntegrationTest`) + **`MANUAL VERIFICATION REQUIRED`**. |
| **12** | **Dead-Letter Queue (DLQ) Handling** | Trigger terminal outbox dead-letter or poison AMQP message exceeding `x-delivery-limit: 3`. | Record stored in `dlq_archive_records`; DB triggers (`protect_dlq_original_evidence`, `prevent_dlq_deletion`) block mutation/deletion by `openautomate_app`. | Alert `DLQMessagesAccumulating` / `OutboxDeadLetterSpike` surfaces incident in AOC (`ROLE_DEV_ADMIN`). | **`VERIFIED BY AUTOMATED TEST`** (`Phase04DlqSecurityHardeningIntegrationTest`, `V1` triggers) + **`MANUAL VERIFICATION REQUIRED`**. |
| **13** | **DLQ Archive & Replay** | `ROLE_DEV_ADMIN` invokes `POST /api/v1/admin/dlq/records/{id}/replay` with mandatory reason; test duplicate `409 Conflict` replay. | Decrypts `<id>.<claim_token>.enc`, verifies SHA-256, inserts fresh `transactional_outbox` row linked by `replayed_from_dlq_record_id`, sets `REPLAY_QUEUED` -> `REPLAYED` on ACK, appends dual audit rows (`V8` compliant). | Duplicate replay returns `409`; message delivers with fresh CloudEvents `time`. **Blocked at live runtime until `ROLE_DEV_ADMIN` bootstrap exists.** | **`IMPLEMENTED — NOT VERIFIED`** (needs `Phase08AdminOperationsCenterIntegrationTest` + **`MANUAL VERIFICATION REQUIRED`**). |
| **14** | **Scheduler Restart (Clustered / Scheduled Suites)** | Restart Control Plane while active `suite_schedules` cron tick is due (`SuiteSchedulerManager`). | `scheduler_leases` row prevents duplicate concurrent firing across nodes; missed triggers reconcile on boot. | New leader lease acquired after restart/expiry; scheduled suite executes once. | **`VERIFIED BY AUTOMATED TEST`** (`ScheduleExecutionIntegrationTest`, `SuiteScheduleServiceTest`) + **`MANUAL VERIFICATION REQUIRED`**. |
| **15** | **Retention Processing (Logs, Traces, Orphan Temp Files, Quarantine)** | Configure retention floors via `PUT /api/v1/admin/maintenance/projects/{id}/retention-policy`; plant `.tmp-*` > retention and `*.enc` orphan > 24h; attempt sub-floor policy (`< 90d` summary / `14d` screenshot / `7d` video/log). | `AdminMaintenanceController` enforces hard floors (`400 Bad Request` below floor); `GridExecutionRecoveryService` cleans aged temp files; Log4j2 rolls `.gz` archives; Loki/Tempo compact expired blocks; `SecureDirectoryStream` quarantine fails closed safely if unsafe. | Automated cleanup frees bounded storage without deleting protected data. | **`VERIFIED BY AUTOMATED TEST`** (`Phase08AdminOperationsCenterIntegrationTest`, `GridRecoveryConcurrencyIntegrationTest`, `LoggingRolloverAndRetentionTest`) + **`MANUAL VERIFICATION REQUIRED`**. |
| **16** | **Queue Age Monitoring** | Inject aged message > 7d CloudEvents `time` AND simulate slow-draining queue > 2h / > 12h. | Inbox rejects > 7d expired message to DLX without business mutation; Prometheus alert rules (`OutboxRelayOldestMessageAgeWarning`, `OutboxRelayOldestMessageAgeCritical` / RabbitMQ queue age) fire to Alertmanager -> `POST /api/v1/incidents/webhook`. | Operators alerted in AOC Incidents UI hours/days before 7d horizon expiration. | **`VERIFIED BY AUTOMATED TEST`** (`Phase04InboxConsumerIntegrationTest`, `promtool check rules`) + **`MANUAL VERIFICATION REQUIRED`**. |
| **17** | **Artifact Storage Failure** | Set artifacts mount read-only or fill tmpfs/disk during DLQ archival or screenshot/trace upload. | DLQ 3-phase protocol aborts before DB dead-letter CTE, keeping outbox payload safe in Postgres & firing alert; artifact upload fails cleanly without corrupting finalized metadata. | Remediate disk/mount -> retry archival cleanly (`ArtifactStorageReconciliationTask`). | **`IMPLEMENTED — NOT VERIFIED`** (`DlqEvidenceService`, `Phase06ArtifactStorageAuthorityIntegrationTest`) -> **`MANUAL VERIFICATION REQUIRED`**. |
| **18** | **Host Agent Crash Replay (`DEP-02-P09-02..04` / `DEP-02-P11-03`)** | Kill `openautomate-host-agent` mid-operation. | Referenced in Phase 02/03/09 `HostAgentClient.java` (`replay_journal.db`). | No concrete implementation or host daemon exists in repo; Phase 10 replaced host ops with SSH + `systemd-run --user` + `orchestrate_deploy.sh` / `crash_reconcile.sh` (`VERIFIED BY AUTOMATED TEST` with shims). | **`NOT IMPLEMENTED`** (`openautomate-host-agent`); Phase 10 transactional orchestrator **`VERIFIED BY AUTOMATED TEST`** (`30/30` with macOS shims). |

---

### 11J.3 Replaced Rollback & Infrastructure Recovery Strategy

> **OBSOLETE TOMCAT ROLLBACK REMOVED**: Legacy Tomcat 10 (`systemctl start tomcat`), `pg_restore` of legacy host DB, and **`docker compose down -v`** are **PERMANENTLY REMOVED** as rollback steps. `docker compose down -v` **MUST NEVER** be run as a routine rollback because it destroys persistent Postgres, RabbitMQ, Redis State, projects, and artifacts.

| Rollback / Recovery Category | Definition & Scope | Mechanisms & Persistent Data Guarantee |
| :--- | :--- | :--- |
| **1. Application Rollback** | Reverting Control Plane, Worker, Frontend, and Nginx configuration to the previously committed immutable release (`PREV_RELEASE_ID`) **without touching volumes**. | Executed automatically by `scripts/deployment/orchestrate_deploy.sh` (Window 1) and `scripts/deployment/crash_reconcile.sh` (post-reboot Window 1):<br/>1. Verifies `.committed_release.snapshot`, prior `release-manifest.json`, and `checksums.sha256`.<br/>2. Runs `docker compose -p openautomate -f <PREV_COMPOSE> up -d --no-deps --force-recreate openautomate-control-plane openautomate-worker-1 openautomate-worker-2 openautomate-worker-3`.<br/>3. Restores relative symlinks `/data/open-automate/frontend/current` -> `releases/<PREV_ID>` and `/data/open-automate/nginx/conf.d/default.conf` -> `releases/<PREV_ID>/default.conf`, validates `nginx -t`, and reloads `openautomate-nginx`.<br/>4. Re-runs `verify_gates.py` (all 5 gates) against previous release.<br/>**Data Impact**: Zero volumes touched; all DB rows/projects/artifacts preserved. |
| **2. Infrastructure Recovery** | Recovering container runtime, crashed services, host reboots, or Docker daemon restarts **within the currently committed release**. | 1. **Single container crash**: Docker `restart: unless-stopped` + `healthcheck` restarts container.<br/>2. **Host OS reboot / Docker daemon restart mid-deployment**: Boot systemd service `openautomate-crash-reconcile.service` invokes `crash_reconcile.sh` -> inspects latest `tx-*.json`: Window 1 rolls back deterministically; Window 2 (`ACTIVE`/`VERIFYING` post-commit) verifies/completes remaining acceptance gates using `/data/open-automate/secrets/reconcile-devadmin.token` (`0600`) -> commits or locks `RECOVERY_REQUIRED`.<br/>3. **Redis State AOF corruption**: Quiesce `control-plane` & `redis-state` (`docker compose stop`), back up `appendonlydir`, run ephemeral `redis:7.2-alpine redis-check-aof --fix /data/appendonlydir/appendonly.aof.manifest`, validate read-only, then `up -d`. |
| **3. Database Recovery** | Recovering schema or data if an additive Flyway migration (`V9+`) or human error corrupts the **new** PostgreSQL database. | 1. **Failed initial `V1`–`V8` dev init (zero valuable data yet)**: Inspect error, fix `01-init-identities.sh`/env/SQL, and **only with explicit approval** reinitialize empty dev PG volume cleanly.<br/>2. **Post-commit migration failure (`V9+`)**: Flyway Community has NO automated undo. Quiesce CP & workers (`docker compose stop openautomate-nginx openautomate-worker-* openautomate-control-plane`), restore latest valid pre-change logical dump (`pg_dump -Fc`) into an isolated staging DB first (`createdb` + `pg_restore` -> validate -> atomic swap), or apply tested forward-fix SQL migration. |

#### Scenario-Specific Handling Matrix
1. **Failed Image Deployment / Pull Error / Digest Mismatch**: Fails during `orchestrate_deploy.sh` pre-commit staging; active release untouched; previous digests remain running; transaction marked `ABORTED`.
2. **Failed Container Startup (OOM / Image Bug / Missing Binary)**: Wait loop fails readiness -> automatic Window 1 application rollback to `PREV_RELEASE_ID`.
3. **Failed Health Checks / Failed Acceptance Gate**: `verify_gates.py` exits `10..21`/`30` -> automatic Window 1 rollback + re-verification; if Window 2 (post-commit) -> Option B enters `MAINTENANCE_LOCKOUT` + `RECOVERY_REQUIRED`.
4. **Failed Flyway Migration**: Control Plane fails startup before `verify_gates.py` passes -> automatic app container rollback (only safe if new schema made zero irreversible incompatible mutations; otherwise triggers **Database Recovery** + manual intervention!).
5. **Incorrect Environment Configuration (`.env.production`)**: Control Plane or workers fail healthcheck/auth -> automatic rollback if app image changed; if `.env.production` itself was mis-edited on host, **manual intervention required** to fix `.env.production` (`0600`), clear lockout after verification (`crash_reconcile.sh --clear-lockout --verify`), and restart affected services.
6. **Nginx Routing Failure / Syntax Error**: Pre-activation `nginx -t` fails inside orchestrator -> aborts prior to symlink flip cleanly; post-activation failure triggers symlink restore + `nginx -s reload`.
7. **Worker Startup Failure**: `verify_gates.py` Gate 3 catches missing `worker-node-01..03` / stale heartbeat -> triggers Window 1 rollback.
8. **Control Plane Startup Failure**: Gate 1 (`10`/`30`) catches readiness timeout -> triggers Window 1 rollback.
9. **Partial Deployment / Interrupted Execution**: Killed mid-deploy -> `on_exit_guard` engages `MAINTENANCE_LOCKOUT`; on recovery/reboot `crash_reconcile.sh` reconciles deterministically using `.committed_release.snapshot` + `transactions/tx-*.json`.
10. **Host Restart**: `docker.service` restarts `unless-stopped` containers; `openautomate-crash-reconcile.service` reconciles any open transaction; host `node_exporter` & `publish-host-inventory.sh` cron/timer resume metrics.
11. **Docker Daemon Restart**: Running containers with `unless-stopped` restart; if mid-deployment, `orchestrate_deploy.sh` exit/failure engages lockout until `crash_reconcile.sh` completes/verifies.

- **When Manual Intervention Is Mandatory**: Anytime `MAINTENANCE_LOCKOUT` exists (`ROLLBACK_FAILED` / `RECOVERY_REQUIRED` / `CORRUPT` state), database schema incompatibility occurs across releases, `.env.production` secrets/certs are invalid, or `crash_reconcile.sh --clear-lockout` rejects normal verification. Operator must remediate root cause first, verify running digests & health, and clear lockout via `crash_reconcile.sh --clear-lockout` (using `--emergency-override` with mandatory reason only for break-glass audit trail in `/data/open-automate/audit/lockout-override-*.json`).

---

### 11J.4 Observability Verification Checklist
Do **NOT** mark observability ready simply because containers show `Up`:
1. **Reconcile Config Blocker First**: Resolve Phase 07 `deployment/observability/docker-compose.observability.yml` (`/data/open-automate/observability/...`, containerized `node-exporter` + `cadvisor`, `docker.sock`) vs Phase 09 §6 unified Compose paths (`/loki`, `/var/tempo`, `tempo.yml`, host `node_exporter`). Remove or reconcile `openautomate-redis-exporter:9121` scrape in `alloy/config.alloy` (unless exporter is added) and fix host `node_exporter` target (`172.25.0.1:9100` vs `openautomate-node-exporter:9100`).
2. **Container & Target Health**:
   - `prometheus`: `http://localhost:9090/-/ready` (`docker exec`) + `GET /api/v1/targets` shows all required scrape pools `up`.
   - `loki`: `http://localhost:3100/ready` (`openautomate-loki`).
   - `tempo`: `http://localhost:3200/ready` (`openautomate-tempo`).
   - `alloy`: `http://localhost:12345/-/ready` (`openautomate-alloy`).
   - `alertmanager`: `http://localhost:9093/-/ready` (`openautomate-alertmanager`).
3. **Metrics Flow Verification**: PromQL queries against Prometheus confirm non-empty series for Control Plane JVM/VirtualThreads (`jvm_threads_*`, `http_server_requests_*`), Postgres Exporter (`pg_up == 1`), RabbitMQ (`rabbitmq_queue_messages_ready` labeled `worker_dispatch`/`execution_events` by Alloy's 7-rule relabeler), Alloy self-metrics, and Host Node Exporter (`node_uname_info`, `node_filesystem_avail_bytes`).
4. **Host Inventory & Textfile Collector**: Run `deployment/observability/inventory/publish-host-inventory.sh`; confirm atomic `/var/lib/node_exporter/textfile_collector/inventory.prom` exists cleanly and Prometheus evaluates `openautomate:controlplane_inventory_valid:bool == 1` (`recording_rules.yml` Rule 1).
5. **Log Flow Verification**: Query Loki `/loki/api/v1/query_range` for `{container="openautomate-control-plane"}` and `{container=~"openautomate-worker-.*"}`; confirm JSON logs include `trace_id` & `project_id`, and Admin Operations Center `POST /api/v1/admin/logs/query` works strictly with tenant isolation (`X-Scope-OrgID`).
6. **Distributed Trace Flow Verification**: Trigger a test execution; query Tempo `/api/traces` for `openautomate.release_id` tag and verify end-to-end parent/child spans from `openautomate-control-plane` -> `openautomate-worker-*`. Verify Grafana Tempo derived field links click straight from Loki logs to Tempo traces.
7. **Dashboards & Alerting**: Verify Grafana provisioning loads all **14 dashboards** (`deployment/observability/grafana/dashboards/*.json`) and `promtool check rules` passes **27 recording rules + 20 alert rules**. Test synthetic alert delivery over internal `notification-net` -> `POST /api/v1/incidents/webhook` -> verify `infrastructure_incidents` row appears and external Nginx `/api/v1/incidents/webhook` returns `403`.

---

### 11J.5 Recalculated Hardware & Resource Sizing
Exact figures below match the **16-container resource blocks in Phase 09 §6 and Phase 09 §11.1** (`1,024 MiB = 1 GiB`). Note: Frontend static assets require zero container RAM/CPU (served directly by `openautomate-nginx` from `/var/www/frontend/current`). Host-level `node_exporter` runs outside containers (~32–64 MiB).

| Component (Container / Service) | CPU Reservation | CPU Limit | Memory Reservation (MiB) | Memory Limit (MiB) | Notes / Storage & Overhead Drivers |
| :--- | ---: | ---: | ---: | ---: | :--- |
| `openautomate-nginx` | 0.25 | 1.00 | 128 | 512 | Edge TLS, static frontend `/var/www/frontend/current`, tmpfs (`256m` cache + `80m`), proxy |
| `openautomate-control-plane` | 1.00 | 4.00 | 2,048 | 4,096 | Java 21 + Virtual Threads + embedded Tomcat 11 + JGit/Playwright API, `1 GiB` tmpfs |
| `openautomate-worker-1` | 1.00 | 3.00 | 2,048 | 4,096 | Playwright headless browsers, `2 GiB` `/dev/shm` + `1.5 GiB` tmpfs + `.cache` `1 GiB` |
| `openautomate-worker-2` | 1.00 | 3.00 | 2,048 | 4,096 | Playwright headless browsers, `2 GiB` `/dev/shm` + `1.5 GiB` tmpfs + `.cache` `1 GiB` |
| `openautomate-worker-3` | 1.00 | 3.00 | 2,048 | 4,096 | Playwright headless browsers, `2 GiB` `/dev/shm` + `1.5 GiB` tmpfs + `.cache` `1 GiB` |
| `openautomate-postgres` | 0.50 | 2.00 | 1,024 | 4,096 | `postgres:18.3-alpine`, shared buffers/WAL/40 tables (`V1`–`V8`) |
| `openautomate-rabbitmq` | 0.50 | 2.00 | 512 | 2,048 | `rabbitmq:3.13-management-alpine`, quorum queues, `5GB` disk limit |
| `openautomate-redis-cache` | 0.25 | 1.00 | 256 | 1,280 | `redis:7.2-alpine` (`allkeys-lru`), `docker/redis-cache.conf` `maxmemory 2048mb` (capped by container 1280M unless reconciled!) |
| `openautomate-redis-state` | 0.25 | 1.00 | 512 | 2,560 | `redis:7.2-alpine` (`noeviction` + AOF `everysec`), `maxmemory 1024mb` + AOF rewrite headroom |
| `openautomate-prometheus` | 0.50 | 1.50 | 512 | 2,048 | TSDB (`30d` in §6 / >= `35d` Phase 07), remote-write receiver |
| `openautomate-grafana` | 0.25 | 1.00 | 256 | 1,024 | 14 dashboards, proxy auth |
| `openautomate-loki` | 0.25 | 1.00 | 512 | 1,536 | TSDB v13 log chunks & compaction |
| `openautomate-tempo` | 0.25 | 1.00 | 512 | 1,536 | Parquet trace WAL & 7d block compaction |
| `openautomate-alloy` | 0.25 | 1.00 | 256 | 1,024 | OTLP tail sampling (`num_traces=5000`) & WAL |
| `openautomate-alertmanager` | 0.10 | 0.50 | 128 | 512 | Notification state & webhook routing |
| `openautomate-postgres-exporter` | 0.10 | 0.50 | 64 | 256 | Prometheus DB metrics exporter |
| **Container Stack Total (16 Containers)** | **7.45** | **26.50** | **12,864 MiB (12.56 GiB)** | **34,816 MiB (34.00 GiB)** | Matches Phase 09 §6 YAML & §11.1 identically (note `redis-cache` `maxmemory 2048mb` > `1280M` limit mismatch!) |

> **Resource Bug Caught**: `docker/redis-cache.conf` specifies `maxmemory 2048mb`, whereas Phase 09 §6 limits `openautomate-redis-cache` container memory to `1280M`. At > 1.25 GiB cache usage Redis would be OOM-killed unless `redis-cache.conf` `maxmemory` or Compose memory limit is aligned (`<= 1024mb` for `1280M` limit).

#### Host Capacity Planning & Overhead Tiers
Must explicitly account for:
- **AlmaLinux 10 Host OS + SELinux + `systemd` + `node_exporter`**: `~1.0–1.5 vCPU`, `~2 GiB RAM`
- **Docker Engine (`dockerd`/`containerd`) + Tmpfs + Worker `/dev/shm`**: Remember tmpfs mounts (`nginx` 336M, `control-plane` 1024M, 3x workers `~10.5 GiB` combined max including `2gb` `/dev/shm`) count against container cgroup memory limits and Linux page cache!
- **Browser Process Memory & Concurrent Execution Overhead**: Each headless Chromium context consumes ~250–600 MiB depending on tested SPA weight. At `2` concurrent slots per worker (`6` total across 3 workers), peak worker memory stays within ~6–9 GiB; `500` concurrent browsers would require horizontal multi-node worker scaling (`25+` dedicated worker nodes), **not** one VM.
- **Database Cache, Observability Retention & Disk Growth**: Allocate at least `350–500 GB` NVMe if retaining `30–35d` Prometheus TSDB, `7d` Tempo Parquet traces, Loki chunks, RabbitMQ `5GB` disk free floor, PostgreSQL WAL, artifacts/traces/screenshots, and versioned release bundles (`releases/` + `staging/`).

| Tier | vCPU | RAM | Fast Storage (NVMe) | Intended Use & Constraints |
| :--- | :--- | :--- | :--- | :--- |
| **Minimum Development Baseline** | 8–16 vCPUs | 16–32 GB | 250 GB NVMe | **Overcommit dev tier.** At 16–32 GB RAM (`34.00 GiB` container limits > RAM), throttle active workers (e.g., 1–2 workers, `maxConcurrency=2`, total `2–4` simultaneous browsers) and tune JVM `-Xmx` / Redis `maxmemory`. Never run full peak multi-worker load tests on < 32 GB RAM. |
| **Recommended Development Qualification** | 16–32 vCPUs | 48–64 GB | 500 GB NVMe | Comfortably backs full `34.00 GiB` upper container limits + OS (`~2 GiB`) + Linux page cache + `/dev/shm` + `6–12` concurrent browser sessions without Linux OOM killer or CFS starvation. |
| **Production-Scale Horizontal Recommendation** | >= 32 vCPUs CP/Data + Separate Worker Nodes | >= 64 GB CP/Data + Dedicated Worker RAM | >= 1 TB NVMe RAID/SAN + Backups | Separates stateless Playwright worker nodes horizontally from Control Plane / Stateful Data / Observability clusters (Phase 09 §7.2 multi-node evolution). |

---

## 11K — Final Development Deployment Qualification

> **Naming & Status Rule**: This gate certifies **Development Deployment Qualification** (NOT Production Readiness). Do **NOT** mark boxes `[x]` or declare the system qualified until every prerequisite in §11A.2 is remediated and live AlmaLinux 10 runtime evidence is collected and archived.

### 11K.1 Mandatory Acceptance Checklist

- [ ] Canonical Phase 09 architecture reconciled with actual repository (`PHASE-11-RECONCILIATION-MATRIX.md` verified; all §11A.2 blockers resolved).
- [ ] Phase 10 deployment workflow reconciled with actual scripts (`assemble_release_bundle.sh`, `orchestrate_deploy.sh`, `crash_reconcile.sh`, `verify_gates.py`, `Jenkinsfile`).
- [ ] Unified 16-container Compose manifest (`docker/docker-compose.yml`) present, valid via `docker compose config -q`, and all `openautomate-*` service names verified.
- [ ] Read-only AlmaLinux 10 inventory completed and archived (Phase 11B).
- [ ] Jenkins location, role, and ownership explicitly inspected and documented (Phase 11B.5).
- [ ] Legacy cleanup executed strictly resource-scoped with 5-step confirmation and zero indiscriminate prune commands (Phase 11C).
- [ ] Host SSH access, networking, DNS, and institutional administrative access preserved.
- [ ] Host Docker Engine and Docker Compose preserved cleanly.
- [ ] Unrelated host containers, volumes, networks, services, and Jenkins resources verified untouched.
- [ ] `/data/open-automate/` host directory tree, UID/GID ownership, and file modes (`0600` `.env.production`, `0640` `redis.conf`) created and verified (Phase 11D).
- [ ] SELinux `Enforcing` confirmed; `:Z` vs `:z` labels applied; `ausearch -m avc` clean.
- [ ] Fresh Docker Compose deployment succeeded via Phase 10 immutable `@sha256` release bundle (`docker-compose.release.yml`, `-p openautomate`) with all 16 containers healthy (Phase 11E).
- [ ] Fresh PostgreSQL `18.3` database initialized cleanly via `01-init-identities.sh` with separate `openautomate_migrator`, `openautomate_app`, and `openautomate_exporter` roles (Phase 11F).
- [ ] Complete Flyway `V1`–`V8` chain applied (`flyway_schema_history` verified: 8/8 `success=true`, 40 tables, `pgcrypto`, zero `V12`–`V16` ambiguity) (Phase 11F).
- [ ] Initial administrator and `ROLE_DEV_ADMIN` bootstrap verified against corrected source implementation (Phase 11G).
- [ ] Frontend (`https://egov-oam.pune.cdac.in`) and backend readiness (`/actuator/health/readiness` == `UP`) verified (Phase 11G).
- [ ] All 3 workers (`worker-node-01..03`) registered cleanly, passing heartbeat and lease checks (`GET /api/v1/admin/workers` & `/api/v1/admin/grid/workers`) (Phase 11G).
- [ ] End-to-end Playwright browser execution verified across target engines under non-root UID `10001` with user-namespace sandbox active (Phase 11G).
- [ ] RabbitMQ queues/exchanges, outbox relay, Redis Cache (`6379` LRU) and Redis State (`6380` `noeviction` + AOF + Pub/Sub STOMP) verified live (Phase 11G).
- [ ] Execution artifact capture, upload, `/data/open-automate/artifacts/` persistence, and download verified with checksums (Phase 11G).
- [ ] Containerized `openautomate-nginx` TLS routing, HSTS headers, symlink switching, WebSocket `/api/`, `403` webhook block, and Grafana SSO verified (`verify-dev-admin` header fixed) (Phase 11E/11G).
- [ ] End-to-end observability data flow verified across Prometheus (all targets + host `node_exporter` + textfile `inventory.prom`), Loki, Tempo, Alertmanager webhook -> `infrastructure_incidents`, and 14 Grafana dashboards (Phase 11J.4).
- [ ] All 12 Phase 11H security properties verified by live container/network inspection & negative tests (zero inbound worker ports, no DB/Redis/docker.sock access, non-root UID, `br-worker-egress` firewall, `owk_` auth, generation fencing, idempotency).
- [ ] Reproducible Load Testing Scenarios A–D executed and empirical Dev VM capacity metrics recorded without unverified `500` concurrent browser claims (Phase 11I).
- [ ] Applicable Failure and Recovery Scenarios 1–17 executed with archived logs, marking unimplemented items transparently (Phase 11J.2).
- [ ] Rollback & crash recovery tested in dev using Phase 10 `orchestrate_deploy.sh` / `crash_reconcile.sh` proving zero persistent volume loss (`down -v` prohibited) (Phase 11J.3).
- [ ] Host & container hardware sizing reconciled against Phase 11B VM inventory and observed load-test memory/CPU curves (Phase 11J.5).
- [ ] All unresolved issues, workarounds, and deferred cross-phase items (`HostAgentClient`, Worker AMQP consumer wiring) explicitly recorded in sign-off ledger.

### 11K.2 Current Qualification Verdict

| Milestone Gate | Current Status | Blocking Summary |
| :--- | :--- | :--- |
| **Phase 11 Documentation & Reconciliation** | **COMPLETE (Revision 11B)** | Realigned to Phase 09, Phase 10, actual repo source, and verified local Compose remediation. |
| **Pre-Execution Code & Manifest Fixes** | **COMPLETE & VERIFIED LOCALLY** | All 9 Revision 11A repository blockers remediated and verified across Maven/Vitest suites and live 18-container Docker Compose stack (`migration/LOCAL-DOCKER-COMPOSE-QUALIFICATION-REPORT.md`). |
| **Development Deployment Qualification** | **READY FOR TARGET HOST EXECUTION (VM GATES `[ ]` PENDING)** | Runtime AlmaLinux 10 VM inventory (`11B`), controlled cleanup (`11C`), target-host Compose bring-up & SELinux (`11D`–`11G`), `DOCKER-USER` firewall (`11H`), host load runs (`11I`), and `node_exporter` / cutover sign-off (`11J`) remain to be executed on the AlmaLinux 10 VM. |
