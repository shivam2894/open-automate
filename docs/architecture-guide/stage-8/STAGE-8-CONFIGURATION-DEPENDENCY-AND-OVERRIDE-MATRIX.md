# STAGE-8-CONFIGURATION-DEPENDENCY-AND-OVERRIDE-MATRIX

## Precedence & Resolution Models (6 Documented — Corrected in Stage 8A)
1. **Spring Boot Backend (`property-precedence`):** JVM `-D` flags → OS / Compose env vars → `application-{profile}.properties` → `application.properties` → Java defaults/clamping (note: explicit `System.getenv()` checks bypass Spring relaxed binding).
2. **Standalone Worker (`property-precedence`):** JVM `-D` flags (`-Dplaywright.cli.dir`, `-Djava.io.tmpdir`) → container env (`OPENAUTOMATE_WORKER_*`) → worker `application.properties` → `WorkerProperties` defaults (note: `heartbeatIntervalSeconds` from `WorkerRegistrationResponse` is runtime scheduler state, not a property override).
3. **Frontend Vite Build (`build-time-injection`):** Vite build-time `VITE_*` static replacement (dev vs prod build) alongside static runtime `/api/v1` API client base.
4. **Chrome Extension Storage (`runtime-storage`):** `chrome.storage.local` / `chrome.storage.session` / `chrome.storage.sync` runtime state alongside static `constants.ts` defaults.
5. **Docker Compose (`deployment-composition`):** Distinct mechanisms: (a) Compose `${VAR}` interpolation from shell/env-file/`.env`, (b) container `environment:` injection, and (c) mounted `.conf`/`.yml` service config files (no automatic cross-override).
6. **Nginx Ingress (`reverse-proxy-routing`):** Distinct mechanisms: (a) static `default.conf` (`:ro`) routing/headers, (b) mounted TLS certificate volumes, and (c) per-request dynamic `auth_request` subrequest.

All dependency edges in `CONFIGURATION_ENTRIES` are validated acyclic by `validateStage8Metadata`.
