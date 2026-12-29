#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
TEMPLATE="${SCRIPT_DIR}/openautomate-local-agent.service.template"
STATE_DIR="${HOME}/.openautomate-local-agent"
AGENT_BIN="${1:-/opt/openautomate-local-agent/bin/openautomate-local-agent}"

if [[ ! -x "${AGENT_BIN}" ]]; then
  echo "ERROR: Agent binary not found or not executable at: ${AGENT_BIN}" >&2
  exit 1
fi

mkdir -p "${STATE_DIR}/logs"

if command -v systemctl >/dev/null 2>&1 && systemctl --user status >/dev/null 2>&1; then
  UNIT_DIR="${HOME}/.config/systemd/user"
  mkdir -p "${UNIT_DIR}"
  sed -e "s|__AGENT_BIN__|${AGENT_BIN}|g" \
      -e "s|__STATE_DIR__|${STATE_DIR}|g" \
      "${TEMPLATE}" > "${UNIT_DIR}/openautomate-local-agent.service"
  systemctl --user daemon-reload
  systemctl --user enable --now openautomate-local-agent.service
  echo "Installed and started systemd user service: ${UNIT_DIR}/openautomate-local-agent.service"
else
  echo "systemd --user is not available in this session; starting in background via nohup."
  nohup "${AGENT_BIN}" start >> "${STATE_DIR}/logs/agent.out.log" 2>> "${STATE_DIR}/logs/agent.err.log" &
  echo "Started Local Agent in background (PID=$!)."
fi
