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

    // Local emulator support remains available only when explicitly selected.
    const val DEV_BASE_URL = "http://10.0.2.2:3000/api/v1/"
    const val PROD_BASE_URL = "https://ride-boss-backend.onrender.com/api/v1/"
    private const val PROD_HOST = "ride-boss-backend.onrender.com"
    private const val UNCONFIGURED_STAGING_HOST = "staging-not-configured.invalid"

    private var customBaseUrl: String? = null

    fun getBaseUrl(): String {
        val selected = customBaseUrl ?: BuildConfig.API_BASE_URL
        return validateSelectedBaseUrl(selected)
    }

    fun setBaseUrl(url: String) {
        val sanitized = if (url.endsWith("/")) url else "$url/"
        validateSelectedBaseUrl(sanitized)
        customBaseUrl = sanitized
        // Reset retrofit instance on URL change
        retrofitInstance = null
        apiServiceInstance = null
    }

    private fun validateSelectedBaseUrl(url: String): String {
        if (BuildConfig.IS_STAGING) {
            require(url.startsWith("https://")) {
                "Ride Boss Staging requires an explicit HTTPS backend URL."
            }
            require(!url.contains(PROD_HOST, ignoreCase = true)) {
                "Ride Boss Staging must never target the production backend."
            }
            // This sentinel is deliberately non-routable. It lets staging source
            // compile before a backend exists while preventing production fallback.
            if (url.contains(UNCONFIGURED_STAGING_HOST, ignoreCase = true)) {
                return url
            }
        }
        return url
    }

    val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    private var retrofitInstance: Retrofit? = null
    private var apiServiceInstance: RideBossApi? = null

    fun getApiService(sessionManager: SessionManager): RideBossApi {
        if (apiServiceInstance == null) {
            val retrofit = getRetrofit(sessionManager)
            apiServiceInstance = retrofit.create(RideBossApi::class.java)
        }
        return apiServiceInstance!!
    }

    private fun getRetrofit(sessionManager: SessionManager): Retrofit {
        if (retrofitInstance == null) {
            val loggingInterceptor = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BODY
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
                                .connectTimeout(10, TimeUnit.SECONDS)
                                .readTimeout(10, TimeUnit.SECONDS)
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
                                sessionManager.clearSession()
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
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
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
