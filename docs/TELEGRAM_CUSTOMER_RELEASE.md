# Ride Boss Telegram customer release

The official customer APK distribution channel is [https://t.me/RideBossOfficial](https://t.me/RideBossOfficial). App builds containing the optional Telegram update bridge show a dismissible update alert on launch plus a persistent Home update card; **UPDATE NOW** / **UPDATE APP** opens the verified Telegram release post. The APK is posted directly to Telegram; the Render Static Site is not used to host customer APKs. This is an in-app notice while the customer opens Ride Boss, not an operating-system push notification.

## Customer journey

1. GitHub Actions builds a Customer Release APK from the exact current `main` commit using the permanent Release signing key.
2. The Customer Release workflow independently verifies the APK signature, permanent signer fingerprint, package ID, version code/name, SDK levels, non-debuggable Release manifest, and SHA-256. It uploads the signed APK and verification files as a GitHub Actions artifact.
3. The owner downloads and extracts that exact APK artifact and manually posts the APK file to the official public Telegram channel.
4. The owner adds a release caption with the version name/code, key changes, and the APK SHA-256. Pin the current release post in the channel.
5. After confirming the Telegram post is live and contains the exact verified APK, copy that post's public permalink, for example `https://t.me/RideBossOfficial/123`.
6. Dispatch `.github/workflows/record-telegram-customer-release.yml` from `main` with the exact Customer Release run ID, exact APK SHA-256, Telegram post URL, and owner confirmation phrase `RECORD-TELEGRAM-RIDE-BOSS-APK`.
7. Approve the protected `customer-publication` Environment deployment when GitHub requests it.
8. The workflow re-downloads the same artifact and repeats the checksum and Release APK verification. It then records the Telegram distribution metadata, advances the distributed-version high-water mark, reserves the next candidate, and copies the metadata to the backend mirror. Because `main` is protected, the workflow always pushes a metadata-only branch and prints the exact PR-creation URL in its run summary; it does not push directly to `main` or ask `GITHUB_TOKEN` to create a PR. Open and merge that normal metadata-only PR, then redeploy the existing backend so app-config reads the new metadata. The workflow run summary clearly says the release record remains pending until the PR is merged. Do not repost the APK or rerun publication just to record metadata.
9. The backend app-config advertises the newly recorded version and supplies the exact verified Telegram APK post permalink as the update destination. Older installations that already contain the optional update bridge display its Home update card; builds with the newer prompt enhancement also show a dismissible update alert on launch. Tapping **UPDATE NOW** or **UPDATE APP** opens that release post directly; if no verified post permalink is available, it safely falls back to the official channel.

Legacy APKs that predate the optional update-bridge UI cannot be retrofitted to display an in-app alert by changing backend metadata alone. Those customers must be reached through the official Telegram channel post; once they install a build containing the update bridge, subsequent releases can be announced in-app. Ride Boss currently does not include an FCM push-notification receiver, so this flow does not create a notification while the app is closed.

The metadata workflow does not upload a Telegram message or independently inspect Telegram through its API. The owner manually uploads the exact APK and confirms the public post URL; the protected workflow then verifies the GitHub artifact again before it records that owner-confirmed distribution.

## Telegram release workflow inputs

| Input | Required value |
|---|---|
| Branch | `main` |
| `source_run_id` | Exact successful `Build Ride Boss Customer Release APK` workflow run ID |
| `expected_sha256` | Exact 64-character SHA-256 from the source artifact sidecar |
| `telegram_post_url` | Exact public message URL, `https://t.me/RideBossOfficial/<message_id>` |
| `owner_approval` | `RECORD-TELEGRAM-RIDE-BOSS-APK` |

The job is owner-only, checks that the selected Customer Release run succeeded on the exact current `main` SHA, and uses the protected `customer-publication` Environment. The same Environment's `RENDER_BACKEND_DEPLOY_HOOK_URL` secret is used only to redeploy the existing Ride Boss backend so the new release metadata becomes visible to app-config. It is not used for APK hosting.

## Published-release metadata

`published-release.properties` is the source of truth for the last customer release that has actually been posted to Telegram and confirmed by the owner. It includes:

- APK SHA-256, source commit, source workflow run ID/number, file name and size.
- `DISTRIBUTION_CHANNEL=telegram`.
- `DISTRIBUTION_URL` set to the exact Telegram post permalink.
- `DISTRIBUTION_STATUS=verified`.

The metadata writer removes the legacy `PUBLIC_DOWNLOAD_STATUS` field because Ride Boss no longer claims that a Render-hosted APK was verified. `backend/published-release.properties` mirrors the root metadata because the Render backend service runs from the `backend` directory.

An unpublished build candidate is never advertised. The app shows an update only after the protected Telegram metadata workflow has committed the confirmed release and the backend app-config reports its version code. The Home-screen update button and the Force Update screen both use the exact verified official Telegram release post when available. The Android app accepts only `https://t.me/RideBossOfficial` or a numbered post under that exact channel; missing, legacy, or untrusted URLs fall back to the canonical channel.

## Customer update policy

- The regular Home update notice remains optional.
- Force Update remains OFF by default. Do not enable it as part of this distribution migration.
- If Force Update is later enabled by an Admin, the existing minimum-version enforcement remains unchanged; its update button opens the same official Telegram channel.
- Customers tap the APK attachment in the Telegram release post, open the downloaded APK, and confirm **Install** in Android. Android may ask once for permission to install from the app used to open Telegram or download the APK. Ride Boss never silently installs an update.
- Do not uninstall Ride Boss or clear customer app data as part of an in-place update. The permanent signing certificate and package name remain unchanged.

## Legacy hosting and stable link

The Render Static Site and `KhaleelSpace/ride-boss-downloads` repository are no longer used as APK hosting destinations. The legacy versioned Render publisher workflow is disabled and must not be dispatched.

The backend's existing `/download` route and production `APK_DOWNLOAD_URL` value are intentionally left unchanged for backward compatibility. The app's update buttons no longer use that route; they open Telegram. The Render backend itself remains in service for login, app-config, Admin functionality, and release metadata. No Render APK archive or public `latest.apk` alias is part of this release flow.

Keep the old APK distribution intact until the Telegram-based process has been tested and confirmed. Retire unused static-site infrastructure and unused downloads-repository credentials separately after the transition is complete; do not delete them as part of a source-code PR.
