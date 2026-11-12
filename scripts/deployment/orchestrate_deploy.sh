#!/usr/bin/env bash
# ==============================================================================
# OpenAutomate — Phase 10: Host Deployment Orchestrator
# Governed by: migration/PHASE-10-JENKINS-CICD-INTEGRATION.md (Revision 10F)
# Enforces 12-state transactional deployment, strict TLS acceptance, and verified rollback.
# ==============================================================================
set -eo pipefail

PHASE10_CONTRACT_VERSION="10F.2"
DEPLOY_START_EPOCH=$(date +%s)
RELEASE_ID="${1:-${RELEASE_ID:-}}"
TX_ID="tx-${RELEASE_ID}"
DEPLOY_BASE_PATH="${DEPLOY_BASE_PATH:-/data/open-automate}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
STAGING_DIR="${DEPLOY_BASE_PATH}/staging/${RELEASE_ID}"
[ -d "${STAGING_DIR}" ] || STAGING_DIR="${SCRIPT_DIR}"

CURRENT_RELEASE_FILE="${DEPLOY_BASE_PATH}/current_release.json"
PREV_RELEASE_FILE="${DEPLOY_BASE_PATH}/current_release.json.prev"
PREV_SNAPSHOT_FILE="${DEPLOY_BASE_PATH}/.committed_release.snapshot"
LOCKOUT_FILE="${DEPLOY_BASE_PATH}/MAINTENANCE_LOCKOUT"
LOCK_FILE="${DEPLOY_BASE_PATH}/.deploy.lock"
TX_FILE="${DEPLOY_BASE_PATH}/transactions/${TX_ID}.json"
DEVADMIN_TOKEN_FILE="${DEVADMIN_TOKEN_FILE:-/run/user/$(id -u)/deploy-${TX_ID}.token}"
TARGET_HOST="${TARGET_HOST:-egov-oam.pune.cdac.in}"
CA_CERT="${CA_CERT:-${DEPLOY_BASE_PATH}/nginx/certs/ca.crt}"
BIN_RECONCILER_PATH="${DEPLOY_BASE_PATH}/bin/crash_reconcile.sh"

IN_CRITICAL_SECTION=false
PREV_RELEASE_ID=""

# ------------------------------------------------------------------------------
# Credential Cleanup & Reaper
# ------------------------------------------------------------------------------
reap_stale_ephemeral_tokens() {
    local run_dir
    run_dir="/run/user/$(id -u)"
    [ -d "${run_dir}" ] || return 0
    python3 -c '
import os, sys, time, json

run_dir = sys.argv[1]
tx_dir = sys.argv[2]
cur_token = os.path.abspath(sys.argv[3]) if sys.argv[3] else ""
now = time.time()

try:
    names = os.listdir(run_dir)
except OSError:
    sys.exit(0)

for name in names:
    if not (name.startswith("deploy-tx-") and name.endswith(".token")):
        continue
    fpath = os.path.join(run_dir, name)
    if os.path.abspath(fpath) == cur_token:
        continue
    tx_name = name[len("deploy-"):-len(".token")] + ".json"
    tx_path = os.path.join(tx_dir, tx_name)
    should_remove = False
    try:
        st = os.lstat(fpath)
        if now - st.st_mtime > 1800:
            should_remove = True
        elif os.path.isfile(tx_path):
            with open(tx_path, "r", encoding="utf-8") as tf:
                state = json.load(tf).get("state", "")
            if state in ("COMMITTED", "ROLLED_BACK", "ABORTED"):
                should_remove = True
    except Exception:
        pass
    if should_remove:
        try:
            os.remove(fpath)
        except OSError:
            pass
' "${run_dir}" "${DEPLOY_BASE_PATH}/transactions" "${DEVADMIN_TOKEN_FILE}" 2>/dev/null || true
}

cleanup_ephemeral_token() {
    if [ -n "${DEVADMIN_TOKEN_FILE:-}" ] && [ -f "${DEVADMIN_TOKEN_FILE}" ]; then
        # Never delete persistent operator secrets if explicitly configured under /secrets/
        if [[ "${DEVADMIN_TOKEN_FILE}" != *"/secrets/"* ]]; then
            rm -f "${DEVADMIN_TOKEN_FILE}" 2>/dev/null || true
        fi
    fi
    reap_stale_ephemeral_tokens
}

on_exit_guard() {
    local rc=$?
    set +e
    if [ "${IN_CRITICAL_SECTION}" = "true" ] && [ $rc -ne 0 ]; then
        echo "CRITICAL: Unexpected termination (exit=${rc}) during critical deployment/rollback phase! Engaging durable lockout." >&2
        if ! establish_lockout "UNEXPECTED_EXIT_CODE_${rc}_IN_CRITICAL_SECTION"; then
            echo "FATAL: Could not persist MAINTENANCE_LOCKOUT in exit guard!" >&2
        fi
    fi
    cleanup_ephemeral_token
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
import os, sys, hashlib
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
    local reason="${1:-UNSPECIFIED_CRITICAL_FAILURE}"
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
' "${now}" "${reason}" "${TX_ID:-unknown}" "${RELEASE_ID:-unknown}") || return 1

    if ! atomic_durable_write "${LOCKOUT_FILE}" "${payload}"; then
        echo "FATAL: Unable to durably write MAINTENANCE_LOCKOUT at '${LOCKOUT_FILE}' (reason: ${reason})!" >&2
        return 1
    fi
    echo "MAINTENANCE LOCKOUT ENGAGED: ${LOCKOUT_FILE} (reason: ${reason})" >&2
    return 0
}

# Transaction state recording
set_tx_state() {
    local state="$1"
    local reason="${2:-}"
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
print(json.dumps(obj, indent=2))
' "${TX_ID}" "${RELEASE_ID}" "${state}" "${reason}" "${now}" "${PREV_RELEASE_ID:-}") || return 1
    atomic_durable_write "${TX_FILE}" "${payload}" || return 1
    echo "[${now}] Transaction [${TX_ID}] State: ${state} (reason: ${reason:-none})"
}

