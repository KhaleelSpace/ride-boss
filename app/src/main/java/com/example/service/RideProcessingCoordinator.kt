package com.example.service

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.example.database.RideHistoryEntity
import com.example.model.AcceptState
import com.example.model.GoToGroup
import com.example.model.NoGoArea
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RidePopupData
import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import com.example.model.RuleDecision
import com.example.model.UserProfile
import com.example.model.withAdminOnlyPickupGuard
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

/** Pure bounded-recovery decision, shared by coordinator and regression tests. */
internal object RapidoRecoveryGuard {
    // A successful initial dispatch is observation-only, never a second tap.
    // Failed ACTION_CLICK is handled by the existing initial executor fallback.
    fun mayAttempt(
        pending: Boolean,
        alreadyAttempted: Boolean,
        elapsedMs: Long,
        observation: RapidoObservationStatus,
        initialDispatchSucceeded: Boolean = true
    ): Boolean = pending && !initialDispatchSucceeded && !alreadyAttempted &&
        elapsedMs >= 0L && observation == RapidoObservationStatus.NONE
}

/** A global Rapido screen cannot own multiple pending offers.
 * The already-dispatched offer is confirmed only by strong post-accept UI
 * after its original card has departed. Rapido may change Accessibility
 * window IDs or skip the transitional screen entirely after acceptance.
 * Foreground and package checks remain mandatory for live confirmation.
 */
internal object RapidoConfirmationOwnership {
    fun belongsTo(
        pending: PendingRapidoOffer,
        root: Any?,
        activeCount: Int,
        foregroundSafe: Boolean = RideAccessibilityService.isRapidoLiveContextSafe() == true
    ): Boolean =
        activeCount == 1 &&
        (!pending.requiresLiveOwnership || (
            root is AccessibilityNodeInfo &&
            root.packageName?.toString() == "com.rapido.rider" &&
            pending.offer.bookingId?.startsWith("RL_") == true &&
            foregroundSafe
        ))

    fun mayConfirm(
        pending: PendingRapidoOffer,
        root: Any?,
        activeCount: Int,
        observation: RapidoObservationStatus,
        originalCardDeparted: Boolean,
        foregroundSafe: Boolean = RideAccessibilityService.isRapidoLiveContextSafe() == true
    ): Boolean =
        belongsTo(pending, root, activeCount, foregroundSafe) &&
            observation == RapidoObservationStatus.CONFIRMED &&
            originalCardDeparted
}

