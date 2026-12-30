package com.example.service

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.example.database.RideHistoryEntity
import com.example.model.AcceptState
import com.example.model.GoToGroup
import com.example.model.NoGoArea
import com.example.model.RideFilterConfig
import com.example.model.RideFilterFamilyMode
import com.example.model.RidePlatform
import com.example.model.RidePopupData
import com.example.model.RideRuleInput
import com.example.model.TimeBasedDropTimeEstimator
import com.example.model.RideRuleResult
import com.example.model.SmartOrderScorer
import com.example.model.SmartOrderDecision
import com.example.model.SmartOrderSkipTracker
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext
import java.util.Locale
import com.example.platform.DefaultRapidoActionExecutor
import com.example.platform.RapidoObservationStatus
import com.example.platform.RapidoRejectObservationStatus
import com.example.platform.RapidoAdapter

private val smartOrderLiveSkipTracker = SmartOrderSkipTracker()

internal fun shouldPlayRideDecisionChime(soundAlertsEnabled: Boolean, quietModeEnabled: Boolean): Boolean =
    soundAlertsEnabled && !quietModeEnabled

internal fun isBadRideAlertCandidate(result: RideRuleResult): Boolean {
    if (result.decision == RuleDecision.REJECT) return true
    if (result.decision != RuleDecision.IGNORE) return false

    return result.appliedRule in setOf(
        "NO_GO_AREA_RULE",
        "GO_TO_AREA_MISMATCH_RULE",
        "GO_TO_DISTANCE_MISMATCH_RULE",
        "MIN_FARE_FILTER_RULE",
        "MAX_PICKUP_DISTANCE_RULE",
        "MAX_DROP_DISTANCE_RULE",
        "MISSING_PICKUP_DISTANCE_RULE",
        "MISSING_DROP_DISTANCE_RULE",
        "MIN_EXTRA_AMOUNT_FILTER_RULE",
        "MISSING_EXTRA_AMOUNT_RULE",
        "NO_HOME_FILTERS_ENABLED_RULE",
        "ENABLED_FILTERS_NO_MATCH_RULE",
        "FASTEST_MODE_UNKNOWN_PICKUP_RULE",
        "FASTEST_MODE_MAX_PICKUP_RULE",
        "FARE_MATCH_NO_MATCH",
        "DISTANCE_MATCH_NO_MATCH",
        "KM_EARNINGS_NO_SET_MATCH",
        "MIN_HOURLY_NO_MATCH",
        "PICKUP_GUARD_GO_TO_MISMATCH_RULE",
        "ADMIN_FLEX_MIN_FARE",
        "ADMIN_FLEX_MAX_PICKUP",
        "ADMIN_FLEX_MAX_DROP"
    )
}

data class PendingRapidoOffer(
    val offer: RideRuleInput,
    val ruleResult: RideRuleResult,
    val offerFingerprint: String,
    val clickTimestamp: Long,
    val maxWaitMs: Long = 15_000L,
    val customScreenshotRef: String? = null,
    val action: RuleDecision = RuleDecision.ACCEPT,
    val decisionTimestamp: Long = offer.detectedTimestamp,
    val preActionTextSnapshot: Set<String> = emptySet(),
    var job: kotlinx.coroutines.Job? = null
)

data class RideProcessingResult(
    val offer: RideRuleInput,
    val ruleResult: RideRuleResult,
    val historyEntity: RideHistoryEntity?,
    val isAccessAllowed: Boolean,
    val accessDenialReason: String? = null,
    val popupData: RidePopupData? = null,
    val actionExecuted: Boolean = false,
    val acceptState: AcceptState = AcceptState.IGNORED
)

/**
 * Central modular coordinator connecting Offer Detection, Access Control,
 * Rule Engine Evaluation, History/Screenshot Audit, and Floating Overlay Popup.
 */
private const val RAPIDO_ACCEPTED_AUTO_OFF_REMINDER =
    "Ride Boss is OFF. Turn it ON after completing or cancelling this ride."
internal const val RAPIDO_ACCEPTED_AUTO_OFF_DELAY_MS = 5 * 60 * 1000L

