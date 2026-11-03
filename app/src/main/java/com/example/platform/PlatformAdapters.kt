package com.example.platform

import android.graphics.Rect
import android.os.SystemClock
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
    /** The single allowed fallback was already used in the initial action path. */
    object PendingAfterFallback : RapidoAcceptResult()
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

interface RapidoActionExecutor {
    fun performAccept(rootNode: Any?, bookingId: String? = null): Boolean
    fun performReject(rootNode: Any?, bookingId: String? = null): Boolean
    /** Single dispatched click at most; caller verifies current identity and eligibility. */
    fun performFreshRecoveryClick(rootNode: Any?, bookingId: String? = null): Boolean = false
    fun verifyStateTransition(rootNode: Any?): Boolean
    fun performAcceptAndVerify(rootNode: Any?, bookingId: String? = null): RapidoAcceptResult {
        // A successful accessibility dispatch is not proof that Rapido accepted.
        return if (performAccept(rootNode, bookingId)) RapidoAcceptResult.PendingConfirmation
        else RapidoAcceptResult.Failed("Action failed")
    }
}

/** One compact summary per live action, emitted AFTER dispatch or a fail-closed stop. */
class RapidoLiveActionTrace(
    val bookingId: String?,
    val action: String
) {
    var foregroundSafe = false
    var currentWindowId: Int? = null
    var visibleCards = 0
    var matchingCards = 0
    var staleOriginalRefresh: Boolean? = null
    var freshReacquisitionUsed = false
    var ctaFound = false
    var ctaBounds = Rect()
    var cardBounds = Rect()
    var clickableTargetFound = false
    var actionClickResult = false
    var gestureAttempted = false
    var gestureResult = false
    var physicalDispatchSucceeded = false
    var stopReason = "NO_VERIFIED_ACTION"

    fun finish() {
        Log.i("RideBossLiveAction",
            "bookingId=$bookingId action=$action foregroundSafe=$foregroundSafe " +
            "windowId=$currentWindowId visibleCards=$visibleCards exactMatches=$matchingCards " +
            "oldCardRefresh=$staleOriginalRefresh freshReacquired=$freshReacquisitionUsed " +
            "ctaFound=$ctaFound ctaBounds=$ctaBounds cardBounds=$cardBounds " +
            "clickableTargetFound=$clickableTargetFound ACTION_CLICK=$actionClickResult " +
            "gestureAttempted=$gestureAttempted gestureResult=$gestureResult " +
            "physicalDispatchSucceeded=$physicalDispatchSucceeded reason=$stopReason")
    }
}

/**
 * Historical Samsung-compatible physical Accept dispatch:
 * immediately try the clickable parent, then the CTA itself only if that failed.
 * A successful ACTION_CLICK is not ride confirmation.
 */
