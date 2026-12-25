package com.example.model

import java.util.Locale

data class LocalitySuffixGroup<T>(
    val suffix: String,
    val items: List<T>
)

/**
 * Shared presentation-only locality grouping.
 * It never mutates the supplied list or combines duplicate/spelling variants.
 */
object LocalitySuffixGrouping {
    const val OTHER = "OTHER"

    fun suffixFor(name: String): String {
        val letters = name.filter { it.isLetter() }
        return if (letters.length < 2) OTHER
        else letters.takeLast(2).uppercase(Locale.ROOT)
    }

    fun <T> groupBySuffix(
        items: List<T>,
        nameOf: (T) -> String
    ): List<LocalitySuffixGroup<T>> {
        return items
            .groupBy { suffixFor(nameOf(it)) }
            .entries
            .sortedWith(compareBy<Map.Entry<String, List<T>>>({ it.key == OTHER }, { it.key }))
            .map { (suffix, members) ->
                LocalitySuffixGroup(
                    suffix = suffix,
                    items = members.sortedWith(
                        Comparator { first, second ->
                            String.CASE_INSENSITIVE_ORDER.compare(nameOf(first), nameOf(second))
                        }
                    )
                )
            }
    }

    fun <T> sortedBySuffix(items: List<T>, nameOf: (T) -> String): List<T> =
        groupBySuffix(items, nameOf).flatMap { it.items }

    fun formatSorted(names: List<String>): String =
        sortedBySuffix(names) { it }.joinToString("\n")
}