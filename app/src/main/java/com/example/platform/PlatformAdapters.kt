package com.example.platform

import android.graphics.Rect
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.service.RideAccessibilityService
import java.util.UUID

interface PlatformAdapter {
    val platform: RidePlatform
    val packageName: String
    val isAppInstalled: Boolean

    fun isMatchingPackage(pkg: String): Boolean
    fun parseRideEvent(rawPayload: Any): RideRuleInput?
    fun parseNodeTexts(texts: List<String>): RideRuleInput?
    fun parseNodeHierarchy(rootNode: Any?): RideRuleInput? = null
    fun performAcceptWithNode(rootNode: Any?, bookingId: String? = null): Boolean = false
    fun performRejectWithNode(rootNode: Any?, bookingId: String? = null): Boolean = false
    fun performSkipWithNode(rootNode: Any?, bookingId: String? = null): Boolean = false
    suspend fun performAccept(bookingId: String): Boolean
    suspend fun performReject(bookingId: String): Boolean
    suspend fun performSkip(bookingId: String): Boolean
}

sealed class RapidoAcceptResult {
    object Confirmed : RapidoAcceptResult()
    object PendingConfirmation : RapidoAcceptResult()
    data class TakenByAnother(val message: String) : RapidoAcceptResult()
    data class Failed(val reason: String) : RapidoAcceptResult()
}

enum class RapidoObservationStatus {
    CONFIRMED,
    TRANSITIONAL,
    TAKEN_BY_ANOTHER,
    NONE
}

data class RapidoConfirmationObservation(
    val status: RapidoObservationStatus,
    val matchedMarker: String? = null
)

enum class RapidoRejectObservationStatus {
    REJECTED,
    TRANSITIONAL,
    NONE
}

data class RapidoRejectConfirmationObservation(
    val status: RapidoRejectObservationStatus,
    val matchedMarker: String? = null
)

interface RapidoActionExecutor {
    fun performAccept(rootNode: Any?, bookingId: String? = null): Boolean
    fun performReject(rootNode: Any?, bookingId: String? = null): Boolean
    fun verifyStateTransition(rootNode: Any?): Boolean
    fun performAcceptAndVerify(rootNode: Any?, bookingId: String? = null): RapidoAcceptResult {
        return if (performAccept(rootNode, bookingId)) RapidoAcceptResult.Confirmed else RapidoAcceptResult.Failed("Action failed")
    }
}

class DefaultRapidoActionExecutor : RapidoActionExecutor {

    companion object {
        private const val DIAG_TAG = "RideBossRapidoSpeed"
        private const val REJECT_DIAG_TAG = "RideBossRejectDiag"
        private val ACCEPT_VIEW_IDS = listOf(
            "com.rapido.rider:id/btn_accept",
            "com.rapido.rider:id/accept_button",
            "com.rapido.rider:id/btnAccept",
            "com.rapido.rider:id/button_accept",
            "com.rapido.rider:id/layout_accept",
            "com.rapido.rider:id/acceptOrderBtn",
            "com.rapido.rider:id/accept_order",
            "com.rapido.rider:id/accept_ride_button",
            "com.rapido.rider:id/btn_accept_ride",
            "com.rapido.rider:id/btn_accept_order",
            "com.rapido.rider:id/accept_btn",
            "com.rapido.rider:id/action_accept",
            "com.rapido.rider:id/cta_accept",
            "com.rapido.rider:id/tv_accept"
        )
        private val ACCEPT_VIEW_ID_PRIORITIES = ACCEPT_VIEW_IDS.withIndex()
            .associate { it.value.lowercase() to it.index }
        private val ACCEPT_WORD_REGEX = Regex("""\baccept\b""", RegexOption.IGNORE_CASE)
        private val ACCEPT_PATTERN = Regex(
            """^(?:tap\s*to\s*|swipe\s*to\s*)?accept(?:\s*(?:ride|order|booking|trip))?$""",
            RegexOption.IGNORE_CASE
        )

        // Stable view IDs for Rapido Reject/Decline
        private val REJECT_VIEW_IDS = listOf(
            "com.rapido.rider:id/btn_reject",
            "com.rapido.rider:id/reject_button",
            "com.rapido.rider:id/btn_decline",
            "com.rapido.rider:id/decline_button",
            "com.rapido.rider:id/btnReject",
            "com.rapido.rider:id/btnDecline",
            "com.rapido.rider:id/rejectOrderBtn",
            "com.rapido.rider:id/declineOrderBtn",
            "com.rapido.rider:id/layout_reject",
            "com.rapido.rider:id/layout_decline",
            "com.rapido.rider:id/button_reject",
            "com.rapido.rider:id/button_decline",
            "com.rapido.rider:id/tv_reject",
            "com.rapido.rider:id/tv_decline"
        )

        // Explicit failure markers: order taken by another captain
        val TAKEN_BY_ANOTHER_KEYWORDS = listOf(
            "already accepted by another captain",
            "order is already accepted by another captain",
            "order is already accepted",
            "already accepted by another",
            "already accepted",
            "order accepted by another",
            "accepted by another",
            "taken by another",
            "order is no longer available",
            "order missed",
            "captain assigned",
            "another captain"
        )

        // Transitional keywords during server-side order assignment (keep pending confirmation)
        val TRANSITIONAL_KEYWORDS = listOf(
            "thanks for accepting",
            "checking order status",
            "please wait",
            "assigning order",
            "accepting order",
            "checking status",
            "assigning"
        )

        // Strong positive confirmation state markers (active ride / captain navigation)
        val STRONG_ACCEPTED_KEYWORDS = listOf(
            "go to pickup zone", "go to pickup",
            "pickup zone", "arrived", "arrived at pickup", "customer details",
            "navigate to pickup", "reach pickup", "pickup otp", "start ride",
            "order accepted", "trip details", "cancel ride", "call customer",
            "ongoing ride", "navigate", "customer", "trip", "pickup location",
            "message customer", "send message", "reach customer", "reach destination"
        )
        val ACCEPTED_STATE_KEYWORDS = STRONG_ACCEPTED_KEYWORDS

        fun checkConfirmationObservation(
            rootNode: Any?,
            expectedDropArea: String? = null
        ): RapidoConfirmationObservation {
            val texts = mutableListOf<String>()
            when (rootNode) {
                is AccessibilityNodeInfo -> extractNodeTextsBounded(rootNode, texts, maxDepth = 12)
                is List<*> -> rootNode.forEach { it?.toString()?.trim()?.let { s -> if (s.isNotEmpty()) texts.add(s) } }
                is String -> texts.add(rootNode)
            }
            if (texts.isEmpty()) return RapidoConfirmationObservation(RapidoObservationStatus.NONE)
            val combined = texts.joinToString(" ").lowercase()

            // 1. Explicit failure evidence: Order taken by another captain (immediate hard negative)
            val hardNegative = TAKEN_BY_ANOTHER_KEYWORDS.firstOrNull { combined.contains(it) }
            if (hardNegative != null) {
                return RapidoConfirmationObservation(RapidoObservationStatus.TAKEN_BY_ANOTHER, hardNegative)
            }

            // 2. Rapido can also move directly to the active drop-navigation screen.
            // "Go to drop" is positive only when the active screen's visible destination
            // matches the exact offer being confirmed; this prevents a different pending
            // offer from being marked accepted by an unrelated active ride screen.
            val hasPostAcceptDropScreen =
                (combined.contains("go to drop") &&
                    (combined.contains("drop location") || combined.contains("complete ride"))) ||
                    (combined.contains("complete ride") && combined.contains("drop location"))
            if (hasPostAcceptDropScreen) {
                return if (matchesExpectedDropArea(combined, expectedDropArea)) {
                    RapidoConfirmationObservation(RapidoObservationStatus.CONFIRMED, "go to drop")
                } else {
                    RapidoConfirmationObservation(RapidoObservationStatus.NONE)
                }
            }

            // Rapido may move directly to its post-accept "Auto Order Details" screen
            // without exposing one of the older navigation markers. Treat this as
            // confirmed only when it is paired with order-detail structure so a
            // generic details label alone cannot create a false positive.
            val hasPostAcceptOrderDetails =
                combined.contains("auto order details") &&
                    (combined.contains("pickup and drop info") || combined.contains("order id"))
            if (hasPostAcceptOrderDetails) {
                return RapidoConfirmationObservation(
                    RapidoObservationStatus.CONFIRMED,
                    "auto order details"
                )
            }

            val positive = STRONG_ACCEPTED_KEYWORDS.firstOrNull { combined.contains(it) }
            if (positive != null) {
                return RapidoConfirmationObservation(RapidoObservationStatus.CONFIRMED, positive)
            }

            // 3. Transitional state: Thanks for accepting / Checking order status
            val transitional = TRANSITIONAL_KEYWORDS.firstOrNull { combined.contains(it) }
            if (transitional != null) {
                return RapidoConfirmationObservation(RapidoObservationStatus.TRANSITIONAL, transitional)
            }

            return RapidoConfirmationObservation(RapidoObservationStatus.NONE)
        }

        private val DROP_AREA_MATCH_STOP_WORDS = setOf(
            "area", "drop", "location", "colony", "hyderabad", "telangana", "india",
            "road", "near", "opposite", "behind", "the", "and"
        )

        private fun normalizeConfirmationText(value: String): String =
            value.lowercase(java.util.Locale.ROOT)
                .replace(Regex("[^a-z0-9]+"), " ")
                .trim()
                .replace(Regex("\\s+"), " ")

        private fun matchesExpectedDropArea(combinedText: String, expectedDropArea: String?): Boolean {
            val expected = expectedDropArea?.takeIf { it.isNotBlank() }
                ?.let(::normalizeConfirmationText)
                ?: return false
            val actual = normalizeConfirmationText(combinedText)
            if (expected.length < 4) return false
            if (actual.contains(expected)) return true

            val distinctiveTokens = expected.split(' ')
                .filter { it.length >= 4 && it !in DROP_AREA_MATCH_STOP_WORDS }
                .distinct()
            if (distinctiveTokens.size < 2) return false
            val matched = distinctiveTokens.count { token -> actual.contains(token) }
            val required = maxOf(2, kotlin.math.ceil(distinctiveTokens.size * 0.6).toInt())
            return matched >= required
        }

        private val STRONG_REJECTED_KEYWORDS = listOf(
            "order rejected successfully",
            "ride rejected successfully",
            "offer rejected successfully",
            "order declined successfully",
            "ride declined successfully",
            "offer declined successfully",
            "you have rejected this order",
            "you declined this order",
            "order has been rejected",
            "ride has been rejected"
        )
        private val REJECT_TRANSITIONAL_KEYWORDS = listOf(
            "rejecting order",
            "declining order",
            "processing rejection",
            "processing decline",
            "please wait while we process your rejection"
        )

        /**
         * A separate reject observer keeps the Accept result state machine unchanged.
         * Only positive Rapido result phrases count as a completed rejection.
         */
        fun captureVisibleTextSnapshot(rootNode: AccessibilityNodeInfo): Set<String> {
            if (!rootNode.packageName?.toString().equals("com.rapido.rider", ignoreCase = true)) return emptySet()
            val texts = mutableListOf<String>()
            extractNodeTextsBounded(rootNode, texts, maxDepth = 12)
            return texts.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        }

        fun checkRejectConfirmationObservation(
            rootNode: Any?,
            previousTextSnapshot: Set<String> = emptySet(),
            reviewedOfferCardStillVisible: Boolean = false
        ): RapidoRejectConfirmationObservation {
            val texts = mutableListOf<String>()
            when (rootNode) {
                is AccessibilityNodeInfo -> {
                    if (!rootNode.packageName?.toString().equals("com.rapido.rider", ignoreCase = true)) {
                        return RapidoRejectConfirmationObservation(RapidoRejectObservationStatus.NONE)
                    }
                    extractNodeTextsBounded(rootNode, texts, maxDepth = 12)
                }
                is List<*> -> rootNode.forEach { it?.toString()?.trim()?.let { value -> if (value.isNotEmpty()) texts.add(value) } }
                is String -> texts.add(rootNode)
            }
            if (texts.isEmpty()) return RapidoRejectConfirmationObservation(RapidoRejectObservationStatus.NONE)
            val combined = texts.joinToString(" ").lowercase()
            val beforeAction = previousTextSnapshot.joinToString(" ").lowercase()
            val positive = STRONG_REJECTED_KEYWORDS.firstOrNull { marker ->
                combined.contains(marker) && !beforeAction.contains(marker)
            }
            if (positive != null && !reviewedOfferCardStillVisible) {
                return RapidoRejectConfirmationObservation(RapidoRejectObservationStatus.REJECTED, positive)
            }
            val transitional = REJECT_TRANSITIONAL_KEYWORDS.firstOrNull { combined.contains(it) }
            if (transitional != null) {
                return RapidoRejectConfirmationObservation(RapidoRejectObservationStatus.TRANSITIONAL, transitional)
            }
            return RapidoRejectConfirmationObservation(RapidoRejectObservationStatus.NONE)
        }

        fun isRapidoBundleOrder(rootNode: AccessibilityNodeInfo?, cardTexts: List<String> = emptyList()): Boolean {
            val combined = cardTexts.joinToString(" ").lowercase()
            if (combined.contains("bundle order") || combined.contains("bundled order")) {
                return true
            }
            val hasOrder1 = cardTexts.any { it.contains("order 1", ignoreCase = true) || it.matches(Regex("""(?i)\border\s*1\b""")) }
            val hasOrder2 = cardTexts.any { it.contains("order 2", ignoreCase = true) || it.matches(Regex("""(?i)\border\s*2\b""")) }
            if (hasOrder1 && hasOrder2) {
                return true
            }
            if (rootNode != null) {
                val windowTexts = mutableListOf<String>()
                extractNodeTextsBounded(rootNode, windowTexts, maxDepth = 4)
                val combinedWindow = windowTexts.joinToString(" ").lowercase()
                if (combinedWindow.contains("bundle order") || combinedWindow.contains("bundled order")) {
                    return true
                }
                val winOrder1 = windowTexts.any { it.contains("order 1", ignoreCase = true) || it.matches(Regex("""(?i)\border\s*1\b""")) }
                val winOrder2 = windowTexts.any { it.contains("order 2", ignoreCase = true) || it.matches(Regex("""(?i)\border\s*2\b""")) }
                if (winOrder1 && winOrder2) {
                    return true
                }
            }
            return false
        }

        private fun extractNodeTextsBounded(node: AccessibilityNodeInfo?, output: MutableList<String>, maxDepth: Int, currentDepth: Int = 0) {
            if (node == null || currentDepth > maxDepth) return
            val text = node.text?.toString()?.trim()
            if (!text.isNullOrEmpty()) output.add(text)
            val desc = node.contentDescription?.toString()?.trim()
            if (!desc.isNullOrEmpty() && desc != text) output.add(desc)
            val count = try { node.childCount } catch (_: Exception) { 0 }
            for (i in 0 until count) {
                val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
                extractNodeTextsBounded(child, output, maxDepth, currentDepth + 1)
            }
        }
    }

    var activeNodeSupplier: (() -> AccessibilityNodeInfo?)? = {
        RideAccessibilityService.getActivePlatformRootNode("com.rapido.rider")
    }

    private val rejectInFlight = mutableSetOf<String>()
    private val rejectInFlightLock = Any()
    @Volatile var onAcceptActionDispatched: (() -> Unit)? = null

    // Used only during a driver-confirmed Reject. The existing executor's bounded
    // retry is retained, but its retry root must still represent the reviewed card.
    private val validatedRejectRootChecks =
        java.util.concurrent.ConcurrentHashMap<String, (AccessibilityNodeInfo) -> Boolean>()
    private val validatedRejectCardChecks =
        java.util.concurrent.ConcurrentHashMap<String, (AccessibilityNodeInfo) -> Boolean>()

