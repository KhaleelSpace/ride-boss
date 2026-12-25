package com.example.model

internal class SmartOrderSkipTracker {
    private val lock = Any()
    private var consecutiveSmartSkips = 0

    fun evaluateIfEligible(
        offer: RideRuleInput,
        ruleResult: RideRuleResult,
        filterConfig: RideFilterConfig,
        liveRuntime: Boolean,
        autoAcceptEnabled: Boolean
    ): SmartOrderEvaluation? {
        val eligible =
            liveRuntime &&
            offer.platform == RidePlatform.RAPIDO &&
            filterConfig.isSmartOrderAcceptEnabled &&
            autoAcceptEnabled &&
            ruleResult.decision == RuleDecision.ACCEPT &&
            (!offer.isBundleOrder || filterConfig.isBundleOrdersEnabled) &&
            (!offer.isMultiStopOrder || filterConfig.isMultiStopOrdersEnabled)

        if (!eligible) return null

        return synchronized(lock) {
            val evaluation = try {
                SmartOrderScorer.evaluate(
                    offer = offer,
                    consecutiveSmartSkips = consecutiveSmartSkips,
                    // RideRuleEngine sets matchedWord only for an accepted exact GO TO sub-area match.
                    hasExactGoToMatch = !ruleResult.matchedWord.isNullOrBlank()
                )
            } catch (error: Exception) {
                SmartOrderEvaluation(
                    score = null,
                    decision = SmartOrderDecision.SKIP_MISSING_DATA,
                    reason = "Scoring failed closed: ${error.message ?: error.javaClass.simpleName}"
                )
            }

            when (evaluation.decision) {
                SmartOrderDecision.ACCEPT_TARGET,
                SmartOrderDecision.ACCEPT_FALLBACK -> consecutiveSmartSkips = 0

                SmartOrderDecision.SKIP_WAITING_FOR_BETTER,
                SmartOrderDecision.SKIP_BELOW_FALLBACK,
                SmartOrderDecision.SKIP_SAFETY_FLOOR,
                SmartOrderDecision.SKIP_MISSING_DATA ->
                    consecutiveSmartSkips = (consecutiveSmartSkips + 1)
                        .coerceAtMost(SmartOrderScorer.MAX_CONSECUTIVE_SKIPS)
            }
            evaluation
        }
    }

    fun reset() {
        synchronized(lock) {
            consecutiveSmartSkips = 0
        }
    }
}
