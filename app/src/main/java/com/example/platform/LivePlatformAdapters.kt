package com.example.platform

import android.graphics.Rect
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.service.RideAccessibilityService

/**
 * Development-branch live adapters. They deliberately reuse the existing parsers while replacing
 * the old Coming-Soon action gates with verified-CTA actions and truthful confirmation.
 * A dispatched click/gesture is never treated as acceptance by itself.
 */
class LiveUberAdapter(
    override val isAppInstalled: Boolean = true,
    private val parser: UberAdapter = UberAdapter(isAppInstalled)
) : PlatformAdapter {
    override val platform = RidePlatform.UBER
    override val packageName = "com.ubercab.driver"

    override fun isMatchingPackage(pkg: String): Boolean =
        pkg.equals(packageName, ignoreCase = true) || parser.isMatchingPackage(pkg)

    override fun parseRideEvent(rawPayload: Any): RideRuleInput? = parser.parseRideEvent(rawPayload)
    override fun parseNodeTexts(texts: List<String>): RideRuleInput? = parser.parseNodeTexts(texts)
    override fun parseNodeHierarchy(rootNode: Any?): RideRuleInput? = parser.parseNodeHierarchy(rootNode)

    override fun performAcceptWithNode(rootNode: Any?, bookingId: String?): Boolean {
        val root = rootNode as? AccessibilityNodeInfo ?: return false
        if (!isMatchingPackage(root.packageName?.toString().orEmpty())) return false
        // Positive live-offer validation is mandatory before any action.
        if (parser.parseNodeHierarchy(root) == null) return false
        val cta = parser.searchUberMatchNode(root) ?: return false
        return VerifiedPlatformAction.performAndConfirm(
            platform = platform,
            packageNames = listOf(packageName),
            root = root,
            cta = cta,
            positiveMarkers = listOf(
                "navigate to pickup", "go to pickup", "head to pickup", "arrived at pickup",
                "start trip", "cancel trip", "contact rider", "call rider", "rider details",
                "trip details", "pickup pin", "pickup location"
            ),
            negativeMarkers = listOf(
                "accepted by another", "no longer available", "request no longer available",
                "missed", "expired", "unavailable", "matching failed", "match failed"
            ),
            offerStillPresent = { candidate -> parser.parseNodeHierarchy(candidate) != null },
            tag = UberAdapter.TAG_UBER_DIAG,
            bookingId = bookingId
        )
    }

    override fun performRejectWithNode(rootNode: Any?, bookingId: String?): Boolean = false
    override fun performSkipWithNode(rootNode: Any?, bookingId: String?): Boolean = false
    override suspend fun performAccept(bookingId: String): Boolean = false
    override suspend fun performReject(bookingId: String): Boolean = false
    override suspend fun performSkip(bookingId: String): Boolean = false
}

class LiveOlaAdapter(
    override val isAppInstalled: Boolean = true,
    private val parser: OlaAdapter = OlaAdapter(isAppInstalled)
) : PlatformAdapter {
    override val platform = RidePlatform.OLA
    override val packageName = "com.olacabs.partner"

    companion object {
        val PACKAGE_NAMES = listOf("com.olacabs.partner", "com.olacabs.oladriver")
        private val ACCEPT_REGEX = Regex("""^\s*(?:tap\s+to\s+)?accept(?:\s+(?:ride|trip|booking))?\s*$""", RegexOption.IGNORE_CASE)
        private val NON_OFFER = listOf(
            "go online", "go offline", "earnings", "wallet", "profile", "settings",
            "help", "support", "incentives", "performance", "searching for rides"
        )
    }

    override fun isMatchingPackage(pkg: String): Boolean =
        PACKAGE_NAMES.any { pkg.equals(it, ignoreCase = true) }

    override fun parseRideEvent(rawPayload: Any): RideRuleInput? = parser.parseRideEvent(rawPayload)

    override fun parseNodeTexts(texts: List<String>): RideRuleInput? {
        val clean = texts.map { it.trim() }.filter { it.isNotEmpty() }
        if (clean.any { t -> NON_OFFER.any { t.contains(it, ignoreCase = true) } }) return null
        val parsed = parser.parseNodeTexts(clean) ?: return null
        val combined = clean.joinToString(" ")
        val hasDistance = Regex("""\b\d+(?:\.\d+)?\s*(?:km|kms|kilomet(?:er|re)s?)\b""", RegexOption.IGNORE_CASE).containsMatchIn(combined)
        val hasRideContext = clean.any {
            it.contains("pickup", true) || it.contains("drop", true) || it.contains("destination", true) ||
                it.contains("ride", true) || it.contains("trip", true) || ACCEPT_REGEX.matches(it)
        }
        return if (parsed.fareInRupees > 0f && hasDistance && hasRideContext) parsed else null
    }

    override fun parseNodeHierarchy(rootNode: Any?): RideRuleInput? {
        val root = rootNode as? AccessibilityNodeInfo ?: return null
        if (!isMatchingPackage(root.packageName?.toString().orEmpty())) return null
        val cta = findAcceptNode(root) ?: return null
        val texts = mutableListOf<String>()
        collectTexts(root, texts)
        if (texts.none { ACCEPT_REGEX.matches(it) }) {
            val label = listOfNotNull(cta.text?.toString(), cta.contentDescription?.toString())
            if (label.none { ACCEPT_REGEX.matches(it.trim()) }) return null
        }
        return parseNodeTexts(texts)
    }

    override fun performAcceptWithNode(rootNode: Any?, bookingId: String?): Boolean {
        val root = rootNode as? AccessibilityNodeInfo ?: return false
        if (parseNodeHierarchy(root) == null) return false
        val cta = findAcceptNode(root) ?: return false
        return VerifiedPlatformAction.performAndConfirm(
            platform = platform,
            packageNames = PACKAGE_NAMES,
            root = root,
            cta = cta,
            positiveMarkers = listOf(
                "navigate to pickup", "go to pickup", "reach pickup", "arrived at pickup",
                "start ride", "cancel ride", "customer details", "call customer",
                "pickup otp", "trip details", "ride details"
            ),
            negativeMarkers = listOf(
                "accepted by another", "no longer available", "request no longer available",
                "missed", "expired", "unavailable", "booking failed", "accept failed"
            ),
            offerStillPresent = { candidate -> parseNodeHierarchy(candidate) != null },
            tag = "RideBossOlaDiag",
            bookingId = bookingId
        )
    }

    fun findAcceptNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val id = try { node.viewIdResourceName.orEmpty() } catch (_: Exception) { "" }
            val exactLabel = ACCEPT_REGEX.matches(text) || ACCEPT_REGEX.matches(desc)
            val verifiedId = id.contains("accept", true) && (text.contains("accept", true) || desc.contains("accept", true))
            if (exactLabel || verifiedId) return node
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        return null
    }

    private fun collectTexts(node: AccessibilityNodeInfo?, out: MutableList<String>) {
        if (node == null) return
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(out::add)
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(out::add)
        for (i in 0 until node.childCount) collectTexts(node.getChild(i), out)
    }

    override fun performRejectWithNode(rootNode: Any?, bookingId: String?): Boolean = false
    override fun performSkipWithNode(rootNode: Any?, bookingId: String?): Boolean = false
    override suspend fun performAccept(bookingId: String): Boolean = false
    override suspend fun performReject(bookingId: String): Boolean = false
    override suspend fun performSkip(bookingId: String): Boolean = false
}

