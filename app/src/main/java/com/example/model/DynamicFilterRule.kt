package com.example.model

import com.squareup.moshi.JsonClass
import java.math.BigDecimal
import java.util.UUID

/** Persisted identity never depends on the visible Filter N label. */
@JsonClass(generateAdapter = true)
data class DynamicFilterRule(
    val id: String,
    val enabled: Boolean = false,
    val minimumRupees: Float? = null,
    val maxPickupKm: Float? = null,
    val maxDropKm: Float? = null
) {
    fun hasCriteria(): Boolean = minimumRupees != null || maxPickupKm != null || maxDropKm != null

    fun isValid(): Boolean = hasCriteria() &&
        listOfNotNull(minimumRupees, maxPickupKm, maxDropKm).all { it.isFinite() && it >= 0f }

    private fun normalized(value: Float?): String? = value?.let {
        BigDecimal(it.toString()).stripTrailingZeros().toPlainString()
    }

    fun normalizedCriteria(): List<String?> = listOf(
        normalized(minimumRupees), normalized(maxPickupKm), normalized(maxDropKm)
    )
}

object DynamicFilterRules {
    // Multiple Filters and Extra Amount Filters have independent UI limits.
    const val MAX_NORMAL_RULES = 10
    const val MAX_EXTRA_RULES = 5
    // Kept as the normal-filter limit for existing source/test callers.
    const val MAX_RULES = MAX_NORMAL_RULES
    const val MAX_STORED_RULES = 20

    fun fresh(): DynamicFilterRule = DynamicFilterRule(id = UUID.randomUUID().toString())

    fun addOne(
        rules: List<DynamicFilterRule>,
        maximum: Int = MAX_NORMAL_RULES
    ): List<DynamicFilterRule> =
        if (rules.size >= maximum) rules else rules + fresh()

    fun move(rules: List<DynamicFilterRule>, from: Int, to: Int): List<DynamicFilterRule> {
        if (from !in rules.indices || to !in rules.indices || from == to) return rules
        return rules.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun restore(rules: List<DynamicFilterRule>, item: DynamicFilterRule, at: Int): List<DynamicFilterRule> =
        rules.filterNot { it.id == item.id }.toMutableList().apply { add(at.coerceIn(0, size), item) }

    /** Compare ALL three fields regardless of enabled state. Legacy duplicates are never rewritten. */
    fun hasNewDuplicate(
        candidate: DynamicFilterRule,
        existing: List<DynamicFilterRule>
    ): Boolean = existing.any { it.id != candidate.id && it.normalizedCriteria() == candidate.normalizedCriteria() }

    const val EMPTY_RULE_MESSAGE = "Enter at least one filter value."
    const val DUPLICATE_DIALOG_TITLE = "Duplicate Filter Rule"
    const val NORMAL_LIMIT_MESSAGE = "Maximum 10 Multiple Filters reached."
    const val EXTRA_LIMIT_MESSAGE = "Maximum 5 Extra Amount Filters reached."

    fun maximumMessage(extra: Boolean): String =
        if (extra) EXTRA_LIMIT_MESSAGE else NORMAL_LIMIT_MESSAGE

    // Existing installations/backups may contain up to 20 rules. Preserve those rows
    // while the Home UI limits newly-created Multiple Filters to ten and Extra Amount
    // Filters to five, allowing drivers to remove legacy excess rows without data loss.
    fun allValid(rules: List<DynamicFilterRule>): Boolean =
        rules.size <= MAX_STORED_RULES && rules.map { it.id }.distinct().size == rules.size &&
            rules.all { it.isValid() }

    /** Defense in depth: never serialize a blank draft, even if an older backup contains it. */
    fun persistable(rules: List<DynamicFilterRule>): List<DynamicFilterRule> =
        rules.filter { it.hasCriteria() }

    /**
     * The caller passes ONLY peers from the same validation domain:
     * Normal edits -> Main Filter; Extra edits -> no Normal or Main peers.
     * Existing legacy duplicates can remain until one of the rules is changed.
     * Enabled/OFF does not affect criterion equality.
     */
    fun introducesDuplicate(
        edited: List<DynamicFilterRule>,
        previouslySaved: List<DynamicFilterRule>,
        fixedPeers: List<DynamicFilterRule> = emptyList()
    ): Boolean {
        val originals = (previouslySaved + fixedPeers).associateBy { it.id }
        val domain = edited + fixedPeers
        return domain.indices.any { i ->
            (i + 1 until domain.size).any { j ->
                val first = domain[i]
                val second = domain[j]
                if (!first.hasCriteria() || !second.hasCriteria() ||
                    first.normalizedCriteria() != second.normalizedCriteria()
                ) false
                else {
                    val beforeFirst = originals[first.id]
                    val beforeSecond = originals[second.id]
                    !(beforeFirst != null && beforeSecond != null &&
                        beforeFirst.normalizedCriteria() == first.normalizedCriteria() &&
                        beforeSecond.normalizedCriteria() == second.normalizedCriteria())
                }
            }
        }
    }

    /** A new Main value/enablement must not match any existing additional Normal rule. */
    fun mainEditIntroducesDuplicate(
        previous: DynamicFilterRule,
        candidate: DynamicFilterRule,
        normalRules: List<DynamicFilterRule>
    ): Boolean {
        if (!candidate.hasCriteria()) return false
        val mainChanged = previous.enabled != candidate.enabled ||
            previous.normalizedCriteria() != candidate.normalizedCriteria()
        return mainChanged && normalRules.any {
            it.hasCriteria() && it.normalizedCriteria() == candidate.normalizedCriteria()
        }
    }

    fun fromLegacy(config: RideFilterConfig): List<DynamicFilterRule> = listOf(
        DynamicFilterRule("legacy-filter-2", config.isFilter2Enabled,
            config.filter2FareFilterConfig.minFareRupees,
            config.filter2DistanceFilterConfig.maxPickupDistanceKm,
            config.filter2DistanceFilterConfig.maxDropDistanceKm),
        DynamicFilterRule("legacy-filter-3", config.isFilter3Enabled,
            config.filter3FareFilterConfig.minFareRupees,
            config.filter3DistanceFilterConfig.maxPickupDistanceKm,
            config.filter3DistanceFilterConfig.maxDropDistanceKm),
        DynamicFilterRule("legacy-filter-4", config.isFilter4Enabled,
            config.filter4FareFilterConfig.minFareRupees,
            config.filter4DistanceFilterConfig.maxPickupDistanceKm,
            config.filter4DistanceFilterConfig.maxDropDistanceKm),
        DynamicFilterRule("legacy-filter-5", config.isFilter5Enabled,
            config.filter5FareFilterConfig.minFareRupees,
            config.filter5DistanceFilterConfig.maxPickupDistanceKm,
            config.filter5DistanceFilterConfig.maxDropDistanceKm),
        DynamicFilterRule("legacy-filter-6", config.isFilter6Enabled,
            config.filter6FareFilterConfig.minFareRupees,
            config.filter6DistanceFilterConfig.maxPickupDistanceKm,
            config.filter6DistanceFilterConfig.maxDropDistanceKm)
    )
}
