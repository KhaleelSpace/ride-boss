package com.example.rules

import com.example.model.AreaAction
import com.example.model.GoToGroup
import com.example.model.NoGoArea
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import com.example.model.RuleDecision
import com.example.model.FilterMode

class RideRuleEngine {
    companion object {
        private fun guardCanRejectByDistance(input: RideRuleInput, config: RideFilterConfig): Boolean {
            val pickup = input.pickupDistanceKm
            val maximum = config.pickupRejectGuardMaxPickupKm
            return config.pickupRejectGuardEnabled && !config.adminFlexFilterEnabled &&
                pickup != null && pickup.isFinite() && maximum.isFinite() &&
                maximum >= 0f && pickup > maximum
        }

        private fun matchedBlockedPickup(input: RideRuleInput, config: RideFilterConfig): String? {
            if (!config.adminPickupRejectEnabled || input.platform != RidePlatform.RAPIDO) return null
            if (input.pickupArea.isBlank() || input.pickupArea == "Not available") return null
            val pickupSegments = CompleteLocationMatcher.destinationSegments(input.pickupArea)
            return config.adminPickupBlockedLocations.firstOrNull { saved ->
                val targetSegments = CompleteLocationMatcher.destinationSegments(saved)
                targetSegments.isNotEmpty() && targetSegments.all {
                    CompleteLocationMatcher.matches(pickupSegments, it)
                }
            }
        }

        /** Never accept unknown ride data; allow independent Admin rejection vetoes. */
        fun isLiveOfferIncomplete(input: RideRuleInput, config: RideFilterConfig): Boolean {
            if (matchedBlockedPickup(input, config) != null) return false
            val guardDistanceReject = guardCanRejectByDistance(input, config)
            if (config.adminPickupRejectEnabled &&
                (input.pickupArea.isBlank() || input.pickupArea == "Not available") &&
                !guardDistanceReject) return true
            if (guardDistanceReject) return false
            if (config.adminFlexFilterEnabled) {
                // Flex Filter is an additional ACCEPT route, not a global override.
                // A full Flex match bypasses Areas, but a non-match falls back to
                // ordinary Main/Additional/Extra filters, which require location data.
                val pickup = input.pickupDistanceKm
                val drop = input.dropDistanceKm
                val hasValidNumbers = input.fareInRupees.isFinite() &&
                    input.fareInRupees > 0f &&
                    pickup?.isFinite() == true && drop?.isFinite() == true
                if (!hasValidNumbers) return true
                val flexLimitsValid = listOf(config.adminFlexMinFareRupees,
                    config.adminFlexMaxPickupKm, config.adminFlexMaxDropKm)
                    .all { it.isFinite() && it >= 0f }
                val flexMatches = flexLimitsValid &&
                    input.fareInRupees >= config.adminFlexMinFareRupees &&
                    pickup?.let { it <= config.adminFlexMaxPickupKm } == true &&
                    drop?.let { it <= config.adminFlexMaxDropKm } == true
                if (flexMatches) return false
                // Fallback is the standard filter route, never Quick Random.
                return input.pickupArea.isBlank() || input.pickupArea == "Not available" ||
                    input.dropArea.isBlank() || input.dropArea == "Not available"
            }
            val hasDropArea = input.dropArea.isNotBlank() && input.dropArea != "Not available"
            val hasPickupArea = input.pickupArea.isNotBlank() && input.pickupArea != "Not available"
            val hasFare = input.fareInRupees.isFinite() && input.fareInRupees > 0f
            val hasPickupDistance = input.pickupDistanceKm?.let { it.isFinite() && it >= 0f } == true
            val hasDropDistance = input.dropDistanceKm?.let { it.isFinite() && it > 0f } == true

            if (config.pickupRejectGuardEnabled) {
                return !hasPickupDistance || !hasDropArea
            }

            // Area precedence remains independent of the selected global fare/distance mode.
            val needsDestination = config.noGoGroupsMasterEnabled || config.goToGroupsMasterEnabled
            val destinationMissing = needsDestination && !hasDropArea

            // Quick Random keeps its dedicated pickup-only requirements and precedence.
            if (config.isFastestModeEnabled) return !hasPickupDistance || destinationMissing

            return when (config.filterMode) {
                FilterMode.FARE -> !hasFare || destinationMissing
                FilterMode.DISTANCE -> !hasPickupDistance || !hasDropDistance || destinationMissing
                FilterMode.BOTH -> !hasFare || !hasPickupDistance || !hasDropDistance ||
                    !hasPickupArea || !hasDropArea
            }
        }
    }

