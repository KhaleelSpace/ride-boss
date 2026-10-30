package com.example.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.AreaAction
import com.example.model.GoToGroup
import com.example.model.normalizeAreaName
import com.example.model.DirectSaveText
import com.example.model.AreaGroupSearchSide
import com.example.model.findAllGroupsEnableConflict
import com.example.model.findMasterResumeConflict
import com.example.model.masterResumeConflictMessage
import com.example.model.areaActivationConflictMessage
import com.example.model.countAllGroupsEnableConflictPairs
import com.example.repository.RidePreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val userDataSyncRepository: UserDataSyncRepository? = null,
    private val preferencesRepository: RidePreferencesRepository =
        RidePreferencesRepository(context.applicationContext)
) : ViewModel() {
    private val areaSwitchMutex = Mutex()

    // The stored rule-engine gate means ANY active group, not "every group".
    // The visible master switch uses ALL instead, so mixed states remain active.
    private suspend fun syncGoToGate() {
        preferencesRepository.setGoToGroupsMasterEnabled(
            areaRepository.goToGroups.first().any { it.isEnabled })
    }

    private suspend fun syncNoGoGate() {
        preferencesRepository.setNoGoGroupsMasterEnabled(
            areaRepository.noGoAreas.first().any { it.isEnabled })
    }

    private fun toggleAll(side: AreaGroupSearchSide, enabled: Boolean) {
        viewModelScope.launch {
            val outcome = areaSwitchMutex.withLock {
                try {
                    // Re-read persisted rows, not a possibly stale composable snapshot.
                    val go = areaRepository.goToGroups.first()
                    val no = areaRepository.noGoAreas.first()
                    val config = preferencesRepository.filterConfig.first()
                    val conflict = if (enabled) {
                        findAllGroupsEnableConflict(side, go, no, config)
                    } else null
                    if (conflict != null) {
                        return@withLock Pair(false, areaActivationConflictMessage(
                            side, conflict, pairCount = countAllGroupsEnableConflictPairs(
                                side, go, no, config)))
                    }
                    if (side == AreaGroupSearchSide.GO_TO) {
                        areaRepository.setAllGoToGroupsEnabled(enabled)
                        preferencesRepository.setGoToGroupsMasterEnabled(enabled && go.isNotEmpty())
                    } else {
                        areaRepository.setAllNoGoGroupsEnabled(enabled)
                        preferencesRepository.setNoGoGroupsMasterEnabled(enabled && no.isNotEmpty())
                    }
                    Pair(true, "All ${if (side == AreaGroupSearchSide.GO_TO) "GO TO" else "NO GO"} groups ${if (enabled) "ON" else "OFF"}")
                } catch (_: Exception) {
                    Pair(false, "Could not save all group switches. Please retry.")
                }
            }
            if (outcome.first) viewModelScope.launch {
                try { userDataSyncRepository?.markDirtyAndBackup() } catch (_: Exception) {}
            }
            _uiToastEvent.emit(outcome.second)
        }
    }

    fun toggleAllGoToGroups(enabled: Boolean) = toggleAll(AreaGroupSearchSide.GO_TO, enabled)
    fun toggleAllNoGoGroups(enabled: Boolean) = toggleAll(AreaGroupSearchSide.NO_GO, enabled)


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
            syncGoToGate()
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
            syncGoToGate()
            userDataSyncRepository?.markDirtyAndBackup()
            _uiToastEvent.emit("Group '${group.name}' updated")
        }
    }

    fun deleteGoToGroup(groupId: String) {
        viewModelScope.launch {
            areaRepository.deleteGoToGroup(groupId)
            syncGoToGate()
            userDataSyncRepository?.markDirtyAndBackup()
            _uiToastEvent.emit("Group deleted")
        }
    }

    fun toggleGoToGroup(groupId: String, isEnabled: Boolean) {
        viewModelScope.launch {
            val name = goToGroups.value.firstOrNull { it.id == groupId }?.name ?: "Group"
            val result = areaSwitchMutex.withLock {
                try {
                    // An individual ON must not reactivate a cross-side overlap
                    // when it also resumes a previously OFF master gate.
                    if (isEnabled) {
                        val go = areaRepository.goToGroups.first()
                        val no = areaRepository.noGoAreas.first()
                        val current = preferencesRepository.filterConfig.first()
                        val conflict = findMasterResumeConflict(
                            AreaGroupSearchSide.GO_TO,
                            go.map { if (it.id == groupId) it.copy(isEnabled = true) else it },
                            no,
                            current
                        )
                        if (conflict != null) return@withLock Pair(false,
                            areaActivationConflictMessage(
                                AreaGroupSearchSide.GO_TO, conflict, groupName = name))
                    }
                    areaRepository.toggleGoToGroup(groupId, isEnabled)
                    syncGoToGate()
                    Pair(true, DirectSaveText.areaGroup(true, name, isEnabled))
                } catch (_: Exception) { Pair(false, "Could not save group switch. Please retry.") }
            }
            if (result.first) viewModelScope.launch {
                try { userDataSyncRepository?.markDirtyAndBackup() } catch (_: Exception) {}
            }
            _uiToastEvent.emit(result.second)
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
            syncNoGoGate()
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
            syncNoGoGate()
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
            syncNoGoGate()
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
            val result = areaSwitchMutex.withLock {
                try {
                    // An individual ON must not reactivate a cross-side overlap
                    // when it also resumes a previously OFF master gate.
                    if (isEnabled) {
                        val go = areaRepository.goToGroups.first()
                        val no = areaRepository.noGoAreas.first()
                        val current = preferencesRepository.filterConfig.first()
                        val conflict = findMasterResumeConflict(
                            AreaGroupSearchSide.NO_GO,
                            go,
                            no.map { if (it.id == groupId) it.copy(isEnabled = true) else it },
                            current
                        )
                        if (conflict != null) return@withLock Pair(false,
                            areaActivationConflictMessage(
                                AreaGroupSearchSide.NO_GO, conflict, groupName = name))
                    }
                    areaRepository.toggleNoGoGroup(groupId, isEnabled)
                    syncNoGoGate()
                    Pair(true, DirectSaveText.areaGroup(false, name, isEnabled))
                } catch (_: Exception) { Pair(false, "Could not save group switch. Please retry.") }
            }
            if (result.first) viewModelScope.launch {
                try { userDataSyncRepository?.markDirtyAndBackup() } catch (_: Exception) {}
            }
            _uiToastEvent.emit(result.second)
        }
    }

    fun toggleNoGoArea(areaId: String, isEnabled: Boolean) {
        toggleNoGoGroup(areaId, isEnabled)
    }


    /**
     * Copy across GO TO ↔ NO GO without changing the source or enabling the copy.
     * Merge is additive, keeps the destination's settings, and requires it to be OFF.
     * Re-read persisted groups under the same mutex used for ON/OFF conflict checks.
     */
    fun copyGroupToOpposite(sourceSide: AreaGroupSearchSide, sourceId: String, merge: Boolean) {
        viewModelScope.launch {
            val (saved, message) = areaSwitchMutex.withLock {
                try {
                    val go = areaRepository.goToGroups.first()
                    val no = areaRepository.noGoAreas.first()
                    if (sourceSide == AreaGroupSearchSide.GO_TO) {
                        val source = go.firstOrNull { it.id == sourceId }
                            ?: return@withLock false to "GO TO group no longer exists."
                        val matches = no.filter { normalizeAreaName(it.name) == normalizeAreaName(source.name) }
                        if (merge) {
                            if (matches.size != 1) return@withLock false to
                                "Select one matching NO GO group to merge into."
                            val target = matches.single()
                            if (target.isEnabled) return@withLock false to
                                "Turn the destination NO GO group OFF before merging."
                            val existing = target.areas.map(::normalizeAreaName).toSet()
                            val additions = source.areas.filter { normalizeAreaName(it) !in existing }
                                .distinctBy(::normalizeAreaName)
                            if (additions.isEmpty()) return@withLock false to "All Sub-Areas are already present."
                            areaRepository.updateNoGoGroup(target.copy(areas = target.areas + additions))
                            true to "Merged ${additions.size} Sub-Areas into NO GO · ${target.name} (still OFF)"
                        } else {
                            areaRepository.addNoGoGroup(NoGoGroup(
                                id = UUID.randomUUID().toString(),
                                name = source.name,
                                areas = source.areas.toList(),
                                isEnabled = false,
                                preferredAction = AreaAction.REJECT
                            ))
                            true to "Copied GO TO · ${source.name} to NO GO (OFF)"
                        }
                    } else {
                        val source = no.firstOrNull { it.id == sourceId }
                            ?: return@withLock false to "NO GO group no longer exists."
                        val matches = go.filter { normalizeAreaName(it.name) == normalizeAreaName(source.name) }
                        if (merge) {
                            if (matches.size != 1) return@withLock false to
                                "Select one matching GO TO group to merge into."
                            val target = matches.single()
                            if (target.isEnabled) return@withLock false to
                                "Turn the destination GO TO group OFF before merging."
                            val existing = target.areas.map(::normalizeAreaName).toSet()
                            val additions = source.areas.filter { normalizeAreaName(it) !in existing }
                                .distinctBy(::normalizeAreaName)
                            if (additions.isEmpty()) return@withLock false to "All Sub-Areas are already present."
                            areaRepository.updateGoToGroup(target.copy(areas = target.areas + additions))
                            true to "Merged ${additions.size} Sub-Areas into GO TO · ${target.name} (still OFF)"
                        } else {
                            areaRepository.addGoToGroup(GoToGroup(
                                id = UUID.randomUUID().toString(),
                                name = source.name,
                                areas = source.areas.toList(),
                                isEnabled = false
                                // Defaults use saved Filter Settings; never import NO GO rejection.
                            ))
                            true to "Copied NO GO · ${source.name} to GO TO (OFF)"
                        }
                    }
                } catch (_: Exception) { false to "Copy/Merge could not be saved. No source group was changed." }
            }
            if (saved) {
                try { userDataSyncRepository?.markDirtyAndBackup() } catch (_: Exception) {}
            }
            _uiToastEvent.emit(message)
        }
    }

    /** Only remove one exact recorded occurrence after the user's confirmation. */
    fun removeRepeatedSubArea(side: AreaGroupSearchSide, groupId: String, areaName: String) {
        viewModelScope.launch {
            val (saved, message) = areaSwitchMutex.withLock {
                try {
                    val key = normalizeAreaName(areaName)
                    if (key.isEmpty()) return@withLock false to "Invalid Sub-Area."
                    if (side == AreaGroupSearchSide.GO_TO) {
                        val group = areaRepository.goToGroups.first().firstOrNull { it.id == groupId }
                            ?: return@withLock false to "GO TO group no longer exists."
                        val index = group.areas.indexOfFirst { normalizeAreaName(it) == key }
                        if (index < 0) return@withLock false to "Sub-Area already removed."
                        areaRepository.updateGoToGroup(group.copy(
                            areas = group.areas.toMutableList().apply { removeAt(index) }
                        ))
                    } else {
                        val group = areaRepository.noGoAreas.first().firstOrNull { it.id == groupId }
                            ?: return@withLock false to "NO GO group no longer exists."
                        val index = group.areas.indexOfFirst { normalizeAreaName(it) == key }
                        if (index < 0) return@withLock false to "Sub-Area already removed."
                        areaRepository.updateNoGoGroup(group.copy(
                            areas = group.areas.toMutableList().apply { removeAt(index) }
                        ))
                    }
                    true to "Removed ${areaName.trim()} from selected group"
                } catch (_: Exception) { false to "Could not remove Sub-Area. Please retry." }
            }
            if (saved) {
                try { userDataSyncRepository?.markDirtyAndBackup() } catch (_: Exception) {}
            }
            _uiToastEvent.emit(message)
        }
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
