# Stage 18R-A — Environment Baseline & Readiness Report

**Date:** 2026-12-07T00:12+05:30  
**Target Environment:** AlmaLinux VM (`egov-oam.pune.cdac.in`, `/data/open-automate`)  
**Repository:** `/Users/shivam/Desktop/open-automate` (`conditional_execution`, `064a482b3ecb4e5747abe5ffa7361c6dae614600`, `114` preserved working-tree changes)  
**Readiness Classification:** **READY WITH QUALIFICATIONS** (Live stack is up and healthy for read-only/unauthenticated checks; lacks deployed Stage 17C/18 configs & frontend, has `0` projects and `2` existing users, and no authorized staging test credentials are available in this session)

---

## 1. Directly Observed VM Environment (`egov@egov-oam.pune.cdac.in`)

| Component | Observed Value |
|---|---|
| **OS** | `AlmaLinux release 10.2 (Lavender Lion)` |
| **Hardware** | `8` vCPU, `15Gi` RAM (`9.7Gi` available), `217G` disk (`192G` available, `12%` used) |
| **Docker / Compose** | `Docker version 29.9.3`, `Docker Compose version v5.7.0` |
| **Running Containers (`19`)** | `openautomate-nginx` (`1.27-alpine`, healthy), `openautomate-control-plane` (healthy), `openautomate-worker-1/2/3` (healthy), `openautomate-postgres` (`18.3-alpine`, healthy), `openautomate-redis-cache` & `openautomate-redis-state` (`7.2-alpine`, healthy), `openautomate-rabbitmq` (`3.13-management-alpine`, healthy), `openautomate-grafana` (`11.3.0`, healthy), `openautomate-prometheus` (`v3.13.5`, healthy), `openautomate-tempo` (`2.6.0`, healthy), `openautomate-loki` (`3.2.0`, healthy), `openautomate-alloy` (`v1.21.3`, healthy), `openautomate-alertmanager` (`v0.28.0`, healthy), `openautomate-portainer` (`2.27.1-alpine`, healthy), plus `postgres-exporter` & `redis-exporter` x2 |
| **PostgreSQL** | `PostgreSQL 18.3`; database `openautomate` (`users=2`, `projects=0`, `executions=0`) |
| **Redis** | `Redis 7.2.17` (cache & state; `NOAUTH` enforced) |
| **RabbitMQ** | `3.13.7`; `13` queues active (`worker-registration`, `worker-lifecycle`, `execution-terminal`, `execution-telemetry` each have `1` active consumer) |
| **Workers** | `worker-1/2/3` active (`Scheduled grid assignment poller every 2 seconds`, `Scheduled worker heartbeat every 5 seconds`) |
| **Observability** | Grafana (`database: ok`), Prometheus (`Prometheus Server is Healthy.`), Tempo (`ready`) |
| **Local Browser Engines** | Chromium (`chromium-1255`, `chromium_headless_shell-1255`) on operator workstation; Firefox and WebKit not installed |

---

## 2. Configuration Drift & Blockers Identified

1. **Nginx & Frontend Deployment Drift (`S18R-01`):**
   - Deployed `/data/open-automate/frontend/current -> releases/0.1.0` (`Dec 5 13:25`), predating Stages 16C, 17A–17E, and 18.
   - Deployed `/data/open-automate/nginx/conf.d/default.conf` (`sha256: 1d1b14ad177dea9e85a4e0927e7aa779eb8a7c20042f9d9123b278a629504e40`) differs from repo `docker/nginx/conf.d/default.conf` (`sha256: 3d843224009e9983913f7735c4a8f3a0581a120639448b6e34d26bf29f919ec0`) and lacks Stage 17C `Cache-Control` and restrictive CSP headers.
2. **Non-Disposable Shared Database & Missing Test Fixtures:**
   - `openautomate` has `users=2` and `projects=0`, `executions=0`. No authorized staging user credentials or disposable staging project exist in this session, and creating accounts/projects/test data without explicit authorization is prohibited.
