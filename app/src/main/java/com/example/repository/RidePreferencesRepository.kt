package com.example.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AdminPickupLocations
import com.example.model.DynamicFilterRule
import com.example.model.KmEarningsSet
import com.example.model.TimeBasedOrderFilter
import com.example.model.TimeBasedOrderFilterLimits
import com.example.model.ExclusiveSmartFilterMode
import com.example.model.DirectFilterToggle
import com.example.model.DirectNumericField
import com.example.model.DynamicFilterRules
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.example.model.DistanceFilterConfig
import com.example.model.FareFilterConfig
import com.example.model.FilterMode
import com.example.model.RideFilterFamilyMode
import com.example.model.RideFilterConfig
import com.example.network.model.UserSettingsBackupDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ride_boss_prefs")

class RidePreferencesRepository(private val context: Context) {

    private val dynamicRuleAdapter = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        .adapter<List<DynamicFilterRule>>(Types.newParameterizedType(List::class.java, DynamicFilterRule::class.java))

    private fun decodeRules(json: String?): List<DynamicFilterRule> =
        if (json == null) emptyList() else try {
            dynamicRuleAdapter.fromJson(json).orEmpty().take(DynamicFilterRules.MAX_STORED_RULES)
        } catch (_: Exception) { emptyList() }

    private fun encodeRules(rules: List<DynamicFilterRule>): String =
        dynamicRuleAdapter.toJson(DynamicFilterRules.persistable(rules).take(DynamicFilterRules.MAX_STORED_RULES))

    private val kmEarningsAdapter = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        .adapter<List<KmEarningsSet>>(Types.newParameterizedType(List::class.java, KmEarningsSet::class.java))

    private fun decodeKmEarningsSets(json: String?): List<KmEarningsSet> =
        if (json == null) emptyList() else try {
            kmEarningsAdapter.fromJson(json).orEmpty().take(5)
        } catch (_: Exception) { emptyList() }

    private fun encodeKmEarningsSets(sets: List<KmEarningsSet>): String {
        require(sets.size <= 5) { "At most five KM Earnings sets are supported." }
        require(sets.map { it.id }.distinct().size == sets.size) { "KM Earnings set IDs must be unique." }
        require(sets.all { set -> set.id.isNotBlank() && listOfNotNull(
            set.maxPickupKm, set.minDropKm, set.minRupeesPerDropKm
        ).all { it.isFinite() && it >= 0f } }) { "KM Earnings values must be finite and non-negative." }
        return kmEarningsAdapter.toJson(sets)
    }

    private val timeBasedFilterAdapter = Moshi.Builder()
        .add(KotlinJsonAdapterFactory()).build()
        .adapter<List<TimeBasedOrderFilter>>(
            Types.newParameterizedType(List::class.java, TimeBasedOrderFilter::class.java)
        )

    private fun decodeTimeBasedFilters(json: String?): List<TimeBasedOrderFilter> =
        if (json == null) emptyList() else try {
            timeBasedFilterAdapter.fromJson(json).orEmpty().take(TimeBasedOrderFilterLimits.MAX_FILTERS)
        } catch (_: Exception) {
            emptyList()
        }

    private fun encodeTimeBasedFilters(filters: List<TimeBasedOrderFilter>): String {
        require(filters.size <= TimeBasedOrderFilterLimits.MAX_FILTERS) { "At most ten Time Filters are supported." }
        require(filters.map { it.id }.distinct().size == filters.size) {
            "Time Filter IDs must be unique."
        }
        require(filters.all { it.isValidForStorage() }) {
            "Time Filter values must be finite and non-negative."
        }
        return timeBasedFilterAdapter.toJson(filters)
    }

    private object Keys {
        val TUTORIAL_COMPLETED = booleanPreferencesKey("tutorial_completed")
        val RIDE_BOSS_RUNNING = booleanPreferencesKey("ride_boss_running")

        val FILTER_MODE = stringPreferencesKey("filter_mode_setting")
        val MAIN_FILTER_ENABLED = booleanPreferencesKey("main_filter_enabled")
        val FARE_MIN = stringPreferencesKey("fare_min_val")
        val FARE_MAX = stringPreferencesKey("fare_max_val")
        val MAX_PICKUP_KM = stringPreferencesKey("max_pickup_km_val")
        val MAX_DROP_KM = stringPreferencesKey("max_drop_km_val")

        val DYNAMIC_NORMAL = stringPreferencesKey("dynamic_normal_rules_v1")
        val DYNAMIC_EXTRA = stringPreferencesKey("dynamic_extra_rules_v1")
        val MULTIPLE_FILTERS_MASTER = booleanPreferencesKey("multiple_filters_master_enabled_v1")
        val EXTRA_FILTERS_MASTER = booleanPreferencesKey("extra_filters_master_enabled_v1")
        val GO_TO_GROUPS_MASTER = booleanPreferencesKey("go_to_groups_master_enabled_v1")
        val NO_GO_GROUPS_MASTER = booleanPreferencesKey("no_go_groups_master_enabled_v1")
        val FILTER2_ENABLED = booleanPreferencesKey("filter2_enabled")
        val FILTER2_FARE_MIN = stringPreferencesKey("filter2_fare_min_val")
        val FILTER2_MAX_PICKUP_KM = stringPreferencesKey("filter2_max_pickup_km_val")
        val FILTER2_MAX_DROP_KM = stringPreferencesKey("filter2_max_drop_km_val")

        val FILTER3_ENABLED = booleanPreferencesKey("filter3_enabled")
        val FILTER3_FARE_MIN = stringPreferencesKey("filter3_fare_min_val")
        val FILTER3_MAX_PICKUP_KM = stringPreferencesKey("filter3_max_pickup_km_val")
        val FILTER3_MAX_DROP_KM = stringPreferencesKey("filter3_max_drop_km_val")

        val FILTER4_ENABLED = booleanPreferencesKey("filter4_enabled")
        val FILTER4_FARE_MIN = stringPreferencesKey("filter4_fare_min_val")
        val FILTER4_MAX_PICKUP_KM = stringPreferencesKey("filter4_max_pickup_km_val")
        val FILTER4_MAX_DROP_KM = stringPreferencesKey("filter4_max_drop_km_val")

        val FILTER5_ENABLED = booleanPreferencesKey("filter5_enabled")
        val FILTER5_FARE_MIN = stringPreferencesKey("filter5_fare_min_val")
        val FILTER5_MAX_PICKUP_KM = stringPreferencesKey("filter5_max_pickup_km_val")
        val FILTER5_MAX_DROP_KM = stringPreferencesKey("filter5_max_drop_km_val")

        val FILTER6_ENABLED = booleanPreferencesKey("filter6_enabled")
        val FILTER6_FARE_MIN = stringPreferencesKey("filter6_fare_min_val")
        val FILTER6_MAX_PICKUP_KM = stringPreferencesKey("filter6_max_pickup_km_val")
        val FILTER6_MAX_DROP_KM = stringPreferencesKey("filter6_max_drop_km_val")

        val PICKUP_REJECT_GUARD = booleanPreferencesKey("pickup_reject_guard_enabled_v1")
        val PICKUP_GUARD_MAX_KM = stringPreferencesKey("pickup_reject_guard_max_km_v1")
        val ADMIN_FLEX_ENABLED = booleanPreferencesKey("admin_flex_filter_enabled_v1")
        val ADMIN_FLEX_MIN_FARE = stringPreferencesKey("admin_flex_min_fare_v1")
        val ADMIN_FLEX_MAX_PICKUP = stringPreferencesKey("admin_flex_max_pickup_v1")
        val ADMIN_FLEX_MAX_DROP = stringPreferencesKey("admin_flex_max_drop_v1")
        val ADMIN_PICKUP_REJECT_ENABLED = booleanPreferencesKey("admin_pickup_reject_enabled_v1")
        val ADMIN_PICKUP_BLOCKED_LOCATIONS = stringPreferencesKey("admin_pickup_blocked_locations_v1")
        val FASTEST_MODE = booleanPreferencesKey("fastest_mode_enabled")
        val FASTEST_MAX_PICKUP_KM = stringPreferencesKey("fastest_mode_max_pickup_km_val")
        val AUTO_REJECT_BAD_ORDERS = booleanPreferencesKey("auto_reject_bad_orders_enabled")
        val AUTO_DECLINE_BAD_RIDES = booleanPreferencesKey("auto_decline_bad_rides_enabled")
        val BUNDLE_ORDERS_ENABLED = booleanPreferencesKey("bundle_orders_enabled")
        val MULTI_STOP_ORDERS_ENABLED = booleanPreferencesKey("multi_stop_orders_enabled")
        val SMART_ORDER_ACCEPT_ENABLED = booleanPreferencesKey("smart_order_accept_enabled_v1")

