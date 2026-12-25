package com.example.model

/**
 * Fail-closed parser for the topmost Rapido order card in a manually selected screenshot.
 * It uses only OCR line text and bounds. It does not persist the source image or OCR transcript.
 */
internal object RapidoScreenshotTitleParser {
    data class OcrLine(
        val text: String,
        val top: Int,
        val bottom: Int,
        val left: Int = 0
    )

    data class Outcome(
        val status: String,
        val pickupTitle: String? = null,
        val dropTitle: String? = null
    ) {
        val isSuccess: Boolean
            get() = status == STATUS_PASS && pickupTitle != null && dropTitle != null
    }

    // Match a distance row, not arbitrary address text that happens to mention a distance.
    // Optional bullets/arrow glyphs account for the icons at the beginning of Rapido's rows.
    private val distancePattern = Regex(
        pattern = "^[\\s•●·▪◦▼▾>]*\\d+(?:[.,]\\d+)?\\s*km\\s*$",
        option = RegexOption.IGNORE_CASE
    )

    /**
     * Selects the two highest distance rows only. Lower order cards are ignored.
     * If the second row is too far below the first, it may belong to the next card and we block.
     */
    fun parse(input: List<OcrLine>): Outcome {
        val lines = input
            .asSequence()
            .filter { it.text.isNotBlank() && it.bottom > it.top }
            .sortedWith(compareBy<OcrLine> { it.top }.thenBy { it.left })
            .toList()

        val distanceIndexes = lines.indices.filter { index ->
            distancePattern.matches(lines[index].text.replace('\u00A0', ' ').trim())
        }
        if (distanceIndexes.size < 2) {
            return Outcome(STATUS_BLOCKED_TOP_CARD_NOT_FOUND)
        }

        // Top-card-first: deliberately ignore every distance row below this pair.
        val upperDistanceIndex = distanceIndexes[0]
        val lowerDistanceIndex = distanceIndexes[1]
        val upperDistance = lines[upperDistanceIndex]
        val lowerDistance = lines[lowerDistanceIndex]
        val rowGap = lowerDistance.top - upperDistance.bottom
        val rowHeight = maxOf(
            upperDistance.bottom - upperDistance.top,
            lowerDistance.bottom - lowerDistance.top
        ).coerceAtLeast(1)
        val maximumSameCardGap = maxOf(MIN_DISTANCE_ROW_GAP_LIMIT_PX, rowHeight * MAX_DISTANCE_ROW_GAP_HEIGHTS)

        // Never pair the top card's pickup with the next card's pickup if OCR missed the drop row.
        if (rowGap < 0 || rowGap > maximumSameCardGap) {
            return Outcome(STATUS_BLOCKED_TOP_CARD_BOUNDARY_UNCLEAR)
        }

        val pickup = titleImmediatelyBelow(lines, upperDistanceIndex)
            ?: return Outcome(STATUS_BLOCKED_PICKUP_TITLE_UNCLEAR)
        val drop = titleImmediatelyBelow(lines, lowerDistanceIndex)
            ?: return Outcome(STATUS_BLOCKED_DROP_TITLE_UNCLEAR)

        return Outcome(
            status = STATUS_PASS,
            pickupTitle = pickup,
            dropTitle = drop
        )
    }

    private fun titleImmediatelyBelow(lines: List<OcrLine>, distanceIndex: Int): String? {
        val distanceLine = lines.getOrNull(distanceIndex) ?: return null
        val titleLine = lines.getOrNull(distanceIndex + 1) ?: return null
        if (distancePattern.matches(titleLine.text.replace('\u00A0', ' ').trim())) return null

        val distanceLineHeight = (distanceLine.bottom - distanceLine.top).coerceAtLeast(1)
        val verticalGap = titleLine.top - distanceLine.bottom
        // Do not skip unclear intervening lines and accidentally collect an address as a title.
        val maximumGap = maxOf(24, distanceLineHeight * 2)
        if (verticalGap < 0 || verticalGap > maximumGap) return null

        return AreaCollectorTextRules.normalizeOcrTitle(titleLine.text)
    }

    private const val MIN_DISTANCE_ROW_GAP_LIMIT_PX = 96
    private const val MAX_DISTANCE_ROW_GAP_HEIGHTS = 10

    const val STATUS_PASS = "PASS"
    const val STATUS_BLOCKED_TOP_CARD_NOT_FOUND = "BLOCKED_TOP_CARD_NOT_FOUND"
    const val STATUS_BLOCKED_TOP_CARD_BOUNDARY_UNCLEAR = "BLOCKED_TOP_CARD_BOUNDARY_UNCLEAR"
    const val STATUS_BLOCKED_PICKUP_TITLE_UNCLEAR = "BLOCKED_PICKUP_TITLE_UNCLEAR"
    const val STATUS_BLOCKED_DROP_TITLE_UNCLEAR = "BLOCKED_DROP_TITLE_UNCLEAR"
}
