package com.example.service

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.model.RidePopupData
import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import com.example.model.RuleDecision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.hypot

/**
 * A route should target the specific venue/address, not let a leading locality
 * (for example, "Shamshabad - Aliya Garden Function Hall") dominate Maps search.
 * Keep every captured address segment; move only the locality prefix after the
 * more specific venue/address text.
 */
internal data class DropNavigationTarget(
    val query: String,
    val turnByTurnUri: String,
    val directionsUri: String
)

internal fun buildDropNavigationTarget(rawAddress: String?): DropNavigationTarget? {
    val address = rawAddress
        ?.trim()
        ?.replace(Regex("\\s+"), " ")
        ?.replace(Regex("(?i)^(?:drop|destination)\\s*:\\s*"), "")
        ?.trim()
        ?.takeIf { it.isNotBlank() && !it.equals("Not available", ignoreCase = true) }
        ?: return null

    // Rapido cards commonly place the broad locality before a more exact venue.
    // Accept normal dash variants and the legacy mojibake separators without
    // discarding either side of the captured address.
    val localitySeparator = Regex("\\s+(?:â€”|â€“|—|–|-)\\s+")
    val separator = localitySeparator.find(address)
    val query = if (separator != null) {
        val locality = address.substring(0, separator.range.first).trim()
        val exactAddress = address.substring(separator.range.last + 1).trim()
        if (locality.isNotBlank() && exactAddress.isNotBlank()) {
            "$exactAddress, $locality"
        } else {
            address
        }
    } else {
        address
    }

    val encoded = java.net.URLEncoder.encode(query, Charsets.UTF_8.name())
        .replace("+", "%20")
    return DropNavigationTarget(
        query = query,
        turnByTurnUri = "google.navigation:q=$encoded&mode=d",
        directionsUri = "https://www.google.com/maps/dir/?api=1&destination=$encoded&travelmode=driving"
    )
}

internal const val BAD_RIDE_BANNER_BACKGROUND_COLOR: Int = 0x7320242C

/** Collapse the normal accepted popup after its initial expanded preview. */
internal fun shouldAutoCollapseRidePopup(
    remainingSeconds: Int,
    isExpanded: Boolean,
    requiresDriverConfirmation: Boolean
): Boolean = remainingSeconds == 296 && isExpanded && !requiresDriverConfirmation
/**
 * Manages the accepted/evaluated ride information popup structure.
 * Features:
 * - Observable StateFlow for Compose and Native WindowManager overlay
 * - Immutable single pre-action order snapshot
 * - 5-minute countdown (05:00 -> 00:00) with amount-only circular floating ball auto-collapse
 * - Draggable overlay in both expanded and amount-ball states with position preservation
 * - Safe close 'X' / immediate dismissal and processing resume
 * - Pauses Ride Boss processing while visible popup is active
 * - Dedupes to prevent restarting timer or duplicate popups
 */
