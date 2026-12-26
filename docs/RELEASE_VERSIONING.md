# Ride Boss customer Release versioning and signing

> Current distribution process: see [VERSIONED_RELEASE_DISTRIBUTION.md](VERSIONED_RELEASE_DISTRIBUTION.md). The Google Drive replacement workflow described in the historical sections below is disabled; the new versioned Render Static Site workflow is the active design. Do not configure or dispatch the legacy Drive publisher.

## Frozen production compatibility baseline

The authoritative production APK is `RideBoss-2026.11.15.apk`.

- Application ID: `com.aistudio.rideboss.rkpvw`
- Version name: `2026.11.15`
- Version code: `261110001`
- APK SHA-256: `0C60146D1844010AC3FFF9732368896D139E19DDC4A07CD06E5C31F6EB81052E`
- Authorized Release certificate SHA-256: `60753a250c7e500819d5a04a2d1b62d5a432cd79151ae47567de940c40eedbb0`

This historical APK is byte-for-byte identical to the APK extracted from the OPPO production installation. Never rewrite, replace, or discard this baseline as part of version-system changes.

The historical release name `2026.11.15` predates the new sequence suffix convention. Its version code `261110001` has a `261110` prefix that does not encode the displayed November 15 release date. The validator recognizes only this exact code/date pair as a historical exception. It does not require the historical APK's version name to be changed.

## Permanent version format for new Releases

New customer Releases use:

- `VERSION_CODE=YYMMDDNNN`
- `VERSION_NAME=YYYY.MM.DD.NNN`
- `RELEASE_DATE=YYYY-MM-DD`

The date is assigned using `Asia/Kolkata`. `NNN` starts at `001` for the first production Release on a later date and increments by exactly one for each additional distributed Release on the same date.

Current next customer update candidate as of December 26, 2026:

```properties
VERSION_CODE=261226004
VERSION_NAME=2026.12.26.004
RELEASE_DATE=2026-12-26
LAST_DISTRIBUTED_VERSION_CODE=261204001
LAST_DISTRIBUTED_RELEASE_DATE=2026-12-04
LAST_RESERVED_VERSION_CODE=261226003
LAST_RESERVED_RELEASE_DATE=2026-12-26
```

Candidate `261226003` is already installed on the OPPO internal test phone and was not publicly distributed. It remains reserved so the next customer candidate uses `261226004`, which is higher than the installed version.

All candidate version fields in `release-version.properties` are the single source of truth for Gradle. Gradle must not derive the version name from the current build date.

The separately committed `published-release.properties` is the source of truth for the customer-facing `/release-info` and `/release` pages. It records only a release that has actually been published and verified. The initial record reflects the last-distributed code/date (261204001 / 2026-12-04); its version name `2026.12.04.001` follows the documented `YYYY.MM.DD.NNN` format. The old public APK's SHA-256 is not asserted here because it is not part of the verified release record available to this change. The next approved publication writes the candidate's verified SHA-256 and source provenance into this file.

## High-water mark and candidate reservation

`LAST_DISTRIBUTED_VERSION_CODE` and `LAST_DISTRIBUTED_RELEASE_DATE` record the most recently published customer Release. They are not advanced by a build or by an unpublished artifact upload.

`LAST_RESERVED_VERSION_CODE` and `LAST_RESERVED_RELEASE_DATE` record the immediately preceding candidate number that has already been assigned/built, whether or not it reached customers. This prevents a new candidate from reusing the version code of an unpublished APK that may already be installed on an internal test device. The current `VERSION_CODE` / `VERSION_NAME` are the active candidate and must be greater than both high-water marks.

Rebuilding the current unpublished candidate retains its version code and version name; do not advance either high-water mark just because a rebuild succeeds. When allocating a new candidate, move the previous candidate code/date into the `LAST_RESERVED_*` fields. Move the `LAST_DISTRIBUTED_*` fields only after the corresponding candidate has actually been published and the permanent download route is confirmed to serve it.

For example, after candidate `261226003` has been installed internally but not distributed, the next candidate is:

- `LAST_DISTRIBUTED_VERSION_CODE=261204001` (unchanged; still the public APK)
- `LAST_RESERVED_VERSION_CODE=261226003` (prevents reuse of the installed internal candidate)
- `VERSION_CODE=261226004` (next candidate)

After a candidate has been publicly distributed:

1. Verify the public download serves that exact candidate.
2. When allocating the following candidate, update the last-distributed code/date to the published candidate.
3. Move the immediately previous candidate into the reserved code/date fields.
4. Advance the next candidate: increment `NNN` on the same date, or use `001` on a later date.
5. Submit that metadata update through the normal reviewed branch/PR process before dispatching another customer Release.

Never reuse a version code that has been publicly distributed. A rollback must use a new, higher version code, not the old code.

The validator checks unique required properties, valid calendar dates, the India-timezone date policy, the `YYMMDD` prefix, exact `YYYY.MM.DD.NNN` version name, a sequence from `001` to `999`, strictly increasing numeric version codes, and the Android version-code limit of 2,100,000,000. Since nine-digit values are inherently below that Android limit, the limit check remains an explicit safety guard.

