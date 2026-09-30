package com.example.network

import com.example.network.model.AdminCustomerLoginRequest
import com.example.network.model.ApiResponse
import com.example.network.model.AuthResponseDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

/**
 * Isolated Super Admin-only API surface.
 *
 * Kept separate from RideBossApi so existing customer/test implementations of the
 * main API are not forced to implement an Admin-only endpoint.
 */
interface AdminCustomerLoginApi {
    @POST("auth/admin-test/customer-login")
    suspend fun loginAsCustomer(
        @Header("Authorization") bearerToken: String,
        @Body request: AdminCustomerLoginRequest
    ): Response<ApiResponse<AuthResponseDto>>
}
