package com.example.model

import java.util.Locale

/** Strict text handling for Rapido locality titles. No fallback to address heuristics. */
object AreaCollectorTextRules {
    private val allowedTitle = Regex("^[\\p{L}\\p{M}][\\p{L}\\p{M} .'-]{1,47}$")
    private val addressTokens = setOf(
        "road", "street", "lane", "cross", "main road", "building", "apartment",
        "apt", "flat", "floor", "plot", "house", "door", "near", "opposite",
        "beside", "behind", "landmark", "complex", "tower", "phase", "sector"
    )
    private val nonLocalityTokens = addressTokens + setOf(
        "pickup", "pick", "up", "drop", "destination", "from", "to",
        "accept", "accepted", "reject", "rejected", "skip", "skipped",
        "order", "orders", "recommend", "recommended", "confirm", "confirmed",
        "cancel", "cancelled", "canceled", "details", "customer", "driver"
    )

    fun normalizeTitle(raw: CharSequence?): String? {
        val value = raw?.toString()
            ?.replace('\u00A0', ' ')
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?: return null
        if (value.length !in 2..48 || !allowedTitle.matches(value)) return null
        val words = value.lowercase(Locale.ROOT).split(' ').filter(String::isNotBlank)
        if (words.any { it in nonLocalityTokens }) return null
        return value
    }

    /**
     * Exact OCR spelling aliases confirmed from the Lifetime locality list.
     * These aliases apply only to OCR records, never to manual imports.
     */
    private val ocrTitleAliases = mapOf(
        "tadbun falaknuma" to "TadBun Falaknuma",
        "tadbun falaknunma" to "TadBun Falaknuma",
        "todrln lalaknuma" to "TadBun Falaknuma"
    )

    fun canonicalOcrKey(title: String): String {
        val key = canonicalKey(title)
        return canonicalKey(ocrTitleAliases[key] ?: title)
    }

    fun canonicalOcrDisplayName(title: String): String =
        ocrTitleAliases[canonicalKey(title)] ?: title

    /**
     * Removes Rapido customer or secondary text appended after a title dash.
     * Used only for OCR-derived titles, not manually imported locality names.
     */
    fun normalizeOcrTitle(raw: CharSequence?): String? {
        val line = raw?.toString()
            ?.replace('\u00A0', ' ')
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?: return null

        // A dash followed by whitespace or end-of-line separates suffix text.
        // Escaped Unicode keeps en/em dashes safe across Windows terminal encodings.
        val locality = line.replace(
            Regex("""\s*[-\u2013\u2014](?=\s|$).*$"""),
            ""
        ).trim().trimEnd(',', '.', ':', ';')

        if (locality.isEmpty()) return null

        val key = canonicalKey(locality)

        // These are OCR labels/noise, not complete locality titles.
        if (key == "auto") return null

        val words = locality.split(Regex("\\s+"))
        if (words.size >= 2 && words.all { it.length == 1 && it[0].isLetter() }) {
            return null
        }

        // Reject dotted initialisms such as A.A. after trailing punctuation is removed.
        val compactDottedLetters = locality.replace(".", "").replace(" ", "")
        if (
            locality.contains('.') &&
            compactDottedLetters.length in 2..4 &&
            compactDottedLetters.all { it.isLetter() }
        ) {
            return null
        }

        val canonicalLocality = ocrTitleAliases[key] ?: locality
        return normalizeTitle(canonicalLocality)
    }
    fun canonicalKey(title: String): String =
        title.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
}
