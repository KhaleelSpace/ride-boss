package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.database.RideBossDatabase
import com.example.database.RideHistoryEntity
import com.example.model.RidePlatform
import com.example.model.UberAccessibilityTextNode
import com.example.model.UberLiveOfferParser
import com.example.model.RideRuleInput
import com.example.network.NetworkClient
import com.example.network.SessionManager
import com.example.platform.RideOfferDetector
import com.example.platform.DefaultRapidoActionExecutor
import com.example.platform.RapidoAdapter
import com.example.repository.AreaRepository
import com.example.repository.AuthRepository
import com.example.repository.RideHistoryRepository
import com.example.repository.MonthlyAreaCollectorRepository
import com.example.repository.RidePreferencesRepository
import com.example.rules.RideRuleEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    private val liveOfferIdentity = LiveRapidoOfferIdentity()
    private val stopMarkerAcceptFinder = DefaultRapidoActionExecutor()
    private var coordinator: RideProcessingCoordinator? = null
    private var watchdogJob: Job? = null
    private var requestJob: Job? = null
    @Volatile private var workerJob: Job? = null
    private var lastServiceRestart = 0L

    // Duplicate detection cache: maps offer signature to timestamp (millis)
    private val recentOffersCache = LinkedHashMap<String, Long>()
    private val cacheLock = Any()
    // Rate-limit diagnostics on failed scans without logging order content or addresses.
    private val diagnosticTimes = mutableMapOf<String, Long>()
    private val diagnosticLock = Any()

    // Collector work has a separate single-flight guard; it never enters the ride worker queue.
    private val areaCollectorScanActive = AtomicBoolean(false)

    // Passive History has a separate single-flight/dedupe path and survives Automation OFF.
    private val offModeHistoryScanActive = AtomicBoolean(false)
    private val offModeHistoryCacheLock = Any()
    private val recentOffModeHistorySignatures = LinkedHashMap<String, Long>()

    // Uber History has its own read-only single-flight and dedupe state; it never enters Rapido workers.
    private val uberHistoryObservationActive = AtomicBoolean(false)
    private val uberHistoryCacheLock = Any()
    private val recentUberHistorySignatures = LinkedHashMap<String, Long>()
    private val lastAreaCollectorScanUptime = AtomicLong(0L)
    private val liveScreenshotAreaCollectorDelegate =
        lazy(LazyThreadSafetyMode.SYNCHRONIZED) { RapidoLiveScreenshotAreaCollector() }
    private val liveScreenshotAreaCollector by liveScreenshotAreaCollectorDelegate
    private val uberLiveScreenshotObserverDelegate =
        lazy(LazyThreadSafetyMode.SYNCHRONIZED) { UberLiveScreenshotObserver() }
    private val uberLiveScreenshotObserver by uberLiveScreenshotObserverDelegate

    private fun reportDetectionState(reason: String) {
        val now = android.os.SystemClock.elapsedRealtime()
        synchronized(diagnosticLock) {
            if (now - (diagnosticTimes[reason] ?: -3000L) < 3000L) return
            diagnosticTimes[reason] = now
        }
        Log.i("RideBossDetection", reason)
    }

    // Single-flight processing guard & coalescing state
    private val isProcessingJobActive = AtomicBoolean(false)
    private val isRecheckPending = AtomicBoolean(false)
    @Volatile
    private var pendingPackageName: String? = null
    private val pendingEventLock = Any()
    private var pendingEventUptimeMs: Long? = null
    private var pendingCallbackUptimeMs: Long? = null
    private var pendingScheduledUptimeMs: Long? = null
    // Latest event-source copy for a bounded source-first subtree read. It is never reused across passes.
    private var pendingEventSource: AccessibilityNodeInfo? = null

    companion object {
        var isServiceConnected: Boolean = false
        var coordinatorOverride: RideProcessingCoordinator? = null
        private var serviceInstanceRef: WeakReference<RideAccessibilityService>? = null

        fun setServiceConnectedForTesting(connected: Boolean) {
            isServiceConnected = connected
        }

        fun setCoordinatorForTesting(coordinator: RideProcessingCoordinator?) {
            coordinatorOverride = coordinator
        }

        fun setServiceInstanceForTesting(service: RideAccessibilityService?) {
            serviceInstanceRef = service?.let { WeakReference(it) }
        }

        const val DUPLICATE_COOLDOWN_MS = 8000L
        const val RAPIDO_CAPTAIN_PACKAGE = "com.rapido.rider"
        const val UBER_DRIVER_PACKAGE = "com.ubercab.driver"
        private const val AREA_COLLECTOR_MIN_INTERVAL_MS = 1_200L

        // Ride actions remain Rapido-only; Uber is subscribed separately for read-only History.
        val SUPPORTED_PACKAGES = setOf(RAPIDO_CAPTAIN_PACKAGE)
        // Listen for Samsung Home/System UI window transitions only to recover visible Rapido
        // floating offers. These packages are never treated as ride platforms.
        private val FLOATING_WINDOW_EVENT_PACKAGES = setOf(
            "com.sec.android.app.launcher", "com.android.systemui"
        )
        val ACCESSIBILITY_EVENT_PACKAGES = SUPPORTED_PACKAGES + FLOATING_WINDOW_EVENT_PACKAGES

        // Whole-label match prevents '1 Stop Road' or addresses from becoming multi-stop rides.
        private val STOP_BADGE_REGEX = Regex("""(?i)^\s*(?:\+\s*)?[1-9]\d*\s*[-–]?\s*stops?\s*$""")
        fun isStopCountBadgeText(text: String): Boolean = STOP_BADGE_REGEX.matches(text.trim())

        /**
         * null = no live AccessibilityService instance (unit tests/non-live callers).
         * true/false = live service is present and Rapido Captain is/is not foreground.
         */
        fun isRapidoLiveContextSafe(): Boolean? {
            val service = serviceInstanceRef?.get() ?: return null
            return service.isRapidoForegroundForAutomation()
        }

        fun dispatchLastResortTap(x: Float, y: Float): Boolean {
            val service = serviceInstanceRef?.get()
            return service?.performTapGesture(x, y) ?: false
        }

        fun getActivePlatformRootNode(targetPackage: String): AccessibilityNodeInfo? {
            val service = serviceInstanceRef?.get() ?: return null
            return service.findPlatformRootNodeForPackage(targetPackage)
        }
    }

    fun performTapGesture(x: Float, y: Float): Boolean {
        // Diagnostics are intentionally separate from dispatch behavior so the live
        // Accept target and its strict Rapido foreground checks remain unchanged.
        val startedAt = android.os.SystemClock.elapsedRealtime()
        Log.i("RideBossRapidoSpeed", "[TAP GESTURE BEGIN] targetX=${x.toInt()} targetY=${y.toInt()}")

        // Never dispatch a gesture if the foreground app is not exactly Rapido Captain.
        if (!isRapidoForegroundForAutomation()) {
            Log.w(
                "RideBossRapidoSpeed",
                "[TAP GESTURE BLOCKED] reason=rapido_context_not_safe elapsedMs=${android.os.SystemClock.elapsedRealtime() - startedAt}"
            )
            return false
        }
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.N) {
            Log.w(
                "RideBossRapidoSpeed",
                "[TAP GESTURE BLOCKED] reason=api_below_24 elapsedMs=${android.os.SystemClock.elapsedRealtime() - startedAt}"
            )
            return false
        }

        val path = android.graphics.Path().apply { moveTo(x, y) }
        val stroke = android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 50)
        val gesture = android.accessibilityservice.GestureDescription.Builder().addStroke(stroke).build()
        var result = false
        val latch = java.util.concurrent.CountDownLatch(1)
        val dispatched = try {
            dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: android.accessibilityservice.GestureDescription?) {
                    result = true
                    Log.i(
                        "RideBossRapidoSpeed",
                        "[TAP GESTURE CALLBACK] outcome=completed elapsedMs=${android.os.SystemClock.elapsedRealtime() - startedAt}"
                    )
                    latch.countDown()
                }

                override fun onCancelled(gestureDescription: android.accessibilityservice.GestureDescription?) {
                    result = false
                    Log.w(
                        "RideBossRapidoSpeed",
                        "[TAP GESTURE CALLBACK] outcome=cancelled elapsedMs=${android.os.SystemClock.elapsedRealtime() - startedAt}"
                    )
                    latch.countDown()
                }
            }, null)
        } catch (error: Exception) {
            Log.w(
                "RideBossRapidoSpeed",
                "[TAP GESTURE DISPATCH ERROR] exception=${error.javaClass.simpleName}"
            )
            false
        }

        if (!dispatched) {
            Log.w(
                "RideBossRapidoSpeed",
                "[TAP GESTURE DISPATCH REJECTED] elapsedMs=${android.os.SystemClock.elapsedRealtime() - startedAt}"
            )
            return false
        }

        val callbackArrived = try {
            latch.await(500, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            Log.w("RideBossRapidoSpeed", "[TAP GESTURE WAIT INTERRUPTED]")
            false
        }

        if (!callbackArrived) {
            Log.w(
                "RideBossRapidoSpeed",
                "[TAP GESTURE CALLBACK TIMEOUT] waitMs=500 elapsedMs=${android.os.SystemClock.elapsedRealtime() - startedAt}"
            )
        }
        Log.i(
            "RideBossRapidoSpeed",
            "[TAP GESTURE RESULT] dispatchAccepted=$dispatched callbackArrived=$callbackArrived " +
                "successful=$result elapsedMs=${android.os.SystemClock.elapsedRealtime() - startedAt}"
        )
        return result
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
        if (!targetPackage.equals(RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)) return false
        return pkg.equals(RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)
    }

    /**
     * Last-moment safety gate for screenshots and click/gesture actions.
     *
     * On some Samsung/Android builds, rootInActiveWindow can temporarily point at an
     * accessibility/overlay window even while the verified Rapido Captain window is still
     * the visible live offer underneath. Requiring rootInActiveWindow itself to be Rapido
     * therefore produces a false negative and blocks a legitimate Accept action.
     *
     * Keep the package isolation strict: automation is allowed only while a fresh current
     * accessibility root for the exact Rapido Captain package is still present.
     */
    fun isRapidoForegroundForAutomation(): Boolean {
        return try {
            val activePkg = rootInActiveWindow?.packageName?.toString()
            if (activePkg.equals(RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)) {
                true
            } else {
                val rapidoRoot = findPlatformRootNodeForPackage(RAPIDO_CAPTAIN_PACKAGE)
                val rapidoPkg = rapidoRoot?.packageName?.toString()
                val safe = rapidoPkg.equals(RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)
                if (safe) {
                    Log.i(
                        "RideBossRapidoSpeed",
                        "[RAPIDO CONTEXT RECOVERED] activePkg=$activePkg; exact Rapido window/root is present"
                    )
                } else {
                    Log.w(
                        "RideBossRapidoSpeed",
                        "[RAPIDO CONTEXT BLOCKED] activePkg=$activePkg; no exact Rapido window/root present"
                    )
                }
                safe
            }
        } catch (e: Exception) {
            Log.w("RideBossRapidoSpeed", "[RAPIDO CONTEXT CHECK ERROR]", e)
            false
        }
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
    /** Resolve only the current visible Uber Driver application root. Never use the Rapido-only resolver. */
    private fun findUberRootNode(): AccessibilityNodeInfo? {
        try {
            val visibleWindows = windows.sortedByDescending { it.layer }
            val topApplicationLayer = visibleWindows.firstOrNull {
                it.type == AccessibilityWindowInfo.TYPE_APPLICATION
            }?.layer
            for (window in visibleWindows) {
                if (topApplicationLayer != null && window.layer < topApplicationLayer) break
                val candidate = window.root ?: continue
                if (candidate.packageName?.toString().equals(UBER_DRIVER_PACKAGE, ignoreCase = true)) {
                    return candidate
                }
                runCatching { candidate.recycle() }
            }
        } catch (_: Exception) {
        }

        return try {
            val active = rootInActiveWindow ?: return null
            if (active.packageName?.toString().equals(UBER_DRIVER_PACKAGE, ignoreCase = true)) {
                active
            } else {
                runCatching { active.recycle() }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun collectUberAccessibilityText(
        node: AccessibilityNodeInfo,
        output: MutableList<UberAccessibilityTextNode>,
        depth: Int = 0
    ) {
        if (depth > 22 || output.size >= 320) return
        val packageName = node.packageName?.toString().orEmpty()
        if (packageName.isNotBlank() && !packageName.equals(UBER_DRIVER_PACKAGE, ignoreCase = true)) return

        val bounds = android.graphics.Rect()
        runCatching { node.getBoundsInScreen(bounds) }
        val className = node.className?.toString().orEmpty()
        val text = node.text?.toString()?.trim().orEmpty()
        val description = node.contentDescription?.toString()?.trim().orEmpty()
        if (text.isNotEmpty()) {
            output += UberAccessibilityTextNode(text, className, bounds.top, bounds.bottom, node.isClickable)
        }
        if (description.isNotEmpty() && description != text) {
            output += UberAccessibilityTextNode(description, className, bounds.top, bounds.bottom, node.isClickable)
        }

        for (index in 0 until node.childCount) {
            val child = try { node.getChild(index) } catch (_: Exception) { null } ?: continue
            try {
                collectUberAccessibilityText(child, output, depth + 1)
            } finally {
                runCatching { child.recycle() }
            }
        }
    }

    private fun shouldRecordUberOffer(signature: String, nowElapsed: Long): Boolean =
        synchronized(uberHistoryCacheLock) {
            val expiry = nowElapsed - 90_000L
            val expired = recentUberHistorySignatures.filterValues { it < expiry }.keys.toList()
            expired.forEach(recentUberHistorySignatures::remove)
            val previous = recentUberHistorySignatures[signature]
            if (previous != null && nowElapsed - previous < 60_000L) {
                false
            } else {
                recentUberHistorySignatures[signature] = nowElapsed
                while (recentUberHistorySignatures.size > 32) {
                    val oldest = recentUberHistorySignatures.entries.firstOrNull()?.key ?: break
                    recentUberHistorySignatures.remove(oldest)
                }
                true
            }
        }

    /**
     * Read-only Uber offer history capture. It stores observed details only; it never evaluates
     * Rapido rules, invokes RideProcessingCoordinator, or taps Match/Accept/Reject.
     */
    private fun isUberLiveHistoryParked(): Boolean = true

    /**
     * Read-only Uber screenshot/OCR History capture. It never evaluates Rapido rules,
     * invokes RideProcessingCoordinator, or taps Match/Accept/Reject.
     */
    private fun queueUberHistoryObservation(uberWindowIdHint: Int) {
        if (isUberLiveHistoryParked()) {
            Log.i("RideBossUberHistory", "Observer blocked: Uber LIVE HISTORY is parked (Coming Soon).")
            return
        }
        if (!uberHistoryObservationActive.compareAndSet(false, true)) {
            Log.i("RideBossUberHistory", "Observer scan skipped: another scan is active")
            return
        }
        Log.i("RideBossUberHistory", "Observer scan started")
        serviceScope.launch {
            var root: AccessibilityNodeInfo? = null
            var capturedScreenshot: UberLiveScreenshotObserver.Captured? = null
            try {
                delay(45L)
                val config = RidePreferencesRepository(applicationContext).filterConfig.first()
                if (!config.uberEnabled) {
                    Log.i("RideBossUberHistory", "Stopped: Uber platform setting is OFF")
                    return@launch
                }

                root = findUberRootNode()
                if (root != null && !root!!.packageName?.toString().equals(UBER_DRIVER_PACKAGE, ignoreCase = true)) {
                    Log.i("RideBossUberHistory", "Resolved root package mismatch; using exact Uber event window")
                    runCatching { root!!.recycle() }
                    root = null
                }
                // The event itself came from the exact Uber package. On Android 14+, its window ID
                // lets us capture that Uber window even when getWindows().root is temporarily null.
                val uberWindowId = root?.windowId ?: uberWindowIdHint
                if (uberWindowId < 0) {
                    Log.i("RideBossUberHistory", "Stopped: invalid Uber event window id=$uberWindowIdHint")
                    return@launch
                }
                if (root == null) {
                    Log.i("RideBossUberHistory", "Uber root node unavailable; trying event window id=$uberWindowId")
                }

                val nodes = mutableListOf<UberAccessibilityTextNode>()
                root?.let { collectUberAccessibilityText(it, nodes) }
                val accessibilityOffer = UberLiveOfferParser.parse(nodes)
                if (accessibilityOffer != null) {
                    val elapsed = android.os.SystemClock.elapsedRealtime()
                    if (!shouldRecordUberOffer(accessibilityOffer.dedupeKey, elapsed)) {
                        Log.i("RideBossUberHistory", "Offer skipped by duplicate cooldown")
                        return@launch
                    }
                }

                // Capture only the exact Uber window on Android 14+, then run the Uber-specific OCR parser.
                capturedScreenshot = uberLiveScreenshotObserver.capture(this@RideAccessibilityService, uberWindowId)
                val offer = accessibilityOffer ?: capturedScreenshot?.offer
                if (offer == null) {
                    Log.i("RideBossUberHistory", "No verified Uber offer in accessibility or screenshot OCR")
                    return@launch
                }
                if (accessibilityOffer == null) {
                    val elapsed = android.os.SystemClock.elapsedRealtime()
                    if (!shouldRecordUberOffer(offer.dedupeKey, elapsed)) {
                        Log.i("RideBossUberHistory", "OCR offer skipped by duplicate cooldown")
                        return@launch
                    }
                }

                val now = System.currentTimeMillis()
                val date = Date(now)
                val dateString = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(date)
                val timeString = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(date)
                val reason = buildString {
                    append("Pickup ETA: ${offer.pickupEtaMinutes} min")
                    append(" â€¢ Drop ETA: ${offer.dropEtaMinutes} min")
                    offer.paymentMethod?.let { append(" â€¢ $it") }
                    offer.estimatedRupeesPerKm?.let {
                        append(" â€¢ â‚¹${String.format(Locale.US, "%.2f", it)}/km est.")
                    }
                    offer.vehicleCategory?.let { append(" â€¢ $it") }
                    append(" â€¢ Observed only; no Uber action taken.")
                }
                val suffix = Integer.toUnsignedString(offer.dedupeKey.hashCode(), 16)
                val historyId = "UBER_LIVE_${now}_$suffix"
                val screenshotRef = capturedScreenshot?.bitmap?.let { bitmap ->
                    RealOrderScreenshotManager.savePrivateHistoryScreenshot(
                        context = applicationContext,
                        bookingId = historyId,
                        platformName = "uber",
                        bitmap = bitmap
                    )
                }
                if (screenshotRef == null) {
                    Log.i("RideBossUberHistory", "Offer verified; screenshot unavailable, saving details only")
                }

                val entity = RideHistoryEntity(
                    id = historyId,
                    platform = "Uber",
                    dateString = dateString,
                    timeString = timeString,
                    fare = offer.fareRupees,
                    pickupDistance = offer.pickupDistanceKm,
                    pickupArea = offer.pickupAddress,
                    dropDistance = offer.dropDistanceKm,
                    dropArea = offer.dropAddress,
                    decision = "UBER_OBSERVED",
                    decisionReason = reason,
                    processingTimeMs = 0L,
                    screenshotRef = screenshotRef,
                    timestamp = now
                )
                RideBossDatabase.getInstance(applicationContext).rideHistoryDao().insertRide(entity)
                Log.i("RideBossUberHistory", "Uber offer observed and saved to History; no action taken")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("RideBossUberHistory", "Read-only Uber History observation failed: ${error.javaClass.simpleName}")
            } finally {
                capturedScreenshot?.bitmap?.let { bitmap ->
                    if (!bitmap.isRecycled) runCatching { bitmap.recycle() }
                }
                root?.let { runCatching { it.recycle() } }
                uberHistoryObservationActive.set(false)
            }
        }
    }
    /**
     * Fast root lookup for a real Rapido Accessibility event.
     * It reads only the event's own window root after checking that window is not
     * obscured by a higher application layer. Any uncertainty falls back to the
     * existing strict package-isolated window scan.
     */
    private fun findVerifiedRapidoRootFromEventSource(
        eventSource: AccessibilityNodeInfo?
    ): AccessibilityNodeInfo? {
        val source = eventSource ?: return null
        if (!source.packageName?.toString().equals(RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)) {
            return null
        }
        val sourceWindowId = source.windowId
        return try {
            val windowList = windows.sortedByDescending { it.layer }
            val topApplicationLayer = windowList.firstOrNull {
                it.type == AccessibilityWindowInfo.TYPE_APPLICATION
            }?.layer
            val sourceWindow = windowList.firstOrNull {
                it.id == sourceWindowId && it.type == AccessibilityWindowInfo.TYPE_APPLICATION
            } ?: return null

            if (topApplicationLayer != null && sourceWindow.layer < topApplicationLayer) {
                return null
            }

            val root = sourceWindow.root ?: return null
            if (root.windowId != sourceWindowId ||
                !root.packageName?.toString().equals(RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)
            ) return null

            root
        } catch (_: Exception) {
            null
        }
    }

    fun findPlatformRootNodeForPackage(targetPackage: String): AccessibilityNodeInfo? {
        // 1. Try window tree from getWindows()
        try {
            // Highest visible window first: a Rapido offer can float over Samsung Home,
            // while the Rapido activity window remains in the background.
            val windowList = windows.sortedByDescending { it.layer }
            val topApplicationLayer = windowList.firstOrNull {
                it.type == AccessibilityWindowInfo.TYPE_APPLICATION
            }?.layer
            for (window in windowList) {
                // Never read a background Rapido activity obscured by a different app.
                if (topApplicationLayer != null && window.layer < topApplicationLayer) break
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
        coordinatorOverride?.let {
            bindDriverReviewActions(it)
            return it
        }
        coordinator?.let {
            bindDriverReviewActions(it)
            return it
        }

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
        bindDriverReviewActions(newCoordinator)
        return newCoordinator
    }

    /**
     * A confirmation click always reacquires the exact foreground Rapido window.
     * The reviewed card is reparsed before dispatch and again on the executor's
     * bounded retry; stale detection-time AccessibilityNodeInfo is never reused.
     */
    private fun bindDriverReviewActions(target: RideProcessingCoordinator) {
        target.getOverlayManager().setDriverReviewActionHandler(
            onConfirm = { bookingId, requestedAction ->
                serviceScope.launch {
                    val adapter = offerDetector.getAdapterForPlatform(RidePlatform.RAPIDO) as? RapidoAdapter
                    val freshRoot = findPlatformRootNodeForPackage(RAPIDO_CAPTAIN_PACKAGE)
                    val parsedOffer = if (adapter != null && freshRoot != null &&
                        isRapidoForegroundForAutomation()
                    ) {
                        try { adapter.parseNodeHierarchy(freshRoot) } catch (_: Exception) { null }
                    } else {
                        null
                    }
                    val currentOffer = if (parsedOffer != null && freshRoot != null &&
                        hasStopBadgeOnVerifiedOffer(freshRoot)
                    ) {
                        parsedOffer.copy(isMultiStopOrder = true)
                    } else {
                        parsedOffer
                    }
                    val expectedWindowId = freshRoot?.windowId
                    val validateFreshRoot: (AccessibilityNodeInfo) -> Boolean = { candidate ->
                        candidate.packageName?.toString() == RAPIDO_CAPTAIN_PACKAGE &&
                            expectedWindowId != null && candidate.windowId == expectedWindowId &&
                            isRapidoForegroundForAutomation()
                    }

                    target.confirmDriverReviewedAction(
                        bookingId = bookingId,
                        requestedAction = requestedAction,
                        currentOffer = currentOffer,
                        freshRoot = freshRoot,
                        validateFreshRoot = validateFreshRoot
                    )
                }
            },
            onDismiss = { bookingId ->
                serviceScope.launch {
                    target.dismissPendingDriverReview(
                        bookingId,
                        "Driver dismissed the review or the review timed out"
                    )
                }
            }
        )
    }

    fun isDuplicateOffer(offer: RideRuleInput, now: Long = System.currentTimeMillis()): Boolean {
        // The live observation ID is unique to a visible card, not a fare/distance hash.
        // Type changes may be re-evaluated without repeatedly clicking the same card.
        val fallbackKey = listOf(
            offer.platform.name, offer.fareInRupees.toString(),
            offer.pickupDistanceKm?.toString(), offer.dropDistanceKm?.toString(),
            offer.pickupArea.trim().lowercase(), offer.dropArea.trim().lowercase()
        ).joinToString("|")
        val signature = "${offer.bookingId ?: fallbackKey}|${offer.isBundleOrder}|${offer.isMultiStopOrder}"
        synchronized(cacheLock) {
            val iterator = recentOffersCache.entries.iterator()
            while (iterator.hasNext()) {
                if (now - iterator.next().value > 60_000L) iterator.remove()
            }
            val lastTime = recentOffersCache[signature]
            if (lastTime != null && now - lastTime < DUPLICATE_COOLDOWN_MS) {
                reportDetectionState("RAPIDO_DUPLICATE_SUPPRESSED_SERVICE")
                return true
            }
            recentOffersCache[signature] = now
            return false
        }
    }

    private fun clearPendingEventSource() {
        synchronized(pendingEventLock) {
            pendingEventSource?.let { source -> runCatching { source.recycle() } }
            pendingEventSource = null
        }
    }

    fun clearDuplicateCache() {
        synchronized(cacheLock) {
            recentOffersCache.clear()
        }
        liveOfferIdentity.onOfferAbsent()
    }

    fun clearDuplicateCacheForTesting() {
        clearDuplicateCache()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        RapidoStageOneTelemetry.initialize(applicationContext)
        // Initialize the device-local Lifetime Collector repository before Rapido events are observed.
        MonthlyAreaCollectorRepository.getInstance(applicationContext)
        isServiceConnected = true
        serviceInstanceRef = WeakReference(this)
        RideOverlayManager.getInstance().attachContext(applicationContext)

        // TTS is warmed up outside the offer-detection worker; voice is strictly opt-in.
        serviceScope.launch {
            try {
                val voicePreferences = RidePreferencesRepository(applicationContext)
                if (voicePreferences.acceptedOrderVoiceEnabled.first()) {
                    AcceptedOrderVoiceAnnouncer.prepare(
                        applicationContext,
                        voicePreferences.acceptedOrderVoiceLanguage.first()
                    )
                }
            } catch (error: Exception) {
                Log.w("RideBossAcceptedVoice", "Could not prepare accepted-order voice.", error)
            }
        }

        val info = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                    AccessibilityEvent.TYPE_WINDOWS_CHANGED or
                    AccessibilityEvent.TYPE_VIEW_CLICKED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or
                    AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                    AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            packageNames = ACCESSIBILITY_EVENT_PACKAGES.toTypedArray()
            // Experiment: lower event coalescing delay, not click delay or a 1ms acceptance guarantee.
            notificationTimeout = 1
        }
        serviceInfo = info
        coordinator?.clearPopupPause()
        RideRuntime.health.accessibility(true)
        getCoordinator()
        requestJob?.cancel()
        requestJob = serviceScope.launch {
            RidePreferencesRepository(applicationContext).isRideBossRunning
                .recoverRuntimeFlow { RideRuntime.health.recovering() }
                .collect {
                    RideRuntime.health.request(it)
                    RidePreferencesRepository.isRideBossRunningFast = it
                    if (it) {
                        // Do not wait for the 10-second watchdog tick to prove readiness.
                        // The watchdog remains as a recovery fallback; startup gets an immediate real probe.
                        RideRuntime.health.probe(getCoordinator().isRuntimeReady())
                    } else {
                        workerJob?.cancel()
                        currentCoordinatorCleanup(source = "automation_off")
                    }
                }
        }
        watchdogJob?.cancel()
        watchdogJob = serviceScope.launch {
            while (isActive) {
                if (RideRuntime.health.requested) {
                    // Probe the Android service connection, not the foreground app's order count.
                    // No events is normal when the driver is idle.
                    try {
                        val component = android.content.ComponentName(this@RideAccessibilityService, RideAccessibilityService::class.java)
                        val enabled = android.provider.Settings.Secure.getString(contentResolver,
                            android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                            ?.split(':')?.any {
                                it == component.flattenToString() || it == component.flattenToShortString()
                            } == true
                        if (!enabled) {
                            isServiceConnected = false
                            RideRuntime.health.accessibility(false)
                            workerJob?.cancel()
                        } else {
                            // Refresh event subscription after an interruption where still bound.
                            serviceInfo = info
                            windows
                            isServiceConnected = true
                            RideRuntime.health.accessibility(true)
                            if (RideRuntime.health.isWorkerStale()) {
                                RideRuntime.health.recovering()
                                workerJob?.cancel()
                                // Never clear busy while a non-cooperative Android call is still running.
                            } else {
                                RideRuntime.health.probe(getCoordinator().isRuntimeReady())
                            }
                            val now = android.os.SystemClock.elapsedRealtime()
                            if (!RideBossForegroundService.isRunning && now - lastServiceRestart >= 30_000L) {
                                lastServiceRestart = now
                                RideBossForegroundService.startMonitoring(applicationContext)
                            }
                        }
                    } catch (e: Exception) {
                        RideRuntime.health.recovering()
                        Log.w("RideBossRuntime", "Service probe failed", e)
                    }
                    RideRuntime.health.tick()
                }
                delay(10_000L)
            }
        }
    }

    private fun currentCoordinatorCleanup(source: String = "service_cleanup") {
        clearPendingEventSource()
        coordinator?.clearPopupPause(source = source)
        clearDuplicateCache()
    }

    /**
     * Detect a visible multi-stop marker only in the currently selected Rapido offer card.
     * Never inspect an unrelated app, and never treat matching address fragments as markers.
     * If multiple Accept cards share an ancestor, fail closed rather than label the wrong ride.
     */
    private fun hasStopBadgeOnVerifiedOffer(root: AccessibilityNodeInfo): Boolean {
        // Cheap native text lookup: ordinary single-stop-free offers keep the fast accept path.
        val stopCandidates = try { root.findAccessibilityNodeInfosByText("Stop") } catch (_: Exception) { null }
        if (stopCandidates.isNullOrEmpty() || stopCandidates.none {
                isStopCountBadgeText(it.text?.toString().orEmpty()) ||
                    isStopCountBadgeText(it.contentDescription?.toString().orEmpty())
            }) return false
        val accept = stopMarkerAcceptFinder.findAcceptNode(root) ?: return false
        var ancestor = accept.parent
        var ancestorDepth = 0
        while (ancestor != null && ancestorDepth < 8) {
            val labels = mutableListOf<String>()
            var visited = 0
            fun collect(node: AccessibilityNodeInfo, depth: Int) {
                if (depth > 7 || visited++ >= 120) return
                val nodeText = node.text?.toString()?.trim().orEmpty()
                val description = node.contentDescription?.toString()?.trim().orEmpty()
                if (nodeText.isNotEmpty()) labels.add(nodeText)
                if (description.isNotEmpty() && description != nodeText) labels.add(description)
                for (i in 0 until node.childCount) {
                    val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
                    collect(child, depth + 1)
                }
            }
            collect(ancestor, 0)
            if (labels.count { it.equals("Accept", ignoreCase = true) } > 1) return false
            if (labels.any { isStopCountBadgeText(it) }) return true
            ancestor = ancestor.parent
            ancestorDepth++
        }
        return false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val callbackUptimeMs = android.os.SystemClock.uptimeMillis()
        val eventUptimeMs = event.eventTime.takeIf { it > 0L }
        val pkg = event.packageName?.toString()
        // Uber is observed independently, even while Ride Boss automation is OFF.
        // This branch returns before any Rapido coordinator, rule-engine, collector or action code.
        if (pkg.equals(UBER_DRIVER_PACKAGE, ignoreCase = true)) {
            Log.i("RideBossUberHistory", "Uber LIVE HISTORY is parked â€” Coming Soon. Event ignored.")
            return
        }
        val isRapidoEvent = pkg.equals(RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)
        val isWindowTransition = event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        // Other packages cannot provide ride data. Samsung Home/System UI transitions may
        // only trigger a rescan of a currently visible, exact-package Rapido offer window.
        if (!isRapidoEvent && (!isWindowTransition || pkg !in FLOATING_WINDOW_EVENT_PACKAGES)) return

        // Queue read-only locality capture for Rapido events in either automation state.
        // Screenshot/OCR runs asynchronously, outside the ride action executor.
        if (isRapidoEvent) {
            queueLocalAreaCollectionScan()
        }

        // 0. Strict OFF gate: saved intent AND the foreground runtime must both be active.
        // Never parse, queue, record runtime activity, write History, or click while Ride Boss is OFF.
        val requestedRunning = RideRuntime.health.requested && RidePreferencesRepository.isRideBossRunningFast
        val foregroundRunning = RideBossForegroundService.isRunning
        if (!requestedRunning || !foregroundRunning) {
            if (isRapidoEvent) queueAutomationOffHistoryScan()
            getCoordinator().clearPopupPause(source = "automation_off_event")
            clearDuplicateCache()
            return
        }
        if (!isRapidoEvent) {
            // Do not inspect launcher/system UI nodes or accept an obscured Rapido window.
            if (findPlatformRootNodeForPackage(RAPIDO_CAPTAIN_PACKAGE) == null) return
            reportDetectionState("RAPIDO_FLOATING_WINDOW_TRANSITION")
        }
        RideRuntime.health.event()
        RapidoStageOneTelemetry.recordEventCallback()
        reportDetectionState("RAPIDO_EVENT_RECEIVED")

        // 1. Gating: 5-minute popup pause check
        val currentCoordinator = getCoordinator()
        if (currentCoordinator.isPopupPauseActive()) {
            reportDetectionState("OFFER_SCAN_PAUSED_BY_POPUP")
            return
        }

        // 2. Never process events from Ride Boss itself
        if (isRideBossPackage(pkg)) return

        // 3. Ensure the exact Rapido Captain package has the only registered live adapter.
        val liveAdapter = offerDetector.getAdapterForPackage(RAPIDO_CAPTAIN_PACKAGE) ?: return
        if (liveAdapter.platform != RidePlatform.RAPIDO) return

        // 4. Single-flight processing: coalesced background execution.
        // Copy only the latest event source; the worker refreshes it before any read and
        // falls back to the currently verified full Rapido root if it is incomplete/stale.
        val eventSourceCopy = if (isRapidoEvent) {
            try { event.source?.let { AccessibilityNodeInfo.obtain(it) } } catch (_: Exception) { null }
        } else null
        pendingPackageName = RAPIDO_CAPTAIN_PACKAGE
        val shouldStartWorker = synchronized(pendingEventLock) {
            val previousSource = pendingEventSource
            pendingEventSource = eventSourceCopy
            if (previousSource != null && previousSource !== eventSourceCopy) {
                runCatching { previousSource.recycle() }
            }
            pendingEventUptimeMs = eventUptimeMs
            pendingCallbackUptimeMs = callbackUptimeMs
            pendingScheduledUptimeMs = android.os.SystemClock.uptimeMillis()
            isProcessingJobActive.compareAndSet(false, true)
        }
        if (shouldStartWorker) {
            // First relevant event starts processing immediately on background serviceScope
            workerJob = serviceScope.launch {
                processAccessibilityQueue(currentCoordinator)
            }
        } else {
            // Coalesced callbacks request a later fresh read; they are not fabricated click attempts.
            RapidoStageOneTelemetry.recordCoalescedRead()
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
                    RideRuntime.health.processingStarted()
                    // Snapshot both timestamps together. A callback arriving during this
                    // read may replace the pending pair for the next coalesced pass.
                    val readInput = synchronized(pendingEventLock) {
                        val times = Triple(pendingEventUptimeMs, pendingCallbackUptimeMs, pendingScheduledUptimeMs)
                        val source = pendingEventSource
                        pendingEventSource = null
                        times to source
                    }
                    val stageOneAttemptId = RapidoStageOneTelemetry.beginRead(
                        readInput.first.first,
                        readInput.first.second,
                        readInput.first.third
                    )
                    var readOutcome = "READ_COMPLETE"
                    try {
                        withTimeout(RuntimeHealthMonitor.WORKER_DEADLINE_MS) {
                            processPlatformHierarchy(
                                targetPkg,
                                coordinator,
                                stageOneAttemptId,
                                readInput.second
                            )
                        }
                    } catch (e: TimeoutCancellationException) {
                        readOutcome = "TIMEOUT"
                        throw e
                    } catch (e: CancellationException) {
                        readOutcome = "CANCELLED"
                        throw e
                    } catch (e: Exception) {
                        readOutcome = "ERROR"
                        throw e
                    } finally {
                        RapidoStageOneTelemetry.finishRead(stageOneAttemptId, readOutcome)
                        RideRuntime.health.processingEnded()
                        readInput.second?.let { source -> runCatching { source.recycle() } }
                    }
                }

                // Check if an event arrived while we were processing
                shouldRun = isRecheckPending.getAndSet(false)
            }
        } catch (e: TimeoutCancellationException) {
            RideRuntime.health.recovering()
            Log.w("RideBossRuntime", "Offer deadline exceeded; worker released", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RideRuntime.health.recovering()
            Log.e("RideAccessibilityService", "Error during accessibility queue processing", e)
        } finally {
            isProcessingJobActive.set(false)
            // Handle edge-case race where an event arrived right before isProcessingJobActive was reset
            if (RideRuntime.health.requested && currentCoroutineContext().isActive &&
                isRecheckPending.get() && isProcessingJobActive.compareAndSet(false, true)) {
                workerJob = serviceScope.launch {
                    processAccessibilityQueue(coordinator)
                }
            }
        }
    }

    /**
     * Inspects the platform window hierarchy on the background thread and forwards any verified offer
     * to the RideProcessingCoordinator.
     */
    private suspend fun processPlatformHierarchy(
        targetPackage: String,
        coordinator: RideProcessingCoordinator,
        stageOneAttemptId: Long?,
        eventSource: AccessibilityNodeInfo? = null
    ) {
        currentCoroutineContext().ensureActive()
        if (!RideRuntime.health.requested || !RidePreferencesRepository.isRideBossRunningFast || !RideBossForegroundService.isRunning) return
        if (!coordinator.isRuntimeReady()) {
            reportDetectionState("OFFER_SCAN_WAITING_FOR_RULES")
            RapidoStageOneTelemetry.markReadOutcome(stageOneAttemptId, "WAITING_FOR_RULES")
            return
        }

        // Defense in depth: the live worker is Rapido-only, regardless of any future UI/model changes.
        if (!targetPackage.equals(RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)) return
        val matchingAdapter = offerDetector.getAdapterForPackage(targetPackage) as? RapidoAdapter ?: return
        if (matchingAdapter.platform != RidePlatform.RAPIDO) return

        // If Rapido is disabled, do not parse, capture screenshots, write History, or act.
        val filterConfig = coordinator.getActiveFilterConfig()
        if (!filterConfig.rapidoEnabled) {
            Log.d("RideAccessibilityService", "Rapido disabled; exiting before inspection.")
            RapidoStageOneTelemetry.markReadOutcome(stageOneAttemptId, "RAPIDO_DISABLED")
            return
        }

        // Resolve the event's own Rapido window first without reading unrelated window roots.
        // The helper proves the window is the top visible application layer; all uncertainty
        // falls back to the established strict full-window resolver.
        var platformRootNode = findVerifiedRapidoRootFromEventSource(eventSource)
        if (platformRootNode != null) {
            reportDetectionState("RAPIDO_EVENT_SOURCE_WINDOW_ROOT_USED")
        } else {
            platformRootNode = findPlatformRootNodeForPackage(RAPIDO_CAPTAIN_PACKAGE)
        }
        if (platformRootNode == null) {
            reportDetectionState("RAPIDO_WINDOW_ROOT_UNAVAILABLE")
            for (waitMs in longArrayOf(25L, 60L, 120L)) {
                delay(waitMs)
                currentCoroutineContext().ensureActive()
                if (!RideRuntime.health.requested || !RidePreferencesRepository.isRideBossRunningFast ||
                    !RideBossForegroundService.isRunning) return
                platformRootNode = findPlatformRootNodeForPackage(RAPIDO_CAPTAIN_PACKAGE)
                if (platformRootNode != null) break
            }
        }
        var verifiedRoot = platformRootNode ?: run {
            reportDetectionState("RAPIDO_RETRY_EXHAUSTED_ROOT")
            RapidoStageOneTelemetry.markReadOutcome(stageOneAttemptId, "ROOT_UNAVAILABLE")
            return
        }
        if (!verifiedRoot.packageName?.toString().equals(RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)) {
            RapidoStageOneTelemetry.markReadOutcome(stageOneAttemptId, "ROOT_PACKAGE_MISMATCH")
            return
        }
        RapidoStageOneTelemetry.recordWindowRootAcquired(stageOneAttemptId)

        if (coordinator.hasPendingConfirmations()) coordinator.checkPendingConfirmations(verifiedRoot)

        // Event Source First: try the changed node and a few of its current ancestors.
        // Every candidate is refreshed and constrained to the already-verified Rapido window.
        // A complete, matching offer can proceed without parsing the entire window hierarchy.
        var parsedSnapshot: com.example.platform.RapidoOfferSnapshot? = null
        // Keep only a fixed, non-sensitive parser stage; never retain visible Rapido text.
        var lastParserFailureStage = "PARSER_RETURNED_NULL"
        val recordParserFailure: (String) -> Unit = { stage ->
            lastParserFailureStage = stage
        }
        var sourceCandidate = eventSource
        var sourceDepth = 0
        while (sourceCandidate != null && sourceDepth <= 6 && parsedSnapshot == null) {
            val candidate = sourceCandidate
            val candidateIsRapido = candidate.packageName?.toString()
                .equals(RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)
            val candidateIsCurrentWindow = candidate.windowId == verifiedRoot.windowId
            val candidateIsFresh = candidateIsRapido && candidateIsCurrentWindow &&
                runCatching { candidate.refresh() }.getOrDefault(false)
            if (candidateIsFresh) {
                val sourceSnapshot = matchingAdapter.parseOfferSnapshotFromSubtree(
                    candidate,
                    verifiedRoot,
                    onFailureStage = recordParserFailure
                )
                val sourceOffer = sourceSnapshot?.offer
                if (sourceSnapshot != null && sourceOffer != null &&
                    !com.example.rules.RideRuleEngine.isLiveOfferIncomplete(sourceOffer, filterConfig)
                ) {
                    parsedSnapshot = sourceSnapshot
                    RapidoStageOneTelemetry.recordParseSource(stageOneAttemptId, "EVENT_SOURCE_SUBTREE")
                    reportDetectionState("RAPIDO_EVENT_SOURCE_SNAPSHOT_USED")
                }
            }
            if (parsedSnapshot != null) break
            sourceCandidate = try { candidate.parent } catch (_: Exception) { null }
            sourceDepth++
        }

        // Full verified-window parse is the safe fallback for null, partial or stale event sources.
        if (parsedSnapshot == null) {
            parsedSnapshot = matchingAdapter.parseOfferSnapshot(
                verifiedRoot,
                onFailureStage = recordParserFailure
            )
            RapidoStageOneTelemetry.recordParseSource(
                stageOneAttemptId,
                if (eventSource != null) "FULL_WINDOW_SOURCE_FALLBACK" else "FULL_WINDOW_NO_EVENT_SOURCE"
            )
            if (eventSource != null) reportDetectionState("RAPIDO_EVENT_SOURCE_FALLBACK_TO_WINDOW")
        }
        var detectedOffer = parsedSnapshot?.offer
        if (detectedOffer == null) reportDetectionState("RAPIDO_ROOT_PRESENT_OFFER_NOT_PARSED")
        else if (com.example.rules.RideRuleEngine.isLiveOfferIncomplete(detectedOffer, filterConfig)) {
            reportDetectionState("RAPIDO_OFFER_INCOMPLETE")
        }

        // Bounded 35 + 75 + 150 ms retries only for missing or incomplete card data.
        // Fully parsed offers bypass this loop and continue to Accept without delay.
        for (waitMs in longArrayOf(35L, 75L, 150L)) {
            if (detectedOffer != null &&
                !com.example.rules.RideRuleEngine.isLiveOfferIncomplete(detectedOffer, filterConfig)) break
            reportDetectionState("RAPIDO_OFFER_RETRY_STARTED")
            delay(waitMs)
            currentCoroutineContext().ensureActive()
            if (!RideRuntime.health.requested || !RidePreferencesRepository.isRideBossRunningFast ||
                !RideBossForegroundService.isRunning) return
            val freshRoot = findPlatformRootNodeForPackage(RAPIDO_CAPTAIN_PACKAGE)
            if (!freshRoot?.packageName?.toString().equals(RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)) continue
            verifiedRoot = freshRoot!!
            parsedSnapshot = matchingAdapter.parseOfferSnapshot(
                verifiedRoot,
                onFailureStage = recordParserFailure
            )
            RapidoStageOneTelemetry.recordParseSource(stageOneAttemptId, "FULL_WINDOW_RETRY")
            detectedOffer = parsedSnapshot?.offer
        }
        if (detectedOffer == null) {
            reportDetectionState("RAPIDO_RETRY_EXHAUSTED_PARSER")
            RapidoStageOneTelemetry.markReadOutcome(
                stageOneAttemptId,
                "PARSE_${lastParserFailureStage}"
            )
            // Only clear a visible-card identity when no Accept action remains in this root.
            if (stopMarkerAcceptFinder.findAcceptNode(verifiedRoot) == null) clearDuplicateCache()
            return
        }
        if (com.example.rules.RideRuleEngine.isLiveOfferIncomplete(detectedOffer, filterConfig)) {
            reportDetectionState("RAPIDO_RETRY_EXHAUSTED_INCOMPLETE")
            RapidoStageOneTelemetry.markReadOutcome(stageOneAttemptId, "OFFER_INCOMPLETE")
            return
        }
        RapidoStageOneTelemetry.recordOfferParsed(stageOneAttemptId)

        if (detectedOffer.platform == RidePlatform.RAPIDO) {
            // Re-check after parsing: an OFF action can happen while the hierarchy is being inspected.
            if (!RideRuntime.health.requested || !RidePreferencesRepository.isRideBossRunningFast || !RideBossForegroundService.isRunning) return
            // Classify standalone 1 Stop / 2 Stops / higher-stop labels independently.
            // Genuine Bundle offers can also be Multi-Stop; do not overwrite isBundleOrder.
            // Keep the verified floating-window gate and the Accept executor untouched.
            val parsedWithStop = if (hasStopBadgeOnVerifiedOffer(verifiedRoot)) {
                reportDetectionState("RAPIDO_STOP_OFFER_CLASSIFIED")
                detectedOffer.copy(isMultiStopOrder = true)
            } else detectedOffer
            val classifiedOffer = liveOfferIdentity.observe(parsedWithStop, verifiedRoot.windowId)
            val isDuplicate = isDuplicateOffer(classifiedOffer)
            if (!isDuplicate) {
                reportDetectionState("RAPIDO_VERIFIED_OFFER_FORWARDED")
                val bookingId = classifiedOffer.bookingId ?: "RP_${System.currentTimeMillis()}"

                // Collector OCR is queued independently and never awaited by the live action path.
                // It uses a separate read-only worker for Pickup/Drop locality capture.
                RapidoStageOneTelemetry.markReadOutcome(stageOneAttemptId, "OFFER_FORWARDED")
                val actionSnapshot = parsedSnapshot?.copy(offer = classifiedOffer)
                val processed = coordinator.processOffer(
                    offer = classifiedOffer,
                    rootNode = verifiedRoot,
                    liveRuntime = true,
                    stageOneAttemptId = stageOneAttemptId,
                    rapidoOfferSnapshot = actionSnapshot
                )


                // 2. Offload non-critical screenshot capture asynchronously off the accept critical path
                serviceScope.launch(Dispatchers.IO) {
                    // Last-moment privacy gate: never capture if the driver switched away from Rapido.
                    if (isRapidoForegroundForAutomation()) {
                        RealOrderScreenshotManager.captureScreenshot(
                            service = this@RideAccessibilityService,
                            bookingId = bookingId,
                            platformName = RidePlatform.RAPIDO.name
                        )
                    }
                }
            } else {
                reportDetectionState("RAPIDO_VERIFIED_OFFER_DUPLICATE")
                RapidoStageOneTelemetry.markReadOutcome(stageOneAttemptId, "DUPLICATE_SUPPRESSED")
            }
        }
    }

    /**
     * Device-local live OCR scan. It runs independently of Ride Boss automation state.
     * The Rapido window is verified first; screenshot/OCR work is performed on this separate
     * worker and never touches the live offer queue, coordinator or action executor.
     */
    /**
     * Device-local live OCR scan. It runs independently of Ride Boss automation state.
     * Screenshot/OCR work is performed on a separate worker and never touches the live
     * offer queue, coordinator or action executor.
     */
    private fun shouldRecordOffModeHistory(signature: String, nowElapsedMs: Long): Boolean =
        synchronized(offModeHistoryCacheLock) {
            val expiredBefore = nowElapsedMs - 900_000L
            val expired = recentOffModeHistorySignatures.filterValues { it < expiredBefore }.keys.toList()
            expired.forEach(recentOffModeHistorySignatures::remove)
            val previous = recentOffModeHistorySignatures[signature]
            if (previous != null && nowElapsedMs - previous < 600_000L) {
                false
            } else {
                recentOffModeHistorySignatures[signature] = nowElapsedMs
                while (recentOffModeHistorySignatures.size > 64) {
                    val oldest = recentOffModeHistorySignatures.entries.firstOrNull()?.key ?: break
                    recentOffModeHistorySignatures.remove(oldest)
                }
                true
            }
        }

    /**
     * History remains ON while Ride Boss Automation is OFF. This worker parses only a
     * verified Rapido offer card and writes an IGNORED History row; it never evaluates rules,
     * opens a popup, calls an action executor, or taps Accept/Reject.
     */
    private fun queueAutomationOffHistoryScan() {
        if (!offModeHistoryScanActive.compareAndSet(false, true)) return
        serviceScope.launch(Dispatchers.IO) {
            var root: AccessibilityNodeInfo? = null
            try {
                kotlinx.coroutines.delay(45L)
                root = findPlatformRootNodeForPackage(RAPIDO_CAPTAIN_PACKAGE)
                if (root == null ||
                    !root?.packageName?.toString().equals(RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)
                ) return@launch

                val adapter = offerDetector.getAdapterForPackage(RAPIDO_CAPTAIN_PACKAGE) as? RapidoAdapter
                    ?: return@launch
                if (adapter.platform != RidePlatform.RAPIDO) return@launch
                val parsedOffer = try { adapter.parseNodeHierarchy(root) } catch (_: Exception) { null }
                    ?: return@launch
                if (parsedOffer.platform != RidePlatform.RAPIDO) return@launch

                val signature = parsedOffer.bookingId?.takeIf { it.isNotBlank() } ?: listOf(
                    parsedOffer.fareInRupees.toString(),
                    parsedOffer.pickupArea.trim().lowercase(Locale.ROOT),
                    parsedOffer.dropArea.trim().lowercase(Locale.ROOT),
                    parsedOffer.pickupDistanceKm?.toString().orEmpty(),
                    parsedOffer.dropDistanceKm?.toString().orEmpty()
                ).joinToString("|")
                val nowElapsed = android.os.SystemClock.elapsedRealtime()
                if (!shouldRecordOffModeHistory(signature, nowElapsed)) return@launch

                val nowWall = System.currentTimeMillis()
                // Use a passive-only ID so an OFF observation can never replace an existing
                // automated History row that shares the Rapido booking ID.
                val historyOffer = parsedOffer.copy(
                    bookingId = "OFF_PASSIVE_${nowWall}_${Integer.toUnsignedString(signature.hashCode(), 16)}"
                )
                val historyHook = RideHistoryHook(
                    RideHistoryRepository(RideBossDatabase.getInstance(applicationContext).rideHistoryDao())
                )
                historyHook.recordEvaluatedRide(
                    input = historyOffer,
                    result = com.example.model.RideRuleResult(
                        decision = com.example.model.RuleDecision.IGNORE,
                        reason = "Ride Boss Automation is OFF. Order saved to History. No automatic action taken.",
                        appliedRule = "AUTOMATION_OFF_HISTORY",
                        processingTimeMs = 0L
                    ),
                    actionExecuted = false,
                    truthfulDecision = "IGNORED",
                    latencyMs = 0L,
                    clicksCount = 0
                )
                Log.i("RideBossHistory", "Rapido offer passively saved while Ride Boss Automation is OFF")
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("RideBossHistory", "Automation-OFF History observation failed: ${error.javaClass.simpleName}")
            } finally {
                root?.let { runCatching { it.recycle() } }
                offModeHistoryScanActive.set(false)
            }
        }
    }

    private fun queueLocalAreaCollectionScan() {
        val repository = MonthlyAreaCollectorRepository.getInstance(applicationContext)
        val now = android.os.SystemClock.elapsedRealtime()
        val previous = lastAreaCollectorScanUptime.get()
        if (now - previous < AREA_COLLECTOR_MIN_INTERVAL_MS ||
            !lastAreaCollectorScanUptime.compareAndSet(previous, now) ||
            !areaCollectorScanActive.compareAndSet(false, true)
        ) return

        serviceScope.launch(Dispatchers.Default) {
            var rootToRecycle: AccessibilityNodeInfo? = null
            try {
                val root = findPlatformRootNodeForPackage(RAPIDO_CAPTAIN_PACKAGE)
                rootToRecycle = root
                if (root == null ||
                    !root.packageName?.toString().equals(RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)
                ) {
                    return@launch
                }

                val outcome = liveScreenshotAreaCollector.captureTopCard(
                    service = this@RideAccessibilityService,
                    rapidoWindowId = root.windowId
                )
                reportDetectionState("RAPIDO_AREA_COLLECTOR_${outcome.status}")

                // Re-check that the same Rapido window is still visible after OCR.
                // Only parser-approved Pickup/Drop title fields can reach the database.
                val freshRoot = findPlatformRootNodeForPackage(RAPIDO_CAPTAIN_PACKAGE)
                val sameRapidoWindowVisible = freshRoot?.let { visibleRoot ->
                    visibleRoot.packageName?.toString().equals(RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true) &&
                        visibleRoot.windowId == root.windowId
                } == true
                freshRoot?.let { runCatching { it.recycle() } }

                if (outcome.isSuccess && sameRapidoWindowVisible) {
                    repository.recordTitles(outcome.pickupTitle, outcome.dropTitle)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // Never log OCR text, locality names, customer details or addresses.
                Log.w("RideBossAreaCollector", "Read-only locality scan failed: ${error.javaClass.simpleName}")
            } finally {
                rootToRecycle?.let { runCatching { it.recycle() } }
                areaCollectorScanActive.set(false)
            }
        }
    }
    private fun extractNodeTexts(node: AccessibilityNodeInfo?, targetPackage: String, output: MutableList<String>) {
        if (node == null) return
        if (!targetPackage.equals(RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)) return
        val nodePkg = node.packageName?.toString() ?: ""
        if (nodePkg.isNotEmpty() && !nodePkg.equals(RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)) {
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
        RideRuntime.health.interrupted()
        workerJob?.cancel()
        currentCoordinatorCleanup()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        clearPendingEventSource()
        coordinator?.getOverlayManager()?.setDriverReviewActionHandler(null, null)
        isServiceConnected = false
        RideRuntime.health.accessibility(false)
        watchdogJob?.cancel()
        requestJob?.cancel()
        workerJob?.cancel()
        currentCoordinatorCleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        clearPendingEventSource()
        coordinator?.getOverlayManager()?.setDriverReviewActionHandler(null, null)
        if (uberLiveScreenshotObserverDelegate.isInitialized()) {
            uberLiveScreenshotObserver.close()
        }
        if (liveScreenshotAreaCollectorDelegate.isInitialized()) {
            liveScreenshotAreaCollector.close()
        }
        AcceptedOrderVoiceAnnouncer.shutdown()
        serviceScope.cancel()
        super.onDestroy()
        isServiceConnected = false
        RideRuntime.health.accessibility(false)
        serviceInstanceRef = null
        coordinatorOverride = null
        coordinator?.clearPopupPause()
        coordinator?.close()
        clearDuplicateCache()
        isProcessingJobActive.set(false)
        isRecheckPending.set(false)
        pendingPackageName = null
    }
}
