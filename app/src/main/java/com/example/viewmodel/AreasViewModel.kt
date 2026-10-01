package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.AreaAction
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.repository.AreaRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class AreasViewModel(
    private val areaRepository: AreaRepository,
    private val onSettingsChanged: () -> Unit = {}
) : ViewModel() {

    val goToGroups: StateFlow<List<GoToGroup>> = areaRepository.goToGroups
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val noGoAreas: StateFlow<List<NoGoGroup>> = areaRepository.noGoAreas
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiToastEvent = MutableSharedFlow<String>()
    val uiToastEvent: SharedFlow<String> = _uiToastEvent.asSharedFlow()

    fun createGoToGroup(
        name: String,
        areas: List<String>,
        maxPickup: Float? = null,
        maxDrop: Float? = null,
        minFare: Float? = null,
        maxFare: Float? = null,
        overrideMaxPickup: Boolean = false,
        overrideMaxDrop: Boolean = false,
        overrideMinFare: Boolean = false,
        overrideMaxFare: Boolean = false
    ) {
        if (name.isBlank()) {
            viewModelScope.launch { _uiToastEvent.emit("Please enter a group name") }
            return
        }
        val group = GoToGroup(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            isEnabled = true,
            areas = areas.filter { it.isNotBlank() },
            maxPickupDistanceKm = maxPickup,
            maxDropDistanceKm = maxDrop,
            minFareRupees = minFare,
            maxFareRupees = maxFare,
            overrideMaxPickupDistance = overrideMaxPickup,
            overrideMaxDropDistance = overrideMaxDrop,
            overrideMinFare = overrideMinFare,
            overrideMaxFare = overrideMaxFare
        )
        viewModelScope.launch {
            areaRepository.addGoToGroup(group)
            onSettingsChanged()
            _uiToastEvent.emit("GO TO Group '${group.name}' created")
        }
    }

    // Overload for legacy callers
    fun createGoToGroup(
        name: String,
        areas: List<String>,
        minPickup: Float,
        maxPickup: Float?,
        minDrop: Float,
        maxDrop: Float?
    ) {
        createGoToGroup(
            name = name,
            areas = areas,
            maxPickup = maxPickup,
            maxDrop = maxDrop,
            minFare = null,
            maxFare = null,
            overrideMaxPickup = maxPickup != null,
            overrideMaxDrop = maxDrop != null,
            overrideMinFare = false,
            overrideMaxFare = false
        )
    }

    fun updateGoToGroup(group: GoToGroup) {
        viewModelScope.launch {
            areaRepository.updateGoToGroup(group)
            onSettingsChanged()
            _uiToastEvent.emit("Group '${group.name}' updated")
        }
    }

    fun deleteGoToGroup(groupId: String) {
        viewModelScope.launch {
            areaRepository.deleteGoToGroup(groupId)
            onSettingsChanged()
            _uiToastEvent.emit("Group deleted")
        }
    }

    fun toggleGoToGroup(groupId: String, isEnabled: Boolean) {
        viewModelScope.launch {
            areaRepository.toggleGoToGroup(groupId, isEnabled)
            onSettingsChanged()
        }
    }

    fun createNoGoGroup(name: String, areas: List<String>, action: AreaAction = AreaAction.REJECT) {
        if (name.isBlank()) {
            viewModelScope.launch { _uiToastEvent.emit("Please enter a group name") }
            return
        }
        val group = NoGoGroup(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            isEnabled = true,
            areas = areas.filter { it.isNotBlank() },
            preferredAction = action
        )
        viewModelScope.launch {
            areaRepository.addNoGoGroup(group)
            onSettingsChanged()
            _uiToastEvent.emit("NO GO Group '${group.name}' added")
        }
    }

    fun createNoGoArea(name: String, action: AreaAction) {
        createNoGoGroup(name, if (name.isNotBlank()) listOf(name.trim()) else emptyList(), action)
    }

    fun updateNoGoGroup(group: NoGoGroup) {
        viewModelScope.launch {
            areaRepository.updateNoGoGroup(group)
            onSettingsChanged()
            _uiToastEvent.emit("NO GO Group updated")
        }
    }

    fun updateNoGoArea(area: NoGoGroup) {
        updateNoGoGroup(area)
    }

    fun deleteNoGoGroup(groupId: String) {
        viewModelScope.launch {
            areaRepository.deleteNoGoGroup(groupId)
            onSettingsChanged()
            _uiToastEvent.emit("NO GO Area deleted")
        }
    }

    fun deleteNoGoArea(areaId: String) {
        deleteNoGoGroup(areaId)
    }

    fun toggleNoGoGroup(groupId: String, isEnabled: Boolean) {
        viewModelScope.launch {
            areaRepository.toggleNoGoGroup(groupId, isEnabled)
            onSettingsChanged()
        }
    }

    fun toggleNoGoArea(areaId: String, isEnabled: Boolean) {
        toggleNoGoGroup(areaId, isEnabled)
    }
}