class RideOverlayManager(
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) : RideOverlayService {

    companion object {
        @Volatile
        private var instance: RideOverlayManager? = null

        fun getInstance(): RideOverlayManager {
            return instance ?: synchronized(this) {
                instance ?: RideOverlayManager().also { instance = it }
            }
        }

        fun resetInstanceForTesting() {
            instance = null
        }

        const val BAD_RIDE_ALERT_DISPLAY_MS: Long = 5_000L
    }

    private val _activePopup = MutableStateFlow<RidePopupData?>(null)
    val activePopup: StateFlow<RidePopupData?> = _activePopup.asStateFlow()

    private var autoDismissJob: Job? = null
    private var appContext: Context? = null
    private var floatingView: View? = null
    private var isShowingOrPending: Boolean = false
    private val popupGeneration = java.util.concurrent.atomic.AtomicLong()
    @Volatile private var pauseDeadlineElapsed = 0L

    // Saved overlay coordinates to preserve position during collapse/expand
    private var overlayX: Int = -1
    private var overlayY: Int = -1
    private var isExpanded: Boolean = true

    @Volatile private var driverReviewActionHandler: ((String, RuleDecision) -> Unit)? = null
    @Volatile private var driverReviewDismissHandler: ((String) -> Unit)? = null

    fun setDriverReviewActionHandler(
        onConfirm: ((String, RuleDecision) -> Unit)?,
        onDismiss: ((String) -> Unit)? = null
    ) {
        driverReviewActionHandler = onConfirm
        driverReviewDismissHandler = onDismiss
    }

    fun attachContext(context: Context) {
        appContext = context.applicationContext
    }

    override val isOverlayShowing: Boolean
        get() {
            val ctx = appContext
            return if (ctx == null || !PermissionUtils.isOverlayPermissionGranted(ctx)) {
                _activePopup.value != null
            } else {
                _activePopup.value != null && floatingView != null
            }
        }

    val isProcessingPaused: Boolean
        get() {
            val ctx = appContext
            return ctx != null && PermissionUtils.isOverlayPermissionGranted(ctx) &&
                _activePopup.value != null && floatingView?.isAttachedToWindow == true &&
                android.os.SystemClock.elapsedRealtime() < pauseDeadlineElapsed
        }

    fun cleanState(source: String = "unknown") {
        val currentReview = _activePopup.value
        val isDispatchCleanup = source == "driver_action_dispatched" ||
            source == "dismiss_driver_action_dispatched"
        val isValidationCleanup = source == "driver_review_validation_failed"
        if (currentReview?.requiresDriverConfirmation == true &&
            !isDispatchCleanup && !isValidationCleanup
        ) {
            // Timeout, close, overlay replacement, or failed overlay creation cancels
            // the review. It never dispatches an Accessibility action.
            try {
                driverReviewDismissHandler?.invoke(currentReview.bookingId)
            } catch (error: Exception) {
                Log.w("RideBossRapidoReview", "Could not cancel dismissed review ${currentReview.bookingId}", error)
            }
        }
        popupGeneration.incrementAndGet()
        pauseDeadlineElapsed = 0L
        Log.i("RideBossAcceptedPopup", "[POPUP_CLEANUP_CALLED] source=$source")
        autoDismissJob?.cancel()
        autoDismissJob = null
        isShowingOrPending = false
        _activePopup.value = null
        val viewToRemove = floatingView
        floatingView = null
        if (viewToRemove != null) {
            val ctx = appContext
            if (ctx != null) {
                try {
                    val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                    wm?.removeView(viewToRemove)
                } catch (_: Exception) {
                }
            }
        }
    }

    /**
     * A failed or superseded order may clean up only the popup created for that same order.
     * In particular, a late failure callback must never remove another order's accepted popup.
     * If the requested popup is still queued for main-thread attachment, there is no active
     * matching popup to remove, so leave the queued display untouched.
     */
    fun cleanStateForBooking(source: String, bookingId: String?) {
        val expectedId = bookingId?.takeIf { it.isNotBlank() }
        val activeId = _activePopup.value?.bookingId
        if (expectedId == null || activeId != expectedId) {
            Log.i(
                "RideBossAcceptedPopup",
                "[POPUP_CLEANUP_SKIPPED] source=$source expectedBookingId=$expectedId activeBookingId=$activeId"
            )
            return
        }
        cleanState(source)
    }

    override fun showRideOfferOverlay(ride: RideRuleInput, result: RideRuleResult) {
        showOfferPopup(ride, result, autoDismissSeconds = 300)
    }

    fun showOfferPopup(
        ride: RideRuleInput,
        result: RideRuleResult,
        autoDismissSeconds: Int = 300,
        isMockSimulation: Boolean = false,
        requiresDriverConfirmation: Boolean = false,
        automationReminder: String? = null
    ) {
        val bId = ride.bookingId ?: "BK_${System.currentTimeMillis() % 100000}"
        Log.i("RideBossAcceptedPopup", "[POPUP_REQUESTED] bookingId=$bId timerSec=$autoDismissSeconds")

        val current = _activePopup.value
        val isSameOrderAlreadyShowing = current != null && current.bookingId == bId
        val allowed = !isSameOrderAlreadyShowing
        Log.i("RideBossAcceptedPopup", "[POPUP_DEDUPE_CHECK] activePopup=${current?.bookingId} isShowingOrPending=$isShowingOrPending allowed=$allowed")

        if (!allowed) {
            Log.i("RideBossAcceptedPopup", "[POPUP_SUPPRESSED] reason=already_showing_for_$bId")
            return
        }

        // If an older or stale popup exists for a different bookingId, clean it first
        if (current != null && current.bookingId != bId) {
            cleanState("replace_stale_popup")
        }

        isShowingOrPending = true
        val generation = popupGeneration.incrementAndGet()

        // Freeze pre-action snapshot
        val sanitizedPickup = if (ride.pickupArea.isNotBlank() &&
            !ride.pickupArea.equals("Pickup Area", ignoreCase = true) &&
            !ride.pickupArea.equals("Unknown", ignoreCase = true)) {
            ride.pickupArea
        } else {
            "Not available"
        }

        val sanitizedDrop = if (ride.dropArea.isNotBlank() &&
            !ride.dropArea.equals("Drop Area", ignoreCase = true) &&
            !ride.dropArea.equals("Unknown", ignoreCase = true)) {
            ride.dropArea
        } else {
            "Not available"
        }

        val popupData = RidePopupData(
            bookingId = bId,
            platform = ride.platform,
            fareInRupees = ride.fareInRupees,
            pickupDistanceKm = ride.pickupDistanceKm ?: 0f,
            dropDistanceKm = ride.dropDistanceKm ?: 0f,
            pickupArea = sanitizedPickup,
            dropArea = sanitizedDrop,
            decision = result.decision,
            decisionReason = result.reason,
            appliedRule = result.appliedRule,
            matchedArea = result.matchedArea,
            createdTimestamp = System.currentTimeMillis(),
            autoDismissSeconds = autoDismissSeconds, // Configured auto-dismiss duration
            baseFareInRupees = ride.baseFareInRupees,
            tipFareInRupees = ride.tipFareInRupees,
            isMockSimulation = isMockSimulation,
            requiresDriverConfirmation = requiresDriverConfirmation && !isMockSimulation &&
                (result.decision == RuleDecision.ACCEPT || result.decision == RuleDecision.REJECT),
            automationReminder = automationReminder
        )

        val ctx = appContext
        val hasContext = ctx != null
        val hasOverlayPermission = ctx != null && PermissionUtils.isOverlayPermissionGranted(ctx)
        Log.i("RideBossAcceptedPopup", "[POPUP_CONTEXT_CHECK] hasContext=$hasContext hasOverlayPermission=$hasOverlayPermission")

        if (!hasContext) {
            Log.w("RideOverlayManager", "Context unavailable; simulating popup state")
            isShowingOrPending = false
            _activePopup.value = popupData
            autoDismissJob?.cancel()
            autoDismissJob = scope.launch {
                delay(autoDismissSeconds * 1000L)
                cleanState("simulated_timeout")
            }
            return
        }

        if (!hasOverlayPermission) {
            Log.w("RideOverlayManager", "Overlay permission not granted; simulating popup state")
            isShowingOrPending = false
            _activePopup.value = popupData
            autoDismissJob?.cancel()
            autoDismissJob = scope.launch {
                delay(autoDismissSeconds * 1000L)
                cleanState("simulated_timeout")
            }
            return
        }

        Log.i("RideBossAcceptedPopup", "[POPUP_LAUNCH_MAIN] bookingId=$bId")

        // Display floating draggable overlay view on Main dispatcher.
        scope.launch(Dispatchers.Main) {
            try {
                if (generation != popupGeneration.get()) return@launch
                val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                if (wm == null) {
                    cleanState("wm_null")
                    return@launch
                }

                removeNativeFloatingOverlay()
                badRideBannerView?.let { oldBanner ->
                    try { wm.removeView(oldBanner) } catch (_: Exception) {}
                    badRideBannerView = null
                }

                val dm = ctx.resources.displayMetrics
                val screenWidth = dm.widthPixels
                val screenHeight = dm.heightPixels
                val expandedWidth = (screenWidth * 0.92f).toInt()

                if (overlayX < 0) {
                    overlayX = ((screenWidth - expandedWidth) / 2).coerceAtLeast(0)
                }
                if (overlayY < 0) {
                    overlayY = (80 * dm.density).toInt()
                }

                val container = FrameLayout(ctx)

                // 1. EXPANDED VIEW
                val expandedLayout = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(
                        (20 * dm.density).toInt(),
                        (14 * dm.density).toInt(),
                        (20 * dm.density).toInt(),
                        (14 * dm.density).toInt()
                    )
                    background = GradientDrawable().apply {
                        setColor(0x66FBF9F5) // 40% opacity (60% transparent) Natural Cream popup background
                        setStroke((2 * dm.density).toInt().coerceAtLeast(2), 0xFF8A9A86.toInt()) // Opaque Natural Sage border
                        cornerRadius = 24 * dm.density
                    }
                    elevation = 16f
                }

                // Top Header Row: Status + Timer + Close 'X'
                val headerRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    gravity = Gravity.CENTER_VERTICAL
                }

                val statusText = TextView(ctx).apply {
                    val (icon, color) = if (popupData.requiresDriverConfirmation) {
                        "⚠" to 0xFFB45309.toInt()
                    } else when (popupData.decision) {
                        RuleDecision.ACCEPT -> "✅" to 0xFF2D5A27.toInt()
                        RuleDecision.REJECT -> "❌" to 0xFFB3261E.toInt()
                        RuleDecision.SKIP -> "⏭" to 0xFF436850.toInt()
                        RuleDecision.IGNORE -> "•" to 0xFF475569.toInt()
                    }
                    val label = if (popupData.requiresDriverConfirmation) {
                        "DRIVER REVIEW REQUIRED • ${popupData.decision.displayName.uppercase()} RECOMMENDED"
                    } else when (popupData.decision) {
                        RuleDecision.ACCEPT -> "${popupData.platform.displayName.uppercase()} ACCEPTED"
                        RuleDecision.REJECT -> "${popupData.platform.displayName.uppercase()} REJECTED"
                        RuleDecision.SKIP -> "${popupData.platform.displayName.uppercase()} SKIPPED"
                        RuleDecision.IGNORE -> "${popupData.platform.displayName.uppercase()} IGNORED"
                    }
                    val prefix = if (popupData.isMockSimulation) "MOCK • " else ""
                    text = "$icon $prefix$label"
                    setTextColor(color)
                    textSize = 14f
                    typeface = Typeface.DEFAULT_BOLD
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }

                val expandedTimerText = TextView(ctx).apply {
                    text = "⏳ 05:00"
                    setTextColor(0xFF1B3B22.toInt())
                    textSize = 14f
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(
                        (8 * dm.density).toInt(),
                        (4 * dm.density).toInt(),
                        (8 * dm.density).toInt(),
                        (4 * dm.density).toInt()
                    )
                }

                val expandedCloseButton = TextView(ctx).apply {
                    text = "✕"
                    setTextColor(0xFF1B3B22.toInt())
                    textSize = 18f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    val minSize = (48 * dm.density).toInt()
                    minWidth = minSize
                    minHeight = minSize
                    isClickable = true
                    isFocusable = false
                    setPadding(
                        (12 * dm.density).toInt(),
                        (6 * dm.density).toInt(),
                        (12 * dm.density).toInt(),
                        (6 * dm.density).toInt()
                    )
                    setOnClickListener {
                        dismissPopup(source = "close_button")
                    }
                }

                headerRow.addView(statusText)
                headerRow.addView(expandedTimerText)
                headerRow.addView(expandedCloseButton)
                expandedLayout.addView(headerRow)

                // Info line: Fare | Pickup km | Drop km
                val fareInfo = TextView(ctx).apply {
                    val pDist = if (popupData.pickupDistanceKm > 0f) "${popupData.pickupDistanceKm} km" else "—"
                    val dDist = if (popupData.dropDistanceKm > 0f) "${popupData.dropDistanceKm} km" else "—"
                    val fareInt = popupData.fareInRupees.toInt()
                    text = if (popupData.dropDistanceKm > 0f) {
                        "₹$fareInt | Pickup $pDist | Drop $dDist"
                    } else {
                        "₹$fareInt | Pickup $pDist | Drop —"
                    }
                    setTextColor(0xFF1A2E1A.toInt())
                    textSize = 13f
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(0, (6 * dm.density).toInt(), 0, (2 * dm.density).toInt())
                }
                expandedLayout.addView(fareInfo)
                popupData.automationReminder?.takeIf { it.isNotBlank() }?.let { reminder ->
                    val reminderText = TextView(ctx).apply {
                        text = reminder
                        setTextColor(0xFF245B36.toInt())
                        textSize = 12f
                        typeface = Typeface.DEFAULT_BOLD
                        setPadding(0, (4 * dm.density).toInt(), 0, (6 * dm.density).toInt())
                    }
                    expandedLayout.addView(reminderText)
                }

                // Location line: Drop / destination summary
                val locInfo = TextView(ctx).apply {
                    text = "Drop: ${popupData.dropArea}"
                    setTextColor(0xFF475569.toInt())
                    textSize = 12f
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }
                expandedLayout.addView(locInfo)
                popupData.dropTimeMinutes?.let { minutes ->
                    val dropTimeInfo = TextView(ctx).apply {
                        text = "Drop Mins: $minutes min (+${com.example.model.TimeBasedDropTimeEstimator.BUFFER_MINUTES} min buffer)"
                        setTextColor(0xFF246B43.toInt())
                        textSize = 12f
                        typeface = Typeface.DEFAULT_BOLD
                        setPadding(0, (3 * dm.density).toInt(), 0, (3 * dm.density).toInt())
                    }
                    expandedLayout.addView(dropTimeInfo)
                }

                if (popupData.platform == com.example.model.RidePlatform.RAPIDO &&
                    popupData.decision == RuleDecision.ACCEPT &&
                    !popupData.requiresDriverConfirmation &&
                    popupData.dropArea.isNotBlank() &&
                    !popupData.dropArea.equals("Not available", ignoreCase = true)
                ) {
                    val navigationButton = TextView(ctx).apply {
                        text = "Drop Location Navigation"
                        setTextColor(Color.WHITE)
                        textSize = 13f
                        typeface = Typeface.DEFAULT_BOLD
                        gravity = Gravity.CENTER
                        minHeight = (46 * dm.density).toInt()
                        setPadding((12 * dm.density).toInt(), (8 * dm.density).toInt(),
                            (12 * dm.density).toInt(), (8 * dm.density).toInt())
                        background = GradientDrawable().apply {
                            setColor(0xFF236B3A.toInt())
                            cornerRadius = 12 * dm.density
                        }
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            val target = buildDropNavigationTarget(popupData.dropArea)
                            if (target == null) {
                                android.widget.Toast.makeText(
                                    ctx,
                                    "Exact drop address is not available for navigation.",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                                return@setOnClickListener
                            }

                            // The exact venue/address is placed first in the Maps query;
                            // locality is retained at the end as geographic context.
                            val primaryIntent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse(target.turnByTurnUri)
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            try {
                                ctx.startActivity(primaryIntent)
                            } catch (primaryError: Exception) {
                                // Fallback opens a driving-directions destination, not a
                                // generic geo search that can stop at the locality.
                                val fallbackIntent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse(target.directionsUri)
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                try {
                                    ctx.startActivity(fallbackIntent)
                                } catch (fallbackError: Exception) {
                                    Log.w("RideBossAcceptedPopup", "Drop navigation unavailable: ${fallbackError.message}")
                                    android.widget.Toast.makeText(
                                        ctx,
                                        "No map app found for drop navigation.",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    }
                    expandedLayout.addView(navigationButton)
                }

                if (popupData.requiresDriverConfirmation) {
                    val reviewNotice = TextView(ctx).apply {
                        text = "Review this offer. No Reject action is sent until you tap CONFIRM & REJECT."
                        setTextColor(0xFF92400E.toInt())
                        textSize = 11f
                        setPadding(0, (8 * dm.density).toInt(), 0, (8 * dm.density).toInt())
                    }
                    expandedLayout.addView(reviewNotice)

                    val confirmButton = TextView(ctx).apply {
                        val actionHandlerAvailable = driverReviewActionHandler != null
                        text = if (actionHandlerAvailable) {
                            if (popupData.decision == RuleDecision.ACCEPT) "CONFIRM & ACCEPT" else "CONFIRM & REJECT"
                        } else {
                            "LIVE ACTION NOT ENABLED"
                        }
                        isEnabled = actionHandlerAvailable
                        alpha = if (actionHandlerAvailable) 1f else 0.55f
                        setTextColor(Color.WHITE)
                        textSize = 14f
                        typeface = Typeface.DEFAULT_BOLD
                        gravity = Gravity.CENTER
                        minHeight = (48 * dm.density).toInt()
                        setPadding((12 * dm.density).toInt(), (8 * dm.density).toInt(),
                            (12 * dm.density).toInt(), (8 * dm.density).toInt())
                        background = GradientDrawable().apply {
                            setColor(if (popupData.decision == RuleDecision.ACCEPT) 0xFF236B3A.toInt() else 0xFFB3261E.toInt())
                            cornerRadius = 12 * dm.density
                        }
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            isEnabled = false
                            alpha = 0.7f
                            text = "REVALIDATING OFFER…"
                            val handler = driverReviewActionHandler
                            if (handler == null) {
                                text = "LIVE ACTION NOT ENABLED"
                                alpha = 1f
                                isEnabled = false
                                Log.w("RideBossRapidoReview", "Driver confirmation requested without a live service handler for $bId")
                            } else {
                                handler.invoke(popupData.bookingId, popupData.decision)
                            }
                        }
                    }
                    expandedLayout.addView(confirmButton)
                }

                // 2. AMOUNT-ONLY FLOATING BALL (collapsed / minimized state)
                // Match SmartDrivo's compact bubble: a round blue ball with only the fare.
                val ballSize = (64 * dm.density).toInt()
                val compactLayout = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    minimumWidth = ballSize
                    minimumHeight = ballSize
                    layoutParams = FrameLayout.LayoutParams(ballSize, ballSize)
                    setPadding((3 * dm.density).toInt(), (3 * dm.density).toInt(),
                        (3 * dm.density).toInt(), (3 * dm.density).toInt())
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(0xFF2187DC.toInt())
                        setStroke((2 * dm.density).toInt().coerceAtLeast(2), Color.WHITE)
                    }
                    elevation = 18f
                    contentDescription = "Minimized ride popup. Fare ₹${popupData.fareInRupees.toInt()}. Tap to expand."
                }

                val compactAmountText = TextView(ctx).apply {
                    text = "₹${popupData.fareInRupees.toInt()}"
                    setTextColor(Color.WHITE)
                    textSize = 17f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    maxLines = 1
                    setSingleLine(true)
                    includeFontPadding = false
                }
                compactLayout.addView(
                    compactAmountText,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.MATCH_PARENT
                    )
                )

                // Add both layouts to root container
                container.addView(expandedLayout)
                container.addView(compactLayout)
                compactLayout.visibility = View.GONE
                isExpanded = true

                val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }

                val params = WindowManager.LayoutParams(
                    expandedWidth,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    layoutType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = overlayX.coerceIn(0, maxOf(0, screenWidth - expandedWidth))
                    y = overlayY.coerceIn(40, maxOf(40, screenHeight - 200))
                }

                // Helper functions for collapse/expand
                fun collapseToCompact() {
                    if (floatingView == null || !isExpanded) return
                    isExpanded = false
                    expandedLayout.visibility = View.GONE
                    compactLayout.visibility = View.VISIBLE
                    params.width = WindowManager.LayoutParams.WRAP_CONTENT
                    params.x = overlayX.coerceIn(0, maxOf(0, screenWidth - (300 * dm.density).toInt()))
                    params.y = overlayY.coerceIn(40, maxOf(40, screenHeight - (100 * dm.density).toInt()))
                    try {
                        wm.updateViewLayout(container, params)
                    } catch (_: Exception) {}
                }

                fun expandToFull() {
                    if (floatingView == null || isExpanded) return
                    isExpanded = true
                    compactLayout.visibility = View.GONE
                    expandedLayout.visibility = View.VISIBLE
                    params.width = expandedWidth
                    params.x = overlayX.coerceIn(0, maxOf(0, screenWidth - expandedWidth))
                    params.y = overlayY.coerceIn(40, maxOf(40, screenHeight - (200 * dm.density).toInt()))
                    try {
                        wm.updateViewLayout(container, params)
                    } catch (_: Exception) {}
                }

                fun toggleExpandCollapse() {
                    if (isExpanded) collapseToCompact() else expandToFull()
                }

                // Drag gesture listener
                val touchSlop = ViewConfiguration.get(ctx).scaledTouchSlop

                fun attachDragTouchListener(view: View) {
                    var initialTouchX = 0f
                    var initialTouchY = 0f
                    var initialParamsX = 0
                    var initialParamsY = 0
                    var isDragging = false

                    view.setOnTouchListener { _, event ->
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                initialTouchX = event.rawX
                                initialTouchY = event.rawY
                                initialParamsX = params.x
                                initialParamsY = params.y
                                isDragging = false
                                true
                            }
                            MotionEvent.ACTION_MOVE -> {
                                val dx = event.rawX - initialTouchX
                                val dy = event.rawY - initialTouchY
                                if (!isDragging && hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                                    isDragging = true
                                }
                                if (isDragging) {
                                    val curW = container.width.coerceAtLeast(1)
                                    val curH = container.height.coerceAtLeast(1)
                                    val maxX = maxOf(0, screenWidth - curW)
                                    val maxY = maxOf(40, screenHeight - curH - (40 * dm.density).toInt())

                                    val newX = (initialParamsX + dx.toInt()).coerceIn(0, maxX)
                                    val newY = (initialParamsY + dy.toInt()).coerceIn(40, maxY)

                                    params.x = newX
                                    params.y = newY
                                    overlayX = newX
                                    overlayY = newY
                                    try {
                                        wm.updateViewLayout(container, params)
                                    } catch (_: Exception) {}
                                }
                                true
                            }
                            MotionEvent.ACTION_UP -> {
                                if (!isDragging) {
                                    toggleExpandCollapse()
                                }
                                true
                            }
                            else -> false
                        }
                    }
                }

                // The review card has actionable controls; do not intercept their touch events
                // with the parent drag gesture. Completed-result popups retain drag behavior.
                if (!popupData.requiresDriverConfirmation) {
                    attachDragTouchListener(expandedLayout)
                    attachDragTouchListener(compactLayout)
                }

                try {
                    wm.addView(container, params)
                    floatingView = container
                    pauseDeadlineElapsed = android.os.SystemClock.elapsedRealtime() + autoDismissSeconds * 1000L
                    _activePopup.value = popupData
                    isShowingOrPending = false
                    Log.i("RideBossAcceptedPopup", "[POPUP_ADDVIEW_SUCCESS] bookingId=$bId timer=${autoDismissSeconds}s")
                } catch (e: Exception) {
                    Log.e("RideBossAcceptedPopup", "[POPUP_ADDVIEW_FAILED] reason=${e.message}", e)
                    cleanState("addview_exception")
                    return@launch
                }

                // Start countdown
                autoDismissJob?.cancel()
                autoDismissJob = scope.launch(Dispatchers.Main) {
                    var remainingSeconds = autoDismissSeconds
                    while (remainingSeconds > 0) {
                        val mins = remainingSeconds / 60
                        val secs = remainingSeconds % 60
                        val timeStr = String.format(Locale.US, "%02d:%02d", mins, secs)
                        expandedTimerText.text = "⏳ $timeStr"

                        delay(1000L)
                        remainingSeconds--

                        // After ~4 seconds of initial display, auto-collapse into compact floating bar at 04:56
                        if (shouldAutoCollapseRidePopup(remainingSeconds, isExpanded, popupData.requiresDriverConfirmation)) {
                            collapseToCompact()
                        }
                    }

                    // Reached 00:00: dismiss popup and resume processing immediately
                    expandedTimerText.text = "⏳ 00:00"
                    Log.i("RideOverlayManager", "5-minute countdown reached 00:00. Auto-dismissing.")
                    dismissPopup(source = "countdown_expired", remainingSec = 0)
                }
            } catch (e: Exception) {
                Log.w("RideOverlayManager", "Failed to add native floating overlay view", e)
                cleanState("launch_exception")
            }
        }
    }

    private fun removeNativeFloatingOverlay() {
        val view = floatingView
        floatingView = null
        val ctx = appContext ?: return
        if (view == null) return
        try {
            val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            wm?.removeView(view)
        } catch (_: Exception) {
        }
    }

    override fun dismissOverlay() {
        dismissPopup(source = "dismiss_overlay")
    }

    fun dismissPopup(source: String = "user", remainingSec: Int = 0) {
        val active = _activePopup.value
        val preserveConfirmedRapidoAccept = source.startsWith("automation_off") &&
            active != null &&
            active.platform == com.example.model.RidePlatform.RAPIDO &&
            active.decision == RuleDecision.ACCEPT &&
            !active.requiresDriverConfirmation &&
            !active.automationReminder.isNullOrBlank()
        if (preserveConfirmedRapidoAccept) {
            Log.i("RideBossAcceptedPopup", "[POPUP_PRESERVED] source=$source remainingSec=$remainingSec")
            return
        }
        Log.i("RideBossAcceptedPopup", "[POPUP_DISMISSED] source=$source remainingSec=$remainingSec")
        cleanState("dismiss_$source")
        Log.i("RideOverlayManager", "Popup dismissed. Ride Boss processing resumed.")
    }

    private var badRideBannerView: View? = null
    private val badRideAlertCache = LinkedHashMap<String, Long>()
    private val badRideLock = Any()
    private val badRideDebounceMs = 5_000L

    var lastBadRideAlert: Pair<String, String>? = null
        private set
    var badRideAlertCount: Int = 0
        private set

    fun clearBadRideAlertsForTesting() {
        synchronized(badRideLock) {
            badRideAlertCache.clear()
            lastBadRideAlert = null
            badRideAlertCount = 0
        }
    }

    fun showBadRideAlert(orderId: String? = null, title: String, reason: String, dropDistanceKm: Float? = null, platform: com.example.model.RidePlatform? = null) {
        // Translate the legacy Bundle-only alert text without touching its action path.
        val displayReason = if (reason == "Bundle Order") "Bundle Orders OFF" else reason
        val dropTimeMinutes = if (platform == com.example.model.RidePlatform.RAPIDO) {
            dropDistanceKm?.takeIf { it.isFinite() && it > 0f }?.let {
                com.example.model.TimeBasedDropTimeEstimator.estimateMinutes(it)
            }
        } else null
        val stableKey = orderId?.takeIf { it.isNotBlank() } ?: "$title|$reason"
        val now = System.currentTimeMillis()

        synchronized(badRideLock) {
            val iterator = badRideAlertCache.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (now - entry.value > 60_000L) {
                    iterator.remove()
                }
            }
            val lastTime = badRideAlertCache[stableKey]
            if (lastTime != null && (now - lastTime) < badRideDebounceMs) {
                Log.i("RideOverlayManager", "[BAD RIDE ALERT] Deduplicated duplicate alert for key=$stableKey")
                return
            }
            badRideAlertCache[stableKey] = now
            lastBadRideAlert = Pair(title, displayReason)
            badRideAlertCount++
        }

        Log.i("RideOverlayManager", "[BAD RIDE ALERT] Displaying silent top alert for key=$stableKey: $title - $displayReason")

        val ctx = appContext ?: return
        // Bad ride alert is completely silent: NO toast, NO chime, NO sound, NO vibration.
        // DO NOT show duplicate lower grey alert/toast. Only ONE top alert banner.
        scope.launch(Dispatchers.Main) {
            if (PermissionUtils.isOverlayPermissionGranted(ctx)) {
                showBadRideBanner(ctx, title, displayReason, dropTimeMinutes)
            }
        }
    }

    /**
     * Builds the exact compact translucent Bad Ride Alert banner without attaching it to WindowManager.
     * Production uses this same view; Robolectric screenshot tests capture it directly.
     */
    internal fun buildBadRideBannerView(ctx: Context, title: String, reason: String, dropTimeMinutes: Int? = null): LinearLayout {
        val dm = ctx.resources.displayMetrics
        val banner = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val padH = (14 * dm.density).toInt()
            val padV = (9 * dm.density).toInt()
            setPadding(padH, padV, padH, padV)
            elevation = 6 * dm.density
            background = GradientDrawable().apply {
                setColor(BAD_RIDE_BANNER_BACKGROUND_COLOR) // Smoky dark grey at ~45% opacity (~55% transparent)
                cornerRadius = 20 * dm.density // Rounded corners
                setStroke((1 * dm.density).toInt(), 0x33FFFFFF.toInt()) // Soft translucent border
            }
        }

        // Ride Boss app icon on the left
        val appIcon = try {
            ctx.packageManager.getApplicationIcon(ctx.packageName)
        } catch (_: Exception) {
            try { ctx.applicationInfo.loadIcon(ctx.packageManager) } catch (_: Exception) { null }
        }

        if (appIcon != null) {
            val iconView = ImageView(ctx).apply {
                setImageDrawable(appIcon)
                val iconSize = (28 * dm.density).toInt()
                val lp = LinearLayout.LayoutParams(iconSize, iconSize).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    marginEnd = (10 * dm.density).toInt()
                }
                layoutParams = lp
                clipToOutline = true
            }
            banner.addView(iconView)
        }

        // Text Column: Title on first line, filtering reason below
        val textCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val maxTextWidth = (dm.widthPixels * 0.70f).toInt()

        val titleText = TextView(ctx).apply {
            text = title
            textSize = 13f
            setTextColor(0xD9FFFFFF.toInt())
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            maxLines = 1
            maxWidth = maxTextWidth
            ellipsize = TextUtils.TruncateAt.END
        }
        textCol.addView(titleText)

        val reasonText = TextView(ctx).apply {
            text = reason
            textSize = 11.5f
            setTextColor(0xCBE2E8F0.toInt())
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setPadding(0, (2 * dm.density).toInt(), 0, 0)
            maxLines = 2
            maxWidth = maxTextWidth
            ellipsize = TextUtils.TruncateAt.END
        }
        textCol.addView(reasonText)
        dropTimeMinutes?.let { minutes ->
            val dropTimeText = TextView(ctx).apply {
                text = "Drop Time: $minutes min (+${com.example.model.TimeBasedDropTimeEstimator.BUFFER_MINUTES} min buffer)"
                textSize = 11.5f
                setTextColor(0xB99FE3B1.toInt())
                typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                setPadding(0, (3 * dm.density).toInt(), 0, 0)
                maxLines = 1
                maxWidth = maxTextWidth
                ellipsize = TextUtils.TruncateAt.END
            }
            textCol.addView(dropTimeText)
        }

        banner.addView(textCol)

        return banner
    }

    private fun showBadRideBanner(ctx: Context, title: String, reason: String, dropTimeMinutes: Int? = null) {
        try {
            val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return

            badRideBannerView?.let { oldView ->
                try { wm.removeView(oldView) } catch (_: Exception) {}
            }

            val dm = ctx.resources.displayMetrics
            val banner = buildBadRideBannerView(ctx, title, reason, dropTimeMinutes)

            val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            // Calculate safe top inset below status bar and camera cutout / notch
            val safeTopInset: Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    val windowMetrics = wm.currentWindowMetrics
                    val insets = windowMetrics.windowInsets.getInsetsIgnoringVisibility(
                        WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()
                    )
                    insets.top
                } catch (_: Exception) {
                    0
                }
            } else {
                0
            }

            val resourceId = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
            val resHeight = if (resourceId > 0) {
                try { ctx.resources.getDimensionPixelSize(resourceId) } catch (_: Exception) { 0 }
            } else {
                0
            }

            val defaultFallback = (24 * dm.density).toInt()
            val effectiveTopInset = maxOf(safeTopInset, resHeight, defaultFallback)
            val topMargin = (12 * dm.density).toInt() // Safe top margin (approx 8–16dp) below system inset

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutFlag,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                // Positioned safely at TOP of screen below status bar and display cutout (horizontally centered)
                y = effectiveTopInset + topMargin
            }

            banner.setOnClickListener {
                try {
                    wm.removeView(banner)
                    if (badRideBannerView === banner) badRideBannerView = null
                } catch (_: Exception) {}
            }

            wm.addView(banner, params)
            badRideBannerView = banner

            banner.postDelayed({
                try {
                    if (badRideBannerView === banner) {
                        wm.removeView(banner)
                        badRideBannerView = null
                    }
                } catch (_: Exception) {}
            }, BAD_RIDE_ALERT_DISPLAY_MS)
        } catch (e: Exception) {
            Log.w("RideOverlayManager", "Failed to display bad ride banner: ${e.message}")
        }
    }
}
