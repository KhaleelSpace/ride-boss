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
    const val MAX_RULES = 20

    fun fresh(): DynamicFilterRule = DynamicFilterRule(id = UUID.randomUUID().toString())

    fun addOne(rules: List<DynamicFilterRule>): List<DynamicFilterRule> =
        if (rules.size >= MAX_RULES) rules else rules + fresh()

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

    fun allValid(rules: List<DynamicFilterRule>): Boolean =
        rules.size <= MAX_RULES && rules.map { it.id }.distinct().size == rules.size &&
            rules.all { if (it.enabled) it.isValid() else !it.hasCriteria() || it.isValid() }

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
