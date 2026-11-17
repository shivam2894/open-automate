#!/usr/bin/env bash
# ==============================================================================
# OpenAutomate Phase 07: Independent Host Inventory & Storage Publisher
# Sourced from /etc/openautomate/inventory.json & /data/open-automate/artifacts
# Atomically generates /var/lib/node_exporter/textfile_collector/inventory.prom
# ==============================================================================
set -euo pipefail

INVENTORY_FILE="${OPENAUTOMATE_INVENTORY_JSON:-/etc/openautomate/inventory.json}"
TEXTFILE_DIR="${NODE_EXPORTER_TEXTFILE_DIR:-/var/lib/node_exporter/textfile_collector}"
OUTPUT_FILE="${TEXTFILE_DIR}/inventory.prom"
TEMP_FILE="${TEXTFILE_DIR}/inventory.prom.tmp.$$"

mkdir -p "${TEXTFILE_DIR}"

if [[ ! -f "${INVENTORY_FILE}" ]]; then
    echo "ERROR: Authoritative host inventory file not found: ${INVENTORY_FILE}" >&2
    exit 1
fi

# Parse JSON values using python3 / jq or standard grep/sed fallback
EXPECTED_NODES=$(grep -o '"controlplane_expected_nodes"[[:space:]]*:[[:space:]]*[0-9]*' "${INVENTORY_FILE}" | cut -d: -f2 | tr -d ' ' || echo 1)
TOPOLOGY_MODE=$(grep -o '"topology_mode"[[:space:]]*:[[:space:]]*"[^"]*"' "${INVENTORY_FILE}" | cut -d'"' -f4 || echo "standalone")
CAPACITY_STATE=$(grep -o '"worker_grid_capacity_state"[[:space:]]*:[[:space:]]*[0-9]*' "${INVENTORY_FILE}" | cut -d: -f2 | tr -d ' ' || echo 0)
DESIRED_WORKERS=$(grep -o '"worker_grid_desired_workers"[[:space:]]*:[[:space:]]*[0-9]*' "${INVENTORY_FILE}" | cut -d: -f2 | tr -d ' ' || echo 0)
LAST_REFRESH_EPOCH=$(date +%s)

# Artifact Storage Authority Metrics
ARTIFACTS_DIR="${OPENAUTOMATE_ARTIFACTS_DIR:-/data/open-automate/artifacts}"
if [[ -d "${ARTIFACTS_DIR}" ]]; then
    STORAGE_AUTH_UP=1
    ARTIFACT_DISK_BYTES=$(du -s -B1 "${ARTIFACTS_DIR}" 2>/dev/null | awk '{print $1}' || echo 0)
    ACTIVE_LEASES=$(find "${ARTIFACTS_DIR}/staging" -type f 2>/dev/null | wc -l || echo 0)
    EXECUTIONS_COUNT=$(find "${ARTIFACTS_DIR}/executions" -type f 2>/dev/null | wc -l || echo 0)
    TOMBSTONES_COUNT=$(find "${ARTIFACTS_DIR}/tombstone" -type f 2>/dev/null | wc -l || echo 0)
    DLQ_COUNT=$(find "${ARTIFACTS_DIR}/dlq" -type f 2>/dev/null | wc -l || echo 0)
else
    STORAGE_AUTH_UP=0
    ARTIFACT_DISK_BYTES=0
    ACTIVE_LEASES=0
    EXECUTIONS_COUNT=0
    TOMBSTONES_COUNT=0
    DLQ_COUNT=0
fi

# Worker Container cgroup v2 Memory Metrics
WORKER_METRICS=""
for w_idx in 1 2 3; do
    W_NAME="openautomate-worker-${w_idx}"
    W_NODE="worker-node-0${w_idx}"
    CID=$(docker inspect --format '{{.Id}}' "${W_NAME}" 2>/dev/null || echo "")
    if [[ -n "${CID}" ]] && [[ -f "/sys/fs/cgroup/system.slice/docker-${CID}.scope/memory.current" ]]; then
        W_MEM=$(cat "/sys/fs/cgroup/system.slice/docker-${CID}.scope/memory.current" 2>/dev/null || echo 0)
        W_MAX=$(cat "/sys/fs/cgroup/system.slice/docker-${CID}.scope/memory.max" 2>/dev/null || echo 3221225472)
        if [[ "${W_MAX}" == "max" ]] || [[ -z "${W_MAX}" ]]; then
            W_MAX=3221225472
        fi
        WORKER_METRICS="${WORKER_METRICS}openautomate_worker_container_memory_bytes{worker=\"${W_NODE}\",container=\"${W_NAME}\"} ${W_MEM}