data class PendingRapidoOffer(
    val offer: RideRuleInput,
    val ruleResult: RideRuleResult,
    val offerFingerprint: String,
    val clickTimestamp: Long,
    val maxWaitMs: Long = 15_000L,
    val customScreenshotRef: String? = null,
    val pendingStartedElapsedMs: Long = SystemClock.elapsedRealtime(),
    val pendingStartedElapsedNs: Long = SystemClock.elapsedRealtimeNanos(),
    var recoveryAttempted: Boolean = false,
    var dispatchedClicks: Int = 1,
    val boundWindowId: Int? = null,
    val requiresLiveOwnership: Boolean = false,
    @Volatile var sawMatchingTransition: Boolean = false,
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

    private data class RuntimeRules(
        val config: RideFilterConfig,
        val noGo: List<NoGoArea>,
        val goTo: List<GoToGroup>
    )
    private val cachedRules = kotlinx.coroutines.flow.MutableStateFlow<RuntimeRules?>(null)
    private val coordinatorScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    @Volatile private var cachedEngineEnabled = true
    @Volatile private var cachedEngineReady = appConfigRepository == null
    @Volatile private var cachedSoundEnabled = true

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
    }

    fun isRuntimeReady(): Boolean = cachedRules.value != null && cachedEngineReady
    fun getActiveFilterConfig(): RideFilterConfig =
        (cachedRules.value?.config ?: RideFilterConfig())
            .withAdminOnlyPickupGuard(authRepository.currentUserValue)
    fun close() {
        clearPendingConfirmationsForTesting()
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
    }

    fun hasRecentlyProcessedOffer(fingerprint: String, now: Long = System.currentTimeMillis()): Boolean {
        synchronized(processedOffersLock) {
            val iterator = processedOffersCache.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (now - entry.value > 60_000L) {
                    iterator.remove()
                }
            }
            val lastTime = processedOffersCache[fingerprint]
            return lastTime != null && (now - lastTime) < OFFER_DEDUPE_COOLDOWN_MS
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

    // The attempted card must have departed before strong confirmation.
    // Rapido may switch Accessibility windows post-click; window ID is not ownership.
    // A still-visible actionable offer is not evidence of an awarded ride.
    private fun originalCardDeparted(pending: PendingRapidoOffer, root: Any?): Boolean {
        if (!pending.requiresLiveOwnership) return true
        val window = root as? AccessibilityNodeInfo ?: return false
        if (!RapidoConfirmationOwnership.belongsTo(pending, window, 1)) return false
        val rapido = offerDetector.getAdapterForPlatform(RidePlatform.RAPIDO)
            as? com.example.platform.RapidoAdapter ?: return false
        val currentCards = rapido.parseVisibleOfferCards(window)
        return currentCards.none { com.example.platform.RapidoExactCardMatch.same(pending.offer, it.offer) }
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

    /** Rapido may still process an initial successful click while its CTA remains.
     * Refresh events observe confirmation only; they never dispatch another Accept.
     */
    fun onRapidoAccessibilityRefresh(receivedNs: Long) {
        val hasRelevantPending = synchronized(pendingConfirmationsLock) {
            pendingConfirmations.values.any { receivedNs > it.pendingStartedElapsedNs }
        }
        if (!hasRelevantPending) return
        coordinatorScope.launch {
            val root = try { activeNodeSupplier?.invoke() } catch (_: Exception) { null }
            if (root != null) {
                Log.i("RideBossAcceptTrace", "R0 checkNs=" +
                    SystemClock.elapsedRealtimeNanos() + " source=event mode=observation_only")
                checkPendingConfirmations(root)
            }
        }
    }

    fun registerPendingRapidoConfirmation(
        offer: RideRuleInput,
        ruleResult: RideRuleResult,
        offerFingerprint: String,
        clickTimestamp: Long = System.currentTimeMillis(),
        maxWaitMs: Long = 15_000L,
        customScreenshotRef: String? = null,
        initialFallbackUsed: Boolean = false,
        boundWindowId: Int? = null,
        requiresLiveOwnership: Boolean = false
    ) {
        val pending = PendingRapidoOffer(
            offer = offer,
            ruleResult = ruleResult,
            offerFingerprint = offerFingerprint,
            clickTimestamp = clickTimestamp,
            maxWaitMs = maxWaitMs,
            customScreenshotRef = customScreenshotRef,
            recoveryAttempted = initialFallbackUsed,
            dispatchedClicks = if (initialFallbackUsed) 2 else 1,
            boundWindowId = boundWindowId,
            requiresLiveOwnership = requiresLiveOwnership
        )

        synchronized(pendingConfirmationsLock) {
            pendingConfirmations[offerFingerprint] = pending
            offer.bookingId?.takeIf { it.isNotBlank() }?.let {
                pendingConfirmationsByBookingId[it] = pending
            }
        }

        Log.i("RideBossRapidoSpeed", "[RAPIDO SPEED] [PENDING_CONFIRMATION] Registered confirmation observer for ${offer.bookingId ?: offerFingerprint} with maxWaitMs=${maxWaitMs}")

        // If the first server-checking transition arrived before the pending
        // observer registration, capture it now without another physical click.
        if (requiresLiveOwnership) {
            val initialRoot = try { activeNodeSupplier?.invoke() } catch (_: Exception) { null }
            if (RapidoConfirmationOwnership.belongsTo(pending, initialRoot, 1) &&
                DefaultRapidoActionExecutor.checkConfirmationObservation(initialRoot).status ==
                    RapidoObservationStatus.TRANSITIONAL &&
                originalCardDeparted(pending, initialRoot)) {
                pending.sawMatchingTransition = true
            }
        }

        // No post-dispatch retry. Initial executor already handled any failed
        // ACTION_CLICK with its bounded fresh-node/verified-gesture fallbacks.
        Log.i("RideBossAcceptTrace", "R0 pending=observation_only initialActionCount=" +
            pending.dispatchedClicks + " initialFallbackUsed=" + initialFallbackUsed +
            " dispatchedClicks=" + pending.dispatchedClicks)

        val job = coordinatorScope.launch {
            val pollIntervalMs = 150L
            var isDone = false
            while (!isDone && (SystemClock.elapsedRealtime() - pending.pendingStartedElapsedMs) <= maxWaitMs) {
                delay(pollIntervalMs)
                val activeRoot = activeNodeSupplier?.invoke()
                val ownershipCount = getPendingConfirmationsCount()
                if (activeRoot != null &&
                    RapidoConfirmationOwnership.belongsTo(pending, activeRoot, ownershipCount)) {
                    val observation = DefaultRapidoActionExecutor.checkConfirmationObservation(activeRoot)
                    when (observation.status) {
                        RapidoObservationStatus.CONFIRMED -> {
                            if (RapidoConfirmationOwnership.mayConfirm(
                                    pending, activeRoot, ownershipCount, observation.status,
                                    originalCardDeparted(pending, activeRoot))) {
                                isDone = true
                                onRapidoConfirmed(pending, observation.matchedMarker ?: "active ride")
                            } else {
                                Log.i("RideBossAcceptTrace", "R0 unownedConfirmation=ignored offer=" +
                                    pending.offer.bookingId)
                            }
                        }
                        RapidoObservationStatus.TAKEN_BY_ANOTHER -> {
                            isDone = true
                            onRapidoFailed(pending, isTakenByAnother = true, marker = observation.matchedMarker ?: "taken by another")
                        }
                        RapidoObservationStatus.TRANSITIONAL -> {
                            if (originalCardDeparted(pending, activeRoot)) {
                                pending.sawMatchingTransition = true
                            }
                            Log.i("RideBossAcceptTrace", "R0 transitionalMarker=" +
                                observation.matchedMarker + " dispatchedClicks=" + pending.dispatchedClicks)
                            Log.i("RideBossRapidoSpeed", "[RAPIDO SPEED] [TRANSITIONAL_STATE] '${observation.matchedMarker}' observed at +${System.currentTimeMillis() - clickTimestamp}ms post-click | STATE=PENDING_CONFIRMATION")
                        }
                        RapidoObservationStatus.NONE -> {}
                    }
                }
                if (synchronized(pendingConfirmationsLock) {
                        pendingConfirmations[pending.offerFingerprint] !== pending
                    }) {
                    isDone = true
                }
            }

            if (!isDone) {
                // Check once more at the bounded deadline to avoid treating a
                // just-arrived post-accept screen as an unconfirmed timeout.
                val finalRoot = try { activeNodeSupplier?.invoke() } catch (_: Exception) { null }
                val finalObservation = DefaultRapidoActionExecutor.checkConfirmationObservation(finalRoot)
                val ownsFinal = RapidoConfirmationOwnership.belongsTo(
                    pending, finalRoot, getPendingConfirmationsCount())
                when {
                    ownsFinal && finalObservation.status == RapidoObservationStatus.CONFIRMED &&
                        RapidoConfirmationOwnership.mayConfirm(
                            pending, finalRoot, getPendingConfirmationsCount(),
                            finalObservation.status, originalCardDeparted(pending, finalRoot)) ->
                        onRapidoConfirmed(pending, finalObservation.matchedMarker ?: "active ride")
                    ownsFinal && finalObservation.status == RapidoObservationStatus.TAKEN_BY_ANOTHER ->
                        onRapidoFailed(pending, true, finalObservation.matchedMarker ?: "taken by another")
                    else -> {
                        val totalElapsed = System.currentTimeMillis() - clickTimestamp
                Log.w("RideBossRapidoSpeed", "[RAPIDO SPEED] [CONFIRMATION_TIMEOUT] Bounded wait elapsed (${totalElapsed}ms) without positive confirmation. Failing safe. | STATE=ACCEPT_FAILED")
                onRapidoFailed(pending, isTakenByAnother = false, marker = "Confirmation timeout after ${totalElapsed}ms")
                    }
                }
            }
        }
        pending.job = job
    }

    suspend fun checkPendingConfirmations(rootNode: Any?): Boolean {
        val candidates = synchronized(pendingConfirmationsLock) {
            pendingConfirmations.values.toList()
        }
        // Never broadcast a global successful screen to multiple unrelated offers.
        if (candidates.size != 1 || rootNode == null) return false
        val pending = candidates.single()
        if (!RapidoConfirmationOwnership.belongsTo(pending, rootNode, candidates.size)) {
            Log.i("RideBossAcceptTrace", "R0 observationNotOwned=" + pending.offer.bookingId)
            return false
        }
        val observation = DefaultRapidoActionExecutor.checkConfirmationObservation(rootNode)
        return when (observation.status) {
            RapidoObservationStatus.CONFIRMED -> {
                if (!RapidoConfirmationOwnership.mayConfirm(
                        pending, rootNode, candidates.size, observation.status,
                        originalCardDeparted(pending, rootNode))) {
                    Log.i("RideBossAcceptTrace", "R0 unrelatedAcceptedMarkerIgnored=" +
                        observation.matchedMarker + " offer=" + pending.offer.bookingId)
                    false
                } else {
                    onRapidoConfirmed(pending, observation.matchedMarker ?: "active ride")
                    true
                }
            }
            RapidoObservationStatus.TAKEN_BY_ANOTHER -> {
                onRapidoFailed(pending, true, observation.matchedMarker ?: "taken by another")
                true
            }
            RapidoObservationStatus.TRANSITIONAL -> {
                if (originalCardDeparted(pending, rootNode)) {
                    pending.sawMatchingTransition = true
                }
                Log.i("RideBossAcceptTrace", "R0 transitionalMarker=" +
                    observation.matchedMarker + " offer=" + pending.offer.bookingId)
                false
            }
            RapidoObservationStatus.NONE -> false
        }
    }

    suspend fun onRapidoConfirmed(pending: PendingRapidoOffer, marker: String) = withContext(NonCancellable) {
        synchronized(pendingConfirmationsLock) {
            if (pendingConfirmations[pending.offerFingerprint] !== pending) return@withContext
            pendingConfirmations.remove(pending.offerFingerprint)
            pending.offer.bookingId?.takeIf { it.isNotBlank() }?.let { id ->
                if (pendingConfirmationsByBookingId[id] === pending) pendingConfirmationsByBookingId.remove(id)
            }
        }

        val now = System.currentTimeMillis()
        Log.i("RideBossAcceptTrace", "T6 confirmedNs=" + SystemClock.elapsedRealtimeNanos() +
            " confirmationMarker=" + marker + " R3 final=CONFIRMED dispatchedClicks=" + pending.dispatchedClicks)
        val eventToClick = (pending.clickTimestamp - pending.offer.detectedTimestamp).coerceAtLeast(0L)
        val clickToConfirm = (now - pending.clickTimestamp).coerceAtLeast(0L)
        val totalMs = (now - pending.offer.detectedTimestamp).coerceAtLeast(0L)

        Log.i("RideBossRapidoSpeed", "[RAPIDO SPEED] [ACCEPT_CONFIRMED] eventToClick=${eventToClick}ms, clickToConfirm=${clickToConfirm}ms, totalMs=${totalMs}ms (marker='$marker') | STATE=ACCEPT_CONFIRMED")
        Log.i("RideBossAcceptedPopup", "[ACCEPT_CONFIRMED_CALLBACK] bookingId=${pending.offer.bookingId} platform=${pending.offer.platform.name}")

        // 1. Authoritatively mark action executed so duplicates are blocked
        pending.offer.bookingId?.takeIf { it.isNotBlank() }?.let { markActionExecuted(it) }

        // 2. Exactly once: Room Database History recorded as SUCCESS-ACCEPTED
        try {
            historyHook.recordEvaluatedRide(
                input = pending.offer,
                result = pending.ruleResult,
                customScreenshotRef = pending.customScreenshotRef,
                actionExecuted = true,
                truthfulDecision = "SUCCESS-ACCEPTED",
                latencyMs = clickToConfirm,
                clicksCount = pending.dispatchedClicks
            )
        } catch (e: Exception) {
            Log.e("RideProcessingCoordinator", "Failed to record history on confirm", e)
        }

        // 3. Exactly once: Play accepted sound chime
        val soundOfferKey = pending.offer.bookingId?.takeIf { it.isNotBlank() } ?: pending.offerFingerprint
        if (!hasRecentlySoundedOffer(soundOfferKey)) {
            markOfferSounded(soundOfferKey)
            try {
                if (preferencesRepository.soundAlertsEnabled.first()) {
                    playDecisionChime()
                }
            } catch (_: Exception) {}
        }

        // 4. Exactly once: Show RAPIDO ACCEPTED popup with 05:00 countdown timer
        val preActionSnapshot = pending.offer.copy(
            pickupArea = sanitizeLocation(pending.offer.pickupArea),
            dropArea = sanitizeLocation(pending.offer.dropArea)
        )
        overlayManager.showOfferPopup(preActionSnapshot, pending.ruleResult, autoDismissSeconds = 300)

        // Cancel background poller job safely after all confirmation side effects are dispatched
        try {
            pending.job?.cancel()
        } catch (_: Exception) {}
    }

    suspend fun onRapidoFailed(pending: PendingRapidoOffer, isTakenByAnother: Boolean, marker: String) = withContext(NonCancellable) {
        synchronized(pendingConfirmationsLock) {
            if (pendingConfirmations[pending.offerFingerprint] !== pending) return@withContext
            pendingConfirmations.remove(pending.offerFingerprint)
            pending.offer.bookingId?.takeIf { it.isNotBlank() }?.let { id ->
                if (pendingConfirmationsByBookingId[id] === pending) pendingConfirmationsByBookingId.remove(id)
            }
        }

        val now = System.currentTimeMillis()
        Log.i("RideBossAcceptTrace", "R3 final=" +
            (if (isTakenByAnother) "TAKEN_BY_ANOTHER" else "NOT_CONFIRMED") +
            " timeNs=" + SystemClock.elapsedRealtimeNanos() +
            " dispatchedClicks=" + pending.dispatchedClicks)
        val totalMs = (now - pending.offer.detectedTimestamp).coerceAtLeast(0L)

        if (isTakenByAnother) {
            Log.i("RideBossRapidoSpeed", "[RAPIDO SPEED] [TAKEN_BY_ANOTHER] '$marker' observed at +${now - pending.clickTimestamp}ms post-click, totalMs=${totalMs}ms | STATE=TAKEN_BY_ANOTHER")
        }

        pending.offer.bookingId?.takeIf { it.isNotBlank() }?.let { clearActionForBooking(it) }
        overlayManager.cleanState(if (isTakenByAnother) "taken_by_another" else "accept_failed")

        // Room Database History recorded as ACCEPT DECISION (displays as IGNORED)
        try {
            historyHook.recordEvaluatedRide(
                input = pending.offer,
                result = pending.ruleResult.copy(reason = if (isTakenByAnother) marker else "Accept not confirmed within 15s"),
                customScreenshotRef = pending.customScreenshotRef,
                actionExecuted = false,
                truthfulDecision = "ACCEPT DECISION",
                latencyMs = now - pending.clickTimestamp,
                clicksCount = pending.dispatchedClicks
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
        customScreenshotRef: String? = null,
        overrideAutoAccept: Boolean? = null,
        liveRuntime: Boolean = false,
        exactRapidoCard: AccessibilityNodeInfo? = null,
        latencyTrace: com.example.platform.RapidoAcceptLatencyTrace? = null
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
        // Live configuration is already subscribed to StateFlow; never block an
        // eligible offer waiting on Room or DataStore. Missing snapshot fails safe.
        val rules = if (liveRuntime) {
            cachedRules.value ?: return RideProcessingResult(
                offer = offer,
                ruleResult = RideRuleResult(
                    decision = RuleDecision.IGNORE,
                    reason = "Ride Boss live settings not ready",
                    appliedRule = "LIVE_RULE_SNAPSHOT_UNAVAILABLE"),
                historyEntity = null,
                isAccessAllowed = false,
                accessDenialReason = "Live filter snapshot unavailable",
                acceptState = AcceptState.IGNORED
            )
        } else RuntimeRules(
            preferencesRepository.filterConfig.first(),
            areaRepository.noGoAreas.first(),
            areaRepository.goToGroups.first()
        )
        val filterConfig = rules.config.withAdminOnlyPickupGuard(currentUser)
        val noGoAreas = rules.noGo
        val goToGroups = rules.goTo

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

        // 5. Evaluate Rule Engine Deterministically (Fastest Mode, Filters, Areas)
        val offerFingerprint = generateOfferFingerprint(offer)
        val duplicateReason = when {
            hasPendingConfirmationForBooking(offer.bookingId) -> "PENDING_CONFIRMATION"
            hasRecentlyExecutedAction(offer.bookingId) -> "ACTION_ALREADY_EXECUTED"
            hasRecentlyProcessedOffer(offerFingerprint) -> "PROCESSED_FINGERPRINT_25S"
            else -> null
        }
        val alreadyProcessed = duplicateReason != null
        if (alreadyProcessed) {
            Log.i("RideBossDetection", "RAPIDO_DUPLICATE_SUPPRESSED_COORDINATOR: $duplicateReason")
            val blockedPickup = ruleEngine.evaluateAdminPickupReject(offer, filterConfig)
            val cachedRuleResult = blockedPickup ?: if (offer.platform == RidePlatform.RAPIDO &&
                filterConfig.pickupRejectGuardEnabled && !filterConfig.adminFlexFilterEnabled) {
                ruleEngine.evaluatePickupRejectGuard(offer, filterConfig, noGoAreas, goToGroups)
            } else ruleEngine.evaluateRide(
                input = offer,
                filterConfig = filterConfig,
                noGoAreas = noGoAreas,
                goToGroups = goToGroups
            )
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

        // Manual Choice overrides Quick Random, all auto-accept families,
        // Bundle/Multi-Stop OFF gates and global fare/drop Auto Reject.
        // NO GO is evaluated first by the same complete-location matcher.
        val blockedPickup = ruleEngine.evaluateAdminPickupReject(offer, filterConfig)
        val ruleResult = blockedPickup ?: if (offer.platform == RidePlatform.RAPIDO &&
            filterConfig.pickupRejectGuardEnabled && !filterConfig.adminFlexFilterEnabled) {
            ruleEngine.evaluatePickupRejectGuard(offer, filterConfig, noGoAreas, goToGroups)
        } else ruleEngine.evaluateRide(
            input = offer,
            filterConfig = filterConfig,
            noGoAreas = noGoAreas,
            goToGroups = goToGroups
        )
        val tRule = System.currentTimeMillis()
        latencyTrace?.ruleEvaluatedNs = SystemClock.elapsedRealtimeNanos()
        if (offer.platform == RidePlatform.RAPIDO) {
            Log.i("RideBossAcceptTrace", "T2 eligibilityDecidedNs=" +
                SystemClock.elapsedRealtimeNanos() + " eligible=" + (ruleResult.decision == RuleDecision.ACCEPT))
        }

        // Rapido matching rides should auto-accept whenever Ride Boss is actively running.
        // The old AUTO_ACCEPT_ENABLED preference is no longer exposed in the Filters UI, so a
        // stale saved false value must not silently disable the live Accept action.
        val isAutoAcceptEnabled = overrideAutoAccept ?: isBossRunning
        val autoAcceptSource = if (overrideAutoAccept != null) {
            "overrideAutoAccept"
        } else {
            "Ride Boss running($isBossRunning); hidden legacy autoAccept preference ignored"
        }


        // 6. Trigger Overlay Popup & Safe Verified Live Action Execution
        var actionSuccess = false
        var clicksDispatched = 0
        var actionStartTime = 0L
        var actionEndTime = 0L
        var acceptState = if (ruleResult.decision == RuleDecision.ACCEPT) AcceptState.ACCEPT_ATTEMPTED else AcceptState.IGNORED
        val alreadyExecuted = hasRecentlyExecutedAction(offer.bookingId)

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
                        // Keep the existing eligibility recheck before physical Accept.
                        // Only AFTER approval, restore the original-root direct click route.
                        val latestRules = if (liveRuntime) cachedRules.value else null
                        val latestAcceptable = !liveRuntime || (latestRules != null &&
                            (if (latestRules === rules) {
                                // Cached rule snapshot has not changed; still revoke an Admin
                                // override if the authenticated role changed before the click.
                                if (filterConfig.adminFlexFilterEnabled &&
                                    authRepository.currentUserValue?.isAdminAccount() != true)
                                    RuleDecision.IGNORE else ruleResult.decision
                            } else {
                                val latestConfig = latestRules.config
                                    .withAdminOnlyPickupGuard(authRepository.currentUserValue)
                                (ruleEngine.evaluateAdminPickupReject(offer, latestConfig)
                                    ?: if (offer.platform == RidePlatform.RAPIDO &&
                                        latestConfig.pickupRejectGuardEnabled &&
                                        !latestConfig.adminFlexFilterEnabled) {
                                        ruleEngine.evaluatePickupRejectGuard(
                                            offer, latestConfig, latestRules.noGo, latestRules.goTo
                                        )
                                    } else {
                                        ruleEngine.evaluateRide(
                                            offer, latestConfig, latestRules.noGo, latestRules.goTo
                                        )
                                    }).decision
                            }) == RuleDecision.ACCEPT)
                        val rapidoResult = when {
                            !latestAcceptable -> com.example.platform.RapidoAcceptResult.Failed(
                                "Offer became filtered before action")
                            liveRuntime && hasPendingConfirmations() ->
                                com.example.platform.RapidoAcceptResult.Failed(
                                    "Another Rapido offer is pending confirmation")
                            liveRuntime && rootNode is AccessibilityNodeInfo -> {
                                // Historical working path: original live hierarchy, clickable
                                // parent ACTION_CLICK, then immediate Accept CTA fallback.
                                // Dispatch success is NOT confirmation; observer handles History.
                                val dispatched = adapter.performAcceptWithNode(rootNode, offer.bookingId)
                                // Record monotonic timings only AFTER the physical first
                                // click attempt. Diagnostic formatting must not delay it.
                                latencyTrace?.apply {
                                    dispatchedNs = SystemClock.elapsedRealtimeNanos()
                                    logAfterDispatch(dispatched)
                                }
                                if (dispatched) {
                                    com.example.platform.RapidoAcceptResult.PendingConfirmation
                                } else {
                                    com.example.platform.RapidoAcceptResult.Failed(
                                        "Direct Rapido Accept physical dispatch failed")
                                }
                            }
                            liveRuntime -> com.example.platform.RapidoAcceptResult.Failed(
                                "Live Rapido card is unverified")
                            else -> adapter.performAcceptWithResult(rootNode, offer.bookingId)
                        }
                        actionEndTime = System.currentTimeMillis()
                        when (rapidoResult) {
                            is com.example.platform.RapidoAcceptResult.Confirmed -> {
                                acceptState = AcceptState.ACCEPT_CONFIRMED
                                actionSuccess = true
                                clicksDispatched = 1
                            }
                            is com.example.platform.RapidoAcceptResult.PendingConfirmation,
                            is com.example.platform.RapidoAcceptResult.PendingAfterFallback -> {
                                acceptState = AcceptState.PENDING_CONFIRMATION
                                actionSuccess = true
                                clicksDispatched = if (rapidoResult is
                                    com.example.platform.RapidoAcceptResult.PendingAfterFallback) 2 else 1
                                registerPendingRapidoConfirmation(
                                    offer = offer,
                                    ruleResult = ruleResult,
                                    offerFingerprint = offerFingerprint,
                                    clickTimestamp = actionEndTime,
                                    customScreenshotRef = customScreenshotRef,
                                    initialFallbackUsed = rapidoResult is
                                        com.example.platform.RapidoAcceptResult.PendingAfterFallback,
                                    boundWindowId = (rootNode as? AccessibilityNodeInfo)?.windowId,
                                    requiresLiveOwnership = liveRuntime
                                )
                            }
                            is com.example.platform.RapidoAcceptResult.TakenByAnother -> {
                                acceptState = AcceptState.TAKEN_BY_ANOTHER
                                actionSuccess = false
                                clicksDispatched = 1
                                clearActionForBooking(offer.bookingId)
                                overlayManager.cleanState()
                            }
                            is com.example.platform.RapidoAcceptResult.Failed -> {
                                acceptState = AcceptState.ACCEPT_FAILED
                                actionSuccess = false
                                // A failed dispatch is not evidence of a completed click.
                                clicksDispatched = 0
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
                ruleResult.decision == RuleDecision.REJECT ||
                (!filterConfig.pickupRejectGuardEnabled &&
                    offer.isBundleOrder && !filterConfig.isBundleOrdersEnabled)
            ) {
                acceptState = AcceptState.IGNORED
                val isBlockedBundle = (!filterConfig.pickupRejectGuardEnabled ||
                    filterConfig.adminFlexFilterEnabled) &&
                    offer.isBundleOrder && !filterConfig.isBundleOrdersEnabled
                val isGuardReject = filterConfig.pickupRejectGuardEnabled &&
                    !filterConfig.adminFlexFilterEnabled &&
                    ruleResult.decision == RuleDecision.REJECT &&
                    ruleResult.appliedRule.startsWith("PICKUP_GUARD_")
                val isPickupBlockReject = filterConfig.adminPickupRejectEnabled &&
                    ruleResult.decision == RuleDecision.REJECT &&
                    ruleResult.appliedRule == "ADMIN_PICKUP_BLOCK_RULE"
                // Both explicitly enabled Admin modes may physically reject.
                // Unrelated failed-filter rejects still follow Ride Controls.
                val shouldAutoDecline = offer.platform == RidePlatform.RAPIDO &&
                    (isGuardReject || isPickupBlockReject ||
                        (filterConfig.isAutoDeclineBadRidesEnabled && !isBlockedBundle))
                val shouldShowBadRideAlert = (isPickupBlockReject ||
                    !filterConfig.pickupRejectGuardEnabled || filterConfig.adminFlexFilterEnabled) &&
                    (filterConfig.isAutoRejectBadOrdersEnabled || isBlockedBundle)

                if (shouldAutoDecline) {
                    currentCoroutineContext().ensureActive()
                    val rejectAdapter = offerDetector.getAdapterForPlatform(offer.platform)
                    // An in-flight guard change may lower/raise the limit or
                    // disable Manual Choice while an offer is processed. Never
                    // reject using a stale guard decision.
                    val latestGuardRules =
                        if ((isGuardReject || isPickupBlockReject) && liveRuntime) cachedRules.value else null
                    val latestGuardConfig = latestGuardRules?.config
                        ?.withAdminOnlyPickupGuard(authRepository.currentUserValue)
                    val guardStillRejects = !isGuardReject || !liveRuntime ||
                        (latestGuardRules != null && latestGuardConfig != null &&
                            latestGuardConfig.pickupRejectGuardEnabled &&
                            !latestGuardConfig.adminFlexFilterEnabled &&
                            ruleEngine.evaluatePickupRejectGuard(
                                offer, latestGuardConfig, latestGuardRules.noGo, latestGuardRules.goTo
                            ).decision == RuleDecision.REJECT)
                    val pickupBlockStillRejects = !isPickupBlockReject || !liveRuntime ||
                        (latestGuardRules != null && latestGuardConfig != null &&
                            latestGuardConfig.adminPickupRejectEnabled &&
                            ruleEngine.evaluateAdminPickupReject(
                                offer, latestGuardConfig
                            )?.appliedRule == "ADMIN_PICKUP_BLOCK_RULE")
                    actionSuccess = if (!guardStillRejects || !pickupBlockStillRejects) {
                        Log.i("RideBossRejectDiag",
                            "[GUARD] Stale reject cancelled before click: ${offer.bookingId}")
                        false
                    } else if (liveRuntime && offer.platform == RidePlatform.RAPIDO) {
                        // A filtered card must never send a reject/decline action
                        // to an unrelated card in the same Rapido window.
                        (rejectAdapter as? com.example.platform.RapidoAdapter)
                            ?.takeIf { rootNode is AccessibilityNodeInfo }
                            ?.performRejectForExactCard(
                                offer, (rootNode as AccessibilityNodeInfo).windowId, exactRapidoCard,
                                suppliedRoot = rootNode
                            ) ?: false
                    } else if (rejectAdapter != null && rootNode != null) {
                        // Synthetic/non-live tests keep the legacy mock contract.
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

                if (shouldShowBadRideAlert) {
                    val stableOrderId = offer.bookingId?.takeIf { it.isNotBlank() } ?: offerFingerprint
                    overlayManager.showBadRideAlert(
                        orderId = stableOrderId,
                        title = if (shouldAutoDecline && actionSuccess) {
                            "Bad Ride Detected - Auto Rejected"
                        } else {
                            "Bad Ride Detected - Ignored"
                        },
                        reason = if (isBlockedBundle) "Bundle Order" else ruleResult.reason
                    )
                }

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

        // A near/manual-choice ride has no physical action, popup or confirmation
        // timer. Its SKIP result is truthful in History; it is never Accepted,
        // Filtered or Not Confirmed merely for being inspected.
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
                val soundEnabled = cachedSoundEnabled
                if (soundEnabled) {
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
                    ruleResult.decision == RuleDecision.ACCEPT &&
                        (acceptState == AcceptState.ACCEPT_FAILED || acceptState == AcceptState.TAKEN_BY_ANOTHER || !actionSuccess) ->
                        "ACCEPT DECISION"
                    ruleResult.decision == RuleDecision.REJECT && actionSuccess -> "REJECTED"
                    ruleResult.decision == RuleDecision.REJECT || offer.isBundleOrder -> "IGNORED"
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
            overlayManager.showOfferPopup(preActionSnapshot, ruleResult, autoDismissSeconds = 300)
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

    suspend fun processRawAccessibilityOffer(
        packageName: String,
        nodeTexts: List<String>,
        rootNode: Any? = null,
        overrideUser: UserProfile? = null
    ): RideProcessingResult? {
        if (!packageName.equals(RideAccessibilityService.RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)) return null
        val detectedOffer = offerDetector.detectOffer(packageName, nodeTexts) ?: return null
        if (detectedOffer.platform != RidePlatform.RAPIDO) return null
        return processOffer(detectedOffer, rootNode = rootNode, overrideUser = overrideUser)
    }
}
