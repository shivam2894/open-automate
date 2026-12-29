#!/usr/bin/env bash
set -euo pipefail

PLIST_PATH="${HOME}/Library/LaunchAgents/com.openautomate.localagent.plist"
APP_PATH="/Applications/OpenAutomate Local Agent.app"
STATE_DIR="${HOME}/.openautomate-local-agent"

launchctl bootout "gui/$(id -u)/com.openautomate.localagent" >/dev/null 2>&1 || true
rm -f "${PLIST_PATH}"

if [[ -d "${APP_PATH}" ]]; then
  rm -rf "${APP_PATH}"
fi

if [[ "${1:-}" == "--purge-data" ]]; then
  rm -rf "${STATE_DIR}"
  echo "Uninstalled OpenAutomate Local Agent and purged ${STATE_DIR}."
else
  echo "Uninstalled OpenAutomate Local Agent. Preserved user state & pairing metadata at ${STATE_DIR} (and macOS Keychain credentials)."
fi
