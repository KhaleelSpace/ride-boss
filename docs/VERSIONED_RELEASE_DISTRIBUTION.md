# Ride Boss versioned customer APK distribution

This is the new Ride Boss release standard. It replaces Google Drive file replacement with SmartDrivo-style version-specific APKs and SHA-256 sidecars on a public Render Static Site. APK binaries live in a separate downloads repository so the Android source repository does not grow with each release.

## One-time GitHub setup

Create a public repository named `KhaleelSpace/ride-boss-downloads` with a `main` branch and an initial README.

Create a fine-grained GitHub token scoped only to this downloads repository with Contents read/write access. Add it to the Ride Boss source repository Actions secrets as `RIDE_BOSS_DOWNLOADS_REPO_TOKEN`.

Add source repository Actions variables:
- `RIDE_BOSS_DOWNLOADS_REPO=KhaleelSpace/ride-boss-downloads`
- `RIDE_BOSS_DOWNLOADS_SITE_URL=https://<created-static-site>.onrender.com`

Configure the protected GitHub Environment:
- Open repository Settings → Environments → `customer-publication`.
- Add `KhaleelSpace` as a required reviewer.
- Restrict deployments to the `main` branch.
- Add environment secrets `RIDE_BOSS_DOWNLOADS_REPO_TOKEN` and `RENDER_BACKEND_DEPLOY_HOOK_URL`. Keep these credentials in this environment so they are not available to the publisher job until the reviewer approves the deployment.

The publisher job is intentionally owner-only and manual. It requires the exact successful run ID, the candidate SHA-256, and the literal approval phrase `PUBLISH-RIDE-BOSS-APK` before it can enter the protected environment.

## One-time Render setup

Create a Render Static Site in the existing workspace:
- Repository: `KhaleelSpace/ride-boss-downloads`
- Branch: `main`
- Build command: `echo "Ride Boss downloads"`
- Publish directory: `.`
- Auto Deploy: enabled

After the first versioned APK has been published and verified on Render, set the existing `ride-boss-backend` Render service variables:
- `APK_DOWNLOAD_URL=https://<site>.onrender.com/downloads/latest.apk`
- `APK_RELEASE_SITE_URL=https://<site>.onrender.com`

Create a Deploy Hook for the backend service and save it as the source repository Actions secret `RENDER_BACKEND_DEPLOY_HOOK_URL`. The publisher uses this hook after the published metadata commit so the release page and app-config endpoint read the latest published version. Keep the hook URL secret.

After migration, add source repository variable `RIDE_BOSS_STABLE_DOWNLOAD_URL=https://ride-boss-backend.onrender.com/download` to enable stable-link verification in a later update.

## Release sequence

Successful main CI triggers the signed Customer Release workflow. Publication is a separate manual, owner-only action after the candidate has been reviewed. Dispatch the publisher from `main` as `KhaleelSpace` with the exact successful Customer Release run ID, the verified APK SHA-256, and the phrase `PUBLISH-RIDE-BOSS-APK`. The protected `customer-publication` environment then requires the owner reviewer approval. The publisher:
1. Verifies the source run is successful, on main, and still the exact current main SHA.
2. Downloads the exact artifact and verifies its checksum, permanent signer, package, version, SDKs and non-debuggable manifest.
3. On the first run, downloads the existing customer `/download` APK and verifies package, version 261204001 / 2026.12.04.001 and the permanent signing certificate before archiving it.
4. Publishes an immutable version-specific APK, checksum sidecar, latest alias and JSON release manifest to the separate downloads repository.
5. Waits for Render, downloads the actual public files, and compares their hashes and version metadata to the signed candidate. If public verification fails, it restores the previous `latest.apk`, checksum, JSON metadata and manifest, verifies the restored latest APK, and stops without advancing publication metadata.
6. Publishes a secondary GitHub Release (best effort).
7. Records only the verified published version and reserves the next India-date candidate.
8. Triggers a backend redeploy to load the new published metadata.

The old Google Drive publication workflow is disabled. The existing Ride Boss `/download` route is retained; after one-time migration it redirects to `downloads/latest.apk`. Previous versioned files remain available.

## First-publication legacy APK bootstrap

The first publisher run must archive the exact currently distributed APK (version code `261204001`, version name `2026.12.04.001`). It first retries the existing `https://ride-boss-backend.onrender.com/download` route with bounded retry/backoff for transient HTTP 429 responses.

If that route continues returning HTTP 429, place a copy of the exact already-distributed APK at `downloads/RideBoss-2026.12.04.001-release.apk` in the `KhaleelSpace/ride-boss-downloads` repository and commit it to `main`. The publisher recognizes that pre-seeded path and still independently verifies the Android package, exact version code/name, APK signature and permanent signer fingerprint before generating checksums or publishing any latest alias.

Do not seed the new candidate APK, an older historical build, or a file from an untrusted mirror. If the source file cannot be obtained from the existing official customer distribution, stop and recover the original customer APK before retrying publication. The candidate APK remains unpublished until the full workflow verifies both the legacy archive and the new public files.

## Customer update policy

The app advertises the last verified release from `published-release.properties`, never an unpublished candidate. The Admin panel can set the minimum supported version code, Force Update ON/OFF, customer update URL and message. Force Update defaults OFF. When enabled, only non-admin accounts below the minimum are blocked. When disabled, older versions remain usable and the Home screen shows an optional update notice. The update button opens the configured HTTPS destination, falling back to the official Ride Boss Telegram channel when no URL is configured.

## Migration safety

Do not change the backend `APK_DOWNLOAD_URL` until the first versioned Render files have passed public checksum verification. Keep the current Drive APK intact during migration. After switching the backend variable, test the existing stable customer link from a fresh browser/device and compare the downloaded APK hash with Render's `latest.apk`.
