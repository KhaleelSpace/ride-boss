package com.example

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.example.service.PermissionUtils
import com.example.service.RideAccessibilityService
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * System Accessibility identifiers can differ in formatting between Android/OEM builds.
 * None of these settings-only cases should be treated as proof of a live bound service.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 33, 34, 35])
class AccessibilityServiceDetectionTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun setup() {
        RideAccessibilityService.setServiceConnectedForTesting(false)
        Settings.Secure.putString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "")
    }

    @After fun tearDown() {
        RideAccessibilityService.setServiceConnectedForTesting(false)
        Settings.Secure.putString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "")
    }

    @Test fun exactComponentAndShortNameAreRecognized() {
        val expected = ComponentName(context, RideAccessibilityService::class.java)
        assertTrue(PermissionUtils.matchesRideAccessibilityService(context, expected.flattenToString()))
        assertTrue(PermissionUtils.matchesRideAccessibilityService(context, expected.flattenToShortString()))
    }

    @Test fun enabledServiceWithinColonSeparatedSettingsIsRecognized() {
        val expected = ComponentName(context, RideAccessibilityService::class.java).flattenToString()
        Settings.Secure.putString(
            context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "com.other.example/.Unrelated:${expected}"
        )
        assertTrue(PermissionUtils.isAccessibilityServiceEnabledInSettings(context))
        assertTrue(PermissionUtils.isAccessibilityServiceEnabled(context))
    }

    @Test fun anotherPackagesSameNamedClassCannotPass() {
        val sameNameInAnotherApp =
            "com.other.driver/${RideAccessibilityService::class.java.name}"
        Settings.Secure.putString(
            context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            sameNameInAnotherApp
        )
        assertFalse(PermissionUtils.matchesRideAccessibilityService(context, sameNameInAnotherApp))
        assertFalse(PermissionUtils.isAccessibilityServiceEnabledInSettings(context))
    }

    @Test fun matchingSubstringOfAComponentCannotPass() {
        val expected = ComponentName(context, RideAccessibilityService::class.java).flattenToString()
        assertFalse(PermissionUtils.matchesRideAccessibilityService(context, "${expected}Fake"))
        assertFalse(PermissionUtils.matchesRideAccessibilityService(context, "not-a-component"))
    }

    @Test fun liveBoundServiceDoesNotRequireSecureSettingsToReturnTrue() {
        RideAccessibilityService.setServiceConnectedForTesting(true)
        assertTrue(PermissionUtils.isAccessibilityServiceEnabled(context))
        assertFalse(PermissionUtils.isAccessibilityServiceEnabledInSettings(context))
    }

    @Test fun unboundAndDisabledServiceIsNotEnabled() {
        assertFalse(PermissionUtils.isAccessibilityServiceEnabled(context))
    }
}
