# OpenAutomate — AlmaLinux 10 Multi-Worker Grid Deployment & Configuration Guide

> **Scope**: Authoritative, production-grade deployment and operations guide for deploying **OpenAutomate Standalone Worker Daemons** across **AlmaLinux 10 (x86_64 / aarch64)**.  
> **Architecture**: Distributed Execution Grid (Milestone 11) with Spring Boot Control Plane, PostgreSQL transactional task queue (`SKIP LOCKED`), and autonomous Java worker daemons running Playwright browser automation engines.

---

## 1. Grid Topology & Multi-Worker Model

OpenAutomate Milestone 11 decouples browser automation from the Control Plane via independent worker daemons. Each worker daemon:
- Is a standalone Java 17 process executing `openautomate-worker.jar`.
- Operates under dedicated non-root user `openautomate-worker`.
- Communicates **strictly outbound** over HTTPS to the Control Plane API (`/api/v1/grid/workers/*`). No inbound ports or firewall exceptions are needed on worker VMs.
- Automatically discovers installed browser engines (Chromium, Firefox, WebKit) and advertises capabilities during registration.
- Long-polls PostgreSQL via the Control Plane for tasks matching its advertised engines and available concurrency slots.
- Streams real-time step execution telemetry, status changes, and diagnostic artifacts (Playwright traces, screenshots, logs) to the Control Plane.

```
                  ┌─────────────────────────────────────────────────────────┐
                  │          Control Plane (AlmaLinux 10 / Nginx)           │
                  │   - Spring Boot Monolith (Tomcat 10 or Standalone)      │
                  │   - PostgreSQL 14+ (executions, dispatch queue, leases) │
                  └───────────────────────────▲─────────────────────────────┘
                                              │
                              Outbound HTTPS (Port 443 / 8080)
                      [Register, Heartbeat, Poll, Telemetry, Upload]
                                              │
         ┌────────────────────────────────────┼────────────────────────────────────┐
         │                                    │                                    │
         ▼                                    ▼                                    ▼
┌──────────────────────────┐       ┌──────────────────────────┐       ┌──────────────────────────┐
│  Worker Daemon 1 (Alma)  │       │  Worker Daemon 2 (Alma)  │       │  Worker Daemon N (Alma)  │
│  - Host: worker-vm-01    │       │  - Host: worker-vm-02    │       │  - Host: worker-vm-03    │
│  - Engines: CHROMIUM     │       │  - Engines: FIREFOX      │       │  - Engines: WEBKIT       │
│  - Slots: 4 concurrent   │       │  - Slots: 2 concurrent   │       │  - Slots: 2 concurrent   │
│  - User: openautomate    │       │  - User: openautomate    │       │  - User: openautomate    │
└──────────────────────────┘       └──────────────────────────┘       └──────────────────────────┘
```

---

## 2. AlmaLinux 10 Host Preparation & Native Dependencies

Playwright requires specific native shared libraries and font rendering engines to run Chromium, Firefox, and WebKit headlessly or headed on Enterprise Linux.

### Step 2.1: System Update & OpenJDK 17 Installation
```bash
sudo dnf update -y
sudo dnf install -y java-17-openjdk java-17-openjdk-devel curl wget tar gzip
java -version
```

### Step 2.2: Install Native Browser Libraries on AlmaLinux 10
AlmaLinux 10 utilizes `dnf` with the `BaseOS`, `AppStream`, and `CRB` (CodeReady Builder) repositories. Enable CRB and install native dependencies:

```bash
# Enable CodeReady Builder for additional multimedia & font libraries
sudo dnf config-manager --set-enabled crb

# Install core shared libraries required by Chromium, Firefox & WebKit
sudo dnf install -y \
    alsa-lib \
    atk \
    at-spi2-atk \
    at-spi2-core \
    cairo \
    cups-libs \
    dbus-libs \
    expat \
    fontconfig \
    freetype \
    gtk3 \
    libdrm \
    libepoxy \
    libevent \
    libffi \
    libgcc \
    libjpeg-turbo \
    libpng \
    libstdc++ \
    libvpx \
    libwebp \
    libX11 \
    libX11-xcb \
    libxcb \
    libXcomposite \
    libXcursor \
    libXdamage \
    libXext \
    libXfixes \
    libXi \
    libxkbcommon \
    libxkbcommon-x11 \
    libXrandr \
    libXrender \
    libXtst \
    mesa-libgbm \
    nss \
    nspr \
    pango \
    systemd-libs \
    zlib

# Install TrueType and Unicode fonts for proper headless page rendering
sudo dnf install -y \
    google-noto-sans-fonts \
    google-noto-serif-fonts \
    google-noto-sans-cjk-ttc-fonts \
    dejavu-sans-fonts \
    dejavu-serif-fonts \
    dejavu-sans-mono-fonts \
    liberation-sans-fonts \
    liberation-serif-fonts \
    liberation-mono-fonts

# Refresh font cache
sudo fc-cache -fv
```

