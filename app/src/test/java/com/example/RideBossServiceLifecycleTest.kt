package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.AccountStatus
import com.example.model.MembershipStatus
import com.example.model.UserProfile
import com.example.model.VehicleType
import com.example.service.MissingPermissionType
import com.example.service.PermissionUtils
import com.example.service.RideAccessibilityService
import com.example.service.RideBossForegroundService
import com.example.viewmodel.RideBossViewModel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RideBossServiceLifecycleTest {

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var viewModel: RideBossViewModel

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        context = app

        // Ensure clean test state
        RideAccessibilityService.setServiceConnectedForTesting(false)
        RideBossForegroundService.setRunningForTesting(false)
        viewModel = RideBossViewModel(app)
    }

    @After
    fun tearDown() {
        RideAccessibilityService.setServiceConnectedForTesting(false)
        RideBossForegroundService.setRunningForTesting(false)
    }

    @Test
    fun testMissingAccessibilityPermissionDetected() {
        // Accessibility is not connected
        RideAccessibilityService.setServiceConnectedForTesting(false)
        ShadowSettings.setCanDrawOverlays(true)

        val missing = PermissionUtils.getFirstMissingPermission(context)
        assertEquals(MissingPermissionType.ACCESSIBILITY, missing)
        assertEquals("Accessibility Permission Required", missing?.title)
    }

    @Test
    fun testMissingOverlayPermissionDetected() {
        // Accessibility connected, overlay disabled
        RideAccessibilityService.setServiceConnectedForTesting(true)
        ShadowSettings.setCanDrawOverlays(false)

        val missing = PermissionUtils.getFirstMissingPermission(context)
        assertEquals(MissingPermissionType.OVERLAY, missing)
        assertEquals("Display Over Other Apps Required", missing?.title)
    }

    @Test
    fun testAllPermissionsGrantedReturnsNull() {
        // Both accessibility and overlay enabled
        RideAccessibilityService.setServiceConnectedForTesting(true)
        ShadowSettings.setCanDrawOverlays(true)

        val missing = PermissionUtils.getFirstMissingPermission(context)
        assertNull("When all required permissions are present, missing permission should be null", missing)
    }

    @Test
    fun testServiceStartFailsWhenPermissionMissing() = runTest {
        // Authenticate user with Lifetime Free membership
        val testUser = UserProfile(
            userId = "usr_lifetime_1",
            email = "driver@example.com",
            displayName = "Lifetime Driver",
            membershipStatus = MembershipStatus.ACTIVE,
            accountStatus = AccountStatus.ACTIVE,
            isDeviceAuthorized = true,
            isAuthenticated = true,
            isLifetimeFree = true
        )
        viewModel.setUserForTesting(testUser)

        // Accessibility missing
        RideAccessibilityService.setServiceConnectedForTesting(false)
        ShadowSettings.setCanDrawOverlays(true)

        var missingReported: MissingPermissionType? = null
        val started = viewModel.startRideBossService(context) { type ->
            missingReported = type
        }

        assertFalse(started)
        assertEquals(MissingPermissionType.ACCESSIBILITY, missingReported)
        assertFalse(RideBossForegroundService.isRunning)
    }

    @Test
    fun testServiceStartsWhenPermissionsGranted() = runTest {
        // Authenticate user with Lifetime Free membership
        val testUser = UserProfile(
            userId = "usr_lifetime_2",
            email = "driver2@example.com",
            displayName = "Driver 2",
            membershipStatus = MembershipStatus.ACTIVE,
            accountStatus = AccountStatus.ACTIVE,
            isDeviceAuthorized = true,
            isAuthenticated = true,
            isLifetimeFree = true
        )
        viewModel.setUserForTesting(testUser)

        // Grant permissions
        RideAccessibilityService.setServiceConnectedForTesting(true)
        ShadowSettings.setCanDrawOverlays(true)

        var missingReported: MissingPermissionType? = null
        val started = viewModel.startRideBossService(context) { type ->
            missingReported = type
        }

        assertTrue("Service should start successfully", started)
        assertNull(missingReported)
        assertTrue("Foreground service should be running", RideBossForegroundService.isRunning)
    }

    @Test
    fun testServiceStopsGracefullyOnStopCall() = runTest {
        // Start service
        RideBossForegroundService.setRunningForTesting(true)

        // Call stop
        viewModel.stopRideBossService(context)

        assertFalse("Foreground service should be stopped", RideBossForegroundService.isRunning)
    }

    @Test
    fun testToggleStartsAndStopsService() = runTest {
        // Authenticate user
        val testUser = UserProfile(
            userId = "usr_lifetime_3",
            email = "driver3@example.com",
            displayName = "Driver 3",
            membershipStatus = MembershipStatus.ACTIVE,
            accountStatus = AccountStatus.ACTIVE,
            isDeviceAuthorized = true,
            isAuthenticated = true,
            isLifetimeFree = true
        )
        viewModel.setUserForTesting(testUser)

        // Grant permissions
        RideAccessibilityService.setServiceConnectedForTesting(true)
        ShadowSettings.setCanDrawOverlays(true)

        // First toggle: OFF -> ON
        viewModel.toggleRideBoss(context) {}
        assertTrue(RideBossForegroundService.isRunning)

        // Second toggle: ON -> OFF
        viewModel.toggleRideBoss(context) {}
        assertFalse(RideBossForegroundService.isRunning)
    }

    @Test
    fun testAccessibilityDetectionViaSettingsSecure() {
        RideAccessibilityService.setServiceConnectedForTesting(false)
        android.provider.Settings.Secure.putString(
            context.contentResolver,
            android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "com.aistudio.rideboss.rkpvw/com.example.service.RideAccessibilityService"
        )

        assertTrue(PermissionUtils.isAccessibilityServiceEnabled(context))
    }

    @Test
    fun testStartFailsWhenAdminEngineDisabled() = runTest {
        val testUser = UserProfile(
            userId = "usr_lifetime_admin_test",
            email = "driver_admin@example.com",
            displayName = "Admin Test Driver",
            membershipStatus = MembershipStatus.ACTIVE,
            accountStatus = AccountStatus.ACTIVE,
            isDeviceAuthorized = true,
            isAuthenticated = true,
            isLifetimeFree = true
        )
        viewModel.setUserForTesting(testUser)
        RideAccessibilityService.setServiceConnectedForTesting(true)
        ShadowSettings.setCanDrawOverlays(true)

        // Disable admin engine
        viewModel.setAppConfigForTesting(com.example.network.model.AppConfigDto(engineEnabled = false))

        var missingReported: MissingPermissionType? = null
        val started = viewModel.startRideBossService(context) { type ->
            missingReported = type
        }

        assertFalse("Service should not start when admin engine is disabled", started)
        assertNull(missingReported)
        assertFalse(RideBossForegroundService.isRunning)
    }

    @Test
    fun testOpenPermissionSettingsDoesNotCrash() {
        MissingPermissionType.values().forEach { type ->
            PermissionUtils.openPermissionSettings(context, type)
        }
    }
}