    fun performRejectWithValidatedFreshRoot(
        rootNode: Any?,
        bookingId: String?,
        validateFreshRoot: (AccessibilityNodeInfo) -> Boolean,
        isReviewedCard: (AccessibilityNodeInfo) -> Boolean
    ): Boolean {
        val key = bookingId?.takeIf { it.isNotBlank() } ?: return false
        val initialRoot = rootNode as? AccessibilityNodeInfo ?: return false
        val reviewedCardSelector: (AccessibilityNodeInfo) -> Boolean = { candidate ->
            runCatching { isReviewedCard(candidate) }.getOrDefault(false)
        }
        val guardedFreshRootCheck: (AccessibilityNodeInfo) -> Boolean = { candidate ->
            runCatching {
                validateFreshRoot(candidate) &&
                    findReviewedAcceptNode(candidate, reviewedCardSelector)?.let {
                        countValidRejectTargets(candidate, it) == 1
                    } == true
            }.getOrDefault(false)
        }
        if (!guardedFreshRootCheck(initialRoot)) return false
        if (validatedRejectRootChecks.putIfAbsent(key, guardedFreshRootCheck) != null) return false
        if (validatedRejectCardChecks.putIfAbsent(key, reviewedCardSelector) != null) {
            validatedRejectRootChecks.remove(key, guardedFreshRootCheck)
            return false
        }
        return try {
            performReject(initialRoot, key)
        } finally {
            validatedRejectRootChecks.remove(key, guardedFreshRootCheck)
            validatedRejectCardChecks.remove(key, reviewedCardSelector)
        }
    }


    /**
     * Snapshot fast path. This is intentionally separate from the protected legacy executor:
     * it dispatches only the exact, refreshed node from the already-validated order card, then
     * returns PendingConfirmation so the existing independent Rapido observer owns confirmation.
     */
    fun performAcceptWithPrevalidatedNode(
        rootNode: Any?,
        bookingId: String?,
        acceptNode: AccessibilityNodeInfo,
        cardContainer: AccessibilityNodeInfo
    ): RapidoAcceptResult {
        val root = rootNode as? AccessibilityNodeInfo
            ?: return RapidoAcceptResult.Failed("Rapido root is null or invalid")
        if (RideAccessibilityService.isRapidoLiveContextSafe() == false) {
            Log.w(DIAG_TAG, "[FAST ACCEPT BLOCKED] Rapido Captain is not the foreground app")
            return RapidoAcceptResult.Failed("Rapido Captain is not foreground")
        }

        fun belongsToCard(candidate: AccessibilityNodeInfo): Boolean {
            var current: AccessibilityNodeInfo? = candidate
            var depth = 0
            while (current != null && depth <= 12) {
                if (current == cardContainer) return true
                current = try { current.parent } catch (_: Exception) { null }
                depth++
            }
            return false
        }

        if (!cardContainer.packageName?.toString().equals("com.rapido.rider", ignoreCase = true) ||
            cardContainer.windowId != root.windowId ||
            !runCatching { cardContainer.refresh() }.getOrDefault(false) ||
            !belongsToCard(acceptNode) ||
            !isFreshRapidoAcceptTarget(root, acceptNode)
        ) {
            return RapidoAcceptResult.Failed("Prevalidated Accept target is stale or no longer belongs to this order card")
        }

        val clickableNode = findClickableTarget(acceptNode, stopAtAncestor = cardContainer) ?: acceptNode
        if (!belongsToCard(clickableNode) ||
            !isFreshRapidoAcceptTarget(root, acceptNode) ||
            !isFreshRapidoClickTarget(root, clickableNode) ||
            (clickableNode != acceptNode && isContainerOrOversizedTarget(clickableNode, cardContainer))
        ) {
            return RapidoAcceptResult.Failed("Prevalidated clickable target is no longer safe")
        }

        // Keep diagnostics structural and privacy-safe: never emit Rapido card/customer text.
        val acceptBounds = Rect()
        val clickableBounds = Rect()
        runCatching { acceptNode.getBoundsInScreen(acceptBounds) }
        runCatching { clickableNode.getBoundsInScreen(clickableBounds) }
        Log.i(
            DIAG_TAG,
            " [FAST ACCEPT TARGET] exactClass=${acceptNode.className} " +
                "exactViewId=${acceptNode.viewIdResourceName} exactBounds=$acceptBounds " +
                "exactClickable=${isClickableOrHasClickAction(acceptNode)} " +
                "actionClass=${clickableNode.className} actionViewId=${clickableNode.viewIdResourceName} " +
                "actionBounds=$clickableBounds actionClickable=${isClickableOrHasClickAction(clickableNode)}"
        )

        // Prefer the exact semantic Accept CTA. A Rapido clickable ancestor can report
        // ACTION_CLICK success without activating its child control; use it only as a
        // bounded same-card fallback after the exact CTA declines the action.
        var dispatched = if (isClickableOrHasClickAction(acceptNode)) {
            try {
                acceptNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }
        Log.i(DIAG_TAG, "[FAST ACCEPT EXACT CTA CLICK] success=$dispatched bounds=$acceptBounds")

        if (!dispatched && clickableNode != acceptNode &&
            belongsToCard(clickableNode) &&
            !isContainerOrOversizedTarget(clickableNode, cardContainer) &&
            isFreshRapidoClickTarget(root, clickableNode)
        ) {
            dispatched = try {
                clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } catch (_: Exception) {
                false
            }
            Log.i(DIAG_TAG, "[FAST ACCEPT CLICKABLE PARENT FALLBACK] success=$dispatched bounds=$clickableBounds")
        }

        // Preserve Ride Boss's previously working gesture fallback: tap the freshly
        // validated semantic Accept control itself. The clickable parent is still preferred
        // for ACTION_CLICK, but its geometry is not substituted for the known Accept target.
        if (!dispatched &&
            belongsToCard(acceptNode) &&
            isFreshRapidoAcceptTarget(root, acceptNode)
        ) {
            val bounds = Rect()
            try {
                acceptNode.getBoundsInScreen(bounds)
            } catch (_: Exception) {
                bounds.setEmpty()
            }
            val safeBounds = !bounds.isEmpty && bounds.width() >= 24 && bounds.height() >= 24 &&
                acceptNode.isEnabled && acceptNode.isVisibleToUser &&
                belongsToCard(acceptNode)
            if (safeBounds) {
                Log.i(DIAG_TAG, "[FAST ACCEPT GESTURE] Using refreshed semantic Accept bounds=$bounds bookingId=$bookingId")
                dispatched = RideAccessibilityService.dispatchLastResortTap(
                    bounds.exactCenterX(),
                    bounds.exactCenterY()
                )
            } else {
                Log.w(DIAG_TAG, "[FAST ACCEPT GESTURE BLOCKED] Semantic Accept bounds/node not safe bounds=$bounds bookingId=$bookingId")
            }
        }

        if (!dispatched) {
            return RapidoAcceptResult.Failed("Prevalidated Rapido Accept target did not dispatch")
        }

        onAcceptActionDispatched?.invoke()
        Log.i(DIAG_TAG, "[FAST ACCEPT DISPATCHED] exact parsed card target dispatched; awaiting independent Rapido confirmation bookingId=$bookingId")
        return RapidoAcceptResult.PendingConfirmation
    }

    fun isFreshRapidoAcceptTarget(
        rootNode: AccessibilityNodeInfo,
        acceptNode: AccessibilityNodeInfo
    ): Boolean {
        return try {
            if (!rootNode.packageName?.toString().equals("com.rapido.rider", ignoreCase = true) ||
                !acceptNode.packageName?.toString().equals("com.rapido.rider", ignoreCase = true) ||
                rootNode.windowId != acceptNode.windowId
            ) return false
            if (!rootNode.refresh() || !acceptNode.refresh()) return false
            acceptNode.isEnabled && acceptNode.isVisibleToUser && isValidAcceptNode(acceptNode)
        } catch (_: Exception) {
            false
        }
    }

    private fun isFreshRapidoClickTarget(
        rootNode: AccessibilityNodeInfo,
        actionNode: AccessibilityNodeInfo
    ): Boolean {
        return try {
            if (!actionNode.packageName?.toString().equals("com.rapido.rider", ignoreCase = true) ||
                rootNode.windowId != actionNode.windowId
            ) return false
            if (!actionNode.refresh()) return false
            actionNode.isEnabled && actionNode.isVisibleToUser
        } catch (_: Exception) {
            false
        }
    }

    override fun performAcceptAndVerify(rootNode: Any?, bookingId: String?): RapidoAcceptResult {
        val node = rootNode as? AccessibilityNodeInfo ?: return RapidoAcceptResult.Failed("Root node is null or invalid")
        if (RideAccessibilityService.isRapidoLiveContextSafe() == false) {
            Log.w(DIAG_TAG, "[ACCEPT BLOCKED] Rapido Captain is not the foreground app")
            return RapidoAcceptResult.Failed("Rapido Captain is not foreground")
        }

        // Bundle eligibility is decided by RideRuleEngine from the saved Bundle Orders toggle.
        // The executor only performs an already-approved action.
        if (isRapidoBundleOrder(node)) {
            Log.i(DIAG_TAG, "[ACCEPT] Bundle Order reached approved action executor.")
        }

        var targetNode = findAcceptNode(node) ?: return RapidoAcceptResult.Failed("Accept button not found")
        var clickableNode = findClickableTarget(targetNode) ?: targetNode

        fun dispatchActionClick(actionNode: AccessibilityNodeInfo, acceptNode: AccessibilityNodeInfo): Boolean {
            var dispatched = try {
                actionNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } catch (e: Exception) {
                false
            }

            if (!dispatched && actionNode != acceptNode) {
                dispatched = try {
                    acceptNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                } catch (e: Exception) {
                    false
                }
            }
            if (dispatched) onAcceptActionDispatched?.invoke()
            return dispatched
        }

        var clickDispatched = dispatchActionClick(clickableNode, targetNode)

        // Accessibility nodes can become stale between detection and action. Make one bounded
        // retry against the current Rapido hierarchy before falling back to a gesture tap.
        if (!clickDispatched) {
            val freshRoot = try { activeNodeSupplier?.invoke() } catch (_: Exception) { null }
            val freshTarget = freshRoot?.let { findAcceptNode(it) }
            if (freshTarget != null) {
                targetNode = freshTarget
                clickableNode = findClickableTarget(freshTarget) ?: freshTarget
                clickDispatched = dispatchActionClick(clickableNode, freshTarget)
                Log.i(DIAG_TAG, "[ACCEPT RETRY] Fresh Rapido Accept node ACTION_CLICK success=$clickDispatched bookingId=$bookingId")
            }
        }

        // Some Rapido builds expose the visible Accept CTA but reject ACTION_CLICK. In that case,
        // tap only the center of the already-verified visible Accept node. The service itself
        // re-checks that Rapido Captain is still the foreground app before dispatching the gesture.
        if (!clickDispatched) {
            val bounds = Rect()
            try {
                targetNode.getBoundsInScreen(bounds)
            } catch (_: Exception) {
                bounds.setEmpty()
            }

            val safeBounds = !bounds.isEmpty &&
                    bounds.width() >= 24 &&
                    bounds.height() >= 24 &&
                    targetNode.isEnabled &&
                    targetNode.isVisibleToUser

            if (safeBounds) {
                val tapX = bounds.exactCenterX()
                val tapY = bounds.exactCenterY()
                Log.i(
                    DIAG_TAG,
                    "[ACCEPT GESTURE FALLBACK] Verified Rapido Accept bounds=$bounds center=($tapX,$tapY) bookingId=$bookingId"
                )
                clickDispatched = RideAccessibilityService.dispatchLastResortTap(tapX, tapY)
                if (clickDispatched) onAcceptActionDispatched?.invoke()
                Log.i(DIAG_TAG, "[ACCEPT GESTURE RESULT] success=$clickDispatched bookingId=$bookingId")
            } else {
                Log.w(
                    DIAG_TAG,
                    "[ACCEPT GESTURE BLOCKED] Accept bounds/node not safe for gesture bounds=$bounds bookingId=$bookingId"
                )
            }
        }

        if (!clickDispatched) {
            return RapidoAcceptResult.Failed("Failed to dispatch click action or verified gesture tap")
        }

        // Fast non-blocking verification: Check if window already displays positive confirmation or hard negative
        val observation = checkConfirmationObservation(node)
        return when (observation.status) {
            RapidoObservationStatus.CONFIRMED -> {
                Log.i(DIAG_TAG, "[ACCEPT RESULT] Immediate positive confirmation: ${observation.matchedMarker}")
                RapidoAcceptResult.Confirmed
            }
            RapidoObservationStatus.TAKEN_BY_ANOTHER -> {
                Log.i(DIAG_TAG, "[ACCEPT RESULT] Immediate order taken by another: ${observation.matchedMarker}")
                RapidoAcceptResult.TakenByAnother("Sorry, order is already accepted by another captain")
            }
            RapidoObservationStatus.TRANSITIONAL -> {
                Log.i(DIAG_TAG, "[ACCEPT RESULT] Immediate transitional state: ${observation.matchedMarker}. Entering PENDING_CONFIRMATION.")
                RapidoAcceptResult.PendingConfirmation
            }
            RapidoObservationStatus.NONE -> {
                Log.i(DIAG_TAG, "[ACCEPT RESULT] Click dispatched. Entering PENDING_CONFIRMATION.")
                RapidoAcceptResult.PendingConfirmation
            }
        }
    }

    override fun performAccept(rootNode: Any?, bookingId: String?): Boolean {
        val res = performAcceptAndVerify(rootNode, bookingId)
        return res is RapidoAcceptResult.Confirmed || res is RapidoAcceptResult.PendingConfirmation
    }

    override fun performReject(rootNode: Any?, bookingId: String?): Boolean {
        if (RideAccessibilityService.isRapidoLiveContextSafe() == false) {
            Log.w(REJECT_DIAG_TAG, "[REJECT BLOCKED] Rapido Captain is not the foreground app bookingId=$bookingId")
            return false
        }
        val initialRoot = rootNode as? AccessibilityNodeInfo ?: run {
            Log.w(REJECT_DIAG_TAG, "[REJECT FAILED] invalid or null root bookingId=$bookingId")
            return false
        }

        val guardKey = bookingId?.takeIf { it.isNotBlank() }
        if (guardKey != null) {
            val acquired = synchronized(rejectInFlightLock) { rejectInFlight.add(guardKey) }
            if (!acquired) {
                Log.i(REJECT_DIAG_TAG, "[REJECT SKIPPED] already in-flight bookingId=$bookingId")
                return false
            }
        }

        fun attemptReject(searchRoot: AccessibilityNodeInfo, attemptLabel: String): Boolean {
            Log.i(REJECT_DIAG_TAG, "[REJECT ATTEMPT START] bookingId=$bookingId attempt=$attemptLabel")

            val reviewedCardSelector = bookingId?.let { validatedRejectCardChecks[it] }
            val acceptNode = if (reviewedCardSelector != null) findReviewedAcceptNode(searchRoot, reviewedCardSelector) else findAcceptNode(searchRoot)
            Log.i(REJECT_DIAG_TAG, "Verified Accept CTA found: ${acceptNode != null}")
            if (acceptNode == null) {
                Log.w(REJECT_DIAG_TAG, "Accept anchor not found in $attemptLabel hierarchy")
                return false
            }

            val acceptBounds = Rect()
            acceptNode.getBoundsInScreen(acceptBounds)
            Log.i(REJECT_DIAG_TAG, "Accept bounds: $acceptBounds")

            val cardContainer = findOrderCardForAccept(acceptNode, searchRoot)
            val rejectNode = findRejectNode(searchRoot, acceptNode)
            if (rejectNode == null) {
                Log.w(REJECT_DIAG_TAG, "[REJECT FAILED] no actionable local reject candidate bookingId=$bookingId attempt=$attemptLabel")
                return false
            }

            val actionable = resolveActionableRejectTarget(rejectNode, cardContainer)
            if (actionable == null) {
                Log.w(REJECT_DIAG_TAG, "[REJECT FAILED] candidate not actionable bookingId=$bookingId attempt=$attemptLabel")
                return false
            }

            val rejectBounds = Rect()
            actionable.getBoundsInScreen(rejectBounds)
            Log.i(
                REJECT_DIAG_TAG,
                "[REJECT TARGET] class=${actionable.className} text='${actionable.text}' desc='${actionable.contentDescription}' " +
                    "viewId=${actionable.viewIdResourceName} clickable=${isClickableOrHasClickAction(actionable)} " +
                    "enabled=${actionable.isEnabled} visible=${actionable.isVisibleToUser} bounds=$rejectBounds"
            )

            val clicked = try {
                actionable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } catch (e: Exception) {
                Log.w(REJECT_DIAG_TAG, "[REJECT CLICK EXCEPTION] bookingId=$bookingId", e)
                false
            }
            Log.i(REJECT_DIAG_TAG, "[REJECT CLICK RESULT] bookingId=$bookingId attempt=$attemptLabel success=$clicked")
            return clicked
        }

        try {
            if (attemptReject(initialRoot, "initial")) {
                Log.i(REJECT_DIAG_TAG, "[REJECT SUCCESS] bookingId=$bookingId")
                return true
            }

            // One bounded recovery attempt using a refreshed/current Rapido hierarchy.
            val refreshed = try { initialRoot.refresh() } catch (_: Exception) { false }
            val strictFreshRootCheck = bookingId?.let { validatedRejectRootChecks[it] }
            val freshRoot = try {
                if (strictFreshRootCheck != null) {
                    // Never fall back to the old card when a driver-confirmed offer changed.
                    activeNodeSupplier?.invoke()?.takeIf(strictFreshRootCheck)
                } else {
                    activeNodeSupplier?.invoke()
                        ?: initialRoot.window?.root
                        ?: getHighestAncestor(initialRoot)
                        ?: if (refreshed) initialRoot else null
                }
            } catch (_: Exception) {
                null
            }

            if (freshRoot != null) {
                Log.i(REJECT_DIAG_TAG, "[REJECT RETRY] fresh/current root resolved bookingId=$bookingId")
                if (attemptReject(freshRoot, "fresh")) {
                    Log.i(REJECT_DIAG_TAG, "[REJECT SUCCESS] bookingId=$bookingId after fresh retry")
                    return true
                }
            }

            Log.w(REJECT_DIAG_TAG, "[REJECT FAILED] bookingId=$bookingId after bounded retry")
            return false
        } finally {
            if (guardKey != null) {
                synchronized(rejectInFlightLock) { rejectInFlight.remove(guardKey) }
            }
        }
    }

    private fun countClickablesInContainer(node: AccessibilityNodeInfo?, onFound: () -> Unit) {
        if (node == null) return
        if (isClickableOrHasClickAction(node)) {
            onFound()
        }
        val count = try { node.childCount } catch (_: Exception) { 0 }
        for (i in 0 until count) {
            val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
            countClickablesInContainer(child, onFound)
        }
    }

    override fun verifyStateTransition(rootNode: Any?): Boolean {
        val node = rootNode as? AccessibilityNodeInfo ?: return false
        val maxWaitMs = 1500L
        val pollIntervalMs = 100L
        val startTime = System.currentTimeMillis()

        while (System.currentTimeMillis() - startTime <= maxWaitMs) {
            try {
                Thread.sleep(pollIntervalMs)
            } catch (_: InterruptedException) {
                break
            }

            try {
                val activeRoot = try { (node.window?.root ?: node) } catch (_: Exception) { node }
                val refreshed = try { activeRoot.refresh() } catch (_: Exception) { false }
                val searchNode = if (refreshed) activeRoot else (try { node.refresh(); node } catch (_: Exception) { node })

                val texts = mutableListOf<String>()
                extractNodeTexts(searchNode, texts)
                val combined = texts.joinToString(" ").lowercase()

                if (TAKEN_BY_ANOTHER_KEYWORDS.any { combined.contains(it) }) {
                    return false
                }

                if (ACCEPTED_STATE_KEYWORDS.any { combined.contains(it) }) {
                    return true
                }
            } catch (_: Exception) {}
        }

        return false
    }

    /**
     * Count visible Accept controls in the fresh Rapido window.
     * Confirmation is allowed only when exactly one card CTA is present.
     * Nodes are counted and discarded; none is retained for later use.
     */
    fun countValidAcceptNodes(root: AccessibilityNodeInfo): Int {
        val stack = java.util.ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var count = 0
        var visited = 0
        while (stack.isNotEmpty() && visited < 1200) {
            val node = stack.removeLast()
            visited++
            if (isValidAcceptNode(node)) count++
            val childCount = try { node.childCount } catch (_: Exception) { 0 }
            for (index in 0 until childCount) {
                val child = try { node.getChild(index) } catch (_: Exception) { null } ?: continue
                stack.add(child)
            }
        }
        return count
    }

    /**
     * Counts distinct visible order cards that expose an Accept CTA.
     * Multiple cards or an unidentifiable card fail closed for driver-confirmed Reject.
     * Nested text/button nodes inside one card collapse to the same card-bounds signature.
     */
    fun countDistinctAcceptCards(root: AccessibilityNodeInfo): Int {
        val cards = LinkedHashSet<String>()
        val stack = java.util.ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var visited = 0
        while (stack.isNotEmpty() && visited < 2000) {
            val node = stack.removeLast()
            visited++
            if (isValidAcceptNode(node)) {
                val card = findOrderCardForAccept(node, root) ?: return 0
                val bounds = Rect()
                try { card.getBoundsInScreen(bounds) } catch (_: Exception) { bounds.setEmpty() }
                if (bounds.isEmpty || bounds.width() < 40 || bounds.height() < 40) return 0
                cards.add(listOf(bounds.left, bounds.top, bounds.right, bounds.bottom).joinToString(":"))
                if (cards.size > 1) return cards.size
            }
            val count = try { node.childCount } catch (_: Exception) { 0 }
            for (index in 0 until count) {
                val child = try { node.getChild(index) } catch (_: Exception) { null } ?: continue
                stack.add(child)
            }
        }
        // An exhausted traversal is required; a truncated tree is ambiguous.
        if (stack.isNotEmpty() || visited >= 2000) return 0
        return cards.size
    }

    private fun findReviewedAcceptNode(
        root: AccessibilityNodeInfo,
        isReviewedCard: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        val matches = LinkedHashMap<String, AccessibilityNodeInfo>()
        val stack = java.util.ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var visited = 0
        while (stack.isNotEmpty() && visited < 2000) {
            val node = stack.removeLast()
            visited++
            if (isValidAcceptNode(node)) {
                val card = findOrderCardForAccept(node, root) ?: return null
                val bounds = Rect()
                try { card.getBoundsInScreen(bounds) } catch (_: Exception) { bounds.setEmpty() }
                if (bounds.isEmpty || bounds.width() < 40 || bounds.height() < 40) return null
                if (runCatching { isReviewedCard(card) }.getOrDefault(false)) {
                    val signature = listOf(bounds.left, bounds.top, bounds.right, bounds.bottom).joinToString(":")
                    matches[signature] = node
                    if (matches.size > 1) return null
                }
            }
            val count = try { node.childCount } catch (_: Exception) { 0 }
            for (index in 0 until count) {
                val child = try { node.getChild(index) } catch (_: Exception) { null } ?: continue
                stack.add(child)
            }
        }
        if (stack.isNotEmpty() || visited >= 2000 || matches.size != 1) return null
        return matches.values.first()
    }

    /** Search only within this subtree; never promote to its window/ancestor root. */
    fun findAcceptNodeInSubtree(root: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        searchAcceptInNode(root)

    fun findAcceptNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        // 1. Search in provided root
        val directFound = searchAcceptInNode(root)
        if (directFound != null) return directFound

        // 2. Fallback: If root was a sub-branch, search the window root or highest ancestor
        val windowRoot = try { root.window?.root } catch (_: Exception) { null }
        if (windowRoot != null && windowRoot != root) {
            val windowFound = searchAcceptInNode(windowRoot)
            if (windowFound != null) return windowFound
        }

        val highestAncestor = getHighestAncestor(root)
        if (highestAncestor != null && highestAncestor != root && highestAncestor != windowRoot) {
            val ancestorFound = searchAcceptInNode(highestAncestor)
            if (ancestorFound != null) return ancestorFound
        }

        return null
    }

    /**
     * Single-pass Accept lookup.
     *
     * The previous implementation issued one full-tree query for every known view ID,
     * then a text query, and then walked the hierarchy again. During callback bursts
     * without an offer CTA, those repeated scans delayed the next fresh offer read.
     * This walk examines each node once while preserving the old candidate priority:
     * known Accept view IDs first (in ACCEPT_VIEW_IDS order), then other Accept IDs,
     * then semantic text/content-description matches.
     */
    private fun searchAcceptInNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val pending = ArrayDeque<AccessibilityNodeInfo>()
        pending.addLast(root)

        var bestCandidate: AccessibilityNodeInfo? = null
        var bestPriority = Int.MAX_VALUE

        // Use a stack and reverse child insertion to preserve the old depth-first order.
        while (pending.isNotEmpty()) {
            val candidate = pending.removeLast()
            val priority = acceptNodePriority(candidate)
            if (priority != null && priority < bestPriority) {
                bestCandidate = candidate
                bestPriority = priority
                // Exact first-listed view ID is the strongest possible match.
                if (bestPriority == 0) return bestCandidate
            }

            val childCount = try { candidate.childCount } catch (_: Exception) { 0 }
            for (index in childCount - 1 downTo 0) {
                val child = try { candidate.getChild(index) } catch (_: Exception) { null } ?: continue
                pending.addLast(child)
            }
        }
        return bestCandidate
    }

