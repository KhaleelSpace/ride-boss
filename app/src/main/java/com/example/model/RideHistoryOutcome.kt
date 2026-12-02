package com.example.model

enum class RideHistoryOutcome(val label: String) {
    ACCEPTED("Accepted"),
    REJECTED("Rejected"),
    FILTERED("Filtered"),
    NOT_CONFIRMED("Not Confirmed"),
    SKIPPED("Skipped")
}

fun classifyRideHistoryOutcome(
    decision: String,
    reason: String = "",
    isBundleOrder: Boolean = false
): RideHistoryOutcome {
    val d = decision.trim().uppercase()
    val r = reason.trim().uppercase()

    if (d == "SUCCESS-REJECTED" || d == "REJECT_CONFIRMED") {
        return RideHistoryOutcome.REJECTED
    }

    if (
        d == "ACCEPTED" ||
        d == "ACCEPT_CONFIRMED" ||
        d == "SUCCESS — ACCEPTED" ||
        d == "SUCCESS-ACCEPTED" ||
        d.contains("SUCCESS")
    ) {
        return RideHistoryOutcome.ACCEPTED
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
        d.startsWith("SKIP") ||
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
        d == "REJECTED" || // Older click-level records remain classified as filtered for compatibility.
        d == "RAPIDO REJECTED" ||
        d == "MANUAL REJECTED" ||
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

    return RideHistoryOutcome.SKIPPED
}
