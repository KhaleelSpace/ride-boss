package com.example.network.model

import com.squareup.moshi.Json
import com.example.model.DynamicFilterRule
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class UserDataBackupDto(
    @Json(name = "schemaVersion") val schemaVersion: Int = 1,
    @Json(name = "payload") val payload: UserDataPayloadDto,
    @Json(name = "updatedAt") val updatedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class UserDataBackupRequestDto(
    @Json(name = "schemaVersion") val schemaVersion: Int = 1,
    @Json(name = "payload") val payload: UserDataPayloadDto,
    // Empty string means "create only if no backup exists"; a timestamp means
    // update only if the server still has that exact version. Null is legacy mode.
    @Json(name = "expectedUpdatedAt") val expectedUpdatedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class UserDataPayloadDto(
    @Json(name = "settings") val settings: UserSettingsBackupDto,
    @Json(name = "goToGroups") val goToGroups: List<GoToGroupBackupDto> = emptyList(),
    @Json(name = "noGoGroups") val noGoGroups: List<NoGoGroupBackupDto> = emptyList(),
    @Json(name = "goToOrder") val goToOrder: List<String> = emptyList(),
    @Json(name = "noGoOrder") val noGoOrder: List<String> = emptyList(),
    // Ride history is account-level; screenshots remain local and are never serialized.
    @Json(name = "rideHistory") val rideHistory: List<RideHistoryBackupDto> = emptyList(),
    // Account-wide history clear tombstone. A later record is retained only when newer.
    @Json(name = "historyClearedAt") val historyClearedAt: Long? = null
)

@JsonClass(generateAdapter = true)
data class UserSettingsBackupDto(
    @Json(name = "tutorialCompleted") val tutorialCompleted: Boolean = false,
    @Json(name = "themeMode") val themeMode: String = "SYSTEM",
    @Json(name = "filterMode") val filterMode: String = "BOTH",
    @Json(name = "mainFilterEnabled") val mainFilterEnabled: Boolean = true,
    @Json(name = "minFareRupees") val minFareRupees: Float? = 80f,
    @Json(name = "maxFareRupees") val maxFareRupees: Float? = null,
    @Json(name = "maxPickupDistanceKm") val maxPickupDistanceKm: Float? = 0.7f,
    @Json(name = "maxDropDistanceKm") val maxDropDistanceKm: Float? = 6f,
    @Json(name = "filter2Enabled") val filter2Enabled: Boolean = false,
    @Json(name = "filter2MinFareRupees") val filter2MinFareRupees: Float? = 80f,
    @Json(name = "filter2MaxPickupDistanceKm") val filter2MaxPickupDistanceKm: Float? = 0.7f,
    @Json(name = "filter2MaxDropDistanceKm") val filter2MaxDropDistanceKm: Float? = 6f,
    @Json(name = "filter3Enabled") val filter3Enabled: Boolean = false,
    @Json(name = "filter3MinFareRupees") val filter3MinFareRupees: Float? = 80f,
    @Json(name = "filter3MaxPickupDistanceKm") val filter3MaxPickupDistanceKm: Float? = 0.7f,
    @Json(name = "filter3MaxDropDistanceKm") val filter3MaxDropDistanceKm: Float? = 6f,
    @Json(name = "filter4Enabled") val filter4Enabled: Boolean = false,
    @Json(name = "filter4MinFareRupees") val filter4MinFareRupees: Float? = 80f,
    @Json(name = "filter4MaxPickupDistanceKm") val filter4MaxPickupDistanceKm: Float? = 0.7f,
    @Json(name = "filter4MaxDropDistanceKm") val filter4MaxDropDistanceKm: Float? = 6f,
    @Json(name = "filter5Enabled") val filter5Enabled: Boolean = false,
    @Json(name = "filter5MinFareRupees") val filter5MinFareRupees: Float? = 80f,
    @Json(name = "filter5MaxPickupDistanceKm") val filter5MaxPickupDistanceKm: Float? = 0.7f,
    @Json(name = "filter5MaxDropDistanceKm") val filter5MaxDropDistanceKm: Float? = 6f,
    @Json(name = "filter6Enabled") val filter6Enabled: Boolean = false,
    @Json(name = "filter6MinFareRupees") val filter6MinFareRupees: Float? = 80f,
    @Json(name = "filter6MaxPickupDistanceKm") val filter6MaxPickupDistanceKm: Float? = 0.7f,
    @Json(name = "filter6MaxDropDistanceKm") val filter6MaxDropDistanceKm: Float? = 6f,
    @Json(name = "fastestModeEnabled") val fastestModeEnabled: Boolean = false,
    @Json(name = "fastestModeMaxPickupDistanceKm") val fastestModeMaxPickupDistanceKm: Float? = 3.0f,
    @Json(name = "autoRejectBadOrdersEnabled") val autoRejectBadOrdersEnabled: Boolean = false,
    @Json(name = "autoDeclineBadRidesEnabled") val autoDeclineBadRidesEnabled: Boolean = false,
    @Json(name = "bundleOrdersEnabled") val bundleOrdersEnabled: Boolean = false,
    @Json(name = "rapidoEnabled") val rapidoEnabled: Boolean = true,
    @Json(name = "uberEnabled") val uberEnabled: Boolean = true,
    @Json(name = "olaEnabled") val olaEnabled: Boolean = true,
    @Json(name = "autoAcceptEnabled") val autoAcceptEnabled: Boolean = true,
    @Json(name = "soundAlertsEnabled") val soundAlertsEnabled: Boolean = true,
    // Absent in older snapshots: OFF. Existing Bundle value is preserved.
    @Json(name = "multiStopOrdersEnabled") val multiStopOrdersEnabled: Boolean = false,
    // Optional v1 JSON payload extensions: older customer backups continue to decode.
    @Json(name = "additionalNormalFilters") val additionalNormalFilters: List<DynamicFilterRule>? = null,
    @Json(name = "extraAmountFilters") val extraAmountFilters: List<DynamicFilterRule> = emptyList(),
    // Optional backward-compatible fields, absent in old backups => ON.
    @Json(name = "multipleFiltersMasterEnabled") val multipleFiltersMasterEnabled: Boolean = true,
    @Json(name = "extraFiltersMasterEnabled") val extraFiltersMasterEnabled: Boolean = true,
    @Json(name = "goToGroupsMasterEnabled") val goToGroupsMasterEnabled: Boolean = true,
    @Json(name = "noGoGroupsMasterEnabled") val noGoGroupsMasterEnabled: Boolean = true,
    // Additive Android-client backup fields. Older backups safely default to OFF.
    @Json(name = "pickupRejectGuardEnabled") val pickupRejectGuardEnabled: Boolean = false,
    @Json(name = "pickupRejectGuardMaxPickupKm") val pickupRejectGuardMaxPickupKm: Float = 0.6f,
    // Additive v1 fields; older backups default to OFF and conservative limits.
    @Json(name = "adminFlexFilterEnabled") val adminFlexFilterEnabled: Boolean = false,
    @Json(name = "adminFlexMinFareRupees") val adminFlexMinFareRupees: Float = 80f,
    @Json(name = "adminFlexMaxPickupKm") val adminFlexMaxPickupKm: Float = 0.7f,
    @Json(name = "adminFlexMaxDropKm") val adminFlexMaxDropKm: Float = 6f,
    // Optional additions; older backups default to OFF with no blocked pickup addresses.
    @Json(name = "adminPickupRejectEnabled") val adminPickupRejectEnabled: Boolean = false,
    @Json(name = "adminPickupBlockedLocations") val adminPickupBlockedLocations: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GoToGroupBackupDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "isEnabled") val isEnabled: Boolean,
    @Json(name = "areas") val areas: List<String> = emptyList(),
    @Json(name = "minPickupDistanceKm") val minPickupDistanceKm: Float = 0f,
    @Json(name = "maxPickupDistanceKm") val maxPickupDistanceKm: Float? = null,
    @Json(name = "minDropDistanceKm") val minDropDistanceKm: Float = 0f,
    @Json(name = "maxDropDistanceKm") val maxDropDistanceKm: Float? = null,
    @Json(name = "minFareRupees") val minFareRupees: Float? = null,
    @Json(name = "maxFareRupees") val maxFareRupees: Float? = null,
    @Json(name = "overrideMaxPickupDistance") val overrideMaxPickupDistance: Boolean = false,
    @Json(name = "overrideMaxDropDistance") val overrideMaxDropDistance: Boolean = false,
    @Json(name = "overrideMinFare") val overrideMinFare: Boolean = false,
    @Json(name = "overrideMaxFare") val overrideMaxFare: Boolean = false,
    @Json(name = "createdAt") val createdAt: Long
)

@JsonClass(generateAdapter = true)
data class NoGoGroupBackupDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "isEnabled") val isEnabled: Boolean,
    @Json(name = "areas") val areas: List<String> = emptyList(),
    @Json(name = "preferredAction") val preferredAction: String = "REJECT",
    @Json(name = "createdAt") val createdAt: Long
)


/**
 * Account-level ride history fields. screenshotRef is intentionally excluded because
 * screenshots are local files and must never be copied to another installation.
 */
@JsonClass(generateAdapter = true)
data class RideHistoryBackupDto(
    @Json(name = "id") val id: String,
    @Json(name = "platform") val platform: String,
    @Json(name = "dateString") val dateString: String,
    @Json(name = "timeString") val timeString: String,
    @Json(name = "fare") val fare: Float,
    @Json(name = "pickupDistance") val pickupDistance: Float,
    @Json(name = "pickupArea") val pickupArea: String,
    @Json(name = "dropDistance") val dropDistance: Float,
    @Json(name = "dropArea") val dropArea: String,
    @Json(name = "decision") val decision: String,
    @Json(name = "decisionReason") val decisionReason: String,
    @Json(name = "processingTimeMs") val processingTimeMs: Long,
    @Json(name = "timestamp") val timestamp: Long
)
