# OpenAutomate — AlmaLinux 10 & Apache Tomcat 10 Deployment Guide
## Production Deployment, Nginx Reverse Proxy & Milestone 11 Distributed Grid Architecture

> **Scope**: Authoritative, production-grade deployment guide for OpenAutomate on **AlmaLinux 10** with **Apache Tomcat 10** (Java 17 / Jakarta EE 10), **Nginx** (Reverse Proxy & React Static Host), **PostgreSQL 18.3**, and the **Milestone 11 Distributed Execution Grid** (Standalone Worker Daemon).
> **Key Architecture Principle**: Unified single-root base directory (`openautomate.base-dir`). All operational directories (`workspaces`, `artifacts`, `logs`, `data`, `playwright-browsers`, `downloads`) are immutably derived under this root.

---

## 1. Architecture Overview & Deployment Topologies

OpenAutomate supports two production deployment architectures on AlmaLinux 10:

### 1.1 Current Verified Architecture (Stages 0–10)
- **Nginx (Port 443 with Port 80 Redirect)**: Public-facing reverse proxy and static host for the React Single Page Application (`/var/www/openautomate/frontend`). Terminates client TLS traffic and forwards `/api/*` and `/trace-viewer/*` to Tomcat on `127.0.0.1:8080`.
- **Apache Tomcat 10 (Port 8080)**: Application server running Spring Boot 3 as `ROOT.war` (Jakarta EE 10 / Servlet 6.0), bound locally to `127.0.0.1:8080`. Executes all REST APIs, authentication, Git operations, and local Playwright browser automation as in-process child processes.
- **PostgreSQL 18.3 (Port 5432)**: Relational database cluster storing users, roles, project memberships, executions, schedules, and audit events. Bound strictly to `127.0.0.1:5432` (`localhost`).

```
                       [ Client Web Browser ]
                                 │
                   HTTPS Request on Port 443 (HTTP 80 redirects to 443)
                   (https://egov-oam.pune.cdac.in)
                                 │
                                 ▼
                     ┌───────────────────────┐
                     │    Nginx (Port 443)   │
                     └───┬───────────────┬───┘
                         │               │
            Static Files │               │ Reverse Proxy
           (/, /assets)  │               │ (/api/*, /trace-viewer/*)
                         ▼               ▼
           ┌───────────────────────┐   ┌───────────────────────┐
           │   React SPA Static    │   │   Apache Tomcat 10    │
           │ (/var/www/openautomate│   │      (Port 8080)      │
           │       /frontend)      │   │      [ ROOT.war ]     │
           └───────────────────────┘   └───┬───────────────┬───┘
                                           │               │
                               JDBC (Port 5432)            │ Filesystem I/O
                                           │               │
                                           ▼               ▼
                               ┌──────────────────┐   ┌───────────────────────────┐
                               │  PostgreSQL 18.3 │   │  Base Storage Directory   │
                               │  localhost:5432  │   │   /data/open-automate/    │
                               │ openautomate_user│   │ (workspaces, logs,        │
                               └──────────────────┘   │  artifacts, browsers,...) │
                                                      └───────────────────────────┘
```

---

### 1.2 Planned Milestone 11 Architecture (Distributed Execution Grid)

Milestone 11 decouples browser execution from Tomcat by introducing standalone execution workers:

#### Topology 1: Single-VM Co-located Deployment (AlmaLinux 10 Host)
- Control Plane runs as `ROOT.war` inside Tomcat 10 on loopback port 8080.
- A standalone worker daemon (`openautomate-worker.jar`) runs under `systemd` as a separate OS process under dedicated user `openautomate-worker`.
- Decouples browser crashes and heavy rendering loads from the Tomcat application server.
- The worker communicates outbound via HTTPS to the public URL `https://egov-oam.pune.cdac.in` over port 443, eliminating direct database coupling.

#### Topology 2: Target Multi-VM Distributed Grid Deployment
- Primary AlmaLinux 10 server hosts the Control Plane (Nginx, Tomcat 10, PostgreSQL 18.3).
- Remote runner virtual machines (Linux, Windows, Docker fleets) execute `openautomate-worker.jar`.
- Remote workers initiate outbound HTTPS requests only to `https://egov-oam.pune.cdac.in`. No incoming listening ports or firewall exceptions are needed on worker VMs.

