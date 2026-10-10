package com.example.network

import com.example.network.model.ApiResponse
import com.example.network.model.DeviceAppVersionRequest
import com.example.network.model.DeviceAppVersionResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

/** Isolated telemetry API: existing RideBossApi mocks/contracts stay untouched. */
interface DeviceVersionApi {
    @POST("device/app-version")
    suspend fun reportDeviceAppVersion(
        @Header("Authorization") bearerToken: String,
        @Body report: DeviceAppVersionRequest
    ): Response<ApiResponse<DeviceAppVersionResponse>>
}
