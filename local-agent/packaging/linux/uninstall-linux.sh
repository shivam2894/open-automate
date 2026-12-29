#!/usr/bin/env bash
set -euo pipefail

STATE_DIR="${HOME}/.openautomate-local-agent"
UNIT_PATH="${HOME}/.config/systemd/user/openautomate-local-agent.service"

if command -v systemctl >/dev/null 2>&1; then
  systemctl --user disable --now openautomate-local-agent.service >/dev/null 2>&1 || true
fi
rm -f "${UNIT_PATH}"

if [[ "${1:-}" == "--purge-data" ]]; then
  rm -rf "${STATE_DIR}"
  echo "Stopped user service and purged ${STATE_DIR}."
else
  echo "Stopped user service. Preserved user state and pairing metadata at ${STATE_DIR}."
fi
