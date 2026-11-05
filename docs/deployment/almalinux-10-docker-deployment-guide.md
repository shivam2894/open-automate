# OpenAutomate — AlmaLinux 10 Docker Deployment Guide
## Complete Guide to Dockerizing Workers, Control Plane & Persistent Storage (`/data/open-automate`)

> **Target OS**: AlmaLinux 10 (x86_64 / aarch64)  
> **Runtime**: Docker CE + Docker Compose (v2)  
> **Architecture**: Modular Monolith Control Plane + Decoupled Playwright Browser Workers (Chromium, Firefox, WebKit)  
> **Authoritative Volume**: `/data/open-automate`  

---

## 1. What Did We Do in Milestones 10 & 11? (The Modular Monolith Explained)

If you followed the development of Milestones 10 and 11, the architecture evolved from a traditional single-server app into a **Modular Monolith with a Decoupled Distributed Execution Grid**. Here is what was built and why.

### 1.1 The Problem Before Milestones 10 & 11
In early stages (Stages 0–8), OpenAutomate ran as a single process. When an engineer clicked "Run Test", the backend web server launched a headless browser (Chromium) directly on the backend server.
- **Resource Starvation**: Headless Chromium consumes 300MB–800MB RAM and significant CPU per tab. Running 5–10 concurrent tests on the server caused CPU spikes, frozen web sessions, and out-of-memory (OOM) crashes.
- **Single Point of Failure**: If a browser tab crashed or hung the host OS kernel, the entire web application and API died.
- **Browser Incompatibilities on Enterprise Linux**: AlmaLinux 10 / RHEL 10 is an enterprise server OS. It intentionally strips out desktop multimedia and rendering packages (`libgstreamer`, `libasound2`, WebKit graphics) needed by real browsers.

```
[ BEFORE: Monolithic Execution ]
User Browser ──> [ Spring Boot Web Server ]
                       │
                       ├─ Launches Headless Chromium (Heavy RAM & CPU!)
                       ├─ Database Queries
                       └─ Serves Web UI (Freezes under test load)
```

---

### 1.2 What Milestone 10 Did: Clustered High-Availability Control Plane
Milestone 10 transformed the backend into a **multi-node cluster**:
- Multiple Spring Boot backend servers can run simultaneously behind a load balancer.
- **PostgreSQL Advisory Locks for Leader Election**: One node is elected as the "Scheduler Leader" (`ClusterSchedulerLeaderService`) to trigger time-scheduled test suites so tests are never triggered twice.
- **Zero-Downtime Failover**: If the leader node reboots or crashes, a secondary node automatically acquires the leader lock within 10 seconds.

---

### 1.3 What Milestone 11 Did: Decoupled Distributed Execution Grid
Milestone 11 completed the transformation by **completely extracting browser execution out of the web server**:
1. **The Control Plane (The Modular Monolith)**:
   - Remains a single, robust Spring Boot application managing users, authentication, projects, Git repositories, object repositories, test suites, and audit logs.
   - It **never launches browsers anymore**. Instead, it manages an asynchronous execution queue in PostgreSQL (`execution_dispatch_queue`).
2. **Standalone Worker Daemons (`openautomate-worker.jar`)**:
   - A lightweight Java daemon that runs anywhere (on the same VM, in Docker containers, or across different physical machines).
   - Has **zero direct access to the database** and requires **zero incoming network ports**.
   - Workers connect *outbound* to the Control Plane over HTTP/HTTPS, register their capabilities (OS, CPU, supported browsers), and pull tasks using high-speed, race-free PostgreSQL `SKIP LOCKED` queries.
   - When assigned a task, the worker launches Playwright, executes the test steps, captures screenshots and execution traces (`trace.zip`), and streams them back over HTTP to the Control Plane.
3. **Fencing & Resilience (Phase 11F)**:
   - If a worker crashes or drops off the network, the Control Plane's Recovery Sweeper re-queues the test for another worker and increments the generation token ($N \to N+1$), preventing stale "zombie" workers from corrupting test results.

