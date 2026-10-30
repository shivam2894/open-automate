# OpenAutomate — AlmaLinux 10 & Apache Tomcat 10 Deployment Guide

> **Scope**: Authoritative, production-grade deployment guide for OpenAutomate on a single-node **AlmaLinux 10** server with **Apache Tomcat 10** (Java 17 / Jakarta EE 10), **Nginx** (Reverse Proxy & React Static Host), and **PostgreSQL 18**.
> **Key Architecture Principle**: Unified single-root base directory (`openautomate.base-dir`). All operational directories (`workspaces`, `artifacts`, `logs`, `data`, `playwright-browsers`, `downloads`) are immutably derived under this root.

---

## 1. Architecture Overview & Port Layout

The architecture splits responsibilities cleanly on a single AlmaLinux 10 host:
- **Nginx (Port 80)**: Front-facing web server. Serves the React SPA static build, acts as the single entry point for clients, and transparently reverse-proxies `/api/*` and `/trace-viewer/*` to Tomcat.
- **Apache Tomcat 10 (Port 8080)**: Application server running Spring Boot 3 as `ROOT.war` (Jakarta EE 10 / Servlet 6.0). Binds locally to `127.0.0.1:8080` (or `0.0.0.0:8080`).
- **PostgreSQL 18 (Port 5432)**: Database storing users, roles, project memberships, executions, schedules, and audit events. Bound to `127.0.0.1:5432` (`localhost`).

| Component | Service | Port | Binding | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| **Reverse Proxy & UI** | Nginx | `80` | `0.0.0.0:80` | Serves React SPA static files and proxies `/api/*` and `/trace-viewer/*` to Tomcat. |
| **Backend API** | Apache Tomcat 10 | `8080` | `127.0.0.1:8080` | Executes OpenAutomate Spring Boot 3 WAR (`ROOT.war`). |
| **Database** | PostgreSQL 18 | `5432` | `127.0.0.1:5432` (`localhost`) | Relational persistence, metadata, advisory locks, and Flyway schema. |

```
                       [ Client Web Browser ]
                                 │
                     HTTP Request on Port 80
                   (http://egov-oam.pune.cdac.in)
                                 │
                                 ▼
                     ┌───────────────────────┐
                     │     Nginx (Port 80)   │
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
                               │    PostgreSQL    │   │  Base Storage Directory   │
                               │  localhost:5432  │   │   /data/open-automate/    │
                               │ openautomate_user│   │ (workspaces, logs,        │
                               └──────────────────┘   │  artifacts, browsers,...) │
                                                      └───────────────────────────┘
```

> [!NOTE]
> **Database Host & Credentials**:
> - **Host**: `localhost` (`jdbc:postgresql://localhost:5432/openautomate`) is 100% correct because PostgreSQL and Tomcat run on the same AlmaLinux machine.
> - **Username**: `openautomate_user` (authoritative PostgreSQL user with ownership of database `openautomate`).

---

## 2. Frontend & Backend Interaction via Nginx Reverse Proxy

### 2.1 How Frontend Interacts with Backend
1. **Single-Origin Routing (No CORS Issues)**:
   - When a user accesses `http://egov-oam.pune.cdac.in/`, Nginx serves `index.html` and static JS/CSS bundles.
   - The React frontend makes all backend calls using relative URLs starting with `/api/v1/...` (defined in `frontend/src/api/client.ts`: `const BASE_URL = '/api/v1'`).
   - The browser issues these requests to `http://egov-oam.pune.cdac.in/api/v1/...` — the **exact same origin** (same protocol `http`, same domain `egov-oam.pune.cdac.in`, same port `80`).
   - Because it is same-origin, the browser does not block requests under CORS policies.
2. **Reverse Proxy Dispatch**:
   - Nginx receives `/api/` requests and proxies them internally to Tomcat at `http://127.0.0.1:8080/api/`.
   - Nginx receives `/trace-viewer/` requests and proxies them to Tomcat at `http://127.0.0.1:8080/trace-viewer/` (Playwright execution traces).
3. **Session Cookie (`JSESSIONID`) Handling**:
   - When Tomcat authenticates a user, it issues a `Set-Cookie: JSESSIONID=...; Path=/; SameSite=Lax`.
   - Nginx forwards this header directly to the client browser.
   - On subsequent calls, the browser automatically attaches the `Cookie: JSESSIONID=...` header.