---

## 3. Worker User & Directory Layout

To enforce strict least-privilege security, worker daemons run under an isolated system user with no interactive shell access.

```bash
# Create dedicated system group and user
sudo useradd -r -s /sbin/nologin -d /opt/openautomate/worker -m -c "OpenAutomate Worker Daemon" openautomate-worker

# Setup directory structure
sudo mkdir -p /opt/openautomate/worker/bin
sudo mkdir -p /etc/openautomate/worker
sudo mkdir -p /var/log/openautomate/worker
sudo mkdir -p /data/open-automate/worker/playwright-browsers
sudo mkdir -p /data/open-automate/worker/temp

# Assign ownership and permissions
sudo chown -R openautomate-worker:openautomate-worker /opt/openautomate/worker
sudo chown -R openautomate-worker:openautomate-worker /etc/openautomate/worker
sudo chown -R openautomate-worker:openautomate-worker /var/log/openautomate/worker
sudo chown -R openautomate-worker:openautomate-worker /data/open-automate/worker
sudo chmod 750 /opt/openautomate/worker /etc/openautomate/worker /data/open-automate/worker
```

---

## 4. Playwright Browser Installation

Playwright browser binaries must be downloaded to the centralized browser cache path (`PLAYWRIGHT_BROWSERS_PATH=/data/open-automate/worker/playwright-browsers`).

### Method: Download Browsers via Playwright CLI
Copy `openautomate-worker.jar` to `/opt/openautomate/worker/openautomate-worker.jar`. Run the Playwright driver installer under the `openautomate-worker` user:

```bash
sudo -u openautomate-worker PLAYWRIGHT_BROWSERS_PATH=/data/open-automate/worker/playwright-browsers \
  java -Dloader.main=com.microsoft.playwright.CLI -jar /opt/openautomate/worker/openautomate-worker.jar install
```

Alternatively, to install only specific browser engines (e.g. on specialized workers):
```bash
# Install Chromium only:
sudo -u openautomate-worker PLAYWRIGHT_BROWSERS_PATH=/data/open-automate/worker/playwright-browsers \
  java -Dloader.main=com.microsoft.playwright.CLI -jar /opt/openautomate/worker/openautomate-worker.jar install chromium

# Install Firefox only:
sudo -u openautomate-worker PLAYWRIGHT_BROWSERS_PATH=/data/open-automate/worker/playwright-browsers \
  java -Dloader.main=com.microsoft.playwright.CLI -jar /opt/openautomate/worker/openautomate-worker.jar install firefox

# Install WebKit only:
sudo -u openautomate-worker PLAYWRIGHT_BROWSERS_PATH=/data/open-automate/worker/playwright-browsers \
  java -Dloader.main=com.microsoft.playwright.CLI -jar /opt/openautomate/worker/openautomate-worker.jar install webkit
```

Verify installed browser binaries:
```bash
ls -la /data/open-automate/worker/playwright-browsers/
```

---

## 5. Multi-Worker Systemd Unit Template

For production resilience and scalable density on multi-core servers, we use a systemd **instantiated service template** (`openautomate-worker@.service`). This allows running multiple worker instances (e.g. `openautomate-worker@1.service`, `openautomate-worker@2.service`) on a single VM with independent configuration and resource isolation.

### Step 5.1: Create Unit Template `/etc/systemd/system/openautomate-worker@.service`

