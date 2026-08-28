package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.AreaAction
import com.example.model.GoToGroup
import com.example.model.NoGoArea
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
    private val areaRepository: AreaRepository
) : ViewModel() {

    val goToGroups: StateFlow<List<GoToGroup>> = areaRepository.goToGroups
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val noGoAreas: StateFlow<List<NoGoArea>> = areaRepository.noGoAreas
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiToastEvent = MutableSharedFlow<String>()
    val uiToastEvent: SharedFlow<String> = _uiToastEvent.asSharedFlow()

    fun createGoToGroup(
        name: String,
        areas: List<String>,
        minPickup: Float,
        maxPickup: Float,
        minDrop: Float,
        maxDrop: Float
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
            minPickupDistanceKm = minPickup,
            maxPickupDistanceKm = maxPickup,
            minDropDistanceKm = minDrop,
            maxDropDistanceKm = maxDrop
        )
        viewModelScope.launch {
            areaRepository.addGoToGroup(group)
            _uiToastEvent.emit("GO TO Group '${group.name}' created")
        }
    }

    fun updateGoToGroup(group: GoToGroup) {
        viewModelScope.launch {
            areaRepository.updateGoToGroup(group)
            _uiToastEvent.emit("Group '${group.name}' updated")
        }
    }

    fun deleteGoToGroup(groupId: String) {
        viewModelScope.launch {
            areaRepository.deleteGoToGroup(groupId)
            _uiToastEvent.emit("Group deleted")
        }
    }

    fun toggleGoToGroup(groupId: String, isEnabled: Boolean) {
        viewModelScope.launch {
            areaRepository.toggleGoToGroup(groupId, isEnabled)
        }
    }

    fun createNoGoArea(name: String, action: AreaAction) {
        if (name.isBlank()) {
            viewModelScope.launch { _uiToastEvent.emit("Please enter an area name") }
            return
        }
        val area = NoGoArea(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            isEnabled = true,
            preferredAction = action
        )
        viewModelScope.launch {
            areaRepository.addNoGoArea(area)
            _uiToastEvent.emit("NO GO Area '${area.name}' added")
        }
    }

    fun updateNoGoArea(area: NoGoArea) {
        viewModelScope.launch {
            areaRepository.updateNoGoArea(area)
            _uiToastEvent.emit("NO GO Area updated")
        }
    }

    fun deleteNoGoArea(areaId: String) {
        viewModelScope.launch {
            areaRepository.deleteNoGoArea(areaId)
            _uiToastEvent.emit("NO GO Area deleted")
        }
    }

    fun toggleNoGoArea(areaId: String, isEnabled: Boolean) {
        viewModelScope.launch {
            areaRepository.toggleNoGoArea(areaId, isEnabled)
        }
    }
}