4. **CSRF Protection (`XSRF-TOKEN`)**:
   - Spring Security provides cookie-based CSRF protection via `CookieCsrfTokenRepository.withHttpOnlyFalse()`.
   - Tomcat sends cookie `XSRF-TOKEN` to the browser with `HttpOnly=false`.
   - On mutating requests (`POST`, `PUT`, `DELETE`, `PATCH`), `frontend/src/api/client.ts` reads `document.cookie` for `XSRF-TOKEN` and sets the HTTP request header `X-XSRF-TOKEN`.
   - Because frontend and backend share the same origin, the JavaScript frontend has direct access to read the `XSRF-TOKEN` cookie.

---

## 3. Backend Properties Configuration (`application.properties` & `application-dev.properties`)

### 3.1 What Backend Properties Need to be Configured wrt Frontend?

| Configuration Item | Key in Properties File | Required Production Value | Why It Is Critical for Frontend Interaction |
| :--- | :--- | :--- | :--- |
| **Context Path** | (default / unset) | Root context `/` (WAR deployed as `ROOT.war`) | Ensures `/api/v1/...` matches controllers directly without an application prefix. |
| **Plain HTTP Cookies** | `server.servlet.session.cookie.secure` | `false` (in `application-dev.properties`) | **Mandatory for plain HTTP**. If set to `true`, modern browsers silently discard the session cookie over `http://`, breaking login. *(Switch to `true` only if using HTTPS with SSL)*. |
| **Forward Headers** | `server.forward-headers-strategy` | `framework` (or `none` on dev) | Instructs Spring Boot to parse `X-Forwarded-For`, `X-Forwarded-Proto`, and `X-Forwarded-Host` sent by Nginx, recording accurate client IPs in audit logs. |
| **CORS Origins** | `openautomate.cors.allowed-origins` | `http://egov-oam.pune.cdac.in,http://egov-oam.pune.cdac.in:8080` | Safety net allowlist ensuring requests carrying explicit `Origin` headers (e.g. extension, direct port 8080 calls) are never rejected by Spring Security. |
| **Database User** | `spring.datasource.username` | `openautomate_user` | Authoritative PostgreSQL username. |
| **Database Password** | `spring.datasource.password` | `postgres` (or custom server password) | PostgreSQL user password. |
| **Base Directory** | `openautomate.base-dir` | `${OPENAUTOMATE_BASE_DIR:${user.home}/.openautomate}` | Single root for all operational files (`/data/open-automate`). |

### 3.2 Authoritative Properties in `backend/src/main/resources/application.properties`
```properties
# Active Spring Profile (defaults to 'dev' when SPRING_PROFILES_ACTIVE is unset)
spring.profiles.active=${SPRING_PROFILES_ACTIVE:dev}

# Single Authoritative Root Directory
# All operational subdirectories are immutably derived under this root:
#   - Workspaces:          <base-dir>/workspaces
#   - Logs:                <base-dir>/logs
#   - Artifacts:           <base-dir>/artifacts
#   - Data:                <base-dir>/data
#   - Playwright Browsers: <base-dir>/playwright-browsers
#   - Downloads:           <base-dir>/downloads
openautomate.base-dir=${OPENAUTOMATE_BASE_DIR:${user.home}/.openautomate}

# Logging configuration (strictly derived from base-dir)
openautomate.logging.dir=${openautomate.base-dir}/logs
openautomate.logging.node-id=${OPENAUTOMATE_NODE_ID:node-1}

# Initial Administrator Provisioning Configuration
openautomate.initial-admin.email=${OPENAUTOMATE_INITIAL_ADMIN_EMAIL:super_admin@cdac.in}
openautomate.initial-admin.password=${OPENAUTOMATE_INITIAL_ADMIN_PASSWORD:Admin@123456}
```