    private fun acceptNodePriority(node: AccessibilityNodeInfo): Int? {
        if (!isValidAcceptNode(node)) return null
        val viewId = node.viewIdResourceName?.trim().orEmpty()
        val lowerId = viewId.lowercase()
        val knownIdPriority = ACCEPT_VIEW_ID_PRIORITIES[lowerId]
        if (knownIdPriority != null) return knownIdPriority

        // Preserve the old search order: native "Accept" text matches came before
        // the broad hierarchy fallback that also accepts custom view IDs.
        val lowerText = node.text?.toString()?.trim()?.lowercase().orEmpty()
        val lowerDesc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
        if (ACCEPT_WORD_REGEX.containsMatchIn(lowerText) ||
            ACCEPT_WORD_REGEX.containsMatchIn(lowerDesc) ||
            ACCEPT_PATTERN.matches(lowerText) ||
            ACCEPT_PATTERN.matches(lowerDesc)
        ) {
            return ACCEPT_VIEW_IDS.size
        }

        return if (lowerId.contains("accept") && !lowerId.contains("accepted")) {
            ACCEPT_VIEW_IDS.size + 1
        } else {
            null
        }
    }

    private fun getHighestAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current = node
        while (true) {
            val parent = try { current.parent } catch (_: Exception) { null } ?: break
            current = parent
        }
        return if (current != node) current else null
    }

    private fun isValidAcceptNode(node: AccessibilityNodeInfo): Boolean {
        val text = node.text?.toString()?.trim() ?: ""
        val desc = node.contentDescription?.toString()?.trim() ?: ""
        val viewId = node.viewIdResourceName?.trim() ?: ""

        val lowerText = text.lowercase()
        val lowerDesc = desc.lowercase()
        val lowerId = viewId.lowercase()

        // Ensure it is not a reject or decline button or an already accepted banner
        if (lowerText.contains("reject") || lowerText.contains("decline") ||
            lowerDesc.contains("reject") || lowerDesc.contains("decline") ||
            lowerId.contains("reject") || lowerId.contains("decline") ||
            lowerId.contains("cancel") || lowerId.contains("close") ||
            lowerText.contains("accepted") || lowerDesc.contains("accepted") ||
            lowerText.contains("sorry") || lowerDesc.contains("sorry")) {
            return false
        }

        // Check viewId
        if (ACCEPT_VIEW_IDS.any { viewId.equals(it, ignoreCase = true) }) return true
        if (lowerId.contains("accept") && !lowerId.contains("accepted")) return true

        // Word-boundary match for accept (matches "Accept", "ACCEPT", "Accept (15s)", "Accept Order", "Tap to accept")
        val acceptWordRegex = Regex("""\baccept\b""", RegexOption.IGNORE_CASE)
        if (acceptWordRegex.containsMatchIn(lowerText) || acceptWordRegex.containsMatchIn(lowerDesc)) {
            return true
        }

        // Check text matches
        val acceptPattern = Regex("""^(?:tap\s*to\s*|swipe\s*to\s*)?accept(?:\s*(?:ride|order|booking|trip))?$""", RegexOption.IGNORE_CASE)
        if (acceptPattern.matches(lowerText) || acceptPattern.matches(lowerDesc)) {
            return true
        }

        if (lowerText == "accept" || lowerDesc == "accept" || lowerText == "accept ride" || lowerText == "accept order") {
            return true
        }

        return false
    }

    fun findRejectNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val acceptNode = findAcceptNode(root) ?: return null
        return findRejectNode(root, acceptNode)
    }

    private fun findRejectNode(root: AccessibilityNodeInfo, acceptNode: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        // The supplied Accept node anchors the exact order card being rejected.
        val cardContainer = findOrderCardForAccept(acceptNode, root)

        // 1. Prefer semantic Reject/Decline/Minus matches, but only when they resolve
        // to a real actionable target inside the verified local card.
        if (cardContainer != null) {
            val semanticMatch = searchRejectInHierarchy(cardContainer)
            if (
                semanticMatch != null &&
                semanticMatch != acceptNode &&
                !isDescendantOf(semanticMatch, acceptNode) &&
                !isContainerOrOversizedTarget(semanticMatch, cardContainer)
            ) {
                val actionableSemantic = resolveActionableRejectTarget(semanticMatch, cardContainer)
                if (
                    actionableSemantic != null &&
                    actionableSemantic != acceptNode &&
                    !isDescendantOf(actionableSemantic, acceptNode) &&
                    !isContainerOrOversizedTarget(actionableSemantic, cardContainer)
                ) {
                    Log.i(REJECT_DIAG_TAG, "[REJECT SEMANTIC SELECTED] class=${actionableSemantic.className}")
                    return actionableSemantic
                }
                Log.i(REJECT_DIAG_TAG, "[REJECT SEMANTIC DISCARDED] non-actionable candidate; continuing to structural fallback")
            }
        }

        // 2. Structural fallback: nearest suitable clickable control to the LEFT of
        // the verified Accept CTA, restricted to the same order card/action row.
        val structuralSibling = findMinusButtonSibling(acceptNode, cardContainer)
        if (structuralSibling != null && !isContainerOrOversizedTarget(structuralSibling, cardContainer)) {
            return structuralSibling
        }

        return null
    }

    /**
     * Bounded traversal to find the order-card container belonging to the verified Accept node.
     */
    private fun findOrderCardForAccept(acceptNode: AccessibilityNodeInfo, rootNode: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = acceptNode.parent
        var depth = 0
        while (current != null && depth < 6 && current != rootNode) {
            val texts = mutableListOf<String>()
            extractNodeTexts(current, texts, maxDepth = 3)
            val combined = texts.joinToString(" ").lowercase()
            if (combined.contains("₹") || combined.contains("rs") || combined.contains("km")) {
                return current
            }
            current = try { current.parent } catch (_: Exception) { null }
            depth++
        }
        return acceptNode.parent
    }

    /**
     * Helper to verify whether a candidate node is the order-card container itself or has bounds
     * identical/nearly identical to the container (or is card-sized > 300dp height).
     */
    private fun isContainerOrOversizedTarget(node: AccessibilityNodeInfo, container: AccessibilityNodeInfo?): Boolean {
        if (container != null && node == container) return true

        val nodeBounds = Rect()
        node.getBoundsInScreen(nodeBounds)

        if (container != null) {
            val containerBounds = Rect()
            container.getBoundsInScreen(containerBounds)
            if (!containerBounds.isEmpty && !nodeBounds.isEmpty) {
                // If bounds equal or nearly equal the order-card container (within 10px margin)
                val isAlmostSameBounds = Math.abs(nodeBounds.left - containerBounds.left) <= 10 &&
                        Math.abs(nodeBounds.top - containerBounds.top) <= 10 &&
                        Math.abs(nodeBounds.right - containerBounds.right) <= 10 &&
                        Math.abs(nodeBounds.bottom - containerBounds.bottom) <= 10
                if (isAlmostSameBounds) return true

                // Or if target covers > 70% of container height
                if (containerBounds.height() > 0 && nodeBounds.height().toFloat() / containerBounds.height() > 0.70f) {
                    return true
                }
            }
        }

        // Card-sized protection: button/icon controls are never > 350px in height or width
        if (nodeBounds.height() > 400 || nodeBounds.width() > 500) {
            return true
        }

        return false
    }

    private fun resolveActionableRejectTarget(
        candidate: AccessibilityNodeInfo,
        cardContainer: AccessibilityNodeInfo?
    ): AccessibilityNodeInfo? {
        if (!candidate.isEnabled || !candidate.isVisibleToUser) return null
        if (isContainerOrOversizedTarget(candidate, cardContainer)) return null
        if (isClickableOrHasClickAction(candidate)) return candidate

        // Bounded clickable-parent resolution. Never climb into the whole order card.
        var parent = try { candidate.parent } catch (_: Exception) { null }
        var depth = 0
        while (parent != null && parent != cardContainer && depth < 3) {
            if (
                parent.isEnabled &&
                parent.isVisibleToUser &&
                isClickableOrHasClickAction(parent) &&
                !isContainerOrOversizedTarget(parent, cardContainer)
            ) {
                return parent
            }
            parent = try { parent.parent } catch (_: Exception) { null }
            depth++
        }

        // Some UIs expose the icon/text as the semantic node while a small child is actionable.
        val clickableChild = findClickableChild(candidate, maxDepth = 2)
        if (
            clickableChild != null &&
            clickableChild.isEnabled &&
            clickableChild.isVisibleToUser &&
            !isContainerOrOversizedTarget(clickableChild, cardContainer)
        ) {
            return clickableChild
        }

        return null
    }

    /**
     * Finds the circular minus (−) button sibling in the action row immediately beside the yellow Accept button.
     * Layout: [ circular − button ] [ yellow Accept button ]
     * Uses relative bounds: candidate must be horizontally to the left of Accept and have vertical alignment/overlap.
     */
    private fun findMinusButtonSibling(acceptNode: AccessibilityNodeInfo, cardContainer: AccessibilityNodeInfo? = null): AccessibilityNodeInfo? {
        val acceptBounds = Rect()
        acceptNode.getBoundsInScreen(acceptBounds)

        // Helper to evaluate whether a candidate node qualifies as the minus/reject button to the left of Accept
        fun isCandidateMinusControl(node: AccessibilityNodeInfo): Boolean {
            if (node == acceptNode || isDescendantOf(acceptNode, node) || isDescendantOf(node, acceptNode)) {
                return false
            }
            // Candidate cannot be the order-card container or match container bounds
            if (isContainerOrOversizedTarget(node, cardContainer)) {
                return false
            }

            val texts = mutableListOf<String>()
            extractNodeTexts(node, texts, maxDepth = 2)
            val combined = texts.joinToString(" ").lowercase()
            if (combined.contains("accept")) return false

            // Check relative bounds if valid screen bounds are available
            val nodeBounds = Rect()
            node.getBoundsInScreen(nodeBounds)

            var isLeftOfAccept = false
            var verticalOverlap = 0
            var centersClose = false
            var isAligned = false

            if (!acceptBounds.isEmpty && !nodeBounds.isEmpty) {
                // Must be to the left of the Accept CTA (candidate's right edge <= accept's center or right edge, left edge < accept's left edge)
                isLeftOfAccept = nodeBounds.left < acceptBounds.left && nodeBounds.centerX() < acceptBounds.centerX()

                // Must vertically align/overlap with Accept CTA (vertical overlap > 0 or vertical centers close)
                verticalOverlap = Math.min(nodeBounds.bottom, acceptBounds.bottom) - Math.max(nodeBounds.top, acceptBounds.top)
                centersClose = Math.abs(nodeBounds.centerY() - acceptBounds.centerY()) <= Math.max(acceptBounds.height(), nodeBounds.height())
                isAligned = verticalOverlap > 0 || centersClose
            }

            val isSelected = isLeftOfAccept && isAligned
            val isClickable = isClickableOrHasClickAction(node)

            Log.i(REJECT_DIAG_TAG, "[REJECT CANDIDATE] className=${node.className}, text='${node.text}', contentDescription='${node.contentDescription}', viewId=${node.viewIdResourceName}, clickable=$isClickable, enabled=${node.isEnabled}, visibleToUser=${node.isVisibleToUser}, bounds=$nodeBounds, isLeftOfAccept=$isLeftOfAccept, verticalOverlapResult=(overlap=$verticalOverlap, centersClose=$centersClose, aligned=$isAligned), selectedAsRejectCandidate=$isSelected")

            if (!isLeftOfAccept || !isAligned) return false

            return true
        }

        // Phase 1: Search within immediate action-row parents (up to 3 levels, stopping at cardContainer)
        var current: AccessibilityNodeInfo? = acceptNode.parent
        var depth = 0
        while (current != null && depth < 3 && current != cardContainer) {
            val childCount = try { current.childCount } catch (_: Exception) { 0 }
            for (i in 0 until childCount) {
                val child = try { current.getChild(i) } catch (_: Exception) { null } ?: continue
                if (!isCandidateMinusControl(child)) continue

                // Check if this sibling or a child inside it is clickable/actionable
                if (isClickableOrHasClickAction(child) && !isContainerOrOversizedTarget(child, cardContainer)) {
                    Log.i(REJECT_DIAG_TAG, "[REJECT CANDIDATE SELECTED] Found direct clickable sibling in action-row at depth=$depth: class=${child.className}")
                    return child
                }
                val clickableDescendant = findClickableChild(child, maxDepth = 2)
                if (clickableDescendant != null && isCandidateMinusControl(clickableDescendant) && !isContainerOrOversizedTarget(clickableDescendant, cardContainer)) {
                    Log.i(REJECT_DIAG_TAG, "[REJECT CANDIDATE SELECTED] Found clickable descendant in action-row sibling at depth=$depth: class=${clickableDescendant.className}")
                    return clickableDescendant
                }
            }
            current = try { current.parent } catch (_: Exception) { null }
            depth++
        }

        // Phase 2: If action row parents didn't yield a node, search locally within cardContainer
        if (cardContainer != null) {
            val candidate = findLeftClickableInContainer(cardContainer, acceptBounds, acceptNode, cardContainer, maxDepth = 4)
            if (candidate != null && !isContainerOrOversizedTarget(candidate, cardContainer)) {
                Log.i(REJECT_DIAG_TAG, "[REJECT CANDIDATE SELECTED] Found left clickable in cardContainer: class=${candidate.className}")
                return candidate
            }
        }

        return null
    }

    private fun findLeftClickableInContainer(
        container: AccessibilityNodeInfo,
        acceptBounds: Rect,
        acceptNode: AccessibilityNodeInfo,
        cardContainer: AccessibilityNodeInfo?,
        maxDepth: Int
    ): AccessibilityNodeInfo? {
        if (maxDepth < 0) return null
        val count = try { container.childCount } catch (_: Exception) { 0 }
        for (i in 0 until count) {
            val child = try { container.getChild(i) } catch (_: Exception) { null } ?: continue
            if (child == acceptNode || isDescendantOf(acceptNode, child) || isDescendantOf(child, acceptNode)) {
                continue
            }
            if (isContainerOrOversizedTarget(child, cardContainer)) {
                continue
            }
            val texts = mutableListOf<String>()
            extractNodeTexts(child, texts, maxDepth = 1)
            val combined = texts.joinToString(" ").lowercase()
            if (combined.contains("accept")) continue

            val bounds = Rect()
            child.getBoundsInScreen(bounds)
            val isLeftOfAccept = if (!acceptBounds.isEmpty && !bounds.isEmpty) {
                bounds.left < acceptBounds.left && bounds.centerX() < acceptBounds.centerX()
            } else false

            val verticalOverlap = if (!acceptBounds.isEmpty && !bounds.isEmpty) {
                Math.min(bounds.bottom, acceptBounds.bottom) - Math.max(bounds.top, acceptBounds.top)
            } else 0

            val centersClose = if (!acceptBounds.isEmpty && !bounds.isEmpty) {
                Math.abs(bounds.centerY() - acceptBounds.centerY()) <= Math.max(acceptBounds.height(), bounds.height())
            } else false

            val isAligned = verticalOverlap > 0 || centersClose
            val isLeftAndAligned = isLeftOfAccept && isAligned
            val isClickable = isClickableOrHasClickAction(child)

            Log.i(REJECT_DIAG_TAG, "[REJECT CONTAINER CANDIDATE] className=${child.className}, text='${child.text}', contentDescription='${child.contentDescription}', viewId=${child.viewIdResourceName}, clickable=$isClickable, enabled=${child.isEnabled}, visibleToUser=${child.isVisibleToUser}, bounds=$bounds, isLeftOfAccept=$isLeftOfAccept, verticalOverlapResult=(overlap=$verticalOverlap, centersClose=$centersClose, aligned=$isAligned), selectedAsRejectCandidate=$isLeftAndAligned")

            if (isLeftAndAligned) {
                if (isClickableOrHasClickAction(child) && !isContainerOrOversizedTarget(child, cardContainer)) return child
                val clickableChild = findClickableChild(child, maxDepth = 2)
                if (clickableChild != null && !isContainerOrOversizedTarget(clickableChild, cardContainer)) return clickableChild
            }

            val deepFound = findLeftClickableInContainer(child, acceptBounds, acceptNode, cardContainer, maxDepth - 1)
            if (deepFound != null && !isContainerOrOversizedTarget(deepFound, cardContainer)) return deepFound
        }
        return null
    }

    private fun findClickableChild(node: AccessibilityNodeInfo, maxDepth: Int): AccessibilityNodeInfo? {
        if (maxDepth < 0) return null
        val count = try { node.childCount } catch (_: Exception) { 0 }
        for (i in 0 until count) {
            val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
            if (isClickableOrHasClickAction(child)) return child
            val found = findClickableChild(child, maxDepth - 1)
            if (found != null) return found
        }
        return null
    }

    private fun isDescendantOf(node: AccessibilityNodeInfo, potentialAncestor: AccessibilityNodeInfo): Boolean {
        var curr: AccessibilityNodeInfo? = try { node.parent } catch (_: Exception) { null }
        var depth = 0
        while (curr != null && depth < 5) {
            if (curr == potentialAncestor) return true
            curr = try { curr.parent } catch (_: Exception) { null }
            depth++
        }
        return false
    }

    private fun searchRejectInNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        // 1. Check direct view ID matches
        for (id in REJECT_VIEW_IDS) {
            val list = try { root.findAccessibilityNodeInfosByViewId(id) } catch (_: Exception) { null }
            if (list != null) {
                for (candidate in list) {
                    if (isValidRejectNode(candidate)) {
                        return candidate
                    }
                }
            }
        }

        // 2. Native text search for direct words
        val directWords = listOf("Reject", "Decline", "Pass", "Skip")
        for (word in directWords) {
            val matches = try { root.findAccessibilityNodeInfosByText(word) } catch (_: Exception) { null }
            if (matches != null) {
                for (candidate in matches) {
                    if (isValidRejectNode(candidate)) return candidate
                }
            }
        }

        // 3. Traversal by text, contentDescription, and viewId in hierarchy
        return searchRejectInHierarchy(root)
    }

    private fun searchRejectInHierarchy(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (isValidRejectNode(node)) {
            return node
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = searchRejectInHierarchy(child)
            if (found != null) return found
        }
        return null
    }

    private fun isValidRejectNode(node: AccessibilityNodeInfo): Boolean {
        val text = node.text?.toString()?.trim() ?: ""
        val desc = node.contentDescription?.toString()?.trim() ?: ""
        val viewId = node.viewIdResourceName?.trim() ?: ""

        val lowerText = text.lowercase()
        val lowerDesc = desc.lowercase()
        val lowerId = viewId.lowercase()

        // 1. Direct stable view ID matches
        if (REJECT_VIEW_IDS.any { viewId.equals(it, ignoreCase = true) }) return true
        if (lowerId.endsWith("reject") || lowerId.endsWith("decline") || lowerId.endsWith("btn_reject") || lowerId.endsWith("btn_decline")) return true

        // 2. Direct reject/decline/pass/skip phrases (safe anywhere)
        val rejectPattern = Regex("""^(?:tap\s*to\s*|swipe\s*to\s*)?(?:reject|decline|pass|skip)(?:\s*(?:ride|order|booking|trip))?$""", RegexOption.IGNORE_CASE)
        if (rejectPattern.matches(lowerText) || rejectPattern.matches(lowerDesc)) {
            return true
        }

        val rejectWordRegex = Regex("""\b(?:reject|decline|pass|skip)\b""", RegexOption.IGNORE_CASE)
        if (rejectWordRegex.containsMatchIn(lowerText) || rejectWordRegex.containsMatchIn(lowerDesc)) {
            return true
        }

        // 3. Minus / Dismiss / Cancel / Close semantics:
        // Strictly allowed ONLY when inside a verified Rapido order/offer context!
        val isMinusOrDismiss = lowerText == "-" || lowerText == "\u2212" || lowerDesc == "-" || lowerDesc == "\u2212" ||
                lowerText == "minus" || lowerDesc == "minus" ||
                lowerText == "cancel" || lowerDesc == "cancel" ||
                lowerText == "dismiss" || lowerDesc == "dismiss" ||
                lowerText == "close" || lowerDesc == "close" ||
                lowerId.contains("reject") || lowerId.contains("decline") || lowerId.contains("skip") ||
                lowerId.contains("minus") || lowerId.contains("dismiss") ||
                (lowerId.contains("cancel") && !lowerId.contains("order_cancelled")) ||
                lowerId.contains("close")

        if (isMinusOrDismiss) {
            // Require verified Rapido order context to prevent clicking unrelated close/cancel buttons
            if (isInsideOrderContext(node)) {
                return true
            }
        }

        return false
    }

    private fun findClickableTarget(node: AccessibilityNodeInfo, stopAtAncestor: AccessibilityNodeInfo? = null): AccessibilityNodeInfo? {
        if (isClickableOrHasClickAction(node)) {
            return node
        }
        var current: AccessibilityNodeInfo? = try { node.parent } catch (_: Exception) { null }
        while (current != null && current != stopAtAncestor) {
            // If current ancestor matches stopAtAncestor bounds or is oversized container, do NOT return it
            if (stopAtAncestor != null && isContainerOrOversizedTarget(current, stopAtAncestor)) {
                break
            }
            if (isClickableOrHasClickAction(current)) {
                return current
            }
            current = try { current.parent } catch (_: Exception) { null }
        }
        // Fallback: return the target node itself
        return node
    }

    private fun isClickableOrHasClickAction(node: AccessibilityNodeInfo): Boolean {
        if (node.isClickable) return true
        return try {
            node.actionList?.any { it.id == AccessibilityNodeInfo.ACTION_CLICK } == true
        } catch (_: Exception) {
            false
        }
    }

    private fun extractNodeTexts(node: AccessibilityNodeInfo?, output: MutableList<String>, maxDepth: Int = 3) {
        if (node == null || maxDepth < 0) return
        node.text?.toString()?.trim()?.let { if (it.isNotEmpty()) output.add(it) }
        node.contentDescription?.toString()?.trim()?.let { if (it.isNotEmpty()) output.add(it) }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            extractNodeTexts(child, output, maxDepth - 1)
        }
    }

    private fun isInsideOrderContext(node: AccessibilityNodeInfo): Boolean {
        // Inspect up to 4 bounded ancestor levels for order-card signals (e.g. ₹ symbol, distance "km", or Accept button)
        // Strictly bounded to local ancestors: NO full-window rescan or topRoot recursion
        var current: AccessibilityNodeInfo? = try { node.parent } catch (_: Exception) { null }
        var depth = 0
        while (current != null && depth < 4) {
            val texts = mutableListOf<String>()
            extractNodeTexts(current, texts, maxDepth = 3)
            val combined = texts.joinToString(" ").lowercase()
            val hasFareMarker = combined.contains("₹") || combined.contains("rs") || combined.contains("inr")
            val hasDistMarker = combined.contains("km") || combined.contains("pickup") || combined.contains("drop")
            val hasAccept = combined.contains("accept")
            if ((hasFareMarker && hasDistMarker) || (hasFareMarker && hasAccept)) {
                return true
            }
            current = try { current.parent } catch (_: Exception) { null }
            depth++
        }

        return false
    }


    /**
     * Counts distinct actionable Reject targets in the same verified card used by
     * findRejectNode(). The selected existing target must be among the unique candidates.
     * A missing card container or ambiguous candidate set fails closed.
     */
    fun countValidRejectTargets(root: AccessibilityNodeInfo): Int {
        val acceptNode = findAcceptNode(root) ?: return 0
        return countValidRejectTargets(root, acceptNode)
    }

    private fun countValidRejectTargets(root: AccessibilityNodeInfo, acceptNode: AccessibilityNodeInfo): Int {
        val cardContainer = findOrderCardForAccept(acceptNode, root) ?: return 0
        val selectedNode = findRejectNode(root, acceptNode) ?: return 0
        val selectedActionable = resolveActionableRejectTarget(selectedNode, cardContainer) ?: return 0

        fun signature(node: AccessibilityNodeInfo): String {
            val bounds = Rect()
            try { node.getBoundsInScreen(bounds) } catch (_: Exception) { bounds.setEmpty() }
            return listOf(
                node.viewIdResourceName.orEmpty(),
                node.className?.toString().orEmpty(),
                bounds.left.toString(), bounds.top.toString(),
                bounds.right.toString(), bounds.bottom.toString()
            ).joinToString("|")
        }

        val candidates = LinkedHashMap<String, AccessibilityNodeInfo>()
        fun addTarget(candidate: AccessibilityNodeInfo?) {
            val actionNode = candidate?.let { resolveActionableRejectTarget(it, cardContainer) } ?: return
            if (actionNode == acceptNode || !actionNode.isEnabled || !actionNode.isVisibleToUser ||
                isContainerOrOversizedTarget(actionNode, cardContainer)
            ) return
            val bounds = Rect()
            try { actionNode.getBoundsInScreen(bounds) } catch (_: Exception) { return }
            if (bounds.isEmpty || bounds.width() < 12 || bounds.height() < 12) return
            candidates[signature(actionNode)] = actionNode
        }

        // First use exactly the semantic candidate family already recognised by
        // findRejectNode() and resolveActionableRejectTarget().
        val stack = java.util.ArrayDeque<AccessibilityNodeInfo>()
        stack.add(cardContainer)
        var visited = 0
        while (stack.isNotEmpty() && visited < 1600) {
            val node = stack.removeLast()
            visited++
            if (isValidRejectNode(node)) addTarget(node)
            val count = try { node.childCount } catch (_: Exception) { 0 }
            for (index in 0 until count) {
                val child = try { node.getChild(index) } catch (_: Exception) { null } ?: continue
                stack.add(child)
            }
        }

        // If this Rapido build uses the circular minus control with no semantic label,
        // count only enabled/clickable controls left of and vertically aligned with Accept.
        if (candidates.isEmpty()) {
            val acceptBounds = Rect()
            try { acceptNode.getBoundsInScreen(acceptBounds) } catch (_: Exception) { acceptBounds.setEmpty() }
            if (acceptBounds.isEmpty) return 0

            fun isLeftAligned(node: AccessibilityNodeInfo): Boolean {
                if (node == acceptNode || isDescendantOf(node, acceptNode) ||
                    isDescendantOf(acceptNode, node) || isContainerOrOversizedTarget(node, cardContainer)
                ) return false
                val nodeTexts = mutableListOf<String>()
                extractNodeTexts(node, nodeTexts, maxDepth = 2)
                if (nodeTexts.joinToString(" ").contains("accept", ignoreCase = true)) return false
                val bounds = Rect()
                try { node.getBoundsInScreen(bounds) } catch (_: Exception) { return false }
                if (bounds.isEmpty) return false
                val left = bounds.left < acceptBounds.left && bounds.centerX() < acceptBounds.centerX()
                val overlap = minOf(bounds.bottom, acceptBounds.bottom) - maxOf(bounds.top, acceptBounds.top)
                val centersClose = kotlin.math.abs(bounds.centerY() - acceptBounds.centerY()) <=
                    maxOf(acceptBounds.height(), bounds.height())
                return left && (overlap > 0 || centersClose)
            }

            val structuralStack = java.util.ArrayDeque<AccessibilityNodeInfo>()
            structuralStack.add(cardContainer)
            visited = 0
            while (structuralStack.isNotEmpty() && visited < 1600) {
                val node = structuralStack.removeLast()
                visited++
                if (isLeftAligned(node)) {
                    if (isClickableOrHasClickAction(node)) {
                        addTarget(node)
                    } else {
                        addTarget(findClickableChild(node, maxDepth = 2))
                    }
                }
                val count = try { node.childCount } catch (_: Exception) { 0 }
                for (index in 0 until count) {
                    val child = try { node.getChild(index) } catch (_: Exception) { null } ?: continue
                    structuralStack.add(child)
                }
            }
        }

        val selectedSignature = signature(selectedActionable)
        return if (candidates.containsKey(selectedSignature)) candidates.size else 0
    }
}

