# Retired: Render-hosted APK distribution

This plan has been superseded by [Telegram Customer Release](TELEGRAM_CUSTOMER_RELEASE.md).

Ride Boss now distributes signed customer APKs directly through the official channel:
https://t.me/RideBossOfficial

Do not dispatch `.github/workflows/publish-versioned-customer-release.yml`. Its publisher job is intentionally disabled. The Render Static Site and downloads repository are retained temporarily but are not used to host customer APKs.

The existing backend `/download` route and production `APK_DOWNLOAD_URL` setting remain unchanged for backward compatibility. The Render backend continues to serve app configuration and release metadata.
