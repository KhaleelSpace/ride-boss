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

    @Test fun unavailableOrLegacyBackendResponseDoesNotRequestUpdate() {
        assertFalse(VersionPolicyDto().isUpdateAvailable(1))
    }

    @Test fun officialApkChannelIsNotSupportHandle() {
        assertEquals("https://t.me/RideBossOfficial", OFFICIAL_UPDATE_TELEGRAM_URL)
    }
}