openautomate_worker_container_memory_limit_bytes{worker=\"${W_NODE}\",container=\"${W_NAME}\"} ${W_MAX}
"
    fi
done

# Format Prometheus metrics
cat <<EOF > "${TEMP_FILE}"
# HELP openautomate_inventory_controlplane_expected_nodes Authoritative count of expected Control Plane instances configured for deployment topology
# TYPE openautomate_inventory_controlplane_expected_nodes gauge
openautomate_inventory_controlplane_expected_nodes{topology_mode="${TOPOLOGY_MODE:-standalone}"} ${EXPECTED_NODES:-1}
# HELP openautomate_inventory_worker_grid_capacity_state Authoritative worker grid lifecycle state (0=UNPROVISIONED, 1=ACTIVE, 2=DRAINING, 3=DECOMMISSIONED)
# TYPE openautomate_inventory_worker_grid_capacity_state gauge
openautomate_inventory_worker_grid_capacity_state ${CAPACITY_STATE:-0}
# HELP openautomate_inventory_worker_grid_desired_workers Authoritative target desired worker capacity
# TYPE openautomate_inventory_worker_grid_desired_workers gauge
openautomate_inventory_worker_grid_desired_workers ${DESIRED_WORKERS:-0}
# HELP openautomate_inventory_last_refresh_seconds Monotonic seconds elapsed since independent host inventory publisher refreshed
# TYPE openautomate_inventory_last_refresh_seconds gauge
openautomate_inventory_last_refresh_seconds 0
# HELP openautomate_inventory_last_refresh_epoch Unix epoch timestamp of last successful inventory publication
# TYPE openautomate_inventory_last_refresh_epoch gauge
openautomate_inventory_last_refresh_epoch ${LAST_REFRESH_EPOCH}
# HELP openautomate_storage_authority_up Liveness status of Dedicated Artifact Storage Authority filesystem (1=healthy, 0=unresponsive)
# TYPE openautomate_storage_authority_up gauge
openautomate_storage_authority_up ${STORAGE_AUTH_UP}
# HELP openautomate_artifact_storage_disk_used_bytes Total disk space consumed by persistent test execution artifacts in bytes
# TYPE openautomate_artifact_storage_disk_used_bytes gauge
openautomate_artifact_storage_disk_used_bytes ${ARTIFACT_DISK_BYTES}
# HELP openautomate_artifact_upload_lease_active_count Count of active in-flight staging upload leases
# TYPE openautomate_artifact_upload_lease_active_count gauge
openautomate_artifact_upload_lease_active_count ${ACTIVE_LEASES}
# HELP openautomate_artifact_executions_count Published execution artifacts stored on authoritative storage
# TYPE openautomate_artifact_executions_count gauge
openautomate_artifact_executions_count ${EXECUTIONS_COUNT}
# HELP openautomate_artifact_tombstones_count Tombstoned artifacts pending orphan reconciliation purge
# TYPE openautomate_artifact_tombstones_count gauge
openautomate_artifact_tombstones_count ${TOMBSTONES_COUNT}
# HELP openautomate_artifact_dlq_count Dead letter queue artifacts rejected during ingestion
# TYPE openautomate_artifact_dlq_count gauge
openautomate_artifact_dlq_count ${DLQ_COUNT}
# HELP openautomate_worker_container_memory_bytes Working set memory used by worker container in bytes
# TYPE openautomate_worker_container_memory_bytes gauge
# HELP openautomate_worker_container_memory_limit_bytes Memory limit allocated to worker container in bytes
# TYPE openautomate_worker_container_memory_limit_bytes gauge
${WORKER_METRICS}
EOF

# Atomic rename to prevent partial reads by Node Exporter
mv -f "${TEMP_FILE}" "${OUTPUT_FILE}"
echo "Published independent host inventory & storage metrics to ${OUTPUT_FILE} (nodes=${EXPECTED_NODES}, capacity=${CAPACITY_STATE}, storage_up=${STORAGE_AUTH_UP})"