### 3.3 Authoritative Properties in `backend/src/main/resources/application-dev.properties`
```properties
# Plain HTTP session cookie security (allows cookies over http://egov-oam.pune.cdac.in)
server.servlet.session.cookie.secure=false
server.forward-headers-strategy=framework
openautomate.execution.allow-local-navigation=true

# CDAC Server Local PostgreSQL Connection (localhost)
spring.datasource.url=${SPRING_DATASOURCE_URL:jdbc:postgresql://localhost:5432/openautomate}
spring.datasource.username=${SPRING_DATASOURCE_USERNAME:openautomate_user}
spring.datasource.password=${SPRING_DATASOURCE_PASSWORD:postgres}

# Explicit CORS Whitelist for CDAC domain & ports
openautomate.cors.allowed-origins=http://egov-oam.pune.cdac.in,http://egov-oam.pune.cdac.in:8080,http://localhost:5173,http://localhost:5174
```

---

## 4. Derived Absolute Paths Architecture

OpenAutomate enforces a strict **Single-Root Base Directory Architecture**. You do **not** configure individual path environment variables (`OPENAUTOMATE_DEFAULT_WORKSPACE`, `OPENAUTOMATE_ARTIFACTS_DIR`, `PLAYWRIGHT_BROWSERS_PATH`, etc.). Everything is derived immutably:

If `OPENAUTOMATE_BASE_DIR=/data/open-automate`, the system automatically establishes:

```
/data/open-automate/
├── workspaces/            <-- Project directories, Git repositories, test & object YAML definitions
├── logs/                  <-- Application and audit logs (written by Log4j 2, viewed in Admin Console)
├── artifacts/             <-- Execution reports (HTML/JSON), screenshots, videos, and trace bundles
├── data/                  <-- Operational metadata and projects registry (projects-registry.json)
├── playwright-browsers/   <-- Downloaded browser binaries managed by Playwright
└── downloads/             <-- Browser extension distribution ZIP package (Stage E6)
```

> [!IMPORTANT]
> **Base Directory Selection on AlmaLinux**:
> - **Default (Zero Env Vars)**: If `OPENAUTOMATE_BASE_DIR` is unset, the application uses `${user.home}/.openautomate`. For user `tomcat`, this resolves to `/var/lib/tomcat/.openautomate`.
> - **Recommended Production Mount (`/data/open-automate`)**: Set `OPENAUTOMATE_BASE_DIR=/data/open-automate` in `/var/lib/tomcat/bin/setenv.sh` (or `/etc/tomcat/tomcat.conf` / Tomcat systemd service) so that all storage resides on your designated data volume.

---

## 5. Server Preparation on AlmaLinux 10

Execute the following commands as `root` (or with `sudo`) on the AlmaLinux 10 machine:

### Step 5.1: Install Java 17, Nginx, PostgreSQL 18 & Playwright Multi-Browser Dependencies
OpenAutomate executes automated tests across **Chromium**, **Firefox**, and **WebKit**. On Linux, each browser engine requires specific shared libraries (especially WebKit, which requires GStreamer multimedia plugins and ICU/Soup libraries).

```bash
# 1. Update AlmaLinux packages
sudo dnf update -y

# 2. Enable EPEL and CodeReady Linux Builder (CRB) repositories (required for multimedia & WebKit packages)
sudo dnf install -y epel-release
sudo dnf config-manager --set-enabled crb 2>/dev/null || sudo dnf config-manager --set-enabled powertools 2>/dev/null || true

# 3. Install OpenJDK 17 LTS, Git, Nginx, and build utilities
sudo dnf install -y java-17-openjdk java-17-openjdk-devel git nginx

# 4. Install system dependencies for Chromium, Firefox, and WebKit:
# Chromium & General Display Libraries
sudo dnf install -y \
  nss nspr mesa-libgbm alsa-lib libX11 libXcomposite \
  libXdamage libXext libXfixes libXrandr libXcursor libXi \
  libXrender libXtst pango cairo atk at-spi2-atk \
  gtk3 libdrm libxkbcommon libxkbcommon-x11 dbus-libs \
  expat fontconfig freetype glib2 flac-libs libevent \
  mesa-libEGL mesa-libGL

# Firefox Additional Dependencies
sudo dnf install -y dbus-glib libXt

# WebKit Multimedia, Networking & Typography (GStreamer, WebP, WOFF2, ICU, Soup)
sudo dnf install -y \
  gstreamer1 gstreamer1-plugins-base gstreamer1-plugins-good \
  gstreamer1-plugins-bad-free libsoup3 libicu libjpeg-turbo \
  libpng libwebp libxml2 libxslt gnutls woff2 harfbuzz libsecret

# 5. Install PostgreSQL 18 via official PGDG repository (EL-10)
sudo dnf install -y https://download.postgresql.org/pub/repos/yum/reporpms/EL-10-x86_64/pgdg-redhat-repo-latest.noarch.rpm
sudo dnf install -y postgresql18-server postgresql18 postgresql18-contrib

# Initialize PostgreSQL 18 database cluster
sudo /usr/pgsql-18/bin/postgresql-18-setup initdb

# Enable and start PostgreSQL 18 service
sudo systemctl enable --now postgresql-18
sudo systemctl status postgresql-18
```

