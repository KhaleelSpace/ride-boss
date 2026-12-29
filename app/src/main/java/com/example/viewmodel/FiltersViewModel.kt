package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.AdminPickupLocations
import com.example.model.RideFilterConfig
import com.example.model.RideFilterFamilyMode
import com.example.model.FilterMode
import com.example.model.DirectFilterToggle
import com.example.model.DirectNumericField
import com.example.model.DirectSaveText
import com.example.model.DynamicFilterRule
import com.example.model.DynamicFilterRules
import com.example.model.TimeBasedOrderFilter
import com.example.repository.RidePreferencesRepository
import com.example.repository.UserDataSyncRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch

/** Same authoritative numeric mapping consumed by Home and GO TO summaries. */
internal fun persistedDirectNumeric(config: RideFilterConfig, field: DirectNumericField): Float? =
    when (field) {
        DirectNumericField.MAIN_FARE -> config.fareFilterConfig.minFareRupees
        DirectNumericField.MAIN_PICKUP -> config.distanceFilterConfig.maxPickupDistanceKm
        DirectNumericField.MAIN_DROP -> config.distanceFilterConfig.maxDropDistanceKm
        DirectNumericField.QUICK_PICKUP -> config.fastestModeMaxPickupDistanceKm
        DirectNumericField.PICKUP_GUARD_MAX -> config.pickupRejectGuardMaxPickupKm
    }

