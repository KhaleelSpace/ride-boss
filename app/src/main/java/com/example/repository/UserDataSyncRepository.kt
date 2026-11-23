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
import com.squareup.moshi.Moshi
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
    private val uploadMutex = PROCESS_UPLOAD_MUTEX
    private val payloadAdapter = Moshi.Builder().build().adapter(UserDataPayloadDto::class.java)
    private val _syncWarning = MutableStateFlow<String?>(
        syncPrefs.getString(KEY_SYNC_WARNING, null)
    )
    val syncWarning: StateFlow<String?> = _syncWarning

    /**
     * True only when the settings currently in shared local stores are either
     * already owned by the authenticated account or are untouched defaults on a
     * fresh/unassigned installation. Used to keep another account's settings
     * hidden if local partitioning cannot complete.
     */
    suspend fun isLocalSettingsSafeForCurrentUser(): Boolean = withContext(Dispatchers.IO) {
        val userId = sessionManager.getUserId() ?: return@withContext true
        val localOwner = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null)
        when {
            localOwner == userId -> true
            localOwner != null -> false
            else -> isDefaultPayload(capturePayload())
        }
    }

    /**
     * Fetches the cloud snapshot on every launch/foreground sync, including when
     * this account was already stored locally. A clean local snapshot may accept
     * a newer remote backup; a dirty local snapshot is never silently overwritten.
     */
    suspend fun restoreOrSeedCurrentUser(): Result<UserDataSyncOutcome> =
        withContext(Dispatchers.IO) {
            PROCESS_RESTORE_MUTEX.withLock {
        val userId = sessionManager.getUserId()
            ?: return@withContext Result.success(UserDataSyncOutcome.NO_SESSION)

        var localOwner = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null)
        var dirtyBeforeFetch = syncPrefs.getBoolean(KEY_DIRTY, false)
        var revisionBeforeFetch = syncPrefs.getLong(KEY_LOCAL_REVISION, 0L)
        var lastRemoteUpdatedAt = syncPrefs.getString(KEY_REMOTE_UPDATED_AT, null)
        var accountSwitchedThisSync = false

        // Partition shared preferences/area tables before any network request so
        // a failed fetch cannot leave the previous account's settings visible.
        if (localOwner != null && localOwner != userId) {
            if (dirtyBeforeFetch) {
                val previousSnapshot = try {
                    capturePayload()
                } catch (error: Exception) {
                    return@withContext fail(error)
                }
                if (!storePendingSnapshot(localOwner, lastRemoteUpdatedAt, previousSnapshot)) {
                    return@withContext fail(
                        IllegalStateException("Couldn't preserve the previous account's pending settings. The active account's local settings were not reset.")
                    )
                }
            }

            try {
                resetLocalUserScopedData()
            } catch (error: Exception) {
                return@withContext fail(error)
            }

            val newRevision = revisionBeforeFetch + 1L
            val switched = syncPrefs.edit()
                .putString(KEY_LOCAL_OWNER_USER_ID, userId)
                .putBoolean(KEY_DIRTY, false)
                .putLong(KEY_LOCAL_REVISION, newRevision)
                .remove(KEY_REMOTE_UPDATED_AT)
                .commit()
            if (!switched) {
                return@withContext fail(
                    IllegalStateException("Couldn't safely switch the local settings partition. Please retry before editing this account.")
                )
            }
            localOwner = userId
            dirtyBeforeFetch = false
            revisionBeforeFetch = newRevision
            lastRemoteUpdatedAt = null
            accountSwitchedThisSync = true
        }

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

        var unassignedLocalSettingsPreserved = false
        if (localOwner == null && !isDefaultPayload(capturePayload())) {
            val legacySnapshot = try {
                capturePayload()
            } catch (error: Exception) {
                return@withContext fail(error)
            }
            if (!storePendingSnapshot(UNASSIGNED_LOCAL_ACCOUNT_KEY, null, legacySnapshot)) {
                return@withContext fail(
                    UserDataSyncConflictException("This phone has existing local settings with no verified account owner. They were kept in place because they could not be safely preserved separately.")
                )
            }
            try {
                resetLocalUserScopedData()
            } catch (error: Exception) {
                return@withContext fail(error)
            }
            val revision = syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) + 1L
            val tagged = syncPrefs.edit()
                .putString(KEY_LOCAL_OWNER_USER_ID, userId)
                .putBoolean(KEY_DIRTY, false)
                .putLong(KEY_LOCAL_REVISION, revision)
                .remove(KEY_REMOTE_UPDATED_AT)
                .commit()
            if (!tagged) {
                return@withContext fail(
                    IllegalStateException("Local settings were saved separately, but this account's settings partition could not be initialized.")
                )
            }
            localOwner = userId
            dirtyBeforeFetch = false
            revisionBeforeFetch = revision
            lastRemoteUpdatedAt = null
            accountSwitchedThisSync = true
            unassignedLocalSettingsPreserved = true
        }

        if (remoteBackup != null && remoteBackup.schemaVersion != SUPPORTED_SCHEMA_VERSION) {
            return@withContext fail(
                IllegalStateException("Unsupported Ride Boss backup format. Local settings were preserved. Unassigned legacy settings, if present, remain saved locally.")
            )
        }

        // If this account had pending offline edits stored during an earlier switch,
        // restore only its own snapshot and compare the current cloud version to its
        // recorded baseline before attempting any upload.
        val pendingSnapshot = loadPendingSnapshot(userId)
        if (pendingSnapshot != null) {
            try {
                applyPayload(pendingSnapshot.payload)
            } catch (error: Exception) {
                return@withContext fail(error)
            }

            val pendingRevision = syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) + 1L
            syncPrefs.edit()
                .putString(KEY_LOCAL_OWNER_USER_ID, userId)
                .putBoolean(KEY_DIRTY, true)
                .putLong(KEY_LOCAL_REVISION, pendingRevision)
                .apply()
            localOwner = userId
            dirtyBeforeFetch = true
            revisionBeforeFetch = pendingRevision
            lastRemoteUpdatedAt = pendingSnapshot.expectedUpdatedAt

            if (remoteBackup == null) {
                if (pendingSnapshot.expectedUpdatedAt.isNotEmpty()) {
                    return@withContext fail(
                        UserDataSyncConflictException("This account's cloud backup is missing. Its pending local changes were restored and preserved, but were not uploaded.")
                    )
                }
                val upload = uploadCurrentSnapshot(userId, expectedUpdatedAt = "")
                if (upload.isSuccess) removePendingSnapshot(userId)
                return@withContext upload.map { UserDataSyncOutcome.UPLOADED_LOCAL_CHANGES }
            }

            if (pendingSnapshot.expectedUpdatedAt.isEmpty()) {
                val localPayload = capturePayload()
                if (localPayload == remoteBackup.payload) {
                    markSyncedOwner(userId, remoteBackup.updatedAt)
                    removePendingSnapshot(userId)
                    clearSyncWarning()
                    return@withContext Result.success(UserDataSyncOutcome.ALREADY_SYNCED)
                }
                return@withContext fail(
                    UserDataSyncConflictException("This account has pending local settings but no saved cloud baseline. Local changes were restored and preserved for review.")
                )
            }

            if (remoteBackup.updatedAt != pendingSnapshot.expectedUpdatedAt) {
                return@withContext fail(
                    UserDataSyncConflictException("This account's cloud settings changed while it was signed out here. Its pending local settings were restored and preserved; review the conflict before syncing.")
                )
            }

            val upload = uploadCurrentSnapshot(
                userId,
                expectedUpdatedAt = pendingSnapshot.expectedUpdatedAt
            )
            if (upload.isSuccess) removePendingSnapshot(userId)
            return@withContext upload.map { UserDataSyncOutcome.UPLOADED_LOCAL_CHANGES }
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

            val seeded = uploadCurrentSnapshot(userId, expectedUpdatedAt = "")
            if (unassignedLocalSettingsPreserved) {
                val warning = "Older local settings had no verified account owner. They remain preserved separately on this phone and were not copied into this account. Contact support if you need help reviewing them."
                _syncWarning.value = warning
                syncPrefs.edit().putString(KEY_SYNC_WARNING, warning).apply()
            }
            return@withContext seeded.map { UserDataSyncOutcome.SEEDED }
        }

        if (localOwner == null && !isDefaultPayload(capturePayload())) {
            return@withContext fail(
                UserDataSyncConflictException("This installation has local settings that have not been associated with an account. The cloud backup was not applied so those settings are not overwritten.")
            )
        }

        if (localOwner == userId && !accountSwitchedThisSync) {
            if (dirtyBeforeFetch) {
                // A dirty local snapshot may be uploaded only when the cloud is
                // still exactly the version this phone last synchronized.
                if (lastRemoteUpdatedAt == null) {
                    val localPayload = capturePayload()
                    if (localPayload == remoteBackup.payload) {
                        markSyncedOwner(userId, remoteBackup.updatedAt)
                        clearSyncWarning()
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
                    clearSyncWarning()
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
                    clearSyncWarning()
                    return@withContext Result.success(UserDataSyncOutcome.ALREADY_SYNCED)
                }

                isTimestampNewer(remoteUpdatedAt, lastRemoteUpdatedAt) -> {
                    // Clean local state + newer remote timestamp: safe to apply
                    // account-level settings. Runtime/permissions/session data is
                    // deliberately absent from UserDataPayloadDto and restore logic.
                    applyPayload(remoteBackup.payload)
                    markSyncedOwner(userId, remoteUpdatedAt)
                    clearSyncWarning()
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
        Result.success(UserDataSyncOutcome.RESTORED).also {
            if (unassignedLocalSettingsPreserved) {
                val warning = "Older local settings had no verified account owner. They were preserved separately on this phone and were not mixed into this account. Contact support if you need help reviewing them."
                _syncWarning.value = warning
                syncPrefs.edit().putString(KEY_SYNC_WARNING, warning).apply()
            } else {
                clearSyncWarning()
            }
        }
            }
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
                clearSyncWarning()
            } else {
                val warning = "Newer local changes are still waiting to upload. Keep this app installed until sync succeeds."
                _syncWarning.value = warning
                syncPrefs.edit().putString(KEY_SYNC_WARNING, warning).apply()
            }
        }
        Result.success(Unit)
    }

    private data class PendingAccountSnapshot(
        val payload: UserDataPayloadDto,
        val expectedUpdatedAt: String
    )

    private fun pendingSnapshotKey(userId: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(userId.toByteArray(Charsets.UTF_8))
        val suffix = digest.joinToString("") { "%02x".format(it) }
        return "$KEY_PENDING_SNAPSHOT_PREFIX$suffix"
    }

    private fun storePendingSnapshot(
        userId: String,
        expectedUpdatedAt: String?,
        payload: UserDataPayloadDto
    ): Boolean {
        return try {
            val json = payloadAdapter.toJson(payload)
            val key = pendingSnapshotKey(userId)
            syncPrefs.edit()
                .putString(key, json)
                .putString("${pendingSnapshotKey(userId)}_baseline", expectedUpdatedAt.orEmpty())
                .commit()
        } catch (_: Exception) {
            false
        }
    }

    private fun loadPendingSnapshot(userId: String): PendingAccountSnapshot? {
        val key = pendingSnapshotKey(userId)
        val json = syncPrefs.getString(key, null) ?: return null
        return try {
            val payload = payloadAdapter.fromJson(json) ?: return null
            PendingAccountSnapshot(
                payload = payload,
                expectedUpdatedAt = syncPrefs.getString("${pendingSnapshotKey(userId)}_baseline", null).orEmpty()
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun removePendingSnapshot(userId: String) {
        val key = pendingSnapshotKey(userId)
        syncPrefs.edit()
            .remove(key)
            .remove("${pendingSnapshotKey(userId)}_baseline")
            .commit()
    }

    private fun isTimestampNewer(candidate: String, baseline: String): Boolean {
        return try {
            Instant.parse(candidate).isAfter(Instant.parse(baseline))
        } catch (_: Exception) {
            false
        }
    }

    private fun fail(error: Throwable): Result<Nothing> {
        val message = error.message
            ?: "Cloud backup is not confirmed. Local changes remain on this phone only."
        _syncWarning.value = message
        syncPrefs.edit().putString(KEY_SYNC_WARNING, message).apply()
        return Result.failure(error)
    }

    private fun clearSyncWarning() {
        _syncWarning.value = null
        syncPrefs.edit().remove(KEY_SYNC_WARNING).apply()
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
        private const val KEY_SYNC_WARNING = "sync_warning"
        private const val KEY_PENDING_SNAPSHOT_PREFIX = "pending_account_snapshot_"
        private const val UNASSIGNED_LOCAL_ACCOUNT_KEY = "__unassigned_local_settings__"

        private val PROCESS_UPLOAD_MUTEX = Mutex()
        private val PROCESS_RESTORE_MUTEX = Mutex()

        private const val AREA_ORDER_PREFS_NAME = "ride_boss_area_group_order"
        private const val GO_TO_ORDER_KEY = "go_to_group_order"
        private const val NO_GO_ORDER_KEY = "no_go_group_order"
        private const val ORDER_SEPARATOR = "|"
    }
}