### Step 5.2: Configure PostgreSQL 18 Database & Superuser (`openautomate_user`)
Log in to PostgreSQL as user `postgres` and create the `openautomate_user` with superuser privileges and the `openautomate` database:

```bash
# Connect as postgres user
sudo -iu postgres

# Create superuser openautomate_user and database openautomate
psql << 'EOF'
CREATE USER openautomate_user WITH SUPERUSER PASSWORD 'postgres';
CREATE DATABASE openautomate OWNER openautomate_user;
GRANT ALL PRIVILEGES ON DATABASE openautomate TO openautomate_user;
\q
EOF

# Exit postgres shell back to root/admin user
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

### Step 5.3: Package-Based Installation of Apache Tomcat 10 (Jakarta EE 10)
Install Apache Tomcat 10 via the AlmaLinux DNF package manager:

```bash
# Install Tomcat 10 and webapp management packages
sudo dnf install -y tomcat tomcat-webapps tomcat-admin-webapps
```

The package-based installation standardizes the system paths:
- **Web Applications Directory**: `/var/lib/tomcat/webapps/` (where `ROOT.war` is deployed)
- **Tomcat Logs Directory**: `/var/log/tomcat/` (where datewise `catalina.<YYYY-MM-DD>.log` server logs are generated)
- **Configuration Directory**: `/etc/tomcat/`
- **Environment Configuration**: `/etc/tomcat/tomcat.conf`
- **System Service**: `tomcat.service` (managed by `systemctl`)
- **System User & Group**: `tomcat:tomcat` (created automatically by the package manager)

### Step 5.4: Prepare Persistent Base Storage (`/data/open-automate`)
Create the base storage root and its derived operational subdirectories:
```bash
# Create base root and all 6 derived subdirectories
sudo mkdir -p /data/open-automate/{workspaces,artifacts,logs,data,playwright-browsers,downloads}

# Grant full ownership to package-installed user tomcat
sudo chown -R tomcat:tomcat /data/open-automate
sudo chmod -R 775 /data/open-automate
```

### Step 5.5: Configure Tomcat Environment Variables (`/etc/tomcat/tomcat.conf`)
In package-based Tomcat installations, environment variables are loaded directly from `/etc/tomcat/tomcat.conf`.
Ensure `JAVA_HOME` matches your installed JDK (e.g. `/usr/lib/jvm/java-17-temurin-jdk` for Eclipse Temurin, or `/usr/lib/jvm/jre-17-openjdk` for RHEL OpenJDK).

You can confirm your exact `JAVA_HOME` by running:
```bash
dirname $(dirname $(readlink -f $(which java)))
```

Append the configuration to `/etc/tomcat/tomcat.conf`:
```bash
sudo tee -a /etc/tomcat/tomcat.conf << 'EOF'

# OpenAutomate Application Configuration
JAVA_HOME="/usr/lib/jvm/java-17-temurin-jdk"
JAVA_OPTS="-Xms512m -Xmx2048m -Djava.awt.headless=true"
OPENAUTOMATE_BASE_DIR="/data/open-automate"
SPRING_PROFILES_ACTIVE="dev"
EOF
```

### Step 5.6: Configure Systemd & Start Tomcat Service
The package manager provides `/usr/lib/systemd/system/tomcat.service`. To ensure Tomcat starts after PostgreSQL 18:

```bash
# Create systemd drop-in override for tomcat service
sudo mkdir -p /etc/systemd/system/tomcat.service.d
sudo tee /etc/systemd/system/tomcat.service.d/override.conf << 'EOF'
[Unit]
After=network.target postgresql-18.service
Wants=postgresql-18.service
EOF

