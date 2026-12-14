#!/usr/bin/env bash
set -euo pipefail

# Optional remote SSH synchronization of a verified Local Agent release bundle
# to a backend server's openautomate.local-agent.dist-dir.

DIST_DIR="${1:-dist-published}"
SYNC_HOST="${SYNC_HOST:-}"
SYNC_USER="${SYNC_USER:-}"
SYNC_KEY="${SYNC_KEY:-}"
SYNC_PATH="${SYNC_PATH:-}"
RUN_ID="${RUN_ID:-${GITHUB_RUN_ID:-$$}}"
SSH_KEY_DIR="${RUNNER_TEMP:-/tmp}"

if [[ -z "${SYNC_HOST}" ]]; then
  echo "INFO: LOCAL_AGENT_DIST_SYNC_SSH_HOST not configured; skipping optional remote dist-dir sync."
  exit 0
fi

if [[ -z "${SYNC_USER}" || -z "${SYNC_KEY}" || -z "${SYNC_PATH}" ]]; then
  echo "ERROR: Incomplete backend dist-dir sync secrets (SYNC_USER, SYNC_KEY, and SYNC_PATH are required when SYNC_HOST is set)." >&2
  exit 1
fi

if [[ ! -d "${DIST_DIR}" ]]; then
  echo "ERROR: Distribution bundle directory not found: ${DIST_DIR}" >&2
  exit 1
fi

KEY_FILE="${SSH_KEY_DIR}/dist-sync-key.$$"
printf '%s\n' "${SYNC_KEY}" > "${KEY_FILE}"
chmod 600 "${KEY_FILE}"
trap 'rm -f "${KEY_FILE}"' EXIT

STAGE_REMOTE="${SYNC_PATH}.staging.${RUN_ID}"
BACKUP_REMOTE="${SYNC_PATH}.backup.${RUN_ID}"

ssh -i "${KEY_FILE}" -o StrictHostKeyChecking=accept-new "${SYNC_USER}@${SYNC_HOST}" "mkdir -p '${STAGE_REMOTE}'"
scp -i "${KEY_FILE}" -o StrictHostKeyChecking=accept-new "${DIST_DIR}"/* "${SYNC_USER}@${SYNC_HOST}:${STAGE_REMOTE}/"
ssh -i "${KEY_FILE}" -o StrictHostKeyChecking=accept-new "${SYNC_USER}@${SYNC_HOST}" "
  set -e
  rm -rf '${BACKUP_REMOTE}'
  if [ -e '${SYNC_PATH}' ]; then mv '${SYNC_PATH}' '${BACKUP_REMOTE}'; fi
  if ! mv '${STAGE_REMOTE}' '${SYNC_PATH}'; then
    [ -e '${BACKUP_REMOTE}' ] && mv '${BACKUP_REMOTE}' '${SYNC_PATH}' || true
    exit 1
  fi
  rm -rf '${BACKUP_REMOTE}'
"

echo "Synchronized verified Local Agent bundle to remote ${SYNC_PATH}."
