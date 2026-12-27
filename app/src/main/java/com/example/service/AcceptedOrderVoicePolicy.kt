package com.example.service

import com.example.model.RidePlatform
import com.example.model.RuleDecision
import java.util.Locale

/** Pure policy and phrase building for confirmed Rapido voice announcements. */
internal object AcceptedOrderVoicePolicy {
    private val supportedLanguages = setOf("en", "hi", "te")

    fun normalizeLanguage(language: String?): String =
        language?.trim()?.lowercase(Locale.ROOT)?.takeIf { it in supportedLanguages } ?: "en"

    fun isEligible(
        platform: RidePlatform,
        action: RuleDecision,
        positivelyConfirmed: Boolean,
        voiceEnabled: Boolean,
        language: String?
    ): Boolean =
        platform == RidePlatform.RAPIDO &&
            action == RuleDecision.ACCEPT &&
            positivelyConfirmed &&
            voiceEnabled &&
            language?.trim()?.lowercase(Locale.ROOT) in supportedLanguages

    fun buildAnnouncement(
        language: String?,
        fareRupees: Float,
        dropArea: String?
    ): String? {
        if (!fareRupees.isFinite() || fareRupees <= 0f) return null
        val selected = normalizeLanguage(language)
        val fare = String.format(Locale.US, "%.2f", fareRupees)
            .trimEnd('0')
            .trimEnd('.')
        val locality = conciseDropLocality(dropArea)
        return when (selected) {
            "hi" -> buildString {
                append("रैपिडो ऑर्डर स्वीकार हो गया। किराया ")
                append(fare)
                append(" रुपये।")
                if (locality != null) append(" ड्रॉप ").append(locality).append("।")
            }
            "te" -> buildString {
                append("రాపిడో ఆర్డర్ యాక్సెప్ట్ అయింది. ఛార్జీ ")
                append(fare)
                append(" రూపాయలు.")
                if (locality != null) append(" డ్రాప్ ").append(locality).append(".")
            }
            else -> buildString {
                append("Rapido order accepted. Fare ")
                append(fare)
                append(" rupees.")
                if (locality != null) append(" Drop ").append(locality).append(".")
            }
        }
    }

    internal fun conciseDropLocality(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isBlank()) return null
        val lower = value.lowercase(Locale.ROOT)
        if (lower in setOf("unknown", "not available", "drop area", "address unavailable", "destination")) {
            return null
        }
        val locality = value.substringBefore(" - ").substringBefore(",").trim()
        if (locality.isBlank() || locality.equals("unknown", true) || locality.equals("not available", true)) {
            return null
        }
        return locality.split(Regex("\\s+")).take(9).joinToString(" ").take(70)
            .takeIf { it.isNotBlank() }
    }
}
