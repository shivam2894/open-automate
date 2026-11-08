# OpenAutomate — Phase 09: Docker & Deployment Architecture

> **Document Status**: Canonical Architecture Specification  
> **Target Baseline**: Java 21 LTS | Spring Boot 3.4.1+ GA | PostgreSQL 18.3 | RabbitMQ 3.13+ | Redis 7.2+ | Playwright 1.48+  
> **Deployment Target**: AlmaLinux 10 Host VM (`egov-oam.pune.cdac.in`) | Root Storage `/data/open-automate/`  
> **Execution Mode**: STRICT DESIGN-ONLY — Awaiting Phase Authorization  

---

## 1. Executive Summary & Architectural Scope

Phase 09 defines the complete containerization and container deployment architecture for OpenAutomate. It governs the transition from the legacy bare-metal deployment topology (Tomcat 10 `ROOT.war`, standalone PostgreSQL service, unmanaged Node.js processes, and local browser execution) to an enterprise-grade, 16-container Docker Compose infrastructure stack.

### Core Architectural Invariants
1. **Zero Control Plane Browser Execution**: The Control Plane container (`openautomate-control-plane`) never spawns browser processes in production. It contains no Chromium/Firefox binaries and lacks the Docker socket.
2. **Zero Inbound Worker Exposure**: Browser worker containers (`openautomate-worker-1..3`) expose zero inbound network ports. They connect strictly outbound to RabbitMQ, Redis, and Control Plane HTTP APIs.
3. **No Docker Socket Mounting**: Neither the Control Plane nor worker containers have access to `/var/run/docker.sock`. Container orchestration is externalized to host-level system services and CI/CD pipelines.
4. **Least-Privilege Container Identity**: All application containers run as dedicated non-root users (`UID 10001:10001`). Host volume mounts strictly map to POSIX UID 10001 permissions with AlmaLinux SELinux `:Z` multi-category relabeling flags.
5. **Strict Network Segmentation**: Three isolated Docker bridge networks (`frontend-net`, `backend-net`, `telemetry-net`) partition edge traffic, operational persistence/messaging, and observability telemetry.

---

## 2. Multi-Container Topology Ledger (16 Containers)

The OpenAutomate production stack consists of 16 coordinated container services managed under a single unified Docker Compose manifest (`docker/docker-compose.yml`):

| Container Name | Base Image / Runtime | Inbound Ports (Host:Container) | Connected Networks | Volume Mounts (`/data/open-automate/`) | Security / RunAs |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `openautomate-nginx` | `nginx:1.27-alpine` | `80:80`, `443:443` | `frontend-net`, `telemetry-net` | `/data/open-automate/nginx/` | `nginx:101` |
| `openautomate-control-plane` | `eclipse-temurin:21-jre-alpine` | None (Internal 8080 app; 8081 mgmt strictly on `telemetry-net`) | `frontend-net`, `backend-net`, `telemetry-net` | `/data/open-automate/projects/`<br/>`/data/open-automate/artifacts/` | `appuser:10001` |
| `openautomate-worker-1` | `mcr.microsoft.com/playwright/java:v1.48.0-noble` | None (Zero exposed ports) | `backend-net`, `telemetry-net` | `/dev/shm` (2GB tmpfs) | `worker:10001` |
| `openautomate-worker-2` | `mcr.microsoft.com/playwright/java:v1.48.0-noble` | None (Zero exposed ports) | `backend-net`, `telemetry-net` | `/dev/shm` (2GB tmpfs) | `worker:10001` |
| `openautomate-worker-3` | `mcr.microsoft.com/playwright/java:v1.48.0-noble` | None (Zero exposed ports) | `backend-net`, `telemetry-net` | `/dev/shm` (2GB tmpfs) | `worker:10001` |
| `openautomate-postgres` | `postgres:18.3-alpine` | `127.0.0.1:5432:5432` | `backend-net` | `/data/open-automate/postgres/data/` | `postgres:70` |
| `openautomate-rabbitmq` | `rabbitmq:3.13-management-alpine` | `127.0.0.1:5672:5672`<br/>`127.0.0.1:15672:15672` | `backend-net`, `telemetry-net` | `/data/open-automate/rabbitmq/data/` | `rabbitmq:999` |
| `openautomate-redis-cache` | `redis:7.2-alpine` | `127.0.0.1:6379:6379` | `backend-net` | (In-memory tmpfs / volatile) | `redis:999` |
| `openautomate-redis-state` | `redis:7.2-alpine` | `127.0.0.1:6380:6380` | `backend-net` | `/data/open-automate/redis-state/` | `redis:999` |
| `openautomate-prometheus` | `prom/prometheus:v2.54.1` | None (Internal 9090) | `telemetry-net` | `/data/open-automate/prometheus/` | `nobody:65534` |
| `openautomate-grafana` | `grafana/grafana:11.2.0` | None (Internal 3000) | `frontend-net`, `telemetry-net` | `/data/open-automate/grafana/` | `grafana:472` |
| `openautomate-loki` | `grafana/loki:3.1.1` | None (Internal 3100) | `telemetry-net` | `/data/open-automate/loki/` | `loki:10001` |
| `openautomate-tempo` | `grafana/tempo:2.6.0` | None (Internal 3200, 4317) | `telemetry-net` | `/data/open-automate/tempo/` | `tempo:10001` |
| `openautomate-alloy` | `grafana/alloy:v1.3.1` | None (Internal 12345, 4317/4318) | `backend-net`, `telemetry-net` | `/data/open-automate/alloy/` | `root` (system metrics) |
| `openautomate-alertmanager` | `prom/alertmanager:v0.27.0` | None (Internal 9093) | `telemetry-net` | `/data/open-automate/alertmanager/` | `nobody:65534` |
| `openautomate-postgres-exporter`| `prometheuscommunity/postgres-exporter:v0.15.0`| None (Internal 9187) | `backend-net`, `telemetry-net` | None | `nobody:65534` |

