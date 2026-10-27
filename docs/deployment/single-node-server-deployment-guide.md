# OpenAutomate — Single-Node Production Deployment Guide

> **Scope**: This guide provides the complete, authoritative, and battle-tested production deployment manual for OpenAutomate on a single-node Linux server with an external/mounted storage volume (e.g., `/mnt/openautomate` or an attached cloud block storage volume like AWS EBS, GCP Persistent Disk, or DigitalOcean Block Storage).

---

## 1. Volume Mount & Storage Architecture

When deploying OpenAutomate in production, **all disk-heavy and stateful assets** can be directed entirely to your mounted volume so that nothing consumes the server's root filesystem or root disk partition.

```
/mnt/openautomate/                      <-- Mounted Persistent Volume
├── workspaces/                         <-- Projects, YAML definitions, and Git repos (.git init)
│   ├── proj-alpha/
│   │   ├── .git/                       <-- Git repository initialized directly on volume
│   │   ├── automate.yaml
│   │   ├── objects/
│   │   ├── tests/
│   │   └── suites/
│   └── .quarantine/                    <-- Quarantined orphaned project directories
├── artifacts/                          <-- Heavy test execution data (traces, screenshots, reports)
│   └── proj-alpha/
│       └── executions/
│           └── exec-123/
│               ├── traces/trace.zip    <-- Compressed Playwright trace archives
│               ├── screenshots/        <-- PNG failure screenshots
│               ├── report.json
│               └── report.html
├── logs/                               <-- 16 structured functional logs & compressed archives
│   ├── application.log
│   ├── execution.log
│   └── *.log.gz                        <-- Historical daily/size rotated gzip archives
├── data/                               <-- Internal application metadata and caches
└── playwright-browsers/                <-- Chromium, Firefox & WebKit browser binaries (~800MB)
```

---

## 2. Single-Variable Volume Configuration (`OPENAUTOMATE_BASE_DIR`)

OpenAutomate supports **single-variable mounted volume configuration**. Instead of configuring half a dozen individual path variables, you can set a single environment variable:

```bash
export OPENAUTOMATE_BASE_DIR="/mnt/openautomate"
```

When `OPENAUTOMATE_BASE_DIR` (or `openautomate.base-dir`) is configured, OpenAutomate **automatically derives and initializes** all subsystem storage locations under that root:

| Subsystem | Derived Storage Location | Behavior Under `OPENAUTOMATE_BASE_DIR` |
| :--- | :--- | :--- |
| **Project Workspaces & Git Repos** | `<base-dir>/workspaces` | All new projects and their **Git repositories (`git init`)** are created here. |
| **Workspace Security Whitelist** | `<base-dir>/workspaces` | Project creation and imports are automatically confined to `<base-dir>/workspaces`. |
| **Centralized Artifacts Root** | `<base-dir>/artifacts` | **Centralized storage mode is automatically activated**. All heavy execution evidence (`trace.zip`, `.png` screenshots, downloadable reports) is stored here. |
| **Functional Application Logs** | `<base-dir>/logs` | All 16 structured functional logs and compressed `.log.gz` archives are written here. |
| **Application Internal Data** | `<base-dir>/data` | Projects registry cache and operational file metadata are stored here. |
| **Playwright Browser Binaries** | `<base-dir>/playwright-browsers` | Headless Chromium, Firefox, and WebKit browser engines are downloaded and executed from the volume rather than `~/.cache`. |

---

## 3. Optional Granular Overrides

If your infrastructure requires specific assets to reside on separate disks (e.g., execution artifacts on an S3-backed mount, logs on an ELK-ingested disk, and workspaces on a high-IOPS NVMe volume), OpenAutomate allows individual granular overrides. **Granular variables always take precedence over `OPENAUTOMATE_BASE_DIR`**:

