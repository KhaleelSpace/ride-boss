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

interface RapidoActionExecutor {
    fun performAccept(rootNode: Any?, bookingId: String? = null): Boolean
    fun performReject(rootNode: Any?, bookingId: String? = null): Boolean
    fun verifyStateTransition(rootNode: Any?): Boolean
}

class DefaultRapidoActionExecutor : RapidoActionExecutor {

    companion object {
        // Stable view IDs for Rapido Accept
        private const val DIAG_TAG = "RideBossRejectDiag"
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

        // Accepted / active trip state markers for post-click verification
        private val ACCEPTED_STATE_KEYWORDS = listOf(
            "navigate", "arrived at pickup", "pickup otp", "start ride",
            "order accepted", "trip details", "cancel ride", "call customer",
            "reach pickup", "ongoing ride"
        )
    }

    override fun performAccept(rootNode: Any?, bookingId: String?): Boolean {
        val node = rootNode as? AccessibilityNodeInfo ?: return false
        val targetNode = findAcceptNode(node) ?: return false
        val clickableNode = findClickableTarget(targetNode) ?: targetNode

        var clickDispatched = try {
            clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        } catch (e: Exception) {
            false
        }

        if (!clickDispatched && clickableNode != targetNode) {
            clickDispatched = try {
                targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } catch (e: Exception) {
                false
            }
        }

        if (!clickDispatched) return false

        // Post-click verification
        return verifyStateTransition(rootNode)
    }

