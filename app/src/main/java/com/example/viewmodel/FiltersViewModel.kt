package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.repository.RidePreferencesRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FiltersViewModel(private val preferencesRepository: RidePreferencesRepository) : ViewModel() {
    val filterConfig: StateFlow<RideFilterConfig> = preferencesRepository.filterConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RideFilterConfig())
    private val _uiToastEvent = MutableSharedFlow<String>()
    val uiToastEvent: SharedFlow<String> = _uiToastEvent.asSharedFlow()

    fun applyChanges(config: RideFilterConfig) {
        viewModelScope.launch {
            preferencesRepository.updateFilterConfig(config)
            _uiToastEvent.emit("Filter changes applied successfully")
        }
    }

    fun setPlatformEnabled(platform: RidePlatform, enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setPlatformEnabled(platform, enabled) }
    }
}