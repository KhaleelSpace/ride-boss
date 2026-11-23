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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.Calendar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RideHistoryRepository(
    private val rideHistoryDao: RideHistoryDao,
    initialAccountUserId: String? = null
) {
    private val currentAccountUserId = MutableStateFlow(initialAccountUserId.orEmpty())

    fun setCurrentAccountUserId(userId: String?) {
        currentAccountUserId.value = userId.orEmpty()
    }

    /**
     * Old rows created before local account partitioning are claimed only when
     * this repository was initialized with an already-authenticated account.
     * A newly logged-in different account never sees unowned legacy rows.
     */
    suspend fun claimLegacyHistoryForCurrentAccount() {
        val userId = currentAccountUserId.value
        if (userId.isNotBlank()) {
            rideHistoryDao.claimUnownedHistoryForAccount(userId)
        }
    }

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

    val historyList: Flow<List<RideHistoryEntity>> = combine(
        rideHistoryDao.getAllHistory(),
        currentAccountUserId
    ) { records, accountUserId ->
        records.filter { it.accountUserId == accountUserId }
    }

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
        if (records.isEmpty()) return RidePeriodStats()

        val total = records.size
        val outcomes = records.map {
            classifyRideHistoryOutcome(
                decision = it.decision,
                reason = it.decisionReason,
                isBundleOrder = it.isBundleOrderHistory()
            )
        }

        val accepted = outcomes.count { it == RideHistoryOutcome.ACCEPTED }
        val filtered = outcomes.count { it == RideHistoryOutcome.FILTERED }
        val notConfirmed = outcomes.count { it == RideHistoryOutcome.NOT_CONFIRMED }
        val skipped = outcomes.count { it == RideHistoryOutcome.SKIPPED }

        // Legacy/internal diagnostic counters remain available, but customer-facing
        // totals use the mutually-exclusive four outcomes above so they always add
        // up exactly to Total Orders.
        val rejected = records.count {
            val d = it.decision.trim()
            (d.equals("REJECTED", ignoreCase = true) ||
                d.equals("RAPIDO REJECTED", ignoreCase = true) ||
                d.equals("MANUAL REJECTED", ignoreCase = true)) &&
                !d.contains("FAIL", ignoreCase = true) &&
                !d.contains("FILTER", ignoreCase = true)
        }

        fun isMissedDecision(decision: String): Boolean {
            val d = decision.trim()
            return d.equals("ACCEPT DECISION", ignoreCase = true) ||
                d.equals("ACCEPT_FAILED", ignoreCase = true) ||
                d.equals("TAKEN_BY_ANOTHER", ignoreCase = true) ||
                d.contains("TAKEN BY ANOTHER", ignoreCase = true)
        }

        val missed = records.count { isMissedDecision(it.decision) }
        val areaFiltered = records.count { it.isAreaFiltered() }
        val ignored = records.count { it.decision.startsWith("IGNORE", ignoreCase = true) }

        val acceptedList = records.filter {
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
        rideHistoryDao.insertRide(
            ride.copy(accountUserId = currentAccountUserId.value)
        )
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
            accountUserId = currentAccountUserId.value,
            timestamp = input.detectedTimestamp
        )
        rideHistoryDao.insertRide(entity)
        return entity
    }

    suspend fun purgeRecordsOlderThanToday(context: android.content.Context? = null) {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val startOfToday = cal.timeInMillis

        try {
            val accountUserId = currentAccountUserId.value
            val oldRecords = rideHistoryDao.getRecordsOlderThanForAccount(startOfToday, accountUserId)
            if (oldRecords.isNotEmpty()) {
                if (context != null) {
                    val oldScreenshotRefs = oldRecords.mapNotNull { it.screenshotRef }
                    if (oldScreenshotRefs.isNotEmpty()) {
                        com.example.service.RealOrderScreenshotManager.purgeFiles(context, oldScreenshotRefs)
                    }
                }
                rideHistoryDao.deleteOlderThanForAccount(startOfToday, accountUserId)
            }
        } catch (e: Exception) {
            android.util.Log.w("RideHistoryRepository", "Failed during purgeRecordsOlderThanToday", e)
        }
    }

    suspend fun clearHistory(context: android.content.Context? = null) {
        val accountUserId = currentAccountUserId.value
        val accountRecords = historyList.first()
        rideHistoryDao.clearHistoryForAccount(accountUserId)
        val screenshotRefs = accountRecords.mapNotNull { it.screenshotRef }
        if (context != null && screenshotRefs.isNotEmpty()) {
            com.example.service.RealOrderScreenshotManager.purgeFiles(context, screenshotRefs)
        }
    }
}

