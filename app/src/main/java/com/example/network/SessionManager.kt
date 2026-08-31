package com.example.network

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.util.UUID

class SessionManager(context: Context) {

    private val appContext: Context = context.applicationContext

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("ride_boss_session_prefs", Context.MODE_PRIVATE)

    private val _accessTokenFlow = MutableStateFlow<String?>(getAccessToken())
    val accessTokenFlow: StateFlow<String?> = _accessTokenFlow.asStateFlow()

    private val _refreshTokenFlow = MutableStateFlow<String?>(getRefreshToken())
    val refreshTokenFlow: StateFlow<String?> = _refreshTokenFlow.asStateFlow()

    companion object {
        private const val KEY_ACCESS_TOKEN = "key_access_token"
        private const val KEY_REFRESH_TOKEN = "key_refresh_token"
        private const val KEY_INSTALLATION_UUID = "key_installation_uuid"
        private const val KEY_USER_EMAIL = "key_user_email"
        private const val KEY_USER_ID = "key_user_id"
    }

    /**
     * Unique installation identifier.
     * Note: This is an installation UUID, not permanent hardware binding.
     * It is created per app installation and sent alongside deviceFingerprint.
     */
    fun getInstallationUuid(): String {
        var uuid = prefs.getString(KEY_INSTALLATION_UUID, null)
        if (uuid.isNullOrBlank()) {
            uuid = UUID.randomUUID().toString()
            prefs.edit().putString(KEY_INSTALLATION_UUID, uuid).apply()
        }
        return uuid
    }

    /**
     * Stable, privacy-safe hashed device fingerprint tied to Android Settings.Secure.ANDROID_ID
     * and Ride Boss app identity/signing context.
     *
     * Privacy & Security Guarantees:
     * - Does NOT use IMEI, serial number, phone number, MAC address, or restricted hardware IDs.
     * - Stable across uninstall/reinstall on the same physical Android profile/signing context.
     * - Hashed with SHA-256 to ensure no raw identifier leakage.
     */
    fun getDeviceFingerprint(): String {
        return try {
            val androidId = Settings.Secure.getString(
                appContext.contentResolver,
                Settings.Secure.ANDROID_ID
            ) ?: ""
            val rawIdentity = "rideboss:${appContext.packageName}:$androidId"
            val digest = MessageDigest.getInstance("SHA-256")
            val hashBytes = digest.digest(rawIdentity.toByteArray(Charsets.UTF_8))
            hashBytes.joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            // Fallback safe deterministic hash for edge-cases / testing environments
            val fallbackRaw = "rideboss:${appContext.packageName}:fallback"
            val digest = MessageDigest.getInstance("SHA-256")
            val hashBytes = digest.digest(fallbackRaw.toByteArray(Charsets.UTF_8))
            hashBytes.joinToString("") { "%02x".format(it) }
        }
    }

    fun getAccessToken(): String? {
        return prefs.getString(KEY_ACCESS_TOKEN, null)
    }

    fun getRefreshToken(): String? {
        return prefs.getString(KEY_REFRESH_TOKEN, null)
    }

    fun getUserId(): String? {
        return prefs.getString(KEY_USER_ID, null)
    }

    fun getUserEmail(): String? {
        return prefs.getString(KEY_USER_EMAIL, null)
    }

    fun saveTokens(accessToken: String, refreshToken: String, userId: String? = null, email: String? = null) {
        val editor = prefs.edit()
            .putString(KEY_ACCESS_TOKEN, accessToken)
            .putString(KEY_REFRESH_TOKEN, refreshToken)
        if (userId != null) editor.putString(KEY_USER_ID, userId)
        if (email != null) editor.putString(KEY_USER_EMAIL, email)
        editor.apply()

        _accessTokenFlow.value = accessToken
        _refreshTokenFlow.value = refreshToken
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_USER_ID)
            .remove(KEY_USER_EMAIL)
            .apply()

        _accessTokenFlow.value = null
        _refreshTokenFlow.value = null
    }

    fun isLoggedIn(): Boolean {
        return !getAccessToken().isNullOrBlank()
    }
}
