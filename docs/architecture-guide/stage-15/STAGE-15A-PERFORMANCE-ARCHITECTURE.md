# Stage 15A — Performance Architecture

## 1. Control Plane Request & Concurrency Path

- **Virtual Threads (`backend/src/main/resources/application.properties:77`):** `spring.threads.virtual.enabled=true` enables Java 21 virtual threads for Tomcat request handling, instrumented via `VirtualThreadMetricsConfiguration.java`.
- **Database Pool:** Production `application-prod.properties` relies on HikariCP default pool size (`10`) unless overridden by environment properties (whereas `application-test.properties:18` sets `maximum-pool-size=16`).
- **Atomic Queue Dispatch (`ExecutionDispatchService.java:255`, `ExecutionDispatchQueueJpaRepository.java:41,48`):** Uses PostgreSQL `SELECT ... LIMIT 1 FOR UPDATE SKIP LOCKED` so concurrent worker polls claim work without lock contention.
- **Transactional Outbox (`OutboxInboxPersistenceService.java:99`, `TransactionalOutboxJpaRepository.java:28`):** Also uses `FOR UPDATE SKIP LOCKED` for relay batching and expired claim sweeping.
- **Multipart Artifact Limits (`application.properties:37-38`):** `spring.servlet.multipart.max-file-size=5MB`, `max-request-size=10MB`.

---

## 2. Execution Workers & Playwright Lifecycle

- **Polling & Heartbeat (`WorkerProperties.java:45,82,87`):**
  - `maxConcurrency = 2` (overridden by `OPENAUTOMATE_WORKER_MAX_CONCURRENCY`)
  - `pollIntervalSeconds = 2`
  - `heartbeatIntervalSeconds = 5`
- **Worker Thread Pool (`RemoteExecutionRunner.java:130-131`):** `Executors.newFixedThreadPool(Math.max(1, properties.getMaxConcurrency()))` bounds concurrent Playwright sessions per worker JVM.
- **Containerized Browser Resources (`docker/docker-compose.yml:341-520`):** `worker-1`, `worker-2`, `worker-3` each allocate `shm_size: '2gb'` and `cpus: '2.5'` limit (`0.80` reservation) with default `WORKER_MAX_CONCURRENCY:-2` (total **6** default browser slots).

---

## 3. Supporting Infrastructure

- **Dual Redis (`application.properties:100-115`):** Separate cache (`6379`) and state (`6380`) Lettuce pools (`max-active: 64`, `min-idle: 8`, `max-wait-ms: 200`, `command-timeout-ms: 1000`).
- **RabbitMQ (`application.properties:87-93`):** Correlated publisher confirms + publisher returns + mandatory routing.
- **Telemetry Pipeline:** Control plane, Postgres, Redis, RabbitMQ, Alloy, and Node Exporter are scraped by Prometheus; Worker telemetry flows via OTLP/Alloy (`openautomate_worker_telemetry_drops_total` tracks backpressure drops).
