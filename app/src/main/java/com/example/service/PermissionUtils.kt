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
import android.text.TextUtils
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
     * Checks whether the RideAccessibilityService is active or enabled in system settings.
     * Uses multiple detection layers (in-memory connection state, AccessibilityManager system service,
     * and Settings.Secure provider) to reliably detect enabled state across Android 14/15/16 and Samsung devices.
     */
    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        // Layer 1: In-memory live service connection
        if (RideAccessibilityService.isServiceConnected) return true

        // Layer 2: System AccessibilityManager enabled services query
        try {
            val accessibilityManager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            if (accessibilityManager != null) {
                val enabledServices = accessibilityManager.getEnabledAccessibilityServiceList(
                    AccessibilityServiceInfo.FEEDBACK_ALL_MASK or AccessibilityServiceInfo.FEEDBACK_GENERIC
                )
                if (enabledServices != null) {
                    for (serviceInfo in enabledServices) {
                        val sInfo = serviceInfo.resolveInfo?.serviceInfo
                        val serviceName = sInfo?.name ?: serviceInfo.id ?: ""
                        val pkgName = sInfo?.packageName ?: ""
                        if (serviceName.contains("RideAccessibilityService", ignoreCase = true) ||
                            serviceInfo.id?.contains("RideAccessibilityService", ignoreCase = true) == true ||
                            (pkgName.equals(context.packageName, ignoreCase = true) && serviceName.contains("RideAccessibility", ignoreCase = true))
                        ) {
                            return true
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("PermissionUtils", "Error querying AccessibilityManager", e)
        }

        // Layer 3: Settings.Secure provider fallback
        try {
            val expectedComponentName = ComponentName(context, RideAccessibilityService::class.java)
            val expectedFlatName = expectedComponentName.flattenToString()
            val expectedShortFlatName = expectedComponentName.flattenToShortString()

            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
            if (!enabledServices.isNullOrEmpty()) {
                val splitter = TextUtils.SimpleStringSplitter(':')
                splitter.setString(enabledServices)
                while (splitter.hasNext()) {
                    val service = splitter.next()
                    if (service.equals(expectedFlatName, ignoreCase = true) ||
                        service.equals(expectedShortFlatName, ignoreCase = true) ||
                        service.contains("RideAccessibilityService", ignoreCase = true) ||
                        (service.contains(context.packageName, ignoreCase = true) && service.contains("RideAccessibility", ignoreCase = true))
                    ) {
                        return true
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("PermissionUtils", "Error reading ENABLED_ACCESSIBILITY_SERVICES", e)
        }

        return false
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
