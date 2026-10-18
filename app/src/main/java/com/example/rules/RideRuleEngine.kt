package com.example.rules

import com.example.model.AreaAction
import com.example.model.GoToGroup
import com.example.model.NoGoArea
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import com.example.model.RuleDecision

class RideRuleEngine {
    companion object {
        /** In live Rapido, do not act on incomplete card data. Quick Random is pickup-only. */
        fun isLiveOfferIncomplete(input: RideRuleInput, config: RideFilterConfig): Boolean {
            if (config.isFastestModeEnabled) return input.pickupDistanceKm == null
            return input.pickupDistanceKm == null ||
                input.dropDistanceKm == null ||
                input.pickupArea.isBlank() || input.pickupArea == "Not available" ||
                input.dropArea.isBlank() || input.dropArea == "Not available"
        }
    }

    fun evaluateRide(
        input: RideRuleInput,
        filterConfig: RideFilterConfig,
        noGoAreas: List<NoGoArea> = emptyList(),
        goToGroups: List<GoToGroup> = emptyList()
    ): RideRuleResult {
        val result = evaluateRideRules(input, filterConfig, noGoAreas, goToGroups)
        // Keep the exact OFF reason for History and alerts. When enabled, expose each
        // offer type in History without changing any existing fare/area/filter decisions.
        if (result.appliedRule == "RAPIDO_BUNDLE_IGNORED" ||
            result.appliedRule == "RAPIDO_MULTI_STOP_IGNORED") return result
        val types = buildList {
            if (input.isBundleOrder) add("Bundle ride")
            if (input.isMultiStopOrder) add("Multi-Stop ride")
        }
        return if (types.isEmpty()) result else result.copy(
            reason = types.joinToString(" + ") + " • " + result.reason
        )
    }