| Component | Service | Port | Binding | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| **Reverse Proxy & UI** | Nginx | `80`, `443` | `0.0.0.0:80`, `0.0.0.0:443` | Serves React SPA static files, terminates SSL, and proxies `/api/*` and `/trace-viewer/*` to Tomcat. |
| **Control Plane API** | Apache Tomcat 10 | `8080` | `127.0.0.1:8080` (Loopback) | Executes OpenAutomate Spring Boot 3 modular monolith (`ROOT.war`). |
| **Database** | PostgreSQL 18.3 | `5432` | `127.0.0.1:5432` (Loopback) | Relational persistence, metadata, advisory locks, queueing, and Flyway schema. |
| **Execution Worker** | `openautomate-worker.service` | *(No inbound ports)* | Outbound HTTPS client | Standalone Java daemon executing Playwright browser tests. |

---

## 2. Frontend & Backend Interaction via Nginx Reverse Proxy

### 2.1 How Frontend & Workers Interact with Backend
1. **Single-Origin Routing (No CORS Issues)**:
   - When a user accesses `https://egov-oam.pune.cdac.in/`, Nginx serves `index.html` and static JS/CSS bundles.
   - The React frontend makes all backend calls using relative URLs starting with `/api/v1/...` (defined in `frontend/src/api/client.ts`: `const BASE_URL = '/api/v1'`).
   - The browser issues these requests to `https://egov-oam.pune.cdac.in/api/v1/...` — the **exact same origin**.
2. **Reverse Proxy Dispatch & Timeouts**:
   - Nginx receives `/api/` requests and proxies them internally to Tomcat at `http://127.0.0.1:8080/api/`.
   - Nginx receives `/trace-viewer/` requests and proxies them to Tomcat at `http://127.0.0.1:8080/trace-viewer/` (Playwright execution traces).
   - **Long-Polling Support**: Nginx sets `proxy_read_timeout 120s;`, `proxy_connect_timeout 60s;`, and `proxy_send_timeout 60s;` so worker long-polling requests (20s) and large trace uploads complete without gateway disconnections.
3. **Session Cookie (`JSESSIONID`) Handling**:
   - When Tomcat authenticates a user, it issues `Set-Cookie: JSESSIONID=...; Path=/; SameSite=Lax`.
   - Nginx forwards this header directly to the client browser.
   - On subsequent calls, the browser automatically attaches the `Cookie: JSESSIONID=...` header.
4. **CSRF Protection (`XSRF-TOKEN`)**:
   - Spring Security provides cookie-based CSRF protection via `CookieCsrfTokenRepository.withHttpOnlyFalse()`.
   - Tomcat sends cookie `XSRF-TOKEN` to the browser with `HttpOnly=false`.
   - On mutating requests (`POST`, `PUT`, `DELETE`, `PATCH`), `frontend/src/api/client.ts` reads `document.cookie` for `XSRF-TOKEN` and sets HTTP header `X-XSRF-TOKEN`.

---

## 3. Backend Properties Configuration

### 3.1 Properties Summary (`application.properties` & `application-dev.properties`)

| Configuration Item | Key in Properties File | Required Value | Purpose |
| :--- | :--- | :--- | :--- |
| **Context Path** | (default / unset) | Root context `/` (WAR deployed as `ROOT.war`) | Ensures `/api/v1/...` matches controllers directly without an application prefix. |
| **Cookie Security** | `server.servlet.session.cookie.secure` | `true` (HTTPS production) | Controls `Secure` flag on session cookies. Must be `true` when using HTTPS on production. |
| **Forward Headers** | `server.forward-headers-strategy` | `framework` | Instructs Spring Boot to parse `X-Forwarded-For`, `X-Forwarded-Proto`, and `X-Forwarded-Host` sent by Nginx. |
| **CORS Origins** | `openautomate.cors.allowed-origins` | `https://egov-oam.pune.cdac.in` | Safety net allowlist ensuring requests with explicit `Origin` headers are accepted. |
| **Database User** | `spring.datasource.username` | `openautomate_user` | Authoritative PostgreSQL username. |
| **Database Password** | `spring.datasource.password` | `<SECURE_POSTGRES_PASSWORD>` | PostgreSQL user password. |
| **Base Directory** | `openautomate.base-dir` | `/data/open-automate` | Single root for operational files (`workspaces`, `artifacts`, `logs`, `data`, etc.). |