```
[ AFTER: Modular Monolith + Distributed Grid ]

                     ┌──────────────────────────────┐
                     │   User Browser / Frontend    │
                     └──────────────┬───────────────┘
                                    │ HTTP / Port 8080 (or 443)
                                    ▼
                     ┌──────────────────────────────┐
                     │   OpenAutomate Control Plane │
                     │      (Modular Monolith)      │
                     └───────┬──────────────┬───────┘
                             │              │
                   PostgreSQL│              │ HTTP REST / Upload Streaming
               (SKIP LOCKED) │              │ (Workers pull jobs via HTTP)
                             ▼              ▼
                     ┌──────────────┐   ┌───────────────────────────────┐
                     │  PostgreSQL  │   │     Docker Grid Workers       │
                     │  16 Database │   │  ┌─────────────────────────┐  │
                     └──────────────┘   │  │ worker-chromium (Port 0)│  │
                                        │  ├─────────────────────────┤  │
                                        │  │ worker-firefox  (Port 0)│  │
                                        │  ├─────────────────────────┤  │
                                        │  │ worker-webkit   (Port 0)│  │
                                        │  └─────────────────────────┘  │
                                        └───────────────────────────────┘
```

---

## 2. Can We Dockerize the Workers for the Three Browsers?

**YES! In fact, Docker is the strongly recommended, industry-standard way to run Playwright workers.**

### Why Dockerizing Workers is the Best Solution for AlmaLinux 10:
1. **Eliminates OS Dependency Headaches**: Microsoft publishes the official `mcr.microsoft.com/playwright/java:v1.48.0-noble` container image. This image comes with Ubuntu 24.04 LTS, OpenJDK 17/21, and **all three Playwright browsers (Chromium, Firefox, WebKit)** pre-installed and verified along with every required shared graphic/audio library. You do not need to install complex desktop RPMs on AlmaLinux 10.
2. **Resource Isolation**: You can set memory and CPU limits on each worker container, guaranteeing that a memory leak in WebKit or Chromium cannot crash the host VM.
3. **Independent Scaling**: If your team runs 80% of tests on Chromium and 20% on Firefox/WebKit, you can spin up 3 Chromium worker containers and 1 Firefox worker container.
4. **Clean Ephemeral State**: Containers restart cleanly without leaving orphan zombie browser processes on the host.

### The Two Deployment Strategies:
- **Strategy A: Dedicated Browser Workers (Recommended)**: Run 3 separate worker containers (`worker-chromium`, `worker-firefox`, `worker-webkit`), each advertising only that specific browser engine.
- **Strategy B: All-in-One Multi-Browser Worker**: Run a single worker container that has all 3 browsers enabled, handling whichever browser the test requests.

Both strategies are supported below.

---

## 3. Network Ports & Firewall Configuration

### 3.1 Inbound vs. Outbound Ports Table

| Component | Container Name | Inbound Listening Port | Outbound Ports Needed | Explanation |
| :--- | :--- | :---: | :---: | :--- |
| **Control Plane** | `openautomate-control-plane` | `8080/tcp` (or `80`/`443`) | Database (`5432`) | Serves Web UI & REST APIs. Needs to receive requests from users and workers. |
| **PostgreSQL** | `openautomate-postgres` | `5432/tcp` (Internal Docker network) | None | Bound strictly to internal Docker bridge network (`openautomate-net`). |
| **Worker (Chromium)** | `openautomate-worker-chromium` | **NONE (0 ports)** | `8080/tcp` (to Control Plane) | **Pull-based HTTP client.** Initiates outbound requests; never listens on a port. |
| **Worker (Firefox)** | `openautomate-worker-firefox` | **NONE (0 ports)** | `8080/tcp` (to Control Plane) | Pull-based HTTP client. Zero inbound attack surface. |
| **Worker (WebKit)** | `openautomate-worker-webkit` | **NONE (0 ports)** | `8080/tcp` (to Control Plane) | Pull-based HTTP client. Zero inbound attack surface. |

