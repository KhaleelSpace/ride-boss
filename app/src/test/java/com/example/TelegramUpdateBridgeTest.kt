package com.example

import com.example.network.model.VersionPolicyDto
import com.example.ui.screens.home.OFFICIAL_UPDATE_TELEGRAM_URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramUpdateBridgeTest {
    @Test fun newerPublishedBuildDisplaysOptionalUpdate() {
        assertTrue(VersionPolicyDto(latestVersionCode = 2).isUpdateAvailable(1))
    }

    @Test fun installedCurrentOrNewerBuildDoesNotDisplayNotice() {
        assertFalse(VersionPolicyDto(latestVersionCode = 2).isUpdateAvailable(2))
        assertFalse(VersionPolicyDto(latestVersionCode = 2).isUpdateAvailable(3))
    }

    @Test fun olderApkRemainsUsableEvenWhenLegacyPolicyRequestsForceUpdate() {
        val legacyServerPolicy = VersionPolicyDto(
            minSupportedVersion = 99,
            forceUpdate = true,
            latestVersionCode = 100
        )

        assertTrue(legacyServerPolicy.isUpdateAvailable(1))
        assertTrue(legacyServerPolicy.allowsInstalledVersion(1))
    }

    @Test fun updateNoticeRemainsOptionalAndHasBothActions() {
        assertEquals("https://t.me/RideBossOfficial", OFFICIAL_UPDATE_TELEGRAM_URL)
        val homeSource = java.io.File(
            "src/main/java/com/example/ui/screens/home/HomeScreen.kt"
        ).takeIf { it.exists() }?.readText()
            ?: java.io.File("app/src/main/java/com/example/ui/screens/home/HomeScreen.kt").readText()

        assertTrue(homeSource.contains("home_update_app_btn"))
        assertTrue(homeSource.contains("UPDATE APP"))
        assertTrue(homeSource.contains("home_update_later_btn"))
        assertTrue(homeSource.contains("LATER"))
    }

    @Test fun unavailableOrLegacyBackendResponseDoesNotRequestUpdate() {
        assertFalse(VersionPolicyDto().isUpdateAvailable(1))
    }

    @Test fun officialApkChannelIsNotSupportHandle() {
        assertEquals("https://t.me/RideBossOfficial", OFFICIAL_UPDATE_TELEGRAM_URL)
    }
}