abstract class BasePlatformAdapter : PlatformAdapter {

    protected fun extractFare(text: String): Float? {
        val patterns = listOf(
            Regex("""(?:₹|Rs\.?|INR)\s*([0-9]{1,5}(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE),
            Regex("""([0-9]{1,5}(?:\.[0-9]{1,2})?)\s*(?:₹|Rs\.?|INR)""", RegexOption.IGNORE_CASE)
        )
        for (pat in patterns) {
            val match = pat.find(text)
            if (match != null) {
                val value = match.groupValues[1].toFloatOrNull()
                if (value != null && value in 10f..10000f) {
                    return value
                }
            }
        }
        return null
    }

    protected fun extractDistances(text: String): Pair<Float?, Float?> {
        val pickupRegex = Regex("""(?:pickup|pick\s*up|away|to\s*pickup)[\s:]*([0-9]+(?:\.[0-9]+)?)\s*(?:km|kms|kilometers)?""", RegexOption.IGNORE_CASE)
        val dropRegex = Regex("""(?:drop|trip|distance|destination|to\s*drop)[\s:]*([0-9]+(?:\.[0-9]+)?)\s*(?:km|kms|kilometers)?""", RegexOption.IGNORE_CASE)

        var pickupKm: Float? = pickupRegex.find(text)?.groupValues?.getOrNull(1)?.toFloatOrNull()
        var dropKm: Float? = dropRegex.find(text)?.groupValues?.getOrNull(1)?.toFloatOrNull()

        if (pickupKm == null || dropKm == null) {
            val generalDistRegex = Regex("""([0-9]+(?:\.[0-9]+)?)\s*(?:km|kms|kilometers)\b""", RegexOption.IGNORE_CASE)
            val matches = generalDistRegex.findAll(text).mapNotNull { it.groupValues[1].toFloatOrNull() }.toList()
            if (pickupKm == null && dropKm == null) {
                if (matches.size >= 2) {
                    pickupKm = matches[0]
                    dropKm = matches[1]
                } else if (matches.size == 1) {
                    val lower = text.lowercase()
                    if (lower.contains("drop") || lower.contains("trip") || lower.contains("destination")) {
                        dropKm = matches[0]
                    } else {
                        pickupKm = matches[0]
                    }
                }
            } else if (pickupKm == null && matches.isNotEmpty()) {
                pickupKm = matches.firstOrNull { it != dropKm }
            } else if (dropKm == null && matches.isNotEmpty()) {
                dropKm = matches.firstOrNull { it != pickupKm }
            }
        }

        return Pair(pickupKm, dropKm)
    }

    protected open fun isLocationCandidate(text: String): Boolean {
        val nonLocationKeywords = setOf(
            "uber", "driver", "rapido", "captain", "ola", "partner", "rider",
            "accept", "decline", "reject", "skip", "ignore", "incoming", "offer", "request",
            "auto", "bike", "cab", "cash", "online", "offline", "earnings", "trip",
            "tap to accept", "swipe to accept", "new ride offer", "order accepted",
            "ok", "cancel", "close", "yes", "no", "ride boss", "monitoring", "running",
            "paused", "fastest mode", "active",
            "drop", "pickup", "pick up", "destination", "to drop",
            // Unrelated driver UI text
            "orders", "order", "off", "on", "off duty", "on duty", "go on-duty to receive orders",
            "home", "services", "go to", "wallet", "today's earnings", "todays earnings", "today earnings",
            "google map", "google", "map", "navigation", "go to pickup", "go to pickup zone", "pickup zone",
            "send message to customer", "message customer", "arrived", "reach pickup", "customer added",
            "extra from customer", "low balance", "wallet balance is low", "searching for orders",
            "take action now", "completed orders", "blue performance", "know more", "surge", "pay", "payment",
            "ongoing ride", "thanks for accepting", "call customer", "pickup otp", "start ride",
            "drop area", "pickup area", "unknown", "not available",
            "overview", "pay now", "map marker", "performance icon", "image", "drag handle",
            "orders cancelled", "order cancelled"
        )

        val trimmed = text.trim()
        if (trimmed.length < 2) return false
        val lower = trimmed.lowercase()

        if (trimmed.contains("₹") || trimmed.contains("rs.", ignoreCase = true) || trimmed.contains("inr", ignoreCase = true)) return false
        if (Regex("""^[0-9\s:.,|/#+*–—-]+$""").matches(trimmed)) return false
        if (Regex("""^(?:trip|drop|pickup|pick\s*up|destination|to\s*drop)$""", RegexOption.IGNORE_CASE).matches(lower)) return false
        if (Regex("""^(?:trip|drop|pickup|pick\s*up)?\s*[0-9]+(?:\.[0-9]+)?\s*(?:km|kms|kilometers|m|mins?|sec)?(?:\s*away)?$""", RegexOption.IGNORE_CASE).matches(lower)) return false
        if (nonLocationKeywords.contains(lower)) return false
        if (lower.contains("uber") || lower.contains("rapido") || lower.contains("ola")) return false
        if (lower.contains("driver") || lower.contains("captain") || lower.contains("partner") || lower.contains("rider")) return false
        if (lower.contains("com.aistudio") || lower.contains("com.example") || lower.contains("ride boss")) return false

        // Reject driver UI labels
        if (lower.contains("today's earnings") || lower.contains("todays earnings") || lower.contains("orders cancelled") ||
            lower.contains("pay now") || lower.contains("map marker") || lower.contains("performance icon") || lower.contains("drag handle")) return false
        if (lower == "overview" || lower == "wallet" || lower == "home" || lower == "orders" || lower == "order" || lower == "surge" || lower == "image") return false
        if (Regex("""^[0-9]+\s*orders?(?:\s*cancelled|\s*completed)?$""", RegexOption.IGNORE_CASE).matches(lower)) return false
        if (Regex("""^[0-9]+/[0-9]+\s*completed\s*orders?$""", RegexOption.IGNORE_CASE).matches(lower)) return false
        if (Regex("""^[0-9]+(?:\.[0-9]+)?x$""").matches(lower)) return false
        if (Regex("""^customer\s+added.*""", RegexOption.IGNORE_CASE).matches(lower)) return false
        if (Regex("""^extra\s+from\s+customer.*""", RegexOption.IGNORE_CASE).matches(lower)) return false
        if (Regex("""^go\s+on-?duty.*""", RegexOption.IGNORE_CASE).matches(lower)) return false
        if (Regex("""^low\s+balance.*""", RegexOption.IGNORE_CASE).matches(lower)) return false
        if (Regex("""^searching\s+for.*""", RegexOption.IGNORE_CASE).matches(lower)) return false
        if (Regex("""^today'?s\s+earnings.*""", RegexOption.IGNORE_CASE).matches(lower)) return false
        if (Regex("""^take\s+action\s+now.*""", RegexOption.IGNORE_CASE).matches(lower)) return false
        if (Regex("""^send\s+message.*""", RegexOption.IGNORE_CASE).matches(lower)) return false
        if (Regex("""^message\s+customer.*""", RegexOption.IGNORE_CASE).matches(lower)) return false
        if (Regex("""^go\s+to\s+pickup.*""", RegexOption.IGNORE_CASE).matches(lower)) return false
        if (Regex("""^thanks\s+for.*""", RegexOption.IGNORE_CASE).matches(lower)) return false

        return true
    }

    protected open fun extractLocations(texts: List<String>): Pair<String, String> {
        var inDrop = false
        val pickupList = mutableListOf<String>()
        val dropList = mutableListOf<String>()

        for (text in texts) {
            val trimmed = text.trim()
            val lower = trimmed.lowercase()

            if (lower == "drop" || lower == "drop off" || lower == "destination" ||
                lower.startsWith("drop:") || lower.startsWith("destination:") ||
                lower.contains("drop distance") || lower.contains("to drop") ||
                Regex("""^[0-9]+(?:\.[0-9]+)?\s*(?:km|kms)?\s*drop\b""").containsMatchIn(lower)
            ) {
                inDrop = true
            } else if (lower == "pickup" || lower == "pick up" || lower == "from" ||
                lower.startsWith("pickup:") || lower.startsWith("from:") ||
                Regex("""^[0-9]+(?:\.[0-9]+)?\s*(?:km|kms)?\s*(?:away|pickup)\b""").containsMatchIn(lower)
            ) {
                inDrop = false
            }

            if (isLocationCandidate(trimmed)) {
                if (inDrop) {
                    if (!dropList.contains(trimmed)) dropList.add(trimmed)
                } else {
                    if (!pickupList.contains(trimmed)) pickupList.add(trimmed)
                }
            }
        }

        val pickupStr = if (pickupList.isNotEmpty()) {
            pickupList.joinToString(" — ")
        } else {
            "Not available"
        }

        val dropStr = if (dropList.isNotEmpty()) {
            dropList.joinToString(" — ")
        } else {
            "Not available"
        }

        return Pair(pickupStr, dropStr)
    }

    protected fun extractContainerTexts(node: AccessibilityNodeInfo?, output: MutableList<String>) {
        if (node == null) return
        node.text?.toString()?.trim()?.let { if (it.isNotEmpty()) output.add(it) }
        node.contentDescription?.toString()?.trim()?.let { if (it.isNotEmpty()) output.add(it) }

        val count = try { node.childCount } catch (_: Exception) { 0 }
        for (i in 0 until count) {
            val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
            extractContainerTexts(child, output)
        }
    }
}

/**
 * Ephemeral, same-read snapshot of one Rapido offer and its own Accept target.
 * AccessibilityNodeInfo references must be refreshed and revalidated immediately before action.
 */
data class RapidoOfferSnapshot(
    val offer: RideRuleInput,
    val acceptNode: AccessibilityNodeInfo,
    val orderCardContainer: AccessibilityNodeInfo,
    val windowId: Int,
    val capturedAtUptimeMs: Long
)

class RapidoAdapter(
    override val isAppInstalled: Boolean = true,
    private val actionExecutor: RapidoActionExecutor = DefaultRapidoActionExecutor()
) : BasePlatformAdapter() {
    override val platform: RidePlatform = RidePlatform.RAPIDO
    override val packageName: String = "com.rapido.rider"

    override fun isMatchingPackage(pkg: String): Boolean {
        if (pkg.contains("com.example", ignoreCase = true) || pkg.contains("com.aistudio", ignoreCase = true)) return false
        return pkg.contains("rapido", ignoreCase = true)
    }

    override fun performAcceptWithNode(rootNode: Any?, bookingId: String?): Boolean {
        return actionExecutor.performAccept(rootNode, bookingId)
    }

    fun performAcceptWithResult(rootNode: Any?, bookingId: String?): RapidoAcceptResult {
        return actionExecutor.performAcceptAndVerify(rootNode, bookingId)
    }

    fun performAcceptWithResult(
        rootNode: Any?,
        bookingId: String?,
        onActionDispatched: () -> Unit
    ): RapidoAcceptResult {
        val executor = actionExecutor as? DefaultRapidoActionExecutor
            ?: return actionExecutor.performAcceptAndVerify(rootNode, bookingId)
        executor.onAcceptActionDispatched = onActionDispatched
        return try {
            executor.performAcceptAndVerify(rootNode, bookingId)
        } finally {
            executor.onAcceptActionDispatched = null
        }
    }

    /**
     * Executes from the exact Accept target returned by parseOfferSnapshot().
     * The same card is re-read locally immediately before dispatch; if it changed,
     * the executor reacquires the current Rapido root and reparses rather than retargeting blindly.
     */
    fun performAcceptWithSnapshot(
        rootNode: Any?,
        bookingId: String?,
        snapshot: RapidoOfferSnapshot,
        expectedOffer: RideRuleInput,
        onActionDispatched: () -> Unit
    ): RapidoAcceptResult {
        val executor = actionExecutor as? DefaultRapidoActionExecutor
            ?: return actionExecutor.performAcceptAndVerify(rootNode, bookingId)

        var dispatchRoot = rootNode as? AccessibilityNodeInfo
            ?: return RapidoAcceptResult.Failed("Rapido root unavailable for snapshot dispatch")
        var dispatchSnapshot = snapshot

        if (!isSnapshotStillCurrent(dispatchRoot, dispatchSnapshot, expectedOffer, executor)) {
            val freshRoot = try { executor.activeNodeSupplier?.invoke() } catch (_: Exception) { null }
                ?: return RapidoAcceptResult.Failed("Original Rapido offer changed before dispatch")
            if (!freshRoot.packageName?.toString().equals(packageName, ignoreCase = true) ||
                !runCatching { freshRoot.refresh() }.getOrDefault(false)
            ) {
                return RapidoAcceptResult.Failed("Fresh Rapido root is no longer valid")
            }
            val freshSnapshot = parseOfferSnapshot(freshRoot)
                ?: return RapidoAcceptResult.Failed("Current Rapido card could not be reparsed")
            if (!isSnapshotStillCurrent(freshRoot, freshSnapshot, expectedOffer, executor)) {
                return RapidoAcceptResult.Failed("Current Rapido card no longer matches the evaluated offer")
            }
            dispatchRoot = freshRoot
            dispatchSnapshot = freshSnapshot
            Log.i("RideBossRapidoSpeed", "[FAST SNAPSHOT] Reacquired and revalidated the same offer before Accept dispatch")
        }

        executor.onAcceptActionDispatched = onActionDispatched
        return try {
            executor.performAcceptWithPrevalidatedNode(
                rootNode = dispatchRoot,
                bookingId = bookingId,
                acceptNode = dispatchSnapshot.acceptNode,
                cardContainer = dispatchSnapshot.orderCardContainer
            )
        } finally {
            executor.onAcceptActionDispatched = null
        }
    }

    private fun isNodeWithin(
        node: AccessibilityNodeInfo,
        expectedAncestor: AccessibilityNodeInfo,
        maxDepth: Int = 12
    ): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth <= maxDepth) {
            if (current == expectedAncestor) return true
            current = try { current.parent } catch (_: Exception) { null }
            depth++
        }
        return false
    }

    private fun isSnapshotStillCurrent(
        root: AccessibilityNodeInfo,
        snapshot: RapidoOfferSnapshot,
        expectedOffer: RideRuleInput,
        executor: DefaultRapidoActionExecutor
    ): Boolean {
        if (!root.packageName?.toString().equals(packageName, ignoreCase = true) ||
            root.windowId != snapshot.windowId ||
            snapshot.orderCardContainer.windowId != root.windowId ||
            !snapshot.orderCardContainer.packageName?.toString().equals(packageName, ignoreCase = true)
        ) return false

        if (!isNodeWithin(snapshot.orderCardContainer, root)) return false
        if (!runCatching { snapshot.orderCardContainer.refresh() }.getOrDefault(false)) return false
        if (!executor.isFreshRapidoAcceptTarget(root, snapshot.acceptNode)) return false
        // The exact Accept target must still be inside this same card after refresh. Never
        // allow a valid button elsewhere in the same Rapido window to receive this offer's tap.
        if (!isNodeWithin(snapshot.acceptNode, snapshot.orderCardContainer)) return false

        val currentCardTexts = mutableListOf<String>()
        extractContainerTexts(snapshot.orderCardContainer, currentCardTexts)
        if (currentCardTexts.isEmpty()) return false
        val currentOffer = parseNodeTexts(currentCardTexts) ?: return false
        val currentDropDistance = currentOffer.dropDistanceKm
            ?: if (expectedOffer.dropDistanceKm != null && currentOffer.pickupDistanceKm != null) {
                findBoundedSecondDistance(
                    snapshot.orderCardContainer,
                    root,
                    currentOffer.pickupDistanceKm,
                    currentOffer.fareInRupees
                )
            } else null

        fun normalizedLocation(value: String): String =
            value.lowercase()
                .replace(Regex("""[^\p{L}\p{N}]"""), " ")
                .trim()
                .replace(Regex("""\s+"""), " ")

        fun sameNumber(actual: Float?, expected: Float?): Boolean =
            if (actual == null || expected == null) actual == expected
            else actual.isFinite() && expected.isFinite() && kotlin.math.abs(actual - expected) <= 0.05f

        val currentIsBundle = currentOffer.isBundleOrder ||
            DefaultRapidoActionExecutor.isRapidoBundleOrder(
                snapshot.orderCardContainer,
                currentCardTexts
            ) ||
            DefaultRapidoActionExecutor.isRapidoBundleOrder(root, emptyList())
        // Stop-count labels and the verified header Base + Tip split can change order eligibility
        // even when the overall fare, distance and locality strings remain identical.
        val currentIsMultiStop = currentCardTexts.any {
            RideAccessibilityService.isStopCountBadgeText(it)
        }

        return sameNumber(currentOffer.fareInRupees, expectedOffer.fareInRupees) &&
            sameNumber(currentOffer.baseFareInRupees, expectedOffer.baseFareInRupees) &&
            sameNumber(currentOffer.tipFareInRupees, expectedOffer.tipFareInRupees) &&
            sameNumber(currentOffer.extraAmountInRupees, expectedOffer.extraAmountInRupees) &&
            sameNumber(currentOffer.pickupDistanceKm, expectedOffer.pickupDistanceKm) &&
            sameNumber(currentDropDistance, expectedOffer.dropDistanceKm) &&
            normalizedLocation(currentOffer.pickupArea) == normalizedLocation(expectedOffer.pickupArea) &&
            normalizedLocation(currentOffer.dropArea) == normalizedLocation(expectedOffer.dropArea) &&
            currentIsBundle == expectedOffer.isBundleOrder &&
            currentIsMultiStop == expectedOffer.isMultiStopOrder
    }

    fun checkConfirmation(rootNode: Any?): RapidoConfirmationObservation {
        return DefaultRapidoActionExecutor.checkConfirmationObservation(rootNode)
    }

    override fun performRejectWithNode(rootNode: Any?, bookingId: String?): Boolean {
        return actionExecutor.performReject(rootNode, bookingId)
    }

    fun performRejectWithValidatedFreshRoot(
        rootNode: Any?,
        bookingId: String?,
        validateFreshRoot: (AccessibilityNodeInfo) -> Boolean,
        isReviewedCard: (AccessibilityNodeInfo) -> Boolean
    ): Boolean {
        val executor = actionExecutor as? DefaultRapidoActionExecutor ?: return false
        return executor.performRejectWithValidatedFreshRoot(rootNode, bookingId, validateFreshRoot, isReviewedCard)
    }

    fun countRejectNodes(rootNode: Any?): Int {
        val root = rootNode as? AccessibilityNodeInfo ?: return 0
        val executor = actionExecutor as? DefaultRapidoActionExecutor ?: return 0
        return executor.countValidRejectTargets(root)
    }

    fun countAcceptNodes(rootNode: Any?): Int {
        val root = rootNode as? AccessibilityNodeInfo ?: return 0
        val executor = actionExecutor as? DefaultRapidoActionExecutor ?: return 0
        return executor.countValidAcceptNodes(root)
    }

    override fun parseRideEvent(rawPayload: Any): RideRuleInput? {
        return when (rawPayload) {
            is String -> parseNodeTexts(rawPayload.split("\n", " | ", ","))
            is List<*> -> parseNodeTexts(rawPayload.mapNotNull { it?.toString() })
            is Map<*, *> -> {
                val fare = (rawPayload["fare"] as? Number)?.toFloat()
                    ?: (rawPayload["fare"] as? String)?.toFloatOrNull()
                    ?: 0f
                val pickupDist = (rawPayload["pickupDistance"] as? Number)?.toFloat()
                    ?: (rawPayload["pickupDistance"] as? String)?.toFloatOrNull()
                val dropDist = (rawPayload["dropDistance"] as? Number)?.toFloat()
                    ?: (rawPayload["dropDistance"] as? String)?.toFloatOrNull()
                val pickup = (rawPayload["pickupArea"] as? String) ?: "Pickup Area"
                val drop = (rawPayload["dropArea"] as? String) ?: "Drop Area"
                val bookingId = (rawPayload["bookingId"] as? String) ?: "RP_${UUID.randomUUID().toString().take(8)}"

                RideRuleInput(
                    platform = platform,
                    fareInRupees = fare,
                    pickupDistanceKm = pickupDist,
                    pickupArea = pickup,
                    dropDistanceKm = dropDist,
                    dropArea = drop,
                    bookingId = bookingId
                )
            }
            else -> null
        }
    }

    data class RapidoFareDetails(
        val totalFare: Float,
        val baseFare: Float? = null,
        val tipFare: Float? = null
    )

    fun isNonOrderScreen(cleanTexts: List<String>): Boolean {
        for (text in cleanTexts) {
            val lower = text.lowercase().trim()
            if (lower.contains("today's earnings") || lower.contains("todays earnings") ||
                lower.contains("today earnings") || lower.contains("orders cancelled") ||
                lower.contains("order cancelled") || lower == "overview" || lower == "pay now" ||
                lower == "wallet" || lower == "map marker" || lower == "performance icon" ||
                lower == "drag handle" || lower == "go on-duty to receive orders" ||
                lower == "searching for orders") {
                return true
            }
        }
        return false
    }

    override fun parseNodeTexts(texts: List<String>): RideRuleInput? {
        val cleanTexts = texts.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanTexts.isEmpty()) return null

        // 0. Explicit rejection of non-order screens
        if (isNonOrderScreen(cleanTexts)) return null

        val fareDetails = extractRapidoFareDetails(cleanTexts) ?: return null
        val fare = fareDetails.totalFare
        if (fare <= 0f) return null

        val (pickupDist, dropDist) = extractRapidoDistances(cleanTexts)
        val (pickupArea, dropArea) = extractRapidoLocations(cleanTexts, dropDist)

        // Must have coherent order structure: valid pickup info (distance or non-empty candidate)
        val hasPickupInfo = (pickupDist != null && pickupDist > 0f) || (pickupArea != "Not available" && pickupArea.isNotBlank())
        if (!hasPickupInfo) return null

        if (pickupArea == "Not available" && dropArea == "Not available" && pickupDist == null && dropDist == null) {
            return null
        }

        val pDistInt = ((pickupDist ?: 0f) * 10).toInt()
        val dDistInt = ((dropDist ?: 0f) * 10).toInt()
        val bookingId = "RP_${(fare.toInt() * 31 + pDistInt * 17 + dDistInt) and 0x7FFFFFFF}"
        val isBundle = DefaultRapidoActionExecutor.isRapidoBundleOrder(null, cleanTexts)

        return RideRuleInput(
            platform = platform,
            fareInRupees = fare,
            pickupDistanceKm = pickupDist,
            pickupArea = pickupArea,
            dropDistanceKm = dropDist,
            dropArea = dropArea,
            bookingId = bookingId,
            baseFareInRupees = fareDetails.baseFare,
            tipFareInRupees = fareDetails.tipFare,
            // Only the verified fare-header +₹ split is eligible for Extra Amount rules.
            extraAmountInRupees = fareDetails.tipFare,
            isBundleOrder = isBundle
        )
    }

