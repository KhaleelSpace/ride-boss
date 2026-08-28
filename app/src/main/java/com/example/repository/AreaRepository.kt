package com.example.repository

import com.example.database.GoToDao
import com.example.database.GoToGroupEntity
import com.example.database.NoGoAreaEntity
import com.example.database.NoGoDao
import com.example.model.GoToGroup
import com.example.model.NoGoArea
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class AreaRepository(
    private val goToDao: GoToDao,
    private val noGoDao: NoGoDao
) {
    val goToGroups: Flow<List<GoToGroup>> = goToDao.getAllGroups().map { entities ->
        entities.map { it.toDomain() }
    }

    val noGoAreas: Flow<List<NoGoArea>> = noGoDao.getAllNoGoAreas().map { entities ->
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

    suspend fun addNoGoArea(area: NoGoArea) {
        noGoDao.insertNoGoArea(NoGoAreaEntity.fromDomain(area))
    }

    suspend fun updateNoGoArea(area: NoGoArea) {
        noGoDao.updateNoGoArea(NoGoAreaEntity.fromDomain(area))
    }

    suspend fun deleteNoGoArea(areaId: String) {
        noGoDao.deleteNoGoAreaById(areaId)
    }

    suspend fun toggleNoGoArea(areaId: String, isEnabled: Boolean) {
        noGoDao.toggleNoGoArea(areaId, isEnabled)
    }
}
