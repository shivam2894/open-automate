# OpenAutomate Phase 10 — Final Defect Closure & Readiness Report

**Governing Specifications:**
- `migration/PHASE-09-DOCKER-AND-DEPLOYMENT-ARCHITECTURE.md` (Final / Immutable)
- `migration/PHASE-10-JENKINS-CICD-INTEGRATION.md` (Revision 10F, `PHASE10_CONTRACT_VERSION="10F.2"`)

**Overall Source & Local Regression Verdict:** **PARTIAL PASS** (`IMPLEMENTATION COMPLETE — DEPLOYMENT QUALIFICATION PENDING`)
- **Automated Phase 10 / 10.2 Source & Local Regression Verification:** **PASS** (71/71 unittest methods passing across `test_verify_gates.py` [41/41] and `test_orchestrator_and_recovery.py` [30/30], zero skips, zero errors).
- **Live Infrastructure / AlmaLinux 10 / Jenkins / Container Qualification:** **PENDING** (macOS developer host lacks `nginx`, `flock`, `groovy`, `promtool`, `alloy`, `trivy`, systemd runtime, and target host access; Phase 09 `docker/docker-compose.yml` is not yet materialized in the repository).

---

## 1. Qualification Level Matrix

| Qualification Tier | Status | Evidence Basis |
| :--- | :--- | :--- |
| **Source Implementation (Phase 10 Scripts, Config, Unit, Spec)** | **COMPLETE** | `verify_gates.py`, `assemble_release_bundle.sh`, `orchestrate_deploy.sh`, `crash_reconcile.sh`, `Jenkinsfile`, `docker/nginx/conf.d/default.conf`, `deployment/systemd/openautomate-crash-reconcile.service`, `migration/PHASE-10-JENKINS-CICD-INTEGRATION.md` |
| **Automated Local Regression Verification** | **PASS** | `bash -n` (exit 0), `py_compile` (exit 0), `test_verify_gates.py` (41 tests, 13.195s, exit 0), `test_orchestrator_and_recovery.py` (30 tests covering 80+ subcases/fault injections, 313.926s, exit 0) |
| **Bundle Assembly Qualification** | **QUALIFIED WITH SHIMMED INFRA / REPO COMPOSE GAP** | Tested end-to-end against fixture `docker-compose.release.yml`, real workspace Nginx config, real `frontend/dist` dotfiles, real symlinks, and SHA-256 self-verification; repo itself lacks `docker/docker-compose.yml` (`docker-compose.prod.yml` has pre-Phase-09 service names) |
| **Frontend Suite & Typecheck** | **MIXED (BASELINE)** | `cd frontend && npm test`: 49 files / 400 tests passed (16.69s, exit 0). `cd frontend && npx tsc --noEmit`: exit 2 (12 pre-existing `TS6133` unused-symbol errors in `DlqRecordsPage.tsx` and `IncidentsPage.tsx`; untouched out of scope) |
| **Backend Maven Suite** | **NOT QUALIFIED IN THIS ENV** | Default JDK 17 fails with class file 65.0 (`ExecutionCoreParityTest`); Homebrew JDK 25 (`JAVA_HOME=.../openjdk/25/...`) passes `openautomate-execution-core` (7/7) and fails `openautomate-backend` (967 run: 2 failures, 193 errors, `openautomate-worker` skipped) |
| **Jenkins Controller Integration** | **PENDING** | `Jenkinsfile` structure and extracted Stage 10 / `post` shell logic verified against mock `ssh`/`systemd-run`; no live Jenkins controller or `groovy` linter on host |
| **AlmaLinux 10 Host & Nginx Binary Qualification** | **PENDING** | `nginx`, `flock`, systemd oneshot unit, real Docker Engine pull/up, and firewall/SELinux contexts not executed on macOS host (`nginx -t`, `docker`, `flock`, `sleep` shimmed in regression harness) |
| **Production Cutover (`egov-oam.pune.cdac.in`)** | **PENDING / NOT AUTHORIZED** | Strictly out of scope for source corrective pass |

---

## 2. Modified & Added Files

