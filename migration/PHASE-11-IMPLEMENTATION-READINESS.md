# OpenAutomate Phase 11 — Implementation & Deployment Readiness Assessment

> **Document Status**: Post-Remediation Readiness Gate Assessment (Phase 11 Revision 11B)  
> **Target Environment**: AlmaLinux 10 Development VM (`egov-oam.pune.cdac.in`, `/data/open-automate/`)  
> **Readiness Verdict**: **READY FOR TARGET-HOST STAGING & ALMA-LINUX 10 QUALIFICATION** (`BLK-01`–`BLK-09` and live multi-container runtime P0 defects remediated & locally verified via 18-container Docker Compose stack; AlmaLinux 10 host-level SELinux, firewalld/`DOCKER-USER`, host `node_exporter`, DNS/CA certs, and live `k6` load testing remain target-host execution gates; `openautomate-host-agent` `DEP-02-P09-02..04` remains explicitly deferred)  
> **Blocking Count**: `0` Open Repo P0 Blockers (`BLK-01`–`BLK-09` Remediated & Locally Verified); `1` Explicitly Deferred Architectural Dependency (`openautomate-host-agent` `DEP-02-P09-02..04`); Target-Host Operational Gates Only

---

## 1. Go / No-Go Verdict

**Repository code, Dockerfiles, database migrations (`V1`–`V11`), observability configs, Nginx gateway, and canonical Compose manifest (`docker/docker-compose.yml`) are remediated and locally qualified.** All `BLK-01`–`BLK-09` repository blockers plus runtime P0 integration defects discovered during live 18-container Docker Compose qualification (PostgreSQL 18 `/var/lib/postgresql` volume path, Linux `IFNAMSIZ=15` `br-wrk-egress` bridge name, Alloy `/tmp/alloy` tmpfs storage, Nginx tmpfs UID `101:101` + `/grafana/` `proxy_pass`, `V11` `SECURITY DEFINER` on `serialize_dev_admin_mutations()`, Worker `-Dplaywright.cli.dir` + 10s capability timeout, `ExecutionDispatchService` `currentAssignmentId`, `AssignmentRejectRequestDto` Jackson 3 `requeue` alias, `WorkerRegistryService` capability delete flush, and `SecurityConfig` internal management-port `/actuator/prometheus` scrape access) have been resolved and verified. Execution on the AlmaLinux 10 VM (`11B`–`11K`) may proceed subject strictly to target-host prerequisites (§6).

---

## 2. Hard Deployment Blockers — Remediation Ledger (`BLK-01`–`BLK-09`)

### Priority P0 — Remediated & Locally Verified
| ID | Blocker | Remediation Implemented & Verified | Current Status |
| :-: | :--- | :--- | :--- |
| **BLK-01** | **Canonical `docker/docker-compose.yml`** | Unified `docker/docker-compose.yml` + `docker/.env.production.example` + `docker/docker-compose.mac-dev.yml` override; fixed PG 18 `/var/lib/postgresql` volume, `br-wrk-egress` (13 chars <= Linux 15-char `IFNAMSIZ`), Nginx/Alloy tmpfs UIDs & paths, `postgres-exporter:v0.17.1`, and `pre-extracted` Worker Playwright driver `JAVA_OPTS`. | **RESOLVED & VERIFIED** |
| **BLK-02** | **Java 21 Non-Root Dockerfiles (`10001:10001`)** | `Dockerfile.control-plane` (`maven:3.9-eclipse-temurin-21` -> `eclipse-temurin:21-jre-jammy`, UID `10001`, zero Node/Playwright) and `Dockerfile.worker` (`playwright/java:v1.49.0-noble`, UID `10001`, pre-extracted Playwright Node driver) built & verified live. | **RESOLVED & VERIFIED** |
| **BLK-03** | **Worker `/tmp/worker-heartbeat.alive` Writer** | `WorkerLifecycleManager` writes `/tmp/worker-heartbeat.alive` periodically; Compose `HEALTHCHECK` passes live across `worker-node-01..03`. | **RESOLVED & VERIFIED** |
| **BLK-04** | **Pre-Flyway PostgreSQL Identity Script** | `docker/postgres/init/01-init-identities.sh` creates idempotent `openautomate_migrator`, `openautomate_app`, `openautomate_exporter`; `V11` fixes `serialize_dev_admin_mutations()` `SECURITY DEFINER` for `openautomate_app` inserts. | **RESOLVED & VERIFIED** |
| **BLK-05** | **`ROLE_DEV_ADMIN` Controlled Provisioning** | `V9` stored procedures, `DevAdminBootstrapService` (non-transactional env bootstrap), `PlatformBootstrapStateService`, and `/api/v1/auth/bootstrap-dev-admin` implemented & verified live under `openautomate_app`. | **RESOLVED & VERIFIED** |
| **BLK-06** | **Frontend TypeScript Check (`tsc --noEmit`)** | Resolved all `TS6133` errors; `tsc`, `vite build`, and 400/400 Vitest tests pass. | **RESOLVED & VERIFIED** |
| **BLK-07** | **Full Maven Suite & JVM/VirtualThread Stall Fix** | Removed `-Djdk.tracePinnedThreads=full` (`pom.xml`), added `StartupReadinessCoordinator`, replaced `synchronized` DB pollers with `ReentrantLock`, split `@Scheduled` gates (`ActiveExecutionHeartbeatSweeper`), fixed test isolation, fixed `ExecutionDispatchService` / `AssignmentRejectRequestDto` / `WorkerRegistryService`, and cleaned Worker AMQP exclusions (`WorkerApplication.java`). | **RESOLVED & VERIFIED** |
| **BLK-08** | **Nginx `/grafana/` SSO & Proxy Routing** | Fixed `$upstream_http_x_auth_user` (`AuthController`), removed trailing slash on `proxy_pass http://grafana_backend;`, and restricted external `/actuator/` to health probes (`403` on `/actuator/prometheus`). | **RESOLVED & VERIFIED** |
| **BLK-09** | **Unified Observability & Prometheus Scrape** | Reconciled `docker/observability/*` (`prometheus`, `loki`, `tempo`, `alloy`, `alertmanager`, `grafana`, `postgres-exporter:v0.17.1`, `redis_exporter`) and permitted `/actuator/prometheus` strictly on internal `management.server.port` (`8081`). | **RESOLVED & VERIFIED** |

