package com.example.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.DistanceFilterConfig
import com.example.model.FareFilterConfig
import com.example.model.FilterMode
import com.example.model.RideFilterConfig
import com.example.network.model.UserSettingsBackupDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ride_boss_prefs")

class RidePreferencesRepository(private val context: Context) {

    private object Keys {
        val TUTORIAL_COMPLETED = booleanPreferencesKey("tutorial_completed")
        val RIDE_BOSS_RUNNING = booleanPreferencesKey("ride_boss_running")

        val FILTER_MODE = stringPreferencesKey("filter_mode_setting")
        val FARE_MIN = stringPreferencesKey("fare_min_val")
        val FARE_MAX = stringPreferencesKey("fare_max_val")
        val MAX_PICKUP_KM = stringPreferencesKey("max_pickup_km_val")
        val MAX_DROP_KM = stringPreferencesKey("max_drop_km_val")

        val FILTER2_ENABLED = booleanPreferencesKey("filter2_enabled")
        val FILTER2_FARE_MIN = stringPreferencesKey("filter2_fare_min_val")
        val FILTER2_MAX_PICKUP_KM = stringPreferencesKey("filter2_max_pickup_km_val")
        val FILTER2_MAX_DROP_KM = stringPreferencesKey("filter2_max_drop_km_val")

        val FASTEST_MODE = booleanPreferencesKey("fastest_mode_enabled")
        val AUTO_REJECT_BAD_ORDERS = booleanPreferencesKey("auto_reject_bad_orders_enabled")
        val AUTO_DECLINE_BAD_RIDES = booleanPreferencesKey("auto_decline_bad_rides_enabled")
        val BUNDLE_ORDERS_ENABLED = booleanPreferencesKey("bundle_orders_enabled")

        val RAPIDO_ENABLED = booleanPreferencesKey("rapido_enabled")
        val UBER_ENABLED = booleanPreferencesKey("uber_enabled")
        val OLA_ENABLED = booleanPreferencesKey("ola_enabled")
        val AUTO_ACCEPT_ENABLED = booleanPreferencesKey("auto_accept_enabled")

        val SOUND_ALERTS_ENABLED = booleanPreferencesKey("sound_alerts_enabled")
    }

