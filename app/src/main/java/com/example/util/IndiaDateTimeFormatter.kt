package com.example.util

import android.os.Build
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object IndiaDateTimeFormatter {
    private const val INDIA_ZONE = "Asia/Kolkata"

    fun formatEpochDate(epochMillis: Long?): String {
        if (epochMillis == null) return "—"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH)
                .withZone(ZoneId.of(INDIA_ZONE))
                .format(Instant.ofEpochMilli(epochMillis))
        } else {
            legacyFormatter("dd MMM yyyy").format(Date(epochMillis))
        }
    }

    fun formatEpochDateTime(epochMillis: Long?): String {
        if (epochMillis == null) return "—"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            DateTimeFormatter.ofPattern("dd MMM yyyy, h:mm a 'IST'", Locale.ENGLISH)
                .withZone(ZoneId.of(INDIA_ZONE))
                .format(Instant.ofEpochMilli(epochMillis))
        } else {
            legacyFormatter("dd MMM yyyy, h:mm a 'IST'").format(Date(epochMillis))
        }
    }

    fun formatIsoDate(raw: String?): String {
        val epochMillis = parseIsoEpochMillis(raw) ?: return "—"
        return formatEpochDate(epochMillis)
    }

    fun formatIsoDateTime(raw: String?): String {
        val epochMillis = parseIsoEpochMillis(raw) ?: return "—"
        return formatEpochDateTime(epochMillis)
    }

    fun parseIsoEpochMillis(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                return Instant.parse(raw).toEpochMilli()
            } catch (_: Exception) {
                // Fall through to the compatibility parser.
            }
        }

        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSX",
            "yyyy-MM-dd'T'HH:mm:ssX"
        )
        for (pattern in patterns) {
            try {
                val parser = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                    isLenient = false
                }
                return parser.parse(raw)?.time
            } catch (_: Exception) {
                // Try the next supported ISO representation.
            }
        }
        return null
    }

    private fun legacyFormatter(pattern: String): SimpleDateFormat {
        return SimpleDateFormat(pattern, Locale.ENGLISH).apply {
            timeZone = TimeZone.getTimeZone(INDIA_ZONE)
            isLenient = false
        }
    }
}
