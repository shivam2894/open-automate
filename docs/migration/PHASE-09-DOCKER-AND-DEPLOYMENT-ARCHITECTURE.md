# OpenAutomate — Phase 09: Docker & Deployment Architecture

> **Document Status**: Canonical Architecture Specification  
> **Target Baseline**: Java 21 LTS | Spring Boot 4.1.2 | Tomcat 11 | Jackson 3 | PostgreSQL 18.3 | RabbitMQ 3.13+ | Redis 7.2+ | Playwright 1.48+  
> **Observability Baseline**: Grafana Alloy 1.21.3 | Prometheus 3.13.5 | Grafana 11.3.0 | Loki 3.2.0 | Tempo 2.6.0 | Alertmanager 0.28.0  
> **Deployment Target**: AlmaLinux 10 Host VM (`egov-oam.pune.cdac.in`) | Root Storage `/data/open-automate/`  
> **Execution Mode**: STRICT DESIGN-ONLY — Awaiting Authorized Implementation Phase  

---

## 1. Executive Summary & Architectural Scope

Phase 09 defines the complete containerization and deployment architecture for OpenAutomate. It governs the structured transition from the legacy single-host servlet deployment topology (external Tomcat 10 hosting `ROOT.war`, standalone host PostgreSQL service, unmanaged Node.js processes, and local browser execution) to an enterprise-grade, 16-container Docker Compose infrastructure stack.

This specification is strictly **design-only**. It formalizes target deployment contracts, container definitions, network isolation boundaries, storage layout, security controls, and disaster recovery runbooks without asserting that containers have been built, executed, or runtime-qualified on the target environment.

### Core Architectural Invariants
1. **PostgreSQL as Durable Authority**: PostgreSQL 18.3 is the sole durable system of record. Containerized services never bypass database constraints, and state transitions remain strictly governed by the canonical Flyway migrations (`V1` through `V8`).
2. **Zero Control Plane Browser Execution**: The Control Plane container (`openautomate-control-plane`) never spawns browser processes in production. It contains zero Chromium, Firefox, or WebKit binaries and does not mount the Docker socket.
3. **Zero Inbound Worker Exposure**: Browser worker containers (`openautomate-worker-1..3`) expose zero inbound network ports. They connect strictly outbound to RabbitMQ AMQP dispatch queues, Control Plane HTTP artifact upload APIs, Grafana Alloy OTLP ingestion, and controlled browser egress targets.
4. **No Direct Worker Database Access**: Worker containers have no PostgreSQL JDBC driver, possess no database credentials, and have physically zero routable network access to PostgreSQL. All execution coordination is mediated exclusively through RabbitMQ dispatch messages and Control Plane REST APIs.
5. **No Direct Worker Redis Access**: Control Plane owns worker lease validation and heartbeat state in Redis and PostgreSQL. Worker containers possess no Redis credentials and have zero network connectivity to Redis Cache or Redis State.
6. **No Docker Socket Mounting**: Neither the Control Plane nor worker containers have access to `/var/run/docker.sock`. Container orchestration is externalized to host-level system services and CI/CD automation pipelines.
7. **Least-Privilege Container Identity**: Application containers run as dedicated non-root users (`UID 10001:10001`). Host volume mounts map strictly to POSIX UID/GID permissions with AlmaLinux SELinux multi-category security labeling flags (`:Z` for private mounts, `:z` for shared mounts).
8. **Enforceable Multi-Network Segmentation & Management Isolation**: Eight dedicated Docker bridge networks physically enforce network boundaries. Management endpoints (port 8081) are strictly bound to the `management-net` interface (`172.27.0.3`) for Prometheus; datastores are strictly isolated from workers; Alertmanager webhooks are routed over a dedicated notification bridge; and worker browser egress is strictly separated from internal infrastructure.
9. **Controlled Browser Worker Egress & Explicit IPv6 Blocking Policy**: Workers navigate to target web applications through a dedicated egress bridge (`worker-egress-net`) explicitly named `br-worker-egress` with `enable_ipv6: false` and container-level sysctls disabling IPv6. All IPv6 forwarding on `br-worker-egress` is dropped by the host firewall, ensuring no IPv6 SSRF bypass. Public browsing is strictly IPv4-only. Workers resolve DNS locally via Docker's embedded resolver (`127.0.0.11:53`), with upstream resolution forwarded by the Docker daemon from the host; direct raw UDP/TCP port 53 traffic across the bridge forwarding chain is dropped. Outbound HTTP (80) and HTTPS (443) on `br-worker-egress` are filtered against RFC 1918, loopback, link-local, CGNAT, multicast, and cloud metadata (`169.254.169.254`).
10. **Independent Host Inventory Architecture**: Preserves the Phase 07 host-level Node Exporter and textfile collector architecture (`/etc/openautomate/inventory.json` and `/var/lib/node_exporter/textfile_collector/inventory.prom`), maintaining complete operational independence from the container stack and Control Plane lifecycle.
11. **Preservation of Upstream Phase Contracts**: Preserves Phase 02 DEV_ADMIN role governance and WebSocket session revocation, Phase 03 PostgreSQL database clock authority and schema integrity, Phase 04 RabbitMQ quorum queue topologies and DLQ AES-256-GCM encryption with SHA-256 digests, Phase 05 Redis dual-instance caching and persistent state, Phase 06 worker grid incarnation fencing, Phase 07 telemetry taxonomies and alerting rules, and Phase 08 Admin Operations Center consoles and filesystem security.

---

## 2. Multi-Container Topology Ledger (16 Containers)

The OpenAutomate production stack consists of 16 coordinated container services managed under a single unified Docker Compose manifest:

| Container Name | Image & Version | Inbound Ports (Host:Container) | Connected Networks | Volume Mounts (`/data/open-automate/`) | Security / RunAs |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `openautomate-nginx` | `nginx:1.27-alpine` | `80:80`, `443:443` | `frontend-net` (IP: `172.20.0.2`) | `/data/open-automate/nginx/conf.d/`<br/>`/data/open-automate/nginx/certs/`<br/>`/data/open-automate/frontend/` | `nginx:101`<br/>`cap_add: NET_BIND_SERVICE`<br/>`cap_drop: ALL` |
| `openautomate-control-plane` | `registry.cdac.in/openautomate/control-plane:0.1.0-SNAPSHOT` | None published (Internal 8080 app; 8081 mgmt bound to `172.27.0.3`) | `frontend-net`, `execution-net`, `datastore-net`, `telemetry-ingest-net`, `notification-net`, `management-net` | `/data/open-automate/projects/`<br/>`/data/open-automate/artifacts/` | `appuser:10001`<br/>`read_only: true`<br/>`cap_drop: ALL` |
| `openautomate-worker-1` | `registry.cdac.in/openautomate/worker:0.1.0-SNAPSHOT` | None (Zero exposed ports) | `execution-net`, `telemetry-ingest-net`, `worker-egress-net` | `/dev/shm` (2GB via `shm_size`) | `workeruser:10001`<br/>`read_only: true`<br/>`cap_drop: ALL` |
| `openautomate-worker-2` | `registry.cdac.in/openautomate/worker:0.1.0-SNAPSHOT` | None (Zero exposed ports) | `execution-net`, `telemetry-ingest-net`, `worker-egress-net` | `/dev/shm` (2GB via `shm_size`) | `workeruser:10001`<br/>`read_only: true`<br/>`cap_drop: ALL` |
| `openautomate-worker-3` | `registry.cdac.in/openautomate/worker:0.1.0-SNAPSHOT` | None (Zero exposed ports) | `execution-net`, `telemetry-ingest-net`, `worker-egress-net` | `/dev/shm` (2GB via `shm_size`) | `workeruser:10001`<br/>`read_only: true`<br/>`cap_drop: ALL` |
| `openautomate-postgres` | `postgres:18.3-alpine` | None published (Internal 5432 on `datastore-net`) | `datastore-net` (IP: `172.23.0.3`) | `/data/open-automate/postgres/data/`<br/>`/data/open-automate/postgres/init/` | `postgres:70`<br/>`cap_drop: ALL` |
| `openautomate-rabbitmq` | `rabbitmq:3.13-management-alpine` | None published (Internal 5672 on `execution-net`; 15692 on `telemetry-storage-net`) | `execution-net`, `telemetry-storage-net` | `/data/open-automate/rabbitmq/data/` | `rabbitmq:999`<br/>`cap_drop: ALL`<br/>Mgmt bound to loopback |
| `openautomate-redis-cache` | `redis:7.2-alpine` | None published (Internal 6379 on `datastore-net`) | `datastore-net` (IP: `172.23.0.4`) | `/data/open-automate/redis-cache/redis.conf` | `redis:999`<br/>`cap_drop: ALL` |
| `openautomate-redis-state` | `redis:7.2-alpine` | None published (Internal 6380 on `datastore-net`) | `datastore-net` (IP: `172.23.0.5`) | `/data/open-automate/redis-state/redis.conf`<br/>`/data/open-automate/redis-state/data` | `redis:999`<br/>`cap_drop: ALL` |
| `openautomate-prometheus` | `prom/prometheus:v3.13.5` | None published (Internal 9090 on `telemetry-storage-net`) | `telemetry-storage-net` (IP: `172.25.0.10`), `management-net` (IP: `172.27.0.2`) | `/data/open-automate/prometheus/` | `nobody:65534`<br/>`cap_drop: ALL` |
| `openautomate-grafana` | `grafana/grafana:11.3.0` | None published (Internal 3000 on `frontend-net`, `telemetry-storage-net`) | `frontend-net` (IP: `172.20.0.4`), `telemetry-storage-net` | `/data/open-automate/grafana/` | `grafana:472`<br/>`cap_drop: ALL` |
| `openautomate-loki` | `grafana/loki:3.2.0` | None published (Internal 3100 on `telemetry-storage-net`) | `telemetry-storage-net` | `/data/open-automate/loki/` | `loki:10001`<br/>`cap_drop: ALL` |
| `openautomate-tempo` | `grafana/tempo:2.6.0` | None published (Internal 3200 on `telemetry-storage-net`) | `telemetry-storage-net` | `/data/open-automate/tempo/` | `tempo:10001`<br/>`cap_drop: ALL` |
| `openautomate-alloy` | `grafana/alloy:v1.21.3` | None published (Internal 12345; 4317/4318 on `telemetry-ingest-net`) | `telemetry-ingest-net`, `telemetry-storage-net`, `datastore-net` | `/data/open-automate/alloy/` | `alloy:10001`<br/>`cap_drop: ALL` |
| `openautomate-alertmanager` | `prom/alertmanager:v0.28.0` | None published (Internal 9093 on `telemetry-storage-net`) | `telemetry-storage-net`, `notification-net` (IP: `172.26.0.2`) | `/data/open-automate/alertmanager/` | `nobody:65534`<br/>`cap_drop: ALL` |
| `openautomate-postgres-exporter`| `prometheuscommunity/postgres-exporter:v0.15.0`| None published (Internal 9187 on `datastore-net`, `telemetry-storage-net`) | `datastore-net`, `telemetry-storage-net` | None | `nobody:65534`<br/>`cap_drop: ALL` |

---

## 3. Dedicated Multi-Stage Dockerfile Specifications & Image Build Lifecycle

### 3.1 CI/CD Image Build vs Host Deployment Separation
The deployment architecture strictly decouples the CI/CD compilation and image packaging pipeline from host-level deployment:
1. **CI/CD Build Pipeline (Jenkins/Build Node)**:
   - Built from repository checkout using `docker/docker-compose.yml`, `docker/Dockerfile.control-plane`, and `docker/Dockerfile.worker`.
   - Packages Java artifacts via Maven and builds container images:
     ```bash
     docker build -f docker/Dockerfile.control-plane -t registry.cdac.in/openautomate/control-plane:${IMAGE_TAG} .
     docker build -f docker/Dockerfile.worker -t registry.cdac.in/openautomate/worker:${IMAGE_TAG} .
     ```
   - Pushes verified images to the institutional container registry (`registry.cdac.in/openautomate/`).
2. **Production Host Deployment Pipeline (AlmaLinux 10 Host)**:
   - The production host contains zero Java compilers, no Maven tooling, and no Git source checkout under `/data/open-automate/`.
   - The deployed manifest `/data/open-automate/docker-compose.yml` pulls and runs pre-built, registry-pinned images (`registry.cdac.in/openautomate/control-plane:...`).
   - The local `build:` block is retained in the source repository compose file `docker/docker-compose.yml` strictly for local developer workflows.

### 3.2 Application Packaging & Artifact Contract
In `backend/pom.xml`, the build configuration specifies:
```xml
<artifactId>openautomate-backend</artifactId>
<packaging>war</packaging>
...
<build>
    <finalName>ROOT</finalName>
    <plugins>
        <plugin>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-maven-plugin</artifactId>
            <executions>
                <execution>
                    <goals><goal>repackage</goal></goals>
                </execution>
            </executions>
        </plugin>
    </plugins>
</build>
```
Executing `mvn clean package -pl backend -am -DskipTests -B` generates an executable WAR archive at `backend/target/ROOT.war`. Because `spring-boot-maven-plugin` executes `repackage`, the archive contains embedded Tomcat 11 bootstrap launchers and can be launched directly via `java -jar ROOT.war`.

The Control Plane Dockerfile copies `backend/target/ROOT.war` into `/app/openautomate-control-plane.war` and executes it directly under Java 21 LTS. No POM files or source files are modified during Phase 09; the build pipeline consumes the existing repository configuration.

### 3.3 Control Plane Dockerfile (`docker/Dockerfile.control-plane`)

```dockerfile
# syntax=docker/dockerfile:1.7
# Stage 1: Build Application Artifact in CI
FROM maven:3.9.11-eclipse-temurin-21-jammy AS builder
WORKDIR /workspace

# Cache dependency layer
COPY pom.xml ./
COPY execution-core/pom.xml execution-core/
COPY backend/pom.xml backend/
COPY worker/pom.xml worker/
RUN mvn dependency:go-offline -B

# Build Control Plane and its required reactor dependencies
COPY execution-core execution-core/
COPY backend backend/
RUN mvn clean package -pl backend -am -DskipTests -B

# Stage 2: Hardened Minimal JRE Runtime
FROM eclipse-temurin:21-jre-jammy AS runtime

# Install dumb-init for POSIX signal propagation and curl for health probes
RUN apt-get update && \
    apt-get install -y --no-install-recommends dumb-init curl bash ca-certificates && \
    rm -rf /var/lib/apt/lists/* && \
    groupadd -g 10001 appgroup && \
    useradd -u 10001 -g appgroup -s /bin/bash -m appuser

WORKDIR /app

# Copy executable archive produced by Spring Boot repackage goal
COPY --from=builder --chown=appuser:appgroup /workspace/backend/target/ROOT.war /app/openautomate-control-plane.war

# Pre-create data mount points and temporary directories with non-root ownership
RUN mkdir -p /data/open-automate/projects /data/open-automate/artifacts /app/tmp /tmp && \
    chown -R appuser:appgroup /data/open-automate /app /tmp

USER 10001:10001

EXPOSE 8080 8081

ENV JAVA_OPTS="-XX:+UseG1GC -XX:+UseStringDeduplication -XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom -Djava.io.tmpdir=/app/tmp"

# Healthcheck probes the isolated management port 8081 on management-net interface (172.27.0.3)
HEALTHCHECK --interval=15s --timeout=5s --start-period=30s --retries=3 \
  CMD curl -f http://172.27.0.3:8081/actuator/health/readiness || exit 1

ENTRYPOINT ["/usr/bin/dumb-init", "--"]
CMD ["sh", "-c", "exec java $JAVA_OPTS -jar /app/openautomate-control-plane.war"]
```

