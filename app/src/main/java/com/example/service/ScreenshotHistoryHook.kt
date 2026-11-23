package com.example.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.os.Build
import android.util.Log
import android.view.Display
import androidx.core.content.ContextCompat
import com.example.database.RideHistoryEntity
import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import com.example.network.SessionManager
import com.example.repository.RideHistoryRepository
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Privacy-compliant real order screenshot capture and audit logging hook.
 * The History screenshot remains in Ride Boss internal app-private storage exactly as before.
 * A separate best-effort copy is placed in app-specific external storage only for authorized
 * ADB sync to the local RideBossScreenshots folder. Nothing is uploaded to backend/cloud.
 */
interface ScreenshotAuditHook {
    val isScreenshotCaptureEnabled: Boolean
    suspend fun captureSnapshotReference(bookingId: String, platformName: String): String?
    suspend fun purgeExpiredSnapshots(maxAgeDays: Int = 7)
    fun purgeAllSnapshots(context: Context)
}

object RealOrderScreenshotManager {
    private const val TAG = "OrderScreenshot"
    private const val SCREENSHOT_DIR = "order_screenshots"
    private const val PC_SYNC_DIR = "pc_screenshot_sync"
    private val capturedBookings = Collections.synchronizedSet(mutableSetOf<String>())

