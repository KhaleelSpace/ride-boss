package com.example.model

import java.util.Locale

/**
 * Extracts the most specific trailing locality component for Driver Insights display.
 * This function does not alter ride-rule inputs or saved ride history.
 */
internal fun pickupLocalityForInsights(raw: String): String? {
    val segments = raw
        .replace('\u00A0', ' ')
        .split(',')
        .map { it.replace(Regex("\\s+"), " ").trim().trimEnd('.', ';') }
        .filter(String::isNotBlank)

    if (segments.isEmpty()) return null

    val administrativeNames = setOf(
        "hyderabad", "secunderabad", "telangana", "india"
    )
    val placeholders = setOf(
        "unknown", "not available", "not provided",
        "pickup area", "pickup location"
    )
    val addressTerms = Regex(
        """\b(?:road|rd\.?|street|st\.?|lane|cross|main\s+road|building|apartment|apt|flat|floor|plot|house|door|near|opposite|beside|behind|landmark|complex|tower|phase|sector|h\.?\s*no\.?)\b""",
        RegexOption.IGNORE_CASE
    )

    return segments.lastOrNull { segment ->
        val key = segment.lowercase(Locale.ROOT)
        key !in administrativeNames &&
            key !in placeholders &&
            !Regex("""\d""").containsMatchIn(segment) &&
            !addressTerms.containsMatchIn(segment) &&
            segment.length >= 2
    }
}