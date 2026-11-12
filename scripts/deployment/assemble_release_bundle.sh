#!/usr/bin/env bash
# ==============================================================================
# OpenAutomate — Phase 10: Release Staging Bundle Assembly Utility
# Governed by: migration/PHASE-10-JENKINS-CICD-INTEGRATION.md (Revision 10F)
# Assembles and verifies immutable release bundle in target/staging_bundle
# ==============================================================================
set -eo pipefail

PHASE10_CONTRACT_VERSION="10F.2"
RELEASE_ID="${1:-}"
IMAGE_TAG="${2:-}"

if [ -z "${RELEASE_ID}" ] || [ -z "${IMAGE_TAG}" ]; then
    echo "Usage: $0 <RELEASE_ID> <IMAGE_TAG>" >&2
    exit 40
fi

# 0. Strict Release ID format validation
if [[ ! "${RELEASE_ID}" =~ ^release-[0-9]{8}-[a-zA-Z0-9]+-b[0-9]+$ ]]; then
    echo "ERROR: Invalid RELEASE_ID format '${RELEASE_ID}'. Expected 'release-YYYYMMDD-<sha>-b<num>'." >&2
    exit 40
fi

echo "=== Assembling Release Bundle for ${RELEASE_ID} (Contract: ${PHASE10_CONTRACT_VERSION}) ==="

verify_bundle_symlink_containment() {
    local target_bundle="$1"
    python3 -c '
import os, sys

bundle_root = os.path.realpath(sys.argv[1])
for root, dirs, files in os.walk(bundle_root):
    for name in dirs + files:
        full_path = os.path.join(root, name)
        if os.path.islink(full_path):
            if not os.path.exists(full_path):
                print(f"ERROR: Broken symlink detected in staging bundle: {full_path} -> {os.readlink(full_path)}", file=sys.stderr)
                sys.exit(1)
            resolved = os.path.realpath(full_path)
            try:
                common = os.path.commonpath([bundle_root, resolved])
            except ValueError:
                common = ""
            if common != bundle_root:
                print(f"ERROR: Escaping symlink detected: {full_path} resolves to {resolved} (outside {bundle_root})!", file=sys.stderr)
                sys.exit(1)
            if resolved == bundle_root:
                print(f"ERROR: Self-referential symlink pointing to bundle root: {full_path}", file=sys.stderr)
                sys.exit(1)
' "${target_bundle}"
}

BUNDLE_DIR="target/staging_bundle"
rm -rf "${BUNDLE_DIR}"
mkdir -p "${BUNDLE_DIR}/nginx/conf.d" "${BUNDLE_DIR}/frontend"

# 1. Require genuine Frontend static build output (copy all files including hidden files)
if [ ! -d "frontend/dist" ] || [ -z "$(ls -A frontend/dist 2>/dev/null)" ]; then
    echo "ERROR: frontend/dist is missing or empty! Production frontend build is required." >&2
    exit 1
fi
if [ ! -s "frontend/dist/index.html" ]; then
    echo "ERROR: frontend/dist/index.html is missing or empty!" >&2
    exit 1
fi
cp -RP frontend/dist/. "${BUNDLE_DIR}/frontend/"

# Verify complete frontend asset inventory parity & regular-file byte integrity
python3 -c '
import os, sys, hashlib

src_root = os.path.abspath("frontend/dist")
dst_root = os.path.abspath(os.path.join(sys.argv[1], "frontend"))

def walk_rel(root):
    entries = {}
    for cur, dirs, files in os.walk(root):
        for d in dirs:
            p = os.path.join(cur, d)
            rel = os.path.relpath(p, root)
            entries[rel] = ("link" if os.path.islink(p) else "dir", None)
        for f in files:
            p = os.path.join(cur, f)
            rel = os.path.relpath(p, root)
            if os.path.islink(p):
                entries[rel] = ("link", os.readlink(p))
            else:
                h = hashlib.sha256()
                with open(p, "rb") as fp:
                    while chunk := fp.read(65536):
                        h.update(chunk)
                entries[rel] = ("file", h.hexdigest())
    return entries

src_map = walk_rel(src_root)
dst_map = walk_rel(dst_root)
if src_map != dst_map:
    missing = set(src_map) - set(dst_map)
    extra = set(dst_map) - set(src_map)
    print(f"ERROR: Frontend asset inventory parity check failed (missing={missing}, extra={extra})", file=sys.stderr)
    sys.exit(1)
if "index.html" not in dst_map or dst_map["index.html"][0] != "file":
    print("ERROR: Frontend bundle missing regular index.html entrypoint!", file=sys.stderr)
    sys.exit(1)