# Resilient fail-closed handler immune to set -e termination
fail_rollback() {
    local target_state="${1:-ROLLBACK_FAILED}"
    local reason="${2:-ROLLBACK_STEP_FAILED}"
    set +e
    IN_CRITICAL_SECTION=false
    echo "CRITICAL: Rollback aborted (${target_state}: ${reason}). Failing closed!" >&2
    if ! set_tx_state "${target_state}" "${reason}"; then
        echo "ERROR: Failed to persist transaction failure state '${target_state}' to '${TX_FILE}'!" >&2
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
    print("ERROR: DEVADMIN_TOKEN_FILE path is empty.", file=sys.stderr)
    sys.exit(1)
try:
    st = os.lstat(tf)
except OSError as e:
    print(f"ERROR: Token file missing or inaccessible ({tf}): {e}", file=sys.stderr)
    sys.exit(1)
if not stat.S_ISREG(st.st_mode):
    print(f"ERROR: Token file must be a regular file: {tf}", file=sys.stderr)
    sys.exit(1)
if (st.st_mode & 0o077) != 0:
    print(f"ERROR: Token file {tf} has overly permissive mode {oct(stat.S_IMODE(st.st_mode))}; expected 0600/0400.", file=sys.stderr)
    sys.exit(1)
if st.st_uid not in (os.geteuid(), 0):
    print(f"ERROR: Token file {tf} owner invalid (uid={st.st_uid}).", file=sys.stderr)
    sys.exit(1)
try:
    with open(tf, "r", encoding="utf-8") as f:
        val = f.read().strip()
except Exception as e:
    print(f"ERROR: Cannot read token file {tf}: {e}", file=sys.stderr)
    sys.exit(1)
if not val:
    print(f"ERROR: Token file {tf} is empty.", file=sys.stderr)
    sys.exit(1)
' "${token_file}"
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

# Strict HTTPS GET validating certificate chains, hostnames, and configured CA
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

headers = {"User-Agent": "OpenAutomate-Orchestrator/1.0", "Host": target_host}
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
if not rel_id or rel_id != expected_rel:
    print(f"ERROR: Manifest releaseId {rel_id!r} != expected {expected_rel!r}", file=sys.stderr)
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
if expected in digests:
    sys.exit(0)
sys.exit(1)
' "${expected_digest}" "${repo_digests}"
}