    /**
     * The driver-configured blocked-pickup list is a safety veto. It is checked BEFORE
     * Flex Filter, Pickup Guard, and the normal GO TO / NO GO filter pipeline.
     * Saved names must match complete pickup address segments, never substrings.
     * One saved full address may span multiple comma-separated segments.
     */
    fun evaluateAdminPickupReject(input: RideRuleInput, config: RideFilterConfig): RideRuleResult? {
        if (!config.adminPickupRejectEnabled || input.platform != RidePlatform.RAPIDO) return null
        if (input.isBundleOrder && !config.isBundleOrdersEnabled) return RideRuleResult(
            RuleDecision.IGNORE, "Bundle Orders OFF", "RAPIDO_BUNDLE_IGNORED"
        )
        if (input.isMultiStopOrder && !config.isMultiStopOrdersEnabled) return RideRuleResult(
            RuleDecision.IGNORE, "Multi-Stop Orders OFF", "RAPIDO_MULTI_STOP_IGNORED"
        )
        if (!config.rapidoEnabled) return RideRuleResult(
            RuleDecision.IGNORE, "Rapido is disabled", "PLATFORM_DISABLED_RULE"
        )
        if (input.pickupArea.isBlank() || input.pickupArea == "Not available") {
            // An unknown address must never trigger normal auto-accept, but the
            // independent Pickup Guard can still reject a known over-limit distance.
            if (guardCanRejectByDistance(input, config)) return null
            return RideRuleResult(
                RuleDecision.IGNORE, "Pickup address unavailable; no automatic action",
                "ADMIN_PICKUP_ADDRESS_UNKNOWN_RULE"
            )
        }
        val blocked = matchedBlockedPickup(input, config) ?: return null
        return RideRuleResult(
            RuleDecision.REJECT,
            "Blocked Pickup Area: '$blocked' • Manual pickup exclusion",
            "ADMIN_PICKUP_BLOCK_RULE",
            matchedArea = blocked
        )
    }