    /**
     * Read-only gate for the device-local Area Collector. This returns the same bounded
     * order-card container used by the live parser, but does not parse an offer or dispatch
     * any Accept/Reject/Skip action.
     */
    fun findVerifiedOrderCardContainerForReadOnlyCollection(
        rootNode: AccessibilityNodeInfo
    ): AccessibilityNodeInfo? {
        val executor = actionExecutor as? DefaultRapidoActionExecutor ?: return null
        if (executor.countDistinctAcceptCards(rootNode) != 1) return null
        val acceptNode = executor.findAcceptNode(rootNode) ?: return null
        return findOrderCardContainer(acceptNode, rootNode)
    }

    override fun parseNodeHierarchy(rootNode: Any?): RideRuleInput? =
        parseOfferSnapshot(rootNode)?.offer

    /**
     * Parses an offer once and keeps the exact Accept target found for this same visible card.
     * Callers must not cache this snapshot across orders or service reads.
     */
    fun parseOfferSnapshot(
        rootNode: Any?,
        onFailureStage: ((String) -> Unit)? = null
    ): RapidoOfferSnapshot? {
        val node = rootNode as? AccessibilityNodeInfo ?: run {
            onFailureStage?.invoke("ROOT_NOT_ACCESSIBILITY_NODE")
            return null
        }
        return parseOfferSnapshotInternal(
            node, globalClassificationRoot = node, sourceSubtreeOnly = false,
            onFailureStage = onFailureStage
        )
    }

