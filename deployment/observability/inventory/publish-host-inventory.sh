#!/usr/bin/env bash
# ==============================================================================
# OpenAutomate Phase 07: Independent Host Inventory Publisher
# Sourced from /etc/openautomate/inventory.json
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
EOF

# Atomic rename to prevent partial reads by Node Exporter
mv -f "${TEMP_FILE}" "${OUTPUT_FILE}"
echo "Published independent host inventory to ${OUTPUT_FILE} (nodes=${EXPECTED_NODES}, mode=${TOPOLOGY_MODE}, capacity=${CAPACITY_STATE}, desired=${DESIRED_WORKERS})"

