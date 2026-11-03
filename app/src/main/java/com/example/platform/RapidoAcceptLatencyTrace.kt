package com.example.platform

import android.util.Log

/**
 * Monotonic event-to-first-Accept diagnostic. Sampling timestamps does not sleep,
 * perform storage I/O or format/log messages until AFTER an action dispatch.
 * On-device RideBossAcceptTrace lines are the only source of real-world timings.
 */
class RapidoAcceptLatencyTrace(
    val eventReceivedNs: Long,
    var rootAcquiredNs: Long = 0,
    var cardDiscoveredNs: Long = 0,
    var parsedNs: Long = 0,
    var ruleEvaluatedNs: Long = 0,
    var identityVerifiedNs: Long = 0,
    var ctaFoundNs: Long = 0,
    var dispatchedNs: Long = 0,
    var wholeWindowCardScans: Int = 0,
    var cardCount: Int = 0,
    var activeRideWindowScans: Int = 0,
    var cardVerificationPasses: Int = 0
) {
    private fun elapsed(from: Long, to: Long): String =
        if (from <= 0 || to <= 0 || to < from) "n/a"
        else ((to - from) / 1_000_000.0).toString()

    /** Deterministic harness accessor; no system clock or Android I/O. */
    fun eventToDispatchNs(): Long? =
        if (eventReceivedNs > 0L && dispatchedNs >= eventReceivedNs)
            dispatchedNs - eventReceivedNs else null

    fun logAfterDispatch(succeeded: Boolean) {
        // Stage stamps are captured in-memory; formatting is post-dispatch only.
        Log.i("RideBossAcceptTrace",
            "LATENCY_MONOTONIC_MS dispatched=" + succeeded +
            " eventToRoot=" + elapsed(eventReceivedNs, rootAcquiredNs) +
            " rootToDiscovery=" + elapsed(rootAcquiredNs, cardDiscoveredNs) +
            " discoveryToParse=" + elapsed(cardDiscoveredNs, parsedNs) +
            " parseToRules=" + elapsed(parsedNs, ruleEvaluatedNs) +
            " rulesToIdentity=" + elapsed(ruleEvaluatedNs, identityVerifiedNs) +
            " identityToCTA=" + elapsed(identityVerifiedNs, ctaFoundNs) +
            " ctaToDispatch=" + elapsed(ctaFoundNs, dispatchedNs) +
            " eventToDispatch=" + elapsed(eventReceivedNs, dispatchedNs) +
            " cardDiscoveryWindowScans=" + wholeWindowCardScans +
            " activeRideWindowScans=" + activeRideWindowScans +
            " totalFullWindowTraversals=" + (wholeWindowCardScans + activeRideWindowScans) +
            " verifiedCardParses=" + cardVerificationPasses +
            " parsedCards=" + cardCount)
    }
}
