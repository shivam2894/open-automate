# Stage 15A — Scalability & Capacity Assessment

## 1. Verified vs. Unverified Scaling Dimensions

| Component | Current Architecture | Configuration-Supported Scaling | Known Limitations & Unknowns |
| :--- | :--- | :--- | :--- |
| **Control Plane** | Virtual-thread Spring Boot + PostgreSQL leader/leases + Redis state | Horizontal replicas behind Nginx; `FOR UPDATE SKIP LOCKED` avoids dispatch lock pileups | Production Hikari pool defaults to 10 unless tuned; **max RPS unknown** (0 retained k6 results) |
| **Grid Workers** | 3 Compose worker services (`worker-1..3`), `maxConcurrency=2` each (`6` slots), `2s` poll | `WORKER_MAX_CONCURRENCY` env var + additional worker containers | Each browser context needs `/dev/shm` (`2gb` configured); **max concurrent browsers/host unknown** |
| **PostgreSQL** | Single primary instance (`svc-postgres`), Flyway schema with `project_concurrency_quotas` & `concurrency_reservations` | Connection pool tuning + index coverage | High worker count polling every `2s` increases `SKIP LOCKED` query rate; **max worker fleet size unknown** |
| **Dual Redis** | Cache (`6379`) + State (`6380`), `max-active=64` | Pool tuning via `OPENAUTOMATE_REDIS_*` | Single-node Redis per role in Compose (`F15A` unverified HA failover under load) |
| **RabbitMQ** | Single broker (`svc-rabbitmq`), correlated confirms | Queue/consumer tuning | `RabbitMQMemoryAlarm` alert exists; **max message/sec unverified** |
| **Artifact Storage** | Local filesystem volume (`5MB` file / `10MB` request multipart cap) | Host disk capacity (`HostDiskSpaceCritical` alert) | Disk growth from videos/traces under endurance runs; **no S3/MinIO object store** |

## 2. Explicit Unknowns (No Benchmarks Retained)
- Maximum supported concurrent workers: **Unknown (requires live benchmark)**.
- Maximum concurrent Playwright executions per host: **Unknown (6 slots configured in Compose, unbenchmarked)**.
- Sustained HTTP requests/sec and p95/p99 latency under 100 VUs: **Unknown (`results/` empty)**.
