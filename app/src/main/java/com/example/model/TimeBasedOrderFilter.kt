package com.example.model

import com.squareup.moshi.JsonClass
import java.util.Calendar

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
    const val AVERAGE_SPEED_KMH = 20f
    const val BUFFER_MINUTES = 5
    const val MAX_DISTANCE_KM = 200f
    const val NIGHT_MINIMUM_MINUTES = 7

    private const val BUFFER_WINDOW_START_MINUTE_OF_DAY = 22 * 60
    private const val BUFFER_WINDOW_END_MINUTE_OF_DAY = 13 * 60
    private const val NIGHT_MINIMUM_START_MINUTE_OF_DAY = 22 * 60
    private const val NIGHT_MINIMUM_END_MINUTE_OF_DAY = 13 * 60

    /**
     * Estimates with the device's current local time.
     * The five-minute allowance applies from 10:00 PM (inclusive) until 1:00 PM (exclusive) the next day.
     */
    fun estimateMinutes(dropDistanceKm: Float?): Int? {
        val now = Calendar.getInstance()
        return estimateMinutes(
            dropDistanceKm = dropDistanceKm,
            hourOfDay = now.get(Calendar.HOUR_OF_DAY),
            minute = now.get(Calendar.MINUTE)
        )
    }

    /**
     * Estimates using the order's saved timestamp, interpreted in the device's local timezone.
     * History uses this overload so older records never change when the user opens History later.
     */
    fun estimateMinutesAt(dropDistanceKm: Float?, timestampMillis: Long): Int? {
        val orderTime = Calendar.getInstance().apply { timeInMillis = timestampMillis }
        return estimateMinutes(
            dropDistanceKm = dropDistanceKm,
            hourOfDay = orderTime.get(Calendar.HOUR_OF_DAY),
            minute = orderTime.get(Calendar.MINUTE)
        )
    }

    /** Visible for deterministic boundary tests. Hour/minute are local device wall-clock values. */
    fun estimateMinutes(dropDistanceKm: Float?, hourOfDay: Int, minute: Int): Int? {
        val distance = dropDistanceKm ?: return null
        if (!distance.isFinite() || distance <= 0f || distance > MAX_DISTANCE_KM) return null
        if (hourOfDay !in 0..23 || minute !in 0..59) return null

        val minuteOfDay = hourOfDay * 60 + minute
        val withinBufferWindow =
            minuteOfDay >= BUFFER_WINDOW_START_MINUTE_OF_DAY ||
                minuteOfDay < BUFFER_WINDOW_END_MINUTE_OF_DAY
        val bufferMinutes = if (withinBufferWindow) BUFFER_MINUTES else 0

        val drivingMinutes = distance.toDouble() / AVERAGE_SPEED_KMH.toDouble() * 60.0
        val minutes = kotlin.math.ceil(drivingMinutes + bufferMinutes.toDouble())
        if (!minutes.isFinite() || minutes > Int.MAX_VALUE.toDouble()) return null

        // Short late-night drops should not be presented as implausibly quick 4–6 minute trips.
        // Apply the seven-minute floor from 10:00 PM through 12:59 PM the following day.
        val estimate = minutes.toInt()
        val withinEveningNightFloorWindow =
            minuteOfDay >= NIGHT_MINIMUM_START_MINUTE_OF_DAY ||
                minuteOfDay < NIGHT_MINIMUM_END_MINUTE_OF_DAY
        return if (withinEveningNightFloorWindow) {
            maxOf(estimate, NIGHT_MINIMUM_MINUTES)
        } else {
            estimate
        }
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
        "NO_HOME_FILTERS_ENABLED",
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
        // Only replace an ordinary home-filter miss. Area, platform, ride-type,
        // bundle, pickup-safety, custom GO TO and admin decisions remain untouched.
        if (current.appliedRule !in rescuableHomeFilterMisses) {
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
