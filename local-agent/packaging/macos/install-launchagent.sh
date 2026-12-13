#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
TEMPLATE="${SCRIPT_DIR}/com.openautomate.localagent.plist.template"
PLIST_DIR="${HOME}/Library/LaunchAgents"
PLIST_PATH="${PLIST_DIR}/com.openautomate.localagent.plist"
STATE_DIR="${HOME}/.openautomate-local-agent"
DEFAULT_BIN="/Applications/OpenAutomate Local Agent.app/Contents/MacOS/OpenAutomate Local Agent"
AGENT_BIN="${1:-${DEFAULT_BIN}}"

if [[ ! -x "${AGENT_BIN}" ]]; then
  echo "ERROR: Agent binary not found or not executable at: ${AGENT_BIN}" >&2
  exit 1
fi

mkdir -p "${PLIST_DIR}" "${STATE_DIR}/logs"

sed -e "s|__AGENT_BIN__|${AGENT_BIN}|g" \
    -e "s|__STATE_DIR__|${STATE_DIR}|g" \
    "${TEMPLATE}" > "${PLIST_PATH}"

launchctl bootout "gui/$(id -u)/com.openautomate.localagent" >/dev/null 2>&1 || true
launchctl bootstrap "gui/$(id -u)" "${PLIST_PATH}"
echo "Installed and started LaunchAgent: ${PLIST_PATH}"