        val RAPIDO_ENABLED = booleanPreferencesKey("rapido_enabled")
        val UBER_ENABLED = booleanPreferencesKey("uber_enabled")
        val OLA_ENABLED = booleanPreferencesKey("ola_enabled")
        val AUTO_ACCEPT_ENABLED = booleanPreferencesKey("auto_accept_enabled")

        val SOUND_ALERTS_ENABLED = booleanPreferencesKey("sound_alerts_enabled")
        val QUIET_MODE_ENABLED = booleanPreferencesKey("quiet_mode_enabled")
        val HIDE_RECENTS_PREVIEW_ENABLED = booleanPreferencesKey("hide_recents_preview_enabled")
        val ACCEPTED_ORDER_VOICE_ENABLED = booleanPreferencesKey("accepted_order_voice_enabled_v1")
        val ACCEPTED_ORDER_VOICE_LANGUAGE = stringPreferencesKey("accepted_order_voice_language_v1")
        val EXCLUSIVE_SMART_FILTER_MODE = stringPreferencesKey("exclusive_smart_filter_mode_v1")
        val KM_EARNINGS_SETS = stringPreferencesKey("km_earnings_sets_v1")
        val MIN_HOURLY_RUPEES_PER_HOUR = stringPreferencesKey("min_hourly_rupees_per_hour_v1")
        val MIN_HOURLY_MAX_PICKUP_KM = stringPreferencesKey("min_hourly_max_pickup_km_v1")
        val FARE_MATCH_MIN = stringPreferencesKey("fare_match_min_v1")
        val FARE_MATCH_MAX = stringPreferencesKey("fare_match_max_v1")
        val DISTANCE_MATCH_MAX_PICKUP = stringPreferencesKey("distance_match_max_pickup_v1")
        val DISTANCE_MATCH_MAX_DROP = stringPreferencesKey("distance_match_max_drop_v1")
        val ETA_FILTER_ENABLED = booleanPreferencesKey("eta_filter_enabled_v1")
        val ETA_MAX_PICKUP_MINUTES = stringPreferencesKey("eta_max_pickup_minutes_v1")
        val ETA_MAX_DROP_MINUTES = stringPreferencesKey("eta_max_drop_minutes_v1")
        val ETA_MAX_TOTAL_MINUTES = stringPreferencesKey("eta_max_total_minutes_v1")
        val TIME_BASED_FILTERS_MASTER = booleanPreferencesKey("time_based_filters_master_v1")
        val ACTIVE_RIDE_FILTER_FAMILY_MODE = stringPreferencesKey("active_ride_filter_family_mode_v1")
        val TIME_BASED_FILTERS = stringPreferencesKey("time_based_filters_v1")
        val TIME_BASED_FILTERS_MASTER_BULK_MIGRATED = booleanPreferencesKey("time_based_filters_master_bulk_migrated_v1")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val themeMode: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.THEME_MODE] ?: "SYSTEM"
    }

    suspend fun setThemeMode(mode: String) {
        val safeMode = mode.takeIf { it in setOf("SYSTEM", "LIGHT", "DARK") } ?: "SYSTEM"
        context.dataStore.edit { prefs -> prefs[Keys.THEME_MODE] = safeMode }
    }

    val soundAlertsEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.SOUND_ALERTS_ENABLED] ?: true
    }

    /** Device-local mute override; it does not change the saved sound-alert preference. */
    val quietModeEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.QUIET_MODE_ENABLED] ?: false
    }

    /** Device-local privacy preference; deliberately excluded from account backup sync. */
    val hideRecentsPreviewEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.HIDE_RECENTS_PREVIEW_ENABLED] ?: false
    }

    val acceptedOrderVoiceEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.ACCEPTED_ORDER_VOICE_ENABLED] ?: false
    }

    val acceptedOrderVoiceLanguage: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.ACCEPTED_ORDER_VOICE_LANGUAGE]
            ?.trim()?.lowercase()
            ?.takeIf { it in setOf("en", "hi", "te") }
            ?: "en"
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

        val mainFilterEnabled = prefs[Keys.MAIN_FILTER_ENABLED] ?: true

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

        val filter3Enabled = prefs[Keys.FILTER3_ENABLED] ?: false

        val rawFilter3MinFare = prefs[Keys.FILTER3_FARE_MIN]
        val filter3MinFare = when {
            rawFilter3MinFare == "DISABLED" -> null
            rawFilter3MinFare != null -> rawFilter3MinFare.toFloatOrNull()
            else -> 80f
        }

        val rawFilter3MaxPickup = prefs[Keys.FILTER3_MAX_PICKUP_KM]
        val filter3MaxPickup = when {
            rawFilter3MaxPickup == "DISABLED" -> null
            rawFilter3MaxPickup != null -> rawFilter3MaxPickup.toFloatOrNull()
            else -> 0.7f
        }

        val rawFilter3MaxDrop = prefs[Keys.FILTER3_MAX_DROP_KM]
        val filter3MaxDrop = when {
            rawFilter3MaxDrop == "DISABLED" -> null
            rawFilter3MaxDrop != null -> rawFilter3MaxDrop.toFloatOrNull()
            else -> 6.0f
        }

        val filter4Enabled = prefs[Keys.FILTER4_ENABLED] ?: false
        val rawFilter4MinFare = prefs[Keys.FILTER4_FARE_MIN]
        val filter4MinFare = when {
            rawFilter4MinFare == "DISABLED" -> null
            rawFilter4MinFare != null -> rawFilter4MinFare.toFloatOrNull()
            else -> 80f
        }
        val rawFilter4MaxPickup = prefs[Keys.FILTER4_MAX_PICKUP_KM]
        val filter4MaxPickup = when {
            rawFilter4MaxPickup == "DISABLED" -> null
            rawFilter4MaxPickup != null -> rawFilter4MaxPickup.toFloatOrNull()
            else -> 0.7f
        }
        val rawFilter4MaxDrop = prefs[Keys.FILTER4_MAX_DROP_KM]
        val filter4MaxDrop = when {
            rawFilter4MaxDrop == "DISABLED" -> null
            rawFilter4MaxDrop != null -> rawFilter4MaxDrop.toFloatOrNull()
            else -> 6.0f
        }

        val filter5Enabled = prefs[Keys.FILTER5_ENABLED] ?: false
        val rawFilter5MinFare = prefs[Keys.FILTER5_FARE_MIN]
        val filter5MinFare = when {
            rawFilter5MinFare == "DISABLED" -> null
            rawFilter5MinFare != null -> rawFilter5MinFare.toFloatOrNull()
            else -> 80f
        }
        val rawFilter5MaxPickup = prefs[Keys.FILTER5_MAX_PICKUP_KM]
        val filter5MaxPickup = when {
            rawFilter5MaxPickup == "DISABLED" -> null
            rawFilter5MaxPickup != null -> rawFilter5MaxPickup.toFloatOrNull()
            else -> 0.7f
        }
        val rawFilter5MaxDrop = prefs[Keys.FILTER5_MAX_DROP_KM]
        val filter5MaxDrop = when {
            rawFilter5MaxDrop == "DISABLED" -> null
            rawFilter5MaxDrop != null -> rawFilter5MaxDrop.toFloatOrNull()
            else -> 6.0f
        }

        val filter6Enabled = prefs[Keys.FILTER6_ENABLED] ?: false
        val rawFilter6MinFare = prefs[Keys.FILTER6_FARE_MIN]
        val filter6MinFare = when {
            rawFilter6MinFare == "DISABLED" -> null
            rawFilter6MinFare != null -> rawFilter6MinFare.toFloatOrNull()
            else -> 80f
        }
        val rawFilter6MaxPickup = prefs[Keys.FILTER6_MAX_PICKUP_KM]
        val filter6MaxPickup = when {
            rawFilter6MaxPickup == "DISABLED" -> null
            rawFilter6MaxPickup != null -> rawFilter6MaxPickup.toFloatOrNull()
            else -> 0.7f
        }
        val rawFilter6MaxDrop = prefs[Keys.FILTER6_MAX_DROP_KM]
        val filter6MaxDrop = when {
            rawFilter6MaxDrop == "DISABLED" -> null
            rawFilter6MaxDrop != null -> rawFilter6MaxDrop.toFloatOrNull()
            else -> 6.0f
        }

        val isFastest = prefs[Keys.FASTEST_MODE] ?: false
        val rawFastestMaxPickup = prefs[Keys.FASTEST_MAX_PICKUP_KM]
        val fastestMaxPickup = when {
            rawFastestMaxPickup == "DISABLED" -> null
            rawFastestMaxPickup != null -> rawFastestMaxPickup.toFloatOrNull()
            // Legacy Fastest Mode stored its pickup limit in MAX_PICKUP_KM.
            // Preserve that saved value only when the legacy key actually exists.
            // A fresh install must use RideFilterConfig's independent 3.0 km default,
            // not inherit the Main Filter's unrelated 0.7 km default.
            else -> if (hasMaxPickup != null) maxPickup else 3.0f
        }
        val isAutoReject = prefs[Keys.AUTO_REJECT_BAD_ORDERS] ?: false
        val isAutoDecline = prefs[Keys.AUTO_DECLINE_BAD_RIDES] ?: false
        val isBundleOrdersEnabled = prefs[Keys.BUNDLE_ORDERS_ENABLED] ?: false
        val isMultiStopOrdersEnabled = prefs[Keys.MULTI_STOP_ORDERS_ENABLED] ?: false
        val isSmartOrderAcceptEnabled = prefs[Keys.SMART_ORDER_ACCEPT_ENABLED] ?: false
        val rapido = true
        val uber = prefs[Keys.UBER_ENABLED] ?: true // Live automation gated by UberAdapter.IS_EXPERIMENTAL_LIVE_ENABLED
        val ola = prefs[Keys.OLA_ENABLED] ?: true // Live automation gated by OlaAdapter.IS_EXPERIMENTAL_LIVE_ENABLED
        val autoAccept = prefs[Keys.AUTO_ACCEPT_ENABLED] ?: true

        val loaded = RideFilterConfig(
            filterMode = mode,
            isMainFilterEnabled = mainFilterEnabled,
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
            isFilter3Enabled = filter3Enabled,
            filter3FareFilterConfig = FareFilterConfig(
                minFareRupees = filter3MinFare,
                maxFareRupees = null
            ),
            filter3DistanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = filter3MaxPickup,
                maxDropDistanceKm = filter3MaxDrop
            ),
            isFilter4Enabled = filter4Enabled,
            filter4FareFilterConfig = FareFilterConfig(
                minFareRupees = filter4MinFare,
                maxFareRupees = null
            ),
            filter4DistanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = filter4MaxPickup,
                maxDropDistanceKm = filter4MaxDrop
            ),
            isFilter5Enabled = filter5Enabled,
            filter5FareFilterConfig = FareFilterConfig(
                minFareRupees = filter5MinFare,
                maxFareRupees = null
            ),
            filter5DistanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = filter5MaxPickup,
                maxDropDistanceKm = filter5MaxDrop
            ),
            isFilter6Enabled = filter6Enabled,
            filter6FareFilterConfig = FareFilterConfig(
                minFareRupees = filter6MinFare,
                maxFareRupees = null
            ),
            filter6DistanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = filter6MaxPickup,
                maxDropDistanceKm = filter6MaxDrop
            ),
            adminPickupRejectEnabled = prefs[Keys.ADMIN_PICKUP_REJECT_ENABLED] ?: false,
            adminPickupBlockedLocations = try {
                AdminPickupLocations.parse(prefs[Keys.ADMIN_PICKUP_BLOCKED_LOCATIONS].orEmpty())
            } catch (_: IllegalArgumentException) {
                emptyList()
            },
            exclusiveSmartFilterMode = try {
                ExclusiveSmartFilterMode.valueOf(prefs[Keys.EXCLUSIVE_SMART_FILTER_MODE] ?: ExclusiveSmartFilterMode.STANDARD.name)
            } catch (_: IllegalArgumentException) {
                ExclusiveSmartFilterMode.STANDARD
            },
            kmEarningsSets = decodeKmEarningsSets(prefs[Keys.KM_EARNINGS_SETS]),
            minHourlyRupeesPerHour = prefs[Keys.MIN_HOURLY_RUPEES_PER_HOUR]?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f },
            minHourlyMaxPickupKm = prefs[Keys.MIN_HOURLY_MAX_PICKUP_KM]?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f },
            fareMatchMinFareRupees = prefs[Keys.FARE_MATCH_MIN]?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f },
            fareMatchMaxFareRupees = prefs[Keys.FARE_MATCH_MAX]?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f },
            distanceMatchMaxPickupKm = prefs[Keys.DISTANCE_MATCH_MAX_PICKUP]?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f },
            distanceMatchMaxDropKm = prefs[Keys.DISTANCE_MATCH_MAX_DROP]?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f },
            adminFlexFilterEnabled = prefs[Keys.ADMIN_FLEX_ENABLED] ?: false,
            adminFlexMinFareRupees = prefs[Keys.ADMIN_FLEX_MIN_FARE]?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f } ?: 80f,
            adminFlexMaxPickupKm = prefs[Keys.ADMIN_FLEX_MAX_PICKUP]?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f } ?: 0.7f,
            adminFlexMaxDropKm = prefs[Keys.ADMIN_FLEX_MAX_DROP]?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f } ?: 6f,
            pickupRejectGuardEnabled = prefs[Keys.PICKUP_REJECT_GUARD] ?: false,
            pickupRejectGuardMaxPickupKm = prefs[Keys.PICKUP_GUARD_MAX_KM]
                ?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f } ?: 0.6f,
            isFastestModeEnabled = isFastest,
            fastestModeMaxPickupDistanceKm = fastestMaxPickup,
            isAutoRejectBadOrdersEnabled = isAutoReject,
            isAutoDeclineBadRidesEnabled = isAutoDecline,
            isBundleOrdersEnabled = isBundleOrdersEnabled,
            isMultiStopOrdersEnabled = isMultiStopOrdersEnabled,
            isSmartOrderAcceptEnabled = isSmartOrderAcceptEnabled,
            rapidoEnabled = rapido,
            uberEnabled = uber,
            olaEnabled = ola,
            autoAcceptEnabled = autoAccept,
            hasSavedMaxPickupDistance = hasMaxPickup != null,
            hasSavedMaxDropDistance = hasMaxDrop != null,
            additionalNormalFilters = prefs[Keys.DYNAMIC_NORMAL]?.let(::decodeRules) ?: run {
                // Idempotent legacy migration: existing saved Filters 2–6 only.
                val hasLegacy = listOf(
                    Keys.FILTER2_ENABLED, Keys.FILTER3_ENABLED, Keys.FILTER4_ENABLED,
                    Keys.FILTER5_ENABLED, Keys.FILTER6_ENABLED
                ).any { prefs[it] != null } || listOf(
                    Keys.FILTER2_FARE_MIN, Keys.FILTER3_FARE_MIN, Keys.FILTER4_FARE_MIN,
                    Keys.FILTER5_FARE_MIN, Keys.FILTER6_FARE_MIN
                ).any { prefs[it] != null }
                if (hasLegacy) DynamicFilterRules.fromLegacy(RideFilterConfig(
                    isFilter2Enabled = filter2Enabled,
                    filter2FareFilterConfig = FareFilterConfig(filter2MinFare),
                    filter2DistanceFilterConfig = DistanceFilterConfig(filter2MaxPickup, filter2MaxDrop),
                    isFilter3Enabled = filter3Enabled,
                    filter3FareFilterConfig = FareFilterConfig(filter3MinFare),
                    filter3DistanceFilterConfig = DistanceFilterConfig(filter3MaxPickup, filter3MaxDrop),
                    isFilter4Enabled = filter4Enabled,
                    filter4FareFilterConfig = FareFilterConfig(filter4MinFare),
                    filter4DistanceFilterConfig = DistanceFilterConfig(filter4MaxPickup, filter4MaxDrop),
                    isFilter5Enabled = filter5Enabled,
                    filter5FareFilterConfig = FareFilterConfig(filter5MinFare),
                    filter5DistanceFilterConfig = DistanceFilterConfig(filter5MaxPickup, filter5MaxDrop),
                    isFilter6Enabled = filter6Enabled,
                    filter6FareFilterConfig = FareFilterConfig(filter6MinFare),
                    filter6DistanceFilterConfig = DistanceFilterConfig(filter6MaxPickup, filter6MaxDrop)
                )) else emptyList()
            },
            extraAmountFilters = decodeRules(prefs[Keys.DYNAMIC_EXTRA]),
            goToGroupsMasterEnabled = prefs[Keys.GO_TO_GROUPS_MASTER] ?: true,
            noGoGroupsMasterEnabled = prefs[Keys.NO_GO_GROUPS_MASTER] ?: true,
            isEtaFilterEnabled = prefs[Keys.ETA_FILTER_ENABLED] ?: false,
            maxPickupEtaMinutes = prefs[Keys.ETA_MAX_PICKUP_MINUTES]?.toIntOrNull()?.takeIf { it > 0 },
            maxDropEtaMinutes = prefs[Keys.ETA_MAX_DROP_MINUTES]?.toIntOrNull()?.takeIf { it > 0 },
            maxTotalRideEtaMinutes = prefs[Keys.ETA_MAX_TOTAL_MINUTES]?.toIntOrNull()?.takeIf { it > 0 },
            timeBasedFiltersMasterEnabled = prefs[Keys.TIME_BASED_FILTERS_MASTER] ?: false,
            timeBasedFilters = decodeTimeBasedFilters(prefs[Keys.TIME_BASED_FILTERS]),
            activeRideFilterFamilyMode = prefs[Keys.ACTIVE_RIDE_FILTER_FAMILY_MODE]
                ?.let { runCatching { RideFilterFamilyMode.valueOf(it) }.getOrNull() }
                ?: if (prefs[Keys.TIME_BASED_FILTERS_MASTER] == true) {
                    RideFilterFamilyMode.TIME_BASED
                } else {
                    RideFilterFamilyMode.STANDARD
                }
        )
        // Recompute from the actual saved individual rules, including migrated
        // legacy Filters 2–6. Mixed switches are never a blanket pause.
        loaded.copy(
            multipleFiltersMasterEnabled = loaded.effectiveNormalFilters()
                .let { it.isNotEmpty() && it.all { rule -> rule.enabled } },
            extraFiltersMasterEnabled = loaded.extraAmountFilters
                .let { it.isNotEmpty() && it.all { rule -> rule.enabled } }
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

    /** One switch = one DataStore key. Never rewrite other toggles or incomplete drafts. */
    suspend fun setDirectToggle(setting: DirectFilterToggle, enabled: Boolean) = withContext(Dispatchers.IO) {
        if (setting == DirectFilterToggle.UBER) {
            context.dataStore.edit { it[Keys.UBER_ENABLED] = false }
            return@withContext
        }
        if (setting == DirectFilterToggle.RAPIDO) {
            context.dataStore.edit { it[Keys.RAPIDO_ENABLED] = true }
            return@withContext
        }
        val key = when (setting) {
            DirectFilterToggle.MAIN -> Keys.MAIN_FILTER_ENABLED
            DirectFilterToggle.MULTIPLE_MASTER -> Keys.MULTIPLE_FILTERS_MASTER
            DirectFilterToggle.EXTRA_MASTER -> Keys.EXTRA_FILTERS_MASTER
            DirectFilterToggle.GO_TO_MASTER -> Keys.GO_TO_GROUPS_MASTER
            DirectFilterToggle.NO_GO_MASTER -> Keys.NO_GO_GROUPS_MASTER
            DirectFilterToggle.QUICK_RANDOM -> Keys.FASTEST_MODE
            DirectFilterToggle.PICKUP_REJECT_GUARD -> Keys.PICKUP_REJECT_GUARD
            DirectFilterToggle.ADMIN_FLEX -> Keys.ADMIN_FLEX_ENABLED
            DirectFilterToggle.ADMIN_PICKUP_REJECT -> Keys.ADMIN_PICKUP_REJECT_ENABLED
            DirectFilterToggle.BAD_RIDE_ALERT -> Keys.AUTO_REJECT_BAD_ORDERS
            DirectFilterToggle.AUTO_REJECT -> Keys.AUTO_DECLINE_BAD_RIDES
            DirectFilterToggle.BUNDLE -> Keys.BUNDLE_ORDERS_ENABLED
            DirectFilterToggle.MULTI_STOP -> Keys.MULTI_STOP_ORDERS_ENABLED
            DirectFilterToggle.SMART_ORDER_ACCEPT -> Keys.SMART_ORDER_ACCEPT_ENABLED
            DirectFilterToggle.RAPIDO -> Keys.RAPIDO_ENABLED
            DirectFilterToggle.UBER -> Keys.UBER_ENABLED
            DirectFilterToggle.SOUND_ALERTS -> Keys.SOUND_ALERTS_ENABLED
        }
        if (setting == DirectFilterToggle.MULTIPLE_MASTER ||
            setting == DirectFilterToggle.EXTRA_MASTER) {
            // An ALL ON/OFF action changes every stored individual rule in the
            // SAME DataStore transaction. Do not use this flag as a pause gate.
            val fallbackNormal = if (setting == DirectFilterToggle.MULTIPLE_MASTER)
                filterConfig.first().effectiveNormalFilters() else emptyList()
            context.dataStore.edit { prefs ->
                val extra = setting == DirectFilterToggle.EXTRA_MASTER
                val listKey = if (extra) Keys.DYNAMIC_EXTRA else Keys.DYNAMIC_NORMAL
                val existing = prefs[listKey]?.let(::decodeRules)
                    ?: if (extra) emptyList() else fallbackNormal
                val updated = existing.map { it.copy(enabled = enabled) }
                prefs[listKey] = encodeRules(updated)
                prefs[key] = updated.isNotEmpty() && updated.all { it.enabled }
                if (enabled && setting == DirectFilterToggle.MULTIPLE_MASTER) {
                    prefs[Keys.ACTIVE_RIDE_FILTER_FAMILY_MODE] = RideFilterFamilyMode.STANDARD.name
                }
            }
        } else {
            context.dataStore.edit { prefs ->
                if (setting == DirectFilterToggle.ADMIN_PICKUP_REJECT && enabled) {
                    require(AdminPickupLocations.parse(
                        prefs[Keys.ADMIN_PICKUP_BLOCKED_LOCATIONS].orEmpty()
                    ).isNotEmpty()) { "Save at least one blocked pickup location first." }
                }
                prefs[key] = enabled
                if (enabled && setting in setOf(
                        DirectFilterToggle.MAIN,
                        DirectFilterToggle.QUICK_RANDOM
                    )
                ) {
                    prefs[Keys.ACTIVE_RIDE_FILTER_FAMILY_MODE] = RideFilterFamilyMode.STANDARD.name
                }
            }
        }
    }

    suspend fun setDirectNumeric(field: DirectNumericField, value: Float?) = withContext(Dispatchers.IO) {
        require(value == null || value.isFinite() && value >= 0f)
        val key = when (field) {
            DirectNumericField.MAIN_FARE -> Keys.FARE_MIN
            DirectNumericField.MAIN_PICKUP -> Keys.MAX_PICKUP_KM
            DirectNumericField.MAIN_DROP -> Keys.MAX_DROP_KM
            DirectNumericField.QUICK_PICKUP -> Keys.FASTEST_MAX_PICKUP_KM
            DirectNumericField.PICKUP_GUARD_MAX -> Keys.PICKUP_GUARD_MAX_KM
        }
        context.dataStore.edit { prefs -> prefs[key] = value?.toString() ?: "DISABLED" }
    }

    /** Persist only the global criterion mode; all individual filter values remain untouched. */
    suspend fun setGlobalFilterMode(mode: FilterMode) = withContext(Dispatchers.IO) {
        context.dataStore.edit { prefs ->
            prefs[Keys.FILTER_MODE] = mode.name
        }
    }

    /** Save all three Flex Filter criteria atomically, without altering any other filters. */
    suspend fun setAdminFlexCriteria(minFare: Float, maxPickup: Float, maxDrop: Float) =
        withContext(Dispatchers.IO) {
            require(listOf(minFare, maxPickup, maxDrop).all { it.isFinite() && it >= 0f })
            context.dataStore.edit { prefs ->
                prefs[Keys.ADMIN_FLEX_MIN_FARE] = minFare.toString()
                prefs[Keys.ADMIN_FLEX_MAX_PICKUP] = maxPickup.toString()
                prefs[Keys.ADMIN_FLEX_MAX_DROP] = maxDrop.toString()
            }
        }

    /** Atomic blocked-pickup exclusion list; turning OFF is explicit and independent. */
    suspend fun setAdminPickupBlockedLocations(locations: List<String>) =
        withContext(Dispatchers.IO) {
            val clean = AdminPickupLocations.normalize(locations)
            context.dataStore.edit { prefs ->
                prefs[Keys.ADMIN_PICKUP_BLOCKED_LOCATIONS] = clean.joinToString("\n")
                // Never keep pickup rejection ON with an empty list.
                if (clean.isEmpty()) prefs[Keys.ADMIN_PICKUP_REJECT_ENABLED] = false
            }
        }

    /** Atomic replacement of only one dynamic rule list; no other setting changes. */
    suspend fun setDirectDynamicRules(extra: Boolean, rules: List<DynamicFilterRule>) = withContext(Dispatchers.IO) {
        require(DynamicFilterRules.allValid(rules)) { "Enter at least one filter value." }
        val key = if (extra) Keys.DYNAMIC_EXTRA else Keys.DYNAMIC_NORMAL
        context.dataStore.edit { prefs ->
            prefs[key] = encodeRules(rules)
            // A single individually OFF filter turns the visual ALL master OFF;
            // still evaluate the remaining enabled rules independently.
            prefs[if (extra) Keys.EXTRA_FILTERS_MASTER else Keys.MULTIPLE_FILTERS_MASTER] =
                rules.isNotEmpty() && rules.all { it.enabled }
            if (!extra && rules.any { it.enabled }) {
                prefs[Keys.ACTIVE_RIDE_FILTER_FAMILY_MODE] = RideFilterFamilyMode.STANDARD.name
            }
        }
    }

    /** Persist only ETA settings in one transaction; unrelated filter keys are untouched. */
    suspend fun setEtaFilterSettings(
        enabled: Boolean,
        pickupMinutes: Int?,
        dropMinutes: Int?,
        totalMinutes: Int?
    ) = withContext(Dispatchers.IO) {
        val limits = listOf(pickupMinutes, dropMinutes, totalMinutes)
        require(limits.all { it == null || it > 0 }) {
            "ETA limits must be whole numbers greater than zero."
        }
        require(!enabled || limits.any { it != null }) {
            "Set at least one ETA limit before enabling ETA Filter."
        }
        context.dataStore.edit { prefs ->
            prefs[Keys.ETA_FILTER_ENABLED] = enabled
            prefs[Keys.ETA_MAX_PICKUP_MINUTES] = pickupMinutes?.toString() ?: "DISABLED"
            prefs[Keys.ETA_MAX_DROP_MINUTES] = dropMinutes?.toString() ?: "DISABLED"
            prefs[Keys.ETA_MAX_TOTAL_MINUTES] = totalMinutes?.toString() ?: "DISABLED"
        }
    }

    suspend fun setTimeBasedFilters(filters: List<TimeBasedOrderFilter>) = withContext(Dispatchers.IO) {
        require(filters.size <= TimeBasedOrderFilterLimits.MAX_FILTERS) { "At most ten Time Filters are supported." }
        require(filters.map { it.id }.distinct().size == filters.size) { "Time Filter IDs must be unique." }
        require(filters.all { it.isValidForStorage() && (!it.enabled || it.isComplete()) }) {
            "Enabled Time Filters must have valid Min Fare, Max Pickup and Max Drop Time values."
        }
        context.dataStore.edit { prefs -> prefs[Keys.TIME_BASED_FILTERS] = encodeTimeBasedFilters(filters) }
    }

    /**
     * One-time compatibility migration: the old master was only a pause gate and could be ON
     * while every individual row was OFF. The new master action controls all saved row switches.
     * Existing saved rows are normalized to the previously stored master state exactly once.
     */
    suspend fun migrateTimeBasedFiltersMasterBulkToggleOnce() = withContext(Dispatchers.IO) {
        context.dataStore.edit { prefs ->
            if (prefs[Keys.TIME_BASED_FILTERS_MASTER_BULK_MIGRATED] == true) return@edit

            val existing = decodeTimeBasedFilters(prefs[Keys.TIME_BASED_FILTERS])
            val masterCanEnableAll =
                (prefs[Keys.TIME_BASED_FILTERS_MASTER] ?: false) && existing.all { it.isComplete() }
            val synchronizedRules = existing.map { it.copy(enabled = masterCanEnableAll) }

            prefs[Keys.TIME_BASED_FILTERS] = encodeTimeBasedFilters(synchronizedRules)
            prefs[Keys.TIME_BASED_FILTERS_MASTER] = masterCanEnableAll
            prefs[Keys.TIME_BASED_FILTERS_MASTER_BULK_MIGRATED] = true
        }
    }

    /**
     * The master is a bulk action, not a separate pause-only flag:
     * it updates every existing row and the master state in one DataStore transaction.
     */
    suspend fun setTimeBasedFiltersMasterEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        val fallbackRules = filterConfig.first().timeBasedFilters
        context.dataStore.edit { prefs ->
            val existing = prefs[Keys.TIME_BASED_FILTERS]?.let(::decodeTimeBasedFilters)
                ?: fallbackRules
            if (enabled) {
                require(existing.all { it.isComplete() }) {
                    "Complete Min Fare, Max Pickup and Drop min in every rule before turning the master ON."
                }
            }
            val updated = existing.map { it.copy(enabled = enabled) }
            prefs[Keys.TIME_BASED_FILTERS] = encodeTimeBasedFilters(updated)
            prefs[Keys.TIME_BASED_FILTERS_MASTER] = enabled
            prefs[Keys.TIME_BASED_FILTERS_MASTER_BULK_MIGRATED] = true
            prefs[Keys.ACTIVE_RIDE_FILTER_FAMILY_MODE] =
                if (enabled) RideFilterFamilyMode.TIME_BASED.name else RideFilterFamilyMode.STANDARD.name
        }
    }

    /** Change only the active family. Saved switches and criteria in both families are preserved. */
    suspend fun setActiveRideFilterFamilyMode(mode: RideFilterFamilyMode) = withContext(Dispatchers.IO) {
        if (mode == RideFilterFamilyMode.TIME_BASED) {
            val current = filterConfig.first()
            require(current.timeBasedFiltersMasterEnabled &&
                current.timeBasedFilters.any { it.enabled && it.isComplete() }
            ) { "Enable at least one complete Time-Based Filter before activating Time-Based mode." }
        }
        context.dataStore.edit { prefs ->
            prefs[Keys.ACTIVE_RIDE_FILTER_FAMILY_MODE] = mode.name
        }
    }

    // Independent atomic gate writes: never rewrite group data, rule arrays or other settings.
    suspend fun setGoToGroupsMasterEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        context.dataStore.edit { it[Keys.GO_TO_GROUPS_MASTER] = enabled }
    }

    suspend fun setNoGoGroupsMasterEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        context.dataStore.edit { it[Keys.NO_GO_GROUPS_MASTER] = enabled }
    }

    /**
     * Persist only the Smart Filter Mode fields. Existing Main/Multiple/Extra, areas,
     * membership flags and legacy preferences are not rewritten by this operation.
     */
    suspend fun setSmartDrivoFilterSettings(config: RideFilterConfig) = withContext(Dispatchers.IO) {
        val sets = config.kmEarningsSets
        require(sets.size <= 5) { "At most five KM Earnings sets are supported." }
        require(sets.map { it.id }.distinct().size == sets.size) { "KM Earnings set IDs must be unique." }
        require(sets.all { it.id.isNotBlank() }) { "KM Earnings set IDs cannot be blank." }
        require(sets.filter { it.enabled }.all { it.isValid() }) {
            "Complete Max Pickup, Min Drop and Min ₹/drop-km for every enabled KM Earnings set."
        }
        fun validOptional(value: Float?): Boolean = value == null || value.isFinite() && value >= 0f
        require(listOf(
            config.minHourlyRupeesPerHour, config.minHourlyMaxPickupKm,
            config.fareMatchMinFareRupees, config.fareMatchMaxFareRupees,
            config.distanceMatchMaxPickupKm, config.distanceMatchMaxDropKm
        ).all(::validOptional)) { "Smart Filter values must be finite and non-negative." }
        when (config.exclusiveSmartFilterMode) {
            ExclusiveSmartFilterMode.STANDARD -> Unit
            ExclusiveSmartFilterMode.FARE_MATCH -> require(
                config.fareMatchMinFareRupees != null || config.fareMatchMaxFareRupees != null
            ) { "Enter at least one Fare Match limit." }
            ExclusiveSmartFilterMode.DISTANCE_MATCH -> require(
                config.distanceMatchMaxPickupKm != null && config.distanceMatchMaxDropKm != null
            ) { "Enter both maximum pickup and maximum drop distances." }
            ExclusiveSmartFilterMode.KM_EARNINGS -> require(sets.any { it.enabled && it.isValid() }) {
                "Enable and complete at least one KM Earnings set."
            }
            ExclusiveSmartFilterMode.MINIMUM_HOURLY -> require(
                config.minHourlyRupeesPerHour != null && config.minHourlyMaxPickupKm != null
            ) { "Enter minimum ₹/hour and maximum pickup distance." }
        }
        context.dataStore.edit { prefs ->
            prefs[Keys.EXCLUSIVE_SMART_FILTER_MODE] = config.exclusiveSmartFilterMode.name
            prefs[Keys.KM_EARNINGS_SETS] = encodeKmEarningsSets(sets)
            prefs[Keys.MIN_HOURLY_RUPEES_PER_HOUR] = config.minHourlyRupeesPerHour?.toString() ?: "DISABLED"
            prefs[Keys.MIN_HOURLY_MAX_PICKUP_KM] = config.minHourlyMaxPickupKm?.toString() ?: "DISABLED"
            prefs[Keys.FARE_MATCH_MIN] = config.fareMatchMinFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.FARE_MATCH_MAX] = config.fareMatchMaxFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.DISTANCE_MATCH_MAX_PICKUP] = config.distanceMatchMaxPickupKm?.toString() ?: "DISABLED"
            prefs[Keys.DISTANCE_MATCH_MAX_DROP] = config.distanceMatchMaxDropKm?.toString() ?: "DISABLED"
        }
    }

    suspend fun updateFilterConfig(config: RideFilterConfig) = withContext(Dispatchers.IO) {
        context.dataStore.edit { prefs ->
            // Keep the legacy key intact for backward compatibility; the 6-filter rule engine ignores it.
            prefs[Keys.DYNAMIC_NORMAL] = encodeRules(config.effectiveNormalFilters())
            prefs[Keys.DYNAMIC_EXTRA] = encodeRules(config.extraAmountFilters)
            prefs[Keys.ADMIN_PICKUP_BLOCKED_LOCATIONS] =
                AdminPickupLocations.normalize(config.adminPickupBlockedLocations).joinToString("\n")
            prefs[Keys.ADMIN_PICKUP_REJECT_ENABLED] =
                config.adminPickupRejectEnabled && config.adminPickupBlockedLocations.isNotEmpty()
            prefs[Keys.ADMIN_FLEX_ENABLED] = config.adminFlexFilterEnabled
            prefs[Keys.ADMIN_FLEX_MIN_FARE] = config.adminFlexMinFareRupees.toString()
            prefs[Keys.ADMIN_FLEX_MAX_PICKUP] = config.adminFlexMaxPickupKm.toString()
            prefs[Keys.ADMIN_FLEX_MAX_DROP] = config.adminFlexMaxDropKm.toString()
            prefs[Keys.EXCLUSIVE_SMART_FILTER_MODE] = config.exclusiveSmartFilterMode.name
            prefs[Keys.KM_EARNINGS_SETS] = encodeKmEarningsSets(config.kmEarningsSets)
            prefs[Keys.MIN_HOURLY_RUPEES_PER_HOUR] = config.minHourlyRupeesPerHour?.toString() ?: "DISABLED"
            prefs[Keys.MIN_HOURLY_MAX_PICKUP_KM] = config.minHourlyMaxPickupKm?.toString() ?: "DISABLED"
            prefs[Keys.FARE_MATCH_MIN] = config.fareMatchMinFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.FARE_MATCH_MAX] = config.fareMatchMaxFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.DISTANCE_MATCH_MAX_PICKUP] = config.distanceMatchMaxPickupKm?.toString() ?: "DISABLED"
            prefs[Keys.DISTANCE_MATCH_MAX_DROP] = config.distanceMatchMaxDropKm?.toString() ?: "DISABLED"
            prefs[Keys.MULTIPLE_FILTERS_MASTER] = config.effectiveNormalFilters()
                .let { it.isNotEmpty() && it.all { rule -> rule.enabled } }
            prefs[Keys.EXTRA_FILTERS_MASTER] = config.extraAmountFilters
                .let { it.isNotEmpty() && it.all { rule -> rule.enabled } }
            prefs[Keys.GO_TO_GROUPS_MASTER] = config.goToGroupsMasterEnabled
            prefs[Keys.NO_GO_GROUPS_MASTER] = config.noGoGroupsMasterEnabled
            prefs[Keys.ACTIVE_RIDE_FILTER_FAMILY_MODE] = config.activeRideFilterFamilyMode.name
            prefs[Keys.FILTER_MODE] = config.filterMode.name
            prefs[Keys.MAIN_FILTER_ENABLED] = config.isMainFilterEnabled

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

            prefs[Keys.FILTER3_ENABLED] = config.isFilter3Enabled
            prefs[Keys.FILTER3_FARE_MIN] = config.filter3FareFilterConfig.minFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.FILTER3_MAX_PICKUP_KM] = config.filter3DistanceFilterConfig.maxPickupDistanceKm?.toString() ?: "DISABLED"
            prefs[Keys.FILTER3_MAX_DROP_KM] = config.filter3DistanceFilterConfig.maxDropDistanceKm?.toString() ?: "DISABLED"

            prefs[Keys.FILTER4_ENABLED] = config.isFilter4Enabled
            prefs[Keys.FILTER4_FARE_MIN] = config.filter4FareFilterConfig.minFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.FILTER4_MAX_PICKUP_KM] = config.filter4DistanceFilterConfig.maxPickupDistanceKm?.toString() ?: "DISABLED"
            prefs[Keys.FILTER4_MAX_DROP_KM] = config.filter4DistanceFilterConfig.maxDropDistanceKm?.toString() ?: "DISABLED"

            prefs[Keys.FILTER5_ENABLED] = config.isFilter5Enabled
            prefs[Keys.FILTER5_FARE_MIN] = config.filter5FareFilterConfig.minFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.FILTER5_MAX_PICKUP_KM] = config.filter5DistanceFilterConfig.maxPickupDistanceKm?.toString() ?: "DISABLED"
            prefs[Keys.FILTER5_MAX_DROP_KM] = config.filter5DistanceFilterConfig.maxDropDistanceKm?.toString() ?: "DISABLED"

            prefs[Keys.FILTER6_ENABLED] = config.isFilter6Enabled
            prefs[Keys.FILTER6_FARE_MIN] = config.filter6FareFilterConfig.minFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.FILTER6_MAX_PICKUP_KM] = config.filter6DistanceFilterConfig.maxPickupDistanceKm?.toString() ?: "DISABLED"
            prefs[Keys.FILTER6_MAX_DROP_KM] = config.filter6DistanceFilterConfig.maxDropDistanceKm?.toString() ?: "DISABLED"

            prefs[Keys.PICKUP_REJECT_GUARD] = config.pickupRejectGuardEnabled
            prefs[Keys.PICKUP_GUARD_MAX_KM] = config.pickupRejectGuardMaxPickupKm.toString()
            prefs[Keys.FASTEST_MODE] = config.isFastestModeEnabled
            prefs[Keys.FASTEST_MAX_PICKUP_KM] = config.fastestModeMaxPickupDistanceKm?.toString() ?: "DISABLED"
            prefs[Keys.AUTO_REJECT_BAD_ORDERS] = config.isAutoRejectBadOrdersEnabled
            prefs[Keys.AUTO_DECLINE_BAD_RIDES] = config.isAutoDeclineBadRidesEnabled
            prefs[Keys.BUNDLE_ORDERS_ENABLED] = config.isBundleOrdersEnabled
            prefs[Keys.MULTI_STOP_ORDERS_ENABLED] = config.isMultiStopOrdersEnabled
            prefs[Keys.SMART_ORDER_ACCEPT_ENABLED] = config.isSmartOrderAcceptEnabled
            prefs[Keys.RAPIDO_ENABLED] = true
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

    suspend fun setQuietModeEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        context.dataStore.edit { it[Keys.QUIET_MODE_ENABLED] = enabled }
    }

    suspend fun setHideRecentsPreviewEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        context.dataStore.edit { it[Keys.HIDE_RECENTS_PREVIEW_ENABLED] = enabled }
    }

    suspend fun setAcceptedOrderVoiceEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        context.dataStore.edit { it[Keys.ACCEPTED_ORDER_VOICE_ENABLED] = enabled }
    }

    suspend fun setAcceptedOrderVoiceLanguage(language: String) = withContext(Dispatchers.IO) {
        val safeLanguage = language.trim().lowercase().takeIf { it in setOf("en", "hi", "te") } ?: "en"
        context.dataStore.edit { it[Keys.ACCEPTED_ORDER_VOICE_LANGUAGE] = safeLanguage }
    }

    suspend fun createBackupSnapshot(): UserSettingsBackupDto = withContext(Dispatchers.IO) {
        val config = filterConfig.first()
        UserSettingsBackupDto(
            tutorialCompleted = isTutorialCompleted.first(),
            filterMode = config.filterMode.name,
            mainFilterEnabled = config.isMainFilterEnabled,
            minFareRupees = config.fareFilterConfig.minFareRupees,
            maxFareRupees = config.fareFilterConfig.maxFareRupees,
            maxPickupDistanceKm = config.distanceFilterConfig.maxPickupDistanceKm,
            maxDropDistanceKm = config.distanceFilterConfig.maxDropDistanceKm,
            filter2Enabled = config.isFilter2Enabled,
            filter2MinFareRupees = config.filter2FareFilterConfig.minFareRupees,
            filter2MaxPickupDistanceKm = config.filter2DistanceFilterConfig.maxPickupDistanceKm,
            filter2MaxDropDistanceKm = config.filter2DistanceFilterConfig.maxDropDistanceKm,
            filter3Enabled = config.isFilter3Enabled,
            filter3MinFareRupees = config.filter3FareFilterConfig.minFareRupees,
            filter3MaxPickupDistanceKm = config.filter3DistanceFilterConfig.maxPickupDistanceKm,
            filter3MaxDropDistanceKm = config.filter3DistanceFilterConfig.maxDropDistanceKm,
            filter4Enabled = config.isFilter4Enabled,
            filter4MinFareRupees = config.filter4FareFilterConfig.minFareRupees,
            filter4MaxPickupDistanceKm = config.filter4DistanceFilterConfig.maxPickupDistanceKm,
            filter4MaxDropDistanceKm = config.filter4DistanceFilterConfig.maxDropDistanceKm,
            filter5Enabled = config.isFilter5Enabled,
            filter5MinFareRupees = config.filter5FareFilterConfig.minFareRupees,
            filter5MaxPickupDistanceKm = config.filter5DistanceFilterConfig.maxPickupDistanceKm,
            filter5MaxDropDistanceKm = config.filter5DistanceFilterConfig.maxDropDistanceKm,
            filter6Enabled = config.isFilter6Enabled,
            filter6MinFareRupees = config.filter6FareFilterConfig.minFareRupees,
            filter6MaxPickupDistanceKm = config.filter6DistanceFilterConfig.maxPickupDistanceKm,
            filter6MaxDropDistanceKm = config.filter6DistanceFilterConfig.maxDropDistanceKm,
            adminPickupRejectEnabled = config.adminPickupRejectEnabled,
            adminPickupBlockedLocations = AdminPickupLocations.normalize(config.adminPickupBlockedLocations),
            adminFlexFilterEnabled = config.adminFlexFilterEnabled,
            adminFlexMinFareRupees = config.adminFlexMinFareRupees,
            adminFlexMaxPickupKm = config.adminFlexMaxPickupKm,
            adminFlexMaxDropKm = config.adminFlexMaxDropKm,
            pickupRejectGuardEnabled = config.pickupRejectGuardEnabled,
            pickupRejectGuardMaxPickupKm = config.pickupRejectGuardMaxPickupKm,
            fastestModeEnabled = config.isFastestModeEnabled,
            fastestModeMaxPickupDistanceKm = config.fastestModeMaxPickupDistanceKm,
            autoRejectBadOrdersEnabled = config.isAutoRejectBadOrdersEnabled,
            autoDeclineBadRidesEnabled = config.isAutoDeclineBadRidesEnabled,
            bundleOrdersEnabled = config.isBundleOrdersEnabled,
            multiStopOrdersEnabled = config.isMultiStopOrdersEnabled,
            smartOrderAcceptEnabled = config.isSmartOrderAcceptEnabled,
            rapidoEnabled = config.rapidoEnabled,
            uberEnabled = config.uberEnabled,
            olaEnabled = config.olaEnabled,
            autoAcceptEnabled = config.autoAcceptEnabled,
            soundAlertsEnabled = soundAlertsEnabled.first(),
            acceptedOrderVoiceEnabled = acceptedOrderVoiceEnabled.first(),
            acceptedOrderVoiceLanguage = acceptedOrderVoiceLanguage.first(),
            additionalNormalFilters = DynamicFilterRules.persistable(config.effectiveNormalFilters()),
            extraAmountFilters = DynamicFilterRules.persistable(config.extraAmountFilters),
            multipleFiltersMasterEnabled = config.multipleFiltersMasterEnabled,
            extraFiltersMasterEnabled = config.extraFiltersMasterEnabled,
            goToGroupsMasterEnabled = config.goToGroupsMasterEnabled,
            noGoGroupsMasterEnabled = config.noGoGroupsMasterEnabled,
            exclusiveSmartFilterMode = config.exclusiveSmartFilterMode.name,
            kmEarningsSets = config.kmEarningsSets.take(5),
            minHourlyRupeesPerHour = config.minHourlyRupeesPerHour,
            minHourlyMaxPickupKm = config.minHourlyMaxPickupKm,
            fareMatchMinFareRupees = config.fareMatchMinFareRupees,
            fareMatchMaxFareRupees = config.fareMatchMaxFareRupees,
            distanceMatchMaxPickupKm = config.distanceMatchMaxPickupKm,
            distanceMatchMaxDropKm = config.distanceMatchMaxDropKm,
            etaFilterEnabled = config.isEtaFilterEnabled,
            maxPickupEtaMinutes = config.maxPickupEtaMinutes,
            maxDropEtaMinutes = config.maxDropEtaMinutes,
            maxTotalRideEtaMinutes = config.maxTotalRideEtaMinutes,
            timeBasedFiltersMasterEnabled = config.timeBasedFiltersMasterEnabled,
            timeBasedFilters = config.timeBasedFilters.take(TimeBasedOrderFilterLimits.MAX_FILTERS),
            activeRideFilterFamilyMode = config.activeRideFilterFamilyMode.name
        )
    }

    suspend fun restoreBackupSnapshot(snapshot: UserSettingsBackupDto) = withContext(Dispatchers.IO) {
        context.dataStore.edit { prefs ->
            if (snapshot.additionalNormalFilters != null) {
                prefs[Keys.DYNAMIC_NORMAL] = encodeRules(snapshot.additionalNormalFilters)
            } else {
                // Legacy backup: restore original fixed fields first, then migrate on read.
                prefs.remove(Keys.DYNAMIC_NORMAL)
            }
            prefs[Keys.DYNAMIC_EXTRA] = encodeRules(snapshot.extraAmountFilters)
            prefs[Keys.MULTIPLE_FILTERS_MASTER] = snapshot.multipleFiltersMasterEnabled
            prefs[Keys.EXTRA_FILTERS_MASTER] = snapshot.extraFiltersMasterEnabled
            prefs[Keys.GO_TO_GROUPS_MASTER] = snapshot.goToGroupsMasterEnabled
            prefs[Keys.NO_GO_GROUPS_MASTER] = snapshot.noGoGroupsMasterEnabled
            prefs[Keys.EXCLUSIVE_SMART_FILTER_MODE] = try {
                ExclusiveSmartFilterMode.valueOf(snapshot.exclusiveSmartFilterMode).name
            } catch (_: IllegalArgumentException) {
                ExclusiveSmartFilterMode.STANDARD.name
            }
            prefs[Keys.KM_EARNINGS_SETS] = encodeKmEarningsSets(snapshot.kmEarningsSets.take(5))
            prefs[Keys.MIN_HOURLY_RUPEES_PER_HOUR] = snapshot.minHourlyRupeesPerHour?.toString() ?: "DISABLED"
            prefs[Keys.MIN_HOURLY_MAX_PICKUP_KM] = snapshot.minHourlyMaxPickupKm?.toString() ?: "DISABLED"
            prefs[Keys.FARE_MATCH_MIN] = snapshot.fareMatchMinFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.FARE_MATCH_MAX] = snapshot.fareMatchMaxFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.DISTANCE_MATCH_MAX_PICKUP] = snapshot.distanceMatchMaxPickupKm?.toString() ?: "DISABLED"
            prefs[Keys.DISTANCE_MATCH_MAX_DROP] = snapshot.distanceMatchMaxDropKm?.toString() ?: "DISABLED"
            prefs[Keys.TUTORIAL_COMPLETED] = snapshot.tutorialCompleted

            val mode = try {
                FilterMode.valueOf(snapshot.filterMode)
            } catch (_: Exception) {
                FilterMode.BOTH
            }
            prefs[Keys.FILTER_MODE] = mode.name

            prefs[Keys.MAIN_FILTER_ENABLED] = snapshot.mainFilterEnabled
            prefs[Keys.FARE_MIN] = snapshot.minFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.FARE_MAX] = snapshot.maxFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.MAX_PICKUP_KM] = snapshot.maxPickupDistanceKm?.toString() ?: "DISABLED"
            prefs[Keys.MAX_DROP_KM] = snapshot.maxDropDistanceKm?.toString() ?: "DISABLED"

            prefs[Keys.FILTER2_ENABLED] = snapshot.filter2Enabled
            prefs[Keys.FILTER2_FARE_MIN] = snapshot.filter2MinFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.FILTER2_MAX_PICKUP_KM] = snapshot.filter2MaxPickupDistanceKm?.toString() ?: "DISABLED"
            prefs[Keys.FILTER2_MAX_DROP_KM] = snapshot.filter2MaxDropDistanceKm?.toString() ?: "DISABLED"

            prefs[Keys.FILTER3_ENABLED] = snapshot.filter3Enabled
            prefs[Keys.FILTER3_FARE_MIN] = snapshot.filter3MinFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.FILTER3_MAX_PICKUP_KM] = snapshot.filter3MaxPickupDistanceKm?.toString() ?: "DISABLED"
            prefs[Keys.FILTER3_MAX_DROP_KM] = snapshot.filter3MaxDropDistanceKm?.toString() ?: "DISABLED"

            prefs[Keys.FILTER4_ENABLED] = snapshot.filter4Enabled
            prefs[Keys.FILTER4_FARE_MIN] = snapshot.filter4MinFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.FILTER4_MAX_PICKUP_KM] = snapshot.filter4MaxPickupDistanceKm?.toString() ?: "DISABLED"
            prefs[Keys.FILTER4_MAX_DROP_KM] = snapshot.filter4MaxDropDistanceKm?.toString() ?: "DISABLED"

            prefs[Keys.FILTER5_ENABLED] = snapshot.filter5Enabled
            prefs[Keys.FILTER5_FARE_MIN] = snapshot.filter5MinFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.FILTER5_MAX_PICKUP_KM] = snapshot.filter5MaxPickupDistanceKm?.toString() ?: "DISABLED"
            prefs[Keys.FILTER5_MAX_DROP_KM] = snapshot.filter5MaxDropDistanceKm?.toString() ?: "DISABLED"

            prefs[Keys.FILTER6_ENABLED] = snapshot.filter6Enabled
            prefs[Keys.FILTER6_FARE_MIN] = snapshot.filter6MinFareRupees?.toString() ?: "DISABLED"
            prefs[Keys.FILTER6_MAX_PICKUP_KM] = snapshot.filter6MaxPickupDistanceKm?.toString() ?: "DISABLED"
            prefs[Keys.FILTER6_MAX_DROP_KM] = snapshot.filter6MaxDropDistanceKm?.toString() ?: "DISABLED"

            val pickupExclusions = try {
                AdminPickupLocations.normalize(snapshot.adminPickupBlockedLocations)
            } catch (_: IllegalArgumentException) { emptyList() }
            prefs[Keys.ADMIN_PICKUP_BLOCKED_LOCATIONS] = pickupExclusions.joinToString("\n")
            prefs[Keys.ADMIN_PICKUP_REJECT_ENABLED] =
                snapshot.adminPickupRejectEnabled && pickupExclusions.isNotEmpty()
            prefs[Keys.ADMIN_FLEX_ENABLED] = snapshot.adminFlexFilterEnabled
            prefs[Keys.ADMIN_FLEX_MIN_FARE] = snapshot.adminFlexMinFareRupees.toString()
            prefs[Keys.ADMIN_FLEX_MAX_PICKUP] = snapshot.adminFlexMaxPickupKm.toString()
            prefs[Keys.ADMIN_FLEX_MAX_DROP] = snapshot.adminFlexMaxDropKm.toString()
            prefs[Keys.PICKUP_REJECT_GUARD] = snapshot.pickupRejectGuardEnabled
            prefs[Keys.PICKUP_GUARD_MAX_KM] = snapshot.pickupRejectGuardMaxPickupKm.toString()
            prefs[Keys.FASTEST_MODE] = snapshot.fastestModeEnabled
            prefs[Keys.FASTEST_MAX_PICKUP_KM] = snapshot.fastestModeMaxPickupDistanceKm?.toString() ?: "DISABLED"
            prefs[Keys.AUTO_REJECT_BAD_ORDERS] = snapshot.autoRejectBadOrdersEnabled
            prefs[Keys.AUTO_DECLINE_BAD_RIDES] = snapshot.autoDeclineBadRidesEnabled
            prefs[Keys.BUNDLE_ORDERS_ENABLED] = snapshot.bundleOrdersEnabled
            prefs[Keys.MULTI_STOP_ORDERS_ENABLED] = snapshot.multiStopOrdersEnabled
            prefs[Keys.SMART_ORDER_ACCEPT_ENABLED] = snapshot.smartOrderAcceptEnabled
            prefs[Keys.RAPIDO_ENABLED] = true
            prefs[Keys.UBER_ENABLED] = snapshot.uberEnabled
            prefs[Keys.OLA_ENABLED] = snapshot.olaEnabled
            prefs[Keys.AUTO_ACCEPT_ENABLED] = snapshot.autoAcceptEnabled
            prefs[Keys.SOUND_ALERTS_ENABLED] = snapshot.soundAlertsEnabled
            prefs[Keys.ACCEPTED_ORDER_VOICE_ENABLED] = snapshot.acceptedOrderVoiceEnabled
            prefs[Keys.ACCEPTED_ORDER_VOICE_LANGUAGE] =
                snapshot.acceptedOrderVoiceLanguage.trim().lowercase()
                    .takeIf { it in setOf("en", "hi", "te") } ?: "en"
            prefs[Keys.ETA_FILTER_ENABLED] = snapshot.etaFilterEnabled
            prefs[Keys.ETA_MAX_PICKUP_MINUTES] = snapshot.maxPickupEtaMinutes?.toString() ?: "DISABLED"
            prefs[Keys.ETA_MAX_DROP_MINUTES] = snapshot.maxDropEtaMinutes?.toString() ?: "DISABLED"
            prefs[Keys.ETA_MAX_TOTAL_MINUTES] = snapshot.maxTotalRideEtaMinutes?.toString() ?: "DISABLED"
            val restoredTimeBasedFilters =
                snapshot.timeBasedFilters.take(TimeBasedOrderFilterLimits.MAX_FILTERS)
            val restoredTimeBasedMasterEnabled =
                snapshot.timeBasedFiltersMasterEnabled && restoredTimeBasedFilters.all { it.isComplete() }
            prefs[Keys.TIME_BASED_FILTERS_MASTER] = restoredTimeBasedMasterEnabled
            prefs[Keys.TIME_BASED_FILTERS] = encodeTimeBasedFilters(
                restoredTimeBasedFilters.map { it.copy(enabled = restoredTimeBasedMasterEnabled) }
            )
            val restoredFamilyMode = snapshot.activeRideFilterFamilyMode
                ?.let { runCatching { RideFilterFamilyMode.valueOf(it) }.getOrNull() }
                ?: if (restoredTimeBasedMasterEnabled) RideFilterFamilyMode.TIME_BASED
                else RideFilterFamilyMode.STANDARD
            prefs[Keys.ACTIVE_RIDE_FILTER_FAMILY_MODE] = restoredFamilyMode.name
            prefs[Keys.TIME_BASED_FILTERS_MASTER_BULK_MIGRATED] = true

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
