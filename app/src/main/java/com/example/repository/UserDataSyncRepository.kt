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
import com.example.network.model.UserSettingsBackupDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant

enum class UserDataSyncOutcome {
    RESTORED,
    SEEDED,
    UPLOADED_LOCAL_CHANGES,
    ALREADY_SYNCED,
    NO_SESSION
}

class UserDataSyncConflictException(
    message: String = "Ride Boss settings changed on another phone. Your local changes were preserved; review the conflict before syncing again."
) : IllegalStateException(message)

class UserDataSyncRepository(
    context: Context,
    private val api: UserDataApi,
    private val sessionManager: SessionManager,
    private val preferencesRepository: RidePreferencesRepository,
    private val areaRepository: AreaRepository,
    private val historyRepository: RideHistoryRepository? = null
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
    private val uploadMutex = PROCESS_UPLOAD_MUTEX
    private val _syncWarning = MutableStateFlow<String?>(null)
    val syncWarning: StateFlow<String?> = _syncWarning

    /**
     * Fetches the cloud snapshot on every launch/foreground sync, including when
     * this account was already stored locally. A clean local snapshot may accept
     * a newer remote backup; a dirty local snapshot is never silently overwritten.
     */
    suspend fun restoreOrSeedCurrentUser(): Result<UserDataSyncOutcome> = withContext(Dispatchers.IO) {
        val userId = sessionManager.getUserId()
            ?: return@withContext Result.success(UserDataSyncOutcome.NO_SESSION)

        val localOwner = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null)
        val dirtyBeforeFetch = syncPrefs.getBoolean(KEY_DIRTY, false)
        val revisionBeforeFetch = syncPrefs.getLong(KEY_LOCAL_REVISION, 0L)
        val lastRemoteUpdatedAt = syncPrefs.getString(KEY_REMOTE_UPDATED_AT, null)

        val remoteResult = try {
            api.getUserData()
        } catch (e: Exception) {
            return@withContext fail(e)
        }

        if (!remoteResult.isSuccessful || remoteResult.body()?.success != true) {
            return@withContext fail(
                IllegalStateException("Cloud backup is unavailable. Local changes remain on this phone and are not yet protected against Clear Data or uninstall.")
            )
        }

        // A user/account switch or local edit while the network request was in
        // flight invalidates this response. Do not apply or upload either snapshot.
        if (sessionManager.getUserId() != userId) {
            return@withContext fail(
                IllegalStateException("Account changed during settings synchronization. No data was uploaded or restored.")
            )
        }
        val ownerAfterFetch = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null)
        val dirtyAfterFetch = syncPrefs.getBoolean(KEY_DIRTY, false)
        val revisionAfterFetch = syncPrefs.getLong(KEY_LOCAL_REVISION, 0L)
        if (ownerAfterFetch != localOwner ||
            dirtyAfterFetch != dirtyBeforeFetch ||
            revisionAfterFetch != revisionBeforeFetch
        ) {
            return@withContext fail(
                UserDataSyncConflictException("Local Ride Boss settings changed while cloud sync was running. Local settings were preserved.")
            )
        }

        val remoteBackup = remoteResult.body()?.data
        if (localOwner != null && localOwner != userId && dirtyBeforeFetch) {
            return@withContext fail(
                UserDataSyncConflictException("The previous account still has local changes that have not been confirmed in the cloud. Switch back to that account to sync them; no data was shared with this account.")
            )
        }
        if (remoteBackup == null) {
            // If this is the first backup for the current user, preserve that
            // account's local data and create the cloud row only if it is still absent.
            if (localOwner == userId && dirtyBeforeFetch && lastRemoteUpdatedAt != null) {
                return@withContext fail(
                    UserDataSyncConflictException("The cloud backup was removed or reset after your last sync. Local settings were preserved.")
                )
            }

            if (localOwner != null && localOwner != userId) {
                // Admin Test Device/customer account switching must never upload
                // the previous account's settings into the new account.
                resetLocalUserScopedData()
            }

            return@withContext uploadCurrentSnapshot(userId, expectedUpdatedAt = "")
                .map { UserDataSyncOutcome.SEEDED }
        }

        if (remoteBackup.schemaVersion != SUPPORTED_SCHEMA_VERSION) {
            return@withContext fail(
                IllegalStateException("Unsupported Ride Boss backup format. Local settings were preserved.")
            )
        }

        if (localOwner == null && !isDefaultPayload(capturePayload())) {
            return@withContext fail(
                UserDataSyncConflictException("This installation has local settings that have not been associated with an account. The cloud backup was not applied so those settings are not overwritten.")
            )
        }

        if (localOwner == userId) {
            if (dirtyBeforeFetch) {
                // A dirty local snapshot may be uploaded only when the cloud is
                // still exactly the version this phone last synchronized.
                if (lastRemoteUpdatedAt == null) {
                    val localPayload = capturePayload()
                    if (localPayload == remoteBackup.payload) {
                        markSyncedOwner(userId, remoteBackup.updatedAt)
                        _syncWarning.value = null
                        return@withContext Result.success(UserDataSyncOutcome.ALREADY_SYNCED)
                    }
                    return@withContext fail(UserDataSyncConflictException())
                }

                if (remoteBackup.updatedAt != lastRemoteUpdatedAt) {
                    return@withContext fail(UserDataSyncConflictException())
                }

                return@withContext uploadCurrentSnapshot(
                    userId,
                    expectedUpdatedAt = lastRemoteUpdatedAt
                ).map { UserDataSyncOutcome.UPLOADED_LOCAL_CHANGES }
            }

            // Older installed versions may have local-owner metadata but no
            // stored remote timestamp. If payloads differ, neither side can be
            // proven newer, so preserve local data and surface a conflict.
            if (lastRemoteUpdatedAt == null) {
                val localPayload = capturePayload()
                return@withContext if (localPayload == remoteBackup.payload) {
                    markSyncedOwner(userId, remoteBackup.updatedAt)
                    _syncWarning.value = null
                    Result.success(UserDataSyncOutcome.ALREADY_SYNCED)
                } else {
                    fail(
                        UserDataSyncConflictException("This phone has no saved cloud version marker and its settings differ from the cloud backup. Local settings were preserved.")
                    )
                }
            }

            val remoteUpdatedAt = remoteBackup.updatedAt
                ?: return@withContext fail(
                    UserDataSyncConflictException("The server did not provide a backup version timestamp. Local settings were preserved.")
                )

            when {
                remoteUpdatedAt == lastRemoteUpdatedAt -> {
                    _syncWarning.value = null
                    return@withContext Result.success(UserDataSyncOutcome.ALREADY_SYNCED)
                }

                isTimestampNewer(remoteUpdatedAt, lastRemoteUpdatedAt) -> {
                    // Clean local state + newer remote timestamp: safe to apply
                    // account-level settings. Runtime/permissions/session data is
                    // deliberately absent from UserDataPayloadDto and restore logic.
                    applyPayload(remoteBackup.payload)
                    markSyncedOwner(userId, remoteUpdatedAt)
                    _syncWarning.value = null
                    return@withContext Result.success(UserDataSyncOutcome.RESTORED)
                }

                else -> return@withContext fail(
                    UserDataSyncConflictException("The cloud backup timestamp is older than this phone's last confirmed sync. Local settings were preserved.")
                )
            }
        }

        // First sync on this install, or a switch from another local account:
        // the response belongs to the authenticated server account, so it is safe
        // to replace local account-scoped settings only after the owner check above.
        applyPayload(remoteBackup.payload)
        markSyncedOwner(userId, remoteBackup.updatedAt)
        Result.success(UserDataSyncOutcome.RESTORED).also { _syncWarning.value = null }
    }

    suspend fun markHistoryCleared(timestamp: Long): Result<Unit> = withContext(Dispatchers.IO) {
        syncPrefs.edit().putLong(KEY_HISTORY_CLEARED_AT, timestamp).apply()
        markDirtyAndBackup()
    }

    suspend fun markDirtyAndBackup(): Result<Unit> = withContext(Dispatchers.IO) {
        val userId = sessionManager.getUserId()
            ?: return@withContext fail(IllegalStateException("No signed-in Ride Boss user."))

        val localOwner = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null)
        if (localOwner != null && localOwner != userId) {
            // Cross-account safety for the trusted Admin Test Device: never upload
            // settings that still belong to the previously signed-in account.
            return@withContext fail(
                IllegalStateException("User data restore must finish before backup. Local changes remain saved on this phone.")
            )
        }

        synchronized(syncPrefs) {
            syncPrefs.edit()
                .putString(KEY_LOCAL_OWNER_USER_ID, userId)
                .putBoolean(KEY_DIRTY, true)
                .putLong(KEY_LOCAL_REVISION, syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) + 1L)
                .apply()
        }

        uploadCurrentSnapshot(
            userId,
            expectedUpdatedAt = syncPrefs.getString(KEY_REMOTE_UPDATED_AT, null) ?: ""
        )
    }

    suspend fun backupNow(): Result<Unit> = withContext(Dispatchers.IO) {
        val userId = sessionManager.getUserId()
            ?: return@withContext fail(IllegalStateException("No signed-in Ride Boss user."))

        val localOwner = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null)
        if (localOwner != null && localOwner != userId) {
            return@withContext fail(
                IllegalStateException("Refusing cross-account Ride Boss data backup. Restore the signed-in account first.")
            )
        }

        synchronized(syncPrefs) {
            syncPrefs.edit()
                .putString(KEY_LOCAL_OWNER_USER_ID, userId)
                .putBoolean(KEY_DIRTY, true)
                .putLong(KEY_LOCAL_REVISION, syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) + 1L)
                .apply()
        }

        uploadCurrentSnapshot(
            userId,
            expectedUpdatedAt = syncPrefs.getString(KEY_REMOTE_UPDATED_AT, null) ?: ""
        )
    }

    private suspend fun uploadCurrentSnapshot(
        userId: String,
        expectedUpdatedAt: String
    ): Result<Unit> = uploadMutex.withLock {
        // Capture inside the mutex so rapid toggle/reorder changes cannot race and
        // let an older snapshot overwrite a newer one on the server.
        val uploadRevision = syncPrefs.getLong(KEY_LOCAL_REVISION, 0L)
        val request = UserDataBackupRequestDto(
            schemaVersion = SUPPORTED_SCHEMA_VERSION,
            payload = capturePayload(),
            expectedUpdatedAt = expectedUpdatedAt
        )

        val response = try {
            api.saveUserData(request)
        } catch (e: Exception) {
            return@withLock fail(e)
        }

        if (response.code() == 409) {
            return@withLock fail(UserDataSyncConflictException())
        }
        if (!response.isSuccessful || response.body()?.success != true) {
            return@withLock fail(
                IllegalStateException("Could not confirm the cloud backup. Local settings remain saved on this phone but are not yet protected against Clear Data or uninstall.")
            )
        }

        val serverUpdatedAt = response.body()?.data?.updatedAt
        // A newer local change made during this upload must remain dirty
        // until its own newer snapshot has been uploaded successfully.
        synchronized(syncPrefs) {
            if (sessionManager.getUserId() == userId &&
                syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) == uploadRevision
            ) {
                markSyncedOwner(userId, serverUpdatedAt)
                _syncWarning.value = null
            } else {
                _syncWarning.value = "Newer local changes are still waiting to upload. Keep this app installed until sync succeeds."
            }
        }
        Result.success(Unit)
    }

    private fun isTimestampNewer(candidate: String, baseline: String): Boolean {
        return try {
            Instant.parse(candidate).isAfter(Instant.parse(baseline))
        } catch (_: Exception) {
            false
        }
    }

    private fun fail(error: Throwable): Result<Nothing> {
        _syncWarning.value = error.message
            ?: "Cloud backup is not confirmed. Local changes remain on this phone only."
        return Result.failure(error)
    }

    private fun isDefaultPayload(payload: UserDataPayloadDto): Boolean {
        return payload == UserDataPayloadDto(
            settings = UserSettingsBackupDto(
                additionalNormalFilters = com.example.model.RideFilterConfig().effectiveNormalFilters()
            ),
            goToGroups = emptyList(),
            noGoGroups = emptyList(),
            goToOrder = emptyList(),
            noGoOrder = emptyList(),
            rideHistory = emptyList(),
            historyClearedAt = null
        )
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
            noGoOrder = readOrder(NO_GO_ORDER_KEY),
            rideHistory = historyRepository?.accountHistorySnapshot().orEmpty(),
            historyClearedAt = syncPrefs.getLong(KEY_HISTORY_CLEARED_AT, 0L)
                .takeIf { it > 0L }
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
        historyRepository?.mergeAccountHistory(payload.rideHistory, payload.historyClearedAt)
        if (payload.historyClearedAt == null) {
            syncPrefs.edit().remove(KEY_HISTORY_CLEARED_AT).apply()
        } else {
            syncPrefs.edit().putLong(KEY_HISTORY_CLEARED_AT, payload.historyClearedAt).apply()
        }
    }

    private suspend fun resetLocalUserScopedData() {
        preferencesRepository.resetUserScopedSettingsToDefaults()
        areaRepository.replaceAllAreas(emptyList(), emptyList())
        historyRepository?.clearLocalHistory()
        writeOrder(GO_TO_ORDER_KEY, emptyList())
        writeOrder(NO_GO_ORDER_KEY, emptyList())
        syncPrefs.edit().remove(KEY_HISTORY_CLEARED_AT).apply()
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

    private fun markSyncedOwner(userId: String, remoteUpdatedAt: String?) {
        val editor = syncPrefs.edit()
            .putString(KEY_LOCAL_OWNER_USER_ID, userId)
            .putBoolean(KEY_DIRTY, false)
            .putLong(KEY_LAST_SYNC_AT, System.currentTimeMillis())
        if (remoteUpdatedAt.isNullOrBlank()) {
            editor.remove(KEY_REMOTE_UPDATED_AT)
        } else {
            editor.putString(KEY_REMOTE_UPDATED_AT, remoteUpdatedAt)
        }
        editor.apply()
    }

    companion object {
        const val SUPPORTED_SCHEMA_VERSION = 1

        private const val SYNC_PREFS_NAME = "ride_boss_user_data_sync"
        private const val KEY_LOCAL_OWNER_USER_ID = "local_owner_user_id"
        private const val KEY_DIRTY = "dirty"
        private const val KEY_LAST_SYNC_AT = "last_sync_at"
        private const val KEY_LOCAL_REVISION = "local_change_revision"
        private const val KEY_REMOTE_UPDATED_AT = "remote_updated_at"
        private const val KEY_HISTORY_CLEARED_AT = "account_history_cleared_at"

        private val PROCESS_UPLOAD_MUTEX = Mutex()

        private const val AREA_ORDER_PREFS_NAME = "ride_boss_area_group_order"
        private const val GO_TO_ORDER_KEY = "go_to_group_order"
        private const val NO_GO_ORDER_KEY = "no_go_group_order"
        private const val ORDER_SEPARATOR = "|"
    }
}
