package com.example.model

/**
 * Admin-only saved pickup exclusions. One complete locality or exact address per line;
 * commas are kept because real pickup addresses contain commas.
 */
object AdminPickupLocations {
    const val MAX_ENTRIES = 150
    const val MAX_ENTRY_LENGTH = 220

    fun normalize(entries: List<String>): List<String> {
        val trimmed = entries.map { it.trim() }.filter { it.isNotEmpty() }
        require(trimmed.size <= MAX_ENTRIES) { "Maximum $MAX_ENTRIES blocked pickup addresses allowed." }
        require(trimmed.all { it.length <= MAX_ENTRY_LENGTH && !it.contains('\n') && !it.contains('\r') }) {
            "Each pickup address must be one line, up to $MAX_ENTRY_LENGTH characters."
        }
        return trimmed.distinctBy { it.lowercase().replace(Regex("""\s+"""), " ") }
    }

    fun parse(text: String): List<String> =
        normalize(text.replace("\r\n", "\n").replace('\r', '\n').lines())
}
