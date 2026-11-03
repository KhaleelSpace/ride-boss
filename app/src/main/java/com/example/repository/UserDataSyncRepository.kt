package com.example.repository

import android.content.Context
import com.example.model.AreaAction
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.network.SessionManager
import com.example.network.UserDataApi
import com.example.network.model.GoToGroupBackupDto
import com.example.network.model.NoGoGroupBackupDto
import com.example.network.model.UserDataBackupRequestDto
import com.example.network.model.UserDataPayloadDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class UserDataSyncOutcome {
    RESTORED,
    SEEDED,
    UPLOADED_LOCAL_CHANGES,
    ALREADY_SYNCED,
    NO_SESSION
}

class UserDataSyncRepository(
    context: Context,
    private val api: UserDataApi,
    private val sessionManager: SessionManager,
    private val preferencesRepository: RidePreferencesRepository,
    private val areaRepository: AreaRepository
) {
    private val appContext = context.applicationContext
    private val syncPrefs = appContext.getSharedPreferences(
        SYNC_PREFS_NAME,
        Context.MODE_PRIVATE
    )
    private val areaOrderPrefs = appContext.getSharedPreferences(
        AREA_ORDER_PREFS_NAME,
        Context.MODE_PRIVATE
    )
    private val uploadMutex = Mutex()

    suspend fun restoreOrSeedCurrentUser(): Result<UserDataSyncOutcome> = withContext(Dispatchers.IO) {
        val userId = sessionManager.getUserId()
            ?: return@withContext Result.success(UserDataSyncOutcome.NO_SESSION)

        val localOwner = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null)
        val isDirty = syncPrefs.getBoolean(KEY_DIRTY, false)

        // If a local change could not be uploaded previously, local data is the newest
        // authoritative copy for this same account. Upload it before reading an older cloud copy.
        if (localOwner == userId && isDirty) {
            return@withContext uploadCurrentSnapshot(userId)
                .map { UserDataSyncOutcome.UPLOADED_LOCAL_CHANGES }
        }

        // Normal same-account launches do not need to re-apply the cloud snapshot.
        // This avoids touching runtime-only state and keeps restore focused on reinstall
        // or explicit account changes.
        if (localOwner == userId) {
            return@withContext Result.success(UserDataSyncOutcome.ALREADY_SYNCED)
        }

        val remoteResult = try {
            api.getUserData()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }

        if (!remoteResult.isSuccessful || remoteResult.body()?.success != true) {
            return@withContext Result.failure(
                IllegalStateException("Ride Boss data backup service is unavailable.")
            )
        }

        // A local edit or account switch may have occurred while the network call
        // was in flight. Never apply a stale response over those newer local settings.
        if (sessionManager.getUserId() != userId) {
            return@withContext Result.failure(IllegalStateException("Account changed during settings restore."))
        }
        val ownerAfterFetch = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null)
        if (ownerAfterFetch == userId) {
            return@withContext if (syncPrefs.getBoolean(KEY_DIRTY, false)) {
                uploadCurrentSnapshot(userId).map { UserDataSyncOutcome.UPLOADED_LOCAL_CHANGES }
            } else {
                Result.success(UserDataSyncOutcome.ALREADY_SYNCED)
            }
        }
        if (ownerAfterFetch != localOwner) {
            return@withContext Result.failure(IllegalStateException("Settings owner changed during restore."))
        }

        val remoteBackup = remoteResult.body()?.data
        if (remoteBackup != null) {
            if (remoteBackup.schemaVersion != SUPPORTED_SCHEMA_VERSION) {
                return@withContext Result.failure(
                    IllegalStateException("Unsupported Ride Boss backup format.")
                )
            }

            applyPayload(remoteBackup.payload)
            markSyncedOwner(userId)
            return@withContext Result.success(UserDataSyncOutcome.RESTORED)
        }

        // No server backup exists yet. On the first rollout for an existing install,
        // preserve the user's current local settings by seeding them to the server.
        // If this phone was last synchronized for a different account (Admin Test Device),
        // never upload that other account's settings into the new account.
        if (localOwner != null && localOwner != userId) {
            resetLocalUserScopedData()
        }

        uploadCurrentSnapshot(userId).map { UserDataSyncOutcome.SEEDED }
    }

    suspend fun markDirtyAndBackup(): Result<Unit> = withContext(Dispatchers.IO) {
        val userId = sessionManager.getUserId()
            ?: return@withContext Result.failure(IllegalStateException("No signed-in Ride Boss user."))

        val localOwner = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null)
        if (localOwner != null && localOwner != userId) {
            // Cross-account safety for the trusted Admin Test Device: never upload
            // settings that still belong to the previously signed-in account.
            return@withContext Result.failure(
                IllegalStateException("User data restore must finish before backup.")
            )
        }

        synchronized(syncPrefs) {
            syncPrefs.edit()
                .putString(KEY_LOCAL_OWNER_USER_ID, userId)
                .putBoolean(KEY_DIRTY, true)
                .putLong(KEY_LOCAL_REVISION, syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) + 1L)
                .apply()
        }

        uploadCurrentSnapshot(userId)
    }

    suspend fun backupNow(): Result<Unit> = withContext(Dispatchers.IO) {
        val userId = sessionManager.getUserId()
            ?: return@withContext Result.failure(IllegalStateException("No signed-in Ride Boss user."))

        val localOwner = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null)
        if (localOwner != null && localOwner != userId) {
            return@withContext Result.failure(
                IllegalStateException("Refusing cross-account Ride Boss data backup.")
            )
        }

        synchronized(syncPrefs) {
            syncPrefs.edit()
                .putString(KEY_LOCAL_OWNER_USER_ID, userId)
                .putBoolean(KEY_DIRTY, true)
                .putLong(KEY_LOCAL_REVISION, syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) + 1L)
                .apply()
        }

        uploadCurrentSnapshot(userId)
    }

    private suspend fun uploadCurrentSnapshot(userId: String): Result<Unit> = uploadMutex.withLock {
        // Capture inside the mutex so rapid toggle/reorder changes cannot race and
        // let an older snapshot overwrite a newer one on the server.
        val uploadRevision = syncPrefs.getLong(KEY_LOCAL_REVISION, 0L)
        val request = UserDataBackupRequestDto(
            schemaVersion = SUPPORTED_SCHEMA_VERSION,
            payload = capturePayload()
        )

        val response = try {
            api.saveUserData(request)
        } catch (e: Exception) {
            return@withLock Result.failure(e)
        }

        if (!response.isSuccessful || response.body()?.success != true) {
            return@withLock Result.failure(
                IllegalStateException("Could not save Ride Boss settings backup.")
            )
        }

        // A newer local change made during this upload must remain dirty
        // until its own newer snapshot has been uploaded successfully.
        synchronized(syncPrefs) {
            if (sessionManager.getUserId() == userId &&
                syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) == uploadRevision
            ) {
                markSyncedOwner(userId)
            }
        }
        Result.success(Unit)
    }

    private suspend fun capturePayload(): UserDataPayloadDto {
        val goToGroups = areaRepository.goToGroups.first()
        val noGoGroups = areaRepository.noGoAreas.first()

        return UserDataPayloadDto(
            settings = preferencesRepository.createBackupSnapshot(),
            goToGroups = goToGroups.map { group ->
                GoToGroupBackupDto(
                    id = group.id,
                    name = group.name,
                    isEnabled = group.isEnabled,
                    areas = group.areas,
                    minPickupDistanceKm = group.minPickupDistanceKm,
                    maxPickupDistanceKm = group.maxPickupDistanceKm,
                    minDropDistanceKm = group.minDropDistanceKm,
                    maxDropDistanceKm = group.maxDropDistanceKm,
                    minFareRupees = group.minFareRupees,
                    maxFareRupees = group.maxFareRupees,
                    overrideMaxPickupDistance = group.overrideMaxPickupDistance,
                    overrideMaxDropDistance = group.overrideMaxDropDistance,
                    overrideMinFare = group.overrideMinFare,
                    overrideMaxFare = group.overrideMaxFare,
                    createdAt = group.createdAt
                )
            },
            noGoGroups = noGoGroups.map { group ->
                NoGoGroupBackupDto(
                    id = group.id,
                    name = group.name,
                    isEnabled = group.isEnabled,
                    areas = group.areas,
                    preferredAction = group.preferredAction.name,
                    createdAt = group.createdAt
                )
            },
            goToOrder = readOrder(GO_TO_ORDER_KEY),
            noGoOrder = readOrder(NO_GO_ORDER_KEY)
        )
    }

    private suspend fun applyPayload(payload: UserDataPayloadDto) {
        preferencesRepository.restoreBackupSnapshot(payload.settings)

        val goToGroups = payload.goToGroups.map { item ->
            GoToGroup(
                id = item.id,
                name = item.name,
                isEnabled = item.isEnabled,
                areas = item.areas,
                minPickupDistanceKm = item.minPickupDistanceKm,
                maxPickupDistanceKm = item.maxPickupDistanceKm,
                minDropDistanceKm = item.minDropDistanceKm,
                maxDropDistanceKm = item.maxDropDistanceKm,
                minFareRupees = item.minFareRupees,
                maxFareRupees = item.maxFareRupees,
                overrideMaxPickupDistance = item.overrideMaxPickupDistance,
                overrideMaxDropDistance = item.overrideMaxDropDistance,
                overrideMinFare = item.overrideMinFare,
                overrideMaxFare = item.overrideMaxFare,
                createdAt = item.createdAt
            )
        }

        val noGoGroups = payload.noGoGroups.map { item ->
            val action = try {
                AreaAction.valueOf(item.preferredAction)
            } catch (_: Exception) {
                AreaAction.REJECT
            }
            NoGoGroup(
                id = item.id,
                name = item.name,
                isEnabled = item.isEnabled,
                areas = item.areas,
                preferredAction = action,
                createdAt = item.createdAt
            )
        }

        areaRepository.replaceAllAreas(goToGroups, noGoGroups)
        writeOrder(GO_TO_ORDER_KEY, payload.goToOrder)
        writeOrder(NO_GO_ORDER_KEY, payload.noGoOrder)
    }

    private suspend fun resetLocalUserScopedData() {
        preferencesRepository.resetUserScopedSettingsToDefaults()
        areaRepository.replaceAllAreas(emptyList(), emptyList())
        writeOrder(GO_TO_ORDER_KEY, emptyList())
        writeOrder(NO_GO_ORDER_KEY, emptyList())
    }

    private fun readOrder(key: String): List<String> {
        return areaOrderPrefs.getString(key, null)
            ?.split(ORDER_SEPARATOR)
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
    }

    private fun writeOrder(key: String, ids: List<String>) {
        val normalized = ids
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        if (normalized.isEmpty()) {
            areaOrderPrefs.edit().remove(key).apply()
        } else {
            areaOrderPrefs.edit()
                .putString(key, normalized.joinToString(ORDER_SEPARATOR))
                .apply()
        }
    }

    private fun markSyncedOwner(userId: String) {
        syncPrefs.edit()
            .putString(KEY_LOCAL_OWNER_USER_ID, userId)
            .putBoolean(KEY_DIRTY, false)
            .putLong(KEY_LAST_SYNC_AT, System.currentTimeMillis())
            .apply()
    }

    companion object {
        const val SUPPORTED_SCHEMA_VERSION = 1

        private const val SYNC_PREFS_NAME = "ride_boss_user_data_sync"
        private const val KEY_LOCAL_OWNER_USER_ID = "local_owner_user_id"
        private const val KEY_DIRTY = "dirty"
        private const val KEY_LAST_SYNC_AT = "last_sync_at"
        private const val KEY_LOCAL_REVISION = "local_change_revision"

        private const val AREA_ORDER_PREFS_NAME = "ride_boss_area_group_order"
        private const val GO_TO_ORDER_KEY = "go_to_group_order"
        private const val NO_GO_ORDER_KEY = "no_go_group_order"
        private const val ORDER_SEPARATOR = "|"
    }
}
