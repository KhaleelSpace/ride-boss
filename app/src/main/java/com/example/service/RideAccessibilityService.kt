package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.database.RideBossDatabase
import com.example.model.RidePlatform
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
            "com.rapido"
        )
    }

    fun isRideBossPackage(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        val myPkg = try { applicationContext.packageName } catch (_: Exception) { "" }
        return pkg.equals(myPkg, ignoreCase = true) ||
                pkg.startsWith("com.example", ignoreCase = true) ||
                pkg.startsWith("com.aistudio", ignoreCase = true) ||
                pkg.contains("rideboss", ignoreCase = true)
    }

    fun isMatchingPlatformPackage(pkg: String?, targetPackage: String): Boolean {
        if (pkg.isNullOrBlank() || isRideBossPackage(pkg)) return false
        val adapter = offerDetector.getAdapterForPackage(targetPackage)
        return adapter?.isMatchingPackage(pkg) == true || pkg.contains(targetPackage, ignoreCase = true)
    }

    fun findPlatformRootNode(event: AccessibilityEvent, targetPackage: String): AccessibilityNodeInfo? {
        // 1. Prefer window root from event.source if available and matches targetPackage
        event.source?.let { src ->
            try {
                val winRoot = src.window?.root
                if (winRoot != null) {
                    val winPkg = winRoot.packageName?.toString() ?: ""
                    if (isMatchingPlatformPackage(winPkg, targetPackage) && !isRideBossPackage(winPkg)) {
                        return winRoot
                    }
                }
            } catch (_: Exception) {
            }

            var current: AccessibilityNodeInfo = src
            var candidate: AccessibilityNodeInfo = src
            while (true) {
                val parent = current.parent ?: break
                val parentPkg = parent.packageName?.toString() ?: ""
                if (parentPkg.isNotEmpty() && !isMatchingPlatformPackage(parentPkg, targetPackage)) {
                    break
                }
                current = parent
                candidate = current
            }
            val candPkg = candidate.packageName?.toString() ?: src.packageName?.toString() ?: ""
            if (isMatchingPlatformPackage(candPkg, targetPackage) && !isRideBossPackage(candPkg)) {
                return candidate
            }
        }

        // 2. Try window tree from getWindows()
        try {
            val windowList = windows
            for (window in windowList) {
                val root = window.root ?: continue
                val winPkg = root.packageName?.toString() ?: ""
                if (isMatchingPlatformPackage(winPkg, targetPackage) && !isRideBossPackage(winPkg)) {
                    return root
                }
            }
        } catch (_: Exception) {
        }

        // 3. Fallback to rootInActiveWindow ONLY IF it matches targetPackage and NOT Ride Boss
        try {
            val activeRoot = rootInActiveWindow
            if (activeRoot != null) {
                val activePkg = activeRoot.packageName?.toString() ?: ""
                if (isMatchingPlatformPackage(activePkg, targetPackage) && !isRideBossPackage(activePkg)) {
                    return activeRoot
                }
            }
        } catch (_: Exception) {
        }

        return null
    }

    fun getCoordinator(): RideProcessingCoordinator {
        coordinatorOverride?.let { return it }
        coordinator?.let { return it }

        RideOverlayManager.getInstance().attachContext(applicationContext)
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
            appConfigRepository = appConfigRepo,
            overlayManager = RideOverlayManager.getInstance()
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

    fun clearDuplicateCache() {
        synchronized(cacheLock) {
            recentOffersCache.clear()
        }
    }

    fun clearDuplicateCacheForTesting() {
        clearDuplicateCache()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isServiceConnected = true
        RideOverlayManager.getInstance().attachContext(applicationContext)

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

        // 0. Gating: Local Ride Boss must be running. STOP clears popup/pause and duplicate cache.
        val isBossRunning = RideBossForegroundService.isRunning || RidePreferencesRepository.isRideBossRunningFast
        if (!isBossRunning) {
            getCoordinator().clearPopupPause()
            clearDuplicateCache()
            return
        }

        // 1. Gating: 5-minute popup pause check
        val currentCoordinator = getCoordinator()
        if (currentCoordinator.isPopupPauseActive()) {
            return
        }

        // 2. Never process events from Ride Boss itself
        if (isRideBossPackage(pkg)) return

        // 3. Ensure package belongs to a supported driver/captain platform
        val matchingAdapter = offerDetector.getAdapterForPackage(pkg) ?: return

        // 4. Resolve the verified root node for this specific platform window/hierarchy
        val platformRootNode = findPlatformRootNode(event, pkg) ?: return

        // 5. Verify node package is not Ride Boss
        val rootNodePkg = platformRootNode.packageName?.toString()
        if (isRideBossPackage(rootNodePkg)) return

        serviceScope.launch {
            // For Rapido, extract strictly from the verified genuine order card hierarchy
            val detectedOffer = if (matchingAdapter.platform == RidePlatform.RAPIDO) {
                matchingAdapter.parseNodeHierarchy(platformRootNode)
            } else {
                matchingAdapter.parseNodeHierarchy(platformRootNode) ?: run {
                    val texts = mutableListOf<String>()
                    extractNodeTexts(platformRootNode, pkg, texts)
                    if (texts.isNotEmpty()) matchingAdapter.parseNodeTexts(texts) else null
                }
            }

            if (detectedOffer != null) {
                if (!isDuplicateOffer(detectedOffer)) {
                    Log.i("RideAccessibilityService", "Forwarding verified offer to RuleEngine: $detectedOffer")
                    val bookingId = detectedOffer.bookingId ?: "RP_${System.currentTimeMillis()}"

                    // Capture ONE real order screenshot BEFORE Accept/Reject changes the screen
                    val screenshotPath = RealOrderScreenshotManager.captureScreenshot(
                        service = this@RideAccessibilityService,
                        bookingId = bookingId,
                        platformName = detectedOffer.platform.name
                    )

                    currentCoordinator.processOffer(
                        offer = detectedOffer,
                        rootNode = platformRootNode,
                        customScreenshotRef = screenshotPath
                    )
                } else {
                    Log.d("RideAccessibilityService", "Duplicate offer ignored: ${detectedOffer.bookingId}")
                }
            }
        }
    }

    private fun extractNodeTexts(node: AccessibilityNodeInfo?, targetPackage: String, output: MutableList<String>) {
        if (node == null) return
        val nodePkg = node.packageName?.toString() ?: ""
        if (nodePkg.isNotEmpty() && isRideBossPackage(nodePkg)) {
            return
        }

        node.text?.toString()?.trim()?.let { if (it.isNotEmpty()) output.add(it) }
        node.contentDescription?.toString()?.trim()?.let { if (it.isNotEmpty()) output.add(it) }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            extractNodeTexts(child, targetPackage, output)
        }
    }

    override fun onInterrupt() {
        // Handle service interruption gracefully
    }

    override fun onDestroy() {
        super.onDestroy()
        isServiceConnected = false
        coordinatorOverride = null
        coordinator?.clearPopupPause()
        clearDuplicateCache()
        serviceScope.cancel()
    }
}