# ------------------------------------------------------------------------------
# Dedicated 5-Component Subordinate Rollback Verification Routine
# ------------------------------------------------------------------------------
verify_rollback_five_components() {
    local prev_id="$1"
    local prev_cp_digest="$2"
    local prev_w_digest="$3"
    echo "=== Executing 5-Component Subordinate Rollback Verification Protocol ==="

    # Mandatory immutable digest preconditions (never skip when empty!)
    local digest_re='^([a-zA-Z0-9._-]+(:[0-9]+)?/)?[a-z0-9._/-]+@sha256:[a-f0-9]{64}$'
    if [[ ! "${prev_cp_digest}" =~ $digest_re ]] || [[ ! "${prev_w_digest}" =~ $digest_re ]]; then
        echo "Rollback Verification FAILED: Previous release digests are mandatory and must be immutable @sha256 digests! (cp='${prev_cp_digest}', worker='${prev_w_digest}')" >&2
        return 1
    fi

    if ! validate_ca_cert "${CA_CERT}"; then
        echo "Rollback Verification FAILED: Valid TLS CA certificate required at '${CA_CERT}'!" >&2
        return 1
    fi

    # Component 1: Control Plane Verification
    echo "Verifying Component 1: Control Plane Image Digest & Readiness..."
    if ! verify_docker_container_digest "openautomate-control-plane" "${prev_cp_digest}"; then
        echo "Rollback Verification FAILED (Comp 1): Control Plane container digest does not match '${prev_cp_digest}'" >&2
        return 1
    fi

    local cp_ready=0
    local cp_url="${READINESS_OVERRIDE_URL:-https://${TARGET_HOST}/actuator/health/readiness}"
    for _ in $(seq 1 12); do
        local cp_body
        cp_body=$(https_verified_get "${cp_url}" "${TARGET_HOST}" "${CA_CERT}" 2>/dev/null || true)
        if python3 -c '
import json, sys
try:
    d = json.loads(sys.argv[1])
    sys.exit(0 if d.get("status") == "UP" else 1)
except Exception:
    sys.exit(1)
' "${cp_body}" 2>/dev/null; then
            cp_ready=1
            break
        fi
        sleep 5
    done
    if [ $cp_ready -ne 1 ]; then
        echo "Rollback Verification FAILED (Comp 1): Control Plane failed strict TLS readiness probe!" >&2
        return 1
    fi
    echo "Component 1 Verified: Control Plane is UP on previous digest."

    # Component 2: Worker Grid Verification (Container Image + Authenticated API Health)
    echo "Verifying Component 2: Worker Grid Container Images & Authenticated Health..."
    for w_name in openautomate-worker-1 openautomate-worker-2 openautomate-worker-3; do
        if ! verify_docker_container_digest "${w_name}" "${prev_w_digest}"; then
            echo "Rollback Verification FAILED (Comp 2): Worker ${w_name} digest does not match '${prev_w_digest}'" >&2
            return 1
        fi
    done

    if ! validate_token_file "${DEVADMIN_TOKEN_FILE}"; then
        echo "Rollback Verification FAILED (Comp 2): Valid DEVADMIN_TOKEN_FILE required for Worker Registry probe!" >&2
        return 1
    fi

    local workers_url="${WORKERS_OVERRIDE_URL:-https://${TARGET_HOST}/api/v1/admin/workers}"
    local workers_json
    if ! workers_json=$(https_verified_get "${workers_url}" "${TARGET_HOST}" "${CA_CERT}" "${DEVADMIN_TOKEN_FILE}"); then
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
    echo "Component 2 Verified: All 3 workers online, fresh heartbeats, valid incarnations, previous image digests."

    # Component 3: Exact Frontend Symlink & Document Root Integrity
    echo "Verifying Component 3: Frontend Symlink & Document Root..."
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

raw_target = os.readlink(cur_link)
if raw_target != expected_rel:
    print(f"Rollback Verification FAILED (Comp 3): frontend/current raw symlink target {raw_target!r} != {expected_rel!r}", file=sys.stderr)
    sys.exit(1)

resolved_dir = os.path.realpath(cur_link)
if resolved_dir != expected_dir or not os.path.isdir(resolved_dir):
    print(f"Rollback Verification FAILED (Comp 3): frontend/current canonical path {resolved_dir!r} != {expected_dir!r}", file=sys.stderr)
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
        echo "Rollback Verification FAILED (Comp 3): Strict TLS ingress root does not return valid HTML!" >&2
        return 1
    fi
    echo "Component 3 Verified: Frontend symlink exact and returns valid HTML over TLS."

    # Component 4: Exact Nginx Configuration Inventory, Canonical Symlinks & Ingress Availability
    echo "Verifying Component 4: Nginx Exact Config Inventory & Reload Integrity..."
    if ! python3 -c '
import os, sys

base = sys.argv[1]
prev_id = sys.argv[2]
conf_dir = os.path.join(base, "nginx", "conf.d")
expected_release_dir = os.path.join(conf_dir, "releases", prev_id)
expected_release_real = os.path.realpath(expected_release_dir)

if not os.path.isdir(expected_release_real):
    print(f"Rollback Verification FAILED (Comp 4): Expected Nginx release dir missing: {expected_release_dir}", file=sys.stderr)
    sys.exit(1)

expected_confs = sorted(
    f for f in os.listdir(expected_release_dir)
    if f.endswith(".conf") and os.path.isfile(os.path.join(expected_release_dir, f))
)
if "default.conf" not in expected_confs:
    print(f"Rollback Verification FAILED (Comp 4): default.conf missing in {expected_release_dir}", file=sys.stderr)
    sys.exit(1)

# Check optional release-manifest nginxConfigs inventory if available
manifest_file = os.path.join(base, "releases", prev_id, "release-manifest.json")
if os.path.isfile(manifest_file):
    try:
        import json
        mf_confs = json.load(open(manifest_file, "r", encoding="utf-8")).get("nginxConfigs")
        if mf_confs is not None and sorted(mf_confs) != expected_confs:
            print(f"Rollback Verification FAILED (Comp 4): Nginx conf inventory {expected_confs} != manifest {mf_confs}", file=sys.stderr)
            sys.exit(1)
    except Exception as e:
        print(f"Rollback Verification FAILED (Comp 4): Failed reading manifest inventory: {e}", file=sys.stderr)
        sys.exit(1)

actual_entries = sorted(e for e in os.listdir(conf_dir) if e != "releases")
actual_confs = [e for e in actual_entries if e.endswith(".conf")]
non_conf = [e for e in actual_entries if not e.endswith(".conf")]
if non_conf:
    print(f"Rollback Verification FAILED (Comp 4): Unexpected non-conf entries in conf.d: {non_conf}", file=sys.stderr)
    sys.exit(1)

if actual_confs != expected_confs:
    print(f"Rollback Verification FAILED (Comp 4): Nginx conf inventory mismatch! Expected={expected_confs}, Actual={actual_confs}", file=sys.stderr)
    sys.exit(1)

for cname in expected_confs:
    cpath = os.path.join(conf_dir, cname)
    if not os.path.islink(cpath):
        print(f"Rollback Verification FAILED (Comp 4): {cpath} is not a symlink!", file=sys.stderr)
        sys.exit(1)
    expected_raw = f"releases/{prev_id}/{cname}"
    raw_target = os.readlink(cpath)
    if raw_target != expected_raw:
        print(f"Rollback Verification FAILED (Comp 4): {cpath} raw symlink {raw_target!r} != {expected_raw!r}", file=sys.stderr)
        sys.exit(1)
    resolved = os.path.realpath(cpath)
    expected_file_real = os.path.realpath(os.path.join(expected_release_real, cname))
    if resolved != expected_file_real or not os.path.isfile(resolved):
        print(f"Rollback Verification FAILED (Comp 4): {cpath} resolved to {resolved!r}, expected {expected_file_real!r}", file=sys.stderr)
        sys.exit(1)
    if os.path.commonpath([expected_release_real, resolved]) != expected_release_real:
        print(f"Rollback Verification FAILED (Comp 4): {cpath} escapes release directory {expected_release_real}", file=sys.stderr)
        sys.exit(1)
' "${DEPLOY_BASE_PATH}" "${prev_id}"; then
        return 1
    fi

    if ! docker compose -p openautomate exec -T openautomate-nginx nginx -t; then
        echo "Rollback Verification FAILED (Comp 4): nginx -t failed!" >&2
        return 1
    fi
    if ! docker compose -p openautomate exec -T openautomate-nginx nginx -s reload; then
        echo "Rollback Verification FAILED (Comp 4): nginx -s reload failed!" >&2
        return 1
    fi
    if ! https_verified_get "${root_url}" "${TARGET_HOST}" "${CA_CERT}" >/dev/null; then
        echo "Rollback Verification FAILED (Comp 4): External strict TLS HTTPS ingress probe failed!" >&2
        return 1
    fi
    echo "Component 4 Verified: Exact Nginx inventory restored, config test passed, strict TLS ingress verified."

    # Component 5: Window 1 Authoritative Durable Pointer Semantics (NEVER fall back to .prev!)
    echo "Verifying Component 5: Window 1 Authoritative Pointer Semantics..."
    if [ ! -f "${PREV_SNAPSHOT_FILE}" ]; then
        echo "Rollback Verification FAILED (Comp 5): Authoritative pre-deployment snapshot '${PREV_SNAPSHOT_FILE}' is missing! Stale .prev will NOT be used." >&2
        return 1
    fi

    if ! validate_release_manifest_digests "${PREV_SNAPSHOT_FILE}" "${prev_id}" >/dev/null; then
        echo "Rollback Verification FAILED (Comp 5): Pre-deployment snapshot '${PREV_SNAPSHOT_FILE}' is invalid or does not match '${prev_id}'!" >&2
        return 1
    fi

    if [ -f "${CURRENT_RELEASE_FILE}" ]; then
        # If current_release.json already exists, it MUST match prev_id and snapshot; mismatched existing pointer is a split-brain inconsistency!
        if ! validate_release_manifest_digests "${CURRENT_RELEASE_FILE}" "${prev_id}" >/dev/null; then
            echo "Rollback Verification FAILED (Comp 5): Existing '${CURRENT_RELEASE_FILE}' is corrupt or mismatched with '${prev_id}'! Failing closed." >&2
            return 1
        fi
        if ! python3 -c '
import json, sys
cur = json.load(open(sys.argv[1], "r", encoding="utf-8"))
snap = json.load(open(sys.argv[2], "r", encoding="utf-8"))
if cur.get("releaseId") != snap.get("releaseId") or cur.get("images") != snap.get("images"):
    print("Rollback Verification FAILED (Comp 5): current_release.json inconsistent with committed snapshot!", file=sys.stderr)
    sys.exit(1)
' "${CURRENT_RELEASE_FILE}" "${PREV_SNAPSHOT_FILE}"; then
            return 1
        fi
    else
        echo "Restoring missing '${CURRENT_RELEASE_FILE}' exclusively from authoritative snapshot '${PREV_SNAPSHOT_FILE}'..."
        if ! atomic_durable_copy_file "${PREV_SNAPSHOT_FILE}" "${CURRENT_RELEASE_FILE}" "0640"; then
            echo "Rollback Verification FAILED (Comp 5): Failed restoring '${CURRENT_RELEASE_FILE}' from snapshot!" >&2
            return 1
        fi
        if ! validate_release_manifest_digests "${CURRENT_RELEASE_FILE}" "${prev_id}" >/dev/null; then
            echo "Rollback Verification FAILED (Comp 5): Restored '${CURRENT_RELEASE_FILE}' readback verification failed!" >&2
            return 1
        fi
    fi

    echo "Component 5 Verified: current_release.json authoritatively confirms '${prev_id}'."
    echo "=== All 5 Rollback Verification Components Satisfied Successfully ==="
    return 0
}

