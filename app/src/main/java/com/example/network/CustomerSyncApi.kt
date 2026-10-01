package com.example.network

import com.example.network.model.ApiResponse
import com.example.network.model.CustomerRideHistoryDto
import com.example.network.model.CustomerRideHistoryRequestDto
import com.example.network.model.CustomerRideHistorySyncResultDto
import com.example.network.model.CustomerSyncStateDto
import com.example.network.model.CustomerSyncStateRequestDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PUT
import retrofit2.http.Query

/**
 * Isolated API surface for account-scoped customer Filters, Areas and Ride History.
 *
 * Kept separate from RideBossApi so existing test mocks do not need to implement
 * customer-sync endpoints.
 */
interface CustomerSyncApi {
    @GET("customer-sync/state")
    suspend fun getState(
        @Header("Authorization") bearerToken: String
    ): Response<ApiResponse<CustomerSyncStateDto>>

    @PUT("customer-sync/state")
    suspend fun putState(
        @Header("Authorization") bearerToken: String,
        @Body request: CustomerSyncStateRequestDto
    ): Response<ApiResponse<CustomerSyncStateDto>>

    @GET("customer-sync/history")
    suspend fun getHistory(
        @Header("Authorization") bearerToken: String,
        @Query("limit") limit: Int = 500
    ): Response<ApiResponse<List<CustomerRideHistoryDto>>>

    @PUT("customer-sync/history")
    suspend fun putHistory(
        @Header("Authorization") bearerToken: String,
        @Body request: CustomerRideHistoryRequestDto
    ): Response<ApiResponse<CustomerRideHistorySyncResultDto>>
}
