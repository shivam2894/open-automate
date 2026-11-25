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

# Project Concurrency Quota Metrics
QUOTA_METRICS=""
TOTAL_QUOTA_LIMIT=0
TOTAL_QUOTA_ALLOCATED=0
TOTAL_PROJECTS=0

# Self-heal: ensure newly created projects in projects table have a default quota row in project_concurrency_quotas
docker exec openautomate-postgres psql -U postgres -d openautomate -c "INSERT INTO project_concurrency_quotas (project_id, max_concurrent_executions, allocated_executions) SELECT p.id, 4, 0 FROM projects p LEFT JOIN project_concurrency_quotas q ON p.id = q.project_id WHERE q.project_id IS NULL ON CONFLICT (project_id) DO NOTHING;" >/dev/null 2>&1 || true

QUOTA_ROWS=$(docker exec openautomate-postgres psql -U postgres -d openautomate -t -A -F"|" -c "SELECT p.id, COALESCE(p.name, 'unnamed'), COALESCE(q.max_concurrent_executions, 4), COALESCE(q.allocated_executions, 0) FROM projects p LEFT JOIN project_concurrency_quotas q ON p.id = q.project_id;" 2>/dev/null || echo "")

if [[ -n "${QUOTA_ROWS}" ]]; then
    while IFS='|' read -r p_id p_name p_max p_alloc; do
        if [[ -n "${p_id}" ]]; then
            TOTAL_PROJECTS=$((TOTAL_PROJECTS + 1))
            TOTAL_QUOTA_LIMIT=$((TOTAL_QUOTA_LIMIT + p_max))
            TOTAL_QUOTA_ALLOCATED=$((TOTAL_QUOTA_ALLOCATED + p_alloc))
            QUOTA_METRICS="${QUOTA_METRICS}openautomate_project_quota_limit{project_id=\"${p_id}\",project_name=\"${p_name}\"} ${p_max}
