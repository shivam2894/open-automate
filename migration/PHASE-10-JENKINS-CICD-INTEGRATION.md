# OpenAutomate — Phase 10: Jenkins CI/CD Integration

> **Document Status**: Canonical Architecture Specification (Final Corrected Architecture Specification & Design Freeze)  
> **Document Revision**: Revision 10F  
> **Execution Mode**: APPROVED & AUTHORIZED FOR IMPLEMENTATION  
> **Target Baseline**: Java 21 LTS | Maven 3.9.9+ | Node.js 20 LTS | Docker 26+ / Compose v2.27+ | Testcontainers 1.20+ | Trivy 0.53+ | Prometheus promtool v3.13.5 | Grafana Alloy v1.21.3+  
> **Target Deployment Host**: AlmaLinux 10 (`egov-oam.pune.cdac.in`)  
> **Governing Deployment Contract**: `migration/PHASE-09-DOCKER-AND-DEPLOYMENT-ARCHITECTURE.md` (Final & Immutable)  

---

## 1. Executive Summary, CI/CD Architecture & Deployment Principles

Phase 10 specifies the authoritative enterprise Jenkins Declarative Pipeline (`Jenkinsfile`) for OpenAutomate. It unifies backend builds, frontend compilation, automated unit/slice testing, containerized integration testing with Testcontainers, vulnerability scanning, multi-stage image generation, secure remote deployment over SSH with strict host key pinning, detached remote supervisor orchestration, and automated post-deployment telemetry acceptance gating across five distinct subsystems with deterministic transactional rollback.

### Core CI/CD Invariants

1. **Zero Unchecked Deployments**: No artifact or container is deployed without passing unit tests, containerized integration tests against live infrastructure dependencies (PostgreSQL 18, RabbitMQ 3.13, Redis 7.2) via Testcontainers, and vulnerability scanning thresholds (Trivy).
2. **Immutable Image Digest Promotion**: Images are built, scanned, and pushed to the enterprise registry (`registry.cdac.in`). Deployments reference immutable `@sha256:...` digests captured at publication time. Target hosts never rebuild images from source (`--build` is strictly prohibited).
3. **Transaction-Safe Lifecycle & Rollback Fencing**: Deployment is governed by an authoritative 12-state transaction engine (`PRECHECK` $\to$ `STAGED` $\to$ `PREPARED` $\to$ `ACTIVATING` $\to$ `ACTIVE` $\to$ `VERIFYING` $\to$ `COMMITTED` / `ABORTED` / `ROLLING_BACK` $\to$ `ROLLED_BACK` / `ROLLBACK_FAILED` / `RECOVERY_REQUIRED`). Failures prior to production container activation terminate closed in `ABORTED` without touching running containers.
4. **Detached Remote Supervisor Execution**: Deployment execution on the target host is decoupled from the transient Jenkins SSH session via a local user systemd transient unit (`systemd-run`). An SSH disconnection does not terminate an active deployment, and Jenkins polls transaction status idempotently against an absolute 15-minute wall-clock deadline.
5. **Dual Concurrency Locking & Durable Lockout**: Concurrency is fenced by a transient kernel lock (`flock -x -n 200` on `/data/open-automate/.deploy.lock`) while executing, backed by a persistent file marker (`/data/open-automate/MAINTENANCE_LOCKOUT`) that blocks subsequent deployments if a rollback fails.
6. **Genuine Atomic Configuration & Release-State Management**: State files and Nginx site configurations are activated using atomic filesystem renames (`mv -Tf`) on temporary files or symlinks located within the same filesystem. Dual-file commit boundaries implement deterministic crash-recovery algorithms.
7. **Strict Frontend Storage Conformance**: Frontend assets strictly adhere to Phase 09's layout (`/data/open-automate/frontend/releases/<release-id>` symlinked via `/data/open-automate/frontend/current` into Nginx document root `/var/www/frontend/current` mounted via `/data/open-automate/frontend:/var/www/frontend:ro,z`).
8. **Phase 09 Nginx Mount Compatibility**: Nginx configuration releases reside within the mounted configuration directory tree (`/data/open-automate/nginx/conf.d/releases/${RELEASE_ID}/`), and activation atomically switches relative symlinks within `/data/open-automate/nginx/conf.d/`, ensuring all targets resolve seamlessly inside the container without mutating bind-mount contracts.
9. **Fail-Closed Quality & Telemetry Gates**: All mandatory gates fail closed. Suppression of failures via warning fallbacks (`|| echo ...` or `|| true`) is strictly prohibited. Acceptance gates structurally parse JSON responses, verify exact worker identities, validate timestamp freshness ($\le 30.0\text{s}$), and query real log/trace streams.
10. **Data & State Preservation**: Automated rollback never executes destructive database downgrade migrations, drops tables, or purges persistent PostgreSQL, RabbitMQ, Redis, or telemetry storage volumes.
11. **Decoupled Registry Tag Promotion**: Post-deployment promotion of the mutable `:latest` tag in Stage 11 operates outside the committed deployment transaction; promotion failures mark the Jenkins build `UNSTABLE` without triggering production rollback.

### Deployment Availability Guarantees & Operational SLA

The OpenAutomate production topology established in Phase 09 is a **single-host 16-container deployment across eight Docker bridge networks** on AlmaLinux 10 (`egov-oam.pune.cdac.in`).

In this single-host Docker Compose architecture:
- Container updates execute via in-place replacement: `docker compose -p openautomate -f <release-compose>.yml up -d --no-deps openautomate-control-plane openautomate-worker-1 openautomate-worker-2 openautomate-worker-3 openautomate-nginx`.
- When Docker recreates the `openautomate-control-plane` container, the existing container is stopped and removed, and the new container is instantiated.
- **Availability Reality**: This process incurs an illustrative switchover gap (typically 5–15 seconds, depending on JVM initialization, database migration checks, and Actuator readiness verification) before Nginx routes traffic to the healthy new container.
- **Specification Rule**: This deployment model is formally classified as **Controlled Single-Host Container Replacement with Health Checks and Rapid Automated Rollback**. It is **NOT** a zero-downtime rolling deployment.
- **Phase 11 Scope**: True zero-downtime deployment requires multi-node blue/green infrastructure, redundant Control Plane instances behind a dynamic load balancer, and connection-draining upstream proxies. That capability is deferred to Phase 11 (Clustering & High Availability) and must not be promised in Phase 10.

---

## 2. Authoritative Release Bundle Contract & Complete Dependency Inventory

The deployment bundle is a self-contained, cryptographically hashed release package generated on the Jenkins build agent and transferred to `/data/open-automate/staging/${RELEASE_ID}/`.

### Integrity Model & Cryptographic Trust Boundary

The release bundle uses a **Cryptographically Hashed Checksum-Verified Release Bundle** contract. Transport integrity is anchored by the SSH/SCP transport using strictly pinned host keys (`StrictHostKeyChecking=yes` with `/etc/jenkins/known_hosts`). All staged files and executable scripts are verified against `checksums.sha256` prior to preflight. Note that SHA-256 checksums provide cryptographic corruption and modification integrity detection across the staged files, but do not, by themselves, constitute an authenticated provenance mechanism or asymmetric digital signature; authenticity is anchored by the SSH transport with strict host key pinning and restricted deployment user credentials.

### Authoritative Release Staging Bundle Tree

```
staging_bundle/
├── release-manifest.json              # Release metadata, commit, build number, image digests
├── build.digests                      # Key=value digests (CP_DIGEST, WORKER_DIGEST)
├── docker-compose.release.yml         # Pinned Compose manifest (-p openautomate)
├── orchestrate_deploy.sh              # Transactional deploy & subordinate rollback orchestrator (0750)
├── crash_reconcile.sh                 # Host crash-state reconciler (verified & atomically installed to /data/open-automate/bin/, 0750)
├── verify_gates.py                    # Authoritative Python 3 acceptance testing script (0750)
├── checksums.sha256                   # SHA-256 checksums covering all staged files
├── nginx/
│   └── conf.d/
│       └── default.conf               # Phase 09 Section 9.1 ingress routing, security headers & SSL config
└── frontend/
    ├── index.html                     # Vite production entrypoint
    └── assets/
        ├── index.css
        └── index.js
```

### Complete Dependency Classification Inventory

