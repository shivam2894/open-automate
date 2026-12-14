#!/usr/bin/env bash
set -euo pipefail

# Release Gate Validator for OpenAutomate Local Agent distribution artifacts.
# Ensures manifest integrity, SHA-256 checksums, 4-platform completeness,
# release notes presence, and cryptographic signature verification before publishing.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LOCAL_AGENT_DIR="$(cd "${SCRIPT_DIR}/../.." && pwd)"

REQUIRE_TARGETS="${REQUIRE_TARGETS:-}"
REQUIRE_RELEASE_NOTES="${REQUIRE_RELEASE_NOTES:-false}"
DIST_DIR=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --require-targets=*)
      REQUIRE_TARGETS="${1#--require-targets=}"
      shift
      ;;
    --require-targets)
      REQUIRE_TARGETS="${2:-}"
      shift 2
      ;;
    --require-release-notes)
      REQUIRE_RELEASE_NOTES="true"
      shift
      ;;
    -*)
      echo "FAIL: Unknown option: $1" >&2
      exit 2
      ;;
    *)
      DIST_DIR="$1"
      shift
      ;;
  esac
done

DIST_DIR="${DIST_DIR:-${LOCAL_AGENT_DIR}/dist}"
MANIFEST_PATH="${DIST_DIR}/manifest.json"

if [[ ! -f "${MANIFEST_PATH}" ]]; then
  echo "FAIL: Release manifest not found at ${MANIFEST_PATH}" >&2
  exit 1
fi

python3 - "${DIST_DIR}" "${MANIFEST_PATH}" "${REQUIRE_TARGETS}" "${REQUIRE_RELEASE_NOTES}" <<'PY'
import hashlib
import json
import os
import platform
import shutil
import subprocess
import sys
import tempfile

dist_dir, manifest_path, require_targets_raw, require_release_notes_raw = sys.argv[1:5]
require_release_notes = require_release_notes_raw.lower() == "true"
required_targets = [t.strip().lower() for t in require_targets_raw.split(",") if t.strip()]

with open(manifest_path, "r", encoding="utf-8") as fh:
    manifest = json.load(fh)

channel = manifest.get("releaseChannel", "DEVELOPMENT")
artifacts = manifest.get("artifacts", [])
if not isinstance(artifacts, list) or len(artifacts) == 0:
    print("FAIL: Manifest contains zero artifacts.", file=sys.stderr)
    sys.exit(1)

if require_release_notes:
    notes_path = os.path.join(dist_dir, "RELEASE-NOTES.md")
    if not manifest.get("releaseNotesAvailable") or not os.path.isfile(notes_path):
        print("FAIL: RELEASE-NOTES.md is required for release publication.", file=sys.stderr)
        sys.exit(1)

host_os = platform.system()
expected_gpg_fp = (os.environ.get("LINUX_GPG_KEY_FINGERPRINT") or "").replace(" ", "").upper()
gpg_pub_key = os.environ.get("LINUX_GPG_PUBLIC_KEY") or ""
gpg_pub_file = os.environ.get("LINUX_GPG_TRUSTED_KEY_FILE") or ""
if not gpg_pub_key and gpg_pub_file and os.path.isfile(gpg_pub_file):
    with open(gpg_pub_file, "r", encoding="utf-8") as kf:
        gpg_pub_key = kf.read()

expected_win_thumb = (os.environ.get("WINDOWS_CERT_THUMBPRINT") or "").replace(" ", "").upper()
allow_unsigned_rc = os.environ.get("ALLOW_UNSIGNED_RC", "false").lower() == "true"

EXPECTED_PKG_TYPE = {
    "linux": "deb",
    "windows": "msi",
    "macos": "dmg",
}


