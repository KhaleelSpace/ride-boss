#!/usr/bin/env bash
set -euo pipefail

BASE_REF="${1:-}"
bash scripts/validate-release-version.sh

if [[ -z "$BASE_REF" || "$BASE_REF" =~ ^0+$ ]]; then
  echo "Missing previous main commit; refusing to publish a customer update without a version comparison." >&2
  exit 1
fi

PREVIOUS_CONTENT="$(git show "${BASE_REF}:release-version.properties")"
PREVIOUS_VERSION_CODE="$(printf '%s\n' "$PREVIOUS_CONTENT" | sed -n 's/^VERSION_CODE=//p' | head -n 1)"
CURRENT_VERSION_CODE="$(sed -n 's/^VERSION_CODE=//p' release-version.properties | head -n 1)"

if [[ ! "$PREVIOUS_VERSION_CODE" =~ ^[0-9]{9}$ ]]; then
  echo "Previous release version code is missing or invalid." >&2
  exit 1
fi

if (( 10#$CURRENT_VERSION_CODE <= 10#$PREVIOUS_VERSION_CODE )); then
  echo "Customer update versionCode must increase: previous=$PREVIOUS_VERSION_CODE current=$CURRENT_VERSION_CODE" >&2
  exit 1
fi

echo "Customer update versionCode increased: $PREVIOUS_VERSION_CODE -> $CURRENT_VERSION_CODE."