| Asset Name | Dependency Classification | Canonical Path | Ownership & Permissions | Version / Contract |
| :--- | :--- | :--- | :--- | :--- |
| `release-manifest.json` | Required Release Asset | `staging/${RELEASE_ID}/release-manifest.json` | `deployer:openautomate` (0640) | JSON schema with commit SHA, digests, and asset inventory. |
| `build.digests` | Required Release Asset | `staging/${RELEASE_ID}/build.digests` | `deployer:openautomate` (0640) | Key-value definitions for `CP_DIGEST`, `WORKER_DIGEST`. |
| `docker-compose.release.yml` | Required Release Asset | `staging/${RELEASE_ID}/docker-compose.release.yml` | `deployer:openautomate` (0640) | Pinned image digests, Compose project `-p openautomate`. |
| `orchestrate_deploy.sh` | Required Release Asset | `staging/${RELEASE_ID}/orchestrate_deploy.sh` | `deployer:openautomate` (0750) | Transactional bash orchestrator with exit trap and supervisor integration. |
| `verify_gates.py` | Required Release Asset | `staging/${RELEASE_ID}/verify_gates.py` | `deployer:openautomate` (0750) | Standalone Python 3 acceptance verification engine. |
| `checksums.sha256` | Required Release Asset | `staging/${RELEASE_ID}/checksums.sha256` | `deployer:openautomate` (0640) | SHA-256 manifest covering all files in `staging_bundle/`. |
| `nginx/conf.d/` | Required Release Asset | `staging/${RELEASE_ID}/nginx/conf.d/` | `deployer:openautomate` (0750) | Production Nginx server blocks (`default.conf`). |
| `frontend/` | Required Release Asset | `staging/${RELEASE_ID}/frontend/` | `deployer:openautomate` (0750) | Production frontend distribution bundle. |
| `crash_reconcile.sh` | Release-Bundled & Atomically Host-Installed Utility | Staged: `staging/${RELEASE_ID}/crash_reconcile.sh`<br/>Host: `/data/open-automate/bin/crash_reconcile.sh` | `deployer:openautomate` (0750) | Verified via bundle checksum & contract version, atomically installed prior to activation. |
| `reconcile-devadmin.token` | Host Persistent Recovery Secret | `/data/open-automate/secrets/reconcile-devadmin.token` | `deployer:openautomate` (0600) | Owner-only (`0600`/`0400`) DevAdmin credential persisted across reboots for post-crash reconciler Gate 3/Comp 2 checks. |
| `openautomate-crash-reconcile.service` | Host Boot Recovery Unit | `/etc/systemd/system/openautomate-crash-reconcile.service` | `root:root` (0644) | Invokes `/data/open-automate/bin/crash_reconcile.sh --reconcile` after `docker.service` on boot. |
| `systemd-run` | Existing System Utility | `/usr/bin/systemd-run` | `root:root` (0755) | Systemd user service transient launcher. |
| `flock` / `python3` / `docker` | Existing System Utility | System PATH (`/usr/bin`) | `root:root` (0755) | Base operating system execution utilities. |

---

## 3. Transaction Lifecycle, Crash-Consistent Commit & Failure-Path Matrix

### 12-State Transaction Lifecycle State Machine

```mermaid
stateDiagram-v2
    [*] --> PRECHECK: Bundle Transferred
    PRECHECK --> STAGED: Checksums & Syntax OK
    STAGED --> PREPARED: Images Pre-Pulled & Disk Space OK
    PREPARED --> ACTIVATING: Lock Acquired & Activation Begun
    ACTIVATING --> ACTIVE: Containers Recreated & Symlinks Swung
    ACTIVE --> VERIFYING: Nginx Reloaded & Ingress Verified
    VERIFYING --> COMMITTED: All 5 Acceptance Gates Pass
    PRECHECK --> ABORTED: Checksum / File Missing
    STAGED --> ABORTED: Compose Syntax Error
    PREPARED --> ABORTED: Image Pull / Disk Error
    ACTIVATING --> ROLLING_BACK: Activation / Container Recreation Fails
    ACTIVE --> ROLLING_BACK: Nginx Reload / Ingress Fails
    VERIFYING --> ROLLING_BACK: Gate Fails / Timeout
    ROLLING_BACK --> ROLLED_BACK: Rollback Health Verified
    ROLLING_BACK --> ROLLBACK_FAILED: Rollback Verification Fails
    ROLLING_BACK --> RECOVERY_REQUIRED: Unrecoverable Error
    COMMITTED --> [*]: Irrevocably Committed
    ABORTED --> [*]: Discard Staging & Exit 1
    ROLLED_BACK --> [*]: Alert & Exit 1
    ROLLBACK_FAILED --> [*]: Lockout Marker Created & Freeze
    RECOVERY_REQUIRED --> [*]: Lockout Marker Created & Freeze
```

### Authoritative 12-State Lifecycle Specifications

| State Name | Entry Condition | Permitted Operations | Success Transition | Failure Transition | Prod Modified? | Rollback Required? | Operator Needed? |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **`PRECHECK`** | Bundle transfer completed | File existence check, `sha256sum -c` | `STAGED` | `ABORTED` | **NO** | **NO** | No |
| **`STAGED`** | Checksums verified | Compose syntax validation, offline Nginx dry-run | `PREPARED` | `ABORTED` | **NO** | **NO** | No |
| **`PREPARED`** | Compose syntax OK | Registry auth, image digest pre-pull, disk space check | `ACTIVATING` | `ABORTED` | **NO** | **NO** | No |
| **`ACTIVATING`**| Lock acquired, pre-pull OK | Sync Nginx configs, swing frontend symlink, `compose up` | `ACTIVE` | `ROLLING_BACK` | **YES** | **YES** | No |
| **`ACTIVE`** | Containers recreated | Nginx reload, external ingress connectivity test | `VERIFYING` | `ROLLING_BACK` | **YES** | **YES** | No |
| **`VERIFYING`** | Ingress reachable | Execute `verify_gates.py` across 5 acceptance gates | `COMMITTED` | `ROLLING_BACK` | **YES** | **YES** | No |
| **`COMMITTED`** | All 5 gates PASS | Atomically rename `current_release.json`, exit 0 | Terminal | None | **YES** | **NO** | No |
| **`ABORTED`** | Pre-activation failure | Clean staging directory, release lock, exit 1 | Terminal | None | **NO** | **NO** | No |
| **`ROLLING_BACK`**| Post-activation failure | Revert symlinks, restore Nginx, recreate previous Compose | `ROLLED_BACK` | `ROLLBACK_FAILED`| **YES** | Underway | No |
| **`ROLLED_BACK`**| Prior health verified | Atomically restore previous pointers, record audit | Terminal | None | **YES** | Done | No |
| **`ROLLBACK_FAILED`**| Rollback health failed | Create `/data/open-automate/MAINTENANCE_LOCKOUT`, exit 2 | Terminal | None | **YES** | FAILED | **YES** |
| **`RECOVERY_REQUIRED`**| Inconsistent crash state | Create `/data/open-automate/MAINTENANCE_LOCKOUT`, exit 2 | Terminal | None | **YES** | Blocked | **YES** |

### Complete Operation Failure-Path Matrix

