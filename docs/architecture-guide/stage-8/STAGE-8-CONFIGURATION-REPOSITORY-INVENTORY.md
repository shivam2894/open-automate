# STAGE-8-CONFIGURATION-REPOSITORY-INVENTORY

**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution`  
**Baseline SHA:** `23d14c8727fa0b3611dfa4efe021241befb4f086`

## Scope Inspected
- **Backend:** `application.properties`, `application-dev.properties`, `application-prod.properties`, `application-test.properties`, `OpenAutomateProperties.java`, `SecurityConfig.java`, `WebSocketConfig.java`, `WebSocketOriginPolicy.java`, `BrowserCookiePolicy.java`, `RedisDualInstanceConfiguration.java`, `RabbitMqTopologyConfiguration.java`, `OtlpTelemetryConfiguration.java`, `DlqEvidenceService.java`, `TomcatTrustedProxyConfiguration.java`.
- **Worker:** `worker/src/main/resources/application.properties`, `WorkerApplication.java`, `WorkerProperties.java`, `WorkerControlPlaneClient.java`, `WorkerLifecycleManager.java`, `WorkerCapabilityDetector.java`, `WorkerOtlpTelemetryConfiguration.java`, `docker/Dockerfile.worker`, `docker/entrypoint-worker.sh`.
- **Frontend & Extension:** `frontend/vite.config.ts`, `frontend/src/data/architecture-guide/sourceLinks.ts`, `frontend/src/api/client.ts`, `extension/manifest.json`, `extension/src/common/constants.ts`, `extension/src/common/storage.ts`.
- **Infrastructure & Observability:** `docker/docker-compose.yml`, `docker/nginx/conf.d/default.conf`, `docker/redis-cache.conf`, `docker/redis-state.conf`, `docker/rabbitmq/20-openautomate.conf`, `docker/observability/*`.
