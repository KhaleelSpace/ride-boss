package com.example.model

import com.squareup.moshi.JsonClass

/**
 * One independent Time-Based Order Filter.
 * All three criteria must be present for a rule to match.
 * Enabled rules are OR alternatives; criteria inside one rule use AND.
 */
@JsonClass(generateAdapter = true)
data class TimeBasedOrderFilter(
    val id: String,
    val enabled: Boolean = false,
    val minFareRupees: Float? = null,
    val maxPickupKm: Float? = null,
    val maxDropTimeMinutes: Float? = null
) {
    fun isValidForStorage(): Boolean =
        id.isNotBlank() &&
            listOfNotNull(minFareRupees, maxPickupKm, maxDropTimeMinutes)
                .all { it.isFinite() && it >= 0f }

    fun isComplete(): Boolean =
        isValidForStorage() &&
            minFareRupees != null &&
            maxPickupKm != null &&
            maxDropTimeMinutes != null

    fun matches(fare: Float, pickupKm: Float, dropMinutes: Float): Boolean =
        enabled && isComplete() &&
            fare.isFinite() && pickupKm.isFinite() && dropMinutes.isFinite() &&
            fare >= minFareRupees!! &&
            pickupKm <= maxPickupKm!! &&
            dropMinutes <= maxDropTimeMinutes!!
}
/**
 * Conservative drop-time estimate shared by Rapido notifications, History and
 * Time-Based Filters. This is distance-based, not a traffic-aware route ETA.
 */
object TimeBasedDropTimeEstimator {
    const val BUFFER_MINUTES = 5

    fun estimateMinutes(dropDistanceKm: Float?): Int? {
        val distance = dropDistanceKm ?: return null
        if (!distance.isFinite() || distance < 0f) return null
        // Existing estimate: 3 min/km + 5 min allowance. Add a 5-minute real-world buffer.
        val minutes = kotlin.math.ceil(3.0 * distance.toDouble() + 5.0 + BUFFER_MINUTES)
        if (!minutes.isFinite() || minutes > Int.MAX_VALUE.toDouble()) return null
        return minutes.toInt()
    }
}

/** Shared storage and UI limit for independent Time-Based filter rows. */
object TimeBasedOrderFilterLimits {
    const val MAX_FILTERS = 10
}

data class TimeBasedFilterHistoryDetail(
    val matched: Boolean,
    val rowNumber: Int,
    val message: String
)

/** Evaluates AND within a row and OR across enabled rows, retaining the closest row for History. */
object TimeBasedFilterHistoryDiagnosticBuilder {
    fun evaluate(
        filters: List<TimeBasedOrderFilter>,
        fareRupees: Float?,
        pickupKm: Float?,
        dropMinutes: Float?
    ): TimeBasedFilterHistoryDetail? {
        val activeRows = filters.withIndex()
            .filter { it.value.enabled && it.value.isComplete() }
        if (activeRows.isEmpty()) return null

        val fare = fareRupees?.takeIf { it.isFinite() && it > 0f }
        val pickup = pickupKm?.takeIf { it.isFinite() && it >= 0f }
        val drop = dropMinutes?.takeIf { it.isFinite() && it >= 0f }

        fun passes(row: TimeBasedOrderFilter): Boolean =
            fare != null && pickup != null && drop != null &&
                fare >= row.minFareRupees!! &&
                pickup <= row.maxPickupKm!! &&
                drop <= row.maxDropTimeMinutes!!

        fun score(row: TimeBasedOrderFilter): Int {
            var points = 0
            if (fare != null && fare >= row.minFareRupees!!) points++
            if (pickup != null && pickup <= row.maxPickupKm!!) points++
            if (drop != null && drop <= row.maxDropTimeMinutes!!) points++
            return points
        }

        val matchedRow = activeRows.firstOrNull { passes(it.value) }
        val selected = matchedRow ?: activeRows.sortedWith(
            compareByDescending<IndexedValue<TimeBasedOrderFilter>> { score(it.value) }
                .thenBy { it.index }
        ).first()

        val row = selected.value
        val farePass = fare != null && fare >= row.minFareRupees!!
        val pickupPass = pickup != null && pickup <= row.maxPickupKm!!
        val dropPass = drop != null && drop <= row.maxDropTimeMinutes!!
        val matched = matchedRow != null

        fun number(value: Float?): String =
            value?.let {
                String.format(java.util.Locale.US, "%.2f", it)
                    .trimEnd('0').trimEnd('.')
            } ?: "N/A"

        val fareActual = fare?.let { "${number(it)}" } ?: "N/A"
        val fareLimit = "${number(row.minFareRupees)}"
        val message =
            "TIME-BASED FILTER ${selected.index + 1} ${if (matched) "MATCHED" else "NOT MATCHED"}" +
                " | Fare $fareActual/$fareLimit ${if (farePass) "PASS" else "FAIL"}" +
                " | Pickup ${number(pickup)}/${number(row.maxPickupKm)} km ${if (pickupPass) "PASS" else "FAIL"}" +
                " | Drop ${number(drop)}/${number(row.maxDropTimeMinutes)} min ${if (dropPass) "PASS" else "FAIL"}"

        return TimeBasedFilterHistoryDetail(matched, selected.index + 1, message)
    }
}


