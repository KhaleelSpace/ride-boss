package com.example.service

import com.example.model.RidePopupData
import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import com.example.model.RuleDecision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Manages the accepted/evaluated ride information popup structure.
 * Features:
 * - Observable StateFlow for Compose and Native WindowManager overlay
 * - Automatically dismisses after maximum 60 seconds (configurable)
 * - Safe close 'X' / action dismissal
 * - Computes ROI / Fare per KM
 */
class RideOverlayManager(
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + kotlinx.coroutines.SupervisorJob())
) : RideOverlayService {
    private val _activePopup = MutableStateFlow<RidePopupData?>(null)
    val activePopup: StateFlow<RidePopupData?> = _activePopup.asStateFlow()

    private var autoDismissJob: Job? = null

    override val isOverlayShowing: Boolean
        get() = _activePopup.value != null

    override fun showRideOfferOverlay(ride: RideRuleInput, result: RideRuleResult) {
        showOfferPopup(ride, result, autoDismissSeconds = 60)
    }

    fun showOfferPopup(
        ride: RideRuleInput,
        result: RideRuleResult,
        autoDismissSeconds: Int = 60
    ) {
        autoDismissJob?.cancel()

        val popupData = RidePopupData(
            bookingId = ride.bookingId ?: "BK_${System.currentTimeMillis() % 100000}",
            platform = ride.platform,
            fareInRupees = ride.fareInRupees,
            pickupDistanceKm = ride.pickupDistanceKm ?: 0f,
            dropDistanceKm = ride.dropDistanceKm ?: 0f,
            pickupArea = ride.pickupArea,
            dropArea = ride.dropArea,
            decision = result.decision,
            decisionReason = result.reason,
            appliedRule = result.appliedRule,
            matchedArea = result.matchedArea,
            createdTimestamp = System.currentTimeMillis(),
            autoDismissSeconds = autoDismissSeconds.coerceIn(5, 60)
        )

        _activePopup.value = popupData

        autoDismissJob = scope.launch {
            delay(popupData.autoDismissSeconds * 1000L)
            if (_activePopup.value?.bookingId == popupData.bookingId) {
                _activePopup.value = null
            }
        }
    }

    override fun dismissOverlay() {
        dismissPopup()
    }

    fun dismissPopup() {
        autoDismissJob?.cancel()
        _activePopup.value = null
    }
}
