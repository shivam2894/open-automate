#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LOCAL_AGENT_DIR="$(cd "${SCRIPT_DIR}/../.." && pwd)"
REPO_ROOT="$(cd "${LOCAL_AGENT_DIR}/.." && pwd)"

if [[ -z "${JAVA_HOME:-}" ]] && command -v /usr/libexec/java_home >/dev/null 2>&1; then
  JAVA_HOME="$(/usr/libexec/java_home -v 21)"
  export JAVA_HOME
fi

if [[ -z "${JAVA_HOME:-}" || ! -x "${JAVA_HOME}/bin/jlink" ]]; then
  echo "ERROR: JDK 21+ with jlink is required. Set JAVA_HOME to a JDK 21 installation." >&2
  exit 1
fi

JAR_PATH="${LOCAL_AGENT_DIR}/target/openautomate-local-agent.jar"
if [[ "${1:-}" == "--build" || ! -f "${JAR_PATH}" ]]; then
  echo "Building openautomate-local-agent.jar..."
  (cd "${REPO_ROOT}" && mvn -pl local-agent -am package -DskipTests)
fi

if [[ ! -f "${JAR_PATH}" ]]; then
  echo "ERROR: Expected JAR not found at ${JAR_PATH}" >&2
  exit 1
fi

PACKAGING_WORK_DIR="${LOCAL_AGENT_DIR}/target/packaging"
INPUT_DIR="${PACKAGING_WORK_DIR}/input"
RUNTIME_DIR="${PACKAGING_WORK_DIR}/runtime"

rm -rf "${INPUT_DIR}" "${RUNTIME_DIR}"
mkdir -p "${INPUT_DIR}"
cp "${JAR_PATH}" "${INPUT_DIR}/openautomate-local-agent.jar"

GUI_DIR="${REPO_ROOT}/local-agent-gui"
if [[ -d "${GUI_DIR}" && -f "${GUI_DIR}/package.json" ]]; then
  if [[ ! -d "${GUI_DIR}/dist" || ! -d "${GUI_DIR}/dist-electron" ]]; then
    if command -v npm >/dev/null 2>&1 && [[ -d "${GUI_DIR}/node_modules" ]]; then
      echo "Building local-agent-gui assets..."
      (cd "${GUI_DIR}" && npm run build)
    fi
  fi
  if [[ -d "${GUI_DIR}/dist" && -d "${GUI_DIR}/dist-electron" ]]; then
    mkdir -p "${INPUT_DIR}/gui"
    cp -R "${GUI_DIR}/dist" "${INPUT_DIR}/gui/dist"
    cp -R "${GUI_DIR}/dist-electron" "${INPUT_DIR}/gui/dist-electron"
    cp "${GUI_DIR}/package.json" "${INPUT_DIR}/gui/package.json"
    echo "Bundled local-agent-gui assets into ${INPUT_DIR}/gui"
  fi
fi

# Modules verified via jdeps against openautomate-local-agent.jar + jdk.crypto.ec for HTTPS TLS + jdk.zipfs
JLINK_MODULES="java.base,java.compiler,java.desktop,java.instrument,java.management,java.naming,java.net.http,java.prefs,java.scripting,java.sql,jdk.jfr,jdk.unsupported,jdk.crypto.ec,jdk.zipfs"

echo "Creating custom JDK 21 runtime image with jlink..."
"${JAVA_HOME}/bin/jlink" \
  --add-modules "${JLINK_MODULES}" \
  --strip-debug \
  --no-man-pages \
  --no-header-files \
  --compress=zip-6 \
  --output "${RUNTIME_DIR}"

echo "Custom runtime created at: ${RUNTIME_DIR}"
du -sh "${RUNTIME_DIR}"
