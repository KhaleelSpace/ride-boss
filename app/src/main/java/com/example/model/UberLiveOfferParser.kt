package com.example.model

/** Text node captured only from the exact Uber Driver accessibility window. */
data class UberAccessibilityTextNode(
    val text: String,
    val className: String,
    val top: Int,
    val bottom: Int,
    val clickable: Boolean = false
)

data class UberLiveOffer(
    val fareRupees: Float,
    val pickupEtaMinutes: Int,
    val pickupDistanceKm: Float,
    val pickupAddress: String,
    val dropEtaMinutes: Int,
    val dropDistanceKm: Float,
    val dropAddress: String,
    val paymentMethod: String?,
    val vehicleCategory: String?,
    val estimatedRupeesPerKm: Float?
) {
    /** Stable visual-card identity used only to suppress repeated accessibility callbacks. */
    val dedupeKey: String = listOf(
        fareRupees.toString(),
        pickupEtaMinutes.toString(), pickupDistanceKm.toString(),
        pickupAddress.trim().lowercase(),
        dropEtaMinutes.toString(), dropDistanceKm.toString(),
        dropAddress.trim().lowercase()
    ).joinToString("|")
}

/**
 * Conservative parser for the Uber Driver offer card.
 * The captured UI does not label rows as Pickup/Drop: it presents exactly two ordered
 * "N min(s) (D km)" rows, each followed by its address, and a clickable Match button.
 * We require that card structure; an online/searching screen is never treated as an offer.
 */
