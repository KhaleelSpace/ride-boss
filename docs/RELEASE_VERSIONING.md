# Ride Boss release versioning

Ride Boss uses a date-based version name and a compact, monotonically increasing Android version code.

## Format

- `VERSION_NAME`: `YYYY.MM.DD` (the release date), for example `2026.11.10`.
- `VERSION_CODE`: `YYMMDDNNN`, for example `261110001`.
  - `YYMMDD` is the same release date.
  - `NNN` is the three-digit release sequence for that date, starting at `001`.
- `RELEASE_DATE`: `YYYY-MM-DD`, matching both values.

Three sequence digits allow up to 999 distinct builds/releases on one date. A later date always produces a higher code. Android's version code is a signed integer with a maximum supported value of 2,100,000,000; the nine-digit format remains below one billion, avoiding the 2030 overflow that a `YYYYMMDDNN` code would cause.

## Release procedure

1. For the first release on a date, set the sequence to `001`.
2. For another release on the same date, increment it (`002`, `003`, etc.). Never reuse a code.
3. On a later date, use that date's `YYMMDD` prefix and restart the sequence at `001`.
4. Run `bash scripts/validate-release-version.sh` before building.
5. Keep the same application ID and signing key so existing installations can update in place.

The displayed version name intentionally remains the date only. Same-day builds are distinguished by Android's version code and release records.

## Existing installations and update policy

Changing the version format does not require uninstalling the app or clearing user data. Android accepts an update when the package/application ID and signing identity match and the new version code is greater than the installed version code.

A newer release should be offered as a normal update. Do not raise a minimum supported version or enable a mandatory-update gate just because a new release exists. Only consider blocking an older version for a separately reviewed critical security or compatibility reason, after a compatible update is available to users.

## Current proposed metadata

```properties
VERSION_CODE=261110001
VERSION_NAME=2026.11.10
RELEASE_DATE=2026-11-10
```

This is a proposed release metadata change in a draft PR. It does not publish an APK, deploy a backend, change production configuration, or activate mandatory updates.
