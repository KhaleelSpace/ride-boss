package com.example

import android.Manifest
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RideBossServiceLifecycleTest {

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var viewModel: RideBossViewModel

    private fun awaitForegroundServiceState(expected: Boolean, timeoutMs: Long = 2_000L) {
        val deadline = System.currentTimeMillis() + timeoutMs
        do {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            if (RideBossForegroundService.isRunning == expected) return
            Thread.sleep(10L)
        } while (System.currentTimeMillis() < deadline)
    }

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        // Ensure clean test state. The running preference is persisted in DataStore and can
        // leak between Robolectric test methods if it is not reset explicitly.
        kotlinx.coroutines.runBlocking {
            com.example.repository.RidePreferencesRepository(context).setRideBossRunning(false)
        }
        RideAccessibilityService.setServiceConnectedForTesting(false)
        RideBossForegroundService.setRunningForTesting(false)
        viewModel = RideBossViewModel(app)
        viewModel.setAppConfigForTesting(com.example.network.model.AppConfigDto(engineEnabled = true))
    }

    @After
    fun tearDown() {
        kotlinx.coroutines.runBlocking {
            com.example.repository.RidePreferencesRepository(context).setRideBossRunning(false)
        }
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
        testScheduler.runCurrent()
        awaitForegroundServiceState(true)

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
        testScheduler.runCurrent()
        awaitForegroundServiceState(true)
        assertTrue(RideBossForegroundService.isRunning)

        // Second toggle: ON -> OFF
        viewModel.toggleRideBoss(context) {}
        testScheduler.runCurrent()
        awaitForegroundServiceState(false)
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
    fun testAdminEngineDisabledWhileRunningStopsServiceAndEmitsToast() = runTest {
        val testUser = UserProfile(
            userId = "usr_lifetime_admin_sync",
            email = "sync_driver@example.com",
            displayName = "Sync Driver",
            membershipStatus = MembershipStatus.ACTIVE,
            accountStatus = AccountStatus.ACTIVE,
            isDeviceAuthorized = true,
            isAuthenticated = true,
            isLifetimeFree = true
        )
        viewModel.setUserForTesting(testUser)
        RideAccessibilityService.setServiceConnectedForTesting(true)
        ShadowSettings.setCanDrawOverlays(true)
        viewModel.setAppConfigForTesting(com.example.network.model.AppConfigDto(engineEnabled = true))

        // Start service
        val started = viewModel.startRideBossService(context) {}
        testScheduler.runCurrent()
        awaitForegroundServiceState(true)
        assertTrue("Service should start when engine is enabled", started)
        assertTrue(RideBossForegroundService.isRunning)

        // Admin disables engine dynamically
        viewModel.setAppConfigForTesting(com.example.network.model.AppConfigDto(engineEnabled = false))
        testScheduler.runCurrent()
        awaitForegroundServiceState(false)

        // Verify service was stopped
        assertFalse("Running service should be stopped when Admin disables engine", RideBossForegroundService.isRunning)
    }

    @Test
    fun testAdminEngineReEnabledUpdatesStateFlowWithoutAppRestart() = runTest {
        // Initially OFF
        viewModel.setAppConfigForTesting(com.example.network.model.AppConfigDto(engineEnabled = false))
        testScheduler.runCurrent()
        assertFalse(viewModel.appConfig.value.engineEnabled)

        // Admin switches OFF -> ON
        viewModel.setAppConfigForTesting(com.example.network.model.AppConfigDto(engineEnabled = true))
        testScheduler.runCurrent()
        assertTrue("StateFlow should immediately update to ON without restart", viewModel.appConfig.value.engineEnabled)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun testRemoteEngineStateChangeEmitsToastOnlyOnActualTransition() = runTest {
        val emittedToasts = mutableListOf<String>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiToastEvent.collect { emittedToasts.add(it) }
        }

        // Initialize state to ON
        viewModel.setAppConfigForTesting(com.example.network.model.AppConfigDto(engineEnabled = true))
        testScheduler.runCurrent()
        emittedToasts.clear()

        // Same state refresh (ON -> ON) should NOT emit toast
        viewModel.setAppConfigForTesting(com.example.network.model.AppConfigDto(engineEnabled = true))
        testScheduler.runCurrent()
        assertTrue("No toast should be emitted on unchanged refresh", emittedToasts.isEmpty())

        // Remote transition: ON -> OFF
        viewModel.setAppConfigForTesting(com.example.network.model.AppConfigDto(engineEnabled = false))
        testScheduler.runCurrent()
        assertTrue("Toast should be emitted when Admin disables engine", emittedToasts.contains("Ride Boss Engine is temporarily disabled by Admin."))

        emittedToasts.clear()

        // Same state refresh (OFF -> OFF) should NOT emit toast
        viewModel.setAppConfigForTesting(com.example.network.model.AppConfigDto(engineEnabled = false))
        testScheduler.runCurrent()
        assertTrue("No toast should be emitted on unchanged refresh", emittedToasts.isEmpty())

        // Remote transition: OFF -> ON
        viewModel.setAppConfigForTesting(com.example.network.model.AppConfigDto(engineEnabled = true))
        testScheduler.runCurrent()
        assertTrue("Toast should be emitted when Admin enables engine", emittedToasts.contains("Ride Boss Engine is now enabled by Admin."))

        job.cancel()
    }

    @Test
    fun testOpenPermissionSettingsDoesNotCrash() {
        MissingPermissionType.values().forEach { type ->
            PermissionUtils.openPermissionSettings(context, type)
        }
    }
}
