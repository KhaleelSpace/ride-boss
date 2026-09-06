package com.example.service

import android.media.AudioManager
import android.media.ToneGenerator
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
import com.example.repository.AppConfigRepository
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
    private val appConfigRepository: AppConfigRepository? = null,
    private val overlayManager: RideOverlayManager = RideOverlayManager.getInstance(),
    private val screenshotHook: ScreenshotAuditHook = DefaultScreenshotAuditHook()
) {
    private val historyHook = RideHistoryHook(historyRepository, screenshotHook)

    // Action deduplication: prevents repeated clicks on identical offer booking IDs
    private val executedActionsCache = LinkedHashMap<String, Long>()
    private val actionAttemptsCache = LinkedHashMap<String, Int>()
    private val actionLock = Any()

    // Sound alert deduplication: prevents replaying chime for repeated accessibility events on same offer
    private val soundedOffersCache = LinkedHashMap<String, Long>()
    private val soundLock = Any()

    companion object {
        const val ACTION_COOLDOWN_MS = 10_000L

        fun sanitizeLocation(rawLocation: String?): String {
            if (rawLocation.isNullOrBlank()) return "Not available"
            val trimmed = rawLocation.trim()
            val lower = trimmed.lowercase()

            val invalidExactWords = setOf(
                "orders", "order", "off", "on", "off duty", "on duty", "home", "services",
                "go to", "wallet", "earnings", "today's earnings", "todays earnings", "today earnings",
                "google map", "google", "map", "navigation", "go to pickup", "go to pickup zone",
                "pickup zone", "send message to customer", "message customer", "arrived", "reach pickup",
                "customer added", "extra from customer", "low balance", "wallet balance is low",
                "searching for orders", "take action now", "completed orders", "blue performance",
                "know more", "surge", "unknown", "drop area", "pickup area", "destination",
                "pickup location", "drop location", "not available",
                "overview", "pay now", "map marker", "performance icon", "image", "drag handle",
                "orders cancelled", "order cancelled"
            )

            if (invalidExactWords.contains(lower)) return "Not available"
            if (lower.contains("today's earnings") || lower.contains("todays earnings") || lower.contains("orders cancelled")) return "Not available"
            if (Regex("""^[0-9]+\s*orders?(?:\s*cancelled|\s*completed)?$""", RegexOption.IGNORE_CASE).matches(lower)) return "Not available"
            if (Regex("""^[0-9]+/[0-9]+\s*completed\s*orders?$""", RegexOption.IGNORE_CASE).matches(lower)) return "Not available"
            if (Regex("""^go\s+on-?duty.*""", RegexOption.IGNORE_CASE).matches(lower)) return "Not available"
            if (Regex("""^searching\s+for.*""", RegexOption.IGNORE_CASE).matches(lower)) return "Not available"

            val parts = trimmed.split(Regex("""\s*[—–-]\s*""")).map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.isNotEmpty() && parts.all { part ->
                invalidExactWords.contains(part.lowercase()) || Regex("""^[0-9]+\s*orders?$""", RegexOption.IGNORE_CASE).matches(part)
            }) {
                return "Not available"
            }

            val cleanParts = trimmed.split(Regex("""\s*[—–]\s*"""))
                .map { it.trim() }
                .filter { part ->
                    val pLower = part.lowercase()
                    !invalidExactWords.contains(pLower) && !Regex("""^[0-9]+\s*orders?$""", RegexOption.IGNORE_CASE).matches(pLower)
                }

            return if (cleanParts.isNotEmpty()) cleanParts.joinToString(" — ") else "Not available"
        }
    }

    fun hasRecentlyExecutedAction(bookingId: String?, now: Long = System.currentTimeMillis()): Boolean {
        if (bookingId.isNullOrBlank()) return false
        synchronized(actionLock) {
            val iterator = executedActionsCache.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (now - entry.value > 60_000L) {
                    iterator.remove()
                }
            }
            val lastTime = executedActionsCache[bookingId]
            return lastTime != null && (now - lastTime) < ACTION_COOLDOWN_MS
        }
    }

    fun markActionExecuted(bookingId: String?, now: Long = System.currentTimeMillis()) {
        if (bookingId.isNullOrBlank()) return
        synchronized(actionLock) {
            executedActionsCache[bookingId] = now
        }
    }

    fun clearExecutedActionsForTesting() {
        synchronized(actionLock) {
            executedActionsCache.clear()
            actionAttemptsCache.clear()
        }
    }

    private fun hasRecentlySoundedOffer(signature: String, now: Long = System.currentTimeMillis()): Boolean {
        synchronized(soundLock) {
            val iterator = soundedOffersCache.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (now - entry.value > 60_000L) {
                    iterator.remove()
                }
            }
            val lastTime = soundedOffersCache[signature]
            return lastTime != null && (now - lastTime) < ACTION_COOLDOWN_MS
        }
    }

    private fun markOfferSounded(signature: String, now: Long = System.currentTimeMillis()) {
        synchronized(soundLock) {
            soundedOffersCache[signature] = now
        }
    }

    fun clearSoundedOffersForTesting() {
        synchronized(soundLock) {
            soundedOffersCache.clear()
        }
    }

    private fun playDecisionChime() {
        try {
            // Uses built-in Android ToneGenerator on STREAM_NOTIFICATION.
            // Respects device ringer mode, silent mode, and Do Not Disturb (DND).
            val toneGen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            toneGen.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
            // Release after short delay
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                try {
                    toneGen.release()
                } catch (_: Exception) {
                }
            }, 300)
        } catch (_: Exception) {
        }
    }

    fun isPopupPauseActive(): Boolean = overlayManager.isProcessingPaused

    fun clearPopupPause() {
        overlayManager.dismissPopup()
    }

    fun getOverlayManager(): RideOverlayManager = overlayManager

    suspend fun processOffer(
        offer: RideRuleInput,
        rootNode: Any? = null,
        overrideUser: UserProfile? = null,
        overrideEngineEnabled: Boolean? = null,
        overrideBossRunning: Boolean? = null,
        customScreenshotRef: String? = null
    ): RideProcessingResult {
        // 0. Ride Boss Running Gate Check (STOP clears any stale popup/pause)
        val isBossRunning = overrideBossRunning ?: (preferencesRepository.isRideBossRunning.first() || RideBossForegroundService.isRunning || RidePreferencesRepository.isRideBossRunningFast)
        if (!isBossRunning) {
            clearPopupPause()
            val stoppedResult = RideRuleResult(
                decision = RuleDecision.IGNORE,
                reason = "Ride Boss monitoring is paused.",
                appliedRule = "RIDE_BOSS_PAUSED_RULE",
                processingTimeMs = 0L
            )
            return RideProcessingResult(
                offer = offer,
                ruleResult = stoppedResult,
                historyEntity = null,
                isAccessAllowed = false,
                accessDenialReason = "Ride Boss monitoring is paused."
            )
        }

        // 1. Popup Pause Gate Check: Pauses processing only when a real visible popup is active
        if (overlayManager.isProcessingPaused) {
            val pausedResult = RideRuleResult(
                decision = RuleDecision.IGNORE,
                reason = "Processing paused: 5-minute popup active.",
                appliedRule = "POPUP_PAUSE_GATE_RULE",
                processingTimeMs = 0L
            )
            return RideProcessingResult(
                offer = offer,
                ruleResult = pausedResult,
                historyEntity = null,
                isAccessAllowed = true,
                accessDenialReason = "PAUSED"
            )
        }

        // 1. Authoritative Access Gate Check (Google Auth, Device Binding, Active/Lifetime Membership)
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
            return RideProcessingResult(
                offer = offer,
                ruleResult = lockedResult,
                historyEntity = null,
                isAccessAllowed = false,
                accessDenialReason = denialReason
            )
        }

        // 2. Admin Engine Remote ON/OFF Gate Check
        val isEngineEnabled = overrideEngineEnabled ?: (appConfigRepository?.appConfig?.first()?.engineEnabled ?: true)
        if (!isEngineEnabled) {
            val disabledResult = RideRuleResult(
                decision = RuleDecision.IGNORE,
                reason = "Ride Boss Engine is disabled by Admin.",
                appliedRule = "ADMIN_ENGINE_DISABLED_RULE",
                processingTimeMs = 0L
            )
            return RideProcessingResult(
                offer = offer,
                ruleResult = disabledResult,
                historyEntity = null,
                isAccessAllowed = false,
                accessDenialReason = "Ride Boss Engine is disabled by Admin."
            )
        }

        // 3. Fetch Active Filter Configuration & Area Rules
        val filterConfig: RideFilterConfig = preferencesRepository.filterConfig.first()
        val noGoAreas: List<NoGoArea> = areaRepository.noGoAreas.first()
        val goToGroups: List<GoToGroup> = areaRepository.goToGroups.first()

        // 5. Evaluate Rule Engine Deterministically (Fastest Mode, Filters, Areas)
        val ruleResult = ruleEngine.evaluateRide(
            input = offer,
            filterConfig = filterConfig,
            noGoAreas = noGoAreas,
            goToGroups = goToGroups
        )

        // 5.5. Sound Alert on Offer Evaluation: Play quick system chime once per offer decision if enabled
        val soundOfferKey = offer.bookingId?.takeIf { it.isNotBlank() }
            ?: "${offer.platform.name}|${offer.fareInRupees}|${offer.pickupDistanceKm}|${offer.dropDistanceKm}|${offer.pickupArea}|${offer.dropArea}"
        if (!hasRecentlySoundedOffer(soundOfferKey)) {
            markOfferSounded(soundOfferKey)
            val soundEnabled = preferencesRepository.soundAlertsEnabled.first()
            if (soundEnabled) {
                playDecisionChime()
            }
        }

        // 6. Trigger Overlay Popup & Safe Verified Live Action Execution
        var actionSuccess = false
        var clicksDispatched = 0
        var actionStartTime = 0L
        var actionEndTime = 0L
        val alreadyExecuted = hasRecentlyExecutedAction(offer.bookingId)

        if (!alreadyExecuted) {
            actionStartTime = System.currentTimeMillis()
            if (ruleResult.decision == RuleDecision.ACCEPT) {
                val adapter = offerDetector.getAdapterForPlatform(offer.platform) ?: offerDetector.getAdapterForPackage(offer.platform.name)
                actionSuccess = if (adapter != null && rootNode != null) {
                    adapter.performAcceptWithNode(rootNode, offer.bookingId)
                } else {
                    adapter?.performAccept(offer.bookingId ?: "") ?: false
                }
                actionEndTime = System.currentTimeMillis()
                if (actionSuccess) {
                    clicksDispatched = 1
                    // Show RAPIDO ACCEPTED and start 5-minute timer ONLY after verified click and transition!
                    val preActionSnapshot = offer.copy(
                        pickupArea = sanitizeLocation(offer.pickupArea),
                        dropArea = sanitizeLocation(offer.dropArea)
                    )
                    overlayManager.showOfferPopup(preActionSnapshot, ruleResult, autoDismissSeconds = 300)
                }
            } else if (ruleResult.decision == RuleDecision.REJECT) {
                val adapter = offerDetector.getAdapterForPlatform(offer.platform) ?: offerDetector.getAdapterForPackage(offer.platform.name)
                actionSuccess = if (adapter != null && rootNode != null) {
                    adapter.performRejectWithNode(rootNode, offer.bookingId)
                } else {
                    adapter?.performReject(offer.bookingId ?: "") ?: false
                }
                actionEndTime = System.currentTimeMillis()
                if (actionSuccess) clicksDispatched = 1
            }
            if (offer.bookingId != null) {
                if (actionSuccess) {
                    markActionExecuted(offer.bookingId)
                } else {
                    val attempts = synchronized(actionLock) {
                        val current = (actionAttemptsCache[offer.bookingId] ?: 0) + 1
                        actionAttemptsCache[offer.bookingId] = current
                        current
                    }
                    if (attempts >= 2) {
                        markActionExecuted(offer.bookingId)
                    }
                }
            }
        }

        val latencyMs = if (actionEndTime > 0L && actionStartTime > 0L) {
            (actionEndTime - actionStartTime).coerceAtLeast(0L)
        } else null

        // 7. Save to Local Room Database with Truthful Real Action History Status (deduplicated per offer)
        val historyEntity = if (!alreadyExecuted) {
            historyHook.recordEvaluatedRide(
                input = offer,
                result = ruleResult,
                customScreenshotRef = customScreenshotRef,
                actionExecuted = actionSuccess,
                latencyMs = latencyMs,
                clicksCount = clicksDispatched
            )
        } else {
            null
        }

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
        rootNode: Any? = null,
        overrideUser: UserProfile? = null
    ): RideProcessingResult? {
        val detectedOffer = offerDetector.detectOffer(packageName, nodeTexts) ?: return null
        return processOffer(detectedOffer, rootNode = rootNode, overrideUser = overrideUser)
    }
}