---

## 3. Dedicated Multi-Stage Dockerfile Specifications

### 3.1 Control Plane Dockerfile (`docker/Dockerfile.control-plane`)

```dockerfile
# syntax=docker/dockerfile:1.7
# Stage 1: Build Application
FROM maven:3.9.9-eclipse-temurin-21-alpine AS builder
WORKDIR /workspace

# Cache dependency layer
COPY pom.xml ./
COPY execution-core/pom.xml execution-core/
COPY backend/pom.xml backend/
COPY worker/pom.xml worker/
RUN mvn dependency:go-offline -B

# Build modules (skipping tests for deterministic build image; tests run in CI pipeline)
COPY execution-core execution-core/
COPY backend backend/
RUN mvn clean package -pl backend -am -DskipTests -B

# Stage 2: Production Minimal JRE Runtime
FROM eclipse-temurin:21-jre-alpine AS runtime

# Install dumb-init for POSIX signal handling and curl for Actuator health checks
RUN apk add --no-cache dumb-init curl bash && \
    addgroup -g 10001 appgroup && \
    adduser -u 10001 -G appgroup -s /bin/sh -D appuser

WORKDIR /app

# Copy executable jar from builder
COPY --from=builder --chown=appuser:appgroup /workspace/backend/target/backend-*.jar /app/openautomate-control-plane.jar

# Configuration and data mount points
RUN mkdir -p /data/open-automate/projects /data/open-automate/artifacts /app/config && \
    chown -R appuser:appgroup /data/open-automate /app

USER 10001:10001

EXPOSE 8080

ENV JAVA_OPTS="-XX:+UseG1GC -XX:+UseStringDeduplication -XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"

HEALTHCHECK --interval=15s --timeout=5s --start-period=30s --retries=3 \
  CMD curl -f http://localhost:8080/actuator/health/readiness || exit 1

ENTRYPOINT ["/usr/bin/dumb-init", "--"]
CMD ["sh", "-c", "exec java $JAVA_OPTS -jar /app/openautomate-control-plane.jar"]
```

### 3.2 Playwright Worker Dockerfile (`docker/Dockerfile.worker`)

