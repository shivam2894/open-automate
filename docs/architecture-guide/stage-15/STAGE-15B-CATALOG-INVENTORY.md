# Stage 15B — Catalog Inventory

| Catalog Export | Count | Key Verified Properties |
| :--- | ---: | :--- |
| `LOAD_TEST_SCRIPTS` | `5` | `4` k6 scenarios (`perf-scenario-a`..`d`) + `1` bash preflight (`perf-preflight`); all `script-exists-not-executed`, `0` retained runs, `wiredInJenkins: false` |
| `PERFORMANCE_COMPONENTS` | `7` | Control Plane, Grid Workers, Playwright Browser Runtime, PostgreSQL, Dual Redis, RabbitMQ, Telemetry Pipeline |
| `PERFORMANCE_METRICS` | `42` | `41` backend (`scraped: true`) + `1` worker (`openautomate_worker_telemetry_drops_total`, `scraped: false`); explicit `instrumented`/`exported`/`scraped`/`dashboarded`/`alerted` flags |
| `PROMETHEUS_SCRAPE_JOBS` | `8` | `prometheus`, `openautomate-control-plane`, `openautomate-rabbitmq`, `openautomate-postgres-exporter`, `redis-cache`, `redis-state`, `openautomate-alloy`, `openautomate-node-exporter` |
| `PERFORMANCE_DASHBOARDS` | `14` | `01-platform-executive-slo.json` through `14-tenant-concurrency-quotas.json` |
| `PERFORMANCE_ALERT_RULES` | `20` | `13` `performanceRelated: true` + `7` reliability/cluster-HA alerts |
| `SCALABILITY_DIMENSIONS` | `6` | Control Plane, Grid Workers, Playwright Browsers, PostgreSQL, Dual Redis, RabbitMQ — all with explicit `unknownCapacities` |
| `PERFORMANCE_FAILURE_SCENARIOS` | `7` | DB pool, queue backlog, worker saturation, Playwright `/dev/shm`, RabbitMQ memory, Redis timeout, telemetry drops |
| `PERFORMANCE_PLAYBOOKS` | `7` | Safe placeholder commands only; zero external default hostnames or real secrets |
| `STAGE15_FINDINGS` | `6` | `F15A-01` (High), `F15A-02` (High), `F15A-03` (Medium), `F15A-04` (Medium), `F15A-05` (Low), `F15A-06` (Informational) |
| **Stage 15 Line Ranges Verified** | `131` | Verified via `validateSourceReferenceLineRange` in `validate-architecture-guide.mjs` |