---

## 4. Host Preparation & Package Installation (AlmaLinux 10)

### Step 4.1: Install Java 17 Development Kit
AlmaLinux 10 provides OpenJDK 17 LTS via the system package manager:
```bash
sudo dnf install -y java-17-openjdk java-17-openjdk-devel
java -version
```

### Step 4.2: Install PostgreSQL 18.3 Cluster
```bash
# Enable PostgreSQL 18 repository and install
sudo dnf install -y https://download.postgresql.org/pub/repos/yum/reporpms/EL-10-x86_64/pgdg-redhat-repo-latest.noarch.rpm
sudo dnf -qy module disable postgresql
sudo dnf install -y postgresql18-server postgresql18 postgresql18-contrib

# Initialize PostgreSQL 18 database cluster
sudo /usr/pgsql-18/bin/postgresql-18-setup initdb

# Enable and start PostgreSQL 18 service
sudo systemctl enable --now postgresql-18
sudo systemctl status postgresql-18
```

### Step 4.3: Configure PostgreSQL Database & Superuser (`openautomate_user`)
Generate a cryptographically secure password for `openautomate_user`:
```bash
# Generate secure password
DB_PASS=$(openssl rand -base64 24)
echo "Generated PostgreSQL Password: $DB_PASS"

# Connect as postgres user
sudo -iu postgres

# Create superuser openautomate_user and database openautomate
psql << EOF
CREATE USER openautomate_user WITH SUPERUSER PASSWORD '$DB_PASS';
CREATE DATABASE openautomate OWNER openautomate_user;
GRANT ALL PRIVILEGES ON DATABASE openautomate TO openautomate_user;
\q
EOF

exit
```

Ensure `/var/lib/pgsql/18/data/pg_hba.conf` allows password authentication over loopback:
```text
# TYPE  DATABASE        USER              ADDRESS                 METHOD
local   all             all                                       peer
host    all             openautomate_user 127.0.0.1/32            scram-sha-256
host    all             openautomate_user ::1/128                 scram-sha-256
```
Reload PostgreSQL 18 after editing:
```bash
sudo systemctl reload postgresql-18
```

### Step 4.4: Install Apache Tomcat 10 (Jakarta EE 10)
```bash
sudo dnf install -y tomcat tomcat-webapps tomcat-admin-webapps
```

System paths:
- **Web Applications Directory**: `/var/lib/tomcat/webapps/`
- **Tomcat Logs Directory**: `/var/log/tomcat/`
- **Configuration Directory**: `/etc/tomcat/`
- **Environment Configuration**: `/etc/tomcat/tomcat.conf`
- **System User & Group**: `tomcat:tomcat`

### Step 4.5: Prepare Persistent Base Storage (`/data/open-automate`)
Create the storage root with least-privilege permissions:
```bash
# Create base root and derived subdirectories
sudo mkdir -p /data/open-automate/{workspaces,artifacts,logs,data,playwright-browsers,downloads}

# Grant ownership to package-installed user tomcat
sudo chown -R tomcat:tomcat /data/open-automate
sudo chmod -R 750 /data/open-automate
```

### Step 4.6: Configure Tomcat Environment (`/etc/tomcat/tomcat.conf`)
Append configuration to `/etc/tomcat/tomcat.conf`:
```bash
sudo tee -a /etc/tomcat/tomcat.conf << 'EOF'

# OpenAutomate Application Configuration
JAVA_HOME="/usr/lib/jvm/java-17-openjdk"
JAVA_OPTS="-Xms512m -Xmx2048m -Djava.awt.headless=true"
OPENAUTOMATE_BASE_DIR="/data/open-automate"
SPRING_PROFILES_ACTIVE="prod"
SPRING_DATASOURCE_PASSWORD="<SECURE_POSTGRES_PASSWORD>"
OPENAUTOMATE_INITIAL_ADMIN_EMAIL="super_admin@cdac.in"
OPENAUTOMATE_INITIAL_ADMIN_PASSWORD="<TEMPORARY_INITIAL_ADMIN_PASSWORD>"
EOF

sudo chmod 600 /etc/tomcat/tomcat.conf
```