The validator permits rebuilding an assigned candidate after midnight because it checks that the assigned date is valid, not in the future, and not older than the last distributed release date. The assigned date itself is never recalculated during a rebuild.

The two-digit-year format is not valid beyond 2099. The validator fails closed for dates in 2100 or later; a separately reviewed version-code migration is required before that boundary.

Run the deterministic validator tests and validate the current candidate with:

```bash
bash scripts/validate-release-version.sh --self-test
bash scripts/validate-release-version.sh release-version.properties
```

## Debug and customer Release separation

Debug builds remain internal. They use the separate Debug signing configuration and do not modify or consume the production release sequence or high-water mark.

Customer Releases must use `:app:assembleRelease` and the original `upload` signing identity. Do not distribute Debug APKs.

## Original customer Release signing identity

The only authorized customer Release certificate is:

`60753a250c7e500819d5a04a2d1b62d5a432cd79151ae47567de940c40eedbb0`

Local Release builds use the recovered keystore through `KEYSTORE_PATH`, with `STORE_PASSWORD` and `KEY_PASSWORD` supplied privately to Gradle. The alias remains `upload`.

GitHub Actions uses three distinct protected environment secrets:

- `RIDE_BOSS_RELEASE_KEYSTORE_BASE64`
- `RIDE_BOSS_RELEASE_STORE_PASSWORD`
- `RIDE_BOSS_RELEASE_KEY_PASSWORD`

The keystore is decoded into temporary runner storage with restrictive permissions and removed after the job. The existing Debug secret is not reused. No signing password, private key, or keystore content belongs in the repository or logs.

## GitHub customer Release build workflow

`.github/workflows/customer-release-apk.yml` has two triggers: a manual `workflow_dispatch`, and `workflow_run` after the main `Build Ride Boss APK` workflow completes successfully on `main`. The customer Release job:
1. Uses the exact SHA from the successful main CI run (or current main for a manual run) and rejects a SHA that is no longer `main` HEAD.
2. Uses the protected `customer-release` environment.
3. Runs validator self-tests and validates the assigned candidate.
4. Restores the protected original Release keystore temporarily.
5. Builds with `:app:assembleRelease`.
6. Verifies the APK signature, original certificate fingerprint, application ID, version fields, SDK levels, and non-debuggable manifest.
7. Uploads a named customer Release artifact, verification report, and SHA-256 sidecar only.

It does not publish to Google Drive or install an APK. A successful customer Release build is a candidate, not a customer publication.

The repository administrator must configure the `customer-release` environment in GitHub repository Settings before the first Release run. Add required reviewers if release signing itself must wait for review, and create the three signing secrets as environment secrets. The YAML references the environment but does not itself create its reviewer protection rules or secrets.

The workflow uses a shared concurrency group with `queue: max` and `cancel-in-progress: false`, so customer Release builds run one at a time and pending runs are queued. The workflow does not allocate version numbers: every run reads the committed candidate. Repeated builds of the same unpublished candidate are allowed. The main-head check rejects queued runs pinned to a commit that is no longer the current `main` revision.

## Approval-gated SmartDrivo-style customer publication

`.github/workflows/publish-customer-release.yml` adapts the SmartDrivo build → signed APK → checksum → publication → public-download verification sequence to Ride Boss's existing Google Drive distribution. Unlike SmartDrivo's no-approval flow, Ride Boss retains owner approval and a protected GitHub Environment. It is manually dispatched from `main` only and is restricted to the repository owner account (`KhaleelSpace`). The dispatch must include:
- The successful `Build Ride Boss Customer Release APK` workflow run ID for the exact current main commit.
- The exact 64-character SHA-256 from that candidate's `customer-release-apk.sha256` report.
- The explicit confirmation phrase `PUBLISH-RIDE-BOSS-APK`.

The job uses the `customer-publication` environment. Repository Settings must configure this environment with required reviewers. Do not rely on the environment name alone: GitHub Actions YAML references an Environment, but does not create its approval protections. If reviewer protection is absent, the explicit dispatch and repository-owner check still apply, but there is no independent Environment review gate. The publishing workflow must not be run until the required reviewers and settings below have been checked.

### One-time GitHub and Google Drive configuration

In GitHub repository Settings → Environments → `customer-publication`:
- Configure required reviewers and the deployment protection rule you intend to use.
- Add environment secret `RIDE_BOSS_DRIVE_SERVICE_ACCOUNT_JSON` containing the Google service-account JSON. Do not put it in the repository, a checked-in file, or a normal workflow variable.
- Add environment variable `RIDE_BOSS_CUSTOMER_DRIVE_FILE_ID` with the ID of the *existing* customer APK file already used by the production `APK_DOWNLOAD_URL`.
- Add environment variable `RIDE_BOSS_CUSTOMER_DRIVE_BACKUP_FOLDER_ID` with the ID of a dedicated private Google Drive folder for pre-publication APK backups.
- Add environment variable `RIDE_BOSS_CUSTOMER_DOWNLOAD_URL` with the existing HTTPS customer `/download` endpoint, for example the currently deployed Ride Boss backend base URL followed by `/download`. Do not replace it with a new endpoint or a new Drive file.

