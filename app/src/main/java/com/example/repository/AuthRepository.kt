package com.example.repository

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.model.AccountStatus
import com.example.model.MembershipStatus
import com.example.model.RidePlatform
import com.example.model.UserProfile
import com.example.model.VehicleType
import com.example.network.AdminCustomerLoginApi
import com.example.network.NetworkClient
import com.example.network.RideBossApi
import com.example.network.SessionManager
import com.example.network.model.AdminCustomerLoginRequest
import com.example.network.model.ApiErrorDto
import com.example.network.model.ApiResponse
import com.example.network.model.GoogleLoginRequest
import com.example.network.model.MembershipDto
import com.example.network.model.UserProfileDto
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

sealed interface AuthState {
    data object LoggedOut : AuthState
    data object SigningIn : AuthState
    data class LoggedIn(val user: UserProfile) : AuthState
    data class DeviceUnauthorized(val message: String, val supportHandle: String = "@RideBossSupport") : AuthState
    data class AccountLocked(val message: String) : AuthState
    data class AuthError(val message: String) : AuthState
}

interface AuthService {
    val authState: Flow<AuthState>
    val currentUser: Flow<UserProfile?>

    suspend fun signInWithGoogle(context: Context? = null, devMockToken: String? = null): Result<UserProfile>
    suspend fun refreshProfile(): Result<UserProfile>
    suspend fun signOut()
    suspend fun switchGoogleAccount(context: Context)
    suspend fun loginAsCustomer(identifier: String): Result<UserProfile>
    suspend fun returnToAdminFromCustomerTest(): Result<UserProfile>
}

