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
import com.example.model.RidePlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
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
        val FASTEST_MODE = booleanPreferencesKey("fastest_mode_enabled")
        val AUTO_REJECT_BAD_ORDERS = booleanPreferencesKey("auto_reject_bad_orders_enabled")
        val RAPIDO_ENABLED = booleanPreferencesKey("rapido_enabled")
        val UBER_ENABLED = booleanPreferencesKey("uber_enabled")
        val OLA_ENABLED = booleanPreferencesKey("ola_enabled")
        val AUTO_ACCEPT_ENABLED = booleanPreferencesKey("auto_accept_enabled")
        val SOUND_ALERTS_ENABLED = booleanPreferencesKey("sound_alerts_enabled")
    }

    val soundAlertsEnabled: Flow<Boolean> = context.dataStore.data.map { it[Keys.SOUND_ALERTS_ENABLED] ?: true }
    val isTutorialCompleted: Flow<Boolean> = context.dataStore.data.map { it[Keys.TUTORIAL_COMPLETED] ?: false }
    val isRideBossRunning: Flow<Boolean> = context.dataStore.data.map { it[Keys.RIDE_BOSS_RUNNING] ?: false }

    val filterConfig: Flow<RideFilterConfig> = context.dataStore.data.map { prefs ->
        val mode = try { FilterMode.valueOf(prefs[Keys.FILTER_MODE] ?: FilterMode.BOTH.name) } catch (_: Exception) { FilterMode.BOTH }
        val minFare = prefs[Keys.FARE_MIN].let { if (it == "DISABLED") null else it?.toFloatOrNull() ?: 70f }
        val maxFare = prefs[Keys.FARE_MAX].let { if (it == "DISABLED") null else it?.toFloatOrNull() ?: 999f }
        val maxPickup = prefs[Keys.MAX_PICKUP_KM].let { if (it == "DISABLED") null else it?.toFloatOrNull() ?: 3.0f }
        val maxDrop = prefs[Keys.MAX_DROP_KM].let { if (it == "DISABLED") null else it?.toFloatOrNull() ?: 15.0f }
        RideFilterConfig(
            filterMode = mode,
            fareFilterConfig = FareFilterConfig(minFareRupees = minFare, maxFareRupees = maxFare),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = maxPickup, maxDropDistanceKm = maxDrop),
            isFastestModeEnabled = prefs[Keys.FASTEST_MODE] ?: false,
            isAutoRejectBadOrdersEnabled = prefs[Keys.AUTO_REJECT_BAD_ORDERS] ?: false,
            rapidoEnabled = prefs[Keys.RAPIDO_ENABLED] ?: true,
            uberEnabled = prefs[Keys.UBER_ENABLED] ?: true,
            olaEnabled = prefs[Keys.OLA_ENABLED] ?: true,
            autoAcceptEnabled = prefs[Keys.AUTO_ACCEPT_ENABLED] ?: true
        )
    }

    companion object { @Volatile var isRideBossRunningFast: Boolean = false }

    suspend fun setTutorialCompleted(completed: Boolean) = withContext(Dispatchers.IO) { context.dataStore.edit { it[Keys.TUTORIAL_COMPLETED] = completed } }
    suspend fun setRideBossRunning(running: Boolean) = withContext(Dispatchers.IO) {
        context.dataStore.edit { it[Keys.RIDE_BOSS_RUNNING] = running }
        isRideBossRunningFast = running
        com.example.service.RideRuntime.health.request(running)
    }

    suspend fun updateFilterConfig(config: RideFilterConfig) = withContext(Dispatchers.IO) {
        context.dataStore.edit { prefs ->
            prefs[Keys.FILTER_MODE] = config.filterMode.name
            prefs[Keys.FARE_MIN] = config.fareFilterConfig.minFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.FARE_MAX] = config.fareFilterConfig.maxFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.MAX_PICKUP_KM] = config.distanceFilterConfig.maxPickupDistanceKm?.toString() ?: "DISABLED"
            prefs[Keys.MAX_DROP_KM] = config.distanceFilterConfig.maxDropDistanceKm?.toString() ?: "DISABLED"
            prefs[Keys.FASTEST_MODE] = config.isFastestModeEnabled
            prefs[Keys.AUTO_REJECT_BAD_ORDERS] = config.isAutoRejectBadOrdersEnabled
            // Persist the user's actual platform selections; never force Uber/Ola off while saving filters.
            prefs[Keys.RAPIDO_ENABLED] = config.rapidoEnabled
            prefs[Keys.UBER_ENABLED] = config.uberEnabled
            prefs[Keys.OLA_ENABLED] = config.olaEnabled
            prefs[Keys.AUTO_ACCEPT_ENABLED] = config.autoAcceptEnabled
        }
    }

    suspend fun setPlatformEnabled(platform: RidePlatform, enabled: Boolean) = withContext(Dispatchers.IO) {
        context.dataStore.edit { prefs ->
            when (platform) {
                RidePlatform.RAPIDO -> prefs[Keys.RAPIDO_ENABLED] = enabled
                RidePlatform.UBER -> prefs[Keys.UBER_ENABLED] = enabled
                RidePlatform.OLA -> prefs[Keys.OLA_ENABLED] = enabled
            }
        }
    }

    suspend fun setAutoAcceptEnabled(enabled: Boolean) = withContext(Dispatchers.IO) { context.dataStore.edit { it[Keys.AUTO_ACCEPT_ENABLED] = enabled } }
    suspend fun setSoundAlertsEnabled(enabled: Boolean) = withContext(Dispatchers.IO) { context.dataStore.edit { it[Keys.SOUND_ALERTS_ENABLED] = enabled } }
}