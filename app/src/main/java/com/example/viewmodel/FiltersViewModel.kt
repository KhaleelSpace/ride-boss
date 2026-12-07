package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.AdminPickupLocations
import com.example.model.RideFilterConfig
import com.example.model.FilterMode
import com.example.model.DirectFilterToggle
import com.example.model.DirectNumericField
import com.example.model.DirectSaveText
import com.example.model.DynamicFilterRule
import com.example.model.DynamicFilterRules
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

    fun saveSmartDrivoFilterSettings(proposed: RideFilterConfig) {
        commit("Smart Filter Mode settings saved") {
            val current = preferencesRepository.filterConfig.first()
            val candidate = current.copy(
                exclusiveSmartFilterMode = proposed.exclusiveSmartFilterMode,
                kmEarningsSets = proposed.kmEarningsSets,
                minHourlyRupeesPerHour = proposed.minHourlyRupeesPerHour,
                minHourlyMaxPickupKm = proposed.minHourlyMaxPickupKm,
                fareMatchMinFareRupees = proposed.fareMatchMinFareRupees,
                fareMatchMaxFareRupees = proposed.fareMatchMaxFareRupees,
                distanceMatchMaxPickupKm = proposed.distanceMatchMaxPickupKm,
                distanceMatchMaxDropKm = proposed.distanceMatchMaxDropKm
            )
            if (candidate.exclusiveSmartFilterMode == current.exclusiveSmartFilterMode &&
                candidate.kmEarningsSets == current.kmEarningsSets &&
                candidate.minHourlyRupeesPerHour == current.minHourlyRupeesPerHour &&
                candidate.minHourlyMaxPickupKm == current.minHourlyMaxPickupKm &&
                candidate.fareMatchMinFareRupees == current.fareMatchMinFareRupees &&
                candidate.fareMatchMaxFareRupees == current.fareMatchMaxFareRupees &&
                candidate.distanceMatchMaxPickupKm == current.distanceMatchMaxPickupKm &&
                candidate.distanceMatchMaxDropKm == current.distanceMatchMaxDropKm
            ) return@commit false

            preferencesRepository.setSmartDrivoFilterSettings(candidate)
            val saved = preferencesRepository.filterConfig.first()
            check(
                saved.exclusiveSmartFilterMode == candidate.exclusiveSmartFilterMode &&
                    saved.kmEarningsSets == candidate.kmEarningsSets &&
                    saved.minHourlyRupeesPerHour == candidate.minHourlyRupeesPerHour &&
                    saved.minHourlyMaxPickupKm == candidate.minHourlyMaxPickupKm &&
                    saved.fareMatchMinFareRupees == candidate.fareMatchMinFareRupees &&
                    saved.fareMatchMaxFareRupees == candidate.fareMatchMaxFareRupees &&
                    saved.distanceMatchMaxPickupKm == candidate.distanceMatchMaxPickupKm &&
                    saved.distanceMatchMaxDropKm == candidate.distanceMatchMaxDropKm
            ) { "Smart Filter Mode save could not be verified." }
            true
        }
    }

    fun setGoToGroupsMasterEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setGoToGroupsMasterEnabled(enabled)
            userDataSyncRepository?.markDirtyAndBackup()
        }
    }

    fun setNoGoGroupsMasterEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setNoGoGroupsMasterEnabled(enabled)
            userDataSyncRepository?.markDirtyAndBackup()
        }
    }

    fun applyChanges(config: RideFilterConfig) {
        viewModelScope.launch {
            preferencesRepository.updateFilterConfig(config)
            userDataSyncRepository?.markDirtyAndBackup()
            _uiToastEvent.emit("Filter changes applied successfully")
        }
    }
}
