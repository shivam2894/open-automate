# STAGE-8A.1 — Worker Configuration Resolution Correction

## Objective
Correct the Stage 8/8A Standalone Grid Worker configuration model (`prec-worker`) so it no longer implies a universal JVM-over-Spring precedence hierarchy.

## Source Investigation
1. **`worker/src/main/java/com/openautomate/worker/WorkerApplication.java:24-28`:**
   - Starts `SpringApplication` with `WebApplicationType.NONE`, passing `args` (`application.run(args)`).
2. **`worker/src/main/java/com/openautomate/worker/staging/WorkerStagingManager.java:42`:**
   - Reads `System.getProperty("java.io.tmpdir")` directly to construct `openautomate-worker/<workerId>` staging directory.
3. **`docker/Dockerfile.worker:81` & `docker/entrypoint-worker.sh:47`:**
   - Passes `-Djava.io.tmpdir=/opt/openautomate/worker/tmp` and `-Dplaywright.cli.dir=/opt/openautomate/worker/playwright-driver` via `JAVA_OPTS` (consumed by JVM and Playwright Java driver, not `WorkerProperties`).
4. **`worker/src/main/java/com/openautomate/worker/capability/WorkerCapabilityDetector.java:144,192,203,219`:**
   - Reads `FILTER_BROWSER`, `PLAYWRIGHT_BROWSERS_PATH`, `LOCALAPPDATA`, `DISPLAY`, and `WAYLAND_DISPLAY` directly via `System.getenv(...)`.
5. **`worker/src/main/resources/application.properties` & `WorkerProperties.java`:**
   - Binds `openautomate.worker.*` properties (`OPENAUTOMATE_WORKER_*` env vars, `application.properties`, Java defaults, and setter clamping such as `Math.max(1, heartbeatIntervalSeconds)` at `WorkerProperties.java:236`).
6. **`worker/src/main/java/com/openautomate/worker/WorkerLifecycleManager.java:176-179`:**
   - Adopts `regResp.getHeartbeatIntervalSeconds()` (> 0) from `WorkerRegistrationResponse` directly into the runtime heartbeat scheduler — a runtime update, not a Spring Boot property-source override.

## Three-Lane Model Applied (`prec-worker` in `configurationRelationships.ts`)
- **Lane 1 — JVM & Process-Level:** `-Djava.io.tmpdir`, `-Dplaywright.cli.dir`, and direct `System.getenv()` reads in `WorkerCapabilityDetector` (`FILTER_BROWSER`, `PLAYWRIGHT_BROWSERS_PATH`, `DISPLAY`, `WAYLAND_DISPLAY`).
- **Lane 2 — Spring-Bound `WorkerProperties`:** Command-line `args` -> `OPENAUTOMATE_WORKER_*` env vars -> `worker/src/main/resources/application.properties` -> `WorkerProperties` defaults & clamping.
- **Lane 3 — Runtime Registration Update:** `WorkerLifecycleManager` updates the runtime heartbeat scheduler from Control Plane `WorkerRegistrationResponse`.
