package com.example.repository

import android.content.Context
import android.os.Build
import android.content.pm.PackageManager
import com.example.network.model.VersionPolicyDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class UpdateEligibility { SUPPORTED, OPTIONAL, MANDATORY, VERIFY_REQUIRED }

/**
 * Version eligibility checked at app/service lifecycle boundaries, NEVER via network
 * on the Rapido order processing/click path. Verified minimum survives offline/restart.
 */
class AppUpdatePolicyRepository private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("ride_boss_update_policy", Context.MODE_PRIVATE)
    private val installedCode: Long = installedVersionCode(context)

    private val _state = MutableStateFlow(eligibilityFromCache(System.currentTimeMillis()))
    val state: StateFlow<UpdateEligibility> = _state

    companion object {
        const val GRACE_MS = 24L * 60L * 60L * 1000L
        @Volatile private var instance: AppUpdatePolicyRepository? = null
        @Volatile private var permitted = false

        fun getInstance(context: Context): AppUpdatePolicyRepository =
            instance ?: synchronized(this) {
                instance ?: AppUpdatePolicyRepository(context.applicationContext).also {
                    instance = it
                    permitted = it._state.value == UpdateEligibility.SUPPORTED ||
                        it._state.value == UpdateEligibility.OPTIONAL
                }
            }

        fun isAutomationAllowedFast(): Boolean = permitted

        fun installedVersionCode(context: Context): Long {
            val info = if (Build.VERSION.SDK_INT >= 33) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        }

        fun classify(installed: Long, min: Long, latest: Long): UpdateEligibility = when {
            installed < min -> UpdateEligibility.MANDATORY
            installed < latest -> UpdateEligibility.OPTIONAL
            else -> UpdateEligibility.SUPPORTED
        }

        fun cacheEligibility(
            installed: Long, min: Long, latest: Long, verifiedAt: Long, now: Long
        ): UpdateEligibility {
            if (min >= 1 && installed < min) return UpdateEligibility.MANDATORY
            if (min < 1 || latest < min || verifiedAt <= 0 || now < verifiedAt) return UpdateEligibility.VERIFY_REQUIRED
            if (now - verifiedAt > GRACE_MS) return UpdateEligibility.VERIFY_REQUIRED
            return classify(installed, min, latest)
        }
    }

    private fun eligibilityFromCache(now: Long): UpdateEligibility {
        val min = prefs.getLong("min_version", 0L)
        val latest = prefs.getLong("latest_version", 0L)
        val verifiedAt = prefs.getLong("verified_at", 0L)
        return cacheEligibility(installedCode, min, latest, verifiedAt, now)
    }

    @Synchronized fun current(): UpdateEligibility {
        val status = eligibilityFromCache(System.currentTimeMillis())
        publish(status)
        return status
    }

    @Synchronized fun acceptVerified(policy: VersionPolicyDto): UpdateEligibility {
        val latest = policy.latestVersionCode.toLong()
        val min = policy.minSupportedVersion.toLong()
        if (min < 1 || latest < min) return current()
        // Do not let stale/split responses silently reduce an already received block.
        val cachedMin = prefs.getLong("min_version", 0L)
        val acceptedMin = maxOf(min, cachedMin)
        val acceptedLatest = maxOf(latest, acceptedMin)
        prefs.edit()
            .putLong("min_version", acceptedMin)
            .putLong("latest_version", acceptedLatest)
            .putLong("verified_at", System.currentTimeMillis())
            .apply()
        val result = eligibilityFromCache(System.currentTimeMillis())
        publish(result)
        return result
    }

    @Synchronized private fun publish(value: UpdateEligibility) {
        // Publish eligibility after writing the persisted state.
        permitted = value == UpdateEligibility.SUPPORTED || value == UpdateEligibility.OPTIONAL
        _state.value = value
    }
}