| Operation | State | Failure Detection | Automated Recovery Action | Result State | Production Impact |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Bundle Staging & Unpacking** | `PRECHECK` | Missing file / checksum error | Discard staging directory; exit 1 | `ABORTED` | None; active release remains untouched. |
| **Compose Syntax & Dry-Run** | `STAGED` | `compose config -q` non-zero | Discard staging directory; exit 1 | `ABORTED` | None; active release remains untouched. |
| **Image Pre-Pull Verification**| `PREPARED` | `docker pull` fails / digest missing | Discard staging directory; exit 1 | `ABORTED` | None; active release remains untouched. |
| **Nginx Config Activation** | `ACTIVATING` | Symlink swap or config test fails | Revert Nginx symlinks; execute rollback | `ROLLING_BACK` | Nginx configs restored to prior release. |
| **Container Replacement** | `ACTIVATING` | `docker compose up -d` non-zero | Revert to previous Compose manifest | `ROLLING_BACK` | Active containers reverted to prior release. |
| **Frontend Symlink Cutover** | `ACTIVE` | `mv -Tf` fails on symlink | Revert symlink to `releases/${PREV_ID}` | `ROLLING_BACK` | Frontend symlink restored to prior release. |
| **Nginx Live Reload** | `ACTIVE` | `nginx -s reload` fails | Revert Nginx symlinks, reload Nginx | `ROLLING_BACK` | Nginx configs restored to prior release. |
| **Control Plane Readiness** | `VERIFYING` | HTTP $\ne 200$ or `status != UP` | Execute Subordinate Rollback | `ROLLING_BACK` | Full rollback of containers, configs, symlinks. |
| **Prometheus Core Scrapes** | `VERIFYING` | Core scrape job unhealthy | Execute Subordinate Rollback | `ROLLING_BACK` | Full rollback of containers, configs, symlinks. |
| **Worker Grid Registry** | `VERIFYING` | Worker missing / status $\ne$ ONLINE | Execute Subordinate Rollback | `ROLLING_BACK` | Full rollback of containers, configs, symlinks. |
| **Loki Log Ingestion** | `VERIFYING` | Release log line missing / stale | Execute Subordinate Rollback | `ROLLING_BACK` | Full rollback of containers, configs, symlinks. |
| **Tempo Trace Ingestion** | `VERIFYING` | Release trace not retrievable | Execute Subordinate Rollback | `ROLLING_BACK` | Full rollback of containers, configs, symlinks. |
| **Subordinate Rollback Failure**| `ROLLING_BACK`| Restored containers unhealthy | Create `MAINTENANCE_LOCKOUT`; alert P1 | `ROLLBACK_FAILED` | System in MAINTENANCE; operator recovery needed. |

### Deterministic Crash Consistency at Commit Boundaries

The release manifest (`current_release.json`) and transaction state (`transactions/${TX_ID}.json`) reside in separate files. To guarantee crash consistency across host reboots or power loss:

1. **Window 1: Crash before `current_release.json` update**:
   - Condition: Containers are running new images, transaction state is non-terminal (`PRECHECK`..`ROLLING_BACK`), and `current_release.json` either points to the previous release or is missing while `.committed_release.snapshot` exists.
   - Recovery: When `current_release.json` is missing during Window 1, `crash_reconcile.sh` acquires the exclusive `.deploy.lock`, validates `.committed_release.snapshot` (regular file, JSON schema, `status == "COMMITTED"`, canonical `releaseId`, immutable `@sha256` Control Plane/Worker digests, Stage 7 metadata if present, and matching release manifest/SHA-256 checksum evidence under `releases/${SNAP_ID}/`), and verifies a corresponding valid, non-terminal interrupted Window 1 transaction record (`PRECHECK`..`ROLLING_BACK`, `txId == tx-${TX_RELEASE_ID}`, `TX_RELEASE_ID != SNAP_ID`, and `previousReleaseId == SNAP_ID`). If the transaction record is absent, corrupt, terminal (`COMMITTED`/`ROLLED_BACK`/`ABORTED`), or inconsistent, it establishes `RECOVERY_REQUIRED`, durably engages `MAINTENANCE_LOCKOUT`, and exits `2` without treating container state as sufficient recovery proof. When both snapshot and interrupted transaction validate cleanly, it atomically restores `current_release.json` from the snapshot with readback verification, derives `COMMITTED_RELEASE_ID`, executes full automated rollback of containers, Nginx symlinks, and frontend symlinks back to `COMMITTED_RELEASE_ID`, runs all 5 rollback verification components, and marks `ROLLED_BACK` (or `RECOVERY_REQUIRED` / `ROLLBACK_FAILED` + `MAINTENANCE_LOCKOUT` + `exit 2` on failure). `current_release.json.prev` is **never** used as a fallback for Window 1.
2. **Window 2: Crash after `current_release.json` update, but before transaction file update**:
   - Condition: `current_release.json` already points to new release (`TX_RELEASE_ID == COMMITTED_RELEASE_ID`), `current_release.json.prev` was written with Stage 7 commit-boundary metadata, but transaction state has not yet recorded `COMMITTED`.
   - Recovery (Passing Path): The reconciliation utility verifies running container digests match `current_release.json`, locates the validated DevAdmin credential (`--devadmin-token-file`, volatile runtime token, or post-reboot `/data/open-automate/secrets/reconcile-devadmin.token`), and executes `verify_gates.py`. Upon passing (`exit 0`), it reconciles the transaction state to `COMMITTED`.
   - Recovery (Failure Path — Controlled Manual Recovery / Option B): If container digests drift or `verify_gates.py` fails after Stage 7 commit, Window 2 does **NOT** automatically roll back containers, Nginx, or frontend assets. Instead, it strictly validates the Stage 7 `.prev` commit boundary, SHA-256 checksum, schema, and `previousReleaseId` identity; if `.prev` is verified, it atomically restores `current_release.json` from `.prev` as the manual recovery baseline (otherwise preserves `current_release.json` untouched), marks the transaction `RECOVERY_REQUIRED`, durably establishes `MAINTENANCE_LOCKOUT`, and exits `2` for controlled operator resolution.
3. **Window 3: Crash after transaction state update**:
   - Condition: Both files committed. Release is `COMMITTED`.
4. **Window 4: Crash after commit but before Jenkins polls result**:
   - Condition: Production is live. Jenkins reconnects, polls transaction file, reads `COMMITTED`, and reports pipeline success.

### Power-Loss Durability Guarantees

To guarantee power-loss durability for transaction states (`transactions/${TX_ID}.json`) and the committed release manifest (`current_release.json`), all orchestrator and recovery updates follow the strict write-sync-rename-sync pattern:
1. Write JSON content to a temporary file (`${target}.tmp.$$`) on the same filesystem.
2. Flush file buffers to physical storage using `sync` (or `fsync`).
3. Atomically replace the target file via POSIX `mv -f` (rename).
4. Flush the parent directory (`sync $(dirname ${target})`) to guarantee that directory entry mutations survive abrupt host reboot or power loss.

### Crash Reconciliation Locking & Recovery Preconditions

The crash recovery utility (`crash_reconcile.sh`) enforces strict concurrency fencing and recovery preconditions:
1. **Deployment Locking**: Acquires the same non-blocking exclusive deployment lock (`flock -x -n 200` on `/data/open-automate/.deploy.lock`) as the orchestrator to ensure recovery never collides with an active deployment.
2. **Maintenance Lockout Fencing**: If `/data/open-automate/MAINTENANCE_LOCKOUT` exists, automated reconciliation fails closed with exit code 2.
3. **Artifact Precondition Validation**: In Window 1 rollback, verifies that previous compose manifests, versioned Nginx configurations, and frontend assets exist before attempting restoration; if any asset is missing, enters `RECOVERY_REQUIRED` and engages maintenance lockout.
4. **5-Component Verification**: Following container recreation, executes the complete 5-component rollback verification protocol before declaring `ROLLED_BACK`.
5. **Corrupt Record Defense**: Empty or malformed transaction records transition to `RECOVERY_REQUIRED` with lockout engaged. Terminal transactions never modify running releases.
6. **Lockout Clearance & Audited Emergency Override**:
   - **Normal Clearance (`crash_reconcile.sh --clear-lockout`)**: Acquires `.deploy.lock`, refuses clearance if any non-terminal (`PENDING`..`ROLLING_BACK`) or corrupt transaction exists, validates `current_release.json` digests match running Control Plane & all 3 Worker containers, verifies strict TLS readiness & HTTPS ingress, unlinks `MAINTENANCE_LOCKOUT` + `os.fsync`s parent directory `/data/open-automate`, and updates any failed transaction to resolved `OPERATOR_VERIFIED_RECOVERY`. If directory `open`/`fsync` OR transaction-resolution persistence fails, [`restore_lockout_marker_from_backup`](scripts/deployment/crash_reconcile.sh) executes temp-create, write, `fsync`, `chmod`, `os.replace`, `dir_open`, and `dir_fsync` without error suppression — exiting `1` only when durable restoration is verified on disk, or emitting `CRITICAL` and exiting `2` if any restoration step fails.
   - **Emergency Override (`--clear-lockout --emergency-override --operator <ID> --reason "<REASON>"`)**: Bare `--force` is prohibited (`exit 40`). Emergency override requires explicit non-automation operator identity (`^[a-zA-Z0-9._@-]{2,64}$`) and descriptive reason (`>= 10` chars), is blocked if invoked from Jenkins or systemd environments, **never** bypasses `.deploy.lock` or active/corrupt transaction blocks, durably writes an audit record under `/data/open-automate/audit/lockout-override-<ts>-<pid>.json` enumerating all bypassed recovery checks (`current_release_manifest_validation`, `container_image_digest_verification`, `strict_tls_control_plane_readiness`, `strict_tls_frontend_ingress_probe`), removes `MAINTENANCE_LOCKOUT` with durable directory `fsync`, and marks resolved failure records `EMERGENCY_LOCKOUT_OVERRIDE` (`verificationBypassed: true`).