print(f"Frontend asset inventory verified ({len(dst_map)} entries).")
' "${BUNDLE_DIR}"

# 2. Package and validate approved canonical Nginx configuration
NGINX_SRC_DIR="docker/nginx/conf.d"
if [ ! -d "${NGINX_SRC_DIR}" ] || [ ! -f "${NGINX_SRC_DIR}/default.conf" ]; then
    echo "ERROR: Approved canonical Nginx configuration '${NGINX_SRC_DIR}/default.conf' is missing!" >&2
    exit 1
fi
if [ ! -s "${NGINX_SRC_DIR}/default.conf" ]; then
    echo "ERROR: Nginx configuration '${NGINX_SRC_DIR}/default.conf' is empty!" >&2
    exit 1
fi

cp -RP "${NGINX_SRC_DIR}"/. "${BUNDLE_DIR}/nginx/conf.d/"

# Validate symlink containment for frontend and nginx trees before parsing .conf files
verify_bundle_symlink_containment "${BUNDLE_DIR}"

# Validate Phase 09 Section 9.1 routes, security headers, TLS directives, and balanced syntax
python3 -c '
import os, sys, json

conf_dir = os.path.join(sys.argv[1], "nginx", "conf.d")
default_conf = os.path.join(conf_dir, "default.conf")
if not os.path.isfile(default_conf) or os.path.getsize(default_conf) == 0:
    print("ERROR: Staged default.conf missing or empty!", file=sys.stderr)
    sys.exit(1)

with open(default_conf, "r", encoding="utf-8") as f:
    content = f.read()

required_tokens = [
    "server_name egov-oam.pune.cdac.in;",
    "ssl_certificate /etc/nginx/certs/server.crt;",
    "ssl_certificate_key /etc/nginx/certs/server.key;",
    "root /var/www/frontend/current;",
    "location / {",
    "location /admin {",
    "try_files $uri $uri/ /index.html;",
    "location = /api/v1/incidents/webhook",
    "return 403;",
    "location /api/",
    "location /actuator/",
    "location /grafana/",
    "auth_request /api/v1/auth/verify-dev-admin;",
    "location = /api/v1/auth/verify-dev-admin",
    "internal;",
    "X-Content-Type-Options",
    "X-Frame-Options",
    "Strict-Transport-Security",
    "Referrer-Policy",
]
for tok in required_tokens:
    if tok not in content:
        print(f"ERROR: Staged default.conf missing mandatory Phase 09 token/security header: {tok!r}", file=sys.stderr)
        sys.exit(1)

# Lexical brace balance check across all .conf files
conf_names = sorted(f for f in os.listdir(conf_dir) if f.endswith(".conf"))
if "default.conf" not in conf_names:
    print("ERROR: default.conf absent from Nginx config inventory!", file=sys.stderr)
    sys.exit(1)

for cname in conf_names:
    cpath = os.path.join(conf_dir, cname)
    if os.path.getsize(cpath) == 0:
        print(f"ERROR: Empty Nginx config file: {cname}", file=sys.stderr)
        sys.exit(1)
    with open(cpath, "r", encoding="utf-8") as cf:
        txt = cf.read()
    depth = 0
    for ch in txt:
        if ch == "{":
            depth += 1
        elif ch == "}":
            depth -= 1
            if depth < 0:
                print(f"ERROR: Unbalanced closing brace in Nginx config {cname}", file=sys.stderr)
                sys.exit(1)
    if depth != 0:
        print(f"ERROR: Unclosed brace in Nginx config {cname}", file=sys.stderr)
        sys.exit(1)
print(f"Nginx configuration validated ({len(conf_names)} files: {conf_names}).")
' "${BUNDLE_DIR}"

# 3. Require build.digests and strictly parse immutable digests
if [ ! -f "build.digests" ]; then
    echo "ERROR: build.digests is required for production release assembly." >&2
    exit 1
fi
cp build.digests "${BUNDLE_DIR}/build.digests"

