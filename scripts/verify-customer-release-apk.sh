#!/usr/bin/env bash
set -euo pipefail

APK_PATH="${1:-}"
if [[ -z "$APK_PATH" || ! -f "$APK_PATH" ]]; then
  printf 'Usage: bash scripts/verify-customer-release-apk.sh <release-apk-path>\n' >&2
  exit 1
fi

case "$APK_PATH" in
  app/build/outputs/apk/release/app-release.apk|*/app/build/outputs/apk/release/app-release.apk)
    ;;
  *)
    printf 'ERROR: Expected the Gradle Release output app/build/outputs/apk/release/app-release.apk; received %s\n' "$APK_PATH" >&2
    exit 1
    ;;
esac

VERSION_FILE="release-version.properties"
if [[ ! -f "$VERSION_FILE" ]]; then
  printf 'ERROR: %s not found; run this script from the repository root.\n' "$VERSION_FILE" >&2
  exit 1
fi

read_property() {
  local key="$1"
  local value
  value="$(awk -F= -v wanted="$key" '$1 == wanted { count++; value = substr($0, index($0, "=") + 1) } END { if (count == 1) printf "%s", value; else exit 1 }' "$VERSION_FILE")" || {
    printf 'ERROR: Missing or duplicate %s in %s.\n' "$key" "$VERSION_FILE" >&2
    return 1
  }
  printf '%s' "$value"
}

EXPECTED_VERSION_CODE="$(read_property VERSION_CODE)"
EXPECTED_VERSION_NAME="$(read_property VERSION_NAME)"
LAST_DISTRIBUTED_VERSION_CODE="$(read_property LAST_DISTRIBUTED_VERSION_CODE)"

if [[ ! "$EXPECTED_VERSION_CODE" =~ ^[0-9]{9}$ || ! "$LAST_DISTRIBUTED_VERSION_CODE" =~ ^[0-9]{9}$ ]]; then
  printf 'ERROR: Version codes in %s must be nine digits.\n' "$VERSION_FILE" >&2
  exit 1
fi
if (( 10#$EXPECTED_VERSION_CODE <= 10#$LAST_DISTRIBUTED_VERSION_CODE )); then
  printf 'ERROR: Candidate version code is not higher than the distributed high-water mark.\n' >&2
  exit 1
fi

SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [[ -z "$SDK_ROOT" || ! -d "$SDK_ROOT/build-tools" ]]; then
  printf 'ERROR: ANDROID_SDK_ROOT or ANDROID_HOME does not identify an Android SDK with build-tools.\n' >&2
  exit 1
fi

BUILD_TOOLS_VERSION="$(find "$SDK_ROOT/build-tools" -mindepth 1 -maxdepth 1 -type d -printf '%f\n' | sort -V | tail -n 1)"
if [[ -z "$BUILD_TOOLS_VERSION" ]]; then
  printf 'ERROR: No Android build-tools installation was found.\n' >&2
  exit 1
fi
APKSIGNER="$SDK_ROOT/build-tools/$BUILD_TOOLS_VERSION/apksigner"
AAPT="$SDK_ROOT/build-tools/$BUILD_TOOLS_VERSION/aapt"
if [[ ! -x "$APKSIGNER" || ! -x "$AAPT" ]]; then
  printf 'ERROR: apksigner or aapt is missing from Android build-tools %s.\n' "$BUILD_TOOLS_VERSION" >&2
  exit 1
fi

SIGNATURE_REPORT="$("$APKSIGNER" verify --verbose --print-certs "$APK_PATH")" || {
  printf 'ERROR: APK signature verification failed.\n' >&2
  exit 1
}
printf '%s\n' "$SIGNATURE_REPORT"

if ! printf '%s\n' "$SIGNATURE_REPORT" | grep -Fq 'Verifies'; then
  printf 'ERROR: apksigner did not confirm a valid APK signature.\n' >&2
  exit 1
fi
if ! printf '%s\n' "$SIGNATURE_REPORT" | grep -Fq 'Verified using v2 scheme (APK Signature Scheme v2): true'; then
  printf 'ERROR: APK Signature Scheme v2 was not verified.\n' >&2
  exit 1
fi
if ! printf '%s\n' "$SIGNATURE_REPORT" | grep -Fq 'Number of signers: 1'; then
  printf 'ERROR: Expected exactly one APK signer.\n' >&2
  exit 1
fi

# Android build-tools releases emit either the legacy "Signer #1" label or
# a scheme-qualified label such as "V2 Signer". Accept both while retaining
# a strict single-certificate match against the pinned authorized fingerprint.
ACTUAL_CERTIFICATE="$(
  printf '%s\n' "$SIGNATURE_REPORT" |
    sed -nE \
      -e 's/^Signer #[0-9]+ certificate SHA-256 digest: //p' \
      -e 's/^V[0-9]+ Signer: certificate SHA-256 digest: //p' |
    awk '{ gsub(/:/, "", $0); gsub(/[[:space:]]/, "", $0); print toupper($0) }' |
    sort -u
)"
EXPECTED_CERTIFICATE="60753A250C7E500819D5A04A2D1B62D5A432CD79151AE47567DE940C40EEDBB0"
if [[ "$ACTUAL_CERTIFICATE" != "$EXPECTED_CERTIFICATE" ]]; then
  printf 'ERROR: APK signer does not match the authorized original Ride Boss Release certificate.\n' >&2
  exit 1
fi

BADGING="$("$AAPT" dump badging "$APK_PATH")" || {
  printf 'ERROR: Could not read APK package metadata.\n' >&2
  exit 1
}
PACKAGE_NAME="$(printf '%s\n' "$BADGING" | sed -n "s/^package: name='\([^']*\)'.*/\1/p" | head -n 1)"
ACTUAL_VERSION_CODE="$(printf '%s\n' "$BADGING" | sed -n "s/^package:.*versionCode='\([^']*\)'.*/\1/p" | head -n 1)"
ACTUAL_VERSION_NAME="$(printf '%s\n' "$BADGING" | sed -n "s/^package:.*versionName='\([^']*\)'.*/\1/p" | head -n 1)"
MIN_SDK="$(printf '%s\n' "$BADGING" | sed -n "s/^sdkVersion:'\([^']*\)'.*/\1/p" | head -n 1)"
TARGET_SDK="$(printf '%s\n' "$BADGING" | sed -n "s/^targetSdkVersion:'\([^']*\)'.*/\1/p" | head -n 1)"

