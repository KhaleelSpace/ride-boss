package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.database.RideBossDatabase
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.network.NetworkClient
import com.example.network.SessionManager
import com.example.platform.RideOfferDetector
import com.example.platform.DefaultRapidoActionExecutor
import com.example.platform.RapidoAdapter
import com.example.repository.AreaRepository
import com.example.repository.AuthRepository
import com.example.repository.RideHistoryRepository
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
import java.lang.ref.WeakReference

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

        // Production accessibility is intentionally restricted to the Rapido Captain app only.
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
        // Never dispatch a gesture if the foreground app is not exactly Rapido Captain.
        if (!isRapidoForegroundForAutomation()) return false
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.N) return false
        val path = android.graphics.Path().apply { moveTo(x, y) }
        val stroke = android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 50)
        val gesture = android.accessibilityservice.GestureDescription.Builder().addStroke(stroke).build()
        var result = false
        val latch = java.util.concurrent.CountDownLatch(1)
        val dispatched = try {
            dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: android.accessibilityservice.GestureDescription?) {
                    result = true
                    latch.countDown()
                }
                override fun onCancelled(gestureDescription: android.accessibilityservice.GestureDescription?) {
                    result = false
                    latch.countDown()
                }
            }, null)
        } catch (_: Exception) {
            false
        }
        if (!dispatched) return false
        try {
            latch.await(500, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {}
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
        isServiceConnected = true
        serviceInstanceRef = WeakReference(this)
        RideOverlayManager.getInstance().attachContext(applicationContext)

        val info = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                    AccessibilityEvent.TYPE_WINDOWS_CHANGED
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
                        currentCoordinatorCleanup()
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

    private fun currentCoordinatorCleanup() {
        coordinator?.clearPopupPause()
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
        val isRapidoEvent = pkg.equals(RAPIDO_CAPTAIN_PACKAGE, ignoreCase = true)
        val isWindowTransition = event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        // Other packages cannot provide ride data. Samsung Home/System UI transitions may
        // only trigger a rescan of a currently visible, exact-package Rapido offer window.
        if (!isRapidoEvent && (!isWindowTransition || pkg !in FLOATING_WINDOW_EVENT_PACKAGES)) return

        // 0. Strict OFF gate: saved intent AND the foreground runtime must both be active.
        // Never parse, queue, record runtime activity, write History, or click while Ride Boss is OFF.
        val requestedRunning = RideRuntime.health.requested && RidePreferencesRepository.isRideBossRunningFast
        val foregroundRunning = RideBossForegroundService.isRunning
        if (!requestedRunning || !foregroundRunning) {
            getCoordinator().clearPopupPause()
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

        // 4. Single-flight processing: coalesced background execution
        pendingPackageName = RAPIDO_CAPTAIN_PACKAGE
        val shouldStartWorker = synchronized(pendingEventLock) {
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
                    val eventTimes = synchronized(pendingEventLock) {
                        Triple(pendingEventUptimeMs, pendingCallbackUptimeMs, pendingScheduledUptimeMs)
                    }
                    val stageOneAttemptId = RapidoStageOneTelemetry.beginRead(
                        eventTimes.first,
                        eventTimes.second,
                        eventTimes.third
                    )
                    var readOutcome = "READ_COMPLETE"
                    try {
                        withTimeout(RuntimeHealthMonitor.WORKER_DEADLINE_MS) {
                            processPlatformHierarchy(targetPkg, coordinator, stageOneAttemptId)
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
        stageOneAttemptId: Long?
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
        val matchingAdapter = offerDetector.getAdapterForPackage(targetPackage) ?: return
        if (matchingAdapter.platform != RidePlatform.RAPIDO) return

        // If Rapido is disabled, do not parse, capture screenshots, write History, or act.
        val filterConfig = coordinator.getActiveFilterConfig()
        if (!filterConfig.rapidoEnabled) {
            Log.d("RideAccessibilityService", "Rapido disabled; exiting before inspection.")
            RapidoStageOneTelemetry.markReadOutcome(stageOneAttemptId, "RAPIDO_DISABLED")
            return
        }

        // Resolve a fresh exact-package Rapido window. Only failed reads wait for retries.
        var platformRootNode = findPlatformRootNodeForPackage(RAPIDO_CAPTAIN_PACKAGE)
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

        var detectedOffer = matchingAdapter.parseNodeHierarchy(verifiedRoot)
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
            detectedOffer = matchingAdapter.parseNodeHierarchy(verifiedRoot)
        }
        if (detectedOffer == null) {
            reportDetectionState("RAPIDO_RETRY_EXHAUSTED_PARSER")
            RapidoStageOneTelemetry.markReadOutcome(stageOneAttemptId, "OFFER_NOT_PARSED")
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
            if (!isDuplicateOffer(classifiedOffer)) {
                reportDetectionState("RAPIDO_VERIFIED_OFFER_FORWARDED")
                val bookingId = classifiedOffer.bookingId ?: "RP_${System.currentTimeMillis()}"

                // 1. Process offer on the critical path immediately without waiting for screenshot IO
                RapidoStageOneTelemetry.markReadOutcome(stageOneAttemptId, "OFFER_FORWARDED")
                val processed = coordinator.processOffer(
                    offer = classifiedOffer,
                    rootNode = verifiedRoot,
                    liveRuntime = true,
                    stageOneAttemptId = stageOneAttemptId
                )
                // Multi-Stop OFF has its own non-clicking skip rule; it follows the same
                // Bad Ride Alert display preference as other REJECT/IGNORE recommendations.
                if (filterConfig.isAutoRejectBadOrdersEnabled &&
                    processed.isAccessAllowed &&
                    processed.ruleResult.appliedRule == "RAPIDO_MULTI_STOP_IGNORED") {
                    coordinator.getOverlayManager().showBadRideAlert(
                        orderId = bookingId,
                        title = "Order Skipped",
                        reason = "Multi-Stop Orders OFF"
                    )
                }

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
                RapidoStageOneTelemetry.markReadOutcome(stageOneAttemptId, "OFFER_PROCESSED")
            } else {
                reportDetectionState("RAPIDO_VERIFIED_OFFER_DUPLICATE")
                RapidoStageOneTelemetry.markReadOutcome(stageOneAttemptId, "DUPLICATE_SUPPRESSED")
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
        coordinator?.getOverlayManager()?.setDriverReviewActionHandler(null, null)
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
