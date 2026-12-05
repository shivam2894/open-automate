# Stage 14A — Testing and Quality Discovery

**Project:** OpenAutomate Architecture & Engineering Guide  
**Stage:** Stage 14A — Discovery, Audit & Implementation Blueprint (Read-Only Planning)  
**Target Section:** Section 16 — Testing & Quality Engineering Explorer (`/admin/architecture?tab=testing`)  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch / HEAD:** `conditional_execution` @ `f2065a6e2a4119fdc85e46c37deca0b03d5ef075`

---

## 1. Repository Testing Architecture Overview

OpenAutomate's testing surface spans **six** distinct codebases/tooling areas, each with its own test runner, isolation strategy, and infrastructure requirements:

| Module / Area | Test Framework & Runner | Observed Test Files | Key Scope & Execution Boundary |
|---|---|---:|---|
| **`backend/`** | JUnit 5, Spring Boot Test (`4.1.2`), Mockito, MockMvc, Maven Surefire + Failsafe (`3.5.2`) | **231** `.java` files (`2` harness, `2` empty 0-byte placeholders, `16` `@WebMvcTest`, `112` `@SpringBootTest`, `7` `ClusterTestHarness` multi-node, `99` pure unit) | Unit/slice tests + `@SpringBootTest` integration tests against **local** PostgreSQL, dual Redis (`6379`/`6380`), RabbitMQ (`5672`). `0` Testcontainers usages despite `pom.xml` BOM |
| **`execution-core/`** | JUnit 5, AssertJ, Mockito, JDK `HttpServer`, Playwright `1.49.0` | **49** `.java` files (`512` `@Test` methods: `21` browser-independent/`174` tests + `28` Playwright/`338` tests) | `18` Playwright `*Test.java` run under Surefire; `10` `*IntegrationTest.java` (`72` tests) are excluded by Surefire and lack `maven-failsafe-plugin` in `execution-core/pom.xml` |
| **`worker/`** | JUnit 5, Spring Boot Test, Mockito, JDK `HttpServer`, Playwright `1.49.0` | **16** `.java` files (`83` `@Test` methods; `0` `*IntegrationTest.java`) | Bootstrap, `WorkerControlPlaneClient` HTTP retries/errors, `WorkerLifecycleManager` polling/fencing, `RemoteExecutionRunner` (Playwright), `ConsoleLogSanitizer`, `WorkerStagingManager`, `WorkerTelemetryExportService` |
| **`frontend/`** | Vitest `2.1.5`, React Testing Library `16.0.1`, `jsdom` `25.0.1`, Node validation/audit scripts | **79** `.test.ts`/`.test.tsx` files (`615` tests as of Stage 13D) | Component, hook, API client, auth/routing, Architecture Guide metadata/UI (`15` files), and `auditProductionAssets.test.ts`. No Playwright E2E suite; `--testTimeout=15000` needed for deterministic 79-file parallel runs |
| **`extension/`** | Vitest `2.1.5` (`environment: 'node'`, `extension/vite.config.ts:35-37`) | **11** `.test.ts` files (`4,672` lines) | First-party MV3 Chrome/Edge extension (`openautomate-browser-extension`): recorder, spy, frame discovery, pairing, protocol, security, manifest, build |
| **`scripts/deployment/` & `load-tests/`** | Python `unittest` & `k6` load scripts | **2** Python test files + **4** k6 scenarios + `preflight.sh` + `validate-observability-stack.sh` | Deployment gate/orchestrator unit tests (`test_verify_gates.py`, `test_orchestrator_and_recovery.py`) and load tests (`scenario-a`..`d`) |

---

## 2. Test Infrastructure & Dependency Mapping