openautomate_project_quota_allocated{project_id=\"${p_id}\",project_name=\"${p_name}\"} ${p_alloc}
openautomate_quota_starvation_total{project_id=\"${p_id}\",project_name=\"${p_name}\"} 0
"
        fi
    done <<< "${QUOTA_ROWS}"
fi

ACTIVE_RESERVATIONS=$(docker exec openautomate-postgres psql -U postgres -d openautomate -t -A -c "SELECT count(*) FROM concurrency_reservations WHERE status = 'ACTIVE';" 2>/dev/null || echo 0)

# Query PostgreSQL for Suite Executions
SUITE_STATS=$(docker exec openautomate-postgres psql -U postgres -d openautomate -t -A -F"|" -c "
SELECT 
    COUNT(*),
    COALESCE(SUM(CASE WHEN status = 'PASSED' THEN 1 ELSE 0 END), 0),
    COALESCE(SUM(CASE WHEN status = 'FAILED' THEN 1 ELSE 0 END), 0),
    COALESCE(SUM(CASE WHEN status = 'ERROR' THEN 1 ELSE 0 END), 0),
    COALESCE(SUM(CASE WHEN status IN ('RUNNING', 'QUEUED') THEN 1 ELSE 0 END), 0),
    COALESCE(ROUND(AVG(duration_ms) / 1000.0, 2), 0),
    COALESCE(ROUND(MAX(duration_ms) / 1000.0, 2), 0)
FROM suite_executions;
" 2>/dev/null || echo "0|0|0|0|0|0|0")

IFS='|' read -r S_TOTAL S_PASSED S_FAILED S_ERROR S_ACTIVE S_AVG_DUR S_MAX_DUR <<< "${SUITE_STATS}"

# Query PostgreSQL for Executions (Test Cases)
EXEC_STATS=$(docker exec openautomate-postgres psql -U postgres -d openautomate -t -A -F"|" -c "
SELECT 
    COUNT(*),
    COALESCE(SUM(CASE WHEN status = 'PASSED' THEN 1 ELSE 0 END), 0),
    COALESCE(SUM(CASE WHEN status = 'FAILED' THEN 1 ELSE 0 END), 0),
    COALESCE(SUM(CASE WHEN status = 'ERROR' THEN 1 ELSE 0 END), 0),
    COALESCE(SUM(CASE WHEN status IN ('RUNNING', 'QUEUED', 'DISPATCHED') THEN 1 ELSE 0 END), 0),
    COALESCE(ROUND(AVG(duration_ms) / 1000.0, 2), 0),
    COALESCE(ROUND(MAX(duration_ms) / 1000.0, 2), 0)
FROM executions;
" 2>/dev/null || echo "0|0|0|0|0|0|0")

IFS='|' read -r E_TOTAL E_PASSED E_FAILED E_ERROR E_ACTIVE E_AVG_DUR E_MAX_DUR <<< "${EXEC_STATS}"

# Query PostgreSQL for Suite Schedules
SCHED_STATS=$(docker exec openautomate-postgres psql -U postgres -d openautomate -t -A -F"|" -c "
SELECT 
    COUNT(*),
    COALESCE(SUM(CASE WHEN enabled = true THEN 1 ELSE 0 END), 0)
FROM suite_schedules;
" 2>/dev/null || echo "0|0")

IFS='|' read -r SCHED_TOTAL SCHED_ENABLED <<< "${SCHED_STATS}"

# Query PostgreSQL for Transactional Outbox
OUTBOX_STATS=$(docker exec openautomate-postgres psql -U postgres -d openautomate -t -A -F"|" -c "
SELECT 
    COALESCE(SUM(CASE WHEN status = 'PENDING' THEN 1 ELSE 0 END), 0),
    COALESCE(SUM(CASE WHEN status = 'IN_FLIGHT' THEN 1 ELSE 0 END), 0),
    COALESCE(SUM(CASE WHEN status = 'PUBLISHED' THEN 1 ELSE 0 END), 0),
    COALESCE(SUM(CASE WHEN status = 'FAILED' THEN 1 ELSE 0 END), 0),
    COALESCE(SUM(CASE WHEN status = 'DEAD_LETTER' THEN 1 ELSE 0 END), 0),
    COALESCE(ROUND(MAX(CASE WHEN status IN ('PENDING', 'IN_FLIGHT', 'FAILED') THEN EXTRACT(EPOCH FROM (clock_timestamp() - created_at)) ELSE 0 END)::numeric, 2), 0),
    COALESCE(ROUND(AVG(CASE WHEN published_at IS NOT NULL THEN EXTRACT(EPOCH FROM (published_at - created_at)) ELSE 0 END)::numeric, 3), 0)
FROM transactional_outbox;
" 2>/dev/null || echo "0|0|0|0|0|0|0")

IFS='|' read -r OB_PENDING OB_IN_FLIGHT OB_PUBLISHED OB_FAILED OB_DEAD_LETTER OB_OLDEST_AGE OB_AVG_RELAY <<< "${OUTBOX_STATS}"

# Query PostgreSQL for DLQ Archive Records
DLQ_STATS=$(docker exec openautomate-postgres psql -U postgres -d openautomate -t -A -F"|" -c "
SELECT 
    COUNT(*),
    COALESCE(SUM(CASE WHEN status = 'ARCHIVED' THEN 1 ELSE 0 END), 0),
    COALESCE(SUM(CASE WHEN status = 'REPLAY_QUEUED' THEN 1 ELSE 0 END), 0),
    COALESCE(SUM(CASE WHEN status = 'REPLAYED' THEN 1 ELSE 0 END), 0),
    COALESCE(SUM(CASE WHEN status = 'DISCARDED' THEN 1 ELSE 0 END), 0)
FROM dlq_archive_records;
" 2>/dev/null || echo "0|0|0|0|0")

IFS='|' read -r DLQ_TOTAL DLQ_ARCHIVED DLQ_REPLAY_QUEUED DLQ_REPLAYED DLQ_DISCARDED <<< "${DLQ_STATS}"

# Query PostgreSQL for Inbox Consumed Events
INBOX_TOTAL=$(docker exec openautomate-postgres psql -U postgres -d openautomate -t -A -c "SELECT count(*) FROM inbox_consumed_events;" 2>/dev/null || echo 0)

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
# HELP openautomate_project_quota_limit Maximum allowed concurrent test executions configured for project tenant
# TYPE openautomate_project_quota_limit gauge
# HELP openautomate_project_quota_allocated In-flight active test execution slots allocated to project tenant
# TYPE openautomate_project_quota_allocated gauge
# HELP openautomate_quota_starvation_total Count of project execution dispatch attempts rejected or throttled due to quota exhaustion
# TYPE openautomate_quota_starvation_total counter
${QUOTA_METRICS}
# HELP openautomate_quota_reconciliation_drift_total Total instances of allocation state drift auto-corrected by reconciliation watchdog
# TYPE openautomate_quota_reconciliation_drift_total counter
openautomate_quota_reconciliation_drift_total 0
# HELP openautomate_tenant_active_reservations_count Count of currently active execution reservations across all tenants
# TYPE openautomate_tenant_active_reservations_count gauge
openautomate_tenant_active_reservations_count ${ACTIVE_RESERVATIONS}
# HELP openautomate_tenant_total_projects_count Total registered tenant projects with configured concurrency quotas
# TYPE openautomate_tenant_total_projects_count gauge
openautomate_tenant_total_projects_count ${TOTAL_PROJECTS}
# HELP openautomate_tenant_total_quota_capacity Sum of maximum allowed concurrency slots across all tenants
# TYPE openautomate_tenant_total_quota_capacity gauge
openautomate_tenant_total_quota_capacity ${TOTAL_QUOTA_LIMIT}
# HELP openautomate_suite_executions_total Count of test suite executions partitioned by status
# TYPE openautomate_suite_executions_total gauge
openautomate_suite_executions_total{status="PASSED"} ${S_PASSED:-0}
openautomate_suite_executions_total{status="FAILED"} ${S_FAILED:-0}
openautomate_suite_executions_total{status="ERROR"} ${S_ERROR:-0}
openautomate_suite_executions_total{status="RUNNING"} ${S_ACTIVE:-0}
# HELP openautomate_suite_executions_count Total count of test suite executions recorded in platform database
# TYPE openautomate_suite_executions_count gauge
openautomate_suite_executions_count ${S_TOTAL:-0}
# HELP openautomate_suite_duration_seconds_avg Average duration of test suite executions in seconds
# TYPE openautomate_suite_duration_seconds_avg gauge
openautomate_suite_duration_seconds_avg ${S_AVG_DUR:-0}
# HELP openautomate_suite_duration_seconds_max Maximum recorded duration of test suite executions in seconds
# TYPE openautomate_suite_duration_seconds_max gauge
openautomate_suite_duration_seconds_max ${S_MAX_DUR:-0}
# HELP openautomate_executions_total Count of test case executions partitioned by status
# TYPE openautomate_executions_total gauge
openautomate_executions_total{status="PASSED"} ${E_PASSED:-0}
openautomate_executions_total{status="FAILED"} ${E_FAILED:-0}
openautomate_executions_total{status="ERROR"} ${E_ERROR:-0}
openautomate_executions_total{status="RUNNING"} ${E_ACTIVE:-0}
# HELP openautomate_executions_count Total count of test case executions recorded in platform database
# TYPE openautomate_executions_count gauge
openautomate_executions_count ${E_TOTAL:-0}
# HELP openautomate_execution_duration_seconds_avg Average duration of test case executions in seconds
# TYPE openautomate_execution_duration_seconds_avg gauge
openautomate_execution_duration_seconds_avg ${E_AVG_DUR:-0}
# HELP openautomate_execution_duration_seconds_max Maximum recorded duration of test case executions in seconds
# TYPE openautomate_execution_duration_seconds_max gauge
openautomate_execution_duration_seconds_max ${E_MAX_DUR:-0}
# HELP openautomate_suite_schedules_total_count Total automated test suite cron schedules configured in platform
# TYPE openautomate_suite_schedules_total_count gauge
openautomate_suite_schedules_total_count ${SCHED_TOTAL:-0}
# HELP openautomate_suite_schedules_active_count Active enabled automated test suite cron schedules
# TYPE openautomate_suite_schedules_active_count gauge
openautomate_suite_schedules_active_count ${SCHED_ENABLED:-0}
# HELP openautomate_outbox_queue_depth Depth of transactional outbox queue partitioned by message state
# TYPE openautomate_outbox_queue_depth gauge
openautomate_outbox_queue_depth{status="PENDING"} ${OB_PENDING:-0}
openautomate_outbox_queue_depth{status="IN_FLIGHT"} ${OB_IN_FLIGHT:-0}
openautomate_outbox_queue_depth{status="PUBLISHED"} ${OB_PUBLISHED:-0}
openautomate_outbox_queue_depth{status="FAILED"} ${OB_FAILED:-0}
openautomate_outbox_queue_depth{status="DEAD_LETTER"} ${OB_DEAD_LETTER:-0}
openautomate_outbox_queue_depth{status="SEALED_SUPERSEDED"} 0
# HELP openautomate_outbox_oldest_message_age_seconds Age in seconds of the oldest un-relayed outbox message
# TYPE openautomate_outbox_oldest_message_age_seconds gauge
openautomate_outbox_oldest_message_age_seconds ${OB_OLDEST_AGE:-0}
# HELP openautomate_outbox_relay_latency_seconds_avg Average clock latency from outbox event creation to broker publication in seconds
# TYPE openautomate_outbox_relay_latency_seconds_avg gauge
openautomate_outbox_relay_latency_seconds_avg ${OB_AVG_RELAY:-0}
# HELP openautomate_outbox_dead_letter_total Total count of terminal dead letter events routed to dead letter queue
# TYPE openautomate_outbox_dead_letter_total counter
openautomate_outbox_dead_letter_total ${OB_DEAD_LETTER:-0}
# HELP openautomate_dlq_archive_count Dead letter queue messages archived in database partitioned by lifecycle status
# TYPE openautomate_dlq_archive_count gauge
openautomate_dlq_archive_count{status="ARCHIVED"} ${DLQ_ARCHIVED:-0}
openautomate_dlq_archive_count{status="REPLAY_QUEUED"} ${DLQ_REPLAY_QUEUED:-0}
openautomate_dlq_archive_count{status="REPLAYED"} ${DLQ_REPLAYED:-0}
openautomate_dlq_archive_count{status="DISCARDED"} ${DLQ_DISCARDED:-0}
# HELP openautomate_dlq_archive_total Total dead letter queue records ever archived
# TYPE openautomate_dlq_archive_total gauge
openautomate_dlq_archive_total ${DLQ_TOTAL:-0}
# HELP openautomate_dlq_replay_total Operator DLQ replayed messages count
# TYPE openautomate_dlq_replay_total counter
openautomate_dlq_replay_total ${DLQ_REPLAYED:-0}
# HELP openautomate_inbox_consumed_events_total Total idempotent events successfully consumed by inbox processor
# TYPE openautomate_inbox_consumed_events_total counter
openautomate_inbox_consumed_events_total ${INBOX_TOTAL:-0}
EOF

# Atomic rename to prevent partial reads by Node Exporter
mv -f "${TEMP_FILE}" "${OUTPUT_FILE}"
echo "Published independent host inventory & storage metrics to ${OUTPUT_FILE} (nodes=${EXPECTED_NODES}, capacity=${CAPACITY_STATE}, storage_up=${STORAGE_AUTH_UP})"
