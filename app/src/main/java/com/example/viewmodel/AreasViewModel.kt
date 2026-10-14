package com.example.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.AreaAction
import com.example.model.GoToGroup
import com.example.model.DirectSaveText
import com.example.model.NoGoGroup
import com.example.repository.AreaRepository
import com.example.repository.UserDataSyncRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class AreasViewModel(
    private val areaRepository: AreaRepository,
    context: Context,
    private val userDataSyncRepository: UserDataSyncRepository? = null
) : ViewModel() {

    private val groupOrderPreferences = context.applicationContext.getSharedPreferences(
        "ride_boss_area_group_order",
        Context.MODE_PRIVATE
    )
    private val goToOrderVersion = MutableStateFlow(0)
    private val noGoOrderVersion = MutableStateFlow(0)

    val goToGroups: StateFlow<List<GoToGroup>> = combine(
        areaRepository.goToGroups,
        goToOrderVersion
    ) { groups, _ ->
        applyStoredGroupOrder(groups, GO_TO_ORDER_KEY) { it.id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val noGoAreas: StateFlow<List<NoGoGroup>> = combine(
        areaRepository.noGoAreas,
        noGoOrderVersion
    ) { groups, _ ->
        applyStoredGroupOrder(groups, NO_GO_ORDER_KEY) { it.id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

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
            userDataSyncRepository?.markDirtyAndBackup()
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
            userDataSyncRepository?.markDirtyAndBackup()
            _uiToastEvent.emit("Group '${group.name}' updated")
        }
    }

    fun deleteGoToGroup(groupId: String) {
        viewModelScope.launch {
            areaRepository.deleteGoToGroup(groupId)
            userDataSyncRepository?.markDirtyAndBackup()
            _uiToastEvent.emit("Group deleted")
        }
    }

    fun toggleGoToGroup(groupId: String, isEnabled: Boolean) {
        viewModelScope.launch {
            val name = goToGroups.value.firstOrNull { it.id == groupId }?.name ?: "Group"
            try {
                areaRepository.toggleGoToGroup(groupId, isEnabled)
                _uiToastEvent.emit(DirectSaveText.areaGroup(true, name, isEnabled))
                try { userDataSyncRepository?.markDirtyAndBackup() } catch (_: Exception) {
                    // Local area state has already been saved.
                }
            } catch (_: Exception) {
                _uiToastEvent.emit("Could not save group switch. Please retry.")
            }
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
            userDataSyncRepository?.markDirtyAndBackup()
            _uiToastEvent.emit("NO GO Group '${group.name}' added")
        }
    }

    fun createNoGoArea(name: String, action: AreaAction) {
        createNoGoGroup(name, if (name.isNotBlank()) listOf(name.trim()) else emptyList(), action)
    }

    fun updateNoGoGroup(group: NoGoGroup) {
        viewModelScope.launch {
            areaRepository.updateNoGoGroup(group)
            userDataSyncRepository?.markDirtyAndBackup()
            _uiToastEvent.emit("NO GO Group updated")
        }
    }

    fun updateNoGoArea(area: NoGoGroup) {
        updateNoGoGroup(area)
    }

    fun deleteNoGoGroup(groupId: String) {
        viewModelScope.launch {
            areaRepository.deleteNoGoGroup(groupId)
            userDataSyncRepository?.markDirtyAndBackup()
            _uiToastEvent.emit("NO GO Area deleted")
        }
    }

    fun deleteNoGoArea(areaId: String) {
        deleteNoGoGroup(areaId)
    }

    fun toggleNoGoGroup(groupId: String, isEnabled: Boolean) {
        viewModelScope.launch {
            val name = noGoAreas.value.firstOrNull { it.id == groupId }?.name ?: "Group"
            try {
                areaRepository.toggleNoGoGroup(groupId, isEnabled)
                _uiToastEvent.emit(DirectSaveText.areaGroup(false, name, isEnabled))
                try { userDataSyncRepository?.markDirtyAndBackup() } catch (_: Exception) {
                    // Local area state has already been saved.
                }
            } catch (_: Exception) {
                _uiToastEvent.emit("Could not save group switch. Please retry.")
            }
        }
    }

    fun toggleNoGoArea(areaId: String, isEnabled: Boolean) {
        toggleNoGoGroup(areaId, isEnabled)
    }

    fun reorderGoToGroups(orderedGroupIds: List<String>) {
        saveGroupOrder(GO_TO_ORDER_KEY, orderedGroupIds)
        goToOrderVersion.value += 1
        viewModelScope.launch {
            userDataSyncRepository?.markDirtyAndBackup()
        }
    }

    fun reorderNoGoGroups(orderedGroupIds: List<String>) {
        saveGroupOrder(NO_GO_ORDER_KEY, orderedGroupIds)
        noGoOrderVersion.value += 1
        viewModelScope.launch {
            userDataSyncRepository?.markDirtyAndBackup()
        }
    }

    private fun saveGroupOrder(key: String, orderedGroupIds: List<String>) {
        val normalizedIds = orderedGroupIds
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        groupOrderPreferences.edit()
            .putString(key, normalizedIds.joinToString(ORDER_SEPARATOR))
            .apply()
    }

    private fun <T> applyStoredGroupOrder(
        groups: List<T>,
        key: String,
        idOf: (T) -> String
    ): List<T> {
        val storedIds = groupOrderPreferences.getString(key, null)
            ?.split(ORDER_SEPARATOR)
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

        if (storedIds.isEmpty()) return groups

        val rankById = storedIds.withIndex().associate { (index, id) -> id to index }
        val newGroups = groups.filter { idOf(it) !in rankById }
        val orderedExistingGroups = groups
            .filter { idOf(it) in rankById }
            .sortedBy { rankById[idOf(it)] ?: Int.MAX_VALUE }

        // Newly-created groups have no saved rank yet, so keep them first (matching
        // the existing newest-first behavior) until the user drags them into place.
        return newGroups + orderedExistingGroups
    }

    companion object {
        private const val GO_TO_ORDER_KEY = "go_to_group_order"
        private const val NO_GO_ORDER_KEY = "no_go_group_order"
        private const val ORDER_SEPARATOR = "|"
    }
}