1. **PostgreSQL (`application-test.properties:14-28`):** Local `jdbc:postgresql://localhost:5432/openautomate_p03_test` (`ddl-auto=validate`, Flyway enabled). No global `@Sql` truncate listener; `69` test files clean tables via `JdbcTemplate` / `deleteAll()` or `ClusterTestHarness.cleanDatabaseTables()` (`pg_advisory_unlock_all()`). `V1BaselineSchemaValidationTest` creates isolated `v1_baseline_<8hex>` schemas; `DevDatabaseMigrationVerificationTest` requires DB name ending in `_test`.
2. **Redis Dual Instances (`application-test.properties:57-72`):** Cache (`:6379`) and State/PubSub (`:6380`). Tests isolate via UUID-prefixed keys and targeted prefix deletes (never `flushDb`/`flushAll`).
3. **RabbitMQ (`localhost:5672`, `application-test.properties:44-53`):** `openautomate.messaging.enabled=true`, `relay-enabled=false`, `sweeper-enabled=false`. Topology tests declare dynamic `worker-test-<UUID>` queues and purge/delete them.
4. **Playwright `1.49.0` Browsers:** Required locally for `28` `execution-core` test classes and `worker` execution tests (`BrowserEngineVerificationTest`, `RemoteExecutionRunner*`). Uses inline JDK `com.sun.net.httpserver.HttpServer` on `127.0.0.1:0` and `11` HTML fixtures under `execution-core/src/test/resources/fixtures/advanced/`.
5. **Temporary Filesystem Storage:** `${java.io.tmpdir}/openautomate-test` globally; `63` backend tests and `2` worker tests use `@TempDir` / `Files.createTempDirectory`.
6. **External Observability / CI:** `WorkerTelemetryExportServiceTest` uses in-memory `SimpleMeterRegistry` + `SpanExporter`. No live Loki/Tempo/Grafana required for unit/integration tests.

---

## 3. CI/CD Quality Gates (`Jenkinsfile` vs. Manual & Unwired Checks)

### Configured 11-Stage `Jenkinsfile` (`Jenkinsfile:1-454`)
1. `Toolchain & Pre-Flight Validation` (`java`, `mvn`, `node`, `npm`, `docker`, `trivy`, `promtool`, `alloy`) — **Blocking**
2. `Static Analysis & Vulnerability Gates` (parallel): `mvn checkstyle:check spotbugs:check -B` (**broken/unconfigured in POMs**), `frontend` `npm ci && npm run lint && npm run typecheck` (`tsc --noEmit`), `trivy fs --severity HIGH,CRITICAL --exit-code 1 .` — **Blocking**
3. `Backend Unit & Slice Tests (Surefire)`: `mvn clean test -B -DforkCount=2 -DreuseForks=true` — **Blocking**
4. `Containerized Integration Tests (Failsafe)`: `mvn failsafe:integration-test failsafe:verify -B` — **Blocking**
5. `Frontend Vitest & Bundling`: `npm test -- --run`, `npm run build` — **Blocking**
6. `Observability Rule & Pipeline Validation`: `promtool check rules/config`, `alloy fmt --check`, `alloy run --dry-run` — **Blocking**
7. `Image Build & Container Security Scan`: `docker build` (`control-plane`, `worker` with `-DskipTests`) + `trivy image` — **Blocking**
8–11. (`main` branch only): `Registry Publication`, `Remote Staging` (`assemble_release_bundle.sh`), `Transactional Deployment & Telemetry Gates` (`verify_gates.py` 5 gates), `Release Promotion` (`:latest`, non-blocking `catchError`).

### Existing Checks NOT Wired into `Jenkinsfile`
- `extension/` Vitest (`11` files), `tsc --noEmit`, `npm run build`.
- `cd frontend && npm run validate:guide` (`validate-architecture-guide.mjs`).
- `cd frontend && node scripts/audit-production-assets.mjs` against `dist/` post-build.
- `python3 -m unittest` for `scripts/deployment/test_verify_gates.py` and `test_orchestrator_and_recovery.py`.
- `deployment/observability/scripts/validate-observability-stack.sh` and `load-tests/` (`k6` scenarios `a`–`d`).

### Missing Quality Gates
- Checkstyle / SpotBugs plugins (referenced by `Jenkinsfile:77` but absent from POMs).
- ESLint (`frontend/package.json:8` aliases `lint` to `tsc --noEmit`).
- Code coverage thresholds (no JaCoCo or Vitest coverage thresholds).
- Automated live browser E2E suite (Playwright/Cypress) against a running Compose stack.

---

## 4. Verified Developer Commands

- Backend unit/slice: `mvn test -pl backend` (note: `27` `@SpringBootTest` classes without `*IntegrationTest` suffix still require local DB/Redis/RabbitMQ)
- Backend integration: `mvn failsafe:integration-test failsafe:verify -pl backend`
- Execution Core unit + Surefire Playwright: `mvn test -pl execution-core`
- Worker tests: `mvn test -pl worker`
- Frontend full suite: `cd frontend && npm test -- --run --testTimeout=15000`
- Guide & asset audit: `cd frontend && npm run validate:guide && npm run build && node scripts/audit-production-assets.mjs`
- Extension tests: `cd extension && npm test && npm run lint && npm run build`