```ini
[Unit]
Description=OpenAutomate Distributed Execution Worker (Instance %i)
Documentation=https://github.com/openautomate/openautomate
After=network.target network-online.target
Wants=network-online.target

[Service]
Type=simple
User=openautomate-worker
Group=openautomate-worker

# Instance-specific environment configuration file
EnvironmentFile=/etc/openautomate/worker/worker-%i.env

WorkingDirectory=/opt/openautomate/worker
ExecStart=/usr/bin/java \
    -Xms256m \
    -Xmx1536m \
    -XX:+UseG1GC \
    -XX:+ExitOnOutOfMemoryError \
    -Djava.awt.headless=true \
    -Dopenautomate.worker.instance-id=%i \
    -jar /opt/openautomate/worker/openautomate-worker.jar

# Graceful termination: SIGTERM gives worker time to finish or release claims
KillSignal=SIGTERM
TimeoutStopSec=35
Restart=on-failure
RestartSec=10

# Security and resource limits
LimitNOFILE=65536
LimitNPROC=4096
TasksMax=4096
PrivateTmp=true
ProtectSystem=strict
ProtectHome=true
ReadWritePaths=/var/log/openautomate/worker /data/open-automate/worker /opt/openautomate/worker

# Logging
StandardOutput=journal
StandardError=journal
SyslogIdentifier=openautomate-worker-%i

[Install]
WantedBy=multi-user.target
```

### Step 5.2: Create Instance Configurations

Create configuration for **Worker Instance 1** (`/etc/openautomate/worker/worker-1.env`):
```bash
sudo tee /etc/openautomate/worker/worker-1.env << 'EOF'
# OpenAutomate Worker 1 Configuration
JAVA_HOME=/usr/lib/jvm/java-17-openjdk
PLAYWRIGHT_BROWSERS_PATH=/data/open-automate/worker/playwright-browsers
OPENAUTOMATE_TEMP_DIR=/data/open-automate/worker/temp/w1

# Control Plane Connectivity
OPENAUTOMATE_WORKER_CONTROL_PLANE_URL=https://egov-oam.pune.cdac.in
OPENAUTOMATE_WORKER_BOOTSTRAP_TOKEN=oa-worker-bootstrap-secret-change-me

# Identity & Sizing
OPENAUTOMATE_WORKER_ID=worker-alma10-01
OPENAUTOMATE_WORKER_MAX_CONCURRENCY=4
OPENAUTOMATE_WORKER_POLL_INTERVAL_SECONDS=3
OPENAUTOMATE_WORKER_HEARTBEAT_INTERVAL_SECONDS=10

# Optional custom routing labels (comma-separated)
OPENAUTOMATE_WORKER_LABELS=linux,almalinux10,standard
EOF
```

Create configuration for **Worker Instance 2** (`/etc/openautomate/worker/worker-2.env`):
```bash
sudo tee /etc/openautomate/worker/worker-2.env << 'EOF'
# OpenAutomate Worker 2 Configuration
JAVA_HOME=/usr/lib/jvm/java-17-openjdk
PLAYWRIGHT_BROWSERS_PATH=/data/open-automate/worker/playwright-browsers
OPENAUTOMATE_TEMP_DIR=/data/open-automate/worker/temp/w2

# Control Plane Connectivity
OPENAUTOMATE_WORKER_CONTROL_PLANE_URL=https://egov-oam.pune.cdac.in
OPENAUTOMATE_WORKER_BOOTSTRAP_TOKEN=oa-worker-bootstrap-secret-change-me

# Identity & Sizing
OPENAUTOMATE_WORKER_ID=worker-alma10-02
OPENAUTOMATE_WORKER_MAX_CONCURRENCY=2
OPENAUTOMATE_WORKER_POLL_INTERVAL_SECONDS=3
OPENAUTOMATE_WORKER_HEARTBEAT_INTERVAL_SECONDS=10

# Optional custom routing labels (comma-separated)
OPENAUTOMATE_WORKER_LABELS=linux,almalinux10,high-memory
EOF
```

### Step 5.3: Configuration Binding & Dynamic Browser Capability Detection

#### Spring Boot Environment-Variable Binding
Worker configuration properties are mapped to the Spring Boot `@ConfigurationProperties(prefix = "openautomate.worker")` bean (`WorkerProperties.java`). Under Spring Boot relaxed binding rules, uppercase environment variables with underscores map directly to property fields:

