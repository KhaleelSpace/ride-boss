package com.example

import com.example.model.*
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class SmartOrderSkipTrackerTest {

    private fun offer(
        fare: Float = 80f,
        base: Float? = 50f,
        tip: Float? = 30f,
        pickup: Float? = 0.2f,
        drop: Float? = 7f,
        detectedTimestamp: Long = 0L,
        bundle: Boolean = false,
        multiStop: Boolean = false,
        platform: RidePlatform = RidePlatform.RAPIDO
    ) = RideRuleInput(
        platform = platform,
        fareInRupees = fare,
        pickupDistanceKm = pickup,
        dropDistanceKm = drop,
        baseFareInRupees = base,
        tipFareInRupees = tip,
        extraAmountInRupees = tip,
        detectedTimestamp = detectedTimestamp,
        pickupArea = "Pickup",
        dropArea = "Drop",
        bookingId = "SMART_TEST",
        isBundleOrder = bundle,
        isMultiStopOrder = multiStop
    )

    private fun config(
        smart: Boolean = true,
        bundle: Boolean = true,
        multi: Boolean = true,
        autoReject: Boolean = false
    ) = RideFilterConfig(
        isSmartOrderAcceptEnabled = smart,
        isBundleOrdersEnabled = bundle,
        isMultiStopOrdersEnabled = multi,
        isAutoDeclineBadRidesEnabled = autoReject
    )

    private fun result(
        decision: RuleDecision,
        matchedWord: String? = null
    ) = RideRuleResult(
        decision = decision,
        reason = "Test rule result",
        appliedRule = "TEST",
        processingTimeMs = 0L,
        matchedWord = matchedWord
    )

    private fun evaluate(
        tracker: SmartOrderSkipTracker,
        input: RideRuleInput,
        decision: RuleDecision = RuleDecision.ACCEPT,
        cfg: RideFilterConfig = config(),
        live: Boolean = true,
        autoAccept: Boolean = true,
        matchedWord: String? = null
    ) = tracker.evaluateIfEligible(input, result(decision, matchedWord), cfg, live, autoAccept)

    private fun target() = offer(133f, 93f, 40f, 0.2f, 3.5f)
    private fun belowTarget() = offer(106f, 95f, 11f, 0.8f, 7.7f)
    private fun middle() = offer(115f, 111f, 4f, 0.6f, 6.7f)
    private fun low() = offer(40f, 30f, 0f, 5f, 15f)
    private fun missing() = offer(98f, null, null, 0.2f, 5.6f)

    @Test
    fun repeatedEligibleSkipsNeverEnableFallbackAcceptance() {
        val tracker = SmartOrderSkipTracker()
        repeat(5) {
            assertEquals(
                SmartOrderDecision.SKIP_WAITING_FOR_BETTER,
                evaluate(tracker, offer())?.decision
            )
        }
        repeat(5) {
            assertEquals(
                SmartOrderDecision.SKIP_WAITING_FOR_BETTER,
                evaluate(tracker, belowTarget())?.decision
            )
        }
    }

    @Test
    fun targetAcceptResetsSkipStreak() {
        val tracker = SmartOrderSkipTracker()
        assertEquals(SmartOrderDecision.SKIP_WAITING_FOR_BETTER, evaluate(tracker, offer())?.decision)
        assertEquals(SmartOrderDecision.ACCEPT_TARGET, evaluate(tracker, target())?.decision)
        assertEquals(SmartOrderDecision.SKIP_WAITING_FOR_BETTER, evaluate(tracker, offer())?.decision)
    }

    @Test
    fun scoresFromFiftyToSeventyNineAlwaysWaitForTarget() {
        val tracker = SmartOrderSkipTracker()
        repeat(5) {
            assertEquals(
                SmartOrderDecision.SKIP_WAITING_FOR_BETTER,
                evaluate(tracker, middle())?.decision
            )
        }
    }

    @Test
    fun belowSafetyFloorNeverAccepts() {
        val tracker = SmartOrderSkipTracker()
        repeat(6) {
            assertEquals(
                SmartOrderDecision.SKIP_SAFETY_FLOOR,
                evaluate(tracker, low())?.decision
            )
        }
    }

    @Test
    fun missingRequiredDataFailsClosedAndDoesNotUnlockFallback() {
        val tracker = SmartOrderSkipTracker()
        repeat(5) {
            assertEquals(
                SmartOrderDecision.SKIP_MISSING_DATA,
                evaluate(tracker, missing())?.decision
            )
        }
        assertEquals(
            SmartOrderDecision.SKIP_WAITING_FOR_BETTER,
            evaluate(tracker, belowTarget())?.decision
        )
    }

    @Test
    fun autoRejectOrderDoesNotEnterSmartScoring() {
        val tracker = SmartOrderSkipTracker()
        repeat(2) { evaluate(tracker, offer()) }

        assertNull(
            evaluate(
                tracker,
                offer(),
                RuleDecision.REJECT,
                config(autoReject = true)
            )
        )

        assertEquals(
            SmartOrderDecision.SKIP_WAITING_FOR_BETTER,
            evaluate(tracker, belowTarget())?.decision
        )
    }

    @Test
    fun autoRejectOnStillAllowsAnOtherwiseEligibleAcceptToBeScored() {
        val tracker = SmartOrderSkipTracker()
        assertEquals(
            SmartOrderDecision.SKIP_WAITING_FOR_BETTER,
            evaluate(tracker, offer(), cfg = config(autoReject = true))?.decision
        )
    }

    @Test
    fun bundleAndMultiStopOffOrdersAreExcluded() {
        val tracker = SmartOrderSkipTracker()
        assertNull(evaluate(tracker, offer(bundle = true), cfg = config(bundle = false)))
        assertNull(evaluate(tracker, offer(multiStop = true), cfg = config(multi = false)))
        assertEquals(
            SmartOrderDecision.SKIP_WAITING_FOR_BETTER,
            evaluate(tracker, offer())?.decision
        )
    }

    @Test
    fun enabledBundleAndMultiStopOrdersCanBeScored() {
        val tracker = SmartOrderSkipTracker()
        assertEquals(
            SmartOrderDecision.SKIP_WAITING_FOR_BETTER,
            evaluate(tracker, offer(bundle = true))?.decision
        )
        assertEquals(
            SmartOrderDecision.SKIP_WAITING_FOR_BETTER,
            evaluate(tracker, offer(multiStop = true))?.decision
        )
    }

    @Test
    fun nonLiveOtherPlatformSmartOffAndAutoAcceptOffAreExcluded() {
        val tracker = SmartOrderSkipTracker()
        assertNull(evaluate(tracker, offer(), live = false))
        assertNull(evaluate(tracker, offer(platform = RidePlatform.OLA)))
        assertNull(evaluate(tracker, offer(), cfg = config(smart = false)))
        assertNull(evaluate(tracker, offer(), autoAccept = false))
    }

    @Test
    fun acceptedExactGoToMatchReceivesFifteenPointBonus() {
        val tracker = SmartOrderSkipTracker()
        val evaluation = evaluate(
            tracker,
            offer(
                fare = 140f,
                base = 118f,
                tip = 22f,
                pickup = 0.4f,
                drop = 7.3f,
                detectedTimestamp = Instant.parse("2026-12-19T06:30:00Z").toEpochMilli()
            ),
            matchedWord = "Abids"
        )

        val actual = requireNotNull(evaluation)
        val score = requireNotNull(actual.score)

        assertEquals(87, score.scoreBeforeGoToBonus)
        assertEquals(15f, score.goToMatchBonusPoints, 0.001f)
        assertEquals(100, score.score)
        assertEquals(SmartOrderDecision.ACCEPT_TARGET, actual.decision)
    }

    @Test
    fun acceptedOfferWithoutExactGoToMatchGetsNoBonus() {
        val tracker = SmartOrderSkipTracker()
        val evaluation = evaluate(
            tracker,
            offer(
                fare = 140f,
                base = 118f,
                tip = 22f,
                pickup = 0.4f,
                drop = 7.3f,
                detectedTimestamp = Instant.parse("2026-12-19T06:30:00Z").toEpochMilli()
            )
        )

        val actual = requireNotNull(evaluation)
        val score = requireNotNull(actual.score)

        assertEquals(87, score.scoreBeforeGoToBonus)
        assertEquals(0f, score.goToMatchBonusPoints, 0.001f)
        assertEquals(87, score.score)
        assertEquals(SmartOrderDecision.ACCEPT_TARGET, actual.decision)
    }

    @Test
    fun explicitResetDoesNotChangeTheEightyPointTarget() {
        val tracker = SmartOrderSkipTracker()
        repeat(3) { evaluate(tracker, offer()) }
        tracker.reset()
        assertEquals(
            SmartOrderDecision.SKIP_WAITING_FOR_BETTER,
            evaluate(tracker, belowTarget())?.decision
        )
    }
}