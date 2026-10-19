package com.example.rules

/**
 * Shared live DROP/Destination matcher for GO TO and NO GO.
 * Do not search within the whole address: a complete saved locality must equal
 * a complete address segment, not part of a different locality's name.
 */
internal object CompleteLocationMatcher {
    private val boundaries = Regex("""\s+[-–—]\s+|[,;|\r\n]+""")
    private val punctuation = Regex("""[^\p{L}\p{N}]+""")
    private val repeatedWhitespace = Regex("""\s+""")
    private val leadingNear = Regex("""^near\s+""")
    private val genericWords = setOf(
        "station", "road", "roads", "colony", "street", "lane", "nagar", "city",
        "metro", "bus", "stop", "junction", "circle", "building", "apartment",
        "apartments", "hotel", "market", "gunj", "bazar", "bazaar", "hills"
    )

    private fun normalized(segment: String): String = segment.lowercase()
        .replace(punctuation, " ")
        .replace(repeatedWhitespace, " ")
        .trim()

    fun destinationSegments(dropAddress: String): Set<String> = dropAddress
        .split(boundaries)
        .map(::normalized)
        .map { it.replace(leadingNear, "") }
        .filter { it.isNotEmpty() }
        .toSet()

    fun matches(segments: Set<String>, savedSubArea: String): Boolean {
        val target = normalized(savedSubArea)
        if (target.isEmpty() || target.split(' ').all { it in genericWords }) return false
        return target in segments
    }
}
