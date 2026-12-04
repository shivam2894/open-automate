# STAGE-8A — Worker Precedence Audit

## Scope
Audit of Concern 5: Standalone Worker configuration precedence verification against actual implementation (`prec-worker`).

## Findings
1. **Startup Property Resolution (`WorkerProperties`):**
   - Worker runs with `spring.main.web-application-type=none` (`WebApplicationType.NONE`).
   - Startup properties follow JVM `-D` flags (`-Dplaywright.cli.dir`, `-Djava.io.tmpdir`) > container env (`OPENAUTOMATE_WORKER_*`, `PLAYWRIGHT_BROWSERS_PATH`) > worker `application.properties` > `WorkerProperties` Java defaults.
   - `WorkerProperties.setHeartbeatIntervalSeconds(int)` clamps the value with `Math.max(1, heartbeatIntervalSeconds)` (`worker/src/main/java/com/openautomate/worker/config/WorkerProperties.java:235-236`).
2. **Clarification on `heartbeatIntervalSeconds` from Control Plane Registration:**
   - Stage 8 previously implied Control Plane registration overrides Spring properties.
   - Inspecting `WorkerLifecycleManager.java:176-179` confirms `regResp.getHeartbeatIntervalSeconds()` updates the **runtime heartbeat scheduler interval** directly when `> 0` — it is registration-derived runtime state, not a Spring property override.

## Correction Applied
- Updated `prec-worker` in `configurationRelationships.ts` to accurately distinguish startup property precedence from runtime scheduler state received via `WorkerRegistrationResponse`.
- Added `cfg-worker-heartbeat-interval` and `cfg-worker-poll-interval` to `configurationCatalog.ts`.
