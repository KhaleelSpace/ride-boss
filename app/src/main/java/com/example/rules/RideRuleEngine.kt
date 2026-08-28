package com.example.rules

import com.example.model.AreaAction
import com.example.model.DistanceFilterConfig
import com.example.model.GoToGroup
import com.example.model.NoGoArea
import com.example.model.OutOfRangeAction
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import com.example.model.RuleDecision
import com.example.model.RuleScope

class RideRuleEngine {

    fun evaluateRide(
        input: RideRuleInput,
        filterConfig: RideFilterConfig,
        noGoAreas: List<NoGoArea>,
        goToGroups: List<GoToGroup>
    ): RideRuleResult {
        val startTime = System.currentTimeMillis()

        // 1. PRIORITY 1: NO GO / Danger Areas Check
        val matchedNoGo = findMatchedNoGoArea(input.pickupArea, input.dropArea, noGoAreas)
        if (matchedNoGo != null) {
            val decision = when (matchedNoGo.preferredAction) {
                AreaAction.REJECT -> RuleDecision.REJECT
                AreaAction.SKIP -> RuleDecision.SKIP
                AreaAction.IGNORE -> RuleDecision.IGNORE
            }
            return RideRuleResult(
                decision = decision,
                reason = "Matched Danger / NO GO Area: '${matchedNoGo.name}'",
                appliedRule = "NO_GO_AREA_RULE",
                processingTimeMs = System.currentTimeMillis() - startTime,
                matchedArea = matchedNoGo.name
            )
        }

        // 2. PRIORITY 2: Platform Settings Check
        val isPlatformEnabled = when (input.platform) {
            RidePlatform.RAPIDO -> filterConfig.rapidoEnabled
            RidePlatform.UBER -> filterConfig.uberEnabled
            RidePlatform.OLA -> filterConfig.olaEnabled
        }

        if (!isPlatformEnabled) {
            return RideRuleResult(
                decision = RuleDecision.IGNORE,
                reason = "Platform ${input.platform.displayName} is disabled in filters",
                appliedRule = "PLATFORM_DISABLED_RULE",
                processingTimeMs = System.currentTimeMillis() - startTime
            )
        }

        // 3. PRIORITY 3: Fare / Amount Filter Check
        if (filterConfig.fareFilterConfig.isEnabled) {
            val fareConfig = filterConfig.fareFilterConfig
            val outOfFareDecision = when (fareConfig.outOfRangeAction) {
                OutOfRangeAction.REJECT -> RuleDecision.REJECT
                OutOfRangeAction.SKIP -> RuleDecision.SKIP
                OutOfRangeAction.IGNORE -> RuleDecision.IGNORE
            }

            if (input.fareInRupees < fareConfig.minFareRupees) {
                return RideRuleResult(
                    decision = outOfFareDecision,
                    reason = "Booking fare (₹${input.fareInRupees.toInt()}) is below minimum configured fare (₹${fareConfig.minFareRupees.toInt()})",
                    appliedRule = "MIN_FARE_FILTER_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }

            if (fareConfig.isMaxFareEnabled && input.fareInRupees > fareConfig.maxFareRupees) {
                return RideRuleResult(
                    decision = outOfFareDecision,
                    reason = "Booking fare (₹${input.fareInRupees.toInt()}) exceeds maximum configured fare (₹${fareConfig.maxFareRupees.toInt()})",
                    appliedRule = "MAX_FARE_FILTER_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }
        }

        // 4. Resolve active Distance Config (Global vs Per-Platform)

        val distanceConfig = if (filterConfig.ruleScope == RuleScope.PER_PLATFORM) {
            when (input.platform) {
                RidePlatform.RAPIDO -> filterConfig.rapidoDistanceConfig
                RidePlatform.UBER -> filterConfig.uberDistanceConfig
                RidePlatform.OLA -> filterConfig.olaDistanceConfig
            }
        } else {
            filterConfig.globalDistanceConfig
        }

        val outOfRangeDecision = when (filterConfig.outOfRangeAction) {
            OutOfRangeAction.REJECT -> RuleDecision.REJECT
            OutOfRangeAction.SKIP -> RuleDecision.SKIP
            OutOfRangeAction.IGNORE -> RuleDecision.IGNORE
        }

        // 4. PRIORITY 3: General Distance Criteria Check
        if (distanceConfig.isEnabled) {
            if (input.pickupDistanceKm < distanceConfig.minPickupDistanceKm) {
                return RideRuleResult(
                    decision = outOfRangeDecision,
                    reason = "Pickup distance (${input.pickupDistanceKm} km) is below minimum (${distanceConfig.minPickupDistanceKm} km)",
                    appliedRule = "MIN_PICKUP_DISTANCE_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }
            if (input.pickupDistanceKm > distanceConfig.maxPickupDistanceKm) {
                return RideRuleResult(
                    decision = outOfRangeDecision,
                    reason = "Pickup distance (${input.pickupDistanceKm} km) exceeds maximum (${distanceConfig.maxPickupDistanceKm} km)",
                    appliedRule = "MAX_PICKUP_DISTANCE_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }
            if (input.dropDistanceKm < distanceConfig.minDropDistanceKm) {
                return RideRuleResult(
                    decision = outOfRangeDecision,
                    reason = "Drop distance (${input.dropDistanceKm} km) is below minimum (${distanceConfig.minDropDistanceKm} km)",
                    appliedRule = "MIN_DROP_DISTANCE_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }
            if (input.dropDistanceKm > distanceConfig.maxDropDistanceKm) {
                return RideRuleResult(
                    decision = outOfRangeDecision,
                    reason = "Drop distance (${input.dropDistanceKm} km) exceeds maximum (${distanceConfig.maxDropDistanceKm} km)",
                    appliedRule = "MAX_DROP_DISTANCE_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }
        }

        // 5. PRIORITY 4: GO TO / Home Area Check
        val enabledGoToGroups = goToGroups.filter { it.isEnabled && it.areas.isNotEmpty() }
        if (enabledGoToGroups.isNotEmpty()) {
            val matchedGroup = findMatchedGoToGroup(input.dropArea, enabledGoToGroups)
            if (matchedGroup != null) {
                // Check if distance satisfies specific group limits
                val withinGroupPickup = input.pickupDistanceKm in matchedGroup.minPickupDistanceKm..matchedGroup.maxPickupDistanceKm
                val withinGroupDrop = input.dropDistanceKm in matchedGroup.minDropDistanceKm..matchedGroup.maxDropDistanceKm

                return if (withinGroupPickup && withinGroupDrop) {
                    RideRuleResult(
                        decision = RuleDecision.ACCEPT,
                        reason = "Matched preferred GO TO Group: '${matchedGroup.name}' within distance limits",
                        appliedRule = "GO_TO_AREA_ACCEPT_RULE",
                        processingTimeMs = System.currentTimeMillis() - startTime,
                        matchedArea = matchedGroup.name
                    )
                } else {
                    RideRuleResult(
                        decision = outOfRangeDecision,
                        reason = "Matched GO TO Group '${matchedGroup.name}' but distance is outside group limits",
                        appliedRule = "GO_TO_DISTANCE_MISMATCH_RULE",
                        processingTimeMs = System.currentTimeMillis() - startTime,
                        matchedArea = matchedGroup.name
                    )
                }
            }
        }

        // 6. PRIORITY 5: Standard Accept Criteria Met
        return RideRuleResult(
            decision = RuleDecision.ACCEPT,
            reason = "Ride fulfills all configured distance and platform rules",
            appliedRule = "STANDARD_ACCEPT_RULE",
            processingTimeMs = System.currentTimeMillis() - startTime
        )
    }

    private fun findMatchedNoGoArea(
        pickupArea: String,
        dropArea: String,
        noGoAreas: List<NoGoArea>
    ): NoGoArea? {
        val cleanPickup = pickupArea.trim().lowercase()
        val cleanDrop = dropArea.trim().lowercase()

        return noGoAreas.firstOrNull { area ->
            if (!area.isEnabled) return@firstOrNull false
            val target = area.name.trim().lowercase()
            if (target.isEmpty()) return@firstOrNull false
            cleanPickup.contains(target) || cleanDrop.contains(target)
        }
    }

    private fun findMatchedGoToGroup(
        dropArea: String,
        goToGroups: List<GoToGroup>
    ): GoToGroup? {
        val cleanDrop = dropArea.trim().lowercase()

        return goToGroups.firstOrNull { group ->
            group.areas.any { areaName ->
                val target = areaName.trim().lowercase()
                target.isNotEmpty() && cleanDrop.contains(target)
            }
        }
    }
}