```dockerfile
# syntax=docker/dockerfile:1.7
# Stage 1: Build Worker Fat JAR
FROM maven:3.9.9-eclipse-temurin-21-alpine AS builder
WORKDIR /workspace

COPY pom.xml ./
COPY execution-core/pom.xml execution-core/
COPY backend/pom.xml backend/
COPY worker/pom.xml worker/
RUN mvn dependency:go-offline -B

COPY execution-core execution-core/
COPY worker worker/
RUN mvn clean package -pl worker -am -DskipTests -B

# Stage 2: Playwright Ubuntu Base with Pre-installed Browser Engines
FROM mcr.microsoft.com/playwright/java:v1.48.0-noble AS runtime

ENV DEBIAN_FRONTEND=noninteractive

# Install OpenJDK 21, dumb-init, curl
RUN apt-get update && \
    apt-get install -y --no-install-recommends openjdk-21-jre-headless dumb-init curl bash ca-certificates && \
    rm -rf /var/lib/apt/lists/* && \
    groupadd -g 10001 workergroup && \
    useradd -u 10001 -g workergroup -m -s /bin/bash workeruser

WORKDIR /opt/openautomate-worker

COPY --from=builder --chown=workeruser:workergroup /workspace/worker/target/worker-*.jar /opt/openautomate-worker/worker-daemon.jar

# Provide writeable temporary execution directory
RUN mkdir -p /opt/openautomate-worker/tmp && \
    chown -R workeruser:workergroup /opt/openautomate-worker

USER 10001:10001

# Worker has ZERO inbound listening ports
ENV JAVA_OPTS="-XX:+UseG1GC -XX:+UseStringDeduplication -XX:MaxRAMPercentage=70.0 -XX:+ExitOnOutOfMemoryError"
ENV PLAYWRIGHT_BROWSERS_PATH=/ms-playwright

HEALTHCHECK --interval=20s --timeout=5s --start-period=15s --retries=3 \
  CMD test -f /tmp/worker-heartbeat.alive || exit 1

ENTRYPOINT ["/usr/bin/dumb-init", "--"]
CMD ["sh", "-c", "exec java $JAVA_OPTS -jar /opt/openautomate-worker/worker-daemon.jar"]
```

---

## 4. Network Segmentation & Firewall Isolation Matrix

Docker Compose defines 3 isolated custom bridge networks with strict cross-communication policies:

```
                    ┌───────────────────────────────┐
                    │    Host Inbound (80, 443)     │
                    └───────────────┬───────────────┘
                                    │
                                    ▼
                    ┌───────────────────────────────┐
                    │       openautomate-nginx      │
                    └───────┬───────────────┬───────┘
                            │               │
            frontend-net    │               │  telemetry-net (DEV_ADMIN proxy)
                            ▼               ▼
      ┌───────────────────────────┐   ┌───────────────────────────┐
      │openautomate-control-plane │   │   openautomate-grafana    │
      └─────────────┬─────────────┘   └─────────────┬─────────────┘
                    │                               │
        backend-net │                               │ telemetry-net
  ┌─────────────────┼──────────────────┐            │
  ▼                 ▼                  ▼            ▼
┌──────────────┐ ┌──────────────┐ ┌──────────────┐┌──────────────┐
│  postgres    │ │   rabbitmq   │ │ redis-cache  ││  prometheus  │
│  (Port 5432) │ │ (Port 5672)  │ │ (Port 6379)  ││  loki        │
└──────────────┘ └──────┬───────┘ └──────────────┘│  tempo       │
                        │ backend-net             │  alloy       │
            ┌───────────┴───────────┐             │  alertmanager│
            ▼                       ▼             └──────────────┘
  ┌───────────────────┐   ┌───────────────────┐
  │openautomate-worker│   │  redis-state      │
  │   (1, 2, 3)       │   │  (Port 6380)      │
  └───────────────────┘   └───────────────────┘
```

### Network Membership Rules
1. **`frontend-net`**:
   - Members: `openautomate-nginx`, `openautomate-control-plane`, `openautomate-grafana`.
   - Purpose: Inbound client HTTP/HTTPS requests, Vite SPA frontend assets, WebSocket STOMP connections, and secure reverse proxy to Grafana dashboards for `ROLE_DEV_ADMIN`.
   - Edge Proxy Security Rules:
     - `location /grafana/`: Reverse-proxied to `openautomate-grafana:3000` enforced by `auth_request /api/v1/auth/verify-dev-admin;` (restricting direct Grafana access strictly to authenticated `ROLE_DEV_ADMIN` sessions).
     - `location = /api/v1/incidents/webhook { return 403; }`: External edge access is explicitly blocked with 403 Forbidden to guarantee Alertmanager incident webhooks are accepted exclusively from internal bridge `telemetry-net`.
     - Management port 8081 (`/actuator/**`) publishes zero host ports and has zero location mappings in Nginx, residing strictly on `telemetry-net`.
