ygt# OpenAutomate — AlmaLinux 10 Docker Deployment Guide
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

### 4.3 AlmaLinux 10 SELinux Configuration (CRITICAL STEP)
AlmaLinux 10 enforces SELinux by default (`Enforcing`). If you mount host directories into Docker without setting the correct SELinux security context, the containers will fail with **`Permission Denied`**.

Run the following commands once on the host VM before starting Docker:

```bash
# 1. Create the persistent root directory structure
sudo mkdir -p /data/open-automate/{postgres,workspaces,artifacts,logs,data,downloads}

# 2. Grant permissions (UID 1001 is the container openautomate user; UID 70/999 is postgres)
sudo chmod -R 775 /data/open-automate

# 3. Apply SELinux container volume context (svirt_sandbox_file_t)
sudo chcon -Rt svirt_sandbox_file_t /data/open-automate

# 4. Make SELinux label persistent across filesystem relabels
sudo semanage fcontext -a -t svirt_sandbox_file_t "/data/open-automate(/.*)?" 2>/dev/null || true
```

---

## 5. Step-by-Step Deployment on AlmaLinux 10 VM

### Step 1: Install Docker Engine & Docker Compose on AlmaLinux 10

```bash
# 1. Remove conflicting default Podman packages if present
sudo dnf remove -y podman buildah

# 2. Add the official Docker CE repository
sudo dnf config-manager --add-repo https://download.docker.com/linux/centos/docker-ce.repo

# 3. Install Docker Engine, CLI, Containerd, and Docker Compose plugin
sudo dnf install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin

# 4. Enable and start Docker service
sudo systemctl enable --now docker

# 5. Add your current user to the docker group (optional, avoids typing sudo)
sudo usermod -aG docker $USER
newgrp docker

# 6. Verify Docker installation
docker --version
docker compose version

# 7. Find your running Jenkins container name or ID
docker ps
# 8. Grant read/write permissions to the mounted docker socket inside the Jenkins container:
docker exec -u 0 -it <your_jenkins_container_name> chmod 666 /var/run/docker.sock
```

---

### Step 2: Clone Repository & Prepare Directory

```bash
# Clone the repository onto the AlmaLinux 10 VM
git clone https://github.com/your-org/open-automate.git /opt/openautomate-src
cd /opt/openautomate-src
```

---

### Step 3: Configure Environment Secrets (`.env`)

Copy the provided environment template to `.env`:

```bash
cp .env.docker.example .env
```

Edit `.env` using `nano` or `vi` to set secure passwords:

```ini
# Database Password
POSTGRES_PASSWORD=MySecurePostgresPassword2026!

# Initial Super Admin User (created on first boot)
INITIAL_ADMIN_EMAIL=super_admin@cdac.in
INITIAL_ADMIN_PASSWORD=Admin@SecurePass2026!

# High-entropy shared secret for worker registration (must start with owk_boot_)
GRID_BOOTSTRAP_TOKEN=owk_boot_cdac_prod_grid_cluster_secret_987654321

# Concurrent test execution limits per worker container
WORKER_CHROMIUM_CONCURRENCY=2
WORKER_FIREFOX_CONCURRENCY=2
WORKER_WEBKIT_CONCURRENCY=2
```

---

### Step 4: Build the Docker Images

Build both images directly using Docker BuildKit:

```bash
# 1. Build the Control Plane (Modular Monolith backend + React frontend)
docker compose build control-plane

# 2. Build the Grid Worker image (Playwright 1.48.0 + OpenJDK 17 + Worker daemon)
docker compose build worker-chromium
```

*(Note: `worker-chromium`, `worker-firefox`, and `worker-webkit` share the exact same base image `openautomate-worker:0.1.0`; building one builds them all).*

---

### Step 5: Start the Distributed Grid Stack

```bash
# Launch PostgreSQL, Control Plane, and the 3 Browser Workers in background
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

### Step 6: Verify Deployment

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

### 7.4 Common Troubleshooting Scenarios

| Issue | Root Cause | Solution |
| :--- | :--- | :--- |
| **`Permission denied` when container starts** | SELinux blocking host mount `/data/open-automate` | Run `sudo chcon -Rt svirt_sandbox_file_t /data/open-automate` on the host VM. |
| **Worker logs `401 Unauthorized` / `Bootstrap token invalid`** | Token mismatch | Ensure `GRID_BOOTSTRAP_TOKEN` in `.env` exactly matches what `control-plane` is configured with. |
| **Browser launch failure in container** | Missing shared libraries (if using non-official image) | Always use `mcr.microsoft.com/playwright/java:v1.48.0-noble` as specified in `docker/Dockerfile.worker`. |
| **Web UI inaccessible from remote PC** | Firewall blocking port 8080 | Run `sudo firewall-cmd --permanent --add-port=8080/tcp && sudo firewall-cmd --reload`. |
| **Out of memory error during parallel tests** | Container memory limit too low | Increase Docker memory limit or set `JAVA_OPTS="-Xms512m -Xmx1536m"` in `docker-compose.yml`. |

---

## 8. Summary Checklist for Production Sign-Off

- [x] Host directory `/data/open-automate` created with subdirectories `postgres`, `workspaces`, `artifacts`, `logs`.
- [x] SELinux context applied with `chcon -Rt svirt_sandbox_file_t /data/open-automate`.
- [x] Firewall port `8080` (or `80`/`443`) opened via `firewall-cmd`.
- [x] PostgreSQL container healthy on `openautomate-net`.
- [x] Control Plane running Flyway V1–V16 migrations and serving Web UI.
- [x] Three dedicated workers (Chromium, Firefox, WebKit) registered and reporting heartbeats.
- [x] Executed a test in Chromium, Firefox, and WebKit to confirm automated queue dispatch and artifact streaming.