internal fun dispatchDirectAcceptClick(
    primary: () -> Boolean,
    fallback: (() -> Boolean)?
): Boolean {
    val dispatched = try { primary() } catch (_: Exception) { false }
    if (dispatched || fallback == null) return dispatched
    return try { fallback() } catch (_: Exception) { false }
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

        // Strict post-accept markers only: generic trip/customer words occur on offers.
        private val POST_ACCEPT_CONFIRMATION_MARKERS = listOf(
            "go to pickup zone", "go to pickup", "arrived at pickup", "arrived",
            "message customer", "send message to customer", "customer details",
            "navigate to pickup", "reach pickup", "pickup otp", "start ride",
            "ongoing ride", "call customer", "order accepted", "trip details"
        )

        /** Pre-action safety: an already visible active trip is not proof
         * that a newly offered card belongs to it. Never dispatch amid this.
         */
        fun hasVisibleExistingTrip(root: AccessibilityNodeInfo): Boolean {
            val visible = mutableListOf<String>()
            extractVisibleConfirmationTexts(root, visible, maxDepth = 12)
            val text = visible.joinToString(" ").lowercase()
            return listOf(
                "go to pickup zone", "go to pickup", "arrived at pickup",
                "message customer", "send message to customer",
                "navigate to pickup", "reach pickup", "ongoing ride"
            ).any { text.contains(it) }
        }

        fun checkConfirmationObservation(rootNode: Any?): RapidoConfirmationObservation {
            val texts = mutableListOf<String>()
            when (rootNode) {
                is AccessibilityNodeInfo -> extractVisibleConfirmationTexts(rootNode, texts, maxDepth = 12)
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

            // 2. Strong positive confirmation evidence: Active ride / Captain navigation.
            // Rapido may move directly to its post-accept "Auto Order Details" screen
            // without exposing one of the older navigation markers. Treat this as
            // confirmed only when it is paired with order-detail structure so a
            // generic details label alone cannot create a false positive.
            val hasPostAcceptOrderDetails =
                combined.contains("auto order details") &&
                    (combined.contains("pickup and drop info") || combined.contains("order id"))
            // A hidden, disabled or non-actionable stale Accept must not veto
            // visible successful post-accept evidence.
            val acceptStillPresent = rootNode is AccessibilityNodeInfo &&
                DefaultRapidoActionExecutor().hasVisibleActionableAccept(rootNode)
            if (hasPostAcceptOrderDetails && !acceptStillPresent) {
                return RapidoConfirmationObservation(
                    RapidoObservationStatus.CONFIRMED,
                    "auto order details"
                )
            }

            val positive = POST_ACCEPT_CONFIRMATION_MARKERS.firstOrNull { combined.contains(it) }
                ?: if (combined.contains("do not cancel") &&
                    Regex("""\bconfirm\b""").containsMatchIn(combined)) {
                    "do not cancel + confirm"
                } else null
            if (positive != null && !acceptStillPresent) {
                return RapidoConfirmationObservation(RapidoObservationStatus.CONFIRMED, positive)
            }

            // 3. Transitional state: Thanks for accepting / Checking order status
            val transitional = TRANSITIONAL_KEYWORDS.firstOrNull { combined.contains(it) }
            if (transitional != null) {
                return RapidoConfirmationObservation(RapidoObservationStatus.TRANSITIONAL, transitional)
            }

            return RapidoConfirmationObservation(RapidoObservationStatus.NONE)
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

        private fun extractVisibleConfirmationTexts(
            node: AccessibilityNodeInfo?, output: MutableList<String>,
            maxDepth: Int, currentDepth: Int = 0
        ) {
            if (node == null || currentDepth > maxDepth) return
            if (node.isVisibleToUser) {
                val text = node.text?.toString()?.trim()
                if (!text.isNullOrEmpty()) output.add(text)
                val desc = node.contentDescription?.toString()?.trim()
                if (!desc.isNullOrEmpty() && desc != text) output.add(desc)
            }
            for (i in 0 until node.childCount) {
                val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
                extractVisibleConfirmationTexts(child, output, maxDepth, currentDepth + 1)
            }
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


    override fun performAcceptAndVerify(rootNode: Any?, bookingId: String?): RapidoAcceptResult =
        performAcceptAndVerifyInternal(rootNode, bookingId, null, null, null)

    /** The live path must rebind every physical action to the same eligible card.
     * A failed rebind is NOT permission to search/click another global Accept.
     */
    fun performAcceptAndVerifyScoped(
        bookingId: String?,
        trace: RapidoAcceptLatencyTrace? = null,
        freshCardSupplier: () -> AccessibilityNodeInfo?,
        liveAction: RapidoLiveActionTrace? = null
    ): RapidoAcceptResult = performAcceptAndVerifyInternal(null, bookingId, freshCardSupplier, trace, liveAction)

    private fun performAcceptAndVerifyInternal(
        rootNode: Any?, bookingId: String?,
        freshCardSupplier: (() -> AccessibilityNodeInfo?)?,
        trace: RapidoAcceptLatencyTrace?,
        liveAction: RapidoLiveActionTrace?
    ): RapidoAcceptResult {
        val node = if (freshCardSupplier != null) freshCardSupplier()
            else rootNode as? AccessibilityNodeInfo
        if (node == null) return RapidoAcceptResult.Failed("Exact eligible Rapido card unavailable")
        if (RideAccessibilityService.isRapidoLiveContextSafe() == false) {
            Log.w(DIAG_TAG, "[ACCEPT BLOCKED] Rapido Captain is not the foreground app")
            return RapidoAcceptResult.Failed("Rapido Captain is not foreground")
        }

        // Bundle eligibility is decided by RideRuleEngine from the saved Bundle Orders toggle.
        // The executor only performs an already-approved action.
        if (isRapidoBundleOrder(node)) {
            Log.i(DIAG_TAG, "[ACCEPT] Bundle Order reached approved action executor.")
        }

        fun scopedTarget(card: AccessibilityNodeInfo): AccessibilityNodeInfo? =
            if (freshCardSupplier != null) findVisibleAcceptInsideCard(card) else findAcceptNode(card)
        var targetNode = scopedTarget(node) ?: return RapidoAcceptResult.Failed("Accept missing inside eligible card")
        liveAction?.let {
            it.ctaFound = true
            node.getBoundsInScreen(it.cardBounds)
            targetNode.getBoundsInScreen(it.ctaBounds)
        }
        trace?.ctaFoundNs = android.os.SystemClock.elapsedRealtimeNanos()
        val targetFoundNs = SystemClock.elapsedRealtimeNanos()
        var clickableNode = findClickableTarget(targetNode, if (freshCardSupplier != null) node else null) ?: targetNode
        liveAction?.clickableTargetFound = isClickableOrHasClickAction(clickableNode)

        var initialDispatchAttempts = 0
        // Never issue more than two possible actions for one offer, even if
        // ACTION_CLICK returns false (which does not prove nothing happened).
        fun dispatchActionClick(actionNode: AccessibilityNodeInfo): Boolean {
            // Last-moment rebind: a reorder or changed card cannot redirect a click.
            val action = if (freshCardSupplier != null) {
                val latest = try { freshCardSupplier() } catch (_: Exception) { null } ?: return false
                val accept = findVisibleAcceptInsideCard(latest) ?: return false
                findClickableTarget(accept, latest) ?: return false
            } else actionNode
            if (initialDispatchAttempts >= 2 ||
                !action.isEnabled || !action.isVisibleToUser ||
                !isClickableOrHasClickAction(action)) return false
            initialDispatchAttempts++
            liveAction?.clickableTargetFound = true
            val dispatchStartedNs = SystemClock.elapsedRealtimeNanos()
            val dispatched = try {
                action.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } catch (_: Exception) { false }
            liveAction?.actionClickResult = dispatched
            // The actual ACTION_CLICK happens before formatting any diagnostics.
            trace?.let {
                it.dispatchedNs = dispatchStartedNs
                it.logAfterDispatch(dispatched)
            }
            if (initialDispatchAttempts == 1) {
                Log.i("RideBossAcceptTrace", "T3 targetFoundNs=" + targetFoundNs +
                    " stage=initial exactCard=" + (freshCardSupplier != null))
            }
            Log.i("RideBossAcceptTrace", "T4 clickDispatchedNs=" + dispatchStartedNs +
                " stage=initial attempt=" + initialDispatchAttempts)
            Log.i("RideBossAcceptTrace", "T5 clickResultNs=" + SystemClock.elapsedRealtimeNanos() +
                " stage=initial dispatched=" + dispatched)
            return dispatched
        }

        var clickDispatched = dispatchActionClick(clickableNode)

        // Never issue a second ACTION_CLICK after a false first result:
        // Android false does not guarantee the first click had no effect.
        // A single bounded in-card gesture fallback is handled below.

        // Some Rapido builds expose the visible Accept CTA but reject ACTION_CLICK. In that case,
        // tap only the center of the already-verified visible Accept node. The service itself
        // re-checks that Rapido Captain is still the foreground app before dispatching the gesture.
        if (!clickDispatched && initialDispatchAttempts < 2) {
            // A gesture must be recomputed inside the same freshly verified card.
            val gestureRoot = if (freshCardSupplier != null) try {
                freshCardSupplier()
            } catch (_: Exception) { null } else node
            val gestureTarget = gestureRoot?.let { exactCard ->
                scopedTarget(exactCard)?.let { label ->
                    findClickableTarget(
                        label, if (freshCardSupplier != null) exactCard else null
                    ) ?: label
                }
            }
            val bounds = Rect()
            try {
                gestureTarget?.getBoundsInScreen(bounds)
            } catch (_: Exception) {
                bounds.setEmpty()
            }

            val cardBounds = Rect()
            if (freshCardSupplier != null) {
                try { gestureRoot?.getBoundsInScreen(cardBounds) } catch (_: Exception) {
                    cardBounds.setEmpty()
                }
            }
            val insideVerifiedCard = freshCardSupplier == null ||
                (!cardBounds.isEmpty && cardBounds.contains(bounds))
            val safeBounds = insideVerifiedCard && !bounds.isEmpty &&
                    gestureTarget?.isEnabled == true &&
                    gestureTarget.isVisibleToUser

            if (safeBounds) {
                val tapX = bounds.exactCenterX()
                val tapY = bounds.exactCenterY()
                initialDispatchAttempts++
                liveAction?.let {
                    it.gestureAttempted = true
                    it.cardBounds.set(cardBounds)
                    it.ctaBounds.set(bounds)
                }
                val gestureStartNs = SystemClock.elapsedRealtimeNanos()
                clickDispatched = RideAccessibilityService.dispatchLastResortTap(tapX, tapY)
                liveAction?.gestureResult = clickDispatched
                trace?.let {
                    it.dispatchedNs = gestureStartNs
                    it.logAfterDispatch(clickDispatched)
                }
                Log.i(DIAG_TAG, "[ACCEPT GESTURE FALLBACK] Verified exact-card bounds=$bounds center=($tapX,$tapY) bookingId=$bookingId dispatched=$clickDispatched")
                Log.i("RideBossAcceptTrace", "T4 clickDispatchedNs=" + gestureStartNs + " stage=verified_gesture")
                Log.i("RideBossAcceptTrace", "T5 clickResultNs=" + SystemClock.elapsedRealtimeNanos() + " stage=verified_gesture dispatched=" + clickDispatched)
                Log.i(DIAG_TAG, "[ACCEPT GESTURE RESULT] success=$clickDispatched bookingId=$bookingId")
            } else {
                Log.w(
                    DIAG_TAG,
                    "[ACCEPT GESTURE BLOCKED] Accept bounds/node not safe for gesture bounds=$bounds bookingId=$bookingId"
                )
            }
        }

        liveAction?.let {
            it.physicalDispatchSucceeded = clickDispatched
            it.stopReason = if (clickDispatched) "DISPATCHED_PENDING_CONFIRMATION"
                else "NO_PHYSICAL_DISPATCH"
        }
        if (!clickDispatched) {
            return RapidoAcceptResult.Failed("Failed to dispatch click action or verified gesture tap")
        }

        // Fast non-blocking verification: Check if window already displays positive confirmation or hard negative
        val observation = checkConfirmationObservation(node)
        return when (observation.status) {
            RapidoObservationStatus.CONFIRMED -> {
                // The scoped card has been clicked, but a generic accepted screen
                // still needs ownership verification by the pending coordinator.
                if (freshCardSupplier != null) {
                    Log.i("RideBossAcceptTrace", "R0 immediateMarkerNeedsOwnership=" +
                        observation.matchedMarker)
                    if (initialDispatchAttempts >= 2) RapidoAcceptResult.PendingAfterFallback
                    else RapidoAcceptResult.PendingConfirmation
                } else {
                    RapidoAcceptResult.Confirmed
                }
            }
            RapidoObservationStatus.TAKEN_BY_ANOTHER -> {
                Log.i(DIAG_TAG, "[ACCEPT RESULT] Immediate order taken by another: ${observation.matchedMarker}")
                RapidoAcceptResult.TakenByAnother("Sorry, order is already accepted by another captain")
            }
            RapidoObservationStatus.TRANSITIONAL -> {
                Log.i(DIAG_TAG, "[ACCEPT RESULT] Immediate transitional state: ${observation.matchedMarker}. Entering PENDING_CONFIRMATION.")
                if (initialDispatchAttempts >= 2) RapidoAcceptResult.PendingAfterFallback
                else RapidoAcceptResult.PendingConfirmation
            }
            RapidoObservationStatus.NONE -> {
                Log.i(DIAG_TAG, "[ACCEPT RESULT] Click dispatched. Entering PENDING_CONFIRMATION.")
                if (initialDispatchAttempts >= 2) RapidoAcceptResult.PendingAfterFallback
                else RapidoAcceptResult.PendingConfirmation
            }
        }
    }

    override fun performFreshRecoveryClick(rootNode: Any?, bookingId: String?): Boolean {
        // Fresh same-offer hierarchy is supplied only after coordinator guard succeeds.
        val fresh = rootNode as? AccessibilityNodeInfo ?: return false
        if (RideAccessibilityService.isRapidoLiveContextSafe() != true ||
            fresh.packageName?.toString() != "com.rapido.rider") return false
        val accept = findAcceptNode(fresh) ?: return false
        val target = findClickableTarget(accept) ?: return false
        if (!accept.isEnabled || !accept.isVisibleToUser ||
            !target.isEnabled || !target.isVisibleToUser ||
            !isClickableOrHasClickAction(target)) return false
        Log.i("RideBossAcceptTrace", "R1 freshTargetNs=" + SystemClock.elapsedRealtimeNanos())
        if (checkConfirmationObservation(fresh).status != RapidoObservationStatus.NONE) return false
        // Exactly one ACTION_CLICK. No initial-path retry or gesture fallback.
        Log.i("RideBossAcceptTrace", "R2 clickDispatchedNs=" + SystemClock.elapsedRealtimeNanos())
        val dispatched = try {
            target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        } catch (_: Exception) { false }
        Log.i("RideBossAcceptTrace", "R2 clickResultNs=" + SystemClock.elapsedRealtimeNanos() + " dispatched=" + dispatched)
        return dispatched
    }

    override fun performAccept(rootNode: Any?, bookingId: String?): Boolean {
        // Restore the physically working f7d1fa6 path. The coordinator has
        // already approved this offer; do not reacquire an exact card here.
        val node = rootNode as? AccessibilityNodeInfo ?: return false
        if (node.packageName?.toString() != "com.rapido.rider") return false
        val targetNode = findAcceptNode(node) ?: return false
        if (!targetNode.isVisibleToUser || !targetNode.isEnabled) return false
        val clickableNode = findClickableTarget(targetNode) ?: targetNode
        val dispatched = dispatchDirectAcceptClick(
            primary = { clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK) },
            fallback = if (clickableNode != targetNode) {
                { targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
            } else null
        )
        Log.i("RideBossAcceptTrace",
            "[DIRECT_ACCEPT] bookingId=$bookingId physicalDispatchSucceeded=$dispatched")
        return dispatched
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

            val acceptNode = findAcceptNode(searchRoot)
            Log.i(REJECT_DIAG_TAG, "Verified Accept CTA found: ${acceptNode != null}")
            if (acceptNode == null) {
                Log.w(REJECT_DIAG_TAG, "Accept anchor not found in $attemptLabel hierarchy")
                return false
            }

            val acceptBounds = Rect()
            acceptNode.getBoundsInScreen(acceptBounds)
            Log.i(REJECT_DIAG_TAG, "Accept bounds: $acceptBounds")

            val cardContainer = findOrderCardForAccept(acceptNode, searchRoot)
            val rejectNode = findRejectNode(searchRoot)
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
            val freshRoot = try {
                activeNodeSupplier?.invoke()
                    ?: initialRoot.window?.root
                    ?: getHighestAncestor(initialRoot)
                    ?: if (refreshed) initialRoot else null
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

    /** Live reject action cannot use performReject(root/window), which may
     * discover a Reject button outside the eligible card.
     * Never gesture and never retry against a different card.
     */
    /** Strict visual-only minus fallback from the SAME matched offer card.
     * Do not infer a reject from arbitrary global close/cancel buttons.
     */
    private fun visibleMinusInsideCard(
        card: AccessibilityNodeInfo, accept: AccessibilityNodeInfo
    ): AccessibilityNodeInfo? {
        val acceptBounds = Rect()
        accept.getBoundsInScreen(acceptBounds)
        if (acceptBounds.isEmpty) return null
        val matches = mutableListOf<AccessibilityNodeInfo>()
        fun inspect(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 12 || !node.isVisibleToUser || !node.isEnabled) return
            val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            val explicitMinus = text in listOf("-", "−", "minus", "reject", "decline") ||
                desc in listOf("-", "−", "minus", "reject", "decline") ||
                id.contains("btn_reject") || id.contains("btn_minus") ||
                id.contains("decline_button")
            if (explicitMinus && node != accept && !isContainerOrOversizedTarget(node, card)) {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                val aligned = !bounds.isEmpty &&
                    bounds.centerX() < acceptBounds.centerX() &&
                    bounds.left < acceptBounds.left &&
                    bounds.top < acceptBounds.bottom &&
                    bounds.bottom > acceptBounds.top
                if (aligned) matches.add(node)
            }
            for (i in 0 until node.childCount) {
                val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
                inspect(child, depth + 1)
            }
        }
        inspect(card, 0)
        return matches.singleOrNull()
    }

    fun performRejectInsideExactCard(
        card: AccessibilityNodeInfo, bookingId: String?,
        liveAction: RapidoLiveActionTrace? = null
    ): Boolean {
        if (RideAccessibilityService.isRapidoLiveContextSafe() != true ||
            !card.isVisibleToUser || !card.isEnabled ||
            card.packageName?.toString() != "com.rapido.rider") return false
        val accept = findVisibleAcceptInsideCard(card) ?: return false
        // No screen/global Reject search; both strategies remain confined to
        // the uniquely verified offer card.
        // Broad "Cancel"/"Close" labels may exist inside a card for
        // unrelated UI. Require explicit rejection semantics or a minus icon
        // geometrically verified beside THIS card's Accept CTA.
        fun explicitlyRejects(node: AccessibilityNodeInfo): Boolean {
            val labels = listOf(
                node.text?.toString().orEmpty(),
                node.contentDescription?.toString().orEmpty(),
                node.viewIdResourceName.orEmpty()
            ).joinToString(" ").lowercase()
            return listOf("reject", "decline", "skip", "pass", "minus").any {
                labels.contains(it)
            } || node.text?.toString()?.trim() in listOf("-", "−") ||
                node.contentDescription?.toString()?.trim() in listOf("-", "−")
        }
        val reject = searchRejectInHierarchy(card)?.takeIf(::explicitlyRejects)
            ?: findMinusButtonSibling(accept, card)
            ?: visibleMinusInsideCard(card, accept)
            ?: return false
        if (reject == accept || isContainerOrOversizedTarget(reject, card) ||
            !reject.isVisibleToUser || !reject.isEnabled) return false

        val cardBounds = Rect()
        val rejectBounds = Rect()
        card.getBoundsInScreen(cardBounds)
        reject.getBoundsInScreen(rejectBounds)
        val actionable = resolveActionableRejectTarget(reject, card)
        val actionBounds = Rect()
        actionable?.getBoundsInScreen(actionBounds)
        val inside = actionable != null && isDescendantOf(actionable, card)
        val safeAction = inside && !cardBounds.isEmpty && !actionBounds.isEmpty &&
            cardBounds.contains(actionBounds) &&
            actionable!!.isVisibleToUser && actionable.isEnabled &&
            isClickableOrHasClickAction(actionable) &&
            !isContainerOrOversizedTarget(actionable, card)
        liveAction?.let {
            it.ctaFound = true
            it.cardBounds.set(cardBounds)
            it.ctaBounds.set(rejectBounds)
            it.clickableTargetFound = safeAction
        }
        val clicked = if (safeAction) {
            try { actionable!!.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
            catch (_: Exception) { false }
        } else false
        liveAction?.actionClickResult = clicked
        if (clicked) {
            liveAction?.let {
                it.physicalDispatchSucceeded = true
                it.stopReason = "DISPATCHED_REJECT_CLICK"
            }
            return true
        }

        // A visual minus/reject may not expose ACTION_CLICK on Samsung.
        // Exactly ONE fallback, bounded to the verified control and card.
        val safeGesture = !cardBounds.isEmpty && !rejectBounds.isEmpty &&
            cardBounds.contains(rejectBounds) &&
            rejectBounds.width() >= 12 && rejectBounds.height() >= 12 &&
            reject.isVisibleToUser && reject.isEnabled &&
            !isContainerOrOversizedTarget(reject, card) &&
            RideAccessibilityService.isRapidoLiveContextSafe() == true
        if (!safeGesture) return false
        liveAction?.gestureAttempted = true
        val gesture = RideAccessibilityService.dispatchLastResortTap(
            rejectBounds.exactCenterX(), rejectBounds.exactCenterY())
        liveAction?.let {
            it.gestureResult = gesture
            it.physicalDispatchSucceeded = gesture
            it.stopReason = if (gesture) "DISPATCHED_REJECT_GESTURE" else "GESTURE_FAILED"
        }
        return gesture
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

    private fun searchAcceptInNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        // A. Check direct view ID matches
        for (id in ACCEPT_VIEW_IDS) {
            val list = try { root.findAccessibilityNodeInfosByViewId(id) } catch (_: Exception) { null }
            if (list != null) {
                for (candidate in list) {
                    if (isValidAcceptNode(candidate)) {
                        return candidate
                    }
                }
            }
        }

        // B. Native fast text search for "Accept"
        val textMatches = try { root.findAccessibilityNodeInfosByText("Accept") } catch (_: Exception) { null }
        if (textMatches != null) {
            for (candidate in textMatches) {
                if (isValidAcceptNode(candidate)) {
                    return candidate
                }
            }
        }

        // C. Traversal by text, contentDescription, and viewId in hierarchy
        return searchAcceptInHierarchy(root)
    }

    private fun getHighestAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current = node
        while (true) {
            val parent = try { current.parent } catch (_: Exception) { null } ?: break
            current = parent
        }
        return if (current != node) current else null
    }

    private fun searchAcceptInHierarchy(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (isValidAcceptNode(node)) {
            return node
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = searchAcceptInHierarchy(child)
            if (found != null) return found
        }
        return null
    }

    // Confirmation-only: inspect all candidates, not just the first hidden
    // Accept node returned by the initial-action target finder.
    private fun hasVisibleActionableAccept(root: AccessibilityNodeInfo): Boolean {
        fun actionable(node: AccessibilityNodeInfo): Boolean {
            if (!node.isVisibleToUser || !node.isEnabled || !isValidAcceptNode(node)) return false
            var current: AccessibilityNodeInfo? = node
            var depth = 0
            while (current != null && depth <= 2) {
                if (!current.isVisibleToUser || !current.isEnabled) return false
                if (isClickableOrHasClickAction(current)) return true
                current = try { current.parent } catch (_: Exception) { null }
                depth++
            }
            return false
        }
        fun scan(node: AccessibilityNodeInfo, depth: Int): Boolean {
            if (depth > 12) return false
            if (actionable(node)) return true
            for (i in 0 until node.childCount) {
                val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
                if (scan(child, depth + 1)) return true
            }
            return false
        }
        return scan(root, 0)
    }

    /**
     * Live PHYSICAL dispatch only. Eligibility has already been decided by the
     * coordinator; use the supplied event hierarchy rather than acquiring a
     * second snapshot and requiring a stale card to survive it.
     *
     * The historical direct click sequence is parent ACTION_CLICK, then the
     * semantic CTA itself if the parent click returned false. No timed retries.
     * Dispatch success is NOT acceptance confirmation.
     */
    fun performApprovedLiveAccept(
        suppliedRoot: AccessibilityNodeInfo, bookingId: String?,
        trace: RapidoAcceptLatencyTrace? = null,
        liveAction: RapidoLiveActionTrace? = null
    ): RapidoAcceptResult {
        val diagnostic = liveAction
        diagnostic?.currentWindowId = suppliedRoot.windowId
        diagnostic?.foregroundSafe = RideAccessibilityService.isRapidoLiveContextSafe() == true
        if (diagnostic?.foregroundSafe == false ||
            suppliedRoot.packageName?.toString() != "com.rapido.rider") {
            diagnostic?.stopReason = "RAPIDO_NOT_FOREGROUND"
            return RapidoAcceptResult.Failed("Rapido not foreground")
        }
        val cta = findAcceptNode(suppliedRoot)?.takeIf {
            it.isVisibleToUser && it.isEnabled && isValidAcceptNode(it)
        } ?: run {
            diagnostic?.stopReason = "VISIBLE_ACCEPT_NOT_FOUND"
            return RapidoAcceptResult.Failed("Visible Accept control missing")
        }
        val rootBounds = Rect()
        val ctaBounds = Rect()
        suppliedRoot.getBoundsInScreen(rootBounds)
        cta.getBoundsInScreen(ctaBounds)
        diagnostic?.let {
            it.ctaFound = true
            it.ctaBounds.set(ctaBounds)
            it.cardBounds.set(rootBounds)
        }
        val parent = findClickableTarget(cta)?.takeIf {
            it.isVisibleToUser && it.isEnabled && isClickableOrHasClickAction(it) &&
                !isContainerOrOversizedTarget(it, suppliedRoot)
        }
        diagnostic?.clickableTargetFound = parent != null
        val target = parent ?: cta
        var dispatched = false
        if (RideAccessibilityService.isRapidoLiveContextSafe() == true) {
            val startNs = SystemClock.elapsedRealtimeNanos()
            // No click on an unrelated, oversized or non-CTA screen container.
            if (target.isVisibleToUser && target.isEnabled &&
                (target == cta || !isContainerOrOversizedTarget(target, suppliedRoot))) {
                dispatched = try {
                    target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                } catch (_: Exception) { false }
            }
            trace?.let {
                it.dispatchedNs = startNs
                it.logAfterDispatch(dispatched)
            }
            diagnostic?.actionClickResult = dispatched
        }
        var fallbackUsed = false
        if (!dispatched && parent != null && parent != cta &&
            RideAccessibilityService.isRapidoLiveContextSafe() == true &&
            cta.isVisibleToUser && cta.isEnabled) {
            // The known-working direct CTA fallback is immediate, not timed.
            fallbackUsed = true
            dispatched = try {
                cta.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } catch (_: Exception) { false }
            diagnostic?.actionClickResult = dispatched
        }
        if (!dispatched && RideAccessibilityService.isRapidoLiveContextSafe() == true) {
            // Optional single physical gesture on the Accept CTA itself only.
            val safeBounds = !ctaBounds.isEmpty &&
                (rootBounds.isEmpty || rootBounds.contains(ctaBounds)) &&
                ctaBounds.width() <= 500 && ctaBounds.height() <= 400 &&
                cta.isVisibleToUser && cta.isEnabled
            if (safeBounds) {
                fallbackUsed = true
                diagnostic?.gestureAttempted = true
                dispatched = RideAccessibilityService.dispatchLastResortTap(
                    ctaBounds.exactCenterX(), ctaBounds.exactCenterY())
                diagnostic?.gestureResult = dispatched
            }
        }
        diagnostic?.let {
            it.physicalDispatchSucceeded = dispatched
            it.stopReason = if (dispatched) "DISPATCHED_OBSERVATION_ONLY"
                else "NO_PHYSICAL_ACCEPT_DISPATCH"
        }
        return if (!dispatched) RapidoAcceptResult.Failed("Accept physical dispatch failed")
        else if (fallbackUsed) RapidoAcceptResult.PendingAfterFallback
        else RapidoAcceptResult.PendingConfirmation
    }

    /** Restore historical Accept-anchored minus discovery for approved rejects.
     * Reject/Cancel/Close semantics are checked before touching any target.
     */
    fun performApprovedLiveReject(
        suppliedRoot: AccessibilityNodeInfo, bookingId: String?,
        liveAction: RapidoLiveActionTrace? = null
    ): Boolean {
        liveAction?.currentWindowId = suppliedRoot.windowId
        liveAction?.foregroundSafe = RideAccessibilityService.isRapidoLiveContextSafe() == true
        if (liveAction?.foregroundSafe == false ||
            suppliedRoot.packageName?.toString() != "com.rapido.rider") {
            liveAction?.stopReason = "RAPIDO_NOT_FOREGROUND"
            return false
        }
        val accept = findAcceptNode(suppliedRoot) ?: run {
            liveAction?.stopReason = "ACCEPT_ANCHOR_MISSING"
            return false
        }
        val card = findOrderCardForAccept(accept, suppliedRoot)
        val reject = findRejectNode(suppliedRoot)
            ?: findMinusButtonSibling(accept, card)
            ?: findMinusButtonSibling(accept, null)
            ?: run {
                liveAction?.stopReason = "REJECT_MINUS_MISSING"
                return false
            }
        val label = listOf(reject.text?.toString().orEmpty(),
            reject.contentDescription?.toString().orEmpty(),
            reject.viewIdResourceName.orEmpty()).joinToString(" ").lowercase()
        if (!reject.isVisibleToUser || !reject.isEnabled ||
            label.contains("accept") || label.contains("cancel") ||
            label.contains("close") || label.contains("dismiss")) {
            liveAction?.stopReason = "REJECT_TARGET_UNSAFE"
            return false
        }
        val bounds = Rect()
        val acceptBounds = Rect()
        val rootBounds = Rect()
        reject.getBoundsInScreen(bounds)
        accept.getBoundsInScreen(acceptBounds)
        suppliedRoot.getBoundsInScreen(rootBounds)
        // Historical layout: [minus] [Accept]; reject must be left/aligned.
        val inActionRow = !bounds.isEmpty && !acceptBounds.isEmpty &&
            bounds.centerX() < acceptBounds.centerX() &&
            bounds.top < acceptBounds.bottom && bounds.bottom > acceptBounds.top &&
            (rootBounds.isEmpty || rootBounds.contains(bounds)) &&
            bounds.width() <= 500 && bounds.height() <= 400
        if (!inActionRow || reject == accept) {
            liveAction?.stopReason = "REJECT_NOT_ADJACENT"
            return false
        }
        liveAction?.let {
            it.ctaFound = true
            it.ctaBounds.set(bounds)
            it.cardBounds.set(rootBounds)
        }
        val parent = findClickableTarget(reject)?.takeIf {
            it.isVisibleToUser && it.isEnabled && isClickableOrHasClickAction(it) &&
                !isContainerOrOversizedTarget(it, suppliedRoot)
        }
        liveAction?.clickableTargetFound = parent != null
        val target = parent ?: reject
        var dispatched = if (RideAccessibilityService.isRapidoLiveContextSafe() == true)
            try { target.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
            catch (_: Exception) { false }
            else false
        liveAction?.actionClickResult = dispatched
        if (!dispatched && parent != null && parent != reject &&
            RideAccessibilityService.isRapidoLiveContextSafe() == true) {
            dispatched = try { reject.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
                catch (_: Exception) { false }
            liveAction?.actionClickResult = dispatched
        }
        if (!dispatched && RideAccessibilityService.isRapidoLiveContextSafe() == true) {
            liveAction?.gestureAttempted = true
            dispatched = RideAccessibilityService.dispatchLastResortTap(
                bounds.exactCenterX(), bounds.exactCenterY())
            liveAction?.gestureResult = dispatched
        }
        liveAction?.let {
            it.physicalDispatchSucceeded = dispatched
            it.stopReason = if (dispatched) "DISPATCHED_REJECT"
                else "NO_PHYSICAL_REJECT_DISPATCH"
        }
        return dispatched
    }

    /** Exact-card parsing may never fall back to a window-wide Accept search. */
    fun findVisibleAcceptInsideCard(card: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        findScopedVisibleAccept(card)?.takeIf { it != card }

    /** One subtree traversal, excluding stale/hidden Accept nodes. */
    private fun findScopedVisibleAccept(card: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        fun visit(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
            if (depth > 12 || !node.isVisibleToUser || !node.isEnabled) return null
            if (isValidAcceptNode(node)) return node
            for (i in 0 until node.childCount) {
                val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
                visit(child, depth + 1)?.let { return it }
            }
            return null
        }
        return visit(card, 0)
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
        // Reject targeting is allowed only when the exact visible Accept CTA can anchor
        // the same local order card/action row.
        val acceptNode = findAcceptNode(root) ?: return null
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
        if (node != stopAtAncestor && isClickableOrHasClickAction(node)) {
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
        // Never substitute the whole verified offer card as a clickable CTA.
        // A visible but non-clickable text label can still be handled by
        // the verified in-card gesture fallback after ACTION_CLICK genuinely fails.
        return if (node == stopAtAncestor) null else node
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

class RapidoAdapter(
    override val isAppInstalled: Boolean = true,
    private val actionExecutor: RapidoActionExecutor = DefaultRapidoActionExecutor()
) : BasePlatformAdapter() {
    override val platform: RidePlatform = RidePlatform.RAPIDO
    override val packageName: String = "com.rapido.rider"

    // Reuse patterns across the accessibility hot path.
    private val exactCardAcceptWord = Regex("""\baccept\b""", RegexOption.IGNORE_CASE)
    private val exactStopBadge = Regex("""(?i)^\s*[1-9]\d*\s*[-–]?\s*stops?\s*$""")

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

    /** Exactly one fresh-node recovery; final success still needs state confirmation. */
    fun performFreshRecoveryClick(rootNode: Any?, bookingId: String?): Boolean {
        return actionExecutor.performFreshRecoveryClick(rootNode, bookingId)
    }

    fun checkConfirmation(rootNode: Any?): RapidoConfirmationObservation {
        return DefaultRapidoActionExecutor.checkConfirmationObservation(rootNode)
    }

    override fun performRejectWithNode(rootNode: Any?, bookingId: String?): Boolean {
        return actionExecutor.performReject(rootNode, bookingId)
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
            // A separate "Customer added ₹XX extra" banner is NOT header extra.
            // Only a verified fare split (e.g. ₹103 + ₹37) produces this value.
            extraAmountInRupees = fareDetails.tipFare,
            isBundleOrder = isBundle
        )
    }


    data class VisibleOfferCard(val offer: RideRuleInput, val node: AccessibilityNodeInfo)

    /** Read each visible offer's own CTA and ancestor card; never use a
     * global first Accept for a different card. Ambiguous cards are omitted.
     */
    fun parseVisibleOfferCards(
        root: AccessibilityNodeInfo,
        onFirstValidCardFound: ((Long) -> Unit)? = null
    ): List<VisibleOfferCard> {
        if (root.packageName?.toString() != packageName) return emptyList()
        val candidates = mutableListOf<AccessibilityNodeInfo>()
        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 20) return
            if (node.isVisibleToUser && node.isEnabled) {
                val text = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                val id = node.viewIdResourceName?.lowercase().orEmpty()
                if (!text.contains("accepted", true) && !desc.contains("accepted", true) &&
                    !text.contains("reject", true) && !desc.contains("reject", true) &&
                    (exactCardAcceptWord.containsMatchIn(text) ||
                        exactCardAcceptWord.containsMatchIn(desc) ||
                        (id.contains("accept") && !id.contains("accepted")))) {
                    var action: AccessibilityNodeInfo? = node
                    repeat(2) {
                        if (action != null && !action!!.isClickable) {
                            action = try { action!!.parent } catch (_: Exception) { null }
                        }
                    }
                    if (action?.isVisibleToUser == true && action?.isEnabled == true &&
                        action?.isClickable == true &&
                        candidates.none { it == action }) candidates.add(action!!)
                }
            }
            for (i in 0 until node.childCount) {
                val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
                walk(child, depth + 1)
            }
        }
        walk(root, 0)
        val found = mutableListOf<VisibleOfferCard>()
        for (accept in candidates) {
            val card = findOrderCardContainer(accept, root) ?: continue
            // A common ancestor containing multiple Accept buttons is not a card.
            fun contains(ancestor: AccessibilityNodeInfo, child: AccessibilityNodeInfo): Boolean {
                var current: AccessibilityNodeInfo? = child
                var hops = 0
                while (current != null && hops++ < 20) {
                    if (current == ancestor) return true
                    current = try { current.parent } catch (_: Exception) { null }
                }
                return false
            }
            if (candidates.count { contains(card, it) } != 1) continue
            if (found.any { it.node == card }) continue
            val parseStartedNs = android.os.SystemClock.elapsedRealtimeNanos()
            val offer = parseExactOfferCard(card) ?: continue
            onFirstValidCardFound?.invoke(parseStartedNs)
            // Honor existing standalone Stop classification on the same card.
            val labels = mutableListOf<String>()
            extractContainerTexts(card, labels)
            val stop = labels.any {
                exactStopBadge.matches(it.trim())
            }
            found.add(VisibleOfferCard(offer.copy(isMultiStopOrder = stop), card))
        }
        return found
    }

    /** Only an individually verified current Rapido card may be auto-rejected.
     * No window-wide Reject search, no unrelated card fallback.
     */
    /** Always re-read the CURRENT root and choose ONE matching card from it.
     * The old event card handle is never an attachment/identity prerequisite.
     */
    private fun reacquireCurrentExactCard(
        offer: RideRuleInput, windowId: Int, trace: RapidoLiveActionTrace
    ): AccessibilityNodeInfo? {
        trace.foregroundSafe = RideAccessibilityService.isRapidoLiveContextSafe() == true
        if (!trace.foregroundSafe || offer.bookingId?.startsWith("RL_") != true) {
            trace.stopReason = "FOREGROUND_OR_GENERATION_UNVERIFIED"
            return null
        }
        val currentRoot = RideAccessibilityService.getActivePlatformRootNode(packageName)
        trace.currentWindowId = currentRoot?.windowId
        // A Samsung accessibility refresh can replace the window ID along
        // with its nodes. The CURRENT foreground Rapido root and unique full
        // offer identity are authoritative, not the old window object/ID.
        if (currentRoot == null ||
            currentRoot.packageName?.toString() != packageName ||
            DefaultRapidoActionExecutor.hasVisibleExistingTrip(currentRoot)) {
            trace.stopReason = "CURRENT_RAPIDO_WINDOW_UNVERIFIED"
            return null
        }
        val cards = parseVisibleOfferCards(currentRoot)
        trace.visibleCards = cards.size
        trace.matchingCards = cards.count { RapidoExactCardMatch.same(offer, it.offer) }
        val exact = RapidoExactCardMatch.selectUnique(offer, cards) { it.offer }
        if (exact == null) {
            trace.stopReason = "EXACT_CARD_NOT_UNIQUE"
            return null
        }
        trace.freshReacquisitionUsed = true
        trace.stopReason = if (currentRoot.windowId == windowId) "CURRENT_CARD_MATCHED"
            else "CURRENT_CARD_MATCHED_NEW_WINDOW"
        return exact.node
    }

    fun performRejectForExactCard(
        offer: RideRuleInput, windowId: Int,
        initiallyVerifiedCard: AccessibilityNodeInfo?,
        suppliedRoot: AccessibilityNodeInfo? = null
    ): Boolean {
        val trace = RapidoLiveActionTrace(offer.bookingId, "REJECT")
        try {
            // No legacy node refresh before dispatch; use supplied event hierarchy.
            val executor = actionExecutor as? DefaultRapidoActionExecutor
            if (executor == null) {
                trace.stopReason = "NO_REJECT_EXECUTOR"
                return false
            }
            val supplied = suppliedRoot ?: initiallyVerifiedCard ?: return false
            return executor.performApprovedLiveReject(supplied, offer.bookingId, trace)
        } finally {
            trace.finish()
        }
    }

    fun performAcceptForExactCard(
        offer: RideRuleInput, windowId: Int,
        initiallyVerifiedCard: AccessibilityNodeInfo?,
        trace: RapidoAcceptLatencyTrace? = null,
        suppliedRoot: AccessibilityNodeInfo? = null
    ): RapidoAcceptResult {
        val liveAction = RapidoLiveActionTrace(offer.bookingId, "ACCEPT")
        try {
            // No legacy node refresh before dispatch; use supplied event hierarchy.
            val executor = actionExecutor as? DefaultRapidoActionExecutor
                ?: return RapidoAcceptResult.Failed("Verified live Accept executor unavailable")
            val supplied = suppliedRoot ?: initiallyVerifiedCard
                ?: return RapidoAcceptResult.Failed("Supplied Rapido event root unavailable")
            return executor.performApprovedLiveAccept(supplied, offer.bookingId, trace, liveAction)
        } finally {
            liveAction.finish()
        }
    }

    /** Live Rapido only: parsed details and Accept MUST belong to this visible
     * card. No ancestor/window search and no sibling/parent data fallback.
     */
    private fun parseExactOfferCard(card: AccessibilityNodeInfo): RideRuleInput? {
        if (!card.isVisibleToUser || !card.isEnabled ||
            card.packageName?.toString() != packageName) return null
        val acceptNode = (actionExecutor as? DefaultRapidoActionExecutor)
            ?.findVisibleAcceptInsideCard(card) ?: return null
        return parseOfferFromVerifiedRoot(card, acceptNode, strictlyScoped = true)
    }

    // Legacy non-live callers retain existing detection behavior. This method
    // is never used to acquire a target for physical live Rapido acceptance.
    override fun parseNodeHierarchy(rootNode: Any?): RideRuleInput? {
        val node = rootNode as? AccessibilityNodeInfo ?: return null
        val acceptNode = (actionExecutor as? DefaultRapidoActionExecutor)?.findAcceptNode(node)
            ?: searchAcceptNode(node)
            ?: return null
        return parseOfferFromVerifiedRoot(node, acceptNode, strictlyScoped = false)
    }

    private fun parseOfferFromVerifiedRoot(
        node: AccessibilityNodeInfo,
        acceptNode: AccessibilityNodeInfo,
        strictlyScoped: Boolean
    ): RideRuleInput? {
        // Scoped callers already hold the verified card root. Never climb to
        // a different card through findOrderCardContainer or missing-distance
        // sibling discovery.
        val orderCardContainer = if (strictlyScoped) node
            else findOrderCardContainer(acceptNode, node) ?: return null

        // Extract node texts ONLY from the verified order card container
        val cardTexts = mutableListOf<String>()
        extractContainerTexts(orderCardContainer, cardTexts)
        if (cardTexts.isEmpty()) return null

        // 4. Validate and parse offer strictly from the card texts
        val initialOffer = parseNodeTexts(cardTexts) ?: return null
        val isBundle = initialOffer.isBundleOrder ||
                DefaultRapidoActionExecutor.isRapidoBundleOrder(orderCardContainer, cardTexts) ||
                DefaultRapidoActionExecutor.isRapidoBundleOrder(node, emptyList())
        val offerWithBundle = if (isBundle) initialOffer.copy(isBundleOrder = true) else initialOffer

        // 5. If drop distance is missing for Next Order, inspect small bounded parent/sibling context
        if (!strictlyScoped &&
            offerWithBundle.dropDistanceKm == null &&
            offerWithBundle.pickupDistanceKm != null
        ) {
            val secondDist = findBoundedSecondDistance(orderCardContainer, node, offerWithBundle.pickupDistanceKm, offerWithBundle.fareInRupees)
            if (secondDist != null) {
                val pDistInt = (offerWithBundle.pickupDistanceKm * 10).toInt()
                val dDistInt = (secondDist * 10).toInt()
                val updatedBookingId = "RP_${(offerWithBundle.fareInRupees.toInt() * 31 + pDistInt * 17 + dDistInt) and 0x7FFFFFFF}"
                return offerWithBundle.copy(
                    dropDistanceKm = secondDist,
                    bookingId = updatedBookingId,
                    isBundleOrder = isBundle
                )
            }
        }

        return offerWithBundle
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

        // 4. Fallback to single fare from individual nodes
        for (i in cleanTexts.indices) {
            val node = cleanTexts[i]
            if (isUnrelatedFareContext(node)) continue
            val prev = if (i > 0) cleanTexts[i - 1] else ""
            val next = if (i + 1 < cleanTexts.size) cleanTexts[i + 1] else ""
            if (isUnrelatedFareContext(prev) || isUnrelatedFareContext(next)) continue

            val f = extractSingleFare(node)
            if (f != null) return RapidoFareDetails(totalFare = f, baseFare = f, tipFare = null)
        }

        // 5. Fallback to single fare from combined string
        val single = extractSingleFare(combined)
        return if (single != null) RapidoFareDetails(totalFare = single, baseFare = single, tipFare = null) else null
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