# ------------------------------------------------------------------------------
# Fail-Closed Subordinate Rollback Executor (Set -e Safe!)
# ------------------------------------------------------------------------------
execute_rollback() {
    local fail_reason="$1"
    echo ""
    echo "=========================================================================="
    echo "CRITICAL DEPLOYMENT FAILURE: ${fail_reason}"
    echo "Initiating Subordinate Rollback..."
    echo "=========================================================================="

    if ! set_tx_state "ROLLING_BACK" "${fail_reason}"; then
        fail_rollback "ROLLBACK_FAILED" "TX_WRITE_FAILED_ON_ROLLING_BACK"
    fi

    if [ "${IS_BOOTSTRAP}" = "true" ]; then
        echo "Executing safe targeted teardown of application-tier containers..."
        if ! docker compose -p openautomate stop openautomate-control-plane openautomate-worker-1 openautomate-worker-2 openautomate-worker-3 openautomate-nginx; then
            fail_rollback "ROLLBACK_FAILED" "BOOTSTRAP_STOP_FAILED"
        fi
        if ! docker compose -p openautomate rm -f openautomate-control-plane openautomate-worker-1 openautomate-worker-2 openautomate-worker-3 openautomate-nginx; then
            fail_rollback "ROLLBACK_FAILED" "BOOTSTRAP_RM_FAILED"
        fi
        if ! rm -f "${DEPLOY_BASE_PATH}/frontend/current"; then
            fail_rollback "ROLLBACK_FAILED" "BOOTSTRAP_FRONTEND_SYMLINK_REMOVE_FAILED"
        fi
        IN_CRITICAL_SECTION=false
        if ! set_tx_state "ROLLED_BACK" "BOOTSTRAP_TARGETED_TEARDOWN"; then
            fail_rollback "ROLLBACK_FAILED" "TX_WRITE_FAILED_ON_BOOTSTRAP_ROLLED_BACK"
        fi
        echo "Targeted bootstrap teardown complete. Persistent infrastructure preserved."
        exit 1
    fi

    # Require previous release manifest + checksums + compose + digests strictly (NO skip, NO snapshot fallback)
    local prev_release_dir="${DEPLOY_BASE_PATH}/releases/${PREV_RELEASE_ID}"
    local prev_manifest="${prev_release_dir}/release-manifest.json"
    local prev_checksums="${prev_release_dir}/checksums.sha256"

    if [ ! -f "${prev_manifest}" ]; then
        fail_rollback "ROLLBACK_FAILED" "PREVIOUS_MANIFEST_MISSING"
    fi

    if [ -f "${prev_checksums}" ]; then
        if ! python3 -c '
import os, sys, hashlib

base = sys.argv[1]
prev_id = sys.argv[2]
checksum_file = sys.argv[3]
manifest_verified = False

with open(checksum_file, "r", encoding="utf-8") as cf:
    for raw in cf:
        raw = raw.rstrip("\n")
        if not raw:
            continue
        expected_hash, rel = raw.split(None, 1)
        rel = rel.strip()
        if rel.startswith("./"):
            rel = rel[2:]
        if rel == "release-manifest.json":
            target = os.path.join(base, "releases", prev_id, "release-manifest.json")
            manifest_verified = True
        elif rel == "docker-compose.release.yml":
            target = os.path.join(base, "releases", prev_id, "docker-compose.release.yml")
        elif rel.startswith("nginx/conf.d/"):
            sub = rel[len("nginx/conf.d/"):]
            target = os.path.join(base, "nginx", "conf.d", "releases", prev_id, sub)
        elif rel.startswith("frontend/"):
            sub = rel[len("frontend/"):]
            target = os.path.join(base, "frontend", "releases", prev_id, sub)
        elif rel in ("verify_gates.py", "crash_reconcile.sh", "build.digests"):
            target = os.path.join(base, "releases", prev_id, rel)
        else:
            continue

        if not os.path.isfile(target):
            print(f"ERROR: Previous release artifact missing during checksum check: {target}", file=sys.stderr)
            sys.exit(1)
        h = hashlib.sha256()
        with open(target, "rb") as tf:
            while chunk := tf.read(65536):
                h.update(chunk)
        if h.hexdigest() != expected_hash:
            print(f"ERROR: Checksum mismatch for previous release artifact {target}!", file=sys.stderr)
            sys.exit(1)

if not manifest_verified:
    print("ERROR: checksums.sha256 missing release-manifest.json entry!", file=sys.stderr)
    sys.exit(1)
' "${DEPLOY_BASE_PATH}" "${PREV_RELEASE_ID}" "${prev_checksums}"; then
            fail_rollback "ROLLBACK_FAILED" "PREVIOUS_MANIFEST_CHECKSUM_MISMATCH"
        fi
    else
        echo "CRITICAL: Previous release checksums manifest '${prev_checksums}' missing!" >&2
        fail_rollback "ROLLBACK_FAILED" "PREVIOUS_CHECKSUMS_MISSING"
    fi

    local parsed_digests
    if ! parsed_digests=$(validate_release_manifest_digests "${prev_manifest}" "${PREV_RELEASE_ID}"); then
        fail_rollback "ROLLBACK_FAILED" "PREVIOUS_DIGESTS_MISSING_OR_MALFORMED"
    fi
    local prev_cp_digest="${parsed_digests%%|*}"
    local prev_w_digest="${parsed_digests##*|}"

    local prev_compose="${prev_release_dir}/docker-compose.release.yml"
    [ -f "${prev_compose}" ] || prev_compose="${prev_release_dir}/docker-compose.prod.yml"
    if [ ! -f "${prev_compose}" ]; then
        fail_rollback "ROLLBACK_FAILED" "PREVIOUS_COMPOSE_MISSING"
    fi

    local prev_nginx_dir="${DEPLOY_BASE_PATH}/nginx/conf.d/releases/${PREV_RELEASE_ID}"
    if [ ! -d "${prev_nginx_dir}" ] || [ ! -f "${prev_nginx_dir}/default.conf" ]; then
        fail_rollback "ROLLBACK_FAILED" "PREVIOUS_NGINX_DIR_MISSING"
    fi

    local prev_frontend_dir="${DEPLOY_BASE_PATH}/frontend/releases/${PREV_RELEASE_ID}"
    if [ ! -d "${prev_frontend_dir}" ] || [ ! -f "${prev_frontend_dir}/index.html" ]; then
        fail_rollback "ROLLBACK_FAILED" "PREVIOUS_FRONTEND_DIR_MISSING"
    fi

    # 1. Restore previous release containers
    echo "Restoring previous release application containers..."
    if ! docker compose -p openautomate -f "${prev_compose}" up -d --no-deps \
        openautomate-control-plane openautomate-worker-1 openautomate-worker-2 openautomate-worker-3 openautomate-nginx; then
        fail_rollback "ROLLBACK_FAILED" "ROLLBACK_DOCKER_COMPOSE_UP_FAILED"
    fi

    # 2. Restore exact Nginx configuration inventory & symlinks BEFORE nginx -t & reload
    echo "Restoring Nginx configuration symlinks for ${PREV_RELEASE_ID}..."
    for existing_entry in "${DEPLOY_BASE_PATH}/nginx/conf.d"/*.conf; do
        [ -e "${existing_entry}" ] || [ -L "${existing_entry}" ] || continue
        local eb
        eb=$(basename "${existing_entry}")
        if [ ! -f "${prev_nginx_dir}/${eb}" ]; then
            if ! rm -f "${existing_entry}"; then
                fail_rollback "ROLLBACK_FAILED" "ROLLBACK_NGINX_STALE_CONF_REMOVE_FAILED"
            fi
        fi
    done

    for conf_path in "${prev_nginx_dir}"/*.conf; do
        [ -f "${conf_path}" ] || continue
        local cname
        cname=$(basename "${conf_path}")
        if ! atomic_symlink_replace "releases/${PREV_RELEASE_ID}/${cname}" "${DEPLOY_BASE_PATH}/nginx/conf.d/${cname}"; then
            fail_rollback "ROLLBACK_FAILED" "ROLLBACK_NGINX_SYMLINK_FAILED"
        fi
    done

    # 3. Restore Frontend symlink
    echo "Restoring frontend symlink to releases/${PREV_RELEASE_ID}..."
    if ! atomic_symlink_replace "releases/${PREV_RELEASE_ID}" "${DEPLOY_BASE_PATH}/frontend/current"; then
        fail_rollback "ROLLBACK_FAILED" "ROLLBACK_FRONTEND_SYMLINK_FAILED"
    fi

    # 4. Validate Nginx config & reload BEFORE 5-component checks
    if ! docker compose -p openautomate exec -T openautomate-nginx nginx -t; then
        fail_rollback "ROLLBACK_FAILED" "ROLLBACK_NGINX_TEST_FAILED"
    fi
    if ! docker compose -p openautomate exec -T openautomate-nginx nginx -s reload; then
        fail_rollback "ROLLBACK_FAILED" "ROLLBACK_NGINX_RELOAD_FAILED"
    fi

    # 5. Execute complete 5-component verification protocol
    if verify_rollback_five_components "${PREV_RELEASE_ID}" "${prev_cp_digest}" "${prev_w_digest}"; then
        IN_CRITICAL_SECTION=false
        if ! set_tx_state "ROLLED_BACK" "${fail_reason}"; then
            fail_rollback "ROLLBACK_FAILED" "TX_WRITE_FAILED_ON_ROLLED_BACK"
        fi
        echo "Subordinate rollback verified successfully. Terminating with failure."
        exit 1
    else
        fail_rollback "ROLLBACK_FAILED" "ROLLBACK_VERIFICATION_FAILED"
    fi
}

# ------------------------------------------------------------------------------
# Main Deployment Orchestration Sequence
# ------------------------------------------------------------------------------
run_deployment() {
    local target_rel="${1:-${RELEASE_ID:-}}"
    if [ -n "${target_rel}" ]; then
        RELEASE_ID="${target_rel}"
        TX_ID="tx-${RELEASE_ID}"
        TX_FILE="${DEPLOY_BASE_PATH}/transactions/${TX_ID}.json"
        STAGING_DIR="${DEPLOY_BASE_PATH}/staging/${RELEASE_ID}"
        [ -d "${STAGING_DIR}" ] || STAGING_DIR="${SCRIPT_DIR}"
        DEVADMIN_TOKEN_FILE="${DEVADMIN_TOKEN_FILE:-/run/user/$(id -u)/deploy-${TX_ID}.token}"
    fi

    # 0. Strict Release ID format validation
    if [[ ! "${RELEASE_ID}" =~ ^release-[0-9]{8}-[a-zA-Z0-9]+-b[0-9]+$ ]]; then
        echo "ERROR: Invalid or missing RELEASE_ID '${RELEASE_ID}'. Expected format 'release-YYYYMMDD-<sha>-b<num>'." >&2
        exit 40
    fi

    echo "=== [OpenAutomate Orchestrator] Initializing Deployment for ${RELEASE_ID} ==="

    # Fast-fail lockout check prior to lock
    if [ -f "${LOCKOUT_FILE}" ]; then
        echo "CRITICAL: Maintenance lockout marker '${LOCKOUT_FILE}' is engaged!" >&2
        exit 2
    fi

    # Approach B: Require flock executable
    if ! command -v flock >/dev/null 2>&1; then
        echo "ERROR: Required locking utility 'flock' is missing from PATH." >&2
        exit 1
    fi

    # Acquire non-blocking exclusive deployment lock
    mkdir -p "${DEPLOY_BASE_PATH}/transactions"
    touch "${LOCK_FILE}"
    exec 200>"${LOCK_FILE}"
    if ! flock -x -n 200; then
        echo "ERROR: Another deployment or reconciliation process is currently active." >&2
        exit 1
    fi

    # Race-safe post-lock recheck of MAINTENANCE_LOCKOUT
    if [ -f "${LOCKOUT_FILE}" ]; then
        echo "CRITICAL: Maintenance lockout marker '${LOCKOUT_FILE}' engaged before lock acquisition!" >&2
        exit 2
    fi

    # 1. PRECHECK Phase
    set_tx_state "PRECHECK"

    if [ ! -f "${STAGING_DIR}/checksums.sha256" ]; then
        echo "ERROR: Required checksums.sha256 manifest missing from staging bundle!" >&2
        set_tx_state "ABORTED" "CHECKSUM_MANIFEST_MISSING"
        exit 1
    fi

    echo "Verifying cryptographic SHA-256 checksums..."
    if ! (cd "${STAGING_DIR}" && sha256sum -c checksums.sha256 >/dev/null 2>&1); then
        echo "ERROR: Cryptographic SHA-256 checksum verification failed!" >&2
        set_tx_state "ABORTED" "CHECKSUM_VERIFICATION_FAILED"
        exit 1
    fi

    # Detect Bootstrap vs Upgrade Mode
    IS_BOOTSTRAP=false
    PREV_RELEASE_ID=""
    if [ ! -f "${CURRENT_RELEASE_FILE}" ]; then
        IS_BOOTSTRAP=true
        echo "INFO: First-deployment bootstrap mode detected."
    else
        local prev_digests_parsed
        if ! prev_digests_parsed=$(python3 -c '
import json, sys, re
p = sys.argv[1]
digest_re = re.compile(r"^([a-zA-Z0-9._-]+(?::[0-9]+)?/)?[a-z0-9._/-]+@sha256:[a-f0-9]{64}$")
m = json.load(open(p, "r", encoding="utf-8"))
rid = m.get("releaseId", "")
if not re.fullmatch(r"release-[0-9]{8}-[a-zA-Z0-9]+-b[0-9]+", rid):
    raise ValueError(f"Invalid previous releaseId: {rid!r}")
imgs = m.get("images") or {}
cp, wk = imgs.get("controlPlane", ""), imgs.get("worker", "")
if not digest_re.fullmatch(cp) or not digest_re.fullmatch(wk):
    raise ValueError("Missing or malformed image digests in current_release.json")
print(rid)
' "${CURRENT_RELEASE_FILE}"); then
            echo "ERROR: Corrupt current_release.json!" >&2
            set_tx_state "ABORTED" "CORRUPT_CURRENT_RELEASE_FILE"
            exit 1
        fi
        PREV_RELEASE_ID="${prev_digests_parsed}"
        echo "INFO: Existing active committed release: ${PREV_RELEASE_ID}"

        # Preserve exact-byte authoritative pre-deployment committed manifest snapshot
        if ! atomic_durable_copy_file "${CURRENT_RELEASE_FILE}" "${PREV_SNAPSHOT_FILE}" "0640"; then
            echo "ERROR: Failed persisting pre-deployment snapshot!" >&2
            set_tx_state "ABORTED" "SNAPSHOT_WRITE_FAILED"
            exit 1
        fi
        set_tx_state "PRECHECK" "PREVIOUS_RELEASE_SNAPSHOT_CAPTURED"
    fi

    # Validate credential and TLS CA certificate BEFORE activation
    if ! validate_token_file "${DEVADMIN_TOKEN_FILE}"; then
        set_tx_state "ABORTED" "DEVADMIN_TOKEN_INVALID"
        exit 1
    fi
    if ! validate_ca_cert "${CA_CERT}"; then
        set_tx_state "ABORTED" "TLS_CA_CERT_INVALID"
        exit 1
    fi

    # 2. STAGED Phase
    set_tx_state "STAGED"

    local COMPOSE_SRC="${STAGING_DIR}/docker-compose.release.yml"
    [ -f "${COMPOSE_SRC}" ] || COMPOSE_SRC="${STAGING_DIR}/docker-compose.prod.yml"
    if [ ! -f "${COMPOSE_SRC}" ]; then
        echo "ERROR: Compose manifest missing from staging bundle!" >&2
        set_tx_state "ABORTED" "COMPOSE_MANIFEST_MISSING"
        exit 1
    fi

    echo "Validating Docker Compose manifest syntax..."
    if ! docker compose -p openautomate -f "${COMPOSE_SRC}" config -q 2>/dev/null; then
        echo "ERROR: Compose dry-run validation failed!" >&2
        set_tx_state "ABORTED" "COMPOSE_SYNTAX_FAILED"
        exit 1
    fi

    # 3. PREPARED Phase
    set_tx_state "PREPARED"

    if [ ! -f "${STAGING_DIR}/build.digests" ]; then
        echo "ERROR: build.digests missing from staging bundle!" >&2
        set_tx_state "ABORTED" "BUILD_DIGESTS_MISSING"
        exit 1
    fi

    local digest_out
    if ! digest_out=$(python3 -c '
import sys, re, json
lines = open(sys.argv[1], "r", encoding="utf-8").read().splitlines()
allowed = {"CP_DIGEST", "WORKER_DIGEST", "RELEASE_ID", "IMAGE_TAG"}
seen = {}
for raw in lines:
    if not raw.strip():
        continue
    if "=" not in raw:
        sys.exit(1)
    k, v = raw.split("=", 1)
    if k != k.strip() or k not in allowed or k in seen:
        sys.exit(1)
    v = v.strip()
    if not v or "\"" in v or "\x27" in v or " " in v:
        sys.exit(1)
    seen[k] = v
digest_re = re.compile(r"^([a-zA-Z0-9._-]+(?::[0-9]+)?/)?[a-z0-9._/-]+@sha256:[a-f0-9]{64}$")
cp, wk = seen.get("CP_DIGEST", ""), seen.get("WORKER_DIGEST", "")
if not digest_re.fullmatch(cp) or not digest_re.fullmatch(wk):
    sys.exit(1)
print(f"{cp}|{wk}")
' "${STAGING_DIR}/build.digests"); then
        echo "ERROR: Invalid build.digests in staging bundle!" >&2
        set_tx_state "ABORTED" "IMAGE_DIGEST_INVALID"
        exit 1
    fi
    local CP_DIGEST="${digest_out%%|*}"
    local WORKER_DIGEST="${digest_out##*|}"

    echo "Pre-pulling verified immutable Control Plane image: ${CP_DIGEST}..."
    if ! docker pull "${CP_DIGEST}" >/dev/null 2>&1; then
        echo "ERROR: Failed to pull ${CP_DIGEST}" >&2
        set_tx_state "ABORTED" "IMAGE_PULL_FAILED"
        exit 1
    fi

    echo "Pre-pulling verified immutable Worker image: ${WORKER_DIGEST}..."
    if ! docker pull "${WORKER_DIGEST}" >/dev/null 2>&1; then
        echo "ERROR: Failed to pull ${WORKER_DIGEST}" >&2
        set_tx_state "ABORTED" "IMAGE_PULL_FAILED"
        exit 1
    fi

    # Version consistency & Atomic Installation of Host Crash Reconciler (/data/open-automate/bin/crash_reconcile.sh)
    if [ ! -f "${STAGING_DIR}/crash_reconcile.sh" ]; then
        echo "ERROR: Staged crash_reconcile.sh missing from bundle!" >&2
        set_tx_state "ABORTED" "RECONCILER_MISSING_IN_BUNDLE"
        exit 1
    fi

    if ! python3 -c '
import os, sys, re, hashlib
staging_dir = sys.argv[1]
expected_ver = sys.argv[2]

for fname in ("orchestrate_deploy.sh", "crash_reconcile.sh", "verify_gates.py"):
    p = os.path.join(staging_dir, fname)
    txt = open(p, "r", encoding="utf-8").read()
    m = re.search(r"PHASE10_CONTRACT_VERSION\s*=\s*[\"\x27]([^\"\x27]+)[\"\x27]", txt)
    if not m or m.group(1) != expected_ver:
        print(f"ERROR: Version consistency check failed for {fname}!", file=sys.stderr)
        sys.exit(1)

reconciler = os.path.join(staging_dir, "crash_reconcile.sh")
h = hashlib.sha256(open(reconciler, "rb").read()).hexdigest()
csum_file = os.path.join(staging_dir, "checksums.sha256")
found = None
for line in open(csum_file, "r", encoding="utf-8"):
    parts = line.strip().split(None, 1)
    if len(parts) == 2:
        rp = parts[1].strip()
        if rp.startswith("./"):
            rp = rp[2:]
        if rp == "crash_reconcile.sh":
            found = parts[0]
            break
if found != h:
    print(f"ERROR: crash_reconcile.sh checksum mismatch before install!", file=sys.stderr)
    sys.exit(1)
' "${STAGING_DIR}" "${PHASE10_CONTRACT_VERSION}"; then
        set_tx_state "ABORTED" "RECONCILER_VERSION_OR_CHECKSUM_FAILED"
        exit 1
    fi

    echo "Installing verified crash_reconcile.sh atomically to ${BIN_RECONCILER_PATH}..."
    if ! atomic_durable_copy_file "${STAGING_DIR}/crash_reconcile.sh" "${BIN_RECONCILER_PATH}" "0750"; then
        echo "ERROR: Atomic installation of ${BIN_RECONCILER_PATH} failed!" >&2
        set_tx_state "ABORTED" "RECONCILER_INSTALL_FAILED"
        exit 1
    fi

    # Verify installed reconciler checksum matches staged copy
    if ! python3 -c '
import sys, hashlib
a = hashlib.sha256(open(sys.argv[1], "rb").read()).hexdigest()
b = hashlib.sha256(open(sys.argv[2], "rb").read()).hexdigest()
sys.exit(0 if a == b else 1)
' "${STAGING_DIR}/crash_reconcile.sh" "${BIN_RECONCILER_PATH}"; then
        echo "ERROR: Installed crash reconciler checksum verification failed!" >&2
        set_tx_state "ABORTED" "RECONCILER_POST_INSTALL_CHECKSUM_FAILED"
        exit 1
    fi

    # Prepare release directories & pre-activation Nginx dry-run (still safe to ABORT before switching symlinks!)
    local RELEASE_DIR="${DEPLOY_BASE_PATH}/releases/${RELEASE_ID}"
    local FRONTEND_RELEASE_DIR="${DEPLOY_BASE_PATH}/frontend/releases/${RELEASE_ID}"
    local NGINX_RELEASE_DIR="${DEPLOY_BASE_PATH}/nginx/conf.d/releases/${RELEASE_ID}"

    mkdir -p "${RELEASE_DIR}" "${FRONTEND_RELEASE_DIR}" "${NGINX_RELEASE_DIR}"
    cp "${COMPOSE_SRC}" "${RELEASE_DIR}/docker-compose.release.yml"
    cp "${STAGING_DIR}/verify_gates.py" "${RELEASE_DIR}/"
    cp "${STAGING_DIR}/crash_reconcile.sh" "${RELEASE_DIR}/"
    cp "${STAGING_DIR}/checksums.sha256" "${RELEASE_DIR}/"
    cp "${STAGING_DIR}/build.digests" "${RELEASE_DIR}/"
    cp "${STAGING_DIR}/release-manifest.json" "${RELEASE_DIR}/"
    chmod 0750 "${RELEASE_DIR}/verify_gates.py" "${RELEASE_DIR}/crash_reconcile.sh"

    cp -RP "${STAGING_DIR}/frontend/." "${FRONTEND_RELEASE_DIR}/"
    cp -RP "${STAGING_DIR}/nginx/conf.d/." "${NGINX_RELEASE_DIR}/"

    if [ "${IS_BOOTSTRAP}" != "true" ] && [ -n "$(docker compose -p openautomate ps -q openautomate-nginx 2>/dev/null || true)" ]; then
        echo "Running pre-activation Nginx dry-run inside openautomate-nginx before mutating live symlinks..."
        if ! docker compose -p openautomate exec -T openautomate-nginx sh -c "printf 'events{}\nhttp{include /etc/nginx/mime.types; include /etc/nginx/conf.d/releases/${RELEASE_ID}/*.conf;}\n' > /tmp/preact-${RELEASE_ID}.conf && nginx -t -c /tmp/preact-${RELEASE_ID}.conf && rm -f /tmp/preact-${RELEASE_ID}.conf" >/dev/null 2>&1; then
            echo "ERROR: Pre-activation Nginx configuration test failed! Refusing to activate invalid configuration." >&2
            set_tx_state "ABORTED" "NGINX_PREACTIVATION_TEST_FAILED"
            exit 1
        fi
    fi

    # 4. ACTIVATING Phase (Point after which any failure must execute_rollback!)
    IN_CRITICAL_SECTION=true
    if ! set_tx_state "ACTIVATING"; then
        execute_rollback "TX_STATE_WRITE_FAILED_ACTIVATING"
    fi

    echo "Switching Nginx configuration symlinks to releases/${RELEASE_ID}..."
    for existing_entry in "${DEPLOY_BASE_PATH}/nginx/conf.d"/*.conf; do
        [ -e "${existing_entry}" ] || [ -L "${existing_entry}" ] || continue
        local eb
        eb=$(basename "${existing_entry}")
        if [ ! -f "${NGINX_RELEASE_DIR}/${eb}" ]; then
            if ! rm -f "${existing_entry}"; then
                execute_rollback "NGINX_STALE_CONF_REMOVE_FAILED"
            fi
        fi
    done

    for conf_path in "${NGINX_RELEASE_DIR}"/*.conf; do
        [ -f "${conf_path}" ] || continue
        local conf_name
        conf_name=$(basename "${conf_path}")
        if ! atomic_symlink_replace "releases/${RELEASE_ID}/${conf_name}" "${DEPLOY_BASE_PATH}/nginx/conf.d/${conf_name}"; then
            execute_rollback "NGINX_SYMLINK_ACTIVATION_FAILED"
        fi
    done

    echo "Recreating application containers with release ${RELEASE_ID}..."
    if ! docker compose -p openautomate -f "${RELEASE_DIR}/docker-compose.release.yml" up -d --no-deps \
        openautomate-control-plane openautomate-worker-1 openautomate-worker-2 openautomate-worker-3 openautomate-nginx; then
        execute_rollback "CONTAINER_REPLACEMENT_FAILED"
    fi

    # 5. ACTIVE Phase
    if ! set_tx_state "ACTIVE"; then
        execute_rollback "TX_STATE_WRITE_FAILED_ACTIVE"
    fi

    echo "Switching frontend symlink to releases/${RELEASE_ID}..."
    if ! atomic_symlink_replace "releases/${RELEASE_ID}" "${DEPLOY_BASE_PATH}/frontend/current"; then
        execute_rollback "FRONTEND_SYMLINK_ACTIVATION_FAILED"
    fi

    echo "Testing and reloading Nginx ingress..."
    if ! docker compose -p openautomate exec -T openautomate-nginx nginx -t; then
        execute_rollback "NGINX_CONFIG_TEST_FAILED"
    fi
    if ! docker compose -p openautomate exec -T openautomate-nginx nginx -s reload; then
        execute_rollback "NGINX_RELOAD_FAILED"
    fi

    # 6. VERIFYING Phase (Telemetry & Acceptance Gates)
    if ! set_tx_state "VERIFYING"; then
        execute_rollback "TX_STATE_WRITE_FAILED_VERIFYING"
    fi

    local VERIFY_SCRIPT="${RELEASE_DIR}/verify_gates.py"
    local VERIFY_ARGS=(
        "--release-id" "${RELEASE_ID}"
        "--start-epoch" "${DEPLOY_START_EPOCH}"
        "--window-seconds" "900"
        "--target-host" "${TARGET_HOST}"
        "--ca-cert" "${CA_CERT}"
        "--devadmin-token-file" "${DEVADMIN_TOKEN_FILE}"
    )

    if [ -n "${PROM_URL:-}" ]; then VERIFY_ARGS+=("--prom-url" "${PROM_URL}"); fi
    if [ -n "${LOKI_URL:-}" ]; then VERIFY_ARGS+=("--loki-url" "${LOKI_URL}"); fi
    if [ -n "${TEMPO_URL:-}" ]; then VERIFY_ARGS+=("--tempo-url" "${TEMPO_URL}"); fi
    if [ -n "${CONTROL_PLANE_OVERRIDE_URL:-}" ]; then VERIFY_ARGS+=("--control-plane-url" "${CONTROL_PLANE_OVERRIDE_URL}"); fi
    if [ -n "${WORKERS_OVERRIDE_URL:-}" ]; then VERIFY_ARGS+=("--workers-url" "${WORKERS_OVERRIDE_URL}"); fi

    echo "Invoking Acceptance Verification Engine with canonical CLI contract..."
    set +e
    python3 "${VERIFY_SCRIPT}" "${VERIFY_ARGS[@]}"
    local GATE_EXIT=$?
    set -e

    if [ $GATE_EXIT -ne 0 ]; then
        execute_rollback "ACCEPTANCE_GATE_FAILED_EXIT_${GATE_EXIT}"
    fi

    # 7. Release Commit Boundary (Stage 7)
    echo "Acceptance verified across all gates. Committing release ${RELEASE_ID}..."

    local prev_sha=""
    if [ "${IS_BOOTSTRAP}" != "true" ] && [ -f "${CURRENT_RELEASE_FILE}" ]; then
        # Step 7a: Preserve exact bytes in current_release.json.prev strictly at commit boundary
        if ! atomic_durable_copy_file "${CURRENT_RELEASE_FILE}" "${PREV_RELEASE_FILE}" "0640"; then
            fail_rollback "RECOVERY_REQUIRED" "STAGE7_PREV_WRITE_FAILED"
        fi
        prev_sha=$(python3 -c 'import sys, hashlib; print(hashlib.sha256(open(sys.argv[1], "rb").read()).hexdigest())' "${PREV_RELEASE_FILE}") || fail_rollback "RECOVERY_REQUIRED" "STAGE7_PREV_HASH_FAILED"
    else
        # Bootstrap sentinel
        if ! atomic_durable_write "${PREV_RELEASE_FILE}" '{"status":"BOOTSTRAP_INITIAL"}'; then
            fail_rollback "RECOVERY_REQUIRED" "STAGE7_BOOTSTRAP_PREV_WRITE_FAILED"
        fi
    fi

    # Step 7b: Atomically replace current_release.json with Stage 7 commit boundary metadata
    local COMMIT_TS
    COMMIT_TS=$(date -u +"%Y-%m-%dT%H:%M:%SZ")
    local NEW_MANIFEST
    NEW_MANIFEST=$(python3 -c '
import json, sys
doc = {
    "releaseId": sys.argv[1],
    "gitShortCommit": sys.argv[2],
    "committedAt": sys.argv[3],
    "status": "COMMITTED",
    "images": {
        "controlPlane": sys.argv[4],
        "worker": sys.argv[5],
    },
    "commitBoundary": {
        "txId": sys.argv[6],
        "stage": "STAGE_7_COMMIT",
        "committedAt": sys.argv[3],
    }
}
if sys.argv[7]:
    doc["previousReleaseId"] = sys.argv[7]
if sys.argv[8]:
    doc["previousManifestSha256"] = sys.argv[8]
print(json.dumps(doc, indent=2))
' "${RELEASE_ID}" "${IMAGE_TAG:-${RELEASE_ID}}" "${COMMIT_TS}" "${CP_DIGEST}" "${WORKER_DIGEST}" "${TX_ID}" "${PREV_RELEASE_ID:-}" "${prev_sha}")

    if ! atomic_durable_write "${CURRENT_RELEASE_FILE}" "${NEW_MANIFEST}"; then
        fail_rollback "RECOVERY_REQUIRED" "STAGE7_CURRENT_RELEASE_COMMIT_FAILED"
    fi

    # Step 7c: Update transaction state to COMMITTED
    if ! set_tx_state "COMMITTED"; then
        fail_rollback "RECOVERY_REQUIRED" "STAGE7_TX_COMMIT_WRITE_FAILED"
    fi

    IN_CRITICAL_SECTION=false
    rm -f "${PREV_SNAPSHOT_FILE}" 2>/dev/null || true

    if [[ "${STAGING_DIR}" == "${DEPLOY_BASE_PATH}/staging/"* ]] && [ -d "${STAGING_DIR}" ]; then
        rm -rf "${STAGING_DIR}"
    fi

    cleanup_ephemeral_token
    echo "=== Release ${RELEASE_ID} COMMITTED to production successfully ==="
    exit 0
}

if [[ "${BASH_SOURCE[0]}" == "${0}" ]]; then
    run_deployment "$@"
fi
