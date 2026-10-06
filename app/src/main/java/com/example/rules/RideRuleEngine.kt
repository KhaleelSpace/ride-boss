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

        // A failing active criterion is surfaced when either the Bad Ride Alert
        // or the separate Auto Reject action is enabled. The coordinator decides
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
        // Home Settings = Home Global Filter Mode + Main Filter OR Filter 2.
        // Custom Area Settings = this GO TO group's own saved criteria only.
        // This is eligibility logic only; the final Rapido Accept execution path is unchanged.
        val evaluateFare = filterConfig.filterMode == FilterMode.FARE || filterConfig.filterMode == FilterMode.BOTH
        val evaluateDistance = filterConfig.filterMode == FilterMode.DISTANCE || filterConfig.filterMode == FilterMode.BOTH
        val failDecision = badRideDecision

        val matchedGoToUsesCustomSettings = matchedGoToGroup?.let { group ->
            group.overrideMinFare ||
                group.overrideMaxFare ||
                group.overrideMaxPickupDistance ||
                group.overrideMaxDropDistance
        } == true

        fun evaluateCustomGoTo(group: GoToGroup): Pair<String, String>? {
            if (evaluateFare && group.overrideMinFare) {
                val minFare = group.minFareRupees
                if (minFare != null && input.fareInRupees < minFare) {
                    return "GO TO Custom: Fare ₹${input.fareInRupees.toInt()} is below minimum ₹${minFare.toInt()}" to "MIN_FARE_FILTER_RULE"
                }
            }

            // Keep legacy/custom Max Fare fully backward-compatible.
            if (evaluateFare && group.overrideMaxFare) {
                val maxFare = group.maxFareRupees
                if (maxFare != null && input.fareInRupees > maxFare) {
                    return "GO TO Custom: Fare ₹${input.fareInRupees.toInt()} exceeds maximum ₹${maxFare.toInt()}" to "MAX_FARE_FILTER_RULE"
                }
            }

            if (evaluateDistance && group.overrideMaxPickupDistance) {
                val maxPickup = group.maxPickupDistanceKm
                if (maxPickup != null) {
                    if (input.pickupDistanceKm == null) {
                        return "GO TO Custom: Pickup distance missing (max $maxPickup km)" to "GO_TO_DISTANCE_MISMATCH_RULE"
                    }
                    if (input.pickupDistanceKm > maxPickup) {
                        return "GO TO Custom: Pickup ${input.pickupDistanceKm} km exceeds maximum $maxPickup km" to "GO_TO_DISTANCE_MISMATCH_RULE"
                    }
                }
            }

            if (evaluateDistance && group.overrideMaxDropDistance) {
                val maxDrop = group.maxDropDistanceKm
                if (maxDrop != null && input.dropDistanceKm != null && input.dropDistanceKm > maxDrop) {
                    return "GO TO Custom: Drop ${input.dropDistanceKm} km exceeds maximum $maxDrop km" to "GO_TO_DISTANCE_MISMATCH_RULE"
                }
            }

            return null
        }

        // A matching GO TO group with Custom Area Settings is authoritative.
        // Main Filter / Filter 2 must never rescue a ride that fails these custom criteria.
        if (matchedGoToGroup != null && matchedGoToUsesCustomSettings) {
            val customFailure = evaluateCustomGoTo(matchedGoToGroup)
            if (customFailure != null) {
                return RideRuleResult(
                    decision = failDecision,
                    reason = customFailure.first,
                    appliedRule = customFailure.second,
                    processingTimeMs = System.currentTimeMillis() - startTime,
                    matchedArea = matchedGoToGroup.name
                )
            }

            val modeDetails = when (filterConfig.filterMode) {
                FilterMode.DISTANCE -> "Distance"
                FilterMode.FARE -> "Fare"
                FilterMode.BOTH -> "Fare + Distance"
            }

            return RideRuleResult(
                decision = RuleDecision.ACCEPT,
                reason = "Matched GO TO '${matchedGoToGroup.name}' + Custom Area Settings ($modeDetails)",
                appliedRule = "GO_TO_CUSTOM_ACCEPT_RULE",
                processingTimeMs = System.currentTimeMillis() - startTime,
                matchedArea = matchedGoToGroup.name
            )
        }

        fun evaluateHomeFilterSet(
            label: String,
            fareConfig: com.example.model.FareFilterConfig,
            distanceConfig: com.example.model.DistanceFilterConfig
        ): Pair<String, String>? {
            if (evaluateFare) {
                val minFare = fareConfig.minFareRupees
                if (minFare != null && input.fareInRupees < minFare) {
                    return "$label: Fare ₹${input.fareInRupees.toInt()} is below minimum ₹${minFare.toInt()}" to "MIN_FARE_FILTER_RULE"
                }
            }

            // Main Filter and Filter 2 intentionally do not use a global Maximum Fare.
            // GO TO custom Max Fare remains supported only inside Custom Area Settings.

            if (evaluateDistance) {
                val maxPickup = distanceConfig.maxPickupDistanceKm
                if (maxPickup != null && input.pickupDistanceKm != null && input.pickupDistanceKm > maxPickup) {
                    return "$label: Pickup ${input.pickupDistanceKm} km exceeds maximum $maxPickup km" to "MAX_PICKUP_DISTANCE_RULE"
                }

                val maxDrop = distanceConfig.maxDropDistanceKm
                if (maxDrop != null && input.dropDistanceKm != null && input.dropDistanceKm > maxDrop) {
                    return "$label: Drop ${input.dropDistanceKm} km exceeds maximum $maxDrop km" to "MAX_DROP_DISTANCE_RULE"
                }
            }

            return null
        }

        // Home Settings and normal rides both use the exact same shared Home config.
        val mainFailure = evaluateHomeFilterSet(
            label = "Main Filter",
            fareConfig = filterConfig.fareFilterConfig,
            distanceConfig = filterConfig.distanceFilterConfig
        )

        val filter2Failure = if (filterConfig.isFilter2Enabled) {
            evaluateHomeFilterSet(
                label = "Filter 2",
                fareConfig = filterConfig.filter2FareFilterConfig,
                distanceConfig = filterConfig.filter2DistanceFilterConfig
            )
        } else {
            null
        }

        val matchedFilter = when {
            mainFailure == null -> "Main Filter"
            filterConfig.isFilter2Enabled && filter2Failure == null -> "Filter 2"
            else -> null
        }

        if (matchedFilter == null) {
            val reason = if (filterConfig.isFilter2Enabled) {
                "No filter matched • ${mainFailure?.first ?: "Main Filter failed"} • ${filter2Failure?.first ?: "Filter 2 failed"}"
            } else {
                mainFailure?.first ?: "Main Filter did not match"
            }
            return RideRuleResult(
                decision = failDecision,
                reason = reason,
                appliedRule = if (filterConfig.isFilter2Enabled) {
                    "MAIN_OR_FILTER2_NO_MATCH_RULE"
                } else {
                    mainFailure?.second ?: "MAIN_FILTER_NO_MATCH_RULE"
                },
                processingTimeMs = System.currentTimeMillis() - startTime,
                matchedArea = matchedGoToGroup?.name
            )
        }

        val modeDetails = when (filterConfig.filterMode) {
            FilterMode.DISTANCE -> "Pickup: ${input.pickupDistanceKm?.toString() ?: "unknown"} km, Drop: ${input.dropDistanceKm?.toString() ?: "unknown"} km"
            FilterMode.FARE -> "Fare: ₹${input.fareInRupees.toInt()}"
            FilterMode.BOTH -> "Fare: ₹${input.fareInRupees.toInt()}, Pickup: ${input.pickupDistanceKm?.toString() ?: "unknown"} km, Drop: ${input.dropDistanceKm?.toString() ?: "unknown"} km"
        }

        if (matchedGoToGroup != null) {
            return RideRuleResult(
                decision = RuleDecision.ACCEPT,
                reason = "Matched GO TO '${matchedGoToGroup.name}' + Home Settings / $matchedFilter ($modeDetails)",
                appliedRule = if (matchedFilter == "Filter 2") "GO_TO_FILTER_2_ACCEPT_RULE" else "GO_TO_AREA_ACCEPT_RULE",
                processingTimeMs = System.currentTimeMillis() - startTime,
                matchedArea = matchedGoToGroup.name
            )
        }

        return RideRuleResult(
            decision = RuleDecision.ACCEPT,
            reason = "Ride meets $matchedFilter ($modeDetails)",
            appliedRule = if (matchedFilter == "Filter 2") "FILTER_2_ACCEPT_RULE" else "STANDARD_ACCEPT_RULE",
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
