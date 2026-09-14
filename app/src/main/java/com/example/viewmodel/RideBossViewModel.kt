package com.example.viewmodel
import com.example.service.recoverRuntimeFlow

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.database.RideBossDatabase
import com.example.model.AccountStatus
import com.example.model.MembershipPlan
import com.example.model.PaymentState
import com.example.model.PaymentTransaction
import com.example.model.RideDashboardStats
import com.example.model.UserProfile
import com.example.model.VehicleType
import com.example.network.NetworkClient
import com.example.network.SessionManager
import com.example.network.model.AnnouncementDto
import com.example.network.model.AppConfigDto
import com.example.payment.PaymentOrderRequestGate
import com.example.repository.AppConfigRepository
import com.example.repository.AreaRepository
import com.example.repository.AuthState
import com.example.repository.AuthRepository
import com.example.repository.PhonePePaymentRepository
import com.example.repository.PlanRepository
import com.example.repository.RideHistoryRepository
import com.example.repository.RidePreferencesRepository
import com.example.rules.AccessManager
import com.example.service.MissingPermissionType
import com.example.service.PermissionUtils
import com.example.service.RideBossForegroundService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal fun paymentOrderIdForVerification(transaction: PaymentTransaction?): String? = transaction?.orderId

internal fun safePaymentFailureMessage(result: Result<*>, fallback: String): String =
    result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() } ?: fallback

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
    val historyRepository = RideHistoryRepository(db.rideHistoryDao())

    val currentUser: StateFlow<UserProfile?> = authRepository.currentUser
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val authState: StateFlow<AuthState> = authRepository.authState
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AuthState.LoggedOut)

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

    val dashboardStats: StateFlow<RideDashboardStats> = historyRepository.dashboardStats
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RideDashboardStats())

    private val _selectedPlanForPayment = MutableStateFlow<MembershipPlan?>(null)
    val selectedPlanForPayment: StateFlow<MembershipPlan?> = _selectedPlanForPayment.asStateFlow()

    private val paymentOrderRequestGate = PaymentOrderRequestGate()
    private val _isPaymentOrderCreating = MutableStateFlow(false)
    val isPaymentOrderCreating: StateFlow<Boolean> = _isPaymentOrderCreating.asStateFlow()

    private val _uiToastEvent = MutableSharedFlow<String>()
    val uiToastEvent: SharedFlow<String> = _uiToastEvent.asSharedFlow()

    private var engineMonitoringJob: Job? = null
    private var lastObservedEngineEnabled: Boolean? = null

    init {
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
        viewModelScope.launch {
            historyRepository.purgeRecordsOlderThanToday(getApplication())
        }

        viewModelScope.launch {
            appConfigRepository.fetchAppConfig()
            appConfigRepository.fetchAnnouncements()
            planRepository.fetchPlansFromBackend()

            if (sessionManager.isLoggedIn()) {
                authRepository.refreshProfile()
            }

            if (isRideBossRunning.value || RideBossForegroundService.isRunning) {
                startEngineMonitoring(getApplication())
            }
        }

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
            if (sessionManager.isLoggedIn()) {
                authRepository.refreshProfile()
                paymentRepository.refreshPaymentHistory()
            }
        }
    }

    fun updateDriverPreferences(vehicleType: VehicleType, platforms: Set<com.example.model.RidePlatform>) {
        authRepository.updateDriverPreferences(vehicleType, platforms)
        viewModelScope.launch {
            _uiToastEvent.emit("Driver profile updated: ${vehicleType.displayName}")
        }
    }

    fun updateDriverProfile(
        name: String? = null,
        mobileNumber: String? = null,
        vehicleType: VehicleType? = null,
        state: String? = null,
        onSuccess: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            val result = authRepository.updateDriverProfile(
                name = name,
                mobileNumber = mobileNumber,
                vehicleType = vehicleType,
                state = state
            )
            if (result.isSuccess) {
                _uiToastEvent.emit("Driver profile saved successfully")
                onSuccess?.invoke()
            } else {
                _uiToastEvent.emit("Profile saved locally")
                onSuccess?.invoke()
            }
        }
    }

    fun signInWithGoogle(context: Context? = null, devMockToken: String? = null, onSuccess: (() -> Unit)? = null) {
        viewModelScope.launch {
            val result = authRepository.signInWithGoogle(context, devMockToken)
            if (result.isSuccess) {
                val profile = result.getOrNull()
                _uiToastEvent.emit("Signed in successfully as ${profile?.displayName}")
                onSuccess?.invoke()
            } else {
                val errorMsg = result.exceptionOrNull()?.message ?: "Sign in failed"
                _uiToastEvent.emit(errorMsg)
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            preferencesRepository.setRideBossRunning(false)
            authRepository.signOut()
            _uiToastEvent.emit("Signed out")
        }
    }

    fun selectPlanForPayment(plan: MembershipPlan) {
        paymentOrderRequestGate.selectPlan(plan.id)
        _selectedPlanForPayment.value = plan
    }

    private fun launchPaymentOrderRequest(
        plan: MembershipPlan,
        successMessage: String?,
        failureMessage: String,
        forceNewCheckout: Boolean = false
    ): Boolean {
        paymentOrderRequestGate.selectPlan(plan.id)
        val requestToken = paymentOrderRequestGate.tryAcquire(
            planId = plan.id,
            forceNewCheckout = forceNewCheckout
        ) ?: return false
        _isPaymentOrderCreating.value = true

        val job = viewModelScope.launch {
            try {
                val orderResult = paymentRepository.createPaymentOrder(
                    plan = plan,
                    idempotencyKey = requestToken.idempotencyKey
                ) {
                    paymentOrderRequestGate.isCurrent(requestToken) &&
                        _selectedPlanForPayment.value?.id == plan.id
                }
                val stillCurrent = paymentOrderRequestGate.isCurrent(requestToken) &&
                    _selectedPlanForPayment.value?.id == plan.id

                if (stillCurrent) {
                    if (orderResult.isSuccess) {
                        if (!successMessage.isNullOrBlank()) {
                            _uiToastEvent.emit(successMessage)
                        }
                    } else {
                        _uiToastEvent.emit(
                            safePaymentFailureMessage(orderResult, failureMessage)
                        )
                    }
                }
            } finally {
                if (paymentOrderRequestGate.release(requestToken)) {
                    _isPaymentOrderCreating.value = false
                    val desiredPlan = _selectedPlanForPayment.value
                    if (
                        desiredPlan != null &&
                        desiredPlan.id != requestToken.planId &&
                        currentTransaction.value?.planId != desiredPlan.id
                    ) {
                        // Latest-plan handoff only. This is not an automatic retry
                        // of a failed request for the same plan.
                        ensurePaymentOrderCreated(desiredPlan)
                    }
                }
            }
        }

        job.invokeOnCompletion {
            if (paymentOrderRequestGate.release(requestToken)) {
                _isPaymentOrderCreating.value = false
            }
        }
        return true
    }

    fun ensurePaymentOrderCreated(plan: MembershipPlan) {
        if (_selectedPlanForPayment.value?.id != plan.id) {
            selectPlanForPayment(plan)
        }
        launchPaymentOrderRequest(
            plan = plan,
            successMessage = null,
            failureMessage = "Could not create payment order. Please try again."
        )
    }

    fun initiatePayment(plan: MembershipPlan, context: Context? = null) {
        selectPlanForPayment(plan)
        launchPaymentOrderRequest(
            plan = plan,
            successMessage = null,
            failureMessage = "Could not create payment order. Please try again."
        )
    }

    fun verifyCurrentPayment() {
        val orderId = paymentOrderIdForVerification(currentTransaction.value)
        if (orderId == null) {
            viewModelScope.launch {
                _uiToastEvent.emit("No payment order is available to verify. Please create a payment order first.")
            }
            return
        }

        viewModelScope.launch {
            val res = paymentRepository.verifyPaymentStatus(orderId)
            if (res.isSuccess) {
                val txn = res.getOrNull()
                if (txn?.status == com.example.model.TransactionStatus.SUCCESS || txn?.status == com.example.model.TransactionStatus.SUCCESSFUL || txn?.status == com.example.model.TransactionStatus.APPROVED) {
                    authRepository.refreshProfile()
                    _uiToastEvent.emit("Payment Verified! Membership Activated.")
                } else if (txn?.status == com.example.model.TransactionStatus.FAILED) {
                    _uiToastEvent.emit(txn.failureReason ?: "Payment was not successful.")
                } else {
                    _uiToastEvent.emit("Payment submitted. Waiting for Admin verification.")
                }
            } else {
                _uiToastEvent.emit(
                    safePaymentFailureMessage(res, "Payment verification check failed.")
                )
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

    fun generateNewPaymentQr(plan: MembershipPlan? = null) {
        val targetPlan = plan ?: _selectedPlanForPayment.value ?: return
        if (_selectedPlanForPayment.value?.id != targetPlan.id) {
            selectPlanForPayment(targetPlan)
        }
        launchPaymentOrderRequest(
            plan = targetPlan,
            successMessage = "New 5:00 min UPI QR generated.",
            failureMessage = "Failed to generate new payment QR.",
            forceNewCheckout = true
        )
    }

    fun refreshPaymentHistory() {
        viewModelScope.launch {
            paymentRepository.refreshPaymentHistory()
        }
    }

    fun resetPayment() {
        paymentOrderRequestGate.clearSelection()
        paymentRepository.resetPaymentState()
        _selectedPlanForPayment.value = null
    }

    fun getCurrentUser(): UserProfile? = authRepository.currentUserValue ?: currentUser.value

    fun startRideBossService(
        context: Context,
        onMissingPermission: (MissingPermissionType) -> Unit
    ): Boolean {
        val user = getCurrentUser()
        if (user == null || !AccessManager.isPremiumAccessAllowed(user)) {
            val reason = if (user == null) "Sign in with Google to continue." else AccessManager.getAccessDenialReason(user)
            viewModelScope.launch { _uiToastEvent.emit(reason) }
            return false
        }

        if (!appConfig.value.engineEnabled) {
            viewModelScope.launch {
                _uiToastEvent.emit("Ride Boss Engine is temporarily disabled by Admin.")
            }
            return false
        }

        val missingPermission = PermissionUtils.getFirstMissingPermission(context)
        if (missingPermission != null) {
            onMissingPermission(missingPermission)
            return false
        }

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
                delay(30_000L)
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
        val context = getApplication<Application>().applicationContext
        toggleRideBoss(context) { type ->
            onNativeRequiredPrompt("${type.title}: ${type.description}")
        }
    }

    fun setTutorialCompleted(completed: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setTutorialCompleted(completed)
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
