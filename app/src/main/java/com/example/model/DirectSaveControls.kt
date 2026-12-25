package com.example.model

/** User-facing switches backed by isolated atomic DataStore writes. */
enum class DirectFilterToggle {
    MAIN, MULTIPLE_MASTER, EXTRA_MASTER, GO_TO_MASTER, NO_GO_MASTER,
    QUICK_RANDOM, PICKUP_REJECT_GUARD, ADMIN_PICKUP_REJECT, ADMIN_FLEX, BAD_RIDE_ALERT, AUTO_REJECT, BUNDLE, MULTI_STOP, SMART_ORDER_ACCEPT, RAPIDO, UBER, SOUND_ALERTS
}

enum class DirectNumericField { MAIN_FARE, MAIN_PICKUP, MAIN_DROP, QUICK_PICKUP, PICKUP_GUARD_MAX }

object DirectSaveText {
    fun toggle(setting: DirectFilterToggle, on: Boolean): String = when (setting) {
        DirectFilterToggle.MAIN -> "Main Filter ${onOff(on)}"
        DirectFilterToggle.MULTIPLE_MASTER -> if (on) "Multiple Filters active" else "Multiple Filters paused"
        DirectFilterToggle.EXTRA_MASTER -> if (on) "Extra Filters active" else "Extra Filters paused"
        DirectFilterToggle.GO_TO_MASTER -> if (on) "GO TO groups active" else "GO TO groups paused"
        DirectFilterToggle.NO_GO_MASTER -> if (on) "NO GO groups active" else "NO GO groups paused"
        DirectFilterToggle.QUICK_RANDOM ->
            if (on) "Random Mode ON • Pickup only" else "Random Mode OFF"
        DirectFilterToggle.PICKUP_REJECT_GUARD ->
            if (on) "Manual Choice Mode ON" else "Manual Choice Mode OFF"
        DirectFilterToggle.ADMIN_FLEX -> "Flex Filter ${onOff(on)}"
        DirectFilterToggle.ADMIN_PICKUP_REJECT -> "Auto Reject Pickup Orders ${onOff(on)}"
        DirectFilterToggle.BAD_RIDE_ALERT -> "Bad Ride Alert ${onOff(on)}"
        DirectFilterToggle.AUTO_REJECT -> "Auto Reject ${onOff(on)}"
        DirectFilterToggle.BUNDLE ->
            if (on) "Bundle Orders ON • Filters & areas apply" else "Bundle Orders OFF"
        DirectFilterToggle.MULTI_STOP ->
            if (on) "Multi-Stop Orders ON • Filters & areas apply" else "Multi-Stop Orders OFF"
        DirectFilterToggle.SMART_ORDER_ACCEPT -> "Smart Order Accept ${onOff(on)}"
        DirectFilterToggle.RAPIDO -> "Rapido ${onOff(on)}"
        DirectFilterToggle.UBER -> "Uber Live History is parked (Coming Soon)"
        DirectFilterToggle.SOUND_ALERTS -> "Sound Alerts ${onOff(on)}"
    }
    fun individualFilter(extra: Boolean, visibleNumber: Int, on: Boolean) =
        "${if (extra) "Extra Filter" else "Filter"} $visibleNumber ${onOff(on)}"
    fun areaGroup(goTo: Boolean, name: String, on: Boolean) =
        "${if (goTo) "GO TO" else "NO GO"} \"$name\" ${onOff(on)}"
    private fun onOff(on: Boolean) = if (on) "ON" else "OFF"

    /** Empty optional criteria are allowed; incomplete or malformed input never commits. */
    fun safeNumber(raw: String): Float? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (!Regex("""\d+(?:\.\d+)?""").matches(trimmed)) throw IllegalArgumentException("Enter a valid filter value.")
        return trimmed.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f }
            ?: throw IllegalArgumentException("Enter a valid filter value.")
    }
}


/**
 * Merge a UI edit against the latest saved list.
 * Only fields modified relative to the UI's original snapshot are written, so rapid
 * blur/toggle/save operations cannot overwrite a different completed numeric edit.
 */
object DirectDynamicMerge {
    fun apply(
        current: List<DynamicFilterRule>,
        before: List<DynamicFilterRule>,
        after: List<DynamicFilterRule>
    ): List<DynamicFilterRule> {
        val original = before.associateBy { it.id }
        val edited = after.associateBy { it.id }
        val deleted = original.keys - edited.keys
        val result = current.filterNot { it.id in deleted }.toMutableList()
        for (change in after) {
            val old = original[change.id]
            val index = result.indexOfFirst { it.id == change.id }
            if (old == null) {
                if (index == -1) {
                    result.add(change)
                } else {
                    // A newly added rule may have already been persisted by a prior blur.
                    // Its latest valid draft contains the user's complete new criterion set.
                    result[index] = change
                }
            } else if (index >= 0) {
                val live = result[index]
                result[index] = live.copy(
                    enabled = if (change.enabled != old.enabled) change.enabled else live.enabled,
                    minimumRupees = if (change.minimumRupees != old.minimumRupees)
                        change.minimumRupees else live.minimumRupees,
                    maxPickupKm = if (change.maxPickupKm != old.maxPickupKm)
                        change.maxPickupKm else live.maxPickupKm,
                    maxDropKm = if (change.maxDropKm != old.maxDropKm)
                        change.maxDropKm else live.maxDropKm
                )
            }
        }
        if (after.map { it.id } != before.map { it.id }) {
            // Normal ADD appends a rule. Preserve other edits/additions already saved
            // since this UI snapshot instead of moving the new rule ahead of them.
            val beforeIds = before.map { it.id }
            val requestedOrder = after.map { it.id }
            if (requestedOrder.size == beforeIds.size + 1 &&
                requestedOrder.dropLast(1) == beforeIds &&
                requestedOrder.last() !in beforeIds
            ) return result
            return result.sortedWith(compareBy<DynamicFilterRule> { rule ->
                val position = requestedOrder.indexOf(rule.id)
                if (position < 0) Int.MAX_VALUE else position
            })
        }
        return result
    }
}
