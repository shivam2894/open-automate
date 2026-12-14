# OpenAutomate Local Agent — User Guide

Run OpenAutomate browser tests directly on your own computer using **My Local PC** while managing test cases, suites, and live results from the OpenAutomate web application.

---

## 1. What OpenAutomate Local Agent Does

By default, OpenAutomate executes tests on server-side Grid workers. When you pair **OpenAutomate Local Agent** on your computer, you gain a **My Local PC** execution target that uses your own machine's CPU, RAM, installed Playwright browsers, VPN, and access to `localhost` or internal network applications.

- **Self-contained desktop application:** Every desktop installer includes the OpenAutomate Local Agent Desktop GUI, the background Local Agent daemon, and a bundled Java 21 runtime. You do not need to install Node.js, Electron, or Java separately.
- **GUI & CLI unified:** The Desktop GUI and CLI operate the exact same Local Agent daemon and state. Ordinary users can perform setup, pairing, browser installation, controls, and diagnostics entirely through the Desktop GUI; the CLI remains available for advanced or headless environments.
- **Centralized web control:** You create, edit, launch, and inspect all tests from the OpenAutomate web UI.
- **Outbound-only communication:** The Local Agent initiates outbound HTTPS/HTTP requests to the OpenAutomate Control Plane and uses zero inbound TCP ports.

---

## 2. Supported Platforms

