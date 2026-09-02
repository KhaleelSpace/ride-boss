package com.example.service

import com.example.database.RideHistoryEntity
import com.example.model.GoToGroup
import com.example.model.NoGoArea
import com.example.model.RideFilterConfig
import com.example.model.RidePopupData
import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import com.example.model.RuleDecision
import com.example.model.UserProfile
import com.example.platform.RideOfferDetector
import com.example.repository.AreaRepository
import com.example.repository.AuthRepository
import com.example.repository.RideHistoryRepository
import com.example.repository.RidePreferencesRepository
import com.example.rules.AccessManager
import com.example.rules.RideRuleEngine
import kotlinx.coroutines.flow.first

data class RideProcessingResult(
    val offer: RideRuleInput,
    val ruleResult: RideRuleResult,
    val historyEntity: RideHistoryEntity?,
    val isAccessAllowed: Boolean,
    val accessDenialReason: String? = null,
    val popupData: RidePopupData? = null,
    val actionExecuted: Boolean = false
)

/**
 * Central modular coordinator connecting Offer Detection, Access Control,
 * Rule Engine Evaluation, History/Screenshot Audit, and Floating Overlay Popup.
 */
class RideProcessingCoordinator(
    private val ruleEngine: RideRuleEngine = RideRuleEngine(),
    private val offerDetector: RideOfferDetector = RideOfferDetector(),
    private val preferencesRepository: RidePreferencesRepository,
    private val areaRepository: AreaRepository,
    private val historyRepository: RideHistoryRepository,
    private val authRepository: AuthRepository,
    private val overlayManager: RideOverlayManager = RideOverlayManager(),
    private val screenshotHook: ScreenshotAuditHook = DefaultScreenshotAuditHook()
) {
    private val historyHook = RideHistoryHook(historyRepository, screenshotHook)

    suspend fun processOffer(
        offer: RideRuleInput,
        overrideUser: UserProfile? = null
    ): RideProcessingResult {
        // 1. Authoritative Access Gate Check
        val currentUser = overrideUser ?: authRepository.currentUserValue ?: authRepository.currentUser.first()
        val isAllowed = currentUser != null && AccessManager.isPremiumAccessAllowed(currentUser)
        val denialReason = if (!isAllowed) {
            if (currentUser == null) "Sign in with Google to evaluate ride offers."
            else AccessManager.getAccessDenialReason(currentUser)
        } else null

        if (!isAllowed) {
            val lockedResult = RideRuleResult(
                decision = RuleDecision.IGNORE,
                reason = denialReason ?: "Access Restricted",
                appliedRule = "ACCESS_GATE_LOCKED_RULE",
                processingTimeMs = 0L
            )
            val historyEntity = historyHook.recordEvaluatedRide(offer, lockedResult, actionExecuted = false)
            return RideProcessingResult(
                offer = offer,
                ruleResult = lockedResult,
                historyEntity = historyEntity,
                isAccessAllowed = false,
                accessDenialReason = denialReason
            )
        }

        // 2. Fetch Active Filter Configuration & Rules
        val filterConfig: RideFilterConfig = preferencesRepository.filterConfig.first()
        val noGoAreas: List<NoGoArea> = areaRepository.noGoAreas.first()
        val goToGroups: List<GoToGroup> = areaRepository.goToGroups.first()

        // 3. Evaluate Rule Engine Deterministically
        val ruleResult = ruleEngine.evaluateRide(
            input = offer,
            filterConfig = filterConfig,
            noGoAreas = noGoAreas,
            goToGroups = goToGroups
        )

        // 4. Trigger Overlay Popup & Safe Action Hook
        var actionSuccess = false
        if (ruleResult.decision == RuleDecision.ACCEPT) {
            overlayManager.showOfferPopup(offer, ruleResult, autoDismissSeconds = 60)
            val adapter = offerDetector.getAdapterForPlatform(offer.platform) ?: offerDetector.getAdapterForPackage(offer.platform.name)
            actionSuccess = adapter?.performAccept(offer.bookingId ?: "") ?: false
        } else if (ruleResult.decision == RuleDecision.REJECT) {
            val adapter = offerDetector.getAdapterForPlatform(offer.platform) ?: offerDetector.getAdapterForPackage(offer.platform.name)
            actionSuccess = adapter?.performReject(offer.bookingId ?: "") ?: false
        }

        // 5. Save to Local Room Database with Audit Metadata
        val historyEntity = historyHook.recordEvaluatedRide(offer, ruleResult, actionExecuted = actionSuccess)

        return RideProcessingResult(
            offer = offer,
            ruleResult = ruleResult,
            historyEntity = historyEntity,
            isAccessAllowed = true,
            popupData = overlayManager.activePopup.value,
            actionExecuted = actionSuccess
        )
    }

    suspend fun processRawAccessibilityOffer(
        packageName: String,
        nodeTexts: List<String>,
        overrideUser: UserProfile? = null
    ): RideProcessingResult? {
        val detectedOffer = offerDetector.detectOffer(packageName, nodeTexts) ?: return null
        return processOffer(detectedOffer, overrideUser)
    }
}