    override fun performReject(rootNode: Any?, bookingId: String?): Boolean {
        // Automatic gesture reject is removed. Orders failing filters are handled via BAD RIDE detection / alert.
        Log.i(DIAG_TAG, "[REJECT] Gesture-based auto-reject removed. BookingId=$bookingId marked as IGNORED.")
        return false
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
        val node = rootNode as? AccessibilityNodeInfo ?: return true
        val maxWaitMs = 1500L
        val pollIntervalMs = 150L
        val startTime = System.currentTimeMillis()

        while (System.currentTimeMillis() - startTime <= maxWaitMs) {
            try {
                Thread.sleep(pollIntervalMs)
            } catch (_: InterruptedException) {
                break
            }

            try {
                val refreshed = node.refresh()
                if (refreshed) {
                    val texts = mutableListOf<String>()
                    extractNodeTexts(node, texts)
                    val combined = texts.joinToString(" ").lowercase()
                    if (ACCEPTED_STATE_KEYWORDS.any { combined.contains(it) }) {
                        return true
                    }
                    val acceptStillPresent = findAcceptNode(node) != null
                    if (!acceptStillPresent) {
                        return true
                    }
                } else {
                    // Node is no longer attached/refreshed in the active window hierarchy -> screen transitioned away!
                    return true
                }
            } catch (_: Exception) {
                return true
            }
        }

        return try {
            node.refresh()
            findAcceptNode(node) == null
        } catch (_: Exception) {
            true
        }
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
        // 1. Locate the verified Accept node on this card/hierarchy first as our anchor
        val acceptNode = findAcceptNode(root)

        // 2. If Accept node is found, restrict Reject search strictly to the SAME order card / action row
        if (acceptNode != null) {
            val cardContainer = findOrderCardForAccept(acceptNode, root)
            // A. Prefer semantic matches (viewId, text, minus, etc.) within this card container
            if (cardContainer != null) {
                val semanticMatch = searchRejectInHierarchy(cardContainer)
                if (semanticMatch != null && semanticMatch != acceptNode && !isDescendantOf(semanticMatch, acceptNode) && !isContainerOrOversizedTarget(semanticMatch, cardContainer)) {
                    return semanticMatch
                }
            }

            // B. Verified Action-Row Relative-Bounds Fallback:
            // Find circular minus button sibling horizontally aligned to the left of the verified Accept CTA
            val structuralSibling = findMinusButtonSibling(acceptNode, cardContainer)
            if (structuralSibling != null && !isContainerOrOversizedTarget(structuralSibling, cardContainer)) {
                return structuralSibling
            }
        }

        // 3. Fallback: Search direct root if Accept anchor didn't yield a reject node
        val directFound = searchRejectInNode(root)
        if (directFound != null && (acceptNode == null || (directFound != acceptNode && !isDescendantOf(directFound, acceptNode)))) {
            val cardContainer = if (acceptNode != null) findOrderCardForAccept(acceptNode, root) else null
            if (!isContainerOrOversizedTarget(directFound, cardContainer)) {
                return directFound
            }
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

            Log.i(DIAG_TAG, "[REJECT CANDIDATE] className=${node.className}, text='${node.text}', contentDescription='${node.contentDescription}', viewId=${node.viewIdResourceName}, clickable=$isClickable, enabled=${node.isEnabled}, visibleToUser=${node.isVisibleToUser}, bounds=$nodeBounds, isLeftOfAccept=$isLeftOfAccept, verticalOverlapResult=(overlap=$verticalOverlap, centersClose=$centersClose, aligned=$isAligned), selectedAsRejectCandidate=$isSelected")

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
                    Log.i(DIAG_TAG, "[REJECT CANDIDATE SELECTED] Found direct clickable sibling in action-row at depth=$depth: class=${child.className}")
                    return child
                }
                val clickableDescendant = findClickableChild(child, maxDepth = 2)
                if (clickableDescendant != null && isCandidateMinusControl(clickableDescendant) && !isContainerOrOversizedTarget(clickableDescendant, cardContainer)) {
                    Log.i(DIAG_TAG, "[REJECT CANDIDATE SELECTED] Found clickable descendant in action-row sibling at depth=$depth: class=${clickableDescendant.className}")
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
                Log.i(DIAG_TAG, "[REJECT CANDIDATE SELECTED] Found left clickable in cardContainer: class=${candidate.className}")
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

            Log.i(DIAG_TAG, "[REJECT CONTAINER CANDIDATE] className=${child.className}, text='${child.text}', contentDescription='${child.contentDescription}', viewId=${child.viewIdResourceName}, clickable=$isClickable, enabled=${child.isEnabled}, visibleToUser=${child.isVisibleToUser}, bounds=$bounds, isLeftOfAccept=$isLeftOfAccept, verticalOverlapResult=(overlap=$verticalOverlap, centersClose=$centersClose, aligned=$isAligned), selectedAsRejectCandidate=$isLeftAndAligned")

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

    override fun isMatchingPackage(pkg: String): Boolean {
        if (pkg.contains("com.example", ignoreCase = true) || pkg.contains("com.aistudio", ignoreCase = true)) return false
        return pkg.contains("rapido", ignoreCase = true)
    }

    override fun performAcceptWithNode(rootNode: Any?, bookingId: String?): Boolean {
        return actionExecutor.performAccept(rootNode, bookingId)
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

        return RideRuleInput(
            platform = platform,
            fareInRupees = fare,
            pickupDistanceKm = pickupDist,
            pickupArea = pickupArea,
            dropDistanceKm = dropDist,
            dropArea = dropArea,
            bookingId = bookingId,
            baseFareInRupees = fareDetails.baseFare,
            tipFareInRupees = fareDetails.tipFare
        )
    }

    override fun parseNodeHierarchy(rootNode: Any?): RideRuleInput? {
        val node = rootNode as? AccessibilityNodeInfo ?: return null

        // 1. A genuine Rapido order card MUST have an active Accept CTA
        val acceptNode = (actionExecutor as? DefaultRapidoActionExecutor)?.findAcceptNode(node)
            ?: searchAcceptNode(node)
            ?: return null

        // 2. Locate the verified order card container (ancestor holding card details)
        val orderCardContainer = findOrderCardContainer(acceptNode, node) ?: return null

        // 3. Extract node texts ONLY from the verified order card container
        val cardTexts = mutableListOf<String>()
        extractContainerTexts(orderCardContainer, cardTexts)
        if (cardTexts.isEmpty()) return null

        // 4. Validate and parse offer strictly from the card texts
        val initialOffer = parseNodeTexts(cardTexts) ?: return null

        // 5. If drop distance is missing for Next Order, inspect small bounded parent/sibling context
        if (initialOffer.dropDistanceKm == null && initialOffer.pickupDistanceKm != null) {
            val secondDist = findBoundedSecondDistance(orderCardContainer, node, initialOffer.pickupDistanceKm, initialOffer.fareInRupees)
            if (secondDist != null) {
                val pDistInt = (initialOffer.pickupDistanceKm * 10).toInt()
                val dDistInt = (secondDist * 10).toInt()
                val updatedBookingId = "RP_${(initialOffer.fareInRupees.toInt() * 31 + pDistInt * 17 + dDistInt) and 0x7FFFFFFF}"
                return initialOffer.copy(
                    dropDistanceKm = secondDist,
                    bookingId = updatedBookingId
                )
            }
        }

        return initialOffer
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
        while (current != null && depth < 8 && current != rootNode) {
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
        return lower.contains("today's earnings") ||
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

class UberAdapter(
    override val isAppInstalled: Boolean = true
) : BasePlatformAdapter() {
    override val platform: RidePlatform = RidePlatform.UBER
    override val packageName: String = "com.ubercab.driver"

    companion object {
        val UBER_NON_ORDER_LABELS = listOf(
            "search for places",
            "safety toolkit",
            "preferences",
            "unable to go offline",
            "you're offline",
            "you're online",
            "agenda",
            "later today",
            "see upcoming promotions",
            "upcoming promotions",
            "promotions",
            "see driving time",
            "driving time",
            "waybill",
            "recommended for you",
            "services",
            "opportunities",
            "weekly summary",
            "earnings activity",
            "go offline",
            "go online",
            "account",
            "inbox"
        )

        val UBER_ACCEPT_CTA_PATTERNS = listOf(
            Regex("""\b(?:tap to )?accept\b""", RegexOption.IGNORE_CASE),
            Regex("""\b(?:tap to )?match\b""", RegexOption.IGNORE_CASE),
            Regex("""\bmatch trip\b""", RegexOption.IGNORE_CASE),
            Regex("""\baccept trip\b""", RegexOption.IGNORE_CASE),
            Regex("""\bswipe to accept\b""", RegexOption.IGNORE_CASE),
            Regex("""\bconfirm\b""", RegexOption.IGNORE_CASE)
        )

        val UBER_ACCEPT_VIEW_IDS = listOf(
            "com.ubercab.driver:id/trip_action_button",
            "com.ubercab.driver:id/accept_button",
            "com.ubercab.driver:id/btn_accept",
            "com.ubercab.driver:id/match_button",
            "com.ubercab.driver:id/btn_match",
            "com.ubercab.driver:id/trip_radar_action",
            "com.ubercab.driver:id/confirm_button"
        )
    }

    override fun isMatchingPackage(pkg: String): Boolean {
        if (pkg.contains("com.example", ignoreCase = true) || pkg.contains("com.aistudio", ignoreCase = true)) return false
        return pkg.contains("ubercab", ignoreCase = true) || pkg.contains("uber", ignoreCase = true)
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
                val bookingId = (rawPayload["bookingId"] as? String) ?: "UB_${UUID.randomUUID().toString().take(8)}"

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

    fun isUberNonOrderScreen(texts: List<String>): Boolean {
        for (text in texts) {
            val lower = text.lowercase().trim()
            if (UBER_NON_ORDER_LABELS.any { lower.contains(it) }) {
                return true
            }
            if (lower.startsWith("expires ") && (lower.contains("am") || lower.contains("pm") || lower.contains("m"))) {
                return true
            }
        }
        return false
    }

    fun extractUberFare(texts: List<String>): Float? {
        val fareRegex = Regex("""(?:₹|Rs\.?|INR)\s*([0-9]{1,5}(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE)
        val fareRegexPost = Regex("""([0-9]{1,5}(?:\.[0-9]{1,2})?)\s*(?:₹|Rs\.?|INR)""", RegexOption.IGNORE_CASE)

        for (text in texts) {
            val lower = text.lowercase().trim()
            if (lower.contains("promo") || lower.contains("earn") || lower.contains("wallet") ||
                lower.contains("balance") || lower.contains("expire") || lower.contains("today") ||
                lower.contains("agenda") || lower.contains("driving time")) {
                continue
            }
            val match = fareRegex.find(text) ?: fareRegexPost.find(text)
            if (match != null) {
                val value = match.groupValues[1].toFloatOrNull()
                if (value != null && value in 20f..15000f) {
                    return value
                }
            }
        }
        return null
    }

    fun isUberLocationCandidate(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < 3) return false
        val lower = trimmed.lowercase()

        if (UBER_NON_ORDER_LABELS.any { lower.contains(it) }) return false
        if (lower.contains("trip radar") || lower.contains("safety toolkit") || lower.contains("search for places")) return false
        if (lower.startsWith("expires ") || lower.contains("later today")) return false
        if (lower == "uber" || lower == "uber driver" || lower == "ubercab") return false
        if (lower == "accept" || lower == "match" || lower == "decline" || lower == "tap to accept" || lower == "tap to match") return false
        if (Regex("""^(?:uber\s*)?(?:go|auto|moto|premier|xl|package|connect|sedan|black)$""", RegexOption.IGNORE_CASE).matches(lower)) return false
        if (trimmed.contains("₹") || trimmed.contains("rs.", ignoreCase = true) || trimmed.contains("inr", ignoreCase = true)) return false
        if (Regex("""^[0-9\s:.,|/#+*–—-]+$""").matches(trimmed)) return false
        if (Regex("""^(?:trip|drop|pickup|pick\s*up)?\s*[0-9]+(?:\.[0-9]+)?\s*(?:km|kms|kilometers|m|mins?|sec)?(?:\s*away)?$""", RegexOption.IGNORE_CASE).matches(lower)) return false
        if (Regex("""^[0-9]+(?:\.[0-9]+)?\s*mins?\s*(?:away)?$""", RegexOption.IGNORE_CASE).matches(lower)) return false

        return isLocationCandidate(trimmed)
    }

    fun extractUberLocations(texts: List<String>): Pair<String, String> {
        val candidates = texts.map { it.trim() }.filter { isUberLocationCandidate(it) }

        return when {
            candidates.size >= 2 -> Pair(candidates[0], candidates[1])
            candidates.size == 1 -> Pair(candidates[0], "Not available")
            else -> Pair("Not available", "Not available")
        }
    }

    override fun parseNodeTexts(texts: List<String>): RideRuleInput? {
        val cleanTexts = texts.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanTexts.isEmpty()) return null

        // 1. Explicitly reject normal home / offline / online screens
        if (isUberNonOrderScreen(cleanTexts)) return null

        // 2. Extract valid fare
        val fare = extractUberFare(cleanTexts) ?: return null

        // 3. Extract distances
        val combined = cleanTexts.joinToString(" ")
        val (pickupDist, dropDist) = extractDistances(combined)

        // 4. Must have strong ride-specific signals:
        // Either explicit Accept / Match CTA, OR valid pickup distance + drop distance
        val hasAcceptCta = cleanTexts.any { text ->
            UBER_ACCEPT_CTA_PATTERNS.any { it.containsMatchIn(text) }
        }
        val hasDistanceSignal = (pickupDist != null && pickupDist > 0f) || (dropDist != null && dropDist > 0f)

        // A single currency/number/text match must NEVER be enough
        if (!hasAcceptCta && !hasDistanceSignal) {
            return null
        }

        // 5. Extract locations
        val (pickupArea, dropArea) = extractUberLocations(cleanTexts)

        if (pickupArea == "Not available" && dropArea == "Not available" && !hasDistanceSignal) {
            return null
        }

        val pDistInt = ((pickupDist ?: 0f) * 10).toInt()
        val dDistInt = ((dropDist ?: 0f) * 10).toInt()
        val locHash = (pickupArea.hashCode() * 31 + dropArea.hashCode()) and 0xFFFF
        val bookingId = "UB_${(fare.toInt() * 31 + pDistInt * 17 + dDistInt + locHash) and 0x7FFFFFFF}"

        return RideRuleInput(
            platform = platform,
            fareInRupees = fare,
            pickupDistanceKm = pickupDist,
            pickupArea = pickupArea,
            dropDistanceKm = dropDist,
            dropArea = dropArea,
            bookingId = bookingId
        )
    }

    override fun parseNodeHierarchy(rootNode: Any?): RideRuleInput? {
        val node = rootNode as? AccessibilityNodeInfo ?: return null

        // 1. Genuine incoming Uber trip request MUST have an active Accept/Match CTA
        val acceptNode = searchUberAcceptNode(node) ?: return null

        // 2. Locate the enclosing Offer Card Container from the accept CTA
        val offerContainer = findUberOfferContainer(acceptNode, node) ?: return null

        // 3. Container shouldn't be the entire root window with many generic children
        if (offerContainer == node) {
            val childCount = try { node.childCount } catch (_: Exception) { 0 }
            if (childCount > 10) return null
        }

        // 4. Extract node texts ONLY from within the verified offer card container
        val cardTexts = mutableListOf<String>()
        extractContainerTexts(offerContainer, cardTexts)
        if (cardTexts.isEmpty()) return null

        // 5. Verify the card texts do not contain home screen labels
        if (isUberNonOrderScreen(cardTexts)) return null

        // 6. Parse and validate offer strictly from the card texts
        return parseNodeTexts(cardTexts)
    }

    private fun searchUberAcceptNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        while (queue.isNotEmpty()) {
            val curr = queue.removeFirst()

            val text = curr.text?.toString() ?: ""
            val desc = curr.contentDescription?.toString() ?: ""
            val viewId = try { curr.viewIdResourceName ?: "" } catch (_: Exception) { "" }

            val isAcceptViewId = UBER_ACCEPT_VIEW_IDS.any { viewId.equals(it, ignoreCase = true) }
            val isAcceptText = UBER_ACCEPT_CTA_PATTERNS.any { it.containsMatchIn(text) || it.containsMatchIn(desc) }

            if (isAcceptViewId || isAcceptText) {
                val combined = "$text $desc".lowercase()
                if (!combined.contains("terms") && !combined.contains("privacy") && !combined.contains("policy")) {
                    return curr
                }
            }

            val count = try { curr.childCount } catch (_: Exception) { 0 }
            for (i in 0 until count) {
                val child = try { curr.getChild(i) } catch (_: Exception) { null } ?: continue
                queue.add(child)
            }
        }
        return null
    }

    private fun findUberOfferContainer(acceptNode: AccessibilityNodeInfo, root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = acceptNode
        var depth = 0
        var bestCandidate: AccessibilityNodeInfo? = null

        while (current != null && current != root && depth < 6) {
            val parent = try { current.parent } catch (_: Exception) { null } ?: break

            val texts = mutableListOf<String>()
            extractContainerTexts(parent, texts)
            val combined = texts.joinToString(" ")

            val hasFare = extractUberFare(texts) != null
            val (pDist, dDist) = extractDistances(combined)
            val hasDist = (pDist != null && pDist > 0f) || (dDist != null && dDist > 0f)

            if (hasFare && hasDist) {
                if (!isUberNonOrderScreen(texts)) {
                    return parent
                }
            } else if (hasFare || hasDist) {
                if (!isUberNonOrderScreen(texts)) {
                    bestCandidate = parent
                }
            }

            current = parent
            depth++
        }

        return bestCandidate
    }

    override fun performAcceptWithNode(rootNode: Any?, bookingId: String?): Boolean {
        val node = rootNode as? AccessibilityNodeInfo ?: return false
        val acceptNode = searchUberAcceptNode(node) ?: return false
        return try {
            if (acceptNode.isClickable) {
                acceptNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } else {
                acceptNode.parent?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
            }
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun performAccept(bookingId: String): Boolean = false
    override suspend fun performReject(bookingId: String): Boolean = false
    override suspend fun performSkip(bookingId: String): Boolean = false
}

class OlaAdapter(
    override val isAppInstalled: Boolean = true
) : BasePlatformAdapter() {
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
        RapidoAdapter(),
        UberAdapter(),
        OlaAdapter()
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

