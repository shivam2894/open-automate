# OpenAutomate — Remote VM Deployment via Jenkins Pipeline
## Building Docker Containers on Local PC / Jenkins Server & Deploying Over SSH to AlmaLinux 10 VM

> **Topology**: Remote Deployment (Jenkins on PC $\to$ Runtime on AlmaLinux 10 VM)  
> **Trigger Mode**: Manual Execution Only (No SCM Polling, No Webhooks — Click "Build with Parameters")  
> **Build Engine**: Docker BuildKit on PC (supports cross-platform targeting e.g. Mac Apple Silicon $\to$ Linux x86_64)  
> **Target Server**: AlmaLinux 10 VM (Docker runtime only; no source code, Maven, or Node needed)  
> **Persistent Host Root**: `/data/open-automate` on AlmaLinux 10 VM  

---

## 1. System Architecture & Deployment Flow

In this setup, your **AlmaLinux 10 VM is purely a runtime environment** for Docker containers. Your local PC (or dedicated Jenkins server) handles source checkout and Docker builds, then transfers and starts the containers on the AlmaLinux VM over SSH:

```
[ Engineer's PC / Jenkins Server ]                        [ AlmaLinux 10 VM (Remote Target) ]
 ├── 1. Click "Build" (Manual Only)                                │
 ├── 2. Git Checkout (Your Git Repo)                               │
 ├── 3. Build Docker Images Locally:                               │
 │       - openautomate-control-plane:0.1.0                        │
 │       - openautomate-worker:0.1.0                               │
 ├── 4. Transfer Images over SSH Pipe:                             │
 │       docker save ... | gzip | ssh ───────────────────────────> │ gunzip | docker load
 ├── 5. Transfer docker-compose.prod.yml ────────────────────────> │ /opt/openautomate/docker-compose.yml
 └── 6. Trigger Remote Deployment:                                 │
         ssh vm "docker compose up -d" ──────────────────────────> │ Starts containers:
                                                                   │  - openautomate-postgres
                                                                   │  - openautomate-control-plane (:8080)
                                                                   │  - openautomate-worker-chromium
                                                                   │  - openautomate-worker-firefox
                                                                   │  - openautomate-worker-webkit
                                                                   │
                                                                   │ Mounts to host storage:
                                                                   │  /data/open-automate
```

### Why this architecture is ideal:
1. **Clean Production VM**: The AlmaLinux 10 VM stays lightweight. It does not need Git, Node.js, Maven, JDK development kits, or compiler toolchains.
2. **Zero Container Registry Required**: Docker images are compressed and streamed directly into `docker load` on the remote VM over SSH. You do not need to configure or pay for a private Docker registry (Docker Hub / Harbor / AWS ECR).
3. **Cross-Architecture Safety**: If your PC is a Mac with Apple Silicon (M1/M2/M3/M4 - ARM64) and the AlmaLinux VM is an Intel/AMD server (x86_64), BuildKit's `--platform linux/amd64` flag cross-compiles the images for the remote CPU architecture.

---

## 2. Project & Folder Structure Files Added

The following files are configured in the repository to support remote Jenkins deployment:

