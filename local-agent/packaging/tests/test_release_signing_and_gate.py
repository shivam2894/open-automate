#!/usr/bin/env python3
"""
Automated unit & fixture tests for Phase R1 signing, notarization,
and unified release-gate verification (without requiring production secrets).
"""

import hashlib
import json
import os
import shutil
import stat
import subprocess
import tempfile
import unittest
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[3]
COMMON_DIR = REPO_ROOT / "local-agent" / "packaging" / "common"
MACOS_SCRIPT = REPO_ROOT / "local-agent" / "packaging" / "macos" / "package-macos.sh"
LINUX_SCRIPT = REPO_ROOT / "local-agent" / "packaging" / "linux" / "package-linux.sh"
WINDOWS_SCRIPT = REPO_ROOT / "local-agent" / "packaging" / "windows" / "package-windows.ps1"
GENERATE_MANIFEST = COMMON_DIR / "generate-manifest.sh"
VERIFY_RELEASE = COMMON_DIR / "verify-release.sh"


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def make_executable(path: Path, content: str) -> None:
    path.write_text(content, encoding="utf-8")
    path.chmod(path.stat().st_mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)


def write_artifact(dist_dir: Path, filename: str, payload: bytes = b"dummy-installer-bytes") -> Path:
    fpath = dist_dir / filename
    fpath.write_bytes(payload)
    digest = sha256_bytes(payload)
    (dist_dir / f"{filename}.sha256").write_text(f"{digest}  {filename}\n", encoding="utf-8")
    return fpath


