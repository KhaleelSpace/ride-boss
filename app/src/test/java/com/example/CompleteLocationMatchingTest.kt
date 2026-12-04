package com.example

import com.example.model.DistanceFilterConfig
import com.example.model.FareFilterConfig
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RuleDecision
import com.example.rules.RideRuleEngine
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression: saved sub-areas must match complete DROP address segments only. */
class CompleteLocationMatchingTest {
    private val engine = RideRuleEngine()
    private val config = RideFilterConfig(
        fareFilterConfig = FareFilterConfig(minFareRupees = 50f),
        distanceFilterConfig = DistanceFilterConfig(5f, 30f),
        isAutoRejectBadOrdersEnabled = true,
        isBundleOrdersEnabled = true,
        isMultiStopOrdersEnabled = true
    )

    private fun offer(drop: String, pickup: String = "Abids") = RideRuleInput(
        platform = RidePlatform.RAPIDO, fareInRupees = 125f,
        pickupDistanceKm = 1f, pickupArea = pickup,
        dropDistanceKm = 3f, dropArea = drop
    )

    private fun checkBoth(saved: String, drop: String, match: Boolean) {
        val go = GoToGroup(id = "go", name = "Unrelated group title",
            areas = listOf(saved), isEnabled = true)
        val no = NoGoGroup(id = "no", name = "Unrelated group title",
            areas = listOf(saved), isEnabled = true)
        val goResult = engine.evaluateRide(offer(drop), config, goToGroups = listOf(go))
        val noResult = engine.evaluateRide(offer(drop), config, noGoAreas = listOf(no))
        assertEquals("GO TO: '$saved' vs '$drop'", if (match)
            "GO_TO_AREA_ACCEPT_RULE" else "GO_TO_AREA_MISMATCH_RULE", goResult.appliedRule)
        assertEquals("NO GO: '$saved' vs '$drop'", if (match)
            "NO_GO_AREA_RULE" else "STANDARD_ACCEPT_RULE", noResult.appliedRule)
        assertEquals(if (match) RuleDecision.REJECT else RuleDecision.ACCEPT, noResult.decision)
    }

    @Test fun distinctLongerLocationNamesNeverCauseFalseMatchesOnEitherSide() {
        checkBoth("Tank Bund", "Lower Tank Bund, Hyderabad", false)
        checkBoth("Ghansi Bazaar", "Begum Bazaar, Hyderabad", false)
        checkBoth("Srinagar Colony", "Sri Nagar Colony, Hyderabad", false)
        checkBoth("Sri Nagar Colony", "Srinagar Colony, Hyderabad", false)
        checkBoth("Raj Bhavan", "Raj Bhavan Road, Hyderabad", false)
        checkBoth("DD Colony", "Royal Colony, Hyderabad", false)
        checkBoth("Shaheen Nagar", "Humayun Nagar, Hyderabad", false)
        checkBoth("RTC X Roads", "RTC, Hyderabad", false)
        checkBoth("RTC X Roads", "RTC Road, Hyderabad", false)
        checkBoth("Lower Tank Bund", "Lower Tank Bund Road, Hyderabad", false)
    }

    @Test fun exactAddressSegmentsMatchBothSidesIncludingAllowedNearPrefix() {
        checkBoth("Lower Tank Bund", "Lower Tank Bund, Hyderabad", true)
        checkBoth("Srinagar Colony", "Srinagar Colony, Hyderabad", true)
        checkBoth("Sri Nagar Colony", "Sri Nagar Colony, Hyderabad", true)
        checkBoth("Raj Bhavan Road", "Raj Bhavan Road, Hyderabad", true)
        checkBoth("DD Colony", "DD Colony, Hyderabad", true)
        checkBoth("Shaheen Nagar", "Shaheen Nagar, Hyderabad", true)
        checkBoth("RTC X Roads", "Pickup label - RTC X Roads - Some Building, Hyderabad", true)
        checkBoth("Uppuguda Station Road", "Near Uppuguda Station Road, Hyderabad", true)
        checkBoth("Saleheen Colony", "SALEHEEN-COLONY, Hyderabad", true)
        checkBoth("Tank Bund", "tAnK... BUND; HYDERABAD", true)
        checkBoth("Koti", "Abids | Koti | Hyderabad", true)
        checkBoth("Ghansi Bazaar", "Ghansi Bazaar\nHyderabad", true)
        checkBoth("Koti", "Koti – Hyderabad", true)
    }

