# STAGE-8-BACKEND-AND-WORKER-CONFIGURATION

## Backend Control Plane
- Profiles: `dev` (default), `prod` (`docker-compose.yml`), `test`.
- `OpenAutomateProperties` (`@ConfigurationProperties("openautomate")`) derives `data-dir`, `default-workspace`, `artifacts-dir`, `logging.dir`, and `playwright-browsers-path` from `openautomate.base-dir` (`~/.openautomate` default).
- Fail-closed startup checks verified:
  1. `WebSocketOriginPolicy`: throws `IllegalStateException` in `prod` if `openautomate.websocket.allowed-origins` / `openautomate.cors.allowed-origins` is empty.
  2. `TomcatTrustedProxyConfiguration`: throws `ApplicationContextException` if `trusted-proxy-ip` / `trusted-proxy-cidr` is invalid.
  3. `DlqEvidenceService`: throws `IllegalStateException` in `prod` if `OPENAUTOMATE_DLQ_ENCRYPTION_KEY` is missing or != 32 bytes.
- Actively consumed property (corrected in Stage 8A): `openautomate.execution.allow-local-navigation` in `application-dev.properties:16` is consumed via `@Value("${openautomate.execution.allow-local-navigation:false}")` in `execution-core/src/main/java/com/openautomate/service/execution/NetworkSafetyValidator.java:24` (plus 18 integration tests).

## Standalone Worker
- Runs with `spring.main.web-application-type=none` (`WebApplicationType.NONE`, zero inbound ports) and excludes RabbitMQ autoconfigurations.
- Communicates exclusively outbound via `WorkerControlPlaneClient` to `openautomate.worker.control-plane-url` using `owk_boot_*` / `owk_sess_*` / `aut_*` tokens.
- Uses `PLAYWRIGHT_BROWSERS_PATH` (`/ms-playwright` in Docker) and `-Dplaywright.cli.dir=/opt/openautomate/worker/playwright-driver` for `noexec` tmpfs compatibility.