### Step 4.7: Configure Systemd & Start Tomcat Service
```bash
# Create systemd drop-in override for tomcat service
sudo mkdir -p /etc/systemd/system/tomcat.service.d
sudo tee /etc/systemd/system/tomcat.service.d/override.conf << 'EOF'
[Unit]
After=network.target postgresql-18.service
Wants=postgresql-18.service
EOF

# Reload systemd and enable Tomcat
sudo systemctl daemon-reload
sudo systemctl enable --now tomcat
sudo systemctl status tomcat
```

---

## 5. Build Artifacts on Development Machine

### Step 5.1: Build Backend WAR
```bash
cd backend
mvn clean package -DskipTests
# Output: backend/target/openautomate-backend-0.1.0-SNAPSHOT.war
```

### Step 5.2: Build Frontend Static Bundle
```bash
cd ../frontend
npm ci
npm run build
# Output: frontend/dist/ directory
```

### Step 5.3: Package Browser Extension
```bash
cd ../extension
npm run build
node scripts/package.js
# Output: extension/dist/openautomate-extension.zip
```

---

## 6. Control Plane Deployment Instructions

### Step 6.1: Deploy Backend WAR to Tomcat 10
```bash
# 1. Stop Tomcat
sudo systemctl stop tomcat

# 2. Clear default Tomcat root application in /var/lib/tomcat/webapps/
sudo rm -rf /var/lib/tomcat/webapps/ROOT /var/lib/tomcat/webapps/ROOT.war

# 3. Copy backend WAR as ROOT.war to /var/lib/tomcat/webapps/
sudo cp openautomate-backend-0.1.0-SNAPSHOT.war /var/lib/tomcat/webapps/ROOT.war
sudo chown tomcat:tomcat /var/lib/tomcat/webapps/ROOT.war
sudo chmod 640 /var/lib/tomcat/webapps/ROOT.war

# 4. Copy Browser Extension ZIP package into downloads directory
sudo cp openautomate-extension.zip /data/open-automate/downloads/openautomate-extension.zip
sudo chown tomcat:tomcat /data/open-automate/downloads/openautomate-extension.zip
sudo chmod 644 /data/open-automate/downloads/openautomate-extension.zip

# 5. Start Tomcat
sudo systemctl start tomcat
```

### Step 6.2: Deploy Frontend Static Build to Nginx
```bash
sudo mkdir -p /var/www/openautomate/frontend
sudo cp -r frontend/dist/* /var/www/openautomate/frontend/
sudo chown -R nginx:nginx /var/www/openautomate/frontend
sudo chmod -R 755 /var/www/openautomate/frontend
```

### Step 6.3: Configure Nginx Reverse Proxy with TLS
Create or edit `/etc/nginx/conf.d/openautomate.conf`:

```nginx
# 1. HTTP Redirect to HTTPS
server {
    listen 80;
    server_name egov-oam.pune.cdac.in localhost;
    return 301 https://$host$request_uri;
}

# 2. HTTPS Authoritative Production Server
server {
    listen 443 ssl http2;
    server_name egov-oam.pune.cdac.in;

    # TLS Certificates (Replace with authoritative certificate paths)
    ssl_certificate /etc/pki/tls/certs/egov-oam.crt;
    ssl_certificate_key /etc/pki/tls/private/egov-oam.key;
    ssl_protocols TLSv1.2 TLSv1.3;
    ssl_ciphers HIGH:!aNULL:!MD5;
    ssl_prefer_server_ciphers on;

    # Max file upload size (Raised to 100M for Playwright trace zips and screenshots)
    client_max_body_size 100M;
    client_body_buffer_size 128k;
    client_body_temp_path /var/lib/nginx/tmp/client_body 1 2;

    # Frontend React SPA
    location / {
        root /var/www/openautomate/frontend;
        index index.html;
        try_files $uri $uri/ /index.html;
    }

    # Reverse Proxy REST API calls to Tomcat 10
    location /api/ {
        proxy_pass http://127.0.0.1:8080/api/;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_set_header X-Forwarded-Port $server_port;

        # Cookie and Header Forwarding
        proxy_cookie_path / /;
        proxy_pass_header Set-Cookie;

        # HTTP/1.1 & Long-Polling Headroom for Distributed Worker Polling
        proxy_http_version 1.1;
        proxy_read_timeout 120s;
        proxy_connect_timeout 60s;
        proxy_send_timeout 60s;

        # Disable buffering for real-time telemetry streaming
        proxy_buffering off;
    }

    # Playwright Trace Viewer Assets
    location /trace-viewer/ {
        proxy_pass http://127.0.0.1:8080/trace-viewer/;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    }
}
```