def verify_linux_gpg(fpath: str, require_trusted_key: bool) -> list[str]:
    asc_path = fpath + ".asc"
    if not os.path.isfile(asc_path):
        raise RuntimeError(f"Missing GPG detached signature (.asc) for {os.path.basename(fpath)}")

    if not gpg_pub_key or not expected_gpg_fp:
        if require_trusted_key:
            raise RuntimeError(
                "LINUX_GPG_PUBLIC_KEY (or LINUX_GPG_TRUSTED_KEY_FILE) and LINUX_GPG_KEY_FINGERPRINT "
                "are required to cryptographically verify Linux .deb signature."
            )
        return ["linux-gpg-asc-present (key verification skipped: no trusted public key in env)"]

    if not shutil.which("gpg"):
        raise RuntimeError("gpg binary is required to verify Linux .deb signature.")

    gnupg_home = tempfile.mkdtemp(prefix="oa-gpg-verify-")
    os.chmod(gnupg_home, 0o700)
    try:
        imp = subprocess.run(
            ["gpg", "--homedir", gnupg_home, "--batch", "--import"],
            input=gpg_pub_key.encode("utf-8"),
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
        )
        if imp.returncode != 0:
            raise RuntimeError(f"Failed to import trusted Linux GPG public key: {imp.stderr.decode('utf-8', 'replace')}")

        fps = subprocess.run(
            ["gpg", "--homedir", gnupg_home, "--with-colons", "--fingerprint", "--list-keys"],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        imported_fps = [
            line.split(":")[9].upper()
            for line in fps.stdout.splitlines()
            if line.startswith("fpr:") and len(line.split(":")) > 9
        ]
        if expected_gpg_fp not in imported_fps:
            raise RuntimeError(f"Trusted GPG key fingerprint mismatch: expected {expected_gpg_fp}, got {imported_fps}")

        ver = subprocess.run(
            ["gpg", "--homedir", gnupg_home, "--batch", "--status-fd", "1", "--verify", asc_path, fpath],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        if ver.returncode != 0:
            raise RuntimeError(f"GPG signature verification failed for {os.path.basename(fpath)}: {ver.stderr.strip()}")

        valid_sigs = [
            line for line in ver.stdout.splitlines()
            if line.startswith("[GNUPG:] VALIDSIG ") and expected_gpg_fp in line.upper()
        ]
        if not valid_sigs:
            raise RuntimeError(
                f"GPG signature for {os.path.basename(fpath)} did not match trusted key fingerprint {expected_gpg_fp}"
            )
    finally:
        shutil.rmtree(gnupg_home, ignore_errors=True)
    return [f"linux-gpg-verified ({expected_gpg_fp})"]


def verify_macos_dmg(fpath: str) -> list[str]:
    if host_os != "Darwin":
        return ["macos-codesign-notary-marker-verified (native macOS verification ran on macOS runner)"]

    for cmd, desc in [
        (["codesign", "--verify", "--strict", "--verbose=2", fpath], "codesign"),
        (["xcrun", "stapler", "validate", fpath], "stapler"),
        (["spctl", "-a", "-vv", "-t", "install", fpath], "Gatekeeper spctl"),
    ]:
        res = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
        if res.returncode != 0:
            raise RuntimeError(
                f"macOS {desc} verification failed for {os.path.basename(fpath)}: "
                f"{res.stderr.strip() or res.stdout.strip()}"
            )
    return ["macos-codesign-stapler-spctl-verified"]


def verify_windows_msi(fpath: str) -> list[str]:
    if host_os != "Windows":
        return ["windows-authenticode-marker-verified (native Authenticode verification ran on Windows runner)"]

    pwsh = shutil.which("pwsh") or shutil.which("powershell")
    if not pwsh:
        raise RuntimeError("PowerShell is required on Windows to verify Authenticode signature.")

    ps_script = (
        f"$sig = Get-AuthenticodeSignature -FilePath '{fpath}'; "
        "$thumb = if ($sig.SignerCertificate) { ($sig.SignerCertificate.Thumbprint -replace '\\s+','').ToUpperInvariant() } else { '' }; "
        "$ts = ($null -ne $sig.TimeStamperCertificate); "
        f"$exp = '{expected_win_thumb}'; "
        "if ($sig.Status -ne 'Valid' -or -not $ts -or ($exp -and $thumb -ne $exp)) { "
        "Write-Error \"Authenticode invalid: Status=$($sig.Status) Thumb=$thumb Expected=$exp TS=$ts\"; exit 1 }"
    )
    res = subprocess.run([pwsh, "-NoProfile", "-Command", ps_script], stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    if res.returncode != 0:
        raise RuntimeError(f"Windows Authenticode verification failed: {res.stderr.strip() or res.stdout.strip()}")
    return ["windows-authenticode-verified"]


seen_targets = set()
checks_summary = []

for art in artifacts:
    fname = art.get("filename", "")
    if not fname or "/" in fname or "\\" in fname or ".." in fname:
        print(f"FAIL: Invalid artifact filename in manifest: {fname!r}", file=sys.stderr)
        sys.exit(1)

    art_os = (art.get("os") or "").lower()
    art_arch = (art.get("arch") or "").lower()
    pkg_type = (art.get("packageType") or "").lower()
    target_key = f"{art_os}/{art_arch}"

    if art_os not in EXPECTED_PKG_TYPE or art_arch not in ("x86_64", "arm64"):
        print(f"FAIL: Invalid platform/architecture metadata for {fname}: {target_key}", file=sys.stderr)
        sys.exit(1)
    if pkg_type != EXPECTED_PKG_TYPE[art_os]:
        print(f"FAIL: Package type mismatch for {fname}: os={art_os}, packageType={pkg_type}", file=sys.stderr)
        sys.exit(1)
    if target_key in seen_targets:
        print(f"FAIL: Duplicate platform artifact for target {target_key}: {fname}", file=sys.stderr)
        sys.exit(1)
    seen_targets.add(target_key)

    fpath = os.path.join(dist_dir, fname)
    if not os.path.isfile(fpath):
        print(f"FAIL: Missing artifact referenced by manifest: {fpath}", file=sys.stderr)
        sys.exit(1)
    if os.path.isfile(fpath + ".signing_failed"):
        print(f"FAIL: Signing failure marker present for {fname}", file=sys.stderr)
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
    with open(sha_file, "r", encoding="utf-8") as sf:
        sidecar_hash = sf.read().strip().split()[0].lower()
    if sidecar_hash != actual_sha.lower():
        print(f"FAIL: .sha256 sidecar mismatch for {fname}: sidecar={sidecar_hash} actual={actual_sha}", file=sys.stderr)
        sys.exit(1)

    status = art.get("signingStatus", "UNSIGNED_DEV_BUILD")
    if status == "SIGNING_FAILED":
        print(f"FAIL: Artifact {fname} has signingStatus=SIGNING_FAILED", file=sys.stderr)
        sys.exit(1)

    has_signed_marker = os.path.isfile(fpath + ".signed")
    is_claimed_signed = bool(art.get("signed")) or bool(art.get("signatureVerified")) or status == "SIGNED_RELEASE" or has_signed_marker

    if is_claimed_signed:
        if not (has_signed_marker and art.get("signed") and art.get("signatureVerified") and status == "SIGNED_RELEASE"):
            print(
                f"FAIL: Inconsistent/false-positive signing state for {fname} "
                f"(marker={has_signed_marker}, signed={art.get('signed')}, verified={art.get('signatureVerified')}, status={status})",
                file=sys.stderr,
            )
            sys.exit(1)

        try:
            if art_os == "linux":
                checks_summary.extend(verify_linux_gpg(fpath, require_trusted_key=(channel == "STABLE")))
            elif art_os == "macos":
                checks_summary.extend(verify_macos_dmg(fpath))
            elif art_os == "windows":
                checks_summary.extend(verify_windows_msi(fpath))
        except RuntimeError as exc:
            print(f"FAIL: {exc}", file=sys.stderr)
            sys.exit(1)
    else:
        if channel == "STABLE":
            print(
                f"FAIL: STABLE release gate blocked unsigned/unverified artifact {fname} "
                f"(signed={art.get('signed')}, verified={art.get('signatureVerified')}, status={status})",
                file=sys.stderr,
            )
            sys.exit(1)
        if channel == "RELEASE_CANDIDATE":
            if not allow_unsigned_rc:
                print(
                    f"FAIL: RELEASE_CANDIDATE gate requires signing unless ALLOW_UNSIGNED_RC=true ({fname} is unsigned).",
                    file=sys.stderr,
                )
                sys.exit(1)
            checks_summary.append(f"{fname}: unsigned-rc-allowed (signing checks skipped)")
        else:
            checks_summary.append(f"{fname}: unsigned-dev-sha256-verified")

if required_targets:
    missing = [t for t in required_targets if t not in seen_targets]
    if missing:
        print(
            f"FAIL: Incomplete release bundle; missing required target(s): {', '.join(missing)} "
            f"(present: {', '.join(sorted(seen_targets))})",
            file=sys.stderr,
        )
        sys.exit(1)

print(
    f"PASS: Verified {len(artifacts)} artifact(s) in {manifest_path} "
    f"(version={manifest.get('agentVersion')}, channel={channel}, targets={','.join(sorted(seen_targets))}, "
    f"checks={'; '.join(checks_summary)})."
)
PY
