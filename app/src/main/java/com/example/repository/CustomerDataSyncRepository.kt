package com.example.repository

import com.example.database.RideHistoryEntity
import com.example.model.AreaAction
import com.example.model.DistanceFilterConfig
import com.example.model.FareFilterConfig
import com.example.model.FilterMode
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.model.RideFilterConfig
import com.example.network.CustomerSyncApi
import com.example.network.SessionManager
import com.example.network.model.CustomerFilterConfigDto
import com.example.network.model.CustomerGoToGroupDto
import com.example.network.model.CustomerNoGoGroupDto
import com.example.network.model.CustomerRideHistoryDto
import com.example.network.model.CustomerRideHistoryRequestDto
import com.example.network.model.CustomerSyncStateDto
import com.example.network.model.CustomerSyncStateRequestDto
import kotlinx.coroutines.flow.first

data class CustomerRemoteDataSnapshot(
    val hasStateSnapshot: Boolean = false,
    val filterConfig: RideFilterConfig? = null,
    val goToGroups: List<GoToGroup> = emptyList(),
    val noGoGroups: List<NoGoGroup> = emptyList(),
    val history: List<RideHistoryEntity> = emptyList(),
    val updatedAtEpochMs: Long? = null
)

class CustomerDataSyncRepository(
    private val sessionManager: SessionManager,
    private val api: CustomerSyncApi,
    private val preferencesRepository: RidePreferencesRepository,
    private val areaRepository: AreaRepository,
    private val historyRepository: RideHistoryRepository
) {
    private fun bearer(): String? =
        sessionManager.getAccessToken()?.let { "Bearer $it" }

    suspend fun fetchRemoteSnapshot(): Result<CustomerRemoteDataSnapshot> {
        val auth = bearer()
            ?: return Result.failure(IllegalStateException("Not signed in."))

        return try {
            val stateResponse = api.getState(auth)
            val stateBody = stateResponse.body()
            if (!stateResponse.isSuccessful || stateBody?.success != true || stateBody.data == null) {
                return Result.failure(
                    IllegalStateException(stateBody?.error?.message ?: "Could not load customer settings.")
                )
            }

            val historyResponse = api.getHistory(auth)
            val historyBody = historyResponse.body()
            if (!historyResponse.isSuccessful || historyBody?.success != true || historyBody.data == null) {
                return Result.failure(
                    IllegalStateException(historyBody?.error?.message ?: "Could not load customer history.")
                )
            }

            val state = stateBody.data
            Result.success(
                CustomerRemoteDataSnapshot(
                    hasStateSnapshot = state.updatedAtEpochMs != null,
                    filterConfig = state.filterConfig?.toDomain(),
                    goToGroups = state.goToGroups.map { it.toDomain() },
                    noGoGroups = state.noGoGroups.map { it.toDomain() },
                    history = historyBody.data.map { it.toDomain() },
                    updatedAtEpochMs = state.updatedAtEpochMs
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadCurrentLocalState(): Result<CustomerSyncStateDto> {
        val auth = bearer()
            ?: return Result.failure(IllegalStateException("Not signed in."))

        return try {
            val filter = preferencesRepository.filterConfig.first()
            val goTo = areaRepository.goToGroups.first()
            val noGo = areaRepository.noGoAreas.first()

            putState(
                filterConfig = filter,
                goToGroups = goTo,
                noGoGroups = noGo,
                bearerToken = auth
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun putRemoteState(
        filterConfig: RideFilterConfig,
        goToGroups: List<GoToGroup>,
        noGoGroups: List<NoGoGroup>
    ): Result<CustomerRemoteDataSnapshot> {
        val auth = bearer()
            ?: return Result.failure(IllegalStateException("Not signed in."))

        return putState(
            filterConfig = filterConfig,
            goToGroups = goToGroups,
            noGoGroups = noGoGroups,
            bearerToken = auth
        ).map { dto ->
            CustomerRemoteDataSnapshot(
                hasStateSnapshot = dto.updatedAtEpochMs != null,
                filterConfig = dto.filterConfig?.toDomain(),
                goToGroups = dto.goToGroups.map { it.toDomain() },
                noGoGroups = dto.noGoGroups.map { it.toDomain() },
                updatedAtEpochMs = dto.updatedAtEpochMs
            )
        }
    }

    private suspend fun putState(
        filterConfig: RideFilterConfig,
        goToGroups: List<GoToGroup>,
        noGoGroups: List<NoGoGroup>,
        bearerToken: String
    ): Result<CustomerSyncStateDto> {
        return try {
            val response = api.putState(
                bearerToken,
                CustomerSyncStateRequestDto(
                    filterConfig = filterConfig.toDto(),
                    goToGroups = goToGroups.map { it.toDto() },
                    noGoGroups = noGoGroups.map { it.toDto() }
                )
            )
            val body = response.body()
            if (!response.isSuccessful || body?.success != true || body.data == null) {
                Result.failure(
                    IllegalStateException(body?.error?.message ?: "Could not sync customer settings.")
                )
            } else {
                Result.success(body.data)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadLocalHistory(): Result<Int> {
        val auth = bearer()
            ?: return Result.failure(IllegalStateException("Not signed in."))

        return try {
            val local = historyRepository.getHistorySnapshot()
                .filterNot { it.id.startsWith("RH_MOCK-", ignoreCase = true) }
                .take(500)

            if (local.isEmpty()) {
                return Result.success(0)
            }

            val response = api.putHistory(
                auth,
                CustomerRideHistoryRequestDto(
                    entries = local.map { it.toDto() }
                )
            )
            val body = response.body()
            if (!response.isSuccessful || body?.success != true || body.data == null) {
                Result.failure(
                    IllegalStateException(body?.error?.message ?: "Could not sync ride history.")
                )
            } else {
                Result.success(body.data.syncedCount)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun bootstrapNormalCustomer(userId: String): Result<Unit> {
        return try {
            val lastSync = sessionManager.getCustomerSyncEpoch(userId)

            if (lastSync == 0L) {
                // First version that supports sync: the customer's own phone is authoritative.
                // Upload its existing Filters/Areas first so an empty server can never erase them.
                val uploaded = uploadCurrentLocalState().getOrThrow()
                uploaded.updatedAtEpochMs?.let {
                    sessionManager.saveCustomerSyncEpoch(userId, it)
                }
            } else {
                val auth = bearer()
                    ?: return Result.failure(IllegalStateException("Not signed in."))
                val stateResponse = api.getState(auth)
                val body = stateResponse.body()
                if (stateResponse.isSuccessful && body?.success == true && body.data != null) {
                    val remote = body.data
                    val remoteUpdated = remote.updatedAtEpochMs ?: 0L
                    if (remoteUpdated > lastSync && remote.filterConfig != null) {
                        preferencesRepository.updateFilterConfig(remote.filterConfig.toDomain())
                        areaRepository.replaceAll(
                            remote.goToGroups.map { it.toDomain() },
                            remote.noGoGroups.map { it.toDomain() }
                        )
                        sessionManager.saveCustomerSyncEpoch(userId, remoteUpdated)
                    } else {
                        val uploaded = uploadCurrentLocalState().getOrThrow()
                        uploaded.updatedAtEpochMs?.let {
                            sessionManager.saveCustomerSyncEpoch(userId, it)
                        }
                    }
                } else {
                    val uploaded = uploadCurrentLocalState().getOrThrow()
                    uploaded.updatedAtEpochMs?.let {
                        sessionManager.saveCustomerSyncEpoch(userId, it)
                    }
                }
            }

            // History is append/upsert-only and safe to upload repeatedly.
            uploadLocalHistory()

            // Fill any missing historical records after reinstall without replacing local screenshot refs.
            val auth = bearer()
            if (auth != null) {
                val historyResponse = api.getHistory(auth)
                val historyBody = historyResponse.body()
                if (historyResponse.isSuccessful && historyBody?.success == true && historyBody.data != null) {
                    historyRepository.mergeSyncedHistory(historyBody.data.map { it.toDomain() })
                }
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadStateAndRemember(userId: String): Result<Unit> {
        return uploadCurrentLocalState().map { dto ->
            dto.updatedAtEpochMs?.let { sessionManager.saveCustomerSyncEpoch(userId, it) }
            Unit
        }
    }

    private fun RideFilterConfig.toDto() = CustomerFilterConfigDto(
        filterMode = filterMode.name,
        minFareRupees = fareFilterConfig.minFareRupees,
        maxFareRupees = fareFilterConfig.maxFareRupees,
        maxPickupDistanceKm = distanceFilterConfig.maxPickupDistanceKm,
        maxDropDistanceKm = distanceFilterConfig.maxDropDistanceKm,
        isFastestModeEnabled = isFastestModeEnabled,
        isBadRideAlertEnabled = isAutoRejectBadOrdersEnabled,
        isAutoRejectEnabled = isAutoDeclineBadRidesEnabled,
        isBundleOrdersEnabled = isBundleOrdersEnabled,
        rapidoEnabled = rapidoEnabled,
        autoAcceptEnabled = autoAcceptEnabled,
        hasSavedMaxPickupDistance = hasSavedMaxPickupDistance,
        hasSavedMaxDropDistance = hasSavedMaxDropDistance
    )

    private fun CustomerFilterConfigDto.toDomain(): RideFilterConfig {
        val mode = runCatching { FilterMode.valueOf(filterMode) }.getOrDefault(FilterMode.BOTH)
        return RideFilterConfig(
            filterMode = mode,
            fareFilterConfig = FareFilterConfig(
                minFareRupees = minFareRupees,
                maxFareRupees = maxFareRupees
            ),
            distanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = maxPickupDistanceKm,
                maxDropDistanceKm = maxDropDistanceKm
            ),
            isFastestModeEnabled = isFastestModeEnabled,
            isAutoRejectBadOrdersEnabled = isBadRideAlertEnabled,
            isAutoDeclineBadRidesEnabled = isAutoRejectEnabled,
            isBundleOrdersEnabled = isBundleOrdersEnabled,
            rapidoEnabled = rapidoEnabled,
            uberEnabled = false,
            olaEnabled = false,
            autoAcceptEnabled = autoAcceptEnabled,
            hasSavedMaxPickupDistance = hasSavedMaxPickupDistance,
            hasSavedMaxDropDistance = hasSavedMaxDropDistance
        )
    }

    private fun GoToGroup.toDto() = CustomerGoToGroupDto(
        id = id,
        name = name,
        isEnabled = isEnabled,
        areas = areas,
        minPickupDistanceKm = minPickupDistanceKm,
        maxPickupDistanceKm = maxPickupDistanceKm,
        minDropDistanceKm = minDropDistanceKm,
        maxDropDistanceKm = maxDropDistanceKm,
        minFareRupees = minFareRupees,
        maxFareRupees = maxFareRupees,
        overrideMaxPickupDistance = overrideMaxPickupDistance,
        overrideMaxDropDistance = overrideMaxDropDistance,
        overrideMinFare = overrideMinFare,
        overrideMaxFare = overrideMaxFare,
        createdAt = createdAt
    )

    private fun CustomerGoToGroupDto.toDomain() = GoToGroup(
        id = id,
        name = name,
        isEnabled = isEnabled,
        areas = areas,
        minPickupDistanceKm = minPickupDistanceKm,
        maxPickupDistanceKm = maxPickupDistanceKm,
        minDropDistanceKm = minDropDistanceKm,
        maxDropDistanceKm = maxDropDistanceKm,
        minFareRupees = minFareRupees,
        maxFareRupees = maxFareRupees,
        overrideMaxPickupDistance = overrideMaxPickupDistance,
        overrideMaxDropDistance = overrideMaxDropDistance,
        overrideMinFare = overrideMinFare,
        overrideMaxFare = overrideMaxFare,
        createdAt = createdAt
    )

    private fun NoGoGroup.toDto() = CustomerNoGoGroupDto(
        id = id,
        name = name,
        isEnabled = isEnabled,
        areas = areas,
        preferredAction = preferredAction.name,
        createdAt = createdAt
    )

    private fun CustomerNoGoGroupDto.toDomain() = NoGoGroup(
        id = id,
        name = name,
        isEnabled = isEnabled,
        areas = areas,
        preferredAction = runCatching { AreaAction.valueOf(preferredAction) }.getOrDefault(AreaAction.REJECT),
        createdAt = createdAt
    )

    private fun RideHistoryEntity.toDto() = CustomerRideHistoryDto(
        clientRideId = id,
        platform = platform,
        dateString = dateString,
        timeString = timeString,
        fare = fare,
        pickupDistance = pickupDistance,
        pickupArea = pickupArea,
        dropDistance = dropDistance,
        dropArea = dropArea,
        decision = decision,
        decisionReason = decisionReason,
        processingTimeMs = processingTimeMs,
        timestampEpochMs = timestamp,
        screenshotUrl = null
    )

    private fun CustomerRideHistoryDto.toDomain() = RideHistoryEntity(
        id = clientRideId,
        platform = platform,
        dateString = dateString,
        timeString = timeString,
        fare = fare,
        pickupDistance = pickupDistance,
        pickupArea = pickupArea,
        dropDistance = dropDistance,
        dropArea = dropArea,
        decision = decision,
        decisionReason = decisionReason,
        processingTimeMs = processingTimeMs,
        screenshotRef = null,
        timestamp = timestampEpochMs
    )
}