    /**
     * History screenshot files are private to the currently signed-in account on
     * this phone. A hashed account namespace avoids storing the raw account ID in
     * paths while preventing two accounts with the same booking ID colliding.
     */
    internal fun accountScopeKeyForUserId(userId: String?): String {
        val normalizedUserId = userId?.takeIf { it.isNotBlank() } ?: return "unassigned"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalizedUserId.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    private fun accountScopeKey(context: Context): String =
        accountScopeKeyForUserId(SessionManager(context.applicationContext).getUserId())

    private fun historyScreenshotDir(context: Context, accountScope: String): File {
        val parent = File(context.filesDir, SCREENSHOT_DIR)
        val dir = File(parent, accountScope)
        if (!dir.exists() && !dir.mkdirs()) {
            Log.w(TAG, "Could not create private History screenshot directory: ${dir.absolutePath}")
        }
        return dir
    }

    private fun pcSyncDir(context: Context): File? {
        val dir = context.getExternalFilesDir(PC_SYNC_DIR) ?: return null
        if (!dir.exists() && !dir.mkdirs()) {
            Log.w(TAG, "Could not create PC sync mirror directory: ${dir.absolutePath}")
            return null
        }
        return dir
    }

    private fun queuePcSyncCopy(context: Context, sourceFile: File, accountScope: String) {
        if (!com.example.BuildConfig.ENABLE_PC_SCREENSHOT_SYNC) {
            return
        }
        val mirrorDir = pcSyncDir(context) ?: return
        // Keep the existing flat PC-export directory layout expected by local
        // screenshot tooling, but make each mirrored filename account-unique.
        val mirrorName = "snap_${accountScope}_${sourceFile.name.removePrefix("snap_")}"
        val mirrorFile = File(mirrorDir, mirrorName)
        Thread {
            try {
                sourceFile.copyTo(mirrorFile, overwrite = true)
                Log.d(TAG, "Prepared account-scoped PC sync copy: ${mirrorFile.absolutePath}")
            } catch (e: Exception) {
                Log.w(TAG, "Could not prepare PC sync copy; History screenshot remains safe", e)
            }
        }.start()
    }

    fun isAlreadyCaptured(context: Context, bookingId: String): Boolean {
        val cleanBooking = bookingId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return capturedBookings.contains("${accountScopeKey(context)}::${cleanBooking}")
    }

    fun captureScreenshot(
        service: AccessibilityService,
        bookingId: String,
        platformName: String,
        onCaptured: ((String?) -> Unit)? = null
    ): String? {
        val cleanBooking = bookingId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val accountScope = accountScopeKey(service)
        val captureKey = "$accountScope::$cleanBooking"
        if (capturedBookings.contains(captureKey)) {
            Log.d(TAG, "Screenshot already captured for this account and booking $cleanBooking")
            return null
        }
        capturedBookings.add(captureKey)

        val dir = historyScreenshotDir(service, accountScope)
        val targetFile = File(dir, "snap_${platformName.lowercase()}_${cleanBooking}.jpg")
        val targetPath = targetFile.absolutePath

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                service.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    ContextCompat.getMainExecutor(service),
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(screenshotResult: AccessibilityService.ScreenshotResult) {
                            try {
                                val hardwareBuffer = screenshotResult.hardwareBuffer
                                val colorSpace = screenshotResult.colorSpace
                                val bitmap = if (colorSpace != null) {
                                    Bitmap.wrapHardwareBuffer(hardwareBuffer, colorSpace)
                                } else {
                                    Bitmap.wrapHardwareBuffer(hardwareBuffer, ColorSpace.get(ColorSpace.Named.SRGB))
                                }
                                hardwareBuffer.close()

                                if (bitmap != null) {
                                    val softwareBitmap = bitmap.copy(Bitmap.Config.ARGB_8888, false)
                                    FileOutputStream(targetFile).use { out ->
                                        softwareBitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                                    }
                                    Log.i(TAG, "Successfully captured real order screenshot: $targetPath")
                                    onCaptured?.invoke(targetPath)
                                    // Keep History behavior/path unchanged; mirror only after the private file is safe.
                                    queuePcSyncCopy(service, targetFile, accountScope)
                                }
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed to write screenshot bitmap to file", e)
                                onCaptured?.invoke(null)
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            Log.w(TAG, "Accessibility takeScreenshot failed with error code $errorCode")
                            onCaptured?.invoke(null)
                        }
                    }
                )
            } catch (e: Exception) {
                Log.e(TAG, "Exception initiating Accessibility takeScreenshot", e)
                onCaptured?.invoke(null)
            }
        } else {
            Log.d(TAG, "Accessibility takeScreenshot requires Android 11+ (API 30)")
            onCaptured?.invoke(null)
        }

        return targetPath
    }

    fun purgeFiles(context: Context, filePathsOrNames: List<String>) {
        try {
            val accountScope = accountScopeKey(context)
            val dir = historyScreenshotDir(context, accountScope)
            val pcDir = pcSyncDir(context)
            filePathsOrNames.forEach { pathOrName ->
                try {
                    val file = if (pathOrName.startsWith("/")) File(pathOrName) else File(dir, pathOrName)
                    if (file.exists()) file.delete()
                    // PC sync copies are account-prefixed in the existing flat
                    // local export directory; remove only the matching account copy.
                    val mirrorName = "snap_${accountScope}_${file.name.removePrefix("snap_")}"
                    val mirror = pcDir?.let { File(it, mirrorName) }
                    if (mirror?.exists() == true) mirror.delete()
                } catch (_: Exception) {}
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to purge specific screenshot files", e)
        }
    }

    fun purgeAll(context: Context) {
        try {
            val accountScope = accountScopeKey(context)
            capturedBookings.removeAll { it.startsWith("$accountScope::") }
            val dir = historyScreenshotDir(context, accountScope)
            if (dir.exists()) {
                dir.listFiles()?.forEach { it.delete() }
            }
            val pcDir = pcSyncDir(context)
            pcDir?.listFiles()
                ?.filter { it.name.startsWith("snap_${accountScope}_") }
                ?.forEach { it.delete() }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to purge screenshot files", e)
        }
    }
}

class DefaultScreenshotAuditHook : ScreenshotAuditHook {
    override val isScreenshotCaptureEnabled: Boolean = true

    override suspend fun captureSnapshotReference(bookingId: String, platformName: String): String? {
        val timestamp = System.currentTimeMillis()
        val cleanBooking = bookingId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return "snap_${platformName.lowercase()}_${cleanBooking}_$timestamp.ref"
    }

    override suspend fun purgeExpiredSnapshots(maxAgeDays: Int) {
        // Safe metadata cleanup hook
    }

    override fun purgeAllSnapshots(context: Context) {
        RealOrderScreenshotManager.purgeAll(context)
    }
}