    /**
     * Manual Choice is an override, not another normal filter.
     * NO GO still wins; Bundle/Multi-Stop and Quick Random never auto-accept
     * while this mode is enabled. An unknown pickup always fails safe.
     */
    fun evaluatePickupRejectGuard(
        input: RideRuleInput,
        config: RideFilterConfig,
        noGoAreas: List<NoGoArea>,
        goToGroups: List<GoToGroup> = emptyList()
    ): RideRuleResult {
        require(config.pickupRejectGuardEnabled) { "Manual Choice Mode must be enabled" }
        // Manual Choice also follows the separate Bundle/Multi-Stop Ride Controls.
        if (input.isBundleOrder && !config.isBundleOrdersEnabled) return RideRuleResult(
            RuleDecision.IGNORE, "Bundle Orders OFF", "RAPIDO_BUNDLE_IGNORED"
        )
        if (input.isMultiStopOrder && !config.isMultiStopOrdersEnabled) return RideRuleResult(
            RuleDecision.IGNORE, "Multi-Stop Orders OFF", "RAPIDO_MULTI_STOP_IGNORED"
        )
        val segments = CompleteLocationMatcher.destinationSegments(input.dropArea)
        val noGo = if (config.noGoGroupsMasterEnabled) {
            findMatchedNoGoArea(segments, noGoAreas)
        } else null
        if (noGo != null) {
            // NO GO is always a rejection rule, including legacy saved Skip/Ignore groups.
            return RideRuleResult(
                RuleDecision.REJECT,
                "Manual Choice — NO GO Drop Area: '${noGo.name}' • Reject",
                "PICKUP_GUARD_NO_GO_RULE",
                matchedArea = noGo.name
            )
        }
        val pickup = input.pickupDistanceKm
        val maximum = config.pickupRejectGuardMaxPickupKm
        if (pickup == null || !pickup.isFinite() || !maximum.isFinite() || maximum < 0f) {
            return RideRuleResult(
                RuleDecision.IGNORE,
                "Manual Choice — Pickup distance unavailable; leave ride visible",
                "PICKUP_GUARD_UNKNOWN_PICKUP_RULE"
            )
        }
        // Pickup Guard always auto-rejects pickups beyond the saved limit;
        // GO TO mismatch must never suppress that physical rejection.
        if (pickup > maximum) return RideRuleResult(
            RuleDecision.REJECT,
            "Pickup Reject Guard — Pickup ${pickup} km exceeds ${maximum} km",
            "PICKUP_GUARD_MAX_PICKUP_RULE"
        )

        // GO TO does not auto-accept a nearby Manual Choice ride, but an active
        // GO TO mismatch may be rejected when Ride Controls → Auto Reject is ON.
        val activeGoToGroups = if (config.goToGroupsMasterEnabled)
            goToGroups.filter { it.isEnabled && it.areas.isNotEmpty() }
        else emptyList()
        if (activeGoToGroups.isNotEmpty() &&
            findMatchedGoToGroups(segments, activeGoToGroups).isEmpty()) {
            return RideRuleResult(
                if (config.isAutoDeclineBadRidesEnabled) RuleDecision.REJECT else RuleDecision.IGNORE,
                "Manual Choice — Drop area '${input.dropArea}' outside enabled GO TO areas",
                "PICKUP_GUARD_GO_TO_MISMATCH_RULE"
            )
        }

        // Nearby eligible pickup remains visible for Admin manual selection.
        return RideRuleResult(
            RuleDecision.SKIP,
            "Manual Choice — Pickup within ${maximum} km",
            "PICKUP_GUARD_MANUAL_CHOICE_RULE"
        )
    }

