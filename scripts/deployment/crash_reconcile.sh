#!/usr/bin/env bash
# ==============================================================================
# OpenAutomate — Phase 10: Host Crash Reconciliation & Disaster Recovery Utility
# Governed by: migration/PHASE-10-JENKINS-CICD-INTEGRATION.md (Revision 10F)
# Hardened reconciliation of dual-file commit boundaries, strict TLS/auth, and lockouts.
# ==============================================================================
set -eo pipefail

PHASE10_CONTRACT_VERSION="10F.2"
DEPLOY_BASE_PATH="${DEPLOY_BASE_PATH:-/data/open-automate}"
LOCKOUT_FILE="${DEPLOY_BASE_PATH}/MAINTENANCE_LOCKOUT"
LOCK_FILE="${DEPLOY_BASE_PATH}/.deploy.lock"
CURRENT_RELEASE_FILE="${DEPLOY_BASE_PATH}/current_release.json"
PREV_RELEASE_FILE="${DEPLOY_BASE_PATH}/current_release.json.prev"
PREV_SNAPSHOT_FILE="${DEPLOY_BASE_PATH}/.committed_release.snapshot"
TRANSACTIONS_DIR="${DEPLOY_BASE_PATH}/transactions"
TARGET_HOST="${TARGET_HOST:-egov-oam.pune.cdac.in}"
CA_CERT="${CA_CERT:-${DEPLOY_BASE_PATH}/nginx/certs/ca.crt}"
DEVADMIN_TOKEN_FILE="${DEVADMIN_TOKEN_FILE:-}"
RECONCILE_TOKEN_FILE="${RECONCILE_TOKEN_FILE:-${DEPLOY_BASE_PATH}/secrets/reconcile-devadmin.token}"

MODE="status"
EMERGENCY_OVERRIDE=false
OPERATOR_ID=""
OVERRIDE_REASON=""
CLI_TOKEN_FILE=""
IN_CRITICAL_SECTION=false
TX_ID=""
TX_RELEASE_ID=""
RESOLVED_TOKEN_FILE=""

usage() {
    echo "Usage: $0 [--status | --reconcile | --clear-lockout] [--emergency-override --operator <ID> --reason <TEXT>] [--devadmin-token-file <PATH>]" >&2
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --status)
            MODE="status"
            shift
            ;;
        --reconcile)
            MODE="reconcile"
            shift
            ;;
        --clear-lockout)
            MODE="clear-lockout"
            shift
            ;;
        --force)
            echo "ERROR: Bare --force lockout bypass is disabled. Use --clear-lockout --emergency-override --operator <ID> --reason <TEXT>." >&2
            exit 40
            ;;
        --emergency-override)
            EMERGENCY_OVERRIDE=true
            shift
            ;;
        --operator)
            if [ -z "${2:-}" ]; then
                echo "ERROR: --operator requires an operator identity argument" >&2
                exit 40
            fi
            OPERATOR_ID="$2"
            shift 2
            ;;
        --reason)
            if [ -z "${2:-}" ]; then
                echo "ERROR: --reason requires a descriptive override reason" >&2
                exit 40
            fi
            OVERRIDE_REASON="$2"
            shift 2
            ;;
        --devadmin-token-file)
            if [ -z "${2:-}" ]; then
                echo "ERROR: --devadmin-token-file requires a path argument" >&2
                exit 40
            fi
            CLI_TOKEN_FILE="$2"
            shift 2
            ;;
        *)
            echo "Unknown argument: $1" >&2
            usage
            exit 40
            ;;
    esac
done

if [ "${EMERGENCY_OVERRIDE}" = "true" ] || [ -n "${OPERATOR_ID}" ] || [ -n "${OVERRIDE_REASON}" ]; then
    if [ "${MODE}" != "clear-lockout" ] || [ "${EMERGENCY_OVERRIDE}" != "true" ]; then
        echo "ERROR: --emergency-override, --operator, and --reason may only be used together with --clear-lockout." >&2
        exit 40
    fi
    if [ -n "${JENKINS_URL:-}${JENKINS_HOME:-}${HUDSON_URL:-}${INVOCATION_ID:-}${SYSTEMD_EXEC_PID:-}" ]; then
        echo "ERROR: Emergency lockout override cannot be invoked automatically by Jenkins or systemd!" >&2
        exit 40
    fi
    if ! python3 -c '
import sys, re
op, reason = sys.argv[1].strip(), sys.argv[2].strip()
if not op or not re.fullmatch(r"[a-zA-Z0-9._@-]{2,64}", op):
    print("ERROR: --operator must match ^[a-zA-Z0-9._@-]{2,64}$!", file=sys.stderr)
    sys.exit(1)
if op.lower() in ("auto", "automation", "jenkins", "systemd", "unknown", "none", "root-auto"):
    print(f"ERROR: Rejected non-operator identity {op!r} for emergency override!", file=sys.stderr)
    sys.exit(1)
if len(reason) < 10:
    print("ERROR: --reason must be at least 10 characters explaining manual verification and cause!", file=sys.stderr)
    sys.exit(1)
' "${OPERATOR_ID}" "${OVERRIDE_REASON}"; then
        exit 40
    fi
fi

echo "=== OpenAutomate Disaster Recovery & Crash Reconciliation Utility (Contract: ${PHASE10_CONTRACT_VERSION}) ==="

on_exit_guard() {
    local rc=$?
    set +e
    if [ "${IN_CRITICAL_SECTION}" = "true" ] && [ $rc -ne 0 ]; then
        echo "CRITICAL: Unexpected termination (exit=${rc}) during crash reconciliation! Engaging durable lockout." >&2
        if ! establish_lockout "RECONCILER_UNEXPECTED_EXIT_${rc}"; then
            echo "FATAL: Failed writing MAINTENANCE_LOCKOUT in reconciler exit guard!" >&2
        fi
    fi
    # Clean up expired volatile runtime tokens for terminal transactions
    local run_dir="/run/user/$(id -u)"
    if [ -d "${run_dir}" ]; then
        python3 -c '
import os, sys, time, json
run_dir, tx_dir = sys.argv[1], sys.argv[2]
keep = os.path.abspath(sys.argv[3]) if sys.argv[3] else ""
now = time.time()
for name in os.listdir(run_dir):
    if not (name.startswith("deploy-tx-") and name.endswith(".token")):
        continue
    fpath = os.path.join(run_dir, name)
    if os.path.abspath(fpath) == keep:
        continue
    txp = os.path.join(tx_dir, name[len("deploy-"):-len(".token")] + ".json")
    try:
        rm = (now - os.lstat(fpath).st_mtime > 1800)
        if not rm and os.path.isfile(txp):
            rm = json.load(open(txp, "r", encoding="utf-8")).get("state", "") in ("COMMITTED", "ROLLED_BACK", "ABORTED")
        if rm:
            os.remove(fpath)
    except Exception:
        pass
' "${run_dir}" "${TRANSACTIONS_DIR}" "${RESOLVED_TOKEN_FILE:-}" 2>/dev/null || true
    fi
}
trap on_exit_guard EXIT INT TERM

# ------------------------------------------------------------------------------
# Durable Persistence & Atomic Filesystem Helpers (No error suppression!)
# ------------------------------------------------------------------------------
atomic_durable_write() {
    local target_path="$1"
    local content="$2"
    python3 -c '
import os, sys
target_path = sys.argv[1]
content = sys.argv[2]
parent_dir = os.path.dirname(os.path.abspath(target_path))
os.makedirs(parent_dir, exist_ok=True)
tmp_path = f"{target_path}.tmp.{os.getpid()}"
try:
    with open(tmp_path, "w", encoding="utf-8") as f:
        f.write(content)
        f.flush()
        os.fsync(f.fileno())
    os.replace(tmp_path, target_path)
    dir_fd = os.open(parent_dir, os.O_RDONLY)
    try:
        os.fsync(dir_fd)
    finally:
        os.close(dir_fd)
except Exception:
    if os.path.exists(tmp_path):
        try:
            os.remove(tmp_path)
        except OSError:
            pass
    raise
' "${target_path}" "${content}"
}

atomic_durable_copy_file() {
    local src_path="$1"
    local dst_path="$2"
    local mode_oct="${3:-0640}"
    python3 -c '
import os, sys
src_path = sys.argv[1]
dst_path = sys.argv[2]
mode_val = int(sys.argv[3], 8)
parent_dir = os.path.dirname(os.path.abspath(dst_path))
os.makedirs(parent_dir, exist_ok=True)
tmp_path = f"{dst_path}.tmp.{os.getpid()}"
try:
    with open(src_path, "rb") as sf:
        data = sf.read()
    with open(tmp_path, "wb") as df:
        df.write(data)
        df.flush()
        os.fsync(df.fileno())
    os.chmod(tmp_path, mode_val)
    os.replace(tmp_path, dst_path)
    dir_fd = os.open(parent_dir, os.O_RDONLY)
    try:
        os.fsync(dir_fd)
    finally:
        os.close(dir_fd)
except Exception:
    if os.path.exists(tmp_path):
        try:
            os.remove(tmp_path)
        except OSError:
            pass
    raise
' "${src_path}" "${dst_path}" "${mode_oct}"
}

atomic_symlink_replace() {
    local link_target="$1"
    local link_path="$2"
    local tmp_link="${link_path}.tmp.$$"
    if ! ln -sfn "${link_target}" "${tmp_link}"; then
        rm -f "${tmp_link}" 2>/dev/null || true
        return 1
    fi
    if ! python3 -c '
import os, sys
src_link = sys.argv[1]
dst_link = sys.argv[2]
parent_dir = os.path.dirname(os.path.abspath(dst_link))
os.replace(src_link, dst_link)
dir_fd = os.open(parent_dir, os.O_RDONLY)
try:
    os.fsync(dir_fd)
finally:
    os.close(dir_fd)
' "${tmp_link}" "${link_path}"; then
        rm -f "${tmp_link}" 2>/dev/null || true
        return 1
    fi
}