class FiltersViewModel(
    private val preferencesRepository: RidePreferencesRepository,
    private val userDataSyncRepository: UserDataSyncRepository? = null
) : ViewModel() {

    val filterConfig: StateFlow<RideFilterConfig> = preferencesRepository.filterConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RideFilterConfig())

    private val _uiToastEvent = MutableSharedFlow<String>()
    val uiToastEvent: SharedFlow<String> = _uiToastEvent.asSharedFlow()

    private val commitMutex = Mutex()

    init {
        viewModelScope.launch {
            try {
                preferencesRepository.migrateTimeBasedFiltersMasterBulkToggleOnce()
            } catch (_: Exception) {
                _uiToastEvent.emit(
                    "Time-Based Filters could not be synchronized. Review the saved rule values and try again."
                )
            }
        }
    }

    /** Only a verified local commit emits success; never confirm a stale/no-op merge. */
    private fun commit(message: String, block: suspend () -> Boolean) {
        viewModelScope.launch {
            // Keep UI Snackbar collection and network backup OUTSIDE the serialization mutex.
            val result = commitMutex.withLock {
                try {
                    Pair(block(), null as String?)
                } catch (error: IllegalArgumentException) {
                    Pair(false, error.message ?: "Invalid filter value.")
                } catch (_: Exception) {
                    Pair(false, "Could not save setting. Please retry.")
                }
            }
            if (result.second != null) {
                _uiToastEvent.emit(result.second!!)
            } else if (result.first) {
                // Local DataStore has finished; backup failure must not cancel the success.
                // Run backup independently so a slow server cannot delay later edits.
                viewModelScope.launch {
                    try { userDataSyncRepository?.markDirtyAndBackup() } catch (_: Exception) {
                        // Saved locally; sync can retry on next foreground.
                    }
                }
                _uiToastEvent.emit(message)
            }
        }
    }

    fun reportValidationError(message: String) {
        viewModelScope.launch { _uiToastEvent.emit(message) }
    }

    fun saveGlobalFilterMode(mode: FilterMode) {
        commit("Global Filter Mode saved") {
            val current = preferencesRepository.filterConfig.first()
            if (current.filterMode == mode) return@commit false
            preferencesRepository.setGlobalFilterMode(mode)
            val saved = preferencesRepository.filterConfig.first()
            check(saved.filterMode == mode) { "Global Filter Mode save could not be verified." }
            true
        }
    }

    fun setDirectToggle(setting: DirectFilterToggle, enabled: Boolean) {
        commit(DirectSaveText.toggle(setting, enabled)) {
            preferencesRepository.setDirectToggle(setting, enabled)
            true
        }
    }

    fun setDirectNumeric(field: DirectNumericField, raw: String) {
        val value = try { DirectSaveText.safeNumber(raw) }
        catch (_: IllegalArgumentException) {
            reportValidationError("Enter a valid filter value.")
            return
        }
        if (field == DirectNumericField.PICKUP_GUARD_MAX && value == null) {
            reportValidationError("Enter a valid maximum pickup distance.")
            return
        }
        commit("Filter value updated") {
            val current = preferencesRepository.filterConfig.first()
            // A focus/lifecycle/debounce callback may repeat the value just saved.
            // Do not write, back up, or confirm an unchanged value.
            if (persistedDirectNumeric(current, field) == value) return@commit false
            if (field != DirectNumericField.QUICK_PICKUP &&
                field != DirectNumericField.PICKUP_GUARD_MAX) {
                val previous = DynamicFilterRule(
                    id = "main-filter",
                    enabled = current.isMainFilterEnabled,
                    minimumRupees = current.fareFilterConfig.minFareRupees,
                    maxPickupKm = current.distanceFilterConfig.maxPickupDistanceKm,
                    maxDropKm = current.distanceFilterConfig.maxDropDistanceKm
                )
                val candidate = when (field) {
                    DirectNumericField.MAIN_FARE -> previous.copy(minimumRupees = value)
                    DirectNumericField.MAIN_PICKUP -> previous.copy(maxPickupKm = value)
                    DirectNumericField.MAIN_DROP -> previous.copy(maxDropKm = value)
                    else -> previous
                }
                if (DynamicFilterRules.mainEditIntroducesDuplicate(
                        previous, candidate, current.effectiveNormalFilters()
                    )) {
                    throw IllegalArgumentException(DynamicFilterRules.DUPLICATE_DIALOG_TITLE)
                }
            }
            preferencesRepository.setDirectNumeric(field, value)
            val persisted = preferencesRepository.filterConfig.first()
            if (persistedDirectNumeric(persisted, field) != value) {
                throw IllegalArgumentException("Filter save was not confirmed. Please retry.")
            }
            true
        }
    }

    /** Save the independent Flex Filter criteria in one DataStore transaction. */
    /** Commit Admin pickup exclusions without changing any other filter or group. */
    fun saveAdminPickupBlockedLocations(raw: String) {
        val parsed = try {
            AdminPickupLocations.parse(raw)
        } catch (e: IllegalArgumentException) {
            reportValidationError(e.message ?: "Enter valid pickup addresses.")
            return
        }
        commit("Blocked pickup locations saved") {
            val current = preferencesRepository.filterConfig.first()
            if (current.adminPickupBlockedLocations == parsed) return@commit false
            preferencesRepository.setAdminPickupBlockedLocations(parsed)
            val saved = preferencesRepository.filterConfig.first()
            check(saved.adminPickupBlockedLocations == parsed) {
                "Blocked pickup locations could not be verified."
            }
            true
        }
    }

    fun saveAdminFlexCriteria(minFareRaw: String, pickupRaw: String, dropRaw: String) {
        val values = try {
            listOf(minFareRaw, pickupRaw, dropRaw).map { raw ->
                DirectSaveText.safeNumber(raw)
                    ?: throw IllegalArgumentException("Enter all three Flex Filter values.")
            }
        } catch (e: IllegalArgumentException) {
            reportValidationError(e.message ?: "Enter valid Flex Filter values.")
            return
        }
        commit("Flex Filter settings saved") {
            val current = preferencesRepository.filterConfig.first()
            if (current.adminFlexMinFareRupees == values[0] &&
                current.adminFlexMaxPickupKm == values[1] &&
                current.adminFlexMaxDropKm == values[2]) return@commit false
            preferencesRepository.setAdminFlexCriteria(values[0], values[1], values[2])
            val saved = preferencesRepository.filterConfig.first()
            check(saved.adminFlexMinFareRupees == values[0] &&
                saved.adminFlexMaxPickupKm == values[1] &&
                saved.adminFlexMaxDropKm == values[2]) {
                "Flex Filter settings could not be verified."
            }
            true
        }
    }

    /** Save the independent Rapido ETA limits and enabled state as one verified commit. */
    fun saveEtaFilterSettings(
        enabled: Boolean,
        pickupRaw: String,
        dropRaw: String,
        totalRaw: String
    ) {
        fun parseLimit(raw: String, label: String): Int? {
            val value = raw.trim()
            if (value.isEmpty()) return null
            return value.toIntOrNull()?.takeIf { it > 0 }
                ?: throw IllegalArgumentException("$label must be a whole number greater than zero.")
        }

        val parsed = try {
            listOf(
                parseLimit(pickupRaw, "Max Pickup ETA"),
                parseLimit(dropRaw, "Max Drop ETA"),
                parseLimit(totalRaw, "Total Ride ETA")
            )
        } catch (error: IllegalArgumentException) {
            reportValidationError(error.message ?: "Enter valid ETA limits.")
            return
        }

        if (enabled && parsed.all { it == null }) {
            reportValidationError("Set at least one ETA limit before enabling ETA Filter.")
            return
        }

        commit("ETA Filter settings saved") {
            val current = preferencesRepository.filterConfig.first()
            if (current.isEtaFilterEnabled == enabled &&
                current.maxPickupEtaMinutes == parsed[0] &&
                current.maxDropEtaMinutes == parsed[1] &&
                current.maxTotalRideEtaMinutes == parsed[2]) return@commit false

            preferencesRepository.setEtaFilterSettings(
                enabled = enabled,
                pickupMinutes = parsed[0],
                dropMinutes = parsed[1],
                totalMinutes = parsed[2]
            )
            val saved = preferencesRepository.filterConfig.first()
            check(saved.isEtaFilterEnabled == enabled &&
                saved.maxPickupEtaMinutes == parsed[0] &&
                saved.maxDropEtaMinutes == parsed[1] &&
                saved.maxTotalRideEtaMinutes == parsed[2]) {
                "ETA Filter settings could not be verified."
            }
            true
        }
    }

    /** Save up to ten Time-Based rules and verify the persisted rows. */
    fun saveTimeBasedFilters(filters: List<TimeBasedOrderFilter>) {
        val maxFilters = com.example.model.TimeBasedOrderFilterLimits.MAX_FILTERS
        if (filters.size > maxFilters || filters.map { it.id }.distinct().size != filters.size ||
            filters.any { !it.isValidForStorage() }) {
            reportValidationError("Time-Based Filters must contain at most $maxFilters valid, uniquely identified rows.")
            return
        }
        commit("Time-Based Filters saved") {
            preferencesRepository.setTimeBasedFilters(filters)
            val saved = preferencesRepository.filterConfig.first()
            check(saved.timeBasedFilters == filters) {
                "Time-Based Filter settings could not be verified."
            }
            true
        }
    }

    /**
     * Master ON/OFF bulk-updates every saved row. Per-row controls remain available
     * while the master is ON, so drivers can still fine-tune their OR alternatives.
     */
    fun setTimeBasedFiltersMasterEnabled(enabled: Boolean) {
        val message = if (enabled) {
            "Time-Based Filters turned ON — all saved rules enabled."
        } else {
            "Time-Based Filters turned OFF — all saved rules disabled."
        }
        commit(message) {
            val current = preferencesRepository.filterConfig.first()
            val updatedRules = current.timeBasedFilters.map { it.copy(enabled = enabled) }
            if (enabled && current.timeBasedFilters.any { !it.isComplete() }) {
                throw IllegalArgumentException(
                    "Complete Min Fare, Max Pickup and Drop min in every rule before turning the master ON."
                )
            }
            if (current.timeBasedFiltersMasterEnabled == enabled &&
                current.timeBasedFilters == updatedRules
            ) return@commit false

            preferencesRepository.setTimeBasedFiltersMasterEnabled(enabled)
            val saved = preferencesRepository.filterConfig.first()
            check(saved.timeBasedFiltersMasterEnabled == enabled &&
                saved.timeBasedFilters == updatedRules
            ) {
                "Time-Based master and all rule switches could not be verified."
            }
            true
        }
    }

    /** Activate a saved Time-Based family without changing any row switches. */
    fun activateTimeBasedFilterFamily() {
        commit("Time-Based Order Filters activated") {
            val current = preferencesRepository.filterConfig.first()
            val hasActiveCompleteRow = current.timeBasedFilters.any { it.enabled && it.isComplete() }
            if (!current.timeBasedFiltersMasterEnabled || !hasActiveCompleteRow) {
                require(current.timeBasedFilters.isNotEmpty() && current.timeBasedFilters.all { it.isComplete() }) {
                    "Complete every saved Time-Based Filter before activating this family."
                }
                preferencesRepository.setTimeBasedFiltersMasterEnabled(true)
            } else {
                preferencesRepository.setActiveRideFilterFamilyMode(RideFilterFamilyMode.TIME_BASED)
            }
            val saved = preferencesRepository.filterConfig.first()
            check(saved.activeRideFilterFamilyMode == RideFilterFamilyMode.TIME_BASED &&
                saved.timeBasedFiltersMasterEnabled &&
                saved.timeBasedFilters.any { it.enabled && it.isComplete() }
            ) { "Time-Based Order Filters activation could not be verified." }
            true
        }
    }

    /** Return to the Standard family; all Time-Based rows remain saved and unchanged. */
    fun activateStandardFilterFamily() {
        commit("Standard Filters activated — Time-Based settings preserved") {
            val current = preferencesRepository.filterConfig.first()
            if (current.activeRideFilterFamilyMode == RideFilterFamilyMode.STANDARD) return@commit false
            preferencesRepository.setActiveRideFilterFamilyMode(RideFilterFamilyMode.STANDARD)
            val saved = preferencesRepository.filterConfig.first()
            check(saved.activeRideFilterFamilyMode == RideFilterFamilyMode.STANDARD) {
                "Standard Filters activation could not be verified."
            }
            true
        }
    }

    fun setDirectDynamicRules(
        extra: Boolean,
        rules: List<DynamicFilterRule>,
        message: String,
        before: List<DynamicFilterRule>
    ) {
        commit(message) {
            val current = preferencesRepository.filterConfig.first()
            val saved = if (extra) current.extraAmountFilters else current.effectiveNormalFilters()
            val updated = com.example.model.DirectDynamicMerge.apply(saved, before, rules)
            val peers = if (extra) emptyList() else listOf(
                DynamicFilterRule("main-filter", current.isMainFilterEnabled,
                    current.fareFilterConfig.minFareRupees,
                    current.distanceFilterConfig.maxPickupDistanceKm,
                    current.distanceFilterConfig.maxDropDistanceKm)
            )
            require(DynamicFilterRules.allValid(updated)) { "Enter at least one filter value." }
            require(!DynamicFilterRules.introducesDuplicate(updated, saved, peers)) {
                DynamicFilterRules.DUPLICATE_DIALOG_TITLE
            }
            if (updated == saved) return@commit false
            preferencesRepository.setDirectDynamicRules(extra, updated)
            val verified = preferencesRepository.filterConfig.first()
            val persisted = if (extra) verified.extraAmountFilters else verified.effectiveNormalFilters()
            check(persisted == updated) { "Filter save was not confirmed. Please retry." }
            true
        }
    }

}
