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

RELEASE_CHANNEL="${RELEASE_CHANNEL:-DEVELOPMENT}"
REQUIRE_SIGNING="${REQUIRE_SIGNING:-false}"
if [[ "${RELEASE_CHANNEL}" == "STABLE" ]]; then
  REQUIRE_SIGNING="true"
elif [[ "${RELEASE_CHANNEL}" == "RELEASE_CANDIDATE" && "${ALLOW_UNSIGNED_RC:-false}" != "true" ]]; then
  REQUIRE_SIGNING="true"
fi

SIGNING_OPTS=()
IS_SIGNED=false
if [[ -n "${APPLE_SIGNING_IDENTITY:-}" ]]; then
  if [[ -z "${APPLE_NOTARY_PROFILE:-}" ]]; then
    echo "ERROR: APPLE_NOTARY_PROFILE is required whenever APPLE_SIGNING_IDENTITY is set (un-notarized DMGs cannot be marked signed)." >&2
    exit 1
  fi
  echo "Signing macOS bundle with identity: ${APPLE_SIGNING_IDENTITY}"
  SIGNING_OPTS+=(--mac-sign --mac-signing-key-user-name "${APPLE_SIGNING_IDENTITY}" --mac-entitlements "${SCRIPT_DIR}/entitlements.plist")
  if [[ -n "${APPLE_KEYCHAIN_PATH:-}" ]]; then
    SIGNING_OPTS+=(--mac-signing-keychain "${APPLE_KEYCHAIN_PATH}")
  fi
  IS_SIGNED=true
else
  if [[ "${REQUIRE_SIGNING}" == "true" ]]; then
    echo "ERROR: Signing is mandatory for RELEASE_CHANNEL=${RELEASE_CHANNEL}, but APPLE_SIGNING_IDENTITY is not set." >&2
    exit 1
  fi
  echo "INFO: APPLE_SIGNING_IDENTITY not set — building unsigned macOS development package."
fi

ICON_OPTS=()
if [[ -f "${REPO_ROOT}/local-agent-gui/build/icon.icns" ]]; then
  ICON_OPTS+=(--icon "${REPO_ROOT}/local-agent-gui/build/icon.icns")
fi

echo "Building macOS .app daemon image..."
"${JAVA_HOME}/bin/jpackage" \
  --type app-image \
  "${COMMON_OPTS[@]}" \
  ${ICON_OPTS[@]+"${ICON_OPTS[@]}"} \
  ${SIGNING_OPTS[@]+"${SIGNING_OPTS[@]}"} \
  --dest "${WORK_DIR}/macos-app"

if [[ "${IS_SIGNED}" == true ]]; then
  APP_BUNDLE="${WORK_DIR}/macos-app/${APP_NAME}.app"
  if ! codesign --verify --deep --strict --verbose=2 "${APP_BUNDLE}"; then
    echo "ERROR: codesign --verify failed for ${APP_BUNDLE}" >&2
    exit 1
  fi
  codesign -dv --verbose=2 "${APP_BUNDLE}" 2>&1 | grep -E "Authority=|TeamIdentifier=|Identifier=|Runtime" || true
fi

echo "Building macOS .dmg installer..."
TARGET_DMG="${DIST_DIR}/openautomate-local-agent-${AGENT_VERSION}-macos-${ARCH}.dmg"
GUI_DIR="${REPO_ROOT}/local-agent-gui"

if [[ "${USE_ELECTRON_BUILDER:-true}" == "true" && -d "${GUI_DIR}/node_modules/electron-builder" ]]; then
  echo "Packaging native Electron + Java macOS .dmg via electron-builder..."
  rm -rf "${GUI_DIR}/release"
  (cd "${GUI_DIR}" && npm run pack:mac)
  BUILT_DMG="$(find "${GUI_DIR}/release" -maxdepth 1 -name '*.dmg' | head -n 1)"
  if [[ -z "${BUILT_DMG}" ]]; then
    echo "ERROR: electron-builder did not produce a .dmg file" >&2
    exit 1
  fi
  mv -f "${BUILT_DMG}" "${TARGET_DMG}"
