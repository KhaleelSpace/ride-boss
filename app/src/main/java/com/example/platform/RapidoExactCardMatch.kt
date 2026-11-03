package com.example.platform

import com.example.model.RideRuleInput

/** Exact, order-independent identity for the live eligible card.
 * A duplicate matching card is ambiguous: fail closed instead of taking
 * the first/global Accept button.
 */
internal object RapidoExactCardMatch {
    private val repeatedSpaces = Regex("""\s+""")
    private fun clean(value: String) = value.trim().lowercase()
        .replace(repeatedSpaces, " ")

    fun same(expected: RideRuleInput, observed: RideRuleInput): Boolean =
        expected.platform == observed.platform &&
            expected.fareInRupees == observed.fareInRupees &&
            expected.pickupDistanceKm == observed.pickupDistanceKm &&
            expected.dropDistanceKm == observed.dropDistanceKm &&
            clean(expected.pickupArea) == clean(observed.pickupArea) &&
            clean(expected.dropArea) == clean(observed.dropArea) &&
            expected.baseFareInRupees == observed.baseFareInRupees &&
            expected.tipFareInRupees == observed.tipFareInRupees &&
            expected.isBundleOrder == observed.isBundleOrder &&
            expected.isMultiStopOrder == observed.isMultiStopOrder

    fun uniqueIndex(expected: RideRuleInput, cards: List<RideRuleInput>): Int? {
        val matching = cards.indices.filter { same(expected, cards[it]) }
        return matching.singleOrNull()
    }
    /** Select the CURRENT one-and-only-one matching card, independent of
     * stale AccessibilityNodeInfo handles or card ordering. Null means no tap.
     */
    fun <T> selectUnique(
        expected: RideRuleInput, currentCards: List<T>, offer: (T) -> RideRuleInput
    ): T? = currentCards.filter { same(expected, offer(it)) }.singleOrNull()

}
