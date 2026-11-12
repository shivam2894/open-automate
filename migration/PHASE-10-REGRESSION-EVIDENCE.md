# OpenAutomate Phase 10 — Regression & Build Verification Evidence Ledger

**Date:** 2026-11-11  
**Repository:** `/Users/shivam/Desktop/open-automate` (`branch: java21migration`)  
**Host Environment:** macOS (`x86_64`), `/bin/bash` 3.2.57, `/usr/local/bin/python3`, `/sbin/sha256sum`, `/usr/local/bin/openssl`, `/usr/local/bin/docker`, Maven 3.9.11, Node/npm  
**Tools Unavailable on Host (`NOT_FOUND`):** `nginx`, `flock`, `groovy`, `promtool`, `alloy`, `trivy`

---

## 1. Executed Command Summary (Observed After Final Edits)

| # | Command | Exit Code | Duration | Result / Exact Counts | Notes / Scope |
| :--- | :--- | :---: | :---: | :--- | :--- |
| 1 | `bash -n scripts/deployment/assemble_release_bundle.sh scripts/deployment/orchestrate_deploy.sh scripts/deployment/crash_reconcile.sh` | `0` | <1s | PASS | Syntax valid for all 3 deployment shell scripts |
| 2 | `python3 -m py_compile scripts/deployment/*.py` | `0` | <1s | PASS | Clean bytecode compile for `verify_gates.py`, `test_verify_gates.py`, `test_orchestrator_and_recovery.py` |
| 3 | `python3 scripts/deployment/test_verify_gates.py -v` | `0` | `13.195s` | **41 passed, 0 failed, 0 skipped** | Direct unit + CLI + live HTTP/HTTPS X.509 tests against real `verify_gates.py` |
| 4 | `python3 scripts/deployment/test_orchestrator_and_recovery.py -v` | `0` | `313.926s` | **30 passed, 0 failed, 0 skipped** | Real-workflow & fault-injection suite (80+ subcases); uses local `flock` (`fcntl`), `sleep`, and stateful `docker` CLI shims on macOS |
| 5 | `for t in ...; do command -v "$t"; done; docker compose -f docker-compose.prod.yml config -q` | `0` | <3s | PASS / Tool Inventory | Confirmed `nginx`, `flock`, `groovy`, `promtool`, `alloy`, `trivy` absent; `docker-compose.prod.yml` valid YAML (`config -q` OK), uses pre-Phase-09 service names |
| 6 | `cd frontend && npm test` (`vitest run`) | `0` | `16.69s` | **49 files passed (49), 400 tests passed (400)** | Frontend component & integration Vitest suite |
| 7 | `cd frontend && npx tsc --noEmit` | `2` | ~4s | **FAIL (pre-existing)** | 12 `TS6133` unused symbol errors in `src/pages/admin/DlqRecordsPage.tsx` (4) and `src/pages/admin/IncidentsPage.tsx` (8); untouched out of scope |
| 8 | `mvn test -B` (default JDK `17.0.16`) | `1` | `1.498s` | **FAIL (JDK mismatch)** | Class file version 65.0 (`ExecutionCoreParityTest`) incompatible with host JDK 17 JVM |
| 9 | `JAVA_HOME=/usr/local/Cellar/openjdk/25/libexec/openjdk.jdk/Contents/Home mvn test -B` | `1` | `01:42 min` | **PARTIAL / FAIL (pre-existing)** | `openautomate-execution-core`: 7/7 passed; `openautomate-backend`: 967 run, 2 failures, 193 errors, 0 skipped; `openautomate-worker`: skipped |

---

## 2. `test_verify_gates.py` Inventory (41 Tests — All Passed)

