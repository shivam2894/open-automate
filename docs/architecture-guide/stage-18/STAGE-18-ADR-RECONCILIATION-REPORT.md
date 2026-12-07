# OpenAutomate — ADR Catalog Audit Resolution, Architecture Reconciliation & Validation Report

**Date:** 2026-12-07T09:58+05:30  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution`  
**HEAD:** `064a482b3ecb4e5747abe5ffa7361c6dae614600`  
**Preserved Working Tree:** `119` modified/untracked entries preserved intact; zero commits, pushes, or deployments performed.  
**Final Disposition:** **PASS**

---

## 1. Old → New Identifier Mapping (Duplicate Collision Resolution)

| Old ID | Old `adrNumber` | New ID | New `adrNumber` | Subject |
|---|---|---|---|---|
| `adr-030-dev-admin-role` | `ADR-30` | `adr-030-dev-admin-role` (preserved) | `ADR-30` | Platform-Level DEV_ADMIN Role & Single-Active Database Invariant |
| `adr-030-incident-lifecycle` | `ADR-30` (dup) | `adr-039-incident-lifecycle` | `ADR-39` | Durable PostgreSQL Incident Lifecycle Management |
| `adr-031-dev-admin-transfer` | `ADR-31` | `adr-031-dev-admin-transfer` (preserved) | `ADR-31` | Atomic DEV_ADMIN Ownership Transfer |
| `adr-031-telemetry-coalescing` | `ADR-31` (dup) | `adr-040-telemetry-batching` | `ADR-40` | OTLP Telemetry Tail Sampling, Batching & Recorder Keystroke Coalescing |

`decisionsExtensionsValidation.ts` was updated so any duplicate `adrNumber` unconditionally fails validation (`duplicateNumbers.has(adr.adrNumber)`), preventing duplicate ADR numbers from reappearing.

---

## 2. Reconciled ADRs & Evidence

| ADR | ID | Reconciled Summary & Code Evidence |
|---|---|---|
| `ADR-02` | `adr-002-rabbitmq-messaging` | Control Plane uses RabbitMQ `3.13+` for `transactional_outbox`, `inbox_consumed_events`, and DLQ; workers exclude `RabbitAutoConfiguration` (`worker/src/main/resources/application.properties:5-6`). |
| `ADR-06` | `adr-006-outbound-worker-comm` | Workers run headless (`WebApplicationType.NONE`, `RabbitAutoConfiguration` excluded) and poll `/api/v1/grid/workers/*` over outbound HTTP/HTTPS (`worker/src/main/resources/application.properties:1-15`). |
| `ADR-07` | `adr-007-worker-affinity` | Worker incarnation UUID and monotonic `claimGeneration` fencing verified in `WorkerLifecycleManager.java:118-201` and PostgreSQL. |
| `ADR-08` | `adr-008-redis-degraded-mode` | Split-tier Redis: Cache (`6379`, `allkeys-lru`) vs. State (`6380`, `noeviction` + AOF) verified in `docker/docker-compose.yml:625-702`. |
| `ADR-09` | `adr-009-clean-start-schema` | Single canonical Flyway baseline `V1__init_openautomate_platform.sql` defining `40` `CREATE TABLE` statements. |
| `ADR-10` | `adr-010-multiservice-compose` | Updated stale `15` count to `19` services across `9` networks and `10` volumes (`docker/docker-compose.yml`). |
| `ADR-11` | `adr-011-jenkins-cicd` | Updated to `Jenkinsfile.deploy` (canonical pipeline); root `Jenkinsfile` explicitly marked unused legacy (references unconfigured `checkstyle:check spotbugs:check`, absent from `pom.xml` / `backend/pom.xml`). `glossaryCatalog.ts` (`term-cicd-pipeline`) updated accordingly. |
| `ADR-14` | `adr-014-clustered-scheduler` | `ClusterSchedulerLeaderService`, `ClusterNodeRegistryService`, `SuiteSchedulerManager`, and `suite_schedules` verified. |
| `ADR-23` | `adr-023-rabbitmq-memory` | `docker/rabbitmq/20-openautomate.conf` (`vm_memory_high_watermark.relative = 0.7`, `disk_free_limit.absolute = 5GB`) + Compose `768M` cgroup memory limit verified. |
| `ADR-26` | `adr-026-host-ops-agent` | Documented actual separation: Control Plane has zero `docker.sock` mount; `openautomate-portainer` mounts `/var/run/docker.sock` and publishes `9000:9000` (`docker/docker-compose.yml:1122-1155`); `AdminPortainerController` (`@PreAuthorize ROLE_DEV_ADMIN`) brokers `/portainer/` SSO; direct `:9000` is gated by Portainer's own `/etc/portainer/admin_pass` and host firewall, not application `ROLE_DEV_ADMIN`. |
| `ADR-31` | `adr-031-dev-admin-transfer` | Verified `AdminUserController.transferDevAdminOwnership` (`@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")`, `AdminUserController.java:83-91`). |
| `ADR-33` | `adr-033-canonical-topology` | Updated stale `16` count to `19` services (`docker/docker-compose.yml`). |
| `ADR-40` | `adr-040-telemetry-batching` | Distinguishes `WebRecorderSession.java:37` keystroke coalescing, OTLP trace/log emission, Alloy `tail_sampling` (`decision_wait = "10s"`), and Prometheus `remote_write` (`batch_send_deadline = "5s"`). Removed unimplemented `250ms` browser-step OTLP coalescer claim. |
| `N/A` | `adr-s0-01-executable-war` | Documented reconstructed current rationale for `ROOT.war` + `SpringBootServletInitializer` + `java -jar` (`Dockerfile.control-plane:76-77`). |

---

## 3. Final ADR Counters & Calculation Method

Computed by `validateStage11Metadata` in `frontend/src/data/architecture-guide/decisions-extensions/decisionsExtensionsValidation.ts`:

| Counter | Formula | Final Value |
|---|---|---|
| `TOTAL ADRS` (`adrs`) | `input.adrs.length` | **43** |
| `VERIFIED` (`verifiedImplementedAdrs`) | `codeReconciliationStatus === 'verified-implemented'` | **43** |
| `SUPERSEDED` (`supersededAdrs`) | `codeReconciliationStatus === 'superseded-in-code'` | **0** |
| `PARTIAL` (`partiallyImplementedAdrs`) | `codeReconciliationStatus === 'partially-implemented'` | **0** |
| `NOT VERIFIED` (`notVerifiedAdrs`) | `codeReconciliationStatus === 'not-verified'` | **0** |
| `UNKNOWN RATIONALE` (`unknownRationaleAdrs`) | `!a.rationaleKnown` | **0** |
| `DUPLICATE #S` (`duplicateAdrNumbers`) | Distinct `adrNumber` values appearing `> 1` time | **0** |

---

## 4. Verification & Build Results (Post-Final Edit)

| Check | Command | Observed Result |
|---|---|---|
| Production TypeScript | `cd frontend && npm run typecheck:prod` | **PASS** (`0` errors) |
| Test TypeScript | `cd frontend && npm run typecheck:test` | **PASS** (`0` errors) |
| E2E TypeScript | `cd frontend && npm run typecheck:e2e` | **PASS** (`0` errors) |
| Full Frontend Vitest Suite (incl. `Stage11DecisionsExtensionsMetadata.test.tsx` & `Stage11DecisionsExtensionsUI.test.tsx`) | `cd frontend && npm test -- --run --testTimeout=15000` | **PASS** (`91 passed (91)` files, `714 passed (714)` tests, `34.38s`) |
| Architecture Guide Validator | `cd frontend && npm run validate:guide` | **PASS** (`Architecture Guide Validation PASSED`) |
| Frontend Production Build | `cd frontend && npm run build` | **PASS** (`2516 modules transformed`, `built in 16.18s`, `71` files, `8,760,743` bytes, `0` source maps) |
| Production Asset Audit | `cd frontend && node scripts/audit-production-assets.mjs` | **PASS** (`0` genuine exposures, `0` unresolved) |

---

## 5. Deployment Status

**DEPLOYMENT TO VM: NOT PERFORMED** (per task boundary).

If/when approved to deploy the updated frontend bundle to `egov-oam.pune.cdac.in` (`/data/open-automate`):
- **Files:** Compiled `frontend/dist` bundle (`frontend-dist.tar.gz`) → `/data/open-automate/frontend/releases/0.1.0-b<timestamp>` + `ln -sfn` symlink `/data/open-automate/frontend/current` + `nginx -s reload`.
- **Current VM release:** `releases/0.1.0-b202612070108`.
- **Rollback:** `sudo ln -sfn releases/0.1.0-b202612070108 /data/open-automate/frontend/current && docker compose exec -T openautomate-nginx nginx -s reload`.