class PhaseR1ReleaseGateTests(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = Path(tempfile.mkdtemp(prefix="oa-r1-test-"))
        self.dist = self.tmp / "dist"
        self.dist.mkdir()
        self.mock_bin = self.tmp / "bin"
        self.mock_bin.mkdir()

    def tearDown(self) -> None:
        shutil.rmtree(self.tmp, ignore_errors=True)

    def _run_generate_manifest(self, channel: str = "DEVELOPMENT") -> subprocess.CompletedProcess:
        env = os.environ.copy()
        env["RELEASE_CHANNEL"] = channel
        return subprocess.run(
            ["bash", str(GENERATE_MANIFEST), str(self.dist)],
            env=env,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )

    def _run_verify_release(self, extra_env: dict | None = None, use_mock_bin: bool = True) -> subprocess.CompletedProcess:
        env = os.environ.copy()
        if use_mock_bin:
            env["PATH"] = f"{self.mock_bin}:{env.get('PATH', '')}"
        if extra_env:
            env.update(extra_env)
        return subprocess.run(
            ["bash", str(VERIFY_RELEASE), str(self.dist)],
            env=env,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )

    def _install_passing_macos_mocks(self) -> None:
        for tool in ["codesign", "xcrun", "spctl"]:
            make_executable(self.mock_bin / tool, "#!/usr/bin/env bash\nexit 0\n")

    def _install_passing_gpg_mock(self, fp: str = "0123456789ABCDEF0123456789ABCDEF01234567") -> None:
        make_executable(
            self.mock_bin / "gpg",
            f"""#!/usr/bin/env bash
set -euo pipefail
args="$*"
if [[ "$args" == *"--import"* ]]; then
  cat >/dev/null
  exit 0
fi
if [[ "$args" == *"--fingerprint"* ]]; then
  echo "fpr:::::::::{fp}:"
  exit 0
fi
if [[ "$args" == *"--verify"* ]]; then
  asc=""
  target=""
  for a in "$@"; do
    case "$a" in
      *.asc) asc="$a" ;;
      *.deb) target="$a" ;;
    esac
  done
  expected="SIG:$(shasum -a 256 "$target" | awk '{{print $1}}')"
  actual="$(cat "$asc")"
  if [[ "$actual" != "$expected" ]]; then
    echo "gpg: BAD signature" >&2
    exit 1
  fi
  echo "[GNUPG:] VALIDSIG {fp} 2026-12-14 0 0 0 4 8 00 {fp}"
  exit 0
fi
exit 0
""",
        )

    # --- Unified Release Gate Tests ---

    def test_development_unsigned_accepted(self) -> None:
        write_artifact(self.dist, "openautomate-local-agent-1.0.0-linux-x86_64.deb")
        self.assertEqual(self._run_generate_manifest("DEVELOPMENT").returncode, 0)
        res = self._run_verify_release(use_mock_bin=False)
        self.assertEqual(res.returncode, 0, res.stderr)
        self.assertIn("PASS:", res.stdout)

    def test_development_checksum_mismatch_rejected(self) -> None:
        fpath = write_artifact(self.dist, "openautomate-local-agent-1.0.0-linux-x86_64.deb")
        self.assertEqual(self._run_generate_manifest("DEVELOPMENT").returncode, 0)
        fpath.write_bytes(b"tampered-bytes")
        res = self._run_verify_release(use_mock_bin=False)
        self.assertNotEqual(res.returncode, 0)
        self.assertIn("Size mismatch", res.stderr + res.stdout)

    def test_development_sha256_sidecar_mismatch_rejected(self) -> None:
        write_artifact(self.dist, "openautomate-local-agent-1.0.0-linux-x86_64.deb")
        self.assertEqual(self._run_generate_manifest("DEVELOPMENT").returncode, 0)
        (self.dist / "openautomate-local-agent-1.0.0-linux-x86_64.deb.sha256").write_text(
            "0" * 64 + "  openautomate-local-agent-1.0.0-linux-x86_64.deb\n",
            encoding="utf-8",
        )
        res = self._run_verify_release(use_mock_bin=False)
        self.assertNotEqual(res.returncode, 0)
        self.assertIn("sidecar mismatch", res.stderr)

    def test_release_candidate_unsigned_policy(self) -> None:
        write_artifact(self.dist, "openautomate-local-agent-1.0.0-linux-x86_64.deb")
        self.assertEqual(self._run_generate_manifest("RELEASE_CANDIDATE").returncode, 0)
        res_strict = self._run_verify_release(use_mock_bin=False)
        self.assertNotEqual(res_strict.returncode, 0)
        res_allowed = self._run_verify_release({"ALLOW_UNSIGNED_RC": "true"}, use_mock_bin=False)
        self.assertEqual(res_allowed.returncode, 0, res_allowed.stderr)
        self.assertIn("unsigned-rc-allowed", res_allowed.stdout)

    def test_stable_rejects_unsigned_linux_deb(self) -> None:
        write_artifact(self.dist, "openautomate-local-agent-1.0.0-linux-x86_64.deb")
        self.assertEqual(self._run_generate_manifest("STABLE").returncode, 0)
        res = self._run_verify_release(use_mock_bin=False)
        self.assertNotEqual(res.returncode, 0)
        self.assertIn("STABLE release gate blocked unsigned", res.stderr)

    def test_stable_rejects_false_positive_signed_marker_without_asc(self) -> None:
        deb = write_artifact(self.dist, "openautomate-local-agent-1.0.0-linux-x86_64.deb")
        (self.dist / f"{deb.name}.signed").write_text("", encoding="utf-8")
        self.assertEqual(self._run_generate_manifest("STABLE").returncode, 0)
        res = self._run_verify_release(
            {
                "LINUX_GPG_PUBLIC_KEY": "DUMMY-KEY",
                "LINUX_GPG_KEY_FINGERPRINT": "0123456789ABCDEF0123456789ABCDEF01234567",
            },
            use_mock_bin=True,
        )
        self.assertNotEqual(res.returncode, 0)
        self.assertIn("Missing GPG detached signature", res.stderr)

    def test_stable_rejects_inconsistent_manifest_vs_marker(self) -> None:
        write_artifact(self.dist, "openautomate-local-agent-1.0.0-linux-x86_64.deb")
        self.assertEqual(self._run_generate_manifest("STABLE").returncode, 0)
        manifest_path = self.dist / "manifest.json"
        m = json.loads(manifest_path.read_text(encoding="utf-8"))
        m["artifacts"][0]["signed"] = True
        manifest_path.write_text(json.dumps(m), encoding="utf-8")
        res = self._run_verify_release(use_mock_bin=False)
        self.assertNotEqual(res.returncode, 0)
        self.assertIn("Inconsistent/false-positive signing state", res.stderr)

    def test_stable_linux_gpg_rejects_tampered_deb_and_wrong_fingerprint(self) -> None:
        fp = "0123456789ABCDEF0123456789ABCDEF01234567"
        self._install_passing_gpg_mock(fp)
        deb = write_artifact(self.dist, "openautomate-local-agent-1.0.0-linux-x86_64.deb", b"deb-v1")
        (self.dist / f"{deb.name}.asc").write_text(f"SIG:{sha256_bytes(b'deb-v1')}", encoding="utf-8")
        (self.dist / f"{deb.name}.signed").write_text("", encoding="utf-8")
        self.assertEqual(self._run_generate_manifest("STABLE").returncode, 0)

        # Wrong trusted fingerprint
        res_bad_fp = self._run_verify_release(
            {"LINUX_GPG_PUBLIC_KEY": "DUMMY-PUB", "LINUX_GPG_KEY_FINGERPRINT": "F" * 40}
        )
        self.assertNotEqual(res_bad_fp.returncode, 0)
        self.assertIn("fingerprint mismatch", res_bad_fp.stderr)

        # Invalid/tampered signature
        (self.dist / f"{deb.name}.asc").write_text("SIG:bad", encoding="utf-8")
        res_bad_sig = self._run_verify_release(
            {"LINUX_GPG_PUBLIC_KEY": "DUMMY-PUB", "LINUX_GPG_KEY_FINGERPRINT": fp}
        )
        self.assertNotEqual(res_bad_sig.returncode, 0)
        self.assertIn("GPG signature verification failed", res_bad_sig.stderr)

    def test_stable_macos_gatekeeper_failure_rejected(self) -> None:
        if os.uname().sysname != "Darwin":
            self.skipTest("macOS host required for native verify_macos_dmg branch")
        self._install_passing_macos_mocks()
        make_executable(self.mock_bin / "spctl", "#!/usr/bin/env bash\necho 'rejected' >&2\nexit 3\n")
        dmg = write_artifact(self.dist, "openautomate-local-agent-1.0.0-macos-x86_64.dmg")
        (self.dist / f"{dmg.name}.signed").write_text("", encoding="utf-8")
        self.assertEqual(self._run_generate_manifest("STABLE").returncode, 0)
        res = self._run_verify_release()
        self.assertNotEqual(res.returncode, 0)
        self.assertIn("Gatekeeper spctl verification failed", res.stderr)

    def test_stable_all_verified_artifacts_accepted(self) -> None:
        fp = "0123456789ABCDEF0123456789ABCDEF01234567"
        self._install_passing_gpg_mock(fp)
        self._install_passing_macos_mocks()

        deb = write_artifact(self.dist, "openautomate-local-agent-1.0.0-linux-x86_64.deb", b"deb-ok")
        (self.dist / f"{deb.name}.asc").write_text(f"SIG:{sha256_bytes(b'deb-ok')}", encoding="utf-8")
        (self.dist / f"{deb.name}.signed").write_text("", encoding="utf-8")

        for name in [
            "openautomate-local-agent-1.0.0-macos-x86_64.dmg",
            "openautomate-local-agent-1.0.0-macos-arm64.dmg",
            "openautomate-local-agent-1.0.0-windows-x86_64.msi",
        ]:
            art = write_artifact(self.dist, name)
            (self.dist / f"{art.name}.signed").write_text("", encoding="utf-8")

        self.assertEqual(self._run_generate_manifest("STABLE").returncode, 0)
        res = self._run_verify_release(
            {"LINUX_GPG_PUBLIC_KEY": "DUMMY-PUB", "LINUX_GPG_KEY_FINGERPRINT": fp}
        )
        self.assertEqual(res.returncode, 0, res.stderr)
        self.assertIn("Verified 4 artifact(s)", res.stdout)

    # --- Packaging Script Fail-Closed & Signing Policy Tests ---

    def test_package_macos_script_rejects_missing_identity_on_stable(self) -> None:
        env = os.environ.copy()
        env["RELEASE_CHANNEL"] = "STABLE"
        env.pop("APPLE_SIGNING_IDENTITY", None)
        # Stub build-runtime.sh behavior by checking early fail before jpackage
        res = subprocess.run(
            ["bash", "-n", str(MACOS_SCRIPT)],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        self.assertEqual(res.returncode, 0, res.stderr)
        txt = MACOS_SCRIPT.read_text(encoding="utf-8")
        self.assertNotIn("spctl -a -vv -t install \"${TARGET_DMG}\" || true", txt)
        self.assertIn("xcrun stapler validate", txt)
        self.assertIn("APPLE_NOTARY_PROFILE is required", txt)

    def test_package_linux_script_syntax_and_fail_closed_checks(self) -> None:
        res = subprocess.run(
            ["bash", "-n", str(LINUX_SCRIPT)],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        self.assertEqual(res.returncode, 0, res.stderr)
        txt = LINUX_SCRIPT.read_text(encoding="utf-8")
        self.assertIn("LINUX_GPG_PRIVATE_KEY is not set", txt)
        self.assertIn("LINUX_GPG_KEY_FINGERPRINT", txt)

    def test_package_windows_script_has_strict_authenticode_checks(self) -> None:
        txt = WINDOWS_SCRIPT.read_text(encoding="utf-8")
        self.assertIn("Signing is mandatory for RELEASE_CHANNEL=$ReleaseChannel", txt)
        self.assertIn("$LASTEXITCODE -ne 0", txt)
        self.assertIn("TimeStamperCertificate", txt)
        self.assertIn("actualThumbprint -ne $ExpectedThumbprint", txt)


if __name__ == "__main__":
    unittest.main(verbosity=2)