- **Gate 1 (`TestVerifyGates`):** `test_gate_1_success`, `test_gate_1_non_up_status`, `test_gate_1_malformed_json`
- **Gate 2 (`TestVerifyGates`):** `test_gate_2_success`, `test_gate_2_missing_core_job`
- **Gate 3 (`TestVerifyGates`):** `test_gate_3_success`, `test_gate_3_neg1_duplicate_worker_id` through `test_gate_3_neg12_draining_worker` (duplicate worker/UUID, missing/unexpected worker, invalid/noncanonical UUID, naive/malformed timestamp, future/stale heartbeat, terminated/draining status)
- **Gate 4 (`TestVerifyGates`):** `test_gate_4_success`, `test_gate_4_missing_release_id_in_log`
- **Gate 5 (`TestVerifyGates`):** `test_gate_5_success`, `test_gate_5_no_matching_traces`
- **CLI & Auth (`TestVerifyGatesCLI`):** `test_cli_missing_args_exit_40`, `test_cli_malformed_release_id_exit_40`, `test_cli_token_val_arg_rejected_exit_40`, `test_cli_invalid_start_epoch_exit_40`, `test_cli_missing_token_file_exit_20`, `test_cli_permissive_token_file_exit_20` (`0644`), `test_cli_auth_invalid_token_401_exit_20_redacted`, `test_cli_gate1_down_status_exit_10`, `test_cli_gate2_prom_failure_exit_11`, `test_cli_gate3_workers_failure_exit_12`, `test_cli_gate4_loki_failure_exit_13`, `test_cli_gate5_tempo_failure_exit_14`, `test_cli_gate1_retries_exhausted_exit_30`
- **Live TLS X.509 (`TestVerifyGatesCLI`):** `test_tls_trusted_cert_success`, `test_tls_untrusted_cert_fails_exit_21`, `test_tls_expired_cert_fails_exit_21`, `test_tls_hostname_mismatch_fails_exit_21`, `test_tls_missing_ca_file_fails_exit_21`, `test_tls_invalid_or_empty_ca_file_fails_exit_21`

---

## 3. `test_orchestrator_and_recovery.py` Real-Workflow & Fault-Injection Matrix (30 Test Methods — All Passed)