class RideProcessingCoordinator(
    private val context: Context? = null,
    private val ruleEngine: RideRuleEngine = RideRuleEngine(),
    private val offerDetector: RideOfferDetector = RideOfferDetector(),
    val preferencesRepository: RidePreferencesRepository,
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

    // Authoritative per-offer deduplication: prevents duplicate history rows, alerts, or actions
    private val processedOffersCache = LinkedHashMap<String, Long>()
    private val processedOffersLock = Any()
    val OFFER_DEDUPE_COOLDOWN_MS = 25_000L
    // Secondary guard for Rapido's generated RL_ identity when its Accessibility window is recreated.
    val RAPIDO_CONTENT_IDENTITY_DEDUPE_COOLDOWN_MS = 25_000L

    private data class RuntimeRules(
        val config: RideFilterConfig,
        val noGo: List<NoGoArea>,
        val goTo: List<GoToGroup>
    )

    private data class PendingDriverReview(
        val offer: RideRuleInput,
        val ruleResult: RideRuleResult,
        val fingerprint: String,
        val windowId: Int,
        val rulesSnapshot: RuntimeRules,
        val userId: String?,
        val decisionTimestamp: Long,
        val createdAt: Long,
        var actionInProgress: Boolean = false
    )

    private val driverReviewLock = Any()
    private val pendingDriverReviews = LinkedHashMap<String, PendingDriverReview>()

    private val cachedRules = kotlinx.coroutines.flow.MutableStateFlow<RuntimeRules?>(null)
    private val coordinatorScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    @Volatile private var cachedEngineEnabled = true
    @Volatile private var cachedEngineReady = appConfigRepository == null
    @Volatile private var cachedSoundEnabled = true
    @Volatile private var cachedQuietModeEnabled = false

    init {
        coordinatorScope.launch {
            kotlinx.coroutines.flow.combine(
                preferencesRepository.filterConfig,
                areaRepository.noGoAreas,
                areaRepository.goToGroups
            ) { config, noGo, goTo -> RuntimeRules(config, noGo, goTo) }
                .recoverRuntimeFlow { error ->
                    cachedRules.value = null
                    Log.w("RideBossRuntime", "Rule subscription failed; retrying", error)
                }.collect { cachedRules.value = it }
        }
        coordinatorScope.launch {
            appConfigRepository?.appConfig
                ?.recoverRuntimeFlow { cachedEngineReady = false }
                ?.collect { cachedEngineEnabled = it.engineEnabled; cachedEngineReady = true }
        }
        coordinatorScope.launch {
            preferencesRepository.soundAlertsEnabled.recoverRuntimeFlow()
                .collect { cachedSoundEnabled = it }
        }
        coordinatorScope.launch {
            preferencesRepository.quietModeEnabled.recoverRuntimeFlow()
                .collect { cachedQuietModeEnabled = it }
        }
    }

    fun isRuntimeReady(): Boolean = cachedRules.value != null && cachedEngineReady
    fun getActiveFilterConfig(): RideFilterConfig = cachedRules.value?.config ?: RideFilterConfig()
    fun close() {
        clearPendingConfirmationsForTesting()
        synchronized(driverReviewLock) { pendingDriverReviews.clear() }
        coordinatorScope.cancel()
    }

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

            val parts = trimmed.split(Regex("""\s*[â€”â€“-]\s*""")).map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.isNotEmpty() && parts.all { part ->
                invalidExactWords.contains(part.lowercase()) || Regex("""^[0-9]+\s*orders?$""", RegexOption.IGNORE_CASE).matches(part)
            }) {
                return "Not available"
            }

            val cleanParts = trimmed.split(Regex("""\s*[â€”â€“]\s*"""))
                .map { it.trim() }
                .filter { part ->
                    val pLower = part.lowercase()
                    !invalidExactWords.contains(pLower) && !Regex("""^[0-9]+\s*orders?$""", RegexOption.IGNORE_CASE).matches(pLower)
                }

            return if (cleanParts.isNotEmpty()) cleanParts.joinToString(" — ") else "Not available"
        }

        fun generateOfferFingerprint(offer: RideRuleInput): String {
            // Full normalized locations and both type flags avoid truncated-signature collisions.
            // Live callers supply a stable, per-visible-card booking ID, not a fare-derived ID.
            fun normalized(value: String) = sanitizeLocation(value).lowercase()
                .replace(Regex("""[^a-z0-9]"""), " ").trim().replace(Regex("""\s+"""), " ")
            return listOf(
                offer.platform.name, offer.isBundleOrder.toString(),
                offer.isMultiStopOrder.toString(), offer.fareInRupees.toString(),
                offer.pickupDistanceKm?.toString() ?: "?",
                offer.dropDistanceKm?.toString() ?: "?",
                normalized(offer.pickupArea), normalized(offer.dropArea),
                offer.bookingId.orEmpty()
            ).joinToString("|")
        }

        fun generateOfferContentFingerprint(offer: RideRuleInput): String =
            generateOfferFingerprint(offer.copy(bookingId = null))

    }

    fun hasRecentlyProcessedOffer(
        fingerprint: String,
        now: Long = System.currentTimeMillis(),
        cooldownMs: Long = OFFER_DEDUPE_COOLDOWN_MS
    ): Boolean {
        synchronized(processedOffersLock) {
            val iterator = processedOffersCache.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (now - entry.value > 60_000L) {
                    iterator.remove()
                }
            }
            val lastTime = processedOffersCache[fingerprint]
            return lastTime != null && (now - lastTime) < cooldownMs
        }
    }

    fun markOfferProcessed(fingerprint: String, now: Long = System.currentTimeMillis()) {
        synchronized(processedOffersLock) {
            processedOffersCache[fingerprint] = now
        }
    }

    fun clearProcessedOffersForTesting() {
        synchronized(processedOffersLock) {
            processedOffersCache.clear()
        }
        clearExecutedActionsForTesting()
        clearSoundedOffersForTesting()
        clearPendingConfirmationsForTesting()
        overlayManager.clearBadRideAlertsForTesting()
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

    fun clearActionForBooking(bookingId: String?) {
        if (bookingId.isNullOrBlank()) return
        synchronized(actionLock) {
            executedActionsCache.remove(bookingId)
            actionAttemptsCache.remove(bookingId)
        }
    }

    fun clearExecutedActionsForTesting() {
        synchronized(actionLock) {
            executedActionsCache.clear()
            actionAttemptsCache.clear()
        }
    }

    private val pendingConfirmationsLock = Any()
    private val pendingConfirmations = mutableMapOf<String, PendingRapidoOffer>()
    private val pendingConfirmationsByBookingId = mutableMapOf<String, PendingRapidoOffer>()

    var activeNodeSupplier: (() -> Any?)? = {
        RideAccessibilityService.getActivePlatformRootNode("com.rapido.rider")
    }

    fun hasPendingConfirmations(): Boolean = synchronized(pendingConfirmationsLock) {
        pendingConfirmations.isNotEmpty()
    }

    fun getPendingConfirmationsCount(): Int = synchronized(pendingConfirmationsLock) {
        pendingConfirmations.size
    }

    fun hasPendingConfirmationForBooking(bookingId: String?): Boolean = synchronized(pendingConfirmationsLock) {
        if (bookingId.isNullOrBlank()) false else pendingConfirmationsByBookingId.containsKey(bookingId)
    }

    fun clearPendingConfirmationsForTesting() {
        synchronized(pendingConfirmationsLock) {
            pendingConfirmations.values.forEach { it.job?.cancel() }
            pendingConfirmations.clear()
            pendingConfirmationsByBookingId.clear()
        }
    }

    fun hasPendingDriverReview(bookingId: String): Boolean =
        synchronized(driverReviewLock) { pendingDriverReviews.containsKey(bookingId) }

    fun getPendingDriverReviewCount(): Int =
        synchronized(driverReviewLock) { pendingDriverReviews.size }

    suspend fun dismissPendingDriverReview(bookingId: String, reason: String = "Driver dismissed review"): Boolean {
        val pending = synchronized(driverReviewLock) { pendingDriverReviews.remove(bookingId) }
            ?: return false
        val details = "$reason • Decision at " + formatDriverReviewTime(pending.decisionTimestamp)
        try {
            historyHook.recordEvaluatedRide(
                input = pending.offer,
                result = pending.ruleResult.copy(reason = "${pending.ruleResult.reason} • $details"),
                actionExecuted = false,
                truthfulDecision = "IGNORED",
                latencyMs = (System.currentTimeMillis() - pending.offer.detectedTimestamp).coerceAtLeast(0L),
                clicksCount = 0
            )
        } catch (error: Exception) {
            Log.e("RideBossRapidoReview", "Could not record dismissed review for $bookingId", error)
        }
        return true
    }

    private fun formatDriverReviewTime(timestamp: Long): String =
        java.text.SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(java.util.Date(timestamp))


    fun registerPendingRapidoConfirmation(
        offer: RideRuleInput,
        ruleResult: RideRuleResult,
        offerFingerprint: String,
        clickTimestamp: Long = System.currentTimeMillis(),
        maxWaitMs: Long = 15_000L,
        customScreenshotRef: String? = null,
        action: RuleDecision = RuleDecision.ACCEPT,
        decisionTimestamp: Long = offer.detectedTimestamp,
        preActionTextSnapshot: Set<String> = emptySet()
    ): PendingRapidoOffer {
        val pending = PendingRapidoOffer(
            offer = offer,
            ruleResult = ruleResult,
            offerFingerprint = offerFingerprint,
            clickTimestamp = clickTimestamp,
            maxWaitMs = maxWaitMs,
            customScreenshotRef = customScreenshotRef,
            action = action,
            decisionTimestamp = decisionTimestamp,
            preActionTextSnapshot = preActionTextSnapshot
        )

        synchronized(pendingConfirmationsLock) {
            pendingConfirmations[offerFingerprint] = pending
            offer.bookingId?.takeIf { it.isNotBlank() }?.let {
                pendingConfirmationsByBookingId[it] = pending
            }
        }

        Log.i("RideBossRapidoSpeed", "[RAPIDO SPEED] [PENDING_CONFIRMATION] Registered confirmation observer for ${offer.bookingId ?: offerFingerprint} with maxWaitMs=${maxWaitMs}")

        val job = coordinatorScope.launch {
            val pollIntervalMs = 150L
            var isDone = false
            while (!isDone && (System.currentTimeMillis() - clickTimestamp) <= maxWaitMs) {
                delay(pollIntervalMs)
                val activeRoot = activeNodeSupplier?.invoke()
                if (activeRoot != null) {
                    if (pending.action == RuleDecision.ACCEPT) {
                        val observation = DefaultRapidoActionExecutor.checkConfirmationObservation(
                            activeRoot,
                            expectedDropArea = pending.offer.dropArea
                        )
                        when (observation.status) {
                            RapidoObservationStatus.CONFIRMED -> {
                                if (observation.matchedMarker != "go to drop" ||
                                    isUniquePendingDropConfirmation(pending, activeRoot)
                                ) {
                                    isDone = true
                                    onRapidoConfirmed(pending, observation.matchedMarker ?: "active ride")
                                } else {
                                    Log.w("RideBossRapidoSpeed", "[ACCEPT PENDING] Drop screen matched more than one pending offer; leaving confirmation unresolved.")
                                }
                            }
                            RapidoObservationStatus.TAKEN_BY_ANOTHER -> {
                                isDone = true
                                onRapidoFailed(pending, isTakenByAnother = true,
                                    marker = observation.matchedMarker ?: "taken by another")
                            }
                            RapidoObservationStatus.TRANSITIONAL -> {
                                Log.i("RideBossRapidoSpeed", "[ACCEPT PENDING] '${observation.matchedMarker}' observed after driver-confirmed Accept.")
                            }
                            RapidoObservationStatus.NONE -> Unit
                        }
                    } else if (pending.action == RuleDecision.REJECT) {
                        val rapidoAdapter = offerDetector.getAdapterForPlatform(RidePlatform.RAPIDO) as? com.example.platform.RapidoAdapter
                        val currentlyParsed = try { rapidoAdapter?.parseNodeHierarchy(activeRoot) } catch (_: Exception) { null }
                        val sameReviewedCardStillVisible = currentlyParsed != null &&
                            generateOfferContentFingerprint(currentlyParsed) ==
                                generateOfferContentFingerprint(pending.offer)
                        val observation = DefaultRapidoActionExecutor.checkRejectConfirmationObservation(
                            activeRoot,
                            previousTextSnapshot = pending.preActionTextSnapshot,
                            reviewedOfferCardStillVisible = sameReviewedCardStillVisible
                        )
                        when (observation.status) {
                            RapidoRejectObservationStatus.REJECTED -> {
                                isDone = true
                                onRapidoConfirmed(pending, observation.matchedMarker ?: "positive rejection result")
                            }
                            RapidoRejectObservationStatus.TRANSITIONAL -> {
                                Log.i("RideBossRapidoReject", "[REJECT PENDING] '${observation.matchedMarker}' observed; awaiting a positive result.")
                            }
                            RapidoRejectObservationStatus.NONE -> Unit
                        }
                    }
                }
            }

            if (!isDone) {
                val totalElapsed = System.currentTimeMillis() - clickTimestamp
                Log.w("RideBossRapidoSpeed", "[RAPIDO ACTION] Bounded confirmation wait elapsed (${totalElapsed}ms) action=${pending.action.name}; no positive Rapido result. Failing safe.")
                onRapidoFailed(pending, isTakenByAnother = false, marker = "Confirmation timeout after ${totalElapsed}ms")
            }
        }
        pending.job = job
        return pending
    }

    private fun isUniquePendingDropConfirmation(pending: PendingRapidoOffer, rootNode: Any?): Boolean {
        val pendingAccepts = synchronized(pendingConfirmationsLock) {
            pendingConfirmations.values.filter { it.action == RuleDecision.ACCEPT }
        }
        val matching = pendingAccepts.filter { candidate ->
            val observation = DefaultRapidoActionExecutor.checkConfirmationObservation(
                rootNode,
                expectedDropArea = candidate.offer.dropArea
            )
            observation.status == RapidoObservationStatus.CONFIRMED &&
                observation.matchedMarker == "go to drop"
        }
        return matching.size == 1 && matching.single().offerFingerprint == pending.offerFingerprint
    }

    /**
     * Queue the accepted-order announcement after a positive Rapido confirmation.
     * Both the immediate Confirmed result and the later confirmation observer use this path.
     * It stays asynchronous so TTS never delays order processing or popup display.
     */
    private fun queueConfirmedRapidoVoice(
        offer: RideRuleInput,
        action: RuleDecision,
        offerFingerprint: String,
        clickTimestamp: Long
    ) {
        if (action != RuleDecision.ACCEPT || offer.platform != RidePlatform.RAPIDO) return
        val voiceContext = context?.applicationContext ?: return
        coordinatorScope.launch(Dispatchers.IO) {
            try {
                val voiceEnabled = preferencesRepository.acceptedOrderVoiceEnabled.first()
                val voiceLanguage = preferencesRepository.acceptedOrderVoiceLanguage.first()
                if (!AcceptedOrderVoicePolicy.isEligible(
                        platform = offer.platform,
                        action = action,
                        positivelyConfirmed = true,
                        voiceEnabled = voiceEnabled,
                        language = voiceLanguage
                    )
                ) return@launch

                val stableOrderIdentity = offer.bookingId?.takeIf { it.isNotBlank() }
                    ?: offerFingerprint.hashCode().toString()
                val voiceId = "$stableOrderIdentity|${offer.detectedTimestamp}|$clickTimestamp"
                AcceptedOrderVoiceAnnouncer.announceConfirmed(
                    context = voiceContext,
                    announcementId = voiceId,
                    offer = offer,
                    language = voiceLanguage
                )
            } catch (error: Exception) {
                Log.w("RideBossAcceptedVoice", "Accepted-order voice could not be queued.", error)
            }
        }
    }
    suspend fun checkPendingConfirmations(rootNode: Any?): Boolean {
        val pendingList = synchronized(pendingConfirmationsLock) {
            pendingConfirmations.values.toList()
        }
        if (pendingList.isEmpty() || rootNode == null) return false

        var handled = false
        pendingList.forEach { pending ->
            when (pending.action) {
                RuleDecision.ACCEPT -> {
                    val observation = DefaultRapidoActionExecutor.checkConfirmationObservation(
                        rootNode,
                        expectedDropArea = pending.offer.dropArea
                    )
                    when (observation.status) {
                        RapidoObservationStatus.CONFIRMED -> {
                            if (observation.matchedMarker != "go to drop" ||
                                isUniquePendingDropConfirmation(pending, rootNode)
                            ) {
                                onRapidoConfirmed(pending, observation.matchedMarker ?: "active ride")
                                handled = true
                            } else {
                                Log.w("RideBossRapidoSpeed", "[ACCEPT PENDING] Drop screen matched more than one pending offer; leaving confirmation unresolved.")
                            }
                        }
                        RapidoObservationStatus.TAKEN_BY_ANOTHER -> {
                            onRapidoFailed(pending, isTakenByAnother = true,
                                marker = observation.matchedMarker ?: "taken by another")
                            handled = true
                        }
                        RapidoObservationStatus.TRANSITIONAL ->
                            Log.i("RideBossRapidoSpeed", "[ACCEPT PENDING] '${observation.matchedMarker}' observed.")
                        RapidoObservationStatus.NONE -> Unit
                    }
                }
                RuleDecision.REJECT -> {
                    val rapidoAdapter = offerDetector.getAdapterForPlatform(RidePlatform.RAPIDO) as? com.example.platform.RapidoAdapter
                    val currentlyParsed = try { rapidoAdapter?.parseNodeHierarchy(rootNode) } catch (_: Exception) { null }
                    val sameReviewedCardStillVisible = currentlyParsed != null &&
                        generateOfferContentFingerprint(currentlyParsed) ==
                            generateOfferContentFingerprint(pending.offer)
                    val observation = DefaultRapidoActionExecutor.checkRejectConfirmationObservation(
                        rootNode,
                        previousTextSnapshot = pending.preActionTextSnapshot,
                        reviewedOfferCardStillVisible = sameReviewedCardStillVisible
                    )
                    when (observation.status) {
                        RapidoRejectObservationStatus.REJECTED -> {
                            onRapidoConfirmed(pending, observation.matchedMarker ?: "positive rejection result")
                            handled = true
                        }
                        RapidoRejectObservationStatus.TRANSITIONAL ->
                            Log.i("RideBossRapidoReject", "[REJECT PENDING] '${observation.matchedMarker}' observed.")
                        RapidoRejectObservationStatus.NONE -> Unit
                    }
                }
                else -> Unit
            }
        }
        if (handled) return true
        return false
    }

    suspend fun onRapidoConfirmed(pending: PendingRapidoOffer, marker: String) = withContext(NonCancellable) {
        synchronized(pendingConfirmationsLock) {
            if (!pendingConfirmations.containsKey(pending.offerFingerprint)) return@withContext
            pendingConfirmations.remove(pending.offerFingerprint)
            pending.offer.bookingId?.takeIf { it.isNotBlank() }?.let { pendingConfirmationsByBookingId.remove(it) }
        }

        val now = System.currentTimeMillis()
        val eventToClick = (pending.clickTimestamp - pending.offer.detectedTimestamp).coerceAtLeast(0L)
        val clickToConfirm = (now - pending.clickTimestamp).coerceAtLeast(0L)
        val totalMs = (now - pending.offer.detectedTimestamp).coerceAtLeast(0L)

        Log.i("RideBossRapidoSpeed", "[RAPIDO ACTION CONFIRMED] action=${pending.action.name} eventToClick=${eventToClick}ms, clickToConfirm=${clickToConfirm}ms, totalMs=${totalMs}ms (marker='$marker')")
        Log.i("RideBossAcceptedPopup", "[RAPIDO_ACTION_CONFIRMED_CALLBACK] action=${pending.action.name} bookingId=${pending.offer.bookingId} platform=${pending.offer.platform.name}")

        // 1. Authoritatively mark action executed so duplicates are blocked
        pending.offer.bookingId?.takeIf { it.isNotBlank() }?.let { markActionExecuted(it) }

        // 2. Exactly once: Room Database History recorded as SUCCESS-ACCEPTED
        try {
            val outcome = if (pending.action == RuleDecision.ACCEPT) "SUCCESS-ACCEPTED" else "SUCCESS-REJECTED"
            val timing = "Detected ${formatDriverReviewTime(pending.offer.detectedTimestamp)} • " +
                "Decision ${formatDriverReviewTime(pending.decisionTimestamp)} • " +
                "Dispatched ${formatDriverReviewTime(pending.clickTimestamp)} • " +
                "Confirmed ${formatDriverReviewTime(now)}"
            historyHook.recordEvaluatedRide(
                input = pending.offer,
                result = pending.ruleResult.copy(reason = "${pending.ruleResult.reason} • $timing"),
                customScreenshotRef = pending.customScreenshotRef,
                actionExecuted = true,
                truthfulDecision = outcome,
                latencyMs = clickToConfirm,
                clicksCount = 1
            )
        } catch (e: Exception) {
            Log.e("RideProcessingCoordinator", "Failed to record history on confirm", e)
        }

        // Voice is queued only from the positive Rapido confirmation callback.
        // The shared helper is also used by the immediate Confirmed executor result below.
        queueConfirmedRapidoVoice(
            offer = pending.offer,
            action = pending.action,
            offerFingerprint = pending.offerFingerprint,
            clickTimestamp = pending.clickTimestamp
        )

        // Accepted chime is not played for a confirmed rejection.
        if (pending.action == RuleDecision.ACCEPT) {
            val soundOfferKey = pending.offer.bookingId?.takeIf { it.isNotBlank() } ?: pending.offerFingerprint
            if (!hasRecentlySoundedOffer(soundOfferKey)) {
                markOfferSounded(soundOfferKey)
                try {
                    if (shouldPlayRideDecisionChime(
                            preferencesRepository.soundAlertsEnabled.first(),
                            preferencesRepository.quietModeEnabled.first()
                        )) {
                        playDecisionChime()
                    }
                } catch (_: Exception) {}
            }
        }

        // 4. Exactly once: Show RAPIDO ACCEPTED popup with 05:00 countdown timer
        val preActionSnapshot = pending.offer.copy(
            pickupArea = sanitizeLocation(pending.offer.pickupArea),
            dropArea = sanitizeLocation(pending.offer.dropArea)
        )
        overlayManager.showOfferPopup(
            preActionSnapshot,
            pending.ruleResult,
            autoDismissSeconds = 300,
            automationReminder = if (pending.action == RuleDecision.ACCEPT) {
                RAPIDO_ACCEPTED_AUTO_OFF_REMINDER
            } else null
        )

        // Bad Ride Alert for an accepted Rapido order is emitted only after the
        // positive confirmation above, never for the earlier dispatched/pending state.
        if (pending.action == RuleDecision.ACCEPT &&
            pending.offer.platform == RidePlatform.RAPIDO
        ) {
            try {
                val showBadRideAlert = preferencesRepository.filterConfig.first()
                    .isAutoRejectBadOrdersEnabled
                if (showBadRideAlert) {
                    val stableOrderId = pending.offer.bookingId?.takeIf { it.isNotBlank() }
                        ?: pending.offerFingerprint
                    overlayManager.showBadRideAlert(
                        orderId = stableOrderId,
                        title = "✅ ACCEPTED",
                        reason = pending.ruleResult.reason,
                        dropDistanceKm = pending.offer.dropDistanceKm,
                        platform = pending.offer.platform
                    )
                    Log.i(
                        "RideBossAcceptedPopup",
                        "[ACCEPTED_ALERT_CONFIRMED] bookingId=${pending.offer.bookingId}"
                    )
                }
            } catch (error: Exception) {
                Log.w("RideBossAcceptedPopup", "Could not display the confirmed ACCEPTED alert.", error)
            }
        }

        if (pending.action == RuleDecision.ACCEPT) scheduleAutomationOffAfterConfirmedAccept()

        // Cancel background poller job safely after all confirmation side effects are dispatched
        try {
            pending.job?.cancel()
        } catch (_: Exception) {}
    }

    private fun scheduleAutomationOffAfterConfirmedAccept() {
        coordinatorScope.launch(Dispatchers.IO) {
            try {
                // Let the confirmed-action callback / offer worker finish its popup side effects
                // before the OFF preference collector cancels the regular automation worker.
                // Keep the accepted-order popup and its navigation action available during the ride.
                // The timer starts only from the confirmed Rapido ACCEPT callback.
                kotlinx.coroutines.delay(RAPIDO_ACCEPTED_AUTO_OFF_DELAY_MS)
                preferencesRepository.setRideBossRunning(false)
                Log.i("RideBossAutomation", "Automation switched OFF 5 minutes after confirmed Rapido acceptance")
            } catch (error: Exception) {
                Log.e("RideBossAutomation", "Could not persist Automation OFF after confirmed acceptance", error)
            }
        }
    }

    suspend fun onRapidoFailed(pending: PendingRapidoOffer, isTakenByAnother: Boolean, marker: String) = withContext(NonCancellable) {
        synchronized(pendingConfirmationsLock) {
            if (!pendingConfirmations.containsKey(pending.offerFingerprint)) return@withContext
            pendingConfirmations.remove(pending.offerFingerprint)
            pending.offer.bookingId?.takeIf { it.isNotBlank() }?.let { pendingConfirmationsByBookingId.remove(it) }
        }

        val now = System.currentTimeMillis()
        val totalMs = (now - pending.offer.detectedTimestamp).coerceAtLeast(0L)

        if (isTakenByAnother) {
            Log.i("RideBossRapidoSpeed", "[RAPIDO SPEED] [TAKEN_BY_ANOTHER] '$marker' observed at +${now - pending.clickTimestamp}ms post-click, totalMs=${totalMs}ms | STATE=TAKEN_BY_ANOTHER")
        }

        pending.offer.bookingId?.takeIf { it.isNotBlank() }?.let { clearActionForBooking(it) }
        overlayManager.cleanState(if (isTakenByAnother) "taken_by_another" else if (pending.action == RuleDecision.REJECT) "reject_failed" else "accept_failed")

        // Room Database History recorded as ACCEPT DECISION (displays as IGNORED)
        try {
            val actionName = if (pending.action == RuleDecision.ACCEPT) "Accept" else "Reject"
            val timing = "Detected ${formatDriverReviewTime(pending.offer.detectedTimestamp)} • " +
                "Decision ${formatDriverReviewTime(pending.decisionTimestamp)} • " +
                "Dispatched ${formatDriverReviewTime(pending.clickTimestamp)} • " +
                "Unconfirmed ${formatDriverReviewTime(now)}"
            val reason = if (isTakenByAnother) marker else "$actionName not positively confirmed within ${pending.maxWaitMs}ms"
            historyHook.recordEvaluatedRide(
                input = pending.offer,
                result = pending.ruleResult.copy(reason = "$reason • $timing"),
                customScreenshotRef = pending.customScreenshotRef,
                actionExecuted = false,
                truthfulDecision = if (pending.action == RuleDecision.ACCEPT) "ACCEPT DECISION" else "REJECT FAILED",
                latencyMs = now - pending.clickTimestamp,
                clicksCount = 1
            )
        } catch (e: Exception) {
            Log.e("RideProcessingCoordinator", "Failed to record history on fail", e)
        }

        try {
            pending.job?.cancel()
        } catch (_: Exception) {}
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

    private fun triggerVibration() {
        try {
            val ctx = context ?: overlayManager.activePopup.value?.let { null }
            val vibrator = if (ctx != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vibratorManager = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vibratorManager?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
            } else null

            if (vibrator != null && vibrator.hasVibrator()) {
                val timings = longArrayOf(0L, 350L, 150L, 350L)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val effect = VibrationEffect.createWaveform(timings, -1)
                    vibrator.vibrate(effect)
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(timings, -1)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun playDecisionChime() {
        try {
            val ctx = context
            val audioManager = ctx?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL

            when (ringerMode) {
                AudioManager.RINGER_MODE_VIBRATE -> {
                    // Vibrate mode: no audio, medium vibration: 350ms ON -> 150ms pause -> 350ms ON
                    triggerVibration()
                }
                AudioManager.RINGER_MODE_SILENT -> {
                    // Silent/Mute mode: no forced audio, use the same medium vibration pattern
                    triggerVibration()
                }
                else -> {
                    // Normal / Sound mode:
                    // Noticeable medium double-beep/chime (total duration roughly 0.7-1.0 sec)
                    // Uses STREAM_NOTIFICATION, respects user's phone volume without forcing it.
                    val handler = android.os.Handler(android.os.Looper.getMainLooper())
                    val toneGen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, ToneGenerator.MAX_VOLUME)
                    
                    // Beep 1: 300ms chime
                    toneGen.startTone(ToneGenerator.TONE_PROP_BEEP2, 300)
                    
                    // Pause 150ms, then Beep 2: 350ms chime
                    handler.postDelayed({
                        try {
                            toneGen.startTone(ToneGenerator.TONE_PROP_BEEP2, 350)
                        } catch (_: Exception) {
                        }
                    }, 450)
                    
                    // Release ToneGenerator after total alert sequence finishes (~850ms)
                    handler.postDelayed({
                        try {
                            toneGen.release()
                        } catch (_: Exception) {
                        }
                    }, 850)
                }
            }
        } catch (_: Exception) {
            // Fallback safety
            try {
                triggerVibration()
            } catch (_: Exception) {
            }
        }
    }

    fun isPopupPauseActive(): Boolean = overlayManager.isProcessingPaused

    fun clearPopupPause(source: String = "service_cleanup") {
        overlayManager.dismissPopup(source = source)
    }

    fun getOverlayManager(): RideOverlayManager = overlayManager

    suspend fun processOffer(
        offer: RideRuleInput,
        rootNode: Any? = null,
        overrideUser: UserProfile? = null,
        overrideEngineEnabled: Boolean? = null,
        overrideBossRunning: Boolean? = null,
        customScreenshotRef: String? = null,
        overrideAutoAccept: Boolean? = null,
        liveRuntime: Boolean = false,
        stageOneAttemptId: Long? = null,
        rapidoOfferSnapshot: com.example.platform.RapidoOfferSnapshot? = null
    ): RideProcessingResult {
        val tEvent = offer.detectedTimestamp
        val tStart = System.currentTimeMillis()

        // Production runtime is Rapido-only. Any non-Rapido input is discarded before
        // rule evaluation, screenshots, History writes, overlays, or click actions.
        if (liveRuntime && offer.platform != RidePlatform.RAPIDO) {
            val blocked = RideRuleResult(
                decision = RuleDecision.IGNORE,
                reason = "Unsupported live platform.",
                appliedRule = "LIVE_PLATFORM_ISOLATION_RULE",
                processingTimeMs = 0L
            )
            return RideProcessingResult(
                offer = offer,
                ruleResult = blocked,
                historyEntity = null,
                isAccessAllowed = false,
                accessDenialReason = "Only Rapido Captain is supported for live automation.",
                acceptState = AcceptState.IGNORED
            )
        }

        // 0. Ride Boss Running Gate Check (STOP clears any stale popup/pause)
        val isBossRunning = overrideBossRunning ?: if (liveRuntime) RideRuntime.health.requested else (preferencesRepository.isRideBossRunning.first() || RideBossForegroundService.isRunning || RidePreferencesRepository.isRideBossRunningFast)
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
                accessDenialReason = "Ride Boss monitoring is paused.",
                acceptState = AcceptState.IGNORED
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
                accessDenialReason = "PAUSED",
                acceptState = AcceptState.IGNORED
            )
        }

        // 1. Authoritative Access Gate Check (Google Auth, Device Binding, Active/Lifetime Membership)
        val currentUser = overrideUser ?: authRepository.currentUserValue ?: if (liveRuntime) null else authRepository.currentUser.first()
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
                accessDenialReason = denialReason,
                acceptState = AcceptState.IGNORED
            )
        }

        // 2. Admin Engine Remote ON/OFF Gate Check
        val isEngineEnabled = overrideEngineEnabled ?: if (liveRuntime) cachedEngineEnabled else (appConfigRepository?.appConfig?.first()?.engineEnabled ?: true)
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
                accessDenialReason = "Ride Boss Engine is disabled by Admin.",
                acceptState = AcceptState.IGNORED
            )
        }

        // 3. Fetch Active Filter Configuration & Area Rules
        // Live service only forwards after readiness; awaiting is for initialization/test callers.
        val latestRules = if (liveRuntime) cachedRules.value ?: cachedRules.filterNotNull().first()
            else RuntimeRules(preferencesRepository.filterConfig.first(), areaRepository.noGoAreas.first(), areaRepository.goToGroups.first())
        val latestConfig = latestRules.config
        // Flex Filter, Pickup Guard and blocked pickup rules are available to every driver account.
        val filterConfig = latestConfig
        val noGoAreas = latestRules.noGo
        val goToGroups = latestRules.goTo

        // 4. Platform Enabled Gate Check (Early exit: disabled platform != ignored ride)
        val isPlatformEnabled = when (offer.platform) {
            RidePlatform.RAPIDO -> filterConfig.rapidoEnabled
            RidePlatform.UBER -> false // Coming Soon placeholder only; no processing path.
            RidePlatform.OLA -> filterConfig.olaEnabled
        }
        if (!isPlatformEnabled) {
            val disabledResult = RideRuleResult(
                decision = RuleDecision.IGNORE,
                reason = "Platform ${offer.platform.displayName} is disabled in settings",
                appliedRule = "PLATFORM_DISABLED_RULE",
                processingTimeMs = 0L
            )
            return RideProcessingResult(
                offer = offer,
                ruleResult = disabledResult,
                historyEntity = null,
                isAccessAllowed = false,
                accessDenialReason = "Platform ${offer.platform.displayName} is disabled in settings",
                acceptState = AcceptState.IGNORED
            )
        }

        // The active Time-Based family pauses Main, Multiple and Extra Amount filters
        // in the rule input only. Persisted values and individual ON/OFF switches stay intact.
        val timeBasedFamilyActive = offer.platform == RidePlatform.RAPIDO &&
            filterConfig.activeRideFilterFamilyMode == RideFilterFamilyMode.TIME_BASED &&
            filterConfig.timeBasedFiltersMasterEnabled &&
            filterConfig.timeBasedFilters.any { it.enabled && it.isComplete() }
        // Extra Amount Filters were removed from the supported order-filter set.
        // Ignore legacy saved rows at runtime without deleting them from backups or storage.
        val filtersWithoutRemovedExtraAmount = filterConfig.copy(
            extraAmountFilters = emptyList(),
            extraFiltersMasterEnabled = false
        )
        val ruleEvaluationConfig = if (timeBasedFamilyActive) {
            filtersWithoutRemovedExtraAmount.copy(
                isMainFilterEnabled = false,
                additionalNormalFilters = filtersWithoutRemovedExtraAmount.effectiveNormalFilters().map { it.copy(enabled = false) },
                multipleFiltersMasterEnabled = false,
                // Quick Random is also paused for this evaluation, but its saved switch is preserved.
                isFastestModeEnabled = false
            )
        } else filtersWithoutRemovedExtraAmount

        // Blocked pickup exclusions and GO TO / NO GO remain authoritative in either family.
        fun evaluateConfiguredRide(): RideRuleResult {
            ruleEngine.evaluateAdminPickupReject(offer, ruleEvaluationConfig)?.let { return it }
            return if (offer.platform == RidePlatform.RAPIDO &&
                ruleEvaluationConfig.pickupRejectGuardEnabled && !filterConfig.adminFlexFilterEnabled) {
                ruleEngine.evaluatePickupRejectGuard(offer, ruleEvaluationConfig, noGoAreas, goToGroups)
            } else {
                ruleEngine.evaluateRide(offer, ruleEvaluationConfig, noGoAreas, goToGroups)
            }
        }

        // 5. Evaluate Rule Engine Deterministically (Fastest Mode, Filters, Areas)
        val offerFingerprint = generateOfferFingerprint(offer)
        // The live service assigns an ephemeral RL_ identity. If Rapido recreates its
        // Accessibility window for the same visible card, that ID can change and bypass
        // the booking-ID fingerprint. A short content-only guard covers generated IDs
        // while leaving distinct provider booking IDs completely independent.
        val generatedRapidoContentFingerprint = if (
            offer.platform == RidePlatform.RAPIDO &&
            offer.bookingId?.startsWith("RL_", ignoreCase = true) == true
        ) {
            "RAPIDO_CONTENT|" + generateOfferContentFingerprint(offer)
        } else {
            null
        }
        val duplicateReason = when {
            hasPendingConfirmationForBooking(offer.bookingId) -> "PENDING_CONFIRMATION"
            hasRecentlyExecutedAction(offer.bookingId) -> "ACTION_ALREADY_EXECUTED"
            hasRecentlyProcessedOffer(offerFingerprint) -> "PROCESSED_FINGERPRINT_25S"
            generatedRapidoContentFingerprint != null &&
                hasRecentlyProcessedOffer(
                    generatedRapidoContentFingerprint,
                    cooldownMs = RAPIDO_CONTENT_IDENTITY_DEDUPE_COOLDOWN_MS
                ) -> "RAPIDO_CONTENT_FINGERPRINT_25S"
            else -> null
        }
        val alreadyProcessed = duplicateReason != null
        if (alreadyProcessed) {
            Log.i("RideBossDetection", "RAPIDO_DUPLICATE_SUPPRESSED_COORDINATOR: $duplicateReason")
            val cachedRuleResult = evaluateConfiguredRide()
            return RideProcessingResult(
                offer = offer,
                ruleResult = cachedRuleResult,
                historyEntity = null,
                isAccessAllowed = true,
                popupData = overlayManager.activePopup.value,
                actionExecuted = false,
                acceptState = AcceptState.IGNORED
            )
        }
        markOfferProcessed(offerFingerprint)
        generatedRapidoContentFingerprint?.let { markOfferProcessed(it) }

        var ruleResult = evaluateConfiguredRide()
        // Time-Based is exclusive when selected: only its saved rows can qualify ordinary
        // filter decisions. In Standard mode its saved rows are paused, not erased.
        // NO GO, GO TO, pickup safety, platform and ride-type gates remain authoritative.
        // Drop minutes remain a distance-based estimate, not live traffic ETA.
        if (timeBasedFamilyActive && filterConfig.timeBasedFiltersMasterEnabled) {
            val dropDistance = offer.dropDistanceKm?.takeIf { it.isFinite() && it > 0f }
            val dropMinutes = dropDistance?.let {
                TimeBasedDropTimeEstimator.estimateMinutes(it)?.toFloat()
            }
            val detail = com.example.model.TimeBasedFilterHistoryDiagnosticBuilder.evaluate(
                filters = filterConfig.timeBasedFilters,
                fareRupees = offer.fareInRupees.takeIf { it.isFinite() && it > 0f },
                pickupKm = offer.pickupDistanceKm?.takeIf { it.isFinite() && it >= 0f },
                dropMinutes = dropMinutes
            )
            if (detail != null) {
                val detailWithEstimateNote = detail.copy(
                    message = "${detail.message} | Drop time includes a ${TimeBasedDropTimeEstimator.BUFFER_MINUTES} min buffer; it is estimated from distance, not live traffic."
                )
                ruleResult = com.example.model.TimeBasedFilterDecisionPolicy.applyExclusive(
                    current = ruleResult,
                    detail = detailWithEstimateNote
                )
            }
        }
        RapidoStageOneTelemetry.recordRulesEvaluated(stageOneAttemptId)
        val tRule = System.currentTimeMillis()

        // Rapido matching rides should auto-accept whenever Ride Boss is actively running.
        // The old AUTO_ACCEPT_ENABLED preference is no longer exposed in the Filters UI, so a
        // stale saved false value must not silently disable the live Accept action.
        val isAutoAcceptEnabled = overrideAutoAccept ?: isBossRunning
        val autoAcceptSource = if (overrideAutoAccept != null) {
            "overrideAutoAccept"
        } else {
            "Ride Boss running($isBossRunning); hidden legacy autoAccept preference ignored"
        }
        // Smart Order LIVE decision stage.
        // Only offers already approved by every existing rule are eligible.
        // Auto Reject, Bundle OFF and Multi-Stop OFF offers are excluded.
        // Smart SKIP means no click. This block never invokes Reject.
        if (
            liveRuntime &&
            offer.platform == RidePlatform.RAPIDO &&
            (!filterConfig.isSmartOrderAcceptEnabled || !isAutoAcceptEnabled)
        ) {
            smartOrderLiveSkipTracker.reset()
        }

        val smartEvaluation = smartOrderLiveSkipTracker.evaluateIfEligible(
            offer = offer,
            ruleResult = ruleResult,
            filterConfig = filterConfig,
            liveRuntime = liveRuntime,
            autoAcceptEnabled = isAutoAcceptEnabled
        )

        if (smartEvaluation != null) {
            val smartAccept =
                smartEvaluation.decision == SmartOrderDecision.ACCEPT_TARGET

            val scoreLabel = smartEvaluation.score?.score?.toString() ?: "UNAVAILABLE"
            val action = if (smartAccept) "ACCEPT" else "SKIP_NO_CLICK"

            Log.i(
                "RideBossSmartOrder",
                "[LIVE_DECISION] bookingId=${offer.bookingId} score=$scoreLabel decision=${smartEvaluation.decision} action=$action reason=${smartEvaluation.reason}"
            )

            val smartScore = smartEvaluation.score
            val scoreDetails = if (smartScore == null) {
                "SMART ORDER ACCEPT SKIPPED | Score unavailable/80"
            } else {
                "SMART ORDER ACCEPT ${if (smartAccept) "MATCHED" else "SKIPPED"}" +
                    " | Score ${smartScore.score}/${SmartOrderScorer.TARGET_SCORE}" +
                    " | Base ₹${smartScore.baseFareRupees.toInt()} + Tip ₹${smartScore.tipFareRupees.toInt()}" +
                    " | Pickup ${offer.pickupDistanceKm} km | Drop ${offer.dropDistanceKm} km" +
                    " | Total ${String.format(java.util.Locale.US, "%.1f", smartScore.totalDistanceKm)} km"
            }
            if (smartAccept) {
                // Keep the original eligibility decision and append a truthful score receipt.
                ruleResult = ruleResult.copy(
                    reason = listOf(ruleResult.reason, scoreDetails)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                )
            } else {
                ruleResult = ruleResult.copy(
                    decision = RuleDecision.SKIP,
                    reason = listOf(scoreDetails, smartEvaluation.reason)
                        .filter { it.isNotBlank() }
                        .joinToString(" • "),
                    appliedRule = "SMART_ORDER_ACCEPT"
                )
            }
        }
        // 6. Trigger Overlay Popup & Safe Verified Live Action Execution
        var actionSuccess = false
        var clicksDispatched = 0
        var actionStartTime = 0L
        var actionEndTime = 0L
        var acceptState = if (ruleResult.decision == RuleDecision.ACCEPT) AcceptState.ACCEPT_ATTEMPTED else AcceptState.IGNORED
        var immediateRapidoConfirmed = false
        var autoDeclineWasEligible = false
        val alreadyExecuted = hasRecentlyExecutedAction(offer.bookingId)
        // Live Rapido Auto Reject uses the existing card-local verified executor immediately.
        // No confirmation overlay is inserted between rule evaluation and Reject.
        if (!alreadyExecuted) {
            // A cancelled/timed-out worker must never resume into a stale Accept.
            currentCoroutineContext().ensureActive()
            actionStartTime = System.currentTimeMillis()
            if (ruleResult.decision == RuleDecision.ACCEPT) {
                // Ola remains Coming Soon/Experimental and retains its existing production pause.
                val isOlaProductionPaused = offer.platform == RidePlatform.OLA
                if (isAutoAcceptEnabled && !isOlaProductionPaused) {
                    val adapter = offerDetector.getAdapterForPlatform(offer.platform) ?: offerDetector.getAdapterForPackage(offer.platform.name)
                    if (adapter is com.example.platform.RapidoAdapter && rootNode != null) {
                        val rapidoResult = if (rapidoOfferSnapshot != null) {
                            adapter.performAcceptWithSnapshot(
                                rootNode = rootNode,
                                bookingId = offer.bookingId,
                                snapshot = rapidoOfferSnapshot,
                                expectedOffer = offer
                            ) {
                                RapidoStageOneTelemetry.recordFirstAcceptDispatch(stageOneAttemptId)
                            }
                        } else {
                            adapter.performAcceptWithResult(rootNode, offer.bookingId) {
                                RapidoStageOneTelemetry.recordFirstAcceptDispatch(stageOneAttemptId)
                            }
                        }
                        actionEndTime = System.currentTimeMillis()
                        when (rapidoResult) {
                            is com.example.platform.RapidoAcceptResult.Confirmed -> {
                                immediateRapidoConfirmed = true
                                acceptState = AcceptState.ACCEPT_CONFIRMED
                                actionSuccess = true
                                clicksDispatched = 1
                            }
                            is com.example.platform.RapidoAcceptResult.PendingConfirmation -> {
                                acceptState = AcceptState.PENDING_CONFIRMATION
                                actionSuccess = true
                                clicksDispatched = 1
                                registerPendingRapidoConfirmation(
                                    offer = offer,
                                    ruleResult = ruleResult,
                                    offerFingerprint = offerFingerprint,
                                    clickTimestamp = actionStartTime,
                                    customScreenshotRef = customScreenshotRef
                                )
                            }
                            is com.example.platform.RapidoAcceptResult.TakenByAnother -> {
                                acceptState = AcceptState.TAKEN_BY_ANOTHER
                                actionSuccess = false
                                // Rapido reports that another driver took the offer; this is
                                // not an Accept dispatch by Ride Boss and must not enter click metrics.
                                clicksDispatched = 0
                                Log.i(
                                    "RideBossRapidoSpeed",
                                    "[ACCEPT_NOT_DISPATCHED] outcome=TAKEN_BY_ANOTHER"
                                )
                                clearActionForBooking(offer.bookingId)
                                overlayManager.cleanState()
                            }
                            is com.example.platform.RapidoAcceptResult.Failed -> {
                                acceptState = AcceptState.ACCEPT_FAILED
                                actionSuccess = false
                                // A failed executor result is not proof that ACTION_CLICK or a
                                // verified gesture was dispatched. Keep click/history metrics truthful.
                                clicksDispatched = 0
                                val safeFailureReason = rapidoResult.reason
                                    .replace(Regex("[^A-Za-z0-9 _.-]"), "")
                                    .take(120)
                                    .ifBlank { "Unspecified executor failure" }
                                Log.w(
                                    "RideBossRapidoSpeed",
                                    "[ACCEPT_FAILED] reason=$safeFailureReason"
                                )
                                clearActionForBooking(offer.bookingId)
                                overlayManager.cleanState()
                            }
                        }
                    } else {
                        actionSuccess = if (adapter != null && rootNode != null) {
                            adapter.performAcceptWithNode(rootNode, offer.bookingId)
                        } else {
                            adapter?.performAccept(offer.bookingId ?: "") ?: false
                        }
                        actionEndTime = System.currentTimeMillis()
                        acceptState = if (actionSuccess || rootNode == null) AcceptState.ACCEPT_CONFIRMED else AcceptState.ACCEPT_FAILED
                        clicksDispatched = if (actionSuccess) 1 else 0
                        if (!actionSuccess && rootNode != null) {
                            clearActionForBooking(offer.bookingId)
                            overlayManager.cleanState()
                        }
                    }
                } else {
                    actionSuccess = false
                    acceptState = AcceptState.IGNORED
                    if (offer.platform == RidePlatform.OLA) {
                        if (isOlaProductionPaused) {
                            Log.i("RideBossOlaDiag", "Ola Auto-Accept is paused for MVP (Experimental / Coming Soon); skipping automatic tap.")
                        } else {
                            Log.i("RideBossOlaDiag", "Auto-Accept disabled; skipping tap for ${offer.bookingId}")
                        }
                    }
                }
            } else if (
                (isBadRideAlertCandidate(ruleResult) &&
                    !(ruleResult.appliedRule == "NO_GO_AREA_RULE" && ruleResult.decision == RuleDecision.IGNORE)) ||
                (offer.isBundleOrder && !filterConfig.isBundleOrdersEnabled)
            ) {
                acceptState = AcceptState.IGNORED
                val isBlockedBundle = offer.isBundleOrder && !filterConfig.isBundleOrdersEnabled
                // Every automatic Reject, including NO GO destinations, requires Auto Reject ON.
                // OFF leaves the recommendation visible but never dispatches a Reject action.
                // All live taps use the verified, order-card-local Accessibility target.
                val shouldAutoDecline = offer.platform == RidePlatform.RAPIDO &&
                        ruleResult.decision == RuleDecision.REJECT &&
                        filterConfig.isAutoDeclineBadRidesEnabled &&
                        !isBlockedBundle
                autoDeclineWasEligible = shouldAutoDecline


                if (shouldAutoDecline) {
                    currentCoroutineContext().ensureActive()
                    val rejectAdapter = offerDetector.getAdapterForPlatform(offer.platform)
                    actionSuccess = if (rejectAdapter != null && rootNode != null) {
                        rejectAdapter.performRejectWithNode(rootNode, offer.bookingId)
                    } else {
                        false
                    }
                    clicksDispatched = if (actionSuccess) 1 else 0
                    Log.i(
                        "RideBossRejectDiag",
                        "[AUTO REJECT] bookingId=${offer.bookingId} success=$actionSuccess reason='${ruleResult.reason}'"
                    )
                } else {
                    actionSuccess = false
                }
                actionEndTime = System.currentTimeMillis()



                if (offer.bookingId != null) {
                    if (shouldAutoDecline) {
                        // Never permanently dedupe a failed Auto Reject. Only a successful click is executed.
                        if (actionSuccess) {
                            markActionExecuted(offer.bookingId)
                        }
                    } else {
                        // Preserve existing alert-only dedupe behavior.
                        markActionExecuted(offer.bookingId)
                    }
                }
            }
            if (offer.bookingId != null) {
                if (offer.platform == RidePlatform.RAPIDO) {
                    if (acceptState == AcceptState.ACCEPT_CONFIRMED) {
                        markActionExecuted(offer.bookingId)
                    }
                } else {
                    markActionExecuted(offer.bookingId)
                }
            }
        }

        // Immediate positive confirmation does not enter the pending confirmation observer.
        // Queue the voice announcement here as well; pending accepts are announced later.
        if (immediateRapidoConfirmed && !alreadyProcessed) {
            queueConfirmedRapidoVoice(
                offer = offer,
                action = ruleResult.decision,
                offerFingerprint = offerFingerprint,
                clickTimestamp = actionStartTime
            )
        }

        // Speed diagnostics logging for Rapido
        if (offer.platform == RidePlatform.RAPIDO) {
            val tAction = if (actionEndTime > 0L) actionEndTime else System.currentTimeMillis()
            if (acceptState == AcceptState.PENDING_CONFIRMATION) {
                Log.i("RideBossRapidoSpeed", "[RAPIDO SPEED] [ACCEPT_CLICK_ATTEMPT] eventToClick=${tAction - tEvent}ms (eventToStart=${tStart - tEvent}ms, ruleEval=${tRule - tStart}ms, actionEval=${tAction - tRule}ms) | STATE=PENDING_CONFIRMATION")
            } else {
                Log.i("RideBossRapidoSpeed", "[RAPIDO SPEED] eventToStart=${tStart - tEvent}ms, ruleEval=${tRule - tStart}ms, actionEval=${tAction - tRule}ms, totalMs=${tAction - tEvent}ms | STATE=$acceptState")
            }
        }

        // 5.5. Sound Alert on Offer Evaluation: Play quick system chime once per offer decision ONLY when accept confirmed for Rapido
        val shouldPlayChime = if (offer.platform == RidePlatform.RAPIDO) {
            ruleResult.decision == RuleDecision.ACCEPT && acceptState == AcceptState.ACCEPT_CONFIRMED
        } else {
            ruleResult.decision == RuleDecision.ACCEPT
        }
        if (shouldPlayChime) {
            val soundOfferKey = offer.bookingId?.takeIf { it.isNotBlank() } ?: offerFingerprint
            if (!hasRecentlySoundedOffer(soundOfferKey)) {
                markOfferSounded(soundOfferKey)
                if (shouldPlayRideDecisionChime(cachedSoundEnabled, cachedQuietModeEnabled)) {
                    playDecisionChime()
                }
            }
        }

        val latencyMs = if (actionEndTime > 0L && actionStartTime > 0L) {
            (actionEndTime - actionStartTime).coerceAtLeast(0L)
        } else null

        // 7. Save to Local Room Database with Truthful Real Action History Status (deduplicated per offer)
        val historyEntity = if (!alreadyExecuted && !alreadyProcessed) {
            if (offer.platform == RidePlatform.RAPIDO && acceptState == AcceptState.PENDING_CONFIRMATION) {
                null
            } else {
                val truthfulDecision = when {
                    acceptState == AcceptState.ACCEPT_CONFIRMED -> "SUCCESS-ACCEPTED"
                    offer.isBundleOrder && !filterConfig.isBundleOrdersEnabled -> "SKIPPED"
                    ruleResult.decision == RuleDecision.ACCEPT &&
                        (acceptState == AcceptState.ACCEPT_FAILED || acceptState == AcceptState.TAKEN_BY_ANOTHER || !actionSuccess) ->
                        "ACCEPT DECISION"
                    ruleResult.decision == RuleDecision.SKIP -> "SKIPPED"
                    ruleResult.decision == RuleDecision.IGNORE -> "IGNORED"
                    ruleResult.decision == RuleDecision.REJECT && actionSuccess -> "REJECTED"
                    ruleResult.decision == RuleDecision.REJECT && autoDeclineWasEligible -> "REJECT FAILED"
                    ruleResult.decision == RuleDecision.REJECT -> "REJECT DECISION"
                    offer.isBundleOrder -> "SKIPPED"
                    else -> "IGNORED"
                }
                val record: suspend () -> RideHistoryEntity = { historyHook.recordEvaluatedRide(
                    input = offer,
                    result = ruleResult,
                    customScreenshotRef = customScreenshotRef,
                    actionExecuted = if (offer.platform == RidePlatform.RAPIDO) {
                        acceptState == AcceptState.ACCEPT_CONFIRMED ||
                                (ruleResult.decision == RuleDecision.REJECT && actionSuccess)
                    } else {
                        actionSuccess
                    },
                    truthfulDecision = truthfulDecision,
                    latencyMs = latencyMs,
                    clicksCount = clicksDispatched
                ) }
                if (liveRuntime) {
                    coordinatorScope.launch(Dispatchers.IO) {
                        try { record() } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (e: Exception) { Log.e("RideBossRuntime", "History write failed", e) }
                    }
                    null
                } else record()
            }
        } else {
            null
        }

        // 8. Trigger floating popup for ACCEPTED offer strictly after ACCEPT_CONFIRMED for Rapido
        val shouldShowAcceptedPopup = if (offer.platform == RidePlatform.RAPIDO) {
            ruleResult.decision == RuleDecision.ACCEPT && acceptState == AcceptState.ACCEPT_CONFIRMED
        } else {
            ruleResult.decision == RuleDecision.ACCEPT
        }
        if (!alreadyExecuted && !alreadyProcessed && shouldShowAcceptedPopup) {
            if (offer.platform == RidePlatform.RAPIDO) {
                Log.i("RideBossAcceptedPopup", "[ACCEPT_CONFIRMED_CALLBACK] bookingId=${offer.bookingId} platform=${offer.platform.name}")
            }
            val preActionSnapshot = offer.copy(
                pickupArea = sanitizeLocation(offer.pickupArea),
                dropArea = sanitizeLocation(offer.dropArea)
            )
            val confirmedRapidoAccept = offer.platform == RidePlatform.RAPIDO &&
                ruleResult.decision == RuleDecision.ACCEPT && acceptState == AcceptState.ACCEPT_CONFIRMED
            overlayManager.showOfferPopup(
                preActionSnapshot,
                ruleResult,
                autoDismissSeconds = 300,
                automationReminder = if (confirmedRapidoAccept) RAPIDO_ACCEPTED_AUTO_OFF_REMINDER else null
            )
            if (confirmedRapidoAccept) scheduleAutomationOffAfterConfirmedAccept()
        }

        // Bad Ride Alert is display-only and reports every newly evaluated order.
        // This runs after the accepted-order popup is queued, so the short banner can appear above it.
        val awaitingRapidoAcceptConfirmation =
            offer.platform == RidePlatform.RAPIDO &&
                ruleResult.decision == RuleDecision.ACCEPT &&
                acceptState == AcceptState.PENDING_CONFIRMATION
        if (!alreadyExecuted && !alreadyProcessed &&
            filterConfig.isAutoRejectBadOrdersEnabled &&
            !awaitingRapidoAcceptConfirmation
        ) {
            val alertTitle = when {
                offer.isBundleOrder && !filterConfig.isBundleOrdersEnabled -> "⏭️ Order skipped"
                ruleResult.appliedRule == "RAPIDO_MULTI_STOP_IGNORED" -> "⏭️ Multi-Stop skipped"
                ruleResult.decision == RuleDecision.ACCEPT -> when (acceptState) {
                    AcceptState.ACCEPT_CONFIRMED -> "✅ ACCEPTED"
                    AcceptState.PENDING_CONFIRMATION -> "⏳ Accept pending"
                    AcceptState.ACCEPT_FAILED -> "⚠️ Accept failed"
                    AcceptState.TAKEN_BY_ANOTHER -> "ℹ️ Taken by another"
                    else -> "Ride matched"
                }
                ruleResult.decision == RuleDecision.REJECT -> when {
                    actionSuccess -> "Rejected"
                    autoDeclineWasEligible -> "⚠️ Reject not confirmed"
                    else -> "Reject Suggested"
                }
                ruleResult.decision == RuleDecision.SKIP -> "⏭️ Order skipped"
                else -> "Ignored"
            }

            val stableOrderId = offer.bookingId?.takeIf { it.isNotBlank() } ?: offerFingerprint
            val alertReason = if (offer.isBundleOrder && !filterConfig.isBundleOrdersEnabled) {
                "Bundle Orders OFF"
            } else {
                ruleResult.reason
            }

            overlayManager.showBadRideAlert(
                orderId = stableOrderId,
                title = alertTitle,
                reason = alertReason,
                dropDistanceKm = offer.dropDistanceKm,
                platform = offer.platform
            )
        }

        return RideProcessingResult(
            offer = offer,
            ruleResult = ruleResult,
            historyEntity = historyEntity,
            isAccessAllowed = true,
            popupData = overlayManager.activePopup.value,
            actionExecuted = actionSuccess,
            acceptState = acceptState
        )
    }


    private suspend fun failDriverReviewAction(
        bookingId: String,
        pending: PendingDriverReview,
        reason: String
    ): Boolean {
        synchronized(driverReviewLock) { pendingDriverReviews.remove(bookingId) }
        val now = System.currentTimeMillis()
        val label = if (pending.ruleResult.decision == RuleDecision.ACCEPT) {
            "ACCEPT DECISION"
        } else {
            "REJECT DECISION"
        }
        val timeDetails = "Detected ${formatDriverReviewTime(pending.offer.detectedTimestamp)} • " +
            "Decision ${formatDriverReviewTime(pending.decisionTimestamp)} • " +
            "Driver confirmation ${formatDriverReviewTime(now)}"
        try {
            historyHook.recordEvaluatedRide(
                input = pending.offer,
                result = pending.ruleResult.copy(reason = "$reason • $timeDetails"),
                actionExecuted = false,
                truthfulDecision = label,
                latencyMs = (now - pending.offer.detectedTimestamp).coerceAtLeast(0L),
                clicksCount = 0
            )
        } catch (error: Exception) {
            Log.e("RideBossRapidoReview", "Could not record failed driver action for $bookingId", error)
        }
        overlayManager.cleanState("driver_review_validation_failed")
        return false
    }

    /**
     * Dispatches a Rapido Reject only after the driver confirms the review overlay.
     * Both the initial root and the executor's bounded retry root must still describe
     * the exact card that was reviewed. A click is not reported as a rejection until
     * Rapido supplies a new positive rejection result and the reviewed card is gone.
     */
    suspend fun confirmDriverReviewedAction(
        bookingId: String,
        requestedAction: RuleDecision,
        currentOffer: RideRuleInput?,
        freshRoot: Any?,
        validateFreshRoot: (android.view.accessibility.AccessibilityNodeInfo) -> Boolean
    ): Boolean {
        val pending = synchronized(driverReviewLock) {
            pendingDriverReviews[bookingId]?.takeIf { !it.actionInProgress }?.also {
                it.actionInProgress = true
            }
        } ?: return false

        val root = freshRoot as? android.view.accessibility.AccessibilityNodeInfo
            ?: return failDriverReviewAction(bookingId, pending, "Fresh Rapido offer window is unavailable")
        if (requestedAction != RuleDecision.REJECT ||
            pending.ruleResult.decision != RuleDecision.REJECT ||
            pending.offer.platform != RidePlatform.RAPIDO
        ) {
            return failDriverReviewAction(bookingId, pending, "Confirmed action does not match the pending Rapido REJECT decision")
        }
        if (System.currentTimeMillis() - pending.createdAt > 300_000L) {
            return failDriverReviewAction(bookingId, pending, "Driver review expired; the offer must be reviewed again")
        }
        if (!RidePreferencesRepository.isRideBossRunningFast) {
            return failDriverReviewAction(bookingId, pending, "Ride Boss was stopped before confirmation")
        }
        val currentConfig = try {
            preferencesRepository.filterConfig.first()
        } catch (error: Exception) {
            return failDriverReviewAction(bookingId, pending, "Could not verify the current Auto Reject setting")
        }
        if (!currentConfig.isAutoDeclineBadRidesEnabled) {
            return failDriverReviewAction(bookingId, pending, "Auto Reject was turned off before confirmation")
        }
        if (!root.packageName?.toString().equals(
                RideAccessibilityService.RAPIDO_CAPTAIN_PACKAGE,
                ignoreCase = true
            ) ||
            root.windowId != pending.windowId ||
            currentOffer == null ||
            !isSameLiveRapidoOfferCard(pending.offer, currentOffer)
        ) {
            return failDriverReviewAction(bookingId, pending, "The visible Rapido offer no longer matches the reviewed card")
        }
        val initialRootIsValid = try {
            validateFreshRoot(root)
        } catch (_: Exception) {
            false
        }
        if (!initialRootIsValid) {
            return failDriverReviewAction(bookingId, pending, "Fresh Rapido card validation failed; no Reject action was sent")
        }

        val adapter = offerDetector.getAdapterForPlatform(RidePlatform.RAPIDO) as? RapidoAdapter
            ?: return failDriverReviewAction(bookingId, pending, "Rapido Reject executor is unavailable")
        val beforeActionSnapshot = DefaultRapidoActionExecutor.captureVisibleTextSnapshot(root)
        if (beforeActionSnapshot.isEmpty()) {
            return failDriverReviewAction(bookingId, pending, "Could not capture the current Rapido screen before Reject")
        }

        val clickDispatched = try {
            adapter.performRejectWithValidatedFreshRoot(
                root,
                bookingId,
                validateFreshRoot
            ) { reviewedCard ->
                val cardOffer = try { adapter.parseNodeHierarchy(reviewedCard) } catch (_: Exception) { null }
                cardOffer != null && isSameLiveRapidoOfferCard(
                    pending.offer,
                    cardOffer.copy(isMultiStopOrder = pending.offer.isMultiStopOrder)
                )
            }
        } catch (error: Exception) {
            Log.e("RideBossRapidoReview", "Confirmed Reject dispatch failed for $bookingId", error)
            false
        }
        if (!clickDispatched) {
            return failDriverReviewAction(bookingId, pending, "The reviewed card's local Reject control could not be safely activated")
        }

        // The tap has happened. Dedupe immediately so a delayed UI event cannot issue a second Reject.
        markActionExecuted(bookingId)
        val observationDeadline = System.currentTimeMillis() + 5_000L
        var confirmedMarker: String? = null
        while (System.currentTimeMillis() < observationDeadline) {
            currentCoroutineContext().ensureActive()
            delay(100L)
            val observedRoot = RideAccessibilityService.getActivePlatformRootNode(
                RideAccessibilityService.RAPIDO_CAPTAIN_PACKAGE
            ) ?: continue
            if (!observedRoot.packageName?.toString().equals(
                    RideAccessibilityService.RAPIDO_CAPTAIN_PACKAGE,
                    ignoreCase = true
                )
            ) continue

            val observedOffer = try { adapter.parseNodeHierarchy(observedRoot) } catch (_: Exception) { null }
            val reviewedCardStillVisible = observedOffer != null &&
                isSameLiveRapidoOfferCard(pending.offer, observedOffer.copy(
                    isMultiStopOrder = pending.offer.isMultiStopOrder
                ))
            val observation = DefaultRapidoActionExecutor.checkRejectConfirmationObservation(
                rootNode = observedRoot,
                previousTextSnapshot = beforeActionSnapshot,
                reviewedOfferCardStillVisible = reviewedCardStillVisible
            )
            if (observation.status == RapidoRejectObservationStatus.REJECTED) {
                confirmedMarker = observation.matchedMarker
                break
            }
        }

        synchronized(driverReviewLock) { pendingDriverReviews.remove(bookingId) }
        val now = System.currentTimeMillis()
        val isConfirmed = confirmedMarker != null
        val resultReason = if (isConfirmed) {
            "Driver confirmed REJECT; Rapido showed '$confirmedMarker' and the reviewed offer card disappeared"
        } else {
            "Driver confirmed REJECT and the card-local tap was dispatched, but Rapido did not show an explicit final rejection result within 5 seconds"
        }
        try {
            historyHook.recordEvaluatedRide(
                input = pending.offer,
                result = pending.ruleResult.copy(reason = "$resultReason • Confirmed at ${formatDriverReviewTime(now)}"),
                actionExecuted = isConfirmed,
                truthfulDecision = if (isConfirmed) "REJECT_CONFIRMED" else "REJECT PENDING",
                latencyMs = (now - pending.offer.detectedTimestamp).coerceAtLeast(0L),
                clicksCount = 1
            )
        } catch (error: Exception) {
            Log.e("RideBossRapidoReview", "Could not record confirmed driver Reject for $bookingId", error)
        }
        overlayManager.cleanState("driver_action_dispatched")
        Log.i(
            "RideBossRapidoReview",
            "[DRIVER CONFIRMED REJECT] bookingId=$bookingId clickDispatched=true confirmed=$isConfirmed marker=$confirmedMarker"
        )
        return isConfirmed
    }

    suspend fun processRawAccessibilityOffer(
        packageName: String,
        nodeTexts: List<String>,
        rootNode: Any? = null,
        overrideUser: UserProfile? = null
    ): RideProcessingResult? {
        if (!packageName.equals(RideAccessibilityService.RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)) return null
        val detectedOffer = offerDetector.detectOffer(packageName, nodeTexts) ?: return null
        if (detectedOffer.platform != RidePlatform.RAPIDO) return null
        return processOffer(
            detectedOffer,
            rootNode = rootNode,
            overrideUser = overrideUser,
            liveRuntime = true
        )
    }
}