| Platform | Architecture | Installer Format | Install Location |
|---|---|---|---|
| **macOS** | Apple Silicon (`arm64`, M1–M4) | `.dmg` | `/Applications/OpenAutomate Local Agent.app` |
| **macOS** | Intel (`x86_64`) | `.dmg` | `/Applications/OpenAutomate Local Agent.app` |
| **Windows** | 64-bit (`x86_64`) | `.msi` | `%LOCALAPPDATA%\OpenAutomate Local Agent\` |
| **Linux** | 64-bit (`x86_64`) | `.deb` | `/opt/openautomate-local-agent/` |

> **macOS Tip:** Web browsers cannot always tell whether a Mac uses Apple Silicon or Intel. On **Developer Settings → Local Agents**, check **Apple Menu → About This Mac** if you are unsure which `.dmg` to download.

---

## 3. Download, Integrity & Signature Verification

1. Sign in to OpenAutomate and open **Developer Settings → Local Agents**.
2. In the **Desktop Installers** section, note the release channel badge (**Development**, **Release Candidate**, or **Stable**) and use the platform filter buttons if needed, then click **Download** for your operating system.
3. Verify the download integrity using the **Copy SHA-256** button or the **.sha256** sidecar file:
   - **macOS:**
     ```bash
     shasum -a 256 OpenAutomate-Local-Agent-*.dmg
     ```
   - **Windows (Command Prompt / PowerShell):**
     ```bat
     certutil -hashfile OpenAutomate-Local-Agent-*.msi SHA256
     ```
   - **Linux:**
     ```bash
     sha256sum OpenAutomate-Local-Agent-*.deb
     ```
   Confirm the printed hash matches the SHA-256 checksum published on the Local Agents page.

### Why the Initial Release Is Unsigned (and What That Means)

OpenAutomate Local Agent is initially distributed directly through the official OpenAutomate website without Apple App Store, Microsoft Store, Apple Developer ID / notarization, Windows Authenticode, or Linux GPG signing certificates.

- **Why OS warnings appear:** Operating systems (macOS Gatekeeper and Windows Microsoft Defender SmartScreen) display warnings whenever an installer lacks a paid third-party publisher certificate. An unsigned warning does **not** automatically mean the application is malicious.
- **How to verify your download:** Always download installers **only from your official OpenAutomate website**, then verify the **SHA-256** checksum against the checksum published on **Developer Settings → Local Agents** (or the `.sha256` sidecar file).
- **What SHA-256 proves (and does not prove):** SHA-256 verifies **file integrity** (confirming the file was not corrupted or tampered with after being published on the OpenAutomate server). SHA-256 does **not** establish publisher identity or replace code signing.
- **Stay safe:** Never disable operating-system security protections globally (do not turn off Gatekeeper, SmartScreen, or antivirus), and never ignore genuine malware detections. Note that some managed enterprise computers or Windows 11 **Smart App Control** configurations may prohibit installing unsigned applications.

### Handling OS Security Prompts

#### macOS Gatekeeper
1. Download the `.dmg` matching your Mac's CPU (`Apple Silicon / ARM64` or `Intel / x86_64`), verify its SHA-256 checksum, and drag **OpenAutomate Local Agent.app** into `/Applications`.
2. Because the initial package is unsigned and unnotarized, macOS Gatekeeper will warn that the developer cannot be verified.
3. **Standard approval procedure (where permitted):**
   - Try opening **OpenAutomate Local Agent.app** once so macOS records the attempt.
   - Open **System Settings → Privacy & Security**, scroll to **Security**, review the notice for **OpenAutomate Local Agent**, and click **Open Anyway**, then authenticate with your macOS password or Touch ID.
4. **Managed device limitation:** On organization-managed Macs (MDM), IT security policies may block Gatekeeper overrides and prevent unsigned apps from running.

#### Windows SmartScreen & Smart App Control
1. Download the `.msi` installer, verify its SHA-256 checksum, and double-click to install (per-user under `%LOCALAPPDATA%\OpenAutomate Local Agent\`).
2. Because the initial package is unsigned, **Microsoft Defender SmartScreen** may display *"Windows protected your PC"*.
3. **Standard approval procedure (where permitted):** Click **More info**, verify the filename and SHA-256 you checked, and click **Run anyway**. Do **not** disable SmartScreen or antivirus globally.
4. **Windows 11 Smart App Control limitation:** On Windows 11 PCs with **Smart App Control** enabled in enforcement mode, Windows may block unsigned installers without offering a **Run anyway** option.

#### Linux (`.deb`)
- The initial `.deb` package is unsigned (no GPG signature) and relies on HTTPS download + mandatory **SHA-256** checksum verification (`sha256sum`).
- Installing and removing system packages via `dpkg` / `apt` requires administrative (`sudo`) privileges.

---

## 4. Install & Provision Browsers

### macOS (`.dmg`)
1. Open the downloaded `.dmg` file and drag **OpenAutomate Local Agent.app** into **Applications**.
2. Approve the first launch via **System Settings → Privacy & Security → Open Anyway** if prompted by Gatekeeper.
3. Provision Playwright Chromium (or `--all` for Chromium, Firefox, and WebKit):
   ```bash
   "/Applications/OpenAutomate Local Agent.app/Contents/MacOS/OpenAutomate Local Agent" install-browsers
   ```

### Windows (`.msi`)
1. Double-click the downloaded `.msi` file (if SmartScreen prompts and your policy permits it, click **More info → Run anyway**). It installs per-user under `%LOCALAPPDATA%\OpenAutomate Local Agent\`.
2. Provision Playwright browsers:
   ```bat
   "%LOCALAPPDATA%\OpenAutomate Local Agent\OpenAutomate Local Agent.exe" install-browsers
   ```

### Linux (`.deb`)
1. Verify SHA-256, then install the package and resolve system library dependencies (`sudo` required):
   ```bash
   sha256sum -c openautomate-local-agent-*-linux-x86_64.deb.sha256
   sudo dpkg -i openautomate-local-agent-*-linux-x86_64.deb
   sudo apt-get install -f
   ```
2. Provision Playwright browsers:
   ```bash
   /opt/openautomate-local-agent/bin/openautomate-local-agent install-browsers
   ```

---

## 5. Using the OpenAutomate Local Agent Desktop GUI

For routine setup, pairing, browser provisioning, monitoring, and troubleshooting, you can use the **OpenAutomate Local Agent** desktop application instead of typing terminal commands:

1. **First-Run Overview:** Launch **OpenAutomate Local Agent**. The **Overview** screen displays your agent status, version, connection state, last heartbeat, browser readiness, and a **Getting Started Checklist**.
2. **Connect / Pair Computer:**
   - Open **Developer Settings → Local Agents → Add Local Agent** in the OpenAutomate web app and copy your one-time pairing token (`oap_...`).
   - In the desktop app, go to **Connect / Pair**, enter your **OpenAutomate Server URL** (and optional Computer Display Name), paste the pairing token, and click **Connect Computer**.
   - The token is used once to register your machine and cleared from memory immediately.
3. **Provision Browsers:** Open **Browsers** in the desktop app to view **Chromium**, **Firefox**, and **WebKit** readiness (`Installed`, `Missing`, `Provisioning`, `Failed`) and click **Install Chromium** or **Install All Browsers**.
4. **Agent Controls:** Open **Agent Controls** to **Start Agent**, **Stop Agent**, **Restart Agent**, or **Refresh Status**. Closing the desktop window leaves an active background agent running so scheduled or interactive tests are not interrupted.
5. **Settings & Diagnostics:**
   - Use **Settings** to configure your Control Plane URL, Computer Display Name, Light/Dark theme, login startup (`macOS`/`Windows`), and diagnostic log level (no secrets are ever shown).
   - Use **Diagnostics** to inspect state-directory health, credential-store readiness, masked recent errors, suggested fixes, and **Export Redacted Diagnostics** (pairing tokens, credentials, and headers are never exported).

---

## 5B. CLI & Advanced / Headless Setup

The Desktop GUI and CLI operate the **exact same** Local Agent daemon and state directory (`~/.openautomate-local-agent` on macOS/Linux, `%LOCALAPPDATA%\OpenAutomate\LocalAgent` on Windows). You can start the daemon from the CLI and attach the GUI later, or start from the GUI and run CLI `status`/`doctor` checks without starting a duplicate daemon.

Bundled daemon CLI paths inside the desktop installation:
- **macOS:** `"/Applications/OpenAutomate Local Agent.app/Contents/Resources/daemon/OpenAutomate Local Agent.app/Contents/MacOS/OpenAutomate Local Agent"`
- **Windows:** `"%LOCALAPPDATA%\Programs\OpenAutomate Local Agent\resources\daemon\OpenAutomate Local Agent.exe"` (or `%LOCALAPPDATA%\OpenAutomate Local Agent\...`)
- **Linux:** `"/opt/OpenAutomate Local Agent/resources/daemon/bin/openautomate-local-agent"`

1. In OpenAutomate, go to **Developer Settings → Local Agents** and click **Add Local Agent** to generate a one-time pairing token (`oap_...`).
2. Run `pair` using `<agent>` (your platform's bundled daemon binary above):
   ```bash
   <agent> pair --token=oap_... --server=https://your-openautomate-host
   ```
   *(On headless Linux servers without a desktop keyring, add `--credential-store=encrypted-file` so credentials persist across restarts.)*
3. Start the daemon (`<agent> start`) and verify it appears **Online** in **Developer Settings → Local Agents** (or in the Desktop GUI).

> **Optional Background Service:** Packaged helper scripts (`install-launchagent.sh` on macOS, `install-startup-task.ps1` on Windows, `install-systemd-user.sh` on Linux) are included in the packaging scripts if you want automatic login startup.

---

## 6. Run Your First Test on "My Local PC"

1. Open any **Test Case** or **Test Suite** in OpenAutomate.
2. Open the execution target selector and choose **My Local PC** (select your specific paired machine if multiple are online).
3. Click **Execute**. The browser runs locally on your machine, and live progress, screenshots, console logs, and final results stream back to the OpenAutomate web UI.

---

## 7. Health Checks, Unpairing & Uninstalling

Replace `<agent>` with your platform's executable path:
- `<agent> doctor` — checks Java runtime, local state directory (`~/.openautomate-local-agent` on macOS/Linux or `%LOCALAPPDATA%\OpenAutomate\LocalAgent` on Windows), credential store availability, and Playwright browser readiness.
- `<agent> status` — shows pairing status, server URL, and local identity state.
- `<agent> version` — prints the agent and protocol version.
- `<agent> unpair` — clears local credentials and identity state on this computer.

### Revoking Access from the Web UI
1. Open **Developer Settings → Local Agents**.
2. Click **Revoke Access** on the agent card and confirm.
   The Control Plane immediately revokes its authorization and cancels any active execution on that machine.

### Uninstalling Cleanly
- **macOS:** Run the packaged `uninstall-macos.sh` script (if present) or remove `/Applications/OpenAutomate Local Agent.app` and `~/.openautomate-local-agent`.
- **Windows:** Open **Settings → Apps → Installed apps → OpenAutomate Local Agent → Uninstall**, and optionally remove `%LOCALAPPDATA%\OpenAutomate\LocalAgent`.
- **Linux:** Run `sudo apt remove openautomate-local-agent` and optionally remove `~/.openautomate-local-agent`.

---

## 8. Troubleshooting

> **Security Reminder:** Never share pairing tokens (`oap_...`), access credentials, private keys, or raw authorization headers when requesting support.

### 1. Download manifest unavailable
- **What you see:** Error alert *"Could not load desktop installer list"* with a **Retry** button, or *"Desktop Installers (Not Published Yet)"*.
- **Likely causes:** Network interruption reaching `/api/v1/downloads/local-agent/manifest`, backend server restarting, or no installer bundle published in the server's distribution directory yet.
- **Recommended steps:** Click **Retry**, confirm your OpenAutomate web session is active, or use **Standalone JAR (Java 21+)** if installers are not yet published.
- **Provide to support:** Server URL, browser HTTP status/error text shown in the alert, and timestamp.

### 2. Missing platform installer
- **What you see:** Desktop Installers section loads, but your OS/architecture card is missing or *"No installers match the selected platform filter."*
- **Likely causes:** Partial release staging, active platform filter hiding other architectures, or an unsupported OS.
- **Recommended steps:** Click **All Platforms** (or **Show All Platforms**), verify the release channel badge, and check **Release Notes**.
- **Provide to support:** Agent version shown in UI, release channel badge, and your OS/architecture.

### 3. Unsupported operating system or architecture
- **What you see:** *"Your operating system could not be detected automatically"* banner or no native installer for your CPU architecture (for example, Linux ARM64 or Windows ARM64).
- **Likely causes:** Native desktop installers are currently built for macOS (`arm64`, `x86_64`), Windows (`x86_64`), and Linux (`x86_64`).
- **Recommended steps:** Check whether your architecture is supported or run via **Standalone JAR (Java 21+)** where Java 21 and Playwright support your platform.
- **Provide to support:** Output of `uname -a` (macOS/Linux) or `systeminfo` OS/Processor lines (Windows).

### 4. macOS architecture selection uncertainty
- **What you see:** Notice stating *"macOS CPU architecture cannot be detected reliably from your browser."*
- **Likely causes:** Standard browser user-agent strings on macOS do not reliably distinguish Apple Silicon from Intel Macs.
- **Recommended steps:** Open **Apple Menu → About This Mac**. Choose **macOS (Apple Silicon)** for M1/M2/M3/M4 chips or **macOS (Intel)** for Intel processors.
- **Provide to support:** Mac chip/processor type from **About This Mac** and installer filename downloaded.

### 5. Installation blocked by operating-system security
- **What you see:** macOS Gatekeeper (*"cannot be verified"*) or Windows SmartScreen (*"Windows protected your PC"*) prompt.
- **Likely causes:** Installing an **Unsigned Dev Build** (`DEVELOPMENT` channel) or a newly signed certificate without established reputation.
- **Recommended steps:** Verify the release channel badge and SHA-256 checksum first. For `DEVELOPMENT` builds only, follow **System Settings → Privacy & Security → Open Anyway** (macOS) or **More info → Run anyway** (Windows) as documented in Section 3.
- **Provide to support:** Installer filename, release channel badge, and whether SHA-256 matched.

### 6. Agent fails to start
- **What you see:** Process exits immediately after running `<agent> start`.
- **Likely causes:** Agent is not paired yet, another instance holds `agent.lock`, missing browser runtime, or corrupted state directory.
- **Recommended steps:** Run `<agent> doctor` and `<agent> status`. If unpaired, run `pair` first. Check terminal logs for lock or browser errors.
- **Provide to support:** Redacted `<agent> doctor` and `<agent> version` output and startup error message (without tokens).

### 7. Agent does not appear online
- **What you see:** Agent stays **Offline** in **Developer Settings → Local Agents** after pairing.
- **Likely causes:** Only `pair` was run without `start`, outbound HTTPS/HTTP access to the OpenAutomate server is blocked by firewall/proxy, or the process stopped.
- **Recommended steps:** Run `<agent> start` and keep it running, confirm `--server=...` matches your OpenAutomate URL, and test network reachability to the server.
- **Provide to support:** Agent display name (not tokens), `<agent> status` output, and server base URL.

### 8. Pairing token expired
- **What you see:** Countdown shows `Expired` in the modal, or CLI reports pairing token invalid/expired.
- **Likely causes:** Pairing tokens are short-lived and single-use.
- **Recommended steps:** Click **Generate New Token** in the **Add Local Agent** modal and run the updated `pair` command immediately.
- **Provide to support:** Approximate delay between token generation and running `pair`.

### 9. Pairing authentication failure
- **What you see:** `pair` fails with HTTP 401/403 or server rejection.
- **Likely causes:** Token already used once, wrong `--server=` URL, clock skew, or server-side revocation.
- **Recommended steps:** Generate a fresh token, verify the exact `--server=` URL, and if the machine was previously paired, run `<agent> unpair` before pairing again.
- **Provide to support:** HTTP status code and error message (never paste the `oap_...` token).

### 10. Credential storage failure
- **What you see:** Error accessing Keychain (macOS), Credential Manager (Windows), or Secret Service (Linux), or credentials lost after restart on headless Linux.
- **Likely causes:** Locked macOS Keychain, headless Linux without D-Bus/Secret Service falling back to ephemeral memory, or restricted permissions on the state directory.
- **Recommended steps:** Run `<agent> doctor` to inspect credential store status. On headless Linux, pass `--credential-store=encrypted-file` when pairing and starting.
- **Provide to support:** OS version, desktop vs headless environment, and `<agent> doctor` credential-store line.

### 11. Agent disconnects during execution
- **What you see:** Execution stops or transitions to failed/recovered after ~120 seconds when the agent goes offline.
- **Likely causes:** Computer went to sleep, VPN/network dropped, or the `start` process was closed mid-run.
- **Recommended steps:** Keep the computer awake and connected to the network while tests run, then restart `<agent> start`.
- **Provide to support:** Execution ID, approximate disconnect time, and redacted agent log lines.

### 12. Browser provisioning failure
- **What you see:** `install-browsers` fails or reports network/download error.
- **Likely causes:** Proxy/firewall blocking Playwright CDN downloads, insufficient disk space, or partial browser cache.
- **Recommended steps:** Check free disk space and internet/proxy access, then rerun `<agent> install-browsers` (or `<agent> install-browsers --browsers=chromium`).
- **Provide to support:** OS/architecture and the exact `install-browsers` error output.

### 13. Missing browser system dependencies
- **What you see:** Browser launch fails on Linux (especially WebKit or Chromium) with missing shared library errors (`libicu...`, `libwayland...`, etc.).
- **Likely causes:** Required OS libraries are not installed on a minimal/headless Linux host.
- **Recommended steps:** Install the missing system packages required by Playwright for your Linux distribution, then verify with `<agent> doctor`.
- **Provide to support:** Linux distribution/version and the missing library names from the error.

### 14. Execution timeout
- **What you see:** Step or test execution times out while running on **My Local PC**.
- **Likely causes:** Target `localhost`/VPN app is unreachable from your PC, slow page load, or modal/dialog blocking interaction.
- **Recommended steps:** Confirm the target URL opens in a browser on the same PC, check VPN connection, and review captured screenshots/logs in the OpenAutomate execution view.
- **Provide to support:** Execution ID, failed step number, and screenshot/error summary.

### 15. Another agent process already running
- **What you see:** Startup fails because `agent.lock` in the state directory is already held.
- **Likely causes:** An existing Local Agent process or background service (`launchd` / `systemd` / Scheduled Task) is already running.
- **Recommended steps:** Stop the existing process or background service before starting a new instance. Never delete `agent.lock` while an agent is running.
- **Provide to support:** Output of process listing (`ps` / Task Manager) showing existing Local Agent processes.

### 16. Re-pairing and revocation
- **What you see:** Agent returns unauthorized after **Revoke Access** in the web UI, or refuses to overwrite an existing local identity.
- **Likely causes:** Revocation permanently invalidates that machine's credentials; local identity files remain until cleared.
- **Recommended steps:** Run `<agent> unpair` on the computer, then open **Developer Settings → Local Agents → Add Local Agent** to pair fresh.
- **Provide to support:** Agent display name and `<agent> status` output after `unpair`.
