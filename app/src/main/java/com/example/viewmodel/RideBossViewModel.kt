package com.example.viewmodel
import com.example.service.recoverRuntimeFlow

import android.app.Application
import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.example.database.RideBossDatabase
import com.example.model.AccountStatus
import com.example.model.MembershipPlan
import com.example.model.PaymentState
import com.example.model.PaymentTransaction
import com.example.model.RideDashboardStats
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import com.example.model.UserProfile
import com.example.model.VehicleType
import com.example.network.NetworkClient
import com.example.network.SessionManager
import com.example.network.model.AnnouncementDto
import com.example.network.model.AppConfigDto
import com.example.network.model.FreeTrialStatusDto
import com.example.repository.AppConfigRepository
import com.example.repository.AreaRepository
import com.example.repository.AuthState
import com.example.repository.AuthRepository
import com.example.repository.FreeTrialRepository
import com.example.repository.PhonePePaymentRepository
import com.example.repository.PlanRepository
import com.example.repository.RideHistoryRepository
import com.example.repository.RidePreferencesRepository
import com.example.repository.UserDataSyncRepository
import com.example.rules.AccessManager
import com.example.rules.RideRuleEngine
import com.example.service.MissingPermissionType
import com.example.service.PermissionUtils
import com.example.service.RideOverlayManager
import com.example.service.RuntimeHealth
import com.example.service.RideBossForegroundService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MockOrderSimulationResult(
    val input: RideRuleInput,
    val result: RideRuleResult
)

data class FreeTrialUiState(
    val status: FreeTrialStatusDto? = null,
    val isLoading: Boolean = false,
    val isStarting: Boolean = false,
    val errorMessage: String? = null,
    val syncedElapsedRealtime: Long? = null
)

data class DriverProfileSaveUiState(
    val isSaving: Boolean = false,
    val errorMessage: String? = null
)

data class SignInUiState(
    val isSigningIn: Boolean = false,
    val errorMessage: String? = null
)

class RideBossViewModel(application: Application) : AndroidViewModel(application) {

    private val db = RideBossDatabase.getInstance(application.applicationContext)

    val sessionManager = SessionManager(application.applicationContext)
    val apiService = NetworkClient.getApiService(sessionManager)

    val appConfigRepository = AppConfigRepository(apiService)
    val planRepository = PlanRepository(apiService)
    val authRepository = AuthRepository.getInstance(application.applicationContext)
    val preferencesRepository = RidePreferencesRepository(application.applicationContext)
    val areaRepository = AreaRepository(db.goToDao(), db.noGoDao())
    val paymentRepository = PhonePePaymentRepository(db.paymentHistoryDao(), authRepository, sessionManager, apiService)
    val freeTrialRepository = FreeTrialRepository(apiService, sessionManager)
    val historyRepository = RideHistoryRepository(db.rideHistoryDao())
    val userDataSyncRepository = UserDataSyncRepository(
        context = application.applicationContext,
        api = NetworkClient.getUserDataApi(sessionManager),
        sessionManager = sessionManager,
        preferencesRepository = preferencesRepository,
        areaRepository = areaRepository
    )

    // Seed synchronously from the repository's cached/authenticated state. This avoids
    // a transient null/LoggedOut StateFlow value during cold start or post-login navigation.
    private val _currentUser = MutableStateFlow(authRepository.currentUserValue)
    val currentUser: StateFlow<UserProfile?> = _currentUser.asStateFlow()