else
  DMG_STAGING="${WORK_DIR}/macos-dmg-out"
  rm -rf "${DMG_STAGING}"
  mkdir -p "${DMG_STAGING}"

  "${JAVA_HOME}/bin/jpackage" \
    --type dmg \
    "${COMMON_OPTS[@]}" \
    ${ICON_OPTS[@]+"${ICON_OPTS[@]}"} \
    ${SIGNING_OPTS[@]+"${SIGNING_OPTS[@]}"} \
    --dest "${DMG_STAGING}"

  BUILT_DMG="$(find "${DMG_STAGING}" -maxdepth 1 -name '*.dmg' | head -n 1)"
  if [[ -z "${BUILT_DMG}" ]]; then
    echo "ERROR: jpackage did not produce a .dmg file" >&2
    exit 1
  fi
  mv -f "${BUILT_DMG}" "${TARGET_DMG}"
fi

rm -f "${TARGET_DMG}.signed" "${TARGET_DMG}.signing_failed"
if [[ "${IS_SIGNED}" == true ]]; then
  mark_signing_failed() {
    touch "${TARGET_DMG}.signing_failed"
    rm -f "${TARGET_DMG}.signed"
  }
  trap mark_signing_failed ERR

  echo "Signing DMG container..."
  CODESIGN_KEYCHAIN_ARGS=()
  if [[ -n "${APPLE_KEYCHAIN_PATH:-}" ]]; then
    CODESIGN_KEYCHAIN_ARGS+=(--keychain "${APPLE_KEYCHAIN_PATH}")
  fi
  codesign --force --timestamp ${CODESIGN_KEYCHAIN_ARGS[@]+"${CODESIGN_KEYCHAIN_ARGS[@]}"} --sign "${APPLE_SIGNING_IDENTITY}" "${TARGET_DMG}"
  codesign --verify --strict --verbose=2 "${TARGET_DMG}"

  echo "Submitting DMG for Apple notarization (profile=${APPLE_NOTARY_PROFILE})..."
  NOTARY_KEYCHAIN_ARGS=()
  if [[ -n "${APPLE_KEYCHAIN_PATH:-}" ]]; then
    NOTARY_KEYCHAIN_ARGS+=(--keychain "${APPLE_KEYCHAIN_PATH}")
  fi
  NOTARY_JSON="$(xcrun notarytool submit "${TARGET_DMG}" --keychain-profile "${APPLE_NOTARY_PROFILE}" ${NOTARY_KEYCHAIN_ARGS[@]+"${NOTARY_KEYCHAIN_ARGS[@]}"} --wait --output-format json)"
  echo "${NOTARY_JSON}"
  NOTARY_STATUS="$(python3 -c 'import json,sys; d=json.load(sys.stdin); print(d.get("status",""))' <<<"${NOTARY_JSON}")"
  NOTARY_ID="$(python3 -c 'import json,sys; d=json.load(sys.stdin); print(d.get("id",""))' <<<"${NOTARY_JSON}")"
  if [[ "${NOTARY_STATUS}" != "Accepted" ]]; then
    echo "ERROR: Apple notarization failed (status=${NOTARY_STATUS}, id=${NOTARY_ID})" >&2
    if [[ -n "${NOTARY_ID}" ]]; then
      xcrun notarytool log "${NOTARY_ID}" --keychain-profile "${APPLE_NOTARY_PROFILE}" ${NOTARY_KEYCHAIN_ARGS[@]+"${NOTARY_KEYCHAIN_ARGS[@]}"} >&2 || true
    fi
    exit 1
  fi

  echo "Stapling and validating notarization ticket..."
  xcrun stapler staple "${TARGET_DMG}"
  xcrun stapler validate "${TARGET_DMG}"

  echo "Verifying Gatekeeper acceptance..."
  spctl -a -vv -t install "${TARGET_DMG}"
  spctl -a -vv -t exec "${WORK_DIR}/macos-app/${APP_NAME}.app"

  trap - ERR
  touch "${TARGET_DMG}.signed"
fi

"${SCRIPT_DIR}/../common/generate-manifest.sh" "${DIST_DIR}"

echo "macOS packaging complete:"
ls -lh "${TARGET_DMG}" "${TARGET_DMG}.sha256" "${DIST_DIR}/manifest.json"
