package com.example.repository

import com.example.network.RideBossApi
import com.example.network.model.AnnouncementDto
import com.example.network.model.AppConfigDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AppConfigRepository(
    private val apiService: RideBossApi
) {
    private val _appConfig = MutableStateFlow(AppConfigDto())
    val appConfig: Flow<AppConfigDto> = _appConfig.asStateFlow()

    private val _hasLoadedAppConfig = MutableStateFlow(false)
    val hasLoadedAppConfig: StateFlow<Boolean> = _hasLoadedAppConfig.asStateFlow()

    private val _hasCompletedInitialFetch = MutableStateFlow(false)
    val hasCompletedInitialFetch: StateFlow<Boolean> = _hasCompletedInitialFetch.asStateFlow()

    private val _announcements = MutableStateFlow<List<AnnouncementDto>>(emptyList())
    val announcements: Flow<List<AnnouncementDto>> = _announcements.asStateFlow()

    suspend fun fetchAppConfig(): Result<AppConfigDto> {
        return try {
            val response = apiService.getAppConfig()
            if (response.isSuccessful && response.body()?.success == true) {
                val data = response.body()!!.data ?: AppConfigDto()
                _appConfig.value = data
                _hasLoadedAppConfig.value = true
                Result.success(data)
            } else {
                Result.failure(Exception(response.body()?.error?.message ?: "Failed to fetch remote config"))
            }
        } catch (e: Exception) {
            // Graceful fallback to default config
            Result.failure(e)
        } finally {
            _hasCompletedInitialFetch.value = true
        }
    }

    suspend fun fetchAnnouncements(): Result<List<AnnouncementDto>> {
        return try {
            val response = apiService.getAnnouncements()
            if (response.isSuccessful && response.body()?.success == true) {
                val list = response.body()!!.data ?: emptyList()
                _announcements.value = list
                Result.success(list)
            } else {
                Result.failure(Exception(response.body()?.error?.message ?: "Failed to fetch announcements"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun setConfigForTesting(config: AppConfigDto) {
        _appConfig.value = config
    }
}
