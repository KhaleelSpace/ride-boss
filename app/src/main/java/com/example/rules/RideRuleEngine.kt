package com.example.rules

import com.example.model.AreaAction
import com.example.model.FilterMode
import com.example.model.GoToGroup
import com.example.model.NoGoArea
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import com.example.model.RuleDecision

class RideRuleEngine {

    fun evaluateRide(
        input: RideRuleInput,
        filterConfig: RideFilterConfig,
        noGoAreas: List<NoGoArea> = emptyList(),
        goToGroups: List<GoToGroup> = emptyList()
    ): RideRuleResult {
        val startTime = System.currentTimeMillis()

        // 1. Check Platform Enabled
        val isPlatformEnabled = when (input.platform) {
            RidePlatform.RAPIDO -> filterConfig.rapidoEnabled
            RidePlatform.UBER -> filterConfig.uberEnabled
            RidePlatform.OLA -> filterConfig.olaEnabled
        }

        if (!isPlatformEnabled) {
            return RideRuleResult(
                decision = RuleDecision.IGNORE,
                reason = "Platform ${input.platform.displayName} is disabled in settings",
                appliedRule = "PLATFORM_DISABLED_RULE",
                processingTimeMs = System.currentTimeMillis() - startTime
            )
        }

        // 2. PRIORITY 1: NO GO / Danger Areas Check
        val matchedNoGo = findMatchedNoGoArea(input.pickupArea, input.dropArea, noGoAreas)
        if (matchedNoGo != null) {
            val decision = when (matchedNoGo.preferredAction) {
                AreaAction.REJECT -> if (filterConfig.isAutoRejectBadOrdersEnabled) RuleDecision.REJECT else RuleDecision.IGNORE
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

        // 3. FASTEST MODE
        // When Fastest Mode is ON:
        // - ignores Fare/Distance/Both conditions
        // - does not wait for drop-location parsing
        // - first valid supported offer becomes eligible for ACCEPT
        if (filterConfig.isFastestModeEnabled) {
            return RideRuleResult(
                decision = RuleDecision.ACCEPT,
                reason = "Fastest Mode active: accepted first valid offer on ${input.platform.displayName}",
                appliedRule = "FASTEST_MODE_RULE",
                processingTimeMs = System.currentTimeMillis() - startTime
            )
        }

        // 4. FARE FILTER CHECK (if Mode is FARE or BOTH)
        val shouldCheckFare = filterConfig.filterMode == FilterMode.FARE || filterConfig.filterMode == FilterMode.BOTH
        if (shouldCheckFare) {
            val fareConfig = filterConfig.fareFilterConfig
            val minFare = fareConfig.minFareRupees
            val maxFare = fareConfig.maxFareRupees

            if (minFare != null && input.fareInRupees < minFare) {
                val decision = if (filterConfig.isAutoRejectBadOrdersEnabled) RuleDecision.REJECT else RuleDecision.IGNORE
                return RideRuleResult(
                    decision = decision,
                    reason = "Booking fare (₹${input.fareInRupees.toInt()}) is below minimum configured fare (₹${minFare.toInt()})",
                    appliedRule = "MIN_FARE_FILTER_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }

            if (maxFare != null && input.fareInRupees > maxFare) {
                val decision = if (filterConfig.isAutoRejectBadOrdersEnabled) RuleDecision.REJECT else RuleDecision.IGNORE
                return RideRuleResult(
                    decision = decision,
                    reason = "Booking fare (₹${input.fareInRupees.toInt()}) exceeds maximum configured fare (₹${maxFare.toInt()})",
                    appliedRule = "MAX_FARE_FILTER_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }
        }

        // 5. DISTANCE FILTER CHECK (if Mode is DISTANCE or BOTH)
        val shouldCheckDistance = filterConfig.filterMode == FilterMode.DISTANCE || filterConfig.filterMode == FilterMode.BOTH
        if (shouldCheckDistance) {
            val distConfig = filterConfig.distanceFilterConfig
            val maxPickup = distConfig.maxPickupDistanceKm
            val maxDrop = distConfig.maxDropDistanceKm

            if (maxPickup != null && input.pickupDistanceKm != null && input.pickupDistanceKm > maxPickup) {
                val decision = if (filterConfig.isAutoRejectBadOrdersEnabled) RuleDecision.REJECT else RuleDecision.IGNORE
                return RideRuleResult(
                    decision = decision,
                    reason = "Pickup distance (${input.pickupDistanceKm} km) exceeds maximum limit ($maxPickup km)",
                    appliedRule = "MAX_PICKUP_DISTANCE_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }

            if (maxDrop != null && input.dropDistanceKm != null && input.dropDistanceKm > maxDrop) {
                val decision = if (filterConfig.isAutoRejectBadOrdersEnabled) RuleDecision.REJECT else RuleDecision.IGNORE
                return RideRuleResult(
                    decision = decision,
                    reason = "Drop distance (${input.dropDistanceKm} km) exceeds maximum limit ($maxDrop km)",
                    appliedRule = "MAX_DROP_DISTANCE_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }
        }

        // 6. GO TO / Preferred Destination Area Check
        val enabledGoToGroups = goToGroups.filter { it.isEnabled && it.areas.isNotEmpty() }
        if (enabledGoToGroups.isNotEmpty()) {
            val matchedGroup = findMatchedGoToGroup(input.dropArea, enabledGoToGroups)
            if (matchedGroup != null) {
                val withinPickup = input.pickupDistanceKm == null || (input.pickupDistanceKm in matchedGroup.minPickupDistanceKm..matchedGroup.maxPickupDistanceKm)
                val withinDrop = input.dropDistanceKm == null || (input.dropDistanceKm in matchedGroup.minDropDistanceKm..matchedGroup.maxDropDistanceKm)

                return if (withinPickup && withinDrop) {
                    RideRuleResult(
                        decision = RuleDecision.ACCEPT,
                        reason = "Matched preferred GO TO Group: '${matchedGroup.name}'",
                        appliedRule = "GO_TO_AREA_ACCEPT_RULE",
                        processingTimeMs = System.currentTimeMillis() - startTime,
                        matchedArea = matchedGroup.name
                    )
                } else {
                    val decision = if (filterConfig.isAutoRejectBadOrdersEnabled) RuleDecision.REJECT else RuleDecision.IGNORE
                    RideRuleResult(
                        decision = decision,
                        reason = "Matched GO TO Group '${matchedGroup.name}' but distance exceeds group limits",
                        appliedRule = "GO_TO_DISTANCE_MISMATCH_RULE",
                        processingTimeMs = System.currentTimeMillis() - startTime,
                        matchedArea = matchedGroup.name
                    )
                }
            }
        }

        // 7. Standard Accept: All active rules satisfied
        val modeLabel = filterConfig.filterMode.displayName
        return RideRuleResult(
            decision = RuleDecision.ACCEPT,
            reason = "Ride meets all active $modeLabel filter criteria (Fare: ₹${input.fareInRupees.toInt()}, Pickup: ${input.pickupDistanceKm?.toString() ?: "unknown"} km, Drop: ${input.dropDistanceKm?.toString() ?: "unknown"} km)",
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
