package com.example.repository

import android.content.Context
import android.util.Log
import com.example.database.RideHistoryEntity
import com.example.network.NetworkClient
import com.example.network.SessionManager
import com.example.network.model.CustomerRideHistoryDto
import com.example.network.model.CustomerRideHistoryRequestDto

/**
 * Best-effort background uploader for one real customer ride record.
 *
 * Strict separation:
 * - SUPER_ADMIN local history is never uploaded as customer history.
 * - Admin Customer Session history is never uploaded.
 * - Only a normal customer session may upload.
 */
object CustomerHistorySyncUploader {
    suspend fun upload(context: Context, record: RideHistoryEntity) {
        if (record.id.startsWith("RH_MOCK-", ignoreCase = true)) return

        try {
            val sessionManager = SessionManager(context.applicationContext)
            if (!sessionManager.isLoggedIn()) return

            val profile = sessionManager.getCachedUserProfile() ?: return
            val isAdmin = !profile.adminRole.isNullOrBlank()
            val isAdminCustomerSession =
                profile.isAdminTestDevice && sessionManager.hasAdminTestRootSession()

            if (isAdmin || isAdminCustomerSession) return

            val token = sessionManager.getAccessToken() ?: return
            val api = NetworkClient.getCustomerSyncApi(sessionManager)
            val response = api.putHistory(
                "Bearer $token",
                CustomerRideHistoryRequestDto(
                    entries = listOf(
                        CustomerRideHistoryDto(
                            clientRideId = record.id,
                            platform = record.platform,
                            dateString = record.dateString,
                            timeString = record.timeString,
                            fare = record.fare,
                            pickupDistance = record.pickupDistance,
                            pickupArea = record.pickupArea,
                            dropDistance = record.dropDistance,
                            dropArea = record.dropArea,
                            decision = record.decision,
                            decisionReason = record.decisionReason,
                            processingTimeMs = record.processingTimeMs,
                            timestampEpochMs = record.timestamp,
                            screenshotUrl = null
                        )
                    )
                )
            )

            if (!response.isSuccessful || response.body()?.success != true) {
                Log.w("CustomerDataSync", "Ride history sync deferred: HTTP ${response.code()}")
            }
        } catch (e: Exception) {
            // Ride processing/history must never fail because the network is unavailable.
            Log.w("CustomerDataSync", "Ride history sync deferred", e)
        }
    }
}