# Reload systemd and enable Tomcat to start on boot
sudo systemctl daemon-reload
sudo systemctl enable --now tomcat
sudo systemctl status tomcat
```

---

## 6. Build Artifacts on Development Machine

Build both the backend WAR and the React frontend static bundle:

### Step 6.1: Build Backend WAR
```bash
cd backend
mvn clean package -DskipTests
# Output artifact: backend/target/openautomate-backend-0.1.0-SNAPSHOT.war
```
*(Note: `backend/pom.xml` is pre-configured with `<packaging>war</packaging>` and `spring-boot-starter-tomcat` with `<scope>provided</scope>`)*.

### Step 6.2: Build Frontend Static Bundle
```bash
cd ../frontend
npm ci
npm run build
# Output artifact: frontend/dist/ directory
```

### Step 6.3: Package Browser Extension (Stage E6)
```bash
cd ../extension
npm run build
node scripts/package.js
# Output artifact: extension/dist/openautomate-extension.zip
```

---

## 7. Deployment Instructions

### Step 7.1: Deploy Backend WAR to Tomcat 10
Deploy the application as `ROOT.war` in `/var/lib/tomcat/webapps/` to serve the backend at `/api/v1/...` directly:

```bash
# 1. Stop Tomcat
systemctl stop tomcat

# 2. Clear default Tomcat root application in /var/lib/tomcat/webapps/
rm -rf /var/lib/tomcat/webapps/ROOT /var/lib/tomcat/webapps/ROOT.war

# 3. Copy backend WAR as ROOT.war to /var/lib/tomcat/webapps/
cp openautomate-backend-0.1.0-SNAPSHOT.war /var/lib/tomcat/webapps/ROOT.war
chown tomcat:tomcat /var/lib/tomcat/webapps/ROOT.war

# 4. Copy Browser Extension ZIP package into downloads directory (Stage E6)
cp openautomate-extension.zip /data/open-automate/downloads/openautomate-extension.zip
chown tomcat:tomcat /data/open-automate/downloads/openautomate-extension.zip
chmod 644 /data/open-automate/downloads/openautomate-extension.zip

