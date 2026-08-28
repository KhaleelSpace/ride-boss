package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.DistanceFilterConfig
import com.example.model.OutOfRangeAction
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RuleScope
import com.example.repository.RidePreferencesRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FiltersViewModel(
    private val preferencesRepository: RidePreferencesRepository
) : ViewModel() {

    val filterConfig: StateFlow<RideFilterConfig> = preferencesRepository.filterConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RideFilterConfig())

    private val _uiToastEvent = MutableSharedFlow<String>()
    val uiToastEvent: SharedFlow<String> = _uiToastEvent.asSharedFlow()

    fun updateGlobalPickup(minKm: Float, maxKm: Float) {
        if (minKm > maxKm) {
            viewModelScope.launch { _uiToastEvent.emit("Minimum pickup cannot exceed maximum pickup distance") }
            return
        }
        val current = filterConfig.value
        val updated = current.copy(
            globalDistanceConfig = current.globalDistanceConfig.copy(
                minPickupDistanceKm = minKm,
                maxPickupDistanceKm = maxKm
            )
        )
        saveConfig(updated)
    }

    fun updateGlobalDrop(minKm: Float, maxKm: Float) {
        if (minKm > maxKm) {
            viewModelScope.launch { _uiToastEvent.emit("Minimum drop cannot exceed maximum drop distance") }
            return
        }
        val current = filterConfig.value
        val updated = current.copy(
            globalDistanceConfig = current.globalDistanceConfig.copy(
                minDropDistanceKm = minKm,
                maxDropDistanceKm = maxKm
            )
        )
        saveConfig(updated)
    }

    fun toggleGlobalDistance(isEnabled: Boolean) {
        val current = filterConfig.value
        val updated = current.copy(
            globalDistanceConfig = current.globalDistanceConfig.copy(isEnabled = isEnabled)
        )
        saveConfig(updated)
    }

    fun updateOutOfRangeAction(action: OutOfRangeAction) {
        val current = filterConfig.value
        saveConfig(current.copy(outOfRangeAction = action))
    }

    fun toggleFareFilter(isEnabled: Boolean) {
        val current = filterConfig.value
        val updated = current.copy(
            fareFilterConfig = current.fareFilterConfig.copy(isEnabled = isEnabled)
        )
        saveConfig(updated)
    }

    fun updateFareFilterSettings(
        minFare: Float,
        isMaxFareEnabled: Boolean,
        maxFare: Float,
        action: OutOfRangeAction
    ) {
        if (isMaxFareEnabled && minFare > maxFare) {
            viewModelScope.launch { _uiToastEvent.emit("Minimum fare cannot exceed maximum fare") }
            return
        }
        val current = filterConfig.value
        val updated = current.copy(
            fareFilterConfig = current.fareFilterConfig.copy(
                minFareRupees = minFare,
                isMaxFareEnabled = isMaxFareEnabled,
                maxFareRupees = maxFare,
                outOfRangeAction = action
            )
        )
        saveConfig(updated)
    }

    fun updateRuleScope(scope: RuleScope) {

        val current = filterConfig.value
        saveConfig(current.copy(ruleScope = scope))
    }

    fun togglePlatform(platform: RidePlatform, isEnabled: Boolean) {
        val current = filterConfig.value
        val updated = when (platform) {
            RidePlatform.RAPIDO -> current.copy(rapidoEnabled = isEnabled)
            RidePlatform.UBER -> current.copy(uberEnabled = isEnabled)
            RidePlatform.OLA -> current.copy(olaEnabled = isEnabled)
        }
        saveConfig(updated)
    }

    fun updatePlatformDistance(
        platform: RidePlatform,
        minPickup: Float,
        maxPickup: Float,
        minDrop: Float,
        maxDrop: Float
    ) {
        if (minPickup > maxPickup || minDrop > maxDrop) {
            viewModelScope.launch { _uiToastEvent.emit("Minimum distance cannot exceed maximum distance") }
            return
        }
        val current = filterConfig.value
        val config = DistanceFilterConfig(
            isEnabled = true,
            minPickupDistanceKm = minPickup,
            maxPickupDistanceKm = maxPickup,
            minDropDistanceKm = minDrop,
            maxDropDistanceKm = maxDrop
        )
        val updated = when (platform) {
            RidePlatform.RAPIDO -> current.copy(rapidoDistanceConfig = config)
            RidePlatform.UBER -> current.copy(uberDistanceConfig = config)
            RidePlatform.OLA -> current.copy(olaDistanceConfig = config)
        }
        saveConfig(updated)
    }

    private fun saveConfig(config: RideFilterConfig) {
        viewModelScope.launch {
            preferencesRepository.updateFilterConfig(config)
        }
    }
}