| Environment Variable | Default When `OPENAUTOMATE_BASE_DIR` is Set | Custom Override Example | Purpose |
| :--- | :--- | :--- | :--- |
| **`OPENAUTOMATE_DEFAULT_WORKSPACE`** | `<base-dir>/workspaces` | `/mnt/nvme/workspaces` | Overrides project workspace root. |
| **`OPENAUTOMATE_ALLOWED_WORKSPACES`** | `<base-dir>/workspaces` | `/mnt/nvme/workspaces,/mnt/shared` | Overrides allowed workspace path whitelist. |
| **`OPENAUTOMATE_ARTIFACTS_DIR`** | `<base-dir>/artifacts` | `/mnt/s3-storage/artifacts` | Overrides centralized artifacts root. |
| **`OPENAUTOMATE_STORAGE_MODE`** | `CENTRALIZED` | `LOCAL` or `CENTRALIZED` | Explicitly toggles artifact storage mode. |
| **`OPENAUTOMATE_LOG_DIR`** | `<base-dir>/logs` | `/var/log/openautomate` | Overrides log directory for Log4j 2 and Log Explorer. |
| **`OPENAUTOMATE_DATA_DIR`** | `<base-dir>/data` | `/var/lib/openautomate` | Overrides internal data cache directory. |
| **`PLAYWRIGHT_BROWSERS_PATH`** | `<base-dir>/playwright-browsers` | `/opt/playwright/browsers` | Overrides browser binaries installation path. |

### Database & Node Configuration

| Environment Variable | Recommended Value | Purpose |
| :--- | :--- | :--- |
| **`SPRING_DATASOURCE_URL`** | `jdbc:postgresql://<db-host>:5432/<db-name>` | PostgreSQL JDBC connection URL. |
| **`SPRING_DATASOURCE_USERNAME`** | `openautomate_user` | PostgreSQL database username. |
| **`SPRING_DATASOURCE_PASSWORD`** | `<your-secure-db-password>` | PostgreSQL database password. |
| **`OPENAUTOMATE_NODE_ID`** | `prod-node-1` | Node identifier stamped on structured logs and execution heartbeats. |
| **`OPENAUTOMATE_CORS_ALLOWED_ORIGINS`** | `https://your-domain.com` | Comma-separated list of allowed origins (if frontend and backend are on different domains/ports). |

---

## 4. Initial Administrator User Provisioning

