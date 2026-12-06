package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.AreaAction
import com.example.model.DistanceFilterConfig
import com.example.model.FareFilterConfig
import com.example.model.FilterMode
import com.example.model.NoGoArea
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RuleDecision
import com.example.rules.RideRuleEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @Test
    fun `read app name string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Ride Boss", appName)
    }

    @Test
    fun `Bad Ride Alert keeps a below-minimum-fare ride review-only`() {
        val filterConfig = RideFilterConfig(
            filterMode = FilterMode.FARE,
            fareFilterConfig = FareFilterConfig(
                minFareRupees = 150f,
                maxFareRupees = null
            ),
            distanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = 5f,
                maxDropDistanceKm = 10f
            ),
            isAutoRejectBadOrdersEnabled = true,
            isAutoDeclineBadRidesEnabled = false
        )

        val rideInput = RideRuleInput(
            platform = RidePlatform.UBER,
            fareInRupees = 120f,
            pickupDistanceKm = 2.0f,
            pickupArea = "Indiranagar",
            dropDistanceKm = 8.0f,
            dropArea = "Whitefield"
        )

        val engine = RideRuleEngine()
        val result = engine.evaluateRide(
            input = rideInput,
            filterConfig = filterConfig,
            noGoAreas = emptyList(),
            goToGroups = emptyList()
        )

        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("ENABLED_FILTERS_NO_MATCH_RULE", result.appliedRule)
        assertTrue(result.reason.contains("below minimum"))
    }

    @Test
    fun `fare filter ignores rides below minimum fare threshold when auto reject is OFF`() {
        val filterConfig = RideFilterConfig(
            filterMode = FilterMode.FARE,
            fareFilterConfig = FareFilterConfig(
                minFareRupees = 150f,
                maxFareRupees = null
            ),
            isAutoRejectBadOrdersEnabled = false
        )

        val rideInput = RideRuleInput(
            platform = RidePlatform.UBER,
            fareInRupees = 120f,
            pickupDistanceKm = 2.0f,
            pickupArea = "Indiranagar",
            dropDistanceKm = 8.0f,
            dropArea = "Whitefield"
        )

        val engine = RideRuleEngine()
        val result = engine.evaluateRide(
            input = rideInput,
            filterConfig = filterConfig,
            noGoAreas = emptyList(),
            goToGroups = emptyList()
        )

        assertEquals(RuleDecision.IGNORE, result.decision)
    }

    @Test
    fun `no go area correctly applies reject action`() {
        val filterConfig = RideFilterConfig(
            isAutoRejectBadOrdersEnabled = true
        )
        val noGoAreas = listOf(
            NoGoArea(
                id = "1",
                name = "Silk Board",
                preferredAction = AreaAction.REJECT,
                isEnabled = true
            )
        )

        val rideInput = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 250f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Koramangala",
            dropDistanceKm = 5.0f,
            dropArea = "Silk Board"
        )

        val engine = RideRuleEngine()
        val result = engine.evaluateRide(
            input = rideInput,
            filterConfig = filterConfig,
            noGoAreas = noGoAreas,
            goToGroups = emptyList()
        )

        assertEquals(RuleDecision.REJECT, result.decision)
        assertEquals("NO_GO_AREA_RULE", result.appliedRule)
        assertTrue(result.reason.contains("Silk Board"))
    }
}
