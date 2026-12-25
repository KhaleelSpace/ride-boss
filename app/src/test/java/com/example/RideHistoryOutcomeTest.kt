package com.example

import com.example.model.RideHistoryOutcome
import com.example.model.classifyRideHistoryOutcome
import com.example.model.isIgnoredRideHistoryRecord
import org.junit.Assert.assertEquals
import org.junit.Test

class RideHistoryOutcomeTest {

    @Test
    fun acceptedRecords_areAccepted() {
        assertEquals(
            RideHistoryOutcome.ACCEPTED,
            classifyRideHistoryOutcome("SUCCESS-ACCEPTED", "Ride accepted")
        )
    }

    @Test
    fun legacyNoGoWithoutChosenActionIsFiltered_butDispatchedRejectIsRejected() {
        assertEquals(
            RideHistoryOutcome.FILTERED,
            classifyRideHistoryOutcome("IGNORED", "Matched Danger / NO GO Drop Area: 'Blocked Areas'")
        )
        assertEquals(
            RideHistoryOutcome.REJECTED,
            classifyRideHistoryOutcome("REJECTED", "Pickup distance exceeds active filter")
        )
    }

    @Test
    fun acceptTimeoutAndLegacyMatchingIgnored_areNotConfirmed() {
        assertEquals(
            RideHistoryOutcome.NOT_CONFIRMED,
            classifyRideHistoryOutcome("ACCEPT DECISION", "Accept not confirmed within 15s")
        )
        assertEquals(
            RideHistoryOutcome.NOT_CONFIRMED,
            classifyRideHistoryOutcome("IGNORED", "Ride meets active Both Fare & Distance filter criteria")
        )
    }

    @Test
    fun notConfirmedOutcomesAreExcludedFromIgnoredHistoryCategory() {
        val notConfirmedRecords = listOf(
            "ACCEPT DECISION" to "Accept result waiting for confirmation",
            "REJECT PENDING" to "Reject dispatched; waiting for Rapido",
            "REJECT FAILED" to "No positive rejection result observed",
            "IGNORED" to "Ride meets active fare and distance criteria"
        )

        notConfirmedRecords.forEach { (decision, reason) ->
            assertEquals(
                RideHistoryOutcome.NOT_CONFIRMED,
                classifyRideHistoryOutcome(decision, reason)
            )
            org.junit.Assert.assertFalse(
                "Not Confirmed must not also appear under Ignored: $decision",
                isIgnoredRideHistoryRecord(decision, reason)
            )
        }

        assertEquals(true, isIgnoredRideHistoryRecord("IGNORED", "Fare below minimum"))
        assertEquals(true, isIgnoredRideHistoryRecord("SKIPPED", "Bundle Orders OFF"))
    }

    @Test
    fun enabledBundleThatFailsNoGo_isFiltered() {
        assertEquals(
            RideHistoryOutcome.FILTERED,
            classifyRideHistoryOutcome(
                decision = "IGNORED",
                reason = "Matched Danger / NO GO Drop Area: CENTRAL / OLD CITY",
                isBundleOrder = true
            )
        )
    }

    @Test
    fun successfullyRejectedBundle_isMarkedRejectedOnItsCard() {
        assertEquals(
            RideHistoryOutcome.REJECTED,
            classifyRideHistoryOutcome(
                decision = "REJECTED",
                reason = "Pickup distance exceeds active filter",
                isBundleOrder = true
            )
        )
    }

    @Test
    fun confirmedRejectIsRejectedButDispatchPendingAndFailureAreNotConfirmed() {
        assertEquals(RideHistoryOutcome.REJECTED,
            classifyRideHistoryOutcome("SUCCESS-REJECTED", "Order rejected successfully"))
        assertEquals(RideHistoryOutcome.NOT_CONFIRMED,
            classifyRideHistoryOutcome("REJECT PENDING", "Reject click dispatched; waiting for Rapido"))
        assertEquals(RideHistoryOutcome.NOT_CONFIRMED,
            classifyRideHistoryOutcome("REJECT FAILED", "No positive rejection result observed"))
    }

    @Test
    fun legacyIgnoreAndSkipShareOneSkippedHistoryOutcome() {
        assertEquals(
            RideHistoryOutcome.SKIPPED,
            classifyRideHistoryOutcome("SKIPPED", "Matched Danger / NO GO Drop Area: 'Blocked Areas' • Skip")
        )
        assertEquals(
            RideHistoryOutcome.SKIPPED,
            classifyRideHistoryOutcome("IGNORED", "Matched Danger / NO GO Drop Area: 'Blocked Areas' • Ignore")
        )
        assertEquals(
            RideHistoryOutcome.SKIPPED,
            classifyRideHistoryOutcome("IGNORED", "No supported action was taken")
        )
    }

    @Test
    fun distinctBundleAndMultiStopDisabledReasons_areSkipped() {
        assertEquals(RideHistoryOutcome.SKIPPED,
            classifyRideHistoryOutcome("IGNORED", "Bundle Orders OFF"))
        assertEquals(RideHistoryOutcome.SKIPPED,
            classifyRideHistoryOutcome("IGNORED", "Multi-Stop Orders OFF"))
        assertEquals(RideHistoryOutcome.SKIPPED,
            classifyRideHistoryOutcome("IGNORED", "Bundle / 1 Stop disabled"))
    }

    @Test
    fun enabledMultiStopFareFailures_areFiltered_notSkipped() {
        assertEquals(RideHistoryOutcome.FILTERED,
            classifyRideHistoryOutcome("IGNORED", "Multi-Stop ride • Fare below minimum"))
        assertEquals(RideHistoryOutcome.NOT_CONFIRMED,
            classifyRideHistoryOutcome("ACCEPT DECISION", "Multi-Stop ride • matching order"))
        assertEquals(RideHistoryOutcome.ACCEPTED,
            classifyRideHistoryOutcome("SUCCESS-ACCEPTED", "Bundle ride + Multi-Stop ride • matched filter"))
    }
}
