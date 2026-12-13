# OpenAutomate Local Agent v1.0.0 — Release Notes

- **Application Version:** `1.0.0`
- **Protocol Version:** `1.0`
- **Minimum Server Version:** `0.1.0`
- **Supported Browsers:** Chromium, Firefox, WebKit (via Playwright)

## Supported Platforms & Architectures
- **macOS Intel (`x86_64`):** `.dmg` with bundled JDK 21 runtime (Verified on macOS `x86_64`)
- **macOS Apple Silicon (`arm64`):** `.dmg` with bundled JDK 21 runtime (CI workflow configured; requires Apple Silicon runner verification)
- **Windows (`x86_64`):** `.msi` per-user installer with bundled JDK 21 runtime (CI workflow configured; requires Windows runner verification)
- **Linux (`x86_64`):** `.deb` package with bundled JDK 21 runtime (CI workflow configured; requires Linux runner verification)

## Highlights
- Self-contained JDK 21 `jlink` runtime (no separate Java installation required).
- Automatic Playwright browser discovery & first-run provisioning (`install-browsers`, `doctor`, `version` CLI commands).
- Single-instance OS `FileLock` (`agent.lock`) preventing duplicate background daemon launches.
- Preserves paired credentials and state directory (`~/.openautomate-local-agent` on macOS/Linux, `%LOCALAPPDATA%\OpenAutomate\LocalAgent` on Windows) across upgrades and default uninstalls.

## Installation & Pairing
1. Download the installer matching your OS and architecture from **Developer Settings → Local Agents**.
2. Verify the SHA-256 checksum against the `.sha256` file or manifest.
3. Install and launch **OpenAutomate Local Agent**.
4. In OpenAutomate, click **Add Local Agent** to generate a single-use pairing token and run `pair --pair-token=<token> --start`.

## Known Limitations
- Development builds without Apple Developer ID / Windows Authenticode secrets are labeled `UNSIGNED_DEV_BUILD` and may require OS Gatekeeper / SmartScreen confirmation.
