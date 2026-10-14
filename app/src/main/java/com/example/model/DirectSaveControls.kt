package com.example.model

/** User-facing switches backed by isolated atomic DataStore writes. */
enum class DirectFilterToggle {
    MAIN, MULTIPLE_MASTER, EXTRA_MASTER, GO_TO_MASTER, NO_GO_MASTER,
    QUICK_RANDOM, BAD_RIDE_ALERT, AUTO_REJECT, BUNDLE, MULTI_STOP, RAPIDO, SOUND_ALERTS
}

enum class DirectNumericField { MAIN_FARE, MAIN_PICKUP, MAIN_DROP, QUICK_PICKUP }

object DirectSaveText {
    fun toggle(setting: DirectFilterToggle, on: Boolean): String = when (setting) {
        DirectFilterToggle.MAIN -> "Main Filter ${onOff(on)}"
        DirectFilterToggle.MULTIPLE_MASTER -> if (on) "Multiple Filters active" else "Multiple Filters paused"
        DirectFilterToggle.EXTRA_MASTER -> if (on) "Extra Filters active" else "Extra Filters paused"
        DirectFilterToggle.GO_TO_MASTER -> if (on) "GO TO groups active" else "GO TO groups paused"
        DirectFilterToggle.NO_GO_MASTER -> if (on) "NO GO groups active" else "NO GO groups paused"
        DirectFilterToggle.QUICK_RANDOM ->
            if (on) "Quick Random Mode ON • Pickup only" else "Quick Random Mode OFF"
        DirectFilterToggle.BAD_RIDE_ALERT -> "Bad Ride Alert ${onOff(on)}"
        DirectFilterToggle.AUTO_REJECT -> "Auto Reject ${onOff(on)}"
        DirectFilterToggle.BUNDLE ->
            if (on) "Bundle Orders ON • Filters & areas apply" else "Bundle Orders OFF"
        DirectFilterToggle.MULTI_STOP ->
            if (on) "Multi-Stop Orders ON • Filters & areas apply" else "Multi-Stop Orders OFF"
        DirectFilterToggle.RAPIDO -> "Rapido ${onOff(on)}"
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