class RideHistoryHook(
    private val historyRepository: RideHistoryRepository,
    val screenshotHook: ScreenshotAuditHook = DefaultScreenshotAuditHook()
) {
    private val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    private val timeFormat = SimpleDateFormat("hh:mm a", Locale.getDefault())

    suspend fun recordEvaluatedRide(
        input: RideRuleInput,
        result: RideRuleResult,
        customScreenshotRef: String? = null,
        actionExecuted: Boolean = false,
        truthfulDecision: String? = null,
        latencyMs: Long? = null,
        clicksCount: Int? = null
    ): RideHistoryEntity {
        val now = Date(input.detectedTimestamp)
        val dateStr = dateFormat.format(now)
        val timeStr = timeFormat.format(now)
        val historyId = input.bookingId?.takeIf { it.isNotBlank() }?.let { "RH_$it" }
            ?: "RH_${input.platform.name}_${input.fareInRupees.toInt()}_${((input.pickupDistanceKm ?: 0f) * 10).toInt()}_${((input.dropDistanceKm ?: 0f) * 10).toInt()}"

        val screenshotRef = customScreenshotRef ?: if (screenshotHook.isScreenshotCaptureEnabled) {
            screenshotHook.captureSnapshotReference(
                bookingId = input.bookingId ?: historyId,
                platformName = input.platform.name
            )
        } else null

        val isAreaFiltered = result.appliedRule == "NO_GO_AREA_RULE" ||
            result.appliedRule == "GO_TO_AREA_MISMATCH_RULE"
        val bundleSkippedWithoutAction = result.appliedRule == "RAPIDO_BUNDLE_IGNORED"
        val multiStopSkippedWithoutAction = result.appliedRule == "RAPIDO_MULTI_STOP_IGNORED"
        val decisionLabel = when {
            bundleSkippedWithoutAction || multiStopSkippedWithoutAction -> "SKIPPED"
            truthfulDecision != null -> if (
                truthfulDecision == "REJECT FAILED" ||
                truthfulDecision == "REJECT DECISION" ||
                truthfulDecision == "FILTERED"
            ) "IGNORED" else truthfulDecision
            isAreaFiltered -> "IGNORED"
            result.decision == com.example.model.RuleDecision.ACCEPT -> if (actionExecuted) "SUCCESS-ACCEPTED" else "ACCEPT DECISION"
            result.decision == com.example.model.RuleDecision.REJECT -> if (actionExecuted) "REJECTED" else "IGNORED"
            result.decision == com.example.model.RuleDecision.SKIP -> if (actionExecuted) "SKIPPED" else "SKIP DECISION"
            result.decision == com.example.model.RuleDecision.IGNORE -> "IGNORED"
            else -> "IGNORED"
        }

        val baseFare = input.baseFareInRupees
        val tipFare = input.tipFareInRupees
        val fareDetail = if (baseFare != null && tipFare != null && tipFare > 0f) {
            "Base ₹${baseFare.toInt()} + Tip ₹${tipFare.toInt()}"
        } else null

        val detailsList = mutableListOf<String>()
        if (bundleSkippedWithoutAction && !result.reason.contains("Bundle Order", ignoreCase = true)) {
            detailsList.add("Bundle Order")
        }
        detailsList.add(result.reason)
        if (fareDetail != null) {
            detailsList.add(fareDetail)
        }
        if (latencyMs != null && latencyMs >= 0) {
            detailsList.add("Latency: ${latencyMs}ms")
        }
        if (clicksCount != null) {
            detailsList.add("Clicks: $clicksCount")
        }
        val fullReason = detailsList.joinToString(" • ")

        val entity = RideHistoryEntity(
            id = historyId,
            platform = input.platform.displayName,
            dateString = dateStr,
            timeString = timeStr,
            fare = input.fareInRupees,
            pickupDistance = input.pickupDistanceKm ?: 0f,
            pickupArea = input.pickupArea,
            dropDistance = input.dropDistanceKm ?: 0f,
            dropArea = input.dropArea,
            decision = decisionLabel,
            decisionReason = fullReason,
            processingTimeMs = latencyMs ?: result.processingTimeMs,
            screenshotRef = screenshotRef,
            timestamp = input.detectedTimestamp
        )

        historyRepository.recordRideHistory(entity)
        Log.i("RideBossDetection", "RAPIDO_HISTORY_WRITE_SUCCESS")
        return entity
    }
}
