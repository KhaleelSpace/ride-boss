package com.example.model

enum class RideHistoryOutcome(val label: String) {
    ACCEPTED("Accepted"),
    REJECTED("Rejected"),
    FILTERED("Filtered"),
    NOT_CONFIRMED("Not Confirmed"),
    SKIPPED("Skipped"),
    IGNORED("Ignored")
}

/**
 * Maps the persisted decision plus reason to one mutually-exclusive History outcome.
 *
 * REJECTED means the Reject action was dispatched successfully; REJECT FAILED /
 * REJECT DECISION remain Not Confirmed. SKIPPED is an explicit skip/system skip,
 * while IGNORED means no action was requested. Legacy NO GO records without an
 * explicit IGNORE marker remain Filtered for backward compatibility.
 */
fun classifyRideHistoryOutcome(
    decision: String,
    reason: String = "",
    isBundleOrder: Boolean = false
): RideHistoryOutcome {
    val d = decision.trim().uppercase()
    val r = reason.trim().uppercase()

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

    // New explicit NO GO IGNORE records carry the chosen action in their reason.
    // Older NO GO records have no such marker and retain their historical Filtered label.
    if (
        d == "IGNORED" &&
        (r.endsWith("• IGNORE") || r.endsWith("ACTION: IGNORE"))
    ) {
        return RideHistoryOutcome.IGNORED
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

    if (d == "IGNORED" || d.startsWith("IGNORE")) {
        return RideHistoryOutcome.IGNORED
    }

    // Unknown legacy decisions are more accurately "Ignored" than "Skipped".
    return RideHistoryOutcome.IGNORED
}
