# OpenAutomate — P0 Remediation: Remaining Blockers & Host Cutover Dependencies

> **Document Status**: Post-Remediation Sign-Off Ledger (`Phase 11 Revision 11B`)  
> **Repository P0 Code/Manifest Blockers Open**: **`0`** (`BLK-01`–`BLK-09` and live multi-container runtime integration defects remediated & locally verified)  
> **Explicitly Deferred Cross-Phase Items**: `1` (`HostAgentClient` / `openautomate-host-agent` mTLS daemon)  
> **Target AlmaLinux 10 Host Gates Pending Execution**: Phases `11B`–`11K` on `egov-oam.pune.cdac.in`

---

## 1. Explicitly Deferred Architectural Dependency (By Design)

| ID | Component / Reference | Current Fail-Closed Behavior | Impact & Governance |
| :--- | :--- | :--- | :--- |
| **DEP-02-P09-02..04 / XREF-07** | `HostAgentClient` interface / `openautomate-host-agent` daemon + SQLite `replay_journal.db` + mTLS handshake | No concrete implementation exists in the repository; Control Plane and workers run as unprivileged `10001:10001` containers with **zero** `/var/run/docker.sock` mount. On runaway execution timeout, `GridCancellationWatchdogService` (line 223) logs `DEFERRED_DEPENDENCY [BLK-12 / DEP-02-P09-02..04]` and fails closed (capacity retained). | Remote host-level hard-kill of wedged browser containers awaits a future phase or operator host action. Deployment/crash recovery uses Phase 10 SSH + `systemd-run --user` (`orchestrate_deploy.sh` + `crash_reconcile.sh`). |

---

## 2. Container Runtime Constraints & Platform Caveats Verified Locally

| Item | Observed Behavior | Operational Mitigation |
| :--- | :--- | :--- |
| **Headless Firefox in Hardened Containers (`cap_drop: ALL`, `read_only: true`)** | In `WorkerCapabilityDetector.isBrowserExecutable`, Firefox headless launch hits software-GL/sandbox failure inside hardened Linux containers. Added `.setTimeout(10_000)` so capability detection fails closed in `10s` instead of hanging `180s` at startup. | Workers register cleanly with **Chromium `130.0.6723.58` (rev `1148`)** and **WebKit `18.0` (rev `2104`)** `ONLINE`. Firefox container execution inside `cap_drop: ALL` / sandboxed containers requires `seccomp`/userns kernel evaluation on AlmaLinux 10 (`11G`) if Firefox grid runs are required. |
| **Host `openautomate-node-exporter` Scrape Target** | `prometheus.yml` scrapes `172.25.0.1:9100` (`openautomate-node-exporter`). In macOS Docker Desktop local qualification, all 7 in-stack scrape jobs reported `up`; `openautomate-node-exporter` reported `down` because it is a Linux host systemd daemon. | Expected in local Docker Desktop; must be installed, started, and permitted through `firewalld` zone `openautomate-telemetry` (`172.25.0.10 -> 172.25.0.1:9100`) on AlmaLinux 10 (`11D` / `11H`). |
| **Mac Dev vs. Canonical Compose Resource Overrides** | `docker/docker-compose.yml` preserves full Phase 09 resource reservations/limits (`7.45 / 26.50 vCPU`, `13,120 / 36,096 MiB`). Mac qualification used `docker/docker-compose.mac-dev.yml` for Docker Desktop memory/tmpfs tuning and macOS temp bind mounts. | Never deploy `docker/docker-compose.mac-dev.yml` to AlmaLinux 10; production/staging VM deployments must use `docker/docker-compose.yml` (via Phase 10 `docker-compose.release.yml`). |

---

## 3. Target AlmaLinux 10 Host Operational Gates Pending Operator Execution

These items **cannot** be completed on a local macOS workstation without accessing the target VM (`egov-oam.pune.cdac.in`):

1. **Phase 11B — Read-Only Host Inventory**: Capture `ss -tulpn`, `systemctl`, `docker ps -a`, `firewalld`/`nftables`, kernel `sysctl user.max_user_namespaces`, TLS cert expiry, and Jenkins co-location status without disturbing running workloads or host SSH/DNS.
2. **Phase 11C — Resource-Scoped Legacy Cleanup**: Remove strictly confirmed obsolete OpenAutomate containers/configs while preserving Jenkins, host certificates, SSH, and unrelated infrastructure.
3. **Phase 11D — Host Directory Tree, ACLs, Secrets & SELinux**: Create `/data/open-automate/...` directories with exact UID/GIDs (`70:70`, `999:999`, `101:101`, `472:472`, `65534:65534`, `10001:10001`), mode `0600` `.env.production` with fresh high-entropy credentials, mode `0640 root:999` `redis.conf` files, `server.{crt,key}` + `ca.crt` for `egov-oam.pune.cdac.in`, and verify `SELinux=Enforcing` (`restorecon -Rv` / `ausearch -m avc`).
4. **Phase 11E–11G — Target-Host Phase 10 Deployment & Real Systemd Activation**: Run `Jenkinsfile` build/Trivy/push -> `assemble_release_bundle.sh` -> detached `systemd-run --user` `orchestrate_deploy.sh` + `verify_gates.py` + `openautomate-crash-reconcile.service` on AlmaLinux 10; install `publish-host-inventory.sh` for Prometheus textfile metrics.
5. **Phase 11H — `br-wrk-egress` Firewall Egress Verification**: Install and verify `DOCKER-USER` / `nftables` rules on `br-wrk-egress` dropping RFC 1918, loopback, CGNAT, `169.254.0.0/16`, raw TCP/UDP port `53`, and IPv6 egress from worker containers.
6. **Phase 11I — Target-Host Load Testing (`k6` / Scenarios A–D)**: Execute load benchmarks directly on the AlmaLinux 10 VM to establish empirical capacity limits on the target hardware (replacing unverified legacy concurrency assumptions).
7. **Phase 11J — Target-Host Fault & Crash-Recovery Drill**: Verify host `orchestrate_deploy.sh` rollback and `crash_reconcile.sh` across real VM power/reboot recovery (`Window 1` / `Window 2`) using real `systemd` and `flock`.

