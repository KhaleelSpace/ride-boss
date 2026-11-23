package com.example.repository

import com.example.database.RideHistoryDao
import com.example.database.RideHistoryEntity
import com.example.network.model.RideHistoryBackupDto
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
    @Volatile private var onAccountHistoryChanged: (() -> Unit)? = null
    @Volatile private var onAccountHistoryCleared: ((Long) -> Unit)? = null

    fun attachAccountSyncCallbacks(
        onChanged: () -> Unit,
        onCleared: (Long) -> Unit
    ) {
        onAccountHistoryChanged = onChanged
        onAccountHistoryCleared = onCleared
    }

    /** Snapshot only account-level fields; screenshot references stay on this phone. */
    suspend fun accountHistorySnapshot(): List<RideHistoryBackupDto> =
        historyList.first()
            .filterNot { it.id.startsWith("RH_MOCK-", ignoreCase = true) ||
                it.decisionReason.startsWith("[MOCK SIMULATION]", ignoreCase = true) }
            .map { row ->
                RideHistoryBackupDto(
                    id = row.id,
                    platform = row.platform,
                    dateString = row.dateString,
                    timeString = row.timeString,
                    fare = row.fare,
                    pickupDistance = row.pickupDistance,
                    pickupArea = row.pickupArea,
                    dropDistance = row.dropDistance,
                    dropArea = row.dropArea,
                    decision = row.decision,
                    decisionReason = row.decisionReason,
                    processingTimeMs = row.processingTimeMs,
                    timestamp = row.timestamp
                )
            }

    /**
     * Merge is additive and idempotent. Existing local rows (and their local-only
     * screenshot references) are retained; only missing account history is inserted.
     */
    suspend fun mergeAccountHistory(
        rows: List<RideHistoryBackupDto>,
        historyClearedAt: Long?
    ) {
        if (historyClearedAt != null) {
            val clearThrough = if (historyClearedAt == Long.MAX_VALUE) Long.MAX_VALUE else historyClearedAt + 1L
            val rowsToRemove = rideHistoryDao.getRecordsOlderThan(clearThrough)
            if (rowsToRemove.isNotEmpty()) {
                val screenshotRefs = rowsToRemove.mapNotNull { it.screenshotRef }
                if (screenshotRefs.isNotEmpty()) {
                    com.example.service.RealOrderScreenshotManager.purgeFiles(
                        appContextForHistory(), screenshotRefs
                    )
                }
                rideHistoryDao.deleteOlderThan(clearThrough)
            }
        }

        val localById = historyList.first().associateBy { it.id }
        rows.asSequence()
            .filter { it.timestamp > (historyClearedAt ?: Long.MIN_VALUE) }
            .filter { it.id !in localById }
            .forEach { row ->
                rideHistoryDao.insertRide(
                    RideHistoryEntity(
                        id = row.id,
                        platform = row.platform,
                        dateString = row.dateString,
                        timeString = row.timeString,
                        fare = row.fare,
                        pickupDistance = row.pickupDistance,
                        pickupArea = row.pickupArea,
                        dropDistance = row.dropDistance,
                        dropArea = row.dropArea,
                        decision = row.decision,
                        decisionReason = row.decisionReason,
                        processingTimeMs = row.processingTimeMs,
                        screenshotRef = null,
                        timestamp = row.timestamp
                    )
                )
            }
    }

    // Set by the Android app through attachAccountSyncCallbacks; tests can run
    // repository history merges without an Activity or screenshot cleanup context.
    private var historyContext: android.content.Context? = null
    fun attachHistoryContext(context: android.content.Context) {
        historyContext = context.applicationContext
    }
    private fun appContextForHistory(): android.content.Context? = historyContext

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
        rideHistoryDao.insertRide(ride)
        if (!ride.id.startsWith("RH_MOCK-", ignoreCase = true) &&
            !ride.decisionReason.startsWith("[MOCK SIMULATION]", ignoreCase = true)
        ) {
            onAccountHistoryChanged?.invoke()
        }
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

    suspend fun purgeRecordsOlderThanToday(context: android.content.Context? = null) {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val startOfToday = cal.timeInMillis

        try {
            val oldRecords = rideHistoryDao.getRecordsOlderThan(startOfToday)
            if (oldRecords.isNotEmpty()) {
                if (context != null) {
                    val oldScreenshotRefs = oldRecords.mapNotNull { it.screenshotRef }
                    if (oldScreenshotRefs.isNotEmpty()) {
                        com.example.service.RealOrderScreenshotManager.purgeFiles(context, oldScreenshotRefs)
                    }
                }
                rideHistoryDao.deleteOlderThan(startOfToday)
            }
        } catch (e: Exception) {
            android.util.Log.w("RideHistoryRepository", "Failed during purgeRecordsOlderThanToday", e)
        }
    }

    suspend fun clearHistory(context: android.content.Context? = null) {
        rideHistoryDao.clearAllHistory()
        if (context != null) {
            com.example.service.RealOrderScreenshotManager.purgeAll(context)
        }
        // Propagate an account-level tombstone after the local clear succeeds.
        onAccountHistoryCleared?.invoke(System.currentTimeMillis())
    }
}