### 3.4 Playwright Worker Dockerfile (`docker/Dockerfile.worker`)

```dockerfile
# syntax=docker/dockerfile:1.7
# Stage 1: Build Worker Fat Archive in CI
FROM maven:3.9.11-eclipse-temurin-21-jammy AS builder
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

# Install OpenJDK 21 headless, dumb-init, curl, ca-certificates
RUN apt-get update && \
    apt-get install -y --no-install-recommends openjdk-21-jre-headless dumb-init curl bash ca-certificates && \
    rm -rf /var/lib/apt/lists/* && \
    groupadd -g 10001 workergroup && \
    useradd -u 10001 -g workergroup -m -s /bin/bash workeruser

WORKDIR /opt/openautomate-worker

COPY --from=builder --chown=workeruser:workergroup /workspace/worker/target/openautomate-worker-*.jar /opt/openautomate-worker/worker-daemon.jar

# Provide writable temporary execution directory and browser cache
RUN mkdir -p /opt/openautomate-worker/tmp /home/workeruser/.cache /tmp && \
    chown -R workeruser:workergroup /opt/openautomate-worker /home/workeruser /tmp

USER 10001:10001

# Worker has ZERO inbound listening ports
ENV JAVA_OPTS="-XX:+UseG1GC -XX:+UseStringDeduplication -XX:MaxRAMPercentage=70.0 -XX:+ExitOnOutOfMemoryError -Djava.io.tmpdir=/opt/openautomate-worker/tmp"
ENV PLAYWRIGHT_BROWSERS_PATH=/ms-playwright

# Healthcheck probes the heartbeat file refreshed by worker execution loop
HEALTHCHECK --interval=20s --timeout=5s --start-period=15s --retries=3 \
  CMD test -f /tmp/worker-heartbeat.alive && test $(find /tmp/worker-heartbeat.alive -mmin -1.0 | wc -l) -gt 0 || exit 1

ENTRYPOINT ["/usr/bin/dumb-init", "--"]
CMD ["sh", "-c", "exec java $JAVA_OPTS -jar /opt/openautomate-worker/worker-daemon.jar"]
```

---

## 4. Enforceable Network Segmentation & Firewall Isolation Matrix

Docker bridge network membership does not provide port-level authorization between containers on the same bridge. OpenAutomate replaces flat networks with 8 strictly bounded Docker bridge networks to physically enforce isolation:

```
                            ┌────────────────────────────────────────┐
                            │        Host Inbound (80, 443)          │
                            └───────────────────┬────────────────────┘
                                                │
                                                ▼
                            ┌────────────────────────────────────────┐
                            │      openautomate-nginx (172.20.0.2)   │
                            └───────┬────────────────────────┬───────┘
                                    │                        │
       frontend-net (172.20.0.0/24) │                        │ frontend-net (DEV_ADMIN proxy)
                                    ▼                        ▼
                      ┌───────────────────────────┐    ┌───────────────────────────┐
                      │openautomate-control-plane │    │   openautomate-grafana    │
                      │ (172.20.0.3, App: 8080)   │    │ (172.20.0.4, Port: 3000)  │
                      └─────────────┬─────────────┘    └─────────────┬─────────────┘
                                    │                                │
        ┌───────────────────────────┼────────────────────────────────┤
        │                           │                                │
        │ datastore-net             │ execution-net                  │ telemetry-storage-net
        │ (172.23.0.0/24)           │ (172.22.0.0/24)                │ (172.25.0.0/24)
        ▼                           ▼                                ▼
┌──────────────┐             ┌──────────────┐                 ┌──────────────┐
│  postgres    │             │   rabbitmq   │                 │  prometheus  │
│(172.23.0.3)  │             │ (Port 5672)  │                 │(172.25.0.10) │
├──────────────┤             └──────┬───────┘                 ├──────────────┤
│ redis-cache  │                    │                         │  loki (:3100)│
│ (Port 6379)  │        execution-net                         │  tempo(:3200)│
├──────────────┤                    ▼                         │alertmanager  │
│ redis-state  │          ┌───────────────────┐               │ (:9093)      │
│ (Port 6380)  │          │openautomate-worker│               └──────┬───────┘
└──────────────┘          │   (1, 2, 3)       │                      │
                          └────┬─────────┬────┘                      │
                               │         │                           │
              worker-egress-net│         │telemetry-ingest-net       │notification-net
              (172.21.0.0/24)  │         │(172.24.0.0/24)            │(172.26.0.0/28)
                               ▼         ▼                           ▼
                 ┌──────────────────┐  ┌─────────────┐       ┌───────────────────────────┐
                 │Target Web Egress │  │    alloy    │       │openautomate-control-plane │
                 │(HTTP/HTTPS +     │  │(OTLP: 4318) │       │(172.26.0.3, Recv: 8080)   │
                 │ SSRF Protection) │  └──────┬──────┘       └───────────────────────────┘
                 └──────────────────┘         │
                                              ▼ telemetry-storage-net
                                       (Loki, Tempo, Prom)
```

### 4.1 Detailed Network Membership Matrix

| Network Name | Subnet & Gateway | Participating Containers | Permitted Communication Flows | Technical Restrictions & Guarantees |
| :--- | :--- | :--- | :--- | :--- |
| **`frontend-net`** | `172.20.0.0/24`<br/>`172.20.0.1` | `openautomate-nginx` (`.2`)<br/>`openautomate-control-plane` (`.3`)<br/>`openautomate-grafana` (`.4`) | • Nginx -> Control Plane `8080` (HTTP APIs, STOMP, `/api/v1/auth/verify-dev-admin`)<br/>• Nginx -> Grafana `3000` (DEV_ADMIN proxy)<br/>• Edge Nginx terminates client HTTPS | • ZERO datastore or broker access.<br/>• ZERO access to Control Plane port 8081.<br/>• Edge Nginx explicitly blocks `/api/v1/incidents/webhook` with HTTP 403.<br/>• Grafana proxy whitelist restricts auth proxy strictly to Nginx (`172.20.0.2`). |
| **`worker-egress-net`**| `172.21.0.0/24`<br/>`172.21.0.1` | `openautomate-worker-1..3` (`.11`–`.13`) | • Workers -> External Web Targets (HTTP 80, HTTPS 443)<br/>• DNS resolved via container-embedded resolver (`127.0.0.11:53`); direct port 53 forward traffic blocked | • Workers have ZERO inbound ports.<br/>• Deterministic Linux bridge interface name `br-worker-egress` established via `driver_opts`.<br/>• Strictly IPv4-only egress; IPv6 disabled via container sysctl and all forward IPv6 traffic dropped on `br-worker-egress` by host firewall.<br/>• Host firewall drops RFC 1918, loopback, CGNAT, metadata (`169.254.169.254`), and non-public IPv4 destinations.<br/>• ZERO direct raw port 53 egress permitted. |
| **`execution-net`** | `172.22.0.0/24`<br/>`172.22.0.1` | `openautomate-control-plane` (`.2`)<br/>`openautomate-rabbitmq` (`.3`)<br/>`openautomate-worker-1..3` (`.11`–`.13`) | • Control Plane -> RabbitMQ `5672`<br/>• Workers -> RabbitMQ `5672` (AMQP dispatch/events)<br/>• Workers -> Control Plane `8080` (Artifact upload) | • ZERO worker access to PostgreSQL or Redis.<br/>• RabbitMQ management port 15672 is bound to container loopback (`127.0.0.1`), unreachable from workers.<br/>• RabbitMQ metrics port 15692 binds strictly to `172.25.0.8`, unreachable on `execution-net`.<br/>• Internal only (`internal: true`). |
| **`datastore-net`** | `172.23.0.0/24`<br/>`172.23.0.1` | `openautomate-control-plane` (`.2`)<br/>`openautomate-postgres` (`.3`)<br/>`openautomate-redis-cache` (`.4`)<br/>`openautomate-redis-state` (`.5`)<br/>`openautomate-postgres-exporter` (`.6`)<br/>`openautomate-alloy` (`.7`) | • Control Plane -> PostgreSQL `5432`<br/>• Control Plane -> Redis Cache `6379`<br/>• Control Plane -> Redis State `6380`<br/>• Exporter -> PostgreSQL `5432`<br/>• Alloy -> Exporter `9187` | • Workers are PHYSICALLY ABSENT from this network.<br/>• ZERO published host ports.<br/>• Internal only (`internal: true`). |
| **`telemetry-ingest-net`**| `172.24.0.0/24`<br/>`172.24.0.1` | `openautomate-control-plane` (`.3`)<br/>`openautomate-worker-1..3` (`.11`–`.13`)<br/>`openautomate-alloy` (`.2`) | • Control Plane -> Alloy `4318` (OTLP HTTP)<br/>• Workers -> Alloy `4318` (OTLP HTTP) | • Workers have ZERO access to Prometheus, Grafana, Loki, Tempo, or Alertmanager.<br/>• Internal only (`internal: true`). |
| **`telemetry-storage-net`**| `172.25.0.0/24`<br/>`172.25.0.1` | `openautomate-alloy` (`.2`)<br/>`openautomate-prometheus` (`.10`)<br/>`openautomate-grafana` (`.4`)<br/>`openautomate-loki` (`.5`)<br/>`openautomate-tempo` (`.6`)<br/>`openautomate-alertmanager` (`.7`)<br/>`openautomate-rabbitmq` (`.8`)<br/>`openautomate-postgres-exporter` (`.9`) | • Alloy -> Loki `3100`, Tempo `3200`, Prometheus `9090`<br/>• Prometheus -> Alertmanager `9093`<br/>• Prometheus -> RabbitMQ `15692`<br/>• Prometheus -> Postgres Exporter `9187`<br/>• Grafana -> Prometheus, Loki, Tempo | • Workers and Control Plane are PHYSICALLY ABSENT from this network.<br/>• Internal only (`internal: true`). |
| **`notification-net`**| `172.26.0.0/28`<br/>`172.26.0.1` | `openautomate-alertmanager` (`.2`)<br/>`openautomate-control-plane` (`.3`) | • Alertmanager -> Control Plane `8080` (`/api/v1/incidents/webhook`) | • Dedicated point-to-point alert delivery.<br/>• Strict CIDR filtering (`172.26.0.0/28`) and machine token auth.<br/>• Internal only (`internal: true`). |
| **`management-net`** | `172.27.0.0/28`<br/>`172.27.0.1` | `openautomate-prometheus` (`.2`)<br/>`openautomate-control-plane` (`.3`) | • Prometheus -> Control Plane `8081` (`/actuator/prometheus`) | • Control Plane port 8081 binds strictly to `172.27.0.3` (unreachable from other networks).<br/>• Internal only (`internal: true`). |

### 4.2 Worker Browser Egress, Explicit IPv6 Blocking & SSRF Protection Policy
Browser execution daemons navigate to arbitrary customer-specified web applications across the public Internet while strictly preventing Server-Side Request Forgery (SSRF) against internal CDAC infrastructure, cloud environments, or container networks.

In accordance with Finding 1 (Option B — Explicit IPv6 Blocking) and Finding 2 (Docker DNS Packet Path Reconciliation), the architecture implements a coherent IPv4-only public browsing model with explicit kernel and network-level IPv6 denial:

1. **Dedicated IPv4 Egress Bridge (`worker-egress-net` / `br-worker-egress`)**:
   Workers attach to `worker-egress-net` (`172.21.0.0/24`, gateway `172.21.0.1`), configured with `name: worker-egress-net`, `enable_ipv6: false`, `internal: false`, and explicitly establishing the Linux bridge interface name via Docker Compose:
   ```yaml
   worker-egress-net:
     name: worker-egress-net
     driver: bridge
     driver_opts:
       com.docker.network.bridge.name: br-worker-egress
     enable_ipv6: false
     ipam:
       config:
         - subnet: 172.21.0.0/24
           gateway: 172.21.0.1
     internal: false
   ```
   This guarantees that Docker Engine creates a stable, deterministically named Linux bridge `br-worker-egress` rather than a dynamically generated hash (`br-<network-id>`). All host-level kernel filtering rules bind strictly to this explicit interface name.

2. **Explicit IPv6 Denial & Bypass Prevention (Option B)**:
   - **Container Kernel Sysctls**: Each worker container explicitly disables IPv6 networking inside its network namespace via Docker Compose sysctls:
     ```yaml
     sysctls:
       net.ipv6.conf.all.disable_ipv6: 1
       net.ipv6.conf.default.disable_ipv6: 1
     ```
     This prevents the worker container kernel from generating IPv6 packets, creating IPv6 sockets, or requesting IPv6 AAAA DNS records.
   - **Host Forwarding Hook Blocking**: The host firewall (`nftables` / `ip6tables`) explicitly drops all IPv6 forward traffic entering or leaving the worker egress interface (`br-worker-egress`).
   - **Scope & Operational Assumptions**: Worker public browsing is strictly IPv4-only. Dual-stack public browsing is explicitly not supported. Target web applications must possess public IPv4 addresses. In the target CDAC/eGov deployment environment, web services provide standard IPv4 endpoints; if an external web target provides only IPv6 connectivity, it is unreachable by design until full dual-stack prefix delegation and NAT66 routing are qualified in a future release.

