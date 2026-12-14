#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LOCAL_AGENT_DIR="$(cd "${SCRIPT_DIR}/../.." && pwd)"
REPO_ROOT="$(cd "${LOCAL_AGENT_DIR}/.." && pwd)"
DIST_DIR="${1:-${LOCAL_AGENT_DIR}/dist}"

read_pom_prop() {
  local prop="$1"
  local default_val="$2"
  if [[ -f "${REPO_ROOT}/pom.xml" ]]; then
    local val
    val="$(sed -n "s|.*<${prop}>\([^<]*\)</${prop}>.*|\1|p" "${REPO_ROOT}/pom.xml" | head -n 1 | tr -d '[:space:]')"
    if [[ -n "$val" ]]; then
      printf '%s' "$val"
      return
    fi
  fi
  printf '%s' "$default_val"
}

AGENT_VERSION="${AGENT_VERSION:-$(read_pom_prop 'local-agent.version' '1.0.0')}"
PROTOCOL_VERSION="${PROTOCOL_VERSION:-$(read_pom_prop 'local-agent.protocol-version' '1.0')}"
RELEASE_CHANNEL="${RELEASE_CHANNEL:-DEVELOPMENT}"
MIN_SERVER_VERSION="${MIN_SERVER_VERSION:-0.1.0}"
SUPPORTED_BROWSERS_JSON="${SUPPORTED_BROWSERS_JSON:-[\"CHROMIUM\", \"FIREFOX\", \"WEBKIT\"]}"

mkdir -p "${DIST_DIR}"

# Copy release notes into dist if present in packaging
if [[ -f "${LOCAL_AGENT_DIR}/packaging/RELEASE-NOTES.md" && ! -f "${DIST_DIR}/RELEASE-NOTES.md" ]]; then
  cp "${LOCAL_AGENT_DIR}/packaging/RELEASE-NOTES.md" "${DIST_DIR}/RELEASE-NOTES.md"
fi

sha256_file() {
  local file="$1"
  if command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "$file" | awk '{print $1}'
  else
    sha256sum "$file" | awk '{print $1}'
  fi
}

file_size() {
  local file="$1"
  if stat -f%z "$file" >/dev/null 2>&1; then
    stat -f%z "$file"
  else
    stat -c%s "$file"
  fi
}

ARTIFACTS_JSON=""
FIRST=true

shopt -s nullglob
for f in "${DIST_DIR}"/*.dmg "${DIST_DIR}"/*.msi "${DIST_DIR}"/*.exe "${DIST_DIR}"/*.deb "${DIST_DIR}"/*.rpm "${DIST_DIR}"/*.tar.gz "${DIST_DIR}"/*.zip; do
  fname="$(basename "$f")"
  [[ "$fname" == *.sha256 ]] && continue

  hash="$(sha256_file "$f")"
  printf "%s  %s\n" "$hash" "$fname" > "${f}.sha256"
  size="$(file_size "$f")"

  os="unknown"
  arch="x86_64"
  pkg_type="${fname##*.}"
  [[ "$fname" == *.tar.gz ]] && pkg_type="tar.gz"

  lower_name="$(printf '%s' "$fname" | tr '[:upper:]' '[:lower:]')"
  if [[ "$lower_name" == *macos* || "$pkg_type" == "dmg" ]]; then
    os="macos"
  elif [[ "$lower_name" == *windows* || "$pkg_type" == "msi" || "$pkg_type" == "exe" ]]; then
    os="windows"
  elif [[ "$lower_name" == *linux* || "$pkg_type" == "deb" || "$pkg_type" == "rpm" ]]; then
    os="linux"
  fi

  if [[ "$lower_name" == *arm64* || "$lower_name" == *aarch64* ]]; then
    arch="arm64"
  elif [[ "$lower_name" == *x86_64* || "$lower_name" == *amd64* || "$lower_name" == *x64* ]]; then
    arch="x86_64"
  fi

  signed="false"
  signature_verified="false"
  signing_status="UNSIGNED_DEV_BUILD"
  if [[ -f "${f}.signing_failed" ]]; then
    signing_status="SIGNING_FAILED"
  elif [[ -f "${f}.signed" ]]; then
    signed="true"
    signature_verified="true"
    signing_status="SIGNED_RELEASE"
  fi

  signature_file_json=""
  if [[ -f "${f}.asc" ]]; then
    signature_file_json="\"signatureFile\": \"${fname}.asc\","
  fi

  entry=$(cat <<EOF
    {
      "filename": "${fname}",
      "os": "${os}",
      "arch": "${arch}",
      "packageType": "${pkg_type}",
      "sizeBytes": ${size},
      "sha256": "${hash}",
      ${signature_file_json}
      "signed": ${signed},
      "signatureVerified": ${signature_verified},
      "signingStatus": "${signing_status}",
      "supportedBrowsers": ${SUPPORTED_BROWSERS_JSON}
    }
EOF
)
  if [[ "$FIRST" == true ]]; then
    ARTIFACTS_JSON="${entry}"
    FIRST=false
  else
    ARTIFACTS_JSON="${ARTIFACTS_JSON},"$'\n'"${entry}"
  fi
done
shopt -u nullglob

HAS_RELEASE_NOTES=false
if [[ -f "${DIST_DIR}/RELEASE-NOTES.md" ]]; then
  HAS_RELEASE_NOTES=true
fi

GENERATED_AT="$(date -u +"%Y-%m-%dT%H:%M:%SZ")"
MANIFEST_PATH="${DIST_DIR}/manifest.json"
cat > "${MANIFEST_PATH}" <<EOF
{
  "productName": "OpenAutomate Local Agent",
  "agentVersion": "${AGENT_VERSION}",
  "protocolVersion": "${PROTOCOL_VERSION}",
  "releaseChannel": "${RELEASE_CHANNEL}",
  "minServerVersion": "${MIN_SERVER_VERSION}",
  "supportedBrowsers": ${SUPPORTED_BROWSERS_JSON},
  "releaseNotesAvailable": ${HAS_RELEASE_NOTES},
  "generatedAt": "${GENERATED_AT}",
  "artifacts": [
${ARTIFACTS_JSON}
  ]
}
EOF

echo "Generated release manifest at ${MANIFEST_PATH} (version=${AGENT_VERSION}, channel=${RELEASE_CHANNEL})"