| Environment Variable | Property Field | Type | Default Value | Description |
| :--- | :--- | :--- | :--- | :--- |
| `OPENAUTOMATE_WORKER_WORKER_ID` | `workerId` | String | `worker-<host>-<uuid8>` | Unique worker identifier. |
| `OPENAUTOMATE_WORKER_CONTROL_PLANE_URL` | `controlPlaneUrl` | String | `http://localhost:8080` | HTTPS URL of the Control Plane. |
| `OPENAUTOMATE_WORKER_BOOTSTRAP_TOKEN` | `bootstrapToken` | String | *(None)* | Shared secret for initial registration. |
| `OPENAUTOMATE_WORKER_MAX_CONCURRENCY` | `maxConcurrency` | int | `2` (Min: 1, Max: 64) | Maximum concurrent test sessions on this worker. |
| `OPENAUTOMATE_WORKER_POLL_INTERVAL_SECONDS` | `pollIntervalSeconds` | int | `2` | Interval between queue poll attempts (in seconds). |
| `OPENAUTOMATE_WORKER_HEARTBEAT_INTERVAL_SECONDS`| `heartbeatIntervalSeconds` | int | `5` | Lease renewal heartbeat interval (in seconds). |
| `OPENAUTOMATE_WORKER_POLL_ENABLED` | `pollEnabled` | boolean | `true` | Enables or disables task polling. |
| `OPENAUTOMATE_WORKER_KEEP_ALIVE` | `keepAlive` | boolean | `true` | Keeps daemon waiting for tasks after handshake. |
| `OPENAUTOMATE_WORKER_LABELS` | `labels` | List\<String\> | `[]` | Comma-separated labels for targeted dispatch. |
| `OPENAUTOMATE_WORKER_HTTP_CONNECT_TIMEOUT_SECONDS` | `http.connectTimeoutSeconds` | int | `10` | HTTP connect timeout (in seconds). |
| `OPENAUTOMATE_WORKER_HTTP_READ_TIMEOUT_SECONDS` | `http.readTimeoutSeconds` | int | `30` | HTTP read/response timeout (in seconds). |
| `OPENAUTOMATE_WORKER_TLS_TRUST_ALL_CERTIFICATES` | `tls.trustAllCertificates` | boolean | `false` | Disable for production; use custom truststore. |
| `OPENAUTOMATE_WORKER_TLS_TRUST_STORE_PATH` | `tls.trustStorePath` | String | *(None)* | Path to PKCS12 / JKS truststore. |
| `OPENAUTOMATE_WORKER_TLS_TRUST_STORE_PASSWORD` | `tls.trustStorePassword` | String | *(None)* | Password for custom truststore. |
| `OPENAUTOMATE_WORKER_ARTIFACTS_TRACE_ENABLED` | `artifacts.traceEnabled` | boolean | `true` | Capture and stream Playwright `trace.zip`. |
| `OPENAUTOMATE_WORKER_ARTIFACTS_SCREENSHOTS_ENABLED` | `artifacts.screenshotsEnabled`| boolean | `true` | Capture and stream step screenshots. |
| `OPENAUTOMATE_WORKER_ARTIFACTS_CONSOLE_LOGS_ENABLED` | `artifacts.consoleLogsEnabled`| boolean | `true` | Capture and stream browser console logs. |

#### Dynamic Capability Detection (No Static Config Needed)
Browser capabilities are **NOT** configured through static property lists. Instead, the autonomous daemon dynamically probes the local execution environment on startup via `WorkerCapabilityDetector`:
1. **Directory Discovery**: Probes `$PLAYWRIGHT_BROWSERS_PATH` (or default `~/.cache/ms-playwright`) for installed browser binaries (`chromium-*`, `firefox-*`, `webkit-*`).
2. **Runtime Verification**: For each candidate engine, launches a real headless browser instance via `Playwright.create()`.
3. **Verified Advertisement**: A browser capability (`CHROMIUM`, `FIREFOX`, `WEBKIT`) is registered and advertised to the Control Plane **only if its executable launches successfully in headless mode on the worker host**.
4. **Targeting via Labels**: If specific worker nodes should only handle certain workloads, assign custom labels via `OPENAUTOMATE_WORKER_LABELS` and target them during test or suite dispatch.

Set permissions on environment files:
```bash
sudo chmod 600 /etc/openautomate/worker/worker-*.env
sudo chown openautomate-worker:openautomate-worker /etc/openautomate/worker/worker-*.env
```

---

## 6. Managing Worker Lifecycle