2. **`backend-net`**:
   - Members: `openautomate-control-plane`, `openautomate-worker-1..3`, `openautomate-postgres`, `openautomate-rabbitmq`, `openautomate-redis-cache`, `openautomate-redis-state`, `openautomate-postgres-exporter`.
   - Purpose: Operational data exchange, AMQP queues, Redis cache/state, PostgreSQL queries, and internal HTTP artifact streaming from worker to control plane.
3. **`telemetry-net`**:
   - Members: `openautomate-control-plane`, `openautomate-worker-1..3`, `openautomate-alloy`, `openautomate-prometheus`, `openautomate-grafana`, `openautomate-loki`, `openautomate-tempo`, `openautomate-alertmanager`, `openautomate-rabbitmq`, `openautomate-postgres-exporter`.
   - Purpose: Outbound OTLP trace and log push, Prometheus metric scraping, Alertmanager incident delivery, and internal Grafana datasource queries.

---

## 5. Storage Architecture, SELinux Relabeling & Volume Mounts

All persistent host volumes reside under `/data/open-automate/` on the AlmaLinux 10 host:

```bash
/data/open-automate/
├── postgres/
│   └── data/               # PostgreSQL WAL and database files (0700 postgres:postgres)
├── rabbitmq/
│   └── data/               # Mnesia cluster directory and message stores (0700 999:999)
├── redis-state/
│   └── appendonlydir/      # AOF persistence files (0700 999:999)
├── projects/               # Git-backed project workspaces (0750 10001:10001)
├── artifacts/              # Centralized immutable test artifacts (0750 10001:10001)
├── loki/
│   └── chunks/             # Compressed log chunks (0750 10001:10001)
├── prometheus/
│   └── tsdb/               # Metric time series blocks (0750 65534:65534)
├── tempo/
│   └── wal/                # Distributed trace blocks (0750 10001:10001)
├── grafana/
│   └── data/               # Grafana sqlite and dashboard plugins (0750 472:472)
├── alertmanager/
│   └── data/               # Alert notification states and silences (0750 65534:65534)
└── nginx/
    ├── conf.d/             # Nginx reverse proxy configurations
    └── certs/              # SSL/TLS certificates and private keys (0400 root:root)
```

### AlmaLinux SELinux `:Z` Volume Flag Enforcement
In AlmaLinux 10, SELinux runs in `Enforcing` mode by default. All bind mounts in `docker-compose.yml` MUST append the `:Z` flag (e.g., `/data/open-automate/artifacts:/data/open-automate/artifacts:Z`). This instructs Docker to relabel the host directory content with the private unshared container label `container_file_t`, preventing permission denied (`EACCES`) errors during container I/O operations.

---

## 6. Complete Production Docker Compose Specification (`docker/docker-compose.yml`)

