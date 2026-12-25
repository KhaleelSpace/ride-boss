package com.example

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HomePerformanceUiContractTest {
    @Test
    fun todaysPerformanceShowsAcceptedFareBelowAutomationUsingHistoryStats() {
        val file = File("src/main/java/com/example/ui/screens/home/HomeScreen.kt")
            .takeIf { it.exists() }
            ?: File("app/src/main/java/com/example/ui/screens/home/HomeScreen.kt")
        val source = file.readText()
        val automation = source.indexOf("testTag(\"home_automation_card\")")
        val performance = source.indexOf("testTag(\"home_todays_performance\")")
        val filters = source.indexOf("CompactHomeFilters(")

        assertTrue(automation >= 0)
        assertTrue(performance > automation)
        assertTrue(filters > performance)
        assertTrue(source.contains("val todayPerformance = dashboardStats.todayStats"))
        assertTrue(source.contains("ACCEPTED FARE"))
        assertTrue(source.contains("todayPerformance.totalAcceptedFareRupees"))
        assertTrue(source.contains("home_today_accepted_fare"))
        assertTrue(source.contains("todayPerformance.totalAcceptedFareRupees"))
        assertTrue(source.contains("testTag(\"home_performance_outcomes\")"))
        assertTrue(source.contains("PerformanceMiniStat(\"Accepted\", todayPerformance.accepted.toString()"))
        assertTrue(source.contains("PerformanceMiniStat(\"Filtered\", todayPerformance.filtered.toString()"))
        assertTrue(source.contains("PerformanceMiniStat(\"Skipped\", todayPerformance.skipped.toString()"))
        org.junit.Assert.assertFalse(source.contains("PerformanceMiniStat(\"Not Confirmed\""))
        org.junit.Assert.assertFalse(source.contains("home_performance_outcomes_secondary"))
        org.junit.Assert.assertFalse(source.contains("todayPerformance.acceptanceRatePercent"))
    }
}
