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

        private const val KEY_CACHED_USER_ID = "cached_user_id"
        private const val KEY_CACHED_DISPLAY_NAME = "cached_display_name"
        private const val KEY_CACHED_EMAIL = "cached_email"
        private const val KEY_CACHED_PHOTO_URL = "cached_photo_url"
        private const val KEY_CACHED_MOBILE = "cached_mobile"
        private const val KEY_CACHED_VEHICLE_TYPE = "cached_vehicle_type"
        private const val KEY_CACHED_STATE = "cached_state"
        private const val KEY_CACHED_ADMIN_ROLE = "cached_admin_role"
        private const val KEY_CACHED_ACCOUNT_STATUS = "cached_account_status"
        private const val KEY_CACHED_MEMBERSHIP_STATUS = "cached_membership_status"
        private const val KEY_CACHED_IS_LIFETIME = "cached_is_lifetime"
        private const val KEY_CACHED_PLAN_ID = "cached_plan_id"
        private const val KEY_CACHED_PLAN_NAME = "cached_plan_name"
        private const val KEY_CACHED_ACTIVATION_DATE = "cached_activation_date"
        private const val KEY_CACHED_EXPIRY_DATE = "cached_expiry_date"
        private const val KEY_CACHED_MEMBERSHIP_SOURCE = "cached_membership_source"
        private const val KEY_CACHED_TRIAL_CLAIMED = "cached_trial_claimed"
        private const val KEY_CACHED_TRIAL_STARTED_AT = "cached_trial_started_at"
        private const val KEY_CACHED_TRIAL_EXPIRES_AT = "cached_trial_expires_at"
        private const val KEY_CACHED_DEVICE_ID = "cached_device_id"
        private const val KEY_CACHED_DEVICE_AUTHORIZED = "cached_device_authorized"
        private const val KEY_CACHED_ADMIN_TEST_DEVICE = "cached_admin_test_device"
        private const val KEY_FORCE_GOOGLE_ACCOUNT_CHOOSER = "force_google_account_chooser"
        private const val KEY_ADMIN_ROOT_ACCESS_TOKEN = "admin_root_access_token"
        private const val KEY_ADMIN_ROOT_REFRESH_TOKEN = "admin_root_refresh_token"
        private const val KEY_ADMIN_ROOT_USER_ID = "admin_root_user_id"
        private const val KEY_ADMIN_ROOT_EMAIL = "admin_root_email"
        private const val KEY_CUSTOMER_SYNC_EPOCH_PREFIX = "customer_sync_epoch_"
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

    @Synchronized
    fun saveTokens(accessToken: String, refreshToken: String, userId: String? = null, email: String? = null) {
        val editor = prefs.edit()
            .putString(KEY_ACCESS_TOKEN, accessToken)
            .putString(KEY_REFRESH_TOKEN, refreshToken)
        if (userId != null) editor.putString(KEY_USER_ID, userId)
        if (email != null) editor.putString(KEY_USER_EMAIL, email)

        // Refresh tokens rotate. Persist synchronously before another request can read the
        // previous token and accidentally trigger refresh-token reuse protection.
        editor.commit()

        _accessTokenFlow.value = accessToken
        _refreshTokenFlow.value = refreshToken
    }

    fun saveCachedUserProfile(user: com.example.model.UserProfile) {
        prefs.edit()
            .putString(KEY_CACHED_USER_ID, user.userId)
            .putString(KEY_CACHED_DISPLAY_NAME, user.displayName)
            .putString(KEY_CACHED_EMAIL, user.email)
            .putString(KEY_CACHED_PHOTO_URL, user.photoUrl)
            .putString(KEY_CACHED_MOBILE, user.mobileNumber)
            .putString(KEY_CACHED_VEHICLE_TYPE, user.vehicleType.name)
            .putString(KEY_CACHED_STATE, user.state)
            .putString(KEY_CACHED_ADMIN_ROLE, user.adminRole)
            .putString(KEY_CACHED_ACCOUNT_STATUS, user.accountStatus.name)
            .putString(KEY_CACHED_MEMBERSHIP_STATUS, user.membershipStatus.name)
            .putBoolean(KEY_CACHED_IS_LIFETIME, user.isLifetimeFree)
            .putString(KEY_CACHED_PLAN_ID, user.currentPlanId)
            .putString(KEY_CACHED_PLAN_NAME, user.currentPlanName)
            .putLong(KEY_CACHED_ACTIVATION_DATE, user.activationDate ?: 0L)
            .putLong(KEY_CACHED_EXPIRY_DATE, user.expiryDate ?: 0L)
            .putString(KEY_CACHED_MEMBERSHIP_SOURCE, user.membershipSource)
            .putBoolean(KEY_CACHED_TRIAL_CLAIMED, user.trialClaimed)
            .putLong(KEY_CACHED_TRIAL_STARTED_AT, user.trialStartedAt ?: 0L)
            .putLong(KEY_CACHED_TRIAL_EXPIRES_AT, user.trialExpiresAt ?: 0L)
            .putString(KEY_CACHED_DEVICE_ID, user.deviceId)
            .putBoolean(KEY_CACHED_DEVICE_AUTHORIZED, user.isDeviceAuthorized)
            .putBoolean(KEY_CACHED_ADMIN_TEST_DEVICE, user.isAdminTestDevice)
            .apply()
    }

    fun getCachedUserProfile(): com.example.model.UserProfile? {
        val userId = prefs.getString(KEY_CACHED_USER_ID, null) ?: getUserId() ?: return null
        val email = prefs.getString(KEY_CACHED_EMAIL, null) ?: getUserEmail() ?: return null
        val displayName = prefs.getString(KEY_CACHED_DISPLAY_NAME, null) ?: email.substringBefore("@")
        val photoUrl = prefs.getString(KEY_CACHED_PHOTO_URL, null)
        val mobile = prefs.getString(KEY_CACHED_MOBILE, null)
        val vehicleTypeName = prefs.getString(KEY_CACHED_VEHICLE_TYPE, com.example.model.VehicleType.AUTO_RICKSHAW.name)
        val vehicleType = try {
            com.example.model.VehicleType.valueOf(vehicleTypeName ?: "AUTO_RICKSHAW")
        } catch (_: Exception) {
            com.example.model.VehicleType.AUTO_RICKSHAW
        }
        val state = prefs.getString(KEY_CACHED_STATE, null)
        val adminRole = prefs.getString(KEY_CACHED_ADMIN_ROLE, null)
        val accStatusName = prefs.getString(KEY_CACHED_ACCOUNT_STATUS, com.example.model.AccountStatus.ACTIVE.name)
        val accStatus = try {
            com.example.model.AccountStatus.valueOf(accStatusName ?: "ACTIVE")
        } catch (_: Exception) {
            com.example.model.AccountStatus.ACTIVE
        }
        val memStatusName = prefs.getString(KEY_CACHED_MEMBERSHIP_STATUS, com.example.model.MembershipStatus.ACTIVE.name)
        val memStatus = try {
            com.example.model.MembershipStatus.valueOf(memStatusName ?: "ACTIVE")
        } catch (_: Exception) {
            com.example.model.MembershipStatus.ACTIVE
        }
        val isLifetime = prefs.getBoolean(KEY_CACHED_IS_LIFETIME, false)
        val planId = prefs.getString(KEY_CACHED_PLAN_ID, null)
        val planName = prefs.getString(KEY_CACHED_PLAN_NAME, null)
        val actDate = prefs.getLong(KEY_CACHED_ACTIVATION_DATE, 0L).let { if (it > 0L) it else null }
        val expDate = prefs.getLong(KEY_CACHED_EXPIRY_DATE, 0L).let { if (it > 0L) it else null }
        val membershipSource = prefs.getString(KEY_CACHED_MEMBERSHIP_SOURCE, null)
        val trialClaimed = prefs.getBoolean(KEY_CACHED_TRIAL_CLAIMED, false)
        val trialStartedAt = prefs.getLong(KEY_CACHED_TRIAL_STARTED_AT, 0L).let { if (it > 0L) it else null }
        val trialExpiresAt = prefs.getLong(KEY_CACHED_TRIAL_EXPIRES_AT, 0L).let { if (it > 0L) it else null }
        val deviceId = prefs.getString(KEY_CACHED_DEVICE_ID, null) ?: getInstallationUuid()
        val isDeviceAuthorized = prefs.getBoolean(KEY_CACHED_DEVICE_AUTHORIZED, true)
        val isAdminTestDevice = prefs.getBoolean(KEY_CACHED_ADMIN_TEST_DEVICE, false)

        return com.example.model.UserProfile(
            userId = userId,
            displayName = displayName,
            email = email,
            photoUrl = photoUrl,
            mobileNumber = mobile,
            vehicleType = vehicleType,
            state = state,
            adminRole = adminRole,
            accountStatus = accStatus,
            membershipStatus = memStatus,
            isLifetimeFree = isLifetime,
            currentPlanId = planId,
            currentPlanName = planName,
            activationDate = actDate,
            expiryDate = expDate,
            membershipSource = membershipSource,
            trialClaimed = trialClaimed,
            trialStartedAt = trialStartedAt,
            trialExpiresAt = trialExpiresAt,
            // Trusted remaining time / monotonic anchor are deliberately NOT persisted.
            // A cold offline restart must refresh the trial entitlement online.
            trialRemainingSecondsAtSync = null,
            trialElapsedRealtimeAtSync = null,
            deviceId = deviceId,
            isDeviceAuthorized = isDeviceAuthorized,
            isAdminTestDevice = isAdminTestDevice,
            isAuthenticated = true
        )
    }

    /**
     * Preserve the authenticated Super Admin session while this trusted device
     * temporarily enters a customer test session. These values never leave
     * the app-private session storage and are not copied into customer state.
     */
    @Synchronized
    fun saveAdminTestRootSession(): Boolean {
        val access = getAccessToken() ?: return false
        val refresh = getRefreshToken() ?: return false
        val userId = getUserId() ?: return false
        val email = getUserEmail() ?: return false

        return prefs.edit()
            .putString(KEY_ADMIN_ROOT_ACCESS_TOKEN, access)
            .putString(KEY_ADMIN_ROOT_REFRESH_TOKEN, refresh)
            .putString(KEY_ADMIN_ROOT_USER_ID, userId)
            .putString(KEY_ADMIN_ROOT_EMAIL, email)
            .commit()
    }

    fun hasAdminTestRootSession(): Boolean =
        !prefs.getString(KEY_ADMIN_ROOT_ACCESS_TOKEN, null).isNullOrBlank() &&
            !prefs.getString(KEY_ADMIN_ROOT_REFRESH_TOKEN, null).isNullOrBlank()

    @Synchronized
    fun restoreAdminTestRootSession(): Boolean {
        val access = prefs.getString(KEY_ADMIN_ROOT_ACCESS_TOKEN, null) ?: return false
        val refresh = prefs.getString(KEY_ADMIN_ROOT_REFRESH_TOKEN, null) ?: return false
        val userId = prefs.getString(KEY_ADMIN_ROOT_USER_ID, null)
        val email = prefs.getString(KEY_ADMIN_ROOT_EMAIL, null)
        saveTokens(access, refresh, userId, email)
        return true
    }

    fun clearAdminTestRootSession() {
        prefs.edit()
            .remove(KEY_ADMIN_ROOT_ACCESS_TOKEN)
            .remove(KEY_ADMIN_ROOT_REFRESH_TOKEN)
            .remove(KEY_ADMIN_ROOT_USER_ID)
            .remove(KEY_ADMIN_ROOT_EMAIL)
            .apply()
    }

    fun getCustomerSyncEpoch(userId: String): Long =
        prefs.getLong(KEY_CUSTOMER_SYNC_EPOCH_PREFIX + userId, 0L)

    fun saveCustomerSyncEpoch(userId: String, epochMs: Long) {
        prefs.edit().putLong(KEY_CUSTOMER_SYNC_EPOCH_PREFIX + userId, epochMs).apply()
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_USER_ID)
            .remove(KEY_USER_EMAIL)
            .remove(KEY_CACHED_USER_ID)
            .remove(KEY_CACHED_DISPLAY_NAME)
            .remove(KEY_CACHED_EMAIL)
            .remove(KEY_CACHED_PHOTO_URL)
            .remove(KEY_CACHED_MOBILE)
            .remove(KEY_CACHED_VEHICLE_TYPE)
            .remove(KEY_CACHED_STATE)
            .remove(KEY_CACHED_ADMIN_ROLE)
            .remove(KEY_CACHED_ACCOUNT_STATUS)
            .remove(KEY_CACHED_MEMBERSHIP_STATUS)
            .remove(KEY_CACHED_IS_LIFETIME)
            .remove(KEY_CACHED_PLAN_ID)
            .remove(KEY_CACHED_PLAN_NAME)
            .remove(KEY_CACHED_ACTIVATION_DATE)
            .remove(KEY_CACHED_EXPIRY_DATE)
            .remove(KEY_CACHED_MEMBERSHIP_SOURCE)
            .remove(KEY_CACHED_TRIAL_CLAIMED)
            .remove(KEY_CACHED_TRIAL_STARTED_AT)
            .remove(KEY_CACHED_TRIAL_EXPIRES_AT)
            .remove(KEY_CACHED_DEVICE_ID)
            .remove(KEY_CACHED_DEVICE_AUTHORIZED)
            .remove(KEY_CACHED_ADMIN_TEST_DEVICE)
            .apply()

        _accessTokenFlow.value = null
        _refreshTokenFlow.value = null
    }

    fun requestGoogleAccountChooserOnNextSignIn() {
        prefs.edit().putBoolean(KEY_FORCE_GOOGLE_ACCOUNT_CHOOSER, true).apply()
    }

    fun consumeGoogleAccountChooserRequest(): Boolean {
        val requested = prefs.getBoolean(KEY_FORCE_GOOGLE_ACCOUNT_CHOOSER, false)
        if (requested) {
            prefs.edit().remove(KEY_FORCE_GOOGLE_ACCOUNT_CHOOSER).apply()
        }
        return requested
    }

    fun isLoggedIn(): Boolean {
        return !getAccessToken().isNullOrBlank()
    }
}