    val soundAlertsEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.SOUND_ALERTS_ENABLED] ?: true
    }

    val isTutorialCompleted: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.TUTORIAL_COMPLETED] ?: false
    }

    val isRideBossRunning: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.RIDE_BOSS_RUNNING] ?: false
    }

    val filterConfig: Flow<RideFilterConfig> = context.dataStore.data.map { prefs ->
        val mode = try {
            FilterMode.valueOf(prefs[Keys.FILTER_MODE] ?: FilterMode.BOTH.name)
        } catch (_: Exception) {
            FilterMode.BOTH
        }

        val hasMinFare = prefs[Keys.FARE_MIN]
        val minFare = when {
            hasMinFare == "DISABLED" -> null
            hasMinFare != null -> hasMinFare.toFloatOrNull()
            else -> 80f
        }

        val hasMaxFare = prefs[Keys.FARE_MAX]
        val maxFare = when {
            hasMaxFare == "DISABLED" -> null
            hasMaxFare != null -> hasMaxFare.toFloatOrNull()
            else -> null
        }

        val hasMaxPickup = prefs[Keys.MAX_PICKUP_KM]
        val maxPickup = when {
            hasMaxPickup == "DISABLED" -> null
            hasMaxPickup != null -> hasMaxPickup.toFloatOrNull()
            else -> 0.7f
        }

        val hasMaxDrop = prefs[Keys.MAX_DROP_KM]
        val maxDrop = when {
            hasMaxDrop == "DISABLED" -> null
            hasMaxDrop != null -> hasMaxDrop.toFloatOrNull()
            else -> 6.0f
        }

        val filter2Enabled = prefs[Keys.FILTER2_ENABLED] ?: false

        val rawFilter2MinFare = prefs[Keys.FILTER2_FARE_MIN]
        val filter2MinFare = when {
            rawFilter2MinFare == "DISABLED" -> null
            rawFilter2MinFare != null -> rawFilter2MinFare.toFloatOrNull()
            else -> 80f
        }

        val rawFilter2MaxPickup = prefs[Keys.FILTER2_MAX_PICKUP_KM]
        val filter2MaxPickup = when {
            rawFilter2MaxPickup == "DISABLED" -> null
            rawFilter2MaxPickup != null -> rawFilter2MaxPickup.toFloatOrNull()
            else -> 0.7f
        }

        val rawFilter2MaxDrop = prefs[Keys.FILTER2_MAX_DROP_KM]
        val filter2MaxDrop = when {
            rawFilter2MaxDrop == "DISABLED" -> null
            rawFilter2MaxDrop != null -> rawFilter2MaxDrop.toFloatOrNull()
            else -> 6.0f
        }

        val isFastest = prefs[Keys.FASTEST_MODE] ?: false
        val isAutoReject = prefs[Keys.AUTO_REJECT_BAD_ORDERS] ?: false
        val isAutoDecline = prefs[Keys.AUTO_DECLINE_BAD_RIDES] ?: false
        val isBundleOrdersEnabled = prefs[Keys.BUNDLE_ORDERS_ENABLED] ?: false
        val rapido = prefs[Keys.RAPIDO_ENABLED] ?: true
        val uber = prefs[Keys.UBER_ENABLED] ?: true // Live automation gated by UberAdapter.IS_EXPERIMENTAL_LIVE_ENABLED
        val ola = prefs[Keys.OLA_ENABLED] ?: true // Live automation gated by OlaAdapter.IS_EXPERIMENTAL_LIVE_ENABLED
        val autoAccept = prefs[Keys.AUTO_ACCEPT_ENABLED] ?: true

        RideFilterConfig(
            filterMode = mode,
            fareFilterConfig = FareFilterConfig(
                minFareRupees = minFare,
                maxFareRupees = maxFare
            ),
            distanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = maxPickup,
                maxDropDistanceKm = maxDrop
            ),
            isFilter2Enabled = filter2Enabled,
            filter2FareFilterConfig = FareFilterConfig(
                minFareRupees = filter2MinFare,
                maxFareRupees = null
            ),
            filter2DistanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = filter2MaxPickup,
                maxDropDistanceKm = filter2MaxDrop
            ),
            isFastestModeEnabled = isFastest,
            isAutoRejectBadOrdersEnabled = isAutoReject,
            isAutoDeclineBadRidesEnabled = isAutoDecline,
            isBundleOrdersEnabled = isBundleOrdersEnabled,
            rapidoEnabled = rapido,
            uberEnabled = uber,
            olaEnabled = ola,
            autoAcceptEnabled = autoAccept,
            hasSavedMaxPickupDistance = hasMaxPickup != null,
            hasSavedMaxDropDistance = hasMaxDrop != null
        )
    }

    companion object {
        @Volatile
        var isRideBossRunningFast: Boolean = false
    }

    suspend fun setTutorialCompleted(completed: Boolean) = withContext(Dispatchers.IO) {
        context.dataStore.edit { it[Keys.TUTORIAL_COMPLETED] = completed }
    }

    suspend fun setRideBossRunning(running: Boolean) = withContext(Dispatchers.IO) {
        context.dataStore.edit { it[Keys.RIDE_BOSS_RUNNING] = running }
        isRideBossRunningFast = running
        com.example.service.RideRuntime.health.request(running)
    }

    suspend fun updateFilterConfig(config: RideFilterConfig) = withContext(Dispatchers.IO) {
        context.dataStore.edit { prefs ->
            prefs[Keys.FILTER_MODE] = config.filterMode.name

            if (config.fareFilterConfig.minFareRupees != null) {
                prefs[Keys.FARE_MIN] = config.fareFilterConfig.minFareRupees.toString()
            } else {
                prefs[Keys.FARE_MIN] = "DISABLED"
            }

            if (config.fareFilterConfig.maxFareRupees != null) {
                prefs[Keys.FARE_MAX] = config.fareFilterConfig.maxFareRupees.toString()
            } else {
                prefs[Keys.FARE_MAX] = "DISABLED"
            }

            if (config.distanceFilterConfig.maxPickupDistanceKm != null) {
                prefs[Keys.MAX_PICKUP_KM] = config.distanceFilterConfig.maxPickupDistanceKm.toString()
            } else {
                prefs[Keys.MAX_PICKUP_KM] = "DISABLED"
            }

            if (config.distanceFilterConfig.maxDropDistanceKm != null) {
                prefs[Keys.MAX_DROP_KM] = config.distanceFilterConfig.maxDropDistanceKm.toString()
            } else {
                prefs[Keys.MAX_DROP_KM] = "DISABLED"
            }

            prefs[Keys.FILTER2_ENABLED] = config.isFilter2Enabled
            prefs[Keys.FILTER2_FARE_MIN] = config.filter2FareFilterConfig.minFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.FILTER2_MAX_PICKUP_KM] = config.filter2DistanceFilterConfig.maxPickupDistanceKm?.toString() ?: "DISABLED"
            prefs[Keys.FILTER2_MAX_DROP_KM] = config.filter2DistanceFilterConfig.maxDropDistanceKm?.toString() ?: "DISABLED"

            prefs[Keys.FASTEST_MODE] = config.isFastestModeEnabled
            prefs[Keys.AUTO_REJECT_BAD_ORDERS] = config.isAutoRejectBadOrdersEnabled
            prefs[Keys.AUTO_DECLINE_BAD_RIDES] = config.isAutoDeclineBadRidesEnabled
            prefs[Keys.BUNDLE_ORDERS_ENABLED] = config.isBundleOrdersEnabled
            prefs[Keys.RAPIDO_ENABLED] = config.rapidoEnabled
            prefs[Keys.UBER_ENABLED] = config.uberEnabled
            prefs[Keys.OLA_ENABLED] = config.olaEnabled
            prefs[Keys.AUTO_ACCEPT_ENABLED] = config.autoAcceptEnabled
        }
    }

    suspend fun setAutoAcceptEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        context.dataStore.edit { it[Keys.AUTO_ACCEPT_ENABLED] = enabled }
    }

    suspend fun setSoundAlertsEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        context.dataStore.edit { it[Keys.SOUND_ALERTS_ENABLED] = enabled }
    }


    suspend fun createBackupSnapshot(): UserSettingsBackupDto = withContext(Dispatchers.IO) {
        val config = filterConfig.first()
        UserSettingsBackupDto(
            tutorialCompleted = isTutorialCompleted.first(),
            filterMode = config.filterMode.name,
            minFareRupees = config.fareFilterConfig.minFareRupees,
            maxFareRupees = config.fareFilterConfig.maxFareRupees,
            maxPickupDistanceKm = config.distanceFilterConfig.maxPickupDistanceKm,
            maxDropDistanceKm = config.distanceFilterConfig.maxDropDistanceKm,
            filter2Enabled = config.isFilter2Enabled,
            filter2MinFareRupees = config.filter2FareFilterConfig.minFareRupees,
            filter2MaxPickupDistanceKm = config.filter2DistanceFilterConfig.maxPickupDistanceKm,
            filter2MaxDropDistanceKm = config.filter2DistanceFilterConfig.maxDropDistanceKm,
            fastestModeEnabled = config.isFastestModeEnabled,
            autoRejectBadOrdersEnabled = config.isAutoRejectBadOrdersEnabled,
            autoDeclineBadRidesEnabled = config.isAutoDeclineBadRidesEnabled,
            bundleOrdersEnabled = config.isBundleOrdersEnabled,
            rapidoEnabled = config.rapidoEnabled,
            uberEnabled = config.uberEnabled,
            olaEnabled = config.olaEnabled,
            autoAcceptEnabled = config.autoAcceptEnabled,
            soundAlertsEnabled = soundAlertsEnabled.first()
        )
    }

    suspend fun restoreBackupSnapshot(snapshot: UserSettingsBackupDto) = withContext(Dispatchers.IO) {
        context.dataStore.edit { prefs ->
            prefs[Keys.TUTORIAL_COMPLETED] = snapshot.tutorialCompleted

            val mode = try {
                FilterMode.valueOf(snapshot.filterMode)
            } catch (_: Exception) {
                FilterMode.BOTH
            }
            prefs[Keys.FILTER_MODE] = mode.name

            prefs[Keys.FARE_MIN] = snapshot.minFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.FARE_MAX] = snapshot.maxFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.MAX_PICKUP_KM] = snapshot.maxPickupDistanceKm?.toString() ?: "DISABLED"
            prefs[Keys.MAX_DROP_KM] = snapshot.maxDropDistanceKm?.toString() ?: "DISABLED"

            prefs[Keys.FILTER2_ENABLED] = snapshot.filter2Enabled
            prefs[Keys.FILTER2_FARE_MIN] = snapshot.filter2MinFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.FILTER2_MAX_PICKUP_KM] = snapshot.filter2MaxPickupDistanceKm?.toString() ?: "DISABLED"
            prefs[Keys.FILTER2_MAX_DROP_KM] = snapshot.filter2MaxDropDistanceKm?.toString() ?: "DISABLED"

            prefs[Keys.FASTEST_MODE] = snapshot.fastestModeEnabled
            prefs[Keys.AUTO_REJECT_BAD_ORDERS] = snapshot.autoRejectBadOrdersEnabled
            prefs[Keys.AUTO_DECLINE_BAD_RIDES] = snapshot.autoDeclineBadRidesEnabled
            prefs[Keys.BUNDLE_ORDERS_ENABLED] = snapshot.bundleOrdersEnabled
            prefs[Keys.RAPIDO_ENABLED] = snapshot.rapidoEnabled
            prefs[Keys.UBER_ENABLED] = snapshot.uberEnabled
            prefs[Keys.OLA_ENABLED] = snapshot.olaEnabled
            prefs[Keys.AUTO_ACCEPT_ENABLED] = snapshot.autoAcceptEnabled
            prefs[Keys.SOUND_ALERTS_ENABLED] = snapshot.soundAlertsEnabled

            // A reinstall or restore must never auto-start the automation runtime.
            // Android permissions/accessibility can change across reinstalls.
            prefs[Keys.RIDE_BOSS_RUNNING] = false
        }
        isRideBossRunningFast = false
        com.example.service.RideRuntime.health.request(false)
    }

    suspend fun resetUserScopedSettingsToDefaults() = withContext(Dispatchers.IO) {
        restoreBackupSnapshot(UserSettingsBackupDto())
    }
}
