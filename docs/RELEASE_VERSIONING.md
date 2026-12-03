# Ride Boss release versioning

Ride Boss uses a date-based version name and a monotonically increasing Android version code.

## Format

- `VERSION_NAME`: `YYYY.MM.DD` (the release date), for example `2026.12.04`.
- `VERSION_CODE`: `YYMMDDNNN`, for example `261204001`.
  - `YYMMDD` is the same release date.
  - `NNN` is the three-digit release sequence for that date, starting at `001`.
- `RELEASE_DATE`: `YYYY-MM-DD`, matching both values.

Three sequence digits allow up to 999 distinct builds/releases on one date. A later date always produces a higher code. Android's version code is a signed integer with a maximum supported value of 2,100,000,000; this nine-digit format remains below one billion.

## Customer update release procedure

1. Change `release-version.properties` for every customer APK release. Use the release date and a version code strictly greater than the previously merged value. For multiple releases on one date, increment the final three digits.
2. Run `bash scripts/validate-release-version-transition.sh <previous-main-commit>` (CI runs this check automatically).
3. Merge the release PR. The main-branch workflow builds the non-debuggable `distribution` APK only when `release-version.properties` changes.
4. Distribute only the `app-distribution.apk` artifact from **Build Ride Boss Customer Update APK**.

The customer distribution build deliberately uses the established signing identity restored by `RIDE_BOSS_KEYSTORE_BASE64`, matching the existing main-branch customer APK workflow. Do not distribute temporary PR/CI debug APKs, locally signed APKs, or the separate `release` build unless their signing certificate has been proven identical to the customer's installed app. The package ID must remain `com.aistudio.rideboss.rkpvw`.

The workflow verifies the package ID, signing certificate, release metadata, and a strictly increasing version code before uploading the APK. A normal in-place Android update retains the app's private local storage; customers should not need to uninstall or clear app data for future releases.

## User-data policy

This update work does not enable cloud user-data sync and does not change the current sync policy. Keep local areas and settings in place during normal updates. Treat uninstall/reinstall as a data-loss event until a separately reviewed backup/sync capability is implemented and verified; do not rely on Android backup as the only protection.

## Current next customer release metadata

```properties
VERSION_CODE=261204001
VERSION_NAME=2026.12.04
RELEASE_DATE=2026-12-04
```

This is a proposed next customer build in a pull request. It does not publish a public APK/release, merge to `main`, deploy the backend, enable force-update policy, or change production user data.
