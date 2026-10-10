package com.example.repository

import android.content.Context
import android.os.Build
import android.content.pm.PackageManager
import android.util.Log
import com.example.network.DeviceVersionApi
import com.example.network.SessionManager
import com.example.network.model.DeviceAppVersionRequest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Reports the installed APK version only from safe application lifecycle points.
 * No network calls on the Rapido Accessibility/order detection/Accept path.
 */
class AppVersionReporter(
    context: Context,
    private val api: DeviceVersionApi,
    private val sessionManager: SessionManager,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("ride_boss_version_report", Context.MODE_PRIVATE)
    private val mutex = Mutex()

    companion object {
        const val SUCCESS_INTERVAL_MS = 24L * 60L * 60L * 1000L
        const val FAILURE_RETRY_MS = 15L * 60L * 1000L

        /** Pure decision for unit testing and for throttling repeated foreground events. */
        fun shouldReport(
            marker: String,
            lastSuccessMarker: String?,
            lastSuccessAt: Long,
            lastAttemptMarker: String?,
            lastAttemptAt: Long,
            now: Long,
        ): Boolean {
            if (marker == lastSuccessMarker && now >= lastSuccessAt &&
                now - lastSuccessAt < SUCCESS_INTERVAL_MS) return false
            if (marker == lastAttemptMarker && now >= lastAttemptAt &&
                now - lastAttemptAt < FAILURE_RETRY_MS) return false
            return true
        }
    }

    suspend fun reportIfDue() = mutex.withLock {
        val userId = sessionManager.getUserId() ?: return@withLock
        val token = sessionManager.getAccessToken()?.takeIf { it.isNotBlank() } ?: return@withLock
        try {
            // Read installed package metadata, not a manually maintained UI label.
            val packageInfo = if (Build.VERSION.SDK_INT >= 33) {
                appContext.packageManager.getPackageInfo(
                    appContext.packageName, PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.getPackageInfo(appContext.packageName, 0)
            }
            val versionCode = if (Build.VERSION.SDK_INT >= 28) {
                packageInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toLong()
            }
            val versionName = packageInfo.versionName ?: return@withLock
            val marker = "${userId}:${sessionManager.getInstallationUuid()}:${versionCode}:${versionName}"
            val now = clock()
            if (!shouldReport(
                    marker,
                    prefs.getString("success_marker", null),
                    prefs.getLong("success_at", 0),
                    prefs.getString("attempt_marker", null),
                    prefs.getLong("attempt_at", 0),
                    now,
                )) return@withLock

            prefs.edit().putString("attempt_marker", marker).putLong("attempt_at", now).apply()
            val response = api.reportDeviceAppVersion(
                "Bearer $token", DeviceAppVersionRequest(versionCode, versionName)
            )
            if (response.isSuccessful && response.body()?.success == true) {
                // A trusted Admin Test Device may return recorded=false: no customer record is mutated.
                prefs.edit().putString("success_marker", marker).putLong("success_at", now).apply()
            } else {
                Log.w("RideBossVersion", "Device app-version report deferred: HTTP ${response.code()}")
            }
        } catch (e: Exception) {
            Log.w("RideBossVersion", "Device app-version report deferred", e)
        }
    }
}