```yaml
version: '3.8'

networks:
  frontend-net:
    driver: bridge
    internal: false
  backend-net:
    driver: bridge
    internal: true
  telemetry-net:
    driver: bridge
    internal: true

volumes:
  postgres-data:
    driver: local
    driver_opts:
      type: none
      o: bind
      device: /data/open-automate/postgres/data
  rabbitmq-data:
    driver: local
    driver_opts:
      type: none
      o: bind
      device: /data/open-automate/rabbitmq/data
  redis-state-data:
    driver: local
    driver_opts:
      type: none
      o: bind
      device: /data/open-automate/redis-state
  projects-data:
    driver: local
    driver_opts:
      type: none
      o: bind
      device: /data/open-automate/projects
  artifacts-data:
    driver: local
    driver_opts:
      type: none
      o: bind
      device: /data/open-automate/artifacts
  prometheus-data:
    driver: local
    driver_opts:
      type: none
      o: bind
      device: /data/open-automate/prometheus/tsdb
  grafana-data:
    driver: local
    driver_opts:
      type: none
      o: bind
      device: /data/open-automate/grafana/data
  loki-data:
    driver: local
    driver_opts:
      type: none
      o: bind
      device: /data/open-automate/loki/chunks
  tempo-data:
    driver: local
    driver_opts:
      type: none
      o: bind
      device: /data/open-automate/tempo/wal
  alertmanager-data:
    driver: local
    driver_opts:
      type: none
      o: bind
      device: /data/open-automate/alertmanager/data

services:
  # 1. Reverse Proxy & Frontend Webserver
  openautomate-nginx:
    image: nginx:1.27-alpine
    container_name: openautomate-nginx
    restart: unless-stopped
    ports:
      - "80:80"
      - "443:443"
    volumes:
      - /data/open-automate/nginx/conf.d:/etc/nginx/conf.d:ro,Z
      - /data/open-automate/nginx/certs:/etc/nginx/certs:ro,Z
      - ../frontend/dist:/usr/share/nginx/html:ro,Z
    networks:
      - frontend-net
      - telemetry-net
    depends_on:
      openautomate-control-plane:
        condition: service_healthy
      openautomate-grafana:
        condition: service_healthy
    deploy:
      resources:
        limits:
          cpus: '1.0'
          memory: 512M

  # 2. Control Plane (Spring Boot 3.4+ / Java 21)
  openautomate-control-plane:
    build:
      context: ..
      dockerfile: docker/Dockerfile.control-plane
    image: openautomate/control-plane:latest
    container_name: openautomate-control-plane
    restart: unless-stopped
    environment:
      SPRING_PROFILES_ACTIVE: production
      SPRING_DATASOURCE_URL: jdbc:postgresql://openautomate-postgres:5432/openautomate
      SPRING_DATASOURCE_USERNAME: ${POSTGRES_USER}
      SPRING_DATASOURCE_PASSWORD: ${POSTGRES_PASSWORD}
      SPRING_RABBITMQ_HOST: openautomate-rabbitmq
      SPRING_RABBITMQ_PORT: 5672
      SPRING_RABBITMQ_USERNAME: ${RABBITMQ_USER}
      SPRING_RABBITMQ_PASSWORD: ${RABBITMQ_PASSWORD}
      SPRING_DATA_REDIS_CACHE_HOST: openautomate-redis-cache
      SPRING_DATA_REDIS_CACHE_PORT: 6379
      SPRING_DATA_REDIS_STATE_HOST: openautomate-redis-state
      SPRING_DATA_REDIS_STATE_PORT: 6380
      OPENAUTOMATE_ARTIFACTS_DIR: /data/open-automate/artifacts
      OPENAUTOMATE_PROJECTS_DIR: /data/open-automate/projects
      MANAGEMENT_SERVER_PORT: 8081
      OTEL_EXPORTER_OTLP_ENDPOINT: http://openautomate-alloy:4318
      OTEL_SERVICE_NAME: openautomate-control-plane
    volumes:
      - projects-data:/data/open-automate/projects:rw,Z
      - artifacts-data:/data/open-automate/artifacts:rw,Z
    networks:
      - frontend-net
      - backend-net
      - telemetry-net
    depends_on:
      openautomate-postgres:
        condition: service_healthy
      openautomate-rabbitmq:
        condition: service_healthy
      openautomate-redis-state:
        condition: service_healthy
    deploy:
      resources:
        limits:
          cpus: '4.0'
          memory: 4096M
        reservations:
          cpus: '1.0'
          memory: 2048M

  # 3-5. Playwright Browser Workers (1, 2, 3)
  openautomate-worker-1:
    build:
      context: ..
      dockerfile: docker/Dockerfile.worker
    image: openautomate/worker:latest
    container_name: openautomate-worker-1
    restart: unless-stopped
    ipc: host
    shm_size: '2gb'
    environment:
      WORKER_ID: worker-node-01
      CONTROL_PLANE_URL: http://openautomate-control-plane:8080
      RABBITMQ_HOST: openautomate-rabbitmq
      RABBITMQ_PORT: 5672
      RABBITMQ_USERNAME: ${RABBITMQ_USER}
      RABBITMQ_PASSWORD: ${RABBITMQ_PASSWORD}
      REDIS_STATE_HOST: openautomate-redis-state
      REDIS_STATE_PORT: 6380
      OTEL_EXPORTER_OTLP_ENDPOINT: http://openautomate-alloy:4318
      OTEL_SERVICE_NAME: openautomate-worker-01
    networks:
      - backend-net
      - telemetry-net
    depends_on:
      openautomate-control-plane:
        condition: service_healthy
      openautomate-rabbitmq:
        condition: service_healthy
    deploy:
      resources:
        limits:
          cpus: '3.0'
          memory: 4096M
        reservations:
          cpus: '1.0'
          memory: 2048M

  openautomate-worker-2:
    build:
      context: ..
      dockerfile: docker/Dockerfile.worker
    image: openautomate/worker:latest
    container_name: openautomate-worker-2
    restart: unless-stopped
    ipc: host
    shm_size: '2gb'
    environment:
      WORKER_ID: worker-node-02
      CONTROL_PLANE_URL: http://openautomate-control-plane:8080
      RABBITMQ_HOST: openautomate-rabbitmq
      RABBITMQ_PORT: 5672
      RABBITMQ_USERNAME: ${RABBITMQ_USER}
      RABBITMQ_PASSWORD: ${RABBITMQ_PASSWORD}
      REDIS_STATE_HOST: openautomate-redis-state
      REDIS_STATE_PORT: 6380
      OTEL_EXPORTER_OTLP_ENDPOINT: http://openautomate-alloy:4318
      OTEL_SERVICE_NAME: openautomate-worker-02
    networks:
      - backend-net
      - telemetry-net
    depends_on:
      openautomate-control-plane:
        condition: service_healthy
      openautomate-rabbitmq:
        condition: service_healthy
    deploy:
      resources:
        limits:
          cpus: '3.0'
          memory: 4096M
        reservations:
          cpus: '1.0'
          memory: 2048M

  openautomate-worker-3:
    build:
      context: ..
      dockerfile: docker/Dockerfile.worker
    image: openautomate/worker:latest
    container_name: openautomate-worker-3
    restart: unless-stopped
    ipc: host
    shm_size: '2gb'
    environment:
      WORKER_ID: worker-node-03
      CONTROL_PLANE_URL: http://openautomate-control-plane:8080
      RABBITMQ_HOST: openautomate-rabbitmq
      RABBITMQ_PORT: 5672
      RABBITMQ_USERNAME: ${RABBITMQ_USER}
      RABBITMQ_PASSWORD: ${RABBITMQ_PASSWORD}
      REDIS_STATE_HOST: openautomate-redis-state
      REDIS_STATE_PORT: 6380
      OTEL_EXPORTER_OTLP_ENDPOINT: http://openautomate-alloy:4318
      OTEL_SERVICE_NAME: openautomate-worker-03
    networks:
      - backend-net
      - telemetry-net
    depends_on:
      openautomate-control-plane:
        condition: service_healthy
      openautomate-rabbitmq:
        condition: service_healthy
    deploy:
      resources:
        limits:
          cpus: '3.0'
          memory: 4096M
        reservations:
          cpus: '1.0'
          memory: 2048M

  # 6. PostgreSQL 18.3
  openautomate-postgres:
    image: postgres:18.3-alpine
    container_name: openautomate-postgres
    restart: unless-stopped
    environment:
      POSTGRES_DB: openautomate
      POSTGRES_USER: ${POSTGRES_USER}
      POSTGRES_PASSWORD: ${POSTGRES_PASSWORD}
      PGDATA: /var/lib/postgresql/data/pgdata
    volumes:
      - postgres-data:/var/lib/postgresql/data/pgdata:rw,Z
    networks:
      - backend-net
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U $$POSTGRES_USER -d openautomate"]
      interval: 10s
      timeout: 5s
      retries: 5
    deploy:
      resources:
        limits:
          cpus: '2.0'
          memory: 4096M

  # 7. RabbitMQ 3.13+ Quorum Cluster
  openautomate-rabbitmq:
    image: rabbitmq:3.13-management-alpine
    container_name: openautomate-rabbitmq
    restart: unless-stopped
    environment:
      RABBITMQ_DEFAULT_USER: ${RABBITMQ_USER}
      RABBITMQ_DEFAULT_PASS: ${RABBITMQ_PASSWORD}
      RABBITMQ_VM_MEMORY_HIGH_WATERMARK: "0.7"
      RABBITMQ_DISK_FREE_LIMIT: "5GB"
    volumes:
      - rabbitmq-data:/var/lib/rabbitmq:rw,Z
    networks:
      - backend-net
      - telemetry-net
    healthcheck:
      test: ["CMD", "rabbitmq-diagnostics", "-q", "ping"]
      interval: 10s
      timeout: 5s
      retries: 5
    deploy:
      resources:
        limits:
          cpus: '2.0'
          memory: 2048M

  # 8. Redis Multi-Tier Cache (allkeys-lru)
  openautomate-redis-cache:
    image: redis:7.2-alpine
    container_name: openautomate-redis-cache
    restart: unless-stopped
    command: ["redis-server", "--maxmemory", "1024mb", "--maxmemory-policy", "allkeys-lru", "--save", ""]
    networks:
      - backend-net
    healthcheck:
      test: ["CMD", "redis-cli", "ping"]
      interval: 5s
      timeout: 3s
      retries: 5
    deploy:
      resources:
        limits:
          cpus: '1.0'
          memory: 1280M

  # 9. Redis Dedicated Persistent State (noeviction + AOF)
  openautomate-redis-state:
    image: redis:7.2-alpine
    container_name: openautomate-redis-state
    restart: unless-stopped
    command: ["redis-server", "--maxmemory", "2048mb", "--maxmemory-policy", "noeviction", "--appendonly", "yes", "--appendfsync", "everysec"]
    volumes:
      - redis-state-data:/data:rw,Z
    networks:
      - backend-net
    healthcheck:
      test: ["CMD", "redis-cli", "ping"]
      interval: 5s
      timeout: 3s
      retries: 5
    deploy:
      resources:
        limits:
          cpus: '1.0'
          memory: 2560M

  # 10. Prometheus
  openautomate-prometheus:
    image: prom/prometheus:v2.54.1
    container_name: openautomate-prometheus
    restart: unless-stopped
    command:
      - '--config.file=/etc/prometheus/prometheus.yml'
      - '--storage.tsdb.path=/prometheus'
      - '--storage.tsdb.retention.time=30d'
      - '--web.enable-remote-write-receiver'
    volumes:
      - /data/open-automate/prometheus/prometheus.yml:/etc/prometheus/prometheus.yml:ro,Z
      - prometheus-data:/prometheus:rw,Z
    networks:
      - telemetry-net
    deploy:
      resources:
        limits:
          cpus: '1.5'
          memory: 2048M

  # 11. Grafana
  openautomate-grafana:
    image: grafana/grafana:11.2.0
    container_name: openautomate-grafana
    restart: unless-stopped
    environment:
      GF_SECURITY_ADMIN_PASSWORD: ${GRAFANA_ADMIN_PASSWORD}
      GF_USERS_ALLOW_SIGN_UP: "false"
      GF_SERVER_SERVE_FROM_SUB_PATH: "true"
      GF_SERVER_ROOT_URL: "%(protocol)s://%(domain)s:%(http_port)s/grafana/"
    volumes:
      - grafana-data:/var/lib/grafana:rw,Z
      - /data/open-automate/grafana/provisioning:/etc/grafana/provisioning:ro,Z
    networks:
      - frontend-net
      - telemetry-net
    healthcheck:
      test: ["CMD-SHELL", "curl -f http://localhost:3000/api/health || exit 1"]
      interval: 15s
      timeout: 5s
      retries: 3
    deploy:
      resources:
        limits:
          cpus: '1.0'
          memory: 1024M

  # 12. Loki (Structured Logs)
  openautomate-loki:
    image: grafana/loki:3.1.1
    container_name: openautomate-loki
    restart: unless-stopped
    command: -config.file=/etc/loki/loki-config.yml
    volumes:
      - /data/open-automate/loki/loki-config.yml:/etc/loki/loki-config.yml:ro,Z
      - loki-data:/loki:rw,Z
    networks:
      - telemetry-net
    deploy:
      resources:
        limits:
          cpus: '1.0'
          memory: 1536M

  # 13. Tempo (Distributed Tracing)
  openautomate-tempo:
    image: grafana/tempo:2.6.0
    container_name: openautomate-tempo
    restart: unless-stopped
    command: -config.file=/etc/tempo/tempo.yml
    volumes:
      - /data/open-automate/tempo/tempo.yml:/etc/tempo/tempo.yml:ro,Z
      - tempo-data:/var/tempo:rw,Z
    networks:
      - telemetry-net
    deploy:
      resources:
        limits:
          cpus: '1.0'
          memory: 1536M

  # 14. Grafana Alloy (Telemetry Collector & Pipeline)
  openautomate-alloy:
    image: grafana/alloy:v1.3.1
    container_name: openautomate-alloy
    restart: unless-stopped
    ports:
      - "127.0.0.1:4317:4317"
      - "127.0.0.1:4318:4318"
    volumes:
      - /data/open-automate/alloy/config.alloy:/etc/alloy/config.alloy:ro,Z
    networks:
      - backend-net
      - telemetry-net
    deploy:
      resources:
        limits:
          cpus: '1.0'
          memory: 1024M

  # 15. Alertmanager
  openautomate-alertmanager:
    image: prom/alertmanager:v0.27.0
    container_name: openautomate-alertmanager
    restart: unless-stopped
    volumes:
      - /data/open-automate/alertmanager/alertmanager.yml:/etc/alertmanager/alertmanager.yml:ro,Z
      - alertmanager-data:/alertmanager:rw,Z
    networks:
      - telemetry-net
    deploy:
      resources:
        limits:
          cpus: '0.5'
          memory: 512M

  # 16. PostgreSQL Metrics Exporter
  openautomate-postgres-exporter:
    image: prometheuscommunity/postgres-exporter:v0.15.0
    container_name: openautomate-postgres-exporter
    restart: unless-stopped
    environment:
      DATA_SOURCE_NAME: "postgresql://${POSTGRES_USER}:${POSTGRES_PASSWORD}@openautomate-postgres:5432/openautomate?sslmode=disable"
    networks:
      - backend-net
      - telemetry-net
    deploy:
      resources:
        limits:
          cpus: '0.5'
          memory: 256M
```