    /**
     * Source-first parser: searches only the supplied changed subtree. It does not widen the
     * search to the full window; the caller uses the ordinary full-root parser as fallback.
     */
    fun parseOfferSnapshotFromSubtree(
        subtreeRoot: AccessibilityNodeInfo,
        fullRapidoRoot: AccessibilityNodeInfo,
        onFailureStage: ((String) -> Unit)? = null
    ): RapidoOfferSnapshot? {
        if (subtreeRoot.windowId != fullRapidoRoot.windowId ||
            !subtreeRoot.packageName?.toString().equals(packageName, ignoreCase = true) ||
            !fullRapidoRoot.packageName?.toString().equals(packageName, ignoreCase = true)
        ) {
            onFailureStage?.invoke("SOURCE_SCOPE_MISMATCH")
            return null
        }
        return parseOfferSnapshotInternal(
            subtreeRoot,
            globalClassificationRoot = fullRapidoRoot,
            sourceSubtreeOnly = true,
            onFailureStage = onFailureStage
        )
    }

    private fun parseOfferSnapshotInternal(
        node: AccessibilityNodeInfo,
        globalClassificationRoot: AccessibilityNodeInfo,
        sourceSubtreeOnly: Boolean,
        onFailureStage: ((String) -> Unit)? = null
    ): RapidoOfferSnapshot? {
        // A genuine Rapido order card MUST have an active Accept CTA.
        val defaultExecutor = actionExecutor as? DefaultRapidoActionExecutor
        // The default executor already checks known view IDs, native text search and its
        // bounded hierarchy traversal. Do not repeat a second full subtree traversal when
        // that complete lookup finds no Accept target. Custom executors retain the adapter fallback.
        val acceptNode = if (defaultExecutor != null) {
            if (sourceSubtreeOnly) defaultExecutor.findAcceptNodeInSubtree(node)
            else defaultExecutor.findAcceptNode(node)
        } else {
            searchAcceptNode(node)
        } ?: run {
            onFailureStage?.invoke("ACCEPT_NODE_NOT_FOUND")
            return null
        }

        // Walk the Accept ancestry while accumulating sibling text once. This avoids rescanning
        // the complete descendant tree separately at every ancestor level.
        val cardSnapshot = findOrderCardSnapshot(acceptNode, node) ?: run {
            onFailureStage?.invoke("ORDER_CARD_NOT_FOUND")
            return null
        }
        val orderCardContainer = cardSnapshot.node
        val cardTexts = cardSnapshot.texts
        if (cardTexts.isEmpty()) {
            onFailureStage?.invoke("ORDER_CARD_TEXT_EMPTY")
            return null
        }

        val initialOffer = parseNodeTexts(cardTexts) ?: run {
            onFailureStage?.invoke("OFFER_FIELDS_NOT_PARSED")
            return null
        }
        val isBundle = initialOffer.isBundleOrder ||
                DefaultRapidoActionExecutor.isRapidoBundleOrder(orderCardContainer, cardTexts) ||
                DefaultRapidoActionExecutor.isRapidoBundleOrder(globalClassificationRoot, emptyList())
        var offer = if (isBundle) initialOffer.copy(isBundleOrder = true) else initialOffer

        // Preserve the established bounded Next Order fallback for a missing drop distance.
        if (offer.dropDistanceKm == null && offer.pickupDistanceKm != null) {
            val secondDist = findBoundedSecondDistance(
                orderCardContainer, node, offer.pickupDistanceKm, offer.fareInRupees
            )
            if (secondDist != null) {
                val pDistInt = (offer.pickupDistanceKm * 10).toInt()
                val dDistInt = (secondDist * 10).toInt()
                val updatedBookingId =
                    "RP_${(offer.fareInRupees.toInt() * 31 + pDistInt * 17 + dDistInt) and 0x7FFFFFFF}"
                offer = offer.copy(
                    dropDistanceKm = secondDist,
                    bookingId = updatedBookingId,
                    isBundleOrder = isBundle
                )
            }
        }

        return RapidoOfferSnapshot(
            offer = offer,
            acceptNode = acceptNode,
            orderCardContainer = orderCardContainer,
            windowId = globalClassificationRoot.windowId,
            capturedAtUptimeMs = android.os.SystemClock.uptimeMillis()
        )
    }