| Area | Test Method | Verified Behavior / Injected Faults |
| :--- | :--- | :--- |
| **Bundle Assembly** | `test_assemble_missing_frontend_dist_fails` | Rejects missing/empty `frontend/dist` (`exit 1`) |
| **Bundle Assembly** | `test_assemble_missing_nginx_conf_fails` | Rejects missing `docker/nginx/conf.d/default.conf` (`exit 1`) |
| **Bundle Assembly** | `test_assemble_nginx_security_headers_and_braces_enforced` | Rejects missing `Strict-Transport-Security` header and unbalanced `}` brace |
| **Symlink Containment** | `test_assemble_symlink_containment_matrix` | Accepts valid internal symlinks; rejects sibling-prefix escape (`staging_bundle_evil`), absolute external `/etc/passwd`, relative traversal, nested traversal, broken symlinks, frontend escape, and multi-hop chained symlink escapes |
| **Digests & Compose** | `test_assemble_strict_build_digests_validation` | Rejects malformed lines, unknown keys, duplicate keys, missing worker digest, mutable tags, tag+digest hybrid, swapped service repo, and mismatched `RELEASE_ID` |
| **Digests & Compose** | `test_assemble_compose_mapping_and_hidden_files` | Preserves `.hidden_meta`, verifies `checksums.sha256`, enforces exact Phase 09 Compose mapping, rejects `build:` directives and `:latest` Nginx tag |
| **Locking & Lockout** | `test_missing_flock_executable_fails_closed` | Fails closed (`exit 1`) when `flock` missing from `PATH` |
| **Locking & Lockout** | `test_concurrent_deploy_and_reconcile_mutual_exclusion` | Mutual exclusion between concurrent orchestrator/reconciler holding `.deploy.lock` |
| **Locking & Lockout** | `test_lockout_created_before_and_post_lock_race` | Rejects deployment (`exit 2`) both when `MAINTENANCE_LOCKOUT` exists pre-lock and when created concurrently while waiting for lock |
| **Lockout Clearance** | `test_clear_lockout_normal_and_emergency_override_contract` | Rejects bare `--force` (`exit 40`), automation identities/env vars, active/corrupt TX blocks, unhealthy containers/TLS under normal clearance; verifies audited `--emergency-override` (`audit/lockout-override-*.json`, `EMERGENCY_LOCKOUT_OVERRIDE`) and verified normal clearance (`OPERATOR_VERIFIED_RECOVERY`) |
| **Window 1 Snapshot Recovery** | `test_reconcile_window1_missing_current_release_and_snapshot_matrix` | Missing `current_release.json` + valid snapshot restores pointer/containers (`REL_B -> REL_A` via stateful `docker` shim)/symlinks & marks `ROLLED_BACK`; missing/corrupt/malformed/tampered snapshot & stale `.prev` without snapshot fail closed (`RECOVERY_REQUIRED` + lockout + `exit 2`); valid snapshot + Docker `up` or Nginx `reload` failure -> `ROLLBACK_FAILED` + lockout + `exit 2` |
| **Window 1 TX Consistency** | `test_reconcile_window1_snapshot_requires_valid_interrupted_tx_matrix` | Verifies missing `current_release.json` + valid snapshot rejects absent TX, terminal `COMMITTED`/`ROLLED_BACK`/`ABORTED` TXs, mismatched/missing `previousReleaseId`, bad `txId`, and `TX_RELEASE_ID == SNAP_ID` with `RECOVERY_REQUIRED` + lockout + `exit 2`; allows full recovery on valid interrupted TX and keeps virgin clean-bootstrap exit `0` |
| **Lockout `dir_fsync` Faults** | `test_clear_lockout_dir_fsync_and_restoration_failures` | Fault-injects `os.unlink`, `os.open` (dir), `os.fsync(dir_fd)` (restores `MAINTENANCE_LOCKOUT` cleanly, exit `1`), and `dir_fsync` + `os.replace` restoration failure (`CRITICAL` exit `2`, zero false success) |
| **TX Resolution vs Restore** | `test_clear_lockout_tx_resolution_failure_and_restore_fault_matrix` | Fault-injects `tx` write failure during `--clear-lockout --emergency-override`: verifies clean restoration + audit JSON (`exit 1`), plus `CRITICAL` (`exit 2`, zero `"MAINTENANCE LOCKOUT RESTORED"`) when temp file write, `os.replace`, or restoration `dir_fsync` (`dir_fsync:=data:2`) fails |
| **E2E Commit & Reconciler** | `test_real_e2e_bootstrap_and_upgrade_commit_with_reconciler_install` | Full Stage 1–7 bootstrap + upgrade commit, atomic `/data/open-automate/bin/crash_reconcile.sh` (`0750`) install, Stage 7 `commitBoundary`, `.prev` preservation, `.committed_release.snapshot` cleanup |
| **Reconciler Safety** | `test_reconciler_version_consistency_and_install_failure` | Detects `PHASE10_CONTRACT_VERSION` mismatch (`99Z.0` != `10F.2`) and injected install `os.replace` failure -> `ABORTED` with unchanged host reconciler binary |
| **Window 1 Rollback** | `test_real_e2e_rollback_window1_preserves_pointer_and_ignores_stale_prev` | Gate 4 (`404`) failure during upgrade triggers full subordinate rollback, restores containers/Nginx/frontend/pointer to `REL_A`, leaves stale `.prev` untouched |
| **Window 1 Pointers** | `test_rollback_window1_pointer_edge_cases` | Restores missing `current_release.json` from `.committed_release.snapshot`; fails closed if snapshot missing despite `.prev`; fails closed if `current_release.json` mismatches |
| **`set -e` Fault Injection** | `test_rollback_failure_docker_up_nginx_test_reload_and_digest_under_set_e` | Injects failures at `ROLLING_BACK:up`, `ROLLING_BACK:nginx_t`, `ROLLING_BACK:nginx_reload`, `ROLLING_BACK:inspect_cp` -> all transition to `ROLLBACK_FAILED` + `MAINTENANCE_LOCKOUT` + `exit 2` |
| **`set -e` Fault Injection** | `test_rollback_failure_symlinks_tx_write_and_lockout_write_under_set_e` | Injects `OSError` / probe failures on Nginx symlink swap, Frontend symlink swap, readiness probe, `tx ROLLED_BACK` write, and `MAINTENANCE_LOCKOUT` write -> all exit `2` without masking |
| **Reconciler Window 1** | `test_reconcile_window1_injected_docker_and_nginx_failures` | Injects `up` & `nginx_reload` failures during Window 1 `crash_reconcile.sh` -> `ROLLBACK_FAILED` + `MAINTENANCE_LOCKOUT` + `exit 2` |
| **TLS Matrix** | `test_rollback_tls_validation_matrix` | Rejects untrusted CA, expired leaf, hostname mismatch, missing CA, and corrupt/empty CA using live HTTPS servers & OpenSSL certificates |
| **Digest/Checksum Integrity** | `test_rollback_mandatory_digests_and_checksum_matrix` | Rejects empty/malformed/mismatched `validate_release_manifest_digests` and tampered previous `release-manifest.json` (`PREVIOUS_MANIFEST_CHECKSUM_MISMATCH`) |
| **Exact Symlinks** | `test_rollback_exact_frontend_and_nginx_symlinks` | Rejects sibling-prefix frontend symlink (`REL_A_evil`), stray `rogue.conf` (`inventory mismatch`), and non-symlink regular `default.conf` (`not a symlink`) |
| **Worker Grid Comp 2** | `test_worker_grid_rollback_validation_matrix` | Rejects missing worker, duplicate incarnation UUID, stale heartbeat, `DRAINING` status, and noncanonical uppercase UUID |
| **Terminal Reconciliation** | `test_reconcile_terminal_state_verification_matrix` | Passes when terminal `COMMITTED` containers match; engages `MAINTENANCE_LOCKOUT` (`CONTROL_PLANE_IMAGE_MISMATCH` / `WORKER_IMAGE_MISMATCH`) when drifted |
| **Window 2 Auth** | `test_reconcile_window2_post_reboot_credentials_and_commit` | Resolves `/data/open-automate/secrets/reconcile-devadmin.token` (`0600`), commits Window 2; fails closed (`RECOVERY_REQUIRED`) on missing, `0644` (with redaction), and `401` token |
| **Window 2 Option B** | `test_reconcile_window2_failed_gates_and_prev_pointer_matrix` | Case 5 valid `.prev` restores pointer + locks `RECOVERY_REQUIRED` without claiming container rollback; Cases 6/7/8a/8b (missing, corrupt JSON, SHA-256 tamper, valid SHA-256 + mismatched `releaseId`) refuse pointer overwrite and lock |
| **Power-Loss Durability** | `test_durability_syscall_order_and_injected_failures` | Instruments `atomic_durable_write` via `sitecustomize.py` confirming `file_fsync -> replace -> dir_fsync` ordering and fail-closed propagation on injected `write`, `file_fsync`, `replace`, `dir_fsync` errors |
| **Jenkinsfile** | `test_jenkinsfile_actual_structure_stage10_execution_and_post_cleanup` | Asserts real `Jenkinsfile` clauses (`AlmaLinux 10`, `catchError`, `printf '%s\n'`, `systemd-run`) and runs extracted Stage 10 & `post` shell blocks against mock `ssh` across 7 scenarios |

