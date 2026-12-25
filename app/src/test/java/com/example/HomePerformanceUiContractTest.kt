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
        assertTrue(source.contains('testTag("home_performance_outcomes_secondary")'))
        assertTrue(source.contains('PerformanceMiniStat("Not Confirmed", todayPerformance.notConfirmed.toString()'))
        org.junit.Assert.assertFalse(source.contains("todayPerformance.acceptanceRatePercent"))
    }
}