DIGEST_PARSE=$(python3 -c '
import os, sys, re, json

digest_file = sys.argv[1]
cli_release = sys.argv[2]
cli_tag = sys.argv[3]

allowed_keys = {"CP_DIGEST", "WORKER_DIGEST", "RELEASE_ID", "IMAGE_TAG"}
seen = {}

with open(digest_file, "r", encoding="utf-8") as f:
    lines = f.read().splitlines()

if not lines:
    print("ERROR: build.digests is empty!", file=sys.stderr)
    sys.exit(1)

for idx, raw_line in enumerate(lines, start=1):
    if not raw_line.strip():
        continue
    if "=" not in raw_line:
        print(f"ERROR: Malformed line {idx} in build.digests (missing =): {raw_line!r}", file=sys.stderr)
        sys.exit(1)
    key, val = raw_line.split("=", 1)
    if key != key.strip() or not re.fullmatch(r"[A-Z0-9_]+", key):
        print(f"ERROR: Malformed key on line {idx} of build.digests: {key!r}", file=sys.stderr)
        sys.exit(1)
    if key not in allowed_keys:
        print(f"ERROR: Unknown key on line {idx} of build.digests: {key!r}", file=sys.stderr)
        sys.exit(1)
    if key in seen:
        print(f"ERROR: Duplicate key in build.digests: {key!r}", file=sys.stderr)
        sys.exit(1)
    val_clean = val.strip()
    if not val_clean or val_clean != val or chr(34) in val_clean or chr(39) in val_clean or " " in val_clean:
        print(f"ERROR: Invalid or whitespace/quoted value for {key} on line {idx}: {val!r}", file=sys.stderr)
        sys.exit(1)
    seen[key] = val_clean

for req in ("CP_DIGEST", "WORKER_DIGEST"):
    if req not in seen:
        print(f"ERROR: Missing mandatory digest key {req} in build.digests!", file=sys.stderr)
        sys.exit(1)

rel_in_file = seen.get("RELEASE_ID")
if rel_in_file is not None and rel_in_file != cli_release:
    print(f"ERROR: build.digests RELEASE_ID ({rel_in_file}) != CLI RELEASE_ID ({cli_release})!", file=sys.stderr)
    sys.exit(1)
tag_in_file = seen.get("IMAGE_TAG")
if tag_in_file is not None and tag_in_file != cli_tag:
    print(f"ERROR: build.digests IMAGE_TAG ({tag_in_file}) != CLI IMAGE_TAG ({cli_tag})!", file=sys.stderr)
    sys.exit(1)

digest_re = re.compile(r"^([a-zA-Z0-9._-]+(?::[0-9]+)?/)?[a-z0-9._/-]+@sha256:[a-f0-9]{64}$")
cp_d = seen["CP_DIGEST"]
wk_d = seen["WORKER_DIGEST"]

if not digest_re.fullmatch(cp_d):
    print(f"ERROR: Control Plane image reference {cp_d!r} is not an immutable @sha256 digest!", file=sys.stderr)
    sys.exit(1)
if not digest_re.fullmatch(wk_d):
    print(f"ERROR: Worker image reference {wk_d!r} is not an immutable @sha256 digest!", file=sys.stderr)
    sys.exit(1)

cp_repo = cp_d.split("@", 1)[0]
wk_repo = wk_d.split("@", 1)[0]
if not cp_repo.endswith("control-plane"):
    print(f"ERROR: CP_DIGEST repository does not correspond to control-plane service: {cp_d!r}", file=sys.stderr)
    sys.exit(1)
if not wk_repo.endswith("worker"):
    print(f"ERROR: WORKER_DIGEST repository does not correspond to worker service: {wk_d!r}", file=sys.stderr)
    sys.exit(1)
if cp_d == wk_d:
    print("ERROR: CP_DIGEST and WORKER_DIGEST cannot be identical!", file=sys.stderr)
    sys.exit(1)

print(json.dumps({"cp": cp_d, "worker": wk_d}))
' "build.digests" "${RELEASE_ID}" "${IMAGE_TAG}")

CP_DIGEST=$(python3 -c 'import json,sys; print(json.loads(sys.argv[1])["cp"])' "${DIGEST_PARSE}")
WORKER_DIGEST=$(python3 -c 'import json,sys; print(json.loads(sys.argv[1])["worker"])' "${DIGEST_PARSE}")

# 4. Strict Compose service-to-image transformation & verification
COMPOSE_SRC=""
for candidate in "docker/docker-compose.yml" "docker-compose.release.yml" "docker-compose.prod.yml" "docker-compose.yml"; do
    if [ -f "${candidate}" ]; then
        COMPOSE_SRC="${candidate}"
        break
    fi
done
if [ -z "${COMPOSE_SRC}" ]; then
    echo "ERROR: No base docker compose file found!" >&2
    exit 1
fi

python3 -c '
import os, sys, re

src_path = sys.argv[1]
dst_path = sys.argv[2]
cp_digest = sys.argv[3]
worker_digest = sys.argv[4]

required_services = {
    "openautomate-control-plane": cp_digest,
    "openautomate-worker-1": worker_digest,
    "openautomate-worker-2": worker_digest,
    "openautomate-worker-3": worker_digest,
}

with open(src_path, "r", encoding="utf-8") as f:
    lines = f.read().splitlines(keepends=True)

in_services = False
services_indent = None
current_service = None
service_indent = None
found_services = {}
build_directives = []
out_lines = []

for line in lines:
    stripped = line.strip()
    indent = len(line) - len(line.lstrip(" "))

    if stripped and not stripped.startswith("#"):
        if indent == 0:
            if stripped == "services:":
                in_services = True
                services_indent = 0
                current_service = None
                service_indent = None
            else:
                in_services = False
                current_service = None
        elif in_services:
            if current_service is None or indent <= service_indent:
                if stripped.endswith(":") and not stripped.startswith("-"):
                    current_service = stripped[:-1].strip()
                    service_indent = indent
                    found_services.setdefault(current_service, None)
            elif current_service is not None and indent > service_indent:
                if stripped == "build:" or stripped.startswith("build:"):
                    if current_service in required_services or current_service == "openautomate-nginx":
                        build_directives.append(current_service)
                m = re.match(r"^image:\s*(.+)$", stripped)
                if m:
                    img_val = m.group(1).strip().strip("\"\x27")
                    if current_service in required_services:
                        target_digest = required_services[current_service]
                        # Ensure template image originally references expected image family (never silent swap)
                        if current_service == "openautomate-control-plane" and "control-plane" not in img_val:
                            print(f"ERROR: Service {current_service} base image mismatch: {img_val}", file=sys.stderr)
                            sys.exit(1)
                        if current_service.startswith("openautomate-worker-") and "worker" not in img_val:
                            print(f"ERROR: Service {current_service} base image mismatch: {img_val}", file=sys.stderr)
                            sys.exit(1)
                        line = (" " * indent) + f"image: {target_digest}\n"
                        found_services[current_service] = target_digest
                    else:
                        found_services[current_service] = img_val
    out_lines.append(line)

if build_directives:
    print(f"ERROR: Release compose forbids runtime build: directives on services {build_directives}!", file=sys.stderr)
    sys.exit(1)

if "openautomate-nginx" not in found_services:
    print(f"ERROR: Base compose file {src_path} does not define Phase 09 service openautomate-nginx!", file=sys.stderr)
    sys.exit(1)

missing = [svc for svc in required_services if svc not in found_services]
if missing:
    print(f"ERROR: Base compose file {src_path} missing required Phase 09 services: {missing}", file=sys.stderr)
    sys.exit(1)

with open(dst_path, "w", encoding="utf-8") as f:
    f.writelines(out_lines)

# Re-parse written compose output independently to verify exact service-to-image mapping
with open(dst_path, "r", encoding="utf-8") as f:
    verify_lines = f.read().splitlines()

in_s = False
cur_s = None
s_ind = None
verified = {}
for line in verify_lines:
    st = line.strip()
    if not st or st.startswith("#"):
        continue
    ind = len(line) - len(line.lstrip(" "))
    if ind == 0:
        in_s = (st == "services:")
        cur_s = None
        continue
    if in_s:
        if cur_s is None or ind <= s_ind:
            if st.endswith(":") and not st.startswith("-"):
                cur_s = st[:-1].strip()
                s_ind = ind
                verified.setdefault(cur_s, None)
        elif cur_s is not None and ind > s_ind:
            m = re.match(r"^image:\s*(.+)$", st)
            if m:
                verified[cur_s] = m.group(1).strip()

for svc, expected in required_services.items():
    actual = verified.get(svc)
    if actual != expected:
        print(f"ERROR: Compose service {svc} image mismatch! Expected {expected}, got {actual}", file=sys.stderr)
        sys.exit(1)

nginx_img = verified.get("openautomate-nginx") or ""
if not nginx_img or nginx_img.endswith(":latest"):
    print(f"ERROR: openautomate-nginx image must be pinned (not mutable/latest): {nginx_img!r}", file=sys.stderr)
    sys.exit(1)

print("Verified exact Phase 09 Compose service-to-digest mapping for Control Plane, 3 Workers, and Nginx.")
' "${COMPOSE_SRC}" "${BUNDLE_DIR}/docker-compose.release.yml" "${CP_DIGEST}" "${WORKER_DIGEST}"

# 5. Include required acceptance, deployment, and reconciliation utilities & validate version consistency
for util in orchestrate_deploy.sh verify_gates.py crash_reconcile.sh; do
    if [ ! -f "scripts/deployment/${util}" ]; then
        echo "ERROR: Missing deployment utility 'scripts/deployment/${util}'!" >&2
        exit 1
    fi
    cp "scripts/deployment/${util}" "${BUNDLE_DIR}/${util}"
    chmod 0750 "${BUNDLE_DIR}/${util}"
    if [ ! -x "${BUNDLE_DIR}/${util}" ]; then
        echo "ERROR: Packaged utility '${BUNDLE_DIR}/${util}' is not executable!" >&2
        exit 1
    fi
done

python3 -c '
import os, sys, re

bundle_dir = sys.argv[1]
expected_ver = sys.argv[2]

for fname in ("orchestrate_deploy.sh", "crash_reconcile.sh", "verify_gates.py"):
    fpath = os.path.join(bundle_dir, fname)
    with open(fpath, "r", encoding="utf-8") as f:
        text = f.read()
    m = re.search(r"PHASE10_CONTRACT_VERSION\s*=\s*[\"\x27]([^\"\x27]+)[\"\x27]", text)
    if not m or m.group(1) != expected_ver:
        found = m.group(1) if m else "MISSING"
        print(f"ERROR: Contract version mismatch in {fname}: expected {expected_ver}, found {found}", file=sys.stderr)
        sys.exit(1)
print(f"Verified contract version {expected_ver} across all bundled utilities.")
' "${BUNDLE_DIR}" "${PHASE10_CONTRACT_VERSION}"

# 6. Validate canonical path containment across ENTIRE staging bundle (Nginx, Frontend, Scripts)
verify_bundle_symlink_containment "${BUNDLE_DIR}"
echo "Canonical symlink containment verified across entire staging bundle."

# 7. Generate authoritative release manifest
python3 -c '
import os, sys, json, datetime

bundle_dir = sys.argv[1]
release_id = sys.argv[2]
image_tag = sys.argv[3]
cp_digest = sys.argv[4]
worker_digest = sys.argv[5]
contract_ver = sys.argv[6]

conf_dir = os.path.join(bundle_dir, "nginx", "conf.d")
nginx_configs = sorted(f for f in os.listdir(conf_dir) if f.endswith(".conf"))
fe_count = sum(len(files) for _, _, files in os.walk(os.path.join(bundle_dir, "frontend")))

manifest = {
    "releaseId": release_id,
    "gitCommit": os.environ.get("GIT_COMMIT", "unknown"),
    "gitShortCommit": image_tag,
    "buildNumber": int(os.environ.get("BUILD_NUMBER", "0") or 0),
    "deployedAt": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
    "deployerUser": os.environ.get("DEPLOY_USER", "deployer"),
    "contractVersion": contract_ver,
    "status": "STAGED",
    "images": {
        "controlPlane": cp_digest,
        "worker": worker_digest
    },
    "nginxConfigs": nginx_configs,
    "frontendFileCount": fe_count
}

with open(os.path.join(bundle_dir, "release-manifest.json"), "w", encoding="utf-8") as f:
    json.dump(manifest, f, indent=2)
    f.write("\n")
' "${BUNDLE_DIR}" "${RELEASE_ID}" "${IMAGE_TAG}" "${CP_DIGEST}" "${WORKER_DIGEST}" "${PHASE10_CONTRACT_VERSION}"

# 8. Generate and self-verify cryptographic checksum manifest (SHA-256)
(
    cd "${BUNDLE_DIR}"
    find . \( -type f -o -type l \) ! -name "checksums.sha256" | while IFS= read -r p; do
        if [ -f "${p}" ] && [ ! -L "${p}" ]; then
            sha256sum "${p}"
        fi
    done | LC_ALL=C sort -k 2 > checksums.sha256

    if ! sha256sum -c checksums.sha256 >/dev/null; then
        echo "ERROR: Generated bundle self-checksum verification failed!" >&2
        exit 1
    fi

    python3 -c '
import os, sys
actual_files = set()
for cur, _, files in os.walk("."):
    for fn in files:
        p = os.path.normpath(os.path.join(cur, fn))
        if p == "checksums.sha256":
            continue
        fp = os.path.join(cur, fn)
        if not os.path.islink(fp):
            actual_files.add("./" + p)

listed = set()
with open("checksums.sha256", "r", encoding="utf-8") as f:
    for line in f:
        line = line.rstrip("\n")
        if not line:
            continue
        _, rel = line.split(None, 1)
        listed.add(rel.strip())

if actual_files != listed:
    print(f"ERROR: Checksum coverage mismatch! Missing={actual_files - listed}, Extra={listed - actual_files}", file=sys.stderr)
    sys.exit(1)
print(f"Bundle checksums generated and verified ({len(listed)} regular files).")
'
)

echo "Release bundle assembled and verified successfully in ${BUNDLE_DIR}."
