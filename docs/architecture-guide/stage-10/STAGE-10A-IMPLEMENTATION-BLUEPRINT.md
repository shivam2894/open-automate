# STAGE-10A — Implementation Blueprint (Stage 10 — Deployment Explorer)

## 1. Proposed Information Architecture (10 Sub-Sections)
Route: `/admin/architecture?tab=deployment&sub=<subSection>&item=<itemId>`
1. `overview` — **Deployment Overview** (4-tier infrastructure map: Edge, Application/Grid, Datastores, Observability + Control Plane vs Worker separation + synchronized textual summary).
2. `services` — **Container & Service Explorer** (all 19 services in the canonical Compose manifest, the 6 additional Compose manifests [3 active secondary/standalone + 3 deprecated legacy], and the 7-manifest total including canonical; ports, networks, volumes, healthchecks, resource limits, dependencies).
3. `networks` — **Network & Traffic Explorer** (all 9 Docker networks, 7 `internal: true` vs 2 `internal: false`, Nginx routes, WebSocket/STOMP, HTTPS polling, AMQP, OTLP).
4. `storage` — **Storage & Persistence Explorer** (10 named volumes, host bind mounts, SELinux `:Z`/`:z`, PostgreSQL/Redis AOF/RabbitMQ/Loki/Tempo persistence, backup/rollback gaps).
5. `config-secrets` — **Configuration & Secrets Deployment** (secret injection, `.env`, bind-mounted secret files, redaction, cross-linked to Stage 7 & Stage 8).
6. `pipeline` — **Build & Release Pipeline** (`Jenkinsfile` → `ROOT.war` / `openautomate-worker.jar` / `frontend/dist` → `@sha256` digests → `assemble_release_bundle.sh` → `orchestrate_deploy.sh` → `verify_gates.py`).
7. `lifecycle` — **Deployment Lifecycle** (3-tier startup order, Flyway startup migrations, worker bootstrap/registration, shutdown/SIGUSR1/`@PreDestroy`, crash reconciliation & rollback).
8. `host` — **Host Infrastructure & Prerequisites** (AlmaLinux 10, SELinux Enforcing, CPU/RAM/disk, `/data/open-automate/*`, TLS certs, `nftables`/firewall, and `node_exporter`/timer gap).
9. `environments` — **Environment Comparison** (Local dev `vite`/Maven vs `docker-compose.local-verify.yml` vs `docker-compose.mac-dev.yml` vs Canonical AlmaLinux single-VM production).
10. `troubleshooting` — **Deployment Troubleshooting** (12 deterministic diagnostic trees covering startup, healthchecks, Nginx, DB/Redis/RabbitMQ, worker poll/claim, artifacts, observability, and missing host exporter).

## 2. Metadata & Component Architecture
- **Metadata (`frontend/src/data/architecture-guide/deployment/`):**
  - `deploymentTypes.ts`, `deploymentCatalog.ts`, `deploymentFlows.ts`, `deploymentRelationships.ts`, `deploymentValidation.ts`
  - Reuse `SourceReference`, `FeatureTestRef`, `LearningLevel`, `validateSourceReferenceLineRange`, and pass `validConfigIds` / `validObservabilityIds` cleanly without circular imports.
- **UI (`frontend/src/components/admin/architecture/deployment/`):**
  - Lazy-loaded `DeploymentExplorerSection.tsx` (`createRetryableLazy` + `ChunkErrorBoundary` in `ArchitectureGuidePage.tsx`), supporting Understand/Explore/Engineer levels, integrated search, keyboard navigation, ARIA labels, and textual alternatives for all diagrams.
- **Cross-Stage Integration (Verified Existing IDs):**
  - Stage 2: `dep-*` (`dep-nginx`, `dep-control-plane`, `dep-workers`, `dep-postgres`, `dep-redis`, `dep-rabbitmq`, `dep-alloy`, `dep-prometheus`, `dep-grafana`, `dep-loki`, `dep-tempo`, `dep-alertmanager`, `dep-exporters`, `dep-portainer`)
  - Stage 8: `cfg-otel-endpoint`, `cfg-mgmt-server-port`, `cfg-worker-jvm-opts`, `cfg-nginx-client-max-body`, `cfg-redis-cache-maxmemory`, `cfg-redis-state-maxmemory`, `cfg-flyway-enabled`, `cfg-dlq-encryption-key`
  - Stage 9: `obs-comp-control-plane`, `obs-comp-worker`, `obs-comp-prometheus`, `obs-comp-alloy`, `obs-comp-tempo`, `obs-comp-loki`, `obs-comp-grafana`, `obs-comp-alertmanager`, `obs-comp-node-exporter`, `hc-cp-actuator`, `hc-nginx-edge`, `hc-worker-heartbeat-file`, `hc-datastore-containers`, `obs-find-host-exporters-compose`, `obs-find-redis-memory-latent`

## 3. Phased Implementation Sequence (For Future Stage 10B+ Authorization)
1. **Phase 10B (Metadata & Validation):** Implement `deployment/*.ts`, wire into `validate-architecture-guide.mjs`, verify all `SourceReference` line ranges and cross-stage IDs.
2. **Phase 10C (UI & Routing):** Implement `DeploymentExplorerSection.tsx` and sub-explorers, wire `tab=deployment` in `ArchitectureGuidePage.tsx` and `sections.ts` (`deployment-explorer` → `available`). **Gate:** `ui-constructor` is currently not installed; Phase 10C must not begin until `ui-constructor` is installed or explicit Stage 10C authorization is granted.
3. **Phase 10D (Tests, Build & Security Audit):** Add `Stage10DeploymentExplorer.test.tsx`, update `ArchitectureGuidePage.test.tsx`, run `tsc`, `validate:guide`, Vitest, `npm run build`, and `audit-production-assets.mjs`.
