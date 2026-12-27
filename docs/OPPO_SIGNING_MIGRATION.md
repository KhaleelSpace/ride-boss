# One-time OPPO signing migration

This workflow is an internal recovery bridge for the Ride Boss OPPO CPH2455 test device only. It must never become a customer distribution workflow.

## Why it exists

The OPPO currently has package `com.aistudio.rideboss.rkpvw` version `261226004` signed with the established CI debug certificate (SHA-1 `E20F1794612A6FF726D4CDFE342D09F65E5821F7`). The permanent customer Release certificate has SHA-256 `60753a250c7e500819d5a04a2d1b62d5a432cd79151ae47567de940c40eedbb0`. Android rejects a direct update because these identities differ.

The workflow verifies both protected keystores against those pinned fingerprints, creates a certificate lineage from the installed CI key to the permanent customer key with the `installed-data` capability explicitly enabled, and signs a non-debuggable migration APK for the same package and the already-reserved candidate version `261228001`.

## Guardrails

- Manual workflow dispatch from `main` only; exact confirmation input is required.
- Runs in the protected `customer-release` environment.
- Restores the old CI signing key and permanent customer Release key only into temporary runner storage.
- Does not print passwords, upload keystores/lineage, or commit key material.
- Verifies the old and new signer fingerprints before building.
- Verifies API 34 uses the customer signer via APK Signature Scheme v3.1 and that API 24-32 retain the old signer path.
- Uploads a three-day internal artifact only. It does not create a GitHub Release, Telegram post, public download, or customer publication record.
- The normal customer Release keystore/certificate and normal customer release workflow are unchanged.

## OPPO installation

Only after the artifact verification report passes should the owner download the migration APK and install it over the existing OPPO app with `adb install -r`. Never uninstall the app or clear storage. The install result must be confirmed by ADB, followed by verification that the installed package reports version `261228001` and the original customer certificate. A failed PackageManager update should leave the existing installation untouched; stop and inspect the error rather than attempting uninstall or data clearing.

The installed-data signing lineage is a one-time bridge. Future customer APKs are signed normally with the permanent Release certificate and do not need this migration lineage.
