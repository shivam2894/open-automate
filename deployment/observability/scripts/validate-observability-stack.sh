#!/usr/bin/env bash
# ==============================================================================
# OpenAutomate Phase 07: Observability Stack Readiness Validator
# deployment/observability/scripts/validate-observability-stack.sh
# ==============================================================================

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
COMPOSE_FILE="${SCRIPT_DIR}/../docker-compose.observability.yml"

echo "=========================================================="
echo " OpenAutomate Phase 07 Observability Stack Validator"
echo "=========================================================="

echo "[1/4] Checking configuration files..."
test -f "${COMPOSE_FILE}" || { echo "ERROR: docker-compose.observability.yml missing!"; exit 1; }
test -f "${SCRIPT_DIR}/../prometheus/prometheus.yml" || { echo "ERROR: prometheus.yml missing!"; exit 1; }
test -f "${SCRIPT_DIR}/../prometheus/recording_rules.yml" || { echo "ERROR: recording_rules.yml missing!"; exit 1; }
test -f "${SCRIPT_DIR}/../prometheus/alert_rules.yml" || { echo "ERROR: alert_rules.yml missing!"; exit 1; }
test -f "${SCRIPT_DIR}/../alloy/config.alloy" || { echo "ERROR: config.alloy missing!"; exit 1; }
test -f "${SCRIPT_DIR}/../loki/loki-config.yml" || { echo "ERROR: loki-config.yml missing!"; exit 1; }
test -f "${SCRIPT_DIR}/../tempo/tempo-config.yml" || { echo "ERROR: tempo-config.yml missing!"; exit 1; }
test -f "${SCRIPT_DIR}/../alertmanager/alertmanager.yml" || { echo "ERROR: alertmanager.yml missing!"; exit 1; }
echo " OK: All core configuration manifests verified."

echo "[2/4] Verifying Grafana dashboards..."
DASHBOARD_COUNT=$(ls -1 "${SCRIPT_DIR}/../grafana/dashboards/"*.json 2>/dev/null | wc -l | tr -d ' ')
if [ "${DASHBOARD_COUNT}" -eq 14 ]; then
    echo " OK: All 14 standardized production dashboards present."
else
    echo " ERROR: Expected 14 dashboards, found ${DASHBOARD_COUNT}!"
    exit 1
fi

echo "[3/4] Verifying host loopback and port security..."
# Ensure that ports 4317/4318 are bound to 127.0.0.1 in docker-compose.observability.yml
grep -q "127.0.0.1:4317:4317" "${COMPOSE_FILE}" || { echo "ERROR: 4317 must be bound to 127.0.0.1!"; exit 1; }
grep -q "127.0.0.1:4318:4318" "${COMPOSE_FILE}" || { echo "ERROR: 4318 must be bound to 127.0.0.1!"; exit 1; }
# Ensure telemetry-net is marked internal
grep -q "internal: true" "${COMPOSE_FILE}" || { echo "ERROR: telemetry-net must be internal!"; exit 1; }
echo " OK: Loopback binding and internal network security constraints verified."

echo "[4/4] Validating host inventory script..."
test -x "${SCRIPT_DIR}/../inventory/publish-host-inventory.sh" || {
    chmod +x "${SCRIPT_DIR}/../inventory/publish-host-inventory.sh"
}
echo " OK: Host inventory generator script is executable."

echo "=========================================================="
echo " Phase 07 Observability Stack Validation Passed!"
echo "=========================================================="

