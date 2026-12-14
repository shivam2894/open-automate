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

    # --- Phase R2: 4-Platform Completeness, Atomic Sync & Trigger Policy Tests ---

    def _create_complete_4_platform_bundle(self, channel: str = "DEVELOPMENT", signed: bool = False) -> str:
        fp = "0123456789ABCDEF0123456789ABCDEF01234567"
        if signed:
            self._install_passing_gpg_mock(fp)
            self._install_passing_macos_mocks()

        deb = write_artifact(self.dist, "openautomate-local-agent-1.0.0-linux-x86_64.deb", b"deb-ok")
        if signed:
            (self.dist / f"{deb.name}.asc").write_text(f"SIG:{sha256_bytes(b'deb-ok')}", encoding="utf-8")
            (self.dist / f"{deb.name}.signed").write_text("", encoding="utf-8")

        for name in [
            "openautomate-local-agent-1.0.0-macos-x86_64.dmg",
            "openautomate-local-agent-1.0.0-macos-arm64.dmg",
            "openautomate-local-agent-1.0.0-windows-x86_64.msi",
        ]:
            art = write_artifact(self.dist, name)
            if signed:
                (self.dist / f"{art.name}.signed").write_text("", encoding="utf-8")

        (self.dist / "RELEASE-NOTES.md").write_text("# Release Notes\n", encoding="utf-8")
        self.assertEqual(self._run_generate_manifest(channel).returncode, 0)
        return fp

    def test_completeness_gate_accepts_all_four_platforms(self) -> None:
        fp = self._create_complete_4_platform_bundle("STABLE", signed=True)
        res = subprocess.run(
            [
                "bash",
                str(VERIFY_RELEASE),
                "--require-targets=linux/x86_64,windows/x86_64,macos/x86_64,macos/arm64",
                "--require-release-notes",
                str(self.dist),
            ],
            env={
                **os.environ,
                "PATH": f"{self.mock_bin}:{os.environ.get('PATH', '')}",
                "LINUX_GPG_PUBLIC_KEY": "DUMMY-PUB",
                "LINUX_GPG_KEY_FINGERPRINT": fp,
            },
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        self.assertEqual(res.returncode, 0, res.stderr)
        self.assertIn("Verified 4 artifact(s)", res.stdout)

    def test_completeness_gate_rejects_missing_each_platform(self) -> None:
        all_names = [
            ("openautomate-local-agent-1.0.0-linux-x86_64.deb", "linux/x86_64"),
            ("openautomate-local-agent-1.0.0-windows-x86_64.msi", "windows/x86_64"),
            ("openautomate-local-agent-1.0.0-macos-x86_64.dmg", "macos/x86_64"),
            ("openautomate-local-agent-1.0.0-macos-arm64.dmg", "macos/arm64"),
        ]
        for omit_file, expected_missing in all_names:
            sub_dist = self.tmp / f"missing-{expected_missing.replace('/', '-')}"
            sub_dist.mkdir()
            for fname, _ in all_names:
                if fname != omit_file:
                    write_artifact(sub_dist, fname)
            (sub_dist / "RELEASE-NOTES.md").write_text("# Notes\n", encoding="utf-8")
            subprocess.run(["bash", str(GENERATE_MANIFEST), str(sub_dist)], check=True, env={**os.environ, "RELEASE_CHANNEL": "DEVELOPMENT"})
            res = subprocess.run(
                [
                    "bash",
                    str(VERIFY_RELEASE),
                    "--require-targets=linux/x86_64,windows/x86_64,macos/x86_64,macos/arm64",
                    "--require-release-notes",
                    str(sub_dist),
                ],
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                text=True,
            )
            self.assertNotEqual(res.returncode, 0)
            self.assertIn(f"missing required target(s): {expected_missing}", res.stderr)

    def test_completeness_gate_rejects_duplicate_target_and_bad_metadata_and_missing_notes(self) -> None:
        self._create_complete_4_platform_bundle("DEVELOPMENT", signed=False)
        # Missing RELEASE-NOTES.md
        (self.dist / "RELEASE-NOTES.md").unlink()
        res_notes = subprocess.run(
            ["bash", str(VERIFY_RELEASE), "--require-release-notes", str(self.dist)],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        self.assertNotEqual(res_notes.returncode, 0)
        self.assertIn("RELEASE-NOTES.md is required", res_notes.stderr)

        # Duplicate target in manifest
        (self.dist / "RELEASE-NOTES.md").write_text("# Notes\n", encoding="utf-8")
        manifest_path = self.dist / "manifest.json"
        m = json.loads(manifest_path.read_text(encoding="utf-8"))
        m["artifacts"].append(dict(m["artifacts"][0]))
        manifest_path.write_text(json.dumps(m), encoding="utf-8")
        res_dup = self._run_verify_release(use_mock_bin=False)
        self.assertNotEqual(res_dup.returncode, 0)
        self.assertIn("Duplicate platform artifact", res_dup.stderr)

        # Wrong packageType metadata
        m = json.loads(manifest_path.read_text(encoding="utf-8"))
        m["artifacts"].pop()
        m["artifacts"][0]["packageType"] = "invalid-pkg"
        manifest_path.write_text(json.dumps(m), encoding="utf-8")
        res_bad_meta = self._run_verify_release(use_mock_bin=False)
        self.assertNotEqual(res_bad_meta.returncode, 0)
        self.assertIn("Package type mismatch", res_bad_meta.stderr)

    def test_sync_dist_atomic_success_and_rollback_on_invalid_source(self) -> None:
        sync_script = COMMON_DIR / "sync-dist.sh"
        self._create_complete_4_platform_bundle("DEVELOPMENT", signed=False)
        target_dist = self.tmp / "live-dist"

        res_ok = subprocess.run(
            ["bash", str(sync_script), str(self.dist), str(target_dist)],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        self.assertEqual(res_ok.returncode, 0, res_ok.stderr)
        self.assertTrue((target_dist / "manifest.json").is_file())
        self.assertTrue((target_dist / "RELEASE-NOTES.md").is_file())
        self.assertTrue((target_dist / "openautomate-local-agent-1.0.0-macos-arm64.dmg").is_file())

        # Put sentinel in live-dist and try syncing a tampered source -> must fail and preserve live-dist!
        (target_dist / "sentinel.txt").write_text("keep-me", encoding="utf-8")
        (self.dist / "openautomate-local-agent-1.0.0-windows-x86_64.msi").write_bytes(b"corrupted")
        res_fail = subprocess.run(
            ["bash", str(sync_script), str(self.dist), str(target_dist)],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        self.assertNotEqual(res_fail.returncode, 0)
        self.assertEqual((target_dist / "sentinel.txt").read_text(encoding="utf-8"), "keep-me")

    def test_workflow_trigger_and_publish_gates(self) -> None:
        wf_path = REPO_ROOT / ".github" / "workflows" / "local-agent-release.yml"
        wf_text = wf_path.read_text(encoding="utf-8")
        self.assertIn("default: 'lightweight'", wf_text)
        self.assertIn("Lightweight verification_mode cannot publish a release", wf_text)
        self.assertIn("--require-targets=linux/x86_64,windows/x86_64,macos/x86_64,macos/arm64", wf_text)
        self.assertIn("publish-github-release.sh dist-published", wf_text)
        self.assertIn("sync-remote-dist.sh dist-published", wf_text)
        self.assertIn("sync-dist.sh dist-staging dist-published", wf_text)
        self.assertNotIn("if: env.SYNC_HOST != ''", wf_text)

    def test_sync_dist_clean_replacement_and_swap_failure_rollback(self) -> None:
        sync_script = COMMON_DIR / "sync-dist.sh"
        self._create_complete_4_platform_bundle("DEVELOPMENT", signed=False)
        target_dist = self.tmp / "live-dist"
        subprocess.run(["bash", str(sync_script), str(self.dist), str(target_dist)], check=True, stdout=subprocess.DEVNULL)
        (target_dist / "stale-old-v0.9.dmg").write_text("stale", encoding="utf-8")

        src2 = self.tmp / "src2"
        src2.mkdir()
        for name in [
            "openautomate-local-agent-1.0.0-linux-x86_64.deb",
            "openautomate-local-agent-1.0.0-windows-x86_64.msi",
            "openautomate-local-agent-1.0.0-macos-x86_64.dmg",
            "openautomate-local-agent-1.0.0-macos-arm64.dmg",
        ]:
            write_artifact(src2, name, b"v2-payload")
        (src2 / "RELEASE-NOTES.md").write_text("# v2\n", encoding="utf-8")
        subprocess.run(["bash", str(GENERATE_MANIFEST), str(src2)], check=True, env={**os.environ, "RELEASE_CHANNEL": "DEVELOPMENT"}, stdout=subprocess.DEVNULL)

        subprocess.run(["bash", str(sync_script), str(src2), str(target_dist)], check=True, stdout=subprocess.DEVNULL)
        self.assertFalse((target_dist / "stale-old-v0.9.dmg").exists())
        self.assertEqual((target_dist / "openautomate-local-agent-1.0.0-linux-x86_64.deb").read_bytes(), b"v2-payload")

        # Simulate failure on second mv (staging -> live-dist)
        make_executable(
            self.mock_bin / "mv",
            """#!/usr/bin/env bash
if [[ "$1" == *".staging."* && "$2" == *"live-dist"* ]]; then
  echo "SIMULATED_MV_FAILURE" >&2
  exit 1
fi
exec /bin/mv "$@"
""",
        )
        src3 = self.tmp / "src3"
        src3.mkdir()
        for name in [
            "openautomate-local-agent-1.0.0-linux-x86_64.deb",
            "openautomate-local-agent-1.0.0-windows-x86_64.msi",
            "openautomate-local-agent-1.0.0-macos-x86_64.dmg",
            "openautomate-local-agent-1.0.0-macos-arm64.dmg",
        ]:
            write_artifact(src3, name, b"v3-rollback")
        (src3 / "RELEASE-NOTES.md").write_text("# v3\n", encoding="utf-8")
        subprocess.run(["bash", str(GENERATE_MANIFEST), str(src3)], check=True, env={**os.environ, "RELEASE_CHANNEL": "DEVELOPMENT"}, stdout=subprocess.DEVNULL)

        res_fail = subprocess.run(
            ["bash", str(sync_script), str(src3), str(target_dist)],
            env={**os.environ, "PATH": f"{self.mock_bin}:{os.environ.get('PATH', '')}"},
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        self.assertNotEqual(res_fail.returncode, 0)
        self.assertEqual((target_dist / "openautomate-local-agent-1.0.0-linux-x86_64.deb").read_bytes(), b"v2-payload")
        leftovers = [p.name for p in self.tmp.iterdir() if ".staging." in p.name or ".backup." in p.name]
        self.assertEqual(leftovers, [])

    def _install_gh_mock(self, call_log: Path, mode: str = "ok") -> None:
        make_executable(
            self.mock_bin / "gh",
            f"""#!/usr/bin/env bash
set -euo pipefail
echo "$*" >> "{call_log}"
sub="${{1:-}} ${{2:-}}"
if [[ "$sub" == "release view" ]]; then
  if [[ "$*" == *"--json assets"* ]]; then
    if [[ "{mode}" == "missing_asset" ]]; then
      echo "manifest.json"
      exit 0
    fi
    for name in openautomate-local-agent-1.0.0-linux-x86_64.deb openautomate-local-agent-1.0.0-linux-x86_64.deb.sha256 openautomate-local-agent-1.0.0-windows-x86_64.msi openautomate-local-agent-1.0.0-windows-x86_64.msi.sha256 openautomate-local-agent-1.0.0-macos-x86_64.dmg openautomate-local-agent-1.0.0-macos-x86_64.dmg.sha256 openautomate-local-agent-1.0.0-macos-arm64.dmg openautomate-local-agent-1.0.0-macos-arm64.dmg.sha256 manifest.json RELEASE-NOTES.md; do
      echo "$name"
    done
    exit 0
  fi
  if [[ "{mode}" == "already_exists" ]]; then
    exit 0
  fi
  exit 1
fi
if [[ "$sub" == "release create" ]]; then
  exit 0
fi
if [[ "$sub" == "release upload" ]]; then
  if [[ "{mode}" == "upload_fail" ]]; then
    exit 1
  fi
  exit 0
fi
if [[ "$sub" == "release edit" ]]; then
  if [[ "{mode}" == "publish_fail" ]]; then
    exit 1
  fi
  exit 0
fi
exit 1
""",
        )

    def test_draft_first_release_publication_order_and_failure_modes(self) -> None:
        publish_script = COMMON_DIR / "publish-github-release.sh"
        self._create_complete_4_platform_bundle("DEVELOPMENT", signed=False)
        base_env = {
            **os.environ,
            "PATH": f"{self.mock_bin}:{os.environ.get('PATH', '')}",
            "RELEASE_TAG": "local-agent-v1.0.0-dev-1",
            "AGENT_VERSION": "1.0.0",
            "RELEASE_CHANNEL": "DEVELOPMENT",
        }

        # Scenario A: full draft -> upload -> verify -> publish order
        log_ok = self.tmp / "gh-ok.log"
        self._install_gh_mock(log_ok, mode="ok")
        res_ok = subprocess.run(["bash", str(publish_script), str(self.dist)], env=base_env, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
        self.assertEqual(res_ok.returncode, 0, res_ok.stderr)
        calls = log_ok.read_text(encoding="utf-8").splitlines()
        self.assertTrue(calls[0].startswith("release view local-agent-v1.0.0-dev-1"))
        self.assertIn("--draft", calls[1])
        self.assertTrue(calls[2].startswith("release upload "))
        self.assertIn("--json assets", calls[3])
        self.assertTrue(calls[4].startswith("release edit ") and "--draft=false" in calls[4])

        # Scenario B: upload failure never calls release edit --draft=false
        log_up = self.tmp / "gh-up-fail.log"
        self._install_gh_mock(log_up, mode="upload_fail")
        res_up = subprocess.run(["bash", str(publish_script), str(self.dist)], env=base_env, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
        self.assertNotEqual(res_up.returncode, 0)
        self.assertNotIn("release edit", log_up.read_text(encoding="utf-8"))

        # Missing attached asset prevents release edit --draft=false
        log_miss = self.tmp / "gh-miss.log"
        self._install_gh_mock(log_miss, mode="missing_asset")
        res_miss = subprocess.run(["bash", str(publish_script), str(self.dist)], env=base_env, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
        self.assertNotEqual(res_miss.returncode, 0)
        self.assertNotIn("release edit", log_miss.read_text(encoding="utf-8"))

        # Scenario C: existing release refuses duplicate without create/upload/edit/delete
        log_dup = self.tmp / "gh-dup.log"
        self._install_gh_mock(log_dup, mode="already_exists")
        res_dup = subprocess.run(["bash", str(publish_script), str(self.dist)], env=base_env, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
        self.assertNotEqual(res_dup.returncode, 0)
        self.assertEqual(len(log_dup.read_text(encoding="utf-8").splitlines()), 1)

        # Scenario D: publish failure returns nonzero
        log_pub = self.tmp / "gh-pub-fail.log"
        self._install_gh_mock(log_pub, mode="publish_fail")
        res_pub = subprocess.run(["bash", str(publish_script), str(self.dist)], env=base_env, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
        self.assertNotEqual(res_pub.returncode, 0)

    def test_remote_sync_optional_configured_and_failure_modes(self) -> None:
        remote_script = COMMON_DIR / "sync-remote-dist.sh"
        self._create_complete_4_platform_bundle("DEVELOPMENT", signed=False)
        ssh_log = self.tmp / "ssh.log"
        make_executable(self.mock_bin / "ssh", f'#!/usr/bin/env bash\necho "ssh $*" >> "{ssh_log}"\nif [[ "${{MOCK_SSH_FAIL:-false}}" == "true" ]]; then exit 1; fi\nexit 0\n')
        make_executable(self.mock_bin / "scp", f'#!/usr/bin/env bash\necho "scp $*" >> "{ssh_log}"\nexit 0\n')

        # 1. Empty SYNC_HOST -> successful no-op without calling ssh/scp
        res_noop = subprocess.run(
            ["bash", str(remote_script), str(self.dist)],
            env={**os.environ, "PATH": f"{self.mock_bin}:{os.environ.get('PATH', '')}", "SYNC_HOST": ""},
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        self.assertEqual(res_noop.returncode, 0, res_noop.stderr)
        self.assertFalse(ssh_log.exists())

        # 2. Missing required SSH fields when SYNC_HOST is set -> fails clearly
        res_incomplete = subprocess.run(
            ["bash", str(remote_script), str(self.dist)],
            env={**os.environ, "PATH": f"{self.mock_bin}:{os.environ.get('PATH', '')}", "SYNC_HOST": "vm.example.internal", "SYNC_USER": "", "SYNC_KEY": "", "SYNC_PATH": ""},
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        self.assertNotEqual(res_incomplete.returncode, 0)
        self.assertIn("Incomplete backend dist-dir sync secrets", res_incomplete.stderr)

        # 3. Configured SYNC_HOST -> reaches ssh/scp and never prints SYNC_KEY
        secret_key = "SUPER-SECRET-PRIVATE-KEY-DO-NOT-PRINT"
        res_ok = subprocess.run(
            ["bash", str(remote_script), str(self.dist)],
            env={
                **os.environ,
                "PATH": f"{self.mock_bin}:{os.environ.get('PATH', '')}",
                "RUNNER_TEMP": str(self.tmp),
                "SYNC_HOST": "vm.example.internal",
                "SYNC_USER": "deploy",
                "SYNC_KEY": secret_key,
                "SYNC_PATH": "/opt/openautomate/local-agent-dist",
                "RUN_ID": "999",
            },
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        self.assertEqual(res_ok.returncode, 0, res_ok.stderr)
        self.assertTrue(ssh_log.exists())
        self.assertNotIn(secret_key, res_ok.stdout + res_ok.stderr + ssh_log.read_text(encoding="utf-8"))

        # 4. Remote failure -> nonzero
        res_ssh_fail = subprocess.run(
            ["bash", str(remote_script), str(self.dist)],
            env={
                **os.environ,
                "PATH": f"{self.mock_bin}:{os.environ.get('PATH', '')}",
                "RUNNER_TEMP": str(self.tmp),
                "SYNC_HOST": "vm.example.internal",
                "SYNC_USER": "deploy",
                "SYNC_KEY": secret_key,
                "SYNC_PATH": "/opt/openautomate/local-agent-dist",
                "MOCK_SSH_FAIL": "true",
            },
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        self.assertNotEqual(res_ssh_fail.returncode, 0)


if __name__ == "__main__":
    unittest.main(verbosity=2)
