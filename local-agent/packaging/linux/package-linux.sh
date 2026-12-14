#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LOCAL_AGENT_DIR="$(cd "${SCRIPT_DIR}/../.." && pwd)"
REPO_ROOT="$(cd "${LOCAL_AGENT_DIR}/.." && pwd)"
DIST_DIR="${LOCAL_AGENT_DIR}/dist"
WORK_DIR="${LOCAL_AGENT_DIR}/target/packaging"

AGENT_VERSION="${AGENT_VERSION:-1.0.0}"
PROTOCOL_VERSION="${PROTOCOL_VERSION:-1.0}"
RELEASE_CHANNEL="${RELEASE_CHANNEL:-DEVELOPMENT}"
REQUIRE_SIGNING="${REQUIRE_SIGNING:-false}"
if [[ "${RELEASE_CHANNEL}" == "STABLE" ]]; then
  REQUIRE_SIGNING="true"
elif [[ "${RELEASE_CHANNEL}" == "RELEASE_CANDIDATE" && "${ALLOW_UNSIGNED_RC:-false}" != "true" ]]; then
  REQUIRE_SIGNING="true"
fi
PKG_TYPE="${LINUX_PACKAGE_TYPE:-deb}"
ARCH="$(uname -m)"

"${SCRIPT_DIR}/../common/build-runtime.sh" "$@"

if [[ -z "${JAVA_HOME:-}" || ! -x "${JAVA_HOME}/bin/jpackage" ]]; then
  echo "ERROR: JAVA_HOME must point to JDK 21+ with jpackage." >&2
  exit 1
fi

mkdir -p "${DIST_DIR}"
PKG_STAGING="${WORK_DIR}/linux-pkg-out"
rm -rf "${PKG_STAGING}" "${WORK_DIR}/linux-app"
mkdir -p "${PKG_STAGING}" "${WORK_DIR}/linux-app"

ICON_OPTS=()
if [[ -f "${REPO_ROOT}/local-agent-gui/build/icon.png" ]]; then
  ICON_OPTS+=(--icon "${REPO_ROOT}/local-agent-gui/build/icon.png")
fi

"${JAVA_HOME}/bin/jpackage" \
  --type app-image \
  --name "openautomate-local-agent" \
  --app-version "${AGENT_VERSION}" \
  --vendor "OpenAutomate" \
  --description "OpenAutomate Personal Local Agent Runtime" \
  --input "${WORK_DIR}/input" \
  --main-jar "openautomate-local-agent.jar" \
  --main-class "org.springframework.boot.loader.launch.JarLauncher" \
  --runtime-image "${WORK_DIR}/runtime" \
  ${ICON_OPTS[@]+"${ICON_OPTS[@]}"} \
  --dest "${WORK_DIR}/linux-app"

TARGET_PKG="${DIST_DIR}/openautomate-local-agent-${AGENT_VERSION}-linux-${ARCH}.${PKG_TYPE}"
GUI_DIR="${REPO_ROOT}/local-agent-gui"
if [[ "${USE_ELECTRON_BUILDER:-true}" == "true" && "${PKG_TYPE}" == "deb" && -d "${GUI_DIR}/node_modules/electron-builder" ]]; then
  echo "Packaging native Electron + Java Linux .deb via electron-builder..."
  rm -rf "${GUI_DIR}/release"
  (cd "${GUI_DIR}" && npm run pack:linux)
  BUILT_PKG="$(find "${GUI_DIR}/release" -maxdepth 1 -name '*.deb' | head -n 1)"
  if [[ -z "${BUILT_PKG}" ]]; then
    echo "ERROR: electron-builder did not produce a .deb package" >&2
    exit 1
  fi
  mv -f "${BUILT_PKG}" "${TARGET_PKG}"