---

## 4. Phase 09 Nginx Mount Compatibility & Genuine Atomic Activation

### Phase 09 Bind Mount Contract

Phase 09 establishes the container volume mounts for `openautomate-nginx`:
```yaml
volumes:
  - /data/open-automate/nginx/conf.d:/etc/nginx/conf.d:ro,z
  - /data/open-automate/nginx/certs:/etc/nginx/certs:ro,z
  - /data/open-automate/frontend:/var/www/frontend:ro,z
```

### Self-Contained Atomic Directory Structure

To ensure relative symlinks resolve correctly inside the container while preserving Phase 09's bind mount:
1. Versioned Nginx configuration releases reside within a subfolder of the mounted directory:
   - Host path: `/data/open-automate/nginx/conf.d/releases/${RELEASE_ID}/`
   - Container path: `/etc/nginx/conf.d/releases/${RELEASE_ID}/`
2. Active site configurations reside at `/data/open-automate/nginx/conf.d/` as relative symlinks matching the exact release inventory (including `default.conf`):
   - `default.conf -> releases/${RELEASE_ID}/default.conf`
3. Symlink switching is performed atomically via temporary symlink creation, POSIX rename (`os.replace` / `mv -Tf`), and parent-directory `fsync`:
   ```bash
   ln -sfn "releases/${RELEASE_ID}/default.conf" "/data/open-automate/nginx/conf.d/default.conf.tmp.$$"
   mv -Tf "/data/open-automate/nginx/conf.d/default.conf.tmp.$$" "/data/open-automate/nginx/conf.d/default.conf"
   ```
   While POSIX filesystems do not support a single syscall to switch multiple independent file symlinks as one atomic configuration-set operation, Nginx only evaluates configuration upon receiving an explicit reload signal (`nginx -s reload`). Thus, the complete configuration set takes effect atomically at Nginx reload time, once all symlinks have been switched.
4. Inside the container, `/etc/nginx/conf.d/default.conf` points to `releases/${RELEASE_ID}/default.conf`, which resolves to `/etc/nginx/conf.d/releases/${RELEASE_ID}/default.conf`. Both files exist within the mounted volume!
5. Previous releases remain intact in `/data/open-automate/nginx/conf.d/releases/${PREV_RELEASE_ID}/` and are never deleted prior to deployment commitment. Rollback simply points symlinks back to the prior release.

---

## 5. Detached Remote Supervisor Architecture & Idempotent Polling

### Idempotent Submission Protocol

Before launching `systemd-run`, the submission wrapper checks `/data/open-automate/transactions/${TX_ID}.json`:
```bash
TX_RECORD="/data/open-automate/transactions/${TX_ID}.json"

if [ -f "${TX_RECORD}" ]; then
    CURRENT_STATE=$(python3 -c "import json; print(json.load(open('${TX_RECORD}')).get('state', 'UNKNOWN'))" 2>/dev/null || echo "CORRUPT")
    case "${CURRENT_STATE}" in
        PRECHECK|STAGED|PREPARED|ACTIVATING|ACTIVE|VERIFYING|ROLLING_BACK)
            echo "ALREADY_RUNNING:${TX_ID}:${CURRENT_STATE}"
            exit 0
            ;;
        COMMITTED|ROLLED_BACK|ABORTED)
            echo "TERMINAL:${TX_ID}:${CURRENT_STATE}"
            exit 0
            ;;
        ROLLBACK_FAILED|RECOVERY_REQUIRED|CORRUPT)
            echo "ERROR: Transaction in unrecoverable state: ${CURRENT_STATE}"
            exit 2
            ;;
    esac
fi

# Launch detached transient unit
systemd-run --user --unit="openautomate-deploy-${RELEASE_ID}" \
            --remain-after-exit \
            --setenv=RELEASE_ID="${RELEASE_ID}" \
            --setenv=DEVADMIN_TOKEN_FILE="/run/user/$(id -u deployer)/deploy-${TX_ID}.token" \
            /data/open-automate/staging/${RELEASE_ID}/orchestrate_deploy.sh "${RELEASE_ID}"
```

### Reliable Polling with Absolute 15-Minute Deadline

```bash
DEADLINE_EPOCH=$(( $(date +%s) + 900 ))
CONSECUTIVE_SSH_ERRORS=0
MAX_SSH_ERRORS=6
DEPLOY_COMMITTED=0

while [ $(date +%s) -lt $DEADLINE_EPOCH ]; do
    STATUS_JSON=$(ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile="${SSH_KNOWN_HOSTS}" \
        "${DEPLOY_USER}@${TARGET_HOST}" \
        "cat ${DEPLOY_BASE_PATH}/transactions/${TX_ID}.json 2>/dev/null" || echo "SSH_TRANSPORT_ERROR")

    if [ "$STATUS_JSON" = "SSH_TRANSPORT_ERROR" ]; then
        CONSECUTIVE_SSH_ERRORS=$((CONSECUTIVE_SSH_ERRORS + 1))
        if [ $CONSECUTIVE_SSH_ERRORS -ge $MAX_SSH_ERRORS ]; then
            echo "ERROR: Exceeded 6 consecutive SSH transport errors to ${TARGET_HOST}!"
            exit 1
        fi
        sleep 5
        continue
    fi
    CONSECUTIVE_SSH_ERRORS=0

    CURRENT_STATE=$(python3 -c "import json, sys; print(json.loads(sys.argv[1]).get('state', 'PENDING'))" "$STATUS_JSON" 2>/dev/null || echo "CORRUPT")
    echo "[$(date -u +"%Y-%m-%dT%H:%M:%SZ")] Transaction [${TX_ID}] State: ${CURRENT_STATE}"

    case "$CURRENT_STATE" in
        COMMITTED)
            echo "Deployment Transaction COMMITTED successfully."
            DEPLOY_COMMITTED=1
            break
            ;;
        ROLLED_BACK)
            echo "Deployment transaction failed acceptance gates. Subordinate rollback was verified."
            exit 1
            ;;
        ABORTED)
            echo "Deployment transaction aborted during preflight. Production unaffected."
            exit 1
            ;;
        ROLLBACK_FAILED|RECOVERY_REQUIRED|CORRUPT)
            echo "CRITICAL: Transaction in unrecoverable state: ${CURRENT_STATE}! Maintenance lockout engaged."
            exit 2
            ;;
        PENDING|PRECHECK|STAGED|PREPARED|ACTIVATING|ACTIVE|VERIFYING|ROLLING_BACK)
            sleep 5
            ;;
        *)
            echo "WARNING: Unexpected state: ${CURRENT_STATE}"
            sleep 5
            ;;
    esac
done

if [ $DEPLOY_COMMITTED -ne 1 ]; then
    echo "ERROR: Deployment transaction exceeded absolute 15-minute deadline!"
    exit 1
fi
```

---

## 6. Complete Declarative Jenkinsfile Specification

