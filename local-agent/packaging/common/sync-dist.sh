#!/usr/bin/env bash
set -euo pipefail

# Atomically synchronizes a verified 4-platform Local Agent release bundle
# into the backend's openautomate.local-agent.dist-dir without exposing partial uploads.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
VERIFY_SCRIPT="${SCRIPT_DIR}/verify-release.sh"
REQUIRED_TARGETS="${REQUIRED_TARGETS:-linux/x86_64,windows/x86_64,macos/x86_64,macos/arm64}"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --require-targets=*)
      REQUIRED_TARGETS="${1#--require-targets=}"
      shift
      ;;
    --require-targets)
      REQUIRED_TARGETS="${2:-}"
      shift 2
      ;;
    -*)
      echo "ERROR: Unknown option: $1" >&2
      exit 2
      ;;
    *)
      break
      ;;
  esac
done

SOURCE_DIR="${1:-}"
TARGET_DIR="${2:-}"
if [[ -z "${SOURCE_DIR}" || -z "${TARGET_DIR}" ]]; then
  echo "Usage: sync-dist.sh [--require-targets=...] <source_dist_dir> <target_dist_dir>" >&2
  exit 2
fi

if [[ ! -d "${SOURCE_DIR}" ]]; then
  echo "ERROR: Source distribution directory not found: ${SOURCE_DIR}" >&2
  exit 1
fi

# 1. Fail closed before touching target if source bundle is incomplete or invalid.
"${VERIFY_SCRIPT}" --require-targets="${REQUIRED_TARGETS}" --require-release-notes "${SOURCE_DIR}"

TARGET_ABS_PARENT="$(cd "$(dirname "${TARGET_DIR}")" 2>/dev/null && pwd || (mkdir -p "$(dirname "${TARGET_DIR}")" && cd "$(dirname "${TARGET_DIR}")" && pwd))"
TARGET_NAME="$(basename "${TARGET_DIR}")"
TARGET_PATH="${TARGET_ABS_PARENT}/${TARGET_NAME}"
STAGING_DIR="${TARGET_ABS_PARENT}/.${TARGET_NAME}.staging.$$"
BACKUP_DIR="${TARGET_ABS_PARENT}/.${TARGET_NAME}.backup.$$"

cleanup() {
  rm -rf "${STAGING_DIR}" "${BACKUP_DIR}"
}
trap cleanup EXIT

mkdir -p "${STAGING_DIR}"

# 2. Copy only verified release artifacts and metadata into staging.
shopt -s nullglob
for f in "${SOURCE_DIR}"/*.dmg "${SOURCE_DIR}"/*.msi "${SOURCE_DIR}"/*.deb \
         "${SOURCE_DIR}"/*.sha256 "${SOURCE_DIR}"/*.asc "${SOURCE_DIR}"/*.signed \
         "${SOURCE_DIR}/manifest.json" "${SOURCE_DIR}/RELEASE-NOTES.md"; do
  [[ -f "$f" ]] && cp "$f" "${STAGING_DIR}/"
done
shopt -u nullglob

# 3. Re-verify inside staging to guarantee zero copy corruption before swap.
"${VERIFY_SCRIPT}" --require-targets="${REQUIRED_TARGETS}" --require-release-notes "${STAGING_DIR}"

# 4. Atomic swap (restore backup on failure).
if [[ -e "${TARGET_PATH}" ]]; then
  mv "${TARGET_PATH}" "${BACKUP_DIR}"
fi
if ! mv "${STAGING_DIR}" "${TARGET_PATH}"; then
  if [[ -e "${BACKUP_DIR}" ]]; then
    mv "${BACKUP_DIR}" "${TARGET_PATH}" || true
  fi
  echo "ERROR: Atomic swap to ${TARGET_PATH} failed; previous dist-dir preserved." >&2
  exit 1
fi

rm -rf "${BACKUP_DIR}"
trap - EXIT
echo "Synchronized verified Local Agent release bundle to ${TARGET_PATH}"
