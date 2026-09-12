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
import com.example.platform.LiveOlaAdapter
import com.example.platform.LiveUberAdapter
import com.example.platform.OlaAdapter
import com.example.platform.RapidoAdapter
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

/** Native Android Accessibility Service for safe, real-time ride offer detection. */
class RideAccessibilityService : AccessibilityService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val offerDetector = RideOfferDetector(listOf(RapidoAdapter(), LiveUberAdapter(), LiveOlaAdapter()))
    private var coordinator: RideProcessingCoordinator? = null
    private var watchdogJob: Job? = null
    private var requestJob: Job? = null
    @Volatile private var workerJob: Job? = null
    private var lastServiceRestart = 0L
    private val recentOffersCache = LinkedHashMap<String, Long>()
    private val cacheLock = Any()
    private val isProcessingJobActive = AtomicBoolean(false)
    private val isRecheckPending = AtomicBoolean(false)
    @Volatile private var pendingPackageName: String? = null

    companion object {
        var isServiceConnected: Boolean = false
        var coordinatorOverride: RideProcessingCoordinator? = null
        private var serviceInstanceRef: WeakReference<RideAccessibilityService>? = null
        fun setServiceConnectedForTesting(connected: Boolean) { isServiceConnected = connected }
        fun setCoordinatorForTesting(coordinator: RideProcessingCoordinator?) { coordinatorOverride = coordinator }
        fun setServiceInstanceForTesting(service: RideAccessibilityService?) { serviceInstanceRef = service?.let { WeakReference(it) } }
        const val DUPLICATE_COOLDOWN_MS = 8000L
        val SUPPORTED_PACKAGES = setOf(
            "com.ubercab.driver", "com.olacabs.partner", "com.olacabs.oladriver",
            "com.rapido.rider", "com.rapido"
        )
        fun dispatchLastResortTap(x: Float, y: Float): Boolean = serviceInstanceRef?.get()?.performTapGesture(x, y) ?: false
        fun getActivePlatformRootNode(targetPackage: String): AccessibilityNodeInfo? = serviceInstanceRef?.get()?.findPlatformRootNodeForPackage(targetPackage)
    }

    fun performTapGesture(x: Float, y: Float): Boolean {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.N) return false
        val path = android.graphics.Path().apply { moveTo(x, y) }
        val stroke = android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 50)
        val gesture = android.accessibilityservice.GestureDescription.Builder().addStroke(stroke).build()
        var result = false
        val latch = java.util.concurrent.CountDownLatch(1)
        val dispatched = try {
            dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: android.accessibilityservice.GestureDescription?) { result = true; latch.countDown() }
                override fun onCancelled(gestureDescription: android.accessibilityservice.GestureDescription?) { result = false; latch.countDown() }
            }, null)
        } catch (_: Exception) { false }
        if (!dispatched) return false
        try { latch.await(500, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (_: InterruptedException) {}
        return result
    }

    fun isRideBossPackage(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        val myPkg = try { applicationContext.packageName } catch (_: Exception) { "" }
        return pkg.equals(myPkg, true) || pkg.startsWith("com.example", true) || pkg.startsWith("com.aistudio", true) || pkg.contains("rideboss", true)
    }

    fun isMatchingPlatformPackage(pkg: String?, targetPackage: String): Boolean {
        if (pkg.isNullOrBlank() || isRideBossPackage(pkg)) return false
        val adapter = offerDetector.getAdapterForPackage(targetPackage)
        return adapter?.isMatchingPackage(pkg) == true || pkg.contains(targetPackage, true)
    }

    fun findPlatformRootNode(event: AccessibilityEvent, targetPackage: String): AccessibilityNodeInfo? {
        event.source?.let { src ->
            try {
                val winRoot = src.window?.root
                if (winRoot != null) {
                    val winPkg = winRoot.packageName?.toString() ?: ""
                    if (isMatchingPlatformPackage(winPkg, targetPackage) && !isRideBossPackage(winPkg)) return winRoot
                }
            } catch (_: Exception) {}
            var current: AccessibilityNodeInfo = src
            var candidate: AccessibilityNodeInfo = src
            while (true) {
                val parent = current.parent ?: break
                val parentPkg = parent.packageName?.toString() ?: ""
                if (parentPkg.isNotEmpty() && !isMatchingPlatformPackage(parentPkg, targetPackage)) break
                current = parent; candidate = current
            }
            val candPkg = candidate.packageName?.toString() ?: src.packageName?.toString() ?: ""
            if (isMatchingPlatformPackage(candPkg, targetPackage) && !isRideBossPackage(candPkg)) return candidate
        }
        return findPlatformRootNodeForPackage(targetPackage)
    }

    fun findPlatformRootNodeForPackage(targetPackage: String): AccessibilityNodeInfo? {
        try {
            for (window in windows) {
                val root = window.root ?: continue
                val winPkg = root.packageName?.toString() ?: ""
                if (isMatchingPlatformPackage(winPkg, targetPackage) && !isRideBossPackage(winPkg)) return root
            }
        } catch (_: Exception) {}
        try {
            val activeRoot = rootInActiveWindow
            if (activeRoot != null) {
                val activePkg = activeRoot.packageName?.toString() ?: ""
                if (isMatchingPlatformPackage(activePkg, targetPackage) && !isRideBossPackage(activePkg)) return activeRoot
            }
        } catch (_: Exception) {}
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
        return RideProcessingCoordinator(
            ruleEngine = RideRuleEngine(), offerDetector = offerDetector, preferencesRepository = prefRepo,
            areaRepository = areaRepo, historyRepository = historyRepo, authRepository = authRepo,
            appConfigRepository = appConfigRepo, overlayManager = RideOverlayManager.getInstance()
        ).also { coordinator = it }
    }

    fun isDuplicateOffer(offer: RideRuleInput, now: Long = System.currentTimeMillis()): Boolean {
        val pDist = offer.pickupDistanceKm?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "null"
        val dDist = offer.dropDistanceKm?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "null"
        val signature = "${offer.platform.name}|${offer.fareInRupees.toInt()}|$pDist|$dDist|${offer.pickupArea.lowercase().trim()}|${offer.dropArea.lowercase().trim()}"
        synchronized(cacheLock) {
            val iterator = recentOffersCache.entries.iterator()
            while (iterator.hasNext()) if (now - iterator.next().value > 60_000L) iterator.remove()
            val lastTime = recentOffersCache[signature]
            if (lastTime != null && now - lastTime < DUPLICATE_COOLDOWN_MS) return true
            recentOffersCache[signature] = now
            return false
        }
    }
    fun clearDuplicateCache() = synchronized(cacheLock) { recentOffersCache.clear() }
    fun clearDuplicateCacheForTesting() = clearDuplicateCache()

    override fun onServiceConnected() {
        super.onServiceConnected()
        isServiceConnected = true
        serviceInstanceRef = WeakReference(this)
        RideOverlayManager.getInstance().attachContext(applicationContext)
        val info = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            packageNames = SUPPORTED_PACKAGES.toTypedArray()
            notificationTimeout = 100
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
                    if (!it) { workerJob?.cancel(); currentCoordinatorCleanup() }
                }
        }
        watchdogJob?.cancel()
        watchdogJob = serviceScope.launch {
            while (isActive) {
                if (RideRuntime.health.requested) {
                    try {
                        val component = android.content.ComponentName(this@RideAccessibilityService, RideAccessibilityService::class.java)
                        val enabled = android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                            ?.split(':')?.any { it == component.flattenToString() || it == component.flattenToShortString() } == true
                        if (!enabled) {
                            isServiceConnected = false; RideRuntime.health.accessibility(false); workerJob?.cancel()
                        } else {
                            serviceInfo = info; windows; isServiceConnected = true; RideRuntime.health.accessibility(true)
                            if (RideRuntime.health.isWorkerStale()) { RideRuntime.health.recovering(); workerJob?.cancel() }
                            else RideRuntime.health.probe(getCoordinator().isRuntimeReady())
                            val now = android.os.SystemClock.elapsedRealtime()
                            if (!RideBossForegroundService.isRunning && now - lastServiceRestart >= 30_000L) {
                                lastServiceRestart = now; RideBossForegroundService.startMonitoring(applicationContext)
                            }
                        }
                    } catch (e: Exception) { RideRuntime.health.recovering(); Log.w("RideBossRuntime", "Service probe failed", e) }
                    RideRuntime.health.tick()
                }
                delay(10_000L)
            }
        }
    }

    private fun currentCoordinatorCleanup() { coordinator?.clearPopupPause(); clearDuplicateCache() }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        RideRuntime.health.event()
        val isBossRunning = RideBossForegroundService.isRunning || RidePreferencesRepository.isRideBossRunningFast
        if (!isBossRunning) { getCoordinator().clearPopupPause(); clearDuplicateCache(); return }
        val currentCoordinator = getCoordinator()
        if (currentCoordinator.isPopupPauseActive()) return
        if (isRideBossPackage(pkg)) return
        offerDetector.getAdapterForPackage(pkg) ?: return
        pendingPackageName = pkg
        if (isProcessingJobActive.compareAndSet(false, true)) {
            workerJob = serviceScope.launch { processAccessibilityQueue(currentCoordinator) }
        } else isRecheckPending.set(true)
    }

    private suspend fun processAccessibilityQueue(coordinator: RideProcessingCoordinator) {
        try {
            var shouldRun = true
            while (shouldRun) {
                isRecheckPending.set(false)
                pendingPackageName?.let { targetPkg ->
                    RideRuntime.health.processingStarted()
                    try { withTimeout(RuntimeHealthMonitor.WORKER_DEADLINE_MS) { processPlatformHierarchy(targetPkg, coordinator) } }
                    finally { RideRuntime.health.processingEnded() }
                }
                shouldRun = isRecheckPending.getAndSet(false)
            }
        } catch (e: TimeoutCancellationException) { RideRuntime.health.recovering(); Log.w("RideBossRuntime", "Offer deadline exceeded; worker released", e) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { RideRuntime.health.recovering(); Log.e("RideAccessibilityService", "Error during accessibility queue processing", e) }
        finally {
            isProcessingJobActive.set(false)
            if (RideRuntime.health.requested && currentCoroutineContext().isActive && isRecheckPending.get() && isProcessingJobActive.compareAndSet(false, true)) {
                workerJob = serviceScope.launch { processAccessibilityQueue(coordinator) }
            }
        }
    }

    private suspend fun processPlatformHierarchy(targetPackage: String, coordinator: RideProcessingCoordinator) {
        currentCoroutineContext().ensureActive()
        if (!coordinator.isRuntimeReady() || isRideBossPackage(targetPackage)) return
        val matchingAdapter = offerDetector.getAdapterForPackage(targetPackage) ?: return
        val filterConfig = coordinator.getActiveFilterConfig()
        val isPlatformEnabled = when (matchingAdapter.platform) {
            RidePlatform.RAPIDO -> filterConfig.rapidoEnabled
            RidePlatform.UBER -> filterConfig.uberEnabled
            RidePlatform.OLA -> filterConfig.olaEnabled
        }
        if (matchingAdapter.platform == RidePlatform.UBER) Log.i("RideBossUberDiag", "UBER EVENT RECEIVED; uberEnabled=$isPlatformEnabled")
        if (matchingAdapter.platform == RidePlatform.OLA) Log.i("RideBossOlaDiag", "OLA EVENT RECEIVED; olaEnabled=$isPlatformEnabled")
        if (!isPlatformEnabled) { Log.d("RideAccessibilityService", "Platform ${matchingAdapter.platform.displayName} disabled; exiting before parse/action"); return }
        val platformRootNode = findPlatformRootNodeForPackage(targetPackage) ?: return
        if (isRideBossPackage(platformRootNode.packageName?.toString())) return
        if (matchingAdapter.platform == RidePlatform.RAPIDO && coordinator.hasPendingConfirmations()) coordinator.checkPendingConfirmations(platformRootNode)
        val detectedOffer = when (matchingAdapter.platform) {
            RidePlatform.RAPIDO, RidePlatform.UBER, RidePlatform.OLA -> matchingAdapter.parseNodeHierarchy(platformRootNode)
        }
        if (detectedOffer != null && !isDuplicateOffer(detectedOffer)) {
            Log.i("RideAccessibilityService", "Forwarding verified offer to RuleEngine: $detectedOffer")
            val bookingId = detectedOffer.bookingId ?: "${detectedOffer.platform.name}_${System.currentTimeMillis()}"
            coordinator.processOffer(offer = detectedOffer, rootNode = platformRootNode, liveRuntime = true)
            serviceScope.launch(Dispatchers.IO) {
                RealOrderScreenshotManager.captureScreenshot(this@RideAccessibilityService, bookingId, detectedOffer.platform.name)
            }
        }
    }

    override fun onInterrupt() { RideRuntime.health.interrupted(); workerJob?.cancel(); currentCoordinatorCleanup() }
    override fun onUnbind(intent: android.content.Intent?): Boolean {
        isServiceConnected = false; RideRuntime.health.accessibility(false); watchdogJob?.cancel(); requestJob?.cancel(); workerJob?.cancel(); currentCoordinatorCleanup()
        return super.onUnbind(intent)
    }
    override fun onDestroy() {
        super.onDestroy(); isServiceConnected = false; RideRuntime.health.accessibility(false); serviceInstanceRef = null; coordinatorOverride = null
        coordinator?.clearPopupPause(); coordinator?.close(); clearDuplicateCache(); isProcessingJobActive.set(false); isRecheckPending.set(false); pendingPackageName = null; serviceScope.cancel()
    }
}