```groovy
pipeline {
    agent {
        label 'docker-maven-node-agent'
    }

    options {
        timeout(time: 60, unit: 'MINUTES')
        buildDiscarder(logRotator(numToKeepStr: '30', artifactNumToKeepStr: '10'))
        disableConcurrentBuilds()
        ansiColor('xterm')
    }

    environment {
        JAVA_HOME = tool 'OpenJDK-21'
        MAVEN_HOME = tool 'Maven-3.9.9'
        NODE_HOME = tool 'Node-20.x'
        PATH = "${JAVA_HOME}/bin:${MAVEN_HOME}/bin:${NODE_HOME}/bin:${env.PATH}"
        
        // Registry Configuration
        DOCKER_REGISTRY_HOST = 'registry.cdac.in'
        DOCKER_REGISTRY_NAMESPACE = 'openautomate'
        DOCKER_REGISTRY_CREDS_ID = 'openautomate-docker-registry-creds'
        
        // Target Deployment VM
        TARGET_HOST = 'egov-oam.pune.cdac.in'
        DEPLOY_USER = 'deployer'
        DEPLOY_BASE_PATH = '/data/open-automate'
        SSH_KNOWN_HOSTS = '/etc/jenkins/known_hosts'
        SSH_KEY_ID = 'openautomate-vm-deploy-ssh-key'
        DEPLOY_API_TOKEN_ID = 'openautomate-deploy-devadmin-pat'
        
        // Release Identifiers
        GIT_SHORT_SHA = "${env.GIT_COMMIT.take(7)}"
        RELEASE_ID = "release-${env.BUILD_TIMESTAMP ?: new Date().format('yyyyMMdd')}-${GIT_SHORT_SHA}-b${env.BUILD_NUMBER}"
        IMAGE_TAG = "${GIT_SHORT_SHA}-b${env.BUILD_NUMBER}"
        TX_ID = "tx-${RELEASE_ID}"
        
        // Pipeline Transaction State
        DEPLOYMENT_STATE = 'NOT_STARTED'
    }

    stages {
        stage('Toolchain & Pre-Flight Validation') {
            steps {
                sh '''
                    echo "=== [Stage 1] Validating Build Environment & Toolchains ==="
                    java -version
                    mvn -version
                    node --version
                    npm --version
                    docker --version
                    docker compose version
                    trivy --version
                    promtool --version
                    alloy --version
                '''
            }
        }

        stage('Static Analysis & Vulnerability Gates') {
            parallel {
                stage('Backend Static Analysis') {
                    steps {
                        sh 'mvn checkstyle:check spotbugs:check -B'
                    }
                }
                stage('Frontend Lint & Typecheck') {
                    steps {
                        dir('frontend') {
                            sh 'npm ci'
                            sh 'npm run lint'
                            sh 'npm run typecheck'
                        }
                    }
                }
                stage('Filesystem Dependency & Secret Scan') {
                    steps {
                        sh '''
                            trivy fs --severity HIGH,CRITICAL \
                                     --scanners vuln,secret,config \
                                     --ignore-unfixed \
                                     --exit-code 1 .
                        '''
                    }
                }
            }
        }

        stage('Backend Unit & Slice Tests (Surefire)') {
            steps {
                sh 'mvn clean test -B -DforkCount=2 -DreuseForks=true'
            }
            post {
                always {
                    junit testResults: '**/target/surefire-reports/*.xml', allowEmptyResults: false
                }
            }
        }

        stage('Containerized Integration Tests (Failsafe)') {
            steps {
                sh 'mvn failsafe:integration-test failsafe:verify -B'
            }
            post {
                always {
                    junit testResults: '**/target/failsafe-reports/*.xml', allowEmptyResults: false
                }
            }
        }

        stage('Frontend Vitest & Bundling') {
            steps {
                dir('frontend') {
                    sh 'npm test -- --run'
                    sh 'npm run build'
                }
            }
        }

        stage('Observability Rule & Pipeline Validation') {
            steps {
                sh '''
                    echo "=== [Stage 6] Validating Workspace Observability Configurations ==="
                    promtool check rules \
                        deployment/observability/prometheus/recording_rules.yml \
                        deployment/observability/prometheus/alert_rules.yml
                    promtool check config deployment/observability/prometheus/prometheus.yml
                    promtool test rules deployment/observability/prometheus/rules_test.yml
                    alloy fmt --check deployment/observability/alloy/config.alloy
                    alloy run --dry-run deployment/observability/alloy/config.alloy
                '''
            }
        }

        stage('Image Build & Container Security Scan') {
            steps {
                sh '''
                    echo "=== [Stage 7] Building Control Plane Image ==="
                    docker build -t "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/control-plane:${IMAGE_TAG}" \
                                 -f docker/Dockerfile.control-plane .

                    echo "=== Building Worker Image ==="
                    docker build -t "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/worker:${IMAGE_TAG}" \
                                 -f docker/Dockerfile.worker .

                    echo "=== Scanning Built Images with Trivy ==="
                    trivy image --severity HIGH,CRITICAL --ignore-unfixed --exit-code 1 \
                                "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/control-plane:${IMAGE_TAG}"
                    trivy image --severity HIGH,CRITICAL --ignore-unfixed --exit-code 1 \
                                "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/worker:${IMAGE_TAG}"
                '''
            }
        }

        stage('Registry Publication & Digest Capture') {
            when { branch 'main' }
            steps {
                withCredentials([usernamePassword(credentialsId: DOCKER_REGISTRY_CREDS_ID, usernameVariable: 'REG_USER', passwordVariable: 'REG_PASS')]) {
                    sh '''
                        set +x
                        trap 'docker logout "$DOCKER_REGISTRY_HOST" >/dev/null 2>&1 || true' EXIT INT TERM
                        printf '%s' "$REG_PASS" | docker login "$DOCKER_REGISTRY_HOST" -u "$REG_USER" --password-stdin
                        set -x
                        
                        docker push "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/control-plane:${IMAGE_TAG}"
                        docker push "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/worker:${IMAGE_TAG}"
                        
                        CP_DIGEST=$(docker inspect --format='{{index .RepoDigests 0}}' "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/control-plane:${IMAGE_TAG}")
                        WORKER_DIGEST=$(docker inspect --format='{{index .RepoDigests 0}}' "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/worker:${IMAGE_TAG}")
                        
                        echo "CP_DIGEST=${CP_DIGEST}" > build.digests
                        echo "WORKER_DIGEST=${WORKER_DIGEST}" >> build.digests
                        echo "RELEASE_ID=${RELEASE_ID}" >> build.digests
                        echo "IMAGE_TAG=${IMAGE_TAG}" >> build.digests
                    '''
                }
            }
        }

        stage('Remote Staging & Bundle Transfer') {
            when { branch 'main' }
            steps {
                sshagent([SSH_KEY_ID]) {
                    sh '''
                        echo "=== [Stage 9] Assembling Release Staging Bundle: ${RELEASE_ID} ==="
                        scripts/deployment/assemble_release_bundle.sh "${RELEASE_ID}" "${IMAGE_TAG}"
                        
                        ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile="${SSH_KNOWN_HOSTS}" \
                            "${DEPLOY_USER}@${TARGET_HOST}" "mkdir -p -m 750 ${DEPLOY_BASE_PATH}/staging/${RELEASE_ID}"
                        
                        scp -o StrictHostKeyChecking=yes -o UserKnownHostsFile="${SSH_KNOWN_HOSTS}" -r \
                            target/staging_bundle/* \
                            "${DEPLOY_USER}@${TARGET_HOST}:${DEPLOY_BASE_PATH}/staging/${RELEASE_ID}/"
                        
                        ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile="${SSH_KNOWN_HOSTS}" \
                            "${DEPLOY_USER}@${TARGET_HOST}" \
                            "chmod 0750 ${DEPLOY_BASE_PATH}/staging/${RELEASE_ID}/orchestrate_deploy.sh ${DEPLOY_BASE_PATH}/staging/${RELEASE_ID}/verify_gates.py ${DEPLOY_BASE_PATH}/staging/${RELEASE_ID}/crash_reconcile.sh"
                    '''
                }
            }
        }

        stage('Transactional Deployment & Telemetry Gates') {
            when { branch 'main' }
            steps {
                withCredentials([string(credentialsId: DEPLOY_API_TOKEN_ID, variable: 'DEVADMIN_TOKEN')]) {
                    sshagent([SSH_KEY_ID]) {
                        sh '''
                            set +x
                            # Check transaction idempotency FIRST before transferring credentials or launching supervisor
                            TX_RECORD="${DEPLOY_BASE_PATH}/transactions/${TX_ID}.json"
                            if ! CHECK_OUTPUT=$(ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile="${SSH_KNOWN_HOSTS}" \
                                "${DEPLOY_USER}@${TARGET_HOST}" \
                                "if [ -f '${TX_RECORD}' ]; then
                                    python3 -c \\\"import json; print(json.load(open('${TX_RECORD}')).get('state', 'UNKNOWN'))\\\" 2>/dev/null || echo 'CORRUPT'
                                 else
                                    echo 'NOT_EXISTS'
                                 fi"); then
                                echo "ERROR: Initial SSH transaction-state lookup failed for ${TARGET_HOST}!" >&2
                                exit 1
                            fi

                            case "${CHECK_OUTPUT}" in
                                COMMITTED)
                                    echo "Transaction [${TX_ID}] is already COMMITTED. No deployment action taken."
                                    exit 0
                                    ;;
                                ROLLED_BACK|ABORTED)
                                    echo "Transaction [${TX_ID}] previously concluded in terminal state: ${CHECK_OUTPUT}."
                                    exit 1
                                    ;;
                                ROLLBACK_FAILED|RECOVERY_REQUIRED|CORRUPT)
                                    echo "CRITICAL: Transaction [${TX_ID}] in unrecoverable state: ${CHECK_OUTPUT}! Failing closed."
                                    exit 2
                                    ;;
                                PRECHECK|STAGED|PREPARED|ACTIVATING|ACTIVE|VERIFYING|ROLLING_BACK)
                                    echo "Transaction [${TX_ID}] is actively progressing (${CHECK_OUTPUT}). Attaching to monitor."
                                    ;;
                                NOT_EXISTS)
                                    if ! printf '%s\n' "$DEVADMIN_TOKEN" | ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile="${SSH_KNOWN_HOSTS}" \
                                        "${DEPLOY_USER}@${TARGET_HOST}" \
                                        "TOKEN_DIR=\\\"/run/user/\\\$(id -u ${DEPLOY_USER})\\\" && \
                                         mkdir -p -m 700 \\\"\\\${TOKEN_DIR}\\\" && \
                                         TOKEN_TMP=\\\"\\\${TOKEN_DIR}/deploy-${TX_ID}.token.tmp.\\\$\\\$\\\" && \
                                         TOKEN_FINAL=\\\"\\\${TOKEN_DIR}/deploy-${TX_ID}.token\\\" && \
                                         (umask 077 && cat > \\\"\\\${TOKEN_TMP}\\\") && \
                                         chmod 0600 \\\"\\\${TOKEN_TMP}\\\" && \
                                         mv -f \\\"\\\${TOKEN_TMP}\\\" \\\"\\\${TOKEN_FINAL}\\\""; then
                                        echo "ERROR: Failed transferring ephemeral deployer token to ${TARGET_HOST}!" >&2
                                        exit 1
                                    fi
                                    set -x

                                    echo "Submitting new detached transaction unit openautomate-deploy-${RELEASE_ID}..."
                                    if ! ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile="${SSH_KNOWN_HOSTS}" \
                                        "${DEPLOY_USER}@${TARGET_HOST}" \
                                        "systemd-run --user --unit=openautomate-deploy-${RELEASE_ID} \
                                                     --remain-after-exit \
                                                     --setenv=RELEASE_ID='${RELEASE_ID}' \
                                                     --setenv=DEVADMIN_TOKEN_FILE=\"/run/user/\$(id -u ${DEPLOY_USER})/deploy-${TX_ID}.token\" \
                                                     ${DEPLOY_BASE_PATH}/staging/${RELEASE_ID}/orchestrate_deploy.sh '${RELEASE_ID}'"; then
                                        echo "ERROR: Failed submitting detached supervisor systemd-run unit on ${TARGET_HOST}!" >&2
                                        exit 1
                                    fi
                                    ;;
                                *)
                                    echo "CRITICAL: Unexpected initial transaction lookup response: '${CHECK_OUTPUT}'!" >&2
                                    exit 2
                                    ;;
                            esac
                            set -x

                            # 15-minute polling loop with absolute deadline
                            DEADLINE_EPOCH=$(( $(date +%s) + 900 ))
                            CONSECUTIVE_SSH_ERRORS=0
                            DEPLOY_COMMITTED=0

                            while [ $(date +%s) -lt $DEADLINE_EPOCH ]; do
                                STATUS_JSON=$(ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile="${SSH_KNOWN_HOSTS}" \
                                    "${DEPLOY_USER}@${TARGET_HOST}" \
                                    "cat ${DEPLOY_BASE_PATH}/transactions/${TX_ID}.json 2>/dev/null" || echo "SSH_TRANSPORT_ERROR")

                                if [ "$STATUS_JSON" = "SSH_TRANSPORT_ERROR" ]; then
                                    CONSECUTIVE_SSH_ERRORS=$((CONSECUTIVE_SSH_ERRORS + 1))
                                    if [ $CONSECUTIVE_SSH_ERRORS -ge 6 ]; then
                                        echo "ERROR: Exceeded 6 consecutive SSH transport errors to ${TARGET_HOST}!"
                                        exit 1
                                    fi
                                    sleep 5
                                    continue
                                fi
                                CONSECUTIVE_SSH_ERRORS=0

                                CURRENT_STATE=$(python3 -c "import json, sys; print(json.loads(sys.argv[1]).get('state', 'PENDING'))" "$STATUS_JSON" 2>/dev/null || echo "CORRUPT")
                                echo "[$(date -u +"%Y-%m-%dT%H:%M:%SZ")] Transaction [${TX_ID}] State: ${CURRENT_STATE}"

                                case "$CURRENT_STATE" in
                                    COMMITTED)
                                        echo "Deployment Transaction COMMITTED successfully."
                                        DEPLOY_COMMITTED=1
                                        break
                                        ;;
                                    ROLLED_BACK)
                                        echo "Deployment failed acceptance gates. Rollback verified."
                                        exit 1
                                        ;;
                                    ABORTED)
                                        echo "Deployment aborted during preflight. Production untouched."
                                        exit 1
                                        ;;
                                    ROLLBACK_FAILED|RECOVERY_REQUIRED|CORRUPT)
                                        echo "CRITICAL: Transaction in unrecoverable state: ${CURRENT_STATE}!"
                                        exit 2
                                        ;;
                                    PENDING|PRECHECK|STAGED|PREPARED|ACTIVATING|ACTIVE|VERIFYING|ROLLING_BACK)
                                        sleep 5
                                        ;;
                                    *)
                                        echo "WARNING: Unexpected state: ${CURRENT_STATE}"
                                        sleep 5
                                        ;;
                                esac
                            done

                            if [ $DEPLOY_COMMITTED -ne 1 ]; then
                                echo "ERROR: Deployment transaction exceeded 15-minute deadline!"
                                exit 1
                            fi
                        '''
                    }
                }
            }
            post {
                always {
                    // Best-effort remote cleanup when SSH reachable; fallback via orchestrator EXIT trap & volatile tmpfs
                    sshagent([SSH_KEY_ID]) {
                        sh '''
                            ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile="${SSH_KNOWN_HOSTS}" \
                                "${DEPLOY_USER}@${TARGET_HOST}" \
                                "rm -f /run/user/\$(id -u ${DEPLOY_USER})/deploy-${TX_ID}.token" 2>/dev/null || \
                                echo "WARNING: Remote token cleanup skipped (host unreachable via SSH); relies on remote reaper/tmpfs TTL."
                        '''
                    }
                }
                success {
                    script { env.DEPLOYMENT_STATE = 'COMMITTED' }
                }
                failure {
                    script {
                        if (env.DEPLOYMENT_STATE != 'COMMITTED') {
                            env.DEPLOYMENT_STATE = 'FAILED'
                        }
                    }
                }
            }
        }

        stage('Release Promotion') {
            when { branch 'main' }
            steps {
                catchError(buildResult: 'UNSTABLE', stageResult: 'FAILURE') {
                    withCredentials([usernamePassword(credentialsId: DOCKER_REGISTRY_CREDS_ID, usernameVariable: 'REG_USER', passwordVariable: 'REG_PASS')]) {
                        sh '''
                            set +x
                            trap 'docker logout "$DOCKER_REGISTRY_HOST" >/dev/null 2>&1 || true' EXIT INT TERM
                            printf '%s' "$REG_PASS" | docker login "$DOCKER_REGISTRY_HOST" -u "$REG_USER" --password-stdin
                            set -x
                            
                            docker tag "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/control-plane:${IMAGE_TAG}" \
                                       "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/control-plane:latest"
                            docker tag "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/worker:${IMAGE_TAG}" \
                                       "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/worker:latest"
                            
                            docker push "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/control-plane:latest"
                            docker push "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/worker:latest"
                        '''
                    }
                }
            }
        }
    }

    post {
        failure {
            script {
                if (env.DEPLOYMENT_STATE in ['ACTIVATING', 'ACTIVE', 'VERIFYING']) {
                    slackSend channel: '#openautomate-alerts', color: '#FF0000',
                              message: "CRITICAL: Deployment transaction '${TX_ID}' failed. Verified rollback executed on ${TARGET_HOST}. (${env.BUILD_URL})"
                } else if (env.DEPLOYMENT_STATE == 'COMMITTED') {
                    slackSend channel: '#openautomate-alerts', color: '#FFA500',
                              message: "WARNING: Release '${RELEASE_ID}' COMMITTED to production, but Stage 11 tag promotion failed. (${env.BUILD_URL})"
                } else {
                    slackSend channel: '#openautomate-alerts', color: '#FFA500',
                              message: "BUILD FAILED: Pipeline '${env.JOB_NAME}' [${env.BUILD_NUMBER}] failed during build/test gates. Production untouched. (${env.BUILD_URL})"
                }
            }
        }
        unstable {
            slackSend channel: '#openautomate-alerts', color: '#FFA500',
                      message: "UNSTABLE: Release '${RELEASE_ID}' COMMITTED to production, but Stage 11 tag promotion failed. (${env.BUILD_URL})"
        }
        success {
            slackSend channel: '#openautomate-deploys', color: '#00FF00',
                      message: "SUCCESS: Release '${RELEASE_ID}' successfully committed to ${TARGET_HOST} and verified across all telemetry acceptance gates! (${env.BUILD_URL})"
        }
    }
}
```

