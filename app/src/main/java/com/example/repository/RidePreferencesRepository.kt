package com.example.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.DistanceFilterConfig
import com.example.model.OutOfRangeAction
import com.example.model.RideFilterConfig
import com.example.model.RuleScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ride_boss_prefs")

class RidePreferencesRepository(private val context: Context) {

    private object Keys {
        val TUTORIAL_COMPLETED = booleanPreferencesKey("tutorial_completed")
        val RIDE_BOSS_RUNNING = booleanPreferencesKey("ride_boss_running")
        val OUT_OF_RANGE_ACTION = stringPreferencesKey("out_of_range_action")
        val RULE_SCOPE = stringPreferencesKey("rule_scope")

        val RAPIDO_ENABLED = booleanPreferencesKey("rapido_enabled")
        val UBER_ENABLED = booleanPreferencesKey("uber_enabled")
        val OLA_ENABLED = booleanPreferencesKey("ola_enabled")

        // Global Distance Limits
        val GLOBAL_DISTANCE_ENABLED = booleanPreferencesKey("global_dist_enabled")
        val GLOBAL_MIN_PICKUP = floatPreferencesKey("global_min_pickup")
        val GLOBAL_MAX_PICKUP = floatPreferencesKey("global_max_pickup")
        val GLOBAL_MIN_DROP = floatPreferencesKey("global_min_drop")
        val GLOBAL_MAX_DROP = floatPreferencesKey("global_max_drop")

        // Rapido Distance Limits
        val RAPIDO_DISTANCE_ENABLED = booleanPreferencesKey("rapido_dist_enabled")
        val RAPIDO_MIN_PICKUP = floatPreferencesKey("rapido_min_pickup")
        val RAPIDO_MAX_PICKUP = floatPreferencesKey("rapido_max_pickup")
        val RAPIDO_MIN_DROP = floatPreferencesKey("rapido_min_drop")
        val RAPIDO_MAX_DROP = floatPreferencesKey("rapido_max_drop")

        // Uber Distance Limits
        val UBER_DISTANCE_ENABLED = booleanPreferencesKey("uber_dist_enabled")
        val UBER_MIN_PICKUP = floatPreferencesKey("uber_min_pickup")
        val UBER_MAX_PICKUP = floatPreferencesKey("uber_max_pickup")
        val UBER_MIN_DROP = floatPreferencesKey("uber_min_drop")
        val UBER_MAX_DROP = floatPreferencesKey("uber_max_drop")

        // Ola Distance Limits
        val OLA_DISTANCE_ENABLED = booleanPreferencesKey("ola_dist_enabled")
        val OLA_MIN_PICKUP = floatPreferencesKey("ola_min_pickup")
        val OLA_MAX_PICKUP = floatPreferencesKey("ola_max_pickup")
        val OLA_MIN_DROP = floatPreferencesKey("ola_min_drop")
        val OLA_MAX_DROP = floatPreferencesKey("ola_max_drop")

        // Fare / Amount Filter Limits
        val FARE_FILTER_ENABLED = booleanPreferencesKey("fare_filter_enabled")
        val FARE_MIN_RUPEES = floatPreferencesKey("fare_min_rupees")
        val FARE_MAX_ENABLED = booleanPreferencesKey("fare_max_enabled")
        val FARE_MAX_RUPEES = floatPreferencesKey("fare_max_rupees")
        val FARE_OUT_ACTION = stringPreferencesKey("fare_out_action")
    }