### Priority P1 & Runtime Reconciliation Status
1. **Playwright Version Alignment**: `pom.xml`, `Dockerfile.worker` (`v1.49.0-noble`), and pre-extracted Node CLI (`-Dplaywright.cli.dir=/opt/openautomate/worker/playwright-driver`) aligned at `1.49.0`; bounded 10s capability launch probe (`WorkerCapabilityDetector`). Chromium & WebKit verified live in hardened `read_only`/`noexec` containers (`FIREFOX` fails closed in container headless SWGL within 10s without stalling boot).
2. **Worker Env & HTTPS Polling Architecture**: Workers operate via stateless HTTPS polling (`/api/v1/grid/...`, `OPENAUTOMATE_WORKER_*` env vars) with AMQP auto-configuration excluded cleanly (`0` AMQP references). Control Plane retains RabbitMQ outbox/inbox architecture.
3. **Host Agent (`DEP-02-P09-02..04`)**: Remains **intentionally deferred** (`HostAgentClient == null`, structured fail-closed warning `DEFERRED_DEPENDENCY [BLK-12 / DEP-02-P09-02..04]`); Phase 10 uses SSH + `systemd-run --user`.

---

## 3. Prerequisites Required Before Execution

1. **Repository Fixes Applied & Merged**: All remaining open blockers (`BLK-02`..`BLK-09`) and P1 config reconciliations implemented in code/Compose/Dockerfiles/Nginx/init scripts (`BLK-01` Compose manifest created & statically validated; runtime execution pending `BLK-02`–`BLK-09`).
2. **Clean CI Agent & Tooling (Jenkins)**: `OpenJDK-21`, `Maven-3.9.9`, `Node-20.x`, `docker`, `docker compose`, `trivy`, `promtool`, `alloy`, `flock`, `python3`, plus registry push access (`registry.cdac.in/openautomate/*`) and SSH trust (`deployer@egov-oam.pune.cdac.in`).
3. **AlmaLinux 10 VM Preconditions (Verified in Phase 11B)**:
   - Minimum `16 vCPU / 32 GB RAM` (throttled overcommit) or recommended `32 GB–64 GB RAM` & `250–500 GB NVMe` under `/data/open-automate/`.
   - Institutional TLS certs (`server.crt`, `server.key`, `ca.crt`) valid for `egov-oam.pune.cdac.in`.
   - `SELinux=Enforcing` and kernel `user.max_user_namespaces > 0`.
   - Administrator sign-off on Phase 11B inventory & Phase 11C disposable resource removal list.

---

## 4. Missing Implementation Inventory

