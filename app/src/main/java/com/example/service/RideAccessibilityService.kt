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
import java.util.concurrent.atomic.AtomicBoolean
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import java.lang.ref.WeakReference
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

data class GestureSwipeResult(
    val dispatched: Boolean,
    val completed: Boolean,
    val cancelled: Boolean,
    val errorReason: String? = null
)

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

    // Single-flight processing guard & coalescing state
    private val isProcessingJobActive = AtomicBoolean(false)
    private val isRecheckPending = AtomicBoolean(false)
    @Volatile
    private var pendingPackageName: String? = null

    companion object {
        var isServiceConnected: Boolean = false
        var coordinatorOverride: RideProcessingCoordinator? = null
        private var serviceInstanceRef: WeakReference<RideAccessibilityService>? = null
        private val isGestureInProgress = AtomicBoolean(false)

        @Volatile
        private var gestureHandlerThread: HandlerThread? = null
        @Volatile
        private var gestureHandler: Handler? = null

        @Synchronized
        private fun getOrCreateGestureHandler(): Handler {
            val existingHandler = gestureHandler
            val currentThread = gestureHandlerThread
            if (existingHandler != null && currentThread != null && currentThread.isAlive) {
                return existingHandler
            }
            val newThread = HandlerThread("RideBossGestureCallbackThread").apply { start() }
            gestureHandlerThread = newThread
            val newHandler = Handler(newThread.looper)
            gestureHandler = newHandler
            return newHandler
        }

        @Synchronized
        fun cleanupGestureHandler() {
            try {
                gestureHandlerThread?.quitSafely()
            } catch (_: Exception) {}
            gestureHandlerThread = null
            gestureHandler = null
        }

        fun setServiceConnectedForTesting(connected: Boolean) {
            isServiceConnected = connected
        }

        fun setCoordinatorForTesting(coordinator: RideProcessingCoordinator?) {
            coordinatorOverride = coordinator
        }

        fun setServiceInstanceForTesting(service: RideAccessibilityService?) {
            serviceInstanceRef = service?.let { WeakReference(it) }
        }

        fun isGestureActive(): Boolean = isGestureInProgress.get()

        fun dispatchSwipeGesture(
            startX: Float,
            startY: Float,
            endX: Float,
            endY: Float,
            durationMs: Long = 500L,
            timeoutMs: Long = 1200L
        ): GestureSwipeResult {
            // Guard against blocking the Android UI thread
            if (Looper.myLooper() == Looper.getMainLooper()) {
                Log.e("RideBossRejectDiag", "[GESTURE DISPATCH] Refusing to block main thread for gesture dispatch!")
                return GestureSwipeResult(
                    dispatched = false,
                    completed = false,
                    cancelled = false,
                    errorReason = "Cannot block main thread for gesture"
                )
            }

            // Single-flight reject gesture guard
            if (!isGestureInProgress.compareAndSet(false, true)) {
                Log.w("RideBossRejectDiag", "[GESTURE DISPATCH] Rejected: gesture already in progress (single-flight)")
                return GestureSwipeResult(
                    dispatched = false,
                    completed = false,
                    cancelled = false,
                    errorReason = "Gesture already in progress"
                )
            }

            try {
                val service = serviceInstanceRef?.get()
                if (service == null) {
                    Log.w("RideBossRejectDiag", "[GESTURE DISPATCH] Service instance not available or destroyed")
                    return GestureSwipeResult(
                        dispatched = false,
                        completed = false,
                        cancelled = false,
                        errorReason = "AccessibilityService not connected"
                    )
                }

                val path = Path().apply {
                    moveTo(startX, startY)
                    lineTo(endX, endY)
                }

                val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
                val gesture = GestureDescription.Builder().addStroke(stroke).build()

                val latch = CountDownLatch(1)
                val completedFlag = AtomicBoolean(false)
                val cancelledFlag = AtomicBoolean(false)

                val callback = object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        Log.i("RideBossRejectDiag", "[GESTURE CALLBACK] onCompleted on thread ${Thread.currentThread().name}")
                        completedFlag.set(true)
                        isGestureInProgress.set(false)
                        latch.countDown()
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        Log.i("RideBossRejectDiag", "[GESTURE CALLBACK] onCancelled on thread ${Thread.currentThread().name}")
                        cancelledFlag.set(true)
                        isGestureInProgress.set(false)
                        latch.countDown()
                    }
                }

                val callbackHandler = getOrCreateGestureHandler()
                Log.i("RideBossRejectDiag", "[GESTURE DISPATCH] Dedicated background Handler thread: ${callbackHandler.looper.thread.name}")

                val dispatched = try {
                    service.dispatchGesture(gesture, callback, callbackHandler)
                } catch (e: Exception) {
                    Log.w("RideBossRejectDiag", "[GESTURE DISPATCH] Exception during dispatchGesture: ${e.message}")
                    false
                }

                if (!dispatched) {
                    isGestureInProgress.set(false)
                    return GestureSwipeResult(
                        dispatched = false,
                        completed = false,
                        cancelled = false,
                        errorReason = "dispatchGesture returned false"
                    )
                }

                // Await gesture completion on background thread with bounded timeout
                val awaited = try {
                    latch.await(timeoutMs, TimeUnit.MILLISECONDS)
                } catch (e: InterruptedException) {
                    false
                }

                if (!awaited) {
                    Log.w("RideBossRejectDiag", "[GESTURE DISPATCH] Gesture result timed out after ${timeoutMs}ms")
                }

                return GestureSwipeResult(
                    dispatched = true,
                    completed = completedFlag.get(),
                    cancelled = cancelledFlag.get(),
                    errorReason = if (!completedFlag.get()) {
                        if (cancelledFlag.get()) "Gesture cancelled by system" else "Gesture timed out"
                    } else null
                )
            } catch (e: Exception) {
                Log.e("RideBossRejectDiag", "[GESTURE DISPATCH] Unexpected exception during swipe gesture: ${e.message}", e)
                return GestureSwipeResult(
                    dispatched = false,
                    completed = false,
                    cancelled = false,
                    errorReason = e.message ?: "Unknown error"
                )
            } finally {
                // Guarantee guard release in all paths
                isGestureInProgress.set(false)
            }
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

        // 2. Fall back to package-level resolution across active windows
        return findPlatformRootNodeForPackage(targetPackage)
    }

    /**
     * Resolves the current root node for the given platform package using the active windows
     * hierarchy without holding onto a stale event.
     */
    fun findPlatformRootNodeForPackage(targetPackage: String): AccessibilityNodeInfo? {
        // 1. Try window tree from getWindows()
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

        // 2. Fallback to rootInActiveWindow ONLY IF it matches targetPackage and NOT Ride Boss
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
        serviceInstanceRef = WeakReference(this)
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
        offerDetector.getAdapterForPackage(pkg) ?: return

        // 4. Single-flight processing: coalesced background execution
        pendingPackageName = pkg
        if (isProcessingJobActive.compareAndSet(false, true)) {
            // First relevant event starts processing immediately on background serviceScope
            serviceScope.launch {
                processAccessibilityQueue(currentCoordinator)
            }
        } else {
            // Already busy processing an offer/window; mark recheck pending for after the current pass
            isRecheckPending.set(true)
        }
    }

    /**
     * Executes single-flight processing of incoming offers without blocking the Android main thread.
     * If new accessibility events arrived while processing, rechecks the fresh active hierarchy once.
     */
    private suspend fun processAccessibilityQueue(coordinator: RideProcessingCoordinator) {
        try {
            var shouldRun = true
            while (shouldRun) {
                // Clear recheck flag at start of iteration so new events arriving during this pass can trigger another
                isRecheckPending.set(false)

                val targetPkg = pendingPackageName
                if (targetPkg != null) {
                    processPlatformHierarchy(targetPkg, coordinator)
                }

                // Check if an event arrived while we were processing
                shouldRun = isRecheckPending.getAndSet(false)
            }
        } catch (e: Exception) {
            Log.e("RideAccessibilityService", "Error during accessibility queue processing", e)
        } finally {
            isProcessingJobActive.set(false)
            // Handle edge-case race where an event arrived right before isProcessingJobActive was reset
            if (isRecheckPending.get() && isProcessingJobActive.compareAndSet(false, true)) {
                serviceScope.launch {
                    processAccessibilityQueue(coordinator)
                }
            }
        }
    }

    /**
     * Inspects the platform window hierarchy on the background thread and forwards any verified offer
     * to the RideProcessingCoordinator.
     */
    private suspend fun processPlatformHierarchy(targetPackage: String, coordinator: RideProcessingCoordinator) {
        if (isRideBossPackage(targetPackage)) return
        val matchingAdapter = offerDetector.getAdapterForPackage(targetPackage) ?: return

        // Resolve fresh root node from active windows on background thread (no main-thread IPC block)
        val platformRootNode = findPlatformRootNodeForPackage(targetPackage) ?: return

        val rootNodePkg = platformRootNode.packageName?.toString()
        if (isRideBossPackage(rootNodePkg)) return

        // For Rapido, extract strictly from the verified genuine order card hierarchy
        val detectedOffer = if (matchingAdapter.platform == RidePlatform.RAPIDO) {
            matchingAdapter.parseNodeHierarchy(platformRootNode)
        } else {
            matchingAdapter.parseNodeHierarchy(platformRootNode) ?: run {
                val texts = mutableListOf<String>()
                extractNodeTexts(platformRootNode, targetPackage, texts)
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

                coordinator.processOffer(
                    offer = detectedOffer,
                    rootNode = platformRootNode,
                    customScreenshotRef = screenshotPath
                )
            } else {
                Log.d("RideAccessibilityService", "Duplicate offer ignored: ${detectedOffer.bookingId}")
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

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        cleanupGestureHandler()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        isServiceConnected = false
        serviceInstanceRef = null
        cleanupGestureHandler()
        isGestureInProgress.set(false)
        coordinatorOverride = null
        coordinator?.clearPopupPause()
        clearDuplicateCache()
        isProcessingJobActive.set(false)
        isRecheckPending.set(false)
        pendingPackageName = null
        serviceScope.cancel()
    }
}
