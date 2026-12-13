#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LOCAL_AGENT_DIR="$(cd "${SCRIPT_DIR}/../.." && pwd)"
DIST_DIR="${LOCAL_AGENT_DIR}/dist"
WORK_DIR="${LOCAL_AGENT_DIR}/target/packaging"

AGENT_VERSION="${AGENT_VERSION:-1.0.0}"
PKG_TYPE="${LINUX_PACKAGE_TYPE:-deb}"
ARCH="$(uname -m)"

"${SCRIPT_DIR}/../common/build-runtime.sh" "$@"

if [[ -z "${JAVA_HOME:-}" || ! -x "${JAVA_HOME}/bin/jpackage" ]]; then
  echo "ERROR: JAVA_HOME must point to JDK 21+ with jpackage." >&2
  exit 1
fi

mkdir -p "${DIST_DIR}"
PKG_STAGING="${WORK_DIR}/linux-pkg-out"
rm -rf "${PKG_STAGING}"
mkdir -p "${PKG_STAGING}"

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
  --linux-shortcut \
  --linux-menu-group "Development" \
  --dest "${PKG_STAGING}"

BUILT_PKG="$(find "${PKG_STAGING}" -maxdepth 1 -type f | head -n 1)"
if [[ -z "${BUILT_PKG}" ]]; then
  echo "ERROR: jpackage did not produce a Linux package" >&2
  exit 1
fi

TARGET_PKG="${DIST_DIR}/openautomate-local-agent-${AGENT_VERSION}-linux-${ARCH}.${PKG_TYPE}"
mv -f "${BUILT_PKG}" "${TARGET_PKG}"
rm -f "${TARGET_PKG}.signed"

"${SCRIPT_DIR}/../common/generate-manifest.sh" "${DIST_DIR}"
echo "Linux package ready at: ${TARGET_PKG}"