else
  "${JAVA_HOME}/bin/jpackage" \
    --type "${PKG_TYPE}" \
    --name "openautomate-local-agent" \
    --app-version "${AGENT_VERSION}" \
    --vendor "OpenAutomate" \
    --description "OpenAutomate Personal Local Agent Runtime" \
    --input "${WORK_DIR}/input" \
    --main-jar "openautomate-local-agent.jar" \
    --main-class "org.springframework.boot.loader.launch.JarLauncher" \
    --runtime-image "${WORK_DIR}/runtime" \
    ${ICON_OPTS[@]+"${ICON_OPTS[@]}"} \
    --dest "${PKG_STAGING}"

  BUILT_PKG="$(find "${PKG_STAGING}" -maxdepth 1 -type f | head -n 1)"
  if [[ -z "${BUILT_PKG}" ]]; then
    echo "ERROR: jpackage did not produce a Linux package" >&2
    exit 1
  fi
  mv -f "${BUILT_PKG}" "${TARGET_PKG}"
fi
rm -f "${TARGET_PKG}.signed" "${TARGET_PKG}.signing_failed" "${TARGET_PKG}.asc"

if [[ -n "${LINUX_GPG_PRIVATE_KEY:-}" ]]; then
  if [[ -z "${LINUX_GPG_KEY_FINGERPRINT:-}" ]]; then
    touch "${TARGET_PKG}.signing_failed"
    echo "ERROR: LINUX_GPG_KEY_FINGERPRINT is required when LINUX_GPG_PRIVATE_KEY is set." >&2
    exit 1
  fi
  if ! command -v gpg >/dev/null 2>&1; then
    touch "${TARGET_PKG}.signing_failed"
    echo "ERROR: gpg is required to sign Linux packages." >&2
    exit 1
  fi

  TEMP_GNUPGHOME="$(mktemp -d)"
  chmod 700 "${TEMP_GNUPGHOME}"
  cleanup_gpg() {
    rm -rf "${TEMP_GNUPGHOME}"
  }
  trap cleanup_gpg EXIT

  mark_linux_signing_failed() {
    touch "${TARGET_PKG}.signing_failed"
    rm -f "${TARGET_PKG}.signed" "${TARGET_PKG}.asc"
  }
  trap 'mark_linux_signing_failed; cleanup_gpg' ERR

  EXPECTED_FP="$(printf '%s' "${LINUX_GPG_KEY_FINGERPRINT}" | tr -d '[:space:]' | tr '[:lower:]' '[:upper:]')"
  printf '%s' "${LINUX_GPG_PRIVATE_KEY}" | gpg --homedir "${TEMP_GNUPGHOME}" --batch --import >/dev/null 2>&1

  ACTUAL_FPS="$(gpg --homedir "${TEMP_GNUPGHOME}" --with-colons --fingerprint --list-secret-keys | awk -F: '/^fpr:/ {print toupper($10)}')"
  if ! printf '%s\n' "${ACTUAL_FPS}" | grep -qx "${EXPECTED_FP}"; then
    echo "ERROR: Imported GPG secret key fingerprint does not match expected LINUX_GPG_KEY_FINGERPRINT (${EXPECTED_FP})." >&2
    exit 1
  fi

  echo "Signing Linux package with GPG key ${EXPECTED_FP}..."
  printf '%s' "${LINUX_GPG_PASSPHRASE:-}" | gpg --homedir "${TEMP_GNUPGHOME}" --batch --yes \
    --armor --detach-sign --digest-algo SHA256 \
    --pinentry-mode loopback --passphrase-fd 0 \
    --local-user "${EXPECTED_FP}" \
    --output "${TARGET_PKG}.asc" "${TARGET_PKG}"

  gpg --homedir "${TEMP_GNUPGHOME}" --batch --verify "${TARGET_PKG}.asc" "${TARGET_PKG}"
  trap - ERR
  cleanup_gpg
  trap - EXIT
  touch "${TARGET_PKG}.signed"
else
  if [[ "${REQUIRE_SIGNING}" == "true" ]]; then
    echo "ERROR: GPG signing is mandatory for RELEASE_CHANNEL=${RELEASE_CHANNEL}, but LINUX_GPG_PRIVATE_KEY is not set." >&2
    exit 1
  fi
  echo "INFO: LINUX_GPG_PRIVATE_KEY not set — building unsigned Linux development package."
fi

"${SCRIPT_DIR}/../common/generate-manifest.sh" "${DIST_DIR}"
echo "Linux package ready at: ${TARGET_PKG}"
