package com.example.repository

import com.example.database.RideHistoryDao
import com.example.database.RideHistoryEntity
import com.example.model.RideDashboardStats
import com.example.model.RideHistoryOutcome
import com.example.model.classifyRideHistoryOutcome
import com.example.model.RidePeriodStats
import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import com.example.model.RuleDecision
import com.example.model.WeeklySummaryData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Calendar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RideHistoryRepository(
    private val rideHistoryDao: RideHistoryDao
) {
    private fun RideHistoryEntity.isMockSimulation(): Boolean =
        id.startsWith("RH_MOCK-", ignoreCase = true) ||
            decisionReason.startsWith("[MOCK SIMULATION]", ignoreCase = true)

    private fun RideHistoryEntity.isAreaFiltered(): Boolean {
        val d = decision.trim()
        val reason = decisionReason.trim()
        return d.equals("AREA_FILTERED", ignoreCase = true) ||
            reason.contains("NO GO", ignoreCase = true) ||
            reason.contains("does not match any enabled GO TO area", ignoreCase = true)
    }

    private fun RideHistoryEntity.isBundleOrderHistory(): Boolean =
        decisionReason.contains("Bundle Order", ignoreCase = true) ||
            pickupArea.contains("Bundle Order", ignoreCase = true) ||
            dropArea.contains("Bundle Order", ignoreCase = true)

    val historyList: Flow<List<RideHistoryEntity>> = rideHistoryDao.getAllHistory()

    val dashboardStats: Flow<RideDashboardStats> = historyList.map { records ->
        if (records.isEmpty()) {
            RideDashboardStats(
                todayStats = RidePeriodStats(),
                weekStats = RidePeriodStats(),
                totalHistoryCount = 0
            )
        } else {
            val realRecords = records.filterNot { it.isMockSimulation() }
            if (realRecords.isEmpty()) {
                return@map RideDashboardStats(
                    todayStats = RidePeriodStats(),
                    weekStats = RidePeriodStats(),
                    totalHistoryCount = 0
                )
            }

            val now = System.currentTimeMillis()
            val cal = Calendar.getInstance()

            // Calculate start of today
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            val startOfToday = cal.timeInMillis

            // Calculate start of this week (last 7 days or calendar week)
            cal.set(Calendar.DAY_OF_WEEK, cal.firstDayOfWeek)
            val startOfWeek = cal.timeInMillis

            val todayRecords = realRecords.filter { it.timestamp >= startOfToday }
            val weekRecords = realRecords.filter { it.timestamp >= startOfWeek || (now - it.timestamp) <= 7L * 24 * 60 * 60 * 1000 }

            RideDashboardStats(
                todayStats = computeStats(todayRecords),
                weekStats = computeStats(weekRecords),
                totalHistoryCount = realRecords.size
            )
        }
    }

    val weeklySummary: Flow<WeeklySummaryData> = historyList.map { records ->
        val realRecords = records.filterNot { it.isMockSimulation() }
        if (realRecords.isEmpty()) {
            WeeklySummaryData()
        } else {
            val cal = Calendar.getInstance()
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            val startOfToday = cal.timeInMillis

            val todayRecords = realRecords.filter { it.timestamp >= startOfToday }
            val stats = computeStats(todayRecords)
            WeeklySummaryData(
                ridesDetected = stats.ridesDetected,
                accepted = stats.accepted,
                filtered = stats.filtered,
                notConfirmed = stats.notConfirmed,
                skipped = stats.skipped,
                rejected = stats.rejected,
                ignored = stats.ignored,
                areaFiltered = stats.areaFiltered,
                missed = stats.missed,
                acceptanceRatePercent = stats.acceptanceRatePercent,
                totalAcceptedFareRupees = stats.totalAcceptedFareRupees
            )
        }
    }

    fun computeStats(records: List<RideHistoryEntity>): RidePeriodStats {
        val metricRecords = records.filterNot {
            classifyRideHistoryOutcome(
                it.decision,
                it.decisionReason,
                isBundleOrder = it.isBundleOrderHistory()
            ) == RideHistoryOutcome.OBSERVED
        }
        if (metricRecords.isEmpty()) return RidePeriodStats()

        val total = metricRecords.size
        val outcomes = metricRecords.map {
            classifyRideHistoryOutcome(
                decision = it.decision,
                reason = it.decisionReason,
                isBundleOrder = it.isBundleOrderHistory()
            )
        }

        val accepted = outcomes.count { it == RideHistoryOutcome.ACCEPTED }
        val rejected = outcomes.count { it == RideHistoryOutcome.REJECTED }
        // Keep Filtered, Rejected and Skipped as distinct outcomes.
        val filtered = outcomes.count { it == RideHistoryOutcome.FILTERED }
        val notConfirmed = outcomes.count { it == RideHistoryOutcome.NOT_CONFIRMED }
        val skipped = outcomes.count { it == RideHistoryOutcome.SKIPPED }
        // Retain the legacy diagnostic count without exposing a separate customer category.
        val ignored = metricRecords.count { it.decision.startsWith("IGNORE", ignoreCase = true) }

        // Accepted + Filtered + Rejected + Not Confirmed + Skipped are distinct outcomes.

        fun isMissedDecision(decision: String): Boolean {
            val d = decision.trim()
            return d.equals("ACCEPT DECISION", ignoreCase = true) ||
                d.equals("ACCEPT_FAILED", ignoreCase = true) ||
                d.equals("TAKEN_BY_ANOTHER", ignoreCase = true) ||
                d.contains("TAKEN BY ANOTHER", ignoreCase = true)
        }

        val missed = metricRecords.count { isMissedDecision(it.decision) }
        val areaFiltered = metricRecords.count { it.isAreaFiltered() }

        val acceptedList = metricRecords.filter {
            classifyRideHistoryOutcome(
                it.decision,
                it.decisionReason,
                isBundleOrder = it.isBundleOrderHistory()
            ) == RideHistoryOutcome.ACCEPTED
        }
        val rate = if (total > 0) (accepted.toFloat() / total) * 100f else 0f
        val totalFare = acceptedList.sumOf { it.fare.toDouble() }.toFloat()

        return RidePeriodStats(
            ridesDetected = total,
            accepted = accepted,
            filtered = filtered,
            notConfirmed = notConfirmed,
            skipped = skipped,
            rejected = rejected,
            ignored = ignored,
            areaFiltered = areaFiltered,
            missed = missed,
            allOrders = total,
            acceptanceRatePercent = rate,
            totalAcceptedFareRupees = totalFare
        )
    }

    suspend fun recordRideHistory(ride: RideHistoryEntity) {
        rideHistoryDao.insertRide(ride)
    }

    /**
     * Remove one accepted History record only. This is a local History cleanup action;
     * it never sends a cancellation request to the ride platform.
     */
    suspend fun deleteAcceptedHistoryRecord(
        recordId: String,
        context: android.content.Context? = null
    ): Boolean {
        val record = rideHistoryDao.getHistoryRecordById(recordId) ?: return false
        val outcome = classifyRideHistoryOutcome(
            decision = record.decision,
            reason = record.decisionReason,
            isBundleOrder = record.isBundleOrderHistory()
        )
        if (outcome != RideHistoryOutcome.ACCEPTED) return false

        val deleted = rideHistoryDao.deleteHistoryRecordById(recordId) > 0
        if (deleted && context != null) {
            record.screenshotRef?.let { screenshotRef ->
                com.example.service.RealOrderScreenshotManager.purgeFiles(context, listOf(screenshotRef))
            }
        }
        return deleted
    }

    suspend fun recordMockSimulation(
        input: RideRuleInput,
        result: RideRuleResult
    ): RideHistoryEntity {
        val now = Date(input.detectedTimestamp)
        val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
        val timeFormat = SimpleDateFormat("hh:mm a", Locale.getDefault())
        val bookingId = input.bookingId?.takeIf { it.startsWith("MOCK-", ignoreCase = true) }
            ?: "MOCK-${System.currentTimeMillis()}"

        val isAreaFiltered = result.appliedRule == "NO_GO_AREA_RULE" ||
            result.appliedRule == "GO_TO_AREA_MISMATCH_RULE"
        val decisionLabel = when {
            isAreaFiltered -> "AREA_FILTERED"
            result.decision == RuleDecision.ACCEPT -> "SUCCESS-ACCEPTED"
            else -> "IGNORED"
        }

        val entity = RideHistoryEntity(
            id = "RH_$bookingId",
            platform = input.platform.displayName,
            dateString = dateFormat.format(now),
            timeString = timeFormat.format(now),
            fare = input.fareInRupees,
            pickupDistance = input.pickupDistanceKm ?: 0f,
            pickupArea = input.pickupArea,
            dropDistance = input.dropDistanceKm ?: 0f,
            dropArea = input.dropArea,
            decision = decisionLabel,
            decisionReason = "[MOCK SIMULATION] ${result.reason}",
            processingTimeMs = result.processingTimeMs,
            screenshotRef = null,
            timestamp = input.detectedTimestamp
        )
        rideHistoryDao.insertRide(entity)
        return entity
    }

    /**
     * Retain the current local calendar day plus the previous six days (seven days total).
     * Expired order rows and their screenshots are removed together.
     */
    suspend fun purgeRecordsOlderThanSevenDays(context: android.content.Context? = null) {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        cal.add(Calendar.DAY_OF_YEAR, -6)
        val retentionStart = cal.timeInMillis

        try {
            val oldRecords = rideHistoryDao.getRecordsOlderThan(retentionStart)
            if (oldRecords.isNotEmpty()) {
                if (context != null) {
                    val oldScreenshotRefs = oldRecords.mapNotNull { it.screenshotRef }
                    if (oldScreenshotRefs.isNotEmpty()) {
                        com.example.service.RealOrderScreenshotManager.purgeFiles(context, oldScreenshotRefs)
                    }
                }
                rideHistoryDao.deleteOlderThan(retentionStart)
            }
        } catch (e: Exception) {
            android.util.Log.w("RideHistoryRepository", "Failed during seven-day History retention purge", e)
        }
    }

    /** Backward-compatible name for older callers. */
    suspend fun purgeRecordsOlderThanToday(context: android.content.Context? = null) =
        purgeRecordsOlderThanSevenDays(context)

    suspend fun clearHistory(context: android.content.Context? = null) {
        rideHistoryDao.clearAllHistory()
        if (context != null) {
            com.example.service.RealOrderScreenshotManager.purgeAll(context)
        }
    }
}