> [!IMPORTANT]
> **Workers do NOT need any inbound ports opened.** They connect *outbound* to the Control Plane. Even if you run 100 workers, you do not expose any container ports for them.

### 3.2 AlmaLinux 10 Host Firewall (`firewalld`) Commands
On your AlmaLinux 10 VM, you only need to open the port that human users access to reach OpenAutomate:

```bash
# Open port 8080 (if accessing Control Plane directly):
sudo firewall-cmd --permanent --add-port=8080/tcp

# If using Nginx / SSL on standard web ports:
sudo firewall-cmd --permanent --add-service=http
sudo firewall-cmd --permanent --add-service=https

# Reload firewall to apply rules
sudo firewall-cmd --reload

# Verify open ports
sudo firewall-cmd --list-all
```

---

## 4. Volume Mount Architecture (`/data/open-automate`)

The host directory `/data/open-automate` serves as the **Single Authoritative Persistent Storage Root**.

### 4.1 Subdirectory Layout on Host VM

```
/data/open-automate/
├── postgres/          <-- PostgreSQL database data cluster (tables, users, queues)
├── workspaces/        <-- Git repositories for test cases, object repos, suites
├── artifacts/         <-- Centralized execution outputs (traces, screenshots, logs)
├── logs/              <-- Control plane application & audit logs
├── data/              <-- Application state & project registry
└── downloads/         <-- Browser extension distribution package
```

### 4.2 Why Each Subdirectory Exists
- **`postgres/`**: Stores PostgreSQL database files. Survives container restarts and upgrades.
- **`artifacts/`**: When a worker finishes running Playwright steps, it streams `trace.zip` and screenshots over HTTP to the Control Plane. The Control Plane writes them to this persistent directory.
- **`workspaces/`**: All test definitions (YAML files) are versioned in Git repositories managed by JGit inside the Control Plane.
- **`logs/`**: Structured JSON/text application and audit logs viewable in the Admin Log Explorer.

### 4.3 Host Directory Creation, Permissions & AlmaLinux 10 SELinux Configuration (CRITICAL STEP)
AlmaLinux 10 enforces SELinux by default (`Enforcing`). If you mount host directories into Docker without setting the correct SELinux security context (`svirt_sandbox_file_t`), the containers will fail with **`Permission Denied`**. Additionally, the deployment directory `/opt/openautomate` must be owned by the deployment user so that CI/CD pipelines (or manual SSH transfers) can write `docker-compose.yml` and `.env` files without root permission errors.

Run the following commands once on the AlmaLinux 10 host VM before starting Docker:

```bash
# 1. Create the persistent root directory structure and deployment directory
sudo mkdir -p /data/open-automate/{postgres,workspaces,artifacts,logs,data,downloads}
sudo mkdir -p /opt/openautomate

# 2. Grant permissions
# - /data/open-automate writable subdirectories: owned by container application UID 1001 (openautomate)
sudo chown -R 1001:1001 /data/open-automate/{artifacts,workspaces,logs,data,downloads}
sudo chmod -R 775 /data/open-automate /opt/openautomate
sudo chown -R $USER:docker /opt/openautomate

# 3. Apply SELinux container volume context (svirt_sandbox_file_t)
sudo chcon -Rt svirt_sandbox_file_t /data/open-automate

# 4. Make SELinux label persistent across filesystem relabels and reboot
sudo semanage fcontext -a -t svirt_sandbox_file_t "/data/open-automate(/.*)?" 2>/dev/null || true
```

---

## 5. Step-by-Step Deployment on AlmaLinux 10 VM

### Step 1: Install Docker Engine, Compose & Buildx on AlmaLinux 10

Execute the following commands on the fresh AlmaLinux 10 VM:

