package com.example.service

import com.example.model.RidePopupData
import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import com.example.model.RuleDecision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Manages the accepted/evaluated ride information popup structure.
 * Features:
 * - Observable StateFlow for Compose and Native WindowManager overlay
 * - Automatically dismisses after maximum 5 minutes (300 seconds)
 * - Safe close 'X' / immediate dismissal and processing resume
 * - Pauses Ride Boss processing while active
 * - Dedupes to prevent restarting timer or duplicate popups
 */
class RideOverlayManager(
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + kotlinx.coroutines.SupervisorJob())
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
    }

    private val _activePopup = MutableStateFlow<RidePopupData?>(null)
    val activePopup: StateFlow<RidePopupData?> = _activePopup.asStateFlow()

    private var autoDismissJob: Job? = null
    private var appContext: android.content.Context? = null
    private var floatingView: android.view.View? = null

    fun attachContext(context: android.content.Context) {
        appContext = context.applicationContext
    }

    override val isOverlayShowing: Boolean
        get() = _activePopup.value != null

    val isProcessingPaused: Boolean
        get() = _activePopup.value != null

    override fun showRideOfferOverlay(ride: RideRuleInput, result: RideRuleResult) {
        showOfferPopup(ride, result, autoDismissSeconds = 300)
    }

    fun showOfferPopup(
        ride: RideRuleInput,
        result: RideRuleResult,
        autoDismissSeconds: Int = 300
    ) {
        // Only ONE popup/pause session may exist at a time.
        // Repeated callbacks must NOT restart the 5-minute timer or create another popup.
        if (_activePopup.value != null) {
            android.util.Log.d("RideOverlayManager", "Ignored: Order popup already active for ${_activePopup.value?.bookingId}")
            return
        }

        autoDismissJob?.cancel()

        val popupData = RidePopupData(
            bookingId = ride.bookingId ?: "BK_${System.currentTimeMillis() % 100000}",
            platform = ride.platform,
            fareInRupees = ride.fareInRupees,
            pickupDistanceKm = ride.pickupDistanceKm ?: 0f,
            dropDistanceKm = ride.dropDistanceKm ?: 0f,
            pickupArea = ride.pickupArea,
            dropArea = ride.dropArea,
            decision = result.decision,
            decisionReason = result.reason,
            appliedRule = result.appliedRule,
            matchedArea = result.matchedArea,
            createdTimestamp = System.currentTimeMillis(),
            autoDismissSeconds = autoDismissSeconds.coerceIn(5, 300),
            baseFareInRupees = ride.baseFareInRupees,
            tipFareInRupees = ride.tipFareInRupees
        )

        _activePopup.value = popupData

        // Display floating overlay view if WindowManager permission is granted
        showNativeFloatingOverlay(popupData)

        autoDismissJob = scope.launch {
            kotlinx.coroutines.delay(popupData.autoDismissSeconds * 1000L)
            if (_activePopup.value?.bookingId == popupData.bookingId) {
                dismissPopup()
            }
        }
    }

    private fun showNativeFloatingOverlay(data: RidePopupData) {
        val ctx = appContext ?: return
        if (!PermissionUtils.isOverlayPermissionGranted(ctx)) return

        scope.launch(Dispatchers.Main) {
            try {
                val wm = ctx.getSystemService(android.content.Context.WINDOW_SERVICE) as? android.view.WindowManager ?: return@launch
                removeNativeFloatingOverlay()

                val cardView = android.widget.LinearLayout(ctx).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    setPadding(32, 24, 32, 24)
                    background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(0xFFFBF9F5.toInt()) // Natural Cream background
                        setStroke(3, 0xFF8A9A86.toInt()) // Natural Sage border
                        cornerRadius = 32f
                    }
                    elevation = 16f
                }

                // Top row: Status + Close 'X' button
                val headerRow = android.widget.LinearLayout(ctx).apply {
                    orientation = android.widget.LinearLayout.HORIZONTAL
                    layoutParams = android.widget.LinearLayout.LayoutParams(
                        android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                        android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    gravity = android.view.Gravity.CENTER_VERTICAL
                }

                val statusText = android.widget.TextView(ctx).apply {
                    val (icon, color) = when (data.decision) {
                        RuleDecision.ACCEPT -> "✅" to 0xFF2D5A27.toInt()
                        RuleDecision.REJECT -> "❌" to 0xFFB3261E.toInt()
                        RuleDecision.SKIP -> "⏭" to 0xFF436850.toInt()
                        RuleDecision.IGNORE -> "•" to 0xFF475569.toInt()
                    }
                    val label = when (data.decision) {
                        RuleDecision.ACCEPT -> "${data.platform.displayName.uppercase()} ACCEPTED"
                        RuleDecision.REJECT -> "${data.platform.displayName.uppercase()} REJECTED"
                        RuleDecision.SKIP -> "${data.platform.displayName.uppercase()} SKIPPED"
                        RuleDecision.IGNORE -> "${data.platform.displayName.uppercase()} IGNORED"
                    }
                    text = "$icon $label"
                    setTextColor(color)
                    textSize = 15f
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }

                val closeButton = android.widget.TextView(ctx).apply {
                    text = "✕"
                    setTextColor(0xFF1B3B22.toInt())
                    textSize = 18f
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    setPadding(16, 8, 16, 8)
                    setOnClickListener {
                        dismissPopup()
                    }
                }

                headerRow.addView(statusText)
                headerRow.addView(closeButton)
                cardView.addView(headerRow)

                // Info line: Fare | Pickup km | Drop km
                val fareInfo = android.widget.TextView(ctx).apply {
                    val pDist = if (data.pickupDistanceKm > 0f) "${data.pickupDistanceKm} km" else "—"
                    val dDist = if (data.dropDistanceKm > 0f) "${data.dropDistanceKm} km" else "—"
                    text = "₹${data.fareInRupees.toInt()} | Pickup $pDist | Drop $dDist"
                    setTextColor(0xFF1A2E1A.toInt())
                    textSize = 13f
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    setPadding(0, 8, 0, 4)
                }
                cardView.addView(fareInfo)

                // Location line: Drop / destination summary
                val locInfo = android.widget.TextView(ctx).apply {
                    val drop = if (data.dropArea.isNotBlank() && !data.dropArea.equals("Drop Area", ignoreCase = true)) data.dropArea else "Destination"
                    text = "Drop: $drop"
                    setTextColor(0xFF475569.toInt())
                    textSize = 12f
                    maxLines = 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }
                cardView.addView(locInfo)

                // If rejected or ignored, show reason
                if (data.decision == RuleDecision.REJECT || data.decision == RuleDecision.IGNORE) {
                    val reasonText = android.widget.TextView(ctx).apply {
                        text = data.decisionReason
                        setTextColor(if (data.decision == RuleDecision.REJECT) 0xFFB3261E.toInt() else 0xFF64748B.toInt())
                        textSize = 11f
                        setPadding(0, 4, 0, 0)
                        maxLines = 2
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    }
                    cardView.addView(reasonText)
                }

                val layoutType = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    android.view.WindowManager.LayoutParams.TYPE_PHONE
                }

                val params = android.view.WindowManager.LayoutParams(
                    (ctx.resources.displayMetrics.widthPixels * 0.92f).toInt(),
                    android.view.WindowManager.LayoutParams.WRAP_CONTENT,
                    layoutType,
                    android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    android.graphics.PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL
                    y = (80 * ctx.resources.displayMetrics.density).toInt() // Top margin so it does NOT cover bottom controls
                }

                wm.addView(cardView, params)
                floatingView = cardView
            } catch (e: Exception) {
                android.util.Log.w("RideOverlayManager", "Failed to add native floating overlay view", e)
            }
        }
    }

    private fun removeNativeFloatingOverlay() {
        val view = floatingView ?: return
        val ctx = appContext ?: return
        try {
            val wm = ctx.getSystemService(android.content.Context.WINDOW_SERVICE) as? android.view.WindowManager
            wm?.removeView(view)
        } catch (_: Exception) {
        } finally {
            floatingView = null
        }
    }

    override fun dismissOverlay() {
        dismissPopup()
    }

    fun dismissPopup() {
        autoDismissJob?.cancel()
        autoDismissJob = null
        _activePopup.value = null

        scope.launch(Dispatchers.Main) {
            removeNativeFloatingOverlay()
        }
        android.util.Log.i("RideOverlayManager", "Popup dismissed. Ride Boss processing resumed.")
    }
}