    private fun evaluateRideRules(
        input: RideRuleInput,
        filterConfig: RideFilterConfig,
        noGoAreas: List<NoGoArea>,
        goToGroups: List<GoToGroup>
    ): RideRuleResult {
        val startTime = System.currentTimeMillis()

        // Each setting is an independent OFF gate. If both types are present,
        // either disabled setting prevents processing. Never issue an Accept.
        if (input.isBundleOrder && !filterConfig.isBundleOrdersEnabled) {
            return RideRuleResult(
                decision = RuleDecision.IGNORE,
                reason = "Bundle Orders OFF",
                appliedRule = "RAPIDO_BUNDLE_IGNORED",
                processingTimeMs = System.currentTimeMillis() - startTime
            )
        }
        if (input.isMultiStopOrder && !filterConfig.isMultiStopOrdersEnabled) {
            return RideRuleResult(
                decision = RuleDecision.IGNORE,
                reason = "Multi-Stop Orders OFF",
                appliedRule = "RAPIDO_MULTI_STOP_IGNORED",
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
            val fastestMaxPickup = filterConfig.fastestModeMaxPickupDistanceKm

            if (input.pickupDistanceKm == null) {
                val decision = badRideDecision
                return RideRuleResult(
                    decision = decision,
                    reason = "Quick Random Mode: Pickup distance unknown/missing; auto-accept prevented",
                    appliedRule = "FASTEST_MODE_UNKNOWN_PICKUP_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }

            if (fastestMaxPickup != null && input.pickupDistanceKm > fastestMaxPickup) {
                val decision = badRideDecision
                return RideRuleResult(
                    decision = decision,
                    reason = "Quick Random Mode: Pickup ${input.pickupDistanceKm} km > Max $fastestMaxPickup km",
                    appliedRule = "FASTEST_MODE_MAX_PICKUP_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }

            return RideRuleResult(
                decision = RuleDecision.ACCEPT,
                reason = "Quick Random Mode: Pickup ${input.pickupDistanceKm} km <= Max ${fastestMaxPickup ?: "unlimited"} km",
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
        val matchedNoGo = if (filterConfig.noGoGroupsMasterEnabled) {
            findMatchedNoGoArea(input.dropArea, noGoAreas)
        } else null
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
        // If the same Sub-Area exists in multiple active GO TO groups, evaluate ALL matching groups.
        val enabledGoToGroups = if (filterConfig.goToGroupsMasterEnabled) {
            goToGroups.filter { it.isEnabled && (it.name.isNotBlank() || it.areas.isNotEmpty()) }
        } else emptyList()
        val matchedGoToGroups = if (enabledGoToGroups.isEmpty()) {
            emptyList()
        } else {
            findMatchedGoToGroups(input.dropArea, enabledGoToGroups)
        }
        if (enabledGoToGroups.isNotEmpty() && matchedGoToGroups.isEmpty()) {
            return RideRuleResult(
                decision = badRideDecision,
                reason = "Drop area '${input.dropArea}' does not match any enabled GO TO area",
                appliedRule = "GO_TO_AREA_MISMATCH_RULE",
                processingTimeMs = System.currentTimeMillis() - startTime
            )
        }

        // 5. PRIORITY 3: FILTER CRITERIA EVALUATION
        // Final architecture: each enabled Home filter evaluates its full criteria:
        // Min Fare + Max Pickup + Max Drop. Legacy FilterMode is intentionally ignored.
        // Repeated GO TO Sub-Areas use OR behavior: ANY matching active group's applicable settings may pass.
        val failDecision = badRideDecision

        // Legacy Max Fare is no longer an active GO TO criterion.
        // Existing saved values remain readable for backup compatibility.
        fun usesCustomGoToSettings(group: GoToGroup): Boolean =
            group.overrideMinFare ||
                group.overrideMaxPickupDistance ||
                group.overrideMaxDropDistance

        fun evaluateCustomGoTo(group: GoToGroup): Pair<String, String>? {
            if (group.overrideMinFare) {
                val minFare = group.minFareRupees
                if (minFare != null && input.fareInRupees < minFare) {
                    return "GO TO Custom: Fare ₹${input.fareInRupees.toInt()} is below minimum ₹${minFare.toInt()}" to "MIN_FARE_FILTER_RULE"
                }
            }

            if (group.overrideMaxPickupDistance) {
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

            if (group.overrideMaxDropDistance) {
                val maxDrop = group.maxDropDistanceKm
                if (maxDrop != null && input.dropDistanceKm == null) {
                    return "GO TO Custom: Drop distance missing (max $maxDrop km)" to "GO_TO_DISTANCE_MISMATCH_RULE"
                }
                if (maxDrop != null && input.dropDistanceKm?.let { it > maxDrop } == true) {
                    return "GO TO Custom: Drop ${input.dropDistanceKm} km exceeds maximum $maxDrop km" to "GO_TO_DISTANCE_MISMATCH_RULE"
                }
            }

            return null
        }

        val customGoToEvaluations = matchedGoToGroups
            .filter(::usesCustomGoToSettings)
            .map { group -> group to evaluateCustomGoTo(group) }

        val passingCustomGoToGroup = customGoToEvaluations
            .filter { (_, failure) -> failure == null }
            .map { (group, _) -> group }
            .minWithOrNull(compareBy<GoToGroup>({ it.name.lowercase() }, { it.id }))

        if (passingCustomGoToGroup != null) {
            return RideRuleResult(
                decision = RuleDecision.ACCEPT,
                reason = "Matched GO TO '${passingCustomGoToGroup.name}' + Custom Area Settings",
                appliedRule = "GO_TO_CUSTOM_ACCEPT_RULE",
                processingTimeMs = System.currentTimeMillis() - startTime,
                matchedArea = passingCustomGoToGroup.name
            )
        }

        val matchedFilterSettingsGoToGroups = matchedGoToGroups.filterNot(::usesCustomGoToSettings)

        // If every matching GO TO group uses Custom Area Settings and all of them failed,
        // filters 1–6 must not rescue the ride. Choose a stable failure independent of list order.
        if (matchedGoToGroups.isNotEmpty() && matchedFilterSettingsGoToGroups.isEmpty()) {
            val (failedGroup, failure) = customGoToEvaluations
                .filter { (_, failure) -> failure != null }
                .minWithOrNull(compareBy<Pair<GoToGroup, Pair<String, String>?>>(
                    { it.first.name.lowercase() },
                    { it.first.id }
                )) ?: error("Matching custom GO TO groups must produce a result")

            return RideRuleResult(
                decision = failDecision,
                reason = failure!!.first,
                appliedRule = failure.second,
                processingTimeMs = System.currentTimeMillis() - startTime,
                matchedArea = failedGroup.name
            )
        }

        fun evaluateFilterSet(
            label: String,
            fareConfig: com.example.model.FareFilterConfig,
            distanceConfig: com.example.model.DistanceFilterConfig,
            extraOnly: Boolean = false
        ): Pair<String, String>? {
            val minFare = fareConfig.minFareRupees
            if (extraOnly) {
                // Extra rules never rescue an ordinary order without a verified +₹ header.
                val extra = if (input.platform == RidePlatform.RAPIDO) input.extraAmountInRupees else null
                if (extra == null) {
                    return "$label: No verified +₹ extra in Rapido offer header" to "MISSING_EXTRA_AMOUNT_RULE"
                }
                if (minFare != null && extra < minFare) {
                    return "$label: Header extra ₹${extra.toInt()} below minimum ₹${minFare.toInt()}" to "MIN_EXTRA_AMOUNT_FILTER_RULE"
                }
            } else if (minFare != null && input.fareInRupees < minFare) {
                return "$label: Fare ₹${input.fareInRupees.toInt()} is below minimum ₹${minFare.toInt()}" to "MIN_FARE_FILTER_RULE"
            }

            // Neither normal filters nor GO TO custom settings impose a Maximum Fare limit.
            val maxPickup = distanceConfig.maxPickupDistanceKm
            if (maxPickup != null && input.pickupDistanceKm == null) {
                return "$label: Pickup distance missing; no automatic accept" to "MISSING_PICKUP_DISTANCE_RULE"
            }
            if (maxPickup != null && input.pickupDistanceKm?.let { it > maxPickup } == true) {
                return "$label: Pickup ${input.pickupDistanceKm} km exceeds maximum $maxPickup km" to "MAX_PICKUP_DISTANCE_RULE"
            }

            val maxDrop = distanceConfig.maxDropDistanceKm
            if (maxDrop != null && input.dropDistanceKm == null) {
                return "$label: Drop distance missing; no automatic accept" to "MISSING_DROP_DISTANCE_RULE"
            }
            if (maxDrop != null && input.dropDistanceKm?.let { it > maxDrop } == true) {
                return "$label: Drop ${input.dropDistanceKm} km exceeds maximum $maxDrop km" to "MAX_DROP_DISTANCE_RULE"
            }

            return null
        }

        class FilterCandidate(
            val label: String,
            val enabled: Boolean,
            val fareConfig: com.example.model.FareFilterConfig,
            val distanceConfig: com.example.model.DistanceFilterConfig,
            val acceptRule: String,
            val goToAcceptRule: String,
            val extraOnly: Boolean = false
        )

        val candidates = listOf(
            FilterCandidate(
                label = "Main Filter",
                enabled = filterConfig.isMainFilterEnabled,
                fareConfig = filterConfig.fareFilterConfig,
                distanceConfig = filterConfig.distanceFilterConfig,
                acceptRule = "STANDARD_ACCEPT_RULE",
                goToAcceptRule = "GO_TO_AREA_ACCEPT_RULE"
            )
        ) + filterConfig.effectiveNormalFilters().mapIndexed { index, rule ->
            FilterCandidate(
                label = "Filter ${index + 2}",
                enabled = filterConfig.multipleFiltersMasterEnabled && rule.enabled && rule.isValid(),
                fareConfig = com.example.model.FareFilterConfig(rule.minimumRupees),
                distanceConfig = com.example.model.DistanceFilterConfig(rule.maxPickupKm, rule.maxDropKm),
                acceptRule = "FILTER_${index + 2}_ACCEPT_RULE",
                goToAcceptRule = "GO_TO_FILTER_${index + 2}_ACCEPT_RULE"
            )
        } + filterConfig.extraAmountFilters.mapIndexed { index, rule ->
            FilterCandidate(
                label = "Extra Filter ${index + 1}",
                enabled = filterConfig.extraFiltersMasterEnabled && rule.enabled && rule.isValid(),
                fareConfig = com.example.model.FareFilterConfig(rule.minimumRupees),
                distanceConfig = com.example.model.DistanceFilterConfig(rule.maxPickupKm, rule.maxDropKm),
                acceptRule = "EXTRA_FILTER_${index + 1}_ACCEPT_RULE",
                goToAcceptRule = "GO_TO_EXTRA_FILTER_${index + 1}_ACCEPT_RULE",
                extraOnly = true
            )
        }

        val matchedFilterSettingsGoToGroup = matchedFilterSettingsGoToGroups
            .minWithOrNull(compareBy<GoToGroup>({ it.name.lowercase() }, { it.id }))

        val enabledCandidates = candidates.filter { it.enabled }
        if (enabledCandidates.isEmpty()) {
            return RideRuleResult(
                decision = failDecision,
                reason = "Turn on at least one filter",
                appliedRule = "NO_HOME_FILTERS_ENABLED_RULE",
                processingTimeMs = System.currentTimeMillis() - startTime,
                matchedArea = matchedFilterSettingsGoToGroup?.name
            )
        }

        // Independent filter families: an unsuccessful Normal rule never gates
        // an enabled Extra Amount rule (and missing +₹ never gates Normal).
        // Retain Main -> Multiple -> Extra priority only for the single winning
        // rule label; eligibility is always normalMatch OR extraMatch.
        fun evaluateCandidates(items: List<FilterCandidate>) = items.map { candidate ->
            candidate to evaluateFilterSet(
                label = candidate.label,
                fareConfig = candidate.fareConfig,
                distanceConfig = candidate.distanceConfig,
                extraOnly = candidate.extraOnly
            )
        }
        val evaluatedNormal = evaluateCandidates(enabledCandidates.filterNot { it.extraOnly })
        val evaluatedExtra = evaluateCandidates(enabledCandidates.filter { it.extraOnly })
        val normalMatch = evaluatedNormal.firstOrNull { (_, failure) -> failure == null }?.first
        val extraMatch = evaluatedExtra.firstOrNull { (_, failure) -> failure == null }?.first
        val positiveFilterMatch = normalMatch != null || extraMatch != null
        val matchedCandidate = normalMatch ?: extraMatch
        val evaluated = evaluatedNormal + evaluatedExtra

        if (!positiveFilterMatch || matchedCandidate == null) {
            val reason = evaluated.joinToString(" • ", prefix = "No enabled filter matched • ") { (candidate, failure) ->
                failure?.first ?: "${candidate.label} failed"
            }
            return RideRuleResult(
                decision = failDecision,
                reason = reason,
                appliedRule = "ENABLED_FILTERS_NO_MATCH_RULE",
                processingTimeMs = System.currentTimeMillis() - startTime,
                matchedArea = matchedFilterSettingsGoToGroup?.name
            )
        }

        val details = "Fare: ₹${input.fareInRupees.toInt()}, Pickup: ${input.pickupDistanceKm?.toString() ?: "unknown"} km, Drop: ${input.dropDistanceKm?.toString() ?: "unknown"} km"

        if (matchedFilterSettingsGoToGroup != null) {
            return RideRuleResult(
                decision = RuleDecision.ACCEPT,
                reason = "Matched GO TO '${matchedFilterSettingsGoToGroup.name}' + Filter Settings / ${matchedCandidate.label} ($details)",
                appliedRule = matchedCandidate.goToAcceptRule,
                processingTimeMs = System.currentTimeMillis() - startTime,
                matchedArea = matchedFilterSettingsGoToGroup.name
            )
        }

        return RideRuleResult(
            decision = RuleDecision.ACCEPT,
            reason = "Ride meets ${matchedCandidate.label} ($details)",
            appliedRule = matchedCandidate.acceptRule,
            processingTimeMs = System.currentTimeMillis() - startTime
        )
    }

    // Both GO TO and NO GO require complete, distinguishing sub-area names.
    // Generic address words alone (e.g. "Station", "Colony", "Hills")
    // must never identify a destination.
    private val genericAddressWords = setOf(
        "station", "road", "colony", "street", "lane", "nagar", "city",
        "metro", "bus", "stop", "junction", "circle", "building",
        "apartment", "apartments", "hotel", "market", "gunj", "bazar",
        "bazaar", "hills"
    )

    // Compile patterns once: a ride can be checked against hundreds of sub-areas.
    private val areaAddressSeparators = Regex("""[^\p{L}\p{N}]+""")
    private val areaRepeatedSpaces = Regex("""\s+""")

    private fun normalizeAreaForMatching(text: String): String =
        text.lowercase()
            .replace(areaAddressSeparators, " ")
            .trim()
            .replace(areaRepeatedSpaces, " ")

    private fun matchesConfiguredSubArea(paddedDrop: String, areaName: String): Boolean {
        val target = normalizeAreaForMatching(areaName)
        return target.isNotEmpty() &&
            target.split(' ').any { it !in genericAddressWords } &&
            paddedDrop.contains(" $target ")
    }

    private fun findMatchedNoGoArea(
        dropArea: String,
        noGoAreas: List<NoGoArea>
    ): NoGoArea? {
        // Only the DROP is examined, never the pickup.
        val cleanDrop = normalizeAreaForMatching(dropArea)
        if (cleanDrop.isEmpty()) return null
        val paddedDrop = " $cleanDrop "

        return noGoAreas.firstOrNull { group ->
            if (!group.isEnabled) return@firstOrNull false
            // Group headings never match. Require an entire sub-area phrase,
            // on word boundaries, even within a longer drop address.
            group.areas.any { areaName ->
                matchesConfiguredSubArea(paddedDrop, areaName)
            }
        }
    }

    private fun findMatchedGoToGroups(
        dropArea: String,
        goToGroups: List<GoToGroup>
    ): List<GoToGroup> {
        val cleanDrop = normalizeAreaForMatching(dropArea)
        if (cleanDrop.isEmpty()) return emptyList()
        val paddedDrop = " $cleanDrop "

        return goToGroups.filter { group ->
            // Only complete Sub-Area Names match; group names and generic address words do not.
            group.isEnabled && group.areas.any { areaName ->
                matchesConfiguredSubArea(paddedDrop, areaName)
            }
        }
    }
}
