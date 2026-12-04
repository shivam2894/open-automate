# STAGE-8A.1 — Spring Boot Precedence Verification

## Objective
Verify Spring Boot property precedence claims in `prec-backend` against actual backend source and deployment configuration, separating Spring-bound sources from direct `System.getenv()` bypasses and derived values.

## Source Investigation
1. **Active Spring Property Sources Used by OpenAutomate:**
   - `backend/src/main/java/com/openautomate/OpenAutomateApplication.java:16-22` passes `args` to `SpringApplication.run(...)` (and supports WAR `SpringBootServletInitializer`).
   - JVM `-D` system properties and OS / Docker Compose `environment:` variables override profile and base `.properties` via Spring Boot relaxed binding.
   - Profile-specific files (`application-prod.properties`, `application-dev.properties`, `application-test.properties`) overlay base `application.properties`.
   - `SPRING_APPLICATION_JSON` and programmatic `@PropertySource` registrations are **not configured** in `OpenAutomateApplication`, `docker-compose.yml`, or backend Java sources.
2. **Direct `System.getenv()` Reads (Bypass Spring Binding):**
   - `DlqEvidenceService.java:132,159`: `OPENAUTOMATE_DLQ_ENCRYPTION_KEY`, `OPENAUTOMATE_DLQ_LEGACY_ENCRYPTION_KEY`
   - `GitCredentialEncryptionService.java:50`: `OPENAUTOMATE_ENCRYPTION_KEY`
   - `ClusterNodeRegistryService.java:79-81`: `OPENAUTOMATE_NODE_ID`
   - `ArtifactStorageAuthorityService.java:96`: `NOTIFY_SOCKET`
3. **Derived Values (`OpenAutomateProperties`):**
   - `data-dir`, `default-workspace`, `artifacts-dir`, `logging.dir`, and `playwright-browsers-path` are computed from `openautomate.base-dir` when unset (internal defaults/derivation, not independent external property sources).
4. **Fail-Closed Startup Validation:**
   - `WebSocketOriginPolicy`, `TomcatTrustedProxyConfiguration`, and `DlqEvidenceService` abort startup when required `prod` settings are missing or invalid.

## Correction Applied
- Updated `prec-backend` in `frontend/src/data/architecture-guide/configuration/configurationRelationships.ts` to explicitly separate active Spring property sources, `System.getenv()` bypasses, `OpenAutomateProperties` derived values, and fail-closed startup validation.
