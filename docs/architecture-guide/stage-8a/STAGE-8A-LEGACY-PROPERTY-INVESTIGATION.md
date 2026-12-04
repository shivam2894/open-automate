# STAGE-8A — Legacy Property Investigation (`openautomate.execution.allow-local-navigation`)

## Scope
Audit of Concern 7: Determine whether `openautomate.execution.allow-local-navigation` in `backend/src/main/resources/application-dev.properties:16` is an unused legacy property.

## Verified Repository Evidence
The property is **actively consumed** and was missed in Stage 8 because its `@Value` consumer resides in the `execution-core` module rather than `backend/src/main/java`:

- **Consumer:** `execution-core/src/main/java/com/openautomate/service/execution/NetworkSafetyValidator.java:21-77`
  - Constructor injects `@Value("${openautomate.execution.allow-local-navigation:false}") boolean allowLocalNavigation`.
  - When `false` (production default), navigation to loopback/private network addresses is blocked as SSRF protection; cloud metadata endpoints remain unconditionally blocked even when `true`.
- **Dev Profile:** `backend/src/main/resources/application-dev.properties:16` sets `openautomate.execution.allow-local-navigation=true` for local test fixtures.
- **Test Coverage:** Set to `true` across 18 backend integration tests (including `PlaywrightBrowserExecutionIntegrationTest`, `Phase2ConditionalParityIntegrationTest`, `Phase4DataDrivenGridIsolationIntegrationTest`, `Phase5RecoveryAndGridParityIntegrationTest`, `Phase6LoopAndGridParityIntegrationTest`, `Phase7ComponentAndGridParityIntegrationTest`, and `PlaywrightWebRecorderIntegrationTest`).

## Correction Applied
- Removed the inaccurate "unused legacy property" claim from `docs/architecture-guide/stage-8/STAGE-8-BACKEND-AND-WORKER-CONFIGURATION.md`.
- Added `cfg-exec-allow-local-navigation` to `configurationCatalog.ts` with `evidenceStatus: 'verified-source'`.
