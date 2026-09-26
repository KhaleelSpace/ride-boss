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

        // 0. BUNDLE ORDERS
        // OFF = preserve existing behavior and ignore Bundle Orders.
        // ON = evaluate them exactly like other Rapido offers through Filters + Area Preferences.
        if (input.isBundleOrder && !filterConfig.isBundleOrdersEnabled) {
            return RideRuleResult(
                decision = RuleDecision.IGNORE,
                reason = "Bundle Order disabled",
                appliedRule = "RAPIDO_BUNDLE_IGNORED",
                processingTimeMs = System.currentTimeMillis() - startTime
            )
        }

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

        // A failing active criterion is surfaced when either the Bad Ride Filter alert
        // or the separate Auto Decline action is enabled. The coordinator decides
        // whether to alert, decline, or both.
        val badRideDecision = if (
            filterConfig.isAutoRejectBadOrdersEnabled || filterConfig.isAutoDeclineBadRidesEnabled
        ) RuleDecision.REJECT else RuleDecision.IGNORE

        // 2. FASTEST MODE (Pickup-distance-only fastest acceptance)
        // Fastest Mode ON = Pickup-distance-only fastest acceptance.
        // Ignores Fare, Drop distance, normal Filter Mode, GO TO destination filtering.
        // Does not use GO TO/NO GO/Fare/Drop rules.
        // Must check: Pickup distance <= Fastest Mode Maximum Pickup.
        // Missing/Unknown Pickup distance: do NOT auto-accept; never invent a distance.
        if (filterConfig.isFastestModeEnabled) {
            val fastestMaxPickup = filterConfig.distanceFilterConfig.maxPickupDistanceKm

            if (input.pickupDistanceKm == null) {
                val decision = badRideDecision
                return RideRuleResult(
                    decision = decision,
                    reason = "Fastest Mode: Pickup distance unknown/missing; auto-accept prevented",
                    appliedRule = "FASTEST_MODE_UNKNOWN_PICKUP_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }

            if (fastestMaxPickup != null && input.pickupDistanceKm > fastestMaxPickup) {
                val decision = badRideDecision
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
            val decision = badRideDecision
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
        val enabledGoToGroups = goToGroups.filter { it.isEnabled && (it.name.isNotBlank() || it.areas.isNotEmpty()) }
        var matchedGoToGroup: GoToGroup? = null
        if (enabledGoToGroups.isNotEmpty()) {
            val goToDecision = badRideDecision
            matchedGoToGroup = findMatchedGoToGroup(input.dropArea, enabledGoToGroups)
            if (matchedGoToGroup == null) {
                return RideRuleResult(
                    decision = goToDecision,
                    reason = "Drop area '${input.dropArea}' does not match any enabled GO TO area",
                    appliedRule = "GO_TO_AREA_MISMATCH_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }
        }

        // 5. PRIORITY 3: FILTER CRITERIA EVALUATION
        val evaluateFare = filterConfig.filterMode == FilterMode.FARE || filterConfig.filterMode == FilterMode.BOTH
        val evaluateDistance = filterConfig.filterMode == FilterMode.DISTANCE || filterConfig.filterMode == FilterMode.BOTH
        val failDecision = badRideDecision

        // --- 1. MINIMUM FARE CRITERION ---
        if (matchedGoToGroup != null && matchedGoToGroup.overrideMinFare) {
            val groupMinFare = matchedGoToGroup.minFareRupees
            if (groupMinFare != null && input.fareInRupees < groupMinFare) {
                return RideRuleResult(
                    decision = failDecision,
                    reason = "Fare ₹${input.fareInRupees.toInt()} is below GO TO minimum ₹${groupMinFare.toInt()}",
                    appliedRule = "MIN_FARE_FILTER_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime,
                    matchedArea = matchedGoToGroup.name
                )
            }
        } else {
            if (evaluateFare) {
                val globalMinFare = filterConfig.fareFilterConfig.minFareRupees
                if (globalMinFare != null && input.fareInRupees < globalMinFare) {
                    return RideRuleResult(
                        decision = failDecision,
                        reason = "Fare ₹${input.fareInRupees.toInt()} is below minimum ₹${globalMinFare.toInt()}",
                        appliedRule = "MIN_FARE_FILTER_RULE",
                        processingTimeMs = System.currentTimeMillis() - startTime,
                        matchedArea = matchedGoToGroup?.name
                    )
                }
            }
        }

        // --- 2. MAXIMUM FARE CRITERION ---
        if (matchedGoToGroup != null && matchedGoToGroup.overrideMaxFare) {
            val groupMaxFare = matchedGoToGroup.maxFareRupees
            if (groupMaxFare != null && input.fareInRupees > groupMaxFare) {
                return RideRuleResult(
                    decision = failDecision,
                    reason = "Fare ₹${input.fareInRupees.toInt()} exceeds GO TO maximum ₹${groupMaxFare.toInt()}",
                    appliedRule = "MAX_FARE_FILTER_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime,
                    matchedArea = matchedGoToGroup.name
                )
            }
        } else {
            if (evaluateFare) {
                val globalMaxFare = filterConfig.fareFilterConfig.maxFareRupees
                if (globalMaxFare != null && input.fareInRupees > globalMaxFare) {
                    return RideRuleResult(
                        decision = failDecision,
                        reason = "Fare ₹${input.fareInRupees.toInt()} exceeds maximum ₹${globalMaxFare.toInt()}",
                        appliedRule = "MAX_FARE_FILTER_RULE",
                        processingTimeMs = System.currentTimeMillis() - startTime,
                        matchedArea = matchedGoToGroup?.name
                    )
                }
            }
        }

        // --- 3. MAXIMUM PICKUP DISTANCE CRITERION ---
        if (matchedGoToGroup != null && matchedGoToGroup.overrideMaxPickupDistance) {
            val groupMaxPickup = matchedGoToGroup.maxPickupDistanceKm
            if (groupMaxPickup != null) {
                if (input.pickupDistanceKm == null) {
                    return RideRuleResult(
                        decision = failDecision,
                        reason = "Pickup distance missing for GO TO evaluation (max: $groupMaxPickup km)",
                        appliedRule = "GO_TO_DISTANCE_MISMATCH_RULE",
                        processingTimeMs = System.currentTimeMillis() - startTime,
                        matchedArea = matchedGoToGroup.name
                    )
                } else if (input.pickupDistanceKm > groupMaxPickup) {
                    return RideRuleResult(
                        decision = failDecision,
                        reason = "Pickup ${input.pickupDistanceKm} km > GO TO max $groupMaxPickup km",
                        appliedRule = "GO_TO_DISTANCE_MISMATCH_RULE",
                        processingTimeMs = System.currentTimeMillis() - startTime,
                        matchedArea = matchedGoToGroup.name
                    )
                }
            }
        } else {
            if (evaluateDistance) {
                val globalMaxPickup = filterConfig.distanceFilterConfig.maxPickupDistanceKm
                if (globalMaxPickup != null && input.pickupDistanceKm != null && input.pickupDistanceKm > globalMaxPickup) {
                    return RideRuleResult(
                        decision = failDecision,
                        reason = "Pickup distance ${input.pickupDistanceKm} km exceeds your limit of $globalMaxPickup km",
                        appliedRule = "MAX_PICKUP_DISTANCE_RULE",
                        processingTimeMs = System.currentTimeMillis() - startTime,
                        matchedArea = matchedGoToGroup?.name
                    )
                }
            }
        }

        // --- 4. MAXIMUM DROP DISTANCE CRITERION ---
        if (matchedGoToGroup != null && matchedGoToGroup.overrideMaxDropDistance) {
            val groupMaxDrop = matchedGoToGroup.maxDropDistanceKm
            if (groupMaxDrop != null && input.dropDistanceKm != null && input.dropDistanceKm > groupMaxDrop) {
                return RideRuleResult(
                    decision = failDecision,
                    reason = "Drop ${input.dropDistanceKm} km > GO TO max $groupMaxDrop km",
                    appliedRule = "GO_TO_DISTANCE_MISMATCH_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime,
                    matchedArea = matchedGoToGroup.name
                )
            }
        } else {
            if (evaluateDistance) {
                val globalMaxDrop = filterConfig.distanceFilterConfig.maxDropDistanceKm
                if (globalMaxDrop != null && input.dropDistanceKm != null && input.dropDistanceKm > globalMaxDrop) {
                    return RideRuleResult(
                        decision = failDecision,
                        reason = "Drop distance ${input.dropDistanceKm} km exceeds your limit of $globalMaxDrop km",
                        appliedRule = "MAX_DROP_DISTANCE_RULE",
                        processingTimeMs = System.currentTimeMillis() - startTime,
                        matchedArea = matchedGoToGroup?.name
                    )
                }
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

        return noGoAreas.firstOrNull { group ->
            if (!group.isEnabled) return@firstOrNull false
            // ONLY Sub-Area Names match! Group Name must NOT match!
            group.areas.any { areaName ->
                val target = areaName.trim().lowercase()
                target.isNotEmpty() && (cleanDrop.contains(target) || (cleanDrop.length >= 3 && target.contains(cleanDrop)))
            }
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
            // ONLY Sub-Area Names match! Group Name must NOT match!
            group.areas.any { areaName ->
                val target = areaName.trim().lowercase()
                target.isNotEmpty() && (cleanDrop.contains(target) || (cleanDrop.length >= 3 && target.contains(cleanDrop)))
            }
        }
    }
}