# 5. Start Tomcat
systemctl start tomcat
```

### Step 7.2: Deploy Frontend Static Build to Nginx
1. **Copy the frontend build files**:
   ```bash
   mkdir -p /var/www/openautomate/frontend
   cp -r frontend/dist/* /var/www/openautomate/frontend/
   chown -R nginx:nginx /var/www/openautomate/frontend
   chmod -R 755 /var/www/openautomate/frontend
   ```

2. **Configure Nginx**:
   Create or edit `/etc/nginx/conf.d/openautomate.conf`:

   ```nginx
   server {
       listen 80;
       server_name egov-oam.pune.cdac.in localhost;

       # Max file upload size (matches Spring Boot multipart limit)
       client_max_body_size 10M;

       # 1. Frontend React SPA
       location / {
           root /var/www/openautomate/frontend;
           index index.html;
           try_files $uri $uri/ /index.html;
       }

       # 2. Reverse Proxy REST API calls to Tomcat 10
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

           # WebSocket Support (for future real-time streams)
           proxy_http_version 1.1;
           proxy_set_header Upgrade $http_upgrade;
           proxy_set_header Connection "upgrade";
       }

       # 3. Playwright Trace Viewer Assets
       location /trace-viewer/ {
           proxy_pass http://127.0.0.1:8080/trace-viewer/;
           proxy_set_header Host $host;
           proxy_set_header X-Real-IP $remote_addr;
           proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
       }
   }
   ```

3. **Test and Restart Nginx**:
   ```bash
   nginx -t
   systemctl enable nginx
   systemctl restart nginx
   ```

### Step 7.3: Install Playwright Browser Binaries (Chromium, Firefox, WebKit)
OpenAutomate supports cross-browser testing across **Chromium**, **Firefox**, and **WebKit**.
Once Tomcat extracts the WAR into `/var/lib/tomcat/webapps/ROOT`, run the Playwright CLI to download the required browser binaries directly into `/data/open-automate/playwright-browsers`:

```bash
# Download and install Chromium, Firefox, WebKit, and ffmpeg as user tomcat:
sudo -u tomcat PLAYWRIGHT_BROWSERS_PATH=/data/open-automate/playwright-browsers \
  java -cp "/var/lib/tomcat/webapps/ROOT/WEB-INF/lib/*" \
  com.microsoft.playwright.CLI install

# (Optional) Verify or install any distro-specific missing shared libraries:
sudo PLAYWRIGHT_BROWSERS_PATH=/data/open-automate/playwright-browsers \
  java -cp "/var/lib/tomcat/webapps/ROOT/WEB-INF/lib/*" \
  com.microsoft.playwright.CLI install-deps
```

Ensure ownership of the browser directory remains with user `tomcat`:
```bash
chown -R tomcat:tomcat /data/open-automate/playwright-browsers
```

---

## 8. Firewall & SELinux Adjustments (AlmaLinux Specific)

AlmaLinux 10 enforces `firewalld` and SELinux by default. Run the following commands to permit inbound web traffic and allow Nginx to connect to Tomcat:

### Step 8.1: Open Port 80 in Firewall
```bash
firewall-cmd --permanent --add-service=http
firewall-cmd --reload
```

### Step 8.2: Configure SELinux Policies
```bash
# Allow Nginx reverse proxy to connect to Tomcat over loopback (port 8080)
setsebool -P httpd_can_network_connect 1

# Allow Nginx to read frontend static files in /var/www/
chcon -Rt httpd_sys_content_t /var/www/openautomate/frontend
```

---

## 9. Verification & First Login

1. **Check Tomcat & Application Logs**:
   ```bash
   # View OpenAutomate application log:
   tail -f /data/open-automate/logs/application.log

   # Or view datewise Tomcat catalina log in /var/log/tomcat/:
   tail -f /var/log/tomcat/catalina.$(date +%Y-%m-%d).log
   ```
   You will observe:
   - Flyway migrating database schema up to `V12`.
   - Cluster node registration and storage initialization.
   - Initial Admin provisioning log:
     ```text
     ================================================================================
       [OPENAUTOMATE] INITIAL ADMINISTRATOR ACCOUNT PROVISIONED
       Email:               super_admin@cdac.in
       Temporary Password:  Admin@123456
       Action Required:     Password change is REQUIRED upon first login.
     ================================================================================
     ```

2. **Access OpenAutomate in Browser**:
   Open:
   ```text
   http://egov-oam.pune.cdac.in/
   ```
   - Login with:
     - **Email**: `super_admin@cdac.in`
     - **Password**: `Admin@123456`
   - Complete the mandatory first-time password change.
3. **Verify Browser Extension In-App Download (Stage E6)**:
   - In the top-right header, click the **Extension** status badge.
   - The Extension Pairing modal opens.
   - Click **Download Extension (.zip)**.
   - Verify that `openautomate-extension.zip` is downloaded successfully from `/api/v1/downloads/openautomate-extension.zip`.
4. **Verify Manual Backend Health Check**:
   - In the bottom-left sidebar footer, click **Check Backend Health**.
   - Verify it immediately displays `Status: Healthy (200 OK)` with the current timestamp.

---

## 10. Summary Checklist of Key Configurations

| Checkpoint | Verified State | Notes |
| :--- | :--- | :--- |
| **Packaging** | `war` | `backend/pom.xml` has `<packaging>war</packaging>` with provided Tomcat. |
| **Servlet Initializer** | Active | `OpenAutomateApplication.java` extends `SpringBootServletInitializer`. |
| **Tomcat Context** | `/` (Root) | WAR deployed as `/var/lib/tomcat/webapps/ROOT.war`. |
| **Base Directory** | `/data/open-automate` | Single root for `workspaces`, `logs`, `artifacts`, `data`, `playwright-browsers`, `downloads`. |
| **PostgreSQL User** | `openautomate_user` | Configured in `application-dev.properties` and database. |
| **Database Host** | `localhost:5432` | Same-machine loopback connection. |
| **Cookie Security** | `cookie.secure=false` | Configured in `application-dev.properties` to allow sessions over plain HTTP. |
| **Reverse Proxy Headers** | `forward-headers-strategy=framework` | Parses Nginx `X-Forwarded-*` headers for audit logging. |
| **SPA Routing** | `try_files $uri $uri/ /index.html;` | Configured in Nginx to prevent 404s on browser page refresh. |
| **SELinux** | `httpd_can_network_connect 1` | Enabled to allow Nginx to proxy to Tomcat port 8080. |
