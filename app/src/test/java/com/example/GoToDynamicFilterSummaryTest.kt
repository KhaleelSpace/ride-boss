package com.example

import com.example.model.DistanceFilterConfig
import com.example.model.DynamicFilterRule
import com.example.model.FareFilterConfig
import com.example.model.RideFilterConfig
import com.example.ui.screens.areas.goToNormalFilterSummaries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoToDynamicFilterSummaryTest {

    @Test fun summaryShowsSavedMainThenNormalFiltersWithCorrectOrderAndValues() {
        val config = RideFilterConfig(
            isMainFilterEnabled = true,
            fareFilterConfig = FareFilterConfig(minFareRupees = 145f),
            distanceFilterConfig = DistanceFilterConfig(1.2f, 6.5f),
            additionalNormalFilters = listOf(
                DynamicFilterRule("normal-a", enabled = false, minimumRupees = 165f, maxPickupKm = 0.8f, maxDropKm = 8.5f),
                DynamicFilterRule("normal-b", enabled = true, minimumRupees = 185f, maxPickupKm = 1.0f, maxDropKm = 10f),
                DynamicFilterRule("normal-c", enabled = false, minimumRupees = null, maxPickupKm = 1.5f, maxDropKm = null)
            )
        )
        val shown = goToNormalFilterSummaries(config)
        assertEquals(listOf("Main Filter", "Filter 2", "Filter 3", "Filter 4"), shown.map { it.name })
        assertEquals(listOf(true, false, true, false), shown.map { it.enabled })
        assertEquals(145f, shown[0].minFare)
        assertEquals(1.2f, shown[0].maxPickupKm)
        assertEquals(6.5f, shown[0].maxDropKm)
        assertEquals(165f, shown[1].minFare)
        assertEquals(0.8f, shown[1].maxPickupKm)
        assertEquals(8.5f, shown[1].maxDropKm)
        assertEquals(185f, shown[2].minFare)
        assertEquals(1.0f, shown[2].maxPickupKm)
        assertEquals(10f, shown[2].maxDropKm)
        assertEquals(null, shown[3].minFare)
        assertEquals(null, shown[3].maxDropKm)
    }

    @Test fun summaryExcludesExtraAmountFiltersEvenIfNumericallyIdentical() {
        val equalExtra = DynamicFilterRule("extra", true, 145f, 1.2f, 6.5f)
        val config = RideFilterConfig(
            additionalNormalFilters = emptyList(),
            extraAmountFilters = listOf(equalExtra)
        )
        val shown = goToNormalFilterSummaries(config)
        assertEquals(listOf("Main Filter"), shown.map { it.name })
    }

    @Test fun summarySupportsAllCurrentlySavedDynamicNormalRulesWithoutStaticLimitLabels() {
        val rules = (1..20).map { index ->
            DynamicFilterRule("dynamic-$index", enabled = index % 2 == 0, minimumRupees = (90 + index).toFloat())
        }
        val shown = goToNormalFilterSummaries(RideFilterConfig(additionalNormalFilters = rules))
        assertEquals(21, shown.size)
        assertEquals("Main Filter", shown.first().name)
        assertEquals("Filter 21", shown.last().name)
        assertTrue(shown.last().enabled)
        assertEquals(110f, shown.last().minFare)
    }

    @Test fun legacySavedNormalValuesRemainVisibleUntilMigration() {
        val legacy = RideFilterConfig(
            additionalNormalFilters = null,
            isFilter2Enabled = true,
            filter2FareFilterConfig = FareFilterConfig(minFareRupees = 175f),
            filter2DistanceFilterConfig = DistanceFilterConfig(0.9f, 7.5f)
        )
        val shown = goToNormalFilterSummaries(legacy)
        assertEquals(6, shown.size)
        assertEquals("Filter 2", shown[1].name)
        assertTrue(shown[1].enabled)
        assertEquals(175f, shown[1].minFare)
        assertEquals(0.9f, shown[1].maxPickupKm)
        assertEquals(7.5f, shown[1].maxDropKm)
        assertFalse(shown[2].enabled)
    }
}
