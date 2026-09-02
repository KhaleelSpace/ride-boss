package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.database.RideBossDatabase
import com.example.model.RideRuleInput
import com.example.network.NetworkClient
import com.example.network.SessionManager
import com.example.platform.RideOfferDetector
import com.example.repository.AreaRepository
import com.example.repository.AuthRepository
import com.example.repository.RideHistoryRepository
import com.example.repository.RidePreferencesRepository
import com.example.rules.RideRuleEngine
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
    private var coordinator: RideProcessingCoordinator? = null

    // Duplicate detection cache: maps offer signature to timestamp (millis)
    private val recentOffersCache = LinkedHashMap<String, Long>()
    private val cacheLock = Any()

    companion object {
        var isServiceConnected: Boolean = false
        var coordinatorOverride: RideProcessingCoordinator? = null

        fun setServiceConnectedForTesting(connected: Boolean) {
            isServiceConnected = connected
        }

        fun setCoordinatorForTesting(coordinator: RideProcessingCoordinator?) {
            coordinatorOverride = coordinator
        }

        const val DUPLICATE_COOLDOWN_MS = 8000L

        val SUPPORTED_PACKAGES = setOf(
            "com.ubercab.driver",
            "com.olacabs.partner",
            "com.rapido.rider",
            "com.example"
        )
    }

    fun getCoordinator(): RideProcessingCoordinator {
        coordinatorOverride?.let { return it }
        coordinator?.let { return it }

        val db = RideBossDatabase.getInstance(applicationContext)
        val authRepo = AuthRepository.getInstance(applicationContext)
        val prefRepo = RidePreferencesRepository(applicationContext)
        val areaRepo = AreaRepository(db.goToDao(), db.noGoDao())
        val historyRepo = RideHistoryRepository(db.rideHistoryDao())
        val sessionManager = SessionManager(applicationContext)
        val apiService = NetworkClient.getApiService(sessionManager)
        val appConfigRepo = com.example.repository.AppConfigRepository(apiService)

        val newCoordinator = RideProcessingCoordinator(
            ruleEngine = RideRuleEngine(),
            offerDetector = offerDetector,
            preferencesRepository = prefRepo,
            areaRepository = areaRepo,
            historyRepository = historyRepo,
            authRepository = authRepo,
            appConfigRepository = appConfigRepo
        )
        coordinator = newCoordinator
        return newCoordinator
    }

    fun isDuplicateOffer(offer: RideRuleInput, now: Long = System.currentTimeMillis()): Boolean {
        val pDist = offer.pickupDistanceKm?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "null"
        val dDist = offer.dropDistanceKm?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "null"
        val fare = offer.fareInRupees.toInt()
        val pArea = offer.pickupArea.lowercase().trim()
        val dArea = offer.dropArea.lowercase().trim()
        val signature = "${offer.platform.name}|$fare|$pDist|$dDist|$pArea|$dArea"
        synchronized(cacheLock) {
            val iterator = recentOffersCache.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (now - entry.value > 60_000L) {
                    iterator.remove()
                }
            }

            val lastTime = recentOffersCache[signature]
            if (lastTime != null && (now - lastTime) < DUPLICATE_COOLDOWN_MS) {
                return true
            }
            recentOffersCache[signature] = now
            return false
        }
    }

    fun clearDuplicateCacheForTesting() {
        synchronized(cacheLock) {
            recentOffersCache.clear()
        }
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
                val detectedOffer = offerDetector.detectOffer(pkg, texts)
                if (detectedOffer != null) {
                    if (!isDuplicateOffer(detectedOffer)) {
                        Log.i("RideAccessibilityService", "Forwarding real offer to RuleEngine: $detectedOffer")
                        getCoordinator().processOffer(detectedOffer, rootNode = rootNode)
                    } else {
                        Log.d("RideAccessibilityService", "Duplicate offer ignored: ${detectedOffer.bookingId}")
                    }
                }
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
        coordinatorOverride = null
        serviceScope.cancel()
    }
}