class AuthRepository(
    private val sessionManager: SessionManager,
    private val apiService: RideBossApi,
    private val adminCustomerLoginApi: AdminCustomerLoginApi? = null
) : AuthService {

    private val _currentUser = MutableStateFlow<UserProfile?>(
        if (sessionManager.isLoggedIn()) sessionManager.getCachedUserProfile() else null
    )
    override val currentUser: Flow<UserProfile?> = _currentUser.asStateFlow()
    val currentUserValue: UserProfile? get() = _currentUser.value

    private val _authState = MutableStateFlow<AuthState>(
        if (sessionManager.isLoggedIn()) {
            val cached = sessionManager.getCachedUserProfile()
            if (cached != null) AuthState.LoggedIn(cached) else AuthState.SigningIn
        } else {
            AuthState.LoggedOut
        }
    )
    override val authState: Flow<AuthState> = _authState.asStateFlow()

    companion object {
        private const val TAG = "RideBossAuth"

        @Volatile
        private var INSTANCE: AuthRepository? = null

        fun getInstance(context: Context): AuthRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: run {
                    val sm = SessionManager(context.applicationContext)
                    val api = NetworkClient.getApiService(sm)
                    val adminApi = NetworkClient.getAdminCustomerLoginApi(sm)
                    AuthRepository(sm, api, adminApi).also { INSTANCE = it }
                }
            }
        }

        fun setInstanceForTesting(repo: AuthRepository?) {
            INSTANCE = repo
        }
    }

    // Web Client ID (Web application Client ID from Google Cloud)
    private val googleWebClientId = "446044668597-0lkoenq0b2c34cl6u3alactchrj5jq37.apps.googleusercontent.com"

    override suspend fun signInWithGoogle(context: Context?, devMockToken: String?): Result<UserProfile> {
        _authState.value = AuthState.SigningIn

        // Credential Manager can launch UI. Keep this work on the caller/Main dispatcher rather
        // than wrapping the whole sign-in flow in Dispatchers.IO.
        val credentialToken = try {
            when {
                !devMockToken.isNullOrBlank() -> {
                    Log.d(TAG, "AUTH_1 Development credential supplied; skipping Credential Manager UI")
                    devMockToken
                }
                context != null -> {
                    Log.d(TAG, "AUTH_1 Starting Google Credential Manager UI flow")
                    requestGoogleIdToken(
                        context,
                        forceFullChooser = sessionManager.consumeGoogleAccountChooserRequest()
                    )
                }
                else -> null
            }
        } catch (e: GetCredentialCancellationException) {
            Log.i(TAG, "AUTH_1 Google sign-in cancelled by user")
            _authState.value = AuthState.LoggedOut
            return Result.failure(Exception("Google Sign-In was cancelled.", e))
        } catch (e: NoCredentialException) {
            Log.w(TAG, "AUTH_1 No Google credential is available on this device")
            val isLocalDev = isLocalDevelopmentBackend()
            if (!isLocalDev) {
                _authState.value = AuthState.LoggedOut
                return Result.failure(
                    Exception("No Google account is available. Add a Google account to this device and try again.", e)
                )
            }
            null
        } catch (e: Exception) {
            Log.e(TAG, "AUTH_1 Credential Manager failed: ${e::class.java.simpleName}")
            _authState.value = AuthState.LoggedOut
            return Result.failure(e)
        }

        // Backend/network work remains on IO. Token contents are deliberately never logged.
        return withContext(Dispatchers.IO) {
            try {
                var idTokenToUse = credentialToken
                if (idTokenToUse.isNullOrBlank()) {
                    if (isLocalDevelopmentBackend()) {
                        idTokenToUse = "dev_mock_token_driver1@gmail.com"
                    } else {
                        _authState.value = AuthState.LoggedOut
                        return@withContext Result.failure(Exception("Google Sign-In credential not received"))
                    }
                }

                // Gather device metadata (Installation UUID + Fingerprint + Model + OS).
                // Existing device-binding behavior is intentionally unchanged.
                val installationUuid = sessionManager.getInstallationUuid()
                val deviceFingerprint = sessionManager.getDeviceFingerprint()
                val deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}"
                val androidVersion = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"

                val loginRequest = GoogleLoginRequest(
                    idToken = idTokenToUse,
                    installationUuid = installationUuid,
                    deviceFingerprint = deviceFingerprint,
                    deviceModel = deviceModel,
                    androidVersion = androidVersion
                )

                Log.d(TAG, "AUTH_3 Sending Google credential to Ride Boss backend")
                val response = apiService.authenticateWithGoogle(loginRequest)

                if (response.isSuccessful && response.body()?.success == true) {
                    val authData = response.body()!!.data!!

                    sessionManager.saveTokens(
                        accessToken = authData.accessToken,
                        refreshToken = authData.refreshToken,
                        userId = authData.user.id,
                        email = authData.user.email
                    )

                    val userProfile = mapToUserProfile(
                        userDto = authData.user,
                        deviceDto = authData.device,
                        membershipDto = authData.membership,
                        isAdminTestDevice = authData.isAdminTestDevice
                    )

                    // Authoritatively sync live membership from /api/v1/membership/me.
                    val finalProfile = try {
                        val memResponse = apiService.getLiveMembership("Bearer ${authData.accessToken}")
                        if (memResponse.isSuccessful && memResponse.body()?.success == true) {
                            applyLiveMembership(userProfile, memResponse.body()!!.data!!)
                        } else {
                            userProfile
                        }
                    } catch (_: Exception) {
                        userProfile
                    }

                    // Persist both the session and cached profile before observers can see LoggedIn.
                    sessionManager.saveCachedUserProfile(finalProfile)
                    _currentUser.value = finalProfile
                    _authState.value = AuthState.LoggedIn(finalProfile)
                    Log.d(TAG, "AUTH_3 Backend sign-in succeeded; session persisted before LoggedIn")
                    Result.success(finalProfile)
                } else {
                    val errorDto = response.body()?.error ?: parseErrorDto(response.errorBody())
                    val errorCode = errorDto?.code ?: if (response.code() == 403) "DEVICE_MISMATCH" else "AUTH_FAILED"
                    val supportHandle = (errorDto?.details?.get("supportHandle") as? String) ?: "@RideBossSupport"
                    Log.w(TAG, "AUTH_3 Backend sign-in rejected with code=$errorCode http=${response.code()}")

                    when {
                        errorCode == "DEVICE_NOT_AUTHORIZED" || errorCode == "DEVICE_MISMATCH" || errorCode == "DEVICE_REVOKED" || (response.code() == 403 && errorCode != "ACCOUNT_LOCKED" && errorCode != "ACCOUNT_DISABLED") -> {
                            val deviceMsg = "This account is already linked to another Ride Boss installation. Ask Admin to reset the device binding."
                            _authState.value = AuthState.DeviceUnauthorized(deviceMsg, supportHandle)
                            Result.failure(Exception(deviceMsg))
                        }
                        errorCode == "ACCOUNT_LOCKED" || errorCode == "ACCOUNT_DISABLED" -> {
                            val lockMsg = errorDto?.message ?: "Your account is locked or disabled. Contact support."
                            _authState.value = AuthState.AccountLocked(lockMsg)
                            Result.failure(Exception(lockMsg))
                        }
                        else -> {
                            val authMsg = errorDto?.message ?: "Authentication failed (${response.code()})"
                            _authState.value = AuthState.AuthError(authMsg)
                            Result.failure(Exception(authMsg))
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "AUTH_3 Backend sign-in failed: ${e::class.java.simpleName}")
                val errorMsg = e.localizedMessage ?: "Failed to connect to Ride Boss authentication server"
                _authState.value = AuthState.AuthError(errorMsg)
                Result.failure(e)
            }
        }
    }

    private suspend fun requestGoogleIdToken(
        context: Context,
        forceFullChooser: Boolean = false
    ): String {
        val credentialManager = CredentialManager.create(context)

        val fullAccountChooserRequest = GetCredentialRequest.Builder()
            .addCredentialOption(
                GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(googleWebClientId)
                    .setAutoSelectEnabled(false)
                    .build()
            )
            .build()

        val credential = if (forceFullChooser) {
            Log.i(TAG, "AUTH_1 Admin Test Device requested explicit Google account chooser")
            credentialManager.getCredential(
                context = context,
                request = fullAccountChooserRequest
            ).credential
        } else {
            val primaryRequest = GetCredentialRequest.Builder()
                .addCredentialOption(
                    GetSignInWithGoogleOption.Builder(
                        serverClientId = googleWebClientId
                    ).build()
                )
                .build()

            try {
                credentialManager.getCredential(
                    context = context,
                    request = primaryRequest
                ).credential
            } catch (e: NoCredentialException) {
                Log.i(TAG, "AUTH_1 Primary Google button flow returned no credential; trying full account chooser")
                credentialManager.getCredential(
                    context = context,
                    request = fullAccountChooserRequest
                ).credential
            }
        }

        return parseGoogleIdTokenCredential(credential)
    }

    private fun parseGoogleIdTokenCredential(credential: Credential): String {
        val customCredential = credential as? CustomCredential
            ?: throw IllegalStateException("Google Sign-In returned an unsupported credential")

        try {
            val token = GoogleIdTokenCredential.createFrom(customCredential.data).idToken
            if (token.isNotBlank()) {
                Log.d(TAG, "AUTH_2 Google ID token credential parsed successfully")
                return token
            }
        } catch (_: Exception) {
            // Some Credential Manager / Google Identity versions can return a compatible bundle
            // under a different CustomCredential type. Fall through to a shape-checked bundle read.
        }

        val fallbackToken = customCredential.data.keySet()
            .asSequence()
            .mapNotNull { key -> customCredential.data.getString(key) }
            .firstOrNull(::isJwtShaped)

        if (fallbackToken != null) {
            Log.d(TAG, "AUTH_2 Google ID token recovered from credential bundle fallback")
            return fallbackToken
        }

        Log.e(TAG, "AUTH_2 Failed to parse Google ID token credential")
        throw IllegalStateException("Google Sign-In credential could not be parsed")
    }

    private fun isJwtShaped(value: String): Boolean {
        val segments = value.split('.', limit = 4)
        return segments.size == 3 && segments.all { it.isNotEmpty() }
    }

    private fun isLocalDevelopmentBackend(): Boolean {
        val baseUrl = NetworkClient.getBaseUrl()
        return baseUrl.contains("10.0.2.2") || baseUrl.contains("localhost")
    }

    override suspend fun refreshProfile(): Result<UserProfile> {
        val token = sessionManager.getAccessToken() ?: return Result.failure(Exception("Not logged in"))
        return withContext(Dispatchers.IO) {
            try {
                val response = apiService.getUserProfile("Bearer $token")
                if (response.isSuccessful && response.body()?.success == true) {
                    val profileDto = response.body()!!.data!!
                    val previousProfile = _currentUser.value ?: sessionManager.getCachedUserProfile()
                    var userProfile = mapProfileDtoToUserProfile(profileDto, previousProfile)

                    // /membership/me is authoritative for membership/device access. If it is
                    // temporarily unavailable, keep the last verified access state rather than
                    // downgrading an active Admin/Lifetime Free/Paid user to "Membership Required".
                    try {
                        val memResponse = apiService.getLiveMembership("Bearer $token")
                        if (memResponse.isSuccessful && memResponse.body()?.success == true) {
                            userProfile = applyLiveMembership(userProfile, memResponse.body()!!.data!!)
                        }
                    } catch (_: Exception) {
                        // Keep the profile/last-known-good membership state on transient failure.
                    }

                    _currentUser.value = userProfile
                    _authState.value = AuthState.LoggedIn(userProfile)
                    sessionManager.saveCachedUserProfile(userProfile)
                    Result.success(userProfile)
                } else {
                    val errorDto = response.body()?.error ?: parseErrorDto(response.errorBody())
                    val errorCode = errorDto?.code ?: if (response.code() == 403) "DEVICE_MISMATCH" else "PROFILE_ERROR"
                    val supportHandle = (errorDto?.details?.get("supportHandle") as? String) ?: "@RideBossSupport"

                    if (errorCode == "ACCOUNT_LOCKED" || errorCode == "ACCOUNT_DISABLED") {
                        val lockMsg = errorDto?.message ?: "Account locked"
                        _authState.value = AuthState.AccountLocked(lockMsg)
                        Result.failure(Exception(lockMsg))
                    } else if (errorCode == "DEVICE_NOT_AUTHORIZED" || errorCode == "DEVICE_MISMATCH" || errorCode == "DEVICE_REVOKED" || response.code() == 403) {
                        val deviceMsg = "This account is already linked to another Ride Boss installation. Ask Admin to reset the device binding."
                        _authState.value = AuthState.DeviceUnauthorized(deviceMsg, supportHandle)
                        Result.failure(Exception(deviceMsg))
                    } else {
                        Result.failure(Exception(errorDto?.message ?: "Failed to refresh profile"))
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun syncLiveMembership(): Result<UserProfile> {
        val token = sessionManager.getAccessToken() ?: return Result.failure(Exception("Not logged in"))
        return withContext(Dispatchers.IO) {
            try {
                val memResponse = apiService.getLiveMembership("Bearer $token")
                if (memResponse.isSuccessful && memResponse.body()?.success == true) {
                    val liveMem = memResponse.body()!!.data!!
                    val base = _currentUser.value ?: UserProfile(
                        userId = sessionManager.getUserId() ?: "unknown",
                        displayName = "Driver",
                        email = sessionManager.getUserEmail() ?: "driver@example.com",
                        isAuthenticated = true
                    )
                    val updated = applyLiveMembership(base, liveMem)
                    _currentUser.value = updated
                    _authState.value = AuthState.LoggedIn(updated)
                    sessionManager.saveCachedUserProfile(updated)
                    Result.success(updated)
                } else {
                    val errorDto = memResponse.body()?.error ?: parseErrorDto(memResponse.errorBody())
                    Result.failure(Exception(errorDto?.message ?: "Failed to sync live membership"))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    fun applyLiveMembership(
        base: UserProfile,
        liveMem: com.example.network.model.LiveMembershipDto
    ): UserProfile {
        val isLifetime = liveMem.isLifetime ||
                liveMem.status.equals("LIFETIME_FREE", ignoreCase = true) ||
                liveMem.status.equals("ADMIN_LIFETIME_FREE", ignoreCase = true) ||
                liveMem.status.equals("LIFETIME", ignoreCase = true) ||
                (liveMem.isActive && liveMem.expiryDate == null)

        val expiryMillis = parseIsoDate(liveMem.expiryDate)
        val activationMillis = parseIsoDate(liveMem.startDate)
        val membershipSource = liveMem.source
        val isTrialSource = membershipSource.equals("FREE_TRIAL", ignoreCase = true)
        val trialStartedAt = parseIsoDate(liveMem.trial?.startedAt)
        val trialExpiresAt = parseIsoDate(liveMem.trial?.expiresAt)
        val trialRemaining = if (isTrialSource && liveMem.trial?.active == true) {
            liveMem.trial?.remainingSeconds
        } else null
        val trialAnchor = if (trialRemaining != null) SystemClock.elapsedRealtime() else null

        val isExplicitActive = liveMem.isActive || liveMem.status.equals("ACTIVE", ignoreCase = true)
        val isExplicitExpired = liveMem.status.equals("EXPIRED", ignoreCase = true)

        val updatedAccountStatus = when {
            // Live backend account status is authoritative. This also allows recovery from
            // a stale locally-cached LOCKED/DISABLED value when the backend says ACTIVE.
            liveMem.accountStatus != null -> {
                val mapped = mapAccountStatus(liveMem.accountStatus, MembershipDto(status = liveMem.status, isActive = liveMem.isActive, isLifetime = isLifetime))
                if (isExplicitActive && mapped != AccountStatus.LOCKED && mapped != AccountStatus.DISABLED) AccountStatus.ACTIVE
                else mapped
            }
            base.accountStatus == AccountStatus.LOCKED -> AccountStatus.LOCKED
            base.accountStatus == AccountStatus.DISABLED -> AccountStatus.DISABLED
            isLifetime || isExplicitActive -> AccountStatus.ACTIVE
            isExplicitExpired -> AccountStatus.EXPIRED
            else -> base.accountStatus
        }

        val updatedMembershipStatus = when {
            isLifetime || isExplicitActive -> MembershipStatus.ACTIVE
            isExplicitExpired -> MembershipStatus.EXPIRED
            liveMem.status.equals("PENDING_VERIFICATION", ignoreCase = true) || liveMem.status.equals("PENDING", ignoreCase = true) -> MembershipStatus.PENDING_VERIFICATION
            else -> mapMembershipStatus(MembershipDto(status = liveMem.status, isActive = liveMem.isActive, isLifetime = isLifetime))
        }

        val effectiveAccountStatus = if (isLifetime && updatedAccountStatus != AccountStatus.LOCKED && updatedAccountStatus != AccountStatus.DISABLED) {
            AccountStatus.ACTIVE
        } else if (isExplicitActive && updatedAccountStatus != AccountStatus.LOCKED && updatedAccountStatus != AccountStatus.DISABLED) {
            AccountStatus.ACTIVE
        } else {
            updatedAccountStatus
        }

        return base.copy(
            accountStatus = effectiveAccountStatus,
            adminRole = liveMem.adminRole ?: base.adminRole,
            membershipStatus = updatedMembershipStatus,
            isLifetimeFree = isLifetime,
            activationDate = activationMillis ?: base.activationDate,
            expiryDate = if (isLifetime) null else expiryMillis,
            membershipSource = membershipSource,
            trialClaimed = liveMem.trial?.claimed == true,
            trialStartedAt = trialStartedAt,
            trialExpiresAt = trialExpiresAt,
            trialRemainingSecondsAtSync = trialRemaining,
            trialElapsedRealtimeAtSync = trialAnchor,
            isDeviceAuthorized = liveMem.isDeviceAuthorized,
            isAdminTestDevice = liveMem.isAdminTestDevice || base.isAdminTestDevice,
            currentPlanId = when {
                isLifetime -> "plan_lifetime_free"
                isTrialSource && isExplicitActive -> "plan_free_trial"
                isExplicitActive -> "plan_active"
                else -> base.currentPlanId
            },
            currentPlanName = when {
                isLifetime -> "Free User"
                isTrialSource && isExplicitActive -> "1 Day Free Trial"
                isExplicitActive -> liveMem.planName ?: "${liveMem.remainingDays} Days Membership"
                else -> base.currentPlanName
            },
            isAuthenticated = true
        )
    }

    override suspend fun signOut() {
        withContext(Dispatchers.IO) {
            try {
                val token = sessionManager.getAccessToken()
                if (!token.isNullOrBlank()) {
                    apiService.logout("Bearer $token")
                }
            } catch (_: Exception) {
                // Ignore network failure on logout
            } finally {
                sessionManager.clearAdminTestRootSession()
                sessionManager.clearSession()
                _currentUser.value = null
                _authState.value = AuthState.LoggedOut
            }
        }
    }

    override suspend fun switchGoogleAccount(context: Context) {
        withContext(Dispatchers.IO) {
            try {
                val token = sessionManager.getAccessToken()
                if (!token.isNullOrBlank()) {
                    apiService.logout("Bearer $token")
                }
            } catch (_: Exception) {
                // Local account switching must still proceed if logout cannot reach the server.
            }

            try {
                CredentialManager.create(context.applicationContext)
                    .clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "AUTH_SWITCH Could not clear Credential Manager state: ${e::class.java.simpleName}")
            } finally {
                // Preserve installation UUID/fingerprint; clear only auth/user session state.
                sessionManager.requestGoogleAccountChooserOnNextSignIn()
                sessionManager.clearAdminTestRootSession()
                sessionManager.clearSession()
                _currentUser.value = null
                _authState.value = AuthState.LoggedOut
            }
        }
    }

    override suspend fun loginAsCustomer(identifier: String): Result<UserProfile> = withContext(Dispatchers.IO) {
        val cleanIdentifier = identifier.trim()
        val current = _currentUser.value
            ?: return@withContext Result.failure(Exception("Ride Boss Admin session is not available."))

        if (!current.adminRole.equals("SUPER_ADMIN", ignoreCase = true) || !current.isAdminTestDevice) {
            return@withContext Result.failure(
                Exception("Admin Customer Login is available only to Ride Boss Super Admin on a trusted Admin device.")
            )
        }

        val token = sessionManager.getAccessToken()
            ?: return@withContext Result.failure(Exception("Ride Boss Admin session has expired. Please sign in again."))

        if (cleanIdentifier.isBlank()) {
            return@withContext Result.failure(Exception("Enter the customer's email address or mobile number."))
        }

        try {
            val adminApi = adminCustomerLoginApi
                ?: return@withContext Result.failure(Exception("Admin Customer Login service is unavailable."))

            val response = adminApi.loginAsCustomer(
                "Bearer $token",
                AdminCustomerLoginRequest(cleanIdentifier)
            )

            if (response.isSuccessful && response.body()?.success == true && response.body()?.data != null) {
                val authData = response.body()!!.data!!

                // Preserve the latest Super Admin tokens only after the authenticated request
                // succeeds. If OkHttp refreshed/rotated the Admin token during this request,
                // SessionManager now contains the new valid pair.
                if (!sessionManager.saveAdminTestRootSession()) {
                    return@withContext Result.failure(Exception("Could not preserve the Ride Boss Admin session."))
                }

                sessionManager.saveTokens(
                    accessToken = authData.accessToken,
                    refreshToken = authData.refreshToken,
                    userId = authData.user.id,
                    email = authData.user.email
                )

                val userProfile = mapToUserProfile(
                    userDto = authData.user,
                    deviceDto = authData.device,
                    membershipDto = authData.membership,
                    isAdminTestDevice = authData.isAdminTestDevice
                )

                val finalProfile = try {
                    val memResponse = apiService.getLiveMembership("Bearer ${authData.accessToken}")
                    if (memResponse.isSuccessful && memResponse.body()?.success == true) {
                        applyLiveMembership(userProfile, memResponse.body()!!.data!!)
                    } else {
                        userProfile
                    }
                } catch (_: Exception) {
                    userProfile
                }

                sessionManager.saveCachedUserProfile(finalProfile)
                _currentUser.value = finalProfile
                _authState.value = AuthState.LoggedIn(finalProfile)
                Result.success(finalProfile)
            } else {
                val errorDto = response.body()?.error ?: parseErrorDto(response.errorBody())
                Result.failure(Exception(errorDto?.message ?: "Admin Customer Login failed (${response.code()})"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun returnToAdminFromCustomerTest(): Result<UserProfile> = withContext(Dispatchers.IO) {
        if (!sessionManager.hasAdminTestRootSession()) {
            return@withContext Result.failure(Exception("Saved Ride Boss Admin session was not found."))
        }

        // End only the temporary customer session. The preserved Super Admin session
        // remains valid and is restored locally on this trusted device.
        val customerToken = sessionManager.getAccessToken()
        if (!customerToken.isNullOrBlank()) {
            try {
                apiService.logout("Bearer $customerToken")
            } catch (_: Exception) {
                // A network failure must not strand Admin inside a customer test session.
            }
        }

        if (!sessionManager.restoreAdminTestRootSession()) {
            return@withContext Result.failure(Exception("Could not restore the Ride Boss Admin session."))
        }

        val restored = refreshProfile()
        if (restored.isSuccess) {
            sessionManager.clearAdminTestRootSession()
        }
        restored
    }

    fun updateUser(user: UserProfile) {
        _currentUser.value = user
        if (_authState.value is AuthState.LoggedIn) {
            _authState.value = AuthState.LoggedIn(user)
        }
        sessionManager.saveCachedUserProfile(user)
    }

    fun updateDriverPreferences(vehicleType: VehicleType, platforms: Set<RidePlatform>) {
        val current = _currentUser.value ?: return
        val updated = current.copy(
            vehicleType = vehicleType,
            preferredPlatforms = platforms
        )
        updateUser(updated)
    }

    fun setPaymentPending(planId: String, planName: String) {
        val current = _currentUser.value ?: return
        val updated = current.copy(
            accountStatus = AccountStatus.PAYMENT_PENDING,
            membershipStatus = MembershipStatus.PENDING_VERIFICATION,
            currentPlanId = planId,
            currentPlanName = planName
        )
        updateUser(updated)
    }

    fun setAccountStatusForTesting(status: AccountStatus) {
        val current = _currentUser.value ?: return
        val updated = when (status) {
            AccountStatus.ACTIVE -> current.copy(
                accountStatus = AccountStatus.ACTIVE,
                membershipStatus = MembershipStatus.ACTIVE,
                expiryDate = System.currentTimeMillis() + (15 * 24L * 60 * 60 * 1000)
            )
            AccountStatus.EXPIRED -> current.copy(
                accountStatus = AccountStatus.EXPIRED,
                membershipStatus = MembershipStatus.EXPIRED,
                expiryDate = System.currentTimeMillis() - 1000
            )
            AccountStatus.LOCKED -> current.copy(
                accountStatus = AccountStatus.LOCKED
            )
            AccountStatus.DISABLED -> current.copy(
                accountStatus = AccountStatus.DISABLED
            )
            AccountStatus.PAYMENT_PENDING -> current.copy(
                accountStatus = AccountStatus.PAYMENT_PENDING,
                membershipStatus = MembershipStatus.PENDING_VERIFICATION
            )
            AccountStatus.NO_MEMBERSHIP -> current.copy(
                accountStatus = AccountStatus.NO_MEMBERSHIP,
                membershipStatus = MembershipStatus.NONE,
                expiryDate = null
            )
            AccountStatus.PENDING -> current.copy(
                accountStatus = AccountStatus.PENDING
            )
        }
        updateUser(updated)
    }

    fun setUserForTesting(user: UserProfile?) {
        _currentUser.value = user
        _authState.value = if (user != null) AuthState.LoggedIn(user) else AuthState.LoggedOut
    }

    suspend fun updateDriverProfile(
        name: String? = null,
        mobileNumber: String? = null,
        vehicleType: VehicleType? = null,
        state: String? = null
    ): Result<UserProfile> = withContext(Dispatchers.IO) {
        val current = _currentUser.value
        val vehicleTypeString = when (vehicleType) {
            VehicleType.AUTO_RICKSHAW -> "AUTO"
            VehicleType.BIKE -> "BIKE"
            VehicleType.CAR -> "CAR"
            null -> null
        }

        val token = sessionManager.getAccessToken()
        if (!token.isNullOrBlank()) {
            try {
                val req = com.example.network.model.UpdateProfileRequest(
                    name = name,
                    mobileNumber = mobileNumber,
                    vehicleType = vehicleTypeString,
                    state = state
                )
                val response = apiService.updateProfile("Bearer $token", req)
                if (response.isSuccessful && response.body()?.success == true && response.body()?.data != null) {
                    val updated = mapProfileDtoToUserProfile(response.body()!!.data!!)
                    _currentUser.value = updated
                    _authState.value = AuthState.LoggedIn(updated)
                    sessionManager.saveCachedUserProfile(updated)
                    return@withContext Result.success(updated)
                }
            } catch (e: Exception) {
                // Fallback to local update if network is transiently failing
            }
        }

        // Local state update fallback
        val base = current ?: UserProfile(
            userId = "usr_local",
            displayName = name ?: "Driver",
            email = "driver@example.com"
        )
        val updated = base.copy(
            displayName = name ?: base.displayName,
            mobileNumber = mobileNumber ?: base.mobileNumber,
            vehicleType = vehicleType ?: base.vehicleType,
            state = state ?: base.state
        )
        _currentUser.value = updated
        _authState.value = AuthState.LoggedIn(updated)
        sessionManager.saveCachedUserProfile(updated)
        Result.success(updated)
    }

    private fun mapToUserProfile(
        userDto: com.example.network.model.UserDto,
        deviceDto: com.example.network.model.DeviceDto,
        membershipDto: MembershipDto?,
        isAdminTestDevice: Boolean = false
    ): UserProfile {
        val isLifetime = membershipDto?.isLifetime == true ||
                membershipDto?.status.equals("LIFETIME_FREE", ignoreCase = true) ||
                membershipDto?.status.equals("ADMIN_LIFETIME_FREE", ignoreCase = true) ||
                membershipDto?.status.equals("LIFETIME", ignoreCase = true) ||
                userDto.accountStatus.equals("LIFETIME_FREE", ignoreCase = true) ||
                userDto.accountStatus.equals("ADMIN_LIFETIME_FREE", ignoreCase = true)

        val accStatus = mapAccountStatus(userDto.accountStatus, membershipDto)
        val memStatus = mapMembershipStatus(membershipDto)
        val expiryMillis = parseIsoDate(membershipDto?.expiryDate)
        val activationMillis = parseIsoDate(membershipDto?.startDate)
        val membershipSource = membershipDto?.source
        val isTrialSource = membershipSource.equals("FREE_TRIAL", ignoreCase = true)
        val trialStartedAt = parseIsoDate(membershipDto?.trial?.startedAt)
        val trialExpiresAt = parseIsoDate(membershipDto?.trial?.expiresAt)
        val trialRemaining = if (isTrialSource && membershipDto?.trial?.active == true) {
            membershipDto.trial?.remainingSeconds
        } else null
        val trialAnchor = if (trialRemaining != null) SystemClock.elapsedRealtime() else null
        val vType = mapVehicleType(userDto.vehicleType)

        val isExplicitActive = membershipDto?.isActive == true ||
                membershipDto?.status.equals("ACTIVE", ignoreCase = true)
        val planName = when {
            isLifetime -> "Free User"
            isTrialSource && isExplicitActive -> "1 Day Free Trial"
            isExplicitActive -> membershipDto?.planName ?: run {
                val days = membershipDto?.daysRemaining ?: 0
                if (days > 0) "$days Days Membership" else "Active Membership"
            }
            else -> null
        }

        return UserProfile(
            userId = userDto.id,
            displayName = userDto.name ?: userDto.email.substringBefore("@"),
            email = userDto.email,
            photoUrl = userDto.avatarUrl,
            mobileNumber = userDto.mobileNumber,
            vehicleType = vType,
            state = userDto.state,
            adminRole = userDto.adminRole,
            accountStatus = if (isLifetime && accStatus != AccountStatus.LOCKED && accStatus != AccountStatus.DISABLED) AccountStatus.ACTIVE else accStatus,
            membershipStatus = if (isLifetime) MembershipStatus.ACTIVE else memStatus,
            isLifetimeFree = isLifetime,
            currentPlanId = when {
                isLifetime -> "plan_lifetime_free"
                isTrialSource && isExplicitActive -> "plan_free_trial"
                isExplicitActive -> "plan_active"
                else -> null
            },
            currentPlanName = planName,
            activationDate = activationMillis,
            expiryDate = expiryMillis,
            membershipSource = membershipSource,
            trialClaimed = membershipDto?.trial?.claimed == true,
            trialStartedAt = trialStartedAt,
            trialExpiresAt = trialExpiresAt,
            trialRemainingSecondsAtSync = trialRemaining,
            trialElapsedRealtimeAtSync = trialAnchor,
            deviceId = deviceDto.installationUuid,
            isDeviceAuthorized = deviceDto.status.equals("AUTHORIZED", ignoreCase = true) ||
                    deviceDto.status.equals("ACTIVE", ignoreCase = true) ||
                    deviceDto.status.equals("ADMIN_TEST_DEVICE", ignoreCase = true),
            isAdminTestDevice = isAdminTestDevice ||
                    deviceDto.status.equals("ADMIN_TEST_DEVICE", ignoreCase = true),
            isAuthenticated = true
        )
    }

    private fun mapProfileDtoToUserProfile(
        dto: UserProfileDto,
        previous: UserProfile? = null
    ): UserProfile {
        val isLifetimeFromResponse = dto.membership?.isLifetime == true ||
                dto.membership?.status.equals("LIFETIME_FREE", ignoreCase = true) ||
                dto.membership?.status.equals("ADMIN_LIFETIME_FREE", ignoreCase = true) ||
                dto.membership?.status.equals("LIFETIME", ignoreCase = true) ||
                dto.accountStatus.equals("LIFETIME_FREE", ignoreCase = true) ||
                dto.accountStatus.equals("ADMIN_LIFETIME_FREE", ignoreCase = true)

        val accStatus = mapAccountStatus(dto.accountStatus, dto.membership)
        val memStatus = mapMembershipStatus(dto.membership)
        val expiryMillis = parseIsoDate(dto.membership?.expiryDate)
        val activationMillis = parseIsoDate(dto.membership?.startDate)
        val responseMembershipSource = dto.membership?.source
        val responseIsTrial = responseMembershipSource.equals("FREE_TRIAL", ignoreCase = true)
        val responseTrialStartedAt = parseIsoDate(dto.membership?.trial?.startedAt)
        val responseTrialExpiresAt = parseIsoDate(dto.membership?.trial?.expiresAt)
        val responseTrialRemaining = if (responseIsTrial && dto.membership?.trial?.active == true) {
            dto.membership?.trial?.remainingSeconds
        } else null
        val responseTrialAnchor = if (responseTrialRemaining != null) SystemClock.elapsedRealtime() else null
        val vType = mapVehicleType(dto.vehicleType)

        // Backend compatibility: older/current /auth/me payloads use "device" while the
        // newer Android contract uses "authorizedDevice". Accept either field.
        val resolvedDevice = dto.authorizedDevice ?: dto.device
        val responseDeviceAuthorized = resolvedDevice != null && (
                resolvedDevice.status.equals("AUTHORIZED", ignoreCase = true) ||
                resolvedDevice.status.equals("ACTIVE", ignoreCase = true)
        )
        val isDeviceAuthorized = when {
            resolvedDevice != null -> responseDeviceAuthorized
            previous?.isDeviceAuthorized == true -> true
            else -> false
        }

        val isExplicitActive = dto.membership?.isActive == true ||
                dto.membership?.status.equals("ACTIVE", ignoreCase = true)

        // A successful profile response can occasionally omit nested membership/device data
        // while the separate authoritative membership request is waking up or retrying.
        // Preserve the last verified entitlement in that narrow case. Real expiry still
        // remains enforced locally by AccessManager using the preserved expiry timestamp.
        val preserveVerifiedMembership =
            dto.membership == null &&
            previous != null &&
            previous.isAuthenticated &&
            (previous.isLifetimeFree || previous.membershipStatus == MembershipStatus.ACTIVE) &&
            accStatus != AccountStatus.LOCKED &&
            accStatus != AccountStatus.DISABLED

        val effectiveLifetime = if (preserveVerifiedMembership) previous!!.isLifetimeFree else isLifetimeFromResponse
        val effectiveMembershipStatus = if (preserveVerifiedMembership) previous!!.membershipStatus
        else if (isLifetimeFromResponse) MembershipStatus.ACTIVE else memStatus
        val effectiveAccountStatus = if (preserveVerifiedMembership) previous!!.accountStatus
        else if (isLifetimeFromResponse && accStatus != AccountStatus.LOCKED && accStatus != AccountStatus.DISABLED) AccountStatus.ACTIVE
        else accStatus

        val planName = when {
            preserveVerifiedMembership -> previous!!.currentPlanName
            isLifetimeFromResponse -> "Free User"
            responseIsTrial && isExplicitActive -> "1 Day Free Trial"
            isExplicitActive -> dto.membership?.planName ?: run {
                val days = dto.membership?.daysRemaining ?: 0
                if (days > 0) "$days Days Membership" else "Active Membership"
            }
            else -> null
        }

        return UserProfile(
            userId = dto.id,
            displayName = dto.name ?: dto.email.substringBefore("@"),
            email = dto.email,
            photoUrl = dto.avatarUrl,
            mobileNumber = dto.mobileNumber,
            vehicleType = vType,
            state = dto.state,
            adminRole = dto.adminRole ?: previous?.adminRole,
            accountStatus = effectiveAccountStatus,
            membershipStatus = effectiveMembershipStatus,
            isLifetimeFree = effectiveLifetime,
            currentPlanId = when {
                preserveVerifiedMembership -> previous!!.currentPlanId
                isLifetimeFromResponse -> "plan_lifetime_free"
                responseIsTrial && isExplicitActive -> "plan_free_trial"
                isExplicitActive -> "plan_active"
                else -> null
            },
            currentPlanName = planName,
            activationDate = if (preserveVerifiedMembership) previous!!.activationDate else activationMillis,
            expiryDate = when {
                preserveVerifiedMembership -> previous!!.expiryDate
                isLifetimeFromResponse -> null
                else -> expiryMillis
            },
            membershipSource = if (preserveVerifiedMembership) previous!!.membershipSource else responseMembershipSource,
            trialClaimed = if (preserveVerifiedMembership) previous!!.trialClaimed else dto.membership?.trial?.claimed == true,
            trialStartedAt = if (preserveVerifiedMembership) previous!!.trialStartedAt else responseTrialStartedAt,
            trialExpiresAt = if (preserveVerifiedMembership) previous!!.trialExpiresAt else responseTrialExpiresAt,
            trialRemainingSecondsAtSync = if (preserveVerifiedMembership) previous!!.trialRemainingSecondsAtSync else responseTrialRemaining,
            trialElapsedRealtimeAtSync = if (preserveVerifiedMembership) previous!!.trialElapsedRealtimeAtSync else responseTrialAnchor,
            deviceId = resolvedDevice?.installationUuid ?: previous?.deviceId ?: sessionManager.getInstallationUuid(),
            isDeviceAuthorized = isDeviceAuthorized,
            isAdminTestDevice = dto.isAdminTestDevice || previous?.isAdminTestDevice == true,
            isAuthenticated = true
        )
    }

    private fun mapVehicleType(raw: String?): VehicleType {
        return when (raw?.uppercase()) {
            "CAR" -> VehicleType.CAR
            "BIKE" -> VehicleType.BIKE
            "AUTO", "AUTO_RICKSHAW" -> VehicleType.AUTO_RICKSHAW
            else -> VehicleType.AUTO_RICKSHAW
        }
    }

    private fun mapAccountStatus(raw: String, membership: MembershipDto?): AccountStatus {
        val isLifetime = membership?.isLifetime == true ||
                membership?.status.equals("LIFETIME_FREE", ignoreCase = true) ||
                membership?.status.equals("ADMIN_LIFETIME_FREE", ignoreCase = true) ||
                membership?.status.equals("LIFETIME", ignoreCase = true) ||
                raw.equals("LIFETIME_FREE", ignoreCase = true) ||
                raw.equals("ADMIN_LIFETIME_FREE", ignoreCase = true)

        val isExplicitActiveMembership = membership?.isActive == true ||
                membership?.status.equals("ACTIVE", ignoreCase = true)
        val isExplicitExpiredMembership = membership?.status.equals("EXPIRED", ignoreCase = true)

        if (isLifetime) {
            return if (raw.equals("LOCKED", ignoreCase = true)) AccountStatus.LOCKED
            else if (raw.equals("DISABLED", ignoreCase = true)) AccountStatus.DISABLED
            else AccountStatus.ACTIVE
        }

        return when (raw.uppercase()) {
            "LOCKED" -> AccountStatus.LOCKED
            "DISABLED" -> AccountStatus.DISABLED
            "ACTIVE" -> {
                // Authoritative backend ACTIVE accountStatus must NOT be downgraded to NO_MEMBERSHIP
                // merely because nested dto.membership is null or missing.
                if (isExplicitExpiredMembership) AccountStatus.EXPIRED
                else AccountStatus.ACTIVE
            }
            "NO_MEMBERSHIP" -> {
                if (isExplicitActiveMembership) AccountStatus.ACTIVE
                else AccountStatus.NO_MEMBERSHIP
            }
            "EXPIRED" -> {
                if (isExplicitActiveMembership) AccountStatus.ACTIVE
                else AccountStatus.EXPIRED
            }
            "PAYMENT_PENDING", "PENDING" -> {
                if (isExplicitActiveMembership) AccountStatus.ACTIVE
                else if (raw.equals("PAYMENT_PENDING", ignoreCase = true)) AccountStatus.PAYMENT_PENDING
                else AccountStatus.PENDING
            }
            else -> {
                if (isExplicitActiveMembership) AccountStatus.ACTIVE
                else AccountStatus.PENDING
            }
        }
    }

    private fun mapMembershipStatus(dto: MembershipDto?): MembershipStatus {
        if (dto == null) return MembershipStatus.NONE
        val isLifetime = dto.isLifetime == true ||
                dto.status.equals("LIFETIME_FREE", ignoreCase = true) ||
                dto.status.equals("ADMIN_LIFETIME_FREE", ignoreCase = true) ||
                dto.status.equals("LIFETIME", ignoreCase = true)

        return when {
            isLifetime -> MembershipStatus.ACTIVE
            dto.isActive || dto.status.equals("ACTIVE", ignoreCase = true) -> MembershipStatus.ACTIVE
            dto.status.equals("EXPIRED", ignoreCase = true) -> MembershipStatus.EXPIRED
            dto.status.equals("PENDING", ignoreCase = true) || dto.status.equals("PENDING_VERIFICATION", ignoreCase = true) -> MembershipStatus.PENDING_VERIFICATION
            else -> MembershipStatus.NONE
        }
    }

    private fun parseIsoDate(isoString: String?): Long? {
        if (isoString.isNullOrBlank()) return null
        return try {
            val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            format.parse(isoString)?.time
        } catch (_: Exception) {
            try {
                val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                format.parse(isoString)?.time
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun parseErrorDto(errorBody: ResponseBody?): ApiErrorDto? {
        return try {
            val json = errorBody?.string() ?: return null
            val type = Types.newParameterizedType(ApiResponse::class.java, Any::class.java)
            val adapter = NetworkClient.moshi.adapter<ApiResponse<Any>>(type)
            adapter.fromJson(json)?.error
        } catch (_: Exception) {
            null
        }
    }
}