    @Test fun genericStreetAndLocationWordsAloneAreNeverMatches() {
        listOf("Road", "Roads", "Colony", "Nagar", "Station", "Gunj",
            "Bazar", "Bazaar", "Market", "Hills").forEach { word ->
            checkBoth(word, "$word, Hyderabad", false)
            checkBoth(word, "RTC X Roads, Hyderabad", false)
        }
    }

    @Test fun pickupOnlyAndGroupNameNeverTriggerAreaDecisions() {
        val go = GoToGroup("g", "Tank Bund", areas = listOf("Raj Bhavan Road"))
        val no = NoGoGroup("n", "Tank Bund", areas = listOf("Raj Bhavan Road"))
        val input = offer("Tank Bund, Hyderabad", pickup = "Raj Bhavan Road")
        assertEquals("GO_TO_AREA_MISMATCH_RULE",
            engine.evaluateRide(input, config, goToGroups = listOf(go)).appliedRule)
        assertEquals("STANDARD_ACCEPT_RULE",
            engine.evaluateRide(input, config, noGoAreas = listOf(no)).appliedRule)
        checkBoth("Raj Bhavan Road", "Tank Bund, Hyderabad", false)
    }

    @Test fun noGoAlwaysWinsIfBothSidesHaveDifferentExactDestinationSegments() {
        val go = GoToGroup("g", "Preferred", areas = listOf("Tank Bund"))
        val no = NoGoGroup("n", "Blocked", areas = listOf("Lower Tank Bund"))
        val both = offer("Tank Bund, Lower Tank Bund, Hyderabad")
        assertEquals("NO_GO_AREA_RULE",
            engine.evaluateRide(both, config, noGoAreas = listOf(no),
                goToGroups = listOf(go)).appliedRule)
        assertEquals(RuleDecision.REJECT,
            engine.evaluateRide(both, config, noGoAreas = listOf(no),
                goToGroups = listOf(go)).decision)
    }

    @Test fun bundleAndMultiStopUseIdenticalCorrectedDropMatching() {
        val no = NoGoGroup("n", "Blocked", areas = listOf("Tank Bund"))
        val go = GoToGroup("g", "Preferred", areas = listOf("Lower Tank Bund"))
        val base = offer("Lower Tank Bund, Hyderabad", pickup = "Tank Bund")
        listOf(base.copy(isBundleOrder = true), base.copy(isMultiStopOrder = true),
            base.copy(isBundleOrder = true, isMultiStopOrder = true)).forEach { offer ->
            assertEquals("GO_TO_AREA_ACCEPT_RULE",
                engine.evaluateRide(offer, config, noGoAreas = listOf(no),
                    goToGroups = listOf(go)).appliedRule)
            assertEquals("NO_GO_AREA_RULE",
                engine.evaluateRide(offer.copy(dropArea = "Tank Bund, Hyderabad"),
                    config, noGoAreas = listOf(no), goToGroups = listOf(go)).appliedRule)
        }
    }

    @Test fun guardAgainstReturnOfWordBoundarySubstringOrReverseContainment() {
        fun source(path: String) = listOf(File("src/main/java/com/example/" + path),
            File("app/src/main/java/com/example/" + path)).first { it.isFile }.readText()
        val ruleEngine = source("rules/RideRuleEngine.kt")
        val matcher = source("rules/CompleteLocationMatcher.kt")
        assertFalse(ruleEngine.contains("paddedDrop.contains"))
        assertFalse(ruleEngine.contains("matchesConfiguredSubArea("))
        assertFalse(matcher.contains("segments.any"))
        assertFalse(matcher.contains("target.contains"))
        assertFalse(matcher.contains("contains(target)"))
        assertTrue(matcher.contains("return target in segments"))
        assertTrue(ruleEngine.contains("CompleteLocationMatcher.matches(dropSegments, subArea)"))
        assertTrue(ruleEngine.contains("CompleteLocationMatcher.destinationSegments(input.dropArea)"))
        // Pickup exclusions are separate from the ordinary DROP/GO TO matching.
        val normalDropRules = ruleEngine.substringAfter("private fun evaluateRideRules(")
        assertFalse(normalDropRules.contains("destinationSegments(input.pickupArea)"))
        assertTrue(ruleEngine.contains("destinationSegments(input.pickupArea)"))
    }
}