    val isTutorialCompleted: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.TUTORIAL_COMPLETED] ?: false
    }

    val isRideBossRunning: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.RIDE_BOSS_RUNNING] ?: false
    }

    val filterConfig: Flow<RideFilterConfig> = context.dataStore.data.map { prefs ->
        val outAction = try {
            OutOfRangeAction.valueOf(prefs[Keys.OUT_OF_RANGE_ACTION] ?: OutOfRangeAction.REJECT.name)
        } catch (_: Exception) {
            OutOfRangeAction.REJECT
        }

        val fareOutAction = try {
            OutOfRangeAction.valueOf(prefs[Keys.FARE_OUT_ACTION] ?: OutOfRangeAction.REJECT.name)
        } catch (_: Exception) {
            OutOfRangeAction.REJECT
        }

        val scope = try {
            RuleScope.valueOf(prefs[Keys.RULE_SCOPE] ?: RuleScope.SAME_FOR_ALL.name)
        } catch (_: Exception) {
            RuleScope.SAME_FOR_ALL
        }

        val globalDistance = DistanceFilterConfig(
            isEnabled = prefs[Keys.GLOBAL_DISTANCE_ENABLED] ?: true,
            minPickupDistanceKm = prefs[Keys.GLOBAL_MIN_PICKUP] ?: 0f,
            maxPickupDistanceKm = prefs[Keys.GLOBAL_MAX_PICKUP] ?: 5.0f,
            minDropDistanceKm = prefs[Keys.GLOBAL_MIN_DROP] ?: 1.0f,
            maxDropDistanceKm = prefs[Keys.GLOBAL_MAX_DROP] ?: 25.0f
        )

        val fareFilter = com.example.model.FareFilterConfig(
            isEnabled = prefs[Keys.FARE_FILTER_ENABLED] ?: false,
            minFareRupees = prefs[Keys.FARE_MIN_RUPEES] ?: 100f,
            isMaxFareEnabled = prefs[Keys.FARE_MAX_ENABLED] ?: false,
            maxFareRupees = prefs[Keys.FARE_MAX_RUPEES] ?: 1000f,
            outOfRangeAction = fareOutAction
        )

        val rapidoDistance = DistanceFilterConfig(
            isEnabled = prefs[Keys.RAPIDO_DISTANCE_ENABLED] ?: true,
            minPickupDistanceKm = prefs[Keys.RAPIDO_MIN_PICKUP] ?: 0f,
            maxPickupDistanceKm = prefs[Keys.RAPIDO_MAX_PICKUP] ?: 5.0f,
            minDropDistanceKm = prefs[Keys.RAPIDO_MIN_DROP] ?: 1.0f,
            maxDropDistanceKm = prefs[Keys.RAPIDO_MAX_DROP] ?: 25.0f
        )

        val uberDistance = DistanceFilterConfig(
            isEnabled = prefs[Keys.UBER_DISTANCE_ENABLED] ?: true,
            minPickupDistanceKm = prefs[Keys.UBER_MIN_PICKUP] ?: 0f,
            maxPickupDistanceKm = prefs[Keys.UBER_MAX_PICKUP] ?: 6.0f,
            minDropDistanceKm = prefs[Keys.UBER_MIN_DROP] ?: 1.0f,
            maxDropDistanceKm = prefs[Keys.UBER_MAX_DROP] ?: 30.0f
        )

        val olaDistance = DistanceFilterConfig(
            isEnabled = prefs[Keys.OLA_DISTANCE_ENABLED] ?: true,
            minPickupDistanceKm = prefs[Keys.OLA_MIN_PICKUP] ?: 0f,
            maxPickupDistanceKm = prefs[Keys.OLA_MAX_PICKUP] ?: 5.0f,
            minDropDistanceKm = prefs[Keys.OLA_MIN_DROP] ?: 1.0f,
            maxDropDistanceKm = prefs[Keys.OLA_MAX_DROP] ?: 25.0f
        )

        RideFilterConfig(
            globalDistanceConfig = globalDistance,
            fareFilterConfig = fareFilter,
            outOfRangeAction = outAction,
            ruleScope = scope,
            rapidoEnabled = prefs[Keys.RAPIDO_ENABLED] ?: true,
            uberEnabled = prefs[Keys.UBER_ENABLED] ?: true,
            olaEnabled = prefs[Keys.OLA_ENABLED] ?: true,
            rapidoDistanceConfig = rapidoDistance,
            uberDistanceConfig = uberDistance,
            olaDistanceConfig = olaDistance
        )
    }

    suspend fun setTutorialCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.TUTORIAL_COMPLETED] = completed }
    }

    suspend fun setRideBossRunning(running: Boolean) {
        context.dataStore.edit { it[Keys.RIDE_BOSS_RUNNING] = running }
    }

    suspend fun updateFilterConfig(config: RideFilterConfig) {
        context.dataStore.edit { prefs ->
            prefs[Keys.OUT_OF_RANGE_ACTION] = config.outOfRangeAction.name
            prefs[Keys.RULE_SCOPE] = config.ruleScope.name
            prefs[Keys.RAPIDO_ENABLED] = config.rapidoEnabled
            prefs[Keys.UBER_ENABLED] = config.uberEnabled
            prefs[Keys.OLA_ENABLED] = config.olaEnabled

            // Fare / Amount Filter
            prefs[Keys.FARE_FILTER_ENABLED] = config.fareFilterConfig.isEnabled
            prefs[Keys.FARE_MIN_RUPEES] = config.fareFilterConfig.minFareRupees
            prefs[Keys.FARE_MAX_ENABLED] = config.fareFilterConfig.isMaxFareEnabled
            prefs[Keys.FARE_MAX_RUPEES] = config.fareFilterConfig.maxFareRupees
            prefs[Keys.FARE_OUT_ACTION] = config.fareFilterConfig.outOfRangeAction.name

            // Global
            prefs[Keys.GLOBAL_DISTANCE_ENABLED] = config.globalDistanceConfig.isEnabled
            prefs[Keys.GLOBAL_MIN_PICKUP] = config.globalDistanceConfig.minPickupDistanceKm
            prefs[Keys.GLOBAL_MAX_PICKUP] = config.globalDistanceConfig.maxPickupDistanceKm
            prefs[Keys.GLOBAL_MIN_DROP] = config.globalDistanceConfig.minDropDistanceKm
            prefs[Keys.GLOBAL_MAX_DROP] = config.globalDistanceConfig.maxDropDistanceKm


            // Rapido
            prefs[Keys.RAPIDO_DISTANCE_ENABLED] = config.rapidoDistanceConfig.isEnabled
            prefs[Keys.RAPIDO_MIN_PICKUP] = config.rapidoDistanceConfig.minPickupDistanceKm
            prefs[Keys.RAPIDO_MAX_PICKUP] = config.rapidoDistanceConfig.maxPickupDistanceKm
            prefs[Keys.RAPIDO_MIN_DROP] = config.rapidoDistanceConfig.minDropDistanceKm
            prefs[Keys.RAPIDO_MAX_DROP] = config.rapidoDistanceConfig.maxDropDistanceKm

            // Uber
            prefs[Keys.UBER_DISTANCE_ENABLED] = config.uberDistanceConfig.isEnabled
            prefs[Keys.UBER_MIN_PICKUP] = config.uberDistanceConfig.minPickupDistanceKm
            prefs[Keys.UBER_MAX_PICKUP] = config.uberDistanceConfig.maxPickupDistanceKm
            prefs[Keys.UBER_MIN_DROP] = config.uberDistanceConfig.minDropDistanceKm
            prefs[Keys.UBER_MAX_DROP] = config.uberDistanceConfig.maxDropDistanceKm

            // Ola
            prefs[Keys.OLA_DISTANCE_ENABLED] = config.olaDistanceConfig.isEnabled
            prefs[Keys.OLA_MIN_PICKUP] = config.olaDistanceConfig.minPickupDistanceKm
            prefs[Keys.OLA_MAX_PICKUP] = config.olaDistanceConfig.maxPickupDistanceKm
            prefs[Keys.OLA_MIN_DROP] = config.olaDistanceConfig.minDropDistanceKm
            prefs[Keys.OLA_MAX_DROP] = config.olaDistanceConfig.maxDropDistanceKm
        }
    }
}