object UberLiveOfferParser {
    private val farePattern = Regex("""^\s*(?:₹|Rs\.?\s*)\s*(\d+(?:[.,]\d{1,2})?)\s*$""", RegexOption.IGNORE_CASE)
    private val etaDistancePattern = Regex(
        """^\s*(\d+)\s+mins?\s*\(\s*(\d+(?:\.\d+)?)\s*km\s*\)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val ratePattern = Regex("""(?:₹|Rs\.?\s*)(\d+(?:\.\d+)?)\s*/\s*km""", RegexOption.IGNORE_CASE)

    private data class EtaRow(
        val minutes: Int,
        val distanceKm: Float,
        val top: Int,
        val bottom: Int
    )

    fun parse(input: List<UberAccessibilityTextNode>): UberLiveOffer? {
        val nodes = input.asSequence()
            .filter { it.text.isNotBlank() }
            .distinctBy { listOf(it.text.trim(), it.top, it.bottom, it.className, it.clickable) }
            .sortedBy { it.top }
            .toList()

        val hasMatchButton = nodes.any {
            it.text.trim().equals("Match", ignoreCase = true) &&
                it.clickable && it.className.contains("Button", ignoreCase = true)
        }
        if (!hasMatchButton) return null

        val etaRows = nodes.mapNotNull { node ->
            val match = etaDistancePattern.matchEntire(node.text.trim()) ?: return@mapNotNull null
            val minutes = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            val distance = match.groupValues[2].toFloatOrNull() ?: return@mapNotNull null
            if (minutes !in 0..240 || distance !in 0f..300f) return@mapNotNull null
            EtaRow(minutes, distance, node.top, node.bottom)
        }.sortedBy { it.top }

        // One ordinary Uber trip card has two ordered legs: driver-to-pickup and trip-to-drop.
        if (etaRows.size != 2) return null
        val pickupRow = etaRows[0]
        val dropRow = etaRows[1]

        fun addressAfter(row: EtaRow, nextRow: EtaRow?): String? {
            return nodes.asSequence()
                .filter { it.top >= row.bottom && (nextRow == null || it.top < nextRow.top) }
                .filterNot { etaDistancePattern.matches(it.text.trim()) }
                .filterNot { it.text.trim().equals("Match", ignoreCase = true) }
                .filterNot { it.className.contains("Button", ignoreCase = true) }
                .map { it.text.trim() }
                .filter { it.length >= 12 && (it.contains(',') || Regex("\\b\\d{5,6}\\b").containsMatchIn(it)) }
                .maxByOrNull { it.length }
        }

        val pickupAddress = addressAfter(pickupRow, dropRow) ?: return null
        val dropAddress = addressAfter(dropRow, null) ?: return null

        val firstEtaTop = etaRows.first().top
        val rateNode = nodes.firstOrNull { ratePattern.containsMatchIn(it.text) }
        val fare = nodes.asSequence()
            .filter { it.top < firstEtaTop }
            .filterNot { ratePattern.containsMatchIn(it.text) }
            .mapNotNull { farePattern.matchEntire(it.text.trim())?.groupValues?.get(1) }
            .mapNotNull { it.replace(',', '.').toFloatOrNull() }
            .lastOrNull { it in 1f..100000f } ?: return null

        val payment = nodes.firstOrNull {
            it.text.trim().contains("payment", ignoreCase = true)
        }?.text?.trim()
        val category = nodes.firstOrNull {
            it.text.trim().equals("Auto", ignoreCase = true) ||
                it.text.trim().equals("Uber Go", ignoreCase = true) ||
                it.text.trim().equals("Moto", ignoreCase = true)
        }?.text?.trim()
        val rate = rateNode?.let { ratePattern.find(it.text)?.groupValues?.get(1)?.toFloatOrNull() }

        return UberLiveOffer(
            fareRupees = fare,
            pickupEtaMinutes = pickupRow.minutes,
            pickupDistanceKm = pickupRow.distanceKm,
            pickupAddress = pickupAddress,
            dropEtaMinutes = dropRow.minutes,
            dropDistanceKm = dropRow.distanceKm,
            dropAddress = dropAddress,
            paymentMethod = payment,
            vehicleCategory = category,
            estimatedRupeesPerKm = rate
        )
    }
}
/** One ML Kit text line with screenshot-relative vertical bounds. */
data class UberScreenshotOcrLine(
    val text: String,
    val top: Int,
    val bottom: Int,
    val left: Int = 0
)

/** Converts screenshot OCR lines into the existing conservative Uber offer-card model. */
object UberScreenshotOcrParser {
    private val inlineEtaDistance = Regex(
        """^\s*(\d+)\s+mins?\s*\(?\s*(\d+(?:\.\d+)?)\s*km\s*\)?\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val etaOnly = Regex("""^\s*(\d+)\s+mins?\s*$""", RegexOption.IGNORE_CASE)
    private val distanceOnly = Regex("""^\s*(\d+(?:\.\d+)?)\s*km\s*$""", RegexOption.IGNORE_CASE)
    private val anyEtaDistance = Regex(
        """^\s*\d+\s+mins?\s*\(?\s*\d+(?:\.\d+)?\s*km\s*\)?\s*$""",
        RegexOption.IGNORE_CASE
    )

    fun parse(input: List<UberScreenshotOcrLine>): UberLiveOffer? {
        val lines = input.asSequence()
            .filter { it.text.isNotBlank() && it.bottom >= it.top }
            .distinctBy { listOf(it.text.trim(), it.top, it.bottom) }
            .sortedWith(compareBy<UberScreenshotOcrLine> { it.top }.thenBy { it.left })
            .toList()
        if (lines.isEmpty()) return null

        val nodes = mutableListOf<UberAccessibilityTextNode>()
        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            // ML Kit may return the rupee glyph while the existing parser also accepts Rs.
            val value = line.text.trim().replace("\u20B9", "Rs.").replace("Ã¢â€šÂ¹", "Rs.")
            val inline = inlineEtaDistance.matchEntire(value)
            if (inline != null) {
                val minutes = inline.groupValues[1]
                val distance = inline.groupValues[2]
                nodes += UberAccessibilityTextNode(
                    "$minutes min ($distance km)", "android.widget.TextView", line.top, line.bottom
                )
                index++
                continue
            }

            val eta = etaOnly.matchEntire(value)
            if (eta != null && index + 1 < lines.size) {
                val next = lines[index + 1]
                val distance = distanceOnly.matchEntire(next.text.trim())
                val verticalGap = next.top - line.bottom
                if (distance != null && verticalGap in 0..140) {
                    nodes += UberAccessibilityTextNode(
                        "${eta.groupValues[1]} min (${distance.groupValues[1]} km)",
                        "android.widget.TextView",
                        line.top,
                        next.bottom
                    )
                    index += 2
                    continue
                }
            }

            val isMatch = value.equals("Match", ignoreCase = true)
            nodes += UberAccessibilityTextNode(
                text = value,
                className = if (isMatch) "android.widget.Button" else "android.widget.TextView",
                top = line.top,
                bottom = line.bottom,
                clickable = isMatch
            )
            index++
        }

        // Combine wrapped address fragments within each ETA row. Other visible labels are excluded.
        val etaRows = nodes.filter { anyEtaDistance.matches(it.text.trim()) }.sortedBy { it.top }
        if (etaRows.size == 2) {
            val orderedNodes = nodes.sortedBy { it.top }
            etaRows.forEachIndexed { rowIndex, row ->
                val nextRow = etaRows.getOrNull(rowIndex + 1)
                val matchTop = orderedNodes.firstOrNull {
                    it.text.trim().equals("Match", ignoreCase = true)
                }?.top
                val regionEnd = nextRow?.top ?: matchTop ?: Int.MAX_VALUE
                val fragments = orderedNodes.asSequence()
                    .filter { it.top >= row.bottom && it.top < regionEnd }
                    .filterNot { it.text.trim().equals("Match", ignoreCase = true) }
                    .filterNot { it.className.contains("Button", ignoreCase = true) }
                    .filterNot { it.text.trim().equals("Auto", ignoreCase = true) }
                    .filterNot { it.text.contains("payment", ignoreCase = true) }
                    .filterNot { it.text.contains("/km", ignoreCase = true) }
                    .map { it.text.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .toList()
                if (fragments.isNotEmpty()) {
                    val matchingLines = orderedNodes.filter {
                        it.top >= row.bottom && it.top < regionEnd &&
                            !it.text.trim().equals("Match", ignoreCase = true) &&
                            !it.className.contains("Button", ignoreCase = true) &&
                            !it.text.equals("Auto", ignoreCase = true) &&
                            !it.text.contains("payment", ignoreCase = true) &&
                            !it.text.contains("/km", ignoreCase = true)
                    }
                    nodes += UberAccessibilityTextNode(
                        text = fragments.joinToString(", "),
                        className = "android.widget.TextView",
                        top = matchingLines.minOf { it.top },
                        bottom = matchingLines.maxOf { it.bottom }
                    )
                }
            }
        }

        return UberLiveOfferParser.parse(nodes)
    }
}