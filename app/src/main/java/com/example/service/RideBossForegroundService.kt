package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.repository.AppUpdatePolicyRepository
import com.example.repository.UpdateEligibility
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive

/**
 * Native Android Foreground Service for continuous, battery-optimized ride rule processing.
 * Keeps Ride Boss alive in the background with an ongoing status notification.
 */
class RideBossForegroundService : Service() {
    private val runtimeScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    companion object {
        private const val TAG = "RideBossForeground"
        const val CHANNEL_ID = "ride_boss_monitoring_channel"
        const val NOTIFICATION_ID = 4001

        const val ACTION_START = "com.example.action.START_MONITORING"
        const val ACTION_STOP = "com.example.action.STOP_MONITORING"

        // Legacy lifecycle compatibility flag. RuntimeHealthMonitor remains the source of truth
        // for whether the engine is actually HEALTHY.
        var isRunning: Boolean = false

        fun setRunningForTesting(running: Boolean) {
            isRunning = running
        }

        fun startMonitoring(context: Context): Boolean {
            val eligibility = AppUpdatePolicyRepository.getInstance(context).current()
            if (eligibility != UpdateEligibility.SUPPORTED && eligibility != UpdateEligibility.OPTIONAL) return false
            RideOverlayManager.getInstance().attachContext(context.applicationContext)
            val intent = Intent(context, RideBossForegroundService::class.java).apply {
                action = ACTION_START
            }
            return try {
                createNotificationChannel(context)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                // This records that Android accepted the service-start request. It deliberately
                // does not mark RuntimeHealth HEALTHY; onStartCommand reports actual FGS health.
                isRunning = true
                true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start monitoring service", e)
                isRunning = false
                RideRuntime.health.foreground(false)
                false
            }
        }

        fun stopMonitoring(context: Context) {
            isRunning = false
            RideRuntime.health.foreground(false)
            val intent = Intent(context, RideBossForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
                val manager = context.getSystemService(NotificationManager::class.java)
                manager?.cancel(NOTIFICATION_ID)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to send stop intent to service", e)
            }
        }

        fun createNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "Ride Boss Background Service",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Notifies when Ride Boss is actively analyzing ride offers."
                        setShowBadge(false)
                    }
                    val manager = context.getSystemService(NotificationManager::class.java)
                    manager?.createNotificationChannel(channel)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to create notification channel", e)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        RideOverlayManager.getInstance().attachContext(applicationContext)
        AppUpdatePolicyRepository.getInstance(applicationContext).current()
        createNotificationChannel(this)
        runtimeScope.launch {
            com.example.repository.RidePreferencesRepository(applicationContext).isRideBossRunning
                .recoverRuntimeFlow { RideRuntime.health.recovering() }
                .collect { enabled ->
                    val allowed = AppUpdatePolicyRepository.getInstance(applicationContext).current()
                    val canRun = enabled && (allowed == UpdateEligibility.SUPPORTED || allowed == UpdateEligibility.OPTIONAL)
                    RideRuntime.health.request(canRun)
                    com.example.repository.RidePreferencesRepository.isRideBossRunningFast = canRun
                    if (!canRun) stopSelf()
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val eligibility = AppUpdatePolicyRepository.getInstance(applicationContext).current()
        if (eligibility != UpdateEligibility.SUPPORTED && eligibility != UpdateEligibility.OPTIONAL) {
            isRunning = false
            RideRuntime.health.request(false)
            RideRuntime.health.foreground(false)
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_STOP -> {
                isRunning = false
                RideRuntime.health.foreground(false)
                try {
                    val manager = getSystemService(NotificationManager::class.java)
                    manager?.cancel(NOTIFICATION_ID)
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } catch (e: Exception) {
                    Log.e(TAG, "Error stopping foreground service", e)
                }
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                try {
                    createNotificationChannel(this)
                    val notification = buildNotification("Ride Boss Active — Monitoring incoming orders")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ServiceCompat.startForeground(
                            this,
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                    val manager = getSystemService(NotificationManager::class.java)
                    manager?.notify(NOTIFICATION_ID, notification)
                    isRunning = true
                    RideRuntime.health.foreground(true)
                } catch (e: Exception) {
                    Log.e(TAG, "Error promoting to foreground service", e)
                    isRunning = false
                    RideRuntime.health.foreground(false)
                    try {
                        stopSelf()
                    } catch (_: Exception) {}
                    return START_NOT_STICKY
                }
            }
        }
        runtimeScope.launch {
            val updatePolicy = AppUpdatePolicyRepository.getInstance(applicationContext)
            var nextRemoteCheck = System.currentTimeMillis() + 15L * 60_000L
            while (kotlinx.coroutines.currentCoroutineContext().isActive) {
                kotlinx.coroutines.delay(60_000L)
                // Low-frequency refresh works even if the Activity/ViewModel is gone.
                // Never fetch from an Accessibility event, detection or Accept path.
                if (System.currentTimeMillis() >= nextRemoteCheck) {
                    nextRemoteCheck = System.currentTimeMillis() + 15L * 60_000L
                    try {
                        val session = com.example.network.SessionManager(applicationContext)
                        val api = com.example.network.NetworkClient.getApiService(session)
                        val result = com.example.repository.AppConfigRepository(api).fetchAppConfig()
                        val policy = result.getOrNull()?.versionPolicy
                        if (policy != null && policy.latestVersionCode > 0) updatePolicy.acceptVerified(policy)
                    } catch (e: Exception) {
                        Log.w(TAG, "Background update-policy refresh unavailable", e)
                    }
                }
                val state = updatePolicy.current()
                if (state != UpdateEligibility.SUPPORTED && state != UpdateEligibility.OPTIONAL) {
                    RideRuntime.health.request(false)
                    RideAccessibilityService.suspendPendingAutomationForUpdate()
                    com.example.repository.RidePreferencesRepository.isRideBossRunningFast = false
                    try { com.example.repository.RidePreferencesRepository(applicationContext).setRideBossRunning(false) } catch (_: Exception) {}
                    stopMonitoring(applicationContext)
                    break
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        RideRuntime.health.foreground(false)
        runtimeScope.cancel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Ride Boss Background Service",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Notifies when Ride Boss is actively analyzing ride offers."
                    setShowBadge(false)
                }
                val manager = getSystemService(NotificationManager::class.java)
                manager?.createNotificationChannel(channel)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to create notification channel", e)
            }
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Ride Boss")
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }
}