internal object VerifiedPlatformAction {
    private const val CONFIRMATION_MS = 7_500L
    private const val POLL_MS = 150L

    fun performAndConfirm(
        platform: RidePlatform,
        packageNames: List<String>,
        root: AccessibilityNodeInfo,
        cta: AccessibilityNodeInfo,
        positiveMarkers: List<String>,
        negativeMarkers: List<String>,
        offerStillPresent: (AccessibilityNodeInfo) -> Boolean,
        tag: String,
        bookingId: String?
    ): Boolean {
        // METHOD 1: the verified CTA itself first.
        var dispatched = safeClick(cta)
        var method = "CTA_ACTION_CLICK"

        // METHOD 2: exact centre of the verified CTA bounds only.
        if (!dispatched) {
            val bounds = Rect()
            try { cta.getBoundsInScreen(bounds) } catch (_: Exception) {}
            if (bounds.width() > 0 && bounds.height() > 0) {
                dispatched = RideAccessibilityService.dispatchLastResortTap(bounds.exactCenterX(), bounds.exactCenterY())
                method = "VERIFIED_CTA_CENTRE_GESTURE"
            }
        }

        // METHOD 3: a clickable parent/container associated with that exact CTA.
        if (!dispatched) {
            val parent = nearestClickableParent(cta)
            if (parent != null) {
                dispatched = safeClick(parent)
                method = "VERIFIED_CTA_PARENT_ACTION_CLICK"
            }
        }

        if (!dispatched) {
            Log.w(tag, "$platform action dispatch failed bookingId=$bookingId")
            return false
        }
        Log.i(tag, "$platform CLICK_ATTEMPTED method=$method bookingId=$bookingId; awaiting strong confirmation")

        val started = System.currentTimeMillis()
        while (System.currentTimeMillis() - started <= CONFIRMATION_MS) {
            try { Thread.sleep(POLL_MS) } catch (_: InterruptedException) { return false }
            val fresh = packageNames.asSequence()
                .mapNotNull { RideAccessibilityService.getActivePlatformRootNode(it) }
                .firstOrNull() ?: root
            val texts = mutableListOf<String>()
            collectTexts(fresh, texts)
            val combined = texts.joinToString(" ").lowercase()

            if (negativeMarkers.any { combined.contains(it) }) {
                Log.w(tag, "$platform ACCEPT_FAILED hard-negative bookingId=$bookingId")
                return false
            }
            if (positiveMarkers.any { combined.contains(it) }) {
                Log.i(tag, "$platform ACCEPT_CONFIRMED strong-positive bookingId=$bookingId")
                return true
            }

            // CTA disappearance, node detachment, or performAction=true are intentionally not proof.
            if (!offerStillPresent(fresh)) {
                Log.i(tag, "$platform offer UI changed but has no strong assignment evidence; still pending")
            }
        }
        Log.w(tag, "$platform ACCEPT_FAILED confirmation timeout bookingId=$bookingId")
        return false
    }

    private fun safeClick(node: AccessibilityNodeInfo): Boolean = try {
        node.isEnabled && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    } catch (_: Exception) { false }

    private fun nearestClickableParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current = try { node.parent } catch (_: Exception) { null }
        var depth = 0
        while (current != null && depth < 5) {
            if (current.isEnabled && current.isClickable) return current
            current = try { current.parent } catch (_: Exception) { null }
            depth++
        }
        return null
    }

    private fun collectTexts(node: AccessibilityNodeInfo?, out: MutableList<String>) {
        if (node == null) return
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(out::add)
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(out::add)
        for (i in 0 until node.childCount) collectTexts(node.getChild(i), out)
    }
}