/**
 * Combines Time-Based Filters with the existing Main/Multiple/Extra filter families.
 * Those families remain OR alternatives; Time-Based can rescue only an ordinary
 * Home-filter miss, never an area, platform, ride-type, pickup, or safety veto.
 */
object TimeBasedFilterDecisionPolicy {
    private val rescuableHomeFilterMisses = setOf(
        "NO_HOME_FILTERS_ENABLED_RULE",
        "NO_ACTIVE_GLOBAL_FILTER_CRITERIA_RULE",
        "ENABLED_FILTERS_NO_MATCH_RULE"
    )

    fun applyAsAlternative(
        current: RideRuleResult,
        detail: TimeBasedFilterHistoryDetail
    ): RideRuleResult {
        val diagnostic = detail.message
        if (current.decision == RuleDecision.ACCEPT) {
            return current.copy(
                reason = listOf(current.reason, diagnostic)
                    .filter { it.isNotBlank() }
                    .joinToString(" | ")
            )
        }
        if (!detail.matched || current.appliedRule !in rescuableHomeFilterMisses) {
            return current
        }
        return current.copy(
            decision = RuleDecision.ACCEPT,
            reason = "Matched Time-Based Filter ${detail.rowNumber} • $diagnostic",
            appliedRule = "TIME_BASED_FILTER_ACCEPT_RULE"
        )
    }

    /**
     * Exclusive mode: Time-Based rows replace Main/Multiple/Extra matching.
     * Safety and area decisions are never converted into an acceptance.
     */
    fun applyExclusive(
        current: RideRuleResult,
        detail: TimeBasedFilterHistoryDetail
    ): RideRuleResult {
        val diagnostic = detail.message
        val areaOrSafetyDecision =
            current.appliedRule.contains("NO_GO", ignoreCase = true) ||
                current.appliedRule.contains("GO_TO", ignoreCase = true) ||
                current.appliedRule.contains("PICKUP_REJECT", ignoreCase = true) ||
                current.appliedRule.contains("PICKUP_GUARD", ignoreCase = true) ||
                current.appliedRule.startsWith("ADMIN_FLEX") ||
                current.appliedRule.startsWith("FASTEST_MODE")
        if (areaOrSafetyDecision) {
            return current.copy(
                reason = listOf(current.reason, diagnostic).filter { it.isNotBlank() }.joinToString(" | ")
            )
        }
        if (detail.matched) {
            return current.copy(
                decision = RuleDecision.ACCEPT,
                reason = "Matched Time-Based Filter ${detail.rowNumber} • $diagnostic",
                appliedRule = "TIME_BASED_FILTER_ACCEPT_RULE"
            )
        }
        return current.copy(
            reason = "No enabled Time-Based Filter matched • $diagnostic",
            appliedRule = "TIME_BASED_FILTER_NO_MATCH_RULE"
        )
    }
}