    private fun findBoundedSecondDistance(
        cardContainer: AccessibilityNodeInfo,
        rootNode: AccessibilityNodeInfo,
        knownPickupDist: Float,
        fare: Float
    ): Float? {
        var currentParent: AccessibilityNodeInfo? = cardContainer.parent
        var depth = 0

        while (currentParent != null && depth < 2 && currentParent != rootNode) {
            val childCount = try { currentParent.childCount } catch (_: Exception) { 0 }
            for (i in 0 until childCount) {
                val sibling = try { currentParent.getChild(i) } catch (_: Exception) { null } ?: continue
                if (sibling == cardContainer) continue

                val siblingTexts = mutableListOf<String>()
                extractContainerTextsBounded(sibling, siblingTexts, maxDepth = 3)
                if (siblingTexts.isEmpty()) continue

                val combined = siblingTexts.joinToString(" ").lowercase()
                // Explicitly exclude active ongoing ride navigation & controls
                if (combined.contains("complete ride") || combined.contains("go to drop") ||
                    combined.contains("searching for orders") || combined.contains("today's earnings") ||
                    combined.contains("today earnings")) {
                    continue
                }

                val normalized = normalizeDistanceTokens(siblingTexts)
                val (pDist, dDist) = extractRapidoDistances(normalized)

                val candidate = dDist ?: pDist
                if (candidate != null && candidate > 0f && candidate in 0.1f..150f) {
                    // Exclude if it equals the known pickup distance or the fare amount
                    if (kotlin.math.abs(candidate - knownPickupDist) > 0.05f &&
                        kotlin.math.abs(candidate - fare) > 0.5f) {
                        return candidate
                    }
                }
            }
            currentParent = currentParent.parent
            depth++
        }
        return null
    }

    private fun extractContainerTextsBounded(node: AccessibilityNodeInfo?, output: MutableList<String>, maxDepth: Int) {
        if (node == null || maxDepth < 0) return
        node.text?.toString()?.trim()?.let { if (it.isNotEmpty()) output.add(it) }
        node.contentDescription?.toString()?.trim()?.let { if (it.isNotEmpty()) output.add(it) }

        val count = try { node.childCount } catch (_: Exception) { 0 }
        for (i in 0 until count) {
            val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
            extractContainerTextsBounded(child, output, maxDepth - 1)
        }
    }