| Component | Expected Contract | Current Repository State |
| :--- | :--- | :--- |
| **`docker/docker-compose.yml`** | Single canonical 16-container, 8-network Compose manifest (Phase 09 §6). | Present (`BLK-01` manifest implemented & statically validated via `docker compose config`; runtime execution blocked by `BLK-02`–`BLK-09`). |
| **Phase 09 Dockerfiles** | Java 21 non-root (`10001`) CP without browsers/frontend; Java 21 non-root (`10001`) Worker with `dumb-init` & Playwright aligned to `pom.xml`. | `Dockerfile.control-plane` & `Dockerfile.worker` remain outdated JDK 17 templates; worker runs as `root`. |
| **PostgreSQL Identity Bootstrap** | `01-init-identities.sh` creating `openautomate_migrator`, `openautomate_app`, `openautomate_exporter`. | Not present in repository. |
| **Worker Liveness File Writer** | Worker periodically touches `/tmp/worker-heartbeat.alive`. | Not implemented in `WorkerLifecycleManager.java`. |
| **`ROLE_DEV_ADMIN` Provisioner** | Sanctioned initial `ROLE_DEV_ADMIN` bootstrap path updating `platform_bootstrap_state` cleanly under DB privilege separation. | No endpoint/CLI calls `PlatformBootstrapStateService`; `openautomate_app` lacks `UPDATE` privilege on `platform_bootstrap_state`. |
| **Host Agent (`openautomate-host-agent`)** | mTLS daemon with SQLite `replay_journal.db` & `host-worker-ctl` (`DEP-02-P09-02..04`). | `HostAgentClient.java` interface only; zero implementation (Phase 10 uses SSH + `systemd-run --user` + `crash_reconcile.sh` instead). |
| **Worker AMQP Consumer & Drain Publisher** | Workers consume RabbitMQ quorum queues (`openautomate.execution.worker.*`) & publish `worker.drain_completed`. | Worker executes via HTTP polling (`WorkerControlPlaneClient`); `WorkerDrainPublisher` unused. |

---

## 5. Missing Test Evidence

1. **Real-Host Linux Integration of Phase 10 Orchestration**: `test_orchestrator_and_recovery.py` (`30/30`) and `test_verify_gates.py` (`41/41`) pass on macOS using local `flock`/`sleep`/`docker`/`ssh` shims (`PHASE-10-REGRESSION-EVIDENCE.md` §4), **not yet proven on AlmaLinux 10 with real systemd, real `docker compose`, SELinux, and real `openautomate-*` images**.
2. **Control Plane Executable WAR Container Boot Test**: Pending Phase 09 §15 #1 (`ROOT.war` under `eclipse-temurin:21-jre-jammy`).
3. **Fixing Broken Backend/Frontend Suites**: Backend `mvn test` (`2F/193E` on JDK 25; worker skipped) and `npx tsc --noEmit` (`12` errors) must turn completely green under `OpenJDK-21` + `Node-20.x` including Testcontainers integration tests (`Failsafe`).
4. **Live End-to-End Browser Smoke & Playwright Sandbox Test**: Unverified inside hardened non-root `read_only` Linux containers on AlmaLinux 10.
5. **Reproducible Load Test Baselines (`11I`) & Live Chaos Suites (`11J`)**: Zero measured performance benchmarks or live container fault-injection captures exist on the AlmaLinux 10 VM (`500` concurrent browser claim has zero empirical backing).

---

## 6. Manual Verification Requirements (Post-Remediation Execution)

The following steps **cannot** be automated purely by documentation or macOS unit shims and require operator/QA verification on the live AlmaLinux 10 VM:
1. Execute read-only Phase 11B inventory (`ss`, `systemctl`, `docker`, firewalld/nftables, TLS cert expiry, Jenkins host/container discovery).
2. Confirm resource ownership classification and execute resource-scoped Phase 11C cleanup without impacting unrelated workloads or reusable certs.
3. Verify `/data/open-automate/` POSIX UID/GID ownership, `restorecon -Rv` SELinux contexts, `.env.production` (`0600`), and `redis.conf` (`0640 root:999`).
4. Verify live `DOCKER-USER` firewall blocking on `br-worker-egress` (`enable_ipv6: false`, RFC1918/metadata/raw-53 drops) and host firewalld `openautomate-telemetry` rule (`172.25.0.10 -> 172.25.0.1:9100`).
5. Validate real Chromium sandboxed execution under UID `10001` with `user.max_user_namespaces > 0`, Grafana `auth_request` SSO, Prometheus + Loki + Tempo + Alertmanager webhook incident creation, `publish-host-inventory.sh`, live `k6` load tests, and live fault/rollback drills (`crash_reconcile.sh` + `openautomate-crash-reconcile.service`).

