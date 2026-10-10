package com.example.network

import com.example.network.model.AnnouncementDto
import com.example.network.model.ApiResponse
import com.example.network.model.AppConfigDto
import com.example.network.model.DeviceAppVersionRequest
import com.example.network.model.DeviceAppVersionResponse
import com.example.network.model.AuthResponseDto
import com.example.network.model.CreateOrderRequest
import com.example.network.model.CreateOrderResponseDto
import com.example.network.model.GoogleLoginRequest
import com.example.network.model.FreeTrialStatusDto
import com.example.network.model.PaymentStatusDto
import com.example.network.model.PlanDto
import com.example.network.model.RefreshTokenRequest
import com.example.network.model.RefreshResponseDto
import com.example.network.model.SubmitUtrRequestDto
import com.example.network.model.UserProfileDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

interface RideBossApi {

    // --- 1. App Configuration & Remote Announcements ---
    @GET("app-config")
    suspend fun getAppConfig(): Response<ApiResponse<AppConfigDto>>

    @GET("plans")
    suspend fun getMembershipPlans(): Response<ApiResponse<List<PlanDto>>>

    @GET("announcements")
    suspend fun getAnnouncements(): Response<ApiResponse<List<AnnouncementDto>>>

    @POST("device/app-version")
    suspend fun reportDeviceAppVersion(
        @Header("Authorization") bearerToken: String,
        @Body report: DeviceAppVersionRequest
    ): Response<ApiResponse<DeviceAppVersionResponse>>

    // --- 2. Authentication & Sessions ---
    @POST("auth/google")
    suspend fun authenticateWithGoogle(
        @Body request: GoogleLoginRequest
    ): Response<ApiResponse<AuthResponseDto>>

    @POST("auth/refresh")
    suspend fun refreshToken(
        @Body request: RefreshTokenRequest
    ): Response<ApiResponse<RefreshResponseDto>>

    @POST("auth/logout")
    suspend fun logout(
        @Header("Authorization") bearerToken: String
    ): Response<ApiResponse<Unit>>

    // --- 3. Profile & Entitlements ---
    @GET("membership/me")
    suspend fun getLiveMembership(
        @Header("Authorization") bearerToken: String
    ): Response<ApiResponse<com.example.network.model.LiveMembershipDto>>

    @GET("membership")
    suspend fun getMembership(
        @Header("Authorization") bearerToken: String
    ): Response<ApiResponse<com.example.network.model.LiveMembershipDto>>

    @GET("free-trial/status")
    suspend fun getFreeTrialStatus(
        @Header("Authorization") bearerToken: String
    ): Response<ApiResponse<FreeTrialStatusDto>>

    @POST("free-trial/start")
    suspend fun startFreeTrial(
        @Header("Authorization") bearerToken: String
    ): Response<ApiResponse<FreeTrialStatusDto>>

    @GET("me")
    suspend fun getUserProfile(
        @Header("Authorization") bearerToken: String
    ): Response<ApiResponse<UserProfileDto>>

    @retrofit2.http.PATCH("me")
    suspend fun updateProfile(
        @Header("Authorization") bearerToken: String,
        @Body request: com.example.network.model.UpdateProfileRequest
    ): Response<ApiResponse<UserProfileDto>>

    // --- 4. Payment Flow (Direct UPI / PhonePe) ---
    @POST("payments/create-order")
    suspend fun createPaymentOrder(
        @Header("Authorization") bearerToken: String,
        @Body request: CreateOrderRequest
    ): Response<ApiResponse<CreateOrderResponseDto>>

    @POST("payments/{orderId}/submit-utr")
    suspend fun submitUtr(
        @Header("Authorization") bearerToken: String,
        @Path("orderId") orderId: String,
        @Body request: SubmitUtrRequestDto
    ): Response<ApiResponse<PaymentStatusDto>>

    @GET("payments/{orderId}/status")
    suspend fun getPaymentStatus(
        @Header("Authorization") bearerToken: String,
        @Path("orderId") orderId: String
    ): Response<ApiResponse<PaymentStatusDto>>
}
