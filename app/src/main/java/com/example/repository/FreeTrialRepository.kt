package com.example.repository

import com.example.network.RideBossApi
import com.example.network.SessionManager
import com.example.network.model.FreeTrialStatusDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class FreeTrialRepository(
    private val apiService: RideBossApi,
    private val sessionManager: SessionManager
) {
    suspend fun fetchStatus(): Result<FreeTrialStatusDto> = withContext(Dispatchers.IO) {
        try {
            val token = sessionManager.getAccessToken()?.takeIf { it.isNotBlank() }
                ?: return@withContext Result.failure(IllegalStateException("Please sign in to view Free Trial status."))

            val response = apiService.getFreeTrialStatus("Bearer $token")
            val body = response.body()
            val data = body?.data
            if (response.isSuccessful && body?.success == true && data != null) {
                Result.success(data)
            } else {
                Result.failure(
                    IllegalStateException(
                        body?.error?.message ?: "Could not load Free Trial status."
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun startTrial(): Result<FreeTrialStatusDto> = withContext(Dispatchers.IO) {
        try {
            val token = sessionManager.getAccessToken()?.takeIf { it.isNotBlank() }
                ?: return@withContext Result.failure(IllegalStateException("Please sign in before starting the Free Trial."))

            val response = apiService.startFreeTrial("Bearer $token")
            val body = response.body()
            val data = body?.data
            if (response.isSuccessful && body?.success == true && data != null) {
                Result.success(data)
            } else {
                Result.failure(
                    IllegalStateException(
                        body?.error?.message ?: "Free Trial could not be started."
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