---

## 7. Executable Acceptance Verification Engine (`verify_gates.py`)

The acceptance verification engine executes five distinct gates and enforces strict exit codes:

### Canonical CLI Contract

```
verify_gates.py \
    --release-id <RELEASE_ID> \
    [--start-epoch <FLOAT>] \
    [--window-seconds <INT>] \
    [--target-host <HOST>] \
    [--devadmin-token-file <PATH>] \
    [--ca-cert <PATH>]
```

| Argument | Requirement | Default | Description |
| :--- | :--- | :--- | :--- |
| `--release-id` | **Mandatory** | None | Canonical release identifier matching `^release-[0-9]{8}-[a-zA-Z0-9]+-b[0-9]+$`. |
| `--start-epoch` | Optional | `now - window` | Deployment start timestamp in epoch seconds. |
| `--window-seconds` | Optional | `900` | Acceptance time window for telemetry queries in seconds. |
| `--target-host` | Optional | `egov-oam.pune.cdac.in` | Target host domain/address (aliases: `--host`, `--domain`). |
| `--devadmin-token-file` | **Mandatory** (Gate 3) | None | Path to owner-only (`0600`/`0400`) deployer PAT token file (alias: `--token-file`). CLI secret values are forbidden. |
| `--ca-cert` | **Mandatory** (HTTPS) | `/data/open-automate/nginx/certs/ca.crt` | Internal root CA certificate for strict TLS chain and hostname validation (`CERT_REQUIRED`). |

