package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.VehicleType
import com.example.network.RideBossApi
import com.example.network.SessionManager
import com.example.network.model.ApiErrorDto
import com.example.network.model.ApiResponse
import com.example.network.model.UserProfileDto
import com.example.repository.AuthRepository
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AuthRepositoryProfileSaveTest {

    private lateinit var sessionManager: SessionManager

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("ride_boss_session_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        sessionManager = SessionManager(context)
        // Keep an authenticated session token without seeding a cached user profile.
        // These tests cover first-time registration and verify failed saves do not create a profile.
        sessionManager.saveTokens(
            accessToken = "profile-save-test-token",
            refreshToken = "refresh"
        )
    }

    @Test
    fun `successful backend response returns confirmed registration profile`() = runBlocking {
        val api = fakeApi { _, _ ->
            Response.success(
                ApiResponse(
                    success = true,
                    data = UserProfileDto(
                        id = "profile-save-test-user",
                        name = "Test Driver",
                        email = "profile-save-test@example.com",
                        mobileNumber = "6302816008",
                        vehicleType = "BIKE",
                        state = "Telangana",
                        accountStatus = "ACTIVE"
                    )
                )
            )
        }
        val repository = AuthRepository(sessionManager, api)

        val result = repository.updateDriverProfile(
            name = "Test Driver",
            mobileNumber = "6302816008",
            vehicleType = VehicleType.BIKE,
            state = "Telangana",
            requireRemoteSave = true
        )

        assertTrue(result.isSuccess)
        assertEquals("Test Driver", result.getOrThrow().displayName)
        assertEquals("6302816008", result.getOrThrow().mobileNumber)
        assertEquals(VehicleType.BIKE, result.getOrThrow().vehicleType)
        assertEquals("Telangana", result.getOrThrow().state)
    }

    @Test
    fun `backend validation rejection returns server message and does not cache profile`() = runBlocking {
        val api = fakeApi { _, _ ->
            Response.error<ApiResponse<UserProfileDto>>(
                409,
                """{"success":false,"error":{"code":"MOBILE_IN_USE","message":"Mobile number already registered"}}"""
                    .toResponseBody("application/json".toMediaType())
            )
        }
        val repository = AuthRepository(sessionManager, api)

        val result = repository.updateDriverProfile(
            name = "Test Driver",
            mobileNumber = "6302816008",
            vehicleType = VehicleType.BIKE,
            state = "Telangana",
            requireRemoteSave = true
        )

        assertTrue(result.isFailure)
        assertEquals("Mobile number already registered", result.exceptionOrNull()?.message)
        assertEquals(null, repository.currentUserValue)
    }

    @Test
    fun `backend rejection in successful HTTP response fails registration with server message`() = runBlocking {
        val api = fakeApi { _, _ ->
            Response.success(
                ApiResponse<UserProfileDto>(
                    success = false,
                    error = ApiErrorDto(
                        code = "PROFILE_INVALID",
                        message = "Operating state is not supported"
                    )
                )
            )
        }
        val repository = AuthRepository(sessionManager, api)

        val result = repository.updateDriverProfile(
            name = "Test Driver",
            mobileNumber = "6302816008",
            vehicleType = VehicleType.BIKE,
            state = "Telangana",
            requireRemoteSave = true
        )

        assertTrue(result.isFailure)
        assertEquals("Operating state is not supported", result.exceptionOrNull()?.message)
        assertEquals(null, repository.currentUserValue)
    }

    @Test
    fun `network exception fails registration instead of local success`() = runBlocking {
        val api = fakeApi { _, _ -> throw java.io.IOException("network unavailable") }
        val repository = AuthRepository(sessionManager, api)

        val result = repository.updateDriverProfile(
            name = "Test Driver",
            mobileNumber = "6302816008",
            vehicleType = VehicleType.BIKE,
            state = "Telangana",
            requireRemoteSave = true
        )

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("internet connection"))
        assertEquals(null, repository.currentUserValue)
    }

    @Test
    fun `missing access token fails without calling backend`() = runBlocking {
        sessionManager.clearSession()
        var apiCalled = false
        val api = fakeApi { _, _ ->
            apiCalled = true
            Response.success(ApiResponse<UserProfileDto>(success = false))
        }
        val repository = AuthRepository(sessionManager, api)

        val result = repository.updateDriverProfile(
            name = "Test Driver",
            mobileNumber = "6302816008",
            vehicleType = VehicleType.BIKE,
            state = "Telangana",
            requireRemoteSave = true
        )

        assertTrue(result.isFailure)
        assertFalse(apiCalled)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("session expired"))
        assertEquals(null, repository.currentUserValue)
    }

    @Test
    fun `ordinary profile edit retains local fallback when backend is unavailable`() = runBlocking {
        val api = fakeApi { _, _ -> throw java.io.IOException("network unavailable") }
        val repository = AuthRepository(sessionManager, api)

        val result = repository.updateDriverProfile(
            name = "Updated Driver",
            mobileNumber = "6302816008",
            vehicleType = VehicleType.CAR,
            state = "Telangana"
        )

        assertTrue(result.isSuccess)
        assertEquals("Updated Driver", result.getOrThrow().displayName)
        assertEquals(VehicleType.CAR, result.getOrThrow().vehicleType)
        assertEquals(result.getOrNull(), repository.currentUserValue)
    }

    @Test
    fun `ordinary profile edit retains local fallback after network timeout`() = runBlocking {
        val api = fakeApi { _, _ -> throw java.net.SocketTimeoutException("read timed out") }
        val repository = AuthRepository(sessionManager, api)

        val result = repository.updateDriverProfile(
            name = "Updated Driver",
            mobileNumber = "6302816008",
            vehicleType = VehicleType.CAR,
            state = "Telangana"
        )

        assertTrue(result.isSuccess)
        assertEquals("Updated Driver", result.getOrThrow().displayName)
        assertEquals(VehicleType.CAR, result.getOrThrow().vehicleType)
        assertEquals(result.getOrNull(), repository.currentUserValue)
    }

    @Test
    fun `registration network timeout fails without local fallback`() = runBlocking {
        val api = fakeApi { _, _ -> throw java.net.SocketTimeoutException("read timed out") }
        val repository = AuthRepository(sessionManager, api)

        val result = repository.updateDriverProfile(
            name = "Test Driver",
            mobileNumber = "6302816008",
            vehicleType = VehicleType.BIKE,
            state = "Telangana",
            requireRemoteSave = true
        )

        assertTrue(result.isFailure)
        assertEquals(null, repository.currentUserValue)
    }

    @Suppress("UNCHECKED_CAST")
    private fun fakeApi(
        update: (String, com.example.network.model.UpdateProfileRequest) -> Response<ApiResponse<UserProfileDto>>
    ): RideBossApi {
        return Proxy.newProxyInstance(
            RideBossApi::class.java.classLoader,
            arrayOf(RideBossApi::class.java)
        ) { _, method, args ->
            when (method.name) {
                "updateProfile" -> update(
                    args?.get(0) as String,
                    args[1] as com.example.network.model.UpdateProfileRequest
                )
                "toString" -> "FakeRideBossApi"
                "hashCode" -> System.identityHashCode(this)
                "equals" -> false
                else -> throw UnsupportedOperationException("Unexpected API call: ${method.name}")
            }
        } as RideBossApi
    }
}
