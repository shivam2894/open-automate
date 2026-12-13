#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LOCAL_AGENT_DIR="$(cd "${SCRIPT_DIR}/../.." && pwd)"
REPO_ROOT="$(cd "${LOCAL_AGENT_DIR}/.." && pwd)"
DIST_DIR="${LOCAL_AGENT_DIR}/dist"
WORK_DIR="${LOCAL_AGENT_DIR}/target/packaging"

if [[ -z "${AGENT_VERSION:-}" && -f "${REPO_ROOT}/pom.xml" ]]; then
  AGENT_VERSION="$(sed -n 's|.*<local-agent.version>\([^<]*\)</local-agent.version>.*|\1|p' "${REPO_ROOT}/pom.xml" | head -n 1 | tr -d '[:space:]')"
fi
AGENT_VERSION="${AGENT_VERSION:-1.0.0}"
APP_NAME="OpenAutomate Local Agent"
ARCH="$(uname -m)"

"${SCRIPT_DIR}/../common/build-runtime.sh" "$@"

if [[ -z "${JAVA_HOME:-}" ]] && command -v /usr/libexec/java_home >/dev/null 2>&1; then
  JAVA_HOME="$(/usr/libexec/java_home -v 21)"
  export JAVA_HOME
fi

mkdir -p "${DIST_DIR}"
rm -rf "${WORK_DIR}/macos-app"
mkdir -p "${WORK_DIR}/macos-app"

COMMON_OPTS=(
  --name "${APP_NAME}"
  --app-version "${AGENT_VERSION}"
  --vendor "OpenAutomate"
  --description "OpenAutomate Personal Local Agent Runtime"
  --input "${WORK_DIR}/input"
  --main-jar "openautomate-local-agent.jar"
  --main-class "org.springframework.boot.loader.launch.JarLauncher"
  --runtime-image "${WORK_DIR}/runtime"
  --mac-package-identifier "com.openautomate.localagent"
  --mac-package-name "OpenAutomateLocalAgent"
)

SIGNING_OPTS=()
IS_SIGNED=false
if [[ -n "${APPLE_SIGNING_IDENTITY:-}" ]]; then
  echo "Signing macOS bundle with identity: ${APPLE_SIGNING_IDENTITY}"
  SIGNING_OPTS+=(--mac-sign --mac-signing-key-user-name "${APPLE_SIGNING_IDENTITY}" --mac-entitlements "${SCRIPT_DIR}/entitlements.plist")
  IS_SIGNED=true
else
  echo "INFO: APPLE_SIGNING_IDENTITY not set — building unsigned macOS development package."
fi

echo "Building macOS .app image..."
"${JAVA_HOME}/bin/jpackage" \
  --type app-image \
  "${COMMON_OPTS[@]}" \
  ${SIGNING_OPTS[@]+"${SIGNING_OPTS[@]}"} \
  --dest "${WORK_DIR}/macos-app"

echo "Building macOS .dmg installer..."
DMG_STAGING="${WORK_DIR}/macos-dmg-out"
rm -rf "${DMG_STAGING}"
mkdir -p "${DMG_STAGING}"

"${JAVA_HOME}/bin/jpackage" \
  --type dmg \
  "${COMMON_OPTS[@]}" \
  ${SIGNING_OPTS[@]+"${SIGNING_OPTS[@]}"} \
  --dest "${DMG_STAGING}"

BUILT_DMG="$(find "${DMG_STAGING}" -maxdepth 1 -name '*.dmg' | head -n 1)"
if [[ -z "${BUILT_DMG}" ]]; then
  echo "ERROR: jpackage did not produce a .dmg file" >&2
  exit 1
fi

TARGET_DMG="${DIST_DIR}/openautomate-local-agent-${AGENT_VERSION}-macos-${ARCH}.dmg"
mv -f "${BUILT_DMG}" "${TARGET_DMG}"

rm -f "${TARGET_DMG}.signed" "${TARGET_DMG}.signing_failed"
if [[ "${IS_SIGNED}" == true ]]; then
  if ! codesign --verify --deep --strict "${WORK_DIR}/macos-app/${APP_NAME}.app"; then
    touch "${TARGET_DMG}.signing_failed"
    echo "ERROR: codesign verification failed for ${APP_NAME}.app" >&2
    exit 1
  fi
  if [[ -n "${APPLE_NOTARY_PROFILE:-}" ]]; then
    echo "Submitting DMG for Apple notarization (profile=${APPLE_NOTARY_PROFILE})..."
    xcrun notarytool submit "${TARGET_DMG}" --keychain-profile "${APPLE_NOTARY_PROFILE}" --wait
    xcrun stapler staple "${TARGET_DMG}"
    spctl -a -vv -t install "${TARGET_DMG}" || true
  fi
  touch "${TARGET_DMG}.signed"
fi

"${SCRIPT_DIR}/../common/generate-manifest.sh" "${DIST_DIR}"

echo "macOS packaging complete:"
ls -lh "${TARGET_DMG}" "${TARGET_DMG}.sha256" "${DIST_DIR}/manifest.json"
