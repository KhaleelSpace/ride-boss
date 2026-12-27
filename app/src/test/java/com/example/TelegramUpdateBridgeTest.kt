package com.example

import com.example.network.model.VersionPolicyDto
import com.example.ui.screens.home.OFFICIAL_UPDATE_TELEGRAM_URL
import com.example.ui.screens.home.resolveRideBossUpdateUrl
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

    @Test fun forceUpdateBlocksOnlyVersionsBelowMinimumWhenEnabled() {
        val policy = VersionPolicyDto(minSupportedVersion = 10, forceUpdate = true)
        assertTrue(policy.isForceUpdateRequired(9))
        assertFalse(policy.isForceUpdateRequired(10))
        assertFalse(policy.isForceUpdateRequired(11))
        assertFalse(policy.allowsInstalledVersion(9))
    }

    @Test fun optionalUpdateModeNeverBlocksOlderVersions() {
        val policy = VersionPolicyDto(minSupportedVersion = 10, forceUpdate = false)
        assertFalse(policy.isForceUpdateRequired(9))
        assertTrue(policy.allowsInstalledVersion(9))
    }

    @Test fun legacyServerUpdateUrlFieldRemainsBackwardCompatible() {
        val policy = VersionPolicyDto(updateUrl = "https://ride-boss-backend.onrender.com/download")
        assertEquals("https://ride-boss-backend.onrender.com/download", policy.updateUrl)
    }

    @Test fun updateActionsOpenTheExactVerifiedOfficialPostWhenAvailable() {
        assertEquals(
            "https://t.me/RideBossOfficial/456",
            resolveRideBossUpdateUrl("https://t.me/RideBossOfficial/456")
        )
    }

    @Test fun updateActionsFallBackToTheOfficialChannelForMissingOrUntrustedUrls() {
        assertEquals(OFFICIAL_UPDATE_TELEGRAM_URL, resolveRideBossUpdateUrl(null))
        assertEquals(OFFICIAL_UPDATE_TELEGRAM_URL, resolveRideBossUpdateUrl("https://example.com/fake.apk"))
        assertEquals(OFFICIAL_UPDATE_TELEGRAM_URL, resolveRideBossUpdateUrl("https://t.me/OtherChannel/456"))
        assertEquals(OFFICIAL_UPDATE_TELEGRAM_URL, resolveRideBossUpdateUrl("https://t.me/RideBossOfficial/not-a-post"))
    }
}