```bash
# 1. Remove conflicting default Podman packages if present
sudo dnf remove -y podman buildah

# 2. Add the official Docker CE repository
sudo dnf config-manager --add-repo https://download.docker.com/linux/centos/docker-ce.repo

# 3. Install Docker Engine, CLI, Containerd, Buildx, and Docker Compose plugin
sudo dnf install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin

# 4. Enable and start Docker service
sudo systemctl enable --now docker

# 5. Add your deployment user (e.g. egov) to the docker group
sudo usermod -aG docker $USER
newgrp docker

# 6. Verify Docker, Compose, and Buildx installations
docker --version
docker compose version
docker buildx version
```

---

### Step 2: Configure SSH Authentication & SELinux Hardening (For Remote Access / CI/CD)

If deploying remotely via Jenkins, SSH, or CI/CD pipelines, configure passwordless SSH authentication and strict permissions on the AlmaLinux 10 VM:

```bash
# 1. Ensure the user's .ssh directory exists with strict permissions (700)
mkdir -p ~/.ssh
chmod 700 ~/.ssh

# 2. Ensure authorized_keys exists with strict read/write permissions (600)
touch ~/.ssh/authorized_keys
chmod 600 ~/.ssh/authorized_keys

# 3. Append your local PC / Jenkins public key into ~/.ssh/authorized_keys:
# cat ~/.ssh/your_deploy_key.pub >> ~/.ssh/authorized_keys

# 4. CRITICAL: Restore SELinux security context on the SSH directory
# (If keys are created or copied manually, SELinux may block SSH key authentication)
restorecon -R -v ~/.ssh

# 5. Verify from your client PC / Jenkins host that passwordless SSH works:
# ssh -i ~/.ssh/your_deploy_key <user>@<ALMALINUX_VM_IP> "docker ps"

# 6. OPTIONAL FOR AUTOMATION: Grant passwordless sudo to deployment user (e.g. egov)
# In non-interactive SSH automation, sudo will fail if it prompts for a password.
# To allow Jenkins to manage storage directories automatically without errors:
echo "$USER ALL=(ALL) NOPASSWD: ALL" | sudo tee /etc/sudoers.d/$USER
sudo chmod 440 /etc/sudoers.d/$USER
```

---

### Step 3: CI/CD Runner Setup (If Running Jenkins in a Docker Container)

If your Jenkins controller or agent runs inside a Docker container (Docker-out-of-Docker with mounted `/var/run/docker.sock`), run these one-time commands on the machine running Jenkins:

#### 1. Grant Docker Socket Access to the Jenkins Container
```bash
# Find the Jenkins container name or ID
docker ps

# Grant read/write access to the mounted docker.sock inside the Jenkins container:
docker exec -u 0 <jenkins_container_name> chmod 666 /var/run/docker.sock
```

#### 2. Install `docker-buildx` Plugin inside the Jenkins Container (If Missing)
If running `docker exec <jenkins_container> docker buildx version` returns `docker: unknown command: docker buildx`:
```bash
# 1. Create docker CLI plugin directory inside Jenkins container
docker exec -u 0 <jenkins_container_name> mkdir -p /usr/local/lib/docker/cli-plugins

# 2. Download official docker-buildx static binary
docker exec -u 0 <jenkins_container_name> curl -SL \
  https://github.com/docker/buildx/releases/download/v0.21.1/buildx-v0.21.1.linux-amd64 \
  -o /usr/local/lib/docker/cli-plugins/docker-buildx

# 3. Make executable
docker exec -u 0 <jenkins_container_name> chmod +x /usr/local/lib/docker/cli-plugins/docker-buildx

# 4. Verify as the unprivileged jenkins user:
docker exec -u jenkins <jenkins_container_name> docker buildx version
```

