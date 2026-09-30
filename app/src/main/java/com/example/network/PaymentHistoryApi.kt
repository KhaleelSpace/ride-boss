package com.example.network

import com.example.network.model.ApiResponse
import com.example.network.model.PaymentHistoryItemDto
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header

/**
 * Isolated payment-history API surface.
 *
 * Kept separate from RideBossApi so existing test/customer mock implementations
 * are not forced to add this read-only synchronization endpoint.
 */
interface PaymentHistoryApi {
    @GET("payments/history")
    suspend fun getPaymentHistory(
        @Header("Authorization") bearerToken: String
    ): Response<ApiResponse<List<PaymentHistoryItemDto>>>
}