### Standardized Exit Code Ledger

| Exit Code | Classification | Failure Semantics |
| :--- | :--- | :--- |
| **`0`** | **All Gates Passed** | Full acceptance criteria satisfied. Orchestrator proceeds to commit release. |
| **`10`** | **Control Plane Readiness Failure** | Health endpoint HTTP $\ne 200$, malformed JSON response, or JSON `status != UP`. |
| **`11`** | **Prometheus Scrapes Failure** | Required scrape jobs missing, scrape pools unreachable, or `health != up`. |
| **`12`** | **Worker Grid Registry Failure** | Worker missing/unexpected, status $\ne$ ONLINE, duplicate ID/UUID, stale heartbeat. |
| **`13`** | **Loki Log Ingestion Failure** | Release correlation marker missing, empty result, timestamp outside window. |
| **`14`** | **Tempo Trace Retrieval Failure** | Release trace not retrievable, wrong service, span timestamp outside window. |
| **`20`** | **Authentication Error** | Missing token file, unreadable credential, 401 Unauthorized from API. |
| **`21`** | **TLS / Ingress Error** | Certificate verification failure, HTTPS resolution failure. |
| **`30`** | **Retries Exhausted** | Connection timeout, readiness probe retry window (60s) exceeded, or polling window elapsed. |
| **`40`** | **CLI Configuration Error** | Missing required CLI arguments or invalid epoch timestamps. |

---

## 8. Rollback Verification Runbook

Subordinate rollback is not declared complete upon container startup alone. The orchestrator and crash recovery utility execute a dedicated **5-Component Subordinate Rollback Verification Routine**:

1. **Component 1 — Control Plane Health & Identity**:
   - Running container image digest (`docker inspect`) matches the previous release's mandatory immutable digest (`PREV_CP_DIGEST`, fail-closed if empty/malformed).
   - Strict TLS actuator readiness probe (`/actuator/health/readiness`, validated against configured CA certificate and hostname; no `curl -k`) returns HTTP 200 with JSON `status == "UP"` within 60 seconds.
2. **Component 2 — Worker Grid Capacity & Fencing Recovery**:
   - All 3 worker containers (`openautomate-worker-1`, `openautomate-worker-2`, `openautomate-worker-3`) run previous release immutable image digests (`PREV_WORKER_DIGEST`, fail-closed if empty/malformed).
   - Authenticated Worker Registry query (token read safely from validated `0600`/`0400` file, strict TLS) confirms all 3 workers report `status == "ONLINE"` with fresh heartbeats ($\le 30.0\text{s}$) and valid canonical UUID incarnations.
3. **Component 3 — Frontend Symlink & Document Root Integrity**:
   - Symlink `/data/open-automate/frontend/current` resolves with exact `readlink` target `releases/${PREV_RELEASE_ID}` and valid canonical directory containing `index.html`.
   - Root HTTPS document request (strict TLS) returns HTTP 200 and valid HTML content (`<html` / `<!DOCTYPE html`).
4. **Component 4 — Nginx Configuration & Ingress Availability**:
   - Exact `.conf` symlink inventory matches `nginx/conf.d/releases/${PREV_RELEASE_ID}/` (including `default.conf`, no missing entries, no unexpected files/non-symlinks, exact relative symlink `releases/${PREV_RELEASE_ID}/<file>`).
   - `nginx -t` configuration dry-run succeeds inside the container prior to reload.
   - `nginx -s reload` succeeds without error.
   - External HTTPS ingress probe (`https://${TARGET_HOST}/`, strict TLS) returns HTTP 200.
5. **Component 5 — Durable State Pointer Semantics**:
   - In Window 1 rollback (pre-commit): `current_release.json` must confirm `PREV_RELEASE_ID` matching the authoritative pre-deployment snapshot `.committed_release.snapshot` (if `current_release.json` was missing, restored exclusively from `.committed_release.snapshot`). Stale `current_release.json.prev` is **never** used in Window 1; missing or inconsistent authoritative pointer evidence fails closed (`ROLLBACK_FAILED` + `MAINTENANCE_LOCKOUT`).
   - In Window 2 failure recovery (post-commit in `crash_reconcile.sh`): automatic container rollback is **not** performed; `current_release.json.prev` is validated against Stage 7 `commitBoundary`, SHA-256 `previousManifestSha256`, manifest schema, and `previousReleaseId` identity before restoring `current_release.json` and locking in `RECOVERY_REQUIRED` + `MAINTENANCE_LOCKOUT` (`exit 2`).
   - All state writes execute write -> flush -> file `os.fsync` -> `os.replace` -> parent-directory `os.fsync`.
   - Resulting `current_release.json` is read back and verified.

### Fail-Closed Rollback Invariants

- If any rollback verification step fails, state is marked `ROLLBACK_FAILED`, the persistent marker `/data/open-automate/MAINTENANCE_LOCKOUT` is created with physical sync, and an emergency P1 incident is raised.
- If previous release manifests, compose files, or versioned asset directories are missing, rollback fails closed immediately (`ROLLBACK_FAILED`), engages `MAINTENANCE_LOCKOUT`, and exits with code 2.
- Suppression of errors via `|| true` on mandatory rollback operations is strictly prohibited. State `ROLLED_BACK` is reported **only** when all 5 components pass verification.

---

## 9. First-Deployment Bootstrap & Legacy Adoption Runbook