Enable the Google Drive API for the service account's Google Cloud project. Share the existing customer APK file with the service-account email as an Editor, and share the dedicated backup folder with that account as an Editor. Keep the backup folder private: it must not have `anyone` or `domain` permissions, and should not inherit public access from a parent folder. Do not place the backup folder inside a publicly shared folder.

These GitHub Environment variables, secret, reviewer rules, Drive sharing, and actual IDs are external configuration. They have not been provisioned or verified by this PR. Until configured correctly, the workflow fails before it can modify the customer Drive file.

### Publication sequence and rollback

The publication workflow:
1. Requires the dispatch to come from `main`, initiated by `KhaleelSpace`, with the explicit confirmation phrase.
2. Confirms current `main` still matches the selected SHA and that the source workflow run is completed, successful, on `main`, and for the exact same SHA.
3. Downloads the exact named candidate artifact and requires the APK, checksum sidecar, verification report, and owner-supplied SHA to match.
4. Runs the existing customer APK verifier again, including the permanent certificate, package ID, exact version, SDK levels, and non-debuggable Release manifest.
5. Confirms that the currently live `/download` redirects to the configured Drive file ID and currently serves bytes matching that Drive file. It refuses to update a different or mismatched file.
6. Creates a private, versioned backup of the current APK and downloads the backup again to verify its original SHA-256.
7. Updates the content of the existing Drive file ID in place. This preserves the existing Drive link and therefore the stable Ride Boss `/download` URL.
8. Downloads the Drive file again and then fetches the actual customer `/download` endpoint, verifying both against the exact approved APK SHA-256.
9. If replacement or public verification fails, restores the original bytes to the same Drive file ID and checks that the old public download is restored.

The private backups are versioned within the dedicated Drive folder. Their file identifiers are passed between the workflow steps only; they are not written into the public repository's metadata or workflow summary. The backup description retains the previous APK hash and candidate version to help an administrator identify the right recovery copy.

Older customers continue to use the same permanent download link; there is no new app package, signing key, or customer-facing URL. The workflow does not uninstall the app, clear application data, or publish to Google Play.

A no-write preflight validates the complete metadata transition before the Drive file is touched. After the public download passes verification, `scripts/record-customer-release.py` writes the confirmed candidate version, SHA-256, source commit, source workflow run and publication timestamp to `published-release.properties`. It updates `LAST_DISTRIBUTED_*` and reserves the next candidate in `release-version.properties`, using the `Asia/Kolkata` date and existing monotonic version sequence. That keeps future `/release-info` and `/release` responses tied to an actually distributed APK rather than the next unpublished candidate.

The workflow first attempts to commit these verified metadata changes to `main` with `[skip ci]` so it does not start a duplicate customer APK build. If repository rules block that direct write, it opens a metadata-only PR instead. In that fallback case the APK is already published and download-verified; review and merge the metadata PR, but **do not rerun the publisher** merely to record metadata. Do not dispatch another customer Release until the published metadata has been committed.

The workflow's `customer-publication` Environment is separate from `customer-release`, so Drive credentials do not enter the build/test jobs. Its Google token is scoped to the Drive API. The script does not log access tokens or signing secrets. Private backup file identifiers are not exposed in the public repository or workflow summary.

## Candidate verification

After a Release build, run:

```bash
bash scripts/verify-customer-release-apk.sh app/build/outputs/apk/release/app-release.apk
```

The verifier checks:

- APK SHA-256.
- Valid APK signature and verified v2 signature scheme.
- Exactly one signer with the authorized original certificate fingerprint.
- Application ID `com.aistudio.rideboss.rkpvw`.
- Exact version code and version name from the properties file.
- Minimum SDK 24 and target SDK 36.
- `android:debuggable` is false or absent (the Android default is false).
- The APK is at the Gradle Release output path.

The workflow's exact Gradle task and output path establish that the artifact is the Release variant. The verification report and SHA-256 checksum accompany the artifact.

## Pre-publication device checks

Before using the publication workflow for a real customer release:
1. Review the exact candidate verification report and SHA-256.
2. Test a clean install and an in-place update from the frozen November 15 baseline on an approved test device, without uninstalling the baseline app or clearing its data for the in-place update test.
3. Preserve the November 15 baseline APK as a separate backup.
4. Obtain explicit owner approval for the exact candidate version, source run and SHA-256 before dispatching `publish-customer-release.yml`.

The publication workflow is not run by normal pushes or successful builds. It requires a separate, explicit manual dispatch after the device checks and protected Environment approval.


## Customer installation troubleshooting

A version downgrade blocks an update from an installed higher version, but that does not explain every clean-install package-conflict report. Investigate clean installs separately using the exact APK hash and certificate, Android version/device model, Android user/work-profile inventory, installed package state per user, and PackageManager/PackageInstaller failure status and log detail. Do not ask customers to uninstall Ride Boss or clear app data as a shortcut.