Test and reload Nginx:
```bash
sudo nginx -t
sudo systemctl enable --now nginx
sudo systemctl reload nginx
```

---

## 7. Firewall & SELinux Adjustments (AlmaLinux Specific)

AlmaLinux 10 enforces `firewalld` and SELinux by default:

### Step 7.1: Configure Firewall Ports
```bash
# Open public web ports (HTTP and HTTPS)
sudo firewall-cmd --permanent --add-service=http
sudo firewall-cmd --permanent --add-service=https
sudo firewall-cmd --reload

# Verify internal services are NOT exposed publicly:
# Tomcat port 8080 and PostgreSQL port 5432 must NOT appear in external zones
sudo firewall-cmd --list-all
```

### Step 7.2: Configure SELinux Policies
```bash
# Allow Nginx reverse proxy to connect to Tomcat over loopback (port 8080)
sudo setsebool -P httpd_can_network_connect 1

# Allow Nginx to read frontend static files in /var/www/
sudo chcon -Rt httpd_sys_content_t /var/www/openautomate/frontend
```

---

## 8. Standalone Execution Worker Deployment Guide (Milestone 11)

When Milestone 11 is authorized, the standalone worker daemon executes as an independent service:

### Step 8.1: Create Dedicated Service User & Directories
```bash
# Create non-login system user for the execution worker
sudo useradd -r -s /sbin/nologin -d /opt/openautomate/worker -m openautomate-worker

# Create configuration and logging directories
sudo mkdir -p /opt/openautomate/worker/bin
sudo mkdir -p /etc/openautomate/worker
sudo mkdir -p /var/log/openautomate/worker
sudo mkdir -p /data/open-automate/worker/playwright-browsers

# Assign least-privilege ownership
sudo chown -R openautomate-worker:openautomate-worker /opt/openautomate/worker
sudo chown -R openautomate-worker:openautomate-worker /etc/openautomate/worker
sudo chown -R openautomate-worker:openautomate-worker /var/log/openautomate/worker
sudo chown -R openautomate-worker:openautomate-worker /data/open-automate/worker
sudo chmod -R 750 /opt/openautomate/worker /etc/openautomate/worker /data/open-automate/worker
```

### Step 8.2: Deploy Worker Executable JAR
Copy `openautomate-worker.jar` from development build into `/opt/openautomate/worker/`:
```bash
sudo cp openautomate-worker.jar /opt/openautomate/worker/openautomate-worker.jar
sudo chown openautomate-worker:openautomate-worker /opt/openautomate/worker/openautomate-worker.jar
sudo chmod 750 /opt/openautomate/worker/openautomate-worker.jar
```

### Step 8.3: Configure Worker Environment & Properties
Create `/etc/openautomate/worker/worker.env`:
```bash
sudo tee /etc/openautomate/worker/worker.env << 'EOF'
# OpenAutomate Worker Environment Variables
JAVA_HOME=/usr/lib/jvm/java-17-openjdk
PLAYWRIGHT_BROWSERS_PATH=/data/open-automate/worker/playwright-browsers
OPENAUTOMATE_WORKER_CONTROL_PLANE_URL=https://egov-oam.pune.cdac.in
OPENAUTOMATE_WORKER_BOOTSTRAP_TOKEN=<GENERATED_WORKER_BOOTSTRAP_TOKEN>
OPENAUTOMATE_WORKER_ID=worker-alma10-01
OPENAUTOMATE_WORKER_MAX_CONCURRENCY=2
EOF

sudo chmod 600 /etc/openautomate/worker/worker.env
sudo chown openautomate-worker:openautomate-worker /etc/openautomate/worker/worker.env
```

