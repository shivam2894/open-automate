#!/usr/bin/env bash
set -euo pipefail

# Atomic draft-first GitHub Release publisher for OpenAutomate Local Agent.
# Creates a draft release, uploads all verified assets, verifies every expected
# asset is attached, and promotes the draft to published only on complete success.

DIST_DIR="${1:-dist-published}"
RELEASE_TAG="${RELEASE_TAG:-}"
AGENT_VERSION="${AGENT_VERSION:-}"
RELEASE_CHANNEL="${RELEASE_CHANNEL:-DEVELOPMENT}"

if [[ -z "${RELEASE_TAG}" || -z "${AGENT_VERSION}" ]]; then
  echo "ERROR: RELEASE_TAG and AGENT_VERSION are required." >&2
  exit 2
fi

if [[ ! -d "${DIST_DIR}" || ! -f "${DIST_DIR}/manifest.json" || ! -f "${DIST_DIR}/RELEASE-NOTES.md" ]]; then
  echo "ERROR: ${DIST_DIR} is missing manifest.json or RELEASE-NOTES.md." >&2
  exit 1
fi

ASSETS=()
shopt -s nullglob
for f in "${DIST_DIR}"/*.dmg "${DIST_DIR}"/*.msi "${DIST_DIR}"/*.deb \
         "${DIST_DIR}"/*.sha256 "${DIST_DIR}"/*.asc \
         "${DIST_DIR}/manifest.json" "${DIST_DIR}/RELEASE-NOTES.md"; do
  [[ -f "$f" ]] && ASSETS+=("$f")
done
shopt -u nullglob

if [[ "${#ASSETS[@]}" -lt 10 ]]; then
  echo "ERROR: Incomplete release asset set (${#ASSETS[@]} files) in ${DIST_DIR}." >&2
  exit 1
fi

# Scenario C: refuse duplicate publication if a release already exists.
if gh release view "${RELEASE_TAG}" >/dev/null 2>&1; then
  echo "ERROR: GitHub Release ${RELEASE_TAG} already exists; refusing duplicate publication. Delete the incomplete release manually before retrying." >&2
  exit 1
fi

PRERELEASE_FLAG=()
if [[ "${RELEASE_CHANNEL}" != "STABLE" ]]; then
  PRERELEASE_FLAG+=(--prerelease)
fi

echo "Creating draft GitHub Release ${RELEASE_TAG} (${RELEASE_CHANNEL})..."
gh release create "${RELEASE_TAG}" \
  --draft \
  --title "OpenAutomate Local Agent v${AGENT_VERSION} (${RELEASE_CHANNEL})" \
  --notes-file "${DIST_DIR}/RELEASE-NOTES.md" \
  "${PRERELEASE_FLAG[@]}"

# Scenario B: if asset upload fails, leave release as draft and fail closed.
echo "Uploading ${#ASSETS[@]} release assets to draft ${RELEASE_TAG}..."
if ! gh release upload "${RELEASE_TAG}" "${ASSETS[@]}"; then
  echo "ERROR: Asset upload failed for ${RELEASE_TAG}. Release remains in draft state for manual inspection/recovery." >&2
  exit 1
fi

# Verify all expected asset basenames are attached to the draft before publishing.
ATTACHED_ASSETS="$(gh release view "${RELEASE_TAG}" --json assets --jq '.assets[].name')"
for asset_path in "${ASSETS[@]}"; do
  asset_name="$(basename "${asset_path}")"
  if ! printf '%s\n' "${ATTACHED_ASSETS}" | grep -Fxq "${asset_name}"; then
    echo "ERROR: Expected asset '${asset_name}' is missing from draft release ${RELEASE_TAG}; refusing to publish." >&2
    exit 1
  fi
done

# Scenario A / D: publish draft only after all assets are verified attached.
echo "Publishing verified GitHub Release ${RELEASE_TAG}..."
if ! gh release edit "${RELEASE_TAG}" --draft=false "${PRERELEASE_FLAG[@]}"; then
  echo "ERROR: Failed to publish draft release ${RELEASE_TAG}; assets remain attached to draft for manual recovery." >&2
  exit 1
fi

echo "Published GitHub Release ${RELEASE_TAG} with ${#ASSETS[@]} verified assets."