3. **Worker DNS Resolution Architecture, Qualification Boundary & Port 53 Egress Elimination**:
   Worker DNS resolution is structured across distinct architectural stages, separating container-level lookup from host-side forwarding:
   - **Stage 1 — Container Resolver Configuration**: Inside each worker container, Docker automatically populates `/etc/resolv.conf` with `nameserver 127.0.0.11` (the loopback address of Docker's internal DNS proxy within the container network namespace).
   - **Stage 2 — Docker Embedded DNS Listener**: When worker processes (Chromium, Java) issue DNS lookups, packets to `127.0.0.11:53` are intercepted within the container network namespace by Docker's embedded DNS server.
   - **Stage 3 — External Resolver Forwarding**: When resolving external (non-container) domain names, the Docker daemon forwards lookups to the upstream DNS servers configured on the host (such as host `/etc/resolv.conf` or `--dns` daemon options).
   - **Stage 4 — Host-Side Packet Filtering Point (Runtime Qualification Requirement)**: The exact host-side packet path and socket binding behavior of Docker's embedded DNS forwarder depend on the Docker Engine version, container network driver mode, and AlmaLinux networking backend. Upstream DNS queries forwarded by `dockerd` may traverse host filtering hooks differently depending on whether `dockerd` uses standard host sockets or intermediate bridge routing. Consequently, **the exact upstream DNS packet path and the specific filtering hook required to enforce upstream DNS restrictions cannot be assumed statically; it is an unresolved implementation prerequisite pending runtime qualification in the Phase 10/11 environment** (identifying Docker Engine version, network driver mode, resolver configuration, observed packet source/destination, applicable `nftables`/`iptables` hooks, whether DNS-over-TCP is handled, and confirming IPv6 DNS traffic is absent under the IPv4-only worker design).
   - **Stage 5 — Authoritative Bridge Forward-Chain Denial of Direct Port 53 (SSRF/Bypass Prevention)**: Independent of Docker daemon upstream forwarding, on the host forward filtering hook (`worker_egress_filter` / `DOCKER-USER`), direct UDP and TCP port 53 packets originating from `172.21.0.0/24` on `br-worker-egress` are **strictly dropped**. This guarantees that workers cannot bypass Docker DNS, tunnel non-DNS protocols over port 53, or directly query internal enterprise or cloud DNS servers.
   - **Stage 6 — Phase 11 Application-Level Forward Proxy Boundary**: Application-level domain whitelisting, DNS rebinding mitigation, destination IP pinning, redirect re-validation, and dynamic FQDN resolution remain formally classified as an unresolved implementation prerequisite deferred to Phase 11 forward-proxy infrastructure.

4. **Comprehensive IPv4 Non-Public Destination Dropping**:
   The host firewall drops all traffic originating from `172.21.0.0/24` on `br-worker-egress` destined for non-routable, private, loopback, or metadata IPv4 ranges:
   - **Loopback**: `127.0.0.0/8`.
   - **Private (RFC 1918)**: `10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`.
   - **Link-Local & Cloud Metadata**: `169.254.169.254/32`, `169.254.0.0/16`.
   - **Carrier-Grade NAT & Benchmark**: `100.64.0.0/10`, `198.18.0.0/15`, `192.0.2.0/24`, `198.51.100.0/24`, `203.0.113.0/24`.
   - **Multicast, Broadcast & Reserved**: `224.0.0.0/4`, `240.0.0.0/4`, `255.255.255.255/32`, `0.0.0.0/8`.

5. **Validation Across Direct IP Navigation & Redirects**:
   - **Kernel Network Layer (Authoritative)**: Because packet filtering operates on all outbound TCP SYN packets at the kernel level, direct IP navigation (e.g. `http://10.1.2.3/`) and browser HTTP 301/302/307 redirects to internal IPs are intercepted and dropped before TCP handshakes complete.
   - **Application Layer (Supplementary)**: Playwright route interception (`page.route('**', route => ...)`) intercepts navigation requests, evaluates destination IPs against prohibited subnets, and aborts navigation before issuing socket connections.

6. **Auditable Internal Application Whitelisting & FQDN Qualification Boundary**:
   - Authorized internal application exceptions in Phase 09 are permitted strictly via **explicitly approved static IPv4 addresses** (exact `/32` IPv4 addresses whitelisted prior to drop rules).
   - Dynamic FQDN-based whitelisting is vulnerable to DNS rebinding and TOCTOU races between DNS resolution and socket connection time. Because kernel packet filtering operates strictly on IP addresses and cannot safely track dynamic FQDN resolution without a dedicated DNS-pinning forward proxy, **dynamic FQDN exception capability is formally classified as an unresolved prerequisite** deferred to Phase 11.

7. **Enforceable AlmaLinux 10 Native `nftables` Ruleset**:
   The authoritative packet-filtering policy is implemented in AlmaLinux 10 using `nftables` in `/etc/nftables/openautomate_egress.nft` (loaded before Docker forwarding):
   ```nft
   table inet openautomate_egress {
       chain forward {
           type filter hook forward priority -10; policy accept;

           # Drop all IPv6 forward traffic entering or leaving the explicitly named worker egress bridge
           # Worker public egress is strictly IPv4-only; IPv6 forwarding is prohibited
           iifname "br-worker-egress" meta nfproto ipv6 drop
           oifname "br-worker-egress" meta nfproto ipv6 drop

           # Jump IPv4 packets originating from worker egress bridge (172.21.0.0/24 on br-worker-egress) to filter
           iifname "br-worker-egress" ip saddr 172.21.0.0/24 jump worker_egress_filter
       }

       chain worker_egress_filter {
           # 1. State tracking: allow established and related return traffic
           ct state { established, related } accept

           # 2. Drop direct raw port 53 (DNS) traffic across bridge
           # Workers resolve DNS locally via Docker embedded resolver (127.0.0.11:53)
           udp dport 53 drop
           tcp dport 53 drop

           # 3. Drop access to Cloud Metadata and Link-Local (IPv4)
           ip daddr { 169.254.169.254, 169.254.0.0/16 } drop

           # 4. Drop access to RFC 1918 Private Subnets
           ip daddr { 10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16 } drop

           # 5. Drop access to Loopback, CGNAT, Unspecified, Multicast & Reserved ranges
           ip daddr { 127.0.0.0/8, 100.64.0.0/10, 0.0.0.0/8, 192.0.2.0/24, 198.18.0.0/15, 198.51.100.0/24, 203.0.113.0/24, 224.0.0.0/4, 240.0.0.0/4, 255.255.255.255 } drop

           # 6. Permit outbound HTTP and HTTPS to verified public Internet destinations (TCP 80, 443)
           tcp dport { 80, 443 } accept

           # 7. Drop all other egress traffic
           drop
       }
   }
   ```

8. **Equivalent Dual-Family `iptables` / `ip6tables` Directives (for Docker `DOCKER-USER` Chain)**:
   ```bash
   # IPv4 Egress Rules (DOCKER-USER chain, interface-scoped to br-worker-egress)
   iptables -A DOCKER-USER -i br-worker-egress -s 172.21.0.0/24 -m state --state ESTABLISHED,RELATED -j ACCEPT
   iptables -A DOCKER-USER -i br-worker-egress -s 172.21.0.0/24 -p udp --dport 53 -j DROP
   iptables -A DOCKER-USER -i br-worker-egress -s 172.21.0.0/24 -p tcp --dport 53 -j DROP
   iptables -A DOCKER-USER -i br-worker-egress -s 172.21.0.0/24 -d 169.254.169.254/32 -j DROP
   iptables -A DOCKER-USER -i br-worker-egress -s 172.21.0.0/24 -d 169.254.0.0/16 -j DROP
   iptables -A DOCKER-USER -i br-worker-egress -s 172.21.0.0/24 -d 10.0.0.0/8 -j DROP
   iptables -A DOCKER-USER -i br-worker-egress -s 172.21.0.0/24 -d 172.16.0.0/12 -j DROP
   iptables -A DOCKER-USER -i br-worker-egress -s 172.21.0.0/24 -d 192.168.0.0/16 -j DROP
   iptables -A DOCKER-USER -i br-worker-egress -s 172.21.0.0/24 -d 127.0.0.0/8 -j DROP
   iptables -A DOCKER-USER -i br-worker-egress -s 172.21.0.0/24 -d 100.64.0.0/10 -j DROP
   iptables -A DOCKER-USER -i br-worker-egress -s 172.21.0.0/24 -d 0.0.0.0/8 -j DROP
   iptables -A DOCKER-USER -i br-worker-egress -s 172.21.0.0/24 -d 224.0.0.0/4 -j DROP
   iptables -A DOCKER-USER -i br-worker-egress -s 172.21.0.0/24 -d 240.0.0.0/4 -j DROP
   iptables -A DOCKER-USER -i br-worker-egress -s 172.21.0.0/24 -d 255.255.255.255/32 -j DROP
   iptables -A DOCKER-USER -i br-worker-egress -s 172.21.0.0/24 -p tcp -m multiport --dports 80,443 -j ACCEPT
   iptables -A DOCKER-USER -i br-worker-egress -s 172.21.0.0/24 -j DROP

   # IPv6 Forwarding Egress Rules (explicitly drop any IPv6 forward traffic on br-worker-egress)
   ip6tables -A FORWARD -i br-worker-egress -j DROP
   ip6tables -A FORWARD -o br-worker-egress -j DROP
   ```

9. **Host Firewall Persistence & Lifecycle Synchronization**:
   On AlmaLinux 10, custom `nftables` or `DOCKER-USER` rules must be persisted across Docker service restarts via a systemd unit (`openautomate-egress-firewall.service`) configured with `After=docker.service`:
   - **Fail-Closed Bridge Device Verification**: The unit enforces an explicit pre-flight check verifying the presence of `br-worker-egress` before applying rules:
     ```ini
     ExecStartPre=/usr/bin/test -d /sys/class/net/br-worker-egress || (echo "FATAL: br-worker-egress bridge device missing; refusing to load openautomate firewall without worker egress bridge" >&2; exit 1)
     ```
   - **Lifecycle & Re-creation Synchronization**: Because Docker Compose creates `br-worker-egress` during network initialization, the firewall service must be synchronized with network lifecycle. If `worker-egress-net` is removed or recreated, the firewall service must be reloaded to re-apply rules to the active bridge device. Rules must never silently apply to a nonexistent interface. Persistence and reload mechanics are marked as prerequisites in Section 15.

### 4.3 Control Plane Management Listener & Endpoint Isolation
1. **Specific Interface Binding**: Control Plane configures:
   ```properties
   management.server.address=172.27.0.3
   management.server.port=8081
   ```
   Port 8081 binds strictly to `172.27.0.3` (its assigned IP on `management-net`), NOT `0.0.0.0`. Attempts to access port 8081 on `172.20.0.3` (`frontend-net`), `172.22.0.3` (`execution-net`), or `172.23.0.3` (`datastore-net`) receive an immediate OS-level `Connection Refused`.
2. **Internal Healthcheck Execution**:
   Because `172.27.0.3` is a locally assigned interface IP inside the container network namespace, internal container health checks probe `http://172.27.0.3:8081/actuator/health/readiness` directly without requiring the management listener to bind to all interfaces or loopback.
3. **Exclusive Scrape Route**: `openautomate-prometheus` (IP `172.27.0.2` on `management-net`) scrapes `http://172.27.0.3:8081/actuator/prometheus`.
4. **No Edge or Inter-Service Exposure**: Workers and Nginx are absent from `management-net` and receive connection refused on all other interfaces.

### 4.4 Canonical Phase 08 Alertmanager Webhook Contract
1. **Canonical Route**: Automated machine notifications deliver to:
   ```http
   POST /api/v1/incidents/webhook HTTP/1.1
   Host: 172.26.0.3:8080
   Content-Type: application/json
   X-OpenAutomate-Webhook-Token: <SECRET_TOKEN>
   ```
2. **Dedicated Delivery Path**: Delivered across `notification-net` (`172.26.0.0/28`). Alertmanager (`172.26.0.2`) targets `http://172.26.0.3:8080/api/v1/incidents/webhook`.
3. **Perimeter Ingress Validation**: `AlertmanagerWebhookController` validates `request.getRemoteAddr()` against `openautomate.security.trusted-proxies`. Configured strictly to:
   `OPENAUTOMATE_SECURITY_TRUSTED_PROXIES: "127.0.0.1,::1,172.26.0.2"`
   Calls from any other interface (e.g. `frontend-net` or `execution-net`) reflect their respective subnet IP, failing trusted-proxy verification with HTTP 403 Forbidden.
4. **Machine Token Authentication**: Validates constant-time equality of `X-OpenAutomate-Webhook-Token` (or `Authorization: Bearer`). Invalid tokens return HTTP 401 Unauthorized.
5. **Edge Rejection**: Edge Nginx explicitly blocks external access with HTTP 403.
6. **Exact Generation Matching**: Resolved notifications target `(fingerprint, startsAt)` exactly, advancing `alertmanager_resolved_at` without mutating human operator `resolved_at`.

---

## 5. Storage Architecture, Volume Mounts & SELinux Relabeling

All persistent volumes reside under `/data/open-automate/` on the AlmaLinux 10 host:

```bash
/data/open-automate/
├── postgres/
│   ├── data/               # PostgreSQL WAL and database cluster (0700 postgres:postgres UID 70)
│   └── init/               # Bootstrap shell scripts (0750 root:root)
├── rabbitmq/
│   └── data/               # Mnesia store and message WAL (0700 rabbitmq:rabbitmq UID 999)
├── redis-cache/
│   └── redis.conf          # Protected cache configuration (0640 root:999 UID 999)
├── redis-state/
│   ├── redis.conf          # Protected state configuration (0640 root:999 UID 999)
│   └── data/               # Multi-part AOF manifest and journals (0700 redis:redis UID 999)
├── projects/               # Git-backed project repositories (0750 appuser:appgroup UID 10001)
├── artifacts/              # Centralized immutable test artifacts (0750 appuser:appgroup UID 10001)
├── loki/
│   └── chunks/             # Compressed log chunks (0750 loki:loki UID 10001)
├── prometheus/
│   └── tsdb/               # Metric time-series blocks (0750 nobody:nobody UID 65534)
├── tempo/
│   └── wal/                # Distributed trace blocks (0750 tempo:tempo UID 10001)
├── grafana/
│   └── data/               # Grafana sqlite and dashboard plugins (0750 grafana:grafana UID 472)
├── alertmanager/
│   └── data/               # Alert notification states and silences (0750 nobody:nobody UID 65534)
├── frontend/
│   ├── releases/           # Versioned frontend static release directories
│   └── current -> releases/vX.Y.Z # Relative symlink resolved dynamically
└── nginx/
    ├── conf.d/             # Nginx reverse proxy configurations
    └── certs/              # SSL/TLS certificates and private keys (0400 root:root)
```

### 5.1 SELinux Relabeling Governance (`:Z` vs `:z`)
AlmaLinux 10 runs SELinux in `Enforcing` mode. Volume bind mounts adhere to strict labeling rules:
- **Private Bind Mounts (`:Z`)**: Directories dedicated exclusively to a **single** container are labeled with `:Z`. This assigns an unshared, container-specific MLS label (`container_file_t`), preventing any other container from accessing the directory.
  - Used for: `postgres/data:Z`, `rabbitmq/data:Z`, `redis-state/data:Z`, `prometheus/tsdb:Z`, `grafana/data:Z`, `loki/chunks:Z`, `tempo/wal:Z`, `alertmanager/data:Z`.
- **Shared Bind Mounts (`:z`)**: Directories shared by **multiple** containers require `:z`. This assigns a shared MLS label (`container_file_t`) accessible by all containers authorized on that volume.
  - Used for: `projects:rw,z` (shared across Control Plane and maintenance tasks), `artifacts:rw,z` (shared across Control Plane and quarantine tasks), `frontend:ro,z` (shared across releases and Nginx).
- **Read-Only Enforcement**: Sensitive configuration mounts append `:ro` (e.g. `conf.d:ro,z`, `certs:ro,z`, `redis.conf:ro,Z`, `config.alloy:ro,Z`).

---

## 6. Complete Production Docker Compose Specification

The canonical repository manifest resides at `docker/docker-compose.yml`. During deployment, it is transferred to `/data/open-automate/docker-compose.yml` and executed with host-injected environment variables.

```yaml
version: '3.8'

networks:
  frontend-net:
    driver: bridge
    ipam:
      config:
        - subnet: 172.20.0.0/24
          gateway: 172.20.0.1
    internal: false
  worker-egress-net:
    name: worker-egress-net
    driver: bridge
    driver_opts:
      com.docker.network.bridge.name: br-worker-egress
    enable_ipv6: false
    ipam:
      config:
        - subnet: 172.21.0.0/24
          gateway: 172.21.0.1
    internal: false
  execution-net:
    driver: bridge
    ipam:
      config:
        - subnet: 172.22.0.0/24
          gateway: 172.22.0.1
    internal: true
  datastore-net:
    driver: bridge
    ipam:
      config:
        - subnet: 172.23.0.0/24
          gateway: 172.23.0.1
    internal: true
  telemetry-ingest-net:
    driver: bridge
    ipam:
      config:
        - subnet: 172.24.0.0/24
          gateway: 172.24.0.1
    internal: true
  telemetry-storage-net:
    driver: bridge
    ipam:
      config:
        - subnet: 172.25.0.0/24
          gateway: 172.25.0.1
    internal: true
  notification-net:
    driver: bridge
    ipam:
      config:
        - subnet: 172.26.0.0/28
          gateway: 172.26.0.1
    internal: true
  management-net:
    driver: bridge
    ipam:
      config:
        - subnet: 172.27.0.0/28
          gateway: 172.27.0.1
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
      device: /data/open-automate/redis-state/data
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
  # 1. Edge Reverse Proxy & Frontend Webserver
  openautomate-nginx:
    image: nginx:1.27-alpine
    container_name: openautomate-nginx
    restart: unless-stopped
    user: "101:101"
    cap_drop:
      - ALL
    cap_add:
      - NET_BIND_SERVICE
    security_opt:
      - no-new-privileges:true
    read_only: true
    pids_limit: 128
    ports:
      - "80:80"
      - "443:443"
    tmpfs:
      - /var/cache/nginx:rw,noexec,nosuid,nodev,size=256m
      - /var/run:rw,noexec,nosuid,nodev,size=16m
      - /tmp:rw,noexec,nosuid,nodev,size=64m
    volumes:
      - /data/open-automate/nginx/conf.d:/etc/nginx/conf.d:ro,z
      - /data/open-automate/nginx/certs:/etc/nginx/certs:ro,z
      - /data/open-automate/frontend:/var/www/frontend:ro,z
    networks:
      frontend-net:
        ipv4_address: 172.20.0.2
    depends_on:
      openautomate-control-plane:
        condition: service_healthy
      openautomate-grafana:
        condition: service_healthy
    healthcheck:
      test: ["CMD-SHELL", "wget -q --tries=1 --spider http://127.0.0.1:80/healthz || exit 1"]
      interval: 15s
      timeout: 5s
      retries: 3
    deploy:
      resources:
        limits:
          cpus: '1.0'
          memory: 512M
        reservations:
          cpus: '0.25'
          memory: 128M

  # 2. Control Plane (Spring Boot 4.1.2 / Java 21 LTS)
  openautomate-control-plane:
    image: registry.cdac.in/openautomate/control-plane:0.1.0-SNAPSHOT
    container_name: openautomate-control-plane
    restart: unless-stopped
    user: "10001:10001"
    cap_drop:
      - ALL
    security_opt:
      - no-new-privileges:true
    read_only: true
    pids_limit: 512
    tmpfs:
      - /tmp:rw,noexec,nosuid,nodev,size=512m
      - /app/tmp:rw,noexec,nosuid,nodev,size=512m
    environment:
      SPRING_PROFILES_ACTIVE: production
      # Application runtime uses fixed canonical DML identity
      SPRING_DATASOURCE_URL: jdbc:postgresql://openautomate-postgres:5432/openautomate
      SPRING_DATASOURCE_USERNAME: openautomate_app
      SPRING_DATASOURCE_PASSWORD: ${POSTGRES_APP_PASSWORD}
      # Flyway migrations use separate fixed canonical DDL migrator identity
      SPRING_FLYWAY_ENABLED: "true"
      SPRING_FLYWAY_URL: jdbc:postgresql://openautomate-postgres:5432/openautomate
      SPRING_FLYWAY_USER: openautomate_migrator
      SPRING_FLYWAY_PASSWORD: ${POSTGRES_MIGRATOR_PASSWORD}
      SPRING_RABBITMQ_HOST: openautomate-rabbitmq
      SPRING_RABBITMQ_PORT: 5672
      SPRING_RABBITMQ_USERNAME: ${RABBITMQ_APP_USER}
      SPRING_RABBITMQ_PASSWORD: ${RABBITMQ_APP_PASSWORD}
      OPENAUTOMATE_REDIS_ENABLED: "true"
      OPENAUTOMATE_REDIS_CACHE_HOST: openautomate-redis-cache
      OPENAUTOMATE_REDIS_CACHE_PORT: 6379
      OPENAUTOMATE_REDIS_CACHE_PASSWORD: ${REDIS_CACHE_PASSWORD}
      OPENAUTOMATE_REDIS_STATE_HOST: openautomate-redis-state
      OPENAUTOMATE_REDIS_STATE_PORT: 6380
      OPENAUTOMATE_REDIS_STATE_PASSWORD: ${REDIS_STATE_PASSWORD}
      OPENAUTOMATE_ARTIFACTS_DIR: /data/open-automate/artifacts
      OPENAUTOMATE_PROJECTS_DIR: /data/open-automate/projects
      OPENAUTOMATE_SECURITY_TRUSTED_PROXIES: "127.0.0.1,::1,172.26.0.2"
      OPENAUTOMATE_SECURITY_DLQ_ENCRYPTION_KEY: ${OPENAUTOMATE_DLQ_ENCRYPTION_KEY}
      OPENAUTOMATE_SECURITY_DLQ_LEGACY_ENCRYPTION_KEY: ${OPENAUTOMATE_DLQ_LEGACY_ENCRYPTION_KEY:-}
      # Management listener binds strictly to management-net interface
      MANAGEMENT_SERVER_ADDRESS: 172.27.0.3
      MANAGEMENT_SERVER_PORT: 8081
      OTEL_EXPORTER_OTLP_ENDPOINT: http://openautomate-alloy:4318
      OTEL_EXPORTER_OTLP_PROTOCOL: http/protobuf
      OTEL_SERVICE_NAME: openautomate-control-plane
    volumes:
      - projects-data:/data/open-automate/projects:rw,z
      - artifacts-data:/data/open-automate/artifacts:rw,z
    networks:
      frontend-net:
        ipv4_address: 172.20.0.3
      execution-net:
        ipv4_address: 172.22.0.2
      datastore-net:
        ipv4_address: 172.23.0.2
      telemetry-ingest-net:
        ipv4_address: 172.24.0.3
      notification-net:
        ipv4_address: 172.26.0.3
      management-net:
        ipv4_address: 172.27.0.3
    depends_on:
      openautomate-postgres:
        condition: service_healthy
      openautomate-rabbitmq:
        condition: service_healthy
      openautomate-redis-state:
        condition: service_healthy
      openautomate-redis-cache:
        condition: service_healthy
    healthcheck:
      test: ["CMD-SHELL", "curl -f http://172.27.0.3:8081/actuator/health/readiness || exit 1"]
      interval: 15s
      timeout: 5s
      start_period: 30s
      retries: 3
    deploy:
      resources:
        limits:
          cpus: '4.0'
          memory: 4096M
        reservations:
          cpus: '1.0'
          memory: 2048M

  # 3. Playwright Browser Worker 1
  openautomate-worker-1:
    image: registry.cdac.in/openautomate/worker:0.1.0-SNAPSHOT
    container_name: openautomate-worker-1
    restart: unless-stopped
    user: "10001:10001"
    cap_drop:
      - ALL
    security_opt:
      - no-new-privileges:true
    read_only: true
    pids_limit: 1024
    shm_size: '2gb'
    sysctls:
      net.ipv6.conf.all.disable_ipv6: 1
      net.ipv6.conf.default.disable_ipv6: 1
    tmpfs:
      - /tmp:rw,nosuid,nodev,size=1024m
      - /opt/openautomate-worker/tmp:rw,nosuid,nodev,size=512m
      - /home/workeruser/.cache:rw,nosuid,nodev,size=1024m
    environment:
      WORKER_ID: worker-node-01
      CONTROL_PLANE_URL: http://172.22.0.2:8080
      RABBITMQ_HOST: openautomate-rabbitmq
      RABBITMQ_PORT: 5672
      RABBITMQ_USERNAME: openautomate_worker_01
      RABBITMQ_PASSWORD: ${RABBITMQ_WORKER_01_PASSWORD}
      OTEL_EXPORTER_OTLP_ENDPOINT: http://openautomate-alloy:4318
      OTEL_EXPORTER_OTLP_PROTOCOL: http/protobuf
      OTEL_SERVICE_NAME: openautomate-worker-01
    networks:
      execution-net:
        ipv4_address: 172.22.0.11
      telemetry-ingest-net:
        ipv4_address: 172.24.0.11
      worker-egress-net:
        ipv4_address: 172.21.0.11
    depends_on:
      openautomate-control-plane:
        condition: service_healthy
      openautomate-rabbitmq:
        condition: service_healthy
    healthcheck:
      test: ["CMD-SHELL", "test -f /tmp/worker-heartbeat.alive && test $$(find /tmp/worker-heartbeat.alive -mmin -1.0 | wc -l) -gt 0 || exit 1"]
      interval: 20s
      timeout: 5s
      start_period: 15s
      retries: 3
    deploy:
      resources:
        limits:
          cpus: '3.0'
          memory: 4096M
        reservations:
          cpus: '1.0'
          memory: 2048M

  # 4. Playwright Browser Worker 2
  openautomate-worker-2:
    image: registry.cdac.in/openautomate/worker:0.1.0-SNAPSHOT
    container_name: openautomate-worker-2
    restart: unless-stopped
    user: "10001:10001"
    cap_drop:
      - ALL
    security_opt:
      - no-new-privileges:true
    read_only: true
    pids_limit: 1024
    shm_size: '2gb'
    sysctls:
      net.ipv6.conf.all.disable_ipv6: 1
      net.ipv6.conf.default.disable_ipv6: 1
    tmpfs:
      - /tmp:rw,nosuid,nodev,size=1024m
      - /opt/openautomate-worker/tmp:rw,nosuid,nodev,size=512m
      - /home/workeruser/.cache:rw,nosuid,nodev,size=1024m
    environment:
      WORKER_ID: worker-node-02
      CONTROL_PLANE_URL: http://172.22.0.2:8080
      RABBITMQ_HOST: openautomate-rabbitmq
      RABBITMQ_PORT: 5672
      RABBITMQ_USERNAME: openautomate_worker_02
      RABBITMQ_PASSWORD: ${RABBITMQ_WORKER_02_PASSWORD}
      OTEL_EXPORTER_OTLP_ENDPOINT: http://openautomate-alloy:4318
      OTEL_EXPORTER_OTLP_PROTOCOL: http/protobuf
      OTEL_SERVICE_NAME: openautomate-worker-02
    networks:
      execution-net:
        ipv4_address: 172.22.0.12
      telemetry-ingest-net:
        ipv4_address: 172.24.0.12
      worker-egress-net:
        ipv4_address: 172.21.0.12
    depends_on:
      openautomate-control-plane:
        condition: service_healthy
      openautomate-rabbitmq:
        condition: service_healthy
    healthcheck:
      test: ["CMD-SHELL", "test -f /tmp/worker-heartbeat.alive && test $$(find /tmp/worker-heartbeat.alive -mmin -1.0 | wc -l) -gt 0 || exit 1"]
      interval: 20s
      timeout: 5s
      start_period: 15s
      retries: 3
    deploy:
      resources:
        limits:
          cpus: '3.0'
          memory: 4096M
        reservations:
          cpus: '1.0'
          memory: 2048M

  # 5. Playwright Browser Worker 3
  openautomate-worker-3:
    image: registry.cdac.in/openautomate/worker:0.1.0-SNAPSHOT
    container_name: openautomate-worker-3
    restart: unless-stopped
    user: "10001:10001"
    cap_drop:
      - ALL
    security_opt:
      - no-new-privileges:true
    read_only: true
    pids_limit: 1024
    shm_size: '2gb'
    sysctls:
      net.ipv6.conf.all.disable_ipv6: 1
      net.ipv6.conf.default.disable_ipv6: 1
    tmpfs:
      - /tmp:rw,nosuid,nodev,size=1024m
      - /opt/openautomate-worker/tmp:rw,nosuid,nodev,size=512m
      - /home/workeruser/.cache:rw,nosuid,nodev,size=1024m
    environment:
      WORKER_ID: worker-node-03
      CONTROL_PLANE_URL: http://172.22.0.2:8080
      RABBITMQ_HOST: openautomate-rabbitmq
      RABBITMQ_PORT: 5672
      RABBITMQ_USERNAME: openautomate_worker_03
      RABBITMQ_PASSWORD: ${RABBITMQ_WORKER_03_PASSWORD}
      OTEL_EXPORTER_OTLP_ENDPOINT: http://openautomate-alloy:4318
      OTEL_EXPORTER_OTLP_PROTOCOL: http/protobuf
      OTEL_SERVICE_NAME: openautomate-worker-03
    networks:
      execution-net:
        ipv4_address: 172.22.0.13
      telemetry-ingest-net:
        ipv4_address: 172.24.0.13
      worker-egress-net:
        ipv4_address: 172.21.0.13
    depends_on:
      openautomate-control-plane:
        condition: service_healthy
      openautomate-rabbitmq:
        condition: service_healthy
    healthcheck:
      test: ["CMD-SHELL", "test -f /tmp/worker-heartbeat.alive && test $$(find /tmp/worker-heartbeat.alive -mmin -1.0 | wc -l) -gt 0 || exit 1"]
      interval: 20s
      timeout: 5s
      start_period: 15s
      retries: 3
    deploy:
      resources:
        limits:
          cpus: '3.0'
          memory: 4096M
        reservations:
          cpus: '1.0'
          memory: 2048M

  # 6. PostgreSQL 18.3 Durable Storage Engine
  openautomate-postgres:
    image: postgres:18.3-alpine
    container_name: openautomate-postgres
    restart: unless-stopped
    user: "70:70"
    cap_drop:
      - ALL
    security_opt:
      - no-new-privileges:true
    pids_limit: 256
    environment:
      POSTGRES_DB: openautomate
      POSTGRES_USER: ${POSTGRES_DB_ADMIN_USER}
      POSTGRES_PASSWORD: ${POSTGRES_DB_ADMIN_PASSWORD}
      POSTGRES_MIGRATOR_PASSWORD: ${POSTGRES_MIGRATOR_PASSWORD}
      POSTGRES_APP_PASSWORD: ${POSTGRES_APP_PASSWORD}
      POSTGRES_EXPORTER_PASSWORD: ${POSTGRES_EXPORTER_PASSWORD}
      PGDATA: /var/lib/postgresql/data/pgdata
    volumes:
      - postgres-data:/var/lib/postgresql/data/pgdata:rw,Z
      - /data/open-automate/postgres/init:/docker-entrypoint-initdb.d:ro,Z
    networks:
      datastore-net:
        ipv4_address: 172.23.0.3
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
        reservations:
          cpus: '0.5'
          memory: 1024M

  # 7. RabbitMQ 3.13 Messaging Broker
  openautomate-rabbitmq:
    image: rabbitmq:3.13-management-alpine
    container_name: openautomate-rabbitmq
    restart: unless-stopped
    user: "999:999"
    cap_drop:
      - ALL
    security_opt:
      - no-new-privileges:true
    pids_limit: 512
    environment:
      RABBITMQ_DEFAULT_USER: ${RABBITMQ_ADMIN_USER}
      RABBITMQ_DEFAULT_PASS: ${RABBITMQ_ADMIN_PASSWORD}
      RABBITMQ_VM_MEMORY_HIGH_WATERMARK: "0.7"
      RABBITMQ_DISK_FREE_LIMIT: "5GB"
      # Restrict management port 15672 to loopback; bind Prometheus metrics strictly to telemetry-storage-net IP (172.25.0.8)
      RABBITMQ_SERVER_ADDITIONAL_ERL_ARGS: "-rabbitmq_management tcp_config [{ip,\"127.0.0.1\"}] -rabbitmq_prometheus tcp_config [{ip,\"172.25.0.8\"},{port,15692}] path \"/metrics\""
    volumes:
      - rabbitmq-data:/var/lib/rabbitmq:rw,Z
    networks:
      execution-net:
        ipv4_address: 172.22.0.3
      telemetry-storage-net:
        ipv4_address: 172.25.0.8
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
        reservations:
          cpus: '0.5'
          memory: 512M

  # 8. Redis Multi-Tier Cache (allkeys-lru on Port 6379)
  openautomate-redis-cache:
    image: redis:7.2-alpine
    container_name: openautomate-redis-cache
    restart: unless-stopped
    user: "999:999"
    cap_drop:
      - ALL
    security_opt:
      - no-new-privileges:true
    pids_limit: 128
    command: ["redis-server", "/usr/local/etc/redis/redis.conf"]
    volumes:
      - /data/open-automate/redis-cache/redis.conf:/usr/local/etc/redis/redis.conf:ro,Z
    networks:
      datastore-net:
        ipv4_address: 172.23.0.4
    healthcheck:
      test: ["CMD-SHELL", "REDISCLI_AUTH=\"$$REDIS_CACHE_PASSWORD\" redis-cli ping | grep -q PONG || exit 1"]
      interval: 5s
      timeout: 3s
      retries: 5
    environment:
      REDIS_CACHE_PASSWORD: ${REDIS_CACHE_PASSWORD}
    deploy:
      resources:
        limits:
          cpus: '1.0'
          memory: 1280M
        reservations:
          cpus: '0.25'
          memory: 256M

  # 9. Redis Dedicated Persistent State (noeviction + Multi-part AOF on Port 6380)
  openautomate-redis-state:
    image: redis:7.2-alpine
    container_name: openautomate-redis-state
    restart: unless-stopped
    user: "999:999"
    cap_drop:
      - ALL
    security_opt:
      - no-new-privileges:true
    pids_limit: 128
    command: ["redis-server", "/usr/local/etc/redis/redis.conf"]
    volumes:
      - /data/open-automate/redis-state/redis.conf:/usr/local/etc/redis/redis.conf:ro,Z
      - redis-state-data:/data:rw,Z
    networks:
      datastore-net:
        ipv4_address: 172.23.0.5
    healthcheck:
      test: ["CMD-SHELL", "REDISCLI_AUTH=\"$$REDIS_STATE_PASSWORD\" redis-cli -p 6380 ping | grep -q PONG || exit 1"]
      interval: 5s
      timeout: 3s
      retries: 5
    environment:
      REDIS_STATE_PASSWORD: ${REDIS_STATE_PASSWORD}
    deploy:
      resources:
        limits:
          cpus: '1.0'
          memory: 2560M
        reservations:
          cpus: '0.25'
          memory: 512M

  # 10. Prometheus 3.13.5 Time-Series Metrics
  openautomate-prometheus:
    image: prom/prometheus:v3.13.5
    container_name: openautomate-prometheus
    restart: unless-stopped
    user: "65534:65534"
    cap_drop:
      - ALL
    security_opt:
      - no-new-privileges:true
    pids_limit: 256
    command:
      - '--config.file=/etc/prometheus/prometheus.yml'
      - '--storage.tsdb.path=/prometheus'
      - '--storage.tsdb.retention.time=30d'
      - '--web.enable-remote-write-receiver'
    volumes:
      - /data/open-automate/prometheus/prometheus.yml:/etc/prometheus/prometheus.yml:ro,Z
      - prometheus-data:/prometheus:rw,Z
    networks:
      telemetry-storage-net:
        ipv4_address: 172.25.0.10
      management-net:
        ipv4_address: 172.27.0.2
    extra_hosts:
      - "host.docker.internal:172.25.0.1"
    healthcheck:
      test: ["CMD-SHELL", "wget -q --tries=1 --spider http://127.0.0.1:9090/-/ready || exit 1"]
      interval: 15s
      timeout: 5s
      retries: 3
    deploy:
      resources:
        limits:
          cpus: '1.5'
          memory: 2048M
        reservations:
          cpus: '0.5'
          memory: 512M

  # 11. Grafana 11.3.0 Visual Operations Dashboard
  openautomate-grafana:
    image: grafana/grafana:11.3.0
    container_name: openautomate-grafana
    restart: unless-stopped
    user: "472:472"
    cap_drop:
      - ALL
    security_opt:
      - no-new-privileges:true
    pids_limit: 128
    environment:
      GF_SECURITY_ADMIN_PASSWORD: ${GRAFANA_ADMIN_PASSWORD}
      GF_USERS_ALLOW_SIGN_UP: "false"
      GF_SERVER_SERVE_FROM_SUB_PATH: "true"
      GF_SERVER_ROOT_URL: "%(protocol)s://%(domain)s:%(http_port)s/grafana/"
      GF_AUTH_PROXY_ENABLED: "true"
      GF_AUTH_PROXY_HEADER_NAME: "X-WEBAUTH-USER"
      GF_AUTH_PROXY_HEADER_PROPERTY: "username"
      GF_AUTH_PROXY_AUTO_SIGN_UP: "true"
      # Whitelist strictly permits Nginx reverse proxy IP on frontend-net
      GF_AUTH_PROXY_WHITELIST: "127.0.0.1, 172.20.0.2"
    volumes:
      - grafana-data:/var/lib/grafana:rw,Z
      - /data/open-automate/grafana/provisioning:/etc/grafana/provisioning:ro,Z
    networks:
      frontend-net:
        ipv4_address: 172.20.0.4
      telemetry-storage-net:
        ipv4_address: 172.25.0.4
    healthcheck:
      test: ["CMD-SHELL", "wget -q --tries=1 --spider http://127.0.0.1:3000/api/health || exit 1"]
      interval: 15s
      timeout: 5s
      retries: 3
    deploy:
      resources:
        limits:
          cpus: '1.0'
          memory: 1024M
        reservations:
          cpus: '0.25'
          memory: 256M

  # 12. Loki 3.2.0 Tenant-Isolated Structured Logs
  openautomate-loki:
    image: grafana/loki:3.2.0
    container_name: openautomate-loki
    restart: unless-stopped
    user: "10001:10001"
    cap_drop:
      - ALL
    security_opt:
      - no-new-privileges:true
    pids_limit: 128
    command: -config.file=/etc/loki/loki-config.yml
    volumes:
      - /data/open-automate/loki/loki-config.yml:/etc/loki/loki-config.yml:ro,Z
      - loki-data:/loki:rw,Z
    networks:
      telemetry-storage-net:
        ipv4_address: 172.25.0.5
    healthcheck:
      test: ["CMD-SHELL", "wget -q --tries=1 --spider http://127.0.0.1:3100/ready || exit 1"]
      interval: 15s
      timeout: 5s
      retries: 3
    deploy:
      resources:
        limits:
          cpus: '1.0'
          memory: 1536M
        reservations:
          cpus: '0.25'
          memory: 512M

  # 13. Tempo 2.6.0 Distributed Tracing
  openautomate-tempo:
    image: grafana/tempo:2.6.0
    container_name: openautomate-tempo
    restart: unless-stopped
    user: "10001:10001"
    cap_drop:
      - ALL
    security_opt:
      - no-new-privileges:true
    pids_limit: 128
    command: -config.file=/etc/tempo/tempo.yml
    volumes:
      - /data/open-automate/tempo/tempo.yml:/etc/tempo/tempo.yml:ro,Z
      - tempo-data:/var/tempo:rw,Z
    networks:
      telemetry-storage-net:
        ipv4_address: 172.25.0.6
    healthcheck:
      test: ["CMD-SHELL", "wget -q --tries=1 --spider http://127.0.0.1:3200/ready || exit 1"]
      interval: 15s
      timeout: 5s
      retries: 3
    deploy:
      resources:
        limits:
          cpus: '1.0'
          memory: 1536M
        reservations:
          cpus: '0.25'
          memory: 512M

  # 14. Grafana Alloy 1.21.3 Telemetry Collector
  openautomate-alloy:
    image: grafana/alloy:v1.21.3
    container_name: openautomate-alloy
    restart: unless-stopped
    user: "10001:10001"
    cap_drop:
      - ALL
    security_opt:
      - no-new-privileges:true
    pids_limit: 256
    command: run --server.http.listen-addr=0.0.0.0:12345 /etc/alloy/config.alloy
    volumes:
      - /data/open-automate/alloy/config.alloy:/etc/alloy/config.alloy:ro,Z
    networks:
      telemetry-ingest-net:
        ipv4_address: 172.24.0.2
      telemetry-storage-net:
        ipv4_address: 172.25.0.2
      datastore-net:
        ipv4_address: 172.23.0.7
    healthcheck:
      test: ["CMD-SHELL", "curl -f http://127.0.0.1:12345/-/ready || exit 1"]
      interval: 15s
      timeout: 5s
      retries: 3
    deploy:
      resources:
        limits:
          cpus: '1.0'
          memory: 1024M
        reservations:
          cpus: '0.25'
          memory: 256M

  # 15. Alertmanager 0.28.0 Incident Notification Engine
  openautomate-alertmanager:
    image: prom/alertmanager:v0.28.0
    container_name: openautomate-alertmanager
    restart: unless-stopped
    user: "65534:65534"
    cap_drop:
      - ALL
    security_opt:
      - no-new-privileges:true
    pids_limit: 128
    volumes:
      - /data/open-automate/alertmanager/alertmanager.yml:/etc/alertmanager/alertmanager.yml:ro,Z
      - alertmanager-data:/alertmanager:rw,Z
    networks:
      telemetry-storage-net:
        ipv4_address: 172.25.0.7
      notification-net:
        ipv4_address: 172.26.0.2
    healthcheck:
      test: ["CMD-SHELL", "wget -q --tries=1 --spider http://127.0.0.1:9093/-/ready || exit 1"]
      interval: 15s
      timeout: 5s
      retries: 3
    deploy:
      resources:
        limits:
          cpus: '0.5'
          memory: 512M
        reservations:
          cpus: '0.1'
          memory: 128M

  # 16. PostgreSQL Metrics Exporter
  openautomate-postgres-exporter:
    image: prometheuscommunity/postgres-exporter:v0.15.0
    container_name: openautomate-postgres-exporter
    restart: unless-stopped
    user: "65534:65534"
    cap_drop:
      - ALL
    security_opt:
      - no-new-privileges:true
    pids_limit: 64
    environment:
      DATA_SOURCE_URI: "openautomate-postgres:5432/openautomate?sslmode=disable"
      DATA_SOURCE_USER: "openautomate_exporter"
      DATA_SOURCE_PASS: "${POSTGRES_EXPORTER_PASSWORD}"
    networks:
      datastore-net:
        ipv4_address: 172.23.0.6
      telemetry-storage-net:
        ipv4_address: 172.25.0.9
    healthcheck:
      test: ["CMD-SHELL", "wget -q --tries=1 --spider http://127.0.0.1:9187/ || exit 1"]
      interval: 15s
      timeout: 5s
      retries: 3
    deploy:
      resources:
        limits:
          cpus: '0.5'
          memory: 256M
        reservations:
          cpus: '0.1'
          memory: 64M
```

---

## 7. Topology Differentiation: Single-Host vs Multi-Node Clustering

### 7.1 Single-Host Baseline (Phase 09 Scope)
In the initial single-host deployment on the AlmaLinux 10 VM (`egov-oam.pune.cdac.in`):
- **RabbitMQ**: Runs as a single broker container (`openautomate-rabbitmq`). Quorum queues provide Raft write-ahead log persistence, message durability across broker process restarts, and poison-message handling. However, single-node RabbitMQ does **not** provide high availability; host hardware failure results in service unavailability until the host is recovered.
- **Redis**: Runs as two standalone containers (`openautomate-redis-cache` and `openautomate-redis-state`). State persistence is guaranteed via multi-part AOF fsync every second, but high-availability failover requires multi-node Redis Sentinel.
- **Database**: Runs as a single containerized PostgreSQL 18.3 instance on `datastore-net`, avoiding host port 5432 collision with any host-level database installation.
- **Workers**: Run as 3 colocated containers on the same host, communicating over internal bridge networks.

### 7.2 Multi-Node Cluster Evolution (Phase 11 Production Scope)
High availability and horizontal scalability are achieved in Phase 11 by distributing components across multiple physical/virtual nodes:
1. **RabbitMQ 3-Node Quorum Cluster**:
   - Nodes deployed across 3 independent VMs.
   - Node discovery automated via `rabbitmq_peer_discovery_classic_config` or Consul/DNS.
   - Inter-node clustering ports enabled: `4369` (EPMD) and `25672` (Erlang distribution).
   - Synchronized Erlang cookie (`/var/lib/rabbitmq/.erlang.cookie`, mode `0400`).
   - Partition handling configured to `pause_minority` or `autoheal`.
   - Quorum queues replicate state machine entries across all 3 nodes with $N/2 + 1$ quorum consensus.
2. **Redis Sentinel High Availability**:
   - 3-node Redis topology with 1 primary, 2 replicas, and 3 Sentinel processes.
   - Spring Boot Control Plane configured with `spring.data.redis.sentinel.master` for automatic transparent failover.
3. **Distributed Worker Grid**:
   - Worker containers deployed onto remote physical execution nodes.
   - Connect outbound over secure mutual TLS to RabbitMQ dispatch queues and Control Plane HTTPS APIs.
   - Strict worker fencing and incarnation UUID tracking (`ExecutionWorkerEntity`) ensure remote workers cannot corrupt state upon network partitioning.

---

## 8. Configuration Management & Least-Privilege Identity Architecture

Environment credentials are systematically injected via a protected environment file (`/data/open-automate/.env.production`) owned exclusively by `root:root` with mode `0600`.

### 8.1 Least-Privilege Role Separation
The deployment architecture enforces strict separation of database and broker privileges:

| Service / Role | Credential Variables | Granted Privileges & Scopes | Security Restrictions |
| :--- | :--- | :--- | :--- |
| **PostgreSQL Bootstrap Admin** | User: `postgres` (or `POSTGRES_DB_ADMIN_USER`)<br/>Secret: `POSTGRES_DB_ADMIN_PASSWORD` | Superuser (`postgres`). Used ONLY during initial database initialization, schema creation, and extension loading (`uuid-ossp`, `pgcrypto`). | NEVER utilized by runtime application containers or exporters. |
| **PostgreSQL Migrator** | Fixed User: `openautomate_migrator`<br/>Secret: `POSTGRES_MIGRATOR_PASSWORD` | DDL permissions on `public` and `openautomate_system` schemas. Used exclusively during Flyway migration execution. | Role identity is fixed canonically to guarantee alignment with migration ownership. |
| **PostgreSQL Runtime App** | Fixed User: `openautomate_app`<br/>Secret: `POSTGRES_APP_PASSWORD` | DML permissions (`SELECT, INSERT, UPDATE, DELETE`) on application tables and sequences. | Fixed identity matches canonical migration grants/revocations (`V1` lines 442–447). Direct `UPDATE`/`DELETE` strictly prohibited on `security_audit_events`. |
| **PostgreSQL Exporter** | Fixed User: `openautomate_exporter`<br/>Secret: `POSTGRES_EXPORTER_PASSWORD` | `pg_monitor` default PostgreSQL role. Read-only access to database statistics and catalog tables. | ZERO table modification or user data access privileges. |
| **RabbitMQ Administrator** | `RABBITMQ_ADMIN_USER`<br/>`RABBITMQ_ADMIN_PASSWORD` | Full administrative control over virtual host `/`, exchanges, queues, and Management API. | Used strictly for administrative inspection and setup. |
| **RabbitMQ App Control Plane**| `RABBITMQ_APP_USER`<br/>`RABBITMQ_APP_PASSWORD` | Full publish and subscribe permissions on all 8 canonical quorum queues and dead-letter exchanges. | Prohibited from executing `queue.purge` (enforced at API layer). |
| **RabbitMQ Worker 01** | User: `openautomate_worker_01`<br/>Secret: `RABBITMQ_WORKER_01_PASSWORD` | Subscribe strictly on worker-node-01 queues; publish to registration and execution events exchanges. | Read restricted strictly to `worker-node-01` queues. ZERO configure permissions (`""`). ZERO administrative or management access. |
| **RabbitMQ Worker 02** | User: `openautomate_worker_02`<br/>Secret: `RABBITMQ_WORKER_02_PASSWORD` | Subscribe strictly on worker-node-02 queues; publish to registration and execution events exchanges. | Read restricted strictly to `worker-node-02` queues. ZERO configure permissions (`""`). ZERO administrative or management access. |
| **RabbitMQ Worker 03** | User: `openautomate_worker_03`<br/>Secret: `RABBITMQ_WORKER_03_PASSWORD` | Subscribe strictly on worker-node-03 queues; publish to registration and execution events exchanges. | Read restricted strictly to `worker-node-03` queues. ZERO configure permissions (`""`). ZERO administrative or management access. |
| **Redis Cache & State** | `REDIS_CACHE_PASSWORD`<br/>`REDIS_STATE_PASSWORD` | Authenticated via protected configuration file `requirepass` directive (mode `0640 root:999`). | Passwords never passed via command-line arguments. Dangerous commands (`FLUSHALL`, `CONFIG`) aliased. |
| **DLQ Encryption Keys** | `OPENAUTOMATE_DLQ_ENCRYPTION_KEY`<br/>`OPENAUTOMATE_DLQ_LEGACY_ENCRYPTION_KEY` | 256-bit AES-GCM symmetric encryption keys for Dead Letter Queue payloads. | Fail-closed production enforcement; historical legacy key used strictly for pre-rotation records. |
| **DEV_ADMIN Bootstrap** | `BOOTSTRAP_DEV_ADMIN_TOKEN` | SHA-256 initial token seed for platform ownership claiming. | Single-use consumption; atomically cleared and revoked upon platform bootstrap. |

### 8.2 Database Identity Bootstrap Provisioning Script
The official PostgreSQL entrypoint processes executable scripts in `/docker-entrypoint-initdb.d/`. OpenAutomate mounts `/data/open-automate/postgres/init/01-init-identities.sh` (mode `0750 root:root`).

To guarantee strict consistency across static Flyway migrations (specifically `V1__init_openautomate_platform.sql` which explicitly revokes and grants permissions on `openautomate_app`) and the bootstrap provisioning script, database role identities are fixed canonically to `openautomate_migrator`, `openautomate_app`, and `openautomate_exporter`. Misleading configurable username variables (`POSTGRES_MIGRATOR_USER`, `POSTGRES_APP_USER`, `POSTGRES_EXPORTER_USER`) are eliminated to prevent silent divergence. The bootstrap script provisions the fixed roles using `psql` variable substitution (`:'variable'`) for safe password literal quoting without shell injection risk:

```bash
#!/bin/sh
set -e

# Executed strictly by postgres superuser during initial cluster creation
# Fixed canonical usernames align with static Flyway migration privileges (V1 lines 442-447)
# Safe SQL literal escaping using psql variables with :'variable' syntax
psql -v ON_ERROR_STOP=1 \
     --username "$POSTGRES_USER" \
     --dbname "$POSTGRES_DB" \
     --set=migrator_pw="$POSTGRES_MIGRATOR_PASSWORD" \
     --set=app_pw="$POSTGRES_APP_PASSWORD" \
     --set=exporter_pw="$POSTGRES_EXPORTER_PASSWORD" <<-'EOSQL'
    -- Create fixed canonical platform identities with safely escaped string literals
    CREATE USER openautomate_migrator WITH PASSWORD :'migrator_pw';
    CREATE USER openautomate_app WITH PASSWORD :'app_pw';
    CREATE USER openautomate_exporter WITH PASSWORD :'exporter_pw';

    -- Grant DDL ownership to Flyway migrator
    GRANT ALL PRIVILEGES ON DATABASE openautomate TO openautomate_migrator;
    GRANT ALL ON SCHEMA public TO openautomate_migrator;
    ALTER SCHEMA public OWNER TO openautomate_migrator;

    -- Grant schema usage and establish default DML permissions for runtime application
    GRANT CONNECT ON DATABASE openautomate TO openautomate_app;
    GRANT USAGE ON SCHEMA public TO openautomate_app;
    ALTER DEFAULT PRIVILEGES FOR ROLE openautomate_migrator IN SCHEMA public
      GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO openautomate_app;
    ALTER DEFAULT PRIVILEGES FOR ROLE openautomate_migrator IN SCHEMA public
      GRANT USAGE, SELECT, UPDATE ON SEQUENCES TO openautomate_app;

    -- Grant telemetry monitoring rights
    GRANT pg_monitor TO openautomate_exporter;
EOSQL
```

#### Order of Privilege Hardening on Audit Tables
The initial bootstrap script executes before Flyway runs and establishes default DML privileges for future tables. Specific table restrictions:
- `REVOKE UPDATE, DELETE ON public.platform_bootstrap_state FROM openautomate_app;` (Line 443)
- `GRANT SELECT ON public.platform_bootstrap_state TO openautomate_app;` (Line 444)
- `REVOKE UPDATE, DELETE, TRUNCATE ON public.security_audit_events FROM openautomate_app;` (Line 446)
- `GRANT SELECT, INSERT ON public.security_audit_events TO openautomate_app;` (Line 447)
together with the tamper-prevention trigger `trg_prevent_audit_tampering` executing `openautomate_system.prevent_audit_tampering()` (Lines 430–440), have been independently verified as committed in the canonical initial migration `backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql` executed under role `openautomate_migrator`. The existing applied migration chain `V1` through `V8` remains strictly immutable; no migrations are modified, and no unverified post-migration hooks are assumed.

### 8.3 RabbitMQ Worker Permissions & Telemetry Metrics Scrape
1. **Worker Role Definition & Per-Worker Isolated Permissions**:
   In accordance with Phase 04 §2.1 and Phase 06 §2.1–§2.4, each worker daemon authenticates under a distinct RabbitMQ user identity, guaranteeing that no worker can read from another worker's dispatch or control queues. RabbitMQ's permission model enforces least privilege across the three permission arguments (`<conf>`, `<write>`, `<read>`):

   ```bash
   # Provision Worker 01 with isolated permissions
   rabbitmqctl add_user openautomate_worker_01 "${RABBITMQ_WORKER_01_PASSWORD}"
   rabbitmqctl set_permissions -p / openautomate_worker_01 \
     "" \
     "^openautomate\.worker\.registration$|^openautomate\.execution\.events$" \
     "^openautomate\.(execution|control)\.worker\.worker-node-01$"

   # Provision Worker 02 with isolated permissions
   rabbitmqctl add_user openautomate_worker_02 "${RABBITMQ_WORKER_02_PASSWORD}"
   rabbitmqctl set_permissions -p / openautomate_worker_02 \
     "" \
     "^openautomate\.worker\.registration$|^openautomate\.execution\.events$" \
     "^openautomate\.(execution|control)\.worker\.worker-node-02$"

   # Provision Worker 03 with isolated permissions
   rabbitmqctl add_user openautomate_worker_03 "${RABBITMQ_WORKER_03_PASSWORD}"
   rabbitmqctl set_permissions -p / openautomate_worker_03 \
     "" \
     "^openautomate\.worker\.registration$|^openautomate\.execution\.events$" \
     "^openautomate\.(execution|control)\.worker\.worker-node-03$"
   ```

   - **Configure Regex (`""`)**: Empty regex granting **ZERO configure permissions** across all worker accounts. Workers are strictly prohibited from declaring, modifying, or deleting queues, exchanges, or bindings. All RabbitMQ topology provisioning is strictly owned and initialized by the Control Plane (`RabbitMqTopologyConfiguration`) during startup.
   - **Write Regex (`"^openautomate\.worker\.registration$|^openautomate\.execution\.events$"`)**: Grants workers publish access strictly to the registration direct exchange (`openautomate.worker.registration`) and the execution events topic exchange (`openautomate.execution.events`).
   - **Read Regex (`"^openautomate\.(execution|control)\.worker\.worker-node-0X$"`)**: Pinned strictly to each worker's own canonical execution queue (`openautomate.execution.worker.worker-node-0X`) and control watchdog queue (`openautomate.control.worker.worker-node-0X`). Worker 01 cannot read from Worker 02 or Worker 03 queues, enforcing strict multi-worker queue isolation.
   - **Credential Governance & Independent Rotation**: Each worker identity authenticates using distinct environment variables in `/data/open-automate/.env.production` (`RABBITMQ_WORKER_01_PASSWORD`, `RABBITMQ_WORKER_02_PASSWORD`, `RABBITMQ_WORKER_03_PASSWORD`), permitting independent credential rotation without downtime for the remaining worker pool or Control Plane.

2. **Native Prometheus Metrics Target & Interface Binding**: The broker runs native Prometheus metrics via `rabbitmq_prometheus` on port `15692` (HTTP `/metrics`). To prevent workers on `execution-net` (IP `172.22.0.3`) from accessing metrics, the Prometheus listener is bound specifically to the container's static IP on `telemetry-storage-net` (`172.25.0.8:15692`) via `RABBITMQ_SERVER_ADDITIONAL_ERL_ARGS`:
   `-rabbitmq_management tcp_config [{ip,"127.0.0.1"}] -rabbitmq_prometheus tcp_config [{ip,"172.25.0.8"},{port,15692}] path "/metrics"`
   Connections to port 15692 arriving on the `execution-net` interface are refused by the kernel TCP stack.

3. **Management Listener Binding**: The management HTTP API on port 15672 is bound strictly to `127.0.0.1` inside the container via `RABBITMQ_SERVER_ADDITIONAL_ERL_ARGS`, preventing workers on `execution-net` from reaching the administrative web UI or API.

### 8.4 Secret Security & Process Inspection Hardening
1. **Redis Protected Configuration Files**:
   To prevent credentials from being readable via `docker ps` or `/proc/<pid>/cmdline`, Redis credentials are not passed as CLI flags. Configuration files (`/data/open-automate/redis-cache/redis.conf` and `/data/open-automate/redis-state/redis.conf`) are mounted `:ro,Z` with ownership `root:999` and mode `0640`, permitting the `redis` daemon (UID 999) to read the configuration while preventing world access.
2. **Health Check Credential Isolation**:
   Redis health checks avoid CLI password flags (`-a`) by injecting `REDISCLI_AUTH="$$REDIS_CACHE_PASSWORD"` in the container subshell context, preventing password leakage in host process tables.
3. **Postgres Exporter Decoupled Environment**:
   Using separate `DATA_SOURCE_USER` and `DATA_SOURCE_PASS` environment variables prevents URL parsing and quoting corruption caused by special characters in passwords.

---

## 9. Frontend Artifact Build & Dynamic Release Switching Pipeline

The production deployment decouples frontend asset compilation from container builds, eliminating Node.js and build tooling from the runtime host:

```
[CI/CD Build Pipeline] ───► npm run build ───► openautomate-frontend-${VERSION}.tar.gz
                                                           │
                                                           ▼ (Secure Transfer)
[/data/open-automate/frontend/]
├── releases/
│   ├── v1.0.0/ ◄── (Immutable static release)
│   └── v1.0.1/
└── current ───► releases/v1.0.1 (Relative Symlink)
         │
         ▼ (Parent directory mounted :ro,z into Nginx)
[/var/www/frontend/current] ◄── Nginx Document Root
```

### 9.1 Dynamic Symlink Resolution Architecture
Docker resolves bind-mount symlinks at container creation time. Binding a symlink target directly (`/data/open-automate/frontend/current:/usr/share/nginx/html`) causes the container to remain pinned to the original inode even after the symlink is updated on the host.

To ensure instantaneous cutover and rollback:
1. Docker Compose mounts the **stable parent directory**: `/data/open-automate/frontend:/var/www/frontend:ro,z`.
2. Inside `/etc/nginx/conf.d/default.conf`, Nginx is configured with:
   ```nginx
   server {
       listen 80;
       listen 443 ssl;
       server_name egov-oam.pune.cdac.in;
       root /var/www/frontend/current;
       index index.html;

       location / {
           try_files $uri $uri/ /index.html;
       }

       # Administrative Operations Center SPA fallback
       location /admin {
           try_files $uri $uri/ /index.html;
       }

       # Explicitly block external Alertmanager webhook access
       location = /api/v1/incidents/webhook {
           return 403;
       }

       # Reverse proxy to Control Plane API
       location /api/ {
           proxy_pass http://172.20.0.3:8080;
           proxy_set_header Host $host;
           proxy_set_header X-Real-IP $remote_addr;
           proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
           proxy_set_header X-Forwarded-Proto $scheme;
       }

       # Grafana DEV_ADMIN reverse proxy with auth_request
       location /grafana/ {
           auth_request /api/v1/auth/verify-dev-admin;
           auth_request_set $dev_admin_user $upstream_http_x_dev_admin_user;

           # Strip any incoming client-supplied identity header
           proxy_set_header X-WEBAUTH-USER "";
           proxy_set_header X-WEBAUTH-USER $dev_admin_user;

           proxy_pass http://172.20.0.4:3000/;
           proxy_set_header Host $host;
       }

       location = /api/v1/auth/verify-dev-admin {
           internal;
           proxy_pass http://172.20.0.3:8080;
           proxy_pass_request_body off;
           proxy_set_header Content-Length "";
           proxy_set_header X-Original-URI $request_uri;
       }
   }
   ```
3. Because the symlink `current -> releases/v1.0.1` is relative and resides within the mounted `/var/www/frontend` directory, Linux kernel path lookup resolves `current` dynamically on each file access inside the container.

### 9.2 Step-by-Step Frontend Cutover & Rollback Runbook
- **Deploy New Version**:
  ```bash
  mkdir -p /data/open-automate/frontend/releases/${VERSION}
  tar -xzf openautomate-frontend-${VERSION}.tar.gz -C /data/open-automate/frontend/releases/${VERSION}
  # Atomically switch relative symlink
  ln -sfn releases/${VERSION} /data/open-automate/frontend/current_tmp
  mv -Tf /data/open-automate/frontend/current_tmp /data/open-automate/frontend/current
  docker compose -f /data/open-automate/docker-compose.yml exec openautomate-nginx nginx -s reload
  ```
- **Instantaneous Rollback**:
  ```bash
  ln -sfn releases/${PREVIOUS_VERSION} /data/open-automate/frontend/current_tmp
  mv -Tf /data/open-automate/frontend/current_tmp /data/open-automate/frontend/current
  docker compose -f /data/open-automate/docker-compose.yml exec openautomate-nginx nginx -s reload
  ```

---

## 10. Phase 07 Independent Host Inventory Reachability Architecture

The Phase 09 deployment architecture strictly maintains the independent host inventory design established in Phase 07. Container monitoring must never displace host-level observability.

### 10.1 Host-Level Exporter Stack
1. **Host Node Exporter**: Runs as an independent `systemd` service directly on the AlmaLinux 10 host OS.
2. **Textfile Collector Directory**: Located at `/var/lib/node_exporter/textfile_collector/`.
3. **Host Inventory Script**: Independent cron job reads the authoritative hardware and platform manifest `/etc/openautomate/inventory.json` and renders metric series into `/var/lib/node_exporter/textfile_collector/inventory.prom`.
4. **Lifecycle Independence**: The host inventory collector operates independently of Docker Engine and continues collecting host telemetry even if the container stack is stopped.

### 10.2 Dedicated Restrictive Firewalld Ingress Policy for Node Exporter
Binding Node Exporter strictly to `127.0.0.1` causes container connections via `host.docker.internal` (which arrive from the bridge gateway IP) to be rejected with `Connection Refused`. Furthermore, Docker's default `host-gateway` keyword does not deterministically resolve to custom bridge gateway IPs across all daemon versions.

To achieve genuine reachability while strictly preserving host security and avoiding `network_mode: host`:
1. Host Node Exporter systemd unit `/etc/systemd/system/node_exporter.service` configures listen addresses on loopback and the statically defined `telemetry-storage-net` gateway interface (`172.25.0.1`):
   ```ini
   ExecStart=/usr/local/bin/node_exporter \
     --collector.textfile.directory=/var/lib/node_exporter/textfile_collector \
     --web.listen-address="127.0.0.1:9100" \
     --web.listen-address="172.25.0.1:9100"
   ```
2. The AlmaLinux `firewalld` daemon enforces a dedicated restrictive policy zone (`openautomate-telemetry`) with default target `DROP`, restricting port 9100 ingress strictly to the Prometheus container's static IP (`172.25.0.10/32`):
   ```bash
   # 1. Create dedicated restrictive zone with default target DROP
   firewall-cmd --permanent --new-zone=openautomate-telemetry
   firewall-cmd --permanent --zone=openautomate-telemetry --set-target=DROP

   # 2. Bind the specific Prometheus container IP to this zone
   firewall-cmd --permanent --zone=openautomate-telemetry --add-source=172.25.0.10/32

   # 3. Allow port 9100 only for traffic in this zone
   firewall-cmd --permanent --zone=openautomate-telemetry --add-port=9100/tcp

   # 4. Reload firewalld to apply persistent configuration
   firewall-cmd --reload
   ```
   All other containers on `telemetry-storage-net` or other bridge networks targeting `172.25.0.1:9100` are dropped by the zone target. Host loopback access (`127.0.0.1:9100`) bypasses bridge network filtering and remains fully operational on the host.
3. In Compose, Prometheus defines an explicit mapping `extra_hosts: ["host.docker.internal:172.25.0.1"]`, deterministically mapping `host.docker.internal` to the gateway.
4. `prometheus.yml` scrapes `host.docker.internal:9100`, ingesting host inventory series seamlessly without host network namespace sharing.

---

## 11. Resource Capacity Budget & Sizing Guidelines

### 11.1 Reconciled Resource Arithmetic Table (16 Containers)

| Tier / Subsystem | Participating Services | Aggregate CPU Limit | Aggregate CPU Reservation | Aggregate Memory Limit | Aggregate Memory Reservation |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Edge & Ingress** | `openautomate-nginx` | 1.0 vCPUs | 0.25 vCPUs | 512 MiB (0.50 GiB) | 128 MiB (0.125 GiB) |
| **Control Plane** | `openautomate-control-plane` | 4.0 vCPUs | 1.00 vCPUs | 4,096 MiB (4.00 GiB) | 2,048 MiB (2.000 GiB) |
| **Browser Execution**| `openautomate-worker-1..3` (3x 3.0/1.0, 4G/2G) | 9.0 vCPUs | 3.00 vCPUs | 12,288 MiB (12.00 GiB)| 6,144 MiB (6.000 GiB) |
| **Data & Messaging** | `postgres`, `rabbitmq`, `redis-cache`, `redis-state` | 6.0 vCPUs | 1.50 vCPUs | 9,984 MiB (9.75 GiB) | 2,304 MiB (2.250 GiB) |
| **Observability** | `prometheus`, `grafana`, `loki`, `tempo`, `alloy`, `alertmanager`, `postgres-exporter` | 6.5 vCPUs | 1.70 vCPUs | 7,936 MiB (7.75 GiB) | 2,240 MiB (2.188 GiB) |
| **Total Stack** | **16 Containers Total** | **26.5 vCPUs** | **7.45 vCPUs** | **34,816 MiB (34.00 GiB)** | **12,864 MiB (12.56 GiB)**|

*Detailed Subsystem Breakdown*:
- `openautomate-postgres`: 2.0 vCPU limit (0.5 res), 4,096 MiB limit (1,024 MiB res)
- `openautomate-rabbitmq`: 2.0 vCPU limit (0.5 res), 2,048 MiB limit (512 MiB res)
- `openautomate-redis-cache`: 1.0 vCPU limit (0.25 res), 1,280 MiB limit (256 MiB res)
- `openautomate-redis-state`: 1.0 vCPU limit (0.25 res), 2,560 MiB limit (512 MiB res)
- `openautomate-prometheus`: 1.5 vCPU limit (0.5 res), 2,048 MiB limit (512 MiB res)
- `openautomate-grafana`: 1.0 vCPU limit (0.25 res), 1,024 MiB limit (256 MiB res)
- `openautomate-loki`: 1.0 vCPU limit (0.25 res), 1,536 MiB limit (512 MiB res)
- `openautomate-tempo`: 1.0 vCPU limit (0.25 res), 1,536 MiB limit (512 MiB res)
- `openautomate-alloy`: 1.0 vCPU limit (0.25 res), 1,024 MiB limit (256 MiB res)
- `openautomate-alertmanager`: 0.5 vCPU limit (0.10 res), 512 MiB limit (128 MiB res)
- `openautomate-postgres-exporter`: 0.5 vCPU limit (0.10 res), 256 MiB limit (64 MiB res)

### 11.2 Host Sizing Reconciliation (AlmaLinux 10 Host)
- **Minimum Viable Host Capacity (16 vCPUs | 32 GB RAM | 250 GB NVMe)**:
  Aggregate memory limits (34.0 GiB) exceed physical host RAM (32 GB). This configuration represents an overcommit baseline. It is viable only when active worker concurrency is throttled (e.g. 2 active workers) and services operate within reservations (12.56 GiB). Under heavy concurrent load where containers approach upper limits, host memory pressure and Linux OOM-killer invocations will occur.
- **Recommended Production Host Capacity (32 vCPUs | 64 GB RAM | 500 GB NVMe)**:
  Provides full physical memory backing for all container upper limits (34.0 GiB) while reserving 30 GB of RAM for the host Linux kernel, page cache, NVMe I/O buffering, and host Node Exporter, eliminating host-level memory eviction under peak concurrency.
- **CPU Quota Throttling & Capacity Disclaimer**:
  Note that container CPU limits (`cpus: '...'`) enforced by the Linux Completely Fair Scheduler (CFS) quota mechanism can throttle individual container threads if burst consumption exceeds assigned limits within a CFS quota period, independent of overall host idle capacity. Sizing figures represent capacity recommendations subject to operational workload characteristics and formal Phase 11 load qualification.

---

## 12. Hardened Container Security Controls & Browser Sandboxing

### 12.1 Linux Capabilities & Process Isolation
All 16 containers enforce defense-in-depth isolation in Compose:
- `cap_drop: ["ALL"]`: Drops all default Linux capabilities across all containers.
- `security_opt: ["no-new-privileges:true"]`: Prevents privilege escalation via setuid/setgid binaries.
- `read_only: true`: Applied to Control Plane, Workers, and Nginx. Root filesystem is immutable; all writes are confined to explicit `tmpfs` mounts.
- `pids_limit`: Strict limits prevent fork bomb attacks (Workers: 1024, Control Plane: 512, RabbitMQ: 512, Postgres: 256, Exporters: 64).
- `cap_add: ["NET_BIND_SERVICE"]`: Granted narrowly to `openautomate-nginx` to bind low ports 80/443 as non-root user `nginx:101`.

### 12.2 Playwright Browser Worker Sandboxing Rationale
- **Preservation of Chromium Sandbox**: OpenAutomate strictly rejects running browser containers with `--no-sandbox` as a standard operating configuration. Running browsers with disabled sandboxing exposes the container to remote code execution (RCE) from untrusted external web pages.
- **User Namespace Sandboxing**: AlmaLinux 10 kernels support unprivileged user namespaces (`user.max_user_namespaces > 0`). Running workers as non-root `workeruser:10001` enables Chromium's layer-1 and layer-2 sandbox to function natively within the container.
- **Dedicated Shared Memory**: Configured with `shm_size: '2gb'` and container-isolated IPC, satisfying Chromium renderer shared memory needs without exposing host memory.
- **Emergency Fallback Threat Model**: If an institutional host kernel security policy strictly disables unprivileged user namespaces, the worker daemon permits launch argument `--no-sandbox` strictly as a documented emergency fallback. In this event, isolation is compensated by: (a) non-root user execution; (b) dropped Linux capabilities (`cap_drop: ALL`); (c) read-only container root; (d) `no-new-privileges:true`; (e) SSRF firewall drop rules on `worker-egress-net`; and (f) strict incarnation fencing rejecting unauthorized actions.

---

## 13. Staged Rollout, Backup & Non-Destructive Disaster Recovery Runbook

### 13.1 Pre-Deployment Cutover Decision Gate
Before initiating container deployment on the AlmaLinux host:
1. Verify host resources (`free -m`, `lscpu`, `df -h /data`).
2. Verify existing legacy services are operational and create a consistent baseline snapshot.
3. Validate that host port 5432 is unmapped in Docker Compose to prevent port collision with host PostgreSQL.
4. Execute syntax dry-run: `docker compose -f /data/open-automate/docker-compose.yml config`.

### 13.2 Phased Deployment Sequence
1. **Directory Structure Creation**: Initialize `/data/open-automate/` directory hierarchy with matching POSIX UID/GID ownership.
2. **SELinux Context Labeling**: Apply `restorecon -Rv /data/open-automate/` to initialize file labels.
3. **Secret File Generation**: Populate `/data/open-automate/.env.production` with cryptographically generated 256-bit secrets. Set mode `0600 root:root`.
4. **Protected Config Files**: Generate `/data/open-automate/redis-cache/redis.conf` and `/data/open-automate/redis-state/redis.conf` with `requirepass` directives (mode `0640 root:999`).
5. **Database Bootstrap Initialization**: Place `/data/open-automate/postgres/init/01-init-identities.sh` (mode `0750 root:root`).
6. **Frontend Asset Deployment**: Extract frontend release to `/data/open-automate/frontend/releases/vX.Y.Z/` and link relative symlink `current`.
7. **Stateful Datastore Launch**:
   ```bash
   docker compose -f /data/open-automate/docker-compose.yml up -d openautomate-postgres openautomate-rabbitmq openautomate-redis-state openautomate-redis-cache
   ```
8. **Datastore Health Gate**: Verify all datastores report `healthy` via `docker compose ps`.
9. **Control Plane Launch & Migration Gate**:
   ```bash
   docker compose -f /data/open-automate/docker-compose.yml up -d openautomate-control-plane
   ```
   Inspect logs to verify Flyway migrations `V1` through `V8` apply successfully under `openautomate_migrator`.
10. **Worker Fleet Launch**:
    ```bash
    docker compose -f /data/open-automate/docker-compose.yml up -d openautomate-worker-1 openautomate-worker-2 openautomate-worker-3
    ```
    Verify worker registrations appear in Control Plane logs and RabbitMQ connection tables.
11. **Observability Stack Launch**:
    ```bash
    docker compose -f /data/open-automate/docker-compose.yml up -d openautomate-alloy openautomate-prometheus openautomate-loki openautomate-tempo openautomate-grafana openautomate-alertmanager openautomate-postgres-exporter
    ```
12. **Edge Nginx Launch**:
    ```bash
    docker compose -f /data/open-automate/docker-compose.yml up -d openautomate-nginx
    ```
    Verify end-to-end HTTPS ingress and anti-CSRF token exchange.

### 13.3 Non-Destructive Disaster Recovery Runbook
Destructive synchronization commands (e.g. `rsync -a --delete`) are strictly prohibited because they wipe active user project workspaces and newly committed test executions.

#### 1. Graceful Application Quiescence
```bash
docker compose -f /data/open-automate/docker-compose.yml stop openautomate-nginx openautomate-worker-1 openautomate-worker-2 openautomate-worker-3 openautomate-control-plane
```

#### 2. PostgreSQL Disaster Recovery & Flyway Reality
- **Flyway Community Reality**: OpenAutomate utilizes Flyway Community Edition, which does **not** support automated `flyway undo`. Database schema rollback must be performed via full logical restore or an explicitly authored forward-fix migration script (`V9__...sql`).
- **Isolated Target Restoration**:
  ```bash
  # Restore into a temporary staging database to verify consistency before overwriting
  createdb -h 172.23.0.3 -U postgres openautomate_restore_staging
  pg_restore -h 172.23.0.3 -U postgres -d openautomate_restore_staging --clean --if-exists /data/open-automate/backups/postgres-pre-cutover.dump
  # Validate tables and sequences in staging, then perform atomic rename
  ```
- **Reverting to Host PostgreSQL 18 (If Cutover Aborted)**:
  - Stop container: `docker compose -f /data/open-automate/docker-compose.yml stop openautomate-postgres`
  - Verify port 5432 is free: `ss -tulpn | grep 5432`
  - Start host service: `systemctl start postgresql-18`

#### 3. RabbitMQ Message Store Recovery
- Do NOT delete Mnesia directories or message stores.
- Quorum queues preserve message persistence in the Raft WAL on disk (`/data/open-automate/rabbitmq/data/`).
- `rabbitmqadmin export` exports definitions (exchanges, queues, bindings), NOT unacknowledged message bodies. Graceful container stop ensures unacknowledged messages return to `ready` state without message loss.

#### 4. Redis Multi-Part AOF Consistency Verification & Safe Recovery
- Redis state (`openautomate-redis-state`) persists data via multi-part AOF with `appendfsync everysec` under `/data/open-automate/redis-state/data/appendonlydir/`.
- **Pre-Repair Quiescence & Process Verification**:
  Never run `redis-check-aof --fix` while the regular Redis State service is running or while concurrent processes can access the data directory.
  1. Quiesce the stack and stop the Redis State container:
     ```bash
     docker compose -f /data/open-automate/docker-compose.yml stop openautomate-control-plane openautomate-redis-state
     ```
  2. Confirm the Redis State container is fully stopped and no process holds locks on the volume:
     ```bash
     docker compose -f /data/open-automate/docker-compose.yml ps openautomate-redis-state
     ```
  3. Create an immediate pre-repair copy of the entire multi-part AOF directory on the host:
     ```bash
     cp -a /data/open-automate/redis-state/data/appendonlydir /data/open-automate/redis-state/data/appendonlydir.backup-$(date +%s)
     ```
  4. Execute repair in an isolated ephemeral container targeting the multi-part manifest:
     ```bash
     docker run --rm -v /data/open-automate/redis-state/data:/data:Z redis:7.2-alpine \
       redis-check-aof --fix /data/appendonlydir/appendonly.aof.manifest
     ```
  5. Validate dataset and manifest consistency without mutation flags before resuming services:
     ```bash
     docker run --rm -v /data/open-automate/redis-state/data:/data:Z redis:7.2-alpine \
       redis-check-aof /data/appendonlydir/appendonly.aof.manifest
     ```
  6. Restart Redis State and verify healthy startup:
     ```bash
     docker compose -f /data/open-automate/docker-compose.yml up -d openautomate-redis-state
     docker compose -f /data/open-automate/docker-compose.yml up -d openautomate-control-plane
     ```

#### 5. Active Workspace & Artifact Preservation
- `/data/open-automate/projects/` and `/data/open-automate/artifacts/` are **never** restored with `--delete`. User test scripts and newly committed artifacts created during testing are strictly retained.

#### 6. Legacy Tomcat Reinstatement (If Required)
- If complete rollback to the legacy architecture is approved at the cutover gate:
  ```bash
  docker compose -f /data/open-automate/docker-compose.yml down
  systemctl start postgresql-18
  systemctl start tomcat
  ```
  Validate legacy health at `http://127.0.0.1:8080/actuator/health`.

---

## 14. Phase 09 Acceptance & Verification Criteria

The Phase 09 Docker and Deployment Architecture is certified against the following 26 rigorous criteria:

1. **Approved Version Baseline Alignment**: All 16 container images strictly align with the approved baseline (Java 21 LTS, Spring Boot 4.1.2, Tomcat 11, PostgreSQL 18.3, RabbitMQ 3.13+, Redis 7.2+, Playwright 1.48+, Alloy 1.21.3, Prometheus 3.13.5, Grafana 11.3.0, Loki 3.2.0, Tempo 2.6.0, Alertmanager 0.28.0).
2. **Explicit Resource Budget & Arithmetic Integrity**: Aggregate limits (26.5 vCPUs, 34.0 GiB RAM) and reservations (7.45 vCPUs, 12.56 GiB RAM) are mathematically exact across all 16 definitions.
3. **Comprehensive Health Probes**: All 16 containers define meaningful health checks using verified built-in utilities (`pg_isready`, `redis-cli` with `REDISCLI_AUTH`, `rabbitmq-diagnostics`, `curl` targeting `172.27.0.3:8081`, `wget`, `find`).
4. **Control Plane Binaries Confinement**: Control Plane image contains zero browser binaries and no Docker socket mount.
5. **Worker Zero Inbound Exposure**: Worker containers expose zero published or container-level inbound network ports.
6. **No Docker Socket Mounting**: Zero application containers mount `/var/run/docker.sock`.
7. **Worker Database Physical Isolation**: Workers are physically absent from `datastore-net`, have no PostgreSQL driver, possess no database credentials, and have zero network routes to PostgreSQL.
8. **Worker Redis Physical Isolation**: Workers are physically absent from `datastore-net`, possess no Redis credentials, and have zero network routes to Redis Cache or State.
9. **Controlled Browser Worker Egress & Explicit IPv6 Blocking Policy**: Workers navigate outbound over `worker-egress-net` explicitly bound to Linux bridge `br-worker-egress` (`enable_ipv6: false`) with container kernel sysctl IPv6 disabling and host firewall rules dropping all IPv6 forwarding on `br-worker-egress`. Direct raw port 53 forward traffic from `br-worker-egress` is dropped; workers resolve DNS via Docker embedded resolver `127.0.0.11`. Host firewall drops RFC 1918, loopback, CGNAT, metadata (`169.254.169.254`), and non-public IPv4 destinations.
10. **Management Plane Interface Binding Isolation**: Control Plane management port 8081 binds strictly to `172.27.0.3` on `management-net`, returning `Connection Refused` on all other network interfaces.
11. **Canonical Phase 08 Webhook Route Preservation**: Alertmanager delivers webhooks to `POST /api/v1/incidents/webhook` on port 8080 over `notification-net` (`172.26.0.0/28`) with constant-time token authentication and edge Nginx blocking.
12. **Correct OTLP Protocol Specification**: Control Plane and workers explicitly specify `OTEL_EXPORTER_OTLP_PROTOCOL: http/protobuf` targeting Alloy port 4318.
13. **Applied Container Hardening**: Application containers enforce `cap_drop: ["ALL"]`, `security_opt: ["no-new-privileges:true"]`, `read_only: true`, `pids_limit`, and writable `tmpfs` mounts.
14. **Nginx Low-Port Capability Binding**: Nginx runs as non-root `101:101` with `cap_drop: ["ALL"]` and narrow `cap_add: ["NET_BIND_SERVICE"]`.
15. **Preservation of Chromium Sandbox**: Workers run as non-root `workeruser:10001` with user namespace sandboxing; `--no-sandbox` is prohibited except as an emergency documented fallback.
16. **Fixed Database Canonical Identities, Flyway Migrator Separation & Bootstrap Ordering**: Database roles are fixed canonically to `openautomate_migrator`, `openautomate_app`, and `openautomate_exporter`, eliminating divergence between bootstrap, runtime configs, and migrations. Database bootstrap executes `01-init-identities.sh` before migrations using safe `psql` variable escaping (`:'variable'`), and table-specific audit revocations reside canonically in `V1__init_openautomate_platform.sql` (lines 442–447).
17. **Per-Worker Isolated RabbitMQ Permissions & Dedicated Metrics Port**: Each worker daemon authenticates under a distinct RabbitMQ identity (`openautomate_worker_01..03`) with zero configure permissions (`""`), publishing strictly to registration and execution event exchanges, and reading strictly from its own dedicated execution and control queues (`worker-node-01..03`). Prometheus scrapes native metrics on port `15692` bound strictly to `172.25.0.8`, and management port 15672 binds strictly to loopback.
18. **Valid Grafana Auth Proxy Whitelist**: Configured strictly to Nginx IP (`127.0.0.1, 172.20.0.2`). Nginx strips client-supplied headers and injects validated DEV_ADMIN usernames via `auth_request`.
19. **Secret Exposure Hardening**: Redis passwords reside in mode `0640 root:999` configuration files. Health checks pass credentials via `REDISCLI_AUTH`.
20. **Dynamic Frontend Symlink Resolution**: Nginx mounts parent `/data/open-automate/frontend`, allowing atomic relative symlink updates without container recreation.
21. **Independent Host Inventory Reachability & Restrictive Firewall Zone**: Host Node Exporter listens on loopback and the Docker bridge gateway (`172.25.0.1:9100`); dedicated firewalld zone (`openautomate-telemetry`) restricts access strictly to Prometheus container IP (`172.25.0.10`).
22. **Accurate Disaster Recovery Runbooks**: Eliminates Flyway undo and RabbitMQ message export assumptions; establishes isolated database restoration, safe non-concurrent multi-part AOF verification, and workspace retention.
23. **Compose & Deployment Path Consistency**: Distinguishes CI/CD build manifest from host deployment manifest consuming pre-built registry images.
24. **Enforcing SELinux Compliance**: SELinux remains `Enforcing`; mounts distinguish private `:Z` from shared `:z`.
25. **Legacy Host Service Coexistence**: Containerized PostgreSQL publishes zero host ports, preventing port collision with existing host PostgreSQL.
26. **Strict Design-Only Status Maintained**: The specification strictly distinguishes architectural design completion from runtime deployment qualification.

---

## 15. Architectural Dependencies & Prerequisites

The following architectural prerequisites must be settled prior to production deployment cutover:
1. **Target Java 21 LTS Executable WAR Qualification**: `backend/pom.xml` generates an executable `ROOT.war` with embedded Tomcat 11 bootstrap classes via `spring-boot-maven-plugin`. Runtime qualification of this repackaged executable archive under Java 21 LTS inside the `eclipse-temurin:21-jre-jammy` container remains **Pending Deployment Qualification** to be certified in the Phase 10 test harness.
2. **Third-Party Base Image Availability**: Container base images (`eclipse-temurin:21-jre-jammy`, `mcr.microsoft.com/playwright/java:v1.48.0-noble`, `postgres:18.3-alpine`, `rabbitmq:3.13-management-alpine`, `redis:7.2-alpine`, `prom/prometheus:v3.13.5`, `grafana/grafana:11.3.0`, `grafana/loki:3.2.0`, `grafana/tempo:2.6.0`, `grafana/alloy:v1.21.3`, `prom/alertmanager:v0.28.0`) must be mirrored to the local CDAC private registry.
3. **Production Ingress TLS Termination**: SSL/TLS certificates and private keys under `/data/open-automate/nginx/certs/` must be provisioned and validated against the institutional PKI (`egov-oam.pune.cdac.in`) before edge traffic cutover.
4. **Host Kernel User Namespace Verification**: Verification that AlmaLinux 10 kernel parameter `user.max_user_namespaces` is enabled ($> 0$) to support native Chromium sandboxing without `--no-sandbox`.
5. **Host Firewall Persistence & Compatibility Verification**: Verification of persistent `DOCKER-USER` filtering and firewalld rich-rule persistence under AlmaLinux 10 nftables backend across Docker daemon restart cycles.
6. **Dynamic FQDN Forward-Proxy Qualification**: Dynamic FQDN-based egress exception handling requiring safe DNS pre-resolution, connection pinning, and TOCTOU rebinding protection is deferred as an unresolved implementation prerequisite to Phase 11 forward-proxy infrastructure.
7. **Docker Embedded DNS Upstream Forwarding Path Qualification**: Runtime qualification under AlmaLinux 10 and target Docker Engine to observe and certify the precise host packet-filtering hook and socket path for DNS queries forwarded upstream by `dockerd` from `127.0.0.11:53`.
