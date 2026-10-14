package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.RideFilterConfig
import com.example.repository.RidePreferencesRepository
import com.example.repository.UserDataSyncRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FiltersViewModel(
    private val preferencesRepository: RidePreferencesRepository,
    private val userDataSyncRepository: UserDataSyncRepository? = null
) : ViewModel() {

    val filterConfig: StateFlow<RideFilterConfig> = preferencesRepository.filterConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RideFilterConfig())

    private val _uiToastEvent = MutableSharedFlow<String>()
    val uiToastEvent: SharedFlow<String> = _uiToastEvent.asSharedFlow()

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
