package com.example.network

import android.content.Context
import com.example.BuildConfig
import com.example.network.model.RefreshTokenRequest
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

object NetworkClient {

    // Default base URL for Android Emulator -> localhost:3000
    const val DEV_BASE_URL = "http://10.0.2.2:3000/api/v1/"
    const val PROD_BASE_URL = "https://ride-boss-backend.onrender.com/api/v1/"

    private var customBaseUrl: String? = null

    fun getBaseUrl(): String {
        return customBaseUrl ?: PROD_BASE_URL
    }

    fun setBaseUrl(url: String) {
        val sanitized = if (url.endsWith("/")) url else "$url/"
        customBaseUrl = sanitized
        // Reset retrofit instance on URL change
        retrofitInstance = null
        apiServiceInstance = null
        userDataApiServiceInstance = null
    }

    val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    private var retrofitInstance: Retrofit? = null
    private var apiServiceInstance: RideBossApi? = null
    private var userDataApiServiceInstance: UserDataApi? = null

    fun getApiService(sessionManager: SessionManager): RideBossApi {
        if (apiServiceInstance == null) {
            val retrofit = getRetrofit(sessionManager)
            apiServiceInstance = retrofit.create(RideBossApi::class.java)
        }
        return apiServiceInstance!!
    }

    fun getUserDataApi(sessionManager: SessionManager): UserDataApi {
        if (userDataApiServiceInstance == null) {
            val retrofit = getRetrofit(sessionManager)
            userDataApiServiceInstance = retrofit.create(UserDataApi::class.java)
        }
        return userDataApiServiceInstance!!
    }

    private fun getRetrofit(sessionManager: SessionManager): Retrofit {
        if (retrofitInstance == null) {
            val loggingInterceptor = HttpLoggingInterceptor().apply {
                // Never log request/response bodies or auth/session headers.
                // Debug builds keep only basic method/URL/status diagnostics;
                // Release builds emit no OkHttp traffic logs.
                redactHeader("Authorization")
                redactHeader("Cookie")
                redactHeader("Set-Cookie")
                level = if (BuildConfig.DEBUG) {
                    HttpLoggingInterceptor.Level.BASIC
                } else {
                    HttpLoggingInterceptor.Level.NONE
                }
            }

            val authInterceptor = Interceptor { chain ->
                val originalRequest = chain.request()
                val token = sessionManager.getAccessToken()

                val requestBuilder = originalRequest.newBuilder()
                if (!token.isNullOrBlank() && originalRequest.header("Authorization") == null) {
                    requestBuilder.header("Authorization", "Bearer $token")
                }

                chain.proceed(requestBuilder.build())
            }

            val tokenAuthenticator = object : Authenticator {
                override fun authenticate(route: Route?, response: Response): Request? {
                    // Prevent infinite refresh loop
                    if (responseCount(response) >= 2) return null

                    val refreshToken = sessionManager.getRefreshToken() ?: return null

                    synchronized(this) {
                        val currentToken = sessionManager.getAccessToken()
                        val headerToken = response.request.header("Authorization")?.removePrefix("Bearer ")

                        // If another thread already refreshed the token, retry with current token
                        if (currentToken != null && currentToken != headerToken) {
                            return response.request.newBuilder()
                                .header("Authorization", "Bearer $currentToken")
                                .build()
                        }

                        // Call refresh synchronously
                        return try {
                            val refreshClient = OkHttpClient.Builder()
                                .connectTimeout(20, TimeUnit.SECONDS)
                                .readTimeout(60, TimeUnit.SECONDS)
                                .build()

                            val refreshRetrofit = Retrofit.Builder()
                                .baseUrl(getBaseUrl())
                                .client(refreshClient)
                                .addConverterFactory(MoshiConverterFactory.create(moshi))
                                .build()

                            val refreshApi = refreshRetrofit.create(RideBossApi::class.java)
                            val refreshResponse = runBlocking {
                                refreshApi.refreshToken(RefreshTokenRequest(refreshToken))
                            }

                            if (refreshResponse.isSuccessful && refreshResponse.body()?.success == true) {
                                val newTokens = refreshResponse.body()!!.data!!
                                sessionManager.saveTokens(newTokens.accessToken, newTokens.refreshToken)

                                response.request.newBuilder()
                                    .header("Authorization", "Bearer ${newTokens.accessToken}")
                                    .build()
                            } else {
                                // A device switch is an authoritative revocation. Clear all
                                // cached profile/session state and notify the app so it can stop
                                // Ride Boss and display the re-login message.
                                val refreshError = refreshResponse.errorBody()?.string().orEmpty()
                                if (refreshError.contains("SESSION_REPLACED")) {
                                    sessionManager.handleSessionReplaced(
                                        "Your Ride Boss account was signed in on another device. You have been logged out. Please sign in again.",
                                        expectedSessionId = refreshToken.substringBefore('.')
                                    )
                                } else if (refreshResponse.code() == 401 || refreshResponse.code() == 403) {
                                    sessionManager.clearSession()
                                }
                                null
                            }
                        } catch (e: Exception) {
                            null
                        }
                    }
                }

                private fun responseCount(response: Response): Int {
                    var count = 1
                    var prior = response.priorResponse
                    while (prior != null) {
                        count++
                        prior = prior.priorResponse
                    }
                    return count
                }
            }

            val okHttpClient = OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .addInterceptor(authInterceptor)
                .addInterceptor(loggingInterceptor)
                .authenticator(tokenAuthenticator)
                .build()

            retrofitInstance = Retrofit.Builder()
                .baseUrl(getBaseUrl())
                .client(okHttpClient)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
        }
        return retrofitInstance!!
    }
}
