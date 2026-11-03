package com.example.service

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

enum class MissingPermissionType(
    val title: String,
    val description: String,
    val actionText: String
) {
    ACCESSIBILITY(
        title = "Accessibility Permission Required",
        description = "Ride Boss requires Accessibility service to detect and evaluate incoming ride offers from driver apps in real-time.",
        actionText = "Open Accessibility Settings"
    ),
    OVERLAY(
        title = "Display Over Other Apps Required",
        description = "Ride Boss requires Overlay permission to display instant ride recommendation popups over partner apps.",
        actionText = "Open Overlay Settings"
    ),
    NOTIFICATION(
        title = "Notification Permission Required",
        description = "Ride Boss requires Notification permission to run the background monitoring service reliably.",
        actionText = "Open Notification Settings"
    )
}

object PermissionUtils {

    /**
     * An active binding is definitive evidence. Android Settings may also show the service
     * enabled before the OS has actually bound it (especially after a process restart).
     * The runtime health monitor separately requires onServiceConnected() before RUNNING.
     */
    fun isAccessibilityServiceEnabled(context: Context): Boolean =
        RideAccessibilityService.isServiceConnected || isAccessibilityServiceEnabledInSettings(context)

    /**
     * Check only THIS app's exact AccessibilityService component. Never accept a
     * similarly named service installed by another app.
     *
     * AccessibilityManager and Settings.Secure are alternative Android-provided views
     * of the user's enabled setting; OEM builds may expose only one of them.
     */
    internal fun isAccessibilityServiceEnabledInSettings(context: Context): Boolean {
        try {
            val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            val enabledServices = manager?.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK
            ).orEmpty()
            if (enabledServices.any { info ->
                    matchesRideAccessibilityService(context, info.id) ||
                        info.resolveInfo?.serviceInfo?.let { resolved ->
                            matchesRideAccessibilityService(
                                context, "${resolved.packageName}/${resolved.name}"
                            )
                        } == true
                }) return true
        } catch (e: Exception) {
            Log.w("PermissionUtils", "Error querying AccessibilityManager", e)
        }

        try {
            val configured = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            if (configured.split(':').any { matchesRideAccessibilityService(context, it) }) {
                return true
            }
        } catch (e: Exception) {
            Log.w("PermissionUtils", "Error reading ENABLED_ACCESSIBILITY_SERVICES", e)
        }
        return false
    }

    internal fun matchesRideAccessibilityService(context: Context, flattened: String?): Boolean {
        val actual = ComponentName.unflattenFromString(flattened?.trim().orEmpty()) ?: return false
        val expected = ComponentName(context, RideAccessibilityService::class.java)
        return actual == expected
    }

    /**
     * Checks if Display Over Other Apps (SYSTEM_ALERT_WINDOW) is granted.
     */
    fun isOverlayPermissionGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }
    }

    /**
     * Checks if Notification permission is enabled.
     */
    fun isNotificationPermissionGranted(context: Context): Boolean {
        val areEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            hasPermission || areEnabled
        } else {
            areEnabled
        }
    }

    /**
     * Evaluates required permissions in strict sequence:
     * 1. Accessibility -> 2. Overlay -> 3. Notification
     * Returns the first missing permission, or null if all required permissions are granted.
     */
    fun getFirstMissingPermission(context: Context): MissingPermissionType? {
        if (!isAccessibilityServiceEnabled(context)) {
            return MissingPermissionType.ACCESSIBILITY
        }
        if (!isOverlayPermissionGranted(context)) {
            return MissingPermissionType.OVERLAY
        }
        if (!isNotificationPermissionGranted(context)) {
            return MissingPermissionType.NOTIFICATION
        }
        return null
    }

    /**
     * Directs the user to the exact Android settings screen corresponding to the missing permission.
     */
    fun openPermissionSettings(context: Context, type: MissingPermissionType) {
        val intent = when (type) {
            MissingPermissionType.ACCESSIBILITY -> {
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
            }
            MissingPermissionType.OVERLAY -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}")
                    ).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                } else {
                    Intent(Settings.ACTION_SETTINGS).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                }
            }
            MissingPermissionType.NOTIFICATION -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                } else {
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                }
            }
        }

        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                val fallbackIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(fallbackIntent)
            } catch (_: Exception) {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK })
            }
        }
    }
}
