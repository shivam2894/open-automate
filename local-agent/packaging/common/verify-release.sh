#!/usr/bin/env bash
set -euo pipefail

# Release Gate Validator for OpenAutomate Local Agent distribution artifacts.
# Ensures manifest integrity, SHA-256 checksums, file presence, and signing policy
# before any release promotion or publishing.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LOCAL_AGENT_DIR="$(cd "${SCRIPT_DIR}/../.." && pwd)"
DIST_DIR="${1:-${LOCAL_AGENT_DIR}/dist}"
MANIFEST_PATH="${DIST_DIR}/manifest.json"

if [[ ! -f "${MANIFEST_PATH}" ]]; then
  echo "FAIL: Release manifest not found at ${MANIFEST_PATH}" >&2
  exit 1
fi

python3 - "${DIST_DIR}" "${MANIFEST_PATH}" <<'PY'
import hashlib
import json
import os
import sys

dist_dir, manifest_path = sys.argv[1], sys.argv[2]

with open(manifest_path, "r", encoding="utf-8") as fh:
    manifest = json.load(fh)

channel = manifest.get("releaseChannel", "DEVELOPMENT")
artifacts = manifest.get("artifacts", [])
if not isinstance(artifacts, list) or len(artifacts) == 0:
    print("FAIL: Manifest contains zero artifacts.", file=sys.stderr)
    sys.exit(1)

for art in artifacts:
    fname = art.get("filename", "")
    if not fname or "/" in fname or "\\" in fname or ".." in fname:
        print(f"FAIL: Invalid artifact filename in manifest: {fname!r}", file=sys.stderr)
        sys.exit(1)
    fpath = os.path.join(dist_dir, fname)
    if not os.path.isfile(fpath):
        print(f"FAIL: Missing artifact referenced by manifest: {fpath}", file=sys.stderr)
        sys.exit(1)
    actual_size = os.path.getsize(fpath)
    if actual_size != art.get("sizeBytes"):
        print(f"FAIL: Size mismatch for {fname}: manifest={art.get('sizeBytes')} actual={actual_size}", file=sys.stderr)
        sys.exit(1)
    h = hashlib.sha256()
    with open(fpath, "rb") as af:
        for chunk in iter(lambda: af.read(1024 * 1024), b""):
            h.update(chunk)
    actual_sha = h.hexdigest()
    if actual_sha != art.get("sha256"):
        print(f"FAIL: SHA-256 mismatch for {fname}: manifest={art.get('sha256')} actual={actual_sha}", file=sys.stderr)
        sys.exit(1)

    sha_file = fpath + ".sha256"
    if not os.path.isfile(sha_file):
        print(f"FAIL: Missing .sha256 sidecar file for {fname}", file=sys.stderr)
        sys.exit(1)

    status = art.get("signingStatus", "UNSIGNED_DEV_BUILD")
    if status == "SIGNING_FAILED":
        print(f"FAIL: Artifact {fname} has signingStatus=SIGNING_FAILED", file=sys.stderr)
        sys.exit(1)
    if channel == "STABLE":
        if not art.get("signed") or not art.get("signatureVerified") or status != "SIGNED_RELEASE":
            print(
                f"FAIL: STABLE release gate blocked unsigned/unverified artifact {fname} "
                f"(signed={art.get('signed')}, verified={art.get('signatureVerified')}, status={status})",
                file=sys.stderr,
            )
            sys.exit(1)

print(
    f"PASS: Verified {len(artifacts)} artifact(s) in {manifest_path} "
    f"(version={manifest.get('agentVersion')}, channel={channel})."
)
PY