| File | Location | Purpose |
| :--- | :--- | :--- |
| **`Jenkinsfile`** | [Jenkinsfile](file:///Users/shivam/Desktop/open-automate/Jenkinsfile) | Declarative Jenkins pipeline with automated triggers omitted (ensuring manual-only execution), parameterized remote VM inputs (`VM_HOST`, `VM_USER`, `TARGET_PLATFORM`), BuildKit cross-platform compilation, and streaming SSH transfer. |
| **`.dockerignore`** | [.dockerignore](file:///Users/shivam/Desktop/open-automate/.dockerignore) | Prevents host `node_modules/`, `target/`, and `.git/` from polluting the Docker build context. |
| **`docker-compose.prod.yml`** | [docker-compose.prod.yml](file:///Users/shivam/Desktop/open-automate/docker-compose.prod.yml) | Production Compose stack containing **only image references** (no source code `build:` blocks). Transferred to `/opt/openautomate/docker-compose.yml` on the VM. |
| **`.env.docker.example`** | [.env.docker.example](file:///Users/shivam/Desktop/open-automate/.env.docker.example) | Template for database credentials, initial admin login, and worker bootstrap token. |
| **`docker/entrypoint-worker.sh`**| [entrypoint-worker.sh](file:///Users/shivam/Desktop/open-automate/docker/entrypoint-worker.sh) | Executable entrypoint that filters Playwright browsers per container (Chromium, Firefox, WebKit). |

---

## 3. One-Time AlmaLinux 10 VM Preparation

Run these commands on the AlmaLinux 10 target VM:

### Step 3.1: Install Docker Engine on AlmaLinux 10
```bash
# 1. Remove conflicting Podman packages if present
sudo dnf remove -y podman buildah

# 2. Add Docker repository and install Docker CE + Compose plugin
sudo dnf config-manager --add-repo https://download.docker.com/linux/centos/docker-ce.repo
sudo dnf install -y docker-ce docker-ce-cli containerd.io docker-compose-plugin

# 3. Enable and start Docker
sudo systemctl enable --now docker
```

### Step 3.2: Configure SSH User for Passwordless Docker Commands
Choose a user on the VM (e.g. `almalinux` or `appuser`) that Jenkins will log into:

```bash
# Add the deployment user to the docker group
sudo usermod -aG docker $USER

# Log out and log back in (or run 'newgrp docker') to activate group
newgrp docker

# Verify user can run docker without sudo
docker ps
```

### Step 3.3: Set Up SSH Key Authentication from PC to VM
On your PC (where Jenkins runs), generate an SSH key if you don't already have one:
```bash
# On your local PC:
ssh-keygen -t ed25519 -C "jenkins-deploy" -f ~/.ssh/openautomate_deploy_key
```

Copy the public key to your AlmaLinux 10 VM:
```bash
ssh-copy-id -i ~/.ssh/openautomate_deploy_key.pub user@<ALMALINUX_VM_IP>
```

Verify you can SSH into the VM without entering a password:
```bash
ssh -i ~/.ssh/openautomate_deploy_key user@<ALMALINUX_VM_IP> "docker ps"
```

### Step 3.4: Configure `/data/open-automate` with SELinux Context
Run these commands on the AlmaLinux 10 VM:
```bash
# 1. Create directory structure
sudo mkdir -p /data/open-automate/{postgres,workspaces,artifacts,logs,data,downloads}
sudo mkdir -p /opt/openautomate

# 2. Grant permissions
sudo chown -R 1001:1001 /data/open-automate/{artifacts,workspaces,logs,data,downloads}
sudo chmod -R 775 /data/open-automate /opt/openautomate
sudo chown -R $USER:docker /opt/openautomate

# 3. Set SELinux container context
sudo chcon -Rt svirt_sandbox_file_t /data/open-automate
sudo semanage fcontext -a -t svirt_sandbox_file_t "/data/open-automate(/.*)?" 2>/dev/null || true
```

### Step 3.5: Open Firewall Port for Web UI
```bash
sudo firewall-cmd --permanent --add-port=8080/tcp
sudo firewall-cmd --reload
```

---

## 4. Configuring Jenkins on Your PC / Server

### Step 4.1: Store SSH Key in Jenkins Credentials
1. Open Jenkins (`http://localhost:8080` or your Jenkins URL).
2. Go to **Manage Jenkins** $\to$ **Credentials** $\to$ **System** $\to$ **Global credentials**.
3. Click **Add Credentials**.
4. Set **Kind**: `SSH Username with private key`.
5. Set **ID**: `almalinux-ssh-key`.
6. Set **Username**: Your SSH username on AlmaLinux (e.g., `almalinux` or `appuser`).
7. Under **Private Key**, select **Enter directly** and paste the contents of your private key (`~/.ssh/openautomate_deploy_key`).
8. Click **Create**.

---

### Step 4.2: Create the Pipeline Job
1. In Jenkins, click **New Item**.
2. Enter item name: `openautomate-remote-deploy`.
3. Select **Pipeline** and click **OK**.

---

### Step 4.3: Enforce Manual Trigger (Disable SCM Polling)
In the job configuration page:
1. Under **General**:
   - Check **This project is parameterized** (parameters will populate from `Jenkinsfile`).
   - Check **Do not allow concurrent builds**.
2. Under **Build Triggers**:
   - **UNCHECK ALL OPTIONS**:
     - ❌ **Do NOT** check *GitHub hook trigger for GITScm polling*.
     - ❌ **Do NOT** check *Poll SCM*.
     - ❌ **Do NOT** check *Build periodically*.
     - ❌ **Do NOT** check *Build after other projects are built*.
   - *(This ensures Jenkins only builds when you click the play button).*

---

### Step 4.4: Link Your Git Repository
Scroll down to the **Pipeline** section:
1. Set **Definition**: `Pipeline script from SCM`.
2. Set **SCM**: `Git`.
3. In **Repository URL**, enter your Git repository URL:
   ```text
   https://github.com/your-org/open-automate.git
   ```
4. Under **Credentials**, select your Git credentials.
5. In **Branches to build**, enter `*/main` (or your active branch).
6. In **Script Path**, enter:
   ```text
   Jenkinsfile
   ```
7. Uncheck **Lightweight checkout**.
8. Click **Save**.

---

## 5. Running the Deployment Pipeline

1. In the Jenkins dashboard, navigate to `openautomate-remote-deploy`.
2. Click **Build with Parameters** (or **Build Now** on first run to load parameters).
3. Fill in the parameters:
   * **`VM_HOST`**: The IP address of your AlmaLinux 10 VM (e.g. `192.168.1.150`).
   * **`VM_USER`**: Your SSH username on the VM (e.g. `almalinux`).
   * **`SSH_CREDENTIAL_ID`**: `almalinux-ssh-key`.
   * **`TARGET_PLATFORM`**:
     * `linux/amd64` *(Default)*: For Intel/AMD AlmaLinux servers.
     * `linux/arm64`: For ARM-based VMs.
   * **`ACTION`**: `deploy` *(or `restart`, `stop`, `status`)*.
   * **`FORCE_REBUILD`**: Check if you want to bypass Docker layer cache.
   * **`PRUNE_IMAGES`**: Automatically cleans up older dangling images on both PC and VM.
4. Click the green **Build** button.

---

## 6. What Happens Behind the Scenes

During the build, the Jenkins console output displays:

```text
[Pipeline] stage: Checkout Code
Checking out Git repository on Jenkins host...

[Pipeline] stage: Verify Remote VM
Testing SSH connectivity to AlmaLinux 10 VM (192.168.1.150)...
Linux almalinux10-node1 6.11.0 #1 SMP PREEMPT_DYNAMIC x86_64
Docker version 26.1.1, build 4cf5fa6
Docker Compose version v2.27.0
Directory /data/open-automate verified.

[Pipeline] stage: Build Docker Images Locally
Building Docker images locally for target architecture: linux/amd64...
[+] Building 58.2s (26/26) FINISHED
 => [control-plane] compiling React 18 SPA with Node 20 ...
 => [control-plane] packaging Spring Boot modular monolith WAR ...
 => [worker] building OpenJDK 17 worker daemon ...

[Pipeline] stage: Transfer Images to Remote VM
Copying production Compose configuration to remote VM...
Streaming compressed Control Plane image to remote VM (docker save | gzip | ssh docker load)...
Loaded image: openautomate-control-plane:0.1.0
Streaming compressed Worker image to remote VM (docker save | gzip | ssh docker load)...
Loaded image: openautomate-worker:0.1.0

[Pipeline] stage: Execute Remote Action
Launching OpenAutomate stack on AlmaLinux VM...
[+] Running 5/5
 ✔ Container openautomate-postgres         Healthy
 ✔ Container openautomate-control-plane    Healthy
 ✔ Container openautomate-worker-chromium  Started
 ✔ Container openautomate-worker-firefox   Started
 ✔ Container openautomate-worker-webkit    Started

[Pipeline] stage: Health Verification
Polling Control Plane health endpoint on remote VM (http://192.168.1.150:8080/actuator/health)...
Remote Control Plane actuator returned HTTP: 200
Control Plane is healthy and serving HTTP 200 OK on AlmaLinux 10 VM!

===============================================================================
SUCCESS: OpenAutomate remote deployment completed successfully!
Control Plane URL:       http://192.168.1.150:8080
Grid Workers Dashboard:  http://192.168.1.150:8080/admin/grid/workers
Target AlmaLinux VM:     192.168.1.150
Persistent Storage:      /data/open-automate
===============================================================================
Finished: SUCCESS
```

---

## 7. Verification on AlmaLinux 10 VM

After the pipeline finishes:
1. Log in to the AlmaLinux 10 VM via terminal:
   ```bash
   ssh user@<ALMALINUX_VM_IP>
   docker ps
   ```
2. You will see all 5 containers running:
   ```text
   NAMES                          IMAGE                             STATUS
   openautomate-control-plane     openautomate-control-plane:0.1.0  Up 2 minutes (healthy)
   openautomate-postgres          postgres:16-alpine                Up 2 minutes (healthy)
   openautomate-worker-chromium   openautomate-worker:0.1.0         Up 2 minutes
   openautomate-worker-firefox    openautomate-worker:0.1.0         Up 2 minutes
   openautomate-worker-webkit     openautomate-worker:0.1.0         Up 2 minutes
   ```
3. Open your browser to `http://<ALMALINUX_VM_IP>:8080/`.
4. Log in and navigate to **Admin Console** $\to$ **Grid Workers** (`/admin/grid/workers`).
   All three workers will show `ONLINE` with their respective browser capabilities (`CHROMIUM`, `FIREFOX`, `WEBKIT`).

---

## 8. Summary of Troubleshooting Checks

| Issue | Cause | Solution |
| :--- | :--- | :--- |
| **`failed to bind host port 127.0.0.1:5432: address already in use`** | A PostgreSQL service or container is already running on the host VM on port 5432. | Redundant host port binding was removed from `docker-compose.prod.yml`; PostgreSQL communicates strictly inside the internal Docker bridge network `openautomate-net`. |
| **`sudo: a password is required` or `a terminal is required`** | Sudo requires a password in a non-interactive SSH session. | Configure passwordless sudo on the VM: `echo "$USER ALL=(ALL) NOPASSWD: ALL" \| sudo tee /etc/sudoers.d/$USER`, or manually run the one-time directory creation commands (`sudo mkdir -p /data/open-automate/... /opt/openautomate`) in your interactive shell on the VM. |
| **`unknown flag: --platform` or `unknown command: docker buildx`** | Jenkins agent container lacks `docker-buildx` CLI plugin. | The `Jenkinsfile` auto-detects `buildx` and falls back gracefully to standard `docker build`. To enable Buildx inside a containerized Jenkins agent, download `docker-buildx` to `/usr/local/lib/docker/cli-plugins/docker-buildx` and `chmod +x`. |
| **`Permission denied` on `/var/run/docker.sock`** | User `jenkins` lacks permissions on the mounted Docker socket. | Run `docker exec -u 0 <jenkins_container> chmod 666 /var/run/docker.sock` on the host running Jenkins. |
| **`Host key verification failed` in Jenkins** | StrictHostKeyChecking is blocking automated SSH. | The `Jenkinsfile` already includes `-o StrictHostKeyChecking=no`. Ensure the user has read access to the private key. |
| **`Permission denied (publickey)`** | SSH key mismatch or wrong user. | Verify you can run `ssh -i <key> <user>@<vm-ip>` manually from the terminal on your PC. |
| **`exec format error` when container starts on VM** | Images were built for Mac ARM64 instead of Linux x86_64. | In the pipeline parameters, ensure `TARGET_PLATFORM` is set to `linux/amd64`. |
| **`Permission denied` on `/data/open-automate`** | SELinux blocking container volume. | Run `sudo chcon -Rt svirt_sandbox_file_t /data/open-automate` on the AlmaLinux VM. |
| **`docker: command not found` in SSH stage** | User on VM doesn't have Docker in non-login shell PATH. | Ensure Docker is in `/usr/bin/docker` or `/usr/local/bin/docker` on the VM. |
