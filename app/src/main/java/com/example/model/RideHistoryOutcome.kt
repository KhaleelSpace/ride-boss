package com.example.model

enum class RideHistoryOutcome(val label: String) {
    ACCEPTED("Accepted"),
    REJECTED("Rejected"),
    FILTERED("Filtered"),
    NOT_CONFIRMED("Not Confirmed"),
    SKIPPED("Skipped"),
    OBSERVED("Observed")
}

/**
 * Four customer-facing History buckets:
 * Accepted; Filtered (including successfully rejected offers); Not Confirmed; Skipped.
 *
 * REJECTED remains distinct on an individual ride card. Its count is included in
 * the Filtered summary/chip. Legacy Ignore records are mapped to Skipped.
 */
fun classifyRideHistoryOutcome(
    decision: String,
    reason: String = "",
    isBundleOrder: Boolean = false
): RideHistoryOutcome {
    val d = decision.trim().uppercase()
    val r = reason.trim().uppercase()

    if (d == "UBER_OBSERVED") return RideHistoryOutcome.OBSERVED

    if (
        d == "ACCEPTED" ||
        d == "ACCEPT_CONFIRMED" ||
        d == "SUCCESS — ACCEPTED" ||
        d == "SUCCESS-ACCEPTED" ||
        d.contains("SUCCESS-ACCEPTED")
    ) {
        return RideHistoryOutcome.ACCEPTED
    }

    if (
        d == "SUCCESS-REJECTED" ||
        d == "REJECT_CONFIRMED" ||
        d == "REJECTED" ||
        d == "RAPIDO REJECTED" ||
        d == "MANUAL REJECTED"
    ) {
        return RideHistoryOutcome.REJECTED
    }

    if (
        d == "DRIVER REVIEW REQUIRED" ||
        d == "ACCEPT DECISION" ||
        d == "ACCEPT PENDING" ||
        d == "ACCEPT_FAILED" ||
        d == "TAKEN_BY_ANOTHER" ||
        d.contains("TAKEN BY ANOTHER") ||
        d == "REJECT PENDING" ||
        d == "REJECT FAILED" ||
        d == "REJECT DECISION" ||
        r.contains("ACCEPT NOT CONFIRMED") ||
        r.contains("REJECT NOT CONFIRMED") ||
        r.contains("FINAL RESULT NOT CONFIRMED") ||
        (d.startsWith("IGNORE") && (
            r.contains("RIDE MEETS ACTIVE") ||
                r.contains("MEETS ACTIVE") ||
                r.contains("MATCHING RIDE")
            ))
    ) {
        return RideHistoryOutcome.NOT_CONFIRMED
    }

    if (
        d == "SKIPPED" ||
        d.startsWith("SKIP") ||
        // Previous app versions persisted NO GO Ignore as IGNORED • Ignore.
        (d == "IGNORED" && r.endsWith("• IGNORE")) ||
        r.contains("BUNDLE ORDER") ||
        r.contains("BUNDLE / 1 STOP") ||
        r.contains("MULTI-STOP ORDERS OFF") ||
        r.contains("UNSUPPORTED") ||
        r.contains("NOT SUPPORTED") ||
        r.contains("PLATFORM DISABLED") ||
        r.contains("AUTOMATION OFF") ||
        r.contains("AUTO-ACCEPT DISABLED")
    ) {
        return RideHistoryOutcome.SKIPPED
    }

    if (
        d == "AREA_FILTERED" ||
        d == "AREA FILTERED" ||
        d == "FILTERED" ||
        d.contains("FILTER") ||
        d.contains("FAIL") ||
        r.contains("NO GO") ||
        r.contains("DOES NOT MATCH ANY ENABLED GO TO AREA") ||
        r.contains("FARE") ||
        r.contains("PICKUP") ||
        r.contains("DROP") ||
        r.contains("DISTANCE")
    ) {
        return RideHistoryOutcome.FILTERED
    }

    // Remaining legacy Ignore outcomes have no separate action category; show as Skipped.
    return RideHistoryOutcome.SKIPPED
}

/** Orders whose result was missed or could not be confirmed as an accepted action. */
fun isMissedRideHistoryDecision(decision: String): Boolean {
    val value = decision.trim()
    return value.equals("ACCEPT DECISION", ignoreCase = true) ||
        value.equals("ACCEPT_FAILED", ignoreCase = true) ||
        value.equals("TAKEN_BY_ANOTHER", ignoreCase = true) ||
        value.contains("TAKEN BY ANOTHER", ignoreCase = true)
}

/**
 * Ignored is the remaining non-completed category:
 * filtered, skipped, and not-confirmed records which are not classified as Missed.
 */
fun isIgnoredRideHistoryRecord(
    decision: String,
    reason: String = "",
    isBundleOrder: Boolean = false
): Boolean {
    val outcome = classifyRideHistoryOutcome(decision, reason, isBundleOrder)
    return outcome != RideHistoryOutcome.ACCEPTED &&
        outcome != RideHistoryOutcome.REJECTED &&
        outcome != RideHistoryOutcome.OBSERVED &&
        !isMissedRideHistoryDecision(decision)
}