if [[ "$PACKAGE_NAME" != "com.aistudio.rideboss.rkpvw" ]]; then
  printf 'ERROR: Unexpected application ID: %s\n' "$PACKAGE_NAME" >&2
  exit 1
fi
if [[ "$ACTUAL_VERSION_CODE" != "$EXPECTED_VERSION_CODE" || "$ACTUAL_VERSION_NAME" != "$EXPECTED_VERSION_NAME" ]]; then
  printf 'ERROR: APK version metadata does not match release-version.properties.\n' >&2
  exit 1
fi
if [[ "$MIN_SDK" != "24" || "$TARGET_SDK" != "36" ]]; then
  printf 'ERROR: Expected minSdk 24 and targetSdk 36; found %s and %s.\n' "$MIN_SDK" "$TARGET_SDK" >&2
  exit 1
fi

MANIFEST_DUMP="$("$AAPT" dump xmltree "$APK_PATH" AndroidManifest.xml)" || {
  printf 'ERROR: Could not inspect the APK AndroidManifest.xml.\n' >&2
  exit 1
}
DEBUGGABLE_LINE="$(printf '%s\n' "$MANIFEST_DUMP" | grep -E 'android:debuggable' || true)"
if [[ -n "$DEBUGGABLE_LINE" ]]; then
  if printf '%s\n' "$DEBUGGABLE_LINE" | grep -Eqi 'true|0xffffffff|0x00000001|0x1([^[:xdigit:]]|$)'; then
    printf 'ERROR: APK manifest enables android:debuggable.\n' >&2
    exit 1
  fi
  if ! printf '%s\n' "$DEBUGGABLE_LINE" | grep -Eqi 'false|0x0([^[:xdigit:]]|$)'; then
    printf 'ERROR: Could not safely interpret the APK debuggable manifest attribute: %s\n' "$DEBUGGABLE_LINE" >&2
    exit 1
  fi
fi

APK_SHA256="$(sha256sum "$APK_PATH" | awk '{print $1}')"
cat <<EOF
CUSTOMER RELEASE VERIFICATION: PASS
APK_PATH=$APK_PATH
APK_SHA256=$APK_SHA256
APPLICATION_ID=$PACKAGE_NAME
VERSION_CODE=$ACTUAL_VERSION_CODE
VERSION_NAME=$ACTUAL_VERSION_NAME
SIGNER_CERTIFICATE_SHA256=$ACTUAL_CERTIFICATE
SIGNATURE_SCHEME_V2=verified
MIN_SDK=$MIN_SDK
TARGET_SDK=$TARGET_SDK
DEBUGGABLE=false
BUILD_TYPE=release
EOF
