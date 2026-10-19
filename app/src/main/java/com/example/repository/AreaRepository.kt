package com.example.repository

import com.example.database.GoToDao
import com.example.database.GoToGroupEntity
import com.example.database.NoGoDao
import com.example.database.NoGoGroupEntity
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class AreaRepository(
    private val goToDao: GoToDao,
    private val noGoDao: NoGoDao
) {
    val goToGroups: Flow<List<GoToGroup>> = goToDao.getAllGroups().map { entities ->
        entities.map { it.toDomain() }
    }

    val noGoAreas: Flow<List<NoGoGroup>> = noGoDao.getAllNoGoGroups().map { entities ->
        entities.map { it.toDomain() }
    }

    suspend fun addGoToGroup(group: GoToGroup) {
        goToDao.insertGroup(GoToGroupEntity.fromDomain(group))
    }

    suspend fun updateGoToGroup(group: GoToGroup) {
        goToDao.updateGroup(GoToGroupEntity.fromDomain(group))
    }

    suspend fun deleteGoToGroup(groupId: String) {
        goToDao.deleteGroupById(groupId)
    }

    suspend fun toggleGoToGroup(groupId: String, isEnabled: Boolean) {
        goToDao.toggleGroup(groupId, isEnabled)
    }

    suspend fun setAllGoToGroupsEnabled(enabled: Boolean) {
        goToDao.setAllGroupsEnabled(enabled)
    }

    suspend fun addNoGoGroup(group: NoGoGroup) {
        noGoDao.insertNoGoGroup(NoGoGroupEntity.fromDomain(group))
    }

    suspend fun addNoGoArea(area: NoGoGroup) {
        addNoGoGroup(area)
    }

    suspend fun updateNoGoGroup(group: NoGoGroup) {
        noGoDao.updateNoGoGroup(NoGoGroupEntity.fromDomain(group))
    }

    suspend fun updateNoGoArea(area: NoGoGroup) {
        updateNoGoGroup(area)
    }

    suspend fun deleteNoGoGroup(groupId: String) {
        noGoDao.deleteNoGoGroupById(groupId)
    }

    suspend fun deleteNoGoArea(areaId: String) {
        deleteNoGoGroup(areaId)
    }

    suspend fun toggleNoGoGroup(groupId: String, isEnabled: Boolean) {
        noGoDao.toggleNoGoGroup(groupId, isEnabled)
    }

    suspend fun setAllNoGoGroupsEnabled(enabled: Boolean) {
        noGoDao.setAllNoGoGroupsEnabled(enabled)
    }

    suspend fun toggleNoGoArea(areaId: String, isEnabled: Boolean) {
        toggleNoGoGroup(areaId, isEnabled)
    }

    suspend fun replaceAllAreas(
        goToGroups: List<GoToGroup>,
        noGoGroups: List<NoGoGroup>
    ) {
        goToDao.deleteAllGroups()
        noGoDao.deleteAllNoGoGroups()

        if (goToGroups.isNotEmpty()) {
            goToDao.insertGroups(goToGroups.map { GoToGroupEntity.fromDomain(it) })
        }
        if (noGoGroups.isNotEmpty()) {
            noGoDao.insertNoGoGroups(noGoGroups.map { NoGoGroupEntity.fromDomain(it) })
        }
    }
}