establish_lockout() {
    local reason="${1:-UNSPECIFIED_RECOVERY_FAILURE}"
    local now
    now=$(date -u +"%Y-%m-%dT%H:%M:%SZ" 2>/dev/null || echo "unknown")
    local payload
    payload=$(python3 -c '
import json, sys
print(json.dumps({
    "lockedAt": sys.argv[1],
    "reason": sys.argv[2],
    "txId": sys.argv[3],
    "releaseId": sys.argv[4]
}, indent=2))
' "${now}" "${reason}" "${TX_ID:-unknown}" "${TX_RELEASE_ID:-unknown}") || return 1

    if ! atomic_durable_write "${LOCKOUT_FILE}" "${payload}"; then
        echo "FATAL: Failed to durably write MAINTENANCE_LOCKOUT at '${LOCKOUT_FILE}' (reason: ${reason})!" >&2
        return 1
    fi
    echo "MAINTENANCE LOCKOUT ENGAGED: ${LOCKOUT_FILE} (reason: ${reason})" >&2
    return 0
}

restore_lockout_marker_from_backup() {
    local lockout_path="$1"
    local parent_dir="$2"
    local backup_b64="$3"
    local orig_mode_oct="${4:-0o640}"
    local trigger_err="$5"

    echo "ERROR: ${trigger_err}. Attempting durable restoration of ${lockout_path}..." >&2
    set +e
    python3 -c '
import base64, os, sys

lockout_path = sys.argv[1]
parent_dir = sys.argv[2]
backup_bytes = base64.b64decode(sys.argv[3].encode("ascii"))
mode_val = int(sys.argv[4], 8)
tmp_path = f"{lockout_path}.restore.{os.getpid()}"

try:
    with open(tmp_path, "wb") as rf:
        rf.write(backup_bytes)
        rf.flush()
        os.fsync(rf.fileno())
    os.chmod(tmp_path, mode_val)
    os.replace(tmp_path, lockout_path)
    r_fd = os.open(parent_dir, os.O_RDONLY)
    try:
        os.fsync(r_fd)
    finally:
        os.close(r_fd)
    if not os.path.isfile(lockout_path):
        raise FileNotFoundError(f"Restored marker absent after replace/fsync: {lockout_path}")
except Exception as err:
    try:
        if os.path.exists(tmp_path):
            os.remove(tmp_path)
    except OSError:
        pass
    print(
        f"CRITICAL: Failed durably restoring maintenance lockout {lockout_path} ({err})! "
        "Manual intervention immediately required!",
        file=sys.stderr,
    )
    sys.exit(2)

print(f"MAINTENANCE LOCKOUT RESTORED: {lockout_path}", file=sys.stderr)
sys.exit(1)
' "${lockout_path}" "${parent_dir}" "${backup_b64}" "${orig_mode_oct}"
    local rc=$?
    set -e
    return ${rc}
}

write_tx_record_state() {
    local tx_file="$1"
    local tx_id="$2"
    local rel_id="$3"
    local state="$4"
    local reason="$5"
    local prev_rel="${6:-}"
    local extra_json="${7:-}"
    local now
    now=$(date -u +"%Y-%m-%dT%H:%M:%SZ")
    local payload
    payload=$(python3 -c '
import json, sys
obj = {
    "txId": sys.argv[1],
    "releaseId": sys.argv[2],
    "state": sys.argv[3],
    "reason": sys.argv[4],
    "updatedAt": sys.argv[5],
}
if sys.argv[6]:
    obj["previousReleaseId"] = sys.argv[6]
if sys.argv[7]:
    extra = json.loads(sys.argv[7])
    if isinstance(extra, dict):
        obj.update(extra)
print(json.dumps(obj, indent=2))
' "${tx_id}" "${rel_id}" "${state}" "${reason}" "${now}" "${prev_rel}" "${extra_json}") || return 1
    atomic_durable_write "${tx_file}" "${payload}" || return 1
}

fail_recovery() {
    local target_state="${1:-RECOVERY_REQUIRED}"
    local reason="${2:-RECOVERY_STEP_FAILED}"
    set +e
    IN_CRITICAL_SECTION=false
    echo "CRITICAL: Crash recovery failed closed (${target_state}: ${reason})." >&2
    if [ -n "${LATEST_TX_FILE:-}" ] && [ -n "${TX_ID:-}" ] && [ -n "${TX_RELEASE_ID:-}" ]; then
        if ! write_tx_record_state "${LATEST_TX_FILE}" "${TX_ID}" "${TX_RELEASE_ID}" "${target_state}" "${reason}" "${TX_PREV_RELEASE_ID:-}"; then
            echo "ERROR: Failed to persist transaction state '${target_state}' to '${LATEST_TX_FILE}'!" >&2
        fi
    fi
    if ! establish_lockout "${reason}"; then
        echo "CRITICAL: Failed to persist MAINTENANCE_LOCKOUT! Manual intervention immediately required!" >&2
    fi
    exit 2
}

# ------------------------------------------------------------------------------
# Strict Token, TLS CA, HTTPS Probe, and Manifest Validators
# ------------------------------------------------------------------------------
validate_token_file() {
    local token_file="$1"
    python3 -c '
import os, sys, stat
tf = sys.argv[1]
if not tf:
    print("ERROR: Credential token file path is empty.", file=sys.stderr)
    sys.exit(1)
try:
    st = os.lstat(tf)
except OSError as e:
    print(f"ERROR: Token file missing or inaccessible ({tf}): {e}", file=sys.stderr)
    sys.exit(1)
if not stat.S_ISREG(st.st_mode):
    print(f"ERROR: Token file must be a regular file (symlinks/directories rejected): {tf}", file=sys.stderr)
    sys.exit(1)
if (st.st_mode & 0o077) != 0:
    print(f"ERROR: Token file {tf} has insecure permissions {oct(stat.S_IMODE(st.st_mode))}; expected owner-only (0600/0400).", file=sys.stderr)
    sys.exit(1)
if st.st_uid not in (os.geteuid(), 0):
    print(f"ERROR: Token file {tf} owner invalid (uid={st.st_uid}).", file=sys.stderr)
    sys.exit(1)
try:
    with open(tf, "r", encoding="utf-8") as f:
        val = f.read().strip()
except Exception as e:
    print(f"ERROR: Unreadable token file {tf}: {e}", file=sys.stderr)
    sys.exit(1)
if not val:
    print(f"ERROR: Token file {tf} is empty.", file=sys.stderr)
    sys.exit(1)
' "${token_file}"
}

resolve_reconcile_token_file() {
    local tx_id="$1"
    local explicit_tf="${CLI_TOKEN_FILE:-${DEVADMIN_TOKEN_FILE:-}}"

    if [ -n "${explicit_tf}" ]; then
        if ! validate_token_file "${explicit_tf}"; then
            echo "ERROR: Explicitly configured reconciler credential file '${explicit_tf}' is missing or invalid!" >&2
            return 1
        fi
        RESOLVED_TOKEN_FILE="${explicit_tf}"
        return 0
    fi

    # Same-boot runtime volatile token (present if orchestrator crashed without host reboot)
    local volatile_tf="/run/user/$(id -u)/deploy-${tx_id}.token"
    if [ -e "${volatile_tf}" ] || [ -L "${volatile_tf}" ]; then
        if ! validate_token_file "${volatile_tf}"; then
            echo "ERROR: Volatile transaction token file '${volatile_tf}' failed security validation!" >&2
            return 1
        fi
        RESOLVED_TOKEN_FILE="${volatile_tf}"
        return 0
    fi

    # Post-reboot persistent reconciler credential on host storage (/data/open-automate/secrets/reconcile-devadmin.token)
    if [ -e "${RECONCILE_TOKEN_FILE}" ] || [ -L "${RECONCILE_TOKEN_FILE}" ]; then
        if ! validate_token_file "${RECONCILE_TOKEN_FILE}"; then
            echo "ERROR: Host persistent reconciler credential '${RECONCILE_TOKEN_FILE}' failed validation!" >&2
            return 1
        fi
        RESOLVED_TOKEN_FILE="${RECONCILE_TOKEN_FILE}"
        return 0
    fi

    echo "ERROR: No valid reconciler authentication credential found (checked volatile '${volatile_tf}' and persistent '${RECONCILE_TOKEN_FILE}')!" >&2
    return 1
}

validate_ca_cert() {
    local ca_path="$1"
    python3 -c '
import os, sys, ssl
ca = sys.argv[1]
if not ca or not os.path.isfile(ca) or os.path.getsize(ca) <= 0:
    print(f"ERROR: Required TLS CA certificate file missing or empty: {ca!r}", file=sys.stderr)
    sys.exit(1)
try:
    ctx = ssl.create_default_context(cafile=ca)
    if not ctx.get_ca_certs():
        raise ssl.SSLError("No X.509 CA certificates found in file")
except Exception as e:
    print(f"ERROR: Invalid TLS CA certificate file ({ca}): {e}", file=sys.stderr)
    sys.exit(1)
' "${ca_path}"
}

https_verified_get() {
    local url="$1"
    local target_host="$2"
    local ca_cert="$3"
    local token_file="${4:-}"
    python3 -c '
import os, sys, ssl, stat, urllib.request

url = sys.argv[1]
target_host = sys.argv[2]
ca_cert = sys.argv[3]
token_file = sys.argv[4] if len(sys.argv) > 4 else ""

if not ca_cert or not os.path.isfile(ca_cert) or os.path.getsize(ca_cert) <= 0:
    print(f"TLS Error: Missing or empty CA certificate file: {ca_cert!r}", file=sys.stderr)
    sys.exit(21)

try:
    ctx = ssl.create_default_context(cafile=ca_cert)
    ctx.check_hostname = True
    ctx.verify_mode = ssl.CERT_REQUIRED
    if not ctx.get_ca_certs():
        raise ssl.SSLError(f"No CA certificates loaded from {ca_cert}")
except Exception as e:
    print(f"TLS Error: Invalid CA certificate {ca_cert}: {e}", file=sys.stderr)
    sys.exit(21)

headers = {"User-Agent": "OpenAutomate-CrashReconciler/1.0", "Host": target_host}
token = ""
if token_file:
    try:
        st = os.lstat(token_file)
        if not stat.S_ISREG(st.st_mode) or (st.st_mode & 0o077) != 0 or st.st_uid not in (os.geteuid(), 0):
            print(f"Auth Error: Token file invalid type/permissions/owner: {token_file}", file=sys.stderr)
            sys.exit(20)
        with open(token_file, "r", encoding="utf-8") as tf:
            token = tf.read().strip()
        if not token:
            print(f"Auth Error: Token file empty: {token_file}", file=sys.stderr)
            sys.exit(20)
        headers["Authorization"] = f"Bearer {token}"
    except SystemExit:
        raise
    except Exception as e:
        print(f"Auth Error: Failed reading token file {token_file}: {e}", file=sys.stderr)
        sys.exit(20)

if not url.startswith("https://"):
    print(f"TLS Error: Refusing insecure non-HTTPS URL: {url}", file=sys.stderr)
    sys.exit(21)

req = urllib.request.Request(url, headers=headers)
try:
    with urllib.request.urlopen(req, context=ctx, timeout=10) as res:
        if res.status != 200:
            print(f"HTTP Error: {url} returned status {res.status}", file=sys.stderr)
            sys.exit(1)
        sys.stdout.write(res.read().decode("utf-8"))
except Exception as e:
    msg = str(e)
    if token:
        msg = msg.replace(token, "[REDACTED]")
    print(f"HTTPS Request Failed ({url}): {msg}", file=sys.stderr)
    sys.exit(1)
' "${url}" "${target_host}" "${ca_cert}" "${token_file}"
}

validate_release_manifest_digests() {
    local manifest_path="$1"
    local expected_release_id="$2"
    python3 -c '
import json, sys, re

manifest_path = sys.argv[1]
expected_rel = sys.argv[2]
digest_re = re.compile(r"^([a-zA-Z0-9._-]+(?::[0-9]+)?/)?[a-z0-9._/-]+@sha256:[a-f0-9]{64}$")

try:
    with open(manifest_path, "r", encoding="utf-8") as f:
        m = json.load(f)
except Exception as e:
    print(f"ERROR: Failed parsing manifest {manifest_path}: {e}", file=sys.stderr)
    sys.exit(1)

rel_id = m.get("releaseId")
if not rel_id or (expected_rel and rel_id != expected_rel):
    print(f"ERROR: Manifest releaseId {rel_id!r} != expected {expected_rel!r}", file=sys.stderr)
    sys.exit(1)
if not re.fullmatch(r"release-[0-9]{8}-[a-zA-Z0-9]+-b[0-9]+", str(rel_id)):
    print(f"ERROR: Manifest releaseId {rel_id!r} does not match canonical format!", file=sys.stderr)
    sys.exit(1)

images = m.get("images")
if not isinstance(images, dict):
    print(f"ERROR: Manifest {manifest_path} missing images object!", file=sys.stderr)
    sys.exit(1)

cp = images.get("controlPlane")
wk = images.get("worker")
if not isinstance(cp, str) or not digest_re.fullmatch(cp):
    print(f"ERROR: Missing or malformed controlPlane digest in {manifest_path}: {cp!r}", file=sys.stderr)
    sys.exit(1)
if not isinstance(wk, str) or not digest_re.fullmatch(wk):
    print(f"ERROR: Missing or malformed worker digest in {manifest_path}: {wk!r}", file=sys.stderr)
    sys.exit(1)

if not cp.split("@", 1)[0].endswith("control-plane"):
    print(f"ERROR: controlPlane digest does not belong to control-plane image: {cp!r}", file=sys.stderr)
    sys.exit(1)
if not wk.split("@", 1)[0].endswith("worker"):
    print(f"ERROR: worker digest does not belong to worker image: {wk!r}", file=sys.stderr)
    sys.exit(1)

print(f"{cp}|{wk}")
' "${manifest_path}" "${expected_release_id}"
}

verify_committed_release_artifacts_and_checksums() {
    local rel_id="$1"
    local rel_dir="${DEPLOY_BASE_PATH}/releases/${rel_id}"
    local rel_compose="${rel_dir}/docker-compose.release.yml"
    [ -f "${rel_compose}" ] || rel_compose="${rel_dir}/docker-compose.prod.yml"
    local rel_frontend="${DEPLOY_BASE_PATH}/frontend/releases/${rel_id}"
    local rel_nginx="${DEPLOY_BASE_PATH}/nginx/conf.d/releases/${rel_id}"
    local rel_manifest="${rel_dir}/release-manifest.json"
    local rel_checksums="${rel_dir}/checksums.sha256"

    if [ ! -f "${rel_compose}" ] || [ ! -d "${rel_frontend}" ] || [ ! -f "${rel_frontend}/index.html" ] || [ ! -d "${rel_nginx}" ] || [ ! -f "${rel_nginx}/default.conf" ] || [ ! -f "${rel_manifest}" ]; then
        echo "MISSING_RECOVERY_ARTIFACTS"
        return 1
    fi

    if [ ! -f "${rel_checksums}" ]; then
        echo "COMMITTED_RELEASE_CHECKSUMS_MISSING"
        return 1
    fi

    if ! python3 -c '
import os, sys, hashlib
base, cid, csum = sys.argv[1], sys.argv[2], sys.argv[3]
manifest_verified = False
for raw in open(csum, "r", encoding="utf-8"):
    raw = raw.rstrip("\n")
    if not raw:
        continue
    parts = raw.split(None, 1)
    if len(parts) != 2:
        sys.exit(1)
    h, rel = parts
    rel = rel.strip()
    if rel.startswith("./"):
        rel = rel[2:]
    if rel == "release-manifest.json":
        t = os.path.join(base, "releases", cid, "release-manifest.json")
        manifest_verified = True
    elif rel == "docker-compose.release.yml":
        t = os.path.join(base, "releases", cid, "docker-compose.release.yml")
    elif rel.startswith("nginx/conf.d/"):
        t = os.path.join(base, "nginx", "conf.d", "releases", cid, rel[len("nginx/conf.d/"):])
    elif rel.startswith("frontend/"):
        t = os.path.join(base, "frontend", "releases", cid, rel[len("frontend/"):])
    elif rel in ("verify_gates.py", "crash_reconcile.sh", "build.digests"):
        t = os.path.join(base, "releases", cid, rel)
    else:
        continue
    if not os.path.isfile(t):
        sys.exit(1)
    calc = hashlib.sha256(open(t, "rb").read()).hexdigest()
    if calc != h:
        sys.exit(1)
if not manifest_verified:
    sys.exit(1)
' "${DEPLOY_BASE_PATH}" "${rel_id}" "${rel_checksums}"; then
        echo "COMMITTED_RELEASE_CHECKSUM_MISMATCH"
        return 1
    fi
    return 0
}

verify_docker_container_digest() {
    local container_name="$1"
    local expected_digest="$2"
    local running_img
    running_img=$(docker inspect --format='{{.Config.Image}}' "${container_name}" 2>/dev/null || true)
    if [ -z "${running_img}" ]; then
        echo "Container '${container_name}' not running or missing!" >&2
        return 1
    fi
    if [ "${running_img}" = "${expected_digest}" ]; then
        return 0
    fi
    local repo_digests
    repo_digests=$(docker inspect --format='{{range .RepoDigests}}{{.}} {{end}}' "${container_name}" 2>/dev/null || true)
    python3 -c '
import sys
expected = sys.argv[1]
digests = sys.argv[2].split()
sys.exit(0 if expected in digests else 1)
' "${expected_digest}" "${repo_digests}"
}

# ------------------------------------------------------------------------------
# 1. Status Mode
# ------------------------------------------------------------------------------
inspect_status() {
    echo "--- System Status Inspection ---"
    if [ -f "${LOCKOUT_FILE}" ]; then
        echo "[!] MAINTENANCE LOCKOUT: ENGAGED (${LOCKOUT_FILE} exists)"
        cat "${LOCKOUT_FILE}" 2>/dev/null || true
    else
        echo "[o] Maintenance Lockout: Disengaged"
    fi

    if [ -f "${CURRENT_RELEASE_FILE}" ]; then
        echo "Active Release Manifest (${CURRENT_RELEASE_FILE}):"
        cat "${CURRENT_RELEASE_FILE}"
        echo ""
    else
        echo "[!] Active Release Manifest NOT FOUND (Host in un-bootstrapped state)"
    fi

    echo "Frontend Symlink:"
    if [ -L "${DEPLOY_BASE_PATH}/frontend/current" ]; then
        ls -ld "${DEPLOY_BASE_PATH}/frontend/current"
    else
        echo "  Not found or not a symlink"
    fi

    echo "Nginx Conf.d Symlinks:"
    if [ -d "${DEPLOY_BASE_PATH}/nginx/conf.d" ]; then
        ls -l "${DEPLOY_BASE_PATH}/nginx/conf.d"/*.conf 2>/dev/null || echo "  No .conf symlinks"
    fi

    echo "Recent Transactions:"
    if [ -d "${TRANSACTIONS_DIR}" ]; then
        # shellcheck disable=SC2012
        ls -lt "${TRANSACTIONS_DIR}"/*.json 2>/dev/null | head -n 3 || echo "  No transactions recorded"
    fi
}

# ------------------------------------------------------------------------------
# 2. Clear Maintenance Lockout Mode (Race-Safe & Recovery-Verified)
# ------------------------------------------------------------------------------
clear_lockout() {
    echo "--- Clear Maintenance Lockout Routine ---"

    # Require flock & hold exclusive deployment lock before checking or modifying lockout
    if ! command -v flock >/dev/null 2>&1; then
        echo "ERROR: Required locking utility 'flock' is missing from PATH." >&2
        exit 1
    fi
    mkdir -p "${TRANSACTIONS_DIR}"
    touch "${LOCK_FILE}"
    exec 200>"${LOCK_FILE}"
    if ! flock -x -n 200; then
        echo "ERROR: Another deployment or reconciliation process is currently active." >&2
        exit 1
    fi

    if [ ! -f "${LOCKOUT_FILE}" ]; then
        echo "Maintenance lockout is not currently engaged."
        exit 0
    fi

    # Never clear lockout if ANY active/incomplete or corrupt transaction exists (even with --force!)
    local latest_unrecovered_tx=""
    local latest_info=""
    if [ -d "${TRANSACTIONS_DIR}" ]; then
        if ! latest_info=$(python3 -c '
import os, sys, json, glob

tx_dir = sys.argv[1]
files = sorted(glob.glob(os.path.join(tx_dir, "*.json")), key=os.path.getmtime, reverse=True)
in_flight = {"PENDING", "PRECHECK", "STAGED", "PREPARED", "ACTIVATING", "ACTIVE", "VERIFYING", "ROLLING_BACK"}
latest_failed = ""

for idx, tf in enumerate(files):
    try:
        with open(tf, "r", encoding="utf-8") as f:
            d = json.load(f)
        s = d.get("state")
        r = d.get("releaseId")
        t = d.get("txId")
        if not s or not r or not t:
            raise ValueError("Missing required keys")
    except Exception as e:
        print(f"ERROR: Corrupt transaction record blocks lockout clearance ({tf}): {e}", file=sys.stderr)
        sys.exit(2)

    if s in in_flight:
        print(f"ERROR: Active/incomplete transaction {t} in state {s} blocks lockout clearance!", file=sys.stderr)
        sys.exit(2)

    if idx == 0 and s in ("ROLLBACK_FAILED", "RECOVERY_REQUIRED"):
        prev_r = d.get("previousReleaseId", "")
        latest_failed = f"{tf}|{t}|{r}|{s}|{prev_r}"

print(latest_failed)
' "${TRANSACTIONS_DIR}"); then
            exit 1
        fi
        latest_unrecovered_tx="${latest_info}"
    fi

    if [ "${EMERGENCY_OVERRIDE}" != "true" ]; then
        echo "Validating full system recovery before clearing lockout..."

        # Must have valid current_release.json & matching running containers
        if [ ! -f "${CURRENT_RELEASE_FILE}" ]; then
            echo "ERROR: ${CURRENT_RELEASE_FILE} missing! Cannot verify recovery during normal lockout clearance." >&2
            exit 1
        fi

        local cur_rel_id cur_digests cur_cp cur_w
        if ! cur_rel_id=$(python3 -c 'import json, sys; print(json.load(open(sys.argv[1])).get("releaseId",""))' "${CURRENT_RELEASE_FILE}") || [ -z "${cur_rel_id}" ]; then
            echo "ERROR: Invalid ${CURRENT_RELEASE_FILE}; cannot verify recovery." >&2
            exit 1
        fi
        if ! cur_digests=$(validate_release_manifest_digests "${CURRENT_RELEASE_FILE}" "${cur_rel_id}"); then
            echo "ERROR: ${CURRENT_RELEASE_FILE} lacks valid digests; cannot clear lockout." >&2
            exit 1
        fi
        cur_cp="${cur_digests%%|*}"
        cur_w="${cur_digests##*|}"

        if ! verify_docker_container_digest "openautomate-control-plane" "${cur_cp}"; then
            echo "ERROR: Control Plane container does not match committed digest '${cur_cp}'! Cannot clear lockout." >&2
            exit 1
        fi
        for w_name in openautomate-worker-1 openautomate-worker-2 openautomate-worker-3; do
            if ! verify_docker_container_digest "${w_name}" "${cur_w}"; then
                echo "ERROR: Worker ${w_name} does not match committed digest '${cur_w}'! Cannot clear lockout." >&2
                exit 1
            fi
        done

        # Strict TLS HTTPS readiness & ingress HTML probes (zero -k!)
        if ! validate_ca_cert "${CA_CERT}"; then
            echo "ERROR: Valid CA certificate required for HTTPS verification before clearing lockout!" >&2
            exit 1
        fi
        local cp_url="${READINESS_OVERRIDE_URL:-https://${TARGET_HOST}/actuator/health/readiness}"
        local root_url="${FRONTEND_OVERRIDE_URL:-https://${TARGET_HOST}/}"
        local cp_body
        if ! cp_body=$(https_verified_get "${cp_url}" "${TARGET_HOST}" "${CA_CERT}") || ! python3 -c 'import json,sys; sys.exit(0 if json.loads(sys.argv[1]).get("status")=="UP" else 1)' "${cp_body}" 2>/dev/null; then
            echo "ERROR: Strict TLS Control Plane readiness check failed! Cannot clear lockout." >&2
            exit 1
        fi
        local root_body
        if ! root_body=$(https_verified_get "${root_url}" "${TARGET_HOST}" "${CA_CERT}") || [[ "${root_body}" != *"<html"* && "${root_body}" != *"<!DOCTYPE html"* ]]; then
            echo "ERROR: Strict TLS Frontend ingress check failed! Cannot clear lockout." >&2
            exit 1
        fi
    else
        echo "WARNING: Emergency lockout override initiated by operator '${OPERATOR_ID}'." >&2
        echo "WARNING: Bypassed checks: current_release_manifest_validation, container_image_digest_verification, strict_tls_control_plane_readiness, strict_tls_frontend_ingress_probe" >&2

        local cur_rel_id=""
        if [ -f "${CURRENT_RELEASE_FILE}" ]; then
            cur_rel_id=$(python3 -c 'import json, sys; print(json.load(open(sys.argv[1])).get("releaseId",""))' "${CURRENT_RELEASE_FILE}" 2>/dev/null || true)
        fi

        local audit_dir="${DEPLOY_BASE_PATH}/audit"
        local audit_ts
        audit_ts=$(date -u +"%Y%m%dT%H%M%SZ")
        local audit_iso
        audit_iso=$(date -u +"%Y-%m-%dT%H:%M:%SZ")
        local audit_file="${audit_dir}/lockout-override-${audit_ts}-$$.json"
        local audit_payload
        if ! audit_payload=$(python3 -c '
import json, os, sys
lockout_file, operator_id, reason, audit_iso, cur_rel, tx_info = sys.argv[1:7]
try:
    with open(lockout_file, "r", encoding="utf-8") as lf:
        lockout_raw = lf.read()
    try:
        lockout_parsed = json.loads(lockout_raw)
    except Exception:
        lockout_parsed = lockout_raw
except Exception:
    lockout_parsed = None

tx_obj = None
if tx_info:
    _, tid, trel, tstate, tprev = tx_info.split("|", 4)
    tx_obj = {"txId": tid, "releaseId": trel, "state": tstate, "previousReleaseId": tprev}

doc = {
    "timestamp": audit_iso,
    "mode": "EMERGENCY_LOCKOUT_OVERRIDE",
    "operator": operator_id,
    "reason": reason,
    "hostUid": os.geteuid(),
    "activeCommittedRelease": cur_rel or None,
    "latestTransaction": tx_obj,
    "lockoutSnapshot": lockout_parsed,
    "bypassedChecks": [
        "current_release_manifest_validation",
        "container_image_digest_verification",
        "strict_tls_control_plane_readiness",
        "strict_tls_frontend_ingress_probe",
    ],
    "verificationStatus": "BYPASSED_BY_OPERATOR_EMERGENCY_OVERRIDE",
}
print(json.dumps(doc, indent=2))
' "${LOCKOUT_FILE}" "${OPERATOR_ID}" "${OVERRIDE_REASON}" "${audit_iso}" "${cur_rel_id:-}" "${latest_unrecovered_tx:-}"); then
            echo "ERROR: Failed preparing durable emergency override audit payload!" >&2
            exit 1
        fi
        if ! atomic_durable_write "${audit_file}" "${audit_payload}"; then
            echo "ERROR: Failed persisting durable emergency lockout override audit record '${audit_file}'! Refusing to clear lockout." >&2
            exit 1
        fi
        echo "Durable emergency override audit persisted: ${audit_file}"
    fi

    # Snapshot original lockout bytes and mode before unlink, enforcing durable dir_fsync with rollback on failure
    local lockout_backup_b64 lockout_mode_oct
    lockout_backup_b64=$(python3 -c 'import base64, sys; print(base64.b64encode(open(sys.argv[1], "rb").read()).decode("ascii"))' "${LOCKOUT_FILE}") || exit 1
    lockout_mode_oct=$(python3 -c 'import os, stat, sys; print(oct(stat.S_IMODE(os.lstat(sys.argv[1]).st_mode)))' "${LOCKOUT_FILE}" 2>/dev/null || echo "0o640")

    local unlink_err=""
    set +e
    unlink_err=$(python3 -c '
import os, sys

lockout_path, parent_dir = sys.argv[1], sys.argv[2]
try:
    os.unlink(lockout_path)
except Exception as e:
    print(f"ERROR: Failed removing maintenance lockout marker {lockout_path}: {e}", file=sys.stderr)
    sys.exit(1)

try:
    dir_fd = os.open(parent_dir, os.O_RDONLY)
except Exception as e:
    print(f"Parent directory open failed for {parent_dir}: {e}")
    sys.exit(10)

try:
    os.fsync(dir_fd)
except Exception as e:
    print(f"Parent directory fsync failed for {parent_dir}: {e}")
    sys.exit(10)
finally:
    try:
        os.close(dir_fd)
    except OSError:
        pass
' "${LOCKOUT_FILE}" "${DEPLOY_BASE_PATH}")
    local clear_rc=$?
    set -e
    if [ ${clear_rc} -eq 10 ]; then
        restore_lockout_marker_from_backup "${LOCKOUT_FILE}" "${DEPLOY_BASE_PATH}" "${lockout_backup_b64}" "${lockout_mode_oct}" "${unlink_err}"
        exit $?
    elif [ ${clear_rc} -ne 0 ]; then
        exit ${clear_rc}
    fi

    # Resolve latest failed/recovery transaction record only AFTER verified lockout removal + dir_fsync
    if [ -n "${latest_unrecovered_tx}" ]; then
        IFS='|' read -r l_file l_tx l_rel l_state l_prev <<< "${latest_unrecovered_tx}"
        local resolved_state="ROLLED_BACK"
        local resolved_reason="OPERATOR_VERIFIED_RECOVERY"
        local resolved_extra=""
        if [ -n "${cur_rel_id:-}" ] && [ "${l_rel}" = "${cur_rel_id}" ]; then
            resolved_state="COMMITTED"
        fi
        if [ "${EMERGENCY_OVERRIDE}" = "true" ]; then
            resolved_reason="EMERGENCY_LOCKOUT_OVERRIDE"
            resolved_extra=$(python3 -c '
import json, sys
print(json.dumps({
    "emergencyOverride": {
        "operator": sys.argv[1],
        "reason": sys.argv[2],
        "verificationBypassed": True,
        "auditFile": sys.argv[3],
    }
}))
' "${OPERATOR_ID}" "${OVERRIDE_REASON}" "${audit_file}")
        fi
        if ! write_tx_record_state "${l_file}" "${l_tx}" "${l_rel}" "${resolved_state}" "${resolved_reason}" "${l_prev}" "${resolved_extra}"; then
            restore_lockout_marker_from_backup "${LOCKOUT_FILE}" "${DEPLOY_BASE_PATH}" "${lockout_backup_b64}" "${lockout_mode_oct}" \
                "Failed persisting transaction resolution '${resolved_state}' to '${l_file}'"
            exit $?
        fi
    fi

    echo "SUCCESS: Maintenance lockout marker disengaged."
    exit 0
}

# ------------------------------------------------------------------------------
# Dedicated 5-Component Rollback Verification Protocol
# ------------------------------------------------------------------------------
verify_rollback_five_components() {
    local prev_id="$1"
    local prev_cp_digest="$2"
    local prev_w_digest="$3"
    echo "=== Executing 5-Component Subordinate Rollback Verification Protocol ==="

    local digest_re='^([a-zA-Z0-9._-]+(:[0-9]+)?/)?[a-z0-9._/-]+@sha256:[a-f0-9]{64}$'
    if [[ ! "${prev_cp_digest}" =~ $digest_re ]] || [[ ! "${prev_w_digest}" =~ $digest_re ]]; then
        echo "Rollback Verification FAILED: Previous release digests are mandatory and must be immutable @sha256 digests!" >&2
        return 1
    fi

    if ! validate_ca_cert "${CA_CERT}"; then
        echo "Rollback Verification FAILED: Valid TLS CA certificate required at '${CA_CERT}'!" >&2
        return 1
    fi

    # Comp 1: Control Plane
    echo "Verifying Component 1: Control Plane..."
    if ! verify_docker_container_digest "openautomate-control-plane" "${prev_cp_digest}"; then
        echo "Rollback Verification FAILED (Comp 1): Control Plane digest != '${prev_cp_digest}'" >&2
        return 1
    fi

    local cp_ready=0
    local cp_url="${READINESS_OVERRIDE_URL:-https://${TARGET_HOST}/actuator/health/readiness}"
    for _ in $(seq 1 12); do
        local cp_body
        cp_body=$(https_verified_get "${cp_url}" "${TARGET_HOST}" "${CA_CERT}" 2>/dev/null || true)
        if python3 -c 'import json,sys; sys.exit(0 if json.loads(sys.argv[1]).get("status")=="UP" else 1)' "${cp_body}" 2>/dev/null; then
            cp_ready=1
            break
        fi
        sleep 5
    done
    if [ $cp_ready -ne 1 ]; then
        echo "Rollback Verification FAILED (Comp 1): Control Plane failed strict TLS readiness probe!" >&2
        return 1
    fi

    # Comp 2: Workers (Container Image + Authenticated API Health)
    echo "Verifying Component 2: Worker Grid..."
    for w_name in openautomate-worker-1 openautomate-worker-2 openautomate-worker-3; do
        if ! verify_docker_container_digest "${w_name}" "${prev_w_digest}"; then
            echo "Rollback Verification FAILED (Comp 2): Worker ${w_name} image != '${prev_w_digest}'" >&2
            return 1
        fi
    done

    local token_path="${RESOLVED_TOKEN_FILE:-}"
    if [ -z "${token_path}" ] || ! validate_token_file "${token_path}"; then
        echo "Rollback Verification FAILED (Comp 2): Valid authentication credential file required!" >&2
        return 1
    fi

    local workers_url="${WORKERS_OVERRIDE_URL:-https://${TARGET_HOST}/api/v1/admin/workers}"
    local workers_json
    if ! workers_json=$(https_verified_get "${workers_url}" "${TARGET_HOST}" "${CA_CERT}" "${token_path}"); then
        echo "Rollback Verification FAILED (Comp 2): Worker Registry HTTPS API request failed!" >&2
        return 1
    fi

    if ! python3 -c '
import sys, json, uuid, datetime

try:
    workers = json.loads(sys.argv[1])
except Exception as e:
    print(f"Worker Registry invalid JSON: {e}", file=sys.stderr)
    sys.exit(1)

if not isinstance(workers, list):
    print(f"Expected JSON list of workers, got {type(workers).__name__}", file=sys.stderr)
    sys.exit(1)

expected_ids = {"worker-node-01", "worker-node-02", "worker-node-03"}
actual_ids = set()
uuids = set()
now = datetime.datetime.now(datetime.timezone.utc)

for w in workers:
    if not isinstance(w, dict):
        print("Worker entry is not an object", file=sys.stderr)
        sys.exit(1)
    wid = w.get("workerId")
    status = w.get("status")
    inc = w.get("workerIncarnationId")
    hb = w.get("lastHeartbeatAt")

    if not wid or not status or not inc or not hb:
        print(f"Worker record missing fields: {w}", file=sys.stderr)
        sys.exit(1)
    if wid in actual_ids:
        print(f"Duplicate workerId: {wid}", file=sys.stderr)
        sys.exit(1)
    actual_ids.add(wid)

    if status != "ONLINE":
        print(f"Worker {wid} status is {status}, expected ONLINE", file=sys.stderr)
        sys.exit(1)

    try:
        parsed_uuid = uuid.UUID(str(inc))
        canonical = str(parsed_uuid)
        if str(inc) != canonical:
            print(f"Worker {wid} incarnation {inc} is non-canonical", file=sys.stderr)
            sys.exit(1)
    except Exception as e:
        print(f"Worker {wid} invalid UUID {inc}: {e}", file=sys.stderr)
        sys.exit(1)

    if canonical in uuids:
        print(f"Duplicate incarnation UUID: {canonical}", file=sys.stderr)
        sys.exit(1)
    uuids.add(canonical)

    try:
        dt = datetime.datetime.fromisoformat(hb.replace("Z", "+00:00"))
        if dt.tzinfo is None:
            print(f"Worker {wid} heartbeat timestamp is naive", file=sys.stderr)
            sys.exit(1)
        age = (now - dt).total_seconds()
        if age < -5.0:
            print(f"Worker {wid} heartbeat is in future by {-age:.1f}s", file=sys.stderr)
            sys.exit(1)
        if age > 30.0:
            print(f"Worker {wid} heartbeat is stale ({age:.1f}s)", file=sys.stderr)
            sys.exit(1)
    except Exception as e:
        print(f"Worker {wid} timestamp malformed: {e}", file=sys.stderr)
        sys.exit(1)

if actual_ids != expected_ids:
    print(f"Worker set mismatch: expected {sorted(list(expected_ids))}, got {sorted(list(actual_ids))}", file=sys.stderr)
    sys.exit(1)
' "${workers_json}"; then
        echo "Rollback Verification FAILED (Comp 2): Worker grid validation failed!" >&2
        return 1
    fi

    # Comp 3: Exact Frontend Symlink & Document Root
    echo "Verifying Component 3: Frontend..."
    if ! python3 -c '
import os, sys

base = sys.argv[1]
prev_id = sys.argv[2]
cur_link = os.path.join(base, "frontend", "current")
expected_rel = f"releases/{prev_id}"
expected_dir = os.path.realpath(os.path.join(base, "frontend", "releases", prev_id))

if not os.path.islink(cur_link):
    print(f"Rollback Verification FAILED (Comp 3): {cur_link} is not a symlink!", file=sys.stderr)
    sys.exit(1)
if os.readlink(cur_link) != expected_rel:
    print(f"Rollback Verification FAILED (Comp 3): raw symlink {os.readlink(cur_link)!r} != {expected_rel!r}", file=sys.stderr)
    sys.exit(1)
resolved_dir = os.path.realpath(cur_link)
if resolved_dir != expected_dir or not os.path.isdir(resolved_dir):
    print(f"Rollback Verification FAILED (Comp 3): resolved {resolved_dir!r} != {expected_dir!r}", file=sys.stderr)
    sys.exit(1)
index_html = os.path.join(resolved_dir, "index.html")
if not os.path.isfile(index_html) or os.path.getsize(index_html) <= 0:
    print(f"Rollback Verification FAILED (Comp 3): Missing/empty index.html in {resolved_dir}", file=sys.stderr)
    sys.exit(1)
' "${DEPLOY_BASE_PATH}" "${prev_id}"; then
        return 1
    fi

    local root_url="${FRONTEND_OVERRIDE_URL:-https://${TARGET_HOST}/}"
    local frontend_html
    frontend_html=$(https_verified_get "${root_url}" "${TARGET_HOST}" "${CA_CERT}" 2>/dev/null || true)
    if [[ "${frontend_html}" != *"<html"* && "${frontend_html}" != *"<!DOCTYPE html"* ]]; then
        echo "Rollback Verification FAILED (Comp 3): Strict TLS frontend HTML invalid!" >&2
        return 1
    fi

    # Comp 4: Exact Nginx Configuration Inventory, Canonical Symlinks & Reload
    echo "Verifying Component 4: Nginx..."
    if ! python3 -c '
import os, sys

base = sys.argv[1]
prev_id = sys.argv[2]
conf_dir = os.path.join(base, "nginx", "conf.d")
expected_release_dir = os.path.join(conf_dir, "releases", prev_id)
expected_release_real = os.path.realpath(expected_release_dir)

if not os.path.isdir(expected_release_real):
    print(f"Rollback Verification FAILED (Comp 4): Missing {expected_release_dir}", file=sys.stderr)
    sys.exit(1)

expected_confs = sorted(
    f for f in os.listdir(expected_release_dir)
    if f.endswith(".conf") and os.path.isfile(os.path.join(expected_release_dir, f))
)
if "default.conf" not in expected_confs:
    print(f"Rollback Verification FAILED (Comp 4): default.conf missing in {expected_release_dir}", file=sys.stderr)
    sys.exit(1)

actual_entries = sorted(e for e in os.listdir(conf_dir) if e != "releases")
non_conf = [e for e in actual_entries if not e.endswith(".conf")]
actual_confs = [e for e in actual_entries if e.endswith(".conf")]
if non_conf:
    print(f"Rollback Verification FAILED (Comp 4): Unexpected entries in conf.d: {non_conf}", file=sys.stderr)
    sys.exit(1)
if actual_confs != expected_confs:
    print(f"Rollback Verification FAILED (Comp 4): Nginx conf inventory mismatch: expected={expected_confs}, actual={actual_confs}", file=sys.stderr)
    sys.exit(1)

for cname in expected_confs:
    cpath = os.path.join(conf_dir, cname)
    if not os.path.islink(cpath):
        print(f"Rollback Verification FAILED (Comp 4): {cpath} is not a symlink!", file=sys.stderr)
        sys.exit(1)
    if os.readlink(cpath) != f"releases/{prev_id}/{cname}":
        print(f"Rollback Verification FAILED (Comp 4): {cpath} symlink mismatch: {os.readlink(cpath)!r}", file=sys.stderr)
        sys.exit(1)
    resolved = os.path.realpath(cpath)
    expected_file_real = os.path.realpath(os.path.join(expected_release_real, cname))
    if resolved != expected_file_real or not os.path.isfile(resolved):
        print(f"Rollback Verification FAILED (Comp 4): {cpath} resolved target mismatch: {resolved!r}", file=sys.stderr)
        sys.exit(1)
' "${DEPLOY_BASE_PATH}" "${prev_id}"; then
        return 1
    fi

    if ! docker compose -p openautomate exec -T openautomate-nginx nginx -t; then
        echo "Rollback Verification FAILED (Comp 4): nginx -t failed" >&2
        return 1
    fi
    if ! docker compose -p openautomate exec -T openautomate-nginx nginx -s reload; then
        echo "Rollback Verification FAILED (Comp 4): nginx -s reload failed" >&2
        return 1
    fi
    if ! https_verified_get "${root_url}" "${TARGET_HOST}" "${CA_CERT}" >/dev/null; then
        echo "Rollback Verification FAILED (Comp 4): External strict TLS HTTPS ingress failed" >&2
        return 1
    fi

    # Comp 5: Window 1 Durable Pointer Verification (current_release.json remains committed prev_id)
    echo "Verifying Component 5: Durable State..."
    if [ ! -f "${CURRENT_RELEASE_FILE}" ]; then
        echo "Rollback Verification FAILED (Comp 5): ${CURRENT_RELEASE_FILE} missing!" >&2
        return 1
    fi
    if ! validate_release_manifest_digests "${CURRENT_RELEASE_FILE}" "${prev_id}" >/dev/null; then
        echo "Rollback Verification FAILED (Comp 5): ${CURRENT_RELEASE_FILE} invalid or mismatched with '${prev_id}'!" >&2
        return 1
    fi

    echo "=== All 5 Rollback Verification Components Satisfied Successfully ==="
    return 0
}

# ------------------------------------------------------------------------------
# 3. Hardened Crash Reconciliation Mode
# ------------------------------------------------------------------------------
reconcile_system() {
    echo "--- Initiating Deterministic Crash Reconciliation ---"

    # Approach B: Require flock executable and acquire lock FIRST (race-safe before checking lockout!)
    if ! command -v flock >/dev/null 2>&1; then
        echo "ERROR: Required locking utility 'flock' is missing from PATH." >&2
        exit 1
    fi

    mkdir -p "${TRANSACTIONS_DIR}"
    touch "${LOCK_FILE}"
    exec 200>"${LOCK_FILE}"
    if ! flock -x -n 200; then
        echo "ERROR: Another deployment or reconciliation process is currently active." >&2
        exit 1
    fi

    # Fail closed if maintenance lockout is engaged
    if [ -f "${LOCKOUT_FILE}" ]; then
        echo "CRITICAL: Maintenance lockout is active. Automated reconciliation blocked." >&2
        exit 2
    fi

    # Discover latest transaction record deterministically (nanosecond mtime)
    LATEST_TX_FILE=$(python3 -c '
import os, sys, glob
tx_dir = sys.argv[1]
files = glob.glob(os.path.join(tx_dir, "*.json"))
if files:
    files.sort(key=lambda p: (os.stat(p).st_mtime_ns, p), reverse=True)
    print(files[0])
' "${TRANSACTIONS_DIR}")

    local TX_STATE=""
    local PARSED=""
    TX_PREV_RELEASE_ID=""
    if [ -n "${LATEST_TX_FILE}" ]; then
        PARSED=$(python3 -c '
import json, sys
try:
    with open(sys.argv[1], "r", encoding="utf-8") as f:
        data = json.load(f)
    s = data.get("state")
    r = data.get("releaseId")
    t = data.get("txId")
    p = data.get("previousReleaseId", "")
    if not s or not r or not t:
        sys.exit(2)
    print(f"{s}|{r}|{t}|{p}")
except Exception:
    sys.exit(2)
' "${LATEST_TX_FILE}" 2>/dev/null || echo "CORRUPT")

        if [ "${PARSED}" = "CORRUPT" ]; then
            echo "CRITICAL: Latest transaction file '${LATEST_TX_FILE}' is corrupt or missing required keys!" >&2
            atomic_durable_write "${LATEST_TX_FILE}.recovery" '{"state":"RECOVERY_REQUIRED","reason":"CORRUPT_TRANSACTION_RECORD"}' || true
            establish_lockout "CORRUPT_TRANSACTION_RECORD"
            exit 2
        fi

        IFS='|' read -r TX_STATE TX_RELEASE_ID TX_ID TX_PREV_RELEASE_ID <<< "${PARSED}"
        if [ "${TX_STATE}" = "ROLLBACK_FAILED" ] || [ "${TX_STATE}" = "RECOVERY_REQUIRED" ]; then
            echo "CRITICAL: Transaction is in unrecoverable state '${TX_STATE}'! Engaging lockout." >&2
            establish_lockout "UNRECOVERABLE_TX_STATE_${TX_STATE}"
            exit 2
        fi
    fi

    # Recover missing current_release.json deterministically from authoritative .committed_release.snapshot
    local COMMITTED_RELEASE_ID=""
    if [ ! -f "${CURRENT_RELEASE_FILE}" ]; then
        if [ -e "${PREV_SNAPSHOT_FILE}" ] || [ -L "${PREV_SNAPSHOT_FILE}" ]; then
            echo "CRITICAL WARNING: '${CURRENT_RELEASE_FILE}' is missing; validating '${PREV_SNAPSHOT_FILE}' for Window 1 snapshot recovery..." >&2
            local snap_info
            if ! snap_info=$(python3 -c '
import json, os, re, stat, sys

snap_path, tx_prev = sys.argv[1], sys.argv[2]
rel_re = re.compile(r"^release-[0-9]{8}-[a-zA-Z0-9]+-b[0-9]+$")
digest_re = re.compile(r"^([a-zA-Z0-9._-]+(?::[0-9]+)?/)?[a-z0-9._/-]+@sha256:[a-f0-9]{64}$")
ts_re = re.compile(r"^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d+)?(Z|[+-]\d{2}:\d{2})$")

try:
    st = os.lstat(snap_path)
except OSError as e:
    print(f"ERROR: Unable to stat snapshot {snap_path}: {e}", file=sys.stderr)
    sys.exit(1)
if not stat.S_ISREG(st.st_mode):
    print(f"ERROR: Committed snapshot {snap_path} must be a regular file (symlinks rejected)!", file=sys.stderr)
    sys.exit(1)

try:
    with open(snap_path, "r", encoding="utf-8") as f:
        doc = json.load(f)
except Exception as e:
    print(f"ERROR: Corrupt snapshot JSON {snap_path}: {e}", file=sys.stderr)
    sys.exit(1)

if not isinstance(doc, dict):
    print("ERROR: Snapshot root must be a JSON object!", file=sys.stderr)
    sys.exit(1)

rid = doc.get("releaseId")
if not isinstance(rid, str) or not rel_re.fullmatch(rid):
    print(f"ERROR: Invalid snapshot releaseId: {rid!r}", file=sys.stderr)
    sys.exit(1)

st_val = doc.get("status")
if st_val != "COMMITTED":
    print(f"ERROR: Snapshot status must be COMMITTED, got {st_val!r}", file=sys.stderr)
    sys.exit(1)

imgs = doc.get("images")
if not isinstance(imgs, dict):
    print("ERROR: Snapshot missing images object!", file=sys.stderr)
    sys.exit(1)
cp = imgs.get("controlPlane")
wk = imgs.get("worker")
if not isinstance(cp, str) or not digest_re.fullmatch(cp) or not cp.split("@", 1)[0].endswith("control-plane"):
    print(f"ERROR: Snapshot invalid controlPlane digest: {cp!r}", file=sys.stderr)
    sys.exit(1)
if not isinstance(wk, str) or not digest_re.fullmatch(wk) or not wk.split("@", 1)[0].endswith("worker"):
    print(f"ERROR: Snapshot invalid worker digest: {wk!r}", file=sys.stderr)
    sys.exit(1)
if cp == wk:
    print("ERROR: Snapshot controlPlane and worker digests cannot be identical!", file=sys.stderr)
    sys.exit(1)

if "committedAt" in doc:
    ca = doc.get("committedAt")
    if not isinstance(ca, str) or not ts_re.fullmatch(ca):
        print(f"ERROR: Snapshot invalid committedAt timestamp: {ca!r}", file=sys.stderr)
        sys.exit(1)
if "gitShortCommit" in doc and (not isinstance(doc.get("gitShortCommit"), str) or not doc.get("gitShortCommit").strip()):
    print("ERROR: Snapshot gitShortCommit must be non-empty string if present!", file=sys.stderr)
    sys.exit(1)
if "commitBoundary" in doc:
    cb = doc.get("commitBoundary")
    if not isinstance(cb, dict) or cb.get("stage") != "STAGE_7_COMMIT" or not isinstance(cb.get("txId"), str) or not cb.get("txId").startswith("tx-"):
        print(f"ERROR: Snapshot malformed commitBoundary metadata: {cb!r}", file=sys.stderr)
        sys.exit(1)

if tx_prev and rid != tx_prev:
    print(f"ERROR: Snapshot releaseId {rid!r} != interrupted transaction previousReleaseId {tx_prev!r}!", file=sys.stderr)
    sys.exit(1)

print(f"{rid}|{cp}|{wk}")
' "${PREV_SNAPSHOT_FILE}" "${TX_PREV_RELEASE_ID:-}"); then
                fail_recovery "RECOVERY_REQUIRED" "WINDOW1_INVALID_COMMITTED_SNAPSHOT"
            fi

            local snap_cp snap_wk snap_manifest_digests
            IFS='|' read -r COMMITTED_RELEASE_ID snap_cp snap_wk <<< "${snap_info}"

            # Finding 1 (P0): Missing current_release.json + valid snapshot MUST have a valid, consistent non-terminal Window 1 transaction record!
            if [ -z "${LATEST_TX_FILE}" ]; then
                echo "CRITICAL: Missing '${CURRENT_RELEASE_FILE}' with '${PREV_SNAPSHOT_FILE}', but no transaction record exists! Cannot verify Window 1 state." >&2
                atomic_durable_write "${TRANSACTIONS_DIR}/window1-missing-tx.recovery" '{"state":"RECOVERY_REQUIRED","reason":"WINDOW1_MISSING_TRANSACTION_FOR_SNAPSHOT"}' || true
                establish_lockout "WINDOW1_MISSING_TRANSACTION_FOR_SNAPSHOT"
                exit 2
            fi

            if ! python3 -c '
import re, sys
tx_state, tx_rel, tx_id, tx_prev, snap_rel = sys.argv[1:6]
allowed = {"PRECHECK", "STAGED", "PREPARED", "ACTIVATING", "ACTIVE", "VERIFYING", "ROLLING_BACK"}
rel_re = re.compile(r"^release-[0-9]{8}-[a-zA-Z0-9]+-b[0-9]+$")
if tx_state not in allowed:
    print(f"ERROR: Transaction {tx_id} state {tx_state!r} is not an interrupted non-terminal Window 1 state!", file=sys.stderr)
    sys.exit(1)
if not rel_re.fullmatch(tx_rel):
    print(f"ERROR: Invalid transaction releaseId {tx_rel!r}!", file=sys.stderr)
    sys.exit(1)
if tx_id != f"tx-{tx_rel}":
    print(f"ERROR: Transaction identity mismatch: txId={tx_id!r} != tx-{tx_rel}!", file=sys.stderr)
    sys.exit(1)
if tx_rel == snap_rel:
    print(f"ERROR: Transaction releaseId {tx_rel!r} cannot match snapshot releaseId {snap_rel!r} in Window 1!", file=sys.stderr)
    sys.exit(1)
if not tx_prev or tx_prev != snap_rel:
    print(f"ERROR: Transaction previousReleaseId {tx_prev!r} missing or mismatches snapshot {snap_rel!r}!", file=sys.stderr)
    sys.exit(1)
' "${TX_STATE}" "${TX_RELEASE_ID}" "${TX_ID}" "${TX_PREV_RELEASE_ID}" "${COMMITTED_RELEASE_ID}"; then
                fail_recovery "RECOVERY_REQUIRED" "WINDOW1_INVALID_OR_TERMINAL_TX_FOR_SNAPSHOT"
            fi

            local integrity_reason
            if ! integrity_reason=$(verify_committed_release_artifacts_and_checksums "${COMMITTED_RELEASE_ID}"); then
                fail_recovery "RECOVERY_REQUIRED" "SNAPSHOT_${integrity_reason:-INTEGRITY_FAILED}"
            fi

            local snap_manifest="${DEPLOY_BASE_PATH}/releases/${COMMITTED_RELEASE_ID}/release-manifest.json"
            if ! snap_manifest_digests=$(validate_release_manifest_digests "${snap_manifest}" "${COMMITTED_RELEASE_ID}"); then
                fail_recovery "RECOVERY_REQUIRED" "SNAPSHOT_MANIFEST_DIGESTS_INVALID"
            fi
            if [ "${snap_manifest_digests}" != "${snap_cp}|${snap_wk}" ]; then
                echo "CRITICAL: Snapshot digests (${snap_cp}|${snap_wk}) mismatch release manifest (${snap_manifest_digests})!" >&2
                fail_recovery "RECOVERY_REQUIRED" "SNAPSHOT_MANIFEST_INTEGRITY_MISMATCH"
            fi

            IN_CRITICAL_SECTION=true
            if ! atomic_durable_copy_file "${PREV_SNAPSHOT_FILE}" "${CURRENT_RELEASE_FILE}" "0640"; then
                fail_recovery "RECOVERY_REQUIRED" "SNAPSHOT_RESTORE_CURRENT_RELEASE_FAILED"
            fi
            if ! python3 -c '
import hashlib, sys
a = hashlib.sha256(open(sys.argv[1], "rb").read()).hexdigest()
b = hashlib.sha256(open(sys.argv[2], "rb").read()).hexdigest()
sys.exit(0 if a == b else 1)
' "${PREV_SNAPSHOT_FILE}" "${CURRENT_RELEASE_FILE}"; then
                fail_recovery "RECOVERY_REQUIRED" "SNAPSHOT_RESTORE_READBACK_MISMATCH"
            fi
            echo "Restored '${CURRENT_RELEASE_FILE}' atomically from verified snapshot for '${COMMITTED_RELEASE_ID}'."
        else
            # Snapshot missing while current_release.json is missing: NEVER use current_release.json.prev in Window 1!
            local has_state=false
            if [ -n "${LATEST_TX_FILE}" ] || [ -e "${PREV_RELEASE_FILE}" ] || [ -L "${PREV_RELEASE_FILE}" ] || [ -e "${DEPLOY_BASE_PATH}/frontend/current" ] || [ -L "${DEPLOY_BASE_PATH}/frontend/current" ]; then
                has_state=true
            elif ls "${DEPLOY_BASE_PATH}/nginx/conf.d"/*.conf >/dev/null 2>&1; then
                has_state=true
            fi

            if [ "${has_state}" = "true" ]; then
                echo "CRITICAL: '${CURRENT_RELEASE_FILE}' AND '${PREV_SNAPSHOT_FILE}' are both missing with active/prior deployment state! Stale .prev will NOT be used." >&2
                fail_recovery "RECOVERY_REQUIRED" "WINDOW1_MISSING_SNAPSHOT"
            fi

            echo "No committed release manifest, snapshot, or prior deployment state found. Host is cleanly un-bootstrapped."
            exit 0
        fi
    else
        COMMITTED_RELEASE_ID=$(python3 -c "import json,sys; print(json.load(open(sys.argv[1])).get('releaseId', ''))" "${CURRENT_RELEASE_FILE}" 2>/dev/null || true)
        if [ -z "${COMMITTED_RELEASE_ID}" ]; then
            echo "CRITICAL: Corrupt current_release.json: releaseId missing or invalid!" >&2
            establish_lockout "CORRUPT_CURRENT_RELEASE_JSON"
            exit 2
        fi
    fi
    echo "Committed Baseline Release ID: ${COMMITTED_RELEASE_ID}"

    if [ -z "${LATEST_TX_FILE}" ]; then
        echo "No transaction records found. System is clean."
        exit 0
    fi

    echo "Latest Transaction Record: ${TX_ID} (Release: ${TX_RELEASE_ID}, State: ${TX_STATE})"

    case "${TX_STATE}" in
        COMMITTED|ROLLED_BACK|ABORTED)
            echo "Transaction is in terminal state '${TX_STATE}'. Verifying running containers against committed release..."
            local parsed_cur
            if ! parsed_cur=$(validate_release_manifest_digests "${CURRENT_RELEASE_FILE}" "${COMMITTED_RELEASE_ID}"); then
                fail_recovery "RECOVERY_REQUIRED" "MISSING_EXPECTED_DIGESTS"
            fi
            local EXP_CP_DIGEST="${parsed_cur%%|*}"
            local EXP_WORKER_DIGEST="${parsed_cur##*|}"

            if ! verify_docker_container_digest "openautomate-control-plane" "${EXP_CP_DIGEST}"; then
                fail_recovery "RECOVERY_REQUIRED" "CONTROL_PLANE_IMAGE_MISMATCH"
            fi
            for w_name in openautomate-worker-1 openautomate-worker-2 openautomate-worker-3; do
                if ! verify_docker_container_digest "${w_name}" "${EXP_WORKER_DIGEST}"; then
                    fail_recovery "RECOVERY_REQUIRED" "WORKER_IMAGE_MISMATCH"
                fi
            done

            echo "Terminal state confirmed and verified against running container digests. System is healthy."
            exit 0
            ;;
        ROLLBACK_FAILED|RECOVERY_REQUIRED)
            echo "CRITICAL: Transaction is in unrecoverable state '${TX_STATE}'! Engaging lockout." >&2
            establish_lockout "UNRECOVERABLE_TX_STATE_${TX_STATE}"
            exit 2
            ;;
        PRECHECK|STAGED|PREPARED|ACTIVATING|ACTIVE|VERIFYING|ROLLING_BACK)
            echo "Transaction interrupted in non-terminal state: ${TX_STATE}."
            ;;
        *)
            fail_recovery "RECOVERY_REQUIRED" "UNKNOWN_TX_STATE_${TX_STATE}"
            ;;
    esac

    # --------------------------------------------------------------------------
    # Window 1 Reconciliation: Crash before current_release.json commit
    # --------------------------------------------------------------------------
    if [ "${TX_RELEASE_ID}" != "${COMMITTED_RELEASE_ID}" ]; then
        echo "=== Reconciling Window 1 Crash: Transaction '${TX_RELEASE_ID}' != Committed '${COMMITTED_RELEASE_ID}' ==="
        IN_CRITICAL_SECTION=true

        if ! resolve_reconcile_token_file "${TX_ID}"; then
            fail_recovery "RECOVERY_REQUIRED" "CRASH_RECONCILE_TOKEN_UNAVAILABLE"
        fi
        if ! validate_ca_cert "${CA_CERT}"; then
            fail_recovery "RECOVERY_REQUIRED" "TLS_CA_CERT_INVALID"
        fi

        local COMMITTED_REL_DIR="${DEPLOY_BASE_PATH}/releases/${COMMITTED_RELEASE_ID}"
        local COMMITTED_COMPOSE="${COMMITTED_REL_DIR}/docker-compose.release.yml"
        [ -f "${COMMITTED_COMPOSE}" ] || COMMITTED_COMPOSE="${COMMITTED_REL_DIR}/docker-compose.prod.yml"
        local COMMITTED_FRONTEND="${DEPLOY_BASE_PATH}/frontend/releases/${COMMITTED_RELEASE_ID}"
        local COMMITTED_NGINX="${DEPLOY_BASE_PATH}/nginx/conf.d/releases/${COMMITTED_RELEASE_ID}"
        local COMMITTED_MANIFEST="${COMMITTED_REL_DIR}/release-manifest.json"

        local art_err
        if ! art_err=$(verify_committed_release_artifacts_and_checksums "${COMMITTED_RELEASE_ID}"); then
            fail_recovery "RECOVERY_REQUIRED" "${art_err:-MISSING_RECOVERY_ARTIFACTS}"
        fi

        # Require valid mandatory digests in committed manifest & current_release.json
        local parsed_comm cur_digests
        if ! parsed_comm=$(validate_release_manifest_digests "${COMMITTED_MANIFEST}" "${COMMITTED_RELEASE_ID}"); then
            fail_recovery "RECOVERY_REQUIRED" "COMMITTED_MANIFEST_DIGESTS_INVALID"
        fi
        if ! cur_digests=$(validate_release_manifest_digests "${CURRENT_RELEASE_FILE}" "${COMMITTED_RELEASE_ID}"); then
            fail_recovery "RECOVERY_REQUIRED" "CURRENT_RELEASE_DIGESTS_INVALID"
        fi
        if [ "${parsed_comm}" != "${cur_digests}" ]; then
            fail_recovery "RECOVERY_REQUIRED" "MANIFEST_CURRENT_DIGEST_MISMATCH"
        fi
        local CP_DIGEST="${parsed_comm%%|*}"
        local WORKER_DIGEST="${parsed_comm##*|}"

        # Guarded Container Restoration
        echo "Restoring application containers to ${COMMITTED_RELEASE_ID}..."
        if ! docker compose -p openautomate -f "${COMMITTED_COMPOSE}" up -d --no-deps \
            openautomate-control-plane openautomate-worker-1 openautomate-worker-2 openautomate-worker-3 openautomate-nginx; then
            fail_recovery "ROLLBACK_FAILED" "WINDOW1_DOCKER_COMPOSE_UP_FAILED"
        fi

        # Guarded Nginx Stale Removal + Symlink Restoration
        for existing_entry in "${DEPLOY_BASE_PATH}/nginx/conf.d"/*.conf; do
            [ -e "${existing_entry}" ] || [ -L "${existing_entry}" ] || continue
            local eb
            eb=$(basename "${existing_entry}")
            if [ ! -f "${COMMITTED_NGINX}/${eb}" ]; then
                if ! rm -f "${existing_entry}"; then
                    fail_recovery "ROLLBACK_FAILED" "WINDOW1_NGINX_STALE_REMOVE_FAILED"
                fi
            fi
        done

        for conf_path in "${COMMITTED_NGINX}"/*.conf; do
            [ -f "${conf_path}" ] || continue
            local cname
            cname=$(basename "${conf_path}")
            if ! atomic_symlink_replace "releases/${COMMITTED_RELEASE_ID}/${cname}" "${DEPLOY_BASE_PATH}/nginx/conf.d/${cname}"; then
                fail_recovery "ROLLBACK_FAILED" "WINDOW1_NGINX_SYMLINK_FAILED"
            fi
        done

        # Guarded Frontend Symlink Restoration
        if ! atomic_symlink_replace "releases/${COMMITTED_RELEASE_ID}" "${DEPLOY_BASE_PATH}/frontend/current"; then
            fail_recovery "ROLLBACK_FAILED" "WINDOW1_FRONTEND_SYMLINK_FAILED"
        fi

        # Guarded Nginx test & reload BEFORE 5-comp checks
        if ! docker compose -p openautomate exec -T openautomate-nginx nginx -t; then
            fail_recovery "ROLLBACK_FAILED" "WINDOW1_NGINX_TEST_FAILED"
        fi
        if ! docker compose -p openautomate exec -T openautomate-nginx nginx -s reload; then
            fail_recovery "ROLLBACK_FAILED" "WINDOW1_NGINX_RELOAD_FAILED"
        fi

        # 5-component verification (guarded!)
        if verify_rollback_five_components "${COMMITTED_RELEASE_ID}" "${CP_DIGEST}" "${WORKER_DIGEST}"; then
            IN_CRITICAL_SECTION=false
            if ! write_tx_record_state "${LATEST_TX_FILE}" "${TX_ID}" "${TX_RELEASE_ID}" "ROLLED_BACK" "CRASH_RECONCILED_ROLLBACK" "${TX_PREV_RELEASE_ID:-}"; then
                fail_recovery "ROLLBACK_FAILED" "WINDOW1_TX_WRITE_FAILED"
            fi
            echo "SUCCESS: Window 1 crash reconciled to ROLLED_BACK."
            exit 0
        else
            fail_recovery "ROLLBACK_FAILED" "CRASH_RECONCILE_VERIFICATION_FAILED"
        fi

    # --------------------------------------------------------------------------
    # Window 2 Reconciliation: Crash after Stage 7 current_release.json commit
    # --------------------------------------------------------------------------
    else
        echo "=== Reconciling Window 2 Crash: Manifest is '${TX_RELEASE_ID}', Transaction is '${TX_STATE}' ==="
        IN_CRITICAL_SECTION=true

        local VERIFY_SCRIPT="${DEPLOY_BASE_PATH}/releases/${TX_RELEASE_ID}/verify_gates.py"
        if [ ! -f "${VERIFY_SCRIPT}" ]; then
            fail_recovery "RECOVERY_REQUIRED" "VERIFY_SCRIPT_MISSING"
        fi

        if ! resolve_reconcile_token_file "${TX_ID}"; then
            fail_recovery "RECOVERY_REQUIRED" "CRASH_RECONCILE_TOKEN_UNAVAILABLE"
        fi
        if ! validate_ca_cert "${CA_CERT}"; then
            fail_recovery "RECOVERY_REQUIRED" "TLS_CA_CERT_INVALID"
        fi

        # Phase 10F Section 3: Inspect running containers match committed current_release.json before running gates
        local win2_digests
        local containers_match=true
        if ! win2_digests=$(validate_release_manifest_digests "${CURRENT_RELEASE_FILE}" "${TX_RELEASE_ID}"); then
            fail_recovery "RECOVERY_REQUIRED" "WINDOW2_CURRENT_RELEASE_INVALID"
        fi
        local WIN2_CP="${win2_digests%%|*}"
        local WIN2_W="${win2_digests##*|}"

        if ! verify_docker_container_digest "openautomate-control-plane" "${WIN2_CP}"; then
            containers_match=false
        fi
        for w_name in openautomate-worker-1 openautomate-worker-2 openautomate-worker-3; do
            if ! verify_docker_container_digest "${w_name}" "${WIN2_W}"; then
                containers_match=false
            fi
        done

        local G_EXIT=0
        if [ "${containers_match}" != "true" ]; then
            echo "CRITICAL: Window 2 running containers do not match current_release.json (${TX_RELEASE_ID})!" >&2
            G_EXIT=10
        else
            local RECONCILE_START_EPOCH
            RECONCILE_START_EPOCH=$(date +%s)
            echo "Executing Acceptance Verification Engine for Window 2 reconciliation..."

            local VERIFY_ARGS=(
                "--release-id" "${TX_RELEASE_ID}"
                "--start-epoch" "$(( RECONCILE_START_EPOCH - 300 ))"
                "--window-seconds" "300"
                "--target-host" "${TARGET_HOST}"
                "--ca-cert" "${CA_CERT}"
                "--devadmin-token-file" "${RESOLVED_TOKEN_FILE}"
            )
            if [ -n "${PROM_URL:-}" ]; then VERIFY_ARGS+=("--prom-url" "${PROM_URL}"); fi
            if [ -n "${LOKI_URL:-}" ]; then VERIFY_ARGS+=("--loki-url" "${LOKI_URL}"); fi
            if [ -n "${TEMPO_URL:-}" ]; then VERIFY_ARGS+=("--tempo-url" "${TEMPO_URL}"); fi
            if [ -n "${CONTROL_PLANE_OVERRIDE_URL:-}" ]; then VERIFY_ARGS+=("--control-plane-url" "${CONTROL_PLANE_OVERRIDE_URL}"); fi
            if [ -n "${WORKERS_OVERRIDE_URL:-}" ]; then VERIFY_ARGS+=("--workers-url" "${WORKERS_OVERRIDE_URL}"); fi

            set +e
            python3 "${VERIFY_SCRIPT}" "${VERIFY_ARGS[@]}"
            G_EXIT=$?
            set -e
        fi

        if [ $G_EXIT -eq 0 ]; then
            IN_CRITICAL_SECTION=false
            if ! write_tx_record_state "${LATEST_TX_FILE}" "${TX_ID}" "${TX_RELEASE_ID}" "COMMITTED" "CRASH_RECONCILED_COMMITTED" "${TX_PREV_RELEASE_ID:-}"; then
                fail_recovery "RECOVERY_REQUIRED" "WINDOW2_TX_COMMIT_WRITE_FAILED"
            fi
            rm -f "${PREV_SNAPSHOT_FILE}" 2>/dev/null || true
            echo "SUCCESS: Window 2 crash reconciled to COMMITTED."
            exit 0
        else
            # Window 2 Option B (Phase 10F §3): Do NOT attempt automatic full container rollback;
            # validate Stage 7 .prev commit boundary, restore release pointer ONLY if strictly verified,
            # engage RECOVERY_REQUIRED + MAINTENANCE_LOCKOUT for controlled manual recovery, and exit 2.
            echo "CRITICAL: Window 2 post-commit verification failed (exit=${G_EXIT}). Automated container rollback is NOT performed; engaging controlled manual recovery." >&2

            if [ ! -f "${PREV_RELEASE_FILE}" ]; then
                echo "CRITICAL: Window 2 recovery missing ${PREV_RELEASE_FILE}; leaving ${CURRENT_RELEASE_FILE} untouched and locking host." >&2
                fail_recovery "RECOVERY_REQUIRED" "WINDOW2_MISSING_PREV_POINTER"
            fi

            local prev_rel_id
            if ! prev_rel_id=$(python3 -c '
import json, sys, hashlib, re

cur_path, prev_path, tx_id, tx_rel, tx_prev = sys.argv[1:6]
digest_re = re.compile(r"^([a-zA-Z0-9._-]+(?::[0-9]+)?/)?[a-z0-9._/-]+@sha256:[a-f0-9]{64}$")
rel_re = re.compile(r"^release-[0-9]{8}-[a-zA-Z0-9]+-b[0-9]+$")

try:
    cur = json.load(open(cur_path, "r", encoding="utf-8"))
except Exception as e:
    print(f"Corrupt current_release.json during Window 2 check: {e}", file=sys.stderr)
    sys.exit(1)

cb = cur.get("commitBoundary")
if not isinstance(cb, dict) or cb.get("txId") != tx_id or cb.get("stage") != "STAGE_7_COMMIT":
    print(f"Missing or mismatched Stage 7 commitBoundary proof on current_release.json: {cb!r}", file=sys.stderr)
    sys.exit(1)

expected_prev_id = cur.get("previousReleaseId", "")
expected_prev_sha = cur.get("previousManifestSha256", "")
if not expected_prev_id or not expected_prev_sha:
    print("current_release.json missing Stage 7 previousReleaseId or previousManifestSha256!", file=sys.stderr)
    sys.exit(1)

if tx_prev and tx_prev != expected_prev_id:
    print(f"Transaction previousReleaseId {tx_prev!r} != manifest previousReleaseId {expected_prev_id!r}", file=sys.stderr)
    sys.exit(1)

try:
    with open(prev_path, "rb") as pf:
        prev_bytes = pf.read()
    actual_sha = hashlib.sha256(prev_bytes).hexdigest()
    prev = json.loads(prev_bytes.decode("utf-8"))
except Exception as e:
    print(f"Corrupt current_release.json.prev: {e}", file=sys.stderr)
    sys.exit(1)

if actual_sha != expected_prev_sha:
    print(f".prev SHA-256 mismatch! expected={expected_prev_sha}, actual={actual_sha}", file=sys.stderr)
    sys.exit(1)

prev_rid = prev.get("releaseId", "")
if not rel_re.fullmatch(str(prev_rid)):
    print(f"Invalid previous releaseId schema in .prev: {prev_rid!r}", file=sys.stderr)
    sys.exit(1)
if prev_rid != expected_prev_id:
    print(f".prev releaseId {prev_rid!r} != Stage 7 previousReleaseId {expected_prev_id!r}", file=sys.stderr)
    sys.exit(1)
if prev_rid == tx_rel:
    print(f".prev releaseId {prev_rid!r} cannot equal current release {tx_rel!r}", file=sys.stderr)
    sys.exit(1)
st_val = prev.get("status")
if st_val != "COMMITTED":
    print(f".prev status must be COMMITTED, got {st_val!r}", file=sys.stderr)
    sys.exit(1)

imgs = prev.get("images")
if not isinstance(imgs, dict) or not digest_re.fullmatch(str(imgs.get("controlPlane", ""))) or not digest_re.fullmatch(str(imgs.get("worker", ""))):
    print(f"Invalid or missing image digests in .prev schema!", file=sys.stderr)
    sys.exit(1)

print(prev_rid)
' "${CURRENT_RELEASE_FILE}" "${PREV_RELEASE_FILE}" "${TX_ID}" "${TX_RELEASE_ID}" "${TX_PREV_RELEASE_ID:-}"); then
                echo "CRITICAL: Window 2 .prev validation failed! Refusing to overwrite ${CURRENT_RELEASE_FILE}." >&2
                fail_recovery "RECOVERY_REQUIRED" "WINDOW2_INVALID_PREV_POINTER"
            fi

            echo "Validated Stage 7 .prev manifest for '${prev_rel_id}'. Restoring ${CURRENT_RELEASE_FILE} for manual recovery baseline..."
            if ! atomic_durable_copy_file "${PREV_RELEASE_FILE}" "${CURRENT_RELEASE_FILE}" "0640"; then
                fail_recovery "RECOVERY_REQUIRED" "WINDOW2_RESTORE_CURRENT_POINTER_FAILED"
            fi

            fail_recovery "RECOVERY_REQUIRED" "WINDOW2_RECOVERY_MANUAL_REQUIRED_EXIT_${G_EXIT}"
        fi
    fi
}

if [[ "${BASH_SOURCE[0]}" == "${0}" ]]; then
    case "${MODE}" in
        status)
            inspect_status
            ;;
        clear-lockout)
            clear_lockout
            ;;
        reconcile)
            reconcile_system
            ;;
    esac
fi
