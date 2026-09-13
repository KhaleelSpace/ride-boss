package com.example.network

import com.example.network.model.*
import retrofit2.Response
import retrofit2.http.*

interface RideBossApi {
    @GET("app-config") suspend fun getAppConfig(): Response<ApiResponse<AppConfigDto>>
    @GET("plans") suspend fun getMembershipPlans(): Response<ApiResponse<List<PlanDto>>>
    @GET("announcements") suspend fun getAnnouncements(): Response<ApiResponse<List<AnnouncementDto>>>
    @POST("auth/google") suspend fun authenticateWithGoogle(@Body request: GoogleLoginRequest): Response<ApiResponse<AuthResponseDto>>
    @POST("auth/refresh") suspend fun refreshToken(@Body request: RefreshTokenRequest): Response<ApiResponse<RefreshResponseDto>>
    @POST("auth/logout") suspend fun logout(@Header("Authorization") bearerToken: String): Response<ApiResponse<Unit>>
    @GET("membership/me") suspend fun getLiveMembership(@Header("Authorization") bearerToken: String): Response<ApiResponse<LiveMembershipDto>>
    @GET("membership") suspend fun getMembership(@Header("Authorization") bearerToken: String): Response<ApiResponse<LiveMembershipDto>>
    @GET("me") suspend fun getUserProfile(@Header("Authorization") bearerToken: String): Response<ApiResponse<UserProfileDto>>
    @PATCH("me") suspend fun updateProfile(@Header("Authorization") bearerToken: String, @Body request: UpdateProfileRequest): Response<ApiResponse<UserProfileDto>>
    @POST("payments/create-order") suspend fun createPaymentOrder(@Header("Authorization") bearerToken: String, @Body request: CreateOrderRequest): Response<ApiResponse<CreateOrderResponseDto>>
    @POST("payments/{orderId}/submit-utr") suspend fun submitUtr(@Header("Authorization") bearerToken: String, @Path("orderId") orderId: String, @Body request: SubmitUtrRequestDto): Response<ApiResponse<PaymentStatusDto>>
    @GET("payments/{orderId}/status") suspend fun getPaymentStatus(@Header("Authorization") bearerToken: String, @Path("orderId") orderId: String): Response<ApiResponse<PaymentStatusDto>>
    @GET("payments/history") suspend fun getPaymentHistory(@Header("Authorization") bearerToken: String): Response<ApiResponse<List<PaymentHistoryDto>>>
}