OpenAutomate features an **automatic first-admin bootstrap service** ([`AdminBootstrapService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/auth/AdminBootstrapService.java)).

### How It Works:
1. When OpenAutomate starts up against a new, empty database (`user count == 0`), it automatically triggers the bootstrap process.
2. You can control the admin credentials using environment variables:

```bash
# Option A: Specify your desired admin email and password explicitly:
export OPENAUTOMATE_INITIAL_ADMIN_EMAIL="admin@yourcompany.com"
export OPENAUTOMATE_INITIAL_ADMIN_PASSWORD="YourSecurePassword123!"
```

3. **Automatic Random Password Generation (If Password is Omitted)**:
   If you set `OPENAUTOMATE_INITIAL_ADMIN_EMAIL` (or leave it to default `admin@openautomate.local`) and **do NOT** provide `OPENAUTOMATE_INITIAL_ADMIN_PASSWORD`, the system will:
   - Generate a cryptographically secure 16-character random password using `SecureRandom`.
   - Set `must_change_password = true` on the account.
   - **Print an ASCII box once to the terminal stdout / systemd log**:

   ```text
   ================================================================================
     [OPENAUTOMATE] INITIAL ADMINISTRATOR ACCOUNT PROVISIONED
     Email:               admin@yourcompany.com
     Temporary Password:  eX9_bK72mQ0pA-1z
     Action Required:     Password change is REQUIRED upon first login.
   ================================================================================
   ```

4. **Security Invariant**:
   - Once the administrator user is created in PostgreSQL, `AdminBootstrapService` will **never** run again.
   - On all future restarts, since `user count > 0`, bootstrap is automatically skipped.
   - You can then log into the web UI at `https://your-domain.com/login` and navigate to **Admin Console $\rightarrow$ User Directory** (`/admin/users`) to onboard, invite, or manage new platform users.

---

## 5. Automatic Database Creation (Flyway Migrations)

**YES, Flyway will automatically create all tables, indexes, constraints, and audit log structures on first run.**

In [`backend/src/main/resources/application.properties`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/application.properties), Flyway is pre-configured with:
```properties
spring.flyway.enabled=true
spring.flyway.locations=classpath:db/migration
spring.flyway.baseline-on-migrate=true
spring.jpa.hibernate.ddl-auto=validate
```

### What Happens On First Launch:
1. Spring Boot connects to your target PostgreSQL database.
2. Flyway automatically creates the internal tracking table `flyway_schema_history`.
3. Flyway scans `classpath:db/migration` and executes all migrations in sequential order:
   - `V1__baseline_openautomate_schema.sql` (Users, Roles, Projects, Git Credentials, Executions, Artifacts, Audit Logs).
   - `V2__service_accounts_and_api_tokens.sql` (Personal Access Tokens & Machine Accounts).
   - `V3__stage_9a_cancellation_and_lifecycle.sql` (Execution Cancellation Tracking).
   - `V4__stage_9b_parallel_execution.sql` (Multi-Worker Execution Columns).
   - `V5__stage_9c_heartbeats_and_lease_recovery.sql` (Worker Leases & Claim Generation Fencing).
   - `V6__stage_9d_data_driven_execution.sql` (Data-Driven Test Providers).
   - `V7__stage_9e_persistent_suite_scheduling.sql` (Suite Schedules & Idempotency Keys).
   - `V8__centralized_data_manager.sql` (Centralized Datasets & CSV/JSON Rows).
   - `V9__imported_playwright_traces.sql` (External Trace Archive Ingestion).
   - `V10__security_audit_actor_index.sql` (Audit Log Query Optimizations).
   - `V11__security_audit_lower_user_email_index.sql` (Case-Insensitive Email Index).
4. Hibernate validates the database against JPA entities (`ddl-auto=validate`), ensuring 100% schema consistency.
5. `AdminBootstrapService` creates the first administrator user.

**Zero manual SQL scripts or table setups are required.** You only need to provide an empty PostgreSQL database.

---

## 6. Spring Boot Profiles (`dev`, `test`, `prod`)

OpenAutomate uses a clean, profile-separated Spring Boot configuration architecture:

```
backend/src/main/resources/
├── application.properties         <-- Common base configuration across all profiles
├── application-dev.properties     <-- Active by default: plain HTTP, localhost DB, dev cookie settings
├── application-prod.properties    <-- Production: Nginx reverse proxy headers, secure HTTPS cookies, prod DB
└── application-test.properties    <-- Automated testing: mock MVC cookies, temp directories, test DB
```

### Profile Switching:
In [`backend/src/main/resources/application.properties`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/application.properties), the active profile property is defined as:
```properties
spring.profiles.active=${SPRING_PROFILES_ACTIVE:dev}
```

* **Local Development (`dev`)**: Default when nothing is set.
* **Automated Tests (`test`)**: Activated automatically during `mvn test` via `@ActiveProfiles("test")`.
* **Production Server (`prod`)**: Activate on your server by setting:
  ```bash
  export SPRING_PROFILES_ACTIVE=prod
  ```
  or in `/etc/openautomate/openautomate.env`:
  ```ini
  SPRING_PROFILES_ACTIVE=prod
  ```
  or via CLI parameter:
  ```bash
  java -jar openautomate-backend.jar --spring.profiles.active=prod
  ```

### Profile Responsibilities:

| Feature / Setting | Common (`application.properties`) | Dev (`application-dev.properties`) | Prod (`application-prod.properties`) | Test (`application-test.properties`) |
| :--- | :--- | :--- | :--- | :--- |
| **Active Profile** | `${SPRING_PROFILES_ACTIVE:dev}` | — | — | — |
| **Port** | `${PORT:8080}` | 8080 | 8080 | 8080 |
| **Reverse Proxy** | — | `none` (direct) | `framework` (Nginx `X-Forwarded-*`) | `none` |
| **Cookie Secure** | — | `false` (plain HTTP) | `true` (HTTPS only) | `false` |
| **Database URL** | Driver & Flyway config | `localhost:5432/openautomate` | `postgres.internal:5432/openautomate_prod` | `localhost:5432/openautomate_test` |
| **Volume & Paths** | Hierarchical fallbacks | Local (`user.home`) | Mount Volume (`base-dir`) | Java `tmpdir` |

---

## 7. Step-by-Step Server Deployment Guide

### Step 1: Prepare the Mounted Volume on the Linux Server

```bash
# 1. Create directory structure on your mounted volume
sudo mkdir -p /mnt/openautomate/{workspaces,artifacts,logs,data,playwright-browsers}

# 2. Assign ownership to the user running the application (e.g., 'openautomate' or 'ubuntu')
sudo chown -R $USER:$USER /mnt/openautomate
sudo chmod -R 750 /mnt/openautomate
```

### Step 2: Install System Dependencies (Java 17 & Playwright Linux Libraries)

On Ubuntu/Debian:
```bash
# Install Java 17 LTS and Node.js 18+
sudo apt update
sudo apt install -y openjdk-17-jdk git curl

# Install Playwright browser dependencies (required on headless Linux)
# Playwright uses system libraries for Chromium, Firefox, and WebKit
sudo npx playwright install-deps
```

### Step 3: Build the Application Artifacts

From your local machine or CI/CD runner:

```bash
# 1. Build the Frontend Production Bundle
cd frontend
npm ci
npm run build
# -> Generates optimized static assets in frontend/dist/

# 2. Build the Backend Executable JAR
cd ../backend
mvn clean package -DskipTests
# -> Generates executable JAR: backend/target/openautomate-backend-0.1.0-SNAPSHOT.jar
```

Copy `backend/target/openautomate-backend-0.1.0-SNAPSHOT.jar` and `frontend/dist/` to your server (e.g., to `/opt/openautomate/`).

### Step 4: Install Playwright Browsers to the Mounted Volume

Run the browser installation once on the server, pointing to the mounted volume:

```bash
export PLAYWRIGHT_BROWSERS_PATH=/mnt/openautomate/playwright-browsers
npx playwright install chromium firefox webkit
```

---

## 8. Production Systemd Service & Environment Configuration

Create an environment configuration file:
`/etc/openautomate/openautomate.env`

```ini
# Active Spring Profile (prod activates Nginx SSL headers & HTTPS secure cookies)
SPRING_PROFILES_ACTIVE=prod

# Server Port
PORT=8080

# PostgreSQL Connection
SPRING_DATASOURCE_URL=jdbc:postgresql://postgres.internal:5432/openautomate_prod
SPRING_DATASOURCE_USERNAME=openautomate
SPRING_DATASOURCE_PASSWORD=YourDatabasePasswordHere

# Single Mounted Volume Base Directory (Recommended)
# Workspaces, Git repositories, execution artifacts (CENTRALIZED mode),
# functional logs, data, and Playwright browsers are all allocated automatically under this root!
OPENAUTOMATE_BASE_DIR=/mnt/openautomate

# Node Identity
OPENAUTOMATE_NODE_ID=prod-node-1

# Initial Admin Bootstrap (Optional: omit password to auto-generate)
OPENAUTOMATE_INITIAL_ADMIN_EMAIL=admin@yourcompany.com
OPENAUTOMATE_INITIAL_ADMIN_PASSWORD=InitialAdminPassword123!
```

Set secure permissions on the secret file:
```bash
sudo chmod 600 /etc/openautomate/openautomate.env
```

Create the systemd service file:
`/etc/systemd/system/openautomate.service`

```ini
[Unit]
Description=OpenAutomate Enterprise Automation Backend
After=network.target postgresql.service

[Service]
Type=simple
User=openautomate
Group=openautomate
WorkingDirectory=/opt/openautomate
EnvironmentFile=/etc/openautomate/openautomate.env
ExecStart=/usr/bin/java -Xms1g -Xmx4g -jar /opt/openautomate/openautomate-backend.jar
Restart=always
RestartSec=10
LimitNOFILE=65536

# Sandboxing & security protections
PrivateTmp=true
ProtectSystem=full

[Install]
WantedBy=multi-user.target
```

Enable and start the service:
```bash
sudo systemctl daemon-reload
sudo systemctl enable openautomate
sudo systemctl start openautomate
sudo systemctl status openautomate
```

To view the startup logs and initial administrator credentials banner:
```bash
journalctl -u openautomate -f
```

---

## 9. Nginx Reverse Proxy Configuration (Production)

Deploy Nginx on the server to serve the React frontend static build, handle SSL/TLS, and proxy `/api/` and `/trace-viewer/` to Spring Boot on port 8080.

> [!NOTE]
> **Zero CORS & Built-in Cookie Security**: Because Nginx serves both the frontend (`/`) and the API (`/api/`) on the same domain (`https://automation.yourcompany.com`), browser requests are **same-origin**, which eliminates CORS errors entirely.
> Furthermore, [`application.properties`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/application.properties) comes pre-configured with `server.forward-headers-strategy=framework` and `server.servlet.session.cookie.secure=true`, so Spring Security automatically trusts Nginx's `X-Forwarded-Proto` header and restricts `JSESSIONID` cookies to HTTPS out of the box.

`/etc/nginx/sites-available/openautomate.conf`

```nginx
server {
    listen 80;
    server_name automation.yourcompany.com;
    return 301 https://$host$request_uri;
}

server {
    listen 443 ssl http2;
    server_name automation.yourcompany.com;

    # SSL Certificates
    ssl_certificate /etc/letsencrypt/live/automation.yourcompany.com/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/automation.yourcompany.com/privkey.pem;
    ssl_protocols TLSv1.2 TLSv1.3;
    ssl_ciphers HIGH:!aNULL:!MD5;

    # Max upload size (for dataset uploads & trace imports)
    client_max_body_size 150M;

    # 1. Serve Frontend React Static Build
    root /opt/openautomate/frontend/dist;
    index index.html;

    location / {
        try_files $uri $uri/ /index.html;
    }

    # 2. Reverse Proxy REST API Requests to Spring Boot
    location /api/ {
        proxy_pass http://127.0.0.1:8080/api/;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_read_timeout 300s;
        proxy_connect_timeout 60s;
    }

    # 3. Live Tail Server-Sent Events (SSE) Streaming
    location /api/v1/admin/logs/stream {
        proxy_pass http://127.0.0.1:8080/api/v1/admin/logs/stream;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header Connection '';
        proxy_buffering off;
        proxy_cache off;
        proxy_read_timeout 3600s;
        chunked_transfer_encoding on;
    }

    # 4. Embedded Playwright Trace Viewer Assets
    location /trace-viewer/ {
        proxy_pass http://127.0.0.1:8080/trace-viewer/;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
    }
}
```

Enable site and reload Nginx:
```bash
sudo ln -s /etc/nginx/sites-available/openautomate.conf /etc/nginx/sites-enabled/
sudo nginx -t
sudo systemctl reload nginx
```

---

## 10. Verification & First-Login Checklist

1. **Verify Database**: Connect to PostgreSQL and check that Flyway tables exist:
   ```bash
   psql -U openautomate -d openautomate_prod -c "\dt"
   ```
   You should see 19 tables including `projects`, `executions`, `users`, and `suite_schedules`.
2. **Verify Mounted Volume Permissions**: Check that directories inside `/mnt/openautomate/` were created and written to by the application.
3. **Log in to Web UI**:
   - Open `https://automation.yourcompany.com` in your browser.
   - Enter your initial administrator email and password.
   - If a random password was generated, enter the temporary password from `journalctl -u openautomate`. You will immediately be prompted to choose a new permanent password.
4. **Onboard Users**:
   - Navigate to the **Admin Console $\rightarrow$ User Directory** in the top navigation or sidebar.
   - Click **Create User** to provision team members with roles (`ROLE_USER` or `ROLE_ADMIN`).
5. **Create First Project**:
   - Click **New Project**.
   - Verify that your project directory and Git repo (`.git`) are created under `/mnt/openautomate/workspaces/<projectId>/`.

