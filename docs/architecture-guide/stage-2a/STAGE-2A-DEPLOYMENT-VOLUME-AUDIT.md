# Stage 2A Deployment Topology & Volume Audit — OpenAutomate Architecture & Engineering Guide

**Stage:** Stage 2A — Architecture Evidence & Interaction Audit  
**Canonical Manifest:** `docker/docker-compose.yml`

---

## 1. Verified Top-Level Counts (`docker/docker-compose.yml`)

| Resource Type | Verified Count | Notes |
| --- | --- | --- |
| Compose Services | **19** | `openautomate-nginx`, `openautomate-control-plane`, `openautomate-worker-1..3`, `openautomate-postgres`, `openautomate-rabbitmq`, `openautomate-redis-cache`, `openautomate-redis-state`, `openautomate-prometheus`, `openautomate-grafana`, `openautomate-loki`, `openautomate-tempo`, `openautomate-alloy`, `openautomate-alertmanager`, `openautomate-postgres-exporter`, `openautomate-redis-cache-exporter`, `openautomate-redis-state-exporter`, `openautomate-portainer` |
| Container Instances | **19** | 1:1 service-to-container mapping (`worker-1`, `worker-2`, `worker-3` are separate service definitions) |
| Declared Networks | **9** | 7 `internal: true` (`execution-net`, `datastore-net`, `telemetry-ingest-net`, `telemetry-storage-net`, `notification-net`, `management-net`, `telemetry-query-net`) + 2 external-capable (`frontend-net`, `worker-egress-net`) |
| Top-Level Named `volumes:` | **10** | All 10 use `driver: local`, `driver_opts: { type: none, o: bind, device: /data/open-automate/... }`; `0` external volumes |
| Service-Level Volume Mounts | **30** | Breakdown below (prior Stage 2 text stated "29 declared bind volumes" — corrected to `10 named persistent bind volumes, 1 host data bind mount, and 19 configuration, certificate, asset, and runtime mounts (30 service mounts total)`) |

## 2. Complete Classification of All 30 Service-Level Mounts

1. **Named Persistent Data Volumes (10 mounts):**
   - `projects-data:/data/open-automate/projects:rw,z` (`openautomate-control-plane:277`)
   - `artifacts-data:/data/open-automate/artifacts:rw,z` (`openautomate-control-plane:278`)
   - `postgres-data:/var/lib/postgresql:rw,Z` (`openautomate-postgres:541`)
   - `rabbitmq-data:/var/lib/rabbitmq:rw,Z` (`openautomate-rabbitmq:586`)
   - `redis-state-data:/data:rw,Z` (`openautomate-redis-state:675`)
   - `prometheus-data:/prometheus:rw,Z` (`openautomate-prometheus:721`)
   - `grafana-data:/var/lib/grafana:rw,Z` (`openautomate-grafana:778`)
   - `loki-data:/loki:rw,Z` (`openautomate-loki:825`)
   - `tempo-data:/var/tempo:rw,Z` (`openautomate-tempo:867`)
   - `alertmanager-data:/alertmanager:rw,Z` (`openautomate-alertmanager:965`)
2. **Host Persistent Data Bind Mount (1 mount):**
   - `/data/open-automate/portainer/data:/data` (`openautomate-portainer:1126`)
3. **Certificates & Secrets Mounts (3 mounts):**
   - `/data/open-automate/nginx/certs:/etc/nginx/certs:ro,z` (`openautomate-nginx:177`)
   - `/data/open-automate/alertmanager/secrets/webhook_token:/etc/alertmanager/secrets/webhook_token:ro,Z` (`openautomate-alertmanager:964`)
   - `/data/open-automate/portainer/admin_pass:/etc/portainer/admin_pass:ro` (`openautomate-portainer:1127`)
4. **Runtime Socket Mount (1 mount):**
   - `/var/run/docker.sock:/var/run/docker.sock` (`openautomate-portainer:1125`)
5. **Static Frontend Asset Bind Mount (1 mount):**
   - `/data/open-automate/frontend:/var/www/frontend:ro,z` (`openautomate-nginx:178`)
6. **Configuration, Init-Script & Provisioning Bind Mounts (14 mounts):**
   - `/data/open-automate/nginx/conf.d:/etc/nginx/conf.d:ro,z` (`openautomate-nginx:176`)
   - `/data/open-automate/postgres/init:/docker-entrypoint-initdb.d:ro,Z` (`openautomate-postgres:542`)
   - `/data/open-automate/rabbitmq/20-openautomate.conf:/etc/rabbitmq/conf.d/20-openautomate.conf:ro,Z` (`openautomate-rabbitmq:587`)
   - `/data/open-automate/rabbitmq/init-users.sh:/usr/local/bin/init-users.sh:ro,Z` (`openautomate-rabbitmq:588`)
   - `/data/open-automate/redis-cache/redis.conf:/usr/local/etc/redis/redis.conf:ro,Z` (`openautomate-redis-cache:634`)
   - `/data/open-automate/redis-state/redis.conf:/usr/local/etc/redis/redis.conf:ro,Z` (`openautomate-redis-state:674`)
   - `/data/open-automate/prometheus/prometheus.yml:/etc/prometheus/prometheus.yml:ro,Z` (`openautomate-prometheus:719`)
   - `/data/open-automate/prometheus/rules:/etc/prometheus/rules:ro,Z` (`openautomate-prometheus:720`)
   - `/data/open-automate/grafana/provisioning:/etc/grafana/provisioning:ro,Z` (`openautomate-grafana:779`)
   - `/data/open-automate/grafana/dashboards:/etc/grafana/dashboards:ro,Z` (`openautomate-grafana:780`)
   - `/data/open-automate/loki/loki-config.yml:/etc/loki/loki-config.yml:ro,Z` (`openautomate-loki:824`)
   - `/data/open-automate/tempo/tempo.yml:/etc/tempo/tempo.yml:ro,Z` (`openautomate-tempo:866`)
   - `/data/open-automate/alloy/config.alloy:/etc/alloy/config.alloy:ro,Z` (`openautomate-alloy:913`)
   - `/data/open-automate/alertmanager/alertmanager.yml:/etc/alertmanager/alertmanager.yml:ro,Z` (`openautomate-alertmanager:963`)