    private val _authState = MutableStateFlow(authRepository.authStateValue)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    val membershipPlans: StateFlow<List<MembershipPlan>> = planRepository.plans
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val appConfig: StateFlow<AppConfigDto> = appConfigRepository.appConfig
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppConfigDto())

    val announcements: StateFlow<List<AnnouncementDto>> = appConfigRepository.announcements
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isTutorialCompleted: StateFlow<Boolean> = preferencesRepository.isTutorialCompleted
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val isRideBossRunning: StateFlow<Boolean> = preferencesRepository.isRideBossRunning
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val runtimeHealth = com.example.service.RideRuntime.health.state

    val paymentState: StateFlow<PaymentState> = paymentRepository.currentPaymentState
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PaymentState.SELECT_PLAN)

    val currentTransaction: StateFlow<PaymentTransaction?> = paymentRepository.currentTransaction
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val paymentHistory: StateFlow<List<PaymentTransaction>> = paymentRepository.paymentHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _freeTrialUiState = MutableStateFlow(FreeTrialUiState())
    val freeTrialUiState: StateFlow<FreeTrialUiState> = _freeTrialUiState.asStateFlow()

    private val _driverProfileSaveState = MutableStateFlow(DriverProfileSaveUiState())
    val driverProfileSaveState: StateFlow<DriverProfileSaveUiState> = _driverProfileSaveState.asStateFlow()

    private val _signInUiState = MutableStateFlow(SignInUiState())
    val signInUiState: StateFlow<SignInUiState> = _signInUiState.asStateFlow()

    val dashboardStats: StateFlow<RideDashboardStats> = historyRepository.dashboardStats
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RideDashboardStats())

    private val _selectedPlanForPayment = MutableStateFlow<MembershipPlan?>(null)
    val selectedPlanForPayment: StateFlow<MembershipPlan?> = _selectedPlanForPayment.asStateFlow()

    private val _mockOrderSimulation = MutableStateFlow<MockOrderSimulationResult?>(null)
    val mockOrderSimulation: StateFlow<MockOrderSimulationResult?> = _mockOrderSimulation.asStateFlow()

    private val _uiToastEvent = MutableSharedFlow<String>()
    val uiToastEvent: SharedFlow<String> = _uiToastEvent.asSharedFlow()

    private var engineMonitoringJob: Job? = null
    private var lastObservedEngineEnabled: Boolean? = null
    private var sessionRefreshJob: Job? = null

    init {
        // Keep the ViewModel's StateFlows aligned with the repository while also allowing
        // authentication/profile mutations below to publish synchronously before navigation.
        viewModelScope.launch {
            authRepository.currentUser.collect { _currentUser.value = it }
        }
        viewModelScope.launch {
            authRepository.authState.collect { _authState.value = it }
        }

        viewModelScope.launch {
            preferencesRepository.isRideBossRunning.recoverRuntimeFlow()
                .collect { com.example.service.RideRuntime.health.request(it) }
        }
        viewModelScope.launch {
            while (isActive) {
                com.example.service.RideRuntime.health.tick()
                delay(10_000L)
            }
        }
        // Purge expired history older than today immediately on launch (along with older screenshots)
        viewModelScope.launch {
            historyRepository.purgeRecordsOlderThanToday(getApplication())
        }

        // Non-critical remote configuration must never delay restoring an existing login.
        viewModelScope.launch {
            appConfigRepository.fetchAppConfig()
            appConfigRepository.fetchAnnouncements()
            planRepository.fetchPlansFromBackend()
        }

        // Start authenticated-session restoration immediately on cold launch.
        refreshAuthenticatedSession()

        viewModelScope.launch {
            if (isRideBossRunning.value || RideBossForegroundService.isRunning) {
                startEngineMonitoring(getApplication())
            }
        }

        // Live synchronization: Stop running engine immediately if Admin disables it and notify on remote state changes
        viewModelScope.launch {
            appConfig.collect { config ->
                val prev = lastObservedEngineEnabled
                lastObservedEngineEnabled = config.engineEnabled
                if (prev != null && prev != config.engineEnabled) {
                    if (!config.engineEnabled) {
                        Log.w("RideBossViewModel", "Admin disabled engine remotely. State transition: ON -> OFF")
                        if (isRideBossRunning.value || RideBossForegroundService.isRunning) {
                            stopRideBossService(getApplication(), "Ride Boss Engine is temporarily disabled by Admin.")
                        } else {
                            _uiToastEvent.emit("Ride Boss Engine is temporarily disabled by Admin.")
                        }
                    } else {
                        Log.i("RideBossViewModel", "Admin enabled engine remotely. State transition: OFF -> ON")
                        _uiToastEvent.emit("Ride Boss Engine is now enabled by Admin.")
                    }
                }
            }
        }

        // Automatically clear stale payment failure/pending state when user has authoritative premium access
        viewModelScope.launch {
            currentUser.collect { user ->
                if (user != null && AccessManager.isPremiumAccessAllowed(user)) {
                    val currentPaymentStateVal = paymentState.value
                    if (currentPaymentStateVal == PaymentState.PAYMENT_FAILED ||
                        currentPaymentStateVal == PaymentState.PAYMENT_PENDING ||
                        currentPaymentStateVal == PaymentState.PAYMENT_PROCESSING
                    ) {
                        Log.i("RideBossViewModel", "Authoritative profile has active premium access. Clearing stale payment state: $currentPaymentStateVal")
                        resetPayment()
                    }
                }
            }
        }
    }

    fun onAppForegrounded() {
        viewModelScope.launch {
            historyRepository.purgeRecordsOlderThanToday(getApplication())
            appConfigRepository.fetchAppConfig()
        }
        // Do not wait for remote configuration before refreshing the current session.
        refreshAuthenticatedSession()
    }

    /**
     * Restores the authenticated profile independently of app-config/plan requests.
     * The same job is shared by cold-start and onResume so two concurrent requests
     * cannot race and publish different profile snapshots.
     */
    fun retryAuthenticatedSession() {
        refreshAuthenticatedSession()
    }

    private fun refreshAuthenticatedSession() {
        if (!sessionManager.isLoggedIn()) return
        if (sessionRefreshJob?.isActive == true) return

        sessionRefreshJob = viewModelScope.launch {
            Log.i("RideBossAuthStartup", "SESSION_RESTORE_BEGIN")
            var attempt = 0
            var result: Result<UserProfile>
            while (true) {
                attempt += 1
                result = authRepository.refreshProfile()
                val stateAfterAttempt = authRepository.authStateValue
                val terminalAuthState = stateAfterAttempt is AuthState.DeviceUnauthorized ||
                    stateAfterAttempt is AuthState.AccountLocked

                if (result.isSuccess || terminalAuthState ||
                    !sessionManager.isLoggedIn() || attempt >= 3
                ) {
                    break
                }

                // Retry transient network/backend wake-up failures in the same open app.
                // Never retry authoritative device/account rejection.
                Log.w("RideBossAuthStartup", "SESSION_RESTORE_RETRY attempt=$attempt")
                delay(1_500L * attempt)
            }

            if (result.isSuccess) {
                val profile = result.getOrThrow()
                _currentUser.value = profile
                _authState.value = AuthState.LoggedIn(profile)
                Log.i("RideBossAuthStartup", "SESSION_PROFILE_READY")

                // Membership remains authoritative but is not needed to choose the first
                // screen. Refresh it asynchronously against this exact account session.
                viewModelScope.launch {
                    authRepository.syncLiveMembership(profile.userId)
                        .onFailure {
                            Log.w("RideBossAuthStartup", "BACKGROUND_MEMBERSHIP_SYNC_FAILED", it)
                        }
                }
            } else {
                // Preserve cached user and repository decisions; a transient outage must not
                // erase a usable local session or force the driver to close/reopen the app.
                _currentUser.value = authRepository.currentUserValue
                val repositoryState = authRepository.authStateValue
                _authState.value = if (
                    repositoryState is AuthState.SigningIn ||
                    repositoryState is AuthState.AuthError
                ) {
                    AuthState.AuthError(
                        "Ride Boss couldn't load your session. Check your internet connection and tap Retry."
                    )
                } else {
                    repositoryState
                }
                Log.w(
                    "RideBossAuthStartup",
                    "SESSION_RESTORE_FAILED after $attempt attempts: ${result.exceptionOrNull()?.javaClass?.simpleName ?: "Unknown"}"
                )
            }

            if (authRepository.authStateValue is AuthState.LoggedIn) {
                userDataSyncRepository.restoreOrSeedCurrentUser()
                    .onFailure { Log.w("RideBossViewModel", "User data sync unavailable during session restore", it) }
                refreshFreeTrialStatusInternal()
            }
        }
    }

    fun updateDriverPreferences(vehicleType: VehicleType, platforms: Set<com.example.model.RidePlatform>) {
        authRepository.updateDriverPreferences(vehicleType, platforms)
        _currentUser.value = authRepository.currentUserValue
        viewModelScope.launch {
            _uiToastEvent.emit("Driver profile updated: ${vehicleType.displayName}")
        }
    }

    fun updateDriverProfile(
        name: String? = null,
        mobileNumber: String? = null,
        vehicleType: VehicleType? = null,
        state: String? = null,
        onSuccess: ((UserProfile) -> Unit)? = null
    ) {
        if (_driverProfileSaveState.value.isSaving) return
        _driverProfileSaveState.value = DriverProfileSaveUiState(isSaving = true)

        viewModelScope.launch {
            val result = authRepository.updateDriverProfile(
                name = name,
                mobileNumber = mobileNumber,
                vehicleType = vehicleType,
                state = state
            )
            if (result.isSuccess) {
                val updated = result.getOrThrow()
                // Publish the exact backend-confirmed profile before invoking navigation.
                _currentUser.value = updated
                _authState.value = AuthState.LoggedIn(updated)
                _driverProfileSaveState.value = DriverProfileSaveUiState()
                _uiToastEvent.emit("Driver profile saved successfully")
                onSuccess?.invoke(updated)
            } else {
                val message = result.exceptionOrNull()?.message
                    ?: "Couldn't save your driver profile. Please try again."
                _driverProfileSaveState.value = DriverProfileSaveUiState(
                    isSaving = false,
                    errorMessage = message
                )
                _uiToastEvent.emit(message)
            }
        }
    }

    fun signInWithGoogle(
        context: Context? = null,
        devMockToken: String? = null,
        onSuccess: ((UserProfile) -> Unit)? = null
    ) {
        if (_signInUiState.value.isSigningIn) return
        _signInUiState.value = SignInUiState(isSigningIn = true)

        viewModelScope.launch {
            val result: Result<UserProfile> = try {
                authRepository.signInWithGoogle(context, devMockToken)
            } catch (error: Exception) {
                Result.failure(error)
            }

            if (result.isSuccess) {
                val signedInProfile = result.getOrThrow()
                _currentUser.value = signedInProfile
                _authState.value = AuthState.LoggedIn(signedInProfile)
                _signInUiState.value = SignInUiState()
                _uiToastEvent.emit("Signed in successfully as ${signedInProfile.displayName}")
                onSuccess?.invoke(signedInProfile)

                // Restore user data and membership only after the login screen has navigated.
                viewModelScope.launch {
                    userDataSyncRepository.restoreOrSeedCurrentUser()
                        .onFailure { Log.w("RideBossViewModel", "User data restore unavailable after sign-in", it) }
                    authRepository.syncLiveMembership()
                        .onFailure { Log.w("RideBossViewModel", "Live membership sync unavailable after sign-in", it) }
                    val refreshedProfile = authRepository.currentUserValue
                    if (refreshedProfile != null) {
                        _currentUser.value = refreshedProfile
                        _authState.value = AuthState.LoggedIn(refreshedProfile)
                    }
                    refreshFreeTrialStatusInternal()
                }
            } else {
                val errorMsg = result.exceptionOrNull()?.message
                    ?.takeIf { it.isNotBlank() }
                    ?: "Google Sign-In couldn't finish. Please try again."
                _signInUiState.value = SignInUiState(
                    isSigningIn = false,
                    errorMessage = errorMsg
                )
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            preferencesRepository.setRideBossRunning(false)
            authRepository.signOut()
            _freeTrialUiState.value = FreeTrialUiState()
            _uiToastEvent.emit("Signed out")
        }
    }

    fun switchGoogleAccount(context: Context, onComplete: (() -> Unit)? = null) {
        viewModelScope.launch {
            preferencesRepository.setRideBossRunning(false)
            authRepository.switchGoogleAccount(context)
            _freeTrialUiState.value = FreeTrialUiState()
            _uiToastEvent.emit("Choose another Google account")
            onComplete?.invoke()
        }
    }

    fun selectPlanForPayment(plan: MembershipPlan) {
        _selectedPlanForPayment.value = plan
    }

    private suspend fun refreshFreeTrialStatusInternal(showError: Boolean = false): Result<FreeTrialStatusDto> {
        _freeTrialUiState.value = _freeTrialUiState.value.copy(
            isLoading = true,
            errorMessage = null
        )
        val result = freeTrialRepository.fetchStatus()
        if (result.isSuccess) {
            val status = result.getOrThrow()
            _freeTrialUiState.value = FreeTrialUiState(
                status = status,
                isLoading = false,
                isStarting = false,
                errorMessage = null,
                syncedElapsedRealtime = if (status.active) SystemClock.elapsedRealtime() else null
            )
        } else {
            val message = result.exceptionOrNull()?.message ?: "Could not load Free Trial status."
            _freeTrialUiState.value = _freeTrialUiState.value.copy(
                isLoading = false,
                isStarting = false,
                errorMessage = message
            )
            if (showError) {
                _uiToastEvent.emit(message)
            }
        }
        return result
    }

    fun refreshFreeTrialStatus() {
        if (!sessionManager.isLoggedIn()) return
        viewModelScope.launch {
            refreshFreeTrialStatusInternal()
        }
    }

    fun startFreeTrial() {
        if (!sessionManager.isLoggedIn() || _freeTrialUiState.value.isStarting) return

        viewModelScope.launch {
            _freeTrialUiState.value = _freeTrialUiState.value.copy(
                isStarting = true,
                errorMessage = null
            )

            val startResult = freeTrialRepository.startTrial()
            if (startResult.isSuccess) {
                val status = startResult.getOrThrow()
                _freeTrialUiState.value = FreeTrialUiState(
                    status = status,
                    isLoading = false,
                    isStarting = false,
                    errorMessage = null,
                    syncedElapsedRealtime = if (status.active) SystemClock.elapsedRealtime() else null
                )
                authRepository.syncLiveMembership()
                refreshFreeTrialStatusInternal()
                _uiToastEvent.emit(
                    if (status.alreadyStarted) "Free Trial is already active or has already been used."
                    else "1 Day Free Trial activated."
                )
                return@launch
            }

            // If the activation request timed out after the backend committed, an authoritative
            // status retry recovers the original claim instead of ever starting/extending again.
            val recovery = freeTrialRepository.fetchStatus()
            if (recovery.isSuccess) {
                val recovered = recovery.getOrThrow()
                _freeTrialUiState.value = FreeTrialUiState(
                    status = recovered,
                    isLoading = false,
                    isStarting = false,
                    errorMessage = null,
                    syncedElapsedRealtime = if (recovered.active) SystemClock.elapsedRealtime() else null
                )
                if (recovered.claimed) {
                    authRepository.syncLiveMembership()
                    _uiToastEvent.emit(
                        if (recovered.active) "Free Trial is active."
                        else "Free Trial has already been used."
                    )
                    return@launch
                }
            }

            val message = startResult.exceptionOrNull()?.message ?: "Free Trial could not be started."
            _freeTrialUiState.value = _freeTrialUiState.value.copy(
                isLoading = false,
                isStarting = false,
                errorMessage = message
            )
            _uiToastEvent.emit(message)
        }
    }


    fun simulateMockOrder(
        platform: RidePlatform,
        fareInRupees: Float,
        pickupDistanceKm: Float?,
        dropDistanceKm: Float?,
        pickupArea: String,
        dropArea: String,
        isBundleOrder: Boolean = false
    ) {
        val user = getCurrentUser()
        if (user?.adminRole.isNullOrBlank()) {
            viewModelScope.launch {
                _uiToastEvent.emit("Mock Order Simulator is available to Admin only.")
            }
            return
        }

        viewModelScope.launch {
            val requestedRunning = isRideBossRunning.value
            val health = runtimeHealth.value
            if (!requestedRunning || health != RuntimeHealth.HEALTHY) {
                val stateLabel = when {
                    !requestedRunning -> "Ride Boss is OFF"
                    else -> "Ride Boss runtime is ${health.label}"
                }
                _uiToastEvent.emit("Mock order not run: $stateLabel. Turn Ride Boss ON and wait for RUNNING.")
                return@launch
            }

            val input = RideRuleInput(
                platform = platform,
                fareInRupees = fareInRupees.coerceAtLeast(0f),
                pickupDistanceKm = pickupDistanceKm?.coerceAtLeast(0f),
                pickupArea = pickupArea.trim(),
                dropDistanceKm = dropDistanceKm?.coerceAtLeast(0f),
                dropArea = dropArea.trim(),
                bookingId = "MOCK-${System.currentTimeMillis()}",
                isBundleOrder = isBundleOrder
            )

            val result = RideRuleEngine().evaluateRide(
                input = input,
                filterConfig = preferencesRepository.filterConfig.first(),
                noGoAreas = areaRepository.noGoAreas.first(),
                goToGroups = areaRepository.goToGroups.first()
            )

            historyRepository.recordMockSimulation(input, result)

            val overlayManager = RideOverlayManager.getInstance().also {
                it.attachContext(getApplication<Application>().applicationContext)
            }

            if (result.decision == com.example.model.RuleDecision.ACCEPT) {
                overlayManager.showOfferPopup(
                    ride = input,
                    result = result,
                    autoDismissSeconds = 300,
                    isMockSimulation = true
                )
            } else {
                overlayManager.showBadRideAlert(
                    orderId = input.bookingId,
                    title = "MOCK • Ride Ignored",
                    reason = result.reason
                )
            }

            _mockOrderSimulation.value = MockOrderSimulationResult(input, result)
        }
    }

    fun clearMockOrderSimulation() {
        _mockOrderSimulation.value = null
    }

    private suspend fun createAuthoritativePaymentOrder(
        plan: MembershipPlan
    ): Result<com.example.model.PaymentTransaction> {
        val resolvedPlan = planRepository.resolvePlanForCheckout(plan)
            .getOrElse { return Result.failure(it) }

        _selectedPlanForPayment.value = resolvedPlan
        return paymentRepository.createPaymentOrder(resolvedPlan)
    }

    fun initiatePayment(plan: MembershipPlan, context: Context? = null) {
        viewModelScope.launch {
            val orderResult = createAuthoritativePaymentOrder(plan)
            if (orderResult.isSuccess) {
                val transaction = orderResult.getOrNull()!!
                paymentRepository.initiatePhonePeUpiPayment(transaction, context)
            } else {
                paymentRepository.markPaymentFailed(
                    orderResult.exceptionOrNull()?.message
                        ?: "Could not create payment order."
                )
                _uiToastEvent.emit("Could not create payment order. Please try again.")
            }
        }
    }

    fun verifyCurrentPayment() {
        val orderId = currentTransaction.value?.orderId ?: "RB_ORD_${System.currentTimeMillis()}"
        viewModelScope.launch {
            val res = paymentRepository.verifyPaymentStatus(orderId)
            if (res.isSuccess) {
                val txn = res.getOrNull()
                if (txn?.status == com.example.model.TransactionStatus.SUCCESS || txn?.status == com.example.model.TransactionStatus.SUCCESSFUL || txn?.status == com.example.model.TransactionStatus.APPROVED) {
                    authRepository.refreshProfile()
                    _uiToastEvent.emit("Payment Verified! Membership Activated.")
                } else if (txn?.status == com.example.model.TransactionStatus.FAILED) {
                    _uiToastEvent.emit("Payment was not successful.")
                } else {
                    _uiToastEvent.emit("Payment submitted. Waiting for Admin verification.")
                }
            } else {
                _uiToastEvent.emit("Payment verification check failed.")
            }
        }
    }

    fun pollPaymentStatus() {
        val orderId = currentTransaction.value?.orderId ?: return
        viewModelScope.launch {
            paymentRepository.pollPaymentStatusUntilResolved(orderId)
        }
    }

    fun submitUtr(utr: String) {
        val orderId = currentTransaction.value?.orderId ?: return
        viewModelScope.launch {
            val result = paymentRepository.submitUtr(orderId, utr)
            if (result.isSuccess) {
                _uiToastEvent.emit("UTR submitted for Admin verification!")
            } else {
                val error = result.exceptionOrNull()?.message ?: "Failed to submit UTR"
                _uiToastEvent.emit(error)
            }
        }
    }

    fun markPaymentExpired(orderId: String) {
        paymentRepository.markPaymentExpired(orderId)
    }

    fun ensurePaymentOrderCreated(plan: MembershipPlan) {
        if (_selectedPlanForPayment.value?.id != plan.id) {
            _selectedPlanForPayment.value = plan
        }

        val existing = currentTransaction.value
        if (
            existing != null &&
            existing.planId == plan.id &&
            existing.status == com.example.model.TransactionStatus.PENDING &&
            existing.expiresAt > System.currentTimeMillis()
        ) {
            return
        }

        viewModelScope.launch {
            val orderResult = createAuthoritativePaymentOrder(plan)
            if (orderResult.isFailure) {
                paymentRepository.markPaymentFailed(
                    orderResult.exceptionOrNull()?.message
                        ?: "Could not create payment order."
                )
                _uiToastEvent.emit("Could not create payment order. Please try again.")
            }
        }
    }

    fun generateNewPaymentQr(plan: MembershipPlan? = null) {
        val targetPlan = plan ?: _selectedPlanForPayment.value ?: return
        viewModelScope.launch {
            val orderResult = createAuthoritativePaymentOrder(targetPlan)
            if (orderResult.isSuccess) {
                _uiToastEvent.emit("New 5:00 min UPI QR generated.")
            } else {
                paymentRepository.markPaymentFailed(
                    orderResult.exceptionOrNull()?.message
                        ?: "Failed to generate new payment QR."
                )
                _uiToastEvent.emit("Failed to generate new payment QR.")
            }
        }
    }

    fun resetPayment() {
        paymentRepository.resetPaymentState()
        _selectedPlanForPayment.value = null
    }

    fun getCurrentUser(): UserProfile? = authRepository.currentUserValue ?: currentUser.value

    fun startRideBossService(
        context: Context,
        onMissingPermission: (MissingPermissionType) -> Unit
    ): Boolean {
        // 1. Authenticated user & membership check
        val user = getCurrentUser()
        if (user == null || !AccessManager.isPremiumAccessAllowed(user)) {
            val reason = if (user == null) "Sign in with Google to continue." else AccessManager.getAccessDenialReason(user)
            viewModelScope.launch { _uiToastEvent.emit(reason) }
            return false
        }

        // 2. Admin Engine Enabled check
        if (!appConfig.value.engineEnabled) {
            viewModelScope.launch {
                _uiToastEvent.emit("Ride Boss Engine is temporarily disabled by Admin.")
            }
            return false
        }

        // 3. Permission checks (Accessibility, Overlay, Notification).
        // An enabled service can still be awaiting Android's asynchronous binding callback.
        // Avoid briefly reporting ACCESSIBILITY REQUIRED for that legitimate startup window.
        com.example.service.RideRuntime.health.accessibilityPermission(
            PermissionUtils.isAccessibilityServiceEnabled(context)
        )
        val missingPermission = PermissionUtils.getFirstMissingPermission(context)
        if (missingPermission != null) {
            onMissingPermission(missingPermission)
            return false
        }

        // 4. Safe service launch
        return try {
            viewModelScope.launch {
                try {
                    preferencesRepository.setRideBossRunning(true)
                    if (RideBossForegroundService.startMonitoring(context)) {
                        _uiToastEvent.emit("Starting Ride Boss")
                        startEngineMonitoring(context.applicationContext)
                    } else {
                        com.example.service.RideRuntime.health.recovering()
                        _uiToastEvent.emit("Could not start service. Check permissions and retry.")
                    }
                } catch (e: Exception) {
                    com.example.service.RideRuntime.health.recovering()
                    _uiToastEvent.emit("Could not start Ride Boss")
                }
            }
            true
        } catch (e: Exception) {
            Log.e("RideBossViewModel", "Crash prevented when starting Ride Boss service", e)
            viewModelScope.launch {
                preferencesRepository.setRideBossRunning(false)
                _uiToastEvent.emit("Could not start Ride Boss: ${e.localizedMessage ?: "Unknown error"}")
            }
            false
        }
    }

    fun stopRideBossService(context: Context, customMessage: String? = null) {
        com.example.service.RideRuntime.health.request(false)
        engineMonitoringJob?.cancel()
        engineMonitoringJob = null
        try {
            RideBossForegroundService.stopMonitoring(context)
        } catch (e: Exception) {
            Log.e("RideBossViewModel", "Error stopping Ride Boss service", e)
        }
        viewModelScope.launch {
            preferencesRepository.setRideBossRunning(false)
            _uiToastEvent.emit(customMessage ?: "Ride Boss stopped")
        }
    }

    fun toggleRideBoss(
        context: Context,
        onMissingPermission: (MissingPermissionType) -> Unit
    ) {
        if (isRideBossRunning.value || RideBossForegroundService.isRunning) {
            stopRideBossService(context)
        } else {
            // Trigger remote config sync asynchronously without blocking UI
            viewModelScope.launch {
                appConfigRepository.fetchAppConfig()
            }
            startRideBossService(context, onMissingPermission)
        }
    }

    private fun startEngineMonitoring(context: Context) {
        engineMonitoringJob?.cancel()
        engineMonitoringJob = viewModelScope.launch {
            while (isActive && (isRideBossRunning.value || RideBossForegroundService.isRunning)) {
                delay(30_000L) // 30 seconds low-frequency check
                try {
                    val result = appConfigRepository.fetchAppConfig()
                    if (result.isSuccess) {
                        val config = result.getOrNull()
                        if (config != null && !config.engineEnabled) {
                            Log.w("RideBossViewModel", "Admin disabled engine. Stopping running service.")
                            stopRideBossService(context, "Ride Boss Engine is temporarily disabled by Admin.")
                            break
                        }
                    }
                } catch (e: Exception) {
                    Log.w("RideBossViewModel", "Failed to refresh app config during monitoring", e)
                }
            }
        }
    }

    fun openPermissionSettings(context: Context, type: MissingPermissionType) {
        PermissionUtils.openPermissionSettings(context, type)
    }

    fun toggleRideBossService(onNativeRequiredPrompt: (String) -> Unit) {
        // Fallback backward-compatible method
        val context = getApplication<Application>().applicationContext
        toggleRideBoss(context) { type ->
            onNativeRequiredPrompt("${type.title}: ${type.description}")
        }
    }

    fun setTutorialCompleted(completed: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setTutorialCompleted(completed)
            userDataSyncRepository.markDirtyAndBackup()
                .onFailure { Log.w("RideBossViewModel", "Could not back up tutorial preference", it) }
        }
    }

    fun setSoundAlertsEnabled(enabled: Boolean, onApplied: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            try {
                preferencesRepository.setSoundAlertsEnabled(enabled)
                onApplied(true)
                userDataSyncRepository.markDirtyAndBackup()
                    .onFailure { Log.w("RideBossViewModel", "Could not back up sound preference", it) }
            } catch (error: Exception) {
                Log.w("RideBossViewModel", "Could not save sound preference", error)
                onApplied(false)
            }
        }
    }

    fun requestUserDataBackup() {
        viewModelScope.launch {
            userDataSyncRepository.markDirtyAndBackup()
                .onFailure { Log.w("RideBossViewModel", "Could not back up Ride Boss user data", it) }
        }
    }

    fun setAccountStateForTesting(status: AccountStatus) {
        authRepository.setAccountStatusForTesting(status)
        viewModelScope.launch {
            _uiToastEvent.emit("Account status set to ${status.displayName} for testing")
        }
    }

    fun setUserForTesting(user: UserProfile?) {
        authRepository.setUserForTesting(user)
    }

    fun setAppConfigForTesting(config: AppConfigDto) {
        appConfigRepository.setConfigForTesting(config)
    }
}
