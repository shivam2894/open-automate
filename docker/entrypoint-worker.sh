#!/usr/bin/env bash
set -euo pipefail

echo "==============================================================================="
echo "       ___                   _         _                        _         "
echo "      / _ \ _ __   ___ _ __ / \  _   _| |_ ___  _ __ ___   __ _| |_ ___   "
echo "     | | | | '_ \ / _ \ '_ // _ \| | | | __/ _ \| '_ \` _ \ / _\` | __/ _ \  "
echo "     | |_| | |_) |  __/ | // ___ \ |_| | || (_) | | | | | | (_| | ||  __/  "
echo "      \___/| .__/ \___|_| /_/   \_\__,_|\__\___/|_| |_| |_|\__,_|\__\___|  "
echo "           |_|       GRID WORKER DOCKER CONTAINER RUNTIME                  "
echo "==============================================================================="
echo "Worker Hostname: $(hostname)"
echo "Worker User:     $(id -u):$(id -g)"
echo "Worker ID:       ${OPENAUTOMATE_WORKER_ID:-auto-generated}"
echo "Control Plane:   ${OPENAUTOMATE_WORKER_CONTROL_PLANE_URL:-http://control-plane:8080}"
echo "Browser Filter:  ${FILTER_BROWSER:-all}"
echo "Max Concurrency: ${OPENAUTOMATE_WORKER_MAX_CONCURRENCY:-2}"
echo "==============================================================================="

BROWSERS_DIR="${PLAYWRIGHT_BROWSERS_PATH:-/ms-playwright}"

# Normalize browser filter to lowercase
FILTER=$(echo "${FILTER_BROWSER:-all}" | tr '[:upper:]' '[:lower:]')

case "${FILTER}" in
    chromium)
        echo "[Worker Init] Configuring worker exclusively for CHROMIUM engine..."
        ;;
    firefox)
        echo "[Worker Init] Configuring worker exclusively for FIREFOX engine..."
        ;;
    webkit)
        echo "[Worker Init] Configuring worker exclusively for WEBKIT engine..."
        ;;
    all|"")
        echo "[Worker Init] Configuring worker for ALL installed browser engines (Chromium, Firefox, WebKit)..."
        ;;
    *)
        echo "[Worker Init] Unrecognized FILTER_BROWSER='${FILTER_BROWSER}'. Retaining all installed browsers."
        ;;
esac

echo "[Worker Init] Playwright browser directories active in ${BROWSERS_DIR}:"
ls -d "${BROWSERS_DIR}"/* 2>/dev/null || echo "  (Warning: no browser directories found)"
echo "-------------------------------------------------------------------------------"

JAVA_MEM_OPTS="${JAVA_OPTS:--XX:+UseG1GC -XX:+UseStringDeduplication -XX:MaxRAMPercentage=70.0 -XX:+ExitOnOutOfMemoryError -Djava.io.tmpdir=/opt/openautomate/worker/tmp}"
echo "[Worker Init] Launching OpenAutomate Worker daemon (Java $(java -version 2>&1 | head -n 1))..."
exec java ${JAVA_MEM_OPTS} -jar /opt/openautomate/worker/openautomate-worker.jar "$@"