---

## 4. Known Test Harness Substitutions

1. `flock` CLI: Implemented in temporary test `PATH` wrapping Python `fcntl.flock()` because macOS omits GNU `util-linux` `flock`.
2. `docker` CLI: Mocked per-scenario (supporting both static digest overrides and stateful `MOCK_DOCKER_USE_STATE=1` tracking of `compose up` image digests) to simulate `docker inspect`, pre-activation/post-activation `nginx -t` / `nginx -s reload` / `compose up`, and `ROLLING_BACK:*` failures.
3. `sleep` CLI: No-op shim in `test_orchestrator_and_recovery.py` `PATH` to keep retry loops fast inside automated tests.
4. `sitecustomize.py`: Standard-library `builtins.open`, `os.open`, `os.close`, `os.unlink`, `os.remove`, `os.fsync`, and `os.replace` wrapper used strictly in temporary test subprocess `PYTHONPATH` to verify syscall order and inject I/O faults (single-shot, exact basename `=name`, or Nth-hit across subprocesses via `INSTR_HIT_FILE`).
5. `ssh` CLI (Jenkins Stage 10/`post` test only): Stateful Python mock recording remote commands and returning exit codes per scenario while executing Stage 10 and `post` scripts extracted directly from repository `Jenkinsfile`.

