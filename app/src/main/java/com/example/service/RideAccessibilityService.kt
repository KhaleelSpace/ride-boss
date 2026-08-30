package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.platform.RideOfferDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Native Android Accessibility Service for safe, real-time ride offer detection.
 * Adheres strictly to Android security policies:
 * - Scoped exclusively to supported mobility platform package names
 * - Parses text nodes to identify active incoming booking offers
 * - Dispatches detected offers to RideProcessingCoordinator
 */
class RideAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val offerDetector = RideOfferDetector()

    companion object {
        var isServiceConnected: Boolean = false

        fun setServiceConnectedForTesting(connected: Boolean) {
            isServiceConnected = connected
        }

        val SUPPORTED_PACKAGES = setOf(
            "com.ubercab.driver",
            "com.olacabs.partner",
            "com.rapido.rider",
            "com.example"
        )
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isServiceConnected = true

        val info = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or
                    AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            packageNames = SUPPORTED_PACKAGES.toTypedArray()
            notificationTimeout = 100
        }
        serviceInfo = info
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (!SUPPORTED_PACKAGES.any { pkg.contains(it, ignoreCase = true) }) return

        val rootNode = rootInActiveWindow ?: event.source ?: return

        serviceScope.launch {
            val texts = mutableListOf<String>()
            extractNodeTexts(rootNode, texts)

            if (texts.isNotEmpty()) {
                offerDetector.detectOffer(pkg, texts)
            }
        }
    }

    private fun extractNodeTexts(node: AccessibilityNodeInfo?, output: MutableList<String>) {
        if (node == null) return
        node.text?.toString()?.trim()?.let { if (it.isNotEmpty()) output.add(it) }
        node.contentDescription?.toString()?.trim()?.let { if (it.isNotEmpty()) output.add(it) }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            extractNodeTexts(child, output)
        }
    }

    override fun onInterrupt() {
        // Handle service interruption gracefully
    }

    override fun onDestroy() {
        super.onDestroy()
        isServiceConnected = false
        serviceScope.cancel()
    }
}
