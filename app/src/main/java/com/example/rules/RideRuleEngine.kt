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

        // 2. FASTEST MODE (Pickup-distance-only fastest acceptance)
        // Fastest Mode ON = Pickup-distance-only fastest acceptance.
        // Ignores Fare, Drop distance, normal Filter Mode, GO TO destination filtering.
        // Does not use GO TO/NO GO/Fare/Drop rules.
        // Must check: Pickup distance <= Fastest Mode Maximum Pickup.
        // Missing/Unknown Pickup distance: do NOT auto-accept; never invent a distance.
        if (filterConfig.isFastestModeEnabled) {
            val fastestMaxPickup = filterConfig.distanceFilterConfig.maxPickupDistanceKm

            if (input.pickupDistanceKm == null) {
                val decision = if (filterConfig.isAutoRejectBadOrdersEnabled) RuleDecision.REJECT else RuleDecision.IGNORE
                return RideRuleResult(
                    decision = decision,
                    reason = "Fastest Mode: Pickup distance unknown/missing; auto-accept prevented",
                    appliedRule = "FASTEST_MODE_UNKNOWN_PICKUP_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }

            if (fastestMaxPickup != null && input.pickupDistanceKm > fastestMaxPickup) {
                val decision = if (filterConfig.isAutoRejectBadOrdersEnabled) RuleDecision.REJECT else RuleDecision.IGNORE
                return RideRuleResult(
                    decision = decision,
                    reason = "Fastest Mode: Pickup ${input.pickupDistanceKm} km > Max $fastestMaxPickup km",
                    appliedRule = "FASTEST_MODE_MAX_PICKUP_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }

            return RideRuleResult(
                decision = RuleDecision.ACCEPT,
                reason = "Fastest Mode: Pickup ${input.pickupDistanceKm} km <= Max ${fastestMaxPickup ?: "unlimited"} km",
                appliedRule = "FASTEST_MODE_RULE",
                processingTimeMs = System.currentTimeMillis() - startTime
            )
        }

        // 3. PRIORITY 1: NO GO Areas Check
        // When a NO GO area is enabled:
        // any order whose Drop matches that enabled NO GO area must NEVER be accepted.
        // NO GO restrictions apply to Drop/Destination only (Pickup from NO GO remains allowed).
        // NO GO has higher priority than GO TO.
        // If an order matches both: NO GO wins -> do not Accept.
        // Auto-Reject ON -> RuleDecision.REJECT, Auto-Reject OFF -> RuleDecision.IGNORE.
        val matchedNoGo = findMatchedNoGoArea(input.dropArea, noGoAreas)
        if (matchedNoGo != null) {
            val decision = if (filterConfig.isAutoRejectBadOrdersEnabled) RuleDecision.REJECT else RuleDecision.IGNORE
            return RideRuleResult(
                decision = decision,
                reason = "Matched Danger / NO GO Drop Area: '${matchedNoGo.name}'",
                appliedRule = "NO_GO_AREA_RULE",
                processingTimeMs = System.currentTimeMillis() - startTime,
                matchedArea = matchedNoGo.name
            )
        }

        // 4. PRIORITY 2: GO TO Areas Check
        // When GO TO is enabled and one or more GO TO areas are ON:
        // Ride Boss should ACCEPT only orders whose Drop/Destination area matches one of the enabled GO TO areas.
        // Orders going to other areas are NOT eligible for Accept.
        // Multiple enabled GO TO areas use OR logic: Charminar OR Falaknuma OR ...
        // GO TO mismatch/distance failures: Auto-Reject ON -> REJECT, Auto-Reject OFF -> IGNORE.
        val enabledGoToGroups = goToGroups.filter { it.isEnabled && (it.name.isNotBlank() || it.areas.isNotEmpty()) }
        var matchedGoToGroup: GoToGroup? = null
        if (enabledGoToGroups.isNotEmpty()) {
            val goToDecision = if (filterConfig.isAutoRejectBadOrdersEnabled) RuleDecision.REJECT else RuleDecision.IGNORE
            matchedGoToGroup = findMatchedGoToGroup(input.dropArea, enabledGoToGroups)
            if (matchedGoToGroup == null) {
                return RideRuleResult(
                    decision = goToDecision,
                    reason = "Drop area '${input.dropArea}' does not match any enabled GO TO area",
                    appliedRule = "GO_TO_AREA_MISMATCH_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }

            // Check group-specific distance limits
            if (input.pickupDistanceKm == null) {
                return RideRuleResult(
                    decision = goToDecision,
                    reason = "Pickup distance missing for GO TO evaluation (max: ${matchedGoToGroup.maxPickupDistanceKm} km)",
                    appliedRule = "GO_TO_DISTANCE_MISMATCH_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime,
                    matchedArea = matchedGoToGroup.name
                )
            }

            if (input.pickupDistanceKm > matchedGoToGroup.maxPickupDistanceKm) {
                return RideRuleResult(
                    decision = goToDecision,
                    reason = "Pickup ${input.pickupDistanceKm} km > GO TO max ${matchedGoToGroup.maxPickupDistanceKm} km",
                    appliedRule = "GO_TO_DISTANCE_MISMATCH_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime,
                    matchedArea = matchedGoToGroup.name
                )
            }

            if (input.dropDistanceKm != null && input.dropDistanceKm > matchedGoToGroup.maxDropDistanceKm) {
                return RideRuleResult(
                    decision = goToDecision,
                    reason = "Drop ${input.dropDistanceKm} km > GO TO max ${matchedGoToGroup.maxDropDistanceKm} km",
                    appliedRule = "GO_TO_DISTANCE_MISMATCH_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime,
                    matchedArea = matchedGoToGroup.name
                )
            }
        }

        // 5. PRIORITY 3: FILTER CRITERIA EVALUATION BY MODE
        // FARE ONLY: evaluate only Minimum Fare / Maximum Fare. Completely ignore Pickup and Drop Distance limits.
        // DISTANCE ONLY: evaluate only Maximum Pickup and Maximum Drop Distance. Completely ignore Minimum and Maximum Fare.
        // BOTH: evaluate Fare + Pickup Distance + Drop Distance. All enabled criteria must pass.
        // Auto-Reject: respects selected filter mode only (Auto-Reject ON -> REJECT failing active criteria, OFF -> IGNORE).
        val evaluateFare = filterConfig.filterMode == FilterMode.FARE || filterConfig.filterMode == FilterMode.BOTH
        val evaluateDistance = filterConfig.filterMode == FilterMode.DISTANCE || filterConfig.filterMode == FilterMode.BOTH

        // Fare Evaluation (strictly bypassed when Filter Mode is DISTANCE)
        if (evaluateFare) {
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

        // Distance Evaluation (strictly bypassed when Filter Mode is FARE)
        if (evaluateDistance) {
            val distConfig = filterConfig.distanceFilterConfig
            val maxPickup = distConfig.maxPickupDistanceKm
            val maxDrop = distConfig.maxDropDistanceKm

            if (maxPickup != null && input.pickupDistanceKm != null && input.pickupDistanceKm > maxPickup) {
                val decision = if (filterConfig.isAutoRejectBadOrdersEnabled) RuleDecision.REJECT else RuleDecision.IGNORE
                return RideRuleResult(
                    decision = decision,
                    reason = "Pickup ${input.pickupDistanceKm} km > Max $maxPickup km",
                    appliedRule = "MAX_PICKUP_DISTANCE_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }

            if (maxDrop != null && input.dropDistanceKm != null && input.dropDistanceKm > maxDrop) {
                val decision = if (filterConfig.isAutoRejectBadOrdersEnabled) RuleDecision.REJECT else RuleDecision.IGNORE
                return RideRuleResult(
                    decision = decision,
                    reason = "Drop ${input.dropDistanceKm} km > Max $maxDrop km",
                    appliedRule = "MAX_DROP_DISTANCE_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }
        }

        // 7. Accept: All active rules satisfied
        if (matchedGoToGroup != null) {
            return RideRuleResult(
                decision = RuleDecision.ACCEPT,
                reason = "Matched preferred GO TO Group: '${matchedGoToGroup.name}'",
                appliedRule = "GO_TO_AREA_ACCEPT_RULE",
                processingTimeMs = System.currentTimeMillis() - startTime,
                matchedArea = matchedGoToGroup.name
            )
        }

        val modeDetails = when (filterConfig.filterMode) {
            FilterMode.DISTANCE -> "Distance filter criteria (Pickup: ${input.pickupDistanceKm?.toString() ?: "unknown"} km, Drop: ${input.dropDistanceKm?.toString() ?: "unknown"} km)"
            FilterMode.FARE -> "Fare filter criteria (Fare: ₹${input.fareInRupees.toInt()})"
            FilterMode.BOTH -> "Both Fare & Distance filter criteria (Fare: ₹${input.fareInRupees.toInt()}, Pickup: ${input.pickupDistanceKm?.toString() ?: "unknown"} km, Drop: ${input.dropDistanceKm?.toString() ?: "unknown"} km)"
        }
        return RideRuleResult(
            decision = RuleDecision.ACCEPT,
            reason = "Ride meets active $modeDetails",
            appliedRule = "STANDARD_ACCEPT_RULE",
            processingTimeMs = System.currentTimeMillis() - startTime
        )
    }

    private fun findMatchedNoGoArea(
        dropArea: String,
        noGoAreas: List<NoGoArea>
    ): NoGoArea? {
        val cleanDrop = dropArea.trim().lowercase()
        if (cleanDrop.isEmpty()) return null

        return noGoAreas.firstOrNull { area ->
            if (!area.isEnabled) return@firstOrNull false
            val target = area.name.trim().lowercase()
            if (target.isEmpty()) return@firstOrNull false
            cleanDrop.contains(target) || (cleanDrop.length >= 3 && target.contains(cleanDrop))
        }
    }

    private fun findMatchedGoToGroup(
        dropArea: String,
        goToGroups: List<GoToGroup>
    ): GoToGroup? {
        val cleanDrop = dropArea.trim().lowercase()
        if (cleanDrop.isEmpty()) return null

        return goToGroups.firstOrNull { group ->
            if (!group.isEnabled) return@firstOrNull false
            val nameTarget = group.name.trim().lowercase()
            val matchesName = nameTarget.isNotEmpty() && (cleanDrop.contains(nameTarget) || (cleanDrop.length >= 3 && nameTarget.contains(cleanDrop)))
            val matchesArea = group.areas.any { areaName ->
                val target = areaName.trim().lowercase()
                target.isNotEmpty() && (cleanDrop.contains(target) || (cleanDrop.length >= 3 && target.contains(cleanDrop)))
            }
            matchesName || matchesArea
        }
    }
}
