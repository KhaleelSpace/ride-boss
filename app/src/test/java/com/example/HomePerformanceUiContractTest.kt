package com.example

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HomePerformanceUiContractTest {
    @Test
    fun todaysPerformanceShowsOnlyAcceptedCountAndFareBelowAutomation() {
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
        assertTrue(source.contains("home_today_accepted_count"))
        assertTrue(source.contains("todayPerformance.accepted.toString()"))

        val performanceSection = source.substring(performance, filters)
        assertFalse(performanceSection.contains("PerformanceMiniStat"))
        assertFalse(performanceSection.contains("todayPerformance.filtered"))
        assertFalse(performanceSection.contains("todayPerformance.skipped"))
        assertFalse(performanceSection.contains("todayPerformance.notConfirmed"))
        assertFalse(performanceSection.contains("home_performance_outcomes"))
        assertFalse(performanceSection.contains("todayPerformance.acceptanceRatePercent"))
    }
}