1. **Bootstrap Mode Detection**: The orchestrator checks if `/data/open-automate/current_release.json` exists. If absent, the deployment enters **Bootstrap Mode** (`IS_BOOTSTRAP=true`).
2. **Sentinel State Initialization**: `current_release.json.prev` is initialized to a sentinel baseline (`"status": "BOOTSTRAP_INITIAL"`).
3. **Data Preservation Guarantee**: Existing PostgreSQL databases, project workspaces (`/data/open-automate/projects`), and execution artifacts (`/data/open-automate/artifacts`) are preserved untouched.
4. **Safe Targeted Bootstrap Teardown Policy**: If initial bootstrap fails, stop and remove ONLY application-tier containers:
   ```bash
   docker compose -p openautomate stop openautomate-control-plane openautomate-worker-1 openautomate-worker-2 openautomate-worker-3 openautomate-nginx
   docker compose -p openautomate rm -f openautomate-control-plane openautomate-worker-1 openautomate-worker-2 openautomate-worker-3 openautomate-nginx
   ```
   **NEVER execute broad `docker compose down`**. Persistent infrastructure services (`postgres`, `rabbitmq`, `redis-state`, `redis-cache`, `prometheus`, `loki`, `tempo`, `alloy`) and all Docker volumes are strictly preserved untouched.
   Transaction state records `ROLLED_BACK` with structured failure reason `BOOTSTRAP_TARGETED_TEARDOWN`.

---

## 10. Jenkins Core, Plugin & Agent Prerequisite Matrix

The Jenkins deployment pipeline requires the following compatibility baseline. All plugin versions are formally classified as **Proposed Minimum Compatible Pins** requiring empirical qualification during Phase 10 implementation authorization:

| Plugin Identifier | Proposed Minimum Pin | Jenkins Core Compatibility | Requirement | Governed Pipeline Functionality |
| :--- | :--- | :--- | :--- | :--- |
| `workflow-aggregator` | `v596.v8c21c963d92d` | Jenkins 2.440.3+ LTS | **Mandatory** | Declarative Pipeline syntax, parallel stages, options, environment blocks. |
| `credentials-binding` | `v687.v4f74d0e951ff` | Jenkins 2.440.3+ LTS | **Mandatory** | Secure token and password binding (`withCredentials`) without shell leakage. |
| `ssh-agent` | `v333.v87f761932f3a` | Jenkins 2.440.3+ LTS | **Mandatory** | Non-interactive SSH key management for deployment commands to AlmaLinux host. |
| `junit` | `v1290.v9a_1623838274` | Jenkins 2.440.3+ LTS | **Mandatory** | Surefire and Failsafe XML report aggregation and failure enforcement. |
| `git` | `v5.2.1` | Jenkins 2.440.3+ LTS | **Mandatory** | Repository checkout, Git commit SHA extraction (`GIT_COMMIT`). |
| `ansicolor` | `v1.0.4` | Jenkins 2.440.3+ LTS | Optional | Terminal ANSI color rendering in pipeline console logs. |
| `slack` | `v684.v1f8c87e8006e` | Jenkins 2.440.3+ LTS | Optional | Build, deployment, and rollback alerting to `#openautomate-alerts`. |

---

## 11. Phase 09 Architectural Reconciliation Matrix

Phase 10 strictly adheres to all contracts established in the finalized Phase 09 specification:

| Architecture Domain | Phase 09 Specification Contract | Phase 10 Jenkins Pipeline Implementation | Conformance Status |
| :--- | :--- | :--- | :--- |
| **Docker Networks** | Exactly **eight** isolated bridge networks:<br/>1. `frontend-net` (172.20.0.0/24)<br/>2. `worker-egress-net` (172.21.0.0/24)<br/>3. `execution-net` (172.22.0.0/24)<br/>4. `datastore-net` (172.23.0.0/24)<br/>5. `telemetry-ingest-net` (172.24.0.0/24)<br/>6. `telemetry-storage-net` (172.25.0.0/24)<br/>7. `notification-net` (172.26.0.0/24)<br/>8. `management-net` (172.27.0.0/24) | Reconciled across all stage descriptions, acceptance queries, and diagrams to reference all **8** networks | **CONFORMS** |
| **Compose Project** | Project name: `openautomate` | Enforced via `-p openautomate` across all Compose invocations | **CONFORMS** |
| **Container Topology** | 16 containers managed via single Compose file | Application tier (`control-plane`, `workers`, `nginx`) updated; datastore/telemetry preserved | **CONFORMS** |
| **Image References** | `registry.cdac.in/openautomate/control-plane` & `worker` | Built on agent, pushed, deployed by immutable `@sha256:...` digest | **CONFORMS** |
| **Container Build** | Zero container builds on target VM | Rebuilding on VM is eliminated; `--build` strictly prohibited | **CONFORMS** |
| **Frontend Storage** | Static releases in `/data/open-automate/frontend/releases/<id>` | Staged in bundle and symlinked via `/data/open-automate/frontend/current` | **CONFORMS** |
| **Nginx Mount** | Bind mount `/data/open-automate/nginx/conf.d:/etc/nginx/conf.d:ro,z` | Versioned releases in `conf.d/releases/${RELEASE_ID}` with relative symlinks | **CONFORMS** |
| **Port Accessibility** | Only 80/443 exposed on host interface; 8081 internal | Acceptance gates use Nginx HTTPS with verified CA cert (`/nginx/certs/ca.crt`) | **CONFORMS** |
| **Worker Grid Identity** | `worker-node-01`, `worker-node-02`, `worker-node-03` | Gate 3 queries Worker Registry for these exact three IDs with $\le 30.0$s heartbeats | **CONFORMS** |
| **Worker Status** | Backend enum `WorkerStatus.ONLINE` | Python verification script validates `status == "ONLINE"` strictly | **CONFORMS** |
| **Database Persistence** | PostgreSQL volume `/data/open-automate/data/postgres` | Rollback never drops database, rolls back migrations, or mutates persistent volumes | **CONFORMS** |
| **SELinux / Permissions** | `deployer:openautomate` ownership, mode `0750` | Staging directories created with mode `0750`; files owned by `deployer:openautomate` | **CONFORMS** |

---

## 12. Acceptance Criteria & Final Design Freeze Declaration

- [x] Complete release bundle tree specified, with dependency classification for `crash_reconcile.sh` and host utilities.
- [x] 12-state transaction engine specified (`PRECHECK` through `COMMITTED`, `ABORTED`, `ROLLED_BACK`, `ROLLBACK_FAILED`, `RECOVERY_REQUIRED`).
- [x] Deterministic crash recovery specified for dual-file commit boundaries.
- [x] Detached remote supervisor (`systemd-run`) specified with absolute 15-minute deadline and transport retry logic.
- [x] Phase 09-compatible Nginx configuration switching specified via relative symlinks within `/data/open-automate/nginx/conf.d/`.
- [x] 5-component rollback verification protocol specified (Control Plane, Workers, Frontend, Nginx, State Pointer).
- [x] Hardened Worker Registry validation: exact set equality, canonical UUID format, duplicate rejection, and future timestamp rejection.
- [x] Deployment-correlated Tempo trace acceptance and strictly release-correlated Loki log validation specified.
- [x] Complete executable contract for `verify_gates.py` specified with standardized exit codes (0, 10–14, 20–21, 30, 40).
- [x] Stage 11 mutable tag promotion failures decoupled from production commit via `catchError(buildResult: 'UNSTABLE')` and explicit post-build handlers.
- [x] Release bundle integrity accurately characterized as cryptographically hashed SHA-256 bundle.
- [x] Durable deployment lockout specified via persistent `/data/open-automate/MAINTENANCE_LOCKOUT` marker.
- [x] Transaction-scoped volatile credential paths (`/run/user/$(id -u deployer)/deploy-${TX_ID}.token`) with cleanup specified.
- [x] First-deployment bootstrap runbook specifies safe targeted container teardown preserving all persistent infrastructure.
- [x] Jenkins plugin prerequisite matrix transparently labels versions as proposed minimum pins requiring qualification.
- [x] Phase 09 eight-network topology strictly preserved.

---

> **Design Freeze State**:  
> **PHASE 10 REVISION 10F — FINAL NORMATIVE SPECIFICATION; IMPLEMENTATION AUTHORIZED & ACTIVE.**  
