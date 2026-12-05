# Stage 16 — Workstream A: Production HikariCP Configuration Report

**Repository:** `/Users/shivam/Desktop/open-automate`  
**Target File:** `backend/src/main/resources/application-prod.properties`  
**Verification Test:** `backend/src/test/java/com/openautomate/config/ProdHikariPoolConfigurationTest.java`

---

## 1. Infrastructure & Database Capacity Evidence

| Parameter | Verified Value | Source |
|---|---|---|
| PostgreSQL Engine | `postgres:18.3-alpine` | `docker/docker-compose.yml:527` |
| PostgreSQL `max_connections` | `100` (PostgreSQL 18 default; no custom `postgresql.conf` or `-c max_connections` override in repo) | `docker/docker-compose.yml:526-568`, `docker/postgres/init/01-init-identities.sh` |
| PostgreSQL Resource Limits | `cpus: '2.0'`, `memory: 3072M`, `pids: 256` (reservations: `0.85` CPU, `1536M` RAM) | `docker/docker-compose.yml:560-568` |
| Control Plane Instances | `1` (`openautomate-control-plane`, `172.23.0.2` on `datastore-net`) | `docker/docker-compose.yml:213-325` |
| Control Plane Limits & Concurrency | `cpus: '3.0'`, `memory: 4096M`, `spring.threads.virtual.enabled=true` | `docker/docker-compose.yml:317-325`, `application.properties:82` |

---

## 2. Database Clients & Worker Zero-DB-Access Proof

- **Control Plane (`openautomate_app`):** Primary runtime JPA/JDBC pool via `SPRING_DATASOURCE_URL` (`docker/docker-compose.yml:230-232`).
- **Flyway (`openautomate_migrator`):** Startup-only schema migration connection(s) via `SPRING_FLYWAY_URL` (`docker/docker-compose.yml:234-236`), closed after migrations complete.
- **Prometheus PostgreSQL Exporter (`openautomate_exporter`):** `1–2` monitoring connections (`docker/docker-compose.yml:998-1039`).
- **PostgreSQL Healthcheck:** `1` transient `pg_isready` + `psql SELECT 1` connection every `10s` (`docker/docker-compose.yml:550`).
- **Grid Workers (`openautomate-worker-1..3`):** **0 direct DB connections**. Verified via:
  1. `worker/pom.xml`: no JPA, JDBC, PostgreSQL driver, or Flyway dependencies.
  2. `worker/src/main/resources/application.properties`: `spring.main.web-application-type=none`; communicates strictly with Control Plane over HTTP (`/api/v1/grid/workers/*`).
  3. `docker/docker-compose.yml`: workers attach only to `execution-net`, `telemetry-ingest-net`, and `worker-egress-net` — never `datastore-net`.

---

## 3. Sizing Rationale & Applied Configuration

Previously, `backend/src/main/resources/application-prod.properties` omitted all `spring.datasource.hikari.*` properties, falling back to HikariCP's implicit default `maximum-pool-size=10`.

Applied production configuration (`backend/src/main/resources/application-prod.properties:27-33`):

```properties
spring.datasource.hikari.pool-name=OpenAutomateProdPool
spring.datasource.hikari.maximum-pool-size=${SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE:20}
spring.datasource.hikari.minimum-idle=${SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE:5}
spring.datasource.hikari.connection-timeout=${SPRING_DATASOURCE_HIKARI_CONNECTION_TIMEOUT:30000}
spring.datasource.hikari.idle-timeout=${SPRING_DATASOURCE_HIKARI_IDLE_TIMEOUT:600000}
spring.datasource.hikari.max-lifetime=${SPRING_DATASOURCE_HIKARI_MAX_LIFETIME:1800000}
spring.datasource.hikari.leak-detection-threshold=${SPRING_DATASOURCE_HIKARI_LEAK_DETECTION_THRESHOLD:60000}
```

### Connection Budget Summary
- Control Plane (`OpenAutomateProdPool`): **20** max connections (20% of `max_connections=100`).
- `openautomate-postgres-exporter`: **1–2** connections.
- Healthcheck & Flyway startup (transient): **1–2** connections.
- **Peak steady-state connections:** **~22–24 / 100**, leaving **~75+ connections** of headroom for superuser reserved slots (`3`), admin `psql`/maintenance, and future horizontal scaling (even 3 Control Plane replicas at 20 each = 60 <= 97 non-superuser slots).
- Aligns with `openautomate-postgres` `2.0` vCPU / `3072M` RAM limits without context-switch thrashing while doubling throughput headroom for Java 21 virtual-thread HTTP requests, `OutboxRelayService`, and `GridExecutionRecoveryService`.

---

## 4. Test Coverage & Host JDK Note

- Added `backend/src/test/java/com/openautomate/config/ProdHikariPoolConfigurationTest.java` verifying:
  - `application-prod.properties` binds `pool-name=OpenAutomateProdPool`, `maximum-pool-size=20`, `minimum-idle=5`, `connection-timeout=30000`, `idle-timeout=600000`, `max-lifetime=1800000`, and `leak-detection-threshold=60000`.
  - `application-test.properties` retains its independent `maximum-pool-size=16` and `minimum-idle=2`.
- **Execution Note:** `backend/pom.xml` targets Java release `21`. The local macOS host currently has only OpenJDK `17.0.16` installed (`/usr/libexec/java_home -V`), so `mvn -f backend/pom.xml test` failed during `maven-compiler-plugin` with `error: release version 21 not supported`. Execution of `ProdHikariPoolConfigurationTest` must run in a JDK 21 environment (e.g., CI / Docker build container).