### Step 6.1: Start and Enable Workers
```bash
# Reload systemd configuration
sudo systemctl daemon-reload

# Enable and start Worker Instance 1 & 2
sudo systemctl enable --now openautomate-worker@1
sudo systemctl enable --now openautomate-worker@2

# Check status
sudo systemctl status openautomate-worker@1
sudo systemctl status openautomate-worker@2
```

### Step 6.2: View Real-Time Worker Logs
```bash
# Tail journal logs for Worker 1
sudo journalctl -u openautomate-worker@1 -f

# Tail journal logs for all worker instances
sudo journalctl -u 'openautomate-worker@*' -f
```

---

## 7. Zero-Downtime Operations & Administrative Draining

To perform OS maintenance, upgrade browser versions, or deploy new worker code without interrupting active tests:

1. **Drain Worker via UI or API**:
   - Navigate to **Admin Console** -> **Grid Workers** (`/admin/grid/workers`).
   - Click **Drain** next to the target worker (e.g. `worker-alma10-01`).
   - The Control Plane marks the worker `DRAINING`. No new task claims will be awarded to this worker.
   - Any currently active step executions continue until normal completion.
2. **Verify Concurrency Drained**:
   - Check the **Slot Utilization** in the dashboard. Once active concurrency reaches `0`, stop the service:
   ```bash
   sudo systemctl stop openautomate-worker@1
   ```
3. **Apply Upgrades**:
   - Replace `/opt/openautomate/worker/openautomate-worker.jar` or update browser binaries.
4. **Restart & Resume**:
   ```bash
   sudo systemctl start openautomate-worker@1
   ```
   Upon starting, the new worker incarnation registers with `ONLINE` status and immediately resumes polling.

---

## 8. SELinux & Firewall Configuration on AlmaLinux 10

### 8.1 SELinux Policy
AlmaLinux 10 enforces SELinux by default in `Enforcing` mode. Ensure worker directories and browser binaries are properly labeled:

```bash
# Allow worker Java process to bind outbound network connections
sudo setsebool -P nis_enabled 1

# Label application and browser directories
sudo semanage fcontext -a -t bin_t '/opt/openautomate/worker(/.*)?'
sudo semanage fcontext -a -t var_log_t '/var/log/openautomate/worker(/.*)?'
sudo semanage fcontext -a -t usr_t '/data/open-automate/worker(/.*)?'

sudo restorecon -Rv /opt/openautomate/worker
sudo restorecon -Rv /var/log/openautomate/worker
sudo restorecon -Rv /data/open-automate/worker
```

### 8.2 Firewalld
Because worker daemons only make **outbound connections** to the Control Plane HTTPS port (443), no inbound firewalld ports need to be opened on worker hosts.

---

## 9. Troubleshooting & Diagnostics

| Symptom | Probable Cause | Verification & Remediation |
| :--- | :--- | :--- |
| **Worker fails to register (401/403)** | Invalid bootstrap token | Verify `OPENAUTOMATE_WORKER_BOOTSTRAP_TOKEN` in `worker-1.env` matches `openautomate.grid.worker-bootstrap-token` in Control Plane `application.properties`. |
| **Playwright crashes with missing `.so`** | Missing Linux GUI shared library | Run `sudo ldd ~/.cache/ms-playwright/chromium-*/chrome-linux/chrome` to identify missing shared libraries. Install missing packages with `sudo dnf install <lib>`. |
| **Fonts render as rectangles ("tofu")** | Missing TrueType / CJK fonts | Install `google-noto-*-fonts` and `dejavu-*-fonts` as specified in Section 2.2, then run `sudo fc-cache -fv`. |
| **Tasks stuck in QUEUED state** | Engine mismatch or missing binary | Check **Dispatch Queue** (`/admin/grid/queue`). If task requires `WEBKIT` and no active worker advertises `WEBKIT`, task remains queued. Ensure Playwright WebKit is installed and launchable on worker nodes under `PLAYWRIGHT_BROWSERS_PATH` (e.g. `mvn exec:java -e -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="install --with-deps webkit"`). |
| **Worker fenced (`StaleWorkerFencedException`)** | High host CPU or lease timeout | Check system load on worker VM. If CPU is throttled, increase worker VM vCPUs or adjust `openautomate.grid.lease-duration-seconds` on Control Plane. |