---

## 7. Configuration Management & Secret Injection

All environment credentials are systematically injected via a protected environment file (`/data/open-automate/.env.production`) owned exclusively by `root:root` with mode `0600`:

```bash
# PostgreSQL Credentials
POSTGRES_USER=openautomate_app
POSTGRES_PASSWORD=SECURE_GENERATED_POSTGRES_PASSWORD_REPLACE_ME

# RabbitMQ Credentials
RABBITMQ_USER=openautomate_admin
RABBITMQ_PASSWORD=SECURE_GENERATED_RABBITMQ_PASSWORD_REPLACE_ME

# Grafana Admin Password
GRAFANA_ADMIN_PASSWORD=SECURE_GENERATED_GRAFANA_PASSWORD_REPLACE_ME

# DEV_ADMIN Initial Bootstrap Token (SHA-256 seed)
BOOTSTRAP_DEV_ADMIN_TOKEN=SECURE_256BIT_HEX_INITIAL_BOOTSTRAP_TOKEN
```

---

## 8. Rollout & Rollback Sequence Runbook

### Rollout Step-by-Step Procedure
1. Create all directory trees under `/data/open-automate/` with matching POSIX UID owners.
2. Generate SSL certificates under `/data/open-automate/nginx/certs/`.
3. Render `docker-compose.yml` and `.env.production`.
4. Validate Compose syntax: `docker compose -f /data/open-automate/docker-compose.yml config`.
5. Pull baseline images: `docker compose -f /data/open-automate/docker-compose.yml pull`.
6. Start stateful datastores first: `docker compose up -d openautomate-postgres openautomate-rabbitmq openautomate-redis-state openautomate-redis-cache`.
7. Wait for health checks: `docker compose ps` (all status healthy).
8. Launch Control Plane: `docker compose up -d openautomate-control-plane`.
9. Verify Flyway migrations in logs: `docker compose logs openautomate-control-plane | grep "Flyway Community Edition"`.
10. Launch Workers: `docker compose up -d openautomate-worker-1 openautomate-worker-2 openautomate-worker-3`.
11. Launch Observability stack & Exporters: `docker compose up -d openautomate-alloy openautomate-prometheus openautomate-loki openautomate-tempo openautomate-grafana openautomate-alertmanager openautomate-postgres-exporter`.
12. Launch Edge Nginx: `docker compose up -d openautomate-nginx`.

### Rollback Procedure
If any deployment phase fails or readiness checks do not pass within 120 seconds:
```bash
docker compose -f /data/open-automate/docker-compose.yml down
# Restore data files if mutated
rsync -a --delete /data/open-automate/backups/latest/ /data/open-automate/
systemctl start tomcat
systemctl start postgresql-18
```

---

## 9. Phase 09 Acceptance & Verification Criteria

- [ ] All 16 containers defined with explicit resource limits and health checks.
- [ ] Control Plane container has zero browser binaries and zero Docker socket mount.
- [ ] Worker containers expose zero inbound network ports.
- [ ] Dedicated non-root users (`UID 10001`) enforced across all application containers.
- [ ] Network segmentation partitions `frontend-net`, `backend-net`, and `telemetry-net`.
- [ ] SELinux `:Z` flags present on all persistent volume mounts.
- [ ] Complete `docker-compose.yml` manifest syntax verified.

