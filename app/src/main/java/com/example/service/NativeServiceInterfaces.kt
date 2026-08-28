package com.example.service

import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import kotlinx.coroutines.flow.Flow

/**
 * Android Service Interface for detecting ride offers from supported platform apps.
 * In Phase 2, this will connect with the native Android AccessibilityService or notification listener
 * with user authorization and foreground service notifications.
 */
interface RideDetectionService {
    val isRunning: Boolean
    val detectedRidesFlow: Flow<RideRuleInput>

    suspend fun startListening(): Result<Unit>
    suspend fun stopListening(): Result<Unit>
}

/**
 * Android Service Interface for deterministic rule-based ride action execution.
 * Fulfills driver preference (Accept, Reject, Skip, Ignore) on active ride requests.
 */
interface RideActionService {
    suspend fun executeAction(ride: RideRuleInput, ruleResult: RideRuleResult): Result<Boolean>
}

/**
 * Android Overlay Service Interface for showing a floating summary popup on ride match.
 * Specifications:
 * - Floating lightweight Material 3 card
 * - Shows Fare, Pickup Distance, Drop Distance, Drop Area
 * - Close 'X' button
 * - Automatically dismisses after maximum 60 seconds
 * - Does not block essential driver navigation or ride-app controls
 */
interface RideOverlayService {
    fun showRideOfferOverlay(ride: RideRuleInput, result: RideRuleResult)
    fun dismissOverlay()
    val isOverlayShowing: Boolean
}

/**
 * Privacy-compliant Screenshot Architecture.
 * Future screenshot capture requires:
 * 1. Explicit user consent and Android MediaProjection/Accessibility permission
 * 2. Secure sandboxed on-device local storage
 * 3. Clear user controls in Settings to view or delete stored logs/screenshots
 */
interface RideScreenshotService {
    val isScreenshotPermissionGranted: Boolean
    suspend fun captureRideSnapshot(bookingId: String): Result<String?>
    suspend fun deleteSnapshot(screenshotRef: String): Result<Unit>
    suspend fun deleteAllSnapshots(): Result<Unit>
}

/**
 * One Google Account = One Device Enforcement Service.
 * Ensures an account cannot be simultaneously active on multiple unauthorized devices.
 */
interface DeviceIntegrityService {
    suspend fun getDeviceFingerprint(): String
    suspend fun verifyDeviceAuthorization(userId: String, deviceId: String): Result<Boolean>
    suspend fun requestDeviceBinding(userId: String, deviceId: String): Result<Boolean>
}