    /**
     * Independent Flex Filter criteria, available to every driver account; active after the coordinator
     * applies the saved driver preference. A matched Flex offer bypasses GO TO /
     * NO GO and normal filters. A non-match is eligible for standard-filter fallback
     * in evaluateRide(). Bundle/Multi-Stop gates remain authoritative.
     */
    fun evaluateAdminFlex(input: RideRuleInput, config: RideFilterConfig): RideRuleResult {
        require(config.adminFlexFilterEnabled) { "Flex Filter must be enabled" }
        if (input.isBundleOrder && !config.isBundleOrdersEnabled) return RideRuleResult(
            RuleDecision.IGNORE, "Bundle Orders OFF", "RAPIDO_BUNDLE_IGNORED"
        )
        if (input.isMultiStopOrder && !config.isMultiStopOrdersEnabled) return RideRuleResult(
            RuleDecision.IGNORE, "Multi-Stop Orders OFF", "RAPIDO_MULTI_STOP_IGNORED"
        )
        val platformEnabled = when (input.platform) {
            RidePlatform.RAPIDO -> config.rapidoEnabled
            RidePlatform.UBER -> config.uberEnabled
            RidePlatform.OLA -> config.olaEnabled
        }
        if (!platformEnabled) return RideRuleResult(
            RuleDecision.IGNORE, "Platform disabled", "PLATFORM_DISABLED_RULE"
        )
        // Bad Ride Alert is display-only; only Auto Reject changes action classification.
        val failingDecision = if (config.isAutoDeclineBadRidesEnabled) {
            RuleDecision.REJECT
        } else {
            RuleDecision.IGNORE
        }
        val valuesValid = listOf(config.adminFlexMinFareRupees,
            config.adminFlexMaxPickupKm, config.adminFlexMaxDropKm)
            .all { it.isFinite() && it >= 0f }
        if (!valuesValid) return RideRuleResult(
            RuleDecision.IGNORE, "Flex Filter settings are invalid", "ADMIN_FLEX_INVALID_RULE"
        )
        val failure: Pair<String, String>? = when {
            !input.fareInRupees.isFinite() || input.fareInRupees <= 0f ->
                "Flex Filter — Fare unavailable" to "ADMIN_FLEX_MISSING_FARE"
            input.fareInRupees < config.adminFlexMinFareRupees ->
                "Flex Filter — Fare ₹${input.fareInRupees.toInt()} below minimum ₹${config.adminFlexMinFareRupees.toInt()}" to "ADMIN_FLEX_MIN_FARE"
            input.pickupDistanceKm?.isFinite() != true ->
                "Flex Filter — Pickup distance unavailable" to "ADMIN_FLEX_MISSING_PICKUP"
            input.pickupDistanceKm?.let { it > config.adminFlexMaxPickupKm } == true ->
                "Flex Filter — Pickup ${input.pickupDistanceKm} km exceeds ${config.adminFlexMaxPickupKm} km" to "ADMIN_FLEX_MAX_PICKUP"
            input.dropDistanceKm?.isFinite() != true ->
                "Flex Filter — Drop distance unavailable" to "ADMIN_FLEX_MISSING_DROP"
            input.dropDistanceKm?.let { it > config.adminFlexMaxDropKm } == true ->
                "Flex Filter — Drop ${input.dropDistanceKm} km exceeds ${config.adminFlexMaxDropKm} km" to "ADMIN_FLEX_MAX_DROP"
            else -> null
        }
        return if (failure == null) RideRuleResult(
            RuleDecision.ACCEPT,
            "Flex Filter matched • Fare ₹${input.fareInRupees.toInt()}, Pickup ${input.pickupDistanceKm} km, Drop ${input.dropDistanceKm} km",
            "ADMIN_FLEX_ACCEPT_RULE"
        ) else RideRuleResult(failingDecision, failure.first, failure.second)
    }