    private fun searchAcceptNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val acceptWordRegex = Regex("""\baccept\b""", RegexOption.IGNORE_CASE)
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        while (queue.isNotEmpty()) {
            val curr = queue.removeFirst()
            val text = curr.text?.toString() ?: ""
            val desc = curr.contentDescription?.toString() ?: ""
            val viewId = curr.viewIdResourceName ?: ""

            val lowerText = text.lowercase()
            val lowerDesc = desc.lowercase()
            val lowerId = viewId.lowercase()

            if (!lowerText.contains("accepted") && !lowerDesc.contains("accepted") &&
                !lowerText.contains("reject") && !lowerDesc.contains("reject") &&
                !lowerText.contains("decline") && !lowerDesc.contains("decline")) {
                if (acceptWordRegex.containsMatchIn(lowerText) || acceptWordRegex.containsMatchIn(lowerDesc) ||
                    lowerId.contains("btn_accept") || lowerId.contains("btnaccept") || lowerId.contains("accept_button")) {
                    return curr
                }
            }

            for (i in 0 until curr.childCount) {
                curr.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private data class RapidoOrderCardSnapshot(
        val node: AccessibilityNodeInfo,
        val texts: List<String>
    )

    private fun findOrderCardSnapshot(
        acceptNode: AccessibilityNodeInfo,
        rootNode: AccessibilityNodeInfo
    ): RapidoOrderCardSnapshot? {
        var current: AccessibilityNodeInfo? = try { acceptNode.parent } catch (_: Exception) { null }
        var texts = mutableListOf<String>()
        if (current == null) return null
        extractContainerTexts(current, texts)

        var bestCandidate: RapidoOrderCardSnapshot? = null
        var depth = 0

        while (current != null && depth <= 8) {
            val combined = texts.joinToString(" ").lowercase()
            if (combined.contains("complete ride") || combined.contains("today's earnings") ||
                combined.contains("searching for orders")
            ) break

            val fareDetails = extractRapidoFareDetails(texts)
            val (pickupDistance, dropDistance) = extractRapidoDistances(texts)
            val (pickupLocation, dropLocation) = extractRapidoLocations(texts, dropDistance)
            val hasFare = fareDetails != null && fareDetails.totalFare > 0f
            val hasLocation = (pickupLocation != "Not available" && pickupLocation.isNotBlank()) ||
                (dropLocation != "Not available" && dropLocation.isNotBlank()) ||
                pickupDistance != null || dropDistance != null

            if (hasFare && hasLocation) {
                if (pickupDistance != null && dropDistance != null) {
                    return RapidoOrderCardSnapshot(current, texts.toList())
                }
                if (bestCandidate == null) {
                    bestCandidate = RapidoOrderCardSnapshot(current, texts.toList())
                }
            } else if (hasFare && bestCandidate == null) {
                bestCandidate = RapidoOrderCardSnapshot(current, texts.toList())
            }

            // The supplied root is the visibility boundary. Never promote beyond it.
            if (current == rootNode) break
            val parent = try { current.parent } catch (_: Exception) { null } ?: break

            // Rebuild the parent's text order from its own labels, the already-read current
            // branch, and only the not-yet-read sibling subtrees.
            val parentTexts = mutableListOf<String>()
            parent.text?.toString()?.trim()?.let { if (it.isNotEmpty()) parentTexts.add(it) }
            parent.contentDescription?.toString()?.trim()?.let { if (it.isNotEmpty()) parentTexts.add(it) }
            val childCount = try { parent.childCount } catch (_: Exception) { 0 }
            var reusedBranch = false
            for (index in 0 until childCount) {
                val child = try { parent.getChild(index) } catch (_: Exception) { null } ?: continue
                if (!reusedBranch && child == current) {
                    parentTexts.addAll(texts)
                    reusedBranch = true
                } else {
                    extractContainerTexts(child, parentTexts)
                }
            }
            if (!reusedBranch) {
                // Some OEM Accessibility providers do not preserve node equality across parent
                // lookups. Use the original full subtree read as a safe compatibility fallback.
                parentTexts.clear()
                extractContainerTexts(parent, parentTexts)
            }

            texts = parentTexts
            current = parent
            depth++
        }
        return bestCandidate
    }

    private fun findOrderCardContainer(
        acceptNode: AccessibilityNodeInfo,
        rootNode: AccessibilityNodeInfo
    ): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = acceptNode.parent
        var bestCandidate: AccessibilityNodeInfo? = null

        var depth = 0
        while (current != null && depth <= 8) {
            val texts = mutableListOf<String>()
            extractContainerTexts(current, texts)

            val combined = texts.joinToString(" ").lowercase()
            // Do not climb into background active trip or driver dashboard
            if (combined.contains("complete ride") || combined.contains("today's earnings") ||
                combined.contains("searching for orders")) {
                break
            }

            val fareDetails = extractRapidoFareDetails(texts)
            val (pDist, dDist) = extractRapidoDistances(texts)
            val (pLoc, dLoc) = extractRapidoLocations(texts, dDist)

            val hasFare = fareDetails != null && fareDetails.totalFare > 0f
            val hasLocation = (pLoc != "Not available" && pLoc.isNotBlank()) ||
                    (dLoc != "Not available" && dLoc.isNotBlank()) ||
                    pDist != null || dDist != null

            if (hasFare && hasLocation) {
                if (pDist != null && dDist != null) {
                    return current
                }
                if (bestCandidate == null) {
                    bestCandidate = current
                }
            } else if (hasFare && bestCandidate == null) {
                bestCandidate = current
            }

            // A floating Rapido card can be the supplied root itself. Never climb outside it.
            if (current == rootNode) break
            current = current.parent
            depth++
        }

        return bestCandidate
    }

    fun extractRapidoLocations(cleanTexts: List<String>, dropDist: Float?): Pair<String, String> {
        val candidates = mutableListOf<Pair<Int, String>>()
        for (i in cleanTexts.indices) {
            val text = cleanTexts[i]
            if (isLocationCandidate(text)) {
                candidates.add(i to text)
            }
        }

        if (candidates.isEmpty()) {
            return Pair("Not available", "Not available")
        }

        fun cleanCandidateText(raw: String): String {
            return raw.trim()
                .replace(Regex("""^(?:pickup|pick\s*up|from)\s*[:–—\-]\s*""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""^(?:drop|destination|to\s*drop|to)\s*[:–—\-]\s*""", RegexOption.IGNORE_CASE), "")
                .trim()
        }

        // 1. Check for explicit Pickup / Drop labels in candidates
        val explicitPickup = mutableListOf<String>()
        val explicitDrop = mutableListOf<String>()
        for ((_, text) in candidates) {
            val lower = text.lowercase().trim()
            if (lower.startsWith("drop:") || lower.startsWith("drop -") || lower.startsWith("to:") || lower.startsWith("destination:")) {
                explicitDrop.add(cleanCandidateText(text))
            } else if (lower.startsWith("pickup:") || lower.startsWith("pickup -") || lower.startsWith("from:")) {
                explicitPickup.add(cleanCandidateText(text))
            }
        }

        if (explicitDrop.isNotEmpty()) {
            val pStr = if (explicitPickup.isNotEmpty()) {
                explicitPickup.joinToString(" — ")
            } else {
                val nonDrop = candidates.map { cleanCandidateText(it.second) }.filter { !explicitDrop.contains(it) }
                if (nonDrop.isNotEmpty()) nonDrop.joinToString(" — ") else "Not available"
            }
            return Pair(pStr, explicitDrop.joinToString(" — "))
        }

        // 2. Find explicit Drop boundary index in cleanTexts
        var dropBoundaryIndex = -1
        for (i in cleanTexts.indices) {
            val lower = cleanTexts[i].lowercase().trim()
            if (lower == "drop" || lower == "to drop" || lower == "destination" ||
                lower == "drop off" || lower == "drop location" || lower == "drop area" ||
                lower.startsWith("drop ") || lower.contains("drop distance") ||
                Regex("""^[0-9]+(?:\.[0-9]+)?\s*(?:km|kms)?\s*drop\b""").containsMatchIn(lower)) {
                dropBoundaryIndex = i
                break
            }
        }

        // 3. If no explicit drop text found, check for drop distance occurrence
        if (dropBoundaryIndex == -1 && dropDist != null) {
            val dStr = if (dropDist % 1.0f == 0f) "${dropDist.toInt()}" else "$dropDist"
            for (i in cleanTexts.indices) {
                val node = cleanTexts[i]
                if (node.contains("$dStr km", ignoreCase = true) ||
                    node.contains("$dropDist km", ignoreCase = true) ||
                    Regex("""\b${Regex.escape(dStr)}\s*(?:km|kms|kilometers)\b""", RegexOption.IGNORE_CASE).containsMatchIn(node)) {
                    dropBoundaryIndex = i
                    break
                }
            }
        }

        val pickupParts = mutableListOf<String>()
        val dropParts = mutableListOf<String>()

        if (dropBoundaryIndex != -1) {
            for ((idx, text) in candidates) {
                val cleaned = cleanCandidateText(text)
                if (idx < dropBoundaryIndex) {
                    pickupParts.add(cleaned)
                } else if (idx > dropBoundaryIndex) {
                    dropParts.add(cleaned)
                }
            }
        }

        // 4. Robust Sequential Split Fallback:
        // When one side is empty and >= 2 candidate locations exist (e.g. distances placed at header or bottom of card),
        // partition candidates so Pickup gets first half and Drop gets second half.
        if (dropParts.isEmpty() && pickupParts.size >= 2) {
            val half = (pickupParts.size + 1) / 2
            val p = pickupParts.take(half)
            val d = pickupParts.drop(half)
            pickupParts.clear()
            pickupParts.addAll(p)
            dropParts.clear()
            dropParts.addAll(d)
        } else if (pickupParts.isEmpty() && dropParts.size >= 2) {
            val half = (dropParts.size + 1) / 2
            val p = dropParts.take(half)
            val d = dropParts.drop(half)
            pickupParts.clear()
            pickupParts.addAll(p)
            dropParts.clear()
            dropParts.addAll(d)
        } else if (pickupParts.isEmpty() && dropParts.isEmpty()) {
            val cleanedCandidates = candidates.map { cleanCandidateText(it.second) }
            if (cleanedCandidates.size >= 2) {
                val half = (cleanedCandidates.size + 1) / 2
                pickupParts.addAll(cleanedCandidates.take(half))
                dropParts.addAll(cleanedCandidates.drop(half))
            } else if (cleanedCandidates.isNotEmpty()) {
                pickupParts.add(cleanedCandidates[0])
            }
        }

        val pStr = if (pickupParts.isNotEmpty()) pickupParts.joinToString(" — ") else "Not available"
        val dStr = if (dropParts.isNotEmpty()) dropParts.joinToString(" — ") else "Not available"

        return Pair(pStr, dStr)
    }

    fun extractRapidoFare(cleanTexts: List<String>): Float? {
        return extractRapidoFareDetails(cleanTexts)?.totalFare
    }

    private fun isUnrelatedFareContext(text: String): Boolean {
        val lower = text.lowercase().trim()
        return lower.contains("customer added") ||
                lower.contains("extra from customer") ||
                lower.contains("today's earnings") ||
                lower.contains("todays earnings") ||
                lower.contains("today earnings") ||
                lower.contains("earnings") ||
                lower.contains("wallet") ||
                lower.contains("balance") ||
                lower.contains("pay now") ||
                lower.contains("overview") ||
                lower.contains("cancelled") ||
                lower.contains("penalty") ||
                lower.contains("incentive") ||
                lower.contains("due") ||
                lower.contains("orders")
    }

    fun extractRapidoFareDetails(cleanTexts: List<String>): RapidoFareDetails? {
        if (isNonOrderScreen(cleanTexts)) return null

        // Some verified Rapido fare cards render "Base ₹81 + Tip ₹40" in one
        // accessibility node. The plain split pattern cannot cross the "Tip" label.
        // Require explicit Base + Tip labels AND the + connector; do not infer an
        // extra from Total Fare or independent customer-tip banners.
        val labeledHeaderSplit = Regex(
            """\bbase(?:\s+fare)?\s*(?:₹|Rs\.?|INR)\s*([0-9]{1,5}(?:\.[0-9]{1,2})?)\s*\+\s*tip\s*(?:₹|Rs\.?|INR)\s*([0-9]{1,5}(?:\.[0-9]{1,2})?)""",
            RegexOption.IGNORE_CASE
        )
        for (node in cleanTexts) {
            if (isUnrelatedFareContext(node)) continue
            val split = labeledHeaderSplit.find(node) ?: continue
            val base = split.groupValues[1].toFloatOrNull() ?: continue
            val extra = split.groupValues[2].toFloatOrNull() ?: continue
            val total = base + extra
            if (total in 5f..10000f) {
                return RapidoFareDetails(totalFare = total, baseFare = base, tipFare = extra)
            }
        }

        val splitRegex = Regex("""(?:₹|Rs\.?|INR)?\s*([0-9]{1,5}(?:\.[0-9]{1,2})?)\s*\+\s*(?:₹|Rs\.?|INR)?\s*([0-9]{1,5}(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE)

        // 1. First check individual nodes for explicit split fare (e.g. "₹81 + ₹22", "81 + 22", "₹81+₹22")
        for (node in cleanTexts) {
            if (isUnrelatedFareContext(node)) continue
            val match = splitRegex.find(node)
            if (match != null) {
                val f1 = match.groupValues[1].toFloatOrNull()
                val f2 = match.groupValues[2].toFloatOrNull()
                if (f1 != null && f2 != null) {
                    val total = f1 + f2
                    if (total in 5f..10000f) {
                        return RapidoFareDetails(totalFare = total, baseFare = f1, tipFare = f2)
                    }
                }
            }
        }

        // 2. Check adjacent node sequences where "+" connects two immediate fare amounts
        for (i in 0 until cleanTexts.size) {
            val curr = cleanTexts[i].trim()
            if (curr == "+" || curr == "＋") {
                val prev = if (i > 0) cleanTexts[i - 1] else ""
                val next = if (i + 1 < cleanTexts.size) cleanTexts[i + 1] else ""
                if (isUnrelatedFareContext(prev) || isUnrelatedFareContext(next)) continue
                val f1 = extractSingleFare(prev)
                val f2 = extractSingleFare(next)
                if (f1 != null && f2 != null) {
                    val total = f1 + f2
                    if (total in 5f..10000f) return RapidoFareDetails(totalFare = total, baseFare = f1, tipFare = f2)
                }
            } else if (curr.endsWith("+") || curr.endsWith("＋")) {
                val prevPart = curr.dropLast(1).trim()
                val next = if (i + 1 < cleanTexts.size) cleanTexts[i + 1] else ""
                if (isUnrelatedFareContext(prevPart) || isUnrelatedFareContext(next)) continue
                val f1 = extractSingleFare(prevPart)
                val f2 = extractSingleFare(next)
                if (f1 != null && f2 != null) {
                    val total = f1 + f2
                    if (total in 5f..10000f) return RapidoFareDetails(totalFare = total, baseFare = f1, tipFare = f2)
                }
            } else if (curr.startsWith("+") || curr.startsWith("＋")) {
                val prev = if (i > 0) cleanTexts[i - 1] else ""
                val nextPart = curr.drop(1).trim()
                if (isUnrelatedFareContext(prev) || isUnrelatedFareContext(nextPart)) continue
                val f1 = extractSingleFare(prev)
                val f2 = extractSingleFare(nextPart)
                if (f1 != null && f2 != null) {
                    val total = f1 + f2
                    if (total in 5f..10000f) return RapidoFareDetails(totalFare = total, baseFare = f1, tipFare = f2)
                }
            }
        }

        // 3. Check combined text for split regex (excluding unrelated context)
        val validFareTexts = cleanTexts.filter { !isUnrelatedFareContext(it) }
        val combined = validFareTexts.joinToString(" ")
        val match = splitRegex.find(combined)
        if (match != null) {
            val f1 = match.groupValues[1].toFloatOrNull()
            val f2 = match.groupValues[2].toFloatOrNull()
            if (f1 != null && f2 != null) {
                val total = f1 + f2
                if (total in 5f..10000f) {
                    return RapidoFareDetails(totalFare = total, baseFare = f1, tipFare = f2)
                }
            }
        }

        // A single displayed total is a usable base fare only when Rapido explicitly
        // labels it "Total Fare" and the same offer card contains no separate tip evidence.
        // Do not infer a base from a bare currency amount or from a card that mentions a
        // customer-added tip whose header split was not verified.
        val hasExplicitTotalFareLabel = cleanTexts.any {
            Regex("""\btotal\s+fare\b""", RegexOption.IGNORE_CASE).containsMatchIn(it)
        }
        val hasSeparateTipEvidence = cleanTexts.any { text ->
            val lower = text.lowercase()
            Regex("""\btip\b""", RegexOption.IGNORE_CASE).containsMatchIn(text) ||
                lower.contains("customer added") ||
                lower.contains("extra from customer")
        }
        val verifiedSingleTotalAsBase = hasExplicitTotalFareLabel && !hasSeparateTipEvidence

        // 4. Fallback to single fare from individual nodes
        for (i in cleanTexts.indices) {
            val node = cleanTexts[i]
            if (isUnrelatedFareContext(node)) continue
            val prev = if (i > 0) cleanTexts[i - 1] else ""
            val next = if (i + 1 < cleanTexts.size) cleanTexts[i + 1] else ""
            if (isUnrelatedFareContext(prev) || isUnrelatedFareContext(next)) continue

            val f = extractSingleFare(node)
            if (f != null) {
                return RapidoFareDetails(
                    totalFare = f,
                    baseFare = f.takeIf { verifiedSingleTotalAsBase },
                    tipFare = null
                )
            }
        }

        // 5. Fallback to single fare from combined string
        val single = extractSingleFare(combined)
        return if (single != null) {
            RapidoFareDetails(
                totalFare = single,
                baseFare = single.takeIf { verifiedSingleTotalAsBase },
                tipFare = null
            )
        } else null
    }

    private fun extractSingleFare(text: String): Float? {
        if (isUnrelatedFareContext(text)) return null
        val patterns = listOf(
            Regex("""(?:₹|Rs\.?|INR)\s*([0-9]{1,5}(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE),
            Regex("""([0-9]{1,5}(?:\.[0-9]{1,2})?)\s*(?:₹|Rs\.?|INR)""", RegexOption.IGNORE_CASE)
        )
        for (pat in patterns) {
            val m = pat.find(text)
            if (m != null) {
                val v = m.groupValues[1].toFloatOrNull()
                if (v != null && v in 10f..10000f) {
                    return v
                }
            }
        }
        val pure = text.trim().toFloatOrNull()
        if (pure != null && pure in 10f..10000f) {
            return pure
        }
        return null
    }

    private fun normalizeDistanceTokens(rawTexts: List<String>): List<String> {
        val result = mutableListOf<String>()
        var i = 0
        val speedRegex = Regex("""\b[0-9]+(?:\.[0-9]+)?\s*(?:km/h|kmph|km\s*/\s*h|km/hr)\b""", RegexOption.IGNORE_CASE)

        while (i < rawTexts.size) {
            val curr = rawTexts[i].trim()
            val lowerCurr = curr.lowercase()

            // Skip current-trip navigation texts
            if (lowerCurr.contains("complete ride") || lowerCurr == "go to drop") {
                i++
                continue
            }

            // Remove speed indicators like "16 km/h" or "16km/h" so they cannot be confused with trip distance
            val cleanedCurr = curr.replace(speedRegex, "").trim()

            // Check if curr is a split number and next item is "km" / "kms" / "kilometers"
            if (i + 1 < rawTexts.size) {
                val next = rawTexts[i + 1].trim()
                val lowerNext = next.lowercase()
                val isNumber = cleanedCurr.matches(Regex("""^[0-9]+(?:\.[0-9]+)?$"""))
                val isKmUnit = lowerNext.matches(Regex("""^(?:km|kms|kilometers)\b.*""")) &&
                        !lowerNext.contains("km/h") && !lowerNext.contains("kmph") && !lowerNext.contains("km / h")

                if (isNumber && isKmUnit) {
                    val num = cleanedCurr.toFloatOrNull()
                    if (num != null && num in 0.1f..150f) {
                        // Check if preceding token was a label like "drop", "destination", "pickup", "•", "▼"
                        val prev = if (result.isNotEmpty()) result.last().lowercase().trim() else ""
                        val combined = if (prev.contains("drop") || prev == "▼" || prev.contains("destination") || prev.contains("to")) {
                            "drop $cleanedCurr $next"
                        } else if (prev.contains("pickup") || prev == "•" || prev.contains("from")) {
                            "pickup $cleanedCurr $next"
                        } else {
                            "$cleanedCurr $next"
                        }
                        result.add(combined)
                        i += 2
                        continue
                    }
                }
            }

            if (cleanedCurr.isNotEmpty()) {
                result.add(cleanedCurr)
            }
            i++
        }
        return result
    }

    fun extractRapidoDistances(cleanTexts: List<String>): Pair<Float?, Float?> {
        val normalized = normalizeDistanceTokens(cleanTexts)
        var pickupDist: Float? = null
        var dropDist: Float? = null

        val pickupPrefixRegex = Regex("""(?:pickup|pick\s*up|away|to\s*pickup)[\s:]*([0-9]+(?:\.[0-9]+)?)\s*(?:km|kms|kilometers)?(?!\s*(?:/\s*h|ph|/\s*hr))\b""", RegexOption.IGNORE_CASE)
        val pickupSuffixRegex = Regex("""([0-9]+(?:\.[0-9]+)?)\s*(?:km|kms|kilometers)?\s*(?:away|pickup|to\s*pickup)\b(?!\s*(?:/\s*h|ph|/\s*hr))\b""", RegexOption.IGNORE_CASE)
        val dropPrefixRegex = Regex("""(?:drop|trip|distance|destination|to\s*drop)[\s:]*([0-9]+(?:\.[0-9]+)?)\s*(?:km|kms|kilometers)?(?!\s*(?:/\s*h|ph|/\s*hr))\b""", RegexOption.IGNORE_CASE)
        val dropSuffixRegex = Regex("""([0-9]+(?:\.[0-9]+)?)\s*(?:km|kms|kilometers)?\s*(?:drop|trip|to\s*drop)\b(?!\s*(?:/\s*h|ph|/\s*hr))\b""", RegexOption.IGNORE_CASE)

        // 1. Explicit labeled distances per node
        for (node in normalized) {
            if (node.contains("km/h", ignoreCase = true) || node.contains("kmph", ignoreCase = true)) continue

            if (pickupDist == null) {
                val pMatch = pickupPrefixRegex.find(node) ?: pickupSuffixRegex.find(node)
                if (pMatch != null) {
                    pickupDist = pMatch.groupValues[1].toFloatOrNull()
                }
            }
            if (dropDist == null) {
                val dMatch = dropPrefixRegex.find(node) ?: dropSuffixRegex.find(node)
                if (dMatch != null) {
                    dropDist = dMatch.groupValues[1].toFloatOrNull()
                }
            }
        }

        // 2. Sequential occurrence fallback in Rapido offer tree: 1st distance = Pickup, 2nd distance = Drop
        if (pickupDist == null || dropDist == null) {
            val generalDistRegex = Regex("""([0-9]+(?:\.[0-9]+)?)\s*(?:km|kms|kilometers)\b(?!\s*(?:/\s*h|ph|/\s*hr))\b""", RegexOption.IGNORE_CASE)
            val foundDistances = mutableListOf<Float>()
            for (node in normalized) {
                if (node.contains("km/h", ignoreCase = true) || node.contains("kmph", ignoreCase = true)) continue
                generalDistRegex.findAll(node).forEach { m ->
                    m.groupValues[1].toFloatOrNull()?.let { dist ->
                        if (dist in 0.1f..150f) {
                            foundDistances.add(dist)
                        }
                    }
                }
            }

            if (pickupDist == null && dropDist == null) {
                if (foundDistances.size >= 2) {
                    pickupDist = foundDistances[0]
                    dropDist = foundDistances[1]
                } else if (foundDistances.size == 1) {
                    val combined = normalized.joinToString(" ").lowercase()
                    if (combined.contains("drop") || combined.contains("trip") || combined.contains("destination")) {
                        dropDist = foundDistances[0]
                    } else {
                        pickupDist = foundDistances[0]
                    }
                }
            } else if (pickupDist == null && foundDistances.isNotEmpty()) {
                pickupDist = foundDistances.firstOrNull { it != dropDist }
            } else if (dropDist == null && foundDistances.isNotEmpty()) {
                dropDist = foundDistances.firstOrNull { it != pickupDist }
            }
        }

        return Pair(pickupDist, dropDist)
    }

    override suspend fun performAccept(bookingId: String): Boolean = false
    override suspend fun performReject(bookingId: String): Boolean = false
    override suspend fun performSkip(bookingId: String): Boolean = false
}

class OlaAdapter(
    override val isAppInstalled: Boolean = true
) : BasePlatformAdapter() {
    companion object {
        /**
         * Status marker for Ola live automation:
         * Marked as EXPERIMENTAL / COMING SOON for Ride Boss MVP.
         * Auto-accept is disabled by default for MVP production use, while preserving
         * the entire parsing, diagnostic, and tap implementation for future development.
         */
        const val STATUS = "COMING_SOON"
        const val DISPLAY_STATUS = "Ola — Coming Soon"
        const val IS_EXPERIMENTAL_LIVE_ENABLED = false
    }

    override val platform: RidePlatform = RidePlatform.OLA
    override val packageName: String = "com.olacabs.partner"

    override fun isMatchingPackage(pkg: String): Boolean {
        if (pkg.contains("com.example", ignoreCase = true) || pkg.contains("com.aistudio", ignoreCase = true)) return false
        return pkg.contains("ola", ignoreCase = true) || pkg.contains("olacabs", ignoreCase = true)
    }

    override fun parseRideEvent(rawPayload: Any): RideRuleInput? {
        return when (rawPayload) {
            is String -> parseNodeTexts(rawPayload.split("\n", " | ", ","))
            is List<*> -> parseNodeTexts(rawPayload.mapNotNull { it?.toString() })
            is Map<*, *> -> {
                val fare = (rawPayload["fare"] as? Number)?.toFloat()
                    ?: (rawPayload["fare"] as? String)?.toFloatOrNull()
                    ?: 0f
                val pickupDist = (rawPayload["pickupDistance"] as? Number)?.toFloat()
                    ?: (rawPayload["pickupDistance"] as? String)?.toFloatOrNull()
                val dropDist = (rawPayload["dropDistance"] as? Number)?.toFloat()
                    ?: (rawPayload["dropDistance"] as? String)?.toFloatOrNull()
                val pickup = (rawPayload["pickupArea"] as? String) ?: "Pickup Location"
                val drop = (rawPayload["dropArea"] as? String) ?: "Drop Location"
                val bookingId = (rawPayload["bookingId"] as? String) ?: "OLA_${UUID.randomUUID().toString().take(8)}"

                RideRuleInput(
                    platform = platform,
                    fareInRupees = fare,
                    pickupDistanceKm = pickupDist,
                    pickupArea = pickup,
                    dropDistanceKm = dropDist,
                    dropArea = drop,
                    bookingId = bookingId
                )
            }
            else -> null
        }
    }

    override fun parseNodeTexts(texts: List<String>): RideRuleInput? {
        val combined = texts.joinToString(" ")
        val fare = extractFare(combined) ?: return null
        val (pickupDist, dropDist) = extractDistances(combined)
        val (pickupArea, dropArea) = extractLocations(texts)

        return RideRuleInput(
            platform = platform,
            fareInRupees = fare,
            pickupDistanceKm = pickupDist,
            pickupArea = pickupArea,
            dropDistanceKm = dropDist,
            dropArea = dropArea,
            bookingId = "OLA_${System.currentTimeMillis() % 100000}"
        )
    }

    override suspend fun performAccept(bookingId: String): Boolean = false
    override suspend fun performReject(bookingId: String): Boolean = false
    override suspend fun performSkip(bookingId: String): Boolean = false
}

/**
 * Central Offer Detector registry for all supported driver platforms.
 */
class RideOfferDetector(
    private val adapters: List<PlatformAdapter> = listOf(
        RapidoAdapter()
    )
) {
    fun getAdapterForPackage(packageName: String): PlatformAdapter? {
        return adapters.firstOrNull { it.isMatchingPackage(packageName) }
    }

    fun getAdapterForPlatform(platform: RidePlatform): PlatformAdapter? {
        return adapters.firstOrNull { it.platform == platform }
    }

    fun detectOffer(packageName: String, texts: List<String>): RideRuleInput? {
        val adapter = getAdapterForPackage(packageName) ?: return null
        return adapter.parseNodeTexts(texts)
    }

    fun detectOfferFromPayload(packageName: String, payload: Any): RideRuleInput? {
        val adapter = getAdapterForPackage(packageName) ?: return null
        return adapter.parseRideEvent(payload)
    }
}