> [!NOTE]
> The OpenAutomate [`Jenkinsfile`](file:///Users/shivam/Desktop/open-automate/Jenkinsfile) includes automatic dual-builder fallback logic: if `docker buildx` is not detected in the runner environment, it automatically falls back to standard `DOCKER_DEFAULT_PLATFORM=linux/amd64 docker build` so pipeline builds never fail with code 125.

---

### Step 4: Choose Your Deployment Workflow

#### Workflow A: Remote Automated CI/CD Deployment via Jenkins Pipeline (Recommended for Production)
In this workflow, your AlmaLinux 10 VM stays pure and minimal (no Git source, no Maven, no Node.js). Jenkins builds Docker images on your PC/agent and streams them directly into `docker load` on the VM.

1. Ensure `/opt/openautomate` is ready on the AlmaLinux 10 VM:
   ```bash
   sudo mkdir -p /opt/openautomate
   sudo chown -R $USER:docker /opt/openautomate
   sudo chmod 755 /opt/openautomate
   ```
2. In Jenkins, open the `openautomate-remote-deploy` pipeline job.
3. Click **Build with Parameters**:
   - `VM_HOST`: `egov-oam.pune.cdac.in` (or your AlmaLinux 10 VM IP/hostname)
   - `VM_USER`: `egov` (or your SSH username)
   - `SSH_CREDENTIAL_ID`: `almalinux-ssh-key`
   - `TARGET_PLATFORM`: `linux/amd64`
   - `ACTION`: `deploy`
4. Click **Build**.
5. The pipeline automatically:
   - Validates SSH connectivity and prerequisites on AlmaLinux 10.
   - Builds `openautomate-control-plane:0.1.0` and `openautomate-worker:0.1.0` locally.
   - Transfers `docker-compose.prod.yml` and `.env.docker.example` to `/opt/openautomate/`.
   - Streams compressed images over SSH into `docker load`.
   - Executes `docker compose up -d --remove-orphans`.
   - Verifies container health against `http://localhost:8080/actuator/health`.

---

#### Workflow B: Direct Local Deployment on AlmaLinux 10 VM (Building from Source)
If you prefer building and running directly on the AlmaLinux 10 VM without Jenkins:

1. **Clone Repository & Prepare Directory**:
   ```bash
   git clone https://github.com/shivam2894/open-automate.git /opt/openautomate-src
   cd /opt/openautomate-src
   ```

2. **Ensure Worker Entrypoint is Executable (Mandatory)**:
   ```bash
   chmod +x docker/entrypoint-worker.sh
   ```
   *(If this file lacks executable permissions, worker containers will fail on startup with `exec: /entrypoint.sh: permission denied`).*

3. **Configure Environment Secrets (`.env`)**:
   ```bash
   cp .env.docker.example .env
   nano .env
   ```
   Set your passwords and tokens:
   ```ini
   POSTGRES_PASSWORD=MySecurePostgresPassword2026!
   INITIAL_ADMIN_EMAIL=super_admin@cdac.in
   INITIAL_ADMIN_PASSWORD=Admin@123456
   # Set to false for direct HTTP access (http://<IP>:8080); set to true if using HTTPS/TLS reverse proxy
   SESSION_COOKIE_SECURE=false
   GRID_BOOTSTRAP_TOKEN=owk_boot_cdac_prod_grid_cluster_secret_987654321
   WORKER_CHROMIUM_CONCURRENCY=2
   WORKER_FIREFOX_CONCURRENCY=2
   WORKER_WEBKIT_CONCURRENCY=2
   ```

4. **Build the Docker Images**:
   ```bash
   # 1. Build the Control Plane (Modular Monolith backend + React frontend)
   docker compose build control-plane

   # 2. Build the Grid Worker image (Playwright 1.48.0 + OpenJDK 17 + Worker daemon)
   docker compose build worker-chromium
   ```

5. **Start the Distributed Grid Stack**:
   ```bash
   docker compose up -d
   ```

Check the startup status:

```bash
docker compose ps
```

Expected output:
```text
NAME                          IMAGE                             COMMAND                  SERVICE           STATUS                   PORTS
openautomate-postgres         postgres:16-alpine                "docker-entrypoint.s…"   postgres          Up (healthy)             127.0.0.1:5432->5432/tcp
openautomate-control-plane    openautomate-control-plane:0.1.0  "sh -c 'java $JAVA_O…"   control-plane     Up (healthy)             0.0.0.0:8080->8080/tcp
openautomate-worker-chromium  openautomate-worker:0.1.0         "/entrypoint.sh"         worker-chromium   Up                       
openautomate-worker-firefox   openautomate-worker:0.1.0         "/entrypoint.sh"         worker-firefox    Up                       
openautomate-worker-webkit    openautomate-worker:0.1.0         "/entrypoint.sh"         worker-webkit     Up                       
```

---

### Step 5: Verify Deployment

#### 1. Check Control Plane Logs
```bash
docker compose logs -f control-plane
```
Look for:
- `Flyway Community Edition ... successfully applied 16 migrations to schema "public"`
- `Started OpenAutomateApplication in ... seconds`

#### 2. Check Worker Registration Logs
```bash
docker compose logs worker-chromium
```
Look for:
- `[Worker Init] Configuring worker exclusively for CHROMIUM engine...`
- `Worker advertised capabilities: 1 browser engine(s) verified (CHROMIUM)`
- `OpenAutomate Grid Worker [worker-docker-chromium-01] is ONLINE and REGISTERED.`

#### 3. Log in to the Web Console
1. Open your web browser: `http://<YOUR_ALMALINUX_IP>:8080/`
2. Log in with the initial admin credentials:
   - **Email**: `super_admin@cdac.in`
   - **Password**: `Admin@SecurePass2026!` (or whatever you set in `.env`)
3. Navigate to **Admin Console** $\to$ **Grid Workers** (`/admin/grid/workers`).
4. You will see all 3 workers online with their active status:
   - `worker-docker-chromium-01` $\to$ Capabilities: `CHROMIUM`
   - `worker-docker-firefox-01` $\to$ Capabilities: `FIREFOX`
   - `worker-docker-webkit-01` $\to$ Capabilities: `WEBKIT`

---

## 6. Alternative: Running the Lightweight All-in-One Multi-Browser Worker

If your AlmaLinux 10 VM has limited memory (e.g., 4GB to 8GB RAM), you may prefer to run **one** multi-browser worker container that can dynamically handle Chromium, Firefox, or WebKit on demand, rather than three separate containers.

Use `docker-compose.all-in-one.yml`:

```bash
# Start PostgreSQL, Control Plane, and 1 multi-browser worker container
docker compose -f docker-compose.all-in-one.yml up -d
```

This single container will verify all three browser engines at startup and accept jobs for any engine with a shared concurrency limit of 4.

---

## 7. Operations, Scaling & Troubleshooting Runbook

### 7.1 How to Scale Workers
Need more Chromium capacity? Simply scale the container:

```bash
docker compose up -d --scale worker-chromium=3
```
Each scaled replica gets its own unique container ID and registers with the Control Plane automatically, multiplying execution throughput.

### 7.2 Gracefully Draining a Worker
Before rebooting a container or host:
1. Open the **Admin Console** $\to$ **Grid Workers** page.
2. Click **Drain** next to the worker.
3. The worker stops accepting new test jobs, finishes any currently active tests, and enters the `DRAINING` state.
4. Once active executions reach 0, you can safely restart the container.

### 7.3 Inspecting Stored Test Artifacts on Host
All Playwright traces, failure screenshots, and console logs are saved directly under:
```bash
ls -lh /data/open-automate/artifacts/
```
You can view traces in the built-in Trace Viewer in OpenAutomate or download them directly from the execution history page.

### 7.4 Comprehensive Troubleshooting Scenarios

| Issue | Root Cause | Solution |
| :--- | :--- | :--- |
| **`failed to bind host port 127.0.0.1:5432: address already in use`** | PostgreSQL or another database service is already running on the host OS on port 5432. | Redundant host port binding was removed from `docker-compose.prod.yml`; PostgreSQL communicates with Control Plane strictly over the internal Docker network `openautomate-net`. |
| **`sudo: a password is required` or `a terminal is required`** | Automated SSH session cannot prompt for password when running `sudo`. | Either configure passwordless sudo (`echo "$USER ALL=(ALL) NOPASSWD: ALL" \| sudo tee /etc/sudoers.d/$USER`), or run the one-time directory creation commands in Section 4.3 manually in an interactive terminal on the VM. |
| **`Permission denied (publickey,...)` during SSH** | Stricter permissions or SELinux context required on `~/.ssh` on AlmaLinux 10. | Run on VM: `chmod 700 ~/.ssh && chmod 600 ~/.ssh/authorized_keys && restorecon -R -v ~/.ssh`. |
| **`permission denied while trying to connect to the docker API at unix:///var/run/docker.sock`** | User inside Jenkins container lacks permissions to write to mounted socket. | Run on Jenkins host: `docker exec -u 0 <jenkins_container_name> chmod 666 /var/run/docker.sock`. |
| **`unknown flag: --platform` or `docker: unknown command: docker buildx`** | Jenkins agent container lacks `docker-buildx` CLI plugin. | Download official binary into `/usr/local/lib/docker/cli-plugins/docker-buildx` and `chmod +x` (or use the updated `Jenkinsfile` which automatically falls back to standard `docker build`). |
| **`Permission denied` copying to `/opt/openautomate` via SCP** | `/opt/openautomate` was created by root or with wrong owner. | Run on VM: `sudo chown -R $USER:docker /opt/openautomate && sudo chmod 755 /opt/openautomate`. |
| **`exec: /entrypoint.sh: permission denied` on worker startup** | `docker/entrypoint-worker.sh` was not marked executable before build. | Run `chmod +x docker/entrypoint-worker.sh` and rebuild worker image (`docker compose build worker-chromium`). |
| **`Permission denied` when container starts** | SELinux blocking host mount `/data/open-automate`. | Run `sudo chcon -Rt svirt_sandbox_file_t /data/open-automate` on the host VM. |
| **Web UI / Actuator inaccessible (`curl: (7) Failed to connect to port 8080`)** | Host firewall (`firewalld`) blocking port 8080. | Run `sudo firewall-cmd --permanent --add-port=8080/tcp && sudo firewall-cmd --reload`. |
| **Worker logs `401 Unauthorized` / `Bootstrap token invalid`** | Shared secret mismatch between Control Plane and Worker. | Ensure `GRID_BOOTSTRAP_TOKEN` in `.env` starts with `owk_boot_` and matches in both containers. |
| **Browser launch failure in container** | Missing shared libraries (if using non-official image). | Always use `mcr.microsoft.com/playwright/java:v1.48.0-noble` as specified in `docker/Dockerfile.worker`. |
| **Out of memory error during parallel tests** | Container memory limit too low for concurrent browser tabs. | Increase Docker memory limit or adjust `JAVA_OPTS="-Xms512m -Xmx1536m"` in `.env`. |

---

## 8. Summary Checklist for Production Sign-Off

- [x] Host directory `/data/open-automate` created with subdirectories `postgres`, `workspaces`, `artifacts`, `logs`.
- [x] SELinux context applied with `chcon -Rt svirt_sandbox_file_t /data/open-automate`.
- [x] Firewall port `8080` (or `80`/`443`) opened via `firewall-cmd`.
- [x] PostgreSQL container healthy on `openautomate-net`.
- [x] Control Plane running Flyway V1–V16 migrations and serving Web UI.
- [x] Three dedicated workers (Chromium, Firefox, WebKit) registered and reporting heartbeats.
- [x] Executed a test in Chromium, Firefox, and WebKit to confirm automated queue dispatch and artifact streaming.