    fun evaluateRide(
        input: RideRuleInput,
        filterConfig: RideFilterConfig,
        noGoAreas: List<NoGoArea> = emptyList(),
        goToGroups: List<GoToGroup> = emptyList()
    ): RideRuleResult {
        val result = evaluateAdminPickupReject(input, filterConfig)
            ?: if (filterConfig.adminFlexFilterEnabled) {
                val flexResult = evaluateAdminFlex(input, filterConfig)
                when {
                    flexResult.decision == RuleDecision.ACCEPT -> flexResult
                    // Disabled platforms and ride types must never be rescued by fallback.
                    flexResult.appliedRule in setOf(
                        "PLATFORM_DISABLED_RULE", "RAPIDO_BUNDLE_IGNORED",
                        "RAPIDO_MULTI_STOP_IGNORED", "ADMIN_FLEX_INVALID_RULE",
                        "ADMIN_FLEX_MISSING_FARE", "ADMIN_FLEX_MISSING_PICKUP",
                        "ADMIN_FLEX_MISSING_DROP"
                    ) -> flexResult
                    else -> {
                        // Keep the original Main/Additional/Extra OR evaluation and the
                        // normal GO TO / NO GO restrictions. Quick Random must not
                        // replace this fallback with pickup-only auto-acceptance.
                        val normalConfig = filterConfig.copy(isFastestModeEnabled = false)
                        val fallback = evaluateRideRules(
                            input, normalConfig, noGoAreas, goToGroups
                        )
                        if (fallback.decision == RuleDecision.ACCEPT)
                            fallback.copy(reason = "Flex Filter fallback • " + fallback.reason)
                        else fallback
                    }
                }
            } else evaluateRideRules(input, filterConfig, noGoAreas, goToGroups)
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

        // NO GO exposes Reject or Skip; legacy saved Ignore values are normalized to Skip.
        // An explicit group REJECT is dispatched by the coordinator through the verified
        // Rapido Reject executor, independently of global Auto Decline.
        // Bad Ride Alert is a separate display preference consumed by the coordinator.
        val badRideDecision = if (filterConfig.isAutoDeclineBadRidesEnabled) {
            RuleDecision.REJECT
        } else {
            RuleDecision.IGNORE
        }

        // Parse true Drop/Destination once so NO GO and GO TO use identical normalized segments.
        val dropSegments = CompleteLocationMatcher.destinationSegments(input.dropArea)

        // 3. PRIORITY 1: NO GO Areas Check
        // NO GO restrictions apply to Drop/Destination only (Pickup from NO GO remains allowed).
        // NO GO always runs before GO TO. When both sides contain the same Sub-Area,
        // the matching NO GO group's saved action decides the result; GO TO cannot rescue it.
        val matchedNoGo = if (filterConfig.noGoGroupsMasterEnabled) {
            findMatchedNoGoArea(dropSegments, noGoAreas)
        } else null
        if (matchedNoGo != null) {
            // NO GO is always evaluated before GO TO and always uses the verified Reject path.
            // Legacy saved Skip/Ignore values are normalized to the same fixed Reject behavior.
            return RideRuleResult(
                decision = RuleDecision.REJECT,
                reason = "Matched Danger / NO GO Drop Area: '${matchedNoGo.name}' • Reject",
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
            findMatchedGoToGroups(dropSegments, enabledGoToGroups)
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
        // Global mode selects fare, distance, or both for every enabled filter.
        // Individual criterion values remain independent on each saved filter/group.
        // Repeated GO TO Sub-Areas use OR behavior: ANY matching active group's applicable settings may pass.
        val failDecision = badRideDecision
        val evaluateFareCriteria = filterConfig.filterMode != FilterMode.DISTANCE
        val evaluateDistanceCriteria = filterConfig.filterMode != FilterMode.FARE

        fun usesCustomGoToSettings(group: GoToGroup): Boolean =
            (evaluateFareCriteria && group.overrideMinFare) ||
                (evaluateDistanceCriteria &&
                    (group.overrideMaxPickupDistance || group.overrideMaxDropDistance))

        fun evaluateCustomGoTo(group: GoToGroup): Pair<String, String>? {
            if (evaluateFareCriteria && group.overrideMinFare) {
                val minFare = group.minFareRupees
                if (minFare != null && input.fareInRupees < minFare) {
                    return "GO TO Custom: Fare ₹${input.fareInRupees.toInt()} is below minimum ₹${minFare.toInt()}" to "MIN_FARE_FILTER_RULE"
                }
            }

            if (evaluateDistanceCriteria && group.overrideMaxPickupDistance) {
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

            if (evaluateDistanceCriteria && group.overrideMaxDropDistance) {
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
                matchedArea = passingCustomGoToGroup.name,
                matchedWord = passingCustomGoToGroup.areas.firstOrNull { CompleteLocationMatcher.matches(dropSegments, it) }
            )
        }



        // Parse true Drop/Destination into complete address segments once.
        // The same immutable segments are used for NO GO and GO TO.




        val matchedFilterSettingsGoToGroups = matchedGoToGroups.filterNot(::usesCustomGoToSettings)

        // If every matching GO TO group uses Custom Area Settings and all of them failed,
        // Home Normal/Extra filters must not rescue the ride. Choose a stable failure independent of list order.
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

        if (filterConfig.isFastestModeEnabled) {
            val hasEnabledGoTo = filterConfig.goToGroupsMasterEnabled &&
                goToGroups.any { it.isEnabled && (it.name.isNotBlank() || it.areas.isNotEmpty()) }
            if (hasEnabledGoTo) {
                return RideRuleResult(
                    decision = RuleDecision.IGNORE,
                    reason = "Random Mode is unavailable while GO TO groups are active.",
                    appliedRule = "FASTEST_MODE_GO_TO_CONFLICT",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }
            val fastestMaxPickup = filterConfig.fastestModeMaxPickupDistanceKm

            if (input.pickupDistanceKm == null) {
                val decision = badRideDecision
                return RideRuleResult(
                    decision = decision,
                    reason = "Random Mode: Pickup distance unknown/missing; auto-accept prevented",
                    appliedRule = "FASTEST_MODE_UNKNOWN_PICKUP_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }

            if (fastestMaxPickup != null && input.pickupDistanceKm > fastestMaxPickup) {
                val decision = badRideDecision
                return RideRuleResult(
                    decision = decision,
                    reason = "Random Mode: Pickup ${input.pickupDistanceKm} km > Max $fastestMaxPickup km",
                    appliedRule = "FASTEST_MODE_MAX_PICKUP_RULE",
                    processingTimeMs = System.currentTimeMillis() - startTime
                )
            }

            return RideRuleResult(
                decision = RuleDecision.ACCEPT,
                reason = "Random Mode: Pickup ${input.pickupDistanceKm} km <= Max ${fastestMaxPickup ?: "unlimited"} km",
                appliedRule = "FASTEST_MODE_RULE",
                processingTimeMs = System.currentTimeMillis() - startTime
            )
        }

        fun evaluateFilterSet(
            label: String,
            fareConfig: com.example.model.FareFilterConfig,
            distanceConfig: com.example.model.DistanceFilterConfig,
            extraOnly: Boolean = false
        ): Pair<String, String>? {
            val minFare = fareConfig.minFareRupees
            val hasActiveFareCriterion = evaluateFareCriteria && minFare != null
            val hasActiveDistanceCriterion = evaluateDistanceCriteria &&
                (distanceConfig.maxPickupDistanceKm != null || distanceConfig.maxDropDistanceKm != null)
            if (!hasActiveFareCriterion && !hasActiveDistanceCriterion) {
                return "$label: No criteria are configured for the selected Global Filter Mode" to
                    "NO_ACTIVE_GLOBAL_FILTER_CRITERIA_RULE"
            }

            if (extraOnly) {
                // Extra Amount Filters remain exclusive to offers with a verified +₹ header,
                // even when Global Filter Mode is Distance Only. The extra threshold itself
                // is a fare criterion and is evaluated only in Fare Only / Both.
                val extra = if (input.platform == RidePlatform.RAPIDO) input.extraAmountInRupees else null
                if (extra == null) {
                    return "$label: No verified +₹ extra in Rapido offer header" to "MISSING_EXTRA_AMOUNT_RULE"
                }
                if (evaluateFareCriteria && minFare != null && extra < minFare) {
                    return "$label: Header extra ₹${extra.toInt()} below minimum ₹${minFare.toInt()}" to "MIN_EXTRA_AMOUNT_FILTER_RULE"
                }
            } else if (evaluateFareCriteria) {
                if (minFare != null && input.fareInRupees < minFare) {
                    return "$label: Fare ₹${input.fareInRupees.toInt()} is below minimum ₹${minFare.toInt()}" to "MIN_FARE_FILTER_RULE"
                }
            }

            if (evaluateDistanceCriteria) {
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
                enabled = rule.enabled && rule.isValid(),
                fareConfig = com.example.model.FareFilterConfig(rule.minimumRupees),
                distanceConfig = com.example.model.DistanceFilterConfig(rule.maxPickupKm, rule.maxDropKm),
                acceptRule = "FILTER_${index + 2}_ACCEPT_RULE",
                goToAcceptRule = "GO_TO_FILTER_${index + 2}_ACCEPT_RULE"
            )
        } + filterConfig.extraAmountFilters.mapIndexed { index, rule ->
            FilterCandidate(
                label = "Extra Filter ${index + 1}",
                enabled = rule.enabled && rule.isValid(),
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

        val evaluated = enabledCandidates.map { candidate ->
            candidate to evaluateFilterSet(
                label = candidate.label,
                fareConfig = candidate.fareConfig,
                distanceConfig = candidate.distanceConfig,
                extraOnly = candidate.extraOnly
            )
        }

        // If the selected global mode leaves every enabled rule with no applicable
        // saved criterion, leave the offer untouched even when Auto Reject is ON.
        // A mode change must never turn an empty rule into a fail-all rejection.
        if (evaluated.isNotEmpty() && evaluated.all { (_, failure) ->
                failure?.second == "NO_ACTIVE_GLOBAL_FILTER_CRITERIA_RULE"
            }
        ) {
            return RideRuleResult(
                decision = RuleDecision.IGNORE,
                reason = "No enabled filter has criteria for the selected Global Filter Mode; offer left untouched.",
                appliedRule = "NO_ACTIVE_GLOBAL_FILTER_CRITERIA_RULE",
                processingTimeMs = System.currentTimeMillis() - startTime,
                matchedArea = matchedFilterSettingsGoToGroup?.name
            )
        }

        val matchedCandidate = evaluated.firstOrNull { (_, failure) -> failure == null }?.first

        // History-only diagnostic across ALL enabled Pure filters, including Extra Amount rows.
        // Extra criteria compare the verified +₹ header amount, never the total fare.
        // This diagnostic does not change the existing filter decision or dispatch path.
        data class PureFilterDiagnostic(
            val candidate: FilterCandidate,
            val score: Int,
            val message: String,
            val matched: Boolean
        )
        fun displayNumber(value: Float?): String = value?.let {
            String.format(java.util.Locale.US, "%.2f", it).trimEnd('0').trimEnd('.')
        } ?: "N/A"
        val pureDiagnostics = enabledCandidates.mapNotNull { candidate ->
            val minFare = candidate.fareConfig.minFareRupees.takeIf { evaluateFareCriteria }
            val maxPickup = candidate.distanceConfig.maxPickupDistanceKm.takeIf { evaluateDistanceCriteria }
            val maxDrop = candidate.distanceConfig.maxDropDistanceKm.takeIf { evaluateDistanceCriteria }
            val checks = buildList {
                if (minFare != null) {
                    val actualAmount = if (candidate.extraOnly) {
                        input.extraAmountInRupees
                    } else {
                        input.fareInRupees.takeIf { it.isFinite() && it > 0f }
                    }
                    val amountLabel = if (candidate.extraOnly) "Extra +₹" else "Fare ₹"
                    add(
                        "$amountLabel${displayNumber(actualAmount)}/₹${displayNumber(minFare)} " +
                            if (actualAmount?.let { it.isFinite() && it >= minFare } == true) "PASS" else "FAIL"
                    )
                }
                if (maxPickup != null) add(
                    "Pickup ${displayNumber(input.pickupDistanceKm)}/${displayNumber(maxPickup)} km " +
                        if (input.pickupDistanceKm?.let { it.isFinite() && it >= 0f && it <= maxPickup } == true) "PASS" else "FAIL"
                )
                if (maxDrop != null) add(
                    "Drop ${displayNumber(input.dropDistanceKm)}/${displayNumber(maxDrop)} km " +
                        if (input.dropDistanceKm?.let { it.isFinite() && it >= 0f && it <= maxDrop } == true) "PASS" else "FAIL"
                )
            }
            if (checks.isEmpty()) null else {
                val score = checks.count { it.endsWith("PASS") }
                val matched = score == checks.size
                PureFilterDiagnostic(
                    candidate = candidate,
                    score = score,
                    message = "PURE FILTER ${if (matched) "MATCHED" else "CLOSEST"}: ${candidate.label} " +
                        "${if (matched) "MATCHED" else "NOT MATCHED"} | " + checks.joinToString(" | "),
                    matched = matched
                )
            }
        }
        val matchedPureDiagnostic = matchedCandidate?.let { selected ->
            pureDiagnostics.firstOrNull { it.candidate === selected && it.matched }
        }
        val closestPureDiagnostic = pureDiagnostics
            .sortedWith(compareByDescending<PureFilterDiagnostic> { it.score }
                .thenBy { enabledCandidates.indexOf(it.candidate) })
            .firstOrNull()

        if (matchedCandidate == null) {
            val reason = evaluated.joinToString(" • ", prefix = "No enabled filter matched • ") { (candidate, failure) ->
                failure?.first ?: "${candidate.label} failed"
            } + (closestPureDiagnostic?.let { " • ${it.message}" } ?: "")
            return RideRuleResult(
                decision = failDecision,
                reason = reason,
                appliedRule = "ENABLED_FILTERS_NO_MATCH_RULE",
                processingTimeMs = System.currentTimeMillis() - startTime,
                matchedArea = matchedFilterSettingsGoToGroup?.name
            )
        }

        val details = "Fare: ₹${input.fareInRupees.toInt()}, Pickup: ${input.pickupDistanceKm?.toString() ?: "unknown"} km, Drop: ${input.dropDistanceKm?.toString() ?: "unknown"} km"
        // History must identify which value qualified an Extra rule: +₹, not
        // the unrelated total/base fare. This does not affect eligibility.
        val winningDetails = if (matchedCandidate.extraOnly) {
            input.extraAmountInRupees?.let { "Header +₹${it.toInt()} extra, $details" } ?: details
        } else details

        if (matchedFilterSettingsGoToGroup != null) {
            return RideRuleResult(
                decision = RuleDecision.ACCEPT,
                reason = "Matched GO TO '${matchedFilterSettingsGoToGroup.name}' + Filter Settings / ${matchedCandidate.label} ($winningDetails)" +
                    (matchedPureDiagnostic?.let { " • ${it.message}" } ?: ""),
                appliedRule = matchedCandidate.goToAcceptRule,
                processingTimeMs = System.currentTimeMillis() - startTime,
                matchedArea = matchedFilterSettingsGoToGroup.name,
                matchedWord = matchedFilterSettingsGoToGroup.areas.firstOrNull { CompleteLocationMatcher.matches(dropSegments, it) }
            )
        }

        return RideRuleResult(
            decision = RuleDecision.ACCEPT,
            reason = "Ride meets ${matchedCandidate.label} ($winningDetails)" +
                (matchedPureDiagnostic?.let { " • ${it.message}" } ?: ""),
            appliedRule = matchedCandidate.acceptRule,
            processingTimeMs = System.currentTimeMillis() - startTime
        )
    }

    // ONE authoritative, exact-segment matcher for live GO TO and NO GO.
    // Group names never participate; only a real Drop/Destination segment may match.
    private fun findMatchedNoGoArea(
        dropSegments: Set<String>,
        noGoAreas: List<NoGoArea>
    ): NoGoArea? {
        if (dropSegments.isEmpty()) return null
        return noGoAreas.firstOrNull { group ->
            group.isEnabled && group.areas.any { subArea ->
                CompleteLocationMatcher.matches(dropSegments, subArea)
            }
        }
    }

    private fun findMatchedGoToGroups(
        dropSegments: Set<String>,
        goToGroups: List<GoToGroup>
    ): List<GoToGroup> {
        if (dropSegments.isEmpty()) return emptyList()
        return goToGroups.filter { group ->
            group.isEnabled && group.areas.any { subArea ->
                CompleteLocationMatcher.matches(dropSegments, subArea)
            }
        }
    }
}
