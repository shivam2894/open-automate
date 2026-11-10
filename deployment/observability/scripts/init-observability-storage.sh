#!/usr/bin/env bash
# ==============================================================================
# OpenAutomate Phase 07: Observability Storage Initializer
# deployment/observability/scripts/init-observability-storage.sh
# Target: AlmaLinux 10 Single-VM dedicated NVMe mount (/data/open-automate)
# ==============================================================================

set -euo pipefail

BASE_OBS_DIR="${1:-/data/open-automate/observability}"
NODE_TEXTFILE_DIR="/var/lib/node_exporter/textfile_collector"

echo "==> Initializing OpenAutomate Observability directories at: ${BASE_OBS_DIR}"

mkdir -p "${BASE_OBS_DIR}/prometheus"
mkdir -p "${BASE_OBS_DIR}/alertmanager"
mkdir -p "${BASE_OBS_DIR}/alloy"
mkdir -p "${BASE_OBS_DIR}/loki"
mkdir -p "${BASE_OBS_DIR}/tempo"
mkdir -p "${BASE_OBS_DIR}/grafana"
mkdir -p "${NODE_TEXTFILE_DIR}"

echo "==> Applying container UID ownership permissions..."
# Prometheus & Alertmanager (nobody:nogroup -> 65534:65534)
chown -R 65534:65534 "${BASE_OBS_DIR}/prometheus" || true
chown -R 65534:65534 "${BASE_OBS_DIR}/alertmanager" || true

# Grafana (grafana -> 472:472)
chown -R 472:472 "${BASE_OBS_DIR}/grafana" || true

# Loki & Tempo (10001:10001)
chown -R 10001:10001 "${BASE_OBS_DIR}/loki" || true
chown -R 10001:10001 "${BASE_OBS_DIR}/tempo" || true

# Node exporter textfile collector directory permissions
chmod 755 "${NODE_TEXTFILE_DIR}" || true

echo "==> Observability storage paths successfully initialized."

