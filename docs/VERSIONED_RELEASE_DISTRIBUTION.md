# Retired: Render-hosted APK distribution

This Render Static Site / versioned APK archive plan has been retired in favor of direct customer APK distribution through the official Ride Boss Telegram channel.

Do not dispatch `.github/workflows/publish-versioned-customer-release.yml`. Its job is intentionally disabled and retained only as historical workflow context.

Use [Telegram Customer Release](TELEGRAM_CUSTOMER_RELEASE.md) for the current release process.

The existing backend `/download` endpoint and production download configuration are intentionally left unchanged for compatibility. The Render backend remains in use for app configuration and release metadata; Render is no longer the customer APK hosting destination.