| Path | Action | Role |
| :--- | :--- | :--- |
| `scripts/deployment/verify_gates.py` | Modified | Canonical CLI contract, strict `RELEASE_ID_REGEX`, token-file permissions/type/ownership validation, secret redaction, fail-closed TLS CA verification (`check_hostname=True`, `CERT_REQUIRED`) |
| `scripts/deployment/assemble_release_bundle.sh` | Modified | Pre-parse & full-bundle symlink containment (`os.path.commonpath`), dotfile copy (`cp -RP frontend/dist/.`) & SHA-256 inventory parity, Nginx header & brace validation, strict `build.digests`, Compose digest mapping & re-parse, `crash_reconcile.sh` bundling & contract version (`10F.2`), `checksums.sha256` 100% file coverage |
| `scripts/deployment/orchestrate_deploy.sh` | Modified | `set -eo pipefail` safety (`set_tx_state` `|| return 1`), `fail_rollback` & `IN_CRITICAL_SECTION` exit guard, `ln -sfn` + `os.replace` + dir `fsync` atomic symlinks, Window 1 `.committed_release.snapshot` pointer rule, strict TLS & mandatory digests/checksums, atomic `crash_reconcile.sh` install, pre-activation `nginx -t`, Comp 3/4 exact inventory/symlink checks, Stage 7 `commitBoundary`, stale token reaper |
| `scripts/deployment/crash_reconcile.sh` | Modified | `--devadmin-token-file`, Window 1 missing `current_release.json` snapshot recovery requiring valid non-terminal Window 1 transaction record (`txId`, canonical `releaseId != snap`, matching `previousReleaseId`, never `.prev`) + shared artifact/checksum validation, audited `--emergency-override` replacing bare `--force`, shared [`restore_lockout_marker_from_backup`](file:///Users/shivam/Desktop/open-automate/scripts/deployment/crash_reconcile.sh) without `|| true` checking all 7 persistence steps across both `dir_fsync` and `write_tx_record_state` failures, race-safe `clear_lockout` under `flock`, Window 2 Option B recovery, token reaper |
| `Jenkinsfile` | Modified | `AlmaLinux 10` header, Stage 10 idempotency TX lookup before token upload + SSH fail-closed + `*)` branch + `printf '%s\n'` stdin transfer, Stage 11 `catchError(buildResult: 'UNSTABLE', stageResult: 'FAILURE')`, honest best-effort `post { always }` SSH cleanup warning |
| `docker/nginx/conf.d/default.conf` | Modified | Added `/healthz` endpoint (Phase 09 §6) and security headers (`X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Strict-Transport-Security`) inside `server {}` while keeping Phase 09 §9.1 routes/auth |
| `deployment/systemd/openautomate-crash-reconcile.service` | Created | Boot recovery systemd oneshot unit invoking `/data/open-automate/bin/crash_reconcile.sh --reconcile --devadmin-token-file /data/open-automate/secrets/reconcile-devadmin.token` |
| `migration/PHASE-10-JENKINS-CICD-INTEGRATION.md` | Modified | Synchronized Sections 2, 3, 4, 6, 7, 8 to Revision 10F (`10F.2` reconciler bundling/install, persistent reconciler secret & systemd unit, Window 1 snapshot + interrupted-tx requirement, Window 2 Option B recovery, normal vs emergency lockout override & durable lockout restoration rules, Stage 10 TX-before-token order) |
| `scripts/deployment/test_verify_gates.py` | Modified | Added 10 new security, CLI, redaction, and live X.509 TLS tests (41 tests total) |
| `scripts/deployment/test_orchestrator_and_recovery.py` | Rewritten | Real-workflow suite with 30 test methods (80+ subcases/fault injections): bundle assembly, 9-case symlink matrix, `flock` & lockout races, Window 1 missing-pointer/snapshot & transaction consistency matrices, normal & emergency lockout clearance, lockout unlink/`dir_open`/`dir_fsync`/tx-resolution/restore fault injections, E2E deploy/rollback, `set -e` fault injection, TLS matrix, exact Comp 2/3/4/5 checks, Window 2 Option B matrix, syscall durability instrumentation, and `Jenkinsfile` Stage 10/`post` execution |
| `migration/PHASE-10-FINAL-DEFECT-CLOSURE-REPORT.md` | Created | This defect closure report |
| `migration/PHASE-10-REGRESSION-EVIDENCE.md` | Created | Verbatim execution evidence and fault-injection ledger |

---

## 3. Defect Closure Matrix (All 14 Findings)

### Defect 1 — Error Masking (`|| true`), `set -e` Bypass, and Unchecked Rollback Mutations
- **Root Cause:** Rollback/state helpers risked masking errors under `|| true` or inside `if ! func; then` conditionals where Bash disables `errexit`. Specifically verified and fixed a bug where `orchestrate_deploy.sh::set_tx_state` (and `crash_reconcile.sh::write_tx_record_state`) executed `echo` after `atomic_durable_write`, returning `0` even when `atomic_durable_write` failed under `if ! set_tx_state ...; then`.
- **Implementation Closure:**
  - `scripts/deployment/orchestrate_deploy.sh`: `set -eo pipefail`, `on_exit_guard` checking `IN_CRITICAL_SECTION`, `fail_rollback` engaging `ROLLBACK_FAILED` + `establish_lockout` + exit `2`, explicit `|| return 1` on `python3` payload generation and `atomic_durable_write` in `set_tx_state`, explicit error checks on every rollback step inside `execute_rollback` and `verify_rollback_five_components`.
  - `scripts/deployment/crash_reconcile.sh`: explicit `|| return 1` in `write_tx_record_state`, `fail_recovery` engaging `RECOVERY_REQUIRED` + `MAINTENANCE_LOCKOUT` + exit `2`.
- **Regression Evidence:** `test_rollback_failure_docker_up_nginx_test_reload_and_digest_under_set_e` (`ROLLING_BACK:up`, `ROLLING_BACK:nginx_t`, `ROLLING_BACK:nginx_reload`, `ROLLING_BACK:inspect_cp`), `test_rollback_failure_symlinks_tx_write_and_lockout_write_under_set_e` (Nginx symlink, Frontend symlink, readiness probe, `TX ROLLED_BACK` write failure, `MAINTENANCE_LOCKOUT` write failure — exit `2` verified on all 5), `test_reconcile_window1_injected_docker_and_nginx_failures` — **PASS**.

### Defect 2 — Concurrency Locking & Race-Unsafe Lockout Clearance (Plus Phase 10.2 Findings 2 & 3)
- **Root Cause:** Concurrent deploy/reconcile processes could race on `MAINTENANCE_LOCKOUT`; undocumented `--force` bypassed digest/TLS verification without audit or operator/reason attribution; parent directory `fsync` failure after `MAINTENANCE_LOCKOUT` removal could leave the host unlocked silently or mark transactions resolved.
- **Implementation Closure:**
  - `scripts/deployment/orchestrate_deploy.sh`: Fail closed if `flock` missing (`exit 1`), non-blocking `flock -x -n 200` on `.deploy.lock`, race-safe post-lock recheck of `MAINTENANCE_LOCKOUT`.
  - `scripts/deployment/crash_reconcile.sh::clear_lockout`: Acquires exclusive `flock` on `.deploy.lock`; refuses bare `--force` (`exit 40`); refuses clearance when any non-terminal (`PENDING`..`ROLLING_BACK`) or corrupt transaction exists (even under `--emergency-override`); requires container digests + strict TLS readiness & HTTPS ingress under normal `--clear-lockout`; implements audited break-glass (`--emergency-override --operator <ID> --reason "<TEXT>"`) blocked under Jenkins/systemd env vars, persisting durable audit JSON under `/data/open-automate/audit/lockout-override-<ts>-<pid>.json` before removal; executes `os.unlink` + `os.open` + `os.fsync(dir_fd)` attempting durable `MAINTENANCE_LOCKOUT` restoration on `dir_open`/`dir_fsync` failure (`exit 1` restored, `exit 2` critical restoration failure); updates failed transaction record (`OPERATOR_VERIFIED_RECOVERY` or `EMERGENCY_LOCKOUT_OVERRIDE`) only after unlink + `dir_fsync` succeed.
- **Regression Evidence:** `test_missing_flock_executable_fails_closed`, `test_concurrent_deploy_and_reconcile_mutual_exclusion`, `test_lockout_created_before_and_post_lock_race`, `test_clear_lockout_normal_and_emergency_override_contract`, `test_clear_lockout_dir_fsync_and_restoration_failures`, `test_clear_lockout_tx_resolution_failure_and_restore_fault_matrix`, `test_reconcile_terminal_state_verification_matrix` — **PASS**. (`flock` CLI is shimmed via `fcntl.flock` on macOS; syscalls fault-injected via `sitecustomize.py` with cross-subprocess hit tracking `INSTR_HIT_FILE`).

### Defect 3 — Credential Lifecycle Across Reboots & Remote Secret Handling
- **Root Cause:** Volatile `/run/user/$UID/deploy-${TX_ID}.token` is cleared on host reboot, leaving post-reboot `crash_reconcile.sh` without DevAdmin API authentication for Window 2 / Comp 2 checks; Stage 10 uploaded tokens prior to idempotency checks; unquoted heredoc risk on `$DEVADMIN_TOKEN`.
- **Implementation Closure:**
  - `scripts/deployment/crash_reconcile.sh`: Added `--devadmin-token-file` CLI argument and `resolve_reconcile_token_file` checking explicit override -> volatile `/run/user/$UID/deploy-${tx_id}.token` -> persistent `/data/open-automate/secrets/reconcile-devadmin.token` (`RECONCILE_TOKEN_FILE`, enforced regular file, mode `0600`/`0400`, owner `euid`/`0`), plus exit-time volatile token reaper preserving `/secrets/`.
  - `deployment/systemd/openautomate-crash-reconcile.service`: Oneshot boot unit passing `--devadmin-token-file /data/open-automate/secrets/reconcile-devadmin.token` after `docker.service`.
  - `Jenkinsfile`: Stage 10 transfers token via `printf '%s\n' "$DEVADMIN_TOKEN" | ssh ...` strictly inside `NOT_EXISTS)` branch.
- **Regression Evidence:** `test_reconcile_window2_post_reboot_credentials_and_commit` (persistent secret success, missing secret fail, `0644` insecure secret fail with redaction, `401` invalid secret fail), `test_jenkinsfile_actual_structure_stage10_execution_and_post_cleanup` — **PASS**.

### Defect 4 — Strict TLS Validation & Removal of Insecure Fallbacks
- **Root Cause:** Any `curl -k`, `CERT_NONE`, or unvalidated CA path would allow MITM or silent TLS bypass across acceptance gates, rollback probes, and reconciler checks.
- **Implementation Closure:**
  - `scripts/deployment/verify_gates.py`: `create_ssl_context` fails closed if CA path is empty, missing, empty-byte, or has no parseable X.509 CA certs (`exit 21`); sets `ctx.check_hostname = True` and `ctx.verify_mode = ssl.CERT_REQUIRED` across `open_url`.
  - `scripts/deployment/orchestrate_deploy.sh` & `crash_reconcile.sh`: `validate_ca_cert` + `https_verified_get` enforce `CERT_REQUIRED`, `check_hostname = True`, non-empty X.509 CA cert, and zero `curl -k` usage.
- **Regression Evidence:** `test_verify_gates.py` (`test_tls_trusted_cert_success`, `test_tls_untrusted_cert_fails_exit_21`, `test_tls_expired_cert_fails_exit_21`, `test_tls_hostname_mismatch_fails_exit_21`, `test_tls_missing_ca_file_fails_exit_21`, `test_tls_invalid_or_empty_ca_file_fails_exit_21`) and `test_orchestrator_and_recovery.py::test_rollback_tls_validation_matrix` — **PASS**.

### Defect 5 — Mandatory Image Digests & Previous Release Integrity in Rollback
- **Root Cause:** Skipping image digest validation when variables were empty or restoring previous releases without verifying `checksums.sha256` and `release-manifest.json` could deploy tampered or unpinned containers.
- **Implementation Closure:**
  - `scripts/deployment/orchestrate_deploy.sh` & `crash_reconcile.sh`: `verify_rollback_five_components` strictly validates `^([a-zA-Z0-9._-]+(:[0-9]+)?/)?[a-z0-9._/-]+@sha256:[a-f0-9]{64}$` (rejects empty/missing/tag-only), `execute_rollback` requires `${prev_release_dir}/checksums.sha256`, verifies all listed SHA-256 hashes (requiring `release-manifest.json` entry), and extracts mandatory digests via `validate_release_manifest_digests`.
  - Window 1 pointer protection: `verify_rollback_five_components` Component 5 uses `.committed_release.snapshot` exclusively and never falls back to stale `current_release.json.prev`.
- **Regression Evidence:** `test_real_e2e_rollback_window1_preserves_pointer_and_ignores_stale_prev`, `test_rollback_window1_pointer_edge_cases` (Cases 2, 3, 4), `test_rollback_mandatory_digests_and_checksum_matrix`, `test_reconcile_window1_missing_current_release_and_snapshot_matrix` (Phase 10.2 Finding 1: missing pointer + valid snapshot recovery, missing/corrupt/malformed/tampered snapshot fail-closed, stale `.prev` without snapshot fail-closed, valid snapshot + Docker/Nginx failure `ROLLBACK_FAILED` + lockout) — **PASS**.

### Phase 10.2 Addendum — Final Recovery Edge-Case & Consistency Audit Findings Closed
1. **Window 1 Missing Pointer & Transaction Consistency (P0):** Fixed two gaps in `crash_reconcile.sh::reconcile_system()`: (a) previously exited `0` when `current_release.json` was missing, and (b) after adding snapshot recovery, empty/terminal `LATEST_TX_FILE` still fell through to container-digest-only verification without verifying frontend/Nginx or failing closed. Now acquires `.deploy.lock`, validates `.committed_release.snapshot` (regular file, JSON schema, `status == "COMMITTED"`, canonical `releaseId`, immutable distinct CP/Worker digests, Stage 7 metadata if present, and release manifest/`checksums.sha256` integrity via shared `verify_committed_release_artifacts_and_checksums`), AND requires a valid, non-terminal interrupted Window 1 transaction record (`PRECHECK`..`ROLLING_BACK`, `txId == tx-${TX_RELEASE_ID}`, canonical `TX_RELEASE_ID != SNAP_ID`, non-empty `previousReleaseId == SNAP_ID`) before atomically restoring `current_release.json` and executing Window 1 restoration + all 5 verification components. Missing, corrupt, terminal (`COMMITTED`/`ROLLED_BACK`/`ABORTED`), or mismatched transactions never trigger false success — they establish `RECOVERY_REQUIRED`, durably engage `MAINTENANCE_LOCKOUT`, and exit `2` (never using `.prev`; clean un-bootstrapped hosts with zero prior state remain `exit 0`). Covered by `test_reconcile_window1_missing_current_release_and_snapshot_matrix` and `test_reconcile_window1_snapshot_requires_valid_interrupted_tx_matrix`.
2. **Undocumented `--force` Lockout Bypass Removed (P1):** Removed bare `--force` (`exit 40`), replaced by documented `--clear-lockout --emergency-override --operator <ID> --reason "<TEXT>"`, enforced against Jenkins/systemd automation contexts, retaining `.deploy.lock` and active/corrupt transaction blocks, writing durable audit records under `/data/open-automate/audit/lockout-override-<ts>-<pid>.json` listing all bypassed checks, and tagging resolved transactions `EMERGENCY_LOCKOUT_OVERRIDE`. Covered by `test_clear_lockout_normal_and_emergency_override_contract`.
3. **Lockout Clearance `dir_fsync` & TX-Resolution Restoration Failure Suppression (P1):** Extracted shared [`restore_lockout_marker_from_backup`](file:///Users/shivam/Desktop/open-automate/scripts/deployment/crash_reconcile.sh) inside `crash_reconcile.sh` and removed `|| true` from the post-`write_tx_record_state` lockout restoration path. Both `dir_open`/`dir_fsync` failures and failed transaction resolution now check temporary-file creation, write, file `fsync`, `chmod`, `os.replace`, parent-directory `open`, parent-directory `fsync`, and final file presence without suppression: returning `1` with `"MAINTENANCE LOCKOUT RESTORED"` only when all 7 persistence steps succeed, or emitting `"CRITICAL: Failed durably restoring maintenance lockout ..."` and exiting `2` whenever any step fails (never claiming success or locked state on incomplete restoration). Covered by `test_clear_lockout_dir_fsync_and_restoration_failures` and `test_clear_lockout_tx_resolution_failure_and_restore_fault_matrix`.

### Defect 6 — Nginx Ingress Conformance (Phase 09 §9.1), Pre-Activation Test & Cross-OS Atomic Symlinks
- **Root Cause:** Nginx config needed `/healthz` and standard security response headers matching Phase 09 §6 / §9.1; pre-activation `nginx -t` needed to execute prior to live symlink switch; BSD/macOS lacked GNU `mv -T` for directory symlink swaps.
- **Implementation Closure:**
  - `docker/nginx/conf.d/default.conf`: Verified `server_name egov-oam.pune.cdac.in;`, TLS `/etc/nginx/certs/server.{crt,key}`, `root /var/www/frontend/current;`, SPA `/` and `/admin`, `location = /api/v1/incidents/webhook { return 403; }`, `/api/` WebSocket headers, `/actuator/`, `/grafana/` with `auth_request /api/v1/auth/verify-dev-admin;` + `internal;`; added `location = /healthz` and `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Strict-Transport-Security`.
  - `scripts/deployment/assemble_release_bundle.sh`: Enforces mandatory Phase 09 §9.1 directives, security headers, and balanced braces across all `.conf` files.
  - `scripts/deployment/orchestrate_deploy.sh`: Executes pre-activation `nginx -t` inside `openautomate-nginx` prior to `ACTIVATING` (`ABORTED` cleanly if invalid) and uses `atomic_symlink_replace` (`ln -sfn` + `os.replace` + dir `os.fsync`).
- **Regression Evidence:** `test_assemble_nginx_security_headers_and_braces_enforced`, `test_rollback_exact_frontend_and_nginx_symlinks` — **PASS**. **Remaining Limitation:** Live `nginx -t` binary execution is unverified locally (`nginx` binary absent on macOS).

### Defect 7 — Staging Bundle Symlink Containment & Frontend Dotfile Parity
- **Root Cause:** Incomplete symlink checks missed broken symlinks, sibling-prefix escapes (e.g., `staging_bundle_evil`), chain escapes, or crashed with raw `FileNotFoundError` when `validate_nginx_configs` checked `os.path.getsize` on a dangling symlink before containment ran; plain `cp -r dir/*` could miss hidden frontend dotfiles.
- **Implementation Closure:**
  - `scripts/deployment/assemble_release_bundle.sh`: Uses `cp -RP frontend/dist/.` with full `os.walk` file/link/SHA-256 parity check; defines `verify_bundle_symlink_containment` using `os.path.realpath` + `os.path.commonpath` and invokes it both immediately after copying frontend & nginx configs (before reading `.conf` sizes) and at Step 6 across the entire staging bundle; verifies `checksums.sha256` via `sha256sum -c` and 100% file set equality.
- **Regression Evidence:** `test_assemble_symlink_containment_matrix` (9 cases: valid internal Nginx/Frontend symlinks, sibling-prefix escape, absolute external, relative traversal, nested traversal, broken link, frontend escape, chained symlink escape, plus directory escape), `test_assemble_compose_mapping_and_hidden_files` (`.hidden_meta` verified) — **PASS**.

### Defect 8 — Crash Reconciler Bundling, Version Parity & Atomic Host Installation
- **Root Cause:** `/data/open-automate/bin/crash_reconcile.sh` must stay synchronized with release orchestrator contracts without partial host overwrite on failure.
- **Implementation Closure:**
  - `scripts/deployment/assemble_release_bundle.sh`: Bundles `crash_reconcile.sh` (`0750`), enforces `PHASE10_CONTRACT_VERSION="10F.2"` across `assemble_release_bundle.sh`, `orchestrate_deploy.sh`, `crash_reconcile.sh`, and `verify_gates.py`, and includes it in `checksums.sha256`.
  - `scripts/deployment/orchestrate_deploy.sh`: Verifies contract version and SHA-256 of staged `crash_reconcile.sh` before Stage 4 activation, atomically copies via `atomic_durable_copy_file` to `${BIN_RECONCILER_PATH}` (`0750`), re-verifies SHA-256 readback, and aborts cleanly (`ABORTED`, `RECONCILER_INSTALL_FAILED`) leaving prior reconciler untouched if installation or version check fails.
- **Regression Evidence:** `test_real_e2e_bootstrap_and_upgrade_commit_with_reconciler_install`, `test_reconciler_version_consistency_and_install_failure` — **PASS**.

### Defect 9 — Window 2 Post-Commit Crash Recovery Semantics (Option B)
- **Root Cause:** Ambiguity/risk around crashing after `current_release.json` Stage 7 commit boundary during Window 2 recovery if `verify_gates.py` fails or containers drift.
- **Implementation Closure:**
  - `scripts/deployment/orchestrate_deploy.sh` Stage 7 writes `commitBoundary` (`txId`, `stage: "STAGE_7_COMMIT"`) and `previousManifestSha256` alongside exact-byte `current_release.json.prev`.
  - `scripts/deployment/crash_reconcile.sh` Window 2 inspects running containers (`openautomate-control-plane`, `openautomate-worker-1..3`) against `current_release.json`, runs `verify_gates.py` with `--devadmin-token-file`, and on failure implements **Option B**: validates `.prev` existence, JSON schema, SHA-256 vs `previousManifestSha256`, Stage 7 `commitBoundary`, `COMMITTED` status, and `previousReleaseId` identity; restores `current_release.json` pointer only when valid, logs `"Automated container rollback is NOT performed"`, engages `RECOVERY_REQUIRED` + `MAINTENANCE_LOCKOUT`, and exits `2`.
  - Synchronized `migration/PHASE-10-JENKINS-CICD-INTEGRATION.md` Section 3 & Section 8.
- **Regression Evidence:** `test_reconcile_window2_post_reboot_credentials_and_commit`, `test_reconcile_window2_failed_gates_and_prev_pointer_matrix` (Case 5 valid `.prev`, Case 6 missing `.prev`, Case 7 corrupt JSON `.prev`, Case 8a `.prev` SHA-256 mismatch, Case 8b matching SHA-256 + mismatched `releaseId` identity) — **PASS**.

### Defect 10 — Exact Frontend/Nginx Symlink Verification & Worker Grid Rollback Checks
- **Root Cause:** Loose symlink checks allowed sibling-prefix targets (`releases/${prev}_evil`), regular non-symlink `.conf` files, or stray `rogue.conf` files in `nginx/conf.d/` during rollback verification; Comp 2 needed strict UUID/heartbeat/fencing checks.
- **Implementation Closure:**
  - `scripts/deployment/orchestrate_deploy.sh` & `crash_reconcile.sh`: Component 3 validates exact `os.readlink(frontend/current) == f"releases/{prev_id}"`, `realpath` equality, `commonpath` containment, and `index.html`; Component 4 enforces sorted `.conf` inventory equality against `release-manifest.json`'s `nginxConfigs`, rejects non-`.conf` files and non-symlinks, validates exact `os.readlink(cpath) == f"releases/{prev_id}/{cname}"`, and verifies `nginx -t`, `nginx -s reload`, and strict TLS HTTPS ingress; Component 2 validates exact set `worker-node-01..03`, `ONLINE` status, canonical lowercase UUIDs, no duplicate worker IDs or incarnation UUIDs, and heartbeats `<= 30.0s` (not future `> 5s`).
  - `orchestrate_deploy.sh` also removes stale `.conf` files absent from the target/previous release during switch/rollback.
- **Regression Evidence:** `test_rollback_exact_frontend_and_nginx_symlinks`, `test_worker_grid_rollback_validation_matrix` — **PASS**.

### Defect 11 — Power-Loss Durability Ordering (`write -> fsync -> replace -> dir_fsync`)
- **Root Cause:** Atomic writes lacking file `fsync` before `os.replace` or parent directory `fsync` after `os.replace`, or ignoring `OSError` on `fsync`/`replace`/`dir_fsync`, risk torn state or lost pointers on power loss.
- **Implementation Closure:**
  - `scripts/deployment/orchestrate_deploy.sh` & `crash_reconcile.sh`: `atomic_durable_write`, `atomic_durable_copy_file`, and `atomic_symlink_replace` write temporary files, `flush()`, `os.fsync(file_fd)`, `os.replace(tmp, target)`, `os.fsync(dir_fd)`, clean up `.tmp` on exceptions, and propagate non-zero exit codes without masking.
- **Regression Evidence:** `test_durability_syscall_order_and_injected_failures` (instruments real syscalls via `sitecustomize.py`, verifying `file_fsync -> replace -> dir_fsync` ordering and injecting `OSError(5)` at `write`, `file_fsync`, `replace`, and `dir_fsync`) — **PASS**.

### Defect 12 — Strict `build.digests` Parsing & Phase 09 Compose Manifest Mapping
- **Root Cause:** Permissive digest parsing risked accepting mutable tags, tag+digest hybrid refs, duplicate/unknown keys, or service-swapped digests; Compose transformation needed pure-Python service-to-digest verification forbidding `build:` directives.
- **Implementation Closure:**
  - `scripts/deployment/assemble_release_bundle.sh`: Strictly validates `build.digests` (`allowed_keys={"CP_DIGEST","WORKER_DIGEST","RELEASE_ID","IMAGE_TAG"}`, no spaces/quotes/duplicates/unknown keys, immutable `@sha256:[a-f0-9]{64}`, service suffix checks, distinct CP vs worker digests, CLI `RELEASE_ID`/`IMAGE_TAG` parity); transforms Compose preferring `docker/docker-compose.yml` -> `docker-compose.release.yml` -> `docker-compose.prod.yml` -> `docker-compose.yml`, rejects `build:` directives, maps `openautomate-control-plane` & `openautomate-worker-1..3`, requires pinned `openautomate-nginx`, and independently re-parses output.
- **Regression Evidence:** `test_assemble_strict_build_digests_validation` (8 negative cases + 1 valid), `test_assemble_compose_mapping_and_hidden_files` (mutable tag rejection, `build:` rejection, exact service-to-digest verification) — **PASS**.
- **Remaining Limitation Discovered:** Repository `docker-compose.prod.yml` still reflects pre-Phase-09 service names (`control-plane`, `worker-chromium`, `worker-firefox`, `worker-webkit`, no `openautomate-nginx`), and Phase 09 `docker/docker-compose.yml` has not yet been created in the repository. `assemble_release_bundle.sh` intentionally fails closed when no Phase 09 Compose file is present; CI/Phase 09 Compose materialization is required before building a production bundle from repo root.

### Defect 13 — Acceptance Engine (`verify_gates.py`) Canonical CLI, Auth & Redaction
- **Root Cause:** CLI previously mismatched orchestrator flags (`--token-val`), lacked strict `RELEASE_ID_REGEX` validation, or could leak secrets on HTTP 401/403 errors.
- **Implementation Closure:**
  - `scripts/deployment/verify_gates.py`: Unified CLI contract (`--release-id`, `--start-epoch`, `--window-seconds`, `--target-host`, `--devadmin-token-file`, `--ca-cert`), rejected unknown args like `--token-val` (`exit 40`), enforced `RELEASE_ID_REGEX`, validated regular `0600`/`0400` token files (`validate_and_read_token_file`), and redacted bearer token values in all HTTP/TLS diagnostics (`redact_secret`).
- **Regression Evidence:** `test_verify_gates.py` (`test_cli_malformed_release_id_exit_40`, `test_cli_token_val_arg_rejected_exit_40`, `test_cli_permissive_token_file_exit_20`, `test_cli_auth_invalid_token_401_exit_20_redacted`, plus 37 gate/CLI/TLS tests — 41/41 passing) — **PASS**.

### Defect 14 — `Jenkinsfile` Stage 10 Idempotency Order, Host Label & Honest `post` Cleanup
- **Root Cause:** `Jenkinsfile` header referenced `AlmaLinux 9.4`, Stage 10 risked uploading `$DEVADMIN_TOKEN` before checking existing transaction state or mishandling SSH/unexpected errors, and `post { always }` could not guarantee cleanup if target SSH was unreachable.
- **Implementation Closure:**
  - `Jenkinsfile`: Updated target host comment to `AlmaLinux 10 Hardened Host`; Stage 10 checks `transactions/${TX_ID}.json` FIRST with explicit `if ! CHECK_OUTPUT=$(ssh ...)` error fail-closed and `*)` fail-closed catch-all, transferring `$DEVADMIN_TOKEN` via `printf '%s\n'` only in `NOT_EXISTS)`; preserves Stage 11 `catchError(buildResult: 'UNSTABLE', stageResult: 'FAILURE')`; updates `post { always }` to log explicit warning on SSH cleanup failure while relying on remote orchestrator EXIT trap, reconciler token reaper, and `/run/user/$UID` tmpfs reboot cleanup.
- **Regression Evidence:** `test_jenkinsfile_actual_structure_stage10_execution_and_post_cleanup` (validates real `Jenkinsfile` stages/clauses and executes Stage 10 & `post` bash blocks extracted verbatim from `Jenkinsfile` against mock `ssh` across `COMMITTED`, `ROLLED_BACK`, `ROLLBACK_FAILED`, `NOT_EXISTS`, SSH failure, unexpected state, and unreachable `post` cleanup with token non-leakage check) — **PASS**.

---

## 4. Remaining Limitations & Open Blockers Prior to Live Deployment

1. **Missing `docker/docker-compose.yml` in Repository:** `docker-compose.prod.yml` uses older service names (`control-plane`, `worker-chromium/firefox/webkit`, no `openautomate-nginx`). Materialize Phase 09 §6 `docker/docker-compose.yml` before running Jenkins Stage `Release Bundle Assembly` against the repo root.
2. **Host-Specific Tools Absent on macOS Verification Machine:** `nginx`, `flock`, `groovy`, `promtool`, `alloy`, `trivy`, and `systemd` were not present on the local macOS host (`flock` and `docker` were shimmed in `test_orchestrator_and_recovery.py`). Live execution on AlmaLinux 10 (`egov-oam.pune.cdac.in`) with genuine `docker compose`, `nginx -t`, `systemd-run`, and `openautomate-crash-reconcile.service` remains required.
3. **Existing Pre-Phase-10 Build/Test Baselines Outside Scope:**
   - Default host JVM (`17.0.16`) cannot execute Java 21 test bytecode (`class file version 65.0`). Under Homebrew OpenJDK 25, `openautomate-execution-core` passes (7/7) while `openautomate-backend` reports 2 failures and 193 errors (Spring `ApplicationContext` / Testcontainers environment failures; untouched).
   - `frontend` Vitest suite passes (`49` files, `400` tests), while `npx tsc --noEmit` exits `2` due to 12 pre-existing `TS6133` unused imports/state in `DlqRecordsPage.tsx` and `IncidentsPage.tsx` (untouched).

