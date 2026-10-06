package com.example.network

import com.example.network.model.ApiResponse
import com.example.network.model.UserDataBackupDto
import com.example.network.model.UserDataBackupRequestDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PUT

interface UserDataApi {
    @GET("user-data")
    suspend fun getUserData(): Response<ApiResponse<UserDataBackupDto>>

    @PUT("user-data")
    suspend fun saveUserData(
        @Body request: UserDataBackupRequestDto
    ): Response<ApiResponse<UserDataBackupDto>>
}
