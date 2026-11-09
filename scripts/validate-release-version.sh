#!/usr/bin/env bash
set -euo pipefail

VERSION_FILE="release-version.properties"
if [[ ! -f "$VERSION_FILE" ]]; then
  echo "Missing $VERSION_FILE" >&2
  exit 1
fi

read_property() {
  local key="$1"
  sed -n "s/^\${key}=//p" "$VERSION_FILE" | head -n 1
}

VERSION_CODE="$(read_property VERSION_CODE)"
VERSION_NAME="$(read_property VERSION_NAME)"
RELEASE_DATE="$(read_property RELEASE_DATE)"

if [[ ! "$VERSION_CODE" =~ ^[0-9]{9}$ ]]; then
  echo "VERSION_CODE must be 9 digits: YYMMDDNNN (example: 261110001)." >&2
  exit 1
fi
if [[ ! "$VERSION_NAME" =~ ^20[0-9]{2}\.[0-9]{2}\.[0-9]{2}$ ]]; then
  echo "VERSION_NAME must use YYYY.MM.DD (example: 2026.11.10)." >&2
  exit 1
fi
if [[ ! "$RELEASE_DATE" =~ ^20[0-9]{2}-[0-9]{2}-[0-9]{2}$ ]]; then
  echo "RELEASE_DATE must use YYYY-MM-DD." >&2
  exit 1
fi

NORMALIZED_DATE="$(date -u -d "$RELEASE_DATE" +%Y-%m-%d)"
if [[ "$NORMALIZED_DATE" != "$RELEASE_DATE" ]]; then
  echo "RELEASE_DATE is not a valid calendar date." >&2
  exit 1
fi

EXPECTED_NAME="${RELEASE_DATE//-/\.}"
EXPECTED_PREFIX="$(date -u -d "$RELEASE_DATE" +%y%m%d)"
ACTUAL_PREFIX="${VERSION_CODE:0:6}"
SEQUENCE="${VERSION_CODE:6:3}"

if [[ "$VERSION_NAME" != "$EXPECTED_NAME" ]]; then
  echo "VERSION_NAME must match RELEASE_DATE ($EXPECTED_NAME)." >&2
  exit 1
fi
if [[ "$ACTUAL_PREFIX" != "$EXPECTED_PREFIX" ]]; then
  echo "VERSION_CODE date prefix must match RELEASE_DATE (YYMMDD)." >&2
  exit 1
fi
if (( 10#$SEQUENCE < 1 || 10#$SEQUENCE > 999 )); then
  echo "The daily release sequence must be between 001 and 999." >&2
  exit 1
fi
if (( VERSION_CODE > 2100000000 )); then
  echo "VERSION_CODE exceeds Android's supported maximum of 2100000000." >&2
  exit 1
fi

echo "Ride Boss version metadata is valid: $VERSION_NAME ($VERSION_CODE)."