### Step 8.4: Install Playwright Browsers for Worker Fat JAR
Because `openautomate-worker.jar` is a Spring Boot fat JAR, invoke the Playwright CLI using Spring Boot's `PropertiesLauncher` or the built-in CLI flag:
```bash
# 1. Install OS Native Libraries on AlmaLinux 10 Host
sudo dnf install -y alsa-lib atk cups-libs gtk3 libXcomposite libXdamage libXrandr mesa-libgbm nss pango libxkbcommon

# 2. Download Playwright Browser Binaries into dedicated worker cache
sudo -u openautomate-worker PLAYWRIGHT_BROWSERS_PATH=/data/open-automate/worker/playwright-browsers \
  java -Dloader.main=com.microsoft.playwright.CLI -jar /opt/openautomate/worker/openautomate-worker.jar install
```

### Step 8.5: Create Systemd Unit (`openautomate-worker.service`)
Create `/etc/systemd/system/openautomate-worker.service`:

```ini
[Unit]
Description=OpenAutomate Distributed Execution Worker
After=network.target network-online.target
Wants=network-online.target

[Service]
Type=simple
User=openautomate-worker
Group=openautomate-worker
EnvironmentFile=/etc/openautomate/worker/worker.env
WorkingDirectory=/opt/openautomate/worker
ExecStart=/usr/bin/java -Xms256m -Xmx1024m -Djava.awt.headless=true -jar /opt/openautomate/worker/openautomate-worker.jar
Restart=on-failure
RestartSec=10
LimitNOFILE=65536
StandardOutput=journal
StandardError=journal

[Install]
WantedBy=multi-user.target
```

Enable and start the worker service:
```bash
sudo systemctl daemon-reload
sudo systemctl enable --now openautomate-worker
sudo systemctl status openautomate-worker
```

---

## 9. Operational Verification, Logging & Diagnostics

### Step 9.1: Verify Control Plane Health & Initial Login
1. **Check Logs**:
   ```bash
   # Application log
   tail -f /data/open-automate/logs/application.log

   # Tomcat Catalina log
   tail -f /var/log/tomcat/catalina.$(date +%Y-%m-%d).log
   ```
2. **Access Web Application**:
   Navigate to `https://egov-oam.pune.cdac.in/`.
   Login with initial credentials configured in `tomcat.conf`:
   - **Email**: `super_admin@cdac.in`
   - **Password**: `<TEMPORARY_INITIAL_ADMIN_PASSWORD>`
   Complete mandatory first-time password reset.

### Step 9.2: Verify Standalone Worker Daemon (Planned Milestone 11)
Check worker daemon registration and heartbeats in journalctl:
```bash
sudo journalctl -u openautomate-worker -f
```
Expected output:
```text
[main] INFO com.openautomate.worker.WorkerApplication - Connecting to Control Plane at https://egov-oam.pune.cdac.in
[main] INFO com.openautomate.worker.WorkerRegistryClient - Registered worker 'worker-alma10-01' (ONLINE). Session token acquired.
[worker-heartbeat-1] INFO com.openautomate.worker.WorkerHeartbeatService - Heartbeat emitted. Active concurrency: 0/2
[worker-poller-1] INFO com.openautomate.worker.WorkerPollingService - Long-polling for assignments...
```

---

## 10. Backup, Safety & Rollback Procedures

### Step 10.1: Pre-Upgrade Database Backup
Before applying any new Flyway migrations:
```bash
sudo -u postgres pg_dump -d openautomate -Fc > /var/lib/pgsql/openautomate_backup_pre_v13.dump
```

### Step 10.2: Rollback Procedure (Emergency Recovery)
If an upgrade or worker failure occurs:
1. **Stop Worker Service**:
   ```bash
   sudo systemctl stop openautomate-worker
   ```
2. **Rollback Backend WAR**:
   ```bash
   sudo systemctl stop tomcat
   sudo cp /var/lib/tomcat/webapps/ROOT.war.bak /var/lib/tomcat/webapps/ROOT.war
   sudo systemctl start tomcat
   ```
3. **Restore Database if Necessary**:
   ```bash
   sudo -u postgres pg_restore -d openautomate --clean /var/lib/pgsql/openautomate_backup_pre_v13.dump
   ```
4. **Restore Nginx Configuration**:
   ```bash
   sudo cp /etc/nginx/conf.d/openautomate.conf.bak /etc/nginx/conf.d/openautomate.conf
   sudo systemctl reload nginx
   ```
