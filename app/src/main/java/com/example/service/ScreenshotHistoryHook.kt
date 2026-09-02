package com.example.service

import com.example.database.RideHistoryEntity
import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import com.example.repository.RideHistoryRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Safe, privacy-compliant screenshot and history audit logging hook.
 * Complies with user privacy constraints and standard on-device sandboxing.
 */
interface ScreenshotAuditHook {
    val isScreenshotCaptureEnabled: Boolean
    suspend fun captureSnapshotReference(bookingId: String, platformName: String): String?
    suspend fun purgeExpiredSnapshots(maxAgeDays: Int = 7)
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
}

class RideHistoryHook(
    private val historyRepository: RideHistoryRepository,
    private val screenshotHook: ScreenshotAuditHook = DefaultScreenshotAuditHook()
) {
    private val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    private val timeFormat = SimpleDateFormat("hh:mm a", Locale.getDefault())

    suspend fun recordEvaluatedRide(
        input: RideRuleInput,
        result: RideRuleResult,
        customScreenshotRef: String? = null,
        actionExecuted: Boolean = false
    ): RideHistoryEntity {
        val now = Date(input.detectedTimestamp)
        val dateStr = dateFormat.format(now)
        val timeStr = timeFormat.format(now)
        val historyId = "RH_${UUID.randomUUID().toString().take(12)}"

        val screenshotRef = customScreenshotRef ?: if (screenshotHook.isScreenshotCaptureEnabled) {
            screenshotHook.captureSnapshotReference(
                bookingId = input.bookingId ?: historyId,
                platformName = input.platform.name
            )
        } else null

        val decisionLabel = when (result.decision) {
            com.example.model.RuleDecision.ACCEPT -> if (actionExecuted) "ACCEPTED" else "ACCEPT DECISION"
            com.example.model.RuleDecision.REJECT -> if (actionExecuted) "REJECTED" else "REJECT DECISION"
            com.example.model.RuleDecision.SKIP -> if (actionExecuted) "SKIPPED" else "SKIP DECISION"
            com.example.model.RuleDecision.IGNORE -> "IGNORED"
        }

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
            decisionReason = result.reason,
            processingTimeMs = result.processingTimeMs,
            screenshotRef = screenshotRef,
            timestamp = input.detectedTimestamp
        )

        historyRepository.recordRideHistory(entity)
        return entity
    }
}
