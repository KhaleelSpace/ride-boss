package com.example.repository

import com.example.database.RideHistoryDao
import com.example.database.RideHistoryEntity
import com.example.model.RideDashboardStats
import com.example.model.RidePeriodStats
import com.example.model.WeeklySummaryData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Calendar

class RideHistoryRepository(
    private val rideHistoryDao: RideHistoryDao
) {
    val historyList: Flow<List<RideHistoryEntity>> = rideHistoryDao.getAllHistory()

    val dashboardStats: Flow<RideDashboardStats> = historyList.map { records ->
        if (records.isEmpty()) {
            RideDashboardStats(
                todayStats = RidePeriodStats(),
                weekStats = RidePeriodStats(),
                totalHistoryCount = 0
            )
        } else {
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

            val todayRecords = records.filter { it.timestamp >= startOfToday }
            val weekRecords = records.filter { it.timestamp >= startOfWeek || (now - it.timestamp) <= 7L * 24 * 60 * 60 * 1000 }

            RideDashboardStats(
                todayStats = computeStats(todayRecords),
                weekStats = computeStats(weekRecords),
                totalHistoryCount = records.size
            )
        }
    }

    val weeklySummary: Flow<WeeklySummaryData> = historyList.map { records ->
        if (records.isEmpty()) {
            WeeklySummaryData()
        } else {
            val cal = Calendar.getInstance()
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            val startOfToday = cal.timeInMillis

            val todayRecords = records.filter { it.timestamp >= startOfToday }
            val stats = computeStats(todayRecords)
            WeeklySummaryData(
                ridesDetected = stats.ridesDetected,
                accepted = stats.accepted,
                rejected = stats.rejected,
                skipped = stats.skipped,
                ignored = stats.ignored,
                acceptanceRatePercent = stats.acceptanceRatePercent,
                totalAcceptedFareRupees = stats.totalAcceptedFareRupees
            )
        }
    }

    fun computeStats(records: List<RideHistoryEntity>): RidePeriodStats {
        if (records.isEmpty()) return RidePeriodStats()
        val total = records.size
        val acceptedList = records.filter {
            val d = it.decision.trim()
            d.equals("ACCEPTED", ignoreCase = true) ||
            d.equals("ACCEPT_CONFIRMED", ignoreCase = true) ||
            d.equals("SUCCESS — ACCEPTED", ignoreCase = true) ||
            d.equals("SUCCESS-ACCEPTED", ignoreCase = true) ||
            d.contains("SUCCESS", ignoreCase = true)
        }
        val accepted = acceptedList.size
        val rejected = records.count {
            val d = it.decision.trim()
            (d.equals("REJECTED", ignoreCase = true) || d.equals("RAPIDO REJECTED", ignoreCase = true) || d.equals("MANUAL REJECTED", ignoreCase = true)) &&
            !d.contains("FAIL", ignoreCase = true) &&
            !d.contains("FILTER", ignoreCase = true)
        }
        val skipped = records.count { it.decision.startsWith("SKIP", ignoreCase = true) }
        val ignored = records.count {
            val d = it.decision.trim()
            d.startsWith("IGNORE", ignoreCase = true) ||
            d.equals("FILTERED", ignoreCase = true) ||
            d.contains("FILTER", ignoreCase = true) ||
            d.contains("FAIL", ignoreCase = true) ||
            d.contains("TAKEN", ignoreCase = true) ||
            d.equals("ACCEPT DECISION", ignoreCase = true) ||
            d.equals("ACCEPT_FAILED", ignoreCase = true)
        }
        val rate = if (total > 0) (accepted.toFloat() / total) * 100f else 0f
        val totalFare = acceptedList.map { it.fare }.sum()

        return RidePeriodStats(
            ridesDetected = total,
            accepted = accepted,
            rejected = rejected,
            skipped = skipped,
            ignored = ignored,
            allOrders = total,
            acceptanceRatePercent = rate,
            totalAcceptedFareRupees = totalFare
        )
    }

    suspend fun recordRideHistory(ride: RideHistoryEntity) {
        rideHistoryDao.insertRide(ride)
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
    }
}

