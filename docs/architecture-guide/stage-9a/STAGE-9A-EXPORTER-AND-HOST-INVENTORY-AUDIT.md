# STAGE-9A — Exporter and Host Inventory Audit (Audit B)

## Deployment-Evidence Matrix
| Component / Target | Configured Target | Deployment Mechanism | Scheduling Mechanism | Verification Status |
|---|---|---|---|---|
| `openautomate-node-exporter` | `prometheus.yml:102-107` (`172.25.0.1:9100`, bridge gateway) | **Not in canonical `docker/docker-compose.yml`**; defined in standalone `deployment/observability/docker-compose.observability.yml:103-114` (`prom/node-exporter:v1.8.2`) or expected on host | None in repository | **Configuration-verified (host runtime NOT verified)** |
| `openautomate-cadvisor` | Scraped in `deployment/observability/alloy/config.alloy` | **Not in canonical `docker/docker-compose.yml`**; defined in `deployment/observability/docker-compose.observability.yml:116-127` | None in repository | **Configuration-verified (host runtime NOT verified)** |
| `publish-host-inventory.sh` | Writes `/var/lib/node_exporter/textfile_collector/inventory.prom` | Executable shell script (`-rwxr-xr-x`, `deployment/observability/inventory/publish-host-inventory.sh`) | **No `.timer` or systemd service unit in `deployment/`** schedules it | **Source-verified (scheduled execution NOT verified)** |

## Dependent Dashboards & Alert Rules
- **Dashboards:** `01-platform-executive-slo.json`, `06-transactional-outbox-dlq.json`, `08-storage-authority-artifacts.json`, `10-host-container-infra.json`, `14-tenant-concurrency-quotas.json`.
- **Alert Rules:** `OutboxRelayOldestMessageAgeWarning`, `OutboxRelayOldestMessageAgeCritical`, `OutboxDeadLetterSpike`, `DLQMessagesAccumulating`, `StorageAuthorityUnresponsive`, `HostDiskSpaceCritical`, `ControlPlaneInventoryUnavailable`.
- **Recording Rules:** `openautomate:controlplane_inventory_valid:bool`, `openautomate:controlplane_expected_targets:count`, `openautomate:worker_grid_desired_max:30d`.

## Finding
- **Finding ID:** `F9A-02`
- **Severity:** `MEDIUM`
- **Exact File Paths:** `docker/observability/prometheus/prometheus.yml:101-107`, `docker/docker-compose.yml`, `deployment/observability/inventory/publish-host-inventory.sh`
- **Relevant Symbol/Key:** `job_name: "openautomate-node-exporter"`
- **Evidence:** Canonical `docker/docker-compose.yml` omits `node-exporter` and `cAdvisor`, and no systemd timer exists in `deployment/` to run `publish-host-inventory.sh`. Stage 9 metadata (`obs-comp-node-exporter`, `obs-find-host-exporters-compose`, `ts-16-host-metrics-missing`) accurately marks this `partially-verified` / `open` without claiming runtime emission.
- **Recommended Correction:** Keep documented as `partially-verified` / host-dependent until AlmaLinux host systemd timer and `node_exporter` runtime are provisioned and verified.
- **Action Type:** Infrastructure / operational (no Stage 9 code change needed).
